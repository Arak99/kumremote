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
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.min

/** ภาษาของข้อความ: t("ไทย", "English") */
object L {
    @Volatile var en = false
    /** ข้อความที่แสดง → ข้อความเดียวกันอีกภาษา ใช้จองที่ให้เท่ากัน เปลี่ยนภาษาแล้วไม่มีอะไรขยับ */
    private data class Words(val th: String, val english: String)
    private val twins = object : LinkedHashMap<String, Words>(64, .75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Words>?) = size > 300
    }
    fun t(th: String, en: String): String {
        val s = if (this.en) en else th
        if (th != en) synchronized(twins) {
            if (twins[s]?.th != th || twins[s]?.english != en) twins[s] = Words(th, en)
        }
        return s
    }
    // Service messages can predate a language change.
    fun current(s: String): String = synchronized(twins) {
        twins[s]?.let { if (en) it.english else it.th } ?: s
    }
    fun twin(s: String): String? = synchronized(twins) {
        twins[s]?.let { if (s == it.th) it.english else it.th }
    }
    fun load(ctx: Context) { en = Store(ctx).lang == "en" }
}

/** สีทั้งแอป — เรียก Ui.apply() ก่อนสร้างหน้าจอ */
object Ui {
    var dark = false; private set
    var bg = 0; var card = 0; var line = 0; var ink = 0; var sub = 0; var soft = 0; var segOn = 0
    var accent = 0; var accentSoft = 0
    var off = 0; var pick = 0; var pickInk = 0; var pickTrack = 0   // สวิตช์ตอนปิด · แผ่นเลือกภาษา ตัวหนังสือบนแผ่น และราง
    // การ์ดสถานะสีเขียวเข้ม (เหมือนกันทั้งสองโหมด)
    val strip = 0xff07262a.toInt()
    val hero = Color.rgb(12, 59, 64)
    val live = Color.rgb(52, 211, 153); val liveInk = Color.rgb(6, 48, 42)
    val pause = Color.rgb(251, 191, 36); val pauseInk = Color.rgb(74, 42, 2); val pauseTitle = Color.rgb(253, 230, 138)
    val idle = Color.rgb(159, 196, 200)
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

class LineIcon(ctx: Context, var symbol: String, var ink: Int = Ui.sub) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1.9f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    override fun onDraw(c: Canvas) {
        val size = min(min(width, height).toFloat(), 22 * resources.displayMetrics.density)
        c.save()
        c.translate((width - size) / 2, (height - size) / 2)
        c.scale(size / 24, size / 24)
        p.color = ink; p.style = Paint.Style.STROKE
        when (symbol) {
            "right" -> c.drawPath(Path().apply { moveTo(9.5f, 5f); lineTo(16.5f, 12f); lineTo(9.5f, 19f) }, p)
            "reset" -> {
                c.drawArc(4f, 4f, 20f, 20f, 212f, 288f, false, p)
                c.drawPath(Path().apply { moveTo(4f, 3f); lineTo(4f, 9f); lineTo(10f, 9f) }, p)
            }
            "stop" -> {
                p.style = Paint.Style.FILL
                c.drawRoundRect(4f, 4f, 20f, 20f, 3f, 3f, p)
            }
            else -> {
                c.drawRoundRect(9f, 2f, 15f, 14f, 3f, 3f, p)
                c.drawArc(5f, 4f, 19f, 18f, 0f, 180f, false, p)
                c.drawLine(12f, 18f, 12f, 22f, p)
                c.drawLine(9f, 22f, 15f, 22f, p)
                if (symbol == "off") c.drawLine(3f, 3f, 21f, 21f, p)
            }
        }
        c.restore()
    }
}

/** The icon and label share one touch target. The button itself never changes size. */
class MicButton(ctx: Context, private val mute: Boolean, click: () -> Unit) : LinearLayout(ctx) {
    private val d = resources.displayMetrics.density
    private fun dp(n: Int) = (n * d + .5f).toInt()
    private val icon = LineIcon(ctx, "mic")
    private val label = Say(ctx).apply {
        mid = true; gravity = Gravity.CENTER; typeface = Ui.font(ctx, 600)
        fit(if (mute) 14 else 16)
    }
    private var last = -1
    init {
        orientation = if (mute) VERTICAL else HORIZONTAL
        gravity = Gravity.CENTER; isBaselineAligned = false; isFocusable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        setPadding(dp(6), 0, dp(6), 0)
        addView(icon, LayoutParams(dp(22), dp(22)))
        addView(label, LayoutParams(if (mute) -1 else -2, dp(if (mute) 30 else 48)).apply {
            if (!mute) leftMargin = dp(8)
        })
        setOnClickListener { click() }
        render(false, false)
    }
    // Keep the icon anchored when the action or language changes.
    private val actionWidth = listOf("เริ่มส่งเสียง", "หยุดส่งเสียง", "Start", "Stop")
        .maxOf { kotlin.math.ceil(label.paint.measureText(it)).toInt() }
    override fun onMeasure(w: Int, h: Int) {
        if (!mute) {
            val available = MeasureSpec.getSize(w) - paddingLeft - paddingRight - dp(22) - dp(8)
            label.layoutParams.width = min(actionWidth, available.coerceAtLeast(1))
        }
        super.onMeasure(w, h)
    }
    // กล่องกว้างเท่าเดิมทุกคำ แต่วาดไอคอนชิดคำ ให้ไอคอนกับคำอยู่กลางปุ่มพอดี
    override fun drawChild(canvas: Canvas, child: View, time: Long): Boolean {
        if (mute || child !== icon) return super.drawChild(canvas, child, time)
        val slack = (label.width - label.paint.measureText(label.text.toString())).coerceAtLeast(0f)
        val n = canvas.save(); canvas.translate(slack / 2, 0f)
        return super.drawChild(canvas, child, time).also { canvas.restoreToCount(n) }
    }
    override fun getAccessibilityClassName() = "android.widget.Button"
    fun render(running: Boolean, muted: Boolean) {
        val state = if (!running) 0 else if (mute && muted) 2 else 1
        if (last == state) return
        last = state
        val ink = when {
            mute && state != 2 -> Color.WHITE
            !mute && running -> Ui.live
            else -> 0xff062428.toInt()
        }
        isEnabled = !mute || running
        alpha = if (isEnabled) 1f else .5f
        background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 14 * d
            when {
                state == 2 -> setColor(Ui.pause)
                mute -> { setColor(0xff125158.toInt()); setStroke(dp(1), 0xff277680.toInt()) }
                running -> { setColor(Ui.strip); setStroke(dp(2), Ui.live) }
                else -> setColor(Ui.live)
            }
        }
        icon.symbol = when {
            mute && state != 2 -> "off"
            !mute && running -> "stop"
            else -> "mic"
        }
        icon.ink = ink; icon.invalidate()
        label.setTextColor(ink)
        label.text = when {
            state == 2 -> L.t("เปิดเสียง", "Unmute")
            mute -> L.t("ปิดเสียง", "Mute")
            running -> L.t("หยุดส่งเสียง", "Stop")
            else -> L.t("เริ่มส่งเสียง", "Start")
        }
        contentDescription = label.text
    }
}

