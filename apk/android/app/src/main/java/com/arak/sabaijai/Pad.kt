// Sabaijai v3.8 — ทัชแพดในแอป (เดิมเปิดหน้าเว็บของ KumPad ในเบราว์เซอร์)
//   ต่อตรงไปที่ KumPad บนคอมร้าน (พอร์ต 8790 · WebSocket /ws?k=รหัส) ด้วยคำสั่งชุดเดิม: m dx dy · c l|r · d l / u l · w n · h n · t ข้อความ · k enter|back
//   เขียนตัวต่อเอง (ไม่ใช้ okhttp) เพราะแอปตั้งไว้ให้ใช้ https อย่างเดียว ไม่ต้องไปผ่อนกฎนั้นทั้งแอปเพื่อเน็ตในร้าน
package com.arak.sabaijai

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import java.io.DataInputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.hypot

/** สายต่อไปทัชแพดของคอม: ต่อเอง ต่อใหม่เองเมื่อหลุด · state: connecting | on | retry | badkey */
class PadLink(private val at: At, private val onState: (String) -> Unit) {
    class At(val host: String, val port: Int, val key: String)
    companion object {
        fun parse(url: String): At? = Regex("^http://(\\d{1,3}(?:\\.\\d{1,3}){3}):(\\d{2,5})/\\?k=([0-9a-f]+)$").find(url.trim())?.let { At(it.groupValues[1], it.groupValues[2].toInt(), it.groupValues[3]) }
        private fun num(ip: ByteArray) = ip.fold(0L) { s, b -> (s shl 8) or (b.toLong() and 0xff) }
        /** ไอพีสองตัวอยู่เน็ตวงเดียวกันไหม (prefix = ความยาวเลขวง เช่น 24) */
        fun inNet(a: ByteArray, b: ByteArray, prefix: Int): Boolean { val p = prefix.coerceIn(1, 32); val m = (0xffffffffL shl (32 - p)) and 0xffffffffL; return (num(a) and m) == (num(b) and m) }
        /** มือถืออยู่เน็ตวงเดียวกับคอมไหม (ถามจากการ์ดเน็ตในเครื่อง ไม่ต้องขอสิทธิ์) · อ่านไม่ได้ = ให้ลองต่อ */
        fun sameNet(host: String): Boolean = try {
            val h = host.split(".").map { it.toInt().toByte() }.toByteArray()
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.flatMap { it.interfaceAddresses }.any { val i = it.address; i is Inet4Address && it.networkPrefixLength in 8..30 && inNet(i.address, h, it.networkPrefixLength.toInt()) }
        } catch (_: Exception) { true }
        /** ห่อข้อความเป็นเฟรม WebSocket (จากมือถือต้องสลับบิตด้วย mask เสมอ) */
        fun frame(op: Int, data: ByteArray, mask: ByteArray): ByteArray {
            val n = data.size; val head = if (n < 126) byteArrayOf((0x80 or op).toByte(), (0x80 or n).toByte()) else byteArrayOf((0x80 or op).toByte(), (0x80 or 126).toByte(), (n shr 8).toByte(), n.toByte())
            return head + mask + ByteArray(n) { (data[it].toInt() xor mask[it % 4].toInt()).toByte() }
        }
        private const val BYE = "\u0000bye"
    }
    private val q = LinkedBlockingQueue<String>()
    @Volatile private var stopped = false; @Volatile var open = false; private set
    @Volatile private var sock: Socket? = null
    /** ปุ่มซ้ายค้างอยู่ที่คอม → หลุดแล้วต่อใหม่ต้องปล่อยให้ (ไม่งั้นเมาส์คอมค้าง) */
    @Volatile var held = false
    private val rnd = java.util.Random()

    fun start() = Thread({ loop() }, "pad").apply { isDaemon = true }.start()
    /** ต่อไม่ติด = ไม่เก็บไว้ส่งย้อนหลัง (กลับมาแล้วเมาส์จะได้ไม่วิ่งเอง) · บอกว่าส่งได้ไหม */
    fun send(m: String): Boolean { if (!open) return false; if (m == "d l") held = true; if (m == "u l") held = false; q.offer(m); return true }
    fun stop() { stopped = true; if (open) { if (held) { held = false; q.offer("u l") }; q.offer(BYE) } else try { sock?.close() } catch (_: Exception) {} }

