# API Contract — SOS Emergency App (Android ↔ Ktor Backend)

- **Phiên bản đề xuất**: `v1.0` (do Thanh Hải đề xuất gửi Hồng Gấm thống nhất; Vũ Bảo đối chiếu schema Room/Sync)
- **Giao thức**: REST over HTTPS (chỉ cho phép `http://10.0.2.2:8080` ở bản `debug` qua `network_security_config.xml`; bản `release` bắt buộc HTTPS).
- **Định dạng dữ liệu**: `application/json; charset=UTF-8`
- **Quy ước chung**:
  - **Thời gian**: ISO-8601 UTC có hậu tố `Z`, ví dụ `2026-12-16T12:30:45.123Z`.
  - **ID**: Chuỗi (`String`, khuyến nghị UUID v4 hoặc ULID) cho mọi thực thể (`userId`, `contactId`, `sosEventId`, `recipientId`). Cần thống nhất với Vũ Bảo vì là khóa chính bảng Room.
  - **Số điện thoại**: Chuẩn hóa E.164 (Việt Nam `09xxxxxxxx` → `+849xxxxxxxx`) khi lưu và ánh xạ.
  - **Idempotency**: Các request tạo/cập nhật quan trọng bắt buộc gửi header `Idempotency-Key: <uuid>`. Nếu server nhận lại cùng `Idempotency-Key` từ cùng `userId`, trả về kết quả đã lưu trước đó (`200 OK` hoặc `201 Created`) thay vì tạo bản ghi trùng.
  - **Xác thực**: Mọi endpoint (trừ `/auth/refresh` và các endpoint công khai nếu có) yêu cầu header `Authorization: Bearer <access_token>`.
  - **Phân trang**: `page` + `pageSize` (mặc định `page=1&pageSize=20`, tối đa `50`).

---

## 1. Cách backend xác định người nhận (Ánh xạ Số điện thoại ↔ Tài khoản ↔ FCM Token)

Khi người gửi tạo sự kiện SOS (`POST /sos`), app gửi danh sách `recipientContactIds` (tương ứng các bản ghi trong bảng `contacts`). Backend thực hiện ánh xạ như sau:

1. **Chuẩn hóa số điện thoại**: Đưa `contact.phone` về chuẩn **E.164** (`+84...`).
2. **Tra cứu tài khoản**: Tìm trong bảng `users` theo `phone_e164`:
   - **Trường hợp A — Người nhận ĐÃ có tài khoản (`hasAccount = true`, có `userId`)**:
     - Lấy toàn bộ `fcm_token` đang hoạt động của `userId` trong bảng `user_devices`.
     - Backend tạo bản ghi `sos_recipients` với `hasAccount = true`, `canAck = true`, `deliveryStatus = "QUEUED"`.
     - Backend gửi **FCM data message** (ưu tiên cao) tới các thiết bị của người nhận.
     - App người gửi vẫn có thể gửi thêm SMS (dự phòng khi người nhận tắt mạng).
     - Khi máy người nhận nhận được FCM trong `onMessageReceived`, app người nhận gọi **FCM delivery ack** (`POST /sos/{id}/recipients/{rid}/delivery` với `status = "DELIVERED"`, `channel = "FCM"`) — đây cũng là **đường dự phòng** khi nhà mạng không trả SMS delivery report.
     - Khi người nhận mở app và bấm *"Đã nhận được / Tôi đang hỗ trợ"*, app người nhận gọi `POST /sos/{id}/ack` → chuyển trạng thái thành `ACKNOWLEDGED`.
   - **Trường hợp B — Người nhận CHƯA có tài khoản (`hasAccount = false`, `userId = null`)**:
     - Backend tạo bản ghi `sos_recipients` với `hasAccount = false`, `canAck = false`, `deliveryStatus = "QUEUED"`.
     - Backend **không gửi FCM** (không có token).
     - App người gửi chỉ gửi **SMS** (kèm link bản đồ / thông tin vị trí).
     - **Không có ACK trong app**: trạng thái tối đa dừng ở `SENT` (khi máy gửi đi thành công) hoặc `DELIVERED` (chỉ khi nhà mạng trả SMS delivery report). UI phải hiển thị rõ ghi chú *"Chưa cài SOS Safe — chỉ nhận SMS"* để không gây hiểu nhầm.

---

## 2. Quy ước trạng thái người nhận (`deliveryStatus`) & Ánh xạ SD

