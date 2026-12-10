package com.example.myapplication.presentation.shopping;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.myapplication.data.local.database.PersonalDataDbHelper;
import com.example.myapplication.data.repository.LocalPersonalDataRepository;
import com.example.myapplication.domain.model.Ingredient;
import com.example.myapplication.domain.model.PlannedRecipe;
import com.example.myapplication.domain.model.Recipe;
import com.example.myapplication.domain.model.RecipeIngredient;
import com.example.myapplication.domain.model.ShoppingListItem;
import com.example.myapplication.domain.repository.RecipeCatalogRepository;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RunWith(AndroidJUnit4.class)
public final class ShoppingViewModelTest {
    @Test
    public void eitherRecipeIdUsesItsOwnServingsWhenPlannedAlone() {
        RecipeCatalogRepository catalog = catalog();
        ShoppingViewModel viewModel = new ShoppingViewModel(null, catalog, Runnable::run);
        List<PlannedRecipe> plan = aliasRows();

        assertQuantity(viewModel.calculateRecipeItems(Collections.singletonList(plan.get(0)),
                catalog.readCatalog(), Collections.emptyList(), 0L), "100", "200");
        assertQuantity(viewModel.calculateRecipeItems(Collections.singletonList(plan.get(1)),
                catalog.readCatalog(), Collections.emptyList(), 0L), "150", "300");
    }

    @Test
    public void duplicateAliasRowsReportFailureAndPreservePlanAndShoppingList() {
        Application app = ApplicationProvider.getApplicationContext();
        String name = "shopping-alias-" + UUID.randomUUID() + ".db";
        try (PersonalDataDbHelper database = new PersonalDataDbHelper(app, name)) {
            LocalPersonalDataRepository repository = new LocalPersonalDataRepository(app, database);
            List<PlannedRecipe> plan = aliasRows();
            repository.replaceMealPlanRecipes(plan);
            ShoppingListItem previous = new ShoppingListItem("existing-item", "Cá", "75", "g",
                    ShoppingViewModel.NEED_TO_BUY, "Thịt cá", "ingredient-fish", "G", "75", "1",
                    ShoppingListItem.ORIGIN_RECIPE);
            repository.replaceShoppingItemsFromMealPlan(Collections.singletonList(previous), "previous-plan");
            ShoppingViewModel viewModel = new ShoppingViewModel(repository, catalog(), Runnable::run);

            viewModel.createFromMealPlan();
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            ShoppingViewModel.CreateResult result = viewModel.createResult().getValue();
            assertNotNull(result);
            assertFalse(result.success);
            assertTrue(result.message.contains("trùng mã công thức cũ và mới"));
            List<PlannedRecipe> retainedPlan = repository.getMealPlanRecipes();
            assertEquals(2, retainedPlan.size());
            for (int index = 0; index < plan.size(); index++) {
                assertEquals(plan.get(index).recipe.id, retainedPlan.get(index).recipe.id);
                assertEquals(plan.get(index).servings, retainedPlan.get(index).servings);
            }
            List<ShoppingListItem> retainedItems = repository.getShoppingItems();
            assertEquals(1, retainedItems.size());
            assertEquals(previous.id, retainedItems.get(0).id);
            assertEquals(previous.amount, retainedItems.get(0).amount);
            assertEquals(previous.status, retainedItems.get(0).status);
            assertEquals("previous-plan", repository.getShoppingPlanSnapshot());
        } finally {
            app.deleteDatabase(name);
        }
    }

    private static RecipeCatalogRepository catalog() {
        Recipe catalogRecipe = recipeWithOneIngredient("recipe-0001", "100");
        Ingredient fish = new Ingredient("ingredient-fish", "Cá", null, Ingredient.Status.ACTIVE,
                Collections.emptyList());
        return new InMemoryCatalog(catalogRecipe, Collections.singletonMap(fish.ingredientId, fish));
    }

    private static List<PlannedRecipe> aliasRows() {
        return Arrays.asList(
                new PlannedRecipe(new Recipe("sample-canh-chua-ca", "Canh chua cá", "", "", ""), 2),
                new PlannedRecipe(new Recipe("recipe-0001", "Canh chua cá", "", "", ""), 3));
    }

    private static void assertQuantity(List<ShoppingListItem> items, String amount, String numerator) {
        assertEquals(1, items.size());
        assertEquals(amount, items.get(0).amount);
        assertEquals(numerator, items.get(0).amountNumerator);
        assertEquals("2", items.get(0).amountDenominator);
        assertEquals("G", items.get(0).unitId);
    }

    private static Recipe recipeWithOneIngredient(String recipeId, String amount) {
        RecipeIngredient line = new RecipeIngredient("line-1", recipeId, "ingredient-fish", amount, "G", null, 0);
        Recipe.Details details = new Recipe.Details("", "", 2,
                null, null, null, Recipe.PublicationStatus.PUBLISHED, null, null,
                Recipe.IngredientDataStatus.COMPLETE, Collections.emptyList(), Collections.emptyList(),
                Collections.emptyList(), "", Collections.singletonList(line), Collections.emptyList());
        return Recipe.fromCatalog(recipeId, "Canh chua cá", "", "Dễ", "Không giới hạn",
                Collections.emptyList(), Collections.singletonList("Cá"), details);
    }

    private static final class InMemoryCatalog implements RecipeCatalogRepository {
        private final Recipe recipe;
        private final Map<String, Ingredient> ingredients;

        InMemoryCatalog(Recipe recipe, Map<String, Ingredient> ingredients) {
            this.recipe = recipe;
            this.ingredients = ingredients;
        }

        @Override public Catalog readCatalog() {
            return new Catalog(1L, Collections.singletonList(recipe), Collections.emptyMap(),
                    Collections.emptyMap(), ingredients);
        }

        @Override public Lookup findById(String recipeId) {
            return recipe.id.equals(recipeId) ? Lookup.available(recipe) : Lookup.missing();
        }
    }
}