    private fun loop() {
        var tries = 0
        while (!stopped) {
            if (tries == 0) onState("connecting")
            var why = "retry"
            try {
                val s = Socket(); sock = s
                s.use {
                    s.tcpNoDelay = true; s.connect(InetSocketAddress(at.host, at.port), 3000); s.soTimeout = 5000
                    val out = s.getOutputStream(); val inp = DataInputStream(s.getInputStream().buffered())
                    val k = android.util.Base64.encodeToString(ByteArray(16).also { rnd.nextBytes(it) }, android.util.Base64.NO_WRAP)
                    out.write("GET /ws?k=${at.key} HTTP/1.1\r\nHost: ${at.host}:${at.port}\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: $k\r\nSec-WebSocket-Version: 13\r\n\r\n".toByteArray()); out.flush()
                    val head = StringBuilder(); while (!head.endsWith("\r\n\r\n") && head.length < 4096) { val c = inp.read(); if (c < 0) break; head.append(c.toChar()) }
                    val code = head.split(" ").getOrNull(1)
                    if (code == "403") { why = "badkey"; throw java.io.IOException("403") }
                    if (code != "101") throw java.io.IOException("no upgrade")
                    q.clear(); s.soTimeout = 13000; open = true; tries = 0; onState("on")
                    if (held) { held = false; q.offer("u l") }
                    if (stopped) q.offer(BYE)
                    Thread({ try { while (true) if (!readOne(inp, out)) break } catch (_: Exception) {}; open = false; try { s.close() } catch (_: Exception) {}; q.offer("") }, "pad-in").apply { isDaemon = true }.start()
                    // ถามคอมทุก 4 วิว่ายังอยู่ไหม แม้กำลังลากนิ้วอยู่ (คอมไม่ตอบอะไรตอนรับคำสั่ง ถ้าไม่ถามจะนึกว่าหลุดทั้งที่ใช้อยู่) · เน็ตหลุดจะรู้ใน ~13 วิ
                    var ask = System.nanoTime()
                    while (open) {
                        val left = 4000 - (System.nanoTime() - ask) / 1_000_000
                        val m = (if (left > 0) q.poll(left, TimeUnit.MILLISECONDS) else null) ?: "ping".also { ask = System.nanoTime() }
                        if (!open || m == "") break
                        if (m == BYE) { write(out, 8, ByteArray(0)); break }
                        write(out, 1, m.toByteArray())
                    }
                }
            } catch (_: Exception) {}
            open = false; sock = null
            if (stopped) break
            tries++; onState(why)
            var left = minOf(5000L, 700L * tries); while (left > 0 && !stopped) { Thread.sleep(100); left -= 100 }
        }
    }
    @Synchronized private fun write(out: OutputStream, op: Int, d: ByteArray) { out.write(frame(op, d, ByteArray(4).also { rnd.nextBytes(it) })); out.flush() }
    /** อ่าน 1 เฟรมจากคอม (คอมตอบแค่ pong / ปิดสาย) — false = คอมปิดสาย */
    private fun readOne(i: DataInputStream, out: OutputStream): Boolean {
        val a = i.readUnsignedByte(); val b = i.readUnsignedByte(); var n = b and 0x7f
        if (n == 126) n = i.readUnsignedShort() else if (n == 127) return false
        val d = ByteArray(n); i.readFully(d)
        when (a and 0x0f) { 8 -> return false; 9 -> write(out, 10, d) }
        return true
    }
}

