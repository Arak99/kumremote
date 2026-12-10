// PhoneMic (ไมค์มือถือ) — ข้อตกลงการคุยกับคอม (ต้องตรงกับ mic/pc/src/Proto.cs)
package com.arak.sabaijaimic

import java.io.DataInputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object Proto {
    const val VERSION = "2.12"
    /** ความดังสำหรับแถบเสียง 0..1 แบบเดซิเบล (-54 dB = 0, -6 dB = 1) — เสียงพูดเห็นชัด เงียบ/เสียงรบกวนเบาๆ เกือบศูนย์ */
    fun loud(peak: Int): Float {
        if (peak <= 0) return 0f
        val db = 20.0 * Math.log10(peak / 32768.0)
        return ((db + 54.0) / 48.0).coerceIn(0.0, 1.0).toFloat()
    }
    const val DISCOVERY_PORT = 47820
    const val TCP_PORT = 47821
    const val DISCOVERY_ASK = "SBJMIC1?"
    const val RELAY_BASE = "wss://sabaijai.arak-tattoo.workers.dev/mic/"
    const val CODE_BASE = "https://sabaijai.arak-tattoo.workers.dev/mic/code/"
    const val AUDIO_PCM48: Byte = 1
    const val AUDIO_ADPCM24: Byte = 2

    fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    fun randomHex(n: Int): String { val b = ByteArray(n); SecureRandom().nextBytes(b); return hex(b) }
    fun room(key: String): String = hex(MessageDigest.getInstance("SHA-256").digest("sbjmic-room:$key".toByteArray())).substring(0, 32)
    fun mac(key: String, nonce: String): String {
        val m = Mac.getInstance("HmacSHA256"); m.init(SecretKeySpec(key.toByteArray(), "HmacSHA256"))
        return hex(m.doFinal(nonce.toByteArray()))
    }

    fun writeFrame(o: OutputStream, kind: Int, data: ByteArray) {
        val all = ByteArray(3 + data.size)
        all[0] = kind.toByte(); all[1] = (data.size and 0xff).toByte(); all[2] = (data.size shr 8).toByte()
        System.arraycopy(data, 0, all, 3, data.size)
        o.write(all); o.flush()
    }
    /** คืน Pair(ชนิด, ข้อมูล) */
    fun readFrame(i: DataInputStream): Pair<Int, ByteArray> {
        val k = i.readUnsignedByte(); val lo = i.readUnsignedByte(); val hi = i.readUnsignedByte()
        val d = ByteArray(lo or (hi shl 8)); i.readFully(d); return Pair(k, d)
    }

    // ---- IMA ADPCM ----
    private val indexTable = intArrayOf(-1, -1, -1, -1, 2, 4, 6, 8, -1, -1, -1, -1, 2, 4, 6, 8)
    private val stepTable = intArrayOf(
        7,8,9,10,11,12,13,14,16,17,19,21,23,25,28,31,34,37,41,45,50,55,60,66,73,80,88,97,107,118,130,143,157,173,190,209,230,253,279,307,
        337,371,408,449,494,544,598,658,724,796,876,963,1060,1166,1282,1411,1552,1707,1878,2066,2272,2499,2749,3024,3327,3660,4026,
        4428,4871,5358,5894,6484,7132,7845,8630,9493,10442,11487,12635,13899,15289,16818,18500,20350,22385,24623,27086,29794,32767)

    class AdpcmState { var pred = 0; var index = 0 }

    fun adpcmEncode(pcm: ShortArray, n: Int, st: AdpcmState): ByteArray {
        val o = ByteArray(4 + (n + 1) / 2)
        o[0] = (st.pred and 0xff).toByte(); o[1] = ((st.pred shr 8) and 0xff).toByte(); o[2] = st.index.toByte(); o[3] = 0
        for (i in 0 until n) {
            val step = stepTable[st.index]; var diff = pcm[i] - st.pred; var code = 0
            if (diff < 0) { code = 8; diff = -diff }
            var delta = step shr 3
            if (diff >= step) { code = code or 4; diff -= step; delta += step }
            if (diff >= step shr 1) { code = code or 2; diff -= step shr 1; delta += step shr 1 }
            if (diff >= step shr 2) { code = code or 1; delta += step shr 2 }
            st.pred += if (code and 8 != 0) -delta else delta
            if (st.pred > 32767) st.pred = 32767; if (st.pred < -32768) st.pred = -32768
            st.index += indexTable[code]; if (st.index < 0) st.index = 0; if (st.index > 88) st.index = 88
            val bi = 4 + i / 2
            if (i and 1 == 0) o[bi] = code.toByte() else o[bi] = (o[bi].toInt() or (code shl 4)).toByte()
        }
        return o
    }

    fun audioPacket(type: Byte, seq: Int, payload: ByteArray, len: Int = payload.size): ByteArray {
        val p = ByteArray(3 + len); p[0] = type; p[1] = (seq and 0xff).toByte(); p[2] = ((seq shr 8) and 0xff).toByte()
        System.arraycopy(payload, 0, p, 3, len); return p
    }
    fun pcmBytes(s: ShortArray, n: Int): ByteArray {
        val b = ByteArray(n * 2)
        for (i in 0 until n) { val v = s[i].toInt(); b[i * 2] = (v and 0xff).toByte(); b[i * 2 + 1] = (v shr 8).toByte() }
        return b
    }

    /** ข้อมูลใน QR: SBJMIC1;pc;key;port;ips;ชื่อ */
    fun parseQr(t: String): PcInfo? {
        val p = t.trim().split(";")
        if (p.size < 6 || p[0] != "SBJMIC1" || p[1].length != 16 || p[2].length != 32) return null
        return PcInfo(p[1], p[2], p.subList(5, p.size).joinToString(";"), p[4].split(",").filter { it.isNotBlank() }, p[3].toIntOrNull() ?: TCP_PORT)
    }
}

data class PcInfo(val pc: String, val key: String, var name: String, var ips: List<String>, var port: Int = Proto.TCP_PORT)
