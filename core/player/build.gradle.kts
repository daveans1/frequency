plugins {
    alias(libs.plugins.frequency.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.daveans.frequency.core.player"
}

dependencies {
    api(project(":core:model"))
    api(project(":core:innertube"))
    api(libs.androidx.media3.common)
    api(libs.androidx.media3.session)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.androidx.media3.database)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.core.ktx)
}
