package com.arak.freeturn

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** ชุดรูปที่เคยเปิด เก็บสำเนาไว้ในแอป เปิดซ้ำได้พร้อมท่าเดิมของทุกรูป (รูปเดียวก็เป็นชุดที่มี 1 รูป) */
class Sets(private val c: Context) {
    class One(val dir: File, val n: Int, val at: Int, val locked: Boolean, val poses: List<String>, val key: String, val time: Long, val times: List<Long> = emptyList(), val ids: List<Int> = (0 until n).toList(), val lights: List<Int> = emptyList()) { /** เปลี่ยนเมื่อรูปปกเปลี่ยน */ val stamp by lazy { thumb.lastModified() }; val vids by lazy { ids.count { File(dir, "$it.src").exists() } }; val thumb get() = File(dir, "thumb.jpg"); fun file(i: Int) = File(dir, "${ids[i]}") }
    private val home = File(c.filesDir, "sets").apply { mkdirs() }

    private fun ints(j: JSONObject, k: String) = j.optJSONArray(k)?.let { v -> (0 until v.length()).map { v.optInt(it) } }
    fun get(id: String): One? = try {
        val d = File(home, id); val j = JSONObject(File(d, "meta").readText()); val p = j.getJSONArray("pose")
        One(d, p.length(), j.optInt("at"), j.optBoolean("lock"), (0 until p.length()).map { p.getString(it) }, j.optString("key"), j.optLong("t"), j.optJSONArray("vt")?.let { v -> (0 until v.length()).map { v.optLong(it) } } ?: emptyList(), ints(j, "ids") ?: (0 until p.length()).toList(), ints(j, "li") ?: emptyList())
            .takeIf { s -> s.n > 0 && (0 until s.n).all { s.file(it).exists() } }
    } catch (e: Exception) { null }

    private val pen = Any()
    /** ล้างประวัติแล้วแต่ยังเลิกทำได้อยู่: มองไม่เห็น ยังไม่ลบจริง */
    @Volatile var hidden = setOf<String>()
    fun purge(l: Set<String>) { for (n in l) File(home, n).deleteRecursively() }
    fun all(): List<One> = (home.list() ?: emptyArray()).filter { !it.startsWith("tmp") && it !in hidden }.mapNotNull { get(it) }.sortedByDescending { it.time }

    fun save(id: String, poses: List<String>, at: Int, locked: Boolean, key: String, time: Long, times: List<Long> = emptyList(), lights: List<Int> = emptyList(), ids: List<Int> = poses.indices.toList()): Boolean = synchronized(pen) {
        val d = File(home, id); if (!d.isDirectory) return@synchronized false
        try {
            val t = File(d, "meta.new")
            val txt = JSONObject().put("t", time).put("key", key).put("at", at).put("lock", locked).put("pose", JSONArray(poses)).put("vt", JSONArray(times)).put("li", JSONArray(lights)).put("ids", JSONArray(ids)).toString()
            java.io.FileOutputStream(t).use { it.write(txt.toByteArray()) }; t.renameTo(File(d, "meta"))
        } catch (e: Exception) { false }
    }

