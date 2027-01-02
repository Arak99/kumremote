// Sabaijai v3.4 — คุยแบบปลอดภัย: เด็ก หรือคนที่ไม่รู้จักเสียง · ใช้ตัวกลาง /safe (Cloudflare Workers AI) ไม่ส่งอะไรไป Google
// ฟัง → เงียบ 1.2 วิ = พูดจบ → ดูว่าใคร (เจ้าของพูด = กลับไปใช้ผู้ช่วยตัวเต็ม) → ตอบด้วยเสียงอ่านของมือถือ → ฟังต่อ
package com.arak.sabaijai

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

/** สายคุยหนึ่งสาย (ตัวเต็ม = Live · ปลอดภัย = Safe) */
interface Talker { val ended: Boolean; val utterances: Int; val everReady: Boolean; fun stop(); fun typed(s: String); fun unsent(): ShortArray? }

class Safe(private val ctx: Context, private val topic: String, private val cb: Live.Cb, private val greet: Boolean, person: Voices.Person? = null) : Talker {
    /** v3.7 คนที่กำลังคุย (null = ยังไม่รู้ชื่อ) */
    @Volatile var person: Voices.Person? = person; private set
    companion object {
        const val END_MS = 1200; const val IDLE_MS = 25_000L; const val MAX_FRAMES = 470   // พูดยาวสุด ~15 วิ
        /** ชุดทดสอบอ่าน */
        @Volatile var lastReply = ""; @Volatile var calls = 0
    }
    @Volatile override var ended = false; private set
    @Volatile override var utterances = 0; private set
    override val everReady = true
    override fun unsent(): ShortArray? = null
    private val st = Store(ctx); private val en get() = st.lang == "en"
    private val work = Executors.newSingleThreadExecutor()
    private var pending = ""   // คำสั่งคอมที่ถาม "ใช่ไหม" ไปแล้ว
    private val hist = ArrayList<Pair<Boolean, String>>()
    @Volatile private var busy = false; @Volatile private var lastAt = System.currentTimeMillis()
    // ---------- ฟัง ----------
    private var floor = 150.0; private var loud = 0; private var silent = 0; private var talking = false; private var voice = 0.0
    private val pre = ArrayDeque<ShortArray>(); private val buf = ArrayList<ShortArray>()

    fun start(seed: List<ShortArray>) {
        Mic.sink = { f -> mic(f) }; cb.onState("listening")
        if (seed.isNotEmpty()) synchronized(buf) { talking = true; voice = 800.0; buf.addAll(seed) }
        work.execute { speaker() }
        if (greet && seed.isEmpty()) { busy = true; work.execute { say(if (en) "Yes?" else "ครับ ว่าไงครับ"); relisten() } }
        Thread { while (!ended) { Thread.sleep(500); if (!busy && !talking && System.currentTimeMillis() - lastAt > IDLE_MS) end("idle") } }.apply { isDaemon = true; start() }
    }
    private fun mic(f: ShortArray) { if (ended || busy) return
        var s = 0.0; for (v in f) s += v.toDouble() * v; val r = Math.sqrt(s / f.size); val th = maxOf(floor * 1.8, floor + 150.0, 220.0)
        val done: ShortArray? = synchronized(buf) {
            if (!talking) { pre.addLast(f); while (pre.size > 12) pre.removeFirst(); if (r > th) loud++ else { loud = 0; floor = if (r < floor) floor * 0.8 + r * 0.2 else floor * 0.99 + r * 0.01 }
                if (loud >= 3) { talking = true; silent = 0; voice = r; buf.clear(); buf.addAll(pre); pre.clear() }; null }
            else { buf.add(f); if (r > th) voice = voice * 0.9 + r * 0.1; if (r < maxOf(floor * 1.5, floor + 90, voice * 0.25, 140.0)) silent++ else silent = 0
                if (silent * 32 >= END_MS || buf.size >= MAX_FRAMES) { busy = true; talking = false; loud = 0; val o = flat(buf); buf.clear(); o } else null }
        }
        if (done != null) { cb.onState("thinking"); work.execute { try { turn(done) } catch (e: Exception) { Live.log("safe turn: $e"); say(if (en) "Sorry, something went wrong. Try again." else "ขอโทษครับ ลองพูดใหม่อีกทีนะครับ") }; relisten() } }
    }
    private fun flat(l: List<ShortArray>): ShortArray { val o = ShortArray(l.sumOf { it.size }); var p = 0; for (x in l) { x.copyInto(o, p); p += x.size }; return o }
    private fun relisten() { if (ended) return; Thread.sleep(200); synchronized(buf) { pre.clear(); buf.clear(); talking = false; loud = 0; silent = 0 }; lastAt = System.currentTimeMillis(); busy = false; cb.onState("listening") }

