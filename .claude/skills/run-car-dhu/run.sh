#!/usr/bin/env bash
# run-car-dhu — enable Android Auto dev mode on the RTR_Auto_API36 AVD, start
# the AA head unit server, and connect the Desktop Head Unit (DHU) to it so
# the car surface (RoadTripRadar's CarAppService) renders in a desktop window.
#
# Usage:
#   ./.claude/skills/run-car-dhu/run.sh                  # every run: boot → HU server → DHU (dev mode only if off)
#   ./.claude/skills/run-car-dhu/run.sh --skip-emulator  # AVD already attached
#   ./.claude/skills/run-car-dhu/run.sh --skip-devmode   # AA dev mode + HU server already on; just forward + DHU
#   ./.claude/skills/run-car-dhu/run.sh --setup          # idempotent one-time AVD setup (overlayfs + real AA + role)
#   ./.claude/skills/run-car-dhu/run.sh --create-avd     # only create the AVD (and download its image)
#   ./.claude/skills/run-car-dhu/run.sh --stop           # kill the DHU and the emulator we started
#   ./.claude/skills/run-car-dhu/run.sh --phone          # real phone (Google's supported way): only forwards the HU port + starts the DHU
#   ./.claude/skills/run-car-dhu/run.sh --phone=IP       # phone on the network: DHU connects to IP:5277 directly, no adb at all
#   ./.claude/skills/run-car-dhu/run.sh --phone --stop   # close the DHU and remove the port forward
#
# THIS IS THE PRIMARY AGENT PATH. See SKILL.md for background on the one-time
# AVD setup (writable /product overlayfs + real AA APK + system-priv-app +
# SYSTEM_AUTOMOTIVE_PROJECTION role) that this script handles via `--setup` and
# depends on for the per-run flow.

set -euo pipefail

SKILL_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SKILL_DIR" && while [ ! -f "$PWD/gradlew" ] && [ "$PWD" != / ]; do cd ..; done; pwd)"
[ -f "$REPO_ROOT/gradlew" ] || { echo "could not locate gradlew from $SKILL_DIR" >&2; exit 1; }

ANDROID_SDK="${ANDROID_HOME:-/home/chris/Android/Sdk}"
export ANDROID_SDK
export ANDROID_HOME="$ANDROID_SDK"
export PATH="$ANDROID_SDK/platform-tools:$ANDROID_SDK/emulator:$ANDROID_SDK/cmdline-tools/latest/bin:$PATH"

# AVD: API 36.1 google_apis (NOT playstore) — userdebug build where `adb root`
# works without Magisk. The setup path uses -writable-system (overlayfs on
# /product) to (a) remove the platform AA stub and (b) install the real AA as
# a system priv-app so it qualifies for the SYSTEM_AUTOMOTIVE_PROJECTION role
# that Android 15's CompanionDeviceManager requires. See SKILL.md and NOTES.md.
# A dedicated AVD that this script creates on first use (see ensure_avd), so it
# never touches the user's own AVDs. Override with RCD_AVD=<name> to use another
# AVD; it must be on a google_apis image (see above).
AVD="${RCD_AVD:-RTR_Auto_API36}"
AVD_IMAGE="system-images;android-36.1;google_apis;x86_64"
AVD_HOME="${ANDROID_AVD_HOME:-$HOME/.android/avd}"
EMULATOR_BIN="$ANDROID_SDK/emulator/emulator"
# Same command-line tools release as .devcontainer/Dockerfile.
CMDLINE_TOOLS_URL="https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip"
# RCD_DHU_BIN overrides the DHU executable (e.g. a wrapper script for testing).
DHU_BIN="${RCD_DHU_BIN:-$ANDROID_SDK/extras/google/auto/desktop-head-unit}"
SHOTS_DIR="$SKILL_DIR/shots"
mkdir -p "$SHOTS_DIR"

# The real Android Auto .apkm bundle (base + x86_64 + en + xxhdpi splits) from
# APKMirror. Cloudflare blocks curl from APKMirror, so it has to be downloaded
# in a browser and dropped into the skill dir.
APKM_GLOB=("$SKILL_DIR"/com.google.android.projection.gearhead_*.apkm)

# The package, the role, and the on-device paths the setup mutates.
AA_PKG="com.google.android.projection.gearhead"
AA_ROLE="android.app.role.SYSTEM_AUTOMOTIVE_PROJECTION"
AA_PRIVAPP_DIR="/product/priv-app/AndroidAuto"
AA_STUB_DIR="/product/priv-app/AndroidAutoStubPrebuilt"
# Runtime (dangerous) permissions AA declares — granted via `pm grant` so AA's
# troubleshooter doesn't tear down the car-client on first DHU connect. `pm
# grant` is idempotent (no-op if already granted).
AA_RUNTIME_PERMS=(
  READ_CALENDAR POST_NOTIFICATIONS READ_CALL_LOG
  ACCESS_FINE_LOCATION NEARBY_WIFI_DEVICES BLUETOOTH_CONNECT ACCESS_COARSE_LOCATION
  READ_PHONE_STATE CALL_PHONE RECORD_AUDIO READ_CONTACTS BLUETOOTH_SCAN
  RECEIVE_SMS SEND_SMS
)

SKIP_EMULATOR=0
CREATE_AVD=0
SKIP_DEVMODE=0
SETUP=0
STOP=0
PHONE=0
PHONE_IP=""
for arg in "$@"; do
  case "$arg" in
    --skip-emulator) SKIP_EMULATOR=1 ;;
    --skip-devmode)  SKIP_DEVMODE=1  ;;
    --setup)         SETUP=1 ;;
    --stop)          STOP=1 ;;
    --create-avd)    CREATE_AVD=1 ;;
    --phone)         PHONE=1 ;;
    --phone=*)       PHONE=1; PHONE_IP="${arg#--phone=}" ;;
    -h|--help) sed -n '2,15p' "$0"; exit 0 ;;
    *) echo "unknown flag: $arg" >&2; exit 2 ;;
  esac
done

