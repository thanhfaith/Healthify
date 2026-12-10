package com.thanhfaith.healthify;

import android.os.Bundle;
import android.text.InputType;
import android.text.method.DigitsKeyListener;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.core.view.ViewCompat;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.text.NumberFormat;
import java.util.Locale;

public final class CaloriePlanActivity extends ComponentActivity {
    static final String UID = "uid";
    private static final int MIN_AUTOMATIC_KCAL = 1200;

    private enum Step { GOAL, WEIGHT, HEIGHT, SEX, AGE, ACTIVITY, TARGET, ADJUSTMENT, RESULT }
    private enum SaveState { SAVING, SAVED, ERROR }

    private final Bundle answers = new Bundle();
    private Step step = Step.GOAL;
    private FirebaseAuth auth;
    private String uid;
    private JournalDatabase database;
    private SaveModel saveModel;
    private EditText input;
    private EditText ageInput;
    private RadioGroup choices;
    private TextView question;
    private TextView help;
    private TextView inputLabel;
    private TextView error;
    private Button next;

    private final FirebaseAuth.AuthStateListener sessionListener = ignored -> {
        if (!hasSession()) finish();
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        uid = getIntent().getStringExtra(UID);
        auth = AccountAuth.configuredInstance(this);
        if (!hasSession()) {
            finish();
            return;
        }
        database = JournalDatabase.open(this);
        saveModel = new ViewModelProvider(this).get(SaveModel.class);
        if (state != null) {
            step = Step.valueOf(state.getString("step", Step.GOAL.name()));
            Bundle restored = state.getBundle("answers");
            if (restored != null) answers.putAll(restored);
            if (goal() != CalorieEstimate.Goal.MAINTAIN && step.ordinal() > Step.TARGET.ordinal()
                    && draft(Step.TARGET).isEmpty()) {
                step = Step.TARGET;
            }
        }

        MainActivity.enableLightSystemBars(this);
        setContentView(R.layout.activity_calorie_plan);
        MainActivity.applyInsets(findViewById(R.id.screen));
        input = findViewById(R.id.calorie_input);
        ageInput = findViewById(R.id.calorie_age_input);
        choices = findViewById(R.id.calorie_choices);
        question = findViewById(R.id.calorie_question);
        help = findViewById(R.id.calorie_help);
        inputLabel = findViewById(R.id.calorie_input_label);
        error = findViewById(R.id.calorie_error);
        next = findViewById(R.id.calorie_next);
        ViewCompat.setAccessibilityHeading(question, true);

        findViewById(R.id.calorie_back).setOnClickListener(view -> back());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                back();
            }
        });
        next.setOnClickListener(view -> advance());
        input.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE || !next.isEnabled()) return false;
            advance();
            return true;
        });
        ageInput.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_NEXT || !next.isEnabled()) return false;
            advance();
            return true;
        });
        ageInput.setOnClickListener(view -> showAgeKeyboard());
        render();
        setTitle(R.string.calorie_plan_title);
        saveModel.status.observe(this, this::renderSave);
        prefillMeasurements();
    }

    @Override protected void onStart() {
        super.onStart();
        if (hasSession()) auth.addAuthStateListener(sessionListener);
        else finish();
    }

    @Override protected void onStop() {
        if (auth != null) auth.removeAuthStateListener(sessionListener);
        super.onStop();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        if (input != null) rememberStep();
        state.putBundle("answers", answers);
        state.putString("step", step.name());
        super.onSaveInstanceState(state);
    }

    private boolean hasSession() {
        FirebaseUser user = auth == null ? null : auth.getCurrentUser();
        return user != null && user.getUid().equals(uid);
    }

    private void prefillMeasurements() {
        if (answers.containsKey(Step.WEIGHT.name()) && answers.containsKey(Step.HEIGHT.name())) {
            return;
        }
        JournalDatabase.IO.execute(() -> {
            try {
                var weightDao = database.weight();
                var measurements = database.runInTransaction(() ->
                        new Measurements(weightDao.latest(uid), weightDao.latestHeight(uid)));
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing() || !hasSession()) return;
                    if (measurements.weight != null) {
                        prefill(Step.WEIGHT, WeightActivity.kilograms(measurements.weight.grams));
                    }
                    if (measurements.heightMm != null) {
                        prefill(Step.HEIGHT, formatDecimal(measurements.heightMm / 10.0));
                    }
                });
            } catch (RuntimeException ignored) {
                // The user can enter measurements if the journal is unavailable.
            }
        });
    }

    private void prefill(Step field, String value) {
        if (!answers.containsKey(field.name()) && (step != field || input.length() == 0)) {
            answers.putString(field.name(), value);
            if (step == field) input.setText(value);
        }
    }

    private void rememberStep() {
        if (step == Step.AGE) {
            answers.putString(step.name(), ageInput.getText().toString().trim());
        } else if (input.getVisibility() == View.VISIBLE) {
            answers.putString(step.name(), input.getText().toString().trim());
        } else if (choices.getVisibility() == View.VISIBLE) {
            int selected = choices.indexOfChild(choices.findViewById(choices.getCheckedRadioButtonId()));
            answers.putInt(step.name(), selected);
        }
    }

    private int selected(Step field) {
        return answers.getInt(field.name(), -1);
    }

    private String draft(Step field) {
        return answers.getString(field.name(), "");
    }

    private CalorieEstimate.Goal goal() {
        return switch (selected(Step.GOAL)) {
            case 0 -> CalorieEstimate.Goal.LOSS;
            case 2 -> CalorieEstimate.Goal.GAIN;
            default -> CalorieEstimate.Goal.MAINTAIN;
        };
    }

    private double number(Step field) {
        try {
            return Double.parseDouble(draft(field).replace(',', '.'));
        } catch (NumberFormatException invalid) {
            return Double.NaN;
        }
    }

    private static boolean inRange(double value, double min, double max) {
        return value >= min && value <= max;
    }

    private int maintenance() {
        return CalorieEstimate.maintenance(number(Step.WEIGHT), number(Step.HEIGHT),
                age(), selected(Step.SEX) == 1, selected(Step.ACTIVITY));
    }

    private int adjustment() {
        return goal().adjustment(selected(Step.ADJUSTMENT));
    }

    private void back() {
        if (saveModel.status.getValue() == SaveState.SAVING) return;
        if (step == Step.GOAL) {
            finish();
            return;
        }
        rememberStep();
        hideKeyboard();
        step = step == Step.RESULT && goal() == CalorieEstimate.Goal.MAINTAIN
                ? Step.ACTIVITY : Step.values()[step.ordinal() - 1];
        render();
    }

    private void advance() {
        if (!hasSession()) {
            finish();
            return;
        }
        if (saveModel.status.getValue() == SaveState.SAVING) return;
        rememberStep();
        int message = validate();
        if (message != 0) {
            if (step == Step.AGE) {
                ageInput.setError(getString(message));
                showAgeKeyboard();
            } else {
                showError(message);
            }
            return;
        }
        if (step == Step.RESULT) {
            saveModel.save(database.journal(), uid, maintenance() + adjustment(), auth);
            return;
        }
        hideKeyboard();
        step = step == Step.ACTIVITY && goal() == CalorieEstimate.Goal.MAINTAIN
                ? Step.RESULT : Step.values()[step.ordinal() + 1];
        render();
    }

    private int validate() {
        if (choices.getVisibility() == View.VISIBLE && selected(step) < 0) {
            return R.string.calorie_plan_choose;
        }
        return switch (step) {
            case WEIGHT -> inRange(number(step), 25, 350) ? 0 : R.string.calorie_plan_weight_error;
            case HEIGHT -> {
                double height = number(step);
                if (!inRange(height, 100, 250)) yield R.string.calorie_plan_height_error;
                yield goal() == CalorieEstimate.Goal.LOSS
                        && CalorieEstimate.belowAdultBmiRange(number(Step.WEIGHT), height)
                        ? R.string.calorie_plan_loss_bmi_error : 0;
            }
            case AGE -> inRange(age(), 20, 120) ? 0 : R.string.calorie_plan_age_error;
            case ACTIVITY -> goal() == CalorieEstimate.Goal.MAINTAIN ? validateEnergy() : 0;
            case TARGET -> validateTarget();
            case ADJUSTMENT, RESULT -> validateEnergy();
            default -> 0;
        };
    }

    private int validateEnergy() {
        return maintenance() + adjustment() < MIN_AUTOMATIC_KCAL
                ? R.string.calorie_plan_low_energy_error : 0;
    }

    private int validateTarget() {
        if (draft(Step.TARGET).isEmpty()) return R.string.calorie_plan_target_required;
        double target = number(Step.TARGET);
        double current = number(Step.WEIGHT);
        if (!inRange(target, 25, 350)) return R.string.calorie_plan_weight_error;
        if (goal() == CalorieEstimate.Goal.LOSS) {
            if (target >= current) return R.string.calorie_plan_loss_target_error;
            if (CalorieEstimate.belowAdultBmiRange(target, number(Step.HEIGHT))) {
                return R.string.calorie_plan_loss_bmi_error;
            }
        } else if (target <= current) {
            return R.string.calorie_plan_gain_target_error;
        }
        return 0;
    }

    private void render() {
        input.clearFocus();
        choices.setVisibility(View.GONE);
        input.setVisibility(View.GONE);
        ageInput.setVisibility(View.GONE);
        inputLabel.setVisibility(View.GONE);
        help.setVisibility(View.GONE);
        findViewById(R.id.calorie_result).setVisibility(View.GONE);
        showError(0);

        boolean keepWeight = goal() == CalorieEstimate.Goal.MAINTAIN && selected(Step.GOAL) == 1;
        int count = keepWeight ? 7 : Step.values().length;
        int current = step == Step.RESULT ? count : step.ordinal() + 1;
        ((TextView) findViewById(R.id.calorie_step_count)).setText(
                getString(R.string.calorie_step_count, current, count));
        ProgressBar progress = findViewById(R.id.calorie_progress);
        progress.setMax(count);
        progress.setProgress(current);
        next.setText(step == Step.RESULT ? R.string.calorie_plan_apply : R.string.calorie_plan_next);

        switch (step) {
            case GOAL -> showChoices(R.string.calorie_plan_goal, R.string.calorie_plan_adult_note,
                    R.string.calorie_plan_loss, R.string.calorie_plan_maintain, R.string.calorie_plan_gain);
            case WEIGHT -> showMeasurementInput(R.string.calorie_plan_weight, R.string.weight_value_label);
            case HEIGHT -> showMeasurementInput(R.string.calorie_plan_height, R.string.weight_height_label);
            case SEX -> showChoices(R.string.calorie_plan_sex, R.string.calorie_plan_sex_note,
                    R.string.calorie_plan_male, R.string.calorie_plan_female);
            case AGE -> showAgeInput();
            case ACTIVITY -> showChoices(R.string.calorie_plan_activity, R.string.calorie_plan_activity_note,
                    R.string.calorie_plan_inactive, R.string.calorie_plan_low_active,
                    R.string.calorie_plan_active, R.string.calorie_plan_very_active);
            case TARGET -> showMeasurementInput(R.string.calorie_plan_target, R.string.calorie_plan_target_label);
            case ADJUSTMENT -> {
                boolean loss = goal() == CalorieEstimate.Goal.LOSS;
                showChoices(R.string.calorie_plan_pace, 0,
                        loss ? R.string.calorie_plan_loss_gentle : R.string.calorie_plan_gain_gentle,
                        loss ? R.string.calorie_plan_loss_moderate : R.string.calorie_plan_gain_moderate);
            }
            case RESULT -> showResult();
        }
        ((ScrollView) findViewById(R.id.calorie_scroll)).scrollTo(0, 0);
    }

    private void showChoices(int title, int hint, int... options) {
        question.setText(title);
        if (hint != 0) {
            help.setText(hint);
            help.setVisibility(View.VISIBLE);
        }
        choices.clearCheck();
        choices.removeAllViews();
        int selection = selected(step);
        for (int i = 0; i < options.length; i++) {
            RadioButton button = new RadioButton(this);
            button.setId(View.generateViewId());
            button.setSaveEnabled(false);
            button.setText(options[i]);
            button.setTextColor(getColor(R.color.ink));
            button.setTextSize(16);
            button.setMinHeight(Math.round(52 * getResources().getDisplayMetrics().density));
            choices.addView(button, new RadioGroup.LayoutParams(-1, -2));
            if (i == selection) choices.check(button.getId());
        }
        choices.setVisibility(View.VISIBLE);
    }

    private void showMeasurementInput(int title, int label) {
        question.setText(title);
        inputLabel.setText(label);
        inputLabel.setLabelFor(input.getId());
        inputLabel.setVisibility(View.VISIBLE);
        input.setKeyListener(DigitsKeyListener.getInstance("0123456789.,"));
        input.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setText(draft(step));
        input.setVisibility(View.VISIBLE);
    }

    private void showAgeInput() {
        question.setText(R.string.calorie_plan_age);
        inputLabel.setText(R.string.calorie_plan_age_label);
        inputLabel.setLabelFor(ageInput.getId());
        inputLabel.setVisibility(View.VISIBLE);
        ageInput.setError(null);
        ageInput.setText(draft(Step.AGE));
        ageInput.setVisibility(View.VISIBLE);
        ageInput.requestFocus();
        ageInput.post(this::showAgeKeyboard);
    }

    private void showAgeKeyboard() {
        if (step == Step.AGE && ageInput.requestFocus()) {
            getSystemService(InputMethodManager.class).showSoftInput(ageInput, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private int age() {
        try {
            return Integer.parseInt(draft(Step.AGE));
        } catch (NumberFormatException invalid) {
            return 0;
        }
    }

    private void showResult() {
        question.setText(R.string.calorie_plan_result);
        findViewById(R.id.calorie_result).setVisibility(View.VISIBLE);
        int maintenance = maintenance();
        int adjustment = adjustment();
        ((TextView) findViewById(R.id.calorie_result_value)).setText(
                getString(R.string.calorie_plan_daily_value, maintenance + adjustment));
        StringBuilder details = new StringBuilder(getString(R.string.calorie_plan_maintenance, maintenance));
        if (adjustment != 0) {
            details.append('\n').append(getString(adjustment < 0 ? R.string.calorie_plan_adjust_less
                    : R.string.calorie_plan_adjust_more, Math.abs(adjustment)));
            details.append('\n').append(getString(R.string.calorie_plan_trajectory,
                    formatDecimal(number(Step.WEIGHT)), formatDecimal(number(Step.TARGET))));
        }
        ((TextView) findViewById(R.id.calorie_result_details)).setText(details);
    }

    private static String formatDecimal(double value) {
        return NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN")).format(value);
    }

    private void renderSave(SaveState status) {
        if (!hasSession() || status == SaveState.SAVED) {
            finish();
            return;
        }
        boolean saving = status == SaveState.SAVING;
        next.setEnabled(!saving);
        findViewById(R.id.calorie_back).setEnabled(!saving);
        next.setText(saving ? R.string.goal_saving : R.string.calorie_plan_apply);
        showError(status == SaveState.ERROR ? R.string.goal_save_error : 0);
    }

    private void showError(int message) {
        error.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
        if (message != 0) {
            error.setText(message);
            error.post(() -> {
                if (error.isShown()) {
                    android.graphics.Rect bounds = new android.graphics.Rect();
                    error.getDrawingRect(bounds);
                    error.requestRectangleOnScreen(bounds, true);
                }
            });
        }
    }

    private void hideKeyboard() {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(
                getWindow().getDecorView().getWindowToken(), 0);
    }

    private record Measurements(JournalDatabase.WeightEntry weight, Integer heightMm) {}

    public static final class SaveModel extends ViewModel {
        final MutableLiveData<SaveState> status = new MutableLiveData<>();

        void save(JournalDatabase.JournalDao dao, String uid, int calories, FirebaseAuth auth) {
            status.setValue(SaveState.SAVING);
            JournalDatabase.IO.execute(() -> {
                FirebaseUser user = auth.getCurrentUser();
                if (user == null || !uid.equals(user.getUid())) {
                    status.postValue(SaveState.ERROR);
                    return;
                }
                JournalDatabase.Goal goal = new JournalDatabase.Goal();
                goal.uid = uid;
                goal.calories = calories;
                goal.calculated = true;
                try {
                    dao.saveGoal(goal);
                    status.postValue(SaveState.SAVED);
                } catch (RuntimeException error) {
                    status.postValue(SaveState.ERROR);
                }
            });
        }
    }
}
