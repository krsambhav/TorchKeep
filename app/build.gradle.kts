plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.captaintorch.vault"
    compileSdk = 36

    defaultConfig {
        applicationId = "in.captaintorch.vault"
        // 30+: Keystore keys that accept fingerprint OR screen lock per use (CryptoObject + device credential)
        minSdk = 30
        targetSdk = 36
        versionCode = 31
        versionName = "1.2.0"
        // ML Kit text recognition ships native code; phones only (keeps the APK smaller)
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "ALLOW_SCREENSHOTS", "false")
        }
        release {
            buildConfigField("boolean", "ALLOW_SCREENSHOTS", "false")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Screenshot build for the Play listing only: separate app ID (never touches the real vault)
        // and screenshots allowed. Debug-signed. Never upload this one.
        create("shots") {
            initWith(getByName("release"))
            applicationIdSuffix = ".shots"
            versionNameSuffix = "-shots"
            buildConfigField("boolean", "ALLOW_SCREENSHOTS", "true")
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(bom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.biometric:biometric:1.1.0")
    // Bundled on-device OCR for "scan card from photo" (model inside the APK, no download)
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Bundled barcode / QR reader for gift card photos (model inside the APK, no download)
    implementation("com.google.mlkit:barcode-scanning:17.3.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303") // real org.json for JVM unit tests (Android stubs it)
}
