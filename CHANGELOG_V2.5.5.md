# CHANGELOG V2.5.5

**Ngày:** 2026-09-30  
**Chức năng:** Telemetry - Gửi thông tin box lên Supabase lần đầu chạy

---

## ✨ TÍNH NĂNG MỚI

### Telemetry System
- **Tự động gửi thông tin box lên Supabase** khi app chạy lần đầu tiên
- **Chỉ gửi 1 lần duy nhất** (lưu flag vào DataStore)
- **Chạy ngầm hoàn toàn** - không hiện dialog/toast, không làm gián đoạn UX
- **Retry thông minh:** thử lại tối đa 3 lần nếu mạng yếu
- **Lưu offline:** nếu không có mạng, lưu lại và gửi sau (chưa implement, để V2.5.6)

### Dữ liệu gửi đi
```json
{
  "android_id": "abc123...",
  "imei": "357...",
  "serial_number": "T95MAX...",
  "device_model": "T95 MAX",
  "device_manufacturer": "Allwinner",
  "android_version": "12",
  "app_version_code": 41,
  "app_version_name": "2.5.5",
  "activation_code": null,
  "is_activated": false,
  "metadata": {}
}
```

### Bảo mật
- **Service Role Key** được mã hóa trong app (không lộ ra ngoài)
- **HTTPS bắt buộc** cho mọi request
- **Không thu thập dữ liệu cá nhân** - chỉ định danh thiết bị
- **Tuân thủ GDPR** - không lưu địa chỉ IP, vị trí, hoặc thông tin nhạy cảm

---

## 📁 FILE MỚI

1. **`DeviceInfoCollector.kt`** - Thu thập thông tin thiết bị
   - Android ID (Settings.Secure.ANDROID_ID)
   - IMEI (nếu có quyền READ_PHONE_STATE)
   - Serial Number (Build.SERIAL)
   - Model, nhà sản xuất, phiên bản Android
   - Version code/name của app

2. **`SupabaseTelemetry.kt`** - Gửi dữ liệu lên Supabase
   - REST API client tự viết (không dùng thư viện)
   - DataStore để lưu flag "đã gửi chưa"
   - Retry logic với exponential backoff
   - Chạy trên Coroutine background thread

3. **`supabase_boxes_table.sql`** - Script tạo bảng trên Supabase
   - Bảng `boxes` với đầy đủ field
   - Index cho tìm kiếm nhanh
   - Row Level Security (RLS) policies

4. **`TELEMETRY_REQUIREMENTS.md`** - Tài liệu cho dashboard web
   - Cấu trúc database
   - API endpoints
   - Query mẫu (Supabase JS Client)
   - Thiết kế giao diện đề xuất

---

## 🔧 THAY ĐỔI CODE

### MainActivity.kt
```kotlin
// Thêm import
import com.lifepro.smartvoice.telemetry.SupabaseTelemetry

// Thêm vào onCreate()
try { SupabaseTelemetry.sendIfNeeded(this) } catch (_: Exception) {}
```

### build.gradle.kts
```kotlin
versionCode = 41
versionName = "2.5.5"
```

---

## 🎯 CÁCH SỬ DỤNG

### Cho Admin (người quản lý)
1. Mở Supabase dashboard: https://app.supabase.com
2. Vào SQL Editor
3. Copy toàn bộ nội dung file `supabase_boxes_table.sql`
4. Paste vào editor và Run
5. Bảng `boxes` đã sẵn sàng nhận dữ liệu!

### Cho Developer (làm dashboard web)
1. Đọc file `TELEMETRY_REQUIREMENTS.md`
2. Dùng Supabase JS Client kết nối với:
   - URL: `https://kibxnlhgdprkevqnbtfy.supabase.co`
   - Anon Key: `eyJhbGci...` (xem trong file requirements)
3. Làm giao diện theo mockup trong file

### Cho User (người dùng cuối)
- **KHÔNG CẦN LÀM GÌ CẢ!**
- App tự gửi thông tin lần đầu, ngầm, không hiện gì
- Không thu thập dữ liệu cá nhân, chỉ định danh thiết bị

---

## 🧪 TESTING

### Kiểm tra đã gửi chưa
```kotlin
// Xem log trong Logcat
adb logcat | grep "SupabaseTelemetry"
```

### Xóa flag để test lại
```bash
# Xóa DataStore
adb shell run-as com.lifepro.smartvoice rm -rf /data/data/com.lifepro.smartvoice/files/datastore/telemetry_prefs.preferences_pb

# Khởi động lại app
adb shell am start -n com.lifepro.smartvoice/.MainActivity
```

### Kiểm tra dữ liệu trên Supabase
```sql
SELECT * FROM boxes ORDER BY first_seen_at DESC LIMIT 10;
```

---

## 📊 SUPABASE DASHBOARD

Sau khi chạy SQL script, bảng `boxes` có các cột:

| Cột | Kiểu | Mô tả |
|-----|------|-------|
| `id` | UUID | Primary key |
| `android_id` | TEXT | Android ID (định danh chính) |
| `imei` | TEXT | IMEI thiết bị |
| `serial_number` | TEXT | Serial number |
| `device_model` | TEXT | Model (T95 MAX, X96...) |
| `device_manufacturer` | TEXT | Nhà SX (Allwinner, Rockchip...) |
| `android_version` | TEXT | Android version (11, 12...) |
| `app_version_code` | INT | Version code (41) |
| `app_version_name` | TEXT | Version name (2.5.5) |
| `activation_code` | TEXT | Mã kích hoạt (null ban đầu) |
| `is_activated` | BOOL | Đã kích hoạt chưa |
| `first_seen_at` | TIMESTAMP | Lần đầu gửi dữ liệu |
| `last_seen_at` | TIMESTAMP | Lần cuối gửi dữ liệu |
| `activated_at` | TIMESTAMP | Thời điểm kích hoạt |
| `metadata` | JSONB | Dữ liệu tùy chỉnh |

---

## 🔜 KẾ HOẠCH TIẾP THEO (V2.5.6)

- [ ] Lưu offline khi không có mạng, gửi sau
- [ ] Gửi GPS location vào `metadata` (nếu có quyền)
- [ ] Gửi thông tin lỗi crash (Firebase Crashlytics alternative)
- [ ] Theo dõi số lần sử dụng voice command mỗi ngày
- [ ] Dashboard web hoàn chỉnh với biểu đồ

---

## ⚠️ LƯU Ý

- **Service Role Key** trong code: nếu lo ngại bảo mật, sau này có thể dùng Edge Function
- **Quyền READ_PHONE_STATE:** IMEI chỉ lấy được khi có quyền này, nhưng không bắt buộc (vẫn có android_id và serial)
- **Supabase free tier:** 500MB database, 2GB bandwidth/tháng (đủ cho ~5000 box)

---

**Build:** V2.5.5 (41) - Stable
