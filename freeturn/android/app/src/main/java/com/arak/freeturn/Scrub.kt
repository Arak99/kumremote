package com.arak.freeturn

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.media.*
import android.os.Build
import android.util.Log
import java.nio.ByteBuffer
import java.nio.IntBuffer
import java.util.TreeMap
import kotlin.math.*

/** เตรียมเฟรมเต็มความละเอียด (ด้านยาวไม่เกิน 1920) รอบจุดที่กำลังดู เก็บเป็นภาพดิบ แปลงเป็นสีเฉพาะเฟรมที่จะโชว์ ลากแล้วภาพเดินตามนิ้วโดยไม่ต้องรอตัวเล่น · ถอดภาพเองในเธรดแยก · ไฟล์ไหนทำไม่ได้ ok = false แล้วใช้วิธีเลื่อนแบบเดิม */
class Scrub(private val c: Context, private val clip: Clip, private val room: Long, private val fresh: () -> Unit, private val shown: (Long, Bitmap?) -> Unit) {
    class Frame(val us: Long)
    private companion object {
        /** ความสว่าง x, ฐานดำ, แดงจาก V, เขียวจาก U, เขียวจาก V, น้ำเงินจาก U · 601, 709, 2020 อย่างละช่วงแคบและเต็ม */
        val MIXES = listOf(intArrayOf(298, 16, 409, 100, 208, 516), intArrayOf(256, 0, 359, 88, 183, 454), intArrayOf(298, 16, 459, 55, 136, 541), intArrayOf(256, 0, 403, 48, 120, 475), intArrayOf(298, 16, 430, 48, 167, 548), intArrayOf(256, 0, 377, 42, 146, 482))
    }
    /** ภาพดิบหนึ่งเฟรม: สว่าง w x h ต่อด้วยสีสองระนาบครึ่งขนาด เก็บใน Bitmap ชนิด 1 ไบต์เพราะอยู่นอกหน่วยความจำของ Java */
    private class Raw(val w: Int, val h: Int, val box: Bitmap)
    @Volatile var ok = true; private set
    @Volatile private var dead = false; @Volatile private var want = -1L; @Volatile private var dir = 1
    private val lock = Object(); private val cache = TreeMap<Long, Raw>(); var bytes = 0L; private set
    private var lo = -1L; private var hi = -1L          // ช่วงที่มีครบทุกเฟรม
    private var tried = -1L; private var first = 0L; private var atEnd = false    // เฟรมแรกของไฟล์ · hi คือเฟรมสุดท้ายแล้ว
    private val gap = (clip.frame * 1000).toLong().coerceIn(4000, 200_000)

    private val th = Thread({ try { work() } catch (e: Throwable) { if (!dead) { Log.i("FT_VID", "scrub off: $e"); ok = false; fresh() } } finally { shut() } }, "scrub")

    /** นิ้วอยู่ตรงนี้ */
    fun aim(ms: Long) { val t = max(0L, ms) * 1000; if (t == want) return; if (want >= 0 && t != want) dir = if (t > want) 1 else -1; want = t; synchronized(lock) { lock.notifyAll() } }
    /** เฟรมที่ใกล้จุดนี้ที่สุดเท่าที่มี */
    fun best(ms: Long): Frame? = synchronized(lock) { val t = ms * 1000; val a = cache.floorEntry(t); val b = cache.ceilingEntry(t)
        val e = if (a == null) b else if (b == null) a else if (t - a.key <= b.key - t) a else b; e?.let { Frame(it.key) } }
    /** เฟรมถัดไปหรือก่อนหน้าที่อยู่ติดกันจริง (null = ยังไม่ได้เตรียมไว้) */
    fun beside(ms: Long, d: Int): Long? = synchronized(lock) { val now = best(ms)?.us ?: return null; if (now !in lo..hi) return null
        val k = (if (d > 0) cache.higherKey(now) else cache.lowerKey(now)) ?: return null; if (k in lo..hi) k / 1000 else null }
    fun close() { dead = true; synchronized(lock) { cache.values.forEach { it.box.recycle() }; cache.clear(); pool.forEach { it.recycle() }; pool.clear(); bytes = 0; lock.notifyAll() }; synchronized(desk) { desk.notifyAll() } }

