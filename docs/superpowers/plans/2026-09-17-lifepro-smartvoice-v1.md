# Lifepro SmartVOICE V1 — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Xây APK Lifepro SmartVOICE cho Lifepro SmartBOX Android 16 — bấm nút Voice vô-lăng là hiện lớp nổi gradient xanh lá Lifepro trong suốt, nghe tiếng Việt, Rule trước AI (Gemini free), thực thi qua Action Registry (YouTube, đa app dẫn đường Maps/Vietmap Live/GOFA, media/volume/system), TTS chỉ 3 nhóm lỗi, diagnostics & logging đầy đủ.

**Architecture:** Android `VoiceInteractionService` làm entry point hệ thống, `VoiceInteractionSessionService`/`VoiceInteractionSession` quản UI lớp nổi; Speech abstraction (Android Speech vi-VN); Intent Engine tách Rule Engine (xử lý ngay trên máy) và AiEngine (GeminiProvider, chỉ khi Rule không match, trả structured intent); ActionRouter điều hướng qua AppLauncher/NavigationManager/SearchManager/MediaController/SystemActionManager qua AppRegistry/DeviceProfile; TTS vi-VN; Diagnostics/Logging.

**Tech Stack:** Kotlin, Android SDK (API 36/Android 16, minSdk 28), AndroidX, VoiceInteractionService/VoiceInteractionSession, SpeechRecognizer, Gemini (Google AI) REST, Android TTS (vi-VN), FusedLocationProvider, MediaSession/MediaController, Gradle (Kotlin DSL)

**Spec:** `Lifepro_SmartVOICE_DacTa_V1.0.md` (chốt 17/09/2026, đổi tên MAXVISS → Lifepro SmartVOICE, package `com.lifepro.smartvoice`)

## Global Constraints

- Package `com.lifepro.smartvoice`, tên hiển thị "Lifepro SmartVOICE", class `Lifepro*`/`SmartVoice*` — không còn `com.maxviss.voice`/`Maxviss*`
- Thiết bị mục tiêu Lifepro SmartBOX Android 16 (API 36, SM6115), build `SM6115.Android16.EAU.2026-08-11-19-55 dev-keys`
- Triết lý BẤM → NÓI → LÀM — không làm chatbot, không thay launcher, không bắt KeyEvent làm kiến trúc chính
- Rule trước AI, AI chỉ trả structured intent thuộc Action Registry, không tự tạo Intent/URL/shell ngoài Registry
- Lớp nổi trong suốt đè lên app đang mở (không che hết) — gradient xanh lá Lifepro nhẹ nhàng, icon micro + sóng nhấp nháy, text ngắn ở dưới
- TTS Android vi-VN chỉ 3 nhóm lỗi (UNKNOWN/mất mạng/lỗi cài đặt-vị trí), thành công không đọc, có công tắc Bật/Tắt mặc định Bật
- Dropdown/danh mục app dẫn đường là bảng riêng chỉnh trong Cài đặt, không hardcode
- Quy trình 13/08/2026: chốt đặc tả → code → HTML demo duyệt bằng mắt → tự test toàn luồng → bàn giao
- V1 = 11 tiêu chí Definition of Done + media/volume/Home/Back/Cài đặt; V1 chỉ xin `RECORD_AUDIO`/`ACCESS_COARSE_LOCATION`/`ACCESS_FINE_LOCATION` theo action, least privilege
- Folder `Boot Lifepro SmartBOX/` là firmware gốc, không đụng khi làm app
- Tiêu đề/bảng nền xanh navy đậm chữ trắng đủ dấu tiếng Việt; ô nhập nhiều dòng tự giãn tối đa 4 dòng rồi cuộn, Enter=gửi Shift+Enter=xuống dòng; desktop sidebar trái / mobile thanh đáy

---

## File Structure

