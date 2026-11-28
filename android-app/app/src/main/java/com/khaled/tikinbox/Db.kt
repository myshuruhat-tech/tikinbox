package com.khaled.tikinbox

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
