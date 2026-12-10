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

    // ================= การ์ดคอมร้าน (หน้าหลัก = แบบย่อในลิ้นชัก · แท็บคอมร้าน = เต็ม) =================
    private var miniImg: ImageView? = null; private var heroImg: ImageView? = null; private var heroOn: Boolean? = null
    private lateinit var sinceL: TextView
    private var lampT: TextView? = null; private var lampSig = -1
    /** v2.54 ภาพโต๊ะคอมในร้าน (จอสว่าง = คอมเปิด · จอดับ = สลีป/ปิด) — บนสุดของแท็บคอมร้าน */
    fun heroInto(col: LinearLayout) {
        heroOn = null
        heroImg = ImageView(a).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER; adjustViewBounds = true; contentDescription = null
            setImageResource(R.drawable.pc_hero_off)
        }
        col.addView(heroImg, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = -a.dp(14); rightMargin = -a.dp(14); topMargin = a.dp(4) })
    }
    fun card(compact: Boolean = false): View {
        val c = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; layoutParams = a.lp(if (compact) 0 else 2) }
        root = c; btns.clear(); btnViews.clear(); miniImg = null; lampT = null
        if (a.store.topic.isEmpty()) { buildLink(c); return c }
        // หัว: (ภาพคอมเล็ก) + สถานะใหญ่ + บรรทัดเล็ก · ขวา = เปิด/ปิดตั้งแต่กี่โมง
        c.addView(LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(a.dp(2), a.dp(2), a.dp(4), 0)
            if (compact) { lampT = a.tv("", 14f, Color.WHITE, 600).apply { gravity = Gravity.CENTER; setSingleLine() }; lampSig = -1; addView(lampT, a.wrap(54, 54)) }
            addView(LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL; setPadding(a.dp(if (compact) 10 else 4), 0, a.dp(8), 0)
                bigT = a.one(a.tv("", if (compact) 18f else 22f, Ui.ink, 600)); addView(bigT)
                addView(LinearLayout(a).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    dot = View(a); addView(dot, LinearLayout.LayoutParams(a.dp(8), a.dp(8)).apply { rightMargin = a.dp(7) })
                    smallT = a.one(a.tv("", 12.5f, Ui.sub)); addView(smallT, a.flex())
                })
            }, a.flex())
            addView(LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.END
                sinceT = a.one(a.tv("", 18f, Ui.ink, 600)).apply { gravity = Gravity.END }; addView(sinceT)
                sinceL = a.one(a.tv("", 11f, Ui.faint)).apply { gravity = Gravity.END }; addView(sinceL)
            })
        })
        pendBox = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(0, a.dp(10), 0, 0) }
        c.addView(pendBox)
        recentBox = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        // ปุ่มแคปซูล 2x2: ปลุก (เขียว) · สลีป (ม่วง) · รีสตาร์ท (ฟ้า) · ปิดคอม (ดำขอบแดง)
        fun pair(l: Triple<String, String, String>, r: Triple<String, String, String>) = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(bigBtn(l.first, l.second, l.third), LinearLayout.LayoutParams(0, a.dp(58), 1f).apply { rightMargin = a.dp(5); bottomMargin = a.dp(9) })
            addView(bigBtn(r.first, r.second, r.third), LinearLayout.LayoutParams(0, a.dp(58), 1f).apply { leftMargin = a.dp(5); bottomMargin = a.dp(9) })
        }
        // v2.57 ปุ่มนูน 4 ปุ่มแถวเดียว: ไอคอนบน + ชื่อล่าง (ปิดคอม = แดง)
        c.addView(LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, a.dp(4), 0, a.dp(6))
            for ((i, b) in listOf(Triple("wake", "sun", t("ปลุก", "Wake")), Triple("sleep", "moon", t("สลีป", "Sleep")), Triple("restart", "restart", t("รีสตาร์ท", "Restart")), Triple("off", "power", t("ปิดคอม", "Shut down"))).withIndex())
                addView(bigBtn(b.first, b.second, b.third), LinearLayout.LayoutParams(0, a.dp(72), 1f).apply { leftMargin = if (i == 0) 0 else a.dp(4); rightMargin = if (i == 3) 0 else a.dp(4) }) })
        noteT = a.tv("", 12.5f, Ui.sub).apply { setPadding(a.dp(6), 0, a.dp(6), a.dp(2)); gravity = Gravity.CENTER; maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        c.addView(noteT)
        pendSig = ""; recentSig = ""
        paint()
        return c
    }
    /** v2.54 การ์ด "รายการล่าสุด" (แท็บคอมร้าน ล่างสุด) */
    fun recentCard(): View {
        val c = a.card()
        c.addView(a.cardHead("history", Ui.lilac, t("รายการล่าสุด", "Recent")))
        recentBox = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(4), a.dp(6), a.dp(4), a.dp(2)) }
        c.addView(recentBox)
        c.addView(a.row().apply {
            gravity = Gravity.CENTER; minimumHeight = a.dp(44); setOnClickListener { openHistory() }
            addView(a.tv(t("ดูประวัติทั้งหมด (7 วัน)", "Full history (7 days)"), 14f, Ui.accent, 500))
            addView(Ic(a, "chev", Ui.accent, 2.4f), a.wrap(18, 18))
        })
        recentSig = ""; paint()
        return c
    }
    private val btnViews = HashMap<String, View>()
    /** ปุ่มแคปซูลนูน: วงไอคอนซ้าย + ชื่อ */
    private fun bigBtn(id: String, ic: String, label: String) = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(a.dp(2), a.dp(6), a.dp(2), a.dp(6))
        isClickable = true; contentDescription = label
        val off = id == "off"
        background = a.keyBg(16f, off); elevation = a.dpf(4f)
        addView(Ic(a, ic, if (off) Ui.offInk else Ui.accentHi, 2.1f), a.wrap(26, 26))
        addView(a.one(a.tv(label, 14.5f, if (off) Ui.offInk else Ui.champ, 500)).apply { gravity = Gravity.CENTER; setPadding(0, a.dp(4), 0, 0) })
        setOnClickListener { tap(id) }
        btnViews[id] = this
    }
    private fun buildLink(c: LinearLayout) {
        c.addView(LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(a).apply { scaleType = ImageView.ScaleType.FIT_CENTER; setImageResource(R.drawable.pc_mini_off) }, a.wrap(62, 48))
            addView(LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(10), 0, 0, 0)
                addView(a.tv(t("คอมร้าน", "Shop PC"), 18f, Ui.ink, 600))
                addView(a.tv(t("ยังไม่ได้เชื่อม — เชื่อมครั้งเดียว แล้วปลุก/สลีป/รีสตาร์ท/ปิดคอม และตั้งค่าบอร์ดได้จากแอปนี้", "Not linked — link once to wake/sleep/restart/shut down the PC and set up the board from this app"), 12.5f, Ui.sub)) }, a.flex())
        })
        c.addView(a.capBtn(t("เชื่อมคอมร้าน", "Link the shop PC"), "link", Ui.pink) { linkDialog() }.apply { layoutParams = a.lp(12) })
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
                val dz = label.contains("🔌") || label.contains("🔄")
                if (main && !dz) setTextColor(Ui.segInk)
                background = if (main) (if (dz) a.rounded(Ui.danger, 16) else Ui.grad(Ui.pink, a.dpf(16f))) else a.rounded(Ui.chip, 16, Ui.line)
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
        fun seg() { segBox.removeAllViews(); segBox.addView(a.segmented(listOf(1, 5, 10, 30).map { "$it" to t("$it นาที", "$it min") }, "$sel", true) { sel = it.toInt(); seg() }, LinearLayout.LayoutParams(-1, -2)) }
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
        val showSince = (st == "on" || st == "off") && hub.stateSince > 0 && p.shut == null
        a.put(sinceT, if (showSince) sinceTxt(hub.stateSince) else "")
        a.put(sinceL, if (showSince) (if (st == "on") t("เปิดตั้งแต่", "on since") else t("ปิดตั้งแต่", "off since")) else "")
        a.put(smallT, small)
        val dc = when (st) { "on" -> Ui.online; "off", "sleeping", "shuttingdown" -> Ui.idle; "waking" -> Ui.pause; "wakefail", "noboard" -> Ui.err; else -> Ui.line }
        if ((dot.tag as? Int) != dc) { dot.tag = dc; dot.background = a.rounded(dc, 5) }
        val lit = st == "on" || st == "waking"
        if (heroOn != lit) { heroOn = lit; heroImg?.setImageResource(if (lit) R.drawable.pc_hero_on else R.drawable.pc_hero_off); miniImg?.setImageResource(if (lit) R.drawable.pc_mini_on else R.drawable.pc_mini_off) }
        lampT?.let { lt ->
            val kind = when { p.shut != null -> 3; st == "on" -> 1; st == "waking" -> 2; st == "off" || st == "sleeping" || st == "shuttingdown" -> 0; st == "wakefail" || st == "noboard" -> 4; else -> 5 }
            if (kind != lampSig) { lampSig = kind
                lt.text = when (kind) { 1 -> t("เปิด", "ON"); 0 -> t("ปิด", "OFF"); 2 -> t("ปลุก", "…"); 3 -> t("ปิด…", "OFF…"); 4 -> "!"; else -> "…" }
                val cols = when (kind) { 1 -> intArrayOf(Color.rgb(217, 255, 239), Ui.online, Color.rgb(31, 148, 103)); 2 -> intArrayOf(Color.rgb(255, 236, 200), Ui.pause, Color.rgb(180, 110, 30)); 3, 4 -> intArrayOf(Color.rgb(255, 200, 190), Ui.err, Color.rgb(150, 40, 30)); else -> intArrayOf(Ui.key1, Ui.key2, Ui.key2) }
                lt.setTextColor(if (kind == 0 || kind == 5) Ui.faint else Color.rgb(6, 42, 29))
                lt.background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; gradientType = android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT; gradientRadius = a.dpf(30f); setGradientCenter(0.4f, 0.3f); colors = cols; setStroke(a.dp(2), Ui.metal2) }
            }
        }
        if (miniImg != null && miniImg?.tag != lit) { miniImg?.tag = lit; miniImg?.setImageResource(if (lit) R.drawable.pc_mini_on else R.drawable.pc_mini_off) }
        for ((id, b) in btnViews) b.alpha = if (hub.btnWhy(id, t) != null) 0.42f else 1f
        a.put(noteT, hub.lastNote); noteT.setTextColor(if (hub.lastNoteBad) Ui.danger else Ui.sub)
        // แถบของค้าง
        val sig = "${pendBox.hashCode()}|${hub.boardDown}|${p.shut?.left}|${p.shut?.re}|${p.sd?.text}|${p.sd?.warn}|${p.sd?.off}|${p.sd?.pend}|${hub.histReady}|${a.store.lang}"
        if (sig != pendSig) {
            pendSig = sig; pendBox.removeAllViews()
            if (hub.boardDown) pendBox.addView(pendBar("wifioff", t("ตัวปลุกออฟไลน์ · ปลุกจากมือถือไม่ได้", "Wake board offline · can't wake from the phone"), t("แตะเพื่อเช็กอีกครั้ง (แอปถามเองทุก 30 วินาที)", "Tap to check again (the app re-checks every 30 s)"), Ui.pause) { hub.askStatus(true); say(t("กำลังเช็คตัวปลุกอีกครั้ง…", "Checking the wake board again…")) })
            p.shut?.let { s ->
                val vr = if (s.re) t("รีสตาร์ท", "restart") else t("ปิด", "shut down")
                pendBox.addView(pendBar(if (s.re) "restart" else "power", if (s.left == null) t("สั่ง${vr}คอมแล้ว รอคอมตอบรับ…", "Sent $vr, waiting for the PC…") else if (s.left > 0) t("คอมจะ${vr}ในอีก ${s.left} วินาที", "The PC will $vr in ${s.left} s") else t("คอมกำลัง$vr…", "The PC is going to $vr…"),
                    t("แตะตรงนี้เพื่อยกเลิกการ$vr", "Tap here to cancel the $vr"), Ui.danger) { hub.cancelPending(t("ยกเลิกการ${vr}คอมแล้ว", "Cancelled the $vr")) })
            }
            p.sd?.let { s ->
                val vb = if (s.off) t("ปิด", "shut down") else t("สลีป", "sleep")
                if (s.warn) pendBox.addView(pendBar("hourglass", t("คอมจะ${vb}ในอีกไม่ถึง 1 นาที", "The PC will $vb in under a minute"), t("คอมทำงานเสร็จแล้ว — แตะตรงนี้เพื่อยกเลิก", "Work is done — tap here to cancel"), Ui.pause) { hub.cancelPending(t("ยกเลิกแล้ว คอมจะไม่$vb", "Cancelled, the PC won't $vb")) })
                else pendBox.addView(pendBar("moon", t("ตั้งไว้: คอมจะ${vb}เมื่อ${s.text}", "Set: the PC will $vb when${s.text}"), if (s.pend) t("ส่งแล้ว รอคอมตอบรับ…", "Sent, waiting for the PC…") else t("แตะเพื่อยกเลิก", "Tap to cancel"), Ui.accent) {
                    confirm(t("ยกเลิก \"คอม${vb}เมื่อ${s.text}\"?", "Cancel \"$vb when${s.text}\"?"), t("คอมจะเปิดอยู่ต่อตามปกติ ไม่${vb}เอง", "The PC stays on as usual"), t("ยกเลิกการ$vb", "Cancel"), false) { hub.cancelPending(t("ยกเลิกแล้ว คอมจะไม่${vb}เอง", "Cancelled")) }
                })
            }
            if (p.shut == null && p.sd == null && !hub.boardDown && hub.histReady) pendBox.addView(a.tv(t("✓ ไม่มีคำสั่งค้าง", "✓ Nothing pending"), 12.5f, Ui.faint).apply { setPadding(a.dp(6), 0, 0, a.dp(8)) })
        }
        // ล่าสุด 3 รายการ (จองที่ไว้ 3 บรรทัดเสมอ — การ์ดไม่ยืดหด)
        val rec = hub.recent(3)
        val rsig = rec.joinToString { it.id } + a.store.lang + recentBox.hashCode()
        if (rsig != recentSig) {
            recentSig = rsig; recentBox.removeAllViews()
            for (i in 0 until 3) {
                val m = rec.getOrNull(i)
                recentBox.addView(LinearLayout(a).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = a.dp(38)
                    addView(a.tv(if (m != null) hhmm(m.t) else "", 14f, Ui.accent, 600).apply { minWidth = a.dp(54) })
                    addView(View(a).apply { background = a.rounded(if (m == null) Color.TRANSPARENT else if (m.c.kind == "cmd") Ui.pause else Color.rgb(113, 200, 255), 4) }, LinearLayout.LayoutParams(a.dp(7), a.dp(7)).apply { rightMargin = a.dp(10) })
                    addView(a.one(a.tv(if (m == null) (if (i == 0) t("ยังไม่มีเหตุการณ์", "Nothing yet") else "") else if (m.c.kind == "cmd") PcHub.cmdLabel(m.c, m.text, t) else PcHub.firstLine(m.text), 14f, Color.rgb(220, 220, 228))), a.flex())
                })
                if (i < 2) recentBox.addView(View(a).apply { setBackgroundColor(Ui.line2) }, LinearLayout.LayoutParams(-1, a.dp(1)))
            }
        }
    }
    /** แถบของค้าง (แคปซูล): ส้ม = กำลังจะปิด/รีสตาร์ท · เหลือง = ตัวปลุกออฟไลน์/ใกล้สลีป · ม่วง = ตั้งไว้ · ปุ่ม ✕ ขวา = ยกเลิก */
    private fun pendBar(ic: String, big: String, small: String, col: Int, tap: () -> Unit) = LinearLayout(a).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(a.dp(14), a.dp(7), a.dp(7), a.dp(7)); minimumHeight = a.dp(56)
        val cols = intArrayOf(Ui.offTop, Ui.offBot)
        val edge = when (col) { Ui.danger -> Ui.accent; Ui.pause -> Ui.pause; else -> Ui.metal2 }
        background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, cols).apply { cornerRadius = a.dpf(18f); setStroke(a.dp(1), Ui.withAlpha(edge, 170)) }
        elevation = a.dpf(4f)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = a.dp(9) }
        isClickable = true; setOnClickListener { tap() }
        addView(Ic(a, ic, Color.WHITE, 2.3f), a.wrap(24, 24))
        addView(LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(10), 0, a.dp(6), 0)
            addView(a.tv(big, 15f, Color.WHITE, 600)); addView(a.tv(small, 12f, Ui.withAlpha(Color.WHITE, 200))) }, a.flex())
        addView(a.one(a.tv(t("ยกเลิก", "Cancel"), 14f, Ui.offTop, 600)).apply { gravity = Gravity.CENTER; setPadding(a.dp(14), 0, a.dp(14), 0); minHeight = a.dp(40); background = a.rounded(Color.WHITE, 20) })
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
        // ภาพหน้าจอคอม
        val s2 = a.card(); col.addView(s2)
        pShotAt = a.one(a.tv("", 12.5f, Ui.faint))
        s2.addView(a.cardHead("camera", Ui.sky, t("ภาพหน้าจอคอม", "PC screenshot"), pShotAt))
        val frame = android.widget.FrameLayout(a).apply {
            background = a.rounded(Ui.soft, 20, Ui.line2); layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, a.dp(190)).apply { setMargins(0, a.dp(8), 0, a.dp(10)) }
            clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            pShotT = a.tv(t("ยังไม่มีภาพ — กดปุ่มด้านล่าง", "No picture yet — tap the button below"), 13f, Ui.faint).apply { gravity = Gravity.CENTER }
            addView(pShotT, android.widget.FrameLayout.LayoutParams(-1, -1))
            pShotImg = ImageView(a).apply { scaleType = ImageView.ScaleType.FIT_CENTER; contentDescription = t("ภาพหน้าจอคอม (แตะเพื่อขยาย)", "PC screenshot (tap to enlarge)"); setOnClickListener { shotFull() } }
            addView(pShotImg, android.widget.FrameLayout.LayoutParams(-1, -1))
        }
        s2.addView(frame)
        s2.addView(pageBtn(t("ดูภาพหน้าจอตอนนี้", "Get a screenshot now"), "eye", Ui.pink) { if (!blocked()) hub.pcShot() })
        // จอคอม
        val s1 = a.card(); col.addView(s1)
        pScrSt = a.one(a.tv("", 12.5f, Ui.sub))
        pScrBtn = a.one(a.tv(t("ปิดจอคอม", "Turn PC screen off"), 14.5f, Ui.capInk, 600)).apply {
            gravity = Gravity.CENTER; minHeight = a.dp(46); setPadding(a.dp(18), 0, a.dp(18), 0); background = Ui.grad(Ui.lilac, a.dpf(23f)); elevation = a.dpf(3f)
            setOnClickListener { if (blocked()) return@setOnClickListener; hub.pcScreen(if (hub.pcScrNow() == "off" || hub.pcScrNow() == "dim") "on" else "off") }
        }
        s1.addView(a.row().apply {
            addView(a.badge("pc", Ui.mint))
            addView(LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(12), 0, a.dp(8), 0)
                addView(a.tv(t("จอคอม", "PC screen"), 16f, Ui.ink, 600)); addView(pScrSt) }, a.flex())
            addView(pScrBtn)
        })
        s1.addView(a.tv(t("ปิดจอ = จอดับเฉยๆ โปรแกรมบนคอมยังทำงานต่อ · ขยับเมาส์ที่ร้าน หรือกดปุ่มนี้อีกครั้งเพื่อเปิด", "Screen off only turns the display off; programs keep running · move the mouse at the shop or tap again to turn it on"), 12f, Ui.faint).apply { setPadding(a.dp(4), a.dp(6), a.dp(4), 0) })
        // เพลงที่คอม
        val s3 = a.card(); col.addView(s3)
        val musSt = a.one(a.tv("", 12.5f, Ui.faint)).apply { gravity = Gravity.END; maxWidth = a.dp(150) }; pMusSt = musSt
        s3.addView(a.cardHead("music", Ui.pink, t("เพลงที่คอมร้าน", "Music on the PC"), musSt))
        val musIn = EditText(a).apply {
            hint = t("ชื่อเพลง หรือศิลปิน", "Song or artist"); setSingleLine(); setText(a.store.pcMusQ); imeOptions = EditorInfo.IME_ACTION_SEARCH
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); setTextColor(Ui.ink); setHintTextColor(Ui.faint); typeface = Ui.font(a)
            background = null; setPadding(a.dp(10), a.dp(12), a.dp(12), a.dp(12))
        }
        s3.addView(LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(a.dp(16), 0, a.dp(6), 0); background = a.rounded(Ui.soft, 28, Ui.line2)
            addView(Ic(a, "music", Ui.faint, 2f), a.wrap(20, 20)); addView(musIn, a.flex())
        }, a.lp(8))
        val playPc = { val q = musIn.text.toString().trim(); if (q.isEmpty()) say(t("พิมพ์ชื่อเพลงก่อน", "Type a song first")) else if (!blocked()) { a.store.pcMusQ = q; hub.pcMusic("play", q) } }
        musIn.setOnEditorActionListener { _, _, _ -> playPc(); true }
        s3.addView(pageBtn(t("เล่นที่คอมร้าน", "Play on the PC"), "play", Ui.pink) { playPc() }.apply { (layoutParams as LinearLayout.LayoutParams).topMargin = a.dp(10) })
        s3.addView(LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, a.dp(2))
            for ((m, ic, l) in listOf(Triple("pause", "pause", t("หยุด/เล่น", "Pause")), Triple("next", "next", t("ต่อไป", "Next")), Triple("down", "voldown", t("เบาลง", "Quieter")), Triple("up", "volup", t("ดังขึ้น", "Louder"))))
                addView(LinearLayout(a).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; minimumHeight = a.dp(64); background = a.rounded(Ui.chip, 20, Ui.line2); isClickable = true; contentDescription = l
                    addView(Ic(a, ic, Ui.ink, 2.2f), a.wrap(22, 22)); addView(a.one(a.tv(l, 12f, Ui.sub, 500)).apply { setPadding(0, a.dp(3), 0, 0) })
                    setOnClickListener { if (!blocked()) hub.pcMusic(m) }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(a.dp(3), 0, a.dp(3), 0) })
        })
        // ทัชแพด
        col.addView(LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(a.dp(8), a.dp(8), a.dp(16), a.dp(8)); minimumHeight = a.dp(64)
            background = Ui.grad(Ui.sky, a.dpf(32f)); elevation = a.dpf(4f); isClickable = true; contentDescription = t("ทัชแพด", "Touchpad")
            setOnClickListener { openPad() }
            addView(android.widget.FrameLayout(a).apply { background = a.rounded(Color.argb(34, 0, 0, 0), 99)
                addView(Ic(a, "touchpad", Ui.capInk, 2.2f), android.widget.FrameLayout.LayoutParams(a.dp(22), a.dp(22), Gravity.CENTER)) }, a.wrap(46, 46))
            addView(LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(12), 0, a.dp(8), 0)
                addView(a.tv(t("ทัชแพด", "Touchpad"), 16f, Ui.capInk, 600)); addView(a.tv(t("ใช้มือถือแทนเมาส์ (มือถือต้องต่อ Wi-Fi ร้าน)", "Use the phone as a mouse (phone must be on the shop Wi-Fi)"), 12f, Color.argb(190, 20, 18, 24))) }, a.flex())
            addView(Ic(a, "chev", Ui.capInk, 2.4f), a.wrap(22, 22))
        }, a.lp(12))
        col.addView(recentCard())
        shownShot = ""
        col.post {
            paintPage()
            val v = hub.pcScrNow()
            if (!blocked(false) && hub.scrWait != "asking" && (v == null || System.currentTimeMillis() / 1000 - (hub.pcScr?.second ?: 0) > 60)) hub.pcScrAsk()
        }
    }
    private fun pageBtn(label: String, ic: String, cols: IntArray, click: () -> Unit) = a.capBtn(label, ic, cols, 52, click).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, a.dp(8)) }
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
            it.setTextColor(if (v == "on" && !back && hub.scrWait.isEmpty()) Ui.online else Ui.sub)
        }
        pScrBtn?.let { a.put(it, if (v == "off" || v == "dim") t("เปิดจอคอม", "Turn screen on") else t("ปิดจอคอม", "Turn screen off")); it.alpha = if (why) 0.42f else 1f }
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
        d.window?.setBackgroundDrawable(OrbBg())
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
        fun seg() { segBox.removeAllViews(); segBox.addView(a.segmented(listOf("main" to t("เฉพาะที่สำคัญ", "Important only"), "all" to t("รวมเช็คสถานะ/ปรับจอ", "Include status checks")), if (all) "all" else "main", true) { all = it == "all"; seg(); fill() }, LinearLayout.LayoutParams(-1, -2)) }
        seg(); col.addView(segBox); col.addView(list); fill()
        d.setContentView(ScrollView(a).apply { addView(col) }); d.show()
    }

    // ================= ส่วน "บอร์ดตัวปลุก" =================
    private var briT: TextView? = null; private var briBar: SeekBar? = null; private var briWant = -1; private var briAt = 0L
    private var bClock: TextView? = null
    /** v2.54 แท็บบอร์ด: ภาพจอบอร์ด · ความสว่าง · โหมดโชว์ · ตัวละคร · เปลี่ยนลิงก์ */
    fun boardInto(col: LinearLayout) {
        // ภาพจอบอร์ด (กรอบจอ + ลูกแก้ว + นาฬิกา)
        col.addView(android.widget.FrameLayout(a).apply {
            setPadding(a.dp(30), a.dp(8), a.dp(30), a.dp(4))
            addView(LinearLayout(a).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(a.dp(14), a.dp(12), a.dp(18), a.dp(12))
                background = android.graphics.drawable.LayerDrawable(arrayOf<android.graphics.drawable.Drawable>(
                    a.rounded(Color.rgb(32, 31, 38), 26, Color.rgb(64, 63, 74)),
                    android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(Color.rgb(43, 31, 110), Color.rgb(18, 12, 48))).apply { cornerRadius = a.dpf(16f) })).apply { setLayerInset(1, a.dp(10), a.dp(10), a.dp(10), a.dp(10)) }
                elevation = a.dpf(10f)
                addView(MicButton(a).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, a.wrap(110, 110))
                addView(LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(4), 0, 0, 0)
                    bClock = a.tv("", 34f, Ui.ink, 600); addView(bClock)
                    addView(a.tv(t("แตะเพื่อปลุกคอม", "Tap to wake the PC"), 12f, Color.rgb(200, 196, 230))) }, a.flex())
            }, android.widget.FrameLayout.LayoutParams(-1, a.dp(146)))
        }, a.lp(4))
        col.addView(LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, a.dp(10), 0, a.dp(2))
            val on = !hub.boardDown && hub.state != "noboard"
            addView(a.chipT((if (on) "● " else "○ ") + (if (on) t("ตัวปลุกออนไลน์", "Board online") else t("ตัวปลุกไม่ตอบ", "Board not answering")), if (on) Ui.online else Ui.err, Ui.chip))
        })
        tickClock()
        if (a.store.topic.isEmpty()) {
            val c = a.card(); col.addView(c)
            c.addView(a.item("link", Ui.pink, t("เชื่อมคอมร้านก่อน", "Link the shop PC first"), t("แล้วตั้งค่าบอร์ดได้ที่นี่", "then set up the board here"), a.chev()) { linkDialog() })
            return
        }
        // ความสว่าง
        val c1 = a.card(); col.addView(c1)
        briT = a.tv("–", 20f, Ui.accent, 600)
        c1.addView(a.cardHead("sun", Ui.peach, t("ความสว่างจอ", "Screen brightness"), briT))
        briBar = SeekBar(a).apply {
            max = 9; contentDescription = t("ความสว่างจอตัวปลุก", "Wake-board brightness"); splitTrack = false
            val tr = android.graphics.drawable.LayerDrawable(arrayOf<android.graphics.drawable.Drawable>(a.rounded(Ui.soft, 26, Ui.line2),
                android.graphics.drawable.ClipDrawable(android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.rgb(255, 173, 199), Color.rgb(255, 197, 138))).apply { cornerRadius = a.dpf(26f) }, Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL)))
            tr.setId(0, android.R.id.background); tr.setId(1, android.R.id.progress)
            progressDrawable = tr
            thumb = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(Color.WHITE); setSize(a.dp(40), a.dp(40)); setStroke(a.dp(3), Color.rgb(255, 214, 226)) }
            thumbOffset = a.dp(4); minimumHeight = a.dp(48); setPadding(a.dp(20), 0, a.dp(20), 0)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: SeekBar?, v: Int, user: Boolean) { if (user) briT?.text = "${(v + 1) * 10}%" }
                override fun onStartTrackingTouch(b: SeekBar?) {}
                override fun onStopTrackingTouch(b: SeekBar?) { val v = ((b?.progress ?: 9) + 1) * 10; briWant = v; briAt = System.currentTimeMillis(); hub.send("screen", false, "bright $v") }
            })
        }
        c1.addView(briBar, LinearLayout.LayoutParams(-1, a.dp(52)).apply { topMargin = a.dp(8); bottomMargin = a.dp(6) })
        c1.addView(a.divider(0))
        val dimOn = hub.scrAt > 0 && hub.scrDim
        c1.addView(a.item("moon", Ui.lilac, t("หรี่เองเมื่อไม่มีคนแตะ", "Dim when untouched"), t("ประหยัดจอตอนไม่มีใครใช้", "Saves the screen when nobody uses it"),
            a.tog(dimOn, t("หรี่เองเมื่อไม่มีคนแตะ", "Dim when untouched")) { hub.scrDim = it; hub.scrAt = System.currentTimeMillis() / 1000; hub.send("screen", false, "dim " + if (it) "on" else "off") }))
        // โหมดโชว์
        val st = a.store
        val c2 = a.card(); col.addView(c2)
        c2.addView(a.item("show", Ui.lilac, t("โหมดโชว์", "Show mode"), t("โชว์ลายสักวนบนจอให้ลูกค้าดู", "Loops tattoo pages for customers"),
            a.tog(st.showOn == "on", t("โหมดโชว์", "Show mode")) { st.showOn = if (it) "on" else "off"; hub.postRaw("show ${st.showOn}", t("ส่งให้บอร์ดแล้ว", "Sent to the board")) }))
        if (st.showOn == "on") {
            c2.addView(a.tv(t("เริ่มเมื่อไม่มีคนแตะ", "Start after idle"), 13f, Ui.sub, 500).apply { setPadding(a.dp(4), a.dp(10), 0, a.dp(6)) })
            c2.addView(a.segmented(listOf("30" to t("30 วิ", "30 s"), "60" to t("1 นาที", "1 min"), "120" to t("2 นาที", "2 min"), "300" to t("5 นาที", "5 min")), st.showIdle, true) { st.showIdle = it; hub.postRaw("show idle $it", t("ส่งให้บอร์ดแล้ว", "Sent to the board")); a.rebuildSoon() })
            c2.addView(a.tv(t("สลับหน้าทุก", "Change page every"), 13f, Ui.sub, 500).apply { setPadding(a.dp(4), a.dp(12), 0, a.dp(6)) })
            c2.addView(a.segmented(listOf("8" to t("8 วิ", "8 s"), "15" to t("15 วิ", "15 s"), "30" to t("30 วิ", "30 s")), st.showEvery, true) { st.showEvery = it; hub.postRaw("show every $it", t("ส่งให้บอร์ดแล้ว", "Sent to the board")); a.rebuildSoon() })
            c2.addView(a.capBtn(t("โชว์บนบอร์ดตอนนี้", "Show on the board now"), "play", Ui.pink) { hub.postRaw("show now", t("สั่งบอร์ดแล้ว ✓ (แตะจอบอร์ดเพื่อกลับ)", "Sent ✓ (tap the board to go back)")) }.apply { layoutParams = a.lp(14) })
            c2.addView(a.item("grid", null, t("เลือกหน้าที่จะโชว์", "Choose show pages"), t("มีภาพตัวอย่าง", "With previews"), a.chev()) { a.openWebPanel("screen") }.apply { setPadding(0, a.dp(8), 0, 0) })
        }
        // ตัวละคร
        val c3 = a.card(); col.addView(c3)
        c3.addView(a.cardHead("sparkle", Ui.pink, t("ตัวละครบนจอบอร์ด", "Character on the board"), a.trailT(charName(st.boardChar), Ui.sub)))
        c3.addView(LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(0, a.dp(10), 0, a.dp(2))
            addView(a.capBtn(t("เลือก", "Choose"), "grid", Ui.pink) { charDialog() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = a.dp(5) })
            addView(a.capBtn(t("วาดเอง", "Draw"), "pencil", Ui.peach) { a.openWebPanel("char") }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = a.dp(5) })
        })
        // เปลี่ยนลิงก์
        val c4 = a.card(); col.addView(c4)
        c4.addView(a.item("link", null, t("เปลี่ยนคอมร้าน / ลิงก์ใหม่", "Change the shop PC link"), null, a.chev()) { linkDialog() })
        paintBoard()
    }
    private fun tickClock() {
        val v = bClock ?: return
        if (!v.isAttachedToWindow && v.text.isNotEmpty()) return
        a.put(v, java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date()))
        v.postDelayed({ tickClock() }, 15000)
    }
    private val CHARS = listOf("pencil" to ("ดินสอใส่หมวก" to "Pencil in a hat"), "jelly" to ("เยลลี่สี่เหลี่ยม" to "Square jelly"),
        "inkdrop" to ("หยดหมึก" to "Ink drop"), "heart" to ("หัวใจ" to "Heart"), "crab" to ("ปูน้อย" to "Little crab"), "cloud" to ("ก้อนเมฆ" to "Cloud"))
    private fun charName(id: String) = if (id == "devil") t("ปีศาจน้อย (เลิกใช้แล้ว — เลือกตัวใหม่ได้)", "Little devil (retired — pick a new one)") else CHARS.firstOrNull { it.first == id }?.second?.let { t(it.first, it.second) } ?: if (id.isEmpty()) "" else t("ตัวที่วาดเอง", "Your own")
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
