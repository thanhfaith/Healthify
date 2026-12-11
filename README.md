# 🌿 Healthify

## Giới thiệu

Healthify là ứng dụng Android tiếng Việt giúp bạn ghi nhật ký ăn uống, theo dõi vận động và quản lý mục tiêu calo. Bạn có thể tự nhập món ăn, dùng AI để ước tính dinh dưỡng từ ảnh hoặc mô tả, rồi xem tiến trình theo ngày và theo tuần.

## ✨ Chức năng chính

| Tính năng | Bạn có thể làm gì |
| --- | --- |
| Nhật ký bữa ăn | Ghi nhiều món trong một bữa, chỉnh khẩu phần, calo, carb, protein và chất béo. Xem lại nhật ký theo ngày. |
| Bữa đã lưu | Lưu các bữa thường ăn làm mẫu, dùng lại cho ngày đang chọn hoặc xóa từng món khỏi mẫu. |
| Ước tính món ăn bằng AI | Chụp ảnh, chọn ảnh có sẵn hoặc nhập mô tả. Xem lại và chỉnh kết quả trước khi ghi vào nhật ký. |
| Mục tiêu calo | Đặt mức kcal/ngày thủ công hoặc dùng máy tính để ước tính mục tiêu giảm cân, giữ cân hoặc tăng cân. |
| Theo dõi sức khỏe | Ghi buổi tập, lượng nước, cân nặng và chiều cao. Xem BMI, biểu đồ cân nặng và tổng quan tuần. |
| Trợ lý AI | Hỏi bằng tiếng Việt về dinh dưỡng và tập luyện. Nhận tối đa hai gợi ý video phù hợp từ kho 20 bài tập, kèm ảnh thu nhỏ, tên kênh và ngôn ngữ. |
| Tài khoản và nhắc nhở | Đăng nhập bằng email, Google hoặc Facebook. Đặt giờ nhắc ghi nhật ký trên điện thoại. |

## 🛠️ Công nghệ sử dụng

| Thành phần | Công nghệ và vai trò |
| --- | --- |
| Ứng dụng Android | Java 17, giao diện XML, AndroidX và Gradle. |
| Dữ liệu trên thiết bị | Room trên SQLite lưu nhật ký và mục tiêu theo tài khoản. SharedPreferences lưu lịch sử trợ lý và cấu hình nhắc nhở. |
| Camera và ảnh | CameraX chụp ảnh món ăn. Glide tải ảnh thu nhỏ của video. |
| Xác thực | Firebase Authentication, Android Credential Manager cho Google và Facebook Login SDK. |
| AI | Gemini qua Firebase AI Logic cho ước tính dinh dưỡng và trợ lý. Firebase App Check dùng Play Integrity để xác minh ứng dụng khi gọi dịch vụ. |
| Nhắc nhở | AlarmManager lên lịch và Android Notifications hiển thị thông báo. |

## 🧩 Kiến trúc hệ thống

```mermaid
flowchart LR
    U["Người dùng"] --> A["Ứng dụng Healthify trên Android"]
    A --> R[("Room / SQLite")]
    A --> P[("SharedPreferences")]
    A --> N["Android AlarmManager"]
    A --> C["Kho video tích hợp"]
    A --> F["Firebase Authentication"]
    A --> L["Firebase AI Logic"]
    A --> I["Firebase App Check / Play Integrity"]
    I -.-> L
    L --> G["Gemini Developer API"]
    A --> Y["YouTube và máy chủ ảnh thu nhỏ"]
```

- **Giao diện và xử lý trên máy.** Các màn hình Android điều phối nhập liệu, tính BMI, tính mục tiêu calo và tổng hợp nhật ký. [Mã nguồn ứng dụng](app/src/main/java/com/thanhfaith/healthify/)
- **Lưu trữ.** Room lưu bữa ăn, bữa mẫu, mục tiêu, buổi tập, lượng nước và số đo theo tài khoản. Nhật ký nằm trên thiết bị đã ghi và hiện chưa có đồng bộ giữa các máy. [JournalDatabase.java](app/src/main/java/com/thanhfaith/healthify/JournalDatabase.java)
- **Gợi ý video.** App gửi danh mục bài tập cùng câu hỏi cho Gemini, đối chiếu mã video trả về với kho tích hợp, rồi tải ảnh thu nhỏ và mở video bằng liên kết YouTube công khai. Kho gồm video tiếng Việt và tiếng Anh. [WorkoutVideoCatalog.java](app/src/main/java/com/thanhfaith/healthify/WorkoutVideoCatalog.java)

