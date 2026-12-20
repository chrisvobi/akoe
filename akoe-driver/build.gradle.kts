plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "io.github.chrisvobi.akoe.driver"
    compileSdk = 36
    defaultConfig {
        applicationId = "io.github.chrisvobi.akoe.driver"
        minSdk = 26
        targetSdk = 36
        versionName = version.toString()
        versionCode = versionName!!.removeSuffix("-SNAPSHOT").split('.').map(String::toInt)
            .also { require(it.size == 3) { "VERSION_NAME must be X.Y.Z[-SNAPSHOT], was $versionName" } }
            .let { (major, minor, patch) -> major * 1_000_000 + minor * 1_000 + patch }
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