# --- Stop mode ---------------------------------------------------------------
if [ "$STOP" -eq 1 ]; then
  # Bracket trick so the pattern can't match this very command line (which
  # would self-kill the shell with exit 144).
  pkill -f "[d]esktop-head-unit" 2>/dev/null || true
  STOP_ADB="$ANDROID_SDK/platform-tools/adb"
  if [ "$PHONE" -eq 1 ]; then
    # Host-side only: drops this machine's port forward, sends nothing to the phone.
    "$STOP_ADB" forward --remove tcp:5277 2>/dev/null || true
    echo "stopped (DHU + port forward)"
  else
    # Kill emulators by serial, so this can never reach an attached phone.
    "$STOP_ADB" devices 2>/dev/null | awk 'NR>1 && $1 ~ /^emulator-/ {print $1}' \
      | while read -r emu; do "$STOP_ADB" -s "$emu" emu kill 2>/dev/null || true; done
    echo "stopped (DHU + emulator)"
  fi
  exit 0
fi

[ -x "$DHU_BIN" ] || {
  echo "DHU not found at $DHU_BIN." >&2
  echo "Install it: sdkmanager --channel=1 \"extras;google;auto\" (DHU 2.1, beta channel)." >&2
  exit 1
}

ADB="$ANDROID_SDK/platform-tools/adb"

# Check the DHU's shared libraries now, before spending a minute booting the
# emulator only for the DHU to fail at the end.
if ldd "$DHU_BIN" 2>/dev/null | grep -q "not found"; then
  echo "The DHU is missing shared libraries:" >&2
  ldd "$DHU_BIN" | grep "not found" | sed 's/^/    /' >&2
  echo "On Debian/Ubuntu: sudo apt install libc++1 libc++abi1" >&2
  exit 1
fi

# Start the DHU window and check it survives the handshake. $1 names the device
# side in messages; $2 is the head unit server address (default: the adb
# forward on localhost:5277).
launch_dhu() {
  local target="${2:-5277}"
  echo "==> launching DHU (--adb=$target) on DISPLAY=${DISPLAY:-:0}"
  # Headless (-h) suppresses the Qt window; drop it to get the visible car surface.
  # The DHU reads console commands from stdin and quits at end of input, so it must
  # NOT get /dev/null (it would exit right after "connected."). Feed it a stdin that
  # never ends, and stop that feeder once the DHU exits.
  #
  # The DHU also runs with its clock shifted back (fakeclock.c, via LD_PRELOAD):
  # it rejects the phone's certificate as expired otherwise ("Communication error
  # 14" on the phone). DHU_CLOCK_OFFSET_DAYS=0 turns this off.
  local CLOCK_DAYS FAKECLOCK_SO DHU_PID
  CLOCK_DAYS="${DHU_CLOCK_OFFSET_DAYS:-365}"
  FAKECLOCK_SO=""
  if [ "$CLOCK_DAYS" != "0" ]; then
    FAKECLOCK_SO="$SHOTS_DIR/fakeclock.so"
    if [ ! -f "$FAKECLOCK_SO" ] || [ "$SKILL_DIR/fakeclock.c" -nt "$FAKECLOCK_SO" ]; then
      command -v gcc >/dev/null || { echo "gcc is needed to build fakeclock.so (apt install gcc)" >&2; return 1; }
      gcc -shared -fPIC -O2 -o "$FAKECLOCK_SO" "$SKILL_DIR/fakeclock.c" -ldl \
        || { echo "failed to build fakeclock.so" >&2; return 1; }
    fi
    echo "    DHU clock shifted back $CLOCK_DAYS days (DHU_CLOCK_OFFSET_DAYS=0 to disable)"
  fi
  DISPLAY="${DISPLAY:-:0}" setsid bash -c '
    if [ -n "$2" ]; then export LD_PRELOAD="$2" FAKE_OFFSET_SECS="$3"; fi
    "$1" --adb="$4" < <(exec sleep infinity); kill $! 2>/dev/null' \
    _ "$DHU_BIN" "$FAKECLOCK_SO" "$((CLOCK_DAYS * 86400))" "$target" \
    >"$SHOTS_DIR/dhu.log" 2>&1 < /dev/null &
  DHU_PID=$!
  disown
  echo "    DHU PID: $DHU_PID  log: $SHOTS_DIR/dhu.log"
  sleep 8

  if kill -0 $DHU_PID 2>/dev/null; then
    echo "==> DHU is ALIVE — handshake completed. Take a window screenshot:"
    echo "    DISPLAY=${DISPLAY:-:0} xwd -root -silent | convert xwd:- $SHOTS_DIR/dhu-window.png"
    echo "    (or: import -window root $SHOTS_DIR/dhu-window.png)"
  else
    echo "==> DHU EXITED shortly after 'connected'." >&2
    echo "    Check $SHOTS_DIR/dhu.log. Common causes:" >&2
    echo "    - DHU missing runtime libs: 'apt install libc++1 libc++abi1'" >&2
    echo "    - 'certificate has expired' in the log / 'Communication error 14' on the" >&2
    echo "      phone: raise DHU_CLOCK_OFFSET_DAYS (default 365)" >&2
    echo "    - Head unit server not running on the $1: start it from Android" >&2
    echo "      Auto's menu (Start head unit server), then re-run" >&2
    echo "    - Android Auto first-launch setup not finished on the $1" >&2
    tail -8 "$SHOTS_DIR/dhu.log" | grep -vE "^ALSA|^Jack|^Cannot connect" >&2 || true
    return 1
  fi
}

# --- Phone mode ----------------------------------------------------------------
# Real phone running Android Auto from Google Play: Google's supported setup.
# The ONLY adb command that reaches the phone is the port forward to Android
# Auto's head unit server (`adb -s <serial> forward tcp:5277 tcp:5277`).
# `adb devices` only asks this machine's adb server what is attached. No shell,
# install, settings or UI commands are sent; the user starts the head unit
# server on the phone by hand.
if [ "$PHONE" -eq 1 ]; then
  [ "$SETUP" -eq 0 ] && [ "$CREATE_AVD" -eq 0 ] && [ "$SKIP_EMULATOR" -eq 0 ] \
    && [ "$SKIP_DEVMODE" -eq 0 ] \
    || { echo "--phone can't be combined with emulator options" >&2; exit 2; }
  if [ -n "$PHONE_IP" ]; then
    # Network: no adb at all. The DHU dials Android Auto's head unit server
    # on the phone directly.
    case "$PHONE_IP" in *:*) target="$PHONE_IP" ;; *) target="$PHONE_IP:5277" ;; esac
    cat <<EOF
==> phone mode over the network: $target (no adb)
    On the phone: Android Auto menu (⋮) → "Start head unit server".
