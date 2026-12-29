// Sabaijai v3.4 — หน้าต่าง "จำเสียงคน": ใครบ้าง · เพิ่มคน · จำใหม่ · ลบ (อัดราว 20 วิ หยุดเองเมื่อพอ)
package com.arak.sabaijai

import android.app.AlertDialog
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class VoicesUi(private val a: MainActivity) {
    companion object { const val NEED = 12f; const val MORE = 4f }   // ช่วงสองใช้ไมค์แบบเดียวกับตอนรอคำเรียก (เสียงที่ได้ไม่เหมือนตอนคุย)
    private fun t(th: String, en: String) = L.t(th, en)
    private fun kindName(k: String) = when (k) { "owner" -> t("เจ้าของ", "Owner"); "kid" -> t("เด็ก · คุยแบบปลอดภัย", "Child · safe talk"); else -> t("ผู้ใหญ่ 18 ขึ้นไป", "Adult, 18 or over") }
    fun sub(): String { val l = Voices.all(a); return if (l.isEmpty()) t("รู้เอง ไม่ต้องตั้งอะไร", "Works by itself, nothing to set up") else t("รู้เอง · จำชื่อไว้ ${l.size} คน: ", "Works by itself · ${l.size} named: ") + l.joinToString(", ") { it.name } }
    private fun box() = a.col().apply { setPadding(a.dp(22), a.dp(8), a.dp(22), a.dp(6)) }

    /** v3.6 ไม่ต้องตั้งก่อนใช้ · หน้านี้มีไว้ดู/เพิ่มชื่อคนเท่านั้น */
    fun open() = people()
    private fun people() {
        val b = box(); var d: AlertDialog? = null
        fun fill() { b.removeAllViews()
            b.addView(a.tv(t("เรียก “สบายใจ” แล้วพูดได้เลย ไม่ต้องอัดเสียงไว้ก่อน\n\n• เสียงทุ้มแบบผู้ชายผู้ใหญ่ = ผู้ช่วยตัวเต็ม\n• เสียงเด็ก หรือเสียงแหลมที่ยังไม่รู้จัก = คุยแบบปลอดภัย ไม่ส่งเสียงไป Google\n\nเพิ่มชื่อไว้เฉพาะคนที่อยากให้เรียกชื่อถูก หรือผู้หญิงในบ้านที่อยากใช้ตัวเต็ม", "Just say “Sabaijai” and talk. No recording needed.\n\n• A low adult male voice = the full assistant\n• A child, or a high voice it doesn't know = safe talk, nothing goes to Google\n\nOnly add people you want called by name, or women at home who want the full assistant"), 15f, Ui.ink).apply { setPadding(0, 0, 0, a.dp(8)) })
            for (p in Voices.all(a)) b.addView(a.row().apply { minimumHeight = a.dp(56)
                addView(a.col().apply { addView(a.tv(p.name, 16f, Ui.ink, 500)); addView(a.tv(kindName(p.kind), 13f, Ui.sub)) }, a.flex())
                addView(act(t("จำใหม่", "Redo"), Ui.accent) { d?.dismiss(); add(p, p.kind) })
                if (p.kind != "owner") addView(act(t("ลบ", "Delete"), Ui.danger) { ask(p) { fill() } })
            })
            b.addView(a.tv(t("ข้อความที่พิมพ์ถือว่าเป็นของเจ้าของเสมอ", "Typed messages always count as the owner's"), 13f, Ui.faint).apply { setPadding(0, a.dp(10), 0, a.dp(4)) })
        }
        fill()
        d = a.dialog().setTitle(t("ใครพูดอยู่", "Who is talking")).setView(ScrollView(a).apply { addView(b) }).setPositiveButton(t("เพิ่มคน", "Add a person")) { _, _ -> add(null, "") }.setNegativeButton(t("ปิด", "Close"), null).apply { if (Voices.all(a).isNotEmpty()) setNeutralButton(t("ลบทุกคน", "Delete all")) { _, _ -> wipeAll() } }.create(); d.show()
    }
    private fun act(s: String, c: Int, f: () -> Unit) = a.tv(s, 14.5f, c, 500).apply { gravity = Gravity.CENTER; minWidth = a.dp(60); minHeight = a.dp(48); setOnClickListener { f() } }
    private fun ask(p: Voices.Person, done: () -> Unit) = a.dialog().setTitle(t("ลบเสียงของ ${p.name} ไหม", "Delete ${p.name}'s voice?")).setMessage(t("เสียงและเรื่องที่จำไว้ของ ${p.name} จะหายไปจากมือถือ ครั้งต่อไปจะคุยแบบแขก", "The voice and remembered facts are removed from this phone. Next time they are treated as a guest"))
        .setPositiveButton(t("ลบ", "Delete")) { _, _ -> Voices.remove(a, p.id); done(); a.rebuildUi() }.setNegativeButton(t("เก็บไว้", "Keep"), null).show()
    private fun wipeAll() { a.dialog().setTitle(t("ลบเสียงที่จำไว้ทุกคนไหม", "Delete all saved voices?")).setMessage(t("ชื่อ เสียง และเรื่องที่จำไว้ของแต่ละคนจะหายไป แต่ยังใช้ได้ตามปกติ เพราะดูจากเสียงทุ้มหรือแหลมเอง", "Names, voices and what was remembered per person are removed. It still works, by telling low voices from high ones"))
        .setPositiveButton(t("ลบทั้งหมด", "Delete all")) { _, _ -> Voices.all(a).forEach { Voices.remove(a, it.id) }; a.rebuildUi() }.setNegativeButton(t("เก็บไว้", "Keep"), null).show() }

    private fun add(p: Voices.Person?, kind0: String) {
        val b = box(); var kind = kind0; val owner = kind0 == "owner"
        if (owner) b.addView(a.tv(t("ให้สบายใจจำเสียงคุณ แล้วมันจะรู้ว่าใครพูด\n\n• คุณพูด = ใช้ผู้ช่วยตัวเต็มเหมือนเดิม\n• เด็กหรือคนอื่นพูด = คุยแบบปลอดภัย ไม่ส่งเสียงไป Google\n• เรื่องที่จำไว้ของแต่ละคนไม่ปนกัน\n\nลายเสียงเก็บในมือถือเครื่องนี้เท่านั้น ใช้เวลาราว 20 วินาที", "Let Sabaijai learn your voice so it knows who is talking.\n\n• You talk = the full assistant as before\n• A child or someone else = safe talk, nothing goes to Google\n• What it remembers is kept apart for each person\n\nVoice prints stay on this phone. It takes about 20 seconds"), 15f, Ui.ink))
        b.addView(a.tv(t("ชื่อที่ให้เรียก", "Name"), 13f, Ui.sub).apply { setPadding(0, a.dp(12), 0, 0) })
        val nm = EditText(a).apply { setText(p?.name ?: if (owner) "Arak" else ""); setSingleLine(); setTextColor(Ui.ink); setHintTextColor(Ui.faint); hint = t("เช่น ชื่อเล่น", "e.g. a nickname"); textSize = 17f }; b.addView(nm)
        val seg = LinearLayout(a); val note = a.tv("", 13f, Ui.sub).apply { setPadding(0, a.dp(8), 0, 0) }
        fun paint() { seg.removeAllViews(); seg.addView(a.seg(listOf("adult" to t("18 ขึ้นไป", "18 or over"), "kid" to t("ต่ำกว่า 18", "Under 18")), kind) { kind = it; paint() }, LinearLayout.LayoutParams(-1, -2))
            note.text = when (kind) { "kid" -> t("คุยแบบปลอดภัย: ขอเพลง ถามการบ้าน เล่านิทาน สั่งคอมได้ ตอบเหมาะกับเด็ก และไม่ส่งเสียงไป Google", "Safe talk: music, homework, stories and the shop PC, child-suitable answers, nothing sent to Google"); "adult" -> t("ใช้ผู้ช่วยตัวเต็ม (Gemini) เลือกอันนี้เฉพาะคนที่อายุจริง 18 ขึ้นไป ตามกฎของ Google", "Full assistant (Gemini). Only for people who really are 18 or over, as Google requires"); else -> t("เลือกอายุก่อน", "Choose the age first") } }
        if (!owner) { b.addView(a.tv(t("อายุจริง", "Actual age"), 13f, Ui.sub).apply { setPadding(0, a.dp(10), 0, a.dp(6)) }); b.addView(seg); b.addView(note); paint() }
        val d = a.dialog().setTitle(if (p != null) t("จำเสียง ${p.name} ใหม่", "Redo ${p.name}'s voice") else if (owner) t("จำเสียงคุณ", "Learn your voice") else t("เพิ่มคน", "Add a person")).setView(ScrollView(a).apply { addView(b) })
            .setPositiveButton(t("เริ่มจำเสียง", "Start"), null).setNegativeButton(t("ไว้ทีหลัง", "Later"), null).create(); d.show()
        d.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            val n = nm.text.toString().trim()
            if (n.isEmpty()) { nm.error = t("ใส่ชื่อก่อน", "Enter a name"); return@setOnClickListener }
            if (kind.isEmpty()) { Toast.makeText(a, t("เลือกอายุก่อน", "Choose the age first"), Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            if (!Mic.allowed(a) && Mic.testPcm == null) { a.askMic(); return@setOnClickListener }
            d.dismiss(); record(p?.id, n, kind)
        }
    }

    // ---------- อัดเสียง ----------
    private var rec: Rec? = null
    private inner class Rec(val id: String?, val name: String, val kind: String) {
        val b = box(); val msg = a.tv("", 16f, Ui.act, 500).apply { minLines = 2 }; val bar = Meter(a).apply { color = Ui.act }; val txt = a.tv("", 18f, Ui.ink)
        var d: AlertDialog? = null; @Volatile var on = false; var musicOk = false; var stage = 1; var main: FloatArray? = null; val buf = ArrayList<ShortArray>(); var voice = 0; var floor = 150.0; var t0 = 0L
        fun show() {
            b.addView(msg); b.addView(bar, LinearLayout.LayoutParams(-1, a.dp(10)).apply { topMargin = a.dp(6); bottomMargin = a.dp(14) }); b.addView(txt)
            txt.text = if (kind == "kid") t("เล่าอะไรก็ได้ เช่น วันนี้ทำอะไรมาบ้าง ชอบกินอะไร ชอบสัตว์อะไร\n\nหรืออ่านตามนี้\nกระต่ายน้อยวิ่งเล่นในสวน เจอผีเสื้อสีเหลืองตัวใหญ่ มันบินไปเกาะดอกไม้สีแดง กระต่ายเลยนั่งดูแล้วยิ้ม", "Say anything, like what you did today or your favourite food and animals.\n\nOr read this:\nA little rabbit was playing in the garden. It met a big yellow butterfly. The butterfly sat on a red flower, so the rabbit sat down and smiled")
                else t("พูดเสียงปกติเหมือนคุยกัน เล่าอะไรก็ได้\n\nหรืออ่านตามนี้\nวันนี้อากาศดี เปิดร้านตอนสาย มีลูกค้านัดไว้สองคน ตอนเย็นจะแวะซื้อกับข้าวแล้วกลับบ้าน ระหว่างทางขอเพลงฟังสบายๆ สักเพลง ถึงบ้านแล้วค่อยสั่งให้คอมหลับ", "Talk normally, about anything.\n\nOr read this:\nThe weather is nice today. The shop opens late and two customers are booked. In the evening I'll buy some food and go home. On the way I'd like an easy song, and once home I'll put the computer to sleep")
            d = a.dialog().setTitle(t("จำเสียง $name", "Learning $name's voice")).setView(ScrollView(a).apply { addView(b) }).setNegativeButton(t("ยกเลิก", "Cancel"), null).setPositiveButton(t("ลองใหม่", "Try again"), null).setCancelable(false).create(); d!!.show()
            d!!.setOnDismissListener { stop(); if (rec === this) rec = null }; d!!.getButton(AlertDialog.BUTTON_POSITIVE)?.apply { visibility = android.view.View.INVISIBLE; setOnClickListener { begin() } }; begin()
        }
        fun ui(s: String, err: Boolean = false) { a.runOnUiThread { msg.setTextColor(if (err) Ui.danger else Ui.act); msg.text = s; d?.getButton(AlertDialog.BUTTON_POSITIVE)?.visibility = if (err) android.view.View.VISIBLE else android.view.View.INVISIBLE } }
        fun begin() { ui(t("กำลังเตรียม", "Getting ready")); bar.v = 0
            Thread { val e = Voices.download(a) { p -> ui(t("กำลังโหลดตัวแยกเสียง (ครั้งเดียว) $p%", "Downloading the voice tool (one time) $p%")); a.runOnUiThread { bar.v = p } }
                if (rec !== this) return@Thread; if (e != null) { ui(e, true); return@Thread }; a.runOnUiThread { listen() } }.start() }
        fun listen(again: Int = 0) { if (rec !== this) return; Quiet.hold(a, "learn")   // หยุดเพลงให้เอง จบแล้วเล่นต่อ (เสียงนักร้องปนในลายเสียงไม่ได้)
            if (!musicOk && Quiet.musicOn(a)) { if (again == 2) Player.key(a, android.view.KeyEvent.KEYCODE_MEDIA_PAUSE)   // แอปเพลงที่ไม่ยอมหยุดเอง
                if (again < 6) { a.window.decorView.postDelayed({ listen(again + 1) }, 500); return }; musicOk = true; ui(t("มีเพลงเล่นอยู่ หยุดเพลงก่อน แล้วกดลองใหม่", "Music is playing. Stop it first, then try again"), true); return }
            synchronized(buf) { buf.clear(); voice = 0; floor = 150.0 }; stage = 1; main = null; bar.v = 0; t0 = System.currentTimeMillis(); on = true
            if (!Mic.start(a, talk = true, who = "listen")) { on = false; ui(t("เปิดไมค์ไม่ได้ ปิดแอปที่ใช้ไมค์อยู่ก่อน แล้วกดลองใหม่", "Couldn't open the mic. Close the app that is using it and try again"), true); return }
            ui(t("พูดได้เลย พูดไปเรื่อยๆ จนแถบเต็ม", "Go ahead, keep talking until the bar is full"))
            Mic.sink = { f -> frame(f) } }
        private fun frame(f: ShortArray) { if (!on) return; var s = 0.0; for (v in f) s += v.toDouble() * v; val r = Math.sqrt(s / f.size)
            val full = synchronized(buf) { buf.add(f); if (r > (if (stage == 1) maxOf(floor * 1.8, floor + 150.0, 220.0) else maxOf(floor * 1.6, floor + 60.0, 90.0))) voice++ else floor = if (r < floor) floor * 0.8 + r * 0.2 else floor * 0.99 + r * 0.01; voice * Mic.FRAME / 16000f }
            val p = ((if (stage == 1) full else NEED + full) * 100 / (NEED + MORE)).toInt().coerceIn(0, 100); a.runOnUiThread { if (on) bar.v = p }
            if (stage == 2 && (full >= MORE || System.currentTimeMillis() - t0 > 25_000)) { on = false; a.runOnUiThread { finish2(full >= 1.2f) } }
            else if (stage == 1 && full >= NEED) { on = false; a.runOnUiThread { finish() } } else if (stage == 1 && System.currentTimeMillis() - t0 > 75_000) { on = false; a.runOnUiThread { stopMic(); ui(t("ได้ยินเสียงน้อยไป พูดใกล้มือถืออีกนิด แล้วกดลองใหม่", "Not enough speech. Hold the phone closer and try again"), true) } } }
        private fun stopMic() { Mic.stopIf("listen"); VoiceService.me?.micFree() }
        fun stop() { if (on) { on = false }; stopMic(); Quiet.release(a) }
        private fun take(): ShortArray = synchronized(buf) { val o = ShortArray(buf.sumOf { it.size }); var p = 0; for (x in buf) { x.copyInto(o, p); p += x.size }; o }
        private fun finish() { Mic.stopIf("listen")
            val pcm = take()
            Thread { val v = Voices.learn(a, pcm)
                if (v == null) { stopMic(); ui(t("เสียงไม่ชัดพอ หรือมีหลายคนพูดพร้อมกัน หาที่เงียบๆ แล้วกดลองใหม่", "The voice wasn't clear, or several people were talking. Find a quiet spot and try again"), true); return@Thread }
                main = v; a.runOnUiThread { if (rec !== this) return@runOnUiThread; synchronized(buf) { buf.clear(); voice = 0; floor = 60.0 }; stage = 2; t0 = System.currentTimeMillis(); on = true
                    if (!Mic.start(a, talk = false, who = "listen")) { on = false; finish2(false); return@runOnUiThread }
                    ui(t("ดีมาก อีกนิดเดียว ลองเรียก “สบายใจ” แล้วพูดต่อ", "Great, almost done. Say “Sabaijai” and keep talking")); Mic.sink = { f -> frame(f) } } }.start() }
        private fun finish2(heard: Boolean) { stopMic(); ui(t("กำลังจำเสียง รอสักครู่", "Learning, one moment")); val v = main ?: return; val pcm = take()
            Thread { val m = if (heard) Voices.embed(a, pcm) else null; val same = if (m == null) -1f else Voices.dot(v, m)
                if (m != null && same < 0.30f) { Diag.log(a, "voices: second part differs %.2f ${Voices.learnInfo}".format(java.util.Locale.US, same)); ui(t("เสียงช่วงหลังไม่เหมือนช่วงแรก อาจมีเสียงทีวีหรือคนอื่นพูดด้วย หาที่เงียบๆ แล้วกดลองใหม่", "The second part sounds like someone else. A TV or another person may be talking. Find a quiet spot and try again"), true); return@Thread }
                val near = Voices.all(a).filter { it.id != id && !(kind == "owner" && it.kind == "owner") }.maxByOrNull { it.score(v) }?.takeIf { it.score(v) > 0.6f }
                val p = Voices.put(a, id, name, kind, v, m); Diag.log(a, "voices: learned ${p.kind} ${Voices.learnInfo} same=${"%.2f".format(java.util.Locale.US, same)} · total=${Voices.all(a).size}" + (near?.let { " · close=${"%.2f".format(Voices.dot(it.vec, v))}" } ?: ""))
                a.runOnUiThread { d?.dismiss(); a.rebuildUi(); done(p, near) } }.start() }
    }
    private fun record(id: String?, n: String, k: String) { if (VoiceService.talking()) VoiceService.send(a, VoiceService.STOP_TALK); rec = Rec(id, n, k); rec!!.show() }
    private fun done(p: Voices.Person, near: Voices.Person?) { val dl = a.dialog().setTitle(t("จำเสียง ${p.name} แล้ว", "${p.name}'s voice is saved"))
        .setMessage((if (near != null) t("เสียงคล้ายกับ ${near.name} มาก บางครั้งอาจจำสลับกัน\n\n", "It sounds a lot like ${near.name}, so they may sometimes be mixed up\n\n") else "") + if (p.kind == "owner") t("ต่อไปเรียก “สบายใจ” หรือแตะไมค์ได้ตามปกติ\nถ้าลูกหรือคนอื่นในบ้านจะใช้ด้วย กด “เพิ่มคน”", "Use “Sabaijai” or the mic as usual.\nIf family will use it too, tap “Add a person”") else t("ลองให้ ${p.name} เรียก “สบายใจ” ได้เลย", "Let ${p.name} try saying “Sabaijai”"))
        .setPositiveButton(t("เสร็จ", "Done"), null); dl.setNeutralButton(t("เพิ่มคน", "Add a person")) { _, _ -> add(null, "") }; dl.show() }
    // ---------- ชุดทดสอบ ----------
    internal fun addForTest() = add(null, ""); internal fun recordForTest(n: String, k: String) = record(null, n, k)
    internal fun recText() = rec?.msg?.text?.toString() ?: ""
}
