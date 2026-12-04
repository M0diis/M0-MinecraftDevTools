package me.m0dii.modules.scripting;

import groovy.lang.GroovyShell;
import org.junit.jupiter.api.Test;
import org.mozilla.javascript.Context;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;

/** Every bundled Groovy and JavaScript example must at least parse; they cannot run without a game. */
class ExampleScriptsSyntaxTest {
    private static final Path ROOT = Path.of("src/main/resources/example_scripts");

    private static List<Path> files(String extension) throws IOException {
        try (Stream<Path> stream = Files.walk(ROOT)) {
            return stream.filter(p -> p.toString().endsWith(extension)).toList();
        }
    }

    @Test
    void groovyExamplesParse() throws IOException {
        List<Path> files = files(".groovy");
        assertFalse(files.isEmpty());
        GroovyShell shell = new GroovyShell();
        for (Path file : files) {
            try {
                shell.parse(Files.readString(file, StandardCharsets.UTF_8), file.getFileName().toString());
            } catch (Exception e) {
                throw new AssertionError(file + " does not parse: " + e.getMessage(), e);
            }
        }
    }

    @Test
    void javascriptExamplesParse() throws IOException {
        List<Path> files = files(".js");
        assertFalse(files.isEmpty());
        Context cx = Context.enter();
        try {
            cx.setLanguageVersion(Context.VERSION_ES6);
            for (Path file : files) {
                try {
                    cx.compileString(Files.readString(file, StandardCharsets.UTF_8), file.getFileName().toString(), 1, null);
                } catch (Exception e) {
                    throw new AssertionError(file + " does not parse: " + e.getMessage(), e);
                }
            }
        } finally {
            Context.exit();
        }
    }
}
