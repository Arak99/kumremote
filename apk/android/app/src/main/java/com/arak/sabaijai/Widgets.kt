// Sabaijai v3.2 — ชุดสี (โทนเดียว สว่าง/มืด), ฟอนต์, ภาษา (ไทย/English) และชิ้นส่วนหน้าตาที่วาดเอง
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

/** สีทั้งแอป — v3.0 มืดม่วง-ชมพู · ชมพู = กำลังใช้ · ม่วง = กำลังทำ/ลิงก์ · เทา = ปิด/ใช้ไม่ได้ · ส้มแดง = ไม่สำเร็จ/อันตราย — เรียก Ui.apply() ก่อนสร้างหน้าจอ */
object Ui {
    var dark = true; private set
    var bg = 0; private set; var card = 0; private set; var soft = 0; private set; var line = 0; private set
    var ink = 0; private set; var sub = 0; private set; var faint = 0; private set
    var accent = 0; private set; var accentInk = 0; private set; var accentSoft = 0; private set
    var on = 0; private set; var onSoft = 0; private set; var off = 0; private set; var offSoft = 0; private set
    var warn = 0; private set; var warnSoft = 0; private set; var danger = 0; private set; var nav = 0; private set
    var segOn = 0; private set
    /** v3.0 สีชมพูเรืองแสง = "กำลังใช้อยู่" ความหมายเดียวทั้งแอป */
    var act = 0; private set; var actInk = 0; private set
    // ชื่อเดิม (ไฟล์อื่นยังใช้)
    val online get() = on; val idle get() = off; val err get() = danger; val pause get() = warn
    val line2 get() = line; val chip get() = soft; val errTitle get() = danger

