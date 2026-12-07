package com.example.myapplication.presentation.shopping;

import static org.junit.Assert.assertEquals;

import androidx.test.ext.junit.runners.AndroidJUnit4;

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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

@RunWith(AndroidJUnit4.class)
public final class ShoppingViewModelTest {
    @Test
    public void legacyAndCanonicalPlanRowsBothContributeTheirOwnServings() {
        Recipe catalogRecipe = recipeWithOneIngredient("recipe-0001", "100");
        Ingredient fish = new Ingredient("ingredient-fish", "Cá", null, Ingredient.Status.ACTIVE,
                Collections.emptyList());
        Map<String, Ingredient> ingredients = Collections.singletonMap(fish.ingredientId, fish);
        RecipeCatalogRepository catalog = new InMemoryCatalog(catalogRecipe, ingredients);
        Executor direct = Runnable::run;
        ShoppingViewModel viewModel = new ShoppingViewModel(null, catalog, direct);

        List<PlannedRecipe> plan = Arrays.asList(
                new PlannedRecipe(new Recipe("sample-canh-chua-ca", "Canh chua cá", "", "", ""), 2),
                new PlannedRecipe(new Recipe("recipe-0001", "Canh chua cá", "", "", ""), 3));

        List<ShoppingListItem> items = viewModel.calculateRecipeItems(plan, catalog.readCatalog(),
                Collections.emptyList(), 0L);

        assertEquals(1, items.size());
        assertEquals("250", items.get(0).amount);
        assertEquals("500", items.get(0).amountNumerator);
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
