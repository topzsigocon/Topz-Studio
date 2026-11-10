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
        versionCode = 1
        versionName = "0.2.0"
        ndk { abiFilters += listOf("arm64-v8a") }
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(project(":core"))
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.activity:activity-ktx:1.8.2")
}
