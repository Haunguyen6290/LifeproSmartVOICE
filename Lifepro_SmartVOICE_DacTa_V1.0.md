# Lifepro SmartVOICE — ĐẶC TẢ NGHIỆP VỤ V1.0 (CHỐT)

**Ngày chốt:** 17/09/2026  
**Trạng thái:** ĐÃ CHỐT — được phép viết code  
**Đổi tên:** Toàn bộ `MAXVISS Voice` / `com.maxviss.voice` / `Maxviss*` trong spec gốc → `Lifepro SmartVOICE` / `com.lifepro.smartvoice` / `Lifepro*` / `SmartVoice*`  
**Spec gốc tham chiếu:** `MAXVISS_Voice_Technical_Spec_V1.0.md` (giữ nguyên để đối chiếu, không dùng tên cũ khi code)  
**Thiết bị mục tiêu:** Lifepro SmartBOX — Android 16 (SM6115, build `SM6115.Android16.EAU.2026-08-11-19-55 dev-keys`)  
**Triết lý:** **BẤM → NÓI → LÀM** — tập trung thực thi, không làm chatbot

---

## 1. Mục tiêu V1

App Android để người dùng chọn **Lifepro SmartVOICE làm Voice Assistant mặc định** của Box. Bấm nút Voice trên vô-lăng → Android chuyển invocation cho Assistant đã chọn → hiện lớp nổi → nghe tiếng Việt → hiểu → thực thi.

V1 = **11 tiêu chí Definition of Done trong spec gốc + các lệnh hằng ngày** (media, âm lượng, Home/Back, Cài đặt). Không ôm thêm gọi điện, thời tiết, đọc tin nhắn...

---

## 2. Định danh

| Hạng mục | Giá trị |
|---|---|
| Tên hiển thị | **Lifepro SmartVOICE** |
| Package | `com.lifepro.smartvoice` |
| Hiển thị trong Settings → Assistant | "Lifepro SmartVOICE" |
| Class chính | `LifeproSmartVoiceInteractionService`, `LifeproSmartVoiceInteractionSessionService`, `LifeproSmartVoiceInteractionSession` |

---

## 3. Kiến trúc tổng thể

```
Nút Voice vô-lăng
      ↓
Android Voice Assistant (ROLE_ASSISTANT)
      ↓
LifeproSmartVoiceInteractionService (VoiceInteractionService — entry point hệ thống)
      ↓
LifeproSmartVoiceInteractionSessionService → LifeproSmartVoiceInteractionSession
      ↓
Speech Layer (SpeechRecognizerEngine — abstraction, V1: Android Speech, ưu tiên vi-VN)
      ↓
Intent Engine → Rule Engine (trước) → AI Engine (sau, chỉ khi Rule không match)
      ↓
Action Registry (duyệt) → Action Router → AppLauncher / SearchManager / NavigationManager / MediaController / SystemActionManager
      ↓
YouTube / Google Maps / Vietmap Live / GOFA / Android System
```

Nguyên tắc:
- **Không bắt KeyEvent/MCU/Broadcast làm kiến trúc chính** — chỉ là fallback điều tra nếu firmware không chuyển invocation chuẩn.
- Không đưa UI nặng vào `VoiceInteractionService`; UI ở Session.
- Mọi action phải đi qua **Action Registry** mới được thực thi. AI không được tự tạo Intent/URL/shell ngoài Registry.
- **Rule trước AI:** lệnh có cấu trúc rõ (mở app, tăng âm lượng...) xử lý ngay trên máy; chỉ câu tự nhiên lạ mới gọi AI.

---

## 4. Luồng BẤM → NÓI → LÀM

```
Bấm nút Voice
  → Android chuyển cho Assistant mặc định
  → LifeproSmartVoiceInteractionService
  → VoiceInteractionSession (tạo session, hiện lớp nổi)
  → Listen (STT vi-VN, có timeout/cancel/retry, xử lý lỗi micro & mạng)
  → Recognize → Normalize → Rule matching
  → (nếu không match) → AI Engine (Gemini)
  → Structured Intent → Validation → Permission check → Action Router → Execute → Finish session
```

