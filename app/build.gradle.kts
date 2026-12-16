plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

// Постоянный ключ подписи: если в окружении есть keystore — подписываем им,
// иначе (локальная сборка без секретов) остаётся debug-ключ.
val keystorePath = System.getenv("LITE_KEYSTORE").orEmpty()
val hasKeystore = keystorePath.isNotEmpty() && file(keystorePath).exists()

android {
    namespace = "app.lite"
    compileSdk = 34
    defaultConfig {
        applicationId = "app.lite"; minSdk = 24; targetSdk = 34
        versionCode = 24; versionName = "4.2"
    }
    signingConfigs {
        if (hasKeystore) {
            create("lite") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("LITE_KEYSTORE_PASSWORD").orEmpty()
                keyAlias = System.getenv("LITE_KEY_ALIAS").orEmpty().ifEmpty { "lite" }
                keyPassword = System.getenv("LITE_KEY_PASSWORD").orEmpty()
                    .ifEmpty { System.getenv("LITE_KEYSTORE_PASSWORD").orEmpty() }
            }
        }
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
        isMinifyEnabled = true; isShrinkResources = true
        proguardFiles("proguard-rules.pro")
        signingConfig = if (hasKeystore) signingConfigs.getByName("lite") else signingConfigs.getByName("debug")
    } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    lint {
        // Замечания линтера печатаем в лог, но сборку из-за них не останавливаем.
        abortOnError = false
    }
}
dependencies {
    implementation(files("libs/libbox.aar"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
    implementation("com.google.zxing:core:3.5.3")
}
