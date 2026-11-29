plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.pm.helper.packager)
}

android {
    namespace = "in.hridayan.ashell.pmhelper"

    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "in.hridayan.ashell.pmhelper"
        minSdk = 28
        targetSdk = 37
        versionCode = 1
        versionName = "1"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core:pmhelper"))
}

configurations.configureEach {
    if (name == "implementation" || name.endsWith("RuntimeClasspath") || name.endsWith("CompileClasspath")) {
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib")
    }
}
