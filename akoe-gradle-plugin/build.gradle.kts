import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import java.util.Properties

plugins {
    `java-gradle-plugin`
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.detekt)
}

group = "io.github.chrisvobi.akoe"
version = Properties().apply { file("../gradle.properties").reader().use(::load) }.getProperty("VERSION_NAME")

gradlePlugin {
    plugins.create("akoe") {
        id = "io.github.chrisvobi.akoe"
        implementationClass = "io.github.chrisvobi.akoe.gradle.AkoePlugin"
    }
}

val akoeVersion = version.toString()
val generateVersion = tasks.register("generateVersion") {
    val out = layout.buildDirectory.dir("generated/akoe-version")
    inputs.property("version", akoeVersion)
    outputs.dir(out)
    doLast {
        val dir = out.get().asFile.apply { deleteRecursively() }
        val file = dir.resolve("io/github/chrisvobi/akoe/gradle/AkoeVersion.kt").apply { parentFile.mkdirs() }
        file.writeText("package io.github.chrisvobi.akoe.gradle\n\ninternal const val AKOE_VERSION = \"$akoeVersion\"\n")
    }
}

kotlin {
    sourceSets.main { kotlin.srcDir(generateVersion) }
    coreLibrariesVersion = "2.0.20"
    // Why: Gradle 8.11, the oldest the plugin supports, ships Kotlin 2.0 to plugins.
    compilerOptions {
        apiVersion.set(KotlinVersion.KOTLIN_2_0)
        languageVersion.set(KotlinVersion.KOTLIN_2_0)
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

val testedAgp = configurations.create("testedAgp")

dependencies {
    compileOnly(libs.android.gradle.api)
    testImplementation(libs.junit)
    testedAgp(libs.android.gradle)
    detektPlugins(libs.detekt.ktlint.wrapper)
}

tasks.pluginUnderTestMetadata { pluginClasspath.from(testedAgp) }

detekt {
    buildUponDefaultConfig.set(true)
    config.setFrom(file("../config/detekt/detekt.yml"))
}

tasks.check { dependsOn("detektMain", "detektTest") }
