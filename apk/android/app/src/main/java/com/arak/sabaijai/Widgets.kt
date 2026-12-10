// Sabaijai — ชุดสี (v2.54 ธีม "ลูกแก้ว": พื้นดำ + ลูกแก้วผู้ช่วย + ปุ่มแคปซูลพาสเทล), ฟอนต์, ภาษา (ไทย/English) และชิ้นส่วนหน้าตาที่วาดเอง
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

/** โทนสีสำเร็จรูป: พื้น (hue, ความสด) · สีเด่น · โลหะ 3 ระดับ (สว่าง/กลาง/เข้ม) */
data class Tone(val key: String, val th: String, val en: String, val bgHue: Float, val bgSat: Float, val accent: Int, val metal: IntArray)

/** สีทั้งแอป — v2.57 ธีม "หน้าปัดรถหรู": พื้นแดงเลือดหมูเข้ม · ขอบโลหะทองชมพู · สีเด่นชมพูซากุระ
 *  เปลี่ยนโทนได้ (ตั้งค่า › โทนสี): โทนสำเร็จรูป หรือวงล้อสี (hue) + ความสว่างพื้น — คิดสีทั้งชุดให้เอง */
object Ui {
    var dark = true; private set
    val TONES = listOf(
        Tone("lux", "แดงเลือดหมู · ทองชมพู", "Maroon · rose gold", 338f, 1f, Color.rgb(255, 143, 179), intArrayOf(Color.rgb(247, 217, 196), Color.rgb(201, 138, 120), Color.rgb(142, 85, 72))),
        Tone("gold", "ดำ · ทอง", "Black · gold", 32f, 0.35f, Color.rgb(242, 196, 109), intArrayOf(Color.rgb(251, 231, 181), Color.rgb(212, 166, 86), Color.rgb(138, 100, 32))),
        Tone("navy", "น้ำเงิน · เงิน", "Navy · silver", 222f, 0.9f, Color.rgb(127, 184, 255), intArrayOf(Color.rgb(238, 242, 247), Color.rgb(169, 180, 194), Color.rgb(93, 104, 118))),
        Tone("red", "ดำ · แดง", "Black · red", 356f, 0.45f, Color.rgb(255, 84, 102), intArrayOf(Color.rgb(242, 208, 200), Color.rgb(176, 122, 110), Color.rgb(110, 64, 56))),
        Tone("jade", "เขียวมรกต · ทอง", "Emerald · gold", 162f, 0.8f, Color.rgb(95, 227, 176), intArrayOf(Color.rgb(246, 226, 190), Color.rgb(201, 160, 100), Color.rgb(120, 90, 50))),
        Tone("violet", "ม่วง · เงิน", "Violet · silver", 275f, 0.85f, Color.rgb(199, 160, 255), intArrayOf(Color.rgb(236, 230, 246), Color.rgb(170, 160, 190), Color.rgb(96, 86, 116))),
    )
    var bgTop = 0; private set; var bgMid = 0; private set; var bgBot = 0; private set
    var bg = Color.BLACK; private set
    var card = 0; private set; var card2 = 0; private set
    var sheet = 0; private set; var sheet2 = 0; private set
    var line = 0; private set; var line2 = 0; private set
    var key1 = 0; private set; var key2 = 0; private set          // ปุ่มนูน (บน → ล่าง)
    val ink = Color.WHITE
    var sub = 0; private set; var faint = 0; private set
    var soft = 0; private set; var chip = 0; private set
    var segInk = 0; private set
    var accent = 0; private set; var accentHi = 0; private set; var accentSoft = 0; private set
    var metal1 = 0; private set; var metal2 = 0; private set; var metal3 = 0; private set
    var champ = 0; private set                                   // ตัวหนังสือบนปุ่ม (ครีมอมสีโลหะ)
    val online = Color.rgb(95, 227, 176)
    var live = 0; private set; val liveInk = Color.WHITE
    val pause = Color.rgb(255, 178, 89); val pauseInk = Color.rgb(42, 22, 0); val pauseTitle = Color.rgb(255, 205, 150)
    val idle = Color.rgb(120, 112, 118)
    val err = Color.rgb(255, 122, 107); val errTitle = Color.rgb(255, 170, 160)
    val danger get() = Color.rgb(255, 122, 107)
    var offTop = 0; private set; var offBot = 0; private set; var offInk = 0; private set   // ปุ่มปิดคอม (แดง)
    // ชุดไล่สี 2 ระดับ (บน → ล่าง) — v2.57 ทุกชุดใช้โทนเดียวกัน (สีเด่น) ไม่ใช่พาสเทลหลายสีแล้ว
    var mint = intArrayOf(0, 0); private set
    var lilac = intArrayOf(0, 0); private set
    var sky = intArrayOf(0, 0); private set
    var pink = intArrayOf(0, 0); private set
    var peach = intArrayOf(0, 0); private set
    var capInk = 0; private set
    var toneKey = "lux"; private set

