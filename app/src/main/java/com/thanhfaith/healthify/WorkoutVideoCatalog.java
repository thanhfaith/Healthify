package com.thanhfaith.healthify;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

final class WorkoutVideoCatalog {
    record Video(String id, String title, String channel, String language, String tags) {
        String watchUrl() { return "https://www.youtube.com/watch?v=" + id; }
        String thumbnailUrl() { return "https://i.ytimg.com/vi/" + id + "/mqdefault.jpg"; }
    }

    private static final List<Video> VIDEOS = Collections.unmodifiableList(Arrays.asList(
            new Video("TIcZPtkGlT0", "Toàn thân không bật nhảy", "Hana Giang Anh", "VI", "60 phút · toàn thân, cardio nhẹ, ít va đập, tại nhà"),
            new Video("kCBWxDtthyg", "Toàn thân không dụng cụ", "Hana Giang Anh", "VI", "30 phút · toàn thân, kháng lực kết hợp cardio, không dụng cụ"),
            new Video("_MSI_HgTgEc", "Bài tập tay và vai", "Hana Giang Anh", "VI", "tay, vai, thân trên"),
            new Video("AkqiTWirMpI", "Kháng lực toàn thân với tạ tay", "Hana Giang Anh", "VI", "30 phút · tạ tay, toàn thân, trung cấp"),
            new Video("tXz4kqJWbyk", "Bài tập cơ bụng ngang", "Hana Giang Anh", "VI", "20 phút · cơ bụng ngang, core"),
            new Video("6mwP9ThiQZ0", "Yoga giãn mềm toàn thân", "Nguyễn Hiếu Yoga", "VI", "yoga, giãn cơ toàn thân, người mới"),
            new Video("R_B3dqZUiD4", "Căng giãn cơ thể cùng Hana Giang Anh", "Emdep TV", "VI", "giãn cơ toàn thân, linh hoạt"),
            new Video("Cbo_4hV6Zs4", "Bài tập cơ mông 10 phút", "NHS", "EN", "10 phút · mông, thân dưới"),
            new Video("06SW69PYAXI", "Bài tập cơ bụng 10 phút", "NHS", "EN", "10 phút · bụng, core"),
            new Video("8JZANbfvywI", "Bài tập chân 10 phút", "NHS", "EN", "10 phút · chân, thân dưới"),
            new Video("oLu9kwDzBdg", "Khởi động cơ bản 5 phút", "NHS", "EN", "5 phút · khởi động trước khi tập"),
            new Video("Z_d4rVxZTmY", "Thả lỏng sau tập 10 phút", "NHS", "EN", "10 phút · thả lỏng, giãn cơ nhẹ sau tập"),
            new Video("r0jxM7oo0Xg", "Pilates đứng và tập với ghế", "NHS", "EN", "Pilates, ghế, đứng, vận động nhẹ"),
            new Video("c0Xq8UEP-js", "Kháng lực toàn thân với dây", "HASfit", "EN", "15 phút · dây kháng lực, toàn thân, người mới hoặc trung cấp"),
            new Video("zzuvOnZ2HgE", "Toàn thân với tạ tay cho người mới", "HASfit", "EN", "15 phút · tạ tay, toàn thân, người mới"),
            new Video("xRt4LSANIoU", "Tập thân trên với tạ tay", "FitnessBlender", "EN", "10 phút · tạ tay, tay, vai, lưng, thân trên"),
            new Video("uCN9c13Yzw4", "Bài tập vai 10 phút", "HASfit", "EN", "10 phút · tạ tay, vai, cơ delta"),
            new Video("8A6Uai5sQVw", "Cardio nhẹ không bật nhảy", "FitnessBlender", "EN", "cardio, ít va đập, không bật nhảy, người mới"),
            new Video("v7AYKMP6rOE", "Yoga tại nhà cho người mới", "Yoga With Adriene", "EN", "20 phút · yoga, người mới, tại nhà"),
            new Video("k_SoCdUlBvM", "Đi bộ tại chỗ cho người mới", "Walk at Home", "EN", "1 dặm · đi bộ tại nhà, cardio nhẹ, người mới")
    ));

    private WorkoutVideoCatalog() {}

    static Video find(String id) {
        for (Video video : VIDEOS) {
            if (video.id().equals(id)) return video;
        }
        return null;
    }

    static String forPrompt() {
        StringBuilder catalog = new StringBuilder();
        for (Video video : VIDEOS) {
            catalog.append('\n').append(video.id()).append(" | ").append(video.title())
                    .append(" | ").append(video.language()).append(" | ").append(video.tags());
        }
        return catalog.toString();
    }
}
