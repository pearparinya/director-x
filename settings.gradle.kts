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
        // Use the canonical Maven Central endpoint for jsoup; repo1 returned persistent HTTP 429 in acceptance CI.
        exclusiveContent {
            forRepository {
                maven { url = uri("https://repo.maven.apache.org/maven2/") }
            }
            filter { includeModule("org.jsoup", "jsoup") }
        }
        mavenCentral()
    }
}
rootProject.name = "DirectorX"
include(":app")
