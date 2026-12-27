// Sabaijai v3.0 — คุยสดกับผู้ช่วย (Gemini Live ผ่านตัวกลางสบายใจ v0.6: /t/<topic>/live — กุญแจอยู่ในตัวกลาง)
// ฟังจนพูดจบจริง (Gemini ดูช่วงเงียบเอง) · ตอบเป็นเสียง · เรียกเครื่องมือเอง (เปิดเพลง/คุมเพลง/คอมร้าน) · พูดแทรกได้
package com.arak.sabaijai

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class Live(private val ctx: Context, private val topic: String, private val cb: Cb) {
    interface Cb {
        /** connecting | listening | thinking | speaking */
        fun onState(s: String)
        fun onHeard(text: String)
        fun onSaid(text: String)
        /** เครื่องมือ: ทำแล้วเรียก reply(ผล) — เรียกจากเธรดไหนก็ได้ */
        fun onTool(name: String, args: JSONObject, reply: (JSONObject) -> Unit)
        /** จบ: bye (ผู้ใช้บอกพอ) | idle (เงียบนาน) | stopped (กดหยุด) | error:<เหตุผลภาษาคน> */
        fun onEnd(why: String)
        /** v2.58 เหตุที่อาจไม่ได้ยินเสียงผู้ช่วย (โชว์บนจอ ไม่เงียบเฉยๆ) */
        fun onNote(text: String) {}
        /** v3.0 จบหนึ่งรอบพูดคุย: ที่ผู้ใช้พูด + ที่ผู้ช่วยตอบ (เก็บลงบทสนทนา) */
        fun onTurn(heard: String, said: String) {}
    }
    companion object {
        val MODELS = listOf("gemini-3.8-live", "gemini-3.1-flash-live-preview", "gemini-2.5-flash-native-audio-preview-12-2025")
        private const val OUT_RATE = 24000
        /** เงียบ (ไม่มีใครพูด) นานเท่านี้หลังผู้ช่วยพูดจบ = จบการคุย */
        const val IDLE_MS = 12_000L
        /** v3.0 คุยปกติ: ไม่วางสายเอง — เงียบนานเท่านี้ค่อยปิดไมค์ (คืนไมค์/เพลง) บทสนทนายังต่อได้ */
        const val IDLE_LONG_MS = 120_000L
        private val http by lazy { OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).readTimeout(0, TimeUnit.MILLISECONDS).build() }
        fun log(s: String) = android.util.Log.i("SBJ_LIVE", s)
        /** v2.58 ทางเสียงล่าสุดของผู้ช่วย (ชุดทดสอบอ่าน) */
        @Volatile var lastRoute = ""
    }

    private val store = Store(ctx)
    @Volatile private var ws: WebSocket? = null
    @Volatile private var ready = false
    @Volatile var ended = false; private set
    @Volatile private var state = ""
    @Volatile private var lastVoiceAt = System.currentTimeMillis()
    @Volatile private var modelBusy = false        // ผู้ช่วยกำลังคิด/พูด (ยังไม่ turnComplete)
    @Volatile private var byeAfterSpeak = false
    private var heard = StringBuilder(); private var said = StringBuilder()
    /** นับประโยคที่ผู้ใช้พูด (ใช้กันสั่งรีสตาร์ท/ปิดคอม โดยยังไม่ได้ยืนยัน) */
    @Volatile var utterances = 0; private set
    private var models = MODELS.toMutableList()
    /** พูดแทรกได้ระหว่างผู้ช่วยพูด (เปิด = ส่งไมค์ตลอด) — ปิดไว้กันเสียงลำโพงรถย้อนเข้าไมค์ */
    var bargeIn = false
    /** ข้อความเริ่มต้นที่ส่งให้ผู้ช่วยทันทีที่ต่อติด (เช่น ทักตอนขึ้นรถ) */
    var opening: String? = null
    /** v3.0 พิมพ์คุย: ไม่เปิดไมค์ ไม่ออกเสียง ใช้คำตอบเป็นตัวหนังสือ */
    var textOnly = false
    /** v3.0 ต่อบลูทูธรถอยู่ = ตอบสั้น เงียบ 12 วิ = จบ */
    var car = false
    @Volatile private var afterMusic = false; @Volatile private var renew = false; private var renews = 0
    /** v2.61 เสียงที่พูดมาพร้อมคำเรียก ("สบายใจ ให้คอมหลับ") — ส่งให้ผู้ช่วยก่อนเสียงไมค์ */
    var preAudio: ShortArray? = null

    // ---------- เสียงออก ----------
    private val q = LinkedBlockingQueue<ByteArray>()
    @Volatile private var written = 0L
    private var track: AudioTrack? = null
    private var player: Thread? = null
    @Volatile private var routed = false
    /** เสียงที่ได้ในรอบตอบนี้ / ทั้งการคุย (ไว้รู้ว่าผู้ช่วยตอบเป็นตัวหนังสืออย่างเดียวไหม) */
    @Volatile private var turnAudio = 0; @Volatile var audioTotal = 0; private set

    private fun speaking(): Boolean {
        val t = track ?: return false
        return q.isNotEmpty() || (try { t.playbackHeadPosition.toLong() and 0xffffffffL } catch (_: Exception) { written }) < written - 240
    }

    fun start() {
        val m = store.liveModel
        if (m.isNotEmpty()) { models.remove(m); models.add(0, m) }
        set("connecting")
        if (!textOnly) startTrack()
        connect()
        watchdog()
    }

    private fun set(s: String) { if (s != state) { state = s; cb.onState(s) } }

    private fun startTrack() {
        val min = AudioTrack.getMinBufferSize(OUT_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(OUT_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(maxOf(min, OUT_RATE)).setTransferMode(AudioTrack.MODE_STREAM).build()
        t.play(); track = t; written = 0
        player = Thread {
            while (!ended) {
                val b = try { q.poll(200, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { null } ?: continue
                try { t.write(b, 0, b.size); written += b.size / 2 } catch (_: Exception) {}
                if (!routed) {   // v2.58 เสียงแรกออกแล้ว → ตรวจว่าออกลำโพง/บลูทูธจริง (ไม่ใช่ลำโพงหู) แก้ให้ถ้าผิด
                    routed = true; Thread.sleep(120)
                    val (info, problem) = try { Route.fix(ctx, t) } catch (e: Exception) { "route error $e" to null }
                    lastRoute = info; log(info); Diag.log(ctx, "live speak: $info")
                    if (problem != null) cb.onNote(problem)
                }
            }
        }.apply { name = "sbj-live-out"; start() }
    }
    /** ผู้ใช้พูดแทรก → หยุดเสียงผู้ช่วยทันที */
    private fun flushOut() {
        q.clear(); val t = track ?: return
        try { t.pause(); t.flush(); t.play() } catch (_: Exception) {}
        written = 0
    }

    // ---------- สาย ----------
    private fun connect() {
        if (ended) return
        val model = models.firstOrNull() ?: return end("error:" + L.t("คุยสดใช้ไม่ได้ตอนนี้ (ไม่มีรุ่นที่ใช้ได้)", "Live chat isn't available right now"))
        ready = false
        log("connect $model")
        ws = http.newWebSocket(Request.Builder().url(Proto.RELAY.replace("https://", "wss://") + "/t/$topic/live").build(), object : WebSocketListener() {
            override fun onOpen(w: WebSocket, r: Response) { w.send(setup(model).toString()) }
            override fun onMessage(w: WebSocket, text: String) { if (w === ws) handle(text, model) }
            override fun onMessage(w: WebSocket, bytes: okio.ByteString) { if (w === ws) handle(bytes.utf8(), model) }
            override fun onFailure(w: WebSocket, t: Throwable, r: Response?) {
                if (w !== ws || ended) return
                val code = r?.code ?: 0
                log("failure $code $t")
                when {
                    code == 429 -> end("error:" + L.t("ใช้คุยสดถี่เกินไป รอสักครู่แล้วลองใหม่", "Too many live chats — wait a moment"))
                    code == 403 -> end("error:" + L.t("ยังไม่ได้เชื่อมคอมร้าน (ตั้งค่า › คอมร้าน)", "Shop PC not linked (Settings › Shop PC)"))
                    !ready && code == 0 && models.size > 1 && t is java.io.EOFException -> { models.removeAt(0); connect() }
                    else -> end("error:" + if (ready) L.t("สายหลุด — เช็กเน็ตแล้วเรียกใหม่", "Connection dropped — check the internet") else L.t("ต่อผู้ช่วยไม่ได้ — เช็กเน็ต", "Can't reach the assistant — check the internet"))
                }
            }
            // v3.0 อีกฝั่งวางสายก่อน (เช่น กุญแจใช้ไม่ได้ โควตาหมด) → รู้ทันที (เดิมไม่ได้ฟังเหตุการณ์นี้ ค้าง 40 วิแล้วบอกผิดว่า "เช็กเน็ต")
            override fun onClosing(w: WebSocket, code: Int, reason: String) { try { w.close(1000, null) } catch (_: Exception) {}; closed(w, code, reason) }
            override fun onClosed(w: WebSocket, code: Int, reason: String) = closed(w, code, reason)
            private fun closed(w: WebSocket, code: Int, reason: String) {
                if (w !== ws || ended) return
                log("closed $code $reason")
                if (reason.contains("API key", true)) { Diag.log(ctx, "live: key rejected: $reason"); end("error:" + L.t("กุญแจ Gemini ของผู้ช่วยใช้ไม่ได้แล้ว ต้องใส่กุญแจใหม่", "The assistant's Gemini key no longer works and needs replacing")); return }
                if (reason.contains("quota", true)) { end("error:" + L.t("ผู้ช่วยใช้โควตาฟรีวันนี้หมดแล้ว เริ่มใหม่ 15:00", "The free quota for today is used up, resets at 15:00")); return }
                if (!ready && models.size > 1) { models.removeAt(0); connect(); return }   // รุ่นนี้ใช้ไม่ได้ → รุ่นถัดไป
                end(if (ready) "error:" + L.t("ผู้ช่วยวางสาย ($code)", "The assistant hung up ($code)") else "error:" + L.t("คุยสดใช้ไม่ได้ตอนนี้: ", "Live chat unavailable: ") + reason.take(80))
            }
        })
    }

    private fun setup(model: String): JSONObject {
        val en = store.lang == "en"
        val male = store.voice != "f"
        val gen = JSONObject().put("responseModalities", JSONArray().put("AUDIO"))
            .put("speechConfig", JSONObject().put("voiceConfig", JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", if (male) "Puck" else "Kore"))))
        val vad = JSONObject().put("automaticActivityDetection", JSONObject()
            .put("silenceDurationMs", 1200).put("prefixPaddingMs", 200).put("endOfSpeechSensitivity", "END_SENSITIVITY_LOW"))
        return JSONObject().put("setup", JSONObject()
            .put("model", "models/$model")
            .put("generationConfig", gen)
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", Brain.system(ctx, en, male, store, car, textOnly)))))
            .put("tools", JSONArray().put(JSONObject().put("functionDeclarations", Brain.tools())))   // v2.64 ค้น Google ใช้ไม่ได้กับกุญแจฟรี (โควตา 0 → ปิดสาย 1011) — อากาศใช้เครื่องมือ weather แทน
            .put("realtimeInputConfig", vad)
            .put("inputAudioTranscription", JSONObject())
            .put("outputAudioTranscription", JSONObject()))
    }

    private fun handle(text: String, model: String) {
        val j = try { JSONObject(text) } catch (_: Exception) { return }
        if (j.has("setupComplete")) {
            ready = true; store.liveModel = model; log("ready $model")
            lastVoiceAt = System.currentTimeMillis()
            val o = opening; opening = null
            if (o != null) { modelBusy = true; set("thinking"); sendText(o) } else set("listening")
            preAudio?.let { pa -> preAudio = null; var i = 0; while (i < pa.size) { val n = minOf(Mic.FRAME, pa.size - i); onMic(pa.copyOfRange(i, i + n).let { if (n < Mic.FRAME) it + ShortArray(Mic.FRAME - n) else it }); i += n }; set("thinking") }
            if (!textOnly) Mic.sink = { frame -> onMic(frame) }
            return
        }
        j.optJSONObject("serverContent")?.let { sc ->
            sc.optJSONObject("inputTranscription")?.optString("text")?.takeIf { it.isNotEmpty() }?.let {
                if (heard.isEmpty()) { utterances++; Brain.userTurns++ }; afterMusic = false
                heard.append(it); lastVoiceAt = System.currentTimeMillis(); cb.onHeard(heard.toString().trim())
                if (!speaking()) set("thinking")
            }
            sc.optJSONObject("outputTranscription")?.optString("text")?.takeIf { it.isNotEmpty() }?.let { said.append(it); cb.onSaid(said.toString().trim()) }
            sc.optJSONObject("modelTurn")?.optJSONArray("parts")?.let { ps ->
                for (i in 0 until ps.length()) {
                    val d = ps.getJSONObject(i).optJSONObject("inlineData")?.optString("data") ?: continue
                    if (d.isEmpty()) continue
                    modelBusy = true; turnAudio++; audioTotal++
                    if (!textOnly) q.add(Base64.decode(d, Base64.DEFAULT)); set("speaking")
                }
            }
            if (sc.optBoolean("interrupted")) { flushOut(); log("interrupted"); set("listening") }
            if (sc.optBoolean("turnComplete")) {
                // v2.58 ผู้ช่วยตอบมาเป็นตัวหนังสืออย่างเดียว (ไม่มีเสียง) → บอกเหตุผลบนจอ + ส่งบันทึก
                if (said.isNotBlank() && turnAudio == 0) { if (!textOnly) cb.onNote(L.t("ผู้ช่วยส่งคำตอบมาเป็นตัวหนังสืออย่างเดียว ไม่มีเสียงมาด้วย", "The assistant sent text only, no voice")); Diag.log(ctx, "live: text-only turn said=\"${said.toString().take(80)}\"") }
                turnAudio = 0
                modelBusy = false; lastVoiceAt = System.currentTimeMillis(); flushTurn()
                if (textOnly) set("listening")
            }
        }
        j.optJSONObject("toolCall")?.optJSONArray("functionCalls")?.let { calls ->
            modelBusy = true; set("thinking")
            for (i in 0 until calls.length()) {
                val c = calls.getJSONObject(i)
                val id = c.optString("id"); val name = c.optString("name"); val args = c.optJSONObject("args") ?: JSONObject()
                log("tool $name $args")
                if (name == "end_conversation") { byeAfterSpeak = true; reply(id, name, JSONObject().put("ok", true)); continue }
                cb.onTool(name, args) { res ->
                    // เพลงในมือถือเริ่มแล้ว → ผู้ช่วยพูดจบก็ปิดไมค์ ให้เพลงดังได้ (คุยต่อได้ บทสนทนายังอยู่)
                    if (!textOnly && res.optBoolean("ok") && args.optString("where") != "pc" && (name == "play_songs" || (name == "music_control" && args.optString("action") in listOf("resume", "next", "previous", "restart")))) afterMusic = true
                    reply(id, name, res)
                }
            }
        }
        if (j.has("goAway")) { log("goAway"); renew = true }   // v3.0 สายครบเวลา → ต่อสายใหม่เอง คุยต่อได้ (เดิมบอกลาแล้ววาง)
    }
    private fun reply(id: String, name: String, res: JSONObject) {
        log("reply $name $res")
        ws?.send(JSONObject().put("toolResponse", JSONObject().put("functionResponses", JSONArray().put(JSONObject().put("id", id).put("name", name).put("response", res)))).toString())
    }
    private fun flushTurn() { val a = heard.toString().trim(); val b = said.toString().trim(); heard.clear(); said.clear(); if (a.isNotEmpty() || b.isNotEmpty()) cb.onTurn(a, b) }
    /** v3.0 ข้อความที่ผู้ใช้พิมพ์ (ใช้สายเดิม) — ยังต่อไม่ติด = ส่งทันทีที่ต่อติด */
    fun typed(s: String) {
        Brain.userTurns++; lastVoiceAt = System.currentTimeMillis()
        if (!ready) { opening = listOfNotNull(opening, s).joinToString("\n"); return }
        if (!textOnly) flushOut()
        modelBusy = true; set("thinking"); sendText(s)
    }
    /** ส่งข้อความ (เช่น บริบทตอนขึ้นรถ) ให้ผู้ช่วยเหมือนผู้ใช้พิมพ์ */
    fun sendText(s: String) { ws?.send(JSONObject().put("realtimeInput", JSONObject().put("text", s)).toString()) }

    private val bytes = ByteArray(Mic.FRAME * 2)
    private fun onMic(frame: ShortArray) {
        if (!ready || ended) return
        val talking = speaking()
        if (talking && !bargeIn) return            // ผู้ช่วยกำลังพูด: ไม่ส่งไมค์ (กันเสียงตัวเองย้อนเข้าไป)
        for (i in frame.indices) { val v = frame[i].toInt(); bytes[i * 2] = (v and 0xff).toByte(); bytes[i * 2 + 1] = (v shr 8).toByte() }
        ws?.send(JSONObject().put("realtimeInput", JSONObject().put("audio", JSONObject()
            .put("data", Base64.encodeToString(bytes, Base64.NO_WRAP)).put("mimeType", "audio/pcm;rate=16000"))).toString())
    }

    /** ตรวจทุก 300 มิลลิวินาที: พูดจบแล้วกลับไป "ฟังอยู่", เงียบนาน = จบ, บอกลาแล้วพูดจบ = จบ */
    private fun watchdog() {
        Thread {
            var wasSpeaking = false
            while (!ended) {
                Thread.sleep(300)
                if (!ready) continue
                val sp = speaking()
                if (wasSpeaking && !sp) { lastVoiceAt = System.currentTimeMillis(); if (!modelBusy) set("listening") }
                if (!sp && !modelBusy && state == "speaking") set("listening")
                wasSpeaking = sp
                if (renew && !sp && !modelBusy) {
                    renew = false
                    if (renews++ < 6) { log("renew session"); val old = ws; ready = false; if (Mic.sink != null && !textOnly) Mic.sink = null; connect(); try { old?.close(1000, "renew") } catch (_: Exception) {}; lastVoiceAt = System.currentTimeMillis(); continue }
                }
                if (afterMusic && !sp && !modelBusy && System.currentTimeMillis() - lastVoiceAt > 900) { end("bye"); break }
                if (byeAfterSpeak && !sp && System.currentTimeMillis() - lastVoiceAt > 700) { end("bye"); break }
                if (!sp && !modelBusy && System.currentTimeMillis() - lastVoiceAt > (if (car || (utterances == 0 && !textOnly)) IDLE_MS else IDLE_LONG_MS)) { end("idle"); break }
            }
        }.apply { name = "sbj-live-watch"; isDaemon = true; start() }
    }

    fun stop() = end("stopped")

    @Synchronized private fun end(why: String) {
        if (ended) return
        ended = true; log("end $why")
        flushTurn()
        if (!textOnly && Mic.sink != null) Mic.sink = null
        try { ws?.close(1000, "bye") } catch (_: Exception) {}
        ws = null
        // ปล่อยให้เสียงที่ค้างพูดจบก่อน (บอกลา) แล้วค่อยปิดลำโพง
        val t = track; track = null
        if (!textOnly) Thread { try { if (why == "bye") Thread.sleep(400); t?.stop(); t?.release() } catch (_: Exception) {}; Route.restore(ctx) }.start()
        Diag.log(ctx, "live end: $why · audio=$audioTotal · heardTurns=$utterances · route=$lastRoute")
        q.clear()
        cb.onEnd(why)
    }
}
