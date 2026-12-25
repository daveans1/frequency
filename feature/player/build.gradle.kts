plugins {
    alias(libs.plugins.frequency.android.feature)
}

android {
    namespace = "com.daveans.frequency.feature.player"
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    implementation(project(":core:player"))
    implementation(project(":core:database"))
    implementation(project(":core:innertube"))
    implementation(libs.coil.compose)
    implementation(libs.androidx.palette)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)

    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

tasks.withType<Test>().configureEach {
    // The same mirror of Maven Central as core:design, for Robolectric's Android runtime jars.
    systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
