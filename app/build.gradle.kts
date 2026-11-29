plugins {
    id("com.android.application")
}

android {
    namespace = "com.custom.s25ultraspoof"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.custom.s25ultraspoof"
        minSdk = 33
        targetSdk = 35
        versionCode = 2
        versionName = "2.0-OneUI9"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    compileOnly("io.github.libxposed:api:101.0.0")
    compileOnly("androidx.annotation:annotation:1.9.1")
}
