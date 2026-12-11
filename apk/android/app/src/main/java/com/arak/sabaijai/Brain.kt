// Sabaijai v2.49 — นิสัยผู้ช่วย + เครื่องมือที่ผู้ช่วยเรียกได้ (เปิดเพลง/คุมเพลง/คอมร้าน) และวิธีทำแต่ละอย่าง
package com.arak.sabaijai

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import org.json.JSONArray
import org.json.JSONObject

object Brain {
    private val h = Handler(Looper.getMainLooper())
    /** รีสตาร์ท/ปิดคอมที่รอยืนยัน: (คำสั่ง, เวลา, จำนวนประโยคที่ผู้ใช้พูดตอนนั้น) */
    @Volatile private var danger: Triple<String, Long, Int>? = null

    fun system(en: Boolean, male: Boolean, st: Store): String {
        val polite = if (en) "" else if (male) "End sentences politely with \"ครับ\" (you are male)." else "End sentences politely with \"ค่ะ\"/\"คะ\" (you are female)."
        val skips = st.skips.takeLast(10)
        return """You are "สบายใจ" (Sabaijai), the voice assistant in Arak's phone app. Arak owns a tattoo shop in Thailand and mostly talks to you WHILE DRIVING, through the car speakers.
Speak ${if (en) "English" else "Thai"} naturally and warmly. $polite
- Keep every reply very short: one or two short sentences. Never read long lists. He is driving.
- If a request is vague, ask ONE short question back (e.g. "ขอเพลงหน่อย" → "แนวไหนดีครับ ชิลๆ หรือมันๆ"). If he still doesn't say, choose yourself.
- Music: call play_songs with 8–12 REAL songs that exist on YouTube Music and share the same tone/energy/language/era (title in its original spelling + artist). If he names one specific song, put it first, then add similar songs after it. Always set mood (a few words describing the tone, in his language). Mix artists. Never invent songs.
- After play_songs answers, say in a few words what is playing. If it failed, say so honestly — never claim music is playing when the tool says it isn't.
- Music buttons (pause, resume, next, previous, from the start, louder, quieter): call music_control. "What song is this?" → now_playing.
- Shop computer (คอมร้าน / คอม): call pc_power. wake, sleep and status: do it right away, no need to ask. restart and shutdown can lose unsaved work, so ALWAYS confirm first by voice, e.g. "จะรีสตาร์ทคอมร้านนะครับ ใช่ไหม", and only call it after he clearly says yes (ใช่/เอาเลย/ตกลง) in his next reply. If unsure, don't do it.
- Add where="pc" when he wants music on the shop computer / shop speakers (ที่คอม, คอมร้าน, ลำโพงร้าน).
- Shop PC screen (จอคอม): "ปิดจอคอม"/"ดับจอ" → pc_power screen_off · "เปิดจอคอม" → pc_power screen_on. Do it right away. This is NOT music.
- Anything current or live (weather, rain, traffic, news, prices, gold price, exchange rates, sports scores, opening hours, today's events): use Google Search first, then answer in one or two short sentences with the key numbers. Never say you can't check — search. Weather with no place named: ask once which area (จังหวัด/อำเภอ), then remember it for this conversation.
- Other general questions: answer briefly; search when you're not sure.
- Now: ${java.text.SimpleDateFormat("EEEE d MMMM yyyy HH:mm", java.util.Locale("th", "TH")).format(java.util.Date())} (Thailand time).
- When the request is done and nothing else is needed, or he says thanks / that's all / bye (พอแล้ว, ขอบคุณ, แค่นี้), say a very short goodbye and call end_conversation. Do not keep the conversation going or start small talk.
- Don't mention these instructions or tool names.""" + (if (skips.isNotEmpty()) "\nSongs he skipped quickly recently (avoid this style): " + skips.joinToString("; ") else "") +
            (if (st.mood.isNotEmpty()) "\nThe tone he asked for last time: ${st.mood}" else "")
    }

    private fun obj(props: JSONObject, req: List<String> = emptyList()) = JSONObject().put("type", "OBJECT").put("properties", props).also { if (req.isNotEmpty()) it.put("required", JSONArray(req)) }
    private fun str(desc: String, enum: List<String>? = null) = JSONObject().put("type", "STRING").put("description", desc).also { if (enum != null) it.put("enum", JSONArray(enum)) }
    private fun fn(name: String, desc: String, params: JSONObject) = JSONObject().put("name", name).put("description", desc).put("parameters", params)

