package com.arak.sabaijaimic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.security.MessageDigest

// ค่าที่ต้องตรงกับโปรแกรมฝั่งคอม (mic/pc/src/Proto.cs)
class ProtoTest {
    @Test fun adpcmMatchesPc() {
        val st = Proto.AdpcmState()
        val pcm = ShortArray(960) { (14000 * Math.sin(2 * Math.PI * 500 * it / 24000.0)).toInt().toShort() }
        val a = Proto.adpcmEncode(pcm, 960, st); val b = Proto.adpcmEncode(pcm, 960, st)
        assertEquals(484, a.size)
        assertEquals("c1f2889f526b5a0c7fff6c8de5eaca10d9f1917768ff3b33ad74c5f1c836c10b", Proto.hex(MessageDigest.getInstance("SHA-256").digest(a + b)))
    }
    @Test fun macAndRoom() {
        assertEquals("f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8", Proto.mac("key", "The quick brown fox jumps over the lazy dog"))
        assertEquals("2b8b1290ab4b60e9dc5102433f2d583b", Proto.room("abc"))
    }
    @Test fun frames() {
        val o = ByteArrayOutputStream(); Proto.writeFrame(o, 0, "hi".toByteArray()); Proto.writeFrame(o, 1, ByteArray(300))
        val i = DataInputStream(ByteArrayInputStream(o.toByteArray()))
        val (k1, d1) = Proto.readFrame(i); assertEquals(0, k1); assertEquals("hi", String(d1))
        val (k2, d2) = Proto.readFrame(i); assertEquals(1, k2); assertEquals(300, d2.size)
    }
    @Test fun qr() {
        val p = Proto.parseQr("SBJMIC1;0123456789abcdef;" + "a".repeat(32) + ";47821;192.168.1.121,192.168.42.10;RUBY-PC")
        assertNotNull(p); assertEquals("RUBY-PC", p!!.name); assertEquals(listOf("192.168.1.121", "192.168.42.10"), p.ips); assertEquals(47821, p.port)
        assertNull(Proto.parseQr("hello"))
        assertEquals(0, Proto.parseQr("SBJMIC1;0123456789abcdef;" + "a".repeat(32) + ";47821;;PC")!!.ips.size)
    }
    @Test fun packet() {
        val p = Proto.audioPacket(Proto.AUDIO_PCM48, 258, Proto.pcmBytes(shortArrayOf(0x1234), 1))
        assertEquals(1, p[0].toInt()); assertEquals(2, p[1].toInt()); assertEquals(1, p[2].toInt()); assertEquals(0x34, p[3].toInt()); assertEquals(0x12, p[4].toInt())
    }
}
