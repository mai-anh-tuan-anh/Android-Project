package com.example.myapplication;

import static org.junit.Assert.assertEquals;

import com.example.myapplication.domain.catalog.ShoppingCategoryCatalog;

import org.junit.Test;

import java.util.Collections;

public class ShoppingCategoryCatalogTest {
    @Test
    public void categorizesCurrentFirebaseIngredientNamesWithoutGroupMetadata() {
        assertEquals(ShoppingCategoryCatalog.MEAT_AND_FISH,
                ShoppingCategoryCatalog.inferForIngredient("Cá", Collections.emptyList()));
        assertEquals(ShoppingCategoryCatalog.VEGETABLES,
                ShoppingCategoryCatalog.inferForIngredient("Cà chua", Collections.emptyList()));
        assertEquals(ShoppingCategoryCatalog.SEASONINGS,
                ShoppingCategoryCatalog.inferForIngredient("Me", Collections.emptyList()));
        assertEquals(ShoppingCategoryCatalog.VEGETABLES,
                ShoppingCategoryCatalog.inferForIngredient("Rau thơm", Collections.emptyList()));
        assertEquals(ShoppingCategoryCatalog.OTHER,
                ShoppingCategoryCatalog.inferForIngredient("Nước", Collections.emptyList()));
    }

    @Test
    public void usesCatalogAliasesWhenCanonicalNameDoesNotIdentifyAnAisle() {
        assertEquals(ShoppingCategoryCatalog.VEGETABLES,
                ShoppingCategoryCatalog.inferForIngredient("Produce item",
                        Collections.singletonList("Cà chua")));
    }
}
