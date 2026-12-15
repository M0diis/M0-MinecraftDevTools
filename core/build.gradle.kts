// Layer 1, the logic: everything that does not touch Minecraft (config, scripting, automation, schematics, formats and
// so on) plus the loader-agnostic ports in me.m0dii.platform. There is no Minecraft on this project's classpath, so
// an import of net.minecraft here fails to compile, and its tests run without starting the game.
// The loader projects compile these sources into their own jars; nothing built here is distributed.
plugins {
    id("java-library")
}

dependencies {
    // Minecraft ships these, so they are only needed to compile.
    compileOnly("com.google.code.gson:gson:${property("gson_version")}") { isTransitive = false }
    compileOnly("org.apache.logging.log4j:log4j-api:${property("log4j_version")}") { isTransitive = false }
    compileOnly("org.jetbrains:annotations:${property("jetbrains_annotations_version")}") { isTransitive = false }

    testImplementation("com.google.code.gson:gson:${property("gson_version")}") { isTransitive = false }
    testImplementation("org.apache.logging.log4j:log4j-api:${property("log4j_version")}") { isTransitive = false }
    testImplementation("org.jetbrains:annotations:${property("jetbrains_annotations_version")}") { isTransitive = false }
    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test>().configureEach {
    systemProperty("m0dev.rootDir", rootProject.projectDir.absolutePath)
}

configurations.create("layerJava") {
    isCanBeResolved = false
    isCanBeConsumed = true
}

artifacts {
    add("layerJava", sourceSets["main"].java.sourceDirectories.singleFile)
}

// The datapack editor on its own, without Minecraft, on the showcase packs: `./gradlew :core:runPackIde`.
// Add `-Pshot=out.png` to write a picture of the window and exit instead; `-Popen=<file in the pack>[,<file>]` and
// `-Pbottom=<tab>` choose what is shown first.
tasks.register<JavaExec>("runPackIde") {
    group = "m0dev"
    description = "Opens the datapack editor without starting Minecraft."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("me.m0dii.modules.datapack.PackIdeDev")
    workingDir = layout.buildDirectory.dir("packide-dev").get().asFile.also { it.mkdirs() }
    systemProperty("m0dev.packide.dir", workingDir.absolutePath)
    providers.gradleProperty("shot").orNull?.let { args("--snapshot", file(it).absolutePath) }
    providers.gradleProperty("open").orNull?.let { args("--open", it) }
    providers.gradleProperty("bottom").orNull?.let { args("--bottom", it) }
}
