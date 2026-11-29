// PhoneMic — ชิ้นส่วนหน้าตาวาดเอง: ปุ่มไมค์วงกลม, แถบเสียงแบบแท่ง
package com.arak.sabaijaimic

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.min
import kotlin.math.sqrt

object Ui {
    val bg = Color.rgb(243, 245, 249); val card = Color.WHITE; val line = Color.rgb(228, 231, 238)
    val ink = Color.rgb(17, 24, 39); val soft = Color.rgb(107, 114, 128); val faint = Color.rgb(156, 163, 175)
    val green = Color.rgb(22, 163, 74); val greenDark = Color.rgb(21, 128, 61); val greenSoft = Color.rgb(220, 252, 231)
    val blue = Color.rgb(37, 99, 235); val blueSoft = Color.rgb(219, 234, 254)
    val amber = Color.rgb(180, 83, 9); val amberSoft = Color.rgb(254, 243, 199)
    val red = Color.rgb(220, 38, 38); val redSoft = Color.rgb(254, 226, 226); val gray = Color.rgb(241, 243, 247)
}

/** ปุ่มไมค์วงกลมใหญ่ (สี: เขียว = แตะเพื่อเปิด, แดง = กำลังส่ง/แตะเพื่อหยุด, ส้ม = พัก/ปิดเสียง, เทา = ใช้ไม่ได้) */
class MicButton(ctx: Context) : View(ctx) {
    var fill = Ui.green; set(v) { field = v; invalidate() }
    var level = 0f; set(v) { field = v; invalidate() }
    var glow = false; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat(); val cx = width / 2f; val cy = height / 2f
        val r = s / 2f * 0.80f
        if (glow) { p.color = fill; p.alpha = 40; c.drawCircle(cx, cy, r * (1.05f + 0.20f * sqrt(level.coerceIn(0f, 1f))), p); p.alpha = 255 }
        p.style = Paint.Style.FILL; p.color = fill; c.drawCircle(cx, cy, r, p)
        // ไมค์สีขาว
        val u = r / 16f
        p.color = Color.WHITE
        c.drawRoundRect(RectF(cx - 3.2f * u, cy - 8.5f * u, cx + 3.2f * u, cy + 2.5f * u), 3.2f * u, 3.2f * u, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.6f * u; p.strokeCap = Paint.Cap.ROUND
        c.drawArc(RectF(cx - 6f * u, cy - 4f * u, cx + 6f * u, cy + 6f * u), 0f, 180f, false, p)
        c.drawLine(cx, cy + 6f * u, cx, cy + 9.5f * u, p)
        c.drawLine(cx - 3.5f * u, cy + 9.5f * u, cx + 3.5f * u, cy + 9.5f * u, p)
        p.style = Paint.Style.FILL
    }
}

/** แถบเสียงแบบแท่งเลื่อน (ประวัติ ~2 วิ) */
class MeterView(ctx: Context) : View(ctx) {
    private val hist = FloatArray(40); private var pos = 0
    var active = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    fun push(v: Float) { hist[pos] = v.coerceIn(0f, 1f); pos = (pos + 1) % hist.size; invalidate() }
    override fun onDraw(c: Canvas) {
        val n = hist.size; val gap = width * 0.012f; val w = (width - gap * (n - 1)) / n
        for (i in 0 until n) {
            val v = hist[(pos + i) % n]
            var h = maxOf(w, sqrt(v) * height * 1.1f); if (h > height) h = height.toFloat()
            val x = i * (w + gap); val y = (height - h) / 2f
            p.color = if (active) Ui.green else Color.rgb(214, 218, 226)
            p.alpha = if (active) (90 + (165 * minOf(1f, v * 2 + 0.2f))).toInt() else 255
            c.drawRoundRect(RectF(x, y, x + w, y + h), w / 2, w / 2, p)
        }
    }
}
