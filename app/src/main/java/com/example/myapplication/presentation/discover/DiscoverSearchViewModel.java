package com.example.myapplication.presentation.discover;

import androidx.lifecycle.ViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.myapplication.domain.catalog.IngredientSuggestionMatcher;
import com.example.myapplication.domain.catalog.RecipeSearchQuery;
import com.example.myapplication.domain.model.Ingredient;
import com.example.myapplication.domain.model.PantryIngredient;
import com.example.myapplication.domain.model.Recipe;
import com.example.myapplication.domain.model.RecipeIngredient;
import com.example.myapplication.presentation.pantry.PantryViewModel;
import com.example.myapplication.domain.repository.SearchHistoryRepository;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * Presentation state and business filtering actions for Module 2 (Search and Filter).
 */
public final class DiscoverSearchViewModel extends ViewModel {
    private static final int MAX_RECENT_SEARCHES = 8;

    private static final List<String> DEFAULT_SUGGESTIONS = Arrays.asList("cà chua", "món nhanh", "cá");
    private static final long RECENT_SEARCH_TTL_MS = 60L * 60L * 1000L;

    private final SearchHistoryRepository searchHistoryRepository;
    private final Executor ioExecutor;
    private final MutableLiveData<RecentSearchState> recentSearchState = new MutableLiveData<>(
            new RecentSearchState(Collections.emptyList(), true));
    private final List<String> recentSearches = new ArrayList<>();
    private final java.util.Map<String, Long> recentSearchTimes = new java.util.LinkedHashMap<>();

    // Active filters
    private String searchQuery = "";
    // 15 means <15m, 30 means 15..30m, and -1 means >30m.
    private Integer durationRange = null;
    private String difficulty = null;          // null or "Dễ", "Vừa", "Khó"
    private String diet = "Không giới hạn";     // "Không giới hạn" or "Món chay"
    private String includeIngredient = "";
    private String excludeIngredient = "";

    // Draft filters (for Search Filter bottom sheet/screen)
    private Integer draftDurationRange = null;
    private String draftDifficulty = null;
    private String draftDiet = "Không giới hạn";
    private String draftIncludeIngredient = "";
    private String draftExcludeIngredient = "";
    private final Map<String, String> manualCookingIngredients = new LinkedHashMap<>();
    private final Set<String> selectedPantryItemIds = new LinkedHashSet<>();
    private List<PantryIngredient> cookingPantry = Collections.emptyList();
    private Map<String, Ingredient> cookingIngredientCatalog = Collections.emptyMap();

    public DiscoverSearchViewModel(SearchHistoryRepository searchHistoryRepository, Executor ioExecutor) {
        this.searchHistoryRepository = searchHistoryRepository;
        this.ioExecutor = ioExecutor;
        ioExecutor.execute(this::loadRecentSearches);
    }

    private void loadRecentSearches() {
        String raw;
        try {
            raw = searchHistoryRepository.readSerializedSearchHistory();
        } catch (RuntimeException error) {
            recentSearchState.postValue(new RecentSearchState(recentSearches, false));
            return;
        }
        List<String> loadedQueries = new ArrayList<>();
        java.util.Map<String, Long> loadedTimes = new java.util.LinkedHashMap<>();
        long now = System.currentTimeMillis();
        boolean changed = false;
        if (raw != null && !raw.trim().isEmpty()) {
            for (String entry : raw.split("\n")) {
                int separator = entry.indexOf('\t');
                if (separator < 0) { changed = true; continue; }
                try {
                    long timestamp = Long.parseLong(entry.substring(0, separator));
                    String query = entry.substring(separator + 1).trim();
                    if (!query.isEmpty() && now >= timestamp
                            && now - timestamp < RECENT_SEARCH_TTL_MS && !loadedQueries.contains(query)) {
                        loadedQueries.add(query);
                        loadedTimes.put(query, timestamp);
                    } else changed = true;
                } catch (NumberFormatException ignored) { changed = true; }
            }
        }
        synchronized (this) {
            recentSearches.clear();
            recentSearches.addAll(loadedQueries);
            recentSearchTimes.clear();
            recentSearchTimes.putAll(loadedTimes);
            publishRecentSearches(false);
        }
        if (changed) saveRecentSearches();
    }

    private void saveRecentSearches() {
        StringBuilder sb = new StringBuilder();
        synchronized (this) {
            for (int i = 0; i < recentSearches.size(); i++) {
                if (i > 0) sb.append("\n");
                String query = recentSearches.get(i);
                sb.append(recentSearchTimes.getOrDefault(query, System.currentTimeMillis()))
                        .append('\t').append(query);
            }
        }
        String serialized = sb.toString();
        ioExecutor.execute(() -> searchHistoryRepository.writeSerializedSearchHistory(serialized));
    }

