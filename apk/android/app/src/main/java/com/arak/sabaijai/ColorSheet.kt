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
    private var dlg: Dialog? = null; private var wheel: HueWheel? = null; private var pad: TonePad? = null; private var use: (() -> Unit)? = null
    private var lastPaint = 0L; private var queued = false

    fun open() {
        if (dlg?.isShowing == true) return
        val s = a.store; val c0 = s.color; val h0 = s.ownHue; val s0 = s.ownSat; val l0 = s.ownLum
        // ยังไม่เคยเลือกเอง = เริ่มจากสีที่ใช้อยู่ จอไม่เปลี่ยนวูบ
        if (s.ownHue < 0) s.ownHue = Ui.hue
        s.color = Tone.OWN; a.rebuildUi()
        val d = Dialog(a); dlg = d; var keep = false
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(a.dp(16), a.dp(20), a.dp(16), a.dp(16)); isClickable = true }
        var face: () -> Unit = {}
        val btnBox = LinearLayout(a)
        fun btn() { btnBox.removeAllViews(); btnBox.addView(a.btn(L.t("ใช้สีนี้", "Use this color"), "check") { use?.invoke() }, LinearLayout.LayoutParams(-1, a.dp(52))) }
        use = { keep = true; d.dismiss() }
        // ยังไม่เคยเลือกความสด/สว่าง = ชี้ที่สีที่ใช้อยู่ตอนนี้ แต่ยังไม่เปลี่ยนอะไร จนกว่าจะแตะ
        val l1 = if (Ui.dark) 78 else 50
        fun satNow() = if (s.ownSat >= 0) s.ownSat else (Tone.OWN_C / Tone.maxC(l1 / 100.0, s.ownHue.toDouble()) * 100).toInt().coerceIn(0, 100)
        lateinit var p: TonePad
        val w = HueWheel(a, s.ownHue, { a.ownColor() }) { h -> s.ownHue = h; Ui.apply(a); p.hue = h; if (s.ownSat < 0) p.put(satNow(), l1); face(); btn(); page() }; wheel = w
        p = TonePad(a, s.ownHue, satNow(), if (s.ownLum >= 0) s.ownLum else l1) { x, y -> s.ownSat = x; s.ownLum = y; Ui.apply(a); w.invalidate(); face(); btn(); page() }; pad = p
        p.contentDescription = L.t("ความสดและความสว่างของสี ลากเพื่อเลือก", "Vividness and brightness, drag to choose")
        w.contentDescription = L.t("วงล้อสี ลากเพื่อเลือกสี", "Color wheel, drag to choose")
        // ซ้าย = เฉด · ขวา = สด/เข้ม (สองช่องเท่ากัน ไม่สูงเกินครึ่งจอ จะได้เห็นแอปเปลี่ยนสี)
        val caps = ArrayList<android.widget.TextView>()
        fun side(cap: String, v: android.view.View) = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; addView(a.fit(a.tv(cap, 13f, Ui.sub).apply { gravity = Gravity.CENTER; caps += this }, 9, 13), LinearLayout.LayoutParams(-1, a.dp(22)).apply { bottomMargin = a.dp(4) }); addView(v, LinearLayout.LayoutParams(-1, -2)) }
        val wide = minOf(a.resources.displayMetrics.widthPixels - a.dp(32), a.dp(420))
        box.addView(LinearLayout(a).apply { addView(side(L.t("เลือกสี", "Color"), w), LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = a.dp(14) }); addView(side(L.t("สด · เข้ม · อ่อน", "Vivid · dark · light"), p), LinearLayout.LayoutParams(0, -2, 1f)) }, LinearLayout.LayoutParams(wide, -2))
        face = { box.background = GradientDrawable().apply { val r = a.dpf(24f); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f); setColor(Ui.card); setStroke(a.dp(1), Ui.line) }; caps.forEach { it.setTextColor(Ui.sub) } }
        box.addView(btnBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = a.dp(16) })
        face(); btn()
        d.setContentView(box)
        d.window?.run { setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT)); setGravity(Gravity.BOTTOM); clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); setWindowAnimations(android.R.style.Animation_InputMethod) }   // ไม่ทำฉากหลังมืด จะได้เห็นสีจริงทั้งหน้า
        d.setOnDismissListener { dlg = null; wheel = null; pad = null; use = null; if (!keep) { s.color = c0; s.ownHue = h0; s.ownSat = s0; s.ownLum = l0 }; a.rebuildUi() }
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
    internal fun padForTest() = pad
    internal fun useForTest() { use?.invoke() }
    internal fun isOpen() = dlg?.isShowing == true
}
