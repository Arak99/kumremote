// Sabaijai v2.58 — ระหว่างไมค์ฟัง/คุยกับผู้ช่วย: หยุดเพลงในมือถือ (ไม่หรี่) แล้วเล่นต่อเองเมื่อจบ
//   • บน Samsung จริง (v2.57): เพลงที่หรี่ไว้ยังรั่วเข้าไมค์ ผู้ช่วยถอดเนื้อเพลงเป็นคำพูด → ตัดที่ต้นเหตุ: หยุดเพลงทุกครั้ง
//   • เพลงของสบายใจเอง: หยุดตรงๆ · แอปเพลงอื่น (YouTube Music ฯลฯ): ขอเสียงแบบ "ห้ามใครเล่น" → แอปเพลงหยุดชั่วคราวเอง แล้วเล่นต่อเองตอนจบ
//   • ผู้ใช้สั่งเพลงระหว่างคุย (หยุด/ต่อไป/เปิดเพลงใหม่) = ทำตามที่สั่ง ไม่ไปแตะเพลงตอนจบเอง
// และ Route: เสียงผู้ช่วยต้องออกลำโพง/บลูทูธเสมอ (ไม่ใช่ลำโพงหูแบบโทรศัพท์)
package com.arak.sabaijai

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent

@Suppress("DEPRECATION")
object Quiet {
    private val h = Handler(Looper.getMainLooper())
    @Volatile var holding = false; private set
    private var focus: AudioFocusRequest? = null
    /** หยุดเพลงของสบายใจไว้ → เล่นต่อตอนจบ */
    @Volatile private var resumeOwn = false
    /** ปุ่มเพลงที่ผู้ใช้สั่งระหว่างคุย (ทำตอนจบ ไม่ให้เพลงดังเข้าไมค์) */
    private val later = ArrayList<Int>()
    private var pendOwn = false; private var pendKeys: List<Int> = emptyList(); private var relSeq = 0
    /** สิ่งที่ทำล่าสุด (ส่งบันทึก/ชุดทดสอบอ่าน) */
    @Volatile var last = ""
    private fun am(ctx: Context) = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /** มีเสียงเพลง/สื่อดังอยู่ตอนนี้ไหม (ไว้ส่งบันทึก) */
    fun musicOn(ctx: Context) = am(ctx).isMusicActive

    /** เริ่มฟัง/คุย → หยุดเพลงทุกแบบ (เพลงของสบายใจ: หยุดตรงๆ · แอปเพลงอื่น: ขอเสียงแบบ "ห้ามใครเล่น" แอปเพลงจะหยุดชั่วคราวเอง) */
    fun hold(ctx: Context, tag: String) {
        if (holding) return
        holding = true; resumeOwn = pendOwn; later.clear(); later.addAll(pendKeys); pendOwn = false; pendKeys = emptyList()   // เพิ่งคืนเสียงแต่เพลงยังไม่ทันเล่นต่อ (สลับไปทางสำรอง) → จำไว้เล่นตอนจบจริง
        val a = am(ctx)
        val before = musicOn(ctx)
        val p = PlayerService.player
        if (p != null && p.isPlaying) { p.pause(); resumeOwn = true }
        var res = -1
        if (Build.VERSION.SDK_INT >= 26) {
            val r = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setOnAudioFocusChangeListener { }.build()
            focus = r; res = a.requestAudioFocus(r)
        } else res = a.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        last = "hold[$tag] musicBefore=$before own=$resumeOwn focus=$res"
        Diag.log(ctx, "quiet: $last")
    }

    /** จบการฟัง/คุย → คืนเสียง (แอปเพลงอื่นเล่นต่อเอง) + เล่นเพลงของสบายใจต่อ (ถ้าเราเป็นคนหยุด) + ทำปุ่มเพลงที่สั่งไว้ */
    fun release(ctx: Context) {
        if (!holding) return
        holding = false
        val a = am(ctx)
        if (Build.VERSION.SDK_INT >= 26) focus?.let { a.abandonAudioFocusRequest(it) } else a.abandonAudioFocus(null)
        focus = null
        val own = resumeOwn; val keys = later.toList(); later.clear(); resumeOwn = false
        // รอเสียงผู้ช่วยหยุดสนิทก่อน
        pendOwn = own; pendKeys = keys; val my = ++relSeq
        h.postDelayed({
            if (holding || my != relSeq) return@postDelayed
            pendOwn = false; pendKeys = emptyList()
            if (own) PlayerService.player?.play()
            for (k in keys) Player.key(ctx, k)
        }, 350)
        last = "release own=$own later=${keys.size}"
        Diag.log(ctx, "quiet: $last")
    }

