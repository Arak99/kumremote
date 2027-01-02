package com.arak.freeturn

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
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
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** อัปเดตตัวเองในแอป: ถามรุ่น → โหลด (ค้างแล้วต่อจากเดิม) → ให้ Android ติดตั้งทับ (Android ตรวจกุญแจเซ็นให้อีกชั้น)
 *  งานที่ผู้ใช้กดเองจดไว้ในเครื่อง สลับแอปหรือแอปถูกปิดกลางทางก็ทำต่อได้ */
object Updater {
    enum class S { IDLE, ASKING, LATEST, OFFLINE, NEWER, PERM, LOADING, INSTALLING, FAILED }
    const val SITE = "https://arak99.github.io/kumremote/freeturn/"
    @Volatile var state = S.IDLE; private set
    @Volatile var newer = ""; private set
    @Volatile var pct = 0; private set
    /** สาเหตุที่ไม่สำเร็จ: net โหลดไม่ได้ · file ไฟล์ไม่ถูกต้อง · install ติดตั้งไม่ได้ · cancel ผู้ใช้กดยกเลิก */
    @Volatile var why = ""; private set
    @Volatile var onChange: () -> Unit = {}
    @Volatile var owner: Any? = null
    @Volatile var confirm: ((Intent) -> Unit)? = null

    private val ui = Handler(Looper.getMainLooper())
    private val gate = Any(); private val transfer = Any()
    private var running = false; private var autoRunning = false; private var askNo = 0L
    private var resumed: Any? = null; private var resumeNo = 0L
    private var session = -1; private var asking = false; private var prompt: Intent? = null
    private var launchNo = -1L; private var launching = false; private var retryAfter = -1L
    private var watching = false; private var lateNet = false
    private var offlineAt = -1L; private var frontAt = 0L; @Volatile private var gainAt = 0L

    private const val DAY = 86_400_000L
    private const val NO_NET = 15_000L   // ไม่มีเน็ตนานเท่านี้ขณะดูอยู่ ค่อยบอก
    private const val STUCK = 45_000L    // มีเน็ตแต่ไม่ได้ข้อมูลเลยนานเท่านี้ขณะดูอยู่ ค่อยบอก
    // งานที่ผู้ใช้กดเอง
    private const val MV = "manualV"; private const val MT = "manualT"; private const val MU = "manualUrl"; private const val MP = "manualPhase"
    private const val ME = "manualETag"; private const val ML = "manualModified"; private const val MN = "manualLength"; private const val PC = "manualPct"
    private const val LO = "manualLow"   // ต้องโหลดไฟล์ใหม่กลางทาง: เส้นเดินต่อจากตรงนี้ไปถึง 100 ไม่ถอยหลัง
    private const val MS = "manualSid"; private const val SH = "manualShown"; private const val RT = "manualRetries"
    // งานที่แอปอัปเดตให้เอง
    private const val AS = "autoSid"; private const val AV = "autoSessionV"; private const val AT = "autoSessionT"

    val busy get() = state == S.ASKING || state == S.LOADING || state == S.INSTALLING

    private fun changed() { ui.post { onChange() } }
    private fun to(s: S, w: String = "") { android.util.Log.i("FT_UPD", "$s $newer $w"); why = w; state = s; changed() }
    private fun prefs(c: Context) = c.getSharedPreferences("freeturn", Context.MODE_PRIVATE)
    private fun debug(c: Context) = c.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private fun base(c: Context) = if (debug(c)) prefs(c).getString("base", SITE)!! else SITE
    fun ver(c: Context) = c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: ""
    fun allowed(c: Context) = c.packageManager.canRequestPackageInstalls()
    fun pending(c: Context) = !prefs(c).getString(MV, "").isNullOrEmpty()
    private fun phase(c: Context) = prefs(c).getString(MP, "") ?: ""
    private fun front() = resumed != null && resumed === owner
    private fun part(c: Context) = File(File(c.filesDir, "upd"), "FreeTurn.apk")
    private fun now() = SystemClock.elapsedRealtime()

    private fun online(c: Context): Boolean {
        val m = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager; val n = m.activeNetwork ?: return false
        return m.getNetworkCapabilities(n)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }
    private fun connection(u: String) = (URL(u).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000; readTimeout = 15_000; useCaches = false; setRequestProperty("Accept-Encoding", "identity") }
    private fun open(u: String): HttpURLConnection { val h = connection(u)
        try { if (h.responseCode == 200) return h; throw IOException("HTTP ${h.responseCode}") } catch (e: Exception) { h.disconnect(); throw e } }
    private fun abandon(c: Context, id: Int) { if (id >= 0) try { c.packageManager.packageInstaller.abandonSession(id) } catch (e: Exception) {} }
    private fun forgetPrompt() { session = -1; asking = false; prompt = null; launching = false; launchNo = -1L }

