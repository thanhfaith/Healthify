package com.thanhfaith.healthify;

import android.annotation.SuppressLint;
import android.content.Context;

import androidx.core.content.ContextCompat;
import androidx.credentials.ClearCredentialStateRequest;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.exceptions.ClearCredentialException;

import com.facebook.FacebookSdk;
import com.facebook.login.LoginManager;
import com.google.android.gms.tasks.Task;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseUser;

final class AccountAuth {
    enum Method {
        EMAIL(R.string.auth_bad_credentials),
        GOOGLE(R.string.auth_google_error),
        FACEBOOK(R.string.auth_facebook_error);

        final int invalidCredentialMessage;

        Method(int invalidCredentialMessage) {
            this.invalidCredentialMessage = invalidCredentialMessage;
        }
    }

    private AccountAuth() {}

    static String accountName(Context context, FirebaseUser user) {
        String name = user.getDisplayName();
        if (name != null && !name.trim().isEmpty()) {
            return name.trim();
        }
        String email = user.getEmail();
        if (email != null && !email.trim().isEmpty()) {
            return email.trim();
        }
        String uid = user.getUid();
        return context.getString(R.string.account_short_id, uid.substring(Math.max(0, uid.length() - 8)));
    }

    static FirebaseAuth configuredInstance(Context context) {
        FirebaseApp app = FirebaseApp.initializeApp(context);
        return app == null ? null : FirebaseAuth.getInstance(app);
    }

    static Task<AuthResult> submit(FirebaseAuth auth, boolean registration,
                                   String email, String password) {
        return registration
                ? auth.createUserWithEmailAndPassword(email, password)
                : auth.signInWithEmailAndPassword(email, password);
    }

    @SuppressLint("DiscouragedApi")
    static String googleWebClientId(Context context) {
        // Google Services only generates this resource when the Firebase config includes a Web OAuth client.
        int id = context.getResources().getIdentifier(
                "default_web_client_id", "string", context.getPackageName());
        return id == 0 ? "" : context.getString(id).trim();
    }

    static void signOut(Context context, FirebaseAuth auth) {
        auth.signOut();
        if (FacebookSdk.isInitialized()) {
            LoginManager.getInstance().logOut();
        }
        if (!googleWebClientId(context).isEmpty()) {
            CredentialManager.create(context.getApplicationContext()).clearCredentialStateAsync(
                    new ClearCredentialStateRequest(), null, ContextCompat.getMainExecutor(context),
                    new CredentialManagerCallback<Void, ClearCredentialException>() {
                        @Override
                        public void onResult(Void result) {}

                        @Override
                        public void onError(ClearCredentialException error) {
                            android.util.Log.w("AccountAuth", "Could not clear credential state.");
                        }
                    });
        }
    }

    static int errorMessage(Exception cause, Method method) {
        if (cause instanceof FirebaseNetworkException) {
            return R.string.auth_network_error;
        }
        if (cause instanceof FirebaseTooManyRequestsException) {
            return R.string.auth_rate_limited;
        }
        if (cause instanceof FirebaseAuthException) {
            return switch (((FirebaseAuthException) cause).getErrorCode()) {
                case "ERROR_EMAIL_ALREADY_IN_USE" -> R.string.auth_email_used;
                case "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" ->
                        R.string.auth_account_uses_another_method;
                case "ERROR_INVALID_EMAIL" -> R.string.email_invalid;
                case "ERROR_WEAK_PASSWORD" -> R.string.auth_weak_password;
                case "ERROR_INVALID_CREDENTIAL", "ERROR_INVALID_LOGIN_CREDENTIALS",
                     "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND" ->
                        method.invalidCredentialMessage;
                case "ERROR_OPERATION_NOT_ALLOWED" -> R.string.auth_provider_disabled;
                case "ERROR_NETWORK_REQUEST_FAILED" -> R.string.auth_network_error;
                default -> R.string.auth_generic_error;
            };
        }
        return R.string.auth_generic_error;
    }
}
