plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "tv.aura.keyhook"
    compileSdk = 36

    defaultConfig {
        applicationId = "tv.aura.keyhook"
        minSdk = 31
        targetSdk = 34
        versionCode = 2
        versionName = "0.2"
        // Android key code of the spare remote button that opens Jarvis; 0 means none chosen yet.
        val jarvisKey = (project.findProperty("jarvisKey") as String?)?.toInt() ?: 0
        buildConfigField("int", "JARVIS_KEY", "$jarvisKey")
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}
