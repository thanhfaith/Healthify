# Healthify

Ứng dụng Android Java/XML, package `com.thanhfaith.healthify`. Firebase Authentication quản lý phiên. Room lưu bữa ăn và mục tiêu trên thiết bị theo UID. Ảnh chụp được gửi đến dịch vụ AI ngay sau khi chụp. Với ảnh thư viện hoặc mô tả bữa ăn, người dùng bấm **Ước tính calo** để gửi.

## Chạy trong Android Studio

1. Mở thư mục này, chọn JBR 25 đi kèm Android Studio làm Gradle JDK và cài Android SDK Platform 37. Ứng dụng hỗ trợ thiết bị từ API 23.
2. Trong Firebase Console, đăng ký Android app với package `com.thanhfaith.healthify`. Tải tệp `google-services.json` và đặt ở `app/google-services.json`.
3. Trong **Authentication → Sign-in method**, bật **Email/Password**. Sync Gradle và chạy trên thiết bị hoặc máy ảo có mạng.

Bản debug cũng build được khi chưa có tệp cấu hình. Hai màn hình tài khoản vẫn mở và hiển thị trạng thái thiếu Firebase. Để tạo APK từ PowerShell, chạy `.\gradlew.bat :app:assembleDebug`.

### Đăng nhập Google

