// Sabaijai v3.8 — ชุดสี (เฉดเดียวทั้งแอป เลือกเองได้ สว่าง/มืด), ฟอนต์, ภาษา (ไทย/English) และชิ้นส่วนหน้าตาที่วาดเอง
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

/** v3.8 คิดสีจาก "เฉด" (0–359) + ความสด ด้วย OKLCH: ความสว่างที่ตาเห็นเท่ากันทุกเฉด → ตัวหนังสืออ่านออกทุกสี (ProtoTest ตรวจ ≥ 4.5:1 ครบ 360 เฉด)
 *  ไม่เรียกของ Android เลย จะได้ทดสอบนอกเครื่องได้ */
object Tone {
    private fun lin(l: Double, c: Double, h: Double): DoubleArray {
        val a = c * cos(Math.toRadians(h)); val b = c * sin(Math.toRadians(h))
        val x = Math.pow(l + 0.3963377774 * a + 0.2158037573 * b, 3.0); val y = Math.pow(l - 0.1055613458 * a - 0.0638541728 * b, 3.0); val z = Math.pow(l - 0.0894841775 * a - 1.2914855480 * b, 3.0)
        return doubleArrayOf(4.0767416621 * x - 3.3077115913 * y + 0.2309699292 * z, -1.2684380046 * x + 2.6097574011 * y - 0.3413193965 * z, -0.0041960863 * x - 0.7034186147 * y + 1.7076147010 * z)
    }
    /** สดเกินที่จอแสดงได้ → ลดความสดทีละนิด (เฉดไม่เพี้ยน) */
    fun of(l: Double, c0: Double, h: Double): Int {
        var c = c0; var v = lin(l, c, h)
        while (c > 0 && v.any { it < -0.001 || it > 1.001 }) { c -= 0.004; v = lin(l, maxOf(0.0, c), h) }
        var out = 0xFF
        for (x in v) { val k = x.coerceIn(0.0, 1.0); out = (out shl 8) or Math.round(255 * (if (k <= 0.0031308) 12.92 * k else 1.055 * Math.pow(k, 1 / 2.4) - 0.055)).toInt() }
        return out
    }
    /** v3.11 สดได้สุดเท่าไหร่ที่ความสว่างนี้ */
    fun maxC(l: Double, h: Double): Double { var a = 0.0; var b = 0.4; for (i in 0 until 14) { val m = (a + b) / 2; if (lin(l, m, h).any { it < -0.001 || it > 1.001 }) b = m else a = m }; return a }
    /** สีที่เลือกเองตรงๆ (ความสด/ความสว่าง 0–100) */
    fun pick(h: Int, sat: Int, lum: Int): Int { val l = lum.coerceIn(LOW, HIGH) / 100.0; return of(l, maxC(l, h.toDouble()) * sat.coerceIn(0, 100) / 100, h.toDouble()) }
    const val LOW = 12; const val HIGH = 97
    fun over(f: Int, b: Int, a: Int): Int { fun m(s: Int): Int { return ((f shr s and 255) * a + (b shr s and 255) * (255 - a)) / 255 }; return (255 shl 24) or (m(16) shl 16) or (m(8) shl 8) or m(0) }
    /** สีหลักของเฉดนี้ */
    fun main(dark: Boolean, h: Int, c: Double) = if (dark) of(0.78, c, h.toDouble()) else of(0.5, minOf(c * 1.05, 0.11), h.toDouble())
    /** ความต่างของสี (WCAG) — 4.5 ขึ้นไป = ตัวหนังสืออ่านสบาย */
    fun contrast(a: Int, b: Int): Double {
        fun lum(c: Int): Double { fun f(v: Int): Double { val x = v / 255.0; return if (x <= 0.04045) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4) }; return 0.2126 * f(c shr 16 and 255) + 0.7152 * f(c shr 8 and 255) + 0.0722 * f(c and 255) }
        val x = lum(a); val y = lum(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }
    /** 6 สีสำเร็จรูป (เฉด, ความสด) + ชื่อไว้ให้โปรแกรมอ่านหน้าจอเท่านั้น (บนจอไม่มีชื่อ — Arak 29/12/2026) */
    class Preset(val h: Int, val c: Double, val th: String, val en: String)
    val PRESETS = listOf(Preset(85, 0.112, "ทอง", "Gold"), Preset(48, 0.1, "ทองแดง", "Copper"), Preset(10, 0.1, "ชมพูกุหลาบ", "Rose"), Preset(300, 0.1, "ม่วง", "Violet"), Preset(235, 0.06, "ฟ้าเงิน", "Silver blue"), Preset(165, 0.075, "เขียวหยก", "Jade"))
    const val OWN = 6; const val OWN_C = 0.105
}

