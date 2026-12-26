import java.util.Properties

plugins {
    alias(libs.plugins.frequency.android.application)
    alias(libs.plugins.frequency.android.compose)
    alias(libs.plugins.kotlin.serialization)
}

/**
 * Release signing. The key is never stored in git. It is read from environment variables
 * (CI secrets) or from a local, git-ignored keystore.properties file. Without either, release
 * builds are left unsigned. See docs/SIGNING.md.
 */
val signingProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun signingValue(env: String, prop: String): String? =
    System.getenv(env)?.takeIf { it.isNotBlank() } ?: signingProps.getProperty(prop)

val releaseStoreFile = signingValue("FREQUENCY_KEYSTORE_FILE", "storeFile")
val hasReleaseSigning = releaseStoreFile != null && rootProject.file(releaseStoreFile).exists()

android {
    namespace = "com.daveans.frequency"

    defaultConfig {
        applicationId = "com.daveans.frequency"
        versionCode = 78
        versionName = "0.1.77"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                val password = signingValue("FREQUENCY_KEYSTORE_PASSWORD", "storePassword")
                storeFile = rootProject.file(releaseStoreFile!!)
                storePassword = password
                // The alias and key password are optional: a key made as docs/SIGNING.md shows is
                // "frequency", and a PKCS12 keystore's key shares the keystore's password.
                keyAlias = signingValue("FREQUENCY_KEY_ALIAS", "keyAlias") ?: "frequency"
                keyPassword = signingValue("FREQUENCY_KEY_PASSWORD", "keyPassword") ?: password
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        // A test build that runs as fast as a release (shrunk, optimized, not debuggable) but is
        // signed with the build machine's throwaway debug key, so it installs without the real key.
        // Not for sharing: it installs next to the real app as "com.daveans.frequency.preview".
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview"
            versionNameSuffix = "-preview"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    // NewPipe Extractor uses Java calls that phones before Android 13 don't have.
    compileOptions.isCoreLibraryDesugaringEnabled = true

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    // Keep the APK free of Google's dependency metadata blob, which F-Droid and IzzyOnDroid reject.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    // Robolectric runs the saved-cover tests with real image files, and the tour in the real app.
    testOptions.unitTests.isIncludeAndroidResources = true

    lint {
        checkDependencies = true
        abortOnError = true
        warningsAsErrors = false
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:design"))
    implementation(project(":core:database"))
    implementation(project(":core:datastore"))
    implementation(project(":core:innertube"))
    implementation(project(":core:player"))
    implementation(project(":feature:home"))
    implementation(project(":feature:search"))
    implementation(project(":feature:library"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:player"))
    implementation(project(":feature:browse"))

    coreLibraryDesugaring(libs.desugar.jdk.libs.nio)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.okhttp)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.datastore.preferences.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
}

tasks.withType<Test>().configureEach {
    // ChangelogTest reads it.
    inputs.file(rootProject.file("CHANGELOG.md")).withPathSensitivity(PathSensitivity.RELATIVE)
    // From Google's mirror, because Maven Central rate-limits CI (see core/design).
    systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