    // ---------- ผู้ใช้สั่งเพลงระหว่างคุย ----------
    /** "หยุดเพลง" → ไม่ต้องเล่นต่อตอนจบ */
    fun userPaused() { resumeOwn = false; pendOwn = false; later.clear() }
    /** "เล่นต่อ/ต่อไป/ก่อนหน้า" กับเพลงของสบายใจ: กำลังคุย = เล่นตอนจบ · ไม่ได้คุย = เล่นเลย */
    fun playOwn() { if (holding) resumeOwn = true else PlayerService.player?.play() }
    /** ปุ่มเพลงของแอปอื่น: "หยุด" กดเลย (แอปเพลงจะไม่เล่นต่อเองตอนจบ) · อื่นๆ กำลังคุย = กดตอนจบ (ไม่ให้เพลงดังเข้าไมค์) */
    fun key(ctx: Context, code: Int) {
        if (code == KeyEvent.KEYCODE_MEDIA_PAUSE) { userPaused(); Player.key(ctx, code); return }
        if (!holding) { Player.key(ctx, code); return }
        later.add(code)
    }
    /** เพลงใหม่ของสบายใจเริ่มเล่นระหว่างคุย → พักไว้ก่อน เล่นทันทีที่คุยจบ */
    fun parkNewSong() { if (!holding) return; PlayerService.player?.pause(); resumeOwn = true; later.clear() }
}

/** เสียงผู้ช่วยต้องออกลำโพง/บลูทูธ/หูฟังเสมอ — ไม่ใช่ลำโพงหูแบบตอนโทร */
@Suppress("DEPRECATION")
object Route {
    private var commSet = false; private var spkSet = false
    private fun am(ctx: Context) = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    fun name(d: AudioDeviceInfo?): String = when (d?.type) {
        null -> "none"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "speaker"; AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "EARPIECE"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "bt-a2dp"; AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "bt-sco"
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "wired"; AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> "usb"
        else -> "type${d.type}"
    }
    private fun modeName(m: Int) = when (m) { AudioManager.MODE_NORMAL -> "normal"; AudioManager.MODE_IN_CALL -> "IN_CALL"; AudioManager.MODE_IN_COMMUNICATION -> "IN_COMM"; AudioManager.MODE_RINGTONE -> "ring"; else -> "m$m" }
    /** ที่ที่ควรออก: หูฟัง/บลูทูธ (ถ้ามี) ไม่งั้นลำโพงมือถือ */
    private fun best(ctx: Context): AudioDeviceInfo? {
        val outs = am(ctx).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val pri = listOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 26 /* BLE_HEADSET */, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        for (t in pri) outs.firstOrNull { it.type == t }?.let { return it }
        return null
    }
    /** ตรวจ + แก้ทางเสียงของผู้ช่วย → ข้อความบอกผล (ส่งบันทึก) · problem = เสียงอาจไม่ออก (บอกผู้ใช้) */
    fun fix(ctx: Context, t: AudioTrack): Pair<String, String?> {
        val a = am(ctx)
        val dev = try { t.routedDevice } catch (_: Exception) { null }
        val mode = a.mode
        val vol = a.getStreamVolume(AudioManager.STREAM_MUSIC); val max = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        var did = ""
        val ear = dev?.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
        if (ear || mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_IN_CALL) {
            val b = best(ctx)
            if (b != null) { try { t.setPreferredDevice(b); did += " prefer=${name(b)}" } catch (_: Exception) {} }
            if (Build.VERSION.SDK_INT >= 31) {
                val cd = try { a.communicationDevice } catch (_: Exception) { null }
                if (cd?.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) {
                    val c = a.availableCommunicationDevices.firstOrNull { it.type != AudioDeviceInfo.TYPE_BUILTIN_EARPIECE && it.type == b?.type } ?: a.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    if (c != null && a.setCommunicationDevice(c)) { commSet = true; did += " comm=${name(c)}" }
                }
            } else if (b?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER && !a.isSpeakerphoneOn) { a.isSpeakerphoneOn = true; spkSet = true; did += " speakerphone" }
        }
        val after = try { t.routedDevice } catch (_: Exception) { null }
        val info = "route out=${name(dev)}→${name(after)} mode=${modeName(mode)} vol=$vol/$max$did"
        val problem = when {
            vol == 0 -> L.t("เสียงสื่อของมือถือปิดอยู่ (ระดับ 0) — กดปุ่มเพิ่มเสียงข้างเครื่อง", "The phone's media volume is 0 — press volume up")
            after?.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> L.t("มือถือส่งเสียงผู้ช่วยไปลำโพงหู (แบบตอนโทร) — ยกมือถือแนบหูจะได้ยิน", "The phone sent the voice to the earpiece — hold it to your ear")
            else -> null
        }
        return info to problem
    }
    /** คุยจบ → คืนค่าเดิม */
    fun restore(ctx: Context) {
        val a = am(ctx)
        if (commSet && Build.VERSION.SDK_INT >= 31) { try { a.clearCommunicationDevice() } catch (_: Exception) {} }
        if (spkSet) a.isSpeakerphoneOn = false
        commSet = false; spkSet = false
    }
}
