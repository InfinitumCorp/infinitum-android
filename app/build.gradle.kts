plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.infinitum.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.infinitum.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
        // android.util.Log must be a silent no-op in JVM unit tests (codec warning path).
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(project(":crypto"))
    implementation(project(":ontology"))
    implementation(libs.androidx.core.ktx)

    testImplementation(libs.junit)
}
