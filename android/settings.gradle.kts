pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "PinTracer"
include(":core")
// Telefoon en horloge doen mee zodra hun map er is.
listOf("phone", "wear").filter { file("$it/build.gradle.kts").exists() }.forEach { include(":$it") }
