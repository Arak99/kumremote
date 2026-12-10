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
        updBox.visibility = View.VISIBLE; updT.text = L.t("กำลังติดตั้ง v2.99 — แอปจะปิดไปครู่เดียว เสร็จแล้วมีแจ้งเตือนบอก", "Installing v2.99 — the app closes for a moment; a notification tells you when it's done")
        updT.measure(View.MeasureSpec.makeMeasureSpec(updT.width.coerceAtLeast(dp(200)), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val u = updT.layout?.let { l -> (0 until l.lineCount).sumOf { l.getEllipsisCount(it) } } ?: -1
        return "updCut=$u statusCut=$a detailCut=$b detailShown=$shown/${det.length} statusSp=${statusT.textSize / resources.displayMetrics.scaledDensity}"
    }
    /** ย่อตัวหนังสือให้พอดีกรอบ (Android 8+) แทนตัดเป็น "…" */
    private fun fit(v: TextView, minSp: Int, maxSp: Int, lines: Int) {
        v.maxLines = lines
        if (Build.VERSION.SDK_INT >= 26) { v.ellipsize = null; v.setAutoSizeTextTypeUniformWithConfiguration(minSp, maxSp, 1, android.util.TypedValue.COMPLEX_UNIT_SP) }
        else v.ellipsize = android.text.TextUtils.TruncateAt.END
    }
    /** v2.12: ข้อความถึงผู้ใช้ไม่โดนตัด — Android 12+ ตัด Toast เหลือ 2 บรรทัด "…" (Arak: ประโยคขาด อ่านไม่รู้เรื่อง)
     *  สั้น = Toast · ยาว = กล่องข้อความอ่านได้ครบ กด "เข้าใจแล้ว" */
    fun say(msg: CharSequence) {
        if (msg.length <= 32) { Toast.makeText(this, msg, Toast.LENGTH_LONG).show(); return }
        if (isFinishing) return
        try { AlertDialog.Builder(this).setMessage(msg).setPositiveButton(t("เข้าใจแล้ว", "OK"), null).show() } catch (_: Exception) { Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }
    }
    /** ใช้ในชุดทดสอบ: ตำแหน่งเลื่อน และสั่งเปลี่ยนภาษาแบบเดียวกับกดปุ่ม */
    fun scrollYForTest() = scroller?.scrollY ?: -1
    fun setLangForTest(l: String) { store.lang = l; rebuild() }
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
    private lateinit var callSubT: TextView; private var autoUpdT: TextView? = null; private var callToggle: ToggleView? = null
    private fun addTile() {
        if (Build.VERSION.SDK_INT < 33) return
        try {
            val sbm = getSystemService(android.app.StatusBarManager::class.java)
            sbm.requestAddTileService(android.content.ComponentName(this, CallTile::class.java), t("PhoneMic คุยสาย", "PhoneMic calls"),
                android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_stat_mic), mainExecutor) { r ->
                say(if (r == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED || r == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED)
                    t("✓ มีปุ่มในแผงด่วนแล้ว — รูดจอลงเพื่อเปิด/ปิด", "✓ The button is in Quick Settings — swipe down to use it")
                    else t("ยังไม่ได้เพิ่ม — รูดจอลง แตะ ✎ แล้วลาก \"PhoneMic คุยสาย\" ขึ้นมาเองได้", "Not added — swipe down, tap ✎ and drag \"PhoneMic calls\" in"))
            }
        } catch (_: Exception) { say(t("รูดจอลง แตะ ✎ แล้วลาก \"PhoneMic คุยสาย\" ขึ้นมา", "Swipe down, tap ✎ and drag \"PhoneMic calls\" in")) }
    }
    private lateinit var usbHelp: TextView; private lateinit var updCheckT: TextView
    private var visible = false; private var pendingStart = false; private var lastUpdCheck = 0L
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
        build()
        Updater.schedule(this)
        handleIntent(intent)
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); handleIntent(i) }
    /** v2.8: แตะแจ้งเตือน "เปิดไมค์ต่อ" หลังอัปเดต */
    private fun handleIntent(i: Intent?) {
        if (i?.getBooleanExtra("startMic", false) == true) { i.removeExtra("startMic"); if (!MicState.running) onMain() }
    }

    private fun tv(s: String, size: Float, color: Int = Ui.ink, weight: Int = 400) = TextView(this).apply {
        text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, size); setTextColor(color); typeface = Ui.font(this@MainActivity, weight)
        setLineSpacing(0f, 1.05f); includeFontPadding = true
    }
    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }
    private fun card() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = rounded(Ui.card, 14, Ui.line); layoutParams = lp() }
    private fun divider(indent: Int = 0) = View(this).apply { setBackgroundColor(Ui.line); layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { leftMargin = dp(indent) } }
    private fun section(s: String) = tv(s, 12f, Ui.sub, 600).apply { setPadding(dp(8), dp(16), 0, dp(6)) }
    /** แถวในการ์ด สูง 48dp ขึ้นไป (กดด้วยนิ้วง่าย) */
    private fun row(padL: Int = 14, padR: Int = 14) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(48); setPadding(dp(padL), 0, dp(padR), 0)
    }
    private fun flex() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    private fun link(s: String, click: () -> Unit) = tv(s, 13f, Ui.accent, 500).apply { setPadding(dp(4), dp(10), dp(4), dp(10)); setOnClickListener { click() } }
    /** ปุ่มแบบแบ่งช่อง (เลือก 1 จากหลายอย่าง) */
    private fun segmented(opts: List<Pair<String, String>>, cur: String, pick: (String) -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; setPadding(dp(3), dp(3), dp(3), dp(3)); background = rounded(Ui.soft, 10)
        for ((key, label) in opts) addView(tv(label, 12.5f, if (key == cur) Ui.ink else Ui.sub, 500).apply {
            gravity = Gravity.CENTER; minHeight = dp(34); setPadding(dp(11), 0, dp(11), 0)
            if (key == cur) background = rounded(Ui.segOn, 8)
            setOnClickListener { if (key != cur) pick(key) }
        })
    }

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
            addView(tv("PhoneMic", 18f, Ui.ink, 600).apply { setPadding(dp(10), 0, dp(6), 0) })
            addView(tv("v" + Proto.VERSION, 11f, Ui.faint), flex())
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
        updT = tv("", 13.5f, Ui.ink, 500); updBox.addView(updT, flex())
        updBtnT = tv(t("อัปเดตเลย", "Update now"), 13.5f, Ui.accent, 600).apply { setPadding(dp(12), dp(10), dp(12), dp(10)) }
        updBox.addView(updBtnT)
        root.addView(updBox)

        // การ์ดสถานะสีเขียวเข้ม + ปุ่มไมค์
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(14), dp(16), dp(14)); background = rounded(Ui.hero, 20); layoutParams = lp()
        }
        hero.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            toT = tv("", 12f, Ui.withAlpha(Color.WHITE, 200)).apply { setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END }; addView(toT, flex())
            viaT = tv("", 11.5f, Ui.withAlpha(Color.WHITE, 220)).apply { setPadding(dp(9), dp(2), dp(9), dp(2)); background = rounded(Ui.withAlpha(Color.WHITE, 26), 99) }
            addView(viaT)
        }, lp())
        micBtn = MicButton(this).apply { layoutParams = LinearLayout.LayoutParams(dp(124), dp(124)).apply { topMargin = dp(2) }; setOnClickListener { onMain() }; isClickable = true }
        hero.addView(micBtn)
        // v2.12: ข้อความยาว → ตัวหนังสือเล็กลงให้พอดี (ไม่ตัดเป็น "…") · ขนาดการ์ดคงที่เหมือนเดิม
        statusT = tv("", 18f, Color.WHITE, 600).apply { gravity = Gravity.CENTER; maxLines = 1; fit(this, 12, 18, 1) }
        detailT = tv("", 12.5f, Ui.withAlpha(Color.WHITE, 190)).apply { gravity = Gravity.CENTER; setPadding(dp(8), dp(2), dp(8), 0); minLines = 2; maxLines = 2; fit(this, 9, 13, 2) }
        hero.addView(statusT, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(28))); hero.addView(detailT, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)))
        meter = MeterView(this).apply { layoutParams = LinearLayout.LayoutParams(dp(232), dp(34)).apply { topMargin = dp(6) } }
        hero.addView(meter)
        muteBtn = tv("", 14f, Color.WHITE, 500).apply {
            gravity = Gravity.CENTER; minHeight = dp(44); background = rounded(Ui.withAlpha(Color.WHITE, 22), 12, Ui.withAlpha(Color.WHITE, 46))
            layoutParams = lp(10); setOnClickListener { MicService.toggleMute(this@MainActivity); h.postDelayed({ tick(false) }, 30) }
        }
        hero.addView(muteBtn)
        root.addView(hero)

        // คอมของคุณ
        root.addView(section(t("คอมของคุณ", "Your computers")))
        pcBox = card(); root.addView(pcBox)

        // ตั้งค่า
        root.addView(section(t("ตั้งค่า", "Settings")))
        val set = card()
        set.addView(row().apply {
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(8))
                addView(tv(t("ตัดเสียงรบกวน / เสียงก้อง", "Noise and echo reduction"), 14f).apply { setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END })
                addView(tv(t("แนะนำตอนคุยหรือสั่งงานด้วยเสียง", "Best for calls and voice typing"), 11.5f, Ui.faint))
            }, flex())
            addView(ToggleView(this@MainActivity).apply {
                desc = t("ตัดเสียงรบกวน", "Noise reduction"); checked = store.cleanVoice
                layoutParams = LinearLayout.LayoutParams(dp(56), dp(44)); onChange = { c -> store.cleanVoice = c; MicService.restartRecorder = true }
            })
        })
        set.addView(divider(14))
        // v2.9: ส่งเสียงต่อตอนคุยโทรศัพท์ (เปิดลำโพงคุย แล้วอัดเสียงในคอม)
        callSubT = tv("", 11.5f, Ui.faint)
        set.addView(row().apply {
            setOnClickListener { if (!CallMic.on(this@MainActivity)) callGuide() }
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(8))
                addView(tv(t("ส่งเสียงตอนคุยโทรศัพท์", "Keep sending during phone calls"), 14f).apply { setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END })
                addView(callSubT)
            }, flex())
            addView(ToggleView(this@MainActivity).apply {
                desc = t("ส่งเสียงตอนคุยโทรศัพท์", "Keep sending during calls"); checked = CallMic.on(this@MainActivity)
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
                addView(tv(t("เพิ่มปุ่มเปิด/ปิดในแผงด่วน", "Add an on/off button to Quick Settings"), 13f, Ui.accent, 600))
                addView(tv(t("รูดจอลงแล้วแตะ \"PhoneMic คุยสาย\" — ปิดไว้ตอนใช้แอปการเงิน", "Swipe down, tap \"PhoneMic calls\" — turn it off for banking apps"), 11.5f, Ui.faint))
            }, flex())
        })
        tickCall()
        set.addView(divider(14))
        val gainT = tv("${store.gainPct}%", 13f, Ui.ink, 500).apply { gravity = Gravity.END; minWidth = dp(44) }
        set.addView(row().apply {
            addView(tv(t("ความดัง", "Volume"), 14f))
            addView(SeekBar(this@MainActivity).apply {
                max = 250; progress = store.gainPct - 50
                progressTintList = ColorStateList.valueOf(Ui.accent); thumbTintList = ColorStateList.valueOf(Ui.accent)
                progressBackgroundTintList = ColorStateList.valueOf(Ui.line)
                contentDescription = t("ความดังไมค์", "Mic volume")
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { store.gainPct = p + 50; gainT.text = "${p + 50}%" }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }, flex())
            addView(gainT)
        })
        set.addView(divider(14))
        set.addView(row(14, 8).apply {
            addView(tv(t("หน้าตา", "Appearance"), 14f).apply { setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END }, flex())
            addView(segmented(listOf("auto" to t("ตามมือถือ", "System"), "light" to t("สว่าง", "Light"), "dark" to t("มืด", "Dark")), store.theme) { store.theme = it; rebuild() })
        }.apply { minimumHeight = dp(54) })
        set.addView(divider(14))
        set.addView(row(14, 8).apply {
            addView(tv(t("ภาษา", "Language"), 14f).apply { setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END }, flex())
            addView(segmented(listOf("th" to "ไทย", "en" to "English"), store.lang) { store.lang = it; rebuild() })
        }.apply { minimumHeight = dp(54) })
        root.addView(set)

        // ช่วยเหลือ (v2.2: เป็นแถวในการ์ด แทนลิงก์เรียงแถวเดียวที่ชนกันตอนภาษาอังกฤษ/ตัวหนังสือใหญ่)
        root.addView(section(t("ช่วยเหลือ", "Help")))
        val help = card()
        fun helpRow(label: String, trail: String, click: () -> Unit) = row().apply {
            setOnClickListener { click() }
            addView(tv(label, 14f).apply { setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END }, flex())
            addView(tv(trail, 13f, Ui.accent, 500).apply { setPadding(dp(10), 0, 0, 0) })
        }
        val usbRow = helpRow(t("ใช้สาย USB (ไม่ต้องมี Wi-Fi)", "Use a USB cable (no Wi-Fi needed)"), if (usbOpen) "▴" else "▾") {}
        help.addView(usbRow)
        usbHelp = tv(t("1. เสียบสายมือถือกับคอม\n2. ตั้งค่ามือถือ → การเชื่อมต่อ → ฮอตสปอตและการปล่อยสัญญาณ → เปิด \"USB tethering\"\n3. แตะปุ่มไมค์ — ไม่ต้องมี Wi-Fi หรือเน็ต",
            "1. Plug the phone into the computer\n2. Phone Settings → Connections → Mobile Hotspot and Tethering → turn on \"USB tethering\"\n3. Tap the mic button — no Wi-Fi or internet needed"), 13f, Ui.sub).apply {
            visibility = if (usbOpen) View.VISIBLE else View.GONE; setPadding(dp(14), 0, dp(14), dp(12))
        }
        help.addView(usbHelp)
        usbRow.setOnClickListener {
            usbOpen = !usbOpen; usbHelp.visibility = if (usbOpen) View.VISIBLE else View.GONE
            ((usbRow.getChildAt(1)) as TextView).text = if (usbOpen) "▴" else "▾"
        }
        help.addView(divider(14))
        help.addView(helpRow(t("โหลดโปรแกรม PhoneMic ฝั่งคอม (Windows)", "Get PhoneMic for the PC (Windows)"), "›") { openPage() })
        help.addView(divider(14))
        // v2.9: อัปเดตอัตโนมัติเปิดอยู่ไหม (ต้องอนุญาต "ติดตั้งแอปจากแหล่งนี้" ครั้งเดียว)
        val auto = helpRow(t("อัปเดตอัตโนมัติ", "Automatic updates"), "") { if (!Updater.canInstall(this)) askInstallPerm() else say(t("✓ เปิดอยู่ — มีรุ่นใหม่แอปอัปเดตเองตอนไม่ได้ใช้ไมค์", "✓ On — new versions install by themselves when the mic isn't in use")) }
        autoUpdT = auto.getChildAt(1) as TextView
        help.addView(auto)
        help.addView(divider(14))
        val upd = helpRow(t("เช็กอัปเดต", "Check for updates"), "v${Proto.VERSION}  ›") { checkUpdate(true) }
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
        if (askedInstallPerm) { askedInstallPerm = false; if (Updater.canInstall(this)) { val nv = Updater.newVer; say(if (nv != null) t("✓ ตั้งแล้ว ต่อไปแอปอัปเดตตัวเอง — กำลังอัปเดตเป็น v$nv", "✓ Done — the app now updates itself. Updating to v$nv") else t("✓ ตั้งแล้ว — ต่อไปแอปอัปเดตตัวเอง", "✓ Done — the app now updates itself")); if (nv != null) runUpdate(now = true) } }
        tick(); nearLoop(); checkUpdate()
    }
    override fun onPause() { super.onPause(); visible = false }

    private fun tick(loop: Boolean = true) {
        if (!visible) return
        val pc = store.selectedPc()
        val st: String; val det: String
        var title = Color.WHITE; var fill: Int; var icon: Int
        when {
            MicState.running && MicState.paused -> { st = t("พักไว้ชั่วคราว", "Paused"); det = t("${MicState.pauseWhy.ifEmpty { "แอปอื่นในมือถือกำลังใช้ไมค์" }} — เลิกใช้แล้วจะส่งต่อเอง", "${MicState.pauseWhy.ifEmpty { "Another app is using the mic" }} — it resumes when that app is done"); fill = Ui.pause; icon = Ui.pauseInk; title = Ui.pauseTitle }
            MicState.running && MicState.muted -> { st = t("ปิดเสียงอยู่", "Muted"); det = t("คอมไม่ได้ยิน · คืนไมค์ให้แอปอื่นในมือถือแล้ว — แตะ \"เปิดเสียง\"", "The computer can't hear you · other apps can use the mic — tap \"Unmute\""); fill = Ui.pause; icon = Ui.pauseInk; title = Ui.pauseTitle }
            MicState.running && MicState.connected && MicState.inCall -> { st = t("คุยสายอยู่ — คอมได้ยิน", "On a call — the computer hears it"); det = t("เปิดลำโพงคุย คอมจะได้ยินทั้งสองฝั่ง · กดอัดในคอมได้เลย", "Use speakerphone so the computer hears both sides · record on the PC"); fill = Ui.live; icon = Ui.liveInk }
            MicState.running && MicState.connected -> { st = t("คอมได้ยินแล้ว", "Computer can hear you"); det = t("แตะปุ่มไมค์เพื่อหยุด · ปิดจอได้ ไมค์ยังทำงาน", "Tap the mic to stop · works with the screen off"); fill = Ui.live; icon = Ui.liveInk }
            MicState.running && MicState.waiting -> { st = MicState.status; det = MicState.detail; fill = Ui.withAlpha(Color.WHITE, 30); icon = Ui.pause; title = Ui.pauseTitle }
            MicState.running -> { st = MicState.status; det = MicState.detail.ifEmpty { t("แตะปุ่มไมค์เพื่อยกเลิก", "Tap the mic to cancel") }; fill = Ui.withAlpha(Color.WHITE, 30); icon = Color.WHITE }
            MicState.stopReason != null -> { st = t("ไมค์หยุดแล้ว", "Mic stopped"); det = MicState.stopReason!! + t(" · แตะปุ่มไมค์เพื่อลองใหม่", " · Tap the mic to try again"); fill = Ui.withAlpha(Color.WHITE, 30); icon = Ui.err; title = Ui.errTitle }
            pc == null -> { st = t("เพิ่มคอมก่อนเริ่มใช้", "Add a computer to start"); det = t("1. เปิดโปรแกรม PhoneMic บนคอม\n2. แตะปุ่มไมค์ หรือ \"+ เพิ่มคอม\"", "1. Open PhoneMic on the computer\n2. Tap the mic or \"+ Add computer\""); fill = Ui.withAlpha(Color.WHITE, 30); icon = Color.WHITE }
            else -> { st = t("แตะเพื่อเปิดไมค์", "Tap to turn on the mic"); det = t("จะส่งเสียงไปที่ ${pc.name}", "Sends your voice to ${pc.name}"); fill = Ui.withAlpha(Color.WHITE, 30); icon = Color.WHITE }
        }
        tickUpdate(); if (!loop || System.currentTimeMillis() % 1000 < 70) tickCall()
        put(statusT, st); if (statusT.currentTextColor != title) statusT.setTextColor(title)
        put(detailT, det)  // v2.1: สูง 2 บรรทัดเสมอ การ์ดไม่ยืดหด
        micBtn.fill = fill; micBtn.iconColor = icon
        micBtn.contentDescription = if (MicState.running && MicState.waiting) t("หยุดรอคอม", "Stop waiting for the computer") else if (MicState.running) t("หยุดส่งเสียง", "Stop the mic") else t("เปิดไมค์ให้คอม", "Turn on the mic")
        put(toT, if (pc == null) t("ยังไม่มีคอม", "No computer yet") else t("ส่งเสียงไปที่ ", "Sending to ") + pc.name)
        val live = MicState.running && MicState.connected && !MicState.muted && !MicState.paused
        put(viaT, when {
            MicState.running && MicState.connected -> MicState.via.ifEmpty { "—" }
            MicState.running && MicState.waiting -> t("รอคอม", "Waiting")
            MicState.running -> t("กำลังต่อ", "Connecting")
            pc == null -> t("เริ่มต้น", "Setup")
            else -> t("พร้อม", "Ready")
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
                    if (MicState.running) { say(t("หยุดไมค์ก่อน แล้วค่อยเลือกคอมเครื่องอื่น", "Stop the mic first, then pick another computer")); return@setOnClickListener }
                    store.selected = p.pc; MicState.stopReason = null
                }
                addView(View(this@MainActivity).apply {
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (isSel) Ui.accent else Color.TRANSPARENT); setStroke(dp(2), if (isSel) Ui.accent else Ui.line) }
                    layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { rightMargin = dp(12) }
                })
                addView(tv(p.name, 14.5f, Ui.ink, 500).apply { setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END })
                addView(tv(if (isSel) t("ส่งเสียงไปเครื่องนี้", "Selected") else t("แตะเพื่อเลือก", "Tap to select"), 12f, if (isSel) Ui.accent else Ui.faint).apply { setPadding(dp(8), 0, 0, 0); setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END }, flex())
                addView(tv("⋯", 20f, Ui.faint).apply {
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
                addView(tv(t("เจอคอมใกล้ๆ: ", "Found nearby: ") + f.name, 13.5f, Ui.ink, 500).apply { setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END }, flex())
                addView(tv(t("เพิ่ม", "Add"), 13.5f, Ui.accent, 600).apply { setPadding(dp(14), dp(12), dp(10), dp(12)); setOnClickListener { pairNear(f) } })
            })
        }
        if (pcBox.childCount > 0) pcBox.addView(divider())
        pcBox.addView(row().apply {
            setOnClickListener { addPcDialog() }
            addView(tv("+", 18f, Ui.accent, 500).apply { setPadding(0, 0, dp(10), 0) })
            addView(tv(t("เพิ่มคอม", "Add computer"), 14.5f, Ui.accent, 500))
        })
    }
    private fun pcMenu(anchor: View, p: PcInfo, isSel: Boolean) {
        val m = PopupMenu(this, anchor)
        if (!isSel) m.menu.add(0, 1, 0, t("ส่งเสียงไปเครื่องนี้", "Send to this computer"))
        m.menu.add(0, 2, 1, t("ลบ ${p.name} ออกจากรายชื่อ", "Remove ${p.name}"))
        m.setOnMenuItemClickListener { it ->
            when (it.itemId) {
                1 -> { if (MicState.running) say(t("หยุดไมค์ก่อน แล้วค่อยเลือกคอมเครื่องอื่น", "Stop the mic first, then pick another computer")) else { store.selected = p.pc; MicState.stopReason = null } }
                2 -> dialog().setMessage(t("ลบ \"${p.name}\" ออกจากรายชื่อ? (เพิ่มใหม่ได้ทีหลัง)", "Remove \"${p.name}\" from the list? (You can add it again later)"))
                    .setPositiveButton(t("ลบ", "Remove")) { _, _ -> if (MicState.running && isSel) MicService.stop(this); store.remove(p.pc) }
                    .setNegativeButton(t("ไม่ลบ", "Keep"), null).show()
            }
            true
        }
        m.show()
    }
    private fun dialog() = AlertDialog.Builder(this, if (Ui.dark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)

    private fun addPcDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(6), dp(22), dp(4)) }
        box.addView(tv(t("เปิดโปรแกรม PhoneMic บนคอมก่อน แล้วเลือกวิธีไหนก็ได้", "Open PhoneMic on the computer first, then pick one way"), 13.5f, Ui.sub))
        lateinit var d: AlertDialog
        fun opt(s: String, primary: Boolean, click: () -> Unit) = tv(s, 15f, if (primary) Color.WHITE else Ui.accent, 600).apply {
            gravity = Gravity.CENTER; minHeight = dp(50); layoutParams = lp(10)
            background = if (primary) rounded(Ui.hero, 14) else rounded(Ui.card, 14, Ui.line)
            setOnClickListener { d.dismiss(); click() }
        }
        box.addView(opt(t("สแกน QR บนจอคอม", "Scan the QR on the computer"), true) { scan() })
        box.addView(opt(t("พิมพ์รหัส 6 หลัก", "Type the 6-digit code"), false) { askCode() })
        val known = store.pcs.map { it.pc }.toSet()
        val fresh = near.filter { it.pc !in known }
        box.addView(tv(if (fresh.isEmpty()) t("คอมที่อยู่ Wi-Fi / สาย USB เดียวกันจะขึ้นที่นี่ให้แตะเลือก (ยังไม่เจอ)", "Computers on the same Wi-Fi or USB cable show up here (none found yet)") else t("หรือแตะคอมที่อยู่ใกล้:", "Or tap a nearby computer:"), 12.5f, Ui.faint).apply { setPadding(0, dp(14), 0, 0) })
        for (f in fresh) box.addView(opt(f.name, false) { pairNear(f) })
        d = dialog().setTitle(t("เพิ่มคอม", "Add computer")).setView(box).setNegativeButton(t("ปิด", "Close"), null).create()
        d.show()
    }

    /** ถามหน้าเว็บว่ามีเวอร์ชันใหม่ไหม (ไม่เกินชั่วโมงละครั้ง) */
    // ---------- อัปเดตแอป (v2.8: โหลด + ติดตั้งเอง) ----------
    private fun checkUpdate(manual: Boolean = false) {
        if (!manual && System.currentTimeMillis() - lastUpdCheck < 3600_000) return
        lastUpdCheck = System.currentTimeMillis()
        if (manual) updCheckT.text = t("กำลังเช็ก", "Checking")
        Thread {
            val r = Updater.run(this, now = false, fromUi = true)
            h.post {
                tickUpdate()
                if (manual) {
                    updCheckT.text = t("เช็กอัปเดต", "Check for updates")
                    val nv = Updater.newVer
                    say(when (r) {
                        Updater.Res.NO_NET -> t("เช็กไม่ได้ — ไม่มีเน็ต", "Couldn't check — no internet")
                        Updater.Res.LATEST -> t("✓ เป็นรุ่นล่าสุดแล้ว (v${Proto.VERSION})", "✓ You have the latest version (v${Proto.VERSION})")
                        Updater.Res.WAIT_MIC -> t("มีรุ่นใหม่ v$nv — จะอัปเดตเองตอนหยุดไมค์ หรือกดแถบด้านบน", "New version v$nv — updates when the mic stops, or tap the bar at the top")
                        Updater.Res.NEED_PERMISSION -> t("มีรุ่นใหม่ v$nv — กดแถบด้านบนเพื่ออัปเดต", "New version v$nv — tap the bar at the top")
                        Updater.Res.INSTALLING, Updater.Res.BUSY -> t("กำลังอัปเดตเป็น v$nv", "Updating to v$nv")
                        Updater.Res.FAILED -> Updater.state
                    })
                }
            }
        }.start()
    }
    /** แถบอัปเดตด้านบน: บอกสถานะจริง (มีรุ่นใหม่ / กำลังโหลด xx% / กำลังติดตั้ง / รอหยุดไมค์ / ไม่สำเร็จ) */
    private fun tickUpdate() {
        val nv = Updater.newVer
        updBox.visibility = if (nv != null) View.VISIBLE else View.GONE
        if (nv == null) return
        put(updT, Updater.state.ifEmpty { t("มีเวอร์ชันใหม่ v$nv (เครื่องนี้ v${Proto.VERSION})", "New version v$nv (this phone: v${Proto.VERSION})") })
        updBtnT.visibility = if (Updater.busy) View.GONE else View.VISIBLE
    }
    private fun updateNow() {
        if (Updater.busy) return
        if (!Updater.canInstall(this)) { askInstallPerm(); return }
        if (MicState.running) {
            AlertDialog.Builder(this).setTitle(t("อัปเดตตอนนี้?", "Update now?"))
                .setMessage(t("ไมค์จะหยุดระหว่างติดตั้ง (10–20 วิ) เสร็จแล้วมีแจ้งเตือน \"แตะเพื่อเปิดไมค์ต่อ\" แตะครั้งเดียวก็ใช้ต่อได้\n(ถ้าไม่รีบ ปล่อยไว้ได้ — หยุดไมค์เมื่อไหร่ แอปอัปเดตเองเงียบๆ)", "The mic stops while installing (10–20 s). Then a notification \"Tap to turn the mic back on\" appears — one tap and you're back.\n(No rush? Leave it — the app updates itself quietly when you stop the mic.)"))
                .setPositiveButton(t("อัปเดตเลย", "Update now")) { _, _ -> runUpdate(now = true) }
                .setNegativeButton(t("ไว้ตอนหยุดไมค์", "When the mic stops"), null).show()
            return
        }
        runUpdate(now = true)
    }
    private fun askInstallPerm() {
        AlertDialog.Builder(this).setTitle(t("ให้ PhoneMic อัปเดตตัวเอง", "Let PhoneMic update itself"))
                .setMessage(t("ทำครั้งเดียว: หน้าถัดไปให้เปิดสวิตช์ \"อนุญาตจากแหล่งนี้\" แล้วกดย้อนกลับ\n\nจากนั้นแอปจะอัปเดตเองเงียบๆ ทุกครั้งที่มีรุ่นใหม่ (ไม่อัปเดตระหว่างที่ไมค์กำลังส่งเสียง)",
                              "Once only: on the next screen turn on \"Allow from this source\", then go back.\n\nAfter that the app updates itself quietly whenever there's a new version (never while the mic is sending)."))
                .setPositiveButton(t("ไปเปิดสวิตช์", "Open the setting")) { _, _ ->
                    askedInstallPerm = true
                    try { startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))) }
                    catch (_: Exception) { askedInstallPerm = false; openPage() }
                }
                .setNeutralButton(t("โหลดจากเว็บแทน", "Download from the website")) { _, _ -> openPage() }
                .setNegativeButton(t("ไว้ก่อน", "Not now"), null).show()
    }
    /** v2.9: พาไปเปิดสวิตช์ "ส่งเสียงตอนคุยสาย" ในการช่วยเหลือพิเศษ */
    private fun callGuide() {
        AlertDialog.Builder(this).setTitle(t("เปิด \"ส่งเสียงตอนคุยสาย\"", "Turn on \"send during calls\""))
            .setMessage(t("หน้าถัดไปแตะสวิตช์ → อนุญาต แล้วกดย้อนกลับ\n\n⚠ ตอนสวิตช์นี้เปิดอยู่ แอปธนาคาร/แอปการเงินบางตัวจะไม่ยอมเปิด (กันมิจฉาชีพ) — ใช้แอปการเงินเมื่อไหร่ ให้ปิดก่อน: แตะสวิตช์นี้ในแอป หรือปุ่ม \"PhoneMic คุยสาย\" ในแผงด่วน (รูดจอลง)\n\nสวิตช์นี้ไม่อ่านหน้าจอ ไม่กดอะไรแทน",
                          "On the next screen tap the switch → Allow, then go back.\n\n⚠ While it's on, some banking apps refuse to open (anti-fraud). Before using them, turn it off: this switch in the app, or the \"PhoneMic calls\" button in Quick Settings.\n\nIt doesn't read your screen or tap anything."))
            .setPositiveButton(t("ไปเปิดสวิตช์", "Open the switch")) { _, _ -> try { startActivity(CallMic.settingsIntent(this)) } catch (_: Exception) {} }
            .setNegativeButton(t("ไว้ก่อน", "Not now")) { _, _ -> tickCall() }
            .setOnCancelListener { tickCall() }.show()
    }
    private fun tickCall() {
        if (!::callSubT.isInitialized) return
        val on = CallMic.on(this)
        callToggle?.let { if (it.checked != on) it.checked = on }
        put(callSubT, when {
            !on -> t("ปิดอยู่: มีสายเข้า PhoneMic หลบให้สาย · แอปการเงินเปิดได้ปกติ", "Off: PhoneMic steps aside for calls · banking apps work")
            store.callWorks == -1 -> t("เปิดอยู่ แต่ลองแล้ว Android เครื่องนี้ไม่ยอม · ⚠ แอปการเงินจะไม่เปิด", "On, but this phone blocks it · ⚠ banking apps won't open")
            store.callWorks == 1 -> t("✓ เปิดอยู่ ใช้ได้กับเครื่องนี้ · ⚠ ปิดก่อนใช้แอปการเงิน", "✓ On, works on this phone · ⚠ turn off for banking apps")
            else -> t("✓ เปิดอยู่ (ยังไม่ได้ลองกับสายจริง) · ⚠ ปิดก่อนใช้แอปการเงิน", "✓ On (not tried on a real call) · ⚠ turn off for banking apps")
        })
        callSubT.setTextColor(if (on && store.callWorks == -1) Ui.err else Ui.faint)
        autoUpdT?.let { put(it, if (Updater.canInstall(this)) t("เปิดอยู่ ✓", "On ✓") else t("ยังไม่เปิด ›", "Off ›")) }
    }
    private fun runUpdate(now: Boolean) { Thread { Updater.run(this, now = now, fromUi = true); h.post { tickUpdate() } }.start(); h.postDelayed({ tickUpdate() }, 300) }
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
            else say(t("ต้องอนุญาตให้ใช้ไมค์ก่อน ถึงจะส่งเสียงให้คอมได้", "Allow microphone access first so the computer can hear you"))
        }
    }

    // ---------- เพิ่มคอม ----------
    private fun added(p: PcInfo) {
        store.upsert(p); MicState.stopReason = null
        say(t("เพิ่ม ${p.name} แล้ว — แตะปุ่มไมค์ได้เลย", "${p.name} added — tap the mic to start"))
    }

    private fun scan() {
        val opts = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        try {
            GmsBarcodeScanning.getClient(this, opts).startScan()
                .addOnSuccessListener { code -> onScanned(code.rawValue) }
                .addOnFailureListener { e -> say(t("เปิดตัวสแกนไม่ได้ (${e.message}) — ใช้ \"พิมพ์รหัส\" แทนได้", "Couldn't open the scanner (${e.message}) — use \"Type the code\" instead")) }
        } catch (e: Exception) {
            say(t("มือถือนี้ไม่มีตัวสแกนของ Google — ใช้ \"พิมพ์รหัส\" แทนได้", "This phone has no Google scanner — use \"Type the code\" instead"))
        }
    }
    private fun onScanned(c: String?) {
        if (c == null) return
        val p = Proto.parseQr(c)
        if (p == null) say(t("QR นี้ไม่ใช่ของ PhoneMic", "This QR isn't from PhoneMic")) else added(p)
    }

    private fun askCode() {
        val e = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; hint = t("รหัส 6 หลักบนจอคอม", "6-digit code on the computer"); textSize = 24f; gravity = Gravity.CENTER; typeface = Ui.font(this@MainActivity, 500) }
        val d = dialog().setTitle(t("พิมพ์รหัสจากจอคอม", "Type the code from the computer")).setView(e)
            .setPositiveButton(t("ต่อ", "Connect"), null).setNegativeButton(t("ยกเลิก", "Cancel"), null).create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val code = e.text.toString().filter { it.isDigit() }
                if (code.length != 6) { e.error = t("ต้องเป็นตัวเลข 6 หลัก", "Enter 6 digits"); return@setOnClickListener }
                it.isEnabled = false; d.setTitle(t("กำลังหา", "Looking"))
                Thread {
                    val (p, err) = Net.lookupCode(code)
                    h.post { if (p != null) { d.dismiss(); added(p) } else { it.isEnabled = true; d.setTitle(t("พิมพ์รหัสจากจอคอม", "Type the code from the computer")); e.error = err } }
                }.start()
            }
        }
        d.show()
        e.requestFocus(); d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    }

    private fun pairNear(f: Net.Found) {
        val d = dialog().setTitle(t("ขอต่อ ${f.name}", "Asking ${f.name}")).setMessage(t("ที่คอมจะมีหน้าต่างถามว่าอนุญาตไหม — กด \"อนุญาต\" ที่คอม", "The computer will ask for permission — click \"Allow\" on the computer")).setNegativeButton(t("ยกเลิก", "Cancel"), null).show()
        Thread {
            var msg: String? = null; var p: PcInfo? = null
            try {
                val l = TcpLink(this, f.ip, f.port, 2000)
                val r = Handshake.run(l, store, null, true); l.close()
                if (r.ok && r.welcome != null) p = r.welcome.also { if (it.ips.isEmpty()) it.ips = listOf(f.ip) } else msg = r.msg ?: t("ต่อไม่ได้", "Couldn't connect")
            } catch (e: Exception) { msg = t("ต่อ ${f.name} ไม่ได้", "Couldn't connect to ${f.name}") }
            h.post { if (d.isShowing) d.dismiss(); if (p != null) added(p) else say(msg ?: "") }
        }.start()
    }
}
