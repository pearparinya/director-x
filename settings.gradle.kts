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
        // Use the alternate official Maven Central endpoint for jsoup to avoid shared-runner throttling.
        exclusiveContent {
            forRepository {
                maven { url = uri("https://repo1.maven.org/maven2/") }
            }
            filter { includeModule("org.jsoup", "jsoup") }
        }
        mavenCentral()
    }
}
rootProject.name = "DirectorX"
include(":app")
