package com.lifepro.smartvoice

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.lifepro.smartvoice.action.AppLauncher
import com.lifepro.smartvoice.action.NavigationManager
import com.lifepro.smartvoice.databinding.FragmentSettingsBinding
import com.lifepro.smartvoice.settings.SmartVoiceSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private val navOptions = listOf("Google Maps" to "googleMaps", "Vietmap Live" to "vietmapLive", "GOFA" to "gofa")

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val settings = SmartVoiceSettings(requireContext())
        val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, navOptions.map { it.first })
        binding.spinnerNavApp.adapter = adapter

        viewLifecycleOwner.lifecycleScope.launch {
            val current = settings.defaultNavApp.first()
            val idx = navOptions.indexOfFirst { it.second == current }.coerceAtLeast(0)
            binding.spinnerNavApp.setSelection(idx)
            binding.switchTts.isChecked = settings.ttsEnabled.first()
        }

        binding.spinnerNavApp.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            var first = true
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (first) { first = false; return }
                lifecycleScope.launch { settings.setDefaultNavApp(navOptions[pos].second) }
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }
        binding.switchTts.setOnCheckedChangeListener { _, checked ->
            lifecycleScope.launch { settings.setTtsEnabled(checked) }
        }
        binding.btnTestYoutube.setOnClickListener {
            val r = AppLauncher(requireContext()).launch("youtube")
            Toast.makeText(requireContext(), if (r is com.lifepro.smartvoice.action.ActionResult.Success) "Đã mở YouTube" else "Chưa cài YouTube", Toast.LENGTH_SHORT).show()
        }
        binding.btnTestMaps.setOnClickListener {
            val r = NavigationManager(requireContext()).navigate("Hồ Gươm", null)
            Toast.makeText(requireContext(), r.toString(), Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
