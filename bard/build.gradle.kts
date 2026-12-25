import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Keys are read from the git-ignored local.properties and built into the APK: do not share the APK.
val secrets = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "tv.aura.bard"
    compileSdk = 36
    defaultConfig {
        applicationId = "tv.aura.bard"
        minSdk = 31
        targetSdk = 34
        versionCode = 2
        versionName = "0.2"
        for (name in listOf("GEMINI_API_KEY", "TAVILY_API_KEY", "FISH_API_KEY", "FISH_REFERENCE_ID")) {
            buildConfigField("String", name, "\"${secrets.getProperty(name, "").trim()}\"")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.activity.compose)
    implementation(libs.serialization.json)
    testImplementation(libs.junit)
}
