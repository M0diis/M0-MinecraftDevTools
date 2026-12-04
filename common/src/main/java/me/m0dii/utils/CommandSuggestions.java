package me.m0dii.utils;

import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/** Brigadier suggestion helpers for commands that take a space-separated list of tokens in one argument. */
public final class CommandSuggestions {
    private CommandSuggestions() {
    }

    /** A builder that starts at the token being typed (after the last space) instead of the whole argument. */
    public static SuggestionsBuilder tokenBuilder(SuggestionsBuilder builder) {
        String remaining = builder.getRemaining();
        int lastSpace = remaining.lastIndexOf(' ');
        int offset = lastSpace < 0 ? builder.getStart() : builder.getStart() + lastSpace + 1;
        return builder.createOffset(offset);
    }

    /** Suggests the candidates that start with {@code prefix} (lower case) for the token being typed. */
    public static CompletableFuture<Suggestions> suggestToken(SuggestionsBuilder builder, String prefix, List<String> candidates) {
        SuggestionsBuilder tokenBuilder = tokenBuilder(builder);
        for (String candidate : candidates) {
            if (candidate.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                tokenBuilder.suggest(candidate);
            }
        }
        return tokenBuilder.buildFuture();
    }
}
