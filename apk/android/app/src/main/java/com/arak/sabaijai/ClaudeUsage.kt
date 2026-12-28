// Sabaijai v2.50 — "จอใช้ Claude": อ่านตัวเลขการใช้ Claude (รอบนี้ 5 ชม. / ทั้งสัปดาห์) จากบัญชี claude.ai ในมือถือ
// แล้วส่งเฉพาะตัวเลข % ไปบอร์ดผ่านตัวกลางสบายใจ (ช่องลับ sbjc_… ที่คำนวณจาก topic — ไม่เปิดเผยชื่อ topic จริง) — ข้อมูลล็อกอินอยู่ในมือถือเท่านั้น ไม่ส่งออกไปไหน
// ไม่มีช่องทางทางการ: อ่านตัวเลขเดียวกับหน้า Settings › Usage ของ claude.ai → ถ้า Claude เปลี่ยนเว็บ แอปจะบอกเป็นภาษาคน
package com.arak.sabaijai

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebSettings
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object ClaudeUsage {
    /** ที่อยู่ claude.ai (ชุดทดสอบเปลี่ยนเป็นเว็บจำลองได้) */
    @Volatile var base = "https://claude.ai"
    const val EVERY_MS = 5 * 60_000L
    private fun log(s: String) = android.util.Log.i("SBJ_CLAUDE", s)

    /** ผลล่าสุด: s/w = % รอบนี้/สัปดาห์ (null = ไม่มี), sr/wr = เวลารีเซ็ต (วินาที), err = รหัสปัญหา */
    data class R(val s: Int?, val sr: Long, val w: Int?, val wr: Long, val at: Long, val err: String = "") {
        fun json(): JSONObject = JSONObject().put("v", 1).put("s", s ?: JSONObject.NULL).put("sr", sr).put("w", w ?: JSONObject.NULL).put("wr", wr).put("at", at).put("err", err)
    }

    /** v2.56 UA เดียวกับหน้าล็อกอิน (ตัด "; wv" ออก) — คุกกี้ Cloudflare ผูกกับ UA ต้องตรงกัน */
    fun ua(ctx: android.content.Context): String = clean(try { WebSettings.getDefaultUserAgent(ctx) } catch (e: Exception) { "Mozilla/5.0 (Linux; Android)" })
    fun clean(u: String) = u.replace("; wv)", ")").replace(Regex(" Version/\\d+(\\.\\d+)*"), "")
    private fun cookie(): String = (try { CookieManager.getInstance().getCookie(base) } catch (e: Exception) { null }).orEmpty()
    /** v2.56 เคยอ่านได้ด้วยคุกกี้ชุดนี้ (โหลดจากเครื่องตอนเปิดแอป) */
    @Volatile var proven = false
    fun init(ctx: Context) { proven = Store(ctx).claudeOk }
    /** ล็อกอินแล้ว = มีคุกกี้ sessionKey หรือ (มีคุกกี้ + เคยอ่านตัวเลขได้) — claude.ai อาจเปลี่ยนชื่อคุกกี้ เลยไม่พึ่งชื่ออย่างเดียว */
    fun loggedIn(): Boolean { val c = cookie(); return c.contains("sessionKey=") || (c.isNotEmpty() && proven) }
    fun hasCookie(): Boolean = cookie().isNotEmpty()
    fun logout() { proven = false; try { val cm = CookieManager.getInstance(); cm.removeAllCookies(null); cm.flush() } catch (_: Exception) {} }

    /** ข้อความภาษาคนของรหัสปัญหา */
    fun errText(e: String) = when (e) {
        "" -> ""
        "login" -> L.t("อ่านตัวเลข Claude ไม่ได้ — ล็อกอิน claude.ai ใหม่", "Can't read Claude usage — sign in to claude.ai again")
        "blocked" -> L.t("claude.ai ไม่ยอมให้อ่านตอนนี้ — ตัวเลขเป็นค่าเก่า แตะที่นี่เพื่อลองใหม่", "claude.ai refused for now — numbers are old. Tap here to retry")
        "web" -> L.t("Claude เปลี่ยนหน้าเว็บ — อ่านตัวเลขไม่ได้ (ต้องแก้แอป)", "Claude changed its website — can't read the numbers (app needs a fix)")
        "net" -> L.t("ไม่มีเน็ต — จะลองใหม่เอง", "No internet — will retry")
        else -> e
    }

    private fun get(path: String, ua: String, cookie: String): Pair<Int, String> {
        val c = (URL(base + path).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000; readTimeout = 20000; instanceFollowRedirects = false
            setRequestProperty("Cookie", cookie); setRequestProperty("User-Agent", ua)
            setRequestProperty("Accept", "application/json"); setRequestProperty("anthropic-client-platform", "web_claude_ai")
            setRequestProperty("Referer", "$base/settings/usage")
        }
        val code = c.responseCode
        val txt = try { (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: "" } catch (e: Exception) { "" }
        return code to txt
    }
    private fun iso(s: String?): Long = try { if (s.isNullOrEmpty() || s == "null") 0 else java.time.OffsetDateTime.parse(s).toEpochSecond() } catch (e: Exception) { 0 }
    private fun pct(o: JSONObject?): Int? = if (o == null || o.isNull("utilization")) null else Math.round(o.optDouble("utilization", 0.0)).toInt().coerceIn(0, 100)

    /** อ่านตัวเลข (เรียกจากเธรดเบื้องหลัง) */
    fun fetch(ctx: Context): R {
        val now = System.currentTimeMillis() / 1000
        val cookie = try { CookieManager.getInstance().getCookie(base) } catch (e: Exception) { null }
        if (cookie.isNullOrEmpty()) return R(null, 0, null, 0, now, "login")
        val ua = ua(ctx)
        val st = Store(ctx)
        return try {
            var org = st.claudeOrg
            if (org.isEmpty()) {
                val (c, t) = get("/api/organizations", ua, cookie)
                if (c == 401 || c == 403 && t.trimStart().startsWith("{")) { proven = false; st.claudeOk = false; return R(null, 0, null, 0, now, "login") }
                if (c == 403 || c == 429 || c >= 500 || t.trimStart().startsWith("<")) return R(null, 0, null, 0, now, "blocked")
                val arr = try { JSONArray(t) } catch (e: Exception) { return R(null, 0, null, 0, now, "web") }
                var pick: JSONObject? = null
                for (i in 0 until arr.length()) { val o = arr.getJSONObject(i); val cap = o.optJSONArray("capabilities")?.toString() ?: ""; if (pick == null || cap.contains("\"chat\"") && !(pick.optJSONArray("capabilities")?.toString() ?: "").contains("\"chat\"")) pick = o }
                org = pick?.optString("uuid").orEmpty()
                if (org.isEmpty()) return R(null, 0, null, 0, now, "web")
                st.claudeOrg = org
            }
            val (c, t) = get("/api/organizations/$org/usage", ua, cookie)
            if (c == 404) { st.claudeOrg = ""; return R(null, 0, null, 0, now, "web") }
            if (c == 401 || c == 403 && t.trimStart().startsWith("{")) { st.claudeOrg = ""; proven = false; st.claudeOk = false; return R(null, 0, null, 0, now, "login") }
            if (c == 403 || c == 429 || c >= 500 || t.trimStart().startsWith("<")) return R(null, 0, null, 0, now, "blocked")
            val j = try { JSONObject(t) } catch (e: Exception) { return R(null, 0, null, 0, now, "web") }
            val five = j.optJSONObject("five_hour"); val week = j.optJSONObject("seven_day")
            if (five == null && week == null) return R(null, 0, null, 0, now, "web")
            if (!proven) { proven = true; st.claudeOk = true }
            R(pct(five), iso(five?.optString("resets_at")), pct(week), iso(week?.optString("resets_at")), now)
        } catch (e: java.io.IOException) { R(null, 0, null, 0, now, "net") }
    }

    /** v2.52 ชื่อช่องที่บอร์ดอ่าน (บอร์ดอ่านแบบ http ธรรมดา เพราะหน่วยความจำน้อย) → ใช้ชื่อลับที่คำนวณจาก topic
     *  คนที่เห็นชื่อช่องนี้จะย้อนหา topic จริง (ที่ใช้สั่งคอม) ไม่ได้ · บอร์ด/KumCom คำนวณแบบเดียวกัน: sbjc_ + sha256("<topic>|<kind>") 24 ตัวแรก */
    fun boardCh(topic: String, kind: String): String {
        val h = java.security.MessageDigest.getInstance("SHA-256").digest("$topic|$kind".toByteArray(Charsets.UTF_8))
        return "sbjc_" + h.joinToString("") { "%02x".format(it) }.take(24)
    }

    /** v2.52 ปิดสวิตช์/ออกจากระบบ → บอกบอร์ดให้ล้างตัวเลข ({"none":true}) ไม่ให้ค้างตัวเลขเก่า (เรียกจากเธรดเบื้องหลัง) */
    fun clearBoard(ctx: Context) {
        val st = Store(ctx)
        if (st.topic.isEmpty()) return
        try { Net.post("${Proto.RELAY}/t/${boardCh(st.topic, "claude")}/pub", "{\"v\":1,\"none\":true}") } catch (e: Exception) { log("clear: $e") }
    }

    /** v2.60 อ่านตัวเลขผ่าน WebView ซ่อน (เปิดหน้า API ของ claude.ai ตรงๆ แล้วอ่านตัวหนังสือในหน้า) — เรียกจากเธรดเบื้องหลัง รอไม่เกิน 35 วิ */
    fun fetchWeb(ctx: Context): R {
        val now = System.currentTimeMillis() / 1000
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return R(null, 0, null, 0, now, "blocked")
        val st = Store(ctx)
        val done = java.util.concurrent.CountDownLatch(1)
        var res = R(null, 0, null, 0, now, "blocked")
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        var wv: android.webkit.WebView? = null
        h.post {
            try {
                val w = android.webkit.WebView(ctx.applicationContext); wv = w
                w.settings.javaScriptEnabled = true; w.settings.domStorageEnabled = true; w.settings.userAgentString = ua(ctx)
                fun finish(r: R) { if (done.count > 0) { res = r; done.countDown() } }
                w.webViewClient = object : android.webkit.WebViewClient() {
                    override fun onPageFinished(v: android.webkit.WebView, url: String) {
                        if (!url.contains("/api/organizations")) return
                        v.evaluateJavascript("(function(){return document.body?document.body.innerText:''})()") { js ->
                            val t = try { JSONArray("[$js]").getString(0) } catch (e: Exception) { "" }.trim()
                            if (!t.startsWith("{") && !t.startsWith("[")) return@evaluateJavascript   // หน้าด่าน Cloudflare → รอหน้าถัดไป
                            if (!url.contains("/usage")) {
                                val arr = try { JSONArray(t) } catch (e: Exception) { return@evaluateJavascript finish(R(null, 0, null, 0, now, if (t.contains("permission") || t.contains("auth")) "login" else "web")) }
                                var org = ""
                                for (i in 0 until arr.length()) { val o = arr.getJSONObject(i); if (org.isEmpty() || (o.optJSONArray("capabilities")?.toString() ?: "").contains("\"chat\"")) org = o.optString("uuid") }
                                if (org.isEmpty()) return@evaluateJavascript finish(R(null, 0, null, 0, now, "web"))
                                st.claudeOrg = org; v.loadUrl("$base/api/organizations/$org/usage")
                            } else {
                                val j = try { JSONObject(t) } catch (e: Exception) { return@evaluateJavascript finish(R(null, 0, null, 0, now, "web")) }
                                if (j.has("error") && !j.has("five_hour")) { st.claudeOrg = ""; return@evaluateJavascript finish(R(null, 0, null, 0, now, "login")) }
                                val five = j.optJSONObject("five_hour"); val week = j.optJSONObject("seven_day")
                                if (five == null && week == null) return@evaluateJavascript finish(R(null, 0, null, 0, now, "web"))
                                proven = true; st.claudeOk = true
                                finish(R(pct(five), iso(five?.optString("resets_at")), pct(week), iso(week?.optString("resets_at")), now))
                            }
                        }
                    }
                }
                val org = st.claudeOrg
                w.loadUrl(if (org.isEmpty()) "$base/api/organizations" else "$base/api/organizations/$org/usage")
            } catch (e: Exception) { log("web: $e"); done.countDown() }
        }
        try { done.await(35, java.util.concurrent.TimeUnit.SECONDS) } catch (_: InterruptedException) {}
        h.post { try { wv?.stopLoading(); wv?.destroy() } catch (_: Exception) {} }
        return res
    }

    /** อ่าน + เก็บ + ส่งไปบอร์ด (เรียกจากเธรดเบื้องหลัง) */
    fun update(ctx: Context): R {
        val st = Store(ctx)
        var r = fetch(ctx)
        // v2.60 claude.ai กันการอ่านแบบตรง (Cloudflare) → อ่านผ่านเบราว์เซอร์ในแอปแบบซ่อน (ใช้การล็อกอินเดียวกัน ผ่านด่านได้เหมือนเปิดเว็บเอง)
        var via = "direct"
        if (r.err == "blocked" || r.err == "web") { val w = fetchWeb(ctx); if (w.err == "" || r.err == "web") { r = w; via = "web" } }
        log("fetch s=${r.s} w=${r.w} err=${r.err} via=$via")
        Diag.log(ctx, "claude usage: s=${r.s} w=${r.w} err=${r.err.ifEmpty { "-" }} via=$via linked=${st.topic.isNotEmpty()} on=${st.claudeOn}")
        // อ่านไม่ได้ชั่วคราว (เน็ต/โดนกัน) → เก็บตัวเลขเดิมไว้ บอร์ดจะบอกเองว่าข้อมูลเก่า
        if (r.err == "" ) st.claudeLast = r.json().toString()
        st.claudeErr = r.err; st.claudeTry = System.currentTimeMillis()
        if (st.claudeOn && st.topic.isNotEmpty() && (r.err == "" || r.err == "login" || r.err == "web" || (r.err == "blocked" && st.claudeLast.isNotEmpty()))) {
            val body = if (r.err == "") r.json() else (try { JSONObject(st.claudeLast) } catch (e: Exception) { JSONObject().put("v", 1) }).put("err", r.err)
            try { val (code, _) = Net.post("${Proto.RELAY}/t/${boardCh(st.topic, "claude")}/pub", body.toString()); if (code in 200..299) st.claudeSent = System.currentTimeMillis() } catch (e: Exception) { log("send: $e") }
        }
        return r
    }

    /** ตั้งปลุกครั้งถัดไป (~5 นาที; มือถือพักนาน Android อาจเลื่อนออกไป) — ปิดสวิตช์ = ยกเลิก */
    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(ctx, 41, Intent(ctx, UsageAlarm::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        am.cancel(pi)
        if (!Store(ctx).claudeOn) return
        val at = System.currentTimeMillis() + EVERY_MS
        if (Build.VERSION.SDK_INT >= 23) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) else am.set(AlarmManager.RTC_WAKEUP, at, pi)
    }
}

/** ปลุกทุก ~5 นาที / หลังเปิดเครื่อง / หลังอัปเดตแอป → อ่านแล้วส่ง แล้วตั้งครั้งถัดไป */
class UsageAlarm : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val st = Store(ctx)
        VoiceService.nudge(ctx)   // v3.3 หลังอัปเดต/เปิดเครื่อง หรือระบบปิดตัวฟังไป → บอกให้รู้
        if (!st.claudeOn) return
        val pr = goAsync()
        Thread {
            try { L.load(ctx); ClaudeUsage.update(ctx) } catch (e: Exception) { android.util.Log.w("SBJ_CLAUDE", "alarm: $e") }
            ClaudeUsage.schedule(ctx); pr.finish()
        }.start()
    }
}