    init { set(true) }
    private fun set(d: Boolean) {
        dark = d
        if (d) {
            bg = Color.rgb(14, 10, 20); card = Color.rgb(24, 18, 31); soft = Color.rgb(35, 26, 46); line = Color.rgb(58, 45, 73)
            ink = Color.rgb(247, 241, 251); sub = Color.rgb(192, 178, 205); faint = Color.rgb(156, 141, 171)
            accent = Color.rgb(176, 140, 255); accentInk = Color.rgb(28, 14, 46); accentSoft = Color.argb(36, 176, 140, 255)
            act = Color.rgb(255, 114, 182); actInk = Color.rgb(42, 10, 28)
            on = act; onSoft = Color.argb(36, 255, 114, 182); off = Color.rgb(148, 134, 162); offSoft = Color.argb(30, 148, 134, 162)
            warn = Color.rgb(255, 190, 122); warnSoft = Color.argb(34, 255, 147, 133); danger = Color.rgb(255, 147, 133); nav = Color.rgb(19, 14, 26)
            segOn = act
        } else {
            bg = Color.rgb(250, 245, 251); card = Color.WHITE; soft = Color.rgb(244, 236, 247); line = Color.rgb(224, 210, 230)
            ink = Color.rgb(33, 20, 41); sub = Color.rgb(90, 72, 102); faint = Color.rgb(115, 97, 127)
            accent = Color.rgb(107, 63, 209); accentInk = Color.WHITE; accentSoft = Color.rgb(239, 232, 253)
            act = Color.rgb(204, 33, 120); actInk = Color.WHITE
            on = act; onSoft = Color.rgb(253, 231, 242); off = Color.rgb(115, 97, 127); offSoft = Color.rgb(241, 235, 244)
            warn = Color.rgb(160, 90, 14); warnSoft = Color.rgb(253, 236, 232); danger = Color.rgb(190, 45, 34); nav = Color.WHITE
            segOn = act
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
    private var fn: Typeface? = null
    /** v3.3 ฟอนต์ตัวเลขที่วิ่งตลอด (เลขทุกตัวกว้างเท่ากัน — Kanit เลข 1 แคบกว่าตัวอื่นครึ่งหนึ่ง ข้อความเลยขยับ) */
    fun num(ctx: Context): Typeface { if (fn == null) fn = try { Typeface.createFromAsset(ctx.assets, "fonts/plexthai_medium.ttf") } catch (_: Exception) { null }; return fn ?: Typeface.MONOSPACE }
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
        if (name == "hourglass") {   // v3.0 กำลังทำ = วงหมุนจริง
            val r = s * 0.38f; val cx = width / 2f; val cy = height / 2f; val box = RectF(cx - r, cy - r, cx + r, cy + r)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2.6f * k; p.color = Ui.withAlpha(color, 70); c.drawCircle(cx, cy, r, p)
            p.color = color; c.drawArc(box, (System.currentTimeMillis() % 900) * 0.4f, 90f, false, p)
            if (isShown) postInvalidateOnAnimation(); return
        }
        val (st, fi) = Icons.get(name)
        p.color = color
        if (st != null) { tmp.set(st); tmp.transform(m); p.style = Paint.Style.STROKE; p.strokeWidth = stroke * k; c.drawPath(tmp, p) }
        if (fi != null) { tmp.set(fi); tmp.transform(m); p.style = Paint.Style.FILL; c.drawPath(tmp, p) }
    }
}

/** v3.0 พื้นปุ่มตามสถานะ ชุดเดียวทั้งแอป:
 *  ready พร้อมกด · act กำลังใช้ (ชมพูเต็ม เรืองแสง) · work กำลังทำ (ขอบม่วง) · off ปิดอยู่ (เส้นขอบ) · dis ใช้ไม่ได้ (เส้นประ) · bad ไม่สำเร็จ */
class StBg(val mode: String, private val r: Float, private val d: Float) : android.graphics.drawable.Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val b = RectF()
    companion object {
        fun ink(mode: String) = when (mode) { "act" -> Ui.actInk; "off" -> Ui.sub; "dis" -> Ui.off; "bad" -> Ui.danger; else -> Ui.ink }
        fun icon(mode: String) = if (mode == "work") Ui.accent else ink(mode)
    }
    override fun draw(c: Canvas) {
        b.set(bounds)
        if (mode == "act") for (i in 9 downTo 1) {   // แสงรอบปุ่ม: ซ้อนวงจางๆ วงนอกจางสุด (ไม่กินแรงเครื่อง ใช้ได้ทุกรุ่น)
            val g = i * 1.25f * d; p.style = Paint.Style.FILL; p.color = Ui.withAlpha(Ui.act, ((10 - i) * (if (Ui.dark) 2.6f else 1.7f)).toInt())
            c.drawRoundRect(b.left - g, b.top - g, b.right + g, b.bottom + g, r + g, r + g, p)
        }
        p.style = Paint.Style.FILL
        p.color = when (mode) { "act" -> Ui.act; "work" -> Ui.accentSoft; "off" -> Color.TRANSPARENT; "dis" -> Ui.withAlpha(Ui.soft, 90); "bad" -> Ui.withAlpha(Ui.danger, 30); else -> Ui.soft }
        c.drawRoundRect(b, r, r, p)
        if (mode == "act") return
        val w = 1.4f * d; b.inset(w / 2, w / 2)
        p.style = Paint.Style.STROKE; p.strokeWidth = w
        p.color = when (mode) { "work" -> Ui.accent; "off" -> Ui.withAlpha(Ui.off, 150); "bad" -> Ui.danger; else -> Ui.line }
        p.pathEffect = if (mode == "dis") android.graphics.DashPathEffect(floatArrayOf(4 * d, 4 * d), 0f) else null
        c.drawRoundRect(b, r, r, p); p.pathEffect = null
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

/** ลูกไมค์เรืองแสง (v3.2 ลูกเต็มช่อง แสงและวงอยู่นอกช่อง ใช้ได้ทั้งใหญ่ 132 และเล็ก 64) — idle แตะเพื่อคุย (ม่วงเรืองอ่อน)
 *  stop กำลังฟัง (ชมพูเรืองแสง วงขยับตามเสียง) · speak กำลังพูดตอบ (แท่งเสียงขยับ) · think กำลังทำ (วงหมุน) · send ฟังแบบสั่งสั้นๆ (แตะ = ส่ง) */
class MicButton(ctx: Context) : View(ctx) {
    var mode = "idle"; set(v) { if (field != v) { field = v; invalidate() } }
    var live: Boolean get() = mode == "send" || mode == "stop" || mode == "speak"; set(v) { mode = if (v) "stop" else "idle" }
    var level = 0f; set(v) { field = v; if (live) invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private var lv = 0f; private val m = android.graphics.Matrix(); private val path = Path()
    private var grad: Shader? = null; private var gradKey = ""
    init { isClickable = true }
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        // แตะติดเฉพาะบนลูกไมค์กับวงแรก (มุมสี่เหลี่ยมรอบๆ ไม่ติด)
        if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN && kotlin.math.hypot(e.x - width / 2f, e.y - height / 2f) > min(width, height) * 0.56f) return false
        return super.onTouchEvent(e)
    }
    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat(); if (s <= 0) return
        val cx = width / 2f; val cy = height / 2f; val d = resources.displayMetrics.density; val r = s / 2f - 1.5f * d; val on = live
        if (on) { lv += (sqrt(level.coerceIn(0f, 1f)) - lv) * 0.35f } else lv = 0f
        val glow = if (on) Ui.act else Ui.accent
        // แสงรอบลูก
        val gr = r * (if (on) 1.34f + lv * 0.16f else 1.24f)
        p.style = Paint.Style.FILL; p.color = Color.WHITE   // ความทึบของสีเดิมมีผลกับ shader → ตั้งทึบก่อนเสมอ
        p.shader = RadialGradient(cx, cy, gr, intArrayOf(Ui.withAlpha(glow, if (on) 150 else 95), Ui.withAlpha(glow, 0)), floatArrayOf(0.7f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, gr, p); p.shader = null
        // วงขยับตามเสียง (กำลังฟัง/พูด) · วงหมุน (กำลังคิด)
        p.style = Paint.Style.STROKE
        if (on) { p.strokeWidth = 1.8f * d; p.color = Ui.withAlpha(glow, 190); c.drawCircle(cx, cy, r + (3f + lv * 7f) * d, p) }
        if (mode == "think") {
            val r1 = r + 4f * d
            p.strokeWidth = 3f * d; p.color = Ui.withAlpha(Ui.accent, 60); c.drawCircle(cx, cy, r1, p)
            p.strokeCap = Paint.Cap.ROUND; val a = (System.currentTimeMillis() % 1100) / 1100f * 360f; val b = RectF(cx - r1, cy - r1, cx + r1, cy + r1)
            p.color = Ui.act; c.drawArc(b, a, 60f, false, p); p.color = Ui.accent; c.drawArc(b, a + 60f, 60f, false, p); p.strokeCap = Paint.Cap.BUTT
        }
        // ลูก
        val key = "$on|${Ui.dark}|$s"
        if (key != gradKey) { gradKey = key; val hx = cx - r * 0.32f; val hy = cy - r * 0.45f
            grad = if (on) RadialGradient(hx, hy, r * 1.75f, intArrayOf(Color.rgb(255, 196, 226), Color.rgb(255, 111, 181), Color.rgb(160, 80, 240)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
                else if (Ui.dark) RadialGradient(hx, hy, r * 1.75f, intArrayOf(Color.rgb(92, 60, 132), Color.rgb(44, 28, 64), Color.rgb(62, 26, 58)), floatArrayOf(0f, 0.62f, 1f), Shader.TileMode.CLAMP)
                else RadialGradient(hx, hy, r * 1.75f, intArrayOf(Color.rgb(166, 124, 240), Color.rgb(112, 66, 204), Color.rgb(150, 50, 140)), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP) }
        p.style = Paint.Style.FILL; p.color = Color.WHITE; p.shader = grad; c.drawCircle(cx, cy, r, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = if (on) Color.rgb(255, 196, 226) else Color.rgb(176, 127, 232); c.drawCircle(cx, cy, r, p)
        val ink = if (on) Color.rgb(42, 10, 28) else Color.rgb(247, 236, 255)
        if (mode == "speak") {   // แท่งเสียงขยับ
            p.style = Paint.Style.FILL; p.color = ink; val t = System.currentTimeMillis() / 160f; val bw = r * 0.10f
            for (i in -2..2) { val hh = r * (0.20f + 0.30f * kotlin.math.abs(sin(t + i * 1.3f))); val x = cx + i * bw * 2.1f; c.drawRoundRect(x - bw / 2, cy - hh, x + bw / 2, cy + hh, bw / 2, bw / 2, p) }
        } else {
            val (st, fi) = Icons.get(if (mode == "send") "send" else "mic"); val k = r * 0.86f / 24f
            m.setScale(k, k); m.postTranslate(cx - 12 * k, cy - 12 * k)
            p.color = ink
            if (st != null) { path.set(st); path.transform(m); p.style = Paint.Style.STROKE; p.strokeWidth = 2.1f * k; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; c.drawPath(path, p); p.strokeCap = Paint.Cap.BUTT }
            if (fi != null) { path.set(fi); path.transform(m); p.style = Paint.Style.FILL; c.drawPath(path, p) }
        }
        if (isShown && (on || mode == "think")) postInvalidateOnAnimation()
    }
}

/** v3.2 แถบเสียง: แท่งหนาสีม่วง ลากซ้าย/ขวาที่ไหนของแท่งก็ได้ (เลื่อนจากระดับเดิม ไม่กระโดดดังทันที) · แตะซ้าย/ขวา = ทีละ 5
 *  คนละหน้าตากับแถบเวลาเพลง (เส้นบางสีชมพู) จะได้ไม่สับสน */
class VolBar(ctx: Context) : View(ctx) {
    /** 0–100 · -1 = ยังไม่รู้ */
    var v = -1; set(x) { if (field != x && !dragging) { field = x; desc(); invalidate() } }
    var label = ""; set(x) { if (field != x) { field = x; desc(); invalidate() } }
    /** รอคอมตอบ (ตัวเลขเป็นสีม่วง) · ใช้ไม่ได้ (เส้นประ) */
    var wait = false; set(x) { if (field != x) { field = x; invalidate() } }
    var usable = true; set(x) { if (field != x) { field = x; isEnabled = x; invalidate() } }
    /** ข้อความแทนตัวเลข (เช่น คอมหลับอยู่) */
    var word = ""; set(x) { if (field != x) { field = x; desc(); invalidate() } }
    /** (ค่า, ปล่อยมือแล้ว) */
    var onSet: ((Int, Boolean) -> Unit)? = null
    var dragging = false; private set
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val box = RectF(); private val clip = Path(); private val m = android.graphics.Matrix(); private val path = Path()
    private var x0 = 0f; private var y0 = 0f; private var v0 = 0; private val slop = android.view.ViewConfiguration.get(ctx).scaledTouchSlop
    init { isClickable = true }
    private fun desc() { contentDescription = "$label " + if (v >= 0) "$v%" else word }
    private fun put(x: Int, end: Boolean) { val n = x.coerceIn(0, 100); val same = n == v; val d = dragging; dragging = false; v = n; dragging = d && !end; if (!same || end) onSet?.invoke(n, end); invalidate() }
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        if (!usable) { if (e.actionMasked == android.view.MotionEvent.ACTION_UP) performClick(); return true }
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y; v0 = maxOf(v, 0) }
            android.view.MotionEvent.ACTION_MOVE -> {
                if (v < 0) return true   // ยังไม่รู้ระดับจริง → ลากไม่ได้ (ไม่งั้นลากเพิ่มนิดเดียวกลายเป็นเบาวูบ) แตะ = ถามคอม
                if (!dragging && kotlin.math.abs(e.x - x0) > slop && kotlin.math.abs(e.x - x0) > kotlin.math.abs(e.y - y0)) { dragging = true; x0 = e.x; parent?.requestDisallowInterceptTouchEvent(true) }
                if (dragging) put(v0 + Math.round((e.x - x0) * 100f / width), false)
            }
            android.view.MotionEvent.ACTION_UP -> if (dragging) put(v, true) else if (v >= 0) put(v + if (e.x > width * v / 100f) 5 else -5, true) else performClick()
            android.view.MotionEvent.ACTION_CANCEL -> if (dragging) put(v, true)
        }
        return true
    }
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density; val sp = d * resources.configuration.fontScale.coerceAtMost(1.35f); val r = 18 * d
        box.set(0f, 0f, width.toFloat(), height.toFloat()); clip.reset(); clip.addRoundRect(box, r, r, Path.Direction.CW)
        val n = c.save(); c.clipPath(clip)
        p.style = Paint.Style.FILL; p.color = Ui.soft; c.drawRect(box, p)
        val x = if (usable && v > 0) width * v / 100f else 0f
        if (x > 0) { p.color = if (Ui.dark) Color.rgb(112, 70, 186) else Ui.accent; c.drawRect(0f, 0f, x, height.toFloat(), p); p.color = Ui.withAlpha(Color.WHITE, 150); c.drawRoundRect(x - 7 * d, height * 0.32f, x - 4 * d, height * 0.68f, 2 * d, 2 * d, p) }
        // ตัวหนังสือ 2 สี: บนส่วนที่เติม = ขาว · ส่วนว่าง = สีปกติ
        for (k in 0..1) {
            val s = c.save(); if (k == 0) c.clipRect(0f, 0f, x, height.toFloat()) else c.clipRect(x, 0f, width.toFloat(), height.toFloat())
            val ink = if (!usable) Ui.off else if (k == 0) Color.WHITE else Ui.ink
            val (st, fi) = Icons.get("speaker"); val z = 22 * d / 24f; m.setScale(z, z); m.postTranslate(18 * d, (height - 22 * d) / 2)
            p.color = ink; p.strokeWidth = 2f * z; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
            if (st != null) { path.set(st); path.transform(m); p.style = Paint.Style.STROKE; c.drawPath(path, p) }
            if (fi != null) { path.set(fi); path.transform(m); p.style = Paint.Style.FILL; c.drawPath(path, p) }
            p.style = Paint.Style.FILL
            val right = if (v >= 0 && usable && word.isEmpty()) "$v%" else word
            p.typeface = Ui.font(context, 500); p.textSize = 15 * sp; p.color = if (!usable) Ui.off else if (wait && k == 1) Ui.accent else ink
            val rw = p.measureText(right); val by = height / 2f - (p.descent() + p.ascent()) / 2; c.drawText(right, width - 18 * d - rw, by, p)
            p.typeface = Ui.font(context); p.color = ink; val room = width - 18 * d - rw - 10 * d - 52 * d; var ts = 15 * sp; p.textSize = ts
            while (p.measureText(label) > room && ts > 9 * d) { ts -= d * 0.5f; p.textSize = ts }
            c.drawText(label, 52 * d, height / 2f - (p.descent() + p.ascent()) / 2, p)
            c.restoreToCount(s)
        }
        c.restoreToCount(n)
        if (!usable) { p.style = Paint.Style.STROKE; p.strokeWidth = 1.4f * d; p.color = Ui.line; p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(4 * d, 4 * d), 0f); box.inset(d, d); c.drawRoundRect(box, r, r, p); p.pathEffect = null }
    }
}