EOF
    launch_dhu "phone" "$target" || {
      echo "    If the phone's head unit server is running, it may only accept" >&2
      echo "    connections from the phone itself. Use --phone (adb forward)," >&2
      echo "    over USB or wireless debugging." >&2
      exit 3; }
    echo
    echo "Ready. Open RoadTripRadar from the head unit's launcher."
    echo "Stop with: $0 --phone --stop"
    exit 0
  fi
  serial="${RCD_PHONE_SERIAL:-}"
  if [ -z "$serial" ]; then
    phones=$("$ADB" devices 2>/dev/null | awk 'NR>1 && $2=="device" && $1 !~ /^emulator-/ {print $1}')
    count=$(printf '%s' "$phones" | grep -c . || true)
    if [ "$count" -eq 0 ]; then
      echo "No phone found. Plug it in by USB, enable USB debugging, and accept" >&2
      echo "this computer's prompt on the phone. ('$ADB devices' should list it.)" >&2
      exit 1
    elif [ "$count" -gt 1 ]; then
      echo "More than one phone attached:" >&2
      printf '    %s\n' $phones >&2
      echo "Pick one with RCD_PHONE_SERIAL=<serial>." >&2
      exit 1
    fi
    serial="$phones"
  fi
  cat <<EOF
==> phone mode: $serial
    On the phone, if you haven't already:
      1. Android Auto settings: tap "Version and permission info" 10 times, OK.
      2. Android Auto menu (⋮): "Start head unit server".
      3. Install RoadTripRadar from Android Studio.
EOF
  echo "==> forwarding tcp:5277 to the phone's head unit server"
  "$ADB" -s "$serial" forward tcp:5277 tcp:5277 \
    || { echo "port forward failed" >&2; exit 1; }
  launch_dhu "phone" || exit 3
  echo
  echo "Ready. Open RoadTripRadar from the head unit's launcher."
  echo "Stop with: $0 --phone --stop"
  exit 0
fi

# --- Emulator-only safety guards ---------------------------------------------
# This skill issues destructive adb commands (install-multiple, pm uninstall,
# reboot, settings put, UI taps, system-file writes via overlayfs) and forwards
# ports. It must NEVER touch a real phone. Two checks enforce that:
#
#   assert_no_real_devices  — call before any adb command. Refuses if even
#                             one non-emulator (USB / TCP-attached phone) is
#                             connected, regardless of ANDROID_SERIAL, so a
#                             bare `adb` command can never misroute to a phone.
#   assert_single_emulator  — call once the AVD is booted. Requires exactly
#                             one booted emulator (so bare `adb` doesn't hit
#                             "more than one device") AND verifies
#                             ro.kernel.qemu=1, the kernel-level proof that the
#                             target is actually emulated.
# adb devices prints "serial\tstate" rows after a header; emulator serials
# are "emulator-NNNN", everything else (USB serials, host:port TCP) is a real
# or network-attached phone.
assert_no_real_devices() {
  local real=""
  while IFS=$'\t' read -r serial state; do
    case "$state" in device|offline|unauthorized) ;; *) continue ;; esac
    [[ "$serial" == emulator-* ]] || real="$real $serial"
  done < <("$ADB" devices 2>/dev/null | tail -n +2)
  if [ -n "$real" ]; then
    echo "REFUSING TO RUN: non-emulator adb device(s) attached:$real" >&2
    echo "This skill only operates on emulators — it installs packages, toggles" >&2
    echo "system settings, writes system files via overlayfs, and reboots via" >&2
    echo "adb, which must never hit a real phone." >&2
    echo "Disconnect the device(s) (or 'adb disconnect <host:port>') and re-run." >&2
    exit 1
  fi
}

assert_single_emulator() {
  local emu_count=0 serial="" real="" qemu
  while IFS=$'\t' read -r s state; do
    case "$state" in device) ;; *) continue ;; esac
    if [[ "$s" == emulator-* ]]; then
      emu_count=$((emu_count+1)); serial="$s"
    else
      real="$real $s"
    fi
  done < <("$ADB" devices 2>/dev/null | tail -n +2)
  if [ -n "$real" ]; then
    echo "REFUSING TO RUN: non-emulator adb device(s) attached:$real" >&2
    echo "Disconnect them (or 'adb disconnect <host:port>') before continuing." >&2
    exit 1
  fi
  [ "$emu_count" -ge 1 ] || { echo "No booted emulator attached — expected exactly one." >&2; exit 1; }
  [ "$emu_count" -eq 1 ] || {
    echo "Expected exactly one booted emulator, found $emu_count. Bare 'adb'" >&2
    echo "commands would be ambiguous. Stop the extras or set ANDROID_SERIAL to one." >&2
    exit 1; }
  qemu=$("$ADB" shell getprop ro.kernel.qemu 2>/dev/null | tr -d '\r')
  if [ "$qemu" != "1" ]; then
    echo "REFUSING TO RUN: $serial is not qemu-emulated (ro.kernel.qemu=${qemu:-<empty>})." >&2
    echo "This skill only operates on emulators." >&2
    exit 1
  fi
  echo "==> verified emulator-only: $serial (ro.kernel.qemu=1)"
}

# Run the cheap pre-check once, up front, for every mode (setup + per-run).
# (`--stop` already exited above, so teardown is never blocked by this.)
assert_no_real_devices

