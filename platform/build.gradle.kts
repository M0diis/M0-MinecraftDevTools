// Layer 2, the adapter seam: the loader-neutral events, commands, networking and client services that the features
// call instead of Fabric or NeoForge directly. Each loader project supplies the implementations. It depends on
// Minecraft's types (a version port changes this layer) but on no feature code.
// The loader projects compile these sources into their own jars; nothing built here is distributed.
plugins {
    id("net.neoforged.moddev")
}

neoForge {
    neoFormVersion = property("neoform_version") as String
    accessTransformers.from(rootProject.file("common/src/main/resources/META-INF/accesstransformer.cfg"))
}

dependencies {
    implementation(project(":core"))
}

configurations.create("layerJava") {
    isCanBeResolved = false
    isCanBeConsumed = true
}

artifacts {
    add("layerJava", sourceSets["main"].java.sourceDirectories.singleFile)
}
