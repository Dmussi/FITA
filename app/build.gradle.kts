plugins {
    id("com.android.application") version "8.7.3"
    id("org.jetbrains.kotlin.android") version "2.0.21"
}

android {
    namespace = "app.mussi.fita"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.mussi.fita.launcher"
        minSdk = 28
        targetSdk = 35
        versionCode = 140
        versionName = "1.10.0"
        resValue("string", "app_name", "FITA")
        // FITA's name at Google, for saves in Google Drive. An app on a device
        // can't hide it, and Google doesn't count on that. Without it the
        // Google Drive row isn't there.
        resValue("string", "drive_id", System.getenv("FITA_DRIVE_ID").orEmpty().trim())
        // FITA's key at ScreenScraper, not in plain sight: they ask for that.
        fun veiled(name: String) = System.getenv(name).orEmpty().trim().toByteArray().withIndex().joinToString("") { (i, b) -> "%02x".format((b.toInt() xor (i * 7 + 41)) and 255) }
        resValue("string", "scraper_id", veiled("SCREENSCRAPER_DEV_ID"))
        resValue("string", "scraper_key", veiled("SCREENSCRAPER_DEV_PASSWORD"))
        resValue("string", "scraper_name", System.getenv("SCREENSCRAPER_SOFTNAME").orEmpty().trim().ifBlank { "FITA" })
        resValue("string", "drive_secret", System.getenv("FITA_DRIVE_SECRET").orEmpty().trim())
    }
    // The previews' one key (android.yml). Named here because Android's build
    // looks for its debug key in another folder on GitHub's machines, and made
    // a new one each time: every preview had to be installed from scratch.
    System.getenv("FITA_PREVIEW_KEY")?.let { signingConfigs.getByName("debug").storeFile = file(it) }
    buildTypes.getByName("debug") {
        // The preview is an app of its own: it sits beside today's FITA.
        applicationIdSuffix = ".next"
        versionNameSuffix = "-preview" + (System.getenv("GITHUB_RUN_NUMBER")?.let { ".$it" } ?: "")
        resValue("string", "app_name", "FITA Next")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    // FITA's own Syncthing is a program, not a library: Android only lets it run as a file of its own.
    packaging { jniLibs { useLegacyPackaging = true; keepDebugSymbols += "**/libsyncthing.so" } }
}

// Each preview is newer than the last, so one can take the other's place.
androidComponents.onVariants(androidComponents.selector().withBuildType("debug")) { v ->
    v.outputs.forEach { it.versionCode.set(100 + (System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 0)) }
}

dependencies {
    implementation(project(":core"))
    implementation("com.google.zxing:core:3.5.3")
}
