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

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        L.load(this); Ui.apply(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.bg) }
        val d = resources.displayMetrics.density
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Ui.accent); setPadding((14 * d).toInt(), (10 * d).toInt(), (6 * d).toInt(), (10 * d).toInt())
        }
        bar.addView(TextView(this).apply {
            text = L.t("ล็อกอิน claude.ai — ใช้ “ดำเนินการต่อด้วยอีเมล” แล้วใส่รหัสจากอีเมล (Google ไม่ยอมให้ล็อกอินในแอป) · ข้อมูลล็อกอินอยู่ในมือถือนี้เท่านั้น",
                "Sign in to claude.ai — use “Continue with email” and enter the code from your email (Google sign-in doesn't work inside apps) · your sign-in stays on this phone")
            setTextColor(Color.WHITE); textSize = 13f
        }, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(TextView(this).apply {
            text = "✕"; setTextColor(Color.WHITE); textSize = 20f; setPadding((14 * d).toInt(), 0, (10 * d).toInt(), 0)
            setOnClickListener { finish() }
        })
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
        CookieManager.getInstance().setAcceptCookie(true)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true; settings.domStorageEnabled = true
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = WebViewClient(); webChromeClient = WebChromeClient()
        }
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        web.loadUrl(ClaudeUsage.base + "/login")
        h.post(check)
    }

    /** ล็อกอินสำเร็จ (มีคุกกี้ sessionKey) → อ่านตัวเลขทันที แล้วปิดหน้านี้ */
    private val check = object : Runnable {
        override fun run() {
            if (done || isFinishing) return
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
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (web.canGoBack()) web.goBack() else super.onBackPressed() }
    override fun onDestroy() { h.removeCallbacks(check); web.destroy(); super.onDestroy() }
}