| Giá trị API | Ý nghĩa kỹ thuật | Nguồn cập nhật hợp lệ | Lưu ý |
|---|---|---|---|
| `QUEUED` | Đang chờ gửi / nằm trong outbox | Backend tạo ban đầu hoặc app offline | Chưa rời thiết bị/hệ thống |
| `SENDING` | Đang gửi từ app / hệ thống | App người gửi (local UI) | Trạng thái trung gian |
| `SENT` | Đã gửi thành công khỏi thiết bị/hệ thống | App người gửi (`SmsManager` `sentIntent`) hoặc backend FCM send OK | **KHÔNG** có nghĩa người nhận đã thấy |
| `DELIVERED` | Đã chuyển phát tới thiết bị/nhà mạng | `SmsManager` `deliveryIntent` **HOẶC** đường dự phòng FCM data ack từ máy người nhận (`channel="FCM"`) | Nhiều nhà mạng VN không trả SMS delivery report nên cần dự phòng FCM |
| `ACKNOWLEDGED` | Người nhận chủ động xác nhận đang hỗ trợ | Chỉ duy nhất `POST /sos/{id}/ack` từ tài khoản người nhận (`hasAccount=true`) | Không bao giờ tự nâng từ `SENT`/`DELIVERED` |
| `FAILED` | Gửi thất bại (lỗi mạng/SMS không thể khắc phục) | App hoặc backend | Có thể retry |

> **Ghi chú về SD10 / SD11 / SD17 (giả định cần đối chiếu tài liệu gốc)**:
> - **SD10**: Comment trong mã nguồn đề cập *"mã OTP do server cấp khi tạo sự kiện SOS (xem SD10)"* → trường `otpCode` trong response `POST /sos`.
> - **SD11 / SD17**: Chưa có văn bản nguyên văn; tạm dùng bảng trạng thái kỹ thuật `SENT` / `DELIVERED` / `ACKNOWLEDGED` ở trên và sẽ chỉnh khi có đặc tả gốc.
> - Khi mở rộng enum `DeliveryStatus` ở Nhiệm vụ 3, giá trị mock cũ `RECEIVED` sẽ được chuyển thành `ACKNOWLEDGED` (và cập nhật toàn bộ `MockData.deliveries` + `DeliveryStatus.colors()`).

---

## 3. Định dạng lỗi chuẩn (Error Envelope)

Mọi mã lỗi `4xx` / `5xx` trả chung cấu trúc:

```json
{
  "error": {
    "code": "INVALID_TOKEN",
    "message": "Access token đã hết hạn",
    "details": {
      "field": "Authorization"
    },
    "requestId": "req-9f8c2a1b"
  }
}
```

| HTTP Status | Ý nghĩa & Hành vi kỳ vọng phía Android |
|---|---|
| `400 Bad Request` | JSON sai định dạng / thiếu header bắt buộc → không retry, báo lỗi |
| `401 Unauthorized` | Access token hết hạn/không hợp lệ → tự động gọi `POST /auth/refresh` 1 lần; nếu refresh thất bại → xóa token, điều hướng `LOGIN` |
| `403 Forbidden` | Không có quyền truy cập sự kiện (ví dụ không phải người gửi/người nhận) → không retry, hiển thị thông báo |
| `404 Not Found` | Sự kiện hoặc liên hệ không tồn tại → không retry |
| `409 Conflict` | Xung đột trạng thái (ví dụ sự kiện đã `ENDED` khi gửi vị trí/kết thúc lại, hoặc trùng `Idempotency-Key` với payload khác) |
| `422 Unprocessable Entity` | Dữ liệu không hợp lệ (số điện thoại sai, tọa độ ngoài phạm vi, `emergencyType` không hợp lệ) |
| `5xx` | Lỗi máy chủ tạm thời → retry có exponential backoff; nếu vẫn lỗi thì đẩy vào `SosOutbox` |

---

## 4. Danh sách Endpoint chi tiết

### 4.1. Làm mới Token — `POST /auth/refresh`
- **Headers**: `Content-Type: application/json` (không cần `Authorization`)
- **Request**:
```json
{
  "refreshToken": "eyJhbGciOiJIUzI1NiIs..."
}
```
- **Response `200 OK`**:
```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiIs...",
  "refreshToken": "eyJhbGciOiJIUzI1NiIs...",
  "expiresInSeconds": 3600,
  "userId": "usr-01JABC123"
}
```
- **Mã lỗi**: `400`, `401` (refresh token hết hạn/bị thu hồi), `500`.

---

