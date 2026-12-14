# CHANGELOG V2.4.3 - FIX KEYCODE=3 (HOME)

**Ngày:** 28/09/2026  
**Build:** versionCode 36  
**Tên:** V2.4.3-FIX-KEYCODE3

---

## 🎯 VẤN ĐỀ V2.4.2 CẦN GIẢI QUYẾT

### ❌ Bấm phím vô-lăng → vẫn nhảy về HOME thay vì hiện voice card

**Log từ V2.4.2:**
```
16:14:17 — Broadcast-raw: com.launcher3.keyevent.assist | keyCode=3
16:14:17 — Broadcast: com.launcher3.keyevent.assist đã học (Session)
16:14:17 — Broadcast: launcherAssist đã học chỉ showSession 380ms
16:14:17 — Broadcast: launcherAssist đã học không Session -> HOME  ← ĐÂY!
16:14:18 — MainActivity: null tự học ngầm 2/3 trong 25s -> mở tạm
16:14:18 — OverlayWindow: đã dán
```

**Hiện tượng:**
- Bấm phím vô-lăng lần 3 → BOX GỬI 2 BROADCAST:
  1. `com.launcher3.keyevent.assist` + **keyCode=3** (HOME!)
  2. `nullIntent` (MainActivity)
- Cả 2 đều đã học → cả 2 đều chạy
- Kết quả: Voice card hiện NHƯNG vẫn nhảy HOME

---

## 🔍 NGUYÊN NHÂN

### **keyCode=3 = KEYCODE_HOME**

**Box gửi cùng lúc:**
```kotlin
1. Broadcast: com.launcher3.keyevent.assist
   └─ extras: keyCode=3  ← KEYCODE_HOME!
   
2. Intent: MainActivity (nullIntent)
   └─ Không có keyCode
```

**Tại sao lần 1-2 không lỗi?**
- Lần 1-2: Chưa học → chỉ `nullIntent` chạy → OK
- Lần 3: **CẢ 2 ĐÃ HỌC** → cả 2 chạy → HOME + Voice cùng lúc

**Tại sao V2.4.1 có logic "380ms phân biệt HOME" mà vẫn lỗi?**
- Logic 380ms chỉ phân biệt: "Có Session = VOICE, không Session = HOME"
- NHƯNG: keyCode=3 là **LỆNH HOME THẬT** từ Android, không liên quan Session
- → Dù có Session, keyCode=3 vẫn đẩy về màn hình chính

---

## ✅ GIẢI PHÁP V2.4.3

### **CHẶN keyCode=3 NGAY TẠI BROADCAST**

**File:** `VoiceTriggerService.kt` (dòng 91-96)

**TRƯỚC V2.4.2:**
```kotlin
override fun onReceive(context: Context?, intent: Intent?) {
    val action = intent?.action ?: return
    // Ghi log...
    
    // Tự học: khi đang HỌC thì mọi broadcast quanh lần bấm đều được gom
    val isLearningNow = ...
}
```

**SAU V2.4.3:**
```kotlin
override fun onReceive(context: Context?, intent: Intent?) {
    val action = intent?.action ?: return
    // Ghi log...
    
    // CHẶN keyCode=3 (HOME) - box gửi cả HOME + nullIntent cùng lúc
    val kcCheck = intent.getIntExtra("keyCode", 
        intent.getIntExtra("key_code", 
            intent.getIntExtra("keycode", -1)))
    if (kcCheck == 3) {
        try { TriggerSignals.record("Broadcast", "$action CHẶN keyCode=3 (HOME)") } 
        catch (_: Exception) {}
        return
    }
    
    // Tự học: khi đang HỌC thì mọi broadcast quanh lần bấm đều được gom
    val isLearningNow = ...
}
```

**Kết quả:**
✅ `com.launcher3.keyevent.assist` + keyCode=3 → **CHẶN NGAY**  
✅ `nullIntent` (MainActivity) → Chạy bình thường → Voice card hiện  
✅ Không còn nhảy HOME

---

## 📊 SO SÁNH CÁC BẢN

| Tình huống | V2.4.1 | V2.4.2 | V2.4.3 |
|---|---|---|---|
| **Bấm lần 1-2** | ✅ OK | ✅ OK | ✅ OK |
| **Bấm lần 3** | ❌ Nhảy HOME | ❌ Nhảy HOME | ✅ Chỉ Voice |
| **Logic phân biệt** | 380ms Session | 380ms Session | **+ Chặn keyCode=3** |
| **HOME button** | ✅ Đã chặn | ✅ Đã chặn | ✅ Đã chặn |
| **Settings nháy** | ✅ Đã fix | ✅ Đã fix | ✅ Đã fix |

---

## 🔧 CÁC FILE THAY ĐỔI

### Sửa:
- `app/src/main/java/com/lifepro/smartvoice/assistant/VoiceTriggerService.kt`
  - **Dòng 91-96:** Thêm check chặn keyCode=3 TRƯỚC khi xử lý broadcast
  - Logic: Đọc keyCode từ 3 tên khác nhau (keyCode/key_code/keycode)
  - Nếu = 3 → Ghi log "CHẶN keyCode=3 (HOME)" → return ngay

- `app/build.gradle.kts`
  - `versionCode = 36`
  - `versionName = "2.4.3-FIX-KEYCODE3"`

### Giữ nguyên:
- `MainActivity.kt` - finish() thay vì moveTaskToBack() (V2.4.2)
- `VoiceDispatcher.kt` - chặn HOME intent (V2.4.1)
- `LifeproSmartVoiceInteractionSession.kt` - onShow() < 16ms (V2.4.0)
- Tất cả logic nghiệp vụ (AI, TTS, mở app...)

---

## 🎯 KẾT LUẬN

**V2.4.3 = V2.4.2 + CHẶN keyCode=3**

✅ **Giải quyết:** Box gửi 2 broadcast cùng lúc (HOME + Voice)  
✅ **Cách làm:** Chặn mọi broadcast có keyCode=3 (KEYCODE_HOME)  
✅ **Tương thích:** Giữ nguyên tất cả fix trước (Settings nháy, HOME button, finish())

**Kịch bản hoạt động:**
1. **Bấm phím vô-lăng**
   - Box gửi: `com.launcher3.keyevent.assist` (keyCode=3) + `nullIntent`
   - VoiceTriggerService: Chặn broadcast keyCode=3 → return
   - MainActivity: Nhận nullIntent → mở voice
   - Kết quả: ✅ Chỉ voice card hiện, không nhảy HOME

2. **Bấm HOME thật**
   - Box gửi: HOME intent (ACTION_MAIN + CATEGORY_HOME)
   - VoiceDispatcher: Đã chặn từ V2.4.1
   - Kết quả: ✅ Không mở voice

---

## 📦 APK

- **Debug:** `app-debug.apk` (versionCode 36)
- **Thư mục:** `D:\Projects\8. Lifepro SmartVOICE\app\build\outputs\apk\debug\`

---

**Lifepro SmartVOICE Team**  
*Ngày 28/09/2026*
