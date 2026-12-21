pluginManagement {
    // LiteRT-LM 0.21.0 uses class-file major 69 (Java 25). AGP 8.7.3's
    // embedded D8 failed mergeExtDexDebug. Use Google's documented D8/R8
    // replacement only for the two opt-in LiteRT-LM variants; keep regular builds unchanged.
    buildscript {
        repositories {
            google()
            mavenCentral()
            maven {
                name = "GoogleR8Releases"
                url = uri("https://storage.googleapis.com/r8-releases/raw")
                content { includeModule("com.android.tools", "r8") }
            }
        }
        dependencies {
            val liteRtBuild = listOf("directorXLiteRtProbe", "directorXGemmaInternal").any {
                providers.gradleProperty(it).orNull == "true"
            }
            if (liteRtBuild) {
                classpath("com.android.tools:r8:9.1.29")
            }
        }
    }
    repositories {
        google()
        // Kotlin plugin resolution: Central returned HTTP 429 in Android verification.
        maven {
            name = "CentralMirrorKotlinPlugins"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
            content {
                includeGroup("org.jetbrains.kotlin")
                includeGroup("org.jetbrains.kotlin.android")
                includeModule("com.google.errorprone", "error_prone_annotations")
                // The annotations POM also needs its matching parent (observed Central 429).
                includeModule("com.google.errorprone", "error_prone_parent")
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
                // Signed candidate API 35 hit Central HTTP 429 for kotlin-stdlib 2.4.0.
                includeModule("org.jetbrains.kotlin", "kotlin-stdlib")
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
