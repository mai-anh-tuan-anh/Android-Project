package com.example.myapplication.data.local.database;

import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.widget.EditText;
import android.widget.ImageView;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.lifecycle.MutableLiveData;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.espresso.NoMatchingViewException;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.myapplication.data.local.database.RecipeCatalogDbHelper.ApplyResult;
import com.example.myapplication.data.image.HostingImageSource;
import com.example.myapplication.data.image.HostingImageUrlResolver;
import com.example.myapplication.data.image.RecipeImageLoader;
import com.example.myapplication.data.remote.FirebaseCatalogRemoteDataSource;
import com.example.myapplication.data.remote.FirebaseCatalogRemoteDataSource.HttpStatusException;
import com.example.myapplication.data.repository.CatalogRefreshService;
import com.example.myapplication.data.repository.LocalRecipeCatalogRepository;
import com.example.myapplication.data.repository.LocalPersonalDataRepository;
import com.example.myapplication.di.AppContainer;
import com.example.myapplication.domain.model.CookingStep;
import com.example.myapplication.domain.model.PlannedRecipe;
import com.example.myapplication.domain.model.Recipe;
import com.example.myapplication.domain.model.RecipeIngredient;
import com.example.myapplication.domain.model.ShoppingListItem;
import com.example.myapplication.domain.repository.RecipeCatalogRepository.Catalog;
import com.example.myapplication.domain.repository.RecipeCatalogRepository.Lookup;
import com.example.myapplication.domain.usecase.ServingCalculator;
import com.example.myapplication.presentation.main.MainActivity;
import com.example.myapplication.testing.OfflineTestApplication;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.io.File;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.pressImeActionButton;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withContentDescription;
import static androidx.test.espresso.matcher.ViewMatchers.withHint;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.not;

/** Run the online method first, then the offline method with the same explicit smokeRunId. */
@RunWith(AndroidJUnit4.class)
public class CatalogLiveSmokeTest {
    private static final String RECIPE_ID = "recipe-0001";
    private static final String COVER_PATH = "recipes/recipe-0001/cover-v1.jpg";
    private static final String CHICKEN_ID = "sample-ga-chien-nuoc-mam";
    private static final String SOUP_ID = "preview-vn-canh-ca-chua-trung";
    private static final String CHICKEN_TITLE = "Gà chiên nước mắm";
    private static final String SOUP_TITLE = "Canh cà chua trứng";
    private static final Set<String> RELEASE_IDS = Set.of(RECIPE_ID, CHICKEN_ID, SOUP_ID,
            "preview-vn-thit-kho-trung", "preview-vn-rau-muong-xao-toi", "preview-vn-ca-kho-to",
            "preview-vn-canh-cai-nau-thit-bam", "preview-vn-com-chien-trung",
            "preview-vn-dau-hu-non-sot-nam", "preview-vn-bap-cai-xao-trung");
    private static final HostingImageUrlResolver IMAGES =
            new HostingImageUrlResolver(HostingImageUrlResolver.PRODUCTION_ORIGIN);
    private static final String MARKER_ID = "n2-06d-personal-marker";
    private static final String MARKER_NOTE = "Ghi chú kiểm thử N2-06D";
    private static final long TIMEOUT_SECONDS = 35;

    private Context context;
    private String catalogName;
    private String personalName;
    private ExecutorService io;

    @Before
    public void requireOptIn() {
        Bundle arguments = InstrumentationRegistry.getArguments();
        assumeTrue("Live Firebase smoke test requires -e liveCatalog true",
                "true".equals(arguments.getString("liveCatalog")));
        String runId = arguments.getString("smokeRunId", "");
        assertTrue("Provide a unique smokeRunId for both phases", runId.matches("[a-zA-Z0-9-]{1,48}"));
        context = ApplicationProvider.getApplicationContext();
        catalogName = "n2_06d_catalog_" + runId + ".db";
        personalName = "n2_06d_personal_" + runId + ".db";
        io = Executors.newSingleThreadExecutor();
    }

