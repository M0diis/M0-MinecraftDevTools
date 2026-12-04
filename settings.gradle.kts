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
        id("net.fabricmc.fabric-loom-remap") version providers.gradleProperty("loom_version").get()
        id("net.neoforged.moddev") version providers.gradleProperty("moddev_version").get()
    }
}

rootProject.name = "m0-dev-tools"

include("core", "platform", "common", "fabric", "neoforge")

// Kotlin scripting, shipped separately because of its size.
include("kotlin-fabric", "kotlin-neoforge")
project(":kotlin-fabric").projectDir = file("addons/kotlin/fabric")
project(":kotlin-neoforge").projectDir = file("addons/kotlin/neoforge")

// Older Minecraft versions, built from the 26.3 sources by VersionTransform; see docs/version-support.md.
include("fabric-1.21.11")
project(":fabric-1.21.11").projectDir = file("versions/1.21.11/fabric")
include("neoforge-1.21.11")
project(":neoforge-1.21.11").projectDir = file("versions/1.21.11/neoforge")
