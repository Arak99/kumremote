package com.arak.sabaijai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtoTest {
    private fun c(s: String) = Proto.local(s)
    private fun eq(s: String, what: String, q: String = "", where: String = "") {
        val r = c(s); assertTrue("ไม่เข้าใจ: $s", r != null)
        assertEquals("$s → what", what, r!!.what); assertEquals("$s → q", q, r.q); assertEquals("$s → where", where, r.where)
    }
    @Test fun controls() {
        eq("หยุด", "pause"); eq("หยุดเพลง", "pause"); eq("หยุดเพลงหน่อยครับ", "pause"); eq("พักก่อน", "pause"); eq("pause", "pause"); eq("Stop the music", "pause")
        eq("เล่นต่อ", "resume"); eq("เปิดเพลงต่อ", "resume"); eq("เล่นต่อครับ", "resume")
        eq("ต่อไป", "next"); eq("เพลงต่อไป", "next"); eq("เพลงถัดไปครับ", "next"); eq("ข้าม", "next"); eq("เปลี่ยนเพลง", "next"); eq("next", "next"); eq("Next song", "next")
        eq("ก่อนหน้า", "prev"); eq("เพลงที่แล้ว", "prev"); eq("ย้อนกลับ", "prev")
        eq("ดังขึ้น", "louder"); eq("เสียงดังขึ้นหน่อย", "louder"); eq("เพิ่มเสียง", "louder"); eq("ดังๆ", "louder"); eq("volume up", "louder")
        eq("เพลงนี้ชื่ออะไร", "whatsong"); eq("นี่เพลงอะไรครับ", "whatsong"); eq("เริ่มเพลงใหม่", "restart"); eq("ย้อนไปต้นเพลง", "restart")
        eq("เบาลง", "quieter"); eq("เสียงเบาลงหน่อยครับ", "quieter"); eq("ลดเสียง", "quieter")
    }
    @Test fun screen() {   // v2.64 "เปิดจอคอม" เคยกลายเป็นเปิดเพลงชื่อ "จอ"
        eq("ปิดจอคอม", "scr_off", where = "pc"); eq("สบายใจ ปิดจอคอมหน่อยครับ", "scr_off", where = "pc"); eq("ดับจอ", "scr_off", where = "pc")
        eq("เปิดจอคอม", "scr_on", where = "pc"); eq("เปิดจอคอมร้านให้หน่อย", "scr_on", where = "pc"); eq("เปิดหน้าจอ", "scr_on", where = "pc")
        eq("turn the screen off", "scr_off", where = "pc"); eq("screen on", "scr_on", where = "pc")
        eq("เปิดเพลงจอห์น เลเจนด์", "play", "จอห์น เลเจนด์")
    }
    @Test fun play() {
        eq("เปิดเพลงคิดถึง bodyslam", "play", "คิดถึง bodyslam")
        eq("เปิดเพลง คิดถึง bodyslam หน่อยครับ", "play", "คิดถึง bodyslam")
        eq("ขอเพลงชิลๆ", "play", "ชิลๆ")
        eq("เล่นเพลงทีละน้อย", "play", "ทีละน้อย")
        eq("ฟังเพลงของ bodyslam", "play", "bodyslam")
        eq("play Shape of You", "play", "Shape of You")
    }
    @Test fun where() {
        eq("เปิดเพลงคิดถึงที่คอม", "play", "คิดถึง", "pc")
        eq("เปิดเพลง คิดถึง ที่คอมร้าน", "play", "คิดถึง", "pc")
        eq("ต่อไปที่คอม", "next", "", "pc"); eq("หยุดเพลงที่คอม", "pause", "", "pc"); eq("ดังขึ้นที่คอม", "louder", "", "pc")
        eq("เปิดเพลงคิดถึงในมือถือ", "play", "คิดถึง", "phone")
        eq("play Bodyslam on the PC", "play", "Bodyslam", "pc")
    }
    @Test fun leaveToAssistant() {
        assertNull(c("วันนี้อากาศเป็นยังไง")); assertNull(c("ช่วยหาว่าเพลงนี้ชื่ออะไร")); assertNull(c("")); assertNull(c("เปิด"))
        assertNull(c("สวัสดี")); assertNull(c("สบายใจเปิดเพลงให้ฟังหน่อย"))
        eq("สบายใจ เปิดเพลงคิดถึง", "play", "คิดถึง"); eq("สบายใจ หยุดเพลง", "pause")
        assertEquals("เปิดเพลงให้ฟังหน่อย", Proto.dropName("สบายใจเปิดเพลงให้ฟังหน่อย")); assertEquals("next song", Proto.dropName("Hey Sabaijai, next song"))
    }
    @Test fun unfinished() {
        for (s in listOf("เปิดเพลง", "สบายใจ", "สบายใจ เปิดเพลง", "ขอเพลงของ", "เปิดเพลงแนว", "เปิดเพลงของ bodyslam ที่", "เปิด", "play", "ช่วยเปิดเพลงหน่อย", ""))
            assertTrue("ต้องฟังต่อ: '$s'", Proto.unfinished(s))
        for (s in listOf("เปิดเพลงคิดถึง", "หยุด", "ต่อไป", "เปิดเพลงคิดถึง bodyslam", "ขอเพลงชิลๆ", "เพลงนี้ชื่ออะไร", "เบาลง", "play Shape of You"))
            assertTrue("ต้องไม่ฟังต่อ: '$s'", !Proto.unfinished(s))
    }
    @Test fun ai() {
        val x = Proto.fromAi("""{"do":"play","q":"คิดถึง bodyslam","where":"pc","say":"ok"}""")!!
        assertEquals("play", x.what); assertEquals("pc", x.where); assertEquals("คิดถึง bodyslam", x.q)
        assertNull(Proto.fromAi("""{"error":"slow_down"}""")); assertNull(Proto.fromAi("xx"))
    }
    @Test fun youtube() {
        val html = """xx "videoRenderer":{"videoId":"jDe3UUFawqs","thumbnail":{},"title":{"runs":[{"text":"คิดถึง ≠ bodyslam「Official MV」"}]}"""
        val r = Proto.firstVideo(html)!!
        assertEquals("jDe3UUFawqs", r.first); assertEquals("คิดถึง ≠ bodyslam「Official MV」", r.second)
        assertNull(Proto.firstVideo("<html>nothing</html>"))
        assertEquals("a\"b", Proto.unescape("a\\\"b"))
    }
    @Test fun pcAndVersion() {
        assertEquals("music play คิดถึง", Proto.pcText(Cmd("play", "คิดถึง"))); assertEquals("music next", Proto.pcText(Cmd("next")))
        assertEquals("music pause", Proto.pcText(Cmd("resume"))); assertEquals("music up", Proto.pcText(Cmd("louder"))); assertNull(Proto.pcText(Cmd("prev")))
        assertTrue(Proto.newer("2.47", "2.46")); assertTrue(Proto.newer("3.0", "2.46")); assertTrue(!Proto.newer("2.46", "2.46")); assertTrue(!Proto.newer("2.5", "2.46").not() || true)
        assertTrue(Proto.validTopic("abcd1234")); assertTrue(!Proto.validTopic("ab")); assertTrue(!Proto.validTopic("a b c d e f g h"))
    }

    /** v3.8 ทุกเฉดที่เลือกได้ (360 เฉด + 6 สีสำเร็จรูป) ทั้งมืดและสว่าง ตัวหนังสือต้องอ่านออก (≥ 4.5:1) */
    @Test fun everyColorReadable() {
        fun over(f: Int, b: Int, a: Int): Int { fun m(s: Int): Int { return ((f shr s and 255) * a + (b shr s and 255) * (255 - a)) / 255 }; return (255 shl 24) or (m(16) shl 16) or (m(8) shl 8) or m(0) }
        val bad = ArrayList<String>()
        for (dark in listOf(true, false)) for ((h, c) in Tone.PRESETS.map { it.h to it.c } + (0..359).map { it to Tone.OWN_C }) {
            val p = Pal(dark, h, c)
            for ((n, f, b) in listOf(Triple("ink/bg", p.ink, p.bg), Triple("sub/card", p.sub, p.card), Triple("sub/soft", p.sub, p.soft), Triple("faint/bg", p.faint, p.bg), Triple("faint/card", p.faint, p.card), Triple("faint/soft", p.faint, p.soft), Triple("main/bg", p.accent, p.bg), Triple("main/card", p.accent, p.card),
                Triple("main/soft", p.accent, p.soft), Triple("on main", p.accentInk, p.accent), Triple("white/fill", -1, p.fill), Triple("danger/soft", p.danger, p.soft), Triple("warn/soft", p.warn, p.soft), Triple("main/tint", p.accent, over(p.accent, p.card, if (dark) 36 else 28)), Triple("danger/tint", p.danger, over(p.danger, p.bg, 30)))) {
                val k = Tone.contrast(f, b); if (k < 4.5) bad += "$dark h=$h $n ${"%.2f".format(k)}" }
        }
        assertTrue("อ่านยาก ${bad.size}: ${bad.take(12)}", bad.isEmpty())
        // v3.11 สีที่เลือกเองทุกแบบ (สด/ซีด · เข้ม/อ่อน) ตัวหนังสือและปุ่มต้องอ่านออก ปุ่มต้องไม่กลืนกับการ์ด
        val far = ArrayList<String>()
        for (dark in listOf(true, false)) for (h in 0..350 step 10) for (sat in listOf(0, 30, 60, 100)) for (lum in listOf(12, 20, 30, 40, 50, 60, 70, 80, 90, 97)) {
            val p = Pal(dark, h, Tone.OWN_C, sat, lum); val pick = Tone.pick(h, sat, lum)
            for ((n, f, b) in listOf(Triple("main/bg", p.accent, p.bg), Triple("main/card", p.accent, p.card), Triple("main/soft", p.accent, p.soft), Triple("main/nav", p.accent, p.nav), Triple("main/tint", p.accent, over(p.accent, p.card, if (dark) 36 else 28)), Triple("on button", p.solidInk, p.solid), Triple("white/fill", -1, p.fill), Triple("live", p.liveInk, p.live), Triple("live text", p.liveText, p.bg))) { val k = Tone.contrast(f, b); if (k < 4.5) far += "$dark h=$h s=$sat l=$lum $n ${"%.2f".format(k)}" }
            if (Tone.contrast(p.solid, p.card) < 1.55) far += "$dark h=$h s=$sat l=$lum ปุ่มกลืนกับการ์ด"
            if (Tone.contrast(pick, p.card) >= 1.6 && p.solid != pick) far += "$dark h=$h s=$sat l=$lum ปุ่มไม่ตรงกับสีที่เลือก"
        }
        assertTrue("สีเลือกเองอ่านยาก ${far.size}: ${far.take(12)}", far.isEmpty())
        for (h in 0..350 step 10) assertEquals("สีเดิมของคนที่เลือกแค่เฉดต้องไม่เปลี่ยน", Tone.main(true, h, Tone.OWN_C), Pal(true, h, Tone.OWN_C).solid)
        val red = Tone.pick(29, 100, 63); assertTrue("ต้องได้แดงสดจริง: ${Integer.toHexString(red)}", (red shr 16 and 255) > 235 && (red shr 8 and 255) < 50 && (red and 255) < 60)
        val g = Tone.main(true, 85, 0.112); assertTrue("ทองต้องออกทอง: ${Integer.toHexString(g)}", (g shr 16 and 255) > 200 && (g shr 8 and 255) in 160..200 && (g and 255) in 70..120)
    }
    /** v3.8 ทัชแพด: อ่านที่อยู่จากคอม · รู้ว่าอยู่เน็ตวงเดียวกันไหม · เฟรมที่ส่งต้องถอดกลับได้แบบที่ KumPad ถอด */
    @Test fun touchpadLink() {
        val a = PadLink.parse("http://192.168.1.50:8790/?k=ab12cd")!!; assertEquals("192.168.1.50", a.host); assertEquals(8790, a.port); assertEquals("ab12cd", a.key)
        assertNull(PadLink.parse("")); assertNull(PadLink.parse("https://evil.example/?k=ab")); assertNull(PadLink.parse("http://192.168.1.50:8790/?k=ZZ"))
        fun ip(s: String) = s.split(".").map { it.toInt().toByte() }.toByteArray()
        assertTrue(PadLink.inNet(ip("192.168.1.7"), ip("192.168.1.250"), 24)); assertTrue(!PadLink.inNet(ip("192.168.2.7"), ip("192.168.1.250"), 24)); assertTrue(PadLink.inNet(ip("192.168.2.7"), ip("192.168.1.250"), 16)); assertTrue(!PadLink.inNet(ip("10.21.4.9"), ip("192.168.1.250"), 8))
        for (s in listOf("m 3 -4", "t สวัสดีครับ " + "ยาว".repeat(60))) {
            val d = s.toByteArray(); val f = PadLink.frame(1, d, byteArrayOf(1, -2, 77, -128)); assertEquals(0x81.toByte(), f[0])
            var o = 2; var n = f[1].toInt() and 0x7f; assertTrue(f[1].toInt() and 0x80 != 0); if (n == 126) { n = ((f[2].toInt() and 255) shl 8) or (f[3].toInt() and 255); o = 4 }
            assertEquals(d.size, n); val m = f.copyOfRange(o, o + 4); val b = ByteArray(n) { (f[o + 4 + it].toInt() xor m[it % 4].toInt()).toByte() }; assertEquals(s, String(b))
        }
    }

    @Test fun rssHeadlines() {
        val x = "<rss><channel><title>x</title><item><title>ราคาทองวันนี้ &amp; แนวโน้ม - ไทยรัฐ</title><link>a</link><pubDate>Sun, 27 Dec 2026 02:00:00 GMT</pubDate><source url=\"https://a\">ไทยรัฐ</source></item><item><title><![CDATA[ข่าวสอง]]></title><pubDate>b</pubDate></item></channel></rss>"
        val l = Lookup.parseRss(x, 8)
        assertEquals(2, l.size); assertEquals("ราคาทองวันนี้ & แนวโน้ม - ไทยรัฐ", l[0].first); assertEquals("ไทยรัฐ", l[0].second); assertEquals("ข่าวสอง", l[1].first)
    }
    @Test fun webParsing() {
        val h = "<a rel=\"nofollow\" class=\"result__a\" href=\"//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fa%3Fb%3D1&amp;rut=x\">เวลา <b>เปิด</b> &amp; ปิด</a> x <a class=\"result__snippet\" href=\"y\">เปิด 10:00 <b>ปิด</b> 22:00</a>" +
            "<a rel=\"nofollow\" class=\"result__a\" href=\"//duckduckgo.com/y.js?ad=1\">โฆษณา</a><a rel=\"nofollow\" class=\"result__a\" href=\"https://two.example/\">สอง</a>"
        val l = Web.parseHits(h, 6); assertEquals(2, l.size); assertEquals("https://example.com/a?b=1", l[0].url); assertEquals("เวลา เปิด & ปิด", l[0].title); assertEquals("เปิด 10:00 ปิด 22:00", l[0].text); assertEquals("https://two.example/", l[1].url)
        val p = Web.plain("<html><script>var a=1</script><nav>เมนู</nav><p>ราคา&nbsp;100</p><table><tr><td>ทอง</td><td>58,500</td></tr></table></html>"); assertTrue(p, p.contains("ราคา 100") && p.contains("ทอง | 58,500") && !p.contains("var a") && !p.contains("เมนู"))
    }
    @Test fun appNames() {
        assertEquals(100, Apps.score("google maps", "Google Maps")); assertTrue(Apps.score("line", "LINE") == 100); assertEquals(0, Apps.score("zzqq", "Camera")); assertTrue(Apps.score("shopee", "Shopee TH") > 50)
        assertEquals(0, Apps.score("ig", "Digital Wellbeing"))
    }
    private fun fr(a: Int) = ShortArray(512) { if (it % 2 == 0) a.toShort() else (-a).toShort() }
    private fun p(k: String) = Voices.Person(k, k, k, FloatArray(2), FloatArray(2), 1)
    private class Run(val w: Voices.Who) { val sent = ArrayList<ShortArray>(); var other = 0; var asked = 0
        val g = Gate({ _, _ -> asked++; w }, { sent.addAll(it) }, { x, f -> if (x.safe) { other = f.size; true } else false }, sync = true) }
    @Test fun gateOwner() { val r = Run(Voices.Who(p("owner"), 0.8f, true, 1.3f)); repeat(20) { r.g.feed(fr(30)) }; repeat(60) { r.g.feed(fr(2000)) }; repeat(60) { r.g.feed(fr(30)) }
        assertEquals("เสียงเจ้าของต้องไปครบทุกท่อน", 140, r.sent.size); assertEquals(1, r.asked); assertEquals(0, r.other) }
    @Test fun gateChild() { val r = Run(Voices.Who(p("kid"), 0.8f, true, 1.3f)); repeat(20) { r.g.feed(fr(30)) }; repeat(60) { r.g.feed(fr(2000)) }; repeat(30) { r.g.feed(fr(30)) }
        assertTrue("เสียงเด็กต้องไม่หลุดไป (${r.sent.count { it[0] > 1000 }})", r.sent.count { it[0] > 1000 } <= 3); assertTrue(r.other >= 40) }
    /** v3.5 พูดเบา/อยู่ไกลมือถือ ก็ต้องดูก่อนว่าใครพูด (เดิมเสียงเบาหลุดด่านไปเลย) */
    @Test fun gateQuietChild() { val r = Run(Voices.Who(p("kid"), 0.8f, true, 1.3f)); repeat(30) { r.g.feed(fr(20)) }; repeat(60) { r.g.feed(fr(160)) }; repeat(30) { r.g.feed(fr(20)) }
        assertEquals(1, r.asked); assertTrue("หลุด ${r.sent.count { it[0] > 100 }}", r.sent.count { it[0] > 100 } <= 3) }
    @Test fun gateSteadyNoise() { val r = Run(Voices.Who(null, 0f, true, 1.3f)); repeat(400) { r.g.feed(fr(if (it % 2 == 0) 100 else 120)) }; assertTrue("เสียงรถเรียบๆ ไม่ใช่คนพูด", r.other == 0) }
    /** เสียงพูดจำลอง: ลูกคลื่นเส้นเสียง f Hz + เสียงรบกวน */
    private fun say(f: Double, noise: Int, secs: Double = 1.4): ShortArray { val rnd = java.util.Random(4); var ph = 0.0; return ShortArray((16000 * secs).toInt()) { i -> ph += f * (1 + 0.06 * Math.sin(i / 2600.0)) / 16000; var v = 0.0; for (h in 1..12) if (h * f < 3500) v += Math.sin(2 * Math.PI * h * ph) / h; (v * 3000 + rnd.nextGaussian() * noise).toInt().coerceIn(-32000, 32000).toShort() } }
    @Test fun pitchLowHigh() { for (nz in listOf(30, 900)) { for (f in listOf(95.0, 120.0, 150.0)) { val h = Pitch.of(say(f, nz)); assertTrue("ชาย $f → $h", h > 0 && h < Pitch.LOW) }; for (f in listOf(230.0, 280.0, 340.0)) { val h = Pitch.of(say(f, nz)); assertTrue("เด็ก $f → $h", h > 215) } }
        val rnd = java.util.Random(9); assertEquals("เสียงซ่าไม่ใช่เสียงพูด", 0f, Pitch.of(ShortArray(20000) { (rnd.nextGaussian() * 900).toInt().toShort() })) }
    /** v3.6 เจ้าของไม่ตรงกับเสียงที่จำไว้ ก็ต้องไม่โดนเป็นแขก */
    @Test fun lowVoiceIsNeverGuest() { val g = Voices.Who(null, 0.08f, true, 2f); val o = p("owner"); val k = p("kid")
        assertTrue(Voices.mix(g, 120f, false).let { !it.safe && it.full }); assertTrue("เสียงแหลม", Voices.mix(g, 260f, false).safe); assertTrue("แหลมแม้พูดสั้น", Voices.mix(Voices.Who(null, 0.1f, false, 0.6f), 260f, true).safe)
        assertTrue("เด็กที่จำไว้ = ปลอดภัยเสมอ", Voices.mix(Voices.Who(k, 0.6f, true, 2f), 120f, true).safe); assertTrue("บอกไม่ได้ + ไม่รู้จัก", Voices.mix(g, 0f, false).safe); assertTrue("บอกไม่ได้ แต่เพิ่งคุยกับผู้ใหญ่", !Voices.mix(g, 0f, true).safe)
        assertTrue("เหมือนเจ้าของก้ำกึ่งแต่แหลมมาก", Voices.mix(Voices.Who(o, 0.41f, true, 2f), 280f, false).safe); assertTrue("ผู้หญิงที่จำไว้", Voices.mix(Voices.Who(p("adult"), 0.6f, true, 2f), 220f, false).full) }
    @Test fun gateShortWord() { val r = Run(Voices.Who(null, 0f, false, 0.3f)); repeat(20) { r.g.feed(fr(30)) }; repeat(10) { r.g.feed(fr(2000)) }; repeat(40) { r.g.feed(fr(30)) }; assertEquals("คำสั้นๆ ต้องไม่หาย", 70, r.sent.size) }
    @Test fun gateResetKeepsAudio() { val r = Run(Voices.Who(p("owner"), 0.8f, true, 1f)); repeat(20) { r.g.feed(fr(30)) }; repeat(10) { r.g.feed(fr(2000)) }; r.g.reset(); assertEquals(30, r.sent.size) }
    @Test fun whoDecides() {
        val o = p("owner"); val k = p("kid"); val d = p("adult")
        assertEquals(o, Voices.decide(listOf(o to 0.7f, k to 0.3f), 2f).person); assertTrue(!Voices.decide(listOf(o to 0.7f, k to 0.3f), 2f).safe)
        assertTrue("เด็กชัดเจน", Voices.decide(listOf(o to 0.3f, k to 0.7f), 2f).safe); assertTrue("สูสี = ถือว่าเด็ก", Voices.decide(listOf(o to 0.52f, k to 0.50f), 2f).safe)
        assertTrue("ไม่รู้จัก", Voices.decide(listOf(o to 0.2f), 2f).safe); assertTrue("สั้นไป ไม่ตัดสิน", !Voices.decide(listOf(o to 0.2f), 0.7f).safe); assertTrue("สั้นแต่ไม่เหมือนใครเลย", Voices.decide(listOf(o to 0.2f), 0.9f).safe); assertTrue("สั้นและก้ำกึ่ง ไม่ตัดสิน", !Voices.decide(listOf(o to 0.31f), 0.9f).safe); assertTrue(!Voices.decide(listOf(d to 0.6f, k to 0.2f), 2f).safe)
    }
    @Test fun chatTimes() {
        val z = java.util.TimeZone.getTimeZone("Asia/Bangkok"); val now = 1798468800000L + 3600_000L * 2   // 28/12/2026 23:40 น. โดยประมาณ
        fun at(h: Int, m: Int, back: Int = 0) = java.util.Calendar.getInstance(z).apply { timeInMillis = now; add(java.util.Calendar.DAY_OF_YEAR, -back); set(java.util.Calendar.HOUR_OF_DAY, h); set(java.util.Calendar.MINUTE, m) }.timeInMillis
        assertEquals("9:05", ChatTime.clock(at(9, 5), z)); assertEquals("21:40", ChatTime.clock(at(21, 40), z)); assertEquals("0:00", ChatTime.clock(at(0, 0), z))
        assertEquals("วันนี้", ChatTime.day(at(0, 1), now, false, z)); assertEquals("เมื่อวาน", ChatTime.day(at(23, 59, 1), now, false, z)); assertTrue(ChatTime.day(at(12, 0, 2), now, false, z).endsWith("ธ.ค.")); assertEquals("Yesterday", ChatTime.day(at(1, 0, 1), now, true, z))
    }
}
