package com.example.myapplication.presentation.shopping;



import androidx.lifecycle.ViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.example.myapplication.domain.model.*;
import com.example.myapplication.domain.repository.PersonalDataRepository;
import com.example.myapplication.domain.catalog.KitchenUnitCatalog;
import com.example.myapplication.domain.catalog.ShoppingCategoryCatalog;
import com.example.myapplication.domain.catalog.RecipeIdResolver;
import com.example.myapplication.domain.repository.RecipeCatalogRepository;
import com.example.myapplication.domain.model.RecipeIngredient;
import com.example.myapplication.domain.usecase.ServingCalculator;
import com.example.myapplication.domain.usecase.ServingCalculator.ExactAmount;
import com.example.myapplication.presentation.pantry.PantryViewModel;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.Executor;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Screen state and validation for module 7's current local shopping list. */
public final class ShoppingViewModel extends ViewModel {
    public static final String NEED_TO_BUY = "NEED_TO_BUY";
    public static final String AVAILABLE = "AVAILABLE";

    private final PersonalDataRepository repository;
    private final RecipeCatalogRepository catalogRepository;
    private final Executor ioExecutor;
    private final MutableLiveData<ShoppingState> shoppingState = new MutableLiveData<>(
            new ShoppingState(Collections.emptyList(), true, null));
    private final MutableLiveData<SaveResult> saveResult = new MutableLiveData<>();
    private final MutableLiveData<PlanUpdate> planUpdate = new MutableLiveData<>();
    private final MutableLiveData<CreateResult> createResult = new MutableLiveData<>();

    public ShoppingViewModel(PersonalDataRepository repository, RecipeCatalogRepository catalogRepository,
                             Executor ioExecutor) {
        this.repository = repository;
        this.catalogRepository = catalogRepository;
        this.ioExecutor = ioExecutor;
    }

    public ShoppingViewModel(PersonalDataRepository repository, Executor ioExecutor) {
        this(repository, null, ioExecutor);
    }

    public LiveData<ShoppingState> shoppingState() { return shoppingState; }
    public LiveData<SaveResult> saveResult() { return saveResult; }
    public LiveData<PlanUpdate> planUpdate() { return planUpdate; }
    public LiveData<CreateResult> createResult() { return createResult; }

    /** Rebuilds the shopping list from the current plan and publishes it only after atomic persistence succeeds. */
    public void createFromMealPlan() {
        rebuildFromMealPlan(false);
    }

    private void rebuildFromMealPlan(boolean preserveManualItems) {
        createResult.setValue(null);
        ioExecutor.execute(() -> {
            try {
                if (catalogRepository == null)
                    throw new IllegalStateException("Kho công thức chưa sẵn sàng.");
                List<PlannedRecipe> plan = repository.getMealPlanRecipes();
                if (plan.isEmpty()) throw new IllegalStateException("Nấu hôm nay chưa có món nào.");
                RecipeCatalogRepository.Catalog catalog = catalogRepository.readCatalog();
                List<PantryIngredient> pantry = repository.getPantryItems();
                List<ShoppingListItem> generated = calculateRecipeItems(plan, catalog, pantry,
                        System.currentTimeMillis());
                if (generated.isEmpty()) throw new IllegalStateException("Công thức chưa có nguyên liệu để tạo danh sách.");
                String snapshot = serializePlan(plan);
                if (preserveManualItems) {
                    repository.updateRecipeShoppingItemsFromMealPlan(generated, snapshot);
                }
                else repository.replaceShoppingItemsFromMealPlan(generated, snapshot);
                shoppingState.postValue(new ShoppingState(repository.getShoppingItems(), false, null));
                createResult.postValue(new CreateResult(true, null));
            } catch (RuntimeException error) {
                createResult.postValue(new CreateResult(false, messageFor(error)));
            }
        });
    }

