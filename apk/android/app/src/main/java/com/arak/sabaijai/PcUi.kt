// Sabaijai v2.58 — หน้าจอคอมร้าน + ตัวปลุก ในแอป Android (หน้าตาใหม่ตามต้นแบบ แชท13)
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
    private var icBox: android.widget.FrameLayout? = null; private var icV: Ic? = null; private var dot: View? = null
    private var bigT: TextView? = null; private var labelT: TextView? = null; private var sinceT: TextView? = null
    private var pendBox: LinearLayout? = null; private var noteT: TextView? = null; private var recentBox: LinearLayout? = null
    private var mainBtn: LinearLayout? = null; private var tiles = ArrayList<Pair<String, View>>(); private var scrTileT: TextView? = null
    private var pendSig = ""; private var recentSig = ""
    private val tick = object : Runnable { override fun run() { if (root != null) { paint(); hub.tick() }; a.window.decorView.postDelayed(this, 1000) } }
    private var ticking = false
    private var lastTick = 0L

    // ================= การ์ดคอมร้าน (หน้าหลัก = สถานะ + ปุ่มใหญ่ปุ่มเดียว + 3 ช่อง · แท็บคอมร้าน = สถานะเต็ม) =================
    private var home = false
    fun heroCard(onHome: Boolean): View {
        home = onHome
        val c = a.card()
        root = c; btnViews.clear(); tiles.clear(); bound.clear(); mainBtn = null; scrTileT = null; recentBox = null
        if (a.store.topic.isEmpty()) { buildLink(c); return c }
        // แถวสถานะ: ไอคอนคอม (เขียว/เทา) · "คอมร้าน" + สถานะใหญ่ · เช็กเมื่อ
        c.addView(a.row().apply {
            icBox = android.widget.FrameLayout(a).apply { icV = Ic(a, "pc", Ui.off, 2f); addView(icV, android.widget.FrameLayout.LayoutParams(a.dp(24), a.dp(24), Gravity.CENTER)) }
            addView(icBox, a.wrap(46, 46))
            addView(a.col().apply {
                setPadding(a.dp(12), 0, a.dp(6), 0)
                labelT = a.tv(if (onHome) t("คอมร้าน", "Shop PC") else t("สถานะตอนนี้", "Right now"), 13f, Ui.sub).apply { setSingleLine() }; addView(labelT)
                addView(a.row().apply {
                    dot = View(a); addView(dot, LinearLayout.LayoutParams(a.dp(9), a.dp(9)).apply { rightMargin = a.dp(8) })
                    bigT = a.tv("", 21f, Ui.ink, 600).apply { setSingleLine(); a.fit(this, 14, 21) }; addView(bigT, LinearLayout.LayoutParams(0, a.dp(30), 1f))
                })
            }, a.flex())
            sinceT = a.tv("", 12f, Ui.faint).apply { gravity = Gravity.END; maxLines = 2 }; addView(sinceT)
        })
        if (onHome) {
            mainBtn = a.btn(t("ปลุกคอม", "Wake the PC"), "sun") {}
            bind("main", mainBtn!!, "primary")
            c.addView(mainBtn, a.lp(14))
            c.addView(a.row().apply {
                fun add(id: String, v: View) { tiles.add(id to v); addView(v, LinearLayout.LayoutParams(0, a.dp(64), 1f).apply { setMargins(a.dp(4), 0, a.dp(4), 0) }) }
                add("shot", a.tile(t("ดูหน้าจอคอม", "See PC screen"), "camera") {}.also { bind("shotHome", it, "tile") })
                add("scr", a.tile(t("ปิดจอคอม", "Screen off"), "screenoff") {}.also { bind("scr", it, "tile") })
                add("all", a.tile(t("ทุกคำสั่ง ›", "All commands ›"), "grid") { openPcPage() })
                setPadding(0, a.dp(8), 0, 0); (layoutParams as? LinearLayout.LayoutParams)?.let { it.leftMargin = -a.dp(4); it.rightMargin = -a.dp(4) }
            }, LinearLayout.LayoutParams(-1, -2).apply { leftMargin = -a.dp(4); rightMargin = -a.dp(4) })
        }
        // แถบคำสั่งค้าง / ข้อความล่าสุด (สูงคงที่ 44dp บรรทัดเดียว — มีหรือไม่มี ตำแหน่งเท่าเดิม)
        pendBox = a.row().apply { setPadding(a.dp(12), 0, a.dp(4), 0); layoutParams = a.lp(10).apply { height = a.dp(44) } }
        c.addView(pendBox)
        pendSig = ""; recentSig = ""
        paint()
        // v2.61 หน้าหลักถามสถานะจอคอมด้วย (ปุ่มปิด/เปิดจอต้องตรงกับจอจริง) — ถามเงียบๆ ไม่เกินทุก 5 นาที
        if (onHome) c.post { if (hub.state == "on" && hub.scrWait.isEmpty() && (hub.pcScr == null || System.currentTimeMillis() / 1000 - (hub.pcScr?.second ?: 0) > 300)) hub.pcScrAsk() }
        return c
    }

    // ================= v2.61 สถานะปุ่มกลาง: ทุกปุ่มคอมร้านใช้ตัวนี้ (หน้าหลัก + แท็บคอมร้าน ตรงกันเสมอ) =================
    /** mode: idle ปกติ · pending กำลังทำ (กดซ้ำไม่ได้) · on สถานะเปิด/เลือกอยู่ · fail ไม่ตอบ (แตะลองใหม่) · off ใช้ไม่ได้ (จาง แตะแล้วบอกเหตุ) · danger ปุ่มแดง */
    class BS(val mode: String, val label: String, val ic: String, val why: String? = null)
    private class Bound(val id: String, val v: View, val kind: String) { var sig = "" }
    private val bound = ArrayList<Bound>()
    private fun bind(id: String, v: View, kind: String) {
        bound.removeAll { it.v === v }
        val b = Bound(id, v, kind); bound.add(b)
        v.setOnClickListener { press(id) }
        paintBound(b)
    }
    /** เหตุที่ทำคำสั่งที่ต้องให้คอมตื่นไม่ได้ตอนนี้ / null = ทำได้ */
    private fun asleepWhy(): String? {
        if (hub.stale() || hub.state == "unknown") return null
        return when (hub.state) {
            "off", "sleeping" -> t("คอมหลับอยู่ — ปลุกคอมก่อน", "The PC is asleep — wake it first")
            "shuttingdown" -> t("คอมกำลังปิด", "The PC is shutting down")
            "waking" -> t("คอมกำลังตื่น รอสักครู่", "The PC is waking up, wait a moment")
            else -> null
        }
    }
    fun stateOf(id: String): BS {
        val p = hub.pending; val st = hub.state; val shut = hub.pendNow().shut
        val waking = p == "wake" || st == "waking"
        when (id) {
            "main" -> {
                if (shut != null) {
                    val vr = if (shut.re) t("รีสตาร์ท", "restart") else t("ปิดคอม", "shutdown")
                    return if (hub.cancelling()) BS("pending", t("กำลังยกเลิก", "Cancelling"), "hourglass") else BS("danger", t("ยกเลิกการ$vr", "Cancel the $vr"), "x")
                }
                if (waking) return BS("pending", t("กำลังปลุกคอม", "Waking the PC"), "hourglass")
                if (p == "sleep") return BS("pending", t("กำลังสั่งให้หลับ", "Putting it to sleep"), "hourglass")
                if (hub.failNow("wake")) return BS("fail", t("ตัวปลุกไม่ตอบ — แตะลองใหม่", "No answer — tap to retry"), "x")
                if (hub.failNow("sleep")) return BS("fail", t("คอมไม่ตอบ — แตะลองใหม่", "No answer — tap to retry"), "x")
                return if (st == "on") BS("idle", t("ให้คอมหลับ", "Put the PC to sleep"), "moon") else BS("idle", t("ปลุกคอม", "Wake the PC"), "sun")
            }
            "wake" -> {
                if (waking) return BS("pending", t("กำลังปลุก", "Waking"), "hourglass")
                if (hub.failNow("wake")) return BS("fail", t("ไม่ตอบ — ลองใหม่", "No answer — retry"), "x")
                if (st == "on" && shut == null && !hub.stale()) return BS("on", t("เปิดอยู่แล้ว", "Already on"), "check", t("คอมเปิดอยู่แล้ว ไม่ต้องปลุก", "The PC is already on"))
                return BS("idle", t("ปลุกคอม", "Wake"), "sun")
            }
            "sleep" -> {
                if (p == "sleep") return BS("pending", t("กำลังสั่งหลับ", "Sleeping"), "hourglass")
                if (hub.failNow("sleep")) return BS("fail", t("ไม่ตอบ — ลองใหม่", "No answer — retry"), "x")
                if ((st == "off" || st == "sleeping") && !hub.stale()) return BS("on", t("หลับอยู่แล้ว", "Already asleep"), "moon", t("คอมหลับอยู่แล้ว", "The PC is already asleep"))
                val w = hub.btnWhy("sleep", t)
                return BS(if (w != null) "off" else "idle", t("ให้คอมหลับ", "Put to sleep"), "moon", w)
            }
            "restart", "off" -> {
                val re = id == "restart"
                if (p == (if (re) "restart" else "shutdown")) return BS("pending", if (re) t("กำลังสั่งรีสตาร์ท", "Restarting") else t("กำลังสั่งปิด", "Shutting down"), "hourglass")
                if (hub.failNow(if (re) "restart" else "shutdown")) return BS("fail", t("ไม่ตอบ — ลองใหม่", "No answer — retry"), "x")
                if (shut != null && shut.re == re) return BS("on", if (re) t("กำลังจะรีสตาร์ท", "Restarting soon") else t("กำลังจะปิด", "Shutting down soon"), if (re) "restart" else "power", hub.btnWhy(id, t))
                val w = hub.btnWhy(id, t)
                return BS(if (w != null) "off" else if (re) "idle" else "danger", if (re) t("รีสตาร์ทคอม", "Restart") else t("ปิดคอม", "Shut down"), if (re) "restart" else "power", w)
            }
            "scr" -> {
                val w = asleepWhy()
                if (w != null) return BS("off", t("ปิดจอคอม", "Screen off"), "screenoff", w)
                if (hub.scrWait == "setting") return BS("pending", if (hub.scrWant == "off") t("กำลังปิดจอ", "Turning off") else t("กำลังเปิดจอ", "Turning on"), "hourglass")
                if (hub.scrFailNow()) return BS("fail", if (hub.scrFailWhat == "on") t("เปิดจอไม่สำเร็จ", "Screen on failed") else t("ปิดจอไม่สำเร็จ", "Screen off failed"), "x")
                return if (hub.pcScrNow() == "off") BS("on", t("เปิดจอคอม", "Screen on"), "pc") else BS("idle", t("ปิดจอคอม", "Screen off"), "screenoff")
            }
            "shot", "shotHome" -> {
                val home = id == "shotHome"
                val w = asleepWhy()
                if (w != null) return BS("off", if (home) t("ดูหน้าจอคอม", "See PC screen") else t("ถ่ายภาพหน้าจอคอมตอนนี้", "Take a PC screenshot now"), "camera", w)
                if (hub.shotWaiting()) return BS("pending", if (hub.shotState == "slow") t("เน็ตคอมช้า กำลังรอภาพ", "Slow, still waiting") else t("กำลังขอภาพ", "Getting picture"), "hourglass")
                if (hub.shotState in listOf("noreply", "sendfail", "fail") || hub.shotState.startsWith("err:")) return BS("fail", if (home) t("ไม่ได้ภาพ — ลองใหม่", "No picture — retry") else t("ไม่ได้ภาพ — แตะลองใหม่", "No picture — tap to retry"), "x")
                return BS("idle", if (home) t("ดูหน้าจอคอม", "See PC screen") else t("ถ่ายภาพหน้าจอคอมตอนนี้", "Take a PC screenshot now"), "camera")
            }
        }
        if (id.startsWith("mus:")) {
            val m = id.removePrefix("mus:")
            val label = when (m) { "pause" -> if (hub.pcPlayKnown && !hub.pcPlaying) t("เล่นต่อ", "Play") else t("พักเพลง", "Pause"); "next" -> t("ต่อไป", "Next"); "down" -> t("เบาลง", "Quieter"); else -> t("ดังขึ้น", "Louder") }
            val ic = when (m) { "pause" -> if (hub.pcPlayKnown && !hub.pcPlaying) "play" else "pause"; "next" -> "next"; "down" -> "voldown"; else -> "volup" }
            val w = asleepWhy()
            if (w != null) return BS("off", label, ic, w)
            if (hub.musWait && hub.musWhat == m) return BS("pending", t("กำลังสั่ง", "Sending"), "hourglass")
            if (hub.failNow("mus:$m")) return BS("fail", t("ไม่ตอบ", "No answer"), "x")
            return BS("idle", label, ic)
        }
        return BS("idle", id, "help")
    }
    private fun press(id: String) {
        val s = stateOf(id)
        if (s.mode == "pending") { say(t("กำลังทำอยู่ รอคอมตอบสักครู่", "Working on it, waiting for the PC")); return }
        if (s.why != null) { say(s.why); paint(); return }
        when (id) {
            "main" -> { val shut = hub.pendNow().shut; if (shut != null) hub.cancelPending("") else tap(if (hub.state == "on") "sleep" else "wake") }
            "wake", "sleep", "restart", "off" -> tap(id)
            "scr" -> { val off = hub.pcScrNow() == "off"; hub.pcScreen(if (off) "on" else "off") }
            "shotHome" -> { hub.pcShot(); openPcPage() }
            "shot" -> hub.pcShot()
            else -> if (id.startsWith("mus:")) hub.pcMusic(id.removePrefix("mus:"))
        }
        paint()
    }
    /** วาดปุ่มตามสถานะ: สีพื้น/ขอบ/ไอคอน/ชื่อ เปลี่ยนพร้อมกัน — ขนาดเท่าเดิมทุกสถานะ (ไม่กระโดด) */
    private fun paintBound(b: Bound) {
        val s = stateOf(b.id)
        val sig = "${s.mode}|${s.label}|${s.ic}|${a.store.lang}|${Ui.dark}"
        if (sig == b.sig) return
        b.sig = sig
        val v = b.v as? LinearLayout ?: return
        val ic = v.getChildAt(0) as? Ic; val tx = v.getChildAt(1) as? TextView
        val tile = b.kind == "tile"; val r = if (tile) 14 else if (b.kind == "primary") 16 else 14
        val base = if (s.mode == "danger") "danger" else b.kind
        val (bg, fg, icc) = when (s.mode) {
            "pending" -> Triple(if (base == "primary") a.rounded(Ui.withAlpha(Ui.accent, 200), r) else a.rounded(Ui.accentSoft, r, Ui.withAlpha(Ui.accent, 90)), if (base == "primary") Ui.accentInk else Ui.accent, if (base == "primary") Ui.accentInk else Ui.accent)
            "on" -> Triple(a.rounded(Ui.accentSoft, r, Ui.accent), Ui.accent, Ui.accent)
            "fail" -> Triple(a.rounded(Ui.withAlpha(Ui.danger, 30), r, Ui.danger), Ui.danger, Ui.danger)
            else -> when (base) {
                "primary" -> Triple(a.rounded(Ui.accent, r), Ui.accentInk, Ui.accentInk)
                "danger" -> Triple(a.rounded(Color.TRANSPARENT, r, Ui.withAlpha(Ui.danger, 140)), Ui.danger, Ui.danger)
                "tile" -> Triple(a.rounded(Ui.soft, r, Ui.line), Ui.ink, Ui.sub)
                else -> Triple(a.rounded(Ui.soft, r, Ui.line), Ui.ink, Ui.ink)
            }
        }
        v.background = bg
        ic?.let { it.name = s.ic; it.color = icc; it.invalidate() }
        tx?.let { a.put(it, s.label); it.setTextColor(fg) }
        v.alpha = if (s.mode == "off") 0.4f else 1f
        v.contentDescription = s.label + when (s.mode) { "pending" -> t(" (กำลังทำ)", " (working)"); "off" -> t(" (ใช้ไม่ได้ตอนนี้)", " (unavailable now)"); "on" -> t(" (เลือกอยู่)", " (selected)"); else -> "" }
    }
    private fun paintAllBound() { for (b in bound) paintBound(b) }
    private val btnViews = HashMap<String, View>()
    private fun buildLink(c: LinearLayout) {
        c.addView(a.row().apply {
            addView(android.widget.FrameLayout(a).apply { background = a.rounded(Ui.offSoft, 14); addView(Ic(a, "pc", Ui.off, 2f), android.widget.FrameLayout.LayoutParams(a.dp(24), a.dp(24), Gravity.CENTER)) }, a.wrap(46, 46))
            addView(a.col().apply { setPadding(a.dp(12), 0, 0, 0)
                addView(a.tv(t("คอมร้าน · ยังไม่ได้เชื่อม", "Shop PC · not linked"), 17f, Ui.ink, 500))
                addView(a.tv(t("เชื่อมครั้งเดียว แล้วปลุก/ให้คอมหลับ/รีสตาร์ท/ปิดคอม และตั้งค่าบอร์ดได้จากแอปนี้", "Link once to wake, sleep, restart or shut down the PC and set up the board from this app"), 13f, Ui.sub)) }, a.flex())
        })
        c.addView(a.btn(t("เชื่อมคอมร้าน", "Link the shop PC"), "link") { linkDialog() }, a.lp(14))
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

    private fun say(s: String) = hub.note(s, false, info = true)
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
        p.sd?.let { l.add(t("ตั้งไว้ให้คอม${if (it.off) "ปิด" else "หลับ"}เมื่อ${if (it.warn) "ทำงานเสร็จ" else it.text} — ถ้าเลือกด้านล่าง ที่ตั้งไว้นี้จะถูกยกเลิก", "Set to ${if (it.off) "shut down" else "sleep"} when work is done — choosing below replaces it")) }
        return if (l.isEmpty()) "" else t("\n\nที่ตั้งไว้ตอนนี้:\n• ", "\n\nAlready set:\n• ") + l.joinToString("\n• ")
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
            for ((label, main, cb) in opts()) col.addView(a.tv(label, 14.5f, if (main) Ui.accentInk else Ui.ink, 500).apply {
                gravity = Gravity.CENTER; setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12))
                val dz = label.contains("🔌") || label.contains("🔄")
                background = if (main) a.rounded(if (dz) Ui.danger else Ui.accent, 14) else a.rounded(Ui.soft, 14, Ui.line)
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
    fun pressForTest(id: String) = press(id)
    fun chooseForTest(i: Int) { val l = testOpts?.invoke() ?: return; dlg?.dismiss(); l[i]() }
    fun bigForTest() = (bigT?.text ?: "").toString() + " | " + (labelT?.text ?: "") + " | " + (sinceT?.text ?: "")
    fun pendTapForTest(): Boolean { val b = pendBox ?: return false; if (!b.isClickable) return false; b.performClick(); return true }
    fun pendTextForTest(): String { val b = pendBox ?: return ""; val sb = StringBuilder(); fun walk(v: View) { if (v is TextView) sb.append(v.text).append(" / ") else if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }; walk(b); return sb.toString() }
    fun pageTextForTest() = listOfNotNull(pScrSt?.text, pShotAt?.text, pMusSt?.text).joinToString(" | ")
    fun pageClose() { a.store.tab = "home"; a.rebuildSoon() }
    fun applyLink(text: String): Boolean { val tp = hub.pickTopic(text) ?: return false; a.store.topic = tp; a.linkedNow(); return true }
    private fun sleepDialog() = choose("sleep", t("ให้คอมหลับ", "Put the PC to sleep"), { val b = hub.busyNow(t); bdWarn(t("หลับ", "sleep")) + b.second + pendText(hub.pendNow()) }) {
        val b = hub.busyNow(t)
        val now = Triple(t("หลับเลยตอนนี้", "Sleep now") + if (b.first) t("\n(งานที่คอมทำอยู่จะหยุด)", "\n(the running work will stop)") else "", !b.first) { hub.send("sleep") }
        val later = Triple(t("หลับเมื่อทำงานเสร็จ\nรอจนคอมว่างต่อเนื่อง แล้วค่อยหลับ", "Sleep when work is done\nwait until the PC is idle, then sleep"), b.first) { pickIdle("sleep") }
        if (b.first) listOf(later, now) else listOf(now, later)
    }
    private fun offDialog() = choose("off", t("ปิดคอม", "Shut down"), {
        val b = hub.busyNow(t)
        bdWarn(t("ปิด", "shut down")) + b.second + pendText(hub.pendNow()) + t("\n\nปิดคอม = โปรแกรมที่เปิดอยู่ถูกปิดหมด งานที่ไม่ได้เซฟจะหาย\n⚠️ เปิดเครื่องครั้งหน้าอาจค้างตอนบูต (เรื่อง RAM) — ถ้าแค่ไม่อยู่ร้าน ใช้ 😴 หลับ ดีกว่า", "\n\nShutting down closes every program; unsaved work is lost\n⚠️ The next start-up may hang at boot (RAM issue) — if you're just away, 😴 Sleep is better")
    }) {
        val b = hub.busyNow(t)
        val now = Triple(t("🔌 ปิดคอมเลยตอนนี้", "🔌 Shut down now") + (if (b.first) t("\n(งานที่คอมทำอยู่จะหยุด)", "\n(the running work will stop)") else "") + t("\nมีเวลา 15 วินาทีให้กดยกเลิก", "\nyou have 15 seconds to cancel"), !b.first) { hub.send("shutdown") }
        val later = Triple(t("ปิดคอมเมื่อทำงานเสร็จ\nรอจนคอมว่างต่อเนื่อง แล้วค่อยปิด", "Shut down when work is done\nwait until the PC is idle, then shut down"), b.first) { pickIdle("off") }
        if (b.first) listOf(later, now) else listOf(now, later)
    }
    private fun restartDialog() = choose("restart", t("รีสตาร์ทคอม", "Restart the PC"), {
        val b = hub.busyNow(t)
        (if (hub.boardDown) t("⚠️ ตัวปลุกออฟไลน์อยู่ — ถ้ารีสตาร์ทแล้วคอมค้างหรือเน็ตไม่กลับมา จะสั่งอะไรจากมือถือไม่ได้\n\n", "⚠️ The wake board is offline — if the PC hangs after restarting, you can't control it from the phone\n\n") else "") +
            b.second + pendText(hub.pendNow()) + t("\n\nรีสตาร์ท = ปิดโปรแกรมทั้งหมด แล้วเปิดเครื่องใหม่เอง งานที่ไม่ได้เซฟจะหาย", "\n\nRestart closes every program and starts the PC again; unsaved work is lost") +
            (if (b.first) t("\nงานที่คอมทำอยู่จะหยุด", "\nThe running work will stop") else "") + t("\nมีเวลา 15 วินาทีให้กดยกเลิก", "\nYou have 15 seconds to cancel")
    }) { listOf(Triple(t("🔄 รีสตาร์ทคอมเลย", "🔄 Restart now"), true) { hub.send("restart") }) }
    private fun pickIdle(act: String) {
        val vb = if (act == "off") t("ปิด", "shut down") else t("หลับ", "sleep")
        var sel = a.store.idleMin
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(22), a.dp(6), a.dp(22), 0) }
        box.addView(a.tv(t("นับเมื่อคอมไม่มีงานทำแล้ว (ทุกโปรเจกต์) — ถ้ากลับมามีงาน จะเริ่มนับใหม่", "Counted once the PC has nothing to do (any project) — restarts if work comes back"), 13.5f, Ui.sub))
        val segBox = LinearLayout(a).apply { setPadding(0, a.dp(12), 0, 0) }
        fun seg() { segBox.removeAllViews(); segBox.addView(a.seg(listOf(1, 5, 15, 30).map { "$it" to t("$it นาที", "$it min") }, "$sel") { sel = it.toInt(); seg() }, LinearLayout.LayoutParams(-1, -2)) }
        seg(); box.addView(segBox)
        a.dialog().setTitle(t("ให้คอมว่างนานแค่ไหนก่อน$vb?", "How long idle before it will $vb?")).setView(box)
            .setPositiveButton(t("ตกลง", "OK")) { _, _ -> a.store.idleMin = sel; hub.postRaw("sleepdone busy $sel" + if (act == "off") " off" else "", t("ตั้งแล้ว: คอมจะ${vb}เมื่อทำงานเสร็จ แล้วว่าง $sel นาที", "Set: the PC will $vb after it is idle for $sel min")) }
            .setNegativeButton(t("ยกเลิก", "Cancel"), null).show()
    }
    private fun confirm(title: String, msg: String, yes: String, danger: Boolean, cb: () -> Unit) {
        a.dialog().setTitle(title).setMessage(msg).setPositiveButton(yes) { _, _ -> cb() }.setNegativeButton(t("ปิด", "Close"), null).show()
    }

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
        if (hub.noteNow() != lastNoteSeen) { lastNoteSeen = hub.noteNow(); noteAt = System.currentTimeMillis() }
        paintPage(); paintBoardCard(); paintBoard()
        val big = bigT ?: return
        if (root == null || a.store.topic.isEmpty() || !big.isAttachedToWindow && big.text.isNotEmpty()) return
        val st = hub.state; val p = hub.pendNow()
        val scr = hub.pcScrNow()?.let { " · " + when (it) { "on" -> t("จอเปิด", "screen on"); "off" -> t("จอดับ", "screen off"); else -> t("จอหรี่", "screen dim") } } ?: ""
        var bigS = when {
            p.shut != null -> if (p.shut.re) t("กำลังจะรีสตาร์ท", "About to restart") else t("กำลังจะปิด", "About to shut down")
            st == "on" -> t("เปิดอยู่", "On") + scr
            st == "off" || st == "sleeping" || st == "shuttingdown" -> t("หลับอยู่", "Asleep")
            st == "waking" -> t("กำลังปลุกคอม", "Waking up")
            st == "wakefail" -> t("ปลุกไม่ขึ้น", "Didn't wake up")
            st == "noboard" -> t("ตัวปลุกไม่ตอบ", "Wake board silent")
            else -> t("กำลังเช็กสถานะ", "Checking")
        }
        a.put(big, bigS)
        val lit = st == "on" || st == "waking"
        val dc = when (st) { "on" -> Ui.on; "off", "sleeping", "shuttingdown" -> Ui.off; "waking" -> Ui.warn; "wakefail", "noboard" -> Ui.danger; else -> Ui.line }
        dot?.let { if ((it.tag as? Int) != dc) { it.tag = dc; it.background = a.rounded(dc, 5) } }
        val ik = if (st == "waking") "w" else if (st == "on") "on" else "off"
        icBox?.let { if (it.tag != ik) { it.tag = ik; it.background = a.rounded(when (ik) { "on" -> Ui.onSoft; "w" -> Ui.warnSoft; else -> Ui.offSoft }, 14); icV?.color = when (ik) { "on" -> Ui.on; "w" -> Ui.warn; else -> Ui.off } } }
        val noAns = hub.failCmd.isNotEmpty() && !hub.failCmd.startsWith("mus") && hub.failNow(hub.failCmd)   // คำสั่งเพิ่งไม่ตอบ → มุมขวาบอกว่าสถานะนี้เป็นของล่าสุดที่รู้ (สีแดง)
        sinceT?.setTextColor(if (noAns) Ui.danger else Ui.faint)
        if (noAns && hub.stateAt > 0) sinceT?.let { a.put(it, t("ไม่ตอบ · ล่าสุด", "No answer · last") + "\n" + hhmm(hub.stateAt)) } else
        sinceT?.let { a.put(it, if (hub.stateAt > 0) t("เช็กเมื่อ", "Checked") + "\n" + (if (hub.stale()) t("กำลังเช็ก", "checking") else hhmm(hub.stateAt)) else if (!hub.online) t("กำลัง\nเชื่อมต่อ", "Connecting") else "") }
        // ปุ่มทุกปุ่ม (ปุ่มใหญ่ · ปิดจอ · ดูหน้าจอ · 4 ปุ่มคำสั่ง · เพลงที่คอม) วาดจากสถานะกลางตัวเดียว
        paintAllBound()
        noteT?.let { val n = if (hub.noteSrc == "scr" || hub.boardDown) "" else hub.noteNow()   // เรื่องจอ โชว์ที่การ์ดจอคอมที่เดียว
            a.put(it, n.ifEmpty { t("รีสตาร์ท/ปิดคอม ถามยืนยันก่อน และมีเวลา 15 วิให้ยกเลิก", "Restart and shut down ask first and give you 15 s to cancel") }); it.setTextColor(if (n.isEmpty()) Ui.sub else if (hub.lastNoteBad) Ui.danger else if (hub.lastNoteWait) Ui.accent else Ui.sub) }
        // แถบค้าง: สำคัญสุดอันเดียว
        val box = pendBox ?: return
        val age = System.currentTimeMillis() - noteAt
        val fresh = hub.noteNow().isNotEmpty() && age < 30_000
        val hot = hub.noteNow().isNotEmpty() && age < 6_000   // ข้อความเพิ่งขึ้น 6 วิแรก อยู่บนแถบ "หลับเองเมื่อเสร็จ"
        val canc = hub.cancelling()
        val sig = "${box.hashCode()}|${hub.boardDown}|${p.shut?.left}|${p.shut?.re}|${p.sd?.text}|${p.sd?.warn}|${p.sd?.off}|${p.sd?.pend}|${hub.histReady}|${a.store.lang}|$fresh|$hot|$canc|${hub.noteNow()}|${hub.lastNoteBad}|${hub.lastNoteWait}|$st|${hub.claudeNow()}|${hub.claudeTitle}"
        if (sig != pendSig) {
            pendSig = sig
            when {
                hub.boardDown -> bar(box, "wifioff", t("ตัวปลุกไม่ตอบ — กดปลุกได้ แต่คอมอาจไม่ตื่น", "The wake board isn't answering — waking may not work"), t("เช็กใหม่", "Check"), true, Ui.danger) { hub.askStatus(true); say(t("กำลังเช็กตัวปลุกอีกครั้ง", "Checking the wake board again")) }
                p.shut != null -> { val s2 = p.shut!!; val vr = if (s2.re) t("รีสตาร์ท", "restart") else t("ปิด", "shut down")
                    if (canc) bar(box, "hourglass", t("กำลังยกเลิกการ${vr} รอคอมยืนยัน", "Cancelling the $vr, waiting for the PC"), null, true, Ui.accent) {}
                    else bar(box, if (s2.re) "restart" else "power", if (s2.left == null) t("สั่ง${vr}คอมแล้ว รอคอมตอบรับ", "Sent $vr, waiting for the PC") else if (s2.left > 0) t("คอมจะ${vr}ในอีก ${s2.left} วินาที", "The PC will $vr in ${s2.left} s") else t("คอมกำลัง$vr", "The PC is going to $vr"), t("ยกเลิก", "Cancel"), true, Ui.danger) { hub.cancelPending("") } }
                hot -> noteBar(box)
                p.sd != null -> { val s2 = p.sd!!; val vb = if (s2.off) t("ปิด", "shut down") else t("หลับ", "sleep")
                    if (canc) bar(box, "hourglass", t("กำลังยกเลิก รอคอมยืนยัน", "Cancelling, waiting for the PC"), null, true, Ui.accent) {}
                    else bar(box, if (s2.warn) "hourglass" else "clock", if (s2.warn) t("คอมจะ${vb}ในอีกไม่ถึง 1 นาที", "The PC will $vb in under a minute") else if (s2.pend) t("ส่งแล้ว รอคอมตอบรับ", "Sent, waiting for the PC") else t("จะ${vb}เองเมื่อ${s2.text}", hub.sdMinutes().let { m -> if (m > 0) (if (s2.off) "Shuts down" else "Sleeps") + " after work, once idle $m min" else (if (s2.off) "Shuts down" else "Sleeps") + " when the work is done" }), t("ยกเลิก", "Cancel"), true, Ui.accent) { hub.cancelPending("") } }
                fresh -> noteBar(box)
                hub.claudeNow() && hub.claudeTitle.isNotEmpty() -> bar(box, "sparkle", hub.claudeTitle, null, false) {}
                st == "wakefail" -> bar(box, "x", t("เช็กว่าคอมเสียบสายแลนและมีไฟเข้า แล้วลองอีกครั้ง", "Check the PC's LAN cable and power, then try again"), null, true, Ui.danger) {}
                st == "noboard" -> bar(box, "wifioff", t("ตัวปลุกไม่ตอบ แต่ยังรับคำสั่งได้ — กดปลุกคอมได้เลย", "The board isn't answering but still takes commands"), null, true) {}
                else -> bar(box, "check", if (hub.histReady || hub.online) t("ไม่มีคำสั่งค้าง", "Nothing scheduled") else t("กำลังเชื่อมต่อ", "Connecting"), null, false) {}
            }
        }
        paintRecent()
    }
    private var lastNoteSeen = ""; private var noteAt = 0L
    /** ข้อความล่าสุด: กำลังรอ = นาฬิกาทราย สีหลัก · สำเร็จ = ✓ · ไม่สำเร็จ = ✕ แดง (เดิมทุกอันขึ้น ✓ แม้ยังรอ) */
    private fun noteBar(box: LinearLayout) = when {
        hub.lastNoteBad -> bar(box, "x", hub.noteNow(), null, true, Ui.danger) {}
        hub.lastNoteWait -> bar(box, "hourglass", hub.noteNow(), null, true, Ui.accent) {}
        hub.noteInfo -> bar(box, "help", hub.noteNow(), null, true, Ui.accent) {}   // เหตุผลที่กดไม่ได้ = ไม่ใช่ ✓
        else -> bar(box, "check", hub.noteNow().removeSuffix("✓").removePrefix("✓").trim(), null, false) {}   // ไอคอน ✓ อยู่แล้ว ไม่ต้องซ้ำในข้อความ
    }
    /** แถบเดียว: ไอคอน + ข้อความ (ย่อให้พอดี ไม่ตัด) + ปุ่มขวา (ยกเลิก/เช็กใหม่) — act = พื้นเหลืองอ่อน */
    private fun bar(box: LinearLayout, ic: String, text: String, action: String?, act: Boolean, color: Int = Ui.warn, tap: () -> Unit) {
        box.removeAllViews()
        box.background = a.rounded(if (!act) Ui.soft else if (color == Ui.accent) Ui.accentSoft else if (color == Ui.danger) Ui.withAlpha(Ui.danger, 26) else Ui.warnSoft, 12)
        box.addView(Ic(a, ic, if (act) color else if (ic == "check") Ui.on else Ui.faint, 2f), a.wrap(20, 20))
        box.addView(a.tv(text, 13f, if (act) Ui.ink else Ui.sub).apply { setSingleLine(); a.fit(this, 9, 13); gravity = Gravity.CENTER_VERTICAL; setPadding(a.dp(8), 0, a.dp(4), 0) }, LinearLayout.LayoutParams(0, -1, 1f))
        if (action != null) box.addView(a.tv(action, 14f, color, 500).apply { gravity = Gravity.CENTER; setPadding(a.dp(10), 0, a.dp(10), 0); setSingleLine() }, LinearLayout.LayoutParams(-2, -1))
        box.isClickable = action != null
        if (action != null) box.setOnClickListener { tap() } else box.setOnClickListener(null)
    }
    private fun paintRecent() {
        val rb = recentBox ?: return
        val rec = hub.recent(3)
        val rsig = rec.joinToString { it.id } + a.store.lang + rb.hashCode()
        if (rsig == recentSig) return
        recentSig = rsig; rb.removeAllViews()
        for (i in 0 until 3) {
            val m = rec.getOrNull(i)
            if (i > 0) rb.addView(View(a).apply { setBackgroundColor(Ui.line) }, LinearLayout.LayoutParams(-1, a.dp(1)))
            rb.addView(a.row().apply {
                minimumHeight = a.dp(36)
                addView(a.tv(if (m != null) hhmm(m.t) else "", 13.5f, Ui.faint).apply { minWidth = a.dp(52) })
                addView(a.one(a.tv(if (m == null) (if (i == 0) t("ยังไม่มีเหตุการณ์", "Nothing yet") else "") else if (m.c.kind == "cmd") PcHub.cmdLabel(m.c, m.text, t) else PcHub.firstLine(m.text), 13.5f, Ui.ink)), a.flex())
            })
        }
    }

    // ================= หน้า "คอมร้าน" =================
    private var pScrSt: TextView? = null; private var pScrSeg: LinearLayout? = null; private var pScrKey = ""
    private var pShotImg: ImageView? = null; private var pShotT: TextView? = null; private var pShotAt: TextView? = null; private var pMusSt: TextView? = null
    private var dimmable = ArrayList<View>()
    private var shownShot = ""
    fun openPcPage() { a.store.tab = "pc"; a.rebuildSoon() }
    /** แท็บคอมร้าน: คำสั่งคอม · หลับเองเมื่อทำงานเสร็จ · จอคอม · เพลงที่คอม · ทัชแพด · ล่าสุด */
    fun pageInto(col: LinearLayout) {
        if (a.store.topic.isEmpty()) return
        dimmable.clear()
        col.addView(a.sec(t("คำสั่งคอม", "PC commands")))
        val c1 = a.card()
        fun pair(l: View, r: View) = a.row().apply { addView(l, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = a.dp(4) }); addView(r, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = a.dp(4) }) }
        fun b(id: String, ic: String, label: String, kind: String) = a.btn(label, ic, kind, true) {}.also { bind(id, it, kind) }
        c1.addView(pair(b("wake", "sun", t("ปลุกคอม", "Wake"), "tonal"), b("sleep", "moon", t("ให้คอมหลับ", "Sleep"), "tonal")))
        c1.addView(pair(b("restart", "restart", t("รีสตาร์ทคอม", "Restart"), "tonal"), b("off", "power", t("ปิดคอม", "Shut down"), "danger")), a.lp(8))
        noteT = a.tv("", 12f, Ui.faint).apply { minLines = 2; maxLines = 3; setPadding(a.dp(2), a.dp(10), a.dp(2), 0) }
        c1.addView(noteT)
        col.addView(c1)

        col.addView(a.sec(t("ให้คอมหลับเองเมื่อทำงานเสร็จ", "Sleep by itself when work is done")))
        val c2 = a.card()
        sdBox = a.col(); sdKey = ""; c2.addView(sdBox)
        sdSt = a.tv("", 12.5f, Ui.sub).apply { setSingleLine(); a.fit(this, 9, 12); setPadding(a.dp(2), a.dp(8), a.dp(2), 0) }
        c2.addView(sdSt, LinearLayout.LayoutParams(-1, a.dp(26)))
        c2.addView(a.tv(t("นับเมื่อคอมไม่มีงานทำแล้ว ถ้ากลับมามีงาน จะเริ่มนับใหม่", "Counts once the PC is idle; restarts if work comes back"), 12f, Ui.faint).apply { setPadding(a.dp(2), a.dp(2), a.dp(2), 0) })
        col.addView(c2)

        col.addView(a.sec(t("จอคอม", "PC screen")))
        val c3 = a.card()
        pScrSeg = a.col(); pScrKey = ""; c3.addView(pScrSeg)
        pScrSt = a.tv("", 12.5f, Ui.sub).apply { setSingleLine(); setPadding(a.dp(2), a.dp(6), a.dp(2), 0) }; c3.addView(pScrSt)
        val frame = android.widget.FrameLayout(a).apply {
            background = a.rounded(Ui.soft, 14, Ui.line); clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            pShotT = a.tv(t("ยังไม่มีภาพ — กดปุ่มด้านล่าง", "No picture yet — tap the button below"), 13f, Ui.faint).apply { gravity = Gravity.CENTER }
            addView(pShotT, android.widget.FrameLayout.LayoutParams(-1, -1))
            pShotImg = ImageView(a).apply { scaleType = ImageView.ScaleType.FIT_CENTER; contentDescription = t("ภาพหน้าจอคอม (แตะเพื่อขยาย)", "PC screenshot (tap to enlarge)"); setOnClickListener { shotFull() } }
            addView(pShotImg, android.widget.FrameLayout.LayoutParams(-1, -1))
        }
        c3.addView(frame, LinearLayout.LayoutParams(-1, a.dp(170)).apply { topMargin = a.dp(10) })
        pShotAt = a.tv("", 12f, Ui.faint).apply { setSingleLine(); setPadding(a.dp(2), a.dp(6), a.dp(2), 0) }; c3.addView(pShotAt)
        c3.addView(a.btn(t("ถ่ายภาพหน้าจอคอมตอนนี้", "Take a PC screenshot now"), "camera", "tonal", true) {}.also { bind("shot", it, "tonal") }, a.lp(8))
        col.addView(c3)

        col.addView(a.sec(t("เพลงที่คอม", "Music on the PC")))
        val c4 = a.card()
        val musIn = EditText(a).apply {
            hint = t("ชื่อเพลง หรือศิลปิน", "Song or artist"); setSingleLine(); setText(a.store.pcMusQ); imeOptions = EditorInfo.IME_ACTION_SEARCH
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f); setTextColor(Ui.ink); setHintTextColor(Ui.faint); typeface = Ui.font(a)
            background = null; setPadding(a.dp(10), 0, a.dp(6), 0)
        }
        val playPc = { val q = musIn.text.toString().trim(); if (q.isEmpty()) say(t("พิมพ์ชื่อเพลงก่อน", "Type a song first")) else if (hub.musWait) say(t("กำลังสั่งคอมอยู่ รอสักครู่", "Still waiting for the PC")) else if (!blocked()) { a.store.pcMusQ = q; hub.pcMusic("play", q) } }
        musIn.setOnEditorActionListener { _, _, _ -> playPc(); true }
        c4.addView(a.row().apply {
            setPadding(a.dp(14), 0, a.dp(5), 0); background = a.rounded(Ui.soft, 23, Ui.line)
            addView(Ic(a, "music", Ui.faint, 2f), a.wrap(20, 20)); addView(musIn, LinearLayout.LayoutParams(0, -1, 1f))
            addView(android.widget.FrameLayout(a).apply {
                background = a.rounded(Ui.accent, 18); isClickable = true; contentDescription = t("เล่นที่คอมร้าน", "Play on the PC"); setOnClickListener { playPc() }
                addView(Ic(a, "play", Ui.accentInk, 2f), android.widget.FrameLayout.LayoutParams(a.dp(16), a.dp(16), Gravity.CENTER))
            }, a.wrap(36, 36))
        }, LinearLayout.LayoutParams(-1, a.dp(48)))
        c4.addView(a.row().apply {
            setPadding(0, a.dp(8), 0, 0)
            for ((m, ic, l) in listOf(Triple("pause", "pause", t("พักเพลง", "Pause")), Triple("next", "next", t("ต่อไป", "Next")), Triple("down", "voldown", t("เบาลง", "Quieter")), Triple("up", "volup", t("ดังขึ้น", "Louder"))))
                addView(a.tile(l, ic) {}.also { bind("mus:$m", it, "tile") }, LinearLayout.LayoutParams(0, a.dp(60), 1f).apply { setMargins(a.dp(3), 0, a.dp(3), 0) })
        })
        pMusSt = a.tv("", 12f, Ui.faint).apply { setSingleLine(); a.fit(this, 9, 12); setPadding(a.dp(2), a.dp(6), a.dp(2), 0) }
        c4.addView(pMusSt, LinearLayout.LayoutParams(-1, a.dp(24)))
        col.addView(c4)

        val l = a.list()
        a.add(l, a.item("touchpad", t("ทัชแพด", "Touchpad"), t("ใช้มือถือเป็นเมาส์ของคอม (มือถือต้องต่อ Wi-Fi ร้าน)", "Use the phone as the PC mouse (phone on the shop Wi-Fi)"), a.chev()) { openPad() })
        col.addView(l)

        col.addView(a.sec(t("ล่าสุด", "Recent")))
        val c5 = a.card().apply { setPadding(a.dp(14), a.dp(6), a.dp(14), a.dp(6)) }
        recentBox = a.col(); c5.addView(recentBox)
        c5.addView(a.tv(t("ดูประวัติ 7 วัน", "See 7-day history"), 14f, Ui.accent, 500).apply { minHeight = a.dp(44); gravity = Gravity.CENTER_VERTICAL; setOnClickListener { openHistory() } })
        col.addView(c5)
        recentSig = ""; shownShot = ""
        col.post {
            paint()
            val v = hub.pcScrNow()
            if (!blocked(false) && hub.scrWait != "asking" && (v == null || System.currentTimeMillis() / 1000 - (hub.pcScr?.second ?: 0) > 60)) hub.pcScrAsk()
        }
    }
    /** คอมต้องตื่นก่อน → บอกเหตุผลจริง (หลับ/กำลังตื่น/กำลังปิด) บนแถบข้อความ */
    private fun blocked(tell: Boolean = true): Boolean {
        val w = asleepWhy()
        if (w != null && tell) say(w)
        return w != null
    }
    private var sdBox: LinearLayout? = null; private var sdSt: TextView? = null; private var sdKey = ""
    private fun paintPage() {
        if (pScrSt?.isAttachedToWindow != true) return
        val why = blocked(false)
        val v = hub.pcScrNow(); val back = hub.pcScr?.third == true
        // ไฮไลต์ย้ายทันทีที่กด (ไปที่ค่าที่สั่ง) + บอก "กำลังปิดจอ" · คอมไม่ตอบ = กลับไปค่าจริง · ไม่รู้สถานะ = ไม่ไฮไลต์อันไหน
        val setting = hub.scrWait == "setting"
        val badS0 = if (hub.scrFailNow()) hub.scrFailWhat else ""
        val selS = if (setting) hub.scrWant else when (v) { "off" -> "off"; "on", "dim" -> "on"; else -> "" }
        val badS = badS0   // ตัวที่สั่งแล้วไม่ตอบ = แดง (ตรงกับปุ่มแดงหน้าหลัก)
        val key = selS + badS + a.store.lang + why + setting
        if (key != pScrKey) { pScrKey = key; pScrSeg?.removeAllViews(); pScrSeg?.addView(a.seg(listOf("on" to t("จอเปิด", "Screen on"), "off" to t("จอดับ", "Screen off")), selS, badS) { if (!blocked() && !setting) hub.pcScreen(it) }.apply { alpha = if (why) 0.4f else 1f }, LinearLayout.LayoutParams(-1, -2)) }
        pScrSt?.let {
            a.put(it, when {
                why -> asleepWhy() ?: ""
                setting -> if (hub.scrWant == "off") t("กำลังปิดจอคอม รอคอมตอบ", "Turning the PC screen off, waiting") else t("กำลังเปิดจอคอม รอคอมตอบ", "Turning the PC screen on, waiting")
                hub.scrFailNow() && hub.scrWait == "noreply" -> t("คอมไม่ตอบ — จอคอมยังไม่เปลี่ยน แตะเลือกใหม่เพื่อลองอีกครั้ง", "No answer — the screen didn't change, try again")
                hub.scrFailNow() && hub.scrWait == "sendfail" -> t("ส่งไม่ได้ — เช็กเน็ตมือถือ", "Couldn't send — check the internet")
                hub.scrWait == "asking" && v == null -> t("กำลังถามคอมว่าจอเปิดอยู่ไหม", "Asking the PC about its screen")
                v == "on" && back -> t("มีคนใช้คอมอยู่ จอเลยเปิด", "Someone is using the PC, so the screen is on")
                v == "on" -> t("จอเปิดอยู่", "Screen is on")
                v == "off" -> t("จอดับอยู่ (โปรแกรมยังทำงานต่อ)", "Screen is off (programs keep running)")
                v == "dim" -> t("จอหรี่อยู่", "Screen is dim")
                else -> t("ยังไม่รู้สถานะจอ", "Screen state unknown") })
            it.setTextColor(if (setting) Ui.accent else if (hub.scrFailNow()) Ui.danger else Ui.sub)
        }
        // หลับเองเมื่อเสร็จ: ค่าจริงจากคอม · เพิ่งกด = ไฮไลต์ที่เลือก + "รอคอมยืนยัน"
        sdBox?.let { box ->
            val waiting = hub.sdWaiting()
            val real = hub.sdMinutes().let { if (it == -1) a.store.idleMin else it }
            val cur = if (waiting) hub.sdWant else real
            val opts = (listOf(0, 5, 15, 30) + (if (cur !in listOf(0, 5, 15, 30) && cur > 0) listOf(cur) else emptyList())).sorted()
            val k = "$cur|$waiting|${a.store.lang}|$why|${opts.size}"
            if (k != sdKey) {
                sdKey = k; box.removeAllViews()
                box.addView(a.seg(opts.map { "$it" to (if (it == 0) t("ไม่ต้อง", "Off") else t("$it นาที", "$it min")) }, "$cur") { sel ->
                    if (blocked() || hub.sdWaiting()) return@seg
                    val m = sel.toInt(); if (m > 0) a.store.idleMin = m
                    hub.setSleepDone(m); paint()
                }.apply { alpha = if (why) 0.4f else 1f }, LinearLayout.LayoutParams(-1, -2))
            }
            sdSt?.let {
                a.put(it, when {
                    why -> asleepWhy() ?: ""
                    waiting -> if (hub.sdWant == 0) t("กำลังยกเลิก รอคอมยืนยัน", "Turning off, waiting for the PC") else t("กำลังตั้ง ${hub.sdWant} นาที รอคอมยืนยัน", "Setting ${hub.sdWant} min, waiting for the PC")
                    cur == 0 -> t("ตอนนี้: ไม่ได้ตั้ง — คอมไม่หลับเอง", "Now: off — the PC won't sleep by itself")
                    else -> t("ตอนนี้: คอมจะหลับเมื่อทำงานเสร็จแล้วว่าง $cur นาที", "Now: sleeps after work is done and idle $cur min") })
                it.setTextColor(if (waiting) Ui.accent else Ui.sub)
            }
        }
        val sh = hub.shot
        if (sh != null && sh.first != shownShot) {
            shownShot = sh.first
            try { val b = android.util.Base64.decode(sh.third, android.util.Base64.DEFAULT); pShotImg?.setImageBitmap(BitmapFactory.decodeByteArray(b, 0, b.size)); pShotT?.text = "" } catch (_: Exception) {}
        }
        pShotAt?.let { a.put(it, when {
            hub.shotState == "asking" -> t("กำลังขอภาพ", "Asking for a picture"); hub.shotState == "slow" -> t("เน็ตคอมช้า กำลังรอภาพ", "Slow connection, waiting")
            hub.shotState == "noreply" -> t("คอมไม่ตอบ", "No answer"); hub.shotState == "sendfail" -> t("ส่งไม่ได้ — เช็กเน็ต", "Couldn't send — check the internet")
            hub.shotState == "fail" -> t("รับภาพไม่ครบ — กดใหม่", "Incomplete — try again"); hub.shotState.startsWith("err:") -> hub.shotState.removePrefix("err:")
            sh != null -> t("ภาพเมื่อ ", "Taken ") + hhmm(sh.second) + t(" · แตะภาพเพื่อขยาย", " · tap to enlarge"); else -> "" }) }
        pMusSt?.let { a.put(it, hub.musNow().ifEmpty { t("พิมพ์ชื่อเพลงแล้วกด ▶ หรือพูด “…ที่คอม” ที่หน้าหลัก", "Type a song and tap ▶, or say “…on the PC” on Home") }) }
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
        d.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Ui.bg))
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
        fun seg() { segBox.removeAllViews(); segBox.addView(a.seg(listOf("main" to t("เฉพาะที่สำคัญ", "Important only"), "all" to t("รวมเช็กสถานะ/ปรับจอ", "Include status checks")), if (all) "all" else "main") { all = it == "all"; seg(); fill() }, LinearLayout.LayoutParams(-1, -2)) }
        seg(); col.addView(segBox); col.addView(list); fill()
        d.setContentView(ScrollView(a).apply { addView(col) }); d.show()
    }

    // ================= แท็บบอร์ด =================
    private var briT: TextView? = null; private var briBar: SeekBar? = null; private var briWant = -1; private var briAt = 0L
    // v2.61 การ์ดสถานะบอร์ด: วาดใหม่ทุกครั้งที่สถานะเปลี่ยน (เดิมคำนวณครั้งเดียว และไม่รู้ก็ขึ้นออนไลน์) + บรรทัดผลการตั้งค่าล่าสุด
    private var bdBox: android.widget.FrameLayout? = null; private var bdIc: Ic? = null; private var bdDot: View? = null; private var bdT: TextView? = null; private var bdAt: TextView? = null; private var bdNote: TextView? = null
    fun boardInto(col: LinearLayout) {
        bound.clear(); root = null; bigT = null
        col.addView(a.card().apply {
            addView(a.row().apply {
                bdBox = android.widget.FrameLayout(a).apply { bdIc = Ic(a, "chip", Ui.off, 2f); addView(bdIc, android.widget.FrameLayout.LayoutParams(a.dp(24), a.dp(24), Gravity.CENTER)) }
                addView(bdBox, a.wrap(46, 46))
                addView(a.col().apply { setPadding(a.dp(12), 0, 0, 0)
                    addView(a.tv(t("บอร์ดที่ร้าน (ตัวปลุกคอม)", "Shop board (wakes the PC)"), 13f, Ui.sub))
                    addView(a.row().apply { bdDot = View(a); addView(bdDot, LinearLayout.LayoutParams(a.dp(9), a.dp(9)).apply { rightMargin = a.dp(8) }); bdT = a.tv("", 21f, Ui.ink, 600).apply { setSingleLine(); a.fit(this, 14, 21) }; addView(bdT, LinearLayout.LayoutParams(0, a.dp(30), 1f)) })
                }, a.flex())
                bdAt = a.tv("", 12f, Ui.faint).apply { gravity = Gravity.END; maxLines = 2 }; addView(bdAt)
            })
            bdNote = a.tv("", 12.5f, Ui.sub).apply { setSingleLine(); a.fit(this, 9, 12); setPadding(a.dp(2), a.dp(10), a.dp(2), 0) }
            if (a.store.topic.isNotEmpty()) addView(bdNote, LinearLayout.LayoutParams(-1, a.dp(30)))
        })
        paintBoardCard()
        if (a.store.topic.isEmpty()) {
            val l = a.list(); a.add(l, a.item("link", t("เชื่อมคอมร้านก่อน", "Link the shop PC first"), t("แล้วตั้งค่าบอร์ดได้ที่นี่", "then set up the board here"), a.chev()) { linkDialog() }); col.addView(l)
            return
        }
        col.addView(a.sec(t("จอบอร์ด", "Board screen")))
        val l = a.list(); bdSet = l
        briT = a.trailT("–")
        briBar = SeekBar(a).apply {
            max = 9; contentDescription = t("ความสว่างจอตัวปลุก", "Wake-board brightness")
            progressTintList = android.content.res.ColorStateList.valueOf(Ui.accent); thumbTintList = android.content.res.ColorStateList.valueOf(Ui.accent)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Ui.faint)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: SeekBar?, v: Int, user: Boolean) { if (user) briT?.text = "${(v + 1) * 10}%" }
                override fun onStartTrackingTouch(b: SeekBar?) { briDrag = true }
                override fun onStopTrackingTouch(b: SeekBar?) { briDrag = false; val v = ((b?.progress ?: 9) + 1) * 10; briWant = v; briAt = System.currentTimeMillis(); hub.send("screen", false, "bright $v") }
            })
        }
        a.add(l, a.item("sun", t("ความสว่างจอ", "Screen brightness"), null, briT, briBar))
        val dimOn = hub.scrAt > 0 && hub.scrDim
        a.add(l, a.item("eye", t("หรี่เองเมื่อไม่มีคนแตะ", "Dim when nobody touches it"), null,
            a.tog(dimOn, t("หรี่เองเมื่อไม่มีคนแตะ", "Dim when untouched")) { val old = hub.scrDim; hub.scrDim = it; hub.scrAt = System.currentTimeMillis() / 1000; hub.send("screen", false, "dim " + if (it) "on" else "off"); a.window.decorView.postDelayed({ if (hub.failNow("screen")) { hub.scrDim = old; a.rebuildSoon() } }, 15000) }))
        val st = a.store
        a.add(l, a.item("show", t("โหมดโชว์", "Show mode"), t("โชว์ลายสักวนบนจอให้ลูกค้าดู", "Loops tattoo pages for customers"),
            a.tog(st.showOn == "on", t("โหมดโชว์", "Show mode")) { val old = st.showOn; st.showOn = if (it) "on" else "off"; hub.postRaw("show ${st.showOn}", if (it) t("ส่งให้บอร์ดแล้ว: เปิดโหมดโชว์", "Sent: show mode on") else t("ส่งให้บอร์ดแล้ว: ปิดโหมดโชว์", "Sent: show mode off")) { st.showOn = old; a.rebuildSoon() } }))
        if (st.showOn == "on") {
            a.add(l, a.item("hourglass", t("เริ่มโชว์เมื่อไม่มีคนแตะ", "Start after nobody touches it"), null, null,
                a.seg(listOf("30" to t("30 วิ", "30 s"), "60" to t("1 นาที", "1 min"), "120" to t("2 นาที", "2 min"), "300" to t("5 นาที", "5 min")), st.showIdle) { val old = st.showIdle; st.showIdle = it; hub.postRaw("show idle $it", t("ส่งให้บอร์ดแล้ว: เริ่มโชว์เมื่อไม่แตะ $it วิ", "Sent: start after $it s")) { st.showIdle = old; a.rebuildSoon() }; a.rebuildSoon() }))
            a.add(l, a.item("clock", t("สลับหน้าทุก", "Switch page every"), null, null,
                a.seg(listOf("8" to t("8 วิ", "8 s"), "15" to t("15 วิ", "15 s"), "30" to t("30 วิ", "30 s")), st.showEvery) { val old = st.showEvery; st.showEvery = it; hub.postRaw("show every $it", t("ส่งให้บอร์ดแล้ว: สลับหน้าทุก $it วิ", "Sent: switch every $it s")) { st.showEvery = old; a.rebuildSoon() }; a.rebuildSoon() }))
            a.add(l, a.item("grid", t("เลือกหน้าที่จะโชว์", "Choose show pages"), t("มีภาพตัวอย่าง", "With previews"), a.chev()) { a.openWebPanel("screen") })
            a.add(l, a.item("play", t("โชว์บนบอร์ดตอนนี้", "Show on the board now"), t("แตะจอบอร์ดเพื่อกลับ", "Tap the board to go back"), a.trailT(t("โชว์เลย", "Show"))) { hub.postRaw("show now", t("สั่งบอร์ดแล้ว ✓ (แตะจอบอร์ดเพื่อกลับ)", "Sent ✓ (tap the board to go back)")) })
        }
        a.add(l, a.item("pencil", t("ตัวละครบนจอบอร์ด", "Character on the board"), charName(st.boardChar).ifEmpty { t("เลือกหรือวาดเอง", "Pick or draw one") }, a.chev()) { charDialog() })
        a.add(l, a.item("link", t("เปลี่ยนคอมร้าน / ลิงก์ใหม่", "Change the shop PC link"), null, a.chev()) { linkDialog() })
        col.addView(l)
        paintBoard(); paintBoardCard()   // ตั้งค่าบอร์ดจางทันทีถ้าตัวปลุกไม่ตอบ (ไม่ต้องรอสถานะเปลี่ยน)
    }
    private val CHARS = listOf("pencil" to ("ดินสอใส่หมวก" to "Pencil in a hat"), "jelly" to ("เยลลี่สี่เหลี่ยม" to "Square jelly"),
        "inkdrop" to ("หยดหมึก" to "Ink drop"), "heart" to ("หัวใจ" to "Heart"), "crab" to ("ปูน้อย" to "Little crab"), "cloud" to ("ก้อนเมฆ" to "Cloud"))
    private fun charName(id: String) = if (id == "devil") t("ปีศาจน้อย (เลิกใช้แล้ว — เลือกตัวใหม่ได้)", "Little devil (retired — pick a new one)") else CHARS.firstOrNull { it.first == id }?.second?.let { t(it.first, it.second) } ?: if (id.isEmpty()) "" else t("ตัวที่วาดเอง", "Your own")
    private fun charDialog() {
        val names = CHARS.map { t(it.second.first, it.second.second) }.toTypedArray()
        a.dialog().setTitle(t("ตัวละครบนจอบอร์ด", "Character on the board"))
            .setSingleChoiceItems(names, CHARS.indexOfFirst { it.first == a.store.boardChar }) { d, w ->
                d.dismiss(); val old = a.store.boardChar; a.store.boardChar = CHARS[w].first; hub.postRaw("char " + CHARS[w].first, t("ส่งให้บอร์ดแล้ว — ตัวบนบอร์ดเปลี่ยนทันที", "Sent — the board changes now")) { a.store.boardChar = old; a.rebuildSoon() }; a.rebuildSoon()
            }.setNeutralButton(t("วาดเอง / จากรูป ›", "Draw / from photo ›")) { _, _ -> a.openWebPanel("char") }
            .setNegativeButton(t("ปิด", "Close"), null).show()
    }
    private var bdSet: View? = null; var bdSet2: View? = null
    fun paintBoardNow() = paintBoardCard()
    private fun paintBoardCard() {
        val t0 = bdT ?: return
        val down = a.store.topic.isNotEmpty() && (hub.boardDown || hub.state == "noboard")
        for (v in listOf(bdSet, bdSet2)) v?.let { val al = if (down) 0.4f else 1f; if (it.alpha != al) it.alpha = al }   // ตัวปลุกไม่ตอบ = ตั้งค่าบอร์ดจาง (ส่งไปตอนนี้บอร์ดไม่ได้รับ)
        if (!t0.isAttachedToWindow && t0.text.isNotEmpty()) return
        val k = when { a.store.topic.isEmpty() -> "none"; hub.boardDown || hub.state == "noboard" -> "down"; hub.stateAt == 0L || hub.state == "unknown" -> "check"; else -> "on" }
        a.put(t0, when (k) { "none" -> t("ยังไม่ได้เชื่อม", "Not linked"); "down" -> t("ไม่ตอบ", "Not answering"); "check" -> t("กำลังเช็ก", "Checking"); else -> t("ออนไลน์", "Online") })
        val c = when (k) { "on" -> Ui.on; "down" -> Ui.danger; else -> Ui.off }
        if (bdDot?.tag != c) { bdDot?.tag = c; bdDot?.background = a.rounded(if (k == "check" || k == "none") Ui.line else c, 5); bdBox?.background = a.rounded(if (k == "on") Ui.onSoft else Ui.offSoft, 14); bdIc?.color = if (k == "on") Ui.on else Ui.off }
        bdAt?.let { a.put(it, if (hub.stateAt > 0) t("เช็กเมื่อ", "Checked") + "\n" + hhmm(hub.stateAt) else "") }
        bdNote?.let {
            val fresh = hub.noteBoard && hub.noteNow().isNotEmpty() && System.currentTimeMillis() - noteAt < 30_000   // การ์ดบอร์ด = ผลตั้งค่าบอร์ดเท่านั้น
            a.put(it, if (fresh) (if (hub.lastNoteBad) "✕ " else if (hub.lastNoteWait) "⏳ " else "✓ ") + hub.noteNow() else if (k == "down") t("ตัวปลุกไม่ตอบ — เช็กว่าบอร์ดมีไฟและต่อ Wi-Fi", "Not answering — check the board's power and Wi-Fi") else t("ตั้งค่าด้านล่าง ส่งไปบอร์ดทันที ผลขึ้นตรงนี้", "Changes below go to the board now; results show here"))
            it.setTextColor(if (fresh && hub.lastNoteBad) Ui.danger else if (fresh && hub.lastNoteWait) Ui.accent else if (fresh) Ui.on else Ui.faint)
        }
    }
    private var briDrag = false
    fun paintBoard() {
        val b = briBar ?: return
        if (briDrag) return
        val hold = System.currentTimeMillis() - briAt < 12000
        val v = if (hold && briWant > 0) briWant else hub.scrBri
        if (v > 0) { b.progress = (v / 10 - 1).coerceIn(0, 9); briT?.text = "$v%" } else briT?.text = "–"
    }
}
