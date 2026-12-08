package com.thanhfaith.healthify;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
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
        activity.findViewById(R.id.add_meal).setOnClickListener(view ->
                editMeal(null, day(), null, false));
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
                : activity.getString(R.string.journal_goal, goal.calories));
        Button setGoal = activity.findViewById(R.id.set_goal);
        setGoal.setText(goal == null ? R.string.set_goal : R.string.journal_edit_goal);
        setGoal.setEnabled(true);
        ProgressBar progress = activity.findViewById(R.id.journal_goal_progress);
        if (goal != null) {
            long net = snapshot.total - snapshot.workouts.burned();
            long remaining = goal.calories - net;
            TextView balance = activity.findViewById(R.id.journal_remaining);
            int balanceLabel = remaining < 0 ? R.string.journal_over_goal : R.string.journal_remaining;
            balance.setText(activity.getString(balanceLabel,
                    activity.getString(R.string.journal_total, Math.abs(remaining))));
            balance.setTextColor(activity.getColor(remaining < 0 ? R.color.error : R.color.primary));
            balance.setVisibility(View.VISIBLE);
            progress.setMax(goal.calories);
            progress.setProgress((int) Math.max(0, Math.min(net, goal.calories)));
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
        TextView title = group.findViewById(R.id.meal_group_title);
        title.setText(label);
        ViewCompat.setAccessibilityHeading(title, true);
        Button add = group.findViewById(R.id.add_group_meal);
        if (category == MealCategory.UNCLASSIFIED) {
            add.setVisibility(View.GONE);
        } else {
            add.setContentDescription(activity.getString(R.string.meal_group_add, label));
            add.setOnClickListener(view -> editMeal(null, day, category, false));
        }

        LinearLayout items = group.findViewById(R.id.meal_group_items);
        long total = 0;
        for (Meal meal : meals) {
            total += meal.calories;
            View row = activity.getLayoutInflater().inflate(R.layout.meal_row, items, false);
            ((TextView) row.findViewById(R.id.meal_name)).setText(meal.name);
            ((TextView) row.findViewById(R.id.meal_details))
                    .setText(activity.getString(R.string.meal_details, meal.portion, meal.calories));
            row.findViewById(R.id.edit_meal).setOnClickListener(view ->
                    editMeal(meal, meal.day, category, false));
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

    void editMeal(Meal meal, String initialDay, MealCategory initialCategory, boolean estimate) {
        View form = activity.getLayoutInflater().inflate(R.layout.dialog_meal, null);
        Spinner category = form.findViewById(R.id.form_category);
        TextView categoryError = form.findViewById(R.id.form_category_error);
        List<MealCategory> categories = configureCategoryPicker(category, categoryError, initialCategory);
        EditText name = form.findViewById(R.id.form_name);
        EditText portion = form.findViewById(R.id.form_portion);
        EditText calories = form.findViewById(R.id.form_calories);
        Button dayButton = form.findViewById(R.id.form_day);
        bindDateField(dayButton, initialDay);

        if (meal != null) {
            name.setText(meal.name);
            portion.setText(meal.portion);
            calories.setText(String.valueOf(meal.calories));
        }
        if (estimate) {
            ((TextView) form.findViewById(R.id.form_calories_label))
                    .setText(R.string.estimated_calories);
        }
        long id = meal == null ? 0 : meal.id;
        int title = estimate ? R.string.review_estimate
                : id == 0 ? R.string.add_meal : R.string.edit_meal;
        AlertDialog editor = showDialog(new AlertDialog.Builder(activity)
                .setTitle(title).setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null));
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            Meal changed = new Meal();
            changed.uid = uid;
            changed.day = (String) dayButton.getTag();
            changed.name = name.getText().toString().trim();
            changed.portion = portion.getText().toString().trim();
            if (changed.name.isEmpty()) {
                name.setError(activity.getString(R.string.required));
                return;
            }
            if (changed.portion.isEmpty()) {
                portion.setError(activity.getString(R.string.required));
                return;
            }
            changed.calories = readQuantity(calories);
            if (changed.calories < 0) {
                calories.setError(activity.getString(R.string.invalid_meal_calories));
                return;
            }
            int position = category.getSelectedItemPosition();
            MealCategory selectedCategory = position >= 0 ? categories.get(position) : null;
            if (selectedCategory == null) {
                categoryError.setVisibility(View.VISIBLE);
                category.requestFocus();
                return;
            }
            changed.category = selectedCategory.name();
            write(editor, () -> {
                if (id == 0) {
                    database.journal().insert(changed);
                } else {
                    database.journal().edit(uid, id, changed.day, changed.name,
                            changed.portion, changed.calories, changed.category);
                }
            });
        });
    }

    private List<MealCategory> configureCategoryPicker(Spinner picker, View error,
                                                       MealCategory initialCategory) {
        List<MealCategory> categories = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        if (initialCategory == null) {
            categories.add(null);
            labels.add(activity.getString(R.string.meal_category_prompt));
        }
        for (MealCategory category : MealCategory.values()) {
            if (category != MealCategory.UNCLASSIFIED || category == initialCategory) {
                categories.add(category);
                labels.add(activity.getString(category.label));
            }
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(activity, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        picker.setAdapter(adapter);
        picker.setSelection(categories.indexOf(initialCategory));
        picker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (categories.get(position) != null) {
                    error.setVisibility(View.GONE);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        return categories;
    }

    private void confirmDelete(Meal meal) {
        AlertDialog confirmation = showDialog(new AlertDialog.Builder(activity)
                .setMessage(activity.getString(R.string.delete_confirmation, meal.name))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, null));
        confirmation.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view ->
                write(confirmation, () -> database.journal().delete(uid, meal.id)));
    }

    AlertDialog showDialog(AlertDialog.Builder builder) {
        dialog = builder.show();
        return dialog;
    }

    void write(AlertDialog editor, Runnable mutation) {
        if (!active()) {
            return;
        }
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        editor.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
        editor.setCancelable(false);
        enqueueWrite(mutation, editor::dismiss, () -> {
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

    private boolean active() {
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

    private static String todayKey() {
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
