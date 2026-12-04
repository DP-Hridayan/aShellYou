import com.android.build.api.variant.LibraryAndroidComponentsExtension
import org.gradle.api.DefaultTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.attributes.Usage
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.register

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
        target.registerDexOnlyJarPackager(
            configurationName = "pmHelperJarElements",
            usageName = PM_HELPER_USAGE,
            taskName = "packagePmHelperJar",
            moduleLabel = ":pmhelper",
            outputRelativePath = { target.provider { "pmhelper/$PM_HELPER_ASSET_NAME" } }
        )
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

private const val PM_HELPER_USAGE = "pm-helper-jar"
private const val PM_HELPER_ASSET_NAME = "pm-helper-v1.jar"
