package me.m0dii.modules.datapack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which dialogs open which: a button that shows another dialog, a list of dialogs, a command that runs
 * {@code /dialog show}, and the two places the game itself opens dialogs from (the Esc menu and the quick-actions key).
 */
public final class DialogGraph {
    /** {@code kind} is the dialog type, {@code entry} marks the Esc menu and quick-actions pseudo nodes. */
    public record Node(String id, String title, String kind, boolean exists, boolean entry, int layer, int order) {
    }

    public record Edge(String from, String to, String via) {
    }

    public record Graph(List<Node> nodes, List<Edge> edges) {
        public Node node(String id) {
            return nodes.stream().filter(n -> n.id().equals(id)).findFirst().orElse(null);
        }
    }

    public static final String PAUSE = "#pause_screen_additions";
    public static final String QUICK = "#quick_actions";
    private static final Pattern SHOW_COMMAND = Pattern.compile("dialog\\s+show\\s+\\S+\\s+([a-z0-9_.-]+:[a-z0-9_./-]+)");

    private DialogGraph() {
    }

    /**
     * @param dialogs the JSON text of each dialog by id such as {@code ns:menu}
     * @param entries dialog ids by entry: {@link #PAUSE} and {@link #QUICK}
     */
    public static Graph build(Map<String, String> dialogs, Map<String, List<String>> entries) {
        Map<String, JsonObject> parsed = new LinkedHashMap<>();
        dialogs.forEach((id, text) -> {
            try {
                JsonElement root = JsonParser.parseString(text);
                if (root.isJsonObject()) {
                    parsed.put(id, root.getAsJsonObject());
                }
            } catch (RuntimeException e) {
                // A dialog that does not parse shows up with no connections.
                parsed.put(id, new JsonObject());
            }
        });
        List<Edge> edges = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Map.Entry<String, JsonObject> dialog : parsed.entrySet()) {
            List<Edge> found = new ArrayList<>();
            walk(dialog.getValue(), dialog.getKey(), "", found);
            for (Edge edge : found) {
                if (seen.add(edge.from() + "→" + edge.to() + "|" + edge.via())) {
                    edges.add(edge);
                }
            }
        }
        entries.forEach((entry, ids) -> ids.forEach(id -> edges.add(new Edge(entry, id, entry.equals(PAUSE) ? "Esc menu" : "quick actions key"))));

        Set<String> ids = new LinkedHashSet<>();
        entries.forEach((entry, list) -> {
            if (!list.isEmpty()) {
                ids.add(entry);
            }
        });
        ids.addAll(parsed.keySet());
        edges.forEach(e -> {
            ids.add(e.from());
            ids.add(e.to());
        });

        // Layers by distance from the roots: entries, then dialogs nothing else opens.
        Set<String> targets = new HashSet<>();
        edges.forEach(e -> targets.add(e.to()));
        Map<String, Integer> layer = new HashMap<>();
        Deque<String> queue = new ArrayDeque<>();
        for (String id : ids) {
            if (id.startsWith("#") || !targets.contains(id)) {
                layer.put(id, 0);
                queue.add(id);
            }
        }
        while (!queue.isEmpty()) {
            String at = queue.poll();
            for (Edge edge : edges) {
                if (edge.from().equals(at) && !layer.containsKey(edge.to())) {
                    layer.put(edge.to(), layer.get(at) + 1);
                    queue.add(edge.to());
                }
            }
        }
        for (String id : ids) {
            layer.putIfAbsent(id, 0);
        }
        List<Node> nodes = new ArrayList<>();
        Map<Integer, Integer> perLayer = new HashMap<>();
        ids.stream().sorted(Comparator.<String>comparingInt(layer::get).thenComparing(id -> id)).forEach(id -> {
            JsonObject json = parsed.get(id);
            boolean entry = id.startsWith("#");
            int order = perLayer.merge(layer.get(id), 1, Integer::sum) - 1;
            String title = entry ? (id.equals(PAUSE) ? "Esc menu" : "Quick actions key") : json == null ? id : clean(DialogText.plain(json.get("title")));
            String kind = entry ? "entry" : json == null || !json.has("type") ? "?" : json.get("type").getAsString().replace("minecraft:", "");
            nodes.add(new Node(id, title.isBlank() ? id : title, kind, entry || json != null, entry, layer.get(id), order));
        });
        return new Graph(List.copyOf(nodes), List.copyOf(edges));
    }

    /** Glyph characters (the private use area) are pictures in the game and boxes here; leave them out of the words. */
    static String clean(String text) {
        return text.replaceAll("[\uE000-\uF8FF]", "").strip();
    }

    private static void walk(JsonElement element, String owner, String label, List<Edge> out) {
        if (element == null || element.isJsonNull()) {
            return;
        }
        if (element.isJsonArray()) {
            element.getAsJsonArray().forEach(item -> walk(item, owner, label, out));
            return;
        }
        if (!element.isJsonObject()) {
            return;
        }
        JsonObject object = element.getAsJsonObject();
        String here = label;
        if (object.has("label")) {
            String text = clean(DialogText.plain(object.get("label")));
            here = text.isBlank() ? label : text;
        }
        if (object.has("type") && object.get("type").isJsonPrimitive()) {
            String type = object.get("type").getAsString().replace("minecraft:", "");
            if (type.equals("show_dialog") && object.has("dialog") && object.get("dialog").isJsonPrimitive()) {
                out.add(new Edge(owner, object.get("dialog").getAsString(), here.isBlank() ? "opens" : here));
            }
            if ((type.equals("run_command") || type.equals("suggest_command")) && object.has("command")) {
                Matcher m = SHOW_COMMAND.matcher(object.get("command").getAsString());
                while (m.find()) {
                    out.add(new Edge(owner, m.group(1), here.isBlank() ? "command" : here + " (command)"));
                }
            }
            if (type.equals("dynamic/run_command") && object.has("template")) {
                Matcher m = SHOW_COMMAND.matcher(object.get("template").getAsString());
                while (m.find()) {
                    out.add(new Edge(owner, m.group(1), here.isBlank() ? "command" : here + " (command)"));
                }
            }
        }
        if (object.has("dialogs")) {
            JsonElement list = object.get("dialogs");
            if (list.isJsonArray()) {
                for (JsonElement d : (JsonArray) list) {
                    if (d.isJsonPrimitive()) {
                        out.add(new Edge(owner, d.getAsString(), "list"));
                    }
                }
            } else if (list.isJsonPrimitive()) {
                out.add(new Edge(owner, list.getAsString(), "list"));
            }
        }
        for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
            if (!entry.getKey().equals("dialogs") && !entry.getKey().equals("title") && !entry.getKey().equals("body")) {
                walk(entry.getValue(), owner, here, out);
            }
        }
    }
}
