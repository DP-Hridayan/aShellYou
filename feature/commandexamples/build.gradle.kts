plugins {
    alias(libs.plugins.ashell.android.feature)
    alias(libs.plugins.ashell.android.room)
    id("kotlin-parcelize")
}

android {
    namespace = "in.hridayan.ashell.commandexamples"

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(project(":core:resources"))

    implementation(libs.material.icons.extended)
    implementation(libs.serialization.json)
    implementation(libs.androidx.compose.animation)
    implementation(libs.lottie.compose)
    implementation(libs.androidx.appcompat)

    testImplementation(libs.datastore.preferences)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.espresso.core)
}
