// Sabaijai v3.0 — บทสนทนา (พูดกับพิมพ์ใช้ชุดเดียวกัน) และเรื่องที่ผู้ช่วยจำไว้ — เก็บในมือถือเครื่องนี้ ดู/ลบได้
package com.arak.sabaijai

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject

object Chat {
    /** who = "" เจ้าของ · รหัสคน · "guest" (v3.4 บทสนทนาของคนอื่นไม่ปนไปให้ผู้ช่วยของเจ้าของอ่าน) */
    class Msg(val me: Boolean, val text: String, val at: Long, val who: String = "")
    private const val KEEP = 60
    private val h = Handler(Looper.getMainLooper())
    private var list: ArrayList<Msg>? = null
    /** หน้าจอฟังการเปลี่ยนแปลง (เรียกบนเธรดหน้าจอ) */
    @Volatile var ui: (() -> Unit)? = null
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("sbjchat", Context.MODE_PRIVATE)

    @Synchronized fun all(c: Context): List<Msg> {
        list?.let { return it.toList() }
        val l = ArrayList<Msg>()
        try { val a = JSONArray(sp(c).getString("msgs", "[]")); for (i in 0 until a.length()) { val o = a.getJSONObject(i); l.add(Msg(o.optBoolean("me"), o.optString("t"), o.optLong("at"), o.optString("w"))) } } catch (_: Exception) {}
        list = l; return l.toList()
    }
    @Synchronized fun add(c: Context, me: Boolean, text: String, who: String = "") {
        val s = text.trim(); if (s.isEmpty()) return
        all(c); val l = list!!
        l.add(Msg(me, s.take(2000), System.currentTimeMillis(), who))
        while (l.size > KEEP) l.removeAt(0)
        save(c)
    }
    internal fun loadForTest(c: Context, j: String) { synchronized(this) { sp(c).edit().putString("msgs", j).commit(); list = null }; h.post { ui?.invoke() } }
    @Synchronized fun clear(c: Context) { list = ArrayList(); save(c) }
    private fun save(c: Context) {
        val a = JSONArray(); list!!.forEach { a.put(JSONObject().put("me", it.me).put("t", it.text).put("at", it.at).put("w", it.who)) }
        sp(c).edit().putString("msgs", a.toString()).apply()
        h.post { ui?.invoke() }
    }
    /** บทสนทนาล่าสุดให้ผู้ช่วยอ่านก่อนเริ่มสายใหม่ (ไม่เกิน 12 ชั่วโมง 16 ข้อความ) */
    fun recentFor(c: Context, who: String = "", now: Long = System.currentTimeMillis()): String =
        all(c).filter { it.who == who && now - it.at < 12 * 3600_000L }.takeLast(16).joinToString("\n") { (if (it.me) (if (who.isEmpty()) "Arak: " else "Them: ") else "You: ") + it.text.replace("\n", " ").take(400) }
}

/** เรื่องที่ Arak บอกให้จำ (ชอบอะไร เรียกว่าอะไร ฯลฯ) */
object Mem {
    private const val MAX = 40
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("sbjchat", Context.MODE_PRIVATE)
    private fun key(who: String) = if (who.isEmpty()) "mem" else "mem_$who"   // v3.4 แยกคน
    fun all(c: Context, who: String = ""): List<String> = try { val a = JSONArray(sp(c).getString(key(who), "[]")); (0 until a.length()).map { a.getString(it) } } catch (_: Exception) { emptyList() }
    fun wipe(c: Context, who: String) { if (who.isNotEmpty()) sp(c).edit().remove(key(who)).apply() }
    private fun put(c: Context, l: List<String>, who: String) { sp(c).edit().putString(key(who), JSONArray(l).toString()).apply() }
    fun add(c: Context, fact: String, who: String = ""): Boolean {
        val s = fact.trim().take(200); if (s.isEmpty()) return false
        val l = all(c, who); if (l.any { it.equals(s, true) }) return true
        put(c, (l + s).takeLast(MAX), who); return true
    }
    fun remove(c: Context, fact: String, who: String = "") = put(c, all(c, who).filter { it != fact }, who)
    /** ลบเรื่องที่มีคำนี้ → ลบไปกี่เรื่อง */
    fun forget(c: Context, words: String, who: String = ""): Int { val w = words.trim(); if (w.isEmpty()) return 0; val l = all(c, who); val k = l.filter { !it.contains(w, true) }; put(c, k, who); return l.size - k.size }
}

/** v3.5 เวลาในหน้าคุย */
object ChatTime {
    private val mTh = listOf("ม.ค.", "ก.พ.", "มี.ค.", "เม.ย.", "พ.ค.", "มิ.ย.", "ก.ค.", "ส.ค.", "ก.ย.", "ต.ค.", "พ.ย.", "ธ.ค."); private val mEn = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private fun cal(t: Long, z: java.util.TimeZone) = java.util.Calendar.getInstance(z).apply { timeInMillis = t }
    /** 9:05 · 21:40 */
    fun clock(t: Long, z: java.util.TimeZone = java.util.TimeZone.getDefault()): String { val c = cal(t, z); return "%d:%02d".format(java.util.Locale.US, c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE)) }
    /** วันนี้ · เมื่อวาน · 26 ธ.ค. */
    fun day(t: Long, now: Long, en: Boolean, z: java.util.TimeZone = java.util.TimeZone.getDefault()): String {
        fun k(c: java.util.Calendar) = c.get(java.util.Calendar.YEAR) * 1000 + c.get(java.util.Calendar.DAY_OF_YEAR)
        val c = cal(t, z); val y = cal(now, z).apply { add(java.util.Calendar.DAY_OF_YEAR, -1) }
        return when (k(c)) { k(cal(now, z)) -> if (en) "Today" else "วันนี้"; k(y) -> if (en) "Yesterday" else "เมื่อวาน"; else -> "${c.get(java.util.Calendar.DAY_OF_MONTH)} ${(if (en) mEn else mTh)[c.get(java.util.Calendar.MONTH)]}" }
    }
}
