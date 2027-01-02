// PhoneMic (ไมค์มือถือ) — งานเบื้องหลัง: อัดเสียงจากไมค์มือถือแล้วส่งให้คอม (ทำงานต่อตอนจอดับ/สลับแอป)
package com.arak.sabaijaimic

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.min

/** สถานะที่หน้าจอแอปอ่านไปแสดง */
object MicState {
    @Volatile var running = false
    @Volatile var connected = false
    @Volatile var muted = false
    @Volatile var status = "ปิดไมโครโฟนอยู่"
    @Volatile var detail = ""
    @Volatile var level = 0f
    @Volatile var stopReason: String? = null
    /** แอปอื่นกำลังใช้ไมโครโฟน → พักส่งให้คอมชั่วคราว */
    @Volatile var paused = false
    /** ทางที่ต่ออยู่ (Wi-Fi / สาย USB / อินเทอร์เน็ต) โชว์เป็นป้ายบนการ์ด */
    @Volatile var via = ""
    /** แหล่งเสียงที่เปิดอยู่ + ระบบนับเป็นไมค์ส่วนตัวไหม (ไว้ให้ชุดทดสอบตรวจ) */
    @Volatile var source = -1
    /** เหตุที่พัก (โชว์บนหน้าจอ) */
    @Volatile var pauseWhy = ""
    @Volatile var privacySensitive = false
    /** v2.7: ต่อคอมไม่ได้นานแล้ว → โหมด "รอคอมกลับมา" (เช็กเบาๆ เป็นระยะ ไม่ใช้ไมค์) */
    @Volatile var waiting = false
    /** v2.9: กำลังคุยสายอยู่ และส่งเสียงต่อให้คอม (โหมดอัดสายผ่านคอม) */
    @Volatile var inCall = false
}

class MicService : Service() {
    companion object {
        const val CH = "mic"
        const val ACT_STOP = "stop"; const val ACT_MUTE = "mute"
        fun start(ctx: Context) {
            val i = Intent(ctx, MicService::class.java)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }
        fun stop(ctx: Context) { ctx.startService(Intent(ctx, MicService::class.java).setAction(ACT_STOP)) }
        /** ใช้ในชุดทดสอบเท่านั้น: บังคับไปทางเน็ต */
        @Volatile var testForceRelay = false
        /** v2.7: ต่อไม่ได้ติดกันนานเท่านี้ → เลิกลองถี่ๆ เปลี่ยนเป็น "รอคอมกลับมา" (เดิม v2.5 หยุดไมค์ไปเลย
         *  → คอมรีสตาร์ท/บูตช้าแล้วกลับมา มือถือไม่ต่อเอง ต้องไปแตะใหม่) · ชุดทดสอบปรับเวลาให้สั้นได้ */
        @Volatile var fastMs = 120_000L
        /** ระหว่างรอ เช็กว่าคอมกลับมาหรือยังทุกเท่านี้ (ไม่ใช้ไมค์) */
        @Volatile var waitPollMs = 15_000L
        /** รอนานสุดเท่านี้ แล้วค่อยหยุดเอง (กันรอทั้งคืนตอนปิดร้าน) */
        @Volatile var waitMaxMs = 60 * 60_000L
        /** ใช้ในชุดทดสอบเท่านั้น: ทำเหมือนคอมดับ/หายไป */
        @Volatile var testPcOff = false
        /** เปลี่ยนตัวเลือกเสียงระหว่างใช้งาน → เปิดไมค์ใหม่ทันที */
        @Volatile var restartRecorder = false
        /** v2.19: Wi-Fi ช้า → ส่งเสียงแบบเบา (บีบอัด เบากว่าราว 8 เท่า) แทนเสียงเต็ม กันสายหลุด */
        @Volatile var lite = false
        /** v2.19: ไม่ได้ยินคอมตอบนานเท่านี้ถึงถือว่าหลุด (เดิม 6 วิ สั้นไป ตอน Wi-Fi/เน็ตช้าตัดทิ้งทั้งที่ยังใช้ได้) */
        const val DEAD_LOCAL_MS = 12_000L
        const val DEAD_NET_MS = 15_000L
        /** ตอบช้ากว่านี้ = Wi-Fi ช้า เปลี่ยนเป็นเสียงแบบเบา · เร็วกว่า GOOD ติดกัน 1 นาที = กลับเป็นเสียงเต็ม */
        const val SLOW_MS = 700L
        const val GOOD_MS = 300L
        @Volatile var goodBackMs = 60_000L
        fun toggleMute(ctx: Context) { ctx.startService(Intent(ctx, MicService::class.java).setAction(ACT_MUTE)) }
    }

