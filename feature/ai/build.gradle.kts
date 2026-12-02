plugins {
    alias(libs.plugins.ashell.android.feature)
    alias(libs.plugins.ashell.android.room)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.stability.analyzer)
    id("kotlin-parcelize")
}

android {
    namespace = "in.hridayan.ashell.ai"

    defaultConfig {
        consumerProguardFiles("consumer-rules.pro")
    }
}

dependencies {
    implementation(libs.material.icons.extended)
    implementation(libs.datastore.preferences)
    implementation(libs.serialization.json)
    implementation(libs.androidx.compose.animation)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.compose.settings.graph)
    implementation(libs.tink.android)
    implementation(libs.markdown.renderer)
    implementation(libs.androidx.appcompat)
    implementation(libs.highlights)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.espresso.core)
}
