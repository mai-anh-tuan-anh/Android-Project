package com.example.myapplication.presentation.cooking;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.myapplication.domain.model.CookingSession;
import com.example.myapplication.domain.model.CookingSession.TimerInput;
import com.example.myapplication.domain.model.CookingTimer;
import com.example.myapplication.domain.model.Recipe;
import com.example.myapplication.domain.repository.RecipeCatalogRepository;
import com.example.myapplication.domain.repository.CookingSessionStore;
import com.example.myapplication.domain.repository.CookingSessionStore.Checkpoint;
import com.example.myapplication.domain.catalog.RecipeIdResolver;
import com.example.myapplication.domain.repository.RecipeCatalogRepository.Lookup;
import com.example.myapplication.domain.usecase.ServingCalculator;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

public final class CookingSessionViewModel extends ViewModel {
    public enum Failure { MISSING, REMOVED, NO_STEPS, INVALID_SERVINGS, CATALOG_ERROR }

    private final RecipeCatalogRepository catalog;
    private final Executor io;
    private final Executor main;
    private final LongSupplier clock;
    private final LongSupplier elapsedClock;
    private final Supplier<String> sessionIds;
    private final CookingSessionStore store;
    private final CookingTimerNotifications notifications;
    private final MutableLiveData<State> state = new MutableLiveData<>();
    private final MutableLiveData<String> storageError = new MutableLiveData<>();
    private boolean ready;
    private boolean ending;
    private long revision;
    private String bootId;
    private String plannedRecipeId;
    private CookingSession.Status terminalEvent;
    // Only the current session can have entries in this map. Within that session, step IDs are unique.
    private final Map<String, CookingTimer> timers = new LinkedHashMap<>();
    private final ArrayDeque<CookingTimer> timerCompletions = new ArrayDeque<>();
    private int request;

    public CookingSessionViewModel(RecipeCatalogRepository catalog, Executor io, Executor main,
                                   LongSupplier clock, Supplier<String> sessionIds, LongSupplier elapsedClock) {
        this(catalog, io, main, clock, sessionIds, elapsedClock, null, () -> null);
    }

    public CookingSessionViewModel(RecipeCatalogRepository catalog, Executor io, Executor main,
                                   LongSupplier clock, Supplier<String> sessionIds, LongSupplier elapsedClock,
                                   CookingSessionStore store, Supplier<String> bootIdentity) {
        this(catalog, io, main, clock, sessionIds, elapsedClock, store, bootIdentity, null);
    }

    public CookingSessionViewModel(RecipeCatalogRepository catalog, Executor io, Executor main,
                                   LongSupplier clock, Supplier<String> sessionIds, LongSupplier elapsedClock,
                                   CookingSessionStore store, Supplier<String> bootIdentity,
                                   CookingTimerNotifications notifications) {
        this.catalog = catalog;
        this.io = io;
        this.main = main;
        this.clock = clock;
        this.elapsedClock = elapsedClock;
        this.sessionIds = sessionIds;
        this.store = store;
        this.notifications = notifications;
        ready = store == null;
        if (store != null) io.execute(() -> {
            try {
                String boot = bootIdentity.get();
                Checkpoint record = store.read(boot, elapsedClock.getAsLong());
                main.execute(() -> restore(record, boot));
            } catch (java.io.IOException | RuntimeException error) {
                main.execute(() -> storageError.setValue("Không thể đọc phiên nấu đã lưu."));
            }
        });
    }

    public LiveData<State> state() { return state; }
    public LiveData<String> storageError() { return storageError; }
    public boolean canStart() { return ready && !ending && state.getValue() == null; }
    public boolean hasUnfinished() {
        State value = state.getValue();
        return value != null && value.session != null && (value.session.status == CookingSession.Status.ACTIVE
                || value.session.status == CookingSession.Status.PAUSED);
    }
    public String plannedRecipeId() { return plannedRecipeId; }

    public CookingSession.Status takeTerminalEvent() {
        CookingSession.Status result = terminalEvent;
        terminalEvent = null;
        return result;
    }

