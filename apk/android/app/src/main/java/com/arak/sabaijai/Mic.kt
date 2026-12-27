// Sabaijai v2.49 — ไมค์ตัวเดียวของแอป (16 kHz, ทีละ 512 ตัวอย่าง = 32 มิลลิวินาที) ส่งให้ "ตัวฟังชื่อ" หรือ "คุยสด" ใช้ร่วมกัน
// ใช้ต้นเสียงแบบโทรศัพท์ (VOICE_COMMUNICATION) + ตัดเสียงสะท้อน/ลดเสียงรบกวนถ้ามือถือมี
package com.arak.sabaijai

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor

object Mic {
    const val RATE = 16000
    const val FRAME = 512
    /** ชุดทดสอบเท่านั้น: ใช้เสียงนี้แทนไมค์จริง (เล่นตามเวลาจริง แล้วตามด้วยความเงียบ) */
    @Volatile var testPcm: ByteArray? = null
    /** ใครรับเสียงอยู่ตอนนี้ (ตัวฟังชื่อ หรือ คุยสด) — null = ทิ้ง */
    @Volatile var sink: ((ShortArray) -> Unit)? = null
    /** ระดับเสียงล่าสุด 0..1 (ไว้ขยับวงไมค์บนจอ) */
    @Volatile var level = 0f
    /** เลขเซสชันเสียงของไมค์เรา (ไว้แยกว่าแอปอื่นกำลังอัดเสียงอยู่ไหม) — 0 = ไม่ได้เปิด */
    @Volatile var sessionId = 0
    @Volatile private var run = false
    @Volatile private var gen = 0
    private var th: Thread? = null

    fun allowed(ctx: Context) = ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    fun running() = run
    /** v3.2 ใครเปิดไมค์อยู่: voice = บริการผู้ช่วย · listen = ฟังแบบสั่งสั้นๆ บนหน้าจอ */
    @Volatile var owner = ""; private set
    /** ปิดเฉพาะถ้าเป็นไมค์ของเราเอง (บริการที่กำลังปิดตัว ต้องไม่ปิดไมค์ที่หน้าจอเพิ่งเปิด) */
    @Synchronized fun stopIf(who: String) { if (owner == who || !run) stop() }

    /** ต้นเสียงที่เปิดอยู่: true = แบบคุย (ตัดเสียงสะท้อน) · false = แบบฟังคำเรียก (หลบให้แอปอื่นได้) */
    @Volatile var talkMode = false; private set

    /**
     * เปิดไมค์ → false = เปิดไม่ได้
     * talk = true: คุยกับผู้ช่วย (VOICE_COMMUNICATION + ตัดเสียงสะท้อน)
     * talk = false: รอคำเรียก (VOICE_RECOGNITION — Android ให้แอปที่เปิดไมค์ทีหลังได้เสียงไป เราได้ความเงียบแล้วหลบเอง ไม่แย่งแอปอื่น)
     */
    @SuppressLint("MissingPermission")
    @Synchronized fun start(ctx: Context, talk: Boolean = true, who: String = "voice"): Boolean {
        if (run && talkMode == talk && owner == who) return true
        if (run) stop()
        owner = who
        talkMode = talk
        if (testPcm == null && !allowed(ctx)) return false
        val test = testPcm
        var rec: AudioRecord? = null
        if (test == null) {
            val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            rec = try { AudioRecord(if (talk) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, FRAME * 8)) } catch (e: Exception) { null }
            if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) { rec?.release(); return false }
            if (talk) {
                try { if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(rec.audioSessionId)?.enabled = true } catch (_: Exception) {}
                try { if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(rec.audioSessionId)?.enabled = true } catch (_: Exception) {}
            }
            try { rec.startRecording() } catch (e: Exception) { rec.release(); return false }
            if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) { rec.release(); return false }
            sessionId = rec.audioSessionId
        }
        run = true; peak = 0f; val my = ++gen
        val r = rec
        th = Thread {
            val buf = ShortArray(FRAME)
            var pos = 0; val t0 = System.nanoTime(); var n = 0L
            while (run && gen == my) {
                if (r != null) {
                    var got = 0
                    while (got < FRAME && run) { val k = r.read(buf, got, FRAME - got); if (k <= 0) break; got += k }
                    if (got < FRAME) { if (!run) break; Thread.sleep(10); continue }
                } else {
                    // เสียงทดสอบ: ตามเวลาจริง
                    for (i in 0 until FRAME) { buf[i] = if (test != null && pos + 1 < test.size) ((test[pos].toInt() and 0xff) or (test[pos + 1].toInt() shl 8)).toShort() else 0; pos += 2 }
                    n++; val due = t0 + n * 32_000_000L; val wait = (due - System.nanoTime()) / 1_000_000; if (wait > 0) Thread.sleep(wait)
                }
                var sum = 0.0; for (v in buf) sum += v.toDouble() * v
                level = (Math.sqrt(sum / FRAME) / 4000.0).toFloat().coerceIn(0f, 1f); if (level > peak) peak = level
                try { sink?.invoke(buf.copyOf()) } catch (e: Exception) { android.util.Log.w("SBJ_MIC", "sink: $e") }
            }
            try { r?.stop() } catch (_: Exception) {}
            r?.release()
        }.apply { name = "sbj-mic"; priority = Thread.MAX_PRIORITY; start() }
        return true
    }

    /** ระดับเสียงสูงสุดตั้งแต่เปิดไมค์ครั้งล่าสุด (ไว้จับว่าไมค์ได้แต่ความเงียบ) */
    @Volatile var peak = 0f
    /** v2.65 ปิดไมค์แล้ว "รอให้ปล่อยไมค์จริง" (สูงสุด 400 มิลลิวินาที) — Samsung: ถ้าเปิดไมค์ใหม่ทันทีตอนตัวฟังคำเรียกยังไม่ปล่อย ไมค์ใหม่ได้แต่ความเงียบ */
    @Synchronized fun stop() { run = false; gen++; sessionId = 0; sink = null; level = 0f; val t = th; th = null
        if (t != null && t !== Thread.currentThread()) try { t.join(400) } catch (_: Exception) {} }
}
