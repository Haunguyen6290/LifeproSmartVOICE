# MAXVISS VOICE — TECHNICAL SPECIFICATION V1.0

**Target device:** Lifepro SmartBOX  
**Observed platform:** Android 16  
**Observed build:** `SM6115.Android16.EAU.2026-08-11-19-55 dev-keys`  
**Product role:** User-selectable Android Voice Assistant  
**Core philosophy:** **BẤM → NÓI → LÀM**

---

# 1. Mục tiêu kỹ thuật

MAXVISS Voice là một ứng dụng Android dành cho Lifepro SmartBOX, được thiết kế để người dùng có thể chọn MAXVISS Voice làm **Voice Assistant mặc định** của thiết bị.

Khi người dùng bấm nút Voice trên vô-lăng:

```text
NÚT VOICE
   ↓
ANDROID SYSTEM
   ↓
MAXVISS VOICE
VoiceInteractionService
   ↓
VoiceInteractionSession
   ↓
SPEECH → TEXT
   ↓
INTENT ENGINE
   ↓
ACTION ROUTER
   ↓
YouTube / Google Maps / Android
```

Android cung cấp `VoiceInteractionService` cho global voice interactor hiện tại và giữ service được người dùng chọn ở trạng thái sẵn sàng; phần UI và xử lý nặng nên nằm ở `VoiceInteractionSessionService`/session thay vì service nền chính.

---

# 2. Kiến trúc tổng thể

```text
┌────────────────────────────────────────────┐
│              LIFEPro SmartBOX              │
│                 Android 16                 │
├────────────────────────────────────────────┤
│                                            │
│  Steering Wheel Voice Button               │
│                 │                          │
│                 ▼                          │
│        Android Voice Assistant             │
│                 │                          │
│                 ▼                          │
│       MAXVISS VoiceInteractionService      │
│                 │                          │
│                 ▼                          │
│     MAXVISS VoiceInteractionSession       │
│                 │                          │
│        ┌────────┴────────┐                │
│        ▼                 ▼                │
│   Speech Layer       Context Layer        │
│        │                                  │
│        ▼                                  │
│   Intent Engine                            │
│        │                                  │
│   ┌────┴─────────┐                        │
│   ▼              ▼                        │
│ Rule Engine    AI Engine                  │
│   │              │                        │
│   └──────┬───────┘                        │
│          ▼                                 │
│      Action Router                         │
│          │                                 │
│   ┌──────┼──────────────┐                 │
│   ▼      ▼              ▼                 │
│ Apps   Maps          Android System       │
│                                            │
└────────────────────────────────────────────┘
```

---

# 3. Android Assistant Integration

## 3.1 VoiceInteractionService

MAXVISS Voice phải triển khai:

```kotlin
class MaxvissVoiceInteractionService :
    VoiceInteractionService()
```

Service này là entry point cấp hệ thống của MAXVISS Voice.

Manifest phải khai báo service với:

```text
android.service.voice.VoiceInteractionService
```

và yêu cầu:

```text
android.permission.BIND_VOICE_INTERACTION
```

Android yêu cầu permission này để service VoiceInteractionService được hệ thống công nhận.

## 3.2 VoiceInteractionSessionService

Session service chịu trách nhiệm tạo session thực tế:

```kotlin
class MaxvissVoiceInteractionSessionService :
    VoiceInteractionSessionService() {

    override fun onNewSession(args: Bundle): VoiceInteractionSession {
        return MaxvissVoiceInteractionSession(this)
    }
}
```

Không đưa UI nặng vào `VoiceInteractionService`.

## 3.3 VoiceInteractionSession

Session xử lý phiên tương tác cụ thể:

```text
Assistant invoked
       ↓
Session created
       ↓
Show MAXVISS Voice UI
       ↓
Listen
       ↓
Recognize
       ↓
Process
       ↓
Execute
       ↓
Finish session
```

---

# 4. Assistant Role

Android có `ROLE_ASSISTANT` dành cho assistant app.

MAXVISS Voice cần được thiết kế để có thể xuất hiện trong luồng lựa chọn Assistant của thiết bị nếu firmware/ROM của Lifepro SmartBOX cho phép.

Mục tiêu trải nghiệm:

```text
Settings
  ↓
Assistant / Voice Assistant
  ↓
Select default assistant
  ↓
MAXVISS Voice
```

