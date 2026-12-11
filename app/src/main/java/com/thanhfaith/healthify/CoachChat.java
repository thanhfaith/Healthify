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
import com.google.firebase.ai.type.Schema;
import com.thanhfaith.healthify.WorkoutVideoCatalog.Video;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

public final class CoachChat extends ViewModel {
    private static final String GUIDE = "Bạn là trợ lý Healthify về vận động và dinh dưỡng. "
            + "Trả lời bằng tiếng Việt, ngắn gọn, dùng đoạn ngắn hoặc danh sách, văn bản thường. "
            + "Hỏi thêm khi cần biết mục tiêu, thời gian, dụng cụ, hạn chế vận động hoặc dị ứng. "
            + "Đưa ví dụ cụ thể, hướng dẫn kỹ thuật và điều chỉnh theo sức, ưu tiên món Việt dễ tìm. "
            + "Không chẩn đoán, kê thuốc, cổ vũ nhịn ăn hay tập quá sức. Với dấu hiệu cấp cứu, "
            + "khuyên dừng tập và tìm hỗ trợ y tế khẩn cấp. Chuyển câu hỏi ngoài chủ đề về sức khỏe. "
            + "Bạn chỉ thấy cuộc trò chuyện, không tự đọc nhật ký hoặc xem nội dung link. "
            + "Trả JSON có answer là câu trả lời và videoIds là mảng từ 0 đến 2 mã video trong kho dưới đây. "
            + "Chọn theo bài tập, thiết bị, thời lượng, trình độ và giới hạn người dùng nêu. "
            + "Ưu tiên video tiếng Việt khi phù hợp. Nếu người dùng muốn một video khác, "
            + "tránh lặp các mã đã đề xuất. Nếu không có video khớp hoặc chỉ hỏi về dinh dưỡng, "
            + "trả mảng rỗng. Không ghi URL trong answer. "
            + "Kho video (mã | tên | ngôn ngữ | chủ đề):" + WorkoutVideoCatalog.forPrompt();

    final MutableLiveData<Integer> status = new MutableLiveData<>(0);
    // Only complete question/answer pairs go into history.
    final List<Message> messages = new ArrayList<>();
    String pending;
    String failed;
    private SharedPreferences store;
    private ListenableFuture<GenerateContentResponse> request;
    private boolean cleared;

    record Message(String text, List<Video> videos) {
        static Message textOnly(String text) {
            return new Message(text, Collections.emptyList());
        }
    }

    void load(SharedPreferences preferences) {
        if (store != null) return;
        store = preferences;
        try {
            JSONArray saved = new JSONArray(store.getString("messages", "[]"));
            for (int i = 0; i + 1 < saved.length(); i += 2) {
                messages.add(Message.textOnly(saved.getString(i)));
                messages.add(readMessage(saved.get(i + 1)));
            }
        } catch (JSONException invalidHistory) {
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
            Map<String, Schema> fields = new HashMap<>();
            fields.put("answer", Schema.str());
            fields.put("videoIds", Schema.array(Schema.str()));
            GenerationConfig config = new GenerationConfig.Builder()
                    .setMaxOutputTokens(4096)
                    .setResponseMimeType("application/json")
                    .setResponseSchema(Schema.obj(fields))
                    .build();
            GenerativeModelFutures model = GenerativeModelFutures.from(
                    FirebaseAI.getInstance(GenerativeBackend.googleAI()).generativeModel(
                            "gemini-3.5-flash-lite", config, null, null, null, instruction));
            List<Content> turns = new ArrayList<>();
            for (int i = Math.max(0, messages.size() - 10); i < messages.size(); i++) {
                boolean user = i % 2 == 0;
                Message message = messages.get(i);
                turns.add(new Content.Builder().setRole(user ? "user" : "model")
                        .addText(user ? message.text() : writeMessage(message).toString()).build());
            }
            turns.add(new Content.Builder().addText(question).build());
            Content first = turns.remove(0);
            request = model.generateContent(first, turns.toArray(new Content[0]));
            Futures.addCallback(request, new FutureCallback<GenerateContentResponse>() {
                @Override public void onSuccess(GenerateContentResponse response) {
                    if (!cleared) handleResponse(question, response.getText());
                }

                @Override public void onFailure(Throwable error) {
                    if (!cleared) {
                        fail(error instanceof QuotaExceededException ? R.string.coach_quota : R.string.coach_error);
                    }
                }
            }, main);
        } catch (JSONException | RuntimeException error) {
            fail(R.string.coach_error);
        }
    }

    private void handleResponse(String question, String text) {
        if (text == null) {
            fail(R.string.coach_error);
            return;
        }
        String answer;
        List<Video> videos;
        try {
            JSONObject data = new JSONObject(text);
            answer = data.getString("answer").trim();
            videos = readVideos(data.optJSONArray("videoIds"));
        } catch (JSONException invalidResponse) {
            fail(R.string.coach_error);
            return;
        }
        if (answer.isEmpty()) {
            fail(R.string.coach_error);
        } else {
            complete(question, new Message(answer, videos));
        }
    }

    private static List<Video> readVideos(JSONArray ids) {
        if (ids == null) return Collections.emptyList();
        List<Video> videos = new ArrayList<>(2);
        for (int i = 0; i < ids.length() && videos.size() < 2; i++) {
            Video video = WorkoutVideoCatalog.find(ids.optString(i));
            if (video != null && !videos.contains(video)) videos.add(video);
        }
        return videos;
    }

    private void complete(String question, Message reply) {
        messages.add(Message.textOnly(question));
        messages.add(reply);
        if (messages.size() > 40) messages.subList(0, 2).clear();
        try {
            JSONArray history = new JSONArray();
            for (int i = 0; i < messages.size(); i++) {
                Message message = messages.get(i);
                history.put(i % 2 == 0 ? message.text() : writeMessage(message));
            }
            store.edit().putString("messages", history.toString()).apply();
        } catch (JSONException encodingError) {
            // Keep the current session even if history cannot be serialized.
        }
        pending = null;
        status.setValue(0);
    }

    private static Message readMessage(Object saved) throws JSONException {
        if (saved instanceof String oldReply) {
            JSONArray ids = new JSONArray();
            if (oldReply.contains("https://youtu.be/TIcZPtkGlT0")) {
                ids.put("TIcZPtkGlT0");
            }
            if (oldReply.contains("https://youtu.be/Cbo_4hV6Zs4")) {
                ids.put("Cbo_4hV6Zs4");
            }
            return new Message(oldReply, readVideos(ids));
        }
        if (!(saved instanceof JSONObject reply)) throw new JSONException("Invalid saved reply");
        return new Message(reply.getString("answer"), readVideos(reply.optJSONArray("videoIds")));
    }

    private static JSONObject writeMessage(Message message) throws JSONException {
        JSONArray ids = new JSONArray();
        for (Video video : message.videos()) ids.put(video.id());
        return new JSONObject().put("answer", message.text()).put("videoIds", ids);
    }

    private void fail(int message) {
        failed = pending;
        pending = null;
        status.setValue(message);
    }

    @Override protected void onCleared() {
        cleared = true;
        if (request != null) request.cancel(true);
    }
}
