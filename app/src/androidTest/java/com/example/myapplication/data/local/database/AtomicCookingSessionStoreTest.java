package com.example.myapplication.data.local.database;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.myapplication.data.local.storage.AtomicCookingSessionStore;
import com.example.myapplication.domain.repository.CookingSessionStore.Checkpoint;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class AtomicCookingSessionStoreTest {
    @Test public void reopenedStoreRejectsOldWritesAfterTerminalCheckpoint() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        File path = new File(context.getCacheDir(), "session-test-" + System.nanoTime());
        try {
            AtomicCookingSessionStore original = new AtomicCookingSessionStore(path);
            assertNull(original.read("1", 1000));
            assertTrue(original.save(terminal(2)));
            AtomicCookingSessionStore reopened = new AtomicCookingSessionStore(path);
            assertTrue(reopened.save(terminal(4)));
            assertFalse(original.save(terminal(3)));
            assertFalse(reopened.save(terminal(4)));
            assertEquals(4, original.read("1", 2000).revision);
            assertNull(reopened.read("1", 2000).session);
        } finally {
            path.delete();
        }
    }

    private static Checkpoint terminal(long version) {
        return new Checkpoint(version, null, null, "1", 1000, Collections.emptyList());
    }
}
