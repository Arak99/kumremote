// Sabaijai — ค่าที่จำไว้ในเครื่อง
package com.arak.sabaijai

import android.content.Context

class Store(ctx: Context) {
    private val sp = ctx.getSharedPreferences("sabaijai", Context.MODE_PRIVATE)
    private fun s(k: String, d: String) = sp.getString(k, d) ?: d
    private fun put(k: String, v: String?) = sp.edit().putString(k, v).apply()

    /** ชื่อช่องของคอมร้าน (ได้จากแอปเว็บสบายใจ ปุ่ม "เชื่อมแอป Android") — ว่าง = ยังไม่เชื่อม */
    var topic: String get() = s("topic", ""); set(v) = put("topic", v)
    /** หน้าตา: auto = ตามมือถือ, light, dark */
    var theme: String get() = s("theme", "auto"); set(v) = put("theme", v)
    /** ภาษา: th / en */
    var lang: String get() = s("lang", "th"); set(v) = put("lang", v)
    /** เพลงล่าสุด (โชว์ในการ์ด "กำลังเล่น") — where = phone | pc */
    var nowTitle: String get() = s("nowTitle", ""); set(v) = put("nowTitle", v)
    var nowWhere: String get() = s("nowWhere", ""); set(v) = put("nowWhere", v)
    var nowApp: String get() = s("nowApp", ""); set(v) = put("nowApp", v)
    /** เล่นเพลงในมือถือด้วย: app = สบายใจเล่นเอง (ไม่เด้ง, v2.47) · ytm = เปิดใน YouTube Music */
    var playWith: String get() = s("playWith", "app"); set(v) = put("playWith", v)
    /** v2.49 ช่องของแอปเอง (ใช้ผู้ช่วยได้แม้ยังไม่เชื่อมคอมร้าน) — สร้างเองครั้งแรก */
    var appTopic: String get() = s("appTopic", ""); set(v) = put("appTopic", v)
    /** ช่องที่ใช้ถามผู้ช่วย: คอมร้าน (ถ้าเชื่อมแล้ว) ไม่งั้นช่องของแอปเอง */
    fun aiTopic() = topic.ifEmpty { appTopic }
    /** ส่งบันทึกการใช้ไมค์/การเล่นเพลง ให้ Claude อ่านเพื่อช่วยแก้ (ปิดได้) */
    var diag: Boolean get() = sp.getBoolean("diag", true); set(v) = sp.edit().putBoolean("diag", v).apply()

    /** v2.50 จอใช้ Claude: ส่งตัวเลขไปบอร์ด เปิด/ปิด · องค์กรใน claude.ai · ผลล่าสุด (JSON) · ปัญหาล่าสุด · เวลาลอง/ส่งล่าสุด */
    var claudeOn: Boolean get() = sp.getBoolean("claudeOn", false); set(v) = sp.edit().putBoolean("claudeOn", v).apply()
    var claudeOrg: String get() = s("claudeOrg", ""); set(v) = put("claudeOrg", v)
    var claudeLast: String get() = s("claudeLast", ""); set(v) = put("claudeLast", v)
    var claudeErr: String get() = s("claudeErr", ""); set(v) = put("claudeErr", v)
    var claudeTry: Long get() = sp.getLong("claudeTry", 0); set(v) = sp.edit().putLong("claudeTry", v).apply()
    var claudeSent: Long get() = sp.getLong("claudeSent", 0); set(v) = sp.edit().putLong("claudeSent", v).apply()

    /** ขอสิทธิ์แจ้งเตือนไปแล้วหรือยัง (ถามครั้งเดียว) */
    var askedNotif: Boolean get() = sp.getBoolean("askedNotif", false); set(v) = sp.edit().putBoolean("askedNotif", v).apply()
}
