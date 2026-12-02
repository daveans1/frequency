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
    }
}

rootProject.name = "Frequency"

include(":app")
include(":core:model")
include(":core:design")
include(":core:database")
include(":core:datastore")
include(":feature:home")
include(":feature:search")
include(":feature:library")
include(":feature:settings")
