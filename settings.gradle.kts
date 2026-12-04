pluginManagement {
    repositories {
        maven {
            name = "Fabric"
            url = uri("https://maven.fabricmc.net/")
        }
        maven {
            name = "NeoForge"
            url = uri("https://maven.neoforged.net/releases")
        }
        mavenCentral()
        gradlePluginPortal()
    }

    // Plugin versions live in gradle.properties.
    plugins {
        id("net.fabricmc.fabric-loom") version providers.gradleProperty("loom_version").get()
        id("net.neoforged.moddev") version providers.gradleProperty("moddev_version").get()
    }
}

rootProject.name = "m0-dev-tools"

include("core", "platform", "common", "fabric", "neoforge")

// Kotlin scripting, shipped separately because of its size.
include("kotlin-fabric", "kotlin-neoforge")
project(":kotlin-fabric").projectDir = file("addons/kotlin/fabric")
project(":kotlin-neoforge").projectDir = file("addons/kotlin/neoforge")
