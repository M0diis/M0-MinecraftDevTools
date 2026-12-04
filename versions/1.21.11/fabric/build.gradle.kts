import net.fabricmc.loom.task.prod.ClientProductionRunTask

// The Fabric jar for Minecraft 1.21.11 (Java 21, Mojang mappings remapped by Loom). Its sources are generated from the
// 26.3 sources by VersionTransform with the rules in versions/1.21.11; edit those, never the generated copy.
plugins {
    id("net.fabricmc.fabric-loom-remap")
}

val versionDir = rootProject.file("versions/1.21.11")
val minecraftVersion = "1.21.11"
val fabricApiModule = "net.fabricmc.fabric-api:fabric-api:${property("mc1_21_11_fabric_api")}"

version = (rootProject.property("mod_version") as String).replaceFirst(Regex("^j[0-9]+-mc[0-9.]+-"), "j21-mc$minecraftVersion-")

extensions.configure<JavaPluginExtension> {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}
tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
    // `-Pm0dev.allErrors` lists every error (javac stops after import errors by default) while porting.
    if (providers.gradleProperty("m0dev.allErrors").isPresent) {
        options.compilerArgs.addAll(listOf("-Xmaxerrs", "30000", "-XDshould-stop.ifError=FLOW"))
    }
}

dependencies {
    minecraft("com.mojang:minecraft:$minecraftVersion")
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    modImplementation(fabricApiModule)
    // Only for the config button; Mod Menu itself stays optional.
    modCompileOnly("maven.modrinth:modmenu:${property("mc1_21_11_modmenu")}")

    val lombok = "org.projectlombok:lombok:${rootProject.property("lombok_version")}"
    compileOnly(lombok)
    annotationProcessor(lombok)
    compileOnly("net.fabricmc:sponge-mixin:${property("mixin_version")}")
    compileOnly("io.github.llamalad7:mixinextras-common:${property("mixinextras_version")}")
    scriptingDependencies().forEach { implementation(it) }
    libraryClosure(scriptingDependencies()).forEach { "include"(it) }
    "productionRuntimeMods"(fabricApiModule)
    // The intermediary jar, which Loom remaps to the Mojang names for compiling; the plain API jar has obfuscated names.
    modCompileOnly(files(rootProject.file("libs/baritone-1.21.11/baritone-api-fabric-1.17.0.jar")))
}

// Loom reads the access widener while the project is configured, before any task has run, so this one file is
// converted right here (the same rewrite as in rules.txt).
val accessWidener = layout.buildDirectory.file("access-widener/m0dev.accesswidener").get().asFile.also { target ->
    target.parentFile.mkdirs()
    target.writeText(rootProject.file("fabric/src/main/resources/m0dev.accesswidener").readText()
        .replace("accessWidener v2 official", "accessWidener v2 named") +
        versionDir.resolve("accesswidener.extra").readText())
}

val generatedJava = layout.buildDirectory.dir("generated/java")
val generatedResources = layout.buildDirectory.dir("generated/resources")

val generateSources = tasks.register("generateSources") {
    description = "Builds the 1.21.11 sources from the 26.3 sources and this version's rules."
    val roots = listOf("core", "platform", "common", "fabric").map { rootProject.file("$it/src/main/java") }
    val resources = listOf(rootProject.file("common/src/main/resources"), rootProject.file("fabric/src/main/resources"))
    inputs.files(roots, resources)
    inputs.files(versionDir.resolve("rules.txt"), versionDir.resolve("accesswidener.extra"))
    inputs.dir(versionDir.resolve("overlay"))
    inputs.dir(versionDir.resolve("overlay-fabric"))
    inputs.file(accessWidener)
    outputs.dirs(generatedJava, generatedResources)
    doLast {
        val result = VersionTransform.run(roots, resources, versionDir,
            generatedJava.get().asFile, generatedResources.get().asFile,
            overlayNames = listOf("overlay", "overlay-fabric"))
        accessWidener.copyTo(generatedResources.get().asFile.resolve("m0dev.accesswidener"), overwrite = true)
        logger.lifecycle("Generated ${result.files} files with ${result.rules} rules; dropped ${result.deleted.size}.")
    }
}

sourceSets["main"].java.setSrcDirs(listOf(generatedJava))
sourceSets["main"].resources.setSrcDirs(listOf(generatedResources))

tasks.named("compileJava") { dependsOn(generateSources) }
tasks.named<ProcessResources>("processResources") {
    dependsOn(generateSources)
    val modVersion = project.version.toString()
    inputs.property("version", modVersion)
    filesMatching("fabric.mod.json") { expand("version" to modVersion) }
    // NeoForge's equivalent of the access widener; Fabric does not read it.
    exclude("META-INF/accesstransformer.cfg")
    from(rootProject.file("libs/baritone-1.21.11/baritone-api-fabric-1.17.0.jar")) { into("META-INF/jars") }
}

