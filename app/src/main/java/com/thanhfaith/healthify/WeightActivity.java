package com.thanhfaith.healthify;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.method.DigitsKeyListener;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.core.view.ViewCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.thanhfaith.healthify.JournalDatabase.WeightEntry;
import com.thanhfaith.healthify.JournalDatabase.WeightGoal;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class WeightActivity extends ComponentActivity {
    static final String UID = "uid";
    private static final int ALL = 0;
    private static final int WEEK = 7;
    private static final int MONTH = 30;
    private static final long GOAL = -1;
    private static final long NEW_ENTRY = 0;

    private FirebaseAuth auth;
    private String uid;
    private JournalDatabase database;
    private int days = WEEK;
    private int loadVersion;
    private Integer targetGrams;
    private Integer latestHeightMm;
    private AlertDialog activeDialog;
    private EditText editorInput;
    private EditText editorHeight;
    private Calendar editorDate;
    private long editorId;
    private boolean saving;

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
        setContentView(R.layout.activity_weight);
        MainActivity.applyInsets(findViewById(R.id.screen));
        ViewCompat.setAccessibilityHeading(findViewById(R.id.weight_title), true);
        ViewCompat.setAccessibilityHeading(findViewById(R.id.weight_trend_title), true);
        ViewCompat.setAccessibilityHeading(findViewById(R.id.weight_history_title), true);

        findViewById(R.id.weight_back).setOnClickListener(view -> finish());
        findViewById(R.id.add_weight).setOnClickListener(view ->
                openEditor(NEW_ENTRY, "", centimeters(latestHeightMm), System.currentTimeMillis()));
        findViewById(R.id.edit_weight_goal).setOnClickListener(view ->
                openEditor(GOAL, targetGrams == null ? "" : kilograms(targetGrams), "", 0));
        findViewById(R.id.retry_weight).setOnClickListener(view -> load());
        if (state != null) {
            days = state.getInt("days", WEEK);
        }
        RadioGroup ranges = findViewById(R.id.weight_ranges);
        ranges.check(days == ALL ? R.id.weight_all : days == MONTH ? R.id.weight_month : R.id.weight_week);
        ranges.setOnCheckedChangeListener((group, id) -> {
            days = id == R.id.weight_all ? ALL : id == R.id.weight_month ? MONTH : WEEK;
            load();
        });
        if (state != null && state.containsKey("entryId")) {
            openEditor(state.getLong("entryId"), state.getString("draft"),
                    state.getString("heightDraft", ""), state.getLong("date"));
        }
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
        if (auth != null) {
            auth.removeAuthStateListener(sessionListener);
        }
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putInt("days", days);
        if (editorInput != null && !saving) {
            state.putLong("entryId", editorId);
            state.putString("draft", editorInput.getText().toString());
            if (editorHeight != null) {
                state.putString("heightDraft", editorHeight.getText().toString());
            }
            state.putLong("date", editorDate.getTimeInMillis());
        }
        super.onSaveInstanceState(state);
    }

    private boolean hasSession() {
        FirebaseUser user = auth == null ? null : auth.getCurrentUser();
        return user != null && user.getUid().equals(uid);
    }

    private boolean canRender() {
        return !isFinishing() && !isDestroyed() && hasSession();
    }

    private void load() {
        if (!canRender()) {
            return;
        }
        int version = ++loadVersion;
        Calendar tomorrow = midnight(System.currentTimeMillis());
        tomorrow.add(Calendar.DATE, 1);
        long end = tomorrow.getTimeInMillis();
        long start = rangeStart(days, tomorrow);
        findViewById(R.id.edit_weight_goal).setEnabled(false);
        showStatus(R.string.weight_loading);
        JournalDatabase.IO.execute(() -> {
            try {
                var dao = database.weight();
                Snapshot data = database.runInTransaction(() ->
                        new Snapshot(dao.latest(uid), dao.goal(uid), dao.latestHeight(uid),
                                dao.entries(uid, start)));
                runOnUiThread(() -> {
                    if (version == loadVersion && canRender()) {
                        render(data, start, end);
                    }
                });
            } catch (RuntimeException error) {
                runOnUiThread(() -> {
                    if (version == loadVersion && canRender()) {
                        showStatus(R.string.weight_read_error);
                    }
                });
            }
        });
    }

    private void showStatus(int message) {
        TextView status = findViewById(R.id.weight_status);
        status.setText(message);
        status.setVisibility(View.VISIBLE);
        findViewById(R.id.retry_weight)
                .setVisibility(message == R.string.weight_read_error ? View.VISIBLE : View.GONE);
        findViewById(R.id.weight_chart).setVisibility(View.GONE);
        findViewById(R.id.weight_goal_legend).setVisibility(View.GONE);
        findViewById(R.id.weight_history_title).setVisibility(View.GONE);
        ((LinearLayout) findViewById(R.id.weight_history)).removeAllViews();
    }

    private void render(Snapshot data, long start, long end) {
        targetGrams = data.goal;
        latestHeightMm = data.latestHeightMm;
        WeightEntry latest = data.latest;
        TextView latestValue = findViewById(R.id.weight_latest_value);
        TextView latestDate = findViewById(R.id.weight_latest_date);
        latestValue.setText(latest == null ? getString(R.string.weight_no_value) : value(latest.grams));
        latestDate.setVisibility(latest == null ? View.GONE : View.VISIBLE);
        TextView latestBmi = findViewById(R.id.weight_latest_bmi);
        latestBmi.setVisibility(View.GONE);
        if (latest != null) {
            latestDate.setText(formatDate("dd/MM/yyyy · HH:mm", latest.measuredAt));
            bindBmi(latestBmi, latest);
        }
        TextView goalValue = findViewById(R.id.weight_goal_value);
        goalValue.setText(data.goal == null ? getString(R.string.weight_no_goal) : value(data.goal));
        Button editGoal = findViewById(R.id.edit_weight_goal);
        editGoal.setText(data.goal == null ? R.string.weight_set_goal : R.string.weight_edit_goal);
        editGoal.setEnabled(true);
        if (data.entries.isEmpty()) {
            showStatus(R.string.weight_empty);
            return;
        }

        findViewById(R.id.weight_status).setVisibility(View.GONE);
        findViewById(R.id.weight_history_title).setVisibility(View.VISIBLE);
        WeightChartView chart = findViewById(R.id.weight_chart);
        if (start == Long.MIN_VALUE) {
            start = midnight(data.entries.get(data.entries.size() - 1).measuredAt).getTimeInMillis();
        }
        chart.setSeries(data.entries, data.goal, start, end);
        chart.setVisibility(View.VISIBLE);
        TextView legend = findViewById(R.id.weight_goal_legend);
        if (data.goal != null) {
            legend.setText(getString(R.string.weight_goal_line, value(data.goal)));
            legend.setVisibility(View.VISIBLE);
        }
        LinearLayout history = findViewById(R.id.weight_history);
        for (WeightEntry entry : data.entries) {
            View row = getLayoutInflater().inflate(R.layout.weight_row, history, false);
            String weight = value(entry.grams);
            String date = formatDate("dd/MM/yyyy · HH:mm", entry.measuredAt);
            ((TextView) row.findViewById(R.id.weight_row_value)).setText(weight);
            ((TextView) row.findViewById(R.id.weight_row_date)).setText(date);
            bindBmi(row.findViewById(R.id.weight_row_bmi), entry);
            View edit = row.findViewById(R.id.edit_weight);
            edit.setContentDescription(getString(R.string.weight_edit_description, weight, date));
            edit.setOnClickListener(view -> openEditor(entry.id, kilograms(entry.grams),
                    centimeters(entry.heightMm), entry.measuredAt));
            View delete = row.findViewById(R.id.delete_weight);
            delete.setContentDescription(getString(R.string.weight_delete_description, weight, date));
            delete.setOnClickListener(view -> confirmDelete(entry.id, weight, date));
            history.addView(row);
        }
    }

    private void bindBmi(TextView view, WeightEntry entry) {
        if (entry.heightMm != null && entry.heightMm > 0) {
            view.setText(getString(R.string.weight_height_bmi_format,
                    centimeters(entry.heightMm), bmi(entry.grams, entry.heightMm)));
            view.setVisibility(View.VISIBLE);
        }
    }

    private void openEditor(long id, String draft, String heightDraft, long timestamp) {
        if (activeDialog != null || !canRender()) {
            return;
        }
        boolean goal = id == GOAL;
        editorId = id;
        editorDate = Calendar.getInstance();
        editorDate.setTimeInMillis(timestamp);
        editorDate.set(Calendar.SECOND, 0);
        editorDate.set(Calendar.MILLISECOND, 0);
        View content = getLayoutInflater().inflate(R.layout.dialog_weight, null);
        editorInput = content.findViewById(R.id.weight_input);
        bindDecimalInput(editorInput, draft);
        TextView status = content.findViewById(R.id.weight_editor_status);
        if (goal) {
            ((TextView) content.findViewById(R.id.weight_input_label)).setText(R.string.weight_goal_input_label);
            content.findViewById(R.id.weight_record_fields).setVisibility(View.GONE);
            content.findViewById(R.id.weight_height_fields).setVisibility(View.GONE);
        } else {
            editorHeight = content.findViewById(R.id.weight_height_input);
            bindDecimalInput(editorHeight, heightDraft);
            bindBmiPreview(content.findViewById(R.id.weight_bmi_preview));
            bindDateAndTime(content, status);
        }
        int title = goal ? (draft.isEmpty() ? R.string.weight_set_goal : R.string.weight_edit_goal)
                : (id == NEW_ENTRY ? R.string.weight_add : R.string.weight_edit);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(content)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null)
                .create();
        showDialog(dialog);
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            int grams = parseDecimal(editorInput.getText().toString(), 3);
            if (grams <= 0) {
                editorInput.requestFocus();
                editorInput.setError(getString(R.string.weight_invalid_value));
                return;
            }
            Integer heightMm = null;
            if (!goal && editorHeight.length() > 0) {
                int height = parseHeight(editorHeight.getText().toString());
                if (height == 0) {
                    editorHeight.requestFocus();
                    editorHeight.setError(getString(R.string.weight_invalid_height));
                    return;
                }
                heightMm = height;
            }
            long measuredAt = editorDate.getTimeInMillis();
            if (!goal && measuredAt > System.currentTimeMillis()) {
                status.setText(R.string.weight_future);
                status.setVisibility(View.VISIBLE);
                return;
            }
            status.setVisibility(View.GONE);
            Integer savedHeight = heightMm;
            write(dialog, status, () -> save(id, grams, savedHeight, measuredAt), goal ? null : measuredAt);
        });
    }

    private static void bindDecimalInput(EditText field, String draft) {
        field.setKeyListener(DigitsKeyListener.getInstance("0123456789.,"));
        field.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        field.setText(draft);
    }

    private void bindBmiPreview(TextView preview) {
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                int grams = parseDecimal(editorInput.getText().toString(), 3);
                int height = parseHeight(editorHeight.getText().toString());
                boolean valid = grams > 0 && height > 0;
                if (valid) {
                    preview.setText(getString(R.string.weight_bmi_format, bmi(grams, height)));
                }
                preview.setVisibility(valid ? View.VISIBLE : View.GONE);
            }
            @Override public void afterTextChanged(Editable text) {}
        };
        editorInput.addTextChangedListener(watcher);
        editorHeight.addTextChangedListener(watcher);
        watcher.onTextChanged("", 0, 0, 0);
    }

    private void bindDateAndTime(View content, TextView status) {
        Button date = content.findViewById(R.id.weight_pick_date);
        Button time = content.findViewById(R.id.weight_pick_time);
        Runnable updateLabels = () -> {
            long timestamp = editorDate.getTimeInMillis();
            date.setText(formatDate("dd/MM/yyyy", timestamp));
            time.setText(formatDate("HH:mm", timestamp));
            status.setVisibility(View.GONE);
        };
        updateLabels.run();
        date.setOnClickListener(view -> {
            DatePickerDialog picker = new DatePickerDialog(this, (unused, year, month, day) -> {
                editorDate.set(year, month, day);
                updateLabels.run();
            }, editorDate.get(Calendar.YEAR), editorDate.get(Calendar.MONTH),
                    editorDate.get(Calendar.DAY_OF_MONTH));
            picker.getDatePicker().setMaxDate(System.currentTimeMillis());
            picker.show();
        });
        time.setOnClickListener(view -> new TimePickerDialog(this, (unused, hour, minute) -> {
            editorDate.set(Calendar.HOUR_OF_DAY, hour);
            editorDate.set(Calendar.MINUTE, minute);
            updateLabels.run();
        }, editorDate.get(Calendar.HOUR_OF_DAY), editorDate.get(Calendar.MINUTE), true).show());
    }

    private void save(long id, int grams, Integer heightMm, long timestamp) {
        var dao = database.weight();
        if (id == GOAL) {
            WeightGoal goal = new WeightGoal();
            goal.uid = uid;
            goal.grams = grams;
            dao.saveGoal(goal);
        } else if (id == NEW_ENTRY) {
            WeightEntry entry = new WeightEntry();
            entry.uid = uid;
            entry.grams = grams;
            entry.heightMm = heightMm;
            entry.measuredAt = timestamp;
            dao.insert(entry);
        } else {
            dao.edit(uid, id, grams, heightMm, timestamp);
        }
    }

    private void confirmDelete(long id, String weight, String date) {
        if (activeDialog != null || !canRender()) {
            return;
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setMessage(getString(R.string.weight_delete_confirmation, weight, date))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, null)
                .create();
        showDialog(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view ->
                write(dialog, null, () -> database.weight().delete(uid, id), null));
    }

    private void showDialog(AlertDialog dialog) {
        activeDialog = dialog;
        dialog.setOnDismissListener(unused -> {
            activeDialog = null;
            editorInput = null;
            editorHeight = null;
        });
        dialog.show();
    }

    private void write(AlertDialog dialog, TextView status, Runnable operation, Long editedDate) {
        if (saving || !canRender()) {
            return;
        }
        setSaving(dialog, true);
        JournalDatabase.IO.execute(() -> {
            try {
                if (hasSession()) {
                    operation.run();
                }
                runOnUiThread(() -> {
                    if (!canRender()) {
                        return;
                    }
                    setSaving(dialog, false);
                    dialog.dismiss();
                    Calendar tomorrow = midnight(System.currentTimeMillis());
                    tomorrow.add(Calendar.DATE, 1);
                    if (editedDate != null && editedDate < rangeStart(days, tomorrow)) {
                        ((RadioGroup) findViewById(R.id.weight_ranges)).check(R.id.weight_all);
                    } else {
                        load();
                    }
                });
            } catch (RuntimeException error) {
                runOnUiThread(() -> {
                    if (!canRender()) {
                        return;
                    }
                    setSaving(dialog, false);
                    if (status != null) {
                        status.setText(R.string.weight_write_error);
                        status.setVisibility(View.VISIBLE);
                    } else {
                        Toast.makeText(this, R.string.weight_write_error, Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    private void setSaving(AlertDialog dialog, boolean active) {
        saving = active;
        dialog.setCancelable(!active);
        dialog.setCanceledOnTouchOutside(!active);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!active);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(!active);
    }

    private static long rangeStart(int days, Calendar tomorrow) {
        if (days == ALL) {
            return Long.MIN_VALUE;
        }
        Calendar start = (Calendar) tomorrow.clone();
        start.add(Calendar.DATE, -days);
        return start.getTimeInMillis();
    }

    private static Calendar midnight(long timestamp) {
        Calendar date = Calendar.getInstance();
        date.setTimeInMillis(timestamp);
        date.set(Calendar.HOUR_OF_DAY, 0);
        date.set(Calendar.MINUTE, 0);
        date.set(Calendar.SECOND, 0);
        date.set(Calendar.MILLISECOND, 0);
        return date;
    }

    private static int parseDecimal(String input, int scale) {
        try {
            BigDecimal number = new BigDecimal(input.trim().replace(',', '.'));
            return number.scale() <= scale ? number.movePointRight(scale).intValueExact() : 0;
        } catch (NumberFormatException | ArithmeticException error) {
            return 0;
        }
    }

    private static int parseHeight(String input) {
        int millimeters = parseDecimal(input, 1);
        return millimeters > 0 && millimeters <= 3000 ? millimeters : 0;
    }

    private static String centimeters(Integer millimeters) {
        return millimeters == null ? ""
                : BigDecimal.valueOf(millimeters, 1).stripTrailingZeros().toPlainString().replace('.', ',');
    }

    static String bmi(int grams, int millimeters) {
        double meters = millimeters / 1000.0;
        return String.format(Locale.forLanguageTag("vi-VN"), "%.1f", (grams / 1000.0) / (meters * meters));
    }

    static String kilograms(long grams) {
        return BigDecimal.valueOf(grams, 3).stripTrailingZeros().toPlainString().replace('.', ',');
    }

    private String value(int grams) {
        return getString(R.string.weight_value_format, kilograms(grams));
    }

    static String formatDate(String pattern, long timestamp) {
        return new SimpleDateFormat(pattern, Locale.forLanguageTag("vi-VN")).format(new Date(timestamp));
    }

    private record Snapshot(WeightEntry latest, Integer goal, Integer latestHeightMm, List<WeightEntry> entries) {}
}
