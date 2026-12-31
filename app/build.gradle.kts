plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.afiq.italeem"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.afiq.italeem"
        minSdk = 26
        targetSdk = 34
        versionCode = 11
        versionName = "1.5.0.1"
    }

    // Google Drive sign-in checks the app's signing-key SHA-1. The debug key GitHub Actions generates changes on every
    // run, so copy your own debug.keystore (alias androiddebugkey, password android) to the repo root as
    // italeem.keystore and every build, local or CI, gets the same SHA-1.
    val sharedKey = rootProject.file("italeem.keystore")
    signingConfigs {
        if (sharedKey.exists()) create("shared") {
            storeFile = sharedKey
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Signed with the debug key so the release APK installs directly (sideloading).
            signingConfig = if (sharedKey.exists()) signingConfigs.getByName("shared") else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.02")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.navigation:navigation-compose:2.8.2")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("io.coil-kt:coil-compose:2.7.0")

    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.glance:glance-appwidget:1.1.0")
    // Google Drive sign-in (Authorization API; matched to your Android OAuth client by package name + SHA-1)
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    // Reads the text of a study plan PDF (Study Plan Tracker)
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
}