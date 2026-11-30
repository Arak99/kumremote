// PhoneMic v2.0 — ชุดสี (สว่าง/มืด), ฟอนต์, ภาษา (ไทย/English) และชิ้นส่วนหน้าตาที่วาดเอง
package com.arak.sabaijaimic

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.min
import kotlin.math.sqrt

/** ภาษาของข้อความ: t("ไทย", "English") */
object L {
    @Volatile var en = false
    fun t(th: String, en: String) = if (this.en) en else th
    fun load(ctx: Context) { en = Store(ctx).lang == "en" }
}

/** สีทั้งแอป — เรียก Ui.apply() ก่อนสร้างหน้าจอ */
object Ui {
    var dark = false; private set
    var bg = 0; var card = 0; var line = 0; var ink = 0; var sub = 0; var faint = 0; var soft = 0; var segOn = 0
    var accent = 0; var accentSoft = 0
    // การ์ดสถานะสีเขียวเข้ม (เหมือนกันทั้งสองโหมด)
    val hero = Color.rgb(12, 59, 64)
    val live = Color.rgb(52, 211, 153); val liveInk = Color.rgb(6, 48, 42)
    val pause = Color.rgb(251, 191, 36); val pauseInk = Color.rgb(74, 42, 2); val pauseTitle = Color.rgb(253, 230, 138)
    val idle = Color.rgb(148, 163, 184)
    val err = Color.rgb(248, 113, 113); val errTitle = Color.rgb(254, 202, 202)
    val danger get() = if (dark) Color.rgb(248, 113, 113) else Color.rgb(220, 38, 38)

    fun isDark(ctx: Context): Boolean = when (Store(ctx).theme) {
        "dark" -> true; "light" -> false
        else -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }
    fun apply(ctx: Context) {
        dark = isDark(ctx)
        if (dark) {
            bg = Color.rgb(11, 15, 20); card = Color.rgb(19, 26, 34); line = Color.rgb(35, 45, 58); ink = Color.rgb(232, 237, 243)
            sub = Color.rgb(166, 176, 189); faint = Color.rgb(124, 135, 150); soft = Color.rgb(27, 36, 48); segOn = Color.rgb(42, 52, 65)
            accent = Color.rgb(52, 211, 153); accentSoft = Color.argb(36, 16, 185, 129)
        } else {
            bg = Color.rgb(244, 246, 248); card = Color.WHITE; line = Color.rgb(228, 232, 236); ink = Color.rgb(15, 23, 42)
            sub = Color.rgb(91, 100, 114); faint = Color.rgb(107, 116, 128); soft = Color.rgb(238, 241, 244); segOn = Color.WHITE
            accent = Color.rgb(15, 159, 110); accentSoft = Color.rgb(231, 248, 240)
        }
    }
    fun withAlpha(c: Int, a: Int) = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

    // ฟอนต์ IBM Plex Sans Thai (ฝังในแอป อยู่ใน assets/fonts — สัญญาอนุญาต OFL)
    private var fr: Typeface? = null; private var fm: Typeface? = null; private var fb: Typeface? = null
    fun font(ctx: Context, weight: Int = 400): Typeface {
        if (fr == null) try {
            fr = Typeface.createFromAsset(ctx.assets, "fonts/plexthai_regular.ttf")
            fm = Typeface.createFromAsset(ctx.assets, "fonts/plexthai_medium.ttf")
            fb = Typeface.createFromAsset(ctx.assets, "fonts/plexthai_semibold.ttf")
        } catch (_: Exception) {}
        return (when { weight >= 600 -> fb; weight >= 500 -> fm; else -> fr }) ?: Typeface.DEFAULT
    }
}