configure<BasePluginExtension> {
    archivesName.set("${rootProject.property("archives_base_name")}-fabric")
    libsDirectory.set(rootProject.layout.buildDirectory.dir("libs"))
}

tasks.named<Jar>("jar") {
    from(rootProject.file("LICENSE")) { rename { "${it}_M0-DevTools" } }
}

loom {
    // The mixin configs only exist after generateSources, so Loom cannot find them itself; this makes it run the
    // mixin annotation processor (the Mojang names in the mixins become intermediary names in a refmap).
    mixin.useLegacyMixinAp.set(true)
    mixin.add(sourceSets["main"], "m0-dev-tools-refmap.json")
    accessWidenerPath.set(accessWidener)
    runs {
        named("client") {
            programArguments.addAll("--username", "M0dii")
        }
    }
}

// Development-only end-to-end test (common/src/selftest and fabric/src/selftest), as in the 26.3 build.
val selftest: SourceSet = sourceSets.create("selftest") {
    compileClasspath += sourceSets["main"].compileClasspath + sourceSets["main"].output
    runtimeClasspath += sourceSets["main"].runtimeClasspath + sourceSets["main"].output
}
val generatedSelfTestJava = layout.buildDirectory.dir("generated/selftest-java")
val generatedSelfTestResources = layout.buildDirectory.dir("generated/selftest-resources")

val generateSelfTestSources = tasks.register("generateSelfTestSources") {
    val roots = listOf("common", "fabric").map { rootProject.file("$it/src/selftest/java") }
    val resources = listOf(rootProject.file("fabric/src/selftest/resources"))
    inputs.files(roots, resources)
    inputs.files(versionDir.resolve("rules.txt"), versionDir.resolve("accesswidener.extra"))
    outputs.dirs(generatedSelfTestJava, generatedSelfTestResources)
    doLast {
        VersionTransform.run(roots, resources, versionDir, generatedSelfTestJava.get().asFile,
            generatedSelfTestResources.get().asFile, overlayNames = emptyList())
    }
}
selftest.java.setSrcDirs(listOf(generatedSelfTestJava))
selftest.resources.setSrcDirs(listOf(generatedSelfTestResources))
tasks.named("compileSelftestJava") { dependsOn(generateSelfTestSources) }
tasks.named("processSelftestResources") { dependsOn(generateSelfTestSources) }

tasks.register<Jar>("selftestJar") {
    from(selftest.output)
    archiveBaseName.set("selftest-fabric-1.21.11")
    destinationDirectory.set(layout.buildDirectory.dir("selftest"))
}

loom {
    mods {
        create("m0-dev-tools") { sourceSet(sourceSets["main"]) }
        create("m0-dev-tools-selftest") { sourceSet(selftest) }
    }
    runs {
        create("selfTest") {
            inherit(getByName("client"))
            displayName.set("Self Test")
            sourceSet.set("selftest")
            runDirectory.set(layout.projectDirectory.dir("run-selftest"))
            systemProperties.put("m0dev.selftest.kotlin", "false")
        }
        create("debugMap") {
            inherit(getByName("client"))
            displayName.set("Debug Map")
            sourceSet.set("selftest")
            runDirectory.set(layout.projectDirectory.dir("run-debugmap"))
            systemProperties.put("m0dev.debugmap", "true")
            systemProperties.put("m0dev.debugmap.exit", providers.gradleProperty("m0dev.debugmap.exit")
                .map { "true" }.orElse("false"))
        }
    }
}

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

// The game started the way a player starts it: the loader, the release jar and Fabric API, with the real
// (intermediary) names, so the refmap of the mixins is what is tested.
tasks.register<ClientProductionRunTask>("runProductionClient") {
    mods.from(tasks.named("remapJar"))
    runDir.set(layout.projectDirectory.dir("run-prod"))
}

// The self test remapped to the real names, to run it with the release jar (a production run).
val remapSelftestJar = tasks.register<net.fabricmc.loom.task.RemapJarTask>("remapSelftestJar") {
    val selftestJar = tasks.named<Jar>("selftestJar")
    dependsOn(selftestJar)
    inputFile.set(selftestJar.flatMap { it.archiveFile })
    archiveFileName.set("selftest-fabric-1.21.11-remapped.jar")
    destinationDirectory.set(layout.buildDirectory.dir("selftest"))
    sourceNamespace.set("named")
    targetNamespace.set("intermediary")
    classpath.from(sourceSets["main"].compileClasspath, sourceSets["main"].output)
}

tasks.register<ClientProductionRunTask>("runProductionSelfTest") {
    mods.from(tasks.named("remapJar"), remapSelftestJar)
    runDir.set(layout.projectDirectory.dir("run-prodtest"))
    jvmArgs.add("-Dm0dev.selftest.kotlin=false")
}