## 🔄 Luồng hoạt động chính

### Ghi bữa ăn và ước tính dinh dưỡng

1. Chọn ngày và bữa ăn. Nhập món thủ công, dùng lại bữa mẫu hoặc chọn **Ước tính AI**.
2. Với AI, chụp ảnh, chọn ảnh có sẵn hoặc nhập mô tả. Healthify gửi ảnh hoặc mô tả qua Firebase AI Logic để Gemini ước tính món, khẩu phần, calo và các chất dinh dưỡng.
3. Chỉnh lại kết quả nếu cần rồi lưu. Healthify lưu bữa ăn vào Room và cập nhật tổng calo của ngày đã chọn.

### Đặt mục tiêu và theo dõi tiến trình

1. Trong **Hôm nay → Sửa mục tiêu**, chọn **Đặt thủ công** để nhập kcal/ngày hoặc **Sử dụng máy tính** để nhận ước tính.
2. Máy tính dùng cân nặng, chiều cao, giới tính, tuổi và mức vận động thường ngày để ước tính nhu cầu duy trì. Nhánh giảm hoặc tăng cân hỏi thêm cân nặng mong muốn và mức điều chỉnh. Nhánh giữ cân bỏ qua hai bước này.
3. Xem kết quả rồi chọn **Áp dụng mục tiêu**. Ghi buổi tập, nước uống và số đo để theo dõi trong nhật ký, biểu đồ cân nặng và tổng quan tuần.

