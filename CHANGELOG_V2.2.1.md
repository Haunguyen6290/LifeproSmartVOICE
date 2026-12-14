# 📋 CHANGELOG V2.2.1 — Điều chỉnh timeout 6 giây

**Ngày:** 28/09/2026  
**Phiên bản:** 2.2.1-6S  
**Từ phiên bản:** 2.2.0-FULLSCREEN

---

## 🎯 Mục tiêu

Điều chỉnh thời gian chờ khi **bấm nhầm và im lặng** từ 3 giây lên **6 giây** để thoải mái hơn.

---

## ✅ Thay đổi chính

### 1. Tăng timeout "im lặng" từ 3s → 6s

**File:** `app/src/main/java/com/lifepro/smartvoice/speech/SpeechRecognizerEngine.kt`

**Thay đổi:**
```kotlin
const val NO_SPEECH_TIMEOUT_MS = 6_000L  // Trước: 3_000L
```

**Ý nghĩa:**
- ⏱️ **Bấm nhầm và im lặng:** Overlay tự tắt sau **6 giây** (thay vì 3 giây)
- ✅ **Nói ngay:** Tự động kéo dài lên **15 giây** để nói hết câu dài
- 🎯 **Không ảnh hưởng:** Người nói bình thường vẫn được 15 giây như cũ

---

## 📊 So sánh V2.2.0 vs V2.2.1

| Tình huống | V2.2.0 | V2.2.1 |
|-----------|--------|--------|
| Bấm → típ → nói ngay | ✅ 15 giây để nói | ✅ 15 giây để nói |
| Bấm → típ → im lặng suốt | ❌ 3 giây tự tắt (hơi nhanh) | ✅ 6 giây tự tắt (vừa phải) |
| Nói câu dài | ✅ Không bị cắt | ✅ Không bị cắt |
| Overlay toàn màn hình | ✅ 100% | ✅ 100% |

---

## 🔧 Chi tiết kỹ thuật

### Cơ chế hoạt động

1. **Ban đầu (chưa nói):** Đồng hồ 6 giây
   - Bấm nút → `startListening()`
   - Đếm ngược 6 giây
   - **NẾU IM LẶNG SUỐT → TẮT sau 6 giây**

2. **Khi bắt đầu nói:** Tự động kéo dài lên 15 giây
   - `onBeginningOfSpeech()` được gọi
   - Hủy đồng hồ 6 giây cũ
   - Đổi thành 15 giây để nói hết câu dài

3. **Tiếng típ:** Vẫn kêu sau ~0.5 giây (khi micro sẵn sàng)
   - Nói TRƯỚC típ: ✅ Vẫn bắt được (micro đã hoạt động)
   - Nói SAU típ: ✅ Còn ~5.5 giây để bắt đầu

---

## 📦 File thay đổi

1. `app/build.gradle.kts`:
   - `versionCode`: 30 → 31
   - `versionName`: "2.2.0-FULLSCREEN" → "2.2.1-6S"

2. `app/src/main/java/com/lifepro/smartvoice/speech/SpeechRecognizerEngine.kt`:
   - `NO_SPEECH_TIMEOUT_MS`: 3_000L → 6_000L

---

## 🚀 Cách test

### ✅ Test case 1: Bấm nhầm
1. Bấm nút voice
2. Im lặng suốt
3. **Kết quả:** Overlay tự tắt sau 6 giây

### ✅ Test case 2: Nói bình thường
1. Bấm nút voice
2. Nghe típ (~0.5s)
3. Nói: "Dẫn đường đến sân bay Nội Bài"
4. **Kết quả:** Có 15 giây để nói, không bị cắt

### ✅ Test case 3: Nói trước típ
1. Bấm nút voice
2. Nói NGAY (trước khi típ kêu)
3. **Kết quả:** Vẫn bắt được, không miss từ đầu

---

## 📱 APK

**Đường dẫn:** `D:\Projects\8. Lifepro SmartVOICE\App Debug\Ver2\`

- ✅ **SmartVOICE_v2.2.1_6S.apk** (12.3 MB) — Release
- ✅ **SmartVOICE_v2.2.1_debug.apk** (14.5 MB) — Debug

---

## 🎯 Tóm tắt

**Trước (V2.2.0):** Bấm nhầm im lặng → 3 giây tự tắt (hơi nhanh)  
**Sau (V2.2.1):** Bấm nhầm im lặng → **6 giây** tự tắt (vừa phải)

**Không ảnh hưởng:** Người nói bình thường vẫn có đủ 15 giây như cũ! ✅
