package com.arak.sabaijai

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

// ทดสอบแอปจริงในเครื่องจำลอง: YouTube จริง, ผู้ช่วย Gemini จริง (ตัวกลางสบายใจ v0.5), YouTube Music ปลอม (โมดูล fakemusic),
// คอมร้านปลอม (apk/android/fake_pc.mjs บนเครื่องทดสอบ ตอบ 🎵 ทางตัวกลางจริง)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class E2ETest {
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = ins.targetContext
    private val topic: String get() = InstrumentationRegistry.getArguments().getString("topic") ?: ""
    private val deadTopic: String get() = InstrumentationRegistry.getArguments().getString("dead") ?: ""
    private fun log(s: String) = android.util.Log.i("SBJ_E2E", s)
    private val am get() = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    init { Player.ytm = "com.arak.fakemusic" }   // เครื่องจำลองมี YouTube Music ตัวจริงติดมา (เล่นไม่ได้ถ้าไม่ล็อกอิน) → ใช้ตัวปลอมแทน

    private fun sh(cmd: String): String {
        val pfd = ins.uiAutomation.executeShellCommand(cmd)
        val txt = android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().readText()
        return txt
    }
    private fun front(): MainActivity {
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        Thread.sleep(2500)
        return MainActivity.current!!
    }
    private fun waitFor(sec: Int, what: String, cond: () -> Boolean): Boolean {
        for (i in 0 until sec * 5) { if (cond()) return true; Thread.sleep(200) }
        log("TIMEOUT $what"); return false
    }
    /** สั่งแล้วรอจนทำเสร็จ → ข้อความบนการ์ด */
    private fun say(a: MainActivity, text: String, sec: Int = 30): String {
        a.runForTest(text); Thread.sleep(400)
        waitFor(sec, "busy $text") { !a.busyForTest }
        Thread.sleep(900)
        val s = a.statusForTest(); log("SAY [$text] → $s"); return s
    }
    private fun fakeLog() = sh("logcat -d -s FAKEMUSIC")
    private fun shot(name: String) {
        Thread.sleep(1000)
        val b = ins.uiAutomation.takeScreenshot() ?: return
        val dir = java.io.File(ctx.getExternalFilesDir(null), "shots"); dir.mkdirs()
        java.io.FileOutputStream(java.io.File(dir, "$name.png")).use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        log("shot $name")
    }

    @Test fun a_youtubeSearchReal() {
        val r = Net.search("คิดถึง bodyslam"); log("search → $r")
        assertNotNull("ค้น YouTube ไม่เจอ", r); assertEquals(11, r!!.first.length); assertTrue(r.second.isNotEmpty())
    }

    @Test fun b_geminiReal() {
        assertTrue("ไม่มี topic ทดสอบ", topic.isNotEmpty())
        val p = Net.ask(topic, "ขอเพลงเศร้าๆ ของบอดี้สแลมหน่อย", false); log("ai play → $p")
        assertEquals("play", p.what); assertTrue(p.q.isNotEmpty())
        val q = Net.ask(topic, "เปิดเพลงชิลๆ ที่คอมร้านให้หน่อย", false); log("ai pc → $q")
        assertEquals("play", q.what); assertEquals("pc", q.where)
        val ans = Net.ask(topic, "หนึ่งบวกหนึ่งเท่ากับเท่าไหร่", false); log("ai answer → $ans")
        assertEquals("answer", ans.what); assertTrue(ans.say.isNotEmpty())
        var bad: String? = null
        try { Net.ask("nobody_" + System.currentTimeMillis(), "สวัสดี", false) } catch (e: Exception) { bad = e.message }
        log("ai unknown topic → $bad"); assertTrue("topic ปลอมต้องใช้ไม่ได้", bad != null)
    }

    @Test fun c_linkFromWebApp() {
        Store(ctx).topic = ""
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("sabaijai://link?t=$topic")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        Thread.sleep(2500)
        assertEquals(topic, Store(ctx).topic)
        assertTrue(MainActivity.current!!.statusForTest().contains("เชื่อมกับคอมร้านแล้ว"))
        shot("app_02_linked")
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("sabaijai://link?t=bad")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        Thread.sleep(2000)
        assertEquals("ลิงก์เสียต้องไม่ทับของเดิม", topic, Store(ctx).topic)
    }

    @Test fun d_playOnPhoneStartsByItself() {
        Store(ctx).topic = topic
        sh("logcat -c")
        val a = front()
        val s = say(a, "เปิดเพลงคิดถึง bodyslam")
        log("lastLaunch=${Player.lastLaunch}")
        assertTrue("ต้องเปิด YouTube Music ด้วยลิงก์เพลง: ${Player.lastLaunch}", Player.lastLaunch.startsWith("com.arak.fakemusic https://music.youtube.com/watch?v="))
        val ok = waitFor(12, "playing") { am.isMusicActive }
        log("fake log: " + fakeLog().takeLast(600)); log("top: " + sh("dumpsys activity activities").lines().filter { it.contains("topResumedActivity") || it.contains("ResumedActivity") }.take(3))
        assertTrue("เพลงต้องเล่นเองโดยไม่แตะ", ok)
        assertTrue(fakeLog().contains("OPEN https://music.youtube.com/watch?v="))
        assertTrue(s.contains("เปิดเพลงแล้ว"))
        shot("app_03_fake_ytmusic_playing")
        sh("cmd statusbar expand-notifications"); shot("app_04_notification"); sh("cmd statusbar collapse")
        front(); shot("app_05_playing_phone")
    }

    @Test fun e_controlPhoneMusic() {
        val a = front()
        assertTrue(waitFor(5, "still playing") { am.isMusicActive })
        say(a, "หยุดเพลงหน่อยครับ"); assertTrue("หยุดแล้วต้องเงียบ", waitFor(5, "paused") { !am.isMusicActive })
        shot("app_06_paused")
        say(a, "เล่นต่อ"); assertTrue("เล่นต่อแล้วต้องมีเสียง", waitFor(5, "resumed") { am.isMusicActive })
        val n0 = Regex("KEY next").findAll(fakeLog()).count(); val p0 = Regex("KEY prev").findAll(fakeLog()).count()
        say(a, "เพลงต่อไป"); assertTrue(waitFor(5, "next") { Regex("KEY next").findAll(fakeLog()).count() > n0 })
        say(a, "ก่อนหน้า"); assertTrue(waitFor(5, "prev") { Regex("KEY prev").findAll(fakeLog()).count() > p0 })
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 5, 0)
        val v0 = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        say(a, "ดังขึ้น"); val v1 = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        say(a, "เบาลง"); say(a, "เบาลง"); val v2 = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        log("volume $v0 → $v1 → $v2"); assertTrue(v1 > v0); assertTrue(v2 < v1)
    }

    @Test fun f_playAndControlOnPc() {
        val a = front()
        val s = say(a, "เปิดเพลงคิดถึงที่คอม", 60)
        assertTrue("คอมปลอมต้องตอบ: $s", s.contains("คอมร้านทำแล้ว"))
        assertEquals("pc", Store(ctx).nowWhere)
        shot("app_07_pc_done")
        val n = say(a, "ต่อไป", 40)   // ไม่บอกที่ = ที่เดิม (คอม)
        assertTrue("ต่อไป ต้องไปที่คอม: $n", n.contains("คอมร้านทำแล้ว"))
        val p = say(a, "ก่อนหน้าที่คอม"); assertTrue(p.contains("ย้อนเพลงไม่ได้"))
    }

    @Test fun g_assistantFreeSpeech() {
        val a = front()
        Store(ctx).nowWhere = "phone"
        val before = Player.lastLaunch
        val s = say(a, "สบายใจเปิดเพลงให้ฟังหน่อย", 45)
        log("free → $s · ${Player.lastLaunch}")
        assertTrue("ผู้ช่วยต้องเลือกเพลงแล้วเปิดเอง: $s", Player.lastLaunch != before && Player.lastLaunch.contains("music.youtube.com"))
        front()
        val ans = say(a, "หนึ่งบวกหนึ่งเท่ากับเท่าไหร่", 30)
        assertTrue(ans.contains("สบายใจตอบ")); shot("app_08_answer")
    }

    @Test fun h_pcNotAnswering() {
        Store(ctx).topic = deadTopic
        val a = front()
        Store(ctx).nowWhere = "pc"
        val s = say(a, "ต่อไปที่คอม", 40)
        assertTrue(s.contains("คอมร้านไม่ตอบ")); shot("app_09_pc_no_answer")
        Store(ctx).topic = topic
    }

    @Test fun z_screens() {
        val s = Store(ctx)
        val home = { sh("input keyevent KEYCODE_HOME"); Thread.sleep(800) }
        // ครั้งแรกที่เปิด (ยังไม่เชื่อม ไม่มีเพลง)
        home(); s.topic = ""; s.nowTitle = ""; s.nowWhere = ""; val a0 = front(); ins.runOnMainSync { a0.setLangForTest("th") }; Thread.sleep(600); shot("app_01_first_open")
        s.topic = topic; s.nowTitle = "คิดถึง ≠ bodyslam「Official MV」"; s.nowWhere = "phone"; s.nowApp = "YouTube Music"
        home(); s.theme = "dark"; front(); shot("app_10_dark")
        sh("input swipe 540 1700 540 300 300"); shot("app_11_dark_settings"); sh("input swipe 540 400 540 1700 300")
        home(); s.lang = "en"; front(); shot("app_12_dark_english")
        home(); s.theme = "light"; val a = front(); shot("app_13_english")
        sh("input swipe 540 1700 540 300 300"); sh("input swipe 540 1700 540 300 300"); shot("app_14_english_bottom")
        // เปลี่ยนภาษา/หน้าตาแล้วต้องอยู่ที่เดิม และทุกภาพที่ขึ้นจอระหว่างนั้นต้องไม่เด้ง (ไม่กระพริบ)
        val y1 = a.scrollYForTest(); assertTrue("ยังไม่ได้เลื่อนลง", y1 > 100)
        for ((what, act) in listOf<Pair<String, () -> Unit>>("ภาษา→ไทย" to { a.setLangForTest("th") }, "หน้าตา→มืด" to { a.setThemeForTest("dark") }, "ภาษา→อังกฤษ" to { a.setLangForTest("en") }, "หน้าตา→สว่าง" to { a.setThemeForTest("light") })) {
            a.drawLog.clear(); a.logDraws = true
            ins.runOnMainSync { act() }
            Thread.sleep(800); a.logDraws = false
            val frames = synchronized(a.drawLog) { a.drawLog.toList() }
            log("switch $what frames=${frames.size} scrolls=${frames.distinct()}")
            assertTrue("$what: ไม่มีภาพวาดใหม่", frames.isNotEmpty())
            assertTrue("$what: มีภาพที่เด้ง/กระพริบ ${frames.distinct()} (ควรเป็น $y1)", frames.all { it == y1 })
        }
        ins.runOnMainSync { a.setLangForTest("th") }; Thread.sleep(700); shot("app_15_thai_bottom_after_switch")
        s.theme = "auto"; s.lang = "th"
    }
}