Máy tính dùng công thức EER (DRI 2023) cho người từ 20 tuổi, trong phạm vi áp dụng cho người không mang thai hoặc cho con bú. Chọn mức vận động dựa trên công việc và di chuyển thường ngày để tránh tính trùng các buổi tập đã ghi riêng. [Nguồn công thức EER](https://www.ncbi.nlm.nih.gov/books/NBK591034/)

> **Calo còn lại = Mục tiêu − calo đã ăn + calo tiêu hao từ buổi tập đã ghi.**

### Hỏi Trợ lý AI

1. Mở **Trợ lý AI** và hỏi về dinh dưỡng hoặc bài tập, chẳng hạn “Gợi ý bài toàn thân 15 phút với dây kháng lực cho người mới”.
2. Gemini trả lời dựa trên câu hỏi và lịch sử trò chuyện gần đây. Khi có video phù hợp trong kho, Healthify hiển thị tối đa hai thẻ gợi ý.
3. Chạm vào thẻ để mở YouTube. Lịch sử trò chuyện và các gợi ý được lưu trên thiết bị theo tài khoản.

## 📱 Cài APK để dùng thử

Mở tệp APK trên điện thoại Android 7.0 (API 24) trở lên. Nếu Android hỏi quyền cài ứng dụng từ nguồn này, cấp quyền cho ứng dụng đang mở tệp APK rồi tiếp tục cài. [Hướng dẫn cài ứng dụng Android](https://support.google.com/android/answer/9457058?hl=vi)

Đăng nhập lần đầu bằng Internet. Khi phiên đăng nhập còn hiệu lực, bạn có thể ghi bữa thủ công, xem nhật ký, tính mục tiêu và ghi số đo khi mất mạng. Ước tính AI, trợ lý và YouTube cần Internet trên điện thoại. Bản dùng Firebase AI Logic hoạt động độc lập với máy tính.

## ⚙️ Thiết lập cho lập trình viên

### Build ứng dụng

1. Clone kho mã và mở thư mục `Healthify` trong Android Studio. Dùng Android SDK Platform 37 và JDK 25 để chạy Gradle.
2. Trong Firebase Console, đăng ký app Android với package `com.thanhfaith.healthify`, tải `google-services.json` vào thư mục `app/` và bật **Authentication → Sign-in method → Email/Password**.
3. Đồng bộ Gradle và chạy biến thể `debug`, hoặc dùng các lệnh PowerShell sau.

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:lintDebug
```

APK nằm tại `app/build/outputs/apk/debug/app-debug.apk`. Có thể build để xem màn hình tài khoản khi thiếu cấu hình Firebase. Đăng nhập và AI cần cấu hình một dự án Firebase.

### Đăng nhập Google và Facebook

- **Google.** Chạy `.\gradlew.bat :app:signingReport`, thêm SHA-1 của chứng chỉ ký APK vào ứng dụng Android trong Firebase, bật phương thức Google và tải lại `app/google-services.json`. [Hướng dẫn Firebase](https://firebase.google.com/docs/auth/android/google-signin)
- **Facebook.** Thêm nền tảng Android trong Meta for Developers với package `com.thanhfaith.healthify`, lớp `com.thanhfaith.healthify.MainActivity` và key hash của chứng chỉ ký. Bật Facebook trong Firebase Authentication bằng App ID và App Secret, rồi thêm redirect URI do Firebase cung cấp vào **Valid OAuth Redirect URIs** của Meta. Với app Meta đang ở chế độ phát triển, dùng tài khoản có vai trò trong app để thử. [Hướng dẫn Firebase](https://firebase.google.com/docs/auth/android/facebook-login)
- Thêm App ID và Client Token vào `local.properties` ở thư mục gốc để build nút đăng nhập Facebook. App Secret được cấu hình trong Firebase Console.

```properties
facebook.appId=YOUR_META_APP_ID
facebook.clientToken=YOUR_META_CLIENT_TOKEN
```

### Firebase AI Logic và App Check

1. Trong Firebase AI Logic, chọn **Gemini Developer API** và hoàn tất thiết lập khóa do Firebase quản lý. Giữ khóa Gemini ngoài APK. [Hướng dẫn Firebase AI Logic](https://firebase.google.com/docs/ai-logic/get-started)
2. Bật Play Integrity API và đăng ký app trong **Firebase → App Check** với SHA-256 của chứng chỉ ký APK. Khi chỉ phân phối APK ngoài Google Play, cấu hình theo hàng **Exclusively outside Google Play** trong bảng hướng dẫn của Firebase. [Hướng dẫn App Check](https://firebase.google.com/docs/app-check/android/play-integrity-provider)
3. Dùng cấu hình mặc định hoặc đặt `ai.useLocalFunctions=false` trong `local.properties` để app gọi Firebase AI Logic trực tiếp. Trợ lý dùng các liên kết YouTube công khai nên không cần cấu hình YouTube Data API.

Git bỏ qua `app/google-services.json`, `local.properties` và `functions/.secret.local`.

<details>
<summary>Thử Cloud Functions Emulator trên Windows</summary>

Tùy chọn này chỉ dành cho **Ước tính AI** ở bản debug. Cần Node.js 22, Android Emulator, cấu hình Firebase và khóa Gemini. Đặt `ai.useLocalFunctions=true`, build lại rồi chạy lệnh từ thư mục dự án.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\start-local-ai.ps1
```

Script hỏi khóa lần đầu và lưu trong `functions/.secret.local`. Giữ terminal mở trong khi thử. Firebase Authentication và Gemini vẫn cần Internet. [Hướng dẫn Firebase Emulator Suite](https://firebase.google.com/docs/functions/local-emulator)

</details>

## ✅ Kiểm tra nhanh

| Thao tác | Kết quả mong đợi |
| --- | --- |
| Ghi bữa nhiều món, lưu làm mẫu và dùng lại | Ứng dụng điền lại các món để chỉnh trước khi lưu vào ngày đang chọn. |
| Chụp ảnh, chọn ảnh và nhập mô tả | Cả ba cách đưa người dùng đến bước xem lại ước tính trước khi lưu. |
| Đặt mục tiêu calo và ghi một buổi tập | Mục tiêu chỉ đổi sau khi áp dụng. Calo tiêu hao được cộng vào số calo còn lại. |
| Ghi 70 kg và 175 cm | BMI hiển thị là 22,9. |
| Hỏi bài toàn thân với dây kháng lực | Trợ lý trả lời và có thể gợi ý video trong kho. Thẻ video mở YouTube khi chạm. |
| Mở lại app khi đã đăng nhập rồi tắt mạng | Vẫn xem và ghi nhật ký tại chỗ. Các luồng AI cần kết nối lại. |
