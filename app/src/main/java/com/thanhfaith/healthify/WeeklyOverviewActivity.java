package com.thanhfaith.healthify;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.core.view.ViewCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.thanhfaith.healthify.JournalDatabase.DailyCalories;
import com.thanhfaith.healthify.JournalDatabase.Goal;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class WeeklyOverviewActivity extends ComponentActivity {
    static final String UID = "uid";
    static final String DAY = "day";
    private static final Locale VIETNAMESE = Locale.forLanguageTag("vi-VN");
    private static final int DAYS_PER_WEEK = 7;

    private FirebaseAuth auth;
    private String uid;
    private JournalDatabase database;
    private boolean previousWeek;
    private int revision;

    private final FirebaseAuth.AuthStateListener sessionListener = firebase -> {
        if (!hasSession()) {
            finish();
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        uid = getIntent().getStringExtra(UID);
        auth = AccountAuth.configuredInstance(this);
        if (!hasSession()) {
            finish();
            return;
        }

        database = JournalDatabase.open(this);
        MainActivity.enableLightSystemBars(this);
        setContentView(R.layout.activity_weekly_overview);
        MainActivity.applyInsets(findViewById(R.id.screen));
        ViewCompat.setAccessibilityHeading(findViewById(R.id.weekly_title), true);
        findViewById(R.id.weekly_back).setOnClickListener(view -> finish());
        findViewById(R.id.weekly_retry).setOnClickListener(view -> load());
        previousWeek = state != null && state.getBoolean("previousWeek");
        RadioGroup weekChoice = findViewById(R.id.weekly_choice);
        weekChoice.check(previousWeek ? R.id.weekly_previous : R.id.weekly_current);
        weekChoice.setOnCheckedChangeListener((group, id) -> {
            previousWeek = id == R.id.weekly_previous;
            load();
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (hasSession()) {
            auth.addAuthStateListener(sessionListener);
            load();
        } else {
            finish();
        }
    }

    @Override
    protected void onStop() {
        revision++;
        if (auth != null) {
            auth.removeAuthStateListener(sessionListener);
        }
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("previousWeek", previousWeek);
        super.onSaveInstanceState(state);
    }

    private boolean hasSession() {
        FirebaseUser user = auth == null ? null : auth.getCurrentUser();
        return user != null && user.getUid().equals(uid);
    }

    private void load() {
        if (!hasSession() || isFinishing()) {
            return;
        }
        int request = ++revision;
        List<Day> days = weekDays(Calendar.getInstance(), previousWeek);
        Day first = days.get(0);
        Day last = days.get(days.size() - 1);
        ((TextView) findViewById(R.id.weekly_period))
                .setText(getString(R.string.weekly_period, first.shortDate, last.shortDate));
        ((LinearLayout) findViewById(R.id.weekly_days)).removeAllViews();
        findViewById(R.id.weekly_summary).setVisibility(View.GONE);
        showStatus(R.string.weekly_loading);

        JournalDatabase.IO.execute(() -> {
            try {
                var journal = database.journal();
                Snapshot snapshot = database.runInTransaction(() -> new Snapshot(
                        journal.weeklyCalories(uid, first.key, last.key), journal.goal(uid)));
                runOnUiThread(() -> {
                    if (canRender(request)) {
                        render(days, snapshot);
                    }
                });
            } catch (RuntimeException error) {
                runOnUiThread(() -> {
                    if (canRender(request)) {
                        showStatus(R.string.weekly_read_error);
                    }
                });
            }
        });
    }

    private boolean canRender(int request) {
        return request == revision && !isFinishing() && !isDestroyed() && hasSession();
    }

    private void showStatus(int message) {
        TextView status = findViewById(R.id.weekly_status);
        status.setText(message);
        status.setVisibility(View.VISIBLE);
        findViewById(R.id.weekly_retry)
                .setVisibility(message == R.string.weekly_read_error ? View.VISIBLE : View.GONE);
    }

    private void render(List<Day> days, Snapshot snapshot) {
        findViewById(R.id.weekly_status).setVisibility(View.GONE);
        Map<String, DailyCalories> byDay = new HashMap<>();
        for (DailyCalories calories : snapshot.days) {
            byDay.put(calories.day, calories);
        }

        long intake = 0;
        long burned = 0;
        int mealDays = 0;
        int withinGoal = 0;
        for (Day day : days) {
            DailyCalories calories = byDay.get(day.key);
            addRow(day, calories, snapshot.goal);
            if (calories == null) {
                continue;
            }
            intake += calories.intake;
            burned += calories.burned;
            if (calories.mealCount > 0) {
                mealDays++;
                if (snapshot.goal != null && remaining(snapshot.goal, calories) >= 0) {
                    withinGoal++;
                }
            }
        }

        ((TextView) findViewById(R.id.weekly_meal_days))
                .setText(getString(R.string.weekly_meal_days, mealDays));
        ((TextView) findViewById(R.id.weekly_totals)).setText(
                getString(R.string.weekly_totals, kcal(intake), kcal(burned)));
        TextView goalResult = findViewById(R.id.weekly_goal_result);
        TextView goalNote = findViewById(R.id.weekly_goal_note);
        if (snapshot.goal == null) {
            goalResult.setText(R.string.weekly_goal_unavailable);
            goalNote.setVisibility(View.GONE);
        } else {
            if (mealDays == 0) {
                goalResult.setText(R.string.weekly_no_meal_days);
            } else {
                goalResult.setText(getString(R.string.weekly_goal_days, withinGoal, mealDays));
            }
            goalNote.setText(getString(R.string.weekly_goal_note, kcal(snapshot.goal.calories)));
            goalNote.setVisibility(View.VISIBLE);
        }
        findViewById(R.id.weekly_summary).setVisibility(View.VISIBLE);
    }

    private void addRow(Day day, DailyCalories calories, Goal goal) {
        LinearLayout list = findViewById(R.id.weekly_days);
        Button row = (Button) getLayoutInflater().inflate(R.layout.weekly_day_row, list, false);
        StringBuilder label = new StringBuilder(day.label).append('\n');
        if (calories == null) {
            label.append(getString(R.string.weekly_no_data));
        } else {
            label.append(calories.mealCount > 0
                            ? getString(R.string.weekly_intake, kcal(calories.intake))
                            : getString(R.string.weekly_no_meals))
                    .append('\n').append(getString(R.string.weekly_burned, kcal(calories.burned)));
            if (calories.mealCount > 0 && goal != null) {
                long remaining = remaining(goal, calories);
                int resource = remaining < 0 ? R.string.journal_over_goal : R.string.journal_remaining;
                label.append('\n').append(getString(resource, kcal(Math.abs(remaining))));
            }
        }
        SpannableString text = new SpannableString(label);
        text.setSpan(new StyleSpan(Typeface.BOLD), 0, day.label.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        row.setText(text);
        row.setOnClickListener(view -> {
            if (hasSession()) {
                setResult(RESULT_OK, new Intent().putExtra(UID, uid).putExtra(DAY, day.key));
            }
            finish();
        });
        list.addView(row);
    }

    private String kcal(long amount) {
        return getString(R.string.journal_total, amount);
    }

    private static long remaining(Goal goal, DailyCalories calories) {
        return goal.calories - goal.intakeForGoal(calories.intake, calories.burned);
    }

    private static List<Day> weekDays(Calendar date, boolean previousWeek) {
        JournalScreen.moveToMonday(date);
        if (previousWeek) {
            date.add(Calendar.DATE, -DAYS_PER_WEEK);
        }
        SimpleDateFormat longDate = new SimpleDateFormat("EEEE, dd/MM", VIETNAMESE);
        SimpleDateFormat shortDate = new SimpleDateFormat("dd/MM/yyyy", VIETNAMESE);
        List<Day> days = new ArrayList<>(DAYS_PER_WEEK);
        for (int i = 0; i < DAYS_PER_WEEK; i++) {
            days.add(new Day(JournalScreen.dayKey(date), longDate.format(date.getTime()),
                    shortDate.format(date.getTime())));
            date.add(Calendar.DATE, 1);
        }
        return days;
    }

    private record Day(String key, String label, String shortDate) {}

    private record Snapshot(List<DailyCalories> days, Goal goal) {}
}
