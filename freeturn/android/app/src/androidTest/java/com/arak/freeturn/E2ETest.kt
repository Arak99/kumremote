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
    @After fun end() { if (::a.isInitialized) { ins.runOnMainSync { a.finish() }; SystemClock.sleep(600) } }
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

    private fun send(act: Int, t0: Long, pts: List<FloatArray>) {
        val pp = Array(pts.size) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val pc = Array(pts.size) { MotionEvent.PointerCoords().apply { x = pts[it][0]; y = pts[it][1]; pressure = 1f; size = 1f } }
        val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), act, pts.size, pp, pc, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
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

    private fun noOverlap() {
        val bs = listOf(a.openBtn, a.fitBtn, a.infoBtn, a.barBtn); val d = a.resources.displayMetrics.density
        bs.forEach { assertTrue(box(it).width() >= 47 * d && box(it).height() >= 47 * d) }
        for (i in bs.indices) for (j in 0 until i) assertFalse("overlap $i $j", Rect.intersects(box(bs[i]), box(bs[j])))
        for (b in listOf(a.openBtn, a.fitBtn)) { val l = b.layout; assertEquals(1, l.lineCount); assertEquals(0, l.getEllipsisCount(0)); assertTrue("cut ${b.text}", l.getLineWidth(0) <= b.width - b.compoundPaddingLeft - b.compoundPaddingRight + 1) }
    }

    @Test fun a_firstOpen() { File(ctx.filesDir, "photo").delete(); lang("th"); start(); assertTrue(a.bigBtn.isShown); assertFalse(a.fitBtn.isEnabled); shot("ft_01_first_th") }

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
        twist(15f, 1f); assertTrue(a.bar.isShown)   // หมุนต่อได้ แถบอยู่ที่เดิม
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
        bar(true); tap(a.infoBtn); assertTrue(a.sheet.isShown); shot("ft_10_settings_th")
        val y = IntArray(2).also { a.langBtns[1].getLocationOnScreen(it) }[1]
        tap(a.langBtns[1]); shot("ft_11_settings_en"); assertEquals(y, IntArray(2).also { a.langBtns[1].getLocationOnScreen(it) }[1]); tap(a.lookBtns[2]); shot("ft_12_settings_en_dark"); tap(a.langBtns[0]); shot("ft_13_settings_th_dark")
        assertEquals(y, IntArray(2).also { a.langBtns[1].getLocationOnScreen(it) }[1])
        ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); SystemClock.sleep(300); assertFalse(a.sheet.isShown); assertEquals(r, a.view.pose.rot, 0f); shot("ft_14_dark"); bar(false); shot("ft_14b_dark_hidden"); lang("en"); 
    }

    @Test fun g_englishFirst() { File(ctx.filesDir, "photo").delete(); lang("en", "dark"); start(); shot("ft_15_first_en_dark") }

    /** แถบต้องพอดีบนจอแคบและตัวหนังสือใหญ่ · ไอคอนต้องเห็นบนรูปดำล้วน/ขาวล้วน */
    @Test fun g2_narrowAndContrast() {
        fun solid(n: String, c: Int): Uri { val f = File(ctx.cacheDir, n); f.outputStream().use { Bitmap.createBitmap(900, 2000, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }.compress(Bitmap.CompressFormat.PNG, 100, it) }; return Uri.fromFile(f) }
        lang("en"); start(); load(solid("k.png", Color.BLACK)); shot("ft_23_on_black"); load(solid("w.png", Color.WHITE)); shot("ft_24_on_white"); end()
        fun sh(c: String) { ua.executeShellCommand(c).close(); SystemClock.sleep(2500) }
        sh("wm density 540"); try { start(); bar(true); shot("ft_25_narrow320_en")
            noOverlap() } finally { end(); sh("wm density reset") }
        lang("th"); sh("settings put system font_scale 1.5"); try { start(); bar(true); shot("ft_26_bigfont_th"); noOverlap() } finally { end(); sh("settings put system font_scale 1.0") }
    }

    @Test fun h_landscape() {
        lang("th"); start(); load(pic("l.jpg", 3000, 2000)); twist(30f, 1f); val r = a.view.pose.rot
        ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_90); SystemClock.sleep(2500)
        assertTrue(a.view.width > a.view.height); assertEquals(r, a.view.pose.rot, 0f); shot("ft_16_landscape")
        bar(true); shot("ft_16b_landscape_bar"); noOverlap(); assertEquals(a.view.width, a.bar.width); tap(a.infoBtn); shot("ft_17_landscape_settings"); ua.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); SystemClock.sleep(2000)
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
        File(ctx.filesDir, "photo").delete(); lang("th"); start(); tap(a.bigBtn); SystemClock.sleep(1500); shot("ft_18_permission")
        press("Allow all"); until { a.pickPage.isShown && a.gallery.grid.count >= 49 }; SystemClock.sleep(2500); shot("ft_19_gallery")
        tap(a.gallery.grid.getChildAt(1)); until(15000) { a.view.bitmap != null }; assertFalse(a.pickPage.isShown); shot("ft_19b_opened")
        // เลื่อนลง ปิด เปิดใหม่ = อยู่ที่เดิม
        bar(true); tap(a.openBtn); until { a.pickPage.isShown }; ins.runOnMainSync { a.gallery.grid.setSelection(30) }; SystemClock.sleep(1500)
        val at = a.gallery.grid.firstVisiblePosition; assertTrue(at > 0); shot("ft_19c_scrolled")
        ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); SystemClock.sleep(400); assertFalse(a.pickPage.isShown); assertFalse(a.isFinishing)
        bar(true); tap(a.openBtn); SystemClock.sleep(1200); assertEquals(at, a.gallery.grid.firstVisiblePosition)
        // เลือกอัลบั้ม Camera (รูปกว้าง 192)
        val cam = (0 until a.gallery.albums.childCount).map { a.gallery.albums.getChildAt(it) as android.widget.TextView }.first { it.text == "Camera" }
        tap(cam); until { a.gallery.grid.count == 4 }; SystemClock.sleep(800); shot("ft_19d_album")
        tap(a.gallery.grid.getChildAt(0)); until(15000) { a.view.bitmap?.width == 192 }
        lang("en", "dark"); end(); start(); bar(true); tap(a.openBtn); SystemClock.sleep(2000); shot("ft_19e_gallery_en_dark")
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
        File(ctx.filesDir, "photo").delete(); android.os.StrictMode.setVmPolicy(android.os.StrictMode.VmPolicy.LAX)
        start(i(pic("s1.jpg", 1200, 900))); until(15000) { a.view.bitmap?.width == 1200 }
        ins.runOnMainSync { a.startActivity(i(pic("s2.jpg", 700, 900)).setClassName(ctx, "com.arak.freeturn.MainActivity")) }
        until(15000) { a.view.bitmap?.width == 700 }; shot("ft_20_shared")
    }

    /** แอปอื่น (คนละเจ้าของ) สั่งเปิดรูปจากคลังรูปจริง พร้อมสิทธิ์อ่านเฉพาะรูปนั้น */
    @Test fun k_openFromOtherApp() {
        val u = InstrumentationRegistry.getArguments().getString("media") ?: ""; assertTrue(u, u.matches(Regex(".*/[0-9]+")))
        File(ctx.filesDir, "photo").delete()
        val m = ins.addMonitor("com.arak.freeturn.MainActivity", null, false)
        val out = android.os.ParcelFileDescriptor.AutoCloseInputStream(ua.executeShellCommand("am start -a android.intent.action.VIEW -t image/png -d $u --grant-read-uri-permission -n com.arak.freeturn/.MainActivity")).bufferedReader().readText()
        val x = ins.waitForMonitorWithTimeout(m, 15000); assertNotNull(out, x); a = x as MainActivity
        until(15000) { a.view.bitmap?.width == 512 }; shot("ft_21_from_gallery")
    }
}

/** ไม่อนุญาตให้ดูรูป = ต้องยังเปิดรูปได้ผ่านหน้าเลือกไฟล์ (e2e.sh รันแยกหลังถอนสิทธิ์) */
class DeniedTest {
    @Test fun denied() {
        val ins = InstrumentationRegistry.getInstrumentation(); val ctx = ins.targetContext; File(ctx.filesDir, "photo").delete()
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
