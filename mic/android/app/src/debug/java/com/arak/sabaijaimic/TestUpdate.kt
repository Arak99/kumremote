// เฉพาะรุ่นทดสอบ: ชุดทดสอบสั่ง "อัปเดตตัวเอง" จากเว็บจำลอง (adb shell am broadcast -n com.arak.sabaijaimic/.TestUpdate --es base http://10.0.2.2:8765/)
package com.arak.sabaijaimic

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class TestUpdate : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        Updater.base = i.getStringExtra("base") ?: return
        if (i.getBooleanExtra("resume", false)) Store(ctx).resumeMic = true
        val p = goAsync()
        Thread { try { val r = Updater.run(ctx, now = true); android.util.Log.i("SBJMIC_UPD", "test run=$r") } finally { p.finish() } }.start()
    }
}
