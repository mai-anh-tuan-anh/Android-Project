package com.example.myapplication.presentation.mealplan;



import androidx.lifecycle.ViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;
import com.example.myapplication.domain.model.*;
import com.example.myapplication.domain.repository.PersonalDataRepository;
import com.example.myapplication.domain.repository.RecipeCatalogRepository;
import com.example.myapplication.domain.catalog.RecipeIdResolver;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.Collections;
import java.util.concurrent.Executor;

/** Presentation state and business actions for module 6. */
public final class MealPlanViewModel extends ViewModel {
    public static final int MIN_SERVINGS = 1;
    public static final int MAX_SERVINGS = 999;
    public enum PickerSource { ALL, FAVORITES, COLLECTION }

    private final PersonalDataRepository repository;
    private final RecipeCatalogRepository catalogRepository;
    private final Executor ioExecutor;
    private final LiveData<Long> catalogReplacements;
    private final Observer<Long> catalogReplacementObserver = generation -> {
        if (generation != null) refreshCatalogSnapshot();
    };
    private final MutableLiveData<PlanState> planState = new MutableLiveData<>(
            new PlanState(Collections.emptyList(), true, null));
    private List<PlannedRecipe> plannedRecipes = new ArrayList<>();
    private List<RecipeCollection> collections = new ArrayList<>();
    private List<Recipe> favorites = new ArrayList<>();
    private List<Recipe> catalogRecipes = new ArrayList<>();
    private final Map<Long, List<Recipe>> collectionRecipes = new HashMap<>();
    private final List<String> selectedRecipeIds = new ArrayList<>();
    private int pickerServings = MIN_SERVINGS;
    private String searchQuery = "";
    private PickerSource pickerSource = PickerSource.ALL;
    private long pickerCollectionId = -1L;
    private boolean pickerRebaseOnRefresh;
    private String initialPickerRecipeId;

    public MealPlanViewModel(PersonalDataRepository repository, RecipeCatalogRepository catalogRepository,
                             Executor ioExecutor) {
        this(repository, catalogRepository, ioExecutor, null);
    }

    public MealPlanViewModel(PersonalDataRepository repository, RecipeCatalogRepository catalogRepository,
                             Executor ioExecutor, LiveData<Long> catalogReplacements) {
        this.repository = repository;
        this.catalogRepository = catalogRepository;
        this.ioExecutor = ioExecutor;
        this.catalogReplacements = catalogReplacements;
        if (catalogReplacements != null) catalogReplacements.observeForever(catalogReplacementObserver);
    }

    public MealPlanViewModel(PersonalDataRepository repository, Executor ioExecutor) {
        this(repository, null, ioExecutor);
    }

    @Override protected void onCleared() {
        if (catalogReplacements != null) catalogReplacements.removeObserver(catalogReplacementObserver);
    }

    public LiveData<PlanState> planState() { return planState; }
    public boolean canSavePicker() {
        PlanState state = planState.getValue();
        return state != null && !state.loading && state.error == null && !pickerRebaseOnRefresh;
    }

