package com.lifepro.smartvoice

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.lifepro.smartvoice.apps.AppRegistry

/**
 * V2.6.6: màn "Thử Vietmap / Gofa".
 * Mỗi nút bắn 1 kiểu link sang app bản đồ để tìm kiểu nào mở app mà ĐIỂM ĐẾN ĐÃ TÌM SẴN.
 * Không cần adb: màn tự kiểm app có "nhận" link không, người thử đánh dấu kết quả rồi sao chép báo cáo gửi lại.
 */
class NavAppTestActivity : AppCompatActivity() {

    private data class Candidate(val id: String, val label: String, val build: (dest: String) -> Intent)
    private data class Result(val app: String, val pkg: String, val label: String, val accepts: Boolean, var outcome: String = "chưa thử")

    private val navy = Color.parseColor("#1F2A44")
    private val green = Color.parseColor("#2E7D32")
    private val red = Color.parseColor("#C62828")
    private val grey = Color.parseColor("#5F6B7A")
    // Toạ độ mẫu Hồ Gươm cho các kiểu link cần lat,lng
    private val lat = "21.0287"
    private val lng = "105.8524"

    private lateinit var etDest: EditText
    private lateinit var tvReport: TextView
    private val results = mutableListOf<Result>()

    private fun view(uri: String) = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
    private fun share(text: String) = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun candidates(appId: String): List<Candidate> {
        val common = listOf(
            Candidate("geo_ten", "1. geo: theo tên") { d -> view("geo:0,0?q=${Uri.encode(d)}") },
            Candidate("geo_toado", "2. geo: toạ độ Hồ Gươm") { d -> view("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(d)})") },
            Candidate("vm_ten", "3. Link maps.vietmap.vn theo tên") { d -> view("https://maps.vietmap.vn/?query=${Uri.encode(d)}") },
            Candidate("vm_toado", "4. Link maps.vietmap.vn toạ độ") { _ -> view("https://maps.vietmap.vn/?query=$lat,$lng") },
            Candidate("gg_nav", "5. google.navigation: theo tên") { d -> view("google.navigation:q=${Uri.encode(d)}") },
            Candidate("gg_search", "6. Link Google Maps tìm kiếm") { d -> view("https://www.google.com/maps/search/?api=1&query=${Uri.encode(d)}") },
            Candidate("gg_short", "7. Link maps.google.com") { d -> view("https://maps.google.com/?q=${Uri.encode(d)}") },
            Candidate("share_text", "8. Chia sẻ chữ (tên điểm đến)") { d -> share(d) },
            Candidate("share_gg", "9. Chia sẻ link Google Maps theo tên") { d -> share("$d\nhttps://maps.google.com/?q=${Uri.encode(d)}") },
            Candidate("share_toado", "10. Chia sẻ link Google Maps toạ độ") { d -> share("$d\nhttps://maps.google.com/?q=$lat,$lng") },
        )
        val legacy = if (appId == "gofa")
            Candidate("scheme_cu", "11. gofa://search (cách đang dùng)") { d -> view("gofa://search?q=${Uri.encode(d)}") }
        else
            Candidate("scheme_cu", "11. vietmap://search (cách đang dùng)") { d -> view("vietmap://search?q=${Uri.encode(d)}") }
        return common + legacy
    }

    /** Tìm các gói Vietmap/Gofa thật sự cài trên box (quét cả tên gói lạ). */
    private fun findPackages(): List<Pair<String, String>> {
        val found = linkedMapOf<String, String>()
        AppRegistry.getInstalledPackage(packageManager, "vietmapLive")?.let { found[it] = "vietmap" }
        AppRegistry.getInstalledPackage(packageManager, "gofa")?.let { found[it] = "gofa" }
        try {
            for (info in packageManager.getInstalledPackages(0)) {
                val pn = info.packageName ?: continue
                val low = pn.lowercase()
                if ("vietmap" in low && pn !in found) found[pn] = "vietmap"
                if ("gofa" in low && pn !in found) found[pn] = "gofa"
            }
        } catch (_: Exception) {}
        return found.map { (pkg, app) -> app to pkg }
    }

