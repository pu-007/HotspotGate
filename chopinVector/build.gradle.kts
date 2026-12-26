plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.hotspotgate.chopindhcp"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.hotspotgate.chopindhcp"
        minSdk = 26
        targetSdk = 33
        versionCode = 10
        versionName = "1.3.2"
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    compileOnly(files("libs/api-82.jar"))
}