/** v3.2 ดูภาพเต็มจอ: ถ่างนิ้ว/แตะสองครั้ง = ขยาย · ลาก = เลื่อนดู */
class ZoomImg(ctx: Context) : View(ctx) {
    private var bm: android.graphics.Bitmap? = null
    private val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG); private val m = android.graphics.Matrix()
    var zoom = 1f; private set; private var dx = 0f; private var dy = 0f
    fun set(b: android.graphics.Bitmap?) { bm = b; zoom = 1f; dx = 0f; dy = 0f; invalidate() }
    fun has() = bm != null
    private fun fitK(): Float { val b = bm ?: return 1f; return min(width.toFloat() / b.width, height.toFloat() / b.height) }
    private fun limit() { val b = bm ?: return; val k = fitK() * zoom
        val mx = maxOf(0f, (b.width * k - width) / 2); val my = maxOf(0f, (b.height * k - height) / 2); dx = dx.coerceIn(-mx, mx); dy = dy.coerceIn(-my, my); invalidate() }
    private fun zoomTo(z: Float, fx: Float, fy: Float) { val nz = z.coerceIn(1f, 8f); val q = nz / zoom; val cx = fx - width / 2f; val cy = fy - height / 2f; dx = cx - (cx - dx) * q; dy = cy - (cy - dy) * q; zoom = nz; limit() }
    private val sc = android.view.ScaleGestureDetector(ctx, object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(s: android.view.ScaleGestureDetector): Boolean { zoomTo(zoom * s.scaleFactor, s.focusX, s.focusY); return true } })
    private val gd = android.view.GestureDetector(ctx, object : android.view.GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: android.view.MotionEvent) = true
        override fun onDoubleTap(e: android.view.MotionEvent): Boolean {
            val b = bm ?: return true; val fill = maxOf(height / (b.height * fitK()), width / (b.width * fitK())).coerceIn(2f, 5f)
            zoomTo(if (zoom > 1.05f) 1f else fill, e.x, e.y); return true }
        override fun onScroll(a: android.view.MotionEvent?, e: android.view.MotionEvent, x: Float, y: Float): Boolean { dx -= x; dy -= y; limit(); return true } })
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean { sc.onTouchEvent(e); if (!sc.isInProgress) gd.onTouchEvent(e); return true }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { limit() }
    override fun onDraw(c: Canvas) { val b = bm ?: return; val k = fitK() * zoom; m.setScale(k, k); m.postTranslate((width - b.width * k) / 2 + dx, (height - b.height * k) / 2 + dy); c.drawBitmap(b, m, p) }
}

