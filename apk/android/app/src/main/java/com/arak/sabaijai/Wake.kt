// Sabaijai v2.49 — เรียกชื่อ "สบายใจ" แล้วเริ่มคุย (Picovoice Porcupine ฟังในเครื่อง ไม่ส่งเสียงออกไปไหน)
// ต้องมี: กุญแจ (AccessKey) จากบัญชี Picovoice ฟรีของ Arak — แอปสร้างไฟล์คำเรียก (.ppn) เองด้วยกุญแจนั้น
package com.arak.sabaijai

import ai.picovoice.porcupine.Porcupine
import android.content.Context
import java.io.File

object Wake {
    /** ไฟล์คำเรียกในเครื่อง (เลือกเอง หรือโหลดจากหน้าโหลดแอป) */
    fun file(ctx: Context) = File(ctx.filesDir, "wake/sabaijai_android.ppn")
    @Volatile var lastError: String? = null
    private var pv: Porcupine? = null
    private var buf = ShortArray(0); private var fill = 0
    @Volatile var onHit: (() -> Unit)? = null

    /** พร้อมใช้ไหม: มีกุญแจ + มีไฟล์คำเรียก */
    fun ready(ctx: Context) = Store(ctx).pvKey.isNotEmpty() && file(ctx).exists()

    /** คำเรียกที่เลือก → คำที่ส่งให้ Picovoice สร้าง (ไม่มีภาษาไทย ใช้เสียงอ่านแบบอังกฤษที่ใกล้ที่สุด) */
    fun phrases(w: String) = listOf("Sabai Jai", "Sah Bye Jai", "Sa By Jai").map { if (w == "hey") "Hey $it" else it }
    /** สร้างไฟล์คำเรียกด้วยกุญแจของ Arak (Picovoice Model API) — เรียกจากเธรดเบื้องหลัง · คืนข้อความผิดพลาด หรือ null = สำเร็จ */
    fun train(ctx: Context): String? {
        val st = Store(ctx); val f = file(ctx)
        val want = st.wakeWord
        if (f.exists() && f.length() > 100 && st.wakeBuilt == want) return null
        var last: String? = null
        for (ph in phrases(want)) {   // คำที่ Picovoice ไม่รู้จัก (ตอบ 400) → ลองเขียนเสียงอ่านแบบอื่น
            val (code, err) = trainOne(st.pvKey, ph, f)
            if (code in 200..299 && f.length() > 100) { st.wakeBuilt = want; android.util.Log.i("SBJ_WAKE", "trained '$ph'"); return null }
            last = err
            if (code != 400) break
        }
        f.delete(); return last
    }
    private fun trainOne(key: String, phrase: String, f: File): Pair<Int, String> = try {
        val c = (java.net.URL("https://rest.picovoice.ai/en/api/ppn").openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 20000; readTimeout = 60000; instanceFollowRedirects = true
            setRequestProperty("x-api-key", key); setRequestProperty("content-type", "application/json")
        }
        c.outputStream.use { it.write(org.json.JSONObject().put("platform", "android").put("phrase", phrase).toString().toByteArray()) }
        var code = c.responseCode; var conn = c
        if (code in 301..308) { conn = (java.net.URL(java.net.URL(c.url, c.getHeaderField("Location")).toString()).openConnection() as java.net.HttpURLConnection); code = conn.responseCode }
        when {
            code == 403 -> code to L.t("กุญแจ Picovoice ใช้ไม่ได้ — คัดลอกใหม่จากหน้า Picovoice", "The Picovoice key was rejected — copy it again")
            code !in 200..299 -> code to L.t("สร้างคำเรียกไม่สำเร็จ (รหัส $code)", "Couldn't make the wake word (code $code)")
            else -> { f.parentFile?.mkdirs(); conn.inputStream.use { i -> f.outputStream().use { i.copyTo(it) } }; code to "" }
        }
    } catch (e: Exception) { 0 to L.t("ต่อ Picovoice ไม่ได้ — เช็กเน็ต", "Can't reach Picovoice — check the internet") + " (${e.javaClass.simpleName})" }

    /** เริ่มฟังชื่อ → true = พร้อม · false = ดู lastError */
    @Synchronized fun start(ctx: Context): Boolean {
        if (pv != null) return true
        val st = Store(ctx)
        if (st.pvKey.isEmpty()) { lastError = L.t("ยังไม่ได้ใส่กุญแจ Picovoice", "No Picovoice key yet"); return false }
        if (!file(ctx).exists()) { lastError = L.t("ยังไม่มีไฟล์คำว่า \"สบายใจ\"", "The \"Sabaijai\" wake-word file is missing"); return false }
        return try {
            val p = Porcupine.Builder().setAccessKey(st.pvKey).setKeywordPath(file(ctx).absolutePath).setSensitivity(0.6f).build(ctx)
            pv = p; buf = ShortArray(p.frameLength); fill = 0; lastError = null; true
        } catch (e: Exception) {
            lastError = L.t("เรียกชื่อใช้ไม่ได้: ", "Wake word failed: ") + (e.message ?: e.javaClass.simpleName).take(120)
            android.util.Log.w("SBJ_WAKE", "start: $e"); false
        }
    }
    /** ป้อนเสียงจากไมค์ (ทีละ 512) */
    @Synchronized fun feed(frame: ShortArray) {
        val p = pv ?: return
        var i = 0
        while (i < frame.size) {
            val n = minOf(buf.size - fill, frame.size - i)
            System.arraycopy(frame, i, buf, fill, n); fill += n; i += n
            if (fill == buf.size) {
                fill = 0
                val k = try { p.process(buf) } catch (e: Exception) { -1 }
                if (k >= 0) { android.util.Log.i("SBJ_WAKE", "hit"); fill = 0; onHit?.invoke(); return }
            }
        }
    }
    @Synchronized fun stop() { try { pv?.delete() } catch (_: Exception) {}; pv = null }
}
