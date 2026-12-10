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
        /** ใช้ในชุดทดสอบเท่านั้น */
        @Volatile var current: MainActivity? = null
        const val APP = "Sabaijai"
        private const val RQ_MIC = 11; private const val RQ_NOTIF = 12; private const val RQ_BT = 14; private const val RQ_MIC_READY = 16
    }
    // ---------- ใช้ในชุดทดสอบ ----------
    fun runForTest(text: String) = h.post { run(text, false) }
    fun statusForTest() = statusT.text.toString() + " | " + detailT.text.toString()
    fun scrollYForTest() = scroller?.scrollY ?: -1
    fun setLangForTest(l: String) { store.lang = l; rebuild() }
    fun setThemeForTest(t: String) { rebuild() }   // v2.54 มีธีมเดียว (ซากุระ)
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
    private lateinit var micBtn: MicButton
    private lateinit var statusT: TextView; private lateinit var detailT: TextView; private lateinit var linkT: TextView
    private lateinit var nowT: TextView; private lateinit var nowSub: TextView; private lateinit var ctlBox: LinearLayout
    private lateinit var ppBtn: FlowerBtn; private lateinit var prevBtn: View
    private lateinit var artV: ImageView; private lateinit var seek: android.widget.SeekBar; private lateinit var posT: TextView; private lateinit var durT: TextView
    private var artShown = ""; private var seeking = false
    private var typeOpen = false; private var musMore = false; private var moreOpen = false   // v2.57 ส่วนที่ซ่อนไว้ (แตะแล้วโผล่)
    private lateinit var input: EditText
    private lateinit var verT: TextView; private lateinit var pcRowT: TextView; private lateinit var updRowT: TextView
    private var scroller: ScrollView? = null
    private var builtWith = ""
    private var visible = false

    // สถานะที่โชว์บนการ์ดใหญ่ (เก็บไว้ ตอนสร้างหน้าจอใหม่จะได้โชว์เหมือนเดิม)
    private var stTitle = ""; private var stDetail = ""; private var stErr = false; private var stIdle = true
    private var listening = false; private var busy = false
    // v2.49: แอปอัดเสียงเอง (ไม่พึ่งตัวฟังของมือถือ) — wantListen = กำลังอัดอยู่ · sending = ส่งเสียงให้ผู้ช่วยอยู่
    private var wantListen = false; private var lsn: Listen? = null
    private var focusReq: android.media.AudioFocusRequest? = null
    private var tts: TextToSpeech? = null; private var ttsReady = false; private var sayLater: String? = null
    private var pendingListen = false
    // อัปเดต
    private var newVer: String? = null; private var dlPct = -1; private var apkReady: File? = null; private var waitInstallPerm = false
    private var lastUpdCheck = 0L

    internal fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    internal fun dpf(v: Float) = v * resources.displayMetrics.density
    internal fun rounded(color: Int, r: Int, stroke: Int = 0) = GradientDrawable().apply { cornerRadius = dpf(r.toFloat()); setColor(color); if (stroke != 0) setStroke(dp(1), stroke) }
    private fun look() = "${Ui.isDark(this)}|${store.lang}"
    internal fun en() = store.lang == "en"

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = Store(this); current = this
        ClaudeUsage.init(this)
        L.load(this)
        idleText()
        build()
        handleIntent(intent)
        afterUpdate()
    }
    /** v2.55 เปิดครั้งแรกหลังอัปเดต → บอกเลขเวอร์ชันเต็มๆ ว่าอัปเดตเป็นเวอร์ชันไหนแล้ว + ของใหม่ข้อแรก */
    private fun afterUpdate() {
        val old = store.lastVer; store.lastVer = Proto.VERSION
        if (old.isEmpty() || old == Proto.VERSION) return
        val first = try { assets.open("CHANGELOG.md").bufferedReader().readLines().firstOrNull { it.startsWith("- ") }?.removePrefix("- ")?.replace("**", "") ?: "" } catch (e: Exception) { "" }
        show(t("✓ อัปเดตเป็น v${Proto.VERSION} แล้ว (จาก v$old)", "✓ Updated to v${Proto.VERSION} (from v$old)"), first.take(160))
        Toast.makeText(this, t("อัปเดตเป็น v${Proto.VERSION} แล้ว", "Updated to v${Proto.VERSION}"), Toast.LENGTH_LONG).show()
    }
    internal fun afterUpdateForTest(old: String) { store.lastVer = old; afterUpdate() }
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
            } else show(t("เชื่อมไม่สำเร็จ", "Couldn't link"), t("ลิงก์ไม่ถูกต้อง — แตะ \"เชื่อมคอมร้าน\" ในการ์ดคอมร้าน แล้ววางลิงก์ปลุกคอม", "The link is not valid — tap \"Link the shop PC\" on the Shop PC card and paste the wake link"), true)
            i.data = null
        }
        if (i.getBooleanExtra("listen", false)) { i.removeExtra("listen"); h.postDelayed({ startListening() }, 350) }
    }

    // ================= หน้าจอ (v2.54 ธีมลูกแก้ว) =================
    internal fun tv(s: String, size: Float, color: Int = Ui.ink, weight: Int = 400) = TextView(this).apply {
        text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, size); setTextColor(color); typeface = Ui.font(this@MainActivity, weight); includeFontPadding = true
    }
    internal fun one(v: TextView) = v.apply { setSingleLine(); ellipsize = TextUtils.TruncateAt.END }
    internal fun lp(top: Int = 0) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }
    internal fun flex() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    internal fun wrap(w: Int = -2, h: Int = -2) = LinearLayout.LayoutParams(if (w < 0) w else dp(w), if (h < 0) h else dp(h))
    /** การ์ดเทาเข้มมุมมน (ไล่สีบน → ล่าง) */
    internal fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12))
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Ui.card, Ui.card2)).apply { cornerRadius = dpf(22f); setStroke(dp(1), Ui.line) }
        elevation = dpf(6f); layoutParams = lp(12)
    }
    internal fun divider(indent: Int = 52) = View(this).apply { setBackgroundColor(Ui.line2); layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { leftMargin = dp(indent); topMargin = dp(2); bottomMargin = dp(2) } }
    /** หัวกลุ่ม: จุดชมพู + ชื่อกลุ่ม + เส้นยาว */
    internal fun section(s: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), dp(20), dp(4), dp(0))
        addView(View(this@MainActivity).apply { background = rounded(Ui.accent, 4) }, wrap(7, 7))
        addView(tv(s, 14.5f, Ui.metal1, 600).apply { setPadding(dp(8), 0, dp(10), 0) })
        addView(View(this@MainActivity).apply { setBackgroundColor(Ui.line2) }, LinearLayout.LayoutParams(0, dp(1), 1f))
    }
    internal fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(52) }
    /** วงกลมพาสเทล + ไอคอน (cols = null → วงเทาเข้ม ไอคอนขาว) */
    internal fun badge(ic: String, cols: IntArray?, size: Int = 38) = android.widget.FrameLayout(this).apply {
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Ui.key1, Ui.key2)).apply { shape = GradientDrawable.OVAL; setStroke(dp(1), Ui.line) }
        addView(Ic(this@MainActivity, ic, Ui.accentHi, 2.0f), android.widget.FrameLayout.LayoutParams(dp(size * 52 / 100), dp(size * 52 / 100), Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }
    /** หัวการ์ด: วงไอคอน + ชื่อ + (ข้อความ/ปุ่มด้านขวา) */
    internal fun cardHead(ic: String, cols: IntArray?, title: String, trail: View? = null) = row().apply {
        minimumHeight = dp(46)
        addView(badge(ic, cols))
        addView(one(tv(title, 16f, Ui.ink, 600)).apply { setPadding(dp(12), 0, dp(8), 0) }, flex())
        if (trail != null) addView(trail)
    }
    /** แถวตั้งค่า: วงไอคอน + ชื่อ + คำอธิบายเล็ก + ตัวเลือกด้านขวา + (ตัวเลือกเต็มแถวด้านล่าง) */
    internal fun item(ic: String, cols: IntArray?, title: String, sub: String? = null, trail: View? = null, below: View? = null, titleColor: Int = Ui.ink, click: (() -> Unit)? = null): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(4), 0, dp(4)) }
        val r = row().apply {
            addView(badge(ic, cols, 36))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(8), 0)
                addView(tv(title, 15f, titleColor, 500).apply { maxLines = 2 })
                if (!sub.isNullOrEmpty()) addView(tv(sub, 12f, Ui.faint).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
            }, flex())
            if (trail != null) addView(trail)
            if (click != null) { isClickable = true; setOnClickListener { click() }; background = ripple() }
        }
        box.addView(r)
        if (below != null) box.addView(below, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6); bottomMargin = dp(4) })
        return box
    }
    internal fun ripple() = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Color.argb(40, 255, 255, 255)), null, rounded(Color.WHITE, 14))
    internal fun chev() = Ic(this, "chev", Ui.faint, 2.4f).apply { layoutParams = wrap(22, 22) }
    internal fun trailT(s: String, color: Int = Ui.accent) = one(tv(s, 13.5f, color, 500)).apply { setPadding(dp(8), 0, dp(2), 0) }
    /** ป้ายเล็กมีสี (เช่น "เชื่อมแล้ว") */
    internal fun chipT(s: String, fg: Int, bg: Int) = one(tv(s, 12.5f, fg, 500)).apply { setPadding(dp(10), dp(2), dp(10), dp(3)); background = rounded(bg, 99) }
    /** ตัวเลือกแบบรางแคปซูล — อันที่เลือกเป็นแคปซูลชมพู (full = ยืดเต็มแถว) */
    internal fun segmented(opts: List<Pair<String, String>>, cur: String, full: Boolean = false, pick: (String) -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; setPadding(dp(4), dp(4), dp(4), dp(4)); background = rounded(Ui.soft, 99, Ui.line2)
        for ((key, label) in opts) addView(one(tv(label, 14f, if (key == cur) Ui.segInk else Ui.sub, if (key == cur) 600 else 500)).apply {
            gravity = Gravity.CENTER; minHeight = dp(40); setPadding(dp(14), 0, dp(14), 0)
            if (key == cur) background = Ui.grad(Ui.pink, dpf(99f))
            contentDescription = label
            setOnClickListener { if (key != cur) pick(key) }
        }, if (full) LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) else wrap())
    }
    /** สวิตช์เปิด/ปิด — กดแล้วทำงาน แล้ววาดหน้าใหม่ตามค่าจริง (ถ้าทำไม่สำเร็จ สวิตช์เด้งกลับเอง) */
    internal fun tog(on: Boolean, desc: String, pick: (Boolean) -> Unit) = Toggle(this, on) { v -> pick(v); h.postDelayed({ if (!isFinishing) rebuild() }, 300) }.apply { contentDescription = desc }
    /** ปุ่มแคปซูลพาสเทลเต็มแถว: วงไอคอน + ข้อความ */
    internal fun capBtn(label: String, ic: String, cols: IntArray, h: Int = 54, click: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; minimumHeight = dp(h); setPadding(dp(6), 0, dp(16), 0)
        background = keyBg(h / 2f); elevation = dpf(4f); isClickable = true; contentDescription = label
        if (ic.isNotEmpty()) addView(Ic(this@MainActivity, ic, Ui.accentHi, 2.1f), LinearLayout.LayoutParams(dp(22), dp(22)).apply { leftMargin = dp(8); rightMargin = dp(10) })
        addView(one(tv(label, 16f, Ui.champ, 500)))
        setOnClickListener { click() }
    }
    /** v2.57 พื้นปุ่มนูน: ไล่สีเข้มบน → ล่าง + ขอบโลหะจางๆ */
    internal fun keyBg(r: Float, off: Boolean = false) = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, if (off) intArrayOf(Ui.offTop, Ui.offBot) else intArrayOf(Ui.key1, Ui.key2)).apply { cornerRadius = dpf(r); setStroke(dp(1), if (off) Ui.withAlpha(Ui.accent, 140) else Ui.line) }
    /** ชื่อแอป/ชื่อแท็บ ฟอนต์ Chonburi ไล่สีชมพู → ทอง */
    internal fun logoT(s: String, size: Float) = tv(s, size, Ui.accent).apply {
        typeface = Ui.logo(this@MainActivity)
        addOnLayoutChangeListener { v, l, _, r, _, _, _, _, _ -> (v as TextView).paint.shader = android.graphics.LinearGradient(0f, 0f, (r - l).toFloat(), 0f, intArrayOf(Color.WHITE, Ui.metal1, Ui.metal2), floatArrayOf(0f, 0.45f, 1f), android.graphics.Shader.TileMode.CLAMP) }
    }
    private fun greet(): String {
        val hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        return when (hr) { in 5..11 -> t("สวัสดีตอนเช้า", "Good morning"); in 12..16 -> t("สวัสดีตอนบ่าย", "Good afternoon"); in 17..20 -> t("สวัสดีตอนเย็น", "Good evening"); else -> t("สวัสดีตอนค่ำ", "Good evening") }
    }

    private fun build() {
        L.load(this); Ui.apply(this); builtWith = look()
        if (stIdle) idleText()   // เปลี่ยนภาษาแล้วข้อความแนะนำเปลี่ยนตาม
        // v2.54 ธีมลูกแก้ว: พื้นดำสนิท + แสงม่วงจางๆ (อยู่กับที่) · แถบบน/ล่างดำ
        if ((window.decorView.background as? OrbBg)?.made != Ui.bgTop) window.setBackgroundDrawable(OrbBg())
        window.statusBarColor = Ui.bgBot; window.navigationBarColor = Ui.bgBot
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = 0
        val tab = store.tab
        fun col() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, dp(14), dp(110)) }
        val home = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val pcTab = col(); val boardTab = col(); val setTab = col()

        // หัวหน้า (เลื่อนไปกับหน้า): ชื่อ (ฟอนต์ Chonburi) + บรรทัดเล็ก · ขวา = เวอร์ชัน (กลายเป็นปุ่มอัปเดตเมื่อมีรุ่นใหม่)
        linkT = one(tv("", 13f, Ui.sub))
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(if (tab == "home") 20 else 6), dp(14), dp(if (tab == "home") 16 else 2), dp(6))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(logoT(when (tab) { "pc" -> t("คอมร้าน", "Shop PC"); "board" -> t("บอร์ด", "Board"); "set" -> t("ตั้งค่า", "Settings"); else -> t("สบายใจ", "Sabaijai") }, 28f))
                addView(if (tab == "home") linkT else one(tv(when (tab) { "pc" -> t("คุมคอมที่ร้านจากที่ไหนก็ได้", "Control the shop PC from anywhere"); "board" -> t("จอตัวปลุกที่ร้าน", "The wake board at the shop"); else -> t("เลือกครั้งเดียว ใช้ได้ตลอดทาง", "Set once, good for the whole drive") }, 13f, Ui.sub)))
            }, flex())
            // v2.55 ป้ายเวอร์ชัน/ปุ่มอัปเดต: แสดงเลขเต็มเสมอ ไม่ตัดเป็น "…" (ชื่อด้านซ้ายยอมย่อแทน)
            verT = tv("", 13f, Ui.sub, 500).apply { setSingleLine(); ellipsize = null; gravity = Gravity.CENTER; minHeight = dp(36); setPadding(dp(14), 0, dp(14), 0); setOnClickListener { if (newVer != null) update() } }
            addView(verT)
        }

        // ---------- หน้าหลัก (v2.57 หน้าปัดรถหรู · ใช้ง่าย): หน้าปัดคุย → ทางลัด 3 ปุ่ม → คอมร้าน → เพลง ----------
        micBtn = MicButton(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(290), dp(290)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(2) }; isClickable = true
            setOnClickListener { micTap() }
        }
        home.addView(micBtn)
        statusT = one(tv("", 18f, Color.WHITE, 500)).apply { gravity = Gravity.CENTER; setPadding(dp(20), 0, dp(20), 0) }
        detailT = tv("", 13.5f, Ui.sub).apply { gravity = Gravity.CENTER; setPadding(dp(24), dp(2), dp(24), 0); minLines = 2; maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        home.addView(statusT, lp(4)); home.addView(detailT, lp())
        val sheet = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(6), dp(14), dp(110)) }
        home.addView(sheet, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        // ทางลัด 3 ปุ่ม (ข้อความชัด ไม่ต้องเดา)
        fun chipBtn(label: String, ic: String, on: Boolean = false, click: () -> Unit) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; minimumHeight = dp(48); setPadding(dp(6), 0, dp(6), 0); isClickable = true; contentDescription = label
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, if (on) intArrayOf(Ui.withAlpha(Ui.accent, 70), Ui.withAlpha(Ui.accent, 30)) else intArrayOf(Ui.key1, Ui.key2)).apply { cornerRadius = dpf(24f); setStroke(dp(1), if (on) Ui.accent else Ui.line) }
            addView(Ic(this@MainActivity, ic, Ui.accentHi, 2f), wrap(18, 18))
            addView(one(tv(label, 13.5f, Ui.champ, 500)).apply { setPadding(dp(6), 0, 0, 0) })
            setOnClickListener { click() }
        }
        sheet.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(chipBtn(t("ขอเพลงสบายๆ", "Chill music"), "music") { run(t("เปิดเพลงสบายๆ", "play some chill music"), false) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
            addView(chipBtn(t("พิมพ์สั่ง", "Type"), "keyboard", typeOpen) { typeOpen = !typeOpen; rebuild(); if (typeOpen) h.post { input.requestFocus(); (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(input, 0) } }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(4); rightMargin = dp(4) })
            addView(chipBtn(t("ดูจอคอม", "PC screen"), "camera") { store.tab = "pc"; rebuild() }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(4) })
        }, lp(10))

        // ช่องพิมพ์สั่ง (ซ่อนไว้ แตะ "พิมพ์สั่ง" แล้วโผล่)
        val typeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(4), dp(5), dp(4)); background = rounded(Ui.soft, 28, Ui.line); layoutParams = lp(10); visibility = if (typeOpen) View.VISIBLE else View.GONE }
        typeRow.addView(Ic(this, "keyboard", Ui.faint, 2f), wrap(20, 20))
        input = EditText(this).apply {
            hint = t("พิมพ์สั่ง เช่น คิดถึง bodyslam", "Type, e.g. play Bodyslam"); setSingleLine()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); setTextColor(Ui.ink); setHintTextColor(Ui.faint); typeface = Ui.font(this@MainActivity)
            background = null; imeOptions = EditorInfo.IME_ACTION_SEND; setPadding(dp(10), dp(10), dp(6), dp(10))
            setOnEditorActionListener { _, a, e -> if (a == EditorInfo.IME_ACTION_SEND || e?.keyCode == KeyEvent.KEYCODE_ENTER) { sendTyped(); true } else false }
        }
        typeRow.addView(input, flex())
        typeRow.addView(android.widget.FrameLayout(this).apply {
            background = Ui.grad(Ui.pink, dpf(23f)); isClickable = true; contentDescription = t("ส่ง", "Send"); setOnClickListener { sendTyped() }
            addView(Ic(this@MainActivity, "send", Ui.segInk, 2.2f), android.widget.FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
        }, wrap(46, 46))
        sheet.addView(typeRow)

        // คอมร้าน: หน้าหลักมีแบบย่อ (ไฟสถานะ + ปุ่ม 4 ปุ่มแถวเดียว) · แท็บคอมร้านมีเต็ม
        if (tab == "pc") { pc.heroInto(pcTab); pcTab.addView(pc.card(false)); pc.pageInto(pcTab) } else sheet.addView(card().apply { setPadding(dp(14), dp(14), dp(14), dp(12)); addView(pc.card(true)) })

        // การ์ดเพลง: แผ่นเสียง/ปก + ชื่อเพลง + ⏮ ⏯ ⏭ · แตะชื่อเพลง = โชว์แถวปรับเสียง/เลื่อนเพลง
        val now = card().apply { setPadding(dp(10), dp(10), dp(10), dp(8)) }
        ctlBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        ctlBox.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(android.widget.FrameLayout(this@MainActivity).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; gradientType = GradientDrawable.RADIAL_GRADIENT; gradientRadius = dpf(26f); colors = intArrayOf(Ui.accent, Ui.accent, Color.rgb(26, 14, 18), Color.rgb(13, 6, 9)); setStroke(dp(2), Ui.metal2) }
                layoutParams = LinearLayout.LayoutParams(dp(52), dp(52)); clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
                artV = ImageView(this@MainActivity).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
                addView(artV, android.widget.FrameLayout.LayoutParams(-1, -1))
            })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, dp(4), 0); isClickable = true
                contentDescription = t("แตะเพื่อปรับเสียง / เลื่อนเพลง", "Tap for volume / seek")
                nowT = one(tv("", 16f, Ui.ink, 500)); nowSub = one(tv("", 12.5f, Ui.sub))
                addView(nowT); addView(nowSub)
                setOnClickListener { musMore = !musMore; rebuild() }
            }, flex())
            prevBtn = icBtn("prev", t("เพลงก่อนหน้า", "Previous song"), 44) { exec(Cmd("prev"), false) }
            addView(prevBtn)
            ppBtn = FlowerBtn(this@MainActivity).apply {
                isClickable = true; contentDescription = t("หยุด / เล่นต่อ", "Pause / play")
                setOnClickListener { exec(Cmd(if (store.nowWhere != "pc" && (Music.playing() || (!inApp() && Player.playing(this@MainActivity)))) "pause" else "resume"), false) }
            }
            addView(ppBtn, wrap(60, 60))
            addView(icBtn("next", t("เพลงต่อไป", "Next song"), 44) { exec(Cmd("next"), false) })
        })
        // แถวล่าง (ซ่อนไว้ แตะชื่อเพลงแล้วโผล่): เบาลง · เวลา · ดังขึ้น
        ctlBox.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, 0); visibility = if (musMore) View.VISIBLE else View.GONE
            addView(icBtn("voldown", t("เสียงเบาลง", "Volume down"), 40) { exec(Cmd("quieter"), false) })
            posT = tv("0:00", 11.5f, Ui.faint).apply { minWidth = dp(34); gravity = Gravity.END }
            seek = android.widget.SeekBar(this@MainActivity).apply {
                max = 1000; contentDescription = t("ตำแหน่งในเพลง", "Song position")
                progressTintList = android.content.res.ColorStateList.valueOf(Ui.accent); thumbTintList = android.content.res.ColorStateList.valueOf(Ui.accentHi)
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Ui.line)
                setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(b: android.widget.SeekBar?, v: Int, user: Boolean) { if (user) put(posT, fmt(Music.dur() * v / 1000)) }
                    override fun onStartTrackingTouch(b: android.widget.SeekBar?) { seeking = true }
                    override fun onStopTrackingTouch(b: android.widget.SeekBar?) { seeking = false; Music.ctl?.seekTo(Music.dur() * (b?.progress ?: 0) / 1000) }
                })
            }
            durT = tv("0:00", 11.5f, Ui.faint).apply { minWidth = dp(34) }
            addView(posT); addView(seek, flex()); addView(durT)
            addView(icBtn("volup", t("เสียงดังขึ้น", "Volume up"), 40) { exec(Cmd("louder"), false) })
        })
        now.addView(ctlBox)
        sheet.addView(now)

        // ---------- แท็บตั้งค่า ----------
        val onOff = listOf("on" to t("เปิด", "On"), "off" to t("ปิด", "Off"))
        val more = card()   // v2.57 ของที่ใช้ไม่บ่อย เก็บไว้ใน "ตั้งค่าเพิ่มเติม"
        setTab.addView(section(t("ผู้ช่วยเสียง (ตอนขับรถ)", "Voice assistant (driving)")))
        val va = card()
        va.addView(item("mic", Ui.mint, t("เรียก “สบายใจ” ฟังตลอด", "Say “Sabaijai” (always listening)"), t("ฟังคำเรียกแม้ปิดจอ", "Hears the wake word even with the screen off"),
            tog(store.wake && store.pvKey.isNotEmpty(), t("เรียก สบายใจ ฟังตลอด", "Wake word")) { setWake(it) }))
        va.addView(divider())
        va.addView(item("chat", Ui.pink, t("คำเรียก", "Wake word"), null, null,
            segmented(listOf("plain" to t("สบายใจ", "Sabaijai"), "hey" to t("เฮ้ สบายใจ", "Hey Sabaijai")), store.wakeWord, true) { store.wakeWord = it; if (store.wake) setWake(true) else rebuild() }))
        va.addView(divider())
        more.addView(item("target", Ui.lilac, t("ตั้งค่า + ผลทดลองคำเรียก", "Setup + wake-word results"), wakeLabel().removeSuffix(" ›"), chev()) { wakeDialog() })
        more.addView(divider())
        va.addView(item("headset", Ui.sky, t("ปุ่มหูฟัง / พวงมาลัย", "Headset / wheel button"), t("กด 2 ครั้ง เรียกผู้ช่วย", "Press twice to call the assistant"), tog(store.buttons, t("ปุ่มหูฟัง", "Headset button")) { setButtons(it) }))
        va.addView(divider())
        va.addView(item("car", Ui.peach, t("ทักเองเมื่อขึ้นรถ", "Greet me in the car"), t("เชื่อมบลูทูธรถแล้วทักทาย", "Says hi when the car Bluetooth connects"), tog(store.greet && btOk(), t("ทักเองเมื่อขึ้นรถ", "Greet in the car")) { setGreet(it) }))
        va.addView(divider())
        more.addView(item("target", Ui.lilac, t("แตะหน้าปัด =", "Dial tap ="), t("แตะหน้าปัดหน้าหลักแล้วทำอะไร", "What tapping the dial does"), null,
            segmented(listOf("live" to t("คุยกับผู้ช่วย", "Talk"), "simple" to t("สั่งสั้นๆ", "Quick command")), if (store.simpleMic) "simple" else "live", true) { store.simpleMic = it == "simple"; rebuild() }))
        more.addView(divider())
        va.addView(item("wave", Ui.sky, t("เสียงผู้ช่วย", "Assistant voice"), null, segmented(listOf("m" to t("ผู้ชาย", "Male"), "f" to t("ผู้หญิง", "Female")), store.voice) { store.voice = it; rebuild() }))
        more.addView(item("speaker", Ui.sky, t("ระหว่างคุย", "While talking"), t("เพลงที่เล่นอยู่", "Music that's playing"), segmented(listOf("duck" to t("หรี่", "Lower"), "pause" to t("หยุด", "Pause")), store.duck) { store.duck = it; rebuild() }))
        more.addView(divider())
        setTab.addView(va)

        // ---------- v2.57 โทนสีของแอป: โทนสำเร็จรูป · วงล้อสี · ความสว่างพื้น ----------
        setTab.addView(section(t("โทนสีของแอป", "App colors")))
        val tc = card()
        val isDefault = store.toneKey == "lux" && store.toneLight == 50
        tc.addView(cardHead("palette", null, t("เลือกโทนสี", "Pick a color tone"), if (isDefault) null else trailT(t("กลับเป็นแบบเดิม", "Reset")).apply { setOnClickListener { store.toneKey = "lux"; store.toneHue = -1; store.toneLight = 50; rebuild() } }))
        tc.addView(android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, dp(4))
                for (tn in Ui.TONES) {
                    val on = store.toneKey == tn.key
                    addView(LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; isClickable = true; contentDescription = t(tn.th, tn.en); setPadding(dp(4), 0, dp(4), 0)
                        addView(View(this@MainActivity).apply {
                            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; gradientType = GradientDrawable.RADIAL_GRADIENT; gradientRadius = dpf(26f); colors = intArrayOf(tn.accent, Color.HSVToColor(floatArrayOf(tn.bgHue, 0.65f * tn.bgSat, 0.25f))); setStroke(dp(if (on) 3 else 2), if (on) Color.WHITE else tn.metal[1]) }
                        }, wrap(48, 48))
                        addView(tv(t(tn.th, tn.en).replace(" · ", "\n"), 11.5f, if (on) Color.WHITE else Ui.sub, if (on) 600 else 400).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0); minLines = 2 })
                        setOnClickListener { if (!on) { store.toneKey = tn.key; rebuild() } }
                    }, wrap(76))
                }
            })
        }, lp(4))
        tc.addView(tv(t("หรือเลือกสีเองจากวงล้อ", "Or pick any color on the wheel"), 13.5f, Ui.sub).apply { setPadding(dp(4), dp(10), 0, dp(4)) })
        tc.addView(HueWheel(this, if (store.toneKey == "custom") store.toneHue else -1) { hu -> store.toneKey = "custom"; store.toneHue = hu; rebuild() }, LinearLayout.LayoutParams(dp(220), dp(220)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(4); bottomMargin = dp(8) })
        val liT = trailT("${store.toneLight}%", Ui.sub)
        tc.addView(row().apply {
            addView(one(tv(t("พื้นหลัง เข้ม ↔ สว่าง", "Background dark ↔ light"), 14f, Ui.ink, 500)), flex()); addView(liT)
        })
        tc.addView(android.widget.SeekBar(this).apply {
            max = 100; progress = store.toneLight; contentDescription = t("ความสว่างพื้นหลัง", "Background brightness")
            progressTintList = android.content.res.ColorStateList.valueOf(Ui.accent); thumbTintList = android.content.res.ColorStateList.valueOf(Ui.metal1)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Ui.line)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: android.widget.SeekBar?, v: Int, user: Boolean) { if (user) liT.text = "$v%" }
                override fun onStartTrackingTouch(b: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(b: android.widget.SeekBar?) { store.toneLight = b?.progress ?: 50; rebuild() }
            })
        }, lp(2))
        setTab.addView(tc)

        // ---------- จอใช้ Claude (แท็บบอร์ด) ----------
        val cu = card()
        val cuState = if (ClaudeUsage.loggedIn()) chipT(t("ล็อกอินแล้ว", "Signed in"), Color.rgb(6, 60, 34), Ui.online) else trailT(t("ล็อกอินครั้งเดียว ›", "Sign in once ›"))
        cu.addView(cardHead("sparkle", Ui.mint, t("จอใช้ Claude", "Claude usage screen")))
        rings = Rings(this)
        clS = one(tv("–", 22f, Ui.online, 600)); clW = one(tv("–", 22f, Ui.pause, 600))
        fun tile(v: TextView, l: String) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(6), dp(10), dp(8)); background = rounded(Ui.soft, 18, Ui.line2)
            addView(v); addView(one(tv(l, 12f, Ui.faint)))
        }
        cu.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, dp(6))
            addView(rings, wrap(118, 118))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0)
                addView(tile(clS, t("รอบนี้ (5 ชม.)", "This session (5 h)")))
                addView(tile(clW, t("สัปดาห์นี้", "This week")), lp(8))
            }, flex())
        })
        claudeT = tv("", 12.5f, Ui.sub).apply { setPadding(dp(4), dp(2), dp(4), dp(8)); minLines = 2; maxLines = 2; ellipsize = TextUtils.TruncateAt.END; setOnClickListener { claudeNow() } }
        cu.addView(claudeT)
        cu.addView(item("user", null, t("บัญชี claude.ai", "claude.ai account"), t("ล็อกอินในแอปนี้ · ส่งไปแค่ตัวเลข %", "Signed in here · only the % numbers leave the phone"), cuState) { if (ClaudeUsage.loggedIn()) claudeLogoutAsk() else startActivity(Intent(this@MainActivity, ClaudeLogin::class.java)) })
        cu.addView(divider())
        cu.addView(item("send", null, t("ส่งตัวเลขไปบอร์ด", "Send the numbers to the board"), t("โชว์วงแหวนบนจอที่ร้าน", "Shows the rings on the shop screen"), tog(store.claudeOn, t("ส่งตัวเลข Claude ไปที่บอร์ด", "Send Claude usage to the board")) { setClaude(it) }))
        cu.addView(divider())
        cu.addView(item("palette", null, t("สีบนบอร์ด", "Board colors"), clThemeNames()[(store.clTheme - 1).coerceIn(0, 3)], chev()) { clThemeDialog() })
        paintClaude()

        // ---------- แท็บบอร์ด ----------
        if (tab == "board") pc.boardInto(boardTab)
        boardTab.addView(cu)

        // ---------- ตั้งค่า › ทั่วไป ----------
        // v2.56 โควตา AI วันนี้ (นับที่ตัวกลาง) — Gemini ฟรีวันละ ~500 · ตัวสำรอง Cloudflare ฟรีวันละ ~250 · รีเซ็ต 15:00
        setTab.addView(section(t("โควตา AI วันนี้", "AI quota today")))
        val q = card()
        // ความสูงคงที่ (9 บรรทัด) + จำข้อความล่าสุด → ตอนตัวเลขมาถึง/วาดหน้าใหม่ หน้าไม่เด้ง
        val qT = tv(lastAiStat.ifEmpty { t("กำลังดู…", "Checking…") }, 13.5f, Ui.sub).apply { setPadding(dp(4), dp(4), dp(4), dp(4)); minLines = 9; maxLines = 9; ellipsize = TextUtils.TruncateAt.END }
        q.addView(cardHead("sparkle", Ui.lilac, t("ผู้ช่วยใช้ไปเท่าไหร่", "Assistant usage"), trailT(t("ดูใหม่", "Refresh")).apply { setOnClickListener { loadAiStat(qT) } }))
        q.addView(qT)

        setTab.addView(q)
        if (tab == "set") loadAiStat(qT)

        setTab.addView(section(t("ทั่วไป", "General")))
        val set = card()
        pcRowT = TextView(this)
        val pcChip = if (store.topic.isEmpty()) trailT(t("ยังไม่เชื่อม ›", "Not linked ›")) else chipT("● " + t("เชื่อมแล้ว", "Linked"), Ui.online, Color.argb(36, 127, 240, 180))
        set.addView(item("pc", Ui.mint, t("คอมร้าน", "Shop PC"), t("สั่ง \"…ที่คอม\" + ผู้ช่วย", "\"…on the PC\" + assistant"), pcChip) { pcDialog() })
        set.addView(divider())
        set.addView(item("globe", Ui.sky, t("ภาษา", "Language"), null, segmented(listOf("th" to "ไทย", "en" to "English"), store.lang) { store.lang = it; rebuild() }))
        setTab.addView(set)
        more.addView(item("music", Ui.peach, t("เพลงในมือถือเล่นด้วย", "Play phone music in"), null, null,
            segmented(listOf("app" to t("สบายใจ", "Sabaijai"), "ytm" to "YouTube Music"), store.playWith, true) { store.playWith = it; rebuild() }))
        more.addView(divider())
        more.addView(item("doc", Ui.lilac, t("ส่งบันทึกให้ Claude ช่วยแก้", "Send logs to Claude"), t("ไมค์/เพลงมีปัญหา ส่งบันทึกไปให้ดูต้นเหตุ", "When the mic or music misbehaves"), tog(store.diag, t("ส่งบันทึก", "Send logs")) { store.diag = it }))
        // ตั้งค่าเพิ่มเติม: แตะเพื่อเปิด/ปิด
        setTab.addView(row().apply {
            minimumHeight = dp(54); setPadding(dp(16), 0, dp(10), 0); isClickable = true; background = keyBg(27f); layoutParams = lp(14)
            contentDescription = t("ตั้งค่าเพิ่มเติม", "More settings")
            addView(Ic(this@MainActivity, "sliders", Ui.accentHi, 2f), wrap(20, 20))
            addView(one(tv(t("ตั้งค่าเพิ่มเติม", "More settings"), 15.5f, Ui.champ, 500)).apply { setPadding(dp(10), 0, 0, 0) }, flex())
            addView(one(tv(if (moreOpen) t("ซ่อน ▲", "Hide ▲") else t("ดู ▼", "Show ▼"), 13.5f, Ui.accent, 500)))
            setOnClickListener { moreOpen = !moreOpen; rebuild() }
        })
        if (moreOpen) setTab.addView(more)

        // ---------- ตั้งค่า › ช่วยเหลือ ----------
        setTab.addView(section(t("ช่วยเหลือ", "Help")))
        val help = card()
        help.addView(item("help", null, t("วิธีใช้", "How to use"), t("เรียกผู้ช่วย สั่งคอม ขอเพลง", "Assistant, PC commands, songs"), chev()) { howTo() })
        help.addView(divider())
        help.addView(item("sparkle", null, t("มีอะไรใหม่", "What's new"), t("ประวัติเวอร์ชัน", "Version history"), chev()) { changelog() })
        help.addView(divider())
        val upd = item("download", null, t("เช็กอัปเดต", "Check for updates"), t("ตอนนี้ v${Proto.VERSION}", "Now v${Proto.VERSION}"),
            tv(t("เช็กเลย", "Check"), 14f, Ui.capInk, 600).apply { gravity = Gravity.CENTER; minHeight = dp(40); setPadding(dp(16), 0, dp(16), 0); background = Ui.grad(Ui.sky, dpf(20f)); setOnClickListener { if (newVer != null) update() else checkUpdate(true) } }) { if (newVer != null) update() else checkUpdate(true) }
        updRowT = ((upd.getChildAt(0) as LinearLayout).getChildAt(1) as LinearLayout).getChildAt(0) as TextView
        help.addView(upd)
        help.addView(divider())
        help.addView(item("link", null, t("หน้าโหลดแอป", "Download page"), null, chev()) { open(Proto.PAGE) })
        setTab.addView(help)
        setTab.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; minimumHeight = dp(54); isClickable = true; contentDescription = t("ถอนการติดตั้งแอปนี้", "Uninstall this app")
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.rgb(43, 23, 21), Color.rgb(23, 12, 11))).apply { cornerRadius = dpf(27f); setStroke(dp(1), Ui.danger) }
            addView(Ic(this@MainActivity, "trash", Ui.danger, 2.2f), wrap(20, 20))
            addView(tv(t("ถอนการติดตั้งแอปนี้", "Uninstall this app"), 15.5f, Color.rgb(255, 154, 140), 600).apply { setPadding(dp(10), 0, 0, 0) })
            setOnClickListener { uninstall() }
        }, lp(18))
        setTab.addView(tv("สบายใจ v${Proto.VERSION}", 12f, Ui.faint).apply { gravity = Gravity.CENTER; setPadding(0, dp(14), 0, 0) })

        val root = when (tab) { "pc" -> pcTab; "board" -> boardTab; "set" -> setTab; else -> home }
        root.addView(head, 0)

        // v2.3 (PhoneMic): ใช้กรอบเลื่อนเดิม เปลี่ยนแค่ข้างใน + เลื่อนกลับก่อนวาดภาพแรก → ไม่กระพริบ ไม่เด้งขึ้นบน
        // v2.54: กรอบเลื่อนเต็มจอ + แถบแท็บลอยด้านล่าง (อยู่กับที่)
        val keepY = if (tab == builtTab) scroller?.scrollY ?: 0 else 0
        builtTab = tab
        val sv = scroller ?: ScrollView(this).also { v ->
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
        fr.addView(navBar(tab), android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        if (keepY > 0) sv.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                sv.viewTreeObserver.removeOnPreDrawListener(this)
                sv.scrollTo(0, keepY)
                return sv.scrollY == keepY
            }
        })
        paint(); refreshRows(); refreshNow(true); refreshVer()
    }
    private lateinit var rings: Rings; private lateinit var clS: TextView; private lateinit var clW: TextView
    /** ปุ่มไอคอนกลม (ไม่มีพื้น) */
    internal fun icBtn(ic: String, desc: String, size: Int, click: () -> Unit) = android.widget.FrameLayout(this).apply {
        isClickable = true; contentDescription = desc; background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Color.argb(50, 255, 255, 255)), null, null)
        addView(Ic(this@MainActivity, ic, Color.rgb(232, 232, 238), 2.2f), android.widget.FrameLayout.LayoutParams(dp(size * 52 / 100), dp(size * 52 / 100), Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        setOnClickListener { click() }
    }
    private fun rebuild() { build() }
    private var frame: android.widget.FrameLayout? = null; private var builtTab = ""
    /** v2.54 แถบแท็บลอย (แคปซูลดำ) — แท็บที่เลือกเป็นแคปซูลชมพูมีชื่อ อื่นๆ เป็นไอคอน */
    /** v2.57 แถบแท็บล่างเต็มกว้าง: ไอคอน + ชื่อทุกแท็บ (อันที่เปิดอยู่ = สีเด่น + พื้นเรือง) */
    private fun navBar(cur: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), dp(8), dp(10), dp(10))
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Ui.card2, Ui.bgBot)).apply { setStroke(dp(1), Ui.line) }
        elevation = dpf(14f)
        for ((k, ic, l) in listOf(Triple("home", "home", t("หน้าหลัก", "Home")), Triple("pc", "pc", t("คอมร้าน", "Shop PC")), Triple("board", "chip", t("บอร์ด", "Board")), Triple("set", "sliders", t("ตั้งค่า", "Settings")))) {
            val on = k == cur
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; isClickable = true; contentDescription = l
                minimumHeight = dp(58)
                if (on) background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Ui.withAlpha(Ui.accent, 48), Ui.withAlpha(Ui.accent, 10))).apply { cornerRadius = dpf(16f) }
                addView(Ic(this@MainActivity, ic, if (on) Ui.accent else Ui.faint, 2.1f), wrap(24, 24))
                addView(one(tv(l, 13f, if (on) Color.WHITE else Ui.faint, if (on) 600 else 400)).apply { gravity = Gravity.CENTER; setPadding(0, dp(2), 0, 0) })
                setOnClickListener { if (store.tab != k) { store.tab = k; rebuild() } }
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
    }
    fun setTabForTest(k: String) { store.tab = k; rebuild() }
    /** v2.53 สร้างหน้าใหม่หลังกดเลือก (รอให้ปุ่มกดเสร็จก่อน) */
    internal fun rebuildSoon() { h.post { rebuild() } }
    /** v2.53 เพิ่งเชื่อมคอมร้าน → สร้างหน้าใหม่ + เริ่มฟังสถานะ */
    internal fun linkedNow() {
        rebuild(); pc.start()
        show(t("เชื่อมกับคอมร้านแล้ว ✓", "Linked to the shop PC ✓"), t("ปลุก/สลีป/รีสตาร์ท/ปิดคอม ได้จากการ์ดคอมร้าน และสั่ง \"…ที่คอม\" ได้", "Use the Shop PC card to wake/sleep/restart/shut down, or say \"…on the PC\""))
    }
    /** v2.53 หน้าวาดตัวละคร / เลือกหน้าโชว์ (ใช้หน้าเว็บเดิมในแอป — ไม่ต้องมีไอคอนแอปเว็บ) */
    internal fun openWebPanel(what: String) { startActivity(Intent(this, WebPanel::class.java).putExtra("open", what)) }
    internal fun put(v: TextView, s: String) { if (v.text.toString() != s) v.text = s }

    /** โชว์สถานะบนการ์ดใหญ่ */
    private fun show(title: String, detail: String, err: Boolean = false) { stTitle = title; stDetail = detail; stErr = err; stIdle = false; paint() }
    private fun idleText() {
        stIdle = true
        stTitle = t("อยากฟังอะไร สั่งได้เลย", "What would you like?")
        stDetail = t("เช่น “เปิดเพลงคิดถึง bodyslam”\n“ต่อไป” · “เบาลง” · “…ที่คอม”", "e.g. “play Kid Tueng by Bodyslam”\n“next” · “quieter” · “…on the PC”")
        stErr = false
    }
    private fun paint() {
        if (!::statusT.isInitialized) return
        put(statusT, stTitle); put(detailT, stDetail)
        val tc = if (stErr) Ui.errTitle else Color.WHITE
        if (statusT.currentTextColor != tc) statusT.setTextColor(tc)
        micBtn.fill = Ui.live
        micBtn.iconColor = if (stErr && !listening) Ui.errTitle else Ui.champ
        micBtn.glow = listening
        micBtn.label = when { listening -> t("ฟังอยู่…", "Listening…"); busy -> t("กำลังทำ…", "Working…"); else -> t("แตะเพื่อคุย", "Tap to talk") }
        micBtn.sub = when { listening -> t("พูดได้เลย", "Go ahead"); busy -> ""; else -> t("พร้อมฟังแล้ว", "Ready") }
        micBtn.contentDescription = if (listening) t("หยุดฟัง", "Stop listening") else t("แตะแล้วพูดสั่ง", "Tap and speak")
        put(linkT, greet() + " · " + if (store.topic.isEmpty()) t("ยังไม่เชื่อมคอมร้าน", "shop PC not linked") else t("ผู้ช่วยพร้อม", "assistant ready"))
    }
    private fun refreshRows() {
        if (!::pcRowT.isInitialized) return
        put(pcRowT, if (store.topic.isEmpty()) t("ยังไม่เชื่อม ›", "Not linked ›") else t("เชื่อมแล้ว ✓", "Linked ✓"))
        paint()
    }
    private fun refreshVer() {
        if (!::verT.isInitialized) return
        val nv = newVer
        val s = when { dlPct in 0..99 -> t("กำลังโหลด v$nv · $dlPct%", "Downloading v$nv · $dlPct%"); nv != null -> t("อัปเดตเป็น v$nv", "Update to v$nv"); else -> "v${Proto.VERSION}" }
        put(verT, s)
        val on = nv != null
        verT.setTextColor(if (on) Ui.segInk else Ui.sub)
        verT.background = if (on) Ui.grad(Ui.pink, dpf(18f)) else rounded(Color.rgb(22, 22, 27), 18, Ui.line)
        verT.contentDescription = if (on) t("อัปเดตแอปเป็นเวอร์ชัน $nv", "Update the app to version $nv") else t("เวอร์ชัน ${Proto.VERSION}", "Version ${Proto.VERSION}")
        put(updRowT, if (on) t("มีเวอร์ชันใหม่ v$nv — แตะเพื่ออัปเดต", "New version v$nv — tap to update") else t("เช็กอัปเดต", "Check for updates"))
    }
    private fun inApp() = store.nowWhere == "phone" && store.nowApp == APP
    private fun fmt(ms: Long): String { val t = ms / 1000; return "%d:%02d".format(t / 60, t % 60) }
    /** การ์ดเพลง: ปก + ชื่อ + ที่ไหน + เวลา (เปลี่ยนเฉพาะตอนต่างจริง ไม่ยืดหด) */
    private fun refreshNow(force: Boolean = false) {
        if (!::nowT.isInitialized) return
        val mine = inApp() && Music.active()
        val title = if (mine) Music.title().ifEmpty { store.nowTitle } else store.nowTitle
        if (mine && title.isNotEmpty() && title != store.nowTitle) store.nowTitle = title
        val pc = store.nowWhere == "pc"
        val playing = if (mine) Music.playing() else !pc && Player.playing(this)
        put(nowT, title.ifEmpty { t("ยังไม่มีเพลง", "Nothing playing yet") })
        put(nowSub, when {
            title.isEmpty() -> t("พูดหรือพิมพ์ชื่อเพลง แล้วเพลงจะเล่นเอง", "Say or type a song — it starts by itself")
            pc -> t("🖥️ คอมร้าน", "🖥️ Shop PC")
            mine -> listOf(Music.artist(), if (Music.buffering()) t("กำลังโหลด…", "loading…") else if (playing) t("กำลังเล่น", "playing") else t("หยุดอยู่", "paused")).filter { it.isNotEmpty() }.joinToString(" · ")
            else -> "📱 " + t("มือถือ", "Phone") + " · " + store.nowApp.ifEmpty { "YouTube Music" } + " · " + (if (playing) t("กำลังเล่น", "playing") else t("หยุดอยู่", "paused"))
        })
        ppBtn.pcMode = pc; ppBtn.playing = playing
        val a = if (title.isEmpty()) 0.45f else 1f
        if (force || ctlBox.alpha != a) ctlBox.alpha = a
        prevBtn.alpha = if (pc) 0.35f else 1f   // คอมร้านย้อนเพลงไม่ได้
        // เวลา
        val d = if (mine) Music.dur() else 0L; val p = if (mine) Music.pos() else 0L
        seek.isEnabled = mine && d > 0
        val sa = if (seek.isEnabled) 1f else 0.4f
        if (seek.alpha != sa) { seek.alpha = sa; posT.alpha = sa; durT.alpha = sa }
        if (!seeking) { val v = if (d > 0) (p * 1000 / d).toInt() else 0; if (seek.progress != v) seek.progress = v; put(posT, fmt(p)) }
        put(durT, if (d > 0) fmt(d) else "0:00")
        // ปก (โหลดเบื้องหลัง เก็บไว้ในหน่วยความจำ)
        val art = if (mine) Music.art() else ""
        if (art != artShown) {
            artShown = art
            if (art.isEmpty()) artV.setImageDrawable(null)
            else { val cached = covers[art]; if (cached != null) artV.setImageBitmap(cached) else { artV.setImageDrawable(null); loadCover(art) } }
        }
    }
    private val covers = HashMap<String, android.graphics.Bitmap>()
    private fun loadCover(url: String) = Thread {
        val bm = try { java.net.URL(url).openStream().use { android.graphics.BitmapFactory.decodeStream(it) } } catch (e: Exception) { null }
        if (bm != null) h.post { covers[url] = bm; if (artShown == url) artV.setImageBitmap(bm) }
    }.start()
    private val nowLoop = object : Runnable { override fun run() { if (visible) { refreshNow(); h.postDelayed(this, 500) } } }

    override fun onResume() {
        super.onResume(); visible = true; current = this
        if (look() != builtWith) build()
        h.removeCallbacks(nowLoop); h.post(nowLoop)
        pc.start()
        VoiceService.ui = { voiceChanged() }; voiceChanged()
        checkUpdate()
        if (store.claudeOn && ClaudeUsage.loggedIn() && System.currentTimeMillis() - store.claudeTry > 4 * 60_000L) bg { ClaudeUsage.update(this); ClaudeUsage.schedule(this); h.post { paintClaude() } }
        if (waitInstallPerm) { waitInstallPerm = false; apkReady?.let { install(it) } }
    }
    override fun onPause() { super.onPause(); visible = false; VoiceService.ui = null; if (wantListen) stopListening(); pc.stop() }
    override fun onDestroy() { super.onDestroy(); tts?.shutdown(); tts = null; if (current === this) current = null }

    // ================= v2.49 คุยสด =================
    /** แตะไมค์: เชื่อมคอมร้านแล้ว = คุยสดกับผู้ช่วย · ยังไม่เชื่อม = ฟังคำสั่งแบบเดิม · ระหว่างคุย/ฟัง = หยุด */
    private fun micTap() {
        if (VoiceService.talking()) { VoiceService.send(this, VoiceService.STOP_TALK); return }
        if (wantListen) { lsn?.finish(); return }   // แบบเดิม: แตะ = ส่งที่พูดไปเลย
        if (busy || store.simpleMic) { startListening(); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingListen = true; requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), RQ_MIC); return
        }
        stopSpeaking(); askNotifOnce()
        liveTried = true
        show(t("กำลังเรียกผู้ช่วย…", "Calling the assistant…"), t("แตะไมค์อีกครั้งเพื่อหยุด", "Tap the mic again to stop"))
        listening = true; paint()
        if (!VoiceService.send(this, VoiceService.TALK)) { listening = false; show(t("เปิดผู้ช่วยไม่ได้", "Couldn't start the assistant"), t("ใช้แบบเดิมแทน — แตะไมค์แล้วพูดคำสั่ง", "Using the simple mode — tap the mic and speak"), true); startListening() }
    }
    private var liveTried = false; private var lastVState = ""
    /** บริการผู้ช่วยเปลี่ยนสถานะ → โชว์บนการ์ดใหญ่ */
    private fun voiceChanged() {
        if (!::statusT.isInitialized) return
        val v = VoiceService.state
        val was = lastVState; lastVState = v
        when (v) {
            "connecting" -> show(t("กำลังเรียกผู้ช่วย…", "Calling the assistant…"), t("แตะไมค์อีกครั้งเพื่อหยุด", "Tap the mic again to stop"))
            "listening" -> show(t("🎤 ฟังอยู่ — พูดได้เลย", "🎤 Listening — go ahead"), VoiceService.heard.ifEmpty { t("พูดเว้นจังหวะได้ · พูด “พอแล้ว” หรือแตะไมค์เพื่อจบ", "Take your time · say “that's all” or tap the mic to end") })
            "thinking" -> show(t("กำลังคิด…", "Thinking…"), VoiceService.heard.let { if (it.isEmpty()) "" else "“$it”" })
            "speaking" -> show(t("🔊 สบายใจ", "🔊 Sabaijai"), VoiceService.said)
            else -> if (liveTried || was in listOf("connecting", "listening", "thinking", "speaking")) {
                liveTried = false
                val e = VoiceService.lastEnd
                if (e.startsWith("error:")) {
                    // คุยสดไม่ได้ (เช่น เน็ต/โควตา) → ใช้แบบเดิมให้เลย ไม่ต้องกดใหม่
                    show(t("คุยสดไม่ได้ตอนนี้", "Live chat unavailable"), e.removePrefix("error:"), true)
                    if (was == "connecting" && visible) h.postDelayed({ if (!VoiceService.talking()) { startListening() } }, 1500)
                } else { idleText(); paint() }
            }
        }
        listening = VoiceService.talking() || wantListen
        paint()
        if (VoiceService.talking()) { h.removeCallbacks(levelLoop); h.post(levelLoop) }
    }
    private val levelLoop = object : Runnable { override fun run() { if (VoiceService.talking() && ::micBtn.isInitialized) { micBtn.level = if (VoiceService.state == "speaking") 0.35f else Mic.level; h.postDelayed(this, 80) } else if (::micBtn.isInitialized && !wantListen) micBtn.level = 0f } }

    /** ทุกอย่างที่ต้องใช้บริการเบื้องหลัง: ต้องเชื่อมคอมร้าน + อนุญาตไมค์ก่อน → false = ยังไม่พร้อม (ขอให้แล้ว) */
    private fun needBasics(rq: Int): Boolean {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), rq); return false }
        askNotifOnce(); return true
    }
    /** เรียก "สบายใจ" (ทางหลัก) เปิด/ปิด — เปิด = สร้างคำเรียกด้วยกุญแจ Picovoice ของ Arak แล้วเริ่มฟัง */
    private fun setWake(on: Boolean) {
        if (!on) { store.wake = false; VoiceService.sync(this); rebuild(); return }
        if (!needBasics(RQ_MIC_READY)) return
        if (store.pvKey.isEmpty()) { wakeDialog(); return }
        show(t("กำลังเตรียมคำเรียก…", "Preparing the wake word…"), t("ครั้งแรกใช้เวลาสักครู่", "Takes a moment the first time"))
        bg {
            val err = Wake.train(this) ?: if (Wake.start(this).also { Wake.stop() }) null else Wake.lastError
            h.post {
                if (err != null) { store.wake = false; show(t("เรียกชื่อยังใช้ไม่ได้", "Wake word not ready"), err, true); rebuild(); return@post }
                store.wake = true; VoiceService.sync(this); batteryOnce(); rebuild()
                val w = if (store.wakeWord == "hey") t("เฮ้ สบายใจ", "Hey Sabaijai") else t("สบายใจ", "Sabaijai")
                show(t("พูด “$w” ได้เลย ✓", "Just say “$w” ✓"), t("จุดเขียวไมค์ของ Android จะขึ้นตลอด · แอปอื่นใช้ไมค์ = สบายใจหลบให้เอง", "Android's green mic dot stays on · other apps using the mic always come first"))
            }
        }
    }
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
        store.pvKey.isEmpty() -> t("ตั้งค่าครั้งเดียว ›", "Set up once ›")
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
        val hasKey = store.pvKey.isNotEmpty()
        val items = arrayOf(
            t("1. สมัครบัญชี Picovoice ฟรี แล้วคัดลอก AccessKey", "1. Sign up for a free Picovoice account and copy the AccessKey"),
            t("2. วางกุญแจที่คัดลอกไว้", "2. Paste the copied key") + if (hasKey) "  ✓" else "",
            t("ผลทดลอง (ดู/ล้างนับใหม่)", "Results (view / reset)"))
        dialog().setTitle(t("เรียก “สบายใจ” โดยไม่ต้องแตะ", "Call “Sabaijai” hands-free"))
            .setItems(items) { _, w ->
                when (w) {
                    0 -> open("https://console.picovoice.ai/")
                    1 -> {
                        val clip = (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
                        if (clip.length < 20 || clip.contains(' ')) Toast.makeText(this, t("ในคลิปบอร์ดไม่ใช่กุญแจ — คัดลอก AccessKey จากหน้า Picovoice ก่อน", "The clipboard doesn't hold a key — copy the AccessKey first"), Toast.LENGTH_LONG).show()
                        else { store.pvKey = clip; store.wakeBuilt = ""; Toast.makeText(this, t("ใส่กุญแจแล้ว ✓", "Key saved ✓"), Toast.LENGTH_SHORT).show(); setWake(true) }
                    }
                    2 -> dialog().setTitle(t("ผลทดลองคำเรียก", "Wake-word results")).setMessage(trialText())
                        .setPositiveButton(t("ปิด", "Close"), null)
                        .setNeutralButton(t("ล้าง เริ่มนับใหม่", "Reset")) { _, _ -> store.trialFrom = 0; store.trialListenMs = 0; store.trialHits = 0; store.trialFalse = 0; store.trialYield = 0; store.trialBattPct = 0f; store.trialBattMs = 0; rebuild() }.show()
                }
            }.setNegativeButton(t("ปิด", "Close"), null).show()
    }

    // ================= v2.50 จอใช้ Claude =================
    private lateinit var claudeT: TextView
    fun refreshClaude() = h.post { rebuild() }
    private fun setClaude(on: Boolean) {
        if (on && !ClaudeUsage.loggedIn()) { startActivity(Intent(this, ClaudeLogin::class.java)); return }
        store.claudeOn = on; ClaudeUsage.schedule(this); rebuild()
        if (on) claudeNow() else bg { ClaudeUsage.clearBoard(this) }   // v2.52 ปิด = ล้างตัวเลขบนบอร์ด
    }
    private fun claudeNow() {
        if (!ClaudeUsage.loggedIn()) { startActivity(Intent(this, ClaudeLogin::class.java)); return }
        claudeT.text = t("กำลังอ่านตัวเลข…", "Reading…")
        bg { ClaudeUsage.update(this); h.post { paintClaude() } }
    }
    private fun clThemeNames() = arrayOf(t("ดำทอง", "Black & gold"), t("นีออน", "Neon"), t("ซากุระ", "Sakura"), t("สีตามค่า (เขียว→แดง)", "By value (green→red)"))
    /** v2.52 เลือกสีหน้าจอใช้ Claude → ส่ง "cltheme N" ไปบอร์ด (ช่องคอมร้าน) แล้วรอบอร์ดตอบ 🎨 */
    private fun clThemeDialog() {
        if (store.topic.isEmpty()) { Toast.makeText(this, t("เชื่อมคอมร้านก่อน (ตั้งค่า › คอมร้าน)", "Link the shop PC first"), Toast.LENGTH_LONG).show(); return }
        dialog().setTitle(t("สีหน้าจอใช้ Claude บนบอร์ด", "Board Claude-screen colors"))
            .setSingleChoiceItems(clThemeNames(), (store.clTheme - 1).coerceIn(0, 3)) { d, w ->
                d.dismiss(); store.clTheme = w + 1; rebuild()
                val topic = store.topic
                Thread {
                    val ok = try { Net.toPc(topic, "cltheme ${w + 1}", 10) { it.startsWith("🎨 สีหน้าจอใช้ Claude") } != null } catch (e: Exception) { false }
                    h.post { Toast.makeText(this, if (ok) t("เปลี่ยนสีบนบอร์ดแล้ว ✓", "Board colors changed ✓") else t("บอร์ดไม่ตอบ — ต้องเป็นบอร์ด v2.15 ขึ้นไป และต่อเน็ตอยู่", "The board didn't answer — needs board v2.15+ and online"), Toast.LENGTH_LONG).show() }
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
            store.topic.isEmpty() -> t("⚠ ยังไม่ได้เชื่อมคอมร้าน — บอร์ดยังไม่ได้ตัวเลข (ตั้งค่า › คอมร้าน)", "⚠ Shop PC not linked — the board gets nothing yet")
            store.claudeSent > 0 -> t("ส่งไปบอร์ดล่าสุด ${fmt.format(java.util.Date(store.claudeSent))} · แตะเพื่ออัปเดตตอนนี้", "Sent to the board ${fmt.format(java.util.Date(store.claudeSent))} · tap to update now")
            else -> t("แตะเพื่ออัปเดตตอนนี้", "Tap to update now")
        }
        claudeT.text = if (nums.isEmpty()) line2 else nums + "\n" + line2
        if (::rings.isInitialized) {
            val sv = if (j == null || j.isNull("s")) -1 else j.optInt("s"); val wv = if (j == null || j.isNull("w")) -1 else j.optInt("w")
            rings.set(sv, wv); put(clS, if (sv < 0) "–" else "$sv%"); put(clW, if (wv < 0) "–" else "$wv%")
            fun col(v: Int) = when { v < 0 -> Ui.faint; v < 50 -> Ui.online; v < 80 -> Ui.pause; else -> Ui.err }
            clS.setTextColor(col(sv)); clW.setTextColor(col(wv))
        }
    }

    // ================= ฟังเสียง (v2.49: แอปอัดเอง ตัดตามความเงียบ → ผู้ช่วย Gemini ฟังแล้วแปลงเป็นคำสั่ง) =================
    private fun startListening() {
        if (busy) { Toast.makeText(this, t("รอสักครู่ กำลังทำคำสั่งก่อนหน้า", "One moment — still doing the last command"), Toast.LENGTH_SHORT).show(); return }
        if (Mic.testPcm == null && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingListen = true; requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), RQ_MIC); return
        }
        stopSpeaking()
        pauseOthers(true)   // พักเพลงระหว่างฟัง (ตัดจบตามความเงียบได้แม่นขึ้น) — ฟังจบแล้วเพลงกลับมาเอง
        val l = Listen(this, object : Listen.Cb {
            override fun onLevel(level: Float, speaking: Boolean) { micBtn.level = level }
            override fun onSpeech() { show(t("ฟังอยู่… พูดต่อได้เลย", "Listening… keep going"), t("เว้นจังหวะคิดได้ · เงียบ 2 วิ = จบ · แตะไมค์ = ส่งเลย", "Pauses are fine · 2 s of silence ends · tap the mic to send now")) }
            override fun onDone(pcm: ByteArray, why: String, stats: String) {
                lsn = null; wantListen = false; listening = false; micBtn.level = 0f
                pauseOthers(false)
                when {
                    why == "cancel" -> { idleText(); paint() }
                    why == "error" -> { show(t("เปิดไมค์ไม่ได้", "Couldn't open the mic"), t("แอปอื่นอาจใช้ไมค์อยู่ — ปิดแอปนั้นแล้วแตะไมค์อีกครั้ง", "Another app may be using the mic — close it and try again"), true); Diag.log(this@MainActivity, "mic open failed") }
                    pcm.isEmpty() -> { lastListen = stats; show(t("ไม่ได้ยินเสียงพูด", "Didn't hear anything"), t("รอ 10 วินาทีแล้วไม่มีเสียงพูด — แตะไมค์แล้วพูดได้เลย", "No speech for 10 seconds — tap the mic and speak"), true); Diag.log(this@MainActivity, "listen: $stats") }
                    else -> askAudio(pcm, stats)
                }
            }
        })
        if (!l.start()) { pauseOthers(false); show(t("เปิดไมค์ไม่ได้", "Couldn't open the mic"), t("แอปอื่นอาจใช้ไมค์อยู่ (เช่น PhoneMic หรือโทรศัพท์) — ปิดแอปนั้นแล้วลองใหม่", "Another app may be using the mic — close it and try again"), true); Diag.log(this, "mic open failed"); return }
        lsn = l; wantListen = true; listening = true; micBtn.level = 0f
        show(t("กำลังฟัง… พูดได้เลย", "Listening… go ahead"), t("รอได้ 10 วินาที · พูดจบแล้วเงียบ 2 วิ = จบเอง · แตะไมค์ = ส่งเลย", "Waits 10 s · ends after 2 s of silence · tap the mic to send now"))
    }
    private fun stopListening() { lsn?.cancel(); lsn = null; wantListen = false; listening = false; pauseOthers(false); idleText(); paint() }

    /** พักเสียงแอปอื่น/เพลงระหว่างฟัง (ขอโฟกัสเสียงชั่วคราว) แล้วคืน */
    private fun pauseOthers(on: Boolean) {
        val am = getSystemService(AUDIO_SERVICE) as android.media.AudioManager
        if (Build.VERSION.SDK_INT < 26) return
        if (on) {
            val r = android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANT).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setOnAudioFocusChangeListener { }.build()
            focusReq = r; am.requestAudioFocus(r)
        } else { focusReq?.let { am.abandonAudioFocusRequest(it) }; focusReq = null }
    }

    /** ส่งเสียงให้ผู้ช่วย → ได้คำที่ได้ยิน + คำสั่ง แล้วทำเลย */
    private fun askAudio(pcm: ByteArray, stats: String) {
        setBusy(true)
        show(t("กำลังฟังให้เข้าใจ…", "Understanding…"), t("ส่งเสียงให้ผู้ช่วย (ใช้เน็ต)", "Sending to the assistant (needs internet)"))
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
        input.setText("")
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(input.windowToken, 0)
        run(s, false)
    }

    // ================= ทำคำสั่ง =================
    /** ข้อความที่พูด/พิมพ์ → เข้าใจเองในเครื่องก่อน (เร็ว) ไม่รู้จักค่อยถามผู้ช่วย Gemini */
    private fun run(text: String, spoken: Boolean) {
        if (busy) return
        val local = Proto.local(text)
        if (local != null) { exec(local, spoken, text); return }
        setBusy(true)
        show(t("กำลังคิด…", "Thinking…"), "“$text”")
        val ask = Proto.dropName(text).ifEmpty { text }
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
    private fun setBusy(b: Boolean) { busy = b; busyForTest = b }
    /** v2.56 อ่านตัวนับการใช้ AI วันนี้จากตัวกลาง แล้วเขียนเป็นภาษาคน */
    private var lastAiStat = ""
    private fun loadAiStat(v: TextView) {
        if (lastAiStat.isEmpty()) put(v, t("กำลังดู…", "Checking…"))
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
            // เครดิต Claude API $100 (ทดลอง ใช้ตอนพัฒนาแอปเท่านั้น) — สรุปจากงานที่ Claude เรียก (ช่องตัวกลาง sbjapi)
            val api = try {
                val j = org.json.JSONObject(org.json.JSONObject(Net.get("${Proto.RELAY}/t/sbjapi_arak_q4z8m1v7k2/last", 12000)).optString("body"))
                val at = java.text.SimpleDateFormat("d/M HH:mm", java.util.Locale.US).format(java.util.Date(j.optLong("at")))
                "\n\n" + t("เครดิต Claude API (ทดลอง \$${j.optInt("credit", 100)}): ใช้ไป \$${"%.2f".format(j.optDouble("spent"))} · เหลือ ~\$${"%.2f".format(j.optDouble("left"))}\n${j.optInt("calls")} ครั้ง · ${"%,d".format(j.optLong("in") + j.optLong("out"))} โทเค็น · นับถึง $at · หมดอายุ 11/12 16:17\n(ใช้ตอนพัฒนาแอปเท่านั้น แอปไม่ได้ใช้เครดิตนี้)",
                    "Claude API credit (trial \$${j.optInt("credit", 100)}): spent \$${"%.2f".format(j.optDouble("spent"))} · ~\$${"%.2f".format(j.optDouble("left"))} left\n${j.optInt("calls")} calls · ${"%,d".format(j.optLong("in") + j.optLong("out"))} tokens · as of $at · expires 11/12 16:17\n(only used while building the app)")
            } catch (e: Exception) { "" }
            h.post { lastAiStat = txt + api; put(v, lastAiStat) }
        }.start()
    }
    private fun bg(f: () -> Unit) = Thread { try { f() } catch (e: Exception) { h.post { setBusy(false); show(t("มีบางอย่างผิดพลาด", "Something went wrong"), e.message ?: "", true) } } }.start()

    /** ทำคำสั่ง — where ว่าง = ที่เดิมที่เพลงเล่นอยู่ (ยังไม่มี = มือถือ) */
    private fun exec(c: Cmd, spoken: Boolean, heard: String = "") {
        val where = when { c.where.isNotEmpty() -> c.where; c.what == "play" -> "phone"; else -> store.nowWhere.ifEmpty { "phone" } }
        val said = if (heard.isNotEmpty()) "“$heard” · " else ""
        when (c.what) {
            "answer", "none" -> {
                val s = c.say.ifEmpty { t("ไม่แน่ใจว่าให้ทำอะไร ลองพูดใหม่อีกครั้งครับ", "I'm not sure what you want — please try again") }
                show(if (c.what == "answer") t("สบายใจตอบ", "Sabaijai says") else t("ไม่แน่ใจว่าให้ทำอะไร", "Not sure what you want"), s, c.what == "none"); speak(s)
            }
            "play" -> if (where == "pc") pcDo(c, said) else phonePlay(c.q, said)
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
        show(t("กำลังหาเพลง…", "Finding the song…"), said + q)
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
                show(t("กำลังเปิดเพลง…", "Starting the song…"), first.title + if (first.artist.isNotEmpty()) " · " + first.artist else "")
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
                setBusy(false); Music.ctl?.run { stop(); clearMediaItems() }   // ไม่ให้ชื่อเพลงที่เล่นไม่ได้ค้างบนการ์ด
                Diag.log(this, "play FAIL in-app: ${tr.title} · error=${PlayerService.lastError} · botBlocked=${com.arak.sabaijai.yt.Yt.botBlocked} · detail=${PlayerService.lastDetail}")
                ytmPlay(q, said, if (com.arak.sabaijai.yt.Yt.botBlocked) t("YouTube ขอให้ยืนยันว่าไม่ใช่บอท (เน็ตนี้ถูกจำกัดชั่วคราว) เลยเปิด YouTube Music แทน", "YouTube asked to confirm you're not a bot (this network is limited for now), so YouTube Music was opened")
                    else t("เล่นในสบายใจไม่ได้ (YouTube อาจเปลี่ยนระบบ) เลยเปิด YouTube Music แทน", "Couldn't play in Sabaijai (YouTube may have changed), so YouTube Music was opened"))
            }
            else -> h.postDelayed({ waitStart(tr, q, said, t0) }, 300)
        }
    }

    private fun ytmPlay(q: String, said: String, why: String) {
        setBusy(true)
        show(t("กำลังหาเพลง…", "Finding the song…"), said + q)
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
            val c = Music.ctl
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
        if (topic.isEmpty()) { show(t("ยังไม่ได้เชื่อมคอมร้าน", "Shop PC not linked"), t("ดูวิธีเชื่อมที่ ตั้งค่า › คอมร้าน", "See Settings › Shop PC to link it"), true); return }
        if (c.what == "prev") { show(t("คอมร้านย้อนเพลงไม่ได้", "The PC can't go back a song"), t("ที่คอมสั่งได้: เปิดเพลง หยุด ต่อไป ดังขึ้น เบาลง", "On the PC you can: play, pause, next, louder, quieter"), true); return }
        val msg = Proto.pcText(c) ?: run { show(t("คอมร้านทำคำสั่งนี้ไม่ได้", "The PC can't do this"), t("ที่คอมสั่งได้: เปิดเพลง หยุด ต่อไป ดังขึ้น เบาลง", "On the PC you can: play, pause, next, louder, quieter"), true); return }
        setBusy(true)
        val what = when (c.what) { "play" -> t("เปิด \"${c.q}\" ที่คอมร้าน", "Play \"${c.q}\" on the PC"); "next" -> t("เพลงต่อไปที่คอม", "Next song on the PC"); "pause", "resume" -> t("หยุด/เล่นต่อที่คอม", "Pause/play on the PC"); "louder" -> t("ดังขึ้นที่คอม", "Louder on the PC"); else -> t("เบาลงที่คอม", "Quieter on the PC") }
        show(t("ส่งไปคอมร้านแล้ว — รอคอมตอบ…", "Sent to the shop PC — waiting…"), said + what)
        bg {
            val r = try { Net.toPc(topic, msg, if (c.what == "play") 45 else 20) { it.startsWith("🎵") || it.startsWith("🖥") } } catch (e: Exception) { "ERR" }
            h.post {
                setBusy(false)
                when {
                    r == "ERR" -> show(t("ส่งไปคอมไม่ได้ — เช็กเน็ต", "Couldn't reach the PC — check the internet"), said + what, true)
                    r == null -> show(t("คอมร้านไม่ตอบ", "The shop PC didn't answer"), t("คอมอาจหลับหรือปิดอยู่ — กด ⚡ ปลุกคอม ในการ์ดคอมร้านก่อน", "The PC may be asleep or off — tap ⚡ Wake on the Shop PC card first"), true)
                    r.startsWith("🖥") -> show(t("คอมร้านทำไม่ได้", "The PC couldn't do it"), r.lines().first().replace(Regex("^🖥️?⚠️?\\s*\\S+\\s*"), ""), true)
                    else -> {
                        if (c.what == "play") { store.nowTitle = c.q; store.nowWhere = "pc"; store.nowApp = "" ; refreshNow() }
                        else store.nowWhere = "pc"
                        show(t("คอมร้านทำแล้ว ✓", "Done on the shop PC ✓"), r.lines().first().removePrefix("🎵").trim())
                    }
                }
            }
        }
    }

    // ================= พูดตอบ =================
    private fun speak(s: String) {
        val tt = tts
        if (tt == null) {
            sayLater = s
            tts = TextToSpeech(this) { st -> ttsReady = st == TextToSpeech.SUCCESS; if (ttsReady) { tts?.language = if (en()) Locale.US else Locale("th", "TH"); sayLater?.let { tts?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "say") }; sayLater = null } }
            return
        }
        if (ttsReady) { tt.language = if (en()) Locale.US else Locale("th", "TH"); tt.speak(s, TextToSpeech.QUEUE_FLUSH, null, "say") }
    }
    private fun stopSpeaking() { try { tts?.stop() } catch (_: Exception) {} }

    private fun askNotifOnce() {
        if (Build.VERSION.SDK_INT >= 33 && !store.askedNotif && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            store.askedNotif = true; requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), RQ_NOTIF)
        }
    }

    // ================= หน้าต่างย่อย =================
    internal fun dialog() = AlertDialog.Builder(this, if (Ui.dark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
    private fun pcDialog() {
        if (store.topic.isEmpty()) { pc.linkDialog(); return }   // v2.53 วางลิงก์ปลุกคอมในแอปนี้ได้เลย ไม่ต้องใช้แอปเว็บ
        dialog().setTitle(t("คอมร้าน: เชื่อมแล้ว ✓", "Shop PC: linked ✓"))
            .setMessage(t("ปลุก/สลีป/รีสตาร์ท/ปิดคอม ที่การ์ดคอมร้านบนหน้าหลัก · พูด \"…ที่คอม\" ได้ เช่น \"เปิดเพลงคิดถึงที่คอม\"", "Use the Shop PC card on the main screen to wake/sleep/restart/shut down · or say \"…on the PC\""))
            .setPositiveButton(t("ปิด", "Close"), null)
            .setNeutralButton(t("เลิกเชื่อม", "Unlink")) { _, _ -> store.topic = ""; pc.stop(); rebuild() }.show()
    }
    private fun howTo() {
        dialog().setTitle(t("วิธีใช้", "How to use"))
            .setMessage(t("แตะไมค์แล้วพูด (หรือพิมพ์):\n\n🎵 เปิดเพลง: \"เปิดเพลงคิดถึง bodyslam\" · \"ขอเพลงชิลๆ\" → เพลงเล่นเองใน YouTube Music\n⏯ \"หยุด\" · \"เล่นต่อ\" · \"ต่อไป\" · \"ก่อนหน้า\"\n🔊 \"ดังขึ้น\" · \"เบาลง\"\n🖥️ ต่อท้าย \"ที่คอม\" = ทำที่คอมร้าน เช่น \"เปิดเพลงคิดถึงที่คอม\"\n💬 ถามอะไรก็ได้ ผู้ช่วยพูดตอบ\n\n🎤 แตะไมค์แล้วพูดได้เลย — ยังไม่พูด แอปรอ 10 วินาที · พูดเว้นจังหวะได้ · เงียบ 2 วินาที = จบเอง · แตะไมค์อีกครั้ง = ส่งทันที\n\nอยู่ในแอปเพลง: ดึงแถบแจ้งเตือนลง › \"🎤 พูดสั่ง\"",
                "Tap the mic and speak (or type):\n\n🎵 Play: \"play Kid Tueng by Bodyslam\" · \"some chill music\" → starts in YouTube Music\n⏯ \"pause\" · \"resume\" · \"next\" · \"previous\"\n🔊 \"louder\" · \"quieter\"\n🖥️ Add \"on the PC\" to do it on the shop PC\n💬 Ask anything — the assistant answers out loud\n\n🎤 Tap the mic and speak — waits 10 s if you haven't started · pauses are fine · 2 s of silence ends · tap again to send now\n\nIn the music app: pull down notifications › \"🎤 Speak\""))
            .setPositiveButton(t("เข้าใจแล้ว", "Got it"), null).show()
    }
    private fun changelog() {
        val txt = try { assets.open("CHANGELOG.md").bufferedReader().readText() } catch (e: Exception) { "" }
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
        if (manual) put(updRowT, t("กำลังเช็ก…", "Checking…"))
        bg {
            val v = Net.latest()
            h.post {
                if (v != null && Proto.newer(v, Proto.VERSION)) newVer = v
                refreshVer()
                if (manual) Toast.makeText(this, when { v == null -> t("เช็กไม่ได้ — ไม่มีเน็ต", "Couldn't check — no internet"); newVer != null -> t("มีรุ่นใหม่ v$v — แตะปุ่มสีเขียวด้านบน", "New version v$v — tap the green button at the top"); else -> t("✓ เป็นรุ่นล่าสุดแล้ว (v${Proto.VERSION})", "✓ You have the latest version (v${Proto.VERSION})") }, Toast.LENGTH_LONG).show()
            }
        }
    }
    private fun update() {
        val v = newVer ?: return
        if (dlPct in 0..99) return
        apkReady?.let { if (it.exists()) { install(it); return } }
        dlPct = 0; refreshVer()
        val f = File(File(cacheDir, "update"), "Sabaijai_v$v.apk")
        bg {
            val ok = try { Net.download("${Proto.PAGE}Sabaijai_v$v.apk", f) { p -> h.post { dlPct = p; refreshVer() } }; true } catch (e: Exception) { false }
            h.post {
                dlPct = -1; refreshVer()
                if (!ok) { Toast.makeText(this, t("โหลดไม่สำเร็จ — เช็กเน็ตแล้วแตะอีกครั้ง", "Download failed — check the internet and tap again"), Toast.LENGTH_LONG).show(); return@post }
                apkReady = f; install(f)
            }
        }
    }
    private fun install(f: File) {
        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            waitInstallPerm = true
            Toast.makeText(this, t("ครั้งแรก: เปิด \"อนุญาตจากแหล่งนี้\" ให้สบายใจ แล้วกดย้อนกลับ", "First time: turn on \"Allow from this source\" for Sabaijai, then go back"), Toast.LENGTH_LONG).show()
            try { startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))) } catch (_: Exception) {}
            return
        }
        val uri = androidx.core.content.FileProvider.getUriForFile(this, "com.arak.sabaijai.files", f)
        try { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { open(Proto.PAGE) }
    }
}

