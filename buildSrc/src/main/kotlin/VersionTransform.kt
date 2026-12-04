import java.io.File

/**
 * Builds the sources of an older Minecraft version from the 26.3 sources (the master): a merged copy of the given
 * source roots, rewritten by the rules of the version, with the version's own files laid over it.
 *
 * Rules file (`versions/<version>/rules.txt`), one rule per line, `#` starts a comment:
 *
 *     sub[@suffix] <regex> => <replacement>      regex replacement (Java syntax, $1 for groups) in .java files,
 *                                                or in the files whose name ends with the suffix
 *     call <name> => <newName> [+ <arg>]         renames `.name(...)` calls and appends `, <arg>` to the arguments
 *     nocall <file name>                         the call rules are not applied to that file
 *     delete <path>                              drops a java file (relative to its source root, e.g.
 *                                                me/m0dii/mixin/Foo.java) and its entry in the mixin configs
 *
 * `overlay/java/...` and `overlay/resources/...` of the version are copied over the result, replacing files.
 */
object VersionTransform {
    private data class Sub(val suffix: String?, val regex: Regex, val replacement: String)
    private data class Call(val name: String, val newName: String, val extra: String?)

    class Result(val rules: Int, val files: Int, val deleted: List<String>)

    fun run(
        javaRoots: List<File>,
        resourceRoots: List<File>,
        versionDir: File,
        outJava: File,
        outResources: File,
        overlayNames: List<String> = listOf("overlay"),
        ruleFiles: List<String> = listOf("rules.txt"),
    ): Result {
        outJava.deleteRecursively()
        outResources.deleteRecursively()
        outJava.mkdirs()
        outResources.mkdirs()

        val subs = mutableListOf<Sub>()
        val calls = mutableListOf<Call>()
        val deletes = mutableSetOf<String>()
        val noCalls = mutableSetOf<String>()
        for (ruleFile in ruleFiles) {
        val rulesFile = File(versionDir, ruleFile)
        if (rulesFile.exists()) {
            rulesFile.readLines().forEachIndexed { index, raw ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
                val where = "${rulesFile.name}:${index + 1}"
                when {
                    line.startsWith("sub") -> {
                        val head = line.substringBefore(' ')
                        val suffix = head.substringAfter('@', "").ifEmpty { null }
                        val body = line.substring(head.length).trim()
                        val parts = (if (body.endsWith(" =>")) "$body " else body).split(" => ", limit = 2)
                        require(parts.size == 2) { "$where: expected 'sub <regex> => <replacement>'" }
                        subs += Sub(suffix, Regex(parts[0]), parts[1].replace("\\n", "\n"))
                    }
                    line.startsWith("call ") -> {
                        val parts = line.removePrefix("call ").split(" => ", limit = 2)
                        require(parts.size == 2) { "$where: expected 'call <name> => <newName> [+ <arg>]'" }
                        val target = parts[1].split(" + ", limit = 2)
                        calls += Call(parts[0].trim(), target[0].trim(), target.getOrNull(1)?.trim())
                    }
                    line.startsWith("delete ") -> deletes += line.removePrefix("delete ").trim()
                    line.startsWith("nocall ") -> noCalls += line.removePrefix("nocall ").trim()
                    else -> error("$where: unknown rule '$line'")
                }
            }
        }
        }

        var count = 0
        for (root in javaRoots) {
            if (!root.exists()) continue
            root.walkTopDown().filter { it.isFile }.forEach { file ->
                val rel = file.relativeTo(root).invariantSeparatorsPath
                if (rel in deletes) return@forEach
                val target = File(outJava, rel)
                target.parentFile.mkdirs()
                if (file.extension == "java") {
                    target.writeText(transform(file.name, file.readText(), subs, if (noCalls.any { file.name.endsWith(it) }) emptyList() else calls))
                } else {
                    file.copyTo(target, overwrite = true)
                }
                count++
            }
        }
        for (root in resourceRoots) {
            if (!root.exists()) continue
            root.walkTopDown().filter { it.isFile }.forEach { file ->
                val rel = file.relativeTo(root).invariantSeparatorsPath
                val target = File(outResources, rel)
                target.parentFile.mkdirs()
                val text = if (isText(file)) transform(file.name, file.readText(), subs, emptyList()) else null
                if (text != null) target.writeText(text) else file.copyTo(target, overwrite = true)
            }
        }

        // Mixins that were dropped must not stay in the mixin configs.
        val dropped = deletes.filter { "/mixin/" in it }.map { it.removeSuffix(".java").substringAfter("/mixin/").replace('/', '.') }
        if (dropped.isNotEmpty()) {
            outResources.walkTopDown().filter { it.isFile && it.name.endsWith(".mixins.json") }.forEach { json ->
                var text = json.readText()
                for (name in dropped) {
                    text = text.replace(Regex("""\s*"${Regex.escape(name)}"\s*,?"""), "")
                }
                text = text.replace(Regex(""",(\s*])"""), "$1")
                json.writeText(text)
            }
        }

        for (name in overlayNames) {
            val overlay = File(versionDir, name)
            File(overlay, "java").takeIf { it.exists() }?.copyRecursively(outJava, overwrite = true)
            File(overlay, "resources").takeIf { it.exists() }?.copyRecursively(outResources, overwrite = true)
        }
        return Result(subs.size + calls.size, count, deletes.toList())
    }

