// Sabaijai — ชุดสี (v2.54 ธีมซากุระ), ฟอนต์, ภาษา (ไทย/English) และชิ้นส่วนหน้าตาที่วาดเอง (มาจาก PhoneMic v2.4)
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

/** สีทั้งแอป — v2.54 ธีมซากุระอย่างเดียว (พื้นปราสาทซากุระ + การ์ดกระจกใส ชมพู–ม่วง) — เรียก Ui.apply() ก่อนสร้างหน้าจอ */
object Ui {
    var dark = true; private set
    var bg = 0; var card = 0; var line = 0; var ink = 0; var sub = 0; var faint = 0; var soft = 0; var segOn = 0; var segInk = 0
    var accent = 0; var accentSoft = 0; var nav = 0
    val hero = Color.TRANSPARENT
    val live = Color.rgb(255, 111, 181); val liveInk = Color.WHITE
    val pause = Color.rgb(255, 200, 110); val pauseInk = Color.rgb(74, 42, 2); val pauseTitle = Color.rgb(255, 222, 160)
    val idle = Color.rgb(190, 178, 220)
    val err = Color.rgb(255, 120, 140); val errTitle = Color.rgb(255, 205, 214)
    val mint = Color.rgb(94, 240, 176); val mint2 = Color.rgb(34, 185, 138)
    val coral = Color.rgb(255, 154, 168); val coral2 = Color.rgb(255, 79, 109)
    val pink = Color.rgb(255, 143, 200); val violet = Color.rgb(192, 92, 240)
    val danger get() = Color.rgb(255, 107, 129)

    fun isDark(ctx: Context): Boolean = true
    fun apply(ctx: Context) {
        dark = true
        bg = Color.rgb(26, 11, 56); card = Color.argb(118, 40, 16, 72); line = Color.argb(78, 255, 255, 255)
        ink = Color.WHITE; sub = Color.argb(222, 255, 244, 252); faint = Color.argb(170, 240, 226, 255)
        soft = Color.argb(40, 255, 255, 255); segOn = Color.argb(238, 255, 255, 255); segInk = Color.rgb(92, 42, 122)
        accent = Color.rgb(255, 160, 210); accentSoft = Color.argb(70, 255, 143, 200); nav = Color.argb(225, 24, 10, 52)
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
        // v2.54 ซากุระ: วงแสงชมพูรอบปุ่ม + ไส้ไล่สี ชมพูอ่อน → ชมพู → ม่วง
        p.style = Paint.Style.FILL; p.shader = null
        p.color = Color.argb(34, 255, 143, 208); c.drawCircle(cx, cy, r * 1.24f, p)
        p.color = Color.argb(60, 255, 143, 208); c.drawCircle(cx, cy, r * 1.11f, p)
        p.shader = android.graphics.RadialGradient(cx - r * 0.3f, cy - r * 0.4f, r * 1.5f, intArrayOf(Color.rgb(255, 214, 236), Color.rgb(255, 111, 181), Color.rgb(180, 75, 224)), floatArrayOf(0f, 0.5f, 1f), android.graphics.Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, p); p.shader = null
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

/** v2.54 พื้นหลังทั้งแอป: ภาพปราสาทซากุระ (ครอบให้เต็มจอ ไม่ยืด) + ไล่เงาม่วงเข้มด้านล่างให้ตัวหนังสืออ่านง่าย — อยู่กับที่ ไม่เลื่อนตามหน้า */
class SakuraBg(ctx: Context) : android.graphics.drawable.Drawable() {
    private val bmp = android.graphics.BitmapFactory.decodeResource(ctx.resources, R.drawable.sakura_bg)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shade = Paint()
    override fun onBoundsChange(b: android.graphics.Rect) {
        shade.shader = android.graphics.LinearGradient(0f, 0f, 0f, b.height().toFloat(),
            intArrayOf(Color.argb(70, 26, 11, 58), Color.argb(10, 26, 11, 58), Color.argb(120, 26, 11, 58), Color.argb(215, 20, 8, 46), Color.argb(245, 20, 8, 46)),
            floatArrayOf(0f, 0.22f, 0.5f, 0.78f, 1f), android.graphics.Shader.TileMode.CLAMP)
    }
    override fun draw(c: Canvas) {
        val b = bounds; c.drawColor(Ui.bg)
        if (bmp != null) {
            val sc = maxOf(b.width().toFloat() / bmp.width, b.height().toFloat() / bmp.height)
            val w = bmp.width * sc; val h = bmp.height * sc
            val l = (b.width() - w) / 2f; val t = (b.height() - h) * 0.08f
            c.drawBitmap(bmp, null, RectF(l, t, l + w, t + h), p)
        }
        c.drawRect(b, shade)
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.OPAQUE
}
