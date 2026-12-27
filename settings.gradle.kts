pluginManagement {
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

rootProject.name = "ComicShelf"

include(":app")
include(":core:model")
include(":core:archive")
include(":core:source")
include(":core:data")
include(":core:library")
include(":feature:reader")
include(":feature:library")
