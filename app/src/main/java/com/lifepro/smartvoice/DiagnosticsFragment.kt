package com.lifepro.smartvoice

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.lifepro.smartvoice.action.AppLauncher
import com.lifepro.smartvoice.action.NavigationManager
import com.lifepro.smartvoice.databinding.FragmentDiagnosticsBinding
import com.lifepro.smartvoice.diagnostics.CommandLogger
import com.lifepro.smartvoice.diagnostics.DiagnosticsManager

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

        fun refresh() {
            val s = dm.check()
            val items = listOf(
                "Assistant hoạt động" to if (s.assistantActive) "CÓ" else "KHÔNG",
                "Phiên giọng nói" to if (s.sessionReady) "SẴN SÀNG" else "LỖI",
                "Micro" to if (s.micAvailable) "OK" else "LỖI",
                "Nhận diện giọng nói" to if (s.speechAvailable) "OK" else "LỖI",
                "Mạng" to if (s.networkOnline) "ONLINE" else "OFFLINE",
                "Google Maps" to if (s.mapsInstalled) "ĐÃ CÀI" else "CHƯA CÀI",
                "Vietmap Live" to if (s.vietmapInstalled) "ĐÃ CÀI" else "CHƯA CÀI",
                "GOFA" to if (s.gofaInstalled) "ĐÃ CÀI" else "CHƯA CÀI",
                "YouTube" to if (s.youtubeInstalled) "ĐÃ CÀI" else "CHƯA CÀI",
                "Vị trí" to if (s.locationAvailable) "CÓ" else "KHÔNG",
                "AI (Gemini)" to if (s.aiReady) "SẴN SÀNG" else "LỖI",
            )
            binding.rvDiagnostics.layoutManager = LinearLayoutManager(requireContext())
            binding.rvDiagnostics.adapter = DiagAdapter(items)
            binding.tvLogPreview.text = logger.exportText().ifEmpty { "Chưa có log" }
        }

        refresh()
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
        binding.btnTestAssistant.setOnClickListener { Toast.makeText(requireContext(), "Bấm nút Voice trên vô-lăng để thử Assistant", Toast.LENGTH_LONG).show() }
        binding.btnExportLog.setOnClickListener {
            try {
                val file = logger.logFile()
                if (!file.exists()) { Toast.makeText(requireContext(), "Chưa có log", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.fileprovider", file)
                val intent = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                startActivity(Intent.createChooser(intent, "Xuất log"))
            } catch (e: Exception) { Toast.makeText(requireContext(), e.message, Toast.LENGTH_SHORT).show() }
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
