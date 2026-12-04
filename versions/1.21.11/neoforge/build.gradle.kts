// The NeoForge jar for Minecraft 1.21.11 (Java 21). Like the Fabric one, its sources are generated from the 26.3
// sources by VersionTransform with the rules in versions/1.21.11 (rules.txt, then rules-neoforge.txt).
plugins {
    id("net.neoforged.moddev")
}

val versionDir = rootProject.file("versions/1.21.11")
val minecraftVersion = "1.21.11"

version = (rootProject.property("mod_version") as String).replaceFirst(Regex("^j[0-9]+-mc[0-9.]+-"), "j21-mc$minecraftVersion-")

extensions.configure<JavaPluginExtension> {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}
tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
    if (providers.gradleProperty("m0dev.allErrors").isPresent) {
        options.compilerArgs.addAll(listOf("-Xmaxerrs", "30000", "-XDshould-stop.ifError=FLOW"))
    }
}

// NeoForge reads the access transformers while the project is configured, so this one file is built right here:
// the shared one plus what only 1.21.11 needs.
val accessTransformer = layout.buildDirectory.file("access-transformer/accesstransformer.cfg").get().asFile.also { target ->
    target.parentFile.mkdirs()
    target.writeText(rootProject.file("common/src/main/resources/META-INF/accesstransformer.cfg").readText() +
        "\n" + versionDir.resolve("accesstransformer.extra").readText())
}

val selftest: SourceSet = sourceSets.create("selftest") {
    compileClasspath += sourceSets["main"].compileClasspath + sourceSets["main"].output
    runtimeClasspath += sourceSets["main"].runtimeClasspath + sourceSets["main"].output
}

neoForge {
    version = property("mc1_21_11_neoforge") as String
    accessTransformers.from(accessTransformer)
    addModdingDependenciesTo(selftest)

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
        create("selfTest") {
            client()
            sourceSet.set(selftest)
            gameDirectory.set(file("run-selftest"))
            systemProperty("m0dev.selftest.kotlin", "false")
            jvmArguments.addAll("-Dmixin.debug.verbose=true", "-Dmixin.debug.export=false")
        }
    }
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
    val lombok = "org.projectlombok:lombok:${rootProject.property("lombok_version")}"
    compileOnly(lombok)
    annotationProcessor(lombok)
    compileOnly("net.fabricmc:sponge-mixin:${property("mixin_version")}")
    compileOnly("io.github.llamalad7:mixinextras-common:${property("mixinextras_version")}")
    scriptingDependencies().forEach { implementation(it) }
    // Baritone's NeoForge jar uses the Mojang names this build compiles against.
    compileOnly(files(rootProject.file("libs/baritone-1.21.11/baritone-api-neoforge-1.17.0.jar")))

    // NeoForge 21.11 ships MixinExtras 0.5.3, which fails on some of this mod's injectors; the newer one nested in the
    // mod wins (the highest version is used), and the same one is put on the dev run's classpath.
    "jarJar"("io.github.llamalad7:mixinextras-neoforge") {
        version {
            strictly("[0.5.5,0.6)")
            prefer(rootProject.property("mixinextras_version") as String)
        }
    }
    runtimeOnly("io.github.llamalad7:mixinextras-neoforge:${rootProject.property("mixinextras_version")}")
    libraryClosure(scriptingDependencies()).forEach { "jarJar"(it) }
    "jarJar"("baritone:baritone-api-neoforge") {
        version {
            strictly("[1.17.0,2)")
            prefer("1.17.0")
        }
    }
}

val generatedJava = layout.buildDirectory.dir("generated/java")
val generatedResources = layout.buildDirectory.dir("generated/resources")

val generateSources = tasks.register("generateSources") {
    description = "Builds the 1.21.11 sources from the 26.3 sources and this version's rules."
    val roots = listOf("core", "platform", "common", "neoforge").map { rootProject.file("$it/src/main/java") }
    val resources = listOf(rootProject.file("common/src/main/resources"), rootProject.file("neoforge/src/main/resources"))
    inputs.files(roots, resources)
    inputs.files(versionDir.resolve("rules.txt"), versionDir.resolve("rules-neoforge.txt"))
    inputs.dir(versionDir.resolve("overlay"))
    inputs.dir(versionDir.resolve("overlay-neoforge"))
    inputs.file(accessTransformer)
    outputs.dirs(generatedJava, generatedResources)
    doLast {
        val result = VersionTransform.run(roots, resources, versionDir,
            generatedJava.get().asFile, generatedResources.get().asFile,
            overlayNames = listOf("overlay", "overlay-neoforge"),
            ruleFiles = listOf("rules.txt", "rules-neoforge.txt"))
        accessTransformer.copyTo(generatedResources.get().asFile.resolve("META-INF/accesstransformer.cfg"), overwrite = true)
        logger.lifecycle("Generated ${result.files} files with ${result.rules} rules; dropped ${result.deleted.size}.")
    }
}