    // ---------- เธรดแปลงสี: ทำเฉพาะเฟรมล่าสุดที่ขอ ----------
    private val desk = Object(); private var asked = -1L; private val hands = min(4, Runtime.getRuntime().availableProcessors()).coerceAtLeast(1)
    private val crew = java.util.concurrent.Executors.newFixedThreadPool(hands)
    private val ring = arrayOfNulls<Bitmap>(3); private var turnAt = 0
    /** ขอดูเฟรมนี้ (เวลาตรงจาก best) */
    fun show(us: Long) = synchronized(desk) { asked = us; desk.notifyAll() }
    private val painter = Thread({ try { while (!dead) { val us = synchronized(desk) { while (asked < 0 && !dead) desk.wait(); val k = asked; asked = -1; k }; if (dead) break
        val i = turnAt; turnAt = (turnAt + 1) % 3; val b = paint(us, ring[i]); if (b != null) ring[i] = b; if (!dead) shown(us, b) } }
        catch (e: Throwable) { if (!dead) { Log.i("FT_VID", "paint off: $e"); ok = false; shown(-1, null) } } finally { crew.shutdown() } }, "scrub-paint")
    /** สำหรับตรวจ: ภาพสีของเฟรมนี้ */
    fun picture(us: Long): Bitmap? = Painter().run(us, null)
    private fun paint(us: Long, old: Bitmap?) = main.run(us, old)
    private val main = Painter()
    private inner class Painter {
        private var flat = ByteArray(0); private var ints = IntArray(0)
        fun run(us: Long, old: Bitmap?): Bitmap? {
            val r = synchronized(lock) { if (dead) return null; val q = cache[us] ?: return null; if (flat.size != q.box.byteCount) flat = ByteArray(q.box.byteCount); q.box.copyPixelsToBuffer(ByteBuffer.wrap(flat)); q }
            val w = r.w; val h = r.h; val side = turn % 180 != 0; val ow = if (side) h else w; val oh = if (side) w else h; if (ints.size != w * h) ints = IntArray(w * h)
            val n = if (w * h < 300_000) 1 else hands
            if (n == 1) rows(r, 0, h) else (0 until n).map { k -> crew.submit { rows(r, h * k / n, h * (k + 1) / n) } }.forEach { it.get() }
            val b = if (old != null && old.width == ow && old.height == oh) old else Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888).apply { setHasAlpha(false) }
            b.copyPixelsFromBuffer(IntBuffer.wrap(ints)); return b
        }
        private fun rows(r: Raw, from: Int, to: Int) { val w = r.w; val h = r.h; val cw = (w + 1) / 2; val u0 = w * h; val v0 = u0 + cw * ((h + 1) / 2); val a = flat; val out = ints
            val m = tone ?: mix(null); val yk = m[0]; val yo = m[1]; val rv = m[2]; val gu = m[3]; val gv = m[4]; val bu = m[5]
            for (j in from until to) { val yl = j * w; val cl = (j / 2) * cw
                // ตำแหน่งปลายทางของจุดแรกในแถว และก้าวต่อจุด ตามทิศที่กล้องบันทึก
                var at: Int; val step: Int
                when (turn) { 90 -> { at = h - 1 - j; step = h }; 180 -> { at = (h - 1 - j) * w + w - 1; step = -1 }; 270 -> { at = (w - 1) * h + j; step = -h }; else -> { at = yl; step = 1 } }
                for (i in 0 until w) { val l = yk * ((a[yl + i].toInt() and 255) - yo) + 128; val cb = (a[u0 + cl + (i shr 1)].toInt() and 255) - 128; val cr = (a[v0 + cl + (i shr 1)].toInt() and 255) - 128
                    var red = l + rv * cr shr 8; var grn = l - gu * cb - gv * cr shr 8; var blu = l + bu * cb shr 8
                    if (red < 0) red = 0 else if (red > 255) red = 255; if (grn < 0) grn = 0 else if (grn > 255) grn = 255; if (blu < 0) blu = 0 else if (blu > 255) blu = 255
                    out[at] = -0x1000000 or (blu shl 16) or (grn shl 8) or red; at += step } } }
    }

    // ---------- เธรดถอดภาพ ----------
    private var ex: MediaExtractor? = null; private var probe: MediaExtractor? = null; private var co: MediaCodec? = null
    private var fed = false; private var done = false; private var pos = -1L; private var turn = 0; private val info = MediaCodec.BufferInfo()
    private fun shut() { try { co?.stop() } catch (e: Throwable) {}; try { co?.release() } catch (e: Throwable) {}; try { ex?.release(); probe?.release() } catch (e: Throwable) {} }
    private fun source(): Pair<MediaExtractor, MediaFormat> { val x = MediaExtractor(); try { x.setDataSource(c, clip.src, null) } catch (e: Exception) { x.release(); throw e }
        for (i in 0 until x.trackCount) { val f = x.getTrackFormat(i); if (f.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) { x.selectTrack(i); return x to f } }
        x.release(); throw java.io.IOException("no video track") }

    private fun work() {
        val (x, f) = source(); ex = x; probe = source().first; first = max(0L, x.sampleTime); turn = if (f.containsKey(MediaFormat.KEY_ROTATION)) f.getInteger(MediaFormat.KEY_ROTATION) else 0
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible); if (Build.VERSION.SDK_INT >= 23) f.setInteger(MediaFormat.KEY_PRIORITY, 1)
        form = f; renew()
        while (!dead) {
            val t = want; if (t < 0) { nap(); continue }
            val size = synchronized(lock) { cache.values.firstOrNull()?.box?.byteCount?.toLong() ?: 3_200_000L }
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
    private fun renew() { try { co?.release() } catch (e: Throwable) {}; used = false; gave = false; val f = form!!; val m = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!); co = m; m.configure(f, null, null, 0); m.start() }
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
            val bmp = try { if (pic != null) hold(pic) else null } finally { pic?.close(); co!!.releaseOutputBuffer(i, false) }
            if (bmp != null) { if (!inside) loose = p; if (start < 0 && inside) start = p; put(p, bmp, inside && ahead); fresh() }
            if (p >= b) { if (!ahead && start >= 0) synchronized(lock) { if (cache.containsKey(start)) lo = start else lo = cache.ceilingKey(start) ?: lo }; return }
            // นิ้วไปไกลแล้ว: กลับไปเลือกช่วงใหม่ (ถ้าไม่มีภาพเต็มคั่นอยู่ รอบหน้าจะถอดต่อจากตรงนี้เลย)
            if (t < a - 600_000L && ahead || t > b + 600_000L || !ahead && t > hi + gap || !ahead && dir > 0 && !atEnd && hi < t + 200_000L) return
        }
    }
    private val pool = ArrayList<Bitmap>()
    private fun toss(b: Bitmap) { bytes -= b.byteCount; if (pool.size < 3) pool += b else b.recycle() }
    private fun put(us: Long, b: Raw, dense: Boolean) = synchronized(lock) {
        if (dead) { b.box.recycle(); return@synchronized }
        cache.put(us, b)?.let { toss(it.box) }; bytes += b.box.byteCount
        if (dense) { if (lo < 0) lo = us; hi = max(hi, us) }
        val t = max(0L, want)
        while (bytes > room && cache.size > 2) { val l = cache.firstKey(); val r = cache.lastKey(); val k = if (t - l > r - t) l else r
            toss(cache.remove(k)!!.box); if (lo >= 0 && k in lo..hi) { if (k == l) lo = cache.firstKey() else { hi = cache.lastKey(); atEnd = false }; if (lo > hi) { lo = -1; hi = -1 } } }
    }
    /** -2 ยังไม่ออก · -1 จบไฟล์ · อื่นๆ = หมายเลขภาพ */
    private fun output(): Int { val m = co!!; val x = ex!!; if (done) return -1
        while (!fed) { val i = m.dequeueInputBuffer(0); if (i < 0) break; used = true; val n = x.readSampleData(m.getInputBuffer(i)!!, 0)
            if (n < 0) { m.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else { m.queueInputBuffer(i, 0, n, x.sampleTime, 0); x.advance() } }
        val o = m.dequeueOutputBuffer(info, 10_000); if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && !tuned) tone = mix(m.outputFormat); if (o < 0) return -2
        val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0; if (end) done = true
        if (info.size == 0) { m.releaseOutputBuffer(o, false); return if (end) -1 else -2 }
        return o }

    @Volatile private var tone: IntArray? = clip.mix
    /** เทียบสีกับตัวเล่นแล้ว */
    @Volatile var tuned = clip.mix != null; private set
    /** เทียบกับภาพจริงจากตัวเล่นที่เวลาเดียวกัน แล้วเลือกค่าสีที่ใกล้สุด (มือถือแต่ละรุ่นแปลงสีไม่เหมือนกัน) ลากแล้วสีจะไม่กระโดด */
    fun tune(ms: Long, tv: Bitmap) { val us = best(ms)?.us ?: return; if (abs(us / 1000 - ms) > clip.frame * .6f) return
        var a = ByteArray(0); val r = synchronized(lock) { val q = cache[us]; if (dead || q == null) null else { a = ByteArray(q.box.byteCount); q.box.copyPixelsToBuffer(ByteBuffer.wrap(a)); q } } ?: return
        val w = r.w; val h = r.h; val cw = (w + 1) / 2; val u0 = w * h; val v0 = u0 + cw * ((h + 1) / 2); val now = tone ?: mix(null); val all = listOf(now) + MIXES; val err = LongArray(all.size)
        for (y in 0 until tv.height) for (x in 0 until tv.width) { val fx = (x + .5f) / tv.width; val fy = (y + .5f) / tv.height
            val i = ((when (turn) { 90 -> fy; 180 -> 1 - fx; 270 -> 1 - fy; else -> fx }) * w).toInt().coerceIn(0, w - 1); val j = ((when (turn) { 90 -> 1 - fx; 180 -> 1 - fy; 270 -> fx; else -> fy }) * h).toInt().coerceIn(0, h - 1)
            val l0 = a[j * w + i].toInt() and 255; val c = (j / 2) * cw + i / 2; val cb = (a[u0 + c].toInt() and 255) - 128; val cr = (a[v0 + c].toInt() and 255) - 128; val p = tv.getPixel(x, y)
            for ((k, m) in all.withIndex()) { val l = m[0] * (l0 - m[1]) + 128; val e = abs((l + m[2] * cr shr 8).coerceIn(0, 255) - (p shr 16 and 255)) + abs((l - m[3] * cb - m[4] * cr shr 8).coerceIn(0, 255) - (p shr 8 and 255)) + abs((l + m[5] * cb shr 8).coerceIn(0, 255) - (p and 255)); err[k] = err[k] + min(e, 120).toLong() } }
        val k = err.indices.minByOrNull { err[it] }!!; if (err[k] < err[0] * .9) tone = all[k]; clip.mix = tone ?: now; tuned = true; Log.i("FT_VID", "tune ${err.toList()} -> $k") }
    /** ค่าแปลงสีตามที่ไฟล์บอก · ไม่บอกก็เดาจากขนาดแบบเดียวกับตัวเล่น */
    private fun mix(f: MediaFormat?): IntArray { fun get(k: String): Int { for (q in listOf(f, form)) if (q != null && q.containsKey(k)) { val v = q.getInteger(k); if (v > 0) return v }; return 0 }
        val full = get(MediaFormat.KEY_COLOR_RANGE) == MediaFormat.COLOR_RANGE_FULL; val std = get(MediaFormat.KEY_COLOR_STANDARD)
        val hd = if (std == 0) min(clip.w, clip.h) >= 720 else std == MediaFormat.COLOR_STANDARD_BT709
        return MIXES[(if (std == MediaFormat.COLOR_STANDARD_BT2020) 4 else if (hd) 2 else 0) + if (full) 1 else 0] }
    private var pack = ByteArray(0); private var ra = ByteArray(0); private var rb = ByteArray(0)
    /** ภาพจากตัวถอด → ภาพดิบที่เก็บไว้ · ใหญ่กว่า 1920 ย่อโดยเฉลี่ยจุดข้างเคียง ไม่ให้เป็นรอยหยัก */
    private fun hold(p: Image): Raw {
        if (p.format != ImageFormat.YUV_420_888) throw java.io.IOException("format ${p.format}")
        val r = p.cropRect; val sw = r.width(); val sh = r.height(); val k = min(1f, 1920f / max(sw, sh)); val w = max(2, (sw * k).toInt()) and -2; val h = max(2, (sh * k).toInt()) and -2; val cw = w / 2; val ch = h / 2
        val wide = (w + 15) / 16 * 16; val tall = (w * h + cw * ch * 2 + wide - 1) / wide
        val box = synchronized(lock) { val q = pool.indexOfFirst { it.width == wide && it.height == tall }; if (q >= 0) pool.removeAt(q) else null } ?: Bitmap.createBitmap(wide, tall, Bitmap.Config.ALPHA_8)
        if (pack.size != box.byteCount) pack = ByteArray(box.byteCount)
        plane(p.planes[0], r.left, r.top, sw, sh, w, h, 0); plane(p.planes[1], r.left / 2, r.top / 2, (sw + 1) / 2, (sh + 1) / 2, cw, ch, w * h); plane(p.planes[2], r.left / 2, r.top / 2, (sw + 1) / 2, (sh + 1) / 2, cw, ch, w * h + cw * ch)
        box.copyPixelsFromBuffer(ByteBuffer.wrap(pack)); if (tone == null) tone = mix(null); return Raw(w, h, box)
    }
    private fun plane(q: Image.Plane, left: Int, top: Int, sw: Int, sh: Int, w: Int, h: Int, base: Int) {
        val b = q.buffer.duplicate(); val ps = q.pixelStride; val rs = q.rowStride; val n = (sw - 1) * ps + 1; if (ra.size < n) { ra = ByteArray(n); rb = ByteArray(n) }
        fun line(y: Int, to: ByteArray, off: Int, len: Int) { b.position((top + y) * rs + left * ps); b.get(to, off, min(len, b.remaining())) }
        val same = sw - w in 0..1 && sh - h in 0..1; val dst = pack
        for (j in 0 until h) { val at = base + j * w
            if (same) { if (ps == 1) line(j, dst, at, w) else { line(j, ra, 0, n); var x = 0; for (i in 0 until w) { dst[at + i] = ra[x]; x += ps } } }
            else { val y = (j.toLong() * sh / h).toInt(); line(y, ra, 0, n); line(min(y + 1, sh - 1), rb, 0, n)
                for (i in 0 until w) { val x = (i.toLong() * sw / w).toInt(); val o = x * ps; val e = min(x + 1, sw - 1) * ps
                    dst[at + i] = ((ra[o].toInt() and 255) + (ra[e].toInt() and 255) + (rb[o].toInt() and 255) + (rb[e].toInt() and 255) + 2 shr 2).toByte() } } }
    }
    init { th.start(); painter.start() }   // เริ่มเมื่อทุกค่าพร้อมแล้ว
}
