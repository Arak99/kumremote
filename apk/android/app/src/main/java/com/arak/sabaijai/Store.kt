// Sabaijai — ค่าที่จำไว้ในเครื่อง
package com.arak.sabaijai

import android.content.Context

class Store(ctx: Context) {
    private val c = ctx.applicationContext ?: ctx
    private val sp = ctx.getSharedPreferences("sabaijai", Context.MODE_PRIVATE)
    private fun s(k: String, d: String) = sp.getString(k, d) ?: d
    private fun put(k: String, v: String?) = sp.edit().putString(k, v).apply()

    /** ชื่อช่องของคอมร้าน (v2.53 วางลิงก์ปลุกคอมในแอป หรือจากแอปเว็บ ปุ่ม "เชื่อมแอป Android") — ว่าง = ยังไม่เชื่อม */
    var topic: String get() = s("topic", ""); set(v) = put("topic", v)
    /** v2.54 แท็บที่เปิดอยู่: home | pc | board | set */
    var tab: String get() = s("tab", "home"); set(v) = put("tab", v)
    /** v2.58 หน้าตา: auto = ตามมือถือ · light = สว่าง · dark = มืด */
    var theme: String get() = s("theme", "auto"); set(v) = put("theme", v)
    /** v3.8 สีของแอป: 0–5 = วงสีสำเร็จรูป (Tone.PRESETS · 0 ทอง = ค่าเริ่มต้น) · 6 = เลือกเองจากวงล้อ · ownHue = เฉดที่เลือกเอง (-1 ยังไม่เคย) */
    var color: Int get() = sp.getInt("color", 0); set(v) = sp.edit().putInt("color", v).apply()
    var ownHue: Int get() = sp.getInt("ownHue", -1); set(v) = sp.edit().putInt("ownHue", v).apply()
    /** v3.11 สีที่เลือกเอง: ความสด 0–100 · ความสว่าง 0–100 (−1 = เลือกแค่เฉดแบบ v3.8 → สีเดิมไม่เปลี่ยน) */
    var ownSat: Int get() = sp.getInt("ownSat", -1); set(v) = sp.edit().putInt("ownSat", v).apply()
    var ownLum: Int get() = sp.getInt("ownLum", -1); set(v) = sp.edit().putInt("ownLum", v).apply()
    /** v3.11 ภาพพักจอที่เปิดไว้ (บิต 1 เมือง · 2 นาฬิกา · 4 อวกาศ · 8 แผงสถานะ) */
    var showPages: Int get() = sp.getInt("showPages", 15); set(v) = sp.edit().putInt("showPages", v).apply()
    /** v3.8 ความไวทัชแพด 1–6 */
    var padSens: Float get() = sp.getFloat("padSens", 2.5f); set(v) = sp.edit().putFloat("padSens", v).apply()
    /** ภาษา: th / en */
    var lang: String get() = s("lang", "th"); set(v) = put("lang", v)
    /** v2.55 เวอร์ชันที่เปิดครั้งล่าสุด (เปิดครั้งแรกหลังอัปเดต = บอกว่าอัปเดตเป็นเวอร์ชันไหนแล้ว) */
    var lastVer: String get() = s("lastVer", ""); set(v) = put("lastVer", v)
    /** เพลงล่าสุด (โชว์ในการ์ด "กำลังเล่น") — where = phone | pc */
    var nowTitle: String get() = s("nowTitle", ""); set(v) = put("nowTitle", v)
    var nowWhere: String get() = s("nowWhere", ""); set(v) = put("nowWhere", v)
    var nowApp: String get() = s("nowApp", ""); set(v) = put("nowApp", v)
    /** เล่นเพลงในมือถือด้วย: app = สบายใจเล่นเอง (ไม่เด้ง, v2.47) · ytm = เปิดใน YouTube Music */
    var playWith: String get() = s("playWith", "app"); set(v) = put("playWith", v)
    /** v3.0 เลือก "เล่นเพลงที่": phone = มือถือ · pc = คอมร้าน */
    var playAt: String get() = s("playAt", "phone"); set(v) = put("playAt", v)
    /** v2.49 ช่องของแอปเอง (ใช้ผู้ช่วยได้แม้ยังไม่เชื่อมคอมร้าน) — สร้างเองครั้งแรก */
    var appTopic: String get() = s("appTopic", ""); set(v) = put("appTopic", v)
    /** ช่องที่ใช้ถามผู้ช่วย: คอมร้าน (ถ้าเชื่อมแล้ว) ไม่งั้นช่องของแอปเอง */
    fun aiTopic() = topic.ifEmpty { appTopic }
    /** ส่งบันทึกการใช้ไมค์/การเล่นเพลง ให้ Claude อ่านเพื่อช่วยแก้ (ปิดได้) */
    var diag: Boolean get() = sp.getBoolean("diag", true); set(v) = sp.edit().putBoolean("diag", v).apply()

