// Sabaijai v3.4 — รู้ว่าใครพูด: แยกเสียงในมือถือเอง (sherpa-onnx + 3D-Speaker CAM++ 28 MB) ไม่ส่งเสียงหรือลายเสียงออกไปไหน
// • เสียงเจ้าของ/ผู้ใหญ่ที่จำไว้ → คุยกับ Gemini ตามปกติ (ความจำแยกคน)
// • เสียงเด็ก หรือเสียงที่ไม่รู้จัก → คุยแบบปลอดภัย (Safe.kt) ไม่ส่งเสียงไป Google เลย (ข้อกำหนด Gemini: ผู้ใช้ต้อง 18 ขึ้นไป)
// วัดกับเสียงคนจริง 19 คน 28/12/2026: พูด 1.2 วิขึ้นไป แยกถูกคนทั้งหมด (คนเดียวกัน ≥0.44 แม้มีเสียงรบกวน · คนละคน 99% ≤0.44)
package com.arak.sabaijai

import android.content.Context
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import java.io.File
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

object Voices {
    const val URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/3dspeaker_speech_campplus_sv_zh_en_16k-common_advanced.onnx"
    const val SHA = "53cab20ba8f2eb2f6e2d89ecc18e88ef3222169b61b4419cbc13666744a4574b"
    const val MB = 28
    /** kind: owner = เจ้าของ · adult = ผู้ใหญ่ 18+ · kid = เด็ก */
    class Person(val id: String, var name: String, var kind: String, val anchor: FloatArray, var adapt: FloatArray, var n: Int) {
        val vec: FloatArray get() = norm(FloatArray(anchor.size) { anchor[it] * 0.5f + adapt[it] * 0.5f })
        val safe get() = kind == "kid"
        /** v3.5 เสียงแบบอื่นของคนเดียวกัน (ไมค์ตอนรอเรียก · ในรถ · ตอนเจ้าของบอกเองว่า "นี่ฉัน") */
        val extra = ArrayList<FloatArray>()
        /** v3.7 ระดับเสียงตอนจำ (0 = ไม่รู้) */
        @Volatile var hz = 0f
        fun score(v: FloatArray): Float = maxOf(dot(vec, v), extra.maxOfOrNull { dot(it, v) } ?: -1f)
    }
    /** person = null และ sure → คนที่ไม่รู้จัก · person = null และไม่ sure → พูดสั้นไป บอกไม่ได้ */
    class Who(val person: Person?, val score: Float, val sure: Boolean, val secs: Float, val hz: Float = 0f, val low: Boolean = false) {
        /** ต้องคุยแบบปลอดภัยไหม: เด็กที่จำไว้ · เสียงแหลมหรือบอกไม่ได้ ที่ไม่ใช่คนที่จำไว้ */
        val safe get() = if (person != null) person.safe else if (low) false else sure
        /** ใช้ผู้ช่วยตัวเต็มได้แน่: ผู้ใหญ่ที่จำไว้ หรือเสียงทุ้มแบบผู้ชายผู้ใหญ่ */
        val full get() = !safe && (person != null || low)
        override fun toString() = "${person?.kind ?: if (low) "adult" else if (sure) "guest" else "?"} %.2f %.1fs %.0fHz".format(java.util.Locale.US, score, secs, hz)
    }
    private fun dir(c: Context) = File(c.noBackupFilesDir, "voices").apply { mkdirs() }   // ลายเสียงไม่ขึ้นที่สำรองของ Google
    private fun model(c: Context) = File(dir(c), "spk.onnx"); private fun book(c: Context) = File(dir(c), "people.json")
    fun ready(c: Context) = model(c).let { it.exists() && it.length() > 20_000_000 }

