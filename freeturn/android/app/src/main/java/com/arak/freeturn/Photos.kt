package com.arak.freeturn

import android.graphics.*
import android.media.ExifInterface
import android.os.Build
import java.io.File
import kotlin.math.max

/** เปิดไฟล์ภาพ: ตั้งตรงตามที่กล้องบันทึก · ภาพใหญ่มากย่อด้านยาวเหลือ 4096 จุด (มือถือวาดใหญ่กว่านี้ไม่ได้) */
object Photos {
    fun decode(f: File): Bitmap {
        var limit = 4096
        while (true) {
            try { return load(f, limit).also { it.setHasMipMap(true) } }
            catch (e: OutOfMemoryError) { if (limit <= 1024) throw e; limit /= 2 }
        }
    }

    private fun load(f: File, limit: Int): Bitmap {
        if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.setOnPartialImageListener { true }   // ไฟล์ขาดท้าย: เปิดเท่าที่มี ดีกว่าเปิดไม่ได้
            val w = info.size.width; val h = info.size.height; val k = limit.toFloat() / max(w, h)
            if (k < 1f) d.setTargetSize(max(1, (w * k).toInt()), max(1, (h * k).toInt()))
        }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var n = 1; while (max(o.outWidth, o.outHeight) / n > limit) n *= 2
        val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = n }) ?: throw java.io.IOException("not an image")
        val m = Matrix()
        when (try { ExifInterface(f.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) } catch (e: Exception) { 1 }) {
            2 -> m.setScale(-1f, 1f); 3 -> m.setRotate(180f); 4 -> m.setScale(1f, -1f)
            5 -> { m.setRotate(90f); m.postScale(-1f, 1f) }; 6 -> m.setRotate(90f)
            7 -> { m.setRotate(-90f); m.postScale(-1f, 1f) }; 8 -> m.setRotate(-90f)
            else -> return b
        }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
    }
}
