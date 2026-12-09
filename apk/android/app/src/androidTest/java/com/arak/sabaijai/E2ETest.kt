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

    @Test fun a2_extractorReal() {
        com.arak.sabaijai.yt.Yt.init(ctx)
        val l = try { com.arak.sabaijai.yt.Yt.search("คิดถึง bodyslam") } catch (e: Exception) { log("search error: $e"); emptyList() }
        log("extractor search → ${l.size} ${l.take(3)}")
        assertTrue("ค้นด้วยตัวดึงเพลงไม่เจอ", l.isNotEmpty())
        val r = try { com.arak.sabaijai.yt.Yt.resolve(l[0].id) } catch (e: Exception) { log("resolve error: " + android.util.Log.getStackTraceString(e).take(1500)); null }
        log("resolve → url=${r?.url?.take(120)} related=${r?.related?.size} botBlocked=${com.arak.sabaijai.yt.Yt.botBlocked}")
        org.junit.Assume.assumeFalse("YouTube บล็อกไอพีของเครื่องทดสอบ (ขอให้ยืนยันว่าไม่ใช่บอท)", r == null && com.arak.sabaijai.yt.Yt.botBlocked)
        assertNotNull("หาลิงก์เสียงไม่ได้", r)
        val code = try { (java.net.URL(r!!.url).openConnection() as java.net.HttpURLConnection).run { setRequestProperty("Range", "bytes=0-1000"); responseCode } } catch (e: Exception) { -1 }
        log("stream http → $code")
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

    private fun main(f: () -> Unit) = ins.runOnMainSync { f() }
    private fun <T> onMain(f: () -> T): T { var r: T? = null; ins.runOnMainSync { r = f() }; @Suppress("UNCHECKED_CAST") return r as T }
    private fun ourAppOnTop() = sh("dumpsys activity activities").lines().firstOrNull { it.contains("topResumedActivity") || it.contains("mResumedActivity") }?.contains("com.arak.sabaijai/") == true

    // v2.47: สบายใจเล่นเอง — เพลงจริงจาก YouTube, เสียงออกจริง, หน้าจอไม่เด้ง, ปิดจอแล้วยังเล่น
    @Test fun d_playInAppNoJump() {
        Store(ctx).topic = topic; Store(ctx).playWith = "app"
        val a = front()
        val s = say(a, "เปิดเพลงคิดถึง bodyslam", 60)
        val ok = waitFor(30, "in-app playing") { onMain { Music.playing() } }
        log("in-app: $s · title=${onMain { Music.title() }} · musicActive=${am.isMusicActive} · lastError=${PlayerService.lastError} · botBlocked=${com.arak.sabaijai.yt.Yt.botBlocked}")
        if (!ok && com.arak.sabaijai.yt.Yt.botBlocked) {
            // เครื่องทดสอบบน GitHub อยู่ในศูนย์ข้อมูล YouTube มักขอให้ยืนยันว่าไม่ใช่บอท → ทดสอบได้แค่ว่าเปลี่ยนไปเปิด YouTube Music ให้เองและบอกตรงๆ
            assertTrue("ต้องบอกเหตุผลบนจอ: $s", s.contains("ไม่ใช่บอท"))
            assertTrue("ต้องเปิด YouTube Music แทน: ${Player.lastLaunch}", Player.lastLaunch.startsWith("com.arak.fakemusic"))
            assertTrue("YouTube Music ต้องเล่นเอง", waitFor(12, "fallback playing") { am.isMusicActive })
            shot("app_03_fallback_ytm"); front(); shot("app_03b_fallback_message")
            org.junit.Assume.assumeTrue("YouTube บล็อกไอพีของเครื่องทดสอบ — เล่นในแอปทดสอบที่นี่ไม่ได้", false)
        }
        assertTrue("สบายใจต้องเล่นเพลงเองได้: $s", ok)
        assertTrue("ต้องมีเสียงออกจริง", waitFor(5, "audio") { am.isMusicActive })
        assertTrue("หน้าจอต้องอยู่ที่สบายใจ ไม่เด้ง", ourAppOnTop())
        assertTrue(s.contains("เปิดเพลงแล้ว"))
        Thread.sleep(4000); shot("app_03_playing_in_app")
        sh("cmd statusbar expand-notifications"); shot("app_04_media_notification"); sh("cmd statusbar collapse")
        // ปิดจอ 10 วิ แล้วเพลงต้องยังเล่น
        sh("input keyevent KEYCODE_SLEEP"); Thread.sleep(10000)
        val still = am.isMusicActive; val pos = onMain { Music.pos() }
        log("screen off: musicActive=$still pos=$pos")
        sh("input keyevent KEYCODE_WAKEUP"); Thread.sleep(1500); shot("app_05_lockscreen"); sh("wm dismiss-keyguard"); Thread.sleep(1000)
        assertTrue("ปิดจอแล้วเพลงต้องเล่นต่อ", still)
    }

    @Test fun e_controlInApp() {
        org.junit.Assume.assumeFalse("YouTube บล็อกไอพีของเครื่องทดสอบ", com.arak.sabaijai.yt.Yt.botBlocked)
        val a = front()
        assertTrue(waitFor(10, "still playing") { onMain { Music.playing() } })
        say(a, "หยุดเพลงหน่อยครับ"); assertTrue("หยุดแล้วต้องเงียบ", waitFor(5, "paused") { !onMain { Music.playing() } })
        shot("app_06_paused")
        say(a, "เล่นต่อ"); assertTrue("เล่นต่อแล้วต้องมีเสียง", waitFor(10, "resumed") { onMain { Music.playing() } })
        val t1 = onMain { Music.title() }; val i1 = onMain { Music.ctl!!.currentMediaItemIndex }
        log("queue before next: count=${onMain { Music.ctl!!.mediaItemCount }} index=$i1 title=$t1")
        say(a, "เพลงต่อไป")
        assertTrue("ต่อไป ต้องเปลี่ยนเพลง", waitFor(30, "next") { onMain { Music.ctl!!.currentMediaItemIndex } > i1 && onMain { Music.playing() } })
        val t2 = onMain { Music.title() }; log("next → $t2"); assertTrue(t2 != t1)
        say(a, "ก่อนหน้า"); assertTrue("ก่อนหน้า ต้องกลับเพลงแรก", waitFor(20, "prev") { onMain { Music.title() } == t1 })
        Thread.sleep(6000); val p0 = onMain { Music.pos() }
        say(a, "เริ่มเพลงใหม่"); Thread.sleep(1500); val p1 = onMain { Music.pos() }
        log("restart $p0 → $p1"); assertTrue(p1 < p0)
        Thread.sleep(2000); shot("app_07_playing_progress")
        val w = say(a, "เพลงนี้ชื่ออะไร"); assertTrue(w.contains(t1.take(5)))
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 5, 0)
        val v0 = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        say(a, "ดังขึ้น"); val v1 = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        say(a, "เบาลง"); say(a, "เบาลง"); val v2 = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        log("volume $v0 → $v1 → $v2"); assertTrue(v1 > v0); assertTrue(v2 < v1)
        main { Music.ctl?.pause() }
    }

    // ทางเดิม: เปิดใน YouTube Music (ใช้ตัวปลอม)
    @Test fun e2_youtubeMusicPath() {
        Store(ctx).playWith = "ytm"
        val a = front()
        val s = say(a, "เปิดเพลงคิดถึง bodyslam")
        assertTrue("ต้องเปิด YouTube Music ด้วยลิงก์เพลง: ${Player.lastLaunch}", Player.lastLaunch.startsWith("com.arak.fakemusic https://music.youtube.com/watch?v="))
        assertTrue("เพลงต้องเล่นเองโดยไม่แตะ", waitFor(12, "playing") { am.isMusicActive })
        assertTrue(s.contains("เปิดเพลงแล้ว"))
        front()
        say(a, "หยุด"); assertTrue(waitFor(5, "paused") { !am.isMusicActive })
        say(a, "เล่นต่อ"); assertTrue(waitFor(5, "resumed") { am.isMusicActive })
        val n0 = Regex("KEY next").findAll(fakeLog()).count()
        say(a, "ต่อไป"); assertTrue(waitFor(5, "next") { Regex("KEY next").findAll(fakeLog()).count() > n0 })
        say(a, "หยุด")
        Store(ctx).playWith = "app"
    }

    // v2.48: ไมค์ต้องไม่ตัดเร็ว — ตัวฟังปลอมปิดเองทุก 2 วิ 3 ครั้ง แล้วค่อยได้ยิน "เบาลง" (รวม ~7 วิ) แอปต้องฟังต่อเองจนได้คำสั่ง
    @Test fun e3_micWaitsUpTo10s() {
        Store(ctx).nowWhere = "phone"
        val a = front()
        a.recService = android.content.ComponentName("com.arak.fakemusic", "com.arak.fakemusic.FakeRecognizer")
        a.fakeScript = "T,T,T,R:เบาลง"
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 8, 0)
        val v0 = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        a.listenForTest()
        Thread.sleep(4500); val mid = a.statusForTest(); log("mic after 4.5s: $mid"); shot("app_16_listening_waiting")
        assertTrue("ผ่านไป 4.5 วิ (ตัวฟังปิดไปแล้ว 2 ครั้ง) ต้องยังฟังอยู่: $mid", mid.contains("กำลังฟัง"))
        assertTrue("ต้องได้คำสั่งหลัง ~7 วิ", waitFor(12, "heard") { a.statusForTest().contains("เบาลง") && !a.busyForTest })
        Thread.sleep(1200); log("mic result: ${a.statusForTest()} vol $v0 → ${am.getStreamVolume(AudioManager.STREAM_MUSIC)}")
        assertTrue("เบาลงต้องลดเสียงจริง", am.getStreamVolume(AudioManager.STREAM_MUSIC) < v0)
        // แตะไมค์แล้วแตะซ้ำ = หยุดทันที ไม่ฟังต่อ
        a.fakeScript = "T,T,T,T,T"
        a.listenForTest(); Thread.sleep(800)
        ins.runOnMainSync { a.stopForTest() }; Thread.sleep(3000)
        val st = a.statusForTest(); log("after stop: $st"); assertTrue("แตะหยุดแล้วต้องไม่ฟังต่อ: $st", !st.contains("กำลังฟัง"))
        a.recService = null
    }

    // v2.48: พูดยังไม่จบ ("สบายใจ…" เงียบคิด 2 วิ แล้วพูดต่อ "เบาลง") → ต้องฟังต่อแล้วรวมเป็นคำสั่งเดียว
    @Test fun e4_micKeepsListeningWhenUnfinished() {
        Store(ctx).nowWhere = "phone"
        val a = front()
        a.recService = android.content.ComponentName("com.arak.fakemusic", "com.arak.fakemusic.FakeRecognizer")
        a.fakeScript = "R:สบายใจ,T,R:เบาลง"
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 8, 0)
        val v0 = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        a.listenForTest()
        Thread.sleep(2600); val mid = a.statusForTest(); log("unfinished mid: $mid"); shot("app_17_listening_more")
        assertTrue("ได้ยินแค่ชื่อ ต้องฟังต่อ: $mid", mid.contains("ฟังต่อ") || mid.contains("กำลังฟัง"))
        assertTrue("ต้องรวมเป็นคำสั่ง 'สบายใจ เบาลง'", waitFor(12, "joined") { a.statusForTest().contains("เบาลง") && !a.busyForTest })
        Thread.sleep(1200); log("unfinished result: ${a.statusForTest()}")
        assertTrue("เบาลงต้องลดเสียงจริง", am.getStreamVolume(AudioManager.STREAM_MUSIC) < v0)
        a.recService = null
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
        val s = say(a, "สบายใจเปิดเพลงให้ฟังหน่อย", 60)
        log("free → $s · ${onMain { Music.title() }}")
        if (com.arak.sabaijai.yt.Yt.botBlocked) assertTrue("ผู้ช่วยต้องเลือกเพลง (แล้วเปิดใน YouTube Music แทน): $s", s.contains("YouTube Music"))
        else assertTrue("ผู้ช่วยต้องเลือกเพลงแล้วเปิดเอง: $s", s.contains("เปิดเพลงแล้ว") && waitFor(10, "free playing") { onMain { Music.playing() } })
        main { Music.ctl?.pause() }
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
        s.topic = topic; s.nowTitle = "คิดถึง ≠ bodyslam「Official MV」"; s.nowWhere = "phone"; s.nowApp = MainActivity.APP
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
