plugins {
    alias(libs.plugins.frequency.android.feature)
}

android {
    namespace = "com.daveans.frequency.feature.library"
}

dependencies {
    implementation(project(":core:database"))
}
