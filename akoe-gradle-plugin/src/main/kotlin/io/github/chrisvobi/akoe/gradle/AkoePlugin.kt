package io.github.chrisvobi.akoe.gradle

import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File

private const val GROUP = "io.github.chrisvobi.akoe"
private const val DRIVER_PACKAGE = "io.github.chrisvobi.akoe.driver"
private const val LISTENER = "io.github.chrisvobi.akoe.core.AkoeRunListener"
private const val RUNNER = "androidx.test.runner.AndroidJUnitRunner"

internal class AkoePlugin : Plugin<Project> {
    override fun apply(project: Project) {
        project.pluginManager.withPlugin("com.android.application") { configure(project) }
        project.afterEvaluate {
            if (!it.pluginManager.hasPlugin("com.android.application")) {
                throw GradleException(
                    "Akoe supports application modules only. Apply io.github.chrisvobi.akoe to the app module " +
                        "whose screens your tests drive.",
                )
            }
        }
    }

    private fun configure(project: Project) {
        val android = project.extensions.getByType(ApplicationAndroidComponentsExtension::class.java)
        var testBuildType = "debug"
        android.finalizeDsl { dsl ->
            if (dsl.testOptions.execution.uppercase().endsWith("TEST_ORCHESTRATOR")) {
                throw GradleException(
                    "Akoe does not support Android Test Orchestrator (testOptions.execution = " +
                        "\"${dsl.testOptions.execution}\"): it runs each test in a new process, so Akoe would " +
                        "restart TalkBack for every test. Remove testOptions.execution from this module.",
                )
            }
            testBuildType = dsl.testBuildType
            // Why: without a runner AGP 8 uses the legacy one, which crashes before the first test.
            val manifest = project.file("src/androidTest/AndroidManifest.xml")
            val config = dsl.defaultConfig
            if (config.testInstrumentationRunner == null && !manifest.declaresInstrumentation()) {
                config.testInstrumentationRunner = RUNNER
            }
        }
        val queries = manifest(
            project,
            "akoeDriverQueries",
            "generated/akoe",
            project.provider { """<queries><package android:name="$DRIVER_PACKAGE" /></queries>""" },
        )
        android.onVariants { variant ->
            if (variant.buildType == testBuildType) {
                variant.sources.manifests.addGeneratedManifestFile(queries, GeneratedManifest::manifest)
            }
            variant.androidTest?.let { test ->
                val task = "akoe${test.name.replaceFirstChar(Char::uppercase)}RunListener"
                // Why: AndroidJUnitRunner adds manifest listeners to the `listener` argument's, which can be replaced.
                val listener = manifest(
                    project,
                    task,
                    "generated/akoe/${test.name}",
                    test.instrumentationRunner.map { runner ->
                        """<instrumentation android:name="$runner">""" +
                            """<meta-data android:name="listener" android:value="$LISTENER" /></instrumentation>"""
                    },
                )
                test.sources.manifests.addGeneratedManifestFile(listener, GeneratedManifest::manifest)
            }
        }
        project.dependencies.add("androidTestImplementation", "$GROUP:akoe-compose:$AKOE_VERSION")
        project.dependencies.add("androidTestUtil", "$GROUP:akoe-driver:$AKOE_VERSION")
    }
}

private fun File.declaresInstrumentation() = exists() && "<instrumentation" in readText()

private fun manifest(project: Project, name: String, dir: String, body: Provider<String>) =
    project.tasks.register(name, GeneratedManifest::class.java) {
        it.body.set(body)
        it.manifest.set(project.layout.buildDirectory.file("$dir/AndroidManifest.xml"))
    }

@DisableCachingByDefault(because = "Writes one small file; a cache lookup costs more")
internal abstract class GeneratedManifest : DefaultTask() {
    @get:Input
    abstract val body: Property<String>

    @get:OutputFile
    abstract val manifest: RegularFileProperty

    @TaskAction
    fun write() = manifest.get().asFile.writeText(
        """<manifest xmlns:android="http://schemas.android.com/apk/res/android">${body.get()}</manifest>""" + "\n",
    )
}
