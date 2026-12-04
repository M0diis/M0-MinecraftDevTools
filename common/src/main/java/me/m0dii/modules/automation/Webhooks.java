package me.m0dii.modules.automation;

import com.google.gson.JsonObject;
import me.m0dii.M0DevTools;
import me.m0dii.platform.Platform;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;

/** Outgoing webhook posts (Discord or any JSON endpoint) and the append-only log files of the Log to file action. */
final class Webhooks {
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static final int MAX_PER_MINUTE = 30;
    private static final long MAX_LOG_BYTES = 5L * 1024L * 1024L;
    private static final Deque<Long> SENT = new ArrayDeque<>();

    private Webhooks() {
    }

    /** Queues a post; returns null when queued, otherwise the reason it was not. Never blocks the game thread. */
    static synchronized @Nullable String send(@NotNull String url, @NotNull String text, @NotNull String username) {
        String target = url.trim();
        URI uri;
        try {
            uri = URI.create(target);
        } catch (IllegalArgumentException e) {
            return "Webhook URL is not valid.";
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
            return "Webhook URL must start with https://";
        }
        if (text.isBlank()) {
            return "Webhook message is empty.";
        }
        long now = System.currentTimeMillis();
        while (!SENT.isEmpty() && now - SENT.peekFirst() > 60_000L) {
            SENT.removeFirst();
        }
        if (SENT.size() >= MAX_PER_MINUTE) {
            return "Webhook limit reached (" + MAX_PER_MINUTE + " per minute).";
        }
        SENT.addLast(now);

        JsonObject body = new JsonObject();
        String content = text.length() > 1900 ? text.substring(0, 1900) : text;
        body.addProperty("content", content);
        body.addProperty("text", content);
        if (!username.isBlank()) {
            body.addProperty("username", username.length() > 80 ? username.substring(0, 80) : username);
        }
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
        CLIENT.sendAsync(request, HttpResponse.BodyHandlers.discarding()).whenComplete((response, error) -> {
            if (error != null) {
                M0DevTools.LOGGER.warn("Webhook to {} failed: {}", uri.getHost(), error.toString());
            } else if (response.statusCode() >= 300) {
                M0DevTools.LOGGER.warn("Webhook to {} answered HTTP {}", uri.getHost(), response.statusCode());
            }
        });
        return null;
    }

    static boolean appendLog(@NotNull String fileName, @NotNull String text) {
        String safe = fileName.trim().replaceAll("[^A-Za-z0-9_.\\-]", "_");
        if (safe.isEmpty() || safe.startsWith(".")) {
            return false;
        }
        if (!safe.toLowerCase(Locale.ROOT).endsWith(".log") && !safe.toLowerCase(Locale.ROOT).endsWith(".txt")) {
            safe += ".log";
        }
        try {
            Path dir = Platform.configDir().resolve("m0-dev-tools").resolve("automation-logs");
            Files.createDirectories(dir);
            Path file = dir.resolve(safe);
            if (Files.exists(file) && Files.size(file) > MAX_LOG_BYTES) {
                return false;
            }
            String line = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").format(LocalDateTime.now()) + "  " + text.replace('\n', ' ') + System.lineSeparator();
            Files.writeString(file, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