/** สวิตช์เปิด/ปิด (ชมพู = เปิดอยู่) */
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
        if (anim > 0f) { p.color = Ui.withAlpha(Ui.act, (255 * anim).toInt()); c.drawRoundRect(RectF(l, t, l + w, t + h), h / 2, h / 2, p) }
        val kr = 11 * d; val kx = l + 3 * d + kr + (w - 6 * d - 2 * kr) * anim
        p.color = Color.argb(60, 0, 0, 0); c.drawCircle(kx, t + h / 2 + d * 0.8f, kr, p)
        p.color = if (on) Ui.actInk else Ui.off; c.drawCircle(kx, t + h / 2, kr, p)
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

/** v3.3 ช่องตัวเลือก: ข้อความต้องเห็นครบเสมอ — ช่องแคบไป ซ่อน ✓ ก่อน (สีชมพูบอกอยู่แล้ว) ยังไม่พอค่อยย่อตัวหนังสือ */
class SegCell(ctx: Context) : android.widget.LinearLayout(ctx) {
    private var base = 0f; private var pad0 = 0
    override fun onMeasure(w: Int, h: Int) {
        val room = MeasureSpec.getSize(w) - paddingLeft - paddingRight
        val tx = (0 until childCount).map { getChildAt(it) }.filterIsInstance<android.widget.TextView>().firstOrNull()
        if (tx != null && room > 0 && MeasureSpec.getMode(w) != MeasureSpec.UNSPECIFIED) {
            if (base == 0f) { base = tx.textSize; pad0 = tx.paddingLeft }
            val ic = if (childCount > 1) getChildAt(0) else null; val icW = ic?.layoutParams?.width?.coerceAtLeast(0) ?: 0
            val p = android.text.TextPaint(tx.paint); p.textSize = base; val need = p.measureText(tx.text.toString()) + 2
            val showIc = ic != null && need + icW + pad0 <= room
            if (ic != null) { val v = if (showIc) VISIBLE else GONE; if (ic.visibility != v) ic.visibility = v }
            val pl = if (showIc) pad0 else 0; if (tx.paddingLeft != pl) tx.setPadding(pl, 0, 0, 0)
            val free = room - pl - (if (showIc) icW else 0); val sz = if (need > free) base * free / need * 0.98f else base
            if (kotlin.math.abs(tx.textSize - sz) > 0.5f) tx.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sz)
        }
        super.onMeasure(w, h)
    }
}
