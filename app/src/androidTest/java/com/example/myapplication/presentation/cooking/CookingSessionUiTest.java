package com.example.myapplication.presentation.cooking;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Rect;
import android.graphics.Bitmap;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.text.TextUtils;
import android.service.notification.StatusBarNotification;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModelProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.espresso.NoMatchingViewException;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.myapplication.R;
import com.example.myapplication.data.local.database.PersonalDataDbHelper;
import com.example.myapplication.data.local.database.RecipeCatalogDbHelper;
import com.example.myapplication.data.local.database.RecipeCatalogDbHelper.ApplyResult;
import com.example.myapplication.data.repository.LocalPersonalDataRepository;
import com.example.myapplication.data.repository.LocalRecipeCatalogRepository;
import com.example.myapplication.di.AppContainer;
import com.example.myapplication.di.AppViewModelFactory;
import com.example.myapplication.domain.model.CookingSession;
import com.example.myapplication.domain.model.CookingTimer;
import com.example.myapplication.domain.model.Recipe;
import com.example.myapplication.presentation.main.MainActivity;
import com.example.myapplication.testing.OfflineTestApplication;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isClickable;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.isEnabled;
import static androidx.test.espresso.matcher.ViewMatchers.withContentDescription;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.not;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

@RunWith(AndroidJUnit4.class)
public final class CookingSessionUiTest {
    private static final String RECIPE_ID = "recipe-0001";
    private static final String SECOND_RECIPE_ID = "recipe-0002";
    private static final String SECOND_RECIPE_TITLE = "Món thử kế tiếp";
    private static final String LONG_INSTRUCTION = TextUtils.join(" ",
            Collections.nCopies(36, "Rửa, để ráo và cắt miếng."));
    private static final String REMOVAL = "{\"meta\":{\"schemaVersion\":1,\"revision\":2},"
            + "\"removed\":{\"recipe-0001\":{\"removedAtMillis\":1795543600000}}}";

