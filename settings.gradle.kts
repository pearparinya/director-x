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
        // Limit the Google-hosted Maven Central mirror to the dependency affected by runner throttling.
        // Do not use exclusiveContent: Central remains available if the mirror lacks metadata.
        maven {
            name = "CentralMirrorJsoup"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
            content { includeModule("org.jsoup", "jsoup") }
        }
        mavenCentral()
    }
}
rootProject.name = "DirectorX"
include(":app")