# --- Emulator launch / lifecycle helpers --------------------------------------
# GPU/window mode: defaults to `-gpu host` on DISPLAY=:0 (the user's X session,
# where the emulator window and DHU are visible). Set EMU_HEADLESS=1 to boot
# headless with swiftshader — used when there is no usable X server (e.g. a
# headless agent context missing Qt's libxcb-cursor). adb-driven flows work
# either way; only the visible window differs.
emu_gpu_flags() {
  if [ "${EMU_HEADLESS:-0}" = "1" ]; then
    echo "-no-window -gpu swiftshader_indirect"
  else
    echo "-gpu host"
  fi
}
# A crashed or SIGKILLed emulator leaves a `multiinstance.lock` under its
# ~/.android/avd/<AVD>.avd/ dir. The next launch then FATALs with
# "Running multiple emulators with the same AVD is an experimental feature.
# Please use -read-only flag" — and the check is GLOBAL (any AVD's stale lock
# blocks ALL new launches, not just that AVD's). If no emulator is currently
# attached to adb, every multiinstance.lock is stale; remove them so the
# launch can proceed. Safe: a genuinely-running emulator shows up in
# `adb devices`, so we only clear when nothing is attached.
clear_stale_emulator_locks() {
  if ! "$ADB" devices 2>/dev/null | grep -q '^emulator-'; then
    find "$HOME/.android/avd" -maxdepth 2 -name multiinstance.lock -delete 2>/dev/null || true
  fi
}
# Launch the AVD and block until sys.boot_completed=1.
#
# -writable-system is REQUIRED for the API 35 setup path: it disables verity
# and sets up an overlayfs on /system + /product so we can (a) delete the
# platform AA stub and (b) drop the real AA in as a system priv-app. The
# overlay persists in a scratch partition, but it is only MOUNTED on boots
# launched with -writable-system — so EVERY emulator launch (setup AND
# per-run) must carry the flag, or the system-priv-app AA vanishes and the
# projection role no longer applies. We do NOT pass -wipe-data: that would
# wipe /data (uninstalling the real AA, dropping the role grant and runtime
# perms) and break the idempotent re-run. To start fresh, wipe the AVD
# manually (`$EMULATOR_BIN -avd $AVD -wipe-data` or the AVD manager) once,
# THEN run `--setup`.
launch_emulator_and_wait() {  # launch_emulator_and_wait [reason]
  local reason="${1:-}"
  [ -n "$reason" ] && reason=" ($reason)"
  echo "==> launching emulator (AVD=$AVD)${reason} on DISPLAY=${DISPLAY:-:0}"
  clear_stale_emulator_locks
  DISPLAY="${DISPLAY:-:0}" setsid "$EMULATOR_BIN" -avd "$AVD" \
    -no-boot-anim -no-snapshot -no-snapshot-load -no-snapshot-save \
    -writable-system \
    $(emu_gpu_flags) -accel auto -partition-size 2048 -no-metrics \
    >"$SHOTS_DIR/emulator.log" 2>&1 < /dev/null &
  disown
  "$ADB" wait-for-device
  local b=""
  for i in $(seq 1 180); do
    b=$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
    [ "$b" = "1" ] && { echo "    booted after ~$((i*10))s"; break; }
    sleep 10
  done
  [ "$b" = "1" ] || { echo "emulator did not boot (see $SHOTS_DIR/emulator.log)" >&2; exit 1; }
}

# --- AVD creation --------------------------------------------------------------
# Install the SDK command-line tools (sdkmanager/avdmanager) if they're missing.
# Android Studio doesn't install them by default.
ensure_cmdline_tools() {
  [ -x "$ANDROID_SDK/cmdline-tools/latest/bin/avdmanager" ] && return 0
  echo "==> installing the SDK command-line tools into $ANDROID_SDK/cmdline-tools/latest"
  local tmp; tmp=$(mktemp -d)
  curl -fsSL -o "$tmp/cmdline-tools.zip" "$CMDLINE_TOOLS_URL" \
    || { echo "    download failed: $CMDLINE_TOOLS_URL" >&2; rm -rf "$tmp"; exit 1; }
  unzip -q "$tmp/cmdline-tools.zip" -d "$tmp"
  mkdir -p "$ANDROID_SDK/cmdline-tools"
  mv "$tmp/cmdline-tools" "$ANDROID_SDK/cmdline-tools/latest"
  rm -rf "$tmp"
}

