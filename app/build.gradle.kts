plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val liteRtProbeEnabled = providers.gradleProperty("directorXLiteRtProbe").orNull == "true"
val gemmaInternalEnabled = providers.gradleProperty("directorXGemmaInternal").orNull == "true"
require(!(liteRtProbeEnabled && gemmaInternalEnabled)) { "Choose one experimental variant at a time" }

android {
    namespace = "com.pearparinya.automovie"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.pearparinya.automovie"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        minSdk = 26
        targetSdk = 35
        versionCode = 1403
        versionName = "7.83"
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
        }
        if (gemmaInternalEnabled) {
            create("gemmaInternal") {
                initWith(getByName("release"))
                isDebuggable = false
                matchingFallbacks += listOf("release")
            }
        }
    }

    // The normal release always contains the disabled factory.
    // The owner-test APK is a distinct, non-debuggable, opt-in build type.
    if (gemmaInternalEnabled) testBuildType = "gemmaInternal"

    sourceSets {
        if (liteRtProbeEnabled) {
            getByName("debug").java.srcDir("src/litertProbe/java")
            getByName("androidTest").java.srcDir("src/litertProbeAndroidTest/java")
        } else {
            getByName("debug").java.srcDir("src/localAiDisabled/java")
        }
        getByName("release").java.srcDir("src/localAiDisabled/java")
        if (gemmaInternalEnabled) {
            getByName("gemmaInternal").java.srcDir("src/litertProbe/java")
            // The regular debug suite still runs in its original CI jobs.
            getByName("androidTest").java.setSrcDirs(listOf("src/gemmaInternalAndroidTest/java"))
        }
        getByName("main") {
            manifest.srcFile("src/main/AndroidManifest.xml")
            java.srcDirs("src/main/java")
            res.srcDirs("src/main/res")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

}

// Reserve the next normal release build above the owner-test APK so a later
// official release is an in-place upgrade, not a downgrade.
if (gemmaInternalEnabled) {
    val standardCode = requireNotNull(android.defaultConfig.versionCode)
    val standardName = requireNotNull(android.defaultConfig.versionName)
    require(standardCode > 1 && standardCode % 2 == 1) {
        "Reserve an even internal build and the next odd normal release build; never reuse either code"
    }
    androidComponents.onVariants(androidComponents.selector().withBuildType("gemmaInternal")) { variant ->
        variant.outputs.forEach { output ->
            output.versionCode.set(standardCode - 1)
            output.versionName.set("$standardName-internal")
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // Neither the default debug nor the published release links the runtime.
    if (liteRtProbeEnabled) {
        debugImplementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
    }
    if (gemmaInternalEnabled) {
        add("gemmaInternalImplementation", "com.google.ai.edge.litertlm:litertlm-android:0.21.0")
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
