import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.android.build.api.variant.BuiltArtifactsLoader
import com.android.build.api.variant.LibraryAndroidComponentsExtension
import org.gradle.api.DefaultTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.attributes.Usage
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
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

class PmHelperAssetsPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        val configuration = target.configurations.create("pmHelperAssets") {
            isCanBeConsumed = false
            isCanBeResolved = true
            attributes {
                attribute(
                    Usage.USAGE_ATTRIBUTE,
                    target.objects.named(Usage::class.java, PM_HELPER_USAGE)
                )
            }
        }
        target.dependencies.add(
            configuration.name,
            target.dependencies.project(mapOf("path" to ":pmhelper"))
        )

        target.extensions.configure<LibraryAndroidComponentsExtension> {
            onVariants { variant ->
                val taskName = "copy${variant.name.replaceFirstChar(Char::uppercase)}PmHelperAsset"
                val taskProvider = target.tasks.register<CopyPmHelperAssetTask>(taskName) {
                    inputFiles.from(configuration)
                    outputDir.set(
                        target.layout.buildDirectory.dir("generated/pmhelperAssets/${variant.name}")
                    )
                }
                variant.sources.assets?.addGeneratedSourceDirectory(
                    taskProvider,
                    CopyPmHelperAssetTask::outputDir
                )
            }
        }
    }
}

class PmHelperPackagePlugin : Plugin<Project> {
    override fun apply(target: Project) {
        val elements = target.configurations.create("pmHelperJarElements") {
            isCanBeConsumed = true
            isCanBeResolved = false
            attributes {
                attribute(
                    Usage.USAGE_ATTRIBUTE,
                    target.objects.named(Usage::class.java, PM_HELPER_USAGE)
                )
            }
        }

        target.extensions.configure<ApplicationAndroidComponentsExtension> {
            onVariants(selector().withBuildType("release")) { variant ->
                val taskProvider = target.tasks.register<PackagePmHelperJarTask>("packagePmHelperJar") {
                    apkFolder.set(variant.artifacts.get(SingleArtifact.APK))
                    builtArtifactsLoader.set(variant.artifacts.getBuiltArtifactsLoader())
                    outputJar.set(target.layout.buildDirectory.file("pmhelper/$PM_HELPER_ASSET_NAME"))
                }
                target.artifacts.add(elements.name, taskProvider.flatMap { it.outputJar })
            }
        }
    }
}

abstract class PackagePmHelperJarTask : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val apkFolder: DirectoryProperty

    @get:Internal
    abstract val builtArtifactsLoader: Property<BuiltArtifactsLoader>

    @get:OutputFile
    abstract val outputJar: RegularFileProperty

    @TaskAction
    fun packageJar() {
        val artifacts = builtArtifactsLoader.get().load(apkFolder.get())
            ?: error("Unable to load APK artifacts for :pmhelper release build.")
        val apkElement = artifacts.elements.singleOrNull()
            ?: error("Expected a single release APK artifact for :pmhelper.")
        val apkFile = File(apkElement.outputFile)
        val destination = outputJar.get().asFile
        destination.parentFile.mkdirs()
        writeDexOnlyJar(apkFile, destination)
    }

    private fun writeDexOnlyJar(apkFile: File, destination: File) {
        ZipFile(apkFile).use { apkZip ->
            val hasMultiDex = apkZip.entries().asSequence().any { entry ->
                entry.name.startsWith("classes") &&
                    entry.name.endsWith(".dex") &&
                    entry.name != DEX_ENTRY_NAME
            }
            check(!hasMultiDex) { "Expected a single $DEX_ENTRY_NAME in :pmhelper release APK." }
            val dexEntry = apkZip.getEntry(DEX_ENTRY_NAME)
                ?: error("Missing $DEX_ENTRY_NAME in :pmhelper release APK.")
            ZipOutputStream(destination.outputStream().buffered()).use { jarOut ->
                val outEntry = ZipEntry(DEX_ENTRY_NAME).apply {
                    setTimeLocal(LocalDateTime.of(1980, 1, 1, 0, 0, 0))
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

abstract class CopyPmHelperAssetTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val inputFiles: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copyAsset() {
        val jarFile = inputFiles.files.singleOrNull()
            ?: error("Expected a single $PM_HELPER_ASSET_NAME artifact, found ${inputFiles.files}.")
        val destination = outputDir.file(PM_HELPER_ASSET_NAME).get().asFile
        destination.parentFile.mkdirs()
        jarFile.copyTo(destination, overwrite = true)
    }
}

private const val DEX_ENTRY_NAME = "classes.dex"
private const val PM_HELPER_USAGE = "pm-helper-jar"
private const val PM_HELPER_ASSET_NAME = "pm-helper-v1.jar"