    private void restore(Checkpoint record, String boot) {
        bootId = boot;
        ready = true;
        if (record == null) return;
        revision = record.revision;
        if (record.session == null) return;
        plannedRecipeId = record.plannedRecipeId;
        for (CookingTimer timer : record.timers) timers.put(timer.stepId, timer);
        state.setValue(new State(record.session, null, true));
        if (!timers.isEmpty()) checkpoint(record.session);
    }

    public void offerResume() {
        if (hasUnfinished() && !ending) state.setValue(new State(state.getValue().session, null, true));
    }

    public void start(String recipeId, int servings) {
        start(recipeId, servings, null);
    }

    public void start(String recipeId, int servings, String plannedId) {
        if (!canStart()) return;
        plannedRecipeId = plannedId;
        int startRequest = ++request;
        state.setValue(new State(null, null));
        CompletableFuture.supplyAsync(() -> load(RecipeIdResolver.canonicalId(recipeId), servings), io)
                .whenCompleteAsync((result, error) -> {
                    if (startRequest != request) return;
                    if (error == null && result.session != null) checkpoint(result.session);
                    state.setValue(error == null ? result : failure(Failure.CATALOG_ERROR));
                }, main);
    }

    private State load(String recipeId, int servings) {
        if (recipeId == null || recipeId.trim().isEmpty()) return failure(Failure.MISSING);
        if (!ServingCalculator.isValidServings(servings)) return failure(Failure.INVALID_SERVINGS);
        Lookup lookup = catalog.findById(recipeId);
        if (lookup.status == Lookup.Status.REMOVED) return failure(Failure.REMOVED);
        Recipe recipe = lookup.recipe;
        if (lookup.status != Lookup.Status.AVAILABLE || recipe == null || !recipeId.equals(recipe.id)) {
            return failure(Failure.MISSING);
        }
        Recipe.Details details = recipe.details;
        if (details == null) return failure(Failure.NO_STEPS);
        if (details.publicationStatus != Recipe.PublicationStatus.PUBLISHED) {
            return failure(details.publicationStatus == Recipe.PublicationStatus.ARCHIVED
                    ? Failure.REMOVED : Failure.MISSING);
        }
        if (details.steps.isEmpty()) return failure(Failure.NO_STEPS);
        if (!CookingSession.supportsServings(details, servings)) return failure(Failure.INVALID_SERVINGS);
        return new State(CookingSession.start(sessionIds.get(), recipe, servings, clock.getAsLong()), null);
    }

    public void next() { update(CookingSession::next); }
    public void previous() { update(CookingSession::previous); }
    public void pause() { update(CookingSession::pause); }
    public void resume() {
        if (ending || !hasUnfinished()) return;
        State current = state.getValue();
        if (current.session.status == CookingSession.Status.PAUSED) update(CookingSession::resume);
        else if (current.offerResume) state.setValue(new State(current.session, null));
    }
    public void complete() { update(session -> session.complete(clock.getAsLong())); }
    public void cancel() { update(session -> session.cancel(clock.getAsLong())); }

    public CookingTimer currentTimer() {
        State current = state.getValue();
        TimerInput input = current == null || current.session == null || current.offerResume || ending
                ? null : current.session.timerInput();
        if (input == null) return null;
        CookingTimer timer = timers.get(input.stepId);
        return timer == null ? CookingTimer.ready(input) : timer;
    }

    public long remainingMillis(CookingTimer timer) {
        return timer.remainingMillis(elapsedClock.getAsLong());
    }

    public void startOrResumeTimer() {
        long now = elapsedClock.getAsLong();
        refreshTimers(now);
        CookingTimer timer = currentTimer();
        if (timer == null || (timer.status != CookingTimer.Status.READY
                && timer.status != CookingTimer.Status.PAUSED)) return;
        pauseRunningTimer(now);
        timers.put(timer.stepId, timer.startOrResume(now));
        checkpoint(state.getValue().session);
    }

    public void pauseTimer() {
        long now = elapsedClock.getAsLong();
        refreshTimers(now);
        CookingTimer timer = currentTimer();
        if (timer != null && timer.status == CookingTimer.Status.RUNNING) {
            timers.put(timer.stepId, timer.pause(now));
            checkpoint(state.getValue().session);
        }
    }

