package com.example.myapplication.domain.repository;

import com.example.myapplication.domain.model.CookingSession;
import com.example.myapplication.domain.model.CookingTimer;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Storage for the single unfinished session. All calls belong on the ordered I/O executor. */
public interface CookingSessionStore {
    Checkpoint read(String currentBoot, long elapsedNow) throws IOException;
    boolean save(Checkpoint checkpoint) throws IOException;

    final class Checkpoint {
        public final long revision;
        /** Null is a terminal checkpoint. Its revision still supersedes older saves. */
        public final CookingSession session;
        public final String plannedRecipeId;
        public final String bootId;
        public final long elapsedAtSave;
        public final List<CookingTimer> timers;

        public Checkpoint(long revision, CookingSession session, String plannedRecipeId, String bootId,
                          long elapsedAtSave, List<CookingTimer> timers) {
            this.revision = revision;
            this.session = session;
            this.plannedRecipeId = plannedRecipeId;
            this.bootId = bootId;
            this.elapsedAtSave = elapsedAtSave;
            this.timers = Collections.unmodifiableList(new ArrayList<>(timers));
        }
    }
}
