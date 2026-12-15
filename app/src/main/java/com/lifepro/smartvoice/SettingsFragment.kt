package com.lifepro.smartvoice

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.lifepro.smartvoice.assistant.AssistantRoleHelper
import com.lifepro.smartvoice.assistant.VoiceAccessibilityService
import com.lifepro.smartvoice.databinding.FragmentSettingsBinding
import com.lifepro.smartvoice.settings.SmartVoiceSettings
import com.lifepro.smartvoice.telemetry.AppUpdater
import com.lifepro.smartvoice.tts.TtsManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Tab 1 — Cài đặt chính (gọn, sạch, 1 chạm cho kỹ thuật & khách hàng).
 * Toàn bộ danh mục địa điểm chuyển sang Tab "Hướng dẫn", công cụ test/debug chuyển sang Tab "Kỹ thuật".
 */
class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private var ttsManager: TtsManager? = null
    private var isBindingState = false

    private val roleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        refreshPermissionCards()
        if (res.resultCode != android.app.Activity.RESULT_OK) {
            val stillNotDefault = try { !AssistantRoleHelper.isAssistantDefault(requireContext()) } catch (_: Exception) { true }
            if (stillNotDefault) {
                try {
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        try {
                            val ctx = context ?: requireContext()
                            AssistantRoleHelper.openVoiceInputSettings(ctx)
                        } catch (_: Exception) {}
                    }, 450)
                } catch (_: Exception) {
                    try { AssistantRoleHelper.openVoiceInputSettings(requireContext()) } catch (_: Exception) {}
                }
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val settings = SmartVoiceSettings(requireContext())
        binding.tvAppVersion.text = "Phiên bản hiện tại: v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})"

        // Tải cài đặt ban đầu
        viewLifecycleOwner.lifecycleScope.launch {
            isBindingState = true
            try {
                val nav = settings.defaultNavApp.first()
                binding.toggleNavApp.check(
                    when (nav) {
                        "vietmapLive" -> R.id.btnNavVietmap
                        "gofa" -> R.id.btnNavGofa
                        else -> R.id.btnNavGoogleMaps
                    }
                )
                val music = settings.defaultMusicApp.first()
                binding.toggleMusicApp.check(
                    if (music == "mvtube") R.id.btnMusicMvtube else R.id.btnMusicYoutube
                )
                binding.switchTts.isChecked = settings.ttsEnabled.first()
                val voice = settings.ttsVoice.first()
                binding.toggleTtsVoice.check(
                    if (voice == "male") R.id.btnVoiceMale else R.id.btnVoiceFemale
                )
            } finally {
                isBindingState = false
            }
        }

        // Toggle App dẫn đường
        binding.toggleNavApp.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || isBindingState) return@addOnButtonCheckedListener
            val appId = when (checkedId) {
                R.id.btnNavVietmap -> "vietmapLive"
                R.id.btnNavGofa -> "gofa"
                else -> "googleMaps"
            }
            lifecycleScope.launch { settings.setDefaultNavApp(appId) }
        }

        // Toggle App nhạc / video
        binding.toggleMusicApp.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || isBindingState) return@addOnButtonCheckedListener
            val appId = if (checkedId == R.id.btnMusicMvtube) "mvtube" else "youtube"
            lifecycleScope.launch { settings.setDefaultMusicApp(appId) }
        }

        // TTS Manager
        ttsManager = TtsManager(requireContext())
        viewLifecycleOwner.lifecycleScope.launch {
            val voice = settings.ttsVoice.first()
            ttsManager?.init(voice) { _ -> updateTtsStatus() }
        }

        binding.switchTts.setOnCheckedChangeListener { _, checked ->
            if (isBindingState) return@setOnCheckedChangeListener
            lifecycleScope.launch { settings.setTtsEnabled(checked) }
        }

        binding.toggleTtsVoice.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || isBindingState) return@addOnButtonCheckedListener
            val voice = if (checkedId == R.id.btnVoiceMale) "male" else "female"
            lifecycleScope.launch {
                settings.setTtsVoice(voice)
                ttsManager?.applyVoice(voice)
                updateTtsStatus()
            }
        }

        binding.btnTtsTest.setOnClickListener {
            val mgr = ttsManager ?: return@setOnClickListener
            mgr.isEnabled = true
            if (!mgr.isReady()) {
                Toast.makeText(requireContext(), getString(R.string.settings_tts_status_missing), Toast.LENGTH_LONG).show()
            } else {
                mgr.speak("Xin chào, tôi là trợ lý giọng nói Lifepro SmartVOICE.")
            }
        }

        binding.btnTtsInstall.setOnClickListener {
            val mgr = ttsManager ?: return@setOnClickListener
            try { startActivity(mgr.openInstallVoiceIntent()) } catch (_: Exception) {
                try { startActivity(mgr.openTtsSettingsIntent()) } catch (_: Exception) {}
            }
        }

        // Quyền hệ thống
        refreshPermissionCards()
        binding.btnAssistantPermanent.setOnClickListener {
            if (AssistantRoleHelper.isAssistantDefault(requireContext())) {
                AssistantRoleHelper.openVoiceInputSettings(requireContext())
            } else {
                activity?.let { act -> AssistantRoleHelper.requestRole(act, roleLauncher) }
            }
        }
        binding.btnOpenAccessibility.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Không mở được Hỗ trợ tiếp cận: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }

        // Kiểm tra cập nhật OTA
        binding.btnCheckUpdate.setOnClickListener {
            Toast.makeText(requireContext(), "Đang kiểm tra bản mới...", Toast.LENGTH_SHORT).show()
            AppUpdater.check(requireContext(), force = true) { msg ->
                context?.let { ctx -> Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun isAccessibilityEnabled(): Boolean {
        return try {
            val enabled = Settings.Secure.getString(
                requireContext().contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val target = "${requireContext().packageName}/${VoiceAccessibilityService::class.java.name}"
            val shortTarget = "${requireContext().packageName}/.assistant.VoiceAccessibilityService"
            enabled.contains(target, ignoreCase = true) || enabled.contains(shortTarget, ignoreCase = true)
        } catch (_: Exception) {
            false
        }
    }

    private fun refreshPermissionCards() {
        val b = _binding ?: return
        val isDefault = try { AssistantRoleHelper.isAssistantDefault(requireContext()) } catch (_: Exception) { false }
        b.tvAssistantPermanentStatus.text = if (isDefault) "● Đã chọn làm mặc định" else "● Chưa chọn (bấm phím vô-lăng có thể ra Gemini)"
        b.tvAssistantPermanentStatus.setTextColor(if (isDefault) 0xFF2E7D32.toInt() else 0xFFC62828.toInt())
        b.btnAssistantPermanent.text = if (isDefault) "Cài đặt" else "Thiết lập"

        val a11yOn = isAccessibilityEnabled()
        b.tvAccessibilityStatus.text = if (a11yOn) "● Đang bật" else "● Đang tắt (chỉ cần khi dùng dự phòng)"
        b.tvAccessibilityStatus.setTextColor(if (a11yOn) 0xFF2E7D32.toInt() else 0xFF64748B.toInt())
        b.btnOpenAccessibility.text = if (a11yOn) "Cài đặt" else "Bật"
    }

    private fun updateTtsStatus() {
        val mgr = ttsManager ?: return
        val b = _binding ?: return
        if (mgr.voiceMissing) {
            b.tvTtsStatus.text = getString(R.string.settings_tts_status_missing)
            b.tvTtsStatus.setTextColor(0xFFC62828.toInt())
            b.btnTtsInstall.visibility = View.VISIBLE
        } else {
            val label = mgr.currentVoiceLabel.ifEmpty { getString(R.string.settings_tts_status_ready) }
            b.tvTtsStatus.text = label
            b.tvTtsStatus.setTextColor(0xFF64748B.toInt())
            b.btnTtsInstall.visibility = View.GONE
        }
    }

    override fun onResume() {
        super.onResume()
        viewLifecycleOwner.lifecycleScope.launch {
            val voice = SmartVoiceSettings(requireContext()).ttsVoice.first()
            ttsManager?.applyVoice(voice)
            updateTtsStatus()
            refreshPermissionCards()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        ttsManager?.shutdown()
        ttsManager = null
        _binding = null
    }
}
