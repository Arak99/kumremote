package com.arak.freeturn

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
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
            val v = version(c)
            if (quiet && busy) return@Thread
            if (v != null) prefs(c).edit().putLong("asked", System.currentTimeMillis()).apply()
            when {
                v != null && MainActivity.isNewer(v, ver(c)) -> { newer = v; seen(c, v); to(S.NEWER); AutoUpdate.soon(c) }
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

    /** โหลดไฟล์รุ่น v มาไว้ที่ f · โหลดไม่ครบ = โยน IOException */
    private fun fetch(c: Context, v: String, f: File, on: (Int) -> Unit) {
        val h = open(base(c) + "FreeTurn_v$v.apk"); val total = h.contentLength.toLong(); var got = 0L; var p0 = -1
        try { h.inputStream.use { i -> f.outputStream().use { o ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n); got += n
                if (total > 0) { val p = (got * 100 / total).toInt(); if (p != p0) { p0 = p; on(p) } } }
        } } } finally { h.disconnect() }
        if (total > 0 && got != total) throw java.io.IOException("short")
    }
    /** เป็นแอปเรา และใหม่กว่าที่ใช้อยู่จริง */
    private fun good(c: Context, f: File): Boolean {
        @Suppress("DEPRECATION") fun code(p: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()
        val a = c.packageManager.getPackageArchiveInfo(f.path, 0) ?: return false
        return a.packageName == c.packageName && code(a) > code(c.packageManager.getPackageInfo(c.packageName, 0))
    }
    private fun load(c: Context): File? {
        val dir = File(c.cacheDir, "upd").apply { mkdirs() }; dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, "FreeTurn.apk")
        try { fetch(c, newer, f) { pct = it; ui.post { onChange() } } } catch (e: Exception) { android.util.Log.w("FT_UPD", "load", e); to(S.FAILED, "net"); return null }
        if (!good(c, f)) { f.delete(); to(S.FAILED, "file"); return null }
        return f
    }

    // ---- อัปเดตให้เอง: ทำเงียบๆ ตอนไม่ได้ใช้แอป ไม่แตะสถานะที่หน้าจอใช้
    val live: MutableSet<Any> = java.util.Collections.synchronizedSet(HashSet()); @Volatile private var left = 0L; @Volatile private var alone = ""
    fun leave(a: Any) { if (live.remove(a)) left = System.currentTimeMillis() }
    private fun inUse() = live.isNotEmpty() || System.currentTimeMillis() - left < 60_000L
    /** จะอัปเดตให้เองอยู่แล้ว การ์ดไม่ต้องขึ้น (รอเกิน 2 วันหรือ Android ไม่ยอม ค่อยขึ้นให้กดเอง) */
    fun hold(c: Context): Boolean { val p = prefs(c); return AutoUpdate.can(c) && p.getString("autoNo", "") != newer && System.currentTimeMillis() - p.getLong("seenT", 0) < 2 * 86_400_000L }
    private fun seen(c: Context, v: String) { val p = prefs(c); if (p.getString("seenV", "") != v) p.edit().putString("seenV", v).putLong("seenT", System.currentTimeMillis()).apply() }
    private fun version(c: Context): String? = try { val h = open(base(c) + "version.json?t=" + System.currentTimeMillis())
        try { JSONObject(h.inputStream.bufferedReader().readText()).getString("android") } finally { h.disconnect() } } catch (e: Exception) { null }
    /** true = ยังไม่ได้ทำ ลองใหม่ทีหลัง */
    fun auto(c: Context): Boolean { try {
        if (!AutoUpdate.can(c)) return false; if (busy) return true
        val v = version(c) ?: return true; if (!MainActivity.isNewer(v, ver(c)) || prefs(c).getString("autoNo", "") == v) return false
        seen(c, v); val dir = File(c.cacheDir, "updauto").apply { mkdirs() }; val f = File(dir, "$v.apk")
        if (!f.exists()) { dir.listFiles()?.forEach { it.delete() }; val part = File(dir, "part"); fetch(c, v, part) {}; if (!good(c, part) || !part.renameTo(f)) { part.delete(); android.util.Log.w("FT_UPD", "auto bad file"); return false } }
        if (inUse() || busy || !AutoUpdate.can(c)) { android.util.Log.i("FT_UPD", "auto waits $v"); return true }
        android.util.Log.i("FT_UPD", "auto install $v"); alone = v; commit(c, f, true); return false
    } catch (e: Exception) { android.util.Log.w("FT_UPD", "auto", e); alone = ""; return true } }

    private fun commit(c: Context, f: File, quiet: Boolean = false) {
        if (!quiet) { alone = ""; to(S.INSTALLING); prefs(c).edit().putLong("updAt", System.currentTimeMillis()).commit() }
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

    fun result(c: Context, st: Int, i: Intent) {
        val id = i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1); if (id != -1 && session != -1 && id != session) return   // ผลของรอบเก่าที่เลิกไปแล้ว
        android.util.Log.i("FT_UPD", "result $st ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
        if (alone != "") {   // ทำเองเงียบๆ แล้ว Android ไม่ยอม: ไม่เด้งอะไรขึ้นมา ครั้งหน้าที่เปิดแอปค่อยขึ้นการ์ดให้กดเอง
            if (st != PackageInstaller.STATUS_SUCCESS) { prefs(c).edit().putString("autoNo", alone).apply(); alone = ""; if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) try { c.packageManager.packageInstaller.abandonSession(session) } catch (e: Exception) {}; ui.post { onChange() } }
            return }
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
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        AutoUpdate.plan(c); Awake.notice(c)
        val p = c.getSharedPreferences("freeturn", Context.MODE_PRIVATE); val t = p.getLong("updAt", 0); p.edit().remove("updAt").apply()
        if (System.currentTimeMillis() - t > 120_000L) return
        try { c.startActivity(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {}
    }
}

/** ผลการติดตั้งจาก Android */
class InstallResult : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) = Updater.result(c.applicationContext, i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE), i)
}

