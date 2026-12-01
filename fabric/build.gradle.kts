import net.fabricmc.loom.task.prod.ClientProductionRunTask

plugins {
    id("net.fabricmc.fabric-loom")
}

apply(from = rootProject.file("gradle/loader.gradle.kts"))
evaluationDependsOn(":kotlin-fabric")

val withKotlin = extra["withKotlin"] as Boolean
val fabricApiModule = "net.fabricmc.fabric-api:fabric-api:${property("fabric_version")}"

dependencies {
    minecraft("com.mojang:minecraft:${property("minecraft_version")}")
    implementation("net.fabricmc:fabric-loader:${property("loader_version")}")

    implementation(fabricApiModule)
    // Only for the config button; Mod Menu itself stays optional.
    compileOnly("maven.modrinth:modmenu:${property("modmenu_version")}")

    libraryClosure(scriptingDependencies()).forEach { "include"(it) }

    "productionRuntimeMods"(fabricApiModule)
}

loom {
    accessWidenerPath.set(file("src/main/resources/m0dev.accesswidener"))

    mods {
        create("m0-dev-tools") {
            sourceSet(sourceSets["main"])
        }
        create("m0-dev-tools-selftest") {
            sourceSet(sourceSets["selftest"])
        }
    }

    runs {
        named("client") {
            programArguments.addAll("--username", "M0dii")
        }
        create("selfTest") {
            inherit(getByName("client"))
            displayName.set("Self Test")
            sourceSet.set("selftest")
            runDirectory.set(layout.projectDirectory.dir("run-selftest"))
            systemProperties.put("m0dev.selftest.kotlin", withKotlin.toString())
        }
        // A fresh world with a test station for every module group; see DebugMap.
        create("debugMap") {
            inherit(getByName("client"))
            displayName.set("Debug Map")
            sourceSet.set("selftest")
            runDirectory.set(layout.projectDirectory.dir("run-debugmap"))
            systemProperties.put("m0dev.debugmap", "true")
            systemProperties.put("m0dev.debugmap.exit", providers.gradleProperty("m0dev.debugmap.exit")
                .map { "true" }.orElse("false"))
        }
        create("serverSelfTest") {
            server()
            displayName.set("Server Self Test")
            sourceSet.set("selftest")
            // Fabric API starts the vanilla game test server, which needs no EULA and closes itself.
            jvmArguments.add("-Dfabric-api.gametest")
            runDirectory.set(layout.projectDirectory.dir("run-servertest"))
        }
    }
}

tasks.processResources {
    // NeoForge's equivalent of the access widener; Fabric does not read it.
    exclude("META-INF/accesstransformer.cfg")
}

java {
    withSourcesJar()
}

// A game started the way a player starts it: only the loader, the release jar and its dependency mods.
tasks.register<ClientProductionRunTask>("runProductionSelfTest") {
    mods.from(tasks.named("jar"), tasks.named("selftestJar"))
    if (withKotlin) {
        mods.from(project(":kotlin-fabric").tasks.named("jar"))
    }
    jvmArgs.add("-Dm0dev.selftest.kotlin=$withKotlin")
    runDir.set(layout.projectDirectory.dir("run-prodtest"))
}

fabricApi {
    configureTests {
        createSourceSet.set(true)
        modId.set("m0-dev-tools-test")
        enableGameTests.set(false)
        enableClientGameTests.set(true)
    }
}

loom.runs.named("clientGameTest") {
    jvmArguments.add("-Dfabric.disableErrorGui=true")
}
