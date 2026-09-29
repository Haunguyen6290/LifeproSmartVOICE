package com.lifepro.smartvoice.assistant

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject

/**
 * Bảng ánh xạ tự học: xe mới bấm 3 lần là tự nhớ, không cần build APK mới.
 * J2 — tự học NGẦM: không cần bấm nút “Bắt đầu học”, cứ bấm vô-lăng 3 lần trong 25s là tự lưu.
 * Lần 1-2 vẫn mở voice tạm (không bắt đợi), lần 3 tự lưu và lần 4 ăn ngay.
 * Mỗi entry là một "dấu vân tay": {action, category, broadcastAction, keyCode}
 */
object LearnedTriggers {

    private const val PREF = "learned_triggers"
    private const val KEY_JSON = "entries_json"
    private const val KEY_LEARNING = "learning_mode"
    private const val MAX_ENTRIES = 20

    data class Entry(
        val id: String,
        val label: String,
        val action: String,
        val category: String,
        val broadcastAction: String = "",
        val keyCode: Int = -1,
        val createdAtMs: Long = System.currentTimeMillis(),
        val hitCount: Int = 0
    )

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun isLearning(ctx: Context): Boolean = try { prefs(ctx).getBoolean(KEY_LEARNING, false) } catch (_: Exception) { false }
    fun setLearning(ctx: Context, v: Boolean) { try { prefs(ctx).edit().putBoolean(KEY_LEARNING, v).apply() } catch (_: Exception) {} }

