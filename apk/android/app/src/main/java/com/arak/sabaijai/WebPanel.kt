// Sabaijai v2.53 — หน้าเว็บเดิมของสบายใจ "ในแอป" สำหรับงานที่ซับซ้อน: วาดตัวละคร / ทำตัวละครจากรูป / เลือกหน้าโชว์ (มีภาพตัวอย่าง)
// เปิดหน้า arak99.github.io/kumremote/?app=1&open=<char|screen>#<topic> ใน WebView ของแอป → ไม่ต้องมีไอคอนแอปเว็บแยก
// ปิดหน้าตั้งค่าในเว็บ = กลับแอป (เว็บเปิด sabaijai://close) · เลือกรูปจากมือถือได้ (ตัวเลือกไฟล์ของ Android)
package com.arak.sabaijai

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient

class WebPanel : Activity() {
    private lateinit var web: WebView
    private var pick: ValueCallback<Array<Uri>>? = null
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ui.apply(this); window.statusBarColor = Ui.bg
        val topic = Store(this).topic
        val open = intent.getStringExtra("open") ?: "char"
        web = WebView(this)
        web.settings.javaScriptEnabled = true; web.settings.domStorageEnabled = true
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url
                if (u.scheme == "sabaijai") { finish(); return true }
                if (u.host == "arak99.github.io") return false
                try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (_: Exception) {}
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                pick?.onReceiveValue(null); pick = cb
                return try { startActivityForResult(p.createIntent(), 21); true } catch (e: Exception) { pick = null; false }
            }
        }
        setContentView(web)
        web.loadUrl(Proto.PAGE.replace(Regex("apk/?$"), "") + "?app=1&open=$open#" + topic)
    }
    override fun onActivityResult(rq: Int, rs: Int, data: Intent?) {
        if (rq == 21) { pick?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(rs, data)); pick = null; return }
        super.onActivityResult(rq, rs, data)
    }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (web.canGoBack()) web.goBack() else super.onBackPressed() }
}
