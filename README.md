# Healthify

Ứng dụng Android Java/XML, package `com.thanhfaith.healthify`. Firebase Authentication quản lý phiên. Room lưu bữa ăn và mục tiêu trên thiết bị theo UID. Ảnh chụp được gửi đến dịch vụ AI ngay sau khi chụp. Với ảnh thư viện hoặc mô tả bữa ăn, người dùng bấm **Ước tính calo** để gửi.

## Chạy trong Android Studio

1. Mở thư mục này, chọn JBR 25 đi kèm Android Studio làm Gradle JDK và cài Android SDK Platform 37. Ứng dụng hỗ trợ thiết bị từ API 24.
2. Trong Firebase Console, đăng ký Android app với package `com.thanhfaith.healthify`. Tải tệp `google-services.json` và đặt ở `app/google-services.json`.
3. Trong **Authentication → Sign-in method**, bật **Email/Password**. Sync Gradle và chạy trên thiết bị hoặc máy ảo có mạng.

Bản debug cũng build được khi chưa có tệp cấu hình. Hai màn hình tài khoản vẫn mở và hiển thị trạng thái thiếu Firebase. Để tạo APK từ PowerShell, chạy `.\gradlew.bat :app:assembleDebug`.

### Đăng nhập Google

1. Chạy `.\gradlew.bat :app:signingReport` và lấy SHA-1 của biến thể `debug`. Thêm dấu vân tay này vào **Project settings → General → Your apps** của ứng dụng Android `com.thanhfaith.healthify`.
2. Trong **Authentication → Sign-in method**, bật **Google**, chọn email hỗ trợ và lưu. Tải lại `google-services.json` có cấu hình OAuth rồi thay tệp trong thư mục `app`. [Hướng dẫn Firebase](https://firebase.google.com/docs/auth/android/google-signin)
3. Chọn biến thể `debug`. Trên điện thoại hoặc máy ảo có Google Play Services, mở **Healthify → Tiếp tục với Google** và chọn tài khoản. Kiểm tra ứng dụng mở **Hôm nay**, giữ phiên khi mở lại, và trở về màn hình đăng nhập sau khi đăng xuất. Hủy trình chọn tài khoản sẽ đưa bạn về biểu mẫu.

### Đăng nhập Facebook

1. Trong Meta for Developers, tạo ứng dụng có Facebook Login và thêm nền tảng Android. Nhập package `com.thanhfaith.healthify`, Activity `com.thanhfaith.healthify.MainActivity` và key hash của chứng chỉ ký APK. Key hash là giá trị SHA-1 từ `:app:signingReport` sau khi bỏ dấu hai chấm, giải mã hex và mã hóa Base64. [Hướng dẫn Meta](https://developers.facebook.com/docs/facebook-login/android/)
2. Trong Firebase Console, vào **Authentication → Sign-in method → Facebook**. Bật phương thức này và nhập **App ID** và **App Secret** của ứng dụng Meta. Sao chép OAuth redirect URI Firebase hiển thị vào **Valid OAuth Redirect URIs** trong phần cài đặt Facebook Login. [Hướng dẫn Firebase](https://firebase.google.com/docs/auth/android/facebook-login)
3. Thêm hai dòng dưới đây vào `local.properties` ở thư mục gốc, giữ nguyên dòng cấu hình Android SDK. Lấy **Client Token** trong **App settings → Advanced** của Meta. **App Secret** chỉ nhập trong Firebase Console.

```properties
facebook.appId=YOUR_META_APP_ID
facebook.clientToken=YOUR_META_CLIENT_TOKEN
```

4. Sync Gradle và chạy biến thể `debug`. Nếu ứng dụng Meta đang ở chế độ phát triển, dùng tài khoản có vai trò phù hợp trong ứng dụng Meta để thử. Chọn **Tiếp tục với Facebook**, kiểm tra **Hôm nay**, sau đó kiểm tra đăng xuất và hủy hộp thoại Facebook.

## Nghiệm thu tài khoản và nhật ký

| Ca kiểm tra | Kết quả mong đợi |
| --- | --- |
| Email trống hoặc sai định dạng, mật khẩu trống, xác nhận khác mật khẩu | Báo tại trường tương ứng. |
| Đăng ký bằng email mới | Tạo tài khoản và mở **Hôm nay**. |
| Đăng ký lại email đã dùng | Báo trùng và giữ nguyên màn hình đăng ký. |
| Đăng nhập đúng hoặc sai mật khẩu | Tài khoản đúng mở **Hôm nay**. Sai mật khẩu giữ màn hình và báo lỗi. |
| Tắt mạng rồi gửi biểu mẫu | Có phản hồi lỗi mạng. Có thể gửi lại sau khi mạng hoạt động. |
| Dừng app rồi mở lại | Giữ phiên. Sau khi đăng xuất, nút Quay lại không mở được **Hôm nay**. |
| Thêm, sửa hoặc xóa bữa ăn và xem ngày khác | Danh sách và tổng kcal khớp với ngày đã chọn. |
| Đổi giữa hai UID trên cùng thiết bị | Mỗi UID có bữa ăn và mục tiêu riêng. |

## Kết quả kiểm tra cục bộ

- `assembleDebug` và `lintDebug` thành công.
- Đã kiểm thử đăng nhập Google và Facebook trên Pixel 7. Các ca đăng ký, đăng nhập, email trùng, mật khẩu sai, đăng xuất và giữ phiên đã được kiểm thử trong giai đoạn dùng Firebase Auth Emulator. Đã kiểm tra lỗi bỏ trống email, xác nhận mật khẩu sai, thêm/sửa/xóa bữa ăn, chọn ngày lịch sử, tổng calo, mục tiêu và tách dữ liệu theo hai UID.
- Pixel 7 đã chạy chụp, chụp lại và chuyển từ CameraX sang biểu mẫu nhập tay.
- Bộ xử lý Cloud Functions đã qua kiểm tra cục bộ với phản hồi mô hình giả lập. Nghiệm thu với Firebase của nhóm, ảnh món thật và Gemini cần cấu hình bên dưới.

## Chạy luồng ước tính bằng AI

### Điện thoại và máy ảo qua Internet (mặc định)

1. Trong [Firebase AI Logic](https://firebase.google.com/docs/ai-logic/get-started), chọn đúng dự án, bật Gemini Developer API và hoàn tất tạo khóa do Firebase quản lý. Có thể dùng Spark trong hạn mức miễn phí. Không đưa khóa Gemini vào APK.
2. Bỏ dòng ai.useLocalFunctions hoặc đặt giá trị false trong local.properties. Build và cài Healthify. Bản release luôn dùng Firebase AI Logic.
3. Đăng nhập, rút cáp và thử mô tả, ảnh thư viện hoặc chụp món ăn qua Wi-Fi hoặc dữ liệu di động. Không cần chạy script trên máy tính. Kiểm tra kết quả trước khi lưu. Nhật ký Room vẫn lưu riêng trên từng thiết bị.
4. Để Firebase chấp nhận yêu cầu AI từ điện thoại, bật Play Integrity API trong cùng dự án Google Cloud và đăng ký app với Play Integrity trong Firebase App Check. Thêm SHA-256 của chứng chỉ ký APK. Với bản cài ngoài Google Play, bỏ yêu cầu PLAY_RECOGNIZED và LICENSED, rồi chọn Device integrity. [Hướng dẫn Firebase](https://firebase.google.com/docs/app-check/android/play-integrity-provider?hl=vi)

### Tùy chọn thử hàm cục bộ trên máy ảo

1. Tạo khóa Gemini trong Google AI Studio và kiểm tra project của khóa có quyền gọi model. [Tạo khóa](https://aistudio.google.com/apikey) · [Hạn mức Gemini](https://aistudio.google.com/rate-limit)
2. Thêm `ai.useLocalFunctions=true` vào `local.properties` ở thư mục gốc. Đặt tệp cấu hình Firebase thật vào `app/google-services.json`.
3. Mở máy ảo Android. Trong PowerShell tại thư mục dự án, chạy `powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\start-local-ai.ps1`. Nhập khóa ở lời nhắc dùng lần đầu, rồi giữ terminal mở khi demo. Khóa lưu trong `functions/.secret.local`, tệp này được bỏ qua trong Git. Nhấn **Ctrl+C** để dừng.
4. Trong Android Studio, **Sync Gradle**, chọn biến thể `debug` và chạy **Healthify**. Đăng nhập bằng tài khoản Google, Facebook hoặc email của dự án Firebase, rồi mở **Hôm nay → Ước tính AI**.

ADB nối cổng 5001 của máy ảo với Functions Emulator trên laptop. Firebase Authentication và Gemini chạy qua Internet. Functions Emulator xác minh phiên Firebase thật trước khi gửi yêu cầu đến Gemini. [Firebase Emulator Suite](https://firebase.google.com/docs/functions/local-emulator)

Thư mục functions giữ hàm estimateMeal cho thử nghiệm cục bộ và các bản cũ.
