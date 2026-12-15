package com.example.myapplication.presentation.shopping;

import android.os.ParcelFileDescriptor;

import androidx.lifecycle.MutableLiveData;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.myapplication.data.local.database.PersonalDataDbHelper;
import com.example.myapplication.data.local.database.RecipeCatalogDbHelper;
import com.example.myapplication.data.mapper.CatalogSnapshotMapper;
import com.example.myapplication.data.mapper.CatalogSnapshotMapper.Snapshot;
import com.example.myapplication.data.repository.LocalPersonalDataRepository;
import com.example.myapplication.data.repository.LocalRecipeCatalogRepository;
import com.example.myapplication.di.AppContainer;
import com.example.myapplication.domain.catalog.PreviewRecipeCatalog;
import com.example.myapplication.domain.catalog.RecipeIdResolver;
import com.example.myapplication.domain.model.CookingSession;
import com.example.myapplication.domain.model.PlannedRecipe;
import com.example.myapplication.domain.model.Recipe;
import com.example.myapplication.domain.model.ShoppingListItem;
import com.example.myapplication.domain.repository.RecipeCatalogRepository;
import com.example.myapplication.domain.usecase.ServingCalculator;
import com.example.myapplication.presentation.main.MainActivity;
import com.example.myapplication.testing.OfflineTestApplication;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

@RunWith(AndroidJUnit4.class)
public final class CatalogCandidateTest {
    private static final String CHICKEN = "sample-ga-chien-nuoc-mam";
    private static final String EGG_SOUP = "preview-vn-canh-ca-chua-trung";

    @Test public void candidateUsesCompletePreviewIdentitiesAndValidImagePaths() throws Exception {
        Snapshot snapshot = candidate();
        assertEquals(2L, snapshot.revision);
        assertEquals(10, snapshot.recipes.size());
        for (Recipe recipe : snapshot.recipes.values()) {
            assertEquals(Recipe.PublicationStatus.PUBLISHED, recipe.details.publicationStatus);
            assertTrue(recipe.id, recipe.details.hasIngredientsForServingAdjustment());
            assertTrue(recipe.id, recipe.details.imagePath != null);
            assertTrue(recipe.id, PreviewRecipeCatalog.designRecipes().stream()
                    .anyMatch(preview -> recipe.id.equals(RecipeIdResolver.canonicalId(preview.id))));
            for (int servings : new int[]{1, 2, 4, 6}) {
                assertEquals(recipe.details.ingredientLines.size(),
                        ServingCalculator.calculate(recipe, servings).ingredients.size());
                CookingSession session = CookingSession.start(recipe.id, recipe, servings, 1L);
                while (!session.isLastStep()) {
                    assertTimerMatchesStep(session);
                    session = session.next();
                }
                assertTimerMatchesStep(session);
                assertEquals(recipe.id, session.complete(2L).completion().recipeId);
            }
        }
    }

    @Test public void twoCandidateRecipesAggregateShoppingAndCompleteSeparateSessions() throws Exception {
        Snapshot snapshot = candidate();
        RecipeCatalogRepository repository = new RecipeCatalogRepository() {
            @Override public Catalog readCatalog() {
                return new Catalog(snapshot.revision, List.copyOf(snapshot.recipes.values()),
                        snapshot.categories, snapshot.diets, snapshot.ingredients, snapshot.removed.keySet());
            }

            @Override public Lookup findById(String id) {
                Recipe recipe = snapshot.recipes.get(id);
                return recipe == null ? Lookup.missing() : Lookup.available(recipe);
            }
        };
        List<PlannedRecipe> plan = List.of(new PlannedRecipe(snapshot.recipes.get(CHICKEN), 4),
                new PlannedRecipe(snapshot.recipes.get(EGG_SOUP), 2));
        List<ShoppingListItem> items = new ShoppingViewModel(null, repository, Runnable::run)
                .calculateRecipeItems(plan, repository.readCatalog(), List.of(), 0L);
        assertTrue(items.stream().noneMatch(item -> "Nước".equals(item.name)));
        assertEquals(1, items.stream().filter(item -> "Nước mắm".equals(item.name)).count());
        assertTrue(items.stream().anyMatch(item -> "Nước mắm".equals(item.name)
                && "60".equals(item.amount) && "ML".equals(item.unitId)));

        CookingSession.Completion first = cook(plan.get(0), "first");
        CookingSession.Completion second = cook(plan.get(1), "second");
        assertNotEquals(first.sessionId, second.sessionId);
        assertEquals(CHICKEN, first.recipeId);
        assertEquals(4, first.servings);
        assertEquals(EGG_SOUP, second.recipeId);
        assertEquals(2, second.servings);
    }

