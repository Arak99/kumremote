// Sabaijai v3.2 — บริการผู้ช่วยเสียง (ทำงานตอนจอดับ/มือถืออยู่ในที่วาง)
// • ทางหลัก: เรียก "สบายใจ" (ฟังตลอด แต่หลบให้แอปอื่นที่ใช้ไมค์เสมอ ไม่แย่งกลับ — PhoneMic, โทรศัพท์, LINE, อัดเสียง ฯลฯ)
// • ทางเสริม: ปุ่มเล่น/หยุดของหูฟัง/พวงมาลัย 2 ครั้ง · ปุ่มสั่งเสียง (กดค้าง) · ปุ่ม "🎤 คุยเลย" บนแจ้งเตือน · ทักเมื่อขึ้นรถ
// • คุยกับผู้ช่วย (Gemini Live) = จับไมค์เฉพาะตอนคุย จบแล้วคืนทันที
// • มีแจ้งเตือนถาวรบอกสถานะ + ปุ่มปิด (กฎข้อ 0: เห็นได้บนจอ ปิดได้)
package com.arak.sabaijai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.ToneGenerator
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import org.json.JSONObject

/** v3.11 คำบอกสถานะไมค์ ชุดเดียวใช้ทั้งหน้าคุย ตั้งค่า และแจ้งเตือน */
object MicWord {
    fun wait() = L.t("รอเรียก", "Waiting for you"); fun listen() = L.t("ฟังอยู่ พูดเลย", "Listening, speak now"); fun think() = L.t("กำลังคิด", "Thinking"); fun speak() = L.t("กำลังตอบ", "Answering")
    fun off() = L.t("ปิดอยู่", "Off"); fun busy() = L.t("แอปอื่นใช้ไมค์อยู่", "Another app is using the mic"); fun cant() = L.t("เรียกชื่อยังไม่ได้", "Can't hear its name yet"); fun open() = L.t("กำลังเปิดไมค์", "Opening the mic"); fun load() = L.t("กำลังเปิดตัวฟัง", "Starting the listener")
}

