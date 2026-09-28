package com.lifepro.smartvoice

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.lifepro.smartvoice.databinding.ActivityDebugVoiceBinding
import com.lifepro.smartvoice.intent.IntentEngine
import com.lifepro.smartvoice.intent.RuleEngine
import com.lifepro.smartvoice.intent.VoiceContext
import com.lifepro.smartvoice.action.ActionRouterImpl
import com.lifepro.smartvoice.action.AppLauncher
import com.lifepro.smartvoice.action.MediaController
import com.lifepro.smartvoice.action.NavigationManager
import com.lifepro.smartvoice.action.SearchManager
import com.lifepro.smartvoice.action.SystemActionManager
import com.lifepro.smartvoice.ai.providers.GeminiProvider
import com.lifepro.smartvoice.intent.AiEngine
import com.lifepro.smartvoice.intent.IntentResult
import com.lifepro.smartvoice.intent.VoiceAction
import com.lifepro.smartvoice.intent.VoiceIntent
import com.lifepro.smartvoice.ui.VoiceSessionUiState
import kotlinx.coroutines.*

class DebugVoiceActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDebugVoiceBinding
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val ruleEngine = RuleEngine()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDebugVoiceBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        // Hiện overlay Idle sẵn
        binding.voiceOverlay.bind(VoiceSessionUiState.Idle)

        val et = binding.etDebugInput
        // 4 dòng auto-expand đã set trong XML, Enter gửi, Shift+Enter xuống dòng
        et.setOnEditorActionListener { _, _, _ -> false }
        et.setOnKeyListener { _, keyCode, event ->
            if (keyCode == android.view.KeyEvent.KEYCODE_ENTER && event.action == android.view.KeyEvent.ACTION_DOWN && !event.isShiftPressed) {
                doProcess()
                true
            } else false
        }
        binding.btnDebugSend.setOnClickListener { doProcess() }
        binding.btnDebugClose.setOnClickListener { finish() }
        // intent từ bên ngoài: adb shell am start -n com.lifepro.smartvoice/.DebugVoiceActivity --es text "mở youtube"
        intent.getStringExtra("text")?.let { t -> if (t.isNotBlank()) { et.setText(t); doProcess() } }
    }

    private fun doProcess() {
        val text = binding.etDebugInput.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        binding.voiceOverlay.bind(VoiceSessionUiState.Processing(partialText = text))
        scope.launch {
            delay(200)
            val online = try { val cm = getSystemService(CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager; val net = cm?.activeNetwork; val caps = net?.let { cm.getNetworkCapabilities(it) }; caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true } catch (_: Exception) { true }
            val ctx = VoiceContext(networkAvailable = online, language = "vi-VN")
            val ai: AiEngine = object : AiEngine {
                override suspend fun understand(text: String, context: VoiceContext) = IntentResult(VoiceAction.UNKNOWN)
            }
            val engine = IntentEngine(ruleEngine, ai)
            val intent = engine.process(text, ctx)
            if (intent is VoiceIntent.Unknown) {
                val msg = if (!online && ruleEngine.parse(text) == null) getString(R.string.voice_offline) else getString(R.string.voice_unknown)
                binding.voiceOverlay.bind(VoiceSessionUiState.Error(msg, heardText = text))
                binding.tvDebugResult.text = "UNKNOWN: $msg"
                return@launch
            }
            val router = ActionRouterImpl(AppLauncher(this@DebugVoiceActivity), SearchManager(this@DebugVoiceActivity), NavigationManager(this@DebugVoiceActivity), MediaController(this@DebugVoiceActivity), SystemActionManager(this@DebugVoiceActivity))
            val res = router.execute(intent)
            when (res) {
                is com.lifepro.smartvoice.action.ActionResult.Success -> {
                    binding.voiceOverlay.bind(VoiceSessionUiState.Success)
                    binding.tvDebugResult.text = "OK: ${intent::class.simpleName} -> $res"
                }
                is com.lifepro.smartvoice.action.ActionResult.Failure -> {
                    val msg = when {
                        res.reason.startsWith("NOT_INSTALLED") -> getString(R.string.voice_app_not_installed, res.reason.substringAfter(":"))
                        res.reason == "LOCATION_UNAVAILABLE" -> getString(R.string.voice_location_unavailable)
                        res.reason == "BRIGHTNESS_PERMISSION_REQUIRED" -> getString(R.string.voice_brightness_permission)
                        else -> res.reason
                    }
                    binding.voiceOverlay.bind(VoiceSessionUiState.Error(msg, heardText = text))
                    binding.tvDebugResult.text = "FAIL: $msg"
                }
            }
        }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
