package com.example.myapplication.domain.model;


import com.example.myapplication.domain.model.*;
/** Local shopping item shown by the shopping feature. */
public final class ShoppingListItem {
    public final String id;
    public final String name;
    public final String amount;
    public final String unit;
    public final String status;
    public final String category;
    public final String ingredientId;
    public final String unitId;
    public final String amountNumerator;
    public final String amountDenominator;
    public final String origin;

    public static final String ORIGIN_MANUAL = "MANUAL";
    public static final String ORIGIN_RECIPE = "RECIPE";

    public ShoppingListItem(String id, String name, String amount, String unit, String status, String category) {
        this(id, name, amount, unit, status, category, null, null, null, null, ORIGIN_MANUAL);
    }

    public ShoppingListItem(String id, String name, String amount, String unit, String status, String category,
                            String ingredientId, String unitId, String amountNumerator,
                            String amountDenominator, String origin) {
        this.id = id;
        this.name = name;
        this.amount = amount;
        this.unit = unit;
        this.status = status;
        this.category = category;
        this.ingredientId = ingredientId;
        this.unitId = unitId;
        this.amountNumerator = amountNumerator;
        this.amountDenominator = amountDenominator;
        this.origin = origin == null ? ORIGIN_MANUAL : origin;
    }
}
