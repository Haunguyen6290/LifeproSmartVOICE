package com.lifepro.smartvoice.telemetry

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.telephony.TelephonyManager
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.lifepro.smartvoice.BuildConfig
import java.util.Locale

/**
 * Thu thập thông tin thiết bị để gửi lên Supabase
 * V2.5.7 - 2026-09-30 - System Properties cho CPU
 * V2.6.13 - 2026-10-15: upsert theo android_id — chỉ gửi trường app quản lý
 *   (android_id, serial, model, app version, last_seen); KHÔNG gửi activation từ app;
 *   KHÔNG gửi IMEI (PII, cần READ_PHONE_STATE)
 */
object DeviceInfoCollector {

    fun collect(
        context: Context,
        location: BoxLocationCollector.LocationSnapshot? = null
    ): Map<String, Any?> {
        val deviceName = readGlobalDeviceName(context)
        val bluetoothName = readSecureBluetoothName(context)
        val adapterName = readBluetoothAdapterName(context)
        val needPropBt = listOf(deviceName, bluetoothName, adapterName).all { it.isNullOrBlank() || isGenericRomName(it) }
        val propBluetoothName = if (needPropBt) readBluetoothPropName() else null
        val deviceModel = resolveDeviceModel(
            globalDeviceName = deviceName,
            secureBluetoothName = bluetoothName,
            bluetoothAdapterName = adapterName,
            buildModel = Build.MODEL,
            propBluetoothName = propBluetoothName
        )

        val metadata = mutableMapOf<String, Any?>(
            "build_fingerprint" to Build.FINGERPRINT,
            "build_id" to Build.ID,
            "build_display" to Build.DISPLAY,
            "build_model" to Build.MODEL,
            "build_device" to Build.DEVICE,
            "build_board" to Build.BOARD,
            "build_hardware" to Build.HARDWARE,
            "android_security_patch" to if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Build.VERSION.SECURITY_PATCH
            } else null
        )
        if (!deviceName.isNullOrBlank()) metadata["device_name"] = deviceName
        val btCandidates = listOfNotNull(bluetoothName, adapterName, propBluetoothName)
        val resolvedBt = btCandidates.firstOrNull { !isGenericRomName(it) } ?: btCandidates.firstOrNull()
        if (!resolvedBt.isNullOrBlank()) metadata["bluetooth_name"] = resolvedBt
        location?.firstLocation?.let { metadata["first_location"] = it }
        location?.lastLocation?.let { metadata["last_location"] = it }

