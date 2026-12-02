plugins {
    alias(libs.plugins.frequency.android.feature)
}

android {
    namespace = "com.daveans.frequency.feature.search"
}

dependencies {
    implementation(project(":core:database"))
    implementation(project(":core:innertube"))
}