```
Lifepro_SmartVOICE/
├── Lifepro_SmartVOICE_DacTa_V1.0.md
├── MAXVISS_Voice_Technical_Spec_V1.0.md
├── Boot Lifepro SmartBOX/                          # giữ nguyên, không đụng
├── docs/superpowers/plans/2026-09-17-lifepro-smartvoice-v1.md
├── app/
│   ├── build.gradle.kts
│   ├── src/main/AndroidManifest.xml
│   ├── src/main/java/com/lifepro/smartvoice/
│   │   ├── assistant/
│   │   │   ├── LifeproSmartVoiceInteractionService.kt
│   │   │   ├── LifeproSmartVoiceInteractionSessionService.kt
│   │   │   └── LifeproSmartVoiceInteractionSession.kt
│   │   ├── ui/
│   │   │   ├── VoiceSessionOverlayView.kt          # lớp nổi trong suốt + gradient xanh lá
│   │   │   ├── WaveformView.kt                     # sóng nhấp nháy
│   │   │   └── VoiceSessionUiState.kt
│   │   ├── speech/
│   │   │   ├── SpeechRecognizerEngine.kt           # interface
│   │   │   ├── AndroidSpeechRecognizer.kt
│   │   │   └── SpeechResult.kt
│   │   ├── intent/
│   │   │   ├── VoiceIntent.kt                      # sealed class + Action enum
│   │   │   ├── IntentEngine.kt
│   │   │   ├── RuleEngine.kt
│   │   │   ├── AiEngine.kt                         # interface
│   │   │   └── IntentParser.kt
│   │   ├── ai/
│   │   │   ├── AiProvider.kt
│   │   │   └── providers/GeminiProvider.kt
│   │   ├── action/
│   │   │   ├── ActionRegistry.kt
│   │   │   ├── ActionRouter.kt
│   │   │   ├── AppLauncher.kt
│   │   │   ├── NavigationManager.kt
│   │   │   ├── SearchManager.kt
│   │   │   ├── MediaController.kt
│   │   │   └── SystemActionManager.kt
│   │   ├── apps/
│   │   │   ├── AppDefinition.kt
│   │   │   └── AppRegistry.kt
│   │   ├── location/
│   │   │   └── LocationProvider.kt
│   │   ├── tts/
│   │   │   └── TtsManager.kt
│   │   ├── diagnostics/
│   │   │   ├── CommandLogger.kt
│   │   │   └── DiagnosticsManager.kt
│   │   ├── settings/
│   │   │   ├── SmartVoiceSettings.kt               # DataStore/Preferences
│   │   │   └── DeviceProfile.kt
│   │   └── MainActivity.kt                         # màn hình Cài đặt + Diagnostics (debug)
│   ├── src/main/res/
│   │   ├── layout/  activity_main.xml, view_voice_overlay.xml
│   │   ├── drawable/ bg_overlay_gradient.xml, ic_mic.xml, waveform_*.xml
│   │   ├── values/  strings.xml (vi), colors.xml, themes.xml
│   │   └── xml/     voice_interaction_service.xml
│   └── src/test/java/com/lifepro/smartvoice/
│       ├── intent/RuleEngineTest.kt
│       ├── intent/IntentEngineTest.kt
│       ├── action/ActionRouterTest.kt
│       └── apps/AppRegistryTest.kt
├── demo/
│   └── lifepro_smartvoice_demo.html                # HTML demo trực quan duyệt bằng mắt
└── settings.gradle.kts / build.gradle.kts
```

---

### Task 1: Khởi tạo dự án Android + Manifest Assistant

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`, `gradle.properties`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/voice_interaction_service.xml`, `app/src/main/res/values/strings.xml`, `app/src/main/res/values/colors.xml`, `app/src/main/res/values/themes.xml`

**Interfaces:**
- Consumes: không
- Produces: project build được, `AndroidManifest` khai báo `VoiceInteractionService` với `BIND_VOICE_INTERACTION`, `ROLE_ASSISTANT` sẵn sàng

- [ ] **Step 1: Tạo cấu trúc Gradle Kotlin DSL**

Tạo `settings.gradle.kts`:

```kotlin
pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }
rootProject.name = "Lifepro SmartVOICE"
include(":app")
```

Tạo `build.gradle.kts` gốc:

```kotlin
plugins { id("com.android.application") version "8.7.0" apply false; id("org.jetbrains.kotlin.android") version "2.0.20" apply false }
```

Tạo `app/build.gradle.kts`:

```kotlin
plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.lifepro.smartvoice"
    compileSdk = 36
    defaultConfig { applicationId = "com.lifepro.smartvoice"; minSdk = 28; targetSdk = 36; versionCode = 1; versionName = "1.0.0" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.mockito:mockito-core:5.11.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
}
```

- [ ] **Step 2: Tạo AndroidManifest với VoiceInteractionService**

`app/src/main/AndroidManifest.xml`:

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-permission android:name="android.permission.RECORD_AUDIO" />
    <uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />
    <uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />
    <uses-permission android:name="android.permission.INTERNET" />
    <application android:label="Lifepro SmartVOICE" android:theme="@style/Theme.SmartVoice">
        <activity android:name=".MainActivity" android:exported="true">
            <intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter>
        </activity>
        <service android:name=".assistant.LifeproSmartVoiceInteractionService"
            android:permission="android.permission.BIND_VOICE_INTERACTION" android:exported="true">
            <intent-filter><action android:name="android.service.voice.VoiceInteractionService"/></intent-filter>
            <meta-data android:name="android.voice_interaction" android:resource="@xml/voice_interaction_service"/>
        </service>
        <service android:name=".assistant.LifeproSmartVoiceInteractionSessionService"
            android:permission="android.permission.BIND_VOICE_INTERACTION" android:exported="true">
            <intent-filter><action android:name="android.service.voice.VoiceInteractionSessionService"/></intent-filter>
        </service>
    </application>
</manifest>
```

`app/src/main/res/xml/voice_interaction_service.xml`:

```xml
<voice-interaction-service xmlns:android="http://schemas.android.com/apk/res/android"
    android:sessionService="com.lifepro.smartvoice.assistant.LifeproSmartVoiceInteractionSessionService"
    android:supportsAssist="true" android:supportsLaunchVoiceAssistFromKeyguard="true" />
