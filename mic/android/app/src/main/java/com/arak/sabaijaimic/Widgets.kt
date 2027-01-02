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
import android.text.Layout
import android.text.StaticLayout
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.min
import kotlin.math.sqrt

/** ภาษาของข้อความ: t("ไทย", "English") */
object L {
    @Volatile var en = false
    /** ข้อความที่แสดง → ข้อความเดียวกันอีกภาษา ใช้จองที่ให้เท่ากัน เปลี่ยนภาษาแล้วไม่มีอะไรขยับ */
    private val twins = object : LinkedHashMap<String, String>(64, .75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, String>?) = size > 300 }
    fun t(th: String, en: String): String { val s = if (this.en) en else th; if (th != en) synchronized(twins) { twins[s] = if (this.en) th else en }; return s }
    fun twin(s: String): String? = synchronized(twins) { twins[s] }
    fun load(ctx: Context) { en = Store(ctx).lang == "en" }
}

/** สีทั้งแอป — เรียก Ui.apply() ก่อนสร้างหน้าจอ */
object Ui {
    var dark = false; private set
    var bg = 0; var card = 0; var line = 0; var ink = 0; var sub = 0; var soft = 0; var segOn = 0
    var accent = 0; var accentSoft = 0
    var off = 0; var pick = 0; var pickInk = 0; var pickTrack = 0   // สวิตช์ตอนปิด · แผ่นเลือกภาษา ตัวหนังสือบนแผ่น และราง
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
            sub = Color.rgb(180, 192, 206); soft = Color.rgb(27, 36, 48); segOn = Color.rgb(42, 52, 65)
            accent = Color.rgb(52, 211, 153); accentSoft = Color.argb(36, 16, 185, 129)
            off = Color.rgb(84, 98, 115); pick = accent; pickInk = Color.rgb(6, 48, 42); pickTrack = Color.rgb(25, 59, 55)
        } else {
            bg = Color.rgb(244, 246, 248); card = Color.WHITE; line = Color.rgb(228, 232, 236); ink = Color.rgb(15, 23, 42)
            sub = Color.rgb(64, 81, 98); soft = Color.rgb(238, 241, 244); segOn = Color.WHITE
            accent = Color.rgb(15, 159, 110); accentSoft = Color.rgb(231, 248, 240)
            off = Color.rgb(134, 146, 158); pick = Color.rgb(8, 122, 88); pickInk = Color.WHITE; pickTrack = Color.rgb(211, 231, 225)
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

/** ข้อความที่จองที่เท่ากับภาษาที่ยาวกว่า เปลี่ยนภาษาแล้วแถวและปุ่มรอบข้างอยู่ที่เดิม
 *  mid = บรรทัดเดียว จัดกลางด้วยตัวอักษรที่เห็นจริง (ฟอนต์ไทยเผื่อที่ใต้บรรทัดไว้มาก คำจึงลอยสูงกว่ากลาง) */
@Suppress("AppCompatCustomView")
class Say(ctx: Context) : TextView(ctx) {
    var mid = false
    override fun onMeasure(w: Int, h: Int) {
        super.onMeasure(w, h)
        val exactW = MeasureSpec.getMode(w) == MeasureSpec.EXACTLY; val exactH = MeasureSpec.getMode(h) == MeasureSpec.EXACTLY
        if (exactW && exactH) return
        if (android.os.Build.VERSION.SDK_INT >= 26 && autoSizeTextType != AUTO_SIZE_TEXT_TYPE_NONE) return
        val o = L.twin(text.toString()) ?: return
        val pad = compoundPaddingLeft + compoundPaddingRight
        if (!exactW) {
            var want = kotlin.math.ceil(o.split('\n').maxOf { paint.measureText(it) }).toInt() + pad
            if (MeasureSpec.getMode(w) == MeasureSpec.AT_MOST) want = min(want, MeasureSpec.getSize(w))
            if (want > measuredWidth) super.onMeasure(MeasureSpec.makeMeasureSpec(want, MeasureSpec.EXACTLY), h)
        }
        if (exactH) return
        val n = min(StaticLayout.Builder.obtain(o, 0, o.length, paint, maxOf(1, measuredWidth - pad)).setBreakStrategy(breakStrategy).setHyphenationFrequency(hyphenationFrequency).build().lineCount, maxLines)
        if (n > lineCount) setMeasuredDimension(measuredWidth, measuredHeight + (n - lineCount) * lineHeight)
    }
    override fun onDraw(c: Canvas) {
        if (!mid || lineCount != 1) { super.onDraw(c); return }
        // วางฐานบรรทัดให้ตัวอักษรอยู่กลางช่องพอดี ไม่ขึ้นกับที่ว่างที่ฟอนต์เผื่อไว้ (ค่าเดียวกันทั้งสองภาษา)
        val dy = (paddingTop + height - paddingBottom) / 2f + textSize * .36f - baseline
        c.save(); c.translate(0f, dy); super.onDraw(c); c.restore()
    }
}

/** เลือกภาษาแบบเดียวกับ FreeTurn: สองช่องกว้างเท่ากัน แผ่นสีเลื่อนไปอยู่ใต้ภาษาที่ใช้ ที่แตะสูง 48dp
 *  สองคำวาดบนฐานบรรทัดเดียวกัน · title = ป้ายชื่อในแถวเดียวกัน (เผื่อที่ให้ภาษาที่ยาวกว่า) */
class LangPill(ctx: Context, private val title: TextView, private val change: (String) -> Unit) : LinearLayout(ctx) {
    companion object { private var from = -1f }   // ตำแหน่งแผ่นก่อนเปลี่ยนภาษา (หน้าจอสร้างใหม่แล้วเลื่อนต่อจากเดิม)
    private val d = resources.displayMetrics.density
    private val on = if (L.en) 1 else 0
    private var at = on.toFloat()
    private var words = listOf("ไทย", "English")
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val reg = Ui.font(ctx, 400); private val bold = Ui.font(ctx, 600)
    private val size = min(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16f, resources.displayMetrics), 20 * d)
    init {
        setWillNotDraw(false); isBaselineAligned = false
        for ((k, n) in listOf("ไทย", "English").withIndex()) addView(View(ctx).apply {
            contentDescription = n; isClickable = true; isFocusable = true; isSelected = k == on
            setOnClickListener { if (k != on) { from = on.toFloat(); change(if (k == 0) "th" else "en") } }
        }, LayoutParams(1, (48 * d).toInt()))
    }
    private fun wide(s: String): Float { p.typeface = bold; p.textSize = size; return p.measureText(s) }
    override fun onMeasure(w: Int, h: Int) {
        val name = listOf("ภาษา", "Language").maxOf { title.paint.measureText(it) }
        val room = if (MeasureSpec.getMode(w) == MeasureSpec.UNSPECIFIED) Float.MAX_VALUE else MeasureSpec.getSize(w) - name - 12 * d
        val ways = listOf(Triple("ไทย", "English", 28), Triple("ไทย", "EN", 28), Triple("TH", "EN", 28), Triple("TH", "EN", 22))
        fun one(k: Triple<String, String, Int>) = kotlin.math.ceil(maxOf(wide(k.first), wide(k.second)) + k.third * d)
        val k = ways.firstOrNull { one(it) * 2 <= room } ?: ways.last()
        words = listOf(k.first, k.second)
        for (i in 0..1) getChildAt(i).layoutParams.width = one(k).toInt()
        super.onMeasure(MeasureSpec.makeMeasureSpec(one(k).toInt() * 2, MeasureSpec.EXACTLY), h)
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (from < 0 || from == on.toFloat()) return
        at = from; from = -1f
        android.animation.ValueAnimator.ofFloat(at, on.toFloat()).apply { duration = 200; addUpdateListener { at = it.animatedValue as Float; invalidate() }; start() }
    }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val top = 6 * d; val hh = height - 2 * top; val m = 2 * d; val half = w / 2
        p.clearShadowLayer(); p.color = Ui.pickTrack; c.drawRoundRect(0f, top, w, top + hh, hh / 2, hh / 2, p)
        p.setShadowLayer(3 * d, 0f, d, 0x33000000); p.color = Ui.pick
        c.drawRoundRect(half * at + m, top + m, half * (at + 1) - m, top + hh - m, hh / 2 - m, hh / 2 - m, p)
        p.clearShadowLayer(); p.textSize = size
        val base = height / 2f + size * .376f
        for (i in 0..1) {
            p.typeface = if (i == on) bold else reg; p.color = if ((if (i == 0) 1 - at else at) >= .5f) Ui.pickInk else Ui.ink
            c.drawText(words[i], half * i + (half - p.measureText(words[i])) / 2, base, p)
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
        p.color = if (checked) Ui.accent else Ui.off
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
            // จันทร์เสี้ยวแบบเส้น กรอบ 18×18 กลางไอคอนพอดีเท่าดวงอาทิตย์
            val path = Path(); val r = 8.1f * d; val k = r / 9f
            path.addArc(RectF(cx - r, cy - r, cx + r, cy + r), 0f, 270f)
            val ix = cx + 4.5f * k; val iy = cy - 4.5f * k; val ir = 6.364f * k
            path.arcTo(RectF(ix - ir, iy - ir, ix + ir, iy + ir), 225f, -180f); path.close()
            p.strokeJoin = Paint.Join.ROUND; c.drawPath(path, p)
        }
    }
}
