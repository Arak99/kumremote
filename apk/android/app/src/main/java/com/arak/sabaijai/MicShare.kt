// Sabaijai v3.2 — เปิดพร้อม PhoneMic ได้: PhoneMic กำลังส่งเสียงให้คอมอยู่ → ขอสำเนาเสียงจาก PhoneMic มาฟังคำเรียก (ไม่แย่งไมค์กัน)
// Android ให้ไมค์ทีละแอป เดิมแอปที่เปิดก่อนได้ไป อีกแอปหยุด ต้องสลับเอง · ใช้ได้กับ PhoneMic v2.16 ขึ้นไป (รุ่นเก่า = หลบให้เหมือนเดิม)
package com.arak.sabaijai

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor

class MicShare(private val ctx: Context, private val changed: () -> Unit) {
    companion object {
        const val PKG = "com.arak.sabaijaimic"
        private const val START = 1; private const val STOP = 2; private const val RELEASED = 3; private const val STATE = 10
        /** ชุดทดสอบ: ได้เสียงมาแล้วกี่ท่อน */
        @Volatile var frames = 0L
    }
    /** PhoneMic กำลังใช้ไมค์ส่งให้คอม (หรืออยากใช้ แต่หลบให้เราอยู่) */
    @Volatile var wants = false; private set
    /** PhoneMic หลบให้แอปอื่นอยู่ (ตอนนี้ไม่มีเสียงมา) */
    @Volatile var paused = false; private set
    @Volatile var sink: ((ShortArray) -> Unit)? = null
    private val h = Handler(Looper.getMainLooper())
    private var bound = false; private var door: Messenger? = null; @Volatile private var gen = 0
    private val back = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(m: Message) { if (m.what != STATE || door == null) return
            val w = m.arg1 == 1; val p = m.arg2 == 1; if (w == wants && p == paused) return
            wants = w; paused = p; VoiceService.log("phonemic: active=$w paused=$p"); changed() }
    })
    private val con = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName?, b: IBinder?) { door = Messenger(b ?: return); open() }
        override fun onServiceDisconnected(n: ComponentName?) = lost()
        override fun onBindingDied(n: ComponentName?) { lost(); unbind(); h.postDelayed({ if (keep) bind() }, 2000) }   // PhoneMic เพิ่งอัปเดตตัวเอง → ต่อใหม่
    }
    private var keep = false
    /** ผูกไว้เฉยๆ โดยไม่ปลุก PhoneMic: PhoneMic เปิดไมค์เมื่อไหร่ ระบบบอกเราเอง */
    fun bind() {
        keep = true; if (bound) return
        bound = try { ctx.bindService(Intent().setComponent(ComponentName(PKG, "$PKG.WakeShare")), con, 0) } catch (e: Exception) { false }
        if (!bound) try { ctx.unbindService(con) } catch (_: Exception) {}
    }
    fun unbind() {
        gen++; send(STOP); door = null
        if (bound) { bound = false; try { ctx.unbindService(con) } catch (_: Exception) {} }
        wants = false; paused = false
    }
    fun close() { keep = false; sink = null; unbind() }
    private fun lost() { gen++; door = null; if (wants || paused) { wants = false; paused = false; changed() } }
    private fun send(what: Int, d: Bundle? = null) { try { door?.send(Message.obtain(null, what).apply { replyTo = back; if (d != null) data = d }) } catch (_: Exception) {} }
    /** เราคืนไมค์แล้ว (คุยจบ) → PhoneMic กลับมาส่งให้คอมได้ทันที */
    fun released() = send(RELEASED)
    private fun open() {
        val my = ++gen
        val p = try { ParcelFileDescriptor.createPipe() } catch (e: Exception) { return }
        send(START, Bundle().apply { putParcelable("fd", p[1]) }); try { p[1].close() } catch (_: Exception) {}
        Thread { try { pump(ParcelFileDescriptor.AutoCloseInputStream(p[0]), my) } catch (_: Exception) {} }.apply { name = "sbj-mic-share"; isDaemon = true; start() }
    }
    private fun pump(i: java.io.InputStream, my: Int) {
        i.use {
            val b = ByteArray(Mic.FRAME * 2)
            while (gen == my) {
                var n = 0
                while (n < b.size) { val k = i.read(b, n, b.size - n); if (k < 0) return; n += k }
                val s = sink ?: continue
                frames++; s(ShortArray(Mic.FRAME) { x -> ((b[x * 2].toInt() and 0xff) or (b[x * 2 + 1].toInt() shl 8)).toShort() })
            }
        }
    }
}