    @Test public void startFromDetailWithFourServingsReviewStepsAndCompleteAfterRecreation() throws Exception {
        try (Fixture fixture = new Fixture();
             ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class)) {
            openDetail();
            tap("2 người");
            onView(withContentDescription("Tăng khẩu phần")).perform(click(), click());
            tap("Áp dụng khẩu phần");
            visible("4 người");
            tap("Bắt đầu nấu");
            visible("Bước 1 / 4");
            visible("Cá · 600 g");
            onView(withText("Bước trước")).check(matches(not(isEnabled())));
            capture("01-step-1-four-servings");

            tap("Hoàn thành bước");
            visible("Bước 2 / 4");
            onView(withContentDescription("Chưa có ảnh bước nấu")).check(matches(isDisplayed()));
            visible("Cà chua · 4 quả");
            visible("Rau thơm · Vừa đủ");
            visible("Hẹn giờ 5 phút");
            onView(withText("Me · 40 g")).check(doesNotExist());
            CookingSession.Snapshot started = session(activity, fixture).snapshot;
            assertEquals(RECIPE_ID, started.recipeId);
            assertEquals(4, started.servings);
            assertEquals(300, session(activity, fixture).timerInput().durationSeconds);
            capture("02-step-2-ingredients");

            pressBack();
            visible("Bước tiếp theo");
            visible("Đã hoàn thành 1 trong 4 bước");
            visible("4 người");
            await(recipePhoto());
            capture("03-paused");
            onView(allOf(withText("Tiếp tục nấu"), isClickable())).perform(click());
            activity.recreate();
            visible("Bước 2 / 4");
            assertSame(started, session(activity, fixture).snapshot);

            tap("Bước trước");
            visible("Bước 1 / 4");
            visible("Đã hoàn thành 1 trong 4 bước");
            tap("Hoàn thành bước");
            tap("Hoàn thành bước");
            visible("Bước 3 / 4");
            visible("Me · 40 g");
            visible("Nước · Vừa đủ");
            tap("Hoàn thành bước");
            visible("Bước 4 / 4");
            tap("Bước trước");
            visible("Bước 3 / 4");
            tap("Hoàn thành bước");
            tap("Hoàn thành món");
            visible("Món đã sẵn sàng!");
            visible("Đã hoàn thành 4 trong 4 bước");
            await(recipePhoto());
            CookingSession.Completion completed = session(activity, fixture).completion();
            assertEquals(started.sessionId, completed.sessionId);
            assertEquals(4, completed.servings);
            capture("04-completed");

            tap("Xem lại công thức");
            visible("4 người");
            visible("600 g");
            fixture.verifyPersonalData();
        }
    }

    @Test public void longStepScrollsWhileStepActionsStayReachable() throws Exception {
        try (Fixture fixture = new Fixture(300, true, false);
             ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class)) {
            openDetail();
            tap("Bắt đầu nấu");
            visible("Bước 1 / 4");
            onView(withText("Nguyên liệu cho bước này")).perform(scrollTo()).check(matches(isDisplayed()));
            visible("Hoàn thành bước");
            tap("Hoàn thành bước");
            visible("Bước 2 / 4");
        }
    }

    @Test public void completingMealsContinuesPlanAndRecordsOnlyAfterConfirmation() throws Exception {
        try (Fixture fixture = new Fixture(300, false, true);
             ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class)) {
            tap("Nấu hôm nay");
            tap("Bắt đầu nấu");
            visible("6 người");
            finishSteps();
            assertEquals(1, fixture.personal.getCookingLogs(RECIPE_ID).size());
            tap("Tiếp tục nấu");
            visible(SECOND_RECIPE_TITLE);
            visible("4 người");
            CookingSession.Snapshot second = session(activity, fixture).snapshot;
            assertEquals(SECOND_RECIPE_ID, second.recipeId);
            finishSteps();
            assertTrue(fixture.personal.getCookingLogs(SECOND_RECIPE_ID).isEmpty());
            tap("Ghi lại lần nấu");
            tap("Lưu lần nấu");
            visible("Nhật ký nấu");
            assertEquals(1, fixture.personal.getCookingLogs(SECOND_RECIPE_ID).size());
            assertEquals(4, fixture.personal.getCookingLogs(SECOND_RECIPE_ID).get(0).servings);
            assertEquals(second.sessionId, fixture.personal.getCookingLogs(SECOND_RECIPE_ID).get(0).sourceSessionId);
            assertTrue(fixture.personal.getMealPlanRecipes().isEmpty());
        }
    }

    @Test public void fiveMinuteTimerStartsPausesResumesAndResetsAcrossRecreationAndBackground() throws Exception {
        try (Fixture fixture = new Fixture();
             ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class)) {
            openDetail();
            tap("Bắt đầu nấu");
            visible("Bước 1 / 4");
            onView(withText("Hẹn giờ 5 phút")).check(doesNotExist());
            tap("Hoàn thành bước");
            tap("Hẹn giờ 5 phút");
            visible("05:00");
            captureTimer("01-ready");
            tap("Bắt đầu");
            visible("Tạm dừng");
            SystemClock.sleep(1150);
            assertTrue(remaining(activity, fixture) < 299_000);
            captureTimer("02-running");
            tap("Tạm dừng");
            visible("Đang tạm dừng");
            long paused = remaining(activity, fixture);
            SystemClock.sleep(1050);
            assertEquals(paused, remaining(activity, fixture));
            captureTimer("03-paused");
            tap("Tiếp tục");
            long deadline = currentTimer(activity, fixture).deadlineElapsedMillis;
            activity.recreate();
            visible("Hẹn giờ nấu");
            visible("Tạm dừng");
            assertEquals(deadline, currentTimer(activity, fixture).deadlineElapsedMillis);
            long beforeBackground = remaining(activity, fixture);
            homeAndReopen(1250);
            awaitWindowFocus(activity);
            assertEquals(deadline, currentTimer(activity, fixture).deadlineElapsedMillis);
            long afterBackground = remaining(activity, fixture);
            assertTrue(beforeBackground - afterBackground >= 1250);
            assertTrue(Math.abs(afterBackground - (deadline - SystemClock.elapsedRealtime())) < 500);
            // Focus can return before a touch reaches the relaunched window. Use the
            // visible button's accessibility action for the lifecycle checkpoint.
            onView(withText("Đặt lại")).perform(scrollTo(), clickByAccessibility());
            assertEquals(CookingTimer.Status.READY, currentTimer(activity, fixture).status);
            visible("05:00");
            visible("Bắt đầu");
            assertNoTimerAlarm(fixture);
            tap("Hủy hẹn giờ");
            visible("Bước 2 / 4");
        }
    }

    @Test public void elapsedTimerFinishesInBackgroundAndReturnsToTheSameStep() throws Exception {
        try (Fixture fixture = new Fixture(3);
             ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class)) {
            openDetail();
            tap("Bắt đầu nấu");
            tap("Hoàn thành bước");
            tap("Hẹn giờ 3 giây");
            visible("00:03");
            tap("Bắt đầu");
            homeAndReopen(3250);
            awaitWindowFocus(activity);
            visible("00:00");
            visible("Đã hết giờ");
            assertEquals(CookingTimer.Status.FINISHED, currentTimer(activity, fixture).status);
            tap("Về bước nấu");
            visible("Bước 2 / 4");
            tap("Hẹn giờ 3 giây");
            visible("00:00");
            captureTimer("04-finished");
            tap("Đặt lại");
            visible("00:03");
        }
    }

    @Test public void obsoleteAlarmIsRejectedAfterRestartCompletionAndCancellation() throws Exception {
        try (Fixture fixture = new Fixture();
             ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class)) {
            openDetail();
            tap("Bắt đầu nấu");
            tap("Hoàn thành bước");
            tap("Hẹn giờ 5 phút");
            tap("Bắt đầu");
            CookingTimer old = currentTimer(activity, fixture);
            tap("Đặt lại");
            assertNoTimerAlarm(fixture);
            tap("Bắt đầu");
            CookingTimer running = currentTimer(activity, fixture);
            assertNotEquals(old.deadlineElapsedMillis, running.deadlineElapsedMillis);
            assertNull(checkpointTimer(fixture, old));
            assertNotNull(checkpointTimer(fixture, running));
            pressBack();
            tap("Hoàn thành bước");
            tap("Hoàn thành bước");
            tap("Hoàn thành món");
            visible("Món đã sẵn sàng!");
            assertNoTimerAlarm(fixture);
            assertNull(checkpointTimer(fixture, running));

            tap("Xem lại công thức");
            tap("Bắt đầu nấu");
            tap("Hoàn thành bước");
            tap("Hẹn giờ 5 phút");
            tap("Bắt đầu");
            CookingTimer canceled = currentTimer(activity, fixture);
            pressBack();
            pressBack();
            tap("Kết thúc phiên nấu");
            tap("Kết thúc");
            visible("2 người");
            assertNoTimerAlarm(fixture);
            assertNull(checkpointTimer(fixture, canceled));
        }
    }

    private static CookingTimer checkpointTimer(Fixture fixture, CookingTimer alarm) throws Exception {
        String boot = CookingTimerNotifications.bootId(fixture.app);
        assertNotNull(boot);
        return fixture.graph.ioExecutor.submit(() -> CookingTimerAlarmReceiver.matchingTimer(
                fixture.graph.cookingSessionStore.read(boot, alarm.deadlineElapsedMillis - 1),
                boot, alarm.sessionId, alarm.stepId, alarm.deadlineElapsedMillis)).get(5, TimeUnit.SECONDS);
    }

    @Test public void backgroundAlarmPostsOnceAndOpensTheSameSession() throws Exception {
        assumeTrue("Enable the notification smoke test explicitly", "1".equals(
                InstrumentationRegistry.getArguments().getString("timerNotificationSmoke")));
        try (Fixture fixture = new Fixture(5);
             ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class)) {
            NotificationManager manager = fixture.app.getSystemService(NotificationManager.class);
            assertTrue(manager.areNotificationsEnabled());
            assertTrue(androidx.core.app.AlarmManagerCompat.canScheduleExactAlarms(
                    fixture.app.getSystemService(AlarmManager.class)));
            manager.cancelAll();
            openDetail();
            tap("Bắt đầu nấu");
            tap("Hoàn thành bước");
            tap("Hẹn giờ 5 giây");
            tap("Bắt đầu");
            tap("Tạm dừng");
            assertNoTimerAlarm(fixture);
            tap("Tiếp tục");
            tap("Đặt lại");
            assertNoTimerAlarm(fixture);
            tap("Bắt đầu");
            CookingTimer running = currentTimer(activity, fixture);
            CookingSession original = session(activity, fixture);
            runShell("input keyevent KEYCODE_HOME");

            await(() -> assertEquals(1, manager.getActiveNotifications().length));
            StatusBarNotification notification = manager.getActiveNotifications()[0];
            String title = "Đã hết giờ · " + original.snapshot.recipeTitle;
            assertEquals(title, notification.getNotification().extras.getString(android.app.Notification.EXTRA_TITLE));
            assertTrue(notification.getNotification().extras.getString(android.app.Notification.EXTRA_TEXT)
                    .startsWith("Bước 2"));
            new CookingTimerNotifications(fixture.app).post(original, running,
                    CookingTimerNotifications.bootId(fixture.app));
            assertEquals(notification.getPostTime(), manager.getActiveNotifications()[0].getPostTime());

            android.app.UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
            android.accessibilityservice.AccessibilityServiceInfo service = automation.getServiceInfo();
            service.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            automation.setServiceInfo(service);
            int width = fixture.app.getResources().getDisplayMetrics().widthPixels;
            runShell("input swipe " + width / 2 + " 5 " + width / 2 + " " + width + " 400");
            captureTimer("notification");
            Rect bounds = new Rect();
            await(() -> {
                for (android.view.accessibility.AccessibilityWindowInfo window : automation.getWindows()) {
                    AccessibilityNodeInfo root = window.getRoot();
                    if (root == null) continue;
                    java.util.List<AccessibilityNodeInfo> labels = root.findAccessibilityNodeInfosByText(title);
                    if (labels.isEmpty()) continue;
                    labels.get(0).getBoundsInScreen(bounds);
                    if (!bounds.isEmpty()) return;
                }
                assertFalse(bounds.isEmpty());
            });
            captureTimer("notification");
            runShell("input tap " + bounds.centerX() + " " + bounds.centerY());
            awaitWindowFocus(activity);
            assertEquals(original.snapshot.sessionId, session(activity, fixture).snapshot.sessionId);
            visible("00:00");
            tap("Về bước nấu");
            visible("Bước 2 / 4");
            tap("Hẹn giờ 5 giây");
            tap("Đặt lại");
            tap("Bắt đầu");
            tap("Hủy hẹn giờ");
            assertNoTimerAlarm(fixture);
            assertEquals(0, manager.getActiveNotifications().length);
        }
    }

    private static androidx.test.espresso.ViewAction clickByAccessibility() {
        return new androidx.test.espresso.ViewAction() {
            @Override public org.hamcrest.Matcher<android.view.View> getConstraints() {
                return allOf(isDisplayed(), isEnabled(), isClickable());
            }

            @Override public String getDescription() { return "Activate visible button by accessibility"; }

            @Override public void perform(androidx.test.espresso.UiController controller, android.view.View view) {
                assertTrue(view.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null));
                controller.loopMainThreadUntilIdle();
            }
        };
    }

    private static void assertNoTimerAlarm(Fixture fixture) throws Exception {
        fixture.graph.ioExecutor.submit(() -> {}).get(5, TimeUnit.SECONDS);
        assertNull(PendingIntent.getBroadcast(fixture.app, 0,
                new Intent(fixture.app, CookingTimerAlarmReceiver.class),
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE));
    }

    @Test public void removalDuringCookingKeepsCurrentSnapshotThenCancelReturnsToRemovedDetail() throws Exception {
        try (Fixture fixture = new Fixture();
             ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class)) {
            openDetail();
            tap("Bắt đầu nấu");
            visible("Bước 1 / 4");
            CookingSession.Snapshot started = session(activity, fixture).snapshot;
            fixture.nextSnapshot.set(REMOVAL);
            assertEquals(ApplyResult.APPLIED, fixture.graph.catalogSync.refresh().get(8, TimeUnit.SECONDS));
            tap("Hoàn thành bước");
            visible("Bước 2 / 4");
            assertSame(started, session(activity, fixture).snapshot);
            onView(withContentDescription("Tạm dừng")).perform(click());
            tap("Kết thúc phiên nấu");
            visible("Kết thúc phiên nấu?");
            capture("05-cancel-confirmation");
            tap("Kết thúc");
            visible("Công thức đã được gỡ");
            onView(withText("Bắt đầu nấu")).check(doesNotExist());
            fixture.verifyPersonalData();
        }
    }

    private static void openDetail() {
        visible("Món canh");
        tap("Món canh");
        tap("Canh chua cá");
        visible("2 người");
    }

    private static void tap(String text) {
        visible(text);
        onView(withText(text)).perform(click());
    }

    private static void visible(String text) {
        await(() -> onView(withText(text)).check(matches(isDisplayed())));
    }

    private static Runnable recipePhoto() {
        return () -> onView(withContentDescription("Ảnh món Canh chua cá")).check(matches(isDisplayed()));
    }

    private static void finishSteps() {
        for (int step = 1; step < 4; step++) tap("Hoàn thành bước");
        tap("Hoàn thành món");
    }

    private static void await(Runnable assertion) {
        long deadline = SystemClock.elapsedRealtime() + 7000;
        while (true) {
            try {
                assertion.run();
                return;
            } catch (NoMatchingViewException | AssertionError error) {
                if (SystemClock.elapsedRealtime() >= deadline) throw error;
                SystemClock.sleep(40);
            }
        }
    }

    private static void awaitWindowFocus(ActivityScenario<MainActivity> activity) {
        long limit = SystemClock.elapsedRealtime() + 5000;
        AtomicBoolean focused = new AtomicBoolean();
        do {
            activity.onActivity(host -> focused.set(host.getWindow().getDecorView().hasWindowFocus()));
            if (focused.get()) return;
            SystemClock.sleep(25);
        } while (SystemClock.elapsedRealtime() < limit);
        fail("Cooking window did not regain input focus");
    }

    private static void homeAndReopen(long waitMillis) throws IOException {
        runShell("input keyevent KEYCODE_HOME");
        SystemClock.sleep(waitMillis);
        String result = runShell("am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "
                + "-n com.example.myapplication/.presentation.main.MainActivity");
        assertTrue(result, result.contains("Status: ok"));
    }

    private static String runShell(String command) throws IOException {
        ParcelFileDescriptor descriptor = InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .executeShellCommand(command);
        try (InputStream input = new ParcelFileDescriptor.AutoCloseInputStream(descriptor);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[1024];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static CookingSession session(ActivityScenario<MainActivity> activity, Fixture fixture) {
        AtomicReference<CookingSession> current = new AtomicReference<>();
        activity.onActivity(host -> current.set(model(host, fixture).state().getValue().session));
        assertNotNull(current.get());
        return current.get();
    }

    private static CookingTimer currentTimer(ActivityScenario<MainActivity> activity, Fixture fixture) {
        AtomicReference<CookingTimer> timer = new AtomicReference<>();
        activity.onActivity(host -> timer.set(model(host, fixture).currentTimer()));
        return timer.get();
    }

    private static long remaining(ActivityScenario<MainActivity> activity, Fixture fixture) {
        AtomicLong remaining = new AtomicLong();
        activity.onActivity(host -> {
            CookingSessionViewModel model = model(host, fixture);
            remaining.set(model.remainingMillis(model.currentTimer()));
        });
        return remaining.get();
    }

    private static CookingSessionViewModel model(MainActivity host, Fixture fixture) {
        return new ViewModelProvider(host, new AppViewModelFactory(fixture.app)).get(CookingSessionViewModel.class);
    }

    private static void captureTimer(String name) throws IOException {
        capture("timerCapture", "n2-13-timer-", name);
    }

    private static void capture(String name) throws IOException {
        capture("cookingCapture", "n2-13-cooking-", name);
    }

    private static void capture(String argument, String prefix, String name) throws IOException {
        if (!"1".equals(InstrumentationRegistry.getArguments().getString(argument))) return;
        OfflineTestApplication app = ApplicationProvider.getApplicationContext();
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        SystemClock.sleep(160);
        Bitmap screenshot = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        assertNotNull(screenshot);
        try (FileOutputStream stream = new FileOutputStream(new File(app.getCacheDir(), prefix + name + ".png"))) {
            if (!screenshot.compress(Bitmap.CompressFormat.PNG, 100, stream)) throw new IOException(name);
        } finally {
            screenshot.recycle();
        }
    }

    private static String approvedFixture() throws IOException {
        try (InputStream input = InstrumentationRegistry.getInstrumentation().getContext().getAssets()
                .open("catalog/cooking-session-v1.json")) {
            return new String(readBytes(input), StandardCharsets.UTF_8);
        }
    }

    private static byte[] readBytes(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        return output.toByteArray();
    }

    private static final class Fixture implements AutoCloseable {
        final OfflineTestApplication app = ApplicationProvider.getApplicationContext();
        final String namespace = "n210-" + UUID.randomUUID();
        final RecipeCatalogDbHelper catalog = new RecipeCatalogDbHelper(app, namespace + "-catalog.db");
        final PersonalDataDbHelper personal = new PersonalDataDbHelper(app, namespace + "-personal.db");
        final AtomicReference<String> nextSnapshot = new AtomicReference<>();
        final AppContainer graph;

        Fixture() throws Exception { this(300); }

        Fixture(int timerDuration) throws Exception { this(timerDuration, false, false); }

        Fixture(int timerDuration, boolean longInstruction, boolean twoMeals) throws Exception {
            LocalRecipeCatalogRepository local = new LocalRecipeCatalogRepository(catalog);
            String json = approvedFixture();
            if (timerDuration != 300) json = json.replace("\"durationSeconds\": 300",
                    "\"durationSeconds\": " + timerDuration);
            if (longInstruction) json = json.replace("Rửa, để ráo và cắt miếng.", LONG_INSTRUCTION);
            if (twoMeals) {
                JSONObject snapshot = new JSONObject(json);
                JSONObject recipes = snapshot.getJSONObject("recipes");
                JSONObject second = new JSONObject(recipes.getJSONObject(RECIPE_ID).toString());
                second.put("title", SECOND_RECIPE_TITLE);
                recipes.put(SECOND_RECIPE_ID, second);
                json = snapshot.toString();
            }
            local.applySnapshot(json);
            nextSnapshot.set(json);
            Recipe saved = local.findById(RECIPE_ID).recipe;
            personal.addFavorite(saved);
            personal.saveNote(saved, "Ghi chú có sẵn");
            personal.addMealPlanRecipe(saved, 6);
            if (twoMeals) personal.addMealPlanRecipe(local.findById(SECOND_RECIPE_ID).recipe, 4);
            assertTrue(personal.saveCookingLog(null, saved, 1795543600000L, 6, 25, 5, "Nhật ký có sẵn", null));
            graph = new AppContainer(app, nextSnapshot::get, uri -> {
                if (!uri.getPath().endsWith("/recipe-0001/cover-v1.jpg")) throw new IOException("fixture offline");
                try (InputStream input = app.getResources().openRawResource(R.drawable.recipe_canh_chua)) {
                    return readBytes(input);
                }
            },
                    new File(app.getCacheDir(), namespace), local, new LocalPersonalDataRepository(app, personal),
                    new MutableLiveData<>(false), namespace);
            app.injectContainer(graph);
        }

        void verifyPersonalData() {
            assertTrue(personal.isFavorite(RECIPE_ID));
            assertEquals("Ghi chú có sẵn", personal.getNote(RECIPE_ID));
            assertEquals(1, personal.getCookingLogs(RECIPE_ID).size());
            assertEquals("Nhật ký có sẵn", personal.getCookingLogs(RECIPE_ID).get(0).adjustmentNote);
            assertEquals(6, personal.getMealPlanRecipes().stream()
                    .filter(planned -> RECIPE_ID.equals(planned.recipe.id)).findFirst().get().servings);
        }

        @Override public void close() throws InterruptedException {
            app.injectContainer(null);
            graph.ioExecutor.shutdown();
            graph.ioExecutor.awaitTermination(5, TimeUnit.SECONDS);
            catalog.close();
            personal.close();
            app.deleteDatabase(namespace + "-catalog.db");
            app.deleteDatabase(namespace + "-personal.db");
            app.deleteSharedPreferences(namespace);
        }
    }
}
