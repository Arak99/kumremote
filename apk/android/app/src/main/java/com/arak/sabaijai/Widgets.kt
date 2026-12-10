// Sabaijai v2.58 — ชุดสี (โทนเดียว สว่าง/มืด), ฟอนต์, ภาษา (ไทย/English) และชิ้นส่วนหน้าตาที่วาดเอง
package com.arak.sabaijai

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** ภาษาของข้อความ: t("ไทย", "English") */
object L {
    @Volatile var en = false
    fun t(th: String, en: String) = if (this.en) en else th
    fun load(ctx: Context) { en = Store(ctx).lang == "en" }
}

/** สีทั้งแอป — v2.58 โทนเดียว (ม่วงคราม) สว่าง/มืด · เขียว = คอมเปิด · เทา = คอมหลับ · แดง = อันตราย — เรียก Ui.apply() ก่อนสร้างหน้าจอ */
object Ui {
    var dark = true; private set
    var bg = 0; private set; var card = 0; private set; var soft = 0; private set; var line = 0; private set
    var ink = 0; private set; var sub = 0; private set; var faint = 0; private set
    var accent = 0; private set; val accentInk = Color.WHITE; var accentSoft = 0; private set
    var on = 0; private set; var onSoft = 0; private set; var off = 0; private set; var offSoft = 0; private set
    var warn = 0; private set; var warnSoft = 0; private set; var danger = 0; private set; var nav = 0; private set
    var segOn = 0; private set
    // ชื่อเดิม (ไฟล์อื่นยังใช้)
    val online get() = on; val idle get() = off; val err get() = danger; val pause get() = warn
    val line2 get() = line; val chip get() = soft; val errTitle get() = danger

