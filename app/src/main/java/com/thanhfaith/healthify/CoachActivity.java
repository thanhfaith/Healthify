package com.thanhfaith.healthify;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.bumptech.glide.Glide;
import com.google.firebase.auth.FirebaseAuth;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CoachActivity extends ComponentActivity {
    static final String UID = "uid";
    private static final Pattern LINKS = Pattern.compile(
            "(?i)\\b(?:https?://)?(?:(?:www|m|music)\\.)?(?:youtube\\.com|youtu\\.be)/[^\\s<>\\[\\]()]+");
    private FirebaseAuth auth;
    private String uid;
    private CoachChat chat;
    private EditText input;
    private LinearLayout messages;
    private ScrollView scroll;
    private final FirebaseAuth.AuthStateListener session = ignored -> {
        if (!signedIn()) finish();
    };

    private boolean signedIn() {
        return auth != null && auth.getCurrentUser() != null && auth.getCurrentUser().getUid().equals(uid);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        uid = getIntent().getStringExtra(UID);
        auth = AccountAuth.configuredInstance(this);
        if (!signedIn()) {
            finish();
            return;
        }
        MainActivity.enableLightSystemBars(this);
        setContentView(R.layout.activity_coach);
        MainActivity.applyInsets(findViewById(R.id.screen));
        input = findViewById(R.id.coach_input);
        messages = findViewById(R.id.coach_messages);
        scroll = findViewById(R.id.coach_scroll);
        chat = new ViewModelProvider(this).get(CoachChat.class);
        chat.load(getSharedPreferences("coach_" + Uri.encode(uid), MODE_PRIVATE));
        findViewById(R.id.coach_back).setOnClickListener(v -> finish());
        findViewById(R.id.coach_clear).setOnClickListener(v -> new AlertDialog.Builder(this)
                .setMessage(R.string.coach_confirm).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.coach_clear, (dialog, which) -> chat.clear()).show());
        LinearLayout intro = findViewById(R.id.coach_intro);
        for (int example : new int[]{R.string.coach_exercise, R.string.coach_food, R.string.coach_plan}) {
            Button choice = new Button(this);
            choice.setText(example);
            choice.setAllCaps(false);
            choice.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            choice.setTextColor(getColor(R.color.primary));
            choice.setTextSize(16);
            choice.setBackgroundResource(R.drawable.journal_card);
            choice.setPadding(dp(16), dp(16), dp(16), dp(16));
            choice.setOnClickListener(v -> {
                input.setText(example);
                input.setSelection(input.length());
                input.requestFocus();
            });
            intro.addView(choice, row());
        }
        findViewById(R.id.coach_send).setOnClickListener(v -> {
            String question = input.getText().toString().trim();
            if (!signedIn() || question.isEmpty() || chat.pending != null) return;
            input.setText("");
            chat.send(question, ContextCompat.getMainExecutor(this));
        });
        chat.status.observe(this, this::render);
    }

    @Override protected void onStart() {
        super.onStart();
        if (signedIn()) auth.addAuthStateListener(session);
        else finish();
    }

    @Override protected void onStop() {
        if (auth != null) auth.removeAuthStateListener(session);
        super.onStop();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private LinearLayout.LayoutParams row() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(12);
        return params;
    }

    private void render(int status) {
        boolean busy = chat.pending != null;
        input.setEnabled(!busy);
        findViewById(R.id.coach_send).setEnabled(!busy);
        findViewById(R.id.coach_clear).setEnabled(!busy && !chat.messages.isEmpty());
        findViewById(R.id.coach_intro).setVisibility(chat.messages.isEmpty() && !busy ? View.VISIBLE : View.GONE);
        TextView notice = findViewById(R.id.coach_status);
        notice.setText(status == 0 ? "" : getString(status));
        notice.setTextColor(getColor(busy ? R.color.muted : R.color.error));
        if (chat.failed != null) {
            input.setText(chat.failed);
            input.setSelection(input.length());
            chat.failed = null;
        }
        messages.removeAllViews();
        for (int i = 0; i < chat.messages.size(); i++) {
            addMessage(chat.messages.get(i), i % 2 == 0);
        }
        if (busy) addMessage(chat.pending, true);
        scroll.post(() -> {
            View last = messages.getChildAt(messages.getChildCount() - 1);
            int y = last == null ? 0 : messages.getTop() + last.getTop();
            scroll.scrollTo(0, status == 0 ? y : messages.getBottom());
        });
    }

    private void addMessage(String text, boolean user) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.journal_card);
        if (user) card.setBackgroundTintList(getColorStateList(R.color.journal_track));
        card.setPadding(dp(16), dp(12), dp(16), dp(14));
        LinearLayout.LayoutParams params = row();
        if (user) params.setMarginStart(dp(28));
        messages.addView(card, params);
        TextView author = new TextView(this);
        author.setText(user ? R.string.coach_you : R.string.coach_title);
        author.setTextColor(getColor(R.color.primary));
        author.setTypeface(null, Typeface.BOLD);
        card.addView(author);
        TextView body = new TextView(this);
        body.setText(text);
        body.setTextSize(16);
        body.setTextColor(getColor(R.color.ink));
        body.setLineSpacing(0, 1.15f);
        body.setPadding(0, dp(6), 0, 0);
        body.setTextIsSelectable(true);
        card.addView(body);
        if (!user) {
            for (String id : videoIds(text)) addVideo(card, id);
        }
    }

    static Set<String> videoIds(String text) {
        Set<String> ids = new LinkedHashSet<>();
        Matcher links = LINKS.matcher(text);
        while (links.find()) {
            String link = links.group().replaceFirst("[.,!?;:]+$", "");
            Uri uri = Uri.parse(link.contains("://") ? link : "https://" + link);
            String host = uri.getHost();
            if (host == null) continue;
            host = host.toLowerCase(Locale.ROOT).replaceFirst("^(www|m|music)\\.", "");
            String path = uri.getPath();
            String id = null;
            if ("youtu.be".equals(host)) id = uri.getLastPathSegment();
            if ("youtube.com".equals(host)) {
                if ("/watch".equals(path)) id = uri.getQueryParameter("v");
                else if (path != null && path.matches("/(shorts|embed|live)/[\\w-]{11}/?")) {
                    id = uri.getLastPathSegment();
                }
            }
            if (CoachChat.FULL_BODY_VIDEO.equals(id) || CoachChat.GLUTES_VIDEO.equals(id)) {
                ids.add(id);
            }
        }
        return ids;
    }

    private void addVideo(LinearLayout card, String id) {
        LinearLayout video = new LinearLayout(this);
        video.setOrientation(LinearLayout.VERTICAL);
        video.setPadding(0, dp(12), 0, 0);
        ImageView image = new ImageView(this);
        image.setAdjustViewBounds(true);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        video.addView(image, -1, -2);
        Glide.with(this).load("https://i.ytimg.com/vi/" + id + "/mqdefault.jpg").into(image);
        TextView open = new TextView(this);
        open.setText(R.string.coach_video);
        open.setTextColor(getColor(R.color.primary));
        open.setGravity(Gravity.CENTER_VERTICAL);
        open.setMinHeight(dp(48));
        video.addView(open);
        video.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + id)));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, R.string.coach_no_browser, Toast.LENGTH_SHORT).show();
            }
        });
        card.addView(video);
    }
}
