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
    namespace = "com.aaronhrndz.ultraremapper.companion"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.aaronhrndz.ultraremapper"
        minSdk = 26
        targetSdk = 34
        versionCode = 356
        versionName = "3.3.1"

        buildConfigField("String", "FORGEJO_OTA_TOKEN", "\"$forgejoOtaToken\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)

    // Jetpack Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)

    // Wearable DataLayer
    implementation(libs.play.services.wearable)

    // LibADB Android (TLS 1.3 / Pair / Connect / Wireless Debugging)
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.81")

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