sourceSets["main"].java.setSrcDirs(listOf(files(generatedJava).builtBy(generateSources)))
sourceSets["main"].resources.setSrcDirs(listOf(files(generatedResources).builtBy(generateSources)))

tasks.named("compileJava") { dependsOn(generateSources) }
tasks.named<ProcessResources>("processResources") {
    dependsOn(generateSources)
    val modVersion = project.version.toString()
    // NeoForge versions must start with a number: "j21-mc1.21.11-2.5.0-BETA" is declared there as "2.5.0-BETA".
    val numericVersion = modVersion.replaceFirst(Regex("^j[0-9]+-mc[0-9.]+-"), "")
    inputs.property("numericVersion", numericVersion)
    filesMatching("META-INF/neoforge.mods.toml") { expand("version" to numericVersion) }
    // NeoForge looks for the mod icon at the root of the jar.
    from(rootProject.file("common/src/main/resources/assets/m0-dev-tools/icon.png")) { rename { "logo.png" } }
}

configure<BasePluginExtension> {
    archivesName.set("${rootProject.property("archives_base_name")}-neoforge")
    libsDirectory.set(rootProject.layout.buildDirectory.dir("libs"))
}

tasks.named<Jar>("jar") {
    from(rootProject.file("LICENSE")) { rename { "${it}_M0-DevTools" } }
}

// NeoForge's setup tasks read the resources of the main source set (to find access transformers).
tasks.configureEach {
    if (name == "createMinecraftArtifacts" || name.startsWith("prepare") || name.startsWith("ideSync") || name == "neoFormJoined") {
        dependsOn(generateSources)
    }
}

// Development-only end-to-end test (common/src/selftest and neoforge/src/selftest), as in the 26.3 build.
val generatedSelfTestJava = layout.buildDirectory.dir("generated/selftest-java")
val generatedSelfTestResources = layout.buildDirectory.dir("generated/selftest-resources")

val generateSelfTestSources = tasks.register("generateSelfTestSources") {
    val roots = listOf("common", "neoforge").map { rootProject.file("$it/src/selftest/java") }
    val resources = listOf(rootProject.file("neoforge/src/selftest/resources"))
    inputs.files(roots, resources)
    inputs.files(versionDir.resolve("rules.txt"), versionDir.resolve("rules-neoforge.txt"))
    outputs.dirs(generatedSelfTestJava, generatedSelfTestResources)
    doLast {
        VersionTransform.run(roots, resources, versionDir, generatedSelfTestJava.get().asFile,
            generatedSelfTestResources.get().asFile, overlayNames = emptyList(),
            ruleFiles = listOf("rules.txt", "rules-neoforge.txt"))
    }
}
selftest.java.setSrcDirs(listOf(files(generatedSelfTestJava).builtBy(generateSelfTestSources)))
selftest.resources.setSrcDirs(listOf(files(generatedSelfTestResources).builtBy(generateSelfTestSources)))
tasks.named("compileSelftestJava") { dependsOn(generateSelfTestSources) }
tasks.named("processSelftestResources") { dependsOn(generateSelfTestSources) }

// The self test writes a report; the build fails when it did not finish or has failures.
tasks.configureEach {
    if (name != "runSelfTest") return@configureEach
    val report = project.file("run-selftest/selftest-report.txt")
    doFirst {
        report.delete()
        project.file("run-selftest/config").deleteRecursively()
    }
    doLast {
        if (!report.exists()) throw GradleException("The self test did not finish; see the game log.")
        val lines = report.readLines()
        if (!lines.last().endsWith("failures=0")) {
            throw GradleException("Self test failed:" + System.lineSeparator() +
                lines.filter { it.startsWith("FAIL") }.joinToString(System.lineSeparator()))
        }
    }
}