    // ---- ทุกฟังก์ชันที่ลงท้าย Locked ต้องเรียกขณะถือ gate ----

    private fun clearLocked(c: Context, keepAt: Boolean = false, abandonIt: Boolean = true) {
        val p = prefs(c); val id = p.getInt(MS, -1); val e = p.edit()
        for (k in listOf(MV, MT, MU, MP, ME, ML, MN, PC, LO, MS, SH, RT)) e.remove(k)
        if (!keepAt) e.remove("updAt")
        e.commit(); forgetPrompt(); retryAfter = -1L; offlineAt = -1L; askNo++
        if (abandonIt) abandon(c, id)
        UpdateShow.unready(c); part(c).parentFile?.deleteRecursively()
    }
    /** มีงานค้างที่ยังใช้ได้ · เก่ากว่า 1 วันหรือติดตั้งรุ่นนั้นไปแล้ว = เลิกเงียบๆ */
    private fun validLocked(c: Context): Boolean {
        val p = prefs(c); val v = p.getString(MV, "") ?: ""; if (v == "") return false
        val installed = !MainActivity.isNewer(v, ver(c))
        if (!installed && System.currentTimeMillis() - p.getLong(MT, 0) <= DAY) return true
        clearLocked(c, keepAt = installed); lateNet = false; newer = ""; pct = 0; to(S.IDLE); return false
    }
    private fun currentLocked(c: Context, v: String, t: Long) = prefs(c).getString(MV, "") == v && prefs(c).getLong(MT, 0) == t
    private fun failLocked(c: Context, w: String) {
        clearLocked(c)
        if (w == "net" && !front()) { lateNet = true; return }   // อยู่แอปอื่น: ค่อยบอกตอนกลับมา
        lateNet = false; to(S.FAILED, w)
    }

    /** quiet = เช็กเองตอนเปิดแอป ไม่ขึ้นข้อความถ้าไม่มีอะไรใหม่ และไม่แทรกงานที่กำลังทำ */
    fun ask(c0: Context, quiet: Boolean) {
        val c = c0.applicationContext
        val ticket = synchronized(gate) {
            if (validLocked(c) || busy || running || lateNet) return
            if (!quiet) to(S.ASKING)
            ++askNo
        }
        Thread {
            val v = version(c); var soon = false
            synchronized(gate) {
                if (ticket != askNo || pending(c) || running) return@Thread
                if (v != null) prefs(c).edit().putLong("asked", System.currentTimeMillis()).apply()
                if (v != null && MainActivity.isNewer(v, ver(c))) { newer = v; seen(c, v); to(S.NEWER); soon = true }
                else if (!quiet) to(if (v == null) S.OFFLINE else S.LATEST)
            }
            if (soon) AutoUpdate.soon(c)
        }.start()
    }
    fun needPermission() { synchronized(gate) { if (!busy && !running) to(S.PERM) } }

    fun install(c0: Context) {
        val c = c0.applicationContext
        synchronized(gate) {
            if (validLocked(c)) {   // กดลองใหม่ทั้งที่งานเดิมยังอยู่: ทำต่อจากเดิม
                if (phase(c) == "download") { offlineAt = -1L; frontAt = now(); if (running) to(S.LOADING) else startLocked(c); UpdateLoad.plan(c); UpdateShow.start(c) }
                return
            }
            if (busy || running || newer == "") return
            if (!MainActivity.isNewer(newer, ver(c))) { newer = ""; to(S.LATEST); return }
            askNo++; lateNet = false; pct = 0; offlineAt = -1L; part(c).parentFile?.deleteRecursively(); forgetPrompt()
            prefs(c).edit().putString(MV, newer).putLong(MT, System.currentTimeMillis()).putString(MU, base(c) + "FreeTurn_v$newer.apk").putString(MP, "download")
                .putInt(PC, 0).putInt(LO, 0).putInt(RT, 0).remove(MN).remove(ME).remove(ML).remove(MS).remove(SH).commit()
            startLocked(c); UpdateLoad.plan(c); UpdateShow.start(c)
        }
    }
    /** งานเบื้องหลังเข้ามาช่วยประคอง หรือทำต่อจากไฟล์ที่ค้างถ้าแอปถูกปิดไปแล้ว */
    fun joinLoad(c: Context): Boolean = synchronized(gate) { if (validLocked(c) && phase(c) == "download") { startLocked(c); true } else false }
    fun wantsLoad(c: Context) = pending(c) && phase(c) == "download"
    /** โหลดอยู่แต่ตอนนี้ไม่มีเน็ต */
    fun waiting(c: Context) = wantsLoad(c) && !online(c)
    fun working(c: Context) = synchronized(gate) { pending(c) && (running || phase(c) == "download") }

