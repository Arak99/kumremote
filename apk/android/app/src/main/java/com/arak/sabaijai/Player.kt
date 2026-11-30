// Sabaijai — เพลงในมือถือ: เปิด YouTube Music ให้เล่นเอง, ปุ่มหยุด/ต่อไป/ก่อนหน้า, เสียงดัง/เบา, แจ้งเตือน "กำลังเล่น"
package com.arak.sabaijai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.SearchManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.view.KeyEvent

object Player {
    /** ใช้ในชุดทดสอบ: แอปที่ถูกเปิดล่าสุด */
    @Volatile var lastLaunch = ""
    /** แพ็กเกจ YouTube Music (ชุดทดสอบเปลี่ยนเป็นแอปปลอม เพราะเครื่องจำลองมี YouTube Music ตัวจริงติดมา) */
    @Volatile var ytm = Proto.YTM

    fun installed(ctx: Context, pkg: String) = try { ctx.packageManager.getPackageInfo(pkg, 0); true } catch (e: Exception) { false }

    /** เปิดเพลงในมือถือ → ชื่อแอปที่เปิด ("YouTube Music" / "YouTube" / "เบราว์เซอร์") หรือ null = เปิดไม่ได้ */
    fun play(ctx: Context, id: String?, q: String): String? {
        val tries = mutableListOf<Pair<String, Intent>>()
        if (id != null) {
            tries += "YouTube Music" to Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/watch?v=$id")).setPackage(ytm)
        } else {
            tries += "YouTube Music" to Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).setPackage(ytm)
                .putExtra(SearchManager.QUERY, q).putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
        }
        val web = if (id != null) "https://www.youtube.com/watch?v=$id" else "https://www.youtube.com/results?search_query=" + Uri.encode(q)
        tries += "YouTube" to Intent(Intent.ACTION_VIEW, Uri.parse(web)).setPackage(Proto.YT)
        tries += "browser" to Intent(Intent.ACTION_VIEW, Uri.parse(if (id != null) "https://music.youtube.com/watch?v=$id" else web))
        for ((name, it) in tries) {
            try { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); lastLaunch = (it.`package` ?: "browser") + " " + (it.data ?: q); return name } catch (e: Exception) {}
        }
        return null
    }

    private fun am(ctx: Context) = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    fun key(ctx: Context, code: Int) {
        val t = SystemClock.uptimeMillis(); val a = am(ctx)
        a.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        a.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
    }
    fun playing(ctx: Context) = am(ctx).isMusicActive
    /** เสียงเพลงดัง/เบา ทีละ 2 ขั้น (ขึ้นแถบเสียงของมือถือให้เห็น) → ระดับใหม่เป็น % */
    fun volume(ctx: Context, up: Boolean): Int {
        val a = am(ctx)
        repeat(2) { a.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, if (it == 1) AudioManager.FLAG_SHOW_UI else 0) }
        val max = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return a.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max
    }

    // ---------- แจ้งเตือน "กำลังเล่น" (ไว้กลับมาสั่งด้วยเสียงตอนอยู่ในแอปเพลง) ----------
    private const val CH = "music"; private const val NID = 7
    fun notify(ctx: Context, title: String) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CH, L.t("เพลงที่กำลังเล่น", "Now playing"), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val listen = PendingIntent.getActivity(ctx, 1, Intent(ctx, MainActivity::class.java).putExtra("listen", true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), flags)
        val open = PendingIntent.getActivity(ctx, 2, Intent(ctx, MainActivity::class.java), flags)
        fun k(code: Int, rq: Int) = PendingIntent.getBroadcast(ctx, rq, Intent(ctx, KeyReceiver::class.java).putExtra("k", code), flags)
        @Suppress("DEPRECATION")
        val b = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, CH) else Notification.Builder(ctx))
            .setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(L.t("สบายใจ · แตะ \"พูดสั่ง\" แล้วพูดได้เลย", "Sabaijai · tap \"Speak\" and say a command"))
            .setContentIntent(open).setOnlyAlertOnce(true).setShowWhen(false)
            .addAction(Notification.Action.Builder(null, L.t("🎤 พูดสั่ง", "🎤 Speak"), listen).build())
            .addAction(Notification.Action.Builder(null, L.t("⏯ หยุด/เล่น", "⏯ Pause/Play"), k(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 3)).build())
            .addAction(Notification.Action.Builder(null, L.t("⏭ ต่อไป", "⏭ Next"), k(KeyEvent.KEYCODE_MEDIA_NEXT, 4)).build())
        nm.notify(NID, b.build())
    }
    fun cancel(ctx: Context) = (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NID)
}

/** ปุ่มบนแจ้งเตือน → ส่งปุ่มมีเดียให้แอปเพลง */
class KeyReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) { val k = i.getIntExtra("k", 0); if (k != 0) Player.key(ctx, k) }
}
