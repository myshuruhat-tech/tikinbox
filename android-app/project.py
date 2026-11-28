import os

F = {}

F["settings.gradle"] = r'''pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "TikInbox"
include ':app'
'''

F["build.gradle"] = r'''plugins {
    id 'com.android.application' version '8.5.2' apply false
    id 'org.jetbrains.kotlin.android' version '1.9.24' apply false
}
'''

F["app/build.gradle"] = r'''plugins {
    id 'com.android.application'
    id 'org.jetbrains.kotlin.android'
}

android {
    namespace 'com.khaled.tikinbox'
    compileSdk 34

    defaultConfig {
        applicationId 'com.khaled.tikinbox'
        minSdk 26
        targetSdk 34
        versionCode 1
        versionName '1.0'
    }
    compileOptions {
        sourceCompatibility JavaVersion.VERSION_17
        targetCompatibility JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = '17'
    }
    signingConfigs {
        release {
            storeFile file('tikinbox.p12')
            storePassword 'tikinbox123'
            keyAlias 'tikinbox'
            keyPassword 'tikinbox123'
            storeType 'pkcs12'
        }
    }
    buildTypes {
        debug {
            signingConfig signingConfigs.release
        }
    }
}
'''

F["app/src/main/AndroidManifest.xml"] = r'''<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <queries>
        <package android:name="com.zhiliaoapp.musically" />
        <package android:name="com.ss.android.ugc.trill" />
    </queries>

    <application
        android:label="@string/app_name"
        android:supportsRtl="true"
        android:theme="@android:style/Theme.Material.Light.NoActionBar">

        <activity
            android:name=".MainActivity"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>

        <service
            android:name=".TikService"
            android:exported="false"
            android:label="@string/app_name"
            android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE">
            <intent-filter>
                <action android:name="android.accessibilityservice.AccessibilityService" />
            </intent-filter>
            <meta-data
                android:name="android.accessibilityservice"
                android:resource="@xml/accessibility_config" />
        </service>

    </application>
</manifest>
'''

F["app/src/main/res/values/strings.xml"] = r'''<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="app_name">TikInbox</string>
    <string name="service_desc">يقرأ تنبيهات تيك توك داخل التطبيق ويحفظها على جوالك فقط.</string>
</resources>
'''

F["app/src/main/res/xml/accessibility_config.xml"] = r'''<?xml version="1.0" encoding="utf-8"?>
<accessibility-service xmlns:android="http://schemas.android.com/apk/res/android"
    android:accessibilityEventTypes="typeWindowContentChanged|typeWindowStateChanged|typeViewScrolled"
    android:accessibilityFeedbackType="feedbackGeneric"
    android:accessibilityFlags="flagIncludeNotImportantViews|flagReportViewIds"
    android:canRetrieveWindowContent="true"
    android:notificationTimeout="300"
    android:packageNames="com.zhiliaoapp.musically,com.ss.android.ugc.trill"
    android:description="@string/service_desc" />
'''

F["app/src/main/java/com/khaled/tikinbox/Db.kt"] = r'''package com.khaled.tikinbox

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

val KIND_AR = mapOf(
    "save" to "حفظ",
    "share" to "مشاركة",
    "repost" to "إعادة نشر",
    "like" to "إعجاب",
    "comment" to "تعليق",
    "follow" to "متابعة",
    "mention" to "إشارة"
)

fun kindOf(t: String): String {
    val s = t.lowercase()
    fun has(vararg w: String): Boolean = w.any { s.contains(it) }
    return when {
        has("saved", "favorite", "حفظ", "المفضلة") -> "save"
        has("reposted", "أعاد نشر", "إعادة نشر") -> "repost"
        has("shared", "مشارك", "شارك") -> "share"
        has("liked", "أعجب", "إعجاب") -> "like"
        has("comment", "replied", "علق", "علّق", "تعليق", "رد على") -> "comment"
        has("started following", "now following", "بدأ بمتابعتك", "بدأت بمتابعتك", "بدأ متابعتك") -> "follow"
        has("mention", "ذكر", "أشار") -> "mention"
        else -> "other"
    }
}

class Db(c: Context) : SQLiteOpenHelper(c, "tik.db", null, 2) {

    override fun onCreate(d: SQLiteDatabase) {
        d.execSQL("CREATE TABLE items (id INTEGER PRIMARY KEY AUTOINCREMENT, k TEXT UNIQUE, txt TEXT, kind TEXT, ts INTEGER)")
        d.execSQL("CREATE TABLE IF NOT EXISTS grp (k TEXT PRIMARY KEY, n INTEGER)")
    }

    override fun onUpgrade(d: SQLiteDatabase, o: Int, n: Int) {
        d.execSQL("CREATE TABLE IF NOT EXISTS grp (k TEXT PRIMARY KEY, n INTEGER)")
    }

    fun add(k: String, txt: String, kind: String, ts: Long): Boolean {
        val v = ContentValues()
        v.put("k", k)
        v.put("txt", txt)
        v.put("kind", kind)
        v.put("ts", ts)
        return writableDatabase.insertWithOnConflict("items", null, v, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    fun groupN(k: String): Int {
        readableDatabase.rawQuery("SELECT n FROM grp WHERE k = ?", arrayOf(k)).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun setGroup(k: String, n: Int) {
        val v = ContentValues()
        v.put("k", k)
        v.put("n", n)
        writableDatabase.insertWithOnConflict("grp", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun count(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM items", null).use { c ->
            c.moveToFirst()
            return c.getInt(0)
        }
    }

    fun query(q: String, kind: String): List<String> {
        val out = ArrayList<String>()
        val args = ArrayList<String>()
        var w = "1=1"
        if (q.isNotBlank()) {
            w += " AND txt LIKE ?"
            args.add("%" + q.trim() + "%")
        }
        if (kind.isNotEmpty()) {
            w += " AND kind = ?"
            args.add(kind)
        }
        val sql = "SELECT kind, txt FROM items WHERE " + w + " ORDER BY ts DESC, id DESC LIMIT 1000"
        readableDatabase.rawQuery(sql, args.toTypedArray()).use { c ->
            while (c.moveToNext()) {
                out.add("[" + (KIND_AR[c.getString(0)] ?: "") + "] " + c.getString(1))
            }
        }
        return out
    }
}
'''

