// Sabaijai v2.53 — สถานะคอมร้าน + ตัวปลุก (ย้ายมาจากแอปเว็บสบายใจ index.html v2.46 ให้ทำงานเหมือนเดิมทุกอย่าง)
// ฟังช่องของคอมร้านทาง WebSocket ของตัวกลาง (ตอนเปิดแอปอยู่เท่านั้น) · แปลข้อความจากบอร์ด/คอม → สถานะ · ส่งคำสั่ง · เก็บประวัติ 7 วันในมือถือ
package com.arak.sabaijai

import android.content.Context
import android.os.Handler
import android.os.Looper
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object PcHub {
    // ---------- แปลข้อความ (เหมือน classify() ของแอปเว็บ) ----------
    data class C(val kind: String, val cmd: String = "", val state: String = "", val claude: String = "")
    private val CMDS = mapOf(
        "wake" to listOf("wake", "ปลุก", "ปลุกคอม", "/wake"), "sleep" to listOf("sleep", "สลีป", "หลับ"),
        "shutdown" to listOf("shutdown", "ปิดเครื่อง", "ปิดคอม"), "restart" to listOf("restart", "reboot", "รีสตาร์ท", "รีสตาร์ทคอม", "เปิดใหม่"),
        "status" to listOf("status", "สถานะ", "/status"), "stay" to listOf("stay", "อยู่ต่อ"),
        "cancel" to listOf("cancel", "ยกเลิก", "ยกเลิกปิด", "ยกเลิกหลับ", "ไม่ต้องหลับ", "อย่าเพิ่งหลับ", "ไม่ต้องปิด", "อย่าปิด"))
    fun classify(text: String): C {
        val t = text.trim(); val low = t.lowercase()
        for ((k, v) in CMDS) if (low in v) return C("cmd", k)
        if (Regex("^(bright|dim) ").containsMatchIn(low)) return C("cmd", "screen")
        if (Regex("^pcscreen( |$)").containsMatchIn(low)) return C("cmd", if (Regex("^pcscreen (on|off)$").matches(low)) "pcscreen" else "pcscrq")
        if (low == "pcshot") return C("cmd", "pcshot")
        if (low.startsWith("music ")) return C("cmd", "music")
        if (Regex("^(🔆|🌑|🔅)\\s*จอคอม").containsMatchIn(t)) return C("pcscr")
        if (Regex("^🖥️?⚠").containsMatchIn(t)) return C("info", state = "on")
        if (t.startsWith("📸")) return C("other", state = "on")
        if (t.startsWith("🎵")) return C("ack", "music", "on")
        if (t.startsWith("💡")) return C("ack", "screen")
        if (Regex("^sleepdone( |$)").containsMatchIn(low)) return C("cmd", "sleepdone")
        if (t.startsWith("🌙") || t.startsWith("⏳") || t.startsWith("🧪")) return C("sd")
        if (t.startsWith("↩️")) return C("ack", "cancel", "on")
        if (t.startsWith("🔎") || t.startsWith("🖱")) return C("other")
        if (low.startsWith("show ") || low.startsWith("char ") || low.startsWith("cltheme ") || low.startsWith("page ") || low == "busy") return C("other")
        if (t.startsWith("🎤") || t.startsWith("🎨") || t.startsWith("📱")) return C("other")
        if (t.startsWith("🤖✅")) return C("claude", claude = "done")
        if (t.startsWith("🤖⚠")) return C("claude", claude = "bad")
        if (t.startsWith("🤖")) return C("claude", claude = "work")
        if (t.startsWith("🖥") && t.contains("อยู่ต่อ")) return C("ack", "stay", "on")
        if (t.startsWith("📡") || t.startsWith("🔌")) return C("status", state = when { t.contains("⚡ กำลังปลุก") -> "waking"; t.contains("🟢") -> "on"; t.contains("⚫") -> "off"; else -> "" })
        if (t.startsWith("✅") || t.startsWith("🟢") || t.startsWith("🖥")) return C("info", state = "on")
        if (t.startsWith("⚫")) return C("info", state = "off")
        if (t.startsWith("😴")) return C("ack", "sleep", "sleeping")
        if (t.startsWith("⏻")) return C("ack", "shutdown", "shuttingdown")
        if (t.startsWith("⚡")) return C("ack", "wake", "waking")
        if (t.startsWith("⚠")) return C("info", state = "wakefail")
        if (t.startsWith("🔧")) return C("info")
        return C("other")
    }
    fun firstLine(s: String): String { val l = (s.trim().lineSequence().firstOrNull() ?: "").replace("⏻", "🔌"); return if (l.length > 70) l.take(69) + "…" else l }
    fun cmdLabel(c: C, text: String, t: (String, String) -> String): String {
        if (c.cmd == "pcscreen") return if (text.contains("off")) t("สั่งปิดจอคอม", "Turned PC screen off") else t("สั่งเปิดจอคอม", "Turned PC screen on")
        if (c.cmd == "music") {
            val mt = text.trim().replace(Regex("^music\\s+", RegexOption.IGNORE_CASE), "")
            val mm = mapOf("next" to t("เพลงต่อไป", "next song"), "pause" to t("หยุด/เล่นเพลงต่อ", "pause/play"), "up" to t("เพลงดังขึ้น", "louder"), "down" to t("เพลงเบาลง", "quieter"), "stop" to t("หยุดเพลง", "stop"))
            return t("เพลงที่คอม: ", "PC music: ") + (mm[mt] ?: mt.replace(Regex("^play\\s+", RegexOption.IGNORE_CASE), ""))
        }
        if (c.cmd == "sleepdone") {
            val a = text.trim().split(Regex("\\s+")); val sub = a.getOrElse(1) { "" }.lowercase()
            return when (sub) {
                "off" -> t("สั่งยกเลิกหลับเมื่อเสร็จ", "Cancelled sleep-when-done")
                "jobs" -> t("สั่งให้หลับเมื่อ Claude ทำงานเสร็จ", "Sleep when Claude is done")
                "busy" -> if (Regex("\\soff\\s*$", RegexOption.IGNORE_CASE).containsMatchIn(text)) t("สั่งปิดคอมเมื่อทำงานเสร็จ", "Shut down when work is done") else t("สั่งให้หลับเมื่อทำงานเสร็จ", "Sleep when work is done")
                else -> t("ถามว่าตั้ง Sleep เมื่องานเสร็จไว้ไหม", "Asked about sleep-when-done")
            }
        }
        return when (c.cmd) {
            "wake" -> t("สั่งปลุกคอม", "Wake PC"); "sleep" -> t("สั่งให้หลับ", "Sleep"); "shutdown" -> t("สั่งปิดคอม", "Shut down"); "restart" -> t("สั่งรีสตาร์ท", "Restart")
            "status" -> t("ขอสถานะ", "Asked status"); "screen" -> t("ตั้งค่าจอ", "Board screen setting"); "pcscrq" -> t("ถามสถานะจอคอม", "Asked PC screen"); "pcshot" -> t("ขอภาพหน้าจอคอม", "Asked PC screenshot")
            "stay" -> t("สั่งอยู่ต่อ", "Stay on"); "cancel" -> t("สั่งยกเลิกที่ค้างอยู่", "Cancel pending"); else -> t("ส่งคำสั่ง", "Command")
        }
    }
    /** ซ่อนในรายการล่าสุด/ประวัติ (เช็คสถานะ ปรับจอ ฯลฯ) */
    fun minor(c: C) = c.kind == "status" || c.kind == "pcscr" || c.kind == "other" || (c.kind == "cmd" && c.cmd in listOf("status", "screen", "pcscrq", "pcshot")) || (c.kind == "ack" && c.cmd == "screen")

    // ---------- สถานะ ----------
    class Msg(val id: String, val t: Long, val text: String, val c: C)
    val msgs = ArrayList<Msg>()
    private val seen = HashSet<String>()
    @Volatile var state = "unknown"; var stateAt = 0L; var stateSince = 0L
    var boardDown = false; var boardDownAt = 0L
    var busyInfo: Triple<Long, Boolean, String>? = null; var busyAsked = 0L
    var pcScr: Triple<String, Long, Boolean>? = null          // (on|off|dim, เวลา, มีคนใช้)
    var scrBri = -1; var scrDim = true; var scrAt = 0L        // จอบอร์ด (จาก 💡)
    var claudeMode = ""; var claudeAt = 0L; var claudeTitle = ""
    var padUrl = ""; var padAt = 0L
    var histReady = false; var online = false; var linkedTopic = ""
    var musSt = ""; var lastNote = ""; var lastNoteBad = false
    var shot: Triple<String, Long, String>? = null           // (id, เวลา, base64 jpeg)
    var shotState = ""                                        // ""|asking|slow|noreply|fail|err:<เหตุผล>
    var scrWait = ""                                          // "" | asking (ถามสถานะ) | setting (สั่งเปิด/ปิด) | noreply | sendfail
    var scrFailWhat = ""
    var scrWant = ""; var scrFailAt = 0L                     // v2.61 จอที่สั่ง (on|off) · เวลาที่ล้มเหลว (โชว์ "ไม่ตอบ" 6 วิ)
    var musWait = false; var musWhat = ""; var musQ = ""; var pcPlaying = false; var pcPlayKnown = false
    var pending: String? = null; private var pendingAt = 0L; private var pendingQuiet = false
    var failCmd = ""; var failAt = 0L                          // v2.61 คำสั่งที่คอมไม่ตอบล่าสุด (ปุ่มโชว์ "ไม่ตอบ — แตะลองใหม่" 6 วิ)
    var cancelAt = 0L                                          // v2.61 กดยกเลิกแล้ว รอคอมยืนยัน (กดซ้ำไม่ได้)
    var sdWant = -1; var sdWantAt = 0L                         // v2.61 หลับเองเมื่อเสร็จ: ค่าที่เพิ่งเลือก (0 = ไม่ต้อง) รอคอมยืนยัน
    var lastNoteWait = false
    fun failNow(cmd: String) = failCmd == cmd && System.currentTimeMillis() - failAt < 6000
    fun scrFailNow() = (scrWait == "noreply" || scrWait == "sendfail") && System.currentTimeMillis() - scrFailAt < 30000   // แดงนานเท่าข้อความ (30 วิ)
    fun cancelling() = System.currentTimeMillis() - cancelAt < 20000
    /** หลับเองเมื่อเสร็จ: กี่นาที (0 = ไม่ได้ตั้ง) จากที่คอมบอกจริง · -1 = ไม่รู้ */
    fun sdMinutes(): Int {
        val sd = pendNow().sd ?: return 0
        if (sd.off) return 0
        return Regex("(\\d+)\\s*นาที").find(sd.text)?.groupValues?.get(1)?.toIntOrNull() ?: -1
    }

    private val h = Handler(Looper.getMainLooper())
    private val listeners = LinkedHashSet<() -> Unit>()
    fun listen(f: () -> Unit) { listeners.add(f) }
    fun unlisten(f: () -> Unit) { listeners.remove(f) }
    private fun changed() { h.post { listeners.toList().forEach { it() } } }
    private fun now() = System.currentTimeMillis() / 1000

    fun stale() = stateAt == 0L || now() - stateAt > 15 * 60
    fun claudeNow(): Boolean = claudeMode.isNotEmpty() && (if (claudeMode == "work") now() - claudeAt < 3 * 3600 else now() - claudeAt < 10 * 60)

    // ---------- ของที่ค้างอยู่ (เหมือน pendNow() ของแอปเว็บ) ----------
    class Shut(val left: Int?, val re: Boolean)
    class Sd(val text: String, val off: Boolean, val warn: Boolean = false, val pend: Boolean = false)
    class Pend(val shut: Shut?, val sd: Sd?)
    fun pendNow(): Pend {
        val a = synchronized(msgs) { msgs.sortedBy { it.t } }; val n = now()
        var slept = false; var resumed = false; var gotShut = false; var gotSd = false
        var shut: Shut? = null; var sd: Sd? = null
        var i = a.size - 1
        while (i >= 0 && !(gotShut && gotSd)) {
            val m = a[i]; val t = m.text.trim(); val c = m.c; i--
            if (t.startsWith("↩️") || (t.startsWith("🖥") && t.contains("พร้อมรับคำสั่ง"))) break
            if (c.kind == "ack" && c.cmd == "sleep") { slept = true; gotShut = true; continue }
            if (!gotShut && t.startsWith("⏻")) {
                gotShut = true; gotSd = true
                val d = Regex("อีก (\\d+) วินาที").find(t)?.groupValues?.get(1)?.toInt() ?: 15
                val left = (m.t + d - n).toInt()
                if (left > -20) shut = Shut(maxOf(0, left), t.contains("รีสตาร์ท"))
                continue
            }
            if (c.kind == "cmd" && (c.cmd == "cancel" || c.cmd == "stay")) { if (n - m.t < 60) break; continue }
            if (!gotShut && c.kind == "cmd" && (c.cmd == "shutdown" || c.cmd == "restart")) { if (n - m.t < 25) { gotShut = true; gotSd = true; shut = Shut(null, c.cmd == "restart") }; continue }
            if (gotSd) continue
            if (c.kind == "cmd" && c.cmd == "sleepdone") {
                if (n - m.t > 180) continue
                gotSd = true
                if (Regex("^sleepdone (jobs|proc|busy)", RegexOption.IGNORE_CASE).containsMatchIn(t)) sd = Sd(if (t.contains("busy", true)) "คอมทำงานเสร็จ" else " Claude ทำงานเสร็จ", Regex("\\soff\\s*$", RegexOption.IGNORE_CASE).containsMatchIn(t), pend = true)
                continue
            }
            if (t.startsWith("🌙") && t.contains("กลับมาทำงาน")) { resumed = true; continue }
            if (t.startsWith("⏳")) { if (resumed) continue; gotSd = true; if (!slept) sd = Sd(firstLine(t).replace(Regex("^⏳\\s*"), "").replace(Regex("\\s*-\\s*(ส่ง|แตะ).*$"), ""), t.contains("ปิดเครื่อง"), warn = true); continue }
            if (t.startsWith("🧪")) { gotSd = true; continue }
            if (t.startsWith("🌙")) {
                val m1 = Regex("จะ (Sleep|ปิดเครื่อง) เมื่อ(.+?)(\\s*\\(|$)", RegexOption.MULTILINE).find(t)
                if (m1 != null) { gotSd = true; sd = Sd(m1.groupValues[2], m1.groupValues[1] == "ปิดเครื่อง"); continue }
                val m2 = Regex("^🌙 หลับเมื่อเสร็จ:\\s*(.+)$").find(firstLine(t))
                if (m2 != null) { gotSd = true; if (m2.groupValues[1] != "ปิดอยู่") sd = Sd(m2.groupValues[1], false); continue }
                if (t.contains("ยกเลิก")) { gotSd = true; continue }
            }
        }
        if (sd != null && !sd.warn) { val tx = sd.text.replace("งานในกล่องงานเสร็จ", "Claude ทำงานเสร็จ").trim(); sd = Sd((if (Regex("^[A-Za-z]").containsMatchIn(tx)) " " else "") + tx, sd.off, sd.warn, sd.pend) }
        return Pend(shut, sd)
    }
    /** เหตุผลที่ปุ่มนี้กดแล้วไม่มีผลตอนนี้ / null = กดได้ (เหมือน btnWhy() ของแอปเว็บ) */
    fun btnWhy(id: String, t: (String, String) -> String): String? {
        if (stale() || state == "unknown" || state == "noboard" || state == "wakefail") return null
        val shut = pendNow().shut
        val off = state == "off" || state == "sleeping"
        return when (id) {
            "wake" -> if (shut != null) null else if (state == "on") t("คอมเปิดอยู่แล้ว ไม่ต้องปลุก", "The PC is already on") else if (state == "waking") t("กำลังปลุกอยู่ รอสักครู่", "Already waking, please wait") else null
            "sleep" -> if (off) t("คอมหลับหรือปิดอยู่แล้ว", "The PC is already asleep or off") else if (state == "waking") t("คอมกำลังตื่น รอให้ตื่นก่อน", "The PC is waking, wait a moment") else if (state == "shuttingdown" && shut == null) t("คอมกำลังปิด", "The PC is shutting down") else null
            "restart" -> if (shut != null) t("คอมกำลังจะ${if (shut.re) "รีสตาร์ท" else "ปิด"}อยู่แล้ว — แตะแถบสีแดงถ้าจะยกเลิก", "The PC is already ${if (shut.re) "restarting" else "shutting down"} — tap the red bar to cancel") else if (off) t("คอมหลับหรือปิดอยู่ — รีสตาร์ทไม่ได้ (ปลุกก่อน)", "The PC is asleep or off — wake it first") else if (state == "waking") t("คอมกำลังตื่น รอให้ตื่นก่อน", "The PC is waking, wait a moment") else null
            "off" -> if (shut != null) t("คอมกำลังจะ${if (shut.re) "รีสตาร์ท" else "ปิด"}อยู่แล้ว — แตะแถบสีแดงถ้าจะยกเลิก", "The PC is already ${if (shut.re) "restarting" else "shutting down"} — tap the red bar to cancel") else if (off) t("คอมหลับหรือปิดอยู่แล้ว", "The PC is already asleep or off") else if (state == "waking") t("คอมกำลังตื่น รอให้ตื่นก่อน", "The PC is waking, wait a moment") else null
            else -> null
        }
    }
    fun pcScrNow(): String? {
        val s = pcScr ?: return null
        return if (state in listOf("on", "noboard", "unknown") && s.second >= stateSince && now() - s.second < 6 * 3600) s.first else null
    }
    fun busyNow(t: (String, String) -> String): Pair<Boolean, String> {
        val b = busyInfo
        if (b != null && now() - b.first < 25) return b.second to (if (b.second) t("คอมกำลังทำงาน: ", "The PC is working on: ") + b.third else t("คอมว่างอยู่ ไม่มีงานค้าง", "The PC is idle"))
        if (claudeNow() && claudeMode == "work") return true to t("Claude กำลังทำงานบนคอม: ", "Claude is working on the PC: ") + claudeTitle.ifEmpty { "-" }
        if (System.currentTimeMillis() - busyAsked < 8500) return false to t("กำลังเช็คว่าคอมทำงานอยู่ไหม", "Checking if the PC is busy")
        return false to t("เช็คไม่ได้ว่าคอมทำงานอยู่ไหม (คอมไม่ตอบ)", "Couldn't check if the PC is busy (no answer)")
    }

    // ---------- รับข้อความ (เหมือน handle() ของแอปเว็บ) ----------
    private fun handle(id: String, t: Long, text: String, live: Boolean) {
        if (!seen.add(id)) return
        val c = classify(text)
        synchronized(msgs) { msgs.add(Msg(id, t, text, c)); while (msgs.size > 80) msgs.removeAt(0) }
        val bt = text.trim()
        if (Regex("^(📡|🔌|⚡|💡)").containsMatchIn(bt) && t >= boardDownAt) { boardDown = false; if (noteSrc == "boarddown") { lastNote = ""; noteSrc = "" } }   // ตัวปลุกตอบแล้ว = ลบข้อความ "ตัวปลุกไม่ตอบ" ที่ค้าง
        if (bt.startsWith("🔎") && t >= stateAt && now() - t < 180 && state in listOf("noboard", "unknown", "wakefail")) { state = "on"; stateAt = t; if (stateSince == 0L) stateSince = t }
        if (bt.startsWith("🔎") && (busyInfo == null || t >= busyInfo!!.first)) { val bm = Regex("กำลังทำงาน:\\s*(.+)$").find(firstLine(bt)); busyInfo = Triple(t, bm != null, bm?.groupValues?.get(1) ?: "") }
        Regex("^🖱️?\\s*\\S+\\s+ทัชแพดพร้อม\\s+(http://[\\d.]+:\\d+/\\?k=[0-9a-f]+)").find(bt)?.let { if (t >= padAt) { padUrl = it.groupValues[1]; padAt = t; savePad() } }
        pcHandle(bt, t, live)
        archAdd(id, t, text)
        if (c.state.isNotEmpty() && t >= stateAt) { if (c.state != state || stateSince == 0L) stateSince = t; state = c.state; stateAt = t; if (live) saveSince() }
        if (c.kind == "claude" && t >= claudeAt) {
            claudeMode = c.claude; claudeAt = t
            claudeTitle = firstLine(text.replace(Regex("^🤖(✅|⚠️?)?\\s*"), "").replace(Regex("^(Claude\\s*(กำลังทำงานบนคอม|ทำงานเสร็จ)|งานไม่สำเร็จ|งานใช้เวลานานเกิน หยุดไว้ก่อน)\\s*:\\s*"), ""))
        }
        Regex("💡[^\\n]*?(\\d+)%[^\\n]*?หรี่เอง:\\s*(เปิด|ปิด)").find(text)?.let { if (t >= scrAt) { scrBri = it.groupValues[1].toInt(); scrDim = it.groupValues[2] == "เปิด"; scrAt = t } }
        if (live && bt.startsWith("🌙") || live && bt.startsWith("⏳")) note(firstLine(bt), false)
        // ค่าบอร์ดที่บอร์ดตอบกลับ → จำไว้ให้หน้าตั้งค่าตรงกับบอร์ดจริง
        Regex("^✨ ตั้งโหมดโชว์บนจอตัวปลุกแล้ว: (เปิด|ปิด) · เริ่มเมื่อไม่แตะ (\\d+) วิ · สลับทุก (\\d+) วิ").find(bt)?.let { val st = Store(app); st.showOn = if (it.groupValues[1] == "เปิด") "on" else "off"; st.showIdle = it.groupValues[2]; st.showEvery = it.groupValues[3] }
        Regex("^🎨 ตัวละครบนจอตัวปลุก: (\\S+)").find(bt)?.let { Store(app).boardChar = it.groupValues[1] }
        val p = pending
        if (live && p != null) {
            if ((c.kind == "ack" && c.cmd == p) || (p == "status" && c.kind == "status") || (p == "wake" && (c.state == "on" || c.state == "waking")) || (p == "cancel" && bt.startsWith("↩️"))) {
                pending = null; failCmd = ""
                if (!pendingQuiet) note(when {
                    c.kind == "status" -> L.t("อัปเดตสถานะแล้ว", "Status updated")
                    c.cmd == "screen" -> L.t("บอร์ดตั้งค่าจอแล้ว ✓", "Board screen set ✓")
                    p == "wake" -> L.t("ตัวปลุกรับคำสั่งแล้ว กำลังปลุกคอม", "The wake board got it, waking the PC")
                    p == "sleep" -> L.t("คอมรับคำสั่งแล้ว กำลังหลับ ✓", "The PC got it and is going to sleep ✓")
                    p == "cancel" -> L.t("คอมยกเลิกแล้ว ✓ เปิดอยู่ตามปกติ", "Cancelled by the PC ✓ It stays on")
                    else -> L.t("คอมรับคำสั่งแล้ว ✓", "The PC got it ✓")
                }, false)
            }
        }
        if (live && bt.startsWith("↩️")) cancelAt = 0
        if (live && bt.startsWith("🌙")) { sdWantAt = 0 }
    }
    private fun pcHandle(bt: String, t: Long, live: Boolean) {
        Regex("^(🔆|🌑|🔅)\\s*จอคอม").find(bt)?.let { m ->
            if (t >= (pcScr?.second ?: 0)) {
                val back = Regex("ติดกลับ|ไม่ยอมดับ|มีคนใช้").containsMatchIn(bt)
                pcScr = Triple(if (m.groupValues[1] == "🔆") "on" else if (m.groupValues[1] == "🌑") "off" else "dim", t, back)
                if (live) { scrWait = ""; scrWant = ""; if (back) note(if (bt.contains("มีคนใช้")) L.t("มีคนใช้คอมอยู่ จอเลยติด", "Someone is using the PC, so the screen is on") else L.t("จอคอมติดกลับหลังดับ — น่าจะมีคนใช้คอมอยู่", "The PC screen came back on — someone is probably using it"), true) }
            }
        }
        if (Regex("^🖥️?⚠").containsMatchIn(bt) && live) {
            if (scrWait == "setting" || scrWait == "asking") { scrWait = "noreply"; scrFailWhat = scrWant; scrFailAt = System.currentTimeMillis() }; scrWant = ""; musWait = false; if (shotState == "asking" || shotState == "slow") shotState = "err:" + firstLine(bt.replace(Regex("^🖥️?⚠️?\\s*\\S+\\s*"), ""))
            musSt = L.t("ทำไม่ได้", "Couldn't do it"); note(firstLine(bt.replace(Regex("^🖥️?⚠️?\\s*\\S+\\s*"), "")), true)
        }
        if (bt.startsWith("🎵")) volRe.find(bt)?.let { m ->
            val n = m.groupValues[1].toInt().coerceIn(0, 100)
            if (t >= pcVolAt && !(volWait && volWant >= 0 && kotlin.math.abs(n - volWant) > 1)) { pcVol = n; volOk = n; pcVolAt = t; volWait = false; volFailAt = 0 }
            if (live && !(musWait && musWhat in listOf("up", "down"))) { changed(); return }
        }
        if (bt.startsWith("🎵") && live) {
            if (musWait) {
                when (musWhat) {
                    "play" -> { pcPlaying = true; try { val st = Store(app); st.nowTitle = musQ; st.nowWhere = "pc"; st.nowApp = "" } catch (_: Exception) {} }
                    "next" -> pcPlaying = true
                    "pause" -> pcPlaying = !pcPlaying
                    "stop" -> pcPlaying = false
                }
            }
            if (musWait) pcPlayKnown = true
            // ตอบคำสั่งที่เพิ่งกด = เขียนเป็นภาษาคนตามภาษาแอป (ไม่โชว์ "RUBY_PC เพลง: next ✓" ดิบ)
            musOk = if (musWait) musWhat else ""
            musSt = firstLine(bt.removePrefix("🎵").trim())
            musWait = false
        }
        Regex("^📸\\s*(\\S+)\\s+(\\d+)").find(bt)?.let { if (live && now() - t < 120 && !bt.startsWith("📸⚠")) shotFetch(it.groupValues[1], it.groupValues[2].toInt(), t) }
        if (bt.startsWith("📸⚠") && live) shotState = "err:" + firstLine(bt.replace(Regex("^📸⚠️?\\s*"), ""))
    }
    private var shotGot = ""
    /** v3.2 ความดังของคอมร้าน 0–100 (-1 = ยังไม่รู้) · รอคอมตอบอยู่ · คอมไม่ตอบเรื่องเสียงล่าสุดเมื่อไหร่ */
    @Volatile var pcVol = -1; @Volatile var pcVolAt = 0L; var volWait = false; var volFailAt = 0L; private var volWant = -1; private var volSeq = 0; private var volOk = -1
    private val volRe = Regex("เสียงคอม[^\\d]*(\\d{1,3})\\s*%")
    /** n < 0 = ถามอย่างเดียว · 0–100 = ตั้งเสียงเท่านี้ */
    fun pcVolume(n: Int) {
        if (linkedTopic.isEmpty()) return
        val my = ++volSeq; volWait = true; volWant = n; if (n >= 0) pcVol = n; changed()
        fun fail() { if (my == volSeq && volWait) { volWait = false; volFailAt = System.currentTimeMillis(); if (n >= 0) { pcVol = volOk; pcVolAt = 0L }; changed() } }
        h.postDelayed({ fail() }, 12000)
        Thread { if (!pub(if (n < 0) "music vol" else "music vol ${n.coerceIn(0, 100)}")) h.post { fail() } }.start()
    }
    private fun shotFetch(id: String, n: Int, t: Long) {
        if (shotGot == id) return; shotGot = id
        val tp = linkedTopic
        Thread {
            try {
                // v3.2 ช่องภาพเก็บ 200 ชิ้นล่าสุด และให้ชิ้นเก่าสุดก่อน → ต้องขอเฉพาะช่วงท้าย (เดิมได้แต่ภาพเก่า เลยไม่เคยขึ้น)
                val parts = arrayOfNulls<String>(n)
                for (go in 0 until 4) {
                    val last = JSONObject(Net.get("${Proto.RELAY}/t/$tp-shot/sub?since=-1", 15000)).optLong("last")
                    val a = JSONObject(Net.get("${Proto.RELAY}/t/$tp-shot/sub?since=${maxOf(0L, last - n - 30)}&limit=200", 20000)).getJSONArray("messages")
                    for (i in 0 until a.length()) { val p = a.getJSONObject(i).optString("body").split(" "); if (p.size >= 3 && p[0] == id) { val k = p[1].toIntOrNull() ?: -1; if (k in 0 until n) parts[k] = p[2] } }
                    if (parts.none { it == null }) break
                    Thread.sleep(1200)
                }
                if (parts.any { it == null }) throw Exception("missing")
                shot = Triple(id, t, parts.joinToString("")); shotState = ""
            } catch (e: Exception) { shotGot = ""; shotState = "fail" }
            changed()
        }.start()
    }
    fun note(s: String, bad: Boolean, wait: Boolean = false, info: Boolean = false, board: Boolean = false, src: String = "") { lastNote = s; lastNoteBad = bad; lastNoteWait = wait; noteInfo = info; noteBoard = board; noteSrc = src; noteState = state; noteT0 = System.currentTimeMillis(); noteEn = L.en; changed() }
    var noteSrc = ""; private var noteState = ""
    /** info = บอกเหตุผลที่กดไม่ได้ (ไม่ใช่ผลสำเร็จ) โชว์แค่ 8 วิ · board = ผลการตั้งค่าบอร์ด (การ์ดบอร์ดโชว์เฉพาะอันนี้) */
    var noteInfo = false; var noteBoard = false; private var noteT0 = 0L
    private var noteEn = false
    /** ข้อความล่าสุด (เฉพาะที่เขียนด้วยภาษาที่ใช้อยู่ — เปลี่ยนภาษาแล้วไม่โชว์ข้อความภาษาเดิม) */
    fun noteNow(): String = if (noteEn != L.en || (noteInfo && (System.currentTimeMillis() - noteT0 > 8000 || state != noteState))) "" else lastNote

    // ---------- เชื่อมต่อ ----------
    private val http = OkHttpClient.Builder().pingInterval(30, TimeUnit.SECONDS).readTimeout(0, TimeUnit.MILLISECONDS).build()
    private var ws: WebSocket? = null; private var last = -1L; private var fails = 0; private var running = false; private var gen = 0
    private lateinit var app: Context
    /** เปิดแอป → เริ่มฟัง (โหลดประวัติ 12 ชม. แล้วต่อ WebSocket) · ปิดแอป → stop() */
    fun start(ctx: Context) {
        app = ctx.applicationContext
        val tp = Store(app).topic
        if (tp.isEmpty()) { stop(); linkedTopic = ""; changed(); return }
        if (tp != linkedTopic) reset(tp)
        if (running) return
        running = true; val g = ++gen
        Thread {
            loadHistory(tp)
            if (g != gen) return@Thread
            h.post { if (g == gen) connect(tp, g) }
            askStatus()
        }.start()
    }
    fun stop() { running = false; gen++; try { ws?.close(1000, null) } catch (_: Exception) {}; ws = null; online = false }
    private fun reset(tp: String) {
        stop(); linkedTopic = tp
        synchronized(msgs) { msgs.clear() }; seen.clear(); last = -1; state = "unknown"; stateAt = 0; stateSince = 0; histReady = false
        boardDown = false; busyInfo = null; pcScr = null; scrBri = -1; scrAt = 0; claudeMode = ""; claudeAt = 0; shot = null; shotGot = ""; pending = null
        val sp = sp(); padUrl = sp.getString("pad", "") ?: ""; padAt = sp.getLong("padAt", 0)
    }
    private fun sp() = app.getSharedPreferences("pchub", Context.MODE_PRIVATE)
    private fun loadHistory(tp: String) {
        try {
            val j = JSONObject(Net.get("${Proto.RELAY}/t/$tp/sub?since=0&limit=200", 15000))
            val a = j.getJSONArray("messages"); val cut = System.currentTimeMillis() - 12 * 3600 * 1000L
            val scan = ArrayList<Pair<String, Long>>()
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i); val ts = o.optLong("ts"); val body = o.optString("body")
                if (ts >= cut) handle("s" + o.optLong("id"), ts / 1000, body, false)
                val c = classify(body); if (c.state.isNotEmpty()) scan.add(c.state to ts / 1000)
            }
            last = maxOf(last, j.optLong("last", 0))
            fixSince(scan); saveSince()
            histReady = true; online = true
        } catch (e: Exception) { online = false }
        changed()
    }
    private fun fixSince(scan: List<Pair<String, Long>>) {
        if (stateSince == 0L || (state != "on" && state != "off")) return
        var t = 0L; var ch = false
        for (i in scan.indices.reversed()) { if (scan[i].second > stateAt) continue; if (scan[i].first != state) { ch = true; break }; t = scan[i].second }
        if (t != 0L && t < stateSince) stateSince = t
        try { val m = JSONObject(sp().getString("since", "{}")!!); if (!ch && m.optString("s") == state && m.optLong("t") in 1 until stateSince) stateSince = m.optLong("t") } catch (_: Exception) {}
    }
    private fun saveSince() { if ((state == "on" || state == "off") && stateSince > 0) sp().edit().putString("since", JSONObject().put("s", state).put("t", stateSince).toString()).apply() }
    private fun savePad() { sp().edit().putString("pad", padUrl).putLong("padAt", padAt).apply() }
    private fun connect(tp: String, g: Int) {
        if (g != gen) return
        val url = Proto.RELAY.replace(Regex("^http"), "ws") + "/t/$tp/ws?since=$last"
        ws = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(w: WebSocket, r: Response) { if (g == gen) { online = true; fails = 0; changed() } }
            override fun onMessage(w: WebSocket, text: String) {
                if (g != gen || text == "pong") return
                val o = try { JSONObject(text) } catch (e: Exception) { return }
                if (o.has("hello")) { last = maxOf(last, o.optLong("last")); return }
                if (!o.has("id")) return
                last = maxOf(last, o.optLong("id"))
                h.post { handle("s" + o.optLong("id"), o.optLong("ts") / 1000, o.optString("body"), true); changed() }
            }
            override fun onClosed(w: WebSocket, c: Int, r: String) { retry(tp, g) }
            override fun onFailure(w: WebSocket, e: Throwable, r: Response?) { retry(tp, g) }
        })
    }
    private fun retry(tp: String, g: Int) {
        if (g != gen) return
        online = false; changed(); fails++
        h.postDelayed({ if (g == gen && running) connect(tp, g) }, minOf(60000L, 2000L shl minOf(fails, 5)))
    }

    // ---------- ส่งคำสั่ง ----------
    /** ส่งข้อความไปช่องคอมร้าน (เธรดเบื้องหลัง) → true ถ้าส่งถึงตัวกลาง */
    fun pub(body: String): Boolean = try { Net.post("${Proto.RELAY}/t/${if (body.startsWith("pcscreen")) pubOverride.ifEmpty { linkedTopic } else linkedTopic}/pub", body, 10000).first in 200..299 } catch (e: Exception) { false }
    /** ใช้ในชุดทดสอบเท่านั้น: ส่งคำสั่งจอไปช่องที่ไม่มีคอมฟัง (จำลองคอมไม่ตอบ) */
    @Volatile private var pubOverride = ""   // ชุดทดสอบ: ส่งเฉพาะคำสั่งจอไปช่องตาย (จำลองคอมไม่ตอบเรื่องจอ)
    fun pcScreenOn(tp: String) { pubOverride = tp; if (tp.isNotEmpty()) pcScreen("off") }
    private val WAIT = mapOf(
        "wake" to Pair("ส่งคำสั่งปลุกแล้ว รอสักครู่|Wake sent, please wait", "ส่งคำสั่งปลุกไปแล้ว แต่ตัวปลุกยังไม่ตอบ — คอมอาจกำลังตื่นอยู่ รอสัก 1 นาที|Wake sent but the wake board hasn't answered — give it a minute"),
        "sleep" to Pair("สั่งให้หลับแล้ว|Sleep sent", "คอมไม่ตอบ — คอมอาจหลับหรือปิดอยู่แล้ว|No answer — the PC may already be asleep or off"),
        "shutdown" to Pair("สั่งปิดคอมแล้ว — แตะแถบสีแดงถ้าจะยกเลิก|Shutdown sent — tap the red bar to cancel", "คอมไม่ตอบ — คอมอาจหลับหรือปิดอยู่แล้ว|No answer — the PC may already be asleep or off"),
        "restart" to Pair("สั่งรีสตาร์ทแล้ว — แตะแถบสีแดงถ้าจะยกเลิก|Restart sent — tap the red bar to cancel", "คอมไม่ตอบ — คอมอาจหลับหรือปิดอยู่แล้ว|No answer — the PC may already be asleep or off"),
        "status" to Pair("กำลังเช็คสถานะ|Checking", "ตัวปลุกไม่ตอบ — กดปลุกได้ แต่คอมอาจไม่ตื่น|The wake board isn't answering — waking may not work"),
        "cancel" to Pair("กำลังยกเลิก|Cancelling", "คอมไม่ตอบ — คอมอาจหลับหรือปิดไปแล้ว|No answer — the PC may be asleep or off"),
        "screen" to Pair("กำลังตั้งค่าจอ|Setting the board screen", "ตัวปลุกไม่ตอบ — เช็คว่าบอร์ดมีไฟและต่อ WiFi อยู่|The wake board didn't answer — check its power and Wi-Fi"))
    private fun wt(k: String, i: Int): String { val p = WAIT[k] ?: return ""; val s = (if (i == 0) p.first else p.second).split("|"); return L.t(s[0], s[1]) }
    /** v2.61 ตั้ง pending ทันทีที่กด (ก่อนส่ง) → ปุ่มขึ้น "กำลัง…" ทันที กดซ้ำไม่ได้ · ไม่ตอบ = ปุ่มขึ้น "ไม่ตอบ — แตะลองใหม่" */
    fun send(cmd: String, quiet: Boolean = false, body: String = cmd) {
        if (linkedTopic.isEmpty()) return
        val at = System.currentTimeMillis()
        pending = cmd; pendingAt = at; pendingQuiet = quiet; if (failCmd == cmd) failCmd = ""
        if (!quiet) note(wt(cmd, 0), false, true) else changed()
        Thread {
            if (!pub(body)) {
                h.post {
                    online = false; if (pending == cmd && pendingAt == at) pending = null
                    if (!quiet) { failCmd = cmd; failAt = System.currentTimeMillis() }
                    if (cmd == "cancel") cancelAt = 0
                    note(L.t("ส่งไม่ได้ — เช็กเน็ตมือถือแล้วลองใหม่", "Couldn't send — check the internet and try again"), true)
                }
                return@Thread
            }
            online = true
            h.postDelayed({
                if (pending == cmd && pendingAt == at) {
                    pending = null
                    if (!quiet) { failCmd = cmd; failAt = System.currentTimeMillis() }
                    if (cmd == "cancel") cancelAt = 0
                    if (cmd == "status" || cmd == "wake") { boardDown = true; boardDownAt = now(); state = "noboard"; Thread { pub("busy") }.start() }
                    if (!quiet || cmd == "status") note(wt(cmd, 1), true, src = if (cmd == "status") "boarddown" else "") else changed()
                }
            }, if (cmd == "wake") 20000 else 14000)
            changed()
        }.start()
    }
    private var lastStatusAsk = 0L
    fun askStatus(force: Boolean = false) {
        val n = System.currentTimeMillis()
        if (!force && (pending != null || n - lastStatusAsk < 20000)) return
        lastStatusAsk = n; send("status", true)
    }
    fun askBusy() { busyAsked = System.currentTimeMillis(); Thread { pub("busy") }.start() }
    /** ส่งเฉยๆ ไม่รอคำตอบ (ตั้งค่าบอร์ด / sleepdone ฯลฯ) */
    fun postRaw(body: String, okMsg: String? = null, onFail: (() -> Unit)? = null) { Thread { val bd = !body.startsWith("sleepdone"); if (pub(body)) { if (okMsg != null) note(okMsg, false, board = bd) } else { note(L.t("ส่งไม่ได้ — เช็กเน็ตมือถือแล้วลองใหม่", "Couldn't send — check the internet and try again"), true, board = bd); if (onFail != null) h.post(onFail) } }.start() }
    /** ยกเลิกที่ค้าง: แถบขึ้น "กำลังยกเลิก" ทันที กดซ้ำไม่ได้ จนคอมยืนยัน (↩️) หรือหมดเวลา */
    fun cancelPending(okMsg: String) { if (cancelling()) return; cancelAt = System.currentTimeMillis(); send("cancel", true, "cancel"); note(L.t("กำลังยกเลิก รอคอมยืนยัน", "Cancelling, waiting for the PC"), false, true) }
    /** v2.61 หลับเองเมื่อเสร็จ: 0 = ไม่ต้อง (sleepdone off — ไม่ยกเลิกการปิดคอมที่ค้างอยู่) · N = นาที */
    fun setSleepDone(min: Int) {
        if (min == 0 && pendNow().sd == null) { note(L.t("ไม่ได้ตั้งไว้อยู่แล้ว — คอมไม่หลับเอง", "Already off — the PC won't sleep by itself"), false); return }
        sdWant = min; sdWantAt = System.currentTimeMillis()
        note(if (min == 0) L.t("กำลังสั่งยกเลิก รอคอมยืนยัน", "Turning it off, waiting for the PC") else L.t("กำลังตั้ง $min นาที รอคอมยืนยัน", "Setting $min min, waiting for the PC"), false, true)
        Thread {
            val ok = pub(if (min == 0) "sleepdone off" else "sleepdone busy $min")
            h.post { if (!ok) { sdWantAt = 0; note(L.t("ส่งไม่ได้ — เช็กเน็ตมือถือแล้วลองใหม่", "Couldn't send — check the internet and try again"), true) } }
        }.start()
        h.postDelayed({ if (sdWant == min && sdWantAt > 0 && System.currentTimeMillis() - sdWantAt >= 14000) { sdWantAt = 0; note(L.t("ส่งแล้ว แต่คอมยังไม่ยืนยัน — ดูค่า \"ตอนนี้\" อีกครั้งในอีกสักครู่", "Sent, but the PC hasn't confirmed yet — check \"Now\" again shortly"), true) } }, 14500)
    }
    fun sdWaiting() = sdWantAt > 0 && System.currentTimeMillis() - sdWantAt < 15000
    /** ทุกนาที: ข้อมูลเก่า → ถามใหม่ · ตัวปลุกไม่ตอบ → ถามทุก 30 วิ */
    fun tick() { if (linkedTopic.isEmpty() || !running) return; if (stale()) askStatus() else if (boardDown && System.currentTimeMillis() - lastStatusAsk > 30000) askStatus(true) }

    private var scrGen = 0
    fun pcScrAsk() {
        if (scrWait == "setting" || scrWait == "asking") return
        val g = ++scrGen; scrWait = "asking"; changed()
        h.postDelayed({ if (g == scrGen && scrWait == "asking") { scrWait = ""; changed() } }, 15000)   // ถามเฉยๆ ไม่ตอบ = ไม่รู้ (ไม่ขึ้นแดง)
        Thread { if (!pub("pcscreen")) h.post { if (g == scrGen) { scrWait = ""; changed() } } }.start()
    }
    /** สั่งเปิด/ปิดจอคอม: ปุ่มขึ้น "กำลังปิดจอ/กำลังเปิดจอ" ทันที จนคอมตอบ 🔆/🌑 · ไม่ตอบ 15 วิ = "คอมไม่ตอบ — แตะลองใหม่" */
    fun pcScreen(v: String) {
        val g = ++scrGen; scrWait = "setting"; scrWant = v; changed()
        h.postDelayed({ if (g == scrGen && scrWait == "setting") { scrWait = "noreply"; scrFailWhat = scrWant; scrFailAt = System.currentTimeMillis(); scrWant = ""; note(L.t("คอมไม่ตอบ — จอคอมยังไม่เปลี่ยน แตะปุ่มจอเพื่อลองใหม่", "The PC didn't answer — the screen didn't change. Tap the screen button to retry"), true, src = "scr"); askStatus(true) } }, 15000)
        Thread { if (!pub("pcscreen $v")) h.post { if (g == scrGen) { scrWait = "sendfail"; scrFailWhat = scrWant; scrFailAt = System.currentTimeMillis(); scrWant = ""; note(L.t("ส่งไม่ได้ — เช็กเน็ตมือถือแล้วลองใหม่", "Couldn't send — check the internet and try again"), true) } } }.start()
    }
    fun shotWaiting() = shotState == "asking" || shotState == "slow"
    fun pcShot() {
        if (shotWaiting()) return
        shotState = "asking"; changed()
        val at = System.currentTimeMillis()
        h.postDelayed({ if (shotState == "asking") { shotState = "slow"; changed() } }, 20000)
        h.postDelayed({ if ((shotState == "asking" || shotState == "slow") && System.currentTimeMillis() - at >= 89000) { shotState = "noreply"; changed() } }, 90000)
        Thread { if (!pub("pcshot")) { shotState = "sendfail"; changed() } }.start()
    }
    /** ผลปุ่มเพลงที่คอม เป็นภาษาคนตามภาษาที่ใช้ตอนนี้ (ไม่โชว์ "RUBY_PC เพลง: next ✓" ดิบ) */
    var musOk = ""
    fun musNow(): String = when (musOk) {
        "play" -> L.t("เปิดเพลงที่คอมแล้ว ✓", "Playing on the PC ✓")
        "next" -> L.t("ข้ามไปเพลงถัดไปแล้ว ✓", "Skipped to the next song ✓")
        "pause" -> if (pcPlaying) L.t("เล่นต่อแล้ว ✓", "Resumed ✓") else L.t("พักเพลงแล้ว ✓", "Paused ✓")
        "stop" -> L.t("หยุดเพลงแล้ว ✓", "Stopped ✓")
        "up" -> L.t("เพิ่มเสียงแล้ว ✓", "Volume up ✓")
        "down" -> L.t("ลดเสียงแล้ว ✓", "Volume down ✓")
        else -> musSt
    }
    fun pcMusic(what: String, q: String = "") {
        if (musWait) return
        musOk = ""; musWait = true; musWhat = what; musQ = q; musSt = if (what == "play") L.t("กำลังสั่งคอมเปิด \"$q\"…", "Asking the PC to play \"$q\"…") else L.t("กำลังสั่งคอม", "Asking the PC"); changed()
        h.postDelayed({ if (musWait && musWhat == what) { musWait = false; failCmd = "mus:$what"; failAt = System.currentTimeMillis(); musSt = L.t("คอมไม่ตอบ — คอมอาจหลับอยู่ แตะลองใหม่", "The PC didn't answer — it may be asleep, tap to retry"); changed() } }, if (what == "play") 45000 else 20000)
        Thread { if (!pub("music " + if (what == "play") "play $q" else what)) h.post { musWait = false; failCmd = "mus:$what"; failAt = System.currentTimeMillis(); musSt = L.t("ส่งไม่ได้ — เช็กเน็ตมือถือ", "Couldn't send — check the internet"); changed() } }.start()
    }

    // ---------- ประวัติ 7 วัน (ในมือถือ) ----------
    private var arch: JSONArray? = null
    private fun archLoad(): JSONArray { arch?.let { return it }; val a = try { JSONArray(sp().getString("hist", "[]")) } catch (e: Exception) { JSONArray() }; arch = a; return a }
    private var archDirty = false
    private fun archAdd(id: String, t: Long, m: String) {
        val a = archLoad()
        for (i in 0 until a.length()) if (a.getJSONObject(i).optString("i") == id) return
        a.put(JSONObject().put("i", id).put("t", t).put("m", m))
        if (!archDirty) { archDirty = true; h.postDelayed({ archSave() }, 800) }
    }
    private fun archSave() {
        archDirty = false
        val a = archLoad(); val cut = now() - 7 * 86400
        val l = (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optLong("t") > cut }.sortedBy { it.optLong("t") }.takeLast(1500)
        val out = JSONArray(); l.forEach { out.put(it) }; arch = out
        sp().edit().putString("hist", out.toString()).apply()
    }
    fun history(): List<Triple<Long, String, C>> { val a = archLoad(); return (0 until a.length()).map { val o = a.getJSONObject(it); Triple(o.optLong("t"), o.optString("m"), classify(o.optString("m"))) }.sortedByDescending { it.first } }
    fun recent(n: Int): List<Msg> = synchronized(msgs) { msgs.sortedBy { it.t }.filter { !minor(it.c) }.takeLast(n).reversed() }

    /** ลิงก์/ชื่อช่องที่วาง → ชื่อช่อง หรือ null (เหมือน pickTopic() ของแอปเว็บ) */
    fun pickTopic(s: String): String? {
        val x = s.trim()
        Regex("ntfy\\.sh/([A-Za-z0-9_-]{6,64})").find(x)?.let { return it.groupValues[1] }
        Regex("kumremote/?#([A-Za-z0-9_-]{6,64})").find(x)?.let { return it.groupValues[1] }
        Regex("[?&]t=([A-Za-z0-9_-]{6,64})").find(x)?.let { return it.groupValues[1] }
        return if (Regex("^[A-Za-z0-9_-]{6,64}$").matches(x)) x else null
    }
}
