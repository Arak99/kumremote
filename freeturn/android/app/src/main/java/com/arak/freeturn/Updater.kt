package com.arak.freeturn

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** อัปเดตตัวเองในแอป: ถามรุ่น → โหลด → ให้ Android ติดตั้งทับ (Android ตรวจกุญแจเซ็นให้อีกชั้น) */
object Updater {
    enum class S { IDLE, ASKING, LATEST, OFFLINE, NEWER, PERM, LOADING, INSTALLING, FAILED }
    const val SITE = "https://arak99.github.io/kumremote/freeturn/"
    @Volatile var state = S.IDLE; private set
    @Volatile var newer = ""; private set
    @Volatile var pct = 0; private set
    /** สาเหตุที่ไม่สำเร็จ: net โหลดไม่ได้ · file ไฟล์ไม่ถูกต้อง · install ติดตั้งไม่ได้ · cancel ผู้ใช้กดยกเลิก */
    @Volatile var why = ""; private set
    var onChange: () -> Unit = {}
    var owner: Any? = null
    @Volatile private var session = -1; @Volatile private var asking = false
    /** กลับมาที่แอปทั้งที่หน้ายืนยันติดตั้งยังไม่ได้กด: เลิกรอบนั้น ปุ่มกลับมากดใหม่ได้ */
    fun back(c: Context) { if (state != S.INSTALLING || !asking) return; val id = session
        ui.postDelayed({ if (state == S.INSTALLING && asking && id == session) { asking = false; try { c.applicationContext.packageManager.packageInstaller.abandonSession(id) } catch (e: Exception) {}; to(S.FAILED, "cancel") } }, 1500) }
    var confirm: ((Intent) -> Unit)? = null
    private val ui = Handler(Looper.getMainLooper())
    val busy get() = state == S.ASKING || state == S.LOADING || state == S.INSTALLING

    private fun to(s: S, w: String = "") { android.util.Log.i("FT_UPD", "$s $newer $w"); why = w; state = s; ui.post { onChange() } }
    private fun prefs(c: Context) = c.getSharedPreferences("freeturn", Context.MODE_PRIVATE)
    private fun base(c: Context) = if (c.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) prefs(c).getString("base", SITE)!! else SITE
    fun ver(c: Context) = c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: ""
    fun allowed(c: Context) = c.packageManager.canRequestPackageInstalls()

    private fun open(u: String) = (URL(u).openConnection() as HttpURLConnection).apply { connectTimeout = 10_000; readTimeout = 15_000
        if (responseCode != 200) { val r = responseCode; disconnect(); throw java.io.IOException("HTTP $r") } }

    /** quiet = เช็กเองตอนเปิดแอป ไม่ขึ้นข้อความถ้าไม่มีอะไรใหม่ */
    fun ask(c0: Context, quiet: Boolean) {
        if (busy) return
        val c = c0.applicationContext; val before = state
        if (!quiet) to(S.ASKING)
        Thread {
            val v = try { val h = open(base(c) + "version.json?t=" + System.currentTimeMillis())
                try { JSONObject(h.inputStream.bufferedReader().readText()).getString("android") } finally { h.disconnect() } } catch (e: Exception) { null }
            if (quiet && busy) return@Thread
            if (v != null) prefs(c).edit().putLong("asked", System.currentTimeMillis()).apply()
            when {
                v != null && MainActivity.isNewer(v, ver(c)) -> { newer = v; to(S.NEWER) }
                quiet -> state = before
                else -> to(if (v == null) S.OFFLINE else S.LATEST)
            }
        }.start()
    }
    fun needPermission() = to(S.PERM)

    fun install(c0: Context) {
        if (busy || newer == "") return
        val c = c0.applicationContext; pct = 0; to(S.LOADING)
        Thread { try { load(c)?.let { commit(c, it) } } catch (e: Exception) { android.util.Log.w("FT_UPD", "install", e); to(S.FAILED, "install") } }.start()
    }

