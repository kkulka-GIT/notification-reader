plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.notificationreader"
    compileSdk = 36

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlinOptions {
        jvmTarget = "1.8"
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        create("preview") {
            applicationIdSuffix = ".v2"
            signingConfig = signingConfigs.getByName("debug")
            isDebuggable = false
        }
        create("standalone") {
            initWith(getByName("preview"))
            applicationIdSuffix = ".v21"
        }
    }

    defaultConfig {
        applicationId = "com.example.notificationreader"
        minSdk = 26
        targetSdk = 34
        versionCode = 4
        versionName = "2.1"
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
