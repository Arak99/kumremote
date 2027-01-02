// PhoneMic — หน้าจอแอป (v2.0: หน้าตาใหม่แบบกะทัดรัด, สว่าง/มืด, ไทย/English)
package com.arak.sabaijaimic

import android.Manifest
import android.app.Activity
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Dialog
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.view.Window
import android.widget.FrameLayout
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

class MainActivity : Activity() {
    companion object {
        /** ใช้ในชุดทดสอบเท่านั้น: หน้าจอที่เปิดอยู่ */
        @Volatile var current: MainActivity? = null
        /** ใช้ในชุดทดสอบ: แสดงแถวปุ่มลัด (ปกติมีเฉพาะ Android 13 ขึ้นไป) */
        @Volatile var tileForTest = false
    }
    fun isVisibleNow() = visible
    /** ชุดทดสอบ: ข้อความยาวบนการ์ดต้องไม่โดนตัด ("…") */
    fun cutTextsForTest(st: String, det: String): String {
        statusT.text = st; detailT.text = det
        statusT.measure(View.MeasureSpec.makeMeasureSpec(statusT.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(statusT.height, View.MeasureSpec.EXACTLY))
        detailT.measure(View.MeasureSpec.makeMeasureSpec(detailT.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(detailT.height, View.MeasureSpec.EXACTLY))
        val a = statusT.layout?.getEllipsisCount(0) ?: -1
        val b = (0 until (detailT.layout?.lineCount ?: 0)).sumOf { detailT.layout.getEllipsisCount(it) }
        val shown = detailT.layout?.let { l ->
            if (l.lineCount !in 1..2 || l.height > detailT.height) 0 else l.getLineEnd(l.lineCount - 1)
        } ?: 0
        // แถบอัปเดต (ข้อความตอนกำลังโหลด/ติดตั้ง) ต้องเห็นครบ
        updT.text = L.t("กำลังติดตั้ง", "Installing")
        updT.measure(View.MeasureSpec.makeMeasureSpec(updT.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(updT.height, View.MeasureSpec.EXACTLY))
        val u = updT.layout?.let { l -> (0 until l.lineCount).sumOf { l.getEllipsisCount(it) } } ?: -1
        return "updCut=$u statusCut=$a detailCut=$b detailShown=$shown/${det.length} statusSp=${statusT.textSize / resources.displayMetrics.scaledDensity}"
    }
    /** ใช้ในชุดทดสอบ: ตำแหน่งเลื่อน และสั่งเปลี่ยนภาษาแบบเดียวกับกดปุ่ม */
    fun scrollYForTest() = scroller?.scrollY ?: -1
    fun setLangForTest(l: String) { store.lang = l; rebuild() }
    /** ใช้ในชุดทดสอบ: ตำแหน่งและขนาดของทุกชิ้นบนหน้าจอ (เปลี่ยนภาษาแล้วต้องเท่าเดิม) */
    fun boxesForTest(): List<String> {
        val out = mutableListOf<String>(); val xy = IntArray(2)
        fun walk(v: View) {
            if (v.visibility != View.VISIBLE) return
            v.getLocationOnScreen(xy); out.add("${v.javaClass.simpleName} ${xy[0]},${xy[1]} ${v.width}x${v.height}")
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        val root = scroller?.getChildAt(0) as? ViewGroup ?: return out
        for (i in 0 until root.childCount) walk(root.getChildAt(i))
        return out
    }
    fun rebuildForTest() = rebuild()
    fun setThemeForTest(t: String) { store.theme = t; rebuild() }
    /** ใช้ในชุดทดสอบ: ตำแหน่งเลื่อนของทุกภาพที่วาดขึ้นจอ (ตรวจว่าไม่มีภาพไหนเด้งไปบนสุด) */
    @Volatile var logDraws = false
    val drawLog: MutableList<Int> = java.util.Collections.synchronizedList(mutableListOf())
    private lateinit var store: Store
    private val h = Handler(Looper.getMainLooper())
    private lateinit var micBtn: MicButton
    private val meter by lazy { MeterView(this) }
    private lateinit var chip: Say
    private lateinit var dot: View
    private lateinit var strip: FrameLayout
    private var lastTone = 0
    private var loud = false
    private lateinit var statusT: Say
    private lateinit var detailT: Say
    private lateinit var muteBtn: MicButton
    private lateinit var pcBox: LinearLayout
    private lateinit var updT: Say
    private var askedInstallPerm = false
    private var installOnReturn = false
    private lateinit var callToggle: ToggleView
    private lateinit var quick: LinearLayout
    private lateinit var tileButton: Say
    private lateinit var autoUpdT: Say
    private fun addTile() {
        if (Build.VERSION.SDK_INT < 33) return
        try {
            val sbm = getSystemService(android.app.StatusBarManager::class.java)
            sbm.requestAddTileService(android.content.ComponentName(this, CallTile::class.java), t("PhoneMic ระหว่างสาย", "PhoneMic calls"),
                android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_stat_mic), mainExecutor) { r ->
                val added = r == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                    r == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                if (added) store.tileAdded = true
                if (isDestroyed || isFinishing) return@requestAddTileService
                tickCall()
                say(if (added)
                    t("เพิ่มปุ่มในแถบด้านบนแล้ว", "PhoneMic is in Quick Settings.")
                    else t("หากต้องการเพิ่มปุ่ม ให้ปัดลง แตะ ✎ แล้วลากปุ่ม PhoneMic ระหว่างสายไปยังแถบด้านบน", "To add PhoneMic, swipe down, tap Edit and drag PhoneMic calls into Quick Settings."))
            }
        } catch (_: Exception) { say(t("ปัดลง แตะ ✎ แล้วลากปุ่ม PhoneMic ระหว่างสายไปยังแถบด้านบน", "Swipe down, tap Edit and drag PhoneMic calls into Quick Settings.")) }
    }
    private lateinit var updCheckT: Say
    @Volatile private var visible = false; private var pendingStart = false; private var lastUpdCheck = 0L
    @Volatile private var near: List<Net.Found> = emptyList()
    private var pcsShown = ""
    private var builtWith = ""
    private var scroller: ScrollView? = null

    private val t = L::t
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun dpf(v: Float) = v * resources.displayMetrics.density
    private fun rounded(color: Int, r: Int, stroke: Int = 0) = GradientDrawable().apply { cornerRadius = dpf(r.toFloat()); setColor(color); if (stroke != 0) setStroke(dp(1), stroke) }
    private fun look() = "${Ui.isDark(this)}|${store.lang}"

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = Store(this)
        b?.getBundle("folds")?.let { for (k in it.keySet()) opened[k] = it.getInt(k) }
        askedInstallPerm = b?.getBoolean("askedInstallPerm") == true
        installOnReturn = b?.getBoolean("installOnReturn") == true
        build()
        Updater.schedule(this)
        handleIntent(intent)
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBundle("folds", Bundle().apply { for ((key, y) in opened) putInt(key, y) })
        outState.putBoolean("askedInstallPerm", askedInstallPerm)
        outState.putBoolean("installOnReturn", installOnReturn)
        super.onSaveInstanceState(outState)
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); handleIntent(i) }
    /** v2.8: แตะแจ้งเตือน "เปิดไมค์ต่อ" หลังอัปเดต */
    private fun handleIntent(i: Intent?) {
        if (i?.getBooleanExtra("startMic", false) != true) return
        i.removeExtra("startMic")
        Updater.channel(this).cancel(6)
        if (!MicState.running) onMain()
    }

    private fun tv(s: String, size: Float, color: Int = Ui.ink, weight: Int = 400) = Say(this).apply {
        text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, size); setTextColor(color); typeface = Ui.font(this@MainActivity, weight)
        setLineSpacing(0f, 1.05f); includeFontPadding = true
    }
    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }
    private fun card() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = rounded(Ui.card, 14, Ui.line); layoutParams = lp() }
    private fun divider(indent: Int = 0) = View(this).apply { setBackgroundColor(Ui.line); layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { leftMargin = dp(indent) } }
    private fun line(s: String, size: Int = 16, color: Int = Ui.ink, weight: Int = 400) =
        tv(s, size.toFloat(), color, weight).apply { fit(size); gravity = Gravity.CENTER_VERTICAL }

    private fun row(left: Int = 14, right: Int = 14) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        isBaselineAligned = false
        setPadding(dp(left), 0, dp(right), 0)
        layoutParams = lp().apply { height = dp(52) }
    }
    private fun flex(weight: Float = 1f) = LinearLayout.LayoutParams(0, -1, weight)
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun fixed(w: Int, h: Int) = LinearLayout.LayoutParams(dp(w), dp(h))

    private fun hero() = column().apply {
        tag = "micCard"
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = rounded(Ui.hero, 20)
        layoutParams = lp().apply { height = dp(192) }
        addView(row(0, 0).apply {
            dot = View(context)
            addView(dot, fixed(10, 10).apply { rightMargin = dp(8) })
            statusT = line("", 15, Color.WHITE, 600)
            addView(statusT, flex(.43f).apply { rightMargin = dp(6) })
            chip = line("", 13, Color.WHITE, 500).apply {
                gravity = Gravity.CENTER
                background = rounded(Ui.strip, 8, 0xff175259.toInt())
                setPadding(dp(6), 0, dp(6), 0)
            }
            addView(chip, flex(.57f))
        }, lp().apply { height = dp(28) })
        strip = FrameLayout(context).apply {
            background = rounded(Ui.strip, 10, 0xff164c53.toInt())
            setPadding(dp(8), 0, dp(8), 0)
            (meter.parent as? ViewGroup)?.removeView(meter)
            addView(meter, FrameLayout.LayoutParams(-1, dp(26), Gravity.CENTER))
            detailT = tv("", 13f, Color.WHITE).apply { fit(13, 2); gravity = Gravity.CENTER }
            addView(detailT, FrameLayout.LayoutParams(-1, -1))
        }
        addView(strip, lp(12).apply { height = dp(36) })
        addView(row(0, 0).apply {
            micBtn = MicButton(context, false) { onMain() }
            muteBtn = MicButton(context, true) { MicService.toggleMute(this@MainActivity) }
            addView(micBtn, flex())
            addView(muteBtn, fixed(116, 72).apply { leftMargin = dp(10) })
        }, lp(12).apply { height = dp(72) })
        lastTone = 0; loud = false
    }

    private fun setting(s: String) = line(s).apply { tag = "setting" }
    private fun LinearLayout.describe(s: String) {
        addView(line(s, 13, Ui.sub).apply {
            tag = "description"; setPadding(dp(14), 0, dp(14), dp(8))
        }, lp().apply { height = dp(34) })
    }
    private fun switchRow(s: String, checked: Boolean, change: (Boolean) -> Unit) = row().apply {
        val toggle = ToggleView(context).apply {
            desc = s; this.checked = checked; onChange = change
        }
        addView(setting(s), flex())
        addView(toggle, fixed(56, 48))
        setOnClickListener { toggle.performClick() }
    }

    private val opened = mutableMapOf<String, Int>()
    private var moving: ValueAnimator? = null

    private fun scrollToY(y: Int, done: () -> Unit = {}) {
        val sv = scroller ?: return
        if (sv.scrollY == y || (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())) {
            sv.scrollTo(0, y); done(); return
        }
        val animator = ValueAnimator.ofInt(sv.scrollY, y)
        moving = animator
        animator.duration = 250
        animator.addUpdateListener { sv.scrollTo(0, it.animatedValue as Int) }
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) { moving = null; done() }
        })
        animator.start()
    }

    private fun LinearLayout.fold(key: String, label: String, body: View) {
        val arrow = LineIcon(context, "right")
        val header = row().apply {
            addView(setting(label), flex())
            addView(arrow, fixed(22, 22))
        }
        fun show(on: Boolean) {
            body.visibility = if (on) View.VISIBLE else View.GONE
            header.isSelected = on
        }
        show(key in opened)
        arrow.rotation = if (header.isSelected) 90f else 0f
        header.setOnClickListener {
            val sv = scroller ?: return@setOnClickListener
            moving?.end()
            val back = opened.remove(key)
            arrow.animate().rotation(if (back == null) 90f else 0f).setDuration(120).start()
            if (back != null) {
                scrollToY(back) { show(false) }
            } else {
                opened[key] = sv.scrollY
                show(true)
                sv.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
                    override fun onPreDraw(): Boolean {
                        sv.viewTreeObserver.removeOnPreDrawListener(this)
                        if (!header.isAttachedToWindow || key !in opened) return true
                        fun rect(v: View) = Rect().also { v.getDrawingRect(it); sv.offsetDescendantRectToMyCoords(v, it) }
                        if (rect(body).bottom > sv.scrollY + sv.height || rect(header).top < sv.scrollY) {
                            moving?.end()
                            scrollToY((rect(header).top - dp(8)).coerceAtLeast(0))
                        }
                        return true
                    }
                })
            }
        }
        addView(header); addView(body)
    }

    private fun audioSettings() = column().apply {
        addView(switchRow(t("ลดเสียงรบกวน", "Noise reduction"), store.cleanVoice) {
            store.cleanVoice = it; MicService.restartRecorder = true
        })
        describe(t("ตัดเสียงรบกวนและเสียงสะท้อน", "Reduces noise and echo"))
        addView(divider(14))
        val calls = switchRow(t("ส่งเสียงระหว่างการโทร", "Send audio during calls"), CallMic.on(context)) { on ->
            if (on) { store.inCall = true; callGuide() }
            else { CallMic.turnOff(this@MainActivity); h.postDelayed({ tickCall() }, 700) }
            tickCall()
        }
        callToggle = calls.getChildAt(1) as ToggleView
        addView(calls)
        describe(t("ขณะเปิดอยู่ แอปธนาคารอาจเปิดไม่ได้", "Bank apps may not open while this is on"))
        if (Build.VERSION.SDK_INT >= 33 || tileForTest) {
            addView(divider(14))
            quick = column().apply {
                addView(row().apply {
                    addView(setting(t("ปุ่มลัดบนแถบด้านบน", "Quick Settings button")), flex())
                    tileButton = line("", 14, Ui.pickInk, 600).apply {
                        gravity = Gravity.CENTER
                        background = rounded(Ui.pick, 24)
                        setOnClickListener { addTile() }
                    }
                    addView(tileButton, fixed(88, 48).apply { leftMargin = dp(6) })
                })
                describe(t("ปัดจอลงแล้วแตะ เพื่อเปิดหรือปิดได้ทันที", "Swipe down and tap to turn it on or off"))
            }
            addView(quick)
        }
        addView(divider(14))
        val gain = line("", 14, Ui.ink, 500).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        val slider = SeekBar(context).apply {
            max = 250; progress = store.gainPct - 50
            progressTintList = ColorStateList.valueOf(Ui.accent); thumbTintList = progressTintList
            progressBackgroundTintList = ColorStateList.valueOf(Ui.line)
            contentDescription = t("ความดังของไมโครโฟน", "Microphone volume")
        }
        val reset = LineIcon(context, "reset", Ui.pick).apply {
            contentDescription = t("คืนค่าความดังเป็น 100%", "Reset volume to 100%")
            setOnClickListener { slider.progress = 50 }
        }
        fun volume(value: Int) {
            gain.text = "$value%"
            reset.isEnabled = value != 100
            reset.alpha = if (reset.isEnabled) 1f else .35f
        }
        volume(store.gainPct)
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { store.gainPct = p + 50; volume(p + 50) }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        addView(row(14, 1).apply {
            addView(setting(slider.contentDescription.toString()), flex())
            addView(gain, fixed(62, 48))
            addView(reset, fixed(48, 48))
        })
        addView(slider, lp().apply { height = dp(48) })
    }

    private fun actionRow(label: String, value: Say? = null, share: Float = .5f, click: () -> Unit) = row().apply {
        addView(setting(label), flex())
        if (value != null) {
            value.gravity = Gravity.END or Gravity.CENTER_VERTICAL
            addView(value, flex(share))
        }
        addView(LineIcon(context, "right"), fixed(22, 22))
        setOnClickListener { click() }
    }

    private fun helpSettings() = column().apply {
        fold("usb", t("เชื่อมต่อผ่านสาย USB", "Connect via USB"), tv(t("1. เชื่อมต่อโทรศัพท์กับคอมพิวเตอร์ด้วยสาย USB\n2. เปิดการตั้งค่าโทรศัพท์ เลือกการเชื่อมต่อ จากนั้นเลือกฮอตสปอตและการแชร์อินเทอร์เน็ต แล้วเปิด USB tethering\n3. แตะปุ่มไมโครโฟน วิธีนี้ไม่ต้องใช้ Wi-Fi หรืออินเทอร์เน็ต",
            "1. Connect your phone to the computer with a USB cable.\n2. In Settings, open Connections, then Mobile Hotspot and Tethering. Turn on USB tethering.\n3. Tap the microphone. No Wi-Fi or internet connection is required."), 13f, Ui.sub).apply {
            setPadding(dp(14), 0, dp(14), dp(12))
        })
        addView(divider(14))
        addView(actionRow(t("ดาวน์โหลด PhoneMic สำหรับ Windows", "Download PhoneMic for Windows")) { openPage() })
        addView(divider(14))
        autoUpdT = line("", 13, Ui.pick, 500)
        addView(actionRow(t("อัปเดตอัตโนมัติ", "Automatic updates"), autoUpdT) {
            if (!Updater.canInstall(this@MainActivity)) askInstallPerm()
            else say(t("PhoneMic จะอัปเดตอัตโนมัติเมื่อไม่ได้ใช้งานไมโครโฟน", "PhoneMic installs updates automatically when the microphone is idle."))
        })
    }

    private fun settings() = card().apply {
        addView(switchRow(t("โหมดมืด", "Dark mode"), Ui.dark) {
            store.theme = if (it) "dark" else "light"; rebuild()
        })
        addView(divider(14))
        addView(row().apply {
            val name = setting(t("ภาษา", "Language"))
            addView(name, flex())
            addView(LangPill(context, name) { store.lang = it; rebuild() })
        })
        addView(divider(14))
        fold("audio", t("เสียงและการโทร", "Audio and calls"), audioSettings())
        addView(divider(14))
        fold("help", t("ความช่วยเหลือ", "Help"), helpSettings())
        addView(divider(14))
        updCheckT = line("", 13, Ui.pick, 500)
        addView(actionRow(t("ตรวจสอบการอัปเดต", "Check for updates"), updCheckT, .84f) { updateNow() })
        tickCall()
    }

    private fun build() {
        closePopups()
        moving?.end()
        L.load(this); Ui.apply(this); builtWith = look()
        window.statusBarColor = Ui.bg; window.navigationBarColor = Ui.bg
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (Ui.dark) 0 else (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or (if (Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0))
        val root = column().apply { setPadding(dp(12), dp(4), dp(12), dp(12)); setBackgroundColor(Ui.bg) }
        root.addView(row(4, 4).apply {
            addView(ImageView(context).apply { setImageResource(R.drawable.logo) }, fixed(30, 30))
            addView(line("PhoneMic", 20, Ui.ink, 600).apply { setPadding(dp(8), 0, 0, 0) }, fixed(110, 48))
            addView(line("v" + Proto.VERSION, 13, Ui.sub), fixed(48, 48))
            updT = line("", 13, Ui.pick, 600).apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                setOnClickListener { updateNow() }
            }
            addView(updT, flex())
        })
        root.addView(hero())
        root.addView(row(6, 0).apply {
            addView(line(t("คอมพิวเตอร์ของคุณ", "Your computers"), 14, Ui.sub, 600), flex())
            addView(line(t("+ เพิ่ม", "+ Add"), 15, Ui.pick, 600).apply {
                gravity = Gravity.CENTER
                setOnClickListener { addPcDialog() }
            }, fixed(86, 48))
        })
        pcBox = card(); root.addView(pcBox)
        root.addView(line(t("การตั้งค่า", "Settings"), 14, Ui.sub, 600).apply {
            setPadding(dp(6), 0, 0, 0)
        }, lp().apply { height = dp(40) })
        root.addView(settings())
        // v2.3: ใช้กรอบเลื่อนเดิม เปลี่ยนแค่ข้างใน + เลื่อนกลับก่อนวาดภาพแรก → ไม่กระพริบ ไม่เห็นหน้าจอว่าง/ด้านบนแวบ
        val keepY = scroller?.scrollY ?: 0
        val sv = scroller ?: ScrollView(this).also { v ->
            scroller = v; setContentView(v)
            v.viewTreeObserver.addOnDrawListener { if (logDraws) drawLog.add(v.scrollY) }
        }
        sv.setBackgroundColor(Ui.bg); sv.isFillViewport = true
        sv.removeAllViews(); sv.addView(root)
        if (keepY > 0) sv.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                sv.viewTreeObserver.removeOnPreDrawListener(this)
                sv.scrollTo(0, keepY)
                return sv.scrollY == keepY // ยังไม่ถึงที่ = ข้ามภาพนี้ไป วาดใหม่ตอนอยู่ที่เดิมแล้ว
            }
        })
        pcsShown = ""
    }
    private fun rebuild() { build(); tick(false) }
    /** v2.3: เปลี่ยนข้อความเฉพาะตอนต่างจริง (เดิมตั้งทุก 0.06 วิ → จัดหน้าใหม่ตลอด จอสั่น/กระตุก) */
    private fun put(v: TextView, s: String) { if (v.text.toString() != s) v.text = s }
    private fun openPage() { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://arak99.github.io/kumremote/mic/"))) } catch (_: Exception) {} }

    override fun onResume() {
        super.onResume(); visible = true; current = this
        if (look() != builtWith) build()   // เปลี่ยนโหมดมืดของมือถือ/ภาษา ระหว่างที่แอปอยู่เบื้องหลัง
        // v2.8: กลับมาจากหน้า "อนุญาตให้ติดตั้งแอป" → ได้สิทธิ์แล้ว อัปเดตต่อเลย
        if (askedInstallPerm) {
            askedInstallPerm = false
            if (Updater.canInstall(this) && installOnReturn) checkUpdate(true)
            installOnReturn = false
        }
        tick(); nearLoop(); checkUpdate()
    }
    override fun onPause() { super.onPause(); visible = false }

    private val refresh = Runnable { tick() }
    private fun tick(loop: Boolean = true) {
        if (!visible) return
        val pc = store.selectedPc()
        val running = MicState.running
        val muted = running && MicState.muted
        val paused = running && MicState.paused
        val connected = running && MicState.connected
        val live = connected && !muted && !paused
        val error = if (running) null else MicState.stopReason
        val tone = when {
            live -> Ui.live
            running || error != null -> Ui.pause
            else -> Ui.idle
        }
        if (tone != lastTone) {
            lastTone = tone
            dot.background = rounded(tone, 5)
            statusT.setTextColor(if (tone == Ui.idle) Color.WHITE else tone)
        }
        put(statusT, when {
            muted -> t("ปิดเสียง", "Muted")
            paused -> t("พักส่งเสียง", "Paused")
            live && MicState.inCall -> t("ระหว่างสาย", "In a call")
            live -> t("กำลังส่งเสียง", "Sending")
            running && MicState.waiting -> t("กำลังรอ", "Waiting")
            running -> t("กำลังเชื่อมต่อ", "Connecting")
            error != null -> t("เกิดข้อผิดพลาด", "Error")
            else -> t("พร้อมใช้งาน", "Ready")
        })
        val via = L.current(MicState.via)
        put(chip, when {
            pc == null -> t("ยังไม่ได้เลือก", "No computer")
            connected && via.isNotBlank() -> "${pc.name} · $via"
            else -> pc.name
        })
        val message = when {
            error != null -> error
            paused -> MicState.pauseWhy.ifEmpty { t("แอปอื่นกำลังใช้ไมโครโฟน", "Another app is using the microphone.") }
            running && !connected -> MicState.detail.ifBlank { MicState.status }
            connected && MicService.lite -> MicState.detail
            else -> ""
        }
        put(detailT, L.current(message).replace('\n', ' '))
        detailT.visibility = if (message.isEmpty()) View.INVISIBLE else View.VISIBLE
        meter.visibility = if (message.isEmpty()) View.VISIBLE else View.INVISIBLE
        meter.color = if (muted) Ui.pause else if (live) Ui.live else Ui.idle
        meter.active = live
        meter.push(if (live) MicState.level else 0f)
        val heard = message.isEmpty() && live && MicState.level > .12f
        if (heard != loud) {
            loud = heard
            (strip.background as GradientDrawable).setStroke(dp(1), if (heard) Ui.live else 0xff164c53.toInt())
        }
        micBtn.render(running, muted)
        muteBtn.render(running, muted)
        tickUpdate()
        if (!loop || System.currentTimeMillis() % 1000 < 70) tickCall()
        val known = store.pcs.map { it.pc }.toSet()
        val key = store.pcs.joinToString { it.pc + it.name } + "|" + store.selected + "|" + near.filter { it.pc !in known }.joinToString { it.pc + it.name }
        if (key != pcsShown) { pcsShown = key; fillPcs() }
        if (loop) { h.removeCallbacks(refresh); h.postDelayed(refresh, 60) }
    }

    private fun selectPc(p: PcInfo) {
        if (MicState.running) say(t("หยุดส่งเสียงก่อนเลือกคอมพิวเตอร์เครื่องอื่น", "Stop sending audio before selecting another computer."))
        else { store.selected = p.pc; MicState.stopReason = null }
    }
    private fun fillPcs() {
        pcBox.removeAllViews()
        val pcs = store.pcs
        val sel = store.selectedPc()?.pc
        for (p in pcs) {
            val selected = p.pc == sel
            if (pcBox.childCount > 0) pcBox.addView(divider(14))
            pcBox.addView(row(14, 2).apply {
                setOnClickListener { if (!selected) selectPc(p) }
                addView(View(context).apply {
                    background = rounded(if (selected) Ui.pick else Color.TRANSPARENT, 5, Ui.pick)
                }, fixed(10, 10).apply { rightMargin = dp(10) })
                addView(line(p.name, 16, Ui.ink, 500), flex())
                addView(line(if (selected) t("เลือกแล้ว", "Selected") else t("แตะเพื่อเลือก", "Tap to select"), 13,
                    if (selected) Ui.pick else Ui.sub).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }, fixed(94, 48))
                addView(line("⋯", 20, Ui.sub).apply {
                    gravity = Gravity.CENTER
                    contentDescription = t("ตัวเลือกของ ${p.name}", "Options for ${p.name}")
                    setOnClickListener { pcMenu(it, p, selected) }
                }, fixed(48, 48))
            })
        }
        for (f in near.filter { found -> pcs.none { it.pc == found.pc } }) {
            if (pcBox.childCount > 0) pcBox.addView(divider(14))
            pcBox.addView(row().apply {
                addView(line(t("พบคอมพิวเตอร์ใกล้เคียง ", "Found nearby: ") + f.name, 14), flex())
                addView(line(t("เพิ่ม", "Add"), 14, Ui.pick, 600).apply {
                    gravity = Gravity.CENTER; setOnClickListener { pairNear(f) }
                }, fixed(60, 48))
            })
        }
        if (pcBox.childCount == 0) pcBox.addView(row().apply {
            addView(line(t("ยังไม่ได้เพิ่มคอมพิวเตอร์", "No computers added"), 14, Ui.sub), flex())
        })
    }

    private var sheet: Dialog? = null
    private var menu: PopupWindow? = null
    internal fun popupForTest(): View? = menu?.contentView ?: sheet?.window?.decorView
    private fun closePopups() {
        menu?.dismiss(); menu = null
        sheet?.dismiss(); sheet = null
    }
    override fun onDestroy() {
        closePopups()
        moving?.cancel()
        if (current === this) current = null
        super.onDestroy()
    }

    private fun action(text: String, primary: Boolean = false, danger: Boolean = false, click: (View) -> Unit) =
        line(text, 16, when { danger -> Color.WHITE; primary -> Ui.pickInk; else -> Ui.ink }, 600).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), 0, dp(8), 0)
            layoutParams = lp(10).apply { height = dp(48) }
            background = rounded(when { danger -> 0xffdc2626.toInt(); primary -> Ui.pick; else -> Ui.soft }, 12)
            setOnClickListener(click)
        }

    private fun sheet(title: String, message: CharSequence = "", cancel: Boolean = true,
                      content: LinearLayout.(Dialog) -> Unit = {}): Dialog {
        closePopups()
        val d = Dialog(this)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val box = column().apply {
            setPadding(dp(20), dp(18), dp(20), dp(20))
            addView(tv(title, 20f, Ui.ink, 600))
            if (message.isNotEmpty()) addView(tv("", 16f, Ui.sub).apply { text = message; setPadding(0, 0, 0, dp(8)) }, lp(8))
            content(d)
            if (cancel) addView(action(t("ยกเลิก", "Cancel")) { d.dismiss() })
        }
        d.setContentView(ScrollView(this).apply {
            background = rounded(Ui.card, 20)
            clipToOutline = true
            addView(box)
        })
        d.setCanceledOnTouchOutside(true)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setDimAmount(.52f)
            setLayout(minOf(dp(440), resources.displayMetrics.widthPixels - dp(32)), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        d.setOnDismissListener { if (sheet === d) sheet = null }
        if (!isFinishing && !isDestroyed) { sheet = d; d.show() }
        return d
    }

    fun say(msg: CharSequence) {
        if (!isFinishing && !isDestroyed) sheet("PhoneMic", msg, false) { d ->
            addView(action(t("ตกลง", "OK"), primary = true) { d.dismiss() })
        }
    }

    private fun pcMenu(anchor: View, p: PcInfo, selected: Boolean) {
        closePopups()
        val items = column().apply { setPadding(dp(4), dp(4), dp(4), dp(4)) }
        val popup = PopupWindow(items, minOf(dp(300), resources.displayMetrics.widthPixels - dp(32)), -2, true)
        popup.setBackgroundDrawable(rounded(Ui.card, 14, Ui.line))
        popup.isOutsideTouchable = true
        popup.elevation = dpf(10f)
        popup.setOnDismissListener { if (menu === popup) menu = null }
        fun item(label: String, color: Int, click: () -> Unit) = line(label, 16, color, 500).apply {
            mid = true; setPadding(dp(14), 0, dp(14), 0); layoutParams = lp().apply { height = dp(48) }; setOnClickListener { click() }
        }
        if (!selected) items.addView(item(t("ส่งเสียงไปยังคอมพิวเตอร์เครื่องนี้", "Send to this computer"), Ui.ink) {
            popup.dismiss(); selectPc(p)
        })
        items.addView(item(t("ลบ ${p.name} ออกจากรายชื่อ", "Remove ${p.name}"), if (Ui.dark) 0xfff87171.toInt() else 0xffc81e1e.toInt()) {
            popup.dismiss()
            sheet(t("ลบคอมพิวเตอร์", "Remove computer"),
                t("ต้องการลบ “${p.name}” ออกจากรายการหรือไม่ คุณสามารถเพิ่มได้อีกครั้ง", "Remove “${p.name}” from the list? You can add it again later.")) { d ->
                addView(action(t("ลบ", "Remove"), danger = true) {
                    d.dismiss()
                    if (MicState.running && selected) MicService.stop(this@MainActivity)
                    store.remove(p.pc)
                })
            }
        })
        menu = popup
        popup.showAsDropDown(anchor, 0, 0, Gravity.END)
    }

    private fun addPcDialog() {
        sheet(t("เพิ่มคอมพิวเตอร์", "Add computer"),
            t("เปิด PhoneMic บนคอมพิวเตอร์ แล้วเลือกวิธีเชื่อมต่อ", "Open PhoneMic on your computer and choose a connection method.")) { d ->
            addView(action(t("สแกนรหัส QR บนคอมพิวเตอร์", "Scan the QR code"), true) { d.dismiss(); scan() })
            addView(action(t("ป้อนรหัส 6 หลัก", "Enter the 6-digit code")) { d.dismiss(); askCode() })
            val known = store.pcs.map { it.pc }.toSet()
            val fresh = near.filter { it.pc !in known }
            addView(tv(if (fresh.isEmpty()) t("ยังไม่พบคอมพิวเตอร์ที่เชื่อมต่อผ่าน Wi-Fi เดียวกันหรือสาย USB", "No computers found on the same Wi-Fi network or connected via USB.")
                else t("หรือเลือกคอมพิวเตอร์ใกล้เคียง", "Or select a nearby computer"), 16f, Ui.sub), lp(14))
            for (f in fresh) addView(action(f.name) { d.dismiss(); pairNear(f) })
        }
    }

    private fun askCode() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = t("รหัส 6 หลัก", "6-digit code")
            textSize = 16f; gravity = Gravity.CENTER; typeface = Ui.font(context, 500)
            setTextColor(Ui.ink); setHintTextColor(Ui.sub); minHeight = dp(48)
            background = rounded(Ui.soft, 12, Ui.line)
        }
        val d = sheet(t("ป้อนรหัสจากหน้าจอคอมพิวเตอร์", "Enter the code shown on the computer")) { dialog ->
            addView(input, lp(12))
            val feedback = tv("", 16f, Ui.danger).apply { visibility = View.GONE }
            addView(feedback, lp(8))
            addView(action(t("เชื่อมต่อ", "Connect"), true) { button ->
                val code = input.text.toString().filter { it.isDigit() }
                feedback.visibility = View.VISIBLE
                if (code.length != 6) {
                    feedback.text = t("โปรดป้อนตัวเลข 6 หลัก", "Enter 6 digits")
                } else {
                    button.isEnabled = false; input.isEnabled = false
                    feedback.setTextColor(Ui.sub); feedback.text = t("กำลังค้นหา", "Searching")
                    Thread {
                        val (p, err) = Net.lookupCode(code)
                        h.post {
                            if (!dialog.isShowing) return@post
                            if (p != null) { dialog.dismiss(); added(p) }
                            else {
                                button.isEnabled = true; input.isEnabled = true
                                feedback.setTextColor(Ui.danger); feedback.text = err
                            }
                        }
                    }.start()
                }
            })
        }
        input.requestFocus()
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }

    internal fun pairingSheet(name: String) = sheet(t("ขอเชื่อมต่อกับ $name", "Requesting access to $name"),
        t("เลือก “อนุญาต” ในหน้าต่าง PhoneMic บนคอมพิวเตอร์", "Select Allow in PhoneMic on the computer."))

    private fun checkUpdate(manual: Boolean = false) {
        if (!manual && System.currentTimeMillis() - lastUpdCheck < 3600_000) return
        lastUpdCheck = System.currentTimeMillis()
        if (manual) checking = true
        Thread {
            val r = Updater.run(this, now = manual, fromUi = true)
            h.post {
                if (manual) checking = false
                tickUpdate()
                if (manual && visible) when (r) {
                    Updater.Res.NO_NET -> say(t("ตรวจสอบการเชื่อมต่ออินเทอร์เน็ต", "Check your internet connection"))
                    Updater.Res.LATEST -> say(t("ใช้เวอร์ชันล่าสุดแล้ว", "PhoneMic is up to date"))
                    Updater.Res.NEED_PERMISSION -> askInstallPerm(true)
                    Updater.Res.FAILED -> say(Updater.state)
                    else -> Unit
                }
            }
        }.start()
    }
    private var checking = false
    private fun tickUpdate() {
        val nv = Updater.newVer
        val active = Updater.busy || System.currentTimeMillis() - Updater.committedAt < 90_000L
        val state = when {
            active && nv != null && Updater.state.isNotEmpty() -> Updater.state
            checking -> t("กำลังตรวจสอบ", "Checking")
            nv == null -> "v" + Proto.VERSION
            Updater.failed -> t("ลองอีกครั้ง", "Retry")
            else -> t("อัปเดต v$nv", "Update v$nv")
        }
        put(updCheckT, L.current(state))
        put(updT, if (nv == null) "" else L.current(state))
        updT.isEnabled = nv != null && !active
    }
    private fun updateNow() {
        if (checking) return
        if (!Updater.canInstall(this)) askInstallPerm(true) else checkUpdate(true)
    }
    private fun askInstallPerm(install: Boolean = false) {
        installOnReturn = install
        askedInstallPerm = true
        try { startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))) }
        catch (_: Exception) { askedInstallPerm = false; openPage() }
    }
    /** v2.9: พาไปเปิดสวิตช์ "ส่งเสียงตอนคุยสาย" ในการช่วยเหลือพิเศษ */
    internal fun callGuide() {
        sheet(t("ส่งเสียงระหว่างการโทร", "Send audio during calls"),
            t("เปิดสวิตช์ในหน้าถัดไป เลือก “อนุญาต” แล้วกลับมาที่ PhoneMic\n\nแอปการเงินบางแอปอาจไม่ทำงานเมื่อเปิดบริการนี้ โปรดปิดบริการใน PhoneMic หรือแตะปุ่ม PhoneMic ระหว่างสายในแถบด้านบนก่อนใช้แอปการเงิน\n\nPhoneMic ไม่อ่านหน้าจอหรือแตะหน้าจอแทนคุณ",
                          "Turn on the service, select Allow and return to PhoneMic.\n\nSome banking apps may block access while the service is on. Turn it off here or tap PhoneMic calls in Quick Settings before using a banking app.\n\nPhoneMic does not read your screen or tap on your behalf.")) { d ->
            addView(action(t("เปิดการตั้งค่า", "Open settings"), true) {
                d.dismiss()
                try { startActivity(CallMic.settingsIntent(this@MainActivity)) } catch (_: Exception) {}
            })
        }
    }

    private fun tickCall() {
        val on = CallMic.on(this)
        if (callToggle.checked != on) callToggle.checked = on
        if (::quick.isInitialized) {
            val added = store.tileAdded
            quick.alpha = if (on) 1f else .5f
            tileButton.isEnabled = on && !added
            put(tileButton, if (added) t("เพิ่มแล้ว", "Added") else t("เพิ่ม", "Add"))
        }
        put(autoUpdT, if (Updater.canInstall(this)) t("เปิดใช้งาน", "On") else t("ปิดใช้งาน", "Off"))
    }

    private fun nearLoop() {
        if (!visible) return
        Thread { val r = Net.discover(800); near = r; h.postDelayed({ nearLoop() }, 3000) }.start()
    }

    // ---------- ปุ่มหลัก ----------
    private fun onMain() {
        if (MicState.running) { MicService.stop(this); return }
        if (store.selectedPc() == null) { addPcDialog(); return }
        MicState.stopReason = null
        val need = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) need.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = need.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty() && Build.VERSION.SDK_INT >= 23) { pendingStart = true; requestPermissions(missing.toTypedArray(), 7); return }
        MicService.start(this)
    }
    override fun onRequestPermissionsResult(rc: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(rc, perms, res)
        if (rc == 7 && pendingStart) {
            pendingStart = false
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) MicService.start(this)
            else say(t("อนุญาตให้ PhoneMic ใช้ไมโครโฟนเพื่อส่งเสียงไปยังคอมพิวเตอร์", "Allow microphone access to send audio to your computer."))
        }
    }

    // ---------- เพิ่มคอม ----------
    private fun added(p: PcInfo) {
        store.upsert(p); MicState.stopReason = null
        say(t("เพิ่ม ${p.name} แล้ว แตะปุ่มไมโครโฟนเพื่อเริ่มใช้งาน", "Added ${p.name}. Tap the mic to start."))
    }

    private fun scan() {
        val opts = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        try {
            GmsBarcodeScanning.getClient(this, opts).startScan()
                .addOnSuccessListener { code -> onScanned(code.rawValue) }
                .addOnFailureListener { e -> say(t("เปิดเครื่องสแกนไม่ได้ (${e.message}) โปรดป้อนรหัส 6 หลัก", "Scanner unavailable (${e.message}). Enter the 6-digit code instead.")) }
        } catch (e: Exception) {
            say(t("โทรศัพท์ไม่มีเครื่องสแกนของ Google โปรดป้อนรหัส 6 หลัก", "Google scanner is unavailable. Enter the 6-digit code instead."))
        }
    }
    private fun onScanned(c: String?) {
        if (c == null) return
        val p = Proto.parseQr(c)
        if (p == null) say(t("รหัส QR นี้ใช้กับ PhoneMic ไม่ได้", "This QR code is not valid for PhoneMic.")) else added(p)
    }

    private fun pairNear(f: Net.Found) {
        val d = pairingSheet(f.name)
        Thread {
            var msg: String? = null; var p: PcInfo? = null
            try {
                val l = TcpLink(this, f.ip, f.port, 2000)
                val r = Handshake.run(l, store, null, true); l.close()
                if (r.ok && r.welcome != null) p = r.welcome.also { if (it.ips.isEmpty()) it.ips = listOf(f.ip) } else msg = r.msg ?: t("เชื่อมต่อไม่ได้", "Couldn't connect")
            } catch (e: Exception) { msg = t("เชื่อมต่อกับ ${f.name} ไม่ได้", "Couldn't connect to ${f.name}") }
            h.post { if (!d.isShowing) return@post; d.dismiss(); if (p != null) added(p) else say(msg ?: "") }
        }.start()
    }
}
