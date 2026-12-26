plugins {
    alias(libs.plugins.frequency.jvm.library)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(project(":core:model"))
    api(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.newpipe.extractor)
    implementation(libs.snakeyaml.engine)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}

// The live check against YouTube ("canary") only runs when asked: ./gradlew :core:innertube:test -Pcanary
tasks.test {
    if (project.hasProperty("canary")) {
        systemProperty("frequency.canary", "true")
        project.findProperty("canaryDump")?.let { systemProperty("frequency.canaryDump", it.toString()) }
        outputs.upToDateWhen { false }
    }
    testLogging {
        events("failed", "skipped")
        showStandardStreams = project.hasProperty("canary")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