    List<ShoppingListItem> calculateRecipeItems(List<PlannedRecipe> plan,
            RecipeCatalogRepository.Catalog catalog, List<PantryIngredient> pantry, long now) {
        Map<String, Aggregate> aggregates = new LinkedHashMap<>();
        java.util.Set<String> seenRecipeIds = new java.util.HashSet<>();
        for (PlannedRecipe planned : plan) {
            String canonicalId = RecipeIdResolver.canonicalId(planned.recipe.id);
            if (!seenRecipeIds.add(canonicalId)) {
                throw new IllegalStateException("Kế hoạch có món bị trùng mã công thức cũ và mới. "
                        + "Hãy bỏ một mục trùng rồi tạo lại danh sách mua sắm.");
            }
            RecipeCatalogRepository.Lookup lookup = catalogRepository.findById(canonicalId);
            if (lookup.status != RecipeCatalogRepository.Lookup.Status.AVAILABLE || lookup.recipe == null) {
                throw new IllegalStateException("Thiếu dữ liệu công thức: " + planned.recipe.title);
            }
            Recipe recipe = lookup.recipe;
            if (recipe.details == null || recipe.details.ingredientLines.isEmpty()
                    || recipe.details.ingredientDataStatus != Recipe.IngredientDataStatus.COMPLETE
                    || !recipe.details.hasIngredientsForServingAdjustment()) {
                throw new IllegalStateException("Công thức chưa có đủ định lượng: " + recipe.title);
            }
            ServingCalculator.Result scaled = ServingCalculator.calculate(recipe, planned.servings);
            for (ServingCalculator.ScaledIngredient line : scaled.ingredients) {
                RecipeIngredient source = line.original;
                Ingredient ingredient = catalog.ingredients.get(source.ingredientId);
                if (ingredient == null || ingredient.status != Ingredient.Status.ACTIVE) {
                    throw new IllegalStateException("Thiếu nguyên liệu trong danh mục chuẩn của " + recipe.title);
                }
                if (line.amount == null && isHouseholdCookingWater(ingredient)) continue;
                if (line.amount == null) {
                    String note = source.qualitativeNote == null ? "" : source.qualitativeNote.trim();
                    String key = source.ingredientId + "|QUAL|" + note.toLowerCase(Locale.ROOT);
                    aggregates.putIfAbsent(key, Aggregate.qualitative(source.ingredientId,
                            ingredient.canonicalName, note, ShoppingCategoryCatalog.inferForIngredient(
                                    ingredient.canonicalName, ingredient.aliases)));
                } else {
                    ExactAmount amount = line.amount;
                    String dimension = KitchenUnitCatalog.dimension(amount.unitId);
                    String key = source.ingredientId + "|" + (dimension.startsWith("COUNT:")
                            ? amount.unitId : dimension);
                    Aggregate existing = aggregates.get(key);
                    if (existing == null) aggregates.put(key, Aggregate.quantitative(source.ingredientId,
                            ingredient.canonicalName, amount, ShoppingCategoryCatalog.inferForIngredient(
                                    ingredient.canonicalName, ingredient.aliases)));
                    else existing.amount = existing.amount.add(amount);
                }
            }
        }

        List<ShoppingListItem> items = new ArrayList<>();
        for (Aggregate aggregate : aggregates.values()) {
            if (aggregate.amount == null) {
                items.add(new ShoppingListItem(UUID.randomUUID().toString(), aggregate.name,
                        aggregate.qualitative, "", NEED_TO_BUY, aggregate.category,
                        aggregate.ingredientId, null, null, null, ShoppingListItem.ORIGIN_RECIPE));
            } else {
                ExactAmount available = pantryAmountForIngredient(aggregate.ingredientId, aggregate.name,
                        catalogIngredientAliases(aggregate.ingredientId, catalog), aggregate.amount,
                        catalog, pantry, now);
                boolean fullyCovered = available != null
                        && available.compareQuantity(aggregate.amount) >= 0;
                ExactAmount amountToBuy = fullyCovered
                        ? aggregate.amount : aggregate.amount.subtractFloorAtZero(
                                available == null
                                        ? ExactAmount.of(aggregate.ingredientId, aggregate.amount.unitId, BigDecimal.ZERO)
                                        : available);
                ExactAmount display = amountToBuy;
                if (isBelowHundredth(display)) {
                    String dimension = KitchenUnitCatalog.dimension(display.unitId);
                    if ("MASS".equals(dimension)) display = display.convertTo("MG");
                    else if ("VOLUME".equals(dimension)) display = display.convertTo("ML");
                }
                String amount = isBelowHundredth(display) ? "< 0.01"
                        : display.numerator.divide(new BigDecimal(display.denominator), 2,
                                RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
                String unit = KitchenUnitCatalog.label(display.unitId);
                String status = fullyCovered ? AVAILABLE : NEED_TO_BUY;
                items.add(new ShoppingListItem(UUID.randomUUID().toString(), aggregate.name, amount, unit,
                        status, aggregate.category, aggregate.ingredientId, display.unitId,
                        display.numerator.stripTrailingZeros().toPlainString(), display.denominator.toString(),
                        ShoppingListItem.ORIGIN_RECIPE));
            }
        }
        return items;
    }

    private static boolean isHouseholdCookingWater(Ingredient ingredient) {
        if (ingredient == null) return false;
        if (isHouseholdWaterName(ingredient.canonicalName)) return true;
        for (String alias : ingredient.aliases) {
            if (isHouseholdWaterName(alias)) return true;
        }
        return false;
    }

    private static boolean isHouseholdWaterName(String name) {
        String normalized = normalizeIngredientName(name);
        return "nuoc".equals(normalized) || "nuoc loc".equals(normalized)
                || "nuoc may".equals(normalized) || "nuoc sach".equals(normalized)
                || "water".equals(normalized);
    }

    private static boolean isBelowHundredth(ExactAmount amount) {
        return amount.numerator.signum() > 0 && amount.numerator.compareTo(
                new BigDecimal("0.01").multiply(new BigDecimal(amount.denominator))) < 0;
    }

    private static List<String> catalogIngredientAliases(String ingredientId,
            RecipeCatalogRepository.Catalog catalog) {
        Ingredient ingredient = catalog.ingredients.get(ingredientId);
        return ingredient == null ? Collections.emptyList() : ingredient.aliases;
    }

    private static ExactAmount pantryAmountForIngredient(String ingredientId, String name,
            List<String> aliases, ExactAmount required, RecipeCatalogRepository.Catalog catalog,
            List<PantryIngredient> pantry, long now) {
        ExactAmount available = null;
        for (PantryIngredient item : pantry) {
            if (item == null || item.amountDecimal == null || item.unitId == null
                    || "EXPIRED".equals(PantryViewModel.expiryStateForDate(item.expiryDate, now))) continue;
            boolean matches = ingredientId.equals(item.ingredientId);
            if (!matches && (item.ingredientId == null || item.ingredientId.trim().isEmpty())) {
                matches = isUniqueCatalogNameMatch(ingredientId, item.name, name, aliases, catalog);
            }
            if (!matches) continue;
            try {
                String pantryUnitId = KitchenUnitCatalog.canonicalId(item.unitId);
                if (!KitchenUnitCatalog.isKnownUnitId(pantryUnitId)) continue;
                BigDecimal amount = new BigDecimal(item.amountDecimal.trim().replace(',', '.'));
                if (amount.signum() <= 0) continue;
                ExactAmount quantity = ExactAmount.of(ingredientId, pantryUnitId, amount)
                        .convertTo(required.unitId);
                available = available == null ? quantity : available.add(quantity);
            } catch (RuntimeException invalidOrIncompatibleStock) {
                // Unknown, malformed, expired or dimension-incompatible stock cannot cover a recipe line.
            }
        }
        return available;
    }

    private static boolean isUniqueCatalogNameMatch(String ingredientId, String pantryName,
            String canonicalName, List<String> aliases, RecipeCatalogRepository.Catalog catalog) {
        String normalizedPantryName = normalizeIngredientName(pantryName);
        if (normalizedPantryName.isEmpty()) return false;
        boolean matchesCurrent = normalizedPantryName.equals(normalizeIngredientName(canonicalName));
        for (String alias : aliases) {
            if (normalizedPantryName.equals(normalizeIngredientName(alias))) {
                matchesCurrent = true;
                break;
            }
        }
        if (!matchesCurrent) return false;

        java.util.Set<String> matchingIngredientIds = new java.util.HashSet<>();
        for (Ingredient candidate : catalog.ingredients.values()) {
            if (normalizedPantryName.equals(normalizeIngredientName(candidate.canonicalName))) {
                matchingIngredientIds.add(candidate.ingredientId);
                continue;
            }
            for (String alias : candidate.aliases) {
                if (normalizedPantryName.equals(normalizeIngredientName(alias))) {
                    matchingIngredientIds.add(candidate.ingredientId);
                    break;
                }
            }
        }
        return matchingIngredientIds.size() == 1 && matchingIngredientIds.contains(ingredientId);
    }

    private static String initialStatusForPantry(String ingredientId, String name, ExactAmount requested,
            List<String> aliases, List<PantryIngredient> pantry, long now) {
        ExactAmount available = null;
        List<String> names = new ArrayList<>(aliases);
        names.add(name);
        for (PantryIngredient item : pantry) {
            if (item == null || item.amountDecimal == null || item.unitId == null
                    || "EXPIRED".equals(PantryViewModel.expiryStateForDate(item.expiryDate, now))) continue;
            boolean matches = ingredientId.equals(item.ingredientId);
            if (!matches && (item.ingredientId == null || item.ingredientId.trim().isEmpty())) {
                String pantryName = normalizeIngredientName(item.name);
                for (String candidate : names) if (pantryName.equals(normalizeIngredientName(candidate))) {
                    matches = true;
                    break;
                }
            }
            if (!matches) continue;
            try {
                ExactAmount quantity = ExactAmount.of(ingredientId, KitchenUnitCatalog.canonicalId(item.unitId),
                        new BigDecimal(item.amountDecimal.trim().replace(',', '.')));
                quantity = quantity.convertTo(requested.unitId);
                available = available == null ? quantity : available.add(quantity);
            } catch (RuntimeException ignored) {
                // Unknown, qualitative, or incompatible stock is not enough to mark an item available.
            }
        }
        return available != null && available.compareQuantity(requested) >= 0 ? AVAILABLE : NEED_TO_BUY;
    }

    private static String messageFor(RuntimeException error) {
        return error.getMessage() == null || error.getMessage().trim().isEmpty()
                ? "Không thể tạo danh sách mua sắm. Danh sách cũ vẫn được giữ." : error.getMessage();
    }

    private static final class Aggregate {
        final String ingredientId;
        final String name;
        final String qualitative;
        final String category;
        ExactAmount amount;
        private Aggregate(String ingredientId, String name, ExactAmount amount, String qualitative, String category) {
            this.ingredientId = ingredientId;
            this.name = name;
            this.amount = amount;
            this.qualitative = qualitative;
            this.category = category;
        }
        static Aggregate quantitative(String id, String name, ExactAmount amount, String category) {
            return new Aggregate(id, name, amount, null, category);
        }
        static Aggregate qualitative(String id, String name, String note, String category) {
            return new Aggregate(id, name, null, note, category);
        }
    }

    public static final class CreateResult {
        public final boolean success;
        public final String message;
        CreateResult(boolean success, String message) { this.success = success; this.message = message; }
    }

    public List<ShoppingListItem> getItems() {
        ShoppingState state = shoppingState.getValue();
        return state == null ? Collections.emptyList() : state.items;
    }

    public void refreshItems() {
        ShoppingState old = shoppingState.getValue();
        shoppingState.setValue(new ShoppingState(old == null ? Collections.emptyList() : old.items, true, null));
        ioExecutor.execute(() -> {
            try {
                shoppingState.postValue(new ShoppingState(repository.getShoppingItems(), false, null));
            } catch (RuntimeException error) {
                ShoppingState current = shoppingState.getValue();
                shoppingState.postValue(new ShoppingState(current == null ? Collections.emptyList() : current.items,
                        false, error.getMessage()));
            }
        });
    }

    public static String initialStatusForPantry(String ingredientId, String name, String amount, String unitId,
                                         List<PantryIngredient> pantryItems, long nowMillis) {
        if (name == null || amount == null || unitId == null || unitId.trim().isEmpty()) return NEED_TO_BUY;
        final ExactAmount requested;
        String expectedName = normalizeIngredientName(name);
        String expectedUnit = KitchenUnitCatalog.canonicalId(unitId);
        String quantityIdentity = ingredientId == null || ingredientId.trim().isEmpty()
                ? expectedName : ingredientId;
        if (expectedName.isEmpty() || expectedUnit.startsWith("CUSTOM:")
                || !KitchenUnitCatalog.isKnownUnitId(expectedUnit)) return NEED_TO_BUY;
        try {
            BigDecimal requestedValue = new BigDecimal(amount.trim().replace(',', '.'));
            if (requestedValue.signum() <= 0) return NEED_TO_BUY;
            requested = ExactAmount.of(quantityIdentity, expectedUnit, requestedValue);
        } catch (NumberFormatException qualitativeAmount) {
            return NEED_TO_BUY;
        }
        ExactAmount available = null;
        for (PantryIngredient item : pantryItems) {
            if (item == null || item.amountDecimal == null || item.unitId == null) continue;
            if (ingredientId != null && !ingredientId.trim().isEmpty()) {
                if (!ingredientId.equals(item.ingredientId)) continue;
            } else if (!expectedName.equals(normalizeIngredientName(item.name))) {
                continue;
            }
            if ("EXPIRED".equals(PantryViewModel.expiryStateForDate(item.expiryDate, nowMillis))) continue;
            try {
                String pantryUnit = KitchenUnitCatalog.canonicalId(item.unitId);
                if (!KitchenUnitCatalog.isKnownUnitId(pantryUnit)) continue;
                BigDecimal pantryAmount = new BigDecimal(item.amountDecimal.trim().replace(',', '.'));
                if (pantryAmount.signum() <= 0) continue;
                ExactAmount quantity = ExactAmount.of(quantityIdentity, pantryUnit, pantryAmount)
                        .convertTo(expectedUnit);
                available = available == null ? quantity : available.add(quantity);
            } catch (RuntimeException invalidOrIncompatibleStock) {
                // Malformed/qualitative pantry amounts cannot establish that enough is available.
            }
        }
        return available != null && available.compareQuantity(requested) >= 0 ? AVAILABLE : NEED_TO_BUY;
    }

    private static String normalizeIngredientName(String value) {
        if (value == null) return "";
        String normalized = Normalizer.normalize(value.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replace('đ', 'd');
        return normalized.replaceAll("\\s+", " ");
    }

    public ShoppingListItem findItem(String id) {
        if (id == null) return null;
        for (ShoppingListItem item : getItems()) {
            if (item.id.equals(id)) return item;
        }
        return null;
    }

    public boolean saveItem(String id, String name, String amount, String unit, String category, String status) {
        if (name == null || name.trim().isEmpty() || amount == null || amount.trim().isEmpty()
                || unit == null || unit.trim().isEmpty() || !ShoppingCategoryCatalog.contains(category)) {
            saveResult.setValue(new SaveResult(false, null, "Vui lòng nhập tên, số lượng hợp lệ và đơn vị."));
            return false;
        }
        try {
            BigDecimal numericAmount = new BigDecimal(amount.trim().replace(',', '.'));
            if (numericAmount.signum() <= 0) {
                saveResult.setValue(new SaveResult(false, null, "Số lượng phải lớn hơn 0."));
                return false;
            }
            BigDecimal rounded = numericAmount.setScale(2, RoundingMode.HALF_UP);
            if (rounded.signum() <= 0) {
                saveResult.setValue(new SaveResult(false, null, "Số lượng phải lớn hơn 0."));
                return false;
            }
            amount = rounded.stripTrailingZeros().toPlainString();
        } catch (NumberFormatException qualitativeAmount) {
            // Text quantities such as “vừa đủ” stay qualitative and are never arithmetically combined.
        }
        ShoppingListItem current = id == null ? null : findItem(id);
        String resolvedStatus = status;
        if (current != null) resolvedStatus = current.status;
        if (resolvedStatus != null && !isValidStatus(resolvedStatus)) return false;
        saveResult.setValue(null);
        String finalAmount = amount;
        String finalStatus = resolvedStatus;
        ioExecutor.execute(() -> {
            try {
                String statusToSave = finalStatus;
                if (statusToSave == null) {
                    statusToSave = initialStatusForPantry(null, name, finalAmount, unit,
                            repository.getPantryItems(), System.currentTimeMillis());
                }
                repository.saveShoppingItem(id, name, finalAmount, unit, category, statusToSave);
                shoppingState.postValue(new ShoppingState(repository.getShoppingItems(), false, null));
                saveResult.postValue(new SaveResult(true, statusToSave, null));
            } catch (RuntimeException error) {
                saveResult.postValue(new SaveResult(false, null, error.getMessage()));
            }
        });
        return true;
    }

    public void setStatus(String id, String status) {
        if (id == null || !isValidStatus(status)) return;
        List<ShoppingListItem> previousItems = new ArrayList<>(getItems());
        updateItemsOptimistically(id, status, false);
        ioExecutor.execute(() -> {
            try {
                repository.setShoppingItemStatus(id, status);
                shoppingState.postValue(new ShoppingState(repository.getShoppingItems(), false, null));
            } catch (RuntimeException error) {
                shoppingState.postValue(new ShoppingState(previousItems, false, error.getMessage()));
            }
        });
    }

    public void deleteItem(String id) {
        if (id == null) return;
        List<ShoppingListItem> previousItems = new ArrayList<>(getItems());
        updateItemsOptimistically(id, null, true);
        ioExecutor.execute(() -> {
            try {
                repository.deleteShoppingItem(id);
                shoppingState.postValue(new ShoppingState(repository.getShoppingItems(), false, null));
            } catch (RuntimeException error) {
                shoppingState.postValue(new ShoppingState(previousItems, false, error.getMessage()));
            }
        });
    }

    public void clearItems() {
        List<ShoppingListItem> previousItems = new ArrayList<>(getItems());
        shoppingState.setValue(new ShoppingState(Collections.emptyList(), false, null));
        ioExecutor.execute(() -> {
            try {
                repository.clearShoppingItems();
                shoppingState.postValue(new ShoppingState(repository.getShoppingItems(), false, null));
            } catch (RuntimeException error) {
                shoppingState.postValue(new ShoppingState(previousItems, false, error.getMessage()));
            }
        });
    }

    private PlanUpdate checkForPlanChanges() {
        List<PlannedRecipe> currentPlan = repository.getMealPlanRecipes();
        String currentSnapshot = serializePlan(currentPlan);
        String previousSnapshot = repository.getShoppingPlanSnapshot();
        if (previousSnapshot.isEmpty()) {
            repository.saveShoppingPlanSnapshot(currentSnapshot);
            return null;
        }
        if (previousSnapshot.equals(currentSnapshot)) return null;

        List<PlanUpdateRow> changes = comparePlans(previousSnapshot, currentPlan);
        if (changes.isEmpty()) {
            repository.saveShoppingPlanSnapshot(currentSnapshot);
            return null;
        }
        return new PlanUpdate(currentSnapshot, changes, buildPlanChangeMessage(changes));
    }

    public void checkForPlanChangesAsync() {
        planUpdate.setValue(null);
        ioExecutor.execute(() -> {
            try {
                PlanUpdate update = checkForPlanChanges();
                planUpdate.postValue(update);
            } catch (RuntimeException error) {
                planUpdate.postValue(new PlanUpdate("", Collections.emptyList(), error.getMessage()));
            }
        });
    }

    public void acceptPlanUpdate(PlanUpdate update) {
        if (update != null) rebuildFromMealPlan(true);
    }

    public void clearPlanUpdate() { planUpdate.setValue(null); }
    public void clearSaveResult() { saveResult.setValue(null); }

    private void updateItemsOptimistically(String id, String status, boolean remove) {
        ShoppingState current = shoppingState.getValue();
        if (current == null) return;
        List<ShoppingListItem> updated = new ArrayList<>();
        for (ShoppingListItem item : current.items) {
            if (item.id.equals(id)) {
                if (!remove) updated.add(new ShoppingListItem(item.id, item.name, item.amount, item.unit,
                        status, item.category, item.ingredientId, item.unitId, item.amountNumerator,
                        item.amountDenominator, item.origin));
            } else updated.add(item);
        }
        shoppingState.setValue(new ShoppingState(updated, false, null));
    }

    public static final class ShoppingState {
        public final List<ShoppingListItem> items;
        public final boolean loading;
        public final String error;

        ShoppingState(List<ShoppingListItem> items, boolean loading, String error) {
            this.items = Collections.unmodifiableList(new ArrayList<>(items));
            this.loading = loading;
            this.error = error;
        }
    }

    public static final class SaveResult {
        public final boolean success;
        public final String status;
        public final String error;

        SaveResult(boolean success, String status, String error) {
            this.success = success;
            this.status = status;
            this.error = error;
        }
    }

    private String serializePlan(List<PlannedRecipe> plan) {
        JSONArray json = new JSONArray();
        List<PlannedRecipe> stableOrder = new ArrayList<>(plan);
        stableOrder.sort((left, right) -> left.recipe.id.compareTo(right.recipe.id));
        for (PlannedRecipe item : stableOrder) {
            JSONObject row = new JSONObject();
            try {
                row.put("recipeId", item.recipe.id);
                row.put("title", item.recipe.title);
                row.put("servings", item.servings);
                json.put(row);
            } catch (JSONException ignored) {
                return "[]";
            }
        }
        return json.toString();
    }

    private List<PlanUpdateRow> comparePlans(String previousSnapshot,
                                              List<PlannedRecipe> currentPlan) {
        Map<String, PlanUpdateRow> previousById = new LinkedHashMap<>();
        try {
            JSONArray previous = new JSONArray(previousSnapshot);
            for (int i = 0; i < previous.length(); i++) {
                JSONObject row = previous.getJSONObject(i);
                String id = row.optString("recipeId", "");
                if (!id.isEmpty()) previousById.put(id,
                        new PlanUpdateRow(id, row.optString("title", "Món ăn"), row.optInt("servings"), 0));
            }
        } catch (JSONException invalidSnapshot) {
            previousById.clear();
        }

        Map<String, PlanUpdateRow> currentById = new LinkedHashMap<>();
        for (PlannedRecipe item : currentPlan) {
            currentById.put(item.recipe.id,
                    new PlanUpdateRow(item.recipe.id, item.recipe.title, item.servings, item.servings));
        }
        List<PlanUpdateRow> changes = new ArrayList<>();
        for (PlanUpdateRow old : previousById.values()) {
            PlanUpdateRow current = currentById.get(old.recipeId);
            if (current == null) {
                changes.add(new PlanUpdateRow(old.recipeId, old.title, old.previousServings, 0));
            } else if (current.currentServings != old.previousServings) {
                changes.add(new PlanUpdateRow(old.recipeId, current.title, old.previousServings,
                        current.currentServings));
            }
        }
        for (PlanUpdateRow current : currentById.values()) {
            if (!previousById.containsKey(current.recipeId)) {
                changes.add(new PlanUpdateRow(current.recipeId, current.title, 0, current.currentServings));
            }
        }
        return changes;
    }

    private String buildPlanChangeMessage(List<PlanUpdateRow> changes) {
        if (changes.size() == 1) {
            PlanUpdateRow change = changes.get(0);
            if (change.previousServings > 0 && change.currentServings > 0) {
                return "Bạn đã đổi khẩu phần " + change.title + " từ " + change.previousServings +
                        " lên " + change.currentServings + " người.";
            }
            if (change.previousServings == 0) return "Bạn đã thêm " + change.title + " vào kế hoạch.";
            return "Bạn đã bỏ " + change.title + " khỏi kế hoạch.";
        }
        return "Kế hoạch Nấu hôm nay đã thay đổi " + changes.size() + " món.";
    }

    public static final class PlanUpdate {
        public final String currentSnapshot;
        public final List<PlanUpdateRow> changes;
        public final String message;
        public PlanUpdate(String currentSnapshot, List<PlanUpdateRow> changes, String message) {
            this.currentSnapshot = currentSnapshot;
            this.changes = changes;
            this.message = message;
        }
    }

    public static final class PlanUpdateRow {
        public final String recipeId;
        public final String title;
        public final int previousServings;
        public final int currentServings;
        public PlanUpdateRow(String recipeId, String title, int previousServings, int currentServings) {
            this.recipeId = recipeId;
            this.title = title;
            this.previousServings = previousServings;
            this.currentServings = currentServings;
        }
        public String servingChangeLabel() {
            if (previousServings == 0) return "Thêm · " + currentServings + " người";
            if (currentServings == 0) return "Đã bỏ · " + previousServings + " người";
            return previousServings + " người → " + currentServings + " người";
        }
    }

    private boolean isValidStatus(String status) {
        return NEED_TO_BUY.equals(status) || AVAILABLE.equals(status);
    }
}