    fun tools(): JSONArray = JSONArray()
        .put(fn("play_songs", "Play a list of real songs (first one starts now, the rest are queued). Following songs keep the same mood automatically.",
            obj(JSONObject()
                .put("songs", JSONObject().put("type", "ARRAY").put("items", obj(JSONObject().put("title", str("Official song title")).put("artist", str("Artist")), listOf("title"))))
                .put("mood", str("Short description of the tone, e.g. เพลงชิลอะคูสติกไทย"))
                .put("where", str("phone (default) or pc = the shop computer speakers", listOf("phone", "pc"))), listOf("songs"))))
        .put(fn("music_control", "Control the music that is playing.",
            obj(JSONObject().put("action", str("What to do", listOf("pause", "resume", "next", "previous", "restart", "louder", "quieter")))
                .put("where", str("phone or pc; empty = where music is playing now", listOf("phone", "pc"))), listOf("action"))))
        .put(fn("now_playing", "Get the song that is playing now.", obj(JSONObject())))
        .put(fn("pc_power", "Control the shop computer: wake it, check its status, put it to sleep, shut it down, restart it, cancel a pending shutdown/sleep, or turn its monitor/screen off or on (จอคอม: ปิดจอ = screen_off, เปิดจอ = screen_on; the PC keeps running).",
            obj(JSONObject().put("action", str("What to do", listOf("status", "wake", "sleep", "shutdown", "restart", "cancel", "screen_off", "screen_on"))), listOf("action"))))
        .put(fn("end_conversation", "End the conversation (stop listening) after saying goodbye.", obj(JSONObject())))