/** ชุดสีครบทั้งแอปของเฉดหนึ่ง */
class Pal(val dark: Boolean, val h: Int, c0: Double, private val sat: Int = -1, private val lum: Int = -1) {
    private fun k(l: Double, c: Double) = Tone.of(l, c, h.toDouble())
    private val own = sat >= 0 && lum >= 0; private val l0 = lum.coerceIn(Tone.LOW, Tone.HIGH) / 100.0
    /** ความสดของสีหลัก */
    val c = if (own) Tone.maxC(l0, h.toDouble()) * sat / 100 else c0
    val bg = if (dark) k(0.165, 0.009) else k(0.965, 0.008)
    val card = if (dark) k(0.225, 0.012) else k(0.995, 0.002)
    val soft = if (dark) k(0.27, 0.014) else k(0.94, 0.010)
    val line = if (dark) k(0.38, 0.018) else k(0.86, 0.015)
    val ink = if (dark) k(0.955, 0.006) else k(0.23, 0.015)
    val sub = if (dark) k(0.78, 0.014) else k(0.44, 0.02)
    val faint = if (dark) k(0.68, 0.016) else k(0.5, 0.02)
    val nav = if (dark) k(0.19, 0.010) else k(0.995, 0.002)
    /** สีหลักสำหรับตัวหนังสือ/เส้น: สีที่เลือก แต่ปรับสว่างขึ้น (มืด) หรือเข้มลง (สว่าง) จนอ่านออก */
    val accent = if (!own) Tone.main(dark, h, c0) else { var l = l0; var x = k(l, c); val on = listOf(bg, card, soft, nav)
        while (l in 0.05..0.985 && (on.any { Tone.contrast(x, it) < 4.6 } || Tone.contrast(x, Tone.over(x, card, if (dark) 36 else 28)) < 4.6)) { l += if (dark) 0.01 else -0.01; x = k(l, c) }; x }
    val accentInk = if (dark) k(0.19, 0.025) else -1
    /** สีหลักสำหรับพื้นปุ่ม: ตรงกับที่เลือก (ขยับเฉพาะตอนกลืนไปกับการ์ดจนไม่เห็นปุ่ม) */
    val solid = if (!own) accent else { var l = l0; var x = k(l, c); while (l in 0.05..0.985 && Tone.contrast(x, card) < 1.6) { l += if (dark) 0.01 else -0.01; x = k(l, c) }; x }
    val solidInk = if (!own) accentInk else if (Tone.contrast(-1, solid) >= 4.5) -1 else k(0.16, 0.02).let { if (Tone.contrast(it, solid) >= 4.5) it else 0xFF000000.toInt() }
    /** v3.11 เขียว "ฟังอยู่" คงที่ทุกสี */
    val live = 0xFF4FC38A.toInt(); val liveInk = 0xFF06301C.toInt(); val liveText = if (dark) 0xFF6FD6A3.toInt() else 0xFF14693F.toInt()
    /** ส่วนที่เติมของแถบเสียง (มืดกว่าสีหลัก วางตัวหนังสือขาวได้) */
    val fill = if (dark) k(0.42, minOf(c, 0.065)) else accent
    // เตือน/อันตราย คงที่ทุกเฉด
    val warn = if (dark) 0xFFFF9F40.toInt() else 0xFFA44800.toInt()
    val danger = if (dark) 0xFFFF6B5E.toInt() else 0xFFB0261C.toInt()
}