    private fun hsv(h: Float, s: Float, v: Float) = Color.HSVToColor(floatArrayOf(((h % 360f) + 360f) % 360f, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f)))
    private fun mix(a: Int, b: Int, k: Float) = Color.rgb((Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(), (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(), (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt())
    fun tone(key: String) = TONES.firstOrNull { it.key == key } ?: TONES[0]
    /** สีเด่นจากวงล้อสี (ใช้โชว์ตัวอย่างตอนลาก) */
    fun accentFor(hue: Float) = hsv(hue, 0.46f, 1f)

    fun isDark(ctx: Context): Boolean = true
    fun apply(ctx: Context) { val st = Store(ctx); compute(st.toneKey, st.toneHue, st.toneLight) }
    /** คิดสีทั้งชุด: key = โทนสำเร็จรูป ("custom" = ใช้ hue จากวงล้อ) · light 0..100 (50 = ปกติ) */
    fun compute(key: String, hue: Int, light: Int) {
        dark = true
        val t0 = tone(key)
        val custom = key == "custom" && hue >= 0
        toneKey = if (custom) "custom" else t0.key
        val h = if (custom) hue.toFloat() else t0.bgHue
        val sat = if (custom) 0.9f else t0.bgSat
        val acc = if (custom) accentFor(h) else t0.accent
        val met = if (custom) intArrayOf(hsv(h + 28f, 0.2f, 0.97f), hsv(h + 22f, 0.4f, 0.79f), hsv(h + 16f, 0.5f, 0.56f)) else t0.metal
        val k = 0.6f + 0.8f * (light.coerceIn(0, 100) / 100f)   // 0.6 … 1.4
        fun bgc(s: Float, v: Float) = hsv(h, s * sat, v * k)
        bgTop = bgc(0.65f, 0.23f); bgMid = bgc(0.6f, 0.10f); bgBot = bgc(0.5f, 0.045f); bg = bgBot
        card = bgc(0.55f, 0.15f); card2 = bgc(0.55f, 0.085f); sheet = card; sheet2 = card2
        key1 = bgc(0.5f, 0.23f); key2 = bgc(0.5f, 0.11f)
        chip = bgc(0.6f, 0.17f); soft = bgc(0.55f, 0.06f)
        line = Color.argb(110, Color.red(met[1]), Color.green(met[1]), Color.blue(met[1])); line2 = bgc(0.45f, 0.24f)
        accent = acc; accentHi = mix(acc, Color.WHITE, 0.62f); accentSoft = withAlpha(acc, 46); live = acc
        metal1 = met[0]; metal2 = met[1]; metal3 = met[2]
        champ = mix(met[0], Color.WHITE, 0.25f)
        sub = withAlpha(champ, 190); faint = withAlpha(champ, 130)
        segInk = hsv(h, 0.8f, 0.17f)
        offTop = Color.rgb(107, 21, 48); offBot = Color.rgb(46, 8, 20); offInk = Color.rgb(255, 208, 220)
        val g = intArrayOf(accentHi, acc)
        mint = g; lilac = g; sky = g; pink = g; peach = g
        capInk = segInk
    }
    init { compute("lux", -1, 50) }
    fun withAlpha(c: Int, a: Int) = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))
    fun grad(c: IntArray, r: Float, o: GradientDrawable.Orientation = GradientDrawable.Orientation.TOP_BOTTOM) = GradientDrawable(o, c).apply { cornerRadius = r }

    // ฟอนต์ (ฝังในแอป อยู่ใน assets/fonts — สัญญาอนุญาต OFL): Kanit = หัวข้อ/ปุ่ม · IBM Plex Sans Thai = ตัวหนังสือเล็ก · Chonburi = ชื่อแอป
    private var fr: Typeface? = null; private var fm: Typeface? = null; private var fb: Typeface? = null; private var fl: Typeface? = null
    private fun load(ctx: Context) {
        if (fr != null) return
        try {
            fr = Typeface.createFromAsset(ctx.assets, "fonts/plexthai_regular.ttf")
            fm = Typeface.createFromAsset(ctx.assets, "fonts/kanit_medium.ttf")
            fb = Typeface.createFromAsset(ctx.assets, "fonts/kanit_semibold.ttf")
            fl = Typeface.createFromAsset(ctx.assets, "fonts/chonburi.ttf")
        } catch (_: Exception) {}
    }
    fun font(ctx: Context, weight: Int = 400): Typeface { load(ctx); return (when { weight >= 600 -> fb; weight >= 500 -> fm; else -> fr }) ?: Typeface.DEFAULT }
    fun logo(ctx: Context): Typeface { load(ctx); return fl ?: Typeface.DEFAULT_BOLD }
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

/** v2.57 หน้าปัดรถหรู (แทนลูกแก้ว): แตะ = คุย/สั่ง · ขอบโลหะ + ขีดหน้าปัด + เส้นโค้งสีเด่นวิ่งตามเสียงพูด · ปุ่มกลางมีไมค์ + ข้อความ */
class MicButton(ctx: Context) : View(ctx) {
    var fill = Ui.live; set(v) { field = v; invalidate() }
    var iconColor = Color.WHITE; set(v) { field = v; invalidate() }
    var level = 0f; set(v) { field = v; invalidate() }
    var glow = false; set(v) { field = v; invalidate() }
    var label = ""; set(v) { if (field != v) { field = v; invalidate() } }
    var sub = ""; set(v) { if (field != v) { field = v; invalidate() } }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = Color.WHITE; typeface = Ui.font(ctx, 600) }
    private val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Ui.font(ctx, 400) }
    private var lastT = 0L; private var lvS = 0f; private var t0 = System.currentTimeMillis()
    private var faceSh: Shader? = null; private var rimSh: Shader? = null; private var btnSh: Shader? = null; private var arcSh: Shader? = null; private var shineSh: Shader? = null
    private var R = 0f; private var cx = 0f; private var cy = 0f
    private val ov = RectF(); private val m = android.graphics.Matrix(); private val tmp = Path()
    private val petal = Path().apply { moveTo(0f, 0f); cubicTo(-5f, -3f, -7f, -10f, -4f, -14f); lineTo(0f, -12f); lineTo(4f, -14f); cubicTo(7f, -10f, 5f, -3f, 0f, 0f); close() }
    init { contentDescription = L.t("แตะแล้วพูด", "Tap and talk") }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val s = min(w, h).toFloat(); cx = w / 2f; cy = h / 2f; R = s * 0.48f
        faceSh = RadialGradient(cx, cy - R * 0.2f, R, intArrayOf(Ui.card, Ui.bgBot), null, Shader.TileMode.CLAMP)
        rimSh = android.graphics.SweepGradient(cx, cy, intArrayOf(Ui.metal1, Ui.metal2, Ui.metal1, Ui.metal3, Ui.metal1, Ui.metal2, Ui.metal1), null)
        btnSh = RadialGradient(cx, cy - R * 0.36f, R * 0.85f, intArrayOf(mix(Ui.bgTop, Ui.accent, 0.32f), Ui.bgTop, Ui.bgBot), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        arcSh = android.graphics.SweepGradient(cx, cy, intArrayOf(Ui.accent, Ui.accentHi, Ui.accent), floatArrayOf(0f, 0.75f, 1f)).also { val mm = android.graphics.Matrix(); mm.setRotate(130f, cx, cy); it.setLocalMatrix(mm) }
        shineSh = RadialGradient(cx, cy - R * 0.42f, R * 0.4f, intArrayOf(Color.argb(70, 255, 255, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
    }
    private fun mix(a: Int, b: Int, k: Float) = Color.rgb((Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(), (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(), (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt())
    override fun onDraw(c: Canvas) {
        if (R <= 0f) return
        val now = System.currentTimeMillis(); lastT = now
        val d = resources.displayMetrics.density
        lvS += ((if (glow) sqrt(level.coerceIn(0f, 1f)) else 0f) - lvS) * 0.3f
        // หน้าปัด + ขอบโลหะ
        p.style = Paint.Style.FILL; p.shader = faceSh; c.drawCircle(cx, cy, R, p)
        p.shader = rimSh; p.style = Paint.Style.STROKE; p.strokeWidth = R * 0.035f; c.drawCircle(cx, cy, R - p.strokeWidth / 2, p)
        p.shader = null; p.color = Color.argb(140, 0, 0, 0); p.strokeWidth = 1.5f * d; c.drawCircle(cx, cy, R * 0.95f, p)
        // ขีดหน้าปัด (เล็ก 72 · ใหญ่ทุก 9)
        p.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 72) {
            val big = i % 9 == 0; val ang = Math.toRadians(i * 5.0 - 90)
            val r1 = R * 0.9f; val r0 = r1 - R * (if (big) 0.085f else 0.04f)
            p.strokeWidth = if (big) 2.6f * d else 1.1f * d; p.color = Ui.withAlpha(Ui.champ, if (big) 190 else 70)
            c.drawLine(cx + cos(ang).toFloat() * r0, cy + sin(ang).toFloat() * r0, cx + cos(ang).toFloat() * r1, cy + sin(ang).toFloat() * r1, p)
        }
        // รางโค้ง + เส้นโค้งสีเด่น (พร้อม = หายใจช้าๆ · ฟัง = วิ่งตามเสียง)
        val ra = R * 0.74f; ov.set(cx - ra, cy - ra, cx + ra, cy + ra)
        p.strokeWidth = R * 0.055f; p.color = Color.argb(22, 255, 255, 255); c.drawArc(ov, 135f, 270f, false, p)
        val breath = 0.5f + 0.5f * sin((now - t0) / 900.0).toFloat()
        val k = if (glow) (0.22f + 0.78f * lvS) else (0.36f + 0.12f * breath)
        p.shader = arcSh; p.alpha = 70; p.strokeWidth = R * 0.12f; c.drawArc(ov, 135f, 270f * k, false, p)
        p.alpha = 255; p.strokeWidth = R * 0.055f; c.drawArc(ov, 135f, 270f * k, false, p); p.shader = null
        p.strokeWidth = 1.3f * d; p.color = Ui.withAlpha(Ui.metal2, 170); c.drawCircle(cx, cy, R * 0.66f, p)
        // ปุ่มกลาง
        val rb = R * 0.58f * (if (glow) 1f + 0.03f * lvS else 1f)
        if (glow) { p.style = Paint.Style.STROKE; p.color = Ui.withAlpha(Ui.accent, (90 + 120 * lvS).toInt()); p.strokeWidth = R * 0.05f; c.drawCircle(cx, cy, rb + R * 0.03f, p) }
        p.style = Paint.Style.FILL; p.shader = btnSh; c.drawCircle(cx, cy, rb, p); p.shader = shineSh; c.drawCircle(cx, cy, rb, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.4f * d; p.color = Ui.metal2; c.drawCircle(cx, cy, rb, p)
        // ไอคอนไมค์
        val (st, _) = Icons.get("mic")
        if (st != null) { val sz = rb * 0.62f; val kk = sz / 24f; m.setScale(kk, kk); m.postTranslate(cx - sz / 2, cy - rb * 0.62f); tmp.set(st); tmp.transform(m)
            p.color = iconColor; p.strokeWidth = 2f * kk; p.strokeJoin = Paint.Join.ROUND; c.drawPath(tmp, p) }
        p.style = Paint.Style.FILL
        // ข้อความ (ย่อให้พอดีปุ่ม)
        if (label.isNotEmpty()) { tp.textSize = rb * 0.24f; val w = tp.measureText(label); if (w > rb * 1.7f) tp.textSize *= rb * 1.7f / w; c.drawText(label, cx, cy + rb * 0.32f, tp) }
        if (sub.isNotEmpty()) { sp.textSize = rb * 0.15f; sp.color = Ui.accentHi; val w = sp.measureText(sub); if (w > rb * 1.6f) sp.textSize *= rb * 1.6f / w; c.drawText(sub, cx, cy + rb * 0.56f, sp) }
        // ดอกซากุระเล็กล่างหน้าปัด
        c.save(); c.translate(cx, cy + R * 0.86f); val fs = R * 0.0085f; c.scale(fs, fs); p.color = Ui.accent
        for (i in 0 until 5) { c.save(); c.rotate(i * 72f); c.drawPath(petal, p); c.restore() }
        p.color = Color.rgb(255, 233, 168); c.drawCircle(0f, 0f, 2.4f, p); c.restore()
        if (isShown) postInvalidateOnAnimation()
    }
    override fun onVisibilityChanged(v: View, vis: Int) { super.onVisibilityChanged(v, vis); if (vis == VISIBLE) invalidate() }
}

/** v2.57 วงล้อสี: ลากรอบวงเลือกสีหลัก (เห็นสีที่เลือกตรงกลางทันที) · ปล่อยนิ้ว = ใช้สีนั้นทั้งแอป */
class HueWheel(ctx: Context, hue: Int, private val pick: (Int) -> Unit) : View(ctx) {
    var hue = if (hue < 0) 338 else hue; private set
    var picked = hue >= 0
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Ui.font(ctx, 500) }
    private var sh: Shader? = null
    init { isClickable = true; contentDescription = L.t("วงล้อสี", "Color wheel") }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val cols = IntArray(13) { Color.HSVToColor(floatArrayOf((it * 30f + 90f) % 360f, 0.55f, 1f)) }
        sh = android.graphics.SweepGradient(w / 2f, h / 2f, cols, null)
    }
    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat(); val cx = width / 2f; val cy = height / 2f; val d = resources.displayMetrics.density
        val thick = s * 0.13f; val rr = s / 2 - thick / 2 - 4 * d
        p.style = Paint.Style.STROKE; p.strokeWidth = thick; p.shader = sh; c.drawCircle(cx, cy, rr, p); p.shader = null
        // ปุ่มจับบนวง (ตำแหน่งสีที่เลือก) — SweepGradient เริ่มที่ 3 นาฬิกา (สี hue 90) วนตามเข็ม
        val ang = Math.toRadians(((hue - 90 + 360) % 360).toDouble())
        val kx = cx + cos(ang).toFloat() * rr; val ky = cy + sin(ang).toFloat() * rr
        p.style = Paint.Style.FILL; p.color = Ui.accentFor(hue.toFloat()); c.drawCircle(kx, ky, thick * 0.62f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3 * d; p.color = Color.WHITE; c.drawCircle(kx, ky, thick * 0.62f, p)
        // ตรงกลาง = สีที่เลือก
        p.style = Paint.Style.FILL; p.color = Ui.accentFor(hue.toFloat()); c.drawCircle(cx, cy, rr - thick * 1.1f, p)
        tp.color = Color.argb(220, 30, 10, 20); tp.textSize = s * 0.075f
        c.drawText(L.t("ลากรอบวง", "Drag around"), cx, cy - s * 0.01f, tp); c.drawText(L.t("ปล่อย = ใช้สีนี้", "Lift = use it"), cx, cy + s * 0.08f, tp)
    }
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        val dx = e.x - width / 2f; val dy = e.y - height / 2f
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                if (dx * dx + dy * dy > 16f) { hue = ((Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())) + 90 + 360) % 360).toInt(); invalidate() }
            }
            android.view.MotionEvent.ACTION_UP -> { parent?.requestDisallowInterceptTouchEvent(false); picked = true; performClick(); pick(hue) }
            android.view.MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
}