    // ---------- คนที่จำไว้ ----------
    private var list: ArrayList<Person>? = null
    @Synchronized fun all(c: Context): List<Person> {
        list?.let { return it.toList() }
        val l = ArrayList<Person>()
        try { if (book(c).exists()) { val a = JSONArray(book(c).readText()); fun v(x: JSONArray) = FloatArray(x.length()) { x.getDouble(it).toFloat() }
            for (i in 0 until a.length()) a.getJSONObject(i).let { l.add(Person(it.getString("id"), it.getString("name"), it.getString("kind"), v(it.getJSONArray("anchor")), v(it.getJSONArray("adapt")), it.optInt("n", 1)).also { p -> p.hz = it.optDouble("hz", 0.0).toFloat(); it.optJSONArray("extra")?.let { x -> for (k in 0 until x.length()) p.extra.add(v(x.getJSONArray(k))) } }) } } } catch (e: Exception) { Live.log("voices: $e") }
        list = l; return l.toList()
    }
    @Synchronized private fun save(c: Context) {
        val a = JSONArray(); fun v(x: FloatArray) = JSONArray().also { o -> x.forEach { o.put(it.toDouble()) } }
        for (p in list!!) a.put(JSONObject().put("id", p.id).put("name", p.name).put("kind", p.kind).put("anchor", v(p.anchor)).put("adapt", v(p.adapt)).put("n", p.n).put("hz", p.hz.toDouble()).put("extra", JSONArray().also { o -> p.extra.forEach { o.put(v(it)) } }))
        val t = File(dir(c), "people.tmp"); t.writeText(a.toString()); t.renameTo(book(c))
    }
    @Synchronized fun put(c: Context, id: String?, name: String, kind: String, vec: FloatArray, more: FloatArray? = null): Person {
        all(c); val p = Person(id ?: ("p" + java.lang.Long.toString(System.currentTimeMillis(), 36)), name.trim().take(30).ifEmpty { "?" }, kind, vec, vec.copyOf(), 1).also { if (more != null) it.extra.add(more) }
        list!!.removeAll { it.id == p.id || kind == "owner" && it.kind == "owner" }; if (kind == "owner") list!!.add(0, p) else list!!.add(p); save(c); return p
    }
    @Synchronized fun remove(c: Context, id: String) { all(c); list!!.removeAll { it.id == id }; Mem.wipe(c, id); save(c) }
    fun owner(c: Context) = all(c).firstOrNull { it.kind == "owner" }
    /** v3.6 ทำงานเสมอ ไม่ต้องให้ใครจำเสียงก่อน (ดูจากเสียงทุ้ม/แหลม) · ปิดได้เฉพาะในชุดทดสอบ */
    @Volatile internal var offForTest = false
    fun on(c: Context) = !offForTest
    /** v3.6 รวมสองทาง: ลายเสียงที่จำไว้ + เสียงทุ้ม/แหลม · recent = เพิ่งได้ยินเสียงผู้ใหญ่ในการคุยนี้ */
    fun mix(w: Who, hz: Float, recent: Boolean): Who {
        val low = hz > 0f && hz < (if (recent) Pitch.LOW_SOFT else Pitch.LOW)
        if (w.person != null) return if (!w.person.safe && !low && hz > 230f && w.score < 0.5f) Who(null, w.score, true, w.secs, hz) else Who(w.person, w.score, w.sure, w.secs, hz, low && !w.person.safe)   // เหมือนเจ้าของแบบก้ำกึ่งแต่เสียงแหลมมาก = ไม่เชื่อ
        if (low) return Who(null, w.score, w.sure, w.secs, hz, true)
        if (hz > 0f) return Who(null, w.score, true, w.secs, hz)   // เสียงแหลม และไม่ใช่คนที่จำไว้
        return Who(null, w.score, w.sure && !recent, w.secs, hz)
    }
    @Volatile private var lowAt = 0L
    fun forgetRecent() { lowAt = 0L }

