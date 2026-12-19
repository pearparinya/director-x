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
        // Scope the Central mirror to modules with observed CI resolution failures.
        // Keep Central available for missing mirror metadata; retain all dependency versions.
        maven {
            name = "CentralMirrorCiDependencies"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
            content {
                includeModule("org.jsoup", "jsoup")
                includeModule("org.jetbrains.kotlin", "kotlin-stdlib-common")
            }
        }
        mavenCentral()
    }
}
rootProject.name = "DirectorX"
include(":app")
