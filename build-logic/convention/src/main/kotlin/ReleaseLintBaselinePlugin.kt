import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.api.tasks.TaskProvider

abstract class LintBaselineLockService : BuildService<BuildServiceParameters.None>

class ReleaseLintBaselinePlugin : Plugin<Project> {

    override fun apply(project: Project) {
        project.plugins.withId("com.android.application") {
            val lockService = project.gradle.sharedServices.registerIfAbsent(
                "lintBaselineLockService",
                LintBaselineLockService::class.java
            ) {
                maxParallelUsages.set(1)
            }

            val updateBaseline = project.tasks.register("updateLintReleaseBaseline") {
                group = "lint"
                description = "Update lint baseline for all release variants"
            }

            configureReleaseVariants(project, lockService, updateBaseline)
        }
    }

    private fun configureReleaseVariants(
        project: Project,
        lockService: Provider<LintBaselineLockService>,
        updateBaseline: TaskProvider<*>
    ) {
        val androidComponents = project.extensions.getByType(ApplicationAndroidComponentsExtension::class.java)
        val updateTaskNames = mutableListOf<String>()

        androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
            val variantNameCapitalized = variant.name.replaceFirstChar { it.uppercase() }
            val updateTaskName = "updateLintBaseline$variantNameCapitalized"
            val previousUpdateTaskName = updateTaskNames.lastOrNull()
            updateTaskNames.add(updateTaskName)

            updateBaseline.configure { dependsOn(updateTaskName) }
            configureVariantTasks(
                project = project,
                variantNameCapitalized = variantNameCapitalized,
                updateTaskName = updateTaskName,
                previousUpdateTaskName = previousUpdateTaskName,
                lockService = lockService
            )
        }
    }

    private fun configureVariantTasks(
        project: Project,
        variantNameCapitalized: String,
        updateTaskName: String,
        previousUpdateTaskName: String?,
        lockService: Provider<LintBaselineLockService>
    ) {
        val lintTaskName = "lint$variantNameCapitalized"
        val lintVitalReportTaskName = "lintVitalReport$variantNameCapitalized"

        project.tasks.configureEach {
            when (name) {
                updateTaskName -> {
                    usesService(lockService)
                    if (previousUpdateTaskName != null) {
                        mustRunAfter(previousUpdateTaskName)
                    }
                }

                lintTaskName -> {
                    outputs.upToDateWhen { false }
                    mustRunAfter(updateTaskName)
                }

                lintVitalReportTaskName -> {
                    mustRunAfter(updateTaskName)
                }
            }
        }
    }
}
