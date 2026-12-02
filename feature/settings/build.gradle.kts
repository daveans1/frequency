plugins {
    alias(libs.plugins.frequency.android.feature)
}

android {
    namespace = "com.daveans.frequency.feature.settings"
}

dependencies {
    implementation(project(":core:datastore"))
    implementation(project(":core:innertube"))
    implementation(project(":core:database"))
    implementation(libs.androidx.activity.compose)
}
