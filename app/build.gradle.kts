plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val ksPath = System.getenv("ALI_KEYSTORE_PATH")?.takeIf { it.isNotBlank() && file(it).exists() }
val ksPass = System.getenv("ALI_KEYSTORE_PASSWORD")
val keyAliasEnv = System.getenv("ALI_KEY_ALIAS")
val keyPassEnv = System.getenv("ALI_KEY_PASSWORD")
val hasReleaseKeystore = ksPath != null &&
    !ksPass.isNullOrBlank() &&
    !keyAliasEnv.isNullOrBlank() &&
    !keyPassEnv.isNullOrBlank()

android {
    namespace = "com.ali.browser"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ali.browser.gecko"
        minSdk = 24
        targetSdk = 33
        versionCode = 3
        versionName = "0.2.1"

        ndk {
            abiFilters += "arm64-v8a"
        }

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = file(ksPath!!)
                storePassword = ksPass
                keyAlias = keyAliasEnv
                keyPassword = keyPassEnv
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            useLegacyPackaging = false
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.3")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Jetpack Compose + Material 3
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // موتور واقعی GeckoView (تک‌معماری arm64-v8a برای حجم و سرعت بهینه)
    implementation("org.mozilla.geckoview:geckoview-arm64-v8a:132.0.+")

    // کلاینت شبکه برای دانلود منیجر (مکث/ادامه)، ابزار هوش مصنوعی و همگام‌سازی
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}