### 4.2. Tạo sự kiện SOS — `POST /sos`
- **Headers**:
  - `Authorization: Bearer <access_token>`
  - `Idempotency-Key: <uuid>` *(bắt buộc — chống bấm trùng)*
- **Request**:
```json
{
  "emergencyType": "ACCIDENT",
  "message": "Cần hỗ trợ khẩn cấp ngay",
  "recipientContactIds": ["contact-1", "contact-2"],
  "location": {
    "latitude": 10.7756587,
    "longitude": 106.7004238,
    "accuracyMeters": 6.5,
    "address": "135 Nguyễn Huệ, Quận 1, TP.HCM",
    "recordedAt": "2026-12-16T12:30:40.000Z"
  },
  "locationConsentAt": "2026-12-16T12:30:35.000Z",
  "isTestMode": false,
  "clientCreatedAt": "2026-12-16T12:30:41.000Z"
}
```
- **Lưu ý `isTestMode = true`**: Server tạo bản ghi đánh dấu `isTestMode = true`, trả `otpCode` để test UI nhưng **KHÔNG** bắn FCM thật tới người thân (hoặc chỉ gửi vào thiết bị allowlist test).
- **Response `201 Created`** *(hoặc `200 OK` nếu trùng `Idempotency-Key`)*:
```json
{
  "id": "sos-01JXYZ999",
  "status": "ACTIVE",
  "emergencyType": "ACCIDENT",
  "message": "Cần hỗ trợ khẩn cấp ngay",
  "otpCode": "4921",
  "isTestMode": false,
  "createdAt": "2026-12-16T12:30:42.100Z",
  "locationConsentAt": "2026-12-16T12:30:35.000Z",
  "recipients": [
    {
      "recipientId": "rec-1",
      "contactId": "contact-1",
      "name": "Mẹ",
      "phoneE164": "+84901234123",
      "hasAccount": true,
      "canAck": true,
      "deliveryStatus": "SENT",
      "sentAt": "2026-12-16T12:30:42.300Z",
      "deliveredAt": null,
      "acknowledgedAt": null
    },
    {
      "recipientId": "rec-2",
      "contactId": "contact-2",
      "name": "Bố",
      "phoneE164": "+84902345456",
      "hasAccount": false,
      "canAck": false,
      "deliveryStatus": "QUEUED",
      "sentAt": null,
      "deliveredAt": null,
      "acknowledgedAt": null
    }
  ]
}
```
- **Mã lỗi**: `400`, `401`, `403`, `409`, `422`, `500`, `503`.

---

### 4.3. Kết thúc sự kiện SOS — `POST /sos/{id}/end`
- **Headers**: `Authorization: Bearer <access_token>`, `Idempotency-Key: <uuid>`
- **Request**:
```json
{
  "reason": "USER_SAFE",
  "endedAt": "2026-12-16T12:45:00.000Z"
}
```
- **Response `200 OK`**:
```json
{
  "id": "sos-01JXYZ999",
  "status": "ENDED",
  "endedAt": "2026-12-16T12:45:00.500Z"
}
```
- **Hành vi server**: Gửi FCM data message loại `SOS_ENDED` tới các người nhận `hasAccount = true` để màn hình người nhận cập nhật ngay trạng thái *"Sự kiện đã kết thúc"*.
- **Mã lỗi**: `401`, `403` (không phải người tạo sự kiện), `404`, `409` (đã kết thúc trước đó — nếu cùng `Idempotency-Key` vẫn trả `200 OK`), `500`.

---

### 4.4. Gửi lô vị trí định kỳ — `POST /sos/{id}/locations`
- **Headers**: `Authorization: Bearer <access_token>`, `Idempotency-Key: <uuid>`
- **Request**:
```json
{
  "samples": [
    {
      "latitude": 10.7757001,
      "longitude": 106.7005102,
      "accuracyMeters": 5.2,
      "speedMps": 1.4,
      "bearingDegrees": 82.0,
      "batteryPercent": 84,
      "recordedAt": "2026-12-16T12:31:00.000Z"
    }
  ]
}
```
- **Response `200 OK`**:
```json
{
  "acceptedCount": 1,
  "latestRecordedAt": "2026-12-16T12:31:00.000Z"
}
```
- **Mã lỗi**: `400`, `401`, `403`, `404`, `409` (sự kiện đã `ENDED` → app dừng gửi ngay), `422`, `500`.

---