    // ---------- ตัวแยกเสียง ----------
    private var ex: SpeakerEmbeddingExtractor? = null
    @Synchronized private fun extractor(c: Context): SpeakerEmbeddingExtractor? {
        ex?.let { return it }; if (!ready(c)) return null
        return try { SpeakerEmbeddingExtractor(null, SpeakerEmbeddingExtractorConfig(model(c).absolutePath, 2, false, "cpu")).also { ex = it } } catch (e: Throwable) { Diag.log(c, "voices: can't start: $e"); null }
    }
    fun norm(v: FloatArray): FloatArray { var s = 0.0; for (x in v) s += x.toDouble() * x; val k = (1.0 / Math.sqrt(s.coerceAtLeast(1e-12))).toFloat(); return FloatArray(v.size) { v[it] * k } }
    fun dot(a: FloatArray, b: FloatArray): Float { if (a.size != b.size) return -1f; var s = 0f; for (i in a.indices) s += a[i] * b[i]; return s }
    @Synchronized fun embed(c: Context, pcm: ShortArray): FloatArray? {
        val e = extractor(c) ?: return null; if (pcm.size < 8000) return null
        return try { val s = e.createStream(); s.acceptWaveform(FloatArray(pcm.size) { pcm[it] / 32768f }, 16000); s.inputFinished(); val v = if (e.isReady(s)) e.compute(s) else null; s.release(); v?.let { norm(it) } } catch (t: Throwable) { Live.log("embed: $t"); null }
    }
    /** ตัดสินจากคะแนน (แยกไว้ให้ทดสอบได้): คะแนนสูงสุดถึงเกณฑ์ = คนนั้น · เด็กกับผู้ใหญ่สูสีกัน = ถือว่าเด็ก */
    fun decide(scores: List<Pair<Person, Float>>, secs: Float): Who {
        val s = scores.sortedByDescending { it.second }; val top = s.firstOrNull() ?: return Who(null, 0f, false, secs)
        val need = if (secs < 1.2f) 0.33f else 0.40f
        if (top.second >= need) { val kid = s.firstOrNull { it.first.safe && top.second - it.second < 0.04f && it.second >= need }; val w = kid ?: top; return Who(w.first, w.second, true, secs) }
        return Who(null, top.second, secs >= 1.0f || secs >= 0.8f && top.second < 0.30f, secs)   // พูดสั้นแต่ไม่เหมือนใครเลย = คนไม่รู้จัก
    }
    /** ใครพูด (เรียกจากเธรดเบื้องหลัง ~50 มิลลิวินาที) · secs = เวลาที่มีเสียงพูดจริง */
    fun who(c: Context, pcm: ShortArray, secs: Float = voiced(pcm)): Who {
        if (secs < 0.3f) return Who(null, 0f, false, secs)
        val cut = pcm.let { if (it.size > 96_000) it.copyOfRange(0, 96_000) else it }; val hz = Pitch.of(cut); val now = System.currentTimeMillis(); val recent = now - lowAt < 60_000
        val v = if (secs < 0.5f) null else embed(c, cut)
        val w = mix(if (v == null) Who(null, 0f, secs >= 1.0f, secs) else decide(all(c).map { it to it.score(v) }, secs), hz, recent); if (w.low) lowAt = now
        if (v == null) return w
        if (secs >= 0.6f && !Quiet.musicOn(c)) synchronized(heard) { heard.addLast(Heard(v, hz, now)); while (heard.size > 8) heard.removeFirst() }
        if (w.person == null && w.safe && secs >= 0.9f && !Quiet.musicOn(c)) { lastSafe = v; lastSafeAt = System.currentTimeMillis() }
        // แน่ใจมาก → ค่อยๆ ปรับให้คุ้นกับเสียงในรถ/ในร้าน (ลายเสียงตอนจำครั้งแรกยังมีน้ำหนักครึ่งหนึ่งเสมอ ไม่เพี้ยนไปเป็นคนอื่น)
        val p = w.person; if (p != null && w.score >= 0.62f && secs >= 1.8f) synchronized(this) { val k = minOf(p.n, 30).toFloat(); p.adapt = norm(FloatArray(v.size) { p.adapt[it] * k + v[it] }); p.n++; if (p.n % 5 == 0) save(c) }
        return w
    }
    // ---------- v3.7 แนะนำตัวด้วยคำพูด: "หนูชื่อมะลิ" → จำชื่อกับเสียงที่เพิ่งพูด (เก็บในมือถือเท่านั้น) ----------
    private class Heard(val v: FloatArray, val hz: Float, val at: Long)
    private val heard = ArrayDeque<Heard>()
    internal fun forgetHeard() = synchronized(heard) { heard.clear() }
    private fun near(a: Float, b: Float, k: Float = 0.2f) = a <= 0f || b <= 0f || kotlin.math.abs(a - b) <= minOf(a, b) * k
    private fun born(p: Person) = try { p.id.drop(1).toLong(36) } catch (_: Exception) { 0L }
    fun ownerNamed(c: Context, name: String): Boolean { val n = name.trim().lowercase(); return n == owner(c)?.name?.lowercase() || Regex("^(arak|อารักษ์|อารักษ|อารัก|อาหรัก|อาราค)$").matches(n) }
    /** who = kid/adult/owner ตามที่ผู้เรียกแน่ใจแล้ว · คืน null = ไม่ได้ยินเสียงชัดพอ · ชื่อซ้ำกับผู้ใหญ่ที่จำไว้ = ไม่รวมเสียงให้ (กันเด็กบอกชื่อผู้ใหญ่) */
    @Volatile var nameTaken = false; private set
    @Synchronized fun meet(c: Context, name: String, kind: String, needLow: Boolean = false): Person? {
        nameTaken = false; val now = System.currentTimeMillis(); val nm = name.trim().take(20); if (nm.isEmpty()) return null
        val h = synchronized(heard) { heard.toList() }; val last = h.lastOrNull()?.takeIf { now - it.at < 90_000 && (!needLow || it.hz > 0f && it.hz < Pitch.LOW_SOFT) } ?: return null   // needLow: จะให้เป็นผู้ใหญ่/เจ้าของ ต้องแน่ใจว่าเสียงทุ้มจริง ไม่ใช่เสียงเด็กที่หลุดมา
        val more = h.filter { it !== last && now - it.at < 180_000 && dot(it.v, last.v) >= 0.35f && near(it.hz, last.hz) }.takeLast(3).map { it.v }
        fun add(p: Person): Person { for (x in more + last.v) p.extra.add(x); while (p.extra.size > 6) p.extra.removeAt(0); if (p.hz == 0f) p.hz = last.hz; save(c); return p }
        val people = all(c)
        if (kind == "owner") return add(owner(c) ?: put(c, null, nm, "owner", last.v))
        people.firstOrNull { it.kind != "owner" && it.name.equals(nm, true) }?.let { if (it.kind == "adult" && kind != "adult") { nameTaken = true; return null }; return add(it) }
        // "ไม่ใช่ ชื่อ…" → เสียงเดิมที่เพิ่งจำไปเมื่อกี้ = แก้ชื่อ ไม่ใช่คนใหม่
        people.filter { it.kind == kind && it.kind != "owner" && now - born(it) < 600_000 }.maxByOrNull { it.score(last.v) }?.takeIf { it.score(last.v) >= 0.5f }?.let { it.name = nm; return add(it) }
        val p = add(put(c, null, nm, kind, last.v)); Diag.log(c, "voices: met ${p.kind} · %.0fHz · samples=${p.extra.size} · total=${all(c).size}".format(java.util.Locale.US, last.hz)); return p
    }
    /** เด็กที่รู้ชื่อแล้ว คุยต่อในรอบเดียวกัน → เก็บเสียงเพิ่ม จะได้จำแม่นขึ้น (ผู้ใหญ่ไม่ทำแบบหลวมนี้) */
    @Synchronized fun grow(c: Context, p: Person, w: Who) { val last = synchronized(heard) { heard.lastOrNull() } ?: return
        if (!p.safe || w.person != null || w.low || w.secs < 1.2f || w.score < 0.25f || p.extra.size >= 6 || !near(p.hz, w.hz, 0.15f) || System.currentTimeMillis() - last.at > 5_000) return; p.extra.add(last.v); save(c) }
    /** เจ้าของพูดว่า "นกเป็นผู้ใหญ่ ให้ใช้ตัวเต็มได้" · ชื่อว่าง = คนที่เพิ่งแนะนำตัวล่าสุด */
    @Synchronized fun trust(c: Context, name: String, adult: Boolean): Person? {
        val l = all(c).filter { it.kind != "owner" }; val n = name.trim().removePrefix("น้อง").trim()
        val p = (if (n.isEmpty()) l.maxByOrNull { born(it) } else l.firstOrNull { it.name.equals(n, true) } ?: l.singleOrNull { it.name.contains(n, true) || n.contains(it.name, true) }) ?: return null
        if (adult) p.extra.removeAll { dot(it, p.anchor) < 0.4f }   // ให้สิทธิ์เต็ม = เอาเฉพาะเสียงที่แน่ใจ
        p.kind = if (adult) "adult" else "kid"; save(c); Diag.log(c, "voices: trust → ${p.kind}"); return p
    }
    /** ลายเสียงล่าสุดที่ถูกส่งไปคุยแบบปลอดภัย (อยู่ในหน่วยความจำ 10 นาที) → เจ้าของบอกได้ว่า "นี่ฉันเอง" */
    @Volatile private var lastSafe: FloatArray? = null; @Volatile private var lastSafeAt = 0L
    fun canClaim() = lastSafe != null && System.currentTimeMillis() - lastSafeAt < 600_000
    @Synchronized fun claim(c: Context): Boolean { val v = lastSafe ?: return false; if (!canClaim()) return false; val o = all(c).firstOrNull { it.kind == "owner" } ?: put(c, null, L.t("เจ้าของ", "Owner"), "owner", v)
        val before = o.score(v); o.extra.add(v); while (o.extra.size > 6) o.extra.removeAt(0); save(c); lastSafe = null; Diag.log(c, "voices: owner said it was him · was %.2f · extra=${o.extra.size}".format(java.util.Locale.US, before)); return true }
    /** วินาทีที่มีเสียงพูดจริง (ไม่นับช่วงเงียบ) */
    fun voiced(pcm: ShortArray): Float {
        val n = pcm.size / Mic.FRAME; if (n < 4) return 0f
        val r = DoubleArray(n) { i -> var s = 0.0; for (k in 0 until Mic.FRAME) { val v = pcm[i * Mic.FRAME + k].toDouble(); s += v * v }; Math.sqrt(s / Mic.FRAME) }
        val s = r.sorted(); val floor = s[n / 10]; val loud = s[(n * 9) / 10]; if (loud < 220 && loud < floor * 1.7) return 0f   // เสียงเบาเรียบๆ = เสียงรอบข้าง ไม่ใช่คนพูด
        val th = maxOf(70.0, minOf(floor * 1.8, loud * 0.5), loud * 0.15)
        return r.count { it > th } * Mic.FRAME / 16000f
    }
    @Volatile var learnInfo = ""
    /** จำเสียงใหม่: ตัดเป็นท่อน 3 วิ → ลายเสียงเฉลี่ย · null = ใช้ไม่ได้ (เสียงน้อยไป/มีหลายคนพูด) */
    fun learn(c: Context, pcm: ShortArray): FloatArray? {
        val seg = 48_000; val e = ArrayList<FloatArray>(); var i = 0
        while (i + 24_000 <= pcm.size) { val part = pcm.copyOfRange(i, minOf(pcm.size, i + seg)); if (voiced(part) >= 0.8f) embed(c, part)?.let { e.add(it) }; i += seg }
        if (e.size < 3) return null
        val m = norm(FloatArray(e[0].size) { k -> e.sumOf { it[k].toDouble() }.toFloat() }); val worst = e.map { dot(it, m) }.sorted()
        learnInfo = "parts=${e.size} worst=%.2f".format(java.util.Locale.US, worst.first()); Live.log("voices learn: $learnInfo"); return if (worst[0] < 0.45f && worst[worst.size / 3] < 0.55f) null else m
    }