/** ปุ่มเล่น/หยุด: วงกลมสีเด่นเรืองแสง (v2.57) */
class FlowerBtn(ctx: Context) : View(ctx) {
    var playing = false; set(v) { if (field != v) { field = v; invalidate() } }
    var pcMode = false; set(v) { if (field != v) { field = v; invalidate() } }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var sh: Shader? = null
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { val r = min(w, h) * 0.42f; sh = RadialGradient(w / 2f - r * 0.1f, h / 2f - r * 0.4f, r * 1.3f, intArrayOf(Ui.accentHi, Ui.accent, Ui.withAlpha(Ui.accent, 255)), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP) }
    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = min(width, height) * 0.42f
        p.shader = null; p.style = Paint.Style.FILL; p.color = Ui.withAlpha(Ui.accent, 60); c.drawCircle(cx, cy, r * 1.12f, p)
        p.shader = sh; c.drawCircle(cx, cy, r, p); p.shader = null; p.color = Ui.segInk
        val u = r / 9f
        if (playing && !pcMode) { c.drawRoundRect(RectF(cx - 3.6f * u, cy - 4.5f * u, cx - 1.1f * u, cy + 4.5f * u), u * 0.6f, u * 0.6f, p); c.drawRoundRect(RectF(cx + 1.1f * u, cy - 4.5f * u, cx + 3.6f * u, cy + 4.5f * u), u * 0.6f, u * 0.6f, p) }
        else { val path = Path(); path.moveTo(cx - 2.8f * u, cy - 4.8f * u); path.lineTo(cx + 4.8f * u, cy); path.lineTo(cx - 2.8f * u, cy + 4.8f * u); path.close(); c.drawPath(path, p) }
    }
}

