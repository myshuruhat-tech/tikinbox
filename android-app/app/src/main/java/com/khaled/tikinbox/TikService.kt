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
        val END_MARKERS = listOf("suggested accounts", "حسابات مقترحة", "حسابات مقترحه")
    }

    private val h = Handler(Looper.getMainLooper())
    private val db by lazy { Db(this) }
    private var last = 0L
    private var pulling = false
    private var steps = 0
    private var waits = 0
    private var va = 0
    private var stuck = 0
    private var pullStart = 0L
    private var mode = 0
    private var gKind = ""
    private var gTs = 0L
    private var gStep = 0
    private var gStuck = 0
    private val gSeen = HashSet<String>()
    private val todo = HashSet<String>()
    private val seen = HashSet<String>()
    private val cnt = HashMap<String, Int>()
    private val openedRows = HashSet<String>()
    private val pending = ArrayList<Triple<String, String, Long>>()
    private val cSeen = HashSet<String>()
    private var cStage = 0
    private var cStep = 0
    private var cStuck = 0
    private var cWait = 0
    private var cRetry = 0
    private var cBase = 0L
    private val g1 = Regex("and\\s+(\\d+)\\s+others?", RegexOption.IGNORE_CASE)
    private val g2 = Regex("و\\s*(\\d+)\\s*(آخرين|آخر|أخرى|آخرون|اخرين)")
    private val s1 = Regex("^(.*?)\\s+(liked|saved|reposted|added)\\b", RegexOption.IGNORE_CASE)
    private val junk = setOf("follow", "follow back", "following", "friends", "message", "remove", "view all", "متابعة", "متابعة بالمثل", "يتابع", "أصدقاء", "رسالة", "إزالة")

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
        if (!pulling && onActivity(root)) scan(root, now)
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

    private fun endReached(root: AccessibilityNodeInfo): Boolean {
        val all = ArrayList<String>()
        texts(root, all)
        return all.any { t ->
            val l = t.lowercase()
            END_MARKERS.any { m -> l.contains(m) }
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

    private fun parseN(t: String): Int {
        val m = g1.find(t) ?: g2.find(t)
        return m?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    private fun scan(root: AccessibilityNodeInfo, ts: Long): Int {
        val list = bestList(root) ?: return 0
        var fresh = 0
        for (i in list.childCount - 1 downTo 0) {
            val row = list.getChild(i) ?: continue
            val parts = ArrayList<String>()
            texts(row, parts)
            val txt = parts.joinToString(" · ")
            if (txt.length < 6) continue
            if (seen.add(keyOf(txt))) fresh++
            val low = txt.lowercase()
            if (low.contains("follow back") || low.contains("people you may know") || low.contains("suggested")) continue
            val kind = kindOf(txt)
            if (kind == "other") continue
            if (kind == "comment") continue
            if (kind == "like" || kind == "repost" || kind == "save") {
                if (pulling && parseN(txt) == 0) {
                    val m = s1.find(txt)
                    if (m != null) {
                        val names = m.groupValues[1].replace(" and ", ", ").split(",")
                        for (nm0 in names) {
                            val nm = nm0.trim().trimEnd('·', ' ')
                            if (nm.isNotEmpty()) pending.add(Triple(kind, nm, ts))
                        }
                    }
                }
                continue
            }
            db.add(keyOf(txt), txt, kind, ts)
        }
        return fresh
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

    private fun openNextGroup(root: AccessibilityNodeInfo): Boolean {
        val list = bestList(root) ?: return false
        for (i in 0 until list.childCount) {
            val row = list.getChild(i) ?: continue
            val parts = ArrayList<String>()
            texts(row, parts)
            val txt = parts.joinToString(" · ")
            if (parseN(txt) == 0) continue
            val kind = kindOf(txt)
            if (kind != "like" && kind != "repost" && kind != "save") continue
            val rk = keyOf(txt)
            if ((cnt[kind] ?: 0) >= 3 || openedRows.contains(rk)) continue
            openedRows.add(rk)
            cnt[kind] = (cnt[kind] ?: 0) + 1
            todo.remove(kind)
            var c: AccessibilityNodeInfo? = row
            var d = 0
            while (c != null && !c.isClickable && d < 6) {
                c = c.parent
                d++
            }
            if (c == null || !c.isClickable) continue
            gKind = kind
            gTs = pullStart - steps * 1000L
            gStep = 0
            gStuck = 0
            gSeen.clear()
            stuck = 0
            mode = 1
            c.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            h.postDelayed({ pullStep() }, 2000)
            return true
        }
        return false
    }

    private fun readNames(root: AccessibilityNodeInfo): List<String> {
        val out = ArrayList<String>()
        val list = bestList(root) ?: return out
        for (i in 0 until list.childCount) {
            val row = list.getChild(i) ?: continue
            val ps = ArrayList<String>()
            texts(row, ps)
            for (t in ps) {
                val l = t.lowercase().trim()
                if (l.length < 2 || junk.contains(l) || l.contains(" your ") || l.contains(" liked") || l.contains(" saved")) continue
                out.add(t.trim())
                break
            }
        }
        return out
    }

    private fun groupStep(root: AccessibilityNodeInfo) {
        gStep++
        if (onActivity(root)) {
            if (gStep > 3) mode = 0
            h.postDelayed({ pullStep() }, 1500)
            return
        }
        var fresh = 0
        for (nm in readNames(root)) {
            if (gSeen.add(nm)) {
                fresh++
                db.add("g|" + gKind + "|" + nm.lowercase(), nm + " · " + (KIND_AR[gKind] ?: ""), gKind, gTs)
            }
        }
        val moved = bestList(root)?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) ?: false
        if (!moved || fresh == 0) gStuck++ else gStuck = 0
        if (gStuck >= 4 || gStep > 80) {
            mode = 0
            performGlobalAction(GLOBAL_ACTION_BACK)
            h.postDelayed({ pullStep() }, 1800)
            return
        }
        h.postDelayed({ pullStep() }, if (gStuck > 0) 2500L else 1200L)
    }

    private fun clickExact(root: AccessibilityNodeInfo, top: Boolean, vararg labels: String): Boolean {
        val hh = resources.displayMetrics.heightPixels
        for (lb in labels) {
            val ns = root.findAccessibilityNodeInfosByText(lb) ?: continue
            for (n in ns) {
                val t = (n.text?.toString() ?: n.contentDescription?.toString() ?: "").trim()
                if (!t.equals(lb, true)) continue
                if (top) {
                    val r = Rect()
                    n.getBoundsInScreen(r)
                    if (r.top > hh * 0.2) continue
                }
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

    private fun finishMain() {
        for (p in pending) {
            if (todo.contains(p.first)) {
                db.add("g|" + p.first + "|" + p.second.lowercase(), p.second + " · " + (KIND_AR[p.first] ?: ""), p.first, p.third)
            }
        }
        pending.clear()
        cSeen.clear()
        cStage = 0
        cStep = 0
        cStuck = 0
        cWait = 0
        cRetry = 0
        cBase = pullStart - (steps + 5) * 1000L
        mode = 2
        h.postDelayed({ pullStep() }, 1000)
    }

    private fun commentRead(root: AccessibilityNodeInfo, ts: Long): Int {
        val list = bestList(root) ?: return 0
        var fresh = 0
        for (i in list.childCount - 1 downTo 0) {
            val row = list.getChild(i) ?: continue
            val ps = ArrayList<String>()
            texts(row, ps)
            val txt = ps.joinToString(" · ")
            if (txt.length < 6) continue
            val low = txt.lowercase()
            if (low.contains("suggested") || low.contains("people you may know") || low.contains("follow back")) continue
            val k = keyOf(txt)
            if (cSeen.add(k)) fresh++
            db.add("c|" + k, txt, "comment", ts)
        }
        return fresh
    }

    private fun commentStep(root: AccessibilityNodeInfo) {
        cStep++
        if (cStage == 0) {
            if (clickExact(root, false, "comments", "التعليقات")) {
                cStage = 2
            } else if (clickExact(root, true, "activity", "النشاط")) {
                cStage = 1
                cWait = 0
            } else {
                cRetry++
                if (cRetry > 5) {
                    stopPull("ما لقيت فلتر التعليقات. المحفوظ: " + db.count())
                    return
                }
            }
            h.postDelayed({ pullStep() }, 1800)
            return
        }
        if (cStage == 1) {
            if (clickExact(root, false, "comments", "التعليقات")) {
                cStage = 2
            } else {
                cWait++
                if (cWait > 4) {
                    cStage = 0
                    cRetry++
                    if (cRetry > 2) {
                        stopPull("ما قدرت أفتح فلتر التعليقات. المحفوظ: " + db.count())
                        return
                    }
                }
            }
            h.postDelayed({ pullStep() }, 1800)
            return
        }
        val fresh = commentRead(root, cBase - cStep * 1000L)
        if (endReached(root)) {
            stopPull("خلصت. المحفوظ: " + db.count())
            return
        }
        val moved = bestList(root)?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) ?: false
        if (!moved || fresh == 0) cStuck++ else cStuck = 0
        if (cStuck >= 4 || cStep > 100) {
            stopPull("خلصت. المحفوظ: " + db.count())
            return
        }
        h.postDelayed({ pullStep() }, if (cStuck > 0) 2500L else 1500L)
    }

    fun startPull() {
        pulling = true
        steps = 0
        waits = 0
        va = 0
        stuck = 0
        mode = 0
        seen.clear()
        pending.clear()
        todo.clear()
        cnt.clear()
        openedRows.clear()
        todo.addAll(listOf("like", "repost", "save"))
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
        if (mode == 1) {
            groupStep(root)
            return
        }
        if (mode == 2) {
            commentStep(root)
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
        if (va < 3 && clickByText(root, "View all", "عرض الكل", "عرض الجميع")) {
            va++
            h.postDelayed({ pullStep() }, 2000)
            return
        }
        val fresh = scan(root, pullStart - steps * 1000L)
        if (openNextGroup(root)) return
        if (endReached(root)) {
            finishMain()
            return
        }
        val moved = bestList(root)?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) ?: false
        steps++
        if (!moved || fresh == 0) stuck++ else stuck = 0
        if (stuck >= 4 || steps > 150) {
            finishMain()
            return
        }
        h.postDelayed({ pullStep() }, if (stuck > 0) 2500L else 1500L)
    }
}