/** สีทั้งแอป — v3.8 สีหลักสีเดียว: พื้นเต็ม = กำลังใช้ · ขอบ+วงหมุน = กำลังทำ · เทา = ปิด/ใช้ไม่ได้ · แดง = ไม่สำเร็จ/อันตราย — เรียก Ui.apply() ก่อนสร้างหน้าจอ */
object Ui {
    var dark = true; private set
    var bg = 0; private set; var card = 0; private set; var soft = 0; private set; var line = 0; private set
    var ink = 0; private set; var sub = 0; private set; var faint = 0; private set
    var accent = 0; private set; var accentInk = 0; private set; var accentSoft = 0; private set
    var on = 0; private set; var off = 0; private set; var offSoft = 0; private set
    var warn = 0; private set; var warnSoft = 0; private set; var danger = 0; private set; var nav = 0; private set
    /** สีหลักตอน "กำลังใช้อยู่" */
    var act = 0; private set; var actInk = 0; private set
    var fill = 0; private set
    /** v3.11 พื้นปุ่มเต็มสี + ตัวหนังสือบนปุ่ม · เขียว "ฟังอยู่" */
    var solid = 0; private set; var solidInk = 0; private set; var live = 0; private set; var liveInk = 0; private set; var liveText = 0; private set
    /** เปลี่ยนเมื่อสี/มืดสว่างเปลี่ยน — ใส่ในตัวเช็ก "ต้องวาดใหม่ไหม" ทุกที่ */
    var key = ""; private set
    var hue = 85; private set; private var chroma = 0.112
    // ชื่อเดิม (ไฟล์อื่นยังใช้)
    val online get() = on; val idle get() = off; val err get() = danger; val pause get() = warn
    val line2 get() = line; val chip get() = soft; val errTitle get() = danger

