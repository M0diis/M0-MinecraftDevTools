package me.m0dii.modules.scripting;

import me.m0dii.modules.Module;
import me.m0dii.modules.clickgui.ModuleRegistry;
import me.m0dii.modules.variables.UserVariables;
import me.m0dii.platform.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** The objects behind {@code m0.vars}, {@code m0.modules}, {@code m0.inventory}, {@code m0.fs} and {@code m0.http}. */
public final class ScriptHelpers {
    private ScriptHelpers() {
    }

    /** {@code m0.vars}: saved values shared with rules, macros and the HUD ({@code {var.name}}). */
    public static final class Vars {
        public String get(String name) {
            return UserVariables.get(name);
        }

        public String get(String name, String fallback) {
            return UserVariables.get(name, fallback);
        }

        public double number(String name, double fallback) {
            return UserVariables.number(name, fallback);
        }

        public boolean has(String name) {
            return UserVariables.has(name);
        }

        public boolean set(String name, Object value) {
            return UserVariables.set(name, String.valueOf(value));
        }

        public double add(String name, double delta) {
            return UserVariables.add(name, delta);
        }

        public boolean toggle(String name) {
            return UserVariables.toggle(name);
        }

        public boolean remove(String name) {
            return UserVariables.remove(name);
        }

        public List<String> keys() {
            return new ArrayList<>(UserVariables.all().keySet());
        }

        public Map<String, String> all() {
            return UserVariables.all();
        }
    }

    /** {@code m0.modules}: switch the mod's own modules from a script. */
    public static final class Modules {
        private final ScriptApi api;

        Modules(ScriptApi api) {
            this.api = api;
        }

        private Module find(String id) {
            Module module = ModuleRegistry.findModuleById(id);
            if (module == null) {
                throw new ScriptExecutionException("No module with id '" + id + "'. See m0.modules.list().");
            }
            return module;
        }

        public boolean exists(String id) {
            return api.call(() -> ModuleRegistry.findModuleById(id) != null);
        }

        public boolean isEnabled(String id) {
            return api.call(() -> find(id).isEnabled());
        }

        public void enable(String id) {
            api.sync(() -> find(id).setEnabled(true));
        }

        public void disable(String id) {
            api.sync(() -> find(id).setEnabled(false));
        }

        /** Flips the module and returns whether it is on now. */
        public boolean toggle(String id) {
            return api.call(() -> {
                Module module = find(id);
                module.toggleEnabled();
                return module.isEnabled();
            });
        }

        public List<String> list() {
            return api.call(() -> ModuleRegistry.allModules().stream().map(Module::getId).sorted().toList());
        }
    }

    /** {@code m0.inventory}: look through and use the player's items. */
    public static final class Inventory {
        private final ScriptApi api;

        Inventory(ScriptApi api) {
            this.api = api;
        }

        private static String id(ItemStack stack) {
            return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        }

        private static String norm(String itemId) {
            String s = itemId.trim().toLowerCase(Locale.ROOT);
            return s.contains(":") ? s : "minecraft:" + s;
        }

        /** How many of an item the player carries (all slots). */
        public int count(String itemId) {
            return api.call(() -> {
                LocalPlayer p = Minecraft.getInstance().player;
                if (p == null) {
                    return 0;
                }
                String want = norm(itemId);
                int total = 0;
                for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                    ItemStack s = p.getInventory().getItem(i);
                    if (!s.isEmpty() && id(s).equals(want)) {
                        total += s.getCount();
                    }
                }
                return total;
            });
        }

