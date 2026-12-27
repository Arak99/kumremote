package com.arak.fakemic

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import com.arak.sabaijaimic.WakeShare
import com.arak.sabaijaimic.WakeTap

/** PhoneMic จำลอง: do=on เปิดไมค์จริงค้างไว้ + เปิดบริการแบ่งเสียง · do=say ปล่อยเสียงจากไฟล์ (16 kHz) เข้าก๊อกเหมือนพูดใส่ไมค์ · do=off หยุด */
class FakeMic : Activity() {
    companion object { var rec: AudioRecord? = null; var con: ServiceConnection? = null; fun log(s: String) = Log.i("FAKEMIC", s) }
    override fun onCreate(b: Bundle?) { super.onCreate(b); go(intent) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); go(i) }
    private fun go(i: Intent) {
        val app = applicationContext
        when (i.getStringExtra("do")) {
            "on" -> if (rec == null) {
                con = object : ServiceConnection { override fun onServiceConnected(n: ComponentName?, x: IBinder?) {}; override fun onServiceDisconnected(n: ComponentName?) {} }
                app.bindService(Intent(app, WakeShare::class.java), con!!, Context.BIND_AUTO_CREATE)
                WakeTap.released = { log("released by Sabaijai") }
                rec = try { AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.MIC).setAudioFormat(AudioFormat.Builder().setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_IN_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()).setBufferSizeInBytes(19200).setPrivacySensitive(false).build().also { it.startRecording() } } catch (e: Exception) { log("rec: $e"); null }
                WakeTap.state(true, false); log("on rec=${rec?.recordingState}")
            }
            "say" -> Thread {
                val f = java.io.File(getExternalFilesDir(null), i.getStringExtra("file") ?: "x"); if (!f.exists()) { log("no file $f"); return@Thread }
                val b = f.readBytes() + ByteArray(32000); val n = b.size / 2; fun s(k: Int) = if (k < n) ((b[k * 2].toInt() and 0xff) or (b[k * 2 + 1].toInt() shl 8)) else 0
                log("say ${f.name} tap=${WakeTap.on}"); var k = 0
                while (k + 320 <= n) { val p = ShortArray(960) { val a = s(k + it / 3); val c = s(k + it / 3 + 1); (a + (c - a) * (it % 3) / 3).toShort() }; WakeTap.offer(p, 960); k += 320; Thread.sleep(20) }
                log("said")
            }.start()
            "off" -> { WakeTap.state(false, false); try { rec?.stop(); rec?.release() } catch (_: Exception) {}; rec = null; con?.let { try { app.unbindService(it) } catch (_: Exception) {} }; con = null; log("off") }
        }
    }
}
