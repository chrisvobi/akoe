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
    alias(libs.plugins.maven.publish) apply false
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
    plugins.withId("com.vanniktech.maven.publish.base") {
        extensions.configure<com.vanniktech.maven.publish.MavenPublishBaseExtension> {
            publishToMavenCentral()
            signAllPublications()
        }
    }
    plugins.withId("org.jetbrains.dokka") {
        extensions.configure<org.jetbrains.dokka.gradle.DokkaExtension> {
            dokkaSourceSets.configureEach {
                suppressAnnotatedWith.add("io.github.chrisvobi.akoe.core.InternalAkoeApi")
            }
        }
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

listOf("publishToMavenLocal", "publishToMavenCentral").forEach { name ->
    tasks.register(name) { dependsOn(gradle.includedBuild("akoe-gradle-plugin").task(":$name")) }
}
