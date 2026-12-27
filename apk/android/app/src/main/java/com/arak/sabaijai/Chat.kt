// Sabaijai v3.0 — บทสนทนา (พูดกับพิมพ์ใช้ชุดเดียวกัน) และเรื่องที่ผู้ช่วยจำไว้ — เก็บในมือถือเครื่องนี้ ดู/ลบได้
package com.arak.sabaijai

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject

object Chat {
    class Msg(val me: Boolean, val text: String, val at: Long)
    private const val KEEP = 60
    private val h = Handler(Looper.getMainLooper())
    private var list: ArrayList<Msg>? = null
    /** หน้าจอฟังการเปลี่ยนแปลง (เรียกบนเธรดหน้าจอ) */
    @Volatile var ui: (() -> Unit)? = null
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("sbjchat", Context.MODE_PRIVATE)

    @Synchronized fun all(c: Context): List<Msg> {
        list?.let { return it.toList() }
        val l = ArrayList<Msg>()
        try { val a = JSONArray(sp(c).getString("msgs", "[]")); for (i in 0 until a.length()) { val o = a.getJSONObject(i); l.add(Msg(o.optBoolean("me"), o.optString("t"), o.optLong("at"))) } } catch (_: Exception) {}
        list = l; return l.toList()
    }
    @Synchronized fun add(c: Context, me: Boolean, text: String) {
        val s = text.trim(); if (s.isEmpty()) return
        all(c); val l = list!!
        l.add(Msg(me, s.take(2000), System.currentTimeMillis()))
        while (l.size > KEEP) l.removeAt(0)
        save(c)
    }
    @Synchronized fun clear(c: Context) { list = ArrayList(); save(c) }
    private fun save(c: Context) {
        val a = JSONArray(); list!!.forEach { a.put(JSONObject().put("me", it.me).put("t", it.text).put("at", it.at)) }
        sp(c).edit().putString("msgs", a.toString()).apply()
        h.post { ui?.invoke() }
    }
    /** บทสนทนาล่าสุดให้ผู้ช่วยอ่านก่อนเริ่มสายใหม่ (ไม่เกิน 12 ชั่วโมง 16 ข้อความ) */
    fun recentFor(c: Context, now: Long = System.currentTimeMillis()): String =
        all(c).filter { now - it.at < 12 * 3600_000L }.takeLast(16).joinToString("\n") { (if (it.me) "Arak: " else "You: ") + it.text.replace("\n", " ").take(400) }
}

/** เรื่องที่ Arak บอกให้จำ (ชอบอะไร เรียกว่าอะไร ฯลฯ) */
object Mem {
    private const val MAX = 40
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("sbjchat", Context.MODE_PRIVATE)
    fun all(c: Context): List<String> = try { val a = JSONArray(sp(c).getString("mem", "[]")); (0 until a.length()).map { a.getString(it) } } catch (_: Exception) { emptyList() }
    private fun put(c: Context, l: List<String>) { sp(c).edit().putString("mem", JSONArray(l).toString()).apply() }
    fun add(c: Context, fact: String): Boolean {
        val s = fact.trim().take(200); if (s.isEmpty()) return false
        val l = all(c); if (l.any { it.equals(s, true) }) return true
        put(c, (l + s).takeLast(MAX)); return true
    }
    fun remove(c: Context, fact: String) = put(c, all(c).filter { it != fact })
    /** ลบเรื่องที่มีคำนี้ → ลบไปกี่เรื่อง */
    fun forget(c: Context, words: String): Int { val w = words.trim(); if (w.isEmpty()) return 0; val l = all(c); val k = l.filter { !it.contains(w, true) }; put(c, k); return l.size - k.size }
}
