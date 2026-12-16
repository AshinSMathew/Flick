import java.net.URI
import java.util.Properties

plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
    id("com.google.devtools.ksp")
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}

android {
    namespace = "com.anonymous.scrollmeter"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.anonymous.scrollmeter"
        minSdk = 26
        targetSdk = 35
        versionCode = providers.gradleProperty("releaseCode").orNull?.toInt() ?: 6
        versionName = providers.gradleProperty("releaseVersion").getOrElse("1.0.1")
        val endpoint = providers.gradleProperty("scrollMeterUpdateUrl")
            .getOrElse("https://github.com/AshinSMathew/ScrollMeter/releases/latest/download/update.json")
        val uri = URI(endpoint)
        require(uri.scheme == "https" && uri.host != null && uri.userInfo == null && uri.fragment == null)
        buildConfigField("String", "UPDATE_URL", "\"$endpoint\"")
        for (key in listOf("SUPABASE_URL", "SUPABASE_PUBLISHABLE_KEY")) {
            val value = (localProperties.getProperty(key) ?: providers.gradleProperty(key).orNull).orEmpty().trim()
            if (key == "SUPABASE_PUBLISHABLE_KEY") {
                require(value.isEmpty() || value.startsWith("sb_publishable_")) {
                    "Use a Supabase publishable key beginning with sb_publishable_"
                }
            }
            require(value.none { it == '"' || it == '\\' || it.isISOControl() })
            buildConfigField("String", key, "\"$value\"")
        }
    }

    if (file("debug.keystore").exists()) {
        signingConfigs.getByName("debug") { storeFile = file("debug.keystore") }
    }
    val releaseKey = signingConfigs.create("privateRelease") {
        storeFile = System.getenv("SCROLL_STORE_FILE")?.let { file(it) }
        storePassword = System.getenv("SCROLL_STORE_PASSWORD")
        keyAlias = System.getenv("SCROLL_KEY_ALIAS")
        keyPassword = System.getenv("SCROLL_KEY_PASSWORD")
        require(storeFile?.name != "debug.keystore")
    }
    if (releaseKey.storeFile != null) {
        buildTypes.getByName("release") { signingConfig = releaseKey }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.datastore:datastore-preferences:1.1.2")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("com.google.code.gson:gson:2.10.1")
    testImplementation("junit:junit:4.13.2")
}

