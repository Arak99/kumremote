// Sabaijai v3.2 — แอปอัดเสียงเอง แล้วตัดจบเองตามความเงียบจริง (ไม่พึ่งตัวฟังเสียงของมือถือ ซึ่ง Samsung ตัดเร็วเกินไป)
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
        const val MAX_MS = 20_000L         // พูดยาวสุด (นับจากเริ่มพูด)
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
    private val pre = ArrayDeque<ByteArray>()        // เสียงก่อนเริ่มพูด 0.9 วิ (ไม่ให้คำแรกขาด)
    @Volatile private var done = false; private var seeding = false
    private var t0 = 0L; private var frames = 0
    private var floor = 0.0; private var calib = mutableListOf<Double>()
    private var speech = false; private var loud = 0; private var silentMs = 0L; private var speechAt = 0L
    private var peak = 0.0; private var lastUi = 0L; private var voice = 0.0
    private val waitBuf = ByteArrayOutputStream(); private var waitMax = 0.0   // เสียงช่วงรอทั้งหมด (สำรอง ถ้าพูดเบาจนไม่ถึงเกณฑ์)

    /** เริ่มฟัง → false = เปิดไมค์ไม่ได้ */
    /** seed = เสียงที่พูดมาแล้วตอนรอผู้ช่วย (ต่อไม่ติด) — ใช้ต่อเลย ไม่ต้องพูดใหม่ */
    fun start(seed: ShortArray? = null): Boolean {
        t0 = System.currentTimeMillis()
        if (!Mic.start(ctx, talk = true, who = "listen")) return false   // v2.50: ต้นเสียงแบบโทรศัพท์ (ปรับความดัง+ลดเสียงรบกวนเอง — บน Samsung เสียงพูดเบามากถ้าไม่ใช้)
        if (seed != null) {
            seeding = true; var i = 0
            while (i + Mic.FRAME <= seed.size && !done) { onFrame(seed.copyOfRange(i, i + Mic.FRAME)); i += Mic.FRAME }
            seeding = false
            if (speech && silentMs >= END_SILENCE_MS) { h.post { end("silence") } }   // พูดจบไปแล้วจริงๆ → ส่งเลย · ยังพูดอยู่ = ฟังต่อ
        }
        if (!done) Mic.sink = { f -> onFrame(f) }
        return true
    }
    /** แตะไมค์อีกครั้ง: พูดไปแล้ว = ส่งเลย · ยังไม่พูด = ยกเลิก */
    fun finish() { h.post { end(if (speech) "tap" else "cancel") } }
    fun cancel() { done = true; Mic.stopIf("listen") }

    private fun rms(f: ShortArray): Double { var s = 0.0; for (v in f) s += v.toDouble() * v; return Math.sqrt(s / f.size) }

    private fun onFrame(f: ShortArray) {
        if (done) return
        frames++
        val r = rms(f)
        val bytes = ByteArray(f.size * 2); for (i in f.indices) { bytes[i * 2] = (f[i].toInt() and 0xff).toByte(); bytes[i * 2 + 1] = (f[i].toInt() shr 8).toByte() }
        val now = System.currentTimeMillis(); val el = now - t0
        // 0.3 วิแรก: วัดเสียงพื้นหลัง
        if (frames <= 10) { calib += r; floor = calib.sorted()[calib.size / 4]; pre.addLast(bytes); return }
        // v2.50 (จากบันทึก Samsung A73 จริง: เสียงพูด ~1,100–1,600 พื้นหลัง 130–490):
        //  • เกณฑ์ "เริ่มพูด" เทียบกับพื้นหลัง ไม่ใช้ค่าตายตัวสูงๆ · พื้นหลังลดลงเร็ว ขึ้นช้ามาก (เสียงพูดไม่ดันเกณฑ์ขึ้นจนจับไม่ได้)
        //  • "เงียบ" เทียบกับความดังของเสียงพูดเองด้วย (มีเพลง/ทีวีคลอ ก็ยังรู้ว่าพูดจบ)
        val startTh = maxOf(floor * 1.8, floor + 150.0, 200.0)
        val keepTh = maxOf(floor * 1.5, floor + 90.0, voice * 0.28, 140.0)
        if (!speech) {
            pre.addLast(bytes); while (pre.size > 28) pre.removeFirst()
            waitBuf.write(bytes); waitMax = maxOf(waitMax, r)
            if (r > startTh) loud++ else { loud = 0; floor = if (r < floor) floor * 0.8 + r * 0.2 else floor * 0.997 + r * 0.003 }
            if (loud >= 3) { speech = true; speechAt = el; voice = r; pre.forEach { buf.write(it) }; pre.clear(); h.post { if (!done) cb.onSpeech() } }
            else if (el > WAIT_MS) {
                // ไม่เคยดังถึงเกณฑ์ แต่มีเสียงอะไรบ้าง (เช่น พูดเบา) → ส่งให้ผู้ช่วยฟังเองดีกว่าบอกว่าไม่ได้ยิน
                if (waitMax > floor * 1.3 + 60) { speech = true; speechAt = -1; h.post { end("quiet") } } else h.post { end("nospeech") }
                return
            }
        } else {
            peak = maxOf(peak, r)
            if (r > startTh) voice = voice * 0.9 + r * 0.1   // ความดังเสียงพูดโดยเฉลี่ย
            if (r < keepTh) silentMs += FRAME_MS else silentMs = 0
            // ช่วงเงียบกลางประโยคเก็บไว้แค่ ~0.3 วิ (ผู้ช่วยจะได้ฟังเป็นประโยคเดียว ไม่ตัดคำหลังช่วงเงียบทิ้ง + ส่งเร็วขึ้น)
            if (silentMs <= 320) buf.write(bytes)
            if (seeding) return
            if (silentMs >= END_SILENCE_MS) { h.post { end("silence") }; return }
            if (el - speechAt > MAX_MS) { h.post { end("max") }; return }
        }
        if (now - lastUi > 90) { lastUi = now; val lv = (r / 1500.0).toFloat().coerceIn(0f, 1f); val sp = speech && silentMs == 0L; h.post { if (!done) cb.onLevel(lv, sp) } }
    }

    private fun end(why: String) {
        if (done) return
        done = true; Mic.stopIf("listen")
        val pcm = if (why == "quiet") waitBuf.toByteArray() else if (speech) buf.toByteArray() else ByteArray(0)
        val stats = "why=$why voice=${voice.toInt()} wait=${speechAt}ms len=${pcm.size / 32}ms floor=${floor.toInt()} peak=${peak.toInt()} waitMax=${waitMax.toInt()} total=${System.currentTimeMillis() - t0}ms"
        android.util.Log.i("SBJ_LISTEN", stats)
        cb.onDone(pcm, why, stats)
    }
}