/** พื้นที่ลากนิ้ว: 1 นิ้ว = ขยับเมาส์ · แตะ = คลิก · 2 นิ้วแตะ = คลิกขวา · 2 นิ้วลาก = เลื่อนจอ · แตะค้างแล้วลาก = ลากของ (จังหวะเดียวกับหน้าเว็บเดิม) */
@SuppressLint("ViewConstructor")
class PadView(ctx: Context, private val sens: () -> Float, private val out: (String) -> Unit) : View(ctx) {
    var drag = false; set(v) { if (field != v) { field = v; invalidate(); onDrag?.invoke(v) } }
    var onDrag: ((Boolean) -> Unit)? = null
    var live = false; set(v) { if (field != v) { field = v; invalidate() } }
    private val d = resources.displayMetrics.density; private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val box = RectF()
    private var down = false; private var max = 0; private var moved = false; private var t0 = 0L; private var lt = 0L; private var lx = 0f; private var ly = 0f; private var sx = 0f; private var sy = 0f; private var holdDrag = false
    private var ax = 0f; private var ay = 0f; private var aw = 0f; private var ah = 0f; private var queued = false
    private val hold = Runnable { if (down && !moved && max == 1 && !drag) { holdDrag = true; drag = true; out("d l"); performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) } }
    init { isClickable = true }
    private fun flush() {
        queued = false; val l = ArrayList<String>(2)
        val ix = ax.toInt(); val iy = ay.toInt(); if (ix != 0 || iy != 0) { l += "m $ix $iy"; ax -= ix; ay -= iy }
        val iw = aw.toInt(); val ih = ah.toInt(); if (iw != 0) { l += "w $iw"; aw -= iw }; if (ih != 0) { l += "h $ih"; ah -= ih }
        if (l.isNotEmpty()) out(l.joinToString("\n"))
    }
    /** จุดกลางของนิ้วที่ยังแตะอยู่ (หน่วย dp) — skip = นิ้วที่กำลังยก */
    private fun mid(e: MotionEvent, skip: Int = -1): Pair<Float, Float> { var x = 0f; var y = 0f; var n = 0; for (i in 0 until e.pointerCount) if (i != skip) { x += e.getX(i); y += e.getY(i); n++ }; return x / n / d to y / n / d }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val (x, y) = mid(e); lx = x; ly = y; lt = e.eventTime
                if (e.actionMasked == MotionEvent.ACTION_DOWN) { down = true; max = 1; moved = false; holdDrag = false; t0 = e.eventTime; sx = x; sy = y; ax = 0f; ay = 0f; aw = 0f; ah = 0f }
                else { max = maxOf(max, e.pointerCount); sx = x; sy = y }
                removeCallbacks(hold); if (e.pointerCount == 1 && !drag) postDelayed(hold, 450)
            }
            MotionEvent.ACTION_MOVE -> if (down) {
                val (x, y) = mid(e); val dx = x - lx; val dy = y - ly; val dt = (e.eventTime - lt).coerceAtLeast(1); lx = x; ly = y; lt = e.eventTime
                if (abs(x - sx) + abs(y - sy) > 8) { if (!moved) { moved = true; removeCallbacks(hold) } }
                if (e.pointerCount >= 2) { aw += dy * 4; ah += -dx * 4 }
                else if (max == 1 || drag) { val v = hypot(dx, dy) / dt; val f = sens() * (1 + ((v - 0.25f).coerceAtLeast(0f) * 1.6f).coerceAtMost(2.5f)); ax += dx * f; ay += dy * f }
                if (!queued) { queued = true; postOnAnimation { flush() } }
            }
            // ยกนิ้วหนึ่งจากสองนิ้ว: จุดกลางเปลี่ยน → เริ่มวัดใหม่ เมาส์ไม่กระโดด
            MotionEvent.ACTION_POINTER_UP -> { val (x, y) = mid(e, e.actionIndex); lx = x; ly = y; lt = e.eventTime }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (down) {
                removeCallbacks(hold); if (queued) flush(); down = false; val ms = e.eventTime - t0; val up = e.actionMasked == MotionEvent.ACTION_UP
                if (holdDrag) { out("u l"); drag = false; holdDrag = false }
                else if (up && !moved && max == 1 && ms < 260) { out("c l"); performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
                else if (up && !moved && max >= 2 && ms < 350) { out("c r"); performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
            }
        }
        return true
    }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(hold) }
    override fun onDraw(c: Canvas) {
        val r = 22 * d; val w = (if (drag) 2.4f else 1.4f) * d; box.set(w / 2, w / 2, width - w / 2, height - w / 2)
        p.style = Paint.Style.FILL; p.color = Ui.card; c.drawRoundRect(box, r, r, p)
        if (drag) { p.color = Ui.accentSoft; c.drawRoundRect(box, r, r, p) }
        // จุดบางๆ ให้รู้ว่าเป็นพื้นที่ลากนิ้ว
        p.color = Ui.withAlpha(Ui.line, if (live) 150 else 70); val g = 28 * d; val nx = ((width - 40 * d) / g).toInt(); val ny = ((height - 40 * d) / g).toInt(); val ox = (width - nx * g) / 2; val oy = (height - ny * g) / 2
        for (i in 0..nx) for (j in 0..ny) c.drawCircle(ox + i * g, oy + j * g, 1.1f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = w; p.color = if (drag) Ui.act else if (live) Ui.withAlpha(Ui.accent, 150) else Ui.line; c.drawRoundRect(box, r, r, p)
    }
}

