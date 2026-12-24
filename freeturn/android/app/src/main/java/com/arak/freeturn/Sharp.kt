package com.arak.freeturn

import android.graphics.*
import android.media.ExifInterface
import java.io.File
import kotlin.math.*

/** ภาพชัดเต็มความละเอียดเฉพาะส่วนที่ซูมดูอยู่ (รูปที่ใหญ่เกิน 4096 จุดถูกย่อไว้เป็นพื้น) เรียกจากเธรดเบื้องหลังเท่านั้น */
class Sharp private constructor(private val dec: BitmapRegionDecoder, private val toBase: Matrix) {
    class Tile(val bmp: Bitmap, val m: Matrix)      // m: จุดบนแผ่น → จุดบนภาพพื้น
    /** ขยายได้ชัดกว่าภาพพื้นกี่เท่า */
    val gain: Float get() { val f = FloatArray(9); toBase.getValues(f); return 1f / hypot(f[0], f[3]) }

    /** need = ส่วนของภาพพื้นที่เห็นบนจอ, zoom = จุดจอต่อจุดภาพพื้น */
    fun tile(need: RectF, zoom: Float): Tile? {
        val inv = Matrix(); if (!toBase.invert(inv)) return null
        val r = RectF(need); inv.mapRect(r); val w = dec.width; val h = dec.height
        val q = Rect(max(0, floor(r.left).toInt()), max(0, floor(r.top).toInt()), min(w, ceil(r.right).toInt()), min(h, ceil(r.bottom).toInt())); if (q.width() < 2 || q.height() < 2) return null
        val per = zoom / gain; var n = 1; while (n * 2 <= 1f / per) n *= 2
        while (q.width().toLong() * q.height() / (n.toLong() * n) > 14_000_000L) n *= 2
        val b = dec.decodeRegion(q, BitmapFactory.Options().apply { inSampleSize = n }) ?: return null
        val m = Matrix(); m.setScale(q.width().toFloat() / b.width, q.height().toFloat() / b.height); m.postTranslate(q.left.toFloat(), q.top.toFloat()); m.postConcat(toBase)
        return Tile(b, m)
    }
    fun close() = dec.recycle()

    companion object {
        private fun turn(o: Int, w: Float, h: Float) = Matrix().apply { when (o) {
            2 -> { setScale(-1f, 1f); postTranslate(w, 0f) }; 3 -> { setRotate(180f); postTranslate(w, h) }; 4 -> { setScale(1f, -1f); postTranslate(0f, h) }
            5 -> { setRotate(90f); postScale(-1f, 1f) }; 6 -> { setRotate(90f); postTranslate(h, 0f) }
            7 -> { setRotate(-90f); postScale(-1f, 1f); postTranslate(h, w) }; 8 -> { setRotate(-90f); postTranslate(0f, w) } } }

        /** null = ภาพพื้นละเอียดพออยู่แล้ว หรือไฟล์ชนิดนี้อ่านเป็นส่วนไม่ได้ */
        @Suppress("DEPRECATION")
        fun open(f: File, base: Bitmap): Sharp? {
            val d = try { BitmapRegionDecoder.newInstance(f.path, false) } catch (e: Throwable) { null } ?: return null
            try {
                if (max(d.width, d.height) > max(base.width, base.height) * 1.05f) {
                    val o = try { ExifInterface(f.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) } catch (e: Exception) { 1 }
                    var n = 1; while (max(d.width, d.height) / n > 400) n *= 2
                    val small = d.decodeRegion(Rect(0, 0, d.width, d.height), BitmapFactory.Options().apply { inSampleSize = n })
                    // บางชนิดตัวอ่านหมุนให้แล้ว บางชนิดไม่หมุน: เทียบกับภาพพื้นจริงแล้วเลือกท่าที่ตรง ถ้าไม่ตรงเลยไม่ใช้
                    if (small != null) for (t in listOf(o, 1).distinct()) { val m = turn(t, d.width.toFloat(), d.height.toFloat()); val side = t in 5..8
                        val ow = if (side) d.height else d.width; val oh = if (side) d.width else d.height
                        if (abs(ow.toFloat() / oh - base.width.toFloat() / base.height) > .02f * ow / oh) continue
                        m.postScale(base.width.toFloat() / ow, base.height.toFloat() / oh); if (differ(small, d.width.toFloat() / small.width, d.height.toFloat() / small.height, m, base).also { android.util.Log.i("FT_SHARP", "turn $t differ $it") } < 14f) return Sharp(d, m) }
                }
            } catch (e: Throwable) { android.util.Log.w("FT_SHARP", e) }
            d.recycle(); return null
        }
        private fun differ(s: Bitmap, kx: Float, ky: Float, m: Matrix, b: Bitmap): Float {
            var h = b; while (max(h.width, h.height) > 192) h = Bitmap.createScaledBitmap(h, max(1, h.width / 2), max(1, h.height / 2), true)   // ย่อทีละครึ่ง ลายถี่ๆ จะได้ไม่เพี้ยน
            val t = Bitmap.createScaledBitmap(h, max(1, b.width * 96 / max(b.width, b.height)), max(1, b.height * 96 / max(b.width, b.height)), true)
            val u = Bitmap.createBitmap(t.width, t.height, Bitmap.Config.ARGB_8888); val q = Matrix(); q.setScale(kx, ky); q.postConcat(m); q.postScale(t.width.toFloat() / b.width, t.height.toFloat() / b.height)
            s.setHasMipMap(true); Canvas(u).drawBitmap(s, q, Paint(Paint.FILTER_BITMAP_FLAG)); var sum = 0L
            for (y in 0 until t.height) for (x in 0 until t.width) { val a = t.getPixel(x, y); val c = u.getPixel(x, y); sum += abs(Color.red(a) - Color.red(c)) + abs(Color.green(a) - Color.green(c)) + abs(Color.blue(a) - Color.blue(c)) }
            return sum / 3f / (t.width * t.height)
        }
    }
}
