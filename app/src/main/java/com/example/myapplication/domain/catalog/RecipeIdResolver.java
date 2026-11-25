package com.example.myapplication.domain.catalog;

/** Explicit compatibility mapping for the single preview recipe linked to the published demo recipe. */
public final class RecipeIdResolver {
    public static final String PREVIEW_SOUR_FISH_SOUP = "sample-canh-chua-ca";
    public static final String CATALOG_SOUR_FISH_SOUP = "recipe-0001";

    private RecipeIdResolver() { }

    public static String canonicalId(String recipeId) {
        return PREVIEW_SOUR_FISH_SOUP.equals(recipeId) ? CATALOG_SOUR_FISH_SOUP : recipeId;
    }

    public static boolean sameRecipe(String left, String right) {
        return left != null && right != null && canonicalId(left).equals(canonicalId(right));
    }
}
