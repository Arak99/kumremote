// Sabaijai v2.61 — เรียก "สบายใจ" โดยไม่ต้องแตะจอ และไม่ต้องสมัครอะไร (เลิกใช้ Picovoice ที่ต้องมีกุญแจ)
// ฟังในมือถือทั้งหมด ไม่ส่งเสียงออกไปไหน: ตัวจับเสียงพูด (Silero VAD) ตัดช่วงที่มีคนพูด → ตัวแปลงเสียงเป็นข้อความภาษาไทย
// (sherpa-onnx zipformer ภาษาไทย) → ถ้ามีคำว่า "สบายใจ" (ไม่ใช่ "ไม่สบายใจ") = เรียก · ส่วนที่พูดต่อท้าย = คำสั่งแรก
// ไฟล์ตัวฟัง ~160 MB โหลดครั้งเดียว (ตั้งค่า › ผู้ช่วยเสียง › เรียก “สบายใจ”) จาก Releases ของ repo นี้ (wake-th-1)
package com.arak.sabaijai

import android.content.Context
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import java.io.File
import java.util.concurrent.Executors

object Wake {
    const val BASE = "https://github.com/Arak99/kumremote/releases/download/wake-th-1/"
    /** (ชื่อไฟล์, ขนาดโดยประมาณ ไบต์) */
    val FILES = listOf("encoder.int8.onnx" to 154_700_000L, "decoder.int8.onnx" to 1_300_000L, "joiner.int8.onnx" to 1_000_000L, "tokens.txt" to 40_000L, "silero_vad.onnx" to 640_000L)
    fun dir(ctx: Context) = File(ctx.filesDir, "wake-th")
    @Volatile var lastError: String? = null
    /** ได้ยินคำเรียก → (ข้อความที่พูดต่อท้าย "สบายใจ" (ว่าง = เรียกเฉยๆ), เสียงช่วงนั้นทั้งช่วง — ส่งให้ผู้ช่วยฟังเองได้ชัดกว่าข้อความที่ตัวฟังในเครื่องถอด) */
    @Volatile var onHit: ((String, ShortArray) -> Unit)? = null
    /** ข้อความล่าสุดที่ตัวฟังได้ยิน (ไว้ดูในบันทึก/ทดสอบ) */
    @Volatile var lastText = ""
    /** v3.3 ได้ยินคำสั้นๆ ที่คล้ายคำเรียกแต่ไม่นับว่าเรียก กี่ครั้ง (ส่งแค่จำนวน ไม่ส่งคำพูด) */
    @Volatile var near = 0

    /** โหลดไฟล์ตัวฟังครบแล้วไหม */
    fun ready(ctx: Context): Boolean { val d = dir(ctx); return FILES.all { File(d, it.first).let { f -> f.exists() && f.length() > 1000 } } }
    fun totalMb() = FILES.sumOf { it.second } / 1_000_000

