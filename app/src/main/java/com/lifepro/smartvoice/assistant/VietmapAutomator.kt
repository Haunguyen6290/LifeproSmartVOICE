package com.lifepro.smartvoice.assistant

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.text.Normalizer

/**
 * Tự động thao tác UI bên trong Vietmap Live (Tầng 2 khi deep link chỉ mở app mà không tự tìm/dẫn đường).
 *
 * Chỉ chạy khi có tác vụ đang chờ (tối đa 16 giây) và chỉ tác động đúng package Vietmap.
 * Bình thường không tiêu tốn CPU vì thoát ngay ở dòng đầu tiên.
 */
object VietmapAutomator {

    private const val TASK_TIMEOUT_MS = 16_000L
    private const val THROTTLE_MS = 350L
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
        val startedAt: Long,
        var step: Step = Step.FIND_SEARCH,
        var stepChangedAt: Long = startedAt,
        var seenVietmap: Boolean = false,
        var lastActionAt: Long = 0L
    )

    @Volatile
    private var activeTask: Task? = null

    private val SEARCH_HINTS = listOf(
        "tim kiem", "ban muon di dau", "nhap dia chi", "nhap diem den",
        "diem den", "search", "where to", "tim dia diem"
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

    fun isActive(): Boolean = activeTask != null

    fun start(pkg: String, destination: String, previewOnly: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        activeTask = Task(
            pkg = pkg,
            destination = destination.trim(),
            previewOnly = previewOnly,
            startedAt = now
        )
        log("bắt đầu auto-nav pkg=$pkg dest=\"$destination\" preview=$previewOnly")
    }

    fun cancel(reason: String) {
        if (activeTask != null) {
            activeTask = null
            log("dừng auto-nav: $reason")
        }
    }

    fun onAccessibilityEvent(service: AccessibilityService, event: AccessibilityEvent) {
        val task = activeTask ?: return
        val now = SystemClock.elapsedRealtime()
        if (now - task.startedAt > TASK_TIMEOUT_MS) {
            cancel("hết thời gian chờ (${TASK_TIMEOUT_MS / 1000}s)")
            return
        }
        if (now - task.lastActionAt < THROTTLE_MS) return

        val root = try { service.rootInActiveWindow } catch (_: Exception) { null } ?: return
        val curPkg = root.packageName?.toString() ?: return

        if (curPkg != task.pkg) {
            // Đã vào Vietmap rồi mà người dùng chuyển sang app khác -> hủy ngay
            if (task.seenVietmap && curPkg != service.packageName) {
                cancel("người dùng đã rời Vietmap sang $curPkg")
            }
            return
        }
        task.seenVietmap = true
        task.lastActionAt = now

        val nodes = collectNodes(root, maxNodes = 180)
        if (nodes.isEmpty()) return

        // Lối tắt: nếu màn hình đã có nút "Đi ngay / Bắt đầu / Dẫn đường" (VD: deep link đã tìm sẵn điểm đến
        // hoặc vừa chọn xong kết quả) -> bấm luôn nếu không phải previewOnly
        if (!task.previewOnly && (task.step == Step.CLICK_GO || task.step == Step.FIND_SEARCH)) {
            val goNode = findStartNavButton(nodes)
            if (goNode != null && (task.step == Step.CLICK_GO || now - task.startedAt >= 900L)) {
                if (clickNodeOrParent(goNode)) {
                    log("đã bấm nút dẫn đường: \"${nodeLabel(goNode)}\"")
                    activeTask = null
                    return
                }
            }
        }

        when (task.step) {
            Step.FIND_SEARCH -> {
                // Nếu trên màn hình đã có sẵn EditText -> nhảy thẳng sang bước nhập chữ
                val edit = findEditText(nodes)
                if (edit != null) {
                    task.step = Step.INPUT_TEXT
                    task.stepChangedAt = now
                    handleInputText(task, edit, now)
                    return
                }
                val searchBtn = findSearchTrigger(nodes)
                if (searchBtn != null && clickNodeOrParent(searchBtn)) {
                    log("đã bấm ô tìm kiếm: \"${nodeLabel(searchBtn)}\" id=${searchBtn.viewIdResourceName}")
                    task.step = Step.INPUT_TEXT
                    task.stepChangedAt = now
                }
            }

            Step.INPUT_TEXT -> {
                val edit = findEditText(nodes)
                if (edit != null) {
                    handleInputText(task, edit, now)
                } else if (now - task.stepChangedAt > 2500L) {
                    // Nếu bấm lần đầu chưa mở ô nhập, thử bấm lại nút search
                    val searchBtn = findSearchTrigger(nodes)
                    if (searchBtn != null && clickNodeOrParent(searchBtn)) {
                        log("thử bấm lại ô tìm kiếm")
                        task.stepChangedAt = now
                    }
                }
            }

            Step.PICK_RESULT -> {
                // Đợi danh sách gợi ý tải về từ server Vietmap
                if (now - task.stepChangedAt < WAIT_SUGGESTIONS_MS) return
                val edit = findEditText(nodes)
                val editBottom = if (edit != null) Rect().also { edit.getBoundsInScreen(it) }.bottom else 0
                val suggestion = findBestSuggestion(nodes, task.destination, editBottom)
                if (suggestion != null && clickNodeOrParent(suggestion)) {
                    log("đã chọn kết quả: \"${nodeLabel(suggestion)}\"")
                    if (task.previewOnly) {
                        activeTask = null
                    } else {
                        task.step = Step.CLICK_GO
                        task.stepChangedAt = now
                    }
                }
            }

            Step.CLICK_GO -> {
                if (now - task.stepChangedAt < WAIT_ROUTE_MS) return
                val goNode = findStartNavButton(nodes)
                if (goNode != null && clickNodeOrParent(goNode)) {
                    log("đã bấm nút dẫn đường: \"${nodeLabel(goNode)}\"")
                    activeTask = null
                }
            }
        }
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
        // Ưu tiên EditText đang focus
        nodes.firstOrNull { isEditText(it) && it.isFocused }?.let { return it }
        return nodes.firstOrNull { isEditText(it) }
    }

    private fun isEditText(n: AccessibilityNodeInfo): Boolean {
        if (!n.isVisibleToUser) return false
        val cls = n.className?.toString() ?: ""
        return n.isEditable || cls.contains("EditText", ignoreCase = true)
    }

    private fun findSearchTrigger(nodes: List<AccessibilityNodeInfo>): AccessibilityNodeInfo? {
        // 1. Theo nhãn chữ/mô tả quen thuộc
        for (n in nodes) {
            if (!n.isVisibleToUser) continue
            val lbl = normalize(nodeLabel(n))
            if (lbl.isNotEmpty() && SEARCH_HINTS.any { it in lbl }) return n
        }
        // 2. Theo resource-id chứa "search"
        for (n in nodes) {
            if (!n.isVisibleToUser) continue
            val id = n.viewIdResourceName?.lowercase() ?: continue
            if ("search" in id && ("btn" in id || "bar" in id || "box" in id || "edt" in id || "et_" in id || "tv_" in id || "iv_" in id || "layout" in id || n.isClickable)) {
                return n
            }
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
            // Bỏ qua chính dòng chữ đang gõ trong ô tìm kiếm nếu trùng hệt mà không nằm trong list
            val clickableTarget = findClickableAncestor(n) ?: continue
            val targetRect = Rect().also { clickableTarget.getBoundsInScreen(it) }
            if (targetRect.top < editBottom) continue

            val overlapScore = destWords.count { it in norm }
            val inListBonus = if (isInsideList(clickableTarget)) 2 else 0
            val score = overlapScore * 3 + inListBonus
            candidates += clickableTarget to score
        }

        if (candidates.isEmpty()) return null
        // Ưu tiên điểm khớp cao nhất, hòa thì lấy dòng trên cùng (top nhỏ nhất)
        return candidates
            .distinctBy { it.first }
            .sortedWith(
                compareByDescending<Pair<AccessibilityNodeInfo, Int>> { it.second }
                    .thenBy { Rect().also { r -> it.first.getBoundsInScreen(r) }.top }
            )
            .firstOrNull()?.first
    }

    private fun findStartNavButton(nodes: List<AccessibilityNodeInfo>): AccessibilityNodeInfo? {
        for (n in nodes) {
            if (!n.isVisibleToUser) continue
            val norm = normalize(nodeLabel(n))
            if (norm in START_NAV_LABELS) return n
        }
        for (n in nodes) {
            if (!n.isVisibleToUser) continue
            val id = n.viewIdResourceName?.lowercase() ?: continue
            if (("start" in id || "navigate" in id || "btn_go" in id || "direction" in id) && n.isClickable) {
                return n
            }
        }
        return null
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

    private fun collectNodes(root: AccessibilityNodeInfo, maxNodes: Int): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>(64)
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
        return out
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
