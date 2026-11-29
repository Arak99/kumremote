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
    @Volatile var status = "ไมค์ปิดอยู่"
    @Volatile var detail = ""
    @Volatile var level = 0f
    @Volatile var stopReason: String? = null
    /** แอปอื่นในมือถือกำลังใช้ไมค์ → พักส่งให้คอมชั่วคราว */
    @Volatile var paused = false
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
        /** เปลี่ยนตัวเลือกเสียงระหว่างใช้งาน → เปิดไมค์ใหม่ทันที */
        @Volatile var restartRecorder = false
        fun toggleMute(ctx: Context) { ctx.startService(Intent(ctx, MicService::class.java).setAction(ACT_MUTE)) }
    }

    private lateinit var store: Store
    @Volatile private var stopping = false
    @Volatile private var link: Link? = null
    @Volatile private var probeResult: Link? = null
    private var worker: Thread? = null
    private var recorder: Thread? = null
    private var wake: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    @Volatile private var otherAppMic = false
    @Volatile private var mySession = -1
    private var recCb: Any? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACT_STOP -> { shutdown(null); return START_NOT_STICKY }
            ACT_MUTE -> {
                MicState.muted = !MicState.muted
                try { link?.sendText(JSONObject().put("t", "mute").put("on", MicState.muted).toString()) } catch (_: Exception) {}
                notifyNow(); return START_NOT_STICKY
            }
        }
        if (MicState.running) { notifyNow(); return START_STICKY }
        store = Store(this)
        val pc = store.selectedPc()
        if (pc == null) { MicState.status = "ยังไม่มีคอม — เพิ่มคอมก่อน"; stopSelf(); return START_NOT_STICKY }
        MicState.running = true; MicState.connected = false; MicState.muted = false; MicState.stopReason = null; MicState.paused = false
        MicState.status = "กำลังหา ${pc.name}…"; MicState.detail = ""
        stopping = false
        startFg()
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
        val title = if (MicState.paused) "⏸️ พักไว้ — แอปอื่นในมือถือใช้ไมค์อยู่" else if (MicState.muted) "🔇 ไมค์ปิดเสียงอยู่" else if (MicState.connected) "🎤 ไมค์ส่งเสียงให้คอมอยู่" else "🎤 PhoneMic: กำลังต่อ…"
        return b.setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle(title).setContentText(MicState.status)
            .setOngoing(true).setContentIntent(pi(null, 0))
            .addAction(Notification.Action.Builder(null, if (MicState.muted) "เปิดเสียง" else "ปิดเสียงชั่วคราว", pi(ACT_MUTE, 1)).build())
            .addAction(Notification.Action.Builder(null, "หยุดไมค์", pi(ACT_STOP, 2)).build())
            .build()
    }
    private var lastNote = ""
    private fun notifyNow() {
        val key = "${MicState.paused}|${MicState.muted}|${MicState.connected}|${MicState.status}"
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
        otherAppMic = others || silenced
    }
    private fun setPaused(p: Boolean) {
        if (MicState.paused == p) return
        MicState.paused = p; if (p) MicState.level = 0f
        try { link?.sendText(JSONObject().put("t", "pause").put("on", p).toString()) } catch (_: Exception) {}
        notifyNow()
    }

    @SuppressLint("MissingPermission")
    private fun openRecorder(): Pair<AudioRecord, Int>? {
        val src = if (store.cleanVoice) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.MIC
        for (r in intArrayOf(48000, 44100)) {
            try {
                val min = AudioRecord.getMinBufferSize(r, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                if (min <= 0) continue
                val a = AudioRecord(src, r, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, r / 5 * 2))
                if (a.state == AudioRecord.STATE_INITIALIZED) return Pair(a, r) else a.release()
            } catch (_: Exception) {}
        }
        return null
    }

    private fun recordLoop() {
        try { watchOtherApps() } catch (_: Exception) {}
        val out48 = ShortArray(960); val relayBuf = ShortArray(960); var relayFill = 0
        val st = Proto.AdpcmState(); var seq = 0; var openFails = 0
        while (!stopping) {
            // ใช้ไมค์เฉพาะตอนต่อคอมติดแล้ว — ระหว่างรอต่อ/คอมรีสตาร์ท ไมค์ว่างให้แอปอื่นใช้ (v1.2)
            if (!MicState.connected) { MicState.level = 0f; Thread.sleep(150); continue }
            if (otherAppMic) { setPaused(true); Thread.sleep(200); continue }
            if (MicState.paused) { Thread.sleep(600); if (otherAppMic) continue; setPaused(false) }
            val opened = openRecorder()
            if (opened == null) {
                openFails++
                if (openFails >= 6) { shutdown("เปิดไมค์ของมือถือไม่ได้ (ไม่ได้ให้สิทธิ์ไมค์ หรือแอปอื่นยึดไว้)"); return }
                Thread.sleep(1000); continue
            }
            openFails = 0
            val (rec, rate) = opened
            MicService.restartRecorder = false
            val chunk = rate / 50 // 20ms
            val buf = ShortArray(chunk)
            try {
                mySession = rec.audioSessionId
                rec.startRecording()
                while (!stopping && !otherAppMic && !MicService.restartRecorder && MicState.connected) {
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
                    MicState.level = if (MicState.muted) 0f else maxOf(MicState.level * 0.8f, peak / 32768f)
                    val l = link
                    if (l == null || !l.alive || !MicState.connected || MicState.muted) { relayFill = 0; continue }
                    if (l.local) {
                        l.sendAudio(Proto.audioPacket(Proto.AUDIO_PCM48, seq++, Proto.pcmBytes(out48, 960)))
                    } else {
                        for (i in 0 until 480) relayBuf[relayFill + i] = ((out48[i * 2] + out48[i * 2 + 1]) / 2).toShort()
                        relayFill += 480
                        if (relayFill >= 960) { l.sendAudio(Proto.audioPacket(Proto.AUDIO_ADPCM24, seq++, Proto.adpcmEncode(relayBuf, 960, st))); relayFill = 0 }
                    }
                }
            } catch (e: Exception) {
                if (!stopping) Thread.sleep(300) // อ่านไม่ได้ (เช่น แอปอื่นแย่ง) → เปิดใหม่รอบหน้า
            } finally { try { rec.stop() } catch (_: Exception) {}; rec.release(); relayFill = 0 }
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
            if (!l.alive) { MicState.detail = "คอมยังไม่ได้เปิดโปรแกรม PhoneMic หรือคอมไม่มีเน็ต"; return null }
            l.sendText("{\"t\":\"hi\"}")
            val r = Handshake.run(l, store, pc, false)
            if (r.ok) { store.updateNet(pc.pc, r.name, null); l } else { l.close(); if (r.fatal) shutdown(r.msg); null }
        } catch (_: Exception) { null }
    }

    private fun viaText(v: String) = when (v) { "usb" -> "สาย USB"; "hotspot" -> "ฮอตสปอตมือถือ"; "net" -> "อินเทอร์เน็ต"; else -> "Wi-Fi" }

    private fun connectLoop() {
        var fails = 0
        while (!stopping) {
            val pc = store.selectedPc() ?: break
            setStatus(if (fails == 0) "กำลังต่อ ${pc.name}…" else "กำลังต่อ ${pc.name} ใหม่… (ครั้งที่ ${fails + 1})", MicState.detail, false)
            var l = tryLocal(pc, false)
            if (l == null && !stopping) l = tryRelay(pc)
            if (stopping) { l?.close(); break }
            if (l == null) {
                fails++
                setStatus("ยังต่อ ${pc.name} ไม่ได้ — ลองใหม่เองอยู่", if (MicState.detail.isBlank()) "เช็กว่าคอมเปิดโปรแกรม PhoneMic อยู่ และมีเน็ต หรืออยู่ Wi-Fi/สาย USB เดียวกัน" else MicState.detail, false)
                sleepMs(if (fails < 3) 1500 else 4000); continue
            }
            fails = 0
            link = l
            setStatus("🎤 ${pc.name} ได้ยินแล้ว", "ต่อทาง ${viaText(l.via)}", true)
            if (MicState.muted) l.sendText(JSONObject().put("t", "mute").put("on", true).toString())
            if (MicState.paused) l.sendText(JSONObject().put("t", "pause").put("on", true).toString())
            // อยู่ในสาย: ping ทุก 2 วิ, ถ้าใช้ทางเน็ตอยู่ คอยหาทางตรงทุก 10 วิ
            var lastPong = System.currentTimeMillis(); var lastPing = 0L; var lastProbe = System.currentTimeMillis()
            var probe: Thread? = null
            while (!stopping && l!!.alive) {
                val now = System.currentTimeMillis()
                if (now - lastPing > 2000) { l.sendText("{\"t\":\"ping\"}"); lastPing = now }
                val m = l.inbox.poll(250, java.util.concurrent.TimeUnit.MILLISECONDS)
                if (m == Link.CLOSED) break
                if (m != null) {
                    if (m.contains("\"pong\"") || m == "pong") lastPong = System.currentTimeMillis()
                    else try {
                        val j = JSONObject(m)
                        when (j.optString("t")) {
                            "taken" -> { shutdown("มือถือเครื่องอื่น (${j.optString("by")}) เป็นไมค์ของคอมนี้แทนแล้ว"); break }
                            "no" -> { shutdown(if (j.optString("why") == "removed") "คอมลบมือถือเครื่องนี้ออกแล้ว" else "คอมตัดการเชื่อมต่อ"); break }
                        }
                    } catch (_: Exception) {}
                }
                if (System.currentTimeMillis() - lastPong > 6000) break
                if (!l.local && probe == null && System.currentTimeMillis() - lastProbe > 10000) {
                    lastProbe = System.currentTimeMillis()
                    probe = Thread { probeResult = tryLocal(pc, true) }.apply { isDaemon = true; start() }
                }
                val pr = probe
                if (pr != null && !pr.isAlive) {
                    probe = null
                    val loc = probeResult; probeResult = null
                    if (loc != null) {
                        link = loc; val old = l; l = loc; old.close(); lastPong = System.currentTimeMillis()
                        setStatus("🎤 ${pc.name} ได้ยินแล้ว", "ต่อทาง ${viaText(loc.via)} (สลับจากอินเทอร์เน็ตเอง)", true)
                    }
                }
            }
            link = null; l?.close()
            if (!stopping) setStatus("สายหลุด — กำลังต่อใหม่เอง…", "", false)
        }
    }
    private fun sleepMs(ms: Long) { val end = System.currentTimeMillis() + ms; while (!stopping && System.currentTimeMillis() < end) Thread.sleep(100) }

    private fun shutdown(reason: String?) {
        if (stopping) return
        stopping = true
        MicState.stopReason = reason
        MicState.running = false; MicState.connected = false; MicState.level = 0f
        MicState.status = reason ?: "ไมค์ปิดอยู่"; MicState.detail = ""
        try { link?.close() } catch (_: Exception) {}
        try { if (Build.VERSION.SDK_INT >= 24) (recCb as? AudioManager.AudioRecordingCallback)?.let { getSystemService(AudioManager::class.java)?.unregisterAudioRecordingCallback(it) } } catch (_: Exception) {}
        MicState.paused = false
        try { wake?.release() } catch (_: Exception) {}
        try { wifiLock?.release() } catch (_: Exception) {}
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
        stopSelf()
    }

    override fun onDestroy() { if (!stopping) shutdown(null); super.onDestroy() }
}
