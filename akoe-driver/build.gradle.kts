import java.util.concurrent.Callable

plugins {
    alias(libs.plugins.android.application)
    id("com.vanniktech.maven.publish.base")
}

val releaseKey = listOf("akoeDriverKeystore", "akoeDriverKeystorePassword", "akoeDriverKeyAlias", "akoeDriverKeyPassword")
    .map { providers.gradleProperty(it).orNull }
val hasReleaseKey = releaseKey.all { it != null }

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
    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                val (store, storePass, alias, keyPass) = releaseKey.map { it!! }
                storeFile = file(store)
                storePassword = storePass
                keyAlias = alias
                keyPassword = keyPass
            }
        }
    }
    // Why: devices refuse to update an APK signed with another key, so only the release key may ship.
    buildTypes.named("release") { signingConfig = signingConfigs.findByName("release") ?: signingConfigs["debug"] }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.json)
}

val sourcesJar = tasks.register<Jar>("sourcesJar") {
    archiveClassifier.set("sources")
    from("src/main/kotlin")
}
val javadocJar = tasks.register<Jar>("javadocJar") { archiveClassifier.set("javadoc") }

mavenPublishing { pomFromGradleProperties() }

publishing {
    publications.create<MavenPublication>("driver") {
        artifactId = "akoe-driver"
        artifact(layout.buildDirectory.file("outputs/apk/release/akoe-driver-release.apk")) {
            extension = "apk"
            builtBy(Callable { tasks.named("assembleRelease") })
        }
        artifact(sourcesJar)
        artifact(javadocJar)
        pom.packaging = "apk"
    }
}

val releaseWithoutKey = !hasReleaseKey && !version.toString().endsWith("-SNAPSHOT")
tasks.matching { it is Sign || it is AbstractPublishToMaven }.configureEach {
    val remote = this is PublishToMavenRepository
    doFirst {
        if (releaseWithoutKey || remote && !hasReleaseKey) {
            throw GradleException(
                "Publishing akoe-driver $version needs the release signing key: set akoeDriverKeystore, " +
                    "akoeDriverKeystorePassword, akoeDriverKeyAlias and akoeDriverKeyPassword in ~/.gradle/gradle.properties.",
            )
        }
    }
}
