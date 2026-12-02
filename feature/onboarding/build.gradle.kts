plugins {
    alias(libs.plugins.ashell.android.feature)
    id("kotlin-parcelize")
}

android {
    namespace = "in.hridayan.ashell.onboarding"
}

dependencies {
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.appcompat)

    testImplementation(libs.datastore.preferences)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.espresso.core)
}
