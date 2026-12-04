// Not part of the mod build. Compiles a copy of core + platform + common (prepared by probe.sh) against another
// Minecraft version with Mojang mappings, only to count what no longer compiles. Nothing here is distributed.
plugins {
    id("java")
    id("net.fabricmc.fabric-loom-remap") version "1.17.21"
}

val mc = providers.gradleProperty("mc").get()
val repoRoot = file("../..")

repositories {
    mavenCentral()
    maven("https://maven.fabricmc.net/")
}

dependencies {
    minecraft("com.mojang:minecraft:$mc")
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:0.19.5")
    compileOnly("org.projectlombok:lombok:1.18.48")
    annotationProcessor("org.projectlombok:lombok:1.18.48")
    compileOnly("org.apache.groovy:groovy:5.0.8")
    compileOnly("org.mozilla:rhino:1.9.2")
    compileOnly("net.fabricmc:sponge-mixin:0.17.5+mixin.0.8.7")
    compileOnly("io.github.llamalad7:mixinextras-common:0.5.5")
    compileOnly(files(repoRoot.resolve("libs/baritone/baritone-api-1.20.0.jar")))
}

java { toolchain.languageVersion.set(JavaLanguageVersion.of(25)) }

sourceSets["main"].java.setSrcDirs(listOf(file("build/probe-src/core"), file("build/probe-src/platform"), file("build/probe-src/common")))
sourceSets["main"].resources.setSrcDirs(emptyList<File>())

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
    options.encoding = "UTF-8"
    // The default javac policy stops after import errors and hides every other kind; FLOW reports them all.
    options.compilerArgs.addAll(listOf("-parameters", "-Xmaxerrs", "30000", "-Xmaxwarns", "0", "-proc:full",
        "-XDshould-stop.ifError=FLOW"))
}
