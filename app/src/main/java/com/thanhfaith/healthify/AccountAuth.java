package com.thanhfaith.healthify;

import android.content.Context;

import com.google.android.gms.tasks.Task;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;

final class AccountAuth {
    private AccountAuth() {}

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

    static int errorMessage(Exception cause) {
        if (cause instanceof FirebaseNetworkException) {
            return R.string.auth_network_error;
        }
        if (cause instanceof FirebaseTooManyRequestsException) {
            return R.string.auth_rate_limited;
        }
        if (cause instanceof FirebaseAuthException) {
            return switch (((FirebaseAuthException) cause).getErrorCode()) {
                case "ERROR_EMAIL_ALREADY_IN_USE" -> R.string.auth_email_used;
                case "ERROR_INVALID_EMAIL" -> R.string.email_invalid;
                case "ERROR_WEAK_PASSWORD" -> R.string.auth_weak_password;
                case "ERROR_INVALID_CREDENTIAL", "ERROR_INVALID_LOGIN_CREDENTIALS",
                     "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND" ->
                        R.string.auth_bad_credentials;
                case "ERROR_OPERATION_NOT_ALLOWED" -> R.string.auth_provider_disabled;
                case "ERROR_NETWORK_REQUEST_FAILED" -> R.string.auth_network_error;
                default -> R.string.auth_generic_error;
            };
        }
        return R.string.auth_generic_error;
    }
}
