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

/** สีทั้งแอป — v2.54 ธีมลูกแก้ว (พื้นดำสนิท · การ์ดเทาเข้ม · ปุ่มแคปซูลพาสเทล) — เรียก Ui.apply() ก่อนสร้างหน้าจอ */
object Ui {
    var dark = true; private set
    val bg = Color.BLACK
    val card = Color.rgb(25, 24, 30); val card2 = Color.rgb(17, 16, 21)
    val sheet = Color.rgb(29, 28, 34); val sheet2 = Color.rgb(15, 15, 18)
    val line = Color.rgb(44, 43, 51); val line2 = Color.rgb(36, 35, 42)
    val ink = Color.WHITE; val sub = Color.rgb(165, 165, 176); val faint = Color.rgb(123, 123, 134)
    val soft = Color.rgb(15, 15, 18)          // ราง/ช่องพิมพ์
    val chip = Color.rgb(38, 37, 44)          // แถบแท็บ / ปุ่มรอง
    val segInk = Color.rgb(42, 16, 32)        // ตัวหนังสือบนปุ่มชมพู
    val accent = Color.rgb(255, 173, 199)     // ชมพูหลัก
    val accentHi = Color.rgb(255, 214, 226)
    val accentSoft = Color.argb(46, 255, 173, 199)
    val online = Color.rgb(127, 240, 180)
    val live = Color.rgb(255, 159, 191); val liveInk = Color.WHITE
    val pause = Color.rgb(255, 178, 89); val pauseInk = Color.rgb(42, 22, 0); val pauseTitle = Color.rgb(255, 205, 150)
    val idle = Color.rgb(110, 108, 122)
    val err = Color.rgb(255, 122, 107); val errTitle = Color.rgb(255, 170, 160)
    val danger get() = Color.rgb(255, 122, 107)
    // ปุ่มแคปซูลพาสเทล (บน → ล่าง)
    val mint = intArrayOf(Color.rgb(196, 255, 224), Color.rgb(127, 232, 177))
    val lilac = intArrayOf(Color.rgb(216, 204, 255), Color.rgb(165, 146, 255))
    val sky = intArrayOf(Color.rgb(191, 234, 255), Color.rgb(113, 200, 255))
    val pink = intArrayOf(Color.rgb(255, 214, 226), Color.rgb(255, 173, 199))
    val peach = intArrayOf(Color.rgb(255, 214, 168), Color.rgb(255, 178, 89))
    val capInk = Color.rgb(20, 18, 24)

