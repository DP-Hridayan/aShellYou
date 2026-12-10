import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import javax.inject.Inject

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.scrcpy.server.packager)
}

private val scrcpyVersion = libs.versions.scrcpyServer.get()
private val upstreamServer = rootProject.layout.projectDirectory.dir("third_party/scrcpy/server/src/main")
private val overrideServerJava = layout.projectDirectory.dir("src/main/overrides")

private fun parseScrcpyVersionCode(version: String): Int {
    val parts = version.substringBefore('-').split('.').map { it.toInt() }
    val major = parts.getOrElse(0) { 0 }
    val minor = parts.getOrElse(1) { 0 }
    val patch = parts.getOrElse(2) { 0 }
    return major * 10_000 + minor * 100 + patch
}

android {
    namespace = "com.genymobile.scrcpy"

    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.genymobile.scrcpy"
        minSdk = 21
        targetSdk = 37
        versionCode = parseScrcpyVersionCode(scrcpyVersion)
        versionName = scrcpyVersion
    }

    sourceSets {
        getByName("main") {
            manifest.srcFile(upstreamServer.file("AndroidManifest.xml"))
            aidl.directories.add(upstreamServer.dir("aidl").asFile.path)
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            @Suppress("UnstableApiUsage")
            vcsInfo.include = false
        }
    }

    buildFeatures {
        buildConfig = true
        aidl = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

tasks.withType<Zip>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

// The server is pure Java, but AGP's built-in Kotlin adds kotlin-stdlib to every module, which grew
// the upstream 4.x release from about 90 KB to about 730 KB without adding behaviour.
configurations.configureEach {
    exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib")
}

abstract class SyncScrcpyJavaSourcesTask : DefaultTask() {

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val upstreamJavaDir: DirectoryProperty

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val overrideJavaDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @get:Inject
    abstract val fileSystem: FileSystemOperations

    @TaskAction
    fun syncSources() {
        val overrideRoot = overrideJavaDir.get().asFile
        fileSystem.sync {
            from(upstreamJavaDir) {
                exclude { element ->
                    !element.isDirectory && overrideRoot.resolve(element.path).isFile
                }
            }
            from(overrideJavaDir)
            into(outputDirectory)
        }
    }
}

val syncScrcpyJavaSources = tasks.register<SyncScrcpyJavaSourcesTask>("syncScrcpyJavaSources") {
    upstreamJavaDir.set(upstreamServer.dir("java"))
    overrideJavaDir.set(overrideServerJava)
    outputDirectory.set(layout.buildDirectory.dir("generated/scrcpyJava"))
}

extensions.configure<ApplicationAndroidComponentsExtension> {
    onVariants { variant ->
        variant.sources.java?.addGeneratedSourceDirectory(
            syncScrcpyJavaSources,
            SyncScrcpyJavaSourcesTask::outputDirectory
        )
    }
}
