package com.thanhfaith.healthify;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public class SettingsActivity extends ComponentActivity {
    static final String UID = "uid";
    static final String OPEN_GOAL = "openGoal";

    private FirebaseAuth auth;
    private String uid;
    private boolean directToGoal;
    private boolean editing;
    private boolean inputPrepared;
    private JournalDatabase.JournalDao journal;
    private JournalDatabase.WaterDao water;
    private SettingsState model;
    private EditText input;

    private final FirebaseAuth.AuthStateListener sessionListener = auth -> {
        if (!hasSession()) {
            finish();
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        uid = getIntent().getStringExtra(UID);
        auth = AccountAuth.configuredInstance(this);
        FirebaseUser user = auth == null ? null : auth.getCurrentUser();
        if (user == null || !user.getUid().equals(uid)) {
            finish();
            return;
        }

        directToGoal = getIntent().getBooleanExtra(OPEN_GOAL, false);
        editing = state == null ? directToGoal : state.getBoolean("editing");
        JournalDatabase database = JournalDatabase.open(this);
        journal = database.journal();
        water = database.water();
        model = new ViewModelProvider(this).get(SettingsState.class);

        MainActivity.enableLightSystemBars(this);
        setContentView(R.layout.activity_settings);
        MainActivity.applyInsets(findViewById(R.id.screen));
        String name = AccountAuth.accountName(this, user);
        ((TextView) findViewById(R.id.settings_account)).setText(
                getString(R.string.account_signed_in_as, name));
        String email = user.getEmail();
        if (email != null && !email.trim().isEmpty() && !name.equals(email.trim())) {
            TextView accountEmail = findViewById(R.id.settings_account_email);
            accountEmail.setText(email.trim());
            accountEmail.setVisibility(View.VISIBLE);
        }
        input = findViewById(R.id.goal_input);
        if (state != null && state.containsKey("goalDraft")) {
            input.setText(state.getString("goalDraft"));
            inputPrepared = true;
        }

        findViewById(R.id.settings_back).setOnClickListener(view -> navigateBack());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                navigateBack();
            }
        });
        findViewById(R.id.open_daily_goal).setOnClickListener(view -> showEditor(true));
        findViewById(R.id.open_reminders).setOnClickListener(view -> {
            if (hasSession()) {
                startActivity(new Intent(this, RemindersActivity.class)
                        .putExtra(RemindersActivity.UID, uid));
            }
        });
        findViewById(R.id.save_daily_goal).setOnClickListener(view -> submitGoal());
        Switch waterToggle = findViewById(R.id.settings_water_enabled);
        waterToggle.setOnCheckedChangeListener((button, enabled) -> {
            if (button.isEnabled() && hasSession()) {
                model.saveWater(water, uid, enabled);
            }
        });
        findViewById(R.id.settings_water_retry).setOnClickListener(view -> {
            if (hasSession()) {
                model.loadWater(water, uid);
            }
        });
        input.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) {
                return false;
            }
            if (findViewById(R.id.save_daily_goal).isEnabled()) {
                submitGoal();
            }
            return true;
        });
        findViewById(R.id.logout).setOnClickListener(view -> {
            if (hasSession()) {
                AccountAuth.signOut(this, auth);
                ReminderSchedule.sync(this);
            }
            finish();
        });

        updatePanel();
        model.goal.observe(this, this::render);
        model.water.observe(this, this::renderWater);
        if (model.goal.getValue() == null) {
            model.load(journal, uid);
        }
        if (model.water.getValue() == null) {
            model.loadWater(water, uid);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (hasSession()) {
            auth.addAuthStateListener(sessionListener);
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
        state.putBoolean("editing", editing);
        if (editing && inputPrepared) {
            state.putString("goalDraft", input.getText().toString());
        }
        super.onSaveInstanceState(state);
    }

    private boolean hasSession() {
        FirebaseUser user = auth == null ? null : auth.getCurrentUser();
        return user != null && user.getUid().equals(uid);
    }

    private void navigateBack() {
        GoalView state = model.goal.getValue();
        if (state != null && state.status == Status.SAVING) {
            return;
        }
        if (editing && !directToGoal) {
            hideKeyboard();
            showEditor(false);
        } else {
            finish();
        }
    }

    private void showEditor(boolean show) {
        editing = show;
        inputPrepared = false;
        input.clearFocus();
        input.setError(null);
        updatePanel();
        render(model.goal.getValue());
    }

    private void updatePanel() {
        findViewById(R.id.settings_overview).setVisibility(editing ? View.GONE : View.VISIBLE);
        findViewById(R.id.settings_goal_editor).setVisibility(editing ? View.VISIBLE : View.GONE);
        ((TextView) findViewById(R.id.settings_title))
                .setText(editing ? R.string.daily_goal_title : R.string.settings);
        ((ScrollView) findViewById(R.id.screen)).scrollTo(0, 0);
    }

    private void render(GoalView state) {
        if (state == null || isFinishing() || !hasSession()) {
            return;
        }
        if (state.status == Status.SAVED) {
            model.goal.setValue(new GoalView(state.calories, Status.READY));
            if (directToGoal) {
                finish();
            } else {
                showEditor(false);
            }
            return;
        }

        TextView value = findViewById(R.id.settings_goal_value);
        int status = switch (state.status) {
            case LOADING -> R.string.goal_loading;
            case LOAD_ERROR -> R.string.goal_read_error;
            case SAVE_ERROR -> R.string.goal_save_error;
            default -> 0;
        };
        if (state.status == Status.LOADING || state.status == Status.LOAD_ERROR) {
            value.setText(status);
        } else {
            value.setText(state.calories == null ? getString(R.string.journal_no_goal)
                    : getString(R.string.journal_total, state.calories));
        }
        findViewById(R.id.settings_back).setEnabled(state.status != Status.SAVING);
        if (!editing) {
            return;
        }
        boolean canEdit = state.status == Status.READY || state.status == Status.SAVE_ERROR;
        if (canEdit && !inputPrepared) {
            input.setText(state.calories == null ? "" : String.valueOf(state.calories));
            inputPrepared = true;
        }
        input.setEnabled(canEdit);
        TextView message = findViewById(R.id.settings_goal_status);
        message.setVisibility(status == 0 ? View.GONE : View.VISIBLE);
        if (status != 0) {
            message.setText(status);
        }
        Button save = findViewById(R.id.save_daily_goal);
        save.setEnabled(canEdit || state.status == Status.LOAD_ERROR);
        save.setText(switch (state.status) {
            case SAVING -> R.string.goal_saving;
            case LOAD_ERROR -> R.string.retry;
            default -> R.string.save;
        });
    }

    private void renderWater(WaterSetting state) {
        if (isFinishing() || !hasSession()) {
            return;
        }
        Switch toggle = findViewById(R.id.settings_water_enabled);
        toggle.setEnabled(false);
        toggle.setChecked(Boolean.TRUE.equals(state.enabled));
        toggle.setEnabled(state.enabled != null && !state.pending);

        boolean loadFailed = state.enabled == null && state.failed;
        findViewById(R.id.settings_water_retry).setVisibility(loadFailed ? View.VISIBLE : View.GONE);
        TextView message = findViewById(R.id.settings_water_status);
        int status = 0;
        if (state.enabled == null) {
            status = loadFailed ? R.string.water_settings_read_error : R.string.water_settings_loading;
        } else if (state.pending) {
            status = R.string.goal_saving;
        } else if (state.failed) {
            status = R.string.water_settings_save_error;
        }
        message.setVisibility(status == 0 ? View.GONE : View.VISIBLE);
        if (status != 0) {
            message.setText(status);
        }
    }

    private void submitGoal() {
        if (!hasSession()) {
            finish();
            return;
        }
        GoalView state = model.goal.getValue();
        if (state.status == Status.LOAD_ERROR) {
            model.load(journal, uid);
            return;
        }
        if (state.status != Status.READY && state.status != Status.SAVE_ERROR) {
            return;
        }
        int calories;
        try {
            calories = Integer.parseInt(input.getText().toString().trim());
        } catch (NumberFormatException error) {
            calories = 0;
        }
        if (calories < 1 || calories > 99_999) {
            input.requestFocus();
            input.setError(getString(R.string.invalid_goal_calories));
            return;
        }
        hideKeyboard();
        model.save(journal, uid, calories);
    }

    private void hideKeyboard() {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(), 0);
    }

    private enum Status { LOADING, READY, LOAD_ERROR, SAVING, SAVE_ERROR, SAVED }

    private record GoalView(Integer calories, Status status) {}

    private record WaterSetting(Boolean enabled, boolean pending, boolean failed) {}

    public static final class SettingsState extends ViewModel {
        private final MutableLiveData<GoalView> goal = new MutableLiveData<>();
        private final MutableLiveData<WaterSetting> water = new MutableLiveData<>();

        private void loadWater(JournalDatabase.WaterDao dao, String uid) {
            water.setValue(new WaterSetting(null, true, false));
            JournalDatabase.IO.execute(() -> {
                try {
                    water.postValue(new WaterSetting(Boolean.TRUE.equals(dao.enabled(uid)),
                            false, false));
                } catch (RuntimeException error) {
                    water.postValue(new WaterSetting(null, false, true));
                }
            });
        }

        private void saveWater(JournalDatabase.WaterDao dao, String uid, boolean enabled) {
            boolean previous = Boolean.TRUE.equals(water.getValue().enabled);
            water.setValue(new WaterSetting(enabled, true, false));
            JournalDatabase.IO.execute(() -> {
                JournalDatabase.WaterPreference preference = new JournalDatabase.WaterPreference();
                preference.uid = uid;
                preference.enabled = enabled;
                try {
                    dao.savePreference(preference);
                    water.postValue(new WaterSetting(enabled, false, false));
                } catch (RuntimeException error) {
                    water.postValue(new WaterSetting(previous, false, true));
                }
            });
        }

        private void load(JournalDatabase.JournalDao journal, String uid) {
            goal.setValue(new GoalView(null, Status.LOADING));
            JournalDatabase.IO.execute(() -> {
                try {
                    JournalDatabase.Goal saved = journal.goal(uid);
                    goal.postValue(new GoalView(saved == null ? null : saved.calories, Status.READY));
                } catch (RuntimeException error) {
                    goal.postValue(new GoalView(null, Status.LOAD_ERROR));
                }
            });
        }

        private void save(JournalDatabase.JournalDao journal, String uid, int calories) {
            Integer previous = goal.getValue().calories;
            goal.setValue(new GoalView(previous, Status.SAVING));
            JournalDatabase.IO.execute(() -> {
                JournalDatabase.Goal updated = new JournalDatabase.Goal();
                updated.uid = uid;
                updated.calories = calories;
                try {
                    journal.saveGoal(updated);
                    goal.postValue(new GoalView(calories, Status.SAVED));
                } catch (RuntimeException error) {
                    goal.postValue(new GoalView(previous, Status.SAVE_ERROR));
                }
            });
        }
    }
}
