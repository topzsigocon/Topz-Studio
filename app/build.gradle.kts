plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    // namespace == Kotlin package of the activity code, so R resolves without imports.
    namespace = "com.topz.studio.vector"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.topz.studio"
        minSdk = 29
        targetSdk = 34
        // Minutes since 2026-01-01: always increases, so every new build installs over the old one.
        versionCode = ((System.currentTimeMillis() / 1000L - 1_767_225_600L) / 60L).toInt().coerceAtLeast(2)
        versionName = "0.37.1"
        ndk { abiFilters += listOf("arm64-v8a") }
    }
    // Permanent signing key (keystore/topz-studio.jks). Every build - debug and release - is signed with
    // it, so updates install over the previous version without uninstalling. KEEP THE REPOSITORY PRIVATE
    // and keep a backup of the .jks: with a different key Android refuses to update the app.
    signingConfigs {
        create("topz") {
            storeFile = rootProject.file("keystore/topz-studio.jks")
            storePassword = "wAV3Nvb7CNA239jEieI6n5wPAGn9"
            keyAlias = "topz"
            keyPassword = "wAV3Nvb7CNA239jEieI6n5wPAGn9"
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.getByName("topz") }
        release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("topz") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(project(":core"))
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.activity:activity-ktx:1.8.2")
    // Offline "Select subject": runs a small .onnx model that the user imports once (no internet use).
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.19.2")
}