    // ---------- คิด ----------
    private fun turn(pcm: ShortArray) {
        if (Voices.voiced(pcm) < 0.25f) return
        val w = Voices.who(ctx, pcm); Diag.log(ctx, "voice (safe): $w")
        if (w.full) { val l = ArrayList<ShortArray>(); var i = 0; while (i + Mic.FRAME <= pcm.size) { l.add(pcm.copyOfRange(i, i + Mic.FRAME)); i += Mic.FRAME }; ended = true; if (cb.onOther(w, l)) { close(); return } else ended = false }
        val p0 = person; val wp = w.person
        if (wp != null && wp.safe && wp.id != p0?.id) { person = wp; cb.onMet(wp) } else if (p0 != null) Voices.grow(ctx, p0, w)
        val b = ByteArray(pcm.size * 2); for (i in pcm.indices) { b[i * 2] = (pcm[i].toInt() and 0xff).toByte(); b[i * 2 + 1] = (pcm[i].toInt() shr 8).toByte() }
        ask(JSONObject().put("audio", android.util.Base64.encodeToString(Listen.wav(b), android.util.Base64.NO_WRAP)), true)
    }
    override fun typed(s: String) { if (ended) return; busy = true; cb.onState("thinking"); work.execute { ask(JSONObject().put("text", s)); relisten() } }
    private fun post(o: JSONObject): JSONObject? {
        person?.let { o.put("known", it.name) }; o.put("lang", if (en) "en" else "th").put("history", JSONArray().also { a -> hist.takeLast(10).forEach { a.put(JSONObject().put("me", it.first).put("t", it.second)) } }); calls++
        val (code, txt) = try { Net.post("${Proto.RELAY}/t/$topic/safe", o.toString(), 30000) } catch (e: Exception) { 0 to "" }
        if (code in 200..299) return try { JSONObject(txt) } catch (_: Exception) { null }
        Diag.log(ctx, "safe failed: $code ${txt.take(120)}")
        say(when { code == 0 -> if (en) "I can't reach the internet." else "ตอนนี้ต่อเน็ตไม่ได้ครับ"; code == 429 || txt.contains("quota") -> if (en) "I'm out of energy for today. Let's talk tomorrow." else "วันนี้คุยเต็มโควตาแล้วครับ พรุ่งนี้มาคุยกันใหม่นะ"; else -> if (en) "I can't answer right now." else "ตอนนี้ตอบไม่ได้ครับ ลองใหม่อีกทีนะ" })
        return null
    }
    /** ถามชื่อได้ไม่เกินวันละ 3 ครั้ง และครั้งเดียวต่อการคุย */
    private var asked = false; private var lateName = ""; private val pf = ctx.getSharedPreferences("voices", 0); private val today get() = System.currentTimeMillis() / 86_400_000
    private fun mayAsk() = !asked && person == null && Voices.ready(ctx) && (pf.getLong("askDay", 0) != today || pf.getInt("askN", 0) < 3)
    internal fun askForTest(s: String) { work.execute { ask(JSONObject().put("text", s), true) } }
    private fun ask(body: JSONObject, voice: Boolean = false) {
        if (voice && mayAsk()) body.put("ask_name", true)
        var r = post(body) ?: return; val heard = r.optString("heard").trim(); if (heard.isEmpty()) return
        utterances++; Brain.userTurns++; cb.onHeard(heard); if (ended) return
        var done = false   // ทำแล้วจบการคุย (เพลงเริ่ม/เปิดแอปอื่น)
        var act = r.optString("do"); var q = r.optString("q").trim(); val where = r.optString("where"); var line = r.optString("say").trim()
        // ปิด/รีสตาร์ทคอมร้าน: ไม่ให้ AI เดาเอง — จับจากคำพูดตรงๆ และต้องตอบ "ใช่" ต่อจากที่เราถามเท่านั้น
        if (r.optBoolean("asked")) { asked = true; pf.edit().putInt("askN", if (pf.getLong("askDay", 0) == today) pf.getInt("askN", 0) + 1 else 1).putLong("askDay", today).apply() }
        // บอกชื่อเอง → จำเสียงไว้ (เป็นแบบปลอดภัยเสมอ จะใช้ตัวเต็มได้ต้องให้เจ้าของพูดอนุญาต)
        // จำเสียงไม่ทัน (สั้นไป/เพลงดัง) → เก็บชื่อไว้ก่อน แล้วจำจากประโยคถัดไปเอง
        val nm = r.optString("name").trim().ifEmpty { if (voice && person == null) lateName else "" }; var hello = ""; lateName = ""
        if (voice && nm.isNotEmpty() && !nm.equals(person?.name, true) && !Voices.ownerNamed(ctx, nm)) { val p = Voices.meet(ctx, nm, "kid")
            if (p != null) { person = p; cb.onMet(p); hello = if (en) "Nice to meet you, ${p.name}. I'll remember your voice." else "ยินดีที่รู้จักครับ ${p.name} จำเสียงไว้แล้วนะ" }
            else if (Voices.nameTaken) hello = if (en) "I already know a $nm, but the voice is different." else "มี$nm อยู่แล้วครับ แต่เสียงไม่เหมือนที่จำไว้"
            else lateName = nm }
        val ask0 = pending; pending = ""; val no = Regex("ไม่|อย่า|ยกเลิก|\\bno\\b", RegexOption.IGNORE_CASE).containsMatchIn(heard)
        if (ask0.isNotEmpty() && !no && Regex("^(ใช่|ใช้|เอา|ปิด|โอเค|ได้|ตกลง|ครับ|ค่ะ|จ้ะ|yes|ok|sure)", RegexOption.IGNORE_CASE).containsMatchIn(heard)) { act = "pc"; q = ask0 }
        else if (!no && Regex("(ปิด|ชัตดาวน์).{0,6}คอม").containsMatchIn(heard) && !heard.contains("จอ") && !heard.contains("เพลง")) { act = "pc"; q = "shutdown" }
        else if (!no && heard.contains("คอม") && heard.contains("รีสตาร์ท")) { act = "pc"; q = "restart" }
        else if (act == "answer" && ask0.isNotEmpty()) line = if (en) "Okay, I left it on." else "โอเคครับ ไม่ปิดนะ"
        fun obj(vararg p: Pair<String, String>) = JSONObject().also { o -> p.forEach { (k, v) -> if (v.isNotEmpty()) o.put(k, v) } }
        fun fail(x: JSONObject) = if (en) "I couldn't do that." else if (x.optString("error").contains("did not answer")) "คอมร้านไม่ตอบครับ อาจจะปิดหรือหลับอยู่" else "ทำให้ไม่ได้ครับ ลองใหม่อีกทีนะ"
        fun tell(x: JSONObject) { val r2 = post(JSONObject().put("text", heard).put("result", x.toString().take(2500))); line = r2?.optString("say")?.trim().orEmpty(); if (r2 == null) line = "" }
        when (act) {
            "play" -> { val x = tool("play_songs", JSONObject().put("songs", JSONArray().put(JSONObject().put("title", q.ifEmpty { "เพลงเด็ก" }))).put("mood", q).also { if (where == "pc") it.put("where", "pc") }, 60); if (x.optBoolean("ok")) done = where != "pc" else line = fail(x) }
            "pause", "resume", "next", "louder", "quieter", "prev" -> { val x = tool("music_control", obj("action" to if (act == "prev") "previous" else act, "where" to where), 25); if (!x.optBoolean("ok")) line = fail(x) else done = act in listOf("resume", "next", "prev") && where != "pc" }
            "weather" -> tell(tool("get_weather", obj("place" to q), 20))
            "price" -> { val k = q.lowercase(); tell(tool("get_price", obj("kind" to when { k.contains("gold") -> "gold"; k.contains("fuel") || k.contains("oil") -> "fuel"; k.contains("bitcoin") || k.contains("crypto") -> "crypto"; else -> "currency" }, "name" to q), 25)) }
            "wiki" -> tell(tool("look_up", obj("query" to q.ifEmpty { heard }), 25))
            "pc" -> { val a = q.lowercase().trim()
                val x = tool("pc_power", obj("action" to a), 40)
                if (a == "status") tell(x) else if (x.optBoolean("not_done_yet")) { pending = a; line = if (en) "The shop PC will ${if (a == "restart") "restart" else "shut down"} and unsaved work may be lost. Are you sure?" else "จะ${if (a == "restart") "รีสตาร์ท" else "ปิด"}คอมร้านนะครับ งานที่ยังไม่เซฟอาจหาย ใช่ไหมครับ" } else if (!x.optBoolean("ok")) line = fail(x) else line = if (en) "Done." else "สั่งให้แล้วครับ" }
            "map" -> { val x = tool("open_maps", obj("destination" to q), 10); if (x.optBoolean("ok")) done = true else line = if (x.optBoolean("needs_tap")) (if (en) "Tap the notification to open the map." else "แตะที่แจ้งเตือนเพื่อเปิดแผนที่นะครับ") else fail(x) }
            "open" -> { val x = tool("open_app", obj("name" to q, "said" to q), 10); if (x.optBoolean("ok")) done = true else line = if (x.optBoolean("needs_tap")) (if (en) "Tap the notification to open it." else "แตะที่แจ้งเตือนเพื่อเปิดนะครับ") else if (en) "I can't find that app." else "ไม่เจอแอปนี้ในมือถือครับ" }
        }
        if (line.isEmpty() && act !in listOf("answer", "none")) line = if (en) "Okay." else "ได้เลยครับ"
        if (hello.isNotEmpty()) line = if (act in listOf("answer", "none") && heard.length <= nm.length + 16) hello else "$hello $line".trim()
        hist.add(true to heard); if (line.isNotEmpty()) hist.add(false to line); while (hist.size > 20) hist.removeAt(0)
        lastReply = line; if (line.isNotEmpty()) say(line); cb.onTurn(heard, line)
        if (done) end("bye")
    }
    private fun tool(name: String, a: JSONObject, sec: Int): JSONObject {
        var r: JSONObject? = null; val l = CountDownLatch(1); Brain.run(ctx, name, a, null) { r = it; l.countDown() }; l.await(sec.toLong(), TimeUnit.SECONDS)
        Live.log("safe tool $name $a → ${r?.toString()?.take(200)}"); return r ?: JSONObject().put("ok", false).put("error", "no answer")
    }