Sau khi chọn:

```text
Nút Voice
   ↓
MAXVISS Voice
```

Không cần bắt KeyEvent riêng nếu Android đã chuyển invocation cho assistant được chọn.

---

# 5. Invocation Flow

## 5.1 Luồng chính

```text
User presses Voice button
          ↓
SmartBOX / Android System
          ↓
Current Voice Assistant
          ↓
MAXVISS VoiceInteractionService
          ↓
VoiceInteractionSession
          ↓
MAXVISS Voice UI
          ↓
Speech Recognition
```

## 5.2 Không xây kiến trúc dựa trên KeyEvent

KeyEvent/MCU/Broadcast chỉ là fallback để điều tra nếu firmware không chuyển invocation chuẩn tới VoiceInteractionService.

Kiến trúc chính phải là:

```text
SYSTEM ASSISTANT
      ↓
MAXVISS
```

Không phải:

```text
KEYEVENT
   ↓
APP tự bắt
```

---

# 6. Voice Session UX

## 6.1 Idle

```text
MAXVISS
VOICE

Nhấn nút Voice và nói
```

## 6.2 Listening

```text
🎙

Đang lắng nghe...

“Dẫn đường đến sân bay Nội Bài”
```

## 6.3 Processing

Thời gian hiển thị càng ngắn càng tốt.

Có thể dùng:

```text
Đang xử lý...
```

nhưng ưu tiên bỏ qua nếu action có thể thực hiện ngay.

## 6.4 Success

Không cần nói dài.

Ví dụ:

```text
“Mở YouTube”
       ↓
YouTube
```

## 6.5 Failure

```text
Tôi chưa hiểu. Bạn nói lại nhé.
```

---

# 7. Speech Recognition Layer

Tạo abstraction:

```kotlin
interface SpeechRecognizerEngine {
    suspend fun listen(): SpeechResult
}
```

Không khóa core app vào một nhà cung cấp STT duy nhất.

```text
SpeechRecognizerEngine
        │
        ├── Android Speech
        ├── Cloud STT
        └── Future provider
```

V1 ưu tiên tiếng Việt.

Yêu cầu:

- Nhận câu nói tự nhiên.
- Có timeout.
- Có cancel.
- Có retry.
- Có trạng thái listening.
- Có xử lý microphone error.
- Có xử lý network error.

---

# 8. Intent Engine

Intent Engine nhận text:

```text
“Mở YouTube”
```

và chuyển thành:

```json
{
  "action": "OPEN_APP",
  "app": "youtube"
}
```

Hoặc:

```text
“Tìm nhạc Trịnh Công Sơn trên YouTube”
```

thành:

```json
{
  "action": "SEARCH",
  "app": "youtube",
  "query": "Trịnh Công Sơn"
}
```

Hoặc:

```text
“Dẫn đường đến sân bay Nội Bài”
```

thành:

```json
{
  "action": "NAVIGATE",
  "destination": "Sân bay Nội Bài"
}
```

---

# 9. Rule Engine

Rule Engine xử lý các câu lệnh có cấu trúc rõ.

Ví dụ:

```text
Mở YouTube
Mở Maps
Bài tiếp theo
Tăng âm lượng
Về màn hình chính
```

Luồng:

```text
Speech
  ↓
Normalize
  ↓
Rule matching
  ↓
Intent
  ↓
Action
```

Không gọi LLM cho các lệnh đơn giản.

---

# 10. AI Engine

AI chỉ được sử dụng khi Rule Engine không đủ khả năng hiểu câu lệnh.

```text
Speech
   ↓
Rule Engine
   │
   ├── MATCH → Action
   │
   └── NO MATCH
           ↓
        AI Engine
           ↓
     Structured Intent
           ↓
      Action Router
```

AI Engine phải có interface:

```kotlin
interface AiEngine {
    suspend fun understand(
        text: String,
        context: VoiceContext
    ): IntentResult
}
```

Thiết kế provider-independent:

```text
AiEngine
   ├── OpenAIProvider
   ├── GeminiProvider
   └── FutureProvider
```

---

# 11. AI Output Contract

LLM không được phép trả về câu trả lời tự do để app tự đoán.

Chỉ trả về schema đã định nghĩa.

Ví dụ:

```json
{
  "action": "SEARCH",
  "app": "youtube",
  "query": "nhạc Việt nhẹ nhàng"
}
```

Hoặc:

```json
{
  "action": "SEARCH_PLACE",
  "category": "phở",
  "location": "current"
}
```

Nếu không hiểu:

```json
{
  "action": "UNKNOWN"
}
```

Không cho AI tạo action ngoài Action Registry.

---

# 12. Action Registry

V1:

```text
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

Future:

```text
CALL_CONTACT
SEND_MESSAGE
CHECK_WEATHER
CHECK_TRAFFIC
READ_MESSAGE
```

---

# 13. Action Router

```kotlin
interface ActionRouter {
    suspend fun execute(intent: VoiceIntent): ActionResult
}
```

Ví dụ:

```text
OPEN_APP
    ↓
AppLauncher

NAVIGATE
    ↓
NavigationManager

SEARCH
    ↓
SearchManager

MEDIA
    ↓
MediaController

SYSTEM
    ↓
SystemActionManager
```

---

# 14. App Launcher

App Launcher phải:

1. Kiểm tra package tồn tại.
2. Xác định launchable activity.
3. Launch app.
4. Trả về success/failure.

Không hard-code mọi package ở nhiều nơi.

Dùng một registry:

```text
AppDefinition
    id
    displayName
    packageName
    launchIntent
    searchCapability
    navigationCapability
```

Ví dụ:

```json
{
  "id": "youtube",
  "displayName": "YouTube",
  "packageName": "com.google.android.youtube"
}
```

Package thực tế phải được đọc/kiểm tra trên SmartBOX trước khi release.

---

# 15. YouTube Integration

V1 cần hỗ trợ:

```text
OPEN_APP
SEARCH
```

Ví dụ:

> “Mở YouTube.”

→ launch YouTube.

> “Tìm nhạc Trịnh Công Sơn trên YouTube.”

→ tạo search/deep-link phù hợp.

Nếu một API/deep link không được app YouTube hỗ trợ trên thiết bị, fallback về launch app và thực hiện hành động khả dụng.

---

# 16. Google Maps Integration

V1:

```text
OPEN_MAPS
NAVIGATE
SEARCH_PLACE
```

Ví dụ:

> “Dẫn đường đến sân bay Nội Bài.”

→ mở Google Maps với destination.

> “Tìm cây xăng gần đây.”

→ mở Maps với truy vấn địa điểm.

> “Tìm trạm sạc VinFast.”

→ search place.

Navigation implementation phải dùng Intent/URI/API phù hợp với phiên bản Maps thực tế trên SmartBOX.

---

# 17. Current Location

MAXVISS Voice cần abstraction:

```kotlin
interface LocationProvider {
    suspend fun getCurrentLocation(): LocationResult
}
```

Không để NavigationManager tự xử lý location permission.

Mục tiêu:

```text
“Tìm quán phở gần đây”
        ↓
LocationProvider
        ↓
Current Location
        ↓
Maps Search
```

---

# 18. Permission Strategy

V1 chỉ yêu cầu permission thực sự cần.

Có thể gồm:

```text
RECORD_AUDIO
ACCESS_COARSE_LOCATION
ACCESS_FINE_LOCATION
```

Tùy action thực tế.

Không yêu cầu quyền danh bạ, SMS, phone... nếu V1 chưa có chức năng tương ứng.

Nguyên tắc:

> **Least privilege.**

---

# 19. Context

Tạo:

```kotlin
data class VoiceContext(
    val currentApp: String?,
    val currentLocation: Location?,
    val installedApps: List<String>,
    val language: String,
    val networkAvailable: Boolean
)
```

Không gửi toàn bộ context lên AI nếu không cần.

---

# 20. Logging

Tất cả command phải có log nội bộ.

Ví dụ:

```text
TIME: 07:42:31
INPUT: “Mở YouTube”
MATCH: RULE
INTENT: OPEN_APP
TARGET: youtube
RESULT: SUCCESS
LATENCY: 480ms
```

Log lỗi:

```text
TIME: 07:43:11
INPUT: “Dẫn đường đến...”
MATCH: AI
INTENT: NAVIGATE
RESULT: FAILED
REASON: LOCATION_UNAVAILABLE
```

Không log dữ liệu nhạy cảm nếu không cần.

---

# 21. Performance Target

Mục tiêu V1:

```text
Button → Voice UI:
< 500 ms target

