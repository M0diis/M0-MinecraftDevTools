package me.m0dii.modules.clickgui;

import me.m0dii.modules.ModuleBase;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Predicate;

/** Filters and orders modules for the module browser. */
final class ModuleSearch {
    private ModuleSearch() {
    }

    /**
     * Returns the modules matching {@code query} by how well they match (name prefix, word prefix, anywhere in
     * name/id/category), then favourites first, then alphabetically; without a query that is favourites first.
     * Every word of the query has to match somewhere.
     */
    static <M extends ModuleBase> List<M> rank(List<M> modules,
                             String query,
                             Predicate<M> isFavorite,
                             Function<M, String> categoryOf) {
        return rank(modules, query, isFavorite, categoryOf, m -> List.of());
    }

    /** Same as above, but a word may also match one of the module's setting labels (lowest priority). */
    static <M extends ModuleBase> List<M> rank(List<M> modules,
                             String query,
                             Predicate<M> isFavorite,
                             Function<M, String> categoryOf,
                             Function<M, List<String>> settingLabels) {
        String[] words = query == null ? new String[0] : query.trim().toLowerCase(Locale.ROOT).split("\\s+");
        List<Scored<M>> scored = new ArrayList<>();
        for (M module : modules) {
            if (module == null) {
                continue;
            }
            int score = score(module.getDisplayName(), module.getId(), categoryOf.apply(module), words,
                    settingLabels.apply(module));
            if (score >= 0) {
                scored.add(new Scored<>(module, isFavorite.test(module), score));
            }
        }
        scored.sort(Comparator.comparingInt((Scored<M> s) -> s.score)
                .thenComparing(s -> !s.favorite)
                .thenComparing(s -> s.module.getDisplayName().toLowerCase(Locale.ROOT)));
        return scored.stream().map(Scored::module).toList();
    }

    /** Lower is better; -1 means no match. */
    static int score(String displayName, String id, String category, String[] words) {
        return score(displayName, id, category, words, List.of());
    }

    /** First setting label containing every non-empty word, or null. */
    static String matchingSetting(List<String> labels, String[] words) {
        for (String label : labels) {
            String lower = label.toLowerCase(Locale.ROOT);
            boolean all = true;
            boolean any = false;
            for (String word : words) {
                if (word.isEmpty()) {
                    continue;
                }
                any = true;
                if (!lower.contains(word)) {
                    all = false;
                    break;
                }
            }
            if (any && all) {
                return label;
            }
        }
        return null;
    }

    static int score(String displayName, String id, String category, String[] words, List<String> settings) {
        String settingsText = String.join(" ", settings).toLowerCase(Locale.ROOT);
        String name = displayName == null ? "" : displayName.toLowerCase(Locale.ROOT);
        String haystack = name + " " + (id == null ? "" : id.toLowerCase(Locale.ROOT).replace('_', ' '))
                + " " + (category == null ? "" : category.toLowerCase(Locale.ROOT));
        int total = 0;
        boolean any = false;
        for (String word : words) {
            if (word.isEmpty()) {
                continue;
            }
            any = true;
            if (name.startsWith(word)) {
                total += 0;
            } else if (name.contains(" " + word)) {
                total += 1;
            } else if (haystack.contains(word)) {
                total += 3;
            } else if (settingsText.contains(word)) {
                total += 5;
            } else {
                return -1;
            }
        }
        return any ? total : 0;
    }

    private record Scored<M extends ModuleBase>(M module, boolean favorite, int score) {
    }
}
