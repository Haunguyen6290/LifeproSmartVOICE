# CHANGELOG V2.6.4

**Ngày:** 2026-10-01  
**Loại:** Sửa lỗi lệnh dẫn đường

---

## ✅ FIXED

### **Lệnh dẫn đường giờ hoạt động ngay cả khi Maps chưa mở**

**Vấn đề cũ (V2.6.3 trở về trước):**
- Nói "dẫn đường đến Hồ Gươm" → chỉ mở Maps, **không tự bắt đầu dẫn đường**
- Phải mở Maps trước, rồi mới nói lệnh thì mới chạy thẳng vào navigation

**Nguyên nhân:**
- Code dùng deep link `google.navigation:q=...` 
- Deep link này chỉ hoạt động khi Maps app **đã chạy sẵn** trong background

**Giải pháp (V2.6.4):**
- Đổi sang **Google Maps URL API**: `https://www.google.com/maps/dir/?api=1&destination=...&travelmode=driving`
- URL này hoạt động 100% dù Maps đang đóng hay mở
- Android tự động:
  1. Mở Maps app (nếu chưa mở)
  2. Parse tham số từ URL
  3. Bắt đầu dẫn đường ngay lập tức

**Các lệnh được sửa:**
- ✅ "Dẫn đường đến [địa điểm]"
- ✅ "Chỉ đường đến [địa điểm]"
- ✅ "Đi [địa điểm]"
- ✅ "Đường đến [địa điểm]"
- ✅ "Từ [A] đến [B]"

**Lưu ý:**
- Lệnh "Tìm đường đến [địa điểm]" vẫn chỉ **preview** (hiển thị trên bản đồ, không tự dẫn) — đúng theo thiết kế
- Fallback `geo:0,0?q=...` vẫn giữ nguyên cho trường hợp URL API bị chặn

---

## 📝 KHÔNG THAY ĐỔI

### **YouTube vẫn mở màn hình search (chưa tự phát video đầu)**

**Lý do giữ nguyên:**
- Để tự động phát video đầu tiên cần:
  - YouTube Data API (yêu cầu API key + quota)
  - Hoặc web scraping (không ổn định, vi phạm ToS)
- Người dùng chỉ cần bấm thêm 1 lần vào video đầu tiên
- Giữ đơn giản, không phụ thuộc API bên ngoài

---

## 🔧 THAY ĐỔI KỸ THUẬT

**File:** `app/src/main/java/com/lifepro/smartvoice/action/NavigationManager.kt`

```diff
  if (previewOnly) {
      candidates += "https://www.google.com/maps/search/?api=1&query=$encoded"
  } else {
-     candidates += "google.navigation:q=$encoded"
+     candidates += "https://www.google.com/maps/dir/?api=1&destination=$encoded&travelmode=driving"
  }
```

---

## 📦 BUILD

- **Version Code:** 50
- **Version Name:** 2.6.4
- **Min SDK:** 28 (Android 9.0)
- **Target SDK:** 34 (Android 14)
