package com.lifepro.smartvoice

import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.lifepro.smartvoice.telemetry.DeviceInfoCollector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Màn hình debug hiển thị thông tin telemetry
 * V2.6.3 - Đã bỏ quyền READ_PHONE_STATE
 */
class TelemetryDebugActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val textView = TextView(this).apply {
            setPadding(32, 32, 32, 32)
            textSize = 14f
            setTextIsSelectable(true)
        }

        val scrollView = ScrollView(this).apply {
            addView(textView)
        }

        setContentView(scrollView)

        // Thu thập và hiển thị thông tin
        CoroutineScope(Dispatchers.Main).launch {
            val info = withContext(Dispatchers.IO) {
                DeviceInfoCollector.collect(this@TelemetryDebugActivity)
            }

            val report = buildString {
                appendLine("═══════════════════════════════════")
                appendLine("  LIFEPRO SMARTVOICE - TELEMETRY DEBUG")
                appendLine("═══════════════════════════════════")
                appendLine()

                appendLine("📱 ĐỊNH DANH:")
                appendLine("  Android ID: ${info["android_id"] ?: "null"}")
                appendLine("  Serial: ${info["serial_number"] ?: "null"}")
                appendLine()

                appendLine("🔧 THIẾT BỊ:")
                appendLine("  Tên: ${info["device_model"]}")
                appendLine("  Manufacturer: ${info["device_manufacturer"]}")
                appendLine("  Android: ${info["android_version"]} (SDK ${info["android_sdk_int"]})")
                appendLine()

                appendLine("📦 APP:")
                appendLine("  Version: ${info["app_version_name"]} (${info["app_version_code"]})")
                appendLine()

                appendLine("💾 BỘ NHỚ:")
                appendLine("  RAM: ${info["ram_total_gb"] ?: "null"} GB")
                appendLine("  ROM: ${info["storage_total_gb"] ?: "null"} GB")
                appendLine()

                appendLine("⚙️ CPU:")
                appendLine("  Tên: ${info["cpu_name"] ?: "unknown"}")
                appendLine("  Tần số: ${info["cpu_max_freq"] ?: "unknown"}")
                appendLine("  Số lõi: ${info["cpu_cores"] ?: "null"}")
                appendLine("  ABI: ${info["cpu_abi"] ?: "null"}")
                appendLine()

                appendLine("🌐 HỆ THỐNG:")
                appendLine("  Brand: ${info["build_brand"]}")
                appendLine("  Product: ${info["build_product"]}")
                appendLine("  Locale: ${info["locale"]}")
                appendLine("  Timezone: ${info["timezone"]}")
                appendLine()

                appendLine("📡 MẠNG:")
                appendLine("  Nhà mạng: ${info["network_operator"] ?: "null"}")
                appendLine("  Quốc gia: ${info["network_country"] ?: "null"}")
                appendLine()

                appendLine("═══════════════════════════════════")
                appendLine("TỔNG SỐ TRƯỜNG: ${info.size}")
                appendLine("═══════════════════════════════════")
                appendLine()
                appendLine("📋 JSON ĐẦY ĐỦ:")
                appendLine()

                // In JSON đẹp
                info.forEach { (key, value) ->
                    when (value) {
                        is Map<*, *> -> {
                            appendLine("  \"$key\": {")
                            value.forEach { (k, v) ->
                                appendLine("    \"$k\": ${formatValue(v)}")
                            }
                            appendLine("  }")
                        }
                        else -> appendLine("  \"$key\": ${formatValue(value)}")
                    }
                }
            }

            textView.text = report
        }
    }

    private fun formatValue(value: Any?): String {
        return when (value) {
            null -> "null"
            is String -> "\"$value\""
            is Number -> value.toString()
            is Boolean -> value.toString()
            else -> "\"$value\""
        }
    }
}
