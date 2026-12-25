package com.arak.freeturn

import android.content.Context
import android.graphics.Bitmap
import android.media.*
import android.os.Build
import android.util.Log
import java.util.TreeMap
import kotlin.math.*

/** เตรียมเฟรมย่อรอบจุดที่กำลังดู ลากแล้วภาพเดินตามนิ้วโดยไม่ต้องรอตัวเล่น · ถอดภาพเองในเธรดแยก · ไฟล์ไหนทำไม่ได้ ok = false แล้วใช้วิธีเลื่อนแบบเดิม */
class Scrub(private val c: Context, private val clip: Clip, private val room: Long, private val fresh: () -> Unit) {
    class Frame(val us: Long, val bmp: Bitmap)
    @Volatile var ok = true; private set
    @Volatile private var dead = false; @Volatile private var want = -1L; @Volatile private var dir = 1
    private val lock = Object(); private val cache = TreeMap<Long, Bitmap>(); var bytes = 0L; private set
    private var lo = -1L; private var hi = -1L          // ช่วงที่มีครบทุกเฟรม
    private var tried = -1L; private var first = 0L; private var atEnd = false    // เฟรมแรกของไฟล์ · hi คือเฟรมสุดท้ายแล้ว
    private val gap = (clip.frame * 1000).toLong().coerceIn(4000, 200_000)

    private val th = Thread({ try { work() } catch (e: Throwable) { if (!dead) { Log.i("FT_VID", "scrub off: $e"); ok = false; fresh() } } finally { shut() } }, "scrub")

    /** นิ้วอยู่ตรงนี้ */
    fun aim(ms: Long) { val t = max(0L, ms) * 1000; if (t == want) return; if (want >= 0 && t != want) dir = if (t > want) 1 else -1; want = t; synchronized(lock) { lock.notifyAll() } }
    /** เฟรมที่ใกล้จุดนี้ที่สุดเท่าที่มี */
    fun best(ms: Long): Frame? = synchronized(lock) { val t = ms * 1000; val a = cache.floorEntry(t); val b = cache.ceilingEntry(t)
        val e = if (a == null) b else if (b == null) a else if (t - a.key <= b.key - t) a else b; e?.let { Frame(it.key, it.value) } }
    /** เฟรมถัดไปหรือก่อนหน้าที่อยู่ติดกันจริง (null = ยังไม่ได้เตรียมไว้) */
    fun beside(ms: Long, d: Int): Long? = synchronized(lock) { val now = best(ms)?.us ?: return null; if (now !in lo..hi) return null
        val k = (if (d > 0) cache.higherKey(now) else cache.lowerKey(now)) ?: return null; if (k in lo..hi) k / 1000 else null }
    fun close() { dead = true; synchronized(lock) { cache.clear(); bytes = 0; lock.notifyAll() } }

    // ---------- เธรดถอดภาพ ----------
    private var ex: MediaExtractor? = null; private var probe: MediaExtractor? = null; private var co: MediaCodec? = null
    private var fed = false; private var done = false; private var pos = -1L; private var turn = 0; private val info = MediaCodec.BufferInfo()
    private fun shut() { try { co?.stop() } catch (e: Throwable) {}; try { co?.release() } catch (e: Throwable) {}; try { ex?.release(); probe?.release() } catch (e: Throwable) {} }
    private fun source(): Pair<MediaExtractor, MediaFormat> { val x = MediaExtractor(); x.setDataSource(c, clip.src, null)
        for (i in 0 until x.trackCount) { val f = x.getTrackFormat(i); if (f.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) { x.selectTrack(i); return x to f } }
        x.release(); throw java.io.IOException("no video track") }

