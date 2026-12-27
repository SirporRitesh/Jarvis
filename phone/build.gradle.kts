import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Read from the git-ignored local.properties, as these are the names of real people.
val callOften = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}.getProperty("CALL_OFTEN", "").replace(Regex("[^\\p{L}\\p{N}, ]"), "")

android {
    namespace = "tv.aura.phone"
    compileSdk = 36
    defaultConfig {
        applicationId = "tv.aura.phone"
        minSdk = 31
        targetSdk = 34
        versionCode = 6
        versionName = "0.6"
        buildConfigField("String", "CALL_OFTEN", "\"$callOften\"")

        val localProps = Properties().apply {
            val file = rootProject.file("local.properties")
            if (file.exists()) file.inputStream().use { load(it) }
        }
        for (name in listOf("FISH_API_KEY", "FISH_REFERENCE_ID")) {
            val value = localProps.getProperty(name, "")
            buildConfigField("String", name, "\"$value\"")
        }
    }
    // Install the release build: it animates smoothly, and adb cannot read its data. Same signature as before.
    buildTypes { release { signingConfig = signingConfigs.getByName("debug") } }
    buildFeatures { compose = true; buildConfig = true }
    sourceSets["main"].java.srcDir("../shared")
    sourceSets["main"].res.srcDir("../shared/res")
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
