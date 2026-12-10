// PhoneMic (ไมค์มือถือ) — v2.8: อัปเดตแอปตัวเอง (โหลด + ติดตั้งเองเงียบๆ ไม่ต้องไปหาไฟล์กด)
// Android 12+: แอปที่ "อัปเดตตัวเอง" ติดตั้งได้โดยไม่ถามผู้ใช้ ถ้าได้สิทธิ์ "ติดตั้งแอปจากแหล่งนี้" ไว้ (เปิดครั้งเดียว)
// หลัก: ไม่อัปเดตตอนไมค์กำลังทำงาน (จะได้ไม่เงียบกลางคัน) → รอหยุดไมค์ก่อน
package com.arak.sabaijaimic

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
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONObject
import java.io.File

object Updater {
    const val SITE = "https://arak99.github.io/kumremote/mic/"
    /** ชุดทดสอบเปลี่ยนที่โหลดได้ */
    @Volatile var base = SITE
    /** รุ่นใหม่ที่เจอ (null = เป็นรุ่นล่าสุด/ยังไม่รู้) */
    @Volatile var newVer: String? = null
    /** ข้อความบนแถบอัปเดต ("" = ใช้ข้อความปกติ) */
    @Volatile var state = ""
    @Volatile var busy = false
    @Volatile var failed = false
    /** เพิ่งส่งไฟล์ให้ Android ติดตั้ง → อย่าส่งซ้ำ (เดิมกดอัปเดต + หยุดไมค์ ส่งซ้อน 2 รอบ) */
    @Volatile var committedAt = 0L
    /** v2.15 เลขรุ่นของคอมที่ต่ออยู่ (บอกตอนต่อ) */
    @Volatile var pcVersion: String? = null
    fun pcNewer() = pcVersion?.let { newer(it, Proto.VERSION) } ?: false
    private var lastRun = 0L
    private const val CH = "upd"

    enum class Res { LATEST, NO_NET, WAIT_MIC, NEED_PERMISSION, INSTALLING, FAILED, BUSY }

    private fun log(s: String) = android.util.Log.i("SBJMIC_UPD", s)

