package com.thanhfaith.healthify;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.util.Patterns;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.SystemBarStyle;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.NoCredentialException;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.facebook.CallbackManager;
import com.facebook.FacebookCallback;
import com.facebook.FacebookException;
import com.facebook.FacebookSdk;
import com.facebook.login.LoginManager;
import com.facebook.login.LoginResult;
import com.google.android.gms.tasks.Task;
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FacebookAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.thanhfaith.healthify.AccountAuth.Method;

import java.util.Collection;
import java.util.Collections;

public class MainActivity extends ComponentActivity {
    private FirebaseAuth auth;
    private AuthRequest request;
    private boolean registration;
    private String shownUid;
    private String restoredJournalUid;
    private String restoredHistoryDay;
    private JournalScreen journal;
    private OnBackPressedCallback registrationBack;

    private EditText email;
    private EditText password;
    private EditText confirmPassword;
    private Button submit;
    private Button googleSignIn;
    private CancellationSignal googlePicker;
    private Button facebookSignIn;
    private ActivityResultLauncher<Collection<? extends String>> facebookLogin;
    private boolean facebookPending;
    private Button switchForm;
    private TextView authStatus;

    private final FirebaseAuth.AuthStateListener authListener = session -> {
        renderSession(session.getCurrentUser());
        ReminderSchedule.sync(this);
    };

