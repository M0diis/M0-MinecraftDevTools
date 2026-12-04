package me.m0dii.modules.updatecheck;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Asks Modrinth for the newest release of this mod for the running loader and Minecraft version. */
final class UpdateChecker {
    static final String PROJECT = "m0-devtools";
    static final String PROJECT_URL = "https://modrinth.com/mod/" + PROJECT;

    /** The release number in "j25-mc26.3-2.4.0-BETA": the first dotted number after the "mc" part. */
    private static final Pattern RELEASE = Pattern.compile("-mc[^-]+-(\\d+(?:\\.\\d+)*)");
    private static final Pattern ANY_DOTTED = Pattern.compile("(\\d+(?:\\.\\d+)+)");

    record Release(String versionNumber, String name, String url) {
    }

    private UpdateChecker() {
    }

    /** The newer release, or {@code null} when this one is current, the check failed or nothing matched. */
    static @Nullable Release fetchNewer(String installed, String loader, String minecraft) {
        try {
            String filter = "?loaders=" + enc("[\"" + loader + "\"]") + "&game_versions=" + enc("[\"" + minecraft + "\"]");
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.modrinth.com/v2/project/" + PROJECT + "/version" + filter))
                    .timeout(Duration.ofSeconds(10))
                    .header("User-Agent", "M0-DevTools update checker/" + installed)
                    .GET().build();
            HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return response.statusCode() == 200 ? newest(response.body(), installed) : null;
        } catch (IOException | RuntimeException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    /** The release in a Modrinth version list that is newer than {@code installed}, or {@code null}. */
    static @Nullable Release newest(String json, String installed) {
        int[] current = parse(installed);
        if (current == null) {
            return null;
        }
        JsonArray versions = JsonParser.parseString(json).getAsJsonArray();
        Release best = null;
        int[] bestNumber = current;
        for (JsonElement element : versions) {
            JsonObject version = element.getAsJsonObject();
            String number = string(version, "version_number");
            int[] parsed = number == null ? null : parse(number);
            if (parsed != null && compare(parsed, bestNumber) > 0) {
                String name = string(version, "name");
                best = new Release(number, name == null ? number : name, PROJECT_URL + "/version/" + number);
                bestNumber = parsed;
            }
        }
        return best;
    }

    /** The release number of a version string as its numeric parts, or {@code null} when it has none. */
    static int @Nullable [] parse(String version) {
        Matcher matcher = RELEASE.matcher(version);
        if (!matcher.find()) {
            matcher = ANY_DOTTED.matcher(version);
            List<String> all = new ArrayList<>();
            while (matcher.find()) {
                all.add(matcher.group(1));
            }
            if (all.isEmpty()) {
                return null;
            }
            // Without an "mc" part, the last dotted number is the mod's.
            String[] parts = all.get(all.size() - 1).split("\\.");
            return numbers(parts);
        }
        return numbers(matcher.group(1).split("\\."));
    }

    private static int @Nullable [] numbers(String[] parts) {
        int[] result = new int[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) {
                result[i] = Integer.parseInt(parts[i]);
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return result;
    }

    static int compare(int[] a, int[] b) {
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? a[i] : 0;
            int y = i < b.length ? b[i] : 0;
            if (x != y) {
                return Integer.compare(x, y);
            }
        }
        return 0;
    }

    private static @Nullable String string(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