1. Chạy `.\gradlew.bat :app:signingReport` và lấy SHA-1 của biến thể `debug`. Thêm dấu vân tay này vào **Project settings → General → Your apps** của ứng dụng Android `com.thanhfaith.healthify`.
2. Trong **Authentication → Sign-in method**, bật **Google**, chọn email hỗ trợ và lưu. Tải lại `google-services.json` có cấu hình OAuth rồi thay tệp trong thư mục `app`. [Hướng dẫn Firebase](https://firebase.google.com/docs/auth/android/google-signin)
3. Chọn biến thể `debug`. Trên điện thoại hoặc máy ảo có Google Play Services, mở **Healthify → Tiếp tục với Google** và chọn tài khoản. Kiểm tra ứng dụng mở **Hôm nay**, giữ phiên khi mở lại, và trở về màn hình đăng nhập sau khi đăng xuất. Hủy trình chọn tài khoản sẽ đưa bạn về biểu mẫu.

Bản `localDebug` dùng Firebase Auth Emulator cho tài khoản email/mật khẩu thử nghiệm. Luồng Google dùng dự án Firebase đã đăng ký.

### Đăng nhập Facebook

1. Trong Meta for Developers, tạo ứng dụng có Facebook Login và thêm nền tảng Android. Nhập package `com.thanhfaith.healthify`, Activity `com.thanhfaith.healthify.MainActivity` và key hash của chứng chỉ ký APK. Key hash là giá trị SHA-1 từ `:app:signingReport` sau khi bỏ dấu hai chấm, giải mã hex và mã hóa Base64. [Hướng dẫn Meta](https://developers.facebook.com/docs/facebook-login/android/)
2. Trong Firebase Console, vào **Authentication → Sign-in method → Facebook**. Bật phương thức này và nhập **App ID** và **App Secret** của ứng dụng Meta. Sao chép OAuth redirect URI Firebase hiển thị vào **Valid OAuth Redirect URIs** trong phần cài đặt Facebook Login. [Hướng dẫn Firebase](https://firebase.google.com/docs/auth/android/facebook-login)
3. Thêm hai dòng dưới đây vào `local.properties` ở thư mục gốc, giữ nguyên dòng cấu hình Android SDK. Lấy **Client Token** trong **App settings → Advanced** của Meta. **App Secret** chỉ nhập trong Firebase Console.

```properties
facebook.appId=YOUR_META_APP_ID
facebook.clientToken=YOUR_META_CLIENT_TOKEN
```

4. Sync Gradle và chạy biến thể `debug`. Nếu ứng dụng Meta đang ở chế độ phát triển, dùng tài khoản có vai trò phù hợp trong ứng dụng Meta để thử. Chọn **Tiếp tục với Facebook**, kiểm tra **Hôm nay**, sau đó kiểm tra đăng xuất và hủy hộp thoại Facebook. Bản `localDebug` dùng tài khoản email/mật khẩu của Firebase Auth Emulator.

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
- Pixel 7 và Firebase Auth Emulator đã chạy đăng ký, đăng nhập, email trùng, mật khẩu sai, đăng xuất và giữ phiên sau khi dừng tiến trình. Đã kiểm tra lỗi bỏ trống email, xác nhận mật khẩu sai, thêm/sửa/xóa bữa ăn, chọn ngày lịch sử, tổng calo, mục tiêu và tách dữ liệu theo hai UID.
- Khi ngắt đường kết nối đến Firebase Auth Emulator, app giữ màn hình đăng nhập và báo kiểm tra mạng.
- Pixel 7 đã chạy chụp, chụp lại và chuyển từ CameraX sang biểu mẫu nhập tay.
- Bộ xử lý Cloud Functions đã qua kiểm tra cục bộ với phản hồi mô hình giả lập. Nghiệm thu với Firebase của nhóm, ảnh món thật và Gemini cần cấu hình bên dưới.

## Chạy luồng ước tính bằng AI

### Demo trên máy ảo với Firebase Spark

1. Tạo khóa Gemini trong Google AI Studio và kiểm tra project của khóa có quyền gọi model. [Tạo khóa](https://aistudio.google.com/apikey) · [Hạn mức Gemini](https://aistudio.google.com/rate-limit)
2. Mở máy ảo Android. Trong PowerShell tại thư mục dự án, chạy `powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\start-local-ai.ps1`. Nhập khóa ở lời nhắc dùng lần đầu. Giữ terminal mở khi demo. Khóa lưu trong `functions/.secret.local`, tệp này được bỏ qua trong Git. Nhấn **Ctrl+C** để dừng và xuất dữ liệu tài khoản thử về `.firebase/local-ai`.
3. Trong Android Studio, **Sync Gradle**, mở **Build Variants** và chọn **localDebug** cho module `app`. Bấm **Run** trên máy ảo Android. Có thể build bằng `.\gradlew.bat :app:assembleLocalDebug` từ PowerShell.
4. Mở **Healthify Local**, vào **Đăng ký** và tạo tài khoản thử. Bản này cài riêng với package `com.thanhfaith.healthify.local` và dùng Firebase Auth Emulator. Sau đó mở **Hôm nay → Ước tính AI** và thử mô tả hoặc ảnh món ăn.

Trình khởi động nối các cổng 9099 và 5001 từ máy ảo sang laptop bằng ADB. Model Gemini chạy qua Internet và áp dụng hạn mức của project chứa khóa. Bản `debug` dùng project Firebase của nhóm, còn bản `localDebug` dùng project giả lập `demo-healthify`. [Firebase Emulator Suite](https://firebase.google.com/docs/functions/local-emulator)

### Triển khai để chạy trên Firebase

Máy chủ dùng Firebase Cloud Functions và Gemini 3.5 Flash-Lite. Để triển khai, dùng Node.js 22, Firebase CLI và Firebase project của nhóm trên gói Blaze. Thực hiện từ thư mục dự án, thay `PROJECT_ID` bằng ID cùng project với cấu hình Android. [Tài liệu Cloud Functions](https://firebase.google.com/docs/functions/get-started)

```powershell
npm --prefix functions ci
firebase functions:secrets:set GEMINI_API_KEY --project PROJECT_ID
firebase deploy --only functions:estimateMeal --project PROJECT_ID
```

Callable `estimateMeal` ở `us-central1` yêu cầu phiên Firebase hợp lệ. Bản Android này gửi một trong hai đầu vào sau.

- `{ "version": 2, "image": "<JPEG base64>" }`, tối đa 1 MiB sau giải mã.
- `{ "version": 2, "description": "Một bát cơm, một miếng gà nướng" }`, tối đa 1.000 ký tự.

Kết quả `ok` chứa danh sách `dishes`. Mỗi món có `name`, `portion` và `calories`. Ba giá trị `carbMg`, `proteinMg`, `fatMg` được tính bằng miligam, hoặc là `null` khi thiếu dữ liệu ước tính. Kết quả `unrecognized` cho phép thử lại hoặc nhập tay. Hàm tiếp tục hỗ trợ yêu cầu ảnh một món từ bản Android cũ. Khóa Gemini nằm trong Secret Manager.

Sau khi triển khai phiên bản hàm này, mở **Hôm nay → Ước tính AI** trên Android. Bấm **Chụp và ước tính** với một món rõ nét và kiểm tra biểu mẫu kết quả tự mở. Thử thêm một ảnh bữa nhiều món từ thư viện và một mô tả có khẩu phần. Kiểm tra món, khẩu phần, kcal và dinh dưỡng trong biểu mẫu trước khi bấm **Lưu**. Thử thêm ảnh mờ hoặc mất mạng để kiểm tra **Thử lại**, **Nhập tay** và thao tác hủy.
