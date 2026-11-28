package com.khaled.tikinbox

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

class TikService : AccessibilityService() {

    companion object {
        @Volatile var instance: TikService? = null
        @Volatile var lastDump: String = ""
        val PKGS = listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")
        val MARKERS = listOf("all activity", "كل النشاط")
    }

    private val h = Handler(Looper.getMainLooper())
    private val db by lazy { Db(this) }
    private var last = 0L
    private var pulling = false
    private var idle = 0
    private var steps = 0
    private var waits = 0
    private var pullStart = 0L

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        val pkg = e?.packageName?.toString() ?: return
        if (!PKGS.contains(pkg)) return
        val now = System.currentTimeMillis()
        if (now - last < 800) return
        last = now
        val root = rootInActiveWindow ?: return
        lastDump = dump(root)
        if (onActivity(root)) scan(root, now)
    }

    private fun dump(n: AccessibilityNodeInfo?, d: Int = 0, sb: StringBuilder = StringBuilder()): String {
        if (n == null || d > 30 || sb.length > 12000) return sb.toString()
        val t = n.text?.toString() ?: ""
        val c = n.contentDescription?.toString() ?: ""
        sb.append("  ".repeat(d))
        sb.append(n.className?.toString()?.substringAfterLast('.') ?: "")
        if (n.isScrollable) sb.append(" [S]")
        if (n.isClickable) sb.append(" [C]")
        if (t.isNotEmpty()) sb.append(" t=").append(t.take(80))
        if (c.isNotEmpty()) sb.append(" d=").append(c.take(80))
        sb.append('\n')
        for (i in 0 until n.childCount) dump(n.getChild(i), d + 1, sb)
        return sb.toString()
    }

    private fun texts(n: AccessibilityNodeInfo?, out: MutableList<String>, d: Int = 0) {
        if (n == null || d > 25) return
        val t = n.text?.toString()?.trim() ?: ""
        val c = n.contentDescription?.toString()?.trim() ?: ""
        if (t.isNotEmpty()) out.add(t) else if (c.isNotEmpty()) out.add(c)
        for (i in 0 until n.childCount) texts(n.getChild(i), out, d + 1)
    }

    private fun onActivity(root: AccessibilityNodeInfo): Boolean {
        val all = ArrayList<String>()
        texts(root, all)
        return all.any { t ->
            val l = t.lowercase().trim()
            MARKERS.any { m -> l.contains(m) } || l == "activity" || l == "النشاط"
        }
    }

    private fun scrollables(n: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>, d: Int = 0) {
        if (n == null || d > 30) return
        if (n.isScrollable) out.add(n)
        for (i in 0 until n.childCount) scrollables(n.getChild(i), out, d + 1)
    }

    private fun bestList(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val l = ArrayList<AccessibilityNodeInfo>()
        scrollables(root, l)
        val b = l.maxByOrNull { it.childCount }
        return if (b != null && b.childCount > 0) b else null
    }

    private fun keyOf(t: String): String {
        var s = t.lowercase()
        s = s.replace(Regex("[0-9٠-٩]+\\s*[a-zA-Zء-ي]{0,8}"), " ")
        s = s.replace(Regex("\\b(ago|now|yesterday)\\b"), " ")
        s = s.replace("قبل", " ").replace("منذ", " ").replace("الآن", " ").replace("أمس", " ")
        return s.replace(Regex("\\s+"), " ").trim()
    }

    private fun scan(root: AccessibilityNodeInfo, ts: Long): Int {
        val list = bestList(root) ?: return 0
        var added = 0
        for (i in list.childCount - 1 downTo 0) {
            val row = list.getChild(i) ?: continue
            val parts = ArrayList<String>()
            texts(row, parts)
            val txt = parts.joinToString(" · ")
            if (txt.length < 6) continue
            val kind = kindOf(txt)
            if (kind == "other") continue
            if (db.add(keyOf(txt), txt, kind, ts)) added++
        }
        return added
    }

    private fun clickByText(root: AccessibilityNodeInfo, vararg labels: String): Boolean {
        for (lb in labels) {
            val ns = root.findAccessibilityNodeInfosByText(lb) ?: continue
            for (n in ns) {
                var c: AccessibilityNodeInfo? = n
                var d = 0
                while (c != null && !c.isClickable && d < 6) {
                    c = c.parent
                    d++
                }
                if (c != null && c.isClickable) {
                    c.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    return true
                }
            }
        }
        return false
    }

    private fun clickBottom(root: AccessibilityNodeInfo, vararg labels: String): Boolean {
        val hh = resources.displayMetrics.heightPixels
        for (lb in labels) {
            val ns = root.findAccessibilityNodeInfosByText(lb) ?: continue
            for (n in ns) {
                val r = Rect()
                n.getBoundsInScreen(r)
                if (r.top < hh * 0.8) continue
                var c: AccessibilityNodeInfo? = n
                var d = 0
                while (c != null && !c.isClickable && d < 6) {
                    c = c.parent
                    d++
                }
                if (c != null && c.isClickable) {
                    c.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    return true
                }
            }
        }
        return false
    }

    fun startPull() {
        pulling = true
        idle = 0
        steps = 0
        waits = 0
        pullStart = System.currentTimeMillis()
        h.postDelayed({ pullStep() }, 2500)
    }

    private fun stopPull(msg: String) {
        pulling = false
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    private fun pullStep() {
        if (!pulling) return
        val root = rootInActiveWindow
        val pkg = root?.packageName?.toString()
        if (root == null || pkg == null || !PKGS.contains(pkg)) {
            waits++
            if (waits > 30) stopPull("ما فتح تيك توك") else h.postDelayed({ pullStep() }, 2000)
            return
        }
        if (!onActivity(root)) {
            waits++
            if (waits > 30) {
                stopPull("ما لقيت صفحة النشاط. افتح الوارد يدوياً وارجع اضغط اسحب")
                return
            }
            if (!clickByText(root, "Activity & new followers", "new followers", "المتابعين الجدد", "المتابعون الجدد", "متابعين جدد")) {
                clickBottom(root, "Inbox", "صندوق الوارد", "الوارد")
            }
            h.postDelayed({ pullStep() }, 2000)
            return
        }
        val n = scan(root, pullStart - steps * 1000L)
        if (n == 0) idle++ else idle = 0
        val moved = bestList(root)?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) ?: false
        steps++
        if (!moved || idle >= 4 || steps > 150) {
            stopPull("خلصت. المحفوظ: " + db.count() + " تنبيه")
            return
        }
        h.postDelayed({ pullStep() }, 1500)
    }
}
