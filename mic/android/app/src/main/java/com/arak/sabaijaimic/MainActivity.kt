// PhoneMic — หน้าจอแอป (v2.0: หน้าตาใหม่แบบกะทัดรัด, สว่าง/มืด, ไทย/English)
package com.arak.sabaijaimic

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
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
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import org.json.JSONObject

class MainActivity : Activity() {
    companion object {
        /** ใช้ในชุดทดสอบเท่านั้น: หน้าจอที่เปิดอยู่ */
        @Volatile var current: MainActivity? = null
    }
    fun isVisibleNow() = visible
    /** ชุดทดสอบ: ข้อความยาวบนการ์ดต้องไม่โดนตัด ("…") */
    fun cutTextsForTest(st: String, det: String): String {
        statusT.text = st; detailT.text = det
        statusT.measure(View.MeasureSpec.makeMeasureSpec(statusT.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(statusT.height, View.MeasureSpec.EXACTLY))
        detailT.measure(View.MeasureSpec.makeMeasureSpec(detailT.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(detailT.height, View.MeasureSpec.EXACTLY))
        val a = statusT.layout?.getEllipsisCount(0) ?: -1
        val b = (0 until (detailT.layout?.lineCount ?: 0)).sumOf { detailT.layout.getEllipsisCount(it) }
        val shown = (detailT.layout?.let { l -> (0 until l.lineCount).sumOf { l.getLineEnd(it) - l.getLineStart(it) } } ?: 0)
        // แถบอัปเดต (ข้อความตอนกำลังโหลด/ติดตั้ง) ต้องเห็นครบ
        updBox.visibility = View.VISIBLE; updT.text = L.t("กำลังติดตั้ง", "Installing")
        updT.measure(View.MeasureSpec.makeMeasureSpec(updT.width.coerceAtLeast(dp(200)), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val u = updT.layout?.let { l -> (0 until l.lineCount).sumOf { l.getEllipsisCount(it) } } ?: -1
        return "updCut=$u statusCut=$a detailCut=$b detailShown=$shown/${det.length} statusSp=${statusT.textSize / resources.displayMetrics.scaledDensity}"
    }
    /** ย่อตัวหนังสือให้พอดีกรอบ (Android 8+) แทนตัดเป็น "…" */
    private fun fit(v: TextView, minSp: Int, maxSp: Int, lines: Int) {
        v.maxLines = lines
        if (Build.VERSION.SDK_INT >= 26) {
            val sizes = (minSp..maxSp).filter { it <= 13 || it == 14 || it == 16 || it == 20 }
            v.setAutoSizeTextTypeUniformWithPresetSizes(sizes.toIntArray(), TypedValue.COMPLEX_UNIT_SP)
        }
    }
    /** v2.12: ข้อความถึงผู้ใช้ไม่โดนตัด — Android 12+ ตัด Toast เหลือ 2 บรรทัด "…" (Arak: ประโยคขาด อ่านไม่รู้เรื่อง)
     *  สั้น = Toast · ยาว = กล่องข้อความอ่านได้ครบ กด "เข้าใจแล้ว" */
    fun say(msg: CharSequence) {
        if (msg.length <= 32) { Toast.makeText(this, msg, Toast.LENGTH_LONG).show(); return }
        if (isFinishing) return
        try { AlertDialog.Builder(this).setMessage(msg).setPositiveButton(t("ตกลง", "OK"), null).show() } catch (_: Exception) { Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }
    }
    /** ใช้ในชุดทดสอบ: ตำแหน่งเลื่อน และสั่งเปลี่ยนภาษาแบบเดียวกับกดปุ่ม */
    fun scrollYForTest() = scroller?.scrollY ?: -1
    fun setLangForTest(l: String) { store.lang = l; rebuild() }
    /** ใช้ในชุดทดสอบ: ตำแหน่งและขนาดของทุกชิ้นใต้การ์ดสถานะ (เปลี่ยนภาษาแล้วต้องเท่าเดิม) */
    fun boxesForTest(): List<String> {
        val out = mutableListOf<String>(); val xy = IntArray(2)
        fun walk(v: View) {
            if (v.visibility != View.VISIBLE) return
            v.getLocationOnScreen(xy); out.add("${v.javaClass.simpleName} ${xy[0]},${xy[1]} ${v.width}x${v.height}")
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        val root = scroller?.getChildAt(0) as? ViewGroup ?: return out
        val from = (0 until root.childCount).first { root.getChildAt(it) === pcBox }
        for (i in from - 1 until root.childCount) walk(root.getChildAt(i))
        return out
    }
    fun setThemeForTest(t: String) { store.theme = t; rebuild() }
    /** ใช้ในชุดทดสอบ: ตำแหน่งเลื่อนของทุกภาพที่วาดขึ้นจอ (ตรวจว่าไม่มีภาพไหนเด้งไปบนสุด) */
    @Volatile var logDraws = false
    val drawLog: MutableList<Int> = java.util.Collections.synchronizedList(mutableListOf())
    private lateinit var store: Store
    private val h = Handler(Looper.getMainLooper())
    private lateinit var micBtn: MicButton; private lateinit var meter: MeterView
    private lateinit var toT: TextView; private lateinit var viaT: TextView
    private lateinit var statusT: TextView; private lateinit var detailT: TextView
    private lateinit var muteBtn: TextView
    private lateinit var pcBox: LinearLayout
    private lateinit var updBox: LinearLayout; private lateinit var updT: TextView; private lateinit var updBtnT: TextView
    private var askedInstallPerm = false
    private var installOnReturn = false
    private lateinit var callSubT: TextView; private var autoUpdT: TextView? = null; private var callToggle: ToggleView? = null
    private fun addTile() {
        if (Build.VERSION.SDK_INT < 33) return
        try {
            val sbm = getSystemService(android.app.StatusBarManager::class.java)
            sbm.requestAddTileService(android.content.ComponentName(this, CallTile::class.java), t("PhoneMic ระหว่างสาย", "PhoneMic calls"),
                android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_stat_mic), mainExecutor) { r ->
                say(if (r == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED || r == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED)
                    t("เพิ่มปุ่มในแผงการตั้งค่าด่วนแล้ว", "PhoneMic is in Quick Settings.")
                    else t("หากต้องการเพิ่มปุ่ม ให้ปัดลง แตะ ✎ แล้วลากปุ่ม PhoneMic ระหว่างสายไปยังแผงการตั้งค่าด่วน", "To add PhoneMic, swipe down, tap Edit and drag PhoneMic calls into Quick Settings."))
            }
        } catch (_: Exception) { say(t("ปัดลง แตะ ✎ แล้วลากปุ่ม PhoneMic ระหว่างสายไปยังแผงการตั้งค่าด่วน", "Swipe down, tap Edit and drag PhoneMic calls into Quick Settings.")) }
    }
    private lateinit var usbHelp: TextView; private lateinit var updCheckT: TextView
    @Volatile private var visible = false; private var pendingStart = false; private var lastUpdCheck = 0L
    @Volatile private var near: List<Net.Found> = emptyList()
    private var pcsShown = ""
    private var builtWith = ""
    private var scroller: ScrollView? = null
    private var usbOpen = false

    private val t = L::t
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun dpf(v: Float) = v * resources.displayMetrics.density
    private fun rounded(color: Int, r: Int, stroke: Int = 0) = GradientDrawable().apply { cornerRadius = dpf(r.toFloat()); setColor(color); if (stroke != 0) setStroke(dp(1), stroke) }
    private fun look() = "${Ui.isDark(this)}|${store.lang}"

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = Store(this)
        askedInstallPerm = b?.getBoolean("askedInstallPerm") == true
        installOnReturn = b?.getBoolean("installOnReturn") == true
        build()
        Updater.schedule(this)
        handleIntent(intent)
    }
    override fun onSaveInstanceState(outState: Bundle) {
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
    private fun section(s: String) = tv(s, 13f, Ui.sub, 600).apply { setPadding(dp(8), dp(16), 0, dp(6)) }
    /** แถวในการ์ด สูง 52dp ขึ้นไป (กดด้วยนิ้วง่าย) */
    private fun row(padL: Int = 14, padR: Int = 14) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(52); setPadding(dp(padL), 0, dp(padR), 0)
    }
    private fun flex() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    private fun link(s: String, click: () -> Unit) = tv(s, 13f, Ui.accent, 500).apply { setPadding(dp(4), dp(10), dp(4), dp(10)); setOnClickListener { click() } }
    private fun build() {
        L.load(this); Ui.apply(this); builtWith = look()
        window.statusBarColor = Ui.bg; window.navigationBarColor = Ui.bg
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (Ui.dark) 0 else (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or (if (Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0))
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(10), dp(12), dp(28)); setBackgroundColor(Ui.bg) }

        // หัว: โลโก้ + ชื่อ + เลขรุ่น + ปุ่มสลับสว่าง/มืด
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), 0, 0, dp(8))
            addView(ImageView(this@MainActivity).apply { setImageResource(R.drawable.logo); layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)) })
            addView(tv("PhoneMic", 20f, Ui.ink, 600).apply { mid = true; setPadding(dp(10), 0, dp(6), 0) })
            addView(tv("v" + Proto.VERSION, 13f, Ui.sub).apply { mid = true }, flex())
            addView(ThemeIcon(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)); isClickable = true
                contentDescription = t(if (Ui.dark) "เปลี่ยนเป็นโหมดสว่าง" else "เปลี่ยนเป็นโหมดมืด", if (Ui.dark) "Switch to light mode" else "Switch to dark mode")
                background = rounded(Color.TRANSPARENT, 12)
                setOnClickListener { store.theme = if (Ui.dark) "light" else "dark"; rebuild() }
            })
        })

        // แถบเวอร์ชันใหม่
        updBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; visibility = View.GONE
            setPadding(dp(14), dp(6), dp(6), dp(6)); background = rounded(Ui.accentSoft, 14); layoutParams = lp().apply { bottomMargin = dp(10) }
            setOnClickListener { updateNow() }
        }
        updT = tv("", 14f, Ui.ink, 500); updBox.addView(updT, flex())
        updBtnT = tv(t("อัปเดต", "Update now"), 14f, Ui.accent, 600).apply { setPadding(dp(12), dp(10), dp(12), dp(10)); gravity = Gravity.CENTER; mid = true }
        updBox.addView(updBtnT)
        root.addView(updBox)

        // การ์ดสถานะสีเขียวเข้ม + ปุ่มไมค์
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(14), dp(16), dp(14)); background = rounded(Ui.hero, 20); layoutParams = lp().apply { height = dp(404) }
        }
        hero.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            toT = tv("", 13f, Ui.withAlpha(Color.WHITE, 200)).apply { maxLines = 2 }; addView(toT, flex())
            viaT = tv("", 13f, Ui.withAlpha(Color.WHITE, 220)).apply { setPadding(dp(9), dp(2), dp(9), dp(2)); background = rounded(Ui.withAlpha(Color.WHITE, 26), 99) }
            addView(viaT)
        }, lp().apply { height = dp(50) })
        micBtn = MicButton(this).apply { layoutParams = LinearLayout.LayoutParams(dp(124), dp(124)).apply { topMargin = dp(2) }; setOnClickListener { onMain() }; isClickable = true }
        hero.addView(micBtn)
        // v2.12: ข้อความยาว → ตัวหนังสือเล็กลงให้พอดี (ไม่ตัดเป็น "…") · ขนาดการ์ดคงที่เหมือนเดิม
        statusT = tv("", 20f, Color.WHITE, 600).apply { gravity = Gravity.CENTER; maxLines = 1; fit(this, 12, 20, 1) }
        detailT = tv("", 13f, Ui.withAlpha(Color.WHITE, 190)).apply { gravity = Gravity.CENTER; setPadding(dp(8), dp(2), dp(8), 0); minLines = 2; maxLines = 2; fit(this, 9, 13, 2) }
        hero.addView(statusT, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36))); hero.addView(detailT, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(54)))
        meter = MeterView(this).apply { layoutParams = LinearLayout.LayoutParams(dp(232), dp(34)).apply { topMargin = dp(6) } }
        hero.addView(meter)
        muteBtn = tv("", 14f, Color.WHITE, 500).apply { mid = true
            gravity = Gravity.CENTER; minHeight = dp(52); background = rounded(Ui.withAlpha(Color.WHITE, 22), 12, Ui.withAlpha(Color.WHITE, 46))
            layoutParams = lp(10); setOnClickListener { MicService.toggleMute(this@MainActivity); h.postDelayed({ tick(false) }, 30) }
        }
        hero.addView(muteBtn)
        root.addView(hero)

        // คอมของคุณ
        root.addView(section(t("คอมพิวเตอร์ของคุณ", "Your computers")))
        pcBox = card(); root.addView(pcBox)

        // ตั้งค่า
        root.addView(section(t("การตั้งค่า", "Settings")))
        val set = card()
        set.addView(row().apply {
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(8))
                addView(tv(t("ลดเสียงรบกวนและเสียงสะท้อน", "Noise and echo reduction"), 16f).apply { maxLines = 2 })
                addView(tv(t("เหมาะสำหรับการสนทนาและการสั่งงานด้วยเสียง", "Recommended for calls and dictation"), 13f, Ui.sub))
            }, flex())
            addView(ToggleView(this@MainActivity).apply {
                desc = t("ลดเสียงรบกวน", "Noise reduction"); checked = store.cleanVoice
                layoutParams = LinearLayout.LayoutParams(dp(56), dp(44)); onChange = { c -> store.cleanVoice = c; MicService.restartRecorder = true }
            })
        })
        set.addView(divider(14))
        // v2.9: ส่งเสียงต่อตอนคุยโทรศัพท์ (เปิดลำโพงคุย แล้วอัดเสียงในคอม)
        callSubT = tv("", 13f, Ui.sub)
        set.addView(row().apply {
            setOnClickListener { if (!CallMic.on(this@MainActivity)) callGuide() }
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(8))
                addView(tv(t("ส่งเสียงระหว่างการโทร", "Send audio during calls"), 16f).apply { maxLines = 2 })
                addView(callSubT)
            }, flex())
            addView(ToggleView(this@MainActivity).apply {
                desc = t("ส่งเสียงระหว่างการโทร", "Send audio during calls"); checked = CallMic.on(this@MainActivity)
                layoutParams = LinearLayout.LayoutParams(dp(56), dp(44))
                callToggle = this
                // v2.10: ปิด = ปิดสวิตช์ช่วยเหลือพิเศษจริงทันที (แอปการเงินเปิดได้) · เปิด = พาไปหน้าสวิตช์
                onChange = { c -> if (c) { store.inCall = true; callGuide() } else { CallMic.turnOff(this@MainActivity); h.postDelayed({ tickCall() }, 700) }; tickCall() }
            })
        })
        // v2.10: เพิ่มปุ่ม "PhoneMic คุยสาย" ในแผงด่วน (รูดจอลง) — เปิด/ปิดได้ทันทีไม่ต้องเข้าเมนู
        if (Build.VERSION.SDK_INT >= 33) set.addView(row().apply {
            setOnClickListener { addTile() }
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(0, dp(4), 0, dp(8))
                addView(tv(t("เพิ่มปุ่มในแผงการตั้งค่าด่วน", "Add a Quick Settings button"), 13f, Ui.accent, 600))
                addView(tv(t("ปัดลงแล้วแตะ PhoneMic ระหว่างสายเพื่อปิดก่อนใช้แอปการเงิน", "Swipe down and tap PhoneMic calls to turn it off before using banking apps."), 13f, Ui.sub))
            }, flex())
        })
        tickCall()
        set.addView(divider(14))
        val gainT = tv("${store.gainPct}%", 13f, Ui.ink, 500).apply { gravity = Gravity.END; minWidth = dp(44); mid = true }
        set.addView(row().apply {
            addView(tv(t("ระดับเสียง", "Volume"), 16f).apply { mid = true })
            addView(SeekBar(this@MainActivity).apply {
                max = 250; progress = store.gainPct - 50
                progressTintList = ColorStateList.valueOf(Ui.accent); thumbTintList = ColorStateList.valueOf(Ui.accent)
                progressBackgroundTintList = ColorStateList.valueOf(Ui.line)
                contentDescription = t("ระดับเสียงไมโครโฟน", "Mic volume")
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { store.gainPct = p + 50; gainT.text = "${p + 50}%" }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }, flex())
            addView(gainT)
        })
        set.addView(divider(14))
        // v2.21: แบบเดียวกับ FreeTurn — โหมดมืดเป็นสวิตช์ (ยังไม่เคยกด = ตามโทรศัพท์) · ภาษาเป็นสองช่องเท่ากัน
        set.addView(row().apply {
            val sw = ToggleView(this@MainActivity).apply {
                desc = t("โหมดมืด", "Dark mode"); checked = Ui.dark
                layoutParams = LinearLayout.LayoutParams(dp(56), dp(44)); onChange = { c -> store.theme = if (c) "dark" else "light"; rebuild() }
            }
            setOnClickListener { sw.performClick() }
            addView(tv(t("โหมดมืด", "Dark mode"), 16f).apply { maxLines = 2; mid = true }, flex()); addView(sw)
        })
        set.addView(divider(14))
        set.addView(row().apply {
            val name = tv(t("ภาษา", "Language"), 16f).apply { maxLines = 1; mid = true }
            addView(name, flex()); addView(LangPill(this@MainActivity, name) { store.lang = it; rebuild() })
        })
        root.addView(set)

        // ช่วยเหลือ (v2.2: เป็นแถวในการ์ด แทนลิงก์เรียงแถวเดียวที่ชนกันตอนภาษาอังกฤษ/ตัวหนังสือใหญ่)
        root.addView(section(t("ความช่วยเหลือ", "Help")))
        val help = card()
        fun helpRow(label: String, trail: String, click: () -> Unit) = row().apply {
            setOnClickListener { click() }
            addView(tv(label, 16f).apply { maxLines = 2; mid = true }, flex())
            addView(tv(trail, 13f, Ui.accent, 500).apply { setPadding(dp(10), 0, 0, 0); gravity = Gravity.END; mid = true })
        }
        val usbRow = helpRow(t("เชื่อมต่อผ่านสาย USB", "Connect via USB"), if (usbOpen) "▴" else "▾") {}
        help.addView(usbRow)
        usbHelp = tv(t("1. เชื่อมต่อโทรศัพท์กับคอมพิวเตอร์ด้วยสาย USB\n2. เปิดการตั้งค่าโทรศัพท์ เลือกการเชื่อมต่อ จากนั้นเลือกฮอตสปอตและการแชร์อินเทอร์เน็ต แล้วเปิด USB tethering\n3. แตะปุ่มไมโครโฟน วิธีนี้ไม่ต้องใช้ Wi-Fi หรืออินเทอร์เน็ต",
            "1. Connect your phone to the computer with a USB cable.\n2. In Settings, open Connections, then Mobile Hotspot and Tethering. Turn on USB tethering.\n3. Tap the microphone. No Wi-Fi or internet connection is required."), 13f, Ui.sub).apply {
            visibility = if (usbOpen) View.VISIBLE else View.GONE; setPadding(dp(14), 0, dp(14), dp(12))
        }
        help.addView(usbHelp)
        usbRow.setOnClickListener {
            usbOpen = !usbOpen; usbHelp.visibility = if (usbOpen) View.VISIBLE else View.GONE
            ((usbRow.getChildAt(1)) as TextView).text = if (usbOpen) "▴" else "▾"
        }
        help.addView(divider(14))
        help.addView(helpRow(t("ดาวน์โหลด PhoneMic สำหรับ Windows", "Download PhoneMic for Windows"), "›") { openPage() })
        help.addView(divider(14))
        // v2.9: อัปเดตอัตโนมัติเปิดอยู่ไหม (ต้องอนุญาต "ติดตั้งแอปจากแหล่งนี้" ครั้งเดียว)
        val auto = helpRow(t("อัปเดตอัตโนมัติ", "Automatic updates"), "") { if (!Updater.canInstall(this)) askInstallPerm() else say(t("PhoneMic จะอัปเดตอัตโนมัติเมื่อไม่ได้ใช้งานไมโครโฟน", "PhoneMic installs updates automatically when the microphone is idle.")) }
        autoUpdT = auto.getChildAt(1) as TextView
        help.addView(auto)
        help.addView(divider(14))
        val upd = helpRow(t("ตรวจสอบการอัปเดต", "Check for updates"), "v${Proto.VERSION}  ›") { updateNow() }
        updCheckT = upd.getChildAt(0) as TextView
        help.addView(upd)
        root.addView(help)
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

    private fun tick(loop: Boolean = true) {
        if (!visible) return
        val pc = store.selectedPc()
        val st: String; val det: String
        var title = Color.WHITE; var fill: Int; var icon: Int
        when {
            MicState.running && MicState.paused -> { st = t("พักการส่งเสียง", "Paused"); det = t("${MicState.pauseWhy.ifEmpty { "แอปอื่นกำลังใช้ไมโครโฟน" }} PhoneMic จะส่งเสียงอีกครั้งโดยอัตโนมัติ", "${MicState.pauseWhy.ifEmpty { "Another app is using the mic" }}. PhoneMic will resume automatically."); fill = Ui.pause; icon = Ui.pauseInk; title = Ui.pauseTitle }
            MicState.running && MicState.muted -> { st = t("ปิดเสียงอยู่", "Muted"); det = t("PhoneMic หยุดส่งเสียง แตะ “เปิดเสียง” เพื่อส่งเสียงอีกครั้ง", "Audio is muted. Tap Unmute to resume."); fill = Ui.pause; icon = Ui.pauseInk; title = Ui.pauseTitle }
            MicState.running && MicState.connected && MicState.inCall -> { st = t("กำลังส่งเสียงระหว่างสาย", "Sending call audio"); det = t("เปิดลำโพงโทรศัพท์เพื่อให้คอมพิวเตอร์รับเสียงทั้งสองฝ่าย", "Use speakerphone to send both sides of the call to the computer."); fill = Ui.live; icon = Ui.liveInk }
            MicState.running && MicState.connected -> { st = t("คอมพิวเตอร์กำลังรับเสียง", "The computer is receiving audio"); det = t("ปิดหน้าจอได้ แตะปุ่มไมโครโฟนเพื่อหยุดส่งเสียง", "Audio continues with the screen off. Tap the mic to stop."); fill = Ui.live; icon = Ui.liveInk }
            MicState.running && MicState.waiting -> { st = MicState.status; det = MicState.detail; fill = Ui.withAlpha(Color.WHITE, 30); icon = Ui.pause; title = Ui.pauseTitle }
            MicState.running -> { st = MicState.status; det = MicState.detail.ifEmpty { t("แตะปุ่มไมโครโฟนเพื่อยกเลิก", "Tap the mic to cancel") }; fill = Ui.withAlpha(Color.WHITE, 30); icon = Color.WHITE }
            MicState.stopReason != null -> { st = t("หยุดใช้งานไมโครโฟนแล้ว", "Mic stopped"); det = MicState.stopReason!! + t(" แตะปุ่มไมโครโฟนเพื่อลองอีกครั้ง", " Tap the mic to try again."); fill = Ui.withAlpha(Color.WHITE, 30); icon = Ui.err; title = Ui.errTitle }
            pc == null -> { st = t("เพิ่มคอมพิวเตอร์เพื่อเริ่มใช้งาน", "Add a computer to start"); det = t("เปิด PhoneMic บนคอมพิวเตอร์\nแล้วแตะ “เพิ่มคอมพิวเตอร์”", "Open PhoneMic on your computer.\nTap Add computer."); fill = Ui.withAlpha(Color.WHITE, 30); icon = Color.WHITE }
            else -> { st = t("แตะเพื่อเปิดไมโครโฟน", "Tap to turn on the mic"); det = t("ส่งเสียงไปยัง ${pc.name}", "Audio will go to ${pc.name}"); fill = Ui.withAlpha(Color.WHITE, 30); icon = Color.WHITE }
        }
        tickUpdate(); if (!loop || System.currentTimeMillis() % 1000 < 70) tickCall()
        put(statusT, st); if (statusT.currentTextColor != title) statusT.setTextColor(title)
        put(detailT, det)  // v2.1: สูง 2 บรรทัดเสมอ การ์ดไม่ยืดหด
        micBtn.fill = fill; micBtn.iconColor = icon
        micBtn.contentDescription = if (MicState.running && MicState.waiting) t("หยุดรอคอมพิวเตอร์", "Stop waiting for the computer") else if (MicState.running) t("หยุดส่งเสียง", "Stop the mic") else t("เปิดไมโครโฟน", "Turn on the mic")
        put(toT, if (pc == null) t("ยังไม่ได้เพิ่มคอมพิวเตอร์", "No computer selected") else t("ส่งเสียงไปยัง ", "Sending to ") + pc.name)
        val live = MicState.running && MicState.connected && !MicState.muted && !MicState.paused
        put(viaT, when {
            MicState.running && MicState.connected -> MicState.via.ifEmpty { "—" }
            MicState.running && MicState.waiting -> t("รอคอมพิวเตอร์", "Waiting")
            MicState.running -> t("กำลังเชื่อมต่อ", "Connecting")
            pc == null -> t("เริ่มต้น", "Setup")
            else -> t("พร้อมใช้งาน", "Ready")
        })
        micBtn.glow = live; micBtn.level = MicState.level
        meter.color = if (MicState.paused || MicState.muted) Ui.pause else if (live) Ui.live else Ui.idle
        meter.active = live; meter.push(if (live) MicState.level else 0f)
        // v2.1: แถบเสียง + ปุ่มปิดเสียง จองที่ไว้เสมอ — กดเปิด/ปิดไมค์แล้วการ์ดไม่ยืดหด
        muteBtn.visibility = if (MicState.running && MicState.connected) View.VISIBLE else View.INVISIBLE
        put(muteBtn, if (MicState.muted) t("เปิดเสียง", "Unmute") else t("ปิดเสียงชั่วคราว", "Mute for now"))
        val known = store.pcs.map { it.pc }.toSet()
        val key = store.pcs.joinToString { it.pc + it.name } + "|" + store.selected + "|" + MicState.running + "|" + near.filter { it.pc !in known }.joinToString { it.pc + it.name }
        if (key != pcsShown) { pcsShown = key; fillPcs() }
        if (loop) h.postDelayed({ tick() }, 60)
    }

    private fun fillPcs() {
        pcBox.removeAllViews()
        val pcs = store.pcs; val sel = store.selectedPc()?.pc
        pcs.forEachIndexed { i, p ->
            val isSel = p.pc == sel
            if (i > 0) pcBox.addView(divider(36))
            pcBox.addView(row(14, 2).apply {
                setOnClickListener {
                    if (isSel) return@setOnClickListener
                    if (MicState.running) { say(t("หยุดส่งเสียงก่อนเลือกคอมพิวเตอร์เครื่องอื่น", "Stop sending audio before selecting another computer.")); return@setOnClickListener }
                    store.selected = p.pc; MicState.stopReason = null
                }
                addView(View(this@MainActivity).apply {
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (isSel) Ui.accent else Color.TRANSPARENT); setStroke(dp(2), if (isSel) Ui.accent else Ui.line) }
                    layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { rightMargin = dp(12) }
                })
                addView(tv(p.name, 16f, Ui.ink, 500).apply { maxLines = 2; mid = true }, flex())
                addView(tv(if (isSel) t("เลือกแล้ว", "Selected") else t("แตะเพื่อเลือก", "Tap to select"), 13f, if (isSel) Ui.accent else Ui.sub).apply { mid = true; gravity = Gravity.END; setPadding(dp(8), 0, 0, 0); maxLines = 1; gravity = Gravity.END })
                addView(tv("⋯", 20f, Ui.sub).apply {
                    gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
                    contentDescription = t("ตัวเลือกของ ${p.name}", "Options for ${p.name}")
                    setOnClickListener { v -> pcMenu(v, p, isSel) }
                })
            })
        }
        // คอมใกล้ๆ ที่ยังไม่ได้เพิ่ม
        val known = pcs.map { it.pc }.toSet()
        for (f in near.filter { it.pc !in known }) {
            if (pcBox.childCount > 0) pcBox.addView(divider(36))
            pcBox.addView(row(14, 6).apply {
                background = rounded(Ui.accentSoft, 0)
                addView(View(this@MainActivity).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Ui.accent) }; layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { rightMargin = dp(12) } })
                addView(tv(t("พบคอมพิวเตอร์ใกล้เคียง ", "Found nearby: ") + f.name, 14f, Ui.ink, 500).apply { maxLines = 2 }, flex())
                addView(tv(t("เพิ่ม", "Add"), 14f, Ui.accent, 600).apply { setPadding(dp(14), dp(12), dp(10), dp(12)); setOnClickListener { pairNear(f) } })
            })
        }
        if (pcBox.childCount > 0) pcBox.addView(divider())
        pcBox.addView(row().apply {
            setOnClickListener { addPcDialog() }
            addView(tv("+", 20f, Ui.accent, 500).apply { mid = true; setPadding(0, 0, dp(10), 0) })
            addView(tv(t("เพิ่มคอมพิวเตอร์", "Add computer"), 16f, Ui.accent, 500).apply { mid = true })
        })
    }
    private fun pcMenu(anchor: View, p: PcInfo, isSel: Boolean) {
        val m = PopupMenu(this, anchor)
        if (!isSel) m.menu.add(0, 1, 0, t("ส่งเสียงไปยังคอมพิวเตอร์เครื่องนี้", "Send to this computer"))
        m.menu.add(0, 2, 1, t("ลบ ${p.name} ออกจากรายชื่อ", "Remove ${p.name}"))
        m.setOnMenuItemClickListener { it ->
            when (it.itemId) {
                1 -> { if (MicState.running) say(t("หยุดส่งเสียงก่อนเลือกคอมพิวเตอร์เครื่องอื่น", "Stop sending audio before selecting another computer.")) else { store.selected = p.pc; MicState.stopReason = null } }
                2 -> dialog().setMessage(t("ต้องการลบ “${p.name}” ออกจากรายการหรือไม่ คุณสามารถเพิ่มได้อีกครั้ง", "Remove “${p.name}” from the list? You can add it again later."))
                    .setPositiveButton(t("ลบ", "Remove")) { _, _ -> if (MicState.running && isSel) MicService.stop(this); store.remove(p.pc) }
                    .setNegativeButton(t("ยกเลิก", "Keep"), null).show()
            }
            true
        }
        m.show()
    }
    private fun dialog() = AlertDialog.Builder(this, if (Ui.dark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)

    private fun addPcDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(6), dp(22), dp(4)) }
        box.addView(tv(t("เปิด PhoneMic บนคอมพิวเตอร์ แล้วเลือกวิธีเชื่อมต่อ", "Open PhoneMic on your computer and choose a connection method."), 14f, Ui.sub))
        lateinit var d: AlertDialog
        fun opt(s: String, primary: Boolean, click: () -> Unit) = tv(s, 16f, if (primary) Color.WHITE else Ui.accent, 600).apply {
            gravity = Gravity.CENTER; minHeight = dp(52); layoutParams = lp(10)
            background = if (primary) rounded(Ui.hero, 14) else rounded(Ui.card, 14, Ui.line)
            setOnClickListener { d.dismiss(); click() }
        }
        box.addView(opt(t("สแกนรหัส QR บนคอมพิวเตอร์", "Scan the QR code"), true) { scan() })
        box.addView(opt(t("ป้อนรหัส 6 หลัก", "Enter the 6-digit code"), false) { askCode() })
        val known = store.pcs.map { it.pc }.toSet()
        val fresh = near.filter { it.pc !in known }
        box.addView(tv(if (fresh.isEmpty()) t("ยังไม่พบคอมพิวเตอร์ที่เชื่อมต่อผ่าน Wi-Fi เดียวกันหรือสาย USB", "No computers found on the same Wi-Fi network or connected via USB.") else t("หรือเลือกคอมพิวเตอร์ใกล้เคียง", "Or select a nearby computer"), 13f, Ui.sub).apply { setPadding(0, dp(14), 0, 0) })
        for (f in fresh) box.addView(opt(f.name, false) { pairNear(f) })
        d = dialog().setTitle(t("เพิ่มคอมพิวเตอร์", "Add computer")).setView(ScrollView(this).apply { addView(box) }).setNegativeButton(t("ปิด", "Close"), null).create()
        d.show()
    }

    /** ถามหน้าเว็บว่ามีเวอร์ชันใหม่ไหม (ไม่เกินชั่วโมงละครั้ง) */
    // ---------- อัปเดตแอป (v2.8: โหลด + ติดตั้งเอง) ----------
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
        put(updCheckT, when {
            active && nv != null && Updater.state.isNotEmpty() -> Updater.state
            checking -> t("กำลังตรวจสอบ", "Checking for updates")
            else -> t("ตรวจสอบการอัปเดต", "Check for updates")
        })
        updBox.visibility = if (nv != null) View.VISIBLE else View.GONE
        if (nv == null) return
        put(updT, Updater.state.ifEmpty { t("พร้อมอัปเดตเป็น v$nv", "Update to v$nv available") })
        updBtnT.visibility = if (active) View.GONE else View.VISIBLE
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
    private fun callGuide() {
        AlertDialog.Builder(this).setTitle(t("ส่งเสียงระหว่างการโทร", "Send audio during calls"))
            .setMessage(t("เปิดสวิตช์ในหน้าถัดไป เลือก “อนุญาต” แล้วกลับมาที่ PhoneMic\n\nแอปการเงินบางแอปอาจไม่ทำงานเมื่อเปิดบริการนี้ โปรดปิดบริการใน PhoneMic หรือแตะปุ่ม PhoneMic ระหว่างสายในแผงการตั้งค่าด่วนก่อนใช้แอปการเงิน\n\nPhoneMic ไม่อ่านหน้าจอหรือแตะหน้าจอแทนคุณ",
                          "Turn on the service, select Allow and return to PhoneMic.\n\nSome banking apps may block access while the service is on. Turn it off here or tap PhoneMic calls in Quick Settings before using a banking app.\n\nPhoneMic does not read your screen or tap on your behalf."))
            .setPositiveButton(t("เปิดการตั้งค่า", "Open settings")) { _, _ -> try { startActivity(CallMic.settingsIntent(this)) } catch (_: Exception) {} }
            .setNegativeButton(t("ยกเลิก", "Not now")) { _, _ -> tickCall() }
            .setOnCancelListener { tickCall() }.show()
    }
    private fun tickCall() {
        if (!::callSubT.isInitialized) return
        val on = CallMic.on(this)
        callToggle?.let { if (it.checked != on) it.checked = on }
        put(callSubT, when {
            !on -> t("PhoneMic จะพักการส่งเสียงเมื่อมีสายเข้า", "PhoneMic pauses audio during calls.")
            store.callWorks == -1 -> t("โทรศัพท์ไม่รองรับการส่งเสียงระหว่างสาย โปรดปิดก่อนใช้แอปการเงิน", "This phone blocks call audio. Turn off before using banking apps.")
            store.callWorks == 1 -> t("เปิดใช้งานแล้ว โปรดปิดก่อนใช้แอปการเงิน", "Enabled. Turn off before using banking apps.")
            else -> t("ยังไม่ได้ทดสอบระหว่างสาย โปรดปิดก่อนใช้แอปการเงิน", "Not tested during calls. Turn off before using banking apps.")
        })
        callSubT.setTextColor(if (on && store.callWorks == -1) Ui.err else Ui.sub)
        autoUpdT?.let { put(it, if (Updater.canInstall(this)) t("เปิดใช้งาน", "On ✓") else t("ปิดใช้งาน", "Off ›")) }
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

    private fun askCode() {
        val e = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; hint = t("รหัส 6 หลัก", "6-digit code"); textSize = 20f; gravity = Gravity.CENTER; typeface = Ui.font(this@MainActivity, 500) }
        val d = dialog().setTitle(t("ป้อนรหัสจากหน้าจอคอมพิวเตอร์", "Enter the code shown on the computer")).setView(e)
            .setPositiveButton(t("เชื่อมต่อ", "Connect"), null).setNegativeButton(t("ยกเลิก", "Cancel"), null).create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val code = e.text.toString().filter { it.isDigit() }
                if (code.length != 6) { e.error = t("โปรดป้อนตัวเลข 6 หลัก", "Enter 6 digits"); return@setOnClickListener }
                it.isEnabled = false; d.setTitle(t("กำลังค้นหา", "Searching"))
                Thread {
                    val (p, err) = Net.lookupCode(code)
                    h.post { if (p != null) { d.dismiss(); added(p) } else { it.isEnabled = true; d.setTitle(t("ป้อนรหัสจากหน้าจอคอมพิวเตอร์", "Enter the code shown on the computer")); e.error = err } }
                }.start()
            }
        }
        d.show()
        e.requestFocus(); d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    }

    private fun pairNear(f: Net.Found) {
        val d = dialog().setTitle(t("ขอเชื่อมต่อกับ ${f.name}", "Requesting access to ${f.name}")).setMessage(t("เลือก “อนุญาต” ในหน้าต่าง PhoneMic บนคอมพิวเตอร์", "Select Allow in PhoneMic on the computer.")).setNegativeButton(t("ยกเลิก", "Cancel"), null).show()
        Thread {
            var msg: String? = null; var p: PcInfo? = null
            try {
                val l = TcpLink(this, f.ip, f.port, 2000)
                val r = Handshake.run(l, store, null, true); l.close()
                if (r.ok && r.welcome != null) p = r.welcome.also { if (it.ips.isEmpty()) it.ips = listOf(f.ip) } else msg = r.msg ?: t("เชื่อมต่อไม่ได้", "Couldn't connect")
            } catch (e: Exception) { msg = t("เชื่อมต่อกับ ${f.name} ไม่ได้", "Couldn't connect to ${f.name}") }
            h.post { if (d.isShowing) d.dismiss(); if (p != null) added(p) else say(msg ?: "") }
        }.start()
    }
}
