import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.release.lint.baseline)
    alias(libs.plugins.aboutlibraries)
    alias(libs.plugins.compose.stability.analyzer)
    alias(libs.plugins.dependencyAnalysis)
}

android {
    namespace = "in.hridayan.ashell"

    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    val flavorGitHub = "github"
    val flavorFDroid = "fdroid"

    defaultConfig {
        applicationId = "in.hridayan.ashell"
        minSdk = 28
        targetSdk = 37
        versionCode = 66
        versionName = "v8.2.0-alpha02"

        buildConfigField("String", "DIST_FLAVOR_GITHUB", "\"$flavorGitHub\"")
        buildConfigField("String", "DIST_FLAVOR_FDROID", "\"$flavorFDroid\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    lint {
        baseline = file("lint-baseline.xml")
    }

    signingConfigs {
        create("release") {
            val keystoreProperties = Properties()
            val keystorePropertiesFile = rootProject.file("keystore.properties")
            val isCI = System.getenv("CI")?.toBoolean() == true

            when {
                keystorePropertiesFile.exists() -> {
                    keystorePropertiesFile.inputStream().use {
                        keystoreProperties.load(it)
                    }

                    storeFile = file(keystoreProperties["storeFile"] as String)
                    storePassword = keystoreProperties["storePassword"] as String
                    keyAlias = keystoreProperties["keyAlias"] as String
                    keyPassword = keystoreProperties["keyPassword"] as String
                }

                isCI -> {
                    val path = System.getenv("KEYSTORE_PATH")
                    val password = System.getenv("KEYSTORE_PASSWORD")
                    val alias = System.getenv("KEY_ALIAS")
                    val keyPass = System.getenv("KEY_PASSWORD") ?: password

                    if (!path.isNullOrBlank() && !password.isNullOrBlank() && !alias.isNullOrBlank()) {
                        storeFile = file(path)
                        storePassword = password
                        keyAlias = alias
                        keyPassword = keyPass
                    }
                }
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }

        release {
            isMinifyEnabled = true
            isShrinkResources = true
            @Suppress("UnstableApiUsage")
            vcsInfo.include = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }

    flavorDimensions.add("distribution")

    productFlavors {
        create(flavorGitHub) {
            dimension = "distribution"
            buildConfigField("Boolean", "AI_FEATURES_ENABLED", "true")
        }
        create(flavorFDroid) {
            dimension = "distribution"
            buildConfigField("Boolean", "AI_FEATURES_ENABLED", "false")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        @Suppress("UnstableApiUsage")
        generateLocaleConfig = true
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/INDEX.LIST",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/license.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/notice.txt",
                "META-INF/ASL2.0",
                "META-INF/*.kotlin_module",
                "META-INF/versions/**"
            )
        }

        jniLibs {
            useLegacyPackaging = false
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

androidComponents {
    onVariants { variant ->
        if (variant.buildType == "release") {
            variant.outputs.forEach { output ->

                val flavor = variant.flavorName ?: "noflavor"
                val version = android.defaultConfig.versionName ?: "unknown"

                @Suppress("UnstableApiUsage")
                output.outputFileName.set(
                    "aShellYou-${version}-${flavor}-release.apk"
                )
            }
        }
    }
}

aboutLibraries {
    offlineMode = true

    collect {
        configPath = layout.projectDirectory.dir("config")
        includePlatform = true
        fetchRemoteLicense = false
        fetchRemoteFunding = false
    }

    library {
        duplicationMode = com.mikepenz.aboutlibraries.plugin.DuplicateMode.MERGE
        duplicationRule = com.mikepenz.aboutlibraries.plugin.DuplicateRule.SIMPLE
    }
}

tasks.withType<KotlinCompile>().configureEach {
    ksp {
        arg("room.schemaLocation", "$projectDir/schemas")
    }

    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

tasks.withType<Zip>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

configurations.all {
    resolutionStrategy {
        force(libs.kotlin.metadata.jvm.get())
        force(libs.concurrent.futures.ktx.get())
    }
}

dependencies {
    implementation(project(":libadb"))
    implementation(project(":adblib"))
    implementation(project(":fastbootlib"))
    implementation(project(":core:common"))
    implementation(project(":core:shizuku"))
    implementation(project(":core:ui"))
    implementation(project(":core:navigation"))
    implementation(project(":core:resources"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:shell"))
    implementation(project(":feature:adbsideload"))
    implementation(project(":feature:commandexamples"))
    implementation(project(":feature:qstiles"))
    implementation(project(":feature:home"))
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:logcat"))
    implementation(project(":feature:mirror"))
    implementation(project(":feature:portforward"))
    implementation(project(":feature:crashreporter"))
    implementation(project(":feature:guides"))
    implementation(project(":feature:internetadb"))
    githubImplementation(project(":feature:ai"))

    implementation(libs.kotlin.reflect)
    implementation(libs.shizuku.provider)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.process)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.ktx)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.material3)
    implementation(libs.material.icons.extended)
    implementation(libs.navigation.compose)
    implementation(libs.gson)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.core.splashscreen)
    implementation(libs.androidx.compose.animation)
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.lsposed.hiddenapibypass)
    implementation(libs.datastore.preferences)
    implementation(libs.compose.settings.graph)
    implementation(libs.hilt.work)
    ksp(libs.hilt.compiler)
    ksp(libs.hilt.android.compiler)

    githubImplementations(
        libs.play.services.auth,
        libs.credentials,
        libs.credentials.play.services.auth,
        libs.google.id,
        libs.google.api.client.android,
        libs.google.api.services.drive,
        libs.google.http.client.gson
    )

    testImplementation(libs.junit)
    testImplementation(libs.konsist)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    debugImplementation(libs.studio.leakcanary)
    debugImplementation(libs.compose.ui.tooling)
}
