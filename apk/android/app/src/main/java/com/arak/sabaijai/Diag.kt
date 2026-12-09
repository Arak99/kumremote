// Sabaijai v2.49 — บันทึกการใช้ไมค์/การเล่นเพลง ส่งให้ Claude อ่านเองได้ (ช่องบันทึกบนตัวกลางสบายใจ — Claude อ่านผ่าน repo ส่วนตัว sabaijai)
// ส่งแค่ตัวเลข/ข้อความสั้น (ไม่ส่งเสียง) · ปิดได้ในตั้งค่า
package com.arak.sabaijai

import android.content.Context
import android.os.Build

object Diag {
    /** ช่องบันทึก (ตายตัว ให้ Claude รู้ว่าจะอ่านที่ไหน แม้มือถือยังไม่เชื่อมคอมร้าน) */
    const val TOPIC = "sbjdiag_arak_k7m2q9x4w8"
    fun log(ctx: Context, what: String) {
        android.util.Log.i("SBJ_DIAG", what)
        val st = Store(ctx)
        if (!st.diag) return
        val line = "🩺 v${Proto.VERSION} ${Build.MANUFACTURER} ${Build.MODEL} A${Build.VERSION.RELEASE} · " + what
        Thread { try { Net.post("${Proto.RELAY}/t/$TOPIC/pub", line.take(1500)) } catch (_: Exception) {} }.start()
    }
}
