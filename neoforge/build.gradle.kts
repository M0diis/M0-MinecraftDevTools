plugins {
    id("net.neoforged.moddev")
}

apply(from = rootProject.file("gradle/loader.gradle.kts"))
apply(from = rootProject.file("gradle/sanitize-jarjar.gradle.kts"))
evaluationDependsOn(":kotlin-neoforge")

val withKotlin = extra["withKotlin"] as Boolean
val selftest: SourceSet = sourceSets["selftest"]

// Only Minecraft and NeoForge on the classpath: mods and the script libraries have to come from the jars.
val prodtest: SourceSet = sourceSets.create("prodtest")

neoForge {
    version = rootProject.property("neoforge_version") as String
    accessTransformers.from(rootProject.file("common/src/main/resources/META-INF/accesstransformer.cfg"))

    addModdingDependenciesTo(selftest)
    addModdingDependenciesTo(prodtest)

    mods {
        create("m0_dev_tools") {
            sourceSet(sourceSets["main"])
        }
        create("m0dev_selftest") {
            sourceSet(selftest)
        }
    }

    runs {
        create("client") {
            client()
            programArguments.addAll("--username", "M0dii")
            loadedMods.set(listOf(mods["m0_dev_tools"]))
        }
        create("server") {
            server()
            programArgument("--nogui")
            gameDirectory.set(file("run-server"))
            loadedMods.set(listOf(mods["m0_dev_tools"]))
        }
        create("selfTest") {
            client()
            sourceSet.set(selftest)
            gameDirectory.set(file("run-selftest"))
            systemProperty("m0dev.selftest.kotlin", withKotlin.toString())
            systemProperty("m0dev.selftest.only", providers.gradleProperty("m0only").getOrElse(""))
        }
        // A fresh world with a test station for every module group; see DebugMap.
        create("debugMap") {
            client()
            sourceSet.set(selftest)
            gameDirectory.set(file("run-debugmap"))
            programArguments.addAll("--username", "M0dii")
            systemProperty("m0dev.debugmap", "true")
            systemProperty("m0dev.debugmap.exit",
                providers.gradleProperty("m0dev.debugmap.exit").isPresent.toString())
        }
        create("serverSelfTest") {
            // The vanilla game test server needs no EULA and closes itself.
            type.set("gameTestServer")
            sourceSet.set(selftest)
            gameDirectory.set(file("run-servertest"))
        }
        create("productionSelfTest") {
            client()
            sourceSet.set(prodtest)
            gameDirectory.set(file("run-prodtest"))
            loadedMods.set(emptyList())
            systemProperty("m0dev.selftest.kotlin", withKotlin.toString())
        }
    }
}

val productionMods = configurations.create("productionMods") {
    isTransitive = false
}

repositories {
    // Baritone's NeoForge jar, nested into the mod with jar-in-jar (LGPL-3.0, unmodified).
    maven {
        url = uri(rootProject.file("libs/maven"))
        metadataSources { artifact() }
        content { includeGroup("baritone") }
    }
}

dependencies {
    libraryClosure(scriptingDependencies() + seedfindingDependencies() + editorDependencies()).forEach { "jarJar"(it) }
    "jarJar"("baritone:baritone-api-neoforge") {
        version {
            strictly("[1.20.0,2)")
            prefer("1.20.0")
        }
    }
}

val installProductionMods = tasks.register<Sync>("installProductionMods") {
    from(tasks.named("jar"), tasks.named("selftestJar"), productionMods)
    if (withKotlin) {
        from(project(":kotlin-neoforge").tasks.named("jar"))
    }
    into(file("run-prodtest/mods"))
}

tasks.configureEach {
    if (name == "runProductionSelfTest") {
        dependsOn(installProductionMods)
    }
}

tasks.processResources {
    // NeoForge looks for the mod icon at the root of the jar.
    from(rootProject.file("common/src/main/resources/assets/m0-dev-tools/icon.png")) {
        rename { "logo.png" }
    }
}

java {
    withSourcesJar()
}
