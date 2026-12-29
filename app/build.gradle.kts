import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing: env CRUSH_KEYSTORE_PROPERTIES, else ~/.crushlauncher/keystore.properties. Missing file = unsigned release.
val keystoreFile = File(
    System.getenv("CRUSH_KEYSTORE_PROPERTIES")
        ?: "${System.getProperty("user.home")}/.crushlauncher/keystore.properties"
)
val keystoreProps = Properties().apply { if (keystoreFile.exists()) keystoreFile.inputStream().use { load(it) } }

android {
    namespace = "com.crushlauncher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.crushlauncher"
        // Allow local release-signed Shield builds to preview the sidebar without enabling debugging.
        buildConfigField("boolean", "ACTIVITY_PREVIEW", (project.findProperty("activityPreview") == "true").toString())
        minSdk = 26
        targetSdk = 35
        // CI passes -PcrushVersion=1.2.3 from the release tag. versionCode = major*10000 + minor*100 + patch.
        val crushVersion = (project.findProperty("crushVersion") as String?) ?: "0.1.0"
        versionName = crushVersion
        versionCode = crushVersion.split(".").map { it.toInt() }.let { (a, b, c) ->
            require(b < 100 && c < 100) { "crushVersion $crushVersion: minor and patch must be < 100 (versionCode would collide)" }
            a * 10000 + b * 100 + c
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    signingConfigs {
        if (keystoreFile.exists()) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.tv.material)
    implementation(libs.coil.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.tvprovider)
    implementation(libs.zxing.core)
    implementation(libs.androidx.profileinstaller)

    testImplementation(libs.junit)
}