### 4.5. Chi tiết sự kiện SOS (phía người gửi) — `GET /sos/{id}`
- **Headers**: `Authorization: Bearer <access_token>`
- **Response `200 OK`**:
```json
{
  "id": "sos-01JXYZ999",
  "status": "ACTIVE",
  "emergencyType": "ACCIDENT",
  "message": "Cần hỗ trợ khẩn cấp ngay",
  "otpCode": "4921",
  "isTestMode": false,
  "createdAt": "2026-12-16T12:30:42.100Z",
  "endedAt": null,
  "latestLocation": {
    "latitude": 10.7757001,
    "longitude": 106.7005102,
    "accuracyMeters": 5.2,
    "address": "135 Nguyễn Huệ, Quận 1, TP.HCM",
    "batteryPercent": 84,
    "recordedAt": "2026-12-16T12:31:00.000Z"
  },
  "recipients": [
    {
      "recipientId": "rec-1",
      "contactId": "contact-1",
      "name": "Mẹ",
      "phoneE164": "+84901234123",
      "hasAccount": true,
      "canAck": true,
      "deliveryStatus": "ACKNOWLEDGED",
      "deliveryChannel": "FCM",
      "sentAt": "2026-12-16T12:30:42.300Z",
      "deliveredAt": "2026-12-16T12:30:43.000Z",
      "acknowledgedAt": "2026-12-16T12:31:10.000Z"
    }
  ]
}
```
- **Mã lỗi**: `401`, `403`, `404`, `500`.

---

### 4.6. Lịch sử SOS — `GET /sos?filter=ALL&page=1&pageSize=20`
- **Query params**: `filter` (`ALL` | `SENT_BY_ME` | `RECEIVED_BY_ME`), `page` (mặc định `1`), `pageSize` (mặc định `20`, tối đa `50`).
- **Headers**: `Authorization: Bearer <access_token>`
- **Response `200 OK`**:
```json
{
  "items": [
    {
      "id": "sos-01JXYZ999",
      "emergencyType": "ACCIDENT",
      "status": "ENDED",
      "message": "Cần hỗ trợ khẩn cấp ngay",
      "address": "135 Nguyễn Huệ, Quận 1, TP.HCM",
      "createdAt": "2026-12-16T12:30:42.100Z",
      "endedAt": "2026-12-16T12:45:00.500Z",
      "acknowledgedCount": 2,
      "deliveredCount": 2,
      "totalRecipients": 3,
      "sentByMe": true
    }
  ],
  "page": 1,
  "pageSize": 20,
  "totalItems": 1,
  "hasMore": false
}
```
- **Mã lỗi**: `400`, `401`, `500`.

---

### 4.7. Quản lý liên hệ khẩn cấp — `GET / POST / PUT / DELETE /contacts`
- **`GET /contacts`**: Trả danh sách liên hệ sắp xếp theo `priority` tăng dần.
```json
{
  "items": [
    {
      "id": "contact-1",
      "name": "Mẹ",
      "phone": "+84901234123",
      "priority": 1,
      "email": "",
      "relation": "Mẹ",
      "hasAccount": true
    }
  ]
}
```
- **`POST /contacts`**: Tạo liên hệ mới → `201 Created` (trả object `Contact` kèm `id` và `hasAccount`).
- **`PUT /contacts/{id}`**: Cập nhật liên hệ → `200 OK`.
- **`DELETE /contacts/{id}`**: Xóa liên hệ → `204 No Content`.
- **Mã lỗi**: `400`, `401`, `404`, `409` (trùng số điện thoại), `422`, `500`.

---

### 4.8. Đăng ký / Cập nhật FCM Token — `PUT /devices/fcm-token`
- **Headers**: `Authorization: Bearer <access_token>`
- **Request**:
```json
{
  "deviceId": "android-installation-uuid",
  "fcmToken": "dK8x9...",
  "platform": "ANDROID",
  "appVersion": "1.0"
}
```
- **Response `204 No Content`** (hoặc `200 OK`).
- **Mã lỗi**: `400`, `401`, `422`, `500`.

---

### 4.9. Báo cáo trạng thái gửi / chuyển phát từ thiết bị — `POST /sos/{id}/recipients/{rid}/delivery`
- **Mục đích**:
  - Máy người gửi báo `status = "SENT"` / `"DELIVERED"` với `channel = "SMS"` (từ `SmsManager` `sentIntent`/`deliveryIntent`).
  - Máy người nhận báo `status = "DELIVERED"` với `channel = "FCM"` ngay trong `onMessageReceived` (đường dự phòng khi nhà mạng không trả SMS delivery report).
