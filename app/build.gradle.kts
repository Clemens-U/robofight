// Opcode Arena Android app — native Android front-end over the pure-Kotlin engine.
//
// AGP 9.0+ has built-in Kotlin, so only `com.android.application` is applied
// (org.jetbrains.kotlin.android is removed in AGP 9 and would fail the build).
// The engine is consumed as a plain JVM library dependency.
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "robofight.android"
    compileSdk = 37

    defaultConfig {
        applicationId = "robofight.android"
        minSdk = 24
        targetSdk = 36
        // Shield timing release: same engine version in both app flavors.
        versionCode = 10
        versionName = "0.8"
    }

    // Release signing is optional for source-only builds. The shell build
    // supports explicit signing inputs as well as the local default files.
    val releaseKeystore = rootProject.file(
        providers.environmentVariable("ROBOFIGHT_KEYSTORE").orElse("robofight.keystore").get(),
    )
    signingConfigs {
        if (releaseKeystore.isFile) {
            create("release") {
                val passwordFile = providers.environmentVariable("ROBOFIGHT_KEYSTORE_PASS_FILE")
                    .orElse("keystore.pass").get()
                storeFile = releaseKeystore
                storePassword = providers.environmentVariable("ROBOFIGHT_KS_PASS").orNull
                    ?.takeIf { it.isNotEmpty() }
                    ?: rootProject.file(passwordFile).readText().trim()
                keyAlias = providers.environmentVariable("ROBOFIGHT_ALIAS").orElse("robofight").get()
                keyPassword = storePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            if (releaseKeystore.isFile) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    // P1 build split (PLAN-PRO §6): one source tree -> free + Pro APKs.
    // The compile-time tier gate is the flavor source sets: src/pro/kotlin
    // (real ProArenas + Pro packs) is compiled ONLY into the pro variants;
    // src/free/kotlin provides the no-op twin, so shared code needs no
    // BuildConfig branch. PRO_BUILD stays available for diagnostics/UI.
    buildFeatures {
        buildConfig = true
    }

    flavorDimensions += "tier"
    productFlavors {
        create("free") {
            dimension = "tier"
            // applicationId stays robofight.android (unchanged listing).
            manifestPlaceholders["appLabel"] = "Opcode Arena"
            buildConfigField("boolean", "PRO_BUILD", "false")
        }
        create("pro") {
            dimension = "tier"
            applicationIdSuffix = ".pro"
            versionCode = 3
            versionName = "1.1"
            manifestPlaceholders["appLabel"] = "Opcode Arena: The Circuit"
            buildConfigField("boolean", "PRO_BUILD", "true")
        }
    }

    testOptions {
        unitTests.all { it.useJUnitPlatform() }
    }

    // Built-in Kotlin (AGP 9): configure the Kotlin compiler via the kotlin
    // extension instead of the removed kotlinOptions / jvmToolchain DSL.
}

kotlin {
    compilerOptions {
        // Match AGP's default Java jvmTarget (11) and the engine module.
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

dependencies {
    implementation(project(":engine"))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
