import java.util.Properties

plugins {
  id("com.android.application")
  id("org.jetbrains.kotlin.plugin.compose")
}

// The signing key lives outside the project (never in git): see README. Without it, builds use this machine's debug key.
val keys = Properties().apply {
  val f = file(System.getProperty("user.home") + "/Documents/Pettagam-keys/keystore.properties")
  if (f.exists()) f.inputStream().use { load(it) }
}

android {
  namespace = "com.pettagam.app"
  compileSdk = 37
  defaultConfig {
    applicationId = "com.pettagam.app"
    minSdk = 26
    targetSdk = 36
    versionCode = 16
    versionName = "1.0.0"
    manifestPlaceholders["appName"] = "Pettagam"
  }
  signingConfigs {
    if (keys.containsKey("storeFile")) create("pettagam") {
      storeFile = file(keys.getProperty("storeFile"))
      storePassword = keys.getProperty("storePassword")
      keyAlias = keys.getProperty("keyAlias")
      keyPassword = keys.getProperty("keyPassword")
    }
  }
  buildTypes {
    // Installs beside the real app, with its own data.
    debug {
      applicationIdSuffix = ".dev"
      manifestPlaceholders["appName"] = "Pettagam Dev"
    }
    release {
      isMinifyEnabled = false
      signingConfig = signingConfigs.findByName("pettagam") ?: signingConfigs.getByName("debug")
    }
  }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
  buildFeatures { compose = true; buildConfig = true }
  testOptions { unitTests.isReturnDefaultValues = true }
  packaging { resources.excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF" }
  lint { abortOnError = false }
}

dependencies {
  implementation(platform("androidx.compose:compose-bom:2026.09.00"))
  implementation("androidx.compose.ui:ui")
  implementation("androidx.compose.foundation:foundation")
  implementation("androidx.compose.material3:material3")
  implementation("androidx.activity:activity-compose:1.13.0")
  implementation("androidx.navigation:navigation-compose:2.10.2")
  implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
  implementation("androidx.core:core-ktx:1.19.1")
  implementation("androidx.core:core-splashscreen:1.2.0")
  implementation("androidx.fragment:fragment-ktx:1.9.1")
  implementation("androidx.biometric:biometric:1.4.0")
  implementation("androidx.exifinterface:exifinterface:1.4.2")
  implementation("androidx.sqlite:sqlite-bundled:2.7.1")
  implementation("com.google.android.gms:play-services-auth:22.0.0")
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0")
  implementation("com.squareup.okhttp3:okhttp:5.5.1")
  implementation("org.bouncycastle:bcprov-jdk18on:1.87") // scrypt, for backups the Expo app can read
  implementation("com.caverock:androidsvg-aar:1.4") // bank logos
  implementation("com.tom-roush:pdfbox-android:2.0.27.0") { exclude(group = "org.bouncycastle") } // statement PDFs; its older BouncyCastle clashes with ours and only certificate-locked PDFs need it
  testImplementation("junit:junit:4.13.2")
  testImplementation("org.json:json:20261213")
  testImplementation("androidx.sqlite:sqlite-bundled-jvm:2.7.1") // runs the real database code in unit tests
}
