import com.android.build.api.variant.HostTestBuilder
import com.android.build.api.variant.ResValue

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    id("com.jaredsburrows.license")
}

androidComponents.onVariants { variant ->
    val shortcutPackage = variant.makeResValueKey("string", "lightning_shortcut_package")
    variant.resValues.put(shortcutPackage, variant.applicationId.map { ResValue(it) })
}

val installationQa = providers.gradleProperty("LIGHTNING_INSTALL_QA").orNull == "true"
val accessMode = providers.gradleProperty("LIGHTNING_ACCESS_MODE").orElse("COMMERCIAL").get()
require(accessMode == "OPEN" || accessMode == "COMMERCIAL") { "Invalid LIGHTNING_ACCESS_MODE" }
val openAccess = accessMode == "OPEN"
val openAccessAssets = rootProject.file("private-open-access")
val openAccessCatalog = openAccessAssets.resolve("lightning-open-access-locations.txt")
if (openAccess) {
    require(!installationQa && !providers.gradleProperty("ABI_FILTERS").isPresent) { "OPEN requires standalone packaging" }
    require(openAccessAssets.listFiles()?.toList() == listOf(openAccessCatalog) && openAccessCatalog.isFile &&
        openAccessCatalog.length() in 1..256_000 && openAccessCatalog.readLines().count { it.trim().startsWith("aether://") } == 27) {
        "OPEN requires the validated 27-location catalog as the only file in private-open-access"
    }
    require(!file("src/main/assets/ligh7ning-locations.txt").exists()) { "Remove the legacy build input before building OPEN" }
    androidComponents.beforeVariants(androidComponents.selector().withBuildType("release")) { variant ->
        requireNotNull(variant.hostTests[HostTestBuilder.UNIT_TEST_TYPE]).enable = true
    }
}

