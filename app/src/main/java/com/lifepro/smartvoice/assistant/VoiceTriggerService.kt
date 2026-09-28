package com.lifepro.smartvoice.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import com.lifepro.smartvoice.MainActivity
import com.lifepro.smartvoice.R
import com.lifepro.smartvoice.settings.SmartVoiceSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

class VoiceTriggerService : Service() {

    private var receiver: BroadcastReceiver? = null
    private var bubble: View? = null
    private var windowManager: WindowManager? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
        try { VoiceVisibility.init(this) } catch (_: Exception) {}
        try { VoiceGate.init(this) } catch (_: Exception) {}
        try { TriggerTrace.init(this) } catch (_: Exception) {}
        try { TriggerSignals.init(this) } catch (_: Exception) {}
        startAsForeground()
        registerTriggerReceiver()
        refreshBubble()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_REFRESH_BUBBLE) refreshBubble()
        return START_STICKY
    }

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Lifepro SmartVOICE", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Giữ trợ lý giọng nói luôn sẵn sàng"
                setShowBadge(false)
            }
            nm?.createNotificationChannel(channel)
        }
        val tapIntent = Intent(this, MainActivity::class.java).apply { putExtra("from_notification", true) }
        val tap = android.app.PendingIntent.getActivity(
            this, 0, tapIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        val notif: Notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Lifepro SmartVOICE")
            .setContentText("Sẵn sàng nghe lệnh - BẠN NÓI, XE LÀM")
            .setSmallIcon(R.drawable.ic_notif_mic)
            .setContentIntent(tap)
            .setOngoing(true)
            .build()
        try { startForeground(NOTIF_ID, notif) } catch (_: Exception) {}
    }

    private fun registerTriggerReceiver() {
        val filter = IntentFilter().apply { TRIGGER_ACTIONS.forEach { addAction(it) } }
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                // Ghi thô để chẩn đoán mọi broadcast
                try {
                    val extrasDump = try {
                        val b = intent.extras
                        if (b == null) "null" else b.keySet().joinToString(",") { k -> "$k=${b.get(k)}" }
                    } catch (_: Exception) { intent.extras?.keySet()?.joinToString(",") ?: "null" }
                    val kc = intent.getIntExtra("keyCode", intent.getIntExtra("key_code", intent.getIntExtra("keycode", -999)))
                    TriggerSignals.record("Broadcast-raw", "$action | extras=[$extrasDump] | keyCode=$kc")
                    try { TriggerTrace.log(context ?: this@VoiceTriggerService, mapOf("src" to "Broadcast-raw", "action" to action, "keyCode" to "$kc", "extras" to extrasDump)) } catch (_: Exception) {}
                } catch (_: Exception) {}
                // Tự học: khi đang HỌC thì mọi broadcast quanh lần bấm đều được gom, kể cả box lạ
                val svcCtx = context ?: this@VoiceTriggerService
                val isLearningNow = try { LearnedTriggers.isLearning(svcCtx) } catch (_: Exception) { false }
                if (isLearningNow) {
                    val kcLearn = intent.getIntExtra("keyCode", intent.getIntExtra("key_code", intent.getIntExtra("keycode", -1)))
                    val sample = mapOf("action" to action, "category" to "null", "broadcast" to action, "keyCode" to "$kcLearn")
                    val (doneLearn, msgLearn) = try { LearnedTriggers.collectForLearning(svcCtx, sample) } catch (_: Exception) { Pair(false, "") }
                    try { TriggerSignals.record("HỌC-broadcast", msgLearn) } catch (_: Exception) {}
                    try { android.widget.Toast.makeText(svcCtx, msgLearn, android.widget.Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
                    if (!doneLearn) return
                    // Đủ 3 lần -> lần này cũng mở voice luôn, rơi xuống Dispatcher bên dưới
                }
                var learnedHit = try { LearnedTriggers.matches(svcCtx, null, null, action, intent.getIntExtra("keyCode", intent.getIntExtra("key_code", intent.getIntExtra("keycode", -1)))) } catch (_: Exception) { false }
                // J2 tự học NGẦM cho broadcast lạ: chưa học mà bấm 3 lần cùng broadcast trong 25s là tự nhớ, lần 1-2 vẫn mở tạm
                if (!learnedHit && !isLearningNow) {
                    val kcAu = intent.getIntExtra("keyCode", intent.getIntExtra("key_code", intent.getIntExtra("keycode", -1)))
                    val sampleAu = mapOf("action" to action, "category" to "null", "broadcast" to action, "keyCode" to "$kcAu")
                    val (autoDoneAu, autoMsgAu) = try { LearnedTriggers.observeAutoLearn(svcCtx, sampleAu) } catch (_: Exception) { Pair(false, "") }
                    if (autoDoneAu) {
                        try { TriggerSignals.record("TỰ HỌC-broadcast", autoMsgAu) } catch (_: Exception) {}
                        try { android.widget.Toast.makeText(svcCtx, autoMsgAu, android.widget.Toast.LENGTH_LONG).show() } catch (_: Exception) {}
                        learnedHit = true
                    } else {
                        val progAu = try { LearnedTriggers.autoProgress() } catch (_: Exception) { "" }
                        val isLauncherAu = action == "com.launcher3.keyevent.assist"
                        if (progAu == "2/3 trong 25s") {
                            try { TriggerSignals.record("Broadcast", "$action (tự học ngầm $progAu -> mở tạm)") } catch (_: Exception) {}
                            TriggerSignals.record("Broadcast", action)
                            VoiceDispatcher.request(context ?: this@VoiceTriggerService, action)
                            return
                        }
                        // Với launcherAssist (vô-lăng Tucson/Xpander) thì 1/3 không chặn — để rơi xuống pending 380ms
                        // phân biệt HOME/voice bằng showSession, tránh bấm lần đầu cứ ra HOME như ảnh ông chụp.
                        if (progAu == "1/3 trong 25s" && !isLauncherAu) {
                            try { TriggerSignals.record("Broadcast", "$action (lần 1/3 -> coi là HOME, không mở)") } catch (_: Exception) {}
                            return
                        }
                    }
                }
                // Đã học: mọi xe lạ khớp mẫu đã học đều được coi là voice, không lọc nhầm
                if (learnedHit) {
                    try { TriggerSignals.record("Broadcast", "$action (đã học -> coi là voice)") } catch (_: Exception) {}
                    try { LearnedTriggers.bumpHit(svcCtx) { it.broadcastAction == action } } catch (_: Exception) {}
                    TriggerSignals.record("Broadcast", action)
                    val isAssistLearned = try { AssistantRoleHelper.isAssistantDefault(context ?: this@VoiceTriggerService) } catch (_: Exception) { false }
                    // Learned + launcherAssist vẫn cần phân biệt HOME/voice
                    if (action == "com.launcher3.keyevent.assist" && isAssistLearned) {
                        if (VoiceDispatcher.isShowing()) { VoiceDispatcher.request(context ?: this@VoiceTriggerService, action); return }
                        TriggerSignals.record("Broadcast", "launcherAssist đã học -> chờ showSession 380ms")
                        VoiceDispatcher.markLauncherAssistPending()
                        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                            val showingNow = VoiceDispatcher.isShowing() || VoiceVisibility.isShowing || VoiceGate.isHeld || VoiceOverlayManager.isOverlayShowing()
                            if (showingNow) { TriggerSignals.record("Broadcast", "launcherAssist đã học có Session -> voice"); VoiceDispatcher.consumePendingIfVoice() }
                            else { if (VoiceDispatcher.clearPendingIfHome()) { TriggerSignals.record("Broadcast", "launcherAssist đã học không Session -> HOME") } }
                        }, 380)
                        return
                    }
                    VoiceDispatcher.request(context ?: this@VoiceTriggerService, action)
                    return
                }
                // Box Lynx: .assist với keycode=3 chính là vô-lăng, luôn là voice (không đoán HOME)
                // Lynx khác: lọc keyCode voice/assist, còn lại bỏ qua (tránh nuốt Home/App drawer)
                val isLynx = action == "com.lynx.dpad.event"
                val isLauncherAssist = action == "com.launcher3.keyevent.assist"
                val isGenericAssist = action == "android.intent.action.VOICE_ASSIST" || action == "android.intent.action.ASSIST"
                if (!isLauncherAssist && (isLynx || isGenericAssist)) {
                    val keyCode = intent.getIntExtra("keyCode", intent.getIntExtra("key_code", intent.getIntExtra("keycode", -1)))
                    val keyAction = intent.getStringExtra("action") ?: intent.getStringExtra("keyAction") ?: intent.getStringExtra("key_action") ?: ""
                    val pkg = intent.getStringExtra("package") ?: intent.getStringExtra("pkg") ?: ""
                    val isVoice = keyCode == android.view.KeyEvent.KEYCODE_VOICE_ASSIST
                        || keyCode == android.view.KeyEvent.KEYCODE_ASSIST
                        || keyAction.contains("voice", true) || keyAction.contains("assist", true)
                        || pkg.contains("voice", true) || pkg.contains("assist", true)
                    if (!isVoice) {
                        if (keyCode != -1 && keyCode != -999) {
                            TriggerSignals.record("Broadcast", "$action (bỏ qua - keyCode=$keyCode không phải voice)"); return
                        }
                        if (keyAction.isEmpty() && pkg.isEmpty()) {
                            TriggerSignals.record("Broadcast", "$action (bỏ qua - không phải phím voice)"); return
                        }
                        TriggerSignals.record("Broadcast", "$action (bỏ qua - không phải voice)"); return
                    }
                }
                TriggerSignals.record("Broadcast", action)
                // 1 CỬA — Box B: HOME và voice chung broadcast com.launcher3.keyevent.assist (keyCode=3).
                // Voice có showSession kèm theo, HOME thì không. Dùng cờ riêng pending, không mượn isShowing.
                val isAssist = try { AssistantRoleHelper.isAssistantDefault(context ?: this@VoiceTriggerService) } catch (_: Exception) { false }
                if (isLauncherAssist && isAssist) {
                    if (VoiceDispatcher.isShowing()) {
                        VoiceDispatcher.request(context ?: this@VoiceTriggerService, action)
                        return
                    }
                    TriggerSignals.record("Broadcast", "launcherAssist + assist -> chờ showSession 380ms (phân biệt HOME)")
                    VoiceDispatcher.markLauncherAssistPending()
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        val showingNow = VoiceDispatcher.isShowing() || VoiceVisibility.isShowing || VoiceGate.isHeld || VoiceOverlayManager.isOverlayShowing()
                        if (showingNow) {
                            TriggerSignals.record("Broadcast", "launcherAssist đã có overlay/gate/showing -> là voice, đã xử lý")
                            VoiceDispatcher.consumePendingIfVoice()
                        } else {
                            if (VoiceDispatcher.clearPendingIfHome()) {
                                TriggerSignals.record("Broadcast", "launcherAssist không có Session -> là HOME, không mở voice")
                            }
                        }
                    }, 380)
                    return
                }
                VoiceDispatcher.request(context ?: this@VoiceTriggerService, action)
            }
        }
        receiver = r
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(r, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(r, filter)
            }
        } catch (_: Exception) {}
    }

    private fun refreshBubble() {
        serviceScope.launch {
            val wantBubble = try {
                SmartVoiceSettings(this@VoiceTriggerService).floatingEnabled.first()
            } catch (_: Exception) { true } && canDrawOverlay()
            if (wantBubble) showBubble() else hideBubble()
        }
    }

    private fun canDrawOverlay(): Boolean =
        try { Settings.canDrawOverlays(this) } catch (_: Exception) { false }

    private fun showBubble() {
        if (bubble != null) return
        val wm = getSystemService(WindowManager::class.java) ?: return
        windowManager = wm
        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_bubble)
            elevation = 6 * resources.displayMetrics.density
            contentDescription = getString(R.string.floating_button_desc)
        }
        val size = (56 * resources.displayMetrics.density).toInt()
        val params = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - size - (16 * resources.displayMetrics.density).toInt()
            y = resources.displayMetrics.heightPixels / 3
        }
        attachDragAndTap(icon, params, wm)
        try { wm.addView(icon, params); bubble = icon } catch (_: Exception) { bubble = null }
    }

    private fun attachDragAndTap(view: View, params: WindowManager.LayoutParams, wm: WindowManager) {
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        val slop = 12 * resources.displayMetrics.density
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { downX = event.rawX; downY = event.rawY; startX = params.x; startY = params.y; true }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - downX).toInt()
                    params.y = startY + (event.rawY - downY).toInt()
                    try { wm.updateViewLayout(view, params) } catch (_: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val moved = abs(event.rawX - downX) > slop || abs(event.rawY - downY) > slop
                    if (!moved) { TriggerSignals.record("Nút nổi", "khách bấm nút nổi"); VoiceDispatcher.request(this@VoiceTriggerService, "floating") }
                    true
                }
                else -> false
            }
        }
    }

    private fun hideBubble() {
        val v = bubble ?: return
        try { windowManager?.removeView(v) } catch (_: Exception) {}
        bubble = null
    }

    override fun onDestroy() {
        receiver?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
        receiver = null
        hideBubble()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "smartvoice_trigger"
        private const val NOTIF_ID = 1001
        const val ACTION_REFRESH_BUBBLE = "com.lifepro.smartvoice.REFRESH_BUBBLE"

        val TRIGGER_ACTIONS = listOf(
            "com.launcher3.keyevent.assist",
            "com.lynx.dpad.event",
            "android.intent.action.VOICE_ASSIST",
            "android.intent.action.ASSIST",
            "com.lifepro.smartvoice.ACTION_VOICE"
        )

        fun start(context: Context) {
            try { context.startForegroundService(Intent(context, VoiceTriggerService::class.java)) }
            catch (_: Exception) { try { context.startService(Intent(context, VoiceTriggerService::class.java)) } catch (_: Exception) {} }
        }

        fun refreshBubble(context: Context) {
            try { context.startService(Intent(context, VoiceTriggerService::class.java).setAction(ACTION_REFRESH_BUBBLE)) }
            catch (_: Exception) { start(context) }
        }
    }
}
