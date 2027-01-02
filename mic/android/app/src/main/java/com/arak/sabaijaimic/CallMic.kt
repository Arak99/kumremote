// PhoneMic — v2.9: ส่งเสียงต่อระหว่างคุยโทรศัพท์ (Arak: เปิดลำโพงคุยกับคนโทรมา แล้วกดอัดเสียงในคอม)
// Android ปกติให้ไมค์กับสายโทรอย่างเดียว แอปอื่นได้ความเงียบ → ยกเว้นแอปที่เปิด "การช่วยเหลือพิเศษ" ไว้ (แบบเดียวกับแอปอัดสายทั่วไป)
// บริการนี้ไม่อ่านหน้าจอ ไม่กดอะไรแทน — แค่ต้องเปิดอยู่
package com.arak.sabaijaimic

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager

class CallMicA11y : AccessibilityService() {
    private var badgeView: android.view.View? = null
    override fun onServiceConnected() { running = true; me = this; android.util.Log.i("SBJMIC_CALL", "a11y connected") }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { setBadge(false); running = false; if (me === this) me = null; super.onDestroy() }

    /** ป้ายเล็กมุมจอ "PhoneMic → คอม" ระหว่างคุยสาย — บอกให้รู้ว่าคอมได้ยินอยู่
     *  (Android ยอมให้ใช้ไมค์ระหว่างสายเฉพาะตอนบริการช่วยเหลือพิเศษมีหน้าจอของตัวเองอยู่บนจอ — แบบเดียวกับแอปอัดสายทั่วไป) */
    fun setBadge(on: Boolean) {
        val wm = getSystemService(android.view.WindowManager::class.java) ?: return
        if (on && badgeView == null) {
            try {
                val d = resources.displayMetrics.density
                val v = android.widget.TextView(this).apply {
                    text = L.t("● PhoneMic ส่งเสียงไปยังคอมพิวเตอร์", "● PhoneMic → PC"); textSize = 13f; setTextColor(android.graphics.Color.WHITE)
                    setPadding((8 * d).toInt(), (3 * d).toInt(), (8 * d).toInt(), (3 * d).toInt())
                    background = android.graphics.drawable.GradientDrawable().apply { setColor(android.graphics.Color.argb(200, 15, 159, 110)); cornerRadius = 12 * d }
                }
                val lp = android.view.WindowManager.LayoutParams(
                    android.view.WindowManager.LayoutParams.WRAP_CONTENT, android.view.WindowManager.LayoutParams.WRAP_CONTENT,
                    android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    android.graphics.PixelFormat.TRANSLUCENT).apply { gravity = android.view.Gravity.TOP or android.view.Gravity.END; x = (8 * d).toInt(); y = (40 * d).toInt() }
                wm.addView(v, lp); badgeView = v
                android.util.Log.i("SBJMIC_CALL", "badge on")
            } catch (e: Exception) { android.util.Log.i("SBJMIC_CALL", "badge error ${e.message}") }
        } else if (!on && badgeView != null) {
            try { wm.removeView(badgeView) } catch (_: Exception) {}
            badgeView = null; android.util.Log.i("SBJMIC_CALL", "badge off")
        }
    }

    companion object {
        @Volatile var running = false
        @Volatile private var me: CallMicA11y? = null
        private val main = android.os.Handler(android.os.Looper.getMainLooper())
        /** เรียกได้จากทุกเธรด */
        fun badge(on: Boolean) { val s = me ?: return; main.post { s.setBadge(on) } }
        /** v2.10 ปิดสวิตช์ตัวเอง (แอปการเงินจะเปิดได้) — เปิดกลับต้องให้คนกดในหน้าตั้งค่า (Android บังคับ) */
        fun off() { val s = me ?: return; main.post { try { s.setBadge(false); s.disableSelf() } catch (_: Exception) {} } }
    }
}

object CallMic {
    /** สวิตช์ในการช่วยเหลือพิเศษเปิดอยู่ไหม */
    fun on(ctx: Context): Boolean = CallMicA11y.running || try {
        val am = ctx.getSystemService(AccessibilityManager::class.java)
        am.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo?.serviceInfo?.packageName == ctx.packageName }
    } catch (_: Exception) { false }
    /** v2.10: สวิตช์ในการช่วยเหลือพิเศษคือตัวเปิด/ปิดตัวเดียว (ไม่มีค่าในแอปแยกให้สับสน) */
    fun active(ctx: Context) = on(ctx)
    fun turnOff(ctx: Context) { CallMicA11y.off(); Store(ctx).inCall = false }
    /** พาไปหน้าสวิตช์ของ PhoneMic ตรงๆ (ไม่ได้ก็ไปหน้ารวม) */
    fun settingsIntent(ctx: Context): android.content.Intent {
        val cn = android.content.ComponentName(ctx, CallMicA11y::class.java).flattenToString()
        val direct = android.content.Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS").putExtra(android.content.Intent.EXTRA_COMPONENT_NAME, cn)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (direct.resolveActivity(ctx.packageManager) != null) direct
               else android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

/** v2.10 ปุ่มในแผงด่วน "PhoneMic คุยสาย": แตะปิด = ปิดทันที (แอปการเงินเปิดได้) · แตะเปิด = พาไปหน้าสวิตช์ (กด 2 ครั้ง) */
class CallTile : android.service.quicksettings.TileService() {
    override fun onTileAdded() { super.onTileAdded(); Store(this).tileAdded = true }
    override fun onTileRemoved() { Store(this).tileAdded = false; super.onTileRemoved() }
    private val h = android.os.Handler(android.os.Looper.getMainLooper())
    override fun onStartListening() { update() }
    override fun onClick() {
        if (CallMic.on(this)) { CallMic.turnOff(this); h.postDelayed({ update() }, 600); h.postDelayed({ update() }, 1500) }
        else {
            Store(this).inCall = true
            val i = CallMic.settingsIntent(this)
            try {
                if (android.os.Build.VERSION.SDK_INT >= 34)
                    startActivityAndCollapse(android.app.PendingIntent.getActivity(this, 9, i, android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT))
                else @Suppress("DEPRECATION") startActivityAndCollapse(i)
            } catch (_: Exception) {}
        }
    }
    private fun update() {
        val t = qsTile ?: return
        L.load(this)
        val on = CallMic.on(this)
        t.state = if (on) android.service.quicksettings.Tile.STATE_ACTIVE else android.service.quicksettings.Tile.STATE_INACTIVE
        t.label = L.t("PhoneMic ระหว่างสาย", "PhoneMic calls")
        if (android.os.Build.VERSION.SDK_INT >= 29) t.subtitle = if (on) L.t("เปิดอยู่ แตะเพื่อปิด", "On. Tap to turn off") else L.t("ปิด", "Off")
        t.updateTile()
    }
}
