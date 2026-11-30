plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
  namespace = "dev.sflwatch.farm"; compileSdk = 34
  defaultConfig { applicationId = "dev.sflwatch.farm"; minSdk = 30; targetSdk = 34; versionCode = 1; versionName = "1.0.0" }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
  kotlinOptions { jvmTarget = "17" }
}
dependencies {
  implementation("androidx.wear.watchface:watchface-complications-data-source-ktx:1.2.1")
  implementation("com.google.android.gms:play-services-wearable:18.2.0")
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
