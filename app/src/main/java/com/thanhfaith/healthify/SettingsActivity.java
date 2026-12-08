package com.thanhfaith.healthify;

import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ScrollView;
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
    private GoalState model;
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
        if (!hasSession()) {
            finish();
            return;
        }

        directToGoal = getIntent().getBooleanExtra(OPEN_GOAL, false);
        editing = state == null ? directToGoal : state.getBoolean("editing");
        journal = JournalDatabase.open(this).journal();
        model = new ViewModelProvider(this).get(GoalState.class);

        MainActivity.enableLightSystemBars(this);
        setContentView(R.layout.activity_settings);
        MainActivity.applyInsets(findViewById(R.id.screen));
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
        findViewById(R.id.save_daily_goal).setOnClickListener(view -> submitGoal());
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
                auth.signOut();
            }
            finish();
        });

        updatePanel();
        model.goal.observe(this, this::render);
        if (model.goal.getValue() == null) {
            model.load(journal, uid);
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

    public static final class GoalState extends ViewModel {
        private final MutableLiveData<GoalView> goal = new MutableLiveData<>();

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