    // ---------- โหลดตัวแยกเสียง (ครั้งเดียว ~28 MB) ----------
    fun download(c: Context, progress: (Int) -> Unit): String? {
        if (ready(c)) return null
        val tmp = File(dir(c), "spk.part")
        return try {
            var u = java.net.URL(URL); var k: java.net.HttpURLConnection; var hops = 0
            while (true) { k = (u.openConnection() as java.net.HttpURLConnection).apply { instanceFollowRedirects = false; connectTimeout = 20000; readTimeout = 60000 }; val code = k.responseCode
                if (code in 301..308 && hops++ < 5) { u = java.net.URL(u, k.getHeaderField("Location")); k.disconnect(); continue }
                if (code !in 200..299) return L.t("โหลดไม่ได้ (รหัส $code) ลองใหม่อีกครั้ง", "Download failed (code $code), try again"); break }
            val md = java.security.MessageDigest.getInstance("SHA-256"); val total = k.contentLength.coerceAtLeast(MB * 1_000_000); var got = 0L; var last = -1
            k.inputStream.use { i -> tmp.outputStream().use { o -> val b = ByteArray(65536); while (true) { val n = i.read(b); if (n < 0) break; o.write(b, 0, n); md.update(b, 0, n); got += n; val p = (got * 100 / total).toInt().coerceIn(0, 99); if (p != last) { last = p; progress(p) } } } }
            if (md.digest().joinToString("") { "%02x".format(it) } != SHA) { tmp.delete(); return L.t("ไฟล์ที่โหลดมาไม่ครบ ลองใหม่อีกครั้ง", "The download was incomplete, try again") }
            tmp.renameTo(model(c)); progress(100); null
        } catch (e: Exception) { L.t("โหลดไม่ได้ เช็กเน็ตแล้วลองใหม่", "Download failed, check the internet and try again") }
    }
}

