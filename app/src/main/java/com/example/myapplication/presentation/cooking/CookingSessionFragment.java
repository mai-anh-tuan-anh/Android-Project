package com.example.myapplication.presentation.cooking;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.myapplication.BepNhaApplication;
import com.example.myapplication.R;
import com.example.myapplication.data.image.RecipeImageLoader;
import com.example.myapplication.di.AppViewModelFactory;
import com.example.myapplication.domain.model.CookingSession;
import com.example.myapplication.domain.model.CookingSession.IngredientLine;
import com.example.myapplication.domain.model.CookingTimer;
import com.google.android.material.chip.ChipGroup;

import java.math.RoundingMode;
import java.util.Locale;

/** Renders the current step, timer, paused session and completed meal. */
public final class CookingSessionFragment extends Fragment {
    public interface Host {
        void onCookingSessionExit(boolean discover);
        void onCookingSessionCompleted();
        boolean hasOtherMealsInPlan(String completedRecipeId);
        void onCookingSessionContinueMealPlan();
        void onCookingSessionRecordCompletion();
    }

    private static final int CREAM = 0xfffaf9f6;
    private static final int GREEN = 0xff326c4f;
    private static final int PALE = 0xffe8f2e9;
    private static final int TEXT = 0xff25352d;
    private static final int MUTED = 0xff58665c;
    private static final int WHITE = 0xffffffff;
    private static final int BORDER = 0xffdce4dc;
    private static final int RED = 0xffa83430;
    private static final int PALE_RED = 0xfffae8e4;
    private static final Locale VIETNAMESE = Locale.forLanguageTag("vi-VN");
    private static final String TIMER_OPEN = "timerOpen";
    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private final Runnable timerTick = this::updateTimerUi;
    private CookingSessionViewModel model;
    private RecipeImageLoader images;
    private LinearLayout root;
    private AlertDialog cancelDialog;
    private boolean timerOpen;
    private CookingTimerView timerView;
    private final androidx.activity.result.ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (root != null && timerOpen) showTimer(true);
            });

    @Override public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        timerOpen = state != null && state.getBoolean(TIMER_OPEN);
    }

    @Override public void onSaveInstanceState(@NonNull Bundle out) {
        out.putBoolean(TIMER_OPEN, timerOpen);
        super.onSaveInstanceState(out);
    }

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        BepNhaApplication application = (BepNhaApplication) requireActivity().getApplication();
        images = application.getAppContainer().recipeImageLoader;
        model = new ViewModelProvider(requireActivity(), new AppViewModelFactory(application))
                .get(CookingSessionViewModel.class);
        root = column();
        root.setBackgroundColor(CREAM);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left + dp(24), bars.top + dp(8), bars.right + dp(24), bars.bottom + dp(16));
            return insets;
        });
        return root;
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        model.state().observe(getViewLifecycleOwner(), state -> {
            render(state);
            updateTimerUi();
        });
    }

    public void handleBack() {
        if (timerOpen) {
            showTimer(false);
            return;
        }
        CookingSessionViewModel.State state = model.state().getValue();
        CookingSession session = state == null ? null : state.session;
        if (session == null) exit(false);
        else if (session.status == CookingSession.Status.ACTIVE && !state.offerResume) model.pause();
        else exit(false);
    }

    private void render(CookingSessionViewModel.State state) {
        timerView = null;
        if (state == null) return;
        root.removeAllViews();
        CookingSession session = state.session;
        if (timerOpen && model.currentTimer() != null) {
            renderTimer(session);
            return;
        }
        timerOpen = false;
        String title = "Nấu từng bước";
        if (session != null) {
            if (session.status == CookingSession.Status.PAUSED || state.offerResume) title = "Tiếp tục nấu";
            else if (session.status == CookingSession.Status.COMPLETED) title = "Hoàn thành";
            else title = session.snapshot.recipeTitle;
        }
        header(title, session != null && session.status == CookingSession.Status.ACTIVE && !state.offerResume);
        LinearLayout body = column();
        scrollable(body);
        if (session == null) {
            add(body, label(state.failure == null ? "Đang chuẩn bị phiên nấu…" : failureMessage(state.failure),
                    16, TEXT, false), 20);
            if (state.failure != null) add(root, button("Xem lại công thức", true, () -> exit(false)), 8);
            return;
        }

        switch (state.offerResume ? CookingSession.Status.PAUSED : session.status) {
            case ACTIVE:
                showStep(body, session);
                break;
            case PAUSED:
                showResume(body, session);
                break;
            case COMPLETED:
                showCompletion(body, session);
                break;
            case CANCELED:
                break;
        }
    }

    private void showStep(LinearLayout body, CookingSession session) {
        CookingSession.Step step = session.currentStep();
        LinearLayout status = new LinearLayout(requireContext());
        status.setGravity(Gravity.CENTER_VERTICAL);
        TextView position = label("Bước " + (session.stepIndex + 1) + " / " + session.snapshot.steps.size(),
                15, MUTED, true);
        status.addView(position, new LinearLayout.LayoutParams(0, -2, 1));
        status.addView(label(servings(session), 14, MUTED, false));
        add(body, status, 12);
        int total = session.snapshot.steps.size();
        progressTrack(body, total, session.stepIndex + 1, true, 6);
        add(body, label(progressText(session), 12, MUTED, false), 5);

        String imagePath = step.source.imagePath;
        if (imagePath != null && imagePath.equals(session.snapshot.recipeImagePath)) imagePath = null;
        FrameLayout photo = photo(imagePath, "Ảnh minh họa · " + step.source.title, "Chưa có ảnh bước nấu");
        addPhoto(body, photo, photoHeight(0.58f), 14);
        add(body, heading(step.source.title, 26), 16);
        TextView instruction = label(step.source.instruction, 16, MUTED, false);
        instruction.setLineSpacing(dp(3), 1);
        add(body, instruction, 7);
        add(body, label("Nguyên liệu cho bước này", 18, TEXT, true), 20);
        if (!step.ingredients.isEmpty()) {
            add(body, label("Định lượng theo cả công thức", 14, MUTED, false), 6);
            ChipGroup ingredients = new ChipGroup(requireContext());
            ingredients.setChipSpacing(dp(6));
            for (IngredientLine line : step.ingredients) {
                String name = line.name == null || line.name.trim().isEmpty() ? line.source.ingredientId : line.name;
                String amount = line.amount == null ? line.source.qualitativeNote
                        : line.amount.formatForDisplay(RoundingMode.HALF_UP, VIETNAMESE);
                if (amount == null || amount.trim().isEmpty()) amount = "Chưa có định lượng";
                TextView ingredient = label(name + " · " + amount, 14, GREEN, true);
                ingredient.setPadding(dp(11), dp(6), dp(11), dp(6));
                ingredient.setBackground(surface(PALE, 18));
                ingredients.addView(ingredient, new ChipGroup.LayoutParams(-2, -2));
            }
            add(body, ingredients, 8);
        }
        if (step.source.recipeIngredientIds.isEmpty()) {
            add(body, label("Chưa có nguyên liệu được liên kết cho bước này.", 14, MUTED, false), 6);
        } else if (step.ingredients.size() < step.source.recipeIngredientIds.size()) {
            add(body, label("Một số nguyên liệu của bước chưa có dữ liệu.", 14, MUTED, false), 6);
        }
        CookingSession.TimerInput timer = session.timerInput();
        if (timer != null) {
            TextView action = outlinedButton("Hẹn giờ " + CookingTimerView.duration(timer.durationSeconds),
                    () -> showTimer(true));
            action.setPadding(dp(12), dp(6), dp(12), dp(6));
            action.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_cooking_timer, 0, 0, 0);
            // Equal space on both sides keeps the timer label centered.
            Drawable spacer = new ColorDrawable(android.graphics.Color.TRANSPARENT);
            spacer.setBounds(0, 0, action.getCompoundDrawablesRelative()[0].getIntrinsicWidth(), 1);
            action.setCompoundDrawablesRelative(action.getCompoundDrawablesRelative()[0], null, spacer, null);
            add(body, action, 16);
        }

        LinearLayout controls = new LinearLayout(requireContext());
        TextView previous = button("Bước trước", false, model::previous);
        previous.setEnabled(session.stepIndex > 0);
        previous.setAlpha(previous.isEnabled() ? 1f : 0.55f);
        LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, -2, 1);
        left.setMarginEnd(dp(8));
        controls.addView(previous, left);
        TextView next = session.isLastStep() ? button("Hoàn thành món", true, model::complete)
                : button("Hoàn thành bước", true, model::next);
        controls.addView(next, new LinearLayout.LayoutParams(0, -2, 1.35f));
        add(footer(body), controls, 8);
    }

    private void showResume(LinearLayout body, CookingSession session) {
        addPhoto(body, cover(session), photoHeight(0.72f), 26);
        add(body, heading(session.snapshot.recipeTitle, 29), 20);
        add(body, label(servings(session), 15, MUTED, false), 5);
        add(body, label(progressText(session), 14, MUTED, false), 10);
        progressTrack(body, session.snapshot.steps.size(), session.completedSteps, false, 12);

        LinearLayout card = new LinearLayout(requireContext());
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(10), dp(10), dp(12), dp(10));
        card.setBackground(outline());
        ImageView icon = icon(R.drawable.ic_cooking_steps);
        icon.setBackground(surface(PALE, 12));
        card.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout detail = column();
        detail.setPaddingRelative(dp(14), 0, 0, 0);
        String label = session.stepIndex < session.completedSteps ? "Bước đang xem" : "Bước tiếp theo";
        add(detail, label(label, 16, TEXT, true), 0);
        add(detail, label(session.currentStep().source.title, 14, MUTED, false), 3);
        card.addView(detail, new LinearLayout.LayoutParams(0, -2, 1));
        add(body, card, 22);

        LinearLayout actions = footer(body);
        add(actions, button("Tiếp tục nấu", true, model::resume), 8);
        TextView cancel = button("Kết thúc phiên nấu", false, this::confirmCancel);
        cancel.setTextColor(RED);
        cancel.setBackground(surface(PALE_RED, 16));
        add(actions, cancel, 8);
    }

    private void showCompletion(LinearLayout body, CookingSession session) {
        int height = photoHeight(0.8f);
        FrameLayout hero = new FrameLayout(requireContext());
        hero.addView(cover(session), new FrameLayout.LayoutParams(-1, dp(height)));
        ImageView check = icon(R.drawable.ic_cooking_done);
        check.setBackground(surface(PALE, 30));
        FrameLayout.LayoutParams badge = new FrameLayout.LayoutParams(dp(60), dp(60),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hero.addView(check, badge);
        addPhoto(body, hero, height + 30, 32);
        TextView title = heading("Món đã sẵn sàng!", 29);
        title.setGravity(Gravity.CENTER);
        add(body, title, 16);
        add(body, centered(session.snapshot.recipeTitle + " · " + servings(session), 16, true), 8);
        add(body, centered(progressText(session), 14, false), 6);

        Host host = (Host) requireActivity();
        LinearLayout actions = footer(body);
        add(actions, button("Ghi lại lần nấu", false, host::onCookingSessionRecordCompletion), 8);
        if (host.hasOtherMealsInPlan(session.snapshot.recipeId)) {
            add(actions, button("Tiếp tục nấu", true, host::onCookingSessionContinueMealPlan), 8);
        } else {
            add(actions, button("Về Khám phá", true, () -> exit(true)), 8);
        }
        add(actions, outlinedButton("Xem lại công thức", () -> exit(false)), 8);
    }

    private void renderTimer(CookingSession session) {
        header("Hẹn giờ nấu", false);
        timerView = new CookingTimerView(requireContext(), session.snapshot.recipeTitle, session.stepIndex + 1,
                session.currentStep().source.title, status -> {
                    switch (status) {
                        case READY:
                        case PAUSED: model.startOrResumeTimer(); break;
                        case RUNNING: model.pauseTimer(); break;
                        case FINISHED: showTimer(false); return;
                    }
                    updateTimerUi();
                }, () -> {
                    model.resetTimer();
                    updateTimerUi();
                }, () -> {
                    model.resetTimer();
                    showTimer(false);
                });
        LinearLayout content = column();
        add(content, timerView, 0);
        if (android.os.Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(requireContext(), android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            add(content, outlinedButton("Bật thông báo hết giờ",
                    () -> notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)), 8);
        }
        scrollable(content);
    }

    private void showTimer(boolean open) {
        timerOpen = open;
        render(model.state().getValue());
        updateTimerUi();
    }

    private void updateTimerUi() {
        timerHandler.removeCallbacks(timerTick);
        if (root == null || !isResumed()) return;
        boolean running = model.refreshTimers();
        CookingTimer timer = model.currentTimer();
        if (timerView != null && timer != null) timerView.show(timer, model.remainingMillis(timer));
        CookingTimer finished;
        while ((finished = model.takeTimerCompletion()) != null) announceTimerCompletion(finished);
        if (running) timerHandler.postDelayed(timerTick, 250);
    }

    private void announceTimerCompletion(CookingTimer finished) {
        CookingSession session = model.state().getValue().session;
        for (int step = 0; step < session.snapshot.steps.size(); step++) {
            if (finished.stepId.equals(session.snapshot.steps.get(step).source.stepId)) {
                Toast.makeText(requireContext(), "Đã hết giờ · Bước " + (step + 1), Toast.LENGTH_SHORT).show();
                return;
            }
        }
    }

    @Override public void onResume() {
        super.onResume();
        updateTimerUi();
    }

    @Override public void onPause() {
        timerHandler.removeCallbacks(timerTick);
        super.onPause();
    }

    private String progressText(CookingSession session) {
        return "Đã hoàn thành " + session.completedSteps + " trong " + session.snapshot.steps.size() + " bước";
    }

    private String servings(CookingSession session) {
        return session.snapshot.servings + " người";
    }

    private void progressTrack(LinearLayout body, int total, int filled, boolean segmented, int margin) {
        int height = dp(segmented ? 5 : 8);
        LinearLayout track = new LinearLayout(requireContext());
        track.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (segmented && total <= 12) {
            for (int step = 0; step < total; step++) {
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, height, 1);
                if (step > 0) params.setMarginStart(dp(6));
                View segment = new View(requireContext());
                segment.setBackground(surface(step < filled ? GREEN : BORDER, 4));
                track.addView(segment, params);
            }
        } else {
            track.setBackground(surface(BORDER, 4));
            if (filled > 0) {
                track.setWeightSum(total);
                View completed = new View(requireContext());
                completed.setBackground(surface(GREEN, 4));
                track.addView(completed, new LinearLayout.LayoutParams(0, height, filled));
            }
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, height);
        params.topMargin = dp(margin);
        body.addView(track, params);
    }

    private void scrollable(View content) {
        ScrollView scroll = new ScrollView(requireContext());
        scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, 0, dp(10));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private LinearLayout footer(LinearLayout body) {
        // Keep all actions reachable on short landscape windows and at large font sizes.
        android.content.res.Configuration config = getResources().getConfiguration();
        return config.screenHeightDp < 470 || config.fontScale >= 1.5f ? body : root;
    }

    private int photoHeight(float aspect) {
        android.content.res.Configuration config = getResources().getConfiguration();
        return Math.min(254, Math.min(Math.round((config.screenWidthDp - 48) * aspect),
                config.screenHeightDp / 3));
    }

    private void addPhoto(LinearLayout parent, FrameLayout photo, int height, int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(height));
        params.topMargin = dp(margin);
        parent.addView(photo, params);
    }

    private FrameLayout cover(CookingSession session) {
        return photo(session.snapshot.recipeImagePath, "Ảnh món " + session.snapshot.recipeTitle,
                "Chưa có ảnh món");
    }

    private FrameLayout photo(String path, String description, String placeholder) {
        boolean hasPath = path != null && !path.trim().isEmpty();
        FrameLayout frame = new FrameLayout(requireContext());
        frame.setBackground(surface(PALE, 22));
        frame.setClipToOutline(true);
        frame.setContentDescription(hasPath ? description : placeholder);
        frame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);

        LinearLayout empty = column();
        empty.setGravity(Gravity.CENTER);
        empty.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        empty.addView(icon(R.drawable.ic_cooking_image), new LinearLayout.LayoutParams(dp(32), dp(32)));
        add(empty, centered(placeholder, 13, false), 5);
        frame.addView(empty, new FrameLayout.LayoutParams(-1, -1));
        if (hasPath) {
            ImageView image = new ImageView(requireContext()) {
                @Override public void setImageDrawable(@Nullable Drawable drawable) {
                    super.setImageDrawable(drawable);
                    empty.setVisibility(drawable == null ? View.VISIBLE : View.INVISIBLE);
                    frame.setContentDescription(drawable == null ? placeholder : description);
                }
            };
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            frame.addView(image, new FrameLayout.LayoutParams(-1, -1));
            images.bind(image, path);
        }
        return frame;
    }

    private void header(String title, boolean canPause) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton back = new ImageButton(requireContext());
        back.setImageResource(R.drawable.ic_arrow_back_outline);
        back.setImageTintList(ColorStateList.valueOf(GREEN));
        back.setBackground(surface(WHITE, 16));
        back.setContentDescription("Quay lại");
        back.setOnClickListener(v -> handleBack());
        row.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView titleView = label(title, 23, TEXT, true);
        ViewCompat.setAccessibilityHeading(titleView, true);
        titleView.setPadding(dp(12), 0, dp(8), 0);
        row.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1));
        if (canPause) {
            ImageButton pause = new ImageButton(requireContext());
            pause.setImageResource(R.drawable.ic_cooking_pause);
            pause.setBackground(surface(PALE, 16));
            pause.setContentDescription("Tạm dừng");
            pause.setOnClickListener(view -> model.pause());
            row.addView(pause, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        add(root, row, 0);
    }

    private void confirmCancel() {
        if (cancelDialog != null) return;
        cancelDialog = new AlertDialog.Builder(requireContext())
                .setTitle("Kết thúc phiên nấu?")
                .setMessage("Tiến độ của phiên này sẽ kết thúc.")
                .setNegativeButton("Tiếp tục nấu", null)
                .setPositiveButton("Kết thúc", (dialog, which) -> model.cancel())
                .create();
        cancelDialog.setOnDismissListener(dialog -> cancelDialog = null);
        cancelDialog.show();
    }

    private void exit(boolean discover) {
        ((Host) requireActivity()).onCookingSessionExit(discover);
    }

    @Override public void onDestroyView() {
        timerHandler.removeCallbacks(timerTick);
        timerView = null;
        images = null;
        if (cancelDialog != null) cancelDialog.dismiss();
        root = null;
        super.onDestroyView();
    }

    private static String failureMessage(CookingSessionViewModel.Failure failure) {
        switch (failure) {
            case REMOVED: return "Công thức đã được gỡ";
            case MISSING: return "Không tìm thấy công thức";
            case NO_STEPS: return "Công thức chưa có bước nấu.";
            case INVALID_SERVINGS: return "Không thể bắt đầu với khẩu phần đã chọn.";
            default: return "Không thể đọc kho công thức.";
        }
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(requireContext());
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private TextView button(String text, boolean primary, Runnable action) {
        TextView view = label(text, 15, primary ? WHITE : GREEN, true);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(48));
        view.setMinWidth(dp(48));
        view.setPadding(dp(8), dp(6), dp(8), dp(6));
        view.setBackground(surface(primary ? GREEN : PALE, 16));
        view.setOnClickListener(v -> action.run());
        view.setFocusable(true);
        return view;
    }

    private TextView outlinedButton(String text, Runnable action) {
        TextView view = button(text, false, action);
        view.setBackground(outline());
        return view;
    }

    private GradientDrawable outline() {
        GradientDrawable shape = surface(WHITE, 16);
        shape.setStroke(dp(1), BORDER);
        return shape;
    }

    private TextView centered(String text, int size, boolean bold) {
        TextView view = label(text, size, MUTED, bold);
        view.setGravity(Gravity.CENTER);
        return view;
    }

    private TextView heading(String text, int size) {
        TextView view = label(text, size, TEXT, true);
        view.setTypeface(Typeface.create("serif", Typeface.BOLD));
        ViewCompat.setAccessibilityHeading(view, true);
        return view;
    }

    private ImageView icon(int resource) {
        ImageView view = new ImageView(requireContext());
        view.setScaleType(ImageView.ScaleType.CENTER);
        view.setImageResource(resource);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView view = new TextView(requireContext());
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private void add(LinearLayout parent, View child, int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(margin);
        parent.addView(child, params);
    }

    private GradientDrawable surface(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