    /** วิดีโอของหน้าที่ i (null = เป็นรูป) */
    fun clip(o: One, i: Int): Clip? { val f = File(o.dir, "${o.ids[i]}.src"); if (!f.exists()) return null
        return try { val j = JSONObject(f.readText()); Clip(if (j.has("u")) Uri.parse(j.getString("u")) else Uri.fromFile(File(o.dir, "${o.ids[i]}.vid")), j.optLong("d"), j.getInt("w"), j.getInt("h"), j.optDouble("f", 33.3).toFloat()).apply { at = o.times.getOrElse(i) { 0L }; framed = j.optBoolean("ok", true) } } catch (e: Exception) { null } }
    /** ภาพแรกของวิดีโอที่ต้องเล่นก่อนถึงจะเห็น เก็บไว้เป็นรูปปก */
    fun poster(dir: File, i: Int, b: Bitmap, cover: Boolean) { try {
        val f = File(dir, "$i.src"); val j = JSONObject(f.readText()); val t = File(dir, "$i.new"); t.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }; t.renameTo(File(dir, "$i")); val q = File(dir, "$i.srcnew"); q.writeText(j.put("ok", true).toString()); q.renameTo(f)
        if (cover) thumb(dir, b) } catch (e: Exception) {} }
    /** ไฟล์แรกของชุดเปลี่ยนไป รูปปกต้องเปลี่ยนตาม */
    fun cover(id: String) { try { val o = get(id) ?: return; thumb(o.dir, Photos.decode(o.file(0), 360)) } catch (e: Throwable) {} }
    /** ไฟล์ที่นำออกจากชุดไปแล้ว ลบสำเนาในแอปทิ้ง (ต้นฉบับในมือถืออยู่ครบ) */
    fun sweep(id: String) { val o = get(id) ?: return; o.dir.listFiles()?.forEach { f -> val k = f.name.substringBefore('.').toIntOrNull(); if (k != null && k !in o.ids) f.delete() } }
    private fun thumb(d: File, b: Bitmap) { val k = 360f / maxOf(b.width, b.height); val t = if (k < 1f) Bitmap.createScaledBitmap(b, maxOf(1, (b.width * k).toInt()), maxOf(1, (b.height * k).toInt()), true) else b
        File(d, "thumb.jpg").outputStream().use { t.compress(Bitmap.CompressFormat.JPEG, 85, it) } }
    /** วิดีโอในคลังของมือถือไม่ต้องคัดลอก (ไฟล์ใหญ่) จำแค่ว่าอยู่ที่ไหน · ที่แอปอื่นแชร์มาให้ชั่วคราวต้องคัดลอก */
    private fun stays(u: Uri, picked: Boolean): Boolean { if (u.scheme != "content") return false
        // เลือกจากแอปอื่น: ขอจำสิทธิ์ไว้ ถ้าแอปนั้นไม่ให้ (เช่น Google Photos) ต้องคัดลอก ไม่งั้นเปิดครั้งหน้าไม่ได้
        if (picked) try { c.contentResolver.takePersistableUriPermission(u, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) {}
        if (c.contentResolver.persistedUriPermissions.any { it.uri == u && it.isReadPermission }) return true
        if (picked) return false
        val p = if (android.os.Build.VERSION.SDK_INT >= 33) "android.permission.READ_MEDIA_VIDEO" else android.Manifest.permission.READ_EXTERNAL_STORAGE
        return u.authority == "media" && u.lastPathSegment?.toLongOrNull() != null && c.checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED }
    /** คืนภาพแรก (ขนาดเท่าที่เก็บไว้) */
    private fun video(u: Uri, d: File, n: Int, picked: Boolean): Bitmap {
        val v = File(d, "$n.vid"); var link = stays(u, picked); fun copy() = c.contentResolver.openInputStream(u)!!.use { a -> v.outputStream().use { a.copyTo(it) } }
        if (!link) copy()
        val got = Videos.probe(c, if (link) u else Uri.fromFile(v)) ?: if (link) { copy(); link = false; Videos.probe(c, Uri.fromFile(v)) } else null   // อ่านจากคลังตรงๆ ไม่ได้ ลองสำเนา
        val (k, b0) = got ?: throw java.io.IOException("not a video")
        val s = minOf(1f, 1920f / maxOf(k.w, k.h)); val w = maxOf(2, (k.w * s).toInt()); val h = maxOf(2, (k.h * s).toInt())
        val b = if (b0 != null) Bitmap.createScaledBitmap(b0, w, h, true) else Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        File(d, "$n").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }; if (n == 0) thumb(d, b)
        File(d, "$n.src").writeText(JSONObject().apply { if (link) put("u", "$u"); put("d", k.dur); put("w", k.w); put("h", k.h); put("f", k.frame.toDouble()); put("ok", k.framed) }.toString()); return b
    }

    /** ภาพของไฟล์แรกที่ถอดไว้แล้วตอนเปิด ไม่ต้องถอดซ้ำ */
    var first: Bitmap? = null
    var full = false; private set       // รอบล่าสุดไม่สำเร็จเพราะพื้นที่เครื่องเต็ม
    var needFree = 40L shl 20
    private fun noRoom(e: Throwable?) = home.usableSpace < needFree || generateSequence(e) { it.cause }.any { it is android.system.ErrnoException && it.errno == android.system.OsConstants.ENOSPC }

    /** คัดลอกและลองเปิดทุกรูปก่อน รูปที่เปิดไม่ได้ข้ามไป · คืน (ชุด, จำนวนที่เปิดไม่ได้) */
    fun make(uris: List<Uri>, alive: () -> Boolean, picked: Boolean = false, step: (Int) -> Unit): Pair<One?, Int> {
        full = false; first = null
        home.listFiles()?.filter { it.name.startsWith("tmp") }?.forEach { it.deleteRecursively() }
        val now = System.currentTimeMillis(); val d = File(home, "tmp$now").apply { mkdirs() }
        var n = 0; var bad = 0; val good = ArrayList<Uri>()
        for ((i, u) in uris.withIndex()) {
            if (!alive()) { d.deleteRecursively(); return null to 0 }
            step(i + 1); val f = File(d, "$n")
            if (noRoom(null)) { full = true; bad += uris.size - i; break }
            if (Videos.isVideo(c, u)) { try { val b = video(u, d, n, picked); if (n == 0) first = b; n++; good += u } catch (e: Throwable) { android.util.Log.w("FT_VID", "add", e); if (noRoom(e)) full = true; listOf("$n", "$n.vid", "$n.src").forEach { File(d, it).delete() }; bad++ }; continue }
            try {
                c.contentResolver.openInputStream(u)!!.use { a -> f.outputStream().use { a.copyTo(it) } }
                // ไฟล์แรกถอดเต็มครั้งเดียวแล้วเอาไปโชว์เลย รูปปกค่อยทำทีหลัง (tidy)
                if (n == 0) first = Photos.decode(f) else Photos.decode(f, 360)
                n++; good += u
            } catch (e: Throwable) { if (noRoom(e)) full = true; f.delete(); val t = try { c.contentResolver.getType(u) } catch (x: Exception) { null }
                if (!full && (t == null && u.scheme == "content" || t == "application/octet-stream")) try { val b = video(u, d, n, picked); if (n == 0) first = b; n++; good += u; continue } catch (x: Throwable) { if (noRoom(x)) full = true; listOf("$n", "$n.vid", "$n.src").forEach { File(d, it).delete() } }   // แอปที่ส่งมาไม่บอกว่าเป็นวิดีโอ
                bad++ }
        }
        val id = "$now"
        if (n == 0 || !d.renameTo(File(home, id))) { d.deleteRecursively(); return null to bad }
        val key = good.joinToString("|"); val same = all().filter { it.key == key }; val poses = same.firstOrNull { it.n == n }?.poses ?: List(n) { "" }   // เปิดรูปเดิมซ้ำ มุมที่จัดไว้ยังอยู่
        // จดชุดใหม่ให้สำเร็จก่อน ค่อยลบชุดเดิม ไม่งั้นพื้นที่เต็มกลางทางแล้วมุมที่จัดไว้หายหมด
        val old = same.firstOrNull { it.n == n }; if (!save(id, poses, 0, false, key, now, old?.times ?: emptyList(), old?.lights ?: emptyList())) { full = true; File(home, id).deleteRecursively(); return null to bad }
        if (old != null) for (i in 0 until n) old.dir.resolve("${old.ids[i]}.last").let { if (it.exists()) it.renameTo(File(File(home, id), "$i.last")) }   // ภาพวิดีโอที่ค้างไว้
        same.forEach { it.dir.deleteRecursively() }
        return get(id) to bad
    }
    /** งานที่ผู้ใช้ไม่ต้องรอ: ทำรูปปก และลบชุดเก่าที่เกินจำนวน */
    fun tidy(id: String) { val o = get(id); if (o != null && !o.thumb.exists()) cover(id); trim(id) }

    /** เก็บ 50 ชุดล่าสุด รวมไม่เกิน 400 MB */
    private fun trim(keep: String) {
        var sum = 0L
        all().forEachIndexed { i, s -> sum += s.dir.listFiles()?.sumOf { it.length() } ?: 0L; if (s.dir.name != keep && (i >= KEEP || sum > 400L shl 20)) s.dir.deleteRecursively() }
    }
    companion object { const val KEEP = 50 }

    /** รูปที่เปิดค้างจากรุ่นก่อน v1.3 ย้ายมาเป็นชุดแรก */
    fun adopt(old: File, pose: String): String? {
        if (!old.exists()) return null
        val now = System.currentTimeMillis(); val d = File(home, "$now").apply { mkdirs() }
        if (!old.renameTo(File(d, "0"))) return null
        if (!save("$now", listOf(pose), 0, false, "", now)) { if (File(d, "0").renameTo(old)) d.deleteRecursively(); return null }; return "$now"
    }
}