    /** v2.50 จอใช้ Claude: ส่งตัวเลขไปบอร์ด เปิด/ปิด · องค์กรใน claude.ai · ผลล่าสุด (JSON) · ปัญหาล่าสุด · เวลาลอง/ส่งล่าสุด */
    var claudeOn: Boolean get() = sp.getBoolean("claudeOn", false); set(v) = sp.edit().putBoolean("claudeOn", v).apply()
    // v2.53 คอมร้าน + ตัวปลุก (ย้ายมาจากแอปเว็บ)
    var idleMin: Int get() = sp.getInt("idleMin", 5); set(v) = sp.edit().putInt("idleMin", v).apply()   // สลีป/ปิดเมื่อว่างกี่นาที
    var pcMusQ: String get() = s("pcMusQ", ""); set(v) = put("pcMusQ", v)                               // เพลงที่คอมล่าสุด
    var showOn: String get() = s("showOn", ""); set(v) = put("showOn", v)                               // โหมดโชว์บนบอร์ด on/off ("" = ยังไม่รู้)
    var showIdle: String get() = s("showIdle", "60"); set(v) = put("showIdle", v)
    var showEvery: String get() = s("showEvery", "15"); set(v) = put("showEvery", v)
    var boardChar: String get() = s("boardChar", ""); set(v) = put("boardChar", v)                      // ตัวละครบนบอร์ด
    var clTheme: Int get() = sp.getInt("clTheme", 4); set(v) = sp.edit().putInt("clTheme", v).apply()   // v2.52 สีหน้าจอใช้ Claude บนบอร์ด 1-4
    var claudeOrg: String get() = s("claudeOrg", ""); set(v) = put("claudeOrg", v)
    var claudeLast: String get() = s("claudeLast", ""); set(v) = put("claudeLast", v)
    /** v2.56 เคยอ่านตัวเลขสำเร็จด้วยคุกกี้ชุดนี้ (claude.ai อาจไม่ใช้ชื่อคุกกี้ sessionKey แล้ว) */
    var claudeOk: Boolean get() = sp.getBoolean("claudeOk", false); set(v) = sp.edit().putBoolean("claudeOk", v).apply()
    var claudeErr: String get() = s("claudeErr", ""); set(v) = put("claudeErr", v)
    /** v3.9 ไฟล์อัปเดตที่โหลดครบแล้วรอติดตั้ง: "รุ่น|ขนาดไฟล์" (แอปโดนปิดไปก็ไม่ต้องโหลดใหม่) */
    var updReady: String get() = sp.getString("updReady", "") ?: ""; set(v) = sp.edit().putString("updReady", v).apply()
    var claudeTry: Long get() = sp.getLong("claudeTry", 0); set(v) = sp.edit().putLong("claudeTry", v).apply()
    var claudeSent: Long get() = sp.getLong("claudeSent", 0); set(v) = sp.edit().putLong("claudeSent", v).apply()
    // ---------- v2.49 ผู้ช่วยคุยสด ----------
    private fun b(k: String, d: Boolean) = sp.getBoolean(k, d)
    private fun pb(k: String, v: Boolean) = sp.edit().putBoolean(k, v).apply()
    /** เสียงผู้ช่วย: m = ผู้ชาย (ครับ) · f = ผู้หญิง (ค่ะ) */
    var voice: String get() = s("voice", "m"); set(v) = put("voice", v)
    /** แตะไมค์ = สั่งสั้นๆ (แอปอัดเสียงเอง ไม่คุยสด — ประหยัดโควตา) แทนคุยกับผู้ช่วย */
    // v2.63 เลิกให้เลือก (Arak: "ทำไมต้องมี 2 แบบ") — แตะไมค์ = คุยกับผู้ช่วยเสมอ คุยไม่ได้ค่อยสลับแบบสั้นเอง
    val simpleMic: Boolean get() = false
    /** เคยเปิดเรียก "สบายใจ" แล้ว → ไม่ต้องโชว์การ์ดชวนเปิดที่หน้าหลักอีก */
    /** v2.64 ที่ที่ถามอากาศล่าสุด (ชื่อภาษาอังกฤษ) — ถามครั้งหน้าไม่ต้องบอกซ้ำ */
    var weatherPlace: String get() = s("weatherPlace", ""); set(v) = put("weatherPlace", v)
    var wakeEver: Boolean get() = b("wakeEver", false); set(v) = pb("wakeEver", v)
    /** บริการเบื้องหลังต้องเปิดไหม (เรียกชื่อ / ปุ่มหูฟัง / ทักเมื่อขึ้นรถ อย่างใดอย่างหนึ่งเปิดอยู่) */
    val ready: Boolean get() = (wake && Wake.ready(c)) || buttons || greet
    /** ทักเองเมื่อบลูทูธรถเชื่อม */
    var greet: Boolean get() = b("greet", false); set(v) = pb("greet", v)
    /** เรียกชื่อ "สบายใจ": กุญแจ Picovoice ของ Arak + เปิด/ปิด */
    var pvKey: String get() = s("pvKey", ""); set(v) = put("pvKey", v)
    var wake: Boolean get() = b("wake", false); set(v) = pb("wake", v)
    /** คำเรียก: plain = "สบายใจ" · hey = "เฮ้ สบายใจ" (กันเด้งเองจากคำว่า "ไม่สบายใจ") · wakeBuilt = คำที่สร้างไฟล์ไว้แล้ว */
    var wakeWord: String get() = s("wakeWord", "plain"); set(v) = put("wakeWord", v)
    var wakeBuilt: String get() = s("wakeBuilt", ""); set(v) = put("wakeBuilt", v)
    /** ผลทดลองคำเรียก (ขั้น 1.5): เริ่มนับเมื่อ, ฟังมานาน (มิลลิวินาที), เรียกติด, เด้งเอง (ไม่มีใครพูดต่อ), หลบให้แอปอื่น, แบต */
    var trialFrom: Long get() = sp.getLong("trialFrom", 0); set(v) = sp.edit().putLong("trialFrom", v).apply()
    var trialListenMs: Long get() = sp.getLong("trialListenMs", 0); set(v) = sp.edit().putLong("trialListenMs", v).apply()
    var trialHits: Int get() = sp.getInt("trialHits", 0); set(v) = sp.edit().putInt("trialHits", v).apply()
    var trialFalse: Int get() = sp.getInt("trialFalse", 0); set(v) = sp.edit().putInt("trialFalse", v).apply()
    var trialYield: Int get() = sp.getInt("trialYield", 0); set(v) = sp.edit().putInt("trialYield", v).apply()
    /** แบตที่ลดระหว่างฟัง (จอดับ ไม่ชาร์จ): รวม % และรวมเวลา */
    var trialBattPct: Float get() = sp.getFloat("trialBattPct", 0f); set(v) = sp.edit().putFloat("trialBattPct", v).apply()
    var trialBattMs: Long get() = sp.getLong("trialBattMs", 0); set(v) = sp.edit().putLong("trialBattMs", v).apply()
    /** ปุ่มเล่น/หยุด 2 ครั้ง = เรียกคุย (ทางเสริม) */
    var buttons: Boolean get() = b("buttons", false); set(v) = pb("buttons", v)
    /** รุ่น Gemini Live ที่ใช้ได้ล่าสุด (ลองตัวนี้ก่อน) */
    var liveModel: String get() = s("liveModel", ""); set(v) = put("liveModel", v)
    /** เพลงที่กดข้ามเร็ว (ไม่เปิดแนวนั้นซ้ำ) — "ชื่อ - ศิลปิน" ล่าสุด 30 เพลง */
    var skips: List<String> get() = s("skips", "").split('\n').filter { it.isNotBlank() }; set(v) = put("skips", v.takeLast(30).joinToString("\n"))
    /** โทนเพลงที่ขอล่าสุด (เพลงถัดไปอยู่แนวนี้) */
    var mood: String get() = s("mood", ""); set(v) = put("mood", v)
    /** ทักตอนขึ้นรถครั้งล่าสุด (ไม่ทักถี่เกิน 30 นาที) */
    var greetAt: Long get() = sp.getLong("greetAt", 0); set(v) = sp.edit().putLong("greetAt", v).apply()

    /** ขอสิทธิ์แจ้งเตือนไปแล้วหรือยัง (ถามครั้งเดียว) */
    var askedNotif: Boolean get() = sp.getBoolean("askedNotif", false); set(v) = sp.edit().putBoolean("askedNotif", v).apply()
}
