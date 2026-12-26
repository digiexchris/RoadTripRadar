#define _GNU_SOURCE
#include <dlfcn.h>
#include <stdlib.h>
#include <time.h>
#include <sys/time.h>
/*
 * LD_PRELOAD shim that shifts the wall clock back by FAKE_OFFSET_SECS seconds.
 * run.sh loads it into the DHU only: the DHU rejects the phone's certificate as
 * expired ("Verify returned: certificate has expired", phone shows
 * "Communication error 14"), and the newest DHU Google ships (2.1, 2022) can't be
 * updated. Running the DHU a year in the past makes the check pass.
 */
static long off(void){ const char*s=getenv("FAKE_OFFSET_SECS"); return s?atol(s):0; }
int clock_gettime(clockid_t c, struct timespec*t){
  static int(*r)(clockid_t,struct timespec*); if(!r) r=dlsym(RTLD_NEXT,"clock_gettime");
  int rc=r(c,t); if(!rc && t && (c==CLOCK_REALTIME||c==CLOCK_REALTIME_COARSE)) t->tv_sec-=off(); return rc; }
int gettimeofday(struct timeval*tv, void*tz){
  static int(*r)(struct timeval*,void*); if(!r) r=dlsym(RTLD_NEXT,"gettimeofday");
  int rc=r(tv,tz); if(!rc && tv) tv->tv_sec-=off(); return rc; }
time_t time(time_t*t){ struct timespec ts; clock_gettime(CLOCK_REALTIME,&ts); if(t)*t=ts.tv_sec; return ts.tv_sec; }
