package io.github.chrisvobi.akoe.gradle

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AkoePluginTest {
    @get:Rule
    val dir = TemporaryFolder()

    // Why: akoe-compose is not published yet, and merging a test manifest resolves the test dependencies.
    private val unpublished =
        """configurations.configureEach { withDependencies { removeIf { it.name == "akoe-compose" } } }"""
    private val driverQuery = """<package android:name="io.github.chrisvobi.akoe.driver" />"""
    private val listener = """android:value="io.github.chrisvobi.akoe.core.AkoeRunListener""""

    @Test
    fun setsUpTheTestedBuildTypeOnly() {
        project(
            android = """defaultConfig { testInstrumentationRunnerArguments["listener"] = "my.Listener" }""",
            extra = """
                tasks.register("akoeSetup") {
                    val args = android.defaultConfig.testInstrumentationRunnerArguments
                    val deps = listOf("androidTestImplementation", "androidTestUtil")
                        .flatMap { configurations[it].dependencies }
                        .map { "${'$'}{it.group}:${'$'}{it.name}:${'$'}{it.version}" }
                    doLast { println("listener=" + args["listener"]); deps.forEach { println("dep=" + it) } }
                }
            """.trimIndent(),
        )

        val output = run("akoeSetup", "processDebugManifest", "processReleaseManifest").output

        assertTrue(output, "listener=my.Listener\n" in output.replace("\r", ""))
        assertTrue(output, "dep=io.github.chrisvobi.akoe:akoe-compose:$AKOE_VERSION" in output)
        assertTrue(output, "dep=io.github.chrisvobi.akoe:akoe-driver:$AKOE_VERSION" in output)
        assertTrue(mergedManifest("debug").readText().contains(driverQuery))
        assertFalse(mergedManifest("release").readText().contains(driverQuery))
    }

    @Test
    fun followsACustomTestBuildType() {
        project(android = """testBuildType = "release"""", extra = unpublished)

        run("processDebugManifest", "processReleaseManifest", "processReleaseAndroidTestManifest")

        assertTrue(mergedManifest("release").readText().contains(driverQuery))
        assertFalse(mergedManifest("debug").readText().contains(driverQuery))
        assertTrue(mergedManifest("releaseAndroidTest").readText().contains(listener))
    }

    @Test
    fun putsTheRunListenerInEveryTestManifestWhateverTheRunnerArgumentsSay() {
        project(
            android = """
                defaultConfig { testInstrumentationRunner = "my.Runner" }
                flavorDimensions += "tier"
                productFlavors {
                    create("free") { testInstrumentationRunnerArguments["listener"] = "my.Listener" }
                    create("paid")
                }
            """.trimIndent(),
            extra = unpublished,
        )

        run("processFreeDebugAndroidTestManifest", "processPaidDebugAndroidTestManifest")

        listOf("freeDebugAndroidTest", "paidDebugAndroidTest").forEach { variant ->
            val manifest = mergedManifest(variant).readText()
            assertTrue(manifest, """android:name="my.Runner"""" in manifest && listener in manifest)
            assertTrue(manifest, manifest.split("<instrumentation").size == 2)
        }
    }

    @Test
    fun setsTheAndroidXRunnerOnlyWhereTheAppSetsNone() {
        // Why: AGP 9 already defaults to the AndroidX runner; this brings back AGP 8's legacy default.
        dir.newFile("gradle.properties").writeText("android.default.androidx.test.runner=false")
        project(
            android = """
                flavorDimensions += "tier"
                productFlavors {
                    create("free") { testInstrumentationRunner = "my.Runner" }
                    create("paid")
                }
            """.trimIndent(),
            extra = unpublished,
        )

        run("processFreeDebugAndroidTestManifest", "processPaidDebugAndroidTestManifest")

        val free = mergedManifest("freeDebugAndroidTest").readText()
        val paid = mergedManifest("paidDebugAndroidTest").readText()
        assertTrue(free, """android:name="my.Runner"""" in free)
        assertTrue(paid, """android:name="androidx.test.runner.AndroidJUnitRunner"""" in paid)
    }

    @Test
    fun keepsARunnerDeclaredOnlyInTheTestManifest() {
        dir.newFile("gradle.properties").writeText("android.default.androidx.test.runner=false")
        project(extra = unpublished)
        File(dir.newFolder("src", "androidTest"), "AndroidManifest.xml").writeText(
            """
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                <instrumentation android:name="my.Runner" android:targetPackage="test.app" />
            </manifest>
            """.trimIndent(),
        )

        run("processDebugAndroidTestManifest")

        val manifest = mergedManifest("debugAndroidTest").readText()
        assertTrue(manifest, """android:name="my.Runner"""" in manifest && "AndroidJUnitRunner" !in manifest)
    }

    @Test
    fun refusesTestOrchestrator() {
        project(android = """testOptions { execution = "ANDROIDX_TEST_ORCHESTRATOR" }""")

        val output = run("help", fails = true).output

        assertTrue(output, "Akoe does not support Android Test Orchestrator" in output)
    }

    @Test
    fun refusesLibraryModules() {
        project(androidPlugin = "com.android.library")

        val output = run("help", fails = true).output

        assertTrue(output, "Akoe supports application modules only" in output)
    }

    @Test
    fun refusesModulesWithoutAnAndroidPlugin() {
        dir.newFile("settings.gradle.kts").writeText("")
        dir.newFile("build.gradle.kts").writeText("""plugins { `java-library`; id("io.github.chrisvobi.akoe") }""")

        val output = run("help", fails = true).output

        assertTrue(output, "Akoe supports application modules only" in output)
    }

    private fun project(androidPlugin: String = "com.android.application", android: String = "", extra: String = "") {
        dir.newFile("settings.gradle.kts").writeText(
            """dependencyResolutionManagement { repositories { google(); mavenCentral() } }""",
        )
        dir.newFile("build.gradle.kts").writeText(
            """
            |plugins {
            |    id("$androidPlugin")
            |    id("io.github.chrisvobi.akoe")
            |}
            |android {
            |    namespace = "test.app"
            |    compileSdk = 36
            |    defaultConfig { minSdk = 26 }
            |    $android
            |}
            |$extra
            """.trimMargin(),
        )
        File(dir.newFolder("src", "main"), "AndroidManifest.xml").writeText("<manifest />")
        File("../local.properties").takeIf { it.exists() }?.copyTo(File(dir.root, "local.properties"))
    }

    private fun run(vararg tasks: String, fails: Boolean = false): BuildResult {
        val runner = GradleRunner.create().withProjectDir(dir.root).withPluginClasspath().withArguments(*tasks)
        return if (fails) runner.buildAndFail() else runner.build()
    }

    private fun mergedManifest(variant: String): File {
        val folder = "merged_manifest${File.separator}$variant${File.separator}"
        return dir.root.walk().first { it.name == "AndroidManifest.xml" && folder in it.path }
    }
}
