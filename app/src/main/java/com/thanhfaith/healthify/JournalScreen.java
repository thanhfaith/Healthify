package com.thanhfaith.healthify;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.view.ViewCompat;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;

import static com.thanhfaith.healthify.JournalDatabase.Goal;
import static com.thanhfaith.healthify.JournalDatabase.Meal;

final class JournalScreen {
    private static final Locale VIETNAMESE = Locale.forLanguageTag("vi-VN");

    private final MainActivity activity;
    private final JournalDatabase database;
    private final WaterJournal water;
    private final WorkoutJournal workouts;
    private final MealEditor mealEditor;
    private final String uid;
    private String historyDay;
    private String displayedWeek;
    private AlertDialog dialog;
    private DatePickerDialog datePicker;
    private boolean closed;
    private int revision;

    JournalScreen(MainActivity activity, String uid, String historyDay) {
        this.activity = activity;
        this.uid = uid;
        this.historyDay = historyDay;
        database = JournalDatabase.open(activity);
        water = new WaterJournal(activity, this, database.water(), uid);
        workouts = new WorkoutJournal(activity, this, database.workouts(), uid);
        mealEditor = new MealEditor(activity, this, database.journal(), uid);
        activity.findViewById(R.id.add_meal).setOnClickListener(view ->
                mealEditor.add(day(), null));
        activity.findViewById(R.id.open_meal_templates).setOnClickListener(view ->
                mealEditor.chooseTemplate(view, day()));
        activity.findViewById(R.id.show_history).setOnClickListener(view ->
                chooseDate(day(), this::selectDay));
        activity.findViewById(R.id.show_today).setOnClickListener(view -> selectDay(todayKey()));
    }

    String historyDay() {
        return historyDay;
    }

    String day() {
        return historyDay == null ? todayKey() : historyDay;
    }

    void reviewEstimate(String day, List<JournalDatabase.Dish> dishes) {
        mealEditor.reviewEstimate(day, dishes);
    }

    void close() {
        closed = true;
        if (dialog != null) {
            dialog.dismiss();
        }
        if (datePicker != null) {
            datePicker.dismiss();
        }
    }

    void selectDay(String day) {
        historyDay = day.equals(todayKey()) ? null : day;
        refresh();
    }

    void refresh() {
        String day = day();
        boolean viewingToday = day.equals(todayKey());
        int load = ++revision;
        TextView status = activity.findViewById(R.id.meal_list_status);
        ((TextView) activity.findViewById(R.id.journal_title))
                .setText(viewingToday ? R.string.today : R.string.history);
        Calendar date = calendarFor(day);
        ((TextView) activity.findViewById(R.id.journal_day)).setText(
                new SimpleDateFormat("EEEE, dd/MM/yyyy", VIETNAMESE).format(date.getTime()));
        activity.findViewById(R.id.show_today)
                .setVisibility(viewingToday ? View.GONE : View.VISIBLE);
        renderWeek(day, date);
        water.prepareForDay(day);
        workouts.clear();
        ((LinearLayout) activity.findViewById(R.id.meal_list)).removeAllViews();
        ((TextView) activity.findViewById(R.id.journal_total)).setText(R.string.journal_total_pending);
        ((TextView) activity.findViewById(R.id.journal_goal)).setText("");
        activity.findViewById(R.id.journal_workout_burned).setVisibility(View.GONE);
        activity.findViewById(R.id.journal_remaining).setVisibility(View.GONE);
        activity.findViewById(R.id.journal_goal_progress).setVisibility(View.GONE);
        activity.findViewById(R.id.set_goal).setEnabled(false);
        status.setVisibility(View.VISIBLE);
        status.setText(R.string.journal_loading);
        JournalDatabase.IO.execute(() -> {
            try {
                Snapshot snapshot = database.runInTransaction(() -> new Snapshot(
                        database.journal().meals(uid, day),
                        database.journal().total(uid, day), database.journal().goal(uid),
                        water.read(day), workouts.read(day)));
                activity.runOnUiThread(() -> {
                    if (active() && revision == load) {
                        render(snapshot, day);
                    }
                });
            } catch (RuntimeException error) {
                activity.runOnUiThread(() -> {
                    if (active() && revision == load) {
                        status.setText(R.string.journal_read_error);
                    }
                });
            }
        });
    }

