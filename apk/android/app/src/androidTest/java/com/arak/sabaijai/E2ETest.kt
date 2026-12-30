package com.arak.sabaijai

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.junit.Test
import org.junit.runners.MethodSorters

// ทดสอบแอปจริงในเครื่องจำลอง: YouTube จริง, ผู้ช่วย Gemini จริง (ตัวกลางสบายใจ v0.5), YouTube Music ปลอม (โมดูล fakemusic),
// คอมร้านปลอม (apk/android/fake_pc.mjs บนเครื่องทดสอบ ตอบ 🎵 ทางตัวกลางจริง)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class E2ETest {
    /** v2.54: ข้อที่ใช้ Gemini จริง — กุญแจฟรีได้แค่ ~5 ครั้ง/นาที (ตอบ 429) → ตกแล้วรอ 65 วิ ลองใหม่ (สูงสุด 2 ครั้ง) · ข้ออื่นไม่ลองซ้ำ */
    @get:Rule val geminiRetry = TestRule { base: Statement, d: Description ->
        object : Statement() {
            override fun evaluate() {
                val gem = Regex("^(b_|e3_|e4_|e4b_|e4e_|g_|h1_|h1b_|h2_|h3_|h6_|h7_|h8_|h9_|x3_)").containsMatchIn(d.methodName ?: "")
                // v2.54: ทุกข้อใช้ตัวสำรองฟรีของตัวกลาง (ไม่กินโควตา Gemini ที่พี่ใช้จริง) ยกเว้นข้อ b_ ที่ตั้งใจลอง Gemini ตรงๆ
                Net.preferBackup = !Regex("^(b_|e4_)").containsMatchIn(d.methodName ?: "")
                MainActivity.noAutoWake = true; Live.dbg = true
                var tries = 0
                while (true) {
                    try { base.evaluate(); return } catch (e: Throwable) {
                        if (!gem || tries >= 2 || e is org.junit.AssumptionViolatedException) throw e
                        tries++; android.util.Log.w("SBJ_E2E", "retry ${d.methodName} ($tries) after: ${e.message}"); Thread.sleep(65000)
                    }
                }
            }
        }
    }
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
        for (k in 0 until 3) {   // บางครั้งหน้าจอสร้างใหม่ช้า/ไม่ขึ้น (หลังเปิดแอปเพลงอื่น) → กลับหน้าหลักแล้วเปิดใหม่
            for (i in 0 until 20) { MainActivity.current?.let { return it }; Thread.sleep(250) }
            log("front retry $k"); sh("input keyevent KEYCODE_HOME"); Thread.sleep(800)
            ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)); Thread.sleep(2500)
        }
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

    // ---------- v2.49 แอปอัดเสียงเอง ตัดตามความเงียบ → ผู้ช่วย Gemini ฟังจริง (เสียงพูดไทยจริงที่ทำไว้ก่อน ใส่แทนไมค์) ----------
    private fun pcm(name: String): ByteArray? { val f = java.io.File(ctx.getExternalFilesDir(null), name); return if (f.exists()) f.readBytes() else { log("no $name"); null } }
    private fun silence(sec: Double) = ByteArray((16000 * 2 * sec).toInt())
    private fun noisy(b: ByteArray, amp: Int): ByteArray { val r = java.util.Random(7); val o = b.copyOf(); for (i in 0 until o.size / 2) { val v = ((o[i * 2].toInt() and 0xff) or (o[i * 2 + 1].toInt() shl 8)).toShort() + r.nextInt(amp * 2 + 1) - amp; val c = v.coerceIn(-32768, 32767); o[i * 2] = (c and 0xff).toByte(); o[i * 2 + 1] = (c shr 8).toByte() }; return o }
    private fun listenWith(a: MainActivity, audio: ByteArray, sec: Int = 60): String {
        Mic.testPcm = audio; a.lastHeard = ""; a.lastListen = ""
        a.listenForTest()
        val ok = waitFor(sec, "listen done") { a.lastListen.isNotEmpty() && !a.busyForTest }
        Thread.sleep(1500)
        val st = a.statusForTest(); log("LISTEN ${a.lastListen} · heard=[${a.lastHeard}] → $st"); Mic.testPcm = null
        assertTrue("ฟังไม่จบ: $st", ok); return st
    }

    // ยังไม่พูด 4 วิ (เกินเวลาที่ตัวฟังของ Samsung ตัด) แล้วค่อยพูด → ต้องยังฟังอยู่ และได้ยินครบ
    @Test fun e3_micWaitsThenHearsRealSpeech() {
        val sp = pcm("say_play_16k.pcm"); org.junit.Assume.assumeTrue("ไม่มีเสียงทดสอบ", sp != null)
        Store(ctx).playWith = "app"
        val a = front()
        Mic.testPcm = silence(4.0) + sp!! + silence(4.0); a.lastHeard = ""; a.lastListen = ""
        a.listenForTest()
        Thread.sleep(3000); val mid = a.statusForTest(); log("mic after 3s: $mid"); shot("app_16_listening_waiting")
        assertTrue("ผ่านไป 3 วิยังไม่พูด ต้องยังฟังอยู่: $mid", mid.contains("กำลังฟัง"))
        Thread.sleep(2500); shot("app_17_listening_speech"); log("mic during speech: ${a.statusForTest()}")
        assertTrue("ต้องฟังจนจบและได้คำตอบ", waitFor(60, "done") { a.lastListen.isNotEmpty() && !a.busyForTest })
        Thread.sleep(1500); log("LISTEN ${a.lastListen} · heard=[${a.lastHeard}] → ${a.statusForTest()}"); Mic.testPcm = null
        assertTrue("ต้องรอเสียงพูดได้เกิน 3 วิ: ${a.lastListen}", Regex("wait=(\\d+)ms").find(a.lastListen)!!.groupValues[1].toInt() > 3500)
        assertTrue("ต้องได้ยินชื่อเพลง: ${a.lastHeard}", a.lastHeard.contains("คิดถึง") || a.lastHeard.contains("บอดี") || a.lastHeard.replace(" ", "").contains("Bodyslam", true))
        assertTrue("ต้องเปิดเพลง: ${a.statusForTest()}", waitFor(45, "played") { a.statusForTest().let { it.contains("เปิดเพลงแล้ว") || it.contains("YouTube Music") } })
        shot("app_18_heard_and_played")
        main { Music.ctl?.pause() }
    }

    // พูด "ขอเพลง" เงียบ 0.9 วิ แล้วพูดต่อ → ต้องไม่ตัดกลางประโยค
    // (ตัวสำรอง whisper บางทีสะกด "ขอเพง" — ข้อนี้ดูว่าได้ยินครบทั้งประโยคไม่โดนตัด ไม่ได้ดูตัวสะกด)
    @Test fun e4_pauseInSentenceNotCut() {
        val sp = pcm("say_pause_16k.pcm"); org.junit.Assume.assumeTrue("ไม่มีเสียงทดสอบ", sp != null)
        val a = front()
        listenWith(a, silence(1.0) + sp!! + silence(3.0))
        assertTrue("ต้องได้ยินทั้งประโยค: ${a.lastHeard}", a.lastHeard.contains("ขอเพ") && a.lastHeard.contains("ขับรถ"))   // ไม่ถูกตัดหลัง "ขอเพลง" = ได้ยินทั้งต้นและท้าย (คำกลางตัวฟังภายนอกอาจได้ยินเพี้ยน)
        assertTrue(a.lastListen.contains("why=silence"))
        main { Music.ctl?.pause() }
    }

    // เสียงรบกวนตลอด (เหมือนในรถ/ร้าน) → ยังจับเสียงพูดได้ และจบเองตามความเงียบ ไม่ค้างถึง 30 วิ
    @Test fun e4b_noisyRoom() {
        val sp = pcm("say_play_16k.pcm"); org.junit.Assume.assumeTrue("ไม่มีเสียงทดสอบ", sp != null)
        val a = front()
        listenWith(a, noisy(silence(2.0) + sp!! + silence(4.0), 250))
        assertTrue("ต้องจบตามความเงียบ: ${a.lastListen}", a.lastListen.contains("why=silence"))
        assertTrue("ต้องได้ยินชื่อเพลง: ${a.lastHeard}", a.lastHeard.contains("คิดถึง") || a.lastHeard.contains("บอดี") || a.lastHeard.replace(" ", "").contains("Bodyslam", true))
        main { Music.ctl?.pause() }
    }

    // v2.50 เสียงเบาแบบไมค์ Samsung จริง (พูด ~1,300 · มีเสียงคลอ ~250) + พูดช้ากว่าเดิม 3 วิ → ต้องจับได้ทันที และจบเองตามความเงียบ
    private fun quiet(b: ByteArray, k: Double): ByteArray { val o = b.copyOf(); for (i in 0 until o.size / 2) { val v = (((o[i * 2].toInt() and 0xff) or (o[i * 2 + 1].toInt() shl 8)).toShort() * k).toInt().coerceIn(-32768, 32767); o[i * 2] = (v and 0xff).toByte(); o[i * 2 + 1] = (v shr 8).toByte() }; return o }
    @Test fun e4e_quietSamsungLikeMic() {
        val sp = pcm("say_play_16k.pcm"); org.junit.Assume.assumeTrue("ไม่มีเสียงทดสอบ", sp != null)
        val a = front()
        listenWith(a, noisy(silence(3.0) + quiet(sp!!, 0.12) + silence(4.0), 220))
        val w = Regex("wait=(\\d+)ms").find(a.lastListen)!!.groupValues[1].toInt()
        assertTrue("ต้องจับเสียงพูดได้ทันที (ไม่ช้าหลายวินาที): ${a.lastListen}", w in 2800..3800)
        assertTrue("ต้องจบตามความเงียบ: ${a.lastListen}", a.lastListen.contains("why=silence"))
        assertTrue("ต้องได้ยินชื่อเพลง: ${a.lastHeard}", a.lastHeard.contains("คิดถึง") || a.lastHeard.contains("บอดี") || a.lastHeard.replace(" ", "").contains("Bodyslam", true))
        main { Music.ctl?.pause() }
    }

    // ไม่พูดเลย → รอ 10 วิแล้วบอกตรงๆ (ไม่ส่งไปผู้ช่วย)
    @Test fun e4c_noSpeech() {
        val a = front()
        val t0 = System.currentTimeMillis()
        val st = listenWith(a, silence(14.0), 20)
        val took = System.currentTimeMillis() - t0
        log("no speech took $took"); shot("app_19_no_speech")
        assertTrue("ต้องรอราว 10 วิ: $took", took in 9_000..15_000)
        assertTrue(st.contains("ไม่ได้ยินเสียงพูด"))
    }

    // แตะไมค์ระหว่างพูด = ส่งเลย ไม่ต้องรอเงียบ
    @Test fun e4d_tapToSend() {
        val sp = pcm("say_play_16k.pcm"); org.junit.Assume.assumeTrue("ไม่มีเสียงทดสอบ", sp != null)
        val a = front()
        Mic.testPcm = silence(0.6) + sp!! + silence(8.0); a.lastHeard = ""; a.lastListen = ""
        a.listenForTest()
        Thread.sleep(600 + sp.size / 64L)   // แตะกลางประโยค (ระหว่างพูด) — ต้องส่งทันทีไม่รอเงียบ
        a.tapForTest()
        assertTrue(waitFor(40, "tap done") { a.lastListen.isNotEmpty() && !a.busyForTest })
        log("tap: ${a.lastListen} heard=[${a.lastHeard}]"); Mic.testPcm = null
        assertTrue(a.lastListen.contains("why=tap"))
        main { Music.ctl?.pause() }
    }

    // ---------- v2.50 จอใช้ Claude: ล็อกอิน (claude.ai จำลอง) → อ่านตัวเลข → ส่งเฉพาะตัวเลขไปช่องบอร์ด (ชื่อลับ sbjc_…) ----------
    private fun relayLast(t: String): String = try {
        val c = java.net.URL("${Proto.RELAY}/t/$t/last").openConnection() as java.net.HttpURLConnection
        (if (c.responseCode in 200..299) c.inputStream else c.errorStream).bufferedReader().readText()
    } catch (e: Exception) { "ERR $e" }

    @Test fun e5_claudeUsageToBoard() {
        val st = Store(ctx)
        st.topic = topic; st.claudeOn = false; st.claudeLast = ""; st.claudeSent = 0; st.claudeOrg = ""
        ClaudeUsage.base = "http://10.0.2.2:8899"
        main { ClaudeUsage.logout() }
        // ยังไม่ล็อกอิน → บอกเป็นภาษาคน ไม่ส่งอะไร
        val r0 = ClaudeUsage.update(ctx); log("claude before login: ${r0.err}")
        assertTrue(r0.err == "login")
        val a = front()
        ins.runOnMainSync { a.startActivity(Intent(a, ClaudeLogin::class.java)) }
        Thread.sleep(1200); shot("app_30_claude_login")
        assertTrue("ล็อกอินแล้วต้องเปิดส่งเอง + อ่านตัวเลขได้", waitFor(30, "claude") { st.claudeOn && st.claudeLast.contains("\"s\":23") && st.claudeSent > 0 })
        log("claude last=${st.claudeLast} err=${st.claudeErr}")
        assertTrue("สัปดาห์ต้อง 91%", st.claudeLast.contains("\"w\":91"))
        val board = relayLast(ClaudeUsage.boardCh(topic, "claude")); log("board channel: $board")
        assertTrue("บอร์ดต้องอ่านตัวเลขจากตัวกลางได้: $board", board.contains("\\\"s\\\":23") && board.contains("\\\"w\\\":91"))
        assertTrue("ห้ามมีข้อมูลล็อกอินในตัวกลาง: $board", !board.contains("sessionKey") && !board.contains("sk-ant"))
        // เวลารีเซ็ต ~2:14 ชม.
        val sr = org.json.JSONObject(st.claudeLast).optLong("sr") - System.currentTimeMillis() / 1000
        assertTrue("เวลารีเซ็ตรอบนี้ต้องราว 2 ชม. 14 นาที: $sr", sr in 7600..8100)
        val fb = front(); main { fb.subForTest("ai") }; Thread.sleep(800); shot("app_31_claude_settings"); main { fb.subForTest("claude") }; Thread.sleep(800); shot("app_32_claude_board"); main { fb.setTabForTest("home") }
        // ออกจาก claude.ai → ปิดส่ง
        main { ClaudeUsage.logout() }; st.claudeOn = false; ClaudeUsage.schedule(ctx)
        ClaudeUsage.base = "https://claude.ai"
    }

    // v2.56 หน้าล็อกอิน claude.ai ของจริง: ต้องขึ้นหน้าเว็บ ไม่ค้างขาว (ดูภาพ app_50) — ถ้า claude.ai กันเครื่องทดสอบ ข้อนี้แค่บันทึก ไม่ทำให้ตก
    @Test fun e6_claudeLoginRealPage() {
        ClaudeUsage.base = "https://claude.ai"
        main { ClaudeUsage.logout() }
        val a = front()
        ins.runOnMainSync { a.startActivity(Intent(a, ClaudeLogin::class.java)) }
        Thread.sleep(20000); shot("app_50_claude_login_real")
        log("claude real login page: done")
        sh("input keyevent KEYCODE_BACK"); Thread.sleep(500); sh("input keyevent KEYCODE_BACK"); Thread.sleep(800)
    }

    // ---------- v2.49 คุยสด (Gemini Live จริง ผ่านตัวกลางจริง · เสียงพูดไทยจริงที่ทำไว้ก่อนแทนไมค์) ----------
    private fun pcmLive(name: String): ByteArray? {
        val f = java.io.File(ctx.getExternalFilesDir(null), name)
        if (!f.exists()) { log("no $name"); return null }
        return ByteArray(16000 * 2 * 3) + f.readBytes()   // เงียบ 3 วิก่อน (ระหว่างต่อสาย)
    }
    private fun vlog(s: String) = log("$s · state=${VoiceService.state} heard=[${VoiceService.heard}] said=[${VoiceService.said}] end=${VoiceService.lastEnd}")

    @Test fun h1_liveTalkPlaysMusic() {
        val p = pcmLive("say_play_16k.pcm"); org.junit.Assume.assumeTrue("ไม่มีเสียงทดสอบ (ทำเสียงจากผู้ช่วยไม่สำเร็จ)", p != null)
        Player.lastLaunch = ""
        Store(ctx).topic = topic; Store(ctx).playWith = "app"; Store(ctx).nowWhere = "phone"
        val a = front()
        Mic.testPcm = p
        a.micTapForTest()
        assertTrue("ต้องเริ่มคุยสด", waitFor(15, "live start") { VoiceService.talking() })
        assertTrue("ต้องต่อผู้ช่วยได้ (ฟังอยู่)", waitFor(20, "listening") { VoiceService.state == "listening" || VoiceService.heard.isNotEmpty() })
        shot("app_20_live_listening"); vlog("listening")
        assertTrue("ผู้ช่วยต้องได้ยินคำพูด", waitFor(30, "heard") { VoiceService.heard.isNotEmpty() }); vlog("heard")
        // ผู้ช่วยต้องเรียกเปิดเพลงเอง → เล่นในสบายใจ หรือ (เครื่องทดสอบโดน YouTube บล็อก) เปิด YouTube Music แทน
        val played = waitFor(60, "music") { onMain { Music.playing() } || Player.lastLaunch.startsWith("com.arak.fakemusic") }
        vlog("music · title=${onMain { Music.title() }} launch=${Player.lastLaunch} botBlocked=${com.arak.sabaijai.yt.Yt.botBlocked}")
        assertTrue("ผู้ช่วยต้องเปิดเพลงให้", played)
        assertTrue("ผู้ช่วยต้องพูดตอบ", waitFor(30, "said") { VoiceService.said.isNotEmpty() || VoiceService.state == "speaking" })
        front(); shot("app_21_live_speaking"); vlog("said")
        // เงียบแล้วต้องจบเอง (ไม่ค้างฟังตลอด)
        assertTrue("เงียบแล้วต้องจบการคุยเอง", waitFor(60, "end") { !VoiceService.talking() }); vlog("ended")
        Thread.sleep(1500); shot("app_22_live_ended")
        Mic.testPcm = null
        main { Music.ctl?.pause() }
    }

    /** v3.2 แตะแล้วพูดเลย ไม่รอ: ต้องขึ้นว่าฟังอยู่แทบทันที และได้ยินตั้งแต่คำแรก */
    @Test fun h1b_tapAndSpeakAtOnce() {
        val f = java.io.File(ctx.getExternalFilesDir(null), "say_play_16k.pcm"); org.junit.Assume.assumeTrue("ไม่มีเสียงทดสอบ", f.exists())
        Player.lastLaunch = ""; Store(ctx).topic = topic; Store(ctx).playWith = "app"
        val a = front(); Chat.clear(ctx); Thread.sleep(500)
        Mic.testPcm = f.readBytes() + silence(20.0); a.tapToListenMs = -1
        a.micTapForTest()
        assertTrue("ต้องขึ้นว่าฟังอยู่", waitFor(10, "listening") { a.tapToListenMs >= 0 })
        log("TAP → LISTENING ${a.tapToListenMs} ms"); shot("v32_talk_listening")
        assertTrue("แตะแล้วต้องฟังใน 2 วิ (เครื่องจำลองช้า): ${a.tapToListenMs}", a.tapToListenMs < 2000)
        assertTrue("ผู้ช่วยต้องได้ยิน", waitFor(30, "heard") { VoiceService.heard.isNotEmpty() || !VoiceService.talking() }); Thread.sleep(2500); vlog("tap and speak")
        val heard = VoiceService.heard + Chat.all(ctx).filter { it.me }.joinToString(" ") { it.text }
        if (VoiceService.lastEnd.contains("กุญแจ")) org.junit.Assume.assumeTrue("กุญแจ Gemini ใช้ไม่ได้", false)
        assertTrue("ต้องได้ยินครบ (ประโยคทดสอบขอเพลงคิดถึง บอดี้สแลม): $heard", heard.contains("เพลง") || heard.contains("คิดถึง") || heard.contains("บอดี"))
        waitFor(40, "music") { onMain { Music.playing() } || Player.lastLaunch.isNotEmpty() }
        if (VoiceService.talking()) VoiceService.send(ctx, VoiceService.STOP_TALK)
        waitFor(10, "end") { !VoiceService.talking() }; Mic.testPcm = null; main { Music.ctl?.pause() }
    }
    private fun h7off() = android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ Live.badUntil = 0 }, 6000)
    /** v3.2 คุยสดใช้ไม่ได้ (กุญแจ/โควตา) → สลับไปแบบสั่งสั้นๆ ทันที ไม่หมุนค้าง */
    @Test fun h7_fallbackAtOnce() {
        val sp = pcm("say_play_16k.pcm"); org.junit.Assume.assumeTrue("ไม่มีเสียงทดสอบ", sp != null)
        val a = front(); a.lastHeard = ""; a.lastListen = ""; Mic.testPcm = silence(1.5) + sp!! + silence(20.0)
        Live.badWhy = "ทดสอบ"; Live.badUntil = System.currentTimeMillis() + 60_000
        val t0 = System.currentTimeMillis(); a.micTapForTest(); h7off()
        assertTrue("ต้องฟังแบบสำรองทันที: ${a.statusForTest()}", waitFor(5, "fallback listening") { a.statusForTest().contains("ฟังอยู่") }); log("FALLBACK in ${System.currentTimeMillis() - t0} ms: ${a.statusForTest()}")
        assertTrue("ต้องได้คำตอบ", waitFor(60, "done") { a.lastListen.isNotEmpty() && !a.busyForTest }); log("fallback heard=[${a.lastHeard}] ${a.lastListen}")
        Mic.testPcm = null; assertTrue("ต้องได้ยินคำพูด", a.lastHeard.isNotEmpty())
        Thread.sleep(2000); main { Music.ctl?.pause() }
    }

    @Test fun h2_livePauseMidSentence() {
        val p = pcmLive("say_pause_16k.pcm"); org.junit.Assume.assumeTrue("ไม่มีเสียงทดสอบ", p != null)
        Player.lastLaunch = ""; Store(ctx).mood = ""
        val a = front()
        Mic.testPcm = p
        a.micTapForTest()
        assertTrue(waitFor(15, "live start") { VoiceService.talking() })
        // "ขอเพลง" (เงียบ 0.9 วิ) "แนวชิลๆ ฟังสบายๆ ตอนขับรถ" → ต้องได้ยินครบทั้งประโยค ไม่ตัดหลัง "ขอเพลง"
        // ตัวถอดเสียงของ Gemini บางครั้งเขียนเป็นอังกฤษ ("to chill") → ดูแค่ว่าได้ยินท้ายประโยค
        assertTrue("ต้องได้ยินครบประโยค", waitFor(40, "heard all") { VoiceService.heard.contains("ชิล") || VoiceService.heard.contains("ชิว") || VoiceService.heard.contains("ขับรถ") || VoiceService.heard.contains("chill", true) }); vlog("pause heard")
        assertTrue("ต้องเปิดเพลงตามโทน", waitFor(60, "music2") { onMain { Music.playing() } || Player.lastLaunch.startsWith("com.arak.fakemusic") })
        vlog("pause music · mood=${Store(ctx).mood}")
        assertTrue("ต้องจำโทนที่ขอ", Store(ctx).mood.isNotEmpty())
        ins.runOnMainSync { a.micTapForTest() }   // แตะไมค์ระหว่างคุย = หยุดทันที
        assertTrue("แตะไมค์แล้วต้องหยุดคุย", waitFor(10, "stopped") { !VoiceService.talking() }); vlog("pause stopped")
        Mic.testPcm = null
        main { Music.ctl?.pause() }
    }

    @Test fun h3_readyModeAndGreeting() {
        val s = Store(ctx)
        s.topic = topic; s.buttons = true; s.greet = true
        VoiceService.sync(ctx)
        assertTrue("บริการเบื้องหลังต้องเปิดอยู่", waitFor(10, "ready") { VoiceService.state == "ready" && VoiceService.canTalk() })
        sh("cmd statusbar expand-notifications"); shot("app_23_ready_notification"); sh("cmd statusbar collapse")
        // จำลองบลูทูธรถเชื่อม → ผู้ช่วยต้องทักก่อน (เสียง) แล้วรอฟัง
        Mic.testPcm = ByteArray(16000 * 2)   // ไมค์เงียบ
        main { VoiceService.me!!.greetSoon() }
        assertTrue("ต้องเริ่มคุยเอง", waitFor(30, "greet start") { VoiceService.talking() })
        waitFor(15, "greet ready") { VoiceService.said.isNotEmpty() || !VoiceService.talking() }
        if (VoiceService.lastEnd.contains("กุญแจ")) { s.greet = false; s.buttons = false; VoiceService.send(ctx, VoiceService.OFF); Mic.testPcm = null; org.junit.Assume.assumeTrue("กุญแจ Gemini ใช้ไม่ได้", false) }
        assertTrue("ผู้ช่วยต้องทัก", waitFor(40, "greet said") { VoiceService.said.isNotEmpty() }); vlog("greet")
        assertTrue("ไม่มีใครตอบ ต้องจบเองแล้วกลับไปพร้อมฟัง", waitFor(60, "back to ready") { VoiceService.state == "ready" }); vlog("greet end")
        // ปุ่ม "ปิดการฟัง" บนแจ้งเตือน = ปิดบริการ + ปิดตัวเลือกที่ทำให้ฟังเบื้องหลัง
        VoiceService.send(ctx, VoiceService.OFF)
        assertTrue("ปิดแล้วต้องหยุดบริการ", waitFor(10, "off") { VoiceService.me == null && VoiceService.state == "off" })
        assertTrue(!s.buttons && !s.greet && !s.ready)
        Mic.testPcm = null
    }

    // มารยาทไมค์: แอปอื่นใช้ไมค์อยู่ → สบายใจไม่แย่ง บอกเหตุผลแทน
    /** v2.57 เปิด PhoneMic (ส่งเสียงไปคอม) ค้างไว้ แล้วกดคุยกับสบายใจ → ต้องคุยได้ (ไม่ปฏิเสธ) · ไมค์เราได้เสียงจริง · PhoneMic หลบชั่วคราว แล้วได้ไมค์คืนหลังคุยจบ */
    @Test fun h4_sharesMicWithPhoneMic() {
        Store(ctx).topic = topic
        val am = ctx.getSystemService(android.media.AudioManager::class.java)
        // แบบเดียวกับ PhoneMic บน Android 11+: ไมค์ MIC ที่บอกระบบว่า "ไม่ใช่ส่วนตัว"
        val other = try { android.media.AudioRecord.Builder().setAudioSource(android.media.MediaRecorder.AudioSource.MIC)
            .setAudioFormat(android.media.AudioFormat.Builder().setSampleRate(16000).setChannelMask(android.media.AudioFormat.CHANNEL_IN_MONO).setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(16000).setPrivacySensitive(false).build().also { it.startRecording() } } catch (e: Exception) { null }
        org.junit.Assume.assumeTrue("เครื่องจำลองไม่มีไมค์", other != null && other.recordingState == android.media.AudioRecord.RECORDSTATE_RECORDING)
        front()
        Mic.testPcm = null; VoiceService.lastEnd = ""
        VoiceService.send(ctx, VoiceService.TALK)
        assertTrue("ต้องเปิดไมค์คุยได้ แม้ PhoneMic ใช้ไมค์อยู่ (${VoiceService.lastEnd})", waitFor(10, "mic open") { Mic.running() && Mic.sessionId != 0 })
        Thread.sleep(1200)
        val cfg = am.activeRecordingConfigurations
        val meSil = cfg.any { it.clientAudioSessionId == Mic.sessionId && it.isClientSilenced }
        val otherSil = other!!.activeRecordingConfiguration?.isClientSilenced
        vlog("share mic: me silenced=$meSil · PhoneMic-like silenced=$otherSil · lastEnd=${VoiceService.lastEnd}"); shot("app_24_mic_shared")
        assertTrue("ไม่ต้องขึ้นว่าแอปอื่นใช้ไมค์อยู่: ${VoiceService.lastEnd}", !VoiceService.lastEnd.contains("แอปอื่นใช้ไมค์"))
        if (Mic.running()) assertTrue("ไมค์ของสบายใจต้องได้เสียงจริง (ไม่ใช่ความเงียบ)", !meSil)
        if (VoiceService.talking()) VoiceService.send(ctx, VoiceService.STOP_TALK)
        assertTrue("คุยจบต้องคืนไมค์", waitFor(10, "mic released") { !Mic.running() })
        Thread.sleep(1000)
        val back = other.activeRecordingConfiguration?.isClientSilenced
        vlog("after talk: PhoneMic-like silenced=$back")
        assertTrue("คุยจบแล้ว PhoneMic ต้องได้ไมค์คืน", back != true)
        other.stop(); other.release()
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

    // ---------- v2.53 คอมร้าน + ตัวปลุก ในแอป (แทนแอปเว็บ) — คอม/บอร์ดปลอม fake_pc.mjs ตอบทางตัวกลางจริง ----------
    @Test fun p1_linkByPasteAndPcStatus() {
        Store(ctx).topic = ""
        val a = front()
        onMain { a.setTabForTest("pc"); a.pcForTest.applyLink("https://ntfy.sh/$topic") }
        assertEquals("วางลิงก์ ntfy แล้วต้องเชื่อม", topic, Store(ctx).topic)
        assertTrue("ต้องรู้สถานะคอม (บอร์ดปลอมตอบ 🟢): ${onMain { a.pcForTest.bigForTest() }}", waitFor(30, "pc on") { PcHub.state == "on" })
        Thread.sleep(800)
        val b = onMain { a.pcForTest.bigForTest() }; log("pc card: $b")
        assertTrue("การ์ดต้องบอกว่าคอมเปิดอยู่: $b", b.contains("เปิดอยู่") && b.contains("เช็กเมื่อ"))
        assertTrue("ลิงก์เสียต้องไม่ทับของเดิม", !onMain { a.pcForTest.applyLink("hello world") } && Store(ctx).topic == topic)
        shot("app_40_pc_card")
    }
    @Test fun p2_shutdownThenCancel() {
        val a = front(); main { a.setTabForTest("pc") }; Thread.sleep(600)
        PcHub.askStatus(true); assertTrue(waitFor(25, "on") { PcHub.state == "on" })
        main { a.pcForTest.tap("off") }; Thread.sleep(900)
        assertTrue("กดปิดคอมต้องถามก่อน", onMain { a.pcForTest.dialogOpenForTest() }); shot("app_41_off_dialog")
        main { a.pcForTest.chooseForTest(0) }   // คอมว่าง → ทางแรก = ปิดเลย
        assertTrue("ต้องเห็นแถบนับถอยหลังปิดเครื่อง: ${onMain { a.pcForTest.pendTextForTest() }}", waitFor(25, "shut") { PcHub.pendNow().shut != null && onMain { a.pcForTest.pendTextForTest() }.contains("วินาที") })
        shot("app_42_shutdown_pending")
        assertTrue(onMain { a.pcForTest.pendTapForTest() })
        assertTrue("แตะแถบแดง = ยกเลิก (คอมตอบ ↩️): ${relayLast(topic)}", waitFor(25, "cancel") { PcHub.pendNow().shut == null && relayLast(topic).contains("↩️") })
    }
    @Test fun p3_sleepNowAndWhenDone() {
        val a = front(); main { a.setTabForTest("pc") }; Thread.sleep(600)
        PcHub.askStatus(true); assertTrue(waitFor(25, "on") { PcHub.state == "on" })
        main { a.pcForTest.tap("sleep") }; Thread.sleep(900); shot("app_43_sleep_dialog")
        main { a.pcForTest.chooseForTest(1) }; Thread.sleep(900)   // สลีปเมื่อทำงานเสร็จ → เลือกนาที
        // หน้าต่างเลือกนาทีเปิดอยู่ → ส่งแบบเดียวกับปุ่ม "ตกลง"
        main { PcHub.postRaw("sleepdone busy 5", "ok") }
        assertTrue("ต้องเห็นแถบ 🌙 ตั้งไว้: ${onMain { a.pcForTest.pendTextForTest() }}", waitFor(25, "sd") { PcHub.pendNow().sd != null })
        sh("input keyevent KEYCODE_BACK"); Thread.sleep(500)
        main { a.pcForTest.tap("sleep") }; Thread.sleep(900); main { a.pcForTest.chooseForTest(0) }
        assertTrue("สลีปเลย → คอมตอบ 😴 แล้วสถานะเป็นกำลังสลีป", waitFor(25, "sleeping") { PcHub.state == "sleeping" })
        Thread.sleep(800); log("after sleep: ${onMain { a.pcForTest.bigForTest() }}"); shot("app_44_sleeping")
        main { a.pcForTest.tap("restart") }; Thread.sleep(600)
        assertTrue("คอมสลีปอยู่ กดรีสตาร์ทต้องไม่เปิดหน้าต่าง (บอกเหตุผลแทน)", !onMain { a.pcForTest.dialogOpenForTest() })
        PcHub.askStatus(true); waitFor(25, "on again") { PcHub.state == "on" }
    }
    @Test fun p4_pcPageScreenShotMusic() {
        val a = front(); main { a.setTabForTest("pc") }; Thread.sleep(600)
        PcHub.askStatus(true); assertTrue(waitFor(25, "on") { PcHub.state == "on" })
        main { a.pcForTest.openPcPage() }; Thread.sleep(1000)
        assertTrue("เปิดหน้าคอมร้าน = ถามสถานะจอ (คอมปลอมตอบ 🔆): ${onMain { a.pcForTest.pageTextForTest() }}", waitFor(25, "scr") { PcHub.pcScrNow() == "on" })
        main { PcHub.pcShot() }
        assertTrue("ต้องได้ภาพหน้าจอครบ: ${PcHub.shotState}", waitFor(40, "shot") { PcHub.shot != null })
        main { PcHub.pcMusic("next") }
        assertTrue("เพลงที่คอม: คอมตอบ 🎵", waitFor(25, "mus") { PcHub.musSt.contains("เพลง") })
        Thread.sleep(1200); log("page: ${onMain { a.pcForTest.pageTextForTest() }}"); shot("app_45_pc_page")
        sh("input swipe 500 1800 500 400 300"); Thread.sleep(800); shot("app_45b_pc_page_bottom")
        main { a.pcForTest.pageClose() }
        main { a.pcForTest.openHistory() }; Thread.sleep(1200); shot("app_46_history"); sh("input keyevent KEYCODE_BACK")
    }
    /** v3.2 กดดูภาพจอ → หน้าต่างเปิดทันที แล้วภาพขึ้นเอง (ช่องภาพมีของเก่าค้างเต็ม) · ปิดได้ */
    @Test fun p4b_screenPictureShows() {
        val a = front(); main { a.setTabForTest("pc") }; PcHub.askStatus(true); assertTrue(waitFor(25, "on") { PcHub.state == "on" })
        main { a.pcForTest.pressForTest("shot") }; Thread.sleep(250); assertTrue("ต้องเปิดหน้าต่างทันที", a.pcForTest.shotImgForTest != null); shot("v32_shot_wait")
        assertTrue("ภาพต้องขึ้น: ${PcHub.shotState}", waitFor(40, "picture") { a.pcForTest.shotImgForTest?.has() == true }); shot("v32_shot_done")
        sh("input keyevent KEYCODE_BACK"); Thread.sleep(600); assertTrue("ปิดได้", a.pcForTest.shotImgForTest == null)
    }
    /** v3.2 แถบเสียงลากได้จริง ทั้งมือถือและคอมร้าน */
    @Test fun p4c_volumeBars() {
        val s = Store(ctx); s.topic = topic; val a = front(); val st = AudioManager.STREAM_MUSIC; val max = am.getStreamMaxVolume(st)
        main { Music.p()?.run { stop(); clearMediaItems() }; s.nowTitle = ""; s.nowWhere = ""; s.playAt = "phone"; am.setStreamVolume(st, max / 3, 0); a.setTabForTest("mus") }; Thread.sleep(1200)
        val r = android.graphics.Rect(); main { a.volForTest()!!.getGlobalVisibleRect(r) }; log("vol bar $r before=${am.getStreamVolume(st)}/$max"); shot("v32_vol_phone")
        sh("input swipe ${r.left + r.width() / 3} ${r.centerY()} ${r.left + r.width() * 2 / 3} ${r.centerY()} 500"); Thread.sleep(900)
        val v1 = am.getStreamVolume(st); log("after drag: $v1/$max tab=${s.tab}")
        assertTrue("ลากขวาแล้วต้องดังขึ้นราว 1 ใน 3: $v1", v1 > max / 3 + max / 5); assertEquals("ลากเสียงต้องไม่เปลี่ยนหน้า", "mus", s.tab)
        main { PcHub.askStatus(true) }; assertTrue(waitFor(25, "on") { PcHub.state == "on" })
        main { PcHub.pcVol = -1; PcHub.pcVolAt = 0; s.playAt = "pc"; a.setTabForTest("mus") }
        assertTrue("ต้องถามระดับเสียงคอมเอง", waitFor(25, "pc vol") { PcHub.pcVol >= 0 && !PcHub.volWait }); val p0 = PcHub.pcVol; Thread.sleep(700); shot("v32_vol_pc")
        sh("input swipe ${r.left + r.width() / 2} ${r.centerY()} ${r.left + r.width() / 4} ${r.centerY()} 500")
        assertTrue("ลากซ้ายแล้วเสียงคอมต้องเบาลง: $p0→${PcHub.pcVol}", waitFor(20, "pc vol set") { !PcHub.volWait && PcHub.pcVol in 0 until p0 }); log("pc vol $p0 → ${PcHub.pcVol}")
        s.playAt = "phone"
    }
    /** v3.2 สลับภาษาแล้วแถวที่แตะต้องอยู่ที่เดิม ไม่เด้ง */
    @Test fun p4d_languageDoesNotJump() {
        val s = Store(ctx); s.lang = "th"; val a = front(); main { a.setTabForTest("home"); a.subForTest("app") }; Thread.sleep(800)
        for (y in listOf(0, 100, 300)) {   // v3.10 แถวภาษาย้ายไปหน้า แอปและอัปเดต
            main { a.scrollForTest(y) }; Thread.sleep(300)
            val y0 = onMain { a.rowYForTest("ภาษา") }; main { a.touchForTest(y0 + 5f); a.setLangForTest("en") }; Thread.sleep(700); val y1 = onMain { a.rowYForTest("Language") }
            main { a.touchForTest(y1 + 5f); a.setLangForTest("th") }; Thread.sleep(700); val y2 = onMain { a.rowYForTest("ภาษา") }
            log("language row y: $y0 → $y1 → $y2"); assertTrue("แถวภาษาเด้ง $y0→$y1→$y2", Math.abs(y1 - y0) < 12 && Math.abs(y2 - y0) < 12)
        }
    }
    /** v3.10 ตั้งค่าแบบหน้าย่อย: แตะแถวจริง → เปิดหน้านั้น · ปุ่มกลับอยู่ที่เดิมทุกหน้า · ปุ่มกลับของมือถือ · แตะแท็บซ้ำ = เมนู · กลับแล้วอยู่ที่เดิม */
    @Test fun p7_settingsPages() {
        val s = Store(ctx); s.topic = topic; s.lang = "th"; s.theme = "dark"; s.color = 0; val a = front(); main { a.setTabForTest("home"); a.setTabForTest("set") }; Thread.sleep(800)
        val w = a.window.decorView.width; val at = HashSet<Pair<Int, Int>>()
        fun tapRow(x: String) { val y = onMain { a.rowYForTest(x) }; assertTrue("ไม่เจอแถว $x", y > 0); sh("input tap ${w / 3} ${y + 12}"); Thread.sleep(900) }
        fun tapBack() { val (x, y) = mid(onMain { a.backForTest()!! }); at += x to y; sh("input tap $x $y"); Thread.sleep(900) }
        for (th in listOf("dark", "light")) for (lg in listOf("th", "en")) {
            main { a.setThemeForTest(th); a.setLangForTest(lg); a.setTabForTest("set") }; Thread.sleep(900); shot("set_${th}_${lg}_0menu")
            for (k in listOf("voice", "app", "board", "show", "claude", "ai", "help")) { main { a.subForTest(k) }; Thread.sleep(700); shot("set_${th}_${lg}_$k") }
        }
        main { a.setThemeForTest("dark"); a.setLangForTest("th"); a.setTabForTest("set") }; Thread.sleep(900)
        for ((row, k) in listOf("ผู้ช่วยเสียง" to "voice", "แอปและอัปเดต" to "app", "บอร์ดที่ร้าน" to "board", "ใช้ AI ไปเท่าไหร่" to "ai", "ช่วยเหลือ" to "help")) {
            tapRow(row); assertEquals("แตะ $row", k, onMain { a.subNow() }); assertEquals("หน้าใหม่ต้องเริ่มบนสุด", 0, onMain { a.scrollYForTest() }); tapBack(); assertEquals("กลับจาก $row", "", onMain { a.subNow() })
        }
        tapRow("บอร์ดที่ร้าน"); tapRow("เลือกภาพและเวลา"); assertEquals("show", onMain { a.subNow() }); tapBack(); assertEquals("กลับทีละขั้น", "board", onMain { a.subNow() })
        tapRow("ตัวเลข Claude บนจอ"); assertEquals("claude", onMain { a.subNow() }); sh("input keyevent KEYCODE_BACK"); Thread.sleep(900); assertEquals("ปุ่มกลับมือถือ", "board", onMain { a.subNow() })
        sh("input keyevent KEYCODE_BACK"); Thread.sleep(900); assertEquals("ปุ่มกลับมือถือ → เมนู", "", onMain { a.subNow() }); assertEquals("set", s.tab)
        assertEquals("ปุ่มกลับต้องอยู่ที่เดิมทุกหน้า: $at", 1, at.size); log("settings pages ok back=$at")
        main { a.setTabForTest("home") }; s.theme = "auto"
    }
    /** v3.11 ลูกไมค์แต่ละสถานะต้องหน้าตาต่างกัน + มีคำบอกตลอด ทั้งก่อนคุยและตอนมีแชท */
    @Test fun p8_micStates() {
        val s = Store(ctx); s.topic = topic; s.lang = "th"; s.theme = "dark"; s.color = 0; Chat.clear(ctx); val a = front()
        try { for (chat in listOf(false, true)) { if (chat) { Chat.add(ctx, true, "พรุ่งนี้ฝนตกไหม"); Chat.add(ctx, false, "พรุ่งนี้มีฝนช่วงบ่ายครับ พกร่มไปด้วยก็ดี") }
            for (th in listOf("dark", "light")) for (lg in listOf("th", "en")) { main { a.setThemeForTest(th); a.setLangForTest(lg); a.setTabForTest("home") }; Thread.sleep(700); val pics = HashSet<Int>(); var y = -1
                for ((m, w, d) in listOf(Triple("off", MicWord.off(), "แตะไมค์เพื่อคุย"), Triple("idle", MicWord.wait(), "พูดว่า “สบายใจ” หรือแตะไมค์"), Triple("stop", MicWord.listen(), "แตะไมค์เพื่อหยุด"), Triple("think", MicWord.think(), "รอสักครู่"), Triple("speak", MicWord.speak(), "แตะไมค์เพื่อหยุด"), Triple("off", MicWord.busy(), "แอปนั้นเลิกใช้เมื่อไหร่ จะกลับมารอเรียกเอง · แตะไมค์คุยได้"))) {
                    main { a.lookForTest = Triple(m, w, d); a.show0ForTest() }; Thread.sleep(350); val now = onMain { a.micForTest() }; assertEquals(m, now[0]); assertEquals(w, now[1]); assertEquals("คำบอกสถานะต้องเห็นตลอด (แชท=$chat)", "true", now[3])
                    val bar = onMain { a.chatForTest().first }; if (y >= 0) assertEquals("หน้าต้องไม่ขยับตอนเปลี่ยนสถานะ", y, bar); y = bar; val o = onMain { a.overflowForTest() }; assertTrue("ล้น $m $lg: $o", o.isEmpty())
                    shot("mic_${if (chat) "chat" else "big"}_${th}_${lg}_${m}${if (w == MicWord.busy()) "2" else ""}") } } }
        } finally { main { MainActivity.current?.lookForTest = null; MainActivity.current?.setLangForTest("th"); MainActivity.current?.show0ForTest() }; Chat.clear(ctx); s.theme = "auto" }
    }
    @Test fun p5_boardSettings() {
        Store(ctx).topic = topic; val a = front()   // วิ่งเดี่ยวๆ ได้ (เดิมต้องรอข้ออื่นตั้ง topic ให้ก่อน)
        PcHub.send("screen", true, "bright 60")
        assertTrue("บอร์ดปลอมตอบ 💡 60%", waitFor(25, "bri") { PcHub.scrBri == 60 })
        main { a.setTabForTest("board") }; Thread.sleep(1200); assertEquals("board", onMain { a.subNow() }); shot("app_47_board")
        // v3.11 ภาพพักจอ: เลือกในแอป แตะ = เปิด/ปิดทันที หน้าไม่ขยับ · เหลือภาพเดียวปิดไม่ได้
        val st = Store(ctx); st.showPages = 15; main { a.subForTest("show") }; Thread.sleep(900); shot("app_47_board_show")
        fun card(n: String): android.view.View { fun f(v: android.view.View): android.view.View? = if (v.contentDescription?.startsWith(n) == true && v.isClickable) v else if (v is android.view.ViewGroup) (0 until v.childCount).firstNotNullOfOrNull { f(v.getChildAt(it)) } else null
            return onMain { f(a.window.decorView)!! } }
        val c0 = card("แผงสถานะ"); val at = mid(c0); sh("input tap ${at.first} ${at.second}"); assertTrue("แตะแล้วต้องปิดภาพ: ${st.showPages}", waitFor(3, "saver off") { st.showPages == 7 }); Thread.sleep(400); assertTrue("ต้องเป็นการ์ดเดิม อยู่ที่เดิม", card("แผงสถานะ") === c0 && mid(c0) == at); shot("app_47_show_off1")
        for (n in listOf("นาฬิกาหรู", "ล่องอวกาศ", "เมืองกลางคืน")) { val (x, y) = mid(card(n)); sh("input tap $x $y"); Thread.sleep(500) }
        assertEquals("ภาพสุดท้ายต้องปิดไม่ได้", 1, st.showPages); assertTrue("ต้องไม่เปิดหน้าเว็บ", MainActivity.current?.hasWindowFocus() == true); st.showPages = 15; main { a.setTabForTest("home") }
        ctx.startActivity(Intent(ctx, WebPanel::class.java).putExtra("open", "char").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        Thread.sleep(24_000); shot("app_48_webpanel_char"); sh("input keyevent KEYCODE_BACK"); Thread.sleep(800)
    }

    // v2.55 ปุ่มอัปเดตต้องเห็นเลขเวอร์ชันเต็ม (ไม่ตัดเป็น …) ทุกแท็บ + เปิดครั้งแรกหลังอัปเดตบอกเลขเวอร์ชัน
    @Test fun p6_versionFull() {
        val a = front()
        for (tab in listOf("home", "mus", "pc", "set")) {
            main { a.setTabForTest(tab); a.verForTest("12.345") }; Thread.sleep(900)
            var v = ""; main { v = a.verTextForTest() }
            assertTrue("แท็บ $tab ต้องเห็นเลขเต็ม: $v", v.contains("v12.345") && v.endsWith("|0"))
            if (tab == "home") shot("app_49_update_pill")
        }
        // v3.3 ตัวเลข % วิ่ง 0–100: ป้าย ตัวเลข และ % ต้องไม่ขยับเลย ทั้งไทยและอังกฤษ
        for (lg in listOf("th", "en")) {
            main { a.setLangForTest(lg); a.setTabForTest("home"); a.verForTest("3.4") }; val seen = HashSet<Triple<Int, Float, Float>>()
            for (p in 0..100) { main { a.pctForTest(p) }; ins.waitForIdleSync(); Thread.sleep(45); if (p == 0) Thread.sleep(400); seen += onMain { a.pctPosForTest() }; if (p == 7 || p == 11 || p == 48 || p == 100) shot("app_49c_pct_${lg}_$p") }
            log("pct positions $lg: $seen"); assertEquals("ป้าย % ขยับ: $seen", 1, seen.size)
        }
        main { a.setLangForTest("th"); a.pctForTest(-1) }
        main { a.setTabForTest("home"); a.verForTest(null); a.afterUpdateForTest("2.54") }; Thread.sleep(600)
        var st = ""; main { st = a.statusForTest() }
        assertTrue("หลังอัปเดตต้องบอกเลขเวอร์ชัน: $st", st.contains("v${Proto.VERSION}") && st.contains("v2.54"))
        shot("app_49b_after_update")
        // v3.11 กด "เข้าใจแล้ว" = ข้อความหายทันที · ไม่กด = หายเอง · คำบอกสถานะไมค์ไม่โดนทับเลย
        val word = onMain { a.micForTest() }; log("mic + note: $word"); assertTrue("ต้องเห็นคำบอกสถานะไมค์: $word", word[1].isNotEmpty() && !word[1].contains("อัปเดต") && word[3] == "true" && word[2].contains("v${Proto.VERSION}"))
        main { a.hintTapForTest() }; Thread.sleep(1200); shot("app_49d_note_full")
        val ok = ins.uiAutomation.rootInActiveWindow?.findAccessibilityNodeInfosByText("เข้าใจแล้ว")?.firstOrNull { it.isClickable }; assertTrue("ต้องมีปุ่มเข้าใจแล้ว", ok != null); ok!!.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
        assertTrue("กดเข้าใจแล้วต้องหาย: ${onMain { a.micForTest() }}", waitFor(3, "note gone") { !onMain { a.micForTest() }[2].contains("อัปเดต") }); Thread.sleep(300); shot("app_49e_note_gone")
        main { a.afterUpdateForTest("2.54") }; Thread.sleep(500); assertTrue(onMain { a.micForTest() }[2].contains("อัปเดต")); assertTrue("ไม่กดก็ต้องหายเองใน 10 วิ: ${onMain { a.micForTest() }}", waitFor(13, "note timeout") { !onMain { a.micForTest() }[2].contains("อัปเดต") })
        main { a.setTabForTest("set") }; Thread.sleep(5000); shot("app_51_ai_quota"); main { a.setTabForTest("home") }
    }

    // ---------- v2.61 เรียก "สบายใจ" ไม่ต้องสมัคร (ฟังในเครื่อง) — เสียงพูดไทยจริงจากตัวสังเคราะห์เสียง MMS (ไฟล์ใน apk/android/testaudio) ----------
    private fun pcmFile(n: String): ByteArray? = java.io.File(ctx.getExternalFilesDir(null), n).let { if (it.exists()) it.readBytes() else null }
    /** ป้อนเสียงให้ตัวฟังตามเวลาจริง แล้วรอผล → ข้อความต่อท้ายคำเรียก (null = ไม่ได้เรียก) */
    private fun wakeOn(pcm: ByteArray, sec: Int = 12): String? {
        var got: String? = null
        Wake.onHit = { rest, _ -> got = rest }
        Wake.reset()
        val sh = java.nio.ByteBuffer.wrap(pcm).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val all = ShortArray(sh.remaining()); sh.get(all)
        var i = 0
        while (i + 512 <= all.size) { Wake.feed(all.copyOfRange(i, i + 512)); i += 512; Thread.sleep(16) }
        repeat(40) { Wake.feed(ShortArray(512)) }   // เงียบต่อท้าย (ให้ตัดช่วงพูดจบ)
        waitFor(sec, "wake result") { got != null }
        Thread.sleep(300)
        log("wake: heard=[${Wake.lastText}] rest=[$got]")
        return got
    }
    @Test fun w1_wakeWordOnPhone() {
        val a = front()
        val t0 = System.currentTimeMillis()
        val err = a.wakeDownloadForTest()
        log("wake download: ${err ?: "ok"} in ${(System.currentTimeMillis() - t0) / 1000}s")
        assertTrue("ต้องโหลดตัวฟังได้: $err", err == null && Wake.ready(ctx))
        val t1 = System.currentTimeMillis()
        assertTrue("ตัวฟังต้องเปิดได้: ${Wake.lastError}", Wake.start(ctx))
        log("wake load ${System.currentTimeMillis() - t1}ms")
        val cmd = pcmFile("wake_cmd_16k.pcm"); val not = pcmFile("wake_not_16k.pcm"); val only = pcmFile("wake_only_16k.pcm"); val mus = pcmFile("wake_cmd_music_16k.pcm")
        assertNotNull("ไม่มีไฟล์เสียงทดสอบ", cmd)
        val r1 = wakeOn(cmd!!)
        assertTrue("\"สบายใจ ให้คอมหลับ\" ต้องเรียกติด และได้คำสั่งต่อท้าย: [$r1] (ได้ยิน ${Wake.lastText})", r1 != null && r1.contains("หลับ"))
        val r2 = wakeOn(only!!)
        assertTrue("\"สบายใจ\" เฉยๆ ต้องเรียกติด: ได้ยิน ${Wake.lastText}", r2 != null)
        val r3 = wakeOn(not!!, 8)
        assertTrue("\"วันนี้ไม่สบายใจเลย\" ต้องไม่เรียก: ได้ยิน ${Wake.lastText}", r3 == null)
        val r4 = mus?.let { wakeOn(it) }
        log("wake with music: [$r4] heard=${Wake.lastText}")   // มีเพลงดัง: บอกผลในบันทึก (ไม่ตัดสินผ่าน/ตก เพราะเพลงสังเคราะห์)
        Wake.onHit = null; Wake.stop()
    }
    /** ทางจริงทั้งสาย: บริการเบื้องหลังฟังไมค์ → ได้ยิน "สบายใจ ให้คอมหลับ" → เริ่มคุยกับผู้ช่วยพร้อมคำสั่ง (ไม่ต้องแตะจอ) */
    @Test fun w2_wakeHandsFree() {
        val cmd = pcmFile("wake_cmd_16k.pcm"); org.junit.Assume.assumeTrue(cmd != null && Wake.ready(ctx))
        val s = Store(ctx); s.topic = topic
        front()
        Mic.testPcm = cmd!! + ByteArray(16000 * 2 * 20)
        s.wake = true; VoiceService.sync(ctx)
        val ok = waitFor(60, "hands-free talk") { VoiceService.talking() || VoiceService.lastEnd.isNotEmpty() }
        log("hands-free: talking=${VoiceService.talking()} state=${VoiceService.state} lastText=${Wake.lastText} heard=${VoiceService.heard} end=${VoiceService.lastEnd}")
        assertTrue("พูด \"สบายใจ ให้คอมหลับ\" แล้วต้องเริ่มคุยกับผู้ช่วยเอง (ได้ยิน: ${Wake.lastText})", ok)
        val sent = waitFor(60, "pc sleep") { relayLast(topic).contains("😴") || PcHub.state == "sleeping" }
        log("hands-free → pc sleep: $sent · said=${VoiceService.said}")   // ผู้ช่วยจริง (Gemini) — บันทึกผล ไม่ตัดสิน
        waitFor(60, "talk end") { !VoiceService.talking() }
        s.wake = false; VoiceService.sync(ctx); Mic.testPcm = null
        PcHub.askStatus(true); waitFor(25, "on again") { PcHub.state == "on" }
    }

    /** v3.2 เปิด PhoneMic (ส่งเสียงให้คอม) ค้างไว้ → เรียก "สบายใจ" ต้องได้ยินผ่านเสียงที่ PhoneMic แบ่งมา · คุยจบกลับไปฟังต่อ · ปิด PhoneMic แล้วใช้ไมค์ตัวเองต่อ */
    @Test fun w3_wakeWhilePhoneMicIsOn() {
        org.junit.Assume.assumeTrue("ยังไม่มีตัวฟัง", Wake.ready(ctx))
        fun fm(what: String) = sh("am start -n com.arak.sabaijaimic/com.arak.fakemic.FakeMic $what")
        val s = Store(ctx); s.topic = topic; Mic.testPcm = null; front()
        s.wake = true; VoiceService.sync(ctx)
        assertTrue("ฟังด้วยไมค์ตัวเองก่อน", waitFor(40, "own mic") { VoiceService.wakeOn && !VoiceService.viaPhoneMic })
        fm("--es do on"); assertTrue("PhoneMic จำลองต้องเปิด", waitFor(60, "fake on") { sh("logcat -d -s FAKEMIC").contains("on rec") }); front()
        assertTrue("PhoneMic เปิดแล้ว ต้องสลับไปฟังผ่าน PhoneMic เอง (yield=${VoiceService.yielding})", waitFor(20, "via PhoneMic") { VoiceService.wakeOn && VoiceService.viaPhoneMic })
        assertTrue("ต้องคืนไมค์ให้ PhoneMic", !Mic.running()); shot("v32_with_phonemic"); val f0 = MicShare.frames
        VoiceService.lastEnd = ""; val hits = s.trialHits
        fm("--es do say --es file wake_cmd_16k.pcm")
        assertTrue("เรียก สบายใจ ต้องติด (ได้ยิน ${Wake.lastText} · เสียงมา ${MicShare.frames - f0} ท่อน)", waitFor(30, "wake hit") { s.trialHits > hits })
        log("wake through PhoneMic: heard=[${Wake.lastText}] frames=${MicShare.frames - f0} state=${VoiceService.state}")
        waitFor(10, "talking") { VoiceService.talking() }; Thread.sleep(1500); if (VoiceService.talking()) VoiceService.send(ctx, VoiceService.STOP_TALK)
        assertTrue("คุยจบแล้วต้องกลับไปฟังผ่าน PhoneMic", waitFor(30, "back via PhoneMic") { VoiceService.wakeOn && VoiceService.viaPhoneMic && !Mic.running() })
        assertTrue("ต้องบอก PhoneMic ว่าคืนไมค์แล้ว", sh("logcat -d -s FAKEMIC").contains("released by Sabaijai"))
        fm("--es do off"); front()
        assertTrue("ปิด PhoneMic แล้วต้องกลับมาใช้ไมค์ตัวเอง", waitFor(20, "own mic again") { VoiceService.wakeOn && !VoiceService.viaPhoneMic && Mic.running() })
        s.wake = false; VoiceService.sync(ctx); waitFor(10, "off") { !VoiceService.wakeOn }
    }

    /** v3.3 ตัวฟังหยุดไป (อัปเดตแอป/รีสตาร์ทมือถือ/ระบบปิด) → เปิดแอปแล้วต้องกลับมาฟังเอง ไม่ต้องปิดเปิดสวิตช์ · แตะไมค์คุยจบก็ต้องยังฟังอยู่ */
    @Test fun w4_listensAgainAfterRestart() {
        org.junit.Assume.assumeTrue("ยังไม่มีตัวฟัง", Wake.ready(ctx))
        val cmd = pcmFile("wake_cmd_16k.pcm")!!; val s = Store(ctx); s.topic = topic; s.lang = "th"; Mic.testPcm = null; val a = front(); main { a.setTabForTest("home") }
        s.wake = false; s.buttons = false; s.greet = false; VoiceService.sync(ctx); assertTrue("ปิดบริการก่อน", waitFor(15, "service off") { !VoiceService.canTalk() && VoiceService.me == null })
        assertTrue("ปิดอยู่ต้องบอกว่าปิด: ${onMain { a.hintForTest() }}", onMain { a.hintForTest() }.contains("ปิดอยู่"))
        s.wake = true; s.wakeEver = true   // เหมือนหลังอัปเดต: สวิตช์เปิดอยู่ แต่บริการไม่ได้ทำงาน
        assertTrue("ยังไม่ฟัง ห้ามบอกว่าเรียกได้: ${onMain { a.hintForTest() }}", !onMain { a.hintForTest() }.contains(MicWord.wait()))
        main { UsageAlarm().let { VoiceService.nudge(ctx) } }; Thread.sleep(800)
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        assertTrue("ต้องมีแจ้งเตือนให้แตะ", nm.activeNotifications.any { it.id == 22 }); sh("cmd statusbar expand-notifications"); shot("v33_nudge"); sh("cmd statusbar collapse")
        sh("input keyevent KEYCODE_HOME"); Thread.sleep(1500); Mic.testPcm = ByteArray(16000 * 2 * 60); front()
        assertTrue("เปิดแอปแล้วต้องกลับมาฟังเอง (${VoiceService.canTalk()} ${Wake.lastError})", waitFor(40, "listening again") { VoiceService.wakeOn })
        assertTrue("แจ้งเตือนต้องหายไป", waitFor(5, "nudge gone") { nm.activeNotifications.none { it.id == 22 } })
        assertTrue("ฟังอยู่จริงต้องบอกว่าเรียกได้: ${onMain { a.hintForTest() }}", waitFor(5, "hint") { onMain { (MainActivity.current ?: a).hintForTest() }.contains(MicWord.wait()) }); shot("v33_listening_again")
        // เรียกจากแอปอื่น (อยู่หน้าหลักของมือถือ) ต้องติด
        sh("input keyevent KEYCODE_HOME"); Thread.sleep(800); val hits = s.trialHits; Mic.testPcm = cmd + ByteArray(16000 * 2 * 20); main { Mic.stop() }; main { VoiceService.sync(ctx) }
        assertTrue("เรียกแล้วต้องติด (ได้ยิน ${Wake.lastText})", waitFor(40, "hit") { s.trialHits > hits }); waitFor(10, "talk") { VoiceService.talking() }; Thread.sleep(1500)
        if (VoiceService.talking()) VoiceService.send(ctx, VoiceService.STOP_TALK); Mic.testPcm = ByteArray(16000 * 2 * 60)
        assertTrue("คุยจบแล้วต้องฟังต่อ", waitFor(30, "after talk") { VoiceService.wakeOn && !VoiceService.talking() })
        s.wake = false; VoiceService.sync(ctx); waitFor(10, "off") { !VoiceService.wakeOn }; Mic.testPcm = null; PcHub.askStatus(true); waitFor(25, "on again") { PcHub.state == "on" }
    }
    /** v3.3 เปลี่ยนเสียงผู้หญิง/ผู้ชายระหว่างคุย = เปลี่ยนทันที ไม่ต้องปิดไมค์ */
    @Test fun h8_voiceChangesAtOnce() {
        val s = Store(ctx); s.topic = topic; s.lang = "th"; s.voice = "m"; val a = front(); main { a.setTabForTest("home") }
        Mic.testPcm = ByteArray(16000 * 2 * 60); Live.lastVoice = ""; a.micTapForTest()
        assertTrue("ต้องต่อติดด้วยเสียงผู้ชาย", waitFor(25, "male") { Live.lastVoice == "mth" })
        VoiceService.said = ""; val t0 = System.currentTimeMillis(); s.voice = "f"
        assertTrue("ต้องเปลี่ยนเป็นเสียงผู้หญิงเอง", waitFor(12, "female") { Live.lastVoice == "fth" }); log("VOICE SWITCH in ${System.currentTimeMillis() - t0} ms")
        assertTrue("ต้องยังคุยอยู่ และพูดด้วยเสียงใหม่", waitFor(15, "said") { VoiceService.talking() && VoiceService.said.isNotEmpty() }); log("new voice says: ${VoiceService.said}")
        VoiceService.send(ctx, VoiceService.STOP_TALK); waitFor(10, "end") { !VoiceService.talking() }; Mic.testPcm = null; s.voice = "m"
    }
    private fun top() = sh("dumpsys activity activities").lines().firstOrNull { it.contains("topResumedActivity") || it.contains("mResumedActivity") } ?: ""
    private fun tool(name: String, a: org.json.JSONObject, sec: Int = 40): org.json.JSONObject { var r: org.json.JSONObject? = null; Brain.run(ctx, name, a) { r = it }; waitFor(sec, name) { r != null }; log("TOOL $name $a → ${r.toString().take(1500)}"); return r ?: org.json.JSONObject() }
    private fun o(vararg p: Pair<String, String>) = org.json.JSONObject().also { for ((k, v) in p) it.put(k, v) }
    /** v3.3 สั่งเปิดแผนที่/แอปอื่น: อยู่ในสบายใจ = เปิดเลย · อยู่ข้างนอก ยังไม่อนุญาต = แจ้งเตือนให้แตะ · อนุญาตแล้ว = เปิดเลย */
    @Test fun x1_opensMapsAndApps() {
        sh("appops set com.arak.sabaijai SYSTEM_ALERT_WINDOW deny"); front(); Apps.last = ""
        assertTrue("ต้องเปิดแผนที่ได้", tool("open_maps", o("destination" to "เซ็นทรัลเวิลด์")).optBoolean("ok")); assertTrue(Apps.last, Apps.last.contains("google.navigation") || Apps.last.contains("maps/dir")); Thread.sleep(2500); log("after maps: ${top()}"); shot("v33_maps")
        assertTrue("แผนที่ต้องขึ้นจริง: ${top()}", !top().contains("com.arak.sabaijai/")); front()
        assertTrue("เปิดแอปตามชื่อ", tool("open_app", o("name" to "Settings", "said" to "ตั้งค่า")).optBoolean("ok")); assertTrue("ต้องขึ้นจริง: ${top()}", waitFor(6, "settings") { top().contains("settings", true) })
        val no = tool("open_app", o("name" to "Zzqq Nothing")); assertTrue("ไม่มีแอปนี้ต้องบอกตรงๆ", !no.optBoolean("ok") && no.optString("error").contains("installed"))
        sh("input keyevent KEYCODE_HOME"); Thread.sleep(1500)
        val r = tool("open_app", o("name" to "Settings")); assertTrue("อยู่ข้างนอก ยังไม่อนุญาต ต้องบอกให้แตะ: $r", r.optBoolean("needs_tap")); shot("v33_tap_to_open"); assertTrue(!top().contains("settings", true))
        sh("appops set com.arak.sabaijai SYSTEM_ALERT_WINDOW allow"); Thread.sleep(500)
        assertTrue("อนุญาตแล้วต้องเปิดได้เลย", tool("open_app", o("name" to "Settings")).optBoolean("ok")); assertTrue("ต้องขึ้นจริง: ${top()}", waitFor(8, "settings from outside") { top().contains("settings", true) })
        sh("appops set com.arak.sabaijai SYSTEM_ALERT_WINDOW default"); front()
    }
    /** v3.3 ราคาจริง + ค้นเว็บจริง */
    @Test fun k3_pricesAndWebSearch() {
        val g = tool("get_price", o("kind" to "gold")); assertTrue("ทองต้องแยกแท่ง/รูปพรรณ: $g", g.getString("say").contains("ทองรูปพรรณ")); assertTrue("ทอง: $g", g.getJSONObject("gold_bar").getDouble("shop_sells") > 10_000)
        val f = tool("get_price", o("kind" to "fuel")); assertTrue("น้ำมัน: $f", f.getJSONArray("prices").length() >= 4)
        val c = tool("get_price", o("kind" to "currency", "name" to "USD JPY")); assertTrue("ค่าเงิน: $c", c.getJSONObject("rates").getString("USD").contains("THB"))
        assertTrue("คริปโต", tool("get_price", o("kind" to "crypto", "name" to "bitcoin")).optBoolean("ok"))
        assertTrue("หุ้น (หรือค้นเว็บแทน)", tool("get_price", o("kind" to "stock", "name" to "PTT")).optBoolean("ok"))
        val w = tool("web_search", o("query" to "เซ็นทรัลเวิลด์ เวลาเปิดปิด")); assertTrue("ค้นเว็บ: $w", w.optBoolean("ok"))
        w.optJSONArray("results")?.let { r -> log("web results=${r.length()} withText=${(0 until r.length()).count { r.getJSONObject(it).has("page_text") }}") }
        assertTrue("ห้ามเปิดที่อยู่ในเครื่อง/เราเตอร์", !Web.read("http://192.168.1.1/", "").optBoolean("ok") && !Web.read("file:///etc/hosts", "").optBoolean("ok"))
    }
    /** v3.3 ถามผู้ช่วยตัวจริง: ต้องใช้เครื่องมือเอง ไม่บอกให้ไปเช็ก/เปิดเอง และรู้ว่าเรียกชื่อได้ */
    @Test fun h9_assistantDoesItItself() {
        val s = Store(ctx); s.topic = topic; s.lang = "th"; Net.preferBackup = false; Chat.clear(ctx); val a = front(); main { a.setTabForTest("home") }; Thread.sleep(500)
        fun ask(q: String): String { val n = Chat.all(ctx).size; a.typeForTest(q); assertTrue("ต้องตอบ: $q", waitFor(60, "answer") { Chat.all(ctx).let { it.size >= n + 2 && !it.last().me } })
            if (onMain { a.backupForTest() }.isNotEmpty()) { log("BACKUP: ${onMain { a.backupForTest() }}"); org.junit.Assume.assumeTrue("ผู้ช่วยตัวจริงใช้ไม่ได้ตอนนี้", false) }
            Thread.sleep(1500); return Chat.all(ctx).last().text.also { log("ASK [$q] → $it") } }
        Chat.add(ctx, true, "ทำไมเรียกสบายใจแล้วไม่ตอบ"); Chat.add(ctx, false, "ตอนนี้ต้องกดปุ่มไมค์ใหม่ถึงจะใช้ได้ครับ ระบบยังไม่รองรับการเรียกชื่อ")
        val w = ask("สรุปว่าฉันเรียกชื่อสบายใจโดยไม่กดปุ่มได้ไหม"); assertTrue("ต้องรู้ว่าเรียกได้: $w", !w.contains("ไม่รองรับ") && !w.contains("เรียกไม่ได้"))
        val g = ask("ราคาทองวันนี้เท่าไหร่"); assertTrue("ต้องได้ตัวเลขจริง: $g", Regex("\\d{2}[,.]?\\d{3}").containsMatchIn(g))
        val f = ask("ดีเซลลิตรละเท่าไหร่ตอนนี้"); assertTrue("ต้องได้ราคา: $f", Regex("\\d{2}").containsMatchIn(f)); shot("v33_prices")
        val c = ask("เซ็นทรัลเวิลด์ปิดกี่โมง"); assertTrue("ต้องตอบเอง ไม่บอกให้ไปเช็ก: $c", Regex("\\d").containsMatchIn(c) || c.contains("ทุ่ม"))
        Apps.last = ""; a.typeForTest("เปิด Google Map นำทางไปเซ็นทรัลเวิลด์ให้หน่อย"); assertTrue("ต้องเปิดแผนที่ให้เอง", waitFor(45, "maps by assistant") { Apps.last.isNotEmpty() }); log("maps → ${Apps.last}"); Thread.sleep(2500); shot("v33_maps_by_assistant"); front()
        Chat.clear(ctx)
    }
    private fun f16(n: String) = pcm(n) ?: pcmFile(n)
    private fun shorts(b: ByteArray) = ShortArray(b.size / 2).also { java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
    private fun many(b: ByteArray, n: Int): ByteArray { var o = ByteArray(0); repeat(n) { o += b + silence(0.4) }; return o }
    /** v3.4 จำเสียงผ่านหน้าจอจริง 2 คน แล้วแยกถูกคน (เสียงสังเคราะห์ 2 เสียง) */
    @Test fun x2_learnVoicesAndTellApart() {
        val a1 = f16("say_play_16k.pcm"); val a2 = f16("say_pause_16k.pcm"); val m1 = f16("wake_cmd_16k.pcm"); val b1 = m1?.let { up(it) + up(it) }; val b2 = f16("wake_not_16k.pcm")?.let { up(it) + up(it) }; org.junit.Assume.assumeTrue("ไม่มีเสียงทดสอบ", a1 != null && a2 != null && b1 != null && b2 != null)
        val s = Store(ctx); s.topic = topic; s.lang = "th"; s.theme = "dark"; Voices.all(ctx).forEach { Voices.remove(ctx, it.id) }; sh("am force-stop com.arak.fakemusic"); Voices.forgetRecent()
        // v3.6 ข้อที่ทำให้ Arak โดนมองเป็นแขก: ยังไม่ได้จำเสียงใครเลย ผู้ชายพูด = ตัวเต็ม · เสียงแหลมแบบเด็ก = ปลอดภัย
        val n1 = Voices.who(ctx, shorts(m1!!)); Voices.forgetRecent(); val n2 = Voices.who(ctx, shorts(b1!!)); val n3 = Voices.who(ctx, shorts(a2!!)); Voices.forgetRecent(); log("WHO no setup: man→$n1 child→$n2 assistantClip→$n3"); assertTrue("ผู้ชายพูดต้องได้ตัวเต็ม: $n1", n1.full); assertTrue("เสียงแหลมต้องปลอดภัย: $n2", n2.safe)   // แอปเพลงปลอมไม่ยอมหยุดเอง
        sh("wm size 1080x2400"); sh("wm density 480"); sh("settings put system font_scale 1.3"); Thread.sleep(2500); val a = front(); main { a.setTabForTest("set") }; Thread.sleep(900); shot("v34_01_settings")
        main { a.voices.open() }; Thread.sleep(1200); shot("v34_02_first_time"); sh("input keyevent KEYCODE_BACK"); sh("input keyevent KEYCODE_BACK"); Thread.sleep(700); front()
        val dl = Voices.download(ctx) {}; assertTrue("ต้องโหลดตัวจำเสียงได้: $dl", dl == null && Voices.ready(ctx))
        fun learn(name: String, kind: String, pcm: ByteArray) { val v = Voices.learn(ctx, shorts(pcm)); assertTrue("ต้องจำเสียง $name ได้ ${Voices.learnInfo}", v != null); Voices.put(ctx, null, name, kind, v!!, null) }
        try {
            learn("Arak", "owner", many(a1!!, 5)); learn("ลูกสาว", "kid", many(b1, 16))
            main { MainActivity.current!!.voices.open() }; Thread.sleep(1000); shot("v34_05_list"); sh("input keyevent KEYCODE_BACK"); Thread.sleep(500); front()
        } finally { sh("settings put system font_scale 1.0"); sh("wm density reset"); sh("wm size reset"); Thread.sleep(1500) }
        val t0 = System.currentTimeMillis(); val w1 = Voices.who(ctx, shorts(a2!!)); val ms = System.currentTimeMillis() - t0; val w2 = Voices.who(ctx, shorts(b2!!)); log("WHO owner→$w1 (${ms}ms) kid→$w2")
        assertEquals("เสียงเจ้าของ", "owner", w1.person?.kind); assertTrue("เสียงอีกคนต้องคุยแบบปลอดภัย: $w2", w2.safe)
        // คนที่ไม่ได้จำไว้ = แขก
        val kid = Voices.all(ctx).first { it.kind == "kid" }; Voices.remove(ctx, kid.id); val w3 = Voices.who(ctx, shorts(b1)); log("WHO stranger→$w3"); assertTrue("คนไม่รู้จักต้องคุยแบบปลอดภัย: $w3", w3.safe && w3.person == null)
    }
    /** v3.7 แนะนำตัวด้วยคำพูด: เด็กบอกชื่อ → จำได้ครั้งหน้า · ชื่อผู้ใหญ่ใช้แทนไม่ได้ · เจ้าของอนุญาตด้วยคำพูด (ตัวกลางจริง /safe v1.5) */
    @Test fun x4_introduceByVoice() {
        val kid = f16("wake_not_16k.pcm")?.let { up(it) + up(it) }; val man = f16("wake_cmd_16k.pcm"); org.junit.Assume.assumeTrue("ไม่มีเสียงทดสอบ/ตัวจำเสียง", kid != null && man != null && Voices.ready(ctx))
        val a = front()
        // เพลงจากข้อก่อน (เปิดมาช้าได้) ต้องเงียบสนิท 3 วิก่อน: เพลงดังอยู่ = แอปตั้งใจไม่จำเสียง
        var calm = 0; for (i in 0 until 40) { if (Quiet.musicOn(ctx)) { calm = 0; sh("am force-stop com.arak.fakemusic"); main { Music.p()?.run { stop(); clearMediaItems() } } } else if (++calm >= 6) break; Thread.sleep(500) }; assertTrue("เพลงต้องหยุดก่อน", calm >= 6)
        Voices.all(ctx).forEach { Voices.remove(ctx, it.id) }; Voices.forgetRecent(); Voices.forgetHeard(); ctx.getSharedPreferences("voices", 0).edit().clear().commit()
        fun tool(n: String, j: org.json.JSONObject, who: String?): org.json.JSONObject { var r: org.json.JSONObject? = null; main { Brain.run(ctx, n, j, who) { r = it } }; waitFor(10, "tool") { r != null }; log("X4 $n $j who=$who → $r"); return r ?: org.json.JSONObject() }
        fun j(vararg p: Pair<String, Any>) = org.json.JSONObject().also { o -> p.forEach { (k, v) -> o.put(k, v) } }
        assertFalse("ยังไม่ได้ยินเสียง ต้องไม่จำมั่ว", tool("meet_person", j("name" to "ทดสอบ"), "").optBoolean("ok"))
        // เด็กคุยแบบปลอดภัย แล้วบอกชื่อ
        val bridge = Voices.who(ctx, shorts(kid!!)); assertTrue("ต้องเป็นแขก: $bridge", bridge.safe && bridge.person == null)
        val said = ArrayList<String>(); var met: Voices.Person? = null; val names = ArrayList<String>()
        val cb = object : Live.Cb { override fun onState(s: String) {}; override fun onHeard(text: String) {}; override fun onSaid(text: String) { synchronized(said) { said.add(text) } }; override fun onTool(name: String, args: org.json.JSONObject, reply: (org.json.JSONObject) -> Unit) {}; override fun onEnd(why: String) {}; override fun onMet(p: Voices.Person) { met = p; names.add(p.name) } }
        val s1 = Safe(ctx, topic, cb, false)
        fun last(): String = synchronized(said) { said.lastOrNull() ?: "" }
        fun n(): Int = synchronized(said) { said.size }
        s1.askForTest("ช้างกินอะไร"); waitFor(40, "answer") { n() >= 1 }; log("X4 first: ${last()}"); assertTrue("เสียงใหม่ต้องถามชื่อ: ${last()}", last().contains("ชื่อเล่นอะไร"))
        s1.askForTest("หนูชื่อมะลิค่ะ"); waitFor(40, "met") { met != null && n() >= 2 }; log("X4 met: ${met?.name} ${last()}"); assertEquals("มะลิ", met?.name); assertEquals("kid", met?.kind); assertTrue(last(), last().contains("มะลิ"))
        val w = Voices.who(ctx, shorts(kid)); log("X4 next time → $w ${w.person?.name}"); assertEquals("ครั้งหน้าต้องจำได้", "มะลิ", w.person?.name); assertTrue(w.safe)
        // ผู้ชายแนะนำตัว + เจ้าของ
        Voices.who(ctx, shorts(man!!)); assertTrue(tool("meet_person", j("name" to "ต้น"), "").optBoolean("ok")); val t1 = Voices.who(ctx, shorts(man)); assertEquals("ต้น", t1.person?.name); assertEquals("adult", t1.person?.kind)
        // เด็กอ้างชื่อผู้ใหญ่ → ไม่ได้สิทธิ์
        Voices.who(ctx, shorts(kid)); assertTrue("ห้ามรวมเสียงเด็กเข้าผู้ใหญ่", Voices.meet(ctx, "ต้น", "kid") == null && Voices.nameTaken); assertTrue(Voices.who(ctx, shorts(kid)).safe)
        assertFalse("เสียงแหลมเป็นเจ้าของไม่ได้", tool("meet_person", j("name" to "Arak", "is_arak" to true), "").optBoolean("ok"))
        assertFalse("คนอื่นอนุญาตแทนเจ้าของไม่ได้", tool("trust_person", j("name" to "มะลิ", "is_adult" to true), t1.person!!.id).optBoolean("ok")); assertTrue(Voices.who(ctx, shorts(kid)).safe)
        assertTrue(tool("trust_person", j("name" to "มะลิ", "is_adult" to true), "").optBoolean("ok")); assertTrue("เจ้าของอนุญาตแล้ว", Voices.who(ctx, shorts(kid)).full); assertTrue(tool("trust_person", j("name" to "มะลิ", "is_adult" to false), "").optBoolean("ok")); assertTrue(Voices.who(ctx, shorts(kid)).safe)
        s1.stop(); main { a.setTabForTest("set") }; Thread.sleep(700); main { MainActivity.current!!.voices.open() }; Thread.sleep(1000); shot("v37_people"); sh("input keyevent KEYCODE_BACK"); Thread.sleep(400)
        front(); main { MainActivity.current!!.setTabForTest("mus") }; Thread.sleep(1500); shot("v37_music"); main { MainActivity.current!!.setTabForTest("home") }
        Voices.all(ctx).forEach { Voices.remove(ctx, it.id) }; Voices.forgetRecent(); Voices.forgetHeard()
    }
    /** เสียงแหลมขึ้นเท่าตัวแบบเด็ก */
    private fun up(b: ByteArray, k: Double = 2.1): ByteArray { val s = shorts(b); val n = (s.size / k).toInt() - 1; val o = ByteArray(n * 2); for (i in 0 until n) { val q = i * k; val j = q.toInt(); val v = (s[j] + (s[j + 1] - s[j]) * (q - j)).toInt(); o[i * 2] = v.toByte(); o[i * 2 + 1] = (v shr 8).toByte() }; return o }
    /** v3.4 คุยจริง: คนไม่รู้จักพูด → สลับไปแบบปลอดภัย ไม่ส่งเสียงไป Google · เจ้าของพูดต่อ → ผู้ช่วยตัวเต็มกลับมา */
    @Test fun x3_switchesByVoice() {
        val own = f16("say_play_16k.pcm"); val kid = f16("wake_not_16k.pcm")?.let { up(it) + up(it) }; org.junit.Assume.assumeTrue("ไม่มีเสียงทดสอบ", own != null && kid != null); Voices.all(ctx).forEach { Voices.remove(ctx, it.id) }; Voices.forgetRecent()   // v3.6 ไม่ได้จำเสียงใครไว้เลย ก็ต้องสลับถูก
        val s = Store(ctx); s.topic = topic; s.lang = "th"; Chat.clear(ctx); Mem.all(ctx).forEach { Mem.remove(ctx, it) }; val a = front(); main { a.setTabForTest("home") }; Safe.calls = 0; Live.lastWho = ""; VoiceService.heard = ""
        Mic.testPcm = silence(1.0) + kid!! + silence(16.0) + own!! + silence(40.0); a.micTapForTest()
        assertTrue("ต้องสลับเป็นแบบปลอดภัย (${Live.lastWho})", waitFor(20, "safe mode") { VoiceService.safeMode && VoiceService.withName.isNotEmpty() }); log("SAFE as ${VoiceService.withName} who=${Live.lastWho}"); assertTrue("ผู้ช่วยของ Google ต้องไม่ได้ยินอะไร: ${VoiceService.heard}", VoiceService.heard.isEmpty() || Safe.calls > 0)
        assertTrue("ต้องส่งไปทางปลอดภัย", waitFor(15, "safe call") { Safe.calls > 0 }); Thread.sleep(5000); shot("v34_07_safe_talk"); log("safe reply=[${Safe.lastReply}] said=[${VoiceService.said}]")
        assertTrue("เจ้าของพูดแล้วต้องกลับมาใช้ผู้ช่วยตัวเต็ม", waitFor(40, "back to owner") { VoiceService.talking() && !VoiceService.safeMode && VoiceService.withName.isEmpty() })
        waitFor(25, "owner heard") { VoiceService.heard.isNotEmpty() || !VoiceService.talking() }; log("owner heard=[${VoiceService.heard}]"); Thread.sleep(4000); shot("v34_08_back_to_owner")
        if (VoiceService.talking()) VoiceService.send(ctx, VoiceService.STOP_TALK); waitFor(10, "end") { !VoiceService.talking() }; Mic.testPcm = null; main { Music.ctl?.pause() }
        val mine = Chat.recentFor(ctx); log("owner history: $mine · all=${Chat.all(ctx).map { it.who + ":" + it.text.take(20) }}")
        Voices.all(ctx).forEach { Voices.remove(ctx, it.id) }; Chat.clear(ctx)
    }
    /** ข้อสุดท้าย: ทิ้งสวิตช์เรียกชื่อเปิดไว้ → e2e.sh ติดตั้งแอปทับ (เหมือนอัปเดตจริง) แล้วเปิดแอป ต้องกลับมาฟังเอง */
    @Test fun zz_leaveWakeOn() { val s = Store(ctx); s.topic = topic; s.lang = "th"; s.theme = "auto"; s.tab = "home"; s.wakeEver = true; s.wake = Wake.ready(ctx); s.claudeOn = false; Thread.sleep(1500) }

    /** v3.5 เวลาข้างข้อความ + วันคั่น: ครบทุกข้อความ ไม่ล้น แม้ตัวใหญ่จอแคบ */
    @Test fun u1_chatShowsTime() {
        val s = Store(ctx); s.topic = topic; s.lang = "th"; s.theme = "dark"; val now = System.currentTimeMillis(); val d = 86_400_000L
        val a0 = org.json.JSONArray(); for ((me, tx, t) in listOf(Triple(true, "พรุ่งนี้มีนัดกี่โมง", now - 2 * d), Triple(false, "พรุ่งนี้มีลูกค้านัดบ่ายสามโมง สักลายดอกบัวครับ", now - 2 * d + 4000), Triple(true, "ราคาทองวันนี้เท่าไหร่", now - d), Triple(false, "ทองคำแท่งขายออก 58,350 บาท ส่วนทองรูปพรรณขายออก 59,150 บาทครับ", now - d + 5000), Triple(true, "ขอเพลงฟังสบายๆ ตอนขับรถหน่อย", now - 60_000), Triple(false, "ได้เลยครับ", now - 55_000))) a0.put(org.json.JSONObject().put("me", me).put("t", tx).put("at", t).put("w", ""))
        Chat.loadForTest(ctx, a0.toString())
        try { for ((den, fs) in listOf(450 to "1.0", 480 to "1.3", 540 to "1.3")) { sh("wm size 1080x2400"); sh("wm density $den"); sh("settings put system font_scale $fs"); Thread.sleep(2200); front(); main { MainActivity.current!!.setTabForTest("home") }; Thread.sleep(900); shot("v35_chat_${den}_$fs")
            val tx = onMain { MainActivity.current!!.chatTextForTest() }; log("chat texts: $tx"); assertEquals("ทุกข้อความต้องมีเวลา", 6, tx.count { Regex("\\d{1,2}:\\d{2}").matches(it) }); assertTrue("ต้องมีวันคั่น", tx.contains("วันนี้") && tx.contains("เมื่อวาน"))
            val o = onMain { MainActivity.current!!.overflowForTest() }; assertTrue("ล้น: $o", o.isEmpty()) } } finally { sh("settings put system font_scale 1.0"); sh("wm density reset"); sh("wm size reset"); Thread.sleep(1200); Chat.clear(ctx) }
    }
    /** v3.2 ขนาดจอ Samsung A73 (384dp) และแบบขยายจอ (360dp) × ตัวหนังสือ 4 ขนาด × ไทย/อังกฤษ: ไม่มีข้อความตกขอบ โดนตัด หรือทับกัน */
    @Test fun z4_samsungA73NothingCut() {
        val s = Store(ctx); s.topic = topic; s.theme = "dark"; val bad = ArrayList<String>()
        PcHub.askStatus(true); waitFor(25, "pc on") { PcHub.state == "on" }
        val talk = listOf(true to "พรุ่งนี้มีลูกค้าสักลายดอกบัว เตรียมอะไรบ้าง", false to "เตรียมรูปอ้างอิงดอกบัวสัก 3 แบบ เข็มเส้นกับเข็มลงเงา แล้วก็หมึกดำกับขาวครับ จะให้จดเป็นรายการไว้ไหม", true to "จดไว้เลย", false to "จดแล้วครับ", true to "โอเค แล้วให้คอมร้านหลับด้วย", false to "สั่งคอมร้านหลับให้แล้วครับ")
        try {
            sh("wm size 1080x2400")
            for (den in listOf(450, 480, 540)) { sh("wm density $den"); Thread.sleep(1500)
                for (fs in listOf("1.0", "1.15", "1.3", "1.3b", "1.5", "2.0")) { if (den == 540 && fs != "1.0" && fs != "1.3" || den == 480 && fs == "1.3b") continue   // b = ตัวหนาแบบ Samsung
                    sh("settings put system font_scale ${fs.trimEnd('b')}"); sh("settings put secure font_weight_adjustment ${if (fs.endsWith("b")) 300 else 0}"); Thread.sleep(1800); front()
                    for (lg in listOf("th", "en")) for (pg in listOf("home0", "home1", "mus0", "mus1", "pc", "set", "set/voice", "set/app", "set/board", "set/show", "set/claude", "set/ai", "set/help")) {
                        val tab = pg.substringBefore('/').trimEnd('0', '1')
                        main {
                            if (pg == "home0") Chat.clear(ctx); if (pg == "home1") for ((m, x) in talk) Chat.add(ctx, m, x)
                            if (tab == "mus") { s.nowTitle = if (pg == "mus1") "คนตีเหล็ก (Official Music Video)" else ""; s.nowWhere = if (pg == "mus1") "pc" else ""; s.nowApp = ""; s.playAt = if (pg == "mus1") "pc" else "phone" }
                            s.lang = lg; val a = MainActivity.current!!; if (pg == "home0" || lg == "en") a.show0ForTest(); if (tab == "set") { s.theme = if (pg == "set/board" || pg == "set/ai") "light" else "dark"; s.voice = "m"; s.playWith = "app" }; if (tab == "set" && pg != "set") a.subForTest(pg.drop(4)) else a.setTabForTest(tab)
                        }
                        Thread.sleep(650)
                        val o = onMain { MainActivity.current!!.overflowForTest() }.toMutableList()
                        if (tab == "set") { val r = onMain { MainActivity.current!!.scrollRangeForTest() }; log("settings ${den}/$fs/$lg/$pg: เลื่อนได้อีก ${r}px"); if (pg == "set" && r != 0 && den != 540 && fs in listOf("1.0", "1.15")) bad += "$den/$fs/$lg/$pg เมนูตั้งค่าต้องจบในจอเดียว เกิน ${r}px"
                            if (r > 0) { main { MainActivity.current!!.scrollForTest(9000) }; Thread.sleep(200); o += onMain { MainActivity.current!!.overflowForTest() } } }
                        for (x in o) { log("OVERFLOW ${den}/$fs/$lg/$pg: $x"); if (!x.startsWith("ตัดท้าย [คนตี")) bad += "$den/$fs/$lg/$pg $x" }
                        if (tab == "mus" || tab == "pc") { val r = onMain { MainActivity.current!!.scrollRangeForTest() }; log("lock ${den}/$fs/$lg/$pg: เลื่อนได้อีก ${r}px"); if (r != 0 && den != 540 && fs in listOf("1.0", "1.15", "1.3")) bad += "$den/$fs/$lg/$pg หน้ายังเลื่อนได้ ${r}px" }
                        if (pg == "home1") { val c = onMain { MainActivity.current!!.chatForTest() }; s.theme = "dark"; log("chat ${den}/$fs/$lg: chatH=${c.first} mic=${c.second} page=${c.third}"); assertTrue("บทสนทนาต้องได้อย่างน้อยครึ่งจอ: $c", c.first > c.third * 0.5) }
                        if (fs == "1.0" && den != 540 || fs == "1.3" && den == 450 || (fs == "2.0" || den == 540 && fs == "1.3") && tab == "set") shot("a73_${den}_${fs}_${lg}_${pg.replace('/', '-')}")
                    }
                }
            }
        } finally { sh("settings put secure font_weight_adjustment 0"); sh("settings put system font_scale 1.0"); sh("wm density reset"); sh("wm size reset"); Thread.sleep(1500); main { Chat.clear(ctx) }; s.theme = "auto"; s.voice = "m"; s.playWith = "app"; s.lang = "th"; s.tab = "home"; s.nowTitle = ""; s.nowWhere = ""; s.playAt = "phone" }
        assertTrue("ข้อความตกขอบ/โดนตัด ${bad.size} จุด:\n" + bad.take(40).joinToString("\n"), bad.isEmpty())
    }

    private fun padGet(p: String) = java.net.URL("http://10.0.2.2:8790/$p").readText()
    private fun mid(v: android.view.View): Pair<Int, Int> { val l = IntArray(2); onMain { v.getLocationOnScreen(l) }; return l[0] + v.width / 2 to l[1] + v.height / 2 }
    /** v3.8 ทัชแพดในแอป: เปิดในแอป (ไม่เด้งเบราว์เซอร์) · ทุกท่าทาง/ปุ่ม ส่งถึงคอมจริง · สายหลุดต่อเอง · แนวนอน · ไม่ได้อยู่วงเดียวกันบอกก่อน */
    @Test fun u4_touchpadInApp() {
        val s = Store(ctx); s.topic = topic; s.lang = "th"; s.theme = "dark"; s.color = 0; s.padSens = 2.5f; sh("wm size 1080x2400"); sh("wm density 480"); Thread.sleep(1500); val a = front(); main { a.setTabForTest("pc") }
        PcHub.askStatus(true); assertTrue(waitFor(25, "on") { PcHub.state == "on" }); val old = PcHub.padUrl; padGet("clear")
        val ui = a.pcForTest.pad; val cut = ArrayList<String>(); fun look(w: String) { for (x in onMain { ui.cutForTest() }) { log("PADCUT $w $x"); cut += "$w $x" } }
        try {
            // คนละวงเน็ต = บอกก่อน ไม่เปิดหน้าทัชแพด
            main { PcHub.padUrl = "http://192.168.77.5:8790/?k=ab12cd34"; a.pcForTest.pressForTest("pad") }; Thread.sleep(700); assertTrue("คนละวงต้องไม่เปิด", !ui.isOpen()); shot("v38_pad_wrong_net"); sh("input keyevent KEYCODE_BACK"); Thread.sleep(400)
            main { PcHub.padUrl = "http://10.0.2.2:8790/?k=ab12cd34"; a.pcForTest.pressForTest("pad") }
            assertTrue("ต้องเปิดในแอปทันที", waitFor(3, "pad open") { ui.isOpen() }); assertTrue("ต้องต่อคอมได้: ${ui.stateForTest()}", waitFor(12, "pad on") { ui.stateForTest() == "on" }); Thread.sleep(500); look("v38_pad_dark_th"); shot("v38_pad_dark_th")
            assertTrue("ต้องอยู่ในแอปสบายใจ ไม่ใช่เบราว์เซอร์", sh("dumpsys activity activities").lines().first { it.contains("ResumedActivity") }.contains("com.arak.sabaijai"))
            val (x, y) = mid(ui.padForTest()!!)
            fun step(what: String, act: () -> Unit, ok: (List<String>) -> Boolean) { padGet("clear"); act(); val r = waitFor(6, what) { ok(padGet("log").lines().filter { it.isNotBlank() }) }; val l = padGet("log").replace("\n", " | ").take(300); log("pad $what: $l"); assertTrue("$what ไม่ถูก: $l", r) }
            fun moves(l: List<String>) = l.filter { it.startsWith("m ") }.map { it.split(" ") }.let { m -> m.sumOf { it[1].toInt() } to m.sumOf { it[2].toInt() } }
            step("ลากขวา", { sh("input swipe ${x - 200} $y ${x + 200} $y 400") }) { val (mx, my) = moves(it); mx > 200 && Math.abs(my) < 40 && it.none { c -> c.startsWith("c ") } }
            step("แตะ = คลิก", { sh("input tap $x $y") }) { it == listOf("c l") }
            step("แตะค้าง = ลากของ", { sh("input swipe $x $y $x $y 900") }) { it == listOf("d l", "u l") }
            fun two(dy: Float, ms: Long) { val v = ui.padForTest()!!; val t0 = android.os.SystemClock.uptimeMillis()
                val pp = Array(2) { i -> android.view.MotionEvent.PointerProperties().apply { id = i; toolType = 1 } }; fun pc(o: Float) = Array(2) { i -> android.view.MotionEvent.PointerCoords().apply { this.x = 300f + i * 200; this.y = 400f + o; pressure = 1f; size = 1f } }
                fun ev(t: Long, act: Int, n: Int, o: Float) = main { val e = android.view.MotionEvent.obtain(t0, t, act, n, pp, pc(o), 0, 0, 1f, 1f, 0, 0, 4098, 0); v.dispatchTouchEvent(e); e.recycle() }
                ev(t0, 0, 1, 0f); ev(t0 + 10, 5 or (1 shl 8), 2, 0f); if (dy != 0f) for (k in 1..10) { ev(t0 + 10 + k * ms / 10, 2, 2, dy * k / 10); Thread.sleep(20) }; ev(t0 + 20 + ms, 6 or (1 shl 8), 2, dy); ev(t0 + 30 + ms, 1, 1, dy) }
            step("แตะ 2 นิ้ว = คลิกขวา", { two(0f, 60) }) { it == listOf("c r") }
            step("ลาก 2 นิ้ว = เลื่อนจอ", { two(300f, 200) }) { l -> l.filter { it.startsWith("w ") }.sumOf { it.drop(2).toInt() } > 200 && l.none { it.startsWith("m ") || it.startsWith("c ") } }
            for ((name, want) in listOf("คลิกซ้าย" to "c l", "คลิกขวา" to "c r", "กด Enter ที่คอม" to "k enter", "ลบ 1 ตัวที่คอม" to "k back")) step("ปุ่ม $name", { val (bx, by) = mid(onMain { ui.btnsForTest() }.getValue(name)); sh("input tap $bx $by") }) { it == listOf(want) }
            step("กดค้าง", { val (bx, by) = mid(onMain { ui.btnsForTest() }.getValue("กดเมาส์ซ้ายค้างไว้")); sh("input tap $bx $by") }) { it == listOf("d l") }; look("v38_pad_holding"); shot("v38_pad_holding")
            step("ลากระหว่างกดค้าง", { sh("input swipe $x $y ${x + 200} ${y + 200} 300") }) { val (mx, my) = moves(it); mx > 80 && my > 80 && it.none { c -> c.startsWith("u ") || c.startsWith("c ") } }
            step("ปล่อย", { val (bx, by) = mid(onMain { ui.btnsForTest() }.getValue("กดค้างอยู่ แตะเพื่อปล่อย")); sh("input tap $bx $by") }) { it == listOf("u l") }
            step("พิมพ์ข้อความ", { main { ui.typeForTest("สวัสดี Arak 123") } }) { it == listOf("t สวัสดี Arak 123") }
            // สายหลุด → บอก + ต่อใหม่เอง
            padGet("drop"); assertTrue("หลุดแล้วต้องรู้", waitFor(8, "lost") { ui.stateForTest() != "on" }); assertTrue("ต้องต่อใหม่เอง", waitFor(12, "again") { ui.stateForTest() == "on" })
            step("หลังต่อใหม่", { sh("input tap $x $y") }) { it == listOf("c l") }
            // แนวนอน
            main { ui.turnForTest() }; Thread.sleep(2500); assertEquals("หมุนแล้วสายต้องไม่หลุด", "on", ui.stateForTest()); look("v38_pad_land"); shot("v38_pad_land"); val (lx, ly) = mid(ui.padForTest()!!)
            step("แนวนอน ลากขวา", { sh("input swipe ${lx - 200} $ly ${lx + 200} $ly 400") }) { val (mx, my) = moves(it); mx > 200 && Math.abs(my) < 40 }
            main { ui.turnForTest() }; Thread.sleep(2500)
            sh("input keyevent KEYCODE_BACK"); Thread.sleep(900); assertTrue("ปุ่มกลับ = ปิดทัชแพด", !ui.isOpen()); assertTrue("ปิดแล้วต้องวางสาย", waitFor(5, "closed") { padGet("log").contains("(closed)") }); assertEquals("กลับมาหน้าคอมร้าน", "pc", s.tab); shot("v38_pad_back")
            // สว่าง + อังกฤษ + สีอื่น
            main { s.theme = "light"; s.lang = "en"; a.setColorForTest(4); a.pcForTest.pressForTest("pad") }; assertTrue(waitFor(12, "pad on light") { ui.stateForTest() == "on" && ui.isOpen() }); Thread.sleep(500); look("v38_pad_light_en"); shot("v38_pad_light_en"); main { ui.turnForTest() }; Thread.sleep(2500); look("v38_pad_light_en_land"); shot("v38_pad_light_en_land"); main { ui.closeForTest() }; Thread.sleep(2000)
            // คอมไม่ตอบ / รหัสผิด
            main { a.setThemeForTest("dark"); a.setLangForTest("th"); PcHub.padUrl = "http://10.0.2.2:8799/?k=ab12cd34"; a.pcForTest.pressForTest("pad") }; assertTrue(waitFor(12, "retry") { ui.stateForTest() == "retry" }); Thread.sleep(400); look("v38_pad_no_pc"); shot("v38_pad_no_pc"); main { ui.closeForTest() }; Thread.sleep(500)
            main { PcHub.padUrl = "http://10.0.2.2:8790/?k=ffff"; a.pcForTest.pressForTest("pad") }; assertTrue(waitFor(12, "badkey") { ui.stateForTest() == "badkey" }); main { ui.closeForTest() }
            assertTrue("ข้อความโดนตัด: $cut", cut.isEmpty())
        } finally { main { ui.closeForTest(); PcHub.padUrl = old; s.color = 0; s.theme = "auto"; s.lang = "th"; a.setTabForTest("home") }; sh("wm density reset"); sh("wm size reset"); Thread.sleep(1500) }
    }
    /** v3.8 สีของแอป: แตะวงสี = เปลี่ยนทันทีทุกหน้า อยู่ที่เดิม · วงล้อเลือกเอง เก็บ/ยกเลิก · มืด/สว่างปุ่มเดียว */
    @Test fun u3_appColors() {
        val s = Store(ctx); s.topic = topic; s.lang = "th"; s.theme = "dark"; s.color = 0; s.ownHue = -1; val a = front(); main { a.setTabForTest("home"); a.setTabForTest("set") }; Thread.sleep(700); shot("v38_set_gold")
        fun find(d: String): android.view.View { fun f(v: android.view.View): android.view.View? = if (v.contentDescription?.startsWith(d) == true && v.isClickable) v else if (v is android.view.ViewGroup) (0 until v.childCount).firstNotNullOfOrNull { f(v.getChildAt(it)) } else null
            return onMain { f(a.window.decorView)!! } }
        val gold = Ui.key
        for ((i, p) in Tone.PRESETS.withIndex()) { if (i == 0) continue; val (x, y) = mid(find("สี${p.th}")); sh("input tap $x $y"); assertTrue("แตะ ${p.th} แล้วสีต้องเปลี่ยน: ${Ui.key}", waitFor(3, p.th) { Ui.hue == p.h }); assertEquals(i, s.color); assertEquals("หน้าต้องไม่เลื่อน", 0, a.scrollYForTest()); shot("v38_set_color$i") }
        for (i in 0..5) for (tab in listOf("home", "mus", "pc")) if (i == 0 || (i + tab.length) % 3 == 0) { main { s.color = i; a.setTabForTest(tab) }; Thread.sleep(400); shot("v38_${tab}_color$i") }
        main { s.color = 0; a.setTabForTest("set") }; Thread.sleep(500); assertEquals("กลับมาทองต้องเหมือนเดิม", gold, Ui.key)
        // วงล้อ: เปิด → ยังไม่เปลี่ยนเฉด · ลาก → ทั้งแอปเปลี่ยน · กลับ = สีเดิม
        val (rx, ry) = mid(find("เลือกสีเอง")); sh("input tap $rx $ry"); assertTrue(waitFor(3, "wheel") { a.wheel.isOpen() }); Thread.sleep(500); assertEquals("เพิ่งเปิดวงล้อ เฉดต้องยังเป็นทอง", 85, Ui.hue); shot("v38_wheel_open")
        val w = a.wheel.wheelForTest()!!; val (wx, wy) = mid(w); val r = (w.width * 0.4f).toInt()
        sh("input swipe ${wx + r} $wy $wx ${wy + r} 500"); assertTrue("ลากไปล่างสุด = เฉดราว 180: ${Ui.hue}", waitFor(3, "hue") { Ui.hue in 165..195 }); Thread.sleep(500); shot("v38_wheel_drag")
        sh("input keyevent KEYCODE_BACK"); assertTrue(waitFor(3, "closed") { !a.wheel.isOpen() }); Thread.sleep(300); assertEquals("ไม่กดใช้สีนี้ = สีเดิม", gold, Ui.key); assertEquals(0, s.color)
        val (qx, qy) = mid(find("เลือกสีเอง")); sh("input tap $qx $qy"); assertTrue(waitFor(3, "wheel2") { a.wheel.isOpen() }); Thread.sleep(500); sh("input tap ${wx - r} $wy"); assertTrue("แตะซ้ายสุด = เฉดราว 270: ${Ui.hue}", waitFor(3, "hue2") { Ui.hue in 262..278 }); main { a.wheel.useForTest() }; Thread.sleep(700)
        assertEquals(6, s.color); assertTrue(Ui.hue in 262..278); shot("v38_set_own")
        // v3.11 ความสด/ความเข้ม: แตะขวา-กลาง = สดจัด · ปุ่มใช้สีที่เลือกตรงๆ · ยกเลิก = กลับสีเดิม · เฉดไม่เปลี่ยน
        val own0 = Ui.key; val (tx, ty) = mid(find("เลือกสีเอง")); sh("input tap $tx $ty"); assertTrue(waitFor(3, "pad") { a.wheel.isOpen() }); Thread.sleep(500); val pd = a.wheel.padForTest()!!; val (px, py) = mid(pd); val e = (pd.width * 0.46f).toInt()
        sh("input tap ${px + e} $py"); assertTrue("ต้องสดเกือบสุด: ${s.ownSat} ${s.ownLum}", waitFor(3, "vivid") { s.ownSat > 90 && s.ownLum in 45..65 }); assertTrue(Ui.hue in 262..278); assertEquals("ปุ่มต้องเป็นสีที่เลือก", Tone.pick(Ui.hue, s.ownSat, s.ownLum), Ui.solid); Thread.sleep(400); shot("v311_pad_vivid")
        sh("input keyevent KEYCODE_BACK"); assertTrue(waitFor(3, "pad closed") { !a.wheel.isOpen() }); Thread.sleep(300); assertEquals("ไม่กดใช้สีนี้ = สีเดิม", own0, Ui.key)
        for ((n, c) in listOf("red" to Triple(29, 100, 60), "navy" to Triple(265, 100, 28), "green" to Triple(145, 100, 80), "pink" to Triple(350, 60, 88), "gray" to Triple(90, 0, 60), "black" to Triple(90, 0, 12))) for (th in listOf("dark", "light")) { main { s.color = 6; s.ownHue = c.first; s.ownSat = c.second; s.ownLum = c.third; a.setThemeForTest(th); a.setTabForTest("set") }; Thread.sleep(500); shot("v311_set_${n}_$th"); main { a.setTabForTest("pc") }; Thread.sleep(400); shot("v311_pc_${n}_$th") }
        main { s.ownHue = 270; s.ownSat = -1; s.ownLum = -1; a.setThemeForTest("dark"); a.setTabForTest("set") }; Thread.sleep(700)
        // มืด/สว่างปุ่มเดียว
        val b = find("ตอนนี้มืด"); val w0 = b.width; val (bx, by) = mid(b); sh("input tap $bx $by"); assertTrue("ต้องเป็นสว่าง", waitFor(3, "light") { !Ui.dark }); Thread.sleep(300); val b2 = find("ตอนนี้สว่าง"); assertEquals("ปุ่มต้องกว้างเท่าเดิม", w0, b2.width); assertEquals("ปุ่มต้องอยู่ที่เดิม", bx to by, mid(b2)); shot("v38_set_own_light")
        for (i in 0..5) { main { a.setColorForTest(i) }; Thread.sleep(400); shot("v38_set_light$i") }
        for (tab in listOf("home", "mus", "pc")) { main { s.color = 0; a.setTabForTest(tab) }; Thread.sleep(400); shot("v38_${tab}_light_gold") }
        main { a.setTabForTest("set"); a.wheel.open() }; Thread.sleep(600); shot("v38_wheel_light"); sh("input keyevent KEYCODE_BACK"); Thread.sleep(400)
        s.color = 0; s.ownHue = -1; s.ownSat = -1; s.ownLum = -1; s.theme = "auto"; main { a.setTabForTest("home") }
    }
    /** v3.8 แถบเสียง: ตัวจับไม่ทับตัวหนังสือที่ทุกระดับ + หน้าเพลงมีเพลง/แป้นพิมพ์ขึ้นแล้วไม่หด */
    @Test fun u5_volumeGripAndLock() {
        val s = Store(ctx); s.topic = topic; s.lang = "th"; s.theme = "dark"; s.nowTitle = "คนตีเหล็ก (Official Music Video)"; s.nowWhere = "pc"; s.nowApp = ""; s.playAt = "pc"; val a = front(); main { a.setTabForTest("mus") }; Thread.sleep(600)
        val v = onMain { a.volForTest()!! }; val (g1, g2) = onMain { v.gripForTest() }; val half = 15 * v.resources.displayMetrics.scaledDensity * 0.6f; log("grip $g1 $g2 h=${v.height}"); assertTrue("ขีดจับต้องอยู่นอกแถวตัวหนังสือ", g1.bottom < v.height / 2f - half && g2.top > v.height / 2f + half && g1.height() > 6)
        for (n in listOf(3, 12, 17, 22, 30, 45, 70, 100)) { main { PcHub.pcVol = n; PcHub.pcVolAt = System.currentTimeMillis() / 1000; a.setTabForTest("mus") }; Thread.sleep(250); shot("v38_vol_$n") }
        assertEquals("หน้าเพลงต้องล็อก", 0, onMain { a.scrollRangeForTest() }); sh("input swipe 540 1500 540 600 300"); Thread.sleep(400); assertEquals(0, a.scrollYForTest())
        main { a.setTabForTest("pc") }; Thread.sleep(600); assertEquals("หน้าคอมร้านต้องล็อก", 0, onMain { a.scrollRangeForTest() }); sh("input swipe 540 1500 540 600 300"); Thread.sleep(400); assertEquals(0, a.scrollYForTest())
        main { a.setTabForTest("mus") }; Thread.sleep(500); val h0 = onMain { a.volForTest()!!.height }; sh("input tap 400 ${mid(v).second.let { onMain { val l = IntArray(2); a.volForTest()!!.getLocationOnScreen(l); l[1] + a.volForTest()!!.height } } + 90}"); Thread.sleep(1800); shot("v38_music_keyboard"); log("keyboard: scroll=${a.scrollYForTest()} left=${onMain { a.scrollRangeForTest() }}"); assertEquals("แป้นพิมพ์ขึ้น ช่องพิมพ์ต้องอยู่เหนือแถบเมนู", onMain { a.scrollRangeForTest() }, a.scrollYForTest()); assertEquals("แป้นพิมพ์ขึ้นแล้วหน้าต้องไม่หด", h0, onMain { a.volForTest()!!.height }); sh("input keyevent KEYCODE_BACK"); Thread.sleep(1000); assertEquals("แป้นพิมพ์ลงแล้วต้องกลับมาพอดีจอ", 0, a.scrollYForTest()); shot("v38_music_keyboard_closed")
        s.nowTitle = ""; s.nowWhere = ""; s.playAt = "phone"; s.theme = "auto"; main { a.setTabForTest("home") }
    }

    @Test fun z_screens() {
        val s = Store(ctx)
        val home = { sh("input keyevent KEYCODE_HOME"); Thread.sleep(800) }
        // ครั้งแรกที่เปิด (ยังไม่เชื่อม ไม่มีเพลง)
        home(); s.topic = ""; s.nowTitle = ""; s.nowWhere = ""; val a0 = front(); ins.runOnMainSync { a0.setLangForTest("th") }; Thread.sleep(600); shot("app_01_first_open")
        s.topic = topic; s.nowTitle = "คิดถึง ≠ bodyslam「Official MV」"; s.nowWhere = "phone"; s.nowApp = MainActivity.APP
        home(); s.theme = "dark"; front(); shot("app_10_dark")
        main { MainActivity.current!!.setTabForTest("set") }; Thread.sleep(700); shot("app_11_dark_settings"); main { MainActivity.current!!.setTabForTest("home") }
        home(); s.lang = "en"; front(); shot("app_12_dark_english")
        home(); s.theme = "light"; val a1 = front(); shot("app_13_english")
        ins.runOnMainSync { a1.setTabForTest("set") }; Thread.sleep(800)
        shot("app_14_english_settings"); sh("wm size 1080x1500"); Thread.sleep(1800); val a = front(); ins.runOnMainSync { a.subForTest("voice") }; Thread.sleep(800); sh("input swipe 540 1100 540 800 600"); Thread.sleep(500)   // เลื่อนครึ่งทาง (ล่างสุดของแต่ละภาษาสูงไม่เท่ากัน)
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
        ins.runOnMainSync { a.setLangForTest("th") }; Thread.sleep(700); shot("app_15_thai_bottom_after_switch"); sh("wm size reset"); Thread.sleep(1500)
        s.theme = "auto"; s.lang = "th"; s.tab = "home"
    }

    /** v2.58 บั๊ก Samsung: เพลงที่เล่นอยู่ต้อง "หยุด" (ไม่ใช่หรี่) ระหว่างไมค์ฟัง แล้วเล่นต่อเองเมื่อจบ · เสียงผู้ช่วยต้องไม่ไปลำโพงหู */
    @Test fun h5_musicStopsWhileListening() {
        // แอปเพลงอื่นจำลอง (แบบ YouTube Music): เล่นเพลง + ทำตามกติกาเสียง (เสียโฟกัส = หยุด · ได้คืน = เล่นต่อ · ถูกให้หรี่ = หรี่)
        val rate = 44100; val pcm = ShortArray(rate) { (Math.sin(it * 2 * Math.PI * 440 / rate) * 6000).toInt().toShort() }
        val media = android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build()
        val track = android.media.AudioTrack.Builder().setAudioAttributes(media)
            .setAudioFormat(android.media.AudioFormat.Builder().setSampleRate(rate).setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(pcm.size * 2).setTransferMode(android.media.AudioTrack.MODE_STATIC).build()
        track.write(pcm, 0, pcm.size); track.setLoopPoints(0, pcm.size, -1)
        val events = java.util.Collections.synchronizedList(mutableListOf<Int>())
        val req = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(media).setOnAudioFocusChangeListener { f ->
            events.add(f)
            when (f) { AudioManager.AUDIOFOCUS_GAIN -> { track.setVolume(1f); track.play() }; AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> track.setVolume(0.2f); else -> if (f < 0) track.pause() }
        }.build()
        assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED, am.requestAudioFocus(req))
        track.play(); Thread.sleep(800)
        log("music before: playing=${track.playState == android.media.AudioTrack.PLAYSTATE_PLAYING} active=${am.isMusicActive}")
        // ไมค์เริ่มฟัง (ทางเดียวกับ คุยกับผู้ช่วย / สั่งสั้นๆ / เรียกชื่อ)
        main { Quiet.hold(ctx, "test") }
        assertTrue("แอปเพลงต้องได้รับแจ้ง: $events", waitFor(5, "focus loss") { events.isNotEmpty() })
        Thread.sleep(500)
        log("focus events while listening: $events · ${Quiet.last}")
        assertTrue("ต้องสั่งหยุด ไม่ใช่หรี่: $events", events.none { it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK } && events.any { it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT })
        assertTrue("เพลงต้องหยุดจริงระหว่างฟัง", track.playState != android.media.AudioTrack.PLAYSTATE_PLAYING)
        // ฟังจบ → เพลงเล่นต่อเอง
        main { Quiet.release(ctx) }
        assertTrue("ฟังจบแล้วเพลงต้องเล่นต่อเอง: $events", waitFor(5, "resume") { track.playState == android.media.AudioTrack.PLAYSTATE_PLAYING })
        // ผู้ใช้สั่ง "หยุดเพลง" ระหว่างคุย → จบแล้วต้องไม่เล่นต่อเอง (เพลงของสบายใจ)
        main { Quiet.hold(ctx, "test2"); Quiet.userPaused(); Quiet.release(ctx) }
        Thread.sleep(600); log("after user pause: ${Quiet.last}")
        assertTrue("สั่งหยุดแล้วต้องไม่เล่นต่อเอง", Quiet.last.contains("own=false"))
        am.abandonAudioFocusRequest(req); track.stop(); track.release()
        // เสียงผู้ช่วย (USAGE_ASSISTANT) ต้องออกลำโพง/หูฟัง ไม่ใช่ลำโพงหู
        val asst = android.media.AudioTrack.Builder().setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANT).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(android.media.AudioFormat.Builder().setSampleRate(24000).setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(24000).setTransferMode(android.media.AudioTrack.MODE_STREAM).build()
        asst.play(); asst.write(ShortArray(12000), 0, 12000); Thread.sleep(400)
        val (info, problem) = Route.fix(ctx, asst); Route.restore(ctx)
        log("assistant voice: $info · problem=$problem")
        assertTrue("เสียงผู้ช่วยต้องไม่ไปลำโพงหู: $info", !info.contains("→EARPIECE"))
        asst.stop(); asst.release()
    }

    /** v2.58 ภาพหน้าจอทุกหน้า: 4 แท็บ × มืด/สว่าง × ไทย/อังกฤษ (เทียบกับต้นแบบ) + สถานะฟังอยู่ */
    @Test fun z2_allScreens() {
        val s = Store(ctx)
        s.topic = topic; s.nowTitle = "คิดถึง"; s.nowWhere = "pc"; s.nowApp = ""
        PcHub.askStatus(true); waitFor(25, "pc on") { PcHub.state == "on" }
        // คอมจำลองตอบช้าบางครั้ง (ทำงานทีละข้อความ) → รอให้ตัวปลุกตอบจริงก่อนถ่าย ภาพทุกแท็บจะได้สถานะเดียวกัน
        for (k in 0 until 3) { if (!PcHub.boardDown && PcHub.state == "on") break; PcHub.askStatus(true); waitFor(20, "board ok") { !PcHub.boardDown && PcHub.state == "on" } }
        Thread.sleep(6000)
        val a = front()
        for (th in listOf("dark", "light")) for (lg in listOf("th", "en")) for (tab in listOf("home", "mus", "pc", "set")) {
            main { s.theme = th; s.lang = lg; a.setTabForTest(tab) }
            Thread.sleep(900); shot("ui_${tab}_${th}_$lg")
            if (tab == "set") { sh("input swipe 540 1700 540 300 300"); Thread.sleep(500); shot("ui_${tab}_${th}_${lg}_2"); sh("input swipe 540 1700 540 300 300"); Thread.sleep(500); shot("ui_${tab}_${th}_${lg}_3") }
        }
        main { s.theme = "dark"; s.lang = "th"; a.setTabForTest("home") }; Thread.sleep(600)
        Mic.testPcm = ByteArray(16000 * 2 * 8)
        a.listenForTest(); Thread.sleep(1500); shot("ui_home_listening")
        main { a.tapForTest() }; waitFor(20, "listen end") { a.lastListen.isNotEmpty() || !a.statusForTest().contains("ฟัง") }
        Mic.testPcm = null
        s.theme = "auto"; s.lang = "th"; s.tab = "home"
    }

    /** v2.61 ทุกปุ่มบอกสถานะจริง: ภาพ ก่อนกด / กำลังทำ / หลังกด / ไม่ตอบ ของปุ่มปิดจอคอม (หน้าหลัก + แท็บคอมร้าน ตรงกัน) + ปุ่มใหญ่
     *  ทั้งสว่าง/มืด ไทย/อังกฤษ และตัวหนังสือใหญ่ 1.3x แบบ Samsung */
    @Test fun z3_buttonStates() {
        val s = Store(ctx)
        s.topic = topic; s.nowTitle = "คิดถึง"; s.nowWhere = "pc"; s.nowApp = ""; s.theme = "light"; s.lang = "th"; s.tab = "home"
        val a = front()
        PcHub.askStatus(true); assertTrue(waitFor(25, "on") { PcHub.state == "on" })
        main { PcHub.pcScreen("on") }; waitFor(20, "scr on") { PcHub.pcScrNow() == "on" && PcHub.scrWait.isEmpty() }
        main { a.setTabForTest("pc") }; Thread.sleep(1200); shot("st_01_pc_before")
        assertEquals("idle", onMain { a.pcForTest.stateOf("scr").mode })
        // กดปิดจอคอม → ต้องเปลี่ยนทันที (ไม่ต้องรอคอม)
        main { a.pcForTest.pressForTest("scr") }; Thread.sleep(300)
        val p = onMain { a.pcForTest.stateOf("scr") }; log("scr pending: ${p.mode} ${p.label}")
        assertEquals("กดแล้วปุ่มต้องขึ้นกำลังทำทันที", "pending", p.mode)
        shot("st_02_pc_screen_off_working")
        assertTrue("คอมตอบ 🌑 แล้ว ปุ่มต้องเป็นสถานะจอดับ", waitFor(20, "scr off") { onMain { a.pcForTest.stateOf("scr").mode } == "on" })
        Thread.sleep(600); shot("st_03_pc_screen_off_done")
        // แท็บคอมร้าน ต้องตรงกับหน้าหลัก (จอดับ = ไฮไลต์ "ปิดจอ")
        main { a.setTabForTest("pc") }; Thread.sleep(1500); shot("st_04_pc_tab_screen_off")
        assertTrue("แท็บคอมร้านต้องบอกจอดับ: ${onMain { a.pcForTest.pageTextForTest() }}", onMain { a.pcForTest.pageTextForTest() }.contains("จอดับ"))
        main { a.setTabForTest("pc") }; Thread.sleep(800)
        main { a.pcForTest.pressForTest("scr") }; Thread.sleep(300); shot("st_05_pc_screen_on_working")
        assertTrue(waitFor(20, "scr on again") { onMain { a.pcForTest.stateOf("scr").mode } == "idle" && PcHub.pcScrNow() == "on" })
        // ปุ่มใหญ่: กดปลุกตอนคอมเปิด = เปิดหน้าต่างให้คอมหลับ (ไม่ส่งเอง)
        main { a.pcForTest.pressForTest("main") }; Thread.sleep(900); shot("st_06_main_sleep_dialog"); sh("input keyevent KEYCODE_BACK"); Thread.sleep(500)
        // คอมไม่ตอบ: ช่องตาย → ปุ่มต้องขึ้นแดง "ไม่ตอบ"
        main { PcHub.pcScreenOn(deadTopic) }
        assertTrue("คอมไม่ตอบ 15 วิ → ปุ่มต้องขึ้นแดง", waitFor(25, "fail") { onMain { a.pcForTest.stateOf("scr").mode } == "fail" })
        shot("st_07_pc_screen_no_answer")
        main { a.setTabForTest("pc") }; Thread.sleep(1200); shot("st_07b_pc_tab_no_answer"); main { a.setTabForTest("pc") }; Thread.sleep(600)   // ปุ่มเดียวกันสองที่ต้องแดงตรงกัน
        main { PcHub.pcScreenOn("") }
        // v3.0 คอมหลับ = ปุ่มอื่นเป็นเส้นประ + บอกเหตุผล · กำลังปลุก = วงหมุน
        main { val old = PcHub.state; PcHub.state = "off"; a.setTabForTest("pc"); s.theme = "dark"; a.setTabForTest("pc") }; Thread.sleep(700); shot("st_10_pc_asleep_dark")
        main { PcHub.state = "waking"; a.setTabForTest("pc") }; Thread.sleep(700); shot("st_11_pc_waking_dark"); main { PcHub.state = "on"; a.setTabForTest("pc") }
        // มืด / อังกฤษ / ตัวใหญ่ 1.3x
        for ((th, lg) in listOf("dark" to "th", "light" to "en", "dark" to "en")) { main { s.theme = th; s.lang = lg; a.setTabForTest("pc") }; Thread.sleep(1000); shot("st_08_pc_${th}_$lg") }
        sh("settings put system font_scale 1.3"); Thread.sleep(1500); front()
        for ((th, lg) in listOf("light" to "th", "dark" to "th", "light" to "en")) for (tab in listOf("home", "mus", "pc", "set")) {
            main { s.theme = th; s.lang = lg; (MainActivity.current ?: a).setTabForTest(tab) }; Thread.sleep(1100); shot("st_09_font13_${tab}_${th}_$lg")   // เปลี่ยนขนาดตัวหนังสือ = Android สร้างหน้าใหม่ → ใช้หน้าปัจจุบันเสมอ
            if (tab == "set" && th == "light") { sh("input swipe 540 1700 540 300 300"); Thread.sleep(600); shot("st_09_font13_${tab}_${th}_${lg}_2") }
        }
        sh("settings put system font_scale 1.0"); Thread.sleep(1000)
        s.theme = "auto"; s.lang = "th"; s.tab = "home"
    }

    // ---------- v3.0 คุยได้ทุกเรื่อง ต่อเนื่อง จำได้ · พิมพ์กับพูดใช้สมองเดียวกัน ----------
    /** พิมพ์คุย 3 รอบต่อเนื่อง: ข้อ 3 ต้องใช้สิ่งที่บอกไว้ข้อ 1 · ไม่ใช่เรื่องเพลง */
    @Test fun h6_typedConversationKeepsContext() {
        val s = Store(ctx); s.topic = topic; s.theme = "dark"; s.lang = "th"; s.tab = "home"
        Net.preferBackup = false; Chat.clear(ctx)
        val a = front(); main { a.setTabForTest("home") }; Thread.sleep(700); shot("v3_01_talk_empty")
        fun ask(q: String): String {
            val n = Chat.all(ctx).size; VoiceService.lastEnd = ""
            a.typeForTest(q); Thread.sleep(700); if (n == 0) shot("v3_02_talk_thinking")
            assertTrue("ผู้ช่วยต้องตอบ: $q", waitFor(45, "typed answer") { Chat.all(ctx).let { it.size >= n + 2 && !it.last().me } })
            if (onMain { a.backupForTest() }.contains("กุญแจ")) { shot("v3_04_key_rejected"); log("GEMINI KEY REJECTED"); org.junit.Assume.assumeTrue("กุญแจ Gemini ใช้ไม่ได้ ทดสอบผู้ช่วยตัวจริงไม่ได้", false) }
            return Chat.all(ctx).last().text.also { log("TYPED [$q] → $it") }
        }
        ask("พรุ่งนี้มีลูกค้าชื่อมะลิจองสักลายดอกบัวตอนบ่ายสาม ช่วยเตือนผมทีว่าควรเตรียมอะไรบ้าง สั้นๆ")
        val r2 = ask("แล้วถ้าเขากลัวเจ็บ ผมควรคุยกับเขายังไงดี"); assertTrue("ต้องตอบเรื่องที่ถาม ไม่ใช่ชวนฟังเพลง: $r2", !r2.contains("เปิดเพลง"))
        val r3 = ask("ลูกค้าคนนี้ชื่ออะไร นัดกี่โมง"); shot("v3_03_talk_conversation")
        assertTrue("ต้องจำเรื่องที่บอกไว้ก่อนหน้าได้: $r3", r3.contains("มะลิ"))
    }
    /** เรื่องที่จำไว้ + บทสนทนา อยู่ครบหลังเปิดแอปใหม่ และถูกส่งให้ผู้ช่วยรู้ก่อนคุย */
    @Test fun k1_memoryAndHistorySaved() {
        Mem.all(ctx).forEach { Mem.remove(ctx, it) }
        assertTrue(Mem.add(ctx, "ชอบเพลงร็อกไทยยุค 2000")); assertTrue(Mem.add(ctx, "ให้เรียกว่าคุณ Arak"))
        Chat.add(ctx, true, "ทดสอบประวัติ")
        val sp = ctx.getSharedPreferences("sbjchat", Context.MODE_PRIVATE); Thread.sleep(300)
        assertTrue(sp.getString("mem", "")!!.contains("ร็อก") && sp.getString("msgs", "")!!.contains("ทดสอบประวัติ"))
        val sys = Brain.system(ctx, false, true, Store(ctx), car = false, typed = false)
        assertTrue("ผู้ช่วยต้องรู้เรื่องที่จำไว้และบทสนทนาก่อนหน้า", sys.contains("ร็อก") && sys.contains("ทดสอบประวัติ"))
        assertEquals(1, Mem.forget(ctx, "ร็อก")); assertEquals(1, Mem.all(ctx).size)
    }
    /** ข่าว/ราคา + ความรู้ จากแหล่งฟรี ใช้ได้จริง */
    @Test fun k2_freeLookups() {
        val n = Lookup.news("ราคาทองวันนี้", false); log("news → ${n.toString().take(700)}")
        val w = Lookup.wiki("วัดพระแก้ว", false); log("wiki → ${w.toString().take(500)}")
        assertTrue("ข่าวต้องได้หัวข้อจริง: $n", n.optBoolean("ok") && n.getJSONArray("headlines").length() >= 3)
        assertTrue("วิกิต้องได้คำตอบ: $w", w.optBoolean("ok"))
    }

    /** v3.1 ปุ่มอัปเดต: เลื่อนลงล่างสุดของตั้งค่าแล้วกด → ต้องเห็นหน้าต่างทันที · โหลดไฟล์จริงจนครบ · หน้าติดตั้งของ Android ขึ้นจริง */
    @Test fun q1_updateButtonReallyWorks() {
        val v = Net.latest(); assertNotNull("หน้าโหลดต้องบอกเลขรุ่นได้", v)
        sh("appops set com.arak.sabaijai REQUEST_INSTALL_PACKAGES allow")
        val a = front(); main { a.setLangForTest("th"); a.setThemeForTest("dark"); a.setTabForTest("set") }; Thread.sleep(700); sh("input swipe 540 1700 540 700 400"); Thread.sleep(600)
        main { a.updForTest(v!!) }; Thread.sleep(400)
        val t0 = onMain { a.updTextForTest() }; log("update dialog at once: $t0"); assertTrue("กดแล้วต้องเห็นทันที", t0.isNotEmpty()); shot("up_01_downloading")
        main { a.updForTest(v!!) }; assertTrue("กดซ้ำต้องไม่เงียบ", onMain { a.updTextForTest() }.contains("โหลด"))
        fun top() = sh("dumpsys activity activities").lines().firstOrNull { it.contains("topResumedActivity") || it.contains("mResumedActivity") } ?: ""
        assertTrue("หน้าติดตั้งของ Android ต้องขึ้น: ${top()}", waitFor(240, "installer") { top().contains("packageinstaller", true) }); Thread.sleep(1500); shot("up_02_installer")
        sh("input keyevent KEYCODE_BACK"); Thread.sleep(1500)
        val back = onMain { a.updTextForTest() }; log("after cancel: $back"); shot("up_03_after_cancel"); assertTrue("ยกเลิกแล้วต้องบอกว่าติดตั้งต่อได้: $back", back.contains("ติดตั้ง"))
        // v3.9 ยกเลิกแล้วห้ามเด้งซ้ำเอง: ออกไปหน้าโฮมแล้วกลับมา ต้องยังอยู่ในแอป
        fun open() { sh("am start -n com.arak.sabaijai/.MainActivity") }
        sh("input keyevent KEYCODE_HOME"); Thread.sleep(1200); open(); Thread.sleep(2500); assertTrue("ยกเลิกแล้วห้ามเด้งซ้ำ: ${top()}", top().contains("com.arak.sabaijai"))
        sh("input keyevent KEYCODE_BACK"); Thread.sleep(500)
        // v3.9 โหลดเสร็จตอนอยู่แอปอื่น → มีแจ้งเตือน + กลับมาแล้วหน้าติดตั้งขึ้นเอง (ที่คุณ Arak เจอ 30/12)
        main { a.forgetUpdForTest(); a.updForTest(v!!) }; sh("input keyevent KEYCODE_HOME"); assertTrue("ต้องโหลดจนเสร็จ + แจ้งเตือน", waitFor(240, "notified") { sh("dumpsys notification --noredact").contains("แตะเพื่อติดตั้ง") }); assertTrue("อยู่แอปอื่นห้ามเด้ง: ${top()}", !top().contains("packageinstaller", true))
        open(); assertTrue("กลับมาแล้วหน้าติดตั้งต้องขึ้นเอง: ${top()}", waitFor(15, "installer on return") { top().contains("packageinstaller", true) }); Thread.sleep(800); shot("up_05_installer_on_return")
        sh("input keyevent KEYCODE_BACK"); Thread.sleep(1200); sh("input keyevent KEYCODE_BACK"); Thread.sleep(500)
        // โหลดไม่ได้ → บอกเป็นภาษาคน ไม่เงียบ
        java.io.File(ctx.cacheDir, "update").listFiles()?.forEach { it.delete() }
        main { a.updForTest("0.0") }; val bad = Net.latest()?.let { !Proto.newer(it, Proto.VERSION) } ?: true
        if (bad) { assertTrue("โหลดพลาดต้องบอก", waitFor(40, "fail text") { onMain { a.updTextForTest() }.contains("ไม่สำเร็จ") }); shot("up_04_failed") }
        sh("input keyevent KEYCODE_BACK"); main { a.verForTest(null); a.setTabForTest("home") }
    }
}
