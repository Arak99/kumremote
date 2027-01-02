// PhoneMic (ไมค์มือถือ) — เก็บรายชื่อคอมและตัวเลือกในเครื่อง
package com.arak.sabaijaimic

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

class Store(ctx: Context) {
    private val sp = ctx.getSharedPreferences("sabaijaimic", Context.MODE_PRIVATE)
    var tileAdded: Boolean
        get() = sp.getBoolean("tileAdded", false)
        set(value) { sp.edit().putBoolean("tileAdded", value).apply() }

    val phoneId: String get() {
        var id = sp.getString("phoneId", null)
        if (id == null) { id = Proto.randomHex(8); sp.edit().putString("phoneId", id).apply() }
        return id
    }
    val phoneName: String get() {
        val m = Build.MODEL ?: "Android"; val b = Build.MANUFACTURER ?: ""
        return if (m.lowercase().startsWith(b.lowercase())) m else "${b.replaceFirstChar { it.uppercase() }} $m"
    }

    var pcs: List<PcInfo>
        get() {
            val a = try { JSONArray(sp.getString("pcs", "[]")) } catch (e: Exception) { JSONArray() }
            return (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                PcInfo(o.getString("pc"), o.getString("key"), o.optString("name", "คอมพิวเตอร์"),
                    o.optString("ips", "").split(",").filter { it.isNotBlank() }, o.optInt("port", Proto.TCP_PORT))
            }
        }
        set(v) {
            val a = JSONArray()
            v.forEach { a.put(JSONObject().put("pc", it.pc).put("key", it.key).put("name", it.name).put("ips", it.ips.joinToString(",")).put("port", it.port)) }
            sp.edit().putString("pcs", a.toString()).apply()
        }

    fun upsert(p: PcInfo) {
        val l = pcs.toMutableList(); val i = l.indexOfFirst { it.pc == p.pc }
        if (i >= 0) l[i] = p else l.add(p)
        pcs = l; selected = p.pc
    }
    fun remove(pc: String) { pcs = pcs.filter { it.pc != pc }; if (selected == pc) selected = pcs.firstOrNull()?.pc }
    fun updateNet(pc: String, name: String?, ips: List<String>?) {
        val l = pcs.toMutableList(); val i = l.indexOfFirst { it.pc == pc }; if (i < 0) return
        if (!name.isNullOrBlank()) l[i].name = name; if (ips != null && ips.isNotEmpty()) l[i].ips = ips
        pcs = l
    }

    var selected: String?
        get() = sp.getString("selected", null) ?: pcs.firstOrNull()?.pc
        set(v) { sp.edit().putString("selected", v).apply() }
    fun selectedPc(): PcInfo? { val s = selected; return pcs.firstOrNull { it.pc == s } ?: pcs.firstOrNull() }

    var cleanVoice: Boolean
        get() = sp.getBoolean("clean", true)
        set(v) { sp.edit().putBoolean("clean", v).apply() }
    /** หน้าตา: "auto" = ตามมือถือ, "light", "dark" (v2.0) */
    var theme: String
        get() = sp.getString("theme", "auto") ?: "auto"
        set(v) { sp.edit().putString("theme", v).apply() }
    /** ภาษา: "th" หรือ "en" (v2.0) */
    var lang: String
        get() = sp.getString("lang", "th") ?: "th"
        set(v) { sp.edit().putString("lang", v).apply() }
    var gainPct: Int
        get() = sp.getInt("gain", 100)
        set(v) { sp.edit().putInt("gain", v).apply() }
    /** v2.8 อัปเดตตัวเอง: กำลังติดตั้งรุ่นไหน / อัปเดตเสร็จแล้วเปิดไมค์ต่อไหม / ขอสิทธิ์รุ่นไหนไปแล้ว (เขียนทันที เพราะแอปจะถูกปิดตอนติดตั้ง) */
    var updatingTo: String?
        get() = sp.getString("updTo", null)
        set(v) { sp.edit().putString("updTo", v).commit() }
    var updAt: Long
        get() = sp.getLong("updAt", 0L)
        set(v) { sp.edit().putLong("updAt", v).commit() }
    var resumeMic: Boolean
        get() = sp.getBoolean("resumeMic", false)
        set(v) { sp.edit().putBoolean("resumeMic", v).commit() }
    var askedPermFor: String?
        get() = sp.getString("askedPerm", null)
        set(v) { sp.edit().putString("askedPerm", v).apply() }
    /** v2.9: ส่งเสียงต่อตอนคุยโทรศัพท์ (ต้องเปิดสวิตช์ในการช่วยเหลือพิเศษด้วย) */
    var inCall: Boolean
        get() = sp.getBoolean("inCall", false)
        set(v) { sp.edit().putBoolean("inCall", v).apply() }
    /** v2.9 ผลจริงล่าสุด: 1 = ระหว่างสายใช้ไมค์ได้, -1 = Android ตัดเสียง, 0 = ยังไม่เคยลอง */
    var callWorks: Int
        get() = sp.getInt("callWorks", 0)
        set(v) { sp.edit().putInt("callWorks", v).apply() }
}