```

- [ ] **Step 3: Tạo colors/strings/themes — chốt gradient xanh lá Lifepro**

`colors.xml`:

```xml
<color name="lifepro_green_start">#E8F5E9</color>
<color name="lifepro_green_mid">#A5D6A7</color>
<color name="lifepro_green_end">#2E7D32</color>
<color name="lifepro_green_dark">#1B5E20</color>
<color name="navy">#0D2140</color>
<color name="overlay_scrim">#66000000</color>
```

`strings.xml` (vi, đủ dấu):

```xml
<string name="app_name">Lifepro SmartVOICE</string>
<string name="voice_idle">Nhấn nút Voice và nói</string>
<string name="voice_listening">Đang lắng nghe...</string>
<string name="voice_processing">Đang xử lý...</string>
<string name="voice_unknown">Tôi chưa hiểu. Bạn nói lại nhé.</string>
<string name="voice_offline">Hiện không có mạng, tôi chỉ làm được lệnh cơ bản như mở YouTube, tăng giảm âm lượng. Bạn thử lại khi có mạng nhé.</string>
```

- [ ] **Step 4: Build thử**

Run: `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL, APK tạo tại `app/build/outputs/apk/debug/`

- [ ] **Step 5: Commit**

```bash
git add settings.gradle.kts build.gradle.kts app/build.gradle.kts app/src/main/AndroidManifest.xml app/src/main/res/
git commit -m "feat: khởi tạo dự án Lifepro SmartVOICE + manifest VoiceInteractionService"
```

---

### Task 2: VoiceInteractionService / SessionService / Session (khung BẤM→NÓI)

**Files:**
- Create: `app/src/main/java/com/lifepro/smartvoice/assistant/LifeproSmartVoiceInteractionService.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/assistant/LifeproSmartVoiceInteractionSessionService.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/assistant/LifeproSmartVoiceInteractionSession.kt`

**Interfaces:**
- Consumes: Manifest từ Task 1
- Produces: `LifeproSmartVoiceInteractionService : VoiceInteractionService`, `LifeproSmartVoiceInteractionSessionService : VoiceInteractionSessionService`, `LifeproSmartVoiceInteractionSession : VoiceInteractionSession` với lifecycle `onCreate`→`onShow`→`listen`→`finish`

- [ ] **Step 1: Viết service khung**

`LifeproSmartVoiceInteractionService.kt`:

```kotlin
package com.lifepro.smartvoice.assistant
import android.service.voice.VoiceInteractionService
class LifeproSmartVoiceInteractionService : VoiceInteractionService()
```

`LifeproSmartVoiceInteractionSessionService.kt`:

```kotlin
package com.lifepro.smartvoice.assistant
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
class LifeproSmartVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle): VoiceInteractionSession = LifeproSmartVoiceInteractionSession(this)
}
```

`LifeproSmartVoiceInteractionSession.kt` (khung, chưa gắn STT thật — chỉ hiện overlay và log):

```kotlin
package com.lifepro.smartvoice.assistant
import android.content.Context
import android.service.voice.VoiceInteractionSession
import android.view.View
import com.lifepro.smartvoice.ui.VoiceSessionOverlayView
class LifeproSmartVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {
    private var overlay: VoiceSessionOverlayView? = null
    override fun onCreateContentView(): View {
        return VoiceSessionOverlayView(context).also { overlay = it }
    }
    override fun onShow(args: android.os.Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        overlay?.showIdle()
    }
}
```

- [ ] **Step 2: Build thử**

Run: `./gradlew :app:assembleDebug`
Expected: PASS

- [ ] **Step 3: Commit**

```bash
git add app/src/main/java/com/lifepro/smartvoice/assistant/
git commit -m "feat: khung VoiceInteractionService/Session (BẤM→NÓI)"
```

---

### Task 3: Lớp nổi trong suốt — gradient xanh lá Lifepro + sóng nhấp nháy

**Files:**
- Create: `app/src/main/res/drawable/bg_overlay_gradient.xml`
- Create: `app/src/main/res/layout/view_voice_overlay.xml`
- Create: `app/src/main/java/com/lifepro/smartvoice/ui/VoiceSessionUiState.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/ui/VoiceSessionOverlayView.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/ui/WaveformView.kt`

**Interfaces:**
- Consumes: Session từ Task 2
- Produces: `VoiceSessionOverlayView` với `showIdle()/showListening(partialText)/showProcessing()/showError(msg)/hide()`, `WaveformView` animation sóng, `VoiceSessionUiState` sealed class

- [ ] **Step 1: Tạo gradient xanh lá Lifepro nhẹ nhàng**

`bg_overlay_gradient.xml`:

```xml
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <gradient android:angle="135" android:startColor="@color/lifepro_green_start" android:centerColor="@color/lifepro_green_mid" android:endColor="@color/lifepro_green_end" android:type="linear"/>
    <corners android:radius="24dp"/>
    <stroke android:width="1dp" android:color="#331B5E20"/>
</shape>
```

`view_voice_overlay.xml`: `FrameLayout` trong suốt (`overlay_scrim` 40% đen) làm nền, ở giữa là `CardView` bo 24dp nền `bg_overlay_gradient`, bên trong: logo TextView "Lifepro SmartVOICE" (xanh đậm `#1B5E20`), `WaveformView` (3 bar), `TextView` trạng thái + `TextView` partial result, tất cả padding 20dp, elevation 8dp.