    init { set(true, 85, 0.112) }
    internal fun set(d: Boolean, h: Int, c: Double, sat: Int = -1, lum: Int = -1) {
        val k = "$d|$h|$c" + if (sat >= 0 && lum >= 0) "|$sat|$lum" else ""; if (k == key) return
        key = k; dark = d; hue = h; val p = Pal(d, h, c, sat, lum); chroma = minOf(p.c, 0.16)
        solid = p.solid; solidInk = p.solidInk; live = p.live; liveInk = p.liveInk; liveText = p.liveText
        bg = p.bg; card = p.card; soft = p.soft; line = p.line; ink = p.ink; sub = p.sub; faint = p.faint; nav = p.nav; fill = p.fill
        accent = p.accent; accentInk = p.accentInk; accentSoft = withAlpha(p.accent, if (d) 36 else 28)
        act = p.accent; actInk = p.solidInk; on = p.accent
        off = p.faint; offSoft = withAlpha(p.faint, 30)
        warn = p.warn; warnSoft = withAlpha(p.warn, 32); danger = p.danger
    }
    /** สีอื่นในเฉดเดียวกัน (ลูกไมค์ไล่สี) */
    fun tone(l: Double, k: Double = 1.0) = Tone.of(l, chroma * k, hue.toDouble())
    /** หน้าตา: ตามมือถือ / สว่าง / มืด (ตั้งค่า › ทั่วไป › หน้าตา) */
    fun isDark(ctx: Context): Boolean = when (Store(ctx).theme) {
        "dark" -> true; "light" -> false
        else -> (ctx.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }
    fun apply(ctx: Context) { val s = Store(ctx); val p = Tone.PRESETS.getOrNull(s.color); set(isDark(ctx), p?.h ?: s.ownHue.coerceIn(0, 359), p?.c ?: Tone.OWN_C, if (p != null) -1 else s.ownSat, if (p != null) -1 else s.ownLum) }
    fun withAlpha(c: Int, a: Int) = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

    /** ขีดกะพริบในช่องพิมพ์ = สีหลัก (เดิมสีเขียวของระบบ) — Android 10 ขึ้นไป */
    fun cursor(e: android.widget.EditText) { if (android.os.Build.VERSION.SDK_INT >= 29) { val d = e.resources.displayMetrics.density; e.textCursorDrawable = android.graphics.drawable.GradientDrawable().apply { setColor(accent); setSize((2 * d).toInt(), 0); cornerRadius = d } }; e.highlightColor = withAlpha(accent, 90) }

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
 *  ready พร้อมกด · act กำลังใช้ (สีหลักเต็ม) · work กำลังทำ (ขอบสีหลัก + วงหมุน) · off ปิดอยู่ (เส้นขอบ) · dis ใช้ไม่ได้ (เส้นประ) · bad ไม่สำเร็จ */
class StBg(val mode: String, private val r: Float, private val d: Float) : android.graphics.drawable.Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val b = RectF()
    companion object {
        fun ink(mode: String) = when (mode) { "act" -> Ui.actInk; "off" -> Ui.sub; "dis" -> Ui.off; "bad" -> Ui.danger; else -> Ui.ink }
        fun icon(mode: String) = if (mode == "work") Ui.accent else ink(mode)
    }
    override fun draw(c: Canvas) {
        b.set(bounds)
        if (mode == "act") for (i in 5 downTo 1) {   // แสงรอบปุ่ม: แคบและจาง (v3.8 เดิมกว้างจนดูเหมือนเกม)
            val g = i * 1.1f * d; p.style = Paint.Style.FILL; p.color = Ui.withAlpha(Ui.act, ((6 - i) * (if (Ui.dark) 3f else 2.2f)).toInt())
            c.drawRoundRect(b.left - g, b.top - g, b.right + g, b.bottom + g, r + g, r + g, p)
        }
        p.style = Paint.Style.FILL
        p.color = when (mode) { "act" -> Ui.solid; "work" -> Ui.accentSoft; "off" -> Color.TRANSPARENT; "dis" -> Ui.withAlpha(Ui.soft, 90); "bad" -> Ui.withAlpha(Ui.danger, 30); else -> Ui.soft }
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

/** ลูกไมค์ (v3.11 แต่ละสถานะมีรูปของตัวเอง ดูออกโดยไม่ต้องอ่าน — Arak 30/12/2026 "ไม่รู้ว่ากำลังรับฟังหรือสแตนด์บาย")
 *  off เรียกชื่อไม่ได้ (เส้นประ ไมค์ขีดฆ่า) · idle รอเรียก (วงโปร่งสีหลัก) · stop/send ฟังอยู่ (เขียวเต็ม วงขยับตามเสียง) · think กำลังคิด (วงหมุน 3 จุด) · speak กำลังตอบ (แท่งเสียง) */
class MicButton(ctx: Context) : View(ctx) {
    var mode = "idle"; set(v) { if (field != v) { field = v; invalidate() } }
    var live: Boolean get() = mode == "send" || mode == "stop" || mode == "speak"; set(v) { mode = if (v) "stop" else "idle" }
    var level = 0f; set(v) { field = v; if (live) invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private var lv = 0f; private val m = android.graphics.Matrix(); private val path = Path()
    init { isClickable = true }
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        // แตะติดเฉพาะบนลูกไมค์กับวงแรก (มุมสี่เหลี่ยมรอบๆ ไม่ติด)
        if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN && kotlin.math.hypot(e.x - width / 2f, e.y - height / 2f) > min(width, height) * 0.56f) return false
        return super.onTouchEvent(e)
    }
    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat(); if (s <= 0) return
        val cx = width / 2f; val cy = height / 2f; val d = resources.displayMetrics.density; val r = s / 2f - 1.5f * d; val hear = mode == "send" || mode == "stop"
        if (live) { lv += (sqrt(level.coerceIn(0f, 1f)) - lv) * 0.35f } else lv = 0f
        val now = System.currentTimeMillis() % 600_000; val main = if (hear) Ui.live else if (mode == "speak") Ui.solid else Ui.accent
        // แสงรอบลูก (ปิดอยู่ = ไม่มี)
        if (mode != "off") { val gr = r * (if (live) 1.34f + lv * 0.16f else 1.2f)
            p.style = Paint.Style.FILL; p.color = Color.WHITE   // ความทึบของสีเดิมมีผลกับ shader → ตั้งทึบก่อนเสมอ
            p.shader = RadialGradient(cx, cy, gr, intArrayOf(Ui.withAlpha(main, if (live) 120 else 44), Ui.withAlpha(main, 0)), floatArrayOf(0.7f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, gr, p); p.shader = null }
        // พื้นลูก
        p.style = Paint.Style.FILL; p.color = if (live) main else if (mode == "off") Ui.bg else Ui.card; c.drawCircle(cx, cy, r, p)
        if (mode == "idle") { p.color = Ui.accentSoft; c.drawCircle(cx, cy, r, p) }
        // ขอบ
        p.style = Paint.Style.STROKE
        when {
            hear -> { val beat = (now % 1500) / 1500f; p.strokeWidth = 2f * d; p.color = Ui.withAlpha(main, (150 * (1 - beat)).toInt()); c.drawCircle(cx, cy, r + (2f + beat * 5f + lv * 6f) * d, p) }
            mode == "speak" -> { p.strokeWidth = 1.8f * d; p.color = Ui.withAlpha(main, 170); c.drawCircle(cx, cy, r + (3f + lv * 6f) * d, p) }
            mode == "think" -> { val r1 = r - 1.5f * d; p.strokeWidth = 3.5f * d; p.color = Ui.withAlpha(Ui.accent, 60); c.drawCircle(cx, cy, r1, p); p.strokeCap = Paint.Cap.ROUND; p.color = Ui.accent; c.drawArc(RectF(cx - r1, cy - r1, cx + r1, cy + r1), (now % 1100) / 1100f * 360f, 100f, false, p); p.strokeCap = Paint.Cap.BUTT }
            mode == "off" -> { val g = (2 * Math.PI * r / 22).toFloat(); p.strokeWidth = 1.8f * d; p.color = Ui.faint; p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(g * 0.55f, g * 0.45f), 0f); c.drawCircle(cx, cy, r - d, p); p.pathEffect = null }
            else -> { p.strokeWidth = 2.6f * d; p.color = Ui.accent; c.drawCircle(cx, cy, r - 1.3f * d, p) }
        }
        when (mode) {
            "speak" -> { p.style = Paint.Style.FILL; p.color = Ui.solidInk; val t = now / 160f; val bw = r * 0.12f
                for (i in -2..2) { val hh = r * (0.16f + 0.32f * kotlin.math.abs(sin(t + i * 1.3f))); val x = cx + i * bw * 2f; c.drawRoundRect(x - bw / 2, cy - hh, x + bw / 2, cy + hh, bw / 2, bw / 2, p) } }
            "think" -> { p.style = Paint.Style.FILL; for (i in -1..1) { val k = kotlin.math.abs(sin(now / 260f - i * 0.7f)); p.color = Ui.withAlpha(Ui.accent, (110 + 145 * k).toInt()); c.drawCircle(cx + i * r * 0.34f, cy, r * (0.09f + 0.035f * k), p) } }
            else -> { val ink = if (hear) Ui.liveInk else if (mode == "off") Ui.sub else Ui.accent; val (st, fi) = Icons.get("mic"); val k = r * 0.86f / 24f
                m.setScale(k, k); m.postTranslate(cx - 12 * k, cy - 12 * k); p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
                if (st != null) { path.set(st); path.transform(m); p.style = Paint.Style.STROKE; p.strokeWidth = 2.1f * k; p.color = ink; c.drawPath(path, p) }
                if (fi != null) { path.set(fi); path.transform(m); p.style = Paint.Style.FILL; p.color = ink; c.drawPath(path, p) }
                if (mode == "off") { val q = 8.5f * k; p.style = Paint.Style.STROKE; p.strokeWidth = 5.6f * k; p.color = Ui.bg; c.drawLine(cx - q, cy - q, cx + q, cy + q, p); p.strokeWidth = 2.1f * k; p.color = ink; c.drawLine(cx - q, cy - q, cx + q, cy + q, p) }
                p.strokeCap = Paint.Cap.BUTT }
        }
        if (isShown && (live || mode == "think")) postInvalidateOnAnimation()
    }
}

/** v3.2 แถบเสียง: แท่งหนา ลากซ้าย/ขวาที่ไหนของแท่งก็ได้ (เลื่อนจากระดับเดิม ไม่กระโดดดังทันที) · แตะซ้าย/ขวา = ทีละ 5
 *  คนละหน้าตากับแถบเวลาเพลง (เส้นบาง) จะได้ไม่สับสน */
class VolBar(ctx: Context) : View(ctx) {
    /** 0–100 · -1 = ยังไม่รู้ */
    var v = -1; set(x) { if (field != x && !dragging) { field = x; desc(); invalidate() } }
    var label = ""; set(x) { if (field != x) { field = x; desc(); invalidate() } }
    /** รอคอมตอบ (ตัวเลขเป็นสีหลัก) · ใช้ไม่ได้ (เส้นประ) */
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
    private fun textPx() = 15 * resources.displayMetrics.density * resources.configuration.fontScale.coerceAtMost(1.35f)
    /** ขีดจับบน/ล่าง (แกน y) — อยู่นอกแถวตัวหนังสือเสมอ */
    internal fun gripForTest(): Pair<RectF, RectF> { val d = resources.displayMetrics.density; val half = textPx() * 0.72f; val e = (height / 2f - half - 1 * d).coerceIn(4 * d, 11 * d)
        return RectF(0f, 3 * d, 0f, e) to RectF(0f, height - e, 0f, height - 3 * d) }
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density; val sp = d * resources.configuration.fontScale.coerceAtMost(1.35f); val r = 18 * d
        box.set(0f, 0f, width.toFloat(), height.toFloat()); clip.reset(); clip.addRoundRect(box, r, r, Path.Direction.CW)
        val n = c.save(); c.clipPath(clip)
        p.style = Paint.Style.FILL; p.color = Ui.soft; c.drawRect(box, p)
        val x = if (usable && v > 0) width * v / 100f else 0f
        if (x > 0) { p.color = Ui.fill; c.drawRect(0f, 0f, x, height.toFloat(), p)
            // v3.8 ตัวจับ = ขีดสั้นบน+ล่าง (เดิมขีดกลางแถบ ทับตัวอักษรตอนเสียงเบา) → ไม่ทับข้อความที่ระดับไหนเลย
            val (t1, b1) = gripForTest(); p.color = Ui.withAlpha(Color.WHITE, 190)
            val gx = (x - 5 * d).coerceIn(r * 0.55f, width - r * 0.55f - 3 * d); c.drawRoundRect(gx, t1.top, gx + 3 * d, t1.bottom, 2 * d, 2 * d, p); c.drawRoundRect(gx, b1.top, gx + 3 * d, b1.bottom, 2 * d, 2 * d, p) }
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

/** สวิตช์เปิด/ปิด (สีหลัก = เปิดอยู่) */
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
        if (anim > 0f) { p.color = Ui.withAlpha(Ui.solid, (255 * anim).toInt()); c.drawRoundRect(RectF(l, t, l + w, t + h), h / 2, h / 2, p) }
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

/** v3.3 ช่องตัวเลือก: ข้อความต้องเห็นครบเสมอ — ช่องแคบไป ซ่อน ✓ ก่อน (สีเต็มบอกอยู่แล้ว) ยังไม่พอค่อยย่อตัวหนังสือ */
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

/** v3.8 วงกลมสี 1 วง (ไม่มีชื่อบนจอ) · เลือกอยู่ = วงแหวนรอบ · วงสุดท้าย = สีรุ้ง ไว้เลือกเอง (เลือกแล้วโชว์สีนั้นตรงกลาง) */
class ColorDot(ctx: Context, private val i: Int, private val own: Int, private val picked: Boolean, private val ownColor: Int = 0) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    init { isClickable = true; isSelected = picked }
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density; val cx = width / 2f; val cy = height / 2f; val r = min(14 * d, min(width, height) / 2f - 6 * d)
        val pre = Tone.PRESETS.getOrNull(i); p.style = Paint.Style.FILL
        if (pre != null) { p.color = Tone.main(Ui.dark, pre.h, pre.c); c.drawCircle(cx, cy, r, p) }
        else { p.color = Color.WHITE; p.shader = rainbow(cx, cy); c.drawCircle(cx, cy, r, p); p.shader = null
            if (own >= 0) { p.color = Ui.card; c.drawCircle(cx, cy, r * 0.68f, p); p.color = ownColor; c.drawCircle(cx, cy, r * 0.56f, p) } }
        if (picked) { p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * d; p.color = Ui.ink; c.drawCircle(cx, cy, r + 4 * d, p) }
    }
    companion object {
        /** สีรุ้งครบรอบ เฉด 0 อยู่บนสุด (ตรงกับวงล้อ) */
        fun rainbow(cx: Float, cy: Float): Shader = android.graphics.SweepGradient(cx, cy, IntArray(37) { Tone.of(0.76, 0.115, (it * 10) % 360.0) }, null).apply { setLocalMatrix(android.graphics.Matrix().apply { setRotate(-90f, cx, cy) }) }
    }
}

