// Sabaijai (สบายใจ) — หน้าจอแอป: พูด/พิมพ์สั่ง → เพลงเล่นเองใน YouTube Music หรือที่คอมร้าน + คุมเพลงด้วยเสียง
package com.arak.sabaijai

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.Locale

class MainActivity : Activity() {
    companion object {
        @Volatile var noAutoWake = false   // ชุดทดสอบปิดไว้ (ไม่ให้โหลด/ขออนุญาตแทรกกลางเทส)
        /** ใช้ในชุดทดสอบเท่านั้น */
        @Volatile var current: MainActivity? = null
        const val APP = "Sabaijai"
        private const val RQ_MIC = 11; private const val RQ_NOTIF = 12; private const val RQ_BT = 14; private const val RQ_MIC_READY = 16;
    }
    // ---------- ใช้ในชุดทดสอบ ----------
    fun runForTest(text: String) = h.post { run(text, false) }
    fun statusForTest() = "$stTitle | $stDetail"
    fun scrollYForTest() = scroller?.scrollY ?: -1
    fun setLangForTest(l: String) { store.lang = l; rebuild() }
    fun setThemeForTest(t: String) { store.theme = t; rebuild() }
    @Volatile var busyForTest = false
    /** ชุดทดสอบใช้ตัวฟังเสียงปลอม (ตัดไมค์ทุก 2 วิแบบของ Google) — บท เช่น "T,T,T,R:เบาลง" */
    fun listenForTest() = h.post { startListening() }
    fun tapForTest() = h.post { micBtn.performClick() }
    /** v2.51 ชุดทดสอบ: แตะไมค์ (คุยสด) */
    fun micTapForTest() = h.post { micTap() }
    val pcForTest get() = pc   // v2.53
    @Volatile var lastHeard = ""; @Volatile var lastListen = ""
    @Volatile var logDraws = false
    val drawLog: MutableList<Int> = java.util.Collections.synchronizedList(mutableListOf())

    internal lateinit var store: Store
    private val h = Handler(Looper.getMainLooper())
    private val pc = PcUi(this)   // v2.53 คอมร้าน + ตัวปลุก (ย้ายมาจากแอปเว็บ)
    private val t = L::t
    /** v3.2 ลูกไมค์ที่เห็นอยู่ตอนนี้: ลูกใหญ่กลางจอ (ยังไม่มีบทสนทนา) หรือลูกเล็กข้างช่องพิมพ์ (คุยอยู่) */
    private lateinit var micBtn: MicButton; private lateinit var micBig: MicButton; private lateinit var micSmall: MicButton
    private lateinit var statusT: TextView; private lateinit var detailT: TextView; private lateinit var statusBig: TextView; private lateinit var detailBig: TextView
    private lateinit var nowT: TextView; private lateinit var nowSub: TextView; private lateinit var ctlBox: LinearLayout
    private lateinit var prevBtn: View
    private lateinit var artV: ImageView; private lateinit var seek: android.widget.SeekBar; private lateinit var posT: TextView; private lateinit var durT: TextView
    private var artShown = ""; private var seeking = false
    private lateinit var input: EditText
    private lateinit var verT: TextView; private lateinit var updRowT: TextView
    private var scroller: PageScroll? = null
    private var builtWith = ""
    private var visible = false
    internal val onScreen: Boolean get() = visible && !isFinishing

    // สถานะที่โชว์บนการ์ดใหญ่ (เก็บไว้ ตอนสร้างหน้าจอใหม่จะได้โชว์เหมือนเดิม)
    private var stTitle = ""; private var stDetail = ""; private var stErr = false; private var stIdle = true
    private var listening = false; private var busy = false
    // v2.49: แอปอัดเสียงเอง (ไม่พึ่งตัวฟังของมือถือ) — wantListen = กำลังอัดอยู่ · sending = ส่งเสียงให้ผู้ช่วยอยู่
    private var wantListen = false; private var lsn: Listen? = null
    private var tts: TextToSpeech? = null; private var ttsReady = false; private var sayLater: String? = null
    private var pendingListen = false
    // อัปเดต
    private var newVer: String? = null; private var dlPct = -1; private var apkReady: File? = null; private var waitInstallPerm = false; private var autoInst = ""   // autoInst = ไฟล์ที่เปิดหน้าติดตั้งให้แล้ว (เขากดยกเลิก = ไม่เด้งซ้ำ)
    private var lastUpdCheck = 0L

    internal fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    internal fun dpf(v: Float) = v * resources.displayMetrics.density
    internal fun rounded(color: Int, r: Int, stroke: Int = 0) = GradientDrawable().apply { cornerRadius = dpf(r.toFloat()); setColor(color); if (stroke != 0) setStroke(dp(1), stroke) }
    private fun look() = "${Ui.isDark(this)}|${store.color}|${store.ownHue}|${store.ownSat}|${store.ownLum}|${store.lang}"
    internal fun en() = store.lang == "en"

