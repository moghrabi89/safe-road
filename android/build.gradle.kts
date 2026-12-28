plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
    id("io.github.takahirom.roborazzi")
}

android {
    namespace = "jo.saferoad.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "jo.saferoad.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 13
        versionName = "2.0.0"
    }

    // A lasting key kept outside the repository; without one the debug key signs the APK.
    val keystore = providers.environmentVariable("SAFEROAD_KEYSTORE").orNull
    if (keystore != null) {
        signingConfigs.create("lasting") {
            storeFile = file(keystore)
            storePassword = providers.environmentVariable("SAFEROAD_KEYSTORE_PASSWORD").get()
            keyAlias = providers.environmentVariable("SAFEROAD_KEY_ALIAS").get()
            keyPassword = providers.environmentVariable("SAFEROAD_KEY_PASSWORD").get()
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (keystore != null) "lasting" else "debug")
        }
    }

    // Small downloads: one APK per processor type plus a universal one.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = true
        }
    }

    sourceSets["main"].assets.srcDir("../data")
    androidResources { noCompress += listOf("srg", "srp") }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true
        buildConfig = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
    lint { abortOnError = true }
}

dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2025.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.maplibre.gl:android-sdk:11.11.0")

    testImplementation(kotlin("test-junit"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.15.1")
    testImplementation(platform("androidx.compose:compose-bom:2025.09.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.50.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.50.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}

// UI tests rely on the debug-only test activity, so unit tests run for debug only.
androidComponents {
    beforeVariants(selector().withBuildType("release")) { it.enableUnitTest = false }
}
