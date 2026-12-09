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
    private lateinit var ppBtn: TextView; private lateinit var prevBtn: TextView
    private lateinit var artV: ImageView; private lateinit var seek: android.widget.SeekBar; private lateinit var posT: TextView; private lateinit var durT: TextView
    private var artShown = ""; private var seeking = false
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
        L.load(this)
        idleText()
        build()
        handleIntent(intent)
    }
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

    // ================= หน้าจอ =================
    internal fun tv(s: String, size: Float, color: Int = Ui.ink, weight: Int = 400) = TextView(this).apply {
        text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, size); setTextColor(color); typeface = Ui.font(this@MainActivity, weight); includeFontPadding = true
    }
    internal fun one(v: TextView) = v.apply { setSingleLine(); ellipsize = TextUtils.TruncateAt.END }
    internal fun lp(top: Int = 0) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }
    internal fun flex() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    internal fun card() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = rounded(Ui.card, 22, Ui.line); layoutParams = lp(10) }
    internal fun divider(indent: Int = 14) = View(this).apply { setBackgroundColor(Ui.line); layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { leftMargin = dp(indent) } }
    internal fun section(s: String) = tv(s, 12f, Ui.sub, 600).apply { setPadding(dp(8), dp(16), 0, 0) }
    internal fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(48); setPadding(dp(14), 0, dp(14), 0) }
    internal fun segmented(opts: List<Pair<String, String>>, cur: String, pick: (String) -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; setPadding(dp(3), dp(3), dp(3), dp(3)); background = rounded(Ui.soft, 10)
        for ((key, label) in opts) addView(tv(label, 12.5f, if (key == cur) Ui.segInk else Ui.sub, if (key == cur) 600 else 500).apply {
            gravity = Gravity.CENTER; minHeight = dp(34); setPadding(dp(11), 0, dp(11), 0)
            if (key == cur) background = rounded(Ui.segOn, 8)
            setOnClickListener { if (key != cur) pick(key) }
        })
    }
    private fun vol(up: Boolean, desc: String, click: () -> Unit) = VolIcon(this, up).apply {
        background = rounded(Ui.soft, 12); contentDescription = desc; isClickable = true
        layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply { leftMargin = dp(3); rightMargin = dp(3) }
        setOnClickListener { click() }
    }
    private fun ctl(sym: String, desc: String, click: () -> Unit) = tv(sym, 20f, Ui.ink, 500).apply {
        gravity = Gravity.CENTER; minHeight = dp(46); background = rounded(Ui.soft, 12); contentDescription = desc
        layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply { leftMargin = dp(3); rightMargin = dp(3) }
        setOnClickListener { click() }
    }

    private fun build() {
        L.load(this); Ui.apply(this); builtWith = look()
        if (stIdle) idleText()   // เปลี่ยนภาษาแล้วข้อความแนะนำเปลี่ยนตาม
        // v2.54 ธีมซากุระ: พื้นปราสาทซากุระเต็มจอ (อยู่กับที่) · แถบบน/ล่างโปร่ง
        if (window.decorView.background !is SakuraBg) window.setBackgroundDrawable(SakuraBg(this))
        window.statusBarColor = Color.argb(70, 26, 11, 58); window.navigationBarColor = Ui.nav
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = 0
        val tab = store.tab
        fun col() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(2), dp(12), dp(24)) }
        val home = col(); val pcTab = col(); val boardTab = col(); val setTab = col()

        // แถบบน (อยู่กับที่): ชื่อแท็บ + เวอร์ชัน (กลายเป็นปุ่มอัปเดตเมื่อมีรุ่นใหม่) + ภาษา
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), dp(10), dp(12), dp(6))
            addView(tv(when (tab) { "pc" -> t("คอมร้าน", "Shop PC"); "board" -> t("บอร์ดตัวปลุก", "Wake board"); "set" -> t("ตั้งค่า", "Settings"); else -> t("สบายใจ", "Sabaijai") }, 23f, Ui.ink, 600).apply {
                setShadowLayer(dpf(10f), 0f, dpf(2f), Color.argb(150, 255, 90, 170)) })
            verT = one(tv("", 11.5f, Ui.ink, 500)).apply { setPadding(dp(10), dp(3), dp(10), dp(3)); setOnClickListener { if (newVer != null) update() } }
            addView(LinearLayout(this@MainActivity).apply { setPadding(dp(10), 0, 0, 0); addView(verT) }, flex())
            addView(tv(if (en()) "ไทย" else "EN", 13f, Ui.ink, 500).apply {
                gravity = Gravity.CENTER; minWidth = dp(44); minHeight = dp(40); setPadding(dp(10), 0, dp(10), 0); background = rounded(Ui.soft, 20, Ui.line)
                contentDescription = t("เปลี่ยนเป็นภาษาอังกฤษ", "Switch to Thai")
                setOnClickListener { store.lang = if (en()) "th" else "en"; rebuild() }
            })
        }

        // หน้าหลัก: ตัวการ์ตูน + ปุ่มไมค์ + ข้อความสถานะ (1 บรรทัด) + รายละเอียด (2 บรรทัดเสมอ — ไม่ยืดหด)
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(4), dp(16), dp(10)); layoutParams = lp()
        }
        linkT = one(tv("", 12f, Ui.sub)).apply { gravity = Gravity.CENTER; setPadding(dp(14), dp(5), dp(14), dp(5)); background = rounded(Ui.card, 16, Ui.line) }
        hero.addView(linkT, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        hero.addView(ImageView(this).apply {   // ตัวการ์ตูนพิกเซล (คมชัด ไม่เบลอ)
            val bd = resources.getDrawable(R.drawable.sakura_devil, null) as android.graphics.drawable.BitmapDrawable
            bd.setFilterBitmap(false); bd.setAntiAlias(false); setImageDrawable(bd)
            scaleType = ImageView.ScaleType.FIT_CENTER; contentDescription = null
            layoutParams = LinearLayout.LayoutParams(dp(112), dp(132)).apply { topMargin = dp(14) }
            elevation = dpf(6f)
        })
        micBtn = MicButton(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(124), dp(124)).apply { topMargin = -dp(8) }; isClickable = true
            setOnClickListener { micTap() }
        }
        hero.addView(micBtn)
        statusT = one(tv("", 19f, Color.WHITE, 600)).apply { gravity = Gravity.CENTER; setShadowLayer(dpf(8f), 0f, dpf(1f), Color.argb(160, 20, 6, 40)) }
        detailT = tv("", 13f, Ui.sub).apply { gravity = Gravity.CENTER; setPadding(dp(6), dp(2), dp(6), 0); minLines = 2; maxLines = 2; ellipsize = TextUtils.TruncateAt.END; setShadowLayer(dpf(6f), 0f, dpf(1f), Color.argb(150, 20, 6, 40)) }
        hero.addView(statusT, lp(2)); hero.addView(detailT, lp())
        home.addView(hero)

        // v2.53/2.54 คอมร้าน: หน้าหลักมีแบบย่อ (สถานะ + 4 ปุ่มกลม) · แท็บคอมร้านมีเต็ม (+ จอคอม ภาพหน้าจอ เพลง ทัชแพด)
        if (tab == "pc") { pcTab.addView(pc.card(false)); pc.pageInto(pcTab) } else home.addView(pc.card(true))

        // การ์ดเพลง: ชื่อเพลง + เล่นที่ไหน + ปุ่ม ⏮ ⏯ ⏭ 🔉 🔊 (อยู่ที่เดิมเสมอ ไม่มีเพลง = จาง)
        val now = card()
        now.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(10), dp(12), 0)
            addView(android.widget.FrameLayout(this@MainActivity).apply {
                background = rounded(Ui.soft, 10); layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)); clipToOutline = true
                outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
                addView(tv("♪", 20f, Ui.accent, 600).apply { gravity = Gravity.CENTER }, android.widget.FrameLayout.LayoutParams(-1, -1))
                artV = ImageView(this@MainActivity).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
                addView(artV, android.widget.FrameLayout.LayoutParams(-1, -1))
            })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, 0, 0)
                nowT = one(tv("", 14.5f, Ui.ink, 500)); nowSub = one(tv("", 12f, Ui.sub))
                addView(nowT); addView(nowSub)
            }, flex())
        })
        // แถบเวลาเพลง (จองที่ไว้เสมอ — ไม่มีเพลง/เล่นใน YouTube Music = จาง แตะไม่ได้)
        now.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), dp(4), dp(12), 0)
            posT = tv("0:00", 11.5f, Ui.faint).apply { minWidth = dp(40); gravity = Gravity.END }
            seek = android.widget.SeekBar(this@MainActivity).apply {
                max = 1000; contentDescription = t("ตำแหน่งในเพลง", "Song position")
                progressTintList = android.content.res.ColorStateList.valueOf(Ui.accent); thumbTintList = android.content.res.ColorStateList.valueOf(Ui.accent)
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Ui.line)
                setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(b: android.widget.SeekBar?, v: Int, user: Boolean) { if (user) put(posT, fmt(Music.dur() * v / 1000)) }
                    override fun onStartTrackingTouch(b: android.widget.SeekBar?) { seeking = true }
                    override fun onStopTrackingTouch(b: android.widget.SeekBar?) { seeking = false; Music.ctl?.seekTo(Music.dur() * (b?.progress ?: 0) / 1000) }
                })
            }
            durT = tv("0:00", 11.5f, Ui.faint).apply { minWidth = dp(36) }
            addView(posT); addView(seek, flex()); addView(durT)
        })
        ctlBox = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(9), dp(4), dp(9), dp(12)) }
        prevBtn = ctl("⏮\uFE0E", t("เพลงก่อนหน้า", "Previous song")) { exec(Cmd("prev"), false) }
        ppBtn = ctl("⏯\uFE0E", t("หยุด / เล่นต่อ", "Pause / play")) { exec(Cmd(if (store.nowWhere != "pc" && (Music.playing() || (!inApp() && Player.playing(this)))) "pause" else "resume"), false) }
        ctlBox.addView(prevBtn); ctlBox.addView(ppBtn)
        ctlBox.addView(ctl("⏭\uFE0E", t("เพลงต่อไป", "Next song")) { exec(Cmd("next"), false) })
        ctlBox.addView(vol(false, t("เสียงเบาลง", "Volume down")) { exec(Cmd("quieter"), false) })
        ctlBox.addView(vol(true, t("เสียงดังขึ้น", "Volume up")) { exec(Cmd("louder"), false) })
        now.addView(ctlBox)
        home.addView(now)

        // ช่องพิมพ์สั่ง (แทนการพูด)
        val typeRow = card().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(4), dp(6), dp(4)) }
        input = EditText(this).apply {
            hint = t("พิมพ์สั่งแทนพูด เช่น คิดถึง bodyslam", "Type instead, e.g. play Bodyslam"); setSingleLine()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setTextColor(Ui.ink); setHintTextColor(Ui.faint); typeface = Ui.font(this@MainActivity)
            background = null; imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, a, e -> if (a == EditorInfo.IME_ACTION_SEND || e?.keyCode == KeyEvent.KEYCODE_ENTER) { sendTyped(); true } else false }
        }
        typeRow.addView(input, flex())
        typeRow.addView(tv(t("ส่ง", "Send"), 14f, Color.WHITE, 600).apply {
            gravity = Gravity.CENTER; minWidth = dp(64); minHeight = dp(42); background = rounded(Ui.accent, 10); setOnClickListener { sendTyped() }
        })
        home.addView(typeRow)

        // v2.49 ผู้ช่วยเสียง (ตอนขับรถ)
        setTab.addView(section(t("ผู้ช่วยเสียง (ตอนขับรถ)", "Voice assistant (driving)")))
        val va = card()
        fun seg2(label: String, opts: List<Pair<String, String>>, cur: String, pick: (String) -> Unit) = row().apply {
            minimumHeight = dp(54); setPadding(dp(14), 0, dp(8), 0)
            addView(one(tv(label, 14f)), flex()); addView(segmented(opts, cur, pick))
        }
        val onOff = listOf("on" to t("เปิด", "On"), "off" to t("ปิด", "Off"))
        va.addView(seg2(t("เรียก “สบายใจ” (ฟังตลอด)", "Say “Sabaijai” (always listening)"), onOff, if (store.wake && store.pvKey.isNotEmpty()) "on" else "off") { setWake(it == "on") })
        va.addView(divider())
        va.addView(seg2(t("คำเรียก", "Wake word"), listOf("plain" to t("สบายใจ", "Sabaijai"), "hey" to t("เฮ้ สบายใจ", "Hey Sabaijai")), store.wakeWord) { store.wakeWord = it; if (store.wake) setWake(true) else rebuild() })
        va.addView(divider())
        va.addView(row().apply {
            setOnClickListener { wakeDialog() }
            addView(one(tv(t("ตั้งค่า + ผลทดลองคำเรียก", "Setup + wake-word results"), 14f)), flex())
            addView(one(tv(wakeLabel(), 13f, Ui.accent, 500)).apply { setPadding(dp(10), 0, 0, 0) })
        })
        va.addView(divider())
        va.addView(seg2(t("ปุ่มหูฟัง/พวงมาลัย (กด 2 ครั้ง)", "Headset/wheel button (press twice)"), onOff, if (store.buttons) "on" else "off") { setButtons(it == "on") })
        va.addView(divider())
        va.addView(seg2(t("ทักเองเมื่อขึ้นรถ (บลูทูธรถ)", "Greet me in the car (Bluetooth)"), onOff, if (store.greet && btOk()) "on" else "off") { setGreet(it == "on") })
        va.addView(divider())
        va.addView(seg2(t("แตะไมค์ =", "Mic tap ="), listOf("live" to t("คุยกับผู้ช่วย", "Talk"), "simple" to t("สั่งสั้นๆ", "Quick command")), if (store.simpleMic) "simple" else "live") { store.simpleMic = it == "simple"; rebuild() })
        va.addView(divider())
        va.addView(seg2(t("เสียงผู้ช่วย", "Assistant voice"), listOf("m" to t("ผู้ชาย", "Male"), "f" to t("ผู้หญิง", "Female")), store.voice) { store.voice = it; rebuild() })
        va.addView(divider())
        va.addView(seg2(t("ระหว่างคุย เพลง", "Music while talking"), listOf("duck" to t("หรี่", "Lower"), "pause" to t("หยุดก่อน", "Pause")), store.duck) { store.duck = it; rebuild() })
        setTab.addView(va)

        // v2.50 จอใช้ Claude บนบอร์ด
        val cuHead = section(t("จอใช้ Claude บนบอร์ด", "Claude usage on the board"))
        val cu = card()
        cu.addView(row().apply {
            setOnClickListener { if (ClaudeUsage.loggedIn()) claudeLogoutAsk() else startActivity(Intent(this@MainActivity, ClaudeLogin::class.java)) }
            addView(one(tv(t("บัญชี claude.ai", "claude.ai account"), 14f)), flex())
            addView(one(tv(if (ClaudeUsage.loggedIn()) t("ล็อกอินแล้ว ✓", "Signed in ✓") else t("ล็อกอินครั้งเดียว ›", "Sign in once ›"), 13f, Ui.accent, 500)).apply { setPadding(dp(10), 0, 0, 0) })
        })
        cu.addView(divider())
        cu.addView(row().apply {
            minimumHeight = dp(54); setPadding(dp(14), 0, dp(8), 0)
            addView(one(tv(t("ส่งตัวเลข Claude ไปที่บอร์ด", "Send Claude usage to the board"), 14f)), flex())
            addView(segmented(listOf("on" to t("ส่ง", "On"), "off" to t("ไม่ส่ง", "Off")), if (store.claudeOn) "on" else "off") { setClaude(it == "on") })
        })
        cu.addView(divider())
        cu.addView(row().apply {   // v2.52 เลือกสีหน้าจอบนบอร์ด (บอร์ด v2.15+)
            setOnClickListener { clThemeDialog() }
            addView(one(tv(t("สีบนบอร์ด", "Board colors"), 14f)), flex())
            addView(one(tv(clThemeNames()[(store.clTheme - 1).coerceIn(0, 3)] + " ›", 13f, Ui.accent, 500)).apply { setPadding(dp(10), 0, 0, 0) })
        })
        cu.addView(divider())
        claudeT = tv("", 13f, Ui.sub).apply { setPadding(dp(14), dp(10), dp(14), dp(10)); minLines = 2; maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        cu.addView(row().apply { setPadding(0, 0, 0, 0); setOnClickListener { claudeNow() }; addView(claudeT, flex()) })
        paintClaude()

        // v2.53 บอร์ดตัวปลุก (เดิมอยู่ในแอปเว็บ › ตั้งค่า)
        if (tab == "board") boardTab.addView(pc.boardCard())
        boardTab.addView(cuHead); boardTab.addView(cu)

        // ตั้งค่า
        setTab.addView(section(t("ตั้งค่า", "Settings")))
        val set = card()
        set.addView(row().apply {
            setOnClickListener { pcDialog() }
            addView(one(tv(t("คอมร้าน (สั่ง \"…ที่คอม\" + ผู้ช่วย)", "Shop PC (\"…on the PC\" + assistant)"), 14f)), flex())
            pcRowT = one(tv("", 13f, Ui.accent, 500)).apply { setPadding(dp(10), 0, 0, 0) }; addView(pcRowT)
        })
        set.addView(divider())
        set.addView(row().apply {
            minimumHeight = dp(54); setPadding(dp(14), 0, dp(8), 0)
            addView(one(tv(t("เพลงในมือถือเล่นด้วย", "Play phone music in"), 14f)), flex())
            addView(segmented(listOf("app" to t("สบายใจ", "Sabaijai"), "ytm" to "YouTube Music"), store.playWith) { store.playWith = it; rebuild() })
        })
        set.addView(divider())
        set.addView(row().apply {
            minimumHeight = dp(54); setPadding(dp(14), 0, dp(8), 0)
            addView(one(tv(t("ส่งบันทึกไมค์/เพลงให้ Claude ช่วยแก้", "Send mic/music logs to Claude"), 14f)), flex())
            addView(segmented(listOf("on" to t("ส่ง", "On"), "off" to t("ไม่ส่ง", "Off")), if (store.diag) "on" else "off") { store.diag = it == "on"; rebuild() })
        })
        set.addView(divider())
        set.addView(row().apply {
            minimumHeight = dp(54); setPadding(dp(14), 0, dp(8), 0)
            addView(one(tv(t("ภาษา", "Language"), 14f)), flex())
            addView(segmented(listOf("th" to "ไทย", "en" to "English"), store.lang) { store.lang = it; rebuild() })
        })
        setTab.addView(set)

        // ช่วยเหลือ (แถวละเรื่อง ไม่ชนกันทุกภาษา)
        setTab.addView(section(t("ช่วยเหลือ", "Help")))
        val help = card()
        fun helpRow(label: String, trail: String, color: Int = Ui.ink, click: () -> Unit) = row().apply {
            setOnClickListener { click() }
            addView(one(tv(label, 14f, color)), flex())
            addView(tv(trail, 13f, Ui.accent, 500).apply { setPadding(dp(10), 0, 0, 0) })
        }
        help.addView(helpRow(t("วิธีใช้ / พูดอะไรได้บ้าง", "How to use / what to say"), "›") { howTo() })
        help.addView(divider())
        help.addView(helpRow(t("มีอะไรใหม่ (ประวัติเวอร์ชัน)", "What's new (version history)"), "›") { changelog() })
        help.addView(divider())
        val upd = helpRow(t("เช็กอัปเดต", "Check for updates"), "v${Proto.VERSION}  ›") { if (newVer != null) update() else checkUpdate(true) }
        updRowT = upd.getChildAt(0) as TextView
        help.addView(upd)
        help.addView(divider())
        help.addView(helpRow(t("หน้าโหลดแอป", "Download page"), "›") { open(Proto.PAGE) })
        help.addView(divider())
        help.addView(helpRow(t("ถอนการติดตั้งแอปนี้", "Uninstall this app"), "›", Ui.danger) { uninstall() })
        setTab.addView(help)

        val root = when (tab) { "pc" -> pcTab; "board" -> boardTab; "set" -> setTab; else -> home }

        // v2.3 (PhoneMic): ใช้กรอบเลื่อนเดิม เปลี่ยนแค่ข้างใน + เลื่อนกลับก่อนวาดภาพแรก → ไม่กระพริบ ไม่เด้งขึ้นบน
        // v2.54: แถบบน + กรอบเลื่อน + แถบแท็บล่าง (แถบบน/ล่างอยู่กับที่)
        val keepY = if (tab == builtTab) scroller?.scrollY ?: 0 else 0
        builtTab = tab
        val sv = scroller ?: ScrollView(this).also { v ->
            scroller = v
            frame = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
            setContentView(frame)
            v.viewTreeObserver.addOnDrawListener { if (logDraws) drawLog.add(v.scrollY) }
        }
        val fr = frame!!
        sv.setBackgroundColor(Color.TRANSPARENT); sv.isFillViewport = true; sv.overScrollMode = View.OVER_SCROLL_NEVER; sv.isVerticalScrollBarEnabled = false
        sv.removeAllViews(); sv.addView(root)
        fr.removeAllViews()
        fr.addView(topBar)
        fr.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        fr.addView(navBar(tab))
        if (keepY > 0) sv.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                sv.viewTreeObserver.removeOnPreDrawListener(this)
                sv.scrollTo(0, keepY)
                return sv.scrollY == keepY
            }
        })
        paint(); refreshRows(); refreshNow(true); refreshVer()
    }
    private fun rebuild() { build() }
    private var frame: LinearLayout? = null; private var builtTab = ""
    /** v2.54 แถบแท็บล่าง 4 แท็บ */
    private fun navBar(cur: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Ui.nav); setPadding(dp(6), dp(6), dp(6), dp(6))
        for ((k, ic, l) in listOf(Triple("home", "🌸", t("หน้าหลัก", "Home")), Triple("pc", "🖥️", t("คอมร้าน", "Shop PC")), Triple("board", "📟", t("บอร์ด", "Board")), Triple("set", "⚙️", t("ตั้งค่า", "Settings")))) {
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; minimumHeight = dp(56); isClickable = true; contentDescription = l
                alpha = if (k == cur) 1f else 0.62f
                if (k == cur) background = rounded(Ui.accentSoft, 16)
                addView(tv(ic, 19f).apply { gravity = Gravity.CENTER })
                addView(tv(l, 11.5f, if (k == cur) Ui.accent else Ui.ink, if (k == cur) 600 else 500).apply { gravity = Gravity.CENTER })
                setOnClickListener { if (store.tab != k) { store.tab = k; rebuild() } }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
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
        stTitle = t("แตะไมค์แล้วพูดได้เลย", "Tap the mic and speak")
        stDetail = t("เช่น “เปิดเพลงคิดถึง bodyslam”\n“ต่อไป” · “เบาลง” · “…ที่คอม”", "e.g. “play Kid Tueng by Bodyslam”\n“next” · “quieter” · “…on the PC”")
        stErr = false
    }
    private fun paint() {
        if (!::statusT.isInitialized) return
        put(statusT, stTitle); put(detailT, stDetail)
        val tc = if (stErr) Ui.errTitle else Color.WHITE
        if (statusT.currentTextColor != tc) statusT.setTextColor(tc)
        micBtn.fill = Ui.live
        micBtn.iconColor = if (stErr && !listening) Ui.errTitle else Color.WHITE
        micBtn.glow = listening
        micBtn.contentDescription = if (listening) t("หยุดฟัง", "Stop listening") else t("แตะแล้วพูดสั่ง", "Tap and speak")
        put(linkT, if (store.topic.isEmpty()) t("คอมร้าน: ยังไม่เชื่อม (เปิดเพลงในมือถือได้เลย)", "Shop PC: not linked (phone music works now)") else t("คอมร้าน: เชื่อมแล้ว · ผู้ช่วย Gemini พร้อม", "Shop PC: linked · Gemini assistant ready"))
    }
    private fun refreshRows() {
        if (!::pcRowT.isInitialized) return
        put(pcRowT, if (store.topic.isEmpty()) t("ยังไม่เชื่อม ›", "Not linked ›") else t("เชื่อมแล้ว ✓", "Linked ✓"))
        paint()
    }
    private fun refreshVer() {
        if (!::verT.isInitialized) return
        val nv = newVer
        val s = when { dlPct in 0..99 -> t("กำลังโหลด $dlPct%", "Downloading $dlPct%"); nv != null -> t("อัปเดตเป็น v$nv", "Update to v$nv"); else -> "v${Proto.VERSION}" }
        put(verT, s)
        val on = nv != null
        verT.setTextColor(if (on) Color.WHITE else Ui.faint)
        verT.background = if (on) rounded(Ui.accent, 99) else null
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
        put(ppBtn, if (pc) "⏯\uFE0E" else if (playing) "❚❚" else "▶\uFE0E")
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
                    show(if (err == "busy") t("ผู้ช่วยถูกใช้ถี่เกินไป", "Assistant is busy") else t("ส่งเสียงไม่ได้ — เช็กเน็ต", "Couldn't send — check the internet"),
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
                else show(if (err == "busy") t("ผู้ช่วยถูกใช้ถี่เกินไป", "Assistant is busy") else t("ผู้ช่วยตอบไม่ได้ตอนนี้", "The assistant can't answer right now"),
                    t("ลองใหม่อีกครั้ง หรือพูดว่า “เปิดเพลง …ชื่อเพลง”", "Try again, or say “play …song name”"), true)
            }
        }
    }
    private fun setBusy(b: Boolean) { busy = b; busyForTest = b }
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