F["app/src/main/java/com/khaled/tikinbox/TikService.kt"] = r'''package com.khaled.tikinbox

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
'''

F["app/src/main/java/com/khaled/tikinbox/MainActivity.kt"] = r'''package com.khaled.tikinbox

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var db: Db
    private lateinit var adapter: ArrayAdapter<String>
    private lateinit var search: EditText
    private lateinit var info: TextView
    private var kind = ""
    private var lastSig = ""
    private val h = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            refresh()
            h.postDelayed(this, 2000)
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        db = Db(this)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(24, 48, 24, 24)
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL

        fun btn(t: String, f: () -> Unit): Button {
            val x = Button(this)
            x.text = t
            x.setOnClickListener { f() }
            return x
        }

        fun row(vararg v: View): LinearLayout {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            for (x in v) r.addView(x, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            return r
        }

        info = TextView(this)
        info.textSize = 13f
        root.addView(info)

        root.addView(row(
            btn("فعّل الخدمة") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
            btn("اسحب الآن") { pull() },
            btn("فحص") { debug() }
        ))

        val fr = LinearLayout(this)
        fr.orientation = LinearLayout.HORIZONTAL
        val kinds = listOf("" to "الكل", "save" to "حفظ", "share" to "مشاركة", "like" to "إعجاب", "repost" to "إعادة نشر", "comment" to "تعليق", "follow" to "متابعة")
        for ((k, t) in kinds) fr.addView(btn(t) { kind = k; refresh() })
        val hs = HorizontalScrollView(this)
        hs.addView(fr)
        root.addView(hs)

        search = EditText(this)
        search.hint = "بحث بالاسم أو النص"
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { refresh() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b2: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b2: Int, c: Int) {}
        })
        root.addView(search)

        val list = ListView(this)
        adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, ArrayList<String>())
        list.adapter = adapter
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        h.post(tick)
    }

    override fun onPause() {
        super.onPause()
        h.removeCallbacks(tick)
    }

    private fun refresh() {
        val q = search.text.toString()
        val total = db.count()
        val sig = q + "|" + kind + "|" + total
        val on = TikService.instance != null
        if (sig != lastSig) {
            lastSig = sig
            val r = db.query(q, kind)
            adapter.clear()
            adapter.addAll(r)
            adapter.notifyDataSetChanged()
        }
        info.text = (if (on) "الخدمة شغالة" else "الخدمة مطفية: اضغط فعّل الخدمة") + " · المحفوظ: " + total
    }

    private fun pull() {
        val s = TikService.instance
        if (s == null) {
            Toast.makeText(this, "فعّل الخدمة أولاً", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        var launch: Intent? = null
        for (p in TikService.PKGS) {
            if (launch == null) launch = packageManager.getLaunchIntentForPackage(p)
        }
        if (launch == null) {
            Toast.makeText(this, "تيك توك غير مثبت", Toast.LENGTH_LONG).show()
            return
        }
        startActivity(launch)
        s.startPull()
    }

    private fun debug() {
        val d = TikService.lastDump
        val tv = TextView(this)
        tv.text = if (d.isEmpty()) "فاضي. افتح تيك توك والوارد أول، وارجع اضغط فحص." else d
        tv.setTextIsSelectable(true)
        tv.textSize = 10f
        tv.setPadding(16, 16, 16, 16)
        val sv = ScrollView(this)
        sv.addView(tv)
        AlertDialog.Builder(this)
            .setView(sv)
            .setPositiveButton("نسخ") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("dump", d))
                Toast.makeText(this, "انسخت", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }
}
'''

for p, c in F.items():
    d = os.path.dirname(p)
    if d:
        os.makedirs(d, exist_ok=True)
    with open(p, "w", encoding="utf-8") as f:
        f.write(c)
print("generated", len(F), "files")
