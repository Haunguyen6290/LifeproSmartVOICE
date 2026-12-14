# API Box Lifepro SmartVOICE — Supabase (bảng `boxes`)

Cập nhật: 14/12/2026 — khớp schema thật trên Supabase (đã đối chiếu) và app V2.6.13.

## 1. Kết nối

| Mục | Giá trị |
|---|---|
| Base URL | `https://kibxnlhgdprkevqnbtfy.supabase.co/rest/v1` |
| Bảng | `boxes` |
| View thống kê | `boxes_summary` |
| Hàm tìm kiếm | `rpc/search_boxes` |

Header bắt buộc cho mọi request:

```
apikey: <KEY>
Authorization: Bearer <KEY>
Content-Type: application/json
```

`<KEY>` là **service_role key** (JWT bắt đầu `eyJ...`), lấy trong `local.properties` dòng `supabase.key` của dự án Android.
Key này bỏ qua RLS, toàn quyền DB: chỉ để trong biến môi trường / file cấu hình phía server, **không commit git, không nhúng vào web client công khai**.

> Key `sb_secret_...` ghi trong `TELEMETRY_REQUIREMENTS.md` đã bị Supabase hủy ("Unregistered API key") — không dùng.

## 2. Cột bảng `boxes`

Bắt buộc khi INSERT: `device_model`, `device_manufacturer`, `android_version`, `app_version_code`, `app_version_name` (các cột còn lại có mặc định hoặc cho null).

**Tự động từ app (box gửi lên):**

| Cột | Kiểu | Ví dụ |
|---|---|---|
| android_id | text | `abc123...` (khóa upsert) |
| serial_number | text | `R58M...` |
| device_model | text | `Lifepro SmartBOX` |
| device_manufacturer | text | `QUALCOMM` |
| android_version | text | `16` |
| android_sdk_int | int | `34` |
| app_version_code | int | `42` |
| app_version_name | text | `2.6.13` |
| ram_total_gb | int | `8` |
| storage_total_gb | int | `128` |
| cpu_name | text | `Qualcomm SM6225` |
| cpu_max_freq | text | `2.40 GHz` |
| cpu_abi | text | `arm64-v8a, armeabi-v7a` |
| cpu_cores | int | `8` |
| build_brand, build_product | text | |
| locale, timezone | text | `vi_VN`, `Asia/Ho_Chi_Minh` |
| network_operator, network_country | text | `Viettel`, `vn` |
| last_seen_at | timestamptz | ISO-8601 UTC |
| metadata | jsonb | `build_fingerprint, build_id, build_display, build_model, build_device, build_board, build_hardware, android_security_patch` |

**Do dashboard / phần mềm quản lý nhập (app KHÔNG gửi, không ghi đè):**

| Cột | Kiểu | Ghi chú |
|---|---|---|
| box_name | text | Tên đặt cho box |
| customer_name, customer_phone, customer_address | text | Khách hàng |
| vehicle_info | text | VD `Audi A4 2020 - 30A-12345` |
| dealer_name | text | Đại lý |
| installation_date | date | `YYYY-MM-DD` |
| activation_code | text | Mã kích hoạt |
| is_activated | boolean | Mặc định `false` |
| activated_at | timestamptz | |
| activation_expires_at | timestamptz | null = vĩnh viễn |
| status | text | `active` \| `inactive` \| `warranty` \| `returned` \| `defective` (mặc định `active`) |
| warranty_until | date | |
| notes | text | |

**Hệ thống:** `id` (uuid), `first_seen_at`, `created_at`, `updated_at` (trigger tự cập nhật), `imei` (app hiện không gửi).

## 3. Box gửi / cập nhật thông số (upsert)

```
POST /boxes?on_conflict=android_id
Prefer: resolution=merge-duplicates
```

```json
{
  "android_id": "abc123",
  "serial_number": "R58M0001",
  "device_model": "Lifepro SmartBOX",
  "device_manufacturer": "QUALCOMM",
  "android_version": "16",
  "android_sdk_int": 34,
  "app_version_code": 42,
  "app_version_name": "2.6.13",
  "ram_total_gb": 8,
  "storage_total_gb": 128,
  "cpu_name": "Qualcomm SM6225",
  "cpu_max_freq": "2.40 GHz",
  "cpu_abi": "arm64-v8a, armeabi-v7a",
  "cpu_cores": 8,
  "build_brand": "Lifepro",
  "build_product": "bengal",
  "locale": "vi_VN",
  "timezone": "Asia/Ho_Chi_Minh",
  "network_operator": "Viettel",
  "network_country": "vn",
  "last_seen_at": "2026-12-14T03:00:00Z",
  "metadata": { "build_fingerprint": "...", "build_board": "..." }
}
```