- **Headers**: `Authorization: Bearer <access_token>`, `Idempotency-Key: <uuid>`
- **Request**:
```json
{
  "status": "DELIVERED",
  "channel": "FCM",
  "reportedAt": "2026-12-16T12:30:43.000Z",
  "errorCode": null
}
```
- **Quy tắc server**: Chỉ cho phép tiến trạng thái theo thứ tự `QUEUED → SENT → DELIVERED → ACKNOWLEDGED`; bỏ qua nếu trạng thái hiện tại đã cao hơn (không lùi từ `ACKNOWLEDGED` về `DELIVERED`).
- **Response `200 OK`**:
```json
{
  "recipientId": "rec-1",
  "deliveryStatus": "DELIVERED",
  "updatedAt": "2026-12-16T12:30:43.100Z"
}
```
- **Mã lỗi**: `400`, `401`, `403`, `404`, `422`, `500`.

---

### 4.10. Người nhận xác nhận chủ động — `POST /sos/{id}/ack`
- **Headers**: `Authorization: Bearer <access_token>`, `Idempotency-Key: <uuid>`
- **Request**:
```json
{
  "note": "Mẹ đã thấy, đang gọi và tới ngay",
  "acknowledgedAt": "2026-12-16T12:31:10.000Z"
}
```
- **Response `200 OK`**:
```json
{
  "sosEventId": "sos-01JXYZ999",
  "recipientId": "rec-1",
  "deliveryStatus": "ACKNOWLEDGED",
  "acknowledgedAt": "2026-12-16T12:31:10.200Z"
}
```
- **Hành vi server**: Đẩy FCM data message loại `SOS_STATUS_UPDATED` về máy người gửi (nếu có token) để cập nhật `SentScreen` / `SosEventDetailScreen` ngay lập tức.
- **Mã lỗi**: `401`, `403` (user không thuộc danh sách người nhận của sự kiện này), `404`, `409` (sự kiện đã kết thúc), `500`.

---

### 4.11. Màn hình người nhận — `GET /sos/{id}/recipient-view`
- **Headers**: `Authorization: Bearer <access_token>`
- **Response `200 OK`**:
```json
{
  "id": "sos-01JXYZ999",
  "status": "ACTIVE",
  "emergencyType": "ACCIDENT",
  "message": "Cần hỗ trợ khẩn cấp ngay",
  "createdAt": "2026-12-16T12:30:42.100Z",
  "endedAt": null,
  "sender": {
    "userId": "usr-01JABC123",
    "displayName": "Thanh Hải",
    "phoneE164": "+84909999888"
  },
  "latestLocation": {
    "latitude": 10.7757001,
    "longitude": 106.7005102,
    "accuracyMeters": 5.2,
    "address": "135 Nguyễn Huệ, Quận 1, TP.HCM",
    "batteryPercent": 84,
    "recordedAt": "2026-12-16T12:31:00.000Z"
  },
  "myRecipientId": "rec-1",
  "myDeliveryStatus": "DELIVERED",
  "myAcknowledgedAt": null
}
```
- **Mã lỗi**: `401` (người nhận chưa đăng nhập → app lưu deep link `receiver/{id}` rồi chuyển `LOGIN`), `403`, `404`, `500`.

---

## 5. Cấu trúc FCM Data Message đề xuất (Backend → Android)

Backend bắt buộc dùng **data-only message** (không đặt block `notification`) để `SosFirebaseMessagingService.onMessageReceived` luôn chạy được cả khi app ở foreground, background và killed:

```json
{
  "message": {
    "token": "<target_fcm_token>",
    "android": {
      "priority": "HIGH",
      "ttl": "300s"
    },
    "data": {
      "eventType": "SOS_ALERT",
      "sosEventId": "sos-01JXYZ999",
      "recipientId": "rec-1",
      "senderName": "Thanh Hải",
      "emergencyType": "ACCIDENT",
      "message": "Cần hỗ trợ khẩn cấp ngay",
      "lat": "10.7757001",
      "lng": "106.7005102",
      "createdAt": "2026-12-16T12:30:42.100Z"
    }
  }
}
```

Các giá trị `data.eventType`:
- `SOS_ALERT`: Cảnh báo mới gửi tới người nhận (kích hoạt notification ưu tiên cao + báo `DELIVERED` qua FCM ack).
- `SOS_STATUS_UPDATED`: Cập nhật trạng thái người nhận (`DELIVERED` / `ACKNOWLEDGED`) gửi về máy người gửi.
- `SOS_ENDED`: Sự kiện đã kết thúc gửi tới máy người nhận.
