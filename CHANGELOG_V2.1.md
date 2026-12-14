# Lifepro SmartVOICE V2.1 — Sửa lỗi MISS 1-2 TỪ ĐẦU

## Vấn đề người dùng phát hiện (V2.0 và V1)

Khi bấm nút voice trên vô-lăng và **nói ngay**, 1-2 từ đầu tiên thường **bị nuốt mất**.

**Ví dụ:**
- Người dùng nói: "Mở nhạc Sơn Tùng"
- App chỉ nghe thấy: "nhạc Sơn Tùng" hoặc "Sơn Tùng"
- Kết quả: tìm sai hoặc không hiểu lệnh

## Nguyên nhân kỹ thuật

1. **Bấm nút voice → `SpeechRecognizer.startListening()` được gọi**
2. **Micro chưa sẵn sàng ngay lập tức** — cần 300-800ms để:
   - Hệ thống cấp quyền micro
   - Audio pipeline khởi động (AudioRecord, codec)
   - Google Speech Service thiết lập kết nối
3. **Người dùng phản xạ tự nhiên: bấm → nói ngay trong 0,2 giây**
4. → **Khoảng trống 300-600ms này nuốt mất 1-2 từ đầu**

## Giải pháp V2.1

### ✅ Phát âm "típ" báo hiệu sẵn sàng

**Cách hoạt động:**
1. Người dùng bấm nút voice
2. Màn hình hiện: **"Đang kết nối..."** (0,3-0,5 giây)
3. Khi `onReadyForSpeech()` được gọi → phát âm **"típ"** ngắn (80ms)
4. Màn hình đổi sang: **"Tôi nghe"** + sóng động
5. Người dùng **NGHE THẤY âm típ** → biết giờ mới nói được

**Lợi ích:**
- ✅ Người dùng **không cần nhìn màn hình** (quan trọng khi lái xe)
- ✅ **Nghe âm típ → nói** → không bị mất từ đầu
- ✅ Chuẩn UX (Google Assistant, Siri, Alexa đều dùng)
- ✅ Không tốn pin (chỉ phát âm 80ms)

### Thay đổi code

**File mới:**
- `app/src/main/java/com/lifepro/smartvoice/audio/ReadyBeep.kt`
  - Dùng `ToneGenerator` phát âm típ tức thì (không cần load file MP3)
  - Chống phát dồn (200ms debounce)
  - Fallback sang `AudioManager.playSoundEffect` nếu ToneGenerator lỗi

**File sửa:**
- `AndroidSpeechRecognizer.kt`: gọi `ReadyBeep.play()` trong `onReadyForSpeech()`
- `VoiceOverlayManager.kt`: hiện "Đang kết nối..." khi bắt đầu
- `LifeproSmartVoiceInteractionSession.kt`: tương tự
- `VoiceSessionUiState.kt`: thêm `statusHint` vào `Listening`
- `VoiceSessionOverlayView.kt`: hiển thị statusHint nếu có

## So sánh V2.0 vs V2.1

| Tình huống | V2.0 | V2.1 |
|------------|------|------|
| Bấm → nói ngay | ❌ Mất 1-2 từ đầu | ✅ Nghe típ → nói → không mất |
| Phải nhìn màn hình | ❌ Phải nhìn thấy "Tôi nghe" | ✅ Nghe âm → biết sẵn sàng |
| Đang lái xe | ❌ Nguy hiểm (nhìn màn hình) | ✅ An toàn (nghe âm) |

## Version Info

- **Version Code:** 29
- **Version Name:** 2.1.0-KIKI-BEEP
- **Build:** Release APK 13MB
- **Đường dẫn:** `app/build/outputs/apk/release/app-release.apk`

## Test trên xe

Sau khi cài APK, kiểm tra:
1. ✅ Bấm voice → nghe "típ" → nói → đủ từ
2. ✅ Nói các câu ngắn: "mở youtube", "tăng âm lượng", "về nhà"
3. ✅ Nói câu dài: "dẫn đường đến sân bay Nội Bài bằng Google Maps"
4. ✅ Không cần nhìn màn hình, chỉ nghe âm típ là biết

---
**Ngày phát hành:** 28/09/2026  
**Người phát hiện vấn đề:** Khách hàng (ông chủ)  
**Người sửa:** Claude Code (Lifepro team)
