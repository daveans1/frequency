plugins {
    alias(libs.plugins.frequency.android.feature)
}

android {
    namespace = "com.daveans.frequency.feature.home"
}

dependencies {
    implementation(project(":core:database"))
    implementation(project(":core:innertube"))
    implementation(libs.androidx.lifecycle.process)
}
