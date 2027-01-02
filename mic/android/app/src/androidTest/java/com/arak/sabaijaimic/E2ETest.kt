package com.arak.sabaijaimic

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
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
    /** v2.9: ตัวคุมทดสอบปกติจะปิดบริการช่วยเหลือพิเศษอื่นทั้งหมด → ขอแบบไม่ปิด (ทดสอบโหมดส่งเสียงตอนคุยสายได้) */
    private fun ua() = InstrumentationRegistry.getInstrumentation().getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)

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
        try { runMic(15); assertEquals("เชื่อมต่อผ่าน อินเทอร์เน็ต", MicState.detail.ifEmpty { lastDetail }) } finally { MicService.testForceRelay = false }
    }

    @Test fun d_wrongKeyStopsWithMessage() {
        val s = Store(ctx); s.pcs = emptyList()
        s.upsert(PcInfo("e2e0e2e0e2e0e2e0", "x".repeat(32), "FAKE-PC", listOf("10.0.2.2")))
        front()
        MicService.start(ctx)
        for (i in 0 until 40) { if (MicState.running) break; Thread.sleep(100) }
        for (i in 0 until 80) { if (!MicState.running) break; Thread.sleep(250) }
        log("wrongkey running=${MicState.running} reason=${MicState.stopReason}")
        assertTrue(!MicState.running); assertTrue(MicState.stopReason?.contains("เพิ่มคอมพิวเตอร์อีกครั้ง") == true)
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
        val pfd = ua().executeShellCommand(cmd)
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

    private fun recCount() = ctx.getSystemService(android.media.AudioManager::class.java).activeRecordingConfigurations.size
    private fun waitFor(sec: Int, cond: () -> Boolean): Boolean { for (i in 0 until sec * 4) { if (cond()) return true; Thread.sleep(250) }; return cond() }

    @Test fun f2_waitsForPcThenReconnectsByItself() {
        // v2.7 (Arak เจอ 9/12): คอมรีสตาร์ท/บูตค้างหลายนาที → มือถือต้องรอเอง และต่อเองเมื่อคอมกลับมา ไม่ต้องแตะ
        // เวลาย่อ: ลองถี่ 4 วิ → รอ (เช็กทุก 3 วิ)
        val s = Store(ctx); s.pcs = emptyList()
        s.upsert(PcInfo("e2e0e2e0e2e0e2e0", key, "FAKE-PC", listOf("10.0.2.2")))
        MicService.fastMs = 4000; MicService.waitPollMs = 3000; MicService.testPcOff = true
        try {
            front(); MicService.start(ctx)
            assertTrue("ไม่เข้าโหมดรอคอม: ${MicState.status}", waitFor(20) { MicState.waiting })
            var sawCount = false; var maxRec = 0
            for (i in 0 until 20) { if (MicState.status.contains("ครั้งที่")) sawCount = true; maxRec = maxOf(maxRec, recCount()); Thread.sleep(500) }
            log("waiting status=${MicState.status} detail=${MicState.detail} running=${MicState.running} rec=$maxRec")
            assertTrue("ระหว่างรอต้องยังทำงาน ไม่หยุดเอง", MicState.running && !MicState.connected)
            assertTrue("ต้องบอกว่ารอคอม: ${MicState.status}", MicState.status.contains("FAKE-PC") && MicState.status.contains("รอ"))
            assertTrue("ห้ามโชว์จำนวนครั้ง", !sawCount)
            assertEquals("ระหว่างรอคอม ต้องไม่จองไมค์", 0, maxRec)
            shot("phone_15_waiting_for_pc")
            // คอมกลับมา
            val back = System.currentTimeMillis(); MicService.testPcOff = false
            assertTrue("คอมกลับมาแล้วไม่ต่อเอง: ${MicState.status}", waitConnected(20))
            log("reconnected after ${System.currentTimeMillis() - back} ms")
            assertTrue("ต่อแล้วต้องออกจากโหมดรอ", !MicState.waiting)
            assertTrue("ต่อแล้วต้องเปิดไมค์ส่งเสียง", waitFor(5) { MicState.source != -1 })
            // ใช้อยู่แล้วคอมหายไปอีกรอบ (เช่น รีสตาร์ทกลางคัน) → ปล่อยไมค์ → รอ → ต่อเอง
            MicService.testPcOff = true
            assertTrue("คอมหายแล้วไม่รู้ตัว", waitFor(15) { !MicState.connected })
            assertTrue("ต้องปล่อยไมค์ทันทีที่สายหลุด", waitFor(3) { recCount() == 0 })
            assertTrue("รอบสองไม่เข้าโหมดรอ", waitFor(20) { MicState.waiting })
            MicService.testPcOff = false
            assertTrue("รอบสองไม่ต่อเอง", waitConnected(20))
            MicService.stop(ctx); Thread.sleep(1500)
            assertTrue(!MicState.running && !MicState.waiting)
        } finally { MicService.testPcOff = false; MicService.fastMs = 120_000; MicService.waitPollMs = 15_000; MicService.stop(ctx); Thread.sleep(800) }
    }

    /** v2.19: สั่งคอมจำลองให้ตอบช้า (จำลอง Wi-Fi ร้านช้า) — ต่อแยกสายสั้นๆ ไม่ยุ่งกับสายไมค์ */
    private fun pcSlow(ms: Int) {
        val l = TcpLink(ctx, "10.0.2.2", Proto.TCP_PORT, 3000)
        l.sendText("{\"t\":\"testslow\",\"ms\":\"$ms\"}"); Thread.sleep(500); l.close()
    }

    @Test fun g1_slowWifiStaysConnectedWithLiteAudio() {
        // v2.19 (Arak 2/1/2027): Wi-Fi ร้านช้า คอมตอบช้า 7 วิ → v2.18 ตัดสายแล้วต่อใหม่ทุก 7–13 วิ
        // ต้อง: ไม่หลุดเลย + เปลี่ยนเป็นเสียงแบบเบาเอง + บอกในแอป · Wi-Fi กลับมาดี → กลับเป็นเสียงเต็มเอง
        val s = Store(ctx); s.pcs = emptyList()
        s.upsert(PcInfo("e2e0e2e0e2e0e2e0", key, "FAKE-PC", listOf("10.0.2.2")))
        MicService.goodBackMs = 8000
        try {
            front(); MicService.start(ctx)
            assertTrue("ต่อไม่ได้", waitConnected(40)); Thread.sleep(3000)
            assertTrue("Wi-Fi ปกติต้องส่งเสียงเต็ม", !MicService.lite)
            pcSlow(7000)
            assertTrue("คอมตอบช้าแล้วไม่เปลี่ยนเป็นเสียงแบบเบา", waitFor(15) { MicService.lite })
            log("lite detail=${MicState.detail}")
            assertTrue("ต้องบอกในแอปว่าสัญญาณช้า: ${MicState.detail}", MicState.detail.contains("ลดอัตราข้อมูลเสียง"))
            shot("phone_20_slow_wifi_lite")
            var drops = 0; var was = true
            for (i in 0 until 120) { val c = MicState.connected; if (was && !c) drops++; was = c; Thread.sleep(250) }
            log("slow 30s drops=$drops connected=${MicState.connected}")
            assertEquals("คอมตอบช้าแล้วสายหลุด", 0, drops)
            pcSlow(0)
            assertTrue("Wi-Fi ดีขึ้นแล้วไม่กลับเป็นเสียงเต็ม", waitFor(30) { !MicService.lite })
            assertTrue("กลับเป็นเสียงเต็มแล้วต้องยังต่ออยู่", MicState.connected)
            log("back to full detail=${MicState.detail}")
        } finally { try { pcSlow(0) } catch (_: Exception) {}; MicService.goodBackMs = 60_000; MicService.stop(ctx); Thread.sleep(1500) }
    }

    @Test fun f3_stopsAfterWaitingTooLong() {
        // รอนานเกินกำหนด (จริง 1 ชม. — ทดสอบ 6 วิ) → หยุดเองพร้อมบอกเหตุผล + แตะลองใหม่ได้
        val s = Store(ctx); s.pcs = emptyList()
        s.upsert(PcInfo("e2e0e2e0e2e0e2e0", key, "FAKE-PC", listOf("10.0.2.2")))
        MicService.fastMs = 2000; MicService.waitPollMs = 2000; MicService.waitMaxMs = 6000; MicService.testPcOff = true
        try {
            front(); MicService.start(ctx)
            assertTrue(waitFor(10) { MicState.running })
            assertTrue("ไม่หยุดเองเมื่อรอนานเกิน", waitFor(30) { !MicState.running })
            log("gave up reason=${MicState.stopReason}")
            assertTrue("ต้องบอกเหตุผล", MicState.stopReason?.contains("FAKE-PC") == true)
            Thread.sleep(800); shot("phone_16_stopped_waiting")
        } finally { MicService.testPcOff = false; MicService.fastMs = 120_000; MicService.waitPollMs = 15_000; MicService.waitMaxMs = 60 * 60_000L }
    }

    @Test fun f4_pcGoneSixMinutesRealTiming() {
        // เวลาจริงทุกอย่าง (ลองถี่ 2 นาที + เช็กทุก 15 วิ): คอมหายไป 6 นาทีแล้วกลับมา → ต่อเองภายใน ~20 วิ ไม่จองไมค์ตลอดที่รอ
        val s = Store(ctx); s.pcs = emptyList()
        s.upsert(PcInfo("e2e0e2e0e2e0e2e0", key, "FAKE-PC", listOf("10.0.2.2")))
        try {
            front(); MicService.start(ctx)
            assertTrue("ต่อครั้งแรกไม่ได้", waitConnected(40))
            val off = System.currentTimeMillis(); MicService.testPcOff = true
            var maxRec = 0; var sawWaitAt = -1L
            while (System.currentTimeMillis() - off < 6 * 60_000L) {
                if (MicState.waiting) maxRec = maxOf(maxRec, recCount())
                if (sawWaitAt < 0 && MicState.waiting) sawWaitAt = System.currentTimeMillis() - off
                assertTrue("หยุดเองระหว่างรอ: ${MicState.stopReason}", MicState.running)
                Thread.sleep(5000)
            }
            log("6min off: waitingFrom=${sawWaitAt}ms maxRec=$maxRec status=${MicState.status}")
            assertTrue("ไม่เข้าโหมดรอหลัง 2 นาที", sawWaitAt in 100_000L..140_000L)
            assertEquals("ระหว่างคอมหาย ต้องไม่จองไมค์", 0, maxRec)
            val back = System.currentTimeMillis(); MicService.testPcOff = false
            assertTrue("คอมกลับมาแล้วไม่ต่อเอง", waitConnected(30))
            val ms = System.currentTimeMillis() - back
            log("6min off: reconnected after $ms ms")
            assertTrue("ต่อกลับช้าไป ($ms ms)", ms < 22_000)
            assertTrue("ต่อแล้วต้องเปิดไมค์", waitFor(5) { MicState.source != -1 })
        } finally { MicService.testPcOff = false; MicService.stop(ctx); Thread.sleep(1500) }
    }

    private fun shellOut(cmd: String): String {
        val pfd = ua().executeShellCommand(cmd)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().readText()
    }
    private fun mode() = ctx.getSystemService(android.media.AudioManager::class.java).mode
    private fun silenced() = ctx.getSystemService(android.media.AudioManager::class.java).activeRecordingConfigurations.any { it.isClientSilenced }

    @Test fun h1_keepsSendingDuringPhoneCall() {
        // v2.9 (Arak: คุยสายเปิดลำโพง แล้วอยากกดอัดเสียงในคอม): เปิดโหมด "ส่งเสียงตอนคุยโทรศัพท์" + สวิตช์ช่วยเหลือพิเศษ
        // → ระหว่างสาย PhoneMic ต้องส่งต่อ ไม่หลบ และ Android ต้องไม่ตัดเสียงเรา (ไม่ใช่ความเงียบ)
        val s = Store(ctx); s.pcs = emptyList(); s.upsert(PcInfo("e2e0e2e0e2e0e2e0", key, "FAKE-PC", listOf("10.0.2.2")))
        val svc = "${ctx.packageName}/${CallMicA11y::class.java.name}"
        try {
            // ก) ยังไม่เปิดสวิตช์ → ทำแบบเดิม (หลบให้สาย)
            front(); MicService.start(ctx); assertTrue("ต่อไม่ได้", waitConnected(40))
            for (i in 0 until 20) { if (MicState.source != -1) break; Thread.sleep(250) }
            shellOut("am start -a android.intent.action.CALL -d tel:5551234")
            for (i in 0 until 40) { if (mode() != android.media.AudioManager.MODE_NORMAL) break; Thread.sleep(250) }
            Thread.sleep(5000)
            log("call no-a11y: mode=${mode()} paused=${MicState.paused} inCall=${MicState.inCall} src=${MicState.source} why=${MicState.pauseWhy}")
            assertTrue("ไม่มีสวิตช์ ต้องหลบให้สายเหมือนเดิม", MicState.paused && !MicState.inCall)
            shellOut("input keyevent KEYCODE_ENDCALL"); for (i in 0 until 40) { if (mode() == android.media.AudioManager.MODE_NORMAL) break; Thread.sleep(250) }
            MicService.stop(ctx); Thread.sleep(2000)
            // ข) เปิดสวิตช์แล้ว → ระหว่างสายส่งต่อ ได้เสียงจริง
            shellOut("settings put secure enabled_accessibility_services $svc"); shellOut("settings put secure accessibility_enabled 1")
            for (i in 0 until 40) { if (CallMicA11y.running) break; Thread.sleep(250) }
            log("a11y running=${CallMicA11y.running} on=${CallMic.on(ctx)}")
            assertTrue("เปิดสวิตช์แล้วแอปไม่รู้", CallMic.on(ctx))
            front(); MicService.start(ctx); assertTrue("ต่อไม่ได้ (2)", waitConnected(40))
            for (i in 0 until 20) { if (MicState.source != -1) break; Thread.sleep(250) }
            shellOut("am start -a android.intent.action.CALL -d tel:5551234")
            for (i in 0 until 40) { if (mode() != android.media.AudioManager.MODE_NORMAL) break; Thread.sleep(250) }
            Thread.sleep(6000)
            val sil = silenced(); val cfgs = ctx.getSystemService(android.media.AudioManager::class.java).activeRecordingConfigurations.size
            log("call a11y: mode=${mode()} connected=${MicState.connected} paused=${MicState.paused} inCall=${MicState.inCall} src=${MicState.source} recs=$cfgs silenced=$sil why=${MicState.pauseWhy}")
            shot("phone_19_call_screen_badge"); front(); shot("phone_20_app_during_call")
            assertTrue("ระหว่างสายต้องยังต่อคอม", MicState.connected)
            assertTrue("ต้องรู้ว่าอยู่ในสาย", MicState.inCall)
            // เครื่องจำลอง (Android 12 แท้) ตัดเสียงแอประหว่างสายเสมอ แม้มีสวิตช์ช่วยเหลือพิเศษ — Samsung อาจต่างกัน
            // → ยอมรับได้ 2 แบบ: ส่งได้จริง (ไม่โดนตัด, ไมค์ดิบ) หรือ พักพร้อมบอกตรงๆ ว่า Android ไม่ยอม + จำผลไว้ในตั้งค่า
            val works = !MicState.paused && cfgs > 0 && !sil && MicState.source == android.media.MediaRecorder.AudioSource.MIC
            val honest = MicState.paused && MicState.pauseWhy.contains("Android") && Store(ctx).callWorks == -1
            log("call result: works=$works honestBlocked=$honest callWorks=${Store(ctx).callWorks}")
            assertTrue("ระหว่างสายต้องส่งได้ หรือบอกตรงๆ ว่า Android ไม่ยอม: paused=${MicState.paused} why=${MicState.pauseWhy}", works || honest)
            // วางสาย → กลับเป็นไมค์แบบตัดเสียงรบกวนตามเดิม
            shellOut("input keyevent KEYCODE_ENDCALL"); for (i in 0 until 40) { if (mode() == android.media.AudioManager.MODE_NORMAL) break; Thread.sleep(250) }
            for (i in 0 until 80) { if (MicState.source == android.media.MediaRecorder.AudioSource.VOICE_COMMUNICATION && !MicState.inCall) break; Thread.sleep(250) } // พักอยู่จะรอ 4–15 วิ ก่อนกลับมา
            log("after call: inCall=${MicState.inCall} src=${MicState.source} paused=${MicState.paused}")
            assertTrue("วางสายแล้วยังค้างโหมดสาย", !MicState.inCall)
            assertEquals("วางสายแล้วต้องกลับเป็นไมค์ตัดเสียงรบกวน", android.media.MediaRecorder.AudioSource.VOICE_COMMUNICATION, MicState.source)
            // v2.10: ปิดจากแอป/ปุ่มแผงด่วน ต้องปิดสวิตช์ช่วยเหลือพิเศษจริง (แอปการเงินจะเปิดได้)
            CallMic.turnOff(ctx)
            for (i in 0 until 40) { if (!CallMic.on(ctx)) break; Thread.sleep(250) }
            log("turnOff: on=${CallMic.on(ctx)} setting=${shellOut("settings get secure enabled_accessibility_services").trim()}")
            assertTrue("ปิดสวิตช์จากแอปไม่ได้", !CallMic.on(ctx))
        } finally {
            // ปุ่มวางสายตอนไม่มีสาย = ปิดจอ → กดเฉพาะตอนยังอยู่ในสาย แล้วปลุกจอกลับให้ทดสอบถัดไป
            if (mode() != android.media.AudioManager.MODE_NORMAL) shellOut("input keyevent KEYCODE_ENDCALL")
            shellOut("input keyevent KEYCODE_WAKEUP"); shellOut("wm dismiss-keyguard")
            shellOut("settings put secure enabled_accessibility_services ''"); s.inCall = false
            MicService.stop(ctx); Thread.sleep(1500)
        }
    }

    @Test fun y_longTextsNotCut() {
        // v2.12 (Arak: ประโยคขาดเป็น "…" อ่านไม่รู้เรื่อง) — ข้อความยาวบนการ์ดต้องย่อตัวหนังสือให้อ่านได้ครบ
        front(); Thread.sleep(1500)
        val st = "ยังต่อ RUBY_PC-SHOP-COMPUTER ไม่ได้ — ลองใหม่เองอยู่"
        val det = "เช็กว่าคอมเปิดโปรแกรม PhoneMic อยู่ และมีเน็ต หรืออยู่ Wi-Fi/สาย USB เดียวกัน · กลับมาเมื่อไหร่ต่อเองทันที"
        var r = ""
        InstrumentationRegistry.getInstrumentation().runOnMainSync { r = MainActivity.current!!.cutTextsForTest(st, det) }
        Thread.sleep(500)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { r = MainActivity.current!!.cutTextsForTest(st, det) }
        log("long texts: $r")
        val previous = MicState.stopReason
        MicState.stopReason = det
        try { shot("phone_21_long_texts") } finally { MicState.stopReason = previous }
        assertTrue("ข้อความโดนตัด: $r", r.contains("updCut=0") && r.contains("statusCut=0") && r.contains("detailCut=0") && r.contains("detailShown=${det.length}/"))
    }

    // ภาพหน้าจอจริงของแอป (ไว้ตรวจหน้าตา) → /sdcard/Android/data/<pkg>/files/shots/
    private fun shot(name: String) {
        val ua = ua()
        Thread.sleep(1200)
        val b = requireNotNull(ua.takeScreenshot())
        val dir = java.io.File(ctx.getExternalFilesDir(null), "shots"); dir.mkdirs()
        java.io.FileOutputStream(java.io.File(dir, "$name.png")).use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        log("shot $name")
    }
    private fun sh(cmd: String) { ua().executeShellCommand(cmd).close(); Thread.sleep(800) }

    private fun ui(block: MainActivity.() -> Unit) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { MainActivity.current!!.block() }
        Thread.sleep(400)
    }

    private fun views(root: View): Sequence<View> = sequence {
        if (root.visibility != View.VISIBLE) return@sequence
        yield(root)
        if (root is ViewGroup) for (i in 0 until root.childCount) yieldAll(views(root.getChildAt(i)))
    }

    private fun tap(vararg names: String, expand: Boolean = false) = ui {
        val label = views(popupForTest() ?: window.decorView).firstOrNull {
            it.contentDescription?.toString() in names || (it as? TextView)?.text?.toString() in names
        } ?: error("Missing ${names.toList()}")
        val button = generateSequence(label) { it.parent as? View }.first { it.isClickable }
        if (!expand || !button.isSelected) assertTrue(button.isEnabled && button.performClick())
    }

    private fun openSettings() {
        tap("เสียงและการโทร", "Audio and calls", expand = true)
        tap("ความช่วยเหลือ", "Help", expand = true)
    }

    private fun inspectSettings(scale: String) = ui {
        val all = views(window.decorView).toList()
        val density = resources.displayMetrics.density
        val card = all.single { it.tag == "micCard" }
        assertEquals((192 * density).toInt(), card.height)
        val buttons = all.filterIsInstance<MicButton>()
        assertEquals(2, buttons.size)
        assertTrue(buttons.all { it.height == (72 * density).toInt() })
        assertEquals((116 * density).toInt(), buttons.last().width)
        val labels = all.filterIsInstance<TextView>().filter { it.tag == "setting" || it.tag == "description" }
        assertEquals(if (android.os.Build.VERSION.SDK_INT >= 33 || MainActivity.tileForTest) 15 else 13, labels.size)
        for (v in labels) {
            val l = requireNotNull(v.layout)
            assertTrue("$scale: ${v.text}", l.lineCount == 1 && l.getEllipsisCount(0) == 0 &&
                l.getLineEnd(0) == v.length() && l.getLineWidth(0) <= v.width - v.paddingLeft - v.paddingRight + 1)
        }
        val switches = all.filterIsInstance<ToggleView>()
        assertEquals(3, switches.size)
        fun centre(v: View) = IntArray(2).also { v.getLocationOnScreen(it) }[1] + v.height / 2f
        for (switch in switches) {
            val title = (switch.parent as ViewGroup).getChildAt(0) as TextView
            assertTrue("$scale: ${title.text}", kotlin.math.abs(centre(title) - centre(switch)) <= resources.displayMetrics.density)
        }
    }

    @Test fun y_popups() {
        val s = Store(ctx)
        val old = s.pcs
        val selected = s.selected
        val lang = s.lang
        val theme = s.theme
        front()
        try {
            s.pcs = listOf(PcInfo("one", key, "RUBY-PC", emptyList()), PcInfo("two", key, "DESK", emptyList()))
            s.selected = "one"
            for (mode in listOf("light", "dark")) for (code in listOf("th", "en")) {
                ui { setThemeForTest(mode); setLangForTest(code) }
                fun capture(name: String) {
                    ui { assertTrue(popupForTest()?.isShown == true) }
                    shot("phone_${mode}_${code}_$name")
                }
                tap("+ เพิ่ม", "+ Add"); capture("add")
                tap("ป้อนรหัส 6 หลัก", "Enter the 6-digit code"); capture("code")
                tap("ยกเลิก", "Cancel")
                tap("ตัวเลือกของ RUBY-PC", "Options for RUBY-PC"); capture("selected")
                sh("input keyevent KEYCODE_BACK")
                tap("ตัวเลือกของ DESK", "Options for DESK"); capture("menu")
                tap("ลบ DESK ออกจากรายชื่อ", "Remove DESK"); capture("remove")
                tap("ยกเลิก", "Cancel")
                ui { pairingSheet("DESK") }; capture("pair")
                ui { callGuide() }; capture("calls")
                ui { say(L.t("ไม่พบคอมพิวเตอร์", "Computer not found.")) }; capture("notice")
                ui { setLangForTest(if (code == "th") "en" else "th"); assertTrue(popupForTest() == null) }
            }
        } finally {
            s.pcs = old; s.selected = selected
            ui { setLangForTest(lang); setThemeForTest(theme) }
        }
    }

    @Test fun z_screens() {
        val s = Store(ctx)
        s.pcs = emptyList(); MicState.stopReason = null
        MainActivity.tileForTest = true
        front(); ui { rebuildForTest() }; shot("phone_1_first_open")
        sh("input swipe 540 1700 540 200 300"); sh("input swipe 540 1700 540 200 300"); shot("phone_2_first_open_scrolled")
        sh("input swipe 540 500 540 1700 300")
        s.upsert(PcInfo("e2e0e2e0e2e0e2e0", key, "RUBY_PC", listOf("10.0.2.2")))
        front(); shot("phone_3_pc_added")
        tap("เริ่มส่งเสียง", "Start"); assertTrue(waitConnected(40)); Thread.sleep(2500); shot("phone_4_mic_on")
        tap("ปิดเสียง", "Mute"); assertTrue(MicState.muted); shot("phone_5_muted"); tap("เปิดเสียง", "Unmute")
        @android.annotation.SuppressLint("MissingPermission")
        val other = android.media.AudioRecord(android.media.MediaRecorder.AudioSource.MIC, 16000, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, 16000)
        other.startRecording(); for (i in 0 until 30) { if (MicState.paused) break; Thread.sleep(100) }
        shot("phone_7_paused_other_app"); other.stop(); other.release()
        sh("cmd statusbar expand-notifications"); shot("phone_6_notification"); sh("cmd statusbar collapse")
        MicService.stop(ctx); Thread.sleep(1500)
        MicState.stopReason = L.t("เชื่อมต่อกับคอมพิวเตอร์ไม่ได้", "Unable to connect to the computer.")
        try { shot("phone_error") } finally { MicState.stopReason = null }
        // v2.0: โหมดมืด + ภาษาอังกฤษ
        val home = { sh("input keyevent KEYCODE_HOME"); Thread.sleep(800) }
        home(); s.theme = "dark"; front(); shot("phone_8_dark_ready")
        MicService.start(ctx); waitConnected(40); Thread.sleep(2500); shot("phone_9_dark_mic_on")
        sh("input swipe 540 1700 540 200 300"); shot("phone_10_dark_settings"); sh("input swipe 540 500 540 1700 300")
        MicService.stop(ctx); Thread.sleep(1500)
        home(); s.lang = "en"; front(); shot("phone_11_dark_english")
        home(); s.theme = "light"; front(); MicService.start(ctx); waitConnected(40); Thread.sleep(2500); shot("phone_12_english_mic_on")
        MicService.stop(ctx); Thread.sleep(1500)
        openSettings()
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
        // v2.21: กดเปลี่ยนภาษาแล้วทุกแถวและทุกปุ่มต้องอยู่ที่เดิม ขนาดเท่าเดิม ทั้งตัวหนังสือปกติและขยาย
        fun sameSpot(name: String) {
            val now = MainActivity.current!!
            openSettings()
            assertEquals(name.toFloat(), now.resources.configuration.fontScale, .01f)
            inspectSettings(name)
            fun boxes(): List<String> {
                var result = emptyList<String>()
                ins.runOnMainSync { result = now.boxesForTest() }
                return result
            }
            val before = boxes()
            ins.runOnMainSync { now.setLangForTest("en") }; Thread.sleep(900); val en = boxes(); inspectSettings(name); shot("phone_22_pick_en_$name")
            ins.runOnMainSync { now.setLangForTest("th") }; Thread.sleep(900); val th = boxes(); shot("phone_22_pick_th_$name")
            val moved = before.zip(en).filter { it.first != it.second }
            log("lang keeps place $name n=${before.size} moved=$moved")
            assertTrue("$name: มีน้อยเกินไป ${before.size}", before.size > 30)
            assertEquals("$name: จำนวนชิ้นไม่เท่าเดิม", before.size, en.size)
            assertTrue("$name: เปลี่ยนภาษาแล้วขยับ $moved", moved.isEmpty())
            assertEquals("$name: กลับมาไทยแล้วไม่เท่าเดิม", before, th)
        }
        try {
            sameSpot("1.0")
            for (k in listOf("1.3", "2.0")) {
                sh("settings put system font_scale $k"); home(); front()
                openSettings()
                sh("input swipe 540 1700 540 200 300"); sh("input swipe 540 1700 540 900 300"); Thread.sleep(600)
                sameSpot(k)
            }
        } finally {
            sh("settings put system font_scale 1.0"); home(); front()
            s.theme = "auto"; s.lang = "th"
        }
    }
}
