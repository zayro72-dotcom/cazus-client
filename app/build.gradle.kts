plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "app.lite"
    compileSdk = 34
    defaultConfig {
        applicationId = "app.lite"; minSdk = 24; targetSdk = 34
        versionCode = 8; versionName = "2.6"
    }
    // Отдельный APK под каждую архитектуру: на телефон качается только нужная.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = false
        }
    }
    // Нативные библиотеки сжимаются внутри APK: файл меньше в разы.
    packaging {
        jniLibs { useLegacyPackaging = true }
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