    // ---------- โหลดไฟล์ตัวฟัง (ครั้งเดียว) ----------
    @Volatile var dlPct = -1; private set
    /** โหลดจากเธรดเบื้องหลัง → null = สำเร็จ · ข้อความ = เหตุที่โหลดไม่ได้ */
    fun download(ctx: Context, progress: (Int) -> Unit): String? {
        val d = dir(ctx); d.mkdirs()
        val total = FILES.sumOf { it.second }.toDouble(); var done = 0L
        try {
            for ((name, size) in FILES) {
                val f = File(d, name)
                if (f.exists() && f.length() > 1000) { done += size; continue }
                val tmp = File(d, "$name.part")
                var url = java.net.URL(BASE + name); var c: java.net.HttpURLConnection
                var hops = 0
                while (true) {   // GitHub ส่งต่อไปที่เก็บไฟล์อีกที่ (https → https)
                    c = (url.openConnection() as java.net.HttpURLConnection).apply { instanceFollowRedirects = false; connectTimeout = 20000; readTimeout = 60000 }
                    val code = c.responseCode
                    if (code in 301..308 && hops++ < 5) { url = java.net.URL(url, c.getHeaderField("Location")); c.disconnect(); continue }
                    if (code !in 200..299) return L.t("โหลดไม่ได้ (รหัส $code)", "Download failed (code $code)")
                    break
                }
                c.inputStream.use { i -> tmp.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024); var n: Int; var got = 0L; var lastP = -1
                    while (i.read(buf).also { n = it } > 0) {
                        o.write(buf, 0, n); got += n
                        val p = ((done + minOf(got, size)) * 100 / total).toInt().coerceIn(0, 99)
                        if (p != lastP) { lastP = p; dlPct = p; progress(p) }
                    }
                } }
                if (tmp.length() < 1000) { tmp.delete(); return L.t("ไฟล์ไม่ครบ ลองใหม่", "Incomplete file, try again") }
                tmp.renameTo(f); done += size
            }
            File(d, "hotwords.txt").writeText("สบายใจ\n")
            ctx.assets.open("wake_bpe.vocab").use { i -> File(d, "bpe.vocab").outputStream().use { i.copyTo(it) } }
            dlPct = -1; progress(100); return null
        } catch (e: Exception) {
            dlPct = -1
            return L.t("โหลดไม่ได้ — เช็กเน็ต แล้วแตะอีกครั้ง (โหลดต่อจากเดิมได้)", "Download failed — check the internet and tap again") + " (${e.javaClass.simpleName})"
        }
    }

    // ---------- ฟัง ----------
    private var vad: Vad? = null
    private var asr: OfflineRecognizer? = null
    private val ring = FloatArray(16000 * 20); private var total = 0L
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var decoding = false
    // v2.61 ต้องขึ้นต้นช่วงพูดด้วยคำเรียก (หลังเงียบ) — "สบายใจ" กลางประโยค ("ทำให้ลูกค้าสบายใจ", "ไม่สบายใจ") ไม่นับ
    //   ยอมคำนำ เฮ้/นี่/เอ่อ และเสียงที่ตัวฟังถอดเพี้ยนบ่อย (บายใจ/วายใจ/สลายใจ) — ทดสอบ 80 ประโยค: เรียกติด 54/56 เรียกผิดกลางประโยค 7/24 → 0 หลังใช้กฎนี้
    // คำว่า "สบายใจ" ที่ตัวฟังอาจได้ยินเพี้ยน · ต้องอยู่ต้นช่วงพูด (มีคำนำสั้นๆ ได้) หรือท้ายสุดของประโยค
    private val wakeCore = Regex("(สบายใจ|สะบายใจ|ซบายใจ|ส[ปวรล]ายใจ|สายใจ|สราใจ|บายใจ|วายใจ|ลายใจ|ไลน์ใจ|ฝ่ายใจ)")
    private val badBefore = Regex("(ไม่|ห|ให้|ตาม|ก็|ว่า|จะ|ได้|ความ|อย่าง|น่า|แบบ|ไป|อยู่|ที่|คน|แล้ว)$")   // "ไม่สบายใจ" "ให้สบายใจ" = ไม่ได้เรียก
    private val badAfter = Regex("^(ได้|จัง|มาก|ดี|แล้ว|เลย|กว่า)")            // "สบายใจได้เลย" = ไม่ได้เรียก
    private val marks = Regex("[\u0E31\u0E34-\u0E3A\u0E47-\u0E4E]")   // นับแต่ตัวอักษรหลัก ไม่นับสระบน/ล่าง วรรณยุกต์
    private val tailOk = Regex("(ครับ|ค่ะ|คะ|หน่อย|นะ)?")

    /** เปิดตัวฟัง → true = พร้อม · false = ดู lastError */
    @Synchronized fun start(ctx: Context): Boolean {
        if (vad != null && asr != null) return true
        if (!ready(ctx)) { lastError = L.t("ยังไม่ได้โหลดตัวฟังคำว่า \"สบายใจ\"", "The wake-word listener isn't downloaded yet"); return false }
        val d = dir(ctx).absolutePath
        if (!File(d, "bpe.vocab").exists()) try { ctx.assets.open("wake_bpe.vocab").use { i -> File(d, "bpe.vocab").outputStream().use { i.copyTo(it) } }; File(d, "hotwords.txt").writeText("สบายใจ\n") } catch (_: Exception) {}
        return try {
            vad = Vad(null, VadModelConfig(sileroVadModelConfig = SileroVadModelConfig(model = "$d/silero_vad.onnx", threshold = 0.5f,
                minSilenceDuration = 0.35f, minSpeechDuration = 0.25f, windowSize = 512, maxSpeechDuration = 8f), sampleRate = 16000, numThreads = 1))
            asr = OfflineRecognizer(null, OfflineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
                modelConfig = OfflineModelConfig(transducer = OfflineTransducerModelConfig(encoder = "$d/encoder.int8.onnx", decoder = "$d/decoder.int8.onnx", joiner = "$d/joiner.int8.onnx"),
                    tokens = "$d/tokens.txt", numThreads = 2, modelingUnit = "bpe", bpeVocab = "$d/bpe.vocab"),
                decodingMethod = "modified_beam_search", hotwordsFile = "$d/hotwords.txt", hotwordsScore = 1.5f))
            total = 0; lastError = null; true
        } catch (e: Throwable) {
            lastError = L.t("ตัวฟังคำเรียกเปิดไม่ได้: ", "Wake listener failed: ") + (e.message ?: e.javaClass.simpleName).take(120)
            android.util.Log.w("SBJ_WAKE", "start: $e"); stop(); false
        }
    }
    fun loaded() = vad != null && asr != null
    /** เริ่มฟังรอบใหม่ (ล้างเสียงค้างจากรอบก่อน) */
    @Synchronized fun reset() { try { vad?.reset() } catch (_: Throwable) {}; total = 0 }
    /** ป้อนเสียงจากไมค์ (ทีละ 512 ตัวอย่าง 16 kHz) — ตัดช่วงพูดแล้วแปลงเป็นข้อความบนเธรดแยก (ไมค์ไม่สะดุด) */
    fun feed(frame: ShortArray) {
        val v: Vad
        synchronized(this) {
            v = vad ?: return
            val f = FloatArray(frame.size) { frame[it] / 32768f }
            for (x in f) { ring[(total % ring.size).toInt()] = x; total++ }
            v.acceptWaveform(f)
            while (!v.empty()) {
                val s = v.front(); v.pop()
                // เติมเสียงก่อนหน้า 0.5 วิ (เสียง "ส" เบา ตัวจับเสียงพูดมักตัดทิ้ง)
                val b = maxOf(s.start - 8000L, total - ring.size + 1, 0L); val end = s.start + s.samples.size
                val len = (end - b).toInt(); if (len <= 0) continue
                val seg = FloatArray(len) { ring[((b + it) % ring.size).toInt()] }
                if (decoding) { android.util.Log.i("SBJ_WAKE", "skip segment (still decoding)"); continue }
                decoding = true
                worker.execute { try { check(seg, end) } finally { decoding = false } }
            }
        }
    }
    /** v3.2 เสียงที่พูดต่อหลังคำเรียก ระหว่างที่ตัวฟังกำลังคิด/สลับไมค์ (เดิมหายไป ต้องพูดใหม่) — ว่าง = ไม่ได้พูดต่อ */
    @Synchronized fun after(): ShortArray {
        val n = (total - hitEnd).coerceIn(0L, ring.size - 1L).toInt(); if (hitEnd <= 0 || n < 1600) return ShortArray(0)
        val b = total - n; val o = ShortArray(n) { (ring[((b + it) % ring.size).toInt()] * 32767f).toInt().coerceIn(-32768, 32767).toShort() }
        val fr = (0 until n / 512).map { o.copyOfRange(it * 512, it * 512 + 512) }
        return if (Live.hasSpeech(fr, 0)) o else ShortArray(0)
    }
    @Volatile private var hitEnd = 0L
    private fun check(seg: FloatArray, end: Long) {
        val r = asr ?: return
        val text = try { val st = r.createStream(); st.acceptWaveform(seg, 16000); r.decode(st); val x = r.getResult(st).text; st.release(); x } catch (e: Throwable) { android.util.Log.w("SBJ_WAKE", "decode: $e"); return }
        val tx = text.replace(" ", "").trim()
        lastText = tx
        android.util.Log.i("SBJ_WAKE", "heard: $tx")
        val m = match(tx) ?: run { if (tx.length <= 14 && tx.contains("ใจ")) near++; return }
        android.util.Log.i("SBJ_WAKE", "hit · rest=\"$m\""); hitEnd = end
        onHit?.invoke(m, ShortArray(seg.size) { (seg[it] * 32767f).toInt().coerceIn(-32768, 32767).toShort() })
    }
    /** ข้อความ → null = ไม่ได้เรียก · ข้อความต่อท้ายคำเรียก (ว่าง = เรียกเฉยๆ) — "ไม่สบายใจ" ไม่นับ */
    fun match(tx: String): String? {
        val t = tx.replace(" ", "")
        val m = wakeCore.find(t)
        if (m != null && m.range.first <= 12) {
            val b = t.substring(0, m.range.first)
            if ((b.replace(marks, "").length <= 5 || b.startsWith("ช่วย")) && !b.contains("ไม่") && !badBefore.containsMatchIn(b) && !badAfter.containsMatchIn(t.substring(m.range.last + 1)))
                return t.substring(m.range.last + 1)
        }
        val x = wakeCore.findAll(t).lastOrNull() ?: return null
        if (!tailOk.matches(t.substring(x.range.last + 1))) return null
        val b = t.substring(0, x.range.first)
        return if (b.length >= 4 && !badBefore.containsMatchIn(b)) b else null
    }
    @Synchronized fun stop() {
        try { vad?.release() } catch (_: Throwable) {}
        val r = asr; vad = null; asr = null; total = 0
        if (r != null) worker.execute { try { r.release() } catch (_: Throwable) {} }   // รอให้แปลงเสียงที่ค้างอยู่เสร็จก่อน ค่อยปล่อย
    }
}