class VoiceService : Service() {
    companion object {
        const val READY = "ready"; const val TALK = "talk"; const val STOP_TALK = "stop_talk"; const val SAFE = "safe"; const val OFF = "off"
        @Volatile var me: VoiceService? = null
        /** สถานะให้หน้าจอโชว์: off | ready | connecting | listening | thinking | speaking */
        @Volatile var state = "off"; private set
        @Volatile var heard = ""; @Volatile var said = ""; @Volatile var lastEnd = ""
        /** v3.2 เสียงที่พูดมาแล้วแต่ผู้ช่วยต่อไม่ติด (หน้าจอเอาไปใช้กับทางสำรองต่อ) · รอบนี้เคยต่อติดไหม */
        @Volatile var carry: ShortArray? = null; @Volatile var reached = false
        /** เพิ่งต่อไม่ติดเมื่อไหร่: หน้าจอสลับไปทางสำรองให้เฉพาะตอนเพิ่งเกิด (ใช้ครั้งเดียว) — กลับมาเปิดแอปทีหลัง ต้องไม่ทำคำสั่งเก่าเอง */
        @Volatile private var fallbackAt = 0L
        fun takeFallback(): Boolean { val ok = System.currentTimeMillis() - fallbackAt < 3000; fallbackAt = 0L; if (!ok) carry = null; return ok }
        /** v2.58 เหตุที่อาจไม่ได้ยินเสียงผู้ช่วย (โชว์ใต้คำตอบ) — ว่าง = ปกติ */
        @Volatile var note = ""
        /** v3.2 ฟังคำเรียกจากเสียงที่ PhoneMic แบ่งมาให้ (PhoneMic ยังส่งเสียงให้คอมตามปกติ) */
        @Volatile var viaPhoneMic = false; private set
        /** หลบให้แอปอื่นใช้ไมค์อยู่ (รอคำเรียกไม่ได้ชั่วคราว) */
        @Volatile var yielding = false; private set
        /** v3.0 รอบนี้เก็บลงบทสนทนาแล้ว (ไม่ต้องโชว์ฟองสด) */
        @Volatile var turnDone = true
        /** v3.4 คุยกับใครอยู่ (ว่าง = เจ้าของ) · safeMode = คุยแบบปลอดภัยสำหรับเด็ก/แขก */
        @Volatile var withName = ""; private set
        @Volatile var safeMode = false; private set
        /** v3.0 ต่อบลูทูธรถอยู่ (ผู้ช่วยตอบสั้น) */
        @Volatile var carOn = false; private set
        /** ฟังคำเรียกอยู่จริงตอนนี้ */
        @Volatile var wakeOn = false; private set
        /** หน้าจอฟังการเปลี่ยนแปลง (เรียกบนเธรดหน้าจอ) */
        @Volatile var ui: (() -> Unit)? = null
        private const val NID = 21; private const val CH = "voice"
        fun log(s: String) = android.util.Log.i("SBJ_VOICE", s)

        fun talking() = state in listOf("connecting", "listening", "thinking", "speaking")
        /** บริการเบื้องหลังเปิดอยู่ (รับปุ่ม/เรียกชื่อได้) */
        fun canTalk() = me?.readyMode == true
        @Volatile private var bridge: Pair<Voices.Who, ShortArray>? = null
        fun safeBridge(ctx: Context, w: Voices.Who, pcm: ShortArray): Boolean { bridge = w to pcm; return send(ctx, SAFE) }
        fun send(ctx: Context, action: String, extra: String? = null): Boolean = try {
            val i = Intent(ctx, VoiceService::class.java).setAction(action).also { if (extra != null) it.putExtra("opening", extra) }
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i); true
        } catch (e: Exception) { log("send $action: $e"); false }
        /** ตั้งค่าเปลี่ยน → เปิด/ปิด/ปรับบริการให้ตรง */
        fun sync(ctx: Context) { if (Store(ctx).ready) send(ctx, READY) else if (me != null) send(ctx, OFF) }
        /** v3.3 เปิดแอป = ตัวฟังต้องกลับมาทำงานเอง (อัปเดตแอป/รีสตาร์ทมือถือ/ระบบปิดไป แล้วเดิมไม่มีใครเปิดกลับ จนกว่าจะปิดเปิดสวิตช์เอง) */
        fun ensure(ctx: Context) {
            val s = Store(ctx); if (!s.ready || talking() || !Mic.allowed(ctx)) return
            if (canTalk() && (wakeOn || !s.wake)) return
            log("ensure: service=${canTalk()} listening=$wakeOn → start"); send(ctx, READY)
        }
        /** ตัวฟังควรทำงานแต่ไม่ได้ทำงาน */
        fun asleep(ctx: Context): Boolean { val s = Store(ctx); return s.wake && Wake.ready(ctx) && !canTalk() && !talking() }
        private const val NUDGE = 22; private const val CH2 = "wakeoff"
        /** v3.3 Android ไม่ให้แอปเปิดไมค์เองจากเบื้องหลัง (หลังอัปเดต/เปิดเครื่อง) → ขึ้นแจ้งเตือนให้แตะครั้งเดียว ไม่เงียบไปเฉยๆ */
        fun nudge(ctx: Context) {
            if (!asleep(ctx)) return
            try {
                L.load(ctx); val nm = ctx.getSystemService(NOTIFICATION_SERVICE) as NotificationManager
                if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CH2, L.t("ตัวฟังคำเรียกหยุดอยู่", "Wake word stopped"), NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null); setShowBadge(false) })
                val open = PendingIntent.getActivity(ctx, 34, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                @Suppress("DEPRECATION")
                val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, CH2) else Notification.Builder(ctx)
                nm.notify(NUDGE, b.setSmallIcon(R.drawable.ic_stat).setContentTitle(L.t("ตอนนี้เรียก “สบายใจ” ยังไม่ได้", "“Sabaijai” isn't listening right now"))
                    .setContentText(L.t("แตะครั้งเดียว แล้วเรียกได้ตามปกติ", "Tap once to start listening again")).setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true).build())
            } catch (e: Exception) { log("nudge: $e") }
        }
        /** บอกผู้ช่วยว่าตอนนี้เรียกชื่อได้ไหม (เดิมไม่รู้ เลยตอบผิดว่า "ระบบยังไม่รองรับ") */
        fun wakeFacts(ctx: Context): String { val s = Store(ctx); return when {
            !Wake.ready(ctx) -> "NOT SET UP YET: the listener file has not been downloaded. He can turn it on in the app: ตั้งค่า › ผู้ช่วยเสียง › เรียก “สบายใจ” ได้ตลอด."
            !s.wake -> "SWITCHED OFF right now. He can turn it on in the app: ตั้งค่า › ผู้ช่วยเสียง › เรียก “สบายใจ” ได้ตลอด."
            Wake.lastError != null -> "switched on, but the listener failed to start: ${Wake.lastError}"
            else -> "SWITCHED ON. It pauses while you two are talking and listens again when this talk ends."
        } }
    }

    private val h = Handler(Looper.getMainLooper())
    private lateinit var st: Store
    var readyMode = false; private set
    private var live: Talker? = null
    private var fromWake = false; private var heardSomething = false; private var ensuring = false
    private var btReg = false; private var recCbReg = false
    private val am by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }

    /** ผู้ใช้พูดมาแล้วกี่ประโยคในการคุยนี้ */
    fun utterances() = live?.utterances ?: 0
    /** v3.0 พิมพ์ระหว่างคุยอยู่ = เข้าบทสนทนาเดียวกัน */
    fun typed(text: String): Boolean { val l = live ?: return false; if (l.ended) return false; l.typed(text); return true }
    override fun onBind(i: Intent?): IBinder? = null
    override fun onCreate() { super.onCreate(); me = this; st = Store(this); L.load(this) }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val act = i?.action ?: if (st.ready) READY else OFF   // ระบบเปิดบริการใหม่เอง = กลับโหมดเดิม
        if (!foreground()) { readyMode = false; stopSelf(); nudge(this); return START_NOT_STICKY }   // ต้องขึ้นแจ้งเตือนทันที (กฎ Android)
        when (act) {
            READY -> if (st.ready) { readyMode = true; enterReady() } else { readyMode = false; if (!talking()) shutdown() }
            TALK -> { if (st.ready) readyMode = true; talk(i?.getStringExtra("opening"), false) }   // v3.3 คุยจบแล้วกลับไปรอคำเรียกเสมอ (เดิมแตะไมค์ตอนตัวฟังหยุดอยู่ = จบแล้วปิดไปเลย)
            SAFE -> { if (st.ready) readyMode = true; bridge?.let { (w, p) -> bridge = null; safeWith(w, p) } }
            STOP_TALK -> live?.stop()
            OFF -> { st.wake = false; st.buttons = false; st.greet = false; readyMode = false; live?.stop(); shutdown(); h.post { ui?.invoke() } }
        }
        if (!readyMode && !talking() && live == null && act != OFF) h.post { if (!readyMode && !talking() && live == null) shutdown() }
        return if (readyMode) START_STICKY else START_NOT_STICKY
    }

    private fun foreground(): Boolean = try {
        val n = notif()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(NID, n)
        true
    } catch (e: Exception) { log("startForeground: $e"); setState("off"); lastEnd = "error:" + L.t("เปิดไมค์เบื้องหลังไม่ได้ — เปิดแอปสบายใจหนึ่งครั้ง", "Can't use the mic in the background — open Sabaijai once"); false }

    // ---------- โหมดพร้อมฟัง ----------
    private fun enterReady() {
        if (talking()) return
        setState("ready")
        regBt()
        regRecCb()
        if (wantWake()) { share.bind(); checkMic() } else { stopWake(); if (!st.wake) share.close() }
        if (!wakeOn && !talking()) Mic.stopIf("voice")
        refreshNotif()
        h.removeCallbacks(trialTick); h.postDelayed(trialTick, 30 * 60_000L)
        wakeFails = 0; h.removeCallbacks(guard); h.postDelayed(guard, 60_000L)
        try { (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(NUDGE) } catch (_: Exception) {}
    }
    /** v3.3 ทุก 1 นาที: ควรฟังอยู่แต่ไม่ได้ฟัง (ไมค์เปิดไม่ติด/ระบบไม่ได้บอกว่าไมค์ว่างแล้ว) → เปิดใหม่เอง */
    private var wakeFails = 0
    private val guard: Runnable = object : Runnable { override fun run() {
        if (!readyMode) return
        if (wantWake() && wakeFails < 5) { val was = wakeOn; checkMic(); if (!was && wakeOn) log("guard: listening again") }
        h.postDelayed(this, 60_000L)
    } }
    private fun wantWake() = readyMode && st.wake && Wake.ready(this) && !talking()

    // ---------- มารยาทการใช้ไมค์: หลบให้แอปอื่นเสมอ ----------
    private val recCb = if (Build.VERSION.SDK_INT >= 24) object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(c: MutableList<AudioRecordingConfiguration>?) { h.post { checkMic() } }
    } else null
    private fun regRecCb() { if (!recCbReg && recCb != null) { am.registerAudioRecordingCallback(recCb, h); recCbReg = true } }
    /** แอปอื่นกำลังอัดเสียงอยู่ไหม (ไม่นับไมค์ของเราเอง) */
    private fun others(): Boolean = Build.VERSION.SDK_INT >= 24 && am.activeRecordingConfigurations.any { Mic.sessionId == 0 || it.clientAudioSessionId != Mic.sessionId }
    /** ไมค์เราโดนแอปอื่นเอาไป (ได้แต่ความเงียบ) */
    private fun silenced(): Boolean = Build.VERSION.SDK_INT >= 29 && Mic.sessionId != 0 && am.activeRecordingConfigurations.any { it.clientAudioSessionId == Mic.sessionId && it.isClientSilenced }
    /** v3.2 หน้าจอฟังแบบสั่งสั้นๆ เสร็จแล้ว (เอาไมค์ไปใช้ชั่วคราว) → กลับมารอคำเรียกต่อ (เดิมเงียบไปเลยจนกว่าจะเปิดปิดใหม่) */
    fun micFree() = h.post {
        share.released()
        if (!wantWake() || viaPhoneMic || (Mic.running() && Mic.owner == "voice")) return@post
        if (wakeOn) { segEnd(); wakeOn = false }
        checkMic()
    }
    private val share by lazy { MicShare(this) { checkMic() } }
    private fun checkMic() {
        if (!wantWake() || (Mic.running() && Mic.owner == "listen")) return
        // v3.2 PhoneMic ใช้ไมค์อยู่ (หรือรอใช้) → คืนไมค์ให้ แล้วฟังคำเรียกจากเสียงที่แบ่งมา: สองแอปทำงานพร้อมกัน
        if (share.wants) {
            if (!viaPhoneMic) { if (wakeOn) { stopWake(); share.released(); log("give the mic to PhoneMic, listen through it") }; if (!loadWake()) return
                viaPhoneMic = true; Wake.reset(); Wake.onHit = { rest, audio -> h.post { onWake(rest, audio) } }; share.sink = { f -> if (!inCall()) Wake.feed(f) } }
            val now = !share.paused
            if (now != wakeOn || yielding == now) { if (now && !wakeOn) segStart() else if (!now && wakeOn) segEnd(); wakeOn = now; yielding = !now; refreshNotif(); ui?.invoke() }
            return
        }
        if (wakeOn && !viaPhoneMic && !Mic.running()) { segEnd(); wakeOn = false }   // ไมค์หลุดไปแล้ว → เปิดใหม่ (เดิมค้างว่า "รอคำเรียก" ทั้งที่ไม่ได้ฟัง)
        if (viaPhoneMic) { log("PhoneMic stopped, use our own mic"); stopWake() }
        if (wakeOn) {
            if (silenced() || others()) { log("yield mic to another app"); stopWake(); yielding = true; st.trialYield = st.trialYield + 1; refreshNotif(); ui?.invoke() }
            return
        }
        if (others()) { if (!yielding) { yielding = true; log("mic busy — waiting"); refreshNotif(); ui?.invoke() }; return }
        if (yielding) log("mic free — listening again")
        yielding = false
        startWake()
    }
    private var wakeLoading = false
    @Volatile private var callChk = 0L
    @Volatile private var callNow = false
    private fun inCall(): Boolean {
        val n = android.os.SystemClock.uptimeMillis()
        if (n - callChk > 800) {
            callChk = n
            val m = try { (getSystemService(AUDIO_SERVICE) as AudioManager).mode } catch (_: Throwable) { AudioManager.MODE_NORMAL }
            val c = m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION || m == AudioManager.MODE_RINGTONE
            if (c != callNow) { callNow = c; Wake.reset(); log(if (c) "wake: pause (phone call)" else "wake: resume after call") }
        }
        return callNow
    }
    private fun startWake() {
        if (!loadWake()) return
        Wake.reset()
        if (!Mic.start(this, talk = false)) { wakeFails++; Diag.log(this, "wake: mic didn't open ($wakeFails)"); refreshNotif(); ui?.invoke(); if (wakeFails < 5) h.postDelayed({ if (wantWake() && !wakeOn) checkMic() }, 3000); return }
        wakeFails = 0
        Wake.onHit = { rest, audio -> h.post { onWake(rest, audio) } }
        Mic.sink = { f -> if (!inCall()) Wake.feed(f) }   // มีสายโทร (รวม LINE/WhatsApp) = หยุดฟังคำเรียก
        wakeOn = true; segStart()
        refreshNotif(); ui?.invoke()
    }
    /** v2.61 ตัวฟังไฟล์ใหญ่ (~160 MB) → เปิดบนเธรดเบื้องหลังครั้งเดียว แล้วเก็บไว้ (ไม่ทำให้จอค้าง) · false = กำลังเปิด เดี๋ยวเรียก checkMic ใหม่เอง */
    private fun loadWake(): Boolean {
        if (!Wake.loaded()) {
            if (wakeLoading) return false
            wakeLoading = true
            Thread { val ok = Wake.start(this); h.post { wakeLoading = false; if (!ok) { wakeFails++; Diag.log(this, "wake: can't start: ${Wake.lastError}"); refreshNotif(); ui?.invoke() } else if (wantWake() && !wakeOn) checkMic() } }.start()
            return false
        }
        return true
    }
    private fun stopWake() {
        if (wakeOn) segEnd()
        wakeOn = false
        if (viaPhoneMic) { viaPhoneMic = false; share.sink = null; yielding = false }
        if (Mic.sink != null && !talking() && Mic.owner == "voice") Mic.sink = null
        if (!talking()) Mic.stopIf("voice")
    }
    /** v2.61 ได้ยิน "สบายใจ …" → ถ้าพูดคำสั่งต่อท้ายมาเลย (เช่น "สบายใจ ให้คอมหลับ") ส่งคำสั่งนั้นให้ผู้ช่วยทันที ไม่ต้องพูดซ้ำ */
    private fun onWake(rest: String = "", audio: ShortArray? = null) {
        if (talking()) return; val music = Quiet.musicOn(this)
        st.trialHits = st.trialHits + 1
        val more = try { Wake.after() } catch (_: Throwable) { ShortArray(0) }   // พูดต่อหลังคำเรียกแล้วไหม (เว้นจังหวะนิดหนึ่ง)
        Diag.log(this, "wake hit: rest=\"${rest.take(60)}\" more=${more.size / 16}ms via=${if (viaPhoneMic) "phonemic" else "own"}")
        beep()
        // พูดคำสั่งต่อท้ายมาแล้ว → ส่ง "เสียงจริง" ช่วงนั้นให้ผู้ช่วยฟังเอง (เข้าใจชื่อเพลง/คำอังกฤษดีกว่าข้อความที่ถอดในเครื่อง) · เรียกเฉยๆ = เริ่มฟัง
        // v2.65 เรียกเฉยๆ ("สบายใจ") → ผู้ช่วยขานรับสั้นๆ ทันที ให้รู้ว่าฟังอยู่ (เดิมเงียบ — Arak: "พูดสบายใจแล้วไม่ตอบสนองอะไร")
        if (Voices.on(this) && audio != null) {   // v3.4 ดูก่อนว่าใครเรียก: เด็ก/คนไม่รู้จัก → คุยแบบปลอดภัย
            val all = if (more.isNotEmpty()) audio + more else audio
            Thread { val w = Voices.who(this, all); h.post { Diag.log(this, "wake voice: $w music=$music"); if (talking()) return@post
                // v3.5 เสียงนักร้องดังกลบ ทำให้ดูผิดว่าเป็นคนอื่น (ทดสอบแล้วผิดได้ 7 ใน 10) → ยังไม่ส่งเสียงนี้ให้ใคร ขานรับก่อน เพลงหยุดแล้วค่อยดูจากประโยคถัดไป
                if (music && w.person == null && w.safe) { onWakeOwner("", null, ShortArray(0)); return@post }
                if (w.safe) { wakeWho = w; wakeFrames = if (rest.length >= 2 || more.isNotEmpty()) (0 until all.size / Mic.FRAME).map { all.copyOfRange(it * Mic.FRAME, (it + 1) * Mic.FRAME) } else emptyList(); talk(null, true) } else { wakePerson = w.person?.takeIf { it.kind != "owner" }; onWakeOwner(rest, audio, more) } } }.start(); return
        }
        onWakeOwner(rest, audio, more)
    }
    private var wakeWho: Voices.Who? = null; private var wakeFrames: List<ShortArray> = emptyList(); private var wakePerson: Voices.Person? = null
    private fun onWakeOwner(rest: String, audio: ShortArray?, more: ShortArray) {
        if (rest.length >= 2) talk(null, true, if (audio != null && more.isNotEmpty()) audio + more else audio)
        else if (more.isNotEmpty()) talk(null, true, more)
        else talk(if (st.lang == "en") "(He just called your name. Reply with only a very short \"Yes?\" and wait for him.)" else "(เขาเพิ่งเรียกชื่อคุณเฉยๆ ตอบสั้นที่สุดแค่ \"ครับ ว่าไงครับ\" หรือ \"ค่ะ ว่าไงคะ\" ตามเพศเสียงของคุณ แล้วรอฟัง)", true)
    }
    /** v3.4 ทางสำรองของหน้าจอ (สั่งสั้นๆ) ได้ยินเสียงเด็ก/คนไม่รู้จัก → รับช่วงมาคุยแบบปลอดภัย */
    private fun safeWith(w: Voices.Who, pcm: ShortArray) = h.post { if (!talking()) { wakeWho = w; wakeFrames = (0 until pcm.size / Mic.FRAME).map { pcm.copyOfRange(it * Mic.FRAME, (it + 1) * Mic.FRAME) }; talk(null, true) } }
    private fun beep() { try { val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 70); tg.startTone(ToneGenerator.TONE_PROP_ACK, 160); h.postDelayed({ tg.release() }, 400) } catch (_: Exception) {} }

    // ---------- คุย ----------
    private fun talk(opening: String?, wake: Boolean, pre: ShortArray? = null) {
        if (talking()) { if (opening == null) live?.stop(); return }   // กดซ้ำระหว่างคุย = หยุด
        carry = null; reached = false
        if (wakeWho == null) Live.blockedWhy()?.let { carry = pre; wakePerson = null; return fail(it) }   // v3.2 เพิ่งรู้ว่ากุญแจ/โควตาใช้ไม่ได้ → ไปทางสำรองทันที
        // ผู้ช่วยใช้ช่องคอมร้าน (ถ้าเชื่อมแล้ว) ไม่งั้นช่องของแอปเอง (สร้างให้ครั้งแรก — ต้องมีเน็ต)
        val topic = st.aiTopic()
        if (topic.isEmpty()) {
            if (ensuring) return
            ensuring = true; setState("connecting")
            Thread { val ok = try { Net.ensureAppTopic(st); true } catch (e: Exception) { false }
                h.post { ensuring = false; state = if (readyMode) "ready" else "off"; if (ok) talk(opening, wake, pre) else fail(L.t("ต่อผู้ช่วยไม่ได้ — เช็กเน็ต", "Can't reach the assistant — check the internet")) } }.start()
            return
        }
        stopWake()
        // v2.58 หยุดเพลงในมือถือก่อนเปิดไมค์ (ไม่หรี่ — เพลงที่หรี่ยังรั่วเข้าไมค์บน Samsung) แล้วเล่นต่อเองตอนจบ
        Quiet.hold(this, if (wake) "wake" else "talk")
        // v2.57 ใช้ไมค์ร่วมกับ PhoneMic ได้: ไม่ปฏิเสธเพราะแอปอื่นใช้ไมค์อยู่แล้ว — เราเปิดไมค์แบบคุย (Android ให้สิทธิ์ก่อน)
        // PhoneMic ตั้งใจหลบให้เอง (ไมค์คอมเงียบชั่วคราว) แล้วกลับมาใช้ต่อเองหลังคุยจบ · ถ้าเรากลับเป็นฝ่ายได้แต่ความเงียบ (มีสายโทรเข้าจริง) ค่อยบอก
        val shared = Mic.testPcm == null && others()
        Diag.log(this, "talk start: wake=$wake shared=$shared mode=${am.mode} musicNow=${Quiet.musicOn(this)} live=${!st.simpleMic} ${Quiet.last}")
        if (!Mic.start(this, talk = true)) return fail(noMic = true, msg = if (shared) L.t("ไมค์ถูกใช้อยู่ (เช่น กำลังโทรศัพท์) — วางสายก่อนแล้วเรียกใหม่", "The mic is busy (e.g. a phone call) — hang up and try again") else L.t("เปิดไมค์ไม่ได้ — อนุญาตไมค์ให้สบายใจ", "Can't open the mic — allow the microphone"))
        if (shared) { log("share mic: another app (e.g. PhoneMic) is recording — it pauses while we talk"); val my = Mic.sessionId
            h.postDelayed({ if (talking() && Mic.sessionId == my && silenced()) { log("mic silenced (call?)"); endMsg = "error:" + (L.t("ตอนนี้มีสายโทรใช้ไมค์อยู่ — วางสายก่อนแล้วเรียกใหม่", "A call is using the mic — hang up and try again")); live?.stop() } }, 1500) }
        // v2.65 ไมค์ได้แต่ความเงียบ 3 วิแรก (Samsung หลังคำเรียก) → เปิดไมค์ใหม่ 1 ครั้ง แล้วต่อเข้าผู้ช่วยเหมือนเดิม
        if (Mic.testPcm == null) { val my0 = Mic.sessionId
            h.postDelayed({ if (talking() && Mic.sessionId == my0 && Mic.peak < 0.002f) {
                val sk = Mic.sink; Diag.log(this, "mic silent 3s after start (shared=$shared) — reopening mic"); Mic.stop()
                if (Mic.start(this, talk = true)) Mic.sink = sk } }, 3000) }
        heard = ""; said = ""; turnDone = true; lastEnd = ""; note = ""; fromWake = wake; heardSomething = false
        wakeWho?.let { w -> wakeWho = null; startSafe(topic, w, wakeFrames, wakeFrames.isEmpty()); wakeFrames = emptyList(); return }
        val p0 = wakePerson; wakePerson = null; startLive(topic, p0, wake) { l -> l.opening = opening; l.preAudio = pre }
        refreshNotif()
    }
    /** v3.4 คนที่กำลังคุยด้วย (ว่าง = เจ้าของ) ไว้โชว์บนจอ */
    private fun nameOf(p: Voices.Person?) = p?.name ?: L.t("แขก", "Guest")
    private fun callbacks(topic: String, me: () -> Talker?, who: () -> String) = object : Live.Cb {
        private fun mine() = me().let { it != null && live === it }
        override fun onState(s: String) { h.post { if (mine() && me()?.ended == false) setState(s) } }
        override fun onHeard(text: String) { h.post { if (!mine()) return@post; heard = text; if (turnDone) { turnDone = false; said = "" }; heardSomething = true; ui?.invoke(); refreshNotif() } }
        override fun onSaid(text: String) { h.post { if (!mine()) return@post; said = text; if (turnDone) { turnDone = false; heard = "" }; ui?.invoke() } }
        override fun onTool(name: String, args: JSONObject, reply: (JSONObject) -> Unit) { Brain.run(this@VoiceService, name, args, who(), reply) }
        override fun onMet(p: Voices.Person) { h.post { if (!mine()) return@post; withName = p.name; ui?.invoke() } }
        override fun onNote(text: String) { note = text; h.post { ui?.invoke() } }
        override fun onTurn(heard: String, said: String) { val w = who(); Chat.add(this@VoiceService, true, heard, w); Chat.add(this@VoiceService, false, said, w); turnDone = true; h.post { ui?.invoke() } }
        override fun onOther(w: Voices.Who, frames: List<ShortArray>): Boolean {
            val cur = me(); if (live !== cur) return false
            h.post { if (live !== cur) return@post; heard = ""; said = ""; turnDone = true
                if (w.safe) startSafe(topic, w, frames, false)
                else startLive(topic, w.person?.takeIf { it.kind != "owner" }, false) { l -> l.preAudio = ShortArray(frames.sumOf { it.size }).also { o -> var p = 0; for (x in frames) { x.copyInto(o, p); p += x.size } } } }
            return true
        }
        override fun onEnd(why: String) { val lv = me(); h.post { if (live != null && live !== lv) return@post; reached = lv?.everReady == true; if (!reached && why.startsWith("error:")) { carry = lv?.unsent(); fallbackAt = System.currentTimeMillis() }; if (live?.ended == true) live = null; lastEnd = endMsg ?: why; endMsg = null; afterTalk() } }
    }
    private fun startLive(topic: String, person: Voices.Person?, wake: Boolean, prep: (Live) -> Unit) {
        var l: Live? = null
        l = Live(this, topic, callbacks(topic, { l }, { l?.person?.id ?: "" })).also { it.person = person; it.car = carOn; it.skipOpeningIfSpoken = wake; prep(it) }
        withName = if (person == null) "" else person.name; safeMode = false; live = l; l.start(); ui?.invoke()
    }
    /** v3.4 เด็ก หรือคนที่ไม่รู้จักเสียง → คุยแบบปลอดภัย ไม่ส่งเสียงไป Google */
    private fun startSafe(topic: String, w: Voices.Who, frames: List<ShortArray>, greet: Boolean) {
        var l: Safe? = null
        l = Safe(this, topic, callbacks(topic, { l }, { l?.person?.id ?: "guest" }), greet, w.person)
        withName = nameOf(w.person); safeMode = true; Diag.log(this, "safe talk: $w"); live = l; l.start(frames); ui?.invoke(); refreshNotif()
    }
    private var endMsg: String? = null
    private var failText = ""; private var failAt = 0L
    /** noMic = เปิดไมค์ไม่ได้ (ทางสำรองก็ใช้ไมค์เหมือนกัน → ไม่ต้องสลับไป) */
    private fun fail(msg: String, noMic: Boolean = false) { reached = noMic; if (!noMic) fallbackAt = System.currentTimeMillis(); lastEnd = "error:$msg"; afterTalk() }
    private fun afterTalk() {
        state = if (readyMode) "ready" else "off"   // คุยจบแล้ว (ก่อนกลับไปรอคำเรียก)
        Mic.stopIf("voice")   // คืนไมค์ทันที
        // เรียกตอนไม่ได้เปิดหน้าจออยู่ แล้วคุยไม่ได้ → เสียงเตือน + บอกเหตุบนแจ้งเตือน (ไม่เงียบเฉยๆ)
        if (ui == null && lastEnd.startsWith("error:")) { failText = lastEnd.removePrefix("error:"); failAt = System.currentTimeMillis(); carry = null; fallbackAt = 0L
            try { val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 70); tg.startTone(ToneGenerator.TONE_PROP_NACK, 300); h.postDelayed({ tg.release() }, 600) } catch (_: Exception) {}
            h.postDelayed({ refreshNotif() }, 61_000) }
        share.released()   // PhoneMic กลับมาส่งเสียงให้คอมได้เลย
        Quiet.release(this)   // เพลงที่เราหยุดไว้ เล่นต่อเอง
        Diag.log(this, "talk end: ${lastEnd.ifEmpty { "-" }} · heard=\"${heard.take(60)}\" · note=${note.ifEmpty { "-" }} · micPeak=${"%.3f".format(Mic.peak)}")
        if (fromWake && !heardSomething && !lastEnd.startsWith("error:")) { st.trialFalse = st.trialFalse + 1; log("wake: nobody spoke → counted as false trigger") }
        fromWake = false; withName = ""; safeMode = false; wakeWho = null; wakePerson = null
        if (readyMode) enterReady() else { setState("off"); shutdown() }
        refreshNotif(); ui?.invoke()
    }


    private fun setState(s: String) { if (state != s) { state = s; log("state $s"); refreshNotif() }; ui?.invoke() }

    // ---------- ผลทดลองคำเรียก (ขั้น 1.5): เวลาที่ฟัง + แบตที่ลด (ตอนไม่ได้ชาร์จ) ----------
    private var segAt = 0L; private var segBatt = -1; private var segCharging = false
    private fun batt(): Pair<Int, Boolean> {
        val bm = getSystemService(BATTERY_SERVICE) as BatteryManager
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) to (Build.VERSION.SDK_INT >= 23 && bm.isCharging)
    }
    private fun segStart() { if (st.trialFrom == 0L) st.trialFrom = System.currentTimeMillis(); segAt = System.currentTimeMillis(); batt().let { segBatt = it.first; segCharging = it.second } }
    private fun segEnd() {
        if (segAt == 0L) return
        val ms = System.currentTimeMillis() - segAt
        st.trialListenMs = st.trialListenMs + ms
        val (b, ch) = batt()
        if (!segCharging && !ch && segBatt > 0 && b in 1..segBatt) { st.trialBattPct = st.trialBattPct + (segBatt - b); st.trialBattMs = st.trialBattMs + ms }
        segAt = 0L
        report()
    }
    /** ทุก 30 นาที: เก็บผลไว้ (กันบริการโดนปิดแล้วข้อมูลหาย) */
    private val trialTick = object : Runnable { override fun run() { if (wakeOn) { segEnd(); segStart() }; if (readyMode) h.postDelayed(this, 30 * 60_000L) } }
    /** ส่งผลทดลองให้ Claude อ่านเองได้ (ช่อง <topic>-stats บนตัวกลาง — ไม่ขึ้นในแอปเว็บ) */
    private fun report() {
        val t = st.aiTopic(); if (t.isEmpty() || st.trialFrom == 0L) return
        val rate = if (st.trialBattMs > 600_000) st.trialBattPct * 3600_000.0 / st.trialBattMs else -1.0
        val msg = "📊 wake v${Proto.VERSION} word=${st.wakeWord} hours=%.1f hits=${st.trialHits} false=${st.trialFalse} yield=${st.trialYield} batt=%.1f%%/h".format(st.trialListenMs / 3600_000.0, rate)
        Thread { try { Net.post("${Proto.RELAY}/t/$t-stats/pub", msg) } catch (_: Exception) {} }.start()
    }

    // ---------- ทักเมื่อขึ้นรถ (บลูทูธรถเชื่อม) ----------
    private val bt = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val d: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) else @Suppress("DEPRECATION") i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            val cls = try { d?.bluetoothClass?.deviceClass } catch (e: SecurityException) { null }
            log("bt ${i.action?.substringAfterLast('.')} class=$cls")
            if (cls != BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO && cls != BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE) return
            carOn = i.action == BluetoothDevice.ACTION_ACL_CONNECTED
            if (!carOn) return
            if (!st.greet || talking() || System.currentTimeMillis() - st.greetAt < 30 * 60_000L) return
            st.greetAt = System.currentTimeMillis()
            greetSoon()
        }
    }
    /** รอเสียงย้ายไปลำโพงรถสักครู่ + ถามสถานะคอมร้าน แล้วทัก */
    fun greetSoon() {
        carOn = true
        Thread {
            Thread.sleep(4000)
            var pc: String? = null
            if (st.topic.isNotEmpty()) {
                val b = try { Net.toPc(st.topic, "status", 8) { it.startsWith("📡") || it.startsWith("🔌") } } catch (e: Exception) { null }
                pc = when { b == null -> null; b.contains("🟢") -> "on"; b.contains("⚫") -> "off/asleep"; else -> b.lines().first().take(80) }
                if (pc == "on") (try { Net.toPc(st.topic, "busy", 8) { it.startsWith("🔎") } } catch (e: Exception) { null })?.let { pc = "on — " + it.lines().take(2).joinToString(" ").take(160) }
            }
            h.post { if (!talking()) talk(Brain.greet(st.lang == "en", pc), false) }
        }.start()
    }
    private fun regBt() {
        if (btReg) return
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        try { registerReceiver(bt, IntentFilter(BluetoothDevice.ACTION_ACL_CONNECTED).apply { addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED) }); btReg = true } catch (e: Exception) { log("bt: $e") }
    }

    // ---------- แจ้งเตือน ----------
    private fun notif(): Notification {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CH, L.t("ผู้ช่วยเสียง", "Voice assistant"), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val fl = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        fun svc(a: String, rq: Int) = if (Build.VERSION.SDK_INT >= 26) PendingIntent.getForegroundService(this, rq, Intent(this, VoiceService::class.java).setAction(a), fl)
            else PendingIntent.getService(this, rq, Intent(this, VoiceService::class.java).setAction(a), fl)
        val open = PendingIntent.getActivity(this, 30, Intent(this, MainActivity::class.java), fl)
        val talkingNow = talking()
        val word = if (st.wakeWord == "hey") L.t("เฮ้ สบายใจ", "Hey Sabaijai") else L.t("สบายใจ", "Sabaijai")
        val wakeErr = Wake.lastError
        val title = when (state) {
            "connecting" -> MicWord.open()
            "listening" -> MicWord.listen()
            "thinking" -> MicWord.think()
            "speaking" -> MicWord.speak()
            else -> when {
                wakeOn -> MicWord.wait()
                yielding -> MicWord.busy()
                st.wake && wakeErr != null -> MicWord.cant()
                else -> L.t("สบายใจพร้อม", "Sabaijai is ready")
            }
        }
        val text = when {
            !talkingNow && System.currentTimeMillis() - failAt < 60_000 -> L.t("เมื่อกี้คุยไม่ได้: ", "Couldn't talk just now: ") + failText
            talkingNow -> (heard.ifEmpty { said }).ifEmpty { L.t("แตะ \"หยุดคุย\" เพื่อจบ", "Tap \"Stop\" to end") }
            yielding -> L.t("แอปนั้นเลิกใช้เมื่อไหร่ จะกลับมารอเรียกเอง", "Waits for you again when that app is done")
            st.wake && !wakeOn && wakeErr != null -> wakeErr
            else -> listOfNotNull(if (wakeOn) L.t("พูด “$word”", "say “$word”") else null,
                if (st.buttons) L.t("กดเล่น/หยุด 2 ครั้ง", "double-press play/pause") else null, L.t("แตะ 🎤 คุยเลย", "tap 🎤 Talk")).joinToString(" · ")
        }
        @Suppress("DEPRECATION")
        val b = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CH) else Notification.Builder(this))
            .setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
            .setContentIntent(open).setOnlyAlertOnce(true).setShowWhen(false).setOngoing(true)
        if (talkingNow) b.addAction(Notification.Action.Builder(null, L.t("⏹ หยุดคุย", "⏹ Stop"), svc(STOP_TALK, 31)).build())
        else b.addAction(Notification.Action.Builder(null, L.t("🎤 คุยเลย", "🎤 Talk"), svc(TALK, 32)).build())
        if (readyMode) b.addAction(Notification.Action.Builder(null, L.t("ปิดการฟัง", "Turn off"), svc(OFF, 33)).build())
        return b.build()
    }
    private fun refreshNotif() { if (me === this && (readyMode || talking())) try { (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NID, notif()) } catch (_: Exception) {} }

    private fun shutdown() {
        stopWake(); Mic.stopIf("voice"); Wake.stop(); h.removeCallbacks(trialTick); h.removeCallbacks(guard)
        if (btReg) { try { unregisterReceiver(bt) } catch (_: Exception) {}; btReg = false }
        if (recCbReg && recCb != null) { am.unregisterAudioRecordingCallback(recCb); recCbReg = false }
        yielding = false; share.close()
        setState("off")
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
        stopSelf()
    }
    override fun onDestroy() {
        h.removeCallbacks(guard); live?.stop(); stopWake(); Mic.stopIf("voice"); share.close()
        if (btReg) try { unregisterReceiver(bt) } catch (_: Exception) {}
        if (recCbReg && recCb != null) try { am.unregisterAudioRecordingCallback(recCb) } catch (_: Exception) {}
        if (me === this) me = null; state = "off"; wakeOn = false; yielding = false; super.onDestroy()
    }
}

/** ปุ่มสั่งเสียงของหูฟัง/รถ (กดค้าง) หรือทางลัด → เริ่มคุยทันที แล้วปิดตัวเอง (ทำงานบนหน้าล็อกได้) */
class TalkActivity : android.app.Activity() {
    override fun onCreate(b: android.os.Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        L.load(this)
        if (!Mic.allowed(this)) startActivity(Intent(this, MainActivity::class.java).putExtra("listen", true))
        else if (!VoiceService.talking()) VoiceService.send(this, VoiceService.TALK)
        finish()
    }
}
