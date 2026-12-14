# CHANGELOG V2.4.1 - FIX HOME BUTTON

**Ngày:** 28/09/2026  
**Build:** versionCode 34  
**Tên:** V2.4.1-FIX-HOME

---

## 🎯 VẤN ĐỀ V2.4.0 CẦN GIẢI QUYẾT

### ❌ Sau khi xóa VoiceGate/VoiceVisibility → logic phân biệt HOME/VOICE bị lỗi

**Hiện tượng từ xe thực tế:**
```
Bấm phím vô-lăng liên tục:
→ "Nó vẫn ăn vào Home" 
→ "Bấm Home nó vẫn ra voice"
```

**Log từ ảnh người dùng:**
```
15:21:34 — Broadcast: launcherAssist-thông cả SESSION, LÀ HOME, không mở voice
15:21:34 — Broadcast: com.launcherAssist + chờ showSession SHOW= (PHÂN BIỆT HOME)
15:21:36 — Dispatcher: mở voice phân biệt-source=intent-auto  ← SAI! Đã phát hiện HOME nhưng vẫn mở
```

---

## 🔍 NGUYÊN NHÂN

### **VoiceTriggerService.kt dòng 142, 186 - Gọi biến đã xóa**

**V2.4.0 - CODE BỊ LỖI:**
```kotlin
val showingNow = VoiceDispatcher.isShowing() 
    || VoiceVisibility.isShowing      // ← ĐÃ XÓA nhưng vẫn gọi
    || VoiceGate.isHeld               // ← ĐÃ XÓA nhưng vẫn gọi
    || VoiceOverlayManager.isOverlayShowing()
```

**Hậu quả:**
- Khi HOME (không có Session) → `VoiceDispatcher.isShowing()` = false
- Chạy tiếp → **crash/undefined** khi gọi `VoiceVisibility.isShowing` / `VoiceGate.isHeld`
- Logic phân biệt HOME/VOICE bị phá → bấm HOME cũng mở voice

---

## ✅ GIẢI PHÁP V2.4.1

### 1️⃣ **BỎ TOÀN BỘ THAM CHIẾU VoiceGate/VoiceVisibility**

**File:** `VoiceTriggerService.kt`

**Dòng 38-41 (onCreate):**
```kotlin
// TRƯỚC V2.4.0:
try { VoiceVisibility.init(this) } catch (_: Exception) {}
try { VoiceGate.init(this) } catch (_: Exception) {}

// SAU V2.4.1:
// ← Đã xóa
```

**Dòng 142, 186 (logic phân biệt HOME/VOICE):**
```kotlin
// TRƯỚC V2.4.0:
val showingNow = VoiceDispatcher.isShowing() 
    || VoiceVisibility.isShowing 
    || VoiceGate.isHeld 
    || VoiceOverlayManager.isOverlayShowing()

// SAU V2.4.1:
val showingNow = VoiceDispatcher.isShowing() 
    || VoiceOverlayManager.isOverlayShowing()
```

**Kết quả:**
✅ Logic phân biệt HOME/VOICE chỉ dựa vào 2 nguồn thật:
- `VoiceDispatcher.isShowing()` - VoiceInteractionSession đang hiển thị
- `VoiceOverlayManager.isOverlayShowing()` - fallback overlay đang hiển thị

✅ Nếu 380ms sau broadcast mà **KHÔNG có** Session/Overlay → đúng là HOME → **không mở voice**

---

## 📊 SO SÁNH V2.4.0 vs V2.4.1

| Tình huống | V2.4.0 (NO-FLASH) | V2.4.1 (FIX-HOME) |
|---|---|---|
| **Bấm phím vô-lăng (VOICE)** | ✅ Overlay hiện ngay | ✅ Overlay hiện ngay |
| **Bấm HOME** | ❌ Vẫn mở voice (lỗi) | ✅ Không mở voice |
| **Logic phân biệt HOME/VOICE** | ❌ Gọi biến đã xóa → crash | ✅ Chỉ check Session/Overlay |
| **Settings "nháy"** | ✅ Đã fix (onShow < 16ms) | ✅ Đã fix (giữ nguyên) |

---

## 🔧 CÁC FILE THAY ĐỔI

### Sửa:
- `app/src/main/java/com/lifepro/smartvoice/assistant/VoiceTriggerService.kt`
  - **Dòng 38-41:** Bỏ `VoiceVisibility.init()` / `VoiceGate.init()` trong `onCreate()`
  - **Dòng 142:** Đơn giản hóa `showingNow` (bỏ VoiceVisibility/VoiceGate)
  - **Dòng 186:** Đơn giản hóa `showingNow` (bỏ VoiceVisibility/VoiceGate)
  - Sửa log message "overlay/gate/showing" → "overlay"

- `app/build.gradle.kts`
  - `versionCode = 34`
  - `versionName = "2.4.1-FIX-HOME"`

### Giữ nguyên:
- `LifeproSmartVoiceInteractionSession.kt` - onShow() đơn giản (V2.4.0)
- `VoiceDispatcher.kt` - logic điều phối
- `VoiceOverlayManager.kt` - fallback overlay
- Tất cả logic nghiệp vụ (VoicePipeline, RuleEngine, AI, mở app...)

---

## 🎯 KẾT LUẬN

**V2.4.1 = V2.4.0 + SỬA LỖI PHÂN BIỆT HOME/VOICE**

✅ **Giải quyết:** Bấm HOME vẫn mở voice (do gọi biến đã xóa)  
✅ **Logic mới:** Chỉ check `VoiceDispatcher.isShowing()` và `VoiceOverlayManager.isOverlayShowing()`  
✅ **Tương thích:** Giữ nguyên fix "Settings nháy" của V2.4.0

**Kịch bản hoạt động:**
1. **Bấm phím VOICE** → Box gửi broadcast → Android gọi `onShow()` → Session hiện (< 16ms) → sau 380ms check thấy `isShowing() = true` → xác nhận VOICE
2. **Bấm HOME** → Box gửi broadcast → Android KHÔNG gọi `onShow()` → không có Session → sau 380ms check thấy `isShowing() = false` → xác nhận HOME → không mở voice

---

## 📦 APK

- **Debug:** `app-debug.apk` (versionCode 34)
- **Thư mục:** `D:\Projects\8. Lifepro SmartVOICE\app\build\outputs\apk\debug\`

---

**Lifepro SmartVOICE Team**  
*Ngày 28/09/2026*
