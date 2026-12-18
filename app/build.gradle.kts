plugins {
  id("com.android.application")
  id("org.jetbrains.kotlin.android")
  id("org.jetbrains.kotlin.plugin.compose")
}

// Must match the package_name inside google-services.json, or push notifications stay off.
val gfAppId = "com.gurkhafury.app"
val gfVersionCode = (project.findProperty("GF_VERSION_CODE") as String?)?.toInt() ?: 1
val gfVersionName = (project.findProperty("GF_VERSION_NAME") as String?) ?: "0.1.0"

android {
  namespace = "com.gurkhafury.app"
  compileSdk = 35
  defaultConfig {
    applicationId = gfAppId
    minSdk = 26
    targetSdk = 35
    versionCode = gfVersionCode
    versionName = gfVersionName
    buildConfigField("String", "SUPABASE_URL", "\"${project.property("SUPABASE_URL")}\"")
    buildConfigField("String", "SUPABASE_ANON_KEY", "\"${project.property("SUPABASE_ANON_KEY")}\"")
    ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    externalNativeBuild { cmake { cppFlags += "-std=c++17" } }
  }
  externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }

  signingConfigs {
    // Release signing is read from the environment (GitHub secrets). Without it the build falls back to the debug key.
    val ks = System.getenv("KEYSTORE_FILE")
    if (!ks.isNullOrBlank()) create("release") {
      storeFile = file(ks)
      storePassword = System.getenv("KEYSTORE_PASSWORD")
      keyAlias = System.getenv("KEY_ALIAS")
      keyPassword = System.getenv("KEY_PASSWORD")
    }
  }
  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
    }
  }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
  kotlinOptions { jvmTarget = "17" }
  buildFeatures { compose = true; buildConfig = true }
  packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
  val bom = platform("androidx.compose:compose-bom:2024.12.01")
  implementation(bom)
  implementation("androidx.compose.material3:material3")
  implementation("androidx.compose.material:material-icons-extended")
  implementation("androidx.compose.animation:animation")
  implementation("androidx.compose.ui:ui-tooling-preview")
  debugImplementation("androidx.compose.ui:ui-tooling")
  implementation("androidx.activity:activity-compose:1.9.3")
  implementation("androidx.core:core-splashscreen:1.0.1")
  implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
  implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
  implementation("com.squareup.okhttp3:okhttp:4.12.0")
  implementation("io.coil-kt:coil-compose:2.7.0")
  implementation("io.coil-kt:coil-gif:2.7.0")
  implementation("io.livekit:livekit-android:2.32.0")
  implementation("com.google.firebase:firebase-messaging:24.1.0")
}

// Push turns on only when google-services.json is for this package
if (file("google-services.json").takeIf { it.exists() }?.readText()?.contains("\"$gfAppId\"") == true) {
  apply(plugin = "com.google.gms.google-services")
}