    fun all(ctx: Context): List<Entry> = try {
        val s = prefs(ctx).getString(KEY_JSON, "[]") ?: "[]"
        val arr = JSONArray(s)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            Entry(
                id = o.optString("id"),
                label = o.optString("label"),
                action = o.optString("action", "null"),
                category = o.optString("category", "null"),
                broadcastAction = o.optString("broadcastAction", ""),
                keyCode = o.optInt("keyCode", -1),
                createdAtMs = o.optLong("createdAtMs", 0L),
                hitCount = o.optInt("hitCount", 0)
            )
        }
    } catch (_: Exception) { emptyList() }

    private fun save(ctx: Context, list: List<Entry>) {
        val arr = JSONArray()
        for (e in list.take(MAX_ENTRIES)) {
            arr.put(JSONObject().apply {
                put("id", e.id); put("label", e.label); put("action", e.action)
                put("category", e.category); put("broadcastAction", e.broadcastAction)
                put("keyCode", e.keyCode); put("createdAtMs", e.createdAtMs); put("hitCount", e.hitCount)
            })
        }
        try { prefs(ctx).edit().putString(KEY_JSON, arr.toString()).apply() } catch (_: Exception) {}
    }

    fun add(ctx: Context, e: Entry) {
        val cur = all(ctx).toMutableList()
        if (cur.any { it.action == e.action && it.category == e.category && it.broadcastAction == e.broadcastAction && it.keyCode == e.keyCode }) return
        cur.add(0, e)
        save(ctx, cur)
    }

    fun remove(ctx: Context, id: String) { save(ctx, all(ctx).filter { it.id != id }) }
    fun clear(ctx: Context) { try { prefs(ctx).edit().remove(KEY_JSON).apply() } catch (_: Exception) {}; cancelLearning() }

    fun matches(ctx: Context, intentAction: String?, categories: String?, broadcastAction: String? = null, keyCode: Int? = null): Boolean {
        val list = all(ctx)
        if (list.isEmpty()) return false
        val a = intentAction ?: "null"
        val c = categories ?: "null"
        for (e in list) {
            // V2.5.1: bỏ qua mẫu tự học ngầm cũ (có thể đã học nhầm HOME). Dữ liệu vẫn giữ, chỉ không dùng.
            if (e.id.startsWith("auto-")) continue
            if (e.broadcastAction.isNotEmpty()) {
                // V2.5: bắt buộc khớp action; không khớp chỉ theo keyCode (keyCode=3 cũng là HOME)
                if (broadcastAction != null && e.broadcastAction == broadcastAction) return true
            } else {
                if (e.action == a && e.category == c) return true
            }
        }
        return false
    }

    fun bumpHit(ctx: Context, matcher: (Entry) -> Boolean) {
        val cur = all(ctx)
        var changed = false
        val out = cur.map { e -> if (matcher(e)) { changed = true; e.copy(hitCount = e.hitCount + 1) } else e }
        if (changed) save(ctx, out)
    }

    // Buffer học thủ công (nút Bắt đầu học — giữ lại để tương thích)
    private val learnBuffer = mutableListOf<Map<String, String>>()
    private var learnBufferSince = 0L

    @Synchronized
    fun collectForLearning(ctx: Context, sample: Map<String, String>): Pair<Boolean, String> {
        val now = SystemClock.elapsedRealtime()
        if (learnBuffer.isEmpty()) learnBufferSince = now
        if (now - learnBufferSince > 25_000L) { learnBuffer.clear(); learnBufferSince = now }
        // chống rung phím <300ms
        if (learnBuffer.isNotEmpty() && now - learnBufferSince < 300L && learnBuffer.size == 1) {
            // cho phép, không bỏ — chỉ để nhịp 0.5-8s đều được
        }
        learnBuffer.add(sample)
        if (learnBuffer.size < 3) return Pair(false, "Đã ghi ${learnBuffer.size}/3 — bấm tiếp phím vô-lăng ${3 - learnBuffer.size} lần nữa (mỗi lần cách ~1s)")
        val a0 = learnBuffer[0]["action"]; val c0 = learnBuffer[0]["category"]; val b0 = learnBuffer[0]["broadcast"] ?: ""
        val sameIntent = learnBuffer.all { it["action"] == a0 && it["category"] == c0 }
        val sameBroadcast = b0.isNotEmpty() && learnBuffer.all { it["broadcast"] == b0 }
        val result: Entry = when {
            sameBroadcast -> Entry(id = "learn-${System.currentTimeMillis()}", label = "Học từ broadcast $b0", action = a0 ?: "null", category = c0 ?: "null", broadcastAction = b0, keyCode = learnBuffer[0]["keyCode"]?.toIntOrNull() ?: -1)
            sameIntent -> Entry(id = "learn-${System.currentTimeMillis()}", label = if (a0 == "null") "Học từ null-intent (Tucson/…)" else "Học từ $a0", action = a0 ?: "null", category = c0 ?: "null")
            else -> Entry(id = "learn-${System.currentTimeMillis()}", label = "Học hỗn hợp — lưu lần cuối", action = learnBuffer.last()["action"] ?: "null", category = learnBuffer.last()["category"] ?: "null", broadcastAction = learnBuffer.last()["broadcast"] ?: "")
        }
        add(ctx, result)
        learnBuffer.clear(); setLearning(ctx, false)
        // đồng bộ sang hộp đen tự động để không học trùng
        autoBuffer.clear(); autoSince = 0L
        return Pair(true, "Đã học: ${result.label} (action=${result.action} cat=${result.category} ${if (result.broadcastAction.isNotEmpty()) "bcast=${result.broadcastAction}" else ""})")
    }

    fun cancelLearning() { learnBuffer.clear(); learnBufferSince = 0L; autoBuffer.clear(); autoSince = 0L }

    // ===== J2: Tự học NGẦM — không cần bật learning_mode, tự đếm 3 lần lạ trong 25s =====
    private val autoBuffer = mutableListOf<Map<String, String>>()
    private var autoSince = 0L
    private var lastAutoSampleAt = 0L

    /**
     * Quan sát tín hiệu lạ chưa học. Nếu đủ 3 lần khớp nhau trong 25s thì tự lưu.
     * Trả về Pair(done, msg) — done=true nghĩa là vừa tự học xong.
     * Khoảng cách khuyến nghị 0.5-8s; rung <300ms bỏ qua; quá 25s reset.
     */
    @Synchronized
    fun observeAutoLearn(ctx: Context, sample: Map<String, String>): Pair<Boolean, String> {
        val now = SystemClock.elapsedRealtime()
        // chống rung <300ms
        if (lastAutoSampleAt != 0L && now - lastAutoSampleAt < 300L) return Pair(false, "")
        lastAutoSampleAt = now
        if (autoBuffer.isEmpty()) autoSince = now
        if (now - autoSince > 25_000L) { autoBuffer.clear(); autoSince = now }
        autoBuffer.add(sample)
        if (autoBuffer.size < 3) return Pair(false, "")
        val a0 = autoBuffer[0]["action"]; val c0 = autoBuffer[0]["category"]; val b0 = autoBuffer[0]["broadcast"] ?: ""
        val sameIntent = autoBuffer.all { it["action"] == a0 && it["category"] == c0 }
        val sameBroadcast = b0.isNotEmpty() && autoBuffer.all { it["broadcast"] == b0 }
        // chỉ tự học khi 3 lần cùng mẫu — tránh học nhầm HOME lẫn lộn
        if (!sameIntent && !sameBroadcast) {
            // trượt cửa sổ: bỏ phần tử đầu, giữ 2 cái cuối để tiếp tục đếm
            autoBuffer.removeAt(0)
            return Pair(false, "")
        }
        val result: Entry = when {
            sameBroadcast -> Entry(id = "auto-${System.currentTimeMillis()}", label = "Tự học broadcast $b0", action = a0 ?: "null", category = c0 ?: "null", broadcastAction = b0, keyCode = autoBuffer[0]["keyCode"]?.toIntOrNull() ?: -1)
            else -> Entry(id = "auto-${System.currentTimeMillis()}", label = if (a0 == "null") "Tự học null-intent (Tucson/…)" else "Tự học $a0", action = a0 ?: "null", category = c0 ?: "null")
        }
        // tránh trùng
        if (all(ctx).any { it.action == result.action && it.category == result.category && it.broadcastAction == result.broadcastAction }) {
            autoBuffer.clear(); autoSince = 0L; return Pair(false, "")
        }
        add(ctx, result)
        autoBuffer.clear(); autoSince = 0L
        return Pair(true, "Đã nhớ phím xe này: ${result.label}")
    }

    fun autoProgress(): String = if (autoBuffer.isEmpty()) "" else "${autoBuffer.size}/3 trong 25s"
}