Simple command:
< 1.5 s target

Rule-based app launch:
as fast as possible

AI command:
latency depends on network/provider
```

Các con số trên là **engineering targets**, cần đo thực tế trên SmartBOX trước khi khóa acceptance threshold.

---

# 22. Offline/Fallback

Nếu không có mạng:

### Rule command

Một số lệnh vẫn có thể chạy:

```text
Mở YouTube
Mở Maps
Tăng âm lượng
Giảm âm lượng
Home
Back
```

tùy API và trạng thái app.

### AI command

Nếu cần cloud AI:

```text
No network
   ↓
AI unavailable
   ↓
Fallback
   ↓
“Tôi chưa thể xử lý yêu cầu này khi không có kết nối mạng.”
```

Không để app treo.

---

# 23. Security

Không cho AI:

- chạy shell command.
- tự tạo Intent tùy ý.
- tự mở URL không kiểm soát.
- tự thay đổi system settings ngoài Action Registry.
- truy cập dữ liệu không cần thiết.

Tất cả action phải qua:

```text
Intent
 ↓
Validation
 ↓
Permission check
 ↓
Action Router
 ↓
Execute
```

---

# 24. Project Structure

Đề xuất:

```text
com.maxviss.voice
│
├── assistant/
│   ├── MaxvissVoiceInteractionService.kt
│   ├── MaxvissVoiceInteractionSessionService.kt
│   └── MaxvissVoiceInteractionSession.kt
│
├── ui/
│   ├── VoiceSessionView.kt
│   ├── ListeningView.kt
│   └── ErrorView.kt
│
├── speech/
│   ├── SpeechRecognizerEngine.kt
│   └── AndroidSpeechRecognizer.kt
│
├── intent/
│   ├── IntentEngine.kt
│   ├── RuleEngine.kt
│   ├── AiEngine.kt
│   ├── VoiceIntent.kt
│   └── IntentParser.kt
│
├── action/
│   ├── ActionRouter.kt
│   ├── ActionRegistry.kt
│   ├── AppLauncher.kt
│   ├── NavigationManager.kt
│   ├── SearchManager.kt
│   ├── MediaController.kt
│   └── SystemActionManager.kt
│
├── location/
│   └── LocationProvider.kt
│
├── apps/
│   ├── AppRegistry.kt
│   └── AppDefinition.kt
│
├── ai/
│   ├── AiProvider.kt
│   └── providers/
│
├── diagnostics/
│   ├── CommandLogger.kt
│   └── DiagnosticsManager.kt
│
└── settings/
    └── MaxvissSettings.kt
```

---

# 25. Configuration

Không hard-code hành vi theo một Box duy nhất.

Tạo:

```text
DeviceProfile
```

Ví dụ:

```json
{
  "device": "Lifepro SmartBOX",
  "androidApi": 36,
  "voiceAssistantMode": "VOICE_INTERACTION_SERVICE",
  "defaultLanguage": "vi-VN",
  "apps": {
    "youtube": true,
    "googleMaps": true,
    "spotify": true
  }
}
```

Sau này có thể có:

```text
Lifepro SmartBOX
Lifepro SmartBOX Pro
MAXVISS Box
Other Android Box
```

---

# 26. Diagnostics Mode

V1 development build phải có màn hình:

```text
MAXVISS DIAGNOSTICS

