package com.lifepro.smartvoice

import android.Manifest
import android.content.Intent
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
import kotlinx.coroutines.runBlocking

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { tryStartVoiceService() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try { com.lifepro.smartvoice.assistant.TriggerSignals.init(this) } catch (_: Exception) {}
        try { com.lifepro.smartvoice.assistant.VoiceVisibility.init(this) } catch (_: Exception) {}
        try { com.lifepro.smartvoice.assistant.VoiceGate.init(this) } catch (_: Exception) {}
        try { com.lifepro.smartvoice.assistant.TriggerTrace.init(this) } catch (_: Exception) {}

        // Tucson null-intent: xử lý NGAY tại MainActivity, TRƯỚC khi vẽ UI nên không lóe Cài đặt.
        // Không dồn sang NullGateway NoDisplay nữa — đó chính là chỗ gây HOME ở các bản J7-J10.
        try {
            val it = intent
            val act = it?.action ?: "null"
            val cat = it?.categories?.joinToString(",") ?: "null"
            val src = it?.getStringExtra(com.lifepro.smartvoice.assistant.VoiceTriggerActivity.EXTRA_SOURCE) ?: ""
            val fromNotif = it?.getBooleanExtra("from_notification", false) == true
            val isLauncher = Intent.ACTION_MAIN == act && it?.hasCategory(Intent.CATEGORY_LAUNCHER) == true
            val isNullIntent = act == "null" && cat == "null" && src.isEmpty() && !fromNotif && !isLauncher
            if (isNullIntent) {
                val voiceOn = com.lifepro.smartvoice.assistant.VoiceDispatcher.isShowing()
                if (voiceOn) {
                    com.lifepro.smartvoice.assistant.TriggerSignals.record("MainActivity", "onCreate null -> đang hiện -> tắt")
                    try { com.lifepro.smartvoice.assistant.VoiceDispatcher.dismissAll(this) } catch (_: Exception) {}
                    finish(); try { overridePendingTransition(0, 0) } catch (_: Exception) {}; return
                }
                // Chưa hiện -> mở voice (giữ nguyên logic học 3 lần / tự học ngầm của J6)
                val isLearning = com.lifepro.smartvoice.assistant.LearnedTriggers.isLearning(this)
                if (isLearning) {
                    val (done, msg) = com.lifepro.smartvoice.assistant.LearnedTriggers.collectForLearning(this, mapOf("action" to "null", "category" to "null"))
                    com.lifepro.smartvoice.assistant.TriggerSignals.record("MainActivity", "HỌC null: $msg")
                    try { android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
                    if (!done) { finish(); try { overridePendingTransition(0, 0) } catch (_: Exception) {}; return }
                    try { com.lifepro.smartvoice.assistant.VoiceDispatcher.request(this, "nullIntent-learned") } catch (_: Exception) {}
                    finish(); try { overridePendingTransition(0, 0) } catch (_: Exception) {}; return
                }
                if (com.lifepro.smartvoice.assistant.LearnedTriggers.matches(this, "null", "null")) {
                    com.lifepro.smartvoice.assistant.TriggerSignals.record("MainActivity", "đã học null -> gọi voice")
                    try { com.lifepro.smartvoice.assistant.VoiceDispatcher.request(this, "nullIntent-learned") } catch (_: Exception) {}
                    try { com.lifepro.smartvoice.assistant.LearnedTriggers.bumpHit(this) { e -> e.action == "null" && e.category == "null" } } catch (_: Exception) {}
                    finish(); try { overridePendingTransition(0, 0) } catch (_: Exception) {}; return
                }
                val tucsonOn = try { runBlocking { SmartVoiceSettings(this@MainActivity).nullIntentVoiceEnabled.first() } } catch (_: Exception) { false }
                if (tucsonOn) {
                    com.lifepro.smartvoice.assistant.TriggerSignals.record("MainActivity", "Tucson null -> gọi voice")
                    try { com.lifepro.smartvoice.assistant.VoiceDispatcher.request(this, "nullIntent-tucson") } catch (_: Exception) {}
                    finish(); try { overridePendingTransition(0, 0) } catch (_: Exception) {}; return
                }
                val sampleNull = mapOf("action" to "null", "category" to "null", "broadcast" to "", "keyCode" to "-1")
                val (autoDone, autoMsg) = try { com.lifepro.smartvoice.assistant.LearnedTriggers.observeAutoLearn(this, sampleNull) } catch (_: Exception) { Pair(false, "") }
                if (autoDone) {
                    com.lifepro.smartvoice.assistant.TriggerSignals.record("MainActivity", "TỰ HỌC null: $autoMsg")
                    try { android.widget.Toast.makeText(this, autoMsg, android.widget.Toast.LENGTH_LONG).show() } catch (_: Exception) {}
                    try { com.lifepro.smartvoice.assistant.VoiceDispatcher.request(this, "nullIntent-auto") } catch (_: Exception) {}
                    finish(); try { overridePendingTransition(0, 0) } catch (_: Exception) {}; return
                }
                val prog = try { com.lifepro.smartvoice.assistant.LearnedTriggers.autoProgress() } catch (_: Exception) { "" }
                if (prog == "1/3 trong 25s" || prog == "2/3 trong 25s") {
                    com.lifepro.smartvoice.assistant.TriggerSignals.record("MainActivity", "null tự học ngầm $prog -> mở tạm")
                    try { com.lifepro.smartvoice.assistant.VoiceDispatcher.request(this, "nullIntent-auto-$prog") } catch (_: Exception) {}
                    finish(); try { overridePendingTransition(0, 0) } catch (_: Exception) {}; return
                }
                com.lifepro.smartvoice.assistant.TriggerSignals.record("MainActivity", "null -> mở voice (giữ J6, không qua Gateway)")
                try { com.lifepro.smartvoice.assistant.VoiceDispatcher.request(this, "nullIntent-auto") } catch (_: Exception) {}
                finish(); try { overridePendingTransition(0, 0) } catch (_: Exception) {}; return
            }
            if (com.lifepro.smartvoice.assistant.VoiceDispatcher.isShowing()) {
                com.lifepro.smartvoice.assistant.TriggerSignals.record("MainActivity", "onCreate bị chặn - voice đang hiện -> finish() act=$act")
                finish(); return
            }
        } catch (_: Exception) {}

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)

        binding.viewPager.adapter = PagerAdapter(this)
        TabLayoutMediator(binding.tabLayout, binding.viewPager) { tab, pos ->
            tab.text = if (pos == 0) getString(R.string.tab_settings) else getString(R.string.tab_diagnostics)
        }.attach()
        requestRuntimePermissions()

        lifecycleScope.launch {
            try {
                val json = SmartVoiceSettings(this@MainActivity).placeCategoriesJson.first()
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

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        try {
            val act = intent?.action ?: "null"
            val cat = intent?.categories?.joinToString(",") ?: "null"
            val src = intent?.getStringExtra(com.lifepro.smartvoice.assistant.VoiceTriggerActivity.EXTRA_SOURCE) ?: ""
            val fromNotif = intent?.getBooleanExtra("from_notification", false) == true
            val isLauncher = Intent.ACTION_MAIN == act && intent?.hasCategory(Intent.CATEGORY_LAUNCHER) == true
            val isNullIntent = act == "null" && cat == "null" && src.isEmpty() && !fromNotif && !isLauncher
            if (isNullIntent) {
                if (com.lifepro.smartvoice.assistant.VoiceDispatcher.isShowing()) {
                    com.lifepro.smartvoice.assistant.TriggerSignals.record("MainActivity", "onNewIntent null -> đang hiện -> tắt")
                    try { com.lifepro.smartvoice.assistant.VoiceDispatcher.dismissAll(this) } catch (_: Exception) {}
                } else {
                    com.lifepro.smartvoice.assistant.TriggerSignals.record("MainActivity", "onNewIntent null -> mở voice")
                    try { com.lifepro.smartvoice.assistant.VoiceDispatcher.request(this, "nullIntent-auto") } catch (_: Exception) {}
                }
                try { moveTaskToBack(true) } catch (_: Exception) {}
                try { overridePendingTransition(0, 0) } catch (_: Exception) {}; return
            }
            if (com.lifepro.smartvoice.assistant.VoiceDispatcher.isShowing()) {
                com.lifepro.smartvoice.assistant.TriggerSignals.record("MainActivity", "onNewIntent bị chặn - voice đang hiện -> moveTaskToBack()")
                moveTaskToBack(true)
                return
            }
        } catch (_: Exception) {}
    }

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

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        try {
            if (event?.action == android.view.KeyEvent.ACTION_DOWN) {
                val name = try { android.view.KeyEvent.keyCodeToString(keyCode) } catch (_: Exception) { "$keyCode" }
                com.lifepro.smartvoice.assistant.TriggerSignals.record("KeyEvent", "keyCode=$keyCode $name (MainActivity foreground - chỉ ghi, không tự mở)")
            }
        } catch (_: Exception) {}
        return super.onKeyDown(keyCode, event)
    }

    private class PagerAdapter(fa: FragmentActivity) : FragmentStateAdapter(fa) {
        override fun getItemCount() = 2
        override fun createFragment(position: Int): Fragment =
            if (position == 0) SettingsFragment() else DiagnosticsFragment()
    }
}