/** เช็กรุ่นใหม่วันละครั้งและหลังเลิกใช้แอป เฉพาะตอนต่อ Wi-Fi แล้วติดตั้งเงียบๆ (Android 12 ขึ้นไป) */
class AutoUpdate : JobService() {
    override fun onStartJob(p: JobParameters): Boolean { Thread { val again = Updater.auto(applicationContext); if (again && p.jobId == DAILY) soon(applicationContext); jobFinished(p, again && p.jobId == SOON) }.start(); return true }
    override fun onStopJob(p: JobParameters) = true
    companion object {
        const val DAILY = 1; const val SOON = 2
        private fun on(c: Context) = Build.VERSION.SDK_INT >= 31 && c.getSharedPreferences("freeturn", Context.MODE_PRIVATE).getBoolean("auto", true)
        fun can(c: Context) = on(c) && Updater.allowed(c)
        private fun js(c: Context) = c.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        private fun job(c: Context, id: Int) = JobInfo.Builder(id, ComponentName(c, AutoUpdate::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
        fun plan(c: Context) { try { if (!on(c)) { js(c).cancel(DAILY); js(c).cancel(SOON) } else if (js(c).getPendingJob(DAILY) == null) js(c).schedule(job(c, DAILY).setPeriodic(86_400_000L).setPersisted(true).build()) } catch (e: Exception) { android.util.Log.w("FT_UPD", "plan", e) } }
        fun soon(c: Context) { try { if (can(c)) js(c).schedule(job(c, SOON).setMinimumLatency(90_000L).setBackoffCriteria(600_000L, JobInfo.BACKOFF_POLICY_LINEAR).build()) } catch (e: Exception) { android.util.Log.w("FT_UPD", "soon", e) } }
    }
}
