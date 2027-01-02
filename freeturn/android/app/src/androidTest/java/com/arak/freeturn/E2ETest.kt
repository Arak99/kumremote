package com.arak.freeturn
import android.app.Activity
import android.app.Instrumentation
import android.content.*
import android.graphics.*
import android.media.ExifInterface
import android.net.Uri
import android.os.SystemClock
import android.view.*
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assert.*
import org.junit.runners.MethodSorters
import java.io.File
import kotlin.math.*

@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class E2ETest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = ins.targetContext
    private val ua get() = ins.uiAutomation
    private lateinit var a: MainActivity
    private var W = 0; private var H = 0

    private fun start(i: Intent = Intent(Intent.ACTION_MAIN)) {
        i.setClassName(ctx, "com.arak.freeturn.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        a = ins.startActivitySync(i) as MainActivity; SystemClock.sleep(1500); W = a.view.width; H = a.view.height
    }
    private fun lang(l: String, look: String = "light") = ctx.getSharedPreferences("freeturn", 0).edit().putString("lang", l).putString("look", look).commit()
    /** หน้าที่เปิดอยู่จริงตอนนี้ (เปลี่ยนขนาดตัวหนังสือระหว่างใช้ = Android สร้างหน้าใหม่) */
    private fun live(): List<MainActivity> { val l = ArrayList<MainActivity>(); val m = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
        val look = { for (g in androidx.test.runner.lifecycle.Stage.values()) if (g != androidx.test.runner.lifecycle.Stage.DESTROYED) m.getActivitiesInStage(g).forEach { if (it is MainActivity && !it.isDestroyed) l += it } }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) look() else ins.runOnMainSync { look() }; return l }
    @After fun end() { if (::a.isInitialized) { val l = live(); ins.runOnMainSync { (l + a).distinct().forEach { it.finish() } }; SystemClock.sleep(600) } }
    private fun wipe() { File(ctx.filesDir, "photo").delete(); File(ctx.filesDir, "sets").deleteRecursively(); pref { remove("cur") } }
    private fun pref(f: SharedPreferences.Editor.() -> Unit) { val e = ctx.getSharedPreferences("freeturn", 0).edit(); e.f(); e.commit() }
    private fun shot(n: String): Bitmap { ins.waitForIdleSync(); SystemClock.sleep(350)
        val b = ua.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
        val d = File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }
        File(d, "$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; return b }
    private fun until(ms: Long = 8000, f: () -> Boolean) { val e = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < e) { var r = false; ins.runOnMainSync { r = f() }; if (r) return; SystemClock.sleep(80) }; fail("timeout") }

    /** ภาพทดสอบ: พื้นขาว แถบแดงด้านบน จุดน้ำเงินมุมซ้ายบน */
    private fun pic(name: String, w: Int, h: Int, exif: Int = 1): Uri {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(1); c.drawColor(-1)
        p.color = Color.RED; c.drawRect(0f, 0f, w.toFloat(), h * .15f, p); p.color = Color.BLUE; c.drawCircle(w * .15f, h * .3f, w * .07f, p)
        p.color = 0xFF2B8A3E.toInt(); p.style = Paint.Style.STROKE; p.strokeWidth = w * .01f
        for (k in 1..6) c.drawCircle(w * .55f, h * .6f, w * .06f * k, p)
        val f = File(ctx.cacheDir, name); f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        if (exif != 1) ExifInterface(f.path).apply { setAttribute(ExifInterface.TAG_ORIENTATION, "$exif"); saveAttributes() }
        return Uri.fromFile(f)
    }
    private fun load(u: Uri) { val old = a.view.bitmap; ins.runOnMainSync { a.open(u) }; until(20000) { a.view.bitmap != null && a.view.bitmap !== old }; SystemClock.sleep(300) }
    private fun loadAll(vararg u: Uri) { ins.runOnMainSync { a.openAll(u.toList()) }; until(20000) { a.view.pages.size == u.size && a.view.bitmap != null }; SystemClock.sleep(900) }
    /** เวลาของแต่ละจุดเป็นเวลาที่นิ้วแตะจริง ไม่ใช่เวลาที่เครื่องจำลองประมวลผลทัน (จอสัมผัสจริงก็ประทับเวลาแบบนี้) */
    private fun swipe(dx: Float, y: Float = H * .5f, ms: Long = 12) { val t = SystemClock.uptimeMillis(); val x = W / 2f - dx / 2
        send(MotionEvent.ACTION_DOWN, t, listOf(floatArrayOf(x, y))); for (k in 1..10) { SystemClock.sleep(ms); send(MotionEvent.ACTION_MOVE, t, listOf(floatArrayOf(x + dx * k / 10, y)), t + k * ms) }
        send(MotionEvent.ACTION_UP, t, listOf(floatArrayOf(x + dx, y)), t + 10 * ms + 4); SystemClock.sleep(500); ins.waitForIdleSync() }
    private fun dragIcon(tx: Float, ty: Float, name: String? = null) { val b = box(a.barBtn); val t = SystemClock.uptimeMillis(); val x = b.exactCenterX(); val y = b.exactCenterY()
        send(MotionEvent.ACTION_DOWN, t, listOf(floatArrayOf(x, y))); for (k in 1..15) { SystemClock.sleep(14); send(MotionEvent.ACTION_MOVE, t, listOf(floatArrayOf(x + (tx - x) * k / 15, y + (ty - y) * k / 15))) }
        if (name != null) shot(name); send(MotionEvent.ACTION_UP, t, listOf(floatArrayOf(tx, ty))); SystemClock.sleep(600); ins.waitForIdleSync() }
    private fun solid(n: String, c: Int): Uri { val f = File(ctx.cacheDir, n); f.outputStream().use { Bitmap.createBitmap(900, 2000, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }.compress(Bitmap.CompressFormat.PNG, 100, it) }; return Uri.fromFile(f) }
    private fun art(n: String): Uri { val f = File(ctx.cacheDir, n); val b = Bitmap.createBitmap(1200, 2600, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(-1); val p = Paint(1); p.strokeWidth = 34f; var k = -2600f; while (k < 1200) { c.drawLine(k, 0f, k + 2600, 2600f, p); k += 80 }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; return Uri.fromFile(f) }

    private fun send(act: Int, t0: Long, pts: List<FloatArray>, at: Long = SystemClock.uptimeMillis()) {
        val pp = Array(pts.size) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val pc = Array(pts.size) { MotionEvent.PointerCoords().apply { x = pts[it][0]; y = pts[it][1]; pressure = 1f; size = 1f } }
        val e = MotionEvent.obtain(t0, at, act, pts.size, pp, pc, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        ua.injectInputEvent(e, true); e.recycle()
    }
    /** สองนิ้วจริงผ่านระบบสัมผัส: หมุน deg องศา ซูม z เท่า */
    private fun twist(deg: Float, z: Float, dx: Float = 0f, dy: Float = 0f, n: Int = 24) {
        val cx = W / 2f; val cy = H * .45f; val r0 = W * .2f
        fun at(t: Float): List<FloatArray> { val g = Math.toRadians((deg * t).toDouble()); val r = r0 * (1 + (z - 1) * t); val x = cx + dx * t; val y = cy + dy * t
            return listOf(floatArrayOf(x - r * cos(g).toFloat(), y - r * sin(g).toFloat()), floatArrayOf(x + r * cos(g).toFloat(), y + r * sin(g).toFloat())) }
        val t0 = SystemClock.uptimeMillis(); val s = at(0f)
        send(MotionEvent.ACTION_DOWN, t0, s.take(1)); send(MotionEvent.ACTION_POINTER_DOWN or (1 shl 8), t0, s)
        for (i in 1..n) { SystemClock.sleep(12); send(MotionEvent.ACTION_MOVE, t0, at(i / n.toFloat())) }
        val e = at(1f); send(MotionEvent.ACTION_POINTER_UP or (1 shl 8), t0, e); send(MotionEvent.ACTION_UP, t0, e.take(1)); ins.waitForIdleSync()
    }
    private fun tap(v: View) { val l = IntArray(2); ins.runOnMainSync { v.getLocationOnScreen(l) }; tapAt(l[0] + v.width / 2f, l[1] + v.height / 2f) }
    private fun tapAt(x: Float, y: Float) { val t = SystemClock.uptimeMillis(); send(MotionEvent.ACTION_DOWN, t, listOf(floatArrayOf(x, y))); SystemClock.sleep(40); send(MotionEvent.ACTION_UP, t, listOf(floatArrayOf(x, y))); SystemClock.sleep(350); ins.waitForIdleSync() }

    private fun bar(open: Boolean) { if (a.bar.isShown != open) tap(a.barBtn); assertEquals(open, a.bar.isShown) }
    private fun box(v: View) = IntArray(2).also { v.getLocationOnScreen(it) }.let { Rect(it[0], it[1], it[0] + v.width, it[1] + v.height) }

    /** ตรวจความเรียบร้อยของแถบปุ่มทุกครั้ง: อยู่ในจอ ไม่ทับ ระดับเดียวกัน ห่างเท่ากัน ใหญ่พอให้นิ้วกด */
    private fun noOverlap() { if (a.tall) { column(); return }
        val bs = listOf(a.openBtn, a.outBtn, a.fitBtn, a.flipBtn, a.sunBtn, a.lockBtn, a.bgBtn, a.bulbBtn, a.infoBtn, a.barBtn).map { box(it) }.sortedBy { it.left }; val d = a.resources.displayMetrics.density
        bs.forEach { assertTrue("$it", it.width() >= (if (a.view.width < 350 * d) 31 else if (a.view.width < 400 * d) 37 else 42) * d && it.height() >= 47 * d) }
        for (i in 1 until bs.size) { assertFalse("ทับ $bs", Rect.intersects(Rect(bs[i]).apply { inset(((if (a.view.width < 350 * d) 10 else 8) * d).toInt(), 0) }, bs[i - 1])); assertTrue("ระดับ $bs", abs(bs[i].exactCenterY() - bs[0].exactCenterY()) <= 2f) }
        val g = (1 until bs.size).map { bs[it].exactCenterX() - bs[it - 1].exactCenterX() }; assertTrue("ระยะ $g", g.max() - g.min() <= 3f)
        val t = box(a.bar); val l0 = bs.first().exactCenterX() - t.left; val r0 = t.right - bs.last().exactCenterX(); assertTrue("เบี้ยว $l0 $r0", abs(l0 - r0) <= 3f)   // ขอบซ้ายขวาในแถบเท่ากัน
        if (a.view.width < a.view.height) assertTrue("ไม่กลางจอ $t", abs(t.exactCenterX() - a.view.width / 2f) <= 3f)
        markFree(); for (b in listOf(a.openBtn, a.outBtn, a.fitBtn, a.flipBtn, a.sunBtn, a.lockBtn, a.bgBtn, a.bulbBtn, a.infoBtn, a.barBtn)) assertTrue("ไอคอนล้นปุ่ม ${b.drawable.intrinsicWidth} ${b.width}", b.drawable.intrinsicWidth <= b.width + d)
        assertTrue(Rect(0, 0, a.view.width, a.view.height).contains(t)); assertTrue(t.contains(box(a.barBtn).apply { inset(2, 2) })); if (a.counter.isShown) assertFalse(Rect.intersects(t, box(a.counter)))
        for (v in listOf<View>(a.tip)) if (v.isShown) { assertFalse(Rect.intersects(t, box(v))); assertTrue(Rect(0, 0, a.view.width, a.view.height).contains(box(v))) }
    }
    /** เมนูแถวตั้ง: แนวเดียวกัน ระยะเท่ากัน เรียงลำดับเดิม ชิดขอบเดียวกับไอคอนลอย อยู่ในจอ และเว้นที่แผงเล่นไว้เสมอแม้ตอนดูรูป */
    private fun column() { val d = a.resources.displayMetrics.density; val l = listOf(a.openBtn, a.outBtn, a.fitBtn, a.flipBtn, a.sunBtn, a.lockBtn, a.bgBtn, a.bulbBtn, a.infoBtn); val bs = l.map { box(it) }; val f = box(a.barBtn); val t = box(a.bar); val scr = Rect(0, 0, a.view.width, a.view.height)
        bs.forEachIndexed { i, b -> assertTrue("เล็กไป $b", b.width() >= 47 * d && b.height() >= 37 * d); assertTrue("แนว $b $f", abs(b.exactCenterX() - f.exactCenterX()) <= 2f); assertTrue("ไอคอนล้นปุ่ม", l[i].drawable.intrinsicHeight <= b.height() + d); if (i > 0) assertTrue("ลำดับ $bs", b.centerY() > bs[i - 1].centerY()); assertFalse("ทับไอคอนลอย $b $f", abs(b.exactCenterY() - f.exactCenterY()) < 37 * d) }
        val up = bs.filter { it.centerY() < f.centerY() }; val dn = bs.filter { it.centerY() > f.centerY() }; assertTrue("เมนูต้องไม่แยกสองฝั่ง", up.isEmpty() || dn.isEmpty())
        val g = (1 until bs.size).map { bs[it].exactCenterY() - bs[it - 1].exactCenterY() }; assertTrue("ระยะ $g", g.max() - g.min() <= 3f)
        assertEquals("ขีดในไอคอนต้องชี้ทางที่เมนูกาง", if (up.isNotEmpty()) R.drawable.ic_bar_up else R.drawable.ic_bar_down, a.barBtn.way)
        if (up.isNotEmpty()) assertTrue("ทับวงกลมบนหัว ${up.last()} ${mark()}", up.last().bottom <= mark().top + 1)
        assertTrue("ตกจอ $t", scr.contains(t)); assertTrue(t.contains(Rect(f).apply { inset(2, 2) })); assertTrue("ไม่เว้นที่แผงเล่น $t", t.bottom <= a.view.height - 160 * d)
        markFree(); if (a.counter.isShown) assertFalse(Rect.intersects(t, box(a.counter))); for (v in listOf<View>(a.tip, a.colorBox, a.awakePop, a.outBox, a.lightPop, a.volBox, a.rateBox, a.undoBox)) if (v.isShown) { assertFalse("ทับเมนู ${box(v)} $t", Rect.intersects(t, box(v))); assertTrue("ตกจอ ${box(v)}", scr.contains(box(v))) } }
    /** กล่องที่มาจากปุ่มในเมนูแถวตั้ง ต้องอยู่ข้างปุ่มนั้น ชิดเมนู ไม่ทับเมนู ไม่ตกจอ */
    private fun beside(b: View, v: View) { assertTrue("ไม่เปิด", v.isShown); val d = a.resources.displayMetrics.density; val r = box(v); val t = box(a.bar); assertTrue("ตกจอ $r", Rect(0, 0, a.view.width, a.view.height).contains(r)); val gap = if (t.centerX() > a.view.width / 2) t.left - r.right else r.left - t.right; assertTrue("ไม่ชิดเมนู $gap $r $t", gap >= 4 * d && gap <= 8 * d); assertTrue("ไม่ตรงปุ่ม $r ${box(b)}", box(b).centerY() in r.top..r.bottom); check(v) }
    /** ทุกข้อความบนหน้าที่เห็นอยู่ต้องไม่ถูกตัด และไม่มี … */
    private fun mark(): Rect { val q = box(a.barBtn); val d = a.resources.displayMetrics.density; val r = 11.1f * d; val y = q.exactCenterY() - 26.2f * d; return Rect((q.exactCenterX() - r).toInt(), (y - r).toInt(), (q.exactCenterX() + r).toInt(), (y + r).toInt()) }
    /** วงกลมบนหัวไอคอนต้องอยู่ในจอ ไม่ทับกล่องหรือแผงไหน */
    private fun markFree() { val m = mark(); assertTrue("วงกลมตกขอบ $m", Rect(0, 0, a.view.width, a.view.height).contains(m)); for (v in listOf<View>(a.tip, a.counter, a.vbar, a.outBox, a.colorBox, a.volBox, a.rateBox, a.lightPop, a.awakePop, a.undoBox)) if (v.isShown) assertFalse("ทับวงกลม $m ${box(v)}", Rect.intersects(m, box(v))) }
    private fun wholeTexts(v: View) { if (!v.isShown) return
        if (v is android.widget.TextView && v !is android.widget.Switch && v.layout != null && v.text.isNotEmpty()) { val l = v.layout; val room = v.width - v.compoundPaddingLeft - v.compoundPaddingRight + 2
            if (v.parent is Gallery.AlbumCell) return   // ชื่ออัลบั้มยาวเกินตัดท้ายได้ ชื่อเต็มอยู่หัวหน้าในอัลบั้ม
            for (i in 0 until l.lineCount) { assertEquals("…? ${v.text}", 0, l.getEllipsisCount(i)); assertTrue("ตัด? ${v.text}", l.getLineMax(i) <= room) }
            if (v.maxLines == 1) { assertEquals("${v.text}", 1, l.lineCount); assertTrue("เตี้ย? ${v.text}", l.height <= v.height + 2) } }
        if (v is ViewGroup) for (i in 0 until v.childCount) wholeTexts(v.getChildAt(i)) }
    private fun check(v: View) = ins.runOnMainSync { wholeTexts(v) }

    /** กดปุ่มแล้วเลือกจากเมนู: เห็นครบทุกตัวเลือก มีเครื่องหมายถูกตัวเดียว ช่องกดสูงพอ ไม่ตกจอ */
    /** ปุ่มภาษา: แตะแล้วเปลี่ยนเลย */
    private fun choose(i: Int, name: String = "") { val out = !a.sheet.isShown; if (out) { ins.runOnMainSync { a.openSheet() }; SystemClock.sleep(300) }; tap(a.langSet.getChildAt(i)); if (out) ins.runOnMainSync { a.closeSheet() }; SystemClock.sleep(350); assertEquals(if (i == 0) "th" else "en", ctx.getSharedPreferences("freeturn", 0).getString("lang", "")); if (name != "") shot(name) }
    /** ไม่ให้หน้าจอดับ: 0 ปิด · 1 แอปนี้ · 2 ทุกแอป ผ่านสวิตช์สองตัวในหน้าตั้งค่า */
    private fun awake(k: Int, go: (View) -> Unit = { v -> ins.runOnMainSync { v.performClick() } }) { if (k == 0) { if (a.awakeRow.isChecked) go(a.awakeRow) } else { if (!a.awakeRow.isChecked) go(a.awakeRow); SystemClock.sleep(200); if (a.allRow.isChecked != (k == 2)) go(a.allRow) } }
    /** ขนาดตัวหนังสือทั้งหน้าอยู่ในชุดเดียวกัน 14 16 18 24 และไม่ถูกย่อ */
    private fun sizes(v: View) { if (!v.isShown) return; if (v is android.widget.TextView && v !is android.widget.Switch && v.text.isNotEmpty()) { val z = v.textSize / a.resources.displayMetrics.scaledDensity; assertTrue("ขนาด $z ${v.text}", listOf(14f, 16f, 18f, 24f).any { abs(it - z) < .45f }) }
        if (v is ViewGroup) for (i in 0 until v.childCount) sizes(v.getChildAt(i)) }
    @Test fun a_firstOpen() { wipe(); lang("th"); start(); assertTrue(a.bigBtn.isShown); assertFalse(a.fitBtn.isEnabled); check(a.window.decorView); shot("ft_01_first_th")
        run { assertEquals("หน้าแรกมีปุ่มตั้งค่าปุ่มเดียว", 1, a.emptyTop.childCount); assertTrue("${box(a.emptyInfo)}", box(a.emptyInfo).left > W / 2); assertEquals(2, a.emptyTitle.lineCount) }
        run { fun hug() { check(a.window.decorView); ins.runOnMainSync { sizes(a.window.decorView) }; val g = a.emptyTop; assertTrue(box(a.emptyInfo).right <= W); val d = a.resources.displayMetrics.density
                for (i in 0..0) { val b = g.getChildAt(i) as android.widget.TextView; assertNull("ไอคอนต้องอยู่ข้างคำ ไม่ใช่ข้างบน", b.compoundDrawables[1]); assertEquals(1, b.lineCount); val top = false; if (!top) assertTrue("ตัวหนังสือห่างไอคอน ${b.text}", abs(b.width - b.compoundPaddingLeft - b.compoundPaddingRight - b.layout.getLineWidth(0)) <= 3 * d); if (!top) assertTrue("ไม่กลางปุ่ม ${b.text}", abs(b.paddingLeft - b.paddingRight) <= 2) } }
            hug(); val big = box(a.bigBtn); val one = box(a.emptyInfo); choose(1); assertEquals("Settings", a.emptyInfo.text.toString()); assertEquals("ปุ่มขยับตอนเปลี่ยนภาษา", one, box(a.emptyInfo)); hug(); shot("ft_9b_first_en"); assertEquals(big, box(a.bigBtn)); ins.runOnMainSync { a.lookRow.performClick() }; SystemClock.sleep(300); assertEquals("dark", ctx.getSharedPreferences("freeturn", 0).getString("look", "")); hug(); shot("ft_9d_first_en_dark")
            choose(0); ins.runOnMainSync { a.lookRow.performClick() }; SystemClock.sleep(300); assertEquals("light", ctx.getSharedPreferences("freeturn", 0).getString("look", "")); hug(); shot("ft_01c_first_th"); }
        ins.runOnMainSync { a.openSheet() }; val im = shot("ft_01b_settings_empty"); val b = box(a.demo); val d = a.resources.displayMetrics.density; fun g(x: Float, y: Float) = Color.green(im.getPixel((b.left + x * d).toInt(), (b.top + y * d).toInt()))
        val mid = b.width() / d / 2; assertTrue("ต้องแบ่งครึ่งพอดี", abs(g(mid - 11f, 11f) - 255) < 4 && abs(g(mid - 33f, 11f) - 0xD0) < 4 && g(mid + 11f, 11f) < 0x50 && g(20f, 33f) > 0xC0 && g(mid * 2 - 33f, 11f) < 0x50); check(a.sheet); assertTrue(a.autoRow.isChecked)
        assertNotNull(jobs().getPendingJob(AutoUpdate.DAILY)); ins.runOnMainSync { a.autoLine.performClick() }; assertNull("ปิดแล้วต้องไม่ทำเอง", jobs().getPendingJob(AutoUpdate.DAILY)); ins.runOnMainSync { a.autoLine.performClick() }; assertNotNull(jobs().getPendingJob(AutoUpdate.DAILY)) }
    private fun jobs() = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as android.app.job.JobScheduler

    @Test fun b_twoFingers() {
        lang("th"); start(); load(pic("a.jpg", 3000, 4000)); shot("ft_02_opened"); assertFalse(a.fitBtn.isEnabled)
        val s0 = a.view.pose.scale
        twist(37f, 1f); assertEquals(37f, a.view.pose.rot, .6f); assertEquals(s0, a.view.pose.scale, s0 * .02f); assertTrue(a.fitBtn.isEnabled); shot("ft_03_turned37")
        twist(80f, 1.8f, 60f, 90f); assertEquals(117f, a.view.pose.rot, 1f); assertEquals(1.8f, a.view.pose.scale / s0, .04f); shot("ft_04_turned_zoomed")
        twist(-160f, .5f); assertEquals(-43f, a.view.pose.rot, 1.5f)
        val x = a.view.pose.cx; val t = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, t, listOf(floatArrayOf(500f, 900f))); for (i in 1..10) { SystemClock.sleep(12); send(MotionEvent.ACTION_MOVE, t, listOf(floatArrayOf(500f + i * 12, 900f))) }; send(MotionEvent.ACTION_UP, t, listOf(floatArrayOf(620f, 900f)))
        assertTrue(a.view.pose.cx - x > 60f)
        assertFalse(a.bar.isShown); tapAt(W / 2f, H * .4f); assertFalse(a.bar.isShown)   // แตะรูปแล้วแถบไม่เด้ง
        val at = box(a.barBtn); val p0 = a.view.pose.save(); tap(a.barBtn); assertTrue(a.openBtn.isShown); assertEquals(at, box(a.barBtn)); assertEquals(p0, a.view.pose.save()); shot("ft_05_bar_open")
        noOverlap()
        twist(15f, .9f); assertTrue(a.bar.isShown)   // หมุนต่อได้ แถบอยู่ที่เดิม
        tap(a.barBtn); assertFalse(a.bar.isShown); assertEquals(at, box(a.barBtn)); bar(true)
        tap(a.fitBtn); until { a.view.pose.isFit }; assertFalse(a.fitBtn.isEnabled); shot("ft_06_fit_again")
    }

    @Test fun c_remembers() {
        start(); load(pic("b.jpg", 2400, 1600)); twist(25f, 1.4f); val r = a.view.pose.rot; val s = a.view.pose.scale; val x = a.view.pose.cx; assertEquals(25f, r, .6f)
        ins.runOnMainSync { a.finish() }; SystemClock.sleep(1200); start(); until { a.view.bitmap != null }
        assertEquals(r, a.view.pose.rot, .01f); assertEquals(s, a.view.pose.scale, 1e-3f); assertEquals(x, a.view.pose.cx, 1f); shot("ft_07_reopened_same")
    }

    @Test fun d_cameraRotationAndHuge() {
        start(); load(pic("exif.jpg", 1600, 1200, 6)); assertEquals(1200, a.view.bitmap!!.width); assertEquals(1600, a.view.bitmap!!.height)
        load(pic("huge.jpg", 9000, 6000)); assertEquals(4096, a.view.bitmap!!.width); twist(60f, 3f); shot("ft_08_huge")
        load(pic("long.jpg", 600, 8000)); assertEquals(4096, a.view.bitmap!!.height)
    }

    @Test fun e_badFileKeepsOld() {
        lang("th"); start(); load(pic("ok.jpg", 1000, 1000)); val old = a.view.bitmap
        val f = File(ctx.cacheDir, "bad.jpg").apply { writeText("not a photo") }
        ins.runOnMainSync { a.open(Uri.fromFile(f)) }; SystemClock.sleep(1200); assertSame(old, a.view.bitmap); shot("ft_09_bad_file")
    }

    @Test fun f_settings() {
        lang("th"); start(); load(pic("s.jpg", 1500, 2000)); twist(20f, 1f); val r = a.view.pose.rot
        bar(true); tap(a.infoBtn); assertTrue(a.sheet.isShown); shot("ft_10_settings_th"); check(a.sheet); val rowsH = listOf<View>(a.lookBtn, a.updBtn, a.autoLine, a.howRow, a.logRow).map { box(it).height() }; assertTrue("$rowsH", rowsH.max() - rowsH.min() <= 2)
        val y = box(a.langBtn)
        ins.runOnMainSync { sizes(a.sheet) }; choose(1, "ft_9f_menu_set_lang"); assertTrue(a.langSet.getChildAt(1).isSelected); check(a.sheet); ins.runOnMainSync { sizes(a.sheet) }; shot("ft_11_settings_en"); assertEquals(y, box(a.langBtn)); tap(a.lookRow); SystemClock.sleep(300); assertTrue(a.lookRow.isChecked); ins.runOnMainSync { sizes(a.sheet) }; shot("ft_12_settings_en_dark"); choose(0); shot("ft_13_settings_th_dark"); assertEquals(y, box(a.langBtn))
        // เลื่อนลงแล้วสลับภาษา ต้องอยู่ที่เดิม · แถบเลื่อนมีผลทันทีและจำค่า
        ins.runOnMainSync { a.iconBar.progress = 5 }; shot("ft_13b_levels_low"); assertEquals(20, ctx.getSharedPreferences("freeturn", 0).getInt("iconA", 0))
        // ปุ่มกลับเป็นค่าเดิมท้ายเส้นปรับ: คืนเฉพาะความเข้ม แล้วตัวเองจางลง
        run { val c = ctx.getSharedPreferences("freeturn", 0); val rest = (c.all - "iconA").toString(); assertTrue(a.resetBtn.isEnabled); assertEquals(box(a.iconBar).exactCenterY(), box(a.resetBtn).exactCenterY(), 2f); tap(a.resetBtn); SystemClock.sleep(300); assertEquals(75, c.getInt("iconA", 0)); assertFalse(a.resetBtn.isEnabled); assertEquals(rest, (c.all - "iconA").toString()); shot("ft_13b_levels_reset"); ins.runOnMainSync { a.iconBar.progress = 5 } }
        // เปิดหัวข้อท้ายหน้า: เลื่อนให้หัวข้อกับเนื้อหาเห็น · ปิด: กลับที่เดิม
        ins.runOnMainSync { a.scroll.scrollTo(0, 99999) }; SystemClock.sleep(200); val y0 = a.scroll.scrollY; ins.runOnMainSync { a.logRow.performClick() }; SystemClock.sleep(900); val top = box(a.logRow).top - box(a.scroll).top; check(a.sheet); shot("ft_13d_history_open"); assertTrue("$top", top >= 0 && (top <= 200 || box(a.tLog).bottom <= box(a.scroll).bottom))
        val log = a.tLog.text.toString(); assertTrue(log, log.startsWith("v" + ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName + " (")); assertFalse(log, log.contains("one finger")); assertEquals(3, Regex("(?m)^v\\d").findAll(log).count()); ins.runOnMainSync { a.logRow.performClick() }; SystemClock.sleep(900); assertEquals(y0, a.scroll.scrollY)
        ins.runOnMainSync { a.howRow.performClick() }; SystemClock.sleep(900); shot("ft_13e_how_open"); ins.runOnMainSync { a.logRow.performClick() }; SystemClock.sleep(900); check(a.sheet); ins.runOnMainSync { a.scroll.scrollTo(0, 500) }; val sy = a.scroll.scrollY; assertTrue(sy > 100); shot("ft_13c_settings_scrolled"); for (i in listOf(1, 0)) { ins.runOnMainSync { a.langBtn.performClick() }; SystemClock.sleep(300); assertEquals(sy, a.scroll.scrollY) }
        assertTrue(a.view.keepScreenOn); awake(0); assertFalse(a.view.keepScreenOn); awake(1); assertTrue(a.view.keepScreenOn)
        ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); SystemClock.sleep(300); assertFalse(a.sheet.isShown); assertEquals(r, a.view.pose.rot, 0f); shot("ft_14_dark"); ins.runOnMainSync { a.resetBtn.performClick() }; bar(false); assertEquals(75 * 255 / 100, a.barBtn.see); shot("ft_14b_dark_hidden"); lang("en"); 
    }

    @Test fun g_englishFirst() { wipe(); lang("en", "dark"); start(); check(a.window.decorView); shot("ft_15_first_en_dark") }

    /** แถบต้องพอดีบนจอแคบและตัวหนังสือใหญ่ · ไอคอนต้องเห็นบนรูปดำล้วน/ขาวล้วน */
    @Test fun g2_narrowAndContrast() {
        pref { remove("iconA") }; lang("en"); start(); load(solid("k.png", Color.BLACK)); val k1 = shot("ft_23_on_black"); load(solid("w.png", Color.WHITE)); val k2 = shot("ft_24_on_white")
        fun mid(b: Bitmap, dark: Boolean): Int { val q = box(a.barBtn); var v = if (dark) 0 else 255; for (px in q.left until q.right) for (py in q.top until q.bottom) { val g = Color.green(b.getPixel(px, py)); v = if (dark) max(v, g) else min(v, g) }; return v }
        assertTrue("white icon on black", mid(k1, true) > 130); assertTrue("ต้องมีเส้นดำบนรูปขาว", mid(k2, false) < 175)
        load(art("art.png")); bar(true); shot("ft_27_tray_on_art"); assertNull("เมนูบนต้องไม่มีแผ่นดำ", a.bar.background); assertNull(a.vbar.background)
        // แถบ "ไอคอน" มีผลเท่ากันทั้งตอนกางและตอนหุบ รวมสัญลักษณ์กับแม่กุญแจ · แผงเล่นไม่เกี่ยว
        ins.runOnMainSync { a.iconBar.progress = 40 - 15 }; SystemClock.sleep(300); assertEquals(.4f, a.bar.alpha, .01f); assertEquals(102, a.barBtn.see); shot("ft_28_tray_faint"); tap(a.lockBtn); bar(false); assertEquals(102, a.barBtn.see); shot("ft_28b_faint_locked"); bar(true); assertEquals(.4f, a.bar.alpha, .01f); tap(a.lockBtn); film(vid("clip.mp4")); assertEquals(1f, a.vbar.alpha, 0f); assertEquals(.4f, a.bar.alpha, .01f); shot("ft_28c_faint_video"); load(art("art.png")); pref { remove("iconA") }; end()
        fun sh(c: String) { ua.executeShellCommand(c).close(); SystemClock.sleep(2500) }
        sh("wm density 540"); try { start(); bar(true); shot("ft_25_narrow320_en"); bar(true); tap(a.infoBtn); check(a.sheet); shot("ft_25b_narrow_settings"); ins.runOnMainSync { a.closeSheet() }; tap(a.openBtn); SystemClock.sleep(1500); if (a.pickPage.isShown) { check(a.pickPage); shot("ft_25c_narrow_pick") }; ins.runOnMainSync { a.closeGallery() }; SystemClock.sleep(300); bar(true)
            noOverlap() } finally { end(); sh("wm density reset") }
        lang("th"); sh("settings put system font_scale 1.5"); try { start(); bar(true); shot("ft_26_bigfont_th"); tap(a.infoBtn); check(a.sheet); shot("ft_26b_bigfont_settings"); ins.runOnMainSync { a.closeSheet() }; noOverlap() } finally { end(); sh("settings put system font_scale 1.0") }
    }

    /** ชุดรูป: ปัดเปลี่ยน แต่ละรูปจำท่า ล็อก กลับด้าน เปิดแอปใหม่อยู่ที่เดิม */
    @Test fun g3_set() {
        wipe(); lang("th"); pref { remove("hintSet2") }; start(); loadAll(pic("p1.jpg", 1000, 1400), pic("p2.jpg", 1500, 1000), pic("p3.jpg", 900, 900)); assertEquals("1 / 3", a.countText.text.toString()); assertTrue(a.counter.isShown); shot("ft_30_set_opened")
        twist(30f, 1.3f); val r0 = a.view.pose.rot; assertEquals(30f, r0, .8f); assertEquals(0, a.view.at)
        swipe(-W * .6f); assertEquals(1, a.view.at); assertEquals(0f, a.view.pose.rot, 0f); assertEquals(1500, a.view.bitmap!!.width); shot("ft_31_second")
        twist(-50f, 1f); swipe(W * .6f); assertEquals(0, a.view.at); assertEquals(r0, a.view.pose.rot, 0f)
        swipe(W * .6f); assertEquals(0, a.view.at); val c0 = a.view.pose.cx; swipe(W * .6f); assertEquals("ปัดเลยต้นชุด รูปต้องกลับที่เดิม", c0, a.view.pose.cx, 1f)
        // ลากช้า = เลื่อนรูป ไม่เปลี่ยนไฟล์ ทั้งตอนพอดีจอและตอนซูม · ปัดเร็ว = เปลี่ยนไฟล์ รูปเดิมกลับที่ก่อนปัด
        swipe(-W * .3f, ms = 70); assertEquals("ลากช้าต้องไม่เปลี่ยนไฟล์", 0, a.view.at); assertEquals(0f, a.view.slide, 0f); assertTrue("ลากแล้วรูปต้องเลื่อน ${a.view.pose.cx} $c0", a.view.pose.cx < c0 - W * .12f); shot("ft_31b_dragged_in_set"); val c1 = a.view.pose.cx; swipe(-W * .6f); assertEquals(1, a.view.at); swipe(W * .6f); assertEquals(0, a.view.at); assertEquals("ปัดแล้วกลับมา รูปต้องอยู่ที่เดิม", c1, a.view.pose.cx, 1.5f)
        // ภาพระหว่างปัด
        val t = SystemClock.uptimeMillis(); send(MotionEvent.ACTION_DOWN, t, listOf(floatArrayOf(W * .8f, H * .5f))); for (k in 1..8) { SystemClock.sleep(14); send(MotionEvent.ACTION_MOVE, t, listOf(floatArrayOf(W * (.8f - .06f * k), H * .5f))) }; shot("ft_32_mid_swipe")
        send(MotionEvent.ACTION_UP, t, listOf(floatArrayOf(W * .32f, H * .5f))); SystemClock.sleep(600); assertEquals("หยุดนิ้วก่อนปล่อย = ลาก", 0, a.view.at); swipe(-W * .6f); assertEquals(1, a.view.at)
        for (o in listOf(false, true)) { bar(o); SystemClock.sleep(2300); assertFalse("ตัวบอกชุดต้องหายเอง กาง=$o", a.counter.isShown); bar(!o); assertFalse("กางหรือหุบเมนูต้องไม่เรียกตัวบอกชุด", a.counter.isShown); bar(o)
            swipe(-W * .6f, H * .3f); assertEquals(2, a.view.at); assertTrue("เปลี่ยนไฟล์แล้วตัวบอกชุดต้องขึ้น กาง=$o", a.counter.isShown); assertFalse(a.nextBtn.isEnabled); tap(a.prevBtn); SystemClock.sleep(400); assertEquals(1, a.view.at); assertTrue(a.counter.isShown) }
        swipe(-W * .6f, H * .3f); noOverlap(); shot("ft_33_tray_counter"); swipe(W * .6f, H * .3f); assertEquals(1, a.view.at)
        val r1 = a.view.pose.rot; val spots = { listOf(a.openBtn, a.outBtn, a.fitBtn, a.flipBtn, a.lockBtn, a.infoBtn, a.barBtn, a.bar).map { box(it) } }; val s0 = spots(); tap(a.lockBtn); assertTrue(a.view.locked); assertEquals("ล็อกแล้วปุ่มขยับ", s0, spots()); assertTrue(a.tip.isShown); noOverlap(); shot("ft_34_locked"); twist(40f, 1.5f); assertEquals(r1, a.view.pose.rot, 0f); tap(a.flipBtn); assertFalse(a.view.pose.flip); shot("ft_35_locked_says"); swipe(-W * .6f); assertEquals(2, a.view.at); swipe(W * .6f)
        bar(false); assertFalse(a.tip.isShown); shot("ft_36_locked_icon"); bar(true); tap(a.lockBtn); assertFalse(a.view.locked); tap(a.flipBtn); assertTrue(a.view.pose.flip); assertEquals(r1, a.view.pose.rot, 0f); shot("ft_37_mirrored")
        // ปัดรัวๆ ต้องไม่ค้างและไม่หลุดชุด
        for (k in 1..12) { val q = SystemClock.uptimeMillis(); val d = if (k % 4 < 2) -1 else 1; send(MotionEvent.ACTION_DOWN, q, listOf(floatArrayOf(W / 2f, 900f))); for (j in 1..4) { SystemClock.sleep(8); send(MotionEvent.ACTION_MOVE, q, listOf(floatArrayOf(W / 2f + d * j * 90, 900f))) }; send(MotionEvent.ACTION_UP, q, listOf(floatArrayOf(W / 2f + d * 360, 900f))) }
        SystemClock.sleep(900); assertEquals(0f, a.view.slide, 0f); until { a.view.bitmap != null }
        while (a.view.at != 1) swipe(if (a.view.at == 0) -W * .6f else W * .6f)
        // เริ่มปัดแล้ววางนิ้วที่สอง = หมุนต่อได้ ไม่เปลี่ยนรูป
        end(); start(); until { a.view.bitmap != null }; assertEquals(3, a.view.pages.size); assertEquals(1, a.view.at); assertTrue(a.view.pose.flip); assertEquals(r1, a.view.pose.rot, .02f)
        load(pic("solo.jpg", 800, 800)); assertEquals(1, a.view.pages.size); assertFalse(a.counter.isShown); assertFalse(a.view.locked)
    }

    /** ลากไอคอนไปทุกมุม ปุ่มต้องอยู่ในจอ ไม่ทับกัน ไอคอนไม่ขยับตอนกด และจำที่ไว้ */
    @Test fun g4_dragIcon() {
        lang("th"); pref { putBoolean("fabL", false); putFloat("fabY", 0f) }; start(); loadAll(art("d1.png"), pic("d2.jpg", 1000, 1400)); val p0 = a.view.pose.save()
        for ((k, q) in listOf(W * .1f to H * .98f, W * .9f to H * .97f, W * .3f to H * .5f, W * .8f to H * .02f, W * .02f to H * .01f).withIndex()) {
            dragIcon(q.first, q.second, if (k == 2) "ft_40_dragging" else null); val b = box(a.barBtn); assertFalse(a.bar.isShown); assertEquals(q.first < W / 2, b.left < W / 2); assertTrue("$b", b.top >= 0 && b.bottom <= H); assertTrue(b.left < 40 || b.right > W - 40)
            bar(true); assertEquals(b, box(a.barBtn)); noOverlap(); shot("ft_41_corner$k"); bar(false) }
        assertEquals(p0, a.view.pose.save()); dragIcon(W * .1f, H * .6f); val at = box(a.barBtn); end(); start(); until { a.view.bitmap != null }; assertEquals(at, box(a.barBtn))
        ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_90); SystemClock.sleep(2500); bar(true); noOverlap(); shot("ft_42_landscape_left"); ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); SystemClock.sleep(2000)
        pref { putBoolean("fabL", false); putFloat("fabY", 0f) }
    }

    /** สีพื้นหลัง: เลือกจากแถบ เปลี่ยนทันที จำไว้ ไอคอนยังอ่านออก */
    @Test fun g6_background() {
        lang("th"); pref { remove("bg"); remove("bgMine"); putBoolean("fabL", false); putFloat("fabY", 0f) }; start(); load(pic("bg.jpg", 1600, 900))
        fun corner() = shot("ft_zz_tmp").getPixel(W / 2, (H * .8f).toInt())
        assertEquals(0xFF808080.toInt(), corner())
        bar(true); tap(a.bgBtn); assertTrue(a.colorBox.isShown); assertFalse(Rect.intersects(box(a.bar), box(a.colorBox))); assertTrue(Rect(0, 0, W, H).contains(box(a.colorBox))); shot("ft_80_colors")
        tap(a.swatches[1]); assertEquals(-1, corner()); shot("ft_81_white"); tap(a.swatches[2]); assertEquals(0xFF000000.toInt(), corner())
        tap(a.swatches[3]); assertTrue(a.picker.isShown); assertTrue(Rect(0, 0, W, H).contains(box(a.colorBox))); ins.runOnMainSync { a.picker.pick(210f, .5f, .8f) }; val c = Color.HSVToColor(floatArrayOf(210f, .5f, .8f)); val k = corner(); assertTrue(abs(Color.red(c) - Color.red(k)) < 3 && abs(Color.blue(c) - Color.blue(k)) < 3); val im = shot("ft_82_own")
        val pb = box(a.picker); val hue = im.getPixel(pb.left + pb.width() / 3, pb.bottom - (19 * a.resources.displayMetrics.density).toInt()); assertTrue("แถบสีซีด ${Integer.toHexString(hue)}", Color.green(hue) > 240)
        val b = box(a.picker); tapAt(b.left + b.width() * .9f, b.top + b.height() * .2f); assertNotEquals(k, corner())
        val v = corner(); ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); SystemClock.sleep(300); assertFalse(a.colorBox.isShown); assertTrue(a.bar.isShown); end(); start(); until { a.view.bitmap != null }; assertEquals(v, corner())
        ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_90); SystemClock.sleep(2500); W = a.view.width; H = a.view.height; bar(true); tap(a.bgBtn); tap(a.swatches[3]); assertTrue("${box(a.colorBox)}", Rect(0, 0, W, H).contains(box(a.colorBox))); shot("ft_83_colors_land"); ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); SystemClock.sleep(2000)
        pref { remove("bg"); remove("bgMine") }
    }

    // ---------- วิดีโอ ----------
    private fun vid(n: String): Uri { val f = File(ctx.cacheDir, n); ins.context.assets.open(n).use { i -> f.outputStream().use { i.copyTo(it) } }; return Uri.fromFile(f) }
    private fun film(u: Uri) { val was = a.player; ins.runOnMainSync { a.open(u) }; until(25000) { a.player !== was && a.player?.ready == true && a.view.pages.size == 1 && a.view.bitmap != null }; SystemClock.sleep(400) }
    private fun vpos(): Long { var r = 0L; ins.runOnMainSync { r = a.player!!.pos }; return r }
    private fun on(f: () -> Unit) { ins.runOnMainSync(f); SystemClock.sleep(500) }
    /** ความสว่างของวิดีโอตรงจุดบนภาพ (ไม่ขึ้นกับการหมุน) */
    private fun lum(px: Float = .5f, py: Float = .5f): Int { val b = a.player!!.tv.getBitmap(320, 180)!!; return Color.green(b.getPixel((320 * px).toInt(), (180 * py).toInt())) }
    private fun videoTidy() { ins.runOnMainSync { val d = a.resources.displayMetrics.density; val v = box(a.vbar); val scr = Rect(0, 0, a.view.width, a.view.height); assertTrue("$v", scr.contains(v)); assertFalse("ทับแถบบน", Rect.intersects(v, box(a.bar)))
            val bs = listOf<View>(a.rateBtn, a.backStep, a.playBtn, a.fwdStep, a.volBtn).map { box(it) }; assertTrue("ปุ่มเล่นไม่กลาง", abs(bs[2].exactCenterX() - v.exactCenterX()) <= 2f); bs.forEach { assertTrue("$it", it.width() >= 47 * d && it.height() >= 47 * d && v.contains(it)) }; for (i in 1 until 5) assertFalse(Rect.intersects(bs[i], bs[i - 1]))
            // แถวเวลา: เวลาอยู่เหนือ 1x เล่นวนอยู่เหนือเสียง เลขไม่ทับเส้น ไม่ทับไอคอน
            fun word(t: android.widget.TextView): Pair<Float, Float> { if (t.layout == null) { t.measure(View.MeasureSpec.makeMeasureSpec(t.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(t.height, View.MeasureSpec.EXACTLY)) }; val b = box(t); val w = t.layout.getLineWidth(0); val x = b.left + t.totalPaddingLeft + t.layout.getLineLeft(0); return x to x + w }
            val nt = word(a.nowText); val dt = word(a.durText); val sb = box(a.seekBar); val lp = box(a.loopBtn); val l0 = sb.left + a.seekBar.paddingLeft; val l1 = sb.right - a.seekBar.paddingRight
            assertTrue("เวลาไม่ตรง 1x $nt ${bs[0]}", abs((nt.first + nt.second) / 2 - bs[0].exactCenterX()) <= 2 * d || a.nowText.text.length > 5); assertTrue("เล่นวนไม่ตรงเสียง $lp ${bs[4]}", abs(lp.exactCenterX() - bs[4].exactCenterX()) <= 2f); assertTrue("เลขชนเส้น $nt $l0 $l1 $dt", nt.second <= l0 - 3 * d && dt.first >= l1 + 3 * d); assertTrue("เลขชนเล่นวน", dt.second <= lp.exactCenterX() - 10 * d); assertTrue("เลขตกขอบ", nt.first >= v.left); assertTrue("เส้นสั้น ${l1 - l0}", l1 - l0 >= 80 * d)
            assertTrue(v.contains(box(a.wheel)) && box(a.wheel).top >= box(a.seekBar).bottom - 1 && box(a.wheel).bottom <= bs[0].top + 1 && a.wheel.height >= 38 * d); if (a.counter.isShown) for (o in listOf<View>(a.volBox, a.rateBox, a.lightPop, a.colorBox, a.undoBox)) if (o.isShown) assertFalse("ทับปุ่มนำออก", Rect.intersects(box(o), box(a.counter)))
            for (p in listOf<View>(a.volBox, a.rateBox, a.lightPop, a.awakePop, a.undoBox, a.counter, a.tip, a.colorBox, a.outBox)) if (p.isShown) { assertTrue("${box(p)}", scr.contains(box(p))); assertFalse("ทับแถบเล่น ${box(p)} $v", Rect.intersects(box(p), v)) } }; ins.runOnMainSync { markFree() }; check(a.vbar); check(a.volBox); check(a.rateBox); check(a.lightPop) }
    /** แตะ 2 ทีที่ตัววิดีโอ */
    private fun dbl(y: Float = H * .5f) { for (k in 0..1) { val t = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, t, W / 2f, y); SystemClock.sleep(30); touch(MotionEvent.ACTION_UP, t, W / 2f, y); if (k == 0) SystemClock.sleep(70) }; ins.waitForIdleSync() }

    /** วิดีโอทุกชนิด: ภาพขึ้น เดินหน้าจริง หมุนตามนิ้ว หยุดได้ */
    @Test fun g90_videoKinds() {
        lang("th"); wipe(); pref { putBoolean("fabL", false); putFloat("fabY", 0f); remove("vol"); remove("mute"); remove("rate"); remove("loop") }; start(); val log = StringBuilder(); var bad = 0
        for (n in listOf("clip.mp4", "clip.mov", "clip.mkv", "clip.webm", "clip.avi", "clip.wmv", "clip.flv", "clip.mpg", "clip.ts", "clip.3gp", "turned.mp4", "silent.mp4")) try {
            film(vid(n)); until { a.player!!.playing && a.player!!.ready }; SystemClock.sleep(300); val p0 = vpos(); SystemClock.sleep(1200); val p1 = vpos(); assertTrue("$p0 $p1", p1 > p0 || p0 > 4500)
            val b = a.view.bitmap!!; assertEquals("แนว", n == "turned.mp4", b.height > b.width); val r0 = a.view.pose.rot; twist(30f, 1f); assertEquals(r0 + 30f, a.view.pose.rot, 1.5f); assertEquals(a.view.pose.rot, a.player!!.tv.rotation, .01f)
            on { a.player!!.pause() }; SystemClock.sleep(500); val q0 = vpos(); val l0 = lum(); SystemClock.sleep(700); assertEquals(q0.toFloat(), vpos().toFloat(), 60f); assertEquals(l0.toFloat(), lum().toFloat(), 3f); assertTrue("มืดหมด $l0 ที่ $q0", l0 > 15 || q0 < 700)
            on { a.player!!.seek(4000) }; SystemClock.sleep(1500); val l1 = lum(); assertTrue("เลื่อนเวลาแล้วภาพไม่เปลี่ยน $l0 $l1 ${vpos()}", l1 > 90); assertTrue("${vpos()}", vpos() in 3300..4900)
            shot("ft_a0_" + n.replace('.', '_')); log.append("OK $n vlc=${a.player!!.usesVlc} dur=${a.player!!.dur} $l0>$l1\n")
        } catch (e: Throwable) { bad++; try { shot("ft_a0_bad_" + n.replace('.', '_')) } catch (x: Throwable) {}; log.append("BAD $n vlc=${a.player?.usesVlc} $e\n") }
        File(ctx.getExternalFilesDir(null), "shots/video_kinds.txt").writeText("$log"); assertEquals("$log", 0, bad)
        val was = a.view.pages; ins.runOnMainSync { a.open(vid("junk.mp4")) }; until(20000) { a.noteText().contains("เปิดไฟล์นี้ไม่ได้") }; assertSame(was, a.view.pages); shot("ft_a1_broken")
        // ไฟล์ขาดครึ่ง: เปิดได้เท่าที่มี หรือบอกว่าเล่นไม่ได้ ห้ามค้างเงียบ
        val p0 = a.player; ins.runOnMainSync { a.open(vid("cut.mp4")) }; until(30000) { a.player !== p0 && a.player?.ready == true || a.noteText().contains("ไม่ได้") && a.player !== p0 }; shot("ft_a1b_cut")
    }

    /** ทุกปุ่มบนแถบเล่น */
    /** คลิปที่เล่นค้างไว้: สลับไปแล้วกลับมา ปิดเปิดแอป พับแอป ต้องเห็นภาพเวลานั้นตั้งแต่แรก ไม่แวบต้นคลิป (เฟรมแรกของคลิปทดสอบเป็นสีดำ) */
    @Test fun g97_clipStays() {
        fun mid(b: Bitmap?) = if (b == null) -1 else Color.green(b.getPixel(b.width / 2, b.height / 2))
        for ((n, m) in listOf("clip.mp4" to "clip.mp4", "clip.avi" to "clip.avi")) {
            lang("th"); wipe(); pref { putBoolean("loop", true); remove("rate") }; start(); val two = File(ctx.cacheDir, "two_$m").apply { ins.context.assets.open(m).use { i -> outputStream().use { i.copyTo(it) } } }
            loadAll(vid(n), Uri.fromFile(two)); until(20000) { a.player?.ready == true }; ins.runOnMainSync { a.player!!.pause() }; SystemClock.sleep(600); on { a.player!!.seek(3000) }; SystemClock.sleep(1500); val want = lum(); assertTrue("$n $want", want > 60)
            fun seen(tag: String) { val t = SystemClock.uptimeMillis(); val log = StringBuilder(); var bad = 0; var up = false; while (SystemClock.uptimeMillis() - t < 3500) { var v = -1; var r = false; ins.runOnMainSync { val p = a.player; r = p?.ready == true; v = if (r) mid(p!!.tv.getBitmap(320, 180)) else mid(a.view.page?.bmp) }
                    if (v >= 0 && abs(v - want) > 25) { bad++; log.append(" ${SystemClock.uptimeMillis() - t}ms:$v/$r") }; if (r) up = true; SystemClock.sleep(25) }
                assertEquals("$n $tag want=$want$log", 0, bad); assertTrue("$n $tag ไม่ขึ้น", up); assertEquals("$n $tag", 3000f, vpos().toFloat(), if (n.endsWith("avi")) 700f else 250f) }
            swipe(-W * .6f); assertEquals(1, a.view.at); until(20000) { a.player?.ready == true }; SystemClock.sleep(600); assertEquals("ภาพใต้ตัวเล่น $n", want.toFloat(), mid(a.view.pages[0].bmp).toFloat(), 25f)
            swipe(W * .6f); assertEquals(0, a.view.at); seen("สลับกลับ")
            end(); start(); until(15000) { a.view.bitmap != null }; seen("ปิดเปิดแอป")
            end(); File(ctx.filesDir, "sets").walk().filter { it.name.endsWith(".last") }.forEach { it.delete() }; start(); until(15000) { a.view.bitmap != null }; if (n.endsWith("mp4")) seen("มาจากรุ่นเก่า") else until(20000) { a.player?.ready == true }
            ua.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); SystemClock.sleep(1500); ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); SystemClock.sleep(300); seen("กลับจากแอปอื่น"); assertEquals("พับแอป $n", want.toFloat(), mid(a.view.page?.bmp).toFloat(), 25f)
            // กลับมาเล่นต่อจากเดิม
            ins.runOnMainSync { a.player!!.play() }; SystemClock.sleep(1200); assertTrue(vpos() > 3200); end()
        }
    }
    @Test fun g91_videoControls() {
        lang("th"); wipe(); pref { putBoolean("fabL", false); putFloat("fabY", 0f); remove("vol"); remove("mute"); remove("rate"); remove("loop"); putBoolean("hintVid", true) }; start(); pref { remove("hintVid") }; film(vid("clip.mp4")); assertTrue(a.vbar.isShown); assertFalse("เมนูบนต้องไม่กางเอง", a.bar.isShown); assertTrue(a.noteText().contains("สองครั้ง")); videoTidy(); shot("ft_a2_controls"); until { a.wheel.still }
        tap(a.playBtn); assertFalse(a.player!!.playing); until { !a.wheel.still }; shot("ft_a3_paused")
        // แตะ 2 ที = เล่น/หยุด แผงไม่เปลี่ยน · แตะ 1 ที = แผงอย่างเดียว · ซ่อนแผงอยู่ก็แตะ 2 ทีได้
        dbl(); assertTrue("แตะ 2 ทีไม่เล่น", a.player!!.playing); assertTrue(a.flash.isShown); shot("ft_a3b_double_tap"); SystemClock.sleep(800); assertFalse(a.flash.isShown); assertTrue(a.vbar.isShown); dbl(); assertFalse(a.player!!.playing); SystemClock.sleep(900); assertTrue(a.vbar.isShown)
        tapAt(W / 2f, H * .5f); assertFalse(a.vbar.isShown); assertFalse(a.player!!.playing); dbl(); assertTrue(a.player!!.playing); SystemClock.sleep(900); assertFalse("แผงเด้งเอง", a.vbar.isShown); dbl(); assertFalse(a.player!!.playing); SystemClock.sleep(800); bar(true); assertFalse("กางเมนูแล้วแผงตามมา", a.vbar.isShown); tapAt(W / 2f, H * .5f); assertTrue(a.vbar.isShown); assertTrue("เมนูหุบตาม", a.bar.isShown); noOverlap(); videoTidy(); shot("ft_a3c_both"); bar(false); assertTrue(a.vbar.isShown)
        // ความสว่างในแผงเล่น มีปุ่มกลับเท่าเดิม
        bar(true); tap(a.sunBtn); beside(a.sunBtn, a.lightPop); assertFalse(a.lightPop.reset.isEnabled); videoTidy(); val lb = box(a.lightPop.bar); tapAt(lb.exactCenterX(), lb.top + lb.height() * .2f); assertTrue(a.view.page!!.light in 50..80); assertEquals("+${a.view.page!!.light}", a.lightPop.text.text.toString()); shot("ft_a3d_light"); tap(a.lightPop.reset); assertEquals(0, a.view.page!!.light); tapAt(W / 2f, H * .5f); assertFalse(a.lightPop.isShown); assertTrue("แตะปิดกล่องก่อน แผงยังอยู่", a.vbar.isShown); bar(false)
         on { a.player!!.seek(1000) }; SystemClock.sleep(900); val l0 = lum(); val p0 = vpos()
        repeat(10) { tap(a.fwdStep) }; SystemClock.sleep(700); val p1 = vpos(); val l1 = lum(); assertEquals("$p0 $p1", 400f, (p1 - p0).toFloat(), 60f); assertTrue("เฟรม $l0 $l1", l1 - l0 in 6..18); repeat(5) { tap(a.backStep) }; SystemClock.sleep(500); assertEquals(200f, (vpos() - p0).toFloat(), 60f)
        tap(a.playBtn); assertTrue(a.player!!.playing); on { a.player!!.seek(100) }; tap(a.fwdStep); SystemClock.sleep(300); val j = vpos(); assertTrue("$j", j > 4500 || j < 1500)
        // เสียง
        tap(a.volBtn); assertTrue(a.volBox.isShown); videoTidy(); val b = box(a.volBar); tapAt(b.exactCenterX(), b.top + b.height() * .15f); assertTrue(a.player!!.volume in 150..190); assertEquals("${a.player!!.volume}%", a.volText.text.toString()); shot("ft_a4_volume"); tap(a.muteBtn); assertTrue(a.player!!.mute); shot("ft_a5_mute"); tap(a.muteBtn); assertFalse(a.player!!.mute); val vol = a.player!!.volume; tap(a.volBtn); assertFalse(a.volBox.isShown)
        // ความเร็ว
        tap(a.rateBtn); assertTrue(a.rateBox.isShown); videoTidy(); shot("ft_a6_speed"); tap(a.rates[0]); assertFalse(a.rateBox.isShown); assertEquals("0.25x", a.rateBtn.text.toString()); on { a.player!!.seek(1000) }; SystemClock.sleep(600); val s0 = vpos(); SystemClock.sleep(2000); val ds = vpos() - s0; assertTrue("ช้า $ds", ds in 200..900)
        tap(a.rateBtn); tap(a.rates[2])
        // กดหยุดตรงจังหวะที่กำลังวนกลับต้น ต้องหยุดจริง
        for (n in listOf("clip.avi", "clip.mp4")) { film(vid(n)); for (d in listOf(250L, 420L, 600L)) { on { a.player!!.play(); a.player!!.seek(5700) }; SystemClock.sleep(d - 200); on { a.player!!.pause() }; SystemClock.sleep(900); assertFalse("$n $d", a.player!!.playing); val z = vpos(); SystemClock.sleep(500); assertEquals("$n $d", z.toFloat(), vpos().toFloat(), 80f)
            on { a.player!!.toggle() }; assertTrue("$n $d เล่นต่อ", a.player!!.playing); SystemClock.sleep(900); val z2 = vpos(); SystemClock.sleep(400); assertTrue("$n $d เดินต่อ", vpos() != z2) }
            on { a.player!!.seek(5700) }; for (k in 1..7) { ins.runOnMainSync { a.player!!.toggle() }; SystemClock.sleep(110) }; SystemClock.sleep(1500); assertFalse("$n กดรัว", a.player!!.playing); val e1 = vpos(); SystemClock.sleep(500); assertEquals("$n กดรัว", e1.toFloat(), vpos().toFloat(), 80f); on { a.player!!.play() } }; on { a.player!!.play() }
        // เล่นวนกับไม่วน
        on { a.player!!.seek(5400) }; SystemClock.sleep(2500); assertTrue(a.player!!.playing); assertTrue(vpos() < 4500); tap(a.loopBtn); on { a.player!!.seek(5400) }; until { !a.player!!.playing }; SystemClock.sleep(300); assertTrue("${vpos()}", vpos() > 5500); tap(a.playBtn); SystemClock.sleep(900); assertTrue(a.player!!.playing); assertTrue(vpos() < 3000); tap(a.loopBtn)
        // ลากแถบเวลา
        val k = box(a.seekBar); tapAt(k.left + k.width() * .7f, k.exactCenterY()); until { a.player!!.playing }; assertTrue("${vpos()}", vpos() in 3300..5990 || vpos() < 400)
        // แตะภาพ ซ่อน/แสดงแถบ · สีพื้น · ล็อกแล้วยังกดเล่นได้
        tapAt(W / 2f, H * .5f); assertFalse(a.vbar.isShown); assertFalse(a.bar.isShown); shot("ft_a7_hidden"); tapAt(W / 2f, H * .5f); assertTrue(a.vbar.isShown); assertFalse(a.bar.isShown); bar(true); tap(a.bgBtn); videoTidy(); tap(a.swatches[3]); videoTidy(); shot("ft_a8_color"); tap(a.swatches[0]); tap(a.bgBtn); if (a.colorBox.isShown) tap(a.bgBtn)
        tap(a.lockBtn); val rot = a.view.pose.rot; twist(40f, 1f); assertEquals(rot, a.view.pose.rot, .01f); if (!a.vbar.isShown) tapAt(W / 2f, H * .5f); tap(a.playBtn); assertFalse(a.player!!.playing); tap(a.lockBtn)
        // กลับด้านแล้วแถบแดงซ้ายไปขวา
        tap(a.fitBtn); SystemClock.sleep(500); tap(a.flipBtn); SystemClock.sleep(400); assertTrue(a.player!!.tv.scaleX < 0); val f = shot("ft_a9_mirror"); val y = H / 2; assertTrue("${Integer.toHexString(f.getPixel(W - 12, y))}", Color.red(f.getPixel(W - 12, y)) > Color.green(f.getPixel(W - 12, y)) + 60); assertTrue(Color.red(f.getPixel(12, y)) < Color.green(f.getPixel(12, y)) + 40)
        // พับแอปแล้วกลับมา: หยุดเอง ภาพเดิมยังอยู่ เล่นต่อได้
        on { a.player!!.seek(3000) }; SystemClock.sleep(700); val lp = lum(); tap(a.playBtn); ua.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); SystemClock.sleep(1500); assertFalse(a.player!!.playing); val stop = vpos()
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); SystemClock.sleep(2500); assertEquals(stop.toFloat(), vpos().toFloat(), 80f); val back = shot("ft_b0_back"); val mid = back.getPixel(W / 2, H / 2); assertTrue("ภาพหาย ${Integer.toHexString(mid)}", Color.green(mid) > 60 && abs(lum() - lp) < 60)
        if (!a.vbar.isShown) tapAt(W / 2f, H * .5f); tap(a.playBtn); SystemClock.sleep(900); assertTrue(vpos() > stop + 200 || vpos() < stop); on { a.player!!.pause(); a.player!!.seek(2000) }; SystemClock.sleep(600)
        // ปิดแอปเปิดใหม่: หยุดอยู่ที่เดิม เสียงเท่าเดิม
        end(); start(); until(15000) { a.player?.ready == true }; SystemClock.sleep(500); assertFalse(a.player!!.playing); assertEquals(2000f, vpos().toFloat(), 80f); assertEquals(vol, a.player!!.volume); pref { remove("vol") }
    }

    /** ชุดผสมรูปกับวิดีโอ · จอแคบ ตัวหนังสือใหญ่ แนวนอน ไอคอนอยู่ล่าง · ชนิดที่ใช้ตัวเล่นสำรองก็คุมได้ */
    @Test fun g92_videoMixed() {
        fun sh(c: String) { ua.executeShellCommand(c).close(); SystemClock.sleep(2500) }
        lang("en", "dark"); wipe(); pref { putBoolean("fabL", false); putFloat("fabY", 0f); remove("rate"); remove("loop"); putBoolean("hintVid", true) }; start(); loadAll(pic("m1.jpg", 1000, 1400), vid("clip.avi"), vid("clip.mp4"), pic("m2.jpg", 900, 900)); assertNull(a.player)
        swipe(-W * .6f, H * .3f); until(15000) { a.player?.ready == true }; assertTrue(a.player!!.usesVlc); assertFalse("ปัดมาเจอครั้งแรกต้องหยุดรอ", a.player!!.playing); assertTrue(a.vbar.isShown); tap(a.playBtn); SystemClock.sleep(900); assertTrue(a.player!!.playing)
        // ทิ้งไว้ยังไงกลับมาเป็นอย่างนั้น: เล่นอยู่ = เล่นต่อ · หยุดอยู่ = หยุดที่เดิม
        swipe(W * .6f, H * .3f); assertNull(a.player); swipe(-W * .6f, H * .3f); until(15000) { a.player?.ready == true }; SystemClock.sleep(900); assertTrue("เล่นอยู่ต้องเล่นต่อ", a.player!!.playing); swipe(-W * .6f, H * .3f); until(15000) { a.player?.ready == true && a.view.at == 2 }; assertFalse(a.player!!.playing); on { a.player!!.seek(3000) }; SystemClock.sleep(900); val stay = vpos()
        swipe(-W * .6f, H * .3f); assertNull(a.player); swipe(W * .6f, H * .3f); until(15000) { a.player?.ready == true && a.view.at == 2 }; SystemClock.sleep(1500); assertFalse("หยุดอยู่ต้องไม่เล่นเอง", a.player!!.playing); assertEquals(stay.toFloat(), vpos().toFloat(), 80f); swipe(W * .6f, H * .3f); until(15000) { a.player?.ready == true && a.view.at == 1 }; SystemClock.sleep(900); assertTrue(a.player!!.playing); if (!a.vbar.isShown) tapAt(W / 2f, H * .5f); SystemClock.sleep(400); videoTidy(); shot("ft_b1_set_en"); bar(true); noOverlap(); videoTidy(); bar(false)
        tap(a.playBtn); SystemClock.sleep(400); assertFalse("ไม่หยุด", a.player!!.playing); on { a.player!!.volume = 170; a.player!!.speed = 2f }; tap(a.playBtn); SystemClock.sleep(600); assertTrue("ไม่เล่นต่อ", a.player!!.playing); on { a.player!!.seek(5300) }; SystemClock.sleep(2500); assertTrue("วน", a.player!!.playing); val seen = (1..12).map { SystemClock.sleep(150); vpos() }; assertTrue("วนแล้วไม่เดิน $seen", seen.distinct().size > 4)
        tap(a.loopBtn); on { a.player!!.seek(5300) }; until { !a.player!!.playing }; on { a.player!!.seek(1000) }; SystemClock.sleep(1500); assertFalse(a.player!!.playing); assertTrue("${vpos()}", vpos() in 500..1700); tap(a.playBtn); SystemClock.sleep(900); assertTrue(a.player!!.playing); tap(a.loopBtn)
        swipe(-W * .6f, H * .3f); until(15000) { a.player?.ready == true && a.view.at == 2 }; assertFalse(a.player!!.usesVlc); swipe(-W * .6f, H * .3f); SystemClock.sleep(500); assertNull(a.player); assertFalse(a.vbar.isShown); repeat(3) { swipe(W * .7f, H * .3f, 2) }; SystemClock.sleep(1200); assertEquals(0, a.view.at); assertNull(a.player)
        end(); sh("wm density 540"); sh("settings put system font_scale 1.3")
        try { for (l in listOf("th", "en")) { lang(l); start(); film(vid("clip.mp4")); if (!a.vbar.isShown) tapAt(W / 2f, H * .5f); SystemClock.sleep(400); videoTidy(); bar(true); noOverlap(); videoTidy(); tap(a.volBtn); videoTidy(); noOverlap(); shot("ft_b2a_narrow_vol_$l"); tap(a.sunBtn); videoTidy(); beside(a.sunBtn, a.lightPop); shot("ft_b2b_narrow_light_$l"); tap(a.rateBtn); videoTidy(); noOverlap(); shot("ft_b2_narrow_$l"); end() } } finally { sh("wm density reset"); sh("settings put system font_scale 1.0") }
        lang("th"); pref { putFloat("fabY", 1f); putBoolean("fabL", true) }; start(); film(vid("clip.mp4")); SystemClock.sleep(400); videoTidy(); tap(a.volBtn); videoTidy(); shot("ft_b3_icon_below"); tap(a.volBtn); pref { putFloat("fabY", 0f); putBoolean("fabL", false) }; end(); start()
        ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_90); SystemClock.sleep(2500); W = a.view.width; H = a.view.height; film(vid("clip.mp4")); if (!a.vbar.isShown) tapAt(W / 2f, H * .5f); SystemClock.sleep(400); videoTidy(); bar(true); tap(a.bgBtn); tap(a.swatches[3]); videoTidy(); shot("ft_b4_land"); tap(a.swatches[0]); ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); SystemClock.sleep(2000); pref { remove("bgMine") }
    }

    /** กล่อง "เลือกจากที่อื่น": อยู่เหนือปุ่ม ไม่ตกจอ สองแถว กดย้อนกลับปิดแค่กล่อง (เครื่องจำลองอาจไม่มี Google Photos จึงเปิดกล่องเดียวกับปุ่มโดยตรง) */
    @Test fun i_places() {
        for ((l, c) in listOf("th" to "light", "en" to "dark")) { end(); lang(l, c); wipe(); pref { putInt("tab", 0); remove("album"); putBoolean("hintPick", true) }; start(); load(pic("places.jpg", 800, 800)); bar(true); tap(a.openBtn); until { a.otherBtn.isShown }; SystemClock.sleep(800)
            lateinit var pop: android.widget.PopupWindow; on { pop = a.places() }; SystemClock.sleep(500); shot("ft_s0_places_$l"); val v = pop.contentView as ViewGroup; val b = IntArray(2).also { v.getLocationOnScreen(it) }.let { Rect(it[0], it[1], it[0] + v.width, it[1] + v.height) }; val o = IntArray(2).also { a.otherBtn.getLocationOnScreen(it) }; val d = a.resources.displayMetrics.density
            assertTrue("$b", b.left >= 0 && b.top >= 0 && b.right <= a.view.width); assertTrue("ทับปุ่ม $b ${o[1]}", b.bottom <= o[1]); assertEquals(2, v.childCount); for (i in 0..1) { val t = v.getChildAt(i) as android.widget.TextView; assertTrue(t.height >= 52 * d - 1); assertEquals("ตัดคำ ${t.text}", 1, t.lineCount) }
            ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); until { !pop.isShowing }; assertTrue(a.pickPage.isShown); assertFalse(a.isFinishing) }
        end(); lang("th", "light")
    }
    /** วิดีโอจากแอปที่ให้สิทธิ์ชั่วคราว: ต้องคัดลอกเก็บไว้ ต้นฉบับหายแล้วปิดเปิดแอปยังดูได้ */
    @Test fun i_temporaryVideo() {
        lang("th"); wipe(); start(); val r = ctx.contentResolver; val u = r.insert(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, android.content.ContentValues().apply { put("_display_name", "temporary.mp4"); put("mime_type", "video/mp4"); put("is_pending", 1) })!!
        try { ins.context.assets.open("clip.mp4").use { i -> r.openOutputStream(u)!!.use { i.copyTo(it) } }; on { a.onActivityResult(1, android.app.Activity.RESULT_OK, Intent().setData(u)) }; until(20000) { a.player?.ready == true }; assertEquals("file", a.player!!.clip.src.scheme); end() } finally { r.delete(u, null, null) }
        start(); until(20000) { a.player?.ready == true }; assertEquals("file", a.player!!.clip.src.scheme)
        // ไฟล์ที่เปิดไม่ได้ (โหลดไม่มา): บอกตรงๆ ชุดเดิมยังอยู่
        val p = a.view.pages; on { a.onActivityResult(1, android.app.Activity.RESULT_OK, Intent().setData(Uri.parse("content://media/external/video/media/999999999"))) }; until(20000) { a.noteText().contains("อินเทอร์เน็ต") }; assertSame(p, a.view.pages); shot("ft_s1_offline")
    }
    /** วิดีโอในหน้าเลือกไฟล์: มีเวลากำกับ เปิดจากคลังไม่คัดลอกไฟล์ ลบต้นฉบับแล้วบอกตรงๆ (ต้องได้สิทธิ์แล้ว จึงอยู่หลัง i_oneTap) */
    @Test fun i_w_videoFromPhone() {
        lang("th"); wipe(); pref { putInt("tab", 2); remove("album") }; start(); load(pic("al2.jpg", 800, 800)); bar(true); tap(a.openBtn); until { a.gallery.inAlbums && a.gallery.size >= 8 }; SystemClock.sleep(1000)
        for (k in 1..6) { if (albumCells().flatten().any { "${it.contentDescription}".startsWith("clips") }) break; ins.runOnMainSync { a.gallery.albumGrid.scrollListBy(400) }; SystemClock.sleep(700) }
        val c = albumCells().flatten().first { "${it.contentDescription}".startsWith("clips") }; assertTrue("${c.contentDescription}", "${c.contentDescription}".contains("วิดีโอ")); shot("ft_c0_album_video"); tap(c.name); until { a.gallery.album?.name == "clips" }; SystemClock.sleep(3000); check(a.pickPage); shot("ft_c1_videos")
        val cells = cells(); assertTrue(cells.size >= 4); assertTrue(cells.all { it.badge.isShown && it.img.drawable != null }); assertTrue(cells.any { "${it.badge.text}".contains("0:0") }); assertTrue(cells.any { "${it.badge.text}".contains("clip.") })
        val good = cells.indexOfFirst { "${it.badge.text}".contains("0:06") }; val pick = a.gallery.at(good)!!; tap(cells[good].img); until(20000) { a.player?.ready == true }; assertEquals("media", a.player!!.clip.src.authority); assertEquals(0, File(ctx.filesDir, "sets").walk().count { it.name.endsWith(".vid") }); shot("ft_c2_opened")
        bar(true); tap(a.openBtn); assertFalse(a.player!!.playing); tap(a.tabs[1]); SystemClock.sleep(1200); assertTrue("${albumCells()[0][0].contentDescription}", "${albumCells()[0][0].contentDescription}".contains("วิดีโอ")); shot("ft_c3_recent"); tap(a.pickClose)
        end(); val n = File(ctx.filesDir, "sets").walk().first { it.name == "0.src" }; n.writeText(n.readText().replace(Regex("media\\\\?/[0-9]+\""), "media/99999999\"")); start(); until(15000) { a.noteText().contains("ถูกลบหรือย้าย") }; shot("ft_c4_gone"); SystemClock.sleep(7000); assertFalse(a.noteText().isEmpty()); bar(true); tap(a.playBtn); assertFalse(a.player!!.playing); shot("ft_c5_gone_play"); assertTrue(pick.video); end(); wipe(); pref { putInt("tab", 0) }
    }

    /** ตัวกรองรูป/วิดีโอ: ทั้งสามแท็บ ติ๊กไว้ไม่หาย กดซ้ำเห็นทั้งหมด ค้างตลอดที่ใช้แอป ปิดแอปเปิดใหม่เริ่มที่ทั้งหมด */
    @Test fun i_v_filter() {
        lang("th"); wipe(); pref { putInt("tab", 0); remove("album"); putBoolean("hintPick", true) }; start(); loadAll(pic("f1.jpg", 800, 800), vid("clip.mp4")); load(pic("f2.jpg", 700, 700)); bar(true); tap(a.openBtn); until { a.pickPage.isShown && a.gallery.size >= 49 }; SystemClock.sleep(1200)
        fun kinds() = (0 until a.gallery.size).map { a.gallery.at(it)!!.video }.toSet()
        val n = a.gallery.size; assertEquals(setOf(true, false), kinds()); check(a.pickPage)
        val p = box(a.onlyPhoto); val v = box(a.onlyVideo); val t = box(a.tabs[2]); val d = a.resources.displayMetrics.density; assertTrue("แท็บต้องเรียง แกลเลอรี อัลบั้ม เปิดล่าสุด", box(a.tabs[0]).right <= t.left && t.right <= box(a.tabs[1]).left); assertTrue(p.width() >= 47 * d && v.width() >= 47 * d && p.right <= v.left && v.right <= W && v.bottom <= t.top); val g0 = box(a.gallery.grid)
        tap(cells()[1].tick); assertEquals(1, a.gallery.picked.size)
        tap(a.onlyVideo); SystemClock.sleep(1500); assertEquals(setOf(true), kinds()); assertTrue(a.onlyVideo.on); assertEquals("ตารางขยับ", g0, box(a.gallery.grid)); check(a.pickPage); shot("ft_g0_only_video"); assertEquals(1, a.gallery.picked.size); tap(cells().first { "${it.badge.text}".contains("0:06") }.tick); assertEquals(2, a.gallery.picked.size); val nv = a.gallery.size
        tap(a.onlyPhoto); SystemClock.sleep(1000); assertEquals(setOf(false), kinds()); assertFalse(a.onlyVideo.on); shot("ft_g1_only_photo"); assertEquals(n, nv + a.gallery.size); assertEquals(2, a.gallery.picked.size)
        tap(a.tabs[2]); SystemClock.sleep(1500); assertTrue(albumCells().flatten().none { it.name.text == "clips" }); tap(a.onlyVideo); SystemClock.sleep(1500); val al = albumCells().flatten(); assertTrue("${al.map { it.name.text }}", al.any { it.name.text == "clips" } && al.all { "${it.contentDescription}".contains("วิดีโอ") && !"${it.contentDescription}".contains("รูป") }); check(a.pickPage); shot("ft_g2_albums_video")
        tap(a.tabs[1]); SystemClock.sleep(1000); assertEquals(1, a.gallery.size); shot("ft_g3_recent_video"); assertEquals("ดูทั้งหมด", a.otherBtn.text.toString()); tap(a.otherBtn); assertEquals(2, a.gallery.size); assertEquals(2, a.sets.all().size); assertFalse(a.onlyVideo.on)
        tap(a.onlyVideo); tap(a.tabs[0]); SystemClock.sleep(600); assertEquals(setOf(true), kinds()); tap(a.onlyVideo); SystemClock.sleep(600); assertEquals(n, a.gallery.size); tap(a.onlyPhoto); tap(a.tabs[0]); SystemClock.sleep(500); assertEquals(n, a.gallery.size)
        // อัลบั้มที่ไม่มีวิดีโอ: บอกตรงๆ ไม่ปล่อยว่าง
        tap(a.tabs[2]); SystemClock.sleep(1000); tap(albumCells().flatten().first { it.name.text == "Camera" }.name); until { a.gallery.album?.name == "Camera" }; SystemClock.sleep(500); tap(a.onlyVideo); SystemClock.sleep(500); assertEquals(0, a.gallery.size); check(a.pickPage); shot("ft_g4_none")
        tap(a.tabs[0]); SystemClock.sleep(500); tap(a.pickClose); until(20000) { a.view.pages.size == 2 }; bar(true); tap(a.openBtn); SystemClock.sleep(1200); assertTrue("ตัวกรองต้องค้าง", a.onlyVideo.on); assertEquals(setOf(true), kinds()); shot("ft_g4b_filter_kept"); ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); SystemClock.sleep(400); tap(a.openBtn); SystemClock.sleep(1000); assertTrue(a.onlyVideo.on)
        lang("en", "dark"); end(); start(); bar(true); tap(a.openBtn); SystemClock.sleep(1800); assertFalse(a.onlyVideo.on); assertEquals("ปิดแอปเปิดใหม่ต้องเห็นทั้งหมด", n, a.gallery.size); tap(a.onlyPhoto); check(a.pickPage); shot("ft_g5_en_dark"); end(); wipe(); pref { putInt("tab", 0) }
    }

    /** วิดีโอทุกชนิดจากคลังของมือถือจริง (ไม่ใช่ไฟล์ตรงๆ): เปิดได้ เดินจริง เลื่อนได้ */
    @Test fun i_w_z_everyVideoFromPhone() {
        lang("th"); wipe(); pref { putBoolean("hintVid", true); putBoolean("fabL", false); putFloat("fabY", 0f); remove("rate"); remove("loop") }; start(); val log = StringBuilder(); var bad = 0; val l = ArrayList<Pair<String, Long>>()
        ctx.contentResolver.query(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, arrayOf("_id", "_display_name"), "bucket_display_name='clips'", null, "_display_name")!!.use { c -> while (c.moveToNext()) l += c.getString(1) to c.getLong(0) }
        for ((n, id) in l) { if (n == "junk.mp4" || n == "cut.mp4") continue
            try { film(ContentUris.withAppendedId(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)); until { a.player!!.playing && a.player!!.ready }; val p0 = vpos(); SystemClock.sleep(1300); val p1 = vpos(); assertTrue("$p0 $p1", p1 > p0 || p0 > 4500)
                on { a.player!!.pause(); a.player!!.seek(4000) }; SystemClock.sleep(1800); if (n != "sparse.mp4") assertTrue("ภาพ ${lum()} ${vpos()}", lum() > 90); log.append("OK $n vlc=${a.player!!.usesVlc} from=${a.player!!.clip.src.scheme}\n")
            } catch (e: Throwable) { bad++; log.append("BAD $n $e ${a.noteText()}\n") } }
        File(ctx.getExternalFilesDir(null), "shots/video_gallery.txt").writeText("$log"); assertTrue("$log", l.size > 12); assertEquals("$log", 0, bad); end(); wipe()
    }

    private fun touch(act: Int, t: Long, x: Float, y: Float) = send(act, t, listOf(floatArrayOf(x, y)))
    private fun bmpGreen(b: Bitmap, px: Float = .5f) = Color.green(b.getPixel((b.width * px).toInt(), b.height / 2))
    private fun stripBmp() = (a.strip.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap

    /** ลากวิดีโอ: ไฟล์ที่มีภาพเต็มแค่ภาพเดียวทั้งคลิปก็ต้องเดินตามนิ้ว ทั้งไปและกลับ ภาพตรงกับตัวเล่น */
    @Test fun g93_scrub() {
        lang("th"); wipe(); pref { putBoolean("fabL", false); putFloat("fabY", 0f); remove("rate"); remove("loop"); putBoolean("hintVid", true) }; start(); val log = StringBuilder()
        try {
        film(vid("sparse.mp4")); tap(a.playBtn); assertFalse(a.player!!.playing); on { a.player!!.seek(6000) }; SystemClock.sleep(4000); videoTidy(); shot("ft_d0_wheel"); val w = box(a.wheel); val d = a.resources.displayMetrics.density; val y = w.exactCenterY()
        for (way in listOf(1, -1)) { val from = vpos(); var t = SystemClock.uptimeMillis(); val x = w.exactCenterX(); touch(MotionEvent.ACTION_DOWN, t, x, y); val seen = ArrayList<Long>(); val lum = ArrayList<Int>()
            for (k in 1..40) { SystemClock.sleep(45); touch(MotionEvent.ACTION_MOVE, t, x + way * k * 3.5f * d, y); ins.runOnMainSync { seen += a.seenAt; stripBmp()?.let { lum += bmpGreen(it) } } }
            if (way == 1) shot("ft_d1_wheel_drag"); touch(MotionEvent.ACTION_UP, t, x + way * 140f * d, y); log.append("wheel $way from $from: $seen lum $lum\n"); val uniq = seen.distinct(); assertTrue("ข้าม: $seen", uniq.size >= 12); assertEquals("ไม่เรียง $seen", if (way == 1) seen.sorted() else seen.sortedDescending(), seen); assertTrue("กระโดด $uniq", uniq.zipWithNext().all { abs(it.second - it.first) <= 240 })
            until(8000) { a.scrubAt < 0 }; SystemClock.sleep(300); assertEquals(from + way * 667f, vpos().toFloat(), 90f); assertFalse(a.strip.isShown); assertFalse(a.player!!.playing) }
        // ลากแถบเวลาเร็วๆ ไปและกลับทั้งคลิป
        val s = box(a.seekBar); for (way in listOf(1, -1)) { val t = SystemClock.uptimeMillis(); fun at(k: Int) = s.left + s.width() * (if (way == 1) .1f + .8f * k / 40 else .9f - .8f * k / 40)
            touch(MotionEvent.ACTION_DOWN, t, at(0), s.exactCenterY()); val seen = ArrayList<Long>(); val lag = ArrayList<Long>()
            for (k in 1..40) { SystemClock.sleep(45); touch(MotionEvent.ACTION_MOVE, t, at(k), s.exactCenterY()); ins.runOnMainSync { seen += a.seenAt; lag += abs(a.seenAt - a.scrubAt) } }
            val end = a.scrubAt; touch(MotionEvent.ACTION_UP, t, at(40), s.exactCenterY()); log.append("bar $way end $end: $seen lag $lag\n"); assertTrue("ภาพไม่ตาม $seen", seen.distinct().size >= 6); until(10000) { a.scrubAt < 0 }; SystemClock.sleep(400); assertEquals(end.toFloat(), vpos().toFloat(), 90f); assertTrue(a.scrub!!.bytes <= 193L shl 20) }
        // ปล่อยแล้วภาพจริงตรงกับที่เห็นตอนลาก · เล่นต่อได้
        tap(a.playBtn); assertTrue(a.player!!.playing); SystemClock.sleep(700); tap(a.playBtn)
        // ทุกชนิด: สี ทิศ และเวลาของเฟรมที่เตรียมไว้ ตรงกับตัวเล่น
        for (n in listOf("clip.mp4", "clip.mov", "clip.mkv", "clip.webm", "turned.mp4", "clip.3gp", "clip.ts", "clip.avi", "clip.wmv")) { film(vid(n)); on { a.player!!.pause() }; on { a.player!!.seek(3000) }; SystemClock.sleep(1800); val f = a.scrub?.takeIf { it.ok }?.best(vpos()); val pic = f?.let { a.scrub?.picture(it.us) }
            if (f == null || pic == null) { log.append("$n ไม่มีเฟรมเตรียมไว้ ใช้วิธีเดิม\n"); assertTrue(n, n in listOf("clip.avi", "clip.wmv", "clip.ts", "clip.3gp")) }
            else { val tv = a.player!!.tv.getBitmap(pic.width, pic.height)!!; log.append("$n t=${f.us / 1000}/${vpos()} ${pic.width}x${pic.height} g=${bmpGreen(pic)}/${bmpGreen(tv)}\n"); assertTrue("$n เวลา", abs(f.us / 1000 - vpos()) < 60); assertTrue("$n สี ${bmpGreen(pic)} ${bmpGreen(tv)}", abs(bmpGreen(pic) - bmpGreen(tv)) <= 12)
                for ((px, py) in listOf(.5f to .02f, .5f to .98f, .02f to .5f, .98f to .5f)) { val g = pic.getPixel((pic.width * px).toInt(), (pic.height * py).toInt()); val h = tv.getPixel((tv.width * px).toInt(), (tv.height * py).toInt()); assertTrue("$n ทิศ $px $py", (Color.red(g) > 150 && Color.green(g) < 90) == (Color.red(h) > 150 && Color.green(h) < 90)) } }
            val x = w.exactCenterX(); val t = SystemClock.uptimeMillis(); val p0 = vpos(); touch(MotionEvent.ACTION_DOWN, t, x, y); for (k in 1..20) { SystemClock.sleep(40); touch(MotionEvent.ACTION_MOVE, t, x + k * 7 * d, y) }; touch(MotionEvent.ACTION_UP, t, x + 140 * d, y); until(8000) { a.scrubAt < 0 }; SystemClock.sleep(900); assertTrue("$n ลากแล้วถึง ${vpos()} จาก $p0", vpos() - p0 in 400..1200); assertFalse(a.player!!.playing) }
        // แตะปุ่มทีละเฟรมค้าง ภาพเดินต่อเนื่อง ปล่อยแล้วหยุด
        film(vid("sparse.mp4")); on { a.player!!.pause(); a.player!!.seek(2000) }; SystemClock.sleep(2500); val b = box(a.fwdStep); val t = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, t, b.exactCenterX(), b.exactCenterY()); SystemClock.sleep(1800); touch(MotionEvent.ACTION_UP, t, b.exactCenterX(), b.exactCenterY()); until(8000) { a.scrubAt < 0 }; SystemClock.sleep(300); val e = vpos(); assertTrue("กดค้าง $e", e in 2250..3700); SystemClock.sleep(600); assertEquals(e, vpos())
        // ลากอยู่แล้วพับแอป กลับมาไม่ค้าง
        touch(MotionEvent.ACTION_DOWN, SystemClock.uptimeMillis(), w.exactCenterX(), y); touch(MotionEvent.ACTION_MOVE, SystemClock.uptimeMillis(), w.exactCenterX() + 30 * d, y); ua.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); SystemClock.sleep(1500); ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); SystemClock.sleep(2000); assertTrue(a.scrubAt < 0); tap(a.playBtn); SystemClock.sleep(600); assertTrue(a.player!!.playing)
        } finally { File(ctx.getExternalFilesDir(null), "shots/video_scrub.txt").writeText("$log") }
    }

    /** ความสว่าง: รูปและวิดีโอ สว่างขึ้น มืดลง จำแยกไฟล์ กลับเท่าเดิม ส่วนขาวไม่ล้น */
    @Test fun g94_light() {
        lang("th"); wipe(); pref { putBoolean("fabL", false); putFloat("fabY", 0f); putBoolean("hintVid", true); remove("bg") }; start()
        val f = File(ctx.cacheDir, "grey.png"); f.outputStream().use { val b = Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(0xFF333333.toInt()); val p = Paint(); p.color = -1; c.drawRect(0f, 500f, 1000f, 1000f, p); b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        loadAll(Uri.fromFile(f), pic("other.jpg", 900, 900), vid("sparse.mp4")); fun px(dy: Float) = Color.green(shot("ft_zz_tmp").getPixel(W / 4, (H / 2 + W * dy).toInt()))
        val d0 = px(-.25f); assertEquals(0x33, d0); assertEquals(255, px(.25f))
        bar(true); tap(a.sunBtn); assertTrue(a.lightPop.isShown); assertFalse(a.lightPop.reset.isEnabled); beside(a.sunBtn, a.lightPop); shot("ft_e0_light"); val b = box(a.lightPop.bar); tapAt(b.exactCenterX(), b.top + b.height() * .2f); val v = a.view.page!!.light; assertTrue("$v", v in 50..80); assertEquals("+$v", a.lightPop.text.text.toString()); val up = px(-.25f); assertTrue("$d0 $up", up > d0 + 40); assertEquals(255, px(.25f)); shot("ft_e1_brighter"); assertTrue(a.lightPop.reset.isEnabled)
        tapAt(b.exactCenterX(), b.top + b.height() * .8f); assertTrue(px(-.25f) < d0 - 12); assertTrue(px(.25f) < 190); tap(a.lightPop.reset); assertEquals(0, a.view.page!!.light); assertEquals(d0, px(-.25f)); tapAt(b.exactCenterX(), b.top + b.height() * .2f); val keep = a.view.page!!.light
        tap(a.sunBtn); swipe(-W * .6f, H * .3f); assertEquals(0, a.view.page!!.light); swipe(-W * .6f, H * .3f); until(15000) { a.player?.ready == true }; if (a.vbar.isShown) {} else tapAt(W / 2f, H * .5f); on { a.player!!.pause(); a.player!!.seek(3000) }; SystemClock.sleep(2500)
        fun mid() = Color.green(shot("ft_zz_tmp").getPixel(W / 2, H / 2))
        val m0 = mid(); tap(a.sunBtn); videoTidy(); val lb = box(a.lightPop.bar); tapAt(lb.exactCenterX(), lb.top + lb.height() * .2f); SystemClock.sleep(300); val m1 = mid(); assertTrue("วิดีโอไม่สว่าง $m0 $m1", m1 > m0 + 25); shot("ft_e2_video_brighter"); tapAt(lb.exactCenterX(), lb.top + lb.height() * .8f); SystemClock.sleep(300); val m2 = mid(); assertTrue("วิดีโอไม่มืด $m0 $m2", m2 < m0 - 12); tapAt(lb.exactCenterX(), lb.top + lb.height() * .2f); tap(a.sunBtn)
        end(); start(); until(15000) { a.player?.ready == true }; SystemClock.sleep(500); assertEquals(m1.toFloat(), mid().toFloat(), 8f); ins.runOnMainSync { a.view.go(-1) }; SystemClock.sleep(600); ins.runOnMainSync { a.view.go(-1) }; SystemClock.sleep(900); assertEquals(keep, a.view.page!!.light)
    }

    private fun out() { if (!a.bar.isShown) bar(true); tap(a.outBtn); if (a.outBox.isShown) tap(a.outOne) }
    /** นำออก: รูปเดียว ทั้งชุด เอากลับมา เปิดแอปใหม่ และไฟล์จริงไม่ถูกแตะ */
    @Test fun g95_takeOut() {
        lang("th"); wipe(); pref { putBoolean("fabL", false); putFloat("fabY", 0f); putBoolean("hintVid", true) }; start(); val u = pic("one.jpg", 900, 1200); load(u); twist(25f, 1f); val rot = a.view.pose.rot; bar(true); assertFalse("กางเมนูต้องมีแค่เมนู", a.counter.isShown); noOverlap(); shot("ft_f0_menu_only"); tap(a.lockBtn); tap(a.outBtn); assertEquals("ล็อกอยู่ต้องนำออกไม่ได้", 1, a.view.pages.size); assertTrue(a.tip.isShown); shot("ft_f0c_locked_out"); tap(a.lockBtn); out(); assertTrue(a.view.pages.isEmpty()); assertTrue(a.bigBtn.isShown); assertFalse(a.bar.isShown); assertTrue(a.undoBox.isShown); check(a.undoBox); shot("ft_f1_empty_undo"); tap(a.undoBtn); until { a.view.bitmap != null }; assertEquals(rot, a.view.pose.rot, .05f); assertFalse(a.undoBox.isShown)
        bar(true); out(); SystemClock.sleep(8600); assertFalse(a.undoBox.isShown); end(); start(); SystemClock.sleep(500); assertTrue("เปิดใหม่ต้องว่าง", a.bigBtn.isShown); assertTrue(File(u.path!!).exists()); assertEquals(1, a.sets.all().size);
        // ชุด 4 ไฟล์ มีวิดีโอ
        val l = arrayOf(pic("s1.jpg", 800, 1000), pic("s2.jpg", 1000, 800), vid("clip.mp4"), pic("s4.jpg", 700, 700)); loadAll(*l); swipe(-W * .6f); twist(40f, 1f); val r2 = a.view.pose.rot; bar(true); assertEquals("2 / 4", a.countText.text.toString()); noOverlap(); shot("ft_f2_set"); out(); assertEquals(3, a.view.pages.size); assertEquals(1, a.view.at); assertTrue(a.undoBox.isShown); noOverlap()
        tap(a.undoBtn); SystemClock.sleep(500); assertEquals(4, a.view.pages.size); assertEquals(1, a.view.at); assertEquals(r2, a.view.pose.rot, .05f); assertNull(a.player); out(); assertEquals(3, a.view.pages.size); until(15000) { a.player?.ready == true }; videoTidy(); noOverlap(); shot("ft_f3_set_after"); SystemClock.sleep(9000); val dir = File(File(ctx.filesDir, "sets"), a.sets.all().first().dir.name); assertFalse("สำเนาที่นำออกต้องถูกลบ", File(dir, "1").exists()); assertTrue(File(dir, "2").exists())
        // นำไฟล์แรกออก ปกเปลี่ยน ปิดเปิดแอป ลำดับถูก · เปิดชุดเดิม 4 ไฟล์ซ้ำได้
        ins.runOnMainSync { a.view.go(-1) }; SystemClock.sleep(500); bar(true); out(); assertEquals(2, a.view.pages.size); end(); start(); assertEquals(2, a.view.pages.size); assertTrue(a.view.pages[0].clip != null); assertTrue(a.view.pages[1].clip == null); assertEquals(1, a.sets.all().first().vids); loadAll(*l); assertEquals(4, a.view.pages.size)
        // เลือกได้: ไฟล์นี้หรือทั้งหมด · กดซ้ำหรือแตะรูปปิดกล่อง ไม่มีอะไรหาย · ทั้งหมดก็เอากลับมาได้ครบ
        while (a.view.at != 1) { ins.runOnMainSync { a.view.go(if (a.view.at < 1) 1 else -1) }; SystemClock.sleep(600) }; bar(true); tap(a.outBtn); assertTrue(a.outBox.isShown); check(a.outBox); assertTrue("${a.outAll.text}", a.outAll.text.contains("4 ไฟล์")); noOverlap(); val ob = box(a.outBox); assertTrue("$ob", Rect(0, 0, W, H).contains(ob) && !Rect.intersects(ob, box(a.bar))); shot("ft_f6_choose_out"); tap(a.outBtn); assertFalse(a.outBox.isShown); assertEquals(4, a.view.pages.size)
        tap(a.outBtn); ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); SystemClock.sleep(300); assertFalse(a.outBox.isShown); assertTrue(a.bar.isShown); tap(a.outBtn); tap(a.outAll); assertTrue(a.view.pages.isEmpty()); assertTrue(a.bigBtn.isShown); assertTrue(a.undoBox.isShown); check(a.undoBox); shot("ft_f7_all_undo"); tap(a.undoBtn); until(15000) { a.view.pages.size == 4 && a.view.bitmap != null }; SystemClock.sleep(500); assertEquals(1, a.view.at); assertTrue(a.bar.isShown)
        for (l0 in l) assertTrue(File(l0.path!!).exists())
        // เอาออกจนหมดชุด
        bar(true); for (n in 3 downTo 1) { out(); SystemClock.sleep(300); assertEquals(n, a.view.pages.size) }; out(); assertTrue(a.view.pages.isEmpty()); assertNull(a.player); assertTrue(a.bigBtn.isShown); shot("ft_f4_all_out")
        fun sh(c: String) { ua.executeShellCommand(c).close(); SystemClock.sleep(2500) }
        end(); sh("wm density 540"); sh("settings put system font_scale 1.3"); try { for (g in listOf("th", "en")) { lang(g); start(); loadAll(l[0], l[2]); bar(true); tap(a.outBtn); check(a.outBox); noOverlap(); assertTrue(Rect(0, 0, W, H).contains(box(a.outBox))); shot("ft_f8_choose_narrow_$g"); tap(a.outBtn); noOverlap(); tap(a.infoBtn); check(a.sheet); ins.runOnMainSync { a.closeSheet() }; SystemClock.sleep(500); assertTrue("ตัวนับ ${box(a.counter)}", Rect(0, 0, W, H).contains(box(a.counter))); out(); check(a.undoBox); shot("ft_f5_narrow_$g"); assertTrue("ตกจอ ${box(a.undoBox)}", Rect(0, 0, W, H).contains(box(a.undoBox))); noOverlap(); tap(a.bgBtn); check(a.colorBox); videoTidy(); end() } } finally { sh("wm density reset"); sh("settings put system font_scale 1.0") }
    }

    /** หน้าจอไม่ดับทั้งโทรศัพท์: ขออนุญาต เปลี่ยนเวลาดับจอจริง แจ้งเตือน คืนค่าเดิม แบตต่ำ และกล่องอยู่กลาง */
    @Test fun g98_awake() {
        fun sh(c: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(ua.executeShellCommand(c)).bufferedReader().readText().trim()
        fun time() = sh("settings get system screen_off_timeout")
        fun setTime(v: String) { sh("settings put system screen_off_timeout $v") }
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager; fun note() = nm.activeNotifications.any { it.id == Awake.NOTE }
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        val first = time(); val P = ctx.packageName; val max = Int.MAX_VALUE.toString()
        try {
            lang("th"); wipe(); pref { putBoolean("fabL", false); putFloat("fabY", 0f); putBoolean("hintVid", true); remove("awMode"); remove("awOld"); remove("awNote"); putBoolean("askNote", true) }
            sh("pm grant $P android.permission.POST_NOTIFICATIONS"); sh("appops set $P WRITE_SETTINGS deny"); setTime("15000"); start(); loadAll(pic("a1.jpg", 1000, 1400), vid("clip.mp4")); bar(true); SystemClock.sleep(2300); noOverlap(); shot("ft_j0_bulb"); val d = a.resources.displayMetrics.density
            tap(a.bulbBtn); beside(a.bulbBtn, a.awakePop); markFree(); val ws = (0..2).map { a.awakePop.getChildAt(it).width }; assertTrue("$ws", ws.max() - ws.min() <= 1); assertTrue(a.awakePop.getChildAt(1).isSelected); shot("ft_j1_pick"); tap(a.bulbBtn); assertFalse(a.awakePop.isShown)
            // ยังไม่อนุญาต: ไปหน้าอนุญาต กลับมาเฉยๆ = ไม่เปลี่ยน · อนุญาตแล้วกลับมา = ทำต่อเอง
            tap(a.bulbBtn); tap(a.awakePop.getChildAt(2)); SystemClock.sleep(3000); shot("ft_j2_allow"); assertNotEquals(P, "${ua.rootInActiveWindow?.packageName}"); assertEquals("15000", time()); ua.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); SystemClock.sleep(2500); assertEquals(1, Awake.mode(ctx)); assertFalse(note())
            tap(a.bulbBtn); tap(a.awakePop.getChildAt(2)); SystemClock.sleep(3000); sh("appops set $P WRITE_SETTINGS allow"); ua.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); until(8000) { Awake.mode(ctx) == 2 }; assertEquals(max, time()); assertTrue(note()); assertTrue(a.tip.isShown); beside(a.bulbBtn, a.tip); shot("ft_j3_on")
            assertTrue(a.bulbBtn.contentDescription.contains("ทุกแอป"))
            // หน้าตั้งค่า: สวิตช์แจ้งเตือนขึ้นเฉพาะตอนนี้ ปิดแล้วจอยังไม่ดับ
            for ((l, k) in listOf("light" to "th", "dark" to "en")) { end(); lang(k, l); start(); bar(true); tap(a.infoBtn); assertTrue(a.noteBox.isShown); check(a.sheet); shot("ft_j4_settings_$l"); ins.runOnMainSync { a.closeSheet() } }
            end(); lang("th"); start(); ins.runOnMainSync { a.openSheet(); a.noteRow.performClick() }; until { !note() }; assertEquals(max, time()); ins.runOnMainSync { a.noteRow.performClick() }; until { note() }; awake(1); until { !note() }; assertEquals("15000", time()); assertTrue(a.noteBox.isShown); shot("ft_j5_settings_app"); awake(2); ins.runOnMainSync { a.closeSheet() }; assertEquals(max, time())
            // สลับทั้งสามช่อง: แถวแจ้งเตือนและทุกแถวข้างล่างอยู่ที่เดิม ความสูงไม่เปลี่ยน
            for (g in listOf("th", "en")) { end(); lang(g); start(); bar(true); tap(a.infoBtn); SystemClock.sleep(400); fun all(v: View): List<String> = if (v is android.widget.TextView) listOf("${v.text}") else if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else listOf()
                val card = a.scroll.getChildAt(0); val seen = all(card); assertTrue("$seen", (if (g == "th") "ไม่ให้หน้าจอดับ" else "Keep screen on") in seen); assertFalse("หน้าจอไม่ดับ" in seen)
                fun spots() = listOf(a.awakeRow, a.allRow, a.noteBox, a.noteRow, a.resetBtn, a.updBtn).map { box(it) }
                val h0 = card.height; val at = spots()
                for (k in listOf(0, 1, 2, 1, 2, 0, 2)) { awake(k) { tap(it) }; SystemClock.sleep(350); assertEquals(k, Awake.mode(ctx)); assertEquals("แถวขยับตอนเลือกช่อง $k", at, spots()); assertEquals(h0, card.height); val was = a.noteRow.isChecked; assertEquals(k == 2, a.noteRow.isEnabled); if (k != 2) { tap(a.noteRow); assertEquals("กดสวิตช์ได้ทั้งที่จาง", was, a.noteRow.isChecked); assertEquals(k, Awake.mode(ctx)) }; if (k != 2) shot("ft_j8_still_${g}_$k") }
                shot("ft_j8_still_${g}_2"); ins.runOnMainSync { a.closeSheet() } }
            end(); lang("th"); start(); ins.runOnMainSync { a.openSheet() }; awake(1); awake(2); ins.runOnMainSync { a.closeSheet() }; until { note() }
            // ของจริง: ออกจากแอปแล้วจอไม่ดับ · กดปิดจากแจ้งเตือนแล้วดับตามเดิม
            sh("svc power stayon false"); sh("dumpsys battery unplug"); ua.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); SystemClock.sleep(2000); ua.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS); SystemClock.sleep(1800); shot("ft_j6_shade"); ua.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
            SystemClock.sleep(26000); assertTrue("จอดับทั้งที่เลือกทั้งโทรศัพท์", pm.isInteractive); shot("ft_j7_home")
            nm.activeNotifications.first { it.id == Awake.NOTE }.notification.actions[0].actionIntent.send(); val e = SystemClock.uptimeMillis() + 6000; while (Awake.mode(ctx) == 2 && SystemClock.uptimeMillis() < e) SystemClock.sleep(100); assertEquals(1, Awake.mode(ctx)); assertEquals("15000", time()); assertFalse(note())
            val e2 = SystemClock.uptimeMillis() + 45000; while (pm.isInteractive && SystemClock.uptimeMillis() < e2) SystemClock.sleep(500); assertFalse("ปิดแล้วจอต้องดับตามเดิม", pm.isInteractive)
            sh("input keyevent KEYCODE_WAKEUP"); sh("wm dismiss-keyguard"); sh("svc power stayon true"); SystemClock.sleep(1500)
            // มีคนเปลี่ยนเวลาเองในตั้งค่ามือถือ: ไม่ไปแตะค่าของเขา
            assertTrue(Awake.set(ctx, 2)); setTime("30000"); Awake.sync(ctx); assertEquals(1, Awake.mode(ctx)); assertEquals("30000", time())
            // แบตเหลือน้อย
            assertTrue(Awake.set(ctx, 2)); sh("dumpsys battery set level 40"); SystemClock.sleep(1500); Awake.check(ctx); assertEquals(2, Awake.mode(ctx)); sh("dumpsys battery set level 12"); SystemClock.sleep(1500); Awake.check(ctx); assertEquals(1, Awake.mode(ctx)); assertEquals("30000", time()); assertTrue(nm.activeNotifications.any { it.id == Awake.LOW }); nm.cancel(Awake.LOW); sh("dumpsys battery reset")
            // แอปอื่นเปิดค้างไว้ก่อนแล้ว: เลิกแล้วต้องไม่ค้างตลอดไป · ปกติ = ในแอปก็ดับ
            setTime(max); assertTrue(Awake.set(ctx, 2)); assertTrue(Awake.set(ctx, 0)); assertEquals("60000", time()); end(); start(); assertFalse(a.view.keepScreenOn); bar(true); shot("ft_j8_normal"); Awake.set(ctx, 1)
            // กล่องอื่นอยู่กลางเหมือนกัน
            end(); start(); bar(true); tap(a.bgBtn); beside(a.bgBtn, a.colorBox); shot("ft_j9_color"); tap(a.bgBtn); tap(a.outBtn); beside(a.outBtn, a.outBox); tap(a.outBtn); swipe(-W * .6f, H * .3f); until(15000) { a.player?.ready == true }
            bar(true); for ((b, x) in listOf(a.volBtn to a.volBox, a.sunBtn to a.lightPop, a.rateBtn to a.rateBox)) { tap(b); assertTrue(x.isShown); noOverlap(); videoTidy(); if (b === a.sunBtn) beside(b, x); shot("ft_ja_${if (b === a.volBtn) "vol" else if (b === a.sunBtn) "sun" else "rate"}"); tap(b) }
            dragIcon(W * .95f, H * .8f); SystemClock.sleep(500); tap(a.bulbBtn); beside(a.bulbBtn, a.awakePop); markFree(); shot("ft_jb_bottom"); tap(a.bulbBtn)
        } finally { sh("dumpsys battery reset"); sh("svc power stayon true"); sh("input keyevent KEYCODE_WAKEUP"); Awake.set(ctx, 1); setTime(first); pref { putFloat("fabY", 0f); putBoolean("fabL", false) }; wipe() }
    }

    /** ล็อกอยู่แล้วลากรูป: สั่นเฉพาะแม่กุญแจ ไอคอนลอยและปุ่มอื่นอยู่นิ่ง ทั้งหุบและกางเมนู */
    /** ความคมของภาพ: ผลรวมความต่างของจุดข้างกัน */
    private fun crisp(b: Bitmap, r: Rect): Double { val px = IntArray(r.width() * r.height()); b.getPixels(px, 0, r.width(), r.left, r.top, r.width(), r.height()); var n = 0L
        for (y in 0 until r.height()) for (x in 1 until r.width()) n += abs((px[y * r.width() + x] shr 8 and 255) - (px[y * r.width() + x - 1] shr 8 and 255)); return n.toDouble() / px.size }
    /** ลากอยู่ภาพต้องคมเท่าตอนหยุด ทั้งแถบเลื่อนละเอียดและแถบเวลา · Full HD, 4K, แนวตั้ง */
    @Test fun g9a_sharpDrag() {
        lang("th"); wipe(); pref { putBoolean("fabL", false); putFloat("fabY", 0f); remove("rate"); remove("loop"); putBoolean("hintVid", true) }; start(); val log = StringBuilder()
        try { for (n in listOf("hd.mp4", "tall.mp4", "uhd.mp4")) { film(vid(n)); on { a.player!!.pause(); a.player!!.seek(1000) }; SystemClock.sleep(4000); val d = a.resources.displayMetrics.density
            for ((name, v) in listOf("wheel" to a.wheel as View, "bar" to a.seekBar as View)) { val b = box(v); val y = b.exactCenterY(); val x = if (name == "wheel") b.exactCenterX() else b.left + b.width() * .5f; val t = SystemClock.uptimeMillis()
                touch(MotionEvent.ACTION_DOWN, t, x, y); val seen = ArrayList<Long>(); for (k in 1..12) { SystemClock.sleep(50); touch(MotionEvent.ACTION_MOVE, t, x + k * 7 * d, y); ins.runOnMainSync { seen += a.seenAt } }
                // ถ่ายจอระหว่างที่นิ้วยังขยับอยู่
                var go = true; var k = 0; val mover = Thread { while (go) { touch(MotionEvent.ACTION_MOVE, t, x + (if (k++ % 2 == 0) 84 else 91) * d, y); SystemClock.sleep(60) } }; mover.start(); SystemClock.sleep(if (n == "uhd.mp4") 6000 else 2500)
                var size = 0; var vis = false; ins.runOnMainSync { vis = a.strip.isShown; size = stripBmp()?.let { maxOf(it.width, it.height) } ?: 0 }; val live = shot("ft_l1_${n}_${name}_drag"); var still = false; ins.runOnMainSync { still = a.strip.isShown }; go = false; mover.join()
                touch(MotionEvent.ACTION_UP, t, x + 84 * d, y); until(12000) { a.scrubAt < 0 }; SystemClock.sleep(600); val rest = shot("ft_l2_${n}_${name}_rest")
                val o = a.view.page!!.pose; val pb = a.view.bitmap!!; val hw = (pb.width * o.scale / 2).toInt(); val hh = (pb.height * o.scale / 2).toInt(); val r = Rect(maxOf(20, o.cx.toInt() - hw), maxOf(400, o.cy.toInt() - hh), minOf(live.width - 20, o.cx.toInt() + hw), minOf(o.cy.toInt() + hh, live.height * 3 / 4))
                val c1 = crisp(live, r); val c2 = crisp(rest, r); log.append("$n $name ภาพ $size เห็น $vis/$still คม $c1 / $c2 เฟรม $seen\n")
                assertTrue("$n $name ไม่ได้โชว์ภาพลาก", vis && still); assertEquals("$n $name", 1920, size); for (f in listOf(.1f, .3f, .6f, .9f)) { val px = r.left + (r.width() * f).toInt(); val py = r.top + (r.height() * .3f).toInt(); val c = live.getPixel(px, py); val e = rest.getPixel(px, py); val off = maxOf(abs(Color.red(c) - Color.red(e)), abs(Color.green(c) - Color.green(e)), abs(Color.blue(c) - Color.blue(e))); assertTrue("$n $name สีกระโดด $f $off", off <= 14) }; assertTrue("$n $name ไม่คม $c1 $c2", c1 >= c2 * (if (n == "uhd.mp4") .82 else .85)) } }
        } finally { File(ctx.getExternalFilesDir(null), "shots/video_sharp.txt").writeText("$log") }
    }

    /** กดค้างที่วิดีโอ = 2 เท่า ปล่อย = ค่าที่ตั้งไว้ ไม่เลื่อนภาพ ไม่นับเป็นแตะ */
    @Test fun g9c_holdFast() {
        lang("th"); wipe(); pref { putBoolean("fabL", false); putFloat("fabY", 0f); putFloat("rate", .5f); remove("loop"); putBoolean("hintVid", true) }; start(); film(vid("clip.mp4")); SystemClock.sleep(500); if (!a.player!!.playing) tap(a.playBtn)
        val x = W * .5f; val y = H * .5f; fun speed(): Float { var r = 0f; ins.runOnMainSync { r = a.player!!.speed }; return r }
        for (lock in listOf(false, true)) { if (lock) ins.runOnMainSync { a.view.locked = true }
            assertEquals(.5f, speed(), .01f); val cx = a.view.pose.cx; val panel = a.vbar.isShown; val t = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, t, x, y); SystemClock.sleep(900); assertEquals(2f, speed(), .01f); assertTrue(a.fast.isShown); assertEquals("2x", a.rateBtn.text.toString()); if (!lock) { shot("ft_n0_fast"); assertFalse(Rect.intersects(box(a.fast), box(a.barBtn))) }
            for (k in 1..4) { touch(MotionEvent.ACTION_MOVE, t, x + 40 * k, y); SystemClock.sleep(30) }; assertEquals(2f, speed(), .01f); touch(MotionEvent.ACTION_UP, t, x + 160, y); SystemClock.sleep(600)
            assertEquals(.5f, speed(), .01f); assertFalse(a.fast.isShown); assertEquals("0.5x", a.rateBtn.text.toString()); assertEquals(cx, a.view.pose.cx, .5f); assertEquals(panel, a.vbar.isShown); assertTrue(a.player!!.playing) }
        ins.runOnMainSync { a.view.locked = false }; assertEquals(.5f, ctx.getSharedPreferences("freeturn", 0).getFloat("rate", 0f), .01f)
        // หยุดอยู่ กดค้างแล้วไม่เกิดอะไร · ลากธรรมดายังเลื่อนภาพได้
        tap(a.playBtn); assertFalse(a.player!!.playing); var t = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, t, x, y); SystemClock.sleep(900); assertFalse(a.fast.isShown); touch(MotionEvent.ACTION_UP, t, x, y); SystemClock.sleep(400); assertFalse(a.player!!.playing); assertEquals(.5f, speed(), .01f)
        tap(a.playBtn); val c0 = a.view.pose.cx; t = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, t, x, y); for (k in 1..10) { touch(MotionEvent.ACTION_MOVE, t, x + 12 * k, y); SystemClock.sleep(70) }; assertFalse(a.fast.isShown); touch(MotionEvent.ACTION_UP, t, x + 120, y); assertTrue(abs(a.view.pose.cx - c0) > 60)
    }

    /** กดค้างแล้วลากเลือกหลายไฟล์ · ที่เลือกไว้แล้วไม่หาย · ปล่อยแล้วไม่เปิดไฟล์ · ไถธรรมดายังไถได้ */
    @Test fun i_x_dragSelect() {
        lang("th"); wipe(); pref { putInt("tab", 0); remove("album"); putBoolean("hintPick", true);  }; start(); load(pic("f2.jpg", 700, 700)); bar(true); tap(a.openBtn); until { a.pickPage.isShown && a.gallery.loaded }; SystemClock.sleep(1500)
        val g = a.gallery; assertTrue("${g.size}", g.size >= 7); fun id(i: Int) = g.at(i)!!.id
        fun mid(i: Int): Pair<Float, Float> { val b = box(cells().first { it.tag == id(i) }); return b.exactCenterX() to b.exactCenterY() }
        fun drag(l: List<Int>, each: (Int) -> Unit = {}) { val t = SystemClock.uptimeMillis(); val (x, y) = mid(l[0]); touch(MotionEvent.ACTION_DOWN, t, x, y); SystemClock.sleep(1000); var px = x; var py = y
            for (i in l.drop(1)) { val (qx, qy) = mid(i); for (k in 1..6) { touch(MotionEvent.ACTION_MOVE, t, px + (qx - px) * k / 6, py + (qy - py) * k / 6); SystemClock.sleep(20) }; px = qx; py = qy; ins.waitForIdleSync(); each(i) }
            touch(MotionEvent.ACTION_UP, t, px, py); SystemClock.sleep(500) }
        drag(listOf(0, 2, 4)); assertEquals((0..4).map { id(it) }, g.picked.toList()); assertTrue("ปล่อยแล้วเปิดไฟล์", a.pickPage.isShown); val im = shot("ft_m0_drag")
        fun rim(i: Int): Int { val b = box(cells()[i]); return im.getPixel(b.left + 3, b.centerY()) }
        assertEquals("รูปที่กดค้างยังซีดอยู่", rim(1), rim(0))
        // เริ่มจากรูปที่เลือกแล้ว ลากต่อ ของเดิมยังอยู่ ลากย้อนกลับเลิกเฉพาะที่เพิ่งเพิ่ม
        drag(listOf(1, 6, 3, 5)) { i -> assertEquals((0..maxOf(4, i)).map { id(it) }, g.picked.toList()) }; assertEquals((0..5).map { id(it) }, g.picked.toList()); shot("ft_m1_more")
        tap(cells()[0].tick); assertEquals(5, g.picked.size); val was = g.picked.toList()
        if (g.size > 24) { val (x, y) = mid(4); val t = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, t, x, y); for (k in 1..8) { touch(MotionEvent.ACTION_MOVE, t, x, y - 40 * k); SystemClock.sleep(16) }; touch(MotionEvent.ACTION_UP, t, x, y - 320); SystemClock.sleep(900); assertTrue(g.grid.firstVisiblePosition > 0 || g.grid.getChildAt(0).top < 0) }
        assertEquals(was, g.picked.toList()); assertTrue(a.pickPage.isShown)
    }

    /** สามช่องเลือกและแท็บ: ตัวหนังสือต้องไม่เบียดขอบช่อง ทั้งตัวหนังสือปกติและใหญ่ จอปกติและแคบ */
    private fun line(im: Bitmap, v: ViewGroup, k: Int): Boolean { val b = box(v); val x = b.left + v.getChildAt(k).left; val y = b.exactCenterY().toInt(); val off = (5 * a.resources.displayMetrics.density).toInt()
        val l = im.getPixel(x - off, y); val q = im.getPixel(x + off, y); return abs(Color.blue(l) - Color.blue(q)) < 12 && abs(Color.green(im.getPixel(x, y)) - Color.green(l)) in 15..150 }
    /** ทุกหน้า: ขนาดตัวหนังสือจริงบนจอเท่ากันทั้งไทยและอังกฤษ ไม่เกิน 4 ขนาด · ปุ่มหน้าแรกอยู่ที่เดิมทุกภาษาทุกโหมด · ไม่มีคำไหนถูกตัด */
    @Test fun i_zz_sameInBoth() {
        fun sh(c: String) { ua.executeShellCommand(c).close(); SystemClock.sleep(2500) }
        fun all(v: View, l: ArrayList<android.widget.TextView>) { if (!v.isShown) return; if (v is android.widget.TextView && v !is android.widget.Switch && v.text.isNotEmpty()) l += v; if (v is ViewGroup) for (i in 0 until v.childCount) all(v.getChildAt(i), l) }
        for (q in listOf("READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO")) sh("pm grant com.arak.freeturn android.permission.$q")
        val out = StringBuilder(); val every = sortedSetOf<Int>()
        fun seen(v: View, tag: String, z: String): List<Int> { check(v); var r = emptyList<Int>(); ins.runOnMainSync { val l = ArrayList<android.widget.TextView>(); all(v, l); r = l.map { Math.round(it.textSize) }; out.append("$tag ").append(l.joinToString(" | ") { "${it.text.toString().replace("\n", " ").take(18)}=${"%.1f".format(it.textSize / a.resources.displayMetrics.density)}" }).append("\n"); if (z == "1.0") every += r.map { Math.round(it / a.resources.displayMetrics.density) } }; return r }
        try { for ((z, den) in listOf("1.0" to 0, "1.0" to 480, "1.3" to 0, "1.3" to 480, "2.0" to 540)) { end(); sh("settings put system font_scale $z"); sh(if (den > 0) "wm density $den" else "wm density reset"); val got = HashMap<String, List<List<Int>>>(); val spots = HashMap<String, List<Rect>>()
            for (g in listOf("th", "en")) { val s = ArrayList<List<Int>>(); val tag = "${z}_${den}_$g"; wipe(); lang(g, "light"); pref { putBoolean("hintVid", true); putBoolean("hintSet2", true); putFloat("fabY", 0f); putBoolean("fabL", false); putInt("awMode", 1); putInt("tab", 0) }; start(); SystemClock.sleep(600)
                fun three() = listOf(box(a.emptyInfo))
                s += seen(a.emptyTop, "home $tag", z); spots[g] = three(); val scr = Rect(0, 0, a.view.width, a.view.height); assertTrue("${three()}", three().all { scr.contains(it) } && three().zipWithNext().all { (p, q) -> p.right < q.left }); check(a.window.decorView); shot("ft_v1_home_$tag"); val before = three(); ins.runOnMainSync { a.lookRow.performClick() }; SystemClock.sleep(300); assertEquals("ปุ่มขยับตอนเปลี่ยนโหมดมืด", before, three()); if (z == "1.0") shot("ft_v1_home_dark_$tag"); ins.runOnMainSync { a.lookRow.performClick() }; SystemClock.sleep(300)
                ins.runOnMainSync { a.openSheet() }; SystemClock.sleep(500); s += seen(a.sheet, "set $tag", z); shot("ft_v2_set_$tag"); ins.runOnMainSync { a.scroll.scrollTo(0, 99999) }; SystemClock.sleep(300); shot("ft_v2_set_end_$tag"); ins.runOnMainSync { a.closeSheet() }
                load(pic("n.jpg", 900, 1200)); bar(true); tap(a.bulbBtn); s += seen(a.awakePop, "pop $tag", z); assertTrue(scr.contains(box(a.awakePop))); shot("ft_v4_pop_$tag"); tap(a.bulbBtn)
                tap(a.openBtn); SystemClock.sleep(1500); s += seen(a.pickPage, "pick $tag", z).distinct().sorted(); shot("ft_v5_pick_$tag"); tap(a.tabs[2]); SystemClock.sleep(1500); check(a.pickPage); shot("ft_v6_albums_$tag"); ins.runOnMainSync { a.closeGallery() }; SystemClock.sleep(300); got[g] = s; end() }
            assertEquals("ไทยกับอังกฤษขนาดไม่เท่ากัน $z $den\n$out", got["th"]!!.map { it.sorted() }, got["en"]!!.map { it.sorted() }); assertEquals("ปุ่มหน้าแรกขยับตอนเปลี่ยนภาษา", spots["th"], spots["en"]) }
            assertTrue("ขนาดเกินชุด $every", every.all { it in listOf(14, 16, 18, 24) })
        } finally { android.util.Log.i("FT_SHARP", "SIZES $every"); out.lines().forEach { android.util.Log.i("FT_SHARP", it) }; end(); sh("settings put system font_scale 1.0"); sh("wm density reset"); lang("th") }
    }
    @Test fun g99_choiceAir() {
        fun sh(c: String) { ua.executeShellCommand(c).close(); SystemClock.sleep(2500) }
        fun air(g: ViewGroup, least: Int, same: Boolean) = ins.runOnMainSync { val d = a.resources.displayMetrics.density; val l = (0 until g.childCount).map { g.getChildAt(it) as android.widget.TextView }
            for (v in l) { val side = (v.width - v.layout.getLineWidth(0)) / 2f / d; assertTrue("เบียดขอบ ${v.text} $side", side >= least) }
            if (same) assertEquals("ขนาดไม่เท่ากัน", 1, l.map { it.textSize }.toSet().size); assertTrue("เล็กไป ${l[0].textSize / d}", l[0].textSize >= a.full(16f) - 1) }
        try { for ((z, den) in listOf("1.0" to 0, "1.15" to 0, "1.3" to 0, "1.5" to 0, "1.3" to 540)) {
            end(); sh("settings put system font_scale $z"); if (den > 0) sh("wm density $den")
            for (l in listOf("th", "en")) { lang(l); pref { putBoolean("hintVid", true); putFloat("fabY", 0f); putInt("awMode", 1) }; start(); load(pic("n.jpg", 900, 1200)); bar(true);
                tap(a.bulbBtn); assertTrue(a.awakePop.isShown); check(a.awakePop); air(a.awakePop, 7, true); val im = shot("ft_k1_pick_${z}_${den}_$l"); if (!a.awakePop.stacked) assertFalse("เลือกช่องกลางต้องไม่มีเส้น", line(im, a.awakePop, 1) || line(im, a.awakePop, 2)); tap(a.bulbBtn)
                tap(a.infoBtn); SystemClock.sleep(400); check(a.sheet); shot("ft_k2_set_${z}_${den}_$l"); ins.runOnMainSync { a.closeSheet() }; end() } }
        } finally { end(); sh("settings put system font_scale 1.0"); sh("wm density reset"); lang("th") }
    }

    @Test fun g97_lockShakes() {
        lang("th"); wipe(); pref { putBoolean("fabL", false); putFloat("fabY", 0f); remove("iconA");  }; start(); load(pic("k.jpg", 1000, 1400)); bar(true); tap(a.lockBtn); SystemClock.sleep(500); val d = a.resources.displayMetrics.density
        for (open in listOf(true, false)) { bar(open); SystemClock.sleep(400); val still = listOf(a.barBtn, a.openBtn, a.outBtn, a.fitBtn, a.flipBtn, a.bgBtn, a.infoBtn, a.lockBtn); val at0 = still.map { it.x to it.y }; val cx = a.view.pose.cx
            val t = SystemClock.uptimeMillis(); send(MotionEvent.ACTION_DOWN, t, listOf(floatArrayOf(W * .5f, H * .5f))); for (k in 1..3) send(MotionEvent.ACTION_MOVE, t, listOf(floatArrayOf(W * .5f + 40 * k, H * .5f)))
            var menu = 0f; var small = 0f; val end = SystemClock.uptimeMillis() + 900
            while (SystemClock.uptimeMillis() < end) { ins.runOnMainSync { menu = maxOf(menu, kotlin.math.abs(a.lockBtn.scrollX).toFloat()); small = maxOf(small, kotlin.math.abs(a.barBtn.nod)); assertEquals(1f, a.barBtn.scaleX, 0f); assertEquals(at0, still.map { it.x to it.y }) }; SystemClock.sleep(12) }
            send(MotionEvent.ACTION_UP, t, listOf(floatArrayOf(W * .5f + 120, H * .5f))); SystemClock.sleep(200)
            assertTrue("แม่กุญแจต้องสั่น กาง=$open $menu $small", (if (open) menu else small) > 1.5f * d); assertEquals("อีกตัวต้องนิ่ง", 0f, if (open) small else menu, 0f); assertTrue(maxOf(menu, small) <= 4 * d + 1)
            assertEquals(0, a.lockBtn.scrollX); if (open) noOverlap(); assertEquals(0f, a.barBtn.nod, 0f); assertEquals(cx, a.view.pose.cx, 0f); shot("ft_i0_lock_$open") }
        bar(true); tap(a.lockBtn); wipe()
    }

    /** เมนูบนกับแผงเล่นค้างตามที่ซ่อนหรือโชว์ไว้ แยกกัน · สัญลักษณ์บนหัวไอคอนบอกรูป/วิดีโอตลอด */
    @Test fun g96_staysAsLeft() {
        lang("th"); wipe(); pref { putBoolean("fabL", false); putFloat("fabY", 0f); remove("iconA"); putBoolean("hintVid", true); putBoolean("hintSet2", true); putBoolean("hint13", true) }; start(); val d = a.resources.displayMetrics.density
        fun disc(b: Bitmap): Int { val q = box(a.barBtn); return Color.green(b.getPixel((q.exactCenterX() - 8.6f * d).toInt(), (q.exactCenterY() - 26.2f * d).toInt())) }
        load(solid("k2.png", Color.BLACK)); assertFalse(a.barBtn.film); assertTrue("บนรูปดำต้องขาว", disc(shot("ft_h0_photo_mark")) > 120); load(solid("w2.png", Color.WHITE)); shot("ft_h1_photo_mark_white")
        loadAll(pic("h1.jpg", 1000, 1400), vid("clip.mp4"), pic("h2.jpg", 900, 900)); bar(true); noOverlap(); shot("ft_h2_photo_menu"); val k0 = mark(); tapAt(k0.exactCenterX(), k0.top + 14f); assertFalse("แตะวงกลมต้องหุบเมนู", a.bar.isShown); tapAt(k0.exactCenterX(), k0.top + 14f); assertTrue("แตะวงกลมต้องกางเมนู", a.bar.isShown)
        swipe(-W * .6f, H * .3f); until(15000) { a.player?.ready == true }; assertTrue("ปัดแล้วเมนูต้องยังกาง", a.bar.isShown); assertTrue(a.barBtn.film); assertTrue(a.vbar.isShown); val h3 = shot("ft_h3_video_menu")
        run { val y0 = box(a.counter); swipe(-W * .6f, H * .3f); assertTrue(a.counter.isShown); assertEquals("ตัวบอกชุดต้องไม่เลื่อน", y0.top, box(a.counter).top); shot("ft_h3b_counter_photo"); swipe(W * .6f, H * .3f); until(15000) { a.player?.ready == true }; assertEquals(y0.top, box(a.counter).top) }
        run { SystemClock.sleep(2300); tap(a.seekBar); SystemClock.sleep(900); val im = shot("ft_h3c_rail"); val b = box(a.seekBar); val y = b.exactCenterY().toInt()
            fun g(f: Float) = Color.green(im.getPixel((b.left + b.width() * f).toInt(), y))
            assertTrue("ส่วนที่เล่นแล้วต้องขาว ${g(.25f)}", g(.25f) > 245); assertTrue("ส่วนที่ยังไม่ถึงต้องจางชัด ${g(.8f)}", g(.8f) <= 125 && g(.8f) >= 80); assertEquals(h3.width, im.width) }
        tapAt(W / 2f, H * .5f); assertFalse(a.vbar.isShown); assertTrue(a.barBtn.film); swipe(-W * .6f, H * .3f); assertFalse(a.barBtn.film); swipe(W * .6f, H * .3f); until(15000) { a.player?.ready == true }; assertFalse("ซ่อนแผงไว้ต้องไม่เด้งเอง", a.vbar.isShown); assertTrue(a.barBtn.film); bar(false); assertTrue(a.barBtn.film); shot("ft_h4_video_all_hidden"); tap(a.barBtn)
        film(vid("clip.avi")); assertTrue("เปิดไฟล์ใหม่เมนูต้องยังกาง", a.bar.isShown); assertFalse("เปิดไฟล์ใหม่แผงต้องยังซ่อน", a.vbar.isShown); tapAt(W / 2f, H * .5f); assertTrue(a.vbar.isShown); bar(false); film(vid("clip.mp4")); assertFalse(a.bar.isShown); assertTrue(a.vbar.isShown); bar(true); tap(a.lockBtn); bar(false); shot("ft_h4b_video_locked"); bar(true); tap(a.lockBtn)
        // ลากไอคอนตอนเมนูกาง วางแล้วเมนูกลับมา · นำออกแล้วเอากลับมาก็ยังกาง
        bar(true); dragIcon(W * .1f, H * .7f); SystemClock.sleep(400); assertTrue("ลากแล้วเมนูต้องกลับมา", a.bar.isShown); noOverlap(); videoTidy(); shot("ft_h5_dragged"); dragIcon(W * .95f, 0f); SystemClock.sleep(400); val q = box(a.barBtn); assertTrue("สัญลักษณ์ตกขอบจอ $q", q.exactCenterY() - 37.5f * d >= 0); shot("ft_h6_top_edge")
        out(); assertTrue(a.view.pages.isEmpty()); assertFalse(a.bar.isShown); tap(a.undoBtn); until(15000) { a.view.bitmap != null }; SystemClock.sleep(500); assertTrue(a.bar.isShown)
        // ปิดแอปเปิดใหม่ = ค่าเริ่มต้น
        if (a.vbar.isShown) tapAt(W / 2f, H * .5f); end(); start(); until(15000) { a.player?.ready == true }; assertFalse(a.bar.isShown); assertTrue(a.vbar.isShown); pref { putFloat("fabY", 0f); putBoolean("fabL", false) }; end(); wipe()
    }

    /** ซูมลึกรูปใหญ่กว่า 4096: เส้นขนาด 1 จุดต้นฉบับต้องยังแยกออก ทุกทิศกล้อง */
    @Test fun g7_sharpZoom() {
        lang("th"); start(); val c0 = Bitmap.createBitmap(9000, 6000, Bitmap.Config.RGB_565); c0.eraseColor(-1); val p = Paint(); p.color = Color.BLACK
        Canvas(c0).apply { for (x in 0 until 9000 step 4) drawRect(x.toFloat(), 0f, x + 2f, 6000f, p); p.color = Color.RED; drawRect(0f, 0f, 9000f, 1200f, p); p.color = Color.BLUE; drawRect(0f, 0f, 1500f, 6000f, p) }
        val f = File(ctx.cacheDir, "lines.jpg"); f.outputStream().use { c0.compress(Bitmap.CompressFormat.JPEG, 95, it) }; c0.recycle()
        for (o in listOf(1, 6, 3)) { ExifInterface(f.path).apply { setAttribute(ExifInterface.TAG_ORIENTATION, "$o"); saveAttributes() }
            File(ctx.filesDir, "sets").deleteRecursively(); load(Uri.fromFile(f)); ins.runOnMainSync { val q = a.view.pose; q.scale = 6f; q.cx = W / 2f; q.cy = H / 2f; a.view.changed() }
            until(15000) { a.view.pages[0].tile != null }; val b = shot("ft_84_sharp_$o"); var lo = 255; var hi = 0
            for (k in 0 until 60) { val g = Color.green(if (o == 6) b.getPixel(W / 2, H / 2 + k) else b.getPixel(W / 2 + k, H / 2)); lo = min(lo, g); hi = max(hi, g) }; assertTrue("ทิศ $o: $lo..$hi", hi - lo > 150) }
    }

    /** ล็อกแล้วจอไม่พลิก · เปิดรูปเดิมซ้ำมุมเดิมยังอยู่ · เครื่องเต็มบอกตรงๆ · ปุ่มอัปเดตไม่ค้าง · เปิดแอปซ้อนเร็วๆ การ์ดยังมีเจ้าของ */
    @Test fun g8_fixes() {
        lang("th"); wipe(); start(); val u = pic("again.jpg", 1200, 1500); load(u); twist(33f, 1.2f); val r = a.view.pose.rot; load(pic("else.jpg", 700, 700)); load(u); assertEquals(r, a.view.pose.rot, .05f)
        bar(true); tap(a.lockBtn); ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); ua.setRotation(android.app.UiAutomation.ROTATION_UNFREEZE); assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LOCKED, a.requestedOrientation); tap(a.lockBtn); assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, a.requestedOrientation); ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0)
        val old = a.view.bitmap; a.sets.needFree = Long.MAX_VALUE; ins.runOnMainSync { a.open(pic("full.jpg", 500, 500)) }; until { a.noteText().contains("พื้นที่") }; assertSame(old, a.view.bitmap); shot("ft_85_no_room"); a.sets.needFree = 40L shl 20
        fun set(n: String, v: Any) = Updater::class.java.getDeclaredField(n).apply { isAccessible = true }.set(null, v)
        try { ins.runOnMainSync { set("state", Updater.S.INSTALLING); set("asking", true); set("why", ""); Updater.back(a) }; SystemClock.sleep(2500); assertEquals("กลับมาเฉยๆ ห้ามถือว่ายกเลิก", Updater.S.INSTALLING, Updater.state); assertEquals("", Updater.why) } finally { set("asking", false); set("state", Updater.S.IDLE) }
        val one = a; ins.runOnMainSync { one.finish() }; start(); SystemClock.sleep(1500); assertSame(a, Updater.owner); assertNotNull(Updater.confirm)
    }

    /** เส้นตอนติดตั้งต้องเดิน: ถ่ายสองครั้งห่างกันแล้วต้องไม่เหมือนกัน */
    private fun moves(v: View) {
        fun line(): List<Int> { val r = box(v); val b = ua.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false); return (r.left until r.right step 4).map { b.getPixel(it, r.centerY()) } }
        val seen = (1..3).map { val l = line(); SystemClock.sleep(330); l }.toSet(); assertTrue("เส้นตอนติดตั้งต้องเดิน", seen.size > 1)
    }

    /** เส้นโหลดในหน้าตั้งค่า: หนา 3dp เริ่มตรงตัวหนังสือ จบตรงตัวเลข แถวไม่ขยับ */
    @Test fun g9_updateLine() {
        fun set(n: String, v: Any) = Updater::class.java.getDeclaredField(n).apply { isAccessible = true }.set(null, v)
        fun pos(v: View) = IntArray(2).also { v.getLocationOnScreen(it) }
        try { for ((l, look) in listOf("th" to "light", "en" to "dark")) {
            lang(l, look); start(); ins.runOnMainSync { a.openSheet() }; until { a.updBtn.height > 0 }; val h = a.updBtn.height; val d = a.resources.displayMetrics.density
            ins.runOnMainSync { a.scroll.scrollTo(0, 9999) }; SystemClock.sleep(300); val y1 = pos(a.updBtn)[1]
            for ((st, p) in listOf(Updater.S.NEWER to 0, Updater.S.LOADING to 2, Updater.S.LOADING to 45, Updater.S.LOADING to 100, Updater.S.INSTALLING to 100, Updater.S.NEWER to 0)) {
                ins.runOnMainSync { set("newer", "9.9"); set("state", st); set("pct", p); Updater.onChange() }; SystemClock.sleep(300); val on = st != Updater.S.NEWER
                assertEquals(if (on) View.VISIBLE else View.INVISIBLE, a.updBar.visibility); assertEquals(h, a.updBtn.height); assertEquals(y1, pos(a.updBtn)[1])
                if (on) { assertFalse("เส้นวิ่งไปมา", a.updBar.isIndeterminate); assertEquals(p, a.updBar.progress); assertEquals(3 * d, a.updBar.height.toFloat(), 1.5f); assertEquals("ซ้าย", pos(a.updBtn.label)[0].toFloat(), pos(a.updBar)[0].toFloat(), 2f); assertEquals("ขวา", (pos(a.updBtn.value)[0] + a.updBtn.value.width).toFloat(), (pos(a.updBar)[0] + a.updBar.width).toFloat(), 2f)
                    if (p == 45) shot("ft_8l_loading_$l") else if (st == Updater.S.INSTALLING) { shot("ft_8l_installing_$l"); moves(a.updBar) }; assertEquals(st == Updater.S.INSTALLING, a.updBar.sweep) }
            }
            // การ์ดอัปเดตบนหน้าแรก: ใช้เส้นแบบเดียวกัน
            ins.runOnMainSync { a.closeSheet(); set("newer", "9.9"); set("state", Updater.S.LOADING); set("pct", 45); Updater.onChange() }; SystemClock.sleep(500); assertTrue(a.offerBar.isShown); assertFalse(a.offerBar.sweep); shot("ft_8p_card_load_$l")
            ins.runOnMainSync { set("state", Updater.S.INSTALLING); set("pct", 100); Updater.onChange() }; SystemClock.sleep(500); moves(a.offerBar); for (k in 1..3) { shot("ft_8p_card_install_${l}_$k"); SystemClock.sleep(200) }
            ins.runOnMainSync { set("state", Updater.S.IDLE); set("newer", ""); set("pct", 0) }; end() }
        } finally { set("state", Updater.S.IDLE); set("newer", ""); set("pct", 0); lang("th") }
    }

    /** โหมดมืด: ค่าเดิมของเครื่องที่อัปเดตมาใช้ได้เหมือนเดิม · กดวนครบ 3 แบบ สีเปลี่ยนจริง และไม่มีคำไหนถูกตัด */
    @Test fun g9c_darkMode() {
        end(); wipe()   // ข้อก่อนหน้าอาจเปิดไฟล์ค้างไว้ หน้าแรกจึงไม่ขึ้น
        fun sh(c: String) { ua.executeShellCommand(c).close(); SystemClock.sleep(2500) }
        fun look() = ctx.getSharedPreferences("freeturn", 0).getString("look", "?")
        fun bright() = android.graphics.Color.luminance(shotNow(box(a.lookBtn))) > .5f
        val night = "cmd uimode night"
        try { for (phone in listOf(false, true)) { end(); sh("$night ${if (phone) "yes" else "no"}")
            for (g in listOf("th", "en")) { val w = if (g == "th") "โหมดมืด" else "Dark mode"
                // ยังไม่เคยแตะ = ตามมือถือ · เคยเลือกไว้ = ตามที่เลือก
                for (k in listOf("light", "dark", "")) { lang(g, k); start(); ins.runOnMainSync { a.openSheet() }; until { a.lookBtn.height > 0 }; SystemClock.sleep(300); val lit = if (k == "") !phone else k == "light"; assertEquals(w, a.lookBtn.label.text.toString()); assertEquals("$phone $k", !lit, a.lookRow.isChecked); assertEquals("$phone $k", lit, bright()); if (k != "") end() }
                fun at() = listOf<View>(a.lookBtn, a.awakeRow, a.allRow, a.noteBox).map { box(it) }
                val at0 = at(); var dark = phone
                for (by in listOf<View>(a.lookRow, a.lookBtn)) { tap(by); SystemClock.sleep(300); dark = !dark; assertEquals(if (dark) "dark" else "light", look()); assertEquals(dark, a.lookRow.isChecked); assertEquals(at0, at()); assertEquals(!dark, bright()); if (!phone) shot("ft_8n_dark_${g}_$dark") }
                end() } }
            sh("$night no")
        } finally { end(); sh("settings put system font_scale 1.0"); sh("wm density reset"); sh("$night no"); lang("th") }
    }

    /** ภาพหน้าแรกกับหน้าตั้งค่าที่จอและตัวหนังสือหลายขนาด */
    /** ข้อความที่ขึ้นบรรทัดใหม่ต้องไม่ขาดกลางคำ */
    private fun noSplit(v: View, tag: String) { if (!v.isShown) return
        if (v is android.widget.TextView && v.layout != null) { val s = v.text.toString(); for (i in 0 until v.layout.lineCount - 1) { val e = v.layout.getLineEnd(i)
            for (w in listOf("แจ้ง\u2060เตือน", "แจ้งเตือน", "หน้าจอ", "เวอร์ชัน", "อัปเดต", "ไอคอน", "อัตโนมัติ", "ตั้งค่า", "ติดตั้ง", "เริ่มต้น", "ความเข้ม", "ทุกแอป", "ประวัติ", "วิธีใช้")) { var k = s.indexOf(w); while (k >= 0) { assertFalse("ขาดกลางคำ $tag $w ใน $s", e > k && e < k + w.length); k = s.indexOf(w, k + 1) } } } }
        if (v is ViewGroup) for (i in 0 until v.childCount) noSplit(v.getChildAt(i), tag) }
    /** คำในปุ่มต้องอยู่กลางปุ่มจริงเมื่อวัดจากพิกเซล (ตัวหนังสือสีขาวบนพื้นเข้ม) */
    /** กรอบของสิ่งที่เห็นจริงในช่อง เทียบกับสีพื้นตรงมุมช่อง */
    private fun ink(im: android.graphics.Bitmap, b: Rect): Rect { val g = im.getPixel(b.left + 1, b.top + 1); val r = Rect(9999, 9999, -1, -1)
        for (y in b.top until b.bottom) for (x in b.left until b.right) { val p = im.getPixel(x, y); if (abs(Color.red(p) - Color.red(g)) + abs(Color.green(p) - Color.green(g)) + abs(Color.blue(p) - Color.blue(g)) > 90) { r.left = min(r.left, x); r.top = min(r.top, y); r.right = max(r.right, x + 1); r.bottom = max(r.bottom, y + 1) } }; return r }
    /** แถวความเข้ม: เลข เส้น และไอคอนรีเซ็ตอยู่ระดับเดียวกัน ไอคอนตรงแนวขวากับช่องภาษา */
    private fun levelRow(tag: String) { val d = a.resources.displayMetrics.density; val right = box(a.langSet).right; ins.runOnMainSync { a.iconBar.progress = 25; a.scroll.scrollTo(0, a.scroll.scrollY + box(a.iconBar).centerY() - box(a.scroll).centerY()) }; SystemClock.sleep(400); val im = shot("ft_yr_$tag")
        val y = box(a.iconBar).exactCenterY(); val n = ink(im, box(a.vIcon)); val q = box(a.resetBtn); val r = ink(im, Rect(q.left, q.top, min(q.right, box(a.scroll).right), q.bottom)); assertEquals("เลข $tag", y, n.exactCenterY(), 1.2f * d); assertEquals("ไอคอน $tag", y, r.exactCenterY(), 1.2f * d); assertEquals("เลขกับไอคอน $tag", n.exactCenterY(), r.exactCenterY(), 1.2f * d); assertEquals("แนวขวา $tag", right.toFloat(), r.right.toFloat(), 2f * d)
        ins.runOnMainSync { a.iconBar.progress = 60; a.scroll.scrollTo(0, 0) }; SystemClock.sleep(200) }
    private fun inkMid(im: android.graphics.Bitmap, v: View, tag: String) { val b = box(v); val d = a.resources.displayMetrics.density; var lo = Int.MAX_VALUE; var hi = -1
        for (y in b.top + (8 * d).toInt() until b.bottom - (8 * d).toInt()) for (x in b.left + (12 * d).toInt() until b.right - (12 * d).toInt()) { val k = im.getPixel(x, y); if (Color.red(k) > 238 && Color.green(k) > 238) { if (y < lo) lo = y; if (y > hi) hi = y } }
        assertTrue("คำไม่อยู่กลางปุ่ม $tag ${b.top}..${b.bottom} $lo..$hi", hi > 0 && abs((lo + hi) / 2f - b.exactCenterY()) <= 2f * d) }   // ไทยกับ English อยู่บรรทัดเดียวกัน แต่ตัวอักษรสูงไม่เท่ากัน กลางพอดีทั้งสองคำไม่ได้
    /** ปุ่มภาษาและทุกแถวที่มีสวิตช์ต้องอยู่แถวเดียว ไม่ว่าตัวหนังสือหรือจอจะตั้งใหญ่แค่ไหน */
    @Test fun g9g_oneRow() {
        fun sh(c: String) { ua.executeShellCommand(c).close(); SystemClock.sleep(2500) }
        try { for ((z, den, fat) in listOf(Triple("1.0", 420, 0), Triple("1.3", 420, 0), Triple("1.3", 450, 0), Triple("1.3", 480, 0), Triple("1.3", 480, 300), Triple("1.3", 510, 0), Triple("2.0", 540, 300), Triple("1.5", 600, 0))) {
            end(); sh("settings put system font_scale $z"); sh("wm density $den"); sh("settings put secure font_weight_adjustment $fat"); val tag = "${z}_${den}_$fat"
            for (g in listOf("th", "en")) { lang(g); end(); start(); ins.runOnMainSync { a.openSheet() }; SystemClock.sleep(500); inkMid(shot("ft_y_${tag}_$g"), a.langSet.getChildAt(if (g == "th") 0 else 1), "$tag $g"); levelRow("${tag}_$g")
                ins.runOnMainSync { noSplit(a.sheet, "$tag $g") }
                val n = box(a.langBtn); val l = box(a.langSet); val d = a.resources.displayMetrics.density; val x = box(a.langBtn.label)
                assertTrue("ตกแถว $tag $g $n $l", abs(n.centerY() - l.centerY()) <= 2 && l.height() <= 50 * d)
                assertEquals("ชื่อภาษาตกบรรทัด $tag $g", 1, a.langBtn.label.lineCount); assertTrue("ชื่อชนช่อง $tag $g $x $l", x.left + a.langBtn.label.layout.getLineWidth(0) <= l.left); assertTrue("ล้นจอ $tag $l", l.right <= W)
                for (i in 0..1) { val c = a.langSet.getChildAt(i) as android.widget.TextView; assertEquals(1, c.lineCount); assertTrue("คำเบียดขอบช่อง $tag $g ${c.text} ${c.layout.getLineWidth(0)} ${c.width}", c.layout.getLineWidth(0) <= c.width - (if (den >= 540) 20 else 26) * d) }
                assertEquals("สองช่องไม่เท่ากัน $tag", a.langSet.getChildAt(0).width, a.langSet.getChildAt(1).width)
                if (den <= 510) for (r in listOf(a.lookRow, a.awakeRow, a.allRow)) { val q = (r.parent as MainActivity.Row).label; assertEquals("แถวตก 2 บรรทัด $tag ${q.text}", 1, q.lineCount) }
                val was = l; tap(a.langSet.getChildAt(if (g == "th") 1 else 0)); SystemClock.sleep(400); assertEquals("ช่องภาษาขยับ $tag", was, box(a.langSet)); check(a.sheet); if (g == "th") { ins.runOnMainSync { a.lookRow.performClick() }; SystemClock.sleep(400); shot("ft_y_${tag}_dark"); ins.runOnMainSync { a.lookRow.performClick() } }; ins.runOnMainSync { a.closeSheet() } } } }
        finally { end(); sh("settings put secure font_weight_adjustment 0"); sh("settings put system font_scale 1.0"); sh("wm density reset"); lang("th") }
    }
    /** กดหัวข้อ "วิธีใช้" กับ "ประวัติเวอร์ชัน": เปิดแล้วหัวข้ออยู่บนและเห็นเนื้อหา · ปิดแล้วกลับที่เดิมโดยไม่กระโดด */
    private fun folds(tag: String) { val d = a.resources.displayMetrics.density
        for ((r, n) in listOf(a.howRow to "how", a.logRow to "log")) { ins.runOnMainSync { a.scroll.scrollTo(0, 99999) }; SystemClock.sleep(200); val y0 = a.scroll.scrollY; val body = (r.parent as ViewGroup).let { g -> g.getChildAt(g.indexOfChild(r) + 1) }; val was = box(r)
            tap(r); SystemClock.sleep(900); val s = box(a.scroll); val top = box(r).top - s.top; assertTrue("ไม่เปิด $tag $n", body.isShown); val b = box(body)
            if (a.scroll.scrollY == y0) assertTrue("ไม่เห็นเนื้อหา $tag $n", b.bottom <= s.bottom + 2) else assertTrue("หัวข้อไม่อยู่บน $tag $n $top", top in 0..(12 * d).toInt() || b.bottom <= s.bottom + 2)
            shot("ft_x_fold_${n}_$tag"); tap(r); val seen = ArrayList<Int>(); val e = SystemClock.uptimeMillis() + 700; while (SystemClock.uptimeMillis() < e) ins.runOnMainSync { seen.add(a.scroll.scrollY) }
            assertFalse("ไม่ปิด $tag $n", body.isShown); assertEquals("ไม่กลับที่เดิม $tag $n", y0, a.scroll.scrollY); assertEquals("หัวข้อไม่กลับที่เดิม $tag $n", was, box(r)); assertEquals("หน้าเด้งกลับไปมา $tag $n $seen", seen.sortedDescending(), seen) } }
    /** กรอบของสิ่งที่วาดจริงของชิ้นเดียว ไม่รวมพื้นหลังของมัน พิกัดในตัวเอง */
    private fun own(v: View, least: Int = if (v is android.widget.Switch) 24 else 110): Rect? { if (v.width == 0 || v.height == 0) return null; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); val g = v.background; val al = g?.alpha ?: 255; g?.alpha = 0; val c = Canvas(b); v.draw(c); g?.alpha = al
        val p = IntArray(b.width * b.height); b.getPixels(p, 0, b.width, 0, 0, b.width, b.height); val r = Rect(99999, 99999, -1, -1); for (y in 0 until b.height) for (x in 0 until b.width) if (p[y * b.width + x] ushr 24 > least) { if (x < r.left) r.left = x; if (x > r.right) r.right = x; if (y < r.top) r.top = y; if (y > r.bottom) r.bottom = y }
        b.recycle(); return if (r.right < 0) null else Rect(r.left, r.top, r.right + 1, r.bottom + 1) }
    private fun nameOf(v: View) = (v as? android.widget.TextView)?.text?.toString()?.take(18)?.ifEmpty { null } ?: v.contentDescription?.toString()?.take(18) ?: v.javaClass.simpleName
    /** วัดทุกชิ้นที่เห็น: ของในแถวเดียวกันอยู่ระดับเดียวกัน และคำหรือไอคอนในปุ่มอยู่กลางปุ่ม */
    private fun level(root: View, tag: String, bad: ArrayList<String>) = ins.runOnMainSync { val d = a.resources.displayMetrics.density
        fun leaves(v: View, l: ArrayList<View>) { if (!v.isShown) return; if (v is android.widget.LinearLayout && v.orientation == android.widget.LinearLayout.HORIZONTAL) for (i in 0 until v.childCount) leaves(v.getChildAt(i), l) else if (v !is ViewGroup) l.add(v) }
        fun mid(v: View, o: Rect) = IntArray(2).also { v.getLocationOnScreen(it) }[1] + o.exactCenterY()
        fun row2(v: View) = (v.parent as? android.widget.LinearLayout)?.orientation == android.widget.LinearLayout.HORIZONTAL
        fun room(v: View) = if (v === a.closeBtn) 2f else if (v is android.widget.TextView) max(1.5f, v.textSize / d * .13f) else 1.5f   // วรรณยุกต์กับหางตัวอักษรทำให้กรอบคำสูงต่ำไม่เท่ากัน
        fun go(v: View, inRow: Boolean) { if (!v.isShown || v is Gallery.Cell || v is android.widget.AbsListView) return
            val row = v is android.widget.LinearLayout && v.orientation == android.widget.LinearLayout.HORIZONTAL
            if (row && !inRow) { val l = ArrayList<View>(); leaves(v, l); val all = l.mapNotNull { x -> own(x)?.let { x to mid(x, it) } }; val (words, rest) = all.partition { it.first is MainActivity.Mid && (it.first as MainActivity.Mid).thai() }
                // คำไทยแถวเดียวกันใช้เส้นบรรทัดเดียวกัน จึงวัดค่ากลางของทุกคำรวมกัน
                val m = rest + (if (words.isEmpty()) emptyList() else listOf(words[0].first to words.map { it.second }.average().toFloat()))
                if (m.size > 1) { val c = m.map { it.second }.sorted().let { (it[(it.size - 1) / 2] + it[it.size / 2]) / 2 }; for ((x, y) in m) if (abs(y - c) > room(x) * d) bad.add("$tag แถว[${nameOf(x)}] %+.1f".format((y - c) / d)) } }
            if (v !is ViewGroup && v.isClickable && v !is android.widget.SeekBar && v !is android.widget.Switch) own(v)?.let { o -> val dy = (o.exactCenterY() - v.height / 2f) / d; val dx = (o.exactCenterX() - v.width / 2f) / d
                val kin = (v.parent as? ViewGroup)?.let { p -> (0 until p.childCount).count { (p.getChildAt(it) as? MainActivity.Mid)?.let { k -> k.isShown && k.thai() } == true } } ?: 0; if (!(row2(v) && kin > 1) && abs(dy) > room(v)) bad.add("$tag ปุ่ม[${nameOf(v)}] y%+.1f".format(dy)); if (v is android.widget.ImageView && abs(dx) > 1.5f) bad.add("$tag ปุ่ม[${nameOf(v)}] x%+.1f".format(dx)) }
            if (v is ViewGroup) for (i in 0 until v.childCount) go(v.getChildAt(i), row) }
        go(root, false) }
    /** ขอบขวาของทุกแถวในหน้าตั้งค่าตรงกัน */
    private fun rights(tag: String, bad: ArrayList<String>) = ins.runOnMainSync { val d = a.resources.displayMetrics.density; val want = box(a.langSet).right.toFloat()
        for ((v, n) in listOf<Pair<View, String>>(a.lookRow to "dark", a.awakeRow to "awake", a.allRow to "all", a.noteRow to "note", a.resetBtn to "reset", a.autoRow to "auto", a.howRow.tail to "how", a.logRow.tail to "log")) if (v.isShown) own(v)?.let { val x = IntArray(2).also { l -> v.getLocationOnScreen(l) }[0] + it.right; if (abs(x - want) > 2f * d) bad.add("$tag ขอบขวา[$n] %+.1f".format((x - want) / d)) } }
    @Test fun g9h_align() {
        fun sh(c: String) { ua.executeShellCommand(c).close(); SystemClock.sleep(2500) }
        val bad = ArrayList<String>()
        try { for ((z, den) in listOf("1.0" to 420, "1.3" to 480, "2.0" to 540)) { end(); sh("settings put system font_scale $z"); sh("wm density $den")
            for (g in listOf("th", "en")) { val t = "${z}_$g"; end(); wipe(); lang(g, if (g == "en" && z == "1.3") "dark" else "light"); pref { putBoolean("fabL", false); putFloat("fabY", 0f); putBoolean("hintVid", true); putBoolean("hintSet2", true); putInt("awMode", 2); remove("light") }; start(); SystemClock.sleep(400); val top = a.window.decorView
                level(top, "$t หน้าแรก", bad); ins.runOnMainSync { a.openSheet() }; SystemClock.sleep(500); ins.runOnMainSync { a.iconBar.progress = 25 }; SystemClock.sleep(200); level(a.sheet, "$t ตั้งค่า", bad); rights(t, bad); folds(t); ins.runOnMainSync { a.closeSheet() }
                loadAll(pic("l1.jpg", 900, 1200), pic("l2.jpg", 900, 1200), pic("l3.jpg", 900, 1200)); level(a.counter, "$t ตัวนับ", bad); bar(true); shot("ft_x_menu_$t"); level(a.bar, "$t เมนู", bad)
                for ((b, p) in listOf<Pair<View, View>>(a.bgBtn to a.colorBox, a.bulbBtn to a.awakePop, a.outBtn to a.outBox)) { tap(b); SystemClock.sleep(350); assertTrue("$t ${nameOf(b)}", p.isShown); shot("ft_x_pop_${p.javaClass.simpleName}_${nameOf(b).take(4)}_$t"); level(p, "$t กล่อง", bad); if (p !== a.outBox) tap(b) }
                tap(a.outOne); SystemClock.sleep(500); assertTrue(a.undoBox.isShown); level(a.undoBox, "$t เอากลับ", bad); if (a.bar.isShown) bar(false)
                film(vid("clip.mp4")); if (!a.vbar.isShown) tapAt(W / 2f, H * .5f); assertTrue(a.vbar.isShown); shot("ft_x_video_$t"); level(a.vbar, "$t วิดีโอ", bad)
                for ((b, p) in listOf<Pair<View, View>>(a.sunBtn to a.lightPop, a.volBtn to a.volBox, a.rateBtn to a.rateBox)) { if (!a.vbar.isShown) tapAt(W / 2f, H * .5f); if (b === a.sunBtn) bar(true); tap(b); SystemClock.sleep(350); if (p.isShown) { shot("ft_x_vpop_${nameOf(b).take(4)}_$t"); level(p, "$t กล่องวิดีโอ", bad); tap(b) } else bad.add("$t กล่องไม่เปิด ${nameOf(b)}"); SystemClock.sleep(200) }
                ins.runOnMainSync { a.pickPage.visibility = View.VISIBLE; a.pickPage.bringToFront() }; SystemClock.sleep(400); shot("ft_x_pick_$t"); level(a.pickPage, "$t เลือกไฟล์", bad) } } }
        finally { end(); sh("settings put system font_scale 1.0"); sh("wm density reset"); lang("th") }
        assertTrue("ไม่ตรงแนว ${bad.size} จุด\n" + bad.joinToString("\n"), bad.isEmpty())
    }
    /** กดปุ่มเสียงหรือความสว่างแล้วลาก: แถบหันตามการถือเครื่อง ลากตามแนวแถบปรับได้สุดทั้งสองทาง ลากผิดแนวไม่มีผล ภาพไม่ขยับ ปล่อยแล้วกล่องหายเอง · แตะเฉยๆ กล่องอยู่ค้าง */
    @Test fun g9i_pull() {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager; val s0 = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC); val smax = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
        am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, smax, 0)
        var seen = false
        fun pull(v: View, dx: Float, dy: Float, hold: Long = 0, name: String? = null, step: Int = 1) { val d = a.resources.displayMetrics.density; val b = box(v); val x = b.exactCenterX(); val y = b.exactCenterY(); val t = SystemClock.uptimeMillis(); val n = max(1, max(abs(dx), abs(dy)).toInt() / step)
            send(MotionEvent.ACTION_DOWN, t, listOf(floatArrayOf(x, y))); if (hold > 0) SystemClock.sleep(hold); for (k in 1..n) { SystemClock.sleep(6); send(MotionEvent.ACTION_MOVE, t, listOf(floatArrayOf(x + dx * d * k / n, y + dy * d * k / n))) }
            if (name != null) { SystemClock.sleep(200); shot(name) }; send(MotionEvent.ACTION_UP, t, listOf(floatArrayOf(x + dx * d, y + dy * d))); ins.runOnMainSync { seen = a.volBox.isShown || a.lightPop.isShown }; SystemClock.sleep(150); ins.waitForIdleSync() }
        fun plain() = on { a.volBar.progress = 100; a.lightPop.reset.performClick() }
        fun sh(c: String) { ua.executeShellCommand(c).close(); SystemClock.sleep(2500) }
        fun both() = listOf<Triple<View, View, () -> Int>>(Triple(a.volBtn, a.volBox) { a.volBar.progress }, Triple(a.sunBtn, a.lightPop) { a.view.page!!.light + 100 })
        try { for (den in listOf(420, 480)) { end(); sh("wm density $den"); am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, smax, 0); lang("th"); wipe(); pref { putBoolean("hintVid", true); putBoolean("fabL", false); putFloat("fabY", 0f); putInt("vol", 100); putBoolean("mute", false); putFloat("rate", 1f) }; start(); film(vid("clip.mp4")); if (!a.vbar.isShown) tapAt(W / 2f, H * .5f); bar(true); videoTidy(); noOverlap(); shot("ft_p0_row_$den")
            val cx = a.view.pose.cx; val cy = a.view.pose.cy; val file = a.view.page
            for ((b, bx, now) in both()) { val n = if (b === a.volBtn) "vol" else "sun"
                pull(b, 0f, -32f, name = "ft_p1_${n}_up_$den"); assertTrue("กล่องไม่ขึ้นตอนลาก", seen); assertTrue("แถบต้องตั้ง $n", bx.height > bx.width * 2); val up = now() - 100; until(4000) { !bx.isShown }; assertTrue("$n $up", up in 30..64); plain()
                if (b === a.sunBtn) { pull(b, 0f, 32f); val down = 100 - now(); assertTrue("ขึ้นลงไม่เท่ากัน $n $up $down", abs(up - down) <= 3); until(4000) { !bx.isShown }; plain() }
                pull(b, 0f, if (b === a.volBtn) -66f else -72f); assertEquals("เพิ่มไม่สุด $n", 200, now()); until(4000) { !bx.isShown }; plain()
                pull(b, 0f, if (b === a.volBtn) 42f else 72f, 700); assertEquals("ลดไม่สุด $n", 0, now()); until(4000) { !bx.isShown }; plain()
                pull(b, if (b === a.volBtn) -60f else -80f, 0f, step = 12); assertEquals("ลากผิดแนวแล้วค่าเปลี่ยน $n", 100, now()); assertFalse("ลากผิดแนวแล้วกล่องขึ้น $n", bx.isShown)
                pull(b, 0f, 0f, 800); assertEquals("แช่เฉยๆ ค่าเปลี่ยน $n", 100, now()); until(4000) { !bx.isShown }
                tap(b); assertTrue("แตะแล้วไม่เปิด $n", bx.isShown); SystemClock.sleep(1600); assertTrue("กล่องหายเอง $n", bx.isShown); videoTidy(); noOverlap(); tap(b); assertFalse(bx.isShown) }
            on { a.muteBtn.performClick() }; assertTrue(a.player!!.mute); pull(a.volBtn, 0f, -20f); assertFalse("ปรับเสียงแล้วยังเงียบ", a.player!!.mute); until(4000) { !a.volBox.isShown }
            assertEquals("ภาพขยับ", cx, a.view.pose.cx, .5f); assertEquals("ภาพขยับ", cy, a.view.pose.cy, .5f); assertSame(file, a.view.page) }
            // ถือแนวนอน: เมนูเป็นแถวนอน แถบนอน ลากซ้ายขวา
            end(); sh("wm density reset"); wipe(); pref { putBoolean("hintVid", true); putInt("vol", 100) }; start(); film(vid("clip.mp4")); ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_90); SystemClock.sleep(2500); W = a.view.width; H = a.view.height; if (!a.vbar.isShown) tapAt(W / 2f, H * .5f); bar(true); assertFalse(a.tall); noOverlap(); videoTidy()
            for ((b, bx, now) in both()) { val n = if (b === a.volBtn) "vol" else "sun"
                pull(b, 32f, 0f, name = "ft_p2_${n}_land"); assertTrue("กล่องไม่ขึ้น $n", seen); assertTrue("แถบต้องนอน $n", bx.width > bx.height * 2); assertTrue("$n ${now()}", now() in 130..164); until(4000) { !bx.isShown }; plain(); pull(b, -72f, 0f); assertEquals("ลดไม่สุด $n", 0, now()); until(4000) { !bx.isShown }; plain()
                pull(b, 0f, if (b === a.volBtn) -40f else 40f, step = 12); assertEquals("ผิดแนวแล้วค่าเปลี่ยน $n", 100, now()); assertFalse("ลากผิดแนวแล้วกล่องขึ้น แนวนอน $n", bx.isShown); tap(b); shot("ft_p5_${n}_land_tap"); assertTrue("แตะแล้วไม่เปิด แนวนอน $n", bx.isShown); videoTidy(); noOverlap(); tap(b) }
            for ((b, p) in listOf<Pair<View, View>>(a.rateBtn to a.rateBox, a.bulbBtn to a.awakePop, a.bgBtn to a.colorBox)) { tap(b); assertTrue(p.isShown); noOverlap(); videoTidy(); shot("ft_p3_land_${if (p === a.rateBox) "rate" else if (p === a.awakePop) "bulb" else "color"}"); tap(b) } }
        finally { am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, s0, 0); ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); SystemClock.sleep(2000); end(); sh("wm density reset"); pref { putInt("vol", 100) }; lang("th") }
    }
    /** เมนูแถวตั้ง: ปัดสลับรูปกับวิดีโอแล้วปุ่มไม่ขยับ · กล่องทุกอันอยู่ข้างปุ่มที่กด ทั้งขอบซ้ายและขวา ไอคอนลอยอยู่บน กลาง หรือล่าง · เลข เส้น และไอคอนเล่นวนระดับเดียวกัน · ไทยกับ English บรรทัดเดียวกัน */
    @Test fun g9m_vertical() {
        for (g in listOf("th", "en")) for ((left, y) in listOf(false to 0f, true to 0f, false to 1f, true to 1f)) { end(); lang(g); wipe(); pref { putBoolean("fabL", left); putFloat("fabY", y); putBoolean("hintVid", true); putBoolean("hintSet2", true) }; start(); val k = "${g}_${if (left) "L" else "R"}_${(y * 100).toInt()}"
            loadAll(pic("m1.jpg", 1000, 1400), vid("clip.mp4")); bar(true); assertTrue(a.tall); noOverlap(); val menu = listOf<View>(a.openBtn, a.outBtn, a.fitBtn, a.flipBtn, a.sunBtn, a.lockBtn, a.bgBtn, a.bulbBtn, a.infoBtn, a.barBtn); val at = menu.map { box(it) }; shot("ft_z0_photo_$k")
            fun pops(n: String) { for ((b, p) in listOf<Pair<View, View>>(a.sunBtn to a.lightPop, a.bgBtn to a.colorBox, a.bulbBtn to a.awakePop, a.outBtn to a.outBox)) { tap(b); beside(b, p); noOverlap(); markFree(); if (n == "video") videoTidy(); if (p === a.colorBox) { val s0 = a.swatches.map { box(it) }; tap(a.swatches[3]); assertTrue(a.picker.isShown); beside(b, p); assertEquals("วงสีขยับตอนกางช่องเลือกสี", s0.map { it.left }, a.swatches.map { box(it).left }); noOverlap(); if (n == "video") videoTidy(); tap(a.swatches[0]) }; if (g == "th" || n == "video") shot("ft_z1_${n}_${if (p === a.lightPop) "sun" else if (p === a.colorBox) "color" else if (p === a.awakePop) "bulb" else "out"}_$k"); if (p === a.colorBox && a.colorBox.isShown || p !== a.colorBox) tap(b); assertFalse("แตะซ้ำไม่ปิด", p.isShown) }
                tap(a.lockBtn); if (a.tip.isShown) beside(a.lockBtn, a.tip); tap(a.outBtn); beside(a.outBtn, a.tip); noOverlap(); shot("ft_z2_${n}_tip_$k"); tap(a.lockBtn) }
            pops("photo"); swipe(-W * .6f, H * .3f); until(15000) { a.player?.ready == true }; SystemClock.sleep(400); assertEquals("ปัดไปวิดีโอแล้วเมนูขยับ", at, menu.map { box(it) }); noOverlap(); videoTidy(); shot("ft_z3_video_$k"); pops("video")
            for ((b, p) in listOf<Pair<View, View>>(a.volBtn to a.volBox, a.rateBtn to a.rateBox)) { tap(b); assertTrue(p.isShown); noOverlap(); videoTidy(); shot("ft_z4_${if (p === a.volBox) "vol" else "rate"}_$k"); tap(b) }
            swipe(W * .6f, H * .3f); assertEquals("ปัดกลับแล้วเมนูขยับ", at, menu.map { box(it) }) }
        end(); lang("th"); wipe(); pref { putBoolean("fabL", false); putFloat("fabY", 0f); putBoolean("hintVid", true) }; start(); film(vid("clip.mp4")); on { a.player!!.pause() }
        ins.runOnMainSync { val d = a.resources.displayMetrics.density; fun mid(v: View) = IntArray(2).also { v.getLocationOnScreen(it) }[1] + own(v)!!.exactCenterY()
            val line = mid(a.seekBar); val seen = listOf(a.nowText, a.durText, a.loopBtn).map { (mid(it) - line) / d }; assertTrue("ไม่อยู่ระดับเดียวกัน $seen", seen.all { abs(it) <= .6f }) }
        val real = a.player!!.clip.dur; ins.runOnMainSync { a.player!!.clip.dur = 5025000 }; SystemClock.sleep(600); assertEquals("1:23:45", a.durText.text.toString()); shot("ft_z5_long_time"); videoTidy(); ins.runOnMainSync { a.player!!.clip.dur = real }
        for (g in listOf("th", "en")) { lang(g); end(); start(); ins.runOnMainSync { a.openSheet() }; SystemClock.sleep(500); ins.runOnMainSync { val b = (0..1).map { val m = a.langSet.getChildAt(it) as MainActivity.Mid; IntArray(2).also { l -> m.getLocationOnScreen(l) }[1] + m.totalPaddingTop + m.layout.getLineBaseline(0) + m.down() }; assertEquals("ไทยกับ English คนละบรรทัด", b[0], b[1], 1f) }; shot("ft_z6_lang_$g"); ins.runOnMainSync { a.closeSheet() } }
    }
    /** ปัดจากวิดีโอไปรูปแล้วกลับมา: ภาพนิ่งที่ค้างไว้กับเฟรมแรกที่ขึ้นต้องเป็นเฟรมเดียวกัน ทั้งตอนเล่นอยู่และตอนหยุด */
    @Test fun g9n_sameFrame() {
        lang("th"); wipe(); pref { putBoolean("hintVid", true); putBoolean("hintSet2", true) }; start(); val bad = ArrayList<String>()
        fun lum(b: Bitmap): Float { var n = 0L; var c = 0; for (x in 0 until b.width step max(1, b.width / 40)) for (y in 0 until b.height step max(1, b.height / 40)) { n += Color.green(b.getPixel(x, y)); c++ }; return n / c.toFloat() }
        loadAll(vid("clip.mp4"), pic("f2.jpg", 1000, 1400)); until(15000) { a.player?.ready == true }; on { a.player!!.loop = true }
        for (play in listOf(true, false)) for (w in listOf(700L, 1130L, 1590L, 2210L, 2870L)) { on { a.player!!.seek(300); a.player!!.play() }; SystemClock.sleep(w); if (!play) on { a.player!!.pause() }
            swipe(-W * .6f, H * .3f); assertNull(a.player); SystemClock.sleep(300); var s = 0f; ins.runOnMainSync { s = lum(a.view.pages[0].bmp!!) }
            var f = -1f; val t = SystemClock.uptimeMillis(); ins.runOnMainSync { a.view.go(-1) }; while (f < 0 && SystemClock.uptimeMillis() - t < 12000) { ins.runOnMainSync { val p = a.player; if (p?.ready == true) f = lum(p.tv.getBitmap(320, 180)!!) }; SystemClock.sleep(4) }
            android.util.Log.i("E2E", "เฟรม play=$play w=$w still=$s first=$f"); if (abs(s - f) > 2.4f) bad.add("play=$play w=$w ภาพนิ่ง $s เฟรมแรก $f"); SystemClock.sleep(700); assertEquals("เล่นต่อ $play", play, a.player!!.playing); if (!play) { val z = lum(a.player!!.tv.getBitmap(320, 180)!!); if (abs(s - z) > 2.4f) bad.add("หยุดอยู่แต่ภาพเลื่อน $s $z") } }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }
    /** หยุดในช่วง 200 มิลลิวินาทีสุดท้าย ยังไม่จบ: ปัดกลับหรือเปิดใหม่ต้องเห็นเฟรมเดิม · เล่นจนจบจริง: กลับมาเริ่มจากต้น */
    @Test fun g9o_lastFrame() {
        lang("th"); wipe(); pref { putBoolean("hintVid", true); putBoolean("hintSet2", true) }; start(); loadAll(vid("clip.mp4"), pic("f2.jpg", 1000, 1400)); until(15000) { a.player?.ready == true }
        on { a.player!!.apply { loop = false; pause(); seek(dur - 120) } }; until(15000) { a.player!!.settled }; SystemClock.sleep(600); var at = 0L; lateinit var frame: Bitmap
        ins.runOnMainSync { val p = a.player!!; at = p.pos; assertTrue("$at ${p.dur}", at in (p.dur - 200) until p.dur); frame = p.tv.getBitmap(320, 180)!! }
        fun check(n: String) { until(15000) { a.player?.let { it.ready && it.settled } == true }; SystemClock.sleep(400); ins.runOnMainSync { val p = a.player!!; assertFalse(n, p.going); assertEquals(n, at.toFloat(), p.pos.toFloat(), 45f); assertTrue("$n คนละเฟรม", frame.sameAs(p.tv.getBitmap(320, 180)!!)) } }
        swipe(-W * .6f, H * .3f); assertNull(a.player); on { a.view.go(-1) }; check("ปัดกลับ"); end(); start(); check("เปิดใหม่")
        on { a.player!!.loop = false; a.player!!.play() }; until(15000) { !a.player!!.playing }; swipe(-W * .6f, H * .3f); assertEquals("จบแล้วต้องเริ่มจากต้น", 0L, a.view.pages[0].clip!!.at)
    }
    /** แถบตั้งกับปุ่มลูกศรและโหมดอ่านหน้าจอ: ปรับได้ จำค่า และอ่านตัวเลขเดียวกับที่เห็น */
    @Test fun g9p_railKeys() {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager; val s0 = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC), 0)
        try {
            lang("th"); wipe(); pref { putBoolean("hintVid", true); putInt("vol", 100); putBoolean("mute", false) }; start(); film(vid("clip.mp4")); if (!a.vbar.isShown) tapAt(W / 2f, H * .5f); bar(true)
            fun act(v: View, k: Int, to: Float? = null) = on { v.performAccessibilityAction(k, to?.let { android.os.Bundle().apply { putFloat(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, it) } }) }
            val up = android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD; val dn = android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD; val set = android.R.id.accessibilityActionSetProgress
            for ((b, r, now) in listOf<Triple<View, MainActivity.Rail, () -> Int>>(Triple(a.volBtn, a.volBar) { a.volBar.progress }, Triple(a.sunBtn, a.lightPop.bar) { a.view.page!!.light + 100 })) { tap(b); assertTrue(r.isShown && r.stand)
                act(r, up); assertEquals(110, now()); act(r, up); assertEquals(120, now()); act(r, dn); assertEquals(110, now()); act(r, dn); assertEquals(100, now()); act(r, dn); assertEquals(90, now()); act(r, set, 150f); assertEquals(150, now())
                on { r.onKeyDown(android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent(0, android.view.KeyEvent.KEYCODE_DPAD_UP)) }; assertEquals(160, now()); ins.runOnMainSync { assertTrue("พูดคนละค่า ${r.value()}", r.value().contains(if (b === a.volBtn) "160" else "60")) }; tap(b) }
            end(); start(); until(15000) { a.player?.ready == true }; assertEquals("ไม่จำเสียง", 160, a.player!!.volume); assertEquals("ไม่จำความสว่าง", 60, a.view.page!!.light); pref { putInt("vol", 100) }
        } finally { am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, s0, 0) }
    }
    /** แถบเสียงคือเสียงมีเดียของมือถือ: 0..100 ปรับเสียงเครื่อง 101..200 เร่งเพิ่ม ปรับจากข้างนอกแถบตามทันที เปิดวิดีโอไม่แก้เสียงเครื่อง */
    @Test fun g9t_phoneVolume() {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager; val st = android.media.AudioManager.STREAM_MUSIC
        val lo = if (android.os.Build.VERSION.SDK_INT >= 28) am.getStreamMinVolume(st) else 0; val hi = am.getStreamMaxVolume(st); val s0 = am.getStreamVolume(st)
        fun pct(s: Int) = round((s - lo) * 100f / max(1, hi - lo)).toInt()
        try {
            lang("th"); wipe(); pref { putBoolean("hintVid", true); putBoolean("mute", false); putInt("vol", 30) }; start(); film(vid("clip.mp4")); if (!a.vbar.isShown) tapAt(W / 2f, H * .5f)
            tap(a.volBtn); assertTrue(a.volBox.isShown)
            // เลื่อนไป 50%: เสียงเครื่องอยู่ราวครึ่ง และ gain ในแอปเป็น 100
            on { a.volBar.progress = 50 }; val half = lo + round((hi - lo) * .5f).toInt()
            assertTrue("เสียงเครื่อง ${am.getStreamVolume(st)} != $half", abs(am.getStreamVolume(st) - half) <= 1); assertEquals(100, a.player!!.volume)
            // ปรับเสียงเครื่องจากข้างนอก: แถบและตัวเลขตามทันที
            val pick = (lo + max(1, (hi - lo) * 3 / 4)).coerceAtMost(hi).let { if (it == am.getStreamVolume(st)) (it - 1).coerceAtLeast(lo) else it }
            am.setStreamVolume(st, pick, 0); until(4000) { a.volBar.progress == pct(pick) }; assertEquals("${pct(pick)}%", a.volText.text.toString())
            // 150%: เสียงเครื่องสุด + เร่งในแอป 150
            on { a.volBar.progress = 150 }; assertEquals(hi, am.getStreamVolume(st)); assertEquals(150, a.player!!.volume); assertEquals("150%", a.volText.text.toString())
            // ลดเสียงเครื่องจากข้างนอก: จบการเร่งทันที
            val down = (hi - 2).coerceAtLeast(lo); am.setStreamVolume(st, down, 0)
            until(4000) { a.player!!.volume == 100 && a.volBar.progress == pct(down) }; assertEquals("${pct(down)}%", a.volText.text.toString())
            // เปิดวิดีโอใหม่ห้ามเปลี่ยนเสียงเครื่อง
            pref { putInt("vol", 25) }; film(vid("clip.mp4")); assertEquals(down, am.getStreamVolume(st)); assertEquals(100, a.player!!.volume)
            // ปิดเสียงอยู่แล้วกดปุ่มเพิ่มเสียงข้างเครื่อง: เปิดเสียงกลับมา
            tap(a.volBtn); tap(a.muteBtn); assertTrue(a.player!!.mute)
            ins.sendKeyDownUpSync(KeyEvent.KEYCODE_VOLUME_UP); until(4000) { !a.player!!.mute }
        } finally { am.setStreamVolume(st, s0, 0); pref { remove("vol"); putBoolean("mute", false) } }
    }
    /** ไอคอนลอยอยู่ได้แค่ 4 มุม ลากกลางจอจบที่มุม เมนูแถวเดียว แผงเล่นอยู่ล่างเสมอ ไอคอนไม่ขยับตอนสลับรูปกับวิดีโอ */
    @Test fun g9q_corners() {
        lang("th"); wipe(); pref { putBoolean("fabL", false); putFloat("fabY", 0f); putBoolean("hintVid", true); putBoolean("hintSet2", true) }; start()
        loadAll(pic("c1.jpg", 1000, 1400), vid("clip.mp4")); val d = a.resources.displayMetrics.density; val corners = HashSet<Rect>()
        for ((lx, ly) in listOf(W * .1f to H * .1f, W * .9f to H * .1f, W * .1f to H * .9f, W * .9f to H * .9f)) {
            dragIcon(lx, ly); val f0 = box(a.barBtn); corners += f0; bar(true); column()
            swipe(-W * .6f, H * .3f); until(15000) { a.player?.ready == true }; SystemClock.sleep(300)
            assertEquals("ไอคอนขยับตอนสลับวิดีโอ", f0, box(a.barBtn)); assertTrue("แผงเล่นต้องอยู่ล่าง", box(a.vbar).bottom > H - 40 * d); column(); videoTidy()
            swipe(W * .6f, H * .3f); assertEquals("ไอคอนขยับตอนสลับรูป", f0, box(a.barBtn)); bar(false)
        }
        assertEquals("ต้องได้ครบ 4 มุม", 4, corners.size)
        dragIcon(W * .45f, H * .45f); assertTrue("ลากกลางจอต้องจบที่มุม", box(a.barBtn) in corners)
        dragIcon(W * .55f, H * .55f); assertTrue("ลากกลางจอต้องจบที่มุม", box(a.barBtn) in corners)
        pref { putBoolean("fabL", false); putFloat("fabY", 0f) }
    }
    /** กดค้างทุกปุ่มในเมนูทั้ง 4 มุม: ป้ายชื่ออยู่ข้างปุ่ม กลางตรงปุ่มใน 6dp ไม่ทับปุ่ม อยู่ในจอ และไม่ลั่นกดปุ่ม */
    @Test fun g9r_labels() {
        lang("th"); wipe(); pref { putBoolean("hintVid", true); putBoolean("hintSet2", true) }; start()
        val d = a.resources.displayMetrics.density; val scr = Rect(0, 0, W, H)
        for ((left, y) in listOf(false to 0f, true to 0f, false to 1f, true to 1f)) {
            pref { putBoolean("fabL", left); putFloat("fabY", y) }; end(); start(); load(pic("lb.jpg", 1000, 1400)); bar(true)
            val all = listOf<View>(a.openBtn, a.outBtn, a.fitBtn, a.flipBtn, a.sunBtn, a.lockBtn, a.bgBtn, a.bulbBtn, a.infoBtn, a.barBtn)
            for (b in listOf<View>(a.openBtn, a.outBtn, a.fitBtn, a.flipBtn, a.lockBtn, a.bgBtn, a.bulbBtn, a.infoBtn)) {
                if (!b.isEnabled) continue   // ปุ่มจางกดไม่ได้
                val r = box(b); val t = SystemClock.uptimeMillis()
                touch(MotionEvent.ACTION_DOWN, t, r.exactCenterX(), r.exactCenterY()); SystemClock.sleep(800)
                assertTrue("ป้ายไม่ขึ้น ${nameOf(b)}", a.tip.isShown); val tr = box(a.tip); val br = box(a.bar)
                assertTrue("ป้ายตกจอ $tr", scr.contains(tr))
                assertTrue("ป้ายไม่อยู่ข้างเมนู $tr $br", if (left) tr.left >= br.right else tr.right <= br.left)
                assertTrue("กลางป้ายไม่ตรงปุ่ม $tr $r", abs(tr.exactCenterY() - r.exactCenterY()) <= 6 * d)
                for (o in all) assertFalse("ป้ายทับปุ่ม $tr ${box(o)}", Rect.intersects(tr, box(o)))
                touch(MotionEvent.ACTION_UP, t, r.exactCenterX(), r.exactCenterY()); SystemClock.sleep(200)
                assertFalse("กดค้างห้ามเปิดตั้งค่า", a.sheet.isShown); assertFalse("กดค้างห้ามล็อก", a.view.locked)
            }
        }
        pref { putBoolean("fabL", false); putFloat("fabY", 0f) }
    }
    /** หยุดแล้วเลื่อนเวลาไป 5 จุดเศษๆ แล้วปัดไปรูปและกลับ 5 รอบต่อจุด ภาพต้องเป็นเฟรมเดิมทุกครั้ง */
    @Test fun g9s_sameAfterSeek() {
        lang("th"); wipe(); pref { putBoolean("hintVid", true); putBoolean("hintSet2", true) }; start()
        for (n in listOf("clip.mp4", "phone.mp4")) {
            loadAll(vid(n), pic("s.jpg", 1000, 1400)); until(15000) { a.player?.ready == true }; on { a.player!!.pause() }
            for (ms in listOf(731L, 1237L, 1893L, 2519L, 3411L)) {
                on { a.player!!.seek(ms) }; until(15000) { a.player!!.settled }; SystemClock.sleep(300)
                lateinit var b0: Bitmap; ins.runOnMainSync { b0 = a.player!!.tv.getBitmap(320, 180)!! }
                for (k in 1..5) {
                    swipe(-W * .6f, H * .3f); assertNull(a.player); SystemClock.sleep(200)
                    swipe(W * .6f, H * .3f); until(15000) { a.player?.let { it.ready && it.settled } == true }; SystemClock.sleep(300)
                    lateinit var b1: Bitmap; ins.runOnMainSync { b1 = a.player!!.tv.getBitmap(320, 180)!! }
                    assertTrue("$n ms=$ms รอบ $k คนละเฟรม", b0.sameAs(b1))
                }
            }
        }
    }
    /** ข้อที่เจอจากการตรวจโค้ดทั้งแอป v2.30 */
    @Test fun g9j_review() {
        lang("th"); wipe(); pref { putBoolean("hintVid", true); putBoolean("hintSet2", true) }; start(); film(vid("clip.mp4")); if (!a.vbar.isShown) tapAt(W / 2f, H * .5f)
        // ข้อความแนะนำต้องหลบเมื่อเปิดกล่องเสียงหรือความสว่าง
        bar(true); for ((b, x) in listOf(a.volBtn to a.volBox, a.sunBtn to a.lightPop)) { on { a.loopBtn.performClick() }; assertTrue(a.noteShown); tap(b); assertTrue(x.isShown); assertFalse("ข้อความบังกล่อง", a.noteShown); tap(b) }
        // หมุนจอทั้งที่กล่องเปิดอยู่: กล่องต้องตามแผงเล่นไป อยู่ในจอ ไม่ทับแผง
        try { tap(a.volBtn); assertTrue(a.volBox.isShown); ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_90); SystemClock.sleep(2500); shot("ft_q0_turn")
            if (a.volBox.isShown) { val r = box(a.volBox); assertTrue("ตกจอ $r", Rect(0, 0, a.view.width, a.view.height).contains(r)); assertFalse("ทับแผง $r", Rect.intersects(r, box(a.vbar))) } }
        finally { ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); SystemClock.sleep(2500) }
        // พับแอปตอนวิดีโอกำลังเปิด: ห้ามเล่นเสียงออกมาเอง
        val was = a.player; ins.runOnMainSync { ins.callActivityOnPause(a); a.open(vid("clip.mp4")) }
        try { until(25000) { a.player !== was && a.player?.ready == true }; SystemClock.sleep(1200); assertFalse("เล่นทั้งที่พับอยู่", a.player!!.playing) } finally { ins.runOnMainSync { ins.callActivityOnResume(a) } }
        // เปลี่ยนชุดกลางจังหวะปัด: ท่าของชุดเก่าห้ามถูกจดทับ
        loadAll(pic("r1.jpg", 1000, 1400), pic("r2.jpg", 1000, 1400)); ins.runOnMainSync { var hit = 0; val v = a.view; val f = v.onPage; v.onPage = { hit++ }; v.go(1); v.setPages(v.pages, 0); v.onPage = f; assertEquals(0, hit); assertEquals(0, v.at); assertEquals(0f, v.slide, 0f) }
    }
    /** วัดความสว่างบนจอตั้งแต่ปัดกลับมาที่วิดีโอ และเวลาตั้งแต่สั่งเปิดจนเห็นรูป */
    @Test fun g9k_switch() {
        val out = StringBuilder(); fun lum(): Int { val b = ua.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false); return Color.green(b.getPixel(W / 2, H / 2)) }
        fun watch(tag: String, ms: Long = 3500): List<Int> { val t0 = SystemClock.uptimeMillis(); val l = ArrayList<Int>(); out.append(tag); while (SystemClock.uptimeMillis() - t0 < ms) { val t = SystemClock.uptimeMillis() - t0; val moving = a.view.slide != 0f; val v = lum(); if (!moving) l += v;   /* ภาพที่กำลังเลื่อนผ่านมีแถบดำของคลิปเอง ไม่นับ */ out.append(" $t:$v/${if (a.player?.ready == true) "V" else "-"}") }; out.append("\n"); return l }
        fun steady(l: List<Int>, want: Int, tag: String) = assertTrue("แสงกระโดด $tag want $want $l", l.all { abs(it - 32) <= 3 || abs(it - want) <= 3 } && abs(l.last() - want) <= 3)
        lang("th"); wipe(); pref { putBoolean("hintVid", true); putBoolean("hintSet2", true); putBoolean("hint13", true) }; start()
        loadAll(solid("k1.png", 0xFF202020.toInt()), vid("clip.mp4"), solid("k2.png", 0xFF202020.toInt())); ins.runOnMainSync { a.view.go(1) }; until(15000) { a.player?.ready == true }; on { a.player!!.pause(); a.player!!.seek(3000) }; SystemClock.sleep(2500)
        for ((v, want) in listOf(0 to 91, 60 to 157, 100 to 187, -50 to 55)) { ins.runOnMainSync { a.view.setLight(v) }
            // ค่าที่ต้องเห็นคำนวณไว้แล้ว ไม่อ่านจากจอที่อาจยังวาดไม่เสร็จ · จดเวลาที่จอใช้เปลี่ยน
            val s0 = SystemClock.uptimeMillis(); while (abs(lum() - want) > 3 && SystemClock.uptimeMillis() - s0 < 5000) SystemClock.sleep(30); out.append("set $v ${SystemClock.uptimeMillis() - s0} ms\n"); android.util.Log.i("FT_SHARP", "set light $v took ${SystemClock.uptimeMillis() - s0} ms"); assertEquals("ตั้งความสว่าง $v แล้วจอไม่ตรงค่า", want.toFloat(), lum().toFloat(), 3f)
            for (d in listOf(-1, 1)) { ins.runOnMainSync { a.view.go(d) }; SystemClock.sleep(1800); ins.runOnMainSync { a.view.go(-d) }; steady(watch("light $v from $d want $want"), want, "$v $d") }
            ins.runOnMainSync { a.view.go(1) }; SystemClock.sleep(700); ins.runOnMainSync { a.view.go(-1) }; steady(watch("light $v quick want $want"), want, "$v quick") }
        for ((w, h) in listOf(1000 to 1400, 3000 to 4000, 6000 to 8000)) for (k in 1..3) { val u = pic("sp$w$k.jpg", w, h); val old = a.view.bitmap; val t0 = SystemClock.uptimeMillis(); ins.runOnMainSync { a.open(u) }; while (a.view.bitmap === old && SystemClock.uptimeMillis() - t0 < 20000) SystemClock.sleep(5); out.append("open ${w}x$h ${SystemClock.uptimeMillis() - t0} ms\n"); SystemClock.sleep(600) }
        File(File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }, "switch.txt").writeText("$out"); wipe()
    }
    @Test fun g9f_looks() {
        fun sh(c: String) { ua.executeShellCommand(c).close(); SystemClock.sleep(2500) }
        try { for ((z, den) in listOf("1.0" to 0, "1.15" to 480, "1.3" to 540)) { end(); sh("settings put system font_scale $z"); if (den > 0) sh("wm density $den"); val tag = "${z}_$den"
            lang("th"); wipe(); pref { putBoolean("hintSet2", true); putInt("awMode", 1) }; start(); SystemClock.sleep(500); shot("ft_w1_home_th_$tag"); choose(1); SystemClock.sleep(300); shot("ft_w2_home_en_$tag"); choose(0); ins.runOnMainSync { a.lookRow.performClick() }; SystemClock.sleep(400); shot("ft_w3_home_dark_$tag"); ins.runOnMainSync { a.lookRow.performClick() }; SystemClock.sleep(300)
            ins.runOnMainSync { a.openSheet() }; SystemClock.sleep(500); check(a.sheet); shot("ft_w4_set_th_$tag"); val lb = box(a.langSet); assertTrue("ช่องภาษาต้องอยู่แถวเดียวกับชื่อ $tag", lb.top < box(a.langBtn).bottom && lb.left > box(a.langBtn).left + 100); choose(1); SystemClock.sleep(300); assertEquals("ช่องภาษาขยับ", lb, box(a.langSet)); check(a.sheet); shot("ft_w5_set_en_$tag"); choose(0); SystemClock.sleep(300); tap(a.lookRow); SystemClock.sleep(400); shot("ft_w6_set_dark_$tag"); tap(a.lookRow); SystemClock.sleep(300); ins.runOnMainSync { a.closeSheet() }
            for (g in listOf("th", "en")) { lang(g); end(); start(); load(pic("n.jpg", 900, 1200)); bar(true); tap(a.bulbBtn); SystemClock.sleep(300); check(a.awakePop); assertEquals("ช่องต้องเรียงตามเมนู $tag", a.tall, a.awakePop.stacked); beside(a.bulbBtn, a.awakePop); shot("ft_w7_pop_${g}_$tag"); tap(a.bulbBtn) } } }
        finally { end(); sh("settings put system font_scale 1.0"); sh("wm density reset"); lang("th") }
    }

    /** เปลี่ยนขนาดตัวหนังสือในมือถือระหว่างเปิดแอปค้าง: ตัวหนังสือในแอปเปลี่ยนตาม ไฟล์และท่าเดิมยังอยู่ · เลือกเฉพาะแอปนี้ หน้าแรกจอก็ต้องไม่ดับ */
    @Test fun g9d_liveTextSize() {
        fun sh(c: String) { ua.executeShellCommand(c).close(); SystemClock.sleep(3500) }
        fun renew() { val old = a; until { live().any { it !== old && it.hasWindowFocus() } }; a = live().first { it !== old }; SystemClock.sleep(1200); W = a.view.width; H = a.view.height }
        lang("th"); wipe(); pref { putInt("awMode", 1);  }; start(); assertTrue(a.bigBtn.isShown); assertTrue("หน้าแรกจอต้องไม่ดับ", a.view.keepScreenOn); awake(0); assertFalse(a.view.keepScreenOn); awake(1)
        val z = a.bigBtn.textSize
        try { sh("settings put system font_scale 1.3"); renew(); assertTrue("$z ${a.bigBtn.textSize}", a.bigBtn.textSize > z * 1.15f); check(a.window.decorView); shot("ft_8p_first_after_big")
            load(art("art.png")); twist(25f, 1.2f); val r = a.view.pose.rot; assertTrue(kotlin.math.abs(r) > 10f)
            sh("wm density 540"); renew(); assertEquals(1, a.view.pages.size); assertEquals(r, a.view.pose.rot, .1f); bar(true); noOverlap(); shot("ft_8p_photo_after_density"); ins.runOnMainSync { a.openSheet() }; SystemClock.sleep(400); check(a.sheet); shot("ft_8p_set_after_density")
        } finally { end(); sh("wm density reset"); sh("settings put system font_scale 1.0") }
    }

    /** สีพื้นจริงบนจอตรงมุมในของแถว */
    private fun shotNow(r: Rect): Int { val b = ua.takeScreenshot(); return b.copy(Bitmap.Config.ARGB_8888, false).getPixel(r.centerX(), r.top + 8) }

    /** ข้อความในแถวอัปเดต: ได้ขนาดเต็มทุกสถานะ ไม่ถูกย่อ ไม่ถูกตัด แถวสูงเท่าเดิมทุกสถานะ ทั้งจอแคบและตัวหนังสือใหญ่ */
    @Test fun g9b_updateTextSize() {
        fun sh(c: String) { ua.executeShellCommand(c).close(); SystemClock.sleep(2500) }
        fun set(n: String, v: Any) = Updater::class.java.getDeclaredField(n).apply { isAccessible = true }.set(null, v)
        try { for ((z, den) in listOf("1.0" to 0, "1.3" to 0, "2.0" to 0, "1.0" to 540, "1.3" to 540, "2.0" to 540)) {
            end(); sh("settings put system font_scale $z"); sh(if (den > 0) "wm density $den" else "wm density reset")
            for ((l, look) in listOf("th" to "dark", "en" to "light")) { lang(l, look); start(); ins.runOnMainSync { a.openSheet() }; until { a.updBtn.height > 0 }; ins.runOnMainSync { a.scroll.scrollTo(0, 9999) }; SystemClock.sleep(300); var h = 0; val d = a.resources.displayMetrics.density
                for (st in Updater.S.values()) { ins.runOnMainSync { set("newer", if (st == Updater.S.IDLE || st == Updater.S.ASKING || st == Updater.S.LATEST || st == Updater.S.OFFLINE) "" else "10.10"); set("state", st); set("pct", 100); Updater.onChange() }; SystemClock.sleep(300)
                    ins.runOnMainSync { val r = a.updBtn; if (h == 0) h = r.height; val at = "$z $den $l $st ${r.value.text}"
                        assertEquals("แถวขยับ $at", h, r.height); assertTrue("เล็กไป $at ${r.value.textSize} ${a.full(16f)}", r.value.textSize >= a.full(16f) - 1); assertTrue("ชื่อเล็กไป $at ${r.label.textSize}", r.label.textSize >= a.full(16f) - 1)
                        for (t in listOf(r.label, r.value)) { assertEquals(at, 1, t.lineCount); assertEquals("ตัด $at", 0, t.layout.getEllipsisCount(0)); assertTrue("ล้น $at", t.layout.getLineWidth(0) <= t.width && t.layout.height <= t.height) }
                        if (z == "1.0" && den == 0) { assertFalse("จอปกติต้องบรรทัดเดียว", r.tall); assertEquals(52 * d, r.height.toFloat(), 1.5f) } }
                    if ((z != "1.3" || den > 0) && st in listOf(Updater.S.NEWER, Updater.S.LOADING, Updater.S.IDLE)) shot("ft_8m_${z}_${den}_${l}_$st") }
                ins.runOnMainSync { set("state", Updater.S.IDLE); set("newer", ""); set("pct", 0) }; check(a.sheet); end() } }
        } finally { set("state", Updater.S.IDLE); set("newer", ""); set("pct", 0); end(); sh("settings put system font_scale 1.0"); sh("wm density reset"); lang("th") }
    }

    /** อัปเดตจากรุ่นเก่า: รูปและท่าที่ค้างไว้ต้องยังอยู่ */
    @Test fun g5_upgrade() {
        wipe(); File(pic("old.jpg", 1000, 800).path!!).copyTo(File(ctx.filesDir, "photo")); pref { putString("pose", "0.1,0.05,0.8,33.0") }
        start(); until { a.view.bitmap != null }; assertEquals(33f, a.view.pose.rot, .01f); assertFalse(File(ctx.filesDir, "photo").exists())
    }

    @Test fun h_landscape() {
        lang("th"); start(); load(pic("l.jpg", 3000, 2000)); twist(30f, 1f); val r = a.view.pose.rot
        ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_90); SystemClock.sleep(2500)
        assertTrue(a.view.width > a.view.height); assertEquals(r, a.view.pose.rot, 0f); shot("ft_16_landscape")
        bar(true); shot("ft_16b_landscape_bar"); noOverlap(); tap(a.infoBtn); shot("ft_17_landscape_settings"); ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); SystemClock.sleep(2000)
    }

    private fun node(what: (AccessibilityNodeInfo) -> Boolean): Rect? {
        fun f(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? { n ?: return null; if (what(n)) return n
            for (k in 0 until n.childCount) f(n.getChild(k))?.let { return it }; return null }
        for (k in 1..15) { f(ua.rootInActiveWindow)?.let { val r = Rect(); it.getBoundsInScreen(r); return r }; SystemClock.sleep(700) }
        return null
    }
    private fun press(vararg t: String) { val r = node { n -> t.any { it.equals("${n.text ?: ""}", true) } }; if (r == null) shot("ft_zz_missing"); assertNotNull(t.toList().toString(), r); tapAt(r!!.exactCenterX(), r.exactCenterY()); SystemClock.sleep(1200) }

    /** ครั้งแรก: กดปุ่ม → มือถือถามสิทธิ์ → อนุญาต → ตารางรูป → แตะรูปทีเดียว → เปิดเลย */
    @Test fun i_oneTapOpens() {
        wipe(); lang("th"); start(); tap(a.bigBtn); SystemClock.sleep(1500); shot("ft_18_permission")
        press("Allow all"); until { a.pickPage.isShown && a.gallery.size >= 49 }; assertTrue(a.noteText().contains("กดค้างแล้วลาก")); SystemClock.sleep(2500); shot("ft_19_gallery")
        for (row in listOf(a.tabs, listOf(a.otherBtn, a.pickClose))) assertEquals("คำในแถวเดียวกันสูงไม่เท่ากัน", 1, row.map { (it as MainActivity.Mid).down() }.toSet().size)
        tap(cells()[1]); until(15000) { a.view.bitmap != null }; assertFalse(a.pickPage.isShown); shot("ft_19b_opened")
        // เลื่อนลง ปิด เปิดใหม่ = อยู่ที่เดิม
        bar(true); tap(a.openBtn); until { a.pickPage.isShown }; ins.runOnMainSync { a.gallery.grid.setSelection(30) }; SystemClock.sleep(1500)
        val at = a.gallery.grid.firstVisiblePosition; assertTrue(at > 0); shot("ft_19c_scrolled")
        ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); SystemClock.sleep(400); assertFalse(a.pickPage.isShown); assertFalse(a.isFinishing)
        bar(true); tap(a.openBtn); SystemClock.sleep(1200); assertEquals(at, a.gallery.grid.firstVisiblePosition)
        // มีรูปใหม่เข้าเครื่องระหว่างดู: รูปที่เห็นอยู่บนสุดยังเป็นรูปเดิม
        val seen = cells().first { it.top >= 0 }.tag; val cnt = a.gallery.size
        val nu = ctx.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply { put("_display_name", "new1.jpg"); put("mime_type", "image/jpeg"); put("relative_path", "Pictures/") })!!
        ctx.contentResolver.openOutputStream(nu)!!.use { o -> File(pic("new1.jpg", 300, 300).path!!).inputStream().use { it.copyTo(o) } }
        ins.runOnMainSync { a.gallery.reload() }; until { a.gallery.size == cnt + 1 }; SystemClock.sleep(700); assertTrue("รูปที่ดูอยู่หายไปจากแถวบน", cells().take(2 * a.gallery.grid.cols).any { it.tag == seen })   // ยังอยู่แถวบนสุดที่เห็น
        ctx.contentResolver.delete(nu, null, null); ins.runOnMainSync { a.gallery.reload() }; until { a.gallery.size == cnt }
        // เลือกอัลบั้ม Camera (รูปกว้าง 192)
        tap(a.tabs[2]); SystemClock.sleep(1500); assertTrue(a.gallery.inAlbums); assertTrue(a.gallery.albumGrid.isShown); assertFalse(a.gallery.grid.isShown); check(a.pickPage); shot("ft_19c2_albums"); albumsTidy()
        fun album(n: String) = albumCells().flatten().first { "${it.contentDescription}".startsWith(n) }
        tap(album("Camera")); until { a.gallery.size == 4 }; SystemClock.sleep(800); assertTrue(a.backBtn.isShown); check(a.pickPage); shot("ft_19d_album")
        // ติ๊กข้ามอัลบั้ม: ออกไปอัลบั้มอื่นแล้วที่ติ๊กไว้ยังอยู่ · ย้อนกลับทีละชั้น
        tap(cells()[1].tick); tap(a.backBtn); SystemClock.sleep(500); assertTrue(a.gallery.inAlbums); tap(album("Pictures")); SystemClock.sleep(800); tap(cells()[0].tick); assertEquals(2, a.gallery.picked.size); shot("ft_19d2_across")
        ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); SystemClock.sleep(400); assertTrue(a.pickPage.isShown); assertTrue(a.gallery.inAlbums); tap(a.otherBtn); assertTrue(a.gallery.picked.isEmpty()); tap(album("Camera")); until { a.gallery.size == 4 }; SystemClock.sleep(500)
        // ปิดแล้วเปิดใหม่ กลับมาอัลบั้มเดิม
        end(); start(); bar(true); tap(a.openBtn); until { a.pickPage.isShown && a.gallery.size == 4 }; SystemClock.sleep(600); assertEquals("Camera", a.gallery.album!!.name)
        tap(cells()[0]); until(15000) { a.view.bitmap?.width == 192 }
        // ติ๊ก 1 2 3 → เอาออก → เลขเรียงใหม่ → เผลอแตะรูปแล้วที่ติ๊กยังอยู่ → เปิดชุด
        // ในคลังมีไฟล์ตัวอย่างที่มือถืออ่านไม่ได้หนึ่งไฟล์ ลำดับของมันเปลี่ยนไปทุกครั้ง: นับเฉพาะรูปที่อ่านได้
        fun cell(i: Int) = cells().filter { it.img.scaleType == android.widget.ImageView.ScaleType.CENTER_CROP }[i]
        bar(true); tap(a.openBtn); SystemClock.sleep(1000); tap(a.tabs[0]); SystemClock.sleep(1200); val n0 = box(a.pickClose); tap(cell(4).tick); tap(cell(1).tick); tap(cell(8).tick); assertTrue(a.pickPage.isShown)
        assertEquals(listOf(1, 2, 3), listOf(4, 1, 8).map { cell(it).tick.n }); assertEquals(n0, box(a.pickClose)); check(a.pickPage); shot("ft_50_ticked"); tap(cell(4).tick); assertEquals(listOf(0, 1, 2), listOf(4, 1, 8).map { cell(it).tick.n }); tap(cell(4).tick)
        tap(cell(6).img); until(15000) { !a.pickPage.isShown && a.view.pages.size == 1 }; SystemClock.sleep(900); bar(true); tap(a.openBtn); SystemClock.sleep(1200); assertEquals(3, a.gallery.picked.size); assertEquals(3, cell(4).tick.n)
        tap(a.pickClose); until(15000) { a.view.pages.size == 3 && a.view.bitmap != null }; assertTrue(a.gallery.picked.isEmpty()); shot("ft_51_set_from_ticks"); swipe(-W * .6f); twist(25f, 1f); assertEquals(1, a.view.at)
        load(pic("other.jpg", 640, 480)); SystemClock.sleep(500)
        // เปิดล่าสุด: ชุดเดิมกลับมาครบ อยู่รูปเดิม ท่าเดิม
        bar(true); tap(a.openBtn); SystemClock.sleep(1200); tap(a.tabs[1]); SystemClock.sleep(1500); assertTrue(a.gallery.inRecent); shot("ft_52_recent"); assertTrue(a.gallery.size >= 3)
        tap(albumCells().flatten()[1].img); until(15000) { a.view.pages.size == 3 && a.view.bitmap != null }; assertEquals(1, a.view.at); assertEquals(25f, a.view.pose.rot, .8f)
        bar(true); tap(a.openBtn); SystemClock.sleep(1200); assertTrue(a.gallery.inRecent); val had = a.gallery.size; val r0 = box(a.otherBtn); val r1 = box(a.pickClose); val g0 = box(a.gallery.albumGrid); assertEquals("ล้างประวัติ", a.otherBtn.text.toString()); tap(a.otherBtn); until { a.gallery.size == 1 }; assertTrue(a.undoBox.isShown); shot("ft_53_cleared")
        assertEquals("ปุ่มล่างขยับ", listOf(r0, r1, g0), listOf(box(a.otherBtn), box(a.pickClose), box(a.gallery.albumGrid))); assertFalse(Rect.intersects(box(a.undoBox), r0)); tap(a.undoBtn); until { a.gallery.size == had }; assertFalse(a.undoBox.isShown); assertEquals(had, a.sets.all().size)
        tap(a.otherBtn); until { a.gallery.size == 1 }; SystemClock.sleep(9000); assertFalse(a.undoBox.isShown); assertEquals("ต้องลบจริงหลังหมดเวลา", 1, File(ctx.filesDir, "sets").list()!!.count { !it.startsWith("tmp") }); ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); SystemClock.sleep(400); assertEquals(3, a.view.pages.size)
        // เกิน 12 รูป: บอกและไม่รับเพิ่ม
        bar(true); tap(a.openBtn); SystemClock.sleep(1000); tap(a.tabs[0]); SystemClock.sleep(1000); ins.runOnMainSync { for (k in 0 until 14) cell(k).tick.performClick() }; assertEquals(12, a.gallery.picked.size); shot("ft_54_full"); tap(a.pickClose); until(30000) { a.view.pages.size == 12 && a.view.bitmap != null }
        for (k in 1..11) swipe(-W * .6f); assertEquals(11, a.view.at); until { a.view.bitmap != null }; assertTrue(a.view.pages.count { it.bmp != null } <= 3)
        lang("en", "dark"); end(); start(); bar(true); tap(a.openBtn); SystemClock.sleep(2000); shot("ft_19e_gallery_en_dark")
    }

    /** ช่องรูปที่เห็นอยู่ ไม่นับหัวข้อวันและช่องว่าง */
    private fun cells() = (0 until a.gallery.grid.childCount).mapNotNull { a.gallery.grid.getChildAt(it) as? Gallery.Cell }
    private fun albumCells() = (0 until a.gallery.albumGrid.childCount).map { r -> (a.gallery.albumGrid.getChildAt(r) as ViewGroup).let { g -> (0 until g.childCount).map { g.getChildAt(it) as Gallery.AlbumCell }.filter { it.visibility == View.VISIBLE } } }
    /** รูปปกในแถวเดียวกันต้องระดับเดียวกัน ขนาดเท่ากัน ไม่ถูกตัด ไม่ว่าง และแถวไม่ทับกัน */
    private fun albumsTidy() { until(10000) { albumCells().flatten().all { it.img.drawable != null } }
        ins.runOnMainSync { val rows = albumCells(); assertTrue(rows.size >= 2); var end = 0
            for (r in rows) { val b = r.map { box(it.img) }; assertTrue("ปกเหลื่อม $b", b.map { it.top }.distinct().size == 1 && b.map { it.height() }.distinct().size == 1 && b.maxOf { it.width() } - b.minOf { it.width() } <= 1)
                assertTrue("แถวทับ", b[0].top >= end); assertEquals("จำนวนไม่อยู่แนวเดียวกัน", 1, r.map { box(it.num).top }.distinct().size); assertTrue(r.all { it.name.lineCount == 1 }); r.forEach { c -> assertTrue(c.name.bottom <= c.num.top && c.num.bottom <= c.height); end = max(end, box(c).bottom) } } } }

    /** หมุนจอกลับแนวตั้งขณะที่แอปยังเปิดอยู่ แล้วรอจนกลับจริง (ปิดแอปก่อนแล้วค่อยหมุน จอค้างแนวนอนไปถึงข้อถัดไป) */
    private fun upright() { for (k in 1..5) { ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); SystemClock.sleep(2000); if (!::a.isInitialized || a.view.height > a.view.width) return } }
    /** แกลเลอรีแบ่งวัน กางหุบสองนิ้ว แถบเลื่อนเร็ว และแตะรูปแล้วห้ามเห็นหน้าแรกคั่น */
    @Test fun i_x_days() {
        lang("th"); wipe(); pref { putInt("tab", 0); remove("album"); putInt("zoom", 1); putBoolean("hintPick", true); putBoolean("hintZoom", true); putBoolean("hint13", true); putBoolean("hintVid", true) }; start(); upright(); assertTrue("จอต้องเป็นแนวตั้งก่อนเริ่ม", a.view.height > a.view.width); val g = a.gallery; val now = java.time.LocalDate.now().toEpochDay().toInt()
        g.probe = { i, _ -> now - (if (i < 5) 0 else if (i < 7) 1 else (i - 7) / 4 * 9 + 3) }; tap(a.bigBtn); until { a.pickPage.isShown && g.size >= 49 }; SystemClock.sleep(2500); val d = a.resources.displayMetrics.density
        assertEquals(listOf("วันนี้", "เมื่อวาน"), g.titles().take(2)); assertEquals(3, g.grid.cols); shot("ft_r0_days"); val c = cells(); assertEquals(g.at(0)!!.id, c[0].tag); assertTrue("วันใหม่ต้องขึ้นแถวใหม่", c[5].left == c[0].left && c[5].top - c[4].bottom > 35 * d); assertEquals(c[0].width, c[5].width)
        // หมุนจอทั้งที่หน้าเลือกไฟล์เปิดอยู่: จำนวนช่องปรับตามความกว้าง หมุนกลับแล้วต้องเหมือนเดิม
        try { ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_90); until { a.view.width > a.view.height }; SystemClock.sleep(2000); assertTrue("แนวนอนต้องได้หลายช่องขึ้น ${g.grid.cols}", g.grid.cols >= 6); shot("ft_r8_land") } finally { upright() }
        SystemClock.sleep(1500); assertEquals(3, g.grid.cols); assertEquals(g.at(0)!!.id, cells()[0].tag); assertTrue(a.pickPage.isShown)
        fun touch(act: Int, t: Long, l: List<FloatArray>) = send(act, t, l)
        val gb = box(g.grid)
        fun squeeze(r0: Float, r1: Float, name: String? = null) { val x = gb.exactCenterX(); val y = gb.exactCenterY(); val t = SystemClock.uptimeMillis(); fun p(r: Float) = listOf(floatArrayOf(x - r, y), floatArrayOf(x + r, y))
            touch(MotionEvent.ACTION_DOWN, t, p(r0).take(1)); touch(MotionEvent.ACTION_POINTER_DOWN or (1 shl 8), t, p(r0)); for (k in 1..12) { SystemClock.sleep(16); touch(MotionEvent.ACTION_MOVE, t, p(r0 + (r1 - r0) * k / 12)) }
            if (name != null) shot(name); touch(MotionEvent.ACTION_POINTER_UP or (1 shl 8), t, p(r1)); touch(MotionEvent.ACTION_UP, t, p(r1).take(1)); SystemClock.sleep(700); ins.waitForIdleSync() }
        fun mid(): Any? { val y = gb.height() / 2; val x = gb.width() / 2; return cells().minByOrNull { abs((it.top + it.bottom) / 2 - y) + abs((it.left + it.right) / 2 - x) }?.tag }
        // เลื่อนไปกลางๆ แล้วกางและหุบ: ขนาดเปลี่ยน รูปใต้นิ้วยังอยู่แถวเดิม ไม่เผลอเปิดหรือติ๊ก
        ins.runOnMainSync { g.grid.go(g.grid.cols * 400) }; SystemClock.sleep(600); val m0 = mid(); squeeze(W * .12f, W * .18f); assertEquals("กางแล้วต้องใหญ่ขึ้น", 0, g.zoom); assertEquals(2, g.grid.cols); assertTrue("รูปใต้นิ้วหาย", cells().any { it.tag == m0 && it.bottom > 0 && it.top < gb.height() }); shot("ft_r1_big")
        squeeze(W * .3f, W * .2f); assertEquals(1, g.zoom); squeeze(W * .3f, W * .2f); assertEquals("หุบแล้วต้องเล็กลง", 2, g.zoom); assertEquals(5, g.grid.cols); SystemClock.sleep(1200); shot("ft_r2_small"); assertTrue("${g.titles()}", g.titles().all { it.matches(Regex(".*\\. 20\\d\\d")) }); assertTrue(a.pickPage.isShown); assertTrue(g.picked.isEmpty()); check(a.pickPage)
        squeeze(W * .12f, W * .18f); assertEquals(1, g.zoom)
        // แถบเลื่อนเร็ว: ลากสุดล่างสุดบน มีป้ายเดือน · แตะเฉยๆ ไม่เลื่อน
        ins.runOnMainSync { g.grid.go(0) }; SystemClock.sleep(500); assertEquals(0, g.grid.offset); val x = gb.right - 8 * d; val y0 = gb.top + g.grid.railTop + 28 * d; val t = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, t, listOf(floatArrayOf(x, y0))); val y1 = gb.bottom - 20 * d
        for (k in 1..30) { SystemClock.sleep(16); touch(MotionEvent.ACTION_MOVE, t, listOf(floatArrayOf(x - 30 * d, y0 + (y1 - y0) * .6f * k / 30))); if (k == 30) { SystemClock.sleep(300); assertTrue(g.grid.sliding); shot("ft_r3_slide") } }; val far = g.grid.offset; assertTrue("$far", far > gb.height())
        for (k in 1..12) { SystemClock.sleep(16); touch(MotionEvent.ACTION_MOVE, t, listOf(floatArrayOf(x - 30 * d, y0 + (y1 - y0) * (.6f + .5f * k / 12)))) }; SystemClock.sleep(300); touch(MotionEvent.ACTION_UP, t, listOf(floatArrayOf(x - 30 * d, y1))); SystemClock.sleep(900)
        assertEquals("ลากสุดแล้วต้องเห็นรูปสุดท้าย", g.at(g.size - 1)!!.id, cells().last().tag); assertFalse(g.grid.sliding); shot("ft_r4_end")
        // กดค้างแล้วลากข้ามหัวข้อวัน: ได้เฉพาะไฟล์ ไม่สะดุดที่หัวข้อ
        ins.runOnMainSync { g.grid.go(0) }; SystemClock.sleep(600); val a0 = box(cells()[4]); val a1 = box(cells()[6]); val t2 = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, t2, listOf(floatArrayOf(a0.exactCenterX(), a0.exactCenterY()))); SystemClock.sleep(800)
        for (k in 1..14) { SystemClock.sleep(16); touch(MotionEvent.ACTION_MOVE, t2, listOf(floatArrayOf(a0.exactCenterX() + (a1.exactCenterX() - a0.exactCenterX()) * k / 14f, a0.exactCenterY() + (a1.exactCenterY() - a0.exactCenterY()) * k / 14f))) }; touch(MotionEvent.ACTION_UP, t2, listOf(floatArrayOf(a1.exactCenterX(), a1.exactCenterY()))); SystemClock.sleep(400)
        assertEquals((4..6).map { g.at(it)!!.id }, g.picked.toList()); shot("ft_r5_sweep"); tap(a.otherBtn); assertTrue(g.picked.isEmpty())
        // แตะรูป: หน้าแรกห้ามโผล่แม้แวบเดียว
        val z = box(cells()[6]); val t3 = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, t3, listOf(floatArrayOf(z.exactCenterX(), z.exactCenterY()))); SystemClock.sleep(40); touch(MotionEvent.ACTION_UP, t3, listOf(floatArrayOf(z.exactCenterX(), z.exactCenterY()))); var home = 0; var hero = 0; val e = SystemClock.uptimeMillis() + 15000
        while (SystemClock.uptimeMillis() < e) { var done = false; ins.runOnMainSync { if (a.hero.isShown) hero++; if (a.bigBtn.isShown && !a.pickPage.isShown && !a.hero.isShown) home++; done = a.view.bitmap != null && !a.hero.isShown && !a.pickPage.isShown }; if (done) break; SystemClock.sleep(8) }
        assertEquals("หน้าแรกโผล่คั่น", 0, home); assertTrue("ไม่มีภาพขยาย", hero > 0); assertNotNull(a.view.bitmap); assertFalse(a.pickPage.isShown); shot("ft_r6_opened"); pref { putInt("zoom", 1) }
        // โหมดมืด จอแคบ ตัวหนังสือใหญ่
        fun sh(k: String) { ua.executeShellCommand(k).close(); SystemClock.sleep(2500) }
        end(); lang("en", "dark"); sh("settings put system font_scale 1.3"); sh("wm density 480"); try { start(); a.gallery.probe = { i, _ -> now - (if (i < 5) 0 else (i - 5) / 4 * 9 + 1) }; bar(true); tap(a.openBtn); until { a.pickPage.isShown && a.gallery.size >= 49 }; SystemClock.sleep(2000); check(a.pickPage); shot("ft_r7_dark_big_text") } finally { end(); sh("settings put system font_scale 1.0"); sh("wm density reset"); lang("th"); wipe() }
    }

    /** หัวหน้าเลือกไฟล์สูงเท่ากันทุกหน้า · ตัวเลขบนการ์ดไม่ถูกตัด · ซูม 3/4 ได้ 7/10 ช่อง · หน้าดูล่าสุดปกเท่าอัลบั้ม */
    @Test fun i_x_albumsTidy() {
        fun sh(c: String) { ua.executeShellCommand(c).close(); SystemClock.sleep(2500) }
        try {
            for (z in listOf("1.0", "2.0")) {
                end(); sh("settings put system font_scale $z"); lang("th"); wipe(); pref { putInt("tab", 0); remove("album"); putInt("zoom", 1); putBoolean("hintPick", true); putBoolean("hintZoom", true) }
                start(); load(pic("t1.jpg", 800, 800)); bar(true); tap(a.openBtn); until { a.pickPage.isShown && a.gallery.size >= 10 }; SystemClock.sleep(1000)
                val top0 = box(a.tabs[0]).top
                tap(a.onlyPhoto); SystemClock.sleep(500); assertEquals("เฉพาะรูป $z", top0, box(a.tabs[0]).top)
                tap(a.onlyVideo); SystemClock.sleep(500); assertEquals("เฉพาะวิดีโอ $z", top0, box(a.tabs[0]).top)
                tap(a.onlyVideo); SystemClock.sleep(500)
                tap(a.tabs[2]); until { a.gallery.inAlbums && a.gallery.size >= 2 }; SystemClock.sleep(1000); assertEquals("อัลบั้ม $z", top0, box(a.tabs[0]).top)
                ins.runOnMainSync { for (c in albumCells().flatten()) { val l = c.num.layout ?: continue; val room = c.num.width - c.num.compoundPaddingLeft - c.num.compoundPaddingRight + 2
                    for (i in 0 until l.lineCount) { assertEquals("ตัดเลข ${c.contentDescription}", 0, l.getEllipsisCount(i)); assertTrue("ล้น ${c.contentDescription}", l.getLineMax(i) <= room) } } }
                val alCov = box(albumCells()[0][0].img)
                tap(albumCells()[0][0].name); until { a.gallery.album != null }; SystemClock.sleep(800); assertEquals("ในอัลบั้ม $z", top0, box(a.tabs[0]).top)
                tap(a.tabs[1]); until { a.gallery.inRecent && a.gallery.size >= 1 }; SystemClock.sleep(1000); assertEquals("ดูล่าสุด $z", top0, box(a.tabs[0]).top)
                val recCov = box(albumCells()[0][0].img); assertEquals("ความกว้างปก $z", alCov.width(), recCov.width()); assertEquals("ความสูงปก $z", alCov.height(), recCov.height())
                if (z == "1.0") { tap(a.tabs[0]); until { !a.gallery.inRecent && !a.gallery.inAlbums }; SystemClock.sleep(600)
                    on { a.gallery.grid.rescale(3) }; assertEquals(7, a.gallery.grid.cols)
                    on { a.gallery.grid.rescale(4) }; assertEquals(10, a.gallery.grid.cols)
                    on { a.gallery.grid.rescale(1) } }
            }
        } finally { end(); sh("settings put system font_scale 1.0"); pref { putInt("tab", 0); putInt("zoom", 1) } }
    }

    /** หน้าอัลบั้มแบบมือถือจริง: ชื่อยาวปนสั้น ตัวหนังสือใหญ่ จอแคบ แนวนอน รูปล่าสุดเสีย */
    @Test fun i_x_albumsLikeRealPhone() {
        fun sh(c: String) { ua.executeShellCommand(c).close(); SystemClock.sleep(2500) }
        fun go(n: String) { pref { putInt("tab", 2); remove("album") }; start(); if (a.view.pages.isEmpty()) load(pic("al.jpg", 900, 900)); bar(true); tap(a.openBtn); until { a.gallery.inAlbums && a.gallery.size >= 7 }; SystemClock.sleep(1500); albumsTidy(); check(a.pickPage); shot(n) }
        lang("th", "dark"); try { go("ft_90_albums")
            assertTrue(albumCells().flatten().first { it.name.text == "Bualuang mBanking" }.img.drawable is android.graphics.drawable.BitmapDrawable)   // รูปล่าสุดเสีย ใช้รูปถัดไป
            end(); sh("settings put system font_scale 1.3"); go("ft_91_albums_big"); end(); sh("settings put system font_scale 1.0"); sh("wm density 540"); go("ft_92_albums_narrow"); end(); sh("wm density reset")
            go("ft_93_tmp"); ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_90); SystemClock.sleep(3000); albumsTidy(); shot("ft_93_albums_land")
        } finally { upright(); end(); sh("settings put system font_scale 1.0"); sh("wm density reset"); pref { putInt("tab", 0) } }
    }

    /** รุ่นใหม่: การ์ดขึ้นเอง · ไว้ก่อน · โหลดไม่ได้ · ไฟล์เสียต้องไม่ติดตั้ง */
    @Test fun i_y_updateFaults() {
        val ok = ua.executeShellCommand("appops set com.arak.freeturn REQUEST_INSTALL_PACKAGES allow"); ok.close(); SystemClock.sleep(500)
        try { for (d in listOf("missing" to "net", "bad" to "file")) {
            pref { putString("base", "http://10.0.2.2:8765/${d.first}/"); remove("asked"); remove("laterV"); putBoolean("auto", false) }; lang("th"); start(); if (a.view.pages.isEmpty()) load(pic("u.jpg", 1000, 1400))
            until(15000) { a.offerBox.isShown }; if (d.first == "missing") shot("ft_60_offer"); assertTrue(a.offerText.text.contains("9.9"))
            bar(true); assertFalse(Rect.intersects(box(a.bar), box(a.offerBox))); bar(false)
            tap(a.offerGo); until(20000) { Updater.state == Updater.S.FAILED }; assertEquals(d.second, Updater.why); shot("ft_61_fail_${d.first}"); assertEquals("ลองใหม่", a.offerGo.text.toString())
            tap(a.offerLater); assertFalse(a.offerBox.isShown); end() }
            start(); SystemClock.sleep(1500); bar(true); tap(a.infoBtn); assertFalse(a.offerBox.isShown); check(a.sheet); shot("ft_62_settings_update"); assertTrue(a.updBtn.isShown); assertFalse(a.counter.isShown)
        } finally { pref { remove("base"); remove("laterV"); remove("auto"); putLong("asked", System.currentTimeMillis()) } }
    }

    /** รูปทุกชนิดในคลังของเครื่อง: เปิดจริงทีละรูปแล้วจดผล */
    @Test fun i_z_everyKind() {
        start(); val bad = ArrayList<String>(); val log = StringBuilder()
        ctx.contentResolver.query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf("_id", "_display_name"), "bucket_display_name='kinds'", null, "_display_name")!!.use { c ->
            while (c.moveToNext()) { val n = c.getString(1); val old = a.view.bitmap
                ins.runOnMainSync { a.open(ContentUris.withAppendedId(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0))) }
                var ok = false; for (k in 1..40) { SystemClock.sleep(100); if (a.view.bitmap !== old) { ok = true; break } }
                log.append(if (ok) "OPEN " else "FAIL ").append(n).append(' ').append(if (ok) "${a.view.bitmap!!.width}x${a.view.bitmap!!.height}" else "").append('\n'); if (!ok) bad += n
            } }
        File(File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }, "kinds.txt").writeText(log.toString())
        assertTrue(log.toString(), log.lines().size > 14); assertTrue("$bad", bad.all { it.endsWith(".tif") })
    }

    /** กดแชร์มาที่แอป + แชร์รูปใหม่ทับตอนแอปเปิดอยู่ */
    @Test fun j_share() {
        fun i(u: Uri) = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, u)
        wipe(); android.os.StrictMode.setVmPolicy(android.os.StrictMode.VmPolicy.LAX)
        start(i(pic("s1.jpg", 1200, 900))); until(15000) { a.view.bitmap?.width == 1200 }
        ins.runOnMainSync { a.startActivity(i(pic("s2.jpg", 700, 900)).setClassName(ctx, "com.arak.freeturn.MainActivity")) }
        until(15000) { a.view.bitmap?.width == 700 }; shot("ft_20_shared")
        val bad = File(ctx.cacheDir, "bad2.jpg").apply { writeText("no") }
        ins.runOnMainSync { a.startActivity(Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/jpeg").putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(pic("m1.jpg", 500, 600), Uri.fromFile(bad), pic("m2.jpg", 600, 500))).setClassName(ctx, "com.arak.freeturn.MainActivity")) }
        until(15000) { a.view.pages.size == 2 && a.view.bitmap?.width == 500 }; shot("ft_20b_shared_many")
    }

    /** แอปอื่น (คนละเจ้าของ) สั่งเปิดรูปจากคลังรูปจริง พร้อมสิทธิ์อ่านเฉพาะรูปนั้น */
    @Test fun k_openFromOtherApp() {
        val u = InstrumentationRegistry.getArguments().getString("media") ?: ""; assertTrue(u, u.matches(Regex(".*/[0-9]+")))
        wipe()
        val m = ins.addMonitor("com.arak.freeturn.MainActivity", null, false)
        val out = android.os.ParcelFileDescriptor.AutoCloseInputStream(ua.executeShellCommand("am start -a android.intent.action.VIEW -t image/png -d $u --grant-read-uri-permission -n com.arak.freeturn/.MainActivity")).bufferedReader().readText()
        val x = ins.waitForMonitorWithTimeout(m, 15000); assertNotNull(out, x); a = x as MainActivity
        until(15000) { a.view.bitmap?.width == 512 }; shot("ft_21_from_gallery")
    }
}

