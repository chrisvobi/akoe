import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.dokka)
    alias(libs.plugins.maven.publish)
}

android {
    namespace = "io.github.chrisvobi.akoe.compose"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Why: StopNodesTest builds real SemanticsNodes, whose LayoutNode touches android.graphics.Paint.
    testOptions.unitTests.isReturnDefaultValues = true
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
    api(project(":akoe-core"))
    api(libs.compose.ui.test.junit4)
    constraints {
        api(libs.espresso.core) { because("ui-test-junit4 1.7.0 brings espresso-core 3.5.0") }
    }
    testImplementation(libs.junit)
    testImplementation(testFixtures(project(":akoe-core")))
}