    /** App có khai báo nhận link này không (không cần mở). */
    private fun accepts(i: Intent, pkg: String): Boolean = try {
        val t = Intent(i).setPackage(pkg)
        packageManager.queryIntentActivities(t, 0).isNotEmpty()
    } catch (_: Exception) { false }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Thử Vietmap / Gofa"
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
            setBackgroundColor(Color.WHITE)
        }
        setContentView(ScrollView(this).apply { addView(root) })

        root.addView(header("Cách thử"))
        root.addView(note(
            "1. Bấm \"Mở\" ở từng dòng.\n" +
            "2. Xem app bản đồ có hiện sẵn điểm đến (ô tìm kiếm có chữ, hoặc có ghim trên bản đồ) không.\n" +
            "3. Quay lại màn này, bấm \"Được\" hoặc \"Không\".\n" +
            "4. Thử xong bấm \"Sao chép báo cáo\" ở cuối và gửi lại."))

        root.addView(label("Điểm đến để thử"))
        etDest = EditText(this).apply { setText("Hồ Gươm"); setSingleLine(true) }
        root.addView(etDest)

        val pkgs = findPackages()
        if (pkgs.isEmpty()) {
            root.addView(note("Không thấy Vietmap hoặc Gofa trên máy này.").apply { setTextColor(red) })
        }
        for ((app, pkg) in pkgs) {
            val appName = if (app == "gofa") "GOFA" else "Vietmap"
            root.addView(header("$appName  ($pkg)"))
            for (c in candidates(app)) root.addView(row(appName, pkg, c))
        }

        root.addView(header("Báo cáo"))
        tvReport = TextView(this).apply { setTextIsSelectable(true); textSize = 12f; setTextColor(navy) }
        root.addView(tvReport)
        root.addView(Button(this).apply {
            text = "Sao chép báo cáo"
            setOnClickListener { copyReport() }
        })
        updateReport()
    }

    /** 1 dòng thử: tên kiểu link + app có nhận không + nút Mở / Được / Không. */
    private fun row(appName: String, pkg: String, c: Candidate): LinearLayout {
        val probe = c.build("Hồ Gươm")
        val ok = accepts(probe, pkg)
        val res = Result(appName, pkg, c.label, ok).also { results += it }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(10))
        }
        box.addView(TextView(this).apply {
            text = c.label
            setTypeface(typeface, Typeface.BOLD); textSize = 15f; setTextColor(navy)
        })
        val status = TextView(this).apply {
            text = if (ok) "App có nhận kiểu link này" else "App không khai báo nhận (vẫn bấm thử được)"
            setTextColor(if (ok) green else grey); textSize = 12f
        }
        box.addView(status)
        val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun btn(t: String, onClick: () -> Unit) = Button(this).apply {
            text = t; isAllCaps = false
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onClick() }
        }
        btns.addView(btn("Mở") {
            val dest = etDest.text.toString().trim().ifEmpty { "Hồ Gươm" }
            val i = c.build(dest).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(i)
                if (res.outcome == "chưa thử" || res.outcome.startsWith("lỗi")) res.outcome = "đã mở, chưa đánh dấu"
            } catch (e: Exception) {
                res.outcome = "lỗi: app từ chối"
                Toast.makeText(this, "App từ chối kiểu link này", Toast.LENGTH_SHORT).show()
            }
            updateReport()
        })
        btns.addView(btn("Được") {
            res.outcome = "ĐƯỢC"; status.text = "Đã đánh dấu: hiện được điểm đến"; status.setTextColor(green); updateReport()
        })
        btns.addView(btn("Không") {
            res.outcome = "không"; status.text = "Đã đánh dấu: không hiện điểm đến"; status.setTextColor(red); updateReport()
        })
        box.addView(btns)
        return box
    }

    private fun updateReport() {
        val sb = StringBuilder()
        sb.appendLine("SmartVOICE ${BuildConfig.VERSION_NAME} — thử app bản đồ")
        sb.appendLine("Máy: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}")
        if (results.isEmpty()) sb.appendLine("Không thấy Vietmap / Gofa")
        for (r in results) sb.appendLine("[${r.app}] ${r.label} | nhận=${if (r.accepts) "có" else "không"} | ${r.outcome}")
        sb.appendLine("Gói: " + results.map { it.pkg }.distinct().joinToString(", "))
        tvReport.text = sb.toString()
    }

    private fun copyReport() {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Báo cáo thử bản đồ", tvReport.text))
            Toast.makeText(this, "Đã sao chép, dán vào Zalo gửi lại nhé", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Không sao chép được: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun header(t: String) = TextView(this).apply {
        text = t; setTextColor(Color.WHITE); setBackgroundColor(navy)
        setTypeface(typeface, Typeface.BOLD); textSize = 16f
        setPadding(dp(12), dp(10), dp(12), dp(10))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16) }
    }
    private fun note(t: String) = TextView(this).apply { text = t; setTextColor(navy); textSize = 14f; setPadding(0, dp(8), 0, dp(8)) }
    private fun label(t: String) = TextView(this).apply { text = t; setTextColor(grey); textSize = 13f; setPadding(0, dp(8), 0, 0) }
}
