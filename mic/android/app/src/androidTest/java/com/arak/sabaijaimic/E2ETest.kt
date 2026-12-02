package com.arak.sabaijaimic

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

// ทดสอบแอปจริงในเครื่องจำลอง กับคอมจำลอง (mic/pc/test/FakePc.cs) ที่รันบนเครื่องเดียวกัน (10.0.2.2)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class E2ETest {
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val key = "kkkkkkkkkkkkkkkk0123456789abcdef"
    private var lastDetail = ""
    private fun log(s: String) = android.util.Log.i("SBJMIC_E2E", s)

    private fun waitConnected(sec: Int): Boolean {
        for (i in 0 until sec * 4) { if (MicState.connected) return true; Thread.sleep(250) }
        return false
    }
    private fun front() {
        ctx.startActivity(android.content.Intent(ctx, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        Thread.sleep(3000)
    }
    private fun runMic(sec: Int) {
        front()
        MicService.start(ctx)
        val ok = waitConnected(40)
        log("connected=$ok status=${MicState.status} detail=${MicState.detail} reason=${MicState.stopReason}")
        assertTrue("ต่อไม่ได้: ${MicState.status} / ${MicState.detail} / ${MicState.stopReason}", ok)
        Thread.sleep(sec * 1000L)
        assertTrue("หลุดระหว่างทดสอบ: ${MicState.status}", MicState.connected)
        lastDetail = MicState.detail; log("after ${sec}s detail=$lastDetail")
        MicService.stop(ctx); Thread.sleep(1500)
        assertTrue(!MicState.running)
    }

    @Test fun a_askPairingOverDirect() {
        var l: TcpLink? = null
        for (i in 0 until 30) { try { l = TcpLink(ctx, "10.0.2.2", Proto.TCP_PORT, 3000); break } catch (e: Exception) { log("wait net: ${e.message}"); Thread.sleep(2000) } }
        l!!
        val r = Handshake.run(l, Store(ctx), null, true); l.close()
        log("ask ok=${r.ok} msg=${r.msg}")
        assertTrue(r.ok); assertNotNull(r.welcome); assertEquals(key, r.welcome!!.key); assertEquals("FAKE-PC", r.welcome!!.name)
    }

    @Test fun b_directPath() {
        val s = Store(ctx); s.pcs = emptyList()
        s.upsert(PcInfo("e2e0e2e0e2e0e2e0", key, "FAKE-PC", listOf("10.0.2.2")))
        runMic(12)
    }

    @Test fun c_codeLookupAndRelayPath() {
        // รหัส 6 หลักที่คอมจำลองฝากไว้กับตัวกลางจริง (ส่งมาทาง argument)
        val code = InstrumentationRegistry.getArguments().getString("code") ?: ""
        log("code=$code")
        val s = Store(ctx); s.pcs = emptyList()
        if (code.length == 6) {
            val (p, err) = Net.lookupCode(code)
            log("lookup p=${p?.name} err=$err")
            assertNotNull("ค้นรหัสไม่เจอ: $err", p); assertEquals(key, p!!.key)
        }
        // ไม่ใส่ IP → ทางตรงไม่เจอ (เครื่องจำลองตะโกนหาไม่ถึง) → ต้องไปทางเน็ต
        s.upsert(PcInfo("e2e0e2e0e2e0e2e0", key, "FAKE-PC", emptyList()))
        MicService.testForceRelay = true
        try { runMic(15); assertEquals("ต่อทาง อินเทอร์เน็ต", MicState.detail.ifEmpty { lastDetail }) } finally { MicService.testForceRelay = false }
    }

    @Test fun d_wrongKeyStopsWithMessage() {
        val s = Store(ctx); s.pcs = emptyList()
        s.upsert(PcInfo("e2e0e2e0e2e0e2e0", "x".repeat(32), "FAKE-PC", listOf("10.0.2.2")))
        front()
        MicService.start(ctx)
        for (i in 0 until 40) { if (MicState.running) break; Thread.sleep(100) }
        for (i in 0 until 80) { if (!MicState.running) break; Thread.sleep(250) }
        log("wrongkey running=${MicState.running} reason=${MicState.stopReason}")
        assertTrue(!MicState.running); assertTrue(MicState.stopReason?.contains("เพิ่มคอมใหม่") == true)
    }

    @android.annotation.SuppressLint("MissingPermission")
    @Test fun e_otherAppTakesMicThenGivesBack() {
        val s = Store(ctx); s.pcs = emptyList(); s.cleanVoice = true // ค่าเริ่มต้นของแอป = ตัวที่เคยแย่งไมค์
        s.upsert(PcInfo("e2e0e2e0e2e0e2e0", key, "FAKE-PC", listOf("10.0.2.2")))
        front(); MicService.start(ctx)
        assertTrue("ต่อไม่ได้", waitConnected(40))
        Thread.sleep(2000)
        log("source=${MicState.source} privacySensitive=${MicState.privacySensitive}")
        assertTrue("ไมค์ของเราต้องไม่ใช่แบบ 'ส่วนตัว' (ที่ได้สิทธิ์ก่อนแอปอื่น)", !MicState.privacySensitive)
        // แอปอื่น (จำลองในเครื่องเดียวกัน) เริ่มใช้ไมค์
        val other = android.media.AudioRecord(android.media.MediaRecorder.AudioSource.MIC, 16000, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, 16000)
        other.startRecording()
        var paused = false
        for (i in 0 until 40) { if (MicState.paused) { paused = true; break }; Thread.sleep(100) }
        log("paused=$paused status=${MicState.status} why=${MicState.pauseWhy}")
        assertTrue("ไม่พักเมื่อแอปอื่นใช้ไมค์", paused)
        Thread.sleep(500)
        val buf = ShortArray(1600); val n = other.read(buf, 0, buf.size)
        val sil = other.activeRecordingConfiguration?.isClientSilenced
        log("other read=$n silenced=$sil")
        assertTrue(n > 0); assertTrue("แอปอื่นโดนตัดเป็นความเงียบ", sil != true)
        other.stop(); other.release()
        // ต้องไม่รีบแย่งคืน (แอปคุยเสียงมักหยุดฟังแป๊บเดียวแล้วฟังต่อ)
        Thread.sleep(2500)
        log("2.5s after other stopped paused=${MicState.paused}")
        assertTrue("กลับมาแย่งไมค์เร็วเกินไป", MicState.paused)
        var resumed = false
        for (i in 0 until 100) { if (!MicState.paused) { resumed = true; break }; Thread.sleep(100) }
        Thread.sleep(1500)
        log("resumed=$resumed connected=${MicState.connected} running=${MicState.running}")
        assertTrue("ไม่กลับมาส่งต่อเอง", resumed && MicState.connected && MicState.running)
        MicService.stop(ctx); Thread.sleep(1500)
    }

    // ---- แอปอื่นจริง (คนละแอป: com.arak.othermic) เปิดไมค์ทีหลัง แบบโหมดคุยเสียงของแอป Claude ----
    private fun shOut(cmd: String): String {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().readText()
    }
    private var runTag = ""
    /** บรรทัด log ของแอปอื่น เฉพาะรอบนี้ (ไม่ล้าง logcat — ชุดทดสอบเก็บ log ไว้ดูทีหลัง) */
    private fun otherLog() = shOut("logcat -d -s OTHERMIC:I").lines().filter { it.contains("[$runTag]") }.joinToString("\n")
    private fun otherApp(args: String, maxSec: Int, watch: (() -> Unit)? = null): String {
        runTag = "t" + System.currentTimeMillis()
        shOut("am start -W -n com.arak.othermic/.MainActivity --es tag $runTag $args")
        var out = ""
        for (i in 0 until maxSec * 5) {
            watch?.invoke()
            out = otherLog()
            if (out.contains("DONE")) break
            Thread.sleep(200)
        }
        log("othermic: " + out.lines().filter { it.contains("OTHERMIC") }.joinToString(" | ") { it.substringAfter("OTHERMIC") })
        return out
    }
    private fun checkOther(out: String, rounds: Int) {
        assertTrue("แอปอื่นไม่ได้ทำงาน (ไม่ได้ติดตั้ง?)", out.contains("DONE"))
        assertTrue("แอปอื่นเปิดไมค์ไม่ได้: $out", !out.contains("FAIL"))
        val res = Regex("R(\\d) RESULT ticks=(\\d+) silenced=(\\d+) errors=(\\d+)").findAll(out).toList()
        assertEquals("จำนวนรอบที่แอปอื่นอัด", rounds, res.size)
        for (m in res) {
            val (r, t, si, er) = m.destructured
            assertTrue("รอบ $r แอปอื่นอัดไม่ได้จริง", t.toInt() > 5)
            assertEquals("รอบ $r แอปอื่นโดนตัดเป็นความเงียบ (= บั๊กแย่งไมค์)", 0, si.toInt())
            assertEquals("รอบ $r แอปอื่นอ่านไมค์ error", 0, er.toInt())
        }
    }
    private fun startMicForOtherAppTest() {
        val s = Store(ctx); s.pcs = emptyList(); s.cleanVoice = true
        s.upsert(PcInfo("e2e0e2e0e2e0e2e0", key, "FAKE-PC", listOf("10.0.2.2")))
        front(); MicService.start(ctx)
        assertTrue("ต่อไม่ได้", waitConnected(40))
        Thread.sleep(2500)
        assertTrue("ก่อนทดสอบ ไมค์ต้องส่งอยู่", MicState.connected && !MicState.paused && MicState.source >= 0)
    }
    private fun waitResume(sec: Int): Boolean {
        for (i in 0 until sec * 10) { if (!MicState.paused && MicState.connected) return true; Thread.sleep(100) }
        return false
    }

    @Test fun g4_muteAndStopGiveMicBack() {
        // v2.6: ปิดเสียง/หยุด = ปล่อยไมค์คืนให้มือถือทันที แอปอื่นต้องได้เสียงจริง และสายกับคอมต้องไม่หลุด
        startMicForOtherAppTest()
        MicService.toggleMute(ctx)
        var released = false
        for (i in 0 until 20) { if (MicState.source == -1) { released = true; break }; Thread.sleep(50) }
        log("g4 muted released=$released connected=${MicState.connected}")
        assertTrue("ปิดเสียงแล้วยังจับไมค์ไว้", released)
        var sawPause = false
        checkOther(otherApp("--ei src 7 --ei sec 3", 20) { if (MicState.paused) sawPause = true }, 1)
        assertTrue("สายหลุดระหว่างปิดเสียง", MicState.connected && MicState.running)
        MicService.toggleMute(ctx)
        var back = false
        for (i in 0 until 160) { if (MicState.source >= 0 && !MicState.muted) { back = true; break }; Thread.sleep(50) }
        log("g4 unmuted back=$back pausedDuringMute=$sawPause")
        assertTrue("เปิดเสียงแล้วไม่กลับมาใช้ไมค์", back)
        val t0 = System.currentTimeMillis(); MicService.stop(ctx)
        while (MicState.source != -1 && System.currentTimeMillis() - t0 < 2000) Thread.sleep(10)
        val ms = System.currentTimeMillis() - t0
        log("g4 stop released in ${ms}ms")
        assertTrue("กดหยุดแล้วยังไม่คืนไมค์ (${ms} ms)", MicState.source == -1 && ms < 500)
        Thread.sleep(1000)
    }

    @Test fun g1_otherAppVoiceChatGetsRealSound() {
        // แบบโหมดคุยเสียง: ตั้งโหมดคุยเสียง แล้วเปิดไมค์ VOICE_COMMUNICATION (7)
        startMicForOtherAppTest()
        var everPaused = false
        val out = otherApp("--ei src 7 --ei sec 5 --ez call true", 25) { if (MicState.paused) everPaused = true }
        checkOther(out, 1)
        assertTrue("PhoneMic ไม่ได้หลบให้แอปอื่น", everPaused)
        front()
        val back = waitResume(20); log("g1 resumed=$back")
        assertTrue("PhoneMic ไม่กลับมาส่งต่อเองหลังแอปอื่นเลิก", back)
        MicService.stop(ctx); Thread.sleep(1500)
    }

    @Test fun g2_otherAppStopsAndListensAgain() {
        // แบบผู้ช่วยเสียง: ฟัง 3 วิ → หยุด 2.5 วิ (ตอนตอบ) → ฟังอีก 3 วิ — ทั้งสองรอบต้องได้เสียงจริง และ PhoneMic ต้องไม่แย่งคืนระหว่างพัก
        startMicForOtherAppTest()
        var resumedInGap = false
        val out = otherApp("--ei src 6 --ei sec 3 --ei gap 2500", 30) {
            val l = otherLog()
            if (l.contains("GAP") && !l.contains("DONE") && !MicState.paused) resumedInGap = true
        }
        checkOther(out, 2)
        log("g2 resumedInGap=$resumedInGap")
        assertTrue("PhoneMic แย่งไมค์คืนระหว่างที่แอปอื่นหยุดฟังชั่วคราว", !resumedInGap)
        front()
        assertTrue("PhoneMic ไม่กลับมาส่งต่อเอง", waitResume(25))
        MicService.stop(ctx); Thread.sleep(1500)
    }

    @Test fun g3_otherAppPlainMic() {
        // แอปอัดเสียงธรรมดา (MIC) ก็ต้องได้เสียงจริงเหมือนกัน
        startMicForOtherAppTest()
        checkOther(otherApp("--ei src 1 --ei sec 4", 20), 1)
        front()
        assertTrue("PhoneMic ไม่กลับมาส่งต่อเอง", waitResume(25))
        MicService.stop(ctx); Thread.sleep(1500)
    }

    @Test fun e2_muteKeepsConnectionAndShowsFast() {
        // v2.1: กดปิด/เปิดเสียง ต้องไม่ทำให้สายหลุด (เดิมส่งเน็ตจากเธรดหน้าจอ → หลุดแล้วต่อใหม่) และสถานะเปลี่ยนเร็ว
        val s = Store(ctx); s.pcs = emptyList()
        s.upsert(PcInfo("e2e0e2e0e2e0e2e0", key, "FAKE-PC", listOf("10.0.2.2")))
        front(); MicService.start(ctx)
        assertTrue("ต่อไม่ได้", waitConnected(40)); Thread.sleep(1500)
        var drops = 0; var worst = 0L
        for (round in 0 until 4) {
            val want = !MicState.muted; val t0 = System.currentTimeMillis()
            MicService.toggleMute(ctx)
            while (MicState.muted != want && System.currentTimeMillis() - t0 < 3000) Thread.sleep(5)
            worst = maxOf(worst, System.currentTimeMillis() - t0)
            val end = System.currentTimeMillis() + 1500
            while (System.currentTimeMillis() < end) { if (!MicState.connected) { drops++; break }; Thread.sleep(20) }
        }
        log("mute drops=$drops worstMs=$worst")
        assertEquals("กดปิด/เปิดเสียงแล้วสายหลุด", 0, drops)
        assertTrue("สถานะปิดเสียงเปลี่ยนช้า ($worst ms)", worst < 500)
        MicService.stop(ctx); Thread.sleep(1500)
    }

    @Test fun f_noMicHeldWhileWaitingForPc() {
        // คอมปิด/รีสตาร์ท: ใส่คอมที่ไม่มีอยู่จริง → แอปต้องลองต่อเรื่อยๆ แต่ไม่จองไมค์
        val s = Store(ctx); s.pcs = emptyList()
        s.upsert(PcInfo("0f0f0f0f0f0f0f0f", "z".repeat(32), "OFF-PC", listOf("10.0.2.99")))
        front(); MicService.start(ctx)
        Thread.sleep(6000)
        val am = ctx.getSystemService(android.media.AudioManager::class.java)
        val cfgs = am.activeRecordingConfigurations
        log("waiting status=${MicState.status} running=${MicState.running} connected=${MicState.connected} recordings=${cfgs.size}")
        assertTrue(MicState.running && !MicState.connected)
        assertEquals("ระหว่างรอต่อคอม ต้องไม่จองไมค์", 0, cfgs.size)
        MicService.stop(ctx); Thread.sleep(1500)
    }

    @Test fun f2_givesUpWhenPcUnreachable() {
        // v2.5: คอมหลับ/ปิด → ไม่พยายามต่อไปตลอด หยุดเองพร้อมบอกเหตุผล (ทดสอบด้วยเวลาสั้น 8 วิ แทน 2 นาที)
        val s = Store(ctx); s.pcs = emptyList()
        s.upsert(PcInfo("0f0f0f0f0f0f0f0f", "z".repeat(32), "OFF-PC", listOf("10.0.2.99")))
        MicService.giveUpMs = 8000
        try {
            front(); MicService.start(ctx)
            for (i in 0 until 40) { if (MicState.running) break; Thread.sleep(100) } // รอไมค์เริ่มจริงก่อน (เดิมเช็กเร็วไป เจอสถานะของรอบก่อน)
            var sawCountdown = false; var sawCount = false
            for (i in 0 until 60) { val st = MicState.status; if (st.contains("หยุดเองใน")) sawCountdown = true; if (st.contains("ครั้งที่")) sawCount = true; if (sawCountdown || !MicState.running) break; Thread.sleep(250) }
            log("waiting status=${MicState.status} countdown=$sawCountdown")
            assertTrue("ระหว่างรอต้องบอกเวลาที่จะหยุดเอง: ${MicState.status}", sawCountdown)
            assertTrue("ห้ามโชว์จำนวนครั้ง", !sawCount)
            for (i in 0 until 120) { if (!MicState.running) break; Thread.sleep(250) }
            log("gave up running=${MicState.running} reason=${MicState.stopReason}")
            assertTrue("ไม่หยุดเองเมื่อต่อไม่ได้นาน", !MicState.running)
            assertTrue("ต้องบอกเหตุผล", MicState.stopReason?.contains("OFF-PC") == true)
            Thread.sleep(800); shot("phone_15_gave_up")
        } finally { MicService.giveUpMs = 120_000 }
    }

    // ภาพหน้าจอจริงของแอป (ไว้ตรวจหน้าตา) → /sdcard/Android/data/<pkg>/files/shots/
    private fun shot(name: String) {
        val ua = InstrumentationRegistry.getInstrumentation().uiAutomation
        Thread.sleep(1200)
        val b = ua.takeScreenshot() ?: return
        val dir = java.io.File(ctx.getExternalFilesDir(null), "shots"); dir.mkdirs()
        java.io.FileOutputStream(java.io.File(dir, "$name.png")).use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        log("shot $name")
    }
    private fun sh(cmd: String) { InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd).close(); Thread.sleep(800) }

    @Test fun z_screens() {
        val s = Store(ctx)
        s.pcs = emptyList(); MicState.stopReason = null
        front(); shot("phone_1_first_open")
        sh("input swipe 540 1700 540 200 300"); sh("input swipe 540 1700 540 200 300"); shot("phone_2_first_open_scrolled")
        sh("input swipe 540 500 540 1700 300")
        s.upsert(PcInfo("e2e0e2e0e2e0e2e0", key, "RUBY_PC", listOf("10.0.2.2")))
        front(); shot("phone_3_pc_added")
        MicService.start(ctx); waitConnected(40); Thread.sleep(2500); shot("phone_4_mic_on")
        MicService.toggleMute(ctx); Thread.sleep(800); shot("phone_5_muted"); MicService.toggleMute(ctx)
        @android.annotation.SuppressLint("MissingPermission")
        val other = android.media.AudioRecord(android.media.MediaRecorder.AudioSource.MIC, 16000, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, 16000)
        other.startRecording(); for (i in 0 until 30) { if (MicState.paused) break; Thread.sleep(100) }
        shot("phone_7_paused_other_app"); other.stop(); other.release()
        sh("cmd statusbar expand-notifications"); shot("phone_6_notification"); sh("cmd statusbar collapse")
        MicService.stop(ctx); Thread.sleep(1500)
        // v2.0: โหมดมืด + ภาษาอังกฤษ
        val home = { sh("input keyevent KEYCODE_HOME"); Thread.sleep(800) }
        home(); s.theme = "dark"; front(); shot("phone_8_dark_ready")
        MicService.start(ctx); waitConnected(40); Thread.sleep(2500); shot("phone_9_dark_mic_on")
        sh("input swipe 540 1700 540 200 300"); shot("phone_10_dark_settings"); sh("input swipe 540 500 540 1700 300")
        MicService.stop(ctx); Thread.sleep(1500)
        home(); s.lang = "en"; front(); shot("phone_11_dark_english")
        home(); s.theme = "light"; front(); MicService.start(ctx); waitConnected(40); Thread.sleep(2500); shot("phone_12_english_mic_on")
        MicService.stop(ctx); Thread.sleep(1500)
        sh("input swipe 540 1700 540 200 300"); sh("input swipe 540 1700 540 200 300"); shot("phone_13_english_help")
        // v2.2: เปลี่ยนภาษาแล้วต้องอยู่ที่เดิม ไม่เด้งขึ้นบนสุด
        val a = MainActivity.current!!
        val ins = InstrumentationRegistry.getInstrumentation()
        val y1 = a.scrollYForTest()
        assertTrue("ยังไม่ได้เลื่อนลงก่อนทดสอบ", y1 > 200)
        // v2.3: ทุกภาพที่ขึ้นจอระหว่างกดเปลี่ยนภาษา/หน้าตา ต้องอยู่ที่เดิม (ไม่กระพริบไปบนสุด)
        for ((what, act) in listOf<Pair<String, () -> Unit>>("ภาษา→ไทย" to { a.setLangForTest("th") }, "หน้าตา→มืด" to { a.setThemeForTest("dark") }, "ภาษา→อังกฤษ" to { a.setLangForTest("en") }, "หน้าตา→สว่าง" to { a.setThemeForTest("light") })) {
            a.drawLog.clear(); a.logDraws = true
            ins.runOnMainSync { act() }
            Thread.sleep(800); a.logDraws = false
            val frames = synchronized(a.drawLog) { a.drawLog.toList() }
            log("switch $what frames=${frames.size} scrolls=${frames.distinct()}")
            assertTrue("$what: ไม่มีภาพวาดใหม่", frames.isNotEmpty())
            assertTrue("$what: มีภาพที่เด้งไปที่อื่น/กระพริบ ${frames.distinct()} (ควรเป็น $y1)", frames.all { it == y1 })
        }
        ins.runOnMainSync { a.setLangForTest("th") }; Thread.sleep(800)
        shot("phone_14_after_lang_switch")
        s.theme = "auto"; s.lang = "th"
    }
}