---

## 5. Speech Recognition

Interface `SpeechRecognizerEngine { suspend fun listen(): SpeechResult }` — provider-independent (Android Speech / Cloud STT / future). V1 ưu tiên tiếng Việt tự nhiên, có trạng thái listening, timeout, cancel, retry, xử lý lỗi micro & network.

---

## 6. Intent & Rule & AI

**Intent ví dụ:**

- "Mở YouTube" → `{ action: OPEN_APP, app: youtube }`
- "Tìm nhạc Trịnh Công Sơn trên YouTube" → `{ action: SEARCH, app: youtube, query: "Trịnh Công Sơn" }`
- "Dẫn đường đến sân bay Nội Bài" → `{ action: NAVIGATE, destination: "Sân bay Nội Bài" }`
- "Tìm quán phở gần đây" → `{ action: SEARCH_PLACE, category: "phở", location: "current" }`
- Không hiểu → `{ action: UNKNOWN }`

**Rule Engine:** xử lý các lệnh có cấu trúc rõ (mở app, Home/Back, tăng/giảm âm, phát/dừng/bài tiếp...). Không gọi LLM cho lệnh đơn giản.

**AI Engine:** chỉ khi Rule không match.

```kotlin
interface AiEngine { suspend fun understand(text: String, context: VoiceContext): IntentResult }
```

Provider-independent: `GeminiProvider` (V1, dùng Gemini free có sẵn trên máy), `OpenAIProvider`/future. AI chỉ trả **structured intent theo schema**, không trả lời tự do, không tạo action ngoài Action Registry.

**VoiceContext:**

```kotlin
data class VoiceContext(val currentApp: String?, val currentLocation: Location?, val installedApps: List<String>, val language: String, val networkAvailable: Boolean)
```

Không gửi toàn bộ context lên AI nếu không cần.

---

## 7. Action Registry — V1

```
OPEN_APP
SEARCH_YOUTUBE
SEARCH_GOOGLE
NAVIGATE
SEARCH_PLACE
PLAY_MEDIA
PAUSE_MEDIA
NEXT_MEDIA
PREVIOUS_MEDIA
VOLUME_UP
VOLUME_DOWN
MUTE
HOME
BACK
OPEN_SETTINGS
```

Future (chừa ổ cắm, chưa làm V1): `CALL_CONTACT`, `SEND_MESSAGE`, `CHECK_WEATHER`, `CHECK_TRAFFIC`, `READ_MESSAGE`.

**Action Router:** `interface ActionRouter { suspend fun execute(intent: VoiceIntent): ActionResult }` — điều hướng tới AppLauncher / NavigationManager / SearchManager / MediaController / SystemActionManager.

---

## 8. App & Đa app dẫn đường

**AppDefinition registry (không hardcode rải rác):**

```
AppDefinition { id, displayName, packageName, launchIntent, searchCapability, navigationCapability }
```

V1 hỗ trợ sẵn: YouTube (`com.google.android.youtube`), Google Maps, **Vietmap Live**, **GOFA**. Package thực tế kiểm tra trên Box trước release.

**Quy tắc dẫn đường (đã chốt):**
- Nói không kèm tên app → dùng **app dẫn đường mặc định** (mặc định Google Maps, đổi được trong Cài đặt):
  - "Dẫn đường đến sân bay Nội Bài" → mở app mặc định
- Nói kèm tên app → mở đúng app đó:
  - "Dẫn đường đến Hồ Gươm bằng Vietmap" → Vietmap Live
  - "Dẫn đường đến Hồ Gươm bằng GOFA" → GOFA
- Danh mục app dẫn đường là **bảng riêng chỉnh trong Cài đặt** (không hardcode): thêm/bớt, chọn mặc định.
- App chưa cài → báo "Chưa cài Vietmap Live, bạn cài rồi thử lại nhé." và fallback về app mặc định nếu có.

