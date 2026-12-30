plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.yo.os"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.yo.os"
        minSdk = 26
        targetSdk = 35
        versionCode = 35
        versionName = "3.3.10"
    }

    signingConfigs {
        val storeFilePath = System.getenv("YOOS_RELEASE_STORE_FILE")
        val storePassword = System.getenv("YOOS_RELEASE_STORE_PASSWORD")
        val keyAlias = System.getenv("YOOS_RELEASE_KEY_ALIAS")
        val keyPassword = System.getenv("YOOS_RELEASE_KEY_PASSWORD")

        if (
            !storeFilePath.isNullOrBlank() &&
            !storePassword.isNullOrBlank() &&
            !keyAlias.isNullOrBlank() &&
            !keyPassword.isNullOrBlank()
        ) {
            create("release") {
                storeFile = file(storeFilePath)
                this.storePassword = storePassword
                this.keyAlias = keyAlias
                this.keyPassword = keyPassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = false
        }
    }

    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
}
