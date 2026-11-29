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
        val s = Store(ctx); s.pcs = emptyList()
        s.upsert(PcInfo("e2e0e2e0e2e0e2e0", key, "FAKE-PC", listOf("10.0.2.2")))
        front(); MicService.start(ctx)
        assertTrue("ต่อไม่ได้", waitConnected(40))
        Thread.sleep(2000)
        // แอปอื่น (จำลอง) เริ่มใช้ไมค์
        val other = android.media.AudioRecord(android.media.MediaRecorder.AudioSource.MIC, 16000, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, 16000)
        other.startRecording()
        var paused = false
        for (i in 0 until 40) { if (MicState.paused) { paused = true; break }; Thread.sleep(100) }
        log("paused=$paused status=${MicState.status}")
        assertTrue("ไม่พักเมื่อแอปอื่นใช้ไมค์", paused)
        // แอปอื่นได้เสียงจริง (ไม่โดนตัดเป็นเงียบ) — อ่านได้ไม่ error
        val buf = ShortArray(1600); val n = other.read(buf, 0, buf.size)
        log("other read=$n")
        assertTrue(n > 0)
        other.stop(); other.release()
        var resumed = false
        for (i in 0 until 60) { if (!MicState.paused) { resumed = true; break }; Thread.sleep(100) }
        Thread.sleep(1500)
        log("resumed=$resumed connected=${MicState.connected} running=${MicState.running}")
        assertTrue("ไม่กลับมาส่งต่อเอง", resumed && MicState.connected && MicState.running)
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
        sh("cmd statusbar expand-notifications"); shot("phone_6_notification"); sh("cmd statusbar collapse")
        MicService.stop(ctx); Thread.sleep(1500)
    }
}
