// NeoForge build of the Kotlin scripting add-on: the Kotlin libraries, nested in one mod jar.
plugins {
    id("net.neoforged.moddev")
}

apply(from = rootProject.file("gradle/sanitize-jarjar.gradle.kts"))

version = rootProject.property("kotlin_addon_version") as String

val archivesBaseName = rootProject.property("archives_base_name") as String

base {
    archivesName.set("$archivesBaseName-Kotlin-neoforge")
    libsDirectory.set(rootProject.layout.buildDirectory.dir("libs"))
}

neoForge {
    version = rootProject.property("neoforge_version") as String
}

dependencies {
    libraryClosure(kotlinDependencies()).forEach { "jarJar"(it) }
}

tasks.processResources {
    val addonVersion = project.version.toString()
    inputs.property("version", addonVersion)
    filesMatching("META-INF/neoforge.mods.toml") {
        expand("version" to addonVersion)
    }
}

tasks.named<Jar>("jar") {
    from(rootProject.file("LICENSE")) {
        rename { "${it}_$archivesBaseName" }
    }
}
