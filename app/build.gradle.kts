plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.harness.mobile"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.harness.mobile"
        minSdk = 34
        targetSdk = 37
        versionCode = 1
        versionName = "1.1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}