    // ---------- พูด ----------
    private var tts: TextToSpeech? = null; @Volatile private var ttsOk = false; private var speakDone: CountDownLatch? = null
    private fun speaker() {
        val l = CountDownLatch(1); var good = false
        tts = TextToSpeech(ctx) { s -> good = s == TextToSpeech.SUCCESS; l.countDown() }; l.await(6, TimeUnit.SECONDS)
        ttsOk = good && try { tts!!.setLanguage(if (en) Locale.US else Locale("th", "TH")) >= TextToSpeech.LANG_AVAILABLE } catch (_: Exception) { false }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() { override fun onStart(i: String?) {}; override fun onDone(i: String?) { speakDone?.countDown() }
            @Deprecated("") override fun onError(i: String?) { speakDone?.countDown() }; override fun onStop(i: String?, x: Boolean) { speakDone?.countDown() } })
        if (!ttsOk) { Diag.log(ctx, "safe: no tts voice"); cb.onNote(L.t("มือถือไม่มีเสียงอ่านภาษาไทย เลยตอบเป็นตัวหนังสือ (เพิ่มได้ที่ ตั้งค่ามือถือ › เอาต์พุตการอ่านออกเสียง)", "This phone has no Thai voice, so replies are text only")) }
    }
    private fun say(s: String) {
        if (ended) return; cb.onSaid(s); cb.onState("speaking")
        val n = 1500L + s.length * 110L
        if (ttsOk) { val l = CountDownLatch(1); speakDone = l; if (tts?.speak(s, TextToSpeech.QUEUE_FLUSH, null, "safe") == TextToSpeech.SUCCESS) { l.await(n * 2, TimeUnit.MILLISECONDS); return } }
        Thread.sleep(minOf(n, 6000))
    }
    override fun stop() = end("stopped")
    private fun close() { try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}; speakDone?.countDown(); work.shutdown() }
    @Synchronized private fun end(why: String) { if (ended) return; ended = true; if (Mic.sink != null) Mic.sink = null; Diag.log(ctx, "safe end: $why · turns=$utterances"); close(); cb.onEnd(why) }
}
