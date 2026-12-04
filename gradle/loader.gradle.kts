// Shared setup for the loader projects: compile the sources of all three layers (core, platform, common) and the
// common resources into this project's jar.
// Applied scripts get no generated accessors, so extensions and configurations are looked up explicitly.
val commonJava = configurations.create("commonJava") {
    isCanBeResolved = true
    isCanBeConsumed = false
}
val commonResources = configurations.create("commonResources") {
    isCanBeResolved = true
    isCanBeConsumed = false
}

// Development runs include Kotlin as if its add-on were installed; `-PwithoutKotlin` tries the mod without it.
val withKotlin = !rootProject.hasProperty("withoutKotlin")
extra["withKotlin"] = withKotlin

dependencies {
    commonJava(project(path = ":core", configuration = "layerJava"))
    commonJava(project(path = ":platform", configuration = "layerJava"))
    commonJava(project(path = ":common", configuration = "commonJava"))
    commonResources(project(path = ":common", configuration = "commonResources"))

    if (withKotlin) {
        kotlinDependencies().forEach { "runtimeOnly"(it) }
    }
}

val archivesBaseName = rootProject.property("archives_base_name") as String

configure<BasePluginExtension> {
    archivesName.set("$archivesBaseName-${project.name}")
    // Both release jars land in the root build/libs.
    libsDirectory.set(rootProject.layout.buildDirectory.dir("libs"))
}

tasks.named<JavaCompile>("compileJava") {
    dependsOn(commonJava)
    source(commonJava)
}

tasks.named<ProcessResources>("processResources") {
    dependsOn(commonResources)
    from(commonResources)

    val modVersion = project.version.toString()
    // NeoForge versions must start with a number: "j25-mc26.3-2.2.0-BETA" is declared there as "2.2.0-BETA".
    val numericVersion = modVersion.replaceFirst(Regex("^j\\d+-mc[\\d.]+-"), "")
    inputs.property("version", modVersion)
    inputs.property("numericVersion", numericVersion)
    filesMatching("fabric.mod.json") {
        expand("version" to modVersion)
    }
    filesMatching("META-INF/neoforge.mods.toml") {
        expand("version" to numericVersion)
    }
}

tasks.withType<Jar>().configureEach {
    if (name == "sourcesJar") {
        dependsOn(commonJava, commonResources)
        from(commonJava)
        from(commonResources)
    }
}

tasks.named<Jar>("jar") {
    from(rootProject.file("LICENSE")) {
        rename { "${it}_$archivesBaseName" }
    }
}

// Development-only end-to-end test (common/src/selftest), shared by both loaders.
// `./gradlew :<loader>:runSelfTest` runs it from the classes, `:<loader>:runProductionSelfTest` from the built jars,
// and `:<loader>:runServerSelfTest` checks a dedicated server.
val sourceSets = the<SourceSetContainer>()
val main = sourceSets["main"]
val selftest = sourceSets.create("selftest") {
    java.srcDir(rootProject.file("common/src/selftest/java"))
    compileClasspath += main.compileClasspath + main.output
    runtimeClasspath += main.runtimeClasspath + main.output
}

tasks.named("check") {
    dependsOn("compileSelftestJava")
}

tasks.register<Jar>("selftestJar") {
    from(selftest.output)
    archiveBaseName.set("selftest-${project.name}")
    destinationDirectory.set(layout.buildDirectory.dir("selftest"))
}

// `./gradlew :<loader>:runDebugMap` builds its playground in a new world every time; older ones are removed.
// `./gradlew runDebugMap` runs it in both loaders; `-Ploader=fabric` or `-Ploader=neoforge` limits it to one.
tasks.configureEach {
    if (name != "runDebugMap") return@configureEach
    val wanted = providers.gradleProperty("loader").orNull?.trim()?.lowercase()
    if (wanted != null && wanted.isNotEmpty() && wanted != "both" && wanted != "fabric" && wanted != "neoforge") {
        throw GradleException("Unknown loader '$wanted'. Use -Ploader=fabric or -Ploader=neoforge, or omit it to run both.")
    }
    onlyIf { wanted.isNullOrEmpty() || wanted == "both" || wanted == project.name }
    val saves = project.file("run-debugmap/saves")
    val report = project.file("run-debugmap/debugmap-report.txt")
    val mapData = project.file("run-debugmap/m0-dev-tools/map")
    doFirst {
        saves.deleteRecursively()
        mapData.deleteRecursively()
        report.delete()
    }
}

val selfTestRunDirectories = mapOf(
    "runSelfTest" to "run-selftest",
    "runProductionSelfTest" to "run-prodtest",
    "runServerSelfTest" to "run-servertest",
)

tasks.configureEach {
    val runDirectory = selfTestRunDirectories[name] ?: return@configureEach
    val report = project.file("$runDirectory/selftest-report.txt")
    val settings = project.file("$runDirectory/config")
    doFirst {
        report.delete()
        settings.deleteRecursively()
    }
    doLast {
        if (!report.exists()) {
            throw GradleException("The self test did not finish; see the game log.")
        }
        val lines = report.readLines()
        if (!lines.last().endsWith("failures=0")) {
            val failed = lines.filter { it.startsWith("FAIL") }.joinToString(System.lineSeparator())
            throw GradleException("Self test failed:" + System.lineSeparator() + failed)
        }
    }
}
