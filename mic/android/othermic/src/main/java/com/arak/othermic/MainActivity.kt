// เปิดไมค์แบบแอปคุยเสียง แล้วรายงานทาง logcat (OTHERMIC) ว่าได้เสียงจริง หรือโดนตัดเป็นความเงียบ/เปิดไม่ได้
// ตัวเลือก (am start --ei/--ez): src=แหล่งเสียง, sec=อัดกี่วินาทีต่อรอบ, call=ตั้งโหมดคุยเสียงก่อน, gap=หยุดกี่ ms แล้วอัดรอบสอง
package com.arak.othermic

import android.annotation.SuppressLint
import android.app.Activity
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.TextView

class MainActivity : Activity() {
    private var tag = ""
    private fun log(s: String) = Log.i("OTHERMIC", "[$tag] $s")

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContentView(TextView(this).apply { text = "OtherMic (ทดสอบ)"; textSize = 28f })
        tag = intent.getStringExtra("tag") ?: ""
        val src = intent.getIntExtra("src", 7); val sec = intent.getIntExtra("sec", 5)
        val call = intent.getBooleanExtra("call", false); val gap = intent.getIntExtra("gap", 0)
        Thread { go(src, sec, call, gap) }.start()
    }

    private fun go(src: Int, sec: Int, call: Boolean, gap: Int) {
        val am = getSystemService(AudioManager::class.java)
        try {
            log("START src=$src sec=$sec call=$call gap=$gap")
            if (call) { am.mode = AudioManager.MODE_IN_COMMUNICATION; log("mode=${am.mode}"); Thread.sleep(50) }
            val rounds = if (gap > 0) 2 else 1
            for (r in 1..rounds) {
                once(r, src, sec)
                if (r < rounds) { log("GAP $gap"); Thread.sleep(gap.toLong()) }
            }
        } catch (e: Exception) { log("FAIL exception ${e.message}") }
        finally { if (call) am.mode = AudioManager.MODE_NORMAL; log("DONE"); runOnUiThread { finish() } }
    }

    @SuppressLint("MissingPermission")
    private fun once(r: Int, src: Int, sec: Int) {
        val a = AudioRecord(src, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, 6400)
        if (a.state != AudioRecord.STATE_INITIALIZED) { log("R$r FAIL init"); a.release(); return }
        a.startRecording()
        if (a.recordingState != AudioRecord.RECORDSTATE_RECORDING) { log("R$r FAIL start"); a.release(); return }
        val buf = ShortArray(320) // 20ms
        var ticks = 0; var silenced = 0; var errors = 0
        val end = System.currentTimeMillis() + sec * 1000L
        var nextCheck = System.currentTimeMillis()
        while (System.currentTimeMillis() < end) {
            val n = a.read(buf, 0, buf.size)
            if (n < 0) { errors++; Thread.sleep(20) }
            if (System.currentTimeMillis() >= nextCheck) {
                nextCheck += 100; ticks++
                if (Build.VERSION.SDK_INT >= 29 && a.activeRecordingConfiguration?.isClientSilenced == true) silenced++
            }
        }
        a.stop(); a.release()
        log("R$r RESULT ticks=$ticks silenced=$silenced errors=$errors")
    }
}