android {
    namespace = "com.v2ray.ang"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.ligh7ning.pattngbase"
        minSdk = 29
        targetSdk = 37
        versionCode = 774
        versionName = (project.findProperty("pattngVersion") as? String)?.takeIf { it.isNotBlank() } ?: "2.4.3-ligh7ning.12"
        manifestPlaceholders["lightningAppLabel"] = "@string/app_name"
        val accountApi = providers.gradleProperty("LIGH7NING_ACCOUNT_API").orElse("").get().trim()
        require(accountApi.none { it == '"' || it == '\\' || it.isISOControl() }) { "Invalid account API origin" }
        buildConfigField("String", "ACCOUNT_API", "\"$accountApi\"")

        val entitlementKeys = providers.gradleProperty("LIGHTNING_ENTITLEMENT_KEYS").orElse("").get().trim()
        require(entitlementKeys.matches(Regex("[A-Za-z0-9_=:,;-]*"))) { "Invalid Lightning public keys" }
        buildConfigField("String", "LIGHTNING_ENTITLEMENT_KEYS", "\"$entitlementKeys\"")
        buildConfigField("boolean", "OPEN_ACCESS", "false")
        if (openAccess) ndk.abiFilters.addAll(listOf("arm64-v8a", "armeabi-v7a", "x86_64"))

        val abiFilterList = (properties["ABI_FILTERS"] as? String)?.split(';')
        splits {
            abi {
                isEnable = !openAccess
                reset()
                if (!abiFilterList.isNullOrEmpty()) {
                    include(*abiFilterList.toTypedArray())
                } else {
                    include(
                        "arm64-v8a",
                        "armeabi-v7a",
                        "x86_64",
                        "x86"
                    )
                }
                isUniversalApk = abiFilterList.isNullOrEmpty()
            }
        }

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isDebuggable = false
            if (openAccess) {
                applicationIdSuffix = ".personal"
                versionNameSuffix = "-open-access-qa"
                buildConfigField("boolean", "OPEN_ACCESS", "true")
                buildConfigField("String", "ACCOUNT_API", "\"\"")
                buildConfigField("String", "LIGHTNING_ENTITLEMENT_KEYS", "\"\"")
                resValue("string", "lightning_personal_app_name", "Lightning Personal")
                manifestPlaceholders["lightningAppLabel"] = "@string/lightning_personal_app_name"
            } else if (installationQa) {
                applicationIdSuffix = ".installqa"
                versionNameSuffix = "-install-qa"
                resValue("string", "lightning_install_qa_app_name", "Lightning Install Test")
                manifestPlaceholders["lightningAppLabel"] = "@string/lightning_install_qa_app_name"
            }
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    flavorDimensions.add("distribution")
    productFlavors {
        create("fdroid") {
            dimension = "distribution"
            applicationIdSuffix = ".fdroid"
            buildConfigField("String", "DISTRIBUTION", "\"F-Droid\"")
        }
        create("playstore") {
            dimension = "distribution"
            buildConfigField("String", "DISTRIBUTION", "\"Play Store\"")
        }
    }

    sourceSets {
        getByName("main") {
            jniLibs.srcDirs("libs")
            assets.srcDir(rootProject.file("../design/storm-glass/packaging"))
        }
        if (openAccess) getByName("release").assets.srcDir(openAccessAssets)
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    applicationVariants.all {
        val variant = this
        val isFdroid = variant.productFlavors.any { it.name == "fdroid" }
        if (isFdroid) {
            val versionCodes =
                mapOf(
                    "armeabi-v7a" to 2, "arm64-v8a" to 1, "x86" to 4, "x86_64" to 3, "universal" to 0
                )

            variant.outputs
                .map { it as com.android.build.gradle.internal.api.ApkVariantOutputImpl }
                .forEach { output ->
                    val abi = output.getFilter("ABI") ?: "universal"
                    // PattNG: GitHub lists a release's files by name, and a version starts with a digit, which sorts
                    // before "fdroid": the F-Droid files come after the others. The app's update check finds its file
                    // by "fdroid" and the ABI anywhere in the name, see UpdateCheckerManager.getDownloadUrl.
                    output.outputFileName = "LIGH7NING_fdroid_${variant.versionName}_${abi}.apk"
                    if (versionCodes.containsKey(abi)) {
                        output.versionCodeOverride =
                            (100 * variant.versionCode + versionCodes[abi]!!).plus(5000000)
                    } else {
                        return@forEach
                    }
                }
        } else {
            val versionCodes =
                mapOf("armeabi-v7a" to 4, "arm64-v8a" to 4, "x86" to 4, "x86_64" to 4, "universal" to 4)

            variant.outputs
                .map { it as com.android.build.gradle.internal.api.ApkVariantOutputImpl }
                .forEach { output ->
                    val abi = if (output.getFilter("ABI") != null)
                        output.getFilter("ABI")
                    else
                        "universal"

                    output.outputFileName = "LIGH7NING_${variant.versionName}_${abi}.apk"
                    if (versionCodes.containsKey(abi)) {
                        output.versionCodeOverride =
                            (1000000 * versionCodes[abi]!!).plus(variant.versionCode)
                    } else {
                        return@forEach
                    }
                }
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    androidResources {
        generateLocaleConfig = false
        localeFilters += listOf(
            "en",
            "zh-rCN",
            "zh-rTW",
            "vi",
            "ru",
            "fa",
            "es",
            "ar",
            "az",
            "bn",
            "bqi-rIR"
        )
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    testOptions {
        unitTests.all {
            it.useJUnitPlatform()
            // Treat Jupiter discovery warnings as failures: JUnit 4 failed on an invalid @Test
            // method, such as one that returns a value, while Jupiter only warns and skips it.
            // The key is @API(status = EXPERIMENTAL) in JUnit 6; after a JUnit upgrade, check
            // that a temporary `@Test fun probe() = 1` still fails the unit test task.
            it.systemProperty("junit.platform.discovery.issue.severity.critical", "WARNING")
            if (openAccess && it.name == "testPlaystoreReleaseUnitTest") {
                it.systemProperty("lightning.open.catalog", openAccessCatalog.absolutePath)
            }
        }
    }

}

dependencies {
    // Core Libraries
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar", "*.jar"))))

    // AndroidX Core Libraries
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)

    // Compose Libraries
    implementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(platform(libs.androidx.compose.bom))

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.tv.material)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coil.compose)

    debugImplementation(libs.androidx.compose.ui.tooling)

    // Data and Storage Libraries
    implementation(libs.mmkv.static)
    implementation(libs.gson)
    implementation(libs.okhttp)

    // Reactive and Utility Libraries
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)

    // QR Code: CameraX + ZXing
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.compose)
    implementation(libs.core) // zxing core

    // AndroidX Lifecycle and Architecture Components
    implementation(libs.lifecycle.viewmodel.ktx)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.viewmodel.compose)

    // Background Task Libraries
    implementation(libs.work.runtime.ktx)
    implementation(libs.work.multiprocess)

    // Reorderable list
    implementation(libs.reorderable)

    // Testing Libraries
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    testImplementation(libs.mockito.core)
    testImplementation(libs.mockito.kotlin)
    testImplementation(libs.kotlinx.coroutines.test)
    coreLibraryDesugaring(libs.desugar.jdk.libs)
}
