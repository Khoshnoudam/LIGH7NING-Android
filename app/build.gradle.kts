plugins {
    id("com.android.application") version "9.3.1"
}

val supportedAbis = setOf("arm64-v8a", "armeabi-v7a", "x86_64")

android {
    namespace = "com.ligh7ning.vpn"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.ligh7ning.vpn"
        minSdk = 24
        targetSdk = 36
        versionCode = 6
        versionName = "0.1.0-alpha.6"
        testInstrumentationRunner = "com.ligh7ning.vpn.AetherNetworkInstrumentation"
        ndk { abiFilters += supportedAbis }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    sourceSets.getByName("main") {
        jniLibs.srcDir("vendor/jni")
        assets.srcDir("vendor/assets")
    }
    packaging {
        jniLibs.useLegacyPackaging = true
        jniLibs.keepDebugSymbols += setOf("**/libaether*.so", "**/libpsiphon*.so", "**/liblyrebird*.so")
    }
}

dependencies {
    implementation(files("vendor/hev-socks5-tunnel.jar"))
    testImplementation("junit:junit:4.13.2")
}

tasks.named("preBuild") {
    doFirst {
        check(file("vendor/hev-socks5-tunnel.jar").isFile &&
            supportedAbis.all { abi ->
                setOf("libaether.so", "libpsiphon.so", "libaether_legacy.so", "libpsiphon_legacy.so",
                    "liblyrebird.so", "liblyrebird_legacy.so",
                    "libhev-socks5-tunnel.so").all { file("vendor/jni/$abi/$it").isFile }
            } &&
            file("vendor/assets/psiphon-servers.txt").isFile) {
            "Run python3 tools/prepare-engines.py from the project root before building."
        }
    }
}
