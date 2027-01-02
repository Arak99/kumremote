// Sabaijai v3.3 — ผู้ช่วยเปิดแอปอื่นในมือถือให้ได้: "เปิด Google Maps" "นำทางไปเซ็นทรัล" "เปิดไลน์"
// Android ไม่ให้แอปที่ไม่ได้อยู่บนจอเปิดแอปอื่นเอง → อยู่ในสบายใจ = เปิดได้เลย · อยู่ข้างนอก = ต้องอนุญาต "แสดงทับแอปอื่น" ครั้งเดียว ไม่งั้นขึ้นแจ้งเตือนให้แตะ
package com.arak.sabaijai

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import org.json.JSONObject

object Apps {
    const val MAPS = "com.google.android.apps.maps"
    private const val NID = 23; private const val CH = "openapp"
    /** ชุดทดสอบอ่าน: เปิดอะไรไปล่าสุด */
    @Volatile var last = ""
    fun overlayOk(ctx: Context) = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(ctx)
    fun overlaySettings(ctx: Context) = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    // คำที่คนไทยเรียก → ชื่อ/แพ็กเกจที่ใช้หา (ตัวพิมพ์เล็ก ไม่มีช่องว่าง)
    private val alias = listOf(
        listOf("googlemaps", "googlemap", "maps", "map", "แผนที่", "กูเกิลแมพ", "กูเกิ้ลแมพ", "กูเกิลแมป", "กูเกิ้ลแมป") to MAPS,
        listOf("line", "ไลน์") to "jp.naver.line.android",
        listOf("facebook", "เฟซบุ๊ก", "เฟสบุ๊ค", "เฟซ", "เฟส") to "com.facebook.katana",
        listOf("messenger", "แมสเซนเจอร์", "เมสเซนเจอร์") to "com.facebook.orca",
        listOf("instagram", "ig", "ไอจี", "อินสตาแกรม") to "com.instagram.android",
        listOf("tiktok", "ติ๊กต๊อก", "ติ๊กต่อก") to "com.ss.android.ugc.trill",
        listOf("youtube", "ยูทูบ", "ยูทูป") to "com.google.android.youtube",
        listOf("youtubemusic", "ytmusic", "ยูทูบมิวสิก") to "com.google.android.apps.youtube.music",
        listOf("shopee", "ช้อปปี้") to "com.shopee.th",
        listOf("lazada", "ลาซาด้า") to "com.lazada.android",
        listOf("chrome", "โครม") to "com.android.chrome",
        listOf("gmail", "จีเมล") to "com.google.android.gm",
        listOf("claude", "คลอด") to "com.anthropic.claude")
    fun norm(s: String) = s.lowercase().replace(Regex("[\\s\\-_.·]+"), "").removePrefix("แอป").removePrefix("app")
    /** ให้คะแนนชื่อแอปกับคำที่ขอ: 0 = ไม่ใช่ */
    fun score(want: String, label: String): Int { val w = norm(want); val l = norm(label); return when {
        w.isEmpty() || l.isEmpty() -> 0
        w == l -> 100
        w.length >= 3 && l.startsWith(w) -> 80 - minOf(20, l.length - w.length)
        l.length >= 3 && w.startsWith(l) -> 55
        w.length >= 4 && l.contains(w) -> 50
        else -> 0
    } }
    private fun find(ctx: Context, names: List<String>): Pair<String, Intent>? {
        val pm = ctx.packageManager
        fun of(pkg: String): Pair<String, Intent>? { val i = pm.getLaunchIntentForPackage(pkg) ?: return null
            return (try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }) to i }
        for (n in names) alias.firstOrNull { norm(n) in it.first }?.let { a -> of(a.second)?.let { return it } }
        val all = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val best = all.map { r -> val lb = r.loadLabel(pm).toString(); Triple(names.maxOf { score(it, lb) }, lb, r.activityInfo) }.filter { it.first > 0 && it.third.packageName != ctx.packageName }.maxByOrNull { it.first } ?: return null
        return best.second to Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(best.third.packageName, best.third.name)
    }

    /** เปิดแอปตามชื่อ (ให้มาได้ทั้งชื่ออังกฤษและชื่อที่เขาพูด) */
    fun open(ctx: Context, names: List<String>): JSONObject {
        val n = names.filter { it.isNotBlank() }; if (n.isEmpty()) return no("no app name given")
        val f = find(ctx, n) ?: return no("no app called \"${n.first()}\" is installed on this phone")
        return launch(ctx, f.first, f.second)
    }
    /** แผนที่: dest ว่าง = เปิดเฉยๆ · navigate = นำทางเลย · search = ค้นหา/แสดงที่ (เช่น ปั๊มน้ำมันใกล้ฉัน) */
    fun maps(ctx: Context, dest: String, how: String, by: String): JSONObject {
        val q = Uri.encode(dest.trim()); val pm = ctx.packageManager
        val has = pm.getLaunchIntentForPackage(MAPS) != null
        val i = when {
            dest.isBlank() -> if (has) pm.getLaunchIntentForPackage(MAPS)!! else Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps"))
            how == "search" -> if (has) Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q")).setPackage(MAPS) else Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=$q"))
            has -> Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$q&mode=" + when (by) { "walk" -> "w"; "motorcycle" -> "l"; else -> "d" })).setPackage(MAPS)
            else -> Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$q"))
        }
        return launch(ctx, "Google Maps", i)
    }

    private fun no(why: String) = JSONObject().put("ok", false).put("error", why)
    private fun launch(ctx: Context, label: String, i: Intent): JSONObject {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val a = MainActivity.current?.takeIf { it.onScreen }
        if (a == null && !overlayOk(ctx)) return if (notify(ctx, label, i)) no("The phone doesn't let Sabaijai open another app while he is outside Sabaijai. A notification \"เปิด $label\" is showing: tell him to tap it once.").put("needs_tap", true)
                .put("fix_forever", "He can allow it for good in Sabaijai: ตั้งค่า › ผู้ช่วยเสียง › เปิดแอปอื่นให้ได้ทุกที่")
            else no("The phone blocked it and notifications are off. He should open Sabaijai first and ask again.")
        return try {
            (a ?: ctx).startActivity(i); last = "$label ${i.`package` ?: i.component?.packageName ?: ""} ${i.data ?: ""}"; Diag.log(ctx, "open app: $label · from=${if (a != null) "screen" else "background"}")
            JSONObject().put("ok", true).put("opened", label).also { if ((ctx.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked) it.put("note", "The phone is locked: tell him to unlock it to see $label.") }
        } catch (e: Exception) { Diag.log(ctx, "open app FAIL $label: $e"); no("$label could not be opened") }
    }
    private fun notify(ctx: Context, label: String, i: Intent): Boolean = try {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CH, L.t("เปิดแอปที่สั่ง", "Open the app you asked for"), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); setShowBadge(false) })
        val fl = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        @Suppress("DEPRECATION") val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, CH) else Notification.Builder(ctx).setPriority(Notification.PRIORITY_HIGH)
        b.setSmallIcon(R.drawable.ic_stat).setContentTitle(L.t("เปิด $label", "Open $label")).setContentText(L.t("แตะตรงนี้เพื่อเปิด", "Tap here to open")).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(ctx, 35, i, fl))
            .addAction(Notification.Action.Builder(null, L.t("ให้เปิดเองครั้งหน้า", "Open by itself next time"), PendingIntent.getActivity(ctx, 36, overlaySettings(ctx), fl)).build())
        nm.notify(NID, b.build()); Diag.log(ctx, "open app: notification for $label"); Build.VERSION.SDK_INT < 24 || nm.areNotificationsEnabled()
    } catch (e: Exception) { false }
}
