plugins {
    alias(libs.plugins.ashell.android.feature)
    alias(libs.plugins.ashell.android.room)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.pm.helper.assets)
    id("kotlin-parcelize")
}

android {
    namespace = "in.hridayan.ashell.shell"

    defaultConfig {
        consumerProguardFiles("consumer-rules.pro")
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(project(":core:shizuku"))
    implementation(project(":adblib"))
    implementation(project(":fastbootlib"))
    implementation(project(":libadb"))

    implementation(libs.material.icons.extended)
    implementation(libs.androidx.documentfile)
    implementation(libs.serialization.json)
    implementation(libs.androidx.compose.animation)
    implementation(libs.jmdns)
    implementation(libs.slf4j.android)
    implementation(libs.shizuku.api)
    implementation(libs.nayuki.qrcode)
    implementation(libs.sun.security.android)
    implementation(libs.lazyselectioncontainer)
    implementation(libs.androidx.appcompat)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.espresso.core)
}
