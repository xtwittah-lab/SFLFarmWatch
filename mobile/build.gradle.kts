plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
  namespace = "dev.sflwatch.farm"; compileSdk = 34
  defaultConfig { applicationId = "dev.sflwatch.farm"; minSdk = 26; targetSdk = 34; versionCode = 1; versionName = "1.0.0" }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
  kotlinOptions { jvmTarget = "17" }
}
dependencies {
  implementation("com.google.android.gms:play-services-wearable:18.2.0")
  implementation("androidx.work:work-runtime-ktx:2.9.1")
  implementation("androidx.security:security-crypto:1.0.0")
  testImplementation("junit:junit:4.13.2")
  testImplementation("org.json:json:20240303")
}
