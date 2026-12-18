package com.sahayak.health.app

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Healix's accessibility service. It does one thing: after the person asks Healix to
 * play something on YouTube or YouTube Music, it taps the first non-sponsored result
 * once. It only receives events from those two apps (see healix_accessibility.xml),
 * only acts in the 15 seconds after such a request, never types, reads nothing else
 * and keeps nothing.
 */
class HealixAccessibility : AccessibilityService() {
    companion object {
        @Volatile private var armedPackage: String? = null
        @Volatile private var armedUntil = 0L

        fun armFirstResult(pkg: String) {
            armedPackage = pkg
            armedUntil = SystemClock.elapsedRealtime() + 15_000L
        }

        private val skip = listOf("sponsored", "ad ·", "advert", "प्रायोजित", "shorts", "filter", "search", "voice", "cast", "account", "notifications")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = armedPackage ?: return
        if (SystemClock.elapsedRealtime() > armedUntil) { armedPackage = null; return }
        if (event?.packageName?.toString() != pkg) return
        val root = rootInActiveWindow ?: return
        val target = findResult(root, 0) ?: return
        if (target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            armedPackage = null
        }
    }

    /** The first clickable node that looks like a video result ("… views … play video"). */
    private fun findResult(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > 40) return null
        val desc = (node.contentDescription ?: "").toString().lowercase()
        if (desc.isNotEmpty() && skip.none { desc.startsWith(it) || desc.contains(" $it ") } &&
            (desc.contains("play video") || desc.contains(" views") || desc.contains("व्यू") || desc.contains(" plays"))) {
            val c = clickable(node)
            if (c != null && !desc.contains("sponsored")) return c
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findResult(child, depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun clickable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var n: AccessibilityNodeInfo? = node
        var hops = 0
        while (n != null && hops < 6) {
            if (n.isClickable) return n
            n = n.parent; hops++
        }
        return null
    }

    override fun onInterrupt() {}
}
