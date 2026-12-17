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
        versionCode = 11
        versionName = "0.8.2"
    }
    buildTypes.getByName("debug") { applicationIdSuffix = ".debug" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation("androidx.core:core:1.13.1")
    testImplementation("junit:junit:4.13.2")
}