/** v3.8 วงล้อเฉดสี: ลากหรือแตะตรงไหนของวงก็ได้ */
class HueWheel(ctx: Context, h: Int, private val face: () -> Int, private val pick: (Int) -> Unit) : View(ctx) {
    override fun onMeasure(w: Int, hs: Int) { val s = MeasureSpec.getSize(w); setMeasuredDimension(s, s) }
    var hue = h; set(v) { field = ((v % 360) + 360) % 360; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private var sh: Shader? = null; private var shAt = 0
    init { isClickable = true; isFocusable = true }
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        when (e.actionMasked) { android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE -> {
            parent?.requestDisallowInterceptTouchEvent(true)
            val x = e.x - width / 2f; val y = e.y - height / 2f
            if (kotlin.math.hypot(x, y) > 14 * resources.displayMetrics.density) { val n = ((Math.round(Math.toDegrees(kotlin.math.atan2(x.toDouble(), -y.toDouble()))).toInt()) + 360) % 360; if (n != hue) { hue = n; pick(n) } }   // กลางวงพอดี = ไม่รู้ทิศ ไม่เปลี่ยน
        } }
        return true
    }
    override fun onKeyDown(k: Int, e: android.view.KeyEvent?): Boolean { val s = when (k) { android.view.KeyEvent.KEYCODE_DPAD_RIGHT, android.view.KeyEvent.KEYCODE_DPAD_UP -> 5; android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_DOWN -> -5; else -> return super.onKeyDown(k, e) }; hue += s; pick(hue); return true }
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density; val cx = width / 2f; val cy = height / 2f; val w = min(34 * d, width * 0.18f); val r = min(cx, cy) - maxOf(w / 2, 17.5f * d) - 2 * d
        if (sh == null || shAt != width) { shAt = width; sh = ColorDot.rainbow(cx, cy) }
        p.style = Paint.Style.STROKE; p.strokeWidth = w; p.color = Color.WHITE; p.shader = sh; c.drawCircle(cx, cy, r, p); p.shader = null
        // กลางวง = สีที่จะได้จริง
        p.style = Paint.Style.FILL; p.color = face(); c.drawCircle(cx, cy, r - w / 2 - 10 * d, p)
        val a = Math.toRadians(hue.toDouble()); val x = cx + r * sin(a).toFloat(); val y = cy - r * cos(a).toFloat()
        p.color = Tone.of(0.76, 0.115, hue.toDouble()); c.drawCircle(x, y, 16 * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = Color.rgb(30, 30, 30); c.drawCircle(x, y, 17.5f * d, p); p.strokeWidth = 3 * d; p.color = Color.WHITE; c.drawCircle(x, y, 15.5f * d, p)
    }
}