    fun canInstall(ctx: Context) = Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    fun newer(a: String, b: String): Boolean {
        val x = a.split(".").map { it.toIntOrNull() ?: 0 }; val y = b.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) { val p = x.getOrElse(i) { 0 }; val q = y.getOrElse(i) { 0 }; if (p != q) return p > q }
        return false
    }

    /** เช็ก → โหลด → ติดตั้ง. เรียกจากเธรดเบื้องหลังเท่านั้น
     *  @param now กดเองจากหน้าจอ (ไม่รอรอบ, ไมค์เปิดอยู่ก็หยุดไมค์แล้วอัปเดต แล้วเปิดไมค์ต่อให้หลังอัปเดต)
     *  @param fromUi เรียกจากหน้าแอป (ไม่ต้องเด้งแจ้งเตือนขอสิทธิ์ เพราะหน้าจอบอกเอง) */
    fun run(ctx0: Context, now: Boolean = false, fromUi: Boolean = false): Res {
        val ctx = ctx0.applicationContext
        if (busy || System.currentTimeMillis() - committedAt < 90_000L) return Res.BUSY
        if (!now && System.currentTimeMillis() - lastRun < 10 * 60_000L && newVer == null && !pcNewer()) return Res.LATEST
        lastRun = System.currentTimeMillis()
        busy = true
        try {
            var nv: String? = null
            try {
                Net.http.newCall(okhttp3.Request.Builder().url(base + "version.json?t=" + System.currentTimeMillis()).build()).execute().use { r ->
                    if (r.isSuccessful) nv = JSONObject(r.body?.string() ?: "{}").optString("android").ifBlank { null }
                }
            } catch (e: Exception) { log("check failed: ${e.message}") }
            val v = nv ?: return Res.NO_NET
            if (!newer(v, Proto.VERSION)) { newVer = null; state = ""; return Res.LATEST }
            newVer = v
            if (MicState.running && !now) { state = L.t("มีรุ่นใหม่ v$v — จะอัปเดตเองตอนหยุดไมค์", "New version v$v — updates itself when the mic stops"); log("wait mic $v"); return Res.WAIT_MIC }
            if (!canInstall(ctx)) {
                state = L.t("มีรุ่นใหม่ v$v — แตะเพื่อตั้งให้อัปเดตเอง (ครั้งเดียว)", "New version v$v — tap to allow automatic updates (once)")
                if (!fromUi) notePermission(ctx, v)
                log("need permission $v"); return Res.NEED_PERMISSION
            }
            if (MicState.running) { Store(ctx).resumeMic = true; MicService.stop(ctx); Thread.sleep(1500) }
            // โหลดไฟล์
            val dir = File(ctx.cacheDir, "upd"); dir.mkdirs(); dir.listFiles()?.forEach { it.delete() }
            val f = File(dir, "PhoneMic.apk")
            state = L.t("กำลังโหลดรุ่นใหม่ v$v — เสร็จแล้วติดตั้งเอง ไม่ต้องกดอะไร", "Downloading v$v — it installs by itself when done")
            try {
                Net.http.newCall(okhttp3.Request.Builder().url(base + "PhoneMic_v$v.apk").build()).execute().use { r ->
                    if (!r.isSuccessful) throw IllegalStateException("HTTP ${r.code}")
                    val body = r.body ?: throw IllegalStateException("empty")
                    val total = body.contentLength(); var got = 0L; var lastPct = -1
                    body.byteStream().use { ins -> f.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) { val n = ins.read(buf); if (n < 0) break; out.write(buf, 0, n); got += n
                            if (total > 0) { val p = (got * 100 / total).toInt(); if (p != lastPct) { lastPct = p; state = L.t("กำลังโหลดรุ่นใหม่ v$v ($p%) — เสร็จแล้วติดตั้งเอง ไม่ต้องกดอะไร", "Downloading v$v ($p%) — it installs by itself when done") } } }
                    } }
                }
            } catch (e: Exception) { return fail(ctx, v, L.t("โหลดไม่สำเร็จ — เน็ตหลุด?", "Download failed — no internet?"), e) }
            // ตรวจว่าเป็นแอปนี้จริง และใหม่กว่าจริง
            @Suppress("DEPRECATION")
            val info = ctx.packageManager.getPackageArchiveInfo(f.path, 0)
            val cur = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            @Suppress("DEPRECATION")
            fun code(p: android.content.pm.PackageInfo) = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()
            if (info == null || info.packageName != ctx.packageName || code(info) <= code(cur))
                return fail(ctx, v, L.t("ไฟล์ที่โหลดมาไม่ถูกต้อง", "The downloaded file isn't right"), null)
            // ติดตั้ง
            state = L.t("กำลังติดตั้ง v$v — แอปจะปิดไปครู่เดียว เสร็จแล้วมีแจ้งเตือนบอก", "Installing v$v — the app closes for a moment; a notification tells you when it's done")
            val pi = ctx.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(ctx.packageName)
            if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            val id = pi.createSession(params)
            pi.openSession(id).use { s ->
                s.openWrite("base.apk", 0, f.length()).use { out -> f.inputStream().use { it.copyTo(out) }; s.fsync(out) }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val cb = PendingIntent.getBroadcast(ctx, 41, Intent(ctx, InstallResult::class.java).putExtra("v", v), flags)
                Store(ctx).updatingTo = v
                log("commit $v")
                committedAt = System.currentTimeMillis()
                s.commit(cb.intentSender)
            }
            return Res.INSTALLING
        } catch (e: Exception) {
            return fail(ctx, newVer ?: "?", L.t("อัปเดตไม่สำเร็จ", "Update failed"), e)
        } finally { busy = false }
    }

    private fun fail(ctx: Context, v: String, msg: String, e: Exception?): Res {
        log("fail $v: $msg ${e?.message ?: ""}")
        failed = true; state = L.t("$msg — แตะเพื่อลองใหม่", "$msg — tap to try again")
        if (Store(ctx).resumeMic) resumeMic(ctx)
        return Res.FAILED
    }

    fun channel(ctx: Context): NotificationManager {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH) == null)
            nm.createNotificationChannel(NotificationChannel(CH, L.t("อัปเดตแอป", "App updates"), NotificationManager.IMPORTANCE_DEFAULT))
        return nm
    }
    fun note(ctx: Context, id: Int, title: String, text: String, tap: PendingIntent?, timeoutMs: Long = 0) {
        try {
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, CH) else @Suppress("DEPRECATION") Notification.Builder(ctx)
            b.setSmallIcon(R.drawable.ic_stat_mic).setColor(android.graphics.Color.rgb(15, 159, 110)).setContentTitle(title).setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text)).setAutoCancel(true)
                .setContentIntent(tap ?: openApp(ctx))
            if (timeoutMs > 0 && Build.VERSION.SDK_INT >= 26) b.setTimeoutAfter(timeoutMs)
            channel(ctx).notify(id, b.build())
        } catch (_: Exception) {}
    }
    fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(ctx, 5, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun notePermission(ctx: Context, v: String) {
        val st = Store(ctx); if (st.askedPermFor == v) return; st.askedPermFor = v
        note(ctx, 4, L.t("PhoneMic มีรุ่นใหม่ v$v", "PhoneMic v$v is available"),
            L.t("แตะเพื่อตั้งให้แอปอัปเดตตัวเอง (ทำครั้งเดียว ครั้งต่อไปอัปเดตเองเงียบๆ)", "Tap to let the app update itself (once — later updates install by themselves)"), null)
    }

    /** หลังอัปเดตแบบกดเองระหว่างไมค์เปิด → แจ้งเตือนให้แตะครั้งเดียวเพื่อเปิดไมค์ต่อ
     *  (ทดสอบแล้ว: ถ้าเปิดไมค์เองตอนแอปไม่ได้อยู่บนจอ Android ไม่ให้ใช้ไมค์จริง → ต้องแตะให้แอปขึ้นจอก่อน) */
    fun resumeMic(ctx: Context) {
        val st = Store(ctx); if (!st.resumeMic) return; st.resumeMic = false
        log("resume -> notification")
        note(ctx, 6, L.t("แตะเพื่อเปิดไมค์ต่อ", "Tap to turn the mic back on"), L.t("อัปเดตเสร็จแล้ว แตะครั้งเดียวไมค์จะกลับมาส่งเสียงให้คอม", "The update is done — one tap and the mic goes back to the computer"),
            PendingIntent.getActivity(ctx, 7, Intent(ctx, MainActivity::class.java).putExtra("startMic", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }

    /** เช็กเองเป็นระยะ ทุก 3 ชม. (มีเน็ต) แม้ไม่ได้เปิดแอป */
    fun schedule(ctx: Context) {
        try {
            val js = ctx.getSystemService(JobScheduler::class.java)
            if (js.getPendingJob(77) != null) return
            js.schedule(JobInfo.Builder(77, ComponentName(ctx, UpdateJob::class.java))
                .setPeriodic(3 * 3600_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build())
        } catch (e: Exception) { log("schedule: ${e.message}") }
    }
    /** หลังหยุดไมค์ → ถ้ามีรุ่นใหม่ค้างอยู่ อัปเดตเลย */
    fun afterMicStop(ctx: Context) { val c = ctx.applicationContext; Thread { Thread.sleep(3000); if (!MicState.running) run(c) }.start() }
}

/** ผลการติดตั้งจาก Android */
class InstallResult : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val v = i.getStringExtra("v") ?: "?"
        val st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        android.util.Log.i("SBJMIC_UPD", "result $v status=$st msg=${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
        when (st) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // มือถือรุ่นเก่า/ยังไม่ได้สิทธิ์ครบ: Android ขอให้กด "ติดตั้ง" เอง → ถ้าแอปอยู่บนจอเด้งให้เลย ไม่งั้นแจ้งเตือน
                @Suppress("DEPRECATION") val confirm = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val a = MainActivity.current
                if (a != null && a.isVisibleNow()) a.startActivity(confirm)
                else Updater.note(ctx, 4, L.t("แตะเพื่อติดตั้ง PhoneMic v$v", "Tap to install PhoneMic v$v"), L.t("โหลดเสร็จแล้ว แตะแล้วกด \"ติดตั้ง\"", "Downloaded — tap, then tap \"Install\""),
                    PendingIntent.getActivity(ctx, 8, confirm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                Updater.state = L.t("รอกด \"ติดตั้ง\" v$v", "Waiting for you to tap \"Install\" v$v")
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            else -> {
                Updater.committedAt = 0L; Updater.failed = true
                Updater.state = L.t("ติดตั้ง v$v ไม่สำเร็จ — แตะเพื่อลองใหม่", "Couldn't install v$v — tap to try again")
                if (Store(ctx).resumeMic) Updater.resumeMic(ctx)
            }
        }
    }
}

/** Android แจ้งว่าแอปนี้เพิ่งถูกอัปเดต (โดยตัวเองหรือโดยวิธีอื่น) */
class Replaced : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        L.load(ctx)
        val st = Store(ctx); val to = st.updatingTo; st.updatingTo = null
        val vn = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (_: Exception) { Proto.VERSION }
        android.util.Log.i("SBJMIC_UPD", "replaced now=$vn expected=$to")
        Updater.note(ctx, 4, L.t("อัปเดต PhoneMic เป็น v$vn แล้ว", "PhoneMic updated to v$vn"),
            L.t("อัปเดตเองเรียบร้อย ใช้ต่อได้เลย", "Updated by itself — ready to use"), null, 3600_000L)
        Updater.resumeMic(ctx)
        Updater.schedule(ctx)
    }
}

class UpdateJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        L.load(this)
        Thread { try { Updater.run(this) } finally { jobFinished(p, false) } }.start()
        return true
    }
    override fun onStopJob(p: JobParameters) = true
}
