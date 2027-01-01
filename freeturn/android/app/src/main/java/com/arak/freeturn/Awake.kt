package com.arak.freeturn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.os.BatteryManager
import android.provider.Settings

/** หน้าจอไม่ดับ: 0 ปกติ · 1 เฉพาะแอปนี้ · 2 ทั้งโทรศัพท์ (เปลี่ยนเวลาดับจอของมือถือ แล้วคืนค่าเดิมตอนเลิก) */
object Awake {
    const val NOTE = 7; const val LOW = 8; private const val JOB = 3; private const val CH = "awake"
    /** หน้าจอในแอปวาดใหม่เมื่อสถานะเปลี่ยนจากแจ้งเตือนหรือแบตต่ำ */
    var onChange: (() -> Unit)? = null
    private fun p(c: Context) = c.getSharedPreferences("freeturn", Context.MODE_PRIVATE)
    private fun nm(c: Context) = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    fun mode(c: Context) = p(c).run { getInt("awMode", if (getBoolean("awake", true)) 1 else 0) }
    fun can(c: Context) = Settings.System.canWrite(c)
    fun time(c: Context) = Settings.System.getInt(c.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, 60_000)
    private fun put(c: Context, v: Int) = try { Settings.System.putInt(c.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, v) && time(c) == v } catch (e: Exception) { false }
    private fun ours(c: Context) = p(c).getInt("awOurs", Int.MAX_VALUE)
    /** เลิกใช้ทั้งโทรศัพท์ต้องคืนค่าเดิม ซึ่งต้องมีสิทธิ์เหมือนตอนเปิด */
    fun needs(c: Context, m: Int) = !can(c) && (m == 2 || (mode(c) == 2 && time(c) == ours(c)))

    fun set(c: Context, m: Int): Boolean {
        val was = mode(c)
        if (m == 2) {
            // ค่าเดิมที่นานผิดปกติ = แอปอื่นเปิดค้างไว้ ไม่เอามาเป็นค่าที่จะคืน
            if (was != 2) p(c).edit().putInt("awOld", time(c).let { if (it in 1..1_800_000) it else 60_000 }).putInt("awBack", was).commit()
            val v = listOf(Int.MAX_VALUE, 86_400_000, 1_800_000).firstOrNull { put(c, it) } ?: return false
            p(c).edit().putInt("awOurs", v).putInt("awMode", 2).commit()
        } else {
            if (was == 2 && time(c) == ours(c) && !put(c, p(c).getInt("awOld", 60_000))) return false
            p(c).edit().putInt("awMode", m).commit()
        }
        watch(c, m == 2); if (m == 2) nm(c).cancel(LOW); notice(c); onChange?.invoke(); return true
    }
    fun back(c: Context) = set(c, p(c).getInt("awBack", 1))
    /** มีคนไปเปลี่ยนเวลาดับจอในตั้งค่ามือถือเอง: ถือว่าเลิกแล้ว และไม่แตะค่าที่เขาตั้ง */
    fun sync(c: Context) { if (mode(c) == 2 && time(c) != ours(c)) back(c) }

    fun noteOn(c: Context) = p(c).getBoolean("awNote", true) && nm(c).areNotificationsEnabled() && nm(c).getNotificationChannel(CH)?.importance != NotificationManager.IMPORTANCE_NONE
    fun setNote(c: Context, on: Boolean) { p(c).edit().putBoolean("awNote", on).commit(); notice(c) }
    fun s(c: Context, t: String, e: String) = if ((p(c).getString("lang", "") ?: "").ifEmpty { if (java.util.Locale.getDefault().language == "th") "th" else "en" } == "th") t else e
    private fun build(c: Context, t: String): Notification.Builder {
        nm(c).createNotificationChannel(NotificationChannel(CH, s(c, "ไม่ให้หน้าจอดับ", "Keep the screen on"), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        return Notification.Builder(c, CH).setSmallIcon(R.drawable.ic_bulb_on).setColor(0xFF3B5BDB.toInt()).setContentTitle(t).setShowWhen(false).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
    }
    /** แจ้งเตือนเงียบ กดปิดได้ ขึ้นเฉพาะตอนใช้กับทั้งโทรศัพท์ */
    fun notice(c: Context) {
        if (mode(c) != 2 || !noteOn(c)) { nm(c).cancel(NOTE); return }
        val off = PendingIntent.getBroadcast(c, 0, Intent(c, AwakeOff::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm(c).notify(NOTE, build(c, s(c, "ไม่ให้หน้าจอดับ: ทุกแอป", "Keep the screen on: All apps")).setOngoing(true)
            .addAction(Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_bulb), s(c, "ให้จอดับตามปกติ", "Let the screen turn off"), off).build()).build())
    }

    private fun watch(c: Context, on: Boolean) { val js = c.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        try { if (on) js.schedule(JobInfo.Builder(JOB, ComponentName(c, AwakeWatch::class.java)).setPeriodic(900_000L).setPersisted(true).build()) else js.cancel(JOB) } catch (e: Exception) { android.util.Log.w("FT_AWAKE", "watch", e) } }
    /** แบตเหลือ 15% และไม่ได้เสียบชาร์จ: กลับเป็นปกติเอง ลืมปิดแบตก็ไม่หมด */
    fun low(c: Context): Boolean {
        val i = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return false
        val pc = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / maxOf(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100))
        return pc <= 15 && i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) == 0
    }
    fun check(c: Context) {
        sync(c); if (mode(c) != 2) return
        if (!low(c)) { notice(c); return }
        if (back(c) && noteOn(c)) nm(c).notify(LOW, build(c, s(c, "แบตใกล้หมด หน้าจอจะดับตามปกติแล้ว", "Battery is low. The screen will turn off as usual")).setAutoCancel(true).build())
    }
}

/** ปุ่ม "ปิด" ในแจ้งเตือน */
class AwakeOff : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { val x = c.applicationContext
    if (!Awake.back(x)) android.widget.Toast.makeText(x, Awake.s(x, "FreeTurn ไม่ได้รับอนุญาตแล้ว เปิดแอปแล้วปิดจากหน้าตั้งค่า", "FreeTurn is no longer allowed to do this. Turn it off in the app's settings"), android.widget.Toast.LENGTH_LONG).show() } }
/** ปิดเปิดเครื่องแล้วแจ้งเตือนหาย แต่เวลาดับจอยังอยู่: เอาแจ้งเตือนกลับมา */
class AwakeBoot : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_BOOT_COMPLETED) { Awake.sync(c.applicationContext); Awake.notice(c.applicationContext) } } }
class AwakeWatch : JobService() { override fun onStartJob(p: JobParameters): Boolean { Awake.check(applicationContext); return false }; override fun onStopJob(p: JobParameters) = false }