- [ ] **Step 2: Viết UiState + WaveformView + OverlayView**

`VoiceSessionUiState.kt`:

```kotlin
sealed class VoiceSessionUiState {
    object Idle : VoiceSessionUiState()
    data class Listening(val partialText: String = "") : VoiceSessionUiState()
    object Processing : VoiceSessionUiState()
    data class Error(val message: String) : VoiceSessionUiState()
    object Success : VoiceSessionUiState()
}
```

`WaveformView.kt`: custom View vẽ 3 bar dọc, `ValueAnimator` scaleY 0.3→1.0 loop 400ms lệch pha 120ms, `start()`/`stop()`.

`VoiceSessionOverlayView.kt`: inflate `view_voice_overlay`, `bind(state: VoiceSessionUiState)` đổi text/visibility, `showListening` bật `waveform.start()`, các state khác `stop()`.

- [ ] **Step 3: Gắn vào Session (cập nhật Task 2)**

Sửa `LifeproSmartVoiceInteractionSession.onShow` gọi `overlay?.bind(VoiceSessionUiState.Idle)`.

- [ ] **Step 4: Build + test thủ công**

Run: `./gradlew :app:assembleDebug` — cài APK lên Box/emulator, bấm Voice (hoặc `adb shell cmd voiceinteraction`), kiểm tra lớp nổi gradient xanh lá hiện, sóng nhấp nháy khi listening.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/res/drawable/bg_overlay_gradient.xml app/src/main/res/layout/view_voice_overlay.xml app/src/main/java/com/lifepro/smartvoice/ui/
git commit -m "feat(ui): lớp nổi trong suốt gradient xanh lá Lifepro + sóng nhấp nháy"
```

---

### Task 4: Speech abstraction + Android STT (vi-VN)

**Files:**
- Create: `app/src/main/java/com/lifepro/smartvoice/speech/SpeechResult.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/speech/SpeechRecognizerEngine.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/speech/AndroidSpeechRecognizer.kt`

**Interfaces:**
- Consumes: UI state từ Task 3
- Produces: `interface SpeechRecognizerEngine { suspend fun listen(): SpeechResult; fun cancel(); fun destroy() }`, `SpeechResult.Success(text)/Error(code,msg)/Cancelled`, `AndroidSpeechRecognizer` dùng `SpeechRecognizer` + `RecognizerIntent`

- [ ] **Step 1: Định nghĩa interface + result**

```kotlin
sealed class SpeechResult {
    data class Success(val text: String) : SpeechResult()
    data class Error(val code: Int, val message: String) : SpeechResult()
    object Cancelled : SpeechResult()
}
interface SpeechRecognizerEngine {
    suspend fun listen(): SpeechResult
    fun cancel()
    fun destroy()
}
```

- [ ] **Step 2: Cài AndroidSpeechRecognizer (vi-VN, timeout, retry, lỗi micro/mạng)**

Dùng `SpeechRecognizer.createSpeechRecognizer`, intent `ACTION_RECOGNIZE_SPEECH` với `EXTRA_LANGUAGE="vi-VN"`, `EXTRA_PARTIAL_RESULTS=true`, `EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS=1500`, `EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS=800`. `RecognitionListener` → `CompletableDeferred<SpeechResult>`, `suspendCancellableCoroutine`. Xử lý `ERROR_NO_MATCH`, `ERROR_NETWORK`, `ERROR_AUDIO`, `ERROR_INSUFFICIENT_PERMISSIONS`. Có `cancel()` và `destroy()`.

- [ ] **Step 3: Tích hợp vào Session**

`LifeproSmartVoiceInteractionSession`: tạo `AndroidSpeechRecognizer`, trong `onShow` → `lifecycleScope.launch { overlay.bind(Listening()); when(val r = recognizer.listen()) { is Success -> processText(r.text); is Error -> overlay.bind(Error(mapError(r))); ... } }`, `onHide`/`onDestroy` gọi `cancel()`/`destroy()`.

- [ ] **Step 4: Build**

Run: `./gradlew :app:assembleDebug`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/lifepro/smartvoice/speech/
git commit -m "feat(speech): abstraction + Android STT vi-VN (timeout/retry/lỗi micro-mạng)"
```

---

### Task 5: VoiceIntent + ActionRegistry + AppRegistry + DeviceProfile (nền tảng)

**Files:**
- Create: `app/src/main/java/com/lifepro/smartvoice/intent/VoiceIntent.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/action/ActionRegistry.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/apps/AppDefinition.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/apps/AppRegistry.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/settings/DeviceProfile.kt`
- Test: `app/src/test/java/com/lifepro/smartvoice/apps/AppRegistryTest.kt`

**Interfaces:**
- Consumes: không
- Produces: `VoiceIntent` sealed class, `ActionRegistry` whitelist, `AppDefinition`/`AppRegistry` cho YouTube/Maps/Vietmap/GOFA, `DeviceProfile`

- [ ] **Step 1: Viết VoiceIntent + ActionRegistry (TDD)**

`VoiceIntent.kt`:

```kotlin
enum class VoiceAction { OPEN_APP, SEARCH_YOUTUBE, SEARCH_GOOGLE, NAVIGATE, SEARCH_PLACE, PLAY_MEDIA, PAUSE_MEDIA, NEXT_MEDIA, PREVIOUS_MEDIA, VOLUME_UP, VOLUME_DOWN, MUTE, HOME, BACK, OPEN_SETTINGS, UNKNOWN }
sealed class VoiceIntent {
    data class OpenApp(val appId: String) : VoiceIntent()
    data class SearchYoutube(val query: String) : VoiceIntent()
    data class SearchGoogle(val query: String) : VoiceIntent()
    data class Navigate(val destination: String, val appId: String? = null) : VoiceIntent()
    data class SearchPlace(val category: String, val location: String = "current") : VoiceIntent()
    object PlayMedia: VoiceIntent(); object PauseMedia: VoiceIntent(); object NextMedia: VoiceIntent(); object PreviousMedia: VoiceIntent()
    object VolumeUp: VoiceIntent(); object VolumeDown: VoiceIntent(); object Mute: VoiceIntent()
    object Home: VoiceIntent(); object Back: VoiceIntent(); object OpenSettings: VoiceIntent()
    object Unknown: VoiceIntent()
}
```

`ActionRegistry.kt`: `object ActionRegistry { val allowed: Set<VoiceAction> = ...; fun isAllowed(a: VoiceAction)= a in allowed }`

`AppDefinition.kt`: `data class AppDefinition(val id: String, val displayName: String, val packageName: String, val launchIntentAction: String? = null, val supportsSearch: Boolean = false, val supportsNavigation: Boolean = false)`

`AppRegistry.kt`: map sẵn `youtube`/`googleMaps`/`vietmapLive`/`gofa` với package thực tế (`com.google.android.youtube`, `com.google.android.apps.maps`, `com.vietmap.live`, `com.gofa.app` — verify trên Box trước release, fallback nếu khác), hàm `findById()`, `findNavigationApp(preferredId)`, `isInstalled(pm, id)`.

`DeviceProfile.kt`: `data class DeviceProfile(val device: String="Lifepro SmartBOX", val androidApi:Int=36, val defaultLanguage:String="vi-VN", val voiceAssistantMode:String="VOICE_INTERACTION_SERVICE")`

- [ ] **Step 2: Viết test**

`AppRegistryTest.kt`: test `findById`, `isAllowed`, `DeviceProfile` defaults.

- [ ] **Step 3: Chạy test**

Run: `./gradlew :app:testDebugUnitTest`
Expected: PASS

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/com/lifepro/smartvoice/intent/VoiceIntent.kt app/src/main/java/com/lifepro/smartvoice/action/ app/src/main/java/com/lifepro/smartvoice/apps/ app/src/main/java/com/lifepro/smartvoice/settings/DeviceProfile.kt app/src/test/
git commit -m "feat(core): VoiceIntent + ActionRegistry + AppRegistry (YouTube/Maps/Vietmap/GOFA) + DeviceProfile"
```

---

### Task 6: Rule Engine + IntentEngine (Rule trước AI)

**Files:**
- Create: `app/src/main/java/com/lifepro/smartvoice/intent/RuleEngine.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/intent/IntentEngine.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/intent/IntentParser.kt`
- Test: `app/src/test/java/com/lifepro/smartvoice/intent/RuleEngineTest.kt`
- Test: `app/src/test/java/com/lifepro/smartvoice/intent/IntentEngineTest.kt`

**Interfaces:**
- Consumes: `VoiceIntent`, `ActionRegistry`, `AppRegistry` từ Task 5
- Produces: `RuleEngine.parse(text): VoiceIntent?`, `IntentEngine.process(text, context): VoiceIntent` (Rule→AI fallback)

- [ ] **Step 1: Viết RuleEngineTest (TDD, trước code)**

Cover các câu V1 (chuẩn hóa: lower, bỏ dấu? giữ nguyên tiếng Việt, trim, remove extra spaces):

```kotlin
assertEquals(OpenApp("youtube"), rule.parse("mở youtube"))
assertEquals(OpenApp("youtube"), rule.parse("Mở YouTube"))
assertEquals(SearchYoutube("Trịnh Công Sơn"), rule.parse("tìm nhạc Trịnh Công Sơn trên youtube"))
assertEquals(Navigate("sân bay Nội Bài"), rule.parse("dẫn đường đến sân bay Nội Bài"))
assertEquals(Navigate("Hồ Gươm", "vietmapLive"), rule.parse("dẫn đường đến Hồ Gươm bằng vietmap"))
assertEquals(Navigate("Hồ Gươm", "gofa"), rule.parse("dẫn đường tới Hồ Gươm bằng gofa"))
assertEquals(VolumeUp, rule.parse("tăng âm lượng"))
assertEquals(VolumeDown, rule.parse("giảm âm lượng"))
assertEquals(Mute, rule.parse("tắt tiếng"))
assertEquals(PlayMedia, rule.parse("phát nhạc"))
assertEquals(NextMedia, rule.parse("bài tiếp theo"))
assertEquals(Home, rule.parse("về màn hình chính"))
assertEquals(Back, rule.parse("quay lại"))
assertNull(rule.parse("tìm quán phở gần đây")) // để AI
```

- [ ] **Step 2: Chạy test — phải FAIL**

Run: `./gradlew :app:testDebugUnitTest --tests "*RuleEngineTest*"`
Expected: FAIL

- [ ] **Step 3: Viết RuleEngine + IntentParser**

`IntentParser.normalize(text)`: lowercase vi, trim, collapse spaces. `RuleEngine`: regex map cho OPEN_APP (`mở\s+(youtube|maps|bản đồ|cài đặt)`), SEARCH_YOUTUBE, NAVIGATE (bắt `dẫn đường (đến|tới) (.+?)( bằng (vietmap|gofa|google maps))?`), VOLUME/MEDIA/HOME/BACK/SETTINGS. Trả `VoiceIntent?`, không match → null.

`IntentEngine`:

```kotlin
class IntentEngine(private val ruleEngine: RuleEngine, private val aiEngine: AiEngine) {
    suspend fun process(text: String, context: VoiceContext): VoiceIntent {
        return ruleEngine.parse(text) ?: aiEngine.understand(text, context).toVoiceIntent()
    }
}
```

- [ ] **Step 4: Chạy test — phải PASS**

Run: `./gradlew :app:testDebugUnitTest`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/lifepro/smartvoice/intent/ app/src/test/java/com/lifepro/smartvoice/intent/
git commit -m "feat(intent): RuleEngine (Rule trước AI) + IntentEngine"
```

