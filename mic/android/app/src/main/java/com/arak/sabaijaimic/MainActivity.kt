// PhoneMic — หน้าจอแอป
package com.arak.sabaijaimic

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import org.json.JSONObject

class MainActivity : Activity() {
    private lateinit var store: Store
    private val h = Handler(Looper.getMainLooper())
    private lateinit var micBtn: MicButton; private lateinit var meter: MeterView
    private lateinit var statusT: TextView; private lateinit var detailT: TextView; private lateinit var hintT: TextView
    private lateinit var muteBtn: Button
    private lateinit var pcBox: LinearLayout; private lateinit var nearBox: LinearLayout
    private lateinit var updBox: LinearLayout; private lateinit var updT: TextView
    private lateinit var usbHelp: TextView; private lateinit var updCheckT: TextView
    private var visible = false; private var pendingStart = false; private var lastUpdCheck = 0L
    @Volatile private var near: List<Net.Found> = emptyList()
    private var nearShown = ""; private var pcsShown = ""

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, r: Int, stroke: Int = 0) = GradientDrawable().apply { cornerRadius = dp(r).toFloat(); setColor(color); if (stroke != 0) setStroke(dp(1), stroke) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = Store(this)
        window.statusBarColor = Ui.bg
        if (Build.VERSION.SDK_INT >= 23) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        build()
    }

    private fun tv(t: String, size: Float, color: Int = Ui.ink, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD; setLineSpacing(0f, 1.1f)
    }
    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }
    private fun card(top: Int = 14) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(16), dp(18), dp(16))
        background = rounded(Ui.card, 22, Ui.line); layoutParams = lp(top); elevation = dp(1).toFloat()
    }
    private fun btn(t: String, bg: Int, fg: Int, stroke: Int = 0, click: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 16f; setTextColor(fg); typeface = Typeface.DEFAULT_BOLD
        background = rounded(bg, 14, stroke); minHeight = dp(52); stateListAnimator = null
        layoutParams = lp(10); setOnClickListener { click() }
    }
    private fun section(t: String) = tv(t, 13f, Ui.soft, true).apply { letterSpacing = 0.02f; setPadding(dp(4), dp(20), 0, dp(2)) }

    private fun build() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(14), dp(18), dp(40)); setBackgroundColor(Ui.bg) }
        // หัว
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), 0, 0, 0)
            addView(android.widget.ImageView(this@MainActivity).apply { setImageResource(R.drawable.logo); layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)) })
            addView(tv("PhoneMic", 24f, Ui.ink, true).apply { setPadding(dp(10), 0, dp(8), 0) })
            addView(tv("v" + Proto.VERSION, 13f, Ui.faint))
        })
        // แถบเวอร์ชันใหม่
        updBox = card().apply { background = rounded(Ui.blueSoft, 18); visibility = View.GONE; elevation = 0f }
        updT = tv("", 15f, Color.rgb(30, 64, 175), true); updBox.addView(updT)
        updBox.addView(btn("โหลดเวอร์ชันใหม่", Ui.blue, Color.WHITE) { openPage() })
        root.addView(updBox)

        // การ์ดหลัก: ปุ่มไมค์วงกลม
        val hero = card(14).apply { gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(18), dp(10), dp(18), dp(20)) }
        micBtn = MicButton(this).apply { layoutParams = LinearLayout.LayoutParams(dp(210), dp(210)); setOnClickListener { onMain() }; isClickable = true }
        hero.addView(micBtn)
        statusT = tv("", 21f, Ui.ink, true).apply { gravity = Gravity.CENTER }
        detailT = tv("", 14.5f, Ui.soft).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) }
        hero.addView(statusT, lp()); hero.addView(detailT, lp())
        meter = MeterView(this).apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)).apply { topMargin = dp(14) } }
        hero.addView(meter)
        muteBtn = btn("ปิดเสียงชั่วคราว", Ui.gray, Ui.ink) { MicService.toggleMute(this) }
        hero.addView(muteBtn)
        hintT = tv("", 13f, Ui.faint).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) }
        hero.addView(hintT, lp())
        root.addView(hero)

        // คอมของฉัน
        root.addView(section("ส่งเสียงไปที่คอม"))
        pcBox = card(6); root.addView(pcBox)
        nearBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(nearBox)
        root.addView(btn("+  เพิ่มคอม", Ui.card, Ui.blue, Ui.line) { addPcDialog() }.apply { layoutParams = lp(12) })

        // ตั้งค่า
        root.addView(section("ตั้งค่า"))
        val set = card(6)
        set.addView(Switch(this).apply {
            text = "ตัดเสียงรบกวน / เสียงก้อง"; textSize = 16f; setTextColor(Ui.ink); isChecked = store.cleanVoice
            setOnCheckedChangeListener { _: CompoundButton, c: Boolean -> store.cleanVoice = c; MicService.restartRecorder = true }
        })
        set.addView(tv("แนะนำเปิดไว้ตอนคุยหรือสั่งงานด้วยเสียง", 13f, Ui.faint))
        val gainT = tv("ความดังไมค์  ${store.gainPct}%", 16f, Ui.ink).apply { setPadding(0, dp(16), 0, 0) }
        set.addView(gainT)
        set.addView(SeekBar(this).apply {
            max = 250; progress = store.gainPct - 50; setPadding(dp(4), dp(10), dp(4), dp(4))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { store.gainPct = p + 50; gainT.text = "ความดังไมค์  ${p + 50}%" }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })
        root.addView(set)

        // ช่วยเหลือ
        root.addView(section("ช่วยเหลือ"))
        val help = card(6)
        usbHelp = tv("1. เสียบสายมือถือกับคอม\n2. ตั้งค่ามือถือ → การเชื่อมต่อ → ฮอตสปอตและการปล่อยสัญญาณ → เปิด \"USB tethering\"\n3. แตะปุ่มไมค์ — ไม่ต้องมี Wi-Fi หรือเน็ต", 14f, Ui.soft).apply { visibility = View.GONE; setPadding(0, dp(6), 0, dp(6)) }
        help.addView(tv("ใช้สาย USB (ไม่ต้องมี Wi-Fi)  ▾", 16f, Ui.ink).apply { setPadding(0, dp(6), 0, dp(6)); setOnClickListener { usbHelp.visibility = if (usbHelp.visibility == View.GONE) View.VISIBLE else View.GONE } })
        help.addView(usbHelp)
        help.addView(View(this).apply { setBackgroundColor(Ui.line); layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { topMargin = dp(8); bottomMargin = dp(8) } })
        help.addView(tv("โหลดโปรแกรม PhoneMic ฝั่งคอม (Windows)  ›", 16f, Ui.blue).apply { setPadding(0, dp(6), 0, dp(6)); setOnClickListener { openPage() } })
        help.addView(View(this).apply { setBackgroundColor(Ui.line); layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { topMargin = dp(8); bottomMargin = dp(8) } })
        updCheckT = tv("เช็กอัปเดต (เครื่องนี้ v${Proto.VERSION})  ›", 16f, Ui.blue).apply { setPadding(0, dp(6), 0, dp(6)); setOnClickListener { checkUpdate(true) } }
        help.addView(updCheckT)
        root.addView(help)
        setContentView(ScrollView(this).apply { addView(root); setBackgroundColor(Ui.bg) })
    }
    private fun openPage() { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://arak99.github.io/kumremote/mic/"))) } catch (_: Exception) {} }

    override fun onResume() { super.onResume(); visible = true; tick(); nearLoop(); checkUpdate() }
    override fun onPause() { super.onPause(); visible = false }

    private fun tick() {
        if (!visible) return
        val pc = store.selectedPc()
        val st: String; val det: String; val color: Int; val hint: String
        when {
            MicState.running && MicState.paused -> { st = "พักไว้ชั่วคราว"; det = "${MicState.pauseWhy.ifEmpty { "แอปอื่นในมือถือกำลังใช้ไมค์" }} — ให้แอปนั้นใช้ก่อน เลิกใช้แล้วจะส่งให้คอมต่อเอง"; color = Ui.amber; hint = "" }
            MicState.running && MicState.muted -> { st = "ปิดเสียงอยู่"; det = "คอมไม่ได้ยิน — แตะ \"เปิดเสียง\" ด้านล่าง"; color = Ui.amber; hint = "แตะปุ่มไมค์เพื่อหยุด" }
            MicState.running && MicState.connected -> { st = "${pc?.name ?: "คอม"} ได้ยินแล้ว"; det = MicState.detail; color = Ui.green; hint = "แตะปุ่มไมค์เพื่อหยุด · ปิดจอได้ ไมค์ยังทำงาน" }
            MicState.running -> { st = MicState.status; det = MicState.detail; color = Ui.ink; hint = "แตะปุ่มไมค์เพื่อยกเลิก" }
            MicState.stopReason != null -> { st = "ไมค์หยุดแล้ว"; det = MicState.stopReason!!; color = Ui.red; hint = "แตะปุ่มไมค์เพื่อลองใหม่" }
            pc == null -> { st = "ยังไม่ได้เพิ่มคอม"; det = "1. เปิดโปรแกรม PhoneMic บนคอม\n2. แตะ \"+ เพิ่มคอม\" ด้านล่าง"; color = Ui.ink; hint = "" }
            else -> { st = "แตะเพื่อเปิดไมค์ให้คอม"; det = "จะส่งเสียงไปที่ ${pc.name}"; color = Ui.ink; hint = "" }
        }
        statusT.text = st; statusT.setTextColor(color)
        detailT.text = det; detailT.visibility = if (det.isEmpty()) View.GONE else View.VISIBLE
        hintT.text = hint; hintT.visibility = if (hint.isEmpty()) View.GONE else View.VISIBLE
        micBtn.fill = when {
            MicState.running && (MicState.paused || MicState.muted) -> Color.rgb(217, 119, 6)
            MicState.running && MicState.connected -> Ui.red
            MicState.running -> Color.rgb(148, 163, 184)
            pc == null -> Color.rgb(203, 208, 216)
            else -> Ui.green
        }
        val live = MicState.running && MicState.connected && !MicState.muted && !MicState.paused
        micBtn.glow = live; micBtn.level = MicState.level
        meter.active = live; meter.push(if (live) MicState.level else 0f)
        meter.visibility = if (MicState.running) View.VISIBLE else View.GONE
        muteBtn.visibility = if (MicState.running && MicState.connected) View.VISIBLE else View.GONE
        muteBtn.text = if (MicState.muted) "เปิดเสียง" else "ปิดเสียงชั่วคราว"
        val key = store.pcs.joinToString { it.pc + it.name } + "|" + store.selected + "|" + MicState.running
        if (key != pcsShown) { pcsShown = key; fillPcs() }
        val nk = near.joinToString { it.pc + it.name } + "|" + store.pcs.joinToString { it.pc }
        if (nk != nearShown) { nearShown = nk; fillNear() }
        h.postDelayed({ tick() }, 60)
    }

    private fun fillPcs() {
        pcBox.removeAllViews()
        val pcs = store.pcs; val sel = store.selected
        if (pcs.isEmpty()) { pcBox.addView(tv("ยังไม่มีคอม — แตะ \"+ เพิ่มคอม\"", 15f, Ui.faint).apply { setPadding(0, dp(4), 0, dp(4)) }); return }
        pcs.forEachIndexed { i, p ->
            val isSel = p.pc == sel
            if (i > 0) pcBox.addView(View(this).apply { setBackgroundColor(Ui.line); layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)) })
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, dp(8))
                setOnClickListener {
                    if (MicState.running && !isSel) { Toast.makeText(this@MainActivity, "หยุดไมค์ก่อน แล้วค่อยเลือกคอมเครื่องอื่น", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                    store.selected = p.pc; MicState.stopReason = null
                }
            }
            r.addView(View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (isSel) Ui.green else Color.TRANSPARENT); setStroke(dp(2), if (isSel) Ui.green else Ui.faint) }; layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { rightMargin = dp(14) } })
            r.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(tv(p.name, 17f, Ui.ink, isSel))
                addView(tv(if (isSel) "ส่งเสียงไปเครื่องนี้" else "แตะเพื่อเลือก", 12.5f, if (isSel) Ui.greenDark else Ui.faint))
            })
            r.addView(Button(this).apply {
                text = "ลบ"; isAllCaps = false; textSize = 14f; setTextColor(Ui.red); background = rounded(Ui.card, 10, Color.rgb(252, 202, 202)); minHeight = dp(36); minimumHeight = dp(36); stateListAnimator = null
                setPadding(dp(14), 0, dp(14), 0)
                setOnClickListener {
                    AlertDialog.Builder(this@MainActivity).setMessage("ลบ \"${p.name}\" ออกจากรายชื่อ?")
                        .setPositiveButton("ลบ") { _, _ -> if (MicState.running && isSel) MicService.stop(this@MainActivity); store.remove(p.pc) }
                        .setNegativeButton("ไม่ลบ", null).show()
                }
            })
            pcBox.addView(r)
        }
    }

    /** คอมใกล้ๆ ที่ยังไม่ได้เพิ่ม → ขึ้นเป็นแถบให้แตะเพิ่มได้เลย */
    private fun fillNear() {
        nearBox.removeAllViews()
        val known = store.pcs.map { it.pc }.toSet()
        for (f in near.filter { it.pc !in known }) {
            nearBox.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(12), dp(12), dp(12))
                background = rounded(Ui.blueSoft, 16); layoutParams = lp(10)
                addView(tv("เจอคอมใกล้ๆ: ${f.name}", 15f, Color.rgb(30, 64, 175), true).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
                addView(Button(this@MainActivity).apply { text = "เพิ่ม"; isAllCaps = false; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD; background = rounded(Ui.blue, 10); minHeight = dp(38); minimumHeight = dp(38); stateListAnimator = null; setOnClickListener { pairNear(f) } })
            })
        }
    }

    private fun addPcDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(8), dp(22), dp(4)) }
        box.addView(tv("เปิดโปรแกรม PhoneMic บนคอมก่อน แล้วเลือกวิธีไหนก็ได้", 14f, Ui.soft))
        lateinit var d: AlertDialog
        box.addView(btn("สแกน QR บนจอคอม", Ui.blue, Color.WHITE) { d.dismiss(); scan() })
        box.addView(btn("พิมพ์รหัส 6 หลัก", Ui.card, Ui.blue, Ui.line) { d.dismiss(); askCode() })
        val known = store.pcs.map { it.pc }.toSet()
        val fresh = near.filter { it.pc !in known }
        box.addView(tv(if (fresh.isEmpty()) "คอมที่อยู่ Wi-Fi / สาย USB เดียวกันจะขึ้นที่นี่ให้แตะเลือก (ยังไม่เจอ)" else "หรือแตะคอมที่อยู่ใกล้:", 13f, Ui.faint).apply { setPadding(0, dp(14), 0, 0) })
        for (f in fresh) box.addView(btn(f.name, Ui.gray, Ui.ink) { d.dismiss(); pairNear(f) })
        d = AlertDialog.Builder(this).setTitle("เพิ่มคอม").setView(box).setNegativeButton("ปิด", null).create()
        d.show()
    }

    /** ถามหน้าเว็บว่ามีเวอร์ชันใหม่ไหม (ไม่เกินชั่วโมงละครั้ง) */
    private fun checkUpdate(manual: Boolean = false) {
        if (!manual && System.currentTimeMillis() - lastUpdCheck < 3600_000) return
        lastUpdCheck = System.currentTimeMillis()
        if (manual) updCheckT.text = "กำลังเช็ก…"
        Thread {
            var v: String? = null
            try {
                Net.http.newCall(okhttp3.Request.Builder().url("https://arak99.github.io/kumremote/mic/version.json?t=" + System.currentTimeMillis()).build()).execute().use { r ->
                    v = JSONObject(r.body?.string() ?: "{}").optString("android")
                }
            } catch (_: Exception) {}
            h.post {
                val nv = v
                if (nv != null && newer(nv, Proto.VERSION)) { updT.text = "มีแอปเวอร์ชันใหม่ v$nv (เครื่องนี้ v${Proto.VERSION})"; updBox.visibility = View.VISIBLE }
                if (manual) {
                    updCheckT.text = "เช็กอัปเดต (เครื่องนี้ v${Proto.VERSION})  ›"
                    Toast.makeText(this, when { nv == null -> "เช็กไม่ได้ — ไม่มีเน็ต"; newer(nv, Proto.VERSION) -> "มีรุ่นใหม่ v$nv — กดแถบสีฟ้าด้านบน"; else -> "✓ เป็นรุ่นล่าสุดแล้ว (v${Proto.VERSION})" }, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }
    private fun newer(a: String, b: String): Boolean {
        val x = a.split(".").map { it.toIntOrNull() ?: 0 }; val y = b.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) { val p = x.getOrElse(i) { 0 }; val q = y.getOrElse(i) { 0 }; if (p != q) return p > q }
        return false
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
            else Toast.makeText(this, "ต้องอนุญาตให้ใช้ไมค์ก่อน ถึงจะส่งเสียงให้คอมได้", Toast.LENGTH_LONG).show()
        }
    }

    // ---------- เพิ่มคอม ----------
    private fun added(p: PcInfo) {
        store.upsert(p); MicState.stopReason = null
        Toast.makeText(this, "เพิ่ม ${p.name} แล้ว — แตะปุ่มไมค์ได้เลย", Toast.LENGTH_LONG).show()
    }

    private fun scan() {
        val opts = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        try {
            GmsBarcodeScanning.getClient(this, opts).startScan()
                .addOnSuccessListener { code -> onScanned(code.rawValue) }
                .addOnFailureListener { e -> Toast.makeText(this, "เปิดตัวสแกนไม่ได้ (${e.message}) — ใช้ \"พิมพ์รหัส\" แทนได้", Toast.LENGTH_LONG).show() }
        } catch (e: Exception) {
            Toast.makeText(this, "มือถือนี้ไม่มีตัวสแกนของ Google — ใช้ \"พิมพ์รหัส\" แทนได้", Toast.LENGTH_LONG).show()
        }
    }
    private fun onScanned(c: String?) {
        if (c == null) return
        val p = Proto.parseQr(c)
        if (p == null) Toast.makeText(this, "QR นี้ไม่ใช่ของ PhoneMic", Toast.LENGTH_LONG).show() else added(p)
    }

    private fun askCode() {
        val e = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; hint = "รหัส 6 หลักบนจอคอม"; textSize = 24f; gravity = Gravity.CENTER }
        val d = AlertDialog.Builder(this).setTitle("พิมพ์รหัสจากจอคอม").setView(e)
            .setPositiveButton("ต่อ", null).setNegativeButton("ยกเลิก", null).create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val code = e.text.toString().filter { it.isDigit() }
                if (code.length != 6) { e.error = "ต้องเป็นตัวเลข 6 หลัก"; return@setOnClickListener }
                it.isEnabled = false; d.setTitle("กำลังหา…")
                Thread {
                    val (p, err) = Net.lookupCode(code)
                    h.post { if (p != null) { d.dismiss(); added(p) } else { it.isEnabled = true; d.setTitle("พิมพ์รหัสจากจอคอม"); e.error = err } }
                }.start()
            }
        }
        d.show()
        e.requestFocus(); d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    }

    private fun pairNear(f: Net.Found) {
        val d = AlertDialog.Builder(this).setTitle("ขอต่อ ${f.name}").setMessage("ที่คอมจะมีหน้าต่างถามว่าอนุญาตไหม — กด \"อนุญาต\" ที่คอม").setNegativeButton("ยกเลิก", null).show()
        Thread {
            var msg: String? = null; var p: PcInfo? = null
            try {
                val l = TcpLink(this, f.ip, f.port, 2000)
                val r = Handshake.run(l, store, null, true); l.close()
                if (r.ok && r.welcome != null) p = r.welcome.also { if (it.ips.isEmpty()) it.ips = listOf(f.ip) } else msg = r.msg ?: "ต่อไม่ได้"
            } catch (e: Exception) { msg = "ต่อ ${f.name} ไม่ได้" }
            h.post { if (d.isShowing) d.dismiss(); if (p != null) added(p) else Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }
        }.start()
    }
}