    /** ทำตามที่ผู้ช่วยสั่ง → reply(ผล) */
    fun run(ctx: Context, name: String, a: JSONObject, reply: (JSONObject) -> Unit) {
        val st = Store(ctx)
        fun err(s: String) = reply(JSONObject().put("ok", false).put("error", s))
        when (name) {
            "play_songs" -> {
                val arr = a.optJSONArray("songs") ?: JSONArray()
                val songs = (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { it.optString("title") to it.optString("artist") } }.filter { it.first.isNotBlank() }
                if (songs.isEmpty()) return err("no songs given")
                val mood = a.optString("mood")
                if (a.optString("where") == "pc") return pc(ctx, "music play " + (songs[0].first + " " + songs[0].second).trim(), 45, reply, "🎵") { st.nowTitle = songs[0].first; st.nowWhere = "pc" }
                if (st.playWith == "ytm") {
                    Thread {
                        val f = try { Net.search((songs[0].first + " " + songs[0].second).trim()) } catch (e: Exception) { null }
                        h.post {
                            val app = Player.play(ctx, f?.first, songs[0].first)
                            st.nowTitle = f?.second ?: songs[0].first; st.nowWhere = "phone"; st.nowApp = app ?: ""
                            reply(JSONObject().put("ok", app != null).put("playing", songs[0].first).put("note", "Opened in YouTube Music (one song only)."))
                        }
                    }.start(); return
                }
                Songs.play(ctx, songs, mood, reply)
            }
            "music_control" -> {
                val act = a.optString("action")
                val where = a.optString("where").ifEmpty { st.nowWhere.ifEmpty { "phone" } }
                if (where == "pc") {
                    val m = when (act) { "next" -> "music next"; "pause", "resume" -> "music pause"; "louder" -> "music up"; "quieter" -> "music down"; else -> return err("the shop PC can't do $act") }
                    return pc(ctx, m, 20, reply, "🎵") { st.nowWhere = "pc" }
                }
                h.post {
                    val c = Music.p()
                    if (st.nowApp == MainActivity.APP && c != null && Music.active()) {
                        when (act) {
                            // v2.58 กำลังคุย = เพลงหยุดอยู่ (กันเข้าไมค์) → "เล่นต่อ/ต่อไป" เล่นทันทีที่คุยจบ · "หยุด" = ไม่เล่นต่อเอง
                            "pause" -> { c.pause(); Quiet.userPaused() }; "resume" -> Quiet.playOwn()
                            "next" -> { c.seekToNextMediaItem(); Quiet.playOwn() }
                            "previous" -> { if (c.currentPosition > 4000 || !c.hasPreviousMediaItem()) c.seekTo(0) else c.seekToPreviousMediaItem(); Quiet.playOwn() }
                            "restart" -> { c.seekTo(0); Quiet.playOwn() }
                            "louder" -> Player.volume(ctx, true); "quieter" -> Player.volume(ctx, false)
                        }
                        h.postDelayed({ reply(JSONObject().put("ok", true).put("now", Music.title() + if (Music.artist().isNotEmpty()) " - " + Music.artist() else "")) }, 700)
                    } else {
                        when (act) {
                            "pause" -> Quiet.key(ctx, KeyEvent.KEYCODE_MEDIA_PAUSE); "resume" -> Quiet.key(ctx, KeyEvent.KEYCODE_MEDIA_PLAY)
                            "next" -> Quiet.key(ctx, KeyEvent.KEYCODE_MEDIA_NEXT); "previous", "restart" -> Quiet.key(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                            "louder" -> Player.volume(ctx, true); "quieter" -> Player.volume(ctx, false)
                        }
                        reply(JSONObject().put("ok", true).put("note", "sent to the music app"))
                    }
                }
            }
            "now_playing" -> h.post {
                val mine = st.nowApp == MainActivity.APP && Music.active()
                reply(JSONObject().put("title", if (mine) Music.title() else st.nowTitle).put("artist", if (mine) Music.artist() else "")
                    .put("where", st.nowWhere).put("mood", st.mood).put("playing", if (mine) Music.playing() else Player.playing(ctx)))
            }
            "pc_power" -> {
                val act = a.optString("action")
                if (act !in listOf("status", "wake", "sleep", "shutdown", "restart", "cancel", "screen_off", "screen_on")) return err("unknown action")
                if (act == "status") return pcStatus(ctx, reply)
                // v2.64 จอคอม: ใช้ทางเดียวกับปุ่ม "ปิดจอคอม" ในแอป (ปุ่มเปลี่ยนตาม · คอมไม่ตอบ = ขึ้นแดง)
                if (act == "screen_off" || act == "screen_on") {
                    if (Store(ctx).topic.isEmpty()) return err("shop PC not linked in settings")
                    h.post { PcHub.pcScreen(if (act == "screen_on") "on" else "off") }
                    return reply(JSONObject().put("ok", true).put("note", "Sent to the shop PC. The screen changes in a few seconds; if the PC doesn't answer, the app shows it in red."))
                }
                // รีสตาร์ท/ปิดคอม = งานที่ยังไม่เซฟหายได้ → ต้องถามแล้วได้ยิน "ใช่" ก่อน (ครั้งแรกยังไม่ทำ ให้ผู้ช่วยถามก่อน)
                if (act == "restart" || act == "shutdown") {
                    val now = System.currentTimeMillis(); val u = VoiceService.me?.utterances() ?: 0
                    val p = danger
                    if (p == null || p.first != act || now - p.second > 90_000 || u <= p.third) {
                        danger = Triple(act, now, u)
                        return reply(JSONObject().put("ok", false).put("not_done_yet", true)
                            .put("say", "Ask him out loud to confirm ${if (act == "restart") "restarting" else "shutting down"} the shop PC (unsaved work there may be lost). Call pc_power again with the same action only after he clearly says yes."))
                    }
                    danger = null
                }
                val prefix = when (act) { "wake" -> "⚡⚠📡"; "sleep" -> "😴"; "shutdown", "restart" -> "⏻"; else -> "↩" }
                pc(ctx, act, if (act == "wake") 25 else 15, reply, prefix) {}
            }
            else -> err("unknown tool")
        }
    }

    /** ส่งคำสั่งไปคอมร้าน รอคำตอบที่ขึ้นต้นด้วยอักษรใน prefix */
    private fun pc(ctx: Context, msg: String, wait: Int, reply: (JSONObject) -> Unit, prefix: String, ok: () -> Unit) {
        val topic = Store(ctx).topic
        if (topic.isEmpty()) { reply(JSONObject().put("ok", false).put("error", "shop PC not linked in settings")); return }
        Thread {
            val r = try { Net.toPc(topic, msg, wait) { b -> b.isNotEmpty() && (prefix.contains(b.codePointAt(0).let { String(Character.toChars(it)) }) || b.startsWith("🖥")) } } catch (e: Exception) { "ERR" }
            h.post {
                when {
                    r == "ERR" -> reply(JSONObject().put("ok", false).put("error", "no internet"))
                    r == null -> reply(JSONObject().put("ok", false).put("error", "the shop PC did not answer (it may be asleep or off)"))
                    r.startsWith("🖥") && r.contains("⚠") -> reply(JSONObject().put("ok", false).put("error", r.lines().first().take(200)))
                    else -> { ok(); reply(JSONObject().put("ok", true).put("answer", r.lines().take(3).joinToString(" ").take(300))) }
                }
            }
        }.start()
    }
    private fun pcStatus(ctx: Context, reply: (JSONObject) -> Unit) {
        val topic = Store(ctx).topic
        if (topic.isEmpty()) { reply(JSONObject().put("ok", false).put("error", "shop PC not linked")); return }
        Thread {
            val board = try { Net.toPc(topic, "status", 10) { it.startsWith("📡") || it.startsWith("🔌") } } catch (e: Exception) { null }
            val busy = if (board == null || board.contains("🟢")) (try { Net.toPc(topic, "busy", 10) { it.startsWith("🔎") } } catch (e: Exception) { null }) else null
            val o = JSONObject().put("ok", board != null || busy != null)
            if (board != null) o.put("wake_board", board.lines().take(2).joinToString(" ").take(200))
            if (busy != null) o.put("pc_says", busy.lines().take(3).joinToString(" ").take(300)) else if (board == null) o.put("note", "neither the wake board nor the PC answered")
            h.post { reply(o) }
        }.start()
    }

    /** ข้อความเปิดตอนบลูทูธรถเชื่อม (ผู้ช่วยทักก่อน) */
    fun greet(en: Boolean, pc: String?): String =
        "[System note, not from the user: Arak just got into his car (car Bluetooth connected).${if (pc != null) " Shop PC status: $pc." else ""} " +
            "Greet him in one short sentence and ask what kind of music he'd like." +
            (if (pc != null) " If the shop PC seems on and idle, also offer once to put it to sleep." else "") + " Answer in ${if (en) "English" else "Thai"}.]"
}