    private fun startLocked(c: Context) {
        if (running || !pending(c) || phase(c) == "retry") return
        val p = prefs(c); val v = p.getString(MV, "") ?: ""; val t = p.getLong(MT, 0)
        running = true; newer = v; pct = maxOf(pct, p.getInt(PC, 0)); gainAt = now()
        if (phase(c) == "download") { to(S.LOADING); watchLocked(c) } else to(S.INSTALLING)
        Thread {
            try { manual(c, v, t) }
            catch (e: Exception) { android.util.Log.w("FT_UPD", "manual", e); synchronized(gate) { if (pending(c) && p.getLong(MT, 0) == t) failLocked(c, if (noSpace(e)) "space" else if (e is BadFile) "file" else "install") } }
            finally { synchronized(gate) { running = false; againLocked(c) } }
        }.start()
    }
    /** ติดตั้งไฟล์เดิมซ้ำ หลัง Android ปิดรอบก่อนไปเองโดยผู้ใช้ยังไม่ทันเห็นหน้ายืนยัน */
    private fun againLocked(c: Context) {
        if (running || !front() || !pending(c) || phase(c) != "retry" || resumeNo <= retryAfter) return
        prefs(c).edit().putString(MP, "install").commit(); startLocked(c)
    }

    /** เฝ้าดูเน็ตระหว่างโหลด: บอกว่าโหลดไม่ได้เฉพาะตอนผู้ใช้ดูอยู่และเน็ตหายจริง เน็ตกลับมาก็เดินต่อเอง */
    private fun watchLocked(c: Context) {
        if (watching) return
        watching = true
        ui.post(object : Runnable { override fun run() {
            synchronized(gate) {
                if (!wantsLoad(c)) { watching = false; offlineAt = -1L; return }
                val n = now()
                val lost = if (online(c)) { offlineAt = -1L; n - maxOf(gainAt, frontAt) >= STUCK } else { if (offlineAt < 0) offlineAt = n; n - maxOf(offlineAt, frontAt) >= NO_NET }
                if (lost && front()) { if (state != S.FAILED) to(S.FAILED, "net") } else if (state != S.LOADING) to(S.LOADING)
            }
            ui.postDelayed(this, 500)
        } })
    }

    private class BadFile(m: String, e: Throwable? = null) : Exception(m, e)
    private fun noSpace(e: Throwable) = generateSequence(e) { it.cause }.any { it is android.system.ErrnoException && it.errno == android.system.OsConstants.ENOSPC }
    private class Gone(status: Int) : IOException("HTTP $status")

    private fun progress(c: Context, v: String, t: Long, got: Long, total: Long) {
        gainAt = now(); val lo = prefs(c).getInt(LO, 0); val n = (lo + (100 - lo) * got / total).toInt().coerceIn(0, 100); if (n <= pct) return
        synchronized(gate) { if (!currentLocked(c, v, t)) return; pct = n; prefs(c).edit().putInt(PC, n).apply(); changed() }
    }
    private fun resetPart(c: Context, f: File) {
        if (f.exists() && !f.delete()) throw BadFile("delete")
        prefs(c).edit().remove(ME).remove(ML).remove(MN).putInt(LO, pct.coerceAtMost(95)).commit()
    }
    /** ไฟล์รุ่นที่จำไว้ถูกแทนด้วยรุ่นใหม่กว่าแล้ว: เปลี่ยนไปโหลดรุ่นล่าสุดต่อเองเลย คืนเลขรุ่นใหม่ หรือ null ถ้าไม่มี */
    private fun moveOn(c: Context, v: String, t: Long, f: File): String? {
        val n = version(c) ?: return null; if (n == v || !MainActivity.isNewer(n, v) || !MainActivity.isNewer(n, ver(c))) return null
        synchronized(gate) { if (!currentLocked(c, v, t)) return null
            resetPart(c, f); prefs(c).edit().putString(MV, n).putString(MU, base(c) + "FreeTurn_v$n.apk").commit(); newer = n; seen(c, n); to(S.LOADING) }
        return n
    }
    private fun complete(c: Context, f: File): Boolean { val n = prefs(c).getLong(MN, -1); return n > 0 && f.isFile && f.length() == n }

