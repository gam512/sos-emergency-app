# Báo cáo Kỹ thuật & Checklist Kiểm thử — Cảm biến và Bảo mật Thiết bị (Thành viên 3: Chí Hải)

## 1. Tổng quan phạm vi triển khai

| Hạng mục | Liên kết SD/FR | Mã nguồn chính |
|---|---|---|
| Phát hiện lắc 3 lần & chống kích hoạt nhầm | FR04, SD07 | `sensor/ShakeDetectorEngine.kt`, `sensor/SosProtectionService.kt` |
| Giới hạn chạy nền, nút nguồn 5 lần & nút SOS thông báo | FR04, SD07 | `sensor/SosProtectionService.kt`, `sensor/ProtectionRuntimeCoordinator.kt` |
| Cài đặt & xác thực PIN an toàn / PIN ép buộc + Keystore | FR05, FR11, SD08, SD12, SD15 | `security/CryptoBox.kt`, `security/PinCryptoEngine.kt`, `security/PinManager.kt`, `ui/screens/SecurityScreens.kt`, `ui/components/PinVerifyDialog.kt` |
| Ghi âm bằng chứng có đồng ý, thông báo rõ & mã hóa | FR11, FR12, SD20 | `audio/AudioEvidenceEncryptor.kt`, `audio/AudioEvidenceCoordinator.kt`, `audio/SosAudioEvidenceService.kt` |
| Điểm bảo vệ & cấu hình bền vững | FR11, SD14 | `security/ProtectionSettings.kt`, `ui/screens/MainTabs.kt` |
| Giao diện ngụy trang minh bạch & an toàn | FR15 | `ui/screens/SecurityScreens.kt` (`DisguiseCalculatorScreen`) |

---

## 2. Đánh giá giới hạn kỹ thuật & quyết định thiết kế

### 2.1. Giới hạn chạy nền và 5 lần nhấn nút nguồn
- **Giới hạn hệ điều hành**: Từ Android 12+, tổ hợp nhấn nút nguồn 5 lần bị hệ điều hành (Android Emergency SOS / Samsung / Xiaomi / Pixel) chặn ở tầng hệ thống; ứng dụng bên thứ ba không được phép bắt sự kiện `KEYCODE_POWER` khi màn hình khóa. Ngoài ra Android 14+ (targetSdk 36) yêu cầu khai báo rõ `foregroundServiceType` cho mọi Foreground Service.
- **Giải pháp áp dụng**:
  1. Dùng `SosProtectionService` (`foregroundServiceType="specialUse"`, khai báo subtype `emergency_gesture_monitoring`) hiển thị **thông báo cố định minh bạch** kèm nút hành động **"🚨 Kích hoạt SOS"** trực tiếp trên thanh thông báo / màn hình khóa — hoạt động ổn định trên mọi thiết bị Android.
  2. Tùy chọn *"Nhấn nút nguồn 5 lần"* được đặt **mặc định TẮT**, ghi rõ nhãn *"thử nghiệm — không đảm bảo trên mọi máy"*, sử dụng cơ chế best-effort đếm 5 lần bật/tắt màn hình trong 3,5 giây (`PowerButtonBurstDetector`).
  3. Cảm biến gia tốc (`ShakeDetectorEngine`) lọc trọng lực 3 trục, yêu cầu biên độ về vùng yên tĩnh giữa mỗi lần lắc, khoảng cách tối thiểu `280ms`, cửa sổ tối đa `2500ms`, và thời gian hồi `10s` để chống kích hoạt nhầm khi đi bộ hoặc làm rơi điện thoại.