    init { set(true) }
    private fun set(d: Boolean) {
        dark = d
        if (d) {
            bg = Color.rgb(14, 15, 19); card = Color.rgb(23, 24, 29); soft = Color.rgb(31, 32, 38); line = Color.rgb(42, 43, 51)
            ink = Color.rgb(236, 236, 241); sub = Color.rgb(163, 165, 177); faint = Color.rgb(124, 126, 140)
            accent = Color.rgb(139, 124, 246); accentSoft = Color.argb(41, 139, 124, 246)
            on = Color.rgb(52, 211, 153); onSoft = Color.argb(36, 52, 211, 153); off = Color.rgb(156, 163, 175); offSoft = Color.argb(36, 156, 163, 175)
            warn = Color.rgb(251, 191, 36); warnSoft = Color.argb(31, 251, 191, 36); danger = Color.rgb(248, 113, 113); nav = Color.rgb(18, 19, 23)
            segOn = Color.rgb(52, 53, 63)
        } else {
            bg = Color.rgb(243, 243, 246); card = Color.WHITE; soft = Color.rgb(240, 240, 244); line = Color.rgb(227, 227, 233)
            ink = Color.rgb(21, 22, 26); sub = Color.rgb(91, 94, 105); faint = Color.rgb(125, 128, 139)
            accent = Color.rgb(101, 82, 224); accentSoft = Color.rgb(238, 235, 253)
            on = Color.rgb(14, 159, 110); onSoft = Color.rgb(229, 246, 239); off = Color.rgb(107, 114, 128); offSoft = Color.rgb(238, 239, 242)
            warn = Color.rgb(183, 121, 31); warnSoft = Color.rgb(253, 244, 227); danger = Color.rgb(220, 38, 38); nav = Color.WHITE
            segOn = Color.WHITE
        }
    }
    /** หน้าตา: ตามมือถือ / สว่าง / มืด (ตั้งค่า › ทั่วไป › หน้าตา) */
    fun isDark(ctx: Context): Boolean = when (Store(ctx).theme) {
        "dark" -> true; "light" -> false
        else -> (ctx.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }
    fun apply(ctx: Context) { set(isDark(ctx)) }
    fun withAlpha(c: Int, a: Int) = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

    // ฟอนต์ (ฝังในแอป อยู่ใน assets/fonts — สัญญาอนุญาต OFL): Kanit = หัวข้อ/ปุ่ม · IBM Plex Sans Thai = ตัวหนังสือ
    private var fr: Typeface? = null; private var fm: Typeface? = null; private var fb: Typeface? = null
    private fun load(ctx: Context) {
        if (fr != null) return
        try {
            fr = Typeface.createFromAsset(ctx.assets, "fonts/plexthai_regular.ttf")
            fm = Typeface.createFromAsset(ctx.assets, "fonts/kanit_medium.ttf")
            fb = Typeface.createFromAsset(ctx.assets, "fonts/kanit_semibold.ttf")
        } catch (_: Exception) {}
    }
    fun font(ctx: Context, weight: Int = 400): Typeface { load(ctx); return (when { weight >= 600 -> fb; weight >= 500 -> fm; else -> fr }) ?: Typeface.DEFAULT }
}

/** ไอคอนเส้น (วาดจากเส้นแบบ SVG 24×24) — สีเดียว ไม่ใช่อีโมจิสี */
object Icons {
    // "เส้น|ไส้" (ส่วนหลัง | คือรูปที่ระบายทึบ)
    val P = mapOf(
        "home" to "M4 11l8-7 8 7v9h-5v-6H9v6H4z",
        "pc" to "M5 4h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM8 20h8M12 16v4",
        "chip" to "M8 6h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2zM9 2v4M15 2v4M9 18v4M15 18v4M2 9h4M2 15h4M18 9h4M18 15h4",
        "sliders" to "M4 7h10M18 7h2M4 17h4M12 17h8M14 7a2 2 0 1 0 4 0a2 2 0 1 0-4 0M8 17a2 2 0 1 0 4 0a2 2 0 1 0-4 0",
        "sun" to "M8 12a4 4 0 1 0 8 0a4 4 0 1 0-8 0M12 2v3M12 19v3M2 12h3M19 12h3M5 5l2 2M17 17l2 2M5 19l2-2M17 7l2-2",
        "moon" to "M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z",
        "restart" to "M20 12a8 8 0 1 1-2.3-5.6M20 4v5h-5",
        "power" to "M12 3v9M6.3 6.8a8 8 0 1 0 11.4 0",
        "clock" to "M4 13a8 8 0 1 0 16 0a8 8 0 1 0-16 0M12 9v4l2.5 2M9 2h6",
        "x" to "M6 6l12 12M18 6L6 18",
        "camera" to "M4 8h3l2-3h6l2 3h3a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1zM9 13.5a3 3 0 1 0 6 0a3 3 0 1 0-6 0",
        "music" to "M9 18V5l11-2v13M3 18a3 3 0 1 0 6 0a3 3 0 1 0-6 0M14 16a3 3 0 1 0 6 0a3 3 0 1 0-6 0",
        "touchpad" to "M5 4h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM3 15h18M12 15v5",
        "history" to "M3 12a9 9 0 1 0 3-6.7M3 4v5h5M12 8v4l3 2",
        "eye" to "M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12zM9 12a3 3 0 1 0 6 0a3 3 0 1 0-6 0",
        "screenoff" to "M5 4h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM8 20h8M12 16v4M4 3l16 16",
        "show" to "M4 5h16a1 1 0 0 1 1 1v11a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1zM8 21h8|M10 8.5l5 3-5 3z",
        "sparkle" to "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8zM19 16l.7 1.8 1.8.7-1.8.7-.7 1.8-.7-1.8-1.8-.7 1.8-.7z",
        "pencil" to "M4 20h4L19 9l-4-4L4 16zM14 6l4 4",
        "grid" to "M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h6v6h-6z",
        "mic" to "M9 5a3 3 0 0 1 6 0v6a3 3 0 0 1-6 0zM5 11a7 7 0 0 0 14 0M12 18v3",
        "chat" to "M4 5h16v11H9l-5 4z",
        "headset" to "M4 15v-3a8 8 0 0 1 16 0v3M4 15h3v5H4zM17 15h3v5h-3z",
        "car" to "M5 11l2-5h10l2 5M3 11h18v6H3zM6 17v2M18 17v2M7 14h.01M17 14h.01",
        "target" to "M4 12a8 8 0 1 0 16 0a8 8 0 1 0-16 0M9 12a3 3 0 1 0 6 0a3 3 0 1 0-6 0",
        "wave" to "M4 10v4M8 7v10M12 4v16M16 7v10M20 10v4",
        "speaker" to "M4 9h4l5-4v14l-5-4H4zM16.5 9a4 4 0 0 1 0 6",
        "voldown" to "M3 9h4l5-4v14l-5-4H3zM15 12h6",
        "volup" to "M3 9h4l5-4v14l-5-4H3zM15 12h6M18 9v6",
        "globe" to "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0M3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18",
        "help" to "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0M9.5 9a2.5 2.5 0 1 1 3.5 2.3c-.6.3-1 .9-1 1.6V14M12 17h.01",
        "doc" to "M6 3h8l4 4v14H6zM14 3v4h4M9 12h6M9 16h6",
        "download" to "M12 4v11M7 10l5 5 5-5M5 20h14",
        "trash" to "M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13",
        "link" to "M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1",
        "send" to "M4 12l16-8-6 16-2.5-6.5z",
        "chev" to "M9 6l6 6-6 6",
        "prev" to "M6 5v14|M19 5l-10 7 10 7z",
        "next" to "M18 5v14|M5 5l10 7-10 7z",
        "play" to "|M7 4.5l13 7.5-13 7.5z",
        "pause" to "M9 6v12M15 6v12",
        "wifi" to "M2 9a15 15 0 0 1 20 0M5 12.5a10 10 0 0 1 14 0M8.5 16a5 5 0 0 1 7 0M12 19.5h.01",
        "wifioff" to "M2 9a15 15 0 0 1 20 0M5 12.5a10 10 0 0 1 14 0M8.5 16a5 5 0 0 1 7 0M12 19.5h.01M3 3l18 18",
        "check" to "M5 12l5 5L20 7",
        "palette" to "M12 3a9 9 0 1 0 0 18c1.5 0 2-1 2-2s-1-1.5-1-2.5 1-1.5 2-1.5h2a4 4 0 0 0 4-4c0-4.5-4-8-9-8zM7.5 11h.01M10 7.5h.01M15 7.5h.01",
        "user" to "M8 7a4 4 0 1 0 8 0a4 4 0 1 0-8 0M4 21c0-4 4-6 8-6s8 2 8 6",
        "hourglass" to "M6 3h12M6 21h12M7 3c0 5 10 6 10 9s-10 4-10 9M17 3c0 5-10 6-10 9",
        "keyboard" to "M3 6h18v12H3zM7 10h.01M11 10h.01M15 10h.01M7 14h10",
    )
    private val cache = HashMap<String, Pair<Path?, Path?>>()
    fun get(name: String): Pair<Path?, Path?> = cache.getOrPut(name) {
        val s = P[name] ?: P["help"]!!; val parts = s.split("|")
        fun mk(d: String?) = if (d.isNullOrBlank()) null else try { androidx.core.graphics.PathParser.createPathFromPathData(d) } catch (e: Exception) { null }
        mk(parts[0]) to mk(parts.getOrNull(1))
    }
}

/** ไอคอนวาดเอง 1 ตัว (ขนาด = ขนาด view) */
class Ic(ctx: Context, var name: String, color: Int = Ui.ink, private val stroke: Float = 2.2f) : View(ctx) {
    var color = color; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val m = android.graphics.Matrix(); private val tmp = Path()
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat(); if (s <= 0) return
        val k = s / 24f; m.setScale(k, k); m.postTranslate((width - s) / 2f, (height - s) / 2f)
        val (st, fi) = Icons.get(name)
        p.color = color
        if (st != null) { tmp.set(st); tmp.transform(m); p.style = Paint.Style.STROKE; p.strokeWidth = stroke * k; c.drawPath(tmp, p) }
        if (fi != null) { tmp.set(fi); tmp.transform(m); p.style = Paint.Style.FILL; c.drawPath(tmp, p) }
    }
}

