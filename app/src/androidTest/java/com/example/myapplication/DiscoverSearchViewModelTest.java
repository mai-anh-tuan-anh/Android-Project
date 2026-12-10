package com.example.myapplication;


import com.example.myapplication.data.local.storage.SharedPreferencesSearchHistoryRepository;
import com.example.myapplication.domain.model.CookingStep;
import com.example.myapplication.domain.model.Ingredient;
import com.example.myapplication.domain.model.PantryIngredient;
import com.example.myapplication.domain.model.Recipe;
import com.example.myapplication.domain.model.RecipeIngredient;
import com.example.myapplication.presentation.discover.DiscoverSearchViewModel;
import android.app.Application;
import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class DiscoverSearchViewModelTest {

    private DiscoverSearchViewModel viewModel;
    private List<Recipe> sampleRecipes;

    @Before
    public void setUp() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Application app = (Application) context.getApplicationContext();
        viewModel = new DiscoverSearchViewModel(
                new SharedPreferencesSearchHistoryRepository(app), Runnable::run);
        viewModel.clearRecentSearches();
        viewModel.resetActiveFilter();
        viewModel.setSearchQuery("");

        sampleRecipes = Arrays.asList(
                new Recipe("sample-canh-chua-ca", "Canh chua cá", "recipe_canh_chua", "30 phút", "Dễ",
                        30, "Không giới hạn", Arrays.asList("Món Việt", "Món nhanh", "Dễ làm"),
                    Arrays.asList("Cá basa", "Cà chua", "Dứa", "Đậu bắp", "Giá đỗ"), 0L, true),
                new Recipe("sample-ga-chien-nuoc-mam", "Gà chiên nước mắm", "recipe_ga_chien", "25 phút", "Dễ",
                        25, "Không giới hạn", Arrays.asList("Món Việt", "Món Á", "Món nhanh"),
                    Arrays.asList("Thịt gà", "Nước mắm", "Tỏi", "Đường", "Hành khô"), 0L, true),
                new Recipe("sample-mi-y-sot-bo-bam", "Mì Ý sốt bò bằm", "recipe_mi_y", "35 phút", "Vừa",
                        35, "Không giới hạn", Arrays.asList("Món Âu", "Món nhanh"),
                    Arrays.asList("Mì Ý", "Thịt bò", "Cà chua", "Hành tây", "Tỏi"), 0L, true),
                new Recipe("sample-com-rang-dua-bo", "Cơm rang dưa bò", "recipe_com_rang", "20 phút", "Dễ",
                        20, "Không giới hạn", Arrays.asList("Món Việt", "Món Á", "Món nhanh", "Dễ làm"),
                    Arrays.asList("Cơm nguội", "Thịt bò", "Dưa chua", "Trứng gà", "Tỏi"), 0L, true),
                new Recipe("sample-salad-rau-cu", "Salad rau củ", "recipe_salad", "15 phút", "Dễ",
                        15, "Món chay", Arrays.asList("Món chay", "Món Âu", "Món nhanh", "Dễ làm", "Bữa sáng"),
                    Arrays.asList("Xà lách", "Cà chua", "Dưa chuột", "Sốt mè rang", "Bắp ngọt"), 0L, true)
        );
    }

    @Test
    public void vietnameseNormalizationStripsDiacritics() {
        assertEquals("pho bo", DiscoverSearchViewModel.normalize("Phở bò"));
        assertEquals("canh chua ca", DiscoverSearchViewModel.normalize("Canh chua cá"));
        assertEquals("mon chay", DiscoverSearchViewModel.normalize("Món chay"));
        assertEquals("thit ga", DiscoverSearchViewModel.normalize("Thịt gà"));
    }

    @Test
    public void searchByQueryMatchesTitleAndIngredientsWithoutDiacritics() {
        viewModel.setSearchQuery("bo");
        List<Recipe> results = viewModel.filterRecipes(sampleRecipes);
        assertEquals(2, results.size());

        viewModel.setSearchQuery("ca chua");
        results = viewModel.filterRecipes(sampleRecipes);
        assertEquals(3, results.size());
    }

    @Test
    public void filterByDurationAndDifficulty() {
        viewModel.beginFilterDraft();
        viewModel.setDraftDurationRange(30);
        viewModel.setDraftDifficulty("Dễ");
        viewModel.applyDraftFilter();

        List<Recipe> results = viewModel.filterRecipes(sampleRecipes);
        assertEquals(4, results.size());
    }

    @Test
    public void filterByVegetarianDiet() {
        viewModel.beginFilterDraft();
        viewModel.setDraftDiet("Món chay");
        viewModel.applyDraftFilter();

        List<Recipe> results = viewModel.filterRecipes(sampleRecipes);
        assertEquals(1, results.size());
        assertEquals("sample-salad-rau-cu", results.get(0).id);
    }

    @Test
    public void filterByIncludedAndExcludedIngredients() {
        viewModel.beginFilterDraft();
        viewModel.setDraftIncludeIngredient("Thịt bò");
        viewModel.setDraftExcludeIngredient("Dưa chua");
        viewModel.applyDraftFilter();

        List<Recipe> results = viewModel.filterRecipes(sampleRecipes);
        assertEquals(1, results.size());
        assertEquals("sample-mi-y-sot-bo-bam", results.get(0).id);
    }

    @Test
    public void recentSearchesManagement() {
        viewModel.submitSearch("Phở bò");
        viewModel.submitSearch("Bún chả");
        viewModel.submitSearch("Canh chua");

        List<String> recent = viewModel.getRecentSearches();
        assertEquals(3, recent.size());
        assertEquals("Canh chua", recent.get(0));
        assertEquals("Bún chả", recent.get(1));
        assertEquals("Phở bò", recent.get(2));

        viewModel.removeRecentSearch("Bún chả");
        assertEquals(2, viewModel.getRecentSearches().size());
        assertFalse(viewModel.getRecentSearches().contains("Bún chả"));
    }

    @Test
    public void activeFilterBadgesManagement() {
        viewModel.beginFilterDraft();
        viewModel.setDraftDurationRange(30);
        viewModel.setDraftDifficulty("Dễ");
        viewModel.setDraftDiet("Món chay");
        viewModel.setDraftIncludeIngredient("Cà chua");
        viewModel.setDraftExcludeIngredient("Tỏi");
        viewModel.applyDraftFilter();

        List<String> badges = viewModel.getActiveFilterBadges();
        assertEquals(5, badges.size());
        assertTrue(badges.contains("15–30 phút"));
        assertTrue(badges.contains("Dễ"));
        assertTrue(badges.contains("Món chay"));
        assertTrue(badges.contains("+Cà chua"));
        assertTrue(badges.contains("-Tỏi"));

        viewModel.removeFilterBadge("15–30 phút");
        assertNull(viewModel.getDurationRange());
        assertEquals(4, viewModel.getActiveFilterBadges().size());
    }

    @Test
    public void durationFiltersUseTheThreeSpecifiedRanges() {
        viewModel.beginFilterDraft();
        viewModel.setDraftDurationRange(15);
        viewModel.applyDraftFilter();
        assertEquals(0, viewModel.filterRecipes(sampleRecipes).size());

        viewModel.beginFilterDraft();
        viewModel.setDraftDurationRange(30);
        viewModel.applyDraftFilter();
        assertEquals(4, viewModel.filterRecipes(sampleRecipes).size());

        viewModel.beginFilterDraft();
        viewModel.setDraftDurationRange(-1);
        viewModel.applyDraftFilter();
        assertEquals(1, viewModel.filterRecipes(sampleRecipes).size());
    }

    @Test
    public void ingredientSuggestionsRequireAnOverlapAndRankByMissingCount() {
        viewModel.toggleCookingIngredient("Cà chua");
        viewModel.toggleCookingIngredient("Dứa");
        List<Recipe> results = viewModel.suggestRecipes(sampleRecipes);
        assertFalse(results.isEmpty());
        assertEquals("sample-canh-chua-ca", results.get(0).id);
        assertEquals(2, viewModel.availableIngredientCount(results.get(0)));
    }

    @Test
    public void completeRecipesRankAheadWhenAllTheirIngredientsAreSelected() {
        for (String ingredient : sampleRecipes.get(4).ingredients) {
            viewModel.toggleCookingIngredient(ingredient);
        }
        List<Recipe> results = viewModel.suggestRecipes(sampleRecipes);
        assertFalse(results.isEmpty());
        assertEquals("sample-salad-rau-cu", results.get(0).id);
        assertTrue(viewModel.missingIngredients(results.get(0)).isEmpty());
        assertEquals(viewModel.totalIngredientCount(results.get(0)),
                viewModel.availableIngredientCount(results.get(0)));
    }

    @Test
    public void pantrySelectionResolvesAliasesToIngredientIdsAndMatchesCatalogRecipeIds() {
        Map<String, Ingredient> ingredients = new LinkedHashMap<>();
        ingredients.put("ingredient-tomato", new Ingredient("ingredient-tomato", "Cà chua", "Rau củ",
                Ingredient.Status.ACTIVE, Collections.singletonList("cà chua bi")));
        ingredients.put("ingredient-fish", new Ingredient("ingredient-fish", "Cá basa", "Thịt / Hải sản",
                Ingredient.Status.ACTIVE, Collections.emptyList()));
        viewModel.setCookingIngredientCatalog(ingredients);

        PantryIngredient pantryItem = new PantryIngredient("pantry-1", null, " CA CHUA BI ", "2", "PCS",
                "Rau củ", null, null, null, 1L);
        PantryIngredient unknownItem = new PantryIngredient("pantry-2", null, "Rau lạ", null, null,
                "Khác", null, null, null, 2L);
        PantryIngredient itemWithId = new PantryIngredient("pantry-3", "ingredient-tomato", "Cá basa",
                "1", "PCS", "Rau củ", null, null, null, 3L);
        viewModel.updateCookingPantry(Arrays.asList(pantryItem, unknownItem, itemWithId));
        assertTrue(viewModel.isPantryIngredientSelectable(pantryItem));
        viewModel.togglePantryIngredient(pantryItem);
        assertTrue(viewModel.isPantryIngredientSelected(pantryItem));
        assertEquals(1, viewModel.selectedCookingIngredientCount());

        RecipeIngredient tomatoLine = new RecipeIngredient("line-tomato", "recipe-tomato", "ingredient-tomato",
                "1", "PCS", null, 0);
        Recipe.Details details = new Recipe.Details(null, null, 1, null, null, 10,
                Recipe.PublicationStatus.PUBLISHED, 1L, 1L, Recipe.IngredientDataStatus.COMPLETE,
                Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), null,
                Collections.singletonList(tomatoLine), Collections.<CookingStep>emptyList());
        Recipe catalogRecipe = Recipe.fromCatalog("recipe-tomato", "Món cà chua", "", "Dễ", null,
                Collections.emptyList(), Collections.singletonList("Cà chua"), details);

        assertEquals(Collections.singletonList(catalogRecipe), viewModel.suggestRecipes(
                Collections.singletonList(catalogRecipe)));
        assertEquals(1, viewModel.availableIngredientCount(catalogRecipe));
        assertTrue(viewModel.missingIngredients(catalogRecipe).isEmpty());

        viewModel.togglePantryIngredient(pantryItem);
        assertFalse(viewModel.isPantryIngredientSelected(pantryItem));
        assertEquals(Collections.singletonList("Cà chua"), viewModel.missingIngredients(catalogRecipe));

        assertTrue(viewModel.isPantryIngredientSelectable(itemWithId));
        viewModel.togglePantryIngredient(itemWithId);
        assertTrue(viewModel.isPantryIngredientSelected(itemWithId));
        assertEquals(Collections.singletonList(catalogRecipe), viewModel.suggestRecipes(
                Collections.singletonList(catalogRecipe)));
        assertTrue(viewModel.missingIngredients(catalogRecipe).isEmpty());
        viewModel.togglePantryIngredient(itemWithId);

        assertFalse(viewModel.isPantryIngredientSelectable(unknownItem));
        viewModel.togglePantryIngredient(unknownItem);
        assertFalse(viewModel.isPantryIngredientSelected(unknownItem));
        assertEquals(0, viewModel.selectedCookingIngredientCount());
        assertTrue(viewModel.suggestRecipes(Collections.singletonList(catalogRecipe)).isEmpty());
    }

    @Test
    public void oldRecentSearchesExpireAfterOneHour() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.getSharedPreferences("discover_search_prefs", Context.MODE_PRIVATE).edit()
                .putString("recent_searches", (System.currentTimeMillis() - 2L * 60L * 60L * 1000L)
                        + "\told query")
                .commit();
        DiscoverSearchViewModel restored = new DiscoverSearchViewModel(
                new SharedPreferencesSearchHistoryRepository(context.getApplicationContext()), Runnable::run);
        assertTrue(restored.getRecentSearches().isEmpty());
    }
}
