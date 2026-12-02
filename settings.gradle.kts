pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // NewPipe Extractor is published only on JitPack.
        maven("https://jitpack.io") {
            content { includeGroupByRegex("com\\.github\\.TeamNewPipe.*") }
        }
    }
}

rootProject.name = "Frequency"

include(":app")
include(":core:model")
include(":core:innertube")
include(":core:design")
include(":core:database")
include(":core:datastore")
include(":core:player")
include(":feature:home")
include(":feature:search")
include(":feature:library")
include(":feature:settings")
include(":feature:player")
include(":feature:browse")
