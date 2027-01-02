// Sabaijai v3.6 — เสียงทุ้มหรือแหลม: วัดระดับเสียง (Hz) จากเสียงพูดตรงๆ ในมือถือ ไม่ต้องให้ใครอัดเสียงไว้ก่อน
// ผู้ชายผู้ใหญ่ ~85–155 · ผู้หญิง ~165–255 · เด็ก ~230–400 → ต่ำกว่า LOW ไม่ใช่เด็กเล็กแน่นอน
// วัดกับเสียงคนจริง 16 คน (ชาย 8 หญิง 8) 29/12/2026 พูด 1.6 วิ: ชาย ~96% ต่ำกว่าเกณฑ์ แม้เสียงรถดังเท่าเสียงพูด · เสียงแหลมแบบเด็ก (เสียงหญิงเร่งให้แหลมขึ้น 1.35 เท่า) 0%
// ยังไม่เคยวัดกับเสียงเด็กจริง
package com.arak.sabaijai

object Pitch {
    const val LOW = 180f
    /** คุยกันอยู่แล้วและเพิ่งรู้ว่าเป็นเสียงผู้ใหญ่ → ยอมให้สูงขึ้นได้นิด (พูดตื่นเต้น พูดแข่งเสียงรถ) */
    const val LOW_SOFT = 200f
    private const val W = 400; private const val M = 100; private const val HOP = 160; private const val THR = 0.3   // ที่ 8 kHz: หน้าต่าง 50 มิลลิวินาที เลื่อนทีละ 20
    // กรองเหลือ 150–1000 Hz (ตัดเสียงเครื่องรถ/แอร์) Butterworth อันดับ 4 ที่ 8 kHz
    private val SOS = arrayOf(
        doubleArrayOf(0.005925858509277193, 0.011851717018554387, 0.005925858509277193, -1.1005981145264563, 0.35081278538838706),
        doubleArrayOf(1.0, 2.0, 1.0, -1.196151908356285, 0.6620770867450028),
        doubleArrayOf(1.0, -2.0, 1.0, -1.7555236366748068, 0.7761699587764924),
        doubleArrayOf(1.0, -2.0, 1.0, -1.9177088882051445, 0.9317999102715666)
    )
    /** ค่ากลางของระดับเสียง (Hz) · 0 = บอกไม่ได้ (เสียงน้อยไป/รบกวนมาก) */
    fun of(pcm: ShortArray): Float {
        val x = DoubleArray(pcm.size / 2) { (pcm[it * 2] + pcm[it * 2 + 1]) / 65536.0 }
        for (c in SOS) { var a = 0.0; var b = 0.0; for (i in x.indices) { val v = x[i]; val y = c[0] * v + a; a = c[1] * v - c[3] * y + b; b = c[2] * v - c[4] * y; x[i] = y } }
        val n = (x.size - W - M) / HOP; if (n < 4) return 0f
        val r = DoubleArray(n) { i -> var s = 0.0; for (k in i * HOP until i * HOP + W + M) s += x[k] * x[k]; Math.sqrt(s / (W + M)) }
        val th = maxOf(r.sorted()[n * 9 / 10] * 0.35, 1e-4); val out = ArrayList<Float>(); val c = DoubleArray(M + 1)
        for (i in 0 until n) { if (r[i] < th) continue
            val o = i * HOP; var cs = 0.0; c[0] = 1.0
            for (l in 1..M) { var d = 0.0; for (k in o until o + W) { val z = x[k] - x[k + l]; d += z * z }; cs += d; c[l] = d * l / maxOf(cs, 1e-12) }
            var l = 17
            while (l < M) { if (c[l] < THR) { while (l + 1 < M && c[l + 1] < c[l]) l++; out.add(8000f / l); break }; l++ }
        }
        if (out.size < 5) return 0f; out.sort(); return if (out.size % 2 == 1) out[out.size / 2] else (out[out.size / 2 - 1] + out[out.size / 2]) / 2
    }
}
