package com.example.myapplication.presentation.cooking;

import androidx.arch.core.executor.ArchTaskExecutor;
import androidx.arch.core.executor.TaskExecutor;

import com.example.myapplication.domain.model.CookingSession;
import com.example.myapplication.domain.model.CookingTimer;
import com.example.myapplication.domain.model.CookingStep;
import com.example.myapplication.domain.model.Recipe;
import com.example.myapplication.domain.model.RecipeIngredient;
import com.example.myapplication.domain.repository.RecipeCatalogRepository;
import com.example.myapplication.domain.repository.CookingSessionStore;
import com.example.myapplication.domain.repository.CookingSessionStore.Checkpoint;
import com.example.myapplication.domain.repository.RecipeCatalogRepository.Lookup;
import com.example.myapplication.presentation.cooking.CookingSessionViewModel.Failure;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.math.RoundingMode;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static org.junit.Assert.*;

public final class CookingSessionViewModelTest {
    private static final String RECIPE = "recipe-0001";
    private final FakeCatalog catalog = new FakeCatalog();
    private CookingSessionViewModel model;
    private long clock = 1000;
    private long elapsed = 4000;
    private int nextId;

    @Before public void setUp() {
        ArchTaskExecutor.getInstance().setDelegate(new TaskExecutor() {
            @Override public void executeOnDiskIO(Runnable work) { work.run(); }
            @Override public void postToMainThread(Runnable work) { work.run(); }
            @Override public boolean isMainThread() { return true; }
        });
        model = new CookingSessionViewModel(catalog, Runnable::run, Runnable::run,
                () -> clock, () -> "session-" + ++nextId, () -> elapsed);
    }

    @After public void tearDown() { ArchTaskExecutor.getInstance().setDelegate(null); }

    @Test public void restoresRemovedRecipeWithoutReadingCatalogOrReplayingCompletion() {
        catalog.lookup = Lookup.removed();
        CookingSession saved = CookingSession.start("saved-session", sample(), 4, 1000).next();
        CookingTimer finished = CookingTimer.ready(saved.timerInput()).startOrResume(1).refresh(300_001);
        MemoryStore store = new MemoryStore(new Checkpoint(3, saved, "sample-canh-chua-ca", "11", elapsed,
                singletonList(finished)));
        model = persistentModel(store);
        assertEquals(0, catalog.reads);
        assertTrue(model.state().getValue().offerResume);
        assertFalse(model.canStart());
        assertEquals("sample-canh-chua-ca", model.plannedRecipeId());
        model.start(RECIPE, 2);
        assertSame(saved, session());
        model.resume();
        assertEquals(CookingTimer.Status.FINISHED, model.currentTimer().status);
        assertNull(model.takeTimerCompletion());
        assertNull(model.takeTerminalEvent());
        model.next();
        model.next();
        model.complete();
        assertEquals("saved-session", session().completion().sessionId);
        assertEquals(CookingSession.Status.COMPLETED, model.takeTerminalEvent());
        model.complete();
        assertNull(model.takeTerminalEvent());
        model = persistentModel(store);
        assertNull(model.state().getValue());
        assertNull(model.takeTerminalEvent());
        assertTrue(model.canStart());
    }

    @Test public void cancelClearsTheCheckpointAndTimerTicksDoNotWrite() {
        MemoryStore store = new MemoryStore(null);
        model = persistentModel(store);
        startSample();
        model.next();
        model.startOrResumeTimer();
        long revision = store.record.revision;
        elapsed += 1000;
        assertTrue(model.refreshTimers());
        assertEquals(revision, store.record.revision);
        model.cancel();
        assertEquals(CookingSession.Status.CANCELED, model.takeTerminalEvent());
        assertNull(store.record.session);
        assertNull(persistentModel(store).state().getValue());
    }

    private CookingSessionViewModel persistentModel(CookingSessionStore store) {
        return new CookingSessionViewModel(catalog, Runnable::run, Runnable::run,
                () -> clock, () -> "new-session", () -> elapsed, store, () -> "11");
    }