---

### Task 7: AiEngine + GeminiProvider (structured intent)

**Files:**
- Create: `app/src/main/java/com/lifepro/smartvoice/intent/AiEngine.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/ai/AiProvider.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/ai/providers/GeminiProvider.kt`

**Interfaces:**
- Consumes: `VoiceIntent`, `VoiceContext`, `ActionRegistry` từ Task 5-6
- Produces: `interface AiEngine { suspend fun understand(text: String, context: VoiceContext): IntentResult }`, `GeminiProvider : AiEngine` trả `IntentResult` theo schema, `UNKNOWN` nếu không hiểu

- [ ] **Step 1: Định nghĩa AiEngine + provider abstraction**

```kotlin
data class VoiceContext(val currentApp: String?, val currentLocation: Location?, val installedApps: List<String>, val language: String="vi-VN", val networkAvailable: Boolean)
data class IntentResult(val action: VoiceAction, val appId: String?=null, val query: String?=null, val destination: String?=null, val category: String?=null, val location: String?=null) {
    fun toVoiceIntent(): VoiceIntent = when(action) { ... }
}
interface AiEngine { suspend fun understand(text: String, context: VoiceContext): IntentResult }
```

- [ ] **Step 2: Viết GeminiProvider (prompt khóa schema)**

System prompt: liệt kê `VoiceAction` cho phép, yêu cầu JSON `{"action":"SEARCH_PLACE","category":"phở","location":"current"}` hoặc `{"action":"UNKNOWN"}`, không cho action ngoài Registry. Gọi Gemini REST (`generativelanguage.googleapis.com/v1beta/models/gemini-1.5-flash:generateContent`), parse JSON, validate `action in ActionRegistry.allowed`, fallback `UNKNOWN` nếu lỗi/mất mạng.

- [ ] **Step 3: Xử lý offline trong IntentEngine**

Nếu `!context.networkAvailable` và Rule không match → trả `VoiceIntent.Unknown` kèm flag offline để Session báo câu thân thiện, không gọi AI.

- [ ] **Step 4: Build + test**

Run: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/lifepro/smartvoice/intent/AiEngine.kt app/src/main/java/com/lifepro/smartvoice/ai/
git commit -m "feat(ai): AiEngine + GeminiProvider (structured intent, offline fallback)"
```

---

### Task 8: ActionRouter + AppLauncher / Search / Navigation / Media / System

**Files:**
- Create: `app/src/main/java/com/lifepro/smartvoice/action/ActionRouter.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/action/AppLauncher.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/action/SearchManager.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/action/NavigationManager.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/action/MediaController.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/action/SystemActionManager.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/location/LocationProvider.kt`
- Test: `app/src/test/java/com/lifepro/smartvoice/action/ActionRouterTest.kt`

**Interfaces:**
- Consumes: `VoiceIntent`, `AppRegistry`, `LocationProvider` từ Task 5
- Produces: `ActionRouter.execute(intent): ActionResult`, các manager thực thi Intent cụ thể

- [ ] **Step 1: Định nghĩa ActionResult + router**

```kotlin
sealed class ActionResult { object Success: ActionResult(); data class Failure(val reason: String): ActionResult() }
interface ActionRouter { suspend fun execute(intent: VoiceIntent): ActionResult }
```

`ActionRouterImpl` inject 5 manager, `when(intent)` điều hướng.

- [ ] **Step 2: Viết từng manager (tối giản, dùng Intent URI chuẩn)**

- `AppLauncher`: check `pm.getLaunchIntentForPackage(pkg)` → `startActivity` với `FLAG_ACTIVITY_NEW_TASK`, fallback `market://` nếu chưa cài.
- `SearchManager`: YouTube `vnd.youtube://results?search_query=...` fallback `https://www.youtube.com/results?search_query=...`; Google `https://www.google.com/search?q=...`.
- `NavigationManager`: Google Maps `google.navigation:q=...` hoặc `geo:0,0?q=...`; Vietmap `vietmap://...` (verify URI scheme trên Box, fallback `geo:`); GOFA tương tự; dùng `LocationProvider` cho SEARCH_PLACE "gần đây".
- `MediaController`: `MediaSession`/`AudioManager` — `dispatchMediaKeyEvent(KEYCODE_MEDIA_PLAY_PAUSE/NEXT/PREVIOUS)`, `adjustStreamVolume`.
- `SystemActionManager`: `HOME` → `Intent(ACTION_MAIN).addCategory(CATEGORY_HOME)`, `BACK` → `GLOBAL_ACTION_BACK` qua `Accessibility` hoặc `finishSession`, `OPEN_SETTINGS` → `Settings.ACTION_SETTINGS`.

