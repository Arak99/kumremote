package com.arak.freeturn

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.*
import android.view.animation.DecelerateInterpolator
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/** รูปหนึ่งใบในชุด: จำมุม ซูม ตำแหน่ง และกลับด้านของตัวเอง */
class Page(val file: File, private var saved: String, val clip: Clip? = null, var light: Int = 0) {
    val pose = Pose()
    var bmp: Bitmap? = null; private set
    var bad = false; @Volatile var loading = false
    /** ยังเป็นภาพหยาบชั่วคราว */
    var rough = false
    /** ภาพล่าสุดที่เห็นของวิดีโอ (ไม่ใช่ต้นคลิป) */
    val last get() = File(file.path + ".last")
    private var restored = false
    fun give(b: Bitmap) {
        if (restored && b.width.toFloat() != pose.iw) pose.scale *= pose.iw / b.width   // เครื่องแรมน้อยได้ภาพเล็กลง ขนาดบนจอต้องเท่าเดิม
        bmp = b; pose.iw = b.width.toFloat(); pose.ih = b.height.toFloat(); settle()
    }
    var tile: Sharp.Tile? = null; var sharp: Sharp? = null; var tried = false
    fun drop() { bmp = null; tile = null }
    fun size(w: Float, h: Float) { pose.resize(w, h); settle() }
    private fun settle() { if (!restored && bmp != null && pose.ready) { pose.restore(saved); restored = true } }
    fun state() = if (restored) pose.save() else saved
    /** ยังพอดีจอ ไม่ได้ซูมหรือหมุนค้างไว้ */
    val plain get() = state().removePrefix("M") == ""
}

/** ผืนภาพ: สองนิ้ว = หมุน+ซูม+เลื่อน · นิ้วเดียวลาก = เลื่อนรูป · นิ้วเดียวปัดเร็วซ้ายขวา = เปลี่ยนไฟล์ (เหมือนกันทุกกรณี) · ล็อกแล้วรูปไม่ขยับ */
class PhotoView(c: Context) : View(c) {
    var pages = listOf<Page>(); private set
    var at = 0; private set
    private val none = Pose()
    private val cur get() = pages.getOrNull(at)
    val pose get() = cur?.pose ?: none
    val bitmap get() = cur?.bmp
    var locked = false
    var onPose: () -> Unit = {}
    /** รูปขยับหรือกำลังปัด: ภาพวิดีโอที่ซ้อนอยู่ขยับตาม */
    var onMove: () -> Unit = {}
    var onTap: () -> Unit = {}
    var onDown: () -> Unit = {}
    val page get() = cur
    fun setLight(v: Int) { cur?.light = v.coerceIn(-100, 100); changed() }
    private fun moved() { invalidate(); onMove() }
    var onPage: () -> Unit = {}
    var onLockedTouch: () -> Unit = {}

    // ---- ซูมลึกแล้วยังคม: หยุดนิ้วแล้วโหลดเฉพาะส่วนที่เห็นแบบเต็มความละเอียด
    private val sharpen = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val look = Runnable { lookCloser() }
    private fun full(p: Page): Matrix { val b = p.bmp!!; val o = p.pose; return Matrix().apply { setTranslate(-b.width / 2f, -b.height / 2f); postScale(if (o.flip) -o.scale else o.scale, o.scale); postRotate(o.rot); postTranslate(o.cx, o.cy) } }
    private fun lookCloser() {
        val p = cur ?: return; val b = p.bmp ?: return; if (p.clip != null || !p.pose.ready || slide != 0f || p.pose.scale < 1.02f || p.rough || p.tried && p.sharp == null) return
        val inv = Matrix(); if (!full(p).invert(inv)) return
        val r = RectF(0f, 0f, width.toFloat(), height.toFloat()); inv.mapRect(r); val z = p.pose.scale
        try { sharpen.execute {
            if (!p.tried) { p.tried = true; p.sharp = Sharp.open(p.file, b) }
            val t = try { p.sharp?.tile(r, z) } catch (e: Throwable) { null } ?: return@execute
            post { if (p.bmp === b) { p.tile = t; invalidate() } }
        } } catch (e: java.util.concurrent.RejectedExecutionException) {}
    }
    fun close() { removeCallbacks(look); removeCallbacks(holdTask); val n = anim; anim = null; n?.cancel(); val l = pages; try { sharpen.execute { l.forEach { it.sharp?.close(); it.sharp = null } } } catch (e: Exception) {}; sharpen.shutdown() }

