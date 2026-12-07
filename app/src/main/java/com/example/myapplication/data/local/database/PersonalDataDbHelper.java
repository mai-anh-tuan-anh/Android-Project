package com.example.myapplication.data.local.database;

import com.example.myapplication.domain.model.*;
import com.example.myapplication.domain.catalog.RecipeIdResolver;

import android.content.ContentValues;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.text.Normalizer;
import java.math.BigDecimal;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Local storage for personal recipes, meal plans, and shopping lists (modules 5–7). */
public final class PersonalDataDbHelper extends SQLiteOpenHelper {
    private static final String DB_NAME = "bep_nha_personal.db";
    private static final int DB_VERSION = 12;
    private static final long HISTORY_RETENTION_MS = 3L * 24 * 60 * 60 * 1000;
    private final boolean debugBuild;

    public PersonalDataDbHelper(Context context) {
        this(context, DB_NAME);
    }

    public PersonalDataDbHelper(Context context, String databaseName) {
        super(context, databaseName, null, DB_VERSION);
        debugBuild = (context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE Favorite (recipeId TEXT PRIMARY KEY, title TEXT NOT NULL, " +
                "imageRes TEXT NOT NULL, duration TEXT NOT NULL, difficulty TEXT NOT NULL, savedAt INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE Collection (collectionId INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "name TEXT NOT NULL, normalizedName TEXT NOT NULL UNIQUE)");
        db.execSQL("CREATE TABLE CollectionRecipe (collectionId INTEGER NOT NULL, recipeId TEXT NOT NULL, " +
                "title TEXT NOT NULL, imageRes TEXT NOT NULL, duration TEXT NOT NULL, difficulty TEXT NOT NULL, " +
                "PRIMARY KEY(collectionId, recipeId), FOREIGN KEY(collectionId) REFERENCES Collection(collectionId) ON DELETE CASCADE)");
        db.execSQL("CREATE TABLE RecipeNote (recipeId TEXT PRIMARY KEY, title TEXT NOT NULL, " +
                "imageRes TEXT NOT NULL, note TEXT NOT NULL, updatedAt INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE RecipeViewHistory (recipeId TEXT PRIMARY KEY, title TEXT NOT NULL, " +
                "imageRes TEXT NOT NULL, duration TEXT NOT NULL, difficulty TEXT NOT NULL, viewedAt INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE LocalMeta (key TEXT PRIMARY KEY, value TEXT NOT NULL)");
        createMealPlanTables(db);
        createShoppingTables(db);
        createOfflinePersonalFeatureTables(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        boolean shoppingItemsMissing = oldVersion >= 4 && !tableExists(db, "ShoppingListItem");
        boolean cookingLogsMissing = oldVersion >= 8 && !tableExists(db, "CookingLog");
        if (oldVersion < 2) createMealPlanTables(db);
        if (oldVersion < 3) migrateMealPlanServingRange(db);
        if (oldVersion < 4) createShoppingTables(db);
        else if (shoppingItemsMissing) ensureShoppingTables(db);
        if (oldVersion >= 4 && oldVersion < 5 && !shoppingItemsMissing
                && !columnExists(db, "ShoppingListItem", "category")) {
            db.execSQL("ALTER TABLE ShoppingListItem ADD COLUMN category TEXT NOT NULL DEFAULT 'Khác'");
        }
        if (oldVersion >= 4 && oldVersion < 6 && tableExists(db, "ShoppingList")
                && !columnExists(db, "ShoppingList", "planSnapshot")) {
            db.execSQL("ALTER TABLE ShoppingList ADD COLUMN planSnapshot TEXT NOT NULL DEFAULT ''");
        }
        if (oldVersion >= 4 && oldVersion < 7 && !shoppingItemsMissing) {
            migrateShoppingStatusesToTwoStates(db);
        }
        if (oldVersion < 8) createOfflinePersonalFeatureTables(db);
        if (oldVersion == 8) {
            db.execSQL("ALTER TABLE PantryItem ADD COLUMN stockStatus TEXT NOT NULL DEFAULT 'IN_STOCK'");
            db.execSQL("ALTER TABLE PantryItem ADD COLUMN purchaseDate TEXT");
        }
        if (oldVersion >= 8 && oldVersion < 10) migratePantryWithoutManualStockStatus(db);
        if (oldVersion >= 4 && oldVersion < 11 && !shoppingItemsMissing) {
            addColumnIfMissing(db, "ShoppingListItem", "unitId", "TEXT");
            addColumnIfMissing(db, "ShoppingListItem", "amountNumerator", "TEXT");
            addColumnIfMissing(db, "ShoppingListItem", "amountDenominator", "TEXT");
            addColumnIfMissing(db, "ShoppingListItem", "itemOrigin", "TEXT NOT NULL DEFAULT 'MANUAL'");
        }
        if (cookingLogsMissing) createCookingLogTable(db);
        if (oldVersion >= 8 && oldVersion < 12 && !cookingLogsMissing) {
            db.execSQL("ALTER TABLE CookingLog ADD COLUMN sourceSessionId TEXT");
            db.execSQL("CREATE UNIQUE INDEX CookingLog_source_session_idx ON CookingLog(sourceSessionId) " +
                    "WHERE sourceSessionId IS NOT NULL");
        }
    }

    private static void ensureShoppingTables(SQLiteDatabase db) {
        if (!tableExists(db, "ShoppingList")) {
            db.execSQL("CREATE TABLE ShoppingList (listId INTEGER PRIMARY KEY CHECK(listId=1), " +
                    "updatedAt INTEGER NOT NULL, planSnapshot TEXT NOT NULL DEFAULT '')");
            db.execSQL("INSERT OR IGNORE INTO ShoppingList(listId,updatedAt) VALUES(1,0)");
        }
        if (!tableExists(db, "ShoppingListItem")) {
            db.execSQL("CREATE TABLE ShoppingListItem (itemId TEXT PRIMARY KEY, listId INTEGER NOT NULL DEFAULT 1, " +
                    "ingredientId TEXT, name TEXT NOT NULL, amount TEXT NOT NULL, unit TEXT NOT NULL, " +
                    "unitId TEXT, amountNumerator TEXT, amountDenominator TEXT, " +
                    "itemOrigin TEXT NOT NULL DEFAULT 'MANUAL', category TEXT NOT NULL DEFAULT 'Khác', " +
                    "status TEXT NOT NULL CHECK(status IN ('NEED_TO_BUY','AVAILABLE')), " +
                    "position INTEGER NOT NULL, updatedAt INTEGER NOT NULL, " +
                    "FOREIGN KEY(listId) REFERENCES ShoppingList(listId) ON DELETE CASCADE)");
        }
    }

    private static boolean tableExists(SQLiteDatabase db, String tableName) {
        try (Cursor cursor = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?",
                new String[]{tableName})) {
            return cursor.moveToFirst();
        }
    }

    private static boolean columnExists(SQLiteDatabase db, String tableName, String columnName) {
        if (!tableExists(db, tableName)) return false;
        try (Cursor cursor = db.rawQuery("PRAGMA table_info(" + tableName + ")", null)) {
            while (cursor.moveToNext()) if (columnName.equals(cursor.getString(1))) return true;
        }
        return false;
    }

    private static void addColumnIfMissing(SQLiteDatabase db, String tableName, String columnName,
                                           String columnDefinition) {
        if (!columnExists(db, tableName, columnName)) {
            db.execSQL("ALTER TABLE " + tableName + " ADD COLUMN " + columnName + " " + columnDefinition);
        }
    }

    private static void createOfflinePersonalFeatureTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE PantryItem (itemId TEXT PRIMARY KEY, ingredientId TEXT, name TEXT NOT NULL, " +
                "amountDecimal TEXT, unitId TEXT, category TEXT NOT NULL DEFAULT 'Khác', expiryDate TEXT, " +
                "storageLocation TEXT NOT NULL DEFAULT '', purchaseDate TEXT, updatedAt INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX PantryItem_expiry_idx ON PantryItem(expiryDate)");
        createCookingLogTable(db);
    }