/** แถบเสียง (ประวัติ ~2.4 วิ เลื่อนจากขวาไปซ้าย) — v2.1: มีเสียง = แท่งสูงสีสด, เงียบ = จุดเล็กจางๆ ต่างกันชัด */
class MeterView(ctx: Context) : View(ctx) {
    private val hist = FloatArray(40); private var pos = 0
    var color = Ui.live
    var active = false
        set(value) { if (!value && field) hist.fill(0f); field = value }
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
    private var preferred = 0
    private var minimum = 0
    fun fit(sp: Int, lines: Int = 1, minSp: Int = 11) {
        preferred = sp; minimum = minSp; maxLines = lines
        includeFontPadding = false; mid = lines == 1
        setLineSpacing(0f, 1f)
        breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp.toFloat())
    }

    override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) {
        super.onTextChanged(text, start, before, count)
        // TextView can skip measuring when both dimensions are fixed.
        if (preferred > 0) requestLayout()
    }

    // Measure at the requested scale first. The two-line strip also has a hard height limit.
    private fun fitInside(w: Int, h: Int) {
        val room = MeasureSpec.getSize(w) - paddingLeft - paddingRight
        if (room < 1 || MeasureSpec.getMode(w) == MeasureSpec.UNSPECIFIED) return
        val limit = if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE
                    else MeasureSpec.getSize(h) - paddingTop - paddingBottom
        val probe = android.text.TextPaint(paint)
        val s = text.toString()
        val other = if (MeasureSpec.getMode(w) != MeasureSpec.EXACTLY) L.twin(s) else null
        fun fits(): Boolean {
            if (maxLines == 1) return probe.fontMetricsInt.run { descent - ascent <= limit } &&
                probe.measureText(s) <= room && (other == null || probe.measureText(other) <= room)
            val layout = StaticLayout.Builder.obtain(s, 0, s.length, probe, room).setIncludePad(false)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).build()
            return layout.lineCount <= maxLines && layout.height <= limit
        }
        val metrics = resources.displayMetrics
        val floor = if (tag == "description")
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, minimum.toFloat(), metrics).coerceAtMost(15 * metrics.density)
        else minimum * metrics.density
        probe.textScaleX = 1f
        probe.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, preferred.toFloat(), metrics)
        while (!fits() && probe.textSize > floor) probe.textSize = maxOf(floor, probe.textSize - .5f)
        if (!fits()) {
            if (maxLines == 1) probe.textScaleX = min(1f, (room - 1f).coerceAtLeast(1f) / maxOf(1f, probe.measureText(s), other?.let { probe.measureText(it) } ?: 0f))
            else while (!fits() && probe.textScaleX > .25f) probe.textScaleX *= .95f
        }
        if (textScaleX != probe.textScaleX) textScaleX = probe.textScaleX
        if (textSize != probe.textSize) setTextSize(TypedValue.COMPLEX_UNIT_PX, probe.textSize)
    }
    override fun onMeasure(w: Int, h: Int) {
        if (preferred > 0) fitInside(w, h)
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
class LangPill(ctx: Context, title: TextView, private val change: (String) -> Unit) : LinearLayout(ctx) {
    companion object { private var from = -1f }   // ตำแหน่งแผ่นก่อนเปลี่ยนภาษา (หน้าจอสร้างใหม่แล้วเลื่อนต่อจากเดิม)
    private val d = resources.displayMetrics.density
    private val titleWidth = listOf("ภาษา", "Language").maxOf { title.paint.measureText(it) }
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
        val room = if (MeasureSpec.getMode(w) == MeasureSpec.UNSPECIFIED) Float.MAX_VALUE else MeasureSpec.getSize(w) - titleWidth - 12 * d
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
