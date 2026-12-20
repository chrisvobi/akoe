import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import java.util.Properties

plugins {
    `java-gradle-plugin`
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.detekt)
    alias(libs.plugins.maven.publish)
}

val akoeProperties = Properties().apply { file("../gradle.properties").reader().use(::load) }
fun akoe(key: String): String = akoeProperties.getProperty(key)

group = akoe("GROUP")
version = akoe("VERSION_NAME")

mavenPublishing {
    publishToMavenCentral()
    signAllPublications()
    pom {
        name.set("Akoe Gradle plugin")
        description.set("Sets up an Android app module for Akoe tests: driver install, package visibility, run listener.")
        url.set(akoe("POM_URL"))
        inceptionYear.set(akoe("POM_INCEPTION_YEAR"))
        licenses {
            license {
                name.set(akoe("POM_LICENSE_NAME"))
                url.set(akoe("POM_LICENSE_URL"))
                distribution.set(akoe("POM_LICENSE_DIST"))
            }
        }
        developers {
            developer {
                id.set(akoe("POM_DEVELOPER_ID"))
                name.set(akoe("POM_DEVELOPER_NAME"))
                url.set(akoe("POM_DEVELOPER_URL"))
            }
        }
        scm {
            url.set(akoe("POM_SCM_URL"))
            connection.set(akoe("POM_SCM_CONNECTION"))
            developerConnection.set(akoe("POM_SCM_DEV_CONNECTION"))
        }
    }
}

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