**YouTube V1:** `OPEN_APP` + `SEARCH` qua Intent/URI phù hợp phiên bản YouTube trên Box; không hỗ trợ thì fallback launch app.

**Google Maps / Vietmap / GOFA V1:** `OPEN_MAPS` + `NAVIGATE` + `SEARCH_PLACE` qua Intent/URI phù hợp từng app.

**Location:** `interface LocationProvider { suspend fun getCurrentLocation(): LocationResult }` — không để NavigationManager tự xử lý permission. Dùng cho "gần đây".

---

## 9. Cài đặt — Tối giản cho người bán Box

**Cho khách (dễ thấy):** `Cài đặt → Lifepro SmartVOICE` — chỉ **1 dòng**: "App dẫn đường mặc định" (Google Maps / Vietmap Live / GOFA). Không đụng cũng chạy (mặc định Google Maps).

**Cho kỹ thuật (ẩn hơn):** `Cài đặt → Giới thiệu → Chẩn đoán SmartVOICE` — màn Diagnostics + nút test + xuất log (xem §12). Khách thường không thấy để khỏi rối.

**Công tắc giọng nói:** `Phản hồi bằng giọng nói: Bật/Tắt` (mặc định Bật) trong Cài đặt SmartVOICE.

Danh mục/dropdown là bảng riêng chỉnh trong Cài đặt — không hardcode.

---

## 10. Màn hình giọng nói — Lớp nổi trong suốt (đã chốt theo ý ông)

Không làm màn hình riêng che hết. Khi bấm Voice, **app đang mở vẫn ở nền**, chỉ hiện **dải nổi nhẹ ở giữa/trên** gồm:
- Logo Lifepro SmartVOICE nhỏ gọn
- Icon micro + **hiệu ứng sóng nhấp nháy** khi đang nghe
- Dòng text ngắn ở dưới

Các trạng thái text:
- Idle (trước khi nói): "Nhấn nút Voice và nói"
- Listening: "Đang lắng nghe..." + hiện câu đang nói
- Processing: "Đang xử lý..." (ưu tiên bỏ qua nếu làm ngay được)
- Success: **không text dài, mở luôn app/Maps**
- Failure: "Tôi chưa hiểu. Bạn nói lại nhé."
- Mất mạng (câu cần AI): "Hiện không có mạng, tôi chỉ làm được lệnh cơ bản như mở YouTube, tăng giảm âm lượng. Bạn thử lại khi có mạng nhé."
- Lỗi app chưa cài / vị trí: "Chưa cài Vietmap Live, bạn cài rồi thử lại nhé." / "Chưa lấy được vị trí, bạn thử lại nhé."

Xong là tự thực thi, dải nổi tự biến mất — không bắt khách bấm thêm.

Yêu cầu giao diện chung: ô nhập nhiều dòng tự giãn tối đa 4 dòng rồi cuộn (nếu có), Enter = gửi, Shift+Enter = xuống dòng; tiêu đề cột/bảng nền xanh navy đậm chữ trắng đủ dấu tiếng Việt; desktop sidebar trái, mobile thanh đáy (áp dụng cho màn Cài đặt/Diagnostics nếu có).

---

## 11. Phản hồi bằng giọng nói (TTS) — Chỉ khi cần

Dùng **Android Text-to-Speech (vi-VN) có sẵn trên Box** — không mua giọng, không tốn phí, không cần mạng.

Chỉ đọc voice ở 3 nhóm:
- Không hiểu: "Tôi chưa hiểu. Bạn nói lại nhé."
- Mất mạng gặp câu cần AI: "Hiện không có mạng, tôi chỉ làm được lệnh cơ bản như mở YouTube, tăng giảm âm lượng. Bạn thử lại khi có mạng nhé."
- Lỗi (chưa cài app, không lấy được vị trí...): câu ngắn tương ứng

