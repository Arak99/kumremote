// Sabaijai v2.53 — หน้าจอคอมร้าน + ตัวปลุก ในแอป Android (แทนแอปเว็บสบายใจ)
//   การ์ดคอมร้านบนหน้าหลัก: สถานะ · แถบของค้าง (ยกเลิกได้) · ปุ่ม ปลุก/สลีป/รีสตาร์ท/ปิดคอม · ล่าสุด 3 รายการ
//   หน้า "คอมร้าน": จอคอม · ภาพหน้าจอคอม · เพลงที่คอม · ทัชแพด   ·   หน้าประวัติ 7 วัน   ·   ส่วน "บอร์ดตัวปลุก" ในหน้าหลัก
package com.arak.sabaijai

import android.app.Dialog
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class PcUi(private val a: MainActivity) {
    private val t = L::t
    private val hub = PcHub
    private var root: LinearLayout? = null
    private lateinit var dot: View; private lateinit var bigT: TextView; private lateinit var sinceT: TextView; private lateinit var smallT: TextView
    private lateinit var pendBox: LinearLayout; private lateinit var noteT: TextView; private lateinit var recentBox: LinearLayout
    private val btns = HashMap<String, TextView>()
    private var pendSig = ""; private var recentSig = ""
    private val tick = object : Runnable { override fun run() { if (root != null) { paint(); hub.tick() }; a.window.decorView.postDelayed(this, 1000) } }
    private var ticking = false
    private var lastTick = 0L

    // ================= การ์ดคอมร้านบนหน้าหลัก =================
    fun card(compact: Boolean = false): View {
        val c = a.card()
        root = c; btns.clear(); btnViews.clear()
        if (a.store.topic.isEmpty()) { buildLink(c); return c }
        // หัว: จุดสี + สถานะ + "ตั้งแต่"
        c.addView(LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(a.dp(14), a.dp(12), a.dp(14), 0)
            dot = View(a).apply { layoutParams = LinearLayout.LayoutParams(a.dp(10), a.dp(10)).apply { rightMargin = a.dp(10) } }
            addView(dot)
            bigT = a.one(a.tv("", 16f, Ui.ink, 600)); addView(bigT, a.flex())
            sinceT = a.one(a.tv("", 12f, Ui.sub)).apply { setPadding(a.dp(8), 0, 0, 0) }; addView(sinceT)
        })
        smallT = a.one(a.tv("", 12f, Ui.faint)).apply { setPadding(a.dp(34), a.dp(2), a.dp(14), 0) }
        c.addView(smallT)
        pendBox = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(12), a.dp(8), a.dp(12), 0) }
        c.addView(pendBox)
        recentBox = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(14), a.dp(8), a.dp(14), a.dp(2)) }
        if (compact) {   // v2.54 หน้าหลัก: ปุ่มกลม 4 ปุ่มเรียงแถวเดียว + ป้ายใต้ปุ่ม
            c.addView(LinearLayout(a).apply {
                orientation = LinearLayout.HORIZONTAL; setPadding(a.dp(8), a.dp(10), a.dp(8), a.dp(2))
                for ((id, ic, l) in listOf(Triple("wake", "⚡", t("ปลุก", "Wake")), Triple("sleep", "😴", t("สลีป", "Sleep")), Triple("restart", "🔄", t("รีสตาร์ท", "Restart")), Triple("off", "🔌", t("ปิดคอม", "Shut down"))))
                    addView(roundBtn(id, ic, l), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            })
            noteT = a.tv("", 12.5f, Ui.sub).apply { setPadding(a.dp(14), a.dp(2), a.dp(14), a.dp(4)); gravity = Gravity.CENTER; maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
            c.addView(noteT)
            c.addView(a.row().apply {
                minimumHeight = a.dp(42); setOnClickListener { a.store.tab = "pc"; a.rebuildSoon() }
                addView(a.one(a.tv(t("ภาพหน้าจอ · จอคอม · เพลงที่คอม · ประวัติ", "Screenshot · screen · PC music · history"), 12.5f, Ui.sub)), a.flex())
                addView(a.tv("›", 16f, Ui.accent, 500))
            })
            pendSig = ""; recentSig = ""; paint(); return c
        }
        // ปุ่ม 2x2
        val grid = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(12), a.dp(8), a.dp(12), 0) }
        fun pair(l: Pair<String, String>, r: Pair<String, String>) = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(bigBtn(l.first, l.second), LinearLayout.LayoutParams(0, a.dp(56), 1f).apply { rightMargin = a.dp(5); bottomMargin = a.dp(8) })
            addView(bigBtn(r.first, r.second), LinearLayout.LayoutParams(0, a.dp(56), 1f).apply { leftMargin = a.dp(5); bottomMargin = a.dp(8) })
        }
        grid.addView(pair("wake" to t("⚡  ปลุกคอม", "⚡  Wake"), "sleep" to t("😴  สลีป", "😴  Sleep")))
        grid.addView(pair("restart" to t("🔄  รีสตาร์ท", "🔄  Restart"), "off" to t("🔌  ปิดคอม", "🔌  Shut down")))
        c.addView(grid)
        noteT = a.tv("", 13f, Ui.sub).apply { setPadding(a.dp(14), 0, a.dp(14), a.dp(4)); minLines = 1; maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        c.addView(noteT)
        c.addView(a.divider())
        c.addView(recentBox)
        c.addView(a.row().apply {
            minimumHeight = a.dp(42); setOnClickListener { openHistory() }
            addView(a.one(a.tv(t("ประวัติทั้งหมด (7 วัน)", "Full history (7 days)"), 13f, Ui.sub)), a.flex())
            addView(a.tv("›", 16f, Ui.accent, 500))
        })
        pendSig = ""; recentSig = ""
        paint()
        return c
    }
    /** พื้นปุ่ม: ปลุก = เขียวมิ้นต์เรือง · ปิดคอม = ชมพูแดง · อื่นๆ = กระจกใส */
    private fun btnBg(id: String, r: Int): android.graphics.drawable.Drawable = when (id) {
        "wake" -> android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(Ui.mint, Ui.mint2)).apply { cornerRadius = a.dpf(r.toFloat()) }
        "off" -> android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(Ui.coral, Ui.coral2)).apply { cornerRadius = a.dpf(r.toFloat()) }
        else -> a.rounded(Ui.soft, r, Ui.line)
    }
    private fun roundBtn(id: String, ic: String, label: String) = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; isClickable = true; contentDescription = label
        addView(a.tv(ic, 24f).apply { gravity = Gravity.CENTER; background = btnBg(id, 20); elevation = if (id == "wake" || id == "off") a.dpf(5f) else 0f }, LinearLayout.LayoutParams(a.dp(58), a.dp(58)))
        addView(a.tv(label, 12f, Ui.ink, 500).apply { gravity = Gravity.CENTER; setPadding(0, a.dp(5), 0, 0) })
        setOnClickListener { tap(id) }
        btnViews[id] = this
    }
    private val btnViews = HashMap<String, View>()
    private fun bigBtn(id: String, label: String) = a.tv(label, 15f, Ui.ink, 600).apply {
        gravity = Gravity.CENTER
        setTextColor(if (id == "wake") Color.rgb(6, 60, 44) else Color.WHITE)
        background = btnBg(id, 16)
        contentDescription = label.replace(Regex("^\\S+\\s+"), "")
        setOnClickListener { tap(id) }
        btns[id] = this
    }
    private fun buildLink(c: LinearLayout) {
        c.addView(a.tv(t("คอมร้าน", "Shop PC"), 16f, Ui.ink, 600).apply { setPadding(a.dp(14), a.dp(12), a.dp(14), 0) })
        c.addView(a.tv(t("ยังไม่ได้เชื่อม — เชื่อมครั้งเดียวแล้วปลุก/สลีป/รีสตาร์ท/ปิดคอม และตั้งค่าบอร์ดได้จากแอปนี้", "Not linked — link once to wake/sleep/restart/shut down the PC and set up the board from this app"), 13f, Ui.sub).apply { setPadding(a.dp(14), a.dp(4), a.dp(14), a.dp(8)) })
        c.addView(a.tv(t("เชื่อมคอมร้าน", "Link the shop PC"), 15f, Color.WHITE, 600).apply {
            gravity = Gravity.CENTER; minHeight = a.dp(48); background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Ui.pink, Ui.violet)).apply { cornerRadius = a.dpf(14f) }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(a.dp(14), 0, a.dp(14), a.dp(14)) }
            setOnClickListener { linkDialog() }
        })
    }
    /** วางลิงก์ปลุกคอม (ntfy.sh/… หรือลิงก์แอปเว็บ) — ทำครั้งเดียว */
    fun linkDialog() {
        val inp = EditText(a).apply {
            hint = "https://ntfy.sh/…"; setSingleLine(); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            val cb = a.getSystemService(android.content.ClipboardManager::class.java)
            val clip = try { cb?.primaryClip?.getItemAt(0)?.coerceToText(a)?.toString() ?: "" } catch (e: Exception) { "" }
            if (hub.pickTopic(clip) != null) setText(clip)
        }
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(22), a.dp(4), a.dp(22), 0)
            addView(a.tv(t("วางลิงก์ปลุกคอม (ลิงก์ที่ขึ้นต้นด้วย ntfy.sh ใน README บนคอม หรือลิงก์แอปเว็บสบายใจที่มี #) แล้วกด เชื่อม", "Paste the wake link (the ntfy.sh link in the README on the PC, or the Sabaijai web-app link with #), then tap Link"), 13.5f, Ui.sub))
            addView(inp) }
        a.dialog().setTitle(t("เชื่อมคอมร้าน", "Link the shop PC")).setView(box)
            .setPositiveButton(t("เชื่อม", "Link")) { _, _ ->
                if (!applyLink(inp.text.toString())) Toast.makeText(a, t("ลิงก์ไม่ถูก — ต้องเป็นลิงก์ที่มี ntfy.sh/…", "Not a valid link — it must contain ntfy.sh/…"), Toast.LENGTH_LONG).show()
            }.setNegativeButton(t("ยกเลิก", "Cancel"), null).show()
    }

    fun start() { hub.listen(::paint); hub.start(a); if (!ticking) { ticking = true; a.window.decorView.postDelayed(tick, 1000) } }
    fun stop() { hub.unlisten(::paint); hub.stop(); ticking = false; a.window.decorView.removeCallbacks(tick) }

    private fun say(s: String) = hub.note(s, false)
    internal fun tap(id: String) {
        val why = hub.btnWhy(id, t)
        if (why != null) { say(why); return }
        when (id) {
            "wake" -> {
                val ps = hub.pendNow().shut
                if (ps != null) { val vr = if (ps.re) t("รีสตาร์ท", "restart") else t("ปิด", "shutdown"); confirm(t("คอมกำลังจะ${vr}อยู่", "The PC is about to $vr"), t("จะยกเลิกการ${vr}คอมไหม? (คอมจะเปิดอยู่ต่อ)", "Cancel the $vr? (the PC stays on)"), t("ยกเลิกการ$vr", "Cancel $vr"), false) { hub.cancelPending(t("ยกเลิกการ${vr}คอมแล้ว", "Cancelled the $vr")) }; return }
                if (hub.state != "on") hub.state = "waking"; paint(); hub.send("wake")
            }
            "sleep" -> { hub.askBusy(); sleepDialog() }
            "off" -> { hub.askBusy(); offDialog() }
            "restart" -> { hub.askBusy(); restartDialog() }
        }
    }
    private fun bdWarn(what: String) = if (hub.boardDown) t("⚠️ ตัวปลุกออฟไลน์อยู่ — ถ้าคอม${what}ตอนนี้ จะปลุกกลับจากมือถือไม่ได้ จนกว่าตัวปลุกจะกลับมา\n\n", "⚠️ The wake board is offline — if the PC goes to $what now, you can't wake it from the phone until the board is back\n\n") else ""
    private fun pendText(p: PcHub.Pend): String {
        val l = ArrayList<String>()
        p.shut?.let { l.add(if (it.re) t("🔄 คอมกำลังจะรีสตาร์ท → จะยกเลิกการรีสตาร์ท", "🔄 The PC is about to restart → this cancels it") else t("🔌 คอมกำลังจะปิด → จะยกเลิกการปิด", "🔌 The PC is about to shut down → this cancels it")) }
        p.sd?.let { l.add(t("🌙 ตั้งไว้ให้คอม${if (it.off) "ปิด" else "สลีป"}เมื่อ${if (it.warn) "ทำงานเสร็จ" else it.text} → จะยกเลิกอันนี้", "🌙 Set to ${if (it.off) "shut down" else "sleep"} when work is done → this cancels it")) }
        return if (l.isEmpty()) "" else t("\n\nตอนนี้มีที่ค้างอยู่:\n• ", "\n\nPending now:\n• ") + l.joinToString("\n• ")
    }
    private var dlg: Dialog? = null; private var dlgKind = ""
    /** หน้าต่างทางเลือก (ปุ่มเรียงลง) — ข้อความ "คอมทำอะไรอยู่" อัปเดตเองเมื่อคอมตอบ */
    private fun choose(kind: String, title: String, msg: () -> String, opts: () -> List<Triple<String, Boolean, () -> Unit>>) {
        dlg?.dismiss()
        val body = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(22), a.dp(6), a.dp(22), a.dp(4)) }
        val msgT = a.tv("", 14f, Ui.sub)
        val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(0, a.dp(10), 0, 0) }
        body.addView(msgT); body.addView(col)
        lateinit var d: android.app.AlertDialog
        fun fill() {
            msgT.text = msg(); col.removeAllViews()
            for ((label, main, cb) in opts()) col.addView(a.tv(label, 14.5f, if (main) Color.WHITE else Ui.ink, 600).apply {
                gravity = Gravity.CENTER; setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12))
                background = a.rounded(if (main) (if (label.contains("🔌") || label.contains("🔄")) Ui.danger else Ui.accent) else Ui.soft, 12, if (main) 0 else Ui.line)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = a.dp(8) }
                setOnClickListener { d.dismiss(); cb() }
            })
        }
        fill(); testOpts = { opts().map { it.third } }
        d = a.dialog().setTitle(title).setView(ScrollView(a).apply { addView(body) }).setNegativeButton(t("ยกเลิก", "Cancel"), null).create()
        d.setOnDismissListener { if (dlg === d) { dlg = null; dlgKind = "" } }
        dlg = d; dlgKind = kind; refill = { fill() }
        d.show()
        a.window.decorView.postDelayed({ if (dlg === d) fill() }, 9000)
    }
    private var refill: (() -> Unit)? = null
    // ---------- ตัวช่วยทดสอบ (E2E) ----------
    private var testOpts: (() -> List<() -> Unit>)? = null
    fun dialogOpenForTest() = dlg?.isShowing == true
    fun chooseForTest(i: Int) { val l = testOpts?.invoke() ?: return; dlg?.dismiss(); l[i]() }
    fun bigForTest() = if (::bigT.isInitialized) bigT.text.toString() + " | " + smallT.text + " | " + sinceT.text else ""
    fun pendTapForTest(): Boolean { if (!::pendBox.isInitialized) return false; val v = (0 until pendBox.childCount).map { pendBox.getChildAt(it) }.firstOrNull { it.hasOnClickListeners() } ?: return false; v.performClick(); return true }
    fun pendTextForTest(): String { if (!::pendBox.isInitialized) return ""; val sb = StringBuilder(); fun walk(v: View) { if (v is TextView) sb.append(v.text).append(" / ") else if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }; walk(pendBox); return sb.toString() }
    fun pageTextForTest() = listOfNotNull(pScrSt?.text, pShotAt?.text, pMusSt?.text).joinToString(" | ")
    fun pageClose() { a.store.tab = "home"; a.rebuildSoon() }
    fun applyLink(text: String): Boolean { val tp = hub.pickTopic(text) ?: return false; a.store.topic = tp; a.linkedNow(); return true }
    private fun sleepDialog() = choose("sleep", t("สลีป", "Sleep"), { val b = hub.busyNow(t); bdWarn(t("สลีป", "sleep")) + b.second + pendText(hub.pendNow()) }) {
        val b = hub.busyNow(t)
        val now = Triple(t("😴 สลีปเลยตอนนี้", "😴 Sleep now") + if (b.first) t("\n(งานที่คอมทำอยู่จะหยุด)", "\n(the running work will stop)") else "", !b.first) { hub.send("sleep") }
        val later = Triple(t("🌙 สลีปเมื่อทำงานเสร็จ\nรอจนคอมว่างต่อเนื่อง แล้วค่อยสลีป", "🌙 Sleep when work is done\nwait until the PC is idle, then sleep"), b.first) { pickIdle("sleep") }
        if (b.first) listOf(later, now) else listOf(now, later)
    }
    private fun offDialog() = choose("off", t("ปิดคอม", "Shut down"), {
        val b = hub.busyNow(t)
        bdWarn(t("ปิด", "shut down")) + b.second + pendText(hub.pendNow()) + t("\n\nปิดคอม = โปรแกรมที่เปิดอยู่ถูกปิดหมด งานที่ไม่ได้เซฟจะหาย\n⚠️ เปิดเครื่องครั้งหน้าอาจค้างตอนบูต (เรื่อง RAM) — ถ้าแค่ไม่อยู่ร้าน ใช้ 😴 สลีป ดีกว่า", "\n\nShutting down closes every program; unsaved work is lost\n⚠️ The next start-up may hang at boot (RAM issue) — if you're just away, 😴 Sleep is better")
    }) {
        val b = hub.busyNow(t)
        val now = Triple(t("🔌 ปิดคอมเลยตอนนี้", "🔌 Shut down now") + (if (b.first) t("\n(งานที่คอมทำอยู่จะหยุด)", "\n(the running work will stop)") else "") + t("\nมีเวลา 15 วินาทีให้กดยกเลิก", "\nyou have 15 seconds to cancel"), !b.first) { hub.send("shutdown") }
        val later = Triple(t("🌙 ปิดคอมเมื่อทำงานเสร็จ\nรอจนคอมว่างต่อเนื่อง แล้วค่อยปิด", "🌙 Shut down when work is done\nwait until the PC is idle, then shut down"), b.first) { pickIdle("off") }
        if (b.first) listOf(later, now) else listOf(now, later)
    }
    private fun restartDialog() = choose("restart", t("รีสตาร์ทคอม", "Restart the PC"), {
        val b = hub.busyNow(t)
        (if (hub.boardDown) t("⚠️ ตัวปลุกออฟไลน์อยู่ — ถ้ารีสตาร์ทแล้วคอมค้างหรือเน็ตไม่กลับมา จะสั่งอะไรจากมือถือไม่ได้\n\n", "⚠️ The wake board is offline — if the PC hangs after restarting, you can't control it from the phone\n\n") else "") +
            b.second + pendText(hub.pendNow()) + t("\n\nรีสตาร์ท = ปิดโปรแกรมทั้งหมด แล้วเปิดเครื่องใหม่เอง งานที่ไม่ได้เซฟจะหาย", "\n\nRestart closes every program and starts the PC again; unsaved work is lost") +
            (if (b.first) t("\nงานที่คอมทำอยู่จะหยุด", "\nThe running work will stop") else "") + t("\nมีเวลา 15 วินาทีให้กดยกเลิก", "\nYou have 15 seconds to cancel")
    }) { listOf(Triple(t("🔄 รีสตาร์ทคอมเลย", "🔄 Restart now"), true) { hub.send("restart") }) }
    private fun pickIdle(act: String) {
        val vb = if (act == "off") t("ปิด", "shut down") else t("สลีป", "sleep")
        var sel = a.store.idleMin
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(22), a.dp(6), a.dp(22), 0) }
        box.addView(a.tv(t("นับเมื่อคอมไม่มีงานทำแล้ว (ทุกโปรเจกต์) — ถ้ากลับมามีงาน จะเริ่มนับใหม่", "Counted once the PC has nothing to do (any project) — restarts if work comes back"), 13.5f, Ui.sub))
        val segBox = LinearLayout(a).apply { setPadding(0, a.dp(12), 0, 0) }
        fun seg() { segBox.removeAllViews(); segBox.addView(a.segmented(listOf(1, 5, 10, 30).map { "$it" to t("$it นาที", "$it min") }, "$sel") { sel = it.toInt(); seg() }) }
        seg(); box.addView(segBox)
        a.dialog().setTitle(t("ให้คอมว่างนานแค่ไหนก่อน$vb?", "How long idle before it will $vb?")).setView(box)
            .setPositiveButton(t("ตกลง", "OK")) { _, _ -> a.store.idleMin = sel; hub.postRaw("sleepdone busy $sel" + if (act == "off") " off" else "", t("ตั้งแล้ว: คอมจะ${vb}เมื่อทำงานเสร็จ แล้วว่าง $sel นาที", "Set: the PC will $vb after it is idle for $sel min")) }
            .setNegativeButton(t("ยกเลิก", "Cancel"), null).show()
    }
    private fun confirm(title: String, msg: String, yes: String, danger: Boolean, cb: () -> Unit) {
        a.dialog().setTitle(title).setMessage(msg).setPositiveButton(yes) { _, _ -> cb() }.setNegativeButton(t("ปิด", "Close"), null).show()
    }

    // ---------- วาดการ์ด (เปลี่ยนเฉพาะที่ต่าง) ----------
    private fun sinceTxt(ts: Long): String {
        val d = java.util.Calendar.getInstance().apply { timeInMillis = ts * 1000 }; val n = java.util.Calendar.getInstance()
        val hm = "%02d:%02d".format(d.get(java.util.Calendar.HOUR_OF_DAY), d.get(java.util.Calendar.MINUTE))
        if (d.get(java.util.Calendar.DAY_OF_YEAR) == n.get(java.util.Calendar.DAY_OF_YEAR) && d.get(java.util.Calendar.YEAR) == n.get(java.util.Calendar.YEAR)) return hm
        n.add(java.util.Calendar.DAY_OF_YEAR, -1)
        if (d.get(java.util.Calendar.DAY_OF_YEAR) == n.get(java.util.Calendar.DAY_OF_YEAR)) return t("เมื่อวาน ", "yesterday ") + hm
        return "%d/%d %s".format(d.get(java.util.Calendar.DAY_OF_MONTH), d.get(java.util.Calendar.MONTH) + 1, hm)
    }
    private fun hhmm(ts: Long) = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(ts * 1000))
    fun paint() {
        if (dlg != null) refill?.invoke()
        paintPage()
        if (root == null || a.store.topic.isEmpty() || !::bigT.isInitialized) return
        val st = hub.state; val p = hub.pendNow()
        val scr = hub.pcScrNow()?.let { " · " + when (it) { "on" -> t("จอเปิด", "screen on"); "off" -> t("จอดับ", "screen off"); else -> t("จอหรี่", "screen dim") } } ?: ""
        var big = when {
            p.shut != null -> if (p.shut.re) t("คอมกำลังจะรีสตาร์ท…", "The PC is about to restart…") else t("คอมกำลังจะปิด…", "The PC is about to shut down…")
            st == "on" -> t("คอมเปิดอยู่", "PC is on") + scr
            st == "off" || st == "sleeping" || st == "shuttingdown" -> t("คอมสลีป / ปิดอยู่", "PC is asleep / off")
            st == "waking" -> t("กำลังปลุกคอม…", "Waking the PC…")
            st == "wakefail" -> t("ปลุกไม่ขึ้น", "Wake failed")
            st == "noboard" -> t("ตัวปลุกไม่ตอบ", "Wake board not answering")
            else -> t("กำลังเช็คสถานะ…", "Checking…")
        }
        var small = if (hub.stateAt > 0) t("ข้อมูลเมื่อ ", "As of ") + hhmm(hub.stateAt) + (if (hub.stale()) t(" (นานแล้ว กำลังเช็คใหม่…)", " (old, checking again…)") else "") else " "
        if (st == "wakefail") small = t("เช็คว่าคอมเสียบสายแลนและมีไฟเข้า แล้วลองอีกครั้ง", "Check the PC's LAN cable and power, then try again")
        if (st == "noboard") small = t("ตัวปลุกไม่ตอบกลับ แต่ยังรับคำสั่งได้ — กดปลุกคอมได้เลย", "The wake board isn't answering but still takes commands — you can tap Wake")
        if (hub.claudeNow()) { big = when (hub.claudeMode) { "work" -> t("Claude กำลังทำงานบนคอม", "Claude is working on the PC"); "done" -> t("Claude ทำงานเสร็จ ✓", "Claude finished ✓"); else -> t("งานของ Claude ไม่สำเร็จ", "Claude's job failed") }; small = hub.claudeTitle }
        if (!hub.online && hub.histReady.not()) small = t("กำลังเชื่อมต่อ…", "Connecting…")
        a.put(bigT, big)
        a.put(sinceT, if ((st == "on" || st == "off") && hub.stateSince > 0 && p.shut == null) t("ตั้งแต่ ", "since ") + sinceTxt(hub.stateSince) else "")
        a.put(smallT, small)
        dot.background = a.rounded(when (st) { "on" -> Ui.live; "off", "sleeping", "shuttingdown" -> Ui.idle; "waking" -> Ui.pause; "wakefail", "noboard" -> Ui.err; else -> Ui.line }, 5)
        for ((id, b) in btns) b.alpha = if (hub.btnWhy(id, t) != null) 0.42f else 1f
        for ((id, b) in btnViews) b.alpha = if (hub.btnWhy(id, t) != null) 0.42f else 1f
        a.put(noteT, hub.lastNote); noteT.setTextColor(if (hub.lastNoteBad) Ui.danger else Ui.sub)
        // แถบของค้าง
        val sig = "${hub.boardDown}|${p.shut?.left}|${p.shut?.re}|${p.sd?.text}|${p.sd?.warn}|${p.sd?.off}|${p.sd?.pend}|${hub.histReady}|${a.store.lang}"
        if (sig != pendSig) {
            pendSig = sig; pendBox.removeAllViews()
            if (hub.boardDown) pendBox.addView(pendBar("📡", t("ตัวปลุกออฟไลน์ · ปลุกจากมือถือไม่ได้", "Wake board offline · can't wake from the phone"), t("แตะเพื่อเช็กอีกครั้ง (แอปถามเองทุก 30 วินาที)", "Tap to check again (the app re-checks every 30 s)"), Ui.pause) { hub.askStatus(true); say(t("กำลังเช็คตัวปลุกอีกครั้ง…", "Checking the wake board again…")) })
            p.shut?.let { s ->
                val vr = if (s.re) t("รีสตาร์ท", "restart") else t("ปิด", "shut down")
                pendBox.addView(pendBar(if (s.re) "🔄" else "🔌", if (s.left == null) t("สั่ง${vr}คอมแล้ว รอคอมตอบรับ…", "Sent $vr, waiting for the PC…") else if (s.left > 0) t("คอมจะ${vr}ในอีก ${s.left} วินาที", "The PC will $vr in ${s.left} s") else t("คอมกำลัง$vr…", "The PC is going to $vr…"),
                    t("แตะตรงนี้เพื่อยกเลิกการ$vr", "Tap here to cancel the $vr"), Ui.danger) { hub.cancelPending(t("ยกเลิกการ${vr}คอมแล้ว", "Cancelled the $vr")) })
            }
            p.sd?.let { s ->
                val vb = if (s.off) t("ปิด", "shut down") else t("สลีป", "sleep")
                if (s.warn) pendBox.addView(pendBar("⏳", t("คอมจะ${vb}ในอีกไม่ถึง 1 นาที", "The PC will $vb in under a minute"), t("คอมทำงานเสร็จแล้ว — แตะตรงนี้เพื่อยกเลิก", "Work is done — tap here to cancel"), Ui.pause) { hub.cancelPending(t("ยกเลิกแล้ว คอมจะไม่$vb", "Cancelled, the PC won't $vb")) })
                else pendBox.addView(pendBar("🌙", t("ตั้งไว้: คอมจะ${vb}เมื่อ${s.text}", "Set: the PC will $vb when${s.text}"), if (s.pend) t("ส่งแล้ว รอคอมตอบรับ…", "Sent, waiting for the PC…") else t("แตะเพื่อยกเลิก", "Tap to cancel"), Ui.accent) {
                    confirm(t("ยกเลิก \"คอม${vb}เมื่อ${s.text}\"?", "Cancel \"$vb when${s.text}\"?"), t("คอมจะเปิดอยู่ต่อตามปกติ ไม่${vb}เอง", "The PC stays on as usual"), t("ยกเลิกการ$vb", "Cancel"), false) { hub.cancelPending(t("ยกเลิกแล้ว คอมจะไม่${vb}เอง", "Cancelled")) }
                })
            }
            if (p.shut == null && p.sd == null && !hub.boardDown && hub.histReady) pendBox.addView(a.tv(t("✓ ไม่มีคำสั่งค้าง", "✓ Nothing pending"), 12.5f, Ui.faint).apply { setPadding(a.dp(2), 0, 0, 0) })
        }
        // ล่าสุด 3 รายการ (จองที่ไว้ 3 บรรทัดเสมอ — การ์ดไม่ยืดหด)
        val rec = hub.recent(3)
        val rsig = rec.joinToString { it.id } + a.store.lang
        if (rsig != recentSig) {
            recentSig = rsig; recentBox.removeAllViews()
            for (i in 0 until 3) {
                val m = rec.getOrNull(i)
                recentBox.addView(LinearLayout(a).apply {
                    orientation = LinearLayout.HORIZONTAL; minimumHeight = a.dp(22)
                    addView(a.tv(if (m != null) hhmm(m.t) else if (i == 0) "" else "", 12.5f, Ui.faint).apply { minWidth = a.dp(48) })
                    addView(a.one(a.tv(if (m == null) (if (i == 0) t("ยังไม่มีเหตุการณ์", "Nothing yet") else "") else if (m.c.kind == "cmd") PcHub.cmdLabel(m.c, m.text, t) else PcHub.firstLine(m.text), 12.5f, if (m?.c?.kind == "cmd") Ui.accent else Ui.sub)), a.flex())
                })
            }
        }
    }
    private fun pendBar(ic: String, big: String, small: String, col: Int, tap: () -> Unit) = LinearLayout(a).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8))
        background = a.rounded(Ui.withAlpha(col, if (Ui.dark) 46 else 28), 12, Ui.withAlpha(col, 120))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = a.dp(6) }
        setOnClickListener { tap() }
        addView(a.tv(ic, 18f).apply { setPadding(0, 0, a.dp(10), 0) })
        addView(LinearLayout(a).apply { orientation = LinearLayout.VERTICAL
            addView(a.tv(big, 14f, Ui.ink, 600)); addView(a.tv(small, 12f, Ui.sub)) }, a.flex())
    }

    // ================= หน้า "คอมร้าน" =================
    private var pWhy: TextView? = null; private var pScrSt: TextView? = null; private var pScrBtn: TextView? = null
    private var pShotImg: ImageView? = null; private var pShotT: TextView? = null; private var pShotAt: TextView? = null; private var pMusSt: TextView? = null
    private var shownShot = ""
    /** v2.54 เปิดแท็บคอมร้าน (เดิมเป็นหน้าต่างซ้อน) */
    fun openPcPage() { a.store.tab = "pc"; a.rebuildSoon() }
    /** v2.54 ส่วนจอคอม · ภาพหน้าจอ · เพลงที่คอม · ทัชแพด ในแท็บคอมร้าน */
    fun pageInto(col: LinearLayout) {
        if (a.store.topic.isEmpty()) return
        pWhy = a.tv("", 13.5f, Ui.pauseTitle).apply { setPadding(a.dp(6), a.dp(8), a.dp(6), 0) }
        col.addView(pWhy)
        // จอคอม
        val s1 = a.card(); col.addView(s1)
        s1.addView(a.row().apply { addView(a.one(a.tv(t("🖥️ จอคอม", "🖥️ PC screen"), 14.5f, Ui.ink, 600)), a.flex()); pScrSt = a.one(a.tv("", 13.5f, Ui.sub, 500)); addView(pScrSt) })
        pScrBtn = pageBtn(t("ปิดจอคอม", "Turn PC screen off")) { if (blocked()) return@pageBtn; hub.pcScreen(if (hub.pcScrNow() == "off" || hub.pcScrNow() == "dim") "on" else "off") }
        s1.addView(pScrBtn)
        s1.addView(a.tv(t("ปิดจอ = จอดับเฉยๆ โปรแกรมบนคอมยังทำงานต่อ · ขยับเมาส์ที่ร้าน หรือกดปุ่มนี้อีกครั้งเพื่อเปิด", "Screen off only turns the display off; programs keep running · move the mouse at the shop or tap again to turn it on"), 12f, Ui.faint).apply { setPadding(a.dp(14), 0, a.dp(14), a.dp(12)) })
        // ภาพหน้าจอ
        val s2 = a.card(); col.addView(s2)
        s2.addView(a.row().apply { addView(a.one(a.tv(t("📸 ภาพหน้าจอคอม", "📸 PC screenshot"), 14.5f, Ui.ink, 600)), a.flex()); pShotAt = a.one(a.tv("", 12.5f, Ui.sub)); addView(pShotAt) })
        val frame = android.widget.FrameLayout(a).apply {
            background = a.rounded(Ui.soft, 10); layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, a.dp(190)).apply { setMargins(a.dp(14), 0, a.dp(14), a.dp(8)) }
            clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            pShotT = a.tv(t("ยังไม่มีภาพ — กดปุ่มด้านล่าง", "No picture yet — tap the button below"), 13f, Ui.faint).apply { gravity = Gravity.CENTER }
            addView(pShotT, android.widget.FrameLayout.LayoutParams(-1, -1))
            pShotImg = ImageView(a).apply { scaleType = ImageView.ScaleType.FIT_CENTER; contentDescription = t("ภาพหน้าจอคอม (แตะเพื่อขยาย)", "PC screenshot (tap to enlarge)"); setOnClickListener { shotFull() } }
            addView(pShotImg, android.widget.FrameLayout.LayoutParams(-1, -1))
        }
        s2.addView(frame)
        s2.addView(pageBtn(t("ดูภาพหน้าจอคอมตอนนี้", "Get a screenshot now")) { if (!blocked()) hub.pcShot() })
        // เพลงที่คอม
        val s3 = a.card(); col.addView(s3)
        s3.addView(a.row().apply { addView(a.one(a.tv(t("🎵 เพลงที่คอมร้าน", "🎵 Music on the PC"), 14.5f, Ui.ink, 600)), a.flex()); pMusSt = a.one(a.tv("", 12.5f, Ui.sub)); addView(pMusSt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f)) })
        val musIn = EditText(a).apply {
            hint = t("ชื่อเพลง หรือศิลปิน", "Song or artist"); setSingleLine(); setText(a.store.pcMusQ); imeOptions = EditorInfo.IME_ACTION_SEARCH
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setTextColor(Ui.ink); setHintTextColor(Ui.faint); typeface = Ui.font(a)
            background = a.rounded(Ui.soft, 10); setPadding(a.dp(12), a.dp(10), a.dp(12), a.dp(10))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(a.dp(14), 0, a.dp(14), a.dp(8)) }
        }
        val playPc = { val q = musIn.text.toString().trim(); if (q.isEmpty()) say(t("พิมพ์ชื่อเพลงก่อน", "Type a song first")) else if (!blocked()) { a.store.pcMusQ = q; hub.pcMusic("play", q) } }
        musIn.setOnEditorActionListener { _, _, _ -> playPc(); true }
        s3.addView(musIn)
        s3.addView(pageBtn(t("🔊 เล่นที่คอมร้าน", "🔊 Play on the PC")) { playPc() })
        s3.addView(LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(a.dp(10), 0, a.dp(10), a.dp(12))
            for ((m, l) in listOf("pause" to t("⏯ หยุด/เล่น", "⏯ Pause/play"), "next" to t("⏭ ต่อไป", "⏭ Next"), "down" to t("🔉 เบาลง", "🔉 Quieter"), "up" to t("🔊 ดังขึ้น", "🔊 Louder")))
                addView(a.tv(l, 12.5f, Ui.ink, 500).apply { gravity = Gravity.CENTER; minHeight = a.dp(44); background = a.rounded(Ui.soft, 10, Ui.line); setOnClickListener { if (!blocked()) hub.pcMusic(m) } },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(a.dp(4), 0, a.dp(4), 0) })
        })
        // ทัชแพด
        val s4 = a.card(); col.addView(s4)
        s4.addView(a.row().apply {
            setOnClickListener { openPad() }
            addView(LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(0, a.dp(8), 0, a.dp(8))
                addView(a.tv(t("🖱️ ทัชแพด", "🖱️ Touchpad"), 14.5f, Ui.ink, 600)); addView(a.tv(t("ใช้มือถือแทนเมาส์ (มือถือต้องต่อ Wi-Fi ร้าน)", "Use the phone as a mouse (phone must be on the shop Wi-Fi)"), 12f, Ui.faint)) }, a.flex())
            addView(a.tv("›", 16f, Ui.accent, 500))
        })
        shownShot = ""
        col.post {
            paintPage()
            val v = hub.pcScrNow()
            if (!blocked(false) && hub.scrWait != "asking" && (v == null || System.currentTimeMillis() / 1000 - (hub.pcScr?.second ?: 0) > 60)) hub.pcScrAsk()
        }
    }
    private fun pageBtn(label: String, click: () -> Unit) = a.tv(label, 14.5f, Color.WHITE, 600).apply {
        gravity = Gravity.CENTER; minHeight = a.dp(46); background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Ui.pink, Ui.violet)).apply { cornerRadius = a.dpf(14f) }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(a.dp(14), 0, a.dp(14), a.dp(12)) }
        setOnClickListener { click() }
    }
    private fun blocked(tell: Boolean = true): Boolean {
        val b = hub.btnWhy("sleep", t) != null
        if (b && tell) Toast.makeText(a, t("คอมสลีปหรือปิดอยู่ — ปลุกคอมก่อน", "The PC is asleep or off — wake it first"), Toast.LENGTH_SHORT).show()
        return b
    }
    private fun paintPage() {
        if (pScrSt?.isAttachedToWindow != true) return
        val why = hub.btnWhy("sleep", t) != null
        pWhy?.let { a.put(it, if (why) t("💤 คอมสลีปหรือปิดอยู่ — ปลุกคอมก่อน", "💤 The PC is asleep or off — wake it first") else ""); it.visibility = if (why) View.VISIBLE else View.GONE }
        val v = hub.pcScrNow(); val back = hub.pcScr?.third == true
        pScrSt?.let {
            a.put(it, when (hub.scrWait) { "asking" -> t("กำลังถามคอม…", "Asking the PC…"); "noreply" -> t("คอมไม่ตอบ", "No answer"); "sendfail" -> t("ส่งไม่ได้ — เช็คเน็ต", "Couldn't send"); else -> when {
                why -> t("คอมไม่ได้เปิด", "PC not on"); v == "on" && back -> t("มีคนใช้คอมอยู่", "Someone is using it"); v == "on" -> t("จอเปิดอยู่", "Screen on"); v == "off" -> t("จอดับอยู่", "Screen off"); v == "dim" -> t("จอหรี่อยู่", "Screen dim"); else -> t("ยังไม่รู้", "Unknown") } })
            it.setTextColor(if (v == "on" && !back && hub.scrWait.isEmpty()) Ui.accent else Ui.sub)
        }
        pScrBtn?.let { a.put(it, if (v == "off" || v == "dim") t("เปิดจอคอม", "Turn PC screen on") else t("ปิดจอคอม", "Turn PC screen off")); it.alpha = if (why) 0.42f else 1f }
        val sh = hub.shot
        if (sh != null && sh.first != shownShot) {
            shownShot = sh.first
            try { val b = android.util.Base64.decode(sh.third, android.util.Base64.DEFAULT); pShotImg?.setImageBitmap(BitmapFactory.decodeByteArray(b, 0, b.size)); pShotT?.text = "" } catch (_: Exception) {}
        }
        pShotAt?.let { a.put(it, when {
            hub.shotState == "asking" -> t("กำลังขอภาพ…", "Asking…"); hub.shotState == "slow" -> t("เน็ตคอมช้า กำลังรอภาพ…", "Slow connection, waiting…")
            hub.shotState == "noreply" -> t("คอมไม่ตอบ", "No answer"); hub.shotState == "sendfail" -> t("ส่งไม่ได้ — เช็คเน็ต", "Couldn't send")
            hub.shotState == "fail" -> t("รับภาพไม่ครบ — กดใหม่", "Incomplete — try again"); hub.shotState.startsWith("err:") -> hub.shotState.removePrefix("err:")
            sh != null -> hhmm(sh.second) + t(" · แตะภาพเพื่อขยาย", " · tap to enlarge"); else -> "" }) }
        pMusSt?.let { a.put(it, hub.musSt) }
    }
    private fun shotFull() {
        val sh = hub.shot ?: return
        val d = Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen)
        val b = android.util.Base64.decode(sh.third, android.util.Base64.DEFAULT)
        val img = ImageView(a).apply { setBackgroundColor(Color.BLACK); scaleType = ImageView.ScaleType.FIT_CENTER; setImageBitmap(BitmapFactory.decodeByteArray(b, 0, b.size)); setOnClickListener { d.dismiss() }; contentDescription = t("แตะเพื่อปิด", "Tap to close") }
        d.setContentView(img); d.show()
    }
    private fun openPad() {
        val u = hub.padUrl
        if (u.isEmpty()) { confirm(t("ทัชแพด", "Touchpad"), t("ยังไม่รู้ที่อยู่ทัชแพดของคอม — ต้องเปิดคอมและล็อกอินก่อน คอมจะส่งที่อยู่มาให้เอง", "The touchpad address isn't known yet — the PC sends it after it's on and signed in"), t("ตกลง", "OK"), false) {}; return }
        if (blocked()) return
        a.open(u)
    }

    // ================= ประวัติ 7 วัน =================
    fun openHistory() {
        val d = Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar)
        d.window?.setBackgroundDrawable(SakuraBg(a))
        val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(28)) }
        var all = false
        val list = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        fun fill() {
            list.removeAllViews(); var day = ""; var n = 0
            val fmtD = java.text.SimpleDateFormat(if (L.en) "EEEE d MMMM" else "EEEEที่ d MMMM", if (L.en) java.util.Locale.US else java.util.Locale("th", "TH"))
            val fmtT = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)
            for ((ts, m, c) in hub.history()) {
                if (!all && PcHub.minor(c)) continue
                val dd = fmtD.format(java.util.Date(ts * 1000))
                if (dd != day) { day = dd; list.addView(a.tv(dd, 12.5f, Ui.sub, 600).apply { setPadding(0, a.dp(14), 0, a.dp(4)) }) }
                list.addView(LinearLayout(a).apply {
                    orientation = LinearLayout.HORIZONTAL; setPadding(0, a.dp(3), 0, a.dp(3))
                    addView(a.tv(fmtT.format(java.util.Date(ts * 1000)), 12.5f, Ui.faint).apply { minWidth = a.dp(66) })
                    addView(a.tv(if (c.kind == "cmd") PcHub.cmdLabel(c, m, t) + (if (c.cmd == "screen") " ($m)" else "") else if (m.startsWith("🎤?")) "🎤 " + t("ฟังไม่ออก: ", "didn't catch: ") + m.drop(3).trim() else PcHub.firstLine(m), 13f, if (c.kind == "cmd") Ui.accent else Ui.ink), a.flex())
                }); n++
            }
            if (n == 0) list.addView(a.tv(t("ยังไม่มีประวัติ", "No history yet"), 13f, Ui.faint).apply { setPadding(0, a.dp(16), 0, 0) })
        }
        col.addView(LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(a.tv(t("ประวัติทั้งหมด", "Full history"), 20f, Ui.ink, 600), a.flex())
            addView(a.tv("✕", 20f, Ui.ink, 500).apply { gravity = Gravity.CENTER; minWidth = a.dp(48); minHeight = a.dp(48); contentDescription = t("ปิด", "Close"); setOnClickListener { d.dismiss() } })
        })
        col.addView(a.tv(t("เก็บไว้ในมือถือเครื่องนี้ 7 วัน (สีเขียว = คำสั่งที่ส่งจากแอป)", "Kept on this phone for 7 days (green = commands sent from the app)"), 12.5f, Ui.sub))
        val segBox = LinearLayout(a).apply { setPadding(0, a.dp(8), 0, 0) }
        fun seg() { segBox.removeAllViews(); segBox.addView(a.segmented(listOf("main" to t("เฉพาะที่สำคัญ", "Important only"), "all" to t("รวมเช็คสถานะ/ปรับจอ", "Include status checks")), if (all) "all" else "main") { all = it == "all"; seg(); fill() }) }
        seg(); col.addView(segBox); col.addView(list); fill()
        d.setContentView(ScrollView(a).apply { addView(col) }); d.show()
    }

    // ================= ส่วน "บอร์ดตัวปลุก" =================
    private var briT: TextView? = null; private var briBar: SeekBar? = null; private var briWant = -1; private var briAt = 0L
    fun boardCard(): View {
        val c = a.card()
        if (a.store.topic.isEmpty()) {
            c.addView(a.row().apply { setOnClickListener { linkDialog() }; addView(a.one(a.tv(t("เชื่อมคอมร้านก่อน แล้วตั้งค่าบอร์ดได้ที่นี่", "Link the shop PC first to set up the board here"), 14f, Ui.sub)), a.flex()); addView(a.tv("›", 16f, Ui.accent)) })
            return c
        }
        // ความสว่าง
        c.addView(LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL; setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(6))
            addView(LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL
                addView(a.tv(t("ความสว่างจอตัวปลุก", "Wake-board brightness"), 14f), a.flex()); briT = a.tv("–", 14f, Ui.accent, 600); addView(briT) })
            briBar = SeekBar(a).apply {
                max = 9; contentDescription = t("ความสว่างจอตัวปลุก", "Wake-board brightness")
                progressTintList = android.content.res.ColorStateList.valueOf(Ui.accent); thumbTintList = android.content.res.ColorStateList.valueOf(Ui.accent)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(b: SeekBar?, v: Int, user: Boolean) { if (user) briT?.text = "${(v + 1) * 10}%" }
                    override fun onStartTrackingTouch(b: SeekBar?) {}
                    override fun onStopTrackingTouch(b: SeekBar?) { val v = ((b?.progress ?: 9) + 1) * 10; briWant = v; briAt = System.currentTimeMillis(); hub.send("screen", false, "bright $v") }
                })
            }
            addView(briBar)
        })
        c.addView(a.divider())
        fun seg2(label: String, opts: List<Pair<String, String>>, cur: String, pick: (String) -> Unit) = a.row().apply {
            minimumHeight = a.dp(54); setPadding(a.dp(14), 0, a.dp(8), 0)
            addView(a.one(a.tv(label, 14f)), a.flex()); addView(a.segmented(opts, cur, pick))
        }
        val dimCur = if (hub.scrAt > 0) (if (hub.scrDim) "on" else "off") else ""
        c.addView(seg2(t("หรี่เองเมื่อไม่มีคนแตะ", "Dim when untouched"), listOf("on" to t("เปิด", "On"), "off" to t("ปิด", "Off")), dimCur) { hub.scrDim = it == "on"; hub.scrAt = System.currentTimeMillis() / 1000; hub.send("screen", false, "dim $it"); a.rebuildSoon() })
        c.addView(a.divider())
        val st = a.store
        c.addView(seg2(t("✨ โหมดโชว์ (หน้าจอหรู)", "✨ Show mode"), listOf("on" to t("เปิด", "On"), "off" to t("ปิด", "Off")), st.showOn) { st.showOn = it; hub.postRaw("show $it", t("ส่งให้บอร์ดแล้ว", "Sent to the board")); a.rebuildSoon() })
        if (st.showOn == "on") {
            c.addView(a.divider())
            c.addView(seg2(t("เริ่มเมื่อไม่มีคนแตะ", "Start after idle"), listOf("30" to t("30 วิ", "30 s"), "60" to t("1 นาที", "1 min"), "120" to t("2 นาที", "2 min"), "300" to t("5 นาที", "5 min")), st.showIdle) { st.showIdle = it; hub.postRaw("show idle $it", t("ส่งให้บอร์ดแล้ว", "Sent to the board")); a.rebuildSoon() })
            c.addView(a.divider())
            c.addView(seg2(t("สลับหน้าทุก", "Change page every"), listOf("8" to t("8 วิ", "8 s"), "15" to t("15 วิ", "15 s"), "30" to t("30 วิ", "30 s")), st.showEvery) { st.showEvery = it; hub.postRaw("show every $it", t("ส่งให้บอร์ดแล้ว", "Sent to the board")); a.rebuildSoon() })
            c.addView(a.divider())
            c.addView(linkRow(t("📺 โชว์บนบอร์ดเดี๋ยวนี้", "📺 Show on the board now"), "") { hub.postRaw("show now", t("สั่งบอร์ดแล้ว ✓ (แตะจอบอร์ดเพื่อกลับ)", "Sent ✓ (tap the board to go back)")) })
            c.addView(a.divider())
            c.addView(linkRow(t("เลือกหน้าที่จะโชว์ (มีภาพตัวอย่าง)", "Choose show pages (with previews)"), "›") { a.openWebPanel("screen") })
        }
        c.addView(a.divider())
        c.addView(linkRow(t("ตัวละครบนจอบอร์ด", "Character on the board"), charName(st.boardChar) + " ›") { charDialog() })
        c.addView(a.divider())
        c.addView(linkRow(t("🖼️ ทำตัวละครจากรูป / ✏️ วาดเอง", "🖼️ Character from a photo / ✏️ draw your own"), "›") { a.openWebPanel("char") })
        c.addView(a.divider())
        c.addView(linkRow(t("เปลี่ยนคอมร้าน / ลิงก์ใหม่", "Change the shop PC link"), "›") { linkDialog() })
        paintBoard()
        return c
    }
    private fun linkRow(label: String, trail: String, click: () -> Unit) = a.row().apply {
        setOnClickListener { click() }
        addView(a.one(a.tv(label, 14f)), a.flex())
        if (trail.isNotEmpty()) addView(a.one(a.tv(trail, 13f, Ui.accent, 500)).apply { setPadding(a.dp(10), 0, 0, 0) })
    }
    private val CHARS = listOf("devil" to ("ปีศาจน้อยสีแดง" to "Little red devil"), "pencil" to ("ดินสอใส่หมวก" to "Pencil in a hat"), "jelly" to ("เยลลี่สี่เหลี่ยม" to "Square jelly"),
        "inkdrop" to ("หยดหมึก" to "Ink drop"), "heart" to ("หัวใจ" to "Heart"), "crab" to ("ปูน้อย" to "Little crab"), "cloud" to ("ก้อนเมฆ" to "Cloud"))
    private fun charName(id: String) = CHARS.firstOrNull { it.first == id }?.second?.let { t(it.first, it.second) } ?: if (id.isEmpty()) "" else t("ตัวที่วาดเอง", "Your own")
    private fun charDialog() {
        val names = CHARS.map { t(it.second.first, it.second.second) }.toTypedArray()
        a.dialog().setTitle(t("ตัวละครบนจอบอร์ด", "Character on the board"))
            .setSingleChoiceItems(names, CHARS.indexOfFirst { it.first == a.store.boardChar }) { d, w ->
                d.dismiss(); a.store.boardChar = CHARS[w].first; hub.postRaw("char " + CHARS[w].first, t("ส่งให้บอร์ดแล้ว — ตัวบนบอร์ดเปลี่ยนทันที", "Sent — the board changes now")); a.rebuildSoon()
            }.setNeutralButton(t("วาดเอง / จากรูป ›", "Draw / from photo ›")) { _, _ -> a.openWebPanel("char") }
            .setNegativeButton(t("ปิด", "Close"), null).show()
    }
    fun paintBoard() {
        val b = briBar ?: return
        val hold = System.currentTimeMillis() - briAt < 12000
        val v = if (hold && briWant > 0) briWant else hub.scrBri
        if (v > 0) { b.progress = (v / 10 - 1).coerceIn(0, 9); briT?.text = "$v%" } else briT?.text = "–"
    }
}