/** หน้าทัชแพดเต็มจอ: ทัชแพดใหญ่ · คลิกซ้าย/กดค้าง/คลิกขวา · พิมพ์ข้อความ · ความไว · แนวนอนได้ (ปุ่มอยู่ขวา) — ใช้สีเดียวกับแอป */
class PadUi(private val a: MainActivity) {
    companion object { @Volatile var live: PadUi? = null }
    private val t = L::t; private val h = Handler(Looper.getMainLooper())
    private var dlg: Dialog? = null; private var link: PadLink? = null; private var at: PadLink.At? = null
    private var state = "connecting"; private var seenOn = false
    private var stT: TextView? = null; private var dot: View? = null; private var msgT: TextView? = null; private var hintT: TextView? = null
    private var pad: PadView? = null; private var holdBtn: LinearLayout? = null; private var inp: EditText? = null; private var typed = ""
    private var land = false

    fun open(to: PadLink.At) {
        if (dlg?.isShowing == true) return
        at = to; live = this; seenOn = false; typed = ""
        val d = object : Dialog(a, if (Ui.dark) android.R.style.Theme_DeviceDefault_NoActionBar else android.R.style.Theme_DeviceDefault_Light_NoActionBar) {}; dlg = d
        d.window?.run {
            setBackgroundDrawable(ColorDrawable(Ui.bg)); addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            @Suppress("DEPRECATION") setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN)
            @Suppress("DEPRECATION") run { statusBarColor = Ui.bg; navigationBarColor = Ui.bg; decorView.systemUiVisibility = if (Ui.dark) 0 else (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or (if (android.os.Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)) }
        }
        val host = object : FrameLayout(a) {
            // หมุนจอ → จัดหน้าใหม่ (สายที่ต่ออยู่และข้อความที่พิมพ์ค้างยังอยู่)
            override fun onConfigurationChanged(c: android.content.res.Configuration) { super.onConfigurationChanged(c); val l = c.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE; if (l != land) { land = l; post { if (dlg === d) fill(this) } } }
        }.apply { fitsSystemWindows = true; setBackgroundColor(Ui.bg) }
        land = a.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        fill(host); d.setContentView(host)
        d.setOnDismissListener { release(); link?.stop(); link = null; dlg = null; live = null; pad = null; a.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        d.show(); d.window?.setLayout(-1, -1); connect()
    }
    private fun connect() { val to = at ?: return; link?.stop(); state = "connecting"; paint()
        lateinit var l: PadLink; l = PadLink(to) { s -> h.post { if (link === l) { state = s; if (s == "on") seenOn = true else pad?.drag = false; paint() } } }; link = l; l.start() }
    /** ออกจากแอปชั่วคราว = วางสาย · กลับมา = ต่อใหม่เอง */
    fun pause() { release(); link?.stop(); link = null }
    fun resume() { if (dlg?.isShowing == true && link == null) connect() }
    private fun release() { if (pad?.drag == true) { link?.send("u l"); pad?.drag = false } }
    private fun send(m: String) { link?.send(m) }

    private fun fill(host: FrameLayout) {
        typed = inp?.text?.toString() ?: typed; val wasDrag = pad?.drag == true; if (wasDrag) release()
        host.removeAllViews()
        // หัว: กลับ · ชื่อ · สถานะ · หมุนจอ
        val head = a.row().apply {
            addView(a.row().apply { gravity = Gravity.CENTER; isClickable = true; background = a.st("ready", 14); contentDescription = t("กลับไปหน้าคอมร้าน", "Back to the Shop PC page"); setOnClickListener { dlg?.dismiss() }
                addView(Ic(a, "chev", Ui.ink, 2.4f).apply { rotation = 180f }, a.wrap(20, 20)); addView(a.tv(t("กลับ", "Back"), 14.5f, Ui.ink, 500).apply { setSingleLine(); setPadding(a.dp(4), 0, a.dp(4), 0) }) }, a.wrap(84, 46))
            addView(a.col().apply { setPadding(a.dp(12), 0, a.dp(8), 0)
                addView(a.fit(a.tv(t("ทัชแพด", "Touchpad"), 18f, Ui.ink, 600), 12, 18), LinearLayout.LayoutParams(-1, a.dp(28)))
                addView(a.row().apply { dot = View(a); addView(dot, a.wrap(8, 8)); stT = a.fit(a.tv("", 13f, Ui.sub), 9, 13).apply { gravity = Gravity.CENTER_VERTICAL }; addView(stT, LinearLayout.LayoutParams(0, a.dp(20), 1f).apply { leftMargin = a.dp(6) }) })
            }, a.flex())
            addView(a.row().apply { gravity = Gravity.CENTER; isClickable = true; background = a.st("ready", 14); val l = if (land) t("แนวตั้ง", "Portrait") else t("แนวนอน", "Landscape"); contentDescription = if (land) t("หมุนจอเป็นแนวตั้ง", "Turn to portrait") else t("หมุนจอเป็นแนวนอน", "Turn to landscape"); setOnClickListener { turn() }
                addView(Ic(a, "restart", Ui.sub, 2.1f), a.wrap(18, 18)); addView(a.fit(a.tv(l, 14f, Ui.ink, 500), 9, 14).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, a.dp(26), 1f)); setPadding(a.dp(8), 0, a.dp(6), 0) }, a.wrap(104, 46))
        }
        val pv = PadView(a, { a.store.padSens }) { send(it) }.apply { contentDescription = t("ทัชแพด ลากนิ้วเพื่อขยับเมาส์", "Touchpad, drag to move the mouse"); onDrag = { paintHold() } }; pad = pv
        hintT = a.tv(t("ลาก 1 นิ้ว ขยับเมาส์ · แตะ คลิก\nแตะ 2 นิ้ว คลิกขวา · ลาก 2 นิ้ว เลื่อนจอ\nแตะค้างแล้วลาก ลากของ", "1 finger moves · tap clicks\n2-finger tap right-clicks · 2 fingers scroll\nHold, then drag to move things"), 12.5f, Ui.faint).apply { gravity = Gravity.CENTER }
        msgT = a.tv("", 15f, Ui.ink, 500).apply { gravity = Gravity.CENTER; setPadding(a.dp(24), 0, a.dp(24), 0) }
        val area = FrameLayout(a).apply { addView(pv, FrameLayout.LayoutParams(-1, -1)); addView(hintT, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = a.dp(14) }); addView(msgT, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER)) }
        fun key(label: String, desc: String, go: () -> Unit) = a.row().apply { gravity = Gravity.CENTER; isClickable = true; background = a.ripOn(a.st("ready", 16)); contentDescription = desc; setOnClickListener { performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); go() }
            addView(a.fit(a.tv(label, 16f, Ui.ink, 500), 10, 16).apply { gravity = Gravity.CENTER; setPadding(a.dp(4), 0, a.dp(4), 0) }, LinearLayout.LayoutParams(-1, a.dp(28))) }
        val l = key(t("คลิกซ้าย", "Left click"), t("คลิกซ้าย", "Left click")) { send("c l") }; val r = key(t("คลิกขวา", "Right click"), t("คลิกขวา", "Right click")) { send("c r") }
        val m = key(t("กดค้าง", "Hold"), t("กดค้าง", "Hold")) { val p = pad ?: return@key; if (p.drag) { send("u l"); p.drag = false } else if (link?.send("d l") == true) p.drag = true }; holdBtn = m
        val e = EditText(a).apply { hint = t("พิมพ์ส่งไปคอม", "Type to the PC"); contentDescription = t("พิมพ์ข้อความส่งไปคอม", "Type text for the PC"); setSingleLine(); textSize = 15f; setTextColor(Ui.ink); setHintTextColor(Ui.faint); typeface = Ui.font(a); background = null; Ui.cursor(this); imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN; setPadding(a.dp(16), 0, a.dp(8), 0); setText(typed); setSelection(text.length)
            setOnEditorActionListener { _, act, ev -> if (act == EditorInfo.IME_ACTION_SEND || ev?.keyCode == android.view.KeyEvent.KEYCODE_ENTER && ev.action == android.view.KeyEvent.ACTION_DOWN) { sendText(); true } else false } }; inp = e
        val go = FrameLayout(a).apply { isClickable = true; contentDescription = t("ส่งข้อความไปคอม", "Send the text to the PC"); setOnClickListener { sendText() }; addView(Ic(a, "send", Ui.accent, 2.1f), FrameLayout.LayoutParams(a.dp(20), a.dp(20), Gravity.CENTER)) }
        val field = a.row().apply { background = a.st("ready", 16); addView(e, LinearLayout.LayoutParams(0, -1, 1f)); addView(go, a.wrap(46, 46)) }
        val ent = key("Enter", t("กด Enter ที่คอม", "Press Enter on the PC")) { send("k enter") }; val del = key(t("ลบ", "Delete"), t("ลบ 1 ตัวที่คอม", "Backspace on the PC")) { send("k back") }
        val sens = a.row().apply { addView(a.tv(t("ความไว", "Speed"), 13.5f, Ui.sub).apply { setSingleLine() })
            addView(SeekBar(a).apply { max = 10; progress = Math.round((a.store.padSens - 1) * 2).coerceIn(0, 10); contentDescription = t("ความไวเมาส์", "Mouse speed"); val c = android.content.res.ColorStateList.valueOf(Ui.act); progressTintList = c; thumbTintList = c; progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Ui.faint)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(b: SeekBar?, v: Int, user: Boolean) { if (user) a.store.padSens = 1 + v / 2f }; override fun onStartTrackingTouch(b: SeekBar?) {}; override fun onStopTrackingTouch(b: SeekBar?) {} }) }, LinearLayout.LayoutParams(0, a.dp(40), 1f)) }
        fun w(v: View, hh: Int, g: Float = 1f, left: Int = 0) = v.apply { layoutParams = LinearLayout.LayoutParams(0, a.dp(hh), g).apply { leftMargin = a.dp(left) } }
        val root = a.col().apply { setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(10)) }
        if (!land) {
            root.addView(head, a.lp()); root.addView(area, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = a.dp(10) })
            root.addView(a.row().apply { addView(w(l, 56)); addView(w(m, 56, left = 8)); addView(w(r, 56, left = 8)) }, a.lp(10))
            root.addView(a.row().apply { addView(w(field, 50, 2.7f)); addView(w(ent, 50, 1f, 8)); addView(w(del, 50, 0.75f, 8)) }, a.lp(8))
            root.addView(sens, a.lp(6))
        } else {
            val side = a.col().apply { addView(head, a.lp()); fun x(v: View, top: Int) = addView(v, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = a.dp(top) })
                val r1 = a.row().apply { addView(w(l, 0).also { it.layoutParams.height = -1 }); addView(w(r, 0, left = 8).also { it.layoutParams.height = -1 }) }
                val r2 = a.row().apply { addView(w(m, 0, 1.2f).also { it.layoutParams.height = -1 }); addView(w(ent, 0, 1f, 8).also { it.layoutParams.height = -1 }); addView(w(del, 0, 0.8f, 8).also { it.layoutParams.height = -1 }) }
                x(r1, 8); x(r2, 8); addView(field, LinearLayout.LayoutParams(-1, a.dp(46)).apply { topMargin = a.dp(8) }); addView(sens, a.lp(2)) }
            root.addView(a.row().apply { gravity = Gravity.TOP; addView(area, LinearLayout.LayoutParams(0, -1, 1f)); addView(side, LinearLayout.LayoutParams(a.dp(300), -1).apply { leftMargin = a.dp(12) }) }, LinearLayout.LayoutParams(-1, -1))
        }
        host.addView(root, FrameLayout.LayoutParams(-1, -1)); paint(); paintHold()
    }
    private fun turn() { a.requestedOrientation = if (land) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
    /** ส่งไม่ได้ (สายหลุด) = ข้อความยังอยู่ในช่อง */
    private fun sendText() { val e = inp ?: return; val s = e.text.toString().replace("\n", " "); if (s.isNotEmpty() && link?.send("t $s") == true) e.setText("") }
    private fun paintHold() { val b = holdBtn ?: return; val on = pad?.drag == true; b.background = a.st(if (on) "act" else "ready", 16); (b.getChildAt(0) as? TextView)?.let { a.put(it, if (on) t("ปล่อย", "Release") else t("กดค้าง", "Hold")); it.setTextColor(if (on) Ui.actInk else Ui.ink) }
        b.contentDescription = if (on) t("กดค้างอยู่ แตะเพื่อปล่อย", "Holding, tap to release") else t("กดเมาส์ซ้ายค้างไว้", "Hold the left button") }
    private fun paint() {
        val on = state == "on"; pad?.live = on
        dot?.background = a.rounded(if (on) Ui.act else if (state == "connecting") Ui.faint else Ui.danger, 4)
        stT?.let { a.put(it, when (state) { "on" -> t("ต่อกับคอมแล้ว", "Connected"); "connecting" -> t("กำลังต่อคอม", "Connecting"); "badkey" -> t("รหัสไม่ตรง", "Wrong key"); else -> if (seenOn) t("หลุด กำลังต่อใหม่", "Lost, reconnecting") else t("ยังต่อไม่ได้", "Not connected") }); it.setTextColor(if (on) Ui.sub else if (state == "connecting") Ui.sub else Ui.danger) }
        msgT?.let { a.put(it, when (state) { "on" -> ""; "connecting" -> t("กำลังต่อกับคอมร้าน", "Connecting to the shop PC")
            "badkey" -> t("คอมร้านเปลี่ยนรหัสทัชแพดแล้ว กลับไปหน้าคอมร้าน รอสักครู่ แล้วเปิดใหม่", "The PC changed its touchpad key. Go back, wait a moment, then open it again")
            else -> t("ต่อคอมร้านไม่ได้ กำลังลองใหม่ให้เอง\nเช็กว่ามือถืออยู่ Wi-Fi ร้าน และคอมเปิดอยู่", "Can't reach the shop PC, retrying by itself\nCheck that the phone is on the shop Wi-Fi and the PC is on") }); it.visibility = if (on) View.GONE else View.VISIBLE }
        hintT?.visibility = if (on) View.VISIBLE else View.INVISIBLE
    }
    // ---------- ชุดทดสอบ ----------
    internal fun stateForTest() = state
    internal fun padForTest() = pad
    internal fun isOpen() = dlg?.isShowing == true
    internal fun closeForTest() { dlg?.dismiss() }
    internal fun turnForTest() = turn()
    internal fun typeForTest(s: String) { inp?.setText(s); sendText() }
    /** ข้อความที่โดนตัด/ล้นช่อง (คำใบ้ช่องพิมพ์ด้วย) */
    internal fun cutForTest(): List<String> { val o = ArrayList<String>(); fun f(v: View) { if (v.visibility != View.VISIBLE) return
        if (v is TextView) { val s = v.text.toString().ifEmpty { v.hint?.toString() ?: "" }; val room = v.width - v.paddingLeft - v.paddingRight; val l = v.layout
            if (v.text.isEmpty() && s.isNotEmpty() && v.paint.measureText(s) > room + 2) o += "คำใบ้โดนตัด [$s]"
            if (v.text.isNotEmpty() && l != null) { if (l.height > v.height - v.paddingTop - v.paddingBottom + a.dp(3)) o += "สูงเกิน [$s]"; for (i in 0 until l.lineCount) if (l.getEllipsisCount(i) > 0 || l.getLineMax(i) > room + a.dp(2)) { o += "กว้างเกิน [$s]"; break } } }
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) f(v.getChildAt(i)) }; dlg?.window?.decorView?.let { f(it) }; return o }
    internal fun btnsForTest(): Map<String, View> { val o = HashMap<String, View>(); fun f(v: View) { if (v.isClickable && v.contentDescription != null) o[v.contentDescription.toString()] = v; if (v is android.view.ViewGroup) for (i in 0 until v.childCount) f(v.getChildAt(i)) }; dlg?.window?.decorView?.let { f(it) }; return o }
}
