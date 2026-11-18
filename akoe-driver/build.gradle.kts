plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "io.github.chrisvobi.audroid.driver"
    compileSdk = 36
    defaultConfig {
        applicationId = "io.github.chrisvobi.audroid.driver"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = version.toString()
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.json)
}
