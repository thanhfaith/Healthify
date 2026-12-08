package com.thanhfaith.healthify;

import android.Manifest;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Switch;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.ChecksSdkIntAtLeast;
import androidx.annotation.RequiresApi;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.thanhfaith.healthify.ReminderSchedule.Preference;
import com.thanhfaith.healthify.ReminderSchedule.Slot;

import java.util.Calendar;

public class RemindersActivity extends ComponentActivity {
    static final String UID = "uid";
    private final Slot[] slots = Slot.values();
    private String uid;
    private FirebaseAuth auth;
    private LinearLayout rows;
    private TimePickerDialog timePicker;

    private final FirebaseAuth.AuthStateListener sessionListener = source -> {
        if (!hasSession()) {
            finish();
        }
    };
    private final ActivityResultLauncher<String> permission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> refresh());

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        uid = getIntent().getStringExtra(UID);
        auth = AccountAuth.configuredInstance(this);
        if (!hasSession()) {
            finish();
            return;
        }
        MainActivity.enableLightSystemBars(this);
        setContentView(R.layout.activity_reminders);
        MainActivity.applyInsets(findViewById(R.id.screen));
        ViewCompat.setAccessibilityHeading(findViewById(R.id.reminders_title), true);
        findViewById(R.id.reminders_back).setOnClickListener(view -> finish());
        findViewById(R.id.reminders_enable_notifications)
                .setOnClickListener(view -> enableNotifications());
        rows = findViewById(R.id.reminders_slots);
        for (Slot slot : slots) {
            View row = getLayoutInflater().inflate(R.layout.reminder_row, rows, false);
            ((Switch) row.findViewById(R.id.reminder_enabled)).setText(slot.label);
            row.findViewById(R.id.reminder_time).setOnClickListener(view -> pickTime(slot));
            rows.addView(row);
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
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onStop() {
        if (auth != null) {
            auth.removeAuthStateListener(sessionListener);
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (timePicker != null) {
            timePicker.dismiss();
        }
        super.onDestroy();
    }

    private boolean hasSession() {
        return uid != null && auth != null && uid.equals(auth.getUid());
    }

    private void refresh() {
        if (!hasSession() || isFinishing()) {
            return;
        }
        ReminderSchedule.sync(this);
        boolean anyEnabled = false;
        for (int i = 0; i < slots.length; i++) {
            Slot slot = slots[i];
            Preference value = ReminderSchedule.read(this, uid, slot);
            View row = rows.getChildAt(i);
            Switch toggle = row.findViewById(R.id.reminder_enabled);
            toggle.setOnCheckedChangeListener(null);
            toggle.setChecked(value.enabled());
            toggle.setOnCheckedChangeListener((button, checked) -> {
                ReminderSchedule.update(this, uid, slot, new Preference(checked, value.minutes()));
                refresh();
                if (checked && needsRuntimePermission() && !ReminderSchedule.permissionRequested(this)) {
                    requestNotificationPermission();
                }
            });
            String time = formatTime(value.minutes());
            Button chooseTime = row.findViewById(R.id.reminder_time);
            chooseTime.setText(time);
            chooseTime.setContentDescription(
                    getString(R.string.reminders_time_label, getString(slot.label), time));
            anyEnabled |= value.enabled();
        }
        findViewById(R.id.reminders_permission_panel).setVisibility(
                anyEnabled && !ReminderSchedule.canNotify(this) ? View.VISIBLE : View.GONE);
    }

    private void pickTime(Slot slot) {
        if (!hasSession()) {
            return;
        }
        Preference value = ReminderSchedule.read(this, uid, slot);
        timePicker = new TimePickerDialog(this, (picker, hour, minute) -> {
            Preference current = ReminderSchedule.read(this, uid, slot);
            ReminderSchedule.update(this, uid, slot, new Preference(current.enabled(), hour * 60 + minute));
            refresh();
        }, value.minutes() / 60, value.minutes() % 60, DateFormat.is24HourFormat(this));
        timePicker.show();
    }

    private String formatTime(int minutes) {
        Calendar time = Calendar.getInstance();
        time.set(Calendar.HOUR_OF_DAY, minutes / 60);
        time.set(Calendar.MINUTE, minutes % 60);
        return DateFormat.getTimeFormat(this).format(time.getTime());
    }

    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
    private boolean needsRuntimePermission() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ContextCompat.checkSelfPermission(this,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED;
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private void requestNotificationPermission() {
        ReminderSchedule.recordPermissionRequest(this);
        permission.launch(Manifest.permission.POST_NOTIFICATIONS);
    }

    private void enableNotifications() {
        if (needsRuntimePermission() && (!ReminderSchedule.permissionRequested(this)
                || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            requestNotificationPermission();
        } else if (Build.VERSION.SDK_INT >= 26) {
            Intent settings = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            if (ReminderSchedule.channelBlocked(this)
                    && NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                settings.setAction(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_CHANNEL_ID, ReminderSchedule.CHANNEL);
            }
            startActivity(settings);
        } else {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
        }
    }
}
