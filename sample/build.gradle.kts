plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    id("io.github.chrisvobi.akoe")
}

android {
    namespace = "io.github.chrisvobi.akoe.sample"
    // Why: Compose 1.13 from the BOM needs 37.1; the published libraries stay on 36 so consumers can too.
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        applicationId = "io.github.chrisvobi.akoe.sample"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = version.toString()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.junit)
}

// Why: Akoe is not published yet, so the plugin's Maven coordinates are swapped for this build's modules.
configurations.configureEach {
    resolutionStrategy.dependencySubstitution {
        substitute(module("io.github.chrisvobi.akoe:akoe-compose")).using(project(":akoe-compose"))
    }
}
configurations.androidTestUtil { withDependencies { removeIf { it.name == "akoe-driver" } } }
dependencies {
    val driverApk = rootProject.project(":akoe-driver").layout.buildDirectory.file("outputs/apk/debug/akoe-driver-debug.apk")
    androidTestUtil(files(driverApk).builtBy(":akoe-driver:assembleDebug"))
}
