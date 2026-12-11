package com.example.myapplication.domain.catalog;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Matches Vietnamese search terms against complete words in recipe data. */
public final class RecipeSearchQuery {
    private static final Pattern WORD_SEPARATOR = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final List<String> DISH_GROUPS = Arrays.asList(
            "rau", "canh", "súp", "bún", "phở", "bún/phở", "xào", "kho", "rang",
            "chiên", "hấp", "luộc", "hấp/luộc", "nướng", "chay");

    private final String[] words;
    private final String[] foldedWords;
    private final String[] groupWords;
    private final boolean dishQuery;

    public RecipeSearchQuery(String query) {
        words = wordsIn(query);
        foldedWords = Arrays.stream(words).map(IngredientSuggestionMatcher::normalize)
                .toArray(String[]::new);
        groupWords = DISH_GROUPS.stream().map(RecipeSearchQuery::wordsIn)
                .filter(group -> words.length == group.length && matches(group, null))
                .findFirst().orElse(null);
        dishQuery = groupWords != null || (words.length > 1 && matchesWord(0, "món"));
    }

    public boolean isEmpty() { return words.length == 0; }

    public boolean searchesIngredients() { return !dishQuery; }

    public boolean matches(String value) { return matches(wordsIn(value), groupWords); }

    public boolean matchesCategory(String category) {
        String[] categoryWords = wordsIn(category);
        if (category != null && (category.contains("/") || category.contains("&"))) {
            // A shortcut like "phở" should not match every dish tagged "Bún/Phở".
            int groupSize = categoryWords.length;
            if (groupSize > 0 && categoryWords[0].equals("món")) groupSize--;
            if (words.length < groupSize) return false;
        }
        return matches(categoryWords, groupWords);
    }

    private boolean matches(String[] candidate, String[] canonicalGroup) {
        if (isEmpty()) return false;
        for (int start = 0; start <= candidate.length - words.length; start++) {
            int offset = 0;
            while (offset < words.length) {
                String word = candidate[start + offset];
                // Once a dish group is recognized, keep its spelling: "kho" differs from "khô".
                boolean matches = canonicalGroup == null ? matchesWord(offset, word)
                        : canonicalGroup[offset].equals(word);
                if (!matches) break;
                offset++;
            }
            if (offset == words.length) return true;
        }
        return false;
    }

    private boolean matchesWord(int index, String candidate) {
        // Preserve accents the user typed while allowing missing accents on other words.
        return words[index].equals(foldedWords[index])
                ? foldedWords[index].equals(IngredientSuggestionMatcher.normalize(candidate))
                : words[index].equals(candidate);
    }

    private static String[] wordsIn(String value) {
        if (value == null) return new String[0];
        String normalized = Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
        String words = WORD_SEPARATOR.matcher(normalized).replaceAll(" ").trim();
        return words.isEmpty() ? new String[0] : words.split(" ");
    }
}
