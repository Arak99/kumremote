// Sabaijai v3.8 — แผงเลือกสีเอง (วงสีรุ้งในตั้งค่า): วงล้อเฉดสี เลื่อนขึ้นจากล่าง ทั้งแอปเปลี่ยนตามนิ้วทันที · "ใช้สีนี้" = เก็บ · แตะข้างนอก/ปุ่มกลับ = กลับสีเดิม
package com.arak.sabaijai

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout

class ColorSheet(private val a: MainActivity) {
    private var dlg: Dialog? = null; private var wheel: HueWheel? = null; private var use: (() -> Unit)? = null
    private var lastPaint = 0L; private var queued = false

    fun open() {
        if (dlg?.isShowing == true) return
        val s = a.store; val c0 = s.color; val h0 = s.ownHue
        // ยังไม่เคยเลือกเอง = เริ่มจากสีที่ใช้อยู่ จอไม่เปลี่ยนวูบ
        if (s.ownHue < 0) s.ownHue = Ui.hue
        s.color = Tone.OWN; a.rebuildUi()
        val d = Dialog(a); dlg = d; var keep = false
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(a.dp(16), a.dp(20), a.dp(16), a.dp(16)); isClickable = true }
        fun face() { box.background = GradientDrawable().apply { val r = a.dpf(24f); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f); setColor(Ui.card); setStroke(a.dp(1), Ui.line) } }
        val btnBox = LinearLayout(a)
        fun btn() { btnBox.removeAllViews(); btnBox.addView(a.btn(L.t("ใช้สีนี้", "Use this color"), "check") { use?.invoke() }, LinearLayout.LayoutParams(-1, a.dp(52))) }
        use = { keep = true; d.dismiss() }
        val w = HueWheel(a, s.ownHue) { h -> s.ownHue = h; Ui.apply(a); face(); btn(); page() }; wheel = w
        w.contentDescription = L.t("วงล้อสี ลากเพื่อเลือกสี", "Color wheel, drag to choose")
        box.addView(w, LinearLayout.LayoutParams(a.dp(212), a.dp(212))); box.addView(btnBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = a.dp(16) })
        face(); btn()
        d.setContentView(box)
        d.window?.run { setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT)); setGravity(Gravity.BOTTOM); clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); setWindowAnimations(android.R.style.Animation_InputMethod) }   // ไม่ทำฉากหลังมืด จะได้เห็นสีจริงทั้งหน้า
        d.setOnDismissListener { dlg = null; wheel = null; use = null; if (!keep) { s.color = c0; s.ownHue = h0 }; a.rebuildUi() }
        d.show(); d.window?.setLayout(-1, -2)
    }
    /** วาดหน้าข้างหลังตามสีใหม่ ไม่ถี่กว่า ~8 ครั้ง/วินาที (วงล้อเองลื่นตามนิ้วตลอด) */
    private fun page() {
        if (queued) return
        val wait = 120 - (System.currentTimeMillis() - lastPaint)
        queued = true; a.window.decorView.postDelayed({ queued = false; lastPaint = System.currentTimeMillis(); if (dlg != null) a.rebuildUi() }, maxOf(0, wait))
    }
    // ---------- ชุดทดสอบ ----------
    internal fun wheelForTest() = wheel
    internal fun useForTest() { use?.invoke() }
    internal fun isOpen() = dlg?.isShowing == true
}
