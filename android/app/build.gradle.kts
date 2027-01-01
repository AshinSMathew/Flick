import java.util.Properties
import groovy.json.JsonSlurper

plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
    id("com.google.devtools.ksp")
    id("com.google.gms.google-services") apply false
}

// The regular debug app has a distinct ID and needs its own Firebase client.
val firebaseConfig = file("google-services.json")
if (firebaseConfig.isFile) {
    val json = JsonSlurper().parseText(firebaseConfig.readText()) as Map<*, *>
    val packages = (json["client"] as List<*>).map {
        val info = (it as Map<*, *>)["client_info"] as Map<*, *>
        (info["android_client_info"] as? Map<*, *>)?.get("package_name")
    }
    require("in.ashinsabu.flick" in packages) { "Register in.ashinsabu.flick in google-services.json" }
    apply(plugin = "com.google.gms.google-services")
    if ("in.ashinsabu.flick.debug" !in packages) {
        tasks.matching { it.name == "processDebugGoogleServices" }.configureEach { enabled = false }
    }
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}

val adMobAppId = localProperties.getProperty("ADMOB_APP_ID").orEmpty().trim()
val adMobBannerId = localProperties.getProperty("ADMOB_BANNER_ID").orEmpty().trim()

val validateReleaseAds by tasks.registering {
    doLast {
        require(adMobAppId.matches(Regex("ca-app-pub-[0-9]{16}~[0-9]{10}")) &&
            adMobBannerId.matches(Regex("ca-app-pub-[0-9]{16}/[0-9]{10}")) &&
            adMobAppId.substringBefore('~') == adMobBannerId.substringBefore('/')) {
            "Set matching ADMOB_APP_ID and ADMOB_BANNER_ID in android/local.properties for release builds."
        }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(validateReleaseAds) }

android {
    namespace = "in.ashinsabu.flick"
    compileSdk = 36

    defaultConfig {
        // Preserve installed apps and their local data across the Flick rename.
        applicationId = "in.ashinsabu.flick"
        minSdk = 26
        targetSdk = 36
        versionCode = providers.gradleProperty("releaseCode").orNull?.toInt() ?: 23
        versionName = providers.gradleProperty("releaseVersion").getOrElse("1.6.2")
        val photon = (localProperties.getProperty("FLICK_PHOTON_URL")
            ?: providers.gradleProperty("FLICK_PHOTON_URL").orNull
            ?: "https://photon.komoot.io").trim().trimEnd('/')
        require(photon.matches(Regex("https://[a-zA-Z0-9.-]+(:[0-9]+)?(/[a-zA-Z0-9._-]+)*")))
        buildConfigField("String", "FLICK_PHOTON_URL", "\"$photon\"")
        val router = (localProperties.getProperty("FLICK_OSRM_URL")
            ?: providers.gradleProperty("FLICK_OSRM_URL").orNull).orEmpty().trim().trimEnd('/')
        require(router.isEmpty() || router.matches(Regex("https://[a-zA-Z0-9.-]+(:[0-9]+)?(/[a-zA-Z0-9._-]+)*")))
        buildConfigField("String", "FLICK_OSRM_URL", "\"$router\"")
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
    buildTypes.getByName("debug") {
        applicationIdSuffix = ".debug"
        manifestPlaceholders["adMobAppId"] = "ca-app-pub-3940256099942544~3347511713"
        buildConfigField("String", "BANNER_AD_UNIT_ID", "\"ca-app-pub-3940256099942544/9214589741\"")
    }
    // Test the registered production package on a spare device, using debug signing and test ads.
    buildTypes.create("fcmDebug") {
        initWith(buildTypes.getByName("debug"))
        applicationIdSuffix = null
        matchingFallbacks += "debug"
    }
    val releaseKey = signingConfigs.create("privateRelease") {
        storeFile = System.getenv("SCROLL_STORE_FILE")?.let { file(it) }
        storePassword = System.getenv("SCROLL_STORE_PASSWORD")
        keyAlias = System.getenv("SCROLL_KEY_ALIAS")
        keyPassword = System.getenv("SCROLL_KEY_PASSWORD")
        require(storeFile?.name != "debug.keystore")
    }
    buildTypes.getByName("release") {
        isDebuggable = false
        manifestPlaceholders["adMobAppId"] = adMobAppId
        buildConfigField("String", "BANNER_AD_UNIT_ID", "\"$adMobBannerId\"")
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        if (releaseKey.storeFile != null) {
            require(releaseKey.storeFile!!.isFile && listOf(releaseKey.keyAlias, releaseKey.storePassword,
                releaseKey.keyPassword).none { it.isNullOrBlank() }) { "Incomplete release signing configuration" }
            signingConfig = releaseKey
        }
    }
    // The release workflow distributes a single APK for all four ABIs.
    packaging.jniLibs.useLegacyPackaging = true
    testOptions.unitTests.isIncludeAndroidResources = true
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
    implementation(platform("com.google.firebase:firebase-bom:34.7.0"))
    implementation("com.google.firebase:firebase-messaging")
    // The full SDK contains Kotlin 2.4 metadata incompatible with Flick's Kotlin 2.0 compiler.
    val adsVersion = "25.6.0"
    implementation("com.google.android.gms:play-services-ads-api:$adsVersion")
    runtimeOnly("com.google.android.gms:play-services-ads:$adsVersion")
    implementation("com.google.android.ump:user-messaging-platform:4.0.0")
    implementation("org.maplibre.gl:android-sdk:12.3.1")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.datastore:datastore-preferences:1.1.2")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("org.robolectric:robolectric:4.14.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
