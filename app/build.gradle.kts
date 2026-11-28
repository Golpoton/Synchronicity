import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Load local release signing credentials from root/keystore.properties (gitignored).
// Debug builds and clean repository clones without keystore.properties still build normally.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}

android {
    namespace = "com.golpoton.synchronicity"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.golpoton.synchronicity"
        // Android 13+ required for modern Wi-Fi/storage/notification permission model.
        minSdk = 33
        targetSdk = 37
        // Increment versionCode by +1 for every public release; follow SemVer (MAJOR.MINOR.PATCH) for versionName.
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    androidResources {
        localeFilters += listOf("en", "cs", "de", "es")
        generateLocaleConfig = true
    }

    // Configure release APK/AAB signing when keystore.properties and the .jks file are present.
    signingConfigs {
        val storeFilePath = keystoreProperties.getProperty("storeFile")?.takeIf { it.isNotBlank() }
        if (keystorePropertiesFile.exists() && storeFilePath != null) {
            create("release") {
                storeFile = file(storeFilePath)
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // Attach the release signing config when available so assembleRelease outputs a signed APK.
            signingConfig = signingConfigs.findByName("release")

            // AGP 9 optimized shrinking/minification; project-specific rules live in src/main/keepRules/rules.keep.
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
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
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        }
    }
}

dependencies {
    // Core Android & AppCompat
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)

    // Jetpack Compose & Material 3
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Navigation & Lifecycle
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    // Local persistence (Room + DataStore) & background scheduling (WorkManager)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)

    // EXIF date extraction for photo/video year sorting
    implementation(libs.androidx.exifinterface)

    // SMB 2/3 client & Windows/Samba share enumeration (DCE/RPC)
    implementation(libs.smbj)
    implementation(libs.dcerpc)
    implementation(libs.kotlinx.serialization.json)

    // Unit & instrumentation testing
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