### 2.2. PIN an toàn & PIN ép buộc (SD12, SD15)
- **Bảo mật mật mã**: PIN 4–6 chữ số được băm bằng **PBKDF2-HMAC-SHA256** (100.000 vòng lặp, salt ngẫu nhiên 16 byte), so sánh bằng `MessageDigest.isEqual` (constant-time). Toàn bộ gói băm được mã hóa tiếp bằng khóa **AES-256-GCM trong `AndroidKeyStore`**. Ứng dụng không bao giờ lưu PIN thô, không log PIN, không gửi PIN lên server.
- **Chống dò PIN**: Khóa tạm 30 giây sau 5 lần nhập sai liên tiếp.
- **Đánh giá PIN ép buộc (Duress PIN)**:
  - Đã tách biệt hoàn toàn với PIN an toàn (bắt buộc khác nhau khi thiết lập).
  - Khi nhập PIN ép buộc ở `SentScreen` hoặc `SosEventDetailScreen`, UI đóng lại quay về Trang chủ như đã hủy nhưng **KHÔNG gọi `endActiveSos`**, **KHÔNG dừng chia sẻ vị trí** và **KHÔNG dừng ghi âm**.
  - *Khuyến nghị cần thống nhất thêm với Hồng Gấm (Backend)*: hiện backend chưa có cờ `duress_triggered` trong `PUT /api/sos/{id}/status`; nếu nhóm muốn gửi thông báo kín cho người thân khi nhập PIN ép buộc, cần bổ sung endpoint/flag phía backend ở giai đoạn tích hợp.

### 2.3. Ghi âm bằng chứng (SD20)
- **Minh bạch & đồng ý**: Tắt theo mặc định. Khi bật, người dùng phải đọc hộp thoại đồng ý rõ ràng và cấp quyền runtime `RECORD_AUDIO`.
- **Chạy độc lập an toàn**: Dùng dịch vụ riêng `SosAudioEvidenceService` (`foregroundServiceType="microphone"`), chỉ chạy khi phiên SOS thật đang hoạt động, luôn hiển thị thông báo *"Đang ghi âm bằng chứng"* kèm nút **"Dừng ghi âm"** và giới hạn tối đa 5 phút.
- **Khi bị từ chối quyền Micro**: Ứng dụng không crash, ghi nhận thông báo minh bạch và tiếp tục gửi SOS bình thường.
- **Mã hóa tệp**: Ngay khi dừng ghi, tệp `.m4a` thô được mã hóa AES-256-GCM (Android Keystore) thành `.m4a.enc` trong thư mục riêng của ứng dụng và xóa ngay tệp thô tạm thời. Người dùng có thể xóa các tệp đã lưu trong Cài đặt.

### 2.4. Giao diện ngụy trang (FR15)
- **Ưu tiên minh bạch và an toàn**: Không ẩn biểu tượng app khỏi launcher (tránh người dùng mất khả năng mở ứng dụng khẩn cấp). Chế độ máy tính khoa học chỉ là màn hình tạm thời trong app, có 2 lối thoát an toàn: nhập **PIN an toàn + `=`** hoặc bấm nút **"Thoát ngụy trang"** rõ ràng.

---

## 3. Checklist kiểm thử thiết bị thật

- [ ] **Từ chối quyền Micro (`RECORD_AUDIO`)**: Bật "Ghi âm bằng chứng" → chọn Từ chối → xác nhận app không crash, hiện hướng dẫn mở Cài đặt khi từ chối vĩnh viễn, và luồng gửi SOS vẫn chạy bình thường.
- [ ] **Từ chối quyền Thông báo (`POST_NOTIFICATIONS` Android 13+)**: Bật "Bảo vệ luôn bật" → xác nhận không crash.
- [ ] **Chống kích hoạt nhầm cảm biến lắc**: Đi bộ, bỏ điện thoại vào túi, đặt mạnh xuống bàn 1 lần → xác nhận KHÔNG mở đếm ngược SOS. Lắc dứt khoát 3 lần trong 2 giây → mở đếm ngược SOS.
- [ ] **Khóa màn hình**: Bật "Bảo vệ luôn bật" → khóa màn hình → kiểm tra nút **"🚨 Kích hoạt SOS"** trên thông báo màn hình khóa mở được đếm ngược SOS.
- [ ] **PIN an toàn & PIN ép buộc**:
  - Cài PIN an toàn `2468` và PIN ép buộc `9753` → thử nhập sai 5 lần → xác nhận khóa tạm 30 giây.
  - Ở màn hình Đếm ngược / Đã gửi SOS: nhập `9753` (PIN ép buộc) → màn hình quay về Trang chủ nhưng thông báo chia sẻ vị trí / ghi âm vẫn chạy ngầm; nhập `2468` (PIN an toàn) → dừng hẳn sự kiện SOS.
- [ ] **Khởi động lại app**: Đóng hẳn app và mở lại → các cài đặt trong tab Cử chỉ, Cài đặt an toàn và trạng thái PIN vẫn được giữ nguyên.