    private synchronized void expireRecentSearches() {
        long now = System.currentTimeMillis();
        boolean changed = false;
        Iterator<String> iterator = recentSearches.iterator();
        while (iterator.hasNext()) {
            String query = iterator.next();
            Long timestamp = recentSearchTimes.get(query);
            if (timestamp == null || now < timestamp || now - timestamp >= RECENT_SEARCH_TTL_MS) {
                iterator.remove();
                recentSearchTimes.remove(query);
                changed = true;
            }
        }
        if (changed) saveRecentSearches();
    }

    public synchronized List<String> getRecentSearches() {
        expireRecentSearches();
        return Collections.unmodifiableList(new ArrayList<>(recentSearches));
    }

    public LiveData<RecentSearchState> recentSearchState() { return recentSearchState; }

    public List<String> getSuggestions() {
        return Collections.unmodifiableList(DEFAULT_SUGGESTIONS);
    }

    public synchronized void addRecentSearch(String query) {
        if (query == null) return;
        String trimmed = query.trim();
        if (trimmed.isEmpty()) return;
        recentSearches.remove(trimmed);
        recentSearchTimes.put(trimmed, System.currentTimeMillis());
        recentSearches.add(0, trimmed);
        while (recentSearches.size() > MAX_RECENT_SEARCHES) {
            String removed = recentSearches.remove(recentSearches.size() - 1);
            recentSearchTimes.remove(removed);
        }
        publishRecentSearches(false);
        saveRecentSearches();
    }

    public synchronized void removeRecentSearch(String query) {
        if (query != null && recentSearches.remove(query.trim())) {
            recentSearchTimes.remove(query.trim());
            publishRecentSearches(false);
            saveRecentSearches();
        }
    }

    public synchronized void clearRecentSearches() {
        recentSearches.clear();
        recentSearchTimes.clear();
        publishRecentSearches(false);
        saveRecentSearches();
    }

