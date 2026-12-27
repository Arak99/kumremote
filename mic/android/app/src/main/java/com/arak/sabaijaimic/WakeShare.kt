// PhoneMic v2.16 — แบ่งเสียงไมค์ให้แอป "สบายใจ" ฟังคำเรียก (เปิดพร้อมกันได้ ไม่ต้องสลับว่าใครใช้ไมค์)
// Android ให้ไมค์ทีละแอป → PhoneMic เป็นคนอัด แล้วส่งสำเนาเสียง (16 kHz) ให้สบายใจทางท่อในเครื่อง ไม่ผ่านเน็ต
// ส่งให้เฉพาะแอปสบายใจตัวจริง (ตรวจชื่อแอป + ลายเซ็น) และเฉพาะตอนที่ PhoneMic กำลังส่งเสียงให้คอมอยู่เท่านั้น
package com.arak.sabaijaimic

import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** ก๊อกเสียง: ตัวอัดเสียงหยอดเสียงลงมา ใครขอก็ได้สำเนาไป (ไม่มีใครขอ = ไม่ทำอะไร) */
object WakeTap {
    @Volatile var on = false
    /** กำลังใช้ไมค์ส่งให้คอมอยู่ · พักให้แอปอื่นอยู่ */
    @Volatile var active = false; private set
    @Volatile var paused = false; private set
    @Volatile var changed: (() -> Unit)? = null
    /** สบายใจคืนไมค์แล้ว → กลับมาส่งให้คอมได้ทันที ไม่ต้องรอเผื่อ */
    @Volatile var released: (() -> Unit)? = null
    internal val q = ArrayBlockingQueue<ByteArray>(75)   // ~1.5 วิ · เต็ม = ทิ้ง (ไม่ให้ตัวอัดเสียงค้างรอเด็ดขาด)
    fun state(active: Boolean, paused: Boolean) { if (this.active == active && this.paused == paused) return; this.active = active; this.paused = paused; changed?.invoke() }

    // ลดจาก 48 เหลือ 16 kHz: กรองเสียงแหลมเกิน 7 kHz ก่อน (ไม่ให้เพี้ยนเป็นเสียงอื่น) แล้วเก็บ 1 ใน 3
    private const val TAPS = 27
    private val co = FloatArray(TAPS).also { c -> val m = (TAPS - 1) / 2; val fc = 7000f / 48000f; var s = 0f
        for (i in 0 until TAPS) { val x = (i - m).toFloat(); val v = if (x == 0f) 2 * fc else (sin(2 * PI * fc * x) / (PI * x)).toFloat(); c[i] = v * (0.54f - 0.46f * cos(2 * PI * i / (TAPS - 1)).toFloat()); s += c[i] }
        for (i in 0 until TAPS) c[i] /= s }
    private val hist = FloatArray(TAPS - 1)
    fun down(p: ShortArray, n: Int): ByteArray {
        val all = FloatArray(hist.size + n); hist.copyInto(all); for (i in 0 until n) all[hist.size + i] = p[i].toFloat()
        val o = ByteArray(n / 3 * 2)
        for (k in 0 until n / 3) { var s = 0f; val b = k * 3; for (i in 0 until TAPS) s += all[b + i] * co[i]; val v = s.toInt().coerceIn(-32768, 32767); o[k * 2] = v.toByte(); o[k * 2 + 1] = (v shr 8).toByte() }
        all.copyInto(hist, 0, n, n + hist.size); return o
    }
    /** เสียง 48 kHz ทีละ 20 มิลลิวินาที จากตัวอัดเสียง */
    fun offer(p: ShortArray, n: Int) { if (on) q.offer(down(p, n)) }
}

class WakeShare : Service() {
    companion object {
        const val START = 1; const val STOP = 2; const val RELEASED = 3; const val STATE = 10
        private const val CLIENT = "com.arak.sabaijai"
        /** ลายเซ็นของแอปสบายใจ (SHA-256) — แอปอื่นขอเสียงไม่ได้ */
        private const val CERT = "D5D34774C37BDF512DB9473FA73982B3CD1AF6799267375EA271D30902AF09B2"
    }
    private var client: Messenger? = null
    private var writer: Thread? = null; @Volatile private var gen = 0
    private val h = object : Handler(Looper.getMainLooper()) {
        // ข้อมูลจากแอปอื่นอาจผิดรูปแบบ → ห้ามทำให้ PhoneMic ปิดตัว
        override fun handleMessage(m: Message) { try { take(m) } catch (e: Throwable) { android.util.Log.w("SBJMIC_SHARE", "bad message: $e") } }
        private fun take(m: Message) {
            if (!trusted(m.sendingUid)) { android.util.Log.w("SBJMIC_SHARE", "refused uid ${m.sendingUid}"); return }
            when (m.what) {
                START -> { @Suppress("DEPRECATION") val fd = m.data?.getParcelable<ParcelFileDescriptor>("fd") ?: return; client = m.replyTo; begin(fd); tell() }
                STOP -> end()
                RELEASED -> WakeTap.released?.invoke()
            }
        }
    }
    private val door = Messenger(h)
    override fun onBind(i: Intent?): IBinder = door.binder
    override fun onCreate() { super.onCreate(); WakeTap.changed = { h.post { tell() } } }
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int { stopSelf(); return START_NOT_STICKY }   // ใช้ทางผูกบริการเท่านั้น
    override fun onDestroy() { end(); WakeTap.changed = null; super.onDestroy() }

    private fun trusted(uid: Int): Boolean = try {
        val pm = packageManager
        if (CLIENT !in (pm.getPackagesForUid(uid) ?: emptyArray())) false
        else {
            val want = ByteArray(32) { CERT.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
            if (Build.VERSION.SDK_INT >= 28) pm.hasSigningCertificate(CLIENT, want, PackageManager.CERT_INPUT_SHA256)
            else @Suppress("DEPRECATION") pm.getPackageInfo(CLIENT, PackageManager.GET_SIGNATURES).signatures?.let { s -> s.size == 1 && java.security.MessageDigest.getInstance("SHA-256").digest(s[0].toByteArray()).contentEquals(want) } ?: false
        }
    } catch (_: Exception) { false }
    private fun tell() { try { client?.send(Message.obtain(null, STATE, if (WakeTap.active) 1 else 0, if (WakeTap.paused) 1 else 0)) } catch (_: Exception) { client = null; end() } }
    private fun begin(fd: ParcelFileDescriptor) {
        val my = ++gen; WakeTap.q.clear(); WakeTap.on = true
        writer = Thread({
            try { ParcelFileDescriptor.AutoCloseOutputStream(fd).use { o -> while (gen == my) { val b = WakeTap.q.poll(500, TimeUnit.MILLISECONDS) ?: continue; if (gen == my) o.write(b) } } }
            catch (e: Exception) { android.util.Log.i("SBJMIC_SHARE", "listener gone: ${e.message}"); h.post { if (gen == my) end() } }
        }, "mic-share").apply { isDaemon = true; start() }
        android.util.Log.i("SBJMIC_SHARE", "sharing with Sabaijai")
    }
    private fun end() { gen++; WakeTap.on = false; WakeTap.q.clear(); writer = null }
}