/** v3.11 ช่องเลือกความสด (ซ้าย→ขวา) และความสว่าง (ล่าง→บน) ของเฉดที่เลือกอยู่ — แตะหรือลากได้ทั้งช่อง */
class TonePad(ctx: Context, h: Int, s0: Int, l0: Int, private val pick: (Int, Int) -> Unit) : View(ctx) {
    var hue = h; set(v) { if (field != v) { field = v; bmp = null; invalidate() } }
    var sat = s0; private set; var lum = l0; private set
    fun put(s: Int, l: Int) { sat = s; lum = l; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private var bmp: android.graphics.Bitmap? = null; private val clip = Path()
    init { isClickable = true; isFocusable = true }
    override fun onMeasure(w: Int, hs: Int) { val s = MeasureSpec.getSize(w); setMeasuredDimension(s, s) }
    private fun paintBmp(): android.graphics.Bitmap { val n = 32; val px = IntArray(n * n); val h = hue.toDouble()
        for (y in 0 until n) { val l = (Tone.HIGH - (Tone.HIGH - Tone.LOW) * y / (n - 1.0)) / 100; val m = Tone.maxC(l, h); for (x in 0 until n) px[y * n + x] = Tone.of(l, m * x / (n - 1), h) }
        return android.graphics.Bitmap.createBitmap(px, n, n, android.graphics.Bitmap.Config.ARGB_8888) }
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        when (e.actionMasked) { android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE -> { parent?.requestDisallowInterceptTouchEvent(true); if (width > 0) go(Math.round(e.x / width * 100), Math.round(Tone.HIGH - (Tone.HIGH - Tone.LOW) * e.y / height)) } }
        return true
    }
    private fun go(s: Int, l: Int) { val a = s.coerceIn(0, 100); val b = l.coerceIn(Tone.LOW, Tone.HIGH); if (a != sat || b != lum) { sat = a; lum = b; invalidate(); pick(a, b) } }
    override fun onKeyDown(k: Int, e: android.view.KeyEvent?): Boolean { when (k) { android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> go(sat + 5, lum); android.view.KeyEvent.KEYCODE_DPAD_LEFT -> go(sat - 5, lum); android.view.KeyEvent.KEYCODE_DPAD_UP -> go(sat, lum + 5); android.view.KeyEvent.KEYCODE_DPAD_DOWN -> go(sat, lum - 5); else -> return super.onKeyDown(k, e) }; return true }
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density; val b = bmp ?: paintBmp().also { bmp = it }; val r = RectF(0f, 0f, width.toFloat(), height.toFloat())
        clip.reset(); clip.addRoundRect(r, 14 * d, 14 * d, Path.Direction.CW); c.save(); c.clipPath(clip); c.drawBitmap(b, null, r, p); c.restore()
        p.style = Paint.Style.STROKE; p.strokeWidth = d; p.color = Ui.line; c.drawRoundRect(RectF(d / 2, d / 2, width - d / 2, height - d / 2), 14 * d, 14 * d, p)
        val x = (width * sat / 100f).coerceIn(15 * d, width - 15 * d); val y = (height * (Tone.HIGH - lum) / (Tone.HIGH - Tone.LOW).toFloat()).coerceIn(15 * d, height - 15 * d)
        p.style = Paint.Style.FILL; p.color = Tone.pick(hue, sat, lum); c.drawCircle(x, y, 11 * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = Color.rgb(30, 30, 30); c.drawCircle(x, y, 13.5f * d, p); p.strokeWidth = 3 * d; p.color = Color.WHITE; c.drawCircle(x, y, 11.5f * d, p); p.style = Paint.Style.FILL
    }
}