        return mapOf(
            "android_id" to getAndroidId(context),
            "serial_number" to getSerialNumber(),
            "device_model" to deviceModel,
            "device_manufacturer" to Build.MANUFACTURER,
            "android_version" to Build.VERSION.RELEASE,
            "android_sdk_int" to Build.VERSION.SDK_INT,
            "app_version_code" to BuildConfig.VERSION_CODE,
            "app_version_name" to BuildConfig.VERSION_NAME,
            "ram_total_gb" to getTotalRAMGB(context),
            "storage_total_gb" to getTotalStorageGB(),
            "cpu_name" to getCpuName(),
            "cpu_max_freq" to getCpuMaxFreq(),
            "cpu_abi" to Build.SUPPORTED_ABIS.joinToString(", "),
            "cpu_cores" to Runtime.getRuntime().availableProcessors(),
            "build_brand" to Build.BRAND,
            "build_product" to Build.PRODUCT,
            "locale" to Locale.getDefault().toString(),
            "timezone" to java.util.TimeZone.getDefault().id,
            "network_operator" to getNetworkOperator(context),
            "network_country" to getNetworkCountry(context),
            // last_seen để bên Supabase biết box còn sống; activation do dashboard quản lý, app không gửi
            "last_seen_at" to java.time.Instant.now().toString(),
            "metadata" to metadata
        )
    }

    /**
     * V3.1.15: Đọc tên thiết bị theo đúng thứ tự ưu tiên, bỏ qua tên ROM mặc định ("Bengal for arm64", "qssi"...)
     * nếu phía sau có tên Bluetooth / tên thiết bị thật đã đổi. Không bao giờ gán cứng "Lifepro SmartBOX".
     * 1. Settings.Global.DEVICE_NAME
     * 2. Settings.Secure("bluetooth_name")
     * 3. BluetoothAdapter.getName() (nếu đã có quyền)
     * 4. System props Bluetooth (persist.sys.bt.name / persist.vendor.bt.name / ro.bluetooth.name)
     * 5. Fallback cuối cùng: Build.MODEL
     */
    internal fun resolveDeviceModel(
        globalDeviceName: String?,
        secureBluetoothName: String?,
        bluetoothAdapterName: String?,
        buildModel: String?,
        propBluetoothName: String? = null
    ): String {
        val ordered = listOf(globalDeviceName, secureBluetoothName, bluetoothAdapterName, propBluetoothName)
        // Vòng 1: ưu tiên tên thật đã đổi (không phải tên ROM gốc kiểu "Bengal for arm64")
        for (raw in ordered) {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.isNotEmpty() && !isGenericRomName(cleaned)) {
                return cleaned
            }
        }
        // Vòng 2: nếu tất cả đều trống hoặc là tên ROM gốc -> trả về giá trị hợp lệ đầu tiên hoặc Build.MODEL
        for (raw in ordered + buildModel) {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.isNotEmpty() && !cleaned.equals("unknown", ignoreCase = true)) {
                return cleaned
            }
        }
        return buildModel?.trim().orEmpty()
    }

    internal fun isGenericRomName(name: String): Boolean {
        val lower = name.trim().lowercase(Locale.ROOT)
        return lower.isEmpty() ||
            lower == "unknown" ||
            lower.contains("bengal") ||
            lower.contains("for arm") ||
            lower.startsWith("qssi")
    }

    private fun readBluetoothPropName(): String? {
        for (key in listOf("persist.sys.bt.name", "persist.vendor.bt.name", "ro.bluetooth.name")) {
            val v = getSystemProperty(key)?.trim()
            if (!v.isNullOrEmpty() && !v.equals("unknown", ignoreCase = true)) return v
        }
        return null
    }

    private fun readGlobalDeviceName(context: Context): String? = try {
        Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("unknown", ignoreCase = true) }
    } catch (_: Exception) {
        null
    }

    private fun readSecureBluetoothName(context: Context): String? = try {
        Settings.Secure.getString(context.contentResolver, "bluetooth_name")
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("unknown", ignoreCase = true) }
    } catch (_: Exception) {
        null
    }

    @SuppressLint("MissingPermission")
    private fun readBluetoothAdapterName(context: Context): String? {
        val hasPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED
        }
        if (!hasPermission) return null
        return try {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            bm?.adapter?.name
                ?.trim()
                ?.takeIf { it.isNotEmpty() && !it.equals("unknown", ignoreCase = true) }
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("HardwareIds")
    private fun getAndroidId(context: Context): String? {
        return try {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        } catch (e: Exception) {
            null
        }
    }

    @SuppressLint("HardwareIds", "MissingPermission")
    private fun getImei(context: Context): String {
        val results = mutableListOf<String>()

        try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            if (tm == null) {
                return "TelephonyManager = null"
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                try {
                    val imei = tm.imei
                    if (!imei.isNullOrBlank()) return imei
                    results.add("imei=$imei")
                } catch (e: Exception) {
                    results.add("imei: ${e.javaClass.simpleName}")
                }
            }

            try {
                @Suppress("DEPRECATION")
                val deviceId = tm.deviceId
                if (!deviceId.isNullOrBlank()) return deviceId
                results.add("deviceId=$deviceId")
            } catch (e: Exception) {
                results.add("deviceId: ${e.javaClass.simpleName}")
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                try {
                    @Suppress("DEPRECATION")
                    val imei0 = tm.getDeviceId(0)
                    if (!imei0.isNullOrBlank()) return imei0
                    results.add("slot0=$imei0")
                } catch (e: Exception) {
                    results.add("slot0: ${e.javaClass.simpleName}")
                }

                try {
                    @Suppress("DEPRECATION")
                    val imei1 = tm.getDeviceId(1)
                    if (!imei1.isNullOrBlank()) return imei1
                    results.add("slot1=$imei1")
                } catch (e: Exception) {
                    results.add("slot1: ${e.javaClass.simpleName}")
                }
            }

            try {
                val method = tm.javaClass.getDeclaredMethod("getImei", Int::class.javaPrimitiveType)
                method.isAccessible = true
                val imei = method.invoke(tm, 0) as? String
                if (!imei.isNullOrBlank()) return imei
                results.add("reflect=$imei")
            } catch (e: Exception) {
                results.add("reflect: ${e.javaClass.simpleName}")
            }

            return "DEBUG: ${results.joinToString(" | ")}"
        } catch (e: Exception) {
            return "ERROR: ${e.message}"
        }
    }

    @SuppressLint("HardwareIds")
    private fun getSerialNumber(): String {
        val results = mutableMapOf<String, String>()

        // Thử 1: Build.getSerial() (Android 8+, cần quyền)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val serial = Build.getSerial()
                if (!serial.isNullOrBlank() && serial != "unknown") {
                    results["getSerial"] = serial
                }
            } catch (e: SecurityException) {
                results["getSerial"] = "SecurityException"
            } catch (e: Exception) {
                results["getSerial"] = e.javaClass.simpleName
            }
        }

        // Thử 2: Build.SERIAL (deprecated nhưng có thể vẫn hoạt động)
        try {
            @Suppress("DEPRECATION")
            val serial = Build.SERIAL
            if (!serial.isNullOrBlank() && serial != "unknown") {
                results["SERIAL"] = serial
            }
        } catch (e: Exception) {
            results["SERIAL"] = e.javaClass.simpleName
        }

        // Thử 3: System Property ro.serialno
        try {
            val serialProp = getSystemProperty("ro.serialno")
            if (serialProp != null && serialProp != "unknown") {
                results["ro.serialno"] = serialProp
            }
        } catch (e: Exception) {
            results["ro.serialno"] = e.javaClass.simpleName
        }

        // Thử 4: System Property ro.boot.serialno (QUAN TRỌNG - thường có serial đầy đủ)
        try {
            val bootSerial = getSystemProperty("ro.boot.serialno")
            if (bootSerial != null && bootSerial != "unknown") {
                results["ro.boot.serialno"] = bootSerial
            }
        } catch (e: Exception) {
            results["ro.boot.serialno"] = e.javaClass.simpleName
        }

        // Thử 5: System Property sys.serialnumber
        try {
            val sysSerial = getSystemProperty("sys.serialnumber")
            if (sysSerial != null && sysSerial != "unknown") {
                results["sys.serialnumber"] = sysSerial
            }
        } catch (e: Exception) {
            results["sys.serialnumber"] = e.javaClass.simpleName
        }

        // Tìm serial DÀI NHẤT (có thể là serial đầy đủ)
        val longestSerial = results.values
            .filter { it != "SecurityException" && !it.endsWith("Exception") }
            .maxByOrNull { it.length }

        if (longestSerial != null) {
            return longestSerial
        }

        // Nếu không có serial hợp lệ, trả về debug info
        return "DEBUG: ${results.entries.joinToString(" | ") { "${it.key}=${it.value}" }}"
    }

    private fun getTotalRAMGB(context: Context): Int? {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            val totalGB = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
            when {
                totalGB < 1.5 -> 1
                totalGB < 3 -> 2
                totalGB < 6 -> 4
                totalGB < 12 -> 8
                totalGB < 24 -> 16
                else -> 32
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun getTotalStorageGB(): Int? {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val totalBytes = stat.blockCountLong * stat.blockSizeLong
            val totalGB = totalBytes / (1024.0 * 1024.0 * 1024.0)
            when {
                totalGB < 24 -> 16
                totalGB < 48 -> 32
                totalGB < 96 -> 64
                totalGB < 192 -> 128
                else -> 256
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * CPU Name - Dùng System Properties (Android 12+) + fallback
     * Nguồn: https://github.com/godotengine/godot/issues/120816
     */
    private fun getCpuName(): String {
        return try {
            // Android 12+ (API 31) - Build.SOC_MODEL
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val socModel = Build.SOC_MODEL
                val socManufacturer = Build.SOC_MANUFACTURER
                if (socModel != "UNKNOWN" && socModel.isNotBlank()) {
                    return if (socManufacturer != "UNKNOWN" && socManufacturer.isNotBlank()) {
                        "$socManufacturer $socModel"
                    } else {
                        socModel
                    }
                }
            }

            // System Property ro.soc.model
            val socModelProp = getSystemProperty("ro.soc.model")
            if (socModelProp != null && socModelProp != "UNKNOWN") return socModelProp

            // Build.HARDWARE
            if (Build.HARDWARE.isNotBlank() && Build.HARDWARE != "UNKNOWN") {
                return Build.HARDWARE
            }

            // Build.BOARD
            if (Build.BOARD.isNotBlank() && Build.BOARD != "UNKNOWN") {
                return Build.BOARD
            }

            // ro.board.platform
            val boardPlatform = getSystemProperty("ro.board.platform")
            if (boardPlatform != null) return boardPlatform

            // /proc/cpuinfo fallback
            val cpuInfo = java.io.File("/proc/cpuinfo").readText()
            val lines = cpuInfo.lines()
            val hardware = lines.find { it.startsWith("Hardware", ignoreCase = true) }
                ?.substringAfter(":")?.trim()
            if (!hardware.isNullOrBlank() && hardware != "UNKNOWN") return hardware

            "Unknown CPU"
        } catch (e: Exception) {
            "ERROR: ${e.message}"
        }
    }

    private fun getSystemProperty(key: String): String? {
        var process: Process? = null
        return try {
            process = Runtime.getRuntime().exec(arrayOf("getprop", key))
            val completed = process.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)
            if (!completed) return null
            val result = process.inputStream.bufferedReader().use { it.readText() }.trim()
            if (result.isNotBlank() && !result.equals("UNKNOWN", ignoreCase = true)) result else null
        } catch (_: Exception) {
            null
        } finally {
            try { process?.inputStream?.close() } catch (_: Exception) {}
            try { process?.errorStream?.close() } catch (_: Exception) {}
            try { process?.outputStream?.close() } catch (_: Exception) {}
            try { process?.destroyForcibly() } catch (_: Exception) {}
        }
    }

    private fun getCpuMaxFreq(): String? {
        return try {
            val cpu0MaxFreq = java.io.File("/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq").readText().trim()
            val freqMhz = cpu0MaxFreq.toLongOrNull()?.div(1000) ?: return null
            val freqGhz = freqMhz / 1000.0
            if (freqGhz >= 1.0) {
                "%.2f GHz".format(freqGhz)
            } else {
                "$freqMhz MHz"
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun getNetworkOperator(context: Context): String? {
        return try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            tm?.networkOperatorName?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            null
        }
    }

    private fun getNetworkCountry(context: Context): String? {
        return try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            tm?.networkCountryIso?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            null
        }
    }
}
