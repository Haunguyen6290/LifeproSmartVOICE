package com.lifepro.smartvoice

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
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
import com.lifepro.smartvoice.assistant.VoiceTriggerService
import com.lifepro.smartvoice.databinding.FragmentSettingsBinding
import com.lifepro.smartvoice.places.PlaceCategories
import com.lifepro.smartvoice.settings.SmartVoiceSettings
import com.lifepro.smartvoice.tts.TtsManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private val navOptions = listOf("Google Maps" to "googleMaps", "Vietmap Live" to "vietmapLive", "GOFA" to "gofa")
    private val voiceOptions = listOf("Nữ (ấm, mặc định)" to "female", "Nam" to "male")
    private var ttsManager: TtsManager? = null

    /** Launcher cho hộp thoại Role 1 chạm — phải dùng startActivityForResult thì dialog mới hiện. */
    private val roleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        refreshAssistantCard()
        if (res.resultCode != android.app.Activity.RESULT_OK) {
            val stillNotDefault = try { !AssistantRoleHelper.isAssistantDefault(requireContext()) } catch (_: Exception) { true }
            if (stillNotDefault) {
                try { com.lifepro.smartvoice.assistant.TriggerSignals.record("AssistantRole", "Role khong hien dialog (" + res.resultCode + ") -> mo Cai dat") } catch (_: Exception) {}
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
        val navAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, navOptions.map { it.first })
        binding.spinnerNavApp.adapter = navAdapter
        val voiceAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, voiceOptions.map { it.first })
        binding.spinnerTtsVoice.adapter = voiceAdapter

        viewLifecycleOwner.lifecycleScope.launch {
            val current = settings.defaultNavApp.first()
            val idx = navOptions.indexOfFirst { it.second == current }.coerceAtLeast(0)
            binding.spinnerNavApp.setSelection(idx)
            binding.switchTts.isChecked = settings.ttsEnabled.first()
            val voice = settings.ttsVoice.first()
            val vIdx = voiceOptions.indexOfFirst { it.second == voice }.coerceAtLeast(0)
            binding.spinnerTtsVoice.setSelection(vIdx)
            binding.switchFloating.isChecked = settings.floatingEnabled.first()
            binding.switchTucsonNull.isChecked = settings.nullIntentVoiceEnabled.first()
            refreshFloatingPermissionHint()
        }

        binding.switchTucsonNull.setOnCheckedChangeListener { _, checked ->
            lifecycleScope.launch { settings.setNullIntentVoiceEnabled(checked) }
        }

        binding.switchFloating.setOnCheckedChangeListener { _, checked ->
            lifecycleScope.launch {
                settings.setFloatingEnabled(checked)
                VoiceTriggerService.refreshBubble(requireContext())
                refreshFloatingPermissionHint()
            }
        }
        binding.btnFloatingPermission.setOnClickListener { openOverlayPermission() }

        refreshWritePermissionHint()
        binding.btnWritePermission.setOnClickListener { openWriteSettingsPermission() }

        refreshAssistantCard()
        binding.btnAssistantSetDefault.setOnClickListener { requestAssistantRole() }
        binding.btnAssistantDismiss.setOnClickListener {
            lifecycleScope.launch {
                SmartVoiceSettings(requireContext()).setAssistantBannerDismissed(true)
                refreshAssistantCard()
            }
        }
        binding.btnAssistantPermanent.setOnClickListener {
            if (AssistantRoleHelper.isAssistantDefault(requireContext())) {
                // Đã là mặc định -> mở Cài đặt để test chuyển sang app khác (xuôi ngược)
                AssistantRoleHelper.openVoiceInputSettings(requireContext())
            } else {
                requestAssistantRole()
            }
        }
        // Học phím vô-lăng + Accessibility — J2 tự học ngầm, giữ nút thủ công để tương thích
        refreshLearnCard()
        binding.btnLearnStart.setOnClickListener {
            val c = context ?: return@setOnClickListener
            com.lifepro.smartvoice.assistant.LearnedTriggers.setLearning(c, true)
            com.lifepro.smartvoice.assistant.LearnedTriggers.cancelLearning()
            Toast.makeText(c, "Đang học — hãy bấm phím vô-lăng 3 lần, mỗi lần cách ~1s", Toast.LENGTH_LONG).show()
            refreshLearnCard()
        }
        binding.btnLearnCancel.setOnClickListener {
            val c = context ?: return@setOnClickListener
            com.lifepro.smartvoice.assistant.LearnedTriggers.setLearning(c, false)
            com.lifepro.smartvoice.assistant.LearnedTriggers.cancelLearning()
            Toast.makeText(c, "Đã huỷ học", Toast.LENGTH_SHORT).show()
            refreshLearnCard()
        }
        binding.btnLearnClear.setOnClickListener {
            val c = context ?: return@setOnClickListener
            androidx.appcompat.app.AlertDialog.Builder(c)
                .setTitle("Xoá tất cả mẫu đã học?")
                .setPositiveButton("Xoá") { _, _ ->
                    com.lifepro.smartvoice.assistant.LearnedTriggers.clear(c)
                    Toast.makeText(c, "Đã xoá", Toast.LENGTH_SHORT).show()
                    refreshLearnCard()
                }
                .setNegativeButton("Giữ", null).show()
        }
        binding.btnExportTrace?.let { btn ->
            btn.setOnClickListener {
                val c = context ?: return@setOnClickListener
                val f = try { com.lifepro.smartvoice.assistant.TriggerTrace.exportFile(c) } catch (_: Exception) { null }
                if (f == null) { Toast.makeText(c, "Chưa có vết nào", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                try {
                    val uri = androidx.core.content.FileProvider.getUriForFile(c, "${c.packageName}.fileprovider", f)
                    val it = android.content.Intent(android.content.Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(android.content.Intent.EXTRA_STREAM, uri); addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    startActivity(android.content.Intent.createChooser(it, "Chia sẻ vết qua Zalo/Email"))
                } catch (e: Exception) { Toast.makeText(c, e.message, Toast.LENGTH_LONG).show() }
            }
        }
        binding.btnOpenA11y.setOnClickListener { openA11ySettings() }

        // Nút debug nhanh: mở màn chọn trợ lý (không qua Role dialog) — chỉ để test xuôi ngược
        // bấm là phải thấy gì đó, không bao giờ đứng im

        ttsManager = TtsManager(requireContext())
        viewLifecycleOwner.lifecycleScope.launch {
            val voice = settings.ttsVoice.first()
            ttsManager?.init(voice) { _ -> updateTtsStatus() }
        }

        binding.spinnerNavApp.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            var first = true
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (first) { first = false; return }
                lifecycleScope.launch { settings.setDefaultNavApp(navOptions[pos].second) }
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }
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
        binding.switchTts.setOnCheckedChangeListener { _, checked ->
            lifecycleScope.launch { settings.setTtsEnabled(checked) }
        }
        binding.btnTtsTest.setOnClickListener {
            val mgr = ttsManager
            if (mgr == null || !mgr.isReady()) {
                Toast.makeText(requireContext(), getString(R.string.settings_tts_status_missing), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            mgr.speak(getString(R.string.tts_test_sentence))
        }
        binding.btnTtsInstall.setOnClickListener {
            try {
                startActivity(ttsManager?.openInstallVoiceIntent() ?: ttsManager!!.openTtsSettingsIntent())
            } catch (e: Exception) {
                try { startActivity(ttsManager!!.openTtsSettingsIntent()) } catch (_: Exception) {
                    Toast.makeText(requireContext(), e.message, Toast.LENGTH_SHORT).show()
                }
            }
        }
        binding.btnTestYoutube.setOnClickListener {
            val r = AppLauncher(requireContext()).launch("youtube")
            Toast.makeText(requireContext(), if (r is com.lifepro.smartvoice.action.ActionResult.Success) "Đã mở YouTube" else "Chưa cài YouTube", Toast.LENGTH_SHORT).show()
        }
        binding.btnTestMaps.setOnClickListener {
            val r = NavigationManager(requireContext()).navigate("Hồ Gươm", null)
            Toast.makeText(requireContext(), r.toString(), Toast.LENGTH_SHORT).show()
        }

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

    private fun refreshFloatingPermissionHint() {
        val b = _binding ?: return
        val hasPermission = try { Settings.canDrawOverlays(requireContext()) } catch (_: Exception) { false }
        val needsHint = b.switchFloating.isChecked && !hasPermission
        b.tvFloatingPermissionHint.visibility = if (needsHint) View.VISIBLE else View.GONE
        b.btnFloatingPermission.visibility = if (needsHint) View.VISIBLE else View.GONE
    }

    private fun refreshWritePermissionHint() {
        val b = _binding ?: return
        val hasPermission = try { Settings.System.canWrite(requireContext()) } catch (_: Exception) { false }
        if (hasPermission) {
            b.tvWritePermissionHint.text = getString(R.string.settings_write_permission_ok)
            b.tvWritePermissionHint.setTextColor(0xFF2E7D32.toInt())
            b.btnWritePermission.visibility = View.GONE
        } else {
            b.tvWritePermissionHint.text = getString(R.string.settings_write_permission_hint)
            b.tvWritePermissionHint.setTextColor(0xFFC62828.toInt())
            b.btnWritePermission.visibility = View.VISIBLE
        }
    }

    private fun refreshAssistantCard() {
        val b = _binding ?: return
        // Box A dung duoc phim cung ngay ca khi chua la mac dinh (overlay), Box B bat buoc
        // phai la tro ly mac dinh moi bam duoc -> mo lai 1 card thuong truc de chon.
        // Card banner (cardAssistant) van an khi da bam "De sau" hoac da la mac dinh.
        val isDefault = try { AssistantRoleHelper.isAssistantDefault(requireContext()) } catch (_: Exception) { false }
        if (isDefault) {
            b.cardAssistant.visibility = View.GONE
        } else {
            // Hien banner neu chua bam "De sau" — dung DataStore flag nhu cu
            lifecycleScope.launch {
                val dismissed = try { SmartVoiceSettings(requireContext()).assistantBannerDismissed.first() } catch (_: Exception) { false }
                if (dismissed) b.cardAssistant.visibility = View.GONE
                else b.cardAssistant.visibility = View.VISIBLE
            }
        }
        // Card thuong truc luon hien — de Box B chon lai, Box A test xuoi nguoc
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

    private fun openOverlayPermission() {
        val pkg = requireContext().packageName
        val isAuto = try { requireContext().packageManager.hasSystemFeature("android.hardware.type.automotive") } catch (_: Exception) { false }
        // Box Automotive: ACTION_MANAGE_OVERLAY_PERMISSION du mo duoc nhung BO QUA Uri -> ra danh sach chung.
        // Nen tren o to phai mo thang Activity con hoac trang chi tiet app, dung mo chuan truoc.
        val tries = mutableListOf<Intent>()
        if (isAuto) {
            tries += Intent().apply {
                setClassName("com.android.settings", "com.android.settings.Settings\$AppDrawOverlaySettingsActivity")
                data = Uri.parse("package:$pkg")
                putExtra(Intent.EXTRA_PACKAGE_NAME, pkg); putExtra("package", pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            tries += Intent().apply {
                setClassName("com.android.settings", "com.android.settings.Settings\$ManagedOverlaySettingsActivity")
                data = Uri.parse("package:$pkg")
                putExtra(Intent.EXTRA_PACKAGE_NAME, pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            // Trang chi tiet app co dong "Hien thi tren ung dung khac" — vao thang cho nay la chuan tren o to
            tries += Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
            tries += Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$pkg"))
        } else {
            tries += Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$pkg"))
            tries += Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
        }
        for (intent in tries) {
            try {
                startActivity(intent)
                try { com.lifepro.smartvoice.assistant.TriggerSignals.record("Cấp quyền overlay", "mở: ${intent.action ?: intent.component} pkg=$pkg") } catch (_: Exception) {}
                return
            } catch (_: Exception) {}
        }
        try { startActivity(Intent(Settings.ACTION_SETTINGS)); return } catch (_: Exception) {}
        Toast.makeText(requireContext(), "Không mở được màn cấp quyền trên thiết bị này", Toast.LENGTH_LONG).show()
    }

    private fun openWriteSettingsPermission() {
        val pkg = requireContext().packageName
        try {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$pkg"))
            startActivity(intent)
            return
        } catch (_: Exception) {}
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
            startActivity(intent)
            return
        } catch (_: Exception) {}
        try {
            startActivity(Intent(Settings.ACTION_SETTINGS))
            return
        } catch (_: Exception) {}
        Toast.makeText(requireContext(), "Không mở được màn cấp quyền trên thiết bị này", Toast.LENGTH_LONG).show()
    }

    private fun refreshLearnCard() {
        val ctx = context ?: return
        val b = _binding ?: return
        val entries = com.lifepro.smartvoice.assistant.LearnedTriggers.all(ctx)
        val isLearning = com.lifepro.smartvoice.assistant.LearnedTriggers.isLearning(ctx)
        b.tvLearnStatus.visibility = if (isLearning) View.VISIBLE else View.GONE
        if (isLearning) b.tvLearnStatus.text = "Đang học — hãy bấm phím vô-lăng 3 lần, mỗi lần cách 1s…"
        b.btnLearnStart.visibility = if (isLearning) View.GONE else View.VISIBLE
        b.btnLearnCancel.visibility = if (isLearning) View.VISIBLE else View.GONE
        if (entries.isEmpty()) {
            b.learnedContainer.visibility = View.GONE
        } else {
            b.learnedContainer.visibility = View.VISIBLE
            b.learnedContainer.removeAllViews()
            for (e in entries) {
                val row = layoutInflater.inflate(android.R.layout.simple_list_item_2, b.learnedContainer, false)
                row.findViewById<TextView>(android.R.id.text1).apply {
                    text = "${e.label}"; textSize = 13f; setTextColor(0xFF1A237E.toInt())
                }
                row.findViewById<TextView>(android.R.id.text2).apply {
                    text = "a=${e.action} c=${e.category} ${if (e.broadcastAction.isNotEmpty()) "bcast=${e.broadcastAction}" else ""} key=${if (e.keyCode==-1) "-" else e.keyCode} hit=${e.hitCount}"
                    textSize = 11f
                }
                row.setOnClickListener {
                    androidx.appcompat.app.AlertDialog.Builder(requireContext())
                        .setTitle("Xoá mẫu này?")
                        .setMessage("${e.label}\na=${e.action} c=${e.category}")
                        .setPositiveButton("Xoá") { _, _ ->
                            com.lifepro.smartvoice.assistant.LearnedTriggers.remove(ctx, e.id)
                            refreshLearnCard()
                        }
                        .setNegativeButton("Giữ", null).show()
                }
                b.learnedContainer.addView(row)
            }
        }
    }

    private fun openA11ySettings() {
        try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (_: Exception) {
            Toast.makeText(requireContext(), "Không mở được Cài đặt Accessibility", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        viewLifecycleOwner.lifecycleScope.launch {
            val voice = SmartVoiceSettings(requireContext()).ttsVoice.first()
            ttsManager?.applyVoice(voice)
            updateTtsStatus()
            refreshFloatingPermissionHint()
            refreshWritePermissionHint()
            refreshAssistantCard()
            refreshLearnCard()
            VoiceTriggerService.refreshBubble(requireContext())
        }
    }

    override fun onDestroyView() {
        ttsManager?.shutdown()
        ttsManager = null
        super.onDestroyView()
        _binding = null
    }
}