    private static final class MemoryStore implements CookingSessionStore {
        Checkpoint record;
        MemoryStore(Checkpoint record) { this.record = record; }
        @Override public Checkpoint read(String boot, long now) { return record; }
        @Override public boolean save(Checkpoint checkpoint) {
            if (record != null && checkpoint.revision <= record.revision) return false;
            record = checkpoint;
            return true;
        }
    }

    @Test public void startsWithExactRecipeAndServingsAndCalculatesIngredientsOnce() {
        Recipe recipe = sample();
        catalog.lookup = Lookup.available(recipe);
        model.start(RECIPE, 4);

        CookingSession.Snapshot snapshot = session().snapshot;
        assertEquals("session-1", snapshot.sessionId);
        assertEquals(RECIPE, snapshot.recipeId);
        assertEquals("Canh chua cá", snapshot.recipeTitle);
        assertEquals(4, snapshot.servings);
        assertEquals(1000L, snapshot.startedAtMillis);
        assertEquals(4, snapshot.steps.size());
        assertEquals("600 g", display(snapshot.ingredients.get(0)));
        assertEquals("4 quả", display(snapshot.ingredients.get(1)));
        assertEquals("40 g", display(snapshot.ingredients.get(2)));
        assertEquals("Vừa đủ", display(snapshot.ingredients.get(3)));
        assertEquals("Vừa đủ", display(snapshot.ingredients.get(4)));
        assertEquals("300", recipe.details.ingredientLines.get(0).amountDecimal);
        assertEquals(1, catalog.reads);
        assertThrows(UnsupportedOperationException.class, () -> snapshot.steps.clear());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.ingredients.clear());
    }

    @Test public void removedMissingAndUnavailableStepsNeverCreateAPreviewSession() {
        catalog.lookup = Lookup.removed();
        assertStartFailure(RECIPE, 4, Failure.REMOVED);
        catalog.lookup = Lookup.missing();
        assertStartFailure(RECIPE, 4, Failure.MISSING);
        catalog.lookup = Lookup.available(sample());
        assertStartFailure("different-id", 4, Failure.MISSING);
        catalog.lookup = Lookup.available(new Recipe(RECIPE, "Món chưa có bước", "", "", ""));
        assertStartFailure(RECIPE, 2, Failure.NO_STEPS);
        catalog.lookup = Lookup.available(recipe(Recipe.IngredientDataStatus.COMPLETE, emptyList(), emptyList()));
        assertStartFailure(RECIPE, 2, Failure.NO_STEPS);
        assertEquals(0, nextId);
    }

    @Test public void databaseErrorAndInvalidServingsHaveDistinctFailures() {
        assertStartFailure(RECIPE, 0, Failure.INVALID_SERVINGS);
        assertStartFailure(RECIPE, 1000, Failure.INVALID_SERVINGS);
        assertEquals(0, catalog.reads);
        catalog.error = true;
        assertStartFailure(RECIPE, 2, Failure.CATALOG_ERROR);
    }

    @Test public void stepBoundsAndProgressAreIndependentOfReviewingPreviousSteps() {
        startSample();
        CookingSession first = session();
        model.previous();
        model.complete();
        assertSame(first, session());
        model.next();
        assertEquals("step-02", session().currentStep().source.stepId);
        assertEquals(1, session().completedSteps);
        CookingSession.TimerInput timer = session().timerInput();
        assertNotNull(timer);
        assertEquals(first.snapshot.sessionId, timer.sessionId);
        assertEquals("step-02", timer.stepId);
        assertEquals(300, timer.durationSeconds);
        model.previous();
        assertEquals(0, session().stepIndex);
        assertEquals(1, session().completedSteps);
        model.next();
        assertEquals(1, session().completedSteps);
        model.next();
        model.next();
        CookingSession last = session();
        model.next();
        assertSame(last, session());
        assertEquals("step-04", last.currentStep().source.stepId);
        assertEquals(3, last.completedSteps);
        assertSame(first.snapshot, last.snapshot);
    }

    @Test public void pauseResumeCompleteAndCancelAreBoundedAndTerminal() {
        startSample();
        model.next();
        model.pause();
        CookingSession paused = session();
        assertEquals(CookingSession.Status.PAUSED, paused.status);
        assertNull(paused.timerInput());
        model.next();
        model.complete();
        assertSame(paused, session());
        model.resume();
        assertEquals(1, session().stepIndex);
        model.next();
        model.next();
        clock = 1400L;
        model.complete();
        CookingSession done = session();
        assertEquals(CookingSession.Status.COMPLETED, done.status);
        assertEquals(4, done.completedSteps);
        CookingSession.Completion result = done.completion();
        assertNotNull(result);
        assertEquals(done.snapshot.sessionId, result.sessionId);
        assertEquals(RECIPE, result.recipeId);
        assertEquals(4, result.servings);
        assertEquals(1000L, result.startedAtMillis);
        assertEquals(1400L, result.endedAtMillis);
        model.complete();
        model.cancel();
        model.previous();
        assertSame(done, session());

        model.leave();
        startSample();
        model.pause();
        model.cancel();
        CookingSession canceled = session();
        assertEquals(CookingSession.Status.CANCELED, canceled.status);
        assertNull(canceled.completion());
        model.resume();
        model.complete();
        model.cancel();
        assertSame(canceled, session());
        assertNotEquals(done.snapshot.sessionId, canceled.snapshot.sessionId);
    }

    @Test public void aRemovalOrReplacementCannotChangeTheCurrentSnapshot() {
        startSample();
        CookingSession.Snapshot initial = session().snapshot;
        catalog.lookup = Lookup.available(recipe(Recipe.IngredientDataStatus.INCOMPLETE, emptyList(),
                singletonList(step("new-step", 0, null))));
        model.next();
        catalog.lookup = Lookup.removed();
        model.next();
        model.start(RECIPE, 2);
        assertEquals(1, catalog.reads);
        assertSame(initial, session().snapshot);
        assertEquals(4, session().snapshot.servings);
        assertEquals("40 g", display(session().currentStep().ingredients.get(2)));
        model.leave();
        assertStartFailure(RECIPE, 4, Failure.REMOVED);
    }

    @Test public void incompleteIngredientsOnlyUseTheKnownLinksAtBaseServings() {
        List<RecipeIngredient> lines = singletonList(line("fish", "300", null, null, 0));
        List<CookingStep> steps = singletonList(step("only", 0, null, "fish", "missing-line"));
        catalog.lookup = Lookup.available(recipe(Recipe.IngredientDataStatus.INCOMPLETE, lines, steps));
        assertStartFailure(RECIPE, 4, Failure.INVALID_SERVINGS);
        model.start(RECIPE, 2);
        assertEquals(1, session().currentStep().ingredients.size());
        assertEquals("fish", session().currentStep().ingredients.get(0).source.recipeIngredientId);
        assertNull(session().currentStep().ingredients.get(0).amount);
    }

    @Test public void leavingWhileLoadingIgnoresTheLateResultAndAllowsAnotherStart() {
        ArrayDeque<Runnable> queued = new ArrayDeque<>();
        catalog.lookup = Lookup.available(sample());
        model = new CookingSessionViewModel(catalog, queued::add, Runnable::run, () -> clock,
                () -> "session-" + ++nextId, () -> elapsed);
        model.start(RECIPE, 2);
        model.start(RECIPE, 3);
        assertEquals(1, queued.size());
        model.leave();
        model.start(RECIPE, 4);
        queued.remove().run();
        assertNull(model.state().getValue().session);
        queued.remove().run();
        assertEquals(4, session().snapshot.servings);
    }

    @Test public void timerStartsFromTheStepDurationAndUsesElapsedDeadline() {
        startSample();
        model.startOrResumeTimer();
        assertNull(model.currentTimer());
        assertTrue(model.timerSnapshots().isEmpty());
        model.next();
        CookingTimer ready = model.currentTimer();
        assertEquals(CookingTimer.Status.READY, ready.status);
        assertEquals("session-1", ready.sessionId);
        assertEquals("step-02", ready.stepId);
        assertEquals(300_000L, model.remainingMillis(ready));
        model.startOrResumeTimer();
        CookingTimer running = model.currentTimer();
        assertEquals(304_000L, running.deadlineElapsedMillis);
        clock += 8_000_000L;
        elapsed += 23_545L;
        assertTrue(model.refreshTimers());
        assertEquals(276_455L, model.remainingMillis(model.currentTimer()));
        assertSame(running, model.currentTimer());
    }

    @Test public void pauseFreezesExactRemainingTimeAndResumeAndResetAreExplicit() {
        startSample();
        model.next();
        model.startOrResumeTimer();
        elapsed += 1299;
        model.pauseTimer();
        CookingTimer paused = model.currentTimer();
        assertEquals(CookingTimer.Status.PAUSED, paused.status);
        assertEquals(298_701L, paused.fixedRemainingMillis);
        elapsed += 22_000;
        assertEquals(298_701L, model.remainingMillis(model.currentTimer()));
        model.startOrResumeTimer();
        assertEquals(elapsed + 298_701L, model.currentTimer().deadlineElapsedMillis);
        model.resetTimer();
        assertEquals(CookingTimer.Status.READY, model.currentTimer().status);
        assertEquals(300_000L, model.remainingMillis(model.currentTimer()));
    }

    @Test public void resetDiscardsExpiryFromTheRunBeingReset() {
        startSample();
        model.next();
        model.startOrResumeTimer();
        elapsed += 300_000;
        model.resetTimer();
        assertEquals(CookingTimer.Status.READY, model.currentTimer().status);
        assertEquals(300_000L, model.remainingMillis(model.currentTimer()));
        assertFalse(model.refreshTimers());
        assertNull(model.takeTimerCompletion());

        model.startOrResumeTimer();
        elapsed += 300_000;
        model.refreshTimers();
        model.resetTimer();
        assertNull(model.takeTimerCompletion());
        assertEquals(CookingTimer.Status.READY, model.currentTimer().status);
    }

    @Test public void lateForegroundTickFinishesOnceWithoutChangingStepOrGoingNegative() {
        startSample();
        model.next();
        model.startOrResumeTimer();
        elapsed += 340_000;
        assertEquals(0, model.remainingMillis(model.currentTimer()));
        assertFalse(model.refreshTimers());
        CookingTimer finished = model.currentTimer();
        assertEquals(CookingTimer.Status.FINISHED, finished.status);
        assertSame(finished, model.takeTimerCompletion());
        model.pauseTimer();
        model.startOrResumeTimer();
        assertFalse(model.refreshTimers());
        assertSame(finished, model.currentTimer());
        assertNull(model.takeTimerCompletion());
        assertEquals(1, session().stepIndex);
        model.resetTimer();
        model.startOrResumeTimer();
        elapsed += 300_000;
        assertFalse(model.refreshTimers());
        assertNotNull(model.takeTimerCompletion());
        assertNull(model.takeTimerCompletion());
    }

    @Test public void switchingStepsPreservesTimersAndOnlyOneCanRun() {
        catalog.lookup = Lookup.available(recipe(Recipe.IngredientDataStatus.UNKNOWN, emptyList(), Arrays.asList(
                step("first", 0, 5), step("second", 1, 8), step("third", 2, null))));
        model.start(RECIPE, 2);
        model.startOrResumeTimer();
        model.next();
        elapsed += 1500;
        model.startOrResumeTimer();
        model.previous();
        assertEquals(CookingTimer.Status.PAUSED, model.currentTimer().status);
        assertEquals(3500L, model.remainingMillis(model.currentTimer()));
        model.next();
        assertEquals(CookingTimer.Status.RUNNING, model.currentTimer().status);
        model.next();
        assertNull(model.currentTimer());
        elapsed += 8000;
        assertFalse(model.refreshTimers());
        assertEquals("second", model.takeTimerCompletion().stepId);
        model.previous();
        assertEquals(CookingTimer.Status.FINISHED, model.currentTimer().status);
    }

    @Test public void pausingSessionFreezesRunningTimerAndTerminalActionsClearIt() {
        startSample();
        model.next();
        model.startOrResumeTimer();
        elapsed += 500;
        model.pause();
        elapsed += 500;
        assertFalse(model.refreshTimers());
        model.resume();
        assertEquals(CookingTimer.Status.PAUSED, model.currentTimer().status);
        assertEquals(299_500L, model.remainingMillis(model.currentTimer()));
        model.startOrResumeTimer();
        model.next();
        model.next();
        model.complete();
        assertTrue(model.timerSnapshots().isEmpty());
        assertNull(model.takeTimerCompletion());

        model.leave();
        startSample();
        model.next();
        model.startOrResumeTimer();
        assertEquals("session-2", model.currentTimer().sessionId);
        model.cancel();
        elapsed += 400_000;
        assertFalse(model.refreshTimers());
        assertTrue(model.timerSnapshots().isEmpty());
        assertNull(model.takeTimerCompletion());
    }

    private CookingSession session() { return model.state().getValue().session; }

    private void startSample() {
        catalog.lookup = Lookup.available(sample());
        model.start(RECIPE, 4);
    }

    private void assertStartFailure(String id, int servings, Failure failure) {
        model.start(id, servings);
        assertNull(session());
        assertEquals(failure, model.state().getValue().failure);
        model.leave();
    }

    private static Recipe sample() {
        return recipe(Recipe.IngredientDataStatus.COMPLETE, Arrays.asList(
                line("fish", "300", "G", null, 0), line("tomato", "2", "QUA", null, 1),
                line("tamarind", "20", "G", null, 2), line("herbs", null, null, "Vừa đủ", 3),
                line("water", null, null, "Vừa đủ", 4)), Arrays.asList(
                step("step-03", 2, null, "fish", "tomato", "tamarind", "water"),
                step("step-01", 0, null, "fish"),
                step("step-04", 3, null, "herbs"),
                step("step-02", 1, 300, "tomato", "herbs")));
    }

    private static Recipe recipe(Recipe.IngredientDataStatus status, List<RecipeIngredient> lines,
                                 List<CookingStep> steps) {
        Recipe.Details details = new Recipe.Details(null, null, 2, null, null, null,
                Recipe.PublicationStatus.PUBLISHED, null, null, status, emptyList(), emptyList(),
                emptyList(), null, lines, steps);
        return Recipe.fromCatalog(RECIPE, "Canh chua cá", "", "Dễ", null, emptyList(),
                Arrays.asList("Cá", "Cà chua", "Me", "Rau thơm", "Nước"), details);
    }

    private static CookingStep step(String id, int order, Integer duration, String... refs) {
        return new CookingStep(id, RECIPE, "Bước " + order, "Hướng dẫn", order, duration, null, Arrays.asList(refs));
    }

    private static RecipeIngredient line(String id, String amount, String unit, String note, int order) {
        return new RecipeIngredient(id, RECIPE, id, amount, unit, note, order);
    }

    private static String display(CookingSession.IngredientLine line) {
        return line.amount == null ? line.source.qualitativeNote
                : line.amount.formatForDisplay(RoundingMode.HALF_UP, Locale.forLanguageTag("vi-VN"));
    }

    private static final class FakeCatalog implements RecipeCatalogRepository {
        Lookup lookup = Lookup.missing();
        int reads;
        boolean error;
        @Override public Catalog readCatalog() { throw new AssertionError("Use the exact ID lookup"); }
        @Override public Lookup findById(String id) {
            reads++;
            if (error) throw new IllegalStateException("SQLite unavailable");
            return lookup;
        }
    }
}
