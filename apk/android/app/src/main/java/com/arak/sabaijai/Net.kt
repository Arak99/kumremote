// Sabaijai — งานที่ต้องใช้เน็ต (เรียกจากเธรดเบื้องหลังเท่านั้น ห้ามเรียกบนเธรดหน้าจอ)
package com.arak.sabaijai

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

object Net {
    /** v2.54 ชุดทดสอบตั้งเป็น true = ให้ตัวกลางใช้ตัวสำรองฟรี (ไม่กินโควตา Gemini ที่ใช้จริง) */
    @Volatile var preferBackup = false
    class Fail(msg: String) : Exception(msg)

    private fun open(url: String, method: String = "GET", timeout: Int = 15000): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = timeout; readTimeout = timeout; useCaches = false
        }
    fun get(url: String, timeout: Int = 15000, headers: Map<String, String> = emptyMap()): String {
        val c = open(url, timeout = timeout)
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        try {
            if (c.responseCode !in 200..299) throw Fail("http ${c.responseCode}")
            return c.inputStream.bufferedReader(Charsets.UTF_8).readText()
        } finally { c.disconnect() }
    }
    fun post(url: String, body: String, timeout: Int = 20000): Pair<Int, String> {
        val c = open(url, "POST", timeout)
        c.doOutput = true; c.setRequestProperty("content-type", "text/plain; charset=utf-8")
        try {
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val txt = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader(Charsets.UTF_8)?.readText() ?: ""
            return code to txt
        } finally { c.disconnect() }
    }

    /** ชุดทดสอบใช้ตัวสำรองฟรี (ไม่กินโควตา Gemini) · ถ้าตัวสำรองหมดโควตาวันนี้ (4006) ลองใหม่ด้วยทางปกติ — แอปจริงไม่ได้ตั้ง preferBackup */
    private fun postAi(url: String, body: String, ms: Int): Pair<Int, String> {
        val r = post(url, body, ms)
        if (preferBackup && r.first !in 200..299 && r.second.contains("4006")) return post(url, JSONObject(body).apply { remove("prefer") }.toString(), ms)
        return r
    }
    /** ถามผู้ช่วย Gemini (ผ่านตัวกลาง สบายใจ v0.5) */
    fun ask(topic: String, text: String, en: Boolean): Cmd {
        val body = JSONObject().put("text", text).put("lang", if (en) "en" else "th").apply { if (preferBackup) put("prefer", "backup") }.toString()
        val (code, txt) = postAi("${Proto.RELAY}/t/$topic/ai", body, 40000)
        if (code == 429) throw Fail("busy")
        if (code !in 200..299) throw Fail(if (txt.contains(" 429 ")) "quota" else "ai $code ${txt.take(80)}")
        return Proto.fromAi(txt) ?: throw Fail("ai bad reply")
    }

    /** v2.49 ส่งเสียงที่อัดเอง (WAV) ให้ผู้ช่วย → (คำสั่ง, คำที่ได้ยิน) */
    fun askAudio(topic: String, wav: ByteArray, en: Boolean): Pair<Cmd, String> {
        val body = JSONObject().put("audio", android.util.Base64.encodeToString(wav, android.util.Base64.NO_WRAP)).put("lang", if (en) "en" else "th").apply { if (preferBackup) put("prefer", "backup") }.toString()
        val (code, txt) = postAi("${Proto.RELAY}/t/$topic/ai", body, 45000)
        if (code == 429) throw Fail("busy")
        if (code !in 200..299) throw Fail(if (txt.contains(" 429 ")) "quota" else "ai $code ${txt.take(80)}")
        val c = Proto.fromAi(txt) ?: throw Fail("ai bad reply")
        return c to (try { JSONObject(txt).optString("heard") } catch (e: Exception) { "" })
    }
    /** ช่องของแอปเอง (ครั้งแรก: สร้างชื่อสุ่มแล้วประกาศข้อความแรก ตัวกลางถึงจะรับ) — เรียกจากเธรดเบื้องหลัง */
    fun ensureAppTopic(st: Store): String {
        if (st.topic.isNotEmpty()) return st.topic
        if (st.appTopic.isNotEmpty()) return st.appTopic
        val abc = "abcdefghijklmnopqrstuvwxyz0123456789"; val r = java.security.SecureRandom()
        val t = "sbjp_" + (1..24).map { abc[r.nextInt(abc.length)] }.joinToString("")
        val (code, _) = post("${Proto.RELAY}/t/$t/pub", "📱 แอปสบายใจ v${Proto.VERSION} (${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}) เริ่มใช้")
        if (code !in 200..299) throw Fail("pub $code")
        st.appTopic = t; return t
    }
    /** v2.49 เลือกเพลงตามโทน (ตัวกลาง v0.6 /songs) → {"mood","pick":[…],"songs":[{"t","a"}]} */
    fun songs(topic: String, want: String, seed: List<String>, cand: List<String>, avoid: List<String>, n: Int, en: Boolean): JSONObject {
        val body = JSONObject().put("want", want).put("seed", org.json.JSONArray(seed)).put("cand", org.json.JSONArray(cand))
            .put("avoid", org.json.JSONArray(avoid)).put("n", n).put("lang", if (en) "en" else "th").apply { if (preferBackup) put("prefer", "backup") }.toString()
        val (code, txt) = postAi("${Proto.RELAY}/t/$topic/songs", body, 40000)
        if (code !in 200..299) throw Fail("songs $code ${txt.take(80)}")
        return JSONObject(txt)
    }

    /** ค้นเพลงบน YouTube → (videoId, ชื่อ) หรือ null */
    fun search(q: String): Pair<String, String>? {
        for (i in 0 until 3) {   // บางครั้ง YouTube ส่งหน้าที่ไม่มีผลค้นหา → ลองใหม่สูงสุด 3 ครั้ง
            val r = try { searchOnce(q) } catch (e: Exception) { if (i == 2) throw e; null }
            if (r != null) return r
            Thread.sleep(600)
        }
        return null
    }
    private fun searchOnce(q: String): Pair<String, String>? {
        val html = get("https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8") + "&hl=th&gl=TH", 15000,
            mapOf("User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36",
                "Accept-Language" to "th,en;q=0.8", "Cookie" to "CONSENT=YES+1; SOCS=CAI"))
        return Proto.firstVideo(html)
    }

    /** ส่งข้อความไปคอมร้าน แล้วรอคอมตอบ (🎵… หรือ 🖥️⚠…) ไม่เกิน waitSec วินาที → ข้อความตอบ หรือ null = คอมไม่ตอบ */
    fun toPc(topic: String, text: String, waitSec: Int, accept: (String) -> Boolean): String? {
        val last = JSONObject(get("${Proto.RELAY}/t/$topic/sub?since=-1")).optLong("last", 0)
        val (code, _) = post("${Proto.RELAY}/t/$topic/pub", text)
        if (code !in 200..299) throw Fail("pub $code")
        var since = last; val end = System.currentTimeMillis() + waitSec * 1000L
        while (System.currentTimeMillis() < end) {
            val left = ((end - System.currentTimeMillis()) / 1000).toInt().coerceIn(1, 25)
            val j = JSONObject(get("${Proto.RELAY}/t/$topic/sub?since=$since&wait=$left", (left + 10) * 1000))
            val a = j.getJSONArray("messages")
            for (i in 0 until a.length()) { val b = a.getJSONObject(i).optString("body"); if (accept(b)) return b }
            since = j.optLong("last", since)
        }
        return null
    }

    /** เช็กเวอร์ชันล่าสุดบนหน้าเว็บ → "2.47" หรือ null */
    fun latest(): String? = try { JSONObject(get(Proto.PAGE + "version.json?t=" + System.currentTimeMillis(), 10000)).optString("android").ifEmpty { null } } catch (e: Exception) { null }

    /** โหลดไฟล์แอปรุ่นใหม่ บอกความคืบหน้า 0–100 */
    fun download(url: String, to: File, progress: (Int) -> Unit) {
        val c = open(url, timeout = 30000)
        try {
            if (c.responseCode !in 200..299) throw Fail("http ${c.responseCode}")
            val total = c.contentLength.toLong(); var got = 0L; var lastP = -1
            to.parentFile?.mkdirs()
            c.inputStream.use { inp -> to.outputStream().use { out ->
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val n = inp.read(buf); if (n < 0) break
                    out.write(buf, 0, n); got += n
                    if (total > 0) { val p = (got * 100 / total).toInt(); if (p != lastP) { lastP = p; progress(p) } }
                }
            } }
            if (total > 0 && got != total) throw Fail("short")
        } finally { c.disconnect() }
    }
}