    @Test public void previewCategoriesContainOneCardPerRecipeAndOpenFullCatalogDetail() throws Exception {
        String json = candidateJson();
        OfflineTestApplication app = ApplicationProvider.getApplicationContext();
        String namespace = "candidate-categories-" + UUID.randomUUID();
        String catalogName = namespace + "-catalog.db";
        String personalName = namespace + "-personal.db";
        try (RecipeCatalogDbHelper catalog = new RecipeCatalogDbHelper(app, catalogName);
             PersonalDataDbHelper personal = new PersonalDataDbHelper(app, personalName)) {
            LocalRecipeCatalogRepository local = new LocalRecipeCatalogRepository(catalog);
            local.applySnapshot(json);
            AppContainer graph = new AppContainer(app,
                    () -> { throw new IOException("offline catalog fixture"); },
                    uri -> { throw new IOException("offline image fixture"); },
                    new File(app.getCacheDir(), namespace), local,
                    new LocalPersonalDataRepository(app, personal), new MutableLiveData<>(false), namespace);
            app.injectContainer(graph);
            try (ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class)) {
                graph.ioExecutor.submit(() -> {}).get(5, TimeUnit.SECONDS);
                onView(withText("Đang ngoại tuyến")).check(matches(isDisplayed()));
                onView(withText("Món canh")).perform(click());
                assertSingleCardOpensDetail(graph, "Canh cà chua trứng", "650 ml");
                assertSingleCardOpensDetail(graph, "Canh cải nấu thịt bằm", "120 g");
                pressBack();
                onView(withText("Món rau")).perform(click());
                assertSingleCardOpensDetail(graph, "Rau muống xào tỏi", "350 g");
                assertSingleCardOpensDetail(graph, "Bắp cải xào trứng", "300 g");
                assertSingleCardOpensDetail(graph, "Đậu hũ non sốt nấm", "150 g");
            } finally {
                app.injectContainer(null);
                graph.ioExecutor.shutdown();
                graph.ioExecutor.awaitTermination(5, TimeUnit.SECONDS);
            }
        } finally {
            app.deleteDatabase(catalogName);
            app.deleteDatabase(personalName);
            app.deleteSharedPreferences(namespace);
        }
    }

    private static void assertSingleCardOpensDetail(AppContainer graph, String title, String catalogAmount)
            throws Exception {
        // Espresso rejects an ambiguous title match, including a duplicate card off screen.
        onView(withText(title)).perform(scrollTo(), click());
        graph.ioExecutor.submit(() -> {}).get(5, TimeUnit.SECONDS);
        onView(withText("2 người")).check(matches(isDisplayed()));
        onView(withText(catalogAmount)).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Bắt đầu nấu")).check(matches(isDisplayed()));
        pressBack();
    }

    private static Snapshot candidate() throws Exception {
        return CatalogSnapshotMapper.parse(candidateJson());
    }

    private static String candidateJson() throws Exception {
        assumeTrue("Use -e catalogCandidate true after pushing the candidate snapshot",
                "true".equals(InstrumentationRegistry.getArguments().getString("catalogCandidate")));
        ParcelFileDescriptor file = InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .executeShellCommand("cat /data/local/tmp/n2-catalog-candidate.json");
        try (InputStream input = new ParcelFileDescriptor.AutoCloseInputStream(file);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static void assertTimerMatchesStep(CookingSession session) {
        Integer duration = session.currentStep().source.durationSeconds;
        if (duration != null) {
            assertEquals(duration.intValue(), session.timerInput().durationSeconds);
            assertEquals(session.currentStep().source.stepId, session.timerInput().stepId);
        }
    }

    private static CookingSession.Completion cook(PlannedRecipe planned, String sessionId) {
        CookingSession session = CookingSession.start(sessionId, planned.recipe, planned.servings, 1L);
        while (!session.isLastStep()) session = session.next();
        return session.complete(2L).completion();
    }
}