/** สวิตช์เปิด/ปิดแบบแคปซูล (v2.57: เปิด = สีเด่น · ปุ่มกลมโลหะ) */
class Toggle(ctx: Context, on: Boolean, private val pick: (Boolean) -> Unit) : View(ctx) {
    var on = on; private set
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var anim = if (on) 1f else 0f
    init { isClickable = true; setOnClickListener { this.on = !this.on; invalidate(); pick(this.on) } }
    override fun onMeasure(w: Int, h: Int) { val d = resources.displayMetrics.density; setMeasuredDimension((60 * d).toInt(), (48 * d).toInt()) }
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density; val target = if (on) 1f else 0f
        anim += (target - anim) * 0.35f; if (kotlin.math.abs(target - anim) > 0.01f) postInvalidateOnAnimation() else anim = target
        val w = 56 * d; val h = 32 * d; val l = (width - w) / 2f; val t = (height - h) / 2f; val o = RectF(l, t, l + w, t + h)
        p.shader = null; p.style = Paint.Style.FILL; p.color = Ui.soft; c.drawRoundRect(o, h / 2, h / 2, p)
        if (anim > 0f) { p.shader = LinearGradient(0f, t, 0f, t + h, Ui.accentHi, Ui.accent, Shader.TileMode.CLAMP); p.alpha = (255 * anim).toInt(); c.drawRoundRect(o, h / 2, h / 2, p); p.alpha = 255; p.shader = null }
        p.style = Paint.Style.STROKE; p.strokeWidth = d; p.color = Ui.line; c.drawRoundRect(o, h / 2, h / 2, p); p.style = Paint.Style.FILL
        val kr = h / 2 - 3.5f * d; val kx = l + h / 2 + (w - h) * anim; val ky = t + h / 2
        p.color = Color.argb(90, 0, 0, 0); c.drawCircle(kx, ky + 1.5f * d, kr, p)
        p.shader = RadialGradient(kx - kr * 0.3f, ky - kr * 0.4f, kr * 1.4f, intArrayOf(Ui.metal1, Ui.metal2, Ui.metal3), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP); c.drawCircle(kx, ky, kr, p); p.shader = null
    }
}

