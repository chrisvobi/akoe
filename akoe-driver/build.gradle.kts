import java.util.concurrent.Callable

plugins {
    alias(libs.plugins.android.application)
    id("com.vanniktech.maven.publish.base")
}

val releaseKey = listOf("akoeDriverKeystore", "akoeDriverKeystorePassword", "akoeDriverKeyAlias", "akoeDriverKeyPassword")
    .map { providers.gradleProperty(it).orNull?.takeIf(String::isNotBlank) }
val hasReleaseKey = releaseKey.all { it != null }

android {
    namespace = "io.github.chrisvobi.akoe.driver"
    compileSdk = 36
    defaultConfig {
        applicationId = "io.github.chrisvobi.akoe.driver"
        minSdk = 26
        targetSdk = 36
        versionName = version.toString()
        val parts = Regex("""(\d{1,3})\.(\d{1,3})\.(\d{1,3})(-SNAPSHOT)?""").matchEntire(versionName!!)
        requireNotNull(parts) { "VERSION_NAME must be X.Y.Z[-SNAPSHOT] with each part below 1000, was $versionName" }
        versionCode = parts.destructured.let { (major, minor, patch) ->
            major.toInt() * 1_000_000 + minor.toInt() * 1_000 + patch.toInt()
        }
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

val driverVersion = version.toString()
tasks.matching { it is Sign || it is AbstractPublishToMaven }.configureEach {
    val blocked = !hasReleaseKey && (this is PublishToMavenRepository || !driverVersion.endsWith("-SNAPSHOT"))
    val message = "Publishing akoe-driver $driverVersion needs the release signing key: set akoeDriverKeystore, " +
        "akoeDriverKeystorePassword, akoeDriverKeyAlias and akoeDriverKeyPassword in ~/.gradle/gradle.properties " +
        "(akoeDriverKeystore as an absolute path)."
    doFirst { if (blocked) throw GradleException(message) }
}
