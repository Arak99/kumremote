package com.arak.freeturn
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class PoseTest {
    private fun pose() = Pose().apply { iw = 3000f; ih = 4000f; resize(1080f, 2400f) }
    /** จุดบนจอ → จุดบนภาพ */
    private fun Pose.img(x: Float, y: Float): Pair<Float, Float> {
        val r = Math.toRadians(rot.toDouble()); val dx = x - cx; val dy = y - cy
        return ((dx * cos(r) + dy * sin(r)) / scale).toFloat() to ((-dx * sin(r) + dy * cos(r)) / scale).toFloat()
    }
    @Test fun startsFit() { val p = pose(); assertTrue(p.isFit); assertEquals(.36f, p.scale, 1e-4f) }
    @Test fun pointsStickToFingers() {
        val p = pose(); var a = floatArrayOf(300f, 1000f, 800f, 1400f)
        val i1 = p.img(a[0], a[1]); val i2 = p.img(a[2], a[3])
        for (k in 1..200) {
            val t = k * .02f; val mx = 550 + 40 * sin(t); val my = 1200 + 60 * sin(t * 1.3f); val l = 320 + 100 * sin(t * .7f)
            val n = floatArrayOf(mx - l * cos(t), my - l * sin(t), mx + l * cos(t), my + l * sin(t))
            if (k == 1) { p.twoFinger(a[0], a[1], a[2], a[3], a[0], a[1], a[2], a[3]) }
            p.twoFinger(a[0], a[1], a[2], a[3], n[0], n[1], n[2], n[3]); a = n
        }
        // แรงยืดเปลี่ยนตามระยะนิ้วจริง จุดเดิมบนภาพต้องยังอยู่ใต้นิ้วเดิม
        val e1 = p.img(a[0], a[1]); val e2 = p.img(a[2], a[3])
        assertEquals(i1.first, e1.first, 3f); assertEquals(i1.second, e1.second, 3f)
        assertEquals(i2.first, e2.first, 3f); assertEquals(i2.second, e2.second, 3f)
    }
    @Test fun anyAngleNoSnap() {
        for (deg in listOf(1f, 7.3f, 44f, 89f, 91f, 133f, 179f, -61f)) {
            val p = pose(); val r = Math.toRadians(deg.toDouble()); val c = (200 * cos(r)).toFloat(); val s = (200 * sin(r)).toFloat()
            p.twoFinger(340f, 1200f, 740f, 1200f, 540 - c, 1200 - s, 540 + c, 1200 + s)
            assertEquals(deg, p.rot, .01f); assertEquals(p.fitScale, p.scale, 1e-4f)
        }
    }
    @Test fun neverLost() {
        val p = pose(); repeat(50) { p.pan(900f, -700f) }
        assertTrue(p.cx - 540f < 540 + 432 + 1); p.fit(); repeat(60) { p.twoFinger(500f, 1200f, 580f, 1200f, 400f, 1200f, 680f, 1200f) }
        assertTrue(p.scale <= max(p.fitScale * 30, 12f) + .01f); repeat(80) { p.twoFinger(300f, 1200f, 800f, 1200f, 500f, 1200f, 600f, 1200f) }
        assertEquals(p.fitScale * .1f, p.scale, 1e-3f); assertTrue(p.cx.isFinite())
    }
    @Test fun rememberAndTurnPhone() {
        val p = pose(); p.twoFinger(300f, 900f, 800f, 900f, 400f, 1000f, 700f, 1500f)
        val q = pose(); q.restore(p.save())
        assertEquals(p.cx, q.cx, .1f); assertEquals(p.rot, q.rot, .01f); assertEquals(p.scale, q.scale, 1e-4f)
        p.resize(2400f, 1080f); assertEquals(q.rot, p.rot, 0f)
        val f = pose(); f.resize(2400f, 1080f); assertTrue(f.isFit)
        q.restore("NaN,1,2"); assertTrue(q.isFit)
    }
    @Test fun mirrorKeepsFrameAndIsRemembered() {
        val p = pose(); p.twoFinger(300f, 900f, 800f, 900f, 400f, 1000f, 700f, 1500f); val a = p.toImage(600f, 1200f)!!
        p.flip = true; val b = p.toImage(600f, 1200f)!!; assertEquals(3000, a.first + b.first + 1); assertEquals(a.second, b.second)
        val q = pose(); q.restore(p.save()); assertTrue(q.flip); assertEquals(p.rot, q.rot, .01f)
        q.fit(); assertTrue(q.flip); assertEquals("M", q.save()); val z = pose(); z.restore("M"); assertTrue(z.flip && z.isFit); z.restore(""); assertFalse(z.flip)
        assertNull(pose().toImage(5f, 5f))
    }
    @Test fun versions() { assertTrue(MainActivity.isNewer("1.10", "1.9")); assertFalse(MainActivity.isNewer("1.0", "1.0")) }
}
