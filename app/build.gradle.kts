plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// مفتاح التوقيع بتاع الريبو نفسه، عشان كل نسخة تتنزّل فوق اللي قبلها من غير ما تمسح التطبيق.
// (لو الملف مش موجود، الـbuild بيرجع لمفتاح الـdebug العادي.)
val stableKeystore = rootProject.file("keystore/gatekeeper.p12")

android {
    namespace = "com.alsayed.gatekeeper"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.alsayed.gatekeeper"
        minSdk = 26
        targetSdk = 35
        versionCode = 87
        versionName = "7.6.24"
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        if (stableKeystore.exists()) {
            create("stable") {
                storeFile = stableKeystore
                storeType = "PKCS12"
                storePassword = "gatekeeper"
                keyAlias = "gatekeeper"
                keyPassword = "gatekeeper"
            }
        }
    }

    buildTypes {
        debug {
            if (stableKeystore.exists()) signingConfig = signingConfigs.getByName("stable")
        }
        release {
            isMinifyEnabled = false
            if (stableKeystore.exists()) signingConfig = signingConfigs.getByName("stable")
        }
    }

    buildFeatures {
        // عشان أي حاجة في التطبيق تعرض رقم النسخة تقراه من الـbuild نفسه، مش من نص مكتوب بإيدنا.
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // NotificationManagerCompat.areNotificationsEnabled() لقراءة حالة إذن الإشعارات.
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("com.google.android.filament:filament-android:1.71.5")
    implementation("com.google.android.filament:gltfio-android:1.71.5")
    implementation("com.google.android.filament:filament-utils-android:1.71.5")
}
