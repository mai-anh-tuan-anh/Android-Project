package com.example.myapplication.data.local.storage;

import com.example.myapplication.domain.model.CookingSession;
import com.example.myapplication.domain.model.CookingStep;
import com.example.myapplication.domain.model.CookingTimer;
import com.example.myapplication.domain.model.Recipe;
import com.example.myapplication.domain.model.RecipeIngredient;
import com.example.myapplication.domain.repository.CookingSessionStore.Checkpoint;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public final class CookingSessionCodecTest {
    @Test public void roundTripRetainsSnapshotAndExactServingsWithoutCatalog() throws Exception {
        CookingSession session = session();
        Checkpoint loaded = decode(encode(checkpoint(session, List.of())), "11", 4_000);
        assertEquals(9, loaded.revision);
        assertEquals("legacy-plan-id", loaded.plannedRecipeId);
        assertEquals("session-1", loaded.session.snapshot.sessionId);
        assertEquals("recipe-1", loaded.session.snapshot.recipeId);
        assertEquals("Món mẫu", loaded.session.snapshot.recipeTitle);
        assertEquals("recipes/sample/cover-v1.jpg", loaded.session.snapshot.recipeImagePath);
        assertEquals(4, loaded.session.snapshot.servings);
        assertEquals(1, loaded.session.stepIndex);
        assertEquals(1, loaded.session.completedSteps);
        assertEquals(1_000, loaded.session.snapshot.startedAtMillis);
        assertEquals("Phi hành", loaded.session.currentStep().source.instruction);
        assertEquals("Hành", loaded.session.currentStep().ingredients.get(0).name);
        assertEquals("20", loaded.session.snapshot.ingredients.get(0).amount.numerator.toPlainString());
        assertEquals("3", loaded.session.snapshot.ingredients.get(0).amount.denominator.toString());
    }

    @Test public void runningTimerKeepsDeadlineOrPausesAfterReboot() throws Exception {
        CookingSession session = session();
        CookingTimer timer = CookingTimer.ready(session.timerInput()).startOrResume(1_000);
        byte[] bytes = encode(checkpoint(session, List.of(timer)));
        CookingTimer sameBoot = decode(bytes, "11", 5_000).timers.get(0);
        assertEquals(CookingTimer.Status.RUNNING, sameBoot.status);
        assertEquals(6_000, sameBoot.remainingMillis(5_000));
        assertEquals(CookingTimer.Status.FINISHED, decode(bytes, "11", 11_000).timers.get(0).status);
        for (String boot : new String[]{"12", null}) {
            CookingTimer paused = decode(bytes, boot, 1_000).timers.get(0);
            assertEquals(CookingTimer.Status.PAUSED, paused.status);
            assertEquals(8_000, paused.remainingMillis(99_000));
        }
        assertEquals(CookingTimer.Status.PAUSED, decode(bytes, "11", 2_000).timers.get(0).status);
    }

    @Test public void pausedTimerAndTerminalCheckpointSurviveReload() throws Exception {
        CookingSession session = session();
        CookingTimer timer = CookingTimer.ready(session.timerInput()).startOrResume(1_000).pause(2_000);
        Checkpoint loaded = decode(encode(checkpoint(session.pause(), List.of(timer))), "12", 99_000);
        assertEquals(CookingSession.Status.PAUSED, loaded.session.status);
        assertEquals(9_000, loaded.timers.get(0).remainingMillis(99_000));
        Checkpoint clear = decode(encode(checkpoint(null, List.of())), "11", 4_000);
        assertEquals(9, clear.revision);
        assertNull(clear.session);
    }

    @Test public void corruptUnsupportedAndTerminalSessionsAreRejected() throws Exception {
        byte[] valid = encode(checkpoint(session(), List.of()));
        assertThrows(IOException.class, () -> decode(java.util.Arrays.copyOf(valid, valid.length - 1), "11", 4_000));
        assertThrows(IOException.class, () -> decode(encode(checkpoint(session().complete(9_000), List.of())), "11", 4_000));
        assertThrows(IOException.class, () -> decode(encode(checkpoint(session().cancel(9_000), List.of())), "11", 4_000));
        valid[3] = 99;
        assertThrows(IOException.class, () -> decode(valid, "11", 4_000));
    }

    private static CookingSession session() {
        String id = "recipe-1";
        RecipeIngredient line = new RecipeIngredient("line-1", id, "onion", "5", "G", null, 1);
        CookingStep first = new CookingStep("step-1", id, "Chuẩn bị", "Thái hành", 1, null, null, List.of());
        CookingStep second = new CookingStep("step-2", id, "Nấu", "Phi hành", 2, 10, null, List.of("line-1"));
        Recipe.Details details = new Recipe.Details(null, "recipes/sample/cover-v1.jpg", 3, null, null, null,
                Recipe.PublicationStatus.PUBLISHED, null, null, Recipe.IngredientDataStatus.COMPLETE,
                List.of(), List.of(), List.of(), null, List.of(line), List.of(first, second));
        Recipe recipe = Recipe.fromCatalog(id, "Món mẫu", "", "Dễ", null, Collections.emptyList(),
                List.of("Hành"), details);
        return CookingSession.start("session-1", recipe, 4, 1_000).next();
    }

    private static Checkpoint checkpoint(CookingSession session, List<CookingTimer> timers) {
        return new Checkpoint(9, session, "legacy-plan-id", "11", 3_000, timers);
    }

    private static byte[] encode(Checkpoint checkpoint) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        CookingSessionCodec.write(new DataOutputStream(output), checkpoint);
        return output.toByteArray();
    }

    private static Checkpoint decode(byte[] bytes, String boot, long elapsed) throws IOException {
        return CookingSessionCodec.read(new DataInputStream(new ByteArrayInputStream(bytes)), boot, elapsed);
    }
}