/** ปุ่มไมค์กลมทึบ — v2.61 ไอคอนบอกสถานะจริง: ไมค์ = แตะเพื่อพูด · ส่ง = ฟังแบบสั่งสั้นๆ (แตะ = ส่งที่พูด) · X แดง = คุยกับผู้ช่วยอยู่ (แตะ = จบ)
 *  นาฬิกาทราย = กำลังคิด · ลำโพง = ผู้ช่วยกำลังพูด · วงรอบขยับตามเสียง */
class MicButton(ctx: Context) : View(ctx) {
    var mode = "idle"; set(v) { if (field != v) { field = v; invalidate() } }   // idle | send | stop | think | speak
    var live: Boolean get() = mode == "send" || mode == "stop" || mode == "speak"; set(v) { mode = if (v) "stop" else "idle" }
    var busy: Boolean get() = mode == "think"; set(v) { if (v) mode = "think" else if (mode == "think") mode = "idle" }
    var level = 0f; set(v) { field = v; if (live) invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lv = 0f
    init { isClickable = true }
    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat(); val cx = width / 2f; val cy = height / 2f; val d = resources.displayMetrics.density
        val r = s / 2f - 9 * d
        if (live) {
            lv += (sqrt(level.coerceIn(0f, 1f)) - lv) * 0.35f
            p.style = Paint.Style.STROKE; p.strokeWidth = 3 * d; p.color = Ui.withAlpha(if (mode == "stop") Ui.danger else Ui.accent, 110)
            c.drawCircle(cx, cy, r + 5 * d + lv * 3 * d, p)
            if (kotlin.math.abs(lv - level) > 0.01f) postInvalidateOnAnimation()
        }
        p.style = Paint.Style.FILL
        p.color = when (mode) { "stop" -> Ui.danger; "think" -> Ui.withAlpha(Ui.accent, 170); else -> Ui.accent }
        c.drawCircle(cx, cy, r, p)
        val ic = when (mode) { "stop" -> "x"; "send" -> "send"; "think" -> "hourglass"; "speak" -> "speaker"; else -> "mic" }
        val (st, fi) = Icons.get(ic); if (st == null) return
        val k = r * 0.80f / 24f; val m = android.graphics.Matrix(); m.setScale(k, k); m.postTranslate(cx - 12 * k, cy - 12 * k)
        val path = Path(st); path.transform(m)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.2f * k; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; p.color = Ui.accentInk
        c.drawPath(path, p)
        if (fi != null) { val f = Path(fi); f.transform(m); p.style = Paint.Style.FILL; c.drawPath(f, p) }
    }
}