    /** โหลดต่อจากที่ค้าง true = ครบแล้ว · ต่อได้เฉพาะไฟล์เดิมจริงๆ ถ้าเซิร์ฟเวอร์ต่อไม่ได้หรือไฟล์เปลี่ยน เริ่มใหม่ทั้งไฟล์ */
    private fun resume(c: Context, v: String, t: Long, f: File): Boolean {
        val p = prefs(c); val dir = f.parentFile!!; if (!dir.isDirectory && !dir.mkdirs()) throw BadFile("mkdir")
        val etag = p.getString(ME, "") ?: ""; val same = etag.ifEmpty { p.getString(ML, "") ?: "" }; val size = p.getLong(MN, -1)
        if (f.length() > 0 && (same == "" || size <= 0 || f.length() > size)) resetPart(c, f)
        val start = f.length(); val h = connection(p.getString(MU, "") ?: "")
        if (start > 0) { h.setRequestProperty("Range", "bytes=$start-"); h.setRequestProperty("If-Range", same) }
        try {
            val r = h.responseCode
            if (r == 416 && start > 0) { resetPart(c, f); return false }
            if (r in 400..499 && r != 408 && r != 429) throw Gone(r)
            if (r != 200 && r != 206) throw IOException("HTTP $r")
            val more = r == 206; val total: Long
            if (more) {
                val m = Regex("""bytes (\d+)-(\d+)/(\d+)""").matchEntire(h.getHeaderField("Content-Range") ?: ""); val tag = h.getHeaderField("ETag")
                if (m == null || start <= 0 || m.groupValues[1] != "$start" || m.groupValues[3] != "$size" || m.groupValues[2] != "${size - 1}" || etag != "" && tag != null && tag != etag) { resetPart(c, f); return false }
                total = size
            } else {
                total = h.contentLengthLong; if (total <= 0) throw IOException("no length")
                if (start > 0) resetPart(c, f)
                val tag = h.getHeaderField("ETag") ?: ""
                p.edit().putString(ME, if (tag.startsWith("\"")) tag else "").putString(ML, h.getHeaderField("Last-Modified") ?: "").putLong(MN, total).commit()
            }
            var got = if (more) start else 0L; progress(c, v, t, got, total)
            val o = try { FileOutputStream(f, more) } catch (e: IOException) { throw BadFile("open", e) }
            o.use { h.inputStream.use { i -> val buf = ByteArray(64 * 1024)
                while (true) {
                    if (!synchronized(gate) { currentLocked(c, v, t) }) throw IOException("stopped")
                    if (!online(c)) throw IOException("offline")
                    val n = i.read(buf); if (n < 0) break
                    if (got + n > total) throw BadFile("too long")
                    try { o.write(buf, 0, n) } catch (e: IOException) { throw BadFile("write", e) }
                    got += n; progress(c, v, t, got, total)
                } } }
            if (got != total) throw IOException("short")
            return true
        } finally { h.disconnect() }
    }

