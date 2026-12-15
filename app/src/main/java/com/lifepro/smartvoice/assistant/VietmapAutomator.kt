package com.lifepro.smartvoice.assistant

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.lang.ref.WeakReference
import java.text.Normalizer

/**
 * V3.0.1: Tự động thao tác UI bên trong Vietmap Live (Tầng 2 khi deep link chỉ mở màn hình bản đồ chính).
 *
 * - Kết hợp cả AccessibilityEvent lẫn vòng quét chủ động 600ms (phòng trường hợp Vietmap mở xong đứng im không bắn event).
 * - Quét cả rootInActiveWindow lẫn danh sách service.windows (hỗ trợ HUD/dialog nổi).
 * - Tự tắt sau tối đa 16 giây hoặc ngay khi hoàn tất / người dùng chuyển app khác.
 * - Ghi log 1 lần danh sách nút hiển thị trên Vietmap vào TriggerSignals nếu không nhận ra ô tìm kiếm.
 */
object VietmapAutomator {

    private const val TASK_TIMEOUT_MS = 16_000L
    private const val THROTTLE_MS = 350L
    private const val POLL_INTERVAL_MS = 600L
    private const val DEEP_LINK_GRACE_MS = 3500L
    private const val WAIT_SUGGESTIONS_MS = 1100L
    private const val WAIT_ROUTE_MS = 700L

    private enum class Step {
        FIND_SEARCH,
        INPUT_TEXT,
        PICK_RESULT,
        CLICK_GO
    }

    private data class Task(
        val pkg: String,
        val destination: String,
        val previewOnly: Boolean,
        val deepLinkSent: Boolean,
        val startedAt: Long,
        var step: Step = Step.FIND_SEARCH,
        var stepChangedAt: Long = startedAt,
        var seenVietmap: Boolean = false,
        var lastActionAt: Long = 0L,
        var dumpedFind: Boolean = false,
        var dumpedInput: Boolean = false,
        var dumpedPick: Boolean = false,
        var dumpedGo: Boolean = false
    )

    @Volatile
    private var activeTask: Task? = null

    @Volatile
    private var serviceRef: WeakReference<AccessibilityService>? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val pollRunnable = object : Runnable {
        override fun run() {
            val task = activeTask ?: return
            val svc = serviceRef?.get()
            if (svc == null) {
                log("CẢNH BÁO: VoiceAccessibilityService chưa kết nối — cần tắt/bật lại Trợ năng!")
                cancel("chưa có AccessibilityService")
                return
            }
            processNow(svc, task, fromPoll = true)
            if (activeTask != null) {
                mainHandler.postDelayed(this, POLL_INTERVAL_MS)
            }
        }
    }

    private val SEARCH_HINTS = listOf(
        "tim kiem", "ban muon di dau", "di dau", "nhap dia chi", "nhap diem den",
        "diem den", "search", "where to", "tim dia diem", "tim noi den", "nhap noi den"
    )
    private val START_NAV_LABELS = setOf(
        "di ngay", "bat dau", "bat dau dan duong", "dan duong",
        "di toi day", "di den day", "start", "go now", "navigate", "go"
    )
    private val IGNORE_SUGGESTION_LABELS = setOf(
        "xoa", "huy", "dong", "gan day", "lich su", "nha", "nha rieng",
        "co quan", "cong ty", "yeu thich", "ban do", "tim kiem", "quay lai",
        "them", "bo qua", "huy bo", "clear", "cancel", "home", "work", "recent"
    )

    fun attachService(service: AccessibilityService) {
        serviceRef = WeakReference(service)
    }

    fun detachService() {
        serviceRef = null
        mainHandler.removeCallbacks(pollRunnable)
    }

    fun isActive(): Boolean = activeTask != null

