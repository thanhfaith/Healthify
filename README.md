# Healthify

Healthify là ứng dụng Android tiếng Việt để ghi nhật ký ăn uống, theo dõi vận động và đặt mục tiêu sức khỏe. Bạn có thể nhập bữa ăn bằng tay, dùng AI để ước tính dinh dưỡng hoặc mở Trợ lý AI để hỏi về tập luyện và ăn uống.

## Tính năng

| Mục | Bạn có thể làm gì |
| --- | --- |
| **Nhật ký bữa ăn** | Ghi nhiều món trong một bữa, chỉnh khẩu phần, calo và các chất dinh dưỡng. Xem tổng calo và lịch sử theo ngày. |
| **Bữa đã lưu** | Lưu bữa thường ăn làm mẫu, dùng lại cho ngày đang chọn hoặc xóa từng món và cả bữa mẫu. |
| **Ước tính AI** | Chụp ảnh món ăn, chọn ảnh trong thư viện hoặc nhập mô tả. Kiểm tra và chỉnh kết quả trước khi lưu vào nhật ký. |
| **Mục tiêu calo** | Nhập kcal/ngày trực tiếp hoặc dùng máy tính để đề xuất mục tiêu giảm, giữ hoặc tăng cân. |
| **Vận động và tiến trình** | Ghi buổi tập, lượng nước uống, cân nặng và chiều cao. Xem BMI, biểu đồ cân nặng và tổng quan tuần. |
| **Trợ lý AI** | Hỏi đáp bằng tiếng Việt về tập luyện và dinh dưỡng. Gemini chọn tối đa hai video phù hợp từ kho bài tập có sẵn, kèm ảnh thu nhỏ, tên kênh và ngôn ngữ. |
| **Nhắc nhở và tài khoản** | Đặt giờ nhắc ghi nhật ký. Đăng nhập bằng email và mật khẩu, Google hoặc Facebook. |

## Cách dùng mục tiêu calo

Trong **Hôm nay → Sửa mục tiêu**, chọn **Đặt thủ công** hoặc **Sử dụng máy tính**. Máy tính lấy số đo gần nhất từ nhật ký nếu có và cho phép chỉnh lại trước khi tính. Khi chọn **Giảm cân** hoặc **Tăng cân**, cần nhập cân nặng mong muốn. Nhánh **Giữ cân** bỏ qua cân nặng mong muốn và mức điều chỉnh.

