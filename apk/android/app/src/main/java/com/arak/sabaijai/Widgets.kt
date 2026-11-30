// Sabaijai — ชุดสี (สว่าง/มืด), ฟอนต์, ภาษา (ไทย/English) และชิ้นส่วนหน้าตาที่วาดเอง (มาจาก PhoneMic v2.4)
package com.arak.sabaijai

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

/** ไอคอนลำโพง + ลบ/บวก (ปุ่มเบาลง/ดังขึ้น) — วาดเอง สีเดียวกับปุ่มอื่น ไม่ใช่อีโมจิสี */
class VolIcon(ctx: Context, private val up: Boolean) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density; val cx = width / 2f - 4 * d; val cy = height / 2f
        p.color = Ui.ink; p.style = Paint.Style.FILL
        val path = Path()
        path.moveTo(cx - 8 * d, cy - 3.5f * d); path.lineTo(cx - 4 * d, cy - 3.5f * d); path.lineTo(cx + 1 * d, cy - 8 * d)
        path.lineTo(cx + 1 * d, cy + 8 * d); path.lineTo(cx - 4 * d, cy + 3.5f * d); path.lineTo(cx - 8 * d, cy + 3.5f * d); path.close()
        c.drawPath(path, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.2f * d; p.strokeCap = Paint.Cap.ROUND
        val x = cx + 9 * d
        c.drawLine(x - 4 * d, cy, x + 4 * d, cy, p)
        if (up) c.drawLine(x, cy - 4 * d, x, cy + 4 * d, p)
    }
}
