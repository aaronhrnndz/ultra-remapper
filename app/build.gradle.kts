import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val isPublicRelease = project.findProperty("publicRelease")?.toString()?.toBoolean() == true ||
    System.getenv("PUBLIC_RELEASE") == "true"
val forgejoOtaToken: String = if (isPublicRelease) {
    ""
} else {
    (localProps.getProperty("forgejo.ota.token")
        ?: System.getenv("FORGEJO_OTA_TOKEN")
        ?: "").trim()
}

android {
    namespace = "com.aaronhrndz.ultraremapper"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.aaronhrndz.ultraremapper"
        minSdk = 30
        targetSdk = 34
        versionCode = 355
        versionName = "3.3.0"

        buildConfigField("String", "FORGEJO_OTA_TOKEN", "\"$forgejoOtaToken\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        create("release") {
            storeFile = file("${rootDir}/signing/release.jks")
            storePassword = "ultraremapper"
            keyAlias = "ultraremapper"
            keyPassword = "ultraremapper"
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("debug")
            optimization {
                enable = false
            }
        }
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(libs.wear.compose.material3)
    implementation(libs.wear.compose.foundation)
    implementation(libs.wear.compose.navigation)
    implementation(libs.wear.remote.interactions)
    implementation(libs.play.services.wearable)
    implementation(libs.wear.tiles)
    implementation(libs.wear.tiles.material)
    implementation(libs.guava)
    implementation(libs.wear.watchface.complications)
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.81")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}


