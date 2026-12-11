plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.infinitum.metatron"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.infinitum.metatron"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Public values only. Override with -P or ~/.gradle/gradle.properties.
        // The Amplitude key is PUBLIC (client-side); the Secret key is never used in apps.
        buildConfigField("String", "CUMULUS_ISSUER", "\"${providers.gradleProperty("cumulus.issuer").getOrElse("https://id.cumuluscloud.app")}\"")
        buildConfigField("String", "CUMULUS_CLIENT_ID", "\"metatron-android\"")
        buildConfigField("String", "AMPLITUDE_API_KEY", "\"${providers.gradleProperty("amplitude.apiKey").getOrElse("")}\"")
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

    buildTypes {
        debug {
            // Debug signing only. No keystores in this repository.
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(project(":core:designsystem"))
    implementation(project(":core:auth"))
    implementation(project(":core:network"))
    implementation(project(":core:wallet"))
    implementation(project(":core:ai"))
    implementation(project(":core:analytics"))
    implementation(project(":core:session"))

    testImplementation(libs.junit)

    // On-device smoke test: launch, recreate and background/foreground the activity without a crash.
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
