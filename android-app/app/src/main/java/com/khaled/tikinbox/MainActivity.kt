package com.khaled.tikinbox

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