/**
 * ด่านก่อนส่งเสียงให้ผู้ช่วย: เริ่มมีเสียงพูด → พักเสียงไว้จนรู้ว่าใครพูด (~1.3 วิ) แล้วค่อยปล่อย "ทั้งหมด" ตามไป
 * ผู้ช่วยตอบหลังพูดจบอยู่แล้ว เจ้าของจึงไม่รู้สึกช้าลง · เด็ก/คนไม่รู้จัก = เสียงไม่ถูกส่งไป Google
 */
class Gate(private val who: (ShortArray, Float) -> Voices.Who, private val pass: (List<ShortArray>) -> Unit, private val stop: (Voices.Who, List<ShortArray>) -> Boolean, private val sync: Boolean = false) {
    companion object { const val NEED = 40; const val END_HOLD = 16; const val MAX_HOLD = 125; const val REARM = 40 }
    private val ex = if (sync) null else Executors.newSingleThreadExecutor()
    private var mode = 0   // 0 เงียบ · 1 พักไว้ · 2 กำลังดูว่าใคร · 3 ปล่อยผ่าน · 4 หยุดแล้ว
    private var floor = 150.0; private var loud = 0; private var voice = 0; private var silent = 0
    private val pre = ArrayDeque<ShortArray>(); private val held = ArrayList<ShortArray>()
    /** กำลังพูดอยู่และยังไม่รู้ว่าใคร */
    val holding get() = mode == 1 || mode == 2
    @Synchronized fun reset() { if (mode != 4) { if (held.isNotEmpty() && mode == 1) { val h = held.toList(); held.clear(); pass(h) }; if (mode != 2) { mode = 0; loud = 0; pre.clear() } } }
    @Synchronized fun feed(f: ShortArray) {
        var s = 0.0; for (v in f) s += v.toDouble() * v; val r = Math.sqrt(s / f.size); val th = maxOf(floor * 1.8, floor + 60.0, 90.0); val hit = r > th
        when (mode) {
            0 -> { pre.addLast(f); while (pre.size > 10) pre.removeFirst(); pass(listOf(f))
                if (hit) loud++ else { loud = 0; floor = if (r < floor) floor * 0.8 + r * 0.2 else floor * 0.99 + r * 0.01 }
                if (loud >= 3) { mode = 1; voice = 3; silent = 0; held.clear() } }
            1 -> { held.add(f); if (hit) { voice++; silent = 0 } else silent++
                if (voice >= NEED || silent >= END_HOLD || held.size >= MAX_HOLD) judge() }
            2 -> held.add(f)
            3 -> { pass(listOf(f)); if (hit) silent = 0 else if (++silent >= REARM) { mode = 0; loud = 0; pre.clear() } }
        }
    }
    private fun judge() {
        val secs = voice * Mic.FRAME / 16000f; mode = 2
        val a = pre.toList() + held; val pcm = ShortArray(a.sumOf { it.size }); var p = 0; for (x in a) { x.copyInto(pcm, p); p += x.size }
        val job = Runnable { val w = try { who(pcm, secs) } catch (_: Throwable) { Voices.Who(null, 0f, false, secs) }
            synchronized(this) { if (mode != 2) return@Runnable
                if (stop(w, pre.toList() + held)) { mode = 4; held.clear(); return@Runnable }
                val h = held.toList(); held.clear(); mode = 3; silent = 0; if (h.isNotEmpty()) pass(h) } }
        if (sync) job.run() else ex!!.execute(job)
    }
    fun close() { synchronized(this) { mode = 4; held.clear() }; ex?.shutdown() }
}