    private val m = Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN) }
    private val slop = ViewConfiguration.get(c).scaledTouchSlop
    private val den = resources.displayMetrics.density
    private var anim: ValueAnimator? = null
    var slide = 0f; private set
    private var goal = 0            // กำลังเลื่อนไปรูปถัดไปทางไหน
    private var vel: VelocityTracker? = null

    private var id1 = -1; private var id2 = -1
    private var x1 = 0f; private var y1 = 0f; private var x2 = 0f; private var y2 = 0f
    private var downX = 0f; private var downY = 0f
    private var moved = false; private var many = false; private var told = false
    private var t0 = 0L; private var cx0 = 0f; private var cy0 = 0f   // ตอนเริ่มขยับ: เวลา และที่อยู่ของรูปก่อนถูกลาก

    fun setPages(l: List<Page>, i: Int) {
        // เปลี่ยนทั้งชุด: ภาพเคลื่อนไหวของชุดเก่าเลิกเฉยๆ ห้ามนับว่าเปลี่ยนหน้า ไม่งั้นท่าของชุดเก่าถูกจดทับชุดใหม่
        val a = anim; anim = null; a?.cancel(); goal = 0; val gone = pages; if (gone.isNotEmpty()) try { sharpen.execute { gone.forEach { it.sharp?.close(); it.sharp = null; it.tried = false } } } catch (e: Exception) {}
        pages = l; at = i.coerceIn(0, maxOf(0, l.size - 1)); slide = 0f; id1 = -1; id2 = -1
        l.forEach { it.size(width.toFloat(), height.toFloat()) }
        changed()
    }
    fun loaded(p: Page) { p.size(width.toFloat(), height.toFloat()); if (p in pages) changed() }

    fun changed() { moved(); onPose(); removeCallbacks(look); postDelayed(look, 140) }

    /** จบภาพเคลื่อนไหวที่ค้างอยู่ให้ถึงปลายทางก่อนเริ่มท่าใหม่ */
    private fun stop() { val a = anim; anim = null; a?.cancel(); if (goal != 0) land() else if (slide != 0f) { slide = 0f; changed() } }
    private fun land() { at = (at + goal).coerceIn(0, maxOf(0, pages.size - 1)); goal = 0; slide = 0f; changed(); onPage() }

    private fun run(ms: Long, step: (Float) -> Unit, done: () -> Unit) {
        val a = ValueAnimator.ofFloat(0f, 1f); anim = a
        a.duration = ms; a.interpolator = DecelerateInterpolator()
        a.addUpdateListener { if (anim === a) step(it.animatedValue as Float) }
        a.addListener(object : AnimatorListenerAdapter() { override fun onAnimationEnd(x: Animator) { if (anim === a) { anim = null; done() } } })
        a.start()
    }

    fun fitAnimated() {
        stop(); val p = pose
        if (!p.ready || p.isFit) return
        val sx = p.cx; val sy = p.cy; val ss = p.scale; val sr = p.rot
        run(220, { t ->
            p.cx = sx + (p.vw / 2 - sx) * t; p.cy = sy + (p.vh / 2 - sy) * t; p.scale = ss + (p.fitScale - ss) * t; p.rot = sr * (1 - t); changed()
        }) { p.fit(); changed() }
    }

    fun flip() { stop(); if (bitmap != null) { pose.flip = !pose.flip; changed() } }

    /** ไปรูปก่อนหน้า (-1) หรือรูปถัดไป (1) */
    fun go(d: Int) { stop(); if (at + d in pages.indices) slideTo(d) }
    private fun slideTo(d: Int) {
        goal = d; val from = slide; val to = -d * width.toFloat()
        run(200, { t -> slide = from + (to - from) * t; moved() }) { if (goal != 0) land() else { slide = 0f; changed() } }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        stop(); pages.forEach { it.size(w.toFloat(), h.toFloat()) }
        if (android.os.Build.VERSION.SDK_INT >= 29) systemGestureExclusionRects = listOf(Rect(0, 0, w, h))
        changed()
    }

    private fun one(cv: Canvas, p: Page, dx: Float) {
        val b = p.bmp ?: return; val o = p.pose
        if (!o.ready) return
        cv.save(); cv.translate(dx, 0f); cv.clipRect(0f, 0f, width.toFloat(), height.toFloat())
        m.set(full(p)); val t = if (o.scale >= 1.02f) p.tile else null; val q = Matrix(); if (t != null) { q.set(t.m); q.postConcat(m) }
        paint.colorFilter = if (p.light < 0) Light.dim(p.light) else null
        cv.drawBitmap(b, m, paint); if (t != null) cv.drawBitmap(t.bmp, q, paint)
        // สว่างขึ้น: ซ้อนภาพตัวเองแบบเพิ่มแสง ส่วนมืดขึ้นเยอะ ส่วนที่ขาวอยู่แล้วไม่ล้น
        for (a in Light.passes(p.light)) { glow.alpha = (a * 255).toInt()
            if (t == null) cv.drawBitmap(b, m, glow) else { val r = Path().apply { addRect(0f, 0f, t.bmp.width.toFloat(), t.bmp.height.toFloat(), Path.Direction.CW); transform(q) }
                cv.save(); cv.clipOutPath(r); cv.drawBitmap(b, m, glow); cv.restore(); cv.drawBitmap(t.bmp, q, glow) } }
        cv.restore()
    }
    override fun onDraw(cv: Canvas) {
        val c = cur ?: return
        one(cv, c, slide)
        if (slide != 0f) pages.getOrNull(at + if (slide < 0) 1 else -1)?.let { one(cv, it, slide + if (slide < 0) width else -width) }
    }

    /** จำนิ้วสองนิ้วแรกที่ยังแตะอยู่ (ยก/เพิ่มนิ้วแล้วภาพไม่กระโดด) */
    private fun rebase(e: MotionEvent, skip: Int) {
        id1 = -1; id2 = -1
        for (i in 0 until e.pointerCount) {
            if (i == skip) continue
            if (id1 < 0) { id1 = e.getPointerId(i); x1 = e.getX(i); y1 = e.getY(i) }
            else if (id2 < 0) { id2 = e.getPointerId(i); x2 = e.getX(i); y2 = e.getY(i) }
        }
    }
    // ---- กดค้างนิ่งๆ (วิดีโอเล่นอยู่ = เร็ว 2 เท่า) · เริ่มแล้วนิ้วขยับไม่เลื่อนภาพ ปล่อยแล้วไม่นับเป็นแตะ
    var onHoldStart: () -> Boolean = { false }; var onHoldEnd: () -> Unit = {}
    private var holding = false; private var held = false
    private val holdTask = Runnable { if (id1 != -1 && !moved && !many && onHoldStart()) { holding = true; held = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) } }
    fun cancelHold() { removeCallbacks(holdTask); if (holding) { holding = false; onHoldEnd() } }
    private fun lockedTouch() { if (!told) { told = true; onLockedTouch() } }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelHold(); held = false; postDelayed(holdTask, 450); onDown(); stop(); rebase(e, -1); downX = e.x; downY = e.y; moved = false; many = false; told = false; cx0 = pose.cx; cy0 = pose.cy
                vel?.recycle(); vel = VelocityTracker.obtain()
            }
            MotionEvent.ACTION_POINTER_DOWN -> { cancelHold(); many = true; if (!held) rebase(e, -1) }
            MotionEvent.ACTION_POINTER_UP -> if (!held) rebase(e, e.actionIndex)
            MotionEvent.ACTION_MOVE -> if (!held) { move(e); if (moved) cancelHold() }
            MotionEvent.ACTION_UP -> { cancelHold(); if (held) {} else if (moved && !many) release(e) else if (!moved && !many && e.eventTime - e.downTime < 400) onTap(); end() }
            MotionEvent.ACTION_CANCEL -> { cancelHold(); end() }
        }
        if (e.pointerCount == 1) vel?.addMovement(e)
        return true
    }
    private fun end() { id1 = -1; id2 = -1 }
    private fun back() { val from = slide; goal = 0; run(160, { t -> slide = from * (1 - t); moved() }) { slide = 0f; changed() } }
    /** ปัด = นิ้วไปทางข้าง เร็ว และจบในอึดใจเดียว · ช้ากว่านี้คือลาก รูปอยู่ตรงที่ปล่อย */
    private fun release(e: MotionEvent) {
        if (pages.size < 2) return
        vel?.addMovement(e); vel?.computeCurrentVelocity(1000); val v = vel?.xVelocity ?: 0f; val dx = e.x - downX; val dy = e.y - downY
        if (e.eventTime - t0 > FLICK_MS || abs(v) < FLICK * den || (v < 0) != (dx < 0) || abs(dx) < 24 * den || abs(dx) < abs(dy) * 1.3f) return
        // รูปเดิมกลับไปอยู่ที่ก่อนปัด แล้วทั้งแผ่นเลื่อนต่อจากตำแหน่งที่นิ้วพาไป
        val o = pose; if (!locked && bitmap != null && o.ready) { slide = o.cx - cx0; o.cx = cx0; o.cy = cy0 }
        val d = if (dx < 0) 1 else -1; if (at + d in pages.indices) slideTo(d) else { slide = slide.coerceIn(-width * .12f, width * .12f); back() }
    }

    private fun move(e: MotionEvent) {
        val i = e.findPointerIndex(id1); if (i < 0) return
        val nx = e.getX(i); val ny = e.getY(i)
        val j = if (id2 >= 0) e.findPointerIndex(id2) else -1
        if (j >= 0) {
            val mx = e.getX(j); val my = e.getY(j)
            if (locked) { if (hypot(nx - x1, ny - y1) + hypot(mx - x2, my - y2) > slop) lockedTouch(); return }
            if (bitmap != null) { if (anim != null) stop(); pose.twoFinger(x1, y1, x2, y2, nx, ny, mx, my); changed() }
            x1 = nx; y1 = ny; x2 = mx; y2 = my
            return
        }
        if (!moved) { if (hypot(nx - downX, ny - downY) < slop) return; moved = true; t0 = e.eventTime }
        if (locked) { if (pages.size < 2 || e.eventTime - t0 > FLICK_MS) lockedTouch() }   // ล็อกอยู่ยังปัดเปลี่ยนไฟล์ได้
        else if (bitmap != null) { pose.pan(nx - x1, ny - y1); changed() }
        x1 = nx; y1 = ny
    }
    companion object { const val FLICK_MS = 450L; const val FLICK = 500 }   // ความไวของการปัด: จบภายในกี่มิลลิวินาที และเร็วอย่างน้อยกี่ dp ต่อวินาที
}

/** ความสว่างของภาพ -100 ถึง 100 (0 = ตามต้นฉบับ) เปลี่ยนแค่ตอนดู ไม่แตะไฟล์ */
object Light {
    fun passes(v: Int): List<Float> = if (v <= 0) emptyList() else listOfNotNull(min(1f, v / 50f), if (v > 50) (v - 50) / 50f else null)
    private fun gain(v: Int) = 1f + v * .008f
    fun dim(v: Int) = ColorMatrixColorFilter(ColorMatrix().apply { val k = gain(v); setScale(k, k, k, 1f) })
    /** ใช้กับภาพวิดีโอทั้งแผ่น */
    fun effect(v: Int): RenderEffect? { if (v == 0) return null
        if (v < 0) return RenderEffect.createColorFilterEffect(dim(v))
        fun part(a: Float) = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(ColorMatrix().apply { setScale(a, a, a, 1f) }))
        var e = part(1f); for (a in passes(v)) { val b = e; e = RenderEffect.createBlendModeEffect(b, part(a), BlendMode.SCREEN) }   // เพิ่มจากภาพเดิมทุกชั้น สูตรเดียวกับภาพนิ่ง ไม่งั้นสลับมาวิดีโอแล้วแสงกระโดด
        return e }
}
