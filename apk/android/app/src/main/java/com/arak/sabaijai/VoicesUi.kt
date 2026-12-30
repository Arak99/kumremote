// Sabaijai v3.11 — หน้าต่าง "ใครพูดอยู่": ดูชื่อคนที่จำไว้ + ลบ เท่านั้น (Arak: ไม่ต้องกดเพิ่มคน พูดได้เลย) · จำชื่อใหม่ = ให้คนนั้นพูดแนะนำตัว
package com.arak.sabaijai

import android.app.AlertDialog
import android.view.Gravity
import android.widget.ScrollView

class VoicesUi(private val a: MainActivity) {
    private fun t(th: String, en: String) = L.t(th, en)
    private fun kindName(k: String) = when (k) { "owner" -> t("เจ้าของ", "Owner"); "kid" -> t("เด็ก · คุยแบบปลอดภัย", "Child · safe talk"); else -> t("ผู้ใหญ่ 18 ขึ้นไป", "Adult, 18 or over") }
    fun sub(): String { val l = Voices.all(a); return if (l.isEmpty()) t("รู้เอง ไม่ต้องตั้งอะไร", "Works by itself, nothing to set up") else t("รู้เอง · จำชื่อไว้ ${l.size} คน: ", "Works by itself · ${l.size} named: ") + l.joinToString(", ") { it.name } }
    private fun box() = a.col().apply { setPadding(a.dp(22), a.dp(8), a.dp(22), a.dp(6)) }

    /** v3.6 ไม่ต้องตั้งก่อนใช้ · หน้านี้มีไว้ดู/เพิ่มชื่อคนเท่านั้น */
    fun open() = people()
    private fun people() {
        val b = box(); var d: AlertDialog? = null
        fun fill() { b.removeAllViews()
            b.addView(a.tv(t("แนะนำตัวได้เลย เช่น “สบายใจ หนูชื่อมะลิ” แล้วมันจะจำชื่อกับเสียงให้\n\nเสียงเด็กคุยแบบปลอดภัยเอง ไม่ส่งไป Google\n\nให้ผู้ใหญ่คนอื่นใช้ตัวเต็ม: คุณพูดว่า “นกเป็นผู้ใหญ่ ให้ใช้ตัวเต็มได้”", "Just introduce yourself: “Sabaijai, my name is Lily”. It remembers the name and voice.\n\nChildren get the safe talk by themselves, nothing goes to Google.\n\nTo give another adult the full assistant, say: “Nok is an adult, let her use everything”"), 15f, Ui.ink).apply { setPadding(0, 0, 0, a.dp(8)) })
            for (p in Voices.all(a)) b.addView(a.row().apply { minimumHeight = a.dp(56)
                addView(a.col().apply { addView(a.tv(p.name, 16f, Ui.ink, 500)); addView(a.tv(kindName(p.kind), 13f, Ui.sub)) }, a.flex())
                addView(act(t("ลบ", "Delete"), Ui.danger) { ask(p) { fill() } })
            })
            b.addView(a.tv(t("ข้อความที่พิมพ์ถือว่าเป็นของเจ้าของเสมอ", "Typed messages always count as the owner's"), 13f, Ui.faint).apply { setPadding(0, a.dp(10), 0, a.dp(4)) })
        }
        fill()
        d = a.dialog().setTitle(t("ใครพูดอยู่", "Who is talking")).setView(ScrollView(a).apply { addView(b) }).setPositiveButton(t("ปิด", "Close"), null).apply { if (Voices.all(a).isNotEmpty()) setNeutralButton(t("ลบทุกคน", "Delete all")) { _, _ -> wipeAll() } }.create(); d.show()
    }
    private fun act(s: String, c: Int, f: () -> Unit) = a.tv(s, 14.5f, c, 500).apply { gravity = Gravity.CENTER; minWidth = a.dp(60); minHeight = a.dp(48); setOnClickListener { f() } }
    private fun ask(p: Voices.Person, done: () -> Unit) = a.dialog().setTitle(t("ลบเสียงของ ${p.name} ไหม", "Delete ${p.name}'s voice?")).setMessage(t("เสียงและเรื่องที่จำไว้ของ ${p.name} จะหายไปจากมือถือ ครั้งต่อไปจะคุยแบบแขก", "The voice and remembered facts are removed from this phone. Next time they are treated as a guest"))
        .setPositiveButton(t("ลบ", "Delete")) { _, _ -> Voices.remove(a, p.id); done(); a.rebuildUi() }.setNegativeButton(t("เก็บไว้", "Keep"), null).show()
    private fun wipeAll() { a.dialog().setTitle(t("ลบเสียงที่จำไว้ทุกคนไหม", "Delete all saved voices?")).setMessage(t("ชื่อ เสียง และเรื่องที่จำไว้ของแต่ละคนจะหายไป แต่ยังใช้ได้ตามปกติ เพราะดูจากเสียงทุ้มหรือแหลมเอง", "Names, voices and what was remembered per person are removed. It still works, by telling low voices from high ones"))
        .setPositiveButton(t("ลบทั้งหมด", "Delete all")) { _, _ -> Voices.all(a).forEach { Voices.remove(a, it.id) }; a.rebuildUi() }.setNegativeButton(t("เก็บไว้", "Keep"), null).show() }
}
