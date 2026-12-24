package com.arak.freeturn

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import kotlin.math.hypot

/** ผืนภาพ: สองนิ้ว = หมุน+ซูม+เลื่อนพร้อมกัน · นิ้วเดียว = เลื่อน · แตะหนึ่งที = ซ่อน/แสดงแถบปุ่ม */
class PhotoView(c: Context) : View(c) {
    val pose = Pose()
    var bitmap: Bitmap? = null; private set
    var onTap: () -> Unit = {}
    var onPose: () -> Unit = {}
    private var pending: String? = null
    private val m = Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val slop = ViewConfiguration.get(c).scaledTouchSlop
    private var anim: ValueAnimator? = null

    private var id1 = -1; private var id2 = -1
    private var x1 = 0f; private var y1 = 0f; private var x2 = 0f; private var y2 = 0f
    private var downX = 0f; private var downY = 0f; private var tap = false

    fun show(b: Bitmap, state: String) {
        anim?.cancel()
        bitmap = b
        pose.iw = b.width.toFloat(); pose.ih = b.height.toFloat()
        if (pose.ready) pose.restore(state) else pending = state
        changed()
    }

    private fun changed() { invalidate(); onPose() }

    fun fitAnimated() {
        if (!pose.ready || pose.isFit) return
        anim?.cancel()
        val sx = pose.cx; val sy = pose.cy; val ss = pose.scale; val sr = pose.rot
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220; interpolator = DecelerateInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                pose.cx = sx + (pose.vw / 2 - sx) * t; pose.cy = sy + (pose.vh / 2 - sy) * t
                pose.scale = ss + (pose.fitScale - ss) * t; pose.rot = sr * (1 - t)
                if (t >= 1f) pose.fit()
                changed()
            }
            start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        anim?.cancel()
        pose.resize(w.toFloat(), h.toFloat())
        pending?.let { if (pose.ready) { pose.restore(it); pending = null } }
        if (android.os.Build.VERSION.SDK_INT >= 29) systemGestureExclusionRects = listOf(Rect(0, 0, w, h))
        changed()
    }

    override fun onDraw(cv: Canvas) {
        val b = bitmap ?: return
        m.setTranslate(-b.width / 2f, -b.height / 2f)
        m.postScale(pose.scale, pose.scale); m.postRotate(pose.rot); m.postTranslate(pose.cx, pose.cy)
        cv.drawBitmap(b, m, paint)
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

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { anim?.cancel(); rebase(e, -1); downX = e.x; downY = e.y; tap = true }
            MotionEvent.ACTION_POINTER_DOWN -> { tap = false; rebase(e, -1) }
            MotionEvent.ACTION_POINTER_UP -> rebase(e, e.actionIndex)
            MotionEvent.ACTION_MOVE -> {
                val i = e.findPointerIndex(id1)
                if (i < 0) return true
                val nx = e.getX(i); val ny = e.getY(i)
                val j = if (id2 >= 0) e.findPointerIndex(id2) else -1
                if (j >= 0) {
                    val mx = e.getX(j); val my = e.getY(j)
                    if (bitmap != null) pose.twoFinger(x1, y1, x2, y2, nx, ny, mx, my)
                    x2 = mx; y2 = my
                } else {
                    if (tap && hypot(nx - downX, ny - downY) < slop) return true
                    tap = false
                    if (bitmap != null) pose.pan(nx - x1, ny - y1)
                }
                x1 = nx; y1 = ny
                if (bitmap != null) changed()
            }
            MotionEvent.ACTION_UP -> { if (tap && e.eventTime - e.downTime < 350) performClick(); tap = false; id1 = -1; id2 = -1 }
            MotionEvent.ACTION_CANCEL -> { tap = false; id1 = -1; id2 = -1 }
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); onTap(); return true }
}
