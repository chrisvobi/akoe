package io.github.chrisvobi.akoe.gradle

import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction

private const val GROUP = "io.github.chrisvobi.akoe"
private const val DRIVER_PACKAGE = "io.github.chrisvobi.akoe.driver"
private const val LISTENER = "io.github.chrisvobi.akoe.core.AkoeRunListener"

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
        }
        val queries = project.tasks.register("akoeDriverQueries", DriverQueriesManifest::class.java) {
            it.manifest.set(project.layout.buildDirectory.file("generated/akoe/AndroidManifest.xml"))
        }
        android.onVariants { variant ->
            if (variant.buildType == testBuildType) {
                variant.sources.manifests.addGeneratedManifestFile(queries, DriverQueriesManifest::manifest)
            }
            variant.androidTest?.let { test ->
                val listener = project.tasks.register(
                    "akoe${test.name.replaceFirstChar(Char::uppercase)}RunListener",
                    RunListenerManifest::class.java,
                ) {
                    it.runner.set(test.instrumentationRunner)
                    it.manifest.set(
                        project.layout.buildDirectory.file("generated/akoe/${test.name}/AndroidManifest.xml"),
                    )
                }
                test.sources.manifests.addGeneratedManifestFile(listener, RunListenerManifest::manifest)
            }
        }
        project.dependencies.add("androidTestImplementation", "$GROUP:akoe-compose:$AKOE_VERSION")
        project.dependencies.add("androidTestUtil", "$GROUP:akoe-driver:$AKOE_VERSION")
    }
}

internal abstract class DriverQueriesManifest : DefaultTask() {
    @get:OutputFile
    abstract val manifest: RegularFileProperty

    @TaskAction
    fun write() = manifest.get().asFile.writeText(
        """
        <manifest xmlns:android="http://schemas.android.com/apk/res/android">
            <queries>
                <package android:name="$DRIVER_PACKAGE" />
            </queries>
        </manifest>

        """.trimIndent(),
    )
}

// Why: AndroidJUnitRunner adds the manifest's listeners to the `listener` argument's, which flavors and -P replace.
internal abstract class RunListenerManifest : DefaultTask() {
    @get:Input
    abstract val runner: Property<String>

    @get:OutputFile
    abstract val manifest: RegularFileProperty

    @TaskAction
    fun write() = manifest.get().asFile.writeText(
        """
        <manifest xmlns:android="http://schemas.android.com/apk/res/android">
            <instrumentation android:name="${runner.get()}">
                <meta-data android:name="listener" android:value="$LISTENER" />
            </instrumentation>
        </manifest>

        """.trimIndent(),
    )
}