- Chưa có `android_id` → INSERT; có rồi → UPDATE **chỉ những cột có trong body**. Vì vậy các cột khách hàng / kích hoạt / ghi chú không bị mất khi box gửi lại.
- Thành công: HTTP 201/200 (body rỗng trừ khi thêm `Prefer: return=representation`).
- App gửi lại mỗi khi đổi `app_version_code`, retry 3 lần (cách nhau 2s, 4s).

## 4. Đọc thông số box

| Việc | Request |
|---|---|
| Danh sách, phân trang | `GET /boxes?select=*&order=first_seen_at.desc&limit=50&offset=0` |
| Lấy theo android_id | `GET /boxes?android_id=eq.abc123` |
| Lấy theo id | `GET /boxes?id=eq.<uuid>` |
| Chưa kích hoạt | `GET /boxes?is_activated=eq.false&order=first_seen_at.desc` |
| Theo trạng thái | `GET /boxes?status=eq.warranty` |
| Theo đại lý | `GET /boxes?dealer_name=eq.<tên>` |
| Chọn cột | `GET /boxes?select=id,box_name,device_model,last_seen_at` |
| Hoạt động 7 ngày | `GET /boxes?last_seen_at=gte.2026-12-07T00:00:00Z` |
| Đếm tổng | `GET /boxes?select=id` + header `Prefer: count=exact`, `Range: 0-0` → đọc `Content-Range` |
| Thống kê tổng quan | `GET /boxes_summary` → `total_boxes, activated_boxes, pending_activation, active_boxes, warranty_boxes, active_last_7days, new_boxes_30days, avg_ram_gb, avg_storage_gb` |
| Tìm kiếm | `POST /rpc/search_boxes` body `{"search_term":"0912"}` (tìm theo tên box, khách, SĐT, android_id, IMEI, mã kích hoạt, thông tin xe) |

## 5. Phần mềm quản lý cập nhật box

Luôn lọc theo `id` (hoặc `android_id`) để không sửa nhầm hàng loạt.

**Kích hoạt:**
```
PATCH /boxes?id=eq.<uuid>
Prefer: return=representation
{ "activation_code": "LIFEPRO-XYZ789", "is_activated": true, "activated_at": "2026-12-14T03:00:00Z" }
```

**Thông tin khách hàng / xe / đại lý:**
```
PATCH /boxes?id=eq.<uuid>
{ "box_name": "Box Audi A4 - HN001", "customer_name": "Nguyễn Văn A", "customer_phone": "0912345678",
  "customer_address": "Hà Nội", "vehicle_info": "Audi A4 2020 - 30A-12345",
  "dealer_name": "Đại lý HN", "installation_date": "2026-12-10", "warranty_until": "2027-12-10",
  "status": "active", "notes": "..." }
```

**Ghi nhận box vừa đăng ký trước khi box chạy app** (tạo sẵn theo android_id rồi box tự merge khi gửi lên):
```
POST /boxes?on_conflict=android_id
Prefer: resolution=merge-duplicates
{ "android_id": "abc123", "device_model": "Lifepro SmartBOX", "device_manufacturer": "QUALCOMM",
  "android_version": "16", "app_version_code": 0, "app_version_name": "0", "customer_name": "..." }
```

**Xóa:** `DELETE /boxes?id=eq.<uuid>` — chỉ dùng khi chắc chắn, nên ưu tiên đổi `status` thành `returned` / `inactive`.

## 6. Lưu ý

- Chỉ gọi PATCH/DELETE kèm bộ lọc `?id=eq.…`; thiếu bộ lọc, PostgREST từ chối hoặc ghi cả bảng tùy cấu hình.
- Giá trị `status` ngoài 5 giá trị cho phép sẽ bị lỗi `valid_status` (HTTP 400).
- Phải có ít nhất một trong `android_id` / `imei` / `serial_number` (ràng buộc `at_least_one_identifier`).
- `ram_total_gb` / `storage_total_gb` là số đã làm tròn (1, 2, 4, 8, 16, 32 / 16, 32, 64, 128, 256).
- Lỗi thường gặp: 401 = sai key; 400 = sai kiểu dữ liệu / vi phạm ràng buộc; 409 = trùng khóa unique khi thiếu `on_conflict`.
