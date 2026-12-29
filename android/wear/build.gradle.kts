plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "nl.golfgps.wear"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        // Gelijk aan de telefoon-app: alleen dan mogen de twee met elkaar praten.
        applicationId = "nl.golfgps.app"
        minSdk = 30
        targetSdk = 36
        versionCode = 100 + (System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 0)
        versionName = "0.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        release {
            // shortcut: debugsleutel, tot de gedeelde sleutel van telefoon en horloge er is.
            signingConfig = signingConfigs.getByName("debug")
        }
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
    implementation("androidx.wear.compose:compose-foundation:1.7.2")
    implementation("androidx.wear:wear-ongoing:1.1.1")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit:${libs.versions.kotlin.get()}")
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.7.0")
}

// De tests lezen de baanbestanden van de iPhone-app.
tasks.withType<Test>().configureEach { systemProperty("courses", rootDir.resolve("../App/Resources/courses").path) }