/** ไม่อนุญาตให้ดูรูป = ต้องยังเปิดรูปได้ผ่านหน้าเลือกไฟล์ (e2e.sh รันแยกหลังถอนสิทธิ์) */
class DeniedTest {
    @Test fun denied() {
        val ins = InstrumentationRegistry.getInstrumentation(); val ctx = ins.targetContext; File(ctx.filesDir, "sets").deleteRecursively()
        val a = ins.startActivitySync(Intent(Intent.ACTION_MAIN).setClassName(ctx, "com.arak.freeturn.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        SystemClock.sleep(1500); ins.runOnMainSync { a.bigBtn.performClick() }; SystemClock.sleep(2500)
        fun tapText(re: Regex) { var hit: AccessibilityNodeInfo? = null
            fun f(n: AccessibilityNodeInfo?) { n ?: return; if (hit == null && re.matches("${n.text ?: ""}")) hit = n; for (k in 0 until n.childCount) f(n.getChild(k)) }
            for (k in 1..15) { f(ins.uiAutomation.rootInActiveWindow); if (hit != null) break; SystemClock.sleep(700) }
            assertNotNull("$re", hit); val r = Rect(); hit!!.getBoundsInScreen(r); val t = SystemClock.uptimeMillis()
            for (act in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) ins.uiAutomation.injectInputEvent(MotionEvent.obtain(t, SystemClock.uptimeMillis(), act, r.exactCenterX(), r.exactCenterY(), 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }, true) }
        tapText(Regex("Don.t allow")); SystemClock.sleep(5000)
        assertEquals("com.google.android.documentsui", "${ins.uiAutomation.rootInActiveWindow?.packageName}")
        File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }.let { d -> File(d, "ft_22_denied_files.png").outputStream().use { ins.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
}
