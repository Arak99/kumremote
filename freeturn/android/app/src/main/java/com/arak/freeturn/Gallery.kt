package com.arak.freeturn

import android.app.Activity
import android.content.ContentUris
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.view.*
import android.widget.*
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlin.math.abs

/** ตารางรูป: แตะรูป = เปิดเลย · แตะวงกลมมุมขวาบน = ติ๊กเข้าชุด 1 2 3 · กดค้างแล้วลาก = ติ๊กหลายไฟล์ · 3 แท็บ: ทุกรูป · เปิดล่าสุด · อัลบั้ม */
class Gallery(private val a: Activity, private val sets: Sets, private val face: Typeface, private val thin: Typeface, private val onPick: (Uri, Cell?) -> Unit, private val onRecent: (Sets.One, ImageView?) -> Unit) {
    class Photo(val id: Long, val album: Long, val date: Long = 0, var day: Int = 0, val video: Boolean = false, val dur: Long = 0, val name: String = "")
    private var vids = setOf<Long>()
    private val den = a.resources.displayMetrics.density
    /** กดค้างแล้วลาก = ติ๊กทุกไฟล์ตั้งแต่จุดเริ่มถึงนิ้ว · ที่ติ๊กไว้ก่อนแล้วยังอยู่เสมอ · ลากย้อนกลับ = เลิกติ๊กเฉพาะที่เพิ่งเพิ่ม · ชิดขอบบนล่างเลื่อนเอง */
    inner class Grid : GridView(a) {
        private var from = -1; private var to = -1; private var base = listOf<Long>(); private var fresh = false; private var told = false; private var fx = 0f; private var fy = 0f
        val sweeping get() = from >= 0
        /** i = ลำดับไฟล์ ไม่ใช่ลำดับช่อง */
        fun begin(i: Int): Boolean { if (inRecent || i !in shown.indices || grip || lid || pin || slide) return false; from = i; to = -1; base = ArrayList(picked); fresh = true; told = false; parent?.requestDisallowInterceptTouchEvent(true); reach(i); return true }
        private fun reach(i: Int) { if (i == to || i !in shown.indices || from !in shown.indices) return; to = i
            val add = (if (i >= from) from..i else from downTo i).map { shown[it].id }.filter { it !in base }; val room = MAX - base.size
            picked.clear(); picked += base; picked += add.take(room); if (add.size > room && !told) { told = true; onFull() }; remark(); onChange() }
        private fun under(x: Float, y: Float): Int { val p = pointToPosition(x.coerceIn(1f, maxOf(1f, width - 2f)).toInt(), y.coerceIn(1f, maxOf(1f, height - 2f)).toInt()); return if (p == AdapterView.INVALID_POSITION) -1 else near(p) }
        private fun follow() { val i = under(fx, fy); if (i >= 0) reach(i) }
        private val roll = object : Runnable { override fun run() { if (!sweeping) return; val e = 56 * den; val v = if (fy < e) fy - e else if (fy > height - e) fy - height + e else 0f
            if (v != 0f) { scrollListBy((v.coerceIn(-e, e) * .22f).toInt()); follow() }; postOnAnimation(this) } }
        private fun finish() { from = -1; to = -1; removeCallbacks(roll) }

        // ---- จัดช่อง: หัวข้อวันกินทั้งแถว ท้ายวันเติมช่องว่างให้เต็มแถว · สูงของทุกแถวรู้ล่วงหน้า แถบเลื่อนจึงตรงที่เสมอ
        var cols = 3; private set; private var wide = 0; private val gap = (3 * den).toInt(); private val cell get() = (wide - gap * (cols - 1)) / cols
        private var tops = intArrayOf(0)
        private fun count(w: Int): Int { val n = maxOf(3, ((w + gap) / (112 * den + gap)).toInt()); return if (inRecent) n else when (zoom) { 0 -> maxOf(2, n * 2 / 3); 2 -> n * 5 / 3; 3 -> n * 7 / 3; 4 -> n * 10 / 3; else -> n } }
        private fun tile() { val n = cells; val l = ArrayList<Int>(n + n / 2); secs.clear()
            if (inRecent) for (i in 0 until n) l += i
            else { var i = 0; while (i < n) { val k = key(shown[i]); var j = i; while (j < n && key(shown[j]) == k) j++; val q = secs.size; secs += Sec(k, j - i, l.size / cols); for (c in 0 until cols) l += -2 - q; for (x in i until j) l += x; while (l.size % cols != 0) l += -1; i = j } }
            slots = l.toIntArray(); val rows = (slots.size + cols - 1) / cols; tops = IntArray(rows + 1); var y = 0; for (r in 0 until rows) { tops[r] = y; y += (if (slots[r * cols] <= -2) headH else cell) + gap }; tops[rows] = y }
        /** จัดใหม่ทั้งหมด (ข้อมูล ขนาดช่อง หรือความกว้างจอเปลี่ยน) */
        fun relay() { if (wide > 0) cols = count(wide); tile(); numColumns = cols; adapter0.notifyDataSetChanged(); invalidate() }
        override fun onMeasure(w: Int, h: Int) { val z = MeasureSpec.getSize(w); if (z > 0 && z != wide) { val k = anchor(); wide = z; relay(); hold(k) }; super.onMeasure(w, h) }
        private val end get() = maxOf(0, (tops.lastOrNull() ?: 0) - gap - height)
        val offset get() = if (childCount == 0) 0 else tops[(firstVisiblePosition / cols).coerceIn(0, tops.size - 1)] - getChildAt(0).top
        private var jump = -1
        /** เลื่อนไปที่ระยะนี้จากบนสุดทันที */
        fun go(y: Int) { smoothScrollBy(0, 0); val t = y.coerceAtLeast(0); if (slots.isEmpty()) { jump = -1; return }
            val d = t.coerceAtMost(end) - offset; if (jump < 0 && !isLayoutRequested && childCount > 0 && abs(d) < height) { scrollListBy(d); return }
            jump = t; var r = tops.binarySearch(t); if (r < 0) r = -r - 2; setSelection((r * cols).coerceIn(0, slots.size - 1)) }
        override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(ch, l, t, r, b); if (jump < 0 || childCount == 0 || height == 0) return
            val y = jump.coerceAtMost(end); jump = -1; for (k in 1..6) { val d = y - offset; if (d == 0) break; scrollListBy(d) } }
        /** รูปที่อยู่บนสุดของจอ (หรือใต้นิ้ว) กับระยะของมัน ใช้กลับมาที่เดิมหลังจัดใหม่ */
        fun anchor(y: Float = headH + 1f): Pair<Long, Int>? { if (inRecent) return null; for (k in 0 until childCount) { val v = getChildAt(k); if (v is Cell && v.bottom > y) return shown.getOrNull(slots.getOrElse(firstVisiblePosition + k) { -1 })?.let { it.id to v.top } }; return null }
        fun hold(k: Pair<Long, Int>?) { if (k == null) return; val i = shown.indexOfFirst { it.id == k.first }; val p = if (i < 0) -1 else slots.indexOf(i); if (p >= 0) go(tops[p / cols] - k.second) }
        /** เลื่อนให้ไฟล์ลำดับนี้อยู่บนสุด */
        fun show(i: Int) { val p = slots.indexOf(i); if (p >= 0) go(tops[p / cols] - if (secs.isEmpty()) 0 else headH) }

