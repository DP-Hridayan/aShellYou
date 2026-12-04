import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.android.build.api.variant.BuiltArtifactsLoader
import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.attributes.Usage
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.register
import java.io.File
import java.time.LocalDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

private const val DEX_ENTRY_NAME = "classes.dex"
private const val REPRODUCIBLE_ZIP_YEAR = 1980

internal fun Project.registerDexOnlyJarPackager(
    configurationName: String,
    usageName: String,
    taskName: String,
    moduleLabel: String,
    outputRelativePath: () -> Provider<String>
) {
    val elements = configurations.create(configurationName) {
        isCanBeConsumed = true
        isCanBeResolved = false
        attributes {
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage::class.java, usageName))
        }
    }

    extensions.configure<ApplicationAndroidComponentsExtension> {
        onVariants(selector().withBuildType("release")) { variant ->
            val taskProvider = tasks.register<PackageDexOnlyJarTask>(taskName) {
                apkFolder.set(variant.artifacts.get(SingleArtifact.APK))
                builtArtifactsLoader.set(variant.artifacts.getBuiltArtifactsLoader())
                this.moduleLabel.set(moduleLabel)
                outputJar.set(layout.buildDirectory.file(outputRelativePath()))
            }
            artifacts.add(elements.name, taskProvider.flatMap { it.outputJar })
        }
    }
}

/**
 * Extracts `classes.dex` from a single release APK into a reproducible, dex-only `.jar` archive.
 */
abstract class PackageDexOnlyJarTask : DefaultTask() {

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val apkFolder: DirectoryProperty

    @get:Internal
    abstract val builtArtifactsLoader: Property<BuiltArtifactsLoader>

    @get:Input
    abstract val moduleLabel: Property<String>

    @get:OutputFile
    abstract val outputJar: RegularFileProperty

    @TaskAction
    fun packageJar() {
        val label = moduleLabel.get()
        val artifacts = builtArtifactsLoader.get().load(apkFolder.get())
            ?: error("Unable to load APK artifacts for $label release build.")
        val apkElement = artifacts.elements.singleOrNull()
            ?: error("Expected a single release APK artifact for $label.")
        val apkFile = File(apkElement.outputFile)
        val destination = outputJar.get().asFile
        destination.parentFile.mkdirs()
        writeDexOnlyJar(apkFile, destination, label)
    }

    private fun writeDexOnlyJar(apkFile: File, destination: File, label: String) {
        ZipFile(apkFile).use { apkZip ->
            val hasMultiDex = apkZip.entries().asSequence().any { entry ->
                entry.name.startsWith("classes") &&
                    entry.name.endsWith(".dex") &&
                    entry.name != DEX_ENTRY_NAME
            }
            check(!hasMultiDex) { "Expected a single $DEX_ENTRY_NAME in $label release APK." }
            val dexEntry = apkZip.getEntry(DEX_ENTRY_NAME)
                ?: error("Missing $DEX_ENTRY_NAME in $label release APK.")
            ZipOutputStream(destination.outputStream().buffered()).use { jarOut ->
                val outEntry = ZipEntry(DEX_ENTRY_NAME).apply {
                    setTimeLocal(LocalDateTime.of(REPRODUCIBLE_ZIP_YEAR, 1, 1, 0, 0, 0))
                }
                jarOut.putNextEntry(outEntry)
                apkZip.getInputStream(dexEntry).use { dexIn ->
                    dexIn.copyTo(jarOut)
                }
                jarOut.closeEntry()
            }
        }
    }
}