/** วงแหวนสองชั้นของ Claude (รอบนี้ · สัปดาห์) — สีตามค่า เขียว → ส้ม → แดง */
class Rings(ctx: Context) : View(ctx) {
    var s = -1; var w = -1
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = Ui.sub; typeface = Ui.font(ctx, 500) }
    fun set(a: Int, b: Int) { if (a != s || b != w) { s = a; w = b; invalidate() } }
    private fun col(v: Int) = when { v < 50 -> Ui.online; v < 80 -> Ui.pause; else -> Ui.err }
    override fun onDraw(c: Canvas) {
        val sz = min(width, height).toFloat(); val cx = width / 2f; val cy = height / 2f; val sw = sz * 0.10f
        fun ring(rr: Float, v: Int) {
            val o = RectF(cx - rr, cy - rr, cx + rr, cy + rr)
            p.strokeWidth = sw; p.color = Ui.chip; c.drawArc(o, 0f, 360f, false, p)
            if (v > 0) { p.color = col(v); c.drawArc(o, -90f, 360f * v.coerceIn(0, 100) / 100f, false, p) }
        }
        ring(sz / 2 - sw / 2 - 1, w); ring(sz / 2 - sw * 1.75f - 1, s)
        tp.textSize = sz * 0.12f; c.drawText(L.t("ใช้ไป", "used"), cx, cy + tp.textSize * 0.35f, tp)
    }
}

/** พื้นหลังทั้งแอป (v2.57): แสงแดงเลือดหมูตรงกลางบน → เข้มลงขอบ (ตามโทนสีที่เลือก) */
class OrbBg : android.graphics.drawable.Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val made = Ui.bgTop
    override fun onBoundsChange(b: android.graphics.Rect) {
        p.shader = RadialGradient(b.width() / 2f, b.height() * 0.3f, maxOf(b.width(), b.height()) * 0.75f, intArrayOf(Ui.bgTop, Ui.bgMid, Ui.bgBot), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    }
    override fun draw(c: Canvas) { c.drawColor(Ui.bgBot); c.drawRect(bounds, p) }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.OPAQUE
}
