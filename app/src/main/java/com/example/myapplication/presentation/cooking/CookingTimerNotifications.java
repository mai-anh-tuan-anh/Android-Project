package com.example.myapplication.presentation.cooking;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.util.Log;

import androidx.core.app.AlarmManagerCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.example.myapplication.R;
import com.example.myapplication.domain.model.CookingSession;
import com.example.myapplication.domain.model.CookingTimer;
import com.example.myapplication.domain.repository.CookingSessionStore.Checkpoint;
import com.example.myapplication.presentation.main.MainActivity;

public final class CookingTimerNotifications {
    public static final String OPEN_SESSION = "com.example.myapplication.OPEN_COOKING_SESSION";
    static final String SESSION = "session";
    static final String STEP = "step";
    static final String DEADLINE = "deadline";
    static final String BOOT = "boot";
    private static final String CHANNEL = "cooking_timer";
    private static final int NOTIFICATION_ID = 1;
    private static final String PREFS = "cooking_timer_notifications";
    private final Context context;

    public CookingTimerNotifications(Context context) {
        this.context = context.getApplicationContext();
    }

    public static String bootId(Context context) {
        try {
            int count = Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
            return count < 0 ? null : Integer.toString(count);
        } catch (SecurityException unavailable) {
            return null;
        }
    }

    void update(Checkpoint record) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (alarms == null) return;
        Intent request = new Intent(context, CookingTimerAlarmReceiver.class);
        CookingTimer running = null;
        if (record.session != null && record.session.status == CookingSession.Status.ACTIVE) {
            for (CookingTimer timer : record.timers) {
                if (timer.status == CookingTimer.Status.RUNNING) running = timer;
            }
        }
        if (running == null || record.bootId == null) {
            PendingIntent pending = PendingIntent.getBroadcast(context, 0, request,
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            if (pending != null) {
                alarms.cancel(pending);
                pending.cancel();
            }
        } else {
            request.putExtra(SESSION, running.sessionId).putExtra(STEP, running.stepId)
                    .putExtra(DEADLINE, running.deadlineElapsedMillis).putExtra(BOOT, record.bootId);
            PendingIntent pending = PendingIntent.getBroadcast(context, 0, request,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            try {
                if (AlarmManagerCompat.canScheduleExactAlarms(alarms)) {
                    alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                            running.deadlineElapsedMillis, pending);
                } else {
                    alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                            running.deadlineElapsedMillis, pending);
                }
            } catch (SecurityException revoked) {
                try {
                    alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                            running.deadlineElapsedMillis, pending);
                } catch (SecurityException denied) {
                    Log.w("CookingTimer", "Cannot schedule timer alarm", denied);
                }
            }
        }
        dismissInactive(record);
    }

    private void dismissInactive(Checkpoint record) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String session = prefs.getString(SESSION, null);
        String step = prefs.getString(STEP, null);
        if (record.session != null && record.session.status == CookingSession.Status.ACTIVE
                && record.session.snapshot.sessionId.equals(session)) {
            for (CookingTimer timer : record.timers) {
                if (timer.stepId.equals(step) && timer.status == CookingTimer.Status.FINISHED) return;
            }
        }
        context.getSystemService(NotificationManager.class).cancel(NOTIFICATION_ID);
    }

    /** The foreground toast and the receiver share one completion claim per timer run. */
    boolean claim(CookingTimer timer, String boot) {
        synchronized (CookingTimerNotifications.class) {
            SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            if (timer.sessionId.equals(prefs.getString(SESSION, null))
                    && timer.stepId.equals(prefs.getString(STEP, null))
                    && timer.deadlineElapsedMillis == prefs.getLong(DEADLINE, 0)
                    && java.util.Objects.equals(boot, prefs.getString(BOOT, null))) return false;
            prefs.edit().putString(SESSION, timer.sessionId).putString(STEP, timer.stepId)
                    .putLong(DEADLINE, timer.deadlineElapsedMillis).putString(BOOT, boot).apply();
            return true;
        }
    }

    void post(CookingSession session, CookingTimer timer, String boot) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Hẹn giờ nấu",
                    NotificationManager.IMPORTANCE_DEFAULT));
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()
                || (android.os.Build.VERSION.SDK_INT >= 26
                && manager.getNotificationChannel(CHANNEL).getImportance() == NotificationManager.IMPORTANCE_NONE)) {
            return;
        }
        if (!claim(timer, boot)) return;
        for (int index = 0; index < session.snapshot.steps.size(); index++) {
            CookingSession.Step step = session.snapshot.steps.get(index);
            if (!step.source.stepId.equals(timer.stepId)) continue;
            Intent open = new Intent(context, MainActivity.class).putExtra(OPEN_SESSION, timer.sessionId)
                    .setData(android.net.Uri.fromParts("bepnha-cooking", timer.sessionId, null))
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent action = PendingIntent.getActivity(context, 0, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            manager.notify(NOTIFICATION_ID, new NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_cooking_timer)
                    .setContentTitle("Đã hết giờ · " + session.snapshot.recipeTitle)
                    .setContentText("Bước " + (index + 1) + " · " + step.source.title)
                    .setCategory(NotificationCompat.CATEGORY_ALARM)
                    .setAutoCancel(true).setContentIntent(action).build());
            return;
        }
    }
}
