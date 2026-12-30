plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val stableStorePath = System.getenv("POOLAA_KEYSTORE_PATH")
val stableStorePassword = System.getenv("POOLAA_KEYSTORE_PASSWORD")
val stableKeyAlias = System.getenv("POOLAA_KEY_ALIAS")
val stableKeyPassword = System.getenv("POOLAA_KEY_PASSWORD")
val hasStableSigning = !stableStorePath.isNullOrBlank() &&
    !stableStorePassword.isNullOrBlank() &&
    !stableKeyAlias.isNullOrBlank() &&
    !stableKeyPassword.isNullOrBlank()

android {
    namespace = "app.pool.money"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.pool.money"
        minSdk = 24
        targetSdk = 34
        versionCode = System.getenv("POOLAA_VERSION_CODE")?.toIntOrNull() ?: 4
        versionName = "0.4"
    }

    if (hasStableSigning) {
        signingConfigs {
            create("poolaamStable") {
                storeFile = file(stableStorePath!!)
                storePassword = stableStorePassword
                keyAlias = stableKeyAlias
                keyPassword = stableKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            if (hasStableSigning) signingConfig = signingConfigs.getByName("poolaamStable")
        }
        release {
            isMinifyEnabled = false
            if (hasStableSigning) signingConfig = signingConfigs.getByName("poolaamStable")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.xerial:sqlite-jdbc:3.47.2.0")
}
