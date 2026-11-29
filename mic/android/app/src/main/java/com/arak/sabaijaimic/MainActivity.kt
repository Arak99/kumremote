// ไมค์มือถือ v1.0 — หน้าจอแอป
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
    private lateinit var statusT: TextView; private lateinit var detailT: TextView; private lateinit var meter: ProgressBar
    private lateinit var mainBtn: Button; private lateinit var muteBtn: Button
    private lateinit var pcList: LinearLayout; private lateinit var nearList: LinearLayout; private lateinit var nearT: TextView
    private var visible = false; private var pendingStart = false
    @Volatile private var near: List<Net.Found> = emptyList()
    private var nearShown = ""; private var pcsShown = ""
    private lateinit var updBox: LinearLayout; private lateinit var updT: TextView
    private var lastUpdCheck = 0L

    private val green = Color.rgb(22, 163, 74); private val ink = Color.rgb(30, 30, 40); private val soft = Color.rgb(100, 100, 115)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = Store(this)
        window.statusBarColor = Color.WHITE
        if (Build.VERSION.SDK_INT >= 23) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        build()
    }

    private fun tv(t: String, size: Float, color: Int = ink, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
    }
    private fun card(bg: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14))
        background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(bg) }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) }
    }
    private fun btn(t: String, bg: Int, fg: Int = Color.WHITE, big: Boolean = false, click: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = if (big) 20f else 16f; setTextColor(fg)
        background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(bg) }
        minHeight = dp(if (big) 68 else 52)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) }
        setOnClickListener { click() }
    }

    private fun build() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(18), dp(18), dp(40)); setBackgroundColor(Color.WHITE) }
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(tv("🎤 ไมค์มือถือ", 24f, ink, true))
            addView(tv("  v" + Proto.VERSION, 13f, soft))
        })
        // แถบมีเวอร์ชันใหม่ (ซ่อนไว้ก่อน)
        updBox = card(Color.rgb(219, 234, 254)).apply { visibility = View.GONE }
        updT = tv("", 15f, Color.rgb(30, 64, 175), true)
        updBox.addView(updT)
        updBox.addView(btn("โหลดเวอร์ชันใหม่", Color.rgb(37, 99, 235)) {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://arak99.github.io/kumremote/mic/"))) } catch (_: Exception) {}
        })
        root.addView(updBox)
        // สถานะ
        val st = card(Color.rgb(244, 246, 250))
        statusT = tv("", 19f, ink, true); detailT = tv("", 14f, soft)
        meter = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(14)).apply { topMargin = dp(10) }
            progressTintList = android.content.res.ColorStateList.valueOf(green)
        }
        st.addView(statusT); st.addView(detailT); st.addView(meter)
        root.addView(st)
        mainBtn = btn("เปิดไมค์ให้คอม", green, big = true) { onMain() }
        muteBtn = btn("ปิดเสียงชั่วคราว", Color.rgb(241, 245, 249), ink) { MicService.toggleMute(this) }
        root.addView(mainBtn); root.addView(muteBtn)

        // คอมของฉัน
        root.addView(tv("คอมที่จะส่งเสียงไป", 18f, ink, true).apply { setPadding(0, dp(22), 0, 0) })
        pcList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(pcList)

        // เพิ่มคอม
        root.addView(tv("เพิ่มคอม", 18f, ink, true).apply { setPadding(0, dp(22), 0, 0) })
        root.addView(tv("เปิดโปรแกรม \"ไมค์มือถือ\" บนคอมก่อน แล้วเลือกวิธีไหนก็ได้", 14f, soft))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val b1 = btn("📷 สแกน QR", Color.rgb(37, 99, 235)) { scan() }
        val b2 = btn("🔢 พิมพ์รหัส", Color.rgb(37, 99, 235)) { askCode() }
        b1.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { topMargin = dp(10); rightMargin = dp(6) }
        b2.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { topMargin = dp(10); leftMargin = dp(6) }
        row.addView(b1); row.addView(b2); root.addView(row)
        nearT = tv("คอมที่อยู่ใกล้ (Wi-Fi / สาย USB / ฮอตสปอตเดียวกัน): กำลังหา…", 14f, soft).apply { setPadding(0, dp(14), 0, 0) }
        root.addView(nearT)
        nearList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(nearList)

        // ตัวเลือก
        root.addView(tv("ตัวเลือก", 18f, ink, true).apply { setPadding(0, dp(22), 0, 0) })
        root.addView(Switch(this).apply {
            text = "ตัดเสียงรบกวน / เสียงก้อง (แนะนำตอนคุยหรือสั่งงานด้วยเสียง)"; textSize = 15f; isChecked = store.cleanVoice
            setPadding(0, dp(8), 0, dp(8))
            setOnCheckedChangeListener { _: CompoundButton, c: Boolean -> store.cleanVoice = c; MicService.restartRecorder = true }
        })
        val gainT = tv("ความดังไมค์: ${store.gainPct}%", 15f)
        root.addView(gainT)
        root.addView(SeekBar(this).apply {
            max = 250; progress = store.gainPct - 50
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { store.gainPct = p + 50; gainT.text = "ความดังไมค์: ${p + 50}%" }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })
        root.addView(tv("ใช้สาย USB (ไม่ต้องมี Wi-Fi/เน็ต): เสียบสายกับคอม → ตั้งค่ามือถือ → การเชื่อมต่อ → ฮอตสปอตและการปล่อยสัญญาณ → เปิด \"USB tethering\"\n\nโปรแกรมฝั่งคอม (Windows): arak99.github.io/kumremote/mic", 13f, soft).apply { setPadding(0, dp(18), 0, 0) })
        root.addView(btn("เปิดหน้าโหลดโปรแกรมคอม", Color.rgb(241, 245, 249), ink) {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://arak99.github.io/kumremote/mic/"))) } catch (_: Exception) {}
        })
        setContentView(ScrollView(this).apply { addView(root); setBackgroundColor(Color.WHITE) })
    }

    override fun onResume() {
        super.onResume(); visible = true; tick(); nearLoop(); checkUpdate()
    }
    override fun onPause() { super.onPause(); visible = false }

    private fun tick() {
        if (!visible) return
        val pc = store.selectedPc()
        statusT.text = when {
            MicState.running -> MicState.status
            MicState.stopReason != null -> "⚠️ " + MicState.stopReason
            pc == null -> "ยังไม่มีคอม — เพิ่มคอมด้านล่างก่อน"
            else -> "ไมค์ปิดอยู่"
        }
        statusT.setTextColor(if (MicState.running && MicState.paused) Color.rgb(180, 83, 9) else if (MicState.connected && !MicState.muted) green else if (MicState.stopReason != null && !MicState.running) Color.rgb(185, 28, 28) else ink)
        if (MicState.running && MicState.paused) statusT.text = "⏸️ พักไว้ชั่วคราว"
        detailT.text = if (MicState.running && MicState.paused) "แอปอื่นในมือถือกำลังใช้ไมค์อยู่ — เลิกใช้เมื่อไหร่จะส่งให้คอมต่อเอง"
            else if (MicState.running) (if (MicState.muted) "ปิดเสียงชั่วคราวอยู่ — คอมไม่ได้ยิน" else MicState.detail) else if (pc != null) "จะส่งเสียงไป: ${pc.name}" else ""
        detailT.visibility = if (detailT.text.isNullOrEmpty()) View.GONE else View.VISIBLE
        meter.progress = (MicState.level * 160).toInt().coerceAtMost(100)
        mainBtn.text = if (MicState.running) "หยุดไมค์" else "เปิดไมค์ให้คอม"
        (mainBtn.background as GradientDrawable).setColor(if (MicState.running) Color.rgb(220, 38, 38) else green)
        mainBtn.isEnabled = MicState.running || pc != null
        mainBtn.alpha = if (mainBtn.isEnabled) 1f else 0.5f
        muteBtn.visibility = if (MicState.running) View.VISIBLE else View.GONE
        muteBtn.text = if (MicState.muted) "🔊 เปิดเสียง" else "🔇 ปิดเสียงชั่วคราว"
        // รายชื่อคอม
        val key = store.pcs.joinToString { it.pc + it.name } + "|" + store.selected
        if (key != pcsShown) { pcsShown = key; fillPcs() }
        val nk = near.joinToString { it.pc + it.name } + "|" + store.pcs.joinToString { it.pc }
        if (nk != nearShown) { nearShown = nk; fillNear() }
        h.postDelayed({ tick() }, 150)
    }

    private fun fillPcs() {
        pcList.removeAllViews()
        val pcs = store.pcs; val sel = store.selected
        if (pcs.isEmpty()) { pcList.addView(tv("ยังไม่มี — เพิ่มคอมด้านล่าง", 15f, soft).apply { setPadding(0, dp(6), 0, 0) }); return }
        for (p in pcs) {
            val isSel = p.pc == sel
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(10), dp(8), dp(10))
                background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(if (isSel) Color.rgb(220, 252, 231) else Color.rgb(244, 246, 250)); if (isSel) setStroke(dp(2), green) }
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
                setOnClickListener {
                    if (MicState.running && !isSel) { Toast.makeText(this@MainActivity, "หยุดไมค์ก่อน แล้วค่อยเลือกคอมเครื่องอื่น", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                    store.selected = p.pc; MicState.stopReason = null
                }
            }
            r.addView(tv((if (isSel) "✓ " else "") + "💻 " + p.name, 17f, ink, isSel).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
            r.addView(Button(this).apply {
                text = "ลบ"; isAllCaps = false; setTextColor(Color.rgb(185, 28, 28)); background = null
                setOnClickListener {
                    AlertDialog.Builder(this@MainActivity).setMessage("ลบ \"${p.name}\" ออกจากรายชื่อ?")
                        .setPositiveButton("ลบ") { _, _ -> if (MicState.running && isSel) MicService.stop(this@MainActivity); store.remove(p.pc) }
                        .setNegativeButton("ไม่ลบ", null).show()
                }
            })
            pcList.addView(r)
        }
    }

    private fun fillNear() {
        nearList.removeAllViews()
        val known = store.pcs.map { it.pc }.toSet()
        val fresh = near.filter { it.pc !in known }
        nearT.text = when {
            near.isEmpty() -> "คอมที่อยู่ใกล้ (Wi-Fi / สาย USB / ฮอตสปอตเดียวกัน): ยังไม่เจอ"
            fresh.isEmpty() -> "คอมที่อยู่ใกล้: เจอแล้ว (อยู่ในรายชื่อด้านบนแล้ว)"
            else -> "คอมที่อยู่ใกล้ — แตะเพื่อเพิ่ม (คนที่คอมต้องกด \"อนุญาต\"):"
        }
        for (f in fresh) nearList.addView(btn("💻 ${f.name}  ➕", Color.rgb(241, 245, 249), ink) { pairNear(f) })
    }

    /** ถามหน้าเว็บว่ามีเวอร์ชันใหม่ไหม (ไม่เกินชั่วโมงละครั้ง) */
    private fun checkUpdate() {
        if (System.currentTimeMillis() - lastUpdCheck < 3600_000) return
        lastUpdCheck = System.currentTimeMillis()
        Thread {
            try {
                Net.http.newCall(okhttp3.Request.Builder().url("https://arak99.github.io/kumremote/mic/version.json?t=" + System.currentTimeMillis()).build()).execute().use { r ->
                    val v = JSONObject(r.body?.string() ?: "{}").optString("android")
                    if (newer(v, Proto.VERSION)) h.post { updT.text = "มีแอปเวอร์ชันใหม่ v$v (เครื่องนี้ v${Proto.VERSION})"; updBox.visibility = View.VISIBLE }
                }
            } catch (_: Exception) {}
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
        Toast.makeText(this, "เพิ่ม ${p.name} แล้ว — แตะ \"เปิดไมค์ให้คอม\" ได้เลย", Toast.LENGTH_LONG).show()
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
        if (p == null) Toast.makeText(this, "QR นี้ไม่ใช่ของโปรแกรมไมค์มือถือ", Toast.LENGTH_LONG).show() else added(p)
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
