plugins {
    alias(libs.plugins.ashell.android.feature)
    alias(libs.plugins.ashell.android.room)
    alias(libs.plugins.kotlin.serialization)
    id("kotlin-parcelize")
}

android {
    namespace = "in.hridayan.ashell.qstiles"
}

dependencies {
    implementation(project(":core:shizuku"))

    implementation(libs.datastore.preferences)
    implementation(libs.serialization.json)
    implementation(libs.androidx.compose.animation)
    implementation(libs.shizuku.api)
    implementation(libs.libsu.core)
    implementation(libs.androidx.appcompat)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.espresso.core)
}
