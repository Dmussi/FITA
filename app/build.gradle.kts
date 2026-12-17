import java.util.Base64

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
        versionCode = 18
        versionName = "0.9.0"
    }
    buildTypes.getByName("debug") { applicationIdSuffix = ".debug" }
    buildTypes.all {
        for(key in listOf("SCREENSCRAPER_DEV_ID","SCREENSCRAPER_DEV_PASSWORD","SCREENSCRAPER_SOFTNAME","THEGAMESDB_API_KEY")) {
            val raw=if(name=="release") System.getenv(key).orEmpty().trim() else ""
            val encoded=Base64.getEncoder().encodeToString(raw.toByteArray())
            resValue("string",key.lowercase(),encoded)
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation("androidx.core:core:1.13.1")
    testImplementation("junit:junit:4.13.2")
    // Android's own org.json is a stub in unit tests; PlayLogTest needs the real one.
    testImplementation("org.json:json:20240303")
}
