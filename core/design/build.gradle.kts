plugins {
    alias(libs.plugins.frequency.android.library)
    alias(libs.plugins.frequency.android.compose)
}

android {
    namespace = "com.daveans.frequency.core.design"
}

dependencies {
    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.material3)
    api(libs.androidx.compose.material.icons.extended)
    api(project(":core:model"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.coil.compose)
}