    /** Loads the plan and picker sources without blocking the UI thread. */
    public void refresh() {
        PlanState current = planState.getValue();
        planState.setValue(new PlanState(current == null ? plannedRecipes : current.recipes, true, null));
        ioExecutor.execute(() -> {
            try {
                List<PlannedRecipe> loadedPlan = repository.getMealPlanRecipes();
                List<RecipeCollection> loadedCollections = repository.getCollections();
                List<Recipe> loadedFavorites = repository.getFavorites();
                List<Recipe> loadedCatalog = catalogRepository == null
                        ? Collections.emptyList() : catalogRepository.readCatalog().recipes;
                Map<Long, List<Recipe>> loadedCollectionRecipes = new HashMap<>();
                for (RecipeCollection collection : loadedCollections) {
                    loadedCollectionRecipes.put(collection.id, repository.getCollectionRecipes(collection.id));
                }
                plannedRecipes = new ArrayList<>(loadedPlan);
                collections = new ArrayList<>(loadedCollections);
                favorites = new ArrayList<>(loadedFavorites);
                catalogRecipes = new ArrayList<>(loadedCatalog);
                collectionRecipes.clear();
                collectionRecipes.putAll(loadedCollectionRecipes);
                if (pickerRebaseOnRefresh) {
                    selectedRecipeIds.clear();
                    for (PlannedRecipe planned : loadedPlan) selectedRecipeIds.add(planned.recipe.id);
                    if (initialPickerRecipeId != null) {
                        boolean alreadyPlanned = false;
                        for (PlannedRecipe planned : loadedPlan) {
                            if (RecipeIdResolver.sameRecipe(planned.recipe.id, initialPickerRecipeId)) {
                                alreadyPlanned = true;
                                break;
                            }
                        }
                        if (!alreadyPlanned) selectedRecipeIds.add(RecipeIdResolver.canonicalId(initialPickerRecipeId));
                    }
                    pickerRebaseOnRefresh = false;
                    initialPickerRecipeId = null;
                }
                planState.postValue(new PlanState(plannedRecipes, false, null));
            } catch (RuntimeException error) {
                planState.postValue(new PlanState(plannedRecipes, false, error.getMessage()));
            }
        });
    }

    /** Refreshes the recipe source after a catalog replacement without rebasing the picker draft. */
    private void refreshCatalogSnapshot() {
        if (catalogRepository == null) return;
        ioExecutor.execute(() -> {
            try {
                List<Recipe> loadedCatalog = catalogRepository.readCatalog().recipes;
                catalogRecipes = new ArrayList<>(loadedCatalog);
                planState.postValue(new PlanState(plannedRecipes, false, null));
            } catch (RuntimeException ignored) {
                // Keep the last usable catalog and the user's current picker selection.
            }
        });
    }

    public List<PlannedRecipe> getMealPlanRecipes() {
        return new ArrayList<>(plannedRecipes);
    }

    /** Returns the current catalog version of a saved summary when it is available. */
    public Recipe resolveCatalogRecipe(Recipe summary) {
        return summary == null ? null : availableRecipe(summary);
    }

    public List<RecipeCollection> getRecipeCollections() { return new ArrayList<>(collections); }

    public List<Recipe> getPickerRecipes(List<Recipe> defaultRecipes) {
        Map<String, Recipe> byId = new LinkedHashMap<>();
        switch (pickerSource) {
            case FAVORITES:
                addAvailableUnique(byId, favorites);
                break;
            case COLLECTION:
                if (pickerCollectionId > 0) addAvailableUnique(byId,
                        collectionRecipes.getOrDefault(pickerCollectionId, Collections.emptyList()));
                break;
            case ALL:
            default:
                addUniqueRecipes(byId, catalogRecipes);
                addAvailableUnique(byId, defaultRecipes);
                addAvailableUnique(byId, favorites);
                for (List<Recipe> collection : collectionRecipes.values()) addAvailableUnique(byId, collection);
                break;
        }
        return new ArrayList<>(byId.values());
    }

    private void addAvailableUnique(Map<String, Recipe> output, List<Recipe> recipes) {
        for (Recipe recipe : recipes) {
            Recipe available = availableRecipe(recipe);
            if (available != null) output.putIfAbsent(RecipeIdResolver.canonicalId(available.id), available);
        }
    }

    private Recipe availableRecipe(Recipe summary) {
        String canonicalId = RecipeIdResolver.canonicalId(summary.id);
        for (Recipe recipe : catalogRecipes) if (canonicalId.equals(recipe.id)) return recipe;
        if (!canonicalId.equals(summary.id) && catalogRepository != null) {
            try {
                com.example.myapplication.domain.repository.RecipeCatalogRepository.Lookup lookup =
                        catalogRepository.findById(canonicalId);
                if (lookup.status == com.example.myapplication.domain.repository.RecipeCatalogRepository.Lookup.Status.AVAILABLE)
                    return lookup.recipe;
            } catch (RuntimeException ignored) { }
        }
        return summary;
    }