    /** เป็นแอปเรา และใหม่กว่าที่ใช้อยู่จริง */
    private fun good(c: Context, f: File, v: String): Boolean {
        @Suppress("DEPRECATION") fun code(p: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()
        val a = c.packageManager.getPackageArchiveInfo(f.path, 0) ?: return false
        return a.packageName == c.packageName && a.versionName == v && code(a) > code(c.packageManager.getPackageInfo(c.packageName, 0))
    }

    private fun manual(c: Context, v0: String, t: Long) {
        var v = v0; val f = part(c); var fails = 0
        while (true) {
            if (!synchronized(gate) { currentLocked(c, v, t) && validLocked(c) }) return
            if (phase(c) == "download") {
                if (!complete(c, f)) {
                    if (!online(c)) { Thread.sleep(500); continue }
                    val had = f.length()
                    try { if (!synchronized(transfer) { resume(c, v, t, f) }) continue }
                    catch (e: Gone) { android.util.Log.w("FT_UPD", "load ${e.message}"); val next = moveOn(c, v, t, f); if (next != null) { v = next; fails = 0; continue }; prefs(c).edit().remove("asked").apply()   // ไฟล์รุ่นนั้นไม่อยู่แล้ว กลับมาครั้งหน้าถามรุ่นใหม่เลย
                        synchronized(gate) { if (currentLocked(c, v, t)) failLocked(c, "net") }; return }
                    catch (e: IOException) { android.util.Log.i("FT_UPD", "load again from ${f.length()} ${e.message}")
                        if (f.length() > had) fails = 0
                        val end = now() + (1000L shl fails.coerceAtMost(3)); fails++
                        while (now() < end && online(c)) Thread.sleep(250)
                        continue }
                }
                if (!good(c, f, v)) throw BadFile("apk")
                synchronized(gate) { if (!currentLocked(c, v, t)) return; pct = 100; prefs(c).edit().putInt(PC, 100).putString(MP, "install").commit(); to(S.INSTALLING) }
            }
            if (phase(c) != "install") return
            if (!complete(c, f) || !good(c, f, v)) throw BadFile("saved apk")
            if (commit(c, f, false, v)) return
            Thread.sleep(500)   // รอรอบที่แอปอัปเดตให้เองจบก่อน
        }
    }

    // ---- กลับเข้าแอป และหน้ายืนยันติดตั้ง ----

    /** กลับมาที่แอป: ทำงานที่ค้างต่อเอง */
    fun back(a: Context) {
        val c = a.applicationContext
        synchronized(gate) {
            if (owner !== a) return
            if (resumed !== a) { resumed = a; resumeNo++; frontAt = now() }; UpdateShow.unready(c)
            if (lateNet) { lateNet = false; to(S.FAILED, "net") }
            if (!validLocked(c)) return
            val p = prefs(c); newer = p.getString(MV, "") ?: ""; pct = p.getInt(PC, 0)
            when (phase(c)) {
                "download" -> { startLocked(c); UpdateLoad.plan(c); UpdateShow.start(c) }
                "install" -> if (!running && session < 0) {   // แอปถูกปิดไประหว่างรอติดตั้ง: ใช้ไฟล์ที่โหลดครบแล้ว ไม่โหลดใหม่
                    val old = p.getInt(MS, -1); p.edit().remove(MS).remove(SH).commit(); abandon(c, old); startLocked(c) }
                "retry" -> againLocked(c)
            }
        }
        focus(a)
    }
    /** เปิดหน้ายืนยันเฉพาะตอนแอปอยู่หน้าจอจริง (รอครู่หนึ่ง เผื่อเพิ่งกดยกเลิกมา ผลยังมาไม่ถึง) */
    fun focus(a: Context) {
        val round = synchronized(gate) { if (resumed !== a || owner !== a) return; resumeNo }
        ui.postDelayed({ synchronized(gate) { if (round == resumeNo) showLocked(a) } }, 600)
    }
    private fun showLocked(a: Context) {
        val x = a as? Activity ?: return; val q = prompt ?: return; val f = confirm ?: return
        if (resumed !== a || owner !== a || !x.hasWindowFocus() || x.isFinishing || !asking || state != S.INSTALLING || launchNo == resumeNo) return
        launchNo = resumeNo; launching = true
        try { f(Intent(q)) } catch (e: Exception) { android.util.Log.w("FT_UPD", "confirm", e); failLocked(a.applicationContext, "install") }
    }
    fun pause(a: Context) { synchronized(gate) {
        if (resumed !== a) return
        resumed = null; if (launching && asking) prefs(a).edit().putBoolean(SH, true).commit()   // หน้ายืนยันขึ้นมาบังแอปแล้ว = ผู้ใช้ได้เห็น
        launching = false
    } }

    // ---- อัปเดตให้เอง: ทำเงียบๆ ตอนไม่ได้ใช้แอป ไม่แตะสถานะที่หน้าจอใช้ ----

    val live: MutableSet<Any> = java.util.Collections.synchronizedSet(HashSet()); @Volatile private var left = 0L
    fun leave(a: Any) { if (live.remove(a)) left = System.currentTimeMillis() }
    private fun inUse() = live.isNotEmpty() || System.currentTimeMillis() - left < 60_000L
    /** จะอัปเดตให้เองอยู่แล้ว การ์ดไม่ต้องขึ้น (รอเกิน 2 วันหรือ Android ไม่ยอม ค่อยขึ้นให้กดเอง) */
    fun hold(c: Context): Boolean { val p = prefs(c); return AutoUpdate.can(c) && p.getString("autoNo", "") != newer && System.currentTimeMillis() - p.getLong("seenT", 0) < 2 * DAY }
    private fun seen(c: Context, v: String) { val p = prefs(c); if (p.getString("seenV", "") != v) p.edit().putString("seenV", v).putLong("seenT", System.currentTimeMillis()).apply() }
    private fun version(c: Context): String? = try { val h = open(base(c) + "version.json?t=" + System.currentTimeMillis())
        try { JSONObject(h.inputStream.bufferedReader().readText()).getString("android") } finally { h.disconnect() } } catch (e: Exception) { null }
    /** โหลดเงียบๆ ทั้งไฟล์ · ผู้ใช้กดอัปเดตเองเมื่อไร หลีกทางทันที */
    private fun fetch(c: Context, v: String, f: File, active: () -> Boolean) {
        val h = open(base(c) + "FreeTurn_v$v.apk"); val total = h.contentLengthLong; var got = 0L
        try { h.inputStream.use { i -> f.outputStream().use { o -> val buf = ByteArray(64 * 1024)
            while (true) { if (pending(c) || !active()) throw IOException("stopped"); val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n); got += n } } } } finally { h.disconnect() }
        if (total > 0 && got != total) throw IOException("short")
    }
    private fun clearAutoLocked(c: Context, abandonIt: Boolean) { val p = prefs(c); val id = p.getInt(AS, -1); p.edit().remove(AS).remove(AV).remove(AT).commit(); if (abandonIt) abandon(c, id) }
    /** รอบติดตั้งเงียบยังไม่จบ (ค้างเกิน 1 นาที = เลิกรอบนั้น) */
    private fun autoActiveLocked(c: Context): Boolean {
        val p = prefs(c); val id = p.getInt(AS, -1); if (id < 0) return false
        val on = try { c.packageManager.packageInstaller.getSessionInfo(id) != null } catch (e: Exception) { false }
        if (on && (autoRunning || System.currentTimeMillis() - p.getLong(AT, 0) < 60_000L)) return true
        clearAutoLocked(c, on); return false
    }
    /** true = ยังไม่ได้ทำ ลองใหม่ทีหลัง · active = Android ยังไม่สั่งพักงานนี้ (เช่น หลุดจาก Wi-Fi) */
    fun auto(c: Context, active: () -> Boolean): Boolean {
        synchronized(gate) { if (!AutoUpdate.can(c)) return false; if (validLocked(c) || busy || running || autoRunning || autoActiveLocked(c)) return true; autoRunning = true }
        try {
            val v = version(c) ?: return true; if (!MainActivity.isNewer(v, ver(c)) || prefs(c).getString("autoNo", "") == v) return false
            seen(c, v); val dir = File(c.cacheDir, "updauto").apply { mkdirs() }; val f = File(dir, "$v.apk")
            if (!f.exists()) synchronized(transfer) {
                if (pending(c)) return true
                dir.listFiles()?.forEach { it.delete() }; val part = File(dir, "part"); fetch(c, v, part, active)
                if (!good(c, part, v) || !part.renameTo(f)) { part.delete(); android.util.Log.w("FT_UPD", "auto bad file"); return false } }
            if (!active() || inUse() || busy || pending(c) || !AutoUpdate.can(c)) { android.util.Log.i("FT_UPD", "auto waits $v"); return true }
            android.util.Log.i("FT_UPD", "auto install $v"); return !commit(c, f, true, v, active)
        } catch (e: Exception) { android.util.Log.w("FT_UPD", "auto", e); return true } finally { synchronized(gate) { autoRunning = false } }
    }