    private fun work() {
        val (x, f) = source(); ex = x; probe = source().first; first = max(0L, x.sampleTime); turn = if (f.containsKey(MediaFormat.KEY_ROTATION)) f.getInteger(MediaFormat.KEY_ROTATION) else 0
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible); if (Build.VERSION.SDK_INT >= 23) f.setInteger(MediaFormat.KEY_PRIORITY, 1)
        form = f; renew()
        while (!dead) {
            val t = want; if (t < 0) { nap(); continue }
            val size = synchronized(lock) { cache.values.firstOrNull()?.byteCount?.toLong() ?: 1_200_000L }
            val span = min(1_200_000L, (room / size * .4 * gap).toLong()).coerceAtLeast(gap * 6)
            val near = lo >= 0 && t in lo - gap..hi + gap
            val more = !atEnd && hi < t + span; val less = lo > max(first, t - span) + gap && lo != tried
            when {
                !near && lo >= 0 && t > hi && t - hi < 1_000_000L && !atEnd -> run(hi + 1, t + span, true)
                !near && !(atEnd && t > hi) -> { synchronized(lock) { lo = -1; hi = -1 }; atEnd = false; run(max(first, t - gap * 3), t + span / 2, true) }
                less && (dir < 0 || !more) -> { val was = lo; run(max(first, t - span), lo - 1, false); if (lo == was && want == t) tried = lo }   // เฟรมห่างผิดปกติ ไม่วนลองซ้ำ
                more -> run(hi + 1, t + span, true)
                else -> nap(t)
            }
        }
    }
    private var form: MediaFormat? = null; private var used = false; private var gave = false; private var again = 0
    private fun renew() { try { co?.release() } catch (e: Throwable) {}; used = false; gave = false; val f = form!!; co = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!).apply { configure(f, null, null, 0); start() } }
    /** ล้างของค้างในตัวถอด · ถ้ายังไม่เคยได้ภาพเลยต้องสร้างใหม่ ไม่งั้นข้อมูลหัวไฟล์หายแล้วถอดไม่ออก */
    private fun clean() { if (!used) return; if (gave) co!!.flush() else renew() }
    private fun nap(t: Long = -1) = synchronized(lock) { if (!dead && want == t || t < 0 && want < 0 && !dead) lock.wait(500) }
    private fun syncBefore(t: Long): Long { val p = probe!!; p.seekTo(t, MediaExtractor.SEEK_TO_PREVIOUS_SYNC); return p.sampleTime.let { if (it < 0) first else it } }

    /** ถอดตั้งแต่ a ถึง b เก็บทุกเฟรม · ระหว่างทางจากภาพเต็มก่อนหน้าเก็บห่างๆ ไว้โชว์ไปพลาง */
    private fun run(a: Long, b: Long, ahead: Boolean) {
        val s = syncBefore(a)
        if (done || pos < 0 || pos >= a || pos < s) { clean(); ex!!.seekTo(s, MediaExtractor.SEEK_TO_PREVIOUS_SYNC); fed = false; done = false; pos = -1 }
        var loose = -1L; var start = -1L; var quiet = 0
        while (!dead) {
            if (!ahead && a > b) return
            val i = output()
            if (i == -2) { if (++quiet > 150) { if (++again > 3) throw java.io.IOException("decoder stuck"); renew(); pos = -1; fed = false; done = false; return }; continue }
            quiet = 0; gave = true; val t = want
            if (i == -1) { if (ahead) synchronized(lock) { if (hi < 0) { val k = max(first, pos); lo = k; hi = k }; atEnd = true } else synchronized(lock) { if (start >= 0) lo = start }; return }
            pos = info.presentationTimeUs; val p = pos
            val inside = if (ahead) p >= a else p in a..b
            val keep = inside || p < a && (loose < 0 || p - loose >= 300_000L) && !(lo >= 0 && t in lo - gap..hi + gap)
            val pic = if (keep) co!!.getOutputImage(i) else null
            val bmp = try { if (pic != null) shrink(pic) else null } finally { pic?.close(); co!!.releaseOutputBuffer(i, false) }
            if (bmp != null) { if (!inside) loose = p; if (start < 0 && inside) start = p; put(p, bmp, inside && ahead); fresh() }
            if (p >= b) { if (!ahead && start >= 0) synchronized(lock) { if (cache.containsKey(start)) lo = start else lo = cache.ceilingKey(start) ?: lo }; return }
            // นิ้วไปไกลแล้ว: กลับไปเลือกช่วงใหม่ (ถ้าไม่มีภาพเต็มคั่นอยู่ รอบหน้าจะถอดต่อจากตรงนี้เลย)
            if (t < a - 600_000L && ahead || t > b + 600_000L || !ahead && t > hi + gap || !ahead && dir > 0 && !atEnd && hi < t + 200_000L) return
        }
    }
    private fun put(us: Long, b: Bitmap, dense: Boolean) = synchronized(lock) {
        if (dead) return@synchronized
        cache.put(us, b)?.let { bytes -= it.byteCount }; bytes += b.byteCount
        if (dense) { if (lo < 0) lo = us; hi = max(hi, us) }
        val t = max(0L, want)
        while (bytes > room && cache.size > 2) { val l = cache.firstKey(); val r = cache.lastKey(); val k = if (t - l > r - t) l else r
            bytes -= cache.remove(k)!!.byteCount; if (lo >= 0 && k in lo..hi) { if (k == l) lo = cache.firstKey() else { hi = cache.lastKey(); atEnd = false }; if (lo > hi) { lo = -1; hi = -1 } } }
    }
    /** -2 ยังไม่ออก · -1 จบไฟล์ · อื่นๆ = หมายเลขภาพ */
    private fun output(): Int { val m = co!!; val x = ex!!; if (done) return -1
        while (!fed) { val i = m.dequeueInputBuffer(0); if (i < 0) break; used = true; val n = x.readSampleData(m.getInputBuffer(i)!!, 0)
            if (n < 0) { m.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else { m.queueInputBuffer(i, 0, n, x.sampleTime, 0); x.advance() } }
        val o = m.dequeueOutputBuffer(info, 10_000); if (o < 0) return -2
        val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0; if (end) done = true
        if (info.size == 0) { m.releaseOutputBuffer(o, false); return if (end) -1 else -2 }
        return o }

    private var ra = ByteArray(0); private var rb = ByteArray(0); private var rc = ByteArray(0)
    /** ภาพดิบ → ภาพสีด้านยาวไม่เกิน 720 หมุนตามที่กล้องบันทึก */
    private fun shrink(p: Image): Bitmap {
        if (p.format != android.graphics.ImageFormat.YUV_420_888) throw java.io.IOException("format ${p.format}")
        val r = p.cropRect; val sw = r.width(); val sh = r.height(); val k = min(1f, 720f / max(sw, sh)); val w = max(2, (sw * k).toInt()); val h = max(2, (sh * k).toInt())
        val y = p.planes[0]; val u = p.planes[1]; val v = p.planes[2]
        fun row(q: Image.Plane, line: Int, cols: Int, buf: ByteArray): ByteArray { val n = (cols - 1) * q.pixelStride + 1; val o = if (buf.size >= n) buf else ByteArray(n); val b = q.buffer.duplicate(); b.position(line * q.rowStride); b.get(o, 0, min(n, b.remaining())); return o }
        val out = IntArray(w * h); val side = turn % 180 != 0; val ow = if (side) h else w; val oh = if (side) w else h
        val hd = min(sw, sh) >= 720; val rv = if (hd) 459 else 409; val gu = if (hd) 55 else 100; val gv = if (hd) 136 else 208; val bu = if (hd) 541 else 516
        val xs = IntArray(w) { r.left + (it * sw / w) }; val yc = r.right; val cc = (r.right + 1) / 2
        for (j in 0 until h) { val sy = r.top + j * sh / h; ra = row(y, sy, yc, ra); rb = row(u, sy / 2, cc, rb); rc = row(v, sy / 2, cc, rc)
            for (i in 0 until w) { val x = xs[i]; val l = 298 * ((ra[x * y.pixelStride].toInt() and 255) - 16) + 128; val cb = (rb[x / 2 * u.pixelStride].toInt() and 255) - 128; val cr = (rc[x / 2 * v.pixelStride].toInt() and 255) - 128
                val red = (l + rv * cr shr 8).coerceIn(0, 255); val grn = (l - gu * cb - gv * cr shr 8).coerceIn(0, 255); val blu = (l + bu * cb shr 8).coerceIn(0, 255)
                val at = when (turn) { 90 -> i * ow + (ow - 1 - j); 180 -> (oh - 1 - j) * ow + (ow - 1 - i); 270 -> (oh - 1 - i) * ow + j; else -> j * ow + i }
                out[at] = -0x1000000 or (red shl 16) or (grn shl 8) or blu } }
        return Bitmap.createBitmap(out, ow, oh, Bitmap.Config.ARGB_8888)
    }
    init { th.start() }   // เริ่มเมื่อทุกค่าพร้อมแล้ว
}
