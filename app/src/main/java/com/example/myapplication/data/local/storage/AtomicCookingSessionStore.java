package com.example.myapplication.data.local.storage;

import android.util.AtomicFile;

import com.example.myapplication.domain.repository.CookingSessionStore;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;

public final class AtomicCookingSessionStore implements CookingSessionStore {
    private static final Object FILE_LOCK = new Object();
    private final AtomicFile file;

    public AtomicCookingSessionStore(File path) { file = new AtomicFile(path); }

    @Override public Checkpoint read(String boot, long now) throws IOException {
        synchronized (FILE_LOCK) { return readFile(boot, now); }
    }

    private Checkpoint readFile(String boot, long now) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(file.openRead()))) {
            return CookingSessionCodec.read(in, boot, now);
        } catch (FileNotFoundException missing) {
            if (file.getBaseFile().exists()) throw missing;
            return null;
        }
    }

    @Override public boolean save(Checkpoint checkpoint) throws IOException {
        synchronized (FILE_LOCK) {
            Checkpoint previous = readFile(checkpoint.bootId, checkpoint.elapsedAtSave);
            if (previous != null && checkpoint.revision <= previous.revision) return false;
            writeFile(checkpoint);
            return true;
        }
    }

    private void writeFile(Checkpoint checkpoint) throws IOException {
        FileOutputStream output = file.startWrite();
        try {
            DataOutputStream stream = new DataOutputStream(output);
            CookingSessionCodec.write(stream, checkpoint);
            stream.flush();
            output.getFD().sync();
            file.finishWrite(output);
        } catch (IOException | RuntimeException error) {
            file.failWrite(output);
            throw error;
        }
        // Android AtomicFile logs some rename errors instead of throwing them.
        try (DataInputStream in = new DataInputStream(file.openRead())) {
            if (CookingSessionCodec.read(in, checkpoint.bootId, checkpoint.elapsedAtSave).revision != checkpoint.revision)
                throw new IOException("Cooking checkpoint was not committed");
        }
    }
}