    public void resetTimer() {
        CookingTimer timer = currentTimer();
        if (timer != null) {
            timerCompletions.removeIf(completion -> completion.stepId.equals(timer.stepId));
            timers.put(timer.stepId, timer.reset());
            checkpoint(state.getValue().session);
        }
    }

    public boolean refreshTimers() { return refreshTimers(elapsedClock.getAsLong()); }

    private boolean refreshTimers(long now) {
        if (ending) return false;
        boolean running = false;
        boolean changed = false;
        for (Map.Entry<String, CookingTimer> entry : timers.entrySet()) {
            CookingTimer timer = entry.getValue();
            CookingTimer refreshed = timer.refresh(now);
            if (refreshed != timer) {
                entry.setValue(refreshed);
                if (!state.getValue().offerResume && (notifications == null || notifications.claim(timer, bootId))) {
                    timerCompletions.add(refreshed);
                }
                changed = true;
            }
            running |= refreshed.status == CookingTimer.Status.RUNNING;
        }
        if (changed) checkpoint(state.getValue().session);
        return running;
    }

    public CookingTimer takeTimerCompletion() { return timerCompletions.poll(); }

    /** Unopened step timers default to READY. */
    public List<CookingTimer> timerSnapshots() {
        refreshTimers();
        return Collections.unmodifiableList(new ArrayList<>(timers.values()));
    }

    private void pauseRunningTimer(long now) {
        timers.replaceAll((stepId, timer) -> timer.pause(now));
    }

    private void clearTimers() {
        timers.clear();
        timerCompletions.clear();
    }

    public void leave() {
        if (ending) return;
        ++request;
        clearTimers();
        plannedRecipeId = null;
        state.setValue(null);
    }

    @Override protected void onCleared() {
        ++request;
        clearTimers();
    }

    private void update(UnaryOperator<CookingSession> transition) {
        State current = state.getValue();
        if (ending || current == null || current.session == null) return;
        CookingSession updated = transition.apply(current.session);
        if (updated == current.session) return;
        if (updated.status == CookingSession.Status.COMPLETED || updated.status == CookingSession.Status.CANCELED) {
            ending = true;
            save(null, () -> {
                ending = false;
                clearTimers();
                terminalEvent = updated.status;
                state.setValue(new State(updated, null));
            }, () -> ending = false);
            return;
        } else {
            long now = elapsedClock.getAsLong();
            refreshTimers(now);
            if (updated.status == CookingSession.Status.PAUSED) pauseRunningTimer(now);
        }
        checkpoint(updated);
        state.setValue(new State(updated, null));
    }

    private void checkpoint(CookingSession session) { save(session, () -> {}, () -> {}); }

    private void save(CookingSession session, Runnable success, Runnable failure) {
        if (store == null) {
            success.run();
            return;
        }
        Checkpoint record = new Checkpoint(++revision, session, plannedRecipeId, bootId,
                elapsedClock.getAsLong(), new ArrayList<>(timers.values()));
        io.execute(() -> {
            try {
                if (!store.save(record)) throw new java.io.IOException("Stale cooking checkpoint");
                if (notifications != null) {
                    try {
                        notifications.update(record);
                    } catch (RuntimeException error) {
                        android.util.Log.w("CookingTimer", "Cannot update timer alarm", error);
                    }
                }
                main.execute(success);
            } catch (java.io.IOException | RuntimeException error) {
                main.execute(() -> {
                    failure.run();
                    storageError.setValue("Không thể lưu tiến độ nấu. Vui lòng thử lại.");
                });
            }
        });
    }

    private static State failure(Failure failure) { return new State(null, failure); }

    public static final class State {
        public final CookingSession session;
        public final Failure failure;
        public final boolean offerResume;

        private State(CookingSession session, Failure failure) {
            this(session, failure, false);
        }

        private State(CookingSession session, Failure failure, boolean offerResume) {
            this.session = session;
            this.failure = failure;
            this.offerResume = offerResume;
        }
    }
}
