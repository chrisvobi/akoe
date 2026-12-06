buildscript {
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.dokka)
}

allprojects {
    version = property("VERSION_NAME") as String
}

subprojects {
    apply(plugin = "dev.detekt")
    extensions.configure<dev.detekt.gradle.extensions.DetektExtension> {
        buildUponDefaultConfig.set(true)
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        source.from("src/androidTest/kotlin")
    }
    dependencies {
        "detektPlugins"(rootProject.libs.detekt.ktlint.wrapper)
    }
    tasks.matching { it.name == "check" }.configureEach {
        dependsOn(tasks.withType<dev.detekt.gradle.Detekt>().matching { it.name.startsWith("detektDebug") })
    }
}

dependencies {
    dokka(project(":akoe-core"))
    dokka(project(":akoe-compose"))
}

tasks.named("build") {
    dependsOn(gradle.includedBuild("akoe-gradle-plugin").task(":build"))
}
