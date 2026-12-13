plugins {
    id("net.fabricmc.fabric-loom") apply false
    id("net.neoforged.moddev") apply false
}

subprojects {
    apply(plugin = "java")

    group = rootProject.property("maven_group") as String

    repositories {
        mavenCentral()
        // JitPack hosts several GitHub-built artifacts (e.g. com.github.kdl-org:kdl4j)
        maven {
            url = uri("https://jitpack.io")
        }
        // The seedfinding libraries behind the seed cracker; LattiCG has a repository of its own.
        maven {
            name = "SeedFinding"
            url = uri("https://maven-snapshots.seedfinding.com/")
            content {
                includeGroup("com.seedfinding")
                excludeModule("com.seedfinding", "latticg")
            }
        }
        maven {
            name = "LattiCG"
            url = uri("https://maven.latticg.com/")
            content {
                includeModule("com.seedfinding", "latticg")
            }
        }
        exclusiveContent {
            forRepository {
                maven {
                    name = "Modrinth"
                    url = uri("https://api.modrinth.com/maven")
                }
            }
            filter {
                includeGroup("maven.modrinth")
            }
        }
    }

    // kotlin-shell's 2019-era coroutines artifact shadows the kotlinx-coroutines-core-jvm the Kotlin 2.x compiler needs.
    configurations.configureEach {
        exclude(group = "org.jetbrains.kotlinx", module = "kotlinx-coroutines-core")
    }

    extensions.configure<JavaPluginExtension> {
        toolchain.languageVersion.set(JavaLanguageVersion.of(25))
    }

    tasks.withType<JavaCompile>().configureEach {
        options.release.set(25)
        options.encoding = "UTF-8"
        // Real parameter names for the script editor's completion (m0.sleep(millis) instead of m0.sleep(num1)).
        options.compilerArgs.add("-parameters")
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }
}

// The mod itself. The add-on projects only package libraries.
configure(listOf(project(":core"), project(":platform"), project(":common"), project(":fabric"), project(":neoforge"))) {
    version = rootProject.property("mod_version") as String

    dependencies {
        val lombok = "org.projectlombok:lombok:${rootProject.property("lombok_version")}"
        "compileOnly"(lombok)
        "annotationProcessor"(lombok)

        scriptingDependencies().forEach { "implementation"(it) }
        editorDependencies().forEach { "implementation"(it) }
        // The mc_* libraries stay at the exact commits they are pinned to: resolving their dependencies would swap in releases.
        seedfindingDependencies().forEach { notation ->
            "implementation"(notation) { isTransitive = !notation.contains(":mc_") }
        }
        // Baritone is optional at runtime: the mod only talks to its API when the Baritone mod is installed.
        "compileOnly"(files(rootProject.file("libs/baritone/baritone-api-1.20.0.jar")))
    }
}

// Shortcuts for the development clients: `./gradlew runFabric` and `./gradlew runNeoForge`.
mapOf("runFabric" to "fabric", "runNeoForge" to "neoforge").forEach { (taskName, loader) ->
    tasks.register(taskName) {
        group = "application"
        description = "Runs the $loader development client."
        dependsOn(":$loader:runClient")
    }
}
