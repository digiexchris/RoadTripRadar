plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Android Auto is feature-flagged out of the build until it can pass Google's
// review (see .claude/skills/run-car-dhu/SKILL.md). Off by default, so release,
// CI and F-Droid builds contain no car code, car library or Android Auto
// manifest entries. Turn it on with -Prtr.androidAuto=true, or
// rtr.androidAuto=true in ~/.gradle/gradle.properties.
val androidAuto = providers.gradleProperty("rtr.androidAuto")
    .map { it.toBoolean() }.getOrElse(false)

android {
    namespace = "ca.voiditswarranty.roadtripradar"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "ca.voiditswarranty.roadtripradar"
        minSdk = 26
        targetSdk = 36
        versionCode = 32
        versionName = "1.15.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("boolean", "ANDROID_AUTO", androidAuto.toString())
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            resValue("string", "app_name", "RoadTripRadar Dev")
            buildConfigField("int", "HARNESS_PORT", "8765")
        }
        release {
            resValue("string", "app_name", "RoadTripRadar")
            isMinifyEnabled = false
            vcsInfo.include = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }
    // Pull the merged Android resources (the manifest's @string references and the
    // car widget XML layouts) into the JVM unit-test classpath so Robolectric tests
    // can inflate layouts, resolve string resources, and read the app manifest.
    // Without this the unit tests run in `org.robolectric.default` and resource
    // lookups fail.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

}

// The car code, resources, manifest entries and tests live outside src/main and
// src/test, and are added to every variant only when the flag is on.
if (androidAuto) {
    androidComponents {
        onVariants { variant ->
            variant.sources.java?.addStaticSourceDirectory("src/androidAuto/java")
            variant.sources.res?.addStaticSourceDirectory("src/androidAuto/res")
            variant.sources.manifests.addStaticManifestFile("src/androidAuto/AndroidManifest.xml")
            (variant as? com.android.build.api.variant.HasUnitTest)?.unitTest?.sources?.java
                ?.addStaticSourceDirectory("src/testAndroidAuto/java")
        }
    }
}

val syncMakiIcons by tasks.registering(Sync::class) {
    from("${rootProject.projectDir}/libs/maki/icons")
    into("${projectDir}/src/main/assets/maki")
    include("*.svg")
}

abstract class CheckMakiIconsTask : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val makiDir: DirectoryProperty

    @TaskAction
    fun check() {
        val dir = makiDir.get().asFile
        val svgs = dir.listFiles()?.filter { it.extension == "svg" } ?: emptyList()
        if (svgs.isEmpty()) {
            throw GradleException(
                "Maki icon SVGs not found in ${dir.absolutePath}. " +
                "Run 'git submodule update --init' to fetch the maki icons."
            )
        }
        logger.lifecycle("checkMakiIcons: found ${svgs.size} SVG icons")
    }
}

val checkMakiIcons by tasks.registering(CheckMakiIconsTask::class) {
    dependsOn(syncMakiIcons)
    makiDir.set(layout.projectDirectory.dir("src/main/assets/maki"))
}

tasks.named("preBuild") { dependsOn(checkMakiIcons) }

// Ensure reproducible APK builds (deterministic ZIP ordering and no timestamps)
tasks.withType<Zip>().configureEach {
    isReproducibleFileOrder = true
    isPreserveFileTimestamps = false
}

// Disable baseline profile generation for reproducible builds
tasks.whenTaskAdded {
    if (name.contains("ArtProfile")) {
        enabled = false
    }
}

dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.maplibre.compose)
    implementation(libs.maplibre.compose.material3)
    implementation(libs.spatialk.turf)
    implementation(libs.androidsvg)
    implementation(libs.kotlinx.serialization.json)
    if (androidAuto) {
        implementation(libs.androidx.car.app)
        implementation(libs.androidx.car.app.projected)
        testImplementation(libs.androidx.car.app.testing)
    }
    testImplementation(libs.junit)
    testImplementation(libs.okhttp)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.nanohttpd)
    debugImplementation(libs.nanohttpd.websocket)
}