package com.example.myapplication.presentation.cooking;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;

import com.example.myapplication.BepNhaApplication;
import com.example.myapplication.di.AppContainer;
import com.example.myapplication.domain.model.CookingSession;
import com.example.myapplication.domain.model.CookingTimer;
import com.example.myapplication.domain.repository.CookingSessionStore.Checkpoint;

import java.io.IOException;

public final class CookingTimerAlarmReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        String sessionId = intent.getStringExtra(CookingTimerNotifications.SESSION);
        String stepId = intent.getStringExtra(CookingTimerNotifications.STEP);
        String boot = intent.getStringExtra(CookingTimerNotifications.BOOT);
        long deadline = intent.getLongExtra(CookingTimerNotifications.DEADLINE, 0);
        if (sessionId == null || stepId == null || boot == null || deadline <= 0
                || deadline > SystemClock.elapsedRealtime()) return;

        AppContainer container = ((BepNhaApplication) context.getApplicationContext()).getAppContainer();
        PendingResult result = goAsync();
        container.ioExecutor.execute(() -> {
            try {
                if (!boot.equals(CookingTimerNotifications.bootId(context))) return;
                // Decode just before expiry so a persisted RUNNING timer retains its deadline.
                Checkpoint record = container.cookingSessionStore.read(boot, deadline - 1);
                if (record == null || record.session == null
                        || record.session.status != CookingSession.Status.ACTIVE
                        || !sessionId.equals(record.session.snapshot.sessionId)) return;
                for (CookingTimer timer : record.timers) {
                    if (timer.status == CookingTimer.Status.RUNNING && stepId.equals(timer.stepId)
                            && deadline == timer.deadlineElapsedMillis) {
                        new CookingTimerNotifications(context).post(record.session, timer, boot);
                        return;
                    }
                }
            } catch (IOException | RuntimeException failure) {
                Log.w("CookingTimer", "Cannot deliver timer alarm", failure);
            } finally {
                result.finish();
            }
        });
    }
}
