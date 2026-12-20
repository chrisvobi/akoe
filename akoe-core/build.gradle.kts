import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.dokka)
    alias(libs.plugins.maven.publish)
}

android {
    namespace = "io.github.chrisvobi.akoe.core"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    testFixtures { enable = true }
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
        optIn.add("io.github.chrisvobi.akoe.core.InternalAkoeApi")
    }
}

detekt {
    config.from(rootProject.file("config/detekt/detekt-library.yml"))
}

dependencies {
    api(libs.junit)
    implementation(libs.androidx.test.runner)
    testImplementation(libs.json)
}

afterEvaluate {
    components.named<AdhocComponentWithVariants>("release") {
        listOf("Api", "Runtime").forEach {
            withVariantsFromConfiguration(configurations["releaseTestFixturesVariantRelease${it}Publication"]) { skip() }
        }
    }
}
