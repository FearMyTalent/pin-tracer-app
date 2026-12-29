plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

android {
    namespace = "nl.golfgps.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "nl.golfgps.app"
        minSdk = 29
        targetSdk = 34
        versionCode = System.getenv("BUILD_NUMBER")?.toInt() ?: 1
        versionName = "0.1"
    }
    System.getenv("KEYSTORE_FILE")?.let { path ->
        signingConfigs.getByName("debug") {
            storeFile = file(path)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = "pintracer"
            keyPassword = System.getenv("KEYSTORE_PASSWORD")
        }
    }
    sourceSets["main"].java.srcDir("../shared")
    sourceSets["main"].assets.srcDir("../../App/Resources/courses")
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
