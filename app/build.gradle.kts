plugins {
    id("com.android.application")
}

val rimeSdk = providers.gradleProperty("rimeSdk").map { file(it) }
val rimeAbi = rimeSdk.orNull?.resolve("lib/arm64-v8a")
if (rimeAbi != null) {
    require(rimeAbi.resolve("librime.so").isFile &&
        rimeSdk.get().resolve("include/rime_api.h").isFile &&
        rimeSdk.get().resolve("licenses").listFiles()?.any { it.isFile } == true) {
        "rimeSdk must contain include/rime_api.h, lib/arm64-v8a/librime.so and licenses/"
    }
}

android {
    namespace = "io.github.bhzhao19.minitinyasr"
    compileSdk = 35
    buildToolsVersion = "36.0.0"
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "io.github.bhzhao19.minitinyasr"
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "0.1.5"
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild.cmake {
            arguments += "-DANDROID_STL=none"
            arguments += "-DRIME_SDK=${rimeSdk.orNull?.absolutePath.orEmpty()}"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    externalNativeBuild.cmake {
        path = file("src/main/cpp/CMakeLists.txt")
        version = "3.22.1"
    }

    if (rimeAbi != null) sourceSets["main"].jniLibs.srcDir(rimeSdk.get().resolve("lib"))
}

if (rimeSdk.isPresent) {
    val copyRimeLicenses by tasks.registering(Sync::class) {
        from(rimeSdk.get().resolve("licenses"))
        into(layout.buildDirectory.dir("generated/rime-assets/licenses/rime"))
    }
    android.sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/rime-assets"))
    tasks.named("preBuild").configure { dependsOn(copyRimeLicenses) }
}