`LocationProvider`: wrapper `FusedLocationProviderClient.getCurrentLocation`, trả `LocationResult.Success(lat,lng)` hoặc `Failure`.

- [ ] **Step 3: Viết test (mock managers)**

Test router điều hướng đúng manager, test fallback khi app chưa cài.

- [ ] **Step 4: Chạy test + build**

Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/lifepro/smartvoice/action/ app/src/main/java/com/lifepro/smartvoice/location/
git commit -m "feat(action): ActionRouter + App/Search/Navigation/Media/System managers + LocationProvider"
```

---

### Task 9: TTS (giọng vi-VN) — chỉ 3 nhóm lỗi + công tắc

**Files:**
- Create: `app/src/main/java/com/lifepro/smartvoice/tts/TtsManager.kt`
- Modify: `app/src/main/java/com/lifepro/smartvoice/settings/SmartVoiceSettings.kt`
- Modify: `app/src/main/java/com/lifepro/smartvoice/assistant/LifeproSmartVoiceInteractionSession.kt`

**Interfaces:**
- Consumes: `VoiceIntent`, `ActionResult`, `SmartVoiceSettings`
- Produces: `TtsManager.speak(text)`, `isTtsEnabled` flag, Session chỉ speak khi lỗi/unknown/offline

- [ ] **Step 1: Viết SmartVoiceSettings (DataStore)**

`SmartVoiceSettings`: `PreferencesDataStore("smartvoice")`, keys `defaultNavApp` (default "googleMaps"), `ttsEnabled` (default true), `appRegistryJson` (danh mục app chỉnh được). Flow + suspend set.

- [ ] **Step 2: Viết TtsManager**

```kotlin
class TtsManager(private val context: Context) {
    private var tts: TextToSpeech? = null
    fun init(onReady: ()->Unit) { tts = TextToSpeech(context) { if(it==SUCCESS) { tts?.language = Locale("vi","VN"); onReady() } } }
    fun speak(text: String) { if(isEnabled) tts?.speak(text, QUEUE_FLUSH, null, "smartvoice") }
    fun shutdown() { tts?.shutdown() }
    var isEnabled: Boolean = true
}
```

- [ ] **Step 3: Tích hợp vào Session — chỉ speak 3 nhóm**

Trong Session sau `router.execute()`: nếu `intent is Unknown` hoặc `result is Failure` hoặc `offlineFallback` → `if(settings.ttsEnabled) tts.speak(errorText)`; success → không speak, finish ngay. `onDestroy` gọi `tts.shutdown()`.

- [ ] **Step 4: Build**

Run: `./gradlew :app:assembleDebug`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/lifepro/smartvoice/tts/ app/src/main/java/com/lifepro/smartvoice/settings/ app/src/main/java/com/lifepro/smartvoice/assistant/LifeproSmartVoiceInteractionSession.kt
git commit -m "feat(tts): TTS vi-VN chỉ 3 nhóm lỗi + công tắc Bật/Tắt"
```

---

### Task 10: Diagnostics + Logging + Cài đặt UI

**Files:**
- Create: `app/src/main/java/com/lifepro/smartvoice/diagnostics/CommandLogger.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/diagnostics/DiagnosticsManager.kt`
- Create: `app/src/main/java/com/lifepro/smartvoice/MainActivity.kt` (cập nhật)
- Create: `app/src/main/res/layout/activity_main.xml`

**Interfaces:**
- Consumes: tất cả managers từ Task 8-9
- Produces: `CommandLogger.log(input, match, intent, result, latency)`, `DiagnosticsManager` trạng thái hệ thống, `MainActivity` 2 màn: Cài đặt (cho khách) + Chẩn đoán (cho kỹ thuật)

- [ ] **Step 1: Viết CommandLogger + DiagnosticsManager**

`CommandLogger`: in-memory ring buffer 200 entries + append file `smartvoice_log.txt`, mỗi entry `TIME/INPUT/MATCH/INTENT/TARGET/RESULT/LATENCY/REASON`, không log nhạy cảm.

`DiagnosticsManager`: check `isAssistantActive` (query `VoiceInteractionService`), `isMicrophoneAvailable`, `isSpeechAvailable`, `isNetworkOnline`, `isAppInstalled` cho từng app, `isLocationAvailable`, `aiReady` (ping Gemini).

