plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.chrisvobi.akoe.sample"
    compileSdk = 36
    defaultConfig {
        applicationId = "io.github.chrisvobi.akoe.sample"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = version.toString()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testInstrumentationRunnerArguments["listener"] = "io.github.chrisvobi.akoe.core.AkoeRunListener"
        // Why: @KnownIssue tests fail on purpose; -PknownIssues runs only them.
        val knownIssues = if (providers.gradleProperty("knownIssues").isPresent) "annotation" else "notAnnotation"
        testInstrumentationRunnerArguments[knownIssues] = "io.github.chrisvobi.akoe.sample.KnownIssue"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { optIn.add("io.github.chrisvobi.akoe.core.InternalAkoeApi") }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)

    androidTestImplementation(project(":akoe-compose"))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.junit)
}