        /** The first slot holding the item (0-8 hotbar, 9-35 inventory), or -1. */
        public int find(String itemId) {
            return api.call(() -> {
                LocalPlayer p = Minecraft.getInstance().player;
                if (p == null) {
                    return -1;
                }
                String want = norm(itemId);
                for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                    ItemStack s = p.getInventory().getItem(i);
                    if (!s.isEmpty() && id(s).equals(want)) {
                        return i;
                    }
                }
                return -1;
            });
        }

        /** The id of the item in the main hand, or "minecraft:air". */
        public String held() {
            return api.call(() -> {
                LocalPlayer p = Minecraft.getInstance().player;
                return p == null ? "minecraft:air" : id(p.getMainHandItem());
            });
        }

        public int selectedSlot() {
            return api.call(() -> {
                LocalPlayer p = Minecraft.getInstance().player;
                return p == null ? -1 : p.getInventory().getSelectedSlot();
            });
        }

        /** Selects a hotbar slot, 0-8. */
        public void select(int slot) {
            api.sync(() -> {
                LocalPlayer p = Minecraft.getInstance().player;
                if (p != null && slot >= 0 && slot <= 8) {
                    p.getInventory().setSelectedSlot(slot);
                }
            });
        }

        /** Selects the hotbar slot holding the item; false when it is not on the hotbar. */
        public boolean selectItem(String itemId) {
            int slot = find(itemId);
            if (slot < 0 || slot > 8) {
                return false;
            }
            select(slot);
            return true;
        }

        /** Every non-empty slot as {slot, item, name, count}. */
        public List<Map<String, Object>> slots() {
            return api.call(() -> {
                List<Map<String, Object>> out = new ArrayList<>();
                LocalPlayer p = Minecraft.getInstance().player;
                if (p == null) {
                    return out;
                }
                for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                    ItemStack s = p.getInventory().getItem(i);
                    if (!s.isEmpty()) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("slot", i);
                        row.put("item", id(s));
                        row.put("name", s.getHoverName().getString());
                        row.put("count", s.getCount());
                        out.add(row);
                    }
                }
                return out;
            });
        }
    }

    /** {@code m0.fs}: read and write small files in {@code config/m0-dev-tools/script-data}; nothing outside it. */
    public static final class Fs {
        private static final long MAX_BYTES = 1024L * 1024L;
        private static final Pattern SAFE = Pattern.compile("[A-Za-z0-9_.\\-]{1,80}");

        private static Path dir() throws IOException {
            Path dir = Platform.configDir().resolve("m0-dev-tools").resolve("script-data");
            Files.createDirectories(dir);
            return dir;
        }

        private static Path file(String name) throws IOException {
            if (name == null || !SAFE.matcher(name).matches() || name.startsWith(".")) {
                throw new ScriptExecutionException("File name '" + name + "' is not allowed: use letters, digits, _ . - (no folders).");
            }
            return dir().resolve(name);
        }

        /** The file's text, or null when it does not exist. */
        public String read(String name) {
            try {
                Path f = file(name);
                return Files.isRegularFile(f) ? Files.readString(f, StandardCharsets.UTF_8) : null;
            } catch (IOException e) {
                throw new ScriptExecutionException("Could not read " + name + ": " + e.getMessage(), e);
            }
        }

        public void write(String name, Object text) {
            put(name, text, false);
        }

        public void append(String name, Object text) {
            put(name, text, true);
        }

        private void put(String name, Object text, boolean append) {
            try {
                Path f = file(name);
                byte[] bytes = String.valueOf(text).getBytes(StandardCharsets.UTF_8);
                long existing = append && Files.exists(f) ? Files.size(f) : 0L;
                if (existing + bytes.length > MAX_BYTES) {
                    throw new ScriptExecutionException("File '" + name + "' would exceed 1 MB.");
                }
                if (append) {
                    Files.write(f, bytes, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                } else {
                    Files.write(f, bytes);
                }
            } catch (IOException e) {
                throw new ScriptExecutionException("Could not write " + name + ": " + e.getMessage(), e);
            }
        }

        public boolean exists(String name) {
            try {
                return Files.isRegularFile(file(name));
            } catch (IOException e) {
                return false;
            }
        }

        public boolean delete(String name) {
            try {
                return Files.deleteIfExists(file(name));
            } catch (IOException e) {
                return false;
            }
        }

        public List<String> list() {
            try (var stream = Files.list(dir())) {
                return stream.filter(Files::isRegularFile).map(p -> p.getFileName().toString()).sorted().toList();
            } catch (IOException e) {
                return List.of();
            }
        }
    }

    /** {@code m0.http}: simple requests, only from {@code // @async on} scripts so the game never waits on the network. */
    public static final class Http {
        private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
        private static final int MAX_BODY = 1024 * 1024;

        /** A response: {@code status} and {@code body}. */
        public record Response(int status, String body) {
            public boolean ok() {
                return status >= 200 && status < 300;
            }
        }

        public Response get(String url) {
            return send(url, null);
        }

        public Response post(String url, String body) {
            return send(url, body == null ? "" : body);
        }

        private Response send(String url, String body) {
            if (ScriptRunner.isOnMainThread()) {
                throw new ScriptExecutionException("m0.http would freeze the game on the client thread; add '// @async on' to the script.");
            }
            URI uri;
            try {
                uri = URI.create(url.trim());
            } catch (IllegalArgumentException e) {
                throw new ScriptExecutionException("Invalid URL: " + url);
            }
            if (!"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme())) {
                throw new ScriptExecutionException("Only http and https URLs are allowed.");
            }
            try {
                HttpRequest.Builder request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10));
                if (body == null) {
                    request.GET();
                } else {
                    request.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
                }
                HttpResponse<String> response = CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                String text = response.body();
                return new Response(response.statusCode(), text.length() > MAX_BODY ? text.substring(0, MAX_BODY) : text);
            } catch (IOException e) {
                throw new ScriptExecutionException("Request failed: " + e.getMessage(), e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ScriptExecutionException("Request was interrupted.");
            }
        }
    }
}
