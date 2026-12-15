package com.lifepro.smartvoice

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.lifepro.smartvoice.action.AppLauncher
import com.lifepro.smartvoice.action.NavigationManager
import com.lifepro.smartvoice.assistant.AssistantRoleHelper
import com.lifepro.smartvoice.assistant.TriggerSignals
import com.lifepro.smartvoice.databinding.FragmentDiagnosticsBinding
import com.lifepro.smartvoice.diagnostics.CommandLogger
import com.lifepro.smartvoice.diagnostics.DiagnosticsManager
import com.lifepro.smartvoice.diagnostics.VoiceTiming
import com.lifepro.smartvoice.settings.SmartVoiceSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class DiagnosticsFragment : Fragment() {

    private var _binding: FragmentDiagnosticsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDiagnosticsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val dm = DiagnosticsManager(requireContext())
        val logger = CommandLogger(requireContext())

        fun refreshBuildBadge() {
            try {
                val b = com.lifepro.smartvoice.BuildConfig.VERSION_NAME
                binding.tvBuildBadge.text = "BẢN: $b  —  chạm để xem chi tiết"
            } catch (_: Exception) {}
        }
        fun refresh() {
            refreshBuildBadge()
            val s = dm.check()
            val isAssistantDefault = AssistantRoleHelper.isAssistantDefault(requireContext())
            val assistantValue = if (isAssistantDefault) "Lifepro SmartVOICE" else "Chưa chọn (sẽ ra Gemini)"
            val buildTag = com.lifepro.smartvoice.BuildConfig.VERSION_NAME
                val rawDebug = "BUILD=" + buildTag + " | " + try { AssistantRoleHelper.debugRaw(requireContext()) } catch (e: Exception) { "debug err: ${e.message}" }
            viewLifecycleOwner.lifecycleScope.launch {
                if (!isAdded || _binding == null) return@launch
                val ctx = context ?: return@launch
                val voicePref = try { SmartVoiceSettings(ctx).ttsVoice.first() } catch (_: Exception) { "female" }
                val label = if (voicePref == "female") "Nữ (vi-VN)" else "Nam (vi-VN)"
                val items = listOf(
                    getString(R.string.diag_assistant) to assistantValue,
                    getString(R.string.diag_session) to if (s.sessionReady) getString(R.string.diag_ready) else getString(R.string.diag_error),
                    getString(R.string.diag_mic) to if (s.micAvailable) getString(R.string.diag_ok) else getString(R.string.diag_error),
                    getString(R.string.diag_speech) to if (s.speechAvailable) getString(R.string.diag_ok) else getString(R.string.diag_error),
                    getString(R.string.diag_network) to if (s.networkOnline) "ONLINE" else "OFFLINE",
                    getString(R.string.diag_maps) to if (s.mapsInstalled) getString(R.string.diag_installed) else getString(R.string.diag_not_installed),
                    getString(R.string.diag_vietmap) to if (s.vietmapInstalled) getString(R.string.diag_installed) else getString(R.string.diag_not_installed),
                    getString(R.string.diag_gofa) to if (s.gofaInstalled) getString(R.string.diag_installed) else getString(R.string.diag_not_installed),
                    getString(R.string.diag_youtube) to if (s.youtubeInstalled) getString(R.string.diag_installed) else getString(R.string.diag_not_installed),
                    getString(R.string.diag_location) to if (s.locationAvailable) getString(R.string.diag_yes) else getString(R.string.diag_no),
                    getString(R.string.diag_ai) to if (s.aiReady) getString(R.string.diag_ready) else getString(R.string.diag_error),
                    getString(R.string.diag_tts) to "$label - OK",
                )
                if (_binding == null || !isAdded) return@launch
                val safeCtx = context ?: return@launch
                binding.rvDiagnostics.layoutManager = LinearLayoutManager(safeCtx)
                binding.rvDiagnostics.adapter = DiagAdapter(items)
                binding.tvLogPreview.text = logger.exportText().ifEmpty { getString(R.string.diag_log_empty) }
                try { binding.tvAssistantRaw.text = rawDebug } catch (_: Exception) {}
            }
        }

        fun refreshTriggerLog() {
            // Gop ca RAM (cung process) va file (khac process: Service/Session) de khong trang
            val mem = TriggerSignals.recent()
            val fileLines = try { TriggerSignals.readFileLines() } catch (_: Exception) { emptyList() }
            val merged = mutableListOf<String>()
            if (mem.isNotEmpty()) merged += mem.map { TriggerSignals.format(it) }
            // Them dong tu file ma chua co trong RAM (tranh trung)
            val memSet = mem.map { it.detail }.toSet()
            for (l in fileLines) {
                val detail = l.substringAfter(": ", l)
                if (detail !in memSet) merged += l
            }
            // Giu thu tu moi nhat len dau
            val entries = merged.take(20)
            binding.tvTriggerSignals.text = if (entries.isEmpty()) {
                getString(R.string.diag_trigger_empty)
            } else {
                entries.joinToString("\n") { it }
            }
        }

        fun refreshTiming() {
            val vt = VoiceTiming
            val b = _binding ?: return
            b.tvVoiceTiming.text = vt.summaryLine()
            if (vt.lastTotalMs > 0) {
                b.timingDetailRow.visibility = View.VISIBLE
                b.tvTimingListen.text = "Nghe\n${vt.lastListenMs}ms"
                b.tvTimingUnderstand.text = "Hiểu\n${vt.lastUnderstandMs}ms\n${vt.lastEngine}"
                b.tvTimingAction.text = "Làm\n${vt.lastActionMs}ms"
                val total = vt.lastTotalMs
                val color = when {
                    total <= 2500 -> 0xFF2E7D32.toInt()
                    total <= 4000 -> 0xFFF57F17.toInt()
                    else -> 0xFFC62828.toInt()
                }
                b.tvVoiceTimingTotal.text = "Tổng dứt lời → mở: ${total}ms" + when {
                    total <= 2500 -> "  – Đạt"
                    total <= 4000 -> "  – Chấp nhận"
                    else -> "  – Chậm"
                }
                b.tvVoiceTimingTotal.setTextColor(color)
            } else {
                b.timingDetailRow.visibility = View.GONE
                b.tvVoiceTimingTotal.text = ""
            }
        }

        refresh()
        refreshTriggerLog()
        refreshTiming()

        viewLifecycleOwner.lifecycleScope.launch {
            while (true) {
                delay(1000)
                if (!isAdded || _binding == null) break
                refreshTiming()
                refreshTriggerLog()
            }
        }
        binding.btnClearTriggers.setOnClickListener { TriggerSignals.clear(); refreshTriggerLog() }
        binding.btnTestMic.setOnClickListener { Toast.makeText(requireContext(), "Kiểm tra quyền micro trong Cài đặt hệ thống", Toast.LENGTH_SHORT).show(); refresh() }
        binding.btnTestSpeech.setOnClickListener { Toast.makeText(requireContext(), if (dm.check().speechAvailable) "STT sẵn sàng" else "STT chưa sẵn sàng", Toast.LENGTH_SHORT).show() }
        binding.btnTestYoutube2.setOnClickListener {
            val r = AppLauncher(requireContext()).launch("youtube")
            Toast.makeText(requireContext(), r.toString(), Toast.LENGTH_SHORT).show()
        }
        binding.btnTestMaps2.setOnClickListener {
            val r = NavigationManager(requireContext()).navigate("Hồ Gươm", null)
            Toast.makeText(requireContext(), r.toString(), Toast.LENGTH_SHORT).show()
        }
        binding.btnTestNav.setOnClickListener {
            val r = NavigationManager(requireContext()).navigate("Sân bay Nội Bài", "vietmapLive")
            Toast.makeText(requireContext(), r.toString(), Toast.LENGTH_SHORT).show()
        }
        binding.btnTestAssistant.setOnClickListener { startActivity(Intent(requireContext(), DebugVoiceActivity::class.java)) }
        binding.btnTestNavApps.setOnClickListener {
            try { startActivity(Intent(requireContext(), NavAppTestActivity::class.java)) }
            catch (e: Exception) { Toast.makeText(requireContext(), "Lỗi: ${e.message}", Toast.LENGTH_SHORT).show() }
        }
        binding.btnDebugTelemetry.setOnClickListener {
            try { startActivity(Intent(requireContext(), TelemetryDebugActivity::class.java)) }
            catch (e: Exception) { Toast.makeText(requireContext(), "Lỗi: ${e.message}", Toast.LENGTH_SHORT).show() }
        }
        binding.btnExportLog.setOnClickListener {
            try {
                val file = logger.logFile()
                if (!file.exists()) { Toast.makeText(requireContext(), getString(R.string.diag_log_empty), Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.fileprovider", file)
                val intent = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                startActivity(Intent.createChooser(intent, "Xuất log"))
            } catch (e: Exception) { Toast.makeText(requireContext(), e.message, Toast.LENGTH_SHORT).show() }
        }
    }

    override fun onResume() {
        super.onResume()
        _binding?.let { b ->
            b.tvVoiceTiming.text = VoiceTiming.summaryLine()
            if (VoiceTiming.lastTotalMs > 0) {
                b.timingDetailRow.visibility = View.VISIBLE
                b.tvTimingListen.text = "Nghe\n${VoiceTiming.lastListenMs}ms"
                b.tvTimingUnderstand.text = "Hiểu\n${VoiceTiming.lastUnderstandMs}ms\n${VoiceTiming.lastEngine}"
                b.tvTimingAction.text = "Làm\n${VoiceTiming.lastActionMs}ms"
                b.tvVoiceTimingTotal.text = "Tổng dứt lời → mở: ${VoiceTiming.lastTotalMs}ms"
            }
        }
        try { _binding?.tvAssistantRaw?.text = AssistantRoleHelper.debugRaw(requireContext()) } catch (_: Exception) {}
        // Doc lai tu ca file (cross-process) de khong trang
        run {
            val mem = TriggerSignals.recent()
            val fileLines = try { TriggerSignals.readFileLines() } catch (_: Exception) { emptyList() }
            val merged = mutableListOf<String>()
            if (mem.isNotEmpty()) merged += mem.map { TriggerSignals.format(it) }
            val memSet = mem.map { it.detail }.toSet()
            for (l in fileLines) { val d = l.substringAfter(": ", l); if (d !in memSet) merged += l }
            val entries = merged.take(20)
            _binding?.tvTriggerSignals?.text = if (entries.isEmpty()) getString(R.string.diag_trigger_empty) else entries.joinToString("\n")
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val dm = DiagnosticsManager(requireContext())
            val s = dm.check()
            val isAssistantDefault = AssistantRoleHelper.isAssistantDefault(requireContext())
            val assistantValue = if (isAssistantDefault) "Lifepro SmartVOICE" else "Chưa chọn (sẽ ra Gemini)"
            if (_binding == null || !isAdded) return@launch
            val ctx = context ?: return@launch
            val voicePref = try { SmartVoiceSettings(ctx).ttsVoice.first() } catch (_: Exception) { "female" }
            val label = if (voicePref == "female") "Nữ (vi-VN)" else "Nam (vi-VN)"
            val items = listOf(
                getString(R.string.diag_assistant) to assistantValue,
                getString(R.string.diag_session) to if (s.sessionReady) getString(R.string.diag_ready) else getString(R.string.diag_error),
                getString(R.string.diag_mic) to if (s.micAvailable) getString(R.string.diag_ok) else getString(R.string.diag_error),
                getString(R.string.diag_speech) to if (s.speechAvailable) getString(R.string.diag_ok) else getString(R.string.diag_error),
                getString(R.string.diag_network) to if (s.networkOnline) "ONLINE" else "OFFLINE",
                getString(R.string.diag_maps) to if (s.mapsInstalled) getString(R.string.diag_installed) else getString(R.string.diag_not_installed),
                getString(R.string.diag_vietmap) to if (s.vietmapInstalled) getString(R.string.diag_installed) else getString(R.string.diag_not_installed),
                getString(R.string.diag_gofa) to if (s.gofaInstalled) getString(R.string.diag_installed) else getString(R.string.diag_not_installed),
                getString(R.string.diag_youtube) to if (s.youtubeInstalled) getString(R.string.diag_installed) else getString(R.string.diag_not_installed),
                getString(R.string.diag_location) to if (s.locationAvailable) getString(R.string.diag_yes) else getString(R.string.diag_no),
                getString(R.string.diag_ai) to if (s.aiReady) getString(R.string.diag_ready) else getString(R.string.diag_error),
                getString(R.string.diag_tts) to "$label - OK",
            )
            val safeCtx = context ?: return@launch
            _binding?.rvDiagnostics?.adapter = DiagAdapter(items)
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}

