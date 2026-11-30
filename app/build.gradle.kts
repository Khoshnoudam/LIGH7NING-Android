plugins {
    id("com.android.application") version "9.3.1"
}

val supportedAbis = setOf("arm64-v8a", "armeabi-v7a", "x86_64")

android {
    namespace = "com.ligh7ning.vpn"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.ligh7ning.vpn"
        minSdk = 29
        targetSdk = 36
        versionCode = 3
        versionName = "0.1.0-alpha.3"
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
        jniLibs.keepDebugSymbols += setOf("**/libaether.so", "**/libpsiphon.so")
    }
}

dependencies {
    implementation(files("vendor/hev-socks5-tunnel.aar"))
    testImplementation("junit:junit:4.13.2")
}

tasks.named("preBuild") {
    doFirst {
        check(file("vendor/hev-socks5-tunnel.aar").isFile &&
            supportedAbis.all { abi ->
                file("vendor/jni/$abi/libaether.so").isFile && file("vendor/jni/$abi/libpsiphon.so").isFile
            } &&
            file("vendor/assets/psiphon-servers.txt").isFile) {
            "Run python3 tools/prepare-engines.py from the project root before building."
        }
    }
}