    fun start(pkg: String, destination: String, previewOnly: Boolean = false, deepLinkSent: Boolean = false) {
        mainHandler.removeCallbacks(pollRunnable)
        if (serviceRef?.get() == null) {
            log("Trợ năng đang tắt — chỉ dùng deep link cho Vietmap Live")
            return
        }
        val now = SystemClock.elapsedRealtime()
        activeTask = Task(
            pkg = pkg,
            destination = destination.trim(),
            previewOnly = previewOnly,
            deepLinkSent = deepLinkSent,
            startedAt = now
        )
        log("bắt đầu auto-nav pkg=$pkg dest=\"$destination\" preview=$previewOnly deepLink=$deepLinkSent")
        mainHandler.postDelayed(pollRunnable, 900L)
    }

    fun cancel(reason: String) {
        mainHandler.removeCallbacks(pollRunnable)
        if (activeTask != null) {
            activeTask = null
            log("dừng auto-nav: $reason")
        }
    }

    fun onAccessibilityEvent(service: AccessibilityService, event: AccessibilityEvent) {
        serviceRef = WeakReference(service)
        val task = activeTask ?: return
        processNow(service, task, fromPoll = false)
    }

    private fun processNow(service: AccessibilityService, task: Task, fromPoll: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (now - task.startedAt > TASK_TIMEOUT_MS) {
            cancel("hết thời gian chờ (${TASK_TIMEOUT_MS / 1000}s) ở bước ${task.step}")
            return
        }
        if (!fromPoll && now - task.lastActionAt < THROTTLE_MS) return

        val roots = getVietmapRoots(service, task.pkg)
        if (roots.isEmpty()) {
            val activePkg = try { service.rootInActiveWindow?.packageName?.toString() } catch (_: Exception) { null }
            if (activePkg == null && !task.dumpedFind && now - task.startedAt > 2500L) {
                task.dumpedFind = true
                log("rootInActiveWindow=null (hãy tắt rồi bật lại Trợ năng Lifepro SmartVOICE!)")
            } else if (activePkg != null && activePkg != task.pkg && task.seenVietmap && activePkg != service.packageName) {
                cancel("người dùng đã rời Vietmap sang $activePkg")
            }
            return
        }

        task.seenVietmap = true
        task.lastActionAt = now

        val rootBounds = Rect().also { roots.first().getBoundsInScreen(it) }
        val nodes = ArrayList<AccessibilityNodeInfo>(96)
        try {
            for (r in roots) {
                collectNodes(r, nodes, maxNodes = 200)
            }
            if (nodes.isEmpty()) return

            // Lối tắt: nếu đã có nút "Đi ngay / Bắt đầu / Dẫn đường" -> bấm luôn (trừ khi previewOnly).
            // Ở bước FIND_SEARCH chỉ khớp nhãn chữ tường minh (không khớp resource-id chung chung để tránh bấm nhầm icon).
            if (!task.previewOnly && (task.step == Step.CLICK_GO || task.step == Step.FIND_SEARCH)) {
                val allowIdFallback = (task.step == Step.CLICK_GO)
                val goNode = findStartNavButton(nodes, allowIdFallback)
                if (goNode != null && (task.step == Step.CLICK_GO || now - task.startedAt >= 900L)) {
                    if (clickNodeOrParent(goNode)) {
                        log("đã bấm nút dẫn đường: \"${nodeLabel(goNode)}\"")
                        cancel("hoàn tất")
                        return
                    }
                }
            }

            when (task.step) {
                Step.FIND_SEARCH -> {
                    val edit = findEditText(nodes)
                    if (edit != null) {
                        task.step = Step.INPUT_TEXT
                        task.stepChangedAt = now
                        handleInputText(task, edit, now)
                        return
                    }
                    // Nếu vừa gửi deep link Google Maps, cho Vietmap 3.5s để tự xử lý lộ trình trước khi fallback bấm kính lúp
                    if (task.deepLinkSent && now - task.startedAt < DEEP_LINK_GRACE_MS) {
                        return
                    }
                    val searchBtn = findSearchTrigger(nodes, rootBounds)
                    if (searchBtn != null && clickNodeOrParent(searchBtn)) {
                        val r = Rect().also { searchBtn.getBoundsInScreen(it) }
                        log("đã bấm ô tìm kiếm: \"${nodeLabel(searchBtn)}\" [${r.left},${r.top},${r.right},${r.bottom}]")
                        task.step = Step.INPUT_TEXT
                        task.stepChangedAt = now
                    } else if (!task.dumpedFind && now - task.startedAt >= (if (task.deepLinkSent) DEEP_LINK_GRACE_MS + 1500L else 2200L)) {
                        task.dumpedFind = true
                        dumpNodesForDebug("FIND", nodes)
                    }
                }

                Step.INPUT_TEXT -> {
                    val edit = findEditText(nodes)
                    if (edit != null) {
                        handleInputText(task, edit, now)
                    } else if (now - task.stepChangedAt > 2200L) {
                        if (!task.dumpedInput) {
                            task.dumpedInput = true
                            dumpNodesForDebug("INPUT", nodes)
                        }
                        val searchBtn = findSearchTrigger(nodes, rootBounds)
                        if (searchBtn != null && clickNodeOrParent(searchBtn)) {
                            log("thử bấm lại ô tìm kiếm")
                            task.stepChangedAt = now
                        }
                    }
                }

                Step.PICK_RESULT -> {
                    if (now - task.stepChangedAt < WAIT_SUGGESTIONS_MS) return
                    val edit = findEditText(nodes)
                    val editBottom = if (edit != null) Rect().also { edit.getBoundsInScreen(it) }.bottom else 0
                    val suggestion = findBestSuggestion(nodes, task.destination, editBottom)
                    if (suggestion != null && clickNodeOrParent(suggestion)) {
                        log("đã chọn kết quả: \"${nodeLabel(suggestion)}\"")
                        if (task.previewOnly) {
                            cancel("hoàn tất xem trước")
                        } else {
                            task.step = Step.CLICK_GO
                            task.stepChangedAt = now
                        }
                    } else if (!task.dumpedPick && now - task.stepChangedAt >= 3000L) {
                        task.dumpedPick = true
                        dumpNodesForDebug("PICK", nodes)
                    }
                }

                Step.CLICK_GO -> {
                    if (now - task.stepChangedAt < WAIT_ROUTE_MS) return
                    val goNode = findStartNavButton(nodes, allowIdFallback = true)
                    if (goNode != null && clickNodeOrParent(goNode)) {
                        log("đã bấm nút dẫn đường: \"${nodeLabel(goNode)}\"")
                        cancel("hoàn tất")
                    } else if (!task.dumpedGo && now - task.stepChangedAt >= 3000L) {
                        task.dumpedGo = true
                        dumpNodesForDebug("GO", nodes)
                    }
                }
            }
        } finally {
            // Android 9-12 (API < 33) cần recycle node tránh rò rỉ pool binder
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
                for (n in nodes) {
                    @Suppress("DEPRECATION")
                    try { n.recycle() } catch (_: Exception) {}
                }
            }
        }
    }

    private fun getVietmapRoots(service: AccessibilityService, targetPkg: String): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        try {
            val active = service.rootInActiveWindow
            if (active != null && isVietmapPkg(active.packageName?.toString(), targetPkg)) {
                out += active
            }
        } catch (_: Exception) {}
        try {
            val wins = service.windows
            if (wins != null) {
                for (w in wins) {
                    val r = w.root ?: continue
                    if (isVietmapPkg(r.packageName?.toString(), targetPkg) && out.none { it == r }) {
                        out += r
                    }
                }
            }
        } catch (_: Exception) {}
        return out
    }

    private fun isVietmapPkg(pkg: String?, targetPkg: String): Boolean {
        if (pkg.isNullOrBlank()) return false
        return pkg == targetPkg || "vietmap" in pkg.lowercase()
    }

    private fun handleInputText(task: Task, edit: AccessibilityNodeInfo, now: Long) {
        val current = edit.text?.toString()?.trim().orEmpty()
        if (normalize(current) == normalize(task.destination)) {
            task.step = Step.PICK_RESULT
            task.stepChangedAt = now
            return
        }
        try {
            edit.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            edit.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        } catch (_: Exception) {}

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, task.destination)
        }
        val ok = try { edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) } catch (_: Exception) { false }
        if (ok) {
            log("đã nhập điểm đến: \"${task.destination}\"")
            task.step = Step.PICK_RESULT
            task.stepChangedAt = now
        }
    }

    private fun findEditText(nodes: List<AccessibilityNodeInfo>): AccessibilityNodeInfo? {
        nodes.firstOrNull { isEditText(it) && it.isFocused }?.let { return it }
        return nodes.firstOrNull { isEditText(it) }
    }

    private fun isEditText(n: AccessibilityNodeInfo): Boolean {
        if (!n.isVisibleToUser) return false
        val cls = n.className?.toString() ?: ""
        return n.isEditable || cls.contains("EditText", ignoreCase = true)
    }

    private fun findSearchTrigger(nodes: List<AccessibilityNodeInfo>, rootBounds: Rect): AccessibilityNodeInfo? {
        // 1. Theo nhãn chữ/mô tả (kể cả multi-line trên Flutter)
        for (n in nodes) {
            if (!n.isVisibleToUser) continue
            val lbl = normalize(nodeLabel(n))
            if (lbl.isNotEmpty() && SEARCH_HINTS.any { it in lbl }) return n
        }
        // 2. Theo resource-id chứa search / find / dest / address / query
        for (n in nodes) {
            if (!n.isVisibleToUser) continue
            val id = n.viewIdResourceName?.lowercase() ?: continue
            if ("search" in id || "find" in id || "dest" in id || "address" in id || "query" in id) {
                return n
            }
        }
        // 3. V3.0.4: Vietmap Live (Flutter) màn bản đồ chính có 2 icon vuông không nhãn ở góc dưới-trái:
        //    [trái nhất] = Menu (≡), [thứ 2 từ trái sang] = Kính lúp tìm kiếm (🔍).
        val screenW = rootBounds.width().takeIf { it > 0 } ?: 1000
        val screenH = rootBounds.height().takeIf { it > 0 } ?: 600
        val bottomThreshold = rootBounds.top + (screenH * 0.65f).toInt()
        val leftMax = rootBounds.left + (screenW * 0.35f).toInt()

        val bottomLeftIcons = nodes.mapNotNull { n ->
            if (!n.isVisibleToUser || !n.isClickable || nodeLabel(n).isNotEmpty()) return@mapNotNull null
            val r = Rect().also { n.getBoundsInScreen(it) }
            val w = r.width()
            val h = r.height()
            if (w !in 32..200 || h !in 32..200) return@mapNotNull null
            val ratio = w.toFloat() / h.toFloat()
            if (ratio < 0.7f || ratio > 1.4f) return@mapNotNull null
            if (r.top < bottomThreshold || r.left > leftMax) return@mapNotNull null
            n to r
        }.sortedBy { it.second.left }

        if (bottomLeftIcons.size >= 2) {
            return bottomLeftIcons[1].first
        }
        return null
    }

    private fun findBestSuggestion(
        nodes: List<AccessibilityNodeInfo>,
        destination: String,
        editBottom: Int
    ): AccessibilityNodeInfo? {
        val destWords = normalize(destination).split(Regex("\\s+")).filter { it.length >= 2 }
        val candidates = mutableListOf<Pair<AccessibilityNodeInfo, Int>>()

        for (n in nodes) {
            if (!n.isVisibleToUser || isEditText(n)) continue
            val rect = Rect().also { n.getBoundsInScreen(it) }
            if (rect.height() < 36 || rect.top < editBottom) continue
            val label = nodeLabel(n).trim()
            if (label.length < 3) continue
            val norm = normalize(label)
            if (norm in IGNORE_SUGGESTION_LABELS) continue
            val clickableTarget = findClickableAncestor(n) ?: continue
            val targetRect = Rect().also { clickableTarget.getBoundsInScreen(it) }
            if (targetRect.top < editBottom) continue

            val overlapScore = destWords.count { it in norm }
            val inListBonus = if (isInsideList(clickableTarget)) 2 else 0
            val score = overlapScore * 3 + inListBonus
            candidates += clickableTarget to score
        }

        if (candidates.isEmpty()) return null
        return candidates
            .distinctBy { it.first }
            .sortedWith(
                compareByDescending<Pair<AccessibilityNodeInfo, Int>> { it.second }
                    .thenBy { Rect().also { r -> it.first.getBoundsInScreen(r) }.top }
            )
            .firstOrNull()?.first
    }

    private fun findStartNavButton(nodes: List<AccessibilityNodeInfo>, allowIdFallback: Boolean): AccessibilityNodeInfo? {
        for (n in nodes) {
            if (!n.isVisibleToUser) continue
            val norm = normalize(nodeLabel(n))
            if (norm in START_NAV_LABELS) return n
        }
        if (!allowIdFallback) return null
        for (n in nodes) {
            if (!n.isVisibleToUser) continue
            val id = n.viewIdResourceName?.lowercase() ?: continue
            if (("start" in id || "navigate" in id || "btn_go" in id || "direction" in id) && n.isClickable) {
                return n
            }
        }
        return null
    }

    private fun dumpNodesForDebug(stage: String, nodes: List<AccessibilityNodeInfo>) {
        val summary = nodes
            .filter { it.isVisibleToUser && (it.isClickable || nodeLabel(it).isNotEmpty() || !it.viewIdResourceName.isNullOrEmpty()) }
            .take(18)
            .joinToString(" | ") { n ->
                val cls = n.className?.toString()?.substringAfterLast('.') ?: "?"
                val id = n.viewIdResourceName?.substringAfterLast('/') ?: ""
                val lbl = nodeLabel(n).replace("\n", " ").take(24)
                val r = Rect().also { n.getBoundsInScreen(it) }
                "$cls(id=$id,txt='$lbl',clk=${n.isClickable},[${r.left},${r.top},${r.right},${r.bottom}])"
            }
        log("UI[$stage] (${nodes.size} nodes): $summary")
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        val target = findClickableAncestor(node) ?: node
        return try { target.performAction(AccessibilityNodeInfo.ACTION_CLICK) } catch (_: Exception) { false }
    }

    private fun findClickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var cur: AccessibilityNodeInfo? = node
        var depth = 0
        while (cur != null && depth < 5) {
            if (cur.isClickable && cur.isEnabled) return cur
            cur = cur.parent
            depth++
        }
        return null
    }

    private fun isInsideList(node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node.parent
        var depth = 0
        while (cur != null && depth < 5) {
            val cls = cur.className?.toString() ?: ""
            if ("RecyclerView" in cls || "ListView" in cls || "ScrollView" in cls) return true
            cur = cur.parent
            depth++
        }
        return false
    }

    private fun collectNodes(root: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>, maxNodes: Int) {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty() && out.size < maxNodes) {
            val n = queue.removeFirst()
            out.add(n)
            val count = n.childCount
            for (i in 0 until count) {
                val child = try { n.getChild(i) } catch (_: Exception) { null }
                if (child != null) queue.add(child)
            }
        }
    }

    private fun nodeLabel(n: AccessibilityNodeInfo): String {
        val t = n.text?.toString()?.trim().orEmpty()
        if (t.isNotEmpty()) return t
        return n.contentDescription?.toString()?.trim().orEmpty()
    }

    private fun normalize(s: String): String {
        val nfd = Normalizer.normalize(s, Normalizer.Form.NFD)
        return nfd.replace(Regex("\\p{Mn}+"), "")
            .replace('đ', 'd').replace('Đ', 'd')
            .lowercase().trim()
    }

    private fun log(msg: String) {
        try { TriggerSignals.record("VietmapAuto", msg) } catch (_: Exception) {}
    }
}
