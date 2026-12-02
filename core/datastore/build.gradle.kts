plugins {
    alias(libs.plugins.frequency.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.daveans.frequency.core.datastore"
}

dependencies {
    api(project(":core:model"))
    implementation(libs.androidx.datastore)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    testImplementation(libs.kotlinx.coroutines.test)
}