    @After
    public void stopWorker() throws InterruptedException {
        if (io != null) {
            io.shutdownNow();
            assertTrue("I/O worker did not stop", io.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        }
    }

    @Test
    public void downloadsPersistsAndRefreshesLiveCatalog() throws Exception {
        assertFalse(context.getDatabasePath(catalogName).exists());
        assertFalse(context.getDatabasePath(personalName).exists());
        boolean readyForOffline = false;
        try {
            seedPersonalData();
            byte[] personalBefore = personalBytes();
            try (RecipeCatalogDbHelper database = new RecipeCatalogDbHelper(context, catalogName)) {
                LocalRecipeCatalogRepository local = new LocalRecipeCatalogRepository(database);
                assertNull(local.readCatalog().revision);
                assertEquals(ApplyResult.APPLIED, refreshService(local).refresh().get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
                assertCatalog(local);
                passed("1 first download APPLIED");
            }

            try (RecipeCatalogDbHelper reopened = new RecipeCatalogDbHelper(context, catalogName)) {
                LocalRecipeCatalogRepository local = new LocalRecipeCatalogRepository(reopened);
                Recipe recipe = assertCatalog(local);
                passed("2 SQLite reopened");
                assertScaledServings(recipe);
                assertCatalog(local);
                passed("3 four servings and original amounts");
                assertCookingSteps(recipe.details.steps);
                passed("4 step order, links, timer metadata and images");
                assertEquals(ApplyResult.UNCHANGED, refreshService(local).refresh().get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
                assertCatalog(local);
                passed("5 second refresh UNCHANGED");
                assertReleaseImages(local, true);
            }

            assertArrayEquals(personalBefore, personalBytes());
            assertPersonalData();
            readyForOffline = true;
            passed("7 personal data unchanged after online refreshes");
        } finally {
            if (!readyForOffline) deleteTestDatabases();
        }
    }

    @Test
    public void keepsSnapshotWhenOffline() throws Exception {
        try {
            assertTrue("Run the online phase first with the same smokeRunId",
                    context.getDatabasePath(catalogName).exists());
            byte[] personalBefore = personalBytes();
            try (RecipeCatalogDbHelper database = new RecipeCatalogDbHelper(context, catalogName)) {
                LocalRecipeCatalogRepository local = new LocalRecipeCatalogRepository(database);
                assertCookingSteps(assertCatalog(local).details.steps);
                ExecutionException error = assertThrows(ExecutionException.class,
                        () -> refreshService(local).refresh().get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
                assertTrue("Expected a network error", error.getCause() instanceof IOException);
                assertFalse("Expected no HTTP response", error.getCause() instanceof HttpStatusException);
                assertCookingSteps(assertCatalog(local).details.steps);
                assertReleaseImages(local, false);
                passed("6 offline error " + error.getCause().getClass().getSimpleName() + ", snapshot retained");
            }
            assertArrayEquals(personalBefore, personalBytes());
            assertPersonalData();
            passed("7 personal data unchanged after offline refresh");
        } finally {
            deleteTestDatabases();
        }
    }

    @Test public void liveCatalogDrivesDiscoveryShoppingAndTwoMealsToJournal() throws Exception {
        OfflineTestApplication app = ApplicationProvider.getApplicationContext();
        String uiCatalog = "ui-" + catalogName;
        String uiPersonal = "ui-" + personalName;
        String settings = "ui-" + catalogName;
        try (RecipeCatalogDbHelper catalog = new RecipeCatalogDbHelper(app, uiCatalog);
             PersonalDataDbHelper personal = new PersonalDataDbHelper(app, uiPersonal)) {
            LocalRecipeCatalogRepository local = new LocalRecipeCatalogRepository(catalog);
            LocalPersonalDataRepository repository = new LocalPersonalDataRepository(app, personal);
            AppContainer graph = new AppContainer(app, new FirebaseCatalogRemoteDataSource(),
                    new HostingImageSource(IMAGES, RecipeImageLoader.RESPONSE_LIMIT_BYTES),
                    new File(app.getCacheDir(), settings), local, repository, new MutableLiveData<>(true), settings);
            app.injectContainer(graph);
            app.injectForegroundSync(graph.catalogSync);
            try {
                try (ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class)) {
                    assertNotNull(app.foregroundResult());
                    assertEquals(ApplyResult.APPLIED, app.foregroundResult().get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
                    assertCatalog(local);
                    openCategoryRecipe("Món canh", SOUP_TITLE, "650 ml");
                    String cover = local.findById(SOUP_ID).recipe.details.imagePath;
                    assertNotNull(graph.recipeImageLoader.load(cover, 360, 240)
                            .get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
                    awaitUi(() -> onView(withContentDescription("Ảnh " + SOUP_TITLE)).perform(scrollTo())
                            .check((view, error) -> {
                                if (error != null) throw error;
                                assertNotNull("Recipe cover drawable", ((ImageView) view).getDrawable());
                            }));
                    onView(withText("2 người")).perform(scrollTo(), click());
                    onView(withContentDescription("Tăng khẩu phần")).perform(click());
                    tap("Áp dụng khẩu phần");
                    visible("3 người");
                    visible("975 ml");
                    pressBack();
                    pressBack();
                    openCategoryRecipe("Món rau", "Đậu hũ non sốt nấm", "150 g");
                }

                try (ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class)) {
                    tap("Tìm công thức, nguyên liệu...");
                    onView(withHint("Tìm công thức, nguyên liệu...")).perform(replaceText(SOUP_TITLE),
                            pressImeActionButton(), closeSoftKeyboard());
                    awaitUi(() -> onView(allOf(withText(SOUP_TITLE), not(isAssignableFrom(EditText.class))))
                            .check(matches(isDisplayed())));
                }

                try (ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class)) {
                    tap("Nấu hôm nay");
                    tap("Chọn món");
                    addPlanRecipe(CHICKEN_TITLE, 4);
                    tap("＋     Thêm món khác");
                    addPlanRecipe(SOUP_TITLE, 2);
                    graph.ioExecutor.submit(() -> {}).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    List<PlannedRecipe> plan = repository.getMealPlanRecipes();
                    assertEquals(2, plan.size());
                    assertEquals(CHICKEN_ID, plan.get(0).recipe.id);
                    assertEquals(4, plan.get(0).servings);
                    assertEquals(SOUP_ID, plan.get(1).recipe.id);
                    assertEquals(2, plan.get(1).servings);
                    assertTrue(repository.getPantryItems().isEmpty());
                    tap("Tạo danh sách mua sắm");
                    awaitUi(() -> onView(withText("Nước mắm")).perform(scrollTo()).check(matches(isDisplayed())));
                    List<ShoppingListItem> fishSauce = repository.getShoppingItems().stream()
                            .filter(item -> "Nước mắm".equals(item.name)).collect(Collectors.toList());
                    assertEquals(1, fishSauce.size());
                    assertEquals("60", fishSauce.get(0).amount);
                    assertEquals("ML", fishSauce.get(0).unitId);
                    passed("UI plan shopping 60 ml fish sauce before pantry deduction");
                    assertTrue(repository.savePantryItem(null, "Nước mắm", "250", "ml", "Gia vị",
                            null, null, null));

                    tap("Nấu hôm nay");
                    tap("Bắt đầu nấu");
                    visible(CHICKEN_TITLE);
                    visible("4 người");
                    finishThreeSteps();
                    tap("Tiếp tục nấu");
                    visible(SOUP_TITLE);
                    visible("2 người");
                    finishThreeSteps();
                    assertTrue(repository.getCookingLogs(SOUP_ID).isEmpty());
                    tap("Ghi lại lần nấu");
                    tap("Lưu lần nấu");
                    visible("Nhật ký nấu");
                    assertEquals(1, repository.getCookingLogs(SOUP_ID).size());
                    assertEquals(2, repository.getCookingLogs(SOUP_ID).get(0).servings);
                    assertEquals(1, repository.getPantryItems().size());
                    assertEquals("250", repository.getPantryItems().get(0).amountDecimal);
                    passed("UI cooked 4 chicken servings then 2 soup servings and saved one journal by confirmation");
                }
            } finally {
                app.injectForegroundSync(null);
                app.injectContainer(null);
                graph.ioExecutor.shutdown();
                graph.ioExecutor.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
        } finally {
            app.deleteDatabase(uiCatalog);
            app.deleteDatabase(uiPersonal);
            app.deleteSharedPreferences(settings);
            deleteImageCache(settings);
        }
    }

    private static void openCategoryRecipe(String category, String title, String amount) {
        tap(category);
        // A second card with the same title would make this interaction ambiguous.
        onView(withText(title)).perform(scrollTo(), click());
        awaitUi(() -> onView(withText(amount)).perform(scrollTo()).check(matches(isDisplayed())));
    }

    private static void addPlanRecipe(String title, int servings) {
        awaitUi(() -> onView(withContentDescription("Chọn " + title)).perform(scrollTo(), click()));
        for (int i = 1; i < servings; i++) {
            onView(withContentDescription("Tăng khẩu phần món đã chọn")).perform(click());
        }
        tap("Thêm vào Nấu hôm nay");
    }

    private static void finishThreeSteps() {
        tap("Hoàn thành bước");
        tap("Hoàn thành bước");
        tap("Hoàn thành món");
    }

    private static void tap(String text) {
        visible(text);
        onView(withText(text)).perform(click());
    }

    private static void visible(String text) {
        awaitUi(() -> onView(withText(text)).check(matches(isDisplayed())));
    }

    private static void awaitUi(Runnable check) {
        long deadline = SystemClock.elapsedRealtime() + 7000;
        while (true) {
            try {
                check.run();
                return;
            } catch (NoMatchingViewException | AssertionError error) {
                if (SystemClock.elapsedRealtime() >= deadline) throw error;
                SystemClock.sleep(40);
            }
        }
    }

    private CatalogRefreshService refreshService(LocalRecipeCatalogRepository local) {
        return new CatalogRefreshService(new FirebaseCatalogRemoteDataSource(), local::applySnapshot, io);
    }

    private static Recipe assertCatalog(LocalRecipeCatalogRepository local) {
        Catalog catalog = local.readCatalog();
        assertEquals(Long.valueOf(2), catalog.revision);
        assertEquals(10, catalog.recipes.size());
        assertEquals(RELEASE_IDS, catalog.recipes.stream().map(recipe -> recipe.id).collect(Collectors.toSet()));
        assertEquals(27, catalog.ingredients.size());
        for (int i = 1; i <= 27; i++) {
            assertTrue(catalog.ingredients.containsKey(String.format(Locale.ROOT, "ing-%04d", i)));
        }
        assertTrue(catalog.removedRecipeIds.isEmpty());
        for (Recipe entry : catalog.recipes) {
            assertEquals(Recipe.PublicationStatus.PUBLISHED, entry.details.publicationStatus);
            assertEquals(Recipe.IngredientDataStatus.COMPLETE, entry.details.ingredientDataStatus);
            assertTrue(entry.id, entry.details.hasIngredientsForServingAdjustment());
        }
        Lookup lookup = local.findById(RECIPE_ID);
        assertEquals(Lookup.Status.AVAILABLE, lookup.status);
        Recipe recipe = lookup.recipe;
        assertEquals("Canh chua cá", recipe.title);
        assertEquals(2, recipe.details.baseServings);
        assertEquals(Recipe.PublicationStatus.PUBLISHED, recipe.details.publicationStatus);
        assertTrue(recipe.details.hasIngredientsForServingAdjustment());
        assertEquals(COVER_PATH, recipe.details.imagePath);
        assertEquals(4, recipe.details.steps.size());
        List<RecipeIngredient> lines = recipe.details.ingredientLines;
        assertEquals(5, lines.size());
        String[] amounts = {"300", "2", "20", null, null};
        String[] units = {"G", "QUA", "G", null, null};
        String[] notes = {null, null, null, "Vừa đủ", "Vừa đủ"};
        for (int index = 0; index < lines.size(); index++) {
            RecipeIngredient line = lines.get(index);
            assertEquals("line-0" + (index + 1), line.recipeIngredientId);
            assertEquals("ing-000" + (index + 1), line.ingredientId);
            assertEquals(amounts[index], line.amountDecimal);
            assertEquals(units[index], line.unitId);
            assertEquals(notes[index], line.qualitativeNote);
        }
        return recipe;
    }

    private void assertReleaseImages(LocalRecipeCatalogRepository local, boolean online) throws Exception {
        RecipeImageLoader.Source source = online ? new HostingImageSource(IMAGES, RecipeImageLoader.RESPONSE_LIMIT_BYTES)
                : uri -> { throw new IOException("Offline image unexpectedly requested network: " + uri); };
        RecipeImageLoader loader = new RecipeImageLoader(new File(context.getCacheDir(), catalogName), IMAGES,
                source, io, Runnable::run, RecipeImageLoader.DISK_LIMIT_BYTES, RecipeImageLoader.defaultMemoryLimit());
        for (String id : List.of(CHICKEN_ID, SOUP_ID)) {
            String path = local.findById(id).recipe.details.imagePath;
            assertNotNull(id, loader.load(path, 360, 240).get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        }
        passed(online ? "Hosting images downloaded and cached" : "Hosting images decoded from disk cache offline");
    }

    private static void assertScaledServings(Recipe recipe) {
        List<ServingCalculator.ScaledIngredient> ingredients = ServingCalculator.calculate(recipe, 4).ingredients;
        String[] expected = {"600 g", "4 quả", "40 g", "Vừa đủ", "Vừa đủ"};
        assertEquals(expected.length, ingredients.size());
        for (int index = 0; index < ingredients.size(); index++) {
            assertEquals(expected[index], ingredients.get(index)
                    .formatForDisplay(RoundingMode.HALF_UP, Locale.forLanguageTag("vi-VN")));
        }
    }

    private static void assertCookingSteps(List<CookingStep> steps) {
        List<List<String>> links = Arrays.asList(Arrays.asList("line-01"),
                Arrays.asList("line-02", "line-04"), Arrays.asList("line-01", "line-02", "line-03", "line-05"),
                Arrays.asList("line-04"));
        for (int index = 0; index < steps.size(); index++) {
            CookingStep step = steps.get(index);
            assertEquals("step-0" + (index + 1), step.stepId);
            assertEquals(index + 1, step.sortOrder);
            assertEquals(links.get(index), step.recipeIngredientIds);
            assertEquals(index == 1 ? Integer.valueOf(300) : null, step.durationSeconds);
            assertEquals(index >= 2 ? COVER_PATH : null, step.imagePath);
        }
    }

    private void seedPersonalData() {
        Recipe marker = new Recipe(MARKER_ID, "Món kiểm thử", "", "30 phút", "Dễ");
        try (PersonalDataDbHelper personal = new PersonalDataDbHelper(context, personalName)) {
            personal.saveNote(marker, MARKER_NOTE);
            personal.addFavorite(marker);
            personal.addMealPlanRecipe(marker, 3);
        }
    }

    private void assertPersonalData() {
        try (PersonalDataDbHelper personal = new PersonalDataDbHelper(context, personalName)) {
            assertEquals(MARKER_NOTE, personal.getNote(MARKER_ID));
            assertTrue(personal.isFavorite(MARKER_ID));
            PlannedRecipe marker = personal.getMealPlanRecipes().stream()
                    .filter(item -> MARKER_ID.equals(item.recipe.id)).findFirst().orElse(null);
            assertNotNull(marker);
            assertEquals(3, marker.servings);
        }
    }

    private byte[] personalBytes() throws IOException {
        return Files.readAllBytes(context.getDatabasePath(personalName).toPath());
    }

    private void deleteTestDatabases() {
        context.deleteDatabase(catalogName);
        context.deleteDatabase(personalName);
        deleteImageCache(catalogName);
    }

    private void deleteImageCache(String name) {
        File directory = new File(context.getCacheDir(), name);
        File[] files = directory.listFiles();
        if (files != null) for (File file : files) file.delete();
        directory.delete();
    }

    private static void passed(String step) {
        Log.i("CatalogLiveSmoke", "PASS " + step);
    }
}