/** v3.8 หน้าที่ต้องจบใน 1 จอ (เพลง · คอมร้าน): เนื้อหาสูงเกินที่ว่างจริง → ย่อส่วนที่ย่อได้ทุกชิ้นเท่าๆ กันจนพอดี แล้วหน้าเลื่อนไม่ได้
 *  ย่อสุดแล้วยังไม่พอ (จอเล็กมาก/ตัวหนังสือใหญ่มาก) = ยังเลื่อนได้ ปุ่มไม่หาย */
class FitCol(ctx: Context) : android.widget.LinearLayout(ctx) {
    private class E(val v: View, val lo: Int, val hi: Int, val wide: Boolean)
    private val es = ArrayList<E>()
    /** ความสูงที่ใช้ได้จริง (กรอบเลื่อนบอกมา) */
    var room = 0
    /** wide = ย่อความกว้างด้วย (รูปสี่เหลี่ยม/ปุ่มกลม) */
    fun give(v: View, lo: Int, hi: Int, wide: Boolean = false) { es += E(v, minOf(lo, hi), hi, wide) }
    private fun at(k: Float) { for (e in es) { val h = (e.hi - (e.hi - e.lo) * k).toInt(); val l = e.v.layoutParams ?: continue
        if (l.height != h) { l.height = h; if (e.wide) l.width = h; var x: View? = e.v; while (x != null && x !== this) { x.forceLayout(); x = x.parent as? View } } } }
    override fun onMeasure(w: Int, h: Int) {
        val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        if (room <= 0) { super.onMeasure(w, h); return }
        at(0f); super.onMeasure(w, free)
        if (measuredHeight > room) {
            var k = ((measuredHeight - room).toFloat() / es.sumOf { it.hi - it.lo }.coerceAtLeast(1)).coerceAtMost(1f)
            for (n in 0 until 6) { at(k); super.onMeasure(w, free); if (measuredHeight <= room || k >= 1f) break; k = (k + 0.04f + (measuredHeight - room).toFloat() / es.sumOf { it.hi - it.lo }).coerceAtMost(1f) }
        }
        if (measuredHeight <= room) super.onMeasure(w, MeasureSpec.makeMeasureSpec(room, MeasureSpec.EXACTLY))   // ที่เหลือ = แบ่งให้ช่องว่างระหว่างกลุ่ม
    }
}

