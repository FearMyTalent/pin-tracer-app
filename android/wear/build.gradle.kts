import java.util.Base64

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// "wachtwoord:sleutelbestand in base64", dezelfde als van de telefoon-app. Zonder deze waarde tekent Android met een tijdelijke testsleutel.
val signing = System.getenv("ANDROID_SIGNING").orEmpty()

android {
    namespace = "nl.golfgps.wear"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        // Gelijk aan de telefoon-app: alleen dan mogen de twee met elkaar praten.
        applicationId = "nl.golfgps.app"
        minSdk = 30
        targetSdk = 36
        versionCode = 100 + (System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 0)
        versionName = "0.3.1"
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
    // Test precies de app die je installeert.
    testBuildType = "release"
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    // Baanbestanden en titelletter van de iPhone-app, zonder kopie.
    sourceSets.getByName("main").assets.directories += listOf("../../App/Resources/courses", "../../App/Fonts")
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.activity.compose)
    implementation(libs.play.services.wearable)
    // Play-diensten vragen een oude versie, en daarmee werkt het vragen om toestemming niet goed samen.
    constraints { implementation("androidx.fragment:fragment:1.8.9") }
    implementation("androidx.wear.compose:compose-foundation:1.7.2")
    implementation("androidx.wear:wear:1.3.0")
    implementation("androidx.wear:wear-ongoing:1.1.1")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit:${libs.versions.kotlin.get()}")
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.7.0")
}

// De tests lezen de baanbestanden van de iPhone-app.
tasks.withType<Test>().configureEach {
    systemProperty("courses", rootDir.resolve("../App/Resources/courses").path)
    inputs.dir(rootDir.resolve("../App/Resources/courses"))
}