    private void publishRecentSearches(boolean loading) {
        RecentSearchState state = new RecentSearchState(recentSearches, loading);
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) recentSearchState.setValue(state);
        else recentSearchState.postValue(state);
    }

    public static final class RecentSearchState {
        public final List<String> searches;
        public final boolean loading;
        RecentSearchState(List<String> searches, boolean loading) {
            this.searches = Collections.unmodifiableList(new ArrayList<>(searches));
            this.loading = loading;
        }
    }

    public boolean isCookingIngredientSelected(String name, String ingredientId) {
        String key = manualSelectionKey(name, manualSource(name, ingredientId));
        return manualCookingIngredients.entrySet().stream()
                .anyMatch(entry -> manualSelectionKey(entry.getValue(), entry.getKey()).equals(key));
    }

    public void setCookingIngredientCatalog(Map<String, Ingredient> ingredients) {
        cookingIngredientCatalog = ingredients == null ? Collections.emptyMap()
                : new LinkedHashMap<>(ingredients);
    }

    private String ingredientKey(String name, String ingredientId, boolean allowDemoAlias) {
        if (ingredientId != null && !ingredientId.trim().isEmpty()) return "id:" + ingredientId;
        String normalized = IngredientSuggestionMatcher.normalize(name);
        if (normalized.isEmpty()) return null;
        Ingredient match = null;
        for (Ingredient ingredient : cookingIngredientCatalog.values()) {
            if (ingredient.status != Ingredient.Status.ACTIVE) continue;
            boolean matchesName = IngredientSuggestionMatcher.normalize(ingredient.canonicalName).equals(normalized);
            if (!matchesName && ingredient.aliases.stream().noneMatch(alias ->
                    IngredientSuggestionMatcher.normalize(alias).equals(normalized))) continue;
            if (match != null) return null;
            match = ingredient;
        }
        if (match != null) return "id:" + match.ingredientId;
        // Keep the demo chip's familiar label while its catalog still uses the name "Cá".
        if (allowDemoAlias && normalized.equals("ca basa")
                && "id:ing-0001".equals(ingredientKey("Cá", null, false))) return "id:ing-0001";
        return "name:" + normalized;
    }

    public boolean representsCookingIngredient(String name, Ingredient ingredient) {
        return ("id:" + ingredient.ingredientId).equals(ingredientKey(name, null, true));
    }

    private static String manualSource(String name, String ingredientId) {
        return ingredientId == null ? "name:" + IngredientSuggestionMatcher.normalize(name) : "id:" + ingredientId;
    }

    private String manualSelectionKey(String name, String source) {
        String key = ingredientKey(name, source.startsWith("id:") ? source.substring(3) : null, true);
        return key == null ? "unmatched:" + IngredientSuggestionMatcher.normalize(name) : key;
    }

    public void toggleCookingIngredient(String name) {
        toggleCookingIngredient(name, null);
    }

    public void toggleCookingIngredient(String name, String ingredientId) {
        if (name == null || name.trim().isEmpty()) return;
        String source = manualSource(name, ingredientId);
        String key = manualSelectionKey(name, source);
        boolean removed = manualCookingIngredients.entrySet().removeIf(entry ->
                manualSelectionKey(entry.getValue(), entry.getKey()).equals(key));
        if (!removed) manualCookingIngredients.put(source, name);
    }

    public boolean isPantryIngredientSelected(PantryIngredient item) {
        return item != null && isPantryIngredientSelectable(item) && selectedPantryItemIds.contains(item.id);
    }

    public void togglePantryIngredient(PantryIngredient item) {
        if (!isPantryIngredientSelectable(item)) return;
        if (!selectedPantryItemIds.remove(item.id)) selectedPantryItemIds.add(item.id);
    }

    public boolean isPantryIngredientSelectable(PantryIngredient item) {
        return resolvePantryIngredientId(item) != null;
    }

    private String resolvePantryIngredientId(PantryIngredient item) {
        if (item == null) return null;
        if (item.ingredientId != null && !item.ingredientId.trim().isEmpty()) {
            Ingredient direct = cookingIngredientCatalog.get(item.ingredientId);
            return direct != null && direct.status == Ingredient.Status.ACTIVE ? direct.ingredientId : null;
        }
        String resolved = ingredientKey(item.name, null, false);
        return resolved != null && resolved.startsWith("id:") ? resolved.substring(3) : null;
    }

    public void updateCookingPantry(List<PantryIngredient> items) {
        cookingPantry = items;
        Set<String> usableIds = new LinkedHashSet<>();
        long now = System.currentTimeMillis();
        for (PantryIngredient item : items) {
            if (isUsableCookingPantryItem(item, now) && isPantryIngredientSelectable(item))
                usableIds.add(item.id);
        }
        selectedPantryItemIds.retainAll(usableIds);
    }

    public boolean isUsableCookingPantryItem(PantryIngredient item, long now) {
        return item != null && item.id != null && item.name != null && !item.name.trim().isEmpty()
                && !"EXPIRED".equals(PantryViewModel.expiryStateForDate(item.expiryDate, now));
    }

    private Set<String> selectedCookingKeys() {
        Set<String> keys = new LinkedHashSet<>();
        manualCookingIngredients.forEach((source, name) -> keys.add(manualSelectionKey(name, source)));
        long now = System.currentTimeMillis();
        for (PantryIngredient item : cookingPantry) {
            if (!isUsableCookingPantryItem(item, now) || !selectedPantryItemIds.contains(item.id)) continue;
            String ingredientId = resolvePantryIngredientId(item);
            if (ingredientId != null) keys.add("id:" + ingredientId);
        }
        return keys;
    }

    public int selectedCookingIngredientCount() { return selectedCookingKeys().size(); }

    public void clearCookingIngredients() {
        manualCookingIngredients.clear();
        selectedPantryItemIds.clear();
    }

    private Map<String, String> recipeIngredientLabels(Recipe recipe) {
        Map<String, String> labels = new LinkedHashMap<>();
        if (recipe.details != null) {
            for (int i = 0; i < recipe.details.ingredientLines.size(); i++) {
                RecipeIngredient line = recipe.details.ingredientLines.get(i);
                Ingredient ingredient = cookingIngredientCatalog.get(line.ingredientId);
                String label = i < recipe.ingredients.size() ? recipe.ingredients.get(i) : line.ingredientId;
                labels.putIfAbsent("id:" + line.ingredientId,
                        ingredient == null ? label : ingredient.canonicalName);
            }
        } else {
            for (String name : recipe.ingredients) {
                String normalized = IngredientSuggestionMatcher.normalize(name);
                if (normalized.isEmpty()) continue;
                String key = ingredientKey(name, null, false);
                if (key == null) key = "recipe-name:" + normalized;
                labels.putIfAbsent(key, name);
            }
        }
        return labels;
    }

    public List<Recipe> suggestRecipes(List<Recipe> recipes) {
        return IngredientSuggestionMatcher.suggestByKey(recipes, selectedCookingKeys(),
                recipe -> recipeIngredientLabels(recipe).keySet(), recipe -> recipe.ingredientListComplete,
                recipe -> recipe.difficulty, recipe -> recipe.durationMinutes,
                recipe -> recipe.title, recipe -> recipe.id);
    }

    public int availableIngredientCount(Recipe recipe) {
        return totalIngredientCount(recipe) - missingIngredients(recipe).size();
    }

    public List<String> missingIngredients(Recipe recipe) {
        Set<String> selected = selectedCookingKeys();
        List<String> missing = new ArrayList<>();
        recipeIngredientLabels(recipe).forEach((key, name) -> {
            if (!selected.contains(key)) missing.add(name);
        });
        return missing;
    }

    public int totalIngredientCount(Recipe recipe) {
        return recipeIngredientLabels(recipe).size();
    }


    public boolean hasCompleteRecipeIngredients(List<Recipe> recipes) {
        if (recipes == null) return false;
        for (Recipe recipe : recipes) {
            if (recipe.ingredientListComplete) return true;
        }
        return false;
    }

    public boolean hasIncompleteRecipeIngredients(List<Recipe> recipes) {
        if (recipes == null) return false;
        for (Recipe recipe : recipes) {
            if (!recipe.ingredientListComplete) return true;
        }
        return false;
    }

    // --- Search Query ---
    public String getSearchQuery() {
        return searchQuery;
    }

    public void setSearchQuery(String query) {
        this.searchQuery = query == null ? "" : query;
    }

    public void submitSearch(String query) {
        setSearchQuery(query);
        if (!searchQuery.trim().isEmpty()) {
            addRecentSearch(searchQuery.trim());
        }
    }

    // --- Filter State & Draft Management ---
    public void beginFilterDraft() {
        draftDurationRange = durationRange;
        draftDifficulty = difficulty;
        draftDiet = diet == null ? "Không giới hạn" : diet;
        draftIncludeIngredient = includeIngredient == null ? "" : includeIngredient;
        draftExcludeIngredient = excludeIngredient == null ? "" : excludeIngredient;
    }

    public void applyDraftFilter() {
        durationRange = draftDurationRange;
        difficulty = draftDifficulty;
        diet = draftDiet;
        includeIngredient = draftIncludeIngredient;
        excludeIngredient = draftExcludeIngredient;
    }

    public void resetDraftFilter() {
        draftDurationRange = null;
        draftDifficulty = null;
        draftDiet = "Không giới hạn";
        draftIncludeIngredient = "";
        draftExcludeIngredient = "";
    }

    public void resetActiveFilter() {
        durationRange = null;
        difficulty = null;
        diet = "Không giới hạn";
        includeIngredient = "";
        excludeIngredient = "";
        resetDraftFilter();
    }

    public boolean hasActiveFilters() {
        return durationRange != null
                || difficulty != null
                || (!"Không giới hạn".equalsIgnoreCase(diet) && diet != null && !diet.isEmpty())
                || (!includeIngredient.isEmpty())
                || (!excludeIngredient.isEmpty());
    }

    public List<String> getActiveFilterBadges() {
        List<String> badges = new ArrayList<>();
        if (durationRange != null) badges.add(durationBadge(durationRange));
        if (difficulty != null && !difficulty.isEmpty()) {
            badges.add(difficulty);
        }
        if (!"Không giới hạn".equalsIgnoreCase(diet) && diet != null && !diet.isEmpty()) {
            badges.add(diet);
        }
        if (!includeIngredient.trim().isEmpty()) {
            badges.add("+" + includeIngredient.trim());
        }
        if (!excludeIngredient.trim().isEmpty()) {
            badges.add("-" + excludeIngredient.trim());
        }
        return badges;
    }

    public void removeFilterBadge(String badge) {
        if (badge == null) return;
        if (badge.equals("< 15 phút") || badge.equals("15–30 phút") || badge.equals("> 30 phút")) durationRange = null;
        else if (badge.equals(difficulty)) difficulty = null;
        else if (badge.equals(diet)) diet = "Không giới hạn";
        else if (badge.startsWith("+")) includeIngredient = "";
        else if (badge.startsWith("-")) excludeIngredient = "";
    }

    // Draft setters/getters
    public Integer getDraftDurationRange() { return draftDurationRange; }
    public void setDraftDurationRange(Integer range) {
        if (range != null && range.equals(draftDurationRange)) draftDurationRange = null;
        else draftDurationRange = range;
    }

    public String getDraftDifficulty() { return draftDifficulty; }
    public void setDraftDifficulty(String diff) {
        if (diff != null && diff.equalsIgnoreCase(draftDifficulty)) draftDifficulty = null;
        else draftDifficulty = diff;
    }

    public String getDraftDiet() { return draftDiet; }
    public void setDraftDiet(String d) { draftDiet = d == null ? "Không giới hạn" : d; }

    public String getDraftIncludeIngredient() { return draftIncludeIngredient; }
    public void setDraftIncludeIngredient(String ing) { draftIncludeIngredient = ing == null ? "" : ing; }

    public String getDraftExcludeIngredient() { return draftExcludeIngredient; }
    public void setDraftExcludeIngredient(String ing) { draftExcludeIngredient = ing == null ? "" : ing; }

    // Active getters
    public Integer getDurationRange() { return durationRange; }
    public String getDifficulty() { return difficulty; }
    public String getDiet() { return diet; }
    public String getIncludeIngredient() { return includeIngredient; }
    public String getExcludeIngredient() { return excludeIngredient; }

    // --- Search & Filtering Logic ---
    public List<Recipe> filterRecipes(List<Recipe> allRecipes) {
        if (allRecipes == null) return Collections.emptyList();
        List<Recipe> results = new ArrayList<>();
        String normQuery = normalize(searchQuery);
        RecipeSearchQuery query = new RecipeSearchQuery(searchQuery);
        List<String> includeTerms = ingredientFilterTerms(includeIngredient);
        List<String> excludeTerms = ingredientFilterTerms(excludeIngredient);

        for (Recipe recipe : allRecipes) {
            if (!query.isEmpty()) {
                boolean matchTitle = query.matches(recipe.title);
                boolean matchCategory = recipe.categories.stream().anyMatch(query::matchesCategory);
                boolean matchIngredient = query.searchesIngredients()
                        && recipe.ingredients.stream().anyMatch(query::matches);
                boolean matchQuick = normQuery.equals("mon nhanh")
                        && recipe.durationMinutes >= 0 && recipe.durationMinutes <= 30;
                if (!matchTitle && !matchCategory && !matchIngredient && !matchQuick) {
                    continue;
                }
            }

            if (!matchesDuration(recipe.durationMinutes, durationRange)) continue;

            // 3. Difficulty filter
            if (difficulty != null && !difficulty.trim().isEmpty()) {
                if (!difficulty.equalsIgnoreCase(recipe.difficulty)) {
                    continue;
                }
            }

            // 4. Diet filter
            if ("Món chay".equalsIgnoreCase(diet)) {
                boolean isVegetarian = "Món chay".equalsIgnoreCase(recipe.diet)
                        || recipe.categories.contains("Món chay");
                if (!isVegetarian) {
                    continue;
                }
            }

            // 5. Included ingredient filter
            if (!includeTerms.isEmpty()) {
                boolean hasIncluded = includeTerms.stream().allMatch(term -> containsExactIngredient(recipe, term));
                // An incomplete list cannot prove that a recipe does not contain the
                // requested ingredient. Keep it as a possible match; the UI marks it
                // so the result is not presented as confirmed.
                if (!hasIncluded && recipe.ingredientListComplete) {
                    continue;
                }
            }

            // 6. Excluded ingredient filter
            if (!excludeTerms.isEmpty()) {
                boolean hasExcluded = excludeTerms.stream().anyMatch(term -> containsExactIngredient(recipe, term));
                // Exclusion is safety-sensitive: an incomplete ingredient list cannot
                // confirm that the excluded ingredient is absent.
                if (hasExcluded || !recipe.ingredientListComplete) {
                    continue;
                }
            }

            results.add(recipe);
        }
        return results;
    }

    private List<String> ingredientFilterTerms(String input) {
        List<String> terms = new ArrayList<>();
        for (String token : input.split("[,;]")) {
            String term = normalize(token);
            if (!term.isEmpty()) terms.add(term);
        }
        return terms;
    }

    private boolean containsExactIngredient(Recipe recipe, String normalizedIngredient) {
        if (recipe == null || recipe.ingredients == null || normalizedIngredient == null) return false;
        for (String ingredient : recipe.ingredients) {
            if (normalize(ingredient).equals(normalizedIngredient)) return true;
        }
        return false;
    }

    private static boolean matchesDuration(int minutes, Integer range) {
        if (range == null) return true;
        if (range == 15) return minutes < 15;
        if (range == 30) return minutes >= 15 && minutes <= 30;
        return minutes > 30;
    }

    private static String durationBadge(int range) {
        if (range == 15) return "< 15 phút";
        if (range == 30) return "15–30 phút";
        return "> 30 phút";
    }

    public static String normalize(String value) {
        if (value == null) return "";
        String decomposed = Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replace('đ', 'd');
        return decomposed.replaceAll("\\s+", " ").trim();
    }
}