    private final ActivityResultLauncher<Intent> weeklyOverview = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                Intent data = result.getData();
                if (result.getResultCode() == RESULT_OK && data != null && journal != null) {
                    String uid = data.getStringExtra(WeeklyOverviewActivity.UID);
                    String day = data.getStringExtra(WeeklyOverviewActivity.DAY);
                    if (day != null && hasSession(uid) && uid.equals(shownUid)) {
                        journal.selectDay(day);
                    }
                }
            });

    private final ActivityResultLauncher<Intent> mealAnalysis = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                Intent data = result.getData();
                if (result.getResultCode() != RESULT_OK || journal == null || data == null) {
                    return;
                }
                String uid = data.getStringExtra(MealCameraActivity.UID);
                String day = data.getStringExtra(MealCameraActivity.DAY);
                if (!shownUid.equals(uid) || !hasSession(uid) || day == null) {
                    return;
                }
                journal.reviewEstimate(day, MealAnalysis.readDishes(data));
            });

    public static final class AuthRequest extends ViewModel {
        Task<AuthResult> pending;
        Method method;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        enableLightSystemBars(this);
        auth = AccountAuth.configuredInstance(this);
        request = new ViewModelProvider(this).get(AuthRequest.class);
        if (auth != null && FacebookSdk.isInitialized()) {
            facebookPending = state != null && state.getBoolean("facebookPending");
            setupFacebookLogin();
        }
        registration = state != null && state.getBoolean("registration");
        if (state != null) {
            restoredJournalUid = state.getString("journalUid");
            restoredHistoryDay = state.getString("historyDay");
        }
        registrationBack = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                if (!authBusy()) {
                    showAuth(false);
                }
            }
        };
        getOnBackPressedDispatcher().addCallback(this, registrationBack);
        renderSession(auth == null ? null : auth.getCurrentUser());
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (auth != null) {
            auth.addAuthStateListener(authListener);
        }
        if (request.pending != null) {
            observe(request.pending);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        renderSession(auth == null ? null : auth.getCurrentUser());
        if (journal != null) {
            journal.refresh();
        }
        ReminderSchedule.sync(this);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (ReminderSchedule.OPEN_TODAY.equals(intent.getAction())
                && journal != null && hasSession(intent.getStringExtra(ReminderSchedule.UID))) {
            journal.selectDay(JournalScreen.todayKey());
        }
    }

    @Override
    protected void onStop() {
        if (auth != null) {
            auth.removeAuthStateListener(authListener);
        }
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("registration", registration);
        state.putBoolean("facebookPending", facebookPending);
        if (journal != null) {
            state.putString("journalUid", shownUid);
            state.putString("historyDay", journal.historyDay());
        }
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onDestroy() {
        if (googlePicker != null) {
            googlePicker.cancel();
            googlePicker = null;
        }
        if (journal != null) {
            journal.close();
        }
        super.onDestroy();
    }

    boolean hasSession(String uid) {
        FirebaseUser user = auth == null ? null : auth.getCurrentUser();
        return user != null && user.getUid().equals(uid);
    }

    static void applyInsets(View screen) {
        ViewCompat.setOnApplyWindowInsetsListener(screen, (view, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom);
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(screen);
    }

    static void enableLightSystemBars(ComponentActivity activity) {
        SystemBarStyle light = SystemBarStyle.light(Color.TRANSPARENT,
                activity.getColor(R.color.primary));
        EdgeToEdge.enable(activity, light, light);
    }

    private void renderSession(FirebaseUser user) {
        if (user == null) {
            if (email == null || shownUid != null) {
                showAuth(shownUid == null && registration);
            }
        } else {
            if (!user.getUid().equals(shownUid)) {
                showToday(user);
            }
            ((TextView) findViewById(R.id.journal_account)).setText(
                    getString(R.string.account_signed_in_as, AccountAuth.accountName(this, user)));
        }
    }

    private void showAuth(boolean createAccount) {
        if (journal != null) {
            journal.close();
            journal = null;
        }
        shownUid = null;
        registration = createAccount;
        registrationBack.setEnabled(createAccount);
        setContentView(R.layout.activity_auth);
        applyInsets(findViewById(R.id.screen));

        email = findViewById(R.id.email);
        password = findViewById(R.id.password);
        confirmPassword = findViewById(R.id.confirm_password);
        submit = findViewById(R.id.auth_submit);
        googleSignIn = findViewById(R.id.auth_google);
        facebookSignIn = findViewById(R.id.auth_facebook);
        switchForm = findViewById(R.id.auth_switch);
        authStatus = findViewById(R.id.auth_status);

        int action = createAccount ? R.string.register : R.string.login;
        ((TextView) findViewById(R.id.auth_title)).setText(action);
        findViewById(R.id.confirmation).setVisibility(createAccount ? View.VISIBLE : View.GONE);
        password.setImeOptions(createAccount ? EditorInfo.IME_ACTION_NEXT : EditorInfo.IME_ACTION_DONE);
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            password.setAutofillHints(createAccount ? "newPassword" : View.AUTOFILL_HINT_PASSWORD);
        }

        switchForm.setText(createAccount ? R.string.open_login : R.string.open_registration);
        switchForm.setOnClickListener(view -> showAuth(!createAccount));
        submit.setOnClickListener(view -> submit());
        googleSignIn.setOnClickListener(view -> signInWithGoogle());
        facebookSignIn.setOnClickListener(view -> signInWithFacebook());
        EditText lastField = createAccount ? confirmPassword : password;
        lastField.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_DONE) {
                return false;
            }
            if (submit.isEnabled()) {
                submit();
            }
            return true;
        });
        setPending(authBusy());
        if (auth == null) {
            showError(R.string.auth_setup_required);
        }
    }

    private void submit() {
        if (auth == null || authBusy()) {
            return;
        }
        authStatus.setVisibility(View.GONE);
        String address = email.getText().toString().trim();
        String secret = password.getText().toString();
        if (address.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(address).matches()) {
            fieldError(email, address.isEmpty() ? R.string.email_required : R.string.email_invalid);
            return;
        }
        if (secret.isEmpty() || (registration && secret.length() < 6)) {
            fieldError(password, secret.isEmpty() ? R.string.password_required : R.string.password_short);
            return;
        }
        if (registration && !secret.contentEquals(confirmPassword.getText())) {
            fieldError(confirmPassword, confirmPassword.length() == 0
                    ? R.string.confirmation_required : R.string.password_mismatch);
            return;
        }
        ConnectivityManager connectivity = getSystemService(ConnectivityManager.class);
        if (connectivity.getActiveNetwork() == null) {
            showError(R.string.auth_network_error);
            return;
        }
        InputMethodManager keyboard = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        keyboard.hideSoftInputFromWindow(email.getWindowToken(), 0);
        startAuth(AccountAuth.submit(auth, registration, address, secret), Method.EMAIL);
    }

    private void signInWithGoogle() {
        if (auth == null || authBusy()) {
            return;
        }
        String clientId = AccountAuth.googleWebClientId(this);
        if (clientId.isEmpty()) {
            showError(R.string.auth_google_setup_required);
            return;
        }
        authStatus.setVisibility(View.GONE);
        GetCredentialRequest credentialRequest = new GetCredentialRequest.Builder()
                .addCredentialOption(new GetSignInWithGoogleOption.Builder(clientId).build())
                .build();
        CancellationSignal cancellation = new CancellationSignal();
        googlePicker = cancellation;
        setPending(true);
        CredentialManager.create(this).getCredentialAsync(this, credentialRequest, cancellation,
                ContextCompat.getMainExecutor(this), new CredentialManagerCallback<>() {
                    @Override
                    public void onResult(GetCredentialResponse response) {
                        if (!finishGooglePicker(cancellation)) {
                            return;
                        }
                        if (!(response.getCredential() instanceof CustomCredential credential)
                                || !GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(
                                        credential.getType())) {
                            showError(R.string.auth_google_error);
                            return;
                        }
                        String token;
                        try {
                            token = GoogleIdTokenCredential.createFrom(credential.getData()).getIdToken();
                        } catch (Exception error) {
                            showError(R.string.auth_google_error);
                            return;
                        }
                        startAuth(auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)),
                                Method.GOOGLE);
                    }

                    @Override
                    public void onError(GetCredentialException error) {
                        if (finishGooglePicker(cancellation)
                                && !(error instanceof GetCredentialCancellationException)) {
                            showError(error instanceof NoCredentialException
                                    ? R.string.auth_google_no_account : R.string.auth_google_error);
                        }
                    }
                });
    }

    private boolean finishGooglePicker(CancellationSignal cancellation) {
        if (isFinishing() || isDestroyed() || googlePicker != cancellation) {
            return false;
        }
        googlePicker = null;
        if (shownUid != null) {
            return false;
        }
        setPending(false);
        return true;
    }

    private boolean authBusy() {
        return request.pending != null || googlePicker != null || facebookPending;
    }

    private void setupFacebookLogin() {
        LoginManager manager = LoginManager.getInstance();
        CallbackManager callbacks = CallbackManager.Factory.create();
        manager.registerCallback(callbacks, new FacebookCallback<>() {
            @Override
            public void onSuccess(LoginResult result) {
                if (finishFacebookLogin()) {
                    startAuth(auth.signInWithCredential(
                            FacebookAuthProvider.getCredential(result.getAccessToken().getToken())),
                            Method.FACEBOOK);
                }
            }

            @Override
            public void onCancel() {
                finishFacebookLogin();
            }

            @Override
            public void onError(FacebookException error) {
                if (finishFacebookLogin()) {
                    showError(R.string.auth_facebook_error);
                }
            }
        });
        facebookLogin = registerForActivityResult(
                manager.createLogInActivityResultContract(callbacks), result -> {});
    }

    private void signInWithFacebook() {
        if (auth == null || authBusy()) {
            return;
        }
        if (facebookLogin == null) {
            showError(R.string.auth_facebook_setup_required);
            return;
        }
        authStatus.setVisibility(View.GONE);
        facebookPending = true;
        setPending(true);
        try {
            facebookLogin.launch(Collections.emptyList());
        } catch (ActivityNotFoundException | FacebookException error) {
            finishFacebookLogin();
            showError(R.string.auth_facebook_error);
        }
    }

    private boolean finishFacebookLogin() {
        if (!facebookPending) {
            return false;
        }
        facebookPending = false;
        if (isFinishing() || shownUid != null) {
            return false;
        }
        setPending(false);
        return true;
    }

    private void startAuth(Task<AuthResult> task, Method method) {
        request.pending = task;
        request.method = method;
        setPending(true);
        observe(task);
    }

    private void observe(Task<AuthResult> task) {
        task.addOnCompleteListener(this, completed -> {
            if (request.pending != completed) {
                return;
            }
            request.pending = null;
            renderSession(auth.getCurrentUser());
            if (shownUid == null) {
                setPending(false);
                if (!completed.isSuccessful()) {
                    if (request.method == Method.FACEBOOK) {
                        LoginManager.getInstance().logOut();
                    }
                    showError(AccountAuth.errorMessage(completed.getException(), request.method));
                }
            }
        });
    }

    private void setPending(boolean pending) {
        email.setEnabled(!pending);
        password.setEnabled(!pending);
        confirmPassword.setEnabled(!pending);
        submit.setEnabled(auth != null && !pending);
        googleSignIn.setEnabled(auth != null && !pending);
        facebookSignIn.setEnabled(auth != null && !pending);
        switchForm.setEnabled(!pending);
        Method pendingMethod = request.pending == null ? null : request.method;
        boolean googlePending = googlePicker != null || pendingMethod == Method.GOOGLE;
        boolean facebookIsPending = facebookPending || pendingMethod == Method.FACEBOOK;
        googleSignIn.setText(googlePending ? R.string.auth_pending : R.string.auth_google);
        facebookSignIn.setText(facebookIsPending ? R.string.auth_pending : R.string.auth_facebook);
        submit.setText(pendingMethod == Method.EMAIL ? R.string.auth_pending
                : registration ? R.string.register : R.string.login);
    }

    private void fieldError(EditText field, int message) {
        field.requestFocus();
        field.setError(getString(message));
    }

    private void showError(int message) {
        authStatus.setText(message);
        authStatus.setVisibility(View.VISIBLE);
    }

    private void showToday(FirebaseUser user) {
        if (journal != null) {
            journal.close();
        }
        shownUid = user.getUid();
        registration = false;
        registrationBack.setEnabled(false);
        email = null;
        password = null;
        confirmPassword = null;
        submit = null;
        googleSignIn = null;
        facebookSignIn = null;
        switchForm = null;
        authStatus = null;
        setContentView(R.layout.activity_today);
        applyInsets(findViewById(R.id.screen));
        journal = new JournalScreen(this, shownUid,
                shownUid.equals(restoredJournalUid) ? restoredHistoryDay : null);
        restoredJournalUid = null;
        restoredHistoryDay = null;
        journal.refresh();
        findViewById(R.id.open_camera).setOnClickListener(this::openMealAnalysis);
        findViewById(R.id.open_settings).setOnClickListener(view -> openSettings(false));
        findViewById(R.id.set_goal).setOnClickListener(view -> chooseCalorieGoal());
        findViewById(R.id.open_progress).setOnClickListener(this::openProgressMenu);
        findViewById(R.id.open_coach).setOnClickListener(view -> {
            if (hasSession(shownUid)) {
                startActivity(new Intent(this, CoachActivity.class).putExtra(CoachActivity.UID, shownUid));
            }
        });
    }

    private void openMealAnalysis(View anchor) {
        String uid = shownUid;
        String day = journal.day();
        PopupMenu menu = new PopupMenu(this, anchor);
        for (MealCameraActivity.Source source : MealCameraActivity.Source.values()) {
            menu.getMenu().add(source.title).setOnMenuItemClickListener(item -> {
                if (hasSession(uid)) {
                    mealAnalysis.launch(new Intent(this, MealCameraActivity.class)
                            .putExtra(MealCameraActivity.UID, uid)
                            .putExtra(MealCameraActivity.DAY, day)
                            .putExtra(MealCameraActivity.SOURCE, source.name()));
                }
                return true;
            });
        }
        menu.show();
    }

    private void openProgressMenu(View anchor) {
        if (!hasSession(shownUid)) {
            return;
        }
        String uid = shownUid;
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, R.id.progress_weekly, 0, R.string.weekly_title)
                .setIcon(R.drawable.ic_health_progress);
        menu.getMenu().add(0, R.id.progress_weight, 1, R.string.weight_short_title)
                .setIcon(R.drawable.ic_health_weight);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            menu.setForceShowIcon(true);
        }
        menu.setOnMenuItemClickListener(item -> {
            if (hasSession(uid)) {
                if (item.getItemId() == R.id.progress_weekly) {
                    weeklyOverview.launch(new Intent(this, WeeklyOverviewActivity.class)
                            .putExtra(WeeklyOverviewActivity.UID, uid));
                } else {
                    startActivity(new Intent(this, WeightActivity.class)
                            .putExtra(WeightActivity.UID, uid));
                }
            }
            return true;
        });
        menu.show();
    }

    private void chooseCalorieGoal() {
        String uid = shownUid;
        if (!hasSession(uid)) {
            return;
        }
        journal.showDialog(new AlertDialog.Builder(this)
                .setTitle(R.string.daily_goal_title)
                .setItems(new String[]{getString(R.string.calorie_plan_calculator),
                        getString(R.string.calorie_plan_manual)}, (dialog, choice) -> {
                    if (!hasSession(uid)) {
                        return;
                    }
                    if (choice == 0) {
                        startActivity(new Intent(this, CaloriePlanActivity.class)
                                .putExtra(CaloriePlanActivity.UID, uid));
                    } else {
                        openSettings(true);
                    }
                })
                .setNegativeButton(R.string.cancel, null));
    }

    private void openSettings(boolean openGoal) {
        if (hasSession(shownUid)) {
            startActivity(new Intent(this, SettingsActivity.class)
                    .putExtra(SettingsActivity.UID, shownUid)
                    .putExtra(SettingsActivity.OPEN_GOAL, openGoal));
        }
    }
}