        // ---- กางหรือหุบสองนิ้ว = รูปใหญ่ขึ้นหรือเล็กลง รูปใต้นิ้วอยู่ที่เดิม
        private var pin = false; private var d0 = 1f; private var px = 0f; private var py = 0f; private var k = 1f; private var ease: android.animation.ValueAnimator? = null
        private fun span(e: MotionEvent) = maxOf(1f, kotlin.math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)))
        private fun pinch(e: MotionEvent) { val r = span(e) / d0; if (r > 1.28f && zoom > 0) step(-1, e) else if (r < .78f && zoom < 4) step(1, e) else { ease?.cancel(); k = 1f + (r.coerceIn(.6f, 1.6f) - 1f) * .35f; invalidate() } }
        private fun step(d: Int, e: MotionEvent) { val was = cell; rescale(zoom + d, px, py); d0 = span(e); settle((was.toFloat() / maxOf(1, cell) * k).coerceIn(.75f, 1.35f)) }
        private fun settle(f: Float) { ease?.cancel(); k = f; ease = android.animation.ValueAnimator.ofFloat(f, 1f).apply { duration = 180; addUpdateListener { k = it.animatedValue as Float; invalidate() }; start() } }
        fun rescale(z: Int, x: Float = width / 2f, y: Float = height / 2f) { if (z == zoom || z !in 0..4 || inRecent) return; val i = under(x, y); val old = cell; val t = (0 until childCount).firstOrNull { slots.getOrNull(firstVisiblePosition + it) == i }?.let { getChildAt(it).top } ?: 0
            zoom = z; sp.edit().putInt("zoom", z).apply(); relay(); val p = if (i < 0) -1 else slots.indexOf(i); if (p >= 0) go((tops[p / cols] - (y - (y - t) * cell / maxOf(1, old))).toInt()) }

        // ---- แถบเลื่อนเร็วด้านขวา: จับแล้วหนาขึ้น มีป้ายเดือน · แตะเฉยๆ ที่แถบ = แตะรูปใต้แถบตามปกติ
        private var grip = false; private var slide = false; private var lid = false; private var x0 = 0f; private var y0 = 0f; private var o0 = 0; private val slop = android.view.ViewConfiguration.get(a).scaledTouchSlop
        private val railH = 56 * den; private val top0 get() = (if (secs.isEmpty()) 0 else headH) + 6 * den; private val run get() = maxOf(1f, height - top0 - railH - 6 * den)
        private val long get() = !inRecent && height > 0 && end > height / 2
        val railTop get() = top0 + run * (if (end == 0) 0f else offset.toFloat() / end).coerceIn(0f, 1f)
        val sliding get() = slide
        private val hush = Runnable { grip = false; slide = false; invalidate() }
        private fun cancelKids(e: MotionEvent) { val c = MotionEvent.obtain(e); c.action = MotionEvent.ACTION_CANCEL; super.dispatchTouchEvent(c); c.recycle() }
        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            if (sweeping) {
                if (fresh) { fresh = false; cancelKids(e); fx = e.x; fy = e.y; postOnAnimation(roll) }
                when (e.actionMasked) { MotionEvent.ACTION_MOVE -> { fx = e.x; fy = e.y; follow() }; MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> finish(); MotionEvent.ACTION_DOWN -> { finish(); return super.dispatchTouchEvent(e) } }
                return true }
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { removeCallbacks(hush); pin = false; slide = false; x0 = e.x; y0 = e.y; val t = railTop
                    grip = long && e.x > width - 44 * den && e.y > t - 8 * den && e.y < t + railH + 8 * den; lid = !grip && secs.isNotEmpty() && e.y < headH; if (grip) { parent?.requestDisallowInterceptTouchEvent(true); invalidate() } }
                MotionEvent.ACTION_POINTER_DOWN -> if (e.pointerCount == 2 && !slide && !inRecent) { if (!pin) cancelKids(e); pin = true; grip = false; lid = false; d0 = span(e); px = (e.getX(0) + e.getX(1)) / 2; py = (e.getY(0) + e.getY(1)) / 2; parent?.requestDisallowInterceptTouchEvent(true) }
                MotionEvent.ACTION_MOVE -> {
                    if (pin) { if (e.pointerCount >= 2) pinch(e); return true }
                    if (grip && !slide && abs(e.y - y0) > slop) { slide = true; cancelKids(e); y0 = e.y; o0 = offset }
                    if (slide) { go((o0 + (e.y - y0) / run * end).toInt().coerceIn(0, end)); invalidate(); return true }
                    if (lid && abs(e.y - y0) > slop) lid = false }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (pin) { pin = false; settle(k); return true }
                    if (slide) { postDelayed(hush, 700); return true }
                    if (grip) { grip = false; invalidate() }
                    if (lid) { lid = false; cancelKids(e); return true } }
            }
            if (pin || slide) return true
            return super.dispatchTouchEvent(e)
        }
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG); private val word = Paint(Paint.ANTI_ALIAS_FLAG)
        /** ชื่อวันบนสุดค้างไว้เสมอ หัวข้อถัดไปดันขึ้น */
        private fun head(c: Canvas, q: Int, y: Float, solid: Boolean) { val s = secs.getOrNull(q) ?: return; if (solid) { pen.style = Paint.Style.FILL; pen.color = page; c.drawRect(0f, y, width.toFloat(), y + headH, pen) }
            val b = y + headH / 2f + headSize * .36f; word.textAlign = Paint.Align.LEFT; word.typeface = face; word.textSize = headSize; word.color = ink; c.drawText(title(s.key, false), 16 * den, b, word)
            word.textAlign = Paint.Align.RIGHT; word.typeface = thin; word.textSize = headSize * 14 / 16; word.color = soft; c.drawText(fileName(s.n), width - 20 * den, b, word) }
        override fun dispatchDraw(c: Canvas) {
            c.save(); if (k != 1f) c.scale(k, k, if (pin) px else width / 2f, if (pin) py else height / 2f); super.dispatchDraw(c)
            if (secs.isNotEmpty()) { var now = -1; var push = 0f; var met = false
                for (i in 0 until childCount step cols) { val v = slots.getOrElse(firstVisiblePosition + i) { -1 }; if (v <= -2) { val t = getChildAt(i).top; if (t <= 0) now = -2 - v else { head(c, -2 - v, t.toFloat(), false); if (!met) { met = true; push = minOf(0f, t - headH.toFloat()); if (now < 0) now = -3 - v } } } }
                if (now < 0) now = secs.indexOfLast { it.row * cols <= firstVisiblePosition }; c.restore(); c.save(); head(c, now, push, true); topSec = now }
            c.restore()
            if (!long) return
            val on = grip || slide; val w = (if (on) 14 else 8) * den; val x = width - 4 * den - w; val y = railTop; pen.style = Paint.Style.FILL; pen.color = -1; val o = 1.5f * den; c.drawRoundRect(x - o, y - o, x + w + o, y + railH + o, w, w, pen); pen.color = MAIN; c.drawRoundRect(x, y, x + w, y + railH, w / 2, w / 2, pen)
            if (slide) { val s = title(secs.getOrNull(maxOf(0, topSec))?.key ?: return, true); word.typeface = face; word.textSize = headSize; word.textAlign = Paint.Align.CENTER; val ww = word.measureText(s) + 32 * den; val h = 44 * den; val r = x - 14 * den; val t = (y + railH / 2 - h / 2).coerceIn(0f, height - h)
                pen.color = 0xF2212529.toInt(); c.drawRoundRect(r - ww, t, r, t + h, h / 2, h / 2, pen); word.color = -1; c.drawText(s, r - ww / 2, t + h / 2 + headSize * .36f, word) }
        }
        /** หัวข้อที่ค้างอยู่บนสุดตอนนี้ */
        var topSec = -1; private set
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); if (Build.VERSION.SDK_INT >= 29) systemGestureExclusionRects = listOf(android.graphics.Rect((w - 44 * den).toInt(), maxOf(0, h / 2 - (100 * den).toInt()), w, h / 2 + (100 * den).toInt())) }
        override fun onDetachedFromWindow() { finish(); super.onDetachedFromWindow() }
    }
    /** ช่องในตาราง: 0 ขึ้นไป = ไฟล์ลำดับนั้น · -1 ช่องว่างท้ายวัน · -2 ลงไป = แถวหัวข้อที่ (-2 - ค่า) */
    private var slots = IntArray(0); private class Sec(val key: Int, val n: Int, val row: Int); private val secs = ArrayList<Sec>()
    /** ไฟล์ของช่องนี้ ช่องว่างหรือหัวข้อ = ไฟล์สุดท้ายก่อนหน้า */
    private fun near(p: Int): Int { var i = p.coerceIn(-1, slots.size - 1); while (i >= 0 && slots[i] < 0) i--; return if (i >= 0) slots[i] else slots.firstOrNull { it >= 0 } ?: -1 }
    /** ขนาดรูปในตาราง: 0 ใหญ่ · 1 ปกติ · 2..4 เล็ก (แบ่งเป็นเดือน) */
    var zoom = a.getSharedPreferences("freeturn", Activity.MODE_PRIVATE).getInt("zoom", 1).coerceIn(0, 4); private set
    /** วัน (นับจากปี 1970) หรือเดือน ที่ไฟล์เข้ามาในเครื่อง */
    private fun key(p: Photo) = if (zoom >= 2) java.time.LocalDate.ofEpochDay(p.day.toLong()).let { it.year * 12 + it.monthValue - 1 } else p.day
    /** ชื่อหัวข้อ: เขียนเดือนเอง เพราะปฏิทินไทยของเครื่องให้ปี พ.ศ. */
    var dayName: (java.time.LocalDate, Boolean) -> String = { d, _ -> "$d" }; var fileName: (Int) -> String = { "$it" }
    private fun title(key: Int, month: Boolean): String { val d = if (zoom >= 2) java.time.LocalDate.of(key / 12, key % 12 + 1, 1) else java.time.LocalDate.ofEpochDay(key.toLong()); return dayName(d, month || zoom >= 2) }
    /** ใช้ตอนทดสอบ: กำหนดวันของไฟล์เอง */
    var probe: ((Int, Int) -> Int)? = null
    fun titles() = secs.map { title(it.key, false) }
    /** ไฟล์ของช่องที่ i (สำหรับตรวจ) */
    fun at(i: Int) = shown.getOrNull(i)
    var headSize = 16 * a.resources.displayMetrics.scaledDensity; private val headH get() = maxOf(40 * den, headSize * 2.3f).toInt(); var page = -1
    val grid = Grid()
    /** หน้ารวมอัลบั้ม: รูปปก ชื่อ จำนวน */
    val albumGrid = ListView(a)
    class Album(val id: Long, val name: String, var n: Int, val covers: ArrayList<Long>) { var v = 0; val coversP = ArrayList<Long>(); val coversV = ArrayList<Long>() }
    private val sp = a.getSharedPreferences("freeturn", Activity.MODE_PRIVATE)
    var ink = -1; var soft = -1
    var onChange: () -> Unit = {}
    var onFull: () -> Unit = {}
    var countName: (Int, Int) -> String = { p, _ -> "$p" }; var videoName = ""; var tickName: (Int, Int) -> String = { _, _ -> "" }; var photoName: (Int, Boolean) -> String = { _, _ -> "" }
    private var all = listOf<Photo>(); private var shown = listOf<Photo>(); private var recent = listOf<Sets.One>(); private var recSig = listOf<List<Any>>(); private var recAll = listOf<Sets.One>()
    /** ตัวกรอง: 0 ทุกชนิด · 1 เฉพาะรูป · 2 เฉพาะวิดีโอ */
    var kind = 0; private set
    fun only(k: Int) { if (k == kind) return; kind = k; refresh(true); onChange() }
    fun countNums(al: Album) = when (kind) { 1 -> al.n to 0; 2 -> 0 to al.v; else -> al.n to al.v }
    fun count(al: Album) = countNums(al).let { (p, v) -> if (p == 0 && v == 0) "" else countName(p, v) }
    /** ไอคอน + ตัวเลข (รูป / วิดีโอ) ใช้ร่วมกันทั้งการ์ดอัลบั้ม หัวหน้าอัลบั้ม และหน้าดูล่าสุด */
    fun counts(p: Int, v: Int, color: Int, px: Float = 14 * a.resources.displayMetrics.scaledDensity): CharSequence {
        val sb = android.text.SpannableStringBuilder(); val sz = (px * 16f / 14f + .5f).toInt(); val gap = (3 * den).toInt(); val fmt = java.text.NumberFormat.getIntegerInstance()
        fun part(ic: Int, n: Int) {
            if (n <= 0) return; if (sb.isNotEmpty()) sb.append("  ")
            val at = sb.length; sb.append("\uFFFC").append(fmt.format(n))
            val d = a.getDrawable(ic)!!.mutate().apply { setTint(color); setBounds(0, 0, sz, sz) }
            sb.setSpan(object : android.text.style.ReplacementSpan() {
                private val r = Rect()
                override fun getSize(pt: Paint, t: CharSequence?, s: Int, e: Int, fm: Paint.FontMetricsInt?) = sz + gap
                override fun draw(c: Canvas, t: CharSequence?, s: Int, e: Int, x: Float, top: Int, y: Int, bot: Int, pt: Paint) {
                    pt.getTextBounds("0", 0, 1, r); c.save(); c.translate(x, y + r.exactCenterY() - sz / 2f); d.draw(c); c.restore()
                }
            }, at, at + 1, 0)
        }
        part(R.drawable.ic_open, p); part(R.drawable.ic_film, v); return sb
    }
    private var list = listOf<Album>(); private val seen get() = when (kind) { 1 -> list.filter { it.n > 0 }; 2 -> list.filter { it.v > 0 }; else -> list }; private var albums = listOf<Album>()
    /** 0 ทุกรูป · 1 เปิดล่าสุด · 2 อัลบั้ม (inside = เข้าไปในอัลบั้มไหน) */
    var tab = sp.getInt("tab", 0).coerceIn(0, 2); private set
    private var inside = sp.getLong("album", NONE)
    val album get() = if (tab == 2) list.firstOrNull { it.id == inside } else null
    val inAlbums get() = tab == 2 && album == null
    val picked = ArrayList<Long>()
    val inRecent get() = tab == 1
    val size get() = if (inRecent) recent.size else if (inAlbums) albums.size else shown.size
    private val cells get() = if (inRecent) recent.size else shown.size
    var loaded = false; private set
    private val ui = Handler(Looper.getMainLooper())
    private val lister = Executors.newSingleThreadExecutor()
    private val pool = Executors.newFixedThreadPool(4)
    private val cache = object : LruCache<Any, Bitmap>(if ((a.getSystemService(Activity.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice) 48 shl 20 else 112 shl 20) { override fun sizeOf(k: Any, v: Bitmap) = v.byteCount }
    var blank = 0x22808080

    /** วงกลมติ๊ก: ที่แตะ 48dp ใหญ่กว่าวงที่เห็น จะได้ไม่ต้องเล็ง */
    inner class Tick : View(a) {
        var n = 0; set(v) { field = v; invalidate() }
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: Canvas) {
            val den = this@Gallery.den * (width / (50 * this@Gallery.den)).coerceIn(.5f, 1f); val x = width - 19 * den; val y = 19 * den; val r = 12.5f * den
            p.style = Paint.Style.FILL; p.color = if (n > 0) MAIN else 0x99000000.toInt(); c.drawCircle(x, y, r, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f * den; p.color = 0x59000000; c.drawCircle(x, y, r + 1.3f * den, p); p.strokeWidth = 1.8f * den; p.color = -1; c.drawCircle(x, y, r, p)
            if (n > 0) { p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.typeface = face; p.textSize = 14 * den; c.drawText("$n", x, y + 5 * den, p) }
        }
    }
    inner class Cell : FrameLayout(a) {
        val img = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        val tick = Tick().apply { isFocusable = false; setOnClickListener { toggle(this@Cell.tag as Long) }; setOnLongClickListener { grid.begin(slots.getOrElse(grid.getPositionForView(this@Cell)) { -1 }) } }
        val badge = TextView(a).apply { setTextColor(-1); textSize = 14f; typeface = face; includeFontPadding = false; setBackgroundColor(0xA6000000.toInt()); val h = (7 * den).toInt(); val v = (5 * den).toInt(); setPadding(h, v, h, v) }
        /** ไม่มีรูปย่อ: ขึ้นไอคอนรูปแทนช่องว่าง */
        fun miss(on: Boolean, video: Boolean = false) { img.scaleType = if (on) ImageView.ScaleType.CENTER else ImageView.ScaleType.CENTER_CROP; if (on) img.setImageDrawable(a.getDrawable(if (video) R.drawable.ic_film else R.drawable.ic_open)!!.mutate().apply { setTint(0xFF868E96.toInt()) }) }
        private val edge = Paint().apply { style = Paint.Style.STROKE; color = MAIN; strokeWidth = 6 * den }
        init {
            addView(img, LayoutParams(-1, -1)); addView(badge, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START))
            addView(tick, LayoutParams((50 * den).toInt(), (50 * den).toInt(), Gravity.TOP or Gravity.END))
        }
        /** ช่องเล็ก: วงกลมติ๊กเล็กลงตาม เหลือที่ให้แตะรูปเพื่อเปิด */
        override fun onMeasure(w: Int, h: Int) { val z = MeasureSpec.getSize(w); val t = minOf((50 * den).toInt(), z / 2); tick.layoutParams.let { if (it.width != t) { it.width = t; it.height = t } }; edge.strokeWidth = 6 * den * minOf(1f, z / (100 * den)); super.onMeasure(w, MeasureSpec.makeMeasureSpec(z, MeasureSpec.EXACTLY)) }
        override fun dispatchDraw(c: Canvas) { super.dispatchDraw(c); if (tick.n > 0) { if (tick.visibility != VISIBLE) c.drawColor(0x553B5BDB); c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), edge) } }
        override fun hasOverlappingRendering() = false
    }

    /** หัวข้อวันและช่องว่างท้ายวัน: แค่กันที่ ตัวหนังสือวาดโดยตาราง */
    private inner class Blank(val head: Boolean) : View(a) { override fun onMeasure(w: Int, h: Int) { val z = MeasureSpec.getSize(w); setMeasuredDimension(z, if (head) headH else z) } }
    private val adapter0: BaseAdapter = object : BaseAdapter() {
        override fun getCount() = slots.size
        override fun getItem(p: Int): Any? = slots[p].let { i -> if (i < 0) null else if (inRecent) recent.getOrNull(i) else shown.getOrNull(i) }
        override fun getItemId(p: Int) = p.toLong()
        override fun areAllItemsEnabled() = false
        override fun isEnabled(p: Int) = slots.getOrElse(p) { -1 } >= 0
        override fun getViewTypeCount() = 3
        override fun getItemViewType(p: Int) = slots[p].let { if (it >= 0) 0 else if (it == -1) 1 else 2 }
        override fun getView(pos: Int, old: View?, p: ViewGroup): View {
            val i = slots[pos]; if (i < 0) return ((old as? Blank)?.takeIf { it.head == (i <= -2) } ?: Blank(i <= -2)).apply { contentDescription = if (i <= -2 && pos % grid.cols == 0) secs.getOrNull(-2 - i)?.let { "${title(it.key, false)} ${fileName(it.n)}" } else null; importantForAccessibility = if (contentDescription == null) View.IMPORTANT_FOR_ACCESSIBILITY_NO else View.IMPORTANT_FOR_ACCESSIBILITY_YES }
            val v = old as? Cell ?: Cell()
            val key: Any = if (inRecent) "r${recent[i].dir.name}/${recent[i].stamp}" else shown[i].id
            v.tag = key; v.setBackgroundColor(blank)
            val p = shown[i]; v.tick.visibility = if (zoom == 4) View.GONE else View.VISIBLE; v.badge.visibility = if (p.video) View.VISIBLE else View.GONE
            if (p.video) { v.badge.textSize = if (zoom >= 3) 10f else 14f; val bh = ((if (zoom >= 3) 4 else 7) * den).toInt(); val bv = ((if (zoom >= 3) 2 else 5) * den).toInt(); v.badge.setPadding(bh, bv, bh, bv); v.badge.text = if (zoom >= 2) "▶" else if (p.dur > 0) "▶ " + Videos.time(p.dur) else videoName }
            mark(v, i)
            v.contentDescription = photoName(i + 1, p.video)
            val hit = cache.get(key); v.miss(false); v.img.setImageBitmap(hit)
            if (hit == null) {
                try { pool.execute {
                    if (v.tag != key) return@execute       // เลื่อนผ่านไปแล้ว ไม่ต้องโหลด
                    val b = thumb(key as Long)
                    if (b != null) cache.put(key, b)
                    ui.post { if (v.tag == key) { if (b != null) v.img.setImageBitmap(b) else { v.miss(true, key is Long && key in vids); shown.getOrNull(i)?.let { if (it.id == key && it.video && it.name != "" && zoom < 2) v.badge.text = it.name } } } }
                } } catch (e: RejectedExecutionException) {} }
            return v
        }
    }
    private fun mark(v: Cell, i: Int) { v.tick.n = picked.indexOf(shown[i].id) + 1; v.tick.contentDescription = tickName(i + 1, v.tick.n); v.invalidate() }
    /** เปลี่ยนเฉพาะเลขบนช่องที่เห็น ตารางไม่กระพริบ */
    private fun remark() { if (!inRecent) for (k in 0 until grid.childCount) { val i = slots.getOrElse(grid.firstVisiblePosition + k) { -1 }; if (i in shown.indices) (grid.getChildAt(k) as? Cell)?.let { mark(it, i) } } }

    private fun toggle(id: Long) {
        if (!picked.remove(id)) { if (picked.size >= MAX) { onFull(); return }; picked += id }
        remark(); onChange()
    }
    fun unpick() { picked.clear(); remark(); onChange() }
    fun uris() = picked.map { uri(it) }

    init {
        val gap = (3 * den).toInt()
        grid.numColumns = 3; grid.columnWidth = (20 * den).toInt(); grid.isVerticalScrollBarEnabled = false; grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.horizontalSpacing = gap; grid.verticalSpacing = gap; grid.selector = android.graphics.drawable.StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(0x55FFFFFF)); addState(intArrayOf(), ColorDrawable(0)) }; grid.isDrawSelectorOnTop = true
        grid.adapter = adapter0
        grid.setOnItemLongClickListener { _, _, p, _ -> grid.begin(slots.getOrElse(p) { -1 }) }
        grid.setOnItemClickListener { _, v, p, _ -> val i = slots.getOrElse(p) { -1 }; shown.getOrNull(i)?.let { onPick(uri(it.id), v as? Cell) } }
    }

    private fun uri(id: Long) = ContentUris.withAppendedId(if (id in vids) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
    private fun old(s: Sets.One): Bitmap? = try { Photos.decode(if (s.thumb.exists()) s.thumb else s.file(0), 360) } catch (e: Throwable) { null }

    @Suppress("DEPRECATION")
    private fun thumb(id: Long): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= 29) a.contentResolver.loadThumbnail(uri(id), Size(360, 360), null)
        else if (id in vids) MediaStore.Video.Thumbnails.getThumbnail(a.contentResolver, id, MediaStore.Video.Thumbnails.MINI_KIND, null)
        else MediaStore.Images.Thumbnails.getThumbnail(a.contentResolver, id, MediaStore.Images.Thumbnails.MINI_KIND, null)
    } catch (e: Throwable) { null } ?: if (id in vids) null else Photos.small(a, uri(id))   // บางชนิดเครื่องไม่ทำรูปย่อให้ ย่อเอง

    /** อ่านรายชื่อรูปใหม่ทุกครั้งที่เปิด มีรูปใหม่เข้ามาก็ยังอยู่ที่เดิม ไม่เด้งขึ้นบน */
    fun reload() { try { lister.execute {
        val l = ArrayList<Photo>(); val zone = java.time.ZoneId.systemDefault(); val n = LinkedHashMap<Long, Album>(); var ok = true
        try {
            val name = HashMap<Long, String>()
            for (v in listOf(false, true)) a.contentResolver.query(if (v) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf("_id", "bucket_id", "bucket_display_name", "date_added") + if (v) arrayOf("duration", "_display_name") else emptyArray(), null, null, null)?.use { c ->
                while (c.moveToNext()) { val b = c.getLong(1); val t = c.getLong(3); l += Photo(c.getLong(0), b, t, java.time.Instant.ofEpochSecond(t).atZone(zone).toLocalDate().toEpochDay().toInt(), v, if (v) c.getLong(4) else 0, if (v) c.getString(5) ?: "" else ""); if (b !in name) name[b] = c.getString(2) ?: "-" }
            }
            l.sortWith(compareByDescending<Photo> { it.date }.thenByDescending { it.id })
            probe?.let { f -> l.forEachIndexed { i, p -> p.day = f(i, p.day) } }
            for (p in l) n.getOrPut(p.album) { Album(p.album, name[p.album] ?: "-", 0, ArrayList()) }.let { if (p.video) it.v++ else it.n++; if (it.covers.size < 8) it.covers += p.id; val q = if (p.video) it.coversV else it.coversP; if (q.size < 8) q += p.id }
        } catch (e: Exception) { ok = false }
        val rec = sets.all(); val now = rec.map { o -> listOf<Any>(o.dir.name, o.stamp, o.ids, o.vids, o.at, o.locked, o.poses, o.times, o.lights) }
        ui.post {
            val sameR = now == recSig; recSig = now; recAll = rec
            val same = !ok || loaded && l.size == all.size && l.indices.all { val x = l[it]; val y = all[it]; x.id == y.id && x.album == y.album && x.date == y.date && x.dur == y.dur }
            if (!same) { all = l; vids = l.filter { it.video }.mapTo(HashSet()) { it.id }; list = n.values.toList(); val ids = l.mapTo(HashSet()) { it.id }; picked.retainAll(ids) }
            val first = !loaded; loaded = true
            if (first) refresh(true) else if (if (inRecent) !sameR else !same) refresh(false)
            onChange()
        }
    } } catch (e: RejectedExecutionException) {} }

    /** top = เริ่มจากบนสุด ไม่งั้นรูปที่เห็นอยู่บนสุดของจอยังอยู่ตรงเดิม */
    private fun refresh(top: Boolean) {
        val was = grid.offset > 0; val key = if (was) grid.anchor() else null
        val al = album; shown = if (al == null && kind == 0) all else all.filter { (al == null || it.album == al.id) && (kind == 0 || it.video == (kind == 2)) }
        recent = when (kind) { 1 -> recAll.filter { it.n > it.vids }; 2 -> recAll.filter { it.vids > 0 }; else -> recAll }; albums = seen
        val cards = inAlbums || inRecent
        grid.visibility = if (cards) View.GONE else View.VISIBLE; albumGrid.visibility = if (cards) View.VISIBLE else View.GONE
        grid.relay(); albumAdapter.notifyDataSetChanged()
        if (top) { grid.go(0); albumGrid.setSelection(0) } else grid.hold(key)
    }

    fun go(t: Int, al: Long = NONE) {
        if (t == tab && al == inside && t != 2) return
        tab = t; inside = if (t == 2) al else NONE; sp.edit().putInt("tab", tab).putLong("album", inside).apply(); refresh(true); onChange()
    }
    /** ปุ่มย้อนกลับ: อยู่ในอัลบั้ม = กลับไปหน้ารวมอัลบั้ม */
    fun back(): Boolean { if (album == null) return false; go(2); return true }

    inner class AlbumCell : LinearLayout(a) {
        val img = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true }
        val name = TextView(a).apply { typeface = face; includeFontPadding = false; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; textSize = 16f }; val num = TextView(a).apply { typeface = thin; includeFontPadding = false; textSize = 14f }
        fun miss(on: Boolean) { img.scaleType = if (on) ImageView.ScaleType.CENTER else ImageView.ScaleType.CENTER_CROP; if (on) img.setImageDrawable(a.getDrawable(R.drawable.ic_open)!!.mutate().apply { setTint(0xFF868E96.toInt()) }) }
        init { orientation = VERTICAL; val g = (6 * den).toInt(); isFocusable = true; foreground = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33808080), null, android.graphics.drawable.GradientDrawable().apply { setColor(-1); cornerRadius = 12 * den })
            addView(object : FrameLayout(a) { override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec(coverH, MeasureSpec.EXACTLY)) }.apply { addView(img, FrameLayout.LayoutParams(-1, -1)) }, LayoutParams(-1, -2))
            addView(name, LayoutParams(-1, -2).apply { topMargin = g }); addView(num, LayoutParams(-1, -2).apply { topMargin = (2 * den).toInt() }) }
    }
    /** หนึ่งแถวของหน้าอัลบั้ม: รูปปกเริ่มที่ระดับเดียวกันเสมอ แถวสูงเท่าช่องที่ชื่อยาวสุด */
    inner class AlbumRow : LinearLayout(a) { init { isBaselineAligned = false; gravity = Gravity.TOP; descendantFocusability = FOCUS_AFTER_DESCENDANTS }
        override fun onMeasure(w: Int, h: Int) { coverH = ((MeasureSpec.getSize(w) / cols - (12 * den).toInt()) * .86f).toInt(); if (albumGrid.height > 0) coverH = minOf(coverH, maxOf((56 * den).toInt(), (albumGrid.height * .42f).toInt())); super.onMeasure(w, h) } }   // ทุกปกสูงเท่ากันพอดี จอเตี้ย (แนวนอน) ปกเตี้ยลงให้เห็นว่ามีแถวถัดไป
    private var cols = 3; private var coverH = 0
    private val albumAdapter: BaseAdapter = object : BaseAdapter() {
        override fun getCount() = ((if (inRecent) recent.size else albums.size) + cols - 1) / cols
        override fun getItem(i: Int) = i
        override fun getItemId(i: Int) = i.toLong()
        override fun areAllItemsEnabled() = false
        override fun isEnabled(i: Int) = false      // กดที่ช่อง ไม่ใช่ทั้งแถว
        override fun getView(i: Int, old: View?, p: ViewGroup): View {
            val row = (old as? AlbumRow)?.takeIf { it.childCount == cols } ?: AlbumRow().apply { val g = (6 * den).toInt()
                for (k in 0 until cols) addView(AlbumCell(), LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = g; rightMargin = g }) }
            for (k in 0 until cols) { val v = row.getChildAt(k) as AlbumCell
                if (inRecent) { val o = recent.getOrNull(i * cols + k); v.visibility = if (o == null) View.INVISIBLE else View.VISIBLE; if (o != null) fillRecent(v, o) else v.tag = null }
                else { val al = albums.getOrNull(i * cols + k); v.visibility = if (al == null) View.INVISIBLE else View.VISIBLE; if (al != null) fill(v, al) else v.tag = null } }
            return row
        }
    }
    private fun fill(v: AlbumCell, al: Album) {
        val covers = when (kind) { 1 -> al.coversP; 2 -> al.coversV; else -> al.covers }; val key: Any = covers[0]
        val (pn, vn) = countNums(al)
        v.tag = key; v.img.background = android.graphics.drawable.GradientDrawable().apply { setColor(blank); cornerRadius = 12 * den }
        v.name.text = al.name; v.name.setTextColor(ink); v.num.text = counts(pn, vn, soft, v.num.textSize); v.num.setTextColor(soft); v.contentDescription = "${al.name} ${count(al)}"
        v.setOnClickListener { go(2, al.id) }
        val hit = cache.get(key) ?: cache.get("c$key"); v.miss(false); v.img.setImageBitmap(hit)
        if (hit == null) try { pool.execute { if (v.tag != key) return@execute
            var b: Bitmap? = null; var of: Any = key; for (id in covers) { b = thumb(id); of = id; if (b != null) break }     // รูปล่าสุดเปิดไม่ได้ ใช้รูปถัดไปเป็นปก
            if (b != null) cache.put(if (of == key) key else "c$key", b)   // ปกแทนเก็บคนละชื่อ ไม่งั้นไปโผล่เป็นรูปผิดใบในตาราง
            ui.post { if (v.tag == key) { if (b != null) v.img.setImageBitmap(b) else v.miss(true) } } } } catch (e: RejectedExecutionException) {}
    }
    private fun fillRecent(v: AlbumCell, o: Sets.One) {
        val key: Any = "r${o.dir.name}/${o.stamp}"
        val day = dayName(java.time.Instant.ofEpochMilli(o.time).atZone(java.time.ZoneId.systemDefault()).toLocalDate(), false)
        val pn = if (kind == 2) 0 else o.n - o.vids; val vn = if (kind == 1) 0 else o.vids
        v.tag = key; v.img.background = android.graphics.drawable.GradientDrawable().apply { setColor(blank); cornerRadius = 12 * den }
        v.name.text = day; v.name.setTextColor(ink); v.num.text = counts(pn, vn, soft, v.num.textSize); v.num.setTextColor(soft); v.contentDescription = "$day ${countName(pn, vn)}"
        v.setOnClickListener { onRecent(o, v.img) }
        val hit = cache.get(key); v.miss(false); v.img.setImageBitmap(hit)
        if (hit == null) try { pool.execute { if (v.tag != key) return@execute
            val b = old(o); if (b != null) cache.put(key, b)
            ui.post { if (v.tag == key) { if (b != null) v.img.setImageBitmap(b) else v.miss(true) } } } } catch (e: RejectedExecutionException) {}
    }
    init {
        val s = (12 * den).toInt()
        albumGrid.divider = ColorDrawable(0); albumGrid.dividerHeight = (16 * den).toInt(); albumGrid.selector = ColorDrawable(0)
        albumGrid.setPadding(s, 0, s, s); albumGrid.clipToPadding = false; albumGrid.adapter = albumAdapter; albumGrid.visibility = View.GONE
        albumGrid.addOnLayoutChangeListener { v, l, _, r, _, _, _, _, _ -> val c = maxOf(3, ((r - l) / (124 * den)).toInt()); if (c != cols) { val first = (v as ListView).firstVisiblePosition * cols; cols = c; v.post { albumAdapter.notifyDataSetChanged(); v.setSelection(first / c) } } }
    }
    /** สลับภาษาหรือสี: วาดช่องที่เห็นใหม่ ตำแหน่งเดิม */
    fun words() { adapter0.notifyDataSetChanged(); grid.invalidate(); albumAdapter.notifyDataSetChanged() }
    /** รูปย่อที่เห็นอยู่ในช่องนี้ */
    fun face(v: ImageView?): Bitmap? = (v?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap?.takeIf { v.scaleType == ImageView.ScaleType.CENTER_CROP }
    fun face(v: Cell?): Bitmap? = face(v?.img)
    fun close() { lister.shutdown(); pool.shutdownNow() }
    companion object { const val NONE = Long.MIN_VALUE; const val MAX = 12; const val MAIN = 0xFF3B5BDB.toInt() }
}
