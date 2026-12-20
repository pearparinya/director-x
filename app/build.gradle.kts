plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val liteRtProbeEnabled = providers.gradleProperty("directorXLiteRtProbe").orNull == "true"

android {
    namespace = "com.pearparinya.automovie"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.pearparinya.automovie"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        minSdk = 26
        targetSdk = 35
        versionCode = 1395
        versionName = "7.79"
    }

    sourceSets {
        if (liteRtProbeEnabled) {
            getByName("debug").java.srcDir("src/litertProbe/java")
            getByName("androidTest").java.srcDir("src/litertProbeAndroidTest/java")
        } else {
            getByName("debug").java.srcDir("src/localAiDisabled/java")
        }
        getByName("release").java.srcDir("src/localAiDisabled/java")
        getByName("main") {
            manifest.srcFile("src/main/AndroidManifest.xml")
            java.srcDirs("src/main/java")
            res.srcDirs("src/main/res")
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // Only the explicitly opted-in debug variant can contain the experimental runtime.
    if (liteRtProbeEnabled) {
        debugImplementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
    }
    implementation("org.jsoup:jsoup:1.18.3")
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    implementation("androidx.media3:media3-transformer:1.5.1")
    implementation("androidx.media3:media3-effect:1.5.1")
    testImplementation("junit:junit:4.13.2")
    // Android SDK org.json is a non-functional stub in local JVM unit tests.
    testImplementation("org.json:json:20240303")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
}
