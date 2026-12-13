plugins {
    alias(libs.plugins.frequency.android.feature)
}

android {
    namespace = "com.daveans.frequency.feature.player"
}

dependencies {
    implementation(project(":core:player"))
    implementation(project(":core:database"))
    implementation(project(":core:innertube"))
    implementation(libs.coil.compose)
    implementation(libs.androidx.palette)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
}
