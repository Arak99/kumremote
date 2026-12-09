// Sabaijai v2.49 — แอปอัดเสียงเอง แล้วตัดจบเองตามความเงียบจริง (ไม่พึ่งตัวฟังเสียงของมือถือ ซึ่ง Samsung ตัดเร็วเกินไป)
//   • ยังไม่พูด: รอได้ 10 วินาที · พูดแล้วเงียบ ~1.8 วินาที = จบ (เว้นจังหวะคิดกลางประโยคได้) · ยาวสุด 30 วินาที
//   • วัดเสียงพื้นหลังเองตอนเริ่ม (ในร้าน/ในรถ/เพลงเบาๆ) แล้วปรับเกณฑ์ตาม
//   • แตะไมค์อีกครั้ง = ส่งที่พูดไปแล้วทันที (ไม่ต้องรอเงียบ)
//   • ช่วงเงียบกลางประโยคย่อเหลือ ~0.3 วิก่อนส่ง (ตรวจจริง: ผู้ช่วยตัดคำหลังช่วงเงียบยาวทิ้ง)
package com.arak.sabaijai

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.ByteArrayOutputStream

class Listen(private val ctx: Context, private val cb: Cb) {
    interface Cb {
        /** ระดับเสียง 0..1 + พูดอยู่ไหม (เรียกบนเธรดหน้าจอ ~10 ครั้ง/วินาที) */
        fun onLevel(level: Float, speaking: Boolean)
        /** เริ่มได้ยินเสียงพูด */
        fun onSpeech()
        /** จบ: pcm = เสียง 16 kHz (ว่าง = ไม่มีเสียงพูด) · why = silence | tap | max | nospeech | error */
        fun onDone(pcm: ByteArray, why: String, stats: String)
    }
    companion object {
        const val WAIT_MS = 10_000L        // ยังไม่พูด รอได้นานเท่านี้
        const val END_SILENCE_MS = 1_800L  // พูดแล้วเงียบนานเท่านี้ = จบ
        const val MAX_MS = 30_000L
        private const val FRAME_MS = 32L
        /** ทำ WAV จาก PCM 16 kHz โมโน 16 บิต */
        fun wav(pcm: ByteArray): ByteArray {
            val o = ByteArrayOutputStream(pcm.size + 44)
            fun i32(v: Int) { o.write(v and 0xff); o.write(v shr 8 and 0xff); o.write(v shr 16 and 0xff); o.write(v shr 24 and 0xff) }
            fun i16(v: Int) { o.write(v and 0xff); o.write(v shr 8 and 0xff) }
            o.write("RIFF".toByteArray()); i32(36 + pcm.size); o.write("WAVE".toByteArray())
            o.write("fmt ".toByteArray()); i32(16); i16(1); i16(1); i32(Mic.RATE); i32(Mic.RATE * 2); i16(2); i16(16)
            o.write("data".toByteArray()); i32(pcm.size); o.write(pcm)
            return o.toByteArray()
        }
    }

    private val h = Handler(Looper.getMainLooper())
    private val buf = ByteArrayOutputStream()
    private val pre = ArrayDeque<ByteArray>()        // เสียงก่อนเริ่มพูด 0.4 วิ (ไม่ให้คำแรกขาด)
    @Volatile private var done = false
    private var t0 = 0L; private var frames = 0
    private var floor = 0.0; private var calib = mutableListOf<Double>()
    private var speech = false; private var loud = 0; private var silentMs = 0L; private var speechAt = 0L
    private var peak = 0.0; private var lastUi = 0L

    /** เริ่มฟัง → false = เปิดไมค์ไม่ได้ */
    fun start(): Boolean {
        t0 = System.currentTimeMillis()
        if (!Mic.start(ctx, talk = false)) return false
        Mic.sink = { f -> onFrame(f) }
        return true
    }
    /** แตะไมค์อีกครั้ง: พูดไปแล้ว = ส่งเลย · ยังไม่พูด = ยกเลิก */
    fun finish() { h.post { end(if (speech) "tap" else "cancel") } }
    fun cancel() { done = true; Mic.stop() }

    private fun rms(f: ShortArray): Double { var s = 0.0; for (v in f) s += v.toDouble() * v; return Math.sqrt(s / f.size) }

    private fun onFrame(f: ShortArray) {
        if (done) return
        frames++
        val r = rms(f)
        val bytes = ByteArray(f.size * 2); for (i in f.indices) { bytes[i * 2] = (f[i].toInt() and 0xff).toByte(); bytes[i * 2 + 1] = (f[i].toInt() shr 8).toByte() }
        val now = System.currentTimeMillis(); val el = now - t0
        // 0.3 วิแรก: วัดเสียงพื้นหลัง
        if (frames <= 10) { calib += r; floor = calib.sorted()[calib.size / 2]; pre.addLast(bytes); return }
        val startTh = maxOf(floor * 3.0, 550.0)
        val keepTh = maxOf(floor * 1.8, 330.0)
        if (!speech) {
            pre.addLast(bytes); while (pre.size > 13) pre.removeFirst()
            if (r > startTh) loud++ else { loud = 0; floor = floor * 0.95 + r * 0.05 }   // เสียงพื้นหลังเปลี่ยนช้าๆ ก็ตามไป
            if (loud >= 3) { speech = true; speechAt = el; pre.forEach { buf.write(it) }; pre.clear(); h.post { if (!done) cb.onSpeech() } }
            else if (el > WAIT_MS) { h.post { end("nospeech") }; return }
        } else {
            peak = maxOf(peak, r)
            if (r < keepTh) silentMs += FRAME_MS else silentMs = 0
            // ช่วงเงียบกลางประโยคเก็บไว้แค่ ~0.3 วิ (ผู้ช่วยจะได้ฟังเป็นประโยคเดียว ไม่ตัดคำหลังช่วงเงียบทิ้ง + ส่งเร็วขึ้น)
            if (silentMs <= 320) buf.write(bytes)
            if (silentMs >= END_SILENCE_MS) { h.post { end("silence") }; return }
            if (el > MAX_MS) { h.post { end("max") }; return }
        }
        if (now - lastUi > 90) { lastUi = now; val lv = (r / 4000.0).toFloat().coerceIn(0f, 1f); val sp = speech && silentMs == 0L; h.post { if (!done) cb.onLevel(lv, sp) } }
    }

    private fun end(why: String) {
        if (done) return
        done = true; Mic.stop()
        val pcm = if (speech) buf.toByteArray() else ByteArray(0)
        val stats = "why=$why wait=${speechAt}ms len=${pcm.size / 32}ms floor=${floor.toInt()} peak=${peak.toInt()} total=${System.currentTimeMillis() - t0}ms"
        android.util.Log.i("SBJ_LISTEN", stats)
        cb.onDone(pcm, why, stats)
    }
}
