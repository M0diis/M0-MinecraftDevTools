// Fabric build of the Kotlin scripting add-on: nothing but the Kotlin libraries, nested in one mod jar.
plugins {
    id("net.fabricmc.fabric-loom")
}

version = rootProject.property("kotlin_addon_version") as String

val archivesBaseName = rootProject.property("archives_base_name") as String

base {
    archivesName.set("$archivesBaseName-Kotlin-fabric")
    libsDirectory.set(rootProject.layout.buildDirectory.dir("libs"))
}

dependencies {
    minecraft("com.mojang:minecraft:${property("minecraft_version")}")
    implementation("net.fabricmc:fabric-loader:${property("loader_version")}")

    libraryClosure(kotlinDependencies()).forEach { "include"(it) }
}

tasks.processResources {
    val addonVersion = project.version.toString()
    inputs.property("version", addonVersion)
    filesMatching("fabric.mod.json") {
        expand("version" to addonVersion)
    }
}

tasks.named<Jar>("jar") {
    from(rootProject.file("LICENSE")) {
        rename { "${it}_$archivesBaseName" }
    }
}
