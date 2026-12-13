import org.gradle.api.Project
import org.gradle.api.attributes.Usage

/** Script engines bundled inside the mod jar. */
fun Project.scriptingDependencies(): List<String> = listOf(
    "org.apache.groovy:groovy:${property("groovy_version")}",
    "org.mozilla:rhino:${property("rhino_version")}",
)

/** The window toolkit of the datapack editor, bundled inside the mod jar. */
fun Project.editorDependencies(): List<String> = listOf(
    "com.formdev:flatlaf:${property("flatlaf_version")}",
    "com.fifesoft:rsyntaxtextarea:${property("rsyntaxtextarea_version")}",
)

/** Kotlin scripting, bundled inside the separate add-on (addons/kotlin). */
fun Project.kotlinDependencies(): List<String> {
    val kotlin = property("kotlin_version")
    return listOf(
        "org.jetbrains.kotlin:kotlin-scripting-jsr223:$kotlin",
        "org.jetbrains.kotlin:kotlin-compiler-embeddable:$kotlin",
        "org.jetbrains.kotlin:kotlin-scripting-compiler-embeddable:$kotlin",
        "eu.jrie.jetbrains:kotlin-shell-core:${property("kotlin_shell_version")}",
    )
}

/**
 * The given libraries plus their transitive dependencies, as "group:name:version" strings, for jar-in-jar.
 * Anything Minecraft already ships (slf4j) and metadata-only artifacts are left out. org.jetbrains:annotations looks
 * compile-only but the Kotlin compiler loads it when a script is compiled.
 */
fun Project.libraryClosure(libraries: List<String>): List<String> {
    val closure = configurations.detachedConfiguration(
        *libraries.map { dependencies.create(it) }.toTypedArray()
    )
    closure.attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage::class.java, Usage.JAVA_RUNTIME))
    listOf(
        "org.jetbrains.kotlinx" to "kotlinx-coroutines-core",
        "org.jetbrains.kotlin" to "kotlin-stdlib-common",
        "org.jetbrains.kotlinx" to "kotlinx-io",
        "org.jetbrains.kotlinx" to "atomicfu-common",
        "org.slf4j" to "slf4j-api",
    ).forEach { (group, module) -> closure.exclude(mapOf("group" to group, "module" to module)) }
    return closure.resolvedConfiguration.resolvedArtifacts
        .filter { it.extension == "jar" }
        .map { "${it.moduleVersion.id.group}:${it.moduleVersion.id.name}:${it.moduleVersion.id.version}" }
        .distinct()
        .sorted()
}
