plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "app.lite"
    compileSdk = 34
    defaultConfig {
        applicationId = "app.lite"; minSdk = 24; targetSdk = 34
        versionCode = 5; versionName = "2.3"
        ndk { abiFilters += "arm64-v8a" }
    }
    buildTypes { release {
        isMinifyEnabled = true; isShrinkResources = false
        proguardFiles("proguard-rules.pro")
        signingConfig = signingConfigs.getByName("debug")
    } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation(files("libs/libbox.aar")) }
