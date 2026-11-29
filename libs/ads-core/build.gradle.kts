plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Shared AdMob helper for the native (Compose) Spywell apps:
//   Ads.init(activity)   - consent form (UMP) then starts the Google Mobile Ads SDK
//   AdBanner(unitId)     - adaptive banner, stays hidden until an ad has loaded
// Each app keeps its own IDs in apps/<app>/ads.properties (test IDs until real ones are added).
android {
    namespace = "com.spywell.ads"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    api("com.google.android.gms:play-services-ads:23.6.0")
    api("com.google.android.ump:user-messaging-platform:3.1.0")
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.runtime:runtime")
}
