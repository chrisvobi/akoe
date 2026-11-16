import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.dokka)
}

android {
    namespace = "io.github.chrisvobi.audroid.compose"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    coreLibrariesVersion = "2.1.0"
    compilerOptions {
        apiVersion.set(KotlinVersion.KOTLIN_2_1)
        languageVersion.set(KotlinVersion.KOTLIN_2_1)
    }
}

detekt {
    config.from(rootProject.file("config/detekt/detekt-library.yml"))
}

dependencies {
    api(libs.compose.ui.test.junit4)
    implementation(libs.espresso.core)
    testImplementation(libs.junit)
}