Thành công (mở YouTube, dẫn đường, tăng âm lượng...) → **không đọc**, làm ngay cho nhanh. Có công tắc Bật/Tắt (mặc định Bật).

---

## 12. Diagnostics & Logging

**Diagnostics (màn kỹ thuật):**

```
Assistant hoạt động: CÓ/KHÔNG
Phiên giọng nói: SẴN SÀNG/LỖI
Micro: OK/LỖI
Nhận diện giọng nói: OK/LỖI
Mạng: ONLINE/OFFLINE
Google Maps / Vietmap Live / GOFA: ĐÃ CÀI/CHƯA CÀI
YouTube: ĐÃ CÀI/CHƯA CÀI
Vị trí: CÓ/KHÔNG
AI (Gemini): SẴN SÀNG/LỖI
```

Nút: Thử Micro | Thử giọng nói | Thử YouTube | Thử Maps | Thử dẫn đường | Thử Assistant | Xuất log

**Logging nội bộ (mọi lệnh):**

```
TIME: 07:42:31
INPUT: "Mở YouTube"
MATCH: RULE
INTENT: OPEN_APP
TARGET: youtube
RESULT: SUCCESS
LATENCY: 480ms
```

Lỗi:

```
TIME: 07:43:11
INPUT: "Dẫn đường đến..."
MATCH: AI
INTENT: NAVIGATE
RESULT: FAILED
REASON: LOCATION_UNAVAILABLE
```

Không log dữ liệu nhạy cảm nếu không cần.

---

## 13. Offline / Fallback

- **Có mạng:** Rule → AI (Gemini) → Action.
- **Không mạng:** Rule vẫn chạy (mở YouTube/Maps, tăng/giảm âm, Home/Back... tùy app). Câu cần AI → báo câu thân thiện đã chốt, không treo app.

---

## 14. Quyền (Least privilege)

V1 chỉ xin quyền thực sự cần, ví dụ: `RECORD_AUDIO`, `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION` tùy action. Không xin danh bạ/SMS/phone nếu chưa có chức năng tương ứng.

---

## 15. Bảo mật

- AI không được chạy shell, tự tạo Intent/URL, đổi system settings ngoài Registry, truy cập dữ liệu không cần thiết.
- Mọi action: `Intent → Validation → Permission check → Action Router → Execute`.

---

## 16. Hiệu năng mục tiêu (engineering targets, đo thực tế trên Box)

- Bấm nút → hiện lớp nổi: < 500ms
- Lệnh đơn giản (Rule): < 1.5s, launch app nhanh nhất có thể
- Lệnh AI: phụ thuộc mạng/provider

---

## 17. Cấu trúc dự án (đã đổi tên)

```
com.lifepro.smartvoice
├── assistant/  LifeproSmartVoiceInteractionService.kt, LifeproSmartVoiceInteractionSessionService.kt, LifeproSmartVoiceInteractionSession.kt
├── ui/         VoiceSessionOverlayView.kt, ListeningView.kt, ErrorView.kt
├── speech/     SpeechRecognizerEngine.kt, AndroidSpeechRecognizer.kt
├── intent/     IntentEngine.kt, RuleEngine.kt, AiEngine.kt, VoiceIntent.kt, IntentParser.kt
├── action/     ActionRouter.kt, ActionRegistry.kt, AppLauncher.kt, NavigationManager.kt, SearchManager.kt, MediaController.kt, SystemActionManager.kt
├── location/   LocationProvider.kt
├── apps/       AppRegistry.kt, AppDefinition.kt
├── ai/         AiProvider.kt, providers/GeminiProvider.kt
├── tts/        TtsManager.kt
├── diagnostics/ CommandLogger.kt, DiagnosticsManager.kt
└── settings/   SmartVoiceSettings.kt
```

---

## 18. Cấu hình

