import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path

// NeoForge builds a Java module descriptor for every nested jar and refuses to start when a META-INF/services file
// names a class that jar does not contain. Kotlin's compiler jars have such leftovers, so those lines are removed from
// the nested copies.
tasks.named("jarJar") {
    doLast {
        fun providerOf(line: String) = line.substringBefore('#').trim()

        outputs.files.asFileTree.matching { include("**/*.jar") }.forEach { nested ->
            FileSystems.newFileSystem(nested.toPath()).use { jar ->
                val services = jar.getPath("META-INF/services")
                if (!Files.isDirectory(services)) {
                    return@use
                }
                // Walked recursively: JLine keeps files in subfolders, which NeoForge reads like any other.
                val files: List<Path> = Files.walk(services).use { stream ->
                    stream.filter { Files.isRegularFile(it) }.toList()
                }
                files.forEach { file ->
                    val lines = Files.readAllLines(file)
                    val kept = lines.filter { line ->
                        val provider = providerOf(line)
                        provider.isEmpty() || Files.exists(jar.getPath(provider.replace('.', '/') + ".class"))
                    }
                    if (kept.size != lines.size) {
                        if (kept.any { providerOf(it).isNotEmpty() }) {
                            Files.write(file, kept)
                        } else {
                            Files.delete(file)
                        }
                    }
                }
            }
        }
    }
}
