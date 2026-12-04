package me.m0dii.platform;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The common sources compile against the access transformer, but Fabric runs with the access widener. An entry added
 * to only one of them would build one loader and break the other.
 */
class AccessParityTest {

    @Test
    void accessWidenerAndAccessTransformerOpenTheSameMembers() throws IOException {
        Path root = Path.of(System.getProperty("m0dev.rootDir", ".."));

        Set<String> widened = entries(root.resolve("fabric/src/main/resources/m0dev.accesswidener")).stream()
                .filter(line -> !line.startsWith("accessWidener"))
                .map(AccessParityTest::fromWidener)
                .collect(Collectors.toCollection(TreeSet::new));
        Set<String> transformed = entries(root.resolve("common/src/main/resources/META-INF/accesstransformer.cfg"))
                .stream()
                .map(AccessParityTest::fromTransformer)
                .collect(Collectors.toCollection(TreeSet::new));

        assertEquals(widened, transformed);
    }

    private static Set<String> entries(Path file) throws IOException {
        return Files.readAllLines(file, StandardCharsets.UTF_8).stream()
                .map(String::strip)
                .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                .collect(Collectors.toSet());
    }

    /** {@code accessible method owner name desc} becomes {@code owner name(desc)}. */
    private static String fromWidener(String line) {
        String[] parts = line.split("\\s+");
        String owner = parts[2].replace('/', '.');
        return switch (parts[1]) {
            case "class" -> owner;
            case "field" -> owner + " " + parts[3];
            default -> owner + " " + parts[3] + parts[4];
        };
    }

    /** {@code public-f owner member} becomes {@code owner member}. */
    private static String fromTransformer(String line) {
        return line.substring(line.indexOf(' ') + 1).strip();
    }
}
