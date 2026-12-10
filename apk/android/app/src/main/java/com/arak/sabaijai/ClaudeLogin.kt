// Sabaijai v2.50 — ล็อกอิน claude.ai ครั้งเดียวในแอป (หน้าเว็บจริงของ claude.ai) เพื่ออ่านตัวเลขการใช้ Claude
// ข้อมูลล็อกอิน (คุกกี้) เก็บในมือถือเท่านั้น · Google ไม่ยอมให้ล็อกอินในหน้าต่างแอป → ใช้ "ดำเนินการต่อด้วยอีเมล" (ได้รหัสทางอีเมล)
package com.arak.sabaijai

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class ClaudeLogin : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var web: WebView
    private var done = false
    @Volatile private var probing = false; private var lastProbe = 0L

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        L.load(this); Ui.apply(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.bg) }
        val d = resources.displayMetrics.density
        // v2.54: claude.ai ส่ง "ลิงก์" ทางอีเมล (ไม่ใช่รหัส) — กดลิงก์ในแอปอีเมลจะไปเปิดใน Chrome ไม่ใช่ในแอปนี้
        //        → ให้ "คัดลอกลิงก์" แล้วกลับมาแอป: แอปเห็นลิงก์ในคลิปบอร์ดแล้วเปิดเองในหน้านี้ (ล็อกอินทันที ไม่ต้องใช้รหัส)
        //        ถ้ากดลิงก์ไปแล้วเห็นรหัส 6 หลัก → คัดลอกรหัสแล้วกลับมา แอปกรอกรหัสให้เอง
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP
            setBackgroundColor(Ui.card); setPadding((14 * d).toInt(), (10 * d).toInt(), (6 * d).toInt(), (10 * d).toInt())
        }
        bar.addView(TextView(this).apply {
            text = L.t("ล็อกอิน claude.ai (ทำครั้งเดียว)\n1) กด “ดำเนินการต่อด้วยอีเมล” ใส่อีเมล (ปุ่ม Google ใช้ในแอปไม่ได้)\n2) เปิดอีเมลจาก Claude → กดค้างที่ปุ่มลิงก์ → “คัดลอกลิงก์”\n3) กลับมาแอปนี้ — แอปล็อกอินให้เอง (ถ้าเห็นรหัส 6 หลัก คัดลอกรหัสมาก็ได้)",
                "Sign in to claude.ai (once)\n1) Tap “Continue with email” (Google doesn't work inside apps)\n2) In the Claude email, long-press the sign-in button → “Copy link”\n3) Come back here — the app signs you in (a copied 6-digit code works too)")
            setTextColor(Ui.ink); textSize = 13f; typeface = Ui.font(this@ClaudeLogin)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(TextView(this).apply {
            text = "✕"; setTextColor(Ui.accent); textSize = 22f; setPadding((14 * d).toInt(), 0, (10 * d).toInt(), 0)
            setOnClickListener { finish() }
        })
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
        // v2.56 แถบสถานะ: กำลังโหลด xx% / โหลดไม่ขึ้น (แตะ = ลองใหม่) — เดิมหน้าขาวเฉยๆ ไม่รู้ว่าเกิดอะไร
        stT = TextView(this).apply {
            setTextColor(Ui.accent); textSize = 13f; typeface = Ui.font(this@ClaudeLogin, 500); setBackgroundColor(Ui.bg)
            setPadding((14 * d).toInt(), (8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt())
            setOnClickListener { reload() }
        }
        root.addView(stT, LinearLayout.LayoutParams(-1, -2))
        CookieManager.getInstance().setAcceptCookie(true)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true; settings.domStorageEnabled = true; settings.databaseEnabled = true
            settings.loadWithOverviewMode = true; settings.useWideViewPort = true
            // v2.56 claude.ai (Cloudflare) มักค้างหน้าขาวกับหน้าต่างในแอป ("; wv") → บอกเป็น Chrome มือถือธรรมดา
            settings.userAgentString = ClaudeUsage.clean(settings.userAgentString)
            setBackgroundColor(Color.BLACK)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(v: WebView, url: String, fav: android.graphics.Bitmap?) { loaded = false; Diag.log(this@ClaudeLogin, "claude login: start ${url.take(80)}") }
                override fun onPageFinished(v: WebView, url: String) {
                    loaded = true; status(""); Diag.log(this@ClaudeLogin, "claude login: finished ${url.take(80)} · ${v.title?.take(40)}")
                    // หน้าว่างจริงไหม (ไม่มีตัวหนังสือเลย = Cloudflare/หน้าเว็บค้าง)
                    h.postDelayed({ if (!done && !isFinishing) v.evaluateJavascript("(document.body&&document.body.innerText||'').trim().length") { n ->
                        Diag.log(this@ClaudeLogin, "claude login: text=$n title=${v.title?.take(40)}")
                        if ((n.trim('"').toIntOrNull() ?: 0) < 5) status(L.t("หน้า claude.ai ยังว่างอยู่ — แตะตรงนี้เพื่อโหลดใหม่", "claude.ai is still blank — tap here to reload")) } }, 6000)
                }
                override fun onReceivedError(v: WebView, rq: android.webkit.WebResourceRequest, e: android.webkit.WebResourceError) {
                    if (rq.isForMainFrame) { Diag.log(this@ClaudeLogin, "claude login: error ${e.errorCode} ${e.description}"); status(L.t("โหลด claude.ai ไม่ได้ (${e.description}) — แตะเพื่อลองใหม่", "Couldn't load claude.ai (${e.description}) — tap to retry")) }
                }
                override fun onReceivedHttpError(v: WebView, rq: android.webkit.WebResourceRequest, r: android.webkit.WebResourceResponse) {
                    if (rq.isForMainFrame) Diag.log(this@ClaudeLogin, "claude login: http ${r.statusCode} ${rq.url.toString().take(80)}")
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(v: WebView, p: Int) { if (!loaded && p < 100) status(L.t("กำลังโหลด claude.ai… $p%", "Loading claude.ai… $p%")) }
            }
        }
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        reload()
        h.post(check)
    }
    private lateinit var stT: TextView
    private var loaded = false
    private fun status(s: String) { stT.text = s; stT.visibility = if (s.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE }
    private fun reload() {
        loaded = false; status(L.t("กำลังโหลด claude.ai…", "Loading claude.ai…"))
        web.loadUrl(ClaudeUsage.base + "/login")
        // 25 วิแล้วยังไม่ขึ้น → บอกตรงๆ + แตะลองใหม่
        h.postDelayed({ if (!loaded && !done && !isFinishing) { Diag.log(this, "claude login: timeout"); status(L.t("claude.ai ไม่ตอบ — เช็กเน็ต แล้วแตะตรงนี้เพื่อลองใหม่", "claude.ai isn't responding — check the internet, then tap here")) } }, 25000)
    }
    internal fun pageTextForTest(cb: (String) -> Unit) = web.evaluateJavascript("(document.title+' | '+(document.body&&document.body.innerText||'').slice(0,200))") { cb(it) }

    /** ล็อกอินสำเร็จ (มีคุกกี้ sessionKey) → อ่านตัวเลขทันที แล้วปิดหน้านี้ */
    private val check = object : Runnable {
        override fun run() {
            if (done || isFinishing) return
            // v2.56 ล็อกอินเสร็จแล้วแต่คุกกี้ไม่ได้ชื่อ sessionKey → ลองอ่านตัวเลขดูเลย (ทุก 4 วิ ถ้าออกจากหน้าล็อกอินแล้ว) อ่านได้ = ล็อกอินสำเร็จ
            val path = try { android.net.Uri.parse(web.url ?: "").path ?: "" } catch (e: Exception) { "" }
            if (!ClaudeUsage.loggedIn() && !probing && ClaudeUsage.hasCookie() && System.currentTimeMillis() - lastProbe > 4000 &&
                !Regex("^/(login|magic|verify|auth|oauth|onboarding|sso)").containsMatchIn(path)) {
                probing = true; lastProbe = System.currentTimeMillis()
                Thread { val r = ClaudeUsage.fetch(this@ClaudeLogin); Diag.log(this@ClaudeLogin, "claude login: probe $path err=${r.err}"); probing = false }.start()
            }
            if (ClaudeUsage.loggedIn()) {
                done = true; CookieManager.getInstance().flush()
                val st = Store(this@ClaudeLogin); st.claudeOrg = ""; st.claudeOn = true
                Toast.makeText(this@ClaudeLogin, L.t("ล็อกอินแล้ว ✓ กำลังอ่านตัวเลข…", "Signed in ✓ reading usage…"), Toast.LENGTH_SHORT).show()
                Thread { val r = ClaudeUsage.update(this@ClaudeLogin); ClaudeUsage.schedule(this@ClaudeLogin)
                    h.post { if (r.err != "") Toast.makeText(this@ClaudeLogin, ClaudeUsage.errText(r.err), Toast.LENGTH_LONG).show(); MainActivity.current?.refreshClaude(); finish() } }.start()
                return
            }
            h.postDelayed(this, 1000)
        }
    }
    /** กลับมาที่แอป → ดูคลิปบอร์ด: ลิงก์ล็อกอินจากอีเมล = เปิดในหน้านี้ · รหัส 6 หลัก = กรอกให้ */
    private var lastClip = ""
    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (!has || done) return
        h.postDelayed({ useClip() }, 300)
    }
    private fun useClip() {
        if (done || isFinishing) return
        val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val txt = try { cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim() ?: "" } catch (e: Exception) { "" }
        if (txt.isEmpty() || txt == lastClip) return
        val url = Regex("https?://\\S+").find(txt)?.value
        if (url != null && (url.contains("claude.ai") || url.contains("anthropic.com"))) {
            lastClip = txt
            Toast.makeText(this, L.t("เจอลิงก์จากอีเมล — กำลังล็อกอิน…", "Found the email link — signing in…"), Toast.LENGTH_SHORT).show()
            web.loadUrl(url); return
        }
        val code = Regex("(?<!\\d)(\\d{6})(?!\\d)").find(txt)?.groupValues?.get(1)
        if (code != null && txt.length <= 40) {
            lastClip = txt
            web.evaluateJavascript("""(function(){var i=document.querySelector('input[autocomplete="one-time-code"],input[inputmode="numeric"],input[name*="code" i],input[id*="code" i]');
                if(!i){var a=document.querySelectorAll('input[type="text"],input:not([type])');if(a.length==1)i=a[0];}
                if(!i)return 'no';var s=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set;s.call(i,'$code');
                i.dispatchEvent(new Event('input',{bubbles:true}));i.dispatchEvent(new Event('change',{bubbles:true}));
                var f=i.form;var b=f?f.querySelector('button[type="submit"]'):null;if(b)setTimeout(function(){b.click()},300);return 'ok';})()""") { r ->
                if (r.contains("ok")) Toast.makeText(this, L.t("กรอกรหัส $code ให้แล้ว", "Filled in code $code"), Toast.LENGTH_SHORT).show()
                else Toast.makeText(this, L.t("ยังไม่เจอช่องใส่รหัส — กดไปหน้าใส่รหัสก่อน แล้วกลับมาใหม่", "No code box yet — open the code screen first"), Toast.LENGTH_LONG).show()
            }
        }
    }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (web.canGoBack()) web.goBack() else super.onBackPressed() }
    override fun onDestroy() { h.removeCallbacks(check); web.destroy(); super.onDestroy() }
}
