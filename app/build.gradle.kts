plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.isolate"
    compileSdk = 35

    val ciKeystorePath = System.getenv("ISOLATE_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
    val ciKeystoreFile = ciKeystorePath?.let { file(it) }?.takeIf { it.exists() }
    val ciVersionCode = System.getenv("CI_VERSION_CODE")?.toIntOrNull()

    signingConfigs {
        if (ciKeystoreFile != null) {
            create("persistentCi") {
                storeFile = ciKeystoreFile
                storePassword = System.getenv("ISOLATE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ISOLATE_KEY_ALIAS")
                keyPassword = System.getenv("ISOLATE_KEY_PASSWORD")
            }
        }
    }

    defaultConfig {
        applicationId = "io.github.isolate"
        minSdk = 26
        targetSdk = 35
        versionCode = ciVersionCode ?: 5
        versionName = "2.0.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (ciKeystoreFile != null) {
                signingConfig = signingConfigs.getByName("persistentCi")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ""
            if (ciKeystoreFile != null) {
                signingConfig = signingConfigs.getByName("persistentCi")
            }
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
        aidl = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    lint {
        // QUERY_ALL_PACKAGES is strictly required for listing/cloning/unfreezing apps on API 30+.
        disable += "QueryAllPackagesPermission"
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    debugImplementation(libs.androidx.compose.ui.tooling)
}