Không hardcode theo một Box duy nhất. Tách `DeviceProfile` gọn nhẹ (ví dụ: device, androidApi 36, voiceAssistantMode, defaultLanguage vi-VN, danh sách app có sẵn). Thêm Box mới chỉ đổi cấu hình.

Folder `Boot Lifepro SmartBOX/` (payload.bin, apmoem.cfg...) là **firmware/OTA gốc của Box**, giữ nguyên, không đụng khi làm app. App chỉ là APK cài thêm.

---

## 19. Thứ tự phát triển V1 (giữ theo spec, đã đổi tên)

- Sprint 1: Android Project, VoiceInteractionService, SessionService, Session overlay, Assistant registration
- Sprint 2: Speech Recognition vi-VN, listening UI (sóng), error handling
- Sprint 3: Intent model, Rule Engine, Action Registry, Action Router
- Sprint 4: App Launcher, YouTube, Maps/Vietmap/GOFA, Navigation, Search Place
- Sprint 5: AI Engine (Gemini), structured output, provider abstraction, TTS
- Sprint 6: Diagnostics, Logging, Performance, Crash handling, Commercial build

---

## 20. Quy tắc cho AI coding agent

1. Không xây chatbot. 2. Không xây launcher thay thế. 3. Không bắt KeyEvent làm kiến trúc chính. 4. Dùng VoiceInteractionService. 5. Dùng VoiceInteractionSessionService cho session. 6. Action qua Action Registry. 7. Rule trước AI. 8. AI chỉ trả structured intent. 9. Không cho AI tự thực thi arbitrary actions. 10. Viết test cho từng Intent. 11. Build được APK sau mỗi milestone. 12. Không làm tất cả cùng lúc. 13. Ưu tiên MVP chạy thật trên Lifepro SmartBOX.

---

## 21. Definition of Done — V1 (nghiệm thu trên Box thật)

- [ ] APK cài được trên Lifepro SmartBOX
- [ ] Lifepro SmartVOICE xuất hiện trong danh sách Assistant (nếu firmware cho phép) và chọn làm mặc định được
- [ ] Bấm nút Voice → lớp nổi trong suốt hiện trên app đang mở (logo + sóng + text), không cần mở app trước
- [ ] "Mở YouTube" hoạt động
- [ ] "Mở Google Maps" hoạt động
- [ ] Search YouTube hoạt động ("Tìm nhạc Trịnh Công Sơn trên YouTube")
- [ ] Navigation hoạt động ("Dẫn đường đến sân bay Nội Bài" → app mặc định; "bằng Vietmap/GOFA" → đúng app)
- [ ] Search Place hoạt động ("Tìm quán phở gần đây")
- [ ] Media/Volume/Home/Back/Cài đặt hoạt động
- [ ] Unknown → "Tôi chưa hiểu..." + voice (nếu bật)
- [ ] Mất mạng → câu cần AI báo đúng câu thân thiện + voice; lệnh cơ bản vẫn chạy
- [ ] Có logging
- [ ] Có diagnostics + xuất log
- [ ] TTS voice cho 3 nhóm lỗi, có công tắc Bật/Tắt, thành công không đọc
- [ ] Quy trình bàn giao: chốt đặc tả → code → HTML demo duyệt bằng mắt → tự test toàn luồng → bàn giao

---

## 22. Khả năng mở rộng sau V1

V1 chừa sẵn 3 "ổ cắm" để update dễ, không làm nặng V1:
1. Action Registry — thêm lệnh mới chỉ thêm 1 dòng.
2. AiEngine provider — đổi/thêm AI chỉ thay 1 module.
3. AppRegistry + DeviceProfile — thêm app dẫn đường/Box mới chỉ đổi cấu hình.

Khi cần: CALL_CONTACT, SEND_MESSAGE, CHECK_WEATHER... chỉ việc cắm thêm.

---

**Ký duyệt:** Ông chủ đã duyệt miệng 5 phần + voice (17/09/2026). File này là văn bản chốt để bắt đầu viết code theo quy trình 13/08/2026.
