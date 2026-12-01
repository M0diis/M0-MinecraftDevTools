// Loader-independent code, compiled against vanilla Minecraft. The fabric and neoforge projects compile these
// sources into their own jars, so nothing built here is distributed.
plugins {
    id("net.neoforged.moddev")
}

neoForge {
    neoFormVersion = property("neoform_version") as String
    accessTransformers.from(file("src/main/resources/META-INF/accesstransformer.cfg"))
    addModdingDependenciesTo(sourceSets["test"])
}

dependencies {
    compileOnly("net.fabricmc:sponge-mixin:${property("mixin_version")}")
    compileOnly("io.github.llamalad7:mixinextras-common:${property("mixinextras_version")}")
    compileOnly("maven.modrinth:midnightlib:${property("midnightlib_version")}-neoforge")

    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test>().configureEach {
    // Tests that read other modules' files (the access widener parity check) resolve them from here.
    systemProperty("m0dev.rootDir", rootProject.projectDir.absolutePath)
}

listOf("commonJava", "commonResources").forEach { name ->
    configurations.create(name) {
        isCanBeResolved = false
        isCanBeConsumed = true
    }
}

artifacts {
    add("commonJava", sourceSets["main"].java.sourceDirectories.singleFile)
    add("commonResources", sourceSets["main"].resources.sourceDirectories.singleFile)
}