    private fun isText(file: File) =
        file.extension in setOf("json", "toml", "accesswidener", "cfg", "mcmeta", "txt", "properties", "groovy", "js", "kts") ||
            file.name.startsWith("net.") || file.name.startsWith("me.m0dii.platform")

    private fun transform(name: String, source: String, subs: List<Sub>, calls: List<Call>): String {
        var text = source
        for (sub in subs) {
            if (sub.suffix == null) {
                if (!name.endsWith(".java")) continue
            } else if (!name.endsWith(sub.suffix)) continue
            text = sub.regex.replace(text, sub.replacement)
        }
        for (call in calls) {
            if (name.endsWith(".java")) text = renameCall(text, call)
        }
        return text
    }

    /** `.name(args)` becomes `.newName(args, extra)`; the arguments are found by matching parentheses. */
    private fun renameCall(source: String, call: Call): String {
        val needle = ".${call.name}("
        var from = 0
        val out = StringBuilder()
        while (true) {
            val at = source.indexOf(needle, from)
            if (at < 0) {
                out.append(source, from, source.length)
                break
            }
            if (insideString(source, at)) {
                out.append(source, from, at + needle.length)
                from = at + needle.length
                continue
            }
            val open = at + needle.length - 1
            val close = matching(source, open)
            if (close < 0) {
                out.append(source, from, source.length)
                break
            }
            out.append(source, from, at).append('.').append(call.newName)
            out.append(source, open, close)
            if (call.extra != null) {
                val hasArgs = source.substring(open + 1, close).isNotBlank()
                out.append(if (hasArgs) ", " else "").append(call.extra)
            }
            from = close
        }
        return out.toString()
    }

    /** Whether `at` lies inside a string literal (an odd number of quotes before it on its line). */
    private fun insideString(s: String, at: Int): Boolean {
        val start = s.lastIndexOf('\n', at - 1) + 1
        var quotes = 0
        var i = start
        while (i < at) {
            if (s[i] == '\\') i++ else if (s[i] == '"') quotes++
            i++
        }
        return quotes % 2 == 1
    }

    private fun matching(s: String, open: Int): Int {
        var depth = 0
        var i = open
        while (i < s.length) {
            when (val c = s[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return i
                }
                '"' -> {
                    if (s.startsWith("\"\"\"", i)) {
                        val end = s.indexOf("\"\"\"", i + 3)
                        if (end < 0) return -1
                        i = end + 2
                    } else {
                        i++
                        while (i < s.length && s[i] != '"') {
                            if (s[i] == '\\') i++
                            i++
                        }
                    }
                }
                '\'' -> {
                    i++
                    while (i < s.length && s[i] != '\'') {
                        if (s[i] == '\\') i++
                        i++
                    }
                }
                '/' -> {
                    if (s.startsWith("//", i)) {
                        i = s.indexOf('\n', i).let { if (it < 0) s.length else it }
                    } else if (s.startsWith("/*", i)) {
                        i = s.indexOf("*/", i + 2).let { if (it < 0) s.length else it + 1 }
                    }
                }
                else -> if (c == '\u0000') return -1
            }
            i++
        }
        return -1
    }
}
