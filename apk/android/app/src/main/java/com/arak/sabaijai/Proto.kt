// Sabaijai (สบายใจ) — ส่วนคิดล้วนๆ (ไม่แตะหน้าจอ/เน็ต) ทดสอบได้ด้วย ProtoTest
package com.arak.sabaijai

/** คำสั่งหนึ่งอย่าง: what = play | pause | resume | next | prev | louder | quieter | whatsong | restart | answer | none */
data class Cmd(val what: String, val q: String = "", val where: String = "", val say: String = "")

object Proto {
    const val VERSION = "2.65"
    const val RELAY = "https://sabaijai.arak-tattoo.workers.dev"
    const val PAGE = "https://arak99.github.io/kumremote/apk/"
    const val YTM = "com.google.android.apps.youtube.music"
    const val YT = "com.google.android.youtube"
    private val TOPIC = Regex("^[A-Za-z0-9_-]{8,100}$")
    fun validTopic(t: String?) = t != null && TOPIC.matches(t)

    /** "2.46" ใหม่กว่า "2.45" ไหม (เทียบทีละส่วน 2.5 < 2.46 ไม่ได้ใช้ — เราใช้เลขหลังจุดเป็นจำนวนเต็ม) */
    fun newer(a: String, b: String): Boolean {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }; val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) { val p = x.getOrElse(i) { 0 }; val q = y.getOrElse(i) { 0 }; if (p != q) return p > q }
        return false
    }

    private val PC = Regex("(ที่|บน|ใน|ทาง|กับ)?\\s*(คอม(พิวเตอร์)?(\\s*ร้าน)?|ลำโพง(\\s*ร้าน)?)|\\bon (the )?(pc|computer|shop pc|speakers?)\\b|\\bat the shop\\b", RegexOption.IGNORE_CASE)
    private val PHONE = Regex("(ที่|บน|ใน|ทาง)\\s*มือถือ|\\bon (the|my )?phone\\b", RegexOption.IGNORE_CASE)
    private val POLITE = Regex("(ครับผม|ครับ|คับ|ค่ะ|คะ|จ้า|จ้ะ|นะ|ให้หน่อย|หน่อย|ด้วย|เลย|please|for me)", RegexOption.IGNORE_CASE)
    private val POLITE_END = Regex("(\\s*(ครับผม|ครับ|คับ|ค่ะ|คะ|จ้า|จ้ะ|นะ|ให้หน่อย|หน่อย|ด้วย|เลย|please|for me))+\\s*$", RegexOption.IGNORE_CASE)
    /** เปิด/ปิด/ดับจอ(คอม) · turn the screen on/off */
    private val SCREEN = Regex("^(?:ช่วย\\s*|ขอ\\s*)?(เปิด|ปิด|ดับ)\\s*(?:หน้า)?จอ(?:\\s*(?:คอม(?:พิวเตอร์)?(?:\\s*ร้าน)?|ที่ร้าน))?\\s*(?:ให้\\s*)?$|^(?:turn\\s+(?:the\\s+)?(?:pc\\s+)?screen\\s+(on|off)|(?:pc\\s+)?screen\\s+(on|off))$", RegexOption.IGNORE_CASE)
    private val CTL = linkedMapOf(
        "pause" to Regex("^(หยุด|พัก|ปิด|stop|pause)(เพลง|ก่อน|ไว้|music|themusic|it)?$"),
        "resume" to Regex("^(เล่นต่อ|เปิดต่อ|ต่อเพลง|เล่นเพลงต่อ|เปิดเพลงต่อ|เปิดเพลง|เล่นเพลง|resume|continue|play|playmusic|resumemusic)$"),
        "next" to Regex("^(เพลง)?(ต่อไป|ถัดไป|หน้า|ข้าม|เปลี่ยน)(เพลง)?$|^(next|skip|nextsong|skipsong|skipthis)$"),
        "prev" to Regex("^(เพลง)?(ก่อนหน้า|ที่แล้ว|ย้อน|ย้อนกลับ|เมื่อกี้)(เพลง)?$|^(previous|back|previoussong|goback)$"),
        "whatsong" to Regex("^(เพลง)?(นี้|นี่)?(ชื่อ|คือ)?(เพลง)?(อะไร|ไร)$|^(whatsong|whatsongisthis|whatsthissong|whatisthissong)$"),
        "restart" to Regex("^(เริ่มใหม่|เล่นใหม่|ฟังใหม่|ย้อนต้นเพลง|ย้อนไปต้นเพลง|เริ่มเพลงใหม่)$|^(restart|startover|fromthestart|restartsong)$"),
        "louder" to Regex("^(เสียง|เพลง)?(ดังขึ้น|ดังอีก|ดังๆ|เพิ่มเสียง|เร่งเสียง|ดัง)(อีก|หน่อย)?$|^(louder|volumeup|turnitup|turnup)$"),
        "quieter" to Regex("^(เสียง|เพลง)?(เบาลง|เบาอีก|เบาๆ|ลดเสียง|เบา)(อีก|หน่อย)?$|^(quieter|volumedown|turnitdown|turndown|softer)$"),
    )
    private val PLAY = Regex("^\\s*(?:ช่วย\\s*|ขอ\\s*)?(?:เปิด|เล่น|ฟัง|หา|ขอ|play|put on)\\s*(?:เพลง|songs?|music|ยูทูป|ยูทูบ|youtube)?\\s*(?:ของ|by)?\\s*(.+)$", RegexOption.IGNORE_CASE)

    /** ตัดชื่อที่เรียกนำหน้า ("สบายใจ เปิดเพลง…" → "เปิดเพลง…") */
    fun dropName(raw: String) = raw.trim().replace(Regex("^(เฮ้|hey|ok|โอเค)?\\s*(สบายใจ|sabaijai|sabai jai)[\\s,]*", RegexOption.IGNORE_CASE), "").trim()

    /** v2.48: ประโยคดูเหมือนยังพูดไม่จบ ("เปิดเพลง…", "ขอเพลงของ…", เรียกแค่ชื่อ) → ไมค์ฟังต่ออีกหน่อยแล้วต่อท้ายให้ */
    private val UNFINISHED = Regex("^((ช่วย|ขอ)?\\s*(เปิด|เล่น|ฟัง|หา|ขอ)?\\s*(เพลง|ยูทูป|ยูทูบ)?)?\\s*$|(\\s|^|เพลง)(ของ|แนว|ชื่อ|ที่|กับ|และ|แล้วก็|แบบ|play|by|the)$", RegexOption.IGNORE_CASE)
    fun unfinished(raw: String): Boolean {
        val s = dropName(raw).replace(POLITE_END, "").trim()
        return UNFINISHED.containsMatchIn(s)
    }

    /** คำสั่งง่ายๆ ที่รู้ได้ทันทีในเครื่อง (เร็ว ไม่ต้องใช้เน็ต) — ไม่รู้ = null แล้วค่อยถามผู้ช่วย */
    fun local(raw: String): Cmd? {
        var s = dropName(raw)   // เรียกชื่อนำหน้า
        if (s.isEmpty()) return null
        // v2.64 เปิด/ปิดจอคอม — ต้องจับก่อนเรื่องเพลง ("เปิดจอคอม" เคยกลายเป็นเปิดเพลงชื่อ "จอ")
        SCREEN.find(s.replace(POLITE_END, "").trim())?.let { m ->
            val off = m.groupValues[1].let { it == "ปิด" || it == "ดับ" } || (m.groupValues[2] + m.groupValues[3]).equals("off", true)
            return Cmd(if (off) "scr_off" else "scr_on", where = "pc")
        }
        val where = when { PC.containsMatchIn(s) -> "pc"; PHONE.containsMatchIn(s) -> "phone"; else -> "" }
        s = s.replace(PC, " ").replace(PHONE, " ")
        val compact = s.replace(POLITE, "").replace(Regex("[\\s.,!?ๆ]+"), "").lowercase()
        for ((what, re) in CTL) if (re.matches(compact)) return Cmd(what, where = where)
        val m = PLAY.find(s.replace(POLITE_END, "").trim()) ?: return null
        val q = m.groupValues[1].replace(Regex("\\s+"), " ").trim().trim('"', '“', '”')
        if (q.length < 2) return null
        // "เปิดเพลงต่อ" ฯลฯ ถูกจับไปแล้วด้านบน · คำถามยาวๆ ("ช่วยหาว่า…") ให้ผู้ช่วยคิด
        if (Regex("(ไหม|มั้ย|อะไร|ยังไง|อย่างไร|ทำไม|\\?|ว่า)").containsMatchIn(q) || q.startsWith("ให้")) return null   // "เปิดเพลงให้ฟัง" = ไม่ได้บอกชื่อเพลง → ให้ผู้ช่วยเลือก
        return Cmd("play", q = q, where = where)
    }

    /** คำตอบของผู้ช่วย (JSON จากตัวกลาง) → Cmd */
    fun fromAi(json: String): Cmd? = try {
        val o = org.json.JSONObject(json)
        if (o.has("error")) null
        else Cmd(o.optString("do", "none"), o.optString("q", ""), o.optString("where", ""), o.optString("say", ""))
    } catch (e: Exception) { null }

    /** หาเพลงแรกจากหน้าค้นหา YouTube → (videoId, ชื่อ) */
    fun firstVideo(html: String): Pair<String, String>? {
        val m = Regex("\"videoRenderer\":\\{\"videoId\":\"([A-Za-z0-9_-]{11})\"").find(html) ?: return null
        val id = m.groupValues[1]
        val after = html.substring(m.range.last, minOf(html.length, m.range.last + 6000))
        val t = Regex("\"title\":\\{\"runs\":\\[\\{\"text\":\"((?:[^\"\\\\]|\\\\.)*)\"").find(after)?.groupValues?.get(1)
        return id to (t?.let { unescape(it) } ?: "")
    }
    fun unescape(s: String): String {
        val b = StringBuilder(); var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                val n = s[i + 1]
                when (n) {
                    'u' -> if (i + 5 < s.length) { b.append(s.substring(i + 2, i + 6).toIntOrNull(16)?.toChar() ?: '?'); i += 6; continue }
                    'n' -> { b.append(' '); i += 2; continue }
                    else -> { b.append(n); i += 2; continue }
                }
            }
            b.append(c); i++
        }
        return b.toString()
    }

    /** ข้อความที่ส่งไปคอมร้าน (KumCom v2.15): music play <ชื่อ> | next | pause | up | down */
    fun pcText(c: Cmd): String? = when (c.what) {
        "play" -> "music play " + c.q
        "next" -> "music next"
        "pause", "resume" -> "music pause"
        "louder" -> "music up"
        "quieter" -> "music down"
        else -> null
    }
}