    // ปัดซ้าย/ขวาเพื่อเปลี่ยนหน้า: ซ้าย = หน้าถัดไป, ขวา = หน้าก่อนหน้า (หน้าบอร์ดมีการปัดของตัวเองอยู่แล้ว จึงไม่ใช้)
    private var swX = 0f; private var swY = 0f; private var swOn = false; private var swSlider = false
    private val tabOrder = listOf("home", "mus", "pc", "set")
    private fun sliderAt(v: View, x: Float, y: Float): Boolean {
        if (v.visibility != View.VISIBLE) return false
        val loc = IntArray(2); v.getLocationOnScreen(loc)
        val rx = x - loc[0]; val ry = y - loc[1]
        if (rx < 0 || ry < 0 || rx > v.width || ry > v.height) return false
        if (v is android.widget.SeekBar || v is VolBar) return true
        if (v is ViewGroup) for (i in 0 until v.childCount) if (sliderAt(v.getChildAt(i), x, y)) return true
        return false
    }
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        when (ev.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> { markTouch(ev.rawY); swX = ev.rawX; swY = ev.rawY; swOn = true; swSlider = window?.decorView?.let { sliderAt(it, ev.rawX, ev.rawY) } ?: false }
            android.view.MotionEvent.ACTION_CANCEL -> swOn = false
            android.view.MotionEvent.ACTION_UP -> if (swOn) {
                swOn = false
                val dx = ev.rawX - swX; val dy = ev.rawY - swY
                if (!swSlider && Math.abs(dx) > dp(90) && Math.abs(dx) > Math.abs(dy) * 2) tabSwipe(if (dx < 0) 1 else -1)
            }
        }
        return super.dispatchTouchEvent(ev)
    }
    /** v3.2 แถวที่นิ้วแตะล่าสุด: จำตำแหน่งบนจอไว้ → วาดหน้าใหม่แล้ว (เช่น สลับภาษา ความสูงทุกแถวเปลี่ยน) แถวนั้นยังอยู่ใต้นิ้วที่เดิม */
    private var touchPath: IntArray? = null; private var touchAt = 0L
    private fun rowTop(path: IntArray): Int? {
        val sv = scroller ?: return null; var v: View = (sv.getChildAt(0) ?: return null); var y = 0
        for (i in path) { val g = v as? ViewGroup ?: return null; v = g.getChildAt(i) ?: return null; y += v.top }
        return y
    }
    private fun markTouch(rawY: Float) {
        touchPath = null; val sv = scroller ?: return; val root = sv.getChildAt(0) as? ViewGroup ?: return
        val loc = IntArray(2); sv.getLocationOnScreen(loc); if (rawY < loc[1] || rawY > loc[1] + sv.height) return
        var y = rawY - loc[1] + sv.scrollY; var g: ViewGroup = root; val p = ArrayList<Int>()
        for (lv in 0..1) { val i = (0 until g.childCount).firstOrNull { val c = g.getChildAt(it); c.visibility == View.VISIBLE && y >= c.top && y < c.bottom } ?: break; p.add(i); val c = g.getChildAt(i); y -= c.top; g = c as? ViewGroup ?: break }
        if (p.isNotEmpty()) { touchPath = p.toIntArray(); touchAt = System.currentTimeMillis() }
    }
    internal fun touchForTest(rawY: Float) = markTouch(rawY)
    private fun tabSwipe(dir: Int) {
        val cur = store.tab
        if (cur !in tabOrder) return
        if (sub.isNotEmpty()) { if (dir < 0) goBack(); return }   // หน้าย่อยของตั้งค่า: ปัดขวา = กลับ
        val next = tabOrder.getOrNull(tabOrder.indexOf(cur) + dir) ?: return
        store.tab = next; rebuild()
    }

    /** v3.3 ตัวหนังสือ/จอขยายใหญ่กว่าที่หน้าจอนี้รับไหว → ลดลงให้พอดี (ไม่ล้น ไม่โดนตัด) · ขนาดปกติไม่แตะ */
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        val c = base.resources.configuration; val max = (minOf(c.screenWidthDp, c.screenHeightDp) / 384f * 1.3f).coerceIn(0.9f, 1.3f)
        if (c.fontScale > max) applyOverrideConfiguration(android.content.res.Configuration().apply { fontScale = max })
    }
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = Store(this); current = this
        // v2.58 ส่งบันทึกให้ Claude เปิดเป็นค่าเริ่มต้นอีกครั้ง (มือถือจริงไม่เคยส่งมา — ปิดได้ที่ ตั้งค่า › ทั่วไป)
        getSharedPreferences("sabaijai", MODE_PRIVATE).let { sp -> if (!sp.getBoolean("diagOn258", false)) { sp.edit().putBoolean("diagOn258", true).apply(); store.diag = true } }
        ClaudeUsage.init(this)
        L.load(this)
        idleText()
        restoreUpd()
        build()
        handleIntent(intent)
        afterUpdate()
    }
    /** v2.55 เปิดครั้งแรกหลังอัปเดต → บอกเลขเวอร์ชันเต็มๆ ว่าอัปเดตเป็นเวอร์ชันไหนแล้ว + ของใหม่ข้อแรก */
    private fun afterUpdate() {
        val old = store.lastVer; store.lastVer = Proto.VERSION
        if (old != Proto.VERSION) Diag.log(this, "open after update $old→${Proto.VERSION}: linked=${store.topic.isNotEmpty()} claudeLogin=${ClaudeUsage.loggedIn()} claudeOn=${store.claudeOn}")
        if (old.isEmpty() || old == Proto.VERSION) return
        val first = try { assets.open("CHANGELOG.md").bufferedReader().readLines().dropWhile { !it.startsWith("## ") }.drop(1).takeWhile { !it.startsWith("## ") }.filter { it.startsWith("- ") && mine(it) }.joinToString("\n\n") { it.replace("**", "") } } catch (e: Exception) { "" }
        show(t("✓ อัปเดตเป็น v${Proto.VERSION} แล้ว (จาก v$old)", "✓ Updated to v${Proto.VERSION} (from v$old)"), first)
    }
    internal fun afterUpdateForTest(old: String) { store.lastVer = old; afterUpdate() }
    /** ป้ายโหลด: (ความกว้างป้าย, ตำแหน่งตัวเลข, ตำแหน่ง %) ที่ p% — ต้องเท่ากันทุก % */
    internal fun pctForTest(p: Int) { dlPct = p; refreshVer() }
    internal fun pctPosForTest(): Triple<Int, Float, Float> { val l = verT.layout; val n = verT.text.length; return Triple(verT.width, l.getPrimaryHorizontal(n - 4), l.getPrimaryHorizontal(n - 1)) }
    internal fun hintForTest() = standby().second + " | " + idleHint()
    internal fun verForTest(v: String?) { newVer = v; refreshVer() }
    internal fun verTextForTest(): String = if (::verT.isInitialized) "${verT.text}|${verT.layout?.getEllipsisCount(0) ?: -1}" else ""
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); handleIntent(i) }

    private fun handleIntent(i: Intent?) {
        if (i == null) return
        val d = i.data
        if (d != null && d.scheme == "sabaijai" && d.host == "link") {
            val tp = d.getQueryParameter("t")
            if (Proto.validTopic(tp)) {
                store.topic = tp!!; refreshRows(); linkedNow()
            } else show(t("เชื่อมไม่สำเร็จ", "Couldn't link"), t("ลิงก์ไม่ถูกต้อง — แตะ \"เชื่อมคอมร้าน\" ที่หน้าคอมร้าน แล้ววางลิงก์ปลุกคอม", "The link is not valid — tap \"Link the shop PC\" on the Shop PC card and paste the wake link"), true)
            i.data = null
        }
        if (i.getBooleanExtra("listen", false)) { i.removeExtra("listen"); h.postDelayed({ startListening() }, 350) }
    }

    // ================= หน้าจอ (v3.0 เรื่องละหน้า ตามร่าง 27/12/2026) =================
    internal fun tv(s: String, size: Float, color: Int = Ui.ink, weight: Int = 400) = TextView(this).apply {
        text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, size); setTextColor(color); typeface = Ui.font(this@MainActivity, weight); includeFontPadding = true
    }
    internal fun one(v: TextView) = v.apply { setSingleLine(); ellipsize = TextUtils.TruncateAt.END }
    /** ข้อความในช่องขนาดตายตัว: ย่อตัวหนังสือให้พอดีแทนการตัดเป็น "…" (กฎ: ข้อความต้องอ่านได้ครบ) */
    internal fun fit(v: TextView, minSp: Int, maxSp: Int, lines: Int = 1) = v.apply {
        isSingleLine = false; setHorizontallyScrolling(false); maxLines = lines; ellipsize = null
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, minSp, maxSp, 1, TypedValue.COMPLEX_UNIT_SP)
    }
    internal fun lp(top: Int = 0) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }
    internal fun flex() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    internal fun wrap(w: Int = -2, h: Int = -2) = LinearLayout.LayoutParams(if (w < 0) w else dp(w), if (h < 0) h else dp(h))
    // clipChildren = false: แสงรอบปุ่ม "กำลังใช้" ไม่โดนขอบกล่องตัด
    internal fun col() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false }
    internal fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; clipChildren = false; clipToPadding = false }
    /** v3.0 พื้นปุ่มตามสถานะ (ready/act/work/off/dis/bad) */
    internal fun st(mode: String, r: Int = 16) = StBg(mode, dpf(r.toFloat()), resources.displayMetrics.density)
    /** การ์ด: พื้นการ์ด ขอบบาง มุม 20 */
    internal fun card() = col().apply { setPadding(dp(14), dp(14), dp(14), dp(14)); background = rounded(Ui.card, 20, Ui.line); layoutParams = lp(10) }
    /** หัวกลุ่มเล็ก (สีจาง) */
    internal fun sec(s: String) = tv(s, 13f, Ui.faint, 500).apply { setPadding(dp(8), dp(8), dp(8), 0); layoutParams = lp(6) }
    /** กล่องรายการ (แถวคั่นด้วยเส้น) */
    internal fun list() = col().apply { background = rounded(Ui.card, 20, Ui.line); layoutParams = lp(10); clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND }
    internal fun add(list: LinearLayout, v: View) { if (list.childCount > 0) list.addView(View(this).apply { setBackgroundColor(Ui.line) }, LinearLayout.LayoutParams(-1, dp(1))); list.addView(v) }
    internal var lastTitle: TextView? = null; internal var lastSub: TextView? = null
    private var wakeSubT: TextView? = null
    /** แถวรายการ: ไอคอน + ชื่อ + คำอธิบาย + ของด้านขวา + (ตัวเลือกเต็มแถวด้านล่าง) */
    internal fun item(ic: String, title: String, sub: String? = null, trail: View? = null, below: View? = null, titleColor: Int = Ui.ink, click: (() -> Unit)? = null): LinearLayout {
        val box = col().apply { setPadding(dp(14), dp(10), dp(12), dp(10)); minimumHeight = dp(58) }
        val r = row().apply {
            minimumHeight = dp(38)
            addView(Ic(this@MainActivity, ic, if (titleColor == Ui.danger) Ui.danger else Ui.sub, 2f), wrap(22, 22))
            addView(col().apply {
                setPadding(dp(12), 0, dp(8), 0)
                val tt = tv(title, 15.5f, titleColor).apply { maxLines = 3 }; lastTitle = tt; addView(tt)
                lastSub = null
                if (!sub.isNullOrEmpty()) addView(tv(sub, 13f, Ui.sub).apply { maxLines = 6; lastSub = this })
            }, flex())
            if (trail != null) addView(trail)
        }
        box.addView(r)
        if (below != null) box.addView(below, lp(10))
        if (click != null) { box.isClickable = true; box.setOnClickListener { click() }; box.background = ripple() }
        return box
    }
    internal fun ripple() = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Ui.withAlpha(Ui.ink, 30)), null, rounded(Color.WHITE, 0))
    /** พื้นปุ่ม + แสงตอนนิ้วกด (กดแล้วเห็นทันที) */
    internal fun ripOn(bg: android.graphics.drawable.Drawable) = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Ui.withAlpha(Ui.ink, 40)), bg, rounded(Color.WHITE, 16))
    internal fun chev() = Ic(this, "chev", Ui.faint, 2.4f).apply { layoutParams = wrap(18, 18) }
    internal fun trailT(s: String, color: Int = Ui.accent) = tv(s, 14f, color, 500).apply { setSingleLine(); setPadding(dp(8), 0, dp(2), 0) }
    /** ตัวเลือก: อันที่ใช้อยู่ = ชมพูเต็ม (v3.7 ไม่ใส่ ✓ แล้ว สีเต็มบอกอยู่แล้ว ใส่ซ้ำดูรก) · กำลังส่ง = ขอบม่วง + วงหมุน · คอมไม่ตอบ = ส้มแดง · dis = ใช้ไม่ได้ทั้งแถว */
    internal fun seg(opts: List<Pair<String, String>>, cur: String, bad: String = "", busy: String = "", dis: Boolean = false, pick: (String) -> Unit) = row().apply {
        for ((i, o) in opts.withIndex()) {
            val (key, label) = o
            val mode = when { dis -> "dis"; key == busy -> "work"; key == bad -> "bad"; key == cur && busy.isEmpty() -> "act"; else -> "off" }
            val tight = opts.size >= 4   // 4 ช่องขึ้นไป: ช่องแคบ → ตัวหนังสือจะได้ไม่ชนขอบ
            addView(SegCell(this@MainActivity).apply {
                gravity = Gravity.CENTER; background = st(mode, 13); isClickable = true; setPadding(dp(if (tight) 2 else 4), 0, dp(if (tight) 2 else 4), 0)
                if (mode == "work") addView(Ic(this@MainActivity, "hourglass", Ui.accent), wrap(16, 16))
                addView(tv(label, if (tight) minOf(14f, 17.5f / resources.configuration.fontScale) else 14f, StBg.ink(mode), if (mode == "act") 500 else 400).apply { gravity = Gravity.CENTER; setSingleLine(); setPadding(if (mode == "work") dp(5) else 0, 0, 0, 0) })
                contentDescription = label + when (mode) { "act" -> t(" (กำลังใช้อยู่)", " (in use)"); "work" -> t(" (กำลังทำ)", " (working)"); "dis" -> t(" (ใช้ไม่ได้ตอนนี้)", " (unavailable now)"); "bad" -> t(" (ไม่สำเร็จ)", " (failed)"); else -> "" }
                setOnClickListener { if (mode != "act" && mode != "work") pick(key) }
            }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { if (i > 0) leftMargin = dp(6) })
        }
    }
    /** สวิตช์ — กดแล้วทำงาน แล้ววาดหน้าใหม่ตามค่าจริง (ทำไม่สำเร็จ สวิตช์เด้งกลับเอง) */
    internal fun tog(on: Boolean, desc: String, pick: (Boolean) -> Unit): View = row().apply {
        addView(tv(if (on) t("เปิดอยู่", "On") else t("ปิดอยู่", "Off"), 13f, if (on) Ui.act else Ui.faint, if (on) 500 else 400).apply { setSingleLine(); setPadding(0, 0, dp(6), 0) })
        addView(Toggle(this@MainActivity, on) { v -> pick(v); h.postDelayed({ if (!isFinishing) rebuild() }, 300) }.apply { contentDescription = desc + if (on) t(" เปิดอยู่", " on") else t(" ปิดอยู่", " off") })
    }
    /** ปุ่ม: primary = สีหลักทึบ · tonal = พื้นอ่อน · danger = ขอบแดง */
    internal fun btn(label: String, ic: String, kind: String = "primary", small: Boolean = false, click: () -> Unit) = row().apply {
        gravity = Gravity.CENTER; minimumHeight = dp(if (small) 44 else 52); isClickable = true; contentDescription = label
        val fg = when (kind) { "primary" -> Ui.solidInk; "danger" -> Ui.danger; else -> Ui.ink }
        background = when (kind) { "primary" -> rounded(Ui.solid, if (small) 14 else 16); "danger" -> rounded(Color.TRANSPARENT, if (small) 14 else 16, Ui.withAlpha(Ui.danger, 115)); else -> rounded(Ui.soft, if (small) 14 else 16, Ui.line) }
        if (ic.isNotEmpty()) addView(Ic(this@MainActivity, ic, fg, 2.1f), wrap(if (small) 19 else 22, if (small) 19 else 22))
        addView(tv(label, if (small) 14.5f else 16.5f, fg, 500).apply { setSingleLine(); setPadding(dp(if (ic.isEmpty()) 0 else 8), 0, 0, 0) })
        setOnClickListener { click() }
    }
    /** ช่องสี่เหลี่ยมเล็ก (ไอคอนบน ชื่อล่าง) */
    internal fun tile(label: String, ic: String, click: () -> Unit) = col().apply {
        gravity = Gravity.CENTER; isClickable = true; contentDescription = label; background = rounded(Ui.soft, 14, Ui.line)
        addView(Ic(this@MainActivity, ic, Ui.sub, 2f), wrap(20, 20))
        addView(tv(label, 13f, Ui.ink).apply { gravity = Gravity.CENTER; setSingleLine(); fit(this, 10, 13); setPadding(dp(4), dp(4), dp(4), 0) }, LinearLayout.LayoutParams(-1, dp(22)))
        setOnClickListener { click() }
    }
    internal fun dotV(c: Int) = View(this).apply { background = rounded(c, 5) }

    private fun build() {
        L.load(this); Ui.apply(this); builtWith = look()
        if (stIdle) idleText()   // เปลี่ยนภาษาแล้วข้อความแนะนำเปลี่ยนตาม
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Ui.bg))
        window.statusBarColor = Ui.bg; window.navigationBarColor = Ui.nav
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (Ui.dark) 0 else (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or (if (Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0))
        if (store.tab == "board") { store.tab = "set"; sub = "board" }   // v3.0 บอร์ดย้ายไปอยู่ในตั้งค่า
        val tab = store.tab
        if (tab != "set") sub = ""   // ออกจากตั้งค่า → กลับมาเริ่มที่เมนู
        val page = if (sub.isEmpty()) tab else "$tab/$sub"
        // v3.8 เพลง + คอมร้าน = จบใน 1 จอ เลื่อนไม่ได้ (FitCol ย่อให้พอดี) · คุย + ตั้งค่า เหมือนเดิม
        val fits = tab == "mus" || tab == "pc"
        val root = (if (fits) FitCol(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false } else col()).apply { setPadding(dp(12), 0, dp(12), dp(if (fits) 82 else 92)) }

        // หัว: ชื่อหน้า + ป้ายเวอร์ชัน (มีรุ่นใหม่ = ปุ่มสีหลัก "อัปเดตเป็น vX" — แสดงเลขเต็มเสมอ)
        root.addView(row().apply {
            setPadding(dp(8), dp(12), dp(4), dp(4)); minimumHeight = dp(56)
            if (sub.isNotEmpty()) addView(row().apply { gravity = Gravity.CENTER; setPadding(dp(8), 0, dp(6), 0); isClickable = true; background = ripOn(st("ready", 14)); contentDescription = t("กลับ", "Back"); setOnClickListener { goBack() }; backV = this
                addView(Ic(this@MainActivity, "chev", Ui.ink, 2.4f).apply { rotation = 180f }, wrap(18, 18)); addView(fit(tv(t("กลับ", "Back"), 14.5f, Ui.ink, 500).apply { gravity = Gravity.CENTER }, 10, 14), LinearLayout.LayoutParams(0, dp(26), 1f)) }, wrap(82, 46).apply { rightMargin = dp(12) })
            if (sub.isNotEmpty()) addView(fit(tv(subTitle(sub), 22f, Ui.ink, 600), 13, 22), LinearLayout.LayoutParams(0, dp(36), 1f))
            else addView(tv(when (tab) { "pc" -> t("คอมร้าน", "Shop PC"); "mus" -> t("เพลง", "Music"); "set" -> t("ตั้งค่า", "Settings"); else -> t("สบายใจ", "Sabaijai") }, 24f, Ui.ink, 600).apply { setSingleLine() }, flex())
            verT = tv("", 13f, Ui.sub).apply { setSingleLine(); ellipsize = null; gravity = Gravity.CENTER; minHeight = dp(32); setPadding(dp(12), 0, dp(12), 0); setOnClickListener { if (newVer != null) update() } }
            addView(verT); if (sub.isNotEmpty()) verT.visibility = View.GONE   // หน้าย่อย: ที่ตรงนี้เป็นของชื่อหน้า (ปุ่มอัปเดตอยู่ที่เมนูตั้งค่า + หน้าแอปและอัปเดต)
        })

        when (tab) {
            "pc" -> pc.pageInto(root)
            "mus" -> musicInto(root)
            "set" -> when (sub) { "voice" -> voiceInto(root); "app" -> appInto(root); "board" -> pc.boardInto(root); "show" -> pc.showInto(root); "claude" -> claudeBoardInto(root); "ai" -> aiInto(root); "help" -> helpInto(root); else -> settingsInto(root) }
            else -> homeInto(root)
        }

        // กรอบเลื่อนเดิม เปลี่ยนแค่ข้างใน + เลื่อนกลับก่อนวาดภาพแรก → ไม่กระพริบ ไม่เด้งขึ้นบน · แถบล่างกว้างเต็ม อยู่กับที่
        val same = page == builtTab
        val keepY = if (same) scroller?.scrollY ?: 0 else if (backing) pageY[page] ?: 0 else 0; backing = false
        val path = touchPath?.takeIf { same && System.currentTimeMillis() - touchAt < 8000 }
        val off = path?.let { p -> rowTop(p)?.let { it - keepY } }   // แถวที่แตะอยู่ห่างขอบบนของจอเท่าไหร่
        builtTab = page
        val sv = scroller ?: PageScroll(this).also { v ->
            scroller = v
            frame = android.widget.FrameLayout(this).apply { fitsSystemWindows = true }
            setContentView(frame)
            v.viewTreeObserver.addOnDrawListener { if (logDraws) drawLog.add(v.scrollY) }
        }
        val fr = frame!!
        sv.setBackgroundColor(Color.TRANSPARENT); sv.isFillViewport = true; sv.overScrollMode = View.OVER_SCROLL_NEVER; sv.isVerticalScrollBarEnabled = false
        sv.removeAllViews(); sv.addView(root)
        fr.removeAllViews()
        fr.addView(sv, android.widget.FrameLayout.LayoutParams(-1, -1))
        fr.addView(navBar(tab), android.widget.FrameLayout.LayoutParams(-1, dp(72), Gravity.BOTTOM))
        if (keepY == 0) sv.scrollTo(0, 0)   // แท็บใหม่ = เริ่มบนสุด
        if (keepY > 0 || off != null) sv.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                sv.viewTreeObserver.removeOnPreDrawListener(this)
                val want = if (off != null) rowTop(path)?.let { it - off } ?: keepY else keepY
                val y0 = sv.scrollY; sv.scrollTo(0, maxOf(0, want))
                return sv.scrollY == y0
            }
        })
        paint(); refreshNow(true); refreshVer()
        h.removeCallbacks(fitCheck); h.postDelayed(fitCheck, 1500)
    }
    /** v3.3 ตรวจเองบนมือถือจริงว่ามีข้อความล้น/โดนตัดไหม → จดลงบันทึก (หน้าคุย/เพลงไม่จด เพราะเป็นข้อความส่วนตัว) */
    private var fitSeen = ""
    private val fitCheck = Runnable {
        if (!visible || store.tab == "home" || store.tab == "mus") return@Runnable
        val c = resources.configuration; val sys = Settings.System.getFloat(contentResolver, Settings.System.FONT_SCALE, 1f)
        val o = try { overflowForTest() } catch (_: Exception) { return@Runnable }
        val k = "${store.tab}/$sub/${c.fontScale}|${o.size}"; if (k in fitSeen) return@Runnable; fitSeen += k
        Diag.log(this, "fit ${store.tab}/$sub: ${c.screenWidthDp}x${c.screenHeightDp}dp dpi=${c.densityDpi} font=$sys→${c.fontScale} bold=${if (Build.VERSION.SDK_INT >= 31) c.fontWeightAdjustment else 0} bad=${o.size} ${o.take(8).joinToString(" ; ")}")
    }

    // ---------- v3.0 หน้าคุย: บทสนทนา · ลูกไมค์ · ช่องพิมพ์ (แตะได้ 3 จุด) ----------
    private var chatBox: LinearLayout? = null; private var chatSv: ScrollView? = null; private var chatSig = ""
    /** ความสูงจอที่ใช้ได้จริง (dp) ไว้แบ่งที่ให้บทสนทนา/ลูกไมค์ — คิดครั้งเดียวตอนสร้างหน้า ไม่ยืดหดระหว่างใช้ */
    private fun pageH() = resources.configuration.screenHeightDp
    private var bigBox: LinearLayout? = null; private var strip: LinearLayout? = null; private var chatOn = false
    private fun homeInto(root: LinearLayout) {
        val fs = resources.configuration.fontScale.coerceIn(1f, 1.5f)
        // ก) ยังไม่มีบทสนทนา: ลูกไมค์กลางจอ + ชื่อ + คำแนะนำ
        micBig = MicButton(this).apply { setOnClickListener { micTap() } }
        statusBig = tv("", 22f, Ui.ink, 500).apply { gravity = Gravity.CENTER; fit(this, 13, 22) }
        detailBig = tv("", 14f, Ui.sub).apply { gravity = Gravity.CENTER_HORIZONTAL; fit(this, 10, 14, 3); setPadding(dp(14), 0, dp(14), 0); setOnClickListener { hintTap() } }
        bigBox = col().apply {
            gravity = Gravity.CENTER; setPadding(0, dp(24), 0, dp(12))
            addView(micBig, wrap(132, 132))
            addView(statusBig, LinearLayout.LayoutParams(-1, dp((36 * fs).toInt())).apply { topMargin = dp(26) })
            addView(detailBig, LinearLayout.LayoutParams(-1, dp((66 * fs).toInt())).apply { topMargin = dp(4) })
        }
        root.addView(bigBox, LinearLayout.LayoutParams(-1, 0, 1f))
        // ข) คุยอยู่: บทสนทนาเต็มหน้า · บรรทัดสถานะ · ลูกไมค์เล็กข้างช่องพิมพ์
        chatBox = col().apply { setPadding(dp(4), dp(4), dp(4), dp(8)) }
        chatSv = object : ScrollView(this) {
            override fun onInterceptTouchEvent(e: android.view.MotionEvent): Boolean { if (canScrollVertically(1) || canScrollVertically(-1)) parent?.requestDisallowInterceptTouchEvent(true); return super.onInterceptTouchEvent(e) }
            // กรอบนอกวัดแบบไม่จำกัดความสูง → ตอบแค่ 120 (ไม่งั้นบทสนทนายาวดันทั้งหน้าให้ยืด) แล้วค่อยขยายเต็มที่ว่าง
            override fun onMeasure(w: Int, hs: Int) = super.onMeasure(w, if (View.MeasureSpec.getMode(hs) == View.MeasureSpec.EXACTLY) hs else View.MeasureSpec.makeMeasureSpec(dp(120), View.MeasureSpec.EXACTLY))
            override fun onSizeChanged(w: Int, hh: Int, ow: Int, oh: Int) { super.onSizeChanged(w, hh, ow, oh); if (hh != oh) post { fullScroll(View.FOCUS_DOWN) } }   // แป้นพิมพ์ขึ้น → ยังเห็นข้อความล่าสุด
        }.apply { isFillViewport = true; isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(chatBox); outlineProvider = android.view.ViewOutlineProvider.BOUNDS; clipToOutline = true }
        root.addView(chatSv, LinearLayout.LayoutParams(-1, 0, 1f))
        // v3.11 คำบอกสถานะอยู่ตลอด ความสูงคงที่ (เดิมซ่อนตอนรอเรียก เลยไม่รู้ว่าฟังอยู่หรือสแตนด์บาย)
        statusT = fit(tv("", 16f, Ui.ink, 600).apply { gravity = Gravity.CENTER_VERTICAL }, 11, 16)
        detailT = fit(tv("", 13f, Ui.sub).apply { gravity = Gravity.TOP }, 8, 13, 2)
        strip = col().apply { setPadding(dp(8), dp(4), dp(8), 0); addView(statusT, LinearLayout.LayoutParams(-1, dp((24 * fs).toInt()))); addView(detailT, LinearLayout.LayoutParams(-1, dp((38 * fs).toInt()))); setOnClickListener { hintTap() } }
        root.addView(strip, lp())
        micSmall = MicButton(this).apply { setOnClickListener { micTap() } }
        root.addView(row().apply {
            addView(field(t("พิมพ์คุยก็ได้", "Or type here"), "send", t("ส่งข้อความ", "Send"), EditorInfo.IME_ACTION_SEND) { sendTyped() }.also { input = it.second }.first, LinearLayout.LayoutParams(0, dp(54), 1f))
            addView(micSmall, wrap(64, 64).apply { leftMargin = dp(12); rightMargin = dp(4) })
        }, LinearLayout.LayoutParams(-1, dp(70)).apply { topMargin = dp(4); bottomMargin = dp(4) })
        chatSig = ""; chatOn = true; chatMode(false); fillChat()
    }
    /** สลับ "ยังไม่ได้คุย" ↔ "คุยอยู่" */
    private fun chatMode(on: Boolean) {
        if (chatOn == on && ::micBtn.isInitialized && micBtn === (if (on) micSmall else micBig)) return
        chatOn = on; val a = if (on) View.VISIBLE else View.GONE; val b = if (on) View.GONE else View.VISIBLE
        bigBox?.visibility = b; chatSv?.visibility = a; strip?.visibility = a; micSmall.visibility = a
        micBtn = if (on) micSmall else micBig
    }
    /** ช่องพิมพ์ + ปุ่มส่ง (ยังไม่พิมพ์ = ไอคอนจางเฉยๆ) */
    private fun field(hint: String, ic: String, desc: String, ime: Int, go: () -> Unit): Pair<LinearLayout, EditText> {
        val e = EditText(this).apply {
            this.hint = hint; setSingleLine(); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); setTextColor(Ui.ink); setHintTextColor(Ui.faint); typeface = Ui.font(this@MainActivity)
            background = null; Ui.cursor(this); imeOptions = ime; setPadding(dp(18), 0, dp(6), 0)
            setOnEditorActionListener { _, a, ev -> if (a == ime || ev?.keyCode == KeyEvent.KEYCODE_ENTER) { go(); true } else false }
        }
        val icon = Ic(this, ic, Ui.off, 2.1f)
        val b = android.widget.FrameLayout(this).apply { contentDescription = desc; isClickable = true; setOnClickListener { if (e.text.isNullOrBlank()) e.requestFocus() else go() }; addView(icon, android.widget.FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)) }
        e.addTextChangedListener(object : android.text.TextWatcher {
            private var had = false
            override fun beforeTextChanged(x: CharSequence?, a: Int, b1: Int, c: Int) {}
            override fun onTextChanged(x: CharSequence?, a: Int, b1: Int, c: Int) {}
            override fun afterTextChanged(x: android.text.Editable?) { val has = !x.isNullOrBlank(); if (has != had) { had = has; b.background = if (has) st("work", 22) else null; icon.color = if (has) Ui.accent else Ui.off } }
        })
        val r = row().apply { background = st("ready", 27); setPadding(0, 0, dp(5), 0); addView(e, LinearLayout.LayoutParams(0, -1, 1f)); addView(b, wrap(44, 44)) }
        return r to e
    }
    /** วาดบทสนทนา: 30 ข้อความล่าสุด + ฟองสดระหว่างพูด · เลื่อนลงล่างสุดเสมอเมื่อมีข้อความใหม่ */
    private fun fillChat() {
        val box = chatBox ?: return
        val msgs = Chat.all(this).takeLast(30)
        val live = if (VoiceService.talking() && !VoiceService.turnDone) VoiceService.heard else ""
        val liveAi = if (VoiceService.talking() && !VoiceService.turnDone) VoiceService.said else typedSaid
        val sig = "${msgs.size}|${msgs.lastOrNull()?.at}|$live|$liveAi|${store.lang}|${Ui.key}|${box.hashCode()}|${System.currentTimeMillis() / 60_000 / 60}"
        if (sig == chatSig) return
        chatSig = sig; box.removeAllViews()
        val any = msgs.isNotEmpty() || live.isNotEmpty() || liveAi.isNotEmpty()
        chatMode(any); if (!any) return
        box.gravity = Gravity.BOTTOM
        fun bub(me: Boolean, s: String, now: Boolean) = tv(s, 15f, Ui.ink).apply {
            setPadding(dp(14), dp(8), dp(14), dp(9)); setTextIsSelectable(!now); maxWidth = (resources.displayMetrics.widthPixels * 0.72f).toInt()
            background = if (now) GradientDrawable().apply { cornerRadius = dpf(18f); setColor(Color.TRANSPARENT); setStroke(dp(1) + 1, Ui.act, dpf(4f), dpf(3f)) } else if (me) rounded(Ui.accentSoft, 18, Ui.withAlpha(Ui.accent, 70)) else rounded(Ui.card, 18, Ui.line)
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { gravity = if (me) Gravity.END else Gravity.START; topMargin = dp(7) }
        }
        val names = Voices.all(this).associate { it.id to it.name }; var lastW = ""
        // v3.5 เวลาข้างข้อความ + วันคั่น (เหมือนแอปแชททั่วไป) · ข้อความที่กำลังพูดยังไม่มีเวลา
        var day = ""
        fun at(m: Chat.Msg) = tv(ChatTime.clock(m.at), 11.5f, Ui.faint).apply { setSingleLine(); setPadding(dp(6), 0, dp(6), dp(3)) }
        fun line(m: Chat.Msg) = row().apply { isBaselineAligned = false; gravity = (if (m.me) Gravity.END else Gravity.START) or Gravity.BOTTOM
            val b = bub(m.me, m.text, false).apply { layoutParams = LinearLayout.LayoutParams(-2, -2) }; if (m.me) { addView(at(m)); addView(b) } else { addView(b); addView(at(m)) }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(7) } }
        for (m in msgs) { val dy = ChatTime.day(m.at, System.currentTimeMillis(), en()); if (dy != day) { day = dy; lastW = ""; box.addView(tv(dy, 12f, Ui.faint, 500).apply { gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12); bottomMargin = dp(2) } }) }
            if (m.me && m.who.isNotEmpty() && m.who != lastW) names[m.who]?.let { nm -> box.addView(tv(nm, 12.5f, Ui.faint).apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END; topMargin = dp(8); rightMargin = dp(8) } }) }; if (m.me) lastW = m.who; box.addView(line(m)) }
        if (live.isNotEmpty()) box.addView(bub(true, live, true))
        if (liveAi.isNotEmpty()) box.addView(bub(false, liveAi, true))
        chatSv?.post { chatSv?.fullScroll(View.FOCUS_DOWN) }
    }

    // ---------- v3.0 พิมพ์คุย: สมองและบทสนทนาเดียวกับตอนพูด (ตอบเป็นตัวหนังสือ) ----------
    private var backupWhy = ""
    private var typedLive: Live? = null; private var typedSaid = ""
    private fun askTyped(text: String) {
        Chat.add(this, true, text)
        if (VoiceService.talking() && VoiceService.me?.typed(text) == true) return
        setBusy(true); showLive(t("กำลังคิดคำตอบ", "Thinking"), "")
        typedLive?.let { if (!it.ended) { it.typed(text); return } }
        bg {
            val tp = Net.ensureAppTopic(store)
            h.post {
                var got = false
                Brain.userTurns++
                lateinit var l: Live
                l = Live(this, tp, object : Live.Cb {
                    override fun onState(s: String) {}
                    override fun onHeard(text: String) {}
                    override fun onSaid(text: String) { h.post { typedSaid = text; fillChat() } }
                    override fun onTool(name: String, args: org.json.JSONObject, reply: (org.json.JSONObject) -> Unit) { if (name == "meet_person") reply(org.json.JSONObject().put("ok", false).put("error", "This was typed, not spoken. Ask them to say it out loud.")) else Brain.run(this@MainActivity, name, args, "", reply) }
                    override fun onTurn(heard: String, said: String) { h.post { typedSaid = ""; if (said.isNotEmpty()) { got = true; backupWhy = ""; Chat.add(this@MainActivity, false, said); setBusy(false); show(t("สบายใจตอบแล้ว", "Sabaijai answered"), t("พิมพ์หรือแตะลูกไมค์คุยต่อได้เลย", "Type or tap the mic to go on")); refreshNow() } } }
                    override fun onEnd(why: String) { h.post {
                        if (typedLive === l) typedLive = null
                        typedSaid = ""; fillChat()
                        if (!got && busy) { Diag.log(this@MainActivity, "typed live failed: $why"); setBusy(false); fallbackWhy = why.removePrefix("error:"); run(text, false, true) }   // สายคุยใช้ไม่ได้ → ทางสำรองแบบถามครั้งเดียว
                    } }
                })
                l.textOnly = true; l.opening = text; typedLive = l; l.start()
            }
        }
    }

    // ---------- v3.0 หน้าเพลง: เครื่องเล่นเดียว เลือกว่าเล่นที่ไหน ----------
    private var moving = ""; private var queueBox: LinearLayout? = null; private var queueSig = ""; private var volBar: VolBar? = null; private var ppMode = ""; private var timeBox: View? = null; private var noTimeT: TextView? = null
    private lateinit var musIn: EditText; private var nextBtn: android.widget.FrameLayout? = null; private var nextKey = ""; private var prevKey = ""
    private fun where() = if (store.nowTitle.isNotEmpty() && store.nowWhere.isNotEmpty()) store.nowWhere else store.playAt
    private fun pcAsleep() = !PcHub.stale() && PcHub.state in listOf("off", "sleeping", "shuttingdown")
    private fun musicInto(root: LinearLayout) {
        val linked = store.topic.isNotEmpty(); val asleep = pcAsleep()
        // v3.7 แถวนี้ = เสียงเพลงออกที่ไหน (เดิมเขียน "มือถือ / คอมร้าน" ดูเหมือนเมนูล่าง)
        root.addView(row().apply { gravity = Gravity.CENTER; addView(Ic(this@MainActivity, "speaker", Ui.sub, 1.8f), wrap(16, 16)); addView(tv(t("เสียงเพลงออกที่", "Play the music on"), 13.5f, Ui.sub).apply { setSingleLine(); setPadding(dp(6), 0, 0, 0) }) }, lp(4))
        val sg = seg(listOf("phone" to t("ลำโพงมือถือ", "Phone speaker"), "pc" to t("ลำโพงคอม", "PC speaker")), where(), busy = moving) { movePlay(it) }
        if (!linked || asleep) (sg.getChildAt(1) as? LinearLayout)?.let { b -> if (where() != "pc") { b.background = st("dis", 13); (b.getChildAt(0) as? TextView)?.setTextColor(Ui.off) } }
        root.addView(sg, lp(6))
        val fc = root as? FitCol; val fk = resources.configuration.fontScale.coerceIn(1f, 1.5f)
        /** v3.8 ย่อได้ถึง lo เมื่อจอเตี้ย (หน้านี้เลื่อนไม่ได้) */
        fun give(v: View, lo: Float, hi: Float, wide: Boolean = false) { fc?.give(v, dpf(lo).toInt(), dpf(hi).toInt(), wide) }
        fun space() = View(this).let { root.addView(it, LinearLayout.LayoutParams(-1, dp(12), 1f)); give(it, 2f, 12f) }
        space()
        root.addView(row().apply {
            addView(android.widget.FrameLayout(this@MainActivity).apply {
                give(this, 72f, 108f, true)
                background = rounded(Ui.accentSoft, 22, Ui.line); clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
                addView(Ic(this@MainActivity, "music", Ui.accent, 1.7f), android.widget.FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER))
                artV = ImageView(this@MainActivity).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
                addView(artV, android.widget.FrameLayout.LayoutParams(-1, -1))
            }, wrap(108, 108))
            addView(col().apply {
                setPadding(dp(16), 0, 0, 0)
                nowT = tv("", 22f, Ui.ink, 500); addView(fit(nowT, 14, 22, 3), LinearLayout.LayoutParams(-1, dp((72 * fk).toInt()))); give(nowT, 48 * fk, 72 * fk)
                nowSub = tv("", 14f, Ui.sub, 500); addView(fit(nowSub, 10, 14, 2), LinearLayout.LayoutParams(-1, dp((38 * fk).toInt()))); give(nowSub, 24 * fk, 38 * fk)
            }, flex())
        })
        space()
        // เวลาเพลง: เส้นบางสีชมพู อยู่ใต้ชื่อเพลง (เฉพาะเพลงในมือถือ) · เพลงที่คอม = บอกว่าเลื่อนไม่ได้ · ใช้ที่เท่าเดิมทุกแบบ (ปุ่มไม่ขยับ)
        val tb = col(); timeBox = tb
        seek = android.widget.SeekBar(this).apply {
            max = 1000; contentDescription = t("ตำแหน่งในเพลง", "Song position"); setPadding(dp(8), 0, dp(8), 0)
            progressTintList = android.content.res.ColorStateList.valueOf(Ui.act); thumbTintList = android.content.res.ColorStateList.valueOf(Ui.act)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Ui.faint)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: android.widget.SeekBar?, v: Int, user: Boolean) { if (user) put(posT, fmt(Music.dur() * v / 1000)) }
                override fun onStartTrackingTouch(b: android.widget.SeekBar?) { seeking = true }
                override fun onStopTrackingTouch(b: android.widget.SeekBar?) { seeking = false; Music.p()?.seekTo(Music.dur() * (b?.progress ?: 0) / 1000) }
            })
        }
        tb.addView(seek, LinearLayout.LayoutParams(-1, dp(34)))
        tb.addView(row().apply {
            setPadding(dp(8), 0, dp(8), 0)
            posT = tv("", 13f, Ui.sub).apply { setSingleLine() }; durT = tv("", 13f, Ui.sub).apply { setSingleLine() }
            addView(posT, flex()); addView(durT)
        }, LinearLayout.LayoutParams(-1, dp(24)))
        noTimeT = tv("", 14f, Ui.sub).apply { gravity = Gravity.CENTER; fit(this, 10, 14, 2) }
        root.addView(android.widget.FrameLayout(this).apply { addView(tb, android.widget.FrameLayout.LayoutParams(-1, -1)); addView(noTimeT, android.widget.FrameLayout.LayoutParams(-1, -1)) }, LinearLayout.LayoutParams(-1, dp(60)))
        space()
        // ก่อนหน้า · เล่น/พัก · ต่อไป
        fun round(ic: String, size: Int, desc: String, click: () -> Unit) = android.widget.FrameLayout(this).apply {
            isClickable = true; contentDescription = desc; background = st("ready", size / 2); setOnClickListener { click() }
            addView(Ic(this@MainActivity, ic, Ui.ink, 2.1f), android.widget.FrameLayout.LayoutParams(dp(size * 2 / 5), dp(size * 2 / 5), Gravity.CENTER))
        }
        ctlBox = row().apply {
            gravity = Gravity.CENTER
            prevBtn = round("prev", 60, t("เพลงก่อนหน้า", "Previous song")) { musCtl("prev") }
            addView(prevBtn, wrap(60, 60))
            ppBtn = round("play", 78, t("พัก / เล่นต่อ", "Pause / play")) { musCtl(if (store.nowWhere == "pc") "pause" else if (Music.playing() || (!inApp() && Player.playing(this@MainActivity))) "pause" else "resume") }
            ppIc = (ppBtn as android.widget.FrameLayout).getChildAt(0) as Ic; ppMode = ""
            addView(ppBtn, wrap(78, 78).apply { leftMargin = dp(28); rightMargin = dp(28) }); give(ppBtn, 64f, 78f, true)
            nextBtn = round("next", 60, t("เพลงต่อไป", "Next song")) { musCtl("next") }; nextKey = ""; prevKey = ""
            addView(nextBtn!!, wrap(60, 60))
        }
        root.addView(ctlBox)
        space()
        queueBox = col(); queueSig = ""
        root.addView(queueBox, LinearLayout.LayoutParams(-1, dp(118))); give(queueBox!!, 112f, 118f)
        space()
        // ความดัง: แท่งหนาสีม่วงล่างสุด ลากได้ มีชื่อบอกว่าเสียงของเครื่องไหน
        volBar = VolBar(this).apply { onSet = { v, end -> setVol(v, end) } }
        root.addView(volBar, LinearLayout.LayoutParams(-1, dp(56))); give(volBar!!, 48f, 56f)
        root.addView(field(t("พิมพ์ชื่อเพลงหรือศิลปิน", "Type a song or artist"), "play", t("เล่นเพลงนี้", "Play this song"), EditorInfo.IME_ACTION_SEARCH) {
            val q = musIn.text.toString().trim()
            if (q.isNotEmpty() && !busy) { musIn.setText(""); (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(musIn.windowToken, 0); exec(Cmd("play", q, store.playAt), false) }
            else if (busy) Toast.makeText(this, t("รอสักครู่ กำลังทำคำสั่งก่อนหน้า ข้อความยังอยู่ในช่อง", "One moment, still on the last command. Your text is kept"), Toast.LENGTH_SHORT).show()
        }.also { musIn = it.second }.first.also { give(it, 48f, 54f) }, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(8); bottomMargin = dp(4) })
    }
    // ---------- v3.2 ความดัง (มือถือ = ตั้งทันทีตามนิ้ว · คอมร้าน = ส่งตอนปล่อยนิ้ว) ----------
    private fun phoneVol(): Int { val am = getSystemService(AUDIO_SERVICE) as android.media.AudioManager; val s = android.media.AudioManager.STREAM_MUSIC; return Math.round(am.getStreamVolume(s) * 100f / am.getStreamMaxVolume(s).coerceAtLeast(1)) }
    private fun setVol(v: Int, end: Boolean) {
        if (where() == "pc") { if (end) PcHub.pcVolume(v); return }
        val am = getSystemService(AUDIO_SERVICE) as android.media.AudioManager; val s = android.media.AudioManager.STREAM_MUSIC; val max = am.getStreamMaxVolume(s)
        val old = am.getStreamVolume(s); var n = Math.round(v * max / 100f)
        if (end && n == old && v != phoneVol() && Math.abs(v - phoneVol()) >= 4) n = (old + if (v > phoneVol()) 1 else -1).coerceIn(0, max)   // แตะทีละขั้น: มือถือมีแค่ $max ระดับ → ขยับอย่างน้อย 1 ระดับ
        try { if (n != old) am.setStreamVolume(s, n, 0) } catch (e: SecurityException) { Toast.makeText(this, t("มือถืออยู่ในโหมดห้ามรบกวน ปรับเสียงไม่ได้", "Do Not Disturb is on, can't change the volume"), Toast.LENGTH_SHORT).show() }
        if (end) paintVol()
    }
    private fun paintVol() {
        val b = volBar ?: return
        if (where() == "pc") {
            b.label = t("เสียงคอมร้าน", "Shop PC volume"); val asleep = pcAsleep(); b.usable = !asleep && store.topic.isNotEmpty(); b.wait = PcHub.volWait; b.v = PcHub.pcVol
            b.word = when { asleep -> t("คอมหลับอยู่", "PC asleep"); System.currentTimeMillis() - PcHub.volFailAt < 6000 -> t("คอมไม่ตอบ", "No answer"); PcHub.pcVol >= 0 -> ""; PcHub.volWait -> t("กำลังถาม", "Asking"); else -> t("แตะเพื่อถาม", "Tap to ask") }
            b.setOnClickListener { if (!asleep) PcHub.pcVolume(-1) else Toast.makeText(this, t("คอมหลับอยู่ ปลุกคอมก่อนที่หน้าคอมร้าน", "The PC is asleep. Wake it on the Shop PC page"), Toast.LENGTH_SHORT).show() }
            // เปิดหน้านี้แล้วยังไม่รู้/ค่าเก่ากว่า 10 นาที → ถามคอมเอง (ไม่รัว)
            val n = System.currentTimeMillis()
            if (b.usable && visible && !PcHub.volWait && PcHub.state == "on" && n / 1000 - PcHub.pcVolAt > 600 && n - volAsk > 60_000) { volAsk = n; PcHub.pcVolume(-1) }
        } else { b.label = t("เสียงมือถือ", "Phone volume"); b.usable = true; b.wait = false; b.word = ""; b.setOnClickListener(null); b.isClickable = true; b.v = phoneVol() }
    }
    private var volAsk = 0L
    internal fun volForTest() = volBar
    /** เลือก "เล่นที่": มีเพลงอยู่ = ย้ายเพลงไปเล่นที่นั่น · ไม่มีเพลง = เพลงต่อไปเล่นที่นั่น */
    private fun movePlay(to: String) {
        if (moving.isNotEmpty() || busy) return
        if (to == "pc") {
            if (store.topic.isEmpty()) { Toast.makeText(this, t("เชื่อมคอมร้านก่อน ที่หน้าคอมร้าน", "Link the shop PC first, on the Shop PC page"), Toast.LENGTH_LONG).show(); return }
            if (pcAsleep()) { Toast.makeText(this, t("คอมหลับอยู่ ปลุกคอมก่อนที่หน้าคอมร้าน", "The PC is asleep. Wake it on the Shop PC page"), Toast.LENGTH_LONG).show(); return }
        }
        store.playAt = to
        val q = store.nowTitle
        if (q.isEmpty() || store.nowWhere == to) { rebuild(); return }
        moving = to
        if (to == "pc") { if (inApp()) Music.p()?.pause() else Player.key(this, KeyEvent.KEYCODE_MEDIA_PAUSE) } else if (PcHub.pcPlaying || !PcHub.pcPlayKnown) PcHub.pcMusic("pause")
        exec(Cmd("play", q, to), false); rebuild()
    }
    /** v2.61 ปุ่มการ์ดเพลง: ไม่มีเพลง = บอกวิธีเปิดเพลง · เพลงที่คอม = สั่งผ่านสถานะคอมร้าน (ปุ่มขึ้นกำลังสั่ง/ไม่ตอบ) · กันกดรัว */
    private var lastMusTap = 0L
    private fun musCtl(what: String) {
        val n = System.currentTimeMillis(); if (n - lastMusTap < 450) return; lastMusTap = n
        if (store.nowTitle.isEmpty() && !Music.active()) { Toast.makeText(this, t("ยังไม่มีเพลง — แตะไมค์แล้วพูด “เปิดเพลง…” หรือพิมพ์ชื่อเพลง", "Nothing playing — tap the mic and say “play …” or type a song"), Toast.LENGTH_SHORT).show(); return }
        if (store.nowWhere == "pc") {
            if (what == "prev") { Toast.makeText(this, t("คอมร้านย้อนเพลงไม่ได้ — ทำได้: หยุด ต่อไป ดังขึ้น เบาลง", "The PC can't go back a song"), Toast.LENGTH_SHORT).show(); return }
            if (store.topic.isEmpty()) { exec(Cmd(what), false); return }
            val st = PcHub.state
            if (!PcHub.stale() && (st == "off" || st == "sleeping")) { Toast.makeText(this, t("คอมหลับอยู่ — ปลุกคอมก่อน", "The PC is asleep — wake it first"), Toast.LENGTH_SHORT).show(); return }
            if (PcHub.musWait) { Toast.makeText(this, t("กำลังสั่งคอมอยู่ รอสักครู่", "Still waiting for the PC"), Toast.LENGTH_SHORT).show(); return }
            PcHub.pcMusic(when (what) { "quieter" -> "down"; "louder" -> "up"; "resume" -> "pause"; else -> what }); refreshNow(); return
        }
        exec(Cmd(what), false)
    }
    /** ข้อความผู้ช่วยยาวเกินช่อง → แตะอ่านเต็ม */
    private fun fullText() {
        val a = stTitle; val b = stDetail; val s = (a + "\n\n" + b).trim(); if (s.isEmpty()) return
        // ปิดหน้าต่างแบบไหนก็ตาม = อ่านแล้ว → ข้อความหายจากหน้าคุยทันที (เดิมปิดแค่หน้าต่าง ข้อความค้าง)
        dialog().setMessage(s).setPositiveButton(t("เข้าใจแล้ว", "Got it"), null).setOnDismissListener { if (stTitle == a && stDetail == b && !stLive) { idleText(); paint() } }.show()
    }

    // ---------- ใช้ AI ไปเท่าไหร่ (v3.10 รวมตัวเลข Claude + โควตาผู้ช่วยไว้หน้าเดียว) ----------
    private fun aiInto(root: LinearLayout) {
        val c = card()
        clS = tv("–", 20f, Ui.on, 600); clW = tv("–", 20f, Ui.warn, 600)
        clMS = Meter(this); clMW = Meter(this)
        c.addView(row().apply { addView(tv(t("Claude รอบนี้ (5 ชม.)", "Claude, this session (5 h)"), 16f), flex()); addView(clS) })
        c.addView(clMS, LinearLayout.LayoutParams(-1, dp(10)).apply { topMargin = dp(8); bottomMargin = dp(16) })
        c.addView(row().apply { addView(tv(t("Claude สัปดาห์นี้", "Claude, this week"), 16f), flex()); addView(clW) })
        c.addView(clMW, LinearLayout.LayoutParams(-1, dp(10)).apply { topMargin = dp(8); bottomMargin = dp(12) })
        claudeT = tv("", 13f, Ui.sub).apply { minLines = 2; setOnClickListener { claudeNow() } }
        c.addView(claudeT)
        root.addView(c)
        val l = list()
        add(l, item("clock", t("ผู้ช่วยเสียง (Gemini)", "Voice assistant (Gemini)"), null, chev()) { quotaDialog() })
        add(l, item("user", t("บัญชี claude.ai", "claude.ai account"), null, if (ClaudeUsage.loggedIn()) trailT(t("ล็อกอินแล้ว", "Signed in"), Ui.on) else trailT(t("ล็อกอิน", "Sign in"))) { if (ClaudeUsage.loggedIn()) claudeLogoutAsk() else startActivity(Intent(this, ClaudeLogin::class.java)) })
        root.addView(l)
        paintClaude()
    }
    /** ตั้งค่า › บอร์ดที่ร้าน › ตัวเลข Claude บนจอ */
    private fun claudeBoardInto(root: LinearLayout) {
        val l = list()
        add(l, item("send", t("โชว์ตัวเลข Claude บนจอ", "Show Claude usage on the board"), null, tog(store.claudeOn, t("ส่งตัวเลข Claude ไปที่บอร์ด", "Send Claude usage to the board")) { setClaude(it) }))
        add(l, item("show", t("เปิดหน้าตัวเลขที่บอร์ดเลย", "Open that page on the board now"), t("ปัดขวาที่บอร์ดเพื่อกลับ", "Swipe right on the board to go back"), trailT(t("โชว์เลย", "Show"))) { boardClaudePage() })
        add(l, item("palette", t("สีของตัวเลข", "Number colors"), clThemeNames()[(store.clTheme - 1).coerceIn(0, 3)], chev()) { clThemeDialog() })
        root.addView(l); pc.dimWhenDown(l)
    }

    // ---------- ตั้งค่า ----------
    /** v3.8 สีของแอป: วงกลมสี 6 วง (ไม่มีชื่อ) + วงสีรุ้งเลือกเอง · ปุ่มมืด/สว่างปุ่มเดียว กว้างคงที่ — แตะแล้วทุกหน้าเปลี่ยนพร้อมกัน */
    internal fun ownColor() = Pal(Ui.dark, store.ownHue.coerceIn(0, 359), Tone.OWN_C, store.ownSat, store.ownLum).solid
    private fun colorInto(root: LinearLayout) {
        val c = card().apply { setPadding(dp(14), dp(12), dp(14), dp(10)) }
        c.addView(row().apply {
            addView(Ic(this@MainActivity, "palette", Ui.sub, 2f), wrap(22, 22))
            addView(tv(t("สีของแอป", "App color"), 15.5f).apply { setPadding(dp(12), 0, dp(8), 0) }, flex())
            addView(row().apply {
                gravity = Gravity.CENTER; isClickable = true; background = st("ready", 14); setPadding(dp(10), 0, dp(10), 0)
                addView(Ic(this@MainActivity, if (Ui.dark) "moon" else "sun", Ui.accent, 2f), wrap(20, 20))
                addView(fit(tv(if (Ui.dark) t("มืด", "Dark") else t("สว่าง", "Light"), 14f, Ui.ink, 500).apply { gravity = Gravity.CENTER; setPadding(dp(6), 0, 0, 0) }, 10, 14), LinearLayout.LayoutParams(0, dp(26), 1f))
                contentDescription = if (Ui.dark) t("ตอนนี้มืด แตะเพื่อเปลี่ยนเป็นสว่าง", "Dark now, tap for light") else t("ตอนนี้สว่าง แตะเพื่อเปลี่ยนเป็นมืด", "Light now, tap for dark")
                setOnClickListener { flipDark() }
            }, wrap(104, 46))
        })
        c.addView(row().apply {
            for (i in 0..Tone.OWN) { val on = store.color == i; val p = Tone.PRESETS.getOrNull(i)
                addView(ColorDot(this@MainActivity, i, store.ownHue, on, ownColor()).apply {
                    contentDescription = (if (p != null) t("สี${p.th}", p.en) else t("เลือกสีเอง", "Pick your own color")) + if (on) t(" (กำลังใช้อยู่)", " (in use)") else ""
                    setOnClickListener { if (p != null) { if (!on) { store.color = i; rebuild() } } else wheel.open() }
                }, LinearLayout.LayoutParams(0, dp(48), 1f)) }
        }, lp(8))
        root.addView(c)
    }
    internal val wheel by lazy { ColorSheet(this) }
    /** กดสลับ: ตรงกับมือถืออยู่แล้ว = กลับไป "ตามมือถือ" (มือถือเปลี่ยนมืด/สว่างเอง แอปเปลี่ยนตาม) */
    private fun flipDark() {
        val want = !Ui.dark; val phone = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        store.theme = if (want == phone) "auto" else if (want) "dark" else "light"; rebuild()
    }
    internal fun flipDarkForTest() = flipDark()
    /** เลื่อนหน้านี้ได้อีกกี่พิกเซล (0 = ล็อกพอดีจอ) */
    internal fun scrollRangeForTest() = scroller?.range() ?: -1
    internal fun setColorForTest(i: Int, own: Int = -1) { store.color = i; if (own >= 0) store.ownHue = own; rebuild() }

    // ---------- v3.10 ตั้งค่า = เมนู 5 เรื่อง จบในจอเดียว แตะแล้วเปิดเป็นหน้าของเรื่องนั้น (เดิมกาง/พับกลางหน้ายาว กดแล้วจอกระโดด — Arak 30/12/2026) ----------
    /** หน้าย่อยที่เปิดอยู่ ("" = เมนูตั้งค่า) */
    private var sub = ""; private var backing = false; private val pageY = HashMap<String, Int>(); private var backV: View? = null; private var menuBdT: TextView? = null
    private fun subTitle(k: String) = when (k) { "voice" -> t("ผู้ช่วยเสียง", "Voice assistant"); "app" -> t("แอปและอัปเดต", "App and updates"); "board" -> t("บอร์ดที่ร้าน", "Shop board"); "show" -> t("ภาพพักจอ", "Screen saver"); "claude" -> t("ตัวเลข Claude บนจอ", "Claude usage on the board"); "ai" -> t("ใช้ AI ไปเท่าไหร่", "AI usage"); else -> t("ช่วยเหลือ", "Help") }
    internal fun openSub(k: String) { pageY[builtTab] = scroller?.scrollY ?: 0; sub = k; rebuild() }
    internal fun goBack() { sub = if (sub == "show" || sub == "claude") "board" else ""; backing = true; rebuild() }
    @Deprecated("Deprecated in Java") override fun onBackPressed() { if (store.tab == "set" && sub.isNotEmpty()) goBack() else @Suppress("DEPRECATION") super.onBackPressed() }
    /** ค่าปัจจุบัน + ลูกศร (ด้านขวาของแถวที่เปิดหน้าต่อ) */
    internal fun more(s: String, color: Int = Ui.accent): LinearLayout = row().apply { addView(trailT(s, color)); addView(chev()) }
    /** สถานะบอร์ดในเมนู เปลี่ยนตามจริงโดยไม่ต้องวาดหน้าใหม่ */
    internal fun paintMenuBoard() { val v = menuBdT ?: return; val (s, c) = pc.boardState(); put(v, s); v.setTextColor(c) }

    private fun settingsInto(root: LinearLayout) {
        colorInto(root)
        val l = list()
        fun menu(ic: String, k: String, trail: View) = add(l, item(ic, subTitle(k), null, trail) { openSub(k) }.apply { minimumHeight = dp(68); gravity = Gravity.CENTER_VERTICAL })
        menu("mic", "voice", chev())
        menu("download", "app", if (newVer != null) more(t("มีรุ่นใหม่ v$newVer", "New: v$newVer")) else more("v${Proto.VERSION}", Ui.sub))
        val (bs, bc) = pc.boardState(); menu("chip", "board", more(bs, bc).also { menuBdT = it.getChildAt(0) as TextView })
        menu("clock", "ai", chev())
        menu("help", "help", chev())
        root.addView(l)
    }
    private fun voiceInto(root: LinearLayout) {
        val va = list()
        add(va, item("wave", t("เสียงผู้ช่วย", "Assistant voice"), null, null, seg(listOf("f" to t("ผู้หญิง", "Female"), "m" to t("ผู้ชาย", "Male")), store.voice) { store.voice = it; rebuild() }))
        add(va, item("headset", t("ปุ่มหูฟัง / พวงมาลัย", "Headset / wheel button"), t("กด 2 ครั้ง เรียกผู้ช่วย", "Press twice to call the assistant"), tog(store.buttons, t("ปุ่มหูฟัง", "Headset button")) { setButtons(it) }))
        add(va, item("car", t("ทักเมื่อขึ้นรถ", "Greet me in the car"), t("ต่อบลูทูธรถแล้วทักก่อน", "When the car Bluetooth connects"), tog(store.greet && btOk(), t("ทักเมื่อขึ้นรถ", "Greet in the car")) { setGreet(it) }))
        val wakeOn = store.wake && Wake.ready(this)
        add(va, item("mic", t("เรียก “สบายใจ” ได้ตลอด", "Say “Sabaijai” any time"), wakeSub(),
            tog(wakeOn, t("เรียก สบายใจ ได้ตลอด", "Wake word")) { setWake(it) }) { wakeDialog() })
        wakeSubT = lastSub
        val ov = Apps.overlayOk(this)
        add(va, item("grid", t("เปิดแอปอื่นให้ได้ทุกที่", "Open other apps from anywhere"), if (ov) t("เช่น “สบายใจ นำทางไปเซ็นทรัล”", "e.g. “Sabaijai, navigate to Central”") else t("เปิดสวิตช์ แล้วอนุญาตให้สบายใจแสดงทับแอปอื่น", "Turn on, then allow Sabaijai to appear on top"),
            tog(ov, t("เปิดแอปอื่นให้ได้ทุกที่", "Open other apps")) { try { startActivity(Apps.overlaySettings(this)) } catch (_: Exception) {}; rebuild() }))
        add(va, item("user", t("ใครพูดอยู่", "Who is talking"), voices.sub(), chev()) { voices.open() })
        val n = Mem.all(this).size
        add(va, item("sparkle", t("เรื่องที่ผู้ช่วยจำไว้", "What the assistant remembers"), if (n == 0) t("ยังไม่มี", "Nothing yet") else t("จำไว้ $n เรื่อง", "$n saved"), chev()) { memDialog() })
        add(va, item("chat", t("ล้างบทสนทนา", "Clear the conversation"), null, chev()) { clearChatAsk() })
        root.addView(va)
    }
    private fun appInto(root: LinearLayout) {
        val g = list()
        add(g, item("globe", t("ภาษา", "Language"), null, null, seg(listOf("th" to "ไทย", "en" to "English"), store.lang) { store.lang = it; rebuild() }))
        add(g, item("music", t("เพลงในมือถือเล่นด้วย", "Phone music plays in"), null, null, seg(listOf("app" to t("สบายใจ", "Sabaijai"), "ytm" to "YT Music"), store.playWith) { store.playWith = it; rebuild() }))
        add(g, item("pc", t("เชื่อมคอมร้าน", "Shop PC link"), null, if (store.topic.isEmpty()) trailT(t("ยังไม่เชื่อม", "Not linked")) else trailT("● " + t("เชื่อมแล้ว", "Linked"), Ui.on)) { pcDialog() })
        val upd = item("download", t("เช็กอัปเดต", "Check for updates"), t("ตอนนี้ v${Proto.VERSION}", "Now v${Proto.VERSION}"), trailT(t("เช็กเลย", "Check"))) { if (newVer != null) update() else checkUpdate(true) }
        updRowT = lastTitle!!
        add(g, upd)
        add(g, item("sparkle", t("มีอะไรใหม่", "What's new"), null, chev()) { changelog() })
        root.addView(g)
    }
    private fun helpInto(root: LinearLayout) {
        val hp = list()
        add(hp, item("help", t("วิธีใช้", "How to use"), null, chev()) { howTo() })
        add(hp, item("doc", t("ส่งบันทึกให้ Claude ช่วยแก้", "Send logs to Claude"), t("ไม่ส่งเสียง", "Never audio"), tog(store.diag, t("ส่งบันทึก", "Send logs")) { store.diag = it }))
        add(hp, item("link", t("หน้าโหลดแอป", "Download page"), null, chev()) { open(Proto.PAGE) })
        root.addView(hp)
        val un = list(); add(un, item("trash", t("ถอนการติดตั้งแอปนี้", "Uninstall this app"), null, null, titleColor = Ui.danger) { uninstall() }); root.addView(un)
    }
    internal val voices by lazy { VoicesUi(this) }
    internal fun rebuildUi() = rebuild()
    internal fun askMic() = requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), RQ_MIC_READY)
    /** เรื่องที่จำไว้: ดูครบทุกเรื่อง ลบทีละเรื่องได้ */
    private fun memDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(6), dp(22), dp(6)) }
        fun fill() {
            box.removeAllViews(); val l = Mem.all(this); val more = Voices.all(this).filter { it.kind == "adult" && Mem.all(this, it.id).isNotEmpty() }
            if (l.isEmpty() && more.isEmpty()) box.addView(tv(t("ยังไม่ได้จำเรื่องอะไร\nบอกผู้ช่วยได้เลย เช่น “จำไว้ว่าชอบเพลงร็อกไทยยุค 2000”", "Nothing remembered yet.\nJust say, e.g. “remember that I like 2000s Thai rock”"), 14.5f, Ui.sub))
            for (f in l) box.addView(row().apply { minimumHeight = dp(48); addView(tv(f, 15f, Ui.ink), flex()); addView(tv(t("ลบ", "Delete"), 14.5f, Ui.danger, 500).apply { gravity = Gravity.CENTER; minWidth = dp(56); minHeight = dp(48); setOnClickListener { Mem.remove(this@MainActivity, f); fill() } }) })
            for (p in more) { box.addView(tv(t("เรื่องของ ", "About ") + p.name, 13f, Ui.faint, 500).apply { setPadding(0, dp(12), 0, 0) })
                for (f in Mem.all(this, p.id)) box.addView(row().apply { minimumHeight = dp(48); addView(tv(f, 15f, Ui.ink), flex()); addView(tv(t("ลบ", "Delete"), 14.5f, Ui.danger, 500).apply { gravity = Gravity.CENTER; minWidth = dp(56); minHeight = dp(48); setOnClickListener { Mem.remove(this@MainActivity, f, p.id); fill() } }) }) }
        }
        fill()
        dialog().setTitle(t("เรื่องที่ผู้ช่วยจำไว้", "What the assistant remembers")).setView(ScrollView(this).apply { addView(box) }).setPositiveButton(t("ปิด", "Close")) { _, _ -> rebuild() }.show()
    }
    private fun clearChatAsk() {
        dialog().setTitle(t("ล้างบทสนทนาทั้งหมดไหม", "Clear the whole conversation?")).setMessage(t("ข้อความในหน้าคุยจะหาย เอากลับไม่ได้ เรื่องที่ผู้ช่วยจำไว้ยังอยู่", "The messages on the Talk page are removed for good. Remembered facts stay."))
            .setPositiveButton(t("ล้างบทสนทนา", "Clear")) { _, _ -> typedLive?.stop(); Chat.clear(this) }.setNegativeButton(t("เก็บไว้", "Keep"), null).show()
    }
    /** การใช้ Claude จริงของบัญชีที่ล็อกอินไว้ เป็นภาษาคน */
    private fun claudeLine(): String {
        if (!ClaudeUsage.loggedIn()) return t("Claude: ยังไม่ได้ล็อกอิน claude.ai ในแอปนี้ เปิดได้ที่ ตั้งค่า › ใช้ AI ไปเท่าไหร่ › บัญชี claude.ai", "Claude: not signed in. Go to Settings › AI usage › claude.ai account")
        val j = try { org.json.JSONObject(store.claudeLast) } catch (e: Exception) { null } ?: return t("Claude: ยังอ่านตัวเลขไม่ได้ ลองแตะ \"ดูใหม่\"", "Claude: no numbers yet, tap Refresh")
        fun n(k: String) = if (j.isNull(k)) "-" else "${j.optInt(k)}%"
        val at = java.text.SimpleDateFormat("d/M HH:mm", java.util.Locale.US).format(java.util.Date(j.optLong("at") * 1000))
        return t("Claude (แพ็กเกจของคุณ)\nรอบ 5 ชั่วโมงนี้ใช้ไป ${n("s")}\nสัปดาห์นี้ใช้ไป ${n("w")}\nอ่านเมื่อ $at", "Claude (your plan)\nThis 5-hour session: ${n("s")} used\nThis week: ${n("w")} used\nRead $at")
    }
    private fun quotaDialog() {
        val v = tv(lastAiStat.ifEmpty { t("กำลังดู ใช้เวลาไม่กี่วินาที", "Checking, takes a few seconds") }, 14f, Ui.ink).apply { setPadding(dp(22), dp(8), dp(22), dp(8)); setTextIsSelectable(true) }
        dialog().setTitle(t("ใช้ AI ไปเท่าไหร่", "AI usage")).setView(ScrollView(this).apply { addView(v) })
            .setPositiveButton(t("ปิด", "Close"), null).setNeutralButton(t("ดูใหม่", "Refresh"), null).show().also { d ->
                d.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener { loadAiStat(v) }
            }
        loadAiStat(v)
    }
    private lateinit var clS: TextView; private lateinit var clW: TextView; private lateinit var clMS: Meter; private lateinit var clMW: Meter
    private lateinit var ppIc: Ic; private lateinit var ppBtn: View
    /** ปุ่มไอคอนกลม (ไม่มีพื้น) */
    internal fun icBtn(ic: String, desc: String, size: Int, click: () -> Unit) = android.widget.FrameLayout(this).apply {
        isClickable = true; contentDescription = desc; background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Ui.withAlpha(Ui.ink, 40)), null, null)
        addView(Ic(this@MainActivity, ic, Ui.ink, 2.1f), android.widget.FrameLayout.LayoutParams(dp(size / 2), dp(size / 2), Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        setOnClickListener { click() }
    }
    private fun rebuild() { build() }
    private var frame: android.widget.FrameLayout? = null; private var builtTab = ""
    /** แถบล่าง: กว้างเต็ม 72dp อยู่กับที่ ชื่อทุกแท็บโชว์ตลอด */
    private fun navBar(cur: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; setPadding(dp(6), dp(6), dp(6), dp(8))
        background = android.graphics.drawable.LayerDrawable(arrayOf<android.graphics.drawable.Drawable>(android.graphics.drawable.ColorDrawable(Ui.line), android.graphics.drawable.ColorDrawable(Ui.nav))).apply { setLayerInset(1, 0, dp(1), 0, 0) }
        clipChildren = false; navDots.clear()
        for ((k, ic, l) in listOf(Triple("home", "chat", t("คุย", "Talk")), Triple("mus", "music", t("เพลง", "Music")), Triple("pc", "pc", t("คอมร้าน", "Shop PC")), Triple("set", "sliders", t("ตั้งค่า", "Settings")))) {
            val on = k == cur
            addView(col().apply {
                gravity = Gravity.CENTER; isClickable = true; contentDescription = l + if (on) t(" (กำลังเปิดอยู่)", " (open)") else ""
                addView(android.widget.FrameLayout(this@MainActivity).apply {
                    if (on) background = st("act", 16)
                    addView(Ic(this@MainActivity, ic, if (on) Ui.actInk else Ui.sub, 2.1f), android.widget.FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
                    // จุดชมพู = หน้านั้นมีอะไรกำลังทำงานอยู่
                    addView(View(this@MainActivity).apply { background = rounded(Ui.act, 5); visibility = View.INVISIBLE; navDots[k] = this }, android.widget.FrameLayout.LayoutParams(dp(9), dp(9), Gravity.TOP or Gravity.END).apply { rightMargin = dp(9); topMargin = dp(2) })
                }, wrap(60, 32))
                addView(tv(l, 12.5f, if (on) Ui.ink else Ui.faint, 500).apply { setSingleLine(); gravity = Gravity.CENTER; setPadding(0, dp(3), 0, 0); if (resources.configuration.fontScale > 1.2f) { includeFontPadding = false; setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f) } }, LinearLayout.LayoutParams(-1, -2))
                setOnClickListener { if (store.tab != k) { store.tab = k; rebuild() } else if (sub.isNotEmpty()) { sub = ""; rebuild() } }
            }, LinearLayout.LayoutParams(0, -1, 1f))
        }
        paintNav()
    }
    private val navDots = HashMap<String, View>()
    private fun paintNav() {
        val playing = if (store.nowWhere == "pc") PcHub.pcPlayKnown && PcHub.pcPlaying && store.nowTitle.isNotEmpty() else Music.playing() || (!inApp() && store.nowTitle.isNotEmpty() && Player.playing(this))
        for ((k, v) in navDots) {
            val live = k != store.tab && when (k) { "home" -> VoiceService.talking() || busy; "mus" -> playing; "pc" -> PcHub.pending != null && PcHub.pending != "status" || PcHub.pendNow().shut != null || PcHub.scrWait == "setting"; else -> newVer != null }
            val vis = if (live) View.VISIBLE else View.INVISIBLE; if (v.visibility != vis) v.visibility = vis
        }
    }
    /** ชุดทดสอบ: หาข้อความที่ตกขอบ/โดนตัด/ทับกัน ในหน้าที่เปิดอยู่ */
    internal fun overflowForTest(): List<String> {
        val out = ArrayList<String>(); val root = frame ?: return out; val W = root.rootView.width; val rects = ArrayList<Pair<android.graphics.Rect, String>>()
        // บทสนทนาที่เลื่อนพ้นกรอบไปแล้ว ไม่นับ (กล่องเราตั้งไม่ให้ตัดขอบ ระบบเลยบอกว่ายังเห็นอยู่)
        fun inChat(v: View, r: android.graphics.Rect): Boolean { var p: android.view.ViewParent? = v.parent; while (p != null && p !== chatSv) p = p.parent; if (p == null) return true
            val c = android.graphics.Rect(); return chatSv?.getGlobalVisibleRect(c) == true && r.intersect(c) }
        fun walk(v: View, inPage: Boolean) {
            if (v.visibility != View.VISIBLE || v.width == 0) return
            if (v is TextView && v.text.isNotEmpty() || v is EditText) { v as TextView
                val loc = IntArray(2); v.getLocationInWindow(loc); val s = v.text.toString().replace("\n", "/").take(40)
                if (loc[0] < 0 || loc[0] + v.width > W) out += "ออกนอกจอ [$s] x=${loc[0]} w=${v.width} จอ=$W"
                val room = v.width - v.compoundPaddingLeft - v.compoundPaddingRight; val l = v.layout
                if (v is EditText && v.text.isEmpty()) { if (v.paint.measureText(v.hint?.toString() ?: "") > room + 2) out += "คำใบ้โดนตัด [${v.hint}]" }
                else if (l != null) {
                    for (i in 0 until l.lineCount) { if (l.getEllipsisCount(i) > 0) { out += "ตัดท้าย [$s]"; break }; if (l.getLineMax(i) > room + dp(2)) { out += "กว้างเกินช่อง [$s] ${l.getLineMax(i).toInt()}>$room"; break } }
                    if (l.height > v.height - v.compoundPaddingTop - v.compoundPaddingBottom + dp(3)) out += "สูงเกินช่อง [$s] ${l.height}>${v.height}"
                    if (v.maxLines in 1 until l.lineCount) out += "บรรทัดหาย [$s]"
                }
                val seen = android.graphics.Rect(); if (inPage && v.getGlobalVisibleRect(seen) && inChat(v, seen)) rects += seen to s
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), inPage)
        }
        for (i in 0 until root.childCount) walk(root.getChildAt(i), root.getChildAt(i) === scroller)
        for (i in rects.indices) for (j in i + 1 until rects.size) { val r = android.graphics.Rect(rects[i].first); if (r.intersect(rects[j].first) && r.width() > dp(4) && r.height() > dp(4)) out += "ทับกัน [${rects[i].second}] × [${rects[j].second}]" }
        return out
    }
    internal var lookForTest: Triple<String, String, String>? = null
    internal fun paintForTest() = paint()
    /** (รูปลูกไมค์, คำบอกสถานะ, บรรทัดล่าง, เห็นอยู่บนจอไหม) */
    internal fun micForTest() = listOf(micBtn.mode, (if (chatOn) statusT else statusBig).text.toString(), (if (chatOn) detailT else detailBig).text.toString(), "" + (if (chatOn) statusT else statusBig).isShown)
    internal fun hintTapForTest() = hintTap()
    internal fun show0ForTest() { idleText(); paint() }
    internal fun chatTextForTest(): List<String> { val o = ArrayList<String>(); fun w(v: View) { if (v is TextView) o += v.text.toString() else if (v is ViewGroup) for (i in 0 until v.childCount) w(v.getChildAt(i)) }; chatBox?.let { w(it) }; return o }
    internal fun chatForTest() = Triple(chatSv?.height ?: 0, micBtn.width, frame?.height ?: 0)
    internal fun rowYForTest(text: String): Int { fun f(v: View): View? = if (v is TextView && v.text.toString() == text) v else if (v is ViewGroup) (0 until v.childCount).firstNotNullOfOrNull { f(v.getChildAt(it)) } else null
        val v = scroller?.let { f(it) } ?: return -1; val l = IntArray(2); v.getLocationOnScreen(l); return l[1] }
    internal fun scrollForTest(y: Int) { scroller?.scrollTo(0, y) }
    fun setTabForTest(k: String) { sub = ""; store.tab = k; rebuild() }
    internal fun subForTest(k: String) { store.tab = "set"; sub = k; rebuild() }
    internal fun subNow() = sub
    internal fun backForTest() = backV
    /** สร้างหน้าใหม่หลังกดเลือก (รอให้ปุ่มกดเสร็จก่อน) */
    internal fun rebuildSoon() { h.post { rebuild() } }
    /** เพิ่งเชื่อมคอมร้าน → สร้างหน้าใหม่ + เริ่มฟังสถานะ */
    internal fun linkedNow() {
        rebuild(); pc.start()
        show(t("เชื่อมกับคอมร้านแล้ว ✓", "Linked to the shop PC ✓"), t("ปลุก/ให้คอมหลับ ได้จากหน้าคอมร้าน และสั่ง \"…ที่คอม\" ได้", "Use the Shop PC card to wake or sleep the PC, or say \"…on the PC\""))
    }
    /** หน้าวาดตัวละคร / เลือกหน้าโชว์ (ใช้หน้าเว็บเดิมในแอป) */
    internal fun openWebPanel(what: String) { startActivity(Intent(this, WebPanel::class.java).putExtra("open", what)) }
    internal fun put(v: TextView, s: String) { if (v.text.toString() != s) v.text = s }

    /** ข้อความชั่วคราว (ผลที่เพิ่งทำ/ปัญหา): อยู่บรรทัดล่าง ไม่ทับคำบอกสถานะไมค์ · กด "เข้าใจแล้ว" หรือครบเวลา = หาย (v3.11) */
    private fun show(title: String, detail: String, err: Boolean = false) {
        stTitle = title; stDetail = detail; stErr = err; stIdle = false; stLive = false; paint()
        h.removeCallbacks(noteEnd); h.postDelayed(noteEnd, if (err) 20_000 else 10_000)
        // v2.61 อยู่หน้าอื่น (ตั้งค่า/บอร์ด/คอมร้าน) การ์ดผู้ช่วยมองไม่เห็น → บอกเป็นข้อความลอยแทน (ไม่เงียบ)
        if (visible && store.tab != "home" && !(store.tab == "mus" && title.startsWith(t("กำลัง", "Starting"))) ) Toast.makeText(this, title + if (detail.length in 1..34) "\n" + detail else "", if (err) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    }
    private var stLive = false
    private val noteEnd = object : Runnable { override fun run() { if (stIdle || stLive) return; if (VoiceService.talking() || wantListen || busy) { h.postDelayed(this, 1000); return }; idleText(); paint() } }
    /** กำลังฟัง/คิด/ตอบ: คำบอกสถานะมาจากไมค์จริง (micLook) · detail = บรรทัดล่าง */
    private fun showLive(title: String, detail: String, err: Boolean = false) { stTitle = title; stDetail = detail; stErr = err; stIdle = false; stLive = true; h.removeCallbacks(noteEnd); paint() }
    /** v3.11 สถานะไมค์ตอนนี้ (รูปลูกไมค์, คำ, บอกว่าทำอะไรได้) — ที่เดียว ใช้กับทั้งลูกใหญ่และลูกเล็ก */
    private fun micLook(): Triple<String, String, String> {
        val vs = VoiceService.state; val stop = stopHint(); lookForTest?.let { return it }
        return when {
            wantListen -> Triple("send", MicWord.listen(), t("แตะไมค์ = ส่งเลย", "Tap the mic to send now"))
            VoiceService.talking() && vs == "connecting" -> Triple("think", MicWord.open(), t("แตะไมค์เพื่อยกเลิก", "Tap the mic to cancel"))
            VoiceService.talking() && vs == "thinking" -> Triple("think", MicWord.think(), stop)
            VoiceService.talking() && vs == "speaking" -> Triple("speak", MicWord.speak(), stop)
            VoiceService.talking() -> Triple("stop", MicWord.listen(), stop)
            listening -> Triple("think", MicWord.open(), t("แตะไมค์เพื่อยกเลิก", "Tap the mic to cancel"))
            busy -> Triple("think", MicWord.think(), t("รอสักครู่", "One moment"))
            else -> { val (m, w) = standby(); Triple(m, w, idleHint()) }
        }
    }
    /** ยังไม่ได้คุย: เรียกชื่อได้จริงไหม ถ้าไม่ได้ เพราะอะไร */
    private fun standby(): Pair<String, String> = when {
        wakeDl -> "off" to MicWord.load()
        store.wake && Wake.ready(this) && VoiceService.yielding -> "off" to MicWord.busy()
        store.wake && Wake.ready(this) && !Mic.allowed(this) -> "off" to MicWord.cant()
        store.wake && Wake.ready(this) && VoiceService.wakeOn -> "idle" to MicWord.wait()
        store.wake && Wake.ready(this) && Wake.lastError != null -> "off" to MicWord.cant()
        store.wake && Wake.ready(this) -> "off" to MicWord.load()
        else -> "off" to MicWord.off()
    }
    private fun idleText() {
        stIdle = true; stErr = false; stLive = false; h.removeCallbacks(noteEnd)
        stTitle = t("แตะเพื่อคุย", "Tap to talk"); stDetail = idleHint()
    }
    /** บรรทัดใต้ลูกไมค์ = สถานะจริงของการเรียกชื่อ */
    private fun idleHint() = when {
        wakeDl -> t("โหลดตัวฟังคำว่า “สบายใจ” ${maxOf(0, Wake.dlPct)}% · แตะไมค์คุยได้เลย", "Downloading the “Sabaijai” listener ${maxOf(0, Wake.dlPct)}% · tap the mic to talk")
        store.wake && Wake.ready(this) && VoiceService.yielding -> t("แอปนั้นเลิกใช้เมื่อไหร่ จะกลับมารอเรียกเอง · แตะไมค์คุยได้", "Waits for you again when it's done · you can tap the mic")
        store.wake && Wake.ready(this) && !Mic.allowed(this) -> t("แตะตรงนี้เพื่ออนุญาตไมค์", "Tap here to allow the mic")
        store.wake && Wake.ready(this) && VoiceService.wakeOn -> t("พูดว่า “สบายใจ” หรือแตะไมค์", "Say “Sabaijai” or tap the mic")
        store.wake && Wake.ready(this) && Wake.lastError != null -> t("แตะตรงนี้เพื่อลองใหม่ หรือแตะไมค์คุยได้เลย", "Tap here to retry, or tap the mic to talk")
        store.wake && Wake.ready(this) -> t("อีกสักครู่เรียกชื่อได้ · แตะไมค์คุยได้เลย", "Ready in a moment · tap the mic to talk")
        else -> t("แตะไมค์เพื่อคุย · แตะตรงนี้ให้เรียกชื่อได้", "Tap the mic to talk · tap here to turn on calling by name")
    }
    /** แตะบรรทัดบอกสถานะ: มีข้อความ = อ่านเต็ม · เรียกชื่อยังไม่ได้ = เปิดให้ตรงนั้นเลย */
    private fun hintTap() { if (!stIdle && !stLive) fullText() else if (stIdle && !wakeDl && !VoiceService.wakeOn && !VoiceService.yielding) setWake(true) }
    private fun paint() {
        if (!::statusT.isInitialized) return
        if (stIdle) stDetail = idleHint()
        if (!::micBig.isInitialized) return
        val (mode, word, hint) = micLook()
        val answered = !stLive && (stTitle == t("สบายใจตอบ", "Sabaijai says") || stTitle == t("สบายใจตอบแล้ว", "Sabaijai answered"))   // คำตอบอยู่ในบทสนทนาแล้ว ไม่ต้องบอกซ้ำ
        val s2 = when {
            stIdle -> hint
            stLive -> stDetail.ifEmpty { hint }
            answered -> if (backupWhy.isNotEmpty()) t("ใช้ตัวสำรองอยู่ คำตอบอาจไม่ฉลาดเท่าปกติ เพราะ$backupWhy", "Using the backup, answers may be weaker: $backupWhy") else hint
            stTitle.length + stDetail.length > 84 -> stTitle + t(" · แตะเพื่ออ่าน", " · tap to read")   // ยาวเกินช่อง → ไม่ตัดกลางประโยค ให้แตะอ่านเต็ม
            stDetail.isEmpty() -> stTitle
            else -> "$stTitle\n$stDetail"
        }
        put(statusBig, word); put(detailBig, s2); put(statusT, word); put(detailT, s2)
        val tc = when (mode) { "send", "stop" -> Ui.liveText; "off" -> Ui.sub; else -> Ui.accent }
        for (v in listOf(statusT, statusBig)) if (v.currentTextColor != tc) v.setTextColor(tc)
        val dc = if (stErr && !stIdle) Ui.danger else if (stIdle || stLive || answered) Ui.sub else Ui.ink
        for (v in listOf(detailT, detailBig)) if (v.currentTextColor != dc) v.setTextColor(dc)
        for (b in listOf(micBig, micSmall)) { b.mode = mode; b.contentDescription = word + if (mode == "think") "" else " · " + when (mode) { "send" -> t("ส่งที่พูด", "Send what I said"); "stop", "speak" -> t("จบการคุย", "End the talk"); else -> t("แตะเพื่อคุย", "Tap to talk") } }
        fillChat(); paintNav()
    }
    private fun refreshRows() { paint() }
    private fun refreshVer() {
        if (!::verT.isInitialized) return
        val nv = newVer
        // v3.3 ตัวเลข % ช่องกว้างคงที่: เลขทุกตัวกว้างเท่ากัน (ฟอนต์ Plex) + เว้นที่หลักร้อย/สิบไว้ (ตัวใส) → ป้ายและตัวหนังสือไม่ขยับ
        val dl = dlPct in 0..100
        if (dl) {
            val pre = t("กำลังโหลด v$nv ", "Downloading v$nv "); val txt = android.text.SpannableString(pre + "%03d%%".format(dlPct))
            val pad = 3 - "$dlPct".length
            if (pad > 0) txt.setSpan(android.text.style.ForegroundColorSpan(Color.TRANSPARENT), pre.length, pre.length + pad, 0)
            if (verT.text.toString() != txt.toString()) verT.text = txt
        }
        val s = when { readyFile() != null -> t("ติดตั้ง v$nv", "Install v$nv"); nv != null -> t("อัปเดตเป็น v$nv", "Update to v$nv"); else -> "v${Proto.VERSION}" }
        if (!dl) put(verT, s)
        val on = nv != null
        verT.setTextColor(if (on) Ui.solidInk else Ui.sub)
        verT.typeface = if (dl) Ui.num(this) else Ui.font(this, if (on) 500 else 400)
        verT.background = if (on) rounded(Ui.solid, 99) else null   // ไม่มีรุ่นใหม่ = ตัวหนังสือเฉยๆ (ไม่ทำหน้าเหมือนปุ่ม)
        verT.isClickable = on
        verT.contentDescription = if (dl) t("กำลังโหลดเวอร์ชัน $nv", "Downloading version $nv") else if (on) t("อัปเดตแอปเป็นเวอร์ชัน $nv", "Update the app to version $nv") else t("เวอร์ชัน ${Proto.VERSION}", "Version ${Proto.VERSION}")
        if (::updRowT.isInitialized) put(updRowT, if (dlPct in 0..100) t("กำลังโหลด v$nv แล้ว $dlPct%", "Downloading v$nv, $dlPct%") else if (readyFile() != null) t("โหลดเสร็จแล้ว แตะเพื่อติดตั้ง v$nv", "Downloaded, tap to install v$nv") else if (on) t("มีรุ่นใหม่ v$nv แตะเพื่ออัปเดต", "New version v$nv, tap to update") else t("เช็กอัปเดต", "Check for updates"))
    }
    private fun inApp() = store.nowWhere == "phone" && store.nowApp == APP
    private fun fmt(ms: Long): String { val t = ms / 1000; return "%d:%02d".format(t / 60, t % 60) }
    /** การ์ดเพลง: ปก + ชื่อ + ที่ไหน + เวลา (เปลี่ยนเฉพาะตอนต่างจริง ไม่ยืดหด) */
    private fun refreshNow(force: Boolean = false) {
        if (!::nowT.isInitialized || !nowT.isAttachedToWindow && !force) return
        val mine = inApp() && Music.active()
        val title = if (mine) Music.title().ifEmpty { store.nowTitle } else store.nowTitle
        if (mine && title.isNotEmpty() && title != store.nowTitle) store.nowTitle = title
        val pc = store.nowWhere == "pc"
        val playing = if (mine) Music.playing() else !pc && Player.playing(this)
        val artist = if (mine) Music.artist() else ""
        put(nowT, if (title.isEmpty()) t("ยังไม่มีเพลง", "No song yet") else title + if (artist.isNotEmpty()) "\n$artist" else "")
        val pst = PcHub.state; val pcAsleep = pc && !PcHub.stale() && (pst == "off" || pst == "sleeping")
        val where = when {
            moving == "pc" -> t("กำลังย้ายเพลงไปลำโพงคอม", "Moving to the PC speaker"); moving == "phone" -> t("กำลังย้ายเพลงมามือถือ", "Moving to the phone")
            title.isEmpty() -> ""
            pc && pcAsleep -> t("คอมร้านหลับอยู่", "The shop PC is asleep")
            pc && PcHub.musWait -> t("กำลังสั่งคอมร้าน", "Sending to the shop PC")
            pc && PcHub.failCmd.startsWith("mus:") && PcHub.failNow(PcHub.failCmd) -> t("คอมร้านไม่ตอบ", "The shop PC didn't answer")
            pc && PcHub.pcPlayKnown -> if (PcHub.pcPlaying) t("กำลังเล่นที่ลำโพงคอม", "Playing on the PC speaker") else t("พักอยู่ที่ลำโพงคอม", "Paused on the shop PC")
            pc -> t("ส่งไปลำโพงคอมแล้ว", "Sent to the PC speaker")
            mine -> if (Music.buffering()) t("กำลังโหลดเพลง", "Loading") else if (playing) t("กำลังเล่นที่มือถือ", "Playing on the phone") else t("พักอยู่ที่มือถือ", "Paused on the phone")
            else -> (if (playing) t("กำลังเล่นใน ", "Playing in ") else t("พักอยู่ใน ", "Paused in ")) + store.nowApp.ifEmpty { "YouTube Music" }
        }
        val isOn = title.isNotEmpty() && !pcAsleep && (if (pc) PcHub.pcPlayKnown && PcHub.pcPlaying else playing)
        put(nowSub, if (where.isEmpty()) t("พิมพ์ชื่อเพลงด้านล่าง หรือบอกผู้ช่วย", "Type a song below, or ask the assistant") else where)
        val sc = if (isOn) Ui.act else if (moving.isNotEmpty() || pc && PcHub.musWait) Ui.accent else Ui.sub; if (nowSub.currentTextColor != sc) nowSub.setTextColor(sc)
        val icn = if (pc && PcHub.musWait) "hourglass" else if (isOn) "pause" else "play"
        val mode = if (title.isEmpty() || pcAsleep) "dis" else if (pc && PcHub.musWait) "work" else if (isOn) "act" else "off"
        if (ppMode != mode || ppIc.name != icn || force) { ppMode = mode; ppIc.name = icn; ppIc.color = StBg.icon(mode); ppBtn.background = st(mode, 39) }
        val none = title.isEmpty() || pcAsleep; val nk = "$none|${Ui.key}|${nextBtn.hashCode()}"
        if (nk != nextKey || force) { nextKey = nk; nextBtn?.let { it.background = st(if (none) "dis" else "ready", 30); (it.getChildAt(0) as? Ic)?.color = if (none) Ui.off else Ui.ink } }
        val k2 = "$pc|$none|${Ui.key}|${prevBtn.hashCode()}"
        if (prevKey != k2 || force) { prevKey = k2; prevBtn.background = st(if (pc || none) "dis" else "ready", 30); ((prevBtn as? android.widget.FrameLayout)?.getChildAt(0) as? Ic)?.color = if (pc || none) Ui.off else Ui.ink }
        paintVol()
        paintQueue(mine)
        val d = if (mine) Music.dur() else 0L; val p = if (mine) Music.pos() else 0L
        seek.isEnabled = mine && d > 0
        // รู้เวลาเพลง = แถบเวลา · ไม่รู้ = ข้อความแทนในที่เดิม (ไม่กระโดด ไม่มีแถบหลอก)
        val tv1 = if (d > 0) View.VISIBLE else View.INVISIBLE; timeBox?.let { if (it.visibility != tv1) it.visibility = tv1 }
        noTimeT?.let { put(it, if (d > 0 || title.isEmpty()) "" else if (pc) t("เพลงที่ลำโพงคอมเลื่อนเวลาไม่ได้", "Can't seek on the PC speaker") else if (mine) "" else t("เลื่อนเวลาได้ในแอปเพลงนั้น", "Seek inside that music app")) }
        if (!seeking) { val v = if (d > 0) (p * 1000 / d).toInt() else 0; if (seek.progress != v) seek.progress = v; put(posT, if (d > 0) fmt(p) else "") }
        put(durT, if (d > 0) fmt(d) else "")
        val art = if (mine) Music.art() else ""
        if (art != artShown) {
            artShown = art
            if (art.isEmpty()) artV.setImageDrawable(null)
            else { val cached = covers[art]; if (cached != null) artV.setImageBitmap(cached) else { artV.setImageDrawable(null); loadCover(art) } }
        }
    }
    /** 2 เพลงถัดไป แตะเพื่อเล่นเลย */
    private fun paintQueue(mine: Boolean) {
        val box = queueBox ?: return; val c = if (mine) Music.p() else null
        val next = if (c == null) emptyList() else (1..2).mapNotNull { k -> val i = c.currentMediaItemIndex + k; if (i < c.mediaItemCount) i to c.getMediaItemAt(i).mediaMetadata else null }
        val sig = next.joinToString { "${it.first}${it.second.title}" } + store.lang + box.hashCode() + "|$mine|${store.nowTitle.isEmpty()}"
        if (sig == queueSig) return
        queueSig = sig; box.removeAllViews()
        box.addView(tv(t("เพลงถัดไป", "Up next"), 14f, Ui.sub).apply { setPadding(dp(4), 0, 0, 0) })
        if (next.isEmpty()) box.addView(tv(if (store.nowWhere == "pc" && store.nowTitle.isNotEmpty()) t("คอมร้านเลือกเพลงต่อไปเอง", "The shop PC picks the next song") else t("เล่นเพลงแล้ว เพลงแนวเดียวกันจะต่อคิวให้เอง", "Play a song and similar ones queue up by themselves"), 13.5f, Ui.faint).apply { setPadding(dp(4), dp(8), 0, 0) })
        for ((i, m) in next) box.addView(row().apply { minimumHeight = dp(44); isClickable = true; background = ripple(); setPadding(dp(4), 0, dp(4), 0); setOnClickListener { Music.p()?.run { seekToDefaultPosition(i); play() } }
            addView(one(tv(m.title?.toString() ?: "", 15f, Ui.ink)), flex()); addView(one(tv(m.artist?.toString() ?: "", 13f, Ui.faint)).apply { maxWidth = dp(120); setPadding(dp(8), 0, 0, 0) }) })
    }
    private val covers = HashMap<String, android.graphics.Bitmap>()
    private fun loadCover(url: String) = Thread {
        val bm = try { java.net.URL(url).openStream().use { android.graphics.BitmapFactory.decodeStream(it) } } catch (e: Exception) { null }
        if (bm != null) h.post { covers[url] = bm; if (artShown == url) artV.setImageBitmap(bm) }
    }.start()
    private val nowLoop = object : Runnable { override fun run() { if (visible) { if (store.tab == "mus") refreshNow(); paintNav(); h.postDelayed(this, 500) } } }

    override fun onResume() {
        super.onResume(); visible = true; current = this
        Apps.overlayOk(this).let { if (it != hadOverlay) { val first = hadOverlay == null; hadOverlay = it; if (!first) rebuild() } }   // กลับจากหน้าอนุญาต → สวิตช์ตรงทันที
        if (look() != builtWith) build()
        h.removeCallbacks(nowLoop); h.post(nowLoop)
        if (PlayerService.player != null) Music.with(this) { }   // v2.59 ต่อตัวคุมเพลงใหม่ทุกครั้งที่เปิดแอป (เพลงยังเล่นอยู่)
        pc.start()
        if (!VoiceService.talking() && lastVState in listOf("connecting", "listening", "thinking", "speaking")) { liveTried = false; idleText() }   // คุยจบไปแล้วตอนอยู่แอปอื่น
        lastVState = VoiceService.state; VoiceService.takeFallback(); VoiceService.carry = null
        VoiceService.ui = { voiceChanged() }; voiceChanged()
        Chat.ui = { fillChat() }; fillChat()
        autoWake(); VoiceService.ensure(this); wakeReport()
        checkUpdate()
        if (store.claudeOn && ClaudeUsage.loggedIn() && System.currentTimeMillis() - store.claudeTry > 4 * 60_000L) bg { ClaudeUsage.update(this); ClaudeUsage.schedule(this); h.post { paintClaude() } }
        if (waitInstallPerm) { waitInstallPerm = false; if (packageManager.canRequestPackageInstalls()) readyFile()?.let { install(it) } }
        readyFile()?.let { f -> showUpd(); if (autoInst != f.name) install(f) }   // โหลดเสร็จตอนไม่ได้เปิดแอปอยู่ → กลับมาแล้วเปิดหน้าติดตั้งให้ (ครั้งเดียว)
    }
    override fun onPause() { super.onPause(); visible = false; VoiceService.ui = null; Chat.ui = null; if (wantListen) stopListening(); pc.stop() }
    override fun onDestroy() { super.onDestroy(); typedLive?.stop(); tts?.shutdown(); tts = null; if (current === this) current = null }

    // ================= v2.49 คุยสด =================
    /** แตะไมค์: เชื่อมคอมร้านแล้ว = คุยสดกับผู้ช่วย · ยังไม่เชื่อม = ฟังคำสั่งแบบเดิม · ระหว่างคุย/ฟัง = หยุด */
    private fun micTap() {
        if (VoiceService.talking()) { VoiceService.send(this, VoiceService.STOP_TALK); return }
        if (wantListen) { lsn?.finish(); return }   // แบบเดิม: แตะ = ส่งที่พูดไปเลย
        if (busy) { startListening(); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingListen = true; requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), RQ_MIC); return
        }
        stopSpeaking(); askNotifOnce()
        liveTried = true
        showLive(t("กำลังเปิดไมค์", "Opening the mic"), t("แตะลูกไมค์เพื่อยกเลิก", "Tap the mic to cancel"))
        listening = true; tapAt = System.currentTimeMillis(); paint()
        if (!VoiceService.send(this, VoiceService.TALK)) { listening = false; show(t("เปิดผู้ช่วยไม่ได้", "Couldn't start the assistant"), t("ใช้แบบเดิมแทน — แตะไมค์แล้วพูดคำสั่ง", "Using the simple mode — tap the mic and speak"), true); startListening() }
    }
    private var liveTried = false; private var lastVState = ""; private var tapAt = 0L
    /** ชุดทดสอบ: แตะ → ขึ้นว่าฟังอยู่ ใช้กี่มิลลิวินาที */
    @Volatile var tapToListenMs = -1L
    /** v2.58 เหตุที่คุยสดไม่ได้ → ใช้แบบสั่งสั้นๆ แทน (โชว์ค้างไว้จนได้คำตอบ) */
    private var fallbackWhy = ""
    private fun stopHint(): String { val n = VoiceService.withName; val stop = t("แตะไมค์เพื่อหยุด", "Tap the mic to stop")
        return if (VoiceService.safeMode && n == t("แขก", "Guest")) t("คุยแบบปลอดภัย · ", "Safe talk · ") + stop else if (n.isNotEmpty()) t("คุยกับ $n", "With $n") + (if (VoiceService.safeMode) t(" แบบปลอดภัย", ", safe talk") else "") + " · " + stop else stop }
    /** บริการผู้ช่วยเปลี่ยนสถานะ → โชว์บนการ์ดใหญ่ */
    private fun voiceChanged() {
        if (!::statusT.isInitialized) { paintNav(); return }
        val v = VoiceService.state
        val was = lastVState; lastVState = v
        val fb = v !in listOf("connecting", "listening", "thinking", "speaking") && VoiceService.takeFallback()
        when (v) {
            "connecting" -> showLive(t("กำลังเรียกผู้ช่วย", "Calling the assistant"), t("แตะลูกไมค์เพื่อยกเลิก", "Tap the mic to cancel"))
            "listening" -> { if (tapAt > 0) { tapToListenMs = System.currentTimeMillis() - tapAt; tapAt = 0; Diag.log(this, "tap→listening $tapToListenMs ms"); micBtn.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY) }; showLive(t("กำลังฟังอยู่ พูดได้เลย", "Listening, go ahead"), stopHint()) }
            "thinking" -> showLive(t("กำลังคิดคำตอบ", "Thinking"), stopHint())
            "speaking" -> showLive(t("กำลังพูดตอบ", "Speaking"), VoiceService.note.ifEmpty { stopHint() }, VoiceService.note.isNotEmpty())
            else -> if (fb || liveTried || was in listOf("connecting", "listening", "thinking", "speaking")) {
                liveTried = false
                val e = VoiceService.lastEnd
                if (e.startsWith("error:")) {
                    // คุยสดไม่ได้ (เช่น เน็ต/โควตา) → ใช้แบบเดิมให้เลย ไม่ต้องกดใหม่
                    show(t("คุยสดไม่ได้ตอนนี้", "Live chat unavailable"), e.removePrefix("error:"), true)
                    // ใช้แบบสั่งสั้นๆ ให้เลย — แต่บอกเหตุผลค้างไว้ ว่าทำไมคำตอบจะเป็นตัวหนังสือ + เสียงอ่านของมือถือ
                    // v3.2 สลับทันที และใช้เสียงที่พูดมาแล้วต่อเลย (ไม่ต้องพูดใหม่)
                    if (fb && !VoiceService.reached && visible) { fallbackWhy = e.removePrefix("error:"); val said = VoiceService.carry; VoiceService.carry = null; h.post { if (!VoiceService.talking() && !wantListen) startListening(said) } }
                } else if (VoiceService.note.isNotEmpty()) show(t("ไม่ได้ยินเสียงผู้ช่วย?", "Couldn't hear the assistant?"), VoiceService.note, true)
                else if (e == "idle") show(t("ปิดไมค์ให้แล้ว", "Mic closed"), t("เพราะเงียบไปสักพัก แตะลูกไมค์คุยต่อจากเดิมได้เลย", "It was quiet for a while. Tap the mic to pick up where you left off"))
                else { idleText(); paint() }
            }
        }
        wakeSubT?.let { if (it.isAttachedToWindow) put(it, wakeSub()) }
        listening = VoiceService.talking() || wantListen
        paint()
        if (VoiceService.talking()) { h.removeCallbacks(levelLoop); h.post(levelLoop) }
    }
    private val levelLoop = object : Runnable { override fun run() { if (VoiceService.talking() && ::micBtn.isInitialized) { val lv = if (VoiceService.state == "speaking") 0.35f else Mic.level; micBtn.level = lv; h.postDelayed(this, 80) } else if (::micBtn.isInitialized && !wantListen) { micBtn.level = 0f } } }

    /** ทุกอย่างที่ต้องใช้บริการเบื้องหลัง: ต้องเชื่อมคอมร้าน + อนุญาตไมค์ก่อน → false = ยังไม่พร้อม (ขอให้แล้ว) */
    private fun needBasics(rq: Int): Boolean {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), rq); return false }
        askNotifOnce(); return true
    }
    /** v2.61 เรียก "สบายใจ" เปิด/ปิด — ไม่ต้องสมัครอะไร: ครั้งแรกโหลดตัวฟังภาษาไทย (~160 MB) มาไว้ในมือถือ แล้วฟังในเครื่องทั้งหมด */
    private var wakeDl = false
    private fun wakeSub(): String = when {   // คำแรกเหมือนที่หน้าคุยบอก
        wakeDl -> t("กำลังโหลดตัวฟัง ${maxOf(0, Wake.dlPct)}% ทำอย่างอื่นต่อได้", "Downloading the listener ${maxOf(0, Wake.dlPct)}%, you can keep using the app")
        !Wake.ready(this) -> t("โหลดตัวฟังครั้งเดียว ~${Wake.totalMb()} MB (ใช้ Wi-Fi) · ฟังในมือถือ ไม่ส่งเสียงออก", "One-time ~${Wake.totalMb()} MB download (use Wi-Fi) · listens on the phone only")
        store.wake && VoiceService.yielding -> MicWord.busy() + t(" · จะกลับมารอเรียกเอง", " · waits for you again by itself")
        store.wake && !VoiceService.wakeOn && !VoiceService.talking() -> if (!Mic.allowed(this)) t("ยังไม่ได้อนุญาตไมค์", "The mic isn't allowed yet") else Wake.lastError ?: MicWord.load()
        store.wake -> MicWord.wait() + t(" · พูดว่า “สบายใจ” แล้วสั่งต่อได้เลย", " · say “Sabaijai”, then your request")
        else -> MicWord.off()
    }
    private fun setWake(on: Boolean) {
        if (!on) { store.wake = false; VoiceService.sync(this); rebuild(); return }
        if (!needBasics(RQ_MIC_READY)) return
        if (!Wake.ready(this)) {
            if (wakeDl) { Toast.makeText(this, t("กำลังโหลดอยู่ รอสักครู่", "Already downloading"), Toast.LENGTH_SHORT).show(); return }
            dialog().setTitle(t("โหลดตัวฟังคำว่า “สบายใจ”", "Download the “Sabaijai” listener"))
                .setMessage(t("ครั้งเดียว ~${Wake.totalMb()} MB — แนะนำต่อ Wi-Fi\n\nหลังโหลด มือถือฟังคำว่า “สบายใจ” เองในเครื่อง ไม่ส่งเสียงไปไหน ไม่ต้องสมัครบัญชีใดๆ\nพูด “สบายใจ” แล้วตามด้วยคำสั่งได้เลย เช่น “สบายใจ เปิดเพลงคิดถึงของบอดี้สแลม”",
                    "One time, ~${Wake.totalMb()} MB — Wi-Fi recommended\n\nAfter that the phone listens for “Sabaijai” on its own; no audio leaves the phone and no account is needed.\nSay “Sabaijai” followed by a command."))
                .setPositiveButton(t("โหลดเลย", "Download")) { _, _ -> wakeDownload() }
                .setNegativeButton(t("ไว้ทีหลัง", "Later"), null).show()
            rebuild(); return
        }
        store.wake = true; store.wakeEver = true; VoiceService.sync(this); batteryOnce(); rebuild()
        show(t("พูด “สบายใจ” ได้เลย ✓", "Just say “Sabaijai” ✓"), t("พูดคำสั่งต่อท้ายได้เลย เช่น “สบายใจ ให้คอมหลับ” · โทรศัพท์/แอปอื่นใช้ไมค์ = สบายใจหลบให้เอง", "Add the command right after, e.g. “Sabaijai, put the PC to sleep” · calls and other apps using the mic always come first"))
    }
    /** v2.65 Arak: "ทำไมยังต้องแตะไมค์" → ยังไม่เคยเปิดเรียก "สบายใจ" = โหลดตัวฟังเองแล้วเปิดเอง (ไม่ต้องแตะการ์ด) · ครั้งเดียวต่อการเปิดแอป */
    private var hadOverlay: Boolean? = null
    private var autoWakeTried = false
    private var wakeReported = false
    /** v3.3 จดสถานะตัวฟังหลังเปิดแอป 15 วิ (ครั้งเดียวต่อการเปิด) — รู้ได้เองว่าเรียกได้จริงไหม ไม่ต้องรอ Arak บอก */
    private fun wakeReport() {
        if (wakeReported) return; wakeReported = true
        h.postDelayed({ Diag.log(this, "wake state: on=${store.wake} file=${Wake.ready(this)} mic=${Mic.allowed(this)} service=${VoiceService.canTalk()} listening=${VoiceService.wakeOn} yield=${VoiceService.yielding} phonemic=${VoiceService.viaPhoneMic} talking=${VoiceService.talking()} err=${Wake.lastError ?: "-"} hits=${store.trialHits} false=${store.trialFalse} near=${Wake.near} hours=${"%.1f".format(store.trialListenMs / 3600_000.0)}") }, 15_000)
    }
    private fun autoWake() {
        autoVoiceTool()
        if (noAutoWake || autoWakeTried || store.wakeEver || wakeDl) return
        autoWakeTried = true
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        Diag.log(this, "wake auto: ready=${Wake.ready(this)} on=${store.wake} mic=$mic")
        if (Wake.ready(this)) { setWake(true); return }
        wakeDownload()   // โหลดเงียบๆ การ์ดหน้าหลักโชว์ความคืบหน้า เสร็จแล้วเปิดเอง (ขออนุญาตไมค์ตอนนั้นถ้ายังไม่ได้ให้)
    }
    /** v3.11 ตัวจำเสียง (~28 MB) โหลดเองตอนต่อ Wi-Fi — เดิมโหลดเฉพาะตอนกดเพิ่มคน ซึ่งเอาออกแล้ว · ยังไม่มี = แนะนำตัวแล้วยังไม่จำ */
    private fun autoVoiceTool() {
        if (noAutoWake || voiceTried || Voices.ready(this)) return
        if ((getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).isActiveNetworkMetered) return
        voiceTried = true; Thread { val e = Voices.download(applicationContext) {}; Diag.log(applicationContext, "voices tool: ${e ?: "ok"}") }.start()
    }
    private var voiceTried = false
    private fun wakeDownload() {
        wakeDl = true; wakeSubT?.let { put(it, wakeSub()) }; paint()
        bg {
            val err = Wake.download(this) { h.post { wakeSubT?.let { v -> put(v, wakeSub()) }; if (stIdle) paint() } }
            Diag.log(this, "wake download: ${err ?: "ok"}")
            h.post {
                wakeDl = false
                if (err != null) { Toast.makeText(this, err, Toast.LENGTH_LONG).show(); rebuild(); return@post }
                setWake(true)
            }
        }
    }
    internal fun wakeDownloadForTest(): String? = Wake.download(this) {}
    private fun setButtons(on: Boolean) {
        if (on && !needBasics(RQ_MIC_READY)) return
        store.buttons = on; VoiceService.sync(this); rebuild()
        if (on) Toast.makeText(this, t("ใช้กับเพลงที่สบายใจเล่นเอง: กดเล่น/หยุด 2 ครั้งเร็วๆ = เรียกคุย", "Works with music Sabaijai plays: press play/pause twice quickly to talk"), Toast.LENGTH_LONG).show()
    }
    /** ขอให้ Android ไม่ปิดสบายใจตอนจอดับ (ถามครั้งเดียว) */
    private fun batteryOnce() {
        val pm = getSystemService(POWER_SERVICE) as android.os.PowerManager
        if (Build.VERSION.SDK_INT >= 23 && !pm.isIgnoringBatteryOptimizations(packageName) && !getSharedPreferences("sabaijai", MODE_PRIVATE).getBoolean("askedBatt", false)) {
            getSharedPreferences("sabaijai", MODE_PRIVATE).edit().putBoolean("askedBatt", true).apply()
            try { @Suppress("BatteryLife") startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) } catch (_: Exception) {}
        }
    }
    private fun btOk() = Build.VERSION.SDK_INT < 31 || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    private fun setGreet(on: Boolean) {
        if (on && !needBasics(RQ_MIC_READY)) return
        if (on && !btOk()) { requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), RQ_BT); return }
        store.greet = on; VoiceService.sync(this); rebuild()
    }

    // ---------- เรียกชื่อ "สบายใจ" ----------
    private fun wakeLabel() = when {
        !Wake.ready(this) -> t("ยังไม่ได้โหลดตัวฟัง ›", "Listener not downloaded ›")
        store.trialFrom == 0L -> t("ยังไม่มีผล ›", "No results yet ›")
        else -> t("ติด ${store.trialHits} · เด้งเอง ${store.trialFalse} ›", "${store.trialHits} calls · ${store.trialFalse} false ›")
    }
    private fun trialText(): String {
        if (store.trialFrom == 0L) return t("ยังไม่มีผล — เปิด “เรียก สบายใจ” แล้วใช้ตามปกติ 1–2 วัน", "No results yet — turn it on and use it normally for 1–2 days")
        val hrs = "%.1f".format(store.trialListenMs / 3600_000.0)
        val rate = if (store.trialBattMs > 600_000) "%.1f%%".format(store.trialBattPct * 3600_000.0 / store.trialBattMs) else t("ยังวัดไม่ได้ (ต้องฟังตอนไม่ชาร์จ 10 นาทีขึ้นไป)", "not measured yet")
        return t("ฟังมาแล้ว $hrs ชม.\nเรียกติด ${store.trialHits} ครั้ง · เด้งเอง ${store.trialFalse} ครั้ง (เด้งแล้วไม่มีใครพูดต่อ)\nหลบให้แอปอื่นใช้ไมค์ ${store.trialYield} ครั้ง\nแบตลดระหว่างฟัง (ไม่ชาร์จ): $rate ต่อชั่วโมง\n\nเรียกแล้วไม่ติด = นับไม่ได้ — ช่วยจำไว้คร่าวๆ ว่าเรียกไม่ติดบ่อยไหม",
            "Listened $hrs h\nCalled ${store.trialHits} times · ${store.trialFalse} false triggers\nYielded the mic ${store.trialYield} times\nBattery while listening (not charging): $rate per hour")
    }
    private fun wakeDialog() {
        if (!Wake.ready(this)) { setWake(true); return }
        dialog().setTitle(t("ผลการเรียก “สบายใจ”", "Wake-word results")).setMessage(trialText())
            .setPositiveButton(t("ปิด", "Close"), null)
            .setNeutralButton(t("ล้าง เริ่มนับใหม่", "Reset")) { _, _ -> store.trialFrom = 0; store.trialListenMs = 0; store.trialHits = 0; store.trialFalse = 0; store.trialYield = 0; store.trialBattMs = 0; store.trialBattPct = 0f; rebuild() }.show()
    }

    // ================= v2.50 จอใช้ Claude =================
    private lateinit var claudeT: TextView
    fun refreshClaude() = h.post { rebuild() }
    private fun setClaude(on: Boolean) {
        if (on && !ClaudeUsage.loggedIn()) { startActivity(Intent(this, ClaudeLogin::class.java)); return }
        store.claudeOn = on; ClaudeUsage.schedule(this); rebuild()
        if (on) { claudeNow(); boardClaudePage(false) } else bg { ClaudeUsage.clearBoard(this) }   // v2.52 ปิด = ล้างตัวเลขบนบอร์ด
    }
    /** v2.60 สั่งบอร์ดเปิดหน้าตัวเลข Claude ทันที (เดิมต้องไปปัดซ้ายที่บอร์ดเอง ไม่มีใครรู้) */
    private fun boardClaudePage(tell: Boolean = true) {
        val tp = store.topic
        if (tp.isEmpty()) { Toast.makeText(this, t("เชื่อมคอมร้านก่อน (หน้าคอมร้าน)", "Link the shop PC first (Shop PC page)"), Toast.LENGTH_LONG).show(); return }
        Thread {
            val ok = try { Net.post("${Proto.RELAY}/t/$tp/pub", "page claude", 10000).first in 200..299 } catch (e: Exception) { false }
            Diag.log(this, "board page claude: ok=$ok")
            h.post { if (tell || !ok) Toast.makeText(this, if (ok) t("สั่งบอร์ดเปิดหน้าตัวเลข Claude แล้ว ✓ (ปัดขวาที่บอร์ด = กลับหน้าแรก)", "Board switched to the Claude page ✓ (swipe right on the board to go back)") else t("ส่งไปบอร์ดไม่ได้ — เช็กเน็ตมือถือแล้วลองใหม่", "Couldn't reach the board — check the internet"), Toast.LENGTH_LONG).show() }
        }.start()
    }
    private fun claudeNow() {
        if (!ClaudeUsage.loggedIn()) { startActivity(Intent(this, ClaudeLogin::class.java)); return }
        if (::claudeT.isInitialized) claudeT.text = t("กำลังอ่านตัวเลข", "Reading")
        bg { ClaudeUsage.update(this); h.post { paintClaude() } }
    }
    private fun clThemeNames() = arrayOf(t("ดำทอง", "Black & gold"), t("นีออน", "Neon"), t("ซากุระ", "Sakura"), t("สีตามค่า (เขียว→แดง)", "By value (green→red)"))
    /** v2.52 เลือกสีหน้าจอใช้ Claude → ส่ง "cltheme N" ไปบอร์ด (ช่องคอมร้าน) แล้วรอบอร์ดตอบ 🎨 */
    private fun clThemeDialog() {
        if (store.topic.isEmpty()) { Toast.makeText(this, t("เชื่อมคอมร้านก่อน (ตั้งค่า › แอปและอัปเดต › เชื่อมคอมร้าน)", "Link the shop PC first"), Toast.LENGTH_LONG).show(); return }
        dialog().setTitle(t("สีหน้าจอใช้ Claude บนบอร์ด", "Board Claude-screen colors"))
            .setSingleChoiceItems(clThemeNames(), (store.clTheme - 1).coerceIn(0, 3)) { d, w ->
                d.dismiss()
                Toast.makeText(this, t("กำลังเปลี่ยนสีบนบอร์ด รอบอร์ดตอบ", "Changing the board colors, waiting for the board"), Toast.LENGTH_SHORT).show()
                val topic = store.topic
                Thread {
                    val ok = try { Net.toPc(topic, "cltheme ${w + 1}", 10) { it.startsWith("🎨 สีหน้าจอใช้ Claude") } != null } catch (e: Exception) { false }
                    h.post { if (ok) { store.clTheme = w + 1; rebuild() }; Toast.makeText(this, if (ok) t("เปลี่ยนสีบนบอร์ดแล้ว ✓", "Board colors changed ✓") else t("บอร์ดไม่ตอบ — ต้องเป็นบอร์ด v2.15 ขึ้นไป และต่อเน็ตอยู่", "The board didn't answer — needs board v2.15+ and online"), Toast.LENGTH_LONG).show() }
                }.start()
            }.setNegativeButton(t("ปิด", "Close"), null).show()
    }
    private fun claudeLogoutAsk() {
        dialog().setTitle(t("ออกจาก claude.ai ในแอปนี้?", "Sign out of claude.ai in this app?"))
            .setMessage(t("แอปจะหยุดอ่านตัวเลข Claude และหยุดส่งไปบอร์ด (ไม่กระทบแอป Claude)", "The app stops reading Claude usage and stops sending it to the board (the Claude app isn't affected)"))
            .setPositiveButton(t("ออก", "Sign out")) { _, _ -> ClaudeUsage.logout(); store.claudeOn = false; bg { ClaudeUsage.clearBoard(this) }; store.claudeOrg = ""; ClaudeUsage.schedule(this); rebuild() }
            .setNegativeButton(t("ยกเลิก", "Cancel"), null).show()
    }
    /** บรรทัดสถานะ: ตัวเลขล่าสุด + เวลาส่ง หรือปัญหาเป็นภาษาคน */
    private fun paintClaude() {
        if (!::claudeT.isInitialized) return
        val fmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
        val j = try { org.json.JSONObject(store.claudeLast) } catch (e: Exception) { null }
        val nums = if (j == null) "" else t("รอบนี้ ${if (j.isNull("s")) "-" else j.optInt("s").toString() + "%"} · สัปดาห์ ${if (j.isNull("w")) "-" else j.optInt("w").toString() + "%"} (อ่านเมื่อ ${fmt.format(java.util.Date(j.optLong("at") * 1000))})",
            "Session ${if (j.isNull("s")) "-" else j.optInt("s").toString() + "%"} · week ${if (j.isNull("w")) "-" else j.optInt("w").toString() + "%"} (read ${fmt.format(java.util.Date(j.optLong("at") * 1000))})")
        val line2 = when {
            !ClaudeUsage.loggedIn() -> t("ล็อกอินก่อน แล้วแอปจะอ่านตัวเลขทุก ~5 นาที", "Sign in first — the app then reads every ~5 minutes")
            store.claudeErr.isNotEmpty() -> "⚠ " + ClaudeUsage.errText(store.claudeErr)
            !store.claudeOn -> t("ไม่ได้ส่งไปบอร์ด (ปิดอยู่)", "Not sending to the board (off)")
            store.topic.isEmpty() -> t("⚠ ยังไม่ได้เชื่อมคอมร้าน — บอร์ดยังไม่ได้ตัวเลข (ตั้งค่า › แอปและอัปเดต › เชื่อมคอมร้าน)", "⚠ Shop PC not linked — the board gets nothing yet")
            store.claudeSent > 0 -> t("ส่งไปบอร์ดล่าสุด ${fmt.format(java.util.Date(store.claudeSent))} · แตะเพื่ออัปเดตตอนนี้", "Sent to the board ${fmt.format(java.util.Date(store.claudeSent))} · tap to update now")
            else -> t("แตะเพื่ออัปเดตตอนนี้", "Tap to update now")
        }
        // v2.62 ตัวเลขอยู่บนแถบแล้ว → บรรทัดนี้บอกแค่ "อ่านเมื่อ" (ไม่ซ้ำ) · อ่านไม่ได้ = แถบจาง (ค่าเก่า)
        val readAt = if (j == null) "" else t("อ่านเมื่อ ", "Read ") + fmt.format(java.util.Date(j.optLong("at") * 1000))
        claudeT.text = if (readAt.isEmpty()) line2 else readAt + "\n" + line2
        if (::clMS.isInitialized) { val al = if (store.claudeErr.isNotEmpty()) 0.45f else 1f; clMS.alpha = al; clMW.alpha = al }
        claudeT.setTextColor(if (store.claudeErr.isNotEmpty() && ClaudeUsage.loggedIn()) Ui.danger else Ui.sub)   // อ่านไม่ได้ = แดง (ตัวเลขเป็นค่าเก่า)
        if (::clMS.isInitialized) {
            val sv = if (j == null || j.isNull("s")) -1 else j.optInt("s"); val wv = if (j == null || j.isNull("w")) -1 else j.optInt("w")
            put(clS, if (sv < 0) "–" else "$sv%"); put(clW, if (wv < 0) "–" else "$wv%")
            fun colOf(v: Int) = when { v < 0 -> Ui.faint; v < 50 -> Ui.on; v < 80 -> Ui.warn; else -> Ui.danger }
            clS.setTextColor(colOf(sv)); clW.setTextColor(colOf(wv)); clMS.color = colOf(sv); clMW.color = colOf(wv); clMS.v = sv; clMW.v = wv
        }
    }

    // ================= ฟังเสียง (v2.49: แอปอัดเอง ตัดตามความเงียบ → ผู้ช่วย Gemini ฟังแล้วแปลงเป็นคำสั่ง) =================
    private fun startListening(seed: ShortArray? = null) {
        if (busy) { Toast.makeText(this, t("รอสักครู่ กำลังทำคำสั่งก่อนหน้า", "One moment — still doing the last command"), Toast.LENGTH_SHORT).show(); return }
        if (Mic.testPcm == null && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingListen = true; requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), RQ_MIC); return
        }
        stopSpeaking()
        val hadMusic = Quiet.musicOn(this)
        pauseOthers(true)   // v2.58 หยุดเพลงระหว่างฟัง (ไม่หรี่ — กันเพลงรั่วเข้าไมค์) — ฟังจบแล้วเพลงเล่นต่อเอง
        val l = Listen(this, object : Listen.Cb {
            override fun onLevel(level: Float, speaking: Boolean) { micBtn.level = level }
            override fun onSpeech() { showLive(t("ฟังอยู่ — พูดต่อได้เลย", "Listening — keep going"), t("เว้นจังหวะคิดได้ · เงียบ 2 วิ = จบ · แตะไมค์ = ส่งเลย", "Pauses are fine · 2 s of silence ends · tap the mic to send now")) }
            override fun onDone(pcm: ByteArray, why: String, stats: String) {
                lsn = null; wantListen = false; listening = false; micBtn.level = 0f
                pauseOthers(false); VoiceService.me?.micFree()
                when {
                    why == "cancel" -> { idleText(); paint() }
                    why == "error" -> { show(t("เปิดไมค์ไม่ได้", "Couldn't open the mic"), t("แอปอื่นอาจใช้ไมค์อยู่ — ปิดแอปนั้นแล้วแตะไมค์อีกครั้ง", "Another app may be using the mic — close it and try again"), true); Diag.log(this@MainActivity, "mic open failed") }
                    pcm.isEmpty() -> { lastListen = stats; show(t("ไม่ได้ยินเสียงพูด", "Didn't hear anything"), t("รอ 10 วินาทีแล้วไม่มีเสียงพูด — แตะไมค์แล้วพูดได้เลย", "No speech for 10 seconds — tap the mic and speak"), true); Diag.log(this@MainActivity, "listen: $stats") }
                    else -> askAudio(pcm, stats)
                }
            }
        })
        lsn = l; wantListen = true; listening = true; micBtn.level = 0f
        // เพลงเพิ่งหยุด → รอเสียงเงียบสนิท 0.35 วิ ก่อนเปิดไมค์ (ไม่ให้หางเพลงไปเป็นเสียงพื้นหลัง)
        val begin = Runnable {
            if (lsn !== l) return@Runnable
            if (!l.start(seed)) { lsn = null; wantListen = false; listening = false; pauseOthers(false); VoiceService.me?.micFree(); show(t("เปิดไมค์ไม่ได้", "Couldn't open the mic"), t("แอปอื่นอาจใช้ไมค์อยู่ (เช่น PhoneMic หรือโทรศัพท์) — ปิดแอปนั้นแล้วลองใหม่", "Another app may be using the mic — close it and try again"), true); Diag.log(this, "mic open failed") }
        }
        if (fallbackWhy.isNotEmpty()) showLive(t("ฟังอยู่ (แบบสั่งสั้นๆ) — พูดได้เลย", "Listening (quick command) — go ahead"), t("คุยสดใช้ไม่ได้ตอนนี้: $fallbackWhy — คำตอบจะขึ้นเป็นตัวหนังสือและอ่านด้วยเสียงของมือถือ", "Live chat is unavailable: $fallbackWhy — answers show as text and are read by the phone's voice"))
        else showLive(t("กำลังฟัง — พูดได้เลย", "Listening — go ahead"), t("รอได้ 10 วินาที · พูดจบแล้วเงียบ 2 วินาที = จบเอง · แตะไมค์ = ส่งเลย", "Waits 10 s · ends after 2 s of silence · tap the mic to send now"))
        if (hadMusic && Mic.testPcm == null) h.postDelayed(begin, 350) else begin.run()
    }
    private fun stopListening() { lsn?.cancel(); lsn = null; wantListen = false; listening = false; pauseOthers(false); VoiceService.me?.micFree(); idleText(); paint() }

    /** v2.58 หยุดเพลงระหว่างฟัง (ไม่หรี่ — กันเพลงรั่วเข้าไมค์) แล้วเล่นต่อเองเมื่อฟังจบ */
    private fun pauseOthers(on: Boolean) { if (on) Quiet.hold(this, "listen") else Quiet.release(this) }

    /** ส่งเสียงให้ผู้ช่วย → ได้คำที่ได้ยิน + คำสั่ง แล้วทำเลย */
    private fun askAudio(pcm: ByteArray, stats: String) {
        if (Voices.on(this)) { bg { val s = ShortArray(pcm.size / 2) { i -> ((pcm[i * 2].toInt() and 0xff) or (pcm[i * 2 + 1].toInt() shl 8)).toShort() }; val w = Voices.who(this, s); Diag.log(this, "voice (short): $w")
            h.post { if (w.safe && VoiceService.safeBridge(this, w, s)) { idleText(); paint() } else askAudio2(pcm, stats) } }; return }
        askAudio2(pcm, stats)
    }
    private fun askAudio2(pcm: ByteArray, stats: String) {
        setBusy(true)
        showLive(t("กำลังฟังให้เข้าใจ", "Understanding"), t("ส่งเสียงให้ผู้ช่วย (ใช้เน็ต)", "Sending to the assistant (needs internet)"))
        val en = en()
        bg {
            val t0 = System.currentTimeMillis()
            var err = ""
            val r = try { val tp = Net.ensureAppTopic(store); Net.askAudio(tp, Listen.wav(pcm), en) } catch (e: Exception) { err = e.message ?: e.javaClass.simpleName; null }
            val ms = System.currentTimeMillis() - t0
            lastHeard = r?.second ?: ""; lastListen = stats
            Diag.log(this, "listen: $stats · ai ${ms}ms · " + (if (r != null) "heard=\"${r.second}\" do=${r.first.what} q=${r.first.q} where=${r.first.where}" else "error=$err"))
            h.post {
                setBusy(false)
                if (r == null) {
                    show(when (err) { "busy" -> t("ผู้ช่วยถูกใช้ถี่เกินไป", "Assistant is busy"); "quota" -> t("ผู้ช่วยใช้โควตาวันนี้หมดแล้ว", "The assistant is out of quota today"); else -> t("ส่งเสียงไม่ได้ — เช็กเน็ต", "Couldn't send — check the internet") },
                        t("แตะไมค์แล้วพูดใหม่ หรือพิมพ์สั่งในช่องด้านล่าง", "Tap the mic and try again, or type below"), true); return@post
                }
                val (c, heard) = r
                if (c.what == "none" && heard.isBlank()) { show(t("ไม่ได้ยินคำสั่ง", "Didn't catch that"), t("แตะไมค์แล้วพูดใหม่ ใกล้ๆ มือถือ", "Tap the mic and speak again, closer to the phone"), true); return@post }
                // คำสั่งง่ายๆ ที่รู้ในเครื่อง (หยุด/ต่อไป/เบาลง) ใช้ผลในเครื่อง — ที่เหลือใช้ที่ผู้ช่วยเข้าใจ
                val local = if (heard.isNotBlank()) Proto.local(heard) else null
                val cmd = local ?: c
                if (heard.isNotBlank()) Chat.add(this, true, heard)
                exec(cmd, true, heard.ifBlank { c.q })
            }
        }
    }

    override fun onActivityResult(rq: Int, rs: Int, data: Intent?) {
        super.onActivityResult(rq, rs, data)
    }
    override fun onRequestPermissionsResult(rq: Int, p: Array<out String>, g: IntArray) {
        super.onRequestPermissionsResult(rq, p, g)
        if (rq == RQ_MIC) {
            if (g.firstOrNull() == PackageManager.PERMISSION_GRANTED) { if (pendingListen) micTap() }
            else show(t("ยังไม่ได้อนุญาตไมค์", "Microphone not allowed"), t("แตะไมค์แล้วกด \"อนุญาต\" — หรือพิมพ์สั่งในช่องด้านล่าง", "Tap the mic and choose \"Allow\" — or type below"), true)
            pendingListen = false
        }
        if (rq == RQ_MIC_READY && g.firstOrNull() == PackageManager.PERMISSION_GRANTED) Toast.makeText(this, t("อนุญาตไมค์แล้ว — แตะ “เปิด” อีกครั้ง", "Microphone allowed — tap “On” again"), Toast.LENGTH_LONG).show()
        if (rq == RQ_BT) { if (g.firstOrNull() == PackageManager.PERMISSION_GRANTED) setGreet(true) else rebuild() }
        if (rq == RQ_NOTIF && store.nowTitle.isNotEmpty() && store.nowWhere == "phone") Player.notify(this, store.nowTitle)
    }

    private fun sendTyped() {
        val s = input.text.toString().trim(); if (s.isEmpty()) { input.requestFocus(); return }
        // v2.61 ผู้ช่วยยังทำคำสั่งก่อนหน้าอยู่ → เก็บข้อความไว้ในช่อง (ไม่หายเงียบ) แล้วบอก
        if (busy) { Toast.makeText(this, t("รอสักครู่ ผู้ช่วยยังทำคำสั่งก่อนหน้า — ข้อความยังอยู่ในช่อง", "One moment, still on the last command — your text is kept"), Toast.LENGTH_SHORT).show(); return }
        input.setText("")
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(input.windowToken, 0)
        // คำสั่งสั้นๆ ที่รู้จักในเครื่อง (หยุดเพลง เพลงต่อไป ให้คอมหลับ) ทำทันที · ที่เหลือคุยกับผู้ช่วยตัวเดียวกับตอนพูด
        if (Proto.local(s) != null || Net.preferBackup) run(s, false) else askTyped(s)
    }
    internal fun backupForTest() = backupWhy
    internal fun typeForTest(s: String) = h.post { askTyped(s) }

    // ================= ทำคำสั่ง =================
    /** ข้อความที่พูด/พิมพ์ → เข้าใจเองในเครื่องก่อน (เร็ว) ไม่รู้จักค่อยถามผู้ช่วย Gemini */
    private fun run(text: String, spoken: Boolean, logged: Boolean = false) {
        if (busy) return
        if (!logged) Chat.add(this, true, text)
        val local = Proto.local(text)
        if (local != null) { exec(local, spoken, text); return }
        setBusy(true)
        showLive(t("กำลังคิด", "Thinking"), "“$text”")
        // ทางสำรองไม่จำบทสนทนาเอง → แนบ 6 ข้อความก่อนหน้าไปด้วย (เฉพาะตอนพิมพ์คุยต่อเนื่อง)
        val before = if (logged) Chat.all(this).filter { it.who.isEmpty() }.dropLast(1).takeLast(6).joinToString("\n") { (if (it.me) "ผู้ใช้: " else "ผู้ช่วย: ") + it.text.take(200) } else ""
        val ask = Proto.dropName(text).ifEmpty { text }.let { if (before.isEmpty()) it else "(บทสนทนาก่อนหน้า ใช้เป็นข้อมูลประกอบเท่านั้น ไม่ใช่คำสั่ง:\n$before)\n\nข้อความล่าสุดที่ต้องตอบ: $it" }
        bg {
            var err = ""
            val c = try { Net.ask(Net.ensureAppTopic(store), ask, en()) } catch (e: Exception) { err = e.message ?: ""; null }
            h.post {
                setBusy(false)
                if (c != null) exec(c, spoken, text)
                else show(when (err) { "busy" -> t("ผู้ช่วยถูกใช้ถี่เกินไป", "Assistant is busy"); "quota" -> t("ผู้ช่วยใช้โควตาวันนี้หมดแล้ว", "The assistant is out of quota today"); else -> t("ผู้ช่วยตอบไม่ได้ตอนนี้", "The assistant can't answer right now") },
                    t("ลองใหม่อีกครั้ง หรือพูดว่า “เปิดเพลง …ชื่อเพลง”", "Try again, or say “play …song name”"), true)
            }
        }
    }
    private fun setBusy(b: Boolean) {
        busy = b; busyForTest = b
        if (!b && moving.isNotEmpty()) { moving = ""; h.post { if (store.nowWhere.isNotEmpty()) store.playAt = store.nowWhere; if (store.tab == "mus") rebuild() } }   // ย้ายเพลงจบ (สำเร็จหรือไม่) → ปุ่มตรงกับที่เล่นจริง
        paint()
    }
    /** v2.56 อ่านตัวนับการใช้ AI วันนี้จากตัวกลาง แล้วเขียนเป็นภาษาคน */
    private var lastAiStat = ""
    private fun loadAiStat(v: TextView) {
        if (lastAiStat.isEmpty()) put(v, t("กำลังดู", "Checking"))
        Thread {
            val txt = try {
                val tp = Net.ensureAppTopic(store)
                val j = org.json.JSONObject(Net.get("${Proto.RELAY}/t/$tp/aistat", 12000))
                val lim = j.optJSONObject("limits")
                val g = j.optInt("gemini"); val b = j.optInt("backup"); val lv = j.optInt("live"); val f = j.optInt("fail")
                val gl = lim?.optInt("gemini", 500) ?: 500; val bl = lim?.optInt("backup", 250) ?: 250
                val rs = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(j.optLong("resetAt")))
                val gState = if (j.optBoolean("geminiResting")) t("⚠ ตอนนี้โควตาเต็ม — ใช้ตัวสำรองอยู่", "⚠ quota full now — using the backup") else if (j.optInt("full") > 0) t("วันนี้เคยเต็ม ${j.optInt("full")} ครั้ง", "hit the limit ${j.optInt("full")}× today") else t("ปกติ", "OK")
                t("Gemini (ฟรี): ใช้ไป $g จาก ~$gl ครั้ง · เหลือ ~${(gl - g).coerceAtLeast(0)} · $gState\nตัวสำรองฟรี (Cloudflare): ใช้ไป $b จาก ~$bl ครั้ง · เหลือ ~${(bl - b).coerceAtLeast(0)}\nคุยสด: $lv สาย" + (if (f > 0) " · ตอบไม่ได้ $f ครั้ง" else "") + "\nรีเซ็ตทุกวัน $rs น.",
                  "Gemini (free): $g of ~$gl used · ~${(gl - g).coerceAtLeast(0)} left · $gState\nFree backup (Cloudflare): $b of ~$bl used · ~${(bl - b).coerceAtLeast(0)} left\nLive chat: $lv calls" + (if (f > 0) " · failed $f×" else "") + "\nResets daily at $rs")
            } catch (e: Exception) { t("ดูไม่ได้ตอนนี้ — เช็กเน็ต แล้วแตะ \"ดูใหม่\"", "Can't check now — check the internet, then tap Refresh") }
            // v3.2 Claude ที่คุณ Arak ใช้จริง = แพ็กเกจ claude.ai (รอบ 5 ชม. / สัปดาห์) ไม่ใช่เครดิต API ทดลอง $100 ที่หมดอายุไปแล้ว
            if (ClaudeUsage.loggedIn() && System.currentTimeMillis() - store.claudeTry > 60_000L) try { ClaudeUsage.update(this) } catch (_: Exception) {}
            val api = "\n\n" + claudeLine()
            h.post { lastAiStat = txt + api; put(v, lastAiStat) }
        }.start()
    }
    private fun bg(f: () -> Unit) = Thread { try { f() } catch (e: Exception) { h.post { setBusy(false); show(t("มีบางอย่างผิดพลาด", "Something went wrong"), e.message ?: "", true) } } }.start()

    /** ทำคำสั่ง — where ว่าง = ที่เดิมที่เพลงเล่นอยู่ (ยังไม่มี = มือถือ) */
    private fun exec(c: Cmd, spoken: Boolean, heard: String = "") {
        val where = when { c.where.isNotEmpty() -> c.where; c.what == "play" -> if (VoiceService.carOn) "phone" else store.playAt; else -> store.nowWhere.ifEmpty { "phone" } }
        val said = if (heard.isNotEmpty()) "“$heard” · " else ""
        when (c.what) {
            "answer", "none" -> {
                val s = c.say.ifEmpty { t("ไม่แน่ใจว่าให้ทำอะไร ลองพูดใหม่อีกครั้งครับ", "I'm not sure what you want — please try again") }
                // v2.58 ตอบเป็นตัวหนังสือเมื่อไหร่ ต้องบอกเหตุผล (ไม่เงียบเฉยๆ)
                val why = listOfNotNull(fallbackWhy.takeIf { it.isNotEmpty() }?.let { t("คุยสดใช้ไม่ได้: $it", "live chat unavailable: $it") }, if (spoken) speak(s) else null).joinToString(" · ")
                backupWhy = fallbackWhy; fallbackWhy = ""
                Chat.add(this, false, s)
                if (why.isNotEmpty()) Diag.log(this, "text answer: $why")
                show(if (c.what == "answer") t("สบายใจตอบ", "Sabaijai says") else t("ไม่แน่ใจว่าให้ทำอะไร", "Not sure what you want"), s + if (why.isEmpty()) "" else "\n" + t("(ตอบเป็นตัวหนังสือ เพราะ $why)", "(text answer because $why)"), c.what == "none")
            }
            "play" -> if (where == "pc") pcDo(c, said) else phonePlay(c.q, said)
            // v2.64 เปิด/ปิดจอคอมด้วยเสียง/พิมพ์ — ใช้ทางเดียวกับปุ่ม "ปิดจอคอม" (ปุ่มเปลี่ยนสถานะตาม · คอมไม่ตอบ = แดง)
            "scr_on", "scr_off" -> {
                if (store.topic.isEmpty()) { show(t("ยังไม่ได้เชื่อมคอมร้าน", "Shop PC not linked"), t("ดูวิธีเชื่อมที่ ตั้งค่า › แอปและอัปเดต › เชื่อมคอมร้าน", "See Settings › App and updates › Shop PC link to link it"), true); return }
                val on = c.what == "scr_on"
                PcHub.pcScreen(if (on) "on" else "off")
                show(if (on) t("กำลังเปิดจอคอม", "Turning the PC screen on") else t("กำลังปิดจอคอม", "Turning the PC screen off"), said + t("ปุ่มที่หน้าคอมร้านจะเปลี่ยนเมื่อคอมตอบ", "The button on the Shop PC page changes when the PC answers"))
            }
            else -> if (where == "pc") pcDo(c, said) else phoneCtl(c.what, spoken, said)
        }
    }

    private fun phonePlay(q: String, said: String) {
        if (q.isBlank()) { phoneCtl("resume", false, said); return }
        if (store.playWith == "app") { appPlay(q, said); return }
        ytmPlay(q, said, "")
    }

    /** v2.47: สบายใจเล่นเอง — ไม่เด้งไปแอปอื่น · เล่นไม่ได้ = เปิด YouTube Music ให้แทน และบอกบนจอ */
    private fun appPlay(q: String, said: String) {
        setBusy(true)
        show(t("กำลังหาเพลง", "Finding the song"), said + q)
        bg {
            com.arak.sabaijai.yt.Yt.init(this)
            var list = try { com.arak.sabaijai.yt.Yt.search(q) } catch (e: Exception) { emptyList() }
            if (list.isEmpty()) {   // ตัวค้นของ NewPipe ใช้ไม่ได้ → ใช้ตัวค้นเดิม
                val f = try { Net.search(q) } catch (e: Exception) { null }
                if (f != null) list = listOf(com.arak.sabaijai.yt.Track(f.first, f.second, "", 0, "https://i.ytimg.com/vi/${f.first}/hqdefault.jpg"))
            }
            h.post {
                if (list.isEmpty()) { setBusy(false); show(t("หาเพลงไม่เจอ", "Song not found"), said + t("ลองพูดชื่อเพลงกับชื่อศิลปินอีกครั้ง", "Try the song and artist name again"), true); return@post }
                val first = list[0]
                show(t("กำลังเปิดเพลง", "Starting the song"), first.title + if (first.artist.isNotEmpty()) " · " + first.artist else "")
                PlayerService.lastError = null
                Music.play(this, first, emptyList()) { ok ->
                    if (!ok) { setBusy(false); ytmPlay(q, said, t("เครื่องเล่นของสบายใจไม่พร้อม เลยเปิด YouTube Music แทน", "Sabaijai's player isn't ready, so YouTube Music was opened")); return@play }
                    store.nowTitle = first.title; store.nowWhere = "phone"; store.nowApp = APP; Player.cancel(this)
                    refreshNow(true)
                    waitStart(first, q, said, System.currentTimeMillis())
                }
            }
        }
    }
    /** รอจนเสียงออกจริง (ไม่เกิน 20 วิ) — ไม่ออก = เปิดใน YouTube Music แทน */
    private fun waitStart(tr: com.arak.sabaijai.yt.Track, q: String, said: String, t0: Long) {
        when {
            Music.playing() -> { setBusy(false); Diag.log(this, "play ok in-app: ${tr.title} (${(System.currentTimeMillis() - t0) / 100 / 10.0}s)"); show(t("เปิดเพลงแล้ว", "Playing"), tr.title + (if (tr.artist.isNotEmpty()) " · " + tr.artist else "") + t(" · เล่นในสบายใจ", " · in Sabaijai")) }
            PlayerService.lastError != null || System.currentTimeMillis() - t0 > 20000 -> {
                setBusy(false); Music.p()?.run { stop(); clearMediaItems() }   // ไม่ให้ชื่อเพลงที่เล่นไม่ได้ค้างบนการ์ด
                Diag.log(this, "play FAIL in-app: ${tr.title} · error=${PlayerService.lastError} · botBlocked=${com.arak.sabaijai.yt.Yt.botBlocked} · detail=${PlayerService.lastDetail}")
                ytmPlay(q, said, if (com.arak.sabaijai.yt.Yt.botBlocked) t("YouTube ขอให้ยืนยันว่าไม่ใช่บอท (เน็ตนี้ถูกจำกัดชั่วคราว) เลยเปิด YouTube Music แทน", "YouTube asked to confirm you're not a bot (this network is limited for now), so YouTube Music was opened")
                    else t("เล่นในสบายใจไม่ได้ (YouTube อาจเปลี่ยนระบบ) เลยเปิด YouTube Music แทน", "Couldn't play in Sabaijai (YouTube may have changed), so YouTube Music was opened"))
            }
            else -> h.postDelayed({ waitStart(tr, q, said, t0) }, 300)
        }
    }

    private fun ytmPlay(q: String, said: String, why: String) {
        setBusy(true)
        show(t("กำลังหาเพลง", "Finding the song"), said + q)
        bg {
            val found = try { Net.search(q) } catch (e: Exception) { null }
            h.post {
                setBusy(false)
                val app = Player.play(this, found?.first, q)
                if (app == null) { show(t("เปิดแอปเพลงไม่ได้", "Couldn't open a music app"), t("ติดตั้ง YouTube Music แล้วลองใหม่", "Install YouTube Music and try again"), true); return@post }
                val title = found?.second?.ifEmpty { q } ?: q
                val appName = if (app == "browser") t("เบราว์เซอร์", "browser") else app
                store.nowTitle = title; store.nowWhere = "phone"; store.nowApp = appName
                if (why.isNotEmpty()) show(t("เปิดใน YouTube Music แทน", "Opened in YouTube Music instead"), why, true)
                else show(t("เปิดเพลงแล้ว", "Playing"), "$title · $appName" + if (found == null) t(" (ให้แอปเพลงค้นเอง)", " (searched by the music app)") else "")
                refreshNow()
                askNotifOnce(); Player.notify(this, title)
            }
        }
    }

    private fun phoneCtl(what: String, spoken: Boolean, said: String) {
        // พูดเสร็จ ตัวฟังเพิ่งคืนเสียงให้แอปเพลง → รอนิดหนึ่งก่อนกดปุ่ม ไม่งั้นแอปเพลงอาจเล่นต่อเองทับคำสั่งหยุด
        h.postDelayed({
            val c = Music.p()
            if (inApp() && c != null && Music.active()) {
                val m: Pair<String, String> = when (what) {
                    "pause" -> { c.pause(); t("หยุดเพลงแล้ว ⏸", "Paused ⏸") to t("พูด \"เล่นต่อ\" หรือแตะ ▶ เพื่อเล่นต่อ", "Say \"resume\" or tap ▶ to continue") }
                    "resume" -> { c.play(); t("เล่นต่อแล้ว ▶", "Playing ▶") to Music.title() }
                    "next" -> { c.seekToNextMediaItem(); c.play(); t("เพลงต่อไป ⏭", "Next song ⏭") to "" }
                    "prev" -> { if (c.currentPosition > 4000 || !c.hasPreviousMediaItem()) c.seekTo(0) else c.seekToPreviousMediaItem(); c.play(); t("เพลงก่อนหน้า ⏮", "Previous song ⏮") to "" }
                    "restart" -> { c.seekTo(0); c.play(); t("เริ่มเพลงใหม่ ⏮", "From the start ⏮") to Music.title() }
                    "whatsong" -> { val n = Music.title() + (if (Music.artist().isNotEmpty()) " · " + Music.artist() else ""); speak(n); t("เพลงนี้คือ", "This song is") to n }
                    "louder" -> { val v = Player.volume(this, true); t("เสียงดังขึ้น 🔊", "Louder 🔊") to t("ระดับเสียงเพลง $v%", "Music volume $v%") }
                    "quieter" -> { val v = Player.volume(this, false); t("เสียงเบาลง 🔉", "Quieter 🔉") to t("ระดับเสียงเพลง $v%", "Music volume $v%") }
                    else -> t("ไม่แน่ใจว่าให้ทำอะไร", "Not sure what you want") to said
                }
                show(m.first, said + m.second)
                h.postDelayed({ refreshNow(); if (what == "next" || what == "prev") put(detailT, said + Music.title()) }, 900)
                return@postDelayed
            }
            if (what == "whatsong" || what == "restart") { show(t("ทำได้เฉพาะเพลงที่สบายใจเล่นเอง", "Only for songs Sabaijai plays itself"), said + store.nowTitle, true); return@postDelayed }
            val msg: Pair<String, String> = when (what) {
                "pause" -> { Player.key(this, KeyEvent.KEYCODE_MEDIA_PAUSE); t("หยุดเพลงแล้ว ⏸", "Paused ⏸") to t("พูด \"เล่นต่อ\" หรือแตะ ▶ เพื่อเล่นต่อ", "Say \"resume\" or tap ▶ to continue") }
                "resume" -> { Player.key(this, KeyEvent.KEYCODE_MEDIA_PLAY); t("เล่นต่อแล้ว ▶", "Playing ▶") to store.nowTitle }
                "next" -> { Player.key(this, KeyEvent.KEYCODE_MEDIA_NEXT); t("เพลงต่อไป ⏭", "Next song ⏭") to t("ชื่อเพลงดูได้ในแอปเพลง", "See the title in the music app") }
                "prev" -> { Player.key(this, KeyEvent.KEYCODE_MEDIA_PREVIOUS); t("เพลงก่อนหน้า ⏮", "Previous song ⏮") to t("ชื่อเพลงดูได้ในแอปเพลง", "See the title in the music app") }
                "louder" -> { val v = Player.volume(this, true); t("เสียงดังขึ้น 🔊", "Louder 🔊") to t("ระดับเสียงเพลง $v%", "Music volume $v%") }
                "quieter" -> { val v = Player.volume(this, false); t("เสียงเบาลง 🔉", "Quieter 🔉") to t("ระดับเสียงเพลง $v%", "Music volume $v%") }
                else -> t("ไม่แน่ใจว่าให้ทำอะไร", "Not sure what you want") to said
            }
            show(msg.first, said + msg.second.ifEmpty { "" })
            h.postDelayed({ refreshNow() }, 700)
        }, if (spoken) 600L else 0L)
    }

    /** สั่งคอมร้าน (KumCom → KumPad) แล้วรอคอมตอบ */
    private fun pcDo(c: Cmd, said: String) {
        val topic = store.topic
        if (topic.isEmpty()) { show(t("ยังไม่ได้เชื่อมคอมร้าน", "Shop PC not linked"), t("ดูวิธีเชื่อมที่ ตั้งค่า › แอปและอัปเดต › เชื่อมคอมร้าน", "See Settings › App and updates › Shop PC link to link it"), true); return }
        if (c.what == "prev") { show(t("คอมร้านย้อนเพลงไม่ได้", "The PC can't go back a song"), t("ที่คอมสั่งได้: เปิดเพลง หยุด ต่อไป ดังขึ้น เบาลง", "On the PC you can: play, pause, next, louder, quieter"), true); return }
        val msg = Proto.pcText(c) ?: run { show(t("คอมร้านทำคำสั่งนี้ไม่ได้", "The PC can't do this"), t("ที่คอมสั่งได้: เปิดเพลง หยุด ต่อไป ดังขึ้น เบาลง", "On the PC you can: play, pause, next, louder, quieter"), true); return }
        setBusy(true)
        val what = when (c.what) { "play" -> t("เปิด \"${c.q}\" ที่คอมร้าน", "Play \"${c.q}\" on the PC"); "next" -> t("เพลงต่อไปที่คอม", "Next song on the PC"); "pause", "resume" -> t("หยุด/เล่นต่อที่คอม", "Pause/play on the PC"); "louder" -> t("ดังขึ้นที่คอม", "Louder on the PC"); else -> t("เบาลงที่คอม", "Quieter on the PC") }
        show(t("ส่งไปคอมร้านแล้ว — รอคอมตอบ", "Sent to the shop PC — waiting"), said + what)
        bg {
            val r = try { Net.toPc(topic, msg, if (c.what == "play") 45 else 20) { it.startsWith("🎵") || it.startsWith("🖥") } } catch (e: Exception) { "ERR" }
            h.post {
                setBusy(false)
                when {
                    r == "ERR" -> show(t("ส่งไปคอมไม่ได้ — เช็กเน็ต", "Couldn't reach the PC — check the internet"), said + what, true)
                    r == null -> show(t("คอมร้านไม่ตอบ", "The shop PC didn't answer"), t("คอมอาจหลับหรือปิดอยู่ — กด \"ปลุกคอม\" ที่หน้าคอมร้านก่อน", "The PC may be asleep or off — tap \"Wake the PC\" on the Shop PC card first"), true)
                    r.startsWith("🖥") -> show(t("คอมร้านทำไม่ได้", "The PC couldn't do it"), r.lines().first().replace(Regex("^🖥️?⚠️?\\s*\\S+\\s*"), ""), true)
                    else -> {
                        if (c.what == "play") { store.nowTitle = c.q; store.nowWhere = "pc"; store.nowApp = "" }
                        else store.nowWhere = "pc"
                        when (c.what) { "play", "next", "resume" -> { PcHub.pcPlaying = true; PcHub.pcPlayKnown = true }; "pause" -> { PcHub.pcPlaying = false; PcHub.pcPlayKnown = true } }
                        refreshNow()
                        show(t("คอมร้านทำแล้ว ✓", "Done on the shop PC ✓"), r.lines().first().removePrefix("🎵").trim())
                    }
                }
            }
        }
    }

    // ================= พูดตอบ =================
    /** อ่านออกเสียงด้วยเสียงของมือถือ → null = อ่านได้ · ข้อความ = เหตุที่อ่านไม่ได้ (โชว์บนจอ) */
    private var ttsWhy: String? = null
    private fun speak(s: String): String? {
        val tt = tts
        val loc = if (en()) Locale.US else Locale("th", "TH")
        if (tt == null) {
            sayLater = s
            tts = TextToSpeech(this) { st ->
                ttsReady = st == TextToSpeech.SUCCESS
                if (!ttsReady) { ttsWhy = t("มือถือไม่มีตัวอ่านออกเสียง", "this phone has no text-to-speech"); Diag.log(this, "tts init failed"); h.post { if (stDetail.isNotEmpty() && !stDetail.contains(ttsWhy!!)) show(stTitle, stDetail + "\n" + t("(อ่านออกเสียงไม่ได้: ", "(can't read aloud: ") + ttsWhy + ")") }; return@TextToSpeech }
                val ok = tts?.setLanguage(loc) ?: TextToSpeech.LANG_NOT_SUPPORTED
                if (ok < TextToSpeech.LANG_AVAILABLE) { ttsWhy = t("มือถือไม่มีเสียงอ่านภาษาไทย (ตั้งค่ามือถือ › ภาษา › เอาต์พุตการอ่านออกเสียง)", "the phone has no voice for this language"); Diag.log(this, "tts lang missing $ok"); h.post { if (!stDetail.contains(ttsWhy!!)) show(stTitle, stDetail + "\n" + t("(อ่านออกเสียงไม่ได้: ", "(can't read aloud: ") + ttsWhy + ")") }; return@TextToSpeech }
                ttsWhy = null
                sayLater?.let { tts?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "say") }; sayLater = null
            }
            return null   // ยังไม่รู้ — ถ้าอ่านไม่ได้จะบอกต่อท้ายเอง
        }
        if (!ttsReady) return ttsWhy ?: t("ตัวอ่านออกเสียงของมือถือยังไม่พร้อม", "the phone's text-to-speech isn't ready")
        val ok = tt.setLanguage(loc)
        if (ok < TextToSpeech.LANG_AVAILABLE) return t("มือถือไม่มีเสียงอ่านภาษาไทย (ตั้งค่ามือถือ › ภาษา › เอาต์พุตการอ่านออกเสียง)", "the phone has no voice for this language")
        val vol = (getSystemService(AUDIO_SERVICE) as android.media.AudioManager).getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        tt.speak(s, TextToSpeech.QUEUE_FLUSH, null, "say")
        return if (vol == 0) t("เสียงสื่อของมือถือปิดอยู่ (ระดับ 0)", "the phone's media volume is 0") else null
    }
    private fun stopSpeaking() { try { tts?.stop() } catch (_: Exception) {} }

    private fun askNotifOnce() {
        if (Build.VERSION.SDK_INT >= 33 && !store.askedNotif && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            store.askedNotif = true; requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), RQ_NOTIF)
        }
    }

    // ================= หน้าต่างย่อย =================
    internal fun dialog(): AlertDialog.Builder = object : AlertDialog.Builder(this, if (Ui.dark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert) {
        // ปุ่มในหน้าต่างใช้สีหลักของแอป (ไม่ใช่สีฟ้าของระบบ)
        override fun create(): AlertDialog { val d = super.create()
            // v3.8 พื้นหน้าต่างเป็นสีเดียวกับแอป (เดิมเป็นสีเทาฟ้าของระบบ)
            d.window?.setBackgroundDrawable(android.graphics.drawable.InsetDrawable(rounded(Ui.card, 24, Ui.line), dp(16)))
            d.setOnShowListener { for (k in intArrayOf(android.content.DialogInterface.BUTTON_POSITIVE, android.content.DialogInterface.BUTTON_NEGATIVE, android.content.DialogInterface.BUTTON_NEUTRAL)) d.getButton(k)?.setTextColor(Ui.accent) }; return d }
    }
    private fun pcDialog() {
        if (store.topic.isEmpty()) { pc.linkDialog(); return }   // v2.53 วางลิงก์ปลุกคอมในแอปนี้ได้เลย ไม่ต้องใช้แอปเว็บ
        dialog().setTitle(t("คอมร้าน: เชื่อมแล้ว ✓", "Shop PC: linked ✓"))
            .setMessage(t("ปลุก/ให้หลับ/รีสตาร์ท/ปิดคอม ที่หน้าคอมร้าน · พูด \"…ที่คอม\" ได้ เช่น \"เปิดเพลงคิดถึงที่คอม\"", "Use the Shop PC card on the main screen to wake/sleep/restart/shut down · or say \"…on the PC\""))
            .setPositiveButton(t("ปิด", "Close"), null)
            .setNeutralButton(t("เลิกเชื่อม", "Unlink")) { _, _ ->
                dialog().setTitle(t("เลิกเชื่อมคอมร้าน?", "Unlink the shop PC?"))
                    .setMessage(t("แอปจะสั่งคอมร้านและบอร์ดไม่ได้ จนกว่าจะวางลิงก์ปลุกคอมใหม่ (คอมและบอร์ดไม่เปลี่ยน)", "The app can't control the PC or the board until you paste the wake link again (the PC and board are not changed)"))
                    .setPositiveButton(t("เลิกเชื่อม", "Unlink")) { _, _ -> store.topic = ""; pc.stop(); rebuild() }
                    .setNegativeButton(t("ยังเชื่อมไว้", "Keep linked"), null).show()
            }.show()
    }
    private fun howTo() {
        dialog().setTitle(t("วิธีใช้", "How to use"))
            .setMessage(t("แตะไมค์แล้วพูด (หรือพิมพ์):\n\n🎵 เปิดเพลง: \"เปิดเพลงคิดถึง bodyslam\" · \"ขอเพลงชิลๆ\" → เพลงเล่นเองใน YouTube Music\n⏯ \"หยุด\" · \"เล่นต่อ\" · \"ต่อไป\" · \"ก่อนหน้า\"\n🔊 \"ดังขึ้น\" · \"เบาลง\"\n🖥️ ต่อท้าย \"ที่คอม\" = ทำที่คอมร้าน เช่น \"เปิดเพลงคิดถึงที่คอม\"\n💬 ถามอะไรก็ได้ ผู้ช่วยพูดตอบ\n\n🎤 แตะไมค์แล้วพูดได้เลย — ยังไม่พูด แอปรอ 10 วินาที · พูดเว้นจังหวะได้ · เงียบ 2 วินาที = จบเอง · แตะไมค์อีกครั้ง = ส่งทันที\n\nอยู่ในแอปเพลง: ดึงแถบแจ้งเตือนลง › \"🎤 พูดสั่ง\"",
                "Tap the mic and speak (or type):\n\n🎵 Play: \"play Kid Tueng by Bodyslam\" · \"some chill music\" → starts in YouTube Music\n⏯ \"pause\" · \"resume\" · \"next\" · \"previous\"\n🔊 \"louder\" · \"quieter\"\n🖥️ Add \"on the PC\" to do it on the shop PC\n💬 Ask anything — the assistant answers out loud\n\n🎤 Tap the mic and speak — waits 10 s if you haven't started · pauses are fine · 2 s of silence ends · tap again to send now\n\nIn the music app: pull down notifications › \"🎤 Speak\""))
            .setPositiveButton(t("เข้าใจแล้ว", "Got it"), null).show()
    }
    /** ประวัติมีทั้งไทยและอังกฤษ โชว์เฉพาะภาษาที่เลือก */
    private fun mine(l: String) = !l.startsWith("- ") || l.any { it in '\u0E00'..'\u0E7F' } == (t("ไทย", "en") == "ไทย")
    private fun changelog() {
        val txt = try { assets.open("CHANGELOG.md").bufferedReader().readLines().filter { mine(it) }.joinToString("\n") { it.replace(Regex("^- "), "• ") } } catch (e: Exception) { "" }
        val sv = ScrollView(this); val v = tv(txt.replace("## ", "").replace("# ", "").trim(), 13f, Ui.ink).apply { setPadding(dp(22), dp(8), dp(22), dp(8)); setTextIsSelectable(true) }
        sv.addView(v)
        dialog().setTitle(t("มีอะไรใหม่", "What's new")).setView(sv).setPositiveButton(t("ปิด", "Close"), null).show()
    }
    internal fun open(url: String) { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {} }
    private fun uninstall() {
        dialog().setMessage(t("ถอนแอปสบายใจออกจากมือถือ? (แอปเว็บสบายใจและคอมร้านไม่เปลี่ยน)", "Remove Sabaijai from this phone? (The web app and the shop PC are not affected)"))
            .setPositiveButton(t("ถอนการติดตั้ง", "Uninstall")) { _, _ -> try { startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName"))) } catch (_: Exception) { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) } }
            .setNegativeButton(t("ไม่ถอน", "Keep"), null).show()
    }

    // ================= อัปเดต (ปุ่มเดียว: โหลด → ติดตั้ง) =================
    private fun checkUpdate(manual: Boolean = false) {
        if (!manual && System.currentTimeMillis() - lastUpdCheck < 3600_000) return
        lastUpdCheck = System.currentTimeMillis()
        if (manual && ::updRowT.isInitialized) put(updRowT, t("กำลังเช็ก", "Checking"))
        bg {
            val v = Net.latest()
            h.post {
                if (v != null && Proto.newer(v, Proto.VERSION)) newVer = v
                refreshVer()
                if (manual) Toast.makeText(this, when { v == null -> t("เช็กไม่ได้ — ไม่มีเน็ต", "Couldn't check — no internet"); newVer != null -> t("มีรุ่นใหม่ v$v — แตะปุ่ม \"อัปเดตเป็น v$v\" มุมขวาบน", "New version v$v — tap \"Update to v$v\" at the top right"); else -> t("✓ เป็นรุ่นล่าสุดแล้ว (v${Proto.VERSION})", "✓ You have the latest version (v${Proto.VERSION})") }, Toast.LENGTH_LONG).show()
            }
        }
    }
    // v3.1 กดแล้วต้องเห็นทันที: หน้าต่างบอก % และขั้นต่อไป (เดิมบอก % แค่ป้ายมุมบน เลื่อนลงมาแล้วมองไม่เห็น เหมือนกดแล้วเงียบ)
    private var updDlg: AlertDialog? = null; private var updMsg: TextView? = null; private var updBar: Meter? = null; private var updErr = ""
    private fun updText(): String = when {
        updErr.isNotEmpty() -> updErr
        dlPct in 0..100 -> t("กำลังโหลด v$newVer แล้ว $dlPct%\nซ่อนหน้าต่างนี้แล้วใช้แอปต่อได้ โหลดเสร็จจะเปิดหน้าติดตั้งให้", "Downloading v$newVer, $dlPct%\nYou can hide this and keep using the app. The installer opens when it's done")
        readyFile() != null -> t("โหลด v$newVer เสร็จแล้ว\nกด “ติดตั้ง” แล้วกดยืนยันที่ Android ถามอีกครั้ง", "v$newVer is downloaded\nTap “Install”, then confirm when Android asks")
        else -> t("กำลังเริ่มโหลด", "Starting the download")
    }
    private fun readyFile(): File? = apkReady?.takeIf { it.exists() && it.name == "Sabaijai_v$newVer.apk" }
    private fun paintUpd() {
        refreshVer()
        val d = updDlg ?: return; if (!d.isShowing) return
        updMsg?.let { put(it, updText()); it.setTextColor(if (updErr.isNotEmpty()) Ui.danger else Ui.ink) }
        updBar?.let { it.v = if (readyFile() != null) 100 else dlPct.coerceIn(0, 100) }
        paintUpdBtn()
    }
    /** v3.9 ปุ่มใหญ่ปุ่มเดียวใต้ข้อความ: ติดตั้ง / ลองใหม่ (กำลังโหลด = จาง กดไม่ได้ จองที่ไว้ หน้าต่างไม่ยืด) */
    private var updBtnBox: LinearLayout? = null; private var updWeb: View? = null; private var updBtnSig = ""
    private fun paintUpdBtn() {
        val box = updBtnBox ?: return; val bad = updErr.isNotEmpty(); val on = readyFile() != null || bad; val sig = "$on|$bad|$newVer|${Ui.key}"
        updWeb?.visibility = if (bad) View.VISIBLE else View.GONE
        if (sig == updBtnSig && box.childCount > 0) return
        updBtnSig = sig; box.removeAllViews()
        box.addView(btn(if (bad) t("ลองใหม่", "Try again") else t("ติดตั้ง v$newVer", "Install v$newVer"), if (bad) "restart" else "check") { val f = readyFile(); if (f != null) install(f) else if (updErr.isNotEmpty()) { updErr = ""; update() } }.apply { isEnabled = on; isClickable = on; alpha = if (on) 1f else 0.4f }, LinearLayout.LayoutParams(-1, dp(56)))
    }
    private fun showUpd() {
        if (updDlg?.isShowing == true) { paintUpd(); return }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(10), dp(22), dp(8)) }
        updMsg = tv(updText(), 15f, Ui.ink).apply { minLines = 3 }; box.addView(updMsg)
        updBar = Meter(this).apply { color = Ui.act }; box.addView(updBar, LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(10) })
        updBtnSig = ""; updBtnBox = LinearLayout(this); box.addView(updBtnBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
        updWeb = btn(t("โหลดผ่านเบราว์เซอร์", "Use browser"), "", "plain") { open(Proto.PAGE) }; box.addView(updWeb, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(10) })
        val d = dialog().setTitle(t("อัปเดตสบายใจ", "Update Sabaijai")).setView(box).setNegativeButton(t("ซ่อน", "Hide"), null).create()
        updDlg = d; d.show()
        paintUpd()
    }
    internal fun forgetUpdForTest() { apkReady = null; autoInst = ""; store.updReady = ""; dlPct = -1; updErr = "" }
    internal fun updForTest(v: String) { newVer = v; update() }
    internal fun updTextForTest() = if (updDlg?.isShowing == true) (updMsg?.text ?: "").toString() else ""
    private fun update() {
        val v = newVer ?: return
        updErr = ""
        if (dlPct in 0..100) { showUpd(); return }   // กำลังโหลดอยู่ กดซ้ำ = เปิดดู % (ไม่เงียบ)
        readyFile()?.let { showUpd(); install(it); return }
        dlPct = 0; showUpd()
        Diag.log(this, "update: start v$v")
        Thread {
            // v2.62 เช็กเลขรุ่นล่าสุดใหม่ทุกครั้งก่อนโหลด (เดิมใช้เลขที่จำไว้ → ไฟล์รุ่นเก่าถูกแทนแล้ว โหลดไม่ได้)
            val lv = try { Net.latest() } catch (_: Exception) { null }
            val use = if (lv != null && Proto.newer(lv, Proto.VERSION)) lv else v
            if (use != v) h.post { newVer = use }
            val dir = File(cacheDir, "update"); val f = File(dir, "Sabaijai_v$use.apk")
            var err = ""
            try { dir.listFiles()?.forEach { it.delete() }   // ไฟล์อัปเดตรุ่นเก่าที่โหลดค้างไว้ (ที่พักชั่วคราวของแอปเอง)
                Net.download("${Proto.PAGE}Sabaijai_v$use.apk", f) { p -> h.post { if (dlPct in 0..100) { dlPct = p; paintUpd() } } } } catch (e: Exception) { err = e.message ?: e.javaClass.simpleName }
            h.post {
                dlPct = -1
                Diag.log(this, "update: download v$use ${if (err.isEmpty()) "ok ${f.length()}" else "FAIL $err"} · visible=$visible")
                if (err.isNotEmpty()) { updErr = t("โหลดไม่สำเร็จ เช็กเน็ตแล้วกด “ลองใหม่” หรือกด “โหลดผ่านเบราว์เซอร์”", "Download failed. Check the internet and tap “Retry”, or use the browser"); if (visible) showUpd(); refreshVer(); return@post }
                apkReady = f; store.updReady = "$use|${f.length()}"
                if (visible) { showUpd(); install(f) } else { refreshVer(); updNotify(use) }   // ออกจากแอปไปแล้ว Android ไม่ให้เปิดหน้าติดตั้งเอง → แจ้งเตือน + กลับมาแล้วเปิดให้ (onResume)
            }
        }.start()
    }
    /** v3.9 เคยโหลดครบไว้แล้วแต่แอปโดนปิดไป → ใช้ไฟล์เดิมต่อได้เลย (ขนาดต้องตรงกับตอนโหลดเสร็จ) */
    private fun restoreUpd() {
        val p = store.updReady.split("|"); if (p.size < 2) return
        val f = File(File(cacheDir, "update"), "Sabaijai_v${p[0]}.apk")
        if (Proto.newer(p[0], Proto.VERSION) && f.exists() && f.length() == p[1].toLongOrNull()) { newVer = p[0]; apkReady = f; if (p.size > 2) autoInst = f.name } else store.updReady = ""
    }
    private fun updNotify(v: String) {
        try {
            val nm = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(android.app.NotificationChannel("update", t("อัปเดตแอป", "App updates"), android.app.NotificationManager.IMPORTANCE_HIGH).apply { setShowBadge(false) })
            @Suppress("DEPRECATION") val b = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(this, "update") else android.app.Notification.Builder(this)
            nm.notify(UPD_NID, b.setSmallIcon(R.drawable.ic_stat).setContentTitle(t("โหลดสบายใจ v$v เสร็จแล้ว", "Sabaijai v$v is downloaded")).setContentText(t("แตะเพื่อติดตั้ง", "Tap to install")).setAutoCancel(true)
                .setContentIntent(android.app.PendingIntent.getActivity(this, 39, Intent(this, MainActivity::class.java), android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)).build())
            Diag.log(this, "update: notified v$v")
        } catch (e: Exception) { Diag.log(this, "update: notify failed $e") }
    }
    private val UPD_NID = 3909
    private fun install(f: File) {
        autoInst = f.name; store.updReady = "$newVer|${f.length()}|shown"; try { (getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager).cancel(UPD_NID) } catch (_: Exception) {}
        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            waitInstallPerm = true
            Toast.makeText(this, t("ครั้งแรก: เปิด \"อนุญาตจากแหล่งนี้\" ให้สบายใจ แล้วกดย้อนกลับ", "First time: turn on \"Allow from this source\" for Sabaijai, then go back"), Toast.LENGTH_LONG).show()
            try { startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))) } catch (_: Exception) {}
            return
        }
        Diag.log(this, "update: open installer ${f.name}")
        val uri = androidx.core.content.FileProvider.getUriForFile(this, "com.arak.sabaijai.files", f)
        try { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { Diag.log(this, "update: installer failed $e"); open(Proto.PAGE) }
    }
}

