import java.util.Base64

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// "wachtwoord:sleutelbestand in base64". Zonder deze geheime waarde tekent Android met een tijdelijke testsleutel.
val signing = System.getenv("ANDROID_SIGNING").orEmpty()

android {
    namespace = "nl.golfgps.phone"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "nl.golfgps.app" // niet wijzigen: anders komt er een tweede app op de telefoon
        minSdk = 26
        targetSdk = 37
        versionCode = 100 + (System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 0)
        versionName = "0.10.1" // gelijk aan de bovenste versie in ChangelogScreen.kt
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        if (signing.isNotBlank()) create("release") {
            val password = signing.substringBefore(":")
            storeFile = layout.buildDirectory.file("signing.p12").get().asFile.apply {
                parentFile.mkdirs()
                writeBytes(Base64.getMimeDecoder().decode(signing.substringAfter(":").trim()))
            }
            storeType = "PKCS12"
            storePassword = password
            keyAlias = "pintracer"
            keyPassword = password
        }
    }
    buildTypes {
        release { signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug") }
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // De bestanden van de iPhone-app zelf, geen kopie.
    sourceSets.getByName("main").assets.directories += listOf(
        "../../App/Resources", "../../App/Assets.xcassets", "../../App/Fonts",
    ).map { file(it).path }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.play.services.wearable)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test)
    androidTestImplementation(libs.test.runner)
    debugImplementation(libs.compose.ui.test.manifest)
}