Assistant Active: YES/NO
Voice Session: READY/ERROR
Microphone: OK/ERROR
Speech Recognition: OK/ERROR
Network: ONLINE/OFFLINE
Google Maps: INSTALLED/MISSING
YouTube: INSTALLED/MISSING
Location: AVAILABLE/UNAVAILABLE
AI Provider: READY/ERROR
```

Có nút:

```text
TEST MICROPHONE
TEST SPEECH
TEST YOUTUBE
TEST MAPS
TEST NAVIGATION
TEST ASSISTANT
EXPORT LOG
```

---

# 27. MVP Acceptance Test

## Test 01 — Assistant

1. Cài APK.
2. Vào Assistant settings.
3. Chọn MAXVISS Voice.
4. Bấm nút Voice.
5. MAXVISS session xuất hiện.

**PASS** nếu không cần mở app trước.

## Test 02 — Open YouTube

Nói:

> “Mở YouTube.”

Expected:

```text
YouTube opens
```

## Test 03 — Search YouTube

Nói:

> “Tìm nhạc Trịnh Công Sơn trên YouTube.”

Expected:

```text
YouTube search
query = Trịnh Công Sơn
```

## Test 04 — Navigation

Nói:

> “Dẫn đường đến sân bay Nội Bài.”

Expected:

```text
Google Maps
destination = Sân bay Nội Bài
```

## Test 05 — Natural language

Nói:

> “Tìm cho tôi một quán phở gần đây.”

Expected:

```text
SEARCH_PLACE
category = phở
location = current
```

## Test 06 — Unknown

Nói một câu không được hỗ trợ.

Expected:

```text
UNKNOWN
→ short recovery message
```

---

# 28. V1 Development Order

### Sprint 1

```text
Android Project
VoiceInteractionService
SessionService
Session UI
Assistant registration
```

### Sprint 2

```text
Speech Recognition
Vietnamese
Listening UI
Error handling
```

### Sprint 3

```text
Intent model
Rule Engine
Action Registry
Action Router
```

### Sprint 4

```text
App Launcher
YouTube
Google Maps
Navigation
Search Place
```

### Sprint 5

```text
AI Engine
Structured output
Provider abstraction
```

### Sprint 6

```text
Diagnostics
Logging
Performance
Crash handling
Commercial build
```

---

# 29. Master Prompt Direction for Codex / Claude Code

AI coding agent phải tuân thủ:

1. Không xây chatbot.
2. Không xây launcher thay thế SmartBOX.
3. Không bắt KeyEvent làm kiến trúc chính.
4. Dùng Android VoiceInteractionService.
5. Dùng VoiceInteractionSessionService cho session.
6. Action phải đi qua Action Registry.
7. Rule trước AI.
8. AI chỉ trả structured intent.
9. Không cho AI tự thực thi arbitrary Android actions.
10. Viết test cho từng Intent.
11. Build được APK sau mỗi milestone.
12. Không triển khai tất cả tính năng cùng lúc.
13. Ưu tiên MVP chạy thật trên Lifepro SmartBOX.

---

# 30. Definition of Done — MVP 0.1

MVP được coi là đạt khi:

```text
[✓] APK cài được trên Lifepro SmartBOX
[✓] MAXVISS xuất hiện trong danh sách Assistant nếu firmware cho phép
[✓] Có thể chọn MAXVISS làm Assistant
[✓] Bấm nút Voice gọi MAXVISS
[✓] Hiển thị Voice Session
[✓] Nhận tiếng Việt
[✓] “Mở YouTube” hoạt động
[✓] “Mở Google Maps” hoạt động
[✓] Search YouTube hoạt động
[✓] Navigation Maps hoạt động
[✓] Search Place hoạt động
[✓] Unknown command có fallback
[✓] Có logging
[✓] Có diagnostics
```

---

# 31. Kiến trúc cuối cùng

```text
                 USER
                   │
             VOICE BUTTON
                   │
                   ▼
          ANDROID VOICE SYSTEM
                   │
                   ▼
      ┌──────────────────────────┐
      │ MAXVISS VOICE ASSISTANT  │
      │ VoiceInteractionService  │
      └────────────┬─────────────┘
                   │
                   ▼
       VoiceInteractionSession
                   │
                   ▼
             SPEECH → TEXT
                   │
                   ▼
            ┌─────────────┐
            │ INTENT      │
            │ ENGINE      │
            └──────┬──────┘
                   │
            ┌──────┴──────┐
            ▼             ▼
        RULE ENGINE     AI ENGINE
            │             │
            └──────┬──────┘
                   ▼
             ACTION ROUTER
                   │
       ┌───────────┼───────────┐
       ▼           ▼           ▼
    APP LAUNCH   SEARCH     NAVIGATION
       │           │           │
    YouTube      YouTube     Maps
    Spotify      Google      Places
    Chrome                    etc.
```

## PRODUCT RULE

> **MAXVISS Voice không phải là một AI để nói chuyện.**
>
> **MAXVISS Voice là một lớp điều khiển bằng giọng nói cho Android Box.**
>
> **Bấm → Nói → Làm.**
