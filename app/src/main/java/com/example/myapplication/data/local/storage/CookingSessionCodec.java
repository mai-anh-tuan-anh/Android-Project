package com.example.myapplication.data.local.storage;

import com.example.myapplication.domain.model.CookingSession;
import com.example.myapplication.domain.model.CookingSession.IngredientLine;
import com.example.myapplication.domain.model.CookingStep;
import com.example.myapplication.domain.model.CookingTimer;
import com.example.myapplication.domain.model.RecipeIngredient;
import com.example.myapplication.domain.repository.CookingSessionStore.Checkpoint;
import com.example.myapplication.domain.usecase.ServingCalculator.ExactAmount;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class CookingSessionCodec {
    private static final int VERSION = 1;
    private static final int MAX_ITEMS = 10_000;

    private CookingSessionCodec() { }

    static void write(DataOutputStream out, Checkpoint record) throws IOException {
        out.writeInt(VERSION);
        out.writeLong(record.revision);
        CookingSession session = record.session;
        out.writeBoolean(session != null);
        if (session == null) return;
        CookingSession.Snapshot snapshot = session.snapshot;
        out.writeUTF(snapshot.sessionId);
        out.writeUTF(snapshot.recipeId);
        out.writeUTF(snapshot.recipeTitle);
        writeText(out, snapshot.recipeImagePath);
        out.writeInt(snapshot.servings);
        out.writeLong(snapshot.startedAtMillis);
        out.writeInt(session.stepIndex);
        out.writeInt(session.completedSteps);
        out.writeUTF(session.status.name());
        writeText(out, record.plannedRecipeId);
        writeText(out, record.bootId);
        out.writeLong(record.elapsedAtSave);
        out.writeInt(snapshot.ingredients.size());
        for (IngredientLine line : snapshot.ingredients) {
            out.writeUTF(line.source.recipeIngredientId);
            out.writeUTF(line.source.ingredientId);
            writeText(out, line.source.amountDecimal);
            writeText(out, line.source.unitId);
            writeText(out, line.source.qualitativeNote);
            out.writeInt(line.source.sortOrder);
            writeText(out, line.name);
            out.writeBoolean(line.amount != null);
            if (line.amount != null) {
                out.writeUTF(line.amount.numerator.toPlainString());
                out.writeUTF(line.amount.denominator.toString());
            }
        }
        out.writeInt(snapshot.steps.size());
        for (CookingSession.Step entry : snapshot.steps) {
            CookingStep step = entry.source;
            out.writeUTF(step.stepId);
            out.writeUTF(step.title);
            out.writeUTF(step.instruction);
            out.writeInt(step.sortOrder);
            out.writeInt(step.durationSeconds == null ? 0 : step.durationSeconds);
            writeText(out, step.imagePath);
            out.writeInt(step.recipeIngredientIds.size());
            for (String id : step.recipeIngredientIds) out.writeUTF(id);
        }
        out.writeInt(record.timers.size());
        for (CookingTimer timer : record.timers) {
            out.writeUTF(timer.stepId);
            out.writeUTF(timer.status.name());
            out.writeLong(timer.deadlineElapsedMillis);
            out.writeLong(timer.remainingMillis(record.elapsedAtSave));
        }
    }

    static Checkpoint read(DataInputStream in, String currentBoot, long now) throws IOException {
        if (in.readInt() != VERSION) throw new IOException("Unsupported cooking session version");
        long revision = in.readLong();
        if (revision <= 0) throw new IOException("Invalid cooking session revision");
        Checkpoint checkpoint;
        try {
            checkpoint = in.readBoolean() ? readSession(in, revision, currentBoot, now)
                    : new Checkpoint(revision, null, null, null, 0, java.util.Collections.emptyList());
        } catch (IllegalArgumentException error) {
            throw new IOException("Invalid cooking session data", error);
        }
        if (in.read() != -1) throw new IOException("Unexpected data after cooking session");
        return checkpoint;
    }

    private static Checkpoint readSession(DataInputStream in, long revision, String currentBoot, long now)
            throws IOException {
        String sessionId = in.readUTF();
        String recipeId = in.readUTF();
        String title = in.readUTF();
        String image = readText(in);
        int servings = in.readInt();
        long started = in.readLong();
        int index = in.readInt();
        int completed = in.readInt();
        CookingSession.Status status = CookingSession.Status.valueOf(in.readUTF());
        String plannedId = readText(in);
        String boot = readText(in);
        long savedAt = in.readLong();
        if (savedAt < 0) throw new IOException("Invalid elapsed checkpoint");
        boolean sameBoot = boot != null && boot.equals(currentBoot) && now >= savedAt;
        List<IngredientLine> ingredients = new ArrayList<>();
        for (int i = 0, count = count(in); i < count; i++) {
            RecipeIngredient line = new RecipeIngredient(in.readUTF(), recipeId, in.readUTF(), readText(in),
                    readText(in), readText(in), in.readInt());
            String name = readText(in);
            ExactAmount amount = in.readBoolean()
                    ? ExactAmount.ofFraction(line.ingredientId, line.unitId, in.readUTF(), in.readUTF()) : null;
            ingredients.add(new IngredientLine(line, name, amount));
        }
        Map<String, Integer> durations = new HashMap<>();
        List<CookingStep> steps = new ArrayList<>();
        for (int i = 0, count = count(in); i < count; i++) {
            String id = in.readUTF();
            String stepTitle = in.readUTF();
            String instruction = in.readUTF();
            int order = in.readInt();
            int duration = in.readInt();
            String path = readText(in);
            List<String> links = new ArrayList<>();
            for (int n = 0, size = count(in); n < size; n++) links.add(in.readUTF());
            steps.add(new CookingStep(id, recipeId, stepTitle, instruction, order,
                    duration == 0 ? null : duration, path, links));
            if (duration > 0) durations.put(id, duration);
        }
        CookingSession session = CookingSession.restore(sessionId, recipeId, title, image, servings, started,
                ingredients, steps, index, completed, status);
        List<CookingTimer> timers = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        boolean running = false;
        for (int i = 0, count = count(in); i < count; i++) {
            String step = in.readUTF();
            Integer duration = durations.get(step);
            if (duration == null || !seen.add(step)) throw new IOException("Invalid timer step reference");
            CookingTimer.Status timerStatus = CookingTimer.Status.valueOf(in.readUTF());
            if (timerStatus == CookingTimer.Status.RUNNING) {
                if (running || status == CookingSession.Status.PAUSED) throw new IOException("Invalid active timer");
                running = true;
            }
            timers.add(CookingTimer.restore(sessionId, step, duration, timerStatus,
                    in.readLong(), in.readLong(), sameBoot, now));
        }
        return new Checkpoint(revision, session, plannedId, currentBoot, now, timers);
    }

    private static int count(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > MAX_ITEMS) throw new IOException("Invalid cooking snapshot size");
        return n;
    }

    private static void writeText(DataOutputStream out, String text) throws IOException {
        out.writeBoolean(text != null);
        if (text != null) out.writeUTF(text);
    }

    private static String readText(DataInputStream in) throws IOException {
        return in.readBoolean() ? in.readUTF() : null;
    }
}
