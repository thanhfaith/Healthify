package com.thanhfaith.healthify;

import android.app.AlertDialog;
import android.text.InputType;
import android.text.TextUtils;
import android.text.method.DigitsKeyListener;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.view.ViewCompat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static com.thanhfaith.healthify.JournalDatabase.Workout;

final class WorkoutJournal {
    private final MainActivity activity;
    private final JournalScreen journal;
    private final JournalDatabase.WorkoutDao dao;
    private final String uid;
    private final LinearLayout items;

    WorkoutJournal(MainActivity activity, JournalScreen journal, JournalDatabase.WorkoutDao dao,
                   String uid) {
        this.activity = activity;
        this.journal = journal;
        this.dao = dao;
        this.uid = uid;
        items = activity.findViewById(R.id.workout_entries);
        ViewCompat.setAccessibilityHeading(activity.findViewById(R.id.workouts_heading), true);
        activity.findViewById(R.id.add_workout).setOnClickListener(view ->
                showEditor(journal.day(), null));
    }

    Day read(String day) {
        List<Workout> entries = dao.entries(uid, day);
        long burned = 0;
        for (Workout entry : entries) {
            burned += entry.calories;
        }
        return new Day(entries, burned);
    }

    void clear() {
        items.removeAllViews();
    }

    void render(Day day) {
        for (Workout entry : day.entries) {
            View row = activity.getLayoutInflater().inflate(R.layout.workout_row, items, false);
            ((TextView) row.findViewById(R.id.workout_name)).setText(entry.name);
            ((TextView) row.findViewById(R.id.workout_details)).setText(details(entry));
            View edit = row.findViewById(R.id.edit_workout);
            edit.setContentDescription(activity.getString(R.string.workout_edit_description, entry.name));
            edit.setOnClickListener(view -> showEditor(entry.day, entry));
            View delete = row.findViewById(R.id.delete_workout);
            delete.setContentDescription(activity.getString(R.string.workout_delete_description, entry.name));
            delete.setOnClickListener(view -> confirmDelete(entry));
            items.addView(row);
        }
    }

    private String details(Workout entry) {
        List<String> details = new ArrayList<>();
        if (entry.minutes > 0) {
            details.add(activity.getResources().getQuantityString(
                    R.plurals.workout_minutes, entry.minutes, entry.minutes));
        }
        if (entry.meters > 0) {
            details.add(activity.getString(R.string.workout_distance_format, kilometers(entry.meters)));
        }
        details.add(activity.getString(R.string.workout_burned_format,
                activity.getString(R.string.journal_total, entry.calories)));
        return TextUtils.join(" · ", details);
    }

    private void showEditor(String day, Workout entry) {
        View form = activity.getLayoutInflater().inflate(R.layout.dialog_workout, null);
        EditText name = form.findViewById(R.id.workout_input_name);
        EditText duration = form.findViewById(R.id.workout_input_duration);
        EditText distance = form.findViewById(R.id.workout_input_distance);
        EditText calories = form.findViewById(R.id.workout_input_calories);
        Button date = form.findViewById(R.id.workout_input_day);
        journal.bindDateField(date, day);
        distance.setKeyListener(DigitsKeyListener.getInstance("0123456789,."));
        distance.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);

        if (entry != null) {
            name.setText(entry.name);
            duration.setText(entry.minutes == 0 ? "" : String.valueOf(entry.minutes));
            distance.setText(entry.meters == 0 ? "" : kilometers(entry.meters));
            calories.setText(String.valueOf(entry.calories));
        }

        AlertDialog editor = journal.showDialog(new AlertDialog.Builder(activity)
                .setTitle(entry == null ? R.string.workout_add : R.string.workout_edit)
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null));
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            Workout workout = new Workout();
            workout.uid = uid;
            workout.day = (String) date.getTag();
            workout.name = name.getText().toString().trim();
            if (workout.name.isEmpty()) {
                showError(name, R.string.required);
                return;
            }
            if (duration.length() != 0) {
                workout.minutes = JournalScreen.readQuantity(duration);
                if (workout.minutes <= 0) {
                    showError(duration, R.string.workout_invalid_duration);
                    return;
                }
            }
            workout.meters = readDistance(distance.getText().toString());
            if (workout.meters < 0) {
                showError(distance, R.string.workout_invalid_distance);
                return;
            }
            if (workout.minutes == 0 && workout.meters == 0) {
                showError(duration, R.string.workout_measure_hint);
                return;
            }
            workout.calories = JournalScreen.readQuantity(calories);
            if (workout.calories < 0) {
                showError(calories, R.string.workout_invalid_calories);
                return;
            }
            journal.write(editor, () -> {
                if (entry == null) {
                    dao.insert(workout);
                } else {
                    dao.edit(uid, entry.id, workout.day, workout.name,
                            workout.minutes, workout.meters, workout.calories);
                }
            });
        });
    }

    private void confirmDelete(Workout entry) {
        AlertDialog dialog = journal.showDialog(new AlertDialog.Builder(activity)
                .setMessage(activity.getString(R.string.workout_delete_confirmation, entry.name))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, null));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> journal.write(dialog, () -> dao.delete(uid, entry.id)));
    }

    private void showError(EditText field, int message) {
        field.requestFocus();
        field.setError(activity.getString(message));
    }

    private static String kilometers(int meters) {
        return BigDecimal.valueOf(meters, 3).stripTrailingZeros().toPlainString().replace('.', ',');
    }

    private static int readDistance(String input) {
        if (input.isEmpty()) {
            return 0;
        }
        try {
            BigDecimal kilometers = new BigDecimal(input.replace(',', '.'));
            if (kilometers.scale() > 3) {
                return -1;
            }
            int meters = kilometers.movePointRight(3).intValueExact();
            return meters > 0 ? meters : -1;
        } catch (ArithmeticException | NumberFormatException error) {
            return -1;
        }
    }

    record Day(List<Workout> entries, long burned) {}
}