/** กรอบเลื่อนของทั้งแอป: บอกความสูงจริงให้ FitCol · แป้นพิมพ์ขึ้น = ใช้ความสูงเดิม (หน้าไม่หดตาม แค่เลื่อนให้เห็นช่องพิมพ์) */
class PageScroll(ctx: Context) : android.widget.ScrollView(ctx) {
    private var full = 0; private var fullW = 0
    init { isSmoothScrollingEnabled = false }   // ระบบเลื่อนตามช่องพิมพ์แบบค่อยๆ ไหล จะแย่งกับการเลื่อนลงสุดของเรา
    /** เลื่อนได้อีกกี่พิกเซล (0 = ล็อกอยู่) */
    fun range() = maxOf(0, (getChildAt(0)?.height ?: 0) - height)
    /** แป้นพิมพ์ขึ้นในหน้าที่ล็อก (เพลง) → เลื่อนลงสุด ช่องพิมพ์จะได้อยู่เหนือแถบเมนู ไม่โดนบัง · แป้นลง = กลับที่เดิม */
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (w == ow && oh > 0 && getChildAt(0) is FitCol && kotlin.math.abs(h - oh) > 140 * resources.displayMetrics.density) { val go = Runnable { scrollTo(0, if (h < oh) range() else 0) }; post(go); postDelayed(go, 150) }
    }
    override fun onMeasure(w: Int, h: Int) {
        val hh = MeasureSpec.getSize(h); val ww = MeasureSpec.getSize(w)
        if (MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) { if (ww != fullW || hh > full || full - hh < 140 * resources.displayMetrics.density) { full = hh; fullW = ww }
            (getChildAt(0) as? FitCol)?.let { if (it.room != full) { it.room = full; it.forceLayout() } } }
        super.onMeasure(w, h)
    }
}
