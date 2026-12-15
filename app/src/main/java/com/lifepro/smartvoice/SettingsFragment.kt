package com.lifepro.smartvoice

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.lifepro.smartvoice.action.AppLauncher
import com.lifepro.smartvoice.action.NavigationManager
import com.lifepro.smartvoice.assistant.AssistantRoleHelper
import com.lifepro.smartvoice.databinding.FragmentSettingsBinding
import com.lifepro.smartvoice.places.PlaceCategories
import com.lifepro.smartvoice.settings.SmartVoiceSettings
import com.lifepro.smartvoice.tts.TtsManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * SettingsFragment - Cài đặt gọn gàng cho Lifepro SmartVOICE
 * V2.6.0 - Đã bỏ: floating, Tucson null, học phím, export trace, accessibility, độ sáng
 */
class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private val navOptions = listOf("Google Maps" to "googleMaps", "Vietmap Live" to "vietmapLive", "GOFA" to "gofa")
    private val musicOptions = listOf("YouTube" to "youtube", "MVtube" to "mvtube")
    private val voiceOptions = listOf("Nữ (ấm, mặc định)" to "female", "Nam" to "male")
    private var ttsManager: TtsManager? = null

    /** Launcher cho hộp thoại Role */
    private val roleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        refreshAssistantCard()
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

        // Adapter cho spinner
        val navAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, navOptions.map { it.first })
        binding.spinnerNavApp.adapter = navAdapter
        val musicAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, musicOptions.map { it.first })
        binding.spinnerMusicApp.adapter = musicAdapter
        val voiceAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, voiceOptions.map { it.first })
        binding.spinnerTtsVoice.adapter = voiceAdapter

        // Load settings
        viewLifecycleOwner.lifecycleScope.launch {
            val current = settings.defaultNavApp.first()
            val idx = navOptions.indexOfFirst { it.second == current }.coerceAtLeast(0)
            binding.spinnerNavApp.setSelection(idx)
            val currentMusic = settings.defaultMusicApp.first()
            val mIdx = musicOptions.indexOfFirst { it.second == currentMusic }.coerceAtLeast(0)
            binding.spinnerMusicApp.setSelection(mIdx)
            binding.switchTts.isChecked = settings.ttsEnabled.first()
            val voice = settings.ttsVoice.first()
            val vIdx = voiceOptions.indexOfFirst { it.second == voice }.coerceAtLeast(0)
            binding.spinnerTtsVoice.setSelection(vIdx)
        }

        // Card Trợ lý
        refreshAssistantCard()
        binding.btnAssistantPermanent.setOnClickListener {
            if (AssistantRoleHelper.isAssistantDefault(requireContext())) {
                AssistantRoleHelper.openVoiceInputSettings(requireContext())
            } else {
                requestAssistantRole()
            }
        }

        // TTS Manager
        ttsManager = TtsManager(requireContext())
        viewLifecycleOwner.lifecycleScope.launch {
            val voice = settings.ttsVoice.first()
            ttsManager?.init(voice) { _ -> updateTtsStatus() }
        }

        // Spinner Nav App
        binding.spinnerNavApp.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            var first = true
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (first) { first = false; return }
                lifecycleScope.launch { settings.setDefaultNavApp(navOptions[pos].second) }
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }

        // Spinner Music/Video App (YouTube / MVtube)
        binding.spinnerMusicApp.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            var first = true
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (first) { first = false; return }
                lifecycleScope.launch { settings.setDefaultMusicApp(musicOptions[pos].second) }
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }

        // Spinner TTS Voice
        binding.spinnerTtsVoice.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            var first = true
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (first) { first = false; return }
                val chosen = voiceOptions[pos].second
                lifecycleScope.launch { settings.setTtsVoice(chosen) }
                ttsManager?.applyVoice(chosen)
                updateTtsStatus()
                ttsManager?.speak(getString(R.string.tts_test_sentence))
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }

        // Switch TTS
        binding.switchTts.setOnCheckedChangeListener { _, checked ->
            lifecycleScope.launch { settings.setTtsEnabled(checked) }
        }

        // Nút TTS Test
        binding.btnTtsTest.setOnClickListener {
            val mgr = ttsManager
            if (mgr == null || !mgr.isReady()) {
                Toast.makeText(requireContext(), getString(R.string.settings_tts_status_missing), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            mgr.speak(getString(R.string.tts_test_sentence))
        }

        // Nút TTS Install
        binding.btnTtsInstall.setOnClickListener {
            try {
                startActivity(ttsManager?.openInstallVoiceIntent() ?: ttsManager!!.openTtsSettingsIntent())
            } catch (e: Exception) {
                try { startActivity(ttsManager!!.openTtsSettingsIntent()) } catch (_: Exception) {
                    Toast.makeText(requireContext(), e.message, Toast.LENGTH_SHORT).show()
                }
            }
        }

        // Nút test YouTube
        binding.btnTestYoutube.setOnClickListener {
            val r = AppLauncher(requireContext()).launch("youtube")
            Toast.makeText(requireContext(), if (r is com.lifepro.smartvoice.action.ActionResult.Success) "Đã mở YouTube" else "Chưa cài YouTube", Toast.LENGTH_SHORT).show()
        }

        // Nút test Maps
        binding.btnTestMaps.setOnClickListener {
            val r = NavigationManager(requireContext()).navigate("Hồ Gươm", null)
            Toast.makeText(requireContext(), r.toString(), Toast.LENGTH_SHORT).show()
        }

        // V3.0.5: kiểm tra cập nhật OTA thủ công qua GitHub Releases
        binding.btnCheckUpdate.setOnClickListener {
            Toast.makeText(requireContext(), "Đang kiểm tra bản mới...", Toast.LENGTH_SHORT).show()
            com.lifepro.smartvoice.telemetry.AppUpdater.check(requireContext(), force = true) { msg ->
                context?.let { ctx -> Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show() }
            }
        }

        // V3.0.4: mở nhanh Cài đặt Hỗ trợ tiếp cận (Accessibility)
        binding.btnOpenAccessibility.setOnClickListener {
            try {
                startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Không mở được Hỗ trợ tiếp cận: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }

        // V2.6.6: màn thử link Vietmap / Gofa
        binding.btnTestNavApps.setOnClickListener {
            try {
                startActivity(Intent(requireContext(), NavAppTestActivity::class.java))
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Lỗi: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }

        // Nút Debug Telemetry
        binding.btnDebugTelemetry.setOnClickListener {
            try {
                startActivity(Intent(requireContext(), TelemetryDebugActivity::class.java))
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Lỗi: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }

        // Danh mục địa điểm
        renderPlaceCategories(settings)
        binding.btnPlaceReset.setOnClickListener {
            lifecycleScope.launch {
                PlaceCategories.resetToDefaults()
                settings.setPlaceCategoriesJson(null)
                renderPlaceCategories(settings)
                Toast.makeText(requireContext(), "Đã khôi phục mặc định", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun renderPlaceCategories(settings: SmartVoiceSettings) {
        val container = binding.placeCategoriesContainer
        container.removeAllViews()
        for (cat in PlaceCategories.all) {
            val row = layoutInflater.inflate(android.R.layout.simple_list_item_2, container, false)
            val title = row.findViewById<TextView>(android.R.id.text1)
            val subtitle = row.findViewById<TextView>(android.R.id.text2)
            title.text = "${cat.query} (${cat.id})"
            title.textSize = 13f
            subtitle.text = cat.keywords.joinToString(", ")
            subtitle.textSize = 11f
            row.setOnClickListener { showEditPlaceCategoryDialog(cat, settings) }
            container.addView(row)
            val divider = View(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
                setBackgroundColor(0xFFE0E0E0.toInt())
            }
            container.addView(divider)
        }
    }

    private fun showEditPlaceCategoryDialog(cat: PlaceCategories.PlaceCategory, settings: SmartVoiceSettings) {
        val input = EditText(requireContext()).apply {
            setText(cat.keywords.joinToString(", "))
            hint = "Từ khóa, cách nhau bằng dấu phẩy (không dấu, chữ thường)"
        }
        val accInput = EditText(requireContext()).apply {
            setText(cat.keywordsAccented.joinToString(", "))
            hint = "Từ khóa có dấu (nếu có), cách nhau bằng dấu phẩy"
        }
        val queryInput = EditText(requireContext()).apply {
            setText(cat.query)
            hint = "Tên hiển thị / gửi sang bản đồ (có dấu)"
        }
        val layout = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 16, 32, 0)
            addView(TextView(context).apply { text = "Tên hiển thị"; textSize = 12f })
            addView(queryInput)
            addView(TextView(context).apply { text = "Từ khóa (không dấu)"; textSize = 12f })
            addView(input)
            addView(TextView(context).apply { text = "Từ khóa có dấu"; textSize = 12f })
            addView(accInput)
        }
        AlertDialog.Builder(requireContext())
            .setTitle("Sửa: ${cat.id}")
            .setView(layout)
            .setPositiveButton("Lưu") { _, _ ->
                val newQuery = queryInput.text.toString().trim().ifEmpty { cat.query }
                val newKws = input.text.toString().split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }
                val newKwsAcc = accInput.text.toString().split(",").map { it.trim() }.filter { it.isNotEmpty() }
                if (newKws.isEmpty() && newKwsAcc.isEmpty()) {
                    Toast.makeText(requireContext(), "Phải có ít nhất một từ khóa", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val updated = PlaceCategories.PlaceCategory(cat.id, newQuery, newKws, newKwsAcc)
                PlaceCategories.setAll(PlaceCategories.all.map { if (it.id == cat.id) updated else it })
                lifecycleScope.launch {
                    settings.setPlaceCategoriesJson(PlaceCategories.toJson())
                    renderPlaceCategories(settings)
                }
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun refreshAssistantCard() {
        val b = _binding ?: return
        val isDefault = try { AssistantRoleHelper.isAssistantDefault(requireContext()) } catch (_: Exception) { false }
        b.cardAssistantPermanent.visibility = View.VISIBLE
        try {
            val desc = if (isDefault) getString(R.string.assistant_permanent_desc_default)
            else getString(R.string.assistant_permanent_desc_not_default)
            b.tvAssistantPermanentDesc.text = desc
            b.tvAssistantPermanentStatus.text = if (isDefault) getString(R.string.assistant_status_default)
            else getString(R.string.assistant_status_not_default)
            b.tvAssistantPermanentStatus.setTextColor(
                if (isDefault) 0xFF2E7D32.toInt() else 0xFFC62828.toInt()
            )
            b.btnAssistantPermanent.text = if (isDefault) getString(R.string.btn_assistant_open_settings)
            else getString(R.string.btn_assistant_set_default)
        } catch (_: Exception) {}
    }

    private fun requestAssistantRole() {
        val act = activity ?: return
        AssistantRoleHelper.requestRole(act, roleLauncher)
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
            b.btnTtsInstall.visibility = View.GONE
        }
    }

    override fun onResume() {
        super.onResume()
        viewLifecycleOwner.lifecycleScope.launch {
            val voice = SmartVoiceSettings(requireContext()).ttsVoice.first()
            ttsManager?.applyVoice(voice)
            updateTtsStatus()
            refreshAssistantCard()
        }
    }

    override fun onDestroyView() {
        ttsManager?.shutdown()
        ttsManager = null
        super.onDestroyView()
        _binding = null
    }
}