    public List<Recipe> getAllSelectableRecipes(List<Recipe> defaultRecipes) {
        Map<String, Recipe> recipesById = new LinkedHashMap<>();
        addAvailableUnique(recipesById, favorites);
        for (RecipeCollection collection : collections) {
            addAvailableUnique(recipesById, collectionRecipes.getOrDefault(collection.id, Collections.emptyList()));
        }
        addUniqueRecipes(recipesById, catalogRecipes);
        addAvailableUnique(recipesById, defaultRecipes);
        for (PlannedRecipe planned : plannedRecipes) {
            String businessId = RecipeIdResolver.canonicalId(planned.recipe.id);
            if (!recipesById.containsKey(businessId)) {
                recipesById.put(businessId, planned.recipe);
            }
        }
        return new ArrayList<>(recipesById.values());
    }

    private static void addUniqueRecipes(Map<String, Recipe> output,
                                         List<Recipe> recipes) {
        for (Recipe recipe : recipes) {
            if (!output.containsKey(recipe.id)) output.put(recipe.id, recipe);
        }
    }

    public void removeMealPlanRecipe(String recipeId) {
        removeMealPlanRecipeForUndo(recipeId);
    }

    public RemovedPlanRecipe removeMealPlanRecipeForUndo(String recipeId) {
        List<PlannedRecipe> current = new ArrayList<>(plannedRecipes);
        for (int i = 0; i < current.size(); i++) {
            PlannedRecipe planned = current.get(i);
            if (planned.recipe.id.equals(recipeId)) {
                current.remove(i);
                publishPlan(current);
                return new RemovedPlanRecipe(planned, i);
            }
        }
        return null;
    }

    public boolean restoreMealPlanRecipe(RemovedPlanRecipe removed) {
        if (removed == null) return false;
        List<PlannedRecipe> current = new ArrayList<>(plannedRecipes);
        for (PlannedRecipe planned : current) {
            if (planned.recipe.id.equals(removed.recipe.recipe.id)) return false;
        }
        current.add(Math.min(removed.position, current.size()), removed.recipe);
        publishPlan(current);
        return true;
    }

    public boolean moveMealPlanRecipe(String recipeId, int direction) {
        if (direction != -1 && direction != 1) return false;
        List<PlannedRecipe> current = new ArrayList<>(plannedRecipes);
        int index = -1;
        for (int i = 0; i < current.size(); i++) {
            if (current.get(i).recipe.id.equals(recipeId)) { index = i; break; }
        }
        int destination = index + direction;
        if (index < 0 || destination < 0 || destination >= current.size()) return false;
        PlannedRecipe moved = current.get(index);
        current.set(index, current.get(destination));
        current.set(destination, moved);
        publishPlan(current);
        return true;
    }

    public MealDurationEstimate estimateTotalDuration(List<PlannedRecipe> planned) {
        int totalMinutes = 0;
        int knownDurations = 0;
        for (PlannedRecipe item : planned) {
            int minutes = parseDurationMinutes(item.recipe.duration);
            if (minutes <= 0) continue;
            totalMinutes += minutes;
            knownDurations++;
        }
        return new MealDurationEstimate(totalMinutes, knownDurations, planned.size() - knownDurations);
    }

