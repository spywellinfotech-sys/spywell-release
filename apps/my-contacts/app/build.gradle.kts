import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// One source of truth for the version: version.properties in the app root.
val versionProps = Properties().apply {
    rootProject.file("version.properties").inputStream().use { load(it) }
}

val adsProps = Properties().apply {
    rootProject.file("ads.properties").inputStream().use { load(it) }
}

android {
    namespace = "com.spywell.mycontacts"
    compileSdk = 36

    defaultConfig {
        manifestPlaceholders["adsAppId"] = adsProps.getProperty("ADMOB_APP_ID").trim()
        buildConfigField("String", "REWARDED_ID", "\"${adsProps.getProperty("REWARDED_UNIT_ID").trim()}\"")
        buildConfigField("String", "BANNER_ID", "\"${adsProps.getProperty("BANNER_UNIT_ID").trim()}\"")
        applicationId = "com.spywell.mycontacts"
        minSdk = 26
        targetSdk = 36
        versionCode = versionProps.getProperty("VERSION_CODE").trim().toInt()
        versionName = versionProps.getProperty("VERSION_NAME").trim()
    }

    // Fixed sideload key, so every APK installs over the previous one.
    signingConfigs {
        create("mycontacts") {
            storeFile = file("../signing/mycontacts.jks")
            storePassword = "mycontacts-sideload"
            keyAlias = "mycontacts"
            keyPassword = "mycontacts-sideload"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("mycontacts")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("mycontacts")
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
}

dependencies {
    implementation(project(":ads-core"))
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.runtime:runtime")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