    private void renderWeek(String selectedDay, Calendar date) {
        HorizontalScrollView strip = activity.findViewById(R.id.journal_week);
        LinearLayout days = activity.findViewById(R.id.journal_week_days);
        moveToMonday(date);
        String monday = dayKey(date);
        if (!monday.equals(displayedWeek)) {
            displayedWeek = monday;
            days.removeAllViews();
            String[] weekdayLabels = activity.getResources().getStringArray(R.array.journal_weekdays);
            SimpleDateFormat accessibleDate = new SimpleDateFormat("EEEE, dd/MM/yyyy", VIETNAMESE);

            for (int offset = 0; offset < 7; offset++) {
                String key = dayKey(date);
                String weekday = weekdayLabels[date.get(Calendar.DAY_OF_WEEK) - 1];
                SpannableString label = new SpannableString(
                        weekday + "\n" + date.get(Calendar.DAY_OF_MONTH));
                label.setSpan(new RelativeSizeSpan(1.4f), weekday.length() + 1, label.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                Button button = (Button) activity.getLayoutInflater()
                        .inflate(R.layout.journal_day_button, days, false);
                button.setText(label);
                button.setContentDescription(accessibleDate.format(date.getTime()));
                button.setTag(key);
                button.setOnClickListener(view -> selectDay(key));
                days.addView(button);
                date.add(Calendar.DAY_OF_MONTH, 1);
            }
        }
        for (int i = 0; i < days.getChildCount(); i++) {
            View button = days.getChildAt(i);
            boolean selected = selectedDay.equals(button.getTag());
            button.setSelected(selected);
            if (selected) {
                strip.post(() -> {
                    if (button.isSelected() && button.getParent() == days) {
                        int center = button.getLeft() + button.getWidth() / 2;
                        strip.smoothScrollTo(center - strip.getWidth() / 2, 0);
                    }
                });
            }
        }
    }

    private void render(Snapshot snapshot, String day) {
        water.render(snapshot.water);
        workouts.render(snapshot.workouts);
        TextView status = activity.findViewById(R.id.meal_list_status);
        status.setText(R.string.journal_empty);
        status.setVisibility(snapshot.meals.isEmpty() ? View.VISIBLE : View.GONE);
        ((TextView) activity.findViewById(R.id.journal_total))
                .setText(activity.getString(R.string.journal_total, snapshot.total));
        TextView burned = activity.findViewById(R.id.journal_workout_burned);
        burned.setText(activity.getString(R.string.journal_burned,
                activity.getString(R.string.journal_total, snapshot.workouts.burned())));
        burned.setVisibility(View.VISIBLE);
        Goal goal = snapshot.goal;
        ((TextView) activity.findViewById(R.id.journal_goal)).setText(goal == null
                ? activity.getString(R.string.journal_no_goal)
                : activity.getString(goal.calculated ? R.string.journal_calculated_goal : R.string.journal_goal,
                        goal.calories));
        Button setGoal = activity.findViewById(R.id.set_goal);
        setGoal.setText(goal == null ? R.string.set_goal : R.string.journal_edit_goal);
        setGoal.setEnabled(true);
        ProgressBar progress = activity.findViewById(R.id.journal_goal_progress);
        if (goal != null) {
            long intake = goal.intakeForGoal(snapshot.total, snapshot.workouts.burned());
            long remaining = goal.calories - intake;
            TextView balance = activity.findViewById(R.id.journal_remaining);
            int balanceLabel = remaining < 0 ? R.string.journal_over_goal : R.string.journal_remaining;
            balance.setText(activity.getString(balanceLabel,
                    activity.getString(R.string.journal_total, Math.abs(remaining))));
            balance.setTextColor(activity.getColor(remaining < 0 ? R.color.error : R.color.primary));
            balance.setVisibility(View.VISIBLE);
            progress.setMax(goal.calories);
            progress.setProgress((int) Math.max(0, Math.min(intake, goal.calories)));
            progress.setVisibility(View.VISIBLE);
        }

        EnumMap<MealCategory, List<Meal>> grouped = new EnumMap<>(MealCategory.class);
        for (MealCategory category : MealCategory.values()) {
            grouped.put(category, new ArrayList<>());
        }
        for (Meal meal : snapshot.meals) {
            grouped.get(MealCategory.fromStoredValue(meal.category)).add(meal);
        }
        LinearLayout list = activity.findViewById(R.id.meal_list);
        for (MealCategory category : MealCategory.values()) {
            List<Meal> meals = grouped.get(category);
            if (category != MealCategory.UNCLASSIFIED || !meals.isEmpty()) {
                renderGroup(list, category, meals, day);
            }
        }
    }

    private void renderGroup(LinearLayout list, MealCategory category, List<Meal> meals, String day) {
        View group = activity.getLayoutInflater().inflate(R.layout.meal_group, list, false);
        String label = activity.getString(category.label);
        ImageView icon = group.findViewById(R.id.meal_group_icon);
        icon.setImageResource(category.icon);
        TextView title = group.findViewById(R.id.meal_group_title);
        title.setText(label);
        ViewCompat.setAccessibilityHeading(title, true);
        Button add = group.findViewById(R.id.add_group_meal);
        if (category == MealCategory.UNCLASSIFIED) {
            add.setVisibility(View.GONE);
        } else {
            add.setContentDescription(activity.getString(R.string.meal_group_add, label));
            add.setOnClickListener(view -> mealEditor.add(day, category));
        }

        LinearLayout items = group.findViewById(R.id.meal_group_items);
        long total = 0;
        for (Meal meal : meals) {
            total += meal.calories;
            View row = activity.getLayoutInflater().inflate(R.layout.meal_row, items, false);
            ((TextView) row.findViewById(R.id.meal_name)).setText(mealTitle(meal));
            ((TextView) row.findViewById(R.id.meal_details))
                    .setText(meal.itemCount == 1
                            ? activity.getString(R.string.meal_details, meal.portion, meal.calories)
                            : activity.getString(R.string.journal_total, meal.calories));
            row.findViewById(R.id.open_meal_detail).setOnClickListener(view ->
                    mealEditor.detail(view, meal));
            row.findViewById(R.id.edit_meal).setOnClickListener(view ->
                    mealEditor.edit(view, meal, category));
            row.findViewById(R.id.delete_meal).setOnClickListener(view -> confirmDelete(meal));
            items.addView(row);
        }
        if (!meals.isEmpty()) {
            TextView subtotal = group.findViewById(R.id.meal_group_total);
            subtotal.setText(activity.getString(R.string.journal_total, total));
            subtotal.setVisibility(View.VISIBLE);
        }
        list.addView(group);
    }

    private String mealTitle(Meal meal) {
        return meal.itemCount == 1 ? meal.name
                : activity.getString(R.string.meal_multiple_title, meal.name, meal.itemCount - 1);
    }

    private void confirmDelete(Meal meal) {
        AlertDialog confirmation = showDialog(new AlertDialog.Builder(activity)
                .setMessage(activity.getString(R.string.delete_confirmation, mealTitle(meal)))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, null));
        confirmation.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view ->
                write(confirmation, () -> database.journal().delete(uid, meal.id)));
    }

    AlertDialog showDialog(AlertDialog.Builder builder) {
        dialog = builder.show();
        return dialog;
    }

    boolean hasOpenDialog() {
        return dialog != null && dialog.isShowing();
    }

    void write(AlertDialog editor, Runnable mutation) {
        write(editor, mutation, () -> {});
    }

    void write(AlertDialog editor, Runnable mutation, Runnable afterSave) {
        if (!active()) {
            return;
        }
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        editor.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
        editor.setCancelable(false);
        enqueueWrite(mutation, () -> {
            editor.dismiss();
            afterSave.run();
        }, () -> {
            editor.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
            editor.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);
            editor.setCancelable(true);
        });
    }

    void writeQuickly(View button, Runnable mutation) {
        if (!active() || !button.isEnabled()) {
            return;
        }
        button.setEnabled(false);
        enqueueWrite(mutation, () -> button.setEnabled(true), () -> button.setEnabled(true));
    }

    private void enqueueWrite(Runnable mutation, Runnable onSuccess, Runnable onFailure) {
        JournalDatabase.IO.execute(() -> {
            try {
                if (!activity.hasSession(uid)) {
                    return;
                }
                mutation.run();
                activity.runOnUiThread(() -> {
                    if (active()) {
                        onSuccess.run();
                        refresh();
                    }
                });
            } catch (RuntimeException error) {
                activity.runOnUiThread(() -> {
                    if (active()) {
                        onFailure.run();
                        Toast.makeText(activity, R.string.journal_write_error, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    boolean active() {
        return !closed && !activity.isFinishing() && activity.hasSession(uid);
    }

    void bindDateField(Button button, String day) {
        button.setTag(day);
        button.setText(dayLabel(day));
        button.setOnClickListener(view -> chooseDate((String) button.getTag(), selected -> {
            button.setTag(selected);
            button.setText(dayLabel(selected));
        }));
    }

    private void chooseDate(String day, DateSelected onSelected) {
        Calendar date = calendarFor(day);
        datePicker = new DatePickerDialog(activity, (view, year, month, dateOfMonth) -> {
            if (active()) {
                onSelected.accept(String.format(Locale.ROOT, "%04d-%02d-%02d",
                        year, month + 1, dateOfMonth));
            }
        }, date.get(Calendar.YEAR), date.get(Calendar.MONTH), date.get(Calendar.DAY_OF_MONTH));
        datePicker.show();
    }

    static void moveToMonday(Calendar date) {
        int daysSinceMonday = (date.get(Calendar.DAY_OF_WEEK) + 5) % 7;
        date.add(Calendar.DAY_OF_MONTH, -daysSinceMonday);
    }

    private static Calendar calendarFor(String day) {
        String[] parts = day.split("-");
        Calendar date = Calendar.getInstance(Locale.ROOT);
        date.clear();
        date.set(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]) - 1,
                Integer.parseInt(parts[2]));
        return date;
    }

    static String todayKey() {
        return dayKey(Calendar.getInstance(Locale.ROOT));
    }

    static String dayKey(Calendar day) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(day.getTime());
    }

    private static String dayLabel(String day) {
        try {
            return new SimpleDateFormat("dd/MM/yyyy", Locale.ROOT)
                    .format(new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(day));
        } catch (ParseException error) {
            return day;
        }
    }

    static int readQuantity(EditText field) {
        try {
            int value = Integer.parseInt(field.getText().toString().trim());
            return value >= 0 && value <= 99_999 ? value : -1;
        } catch (NumberFormatException error) {
            return -1;
        }
    }

    private record Snapshot(List<Meal> meals, long total, Goal goal, WaterJournal.Day water,
                            WorkoutJournal.Day workouts) {}

    private interface DateSelected {
        void accept(String day);
    }
}
