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
        versionCode = 100
        versionName = "1.0.0"
        resValue("string", "app_name", "FITA")
    }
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
}

dependencies { implementation(project(":core")) }
