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
    /** ขอสิทธิ์แจ้งเตือนไปแล้วหรือยัง (ถามครั้งเดียว) */
    var askedNotif: Boolean get() = sp.getBoolean("askedNotif", false); set(v) = sp.edit().putBoolean("askedNotif", v).apply()
}