/** ปุ่มไมค์วงกลม: ไส้สี + ไอคอนไมค์ + วงแสงกระพือตอนส่งเสียง */
class MicButton(ctx: Context) : View(ctx) {
    var fill = Ui.live; set(v) { field = v; invalidate() }
    var iconColor = Ui.liveInk; set(v) { field = v; invalidate() }
    var level = 0f; set(v) { field = v; invalidate() }
    var glow = false; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var phase = 0f
    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat(); val cx = width / 2f; val cy = height / 2f
        val r = s / 2f * 0.78f
        if (glow) {
            phase = (phase + 0.025f) % 1f
            val lv = sqrt(level.coerceIn(0f, 1f))
            p.style = Paint.Style.FILL; p.color = fill
            p.alpha = (70 * (1 - phase)).toInt(); c.drawCircle(cx, cy, r * (1f + 0.26f * phase), p)
            p.alpha = (50 + 60 * lv).toInt(); c.drawCircle(cx, cy, r * (1.02f + 0.10f * lv), p)
            p.alpha = 255; postInvalidateOnAnimation()
        }
        p.style = Paint.Style.FILL; p.color = fill; c.drawCircle(cx, cy, r, p)
        val u = r / 15f
        p.color = iconColor
        c.drawRoundRect(RectF(cx - 2.9f * u, cy - 8f * u, cx + 2.9f * u, cy + 2.2f * u), 2.9f * u, 2.9f * u, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * u; p.strokeCap = Paint.Cap.ROUND
        c.drawArc(RectF(cx - 6f * u, cy - 4.2f * u, cx + 6f * u, cy + 6f * u), 0f, 180f, false, p)
        c.drawLine(cx, cy + 6f * u, cx, cy + 9f * u, p)
        p.style = Paint.Style.FILL
    }
}

/** แถบเสียง (ประวัติ ~2.4 วิ เลื่อนจากขวาไปซ้าย) — v2.1: มีเสียง = แท่งสูงสีสด, เงียบ = จุดเล็กจางๆ ต่างกันชัด */
class MeterView(ctx: Context) : View(ctx) {
    private val hist = FloatArray(40); private var pos = 0
    var color = Ui.live
    var active = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    fun push(v: Float) { hist[pos] = v.coerceIn(0f, 1f); pos = (pos + 1) % hist.size; invalidate() }
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        val n = hist.size; val w = 4f * d; val gap = (width - w * n) / (n - 1); val minH = 4f * d
        for (i in 0 until n) {
            val v = if (active) hist[(pos + i) % n] else 0f
            val loud = v > 0.12f
            val h = if (loud) maxOf(minH, v * height) else minH
            val x = i * (w + gap); val y = (height - h) / 2f
            p.color = color; p.alpha = if (!active) 55 else if (loud) (150 + 105 * minOf(1f, v * 1.4f)).toInt() else 70
            c.drawRoundRect(RectF(x, y, x + w, y + h), w / 2, w / 2, p)
        }
    }
}

/** สวิตช์เปิด/ปิด แบบเดียวกันทั้งแอป */
class ToggleView(ctx: Context) : View(ctx) {
    var checked = false; set(v) { field = v; invalidate(); contentDescription = desc + if (v) " ON" else " OFF" }
    var desc = ""
    var onChange: ((Boolean) -> Unit)? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    init { isClickable = true; isFocusable = true; setOnClickListener { checked = !checked; onChange?.invoke(checked) } }
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        val w = 40 * d; val h = 24 * d; val x = width - w; val y = (height - h) / 2
        p.color = if (checked) Ui.accent else Ui.line
        c.drawRoundRect(RectF(x, y, x + w, y + h), h / 2, h / 2, p)
        p.color = Color.WHITE
        val r = 9 * d; c.drawCircle(if (checked) x + w - 3 * d - r else x + 3 * d + r, y + h / 2, r, p)
    }
}

/** ไอคอนสลับ สว่าง/มืด (ดวงอาทิตย์ตอนมืด, ดวงจันทร์ตอนสว่าง) */
class ThemeIcon(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density; val cx = width / 2f; val cy = height / 2f
        p.color = Ui.ink; p.style = Paint.Style.STROKE; p.strokeWidth = 1.9f * d; p.strokeCap = Paint.Cap.ROUND
        if (Ui.dark) {
            c.drawCircle(cx, cy, 4 * d, p)
            for (i in 0 until 8) {
                val a = Math.toRadians(i * 45.0); val cs = Math.cos(a).toFloat(); val sn = Math.sin(a).toFloat()
                c.drawLine(cx + cs * 7 * d, cy + sn * 7 * d, cx + cs * 9 * d, cy + sn * 9 * d, p)
            }
        } else {
            val path = Path(); val r = 8 * d
            path.addCircle(cx, cy, r, Path.Direction.CW)
            val cut = Path(); cut.addCircle(cx + 4.5f * d, cy - 3.5f * d, r * 0.85f, Path.Direction.CW)
            path.op(cut, Path.Op.DIFFERENCE); c.drawPath(path, p)
        }
    }
}