    private int parseDurationMinutes(String value) {
        if (value == null || value.trim().isEmpty()
                || Pattern.compile("\\d+\\s*[-–]\\s*\\d+").matcher(value).find()) return -1;
        Matcher matcher = Pattern.compile("(?:(\\d+)\\s*giờ)?\\s*(?:(\\d+)\\s*phút)?",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(value);
        if (!matcher.find() || (matcher.group(1) == null && matcher.group(2) == null)) return -1;
        int hours = matcher.group(1) == null ? 0 : Integer.parseInt(matcher.group(1));
        int minutes = matcher.group(2) == null ? 0 : Integer.parseInt(matcher.group(2));
        return hours * 60 + minutes;
    }

    public static final class RemovedPlanRecipe {
        final PlannedRecipe recipe;
        final int position;
        RemovedPlanRecipe(PlannedRecipe recipe, int position) {
            this.recipe = recipe;
            this.position = position;
        }
    }

    public static final class MealDurationEstimate {
        public final int knownMinutes;
        public final int knownRecipes;
        public final int unknownRecipes;
        public MealDurationEstimate(int knownMinutes, int knownRecipes, int unknownRecipes) {
            this.knownMinutes = knownMinutes;
            this.knownRecipes = knownRecipes;
            this.unknownRecipes = unknownRecipes;
        }
    }

    public void setMealPlanRecipeServings(String recipeId, int servings) {
        validateServings(servings);
        List<PlannedRecipe> updated = new ArrayList<>(plannedRecipes);
        for (int i = 0; i < updated.size(); i++) {
            PlannedRecipe item = updated.get(i);
            if (item.recipe.id.equals(recipeId)) {
                updated.set(i, new PlannedRecipe(item.recipe, servings));
                publishPlan(updated);
                return;
            }
        }
    }

    public void beginPicker() {
        selectedRecipeIds.clear();
        for (PlannedRecipe planned : plannedRecipes) {
            selectedRecipeIds.add(planned.recipe.id);
        }
        pickerServings = MIN_SERVINGS;
        searchQuery = "";
        pickerSource = PickerSource.ALL;
        pickerCollectionId = -1L;
        pickerRebaseOnRefresh = true;
        initialPickerRecipeId = null;
    }

    public void beginPicker(String recipeId, int servings) {
        beginPicker();
        if (recipeId == null || recipeId.trim().isEmpty()) return;
        validateServings(servings);
        boolean alreadyPlanned = false;
        for (PlannedRecipe planned : plannedRecipes) {
            if (RecipeIdResolver.sameRecipe(planned.recipe.id, recipeId)) {
                alreadyPlanned = true;
                break;
            }
        }
        if (!alreadyPlanned) selectedRecipeIds.add(RecipeIdResolver.canonicalId(recipeId));
        pickerServings = servings;
        initialPickerRecipeId = recipeId;
    }

    public void restorePickerDraft(List<String> recipeIds, int servings, String query) {
        restorePickerDraft(recipeIds, servings, query, PickerSource.ALL, -1L);
    }

    public void restorePickerDraft(List<String> recipeIds, int servings, String query,
                            PickerSource source, long collectionId) {
        selectedRecipeIds.clear();
        if (recipeIds != null) selectedRecipeIds.addAll(recipeIds);
        pickerServings = Math.max(MIN_SERVINGS, Math.min(MAX_SERVINGS, servings));
        searchQuery = query == null ? "" : query;
        pickerSource = source == null ? PickerSource.ALL : source;
        pickerCollectionId = pickerSource == PickerSource.COLLECTION ? collectionId : -1L;
    }

    public List<String> getSelectedRecipeIds() { return new ArrayList<>(selectedRecipeIds); }
    public int getPickerServings() { return pickerServings; }
    public String getSearchQuery() { return searchQuery; }
    public PickerSource getPickerSource() { return pickerSource; }
    public long getPickerCollectionId() { return pickerCollectionId; }
    public void setPickerSource(PickerSource source, long collectionId) {
        pickerSource = source == null ? PickerSource.ALL : source;
        pickerCollectionId = pickerSource == PickerSource.COLLECTION ? collectionId : -1L;
    }
    public void setPickerServings(int servings) {
        validateServings(servings);
        pickerServings = servings;
    }

    public void setSearchQuery(String query) { searchQuery = query == null ? "" : query; }

    public void toggleRecipe(String recipeId) {
        boolean selected = isSelected(recipeId);
        if (selected) selectedRecipeIds.removeIf(id -> RecipeIdResolver.sameRecipe(id, recipeId));
        else selectedRecipeIds.add(RecipeIdResolver.canonicalId(recipeId));
    }

    public boolean isSelected(String recipeId) {
        for (String selected : selectedRecipeIds) if (RecipeIdResolver.sameRecipe(selected, recipeId)) return true;
        return false;
    }

    public boolean isRecipeInPlan(String recipeId) {
        for (PlannedRecipe item : plannedRecipes) {
            if (RecipeIdResolver.sameRecipe(item.recipe.id, recipeId)) return true;
        }
        return false;
    }

    public List<Recipe> filterRecipes(List<Recipe> recipes) {
        List<Recipe> matches = new ArrayList<>();
        String query = normalizeSearchText(searchQuery);
        for (Recipe recipe : recipes) {
            if (query.isEmpty() || normalizeSearchText(recipe.title).contains(query)) matches.add(recipe);
        }
        return matches;
    }

    public boolean saveSelection(List<Recipe> availableRecipes) {
        List<PlannedRecipe> currentPlan = new ArrayList<>(plannedRecipes);
        if (selectedRecipeIds.isEmpty() && currentPlan.isEmpty()) return false;

        Map<String, PlannedRecipe> currentById = new HashMap<>();
        for (PlannedRecipe current : currentPlan) {
            currentById.put(current.recipe.id, current);
        }
        Map<String, Recipe> availableById = new HashMap<>();
        for (Recipe recipe : availableRecipes) availableById.put(RecipeIdResolver.canonicalId(recipe.id), recipe);

        List<PlannedRecipe> replacement = new ArrayList<>();
        java.util.Set<String> addedIds = new java.util.HashSet<>();
        for (String id : selectedRecipeIds) {
            List<PlannedRecipe> previousMatches = new ArrayList<>();
            for (PlannedRecipe previous : currentPlan) {
                if (RecipeIdResolver.sameRecipe(previous.recipe.id, id)) previousMatches.add(previous);
            }
            if (!previousMatches.isEmpty()) {
                for (PlannedRecipe previous : previousMatches) {
                    if (addedIds.add(previous.recipe.id)) replacement.add(previous);
                }
                continue;
            }
            Recipe recipe = availableById.get(RecipeIdResolver.canonicalId(id));
            if (recipe == null || !addedIds.add(recipe.id)) continue;
            replacement.add(new PlannedRecipe(recipe, pickerServings));
        }
        publishPlan(replacement);
        selectedRecipeIds.clear();
        return true;
    }

    private void publishPlan(List<PlannedRecipe> updated) {
        plannedRecipes = new ArrayList<>(updated);
        planState.setValue(new PlanState(plannedRecipes, false, null));
        List<PlannedRecipe> snapshot = new ArrayList<>(plannedRecipes);
        ioExecutor.execute(() -> {
            try {
                repository.replaceMealPlanRecipes(snapshot);
            } catch (RuntimeException error) {
                planState.postValue(new PlanState(plannedRecipes, false, error.getMessage()));
            }
        });
    }

    public static final class PlanState {
        public final List<PlannedRecipe> recipes;
        public final boolean loading;
        public final String error;

        PlanState(List<PlannedRecipe> recipes, boolean loading, String error) {
            this.recipes = Collections.unmodifiableList(new ArrayList<>(recipes));
            this.loading = loading;
            this.error = error;
        }
    }

    private static String normalizeSearchText(String value) {
        String decomposed = Normalizer.normalize(value == null ? "" : value.trim().toLowerCase(Locale.ROOT),
                Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}+", "").replace('đ', 'd');
    }

    private static void validateServings(int servings) {
        if (servings < MIN_SERVINGS || servings > MAX_SERVINGS) {
            throw new IllegalArgumentException("servings must be between 1 and 999");
        }
    }

    public static int servingsForSelection(int pickerServings,
                                    PlannedRecipe existingRecipe) {
        return existingRecipe == null ? pickerServings : existingRecipe.servings;
    }
}