    /** false = ยังไม่ใช่จังหวะติดตั้ง */
    private fun commit(c: Context, f: File, quiet: Boolean, v: String, active: () -> Boolean = { true }): Boolean {
        val pi = c.packageManager.packageInstaller
        val id = synchronized(gate) {
            if (autoActiveLocked(c)) return false
            if (quiet) { if (pending(c) || busy || inUse()) return false } else if (!validLocked(c) || phase(c) != "install") return false
            val q = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(c.packageName)
                if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(if (!quiet && debug(c) && prefs(c).getBoolean("askInstall", false)) PackageInstaller.SessionParams.USER_ACTION_REQUIRED else PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED) }
            val n = pi.createSession(q)
            if (quiet) prefs(c).edit().putInt(AS, n).putString(AV, v).putLong(AT, System.currentTimeMillis()).commit()
            else { forgetPrompt(); session = n; prefs(c).edit().putInt(MS, n).putBoolean(SH, false).putLong("updAt", System.currentTimeMillis()).commit() }
            n
        }
        try { pi.openSession(id).use { s ->
            s.openWrite("base.apk", 0, f.length()).use { o -> f.inputStream().use { it.copyTo(o) }; s.fsync(o) }
            // คัดลอกไฟล์ใช้เวลา ระหว่างนั้นผู้ใช้อาจกลับเข้าแอปหรือปิดอัปเดตอัตโนมัติไปแล้ว: เช็กอีกครั้งก่อนสั่งติดตั้งจริง
            if (quiet && synchronized(gate) { (!active() || pending(c) || busy || inUse() || !AutoUpdate.can(c)).also { if (it) clearAutoLocked(c, true) } }) { android.util.Log.i("FT_UPD", "auto waits $v"); return false }
            val fl = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            s.commit(PendingIntent.getBroadcast(c, id, Intent(c, InstallResult::class.java), fl).intentSender)
        } } catch (e: Exception) { synchronized(gate) { if (quiet && prefs(c).getInt(AS, -1) == id) clearAutoLocked(c, true) }; throw e }
        return true
    }

    fun result(c: Context, st: Int, i: Intent) { synchronized(gate) {
        val id = i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1); val p = prefs(c); if (id < 0) return
        android.util.Log.i("FT_UPD", "result $st ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
        if (id == p.getInt(AS, -1)) {   // ทำเองเงียบๆ แล้ว Android ไม่ยอม: ไม่เด้งอะไรขึ้นมา ครั้งหน้าที่เปิดแอปค่อยขึ้นการ์ดให้กดเอง
            if (st != PackageInstaller.STATUS_SUCCESS) p.edit().putString("autoNo", p.getString(AV, "")).apply()
            clearAutoLocked(c, st == PackageInstaller.STATUS_PENDING_USER_ACTION); changed(); return }
        if (id != p.getInt(MS, -1) || !pending(c)) return   // ผลของรอบเก่าที่เลิกไปแล้ว
        newer = p.getString(MV, "") ?: ""; session = id
        when (st) {
            PackageInstaller.STATUS_SUCCESS -> {}
            PackageInstaller.STATUS_PENDING_USER_ACTION -> { @Suppress("DEPRECATION") val q = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (q == null) failLocked(c, "install") else { prompt = q; asking = true; to(S.INSTALLING); val r = resumed as? Context; if (r != null) focus(r) else UpdateShow.ready(c) } }   // อยู่แอปอื่น = เก็บไว้เปิดตอนกลับมา
            PackageInstaller.STATUS_FAILURE_ABORTED -> { val n = p.getInt(RT, 0)
                if (p.getBoolean(SH, false)) failLocked(c, "cancel") else if (n >= 2) failLocked(c, "install")
                else { p.edit().remove(MS).remove(SH).putInt(RT, n + 1).putString(MP, "retry").commit(); forgetPrompt(); to(S.INSTALLING)
                    retryAfter = if (front()) resumeNo - 1 else resumeNo; ui.postDelayed({ synchronized(gate) { againLocked(c) } }, 1000) } }
            PackageInstaller.STATUS_FAILURE_STORAGE -> failLocked(c, "space")
            else -> failLocked(c, "install")
        }
    } }
    /** เปลี่ยนรุ่นเสร็จ: ล้างงานที่จดไว้ */
    fun replaced(c: Context) { synchronized(gate) { validLocked(c); clearAutoLocked(c, false) } }
}

