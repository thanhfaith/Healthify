package com.thanhfaith.healthify;

import android.content.SharedPreferences;

import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.google.common.util.concurrent.FutureCallback;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.firebase.ai.FirebaseAI;
import com.google.firebase.ai.java.GenerativeModelFutures;
import com.google.firebase.ai.type.Content;
import com.google.firebase.ai.type.GenerateContentResponse;
import com.google.firebase.ai.type.GenerationConfig;
import com.google.firebase.ai.type.GenerativeBackend;
import com.google.firebase.ai.type.QuotaExceededException;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

public final class CoachChat extends ViewModel {
    static final String FULL_BODY_VIDEO = "TIcZPtkGlT0";
    static final String GLUTES_VIDEO = "Cbo_4hV6Zs4";

    private static final String GUIDE = "Bạn là trợ lý Healthify về vận động và dinh dưỡng. "
            + "Trả lời bằng tiếng Việt, ngắn gọn, dùng đoạn ngắn hoặc danh sách, văn bản thường. "
            + "Hỏi thêm khi cần biết mục tiêu, thời gian, dụng cụ, hạn chế vận động hoặc dị ứng. "
            + "Đưa ví dụ cụ thể, hướng dẫn kỹ thuật và điều chỉnh theo sức, ưu tiên món Việt dễ tìm. "
            + "Không chẩn đoán, kê thuốc, cổ vũ nhịn ăn hay tập quá sức. Với dấu hiệu cấp cứu, "
            + "khuyên dừng tập và tìm hỗ trợ y tế khẩn cấp. Chuyển câu hỏi ngoài chủ đề về sức khỏe. "
            + "Bạn chỉ thấy cuộc trò chuyện, không tự đọc nhật ký hoặc xem nội dung link. "
            + "Chỉ gợi ý video khi trả lời về bài tập và có video phù hợp trong danh sách dưới đây. "
            + "Ghi tên, thời lượng, ngôn ngữ và URL nguyên vẹn trên dòng riêng. "
            + "Với câu hỏi dinh dưỡng, trả lời bằng văn bản. Không phân tích link người dùng gửi. "
            + "Hana Giang Anh, tập toàn thân không bật nhảy 60 phút, tiếng Việt https://youtu.be/" + FULL_BODY_VIDEO + "\n"
            + "NHS, tập cơ mông 10 phút, tiếng Anh https://youtu.be/" + GLUTES_VIDEO;

    final MutableLiveData<Integer> status = new MutableLiveData<>(0);
    // Only complete question/answer pairs go into history.
    final List<String> messages = new ArrayList<>();
    String pending;
    String failed;
    private SharedPreferences store;
    private ListenableFuture<GenerateContentResponse> request;

    void load(SharedPreferences preferences) {
        if (store != null) return;
        store = preferences;
        try {
            JSONArray saved = new JSONArray(store.getString("messages", "[]"));
            for (int i = 0; i + 1 < saved.length(); i += 2) {
                messages.add(saved.getString(i));
                messages.add(saved.getString(i + 1));
            }
        } catch (org.json.JSONException invalidHistory) {
            messages.clear();
        }
    }

    void clear() {
        if (pending != null) return;
        messages.clear();
        failed = null;
        store.edit().remove("messages").apply();
        status.setValue(0);
    }

    void send(String question, Executor main) {
        if (pending != null || question.isEmpty()) return;
        pending = question;
        failed = null;
        status.setValue(R.string.coach_wait);
        try {
            Content instruction = new Content.Builder().addText(GUIDE).build();
            GenerationConfig config = new GenerationConfig.Builder().setMaxOutputTokens(4096).build();
            GenerativeModelFutures model = GenerativeModelFutures.from(
                    FirebaseAI.getInstance(GenerativeBackend.googleAI()).generativeModel(
                            "gemini-3.5-flash-lite", config, null, null, null, instruction));
            List<Content> turns = new ArrayList<>();
            for (int i = Math.max(0, messages.size() - 10); i < messages.size(); i++) {
                turns.add(new Content.Builder().setRole(i % 2 == 0 ? "user" : "model")
                        .addText(messages.get(i)).build());
            }
            turns.add(new Content.Builder().addText(question).build());
            Content first = turns.remove(0);
            request = model.generateContent(first, turns.toArray(new Content[0]));
            Futures.addCallback(request, new FutureCallback<GenerateContentResponse>() {
                @Override public void onSuccess(GenerateContentResponse response) {
                    String answer = response.getText();
                    if (answer == null || answer.trim().isEmpty()) {
                        fail(R.string.coach_error);
                        return;
                    }
                    messages.add(question);
                    messages.add(answer.trim());
                    if (messages.size() > 40) messages.subList(0, 2).clear();
                    store.edit().putString("messages", new JSONArray(messages).toString()).apply();
                    pending = null;
                    status.setValue(0);
                }

                @Override public void onFailure(Throwable error) {
                    fail(error instanceof QuotaExceededException ? R.string.coach_quota : R.string.coach_error);
                }
            }, main);
        } catch (RuntimeException error) {
            fail(R.string.coach_error);
        }
    }

    private void fail(int message) {
        failed = pending;
        pending = null;
        status.setValue(message);
    }

    @Override protected void onCleared() {
        if (request != null) request.cancel(true);
    }
}