    private static void createCookingLogTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE CookingLog (logId TEXT PRIMARY KEY, recipeId TEXT NOT NULL, title TEXT NOT NULL, " +
                "imageRes TEXT NOT NULL, cookedAt INTEGER NOT NULL, servings INTEGER NOT NULL " +
                "CHECK(servings BETWEEN 1 AND 999), actualDurationMinutes INTEGER, rating INTEGER " +
                "CHECK(rating IS NULL OR rating BETWEEN 1 AND 5), adjustmentNote TEXT NOT NULL DEFAULT '', " +
                "photoLocalPath TEXT NOT NULL DEFAULT '', sourceSessionId TEXT UNIQUE, " +
                "createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX CookingLog_recipe_date_idx ON CookingLog(recipeId,cookedAt DESC)");
    }

    private static void migratePantryWithoutManualStockStatus(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE PantryItem_v10 (itemId TEXT PRIMARY KEY, ingredientId TEXT, name TEXT NOT NULL, " +
                "amountDecimal TEXT, unitId TEXT, category TEXT NOT NULL DEFAULT 'Khác', expiryDate TEXT, " +
                "storageLocation TEXT NOT NULL DEFAULT '', purchaseDate TEXT, updatedAt INTEGER NOT NULL)");
        db.execSQL("INSERT INTO PantryItem_v10(itemId,ingredientId,name,amountDecimal,unitId,category,expiryDate," +
                "storageLocation,purchaseDate,updatedAt) SELECT itemId,ingredientId,name,amountDecimal,unitId," +
                "category,expiryDate,storageLocation,purchaseDate,updatedAt FROM PantryItem");
        db.execSQL("DROP TABLE PantryItem");
        db.execSQL("ALTER TABLE PantryItem_v10 RENAME TO PantryItem");
        db.execSQL("CREATE INDEX PantryItem_expiry_idx ON PantryItem(expiryDate)");
    }

    private static void createShoppingTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE ShoppingList (listId INTEGER PRIMARY KEY CHECK(listId=1), " +
                "updatedAt INTEGER NOT NULL, planSnapshot TEXT NOT NULL DEFAULT '')");
        db.execSQL("INSERT OR IGNORE INTO ShoppingList(listId,updatedAt) VALUES(1,0)");
        db.execSQL("CREATE TABLE ShoppingListItem (itemId TEXT PRIMARY KEY, listId INTEGER NOT NULL DEFAULT 1, " +
                "ingredientId TEXT, name TEXT NOT NULL, amount TEXT NOT NULL, unit TEXT NOT NULL, " +
                "unitId TEXT, amountNumerator TEXT, amountDenominator TEXT, itemOrigin TEXT NOT NULL DEFAULT 'MANUAL', " +
                "category TEXT NOT NULL DEFAULT 'Khác', " +
                "status TEXT NOT NULL CHECK(status IN ('NEED_TO_BUY','AVAILABLE')), " +
                "position INTEGER NOT NULL, updatedAt INTEGER NOT NULL, " +
                "FOREIGN KEY(listId) REFERENCES ShoppingList(listId) ON DELETE CASCADE)");
    }

    private static void migrateShoppingStatusesToTwoStates(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE ShoppingListItem_v7 (itemId TEXT PRIMARY KEY, listId INTEGER NOT NULL DEFAULT 1, " +
                "ingredientId TEXT, name TEXT NOT NULL, amount TEXT NOT NULL, unit TEXT NOT NULL, " +
                "category TEXT NOT NULL DEFAULT 'Khác', " +
                "status TEXT NOT NULL CHECK(status IN ('NEED_TO_BUY','AVAILABLE')), " +
                "position INTEGER NOT NULL, updatedAt INTEGER NOT NULL, " +
                "FOREIGN KEY(listId) REFERENCES ShoppingList(listId) ON DELETE CASCADE)");
        db.execSQL("INSERT INTO ShoppingListItem_v7(itemId,listId,ingredientId,name,amount,unit,category,status,position,updatedAt) " +
                "SELECT itemId,listId,ingredientId,name,amount,unit,category, " +
                "CASE WHEN status='NEED_TO_BUY' THEN 'NEED_TO_BUY' ELSE 'AVAILABLE' END,position,updatedAt " +
                "FROM ShoppingListItem");
        db.execSQL("DROP TABLE ShoppingListItem");
        db.execSQL("ALTER TABLE ShoppingListItem_v7 RENAME TO ShoppingListItem");
    }

    private static void createMealPlanTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE MealPlan (planId INTEGER PRIMARY KEY CHECK(planId=1), title TEXT NOT NULL)");
        db.execSQL("INSERT OR IGNORE INTO MealPlan(planId,title) VALUES(1,'Bữa cơm nhà')");
        createMealPlanRecipeTable(db);
    }

    private static void createMealPlanRecipeTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE MealPlanRecipe (planId INTEGER NOT NULL DEFAULT 1, recipeId TEXT NOT NULL, " +
                "title TEXT NOT NULL, imageRes TEXT NOT NULL, duration TEXT NOT NULL, difficulty TEXT NOT NULL, " +
                "servings INTEGER NOT NULL CHECK(servings BETWEEN 1 AND 999), position INTEGER NOT NULL, " +
                "PRIMARY KEY(planId,recipeId), FOREIGN KEY(planId) REFERENCES MealPlan(planId) ON DELETE CASCADE)");
    }

    private static void migrateMealPlanServingRange(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE MealPlanRecipe RENAME TO MealPlanRecipe_v2");
        createMealPlanRecipeTable(db);
        db.execSQL("INSERT INTO MealPlanRecipe(planId,recipeId,title,imageRes,duration,difficulty,servings,position) " +
                "SELECT planId,recipeId,title,imageRes,duration,difficulty,servings,position FROM MealPlanRecipe_v2");
        db.execSQL("DROP TABLE MealPlanRecipe_v2");
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        db.setForeignKeyConstraintsEnabled(true);
    }

    public void seedDesignPreviewIfNeeded(List<Recipe> recipes) {
        if (!debugBuild) return;
        SQLiteDatabase db = getWritableDatabase();
        if (exists(db, "SELECT 1 FROM LocalMeta WHERE key='design_preview_seeded'")) return;
        db.beginTransaction();
        try {
            ContentValues value = new ContentValues();
            value.put("key", "design_preview_seeded");
            value.put("value", "1");
            db.insert("LocalMeta", null, value);
            // These local preview rows reproduce the illustrative content shown in screens 13–17.
            addFavorite(db, recipes.get(0));
            addFavorite(db, recipes.get(1));
            addFavorite(db, recipes.get(2));
            addFavorite(db, recipes.get(3));
            addHistory(db, recipes.get(3));
            addHistory(db, recipes.get(2));
            long family = addCollection(db, "Bữa cơm nhà");
            addCollectionRecipe(db, family, recipes.get(0));
            addCollectionRecipe(db, family, recipes.get(1));
            long quick = addCollection(db, "Món nhanh");
            addCollectionRecipe(db, quick, recipes.get(4));
            ContentValues note = noteValues(recipes.get(0));
            note.put("note", "Lần sau giảm một chút me và thêm rau thơm sau khi tắt bếp.");
            note.put("updatedAt", System.currentTimeMillis());
            db.insertWithOnConflict("RecipeNote", null, note, SQLiteDatabase.CONFLICT_REPLACE);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private boolean exists(SQLiteDatabase db, String sql) {
        try (Cursor cursor = db.rawQuery(sql, null)) { return cursor.moveToFirst(); }
    }

    private ContentValues recipeValues(Recipe recipe) {
        ContentValues value = new ContentValues();
        value.put("recipeId", recipe.id);
        value.put("title", recipe.title);
        value.put("imageRes", recipe.imageName);
        value.put("duration", recipe.duration);
        value.put("difficulty", recipe.difficulty);
        return value;
    }

    private void addFavorite(SQLiteDatabase db, Recipe recipe) {
        ContentValues value = recipeValues(recipe);
        value.put("savedAt", System.currentTimeMillis());
        db.insertWithOnConflict("Favorite", null, value, SQLiteDatabase.CONFLICT_IGNORE);
    }

    private void addHistory(SQLiteDatabase db, Recipe recipe) {
        ContentValues value = recipeValues(recipe);
        value.put("viewedAt", System.currentTimeMillis());
        db.insertWithOnConflict("RecipeViewHistory", null, value, SQLiteDatabase.CONFLICT_REPLACE);
    }

    private long addCollection(SQLiteDatabase db, String name) {
        ContentValues value = new ContentValues();
        value.put("name", name);
        value.put("normalizedName", normalizeName(name));
        return db.insertWithOnConflict("Collection", null, value, SQLiteDatabase.CONFLICT_IGNORE);
    }

    private void addCollectionRecipe(SQLiteDatabase db, long collectionId, Recipe recipe) {
        ContentValues value = recipeValues(recipe);
        value.put("collectionId", collectionId);
        db.insertWithOnConflict("CollectionRecipe", null, value, SQLiteDatabase.CONFLICT_IGNORE);
    }

    public void addFavorite(Recipe recipe) {
        if (recipe == null || recipe.id == null || recipe.id.trim().isEmpty() || isFavorite(recipe.id)) return;
        SQLiteDatabase db = getWritableDatabase();
        addFavorite(db, recipe);
    }

    public void removeFavorite(String recipeId) {
        if (recipeId == null) return;
        String[] ids = relatedRecipeIds(recipeId);
        SQLiteDatabase db = getWritableDatabase();
        if (ids.length == 2) db.delete("Favorite", "recipeId IN (?,?)", ids);
        else db.delete("Favorite", "recipeId=?", ids);
    }

    public boolean isFavorite(String recipeId) {
        if (recipeId == null) return false;
        String[] ids = relatedRecipeIds(recipeId);
        String selection = ids.length == 2 ? "recipeId IN (?,?)" : "recipeId=?";
        try (Cursor cursor = getReadableDatabase().rawQuery("SELECT 1 FROM Favorite WHERE " + selection, ids)) {
            return cursor.moveToFirst();
        }
    }

    public List<Recipe> getFavorites() {
        return readRecipes("SELECT recipeId,title,imageRes,duration,difficulty FROM Favorite ORDER BY savedAt ASC, rowid ASC");
    }

    public List<Recipe> getHistory() {
        deleteExpiredHistory(getWritableDatabase());
        LinkedHashMap<String, Recipe> latestByRecipe = new LinkedHashMap<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT recipeId,title,imageRes,duration,difficulty FROM RecipeViewHistory " +
                        "ORDER BY viewedAt DESC,rowid DESC", null)) {
            while (cursor.moveToNext()) {
                String recipeId = cursor.getString(0);
                String businessId = RecipeIdResolver.canonicalId(recipeId);
                latestByRecipe.putIfAbsent(businessId, new Recipe(recipeId, cursor.getString(1),
                        cursor.getString(2), cursor.getString(3), cursor.getString(4)));
                if (latestByRecipe.size() == 10) break;
            }
        }
        return new ArrayList<>(latestByRecipe.values());
    }

    private static void deleteExpiredHistory(SQLiteDatabase db) {
        long cutoff = System.currentTimeMillis() - HISTORY_RETENTION_MS;
        db.delete("RecipeViewHistory", "viewedAt<=?", new String[]{String.valueOf(cutoff)});
    }

    /** Keeps client-local recipe history for at most three days and ten recent IDs. */
    public void recordViewedRecipe(Recipe recipe) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            deleteExpiredHistory(db);
            ContentValues value = recipeValues(recipe);
            String existingId = findHistoryIdForSameRecipe(db, recipe.id);
            if (existingId != null) value.put("recipeId", existingId);
            value.put("viewedAt", System.currentTimeMillis());
            db.insertWithOnConflict("RecipeViewHistory", null, value, SQLiteDatabase.CONFLICT_REPLACE);
            pruneHistoryToTenRecipes(db);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static String[] relatedRecipeIds(String recipeId) {
        if (RecipeIdResolver.sameRecipe(recipeId, RecipeIdResolver.PREVIEW_SOUR_FISH_SOUP)) {
            return new String[]{RecipeIdResolver.PREVIEW_SOUR_FISH_SOUP,
                    RecipeIdResolver.CATALOG_SOUR_FISH_SOUP};
        }
        return new String[]{recipeId};
    }

    private static String findHistoryIdForSameRecipe(SQLiteDatabase db, String recipeId) {
        String[] ids = relatedRecipeIds(recipeId);
        String selection = ids.length == 2 ? "recipeId IN (?,?)" : "recipeId=?";
        try (Cursor cursor = db.rawQuery("SELECT recipeId FROM RecipeViewHistory WHERE " + selection
                + " ORDER BY viewedAt DESC,rowid DESC LIMIT 1", ids)) {
            return cursor.moveToFirst() ? cursor.getString(0) : null;
        }
    }

    private static void pruneHistoryToTenRecipes(SQLiteDatabase db) {
        Set<String> allowedBusinessIds = new HashSet<>();
        List<String> rowsToRemove = new ArrayList<>();
        try (Cursor cursor = db.rawQuery("SELECT recipeId FROM RecipeViewHistory " +
                "ORDER BY viewedAt DESC,rowid DESC", null)) {
            while (cursor.moveToNext()) {
                String id = cursor.getString(0);
                String businessId = RecipeIdResolver.canonicalId(id);
                if (allowedBusinessIds.contains(businessId)) continue;
                if (allowedBusinessIds.size() < 10) allowedBusinessIds.add(businessId);
                else rowsToRemove.add(id);
            }
        }
        for (String id : rowsToRemove) {
            db.delete("RecipeViewHistory", "recipeId=?", new String[]{id});
        }
    }

    public List<RecipeCollection> getCollections() {
        List<RecipeCollection> rows = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT c.collectionId,c.name,COUNT(r.recipeId) FROM Collection c " +
                        "LEFT JOIN CollectionRecipe r ON r.collectionId=c.collectionId " +
                        "GROUP BY c.collectionId ORDER BY c.collectionId", null)) {
            while (cursor.moveToNext()) rows.add(new RecipeCollection(cursor.getLong(0), cursor.getString(1), cursor.getInt(2)));
        }
        return rows;
    }

    public boolean deleteCollection(long collectionId) {
        return getWritableDatabase().delete("Collection", "collectionId=?",
                new String[]{String.valueOf(collectionId)}) > 0;
    }

    public List<Recipe> getCollectionRecipes(long collectionId) {
        return readRecipes("SELECT recipeId,title,imageRes,duration,difficulty FROM CollectionRecipe WHERE collectionId=" + collectionId + " ORDER BY rowid");
    }

    public boolean isCollectionNameAvailable(String name, Long collectionId) {
        String clean = normalizeCollectionDisplayName(name);
        if (clean.isEmpty()) return false;
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT collectionId FROM Collection WHERE normalizedName=?",
                new String[]{normalizeName(clean)})) {
            if (!cursor.moveToFirst()) return true;
            return collectionId != null && cursor.getLong(0) == collectionId;
        }
    }

    private List<Recipe> readRecipes(String sql) {
        List<Recipe> rows = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(sql, null)) {
            while (cursor.moveToNext()) rows.add(new Recipe(
                    cursor.getString(0), cursor.getString(1), cursor.getString(2), cursor.getString(3), cursor.getString(4)));
        }
        return rows;
    }

    public boolean saveCollection(String name, List<Recipe> selected, Long collectionId) {
        return saveCollectionAndGetId(name, selected, collectionId) != null;
    }

    public Long saveCollectionAndGetId(String name, List<Recipe> selected, Long collectionId) {
        String clean = normalizeCollectionDisplayName(name);
        if (clean.isEmpty()) return null;
        SQLiteDatabase db = getWritableDatabase();
        String normalized = normalizeName(clean);
        db.beginTransaction();
        try {
            Long duplicateId = null;
            try (Cursor cursor = db.rawQuery("SELECT collectionId FROM Collection WHERE normalizedName=?", new String[]{normalized})) {
                if (cursor.moveToFirst()) duplicateId = cursor.getLong(0);
            }
            if (duplicateId != null && (collectionId == null || duplicateId.longValue() != collectionId.longValue())) return null;

            if (collectionId == null) {
                ContentValues value = new ContentValues();
                value.put("name", clean);
                value.put("normalizedName", normalized);
                collectionId = db.insertOrThrow("Collection", null, value);
            } else {
                ContentValues value = new ContentValues();
                value.put("name", clean);
                value.put("normalizedName", normalized);
                db.update("Collection", value, "collectionId=?", new String[]{String.valueOf(collectionId)});
                db.delete("CollectionRecipe", "collectionId=?", new String[]{String.valueOf(collectionId)});
            }
            for (Recipe recipe : selected) addCollectionRecipe(db, collectionId, recipe);
            db.setTransactionSuccessful();
            return collectionId;
        } finally {
            db.endTransaction();
        }
    }

    public String getNote(String recipeId) {
        if (recipeId == null) return "";
        String exact = readNoteForId(recipeId);
        if (exact != null) return exact;
        if (!RecipeIdResolver.sameRecipe(recipeId, RecipeIdResolver.PREVIEW_SOUR_FISH_SOUP)) return "";
        for (String relatedId : relatedRecipeIds(recipeId)) {
            if (recipeId.equals(relatedId)) continue;
            String related = readNoteForId(relatedId);
            if (related != null) return related;
        }
        return "";
    }

    private String readNoteForId(String recipeId) {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT note FROM RecipeNote WHERE recipeId=?", new String[]{recipeId})) {
            return cursor.moveToFirst() ? cursor.getString(0) : null;
        }
    }

    public void saveNote(Recipe recipe, String note) {
        ContentValues value = noteValues(recipe);
        value.put("note", note);
        value.put("updatedAt", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("RecipeNote", null, value, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public List<PlannedRecipe> getMealPlanRecipes() {
        List<PlannedRecipe> rows = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT recipeId,title,imageRes,duration,difficulty,servings FROM MealPlanRecipe " +
                        "WHERE planId=1 ORDER BY position, rowid", null)) {
            while (cursor.moveToNext()) {
                Recipe recipe = new Recipe(
                        cursor.getString(0), cursor.getString(1), cursor.getString(2), cursor.getString(3), cursor.getString(4));
                rows.add(new PlannedRecipe(recipe, cursor.getInt(5)));
            }
        }
        return rows;
    }

    public void addMealPlanRecipe(Recipe recipe, int servings) {
        validateServings(servings);
        SQLiteDatabase db = getWritableDatabase();
        ContentValues value = recipeValues(recipe);
        value.put("planId", 1);
        value.put("servings", servings);
        value.put("position", getMealPlanRecipes().size());
        db.insertWithOnConflict("MealPlanRecipe", null, value, SQLiteDatabase.CONFLICT_IGNORE);
    }

    public void setMealPlanRecipeServings(String recipeId, int servings) {
        validateServings(servings);
        ContentValues value = new ContentValues();
        value.put("servings", servings);
        getWritableDatabase().update("MealPlanRecipe", value, "planId=1 AND recipeId=?", new String[]{recipeId});
    }

    public void removeMealPlanRecipe(String recipeId) {
        getWritableDatabase().delete("MealPlanRecipe", "planId=1 AND recipeId=?", new String[]{recipeId});
    }

    /** Replaces the current plan atomically so a failed save cannot leave a partial selection. */
    public void replaceMealPlanRecipes(List<PlannedRecipe> recipes) {
        if (recipes == null) throw new IllegalArgumentException("recipes cannot be null");
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("MealPlanRecipe", "planId=1", null);
            Set<String> recipeIds = new HashSet<>();
            int position = 0;
            for (PlannedRecipe planned : recipes) {
                if (planned == null || planned.recipe == null || planned.recipe.id == null
                        || planned.recipe.id.trim().isEmpty()) {
                    throw new IllegalArgumentException("recipe must have a stable ID");
                }
                validateServings(planned.servings);
                if (!recipeIds.add(planned.recipe.id)) {
                    throw new IllegalArgumentException("recipe IDs must be unique in a meal plan");
                }
                ContentValues value = recipeValues(planned.recipe);
                value.put("planId", 1);
                value.put("servings", planned.servings);
                value.put("position", position++);
                db.insertOrThrow("MealPlanRecipe", null, value);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public List<ShoppingListItem> getShoppingItems() {
        List<ShoppingListItem> items = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT itemId,name,amount,unit,status,category,ingredientId,unitId,amountNumerator,amountDenominator,itemOrigin " +
                        "FROM ShoppingListItem WHERE listId=1 ORDER BY position,rowid", null)) {
            while (cursor.moveToNext()) {
                items.add(new ShoppingListItem(cursor.getString(0), cursor.getString(1), cursor.getString(2),
                        cursor.getString(3), cursor.getString(4), cursor.getString(5), cursor.getString(6),
                        cursor.getString(7), cursor.getString(8), cursor.getString(9), cursor.getString(10)));
            }
        }
        return items;
    }

    public void saveShoppingItem(String itemId, String name, String amount, String unit, String category, String status) {
        if (name == null || name.trim().isEmpty() || amount == null || amount.trim().isEmpty()
                || unit == null || unit.trim().isEmpty() || category == null || category.trim().isEmpty()) {
            throw new IllegalArgumentException("shopping item fields cannot be empty");
        }
        if (!"NEED_TO_BUY".equals(status) && !"AVAILABLE".equals(status)) {
            throw new IllegalArgumentException("invalid shopping item status");
        }
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("itemId", itemId == null ? java.util.UUID.randomUUID().toString() : itemId);
        values.put("listId", 1);
        values.putNull("ingredientId");
        values.put("name", name.trim().replaceAll("\\s+", " "));
        values.put("amount", amount.trim());
        values.put("unit", unit.trim().replaceAll("\\s+", " "));
        values.put("category", category.trim());
        values.put("itemOrigin", ShoppingListItem.ORIGIN_MANUAL);
        values.put("status", status);
        values.put("updatedAt", System.currentTimeMillis());
        if (itemId == null) {
            try (Cursor cursor = db.rawQuery("SELECT COALESCE(MAX(position),-1)+1 FROM ShoppingListItem WHERE listId=1", null)) {
                values.put("position", cursor.moveToFirst() ? cursor.getInt(0) : 0);
            }
        }
        else {
            try (Cursor cursor = db.rawQuery("SELECT position FROM ShoppingListItem WHERE itemId=? AND listId=1",
                    new String[]{itemId})) {
                if (!cursor.moveToFirst()) return;
                values.put("position", cursor.getInt(0));
            }
        }
        db.insertWithOnConflict("ShoppingListItem", null, values, SQLiteDatabase.CONFLICT_REPLACE);
        updateShoppingListTimestamp(db);
    }

    private static void updateShoppingListTimestamp(SQLiteDatabase db) {
        ContentValues list = new ContentValues();
        list.put("updatedAt", System.currentTimeMillis());
        db.update("ShoppingList", list, "listId=1", null);
    }

    public void setShoppingItemStatus(String itemId, String status) {
        if (!"NEED_TO_BUY".equals(status) && !"AVAILABLE".equals(status)) {
            throw new IllegalArgumentException("invalid shopping item status");
        }
        ContentValues values = new ContentValues();
        values.put("status", status);
        values.put("updatedAt", System.currentTimeMillis());
        SQLiteDatabase db = getWritableDatabase();
        db.update("ShoppingListItem", values, "itemId=? AND listId=1", new String[]{itemId});
        updateShoppingListTimestamp(db);
    }

    public void deleteShoppingItem(String itemId) {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("ShoppingListItem", "itemId=? AND listId=1", new String[]{itemId});
        updateShoppingListTimestamp(db);
    }

    public void clearShoppingItems() {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("ShoppingListItem", "listId=1", null);
        updateShoppingListTimestamp(db);
    }

    public void replaceShoppingItemsFromMealPlan(List<ShoppingListItem> items, String planSnapshot) {
        replaceShoppingItemsFromMealPlan(items, planSnapshot, false);
    }

    public void replaceShoppingItemsFromMealPlan(List<ShoppingListItem> items, String planSnapshot,
                                                 boolean preserveManualItems) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("ShoppingListItem", preserveManualItems
                    ? "listId=1 AND itemOrigin='RECIPE'" : "listId=1", null);
            int position = 0;
            if (preserveManualItems) {
                try (Cursor cursor = db.rawQuery("SELECT COALESCE(MAX(position),-1)+1 FROM ShoppingListItem WHERE listId=1", null)) {
                    position = cursor.moveToFirst() ? cursor.getInt(0) : 0;
                }
            }
            for (ShoppingListItem item : items) {
                if (item.ingredientId == null || item.ingredientId.trim().isEmpty()
                        || (item.amountNumerator != null && (item.unitId == null || item.unitId.trim().isEmpty()))
                        || (item.amountNumerator != null && (item.amountDenominator == null
                        || item.amountDenominator.trim().isEmpty()))) {
                    throw new IllegalArgumentException("recipe shopping items need canonical ingredient and quantity IDs");
                }
                ContentValues values = new ContentValues();
                values.put("itemId", item.id);
                values.put("listId", 1);
                values.put("ingredientId", item.ingredientId);
                values.put("name", item.name);
                values.put("amount", item.amount);
                values.put("unit", item.unit);
                values.put("unitId", item.unitId);
                if (item.amountNumerator == null) values.putNull("amountNumerator");
                else values.put("amountNumerator", item.amountNumerator);
                if (item.amountDenominator == null) values.putNull("amountDenominator");
                else values.put("amountDenominator", item.amountDenominator);
                values.put("itemOrigin", ShoppingListItem.ORIGIN_RECIPE);
                values.put("category", item.category);
                values.put("status", item.status);
                values.put("position", position++);
                values.put("updatedAt", System.currentTimeMillis());
                db.insertOrThrow("ShoppingListItem", null, values);
            }
            ContentValues list = new ContentValues();
            list.put("updatedAt", System.currentTimeMillis());
            list.put("planSnapshot", planSnapshot == null ? "" : planSnapshot);
            db.update("ShoppingList", list, "listId=1", null);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public String getShoppingPlanSnapshot() {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT planSnapshot FROM ShoppingList WHERE listId=1", null)) {
            return cursor.moveToFirst() ? cursor.getString(0) : "";
        }
    }

    public void saveShoppingPlanSnapshot(String snapshot) {
        ContentValues values = new ContentValues();
        values.put("planSnapshot", snapshot == null ? "" : snapshot);
        values.put("updatedAt", System.currentTimeMillis());
        getWritableDatabase().update("ShoppingList", values, "listId=1", null);
    }

    public List<PantryIngredient> getPantryItems() {
        List<PantryIngredient> items = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT itemId,ingredientId,name,amountDecimal,unitId,category,expiryDate,storageLocation,purchaseDate,updatedAt " +
                        "FROM PantryItem ORDER BY CASE WHEN expiryDate IS NULL THEN 1 ELSE 0 END, " +
                        "expiryDate, name COLLATE NOCASE, rowid", null)) {
            while (cursor.moveToNext()) {
                items.add(new PantryIngredient(cursor.getString(0), cursor.getString(1), cursor.getString(2),
                        cursor.isNull(3) ? null : cursor.getString(3), cursor.getString(4), cursor.getString(5),
                        cursor.getString(6), cursor.getString(7), cursor.getString(8), cursor.getLong(9)));
            }
        }
        return items;
    }

    public PantryIngredient getPantryItem(String itemId) {
        if (itemId == null) return null;
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT itemId,ingredientId,name,amountDecimal,unitId,category,expiryDate,storageLocation,purchaseDate,updatedAt " +
                        "FROM PantryItem WHERE itemId=?", new String[]{itemId})) {
            if (!cursor.moveToFirst()) return null;
            return new PantryIngredient(cursor.getString(0), cursor.getString(1), cursor.getString(2),
                    cursor.isNull(3) ? null : cursor.getString(3), cursor.getString(4), cursor.getString(5),
                    cursor.getString(6), cursor.getString(7), cursor.getString(8), cursor.getLong(9));
        }
    }

    public boolean savePantryItem(String itemId, String name, String amount, String unitId,
                           String category, String expiryDate, String storageLocation, String purchaseDate) {
        String cleanName = cleanDisplayValue(name);
        if (cleanName.isEmpty() || category == null || category.trim().isEmpty()) return false;
        String cleanAmount = amount == null ? "" : amount.trim().replace(',', '.');
        String cleanUnit = unitId == null ? "" : unitId.trim();
        if (!cleanAmount.isEmpty()) {
            try {
                BigDecimal parsed = new BigDecimal(cleanAmount);
                if (parsed.signum() < 0 || cleanUnit.isEmpty()) return false;
                cleanAmount = parsed.stripTrailingZeros().toPlainString();
            } catch (NumberFormatException invalidAmount) {
                return false;
            }
        } else {
            cleanAmount = null;
            cleanUnit = "";
        }
        String cleanExpiry = expiryDate == null || expiryDate.trim().isEmpty() ? null : expiryDate.trim();
        if (cleanExpiry != null && !isValidIsoDate(cleanExpiry)) return false;
        String cleanPurchaseDate = purchaseDate == null || purchaseDate.trim().isEmpty() ? null : purchaseDate.trim();
        if (cleanPurchaseDate != null && !isValidIsoDate(cleanPurchaseDate)) return false;

        ContentValues values = new ContentValues();
        values.put("itemId", itemId == null ? java.util.UUID.randomUUID().toString() : itemId);
        values.putNull("ingredientId");
        values.put("name", cleanName);
        if (cleanAmount == null) values.putNull("amountDecimal"); else values.put("amountDecimal", cleanAmount);
        values.put("unitId", cleanUnit);
        values.put("category", category.trim());
        if (cleanExpiry == null) values.putNull("expiryDate"); else values.put("expiryDate", cleanExpiry);
        values.put("storageLocation", cleanDisplayValue(storageLocation));
        if (cleanPurchaseDate == null) values.putNull("purchaseDate"); else values.put("purchaseDate", cleanPurchaseDate);
        values.put("updatedAt", System.currentTimeMillis());
        SQLiteDatabase db = getWritableDatabase();
        if (itemId != null && getPantryItem(itemId) == null) return false;
        db.insertWithOnConflict("PantryItem", null, values, SQLiteDatabase.CONFLICT_REPLACE);
        return true;
    }

    public boolean deletePantryItem(String itemId) {
        return getWritableDatabase().delete("PantryItem", "itemId=?", new String[]{itemId}) > 0;
    }

    public int deleteAllPantryItems() {
        return getWritableDatabase().delete("PantryItem", null, null);
    }

    public List<CookingLogEntry> getCookingLogs(String recipeId) {
        List<CookingLogEntry> logs = new ArrayList<>();
        if (recipeId == null) return logs;
        boolean linkedRecipe = RecipeIdResolver.sameRecipe(recipeId,
                RecipeIdResolver.PREVIEW_SOUR_FISH_SOUP);
        String selection = linkedRecipe ? "recipeId IN (?,?)" : "recipeId=?";
        String[] args = linkedRecipe
                ? new String[]{RecipeIdResolver.PREVIEW_SOUR_FISH_SOUP,
                        RecipeIdResolver.CATALOG_SOUR_FISH_SOUP}
                : new String[]{recipeId};
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT logId,recipeId,title,imageRes,cookedAt,servings,actualDurationMinutes,rating," +
                        "adjustmentNote,photoLocalPath,createdAt,updatedAt,sourceSessionId FROM CookingLog WHERE " +
                        selection + " ORDER BY cookedAt DESC,createdAt DESC", args)) {
            while (cursor.moveToNext()) logs.add(readCookingLog(cursor));
        }
        return logs;
    }

    public List<CookingLogEntry> getAllCookingLogs() {
        List<CookingLogEntry> logs = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT logId,recipeId,title,imageRes,cookedAt,servings,actualDurationMinutes,rating," +
                        "adjustmentNote,photoLocalPath,createdAt,updatedAt,sourceSessionId FROM CookingLog " +
                        "ORDER BY cookedAt DESC,createdAt DESC", null)) {
            while (cursor.moveToNext()) logs.add(readCookingLog(cursor));
        }
        return logs;
    }

    public CookingLogEntry getCookingLog(String logId) {
        if (logId == null) return null;
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT logId,recipeId,title,imageRes,cookedAt,servings,actualDurationMinutes,rating," +
                        "adjustmentNote,photoLocalPath,createdAt,updatedAt,sourceSessionId FROM CookingLog WHERE logId=?",
                new String[]{logId})) {
            return cursor.moveToFirst() ? readCookingLog(cursor) : null;
        }
    }

    private CookingLogEntry readCookingLog(Cursor cursor) {
        return new CookingLogEntry(cursor.getString(0), cursor.getString(1), cursor.getString(2), cursor.getString(3),
                cursor.getLong(4), cursor.getInt(5), cursor.isNull(6) ? null : cursor.getInt(6),
                cursor.isNull(7) ? null : cursor.getInt(7), cursor.getString(8), cursor.getString(9),
                cursor.getLong(10), cursor.getLong(11), cursor.isNull(12) ? null : cursor.getString(12));
    }

    public boolean saveCookingLog(String logId, Recipe recipe, long cookedAt, int servings,
                           Integer actualDurationMinutes, Integer rating, String adjustmentNote, String photoLocalPath) {
        return saveCookingLog(logId, recipe, cookedAt, servings, actualDurationMinutes, rating,
                adjustmentNote, photoLocalPath, null);
    }

    public boolean saveCookingLog(String logId, Recipe recipe, long cookedAt, int servings,
                           Integer actualDurationMinutes, Integer rating, String adjustmentNote,
                           String photoLocalPath, String sourceSessionId) {
        if (recipe == null || recipe.id == null || recipe.id.trim().isEmpty()) return false;
        if (servings < 1 || servings > 999 || (actualDurationMinutes != null && actualDurationMinutes < 1)
                || (rating != null && (rating < 1 || rating > 5))) return false;
        String cleanSessionId = sourceSessionId == null || sourceSessionId.trim().isEmpty()
                ? null : sourceSessionId.trim();
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            if (cleanSessionId != null) {
                CookingLogEntry existingSessionLog = getCookingLogBySession(cleanSessionId);
                if (existingSessionLog != null) {
                    // Re-saving a completed session is idempotent; only the explicit edit flow updates it.
                    if (logId != null && !logId.equals(existingSessionLog.id)) return false;
                    db.setTransactionSuccessful();
                    return true;
                }
            }

            String id = logId == null ? java.util.UUID.randomUUID().toString() : logId;
            long now = System.currentTimeMillis();
            ContentValues values = new ContentValues();
            values.put("logId", id);
            values.put("recipeId", recipe.id);
            values.put("title", recipe.title);
            values.put("imageRes", recipe.imageName);
            values.put("cookedAt", cookedAt);
            values.put("servings", servings);
            if (actualDurationMinutes == null) values.putNull("actualDurationMinutes");
            else values.put("actualDurationMinutes", actualDurationMinutes);
            if (rating == null) values.putNull("rating"); else values.put("rating", rating);
            values.put("adjustmentNote", cleanDisplayValue(adjustmentNote));
            values.put("photoLocalPath", photoLocalPath == null ? "" : photoLocalPath);
            if (cleanSessionId != null) values.put("sourceSessionId", cleanSessionId);
            else if (logId == null) values.putNull("sourceSessionId");
            if (logId == null) values.put("createdAt", now);
            else {
                CookingLogEntry existing = getCookingLog(logId);
                if (existing == null) return false;
                values.put("createdAt", existing.createdAt);
                if (cleanSessionId == null && existing.sourceSessionId != null)
                    values.put("sourceSessionId", existing.sourceSessionId);
            }
            values.put("updatedAt", now);
            int conflict = logId == null && cleanSessionId != null
                    ? SQLiteDatabase.CONFLICT_IGNORE : SQLiteDatabase.CONFLICT_REPLACE;
            long inserted = db.insertWithOnConflict("CookingLog", null, values, conflict);
            if (inserted < 0) {
                // A concurrent writer may have inserted the unique session ID after our first lookup.
                boolean alreadySaved = cleanSessionId != null && getCookingLogBySession(cleanSessionId) != null;
                if (!alreadySaved) return false;
            }
            db.setTransactionSuccessful();
            return true;
        } catch (RuntimeException error) {
            return false;
        } finally {
            db.endTransaction();
        }
    }

    private CookingLogEntry getCookingLogBySession(String sessionId) {
        if (sessionId == null) return null;
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT logId,recipeId,title,imageRes,cookedAt,servings,actualDurationMinutes,rating," +
                        "adjustmentNote,photoLocalPath,createdAt,updatedAt,sourceSessionId " +
                        "FROM CookingLog WHERE sourceSessionId=?", new String[]{sessionId})) {
            return cursor.moveToFirst() ? readCookingLog(cursor) : null;
        }
    }

    public boolean deleteCookingLog(String logId) {
        return getWritableDatabase().delete("CookingLog", "logId=?", new String[]{logId}) > 0;
    }

    private static String cleanDisplayValue(String value) {
        return value == null ? "" : value.trim().replaceAll("\\s+", " ");
    }

    private static boolean isValidIsoDate(String value) {
        if (value == null || !value.matches("\\d{4}-\\d{2}-\\d{2}")) return false;
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT);
        format.setLenient(false);
        ParsePosition position = new ParsePosition(0);
        return format.parse(value, position) != null && position.getIndex() == value.length();
    }

    private static void validateServings(int servings) {
        if (servings < 1 || servings > 999) {
            throw new IllegalArgumentException("servings must be between 1 and 999");
        }
    }









    private ContentValues noteValues(Recipe recipe) {
        ContentValues value = new ContentValues();
        value.put("recipeId", recipe.id);
        value.put("title", recipe.title);
        value.put("imageRes", recipe.imageName);
        return value;
    }

    private static String normalizeName(String value) {
        String clean = value.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        String decomposed = Normalizer.normalize(clean, Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}+", "");
    }

    private static String normalizeCollectionDisplayName(String value) {
        if (value == null || value.isEmpty()) return "";
        StringBuilder normalized = new StringBuilder();
        boolean pendingSpace = false;
        for (int offset = 0; offset < value.length();) {
            int codePoint = value.codePointAt(offset);
            offset += Character.charCount(codePoint);
            if (Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)) {
                pendingSpace = normalized.length() > 0;
            } else {
                if (pendingSpace) normalized.append(' ');
                normalized.appendCodePoint(codePoint);
                pendingSpace = false;
            }
        }
        return normalized.toString();
    }


}
