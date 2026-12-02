plugins {
    alias(libs.plugins.frequency.android.feature)
}

android {
    namespace = "com.daveans.frequency.feature.browse"
}

dependencies {
    implementation(project(":core:database"))
    implementation(project(":core:innertube"))
}