/** แถบเสียงเล็กๆ ใต้ข้อความตอนฟัง (จองที่ไว้เสมอ ไม่ฟัง = ว่าง) */
class Bars(ctx: Context) : View(ctx) {
    var on = false; set(v) { if (field != v) { field = v; invalidate() } }
    var level = 0f; set(v) { field = v; if (on) invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val noise = floatArrayOf(.4f, .75f, 1f, .55f, .9f, .45f, .7f, .95f, .5f, .3f)
    override fun onDraw(c: Canvas) {
        if (!on) return
        val d = resources.displayMetrics.density; val bw = 4 * d; val gap = 3 * d; val hmax = height.toFloat()
        p.color = Ui.accent
        val t = System.currentTimeMillis()
        for (i in noise.indices) {
            val k = (0.25f + 0.75f * sqrt(level.coerceIn(0f, 1f)) * noise[(i + (t / 120).toInt()) % noise.size]).coerceIn(0.2f, 1f)
            val h = hmax * k; val x = i * (bw + gap)
            c.drawRoundRect(RectF(x, (hmax - h) / 2, x + bw, (hmax + h) / 2), bw / 2, bw / 2, p)
        }
        postInvalidateDelayed(90)
    }
}

/** สวิตช์เปิด/ปิด (สีหลัก = เปิด) */
class Toggle(ctx: Context, on: Boolean, private val pick: (Boolean) -> Unit) : View(ctx) {
    var on = on; private set
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var anim = if (on) 1f else 0f
    init { isClickable = true; setOnClickListener { this.on = !this.on; invalidate(); pick(this.on) } }
    override fun onMeasure(w: Int, h: Int) { val d = resources.displayMetrics.density; setMeasuredDimension((52 * d).toInt(), (48 * d).toInt()) }
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density; val target = if (on) 1f else 0f
        anim += (target - anim) * 0.35f; if (kotlin.math.abs(target - anim) > 0.01f) postInvalidateOnAnimation() else anim = target
        val w = 46 * d; val h = 28 * d; val l = (width - w) / 2f; val t = (height - h) / 2f
        p.color = Ui.line; c.drawRoundRect(RectF(l, t, l + w, t + h), h / 2, h / 2, p)
        if (anim > 0f) { p.color = Ui.withAlpha(Ui.accent, (255 * anim).toInt()); c.drawRoundRect(RectF(l, t, l + w, t + h), h / 2, h / 2, p) }
        val kr = 11 * d; val kx = l + 3 * d + kr + (w - 6 * d - 2 * kr) * anim
        p.color = Color.argb(60, 0, 0, 0); c.drawCircle(kx, t + h / 2 + d * 0.8f, kr, p)
        p.color = Color.WHITE; c.drawCircle(kx, t + h / 2, kr, p)
    }
}

/** แถบเปอร์เซ็นต์ (จอใช้ Claude) — v < 0 = ยังไม่มีตัวเลข */
class Meter(ctx: Context) : View(ctx) {
    var v = -1; set(x) { if (field != x) { field = x; invalidate() } }
    var color = Ui.on; set(x) { field = x; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val h = height.toFloat(); p.color = Ui.soft; c.drawRoundRect(RectF(0f, 0f, width.toFloat(), h), h / 2, h / 2, p)
        if (v > 0) { p.color = color; c.drawRoundRect(RectF(0f, 0f, width * v.coerceIn(0, 100) / 100f, h), h / 2, h / 2, p) }
    }
}
