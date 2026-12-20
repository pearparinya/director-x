pluginManagement {
    repositories {
        google()
        // Kotlin plugin resolution: Central returned HTTP 429 in Android verification.
        maven {
            name = "CentralMirrorKotlinPlugins"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
            content {
                includeGroup("org.jetbrains.kotlin")
                includeGroup("org.jetbrains.kotlin.android")
                includeGroup("com.google.code.gson")
                includeGroup("org.jetbrains.kotlinx")
            }
        }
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
        maven {
            name = "CreditOcr"
            url = uri("https://jitpack.io")
            content { includeGroup("cz.adaptech.tesseract4android") }
        }
    }
}
rootProject.name = "DirectorX"
include(":app")
