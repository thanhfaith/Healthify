# Healthify

Ứng dụng Android Java/XML, package `com.thanhfaith.healthify`. Firebase Authentication quản lý phiên. Room lưu bữa ăn và mục tiêu trên thiết bị theo UID. CameraX gửi ảnh chỉ sau khi người dùng bấm **Ước tính calo**.

## Chạy trong Android Studio

1. Mở thư mục này, chọn JBR 25 đi kèm Android Studio làm Gradle JDK và cài Android SDK Platform 37. Ứng dụng hỗ trợ thiết bị từ API 23.
2. Trong Firebase Console, đăng ký Android app với package `com.thanhfaith.healthify`. Tải tệp `google-services.json` và đặt ở `app/google-services.json`.
3. Trong **Authentication → Sign-in method**, bật **Email/Password**. Sync Gradle và chạy trên thiết bị hoặc máy ảo có mạng.

Bản debug cũng build được khi chưa có tệp cấu hình. Hai màn hình tài khoản vẫn mở và hiển thị trạng thái thiếu Firebase. Để tạo APK từ PowerShell, chạy `.\gradlew.bat :app:assembleDebug`.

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

## Chạy phân tích ảnh

Máy chủ dùng Firebase Cloud Functions và Gemini 3.5 Flash-Lite. Để triển khai, dùng Node.js 22, Firebase CLI và Firebase project của nhóm trên gói Blaze. Thực hiện từ thư mục dự án, thay `PROJECT_ID` bằng ID cùng project với cấu hình Android. [Tài liệu Cloud Functions](https://firebase.google.com/docs/functions/get-started)

```powershell
npm --prefix functions ci
firebase functions:secrets:set GEMINI_API_KEY --project PROJECT_ID
firebase deploy --only functions:estimateMeal --project PROJECT_ID
```

Callable `estimateMeal` ở `us-central1` yêu cầu phiên Firebase hợp lệ. Đầu vào là `{ "image": "<JPEG base64>" }`, tối đa 1 MiB sau giải mã. Ví dụ cấu trúc đầu ra hợp lệ là `{ "status": "ok", "name": "Cơm gà", "portion": "1 đĩa", "calories": 550 }` hoặc `{ "status": "unrecognized" }`. Khóa Gemini nằm trong Secret Manager.

Sau khi triển khai, thử một ảnh rõ của một món, một ảnh mờ và một ảnh không có món. Với ảnh rõ, kiểm tra có thể sửa khẩu phần hoặc kcal trước khi lưu. Với ảnh không nhận diện được, mất mạng hoặc từ chối quyền camera, kiểm tra đường nhập tay. So sánh kết quả AI với khẩu phần đã đo nếu cần đánh giá sai số.