Máy tính ước tính nhu cầu giữ cân theo công thức EER (DRI 2023), sau đó áp dụng mức điều chỉnh đã chọn. Kết quả dành cho người từ 20 tuổi, trong trường hợp không mang thai hoặc cho con bú. Mục tiêu chỉ thay đổi khi bạn bấm **Áp dụng mục tiêu**. [Nguồn công thức EER](https://www.ncbi.nlm.nih.gov/books/NBK591034/)

**Calo còn lại = mục tiêu − calo đã ăn + calo tiêu hao từ buổi tập đã ghi.** Cả hai cách đặt mục tiêu dùng chung cách tính này trong **Hôm nay** và **Tổng quan tuần**. Khi dùng máy tính, chọn mức vận động dựa trên công việc và di chuyển thường ngày, bỏ qua các buổi tập sẽ ghi riêng để tránh tính hai lần.

## Cài đặt dự án

### Yêu cầu

- Android Studio với **Android SDK Platform 37** và **JDK 25** cho Gradle. Mã Java biên dịch ở mức ngôn ngữ Java 17.
- Điện thoại hoặc máy ảo chạy **Android 7.0 (API 24)** trở lên.
- Một dự án Firebase cho đăng nhập và các tính năng AI.

### Build và chạy

1. Clone kho mã rồi mở thư mục `Healthify` trong Android Studio.
2. Trong Firebase Console, đăng ký ứng dụng Android với package `com.thanhfaith.healthify`.
3. Tải `google-services.json` vào `app/google-services.json`.
4. Bật **Authentication → Sign-in method → Email/Password**.
5. Sync Gradle, chọn biến thể `debug` và chạy app. Để build từ PowerShell, có thể dùng các lệnh sau.

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:lintDebug
```

APK debug được tạo tại `app/build/outputs/apk/debug/app-debug.apk`. Nếu thiếu `google-services.json`, vẫn có thể build debug để xem màn hình tài khoản. Đăng nhập và AI cần dự án Firebase đã cấu hình.

### Đăng nhập bằng Google

1. Chạy `.\gradlew.bat :app:signingReport`. Thêm **SHA-1** của chứng chỉ ký bản APK đang dùng trong **Firebase → Project settings → Your apps**.
2. Bật **Google** trong **Authentication → Sign-in method**, tải lại `google-services.json` rồi thay tệp trong thư mục `app`. [Hướng dẫn Firebase](https://firebase.google.com/docs/auth/android/google-signin)

### Đăng nhập bằng Facebook

1. Tạo ứng dụng Facebook Login trong Meta for Developers và thêm nền tảng Android với package `com.thanhfaith.healthify`, Activity `com.thanhfaith.healthify.MainActivity` và key hash của chứng chỉ ký APK. Key hash là SHA-1 của chứng chỉ ở dạng Base64. [Hướng dẫn Meta](https://developers.facebook.com/docs/facebook-login/android/)
2. Bật **Facebook** trong **Firebase → Authentication → Sign-in method**, nhập **App ID** và **App Secret**. Thêm redirect URI từ Firebase vào **Valid OAuth Redirect URIs** của Meta. [Hướng dẫn Firebase](https://firebase.google.com/docs/auth/android/facebook-login)
3. Thêm hai dòng sau vào `local.properties` ở thư mục gốc, rồi sync Gradle và build lại. Nếu app Meta đang ở chế độ phát triển, dùng tài khoản có vai trò trong app Meta để kiểm thử.

```properties
facebook.appId=YOUR_META_APP_ID
facebook.clientToken=YOUR_META_CLIENT_TOKEN
```

### Cấu hình AI trên điện thoại

1. Bật **Gemini Developer API** trong **Firebase AI Logic** và hoàn tất thiết lập khóa do Firebase quản lý. [Hướng dẫn Firebase AI Logic](https://firebase.google.com/docs/ai-logic/get-started)
2. Bật **Play Integrity API** trong cùng dự án Google Cloud. Trong **Firebase → App Check**, đăng ký ứng dụng Android với **Play Integrity** và SHA-256 của chứng chỉ ký APK. Nếu chỉ cài app ngoài Google Play, trong **Advanced settings** bỏ yêu cầu **PLAY_RECOGNIZED** và **LICENSED**, rồi chọn **Device integrity**. [Hướng dẫn Firebase App Check](https://firebase.google.com/docs/app-check/android/play-integrity-provider)
3. Bỏ dòng `ai.useLocalFunctions` hoặc đặt `ai.useLocalFunctions=false` trong `local.properties`. Sau khi cài, các tính năng AI chạy qua Internet trên điện thoại và không cần cắm USB hay chạy một tiến trình trên máy tính.

`app/google-services.json`, `local.properties` và `functions/.secret.local` đã được bỏ qua trong Git. Cấu hình **App Secret** trong Firebase Console và giữ khóa Gemini ngoài APK.

Kho video nằm trong `WorkoutVideoCatalog.java`. Gemini đối chiếu nội dung trò chuyện với kho, còn app tải ảnh thu nhỏ và mở video qua liên kết YouTube công khai. Tính năng dùng cấu hình Firebase AI Logic ở trên và có thể chạy với Spark trong hạn mức Gemini của dự án.

<details>
<summary>Thử Cloud Functions Emulator trên Windows</summary>

Chế độ này chỉ dành cho luồng **Ước tính AI** ở bản debug. Cần Node.js 22, một Android Emulator đang chạy, cấu hình Firebase thật và một khóa Gemini. Đặt `ai.useLocalFunctions=true` trong `local.properties`, build lại, rồi chạy từ thư mục dự án.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\start-local-ai.ps1
```

Script hỏi khóa ở lần đầu và lưu vào `functions/.secret.local`. Hãy giữ terminal mở trong khi thử. Firebase Authentication và Gemini vẫn cần Internet. [Firebase Emulator Suite](https://firebase.google.com/docs/functions/local-emulator)

</details>

## Công nghệ và dữ liệu

- **Java, XML và Android Jetpack** cho giao diện và luồng sử dụng Android. **CameraX** hỗ trợ chụp ảnh món ăn.
- **Room** lưu nhật ký, mục tiêu, số đo và các bữa mẫu trên thiết bị theo tài khoản. Lịch sử trợ lý cũng được lưu riêng trên thiết bị. Nhật ký không tự đồng bộ sang điện thoại khác.
- **Firebase Authentication** quản lý đăng nhập. **Firebase App Check** dùng Play Integrity để xác minh yêu cầu đến Firebase AI Logic.
- **Gemini qua Firebase AI Logic** xử lý ảnh hoặc mô tả bữa ăn khi bạn yêu cầu ước tính. Khi hỏi Trợ lý AI, app gửi câu hỏi và nội dung trò chuyện gần đây để giữ ngữ cảnh.

## Kiểm tra nhanh

| Thao tác | Kết quả mong đợi |
| --- | --- |
| Đăng nhập, mở lại app rồi đăng xuất | App giữ phiên khi mở lại và trở về màn hình đăng nhập sau khi đăng xuất. |
| Ghi bữa nhiều món, lưu bữa mẫu và dùng lại | App điền sẵn các món để chỉnh trước khi lưu bữa mới. Xóa món khỏi mẫu giữ nguyên bữa đã ghi. |
| Thử chụp ảnh, chọn ảnh và nhập mô tả | Cả ba cách trả về kết quả ước tính để xem trước khi lưu. |
| Chọn máy tính calo rồi thử một buổi tập | Mục tiêu chỉ đổi sau khi áp dụng. Calo tiêu hao của buổi tập được tính vào số calo còn lại. |
| Ghi 70 kg và 175 cm | App hiển thị BMI 22,9 trong biểu mẫu và trong lịch sử sau khi lưu. |
| Hỏi Trợ lý AI về một bài tập | App hiển thị câu trả lời. Nếu có video phù hợp, app hiển thị ảnh thu nhỏ để mở video trên YouTube. |