    private fun load(c: Context): File? {
        val dir = File(c.cacheDir, "upd").apply { mkdirs() }; dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, "FreeTurn.apk")
        try {
            val h = open(base(c) + "FreeTurn_v$newer.apk"); val total = h.contentLength.toLong(); var got = 0L
            try { h.inputStream.use { i -> f.outputStream().use { o ->
                val buf = ByteArray(64 * 1024)
                while (true) { val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n); got += n
                    if (total > 0) { val p = (got * 100 / total).toInt(); if (p != pct) { pct = p; ui.post { onChange() } } } }
            } } } finally { h.disconnect() }
            if (total > 0 && got != total) throw java.io.IOException("short")
        } catch (e: Exception) { android.util.Log.w("FT_UPD", "load", e); to(S.FAILED, "net"); return null }
        @Suppress("DEPRECATION") fun code(p: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()
        val a = c.packageManager.getPackageArchiveInfo(f.path, 0)
        if (a == null || a.packageName != c.packageName || code(a) <= code(c.packageManager.getPackageInfo(c.packageName, 0))) { f.delete(); to(S.FAILED, "file"); return null }
        return f
    }

    private fun commit(c: Context, f: File) {
        to(S.INSTALLING); prefs(c).edit().putLong("updAt", System.currentTimeMillis()).commit()
        val pi = c.packageManager.packageInstaller
        val q = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(c.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED) }
        try { pi.mySessions.forEach { pi.abandonSession(it.sessionId) } } catch (e: Exception) {}
        asking = false; session = pi.createSession(q); pi.openSession(session).use { s ->
            s.openWrite("base.apk", 0, f.length()).use { o -> f.inputStream().use { it.copyTo(o) }; s.fsync(o) }
            val fl = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            s.commit(PendingIntent.getBroadcast(c, 41, Intent(c, InstallResult::class.java), fl).intentSender)
        }
    }

    fun result(st: Int, i: Intent) {
        val id = i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1); if (id != -1 && session != -1 && id != session) return   // ผลของรอบเก่าที่เลิกไปแล้ว
        android.util.Log.i("FT_UPD", "result $st ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
        when (st) {
            PackageInstaller.STATUS_SUCCESS -> {}
            PackageInstaller.STATUS_PENDING_USER_ACTION -> { @Suppress("DEPRECATION") val q = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT); val f = confirm
                if (q == null || f == null) to(S.FAILED, "install") else { asking = true; f(q) } }
            PackageInstaller.STATUS_FAILURE_ABORTED -> { asking = false; if (state == S.INSTALLING) to(S.FAILED, "cancel") }
            else -> to(S.FAILED, "install")
        }
    }
}

/** อัปเดตเสร็จ: เปิดแอปกลับมาให้เอง ถ้า Android รุ่นนั้นยอม */
class Replaced : BroadcastReceiver() {
    companion object { const val ID = 7 }
    /** Android รุ่นใหม่ไม่ให้แอปเด้งขึ้นมาเอง จึงแจ้งเตือนให้แตะเปิด (เฉพาะคนที่อนุญาตไว้) */
    private fun notice(c: Context) { try {
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val l = c.getSharedPreferences("freeturn", Context.MODE_PRIVATE).getString("lang", ""); val th = if (l == "") c.resources.configuration.locales[0].language == "th" else l == "th"
        val m = c.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        m.createNotificationChannel(android.app.NotificationChannel("update", if (th) "อัปเดตแอป" else "App updates", android.app.NotificationManager.IMPORTANCE_HIGH))
        val go = PendingIntent.getActivity(c, 7, Intent(c, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        m.notify(ID, android.app.Notification.Builder(c, "update").setSmallIcon(R.drawable.ic_reset).setContentTitle("FreeTurn").setContentText(if (th) "อัปเดตแล้ว แตะเพื่อเปิด" else "Updated. Tap to open").setContentIntent(go).setAutoCancel(true).setColor(Gallery.MAIN).build())
    } catch (e: Exception) { android.util.Log.w("FT_UPD", "notice", e) } }
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val p = c.getSharedPreferences("freeturn", Context.MODE_PRIVATE); val t = p.getLong("updAt", 0); p.edit().remove("updAt").apply()
        if (System.currentTimeMillis() - t > 120_000L) return
        notice(c)
        try { c.startActivity(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {}
    }
}

/** ผลการติดตั้งจาก Android */
class InstallResult : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) = Updater.result(i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE), i)
}