/** ประคองการโหลดที่ผู้ใช้กดเองให้เดินต่อตอนอยู่แอปอื่น และเริ่มต่อให้ถ้าแอปถูกปิดไป */
class UpdateLoad : JobService() {
    private val ui = Handler(Looper.getMainLooper()); private var active: JobParameters? = null
    private val watch = object : Runnable { override fun run() { val p = active ?: return
        if (Updater.working(applicationContext)) ui.postDelayed(this, 500) else { active = null; jobFinished(p, false) } } }
    override fun onStartJob(p: JobParameters): Boolean { if (!Updater.joinLoad(applicationContext)) return false; active = p; ui.removeCallbacks(watch); ui.post(watch); return true }
    override fun onStopJob(p: JobParameters): Boolean { active = null; ui.removeCallbacks(watch); return Updater.wantsLoad(applicationContext) }
    companion object {
        const val ID = 4
        fun plan(c: Context) {
            val js = c.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler; if (js.getPendingJob(ID) != null) return
            fun job() = JobInfo.Builder(ID, ComponentName(c, UpdateLoad::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            try { if (Build.VERSION.SDK_INT >= 31 && js.schedule(job().setExpedited(true).build()) == JobScheduler.RESULT_SUCCESS) return } catch (e: Exception) { android.util.Log.w("FT_UPD", "job", e) }
            try { js.schedule(job().build()) } catch (e: Exception) { android.util.Log.w("FT_UPD", "job", e) }
        }
    }
}

/** แถบ "กำลังโหลดอัปเดต" ในแจ้งเตือน: มือถือจึงรู้ว่ากำลังทำงานอยู่ ไม่พักแอปตอนผู้ใช้ไปแอปอื่น · โหลดเสร็จหายเอง */
class UpdateShow : Service() {
    private val ui = Handler(Looper.getMainLooper()); private var said = ""; private var lostAt = -1L
    private val watch = object : Runnable { override fun run() {
        val lost = Updater.waiting(applicationContext); val n = SystemClock.elapsedRealtime()
        if (!lost) lostAt = -1L else if (lostAt < 0) lostAt = n
        // ไม่มีเน็ตนาน: ปล่อยให้มือถือพัก แล้วค่อยโหลดต่อเมื่อเน็ตมา (UpdateLoad) หรือตอนเปิดแอป
        if (!Updater.working(applicationContext) || lost && n - lostAt > 180_000L) { end(); return }
        val k = key(lost); if (k != said) { said = k; nm(this@UpdateShow).notify(ID, note(lost)) }
        ui.postDelayed(this, 500)
    } }
    private fun key(lost: Boolean) = "${Updater.state}${Updater.pct}$lost"
    private fun note(lost: Boolean): Notification {
        val load = Updater.state != Updater.S.INSTALLING; val p = Updater.pct
        val t = if (!load) Awake.s(this, "กำลังติดตั้งอัปเดต", "Installing the update") else if (lost) Awake.s(this, "รอเน็ต แล้วจะโหลดอัปเดตต่อเอง", "Waiting for the internet to go on") else Awake.s(this, "กำลังโหลดอัปเดต $p%", "Downloading the update $p%")
        return base(this, t).setOngoing(true).setCategory(Notification.CATEGORY_PROGRESS).setProgress(100, p, !load).apply { if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE) }.build()
    }
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        try { val n = note(Updater.waiting(applicationContext)); if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(ID, n) }
        catch (e: Exception) { android.util.Log.w("FT_UPD", "show", e); stopSelf(); return START_NOT_STICKY }
        ui.removeCallbacks(watch); ui.post(watch); return START_NOT_STICKY
    }
    private fun end() { ui.removeCallbacks(watch); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
    override fun onDestroy() { ui.removeCallbacks(watch); super.onDestroy() }
    companion object {
        const val ID = 9; const val READY = 10; private const val CH = "update"
        private fun nm(c: Context) = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        private fun base(c: Context, t: String): Notification.Builder {
            nm(c).createNotificationChannel(NotificationChannel(CH, Awake.s(c, "อัปเดตแอป", "App update"), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
            return Notification.Builder(c, CH).setSmallIcon(R.drawable.ic_down).setColor(0xFF3B5BDB.toInt()).setContentTitle(t).setShowWhen(false).setOnlyAlertOnce(true)
                .setContentIntent(PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        }
        /** เรียกตอนแอปอยู่หน้าจอเท่านั้น Android ไม่ให้เริ่มจากข้างหลัง */
        fun start(c: Context) { try { c.startForegroundService(Intent(c, UpdateShow::class.java)) } catch (e: Exception) { android.util.Log.w("FT_UPD", "show", e) } }
        /** โหลดเสร็จตอนอยู่แอปอื่น แต่ Android ต้องให้กดยืนยัน: บอกไว้ในแจ้งเตือน */
        fun ready(c: Context) { nm(c).notify(READY, base(c, Awake.s(c, "โหลดอัปเดตเสร็จแล้ว", "The update is downloaded")).setContentText(Awake.s(c, "แตะเพื่อติดตั้ง", "Tap to install")).setAutoCancel(true).build()) }
        fun unready(c: Context) = nm(c).cancel(READY)
    }
}

/** อัปเดตเสร็จ: เปิดแอปกลับมาให้เอง ถ้า Android รุ่นนั้นยอม */
class Replaced : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        AutoUpdate.plan(c); Awake.notice(c)
        val p = c.getSharedPreferences("freeturn", Context.MODE_PRIVATE); val t = p.getLong("updAt", 0); p.edit().remove("updAt").apply()
        Updater.replaced(c)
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
    private val live = java.util.concurrent.ConcurrentHashMap<Int, java.util.concurrent.atomic.AtomicBoolean>()
    override fun onStartJob(p: JobParameters): Boolean { val on = java.util.concurrent.atomic.AtomicBoolean(true); live[p.jobId] = on
        Thread { val again = Updater.auto(applicationContext) { on.get() }; if (live.remove(p.jobId, on)) { if (again && p.jobId == DAILY) soon(applicationContext); jobFinished(p, again && p.jobId == SOON) } }.start(); return true }
    /** Android สั่งพักงานนี้ (อีกงานไม่เกี่ยว): เลิกโหลด ไม่ไปกินเน็ตมือถือ */
    override fun onStopJob(p: JobParameters): Boolean { live.remove(p.jobId)?.set(false); return true }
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
