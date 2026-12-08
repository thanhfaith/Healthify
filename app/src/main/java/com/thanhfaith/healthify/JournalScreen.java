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
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import static com.thanhfaith.healthify.JournalDatabase.Goal;
import static com.thanhfaith.healthify.JournalDatabase.Meal;

final class JournalScreen {
    private static final Locale VIETNAMESE = Locale.forLanguageTag("vi-VN");

    private final MainActivity activity;
    private final JournalDatabase database;
    private final String uid;
    private String historyDay;
    private String displayedWeek;
    private Goal goal;
    private AlertDialog dialog;
    private DatePickerDialog datePicker;
    private boolean closed;
    private int revision;

    JournalScreen(MainActivity activity, String uid, String historyDay) {
        this.activity = activity;
        this.uid = uid;
        this.historyDay = historyDay;
        database = JournalDatabase.open(activity);
        activity.findViewById(R.id.add_meal).setOnClickListener(view ->
                editMeal(null, day(), false));
        activity.findViewById(R.id.set_goal).setOnClickListener(view -> editGoal());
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

    private void selectDay(String day) {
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
        ((LinearLayout) activity.findViewById(R.id.meal_list)).removeAllViews();
        ((TextView) activity.findViewById(R.id.journal_total)).setText(R.string.journal_total_pending);
        ((TextView) activity.findViewById(R.id.journal_goal)).setText("");
        activity.findViewById(R.id.journal_goal_progress).setVisibility(View.GONE);
        activity.findViewById(R.id.set_goal).setEnabled(false);
        status.setVisibility(View.VISIBLE);
        status.setText(R.string.journal_loading);
        JournalDatabase.IO.execute(() -> {
            try {
                Snapshot snapshot = database.runInTransaction(() -> new Snapshot(
                        database.journal().meals(uid, day),
                        database.journal().total(uid, day), database.journal().goal(uid)));
                activity.runOnUiThread(() -> {
                    if (active() && revision == load) {
                        render(snapshot);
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
        int daysSinceMonday = (date.get(Calendar.DAY_OF_WEEK) + 5) % 7;
        date.add(Calendar.DAY_OF_MONTH, -daysSinceMonday);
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

    private void render(Snapshot snapshot) {
        TextView status = activity.findViewById(R.id.meal_list_status);
        status.setText(R.string.journal_empty);
        status.setVisibility(snapshot.meals.isEmpty() ? View.VISIBLE : View.GONE);
        ((TextView) activity.findViewById(R.id.journal_total))
                .setText(activity.getString(R.string.journal_total, snapshot.total));
        goal = snapshot.goal;
        ((TextView) activity.findViewById(R.id.journal_goal)).setText(goal == null
                ? activity.getString(R.string.journal_no_goal)
                : activity.getString(R.string.journal_goal, goal.calories));
        Button setGoal = activity.findViewById(R.id.set_goal);
        setGoal.setText(goal == null ? R.string.set_goal : R.string.journal_edit_goal);
        setGoal.setEnabled(true);
        ProgressBar progress = activity.findViewById(R.id.journal_goal_progress);
        if (goal != null) {
            progress.setMax(goal.calories);
            progress.setProgress((int) Math.min(snapshot.total, goal.calories));
            progress.setVisibility(View.VISIBLE);
        }

        LinearLayout list = activity.findViewById(R.id.meal_list);
        for (Meal meal : snapshot.meals) {
            View row = activity.getLayoutInflater().inflate(R.layout.meal_row, list, false);
            ((TextView) row.findViewById(R.id.meal_name)).setText(meal.name);
            ((TextView) row.findViewById(R.id.meal_details))
                    .setText(activity.getString(R.string.meal_details, meal.portion, meal.calories));
            row.findViewById(R.id.edit_meal).setOnClickListener(view ->
                    editMeal(meal, meal.day, false));
            row.findViewById(R.id.delete_meal).setOnClickListener(view -> confirmDelete(meal));
            list.addView(row);
        }
    }

    void editMeal(Meal meal, String initialDay, boolean estimate) {
        View form = activity.getLayoutInflater().inflate(R.layout.dialog_meal, null);
        EditText name = form.findViewById(R.id.form_name);
        EditText portion = form.findViewById(R.id.form_portion);
        EditText calories = form.findViewById(R.id.form_calories);
        Button dayButton = form.findViewById(R.id.form_day);
        dayButton.setTag(initialDay);
        dayButton.setText(dayLabel(initialDay));
        dayButton.setOnClickListener(view -> chooseDate((String) dayButton.getTag(), selected -> {
            dayButton.setTag(selected);
            dayButton.setText(dayLabel(selected));
        }));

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
            changed.calories = readCalories(calories);
            if (changed.calories < 0) {
                calories.setError(activity.getString(R.string.invalid_meal_calories));
                return;
            }
            write(editor, () -> {
                if (id == 0) {
                    database.journal().insert(changed);
                } else {
                    database.journal().edit(uid, id, changed.day, changed.name,
                            changed.portion, changed.calories);
                }
            });
        });
    }

    private void editGoal() {
        View form = activity.getLayoutInflater().inflate(R.layout.dialog_goal, null);
        EditText calories = form.findViewById(R.id.goal_input);
        if (goal != null) {
            calories.setText(String.valueOf(goal.calories));
        }
        AlertDialog editor = showDialog(new AlertDialog.Builder(activity)
                .setTitle(R.string.set_goal).setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null));
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            Goal changed = new Goal();
            changed.uid = uid;
            changed.calories = readCalories(calories);
            if (changed.calories <= 0) {
                calories.setError(activity.getString(R.string.invalid_goal_calories));
                return;
            }
            write(editor, () -> database.journal().saveGoal(changed));
        });
    }

    private void confirmDelete(Meal meal) {
        AlertDialog confirmation = showDialog(new AlertDialog.Builder(activity)
                .setMessage(activity.getString(R.string.delete_confirmation, meal.name))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, null));
        confirmation.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view ->
                write(confirmation, () -> database.journal().delete(uid, meal.id)));
    }

    private AlertDialog showDialog(AlertDialog.Builder builder) {
        dialog = builder.show();
        return dialog;
    }

    private void write(AlertDialog editor, Runnable mutation) {
        if (!active()) {
            return;
        }
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        editor.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
        editor.setCancelable(false);
        JournalDatabase.IO.execute(() -> {
            try {
                mutation.run();
                activity.runOnUiThread(() -> {
                    if (active()) {
                        editor.dismiss();
                        refresh();
                    }
                });
            } catch (RuntimeException error) {
                activity.runOnUiThread(() -> {
                    if (active()) {
                        editor.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                        editor.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);
                        editor.setCancelable(true);
                        Toast.makeText(activity, R.string.journal_write_error, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private boolean active() {
        return !closed && !activity.isFinishing() && activity.hasSession(uid);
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

    private static String dayKey(Calendar day) {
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

    private static int readCalories(EditText field) {
        try {
            int value = Integer.parseInt(field.getText().toString().trim());
            return value >= 0 && value <= 99_999 ? value : -1;
        } catch (NumberFormatException error) {
            return -1;
        }
    }

    private record Snapshot(List<Meal> meals, long total, Goal goal) {}

    private interface DateSelected {
        void accept(String day);
    }
}