    private lateinit var store: Store
    @Volatile private var stopping = false
    /** ไมค์ที่เปิดอยู่ตอนนี้ — กดหยุดแล้วปิดทันที ไม่รอรอบถัดไป */
    @Volatile private var curRec: AudioRecord? = null
    @Volatile private var link: Link? = null
    @Volatile private var probeResult: Link? = null
    private var worker: Thread? = null
    private var recorder: Thread? = null
    private var wake: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    @Volatile private var otherAppMic = false
    /** ระบบตัดเสียงไมค์ของเราเอง (ได้แต่ความเงียบ) */
    @Volatile private var selfSilenced = false
    /** v2.9 ส่งเสียงต่อระหว่างสาย (เช็กทุก 1 วิ) */
    private var kcAt = 0L; private var kc = false
    private fun keepCall(): Boolean { val now = System.currentTimeMillis(); if (now - kcAt > 1000) { kcAt = now; kc = CallMic.active(this) }; return kc }
    /** v2.9 จำผลจริงของเครื่องนี้: ระหว่างสาย Android ยอมให้ใช้ไมค์ไหม (โชว์ในหน้าตั้งค่า) */
    private fun callResult(ok: Boolean) { if (!ok) CallMicA11y.badge(false); try { store.callWorks = if (ok) 1 else -1 } catch (_: Exception) {} }
    /** ไมค์ที่เปิดอยู่เปิดแบบ "ระหว่างสาย" (ไม่ตัดเสียงลำโพง เพื่อให้ได้เสียงคนโทรมาด้วย) */
    @Volatile private var recCall = false
    @Volatile private var mySession = -1
    private var recCb: Any? = null
    // v2.16 แบ่งเสียงให้สบายใจฟังคำเรียก: บริการแบ่งเสียงเปิดอยู่เฉพาะตอนไมค์เปิด
    private var sharing = false
    private val shareCon = object : android.content.ServiceConnection { override fun onServiceConnected(n: android.content.ComponentName?, b: IBinder?) {}; override fun onServiceDisconnected(n: android.content.ComponentName?) {} }
    private fun syncTap() = WakeTap.state(MicState.running && MicState.connected && !MicState.muted && !MicState.inCall, MicState.paused)
    /** สบายใจเพิ่งคืนไมค์ (คุยจบ) → ช่วงสั้นๆ นี้ไม่ต้องรอเผื่อ 4–15 วิ */
    @Volatile private var quickUntil = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACT_STOP -> { shutdown(null); return START_NOT_STICKY }
            ACT_MUTE -> {
                MicState.muted = !MicState.muted
                // v2.1: ห้ามส่งเน็ตจากเธรดหน้าจอ (Android โยน error → สายหลุดแล้วต่อใหม่ = หน้าจอเปลี่ยนช้า)
                val l = link; val on = MicState.muted
                Thread { try { l?.sendText(JSONObject().put("t", "mute").put("on", on).toString()) } catch (_: Exception) {} }.start()
                notifyNow(); return START_NOT_STICKY
            }
        }
        if (MicState.running) { notifyNow(); return START_STICKY }
        store = Store(this); L.load(this)
        val pc = store.selectedPc()
        if (pc == null) { MicState.status = L.t("เพิ่มคอมพิวเตอร์ก่อนเริ่มใช้งาน", "Add a computer to start."); stopSelf(); return START_NOT_STICKY }
        try { getSystemService(NotificationManager::class.java).cancel(2) } catch (_: Exception) {}
        MicState.running = true; MicState.connected = false; MicState.muted = false; MicState.stopReason = null; MicState.paused = false; MicState.pauseWhy = ""; MicState.waiting = false
        MicState.status = L.t("กำลังค้นหา ${pc.name}", "Looking for ${pc.name}"); MicState.detail = ""
        stopping = false
        startFg()
        WakeTap.released = { quickUntil = System.currentTimeMillis() + 4000; conflictStreak = 0 }
        sharing = try { bindService(Intent(this, WakeShare::class.java), shareCon, Context.BIND_AUTO_CREATE) } catch (_: Exception) { false }
        @SuppressLint("WakelockTimeout")
        wake = (getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sabaijaimic:mic").apply { acquire() }
        @Suppress("DEPRECATION")
        wifiLock = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
            .createWifiLock(if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF, "sabaijaimic").apply { acquire() }
        recorder = Thread({ recordLoop() }, "mic-rec").apply { priority = Thread.MAX_PRIORITY; start() }
        worker = Thread({ connectLoop() }, "mic-net").apply { start() }
        return START_STICKY
    }

    private fun startFg() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH) == null)
            nm.createNotificationChannel(NotificationChannel(CH, "PhoneMic", NotificationManager.IMPORTANCE_LOW))
        val n = buildNote()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(1, n)
    }

    private fun buildNote(): Notification {
        val pi = { a: String?, rc: Int ->
            val i = if (a == null) Intent(this, MainActivity::class.java) else Intent(this, MicService::class.java).setAction(a)
            if (a == null) PendingIntent.getActivity(this, rc, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            else PendingIntent.getService(this, rc, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CH) else @Suppress("DEPRECATION") Notification.Builder(this)
        val title = if (MicState.inCall && MicState.connected && !MicState.paused && !MicState.muted) L.t("กำลังส่งเสียงไปยังคอมพิวเตอร์ระหว่างสาย", "Sending call audio to the computer") else if (MicState.waiting) L.t("PhoneMic กำลังรอคอมพิวเตอร์", "PhoneMic: waiting for the computer") else if (MicState.paused) L.t("พักการส่งเสียง เนื่องจาก", "Paused because ") + MicState.pauseWhy.ifEmpty { L.t("แอปอื่นกำลังใช้ไมโครโฟน", "another app is using the mic") } else if (MicState.muted) L.t("ปิดเสียงไมโครโฟนอยู่", "Mic is muted") else if (MicState.connected) L.t("กำลังส่งเสียงไปยังคอมพิวเตอร์", "Sending your voice to the computer") else L.t("PhoneMic กำลังเชื่อมต่อ", "PhoneMic: connecting")
        b.setSmallIcon(R.drawable.ic_stat_mic).setColor(android.graphics.Color.rgb(15, 159, 110)).setContentTitle(title).setContentText(MicState.status).setStyle(Notification.BigTextStyle().bigText(if (MicState.detail.isBlank()) MicState.status else MicState.status + "\n" + MicState.detail))
            .setOngoing(true).setContentIntent(pi(null, 0))
        if (!MicState.waiting) b.addAction(Notification.Action.Builder(null, if (MicState.muted) L.t("เปิดเสียง", "Unmute") else L.t("ปิดเสียงชั่วคราว", "Mute for now"), pi(ACT_MUTE, 1)).build())
        b.addAction(Notification.Action.Builder(null, if (MicState.waiting) L.t("หยุดรอ", "Stop waiting") else L.t("ปิดไมโครโฟน", "Stop mic"), pi(ACT_STOP, 2)).build())
        return b.build()
    }
    private var lastNote = ""
    private fun notifyNow() {
        val key = "${MicState.inCall}|${MicState.waiting}|${MicState.paused}|${MicState.muted}|${MicState.connected}|${MicState.status}"
        if (key == lastNote || !MicState.running) return
        lastNote = key
        getSystemService(NotificationManager::class.java).notify(1, buildNote())
    }

    private fun setStatus(s: String, d: String = "", conn: Boolean = MicState.connected) {
        MicState.status = s; MicState.detail = d; MicState.connected = conn; notifyNow()
    }

    // ---------------- อัดเสียง ----------------
    // แหล่งเสียงที่นับว่า "แอปอื่นใช้ไมค์" (ไม่นับตัวฟังคำปลุกผู้ช่วยที่ระบบเปิดค้างไว้)
    private val realSources = setOf(0, 1, 5, 6, 7, 9, 10)

    private fun watchOtherApps() {
        if (Build.VERSION.SDK_INT < 24) return
        val am = getSystemService(AudioManager::class.java) ?: return
        val cb = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) { evalConfigs(configs) }
        }
        am.registerAudioRecordingCallback(cb, null); recCb = cb
        evalConfigs(am.activeRecordingConfigurations)
    }
    private fun evalConfigs(cs: List<AudioRecordingConfiguration>) {
        val others = cs.any { c ->
            c.clientAudioSessionId != mySession && (Build.VERSION.SDK_INT < 29 || c.clientAudioSource in realSources)
        }
        val silenced = Build.VERSION.SDK_INT >= 29 && cs.any { it.clientAudioSessionId == mySession && it.isClientSilenced }
        if (silenced != selfSilenced) android.util.Log.i("SBJMIC_CALL", "silenced=$silenced others=$others callMode=$callMode")
        selfSilenced = silenced
        otherAppMic = others || silenced
        if (otherAppMic) lastConflict = System.currentTimeMillis()
    }

    // v1.9: มีสายโทร/แอปคุยเสียง (LINE, Messenger, โหมดคุยเสียงของแอป Claude ฯลฯ) → ระบบเปลี่ยนโหมดเสียงก่อนแอปนั้นเปิดไมค์
    // เราดูโหมดนี้ แล้วหลบ "ก่อน" แอปนั้นจะเปิดไมค์ ไม่ใช่ไปแย่งแล้วค่อยถอย
    @Volatile private var callMode = false
    private var modeCb: Any? = null
    private fun inCallMode(): Boolean {
        val m = try { getSystemService(AudioManager::class.java)?.mode ?: 0 } catch (_: Exception) { 0 }
        return m != AudioManager.MODE_NORMAL && m != AudioManager.MODE_INVALID && m != AudioManager.MODE_CURRENT
    }
    private fun watchCallMode() {
        callMode = inCallMode()
        if (Build.VERSION.SDK_INT >= 31) {
            val am = getSystemService(AudioManager::class.java) ?: return
            val l = AudioManager.OnModeChangedListener { m ->
                callMode = m != AudioManager.MODE_NORMAL
                if (callMode) lastConflict = System.currentTimeMillis()
            }
            am.addOnModeChangedListener(mainExecutor, l); modeCb = l
        }
    }

    /** เวลาล่าสุดที่เห็นแอปอื่นต้องการไมค์ */
    @Volatile private var lastConflict = 0L
    /** ชนกันถี่ → รอนานขึ้นเรื่อยๆ (4 → 8 → 15 วิ) ไม่สลับไปมาจนแอปอื่นใช้ไม่ได้ */
    private var conflictStreak = 0
    private var lastPauseAt = 0L
    private fun holdMs() = when { System.currentTimeMillis() < quickUntil -> 150L; conflictStreak <= 1 -> 4000L; conflictStreak == 2 -> 8000L; else -> 15000L }
    private fun someoneElseWantsMic(): Boolean {
        callMode = inCallMode()
        val kcall = callMode && keepCall()
        MicState.inCall = kcall
        // v2.9: โหมดส่งเสียงระหว่างสาย → ไม่หลบให้สาย หลบเฉพาะตอน Android ตัดเสียงเราจริงๆ
        val c = if (kcall) selfSilenced else (otherAppMic || callMode)
        if (c) { lastConflict = System.currentTimeMillis(); MicState.pauseWhy = if (kcall) L.t("Android จำกัดการใช้ไมโครโฟนระหว่างสาย โปรดตรวจสอบการตั้งค่าการช่วยเหลือพิเศษ", "Android blocked mic access during this call. Check Accessibility settings.") else if (callMode) L.t("โทรศัพท์กำลังใช้งานสายสนทนา", "A call or voice-chat app is active") else L.t("แอปอื่นกำลังใช้ไมโครโฟน", "Another app is using the mic") }
        return c
    }
    private fun enterPause() {
        val now = System.currentTimeMillis()
        if (!MicState.paused) { conflictStreak = if (now - lastPauseAt < 60000) conflictStreak + 1 else 1; lastPauseAt = now }
        lastConflict = now
        if (MicState.pauseWhy.isEmpty()) MicState.pauseWhy = if (callMode) L.t("โทรศัพท์กำลังใช้งานสายสนทนา", "A call or voice-chat app is active") else L.t("แอปอื่นกำลังใช้ไมโครโฟน", "Another app is using the mic")
        setPaused(true)
    }
    private fun setPaused(p: Boolean) {
        if (MicState.paused == p) return
        MicState.paused = p; if (p) MicState.level = 0f else MicState.pauseWhy = ""
        try { link?.sendText(JSONObject().put("t", "pause").put("on", p).toString()) } catch (_: Exception) {}
        notifyNow()
    }

    @SuppressLint("MissingPermission")
    private fun openRecorder(): Pair<AudioRecord, Int>? {
        // v1.9 ต้นเหตุบั๊กแย่งไมค์: VOICE_COMMUNICATION แบบเดิม Android นับเป็น "ไมค์ส่วนตัว" ได้สิทธิ์ก่อนทุกแอป
        // → แอปอื่น (เช่น คุยเสียงกับ Claude) ได้แต่ความเงียบ. ตอนนี้บอกระบบว่า "ไม่ใช่ส่วนตัว" (Android 11+) ให้แอปอื่นได้ก่อนเสมอ
        // Android 10 ลงไปทำแบบนั้นไม่ได้ → ใช้ MIC ธรรมดา (ยอมเสียตัวตัดเสียงรบกวน ดีกว่าแย่งไมค์แอปอื่น)
        val clean = store.cleanVoice
        val canShare = Build.VERSION.SDK_INT >= 30
        // v2.9: ระหว่างสาย ใช้ไมค์ดิบ (ตัวตัดเสียงก้องจะลบเสียงคนโทรมาที่ออกลำโพงทิ้ง)
        recCall = callMode && keepCall()
        CallMicA11y.badge(recCall); if (recCall) Thread.sleep(400) // ป้ายต้องขึ้นจอก่อน Android ถึงยอมให้ใช้ไมค์
        val src = if (clean && canShare && !recCall) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.MIC
        for (r in intArrayOf(48000, 44100)) {
            try {
                val min = AudioRecord.getMinBufferSize(r, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                if (min <= 0) continue
                val size = maxOf(min, r / 5 * 2)
                val a = if (canShare) AudioRecord.Builder().setAudioSource(src)
                        .setAudioFormat(AudioFormat.Builder().setSampleRate(r).setChannelMask(AudioFormat.CHANNEL_IN_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                        .setBufferSizeInBytes(size).setPrivacySensitive(false).build()
                    else AudioRecord(src, r, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
                if (a.state == AudioRecord.STATE_INITIALIZED) {
                    android.util.Log.i("SBJMIC_CALL", "rec open src=$src inCall=$recCall")
                    MicState.source = src; MicState.privacySensitive = if (canShare) a.isPrivacySensitive else false
                    return Pair(a, r)
                } else a.release()
            } catch (_: Exception) {}
        }
        return null
    }

    private fun recordLoop() {
        try { watchOtherApps() } catch (_: Exception) {}
        try { watchCallMode() } catch (_: Exception) {}
        val out48 = ShortArray(960); val relayBuf = ShortArray(960); var relayFill = 0
        val st = Proto.AdpcmState(); var seq = 0; var openFails = 0
        while (!stopping) {
            syncTap()
            // ใช้ไมค์เฉพาะตอนต่อคอมติดแล้ว — ระหว่างรอต่อ/คอมรีสตาร์ท ไมค์ว่างให้แอปอื่นใช้ (v1.2)
            if (!MicState.connected) { MicState.level = 0f; Thread.sleep(150); continue }
            // v2.6: ปิดเสียงชั่วคราว = ปล่อยไมค์คืนให้มือถือจริงๆ (เดิมยังจับไมค์ไว้ แค่ไม่ส่งเสียง → แอปอื่นเช่น Claude ใช้ไมค์ไม่ได้)
            if (MicState.muted) { MicState.level = 0f; Thread.sleep(100); continue }
            // v1.9: แอปอื่นต้องการไมค์ → พัก และคืนไมค์จนกว่าแอปนั้นเลิกใช้จริง + รอเผื่ออีก 4–15 วิ
            // (แอปคุยเสียงมักปิด-เปิดไมค์เป็นช่วงๆ ถ้ากลับเร็วไปจะไปแย่งตอนที่แอปนั้นจะฟังต่อ)
            if (someoneElseWantsMic()) { enterPause(); Thread.sleep(200); continue }
            if (MicState.paused) {
                if (System.currentTimeMillis() - lastConflict < holdMs()) { Thread.sleep(200); continue }
                setPaused(false)
            }
            val opened = openRecorder()
            if (opened == null) {
                android.util.Log.i("SBJMIC_CALL", "open failed callMode=$callMode keep=${keepCall()}")
                openFails++
                if (openFails >= 6) { shutdown(L.t("เปิดไมโครโฟนไม่ได้ โปรดตรวจสอบสิทธิ์หรือปิดแอปอื่นที่ใช้ไมโครโฟน", "Cannot access the mic. Check permissions or close other apps using it.")); return }
                enterPause(); continue // เปิดไม่ได้ = มีแอปอื่นยึดอยู่ → พักแบบเดียวกัน ไม่รีบเปิดซ้ำ
            }
            openFails = 0
            val (rec, rate) = opened
            MicService.restartRecorder = false
            val chunk = rate / 50 // 20ms
            val buf = ShortArray(chunk)
            var n20 = 0
            try {
                mySession = rec.audioSessionId
                rec.startRecording()
                if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw IllegalStateException("start")
                curRec = rec
                while (!stopping && !MicService.restartRecorder && MicState.connected && !MicState.muted) {
                    // เช็กทุก 20ms ว่ามีแอปอื่นมาขอไมค์ไหม (โหมดสายโทร เช็กทุก 200ms)
                    n20++
                    val cm = callMode || (n20 % 10 == 0 && inCallMode())
                    if (cm) callMode = true
                    if (cm && keepCall()) { MicState.inCall = true; if (!recCall) { android.util.Log.i("SBJMIC_CALL", "call started -> reopen raw mic"); break }; if (selfSilenced) { android.util.Log.i("SBJMIC_CALL", "silenced in call"); callResult(false); MicState.pauseWhy = L.t("Android จำกัดการใช้ไมโครโฟนระหว่างสาย", "Android blocks the mic during calls"); enterPause(); break } else if (n20 == 100) callResult(true) }
                    else if (otherAppMic || cm) { enterPause(); break }
                    if (recCall && !cm && n20 % 10 == 0 && !inCallMode()) { callMode = false; MicState.inCall = false; CallMicA11y.badge(false); break } // วางสายแล้ว → เปิดไมค์แบบปกติใหม่
                    var got = 0
                    while (got < chunk && !stopping) { val n = rec.read(buf, got, chunk - got); if (n < 0) throw IllegalStateException("read $n"); got += n }
                    if (stopping) break
                    val g = store.gainPct / 100f
                    var peak = 0
                    for (i in 0 until 960) {
                        val v = if (rate == 48000) buf[i].toInt() else {
                            val pos = i * (chunk - 1) / 959f; val a = pos.toInt(); val f = pos - a
                            (buf[a] * (1 - f) + buf[min(a + 1, chunk - 1)] * f).toInt()
                        }
                        var x = (v * g).toInt(); if (x > 32767) x = 32767; if (x < -32768) x = -32768
                        out48[i] = x.toShort(); val ax = abs(x); if (ax > peak) peak = ax
                    }
                    MicState.level = if (MicState.muted) 0f else maxOf(MicState.level * 0.8f, Proto.loud(peak))
                    if (n20 % 10 == 0) syncTap()
                    if (WakeTap.on && !recCall && !MicState.muted) WakeTap.offer(out48, 960)   // ระหว่างคุยสายไม่แบ่ง
                    val l = link
                    if (l == null || !l.alive || !MicState.connected || MicState.muted) { relayFill = 0; continue }
                    if (l.local && !lite) {
                        l.sendAudio(Proto.audioPacket(Proto.AUDIO_PCM48, seq++, Proto.pcmBytes(out48, 960)))
                    } else {
                        for (i in 0 until 480) relayBuf[relayFill + i] = ((out48[i * 2] + out48[i * 2 + 1]) / 2).toShort()
                        relayFill += 480
                        if (relayFill >= 960) { l.sendAudio(Proto.audioPacket(Proto.AUDIO_ADPCM24, seq++, Proto.adpcmEncode(relayBuf, 960, st))); relayFill = 0 }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.i("SBJMIC_CALL", "rec error ${e.message} callMode=$callMode keep=${keepCall()}")
                // อ่านไม่ได้/เริ่มไม่ได้ = ระบบตัดไมค์เราให้แอปอื่น → พักรอ (เดิมรอแค่ 0.3 วิแล้วแย่งคืน ทำให้แอปอื่นพัง)
                if (!stopping) enterPause()
            } finally { curRec = null; try { rec.stop() } catch (_: Exception) {}; rec.release(); relayFill = 0; MicState.source = -1 }
        }
    }

    // ---------------- ต่อคอม ----------------
    private fun tryLocal(pc: PcInfo, quick: Boolean): Link? {
        if (testForceRelay) return null
        val cands = LinkedHashSet<String>()
        for (f in Net.discover(if (quick) 500 else 800)) if (f.pc == pc.pc) cands.add(f.ip)
        cands.addAll(pc.ips)
        for (ip in cands) {
            if (stopping) return null
            try {
                val l = TcpLink(this, ip, pc.port, 900)
                val r = Handshake.run(l, store, pc, false)
                if (r.ok) { store.updateNet(pc.pc, r.name, r.ips); return l }
                l.close()
                if (r.fatal) { shutdown(r.msg); return null }
            } catch (_: Exception) {}
        }
        return null
    }
    private fun tryRelay(pc: PcInfo): Link? {
        return try {
            val l = RelayLink(Proto.room(pc.key))
            if (!l.alive) { MicState.detail = L.t("โปรดเปิด PhoneMic บนคอมพิวเตอร์และตรวจสอบการเชื่อมต่ออินเทอร์เน็ต", "PhoneMic isn't open on the computer, or it has no internet"); return null }
            l.sendText("{\"t\":\"hi\"}")
            val r = Handshake.run(l, store, pc, false)
            if (r.ok) { store.updateNet(pc.pc, r.name, null); l } else { l.close(); if (r.fatal) shutdown(r.msg); null }
        } catch (_: Exception) { null }
    }

    private fun viaText(v: String) = when (v) { "usb" -> L.t("สาย USB", "USB cable"); "hotspot" -> L.t("ฮอตสปอตโทรศัพท์", "Phone hotspot"); "net" -> L.t("อินเทอร์เน็ต", "Internet"); else -> "Wi-Fi" }

    /** v2.7: ระหว่างรอคอมนานๆ ปล่อยตัวล็อก Wi-Fi แบบเร็ว (ประหยัดแบต) ต่อติดแล้วค่อยล็อกกลับ */
    private fun wifiHold(on: Boolean) { try { val w = wifiLock ?: return; if (on && !w.isHeld) w.acquire() else if (!on && w.isHeld) w.release() } catch (_: Exception) {} }

    private fun connectLoop() {
        var fails = 0
        // v2.7: ต่อไม่ได้ (คอมหลับ/รีสตาร์ท/บูตค้าง/ไม่มีเน็ต):
        //   2 นาทีแรก ลองถี่ (1.5–4 วิ) → จากนั้น "รอคอมกลับมา" เช็กทุก 15 วิ แบบเบาๆ ไม่ใช้ไมค์ เจอเมื่อไหร่ต่อเองทันที
        //   รอครบ 1 ชั่วโมงแล้วยังไม่มา → หยุดเองพร้อมบอกเหตุผล · ไม่โชว์จำนวนครั้ง (v2.5)
        var since = System.currentTimeMillis()
        while (!stopping) {
            val pc = store.selectedPc() ?: break
            val gone = System.currentTimeMillis() - since
            val waiting = gone >= fastMs
            if (waiting != MicState.waiting) { MicState.waiting = waiting; wifiHold(!waiting) }
            if (waiting && gone >= fastMs + waitMaxMs) {
                shutdown(L.t("PhoneMic หยุดรอ ${pc.name} หลังจากครบ 1 ชั่วโมง",
                             "PhoneMic stopped waiting for ${pc.name} after one hour."))
                break
            }
            if (!waiting) setStatus(if (fails == 0) L.t("กำลังเชื่อมต่อกับ ${pc.name}", "Connecting to ${pc.name}") else L.t("กำลังเชื่อมต่อกับ ${pc.name} อีกครั้ง", "Reconnecting to ${pc.name}"), MicState.detail, false)
            var l = if (testPcOff) null else tryLocal(pc, waiting)
            if (l == null && !stopping && !testPcOff) l = tryRelay(pc)
            if (stopping) { l?.close(); break }
            if (l == null) {
                fails++
                if (waiting) {
                    setStatus(L.t("กำลังรอ ${pc.name}", "Waiting for ${pc.name}"),
                              L.t("PhoneMic จะเชื่อมต่ออีกครั้งโดยอัตโนมัติ ระหว่างรอจะไม่ใช้ไมโครโฟน", "PhoneMic releases the mic while waiting and reconnects automatically."), false)
                    sleepMs(waitPollMs)
                } else {
                    setStatus(L.t("กำลังลองเชื่อมต่อกับ ${pc.name} อีกครั้ง", "Retrying connection to ${pc.name}"), if (MicState.detail.isBlank()) L.t("ตรวจสอบว่าเปิด PhoneMic บนคอมพิวเตอร์และเชื่อมต่อเครือข่ายหรือสาย USB แล้ว", "Check PhoneMic on your computer and the network or USB connection.") else MicState.detail, false)
                    sleepMs(if (fails < 3) 1500 else 4000)
                }
                continue
            }
            if (MicState.waiting) { MicState.waiting = false; wifiHold(true) }
            fails = 0
            // v2.15: คอมเป็นรุ่นใหม่กว่า → เช็กอัปเดตเลย (ไมค์ใช้อยู่ = อัปเดตเองตอนหยุดไมค์ · แถบในแอปบอก)
            if (Updater.pcNewer() && Updater.newVer == null) { val c = applicationContext; Thread { Updater.run(c) }.start() }
            link = l
            MicState.via = viaText(l.via); setStatus(L.t("${pc.name} กำลังรับเสียง", "${pc.name} is receiving audio"), L.t("เชื่อมต่อผ่าน ", "Connected via ") + viaText(l.via), true)
            if (MicState.muted) l.sendText(JSONObject().put("t", "mute").put("on", true).toString())
            if (MicState.paused) l.sendText(JSONObject().put("t", "pause").put("on", true).toString())
            // อยู่ในสาย: ping ทุก 2 วิ, ถ้าใช้ทางเน็ตอยู่ คอยหาทางตรงทุก 10 วิ
            var lastPong = System.currentTimeMillis(); var lastPing = 0L; var lastProbe = System.currentTimeMillis()
            var probe: Thread? = null
            // v2.19: วัดว่าคอมตอบเร็วแค่ไหน → ช้า = เสียงแบบเบา · เร็วต่อเนื่อง 1 นาที = กลับเป็นเสียงเต็ม
            var pingAt = 0L; var goodSince = 0L; lite = false
            fun setLite(on: Boolean) {
                if (lite == on || !l!!.local) return
                lite = on; android.util.Log.i("SBJMIC_NET", "lite=$on")
                setStatus(L.t("${pc.name} กำลังรับเสียง", "${pc.name} is receiving audio"),
                    if (on) L.t("เชื่อมต่อผ่าน ${viaText(l!!.via)} สัญญาณอ่อน PhoneMic จึงลดอัตราข้อมูลเสียง", "Weak signal on ${viaText(l!!.via)}. PhoneMic reduced the audio bitrate.")
                    else L.t("เชื่อมต่อผ่าน ", "Connected via ") + viaText(l!!.via), true)
            }
            while (!stopping && l!!.alive) {
                val now = System.currentTimeMillis()
                if (now - lastPing > 2000) { l.sendText("{\"t\":\"ping\"}"); lastPing = now; if (pingAt == 0L) pingAt = now }
                if (pingAt != 0L && now - pingAt > SLOW_MS * 2) setLite(true)   // ยังไม่ตอบ ก็รู้แล้วว่าช้า
                val m = l.inbox.poll(250, java.util.concurrent.TimeUnit.MILLISECONDS)
                if (m == Link.CLOSED) break
                if (m != null) {
                    if (m.contains("\"pong\"") || m == "pong") {
                        val t = System.currentTimeMillis(); lastPong = t
                        if (pingAt != 0L) {
                            val rtt = t - pingAt; pingAt = 0L
                            if (rtt > SLOW_MS) { setLite(true); goodSince = 0L }
                            else if (rtt < GOOD_MS) { if (goodSince == 0L) goodSince = t; if (lite && t - goodSince > goodBackMs) setLite(false) }
                            else goodSince = 0L
                        }
                    }
                    else try {
                        val j = JSONObject(m)
                        when (j.optString("t")) {
                            "taken" -> { shutdown(L.t("โทรศัพท์อีกเครื่อง (${j.optString("by")}) ทำหน้าที่เป็นไมโครโฟนแทนแล้ว", "Another phone (${j.optString("by")}) is now this computer's mic")); break }
                            "no" -> { shutdown(if (j.optString("why") == "removed") L.t("คอมพิวเตอร์นำโทรศัพท์เครื่องนี้ออกจากรายการแล้ว", "The computer removed this phone") else L.t("คอมพิวเตอร์ยุติการเชื่อมต่อ", "The computer disconnected")); break }
                        }
                    } catch (_: Exception) {}
                }
                if (System.currentTimeMillis() - lastPong > (if (l.local) DEAD_LOCAL_MS else DEAD_NET_MS)) { android.util.Log.i("SBJMIC_NET", "no pong, drop"); break }
                if (testPcOff) break
                if (!l.local && probe == null && System.currentTimeMillis() - lastProbe > 10000) {
                    lastProbe = System.currentTimeMillis()
                    probe = Thread { probeResult = tryLocal(pc, true) }.apply { isDaemon = true; start() }
                }
                val pr = probe
                if (pr != null && !pr.isAlive) {
                    probe = null
                    val loc = probeResult; probeResult = null
                    if (loc != null) {
                        link = loc; val old = l; l = loc; old.close(); lastPong = System.currentTimeMillis(); pingAt = 0L; goodSince = 0L; lite = false
                        MicState.via = viaText(loc.via); setStatus(L.t("${pc.name} กำลังรับเสียง", "${pc.name} is receiving audio"), L.t("PhoneMic เปลี่ยนจากอินเทอร์เน็ตมาเชื่อมต่อผ่าน ${viaText(loc.via)}", "PhoneMic switched from the internet to ${viaText(loc.via)}."), true)
                    }
                }
            }
            link = null; l?.close(); since = System.currentTimeMillis(); fails = 0; lite = false
            if (!stopping) setStatus(L.t("การเชื่อมต่อขาดหาย กำลังเชื่อมต่ออีกครั้ง", "Connection lost. Reconnecting"), "", false)
        }
    }
    private fun sleepMs(ms: Long) { val end = System.currentTimeMillis() + ms; while (!stopping && System.currentTimeMillis() < end) Thread.sleep(100) }

    private fun shutdown(reason: String?) {
        if (stopping) return
        stopping = true
        MicState.stopReason = reason
        MicState.running = false; MicState.connected = false; MicState.level = 0f
        syncTap(); WakeTap.released = null; if (sharing) { sharing = false; try { unbindService(shareCon) } catch (_: Exception) {} }
        try { curRec?.stop() } catch (_: Exception) {} // v2.6: คืนไมค์ให้มือถือทันทีที่กดหยุด
        MicState.status = reason ?: L.t("ปิดไมโครโฟนอยู่", "Mic is off"); MicState.detail = ""
        try { link?.close() } catch (_: Exception) {}
        try { if (Build.VERSION.SDK_INT >= 24) (recCb as? AudioManager.AudioRecordingCallback)?.let { getSystemService(AudioManager::class.java)?.unregisterAudioRecordingCallback(it) } } catch (_: Exception) {}
        try { if (Build.VERSION.SDK_INT >= 31) (modeCb as? AudioManager.OnModeChangedListener)?.let { getSystemService(AudioManager::class.java)?.removeOnModeChangedListener(it) } } catch (_: Exception) {}
        MicState.paused = false; MicState.waiting = false; MicState.inCall = false; CallMicA11y.badge(false)
        try { wake?.release() } catch (_: Exception) {}
        try { wifiLock?.release() } catch (_: Exception) {}
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
        // v2.5: หยุดเองเพราะมีเหตุ → แจ้งเตือนธรรมดา 1 อัน ให้รู้ว่าหยุดแล้วเพราะอะไร (แตะ = เปิดแอป)
        if (reason != null) try {
            val nm = getSystemService(NotificationManager::class.java)
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CH) else @Suppress("DEPRECATION") Notification.Builder(this)
            nm.notify(2, b.setSmallIcon(R.drawable.ic_stat_mic).setColor(android.graphics.Color.rgb(15, 159, 110))
                .setContentTitle(L.t("PhoneMic หยุดใช้ไมโครโฟนแล้ว", "PhoneMic stopped the mic")).setContentText(reason)
                .setStyle(Notification.BigTextStyle().bigText(reason)).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(this, 3, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build())
        } catch (_: Exception) {}
        stopSelf()
        Updater.afterMicStop(applicationContext) // v2.8: มีรุ่นใหม่ค้างอยู่ → อัปเดตตอนนี้ (ไมค์ไม่ได้ใช้แล้ว)
    }

    override fun onDestroy() { if (!stopping) shutdown(null); super.onDestroy() }
}
