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

    private val driverQuery = """<package android:name="io.github.chrisvobi.akoe.driver" />"""
    private val listener = "io.github.chrisvobi.akoe.core.AkoeRunListener"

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

        assertTrue(output, "listener=my.Listener,$listener" in output)
        assertTrue(output, "dep=io.github.chrisvobi.akoe:akoe-compose:$AKOE_VERSION" in output)
        assertTrue(output, "dep=io.github.chrisvobi.akoe:akoe-driver:$AKOE_VERSION" in output)
        assertTrue(mergedManifest("debug").readText().contains(driverQuery))
        assertFalse(mergedManifest("release").readText().contains(driverQuery))
    }

    @Test
    fun followsACustomTestBuildTypeAndKeepsAnExistingListener() {
        project(
            android = """
                testBuildType = "release"
                defaultConfig { testInstrumentationRunnerArguments["listener"] = "my.L, $listener" }
            """.trimIndent(),
            extra = """
                tasks.register("akoeSetup") {
                    val args = android.defaultConfig.testInstrumentationRunnerArguments
                    doLast { println("listener=" + args["listener"]) }
                }
            """.trimIndent(),
        )

        val output = run("akoeSetup", "processDebugManifest", "processReleaseManifest").output

        assertTrue(output, output.lines().any { it.trim() == "listener=my.L, $listener" })
        assertTrue(mergedManifest("release").readText().contains(driverQuery))
        assertFalse(mergedManifest("debug").readText().contains(driverQuery))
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

    private fun mergedManifest(variant: String) = dir.root.walk()
        .first { it.name == "AndroidManifest.xml" && it.path.contains("merged_manifest${File.separator}$variant") }
}