    fun isDark(ctx: Context): Boolean = true
    fun apply(ctx: Context) { dark = true }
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

/** ลูกแก้วผู้ช่วย (แทนปุ่มไมค์เดิม): แตะ = คุย/สั่ง · ฟังอยู่ = สว่างขึ้น + วงคลื่นเสียงรอบลูกแก้วตามเสียงพูด */
class MicButton(ctx: Context) : View(ctx) {
    var fill = Ui.live; set(v) { field = v; invalidate() }
    var iconColor = Ui.liveInk; set(v) { field = v; invalidate() }
    var level = 0f; set(v) { field = v; invalidate() }
    var glow = false; set(v) { field = v; invalidate() }
    var label = ""; set(v) { if (field != v) { field = v; invalidate() } }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = Color.WHITE; typeface = Ui.font(ctx, 500) }
    private var spin = 0f; private var lastT = 0L; private var lvS = 0f
    private var glowSh: Shader? = null; private var baseSh: Shader? = null; private var shineSh: Shader? = null
    private val blobs = ArrayList<Triple<Float, Float, Shader>>()   // จุดศูนย์กลาง (เทียบกลางลูกแก้ว) + สี
    private var r = 0f; private var cx = 0f; private var cy = 0f
    private val clip = Path()
    private val noise = FloatArray(72) { (Math.random() * 0.6 + 0.4).toFloat() }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val s = min(w, h).toFloat(); cx = w / 2f; cy = h / 2f; r = s * 0.36f
        glowSh = RadialGradient(cx, cy, s * 0.5f, intArrayOf(Color.argb(105, 140, 100, 255), Color.argb(40, 255, 140, 190), Color.TRANSPARENT), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        baseSh = RadialGradient(cx, cy + r * 0.2f, r * 1.1f, intArrayOf(Color.rgb(42, 31, 138), Color.rgb(13, 8, 48)), null, Shader.TileMode.CLAMP)
        blobs.clear()
        fun b(dx: Float, dy: Float, rr: Float, col: Int) = blobs.add(Triple(dx * r, dy * r, RadialGradient(0f, 0f, rr * r, intArrayOf(col, Ui.withAlpha(col, 0)), null, Shader.TileMode.CLAMP)))
        b(-0.35f, -0.25f, 0.95f, Color.rgb(92, 200, 255)); b(0.42f, -0.05f, 0.9f, Color.rgb(255, 156, 194))
        b(0.05f, 0.55f, 0.85f, Color.rgb(255, 167, 94)); b(0.0f, 0.05f, 0.7f, Color.rgb(155, 107, 255))
        shineSh = RadialGradient(0f, 0f, r * 0.55f, intArrayOf(Color.argb(190, 255, 255, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        clip.reset(); clip.addCircle(cx, cy, r, Path.Direction.CW)
    }
    override fun onDraw(c: Canvas) {
        if (r <= 0f) return
        val now = System.currentTimeMillis(); val dt = if (lastT == 0L) 0f else ((now - lastT) / 1000f).coerceAtMost(0.1f); lastT = now
        spin = (spin + dt * (if (glow) 60f else 24f)) % 360f
        lvS += ((if (glow) sqrt(level.coerceIn(0f, 1f)) else 0f) - lvS) * 0.35f
        val grow = 1f + (if (glow) 0.04f + 0.05f * lvS else 0f)
        p.shader = glowSh; p.style = Paint.Style.FILL; p.alpha = if (glow) 255 else 200
        c.drawCircle(cx, cy, min(width, height) / 2f, p); p.alpha = 255
        // วงคลื่นเสียง (ตอนฟัง)
        if (glow) {
            p.shader = null; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = r * 0.035f
            val n = noise.size
            for (i in 0 until n) {
                val a = Math.toRadians((i * 360.0 / n) + spin * 0.3); val wob = (0.5f + 0.5f * sin(now / 180.0 + i * 0.9).toFloat())
                val len = r * (0.05f + 0.20f * lvS * noise[i] * (0.5f + wob))
                val r0 = r * grow + r * 0.08f
                p.color = if (i % 3 == 0) Color.argb(230, 255, 183, 204) else Color.argb(200, 255, 255, 255)
                c.drawLine(cx + cos(a).toFloat() * r0, cy + sin(a).toFloat() * r0, cx + cos(a).toFloat() * (r0 + len), cy + sin(a).toFloat() * (r0 + len), p)
            }
            p.style = Paint.Style.FILL
        }
        c.save(); c.scale(grow, grow, cx, cy)
        c.save(); c.clipPath(clip)
        p.shader = baseSh; c.drawCircle(cx, cy, r, p)
        c.save(); c.rotate(spin, cx, cy)
        for ((dx, dy, sh) in blobs) { c.save(); c.translate(cx + dx, cy + dy); p.shader = sh; c.drawCircle(0f, 0f, r * 1.0f, p); c.restore() }
        c.restore()
        // เงามืดด้านล่าง + แสงสะท้อน
        p.shader = LinearGradient(0f, cy, 0f, cy + r, Color.TRANSPARENT, Color.argb(90, 0, 0, 0), Shader.TileMode.CLAMP); c.drawCircle(cx, cy, r, p)
        c.save(); c.translate(cx - r * 0.32f, cy - r * 0.55f); c.rotate(-18f); c.scale(1f, 0.56f); p.shader = shineSh; c.drawCircle(0f, 0f, r * 0.55f, p); c.restore()
        c.restore()
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.012f; p.color = Color.argb(80, 255, 255, 255); c.drawCircle(cx, cy, r - p.strokeWidth, p); p.style = Paint.Style.FILL
        // แท่งคลื่นเสียงกลางลูกแก้ว + ป้าย
        p.color = iconColor; p.strokeCap = Paint.Cap.ROUND
        val bw = r * 0.04f; val hs = floatArrayOf(0.10f, 0.18f, 0.26f, 0.16f, 0.09f)
        for (i in 0..4) {
            val k = if (glow) (0.45f + 0.9f * lvS * noise[((i * 7 + now / 90) % noise.size).toInt()]) else (0.75f + 0.25f * sin(now / 400.0 + i).toFloat())
            val h = r * hs[i] * k; val x = cx + (i - 2) * bw * 2.2f; val yc = cy + r * 0.05f
            c.drawRoundRect(RectF(x - bw / 2, yc - h / 2, x + bw / 2, yc + h / 2), bw / 2, bw / 2, p)
        }
        if (label.isNotEmpty()) {
            tp.textSize = r * 0.145f; tp.setShadowLayer(r * 0.05f, 0f, r * 0.02f, Color.argb(130, 0, 0, 0))
            c.drawText(label, cx, cy + r * 0.42f, tp)
        }
        c.restore()
        if (isShown) postInvalidateOnAnimation() else lastT = 0L
    }
    override fun onVisibilityChanged(v: View, vis: Int) { super.onVisibilityChanged(v, vis); if (vis == VISIBLE) { lastT = 0L; invalidate() } }
}

/** ปุ่มเล่น/หยุดรูปดอกไม้ชมพู (สี่เหลี่ยมมนสองชั้นหมุน 45°) */
class FlowerBtn(ctx: Context) : View(ctx) {
    var playing = false; set(v) { if (field != v) { field = v; invalidate() } }
    var pcMode = false; set(v) { if (field != v) { field = v; invalidate() } }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var sh: Shader? = null
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { sh = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), Ui.accentHi, Color.rgb(255, 159, 191), Shader.TileMode.CLAMP) }
    override fun onDraw(c: Canvas) {
        val s = min(width, height) * 0.80f; val cx = width / 2f; val cy = height / 2f; val h = s / 2f * 0.86f
        p.shader = sh; p.style = Paint.Style.FILL
        for (rot in floatArrayOf(0f, 45f)) { c.save(); c.rotate(rot, cx, cy); c.drawRoundRect(RectF(cx - h, cy - h, cx + h, cy + h), h * 0.64f, h * 0.64f, p); c.restore() }
        p.shader = null; p.color = Ui.segInk
        val u = s / 24f
        if (playing && !pcMode) { p.style = Paint.Style.FILL; c.drawRoundRect(RectF(cx - 4.2f * u, cy - 5.5f * u, cx - 1.4f * u, cy + 5.5f * u), u, u, p); c.drawRoundRect(RectF(cx + 1.4f * u, cy - 5.5f * u, cx + 4.2f * u, cy + 5.5f * u), u, u, p) }
        else { val path = Path(); path.moveTo(cx - 3.2f * u, cy - 5.8f * u); path.lineTo(cx + 5.6f * u, cy); path.lineTo(cx - 3.2f * u, cy + 5.8f * u); path.close(); c.drawPath(path, p) }
    }
}

/** สวิตช์เปิด/ปิดแบบแคปซูล (เขียว = เปิด) */
class Toggle(ctx: Context, on: Boolean, private val pick: (Boolean) -> Unit) : View(ctx) {
    var on = on; private set
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var anim = if (on) 1f else 0f
    init { isClickable = true; setOnClickListener { this.on = !this.on; invalidate(); pick(this.on) } }
    override fun onMeasure(w: Int, h: Int) { val d = resources.displayMetrics.density; setMeasuredDimension((54 * d).toInt(), (48 * d).toInt()) }
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density; val target = if (on) 1f else 0f
        anim += (target - anim) * 0.35f; if (kotlin.math.abs(target - anim) > 0.01f) postInvalidateOnAnimation() else anim = target
        val w = 52 * d; val h = 30 * d; val l = (width - w) / 2f; val t = (height - h) / 2f
        p.shader = null; p.color = Ui.chip; c.drawRoundRect(RectF(l, t, l + w, t + h), h / 2, h / 2, p)
        if (anim > 0f) { p.shader = LinearGradient(0f, t, 0f, t + h, Ui.mint[0], Ui.mint[1], Shader.TileMode.CLAMP); p.alpha = (255 * anim).toInt(); c.drawRoundRect(RectF(l, t, l + w, t + h), h / 2, h / 2, p); p.alpha = 255; p.shader = null }
        val kr = h / 2 - 3 * d; val kx = l + h / 2 + (w - h) * anim
        p.color = Color.argb(60, 0, 0, 0); c.drawCircle(kx, t + h / 2 + d, kr, p)
        p.color = if (anim > 0.5f) Color.WHITE else Color.rgb(140, 139, 150); c.drawCircle(kx, t + h / 2, kr, p)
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

/** พื้นหลังทั้งแอป: ดำสนิท + แสงม่วงชมพูจางๆ ด้านบน (อยู่กับที่) */
class OrbBg : android.graphics.drawable.Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onBoundsChange(b: android.graphics.Rect) {
        p.shader = RadialGradient(b.width() / 2f, b.height() * 0.16f, b.width() * 0.85f, intArrayOf(Color.argb(70, 120, 80, 255), Color.argb(26, 255, 120, 180), Color.TRANSPARENT), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
    }
    override fun draw(c: Canvas) { c.drawColor(Color.BLACK); c.drawRect(bounds, p) }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.OPAQUE
}
