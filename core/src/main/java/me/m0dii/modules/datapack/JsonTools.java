package me.m0dii.modules.datapack;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.StringReader;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class JsonTools {
    private static final Pattern POSITION = Pattern.compile("line (\\d+) column (\\d+)");

    private JsonTools() {
    }

    public static String pretty(JsonElement element) {
        return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().serializeNulls().create().toJson(element) + "\n";
    }

    /** The first syntax error under the strict rules the game uses, if any. */
    public static Optional<Problem> syntaxError(String text) {
        try (JsonReader reader = new JsonReader(new StringReader(text))) {
            reader.setStrictness(Strictness.STRICT);
            reader.skipValue();
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                return Optional.of(Problem.error(0, 0, "Extra content after the JSON value."));
            }
            return Optional.empty();
        } catch (IOException | RuntimeException e) {
            String message = String.valueOf(e.getMessage());
            Matcher matcher = POSITION.matcher(message);
            int line = 0;
            int column = 0;
            if (matcher.find()) {
                line = Math.max(0, Integer.parseInt(matcher.group(1)) - 1);
                column = Math.max(0, Integer.parseInt(matcher.group(2)) - 1);
            }
            int cut = message.indexOf(" at line ");
            String shown = cut > 0 ? message.substring(0, cut) : message.split("\n")[0];
            if (shown.startsWith("Use JsonReader.setStrictness")) {
                shown = "Invalid JSON (comments, trailing commas and unquoted text are not allowed).";
            }
            return Optional.of(Problem.error(line, column, shown));
        }
    }
}
