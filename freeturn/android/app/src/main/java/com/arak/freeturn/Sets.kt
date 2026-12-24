package com.arak.freeturn

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** ชุดรูปที่เคยเปิด เก็บสำเนาไว้ในแอป เปิดซ้ำได้พร้อมท่าเดิมของทุกรูป (รูปเดียวก็เป็นชุดที่มี 1 รูป) */
class Sets(private val c: Context) {
    class One(val dir: File, val n: Int, val at: Int, val locked: Boolean, val poses: List<String>, val key: String, val time: Long) { val thumb get() = File(dir, "thumb.jpg"); fun file(i: Int) = File(dir, "$i") }
    private val home = File(c.filesDir, "sets").apply { mkdirs() }

    fun get(id: String): One? = try {
        val d = File(home, id); val j = JSONObject(File(d, "meta").readText()); val p = j.getJSONArray("pose")
        One(d, p.length(), j.optInt("at"), j.optBoolean("lock"), (0 until p.length()).map { p.getString(it) }, j.optString("key"), j.optLong("t"))
            .takeIf { s -> s.n > 0 && (0 until s.n).all { s.file(it).exists() } }
    } catch (e: Exception) { null }

    fun all(): List<One> = (home.list() ?: emptyArray()).filter { !it.startsWith("tmp") }.mapNotNull { get(it) }.sortedByDescending { it.time }

    fun save(id: String, poses: List<String>, at: Int, locked: Boolean, key: String, time: Long) {
        val d = File(home, id); if (!d.isDirectory) return
        try {
            val t = File(d, "meta.new")
            t.writeText(JSONObject().put("t", time).put("key", key).put("at", at).put("lock", locked).put("pose", JSONArray(poses)).toString()); t.renameTo(File(d, "meta"))
        } catch (e: Exception) {}
    }

    var full = false; private set       // รอบล่าสุดไม่สำเร็จเพราะพื้นที่เครื่องเต็ม
    var needFree = 40L shl 20
    private fun noRoom(e: Throwable?) = home.usableSpace < needFree || generateSequence(e) { it.cause }.any { it is android.system.ErrnoException && it.errno == android.system.OsConstants.ENOSPC }

    /** คัดลอกและลองเปิดทุกรูปก่อน รูปที่เปิดไม่ได้ข้ามไป · คืน (ชุด, จำนวนที่เปิดไม่ได้) */
    fun make(uris: List<Uri>, alive: () -> Boolean, step: (Int) -> Unit): Pair<One?, Int> {
        full = false
        home.listFiles()?.filter { it.name.startsWith("tmp") }?.forEach { it.deleteRecursively() }
        val now = System.currentTimeMillis(); val d = File(home, "tmp$now").apply { mkdirs() }
        var n = 0; var bad = 0; val good = ArrayList<Uri>()
        for ((i, u) in uris.withIndex()) {
            if (!alive()) { d.deleteRecursively(); return null to 0 }
            step(i + 1); val f = File(d, "$n")
            if (noRoom(null)) { full = true; bad += uris.size - i; break }
            try {
                c.contentResolver.openInputStream(u)!!.use { a -> f.outputStream().use { a.copyTo(it) } }
                val t = Photos.decode(f, 360)
                if (n == 0) File(d, "thumb.jpg").outputStream().use { t.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                n++; good += u
            } catch (e: Throwable) { if (noRoom(e)) full = true; f.delete(); bad++ }
        }
        val id = "$now"
        if (n == 0 || !d.renameTo(File(home, id))) { d.deleteRecursively(); return null to bad }
        val key = good.joinToString("|"); val same = all().filter { it.key == key }; val poses = same.firstOrNull { it.n == n }?.poses ?: List(n) { "" }   // เปิดรูปเดิมซ้ำ มุมที่จัดไว้ยังอยู่
        same.forEach { it.dir.deleteRecursively() }
        save(id, poses, 0, false, key, now); trim(id)
        return get(id) to bad
    }

    /** เก็บ 12 ชุดล่าสุด รวมไม่เกิน 400 MB */
    private fun trim(keep: String) {
        var sum = 0L
        all().forEachIndexed { i, s -> sum += s.dir.listFiles()?.sumOf { it.length() } ?: 0L; if (s.dir.name != keep && (i >= 12 || sum > 400L shl 20)) s.dir.deleteRecursively() }
    }
    fun clear(keep: String) = all().forEach { if (it.dir.name != keep) it.dir.deleteRecursively() }

    /** รูปที่เปิดค้างจากรุ่นก่อน v1.3 ย้ายมาเป็นชุดแรก */
    fun adopt(old: File, pose: String): String? {
        if (!old.exists()) return null
        val now = System.currentTimeMillis(); val d = File(home, "$now").apply { mkdirs() }
        if (!old.renameTo(File(d, "0"))) return null
        save("$now", listOf(pose), 0, false, "", now); return "$now"
    }
}
