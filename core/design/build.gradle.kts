plugins {
    alias(libs.plugins.frequency.android.library)
    alias(libs.plugins.frequency.android.compose)
}

android {
    namespace = "com.daveans.frequency.core.design"
    // Robolectric runs the message tests with real resources (fonts, strings).
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.material3)
    api(libs.androidx.compose.material.icons.extended)
    api(project(":core:model"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.coil.compose)

    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

tasks.withType<Test>().configureEach {
    // Robolectric downloads Android's runtime jars at test time. Maven Central rate-limits CI
    // runners (HTTP 429), so fetch them from Google's official mirror of Maven Central instead.
    systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
