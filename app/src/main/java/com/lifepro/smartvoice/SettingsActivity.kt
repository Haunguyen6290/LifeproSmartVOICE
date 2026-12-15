package com.lifepro.smartvoice

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.google.android.material.tabs.TabLayoutMediator
import com.lifepro.smartvoice.databinding.ActivityMainBinding
import com.lifepro.smartvoice.places.PlaceCategories
import com.lifepro.smartvoice.settings.SmartVoiceSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * V2.5: màn Cài đặt tách riêng. Chỉ mở khi người dùng chủ động (bấm icon app / thông báo).
 * Phím vô-lăng KHÔNG bao giờ vào đây — nó vào MainActivity trong suốt.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { tryStartVoiceService() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try { com.lifepro.smartvoice.assistant.TriggerSignals.init(this) } catch (_: Exception) {}
        try { com.lifepro.smartvoice.assistant.TriggerTrace.init(this) } catch (_: Exception) {}

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)

        binding.toolbar.subtitle = "v${BuildConfig.VERSION_NAME}"
        binding.viewPager.adapter = PagerAdapter(this)
        TabLayoutMediator(binding.tabLayout, binding.viewPager) { tab, pos ->
            tab.text = when (pos) {
                0 -> "Cài đặt"
                1 -> "Hướng dẫn"
                else -> "Kỹ thuật"
            }
        }.attach()
        requestRuntimePermissions()

        lifecycleScope.launch {
            try {
                val json = SmartVoiceSettings(this@SettingsActivity).placeCategoriesJson.first()
                if (!json.isNullOrBlank()) PlaceCategories.loadFromJson(json)
            } catch (_: Exception) {}
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || granted(Manifest.permission.POST_NOTIFICATIONS)) {
            tryStartVoiceService()
        }
    }

    private fun tryStartVoiceService() {
        try { com.lifepro.smartvoice.assistant.VoiceTriggerService.start(this) } catch (_: Exception) {}
    }

    private fun requestRuntimePermissions() {
        val needed = mutableListOf<String>()
        if (!granted(Manifest.permission.RECORD_AUDIO)) needed += Manifest.permission.RECORD_AUDIO
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) needed += Manifest.permission.ACCESS_FINE_LOCATION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !granted(Manifest.permission.POST_NOTIFICATIONS)
        ) needed += Manifest.permission.POST_NOTIFICATIONS
        if (needed.isNotEmpty()) {
            try { permissionLauncher.launch(needed.toTypedArray()) } catch (_: Exception) {}
        }
    }

    private fun granted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        try {
            if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                val kc = event.keyCode
                val name = try { android.view.KeyEvent.keyCodeToString(kc) } catch (_: Exception) { "$kc" }
                com.lifepro.smartvoice.assistant.TriggerSignals.record("KeyEvent-raw", "keyCode=$kc $name DOWN repeat=${event.repeatCount} dev=${event.deviceId}")
            }
        } catch (_: Exception) {}
        return super.dispatchKeyEvent(event)
    }

    private class PagerAdapter(fa: FragmentActivity) : FragmentStateAdapter(fa) {
        override fun getItemCount() = 3
        override fun createFragment(position: Int): Fragment = when (position) {
            0 -> SettingsFragment()
            1 -> GuidePlacesFragment()
            else -> DiagnosticsFragment()
        }
    }
}