- [ ] **Step 2: Viết MainActivity — 2 tab**

Tab 1 "Cài đặt" (cho khách): 1 dòng "App dẫn đường mặc định" (Spinner: Google Maps/Vietmap Live/GOFA, lưu `SmartVoiceSettings`), 1 Switch "Phản hồi bằng giọng nói". Đúng nguyên tắc dropdown là bảng riêng (AppRegistry).

Tab 2 "Chẩn đoán" (cho kỹ thuật, có thể ẩn sau "Giới thiệu → Chẩn đoán SmartVOICE"): hiện 9 dòng trạng thái CÓ/KHÔNG/OK/LỖI, 7 nút test (Micro/Speech/YouTube/Maps/Navigation/Assistant/Xuất log), nút Xuất log chia sẻ file qua `FileProvider`.

Áp dụng quy tắc: tiêu đề bảng nền navy chữ trắng đủ dấu, desktop sidebar / mobile bottom nav (dùng `BottomNavigationView`).

- [ ] **Step 3: Build + test**

Run: `./gradlew :app:assembleDebug`
Expected: PASS, mở MainActivity kiểm tra 2 tab.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/com/lifepro/smartvoice/diagnostics/ app/src/main/java/com/lifepro/smartvoice/MainActivity.kt app/src/main/res/layout/activity_main.xml
git commit -m "feat(diagnostics): CommandLogger + DiagnosticsManager + Cài đặt/Chẩn đoán UI"
```

---

### Task 11: HTML demo trực quan + tự test toàn luồng

**Files:**
- Create: `demo/lifepro_smartvoice_demo.html`

**Interfaces:**
- Consumes: toàn bộ V1
- Produces: file HTML demo mở bằng browser để ông duyệt bằng mắt (không cần Box), checklist tự test

- [ ] **Step 1: Viết demo HTML (gradient xanh lá Lifepro)**

Một file `demo/lifepro_smartvoice_demo.html` tự chứa (không CDN): header gradient xanh lá Lifepro, mô phỏng:
- Khung Box (16:9) với app nền (YouTube/Maps) + lớp nổi SmartVOICE ở giữa (gradient `#E8F5E9→#2E7D32`, bo 24dp, sóng nhấp nháy CSS, text trạng thái)
- Bảng 11+ câu lệnh V1: bấm nút trong demo → hiện overlay → gõ câu nói mẫu → hiện intent → hiện action (mở YouTube/Maps/Vietmap/GOFA, tăng âm...)
- Trạng thái offline/unknown/TTS, màn Cài đặt (1 dòng chọn app dẫn đường + switch TTS), màn Chẩn đoán (9 dòng + 7 nút)
- Đúng màu Lifepro, đủ dấu tiếng Việt, responsive.

- [ ] **Step 2: Tự test toàn luồng (theo Definition of Done)**

Checklist trong HTML + chạy trên Box thật (nếu có Box/emulator):

- [ ] Cài APK → Assistant list → chọn SmartVOICE → bấm Voice → lớp nổi hiện trên app đang mở
- [ ] "Mở YouTube" / "Mở Google Maps" → mở app
- [ ] "Tìm nhạc Trịnh Công Sơn trên YouTube" → search YouTube
- [ ] "Dẫn đường đến sân bay Nội Bài" → Maps mặc định; "bằng Vietmap/GOFA" → đúng app
- [ ] "Tìm quán phở gần đây" → search place quanh vị trí
- [ ] Media/Volume/Home/Back/Cài đặt
- [ ] Unknown → "Tôi chưa hiểu..." + TTS
- [ ] Offline → câu AI báo đúng câu thân thiện + TTS, lệnh cơ bản vẫn chạy
- [ ] Diagnostics + xuất log, TTS Bật/Tắt

Sửa lỗi vặt (trùng class, nút không chuyển màn hình, sóng không nháy...) trước bàn giao.

- [ ] **Step 3: Build final + commit**

Run: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
Expected: PASS

```bash
git add demo/lifepro_smartvoice_demo.html
git commit -m "feat(demo): HTML demo trực quan Lifepro SmartVOICE (gradient xanh lá) + tự test toàn luồng"
```

---

## Self-Review

- **Spec coverage:** 22 mục đặc tả đều có task: định danh (T1), kiến trúc BẤM→NÓI (T2), UI lớp nổi gradient xanh lá + sóng (T3, yêu cầu mới 17/09), Speech vi-VN (T4), Intent/Registry/AppRegistry/DeviceProfile (T5), Rule trước AI (T6), Gemini structured (T7), ActionRouter 5 managers + Location (T8), TTS 3 nhóm (T9), Diagnostics/Logging/Cài đặt (T10), demo + nghiệm thu (T11).
- **Placeholder scan:** không còn TBD/TODO, mỗi task có file path, interface, code mẫu, lệnh chạy, expected, commit.
- **Type consistency:** `VoiceIntent`/`VoiceAction`/`IntentResult`/`VoiceContext`/`SpeechResult`/`ActionResult` thống nhất xuyên task; `AppRegistry` dùng `AppDefinition`; `SmartVoiceSettings` cung cấp `defaultNavApp`/`ttsEnabled` cho NavigationManager/TTS.
