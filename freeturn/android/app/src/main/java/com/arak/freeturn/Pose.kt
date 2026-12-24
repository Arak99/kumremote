package com.arak.freeturn

import kotlin.math.*

/** ตำแหน่งของภาพบนจอ: จุดกลางภาพ (cx,cy), ขนาด (scale), มุม (rot องศา) — คณิตล้วน ทดสอบได้โดยไม่ต้องมีมือถือ */
class Pose {
    var vw = 0f; var vh = 0f          // ขนาดจอ
    var iw = 0f; var ih = 0f          // ขนาดภาพ
    var cx = 0f; var cy = 0f
    var scale = 1f; var rot = 0f
    var flip = false                  // กลับซ้ายขวา: กรอบอยู่ที่เดิม เนื้อภาพกลับด้าน

    val ready get() = vw > 0 && vh > 0 && iw > 0 && ih > 0
    val fitScale get() = if (ready) min(vw / iw, vh / ih) else 1f
    val isFit get() = ready && abs(cx - vw / 2) < 1f && abs(cy - vh / 2) < 1f &&
        abs(scale / fitScale - 1f) < 0.004f && abs(norm(rot)) < 0.1f

    fun fit() { cx = vw / 2; cy = vh / 2; scale = fitScale; rot = 0f }

    fun pan(dx: Float, dy: Float) { cx += dx; cy += dy; keepInReach() }

    /** สองนิ้วย้ายจาก (a,b) ไป (c,d): จุดบนภาพที่นิ้วแตะไว้ต้องติดนิ้วตลอด */
    fun twoFinger(ax: Float, ay: Float, bx: Float, by: Float, px: Float, py: Float, qx: Float, qy: Float) {
        val m0x = (ax + bx) / 2; val m0y = (ay + by) / 2
        val m1x = (px + qx) / 2; val m1y = (py + qy) / 2
        val v0x = bx - ax; val v0y = by - ay
        val v1x = qx - px; val v1y = qy - py
        val l0 = hypot(v0x, v0y); val l1 = hypot(v1x, v1y)
        if (l0 < 1f || l1 < 1f) { pan(m1x - m0x, m1y - m0y); return }
        val want = scale * l1 / l0
        val ns = want.coerceIn(fitScale * MIN, max(fitScale * MAX, MAX_PX))
        val k = ns / scale
        val da = atan2(v0x * v1y - v0y * v1x, v0x * v1x + v0y * v1y)
        val c = cos(da) * k; val s = sin(da) * k
        val rx = cx - m0x; val ry = cy - m0y
        cx = m1x + rx * c - ry * s
        cy = m1y + rx * s + ry * c
        scale = ns
        rot = norm(rot + Math.toDegrees(da.toDouble()).toFloat())
        keepInReach()
    }

    /** กันภาพหลุดหายไปนอกจอ: ขอบภาพต้องไม่ห่างจากกลางจอเกิน 40% ของด้านสั้น */
    private fun keepInReach() {
        if (!ready) return
        val r = Math.toRadians(rot.toDouble()); val c = cos(r).toFloat(); val s = sin(r).toFloat()
        val dx = vw / 2 - cx; val dy = vh / 2 - cy
        val lx = (dx * c + dy * s).coerceIn(-iw * scale / 2, iw * scale / 2)
        val ly = (-dx * s + dy * c).coerceIn(-ih * scale / 2, ih * scale / 2)
        val nx = cx + lx * c - ly * s; val ny = cy + lx * s + ly * c
        val ex = nx - vw / 2; val ey = ny - vh / 2
        val d = hypot(ex, ey); val lim = min(vw, vh) * 0.4f
        if (d > lim) { cx -= ex * (1 - lim / d); cy -= ey * (1 - lim / d) }
    }

    /** จอเปลี่ยนขนาด/พลิกแนวนอน: ภาพยังอยู่ท่าเดิมเทียบกับกลางจอ */
    fun resize(w: Float, h: Float) {
        if (w == vw && h == vh) return
        val wasFit = isFit; val had = ready
        val ox = cx - vw / 2; val oy = cy - vh / 2
        vw = w; vh = h
        if (!had || wasFit) { if (ready) fit() } else { cx = w / 2 + ox; cy = h / 2 + oy; keepInReach() }
    }

    fun save(): String = (if (flip) "M" else "") + if (!ready || isFit) "" else {
        val m = min(vw, vh)
        listOf((cx - vw / 2) / m, (cy - vh / 2) / m, scale * max(iw, ih) / m, rot).joinToString(",")
    }

    fun restore(s: String) {
        flip = s.startsWith("M")
        val p = s.removePrefix("M").split(",").mapNotNull { it.toFloatOrNull() }.filter { it.isFinite() }
        fit()
        if (p.size != 4 || p[2] <= 0f) return
        val m = min(vw, vh)
        cx = vw / 2 + p[0] * m; cy = vh / 2 + p[1] * m
        scale = (p[2] * m / max(iw, ih)).coerceIn(fitScale * MIN, max(fitScale * MAX, MAX_PX)); rot = norm(p[3])
        keepInReach()
    }

    /** จุดบนจอ → จุดบนภาพ (พิกเซล) หรือ null ถ้าอยู่นอกภาพ */
    fun toImage(x: Float, y: Float): Pair<Int, Int>? {
        if (!ready) return null
        val r = Math.toRadians(rot.toDouble()); val c = cos(r).toFloat(); val s = sin(r).toFloat(); val dx = x - cx; val dy = y - cy
        val lx = (dx * c + dy * s) / scale * (if (flip) -1 else 1) + iw / 2; val ly = (-dx * s + dy * c) / scale + ih / 2
        return if (lx < 0 || ly < 0 || lx >= iw || ly >= ih) null else lx.toInt() to ly.toInt()
    }

    companion object {
        const val MIN = 0.1f; const val MAX = 30f; const val MAX_PX = 12f
        fun norm(d: Float): Float { var x = d % 360f; if (x > 180f) x -= 360f; if (x <= -180f) x += 360f; return x }
    }
}