# Make sure $AVD exists and is on a rootable google_apis image. Creates it (and
# downloads its system image) if missing. Never modifies an existing AVD: if one
# with this name is on another image, stop and say so.
ensure_avd() {
  local ini="$AVD_HOME/$AVD.ini"
  if [ -f "$ini" ]; then
    local dir sysdir
    dir=$(sed -n 's/^path=//p' "$ini")
    sysdir=$(sed -n 's/^image\.sysdir\.1 *= *//p' "$dir/config.ini" 2>/dev/null)
    case "$sysdir" in
      */google_apis/*) echo "==> using AVD $AVD ($sysdir)"; return 0 ;;
    esac
    echo "AVD '$AVD' uses '${sysdir:-unknown image}', which can't be rooted." >&2
    echo "It needs a 'Google APIs' image ($AVD_IMAGE). Change its image in" >&2
    echo "Android Studio's Device Manager, or unset RCD_AVD to let this script" >&2
    echo "create its own AVD." >&2
    exit 1
  fi
  ensure_cmdline_tools
  local bin="$ANDROID_SDK/cmdline-tools/latest/bin"
  echo "==> downloading $AVD_IMAGE (one-time, ~1.5 GB)"
  "$bin/sdkmanager" --sdk_root="$ANDROID_SDK" "$AVD_IMAGE" "emulator" "platform-tools" \
    || { echo "    sdkmanager failed. If it asked you to accept a licence, run:" >&2
         echo "      $bin/sdkmanager --sdk_root=$ANDROID_SDK --licenses" >&2
         exit 1; }
  local device=medium_phone
  "$bin/avdmanager" list device -c 2>/dev/null | grep -qx medium_phone || device=pixel_6
  echo "==> creating AVD $AVD ($device, $AVD_IMAGE)"
  echo no | "$bin/avdmanager" create avd -n "$AVD" -k "$AVD_IMAGE" -d "$device" \
    || { echo "    avdmanager create avd failed" >&2; exit 1; }
}

stop_emulator() {
  echo "==> stopping emulator"
  "$ADB" emu kill 2>/dev/null || true
  for _ in $(seq 1 30); do
    "$ADB" get-state >/dev/null 2>&1 || break
    sleep 1
  done
  sleep 2
}

# Reboot the AVD and block until it's back up, then re-root adb. Used by the
# setup steps that need PMS to re-scan /product (after deleting the stub, after
# dropping the priv-app AA) so the package flags update.
reboot_and_wait() {
  echo "==> rebooting AVD to apply changes"
  "$ADB" shell "reboot" >/dev/null 2>&1 || true
  sleep 2
  "$ADB" wait-for-device
  local b=""
  for i in $(seq 1 90); do
    b=$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
    [ "$b" = "1" ] && { echo "    rebooted after ~$((i*5))s"; break; }
    sleep 5
  done
  [ "$b" = "1" ] || { echo "AVD did not come back after reboot" >&2; exit 1; }
  become_root
}

# retry_quiet <tries> <cmd...>: run cmd once a second until it succeeds.
retry_quiet() {
  local n="$1"; shift
  for _ in $(seq 1 "$n"); do "$@" && return 0; sleep 1; done
  return 1
}

# Restart adbd as root and wait until it really is root. `adb root` restarts adbd,
# so the device drops off adb for a moment; commands sent in that window fail
# silently. Fails loudly on images that can't be rooted (google_apis_playstore
# and other production builds), instead of letting the remount step fail vaguely.
become_root() {
  local out uid=""
  for _ in $(seq 1 10); do
    out=$("$ADB" root 2>&1 || true)
    "$ADB" wait-for-device
    uid=$("$ADB" shell id -u 2>/dev/null | tr -d '\r')
    [ "$uid" = "0" ] && return 0
    sleep 2
  done
  echo "    FAILED to get root on the emulator. adb root said:" >&2
  printf '%s\n' "$out" | sed 's/^/      /' >&2
  echo "    This image can't be rooted. Use an AVD on a 'Google APIs' image (not" >&2
  echo "    'Google Play'): system-images;android-36.1;google_apis;x86_64." >&2
  exit 1
}

# Run `adb remount` and print what it said, so a failure shows its reason.
remount_verbose() {
  local out
  out=$("$ADB" remount 2>&1 || true)
  printf '%s\n' "$out" | sed 's/^/      remount: /'
}

product_writable() {
  "$ADB" shell "touch /product/.rwtest && rm -f /product/.rwtest" >/dev/null 2>&1
}

# Ensure /product is writable via the -writable-system overlay. `adb remount`
# on a fresh -writable-system boot sets up the overlay but says "reboot for
# changes to take effect" — /product is NOT writable until that reboot lands.
# So: remount, probe by touching a file in /product; if it fails, reboot and
# remount again. Idempotent — a 2nd run with the overlay already live probes
# successfully and returns immediately. Errors out with a clear hint if the
# emulator was launched WITHOUT -writable-system (remount can't help then).
ensure_overlay_rw() {
  become_root
  remount_verbose
  if product_writable; then
    echo "    /product is writable (overlay active)"
    return 0
  fi
  echo "    /product not writable after remount — rebooting to activate the overlay"
  reboot_and_wait
  remount_verbose
  if product_writable; then
    echo "    /product is writable after reboot"
    return 0
  fi
  echo "    FAILED to make /product writable (see the remount output above)." >&2
  echo "    Was the emulator launched with -writable-system? This script adds it" >&2
  echo "    automatically when IT launches the AVD; if you booted the AVD yourself," >&2
  echo "    relaunch with:  $EMULATOR_BIN -avd $AVD -writable-system -no-snapshot" >&2
  exit 1
}

# --- UI navigation helpers (used by the dev-mode flow)
# Dump the on-screen UI hierarchy to a host file, find a node by text, tap it.
dump_ui() { "$ADB" shell uiautomator dump >/dev/null 2>&1; "$ADB" pull /sdcard/window_dump.xml "$1" >/dev/null 2>&1; }
tap_text() {  # tap_text <file> <text-substring>
  dump_ui "$1"
  local c; c=$(python3 "$SKILL_DIR/find_node.py" "$1" "$2") || { echo "    [$2] NOT FOUND" >&2; return 1; }
  echo "    [$2] @ $c -> tap"
  "$ADB" shell input tap $c
}
tap_desc() {  # tap_desc <file> <content-desc-substring>
  dump_ui "$1"
  local c; c=$(python3 "$SKILL_DIR/find_node.py" "$1" "$2" --desc) || { echo "    [desc:$2] NOT FOUND" >&2; return 1; }
  echo "    [desc:$2] @ $c -> tap"
  "$ADB" shell input tap $c
}

# Read the REAL (in /data/app) AA install's versionName + installerPackageName.
# `dumpsys package` reports BOTH the real install (codePath=/data/app/...) and
# any system stub (codePath=/product/...). We want the real one. Empty if the
# real AA isn't installed.
aa_real_version() {
  "$ADB" shell dumpsys package "$AA_PKG" 2>/dev/null \
    | awk '
        /^[[:space:]]*codePath=\/data\/app\// { found_real=1; next }
        found_real && /versionName=/ { gsub(/\r/,""); sub(/^[[:space:]]*versionName=/,""); print; exit }
      '
}
aa_real_installer() {
  "$ADB" shell dumpsys package "$AA_PKG" 2>/dev/null \
    | awk '
        /^[[:space:]]*codePath=\/data\/app\// { found_real=1; next }
        found_real && /installerPackageName=/ { gsub(/\r/,""); sub(/^[[:space:]]*installerPackageName=/,""); print; exit }
      '
}

# --- One-time AVD setup (idempotent) -----------------------------------------
# The API 35 path: no Magisk, no aa4mg module, no ramdisk patching. `adb root`
# works directly on the google_apis userdebug image. The six steps:
#   1. writable /product via -writable-system overlayfs (adb root + remount)
#   2. remove the platform AA stub from /product/priv-app + reboot so PMS
#      deregisters it (else the real APK rejects with INSTALL_FAILED_UPDATE_INCOMPATIBLE)
#   3. install the real AA APK (base + x86_64 + en + xxhdpi splits) with the
#      `-i com.android.vending` installer trick so AA enables full features
#   4. grant AA's runtime (dangerous) permissions so its troubleshooter doesn't
#      tear down the car-client on first DHU connect
#   5. copy the real AA's base.apk into /product/priv-app/AndroidAuto/ + reboot
#      so PMS flags it SYSTEM/PRIVILEGED — a user-installed (/data/app) AA does
#      NOT qualify for the role; a system one does
#   6. grant the SYSTEM_AUTOMOTIVE_PROJECTION role (set-bypassing-role-
#      qualification + add-role-holder). This is the permission that Android
#      15's CompanionDeviceManager checks ("Failed to register vehicle with
#      CDM" / "No 0p checker" without it); it's protection level internal|role
#      and is granted ONLY to the role holder, which must be a system app.
run_setup() {
  if [ "$SKIP_EMULATOR" -eq 0 ]; then
    launch_emulator_and_wait "for setup"
  fi
  # Confirm the attached device is exactly one qemu emulator before any adb.
  assert_single_emulator

  echo "==> [1/6] writable /product via overlayfs (adb root + remount)"
  ensure_overlay_rw

  echo "==> [2/6] remove the platform AA stub + let PMS deregister it"
  if "$ADB" shell "test -d $AA_STUB_DIR" >/dev/null 2>&1; then
    echo "    removing $AA_STUB_DIR"
    "$ADB" shell "rm -rf $AA_STUB_DIR" \
      || { echo "    rm of stub dir failed" >&2; exit 1; }
    # Belt-and-suspenders: deregister for user 0 in case pm still has it cached.
    "$ADB" shell "pm uninstall -k --user 0 $AA_PKG" >/dev/null 2>&1 || true
    echo "    rebooting so PMS re-scans /product and drops the stub registration"
    reboot_and_wait
    ensure_overlay_rw
  else
    echo "    stub dir already gone"
  fi

  echo "==> [3/6] install the real Android Auto APK (installer=com.android.vending)"
  local aa_ver aa_inst aa_code apkm="" apkm_code=0
  aa_ver=$(aa_real_version)
  aa_inst=$(aa_real_installer)
  aa_code=$("$ADB" shell dumpsys package $AA_PKG 2>/dev/null | tr -d '\r' \
            | grep -m1 -oE 'versionCode=[0-9]+' | cut -d= -f2)
  # Newest saved bundle wins: Android Auto refuses to connect ("update from
  # Google Play") once its build is too old, so drop newer .apkm files here
  # and re-run --setup to upgrade.
  apkm=$(printf '%s\n' "${APKM_GLOB[@]}" | while read -r f; do
           [ -f "$f" ] && echo "$f"; done | sort -V | tail -1)
  [ -n "$apkm" ] || { echo "    .apkm not found in $SKILL_DIR" >&2
     echo "    Download the Android Auto x86_64 .apkm from APKMirror and put it in $SKILL_DIR" >&2
     echo "    (Cloudflare blocks curl, so use a browser.)" >&2
     exit 1; }
  apkm_code=$(basename "$apkm" | grep -oE -- '-release-[0-9]+' | grep -oE '[0-9]+$' || echo 0)
  if [ -n "${aa_ver:-}" ] && [ "${aa_inst:-}" = "com.android.vending" ] \
     && [ "${aa_code:-0}" -ge "${apkm_code:-0}" ]; then
    echo "    already installed ($aa_ver)"
  else
    echo "    installing $(basename "$apkm")"
    echo "    (current=${aa_ver:-<none>} installer=${aa_inst:-<none>})"
    local extract=/tmp/rcd-aa-extract
    rm -rf "$extract" && mkdir -p "$extract"
    unzip -q -o "$apkm" -d "$extract"
    local splits=()
    for s in base split_config.x86_64 split_config.en split_config.xxhdpi; do
      [ -f "$extract/${s}.apk" ] && splits+=("$extract/${s}.apk")
    done
    [ "${#splits[@]}" -ge 2 ] || { echo "    .apkm missing expected splits" >&2; exit 1; }
    # -i com.android.vending marks it Play-Store-installed so AA enables full
    # features; -r allows replacing a prior install.
    "$ADB" install-multiple -r -i com.android.vending "${splits[@]}" \
      || { echo "    install-multiple failed" >&2
           echo "    If INSTALL_FAILED_UPDATE_INCOMPATIBLE: the platform stub is still" >&2
           echo "    registered. Reboot the AVD and re-run --setup (step 2 removes it)." >&2
           exit 1; }
    echo "    installed."
    # Refresh the system copy made in step 5 so it matches the new version.
    if "$ADB" shell "test -f $AA_PRIVAPP_DIR/base.apk" >/dev/null 2>&1; then
      ensure_overlay_rw
      "$ADB" shell "rm -f $AA_PRIVAPP_DIR/base.apk" >/dev/null 2>&1 || true
    fi
  fi

  echo "==> [4/6] grant AA runtime (dangerous) permissions"
  local granted=0 skipped=0
  for p in "${AA_RUNTIME_PERMS[@]}"; do
    if "$ADB" shell "pm grant $AA_PKG android.permission.$p" >/dev/null 2>&1; then
      granted=$((granted+1))
    else
      skipped=$((skipped+1))  # already granted, or not declared by this AA build
    fi
  done
  echo "    granted $granted, skipped $skipped (already granted / not declared)"

  echo "==> [5/6] make AA a system priv-app (so it qualifies for the projection role)"
  # A user-installed AA in /data/app is NOT a system app, so `cmd role
  # add-role-holder` rejects it with "Package does not qualify for the role".
  # Copying its base.apk into /product/priv-app (via the live overlay) and
  # rebooting makes PMS flag it SYSTEM/PRIVILEGED — the /data/app install with
  # its splits stays the running update, but the package gains the SYSTEM flag.
  local priv_base="$AA_PRIVAPP_DIR/base.apk"
  if "$ADB" shell "test -f $priv_base" >/dev/null 2>&1; then
    echo "    already present at $priv_base"
  else
    local base_path
    base_path=$("$ADB" shell "pm path $AA_PKG" 2>/dev/null | tr -d '\r' \
                | grep -m1 "base.apk" | sed 's/^package://')
    [ -n "$base_path" ] || { echo "    could not find installed base.apk via 'pm path'" >&2; exit 1; }
    echo "    copying $base_path -> $priv_base"
    ensure_overlay_rw
    "$ADB" shell "mkdir -p $AA_PRIVAPP_DIR && cp $base_path $priv_base && chmod 644 $priv_base && restorecon $priv_base" \
      || { echo "    failed to place base.apk in $AA_PRIVAPP_DIR" >&2; exit 1; }
    echo "    rebooting so PMS flags $AA_PKG as SYSTEM/PRIVILEGED"
    reboot_and_wait
    ensure_overlay_rw
  fi
  # Verify the SYSTEM flag landed. Retried: right after a reboot the package
  # manager can still be loading, and an early check gives a false warning.
  if ! retry_quiet 15 sh -c "'$ADB' shell dumpsys package $AA_PKG 2>/dev/null | tr -d '\r' | grep -qE 'flags=\[.*SYSTEM'"; then
    echo "    WARNING: $AA_PKG not flagged SYSTEM after reboot — role grant below may fail" >&2
  fi

  echo "==> [6/6] grant the SYSTEM_AUTOMOTIVE_PROJECTION role"
  # The role is what actually grants REQUEST_COMPANION_PROFILE_AUTOMOTIVE_PROJECTION
  # (protection level internal|role). set-bypassing-role-qualification lets us add
  # a holder without the usual app-qualification checks; add-role-holder is
  # idempotent-ish (we verify the holder list afterward).
  "$ADB" shell "cmd role set-bypassing-role-qualification true" >/dev/null 2>&1 || true
  local holders
  holders=$("$ADB" shell "cmd role get-role-holders $AA_ROLE" 2>/dev/null | tr -d '\r')
  if printf '%s\n' "$holders" | grep -q "$AA_PKG"; then
    echo "    role already held by $AA_PKG"
  else
    "$ADB" shell "cmd role add-role-holder $AA_ROLE $AA_PKG" \
      || { echo "    add-role-holder failed (is $AA_PKG flagged SYSTEM?)" >&2; exit 1; }
    holders=$("$ADB" shell "cmd role get-role-holders $AA_ROLE" 2>/dev/null | tr -d '\r')
    printf '%s\n' "$holders" | grep -q "$AA_PKG" \
      || { echo "    role holder not set: '$holders'" >&2; exit 1; }
    echo "    role granted to $AA_PKG"
  fi
  # Confirm the internal|role permission is now actually granted.
  if retry_quiet 15 sh -c "'$ADB' shell dumpsys package $AA_PKG 2>/dev/null | tr -d '\r' | grep -q 'REQUEST_COMPANION_PROFILE_AUTOMOTIVE_PROJECTION: granted=true'"; then
    echo "    REQUEST_COMPANION_PROFILE_AUTOMOTIVE_PROJECTION: granted=true"
  else
    echo "    WARNING: REQUEST_COMPANION_PROFILE_AUTOMOTIVE_PROJECTION not granted=true" >&2
  fi

  echo
  echo "==> setup complete: AA=$(aa_real_version), installer=$(aa_real_installer)"
  echo
  echo "    ONE MANUAL STEP: launch Android Auto on the emulator once and complete"
  echo "    its first-launch setup (consent / safety / the permission prompts it"
  echo "    surfaces). The runtime perms above are pre-granted, but AA still runs"
  echo "    its own onboarding the first time it's opened, and the head unit server"
  echo "    connects reliably only after that. Then run the per-run flow:"
  echo "        $0 --skip-emulator"
}

if [ "$CREATE_AVD" -eq 1 ]; then
  ensure_avd
  exit 0
fi

# Any path that boots the emulator needs the AVD to exist first.
[ "$SKIP_EMULATOR" -eq 1 ] || ensure_avd

if [ "$SETUP" -eq 1 ]; then
  run_setup
  exit 0
fi

# --- Emulator ----------------------------------------------------------------
if [ "$SKIP_EMULATOR" -eq 0 ]; then
  if ! "$ADB" get-state >/dev/null 2>&1; then
    echo "==> launching emulator (AVD=$AVD, window on DISPLAY=${DISPLAY:-:0})"
    echo "    First boot on a fresh AVD takes ~10-15 min under software rendering."
    echo "    See SKILL.md 'Gotchas' if boot is slow."
    clear_stale_emulator_locks
    launch_emulator_and_wait
  else
    echo "==> waiting for boot..."
    "$ADB" wait-for-device
    for i in $(seq 1 180); do
      b=$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
      [ "$b" = "1" ] && { echo "    booted after ~$((i*10))s"; break; }
      sleep 10
    done
    [ "${b:-}" = "1" ] || { echo "emulator did not report boot_completed; see $SHOTS_DIR/emulator.log" >&2; exit 1; }
  fi
fi

# Per-run flow: confirm the attached device is exactly one qemu emulator
# before any `adb shell` / install / forward lands on it.
assert_single_emulator

# Stable display + unlock.
"$ADB" shell settings put global window_animation_scale 0
"$ADB" shell settings put global transition_animation_scale 0
"$ADB" shell settings put global animator_duration_scale 0
"$ADB" shell svc power stayon true
"$ADB" shell input keyevent KEYCODE_WAKEUP 2>/dev/null || true
"$ADB" shell input swipe 540 1800 540 400 200 2>/dev/null || true

# Confirm the REAL Android Auto APK is installed (not just the system stub).
echo "    AA real versionName: $(aa_real_version || true)"
echo "    AA installer:        $(aa_real_installer || true)"
if [ -z "$(aa_real_version)" ] || [ "$(aa_real_installer)" != "com.android.vending" ]; then
  echo "Real Android Auto (com.android.vending installer) is not installed on this AVD." >&2
  echo "Run the one-time AVD setup first — see SKILL.md 'One-time AVD setup' or run:" >&2
  echo "    $0 --setup --skip-emulator" >&2
  exit 1
fi

# --- Dev mode + head unit server ---------------------------------------------
# (dump_ui / tap_text / tap_desc are defined above with the setup helpers.)

if [ "$SKIP_DEVMODE" -eq 0 ]; then
  echo "==> opening Android Auto settings"
  # Launch AA settings directly.
  "$ADB" shell am force-stop com.google.android.projection.gearhead 2>/dev/null || true
  sleep 1
  # Surface the am start result instead of hiding it — if the activity class
  # is wrong for this AA version (or AA is in a broken state), we want to see
  # "Error: Activity class {...} does not exist" rather than fail opaquely.
  rcd_start_out=$("$ADB" shell am start -n com.google.android.projection.gearhead/.companion.settings.DefaultSettingsActivity 2>&1 || true)
  if printf '%s\n' "$rcd_start_out" | grep -qiE 'Error|Exception|does not exist|Warning'; then
    echo "    am start did not launch cleanly:" >&2
    printf '%s\n' "$rcd_start_out" | sed 's/^/      /' >&2
  fi
  sleep 2.5

  # AA 17.x may show a first-launch safety/consent/onboarding screen before
  # the actual settings list. Tap through common forward buttons until we
  # land on a screen whose hierarchy contains the settings title or the
  # Version row. This is a bounded loop: a few rounds, then bail with a
  # diagnostic dump so we can see what AA actually rendered.
  rcd_aaset=/tmp/rcd_aaset.xml
  rcd_reached=0
  rcd_round=0
  while [ "$rcd_round" -lt 8 ]; do
    rcd_round=$((rcd_round + 1))
    dump_ui "$rcd_aaset"
    # We've landed in AA settings if we see either the (older) toolbar title,
    # a bottom-of-list Version/About row, OR any of the 17.1 settings rows
    # that appear at the top of the list — 17.1 dropped the toolbar title and
    # opens straight to the list ("Connection", "Startup", "Customize
    # launcher", ...). The Version row is further down, reached by the
    # scroll loop below, not by this check.
    if grep -qE 'text="Android Auto settings"|text="Version"|text="About Android Auto"|text="Connection"|text="Connect a vehicle"|text="Startup"|text="Customize launcher"' "$rcd_aaset"; then
      rcd_reached=1
      break
    fi
    # Try a forward/consent button. Tap the first one found, then re-dump.
    rcd_tapped=0
    for rcd_label in "Continue" "Get started" "Got it" "Accept" "I agree" "Agree" "OK" "Allow" "Start" "Next" "Begin"; do
      if grep -q "text=\"$rcd_label\"" "$rcd_aaset"; then
        tap_text "$rcd_aaset" "$rcd_label" || true
        rcd_tapped=1
        sleep 1.5
        break
      fi
    done
    # Nothing tappable found this round — either we're already on settings
    # (caught above) or we're stuck on a screen we don't recognize. Stop.
    [ "$rcd_tapped" = "1" ] || break
  done

  if [ "$rcd_reached" = "0" ]; then
    echo "did not reach Android Auto settings" >&2
    echo "    (after $rcd_round round(s) of tapping forward buttons)" >&2
    echo "    Visible text on screen:" >&2
    { grep -oE 'text="[^"]+"' "$rcd_aaset" 2>/dev/null || true; } \
      | grep -vE 'text=""' | head -25 | sed 's/^/      /' >&2
    echo "    am start output was:" >&2
    printf '%s\n' "$rcd_start_out" | sed 's/^/      /' >&2
    echo "    If the screen above is an AA onboarding/consent page, complete AA's" >&2
    echo "    first-launch setup manually (see the 'ONE MANUAL STEP' note from --setup)," >&2
    echo "    then re-run. Or tell me the exact button label to tap." >&2
    exit 1
  fi

  # Open the overflow menu (top-right "More options") and dump it to /tmp/rcd_ovf.xml.
  # The overflow is a content-desc node whose y depends on the AA version /
  # screen density, so find it dynamically instead of hardcoding.
  open_overflow() {
    dump_ui /tmp/rcd_ovf_entry.xml
    OVC=$(python3 "$SKILL_DIR/find_node.py" /tmp/rcd_ovf_entry.xml "More options" --desc || true)
    if [ -n "$OVC" ]; then
      "$ADB" shell input tap $OVC
    else
      # Fallback to the historically-verified top-right coord.
      echo "    (overflow not found by desc; tapping 1027 215)"
      "$ADB" shell input tap 1027 215
    fi
    sleep 1.5
    dump_ui /tmp/rcd_ovf.xml
  }

  # Developer mode survives reboots, so only enable it when the head unit server
  # items are missing from the overflow menu (i.e. the first run on a new AVD).
  open_overflow
  if grep -qE 'text="(Start|Stop) head unit server"' /tmp/rcd_ovf.xml; then
    echo "==> Android Auto developer mode already on"
  else
    echo "==> enabling Android Auto developer mode (10 taps on the AA Version row)"
    # Close the menu and reopen settings at the top of the list.
    "$ADB" shell input keyevent KEYCODE_BACK
    sleep 1
    "$ADB" shell am start -n com.google.android.projection.gearhead/.companion.settings.DefaultSettingsActivity >/dev/null 2>&1 || true
    sleep 2
    # Scroll to the About section so the version number is on screen.
    for i in 1 2 3 4 5 6 7 8; do "$ADB" shell input swipe 540 1900 540 700 250; sleep 0.4; done
    sleep 1
    dump_ui /tmp/rcd_bot.xml
    grep -q 'text="Version"' /tmp/rcd_bot.xml \
      || { echo "could not find the Version row (scrolled past?)" >&2; exit 1; }

    # 10 taps on the Version ROW. In AA 17.x the version number is rendered
    # inside the same row as the "Version" label, not as a separate text node,
    # so any tap on the row works. The 11th tap would dismiss the dialog
    # without accepting — stop at 10, then tap OK.
    VERC=$(python3 "$SKILL_DIR/find_node.py" /tmp/rcd_bot.xml "Version" \
           || python3 - <<'PY'
import re
xml=open('/tmp/rcd_bot.xml').read()
for m in re.finditer(r'<node[^>]*text="(\d+\.\d+\.\d+[^"]*)"[^>]*>',xml):
    bm=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',m.group(0))
    if bm:
        x1,y1,x2,y2=map(int,bm.groups()); print((x1+x2)//2,(y1+y2)//2); break
PY
)
    echo "    version row @ $VERC"
    for i in $(seq 1 10); do "$ADB" shell input tap $VERC; sleep 0.3; done
    sleep 1.5

    # Tap the OK button on the "Allow development settings?" dialog.
    dump_ui /tmp/rcd_dlg.xml
    grep -q 'text="Allow development settings?"' /tmp/rcd_dlg.xml \
      && echo "    dev-mode dialog appeared" \
      || echo "    (no dev-mode dialog — dev mode may already be on)"
    OKC=$(python3 "$SKILL_DIR/find_node.py" /tmp/rcd_dlg.xml "OK")
    [ -n "$OKC" ] && { "$ADB" shell input tap $OKC; echo "    tapped OK @ $OKC"; sleep 2; } || true

    open_overflow
  fi

  echo "==> starting the Android Auto head unit server"
  HUS=$(python3 "$SKILL_DIR/find_node.py" /tmp/rcd_ovf.xml "Start head unit server")
  if [ -z "$HUS" ]; then
    # If "Start head unit server" is absent but "Stop head unit server" is present,
    # the server is already running — nothing to do.
    if grep -q 'text="Stop head unit server"' /tmp/rcd_ovf.xml; then
      echo "    head unit server already running"
    else
      echo "    'Start head unit server' not in overflow — dev mode not enabled?" >&2; exit 1
    fi
  else
    echo "    Start head unit server @ $HUS -> tap"
    "$ADB" shell input tap $HUS
    sleep 2.5
  fi
fi

# Confirm the head unit server process is up (and listening on 5277).
"$ADB" shell "ps -A 2>/dev/null | grep gearhead:projection" | head -1 \
  || echo "    (warning: gearhead:projection process not found)"

# --- adb forward + DHU -------------------------------------------------------
echo "==> adb forward tcp:5277 tcp:5277"
"$ADB" forward tcp:5277 tcp:5277
"$ADB" forward --list

launch_dhu "emulator" || exit 3

cat <<EOF

Ready. DHU connected to the emulator's AA head unit server (port 5277).
Handy commands:

  $ADB shell dumpsys window | grep mCurrentFocus        # what's on the phone
  tail -f $SHOTS_DIR/dhu.log                              # DHU console
  DISPLAY=${DISPLAY:-:0} xwd -root -silent | convert xwd:- $SHOTS_DIR/shot.png
  $0 --stop                                              # tear it all down

If the DHU window shows the AA launcher, tap the RoadTripRadar entry to load
the car surface (CarAppService). The app's car package is
ca.voiditswarranty.roadtripradar.debug (debug build) — it must be installed
on the emulator first (./gradlew -Prtr.androidAuto=true :app:assembleDebug && $ADB install -r app/build/outputs/apk/debug/app-debug.apk).
EOF