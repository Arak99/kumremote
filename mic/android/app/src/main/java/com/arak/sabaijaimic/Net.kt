// PhoneMic (ไมค์มือถือ) — ทางต่อกับคอม: หาคอมใกล้ๆ, ทางตรง (TCP), ทางเน็ต (ตัวกลางสบายใจ), รหัส 6 หลัก
package com.arak.sabaijaimic

import android.content.Context
import android.net.wifi.WifiManager
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.io.DataInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

object Net {
    val http: OkHttpClient = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS).build()

    data class Found(val pc: String, val name: String, val ip: String, val port: Int)

    /** ตะโกนหาคอมในวง Wi-Fi / สาย USB / ฮอตสปอตเดียวกัน */
    fun discover(waitMs: Int = 700): List<Found> {
        val out = LinkedHashMap<String, Found>()
        try {
            DatagramSocket().use { s ->
                s.broadcast = true; s.soTimeout = 150
                val ask = Proto.DISCOVERY_ASK.toByteArray()
                val targets = HashSet<InetAddress>()
                try { targets.add(InetAddress.getByName("255.255.255.255")) } catch (_: Exception) {}
                try {
                    for (ni in NetworkInterface.getNetworkInterfaces()) {
                        if (!ni.isUp || ni.isLoopback) continue
                        for (ia in ni.interfaceAddresses) { val b = ia.broadcast; if (b != null) targets.add(b) }
                    }
                } catch (_: Exception) {}
                val end = System.currentTimeMillis() + waitMs
                var sendAgain = 0L
                val buf = ByteArray(2048)
                while (System.currentTimeMillis() < end) {
                    if (System.currentTimeMillis() >= sendAgain) {
                        for (t in targets) try { s.send(DatagramPacket(ask, ask.size, t, Proto.DISCOVERY_PORT)) } catch (_: Exception) {}
                        sendAgain = System.currentTimeMillis() + 300
                    }
                    try {
                        val p = DatagramPacket(buf, buf.size); s.receive(p)
                        val j = JSONObject(String(p.data, 0, p.length))
                        if (j.optString("t") == "here") {
                            val ip = (p.address as? Inet4Address)?.hostAddress ?: continue
                            val pc = j.optString("pc")
                            if (!out.containsKey(pc)) out[pc] = Found(pc, j.optString("name", "คอมพิวเตอร์"), ip, j.optInt("port", Proto.TCP_PORT))
                        }
                    } catch (_: SocketTimeoutException) {} catch (_: Exception) {}
                }
            }
        } catch (_: Exception) {}
        return out.values.toList()
    }

    /** ขอข้อมูลคอมจากรหัส 6 หลัก */
    fun lookupCode(code: String): Pair<PcInfo?, String?> {
        return try {
            http.newCall(Request.Builder().url(Proto.CODE_BASE + code).build()).execute().use { r ->
                when (r.code) {
                    200 -> {
                        val j = JSONObject(r.body?.string() ?: "{}")
                        val pc = j.optString("pc"); val key = j.optString("key")
                        if (pc.length != 16 || key.length != 32) Pair(null, L.t("ข้อมูลจากรหัสไม่ถูกต้อง", "The code returned bad data"))
                        else Pair(PcInfo(pc, key, j.optString("name", "คอมพิวเตอร์"), j.optString("ips", "").split(",").filter { it.isNotBlank() }, j.optInt("port", Proto.TCP_PORT)), null)
                    }
                    404 -> Pair(null, L.t("รหัสไม่ถูกต้องหรือหมดอายุ โปรดตรวจสอบรหัสใหม่บนคอมพิวเตอร์", "Invalid or expired code. Check the new code on your computer."))
                    429 -> Pair(null, L.t("ป้อนรหัสผิดหลายครั้ง โปรดลองอีกครั้งใน 1 นาที", "Too many attempts. Try again in one minute."))
                    else -> Pair(null, L.t("เซิร์ฟเวอร์ส่งข้อมูลไม่ถูกต้อง (${r.code})", "Invalid server response (${r.code})"))
                }
            }
        } catch (e: Exception) { Pair(null, L.t("เชื่อมต่ออินเทอร์เน็ตไม่ได้ โปรดตรวจสอบเครือข่ายของโทรศัพท์", "Check the internet connection on your phone.")) }
    }
}

abstract class Link {
    val inbox = LinkedBlockingQueue<String>()
    @Volatile var alive = true
    abstract val local: Boolean
    var via = "wifi"
    abstract fun sendText(s: String)
    abstract fun sendAudio(b: ByteArray)
    abstract fun close()
    fun next(ms: Long): JSONObject? {
        val end = System.currentTimeMillis() + ms
        while (true) {
            val left = end - System.currentTimeMillis(); if (left <= 0) return null
            val s = inbox.poll(left, TimeUnit.MILLISECONDS) ?: return null
            if (s == CLOSED) { alive = false; return null }
            if (s == "pong") continue
            try { return JSONObject(s) } catch (_: Exception) {}
        }
    }
    companion object { const val CLOSED = "\u0000closed" }
}

class TcpLink(ctx: Context, host: String, port: Int, connectMs: Int) : Link() {
    private val sock = Socket()
    private val out: java.io.OutputStream
    private val lock = Object()
    override val local = true
    init {
        sock.tcpNoDelay = true
        sock.connect(InetSocketAddress(host, port), connectMs)
        out = sock.getOutputStream()
        via = viaFor(ctx, sock.localAddress)
        val inp = DataInputStream(sock.getInputStream())
        Thread {
            try { while (alive) { val (k, d) = Proto.readFrame(inp); if (k == 0) inbox.put(String(d)) } } catch (_: Exception) {}
            alive = false; inbox.put(CLOSED)
        }.apply { isDaemon = true; start() }
    }
    override fun sendText(s: String) { try { synchronized(lock) { Proto.writeFrame(out, 0, s.toByteArray()) } } catch (e: Exception) { dead() } }
    override fun sendAudio(b: ByteArray) { try { synchronized(lock) { Proto.writeFrame(out, 1, b) } } catch (e: Exception) { dead() } }
    private fun dead() { if (alive) { alive = false; inbox.put(CLOSED) }; try { sock.close() } catch (_: Exception) {} }
    override fun close() { alive = false; try { sock.close() } catch (_: Exception) {} }

    companion object {
        fun viaFor(ctx: Context, local: InetAddress?): String {
            try {
                val ni = NetworkInterface.getByInetAddress(local) ?: return "wifi"
                val n = ni.name.lowercase()
                if (n.startsWith("rndis") || n.startsWith("usb") || n.startsWith("ncm")) return "usb"
                @Suppress("DEPRECATION")
                val wip = (ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).connectionInfo?.ipAddress ?: 0
                val lip = (local as? Inet4Address)?.address ?: return "wifi"
                val li = (lip[0].toInt() and 0xff) or ((lip[1].toInt() and 0xff) shl 8) or ((lip[2].toInt() and 0xff) shl 16) or ((lip[3].toInt() and 0xff) shl 24)
                if (wip != 0 && wip == li) return "wifi"
                if (n.startsWith("ap") || n.startsWith("swlan") || n.startsWith("wlan") || n.contains("softap")) return "hotspot"
            } catch (_: Exception) {}
            return "wifi"
        }
    }
}

class RelayLink(room: String) : Link() {
    override val local = false
    @Volatile var pcOnline = false
    private val lock = java.lang.Object()
    private val ws: WebSocket
    init {
        via = "net"
        ws = Net.http.newWebSocket(Request.Builder().url(Proto.RELAY_BASE + room + "/ws?role=phone").build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val j = JSONObject(text)
                    if (j.optString("t") == "peer") {
                        pcOnline = j.optBoolean("on")
                        if (!pcOnline) dead()
                        synchronized(lock) { lock.notifyAll() }
                        return
                    }
                } catch (_: Exception) {}
                inbox.put(text)
            }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {}
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { dead() }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { dead() }
        })
        val end = System.currentTimeMillis() + 10000
        synchronized(lock) { while (alive && !pcOnline && System.currentTimeMillis() < end) lock.wait(200) }
        if (!pcOnline) { alive = false; ws.cancel() }
    }
    private fun dead() { if (alive) { alive = false; inbox.put(CLOSED) }; synchronized(lock) { lock.notifyAll() } }
    override fun sendText(s: String) { if (!ws.send(s)) dead() }
    override fun sendAudio(b: ByteArray) { if (!ws.send(b.toByteString())) dead() }
    override fun close() { alive = false; ws.close(1000, "bye") }
}

object Handshake {
    class Result(val ok: Boolean, val msg: String?, val fatal: Boolean = false, val welcome: PcInfo? = null, val name: String? = null, val ips: List<String>? = null)

    /** ask = ขออนุญาตครั้งแรก (ทางตรงเท่านั้น) */
    fun run(link: Link, store: Store, pc: PcInfo?, ask: Boolean): Result {
        val hello = link.next(6000) ?: return Result(false, L.t("คอมพิวเตอร์ไม่ตอบสนอง", "The computer did not respond."))
        if (hello.optString("t") != "hello") return Result(false, L.t("คอมพิวเตอร์ส่งข้อมูลไม่ถูกต้อง", "The computer sent an invalid response."))
        if (pc != null && hello.optString("pc") != pc.pc) return Result(false, L.t("พบคอมพิวเตอร์คนละเครื่อง", "Found a different computer"))
        val nonce = hello.optString("nonce")
        Updater.pcVersion = hello.optString("v").ifBlank { null } // v2.15: คอมรุ่นใหม่กว่า → มือถือเช็กอัปเดตทันที
        val m = JSONObject().put("t", if (ask) "ask" else "auth").put("phone", store.phoneId).put("pname", store.phoneName).put("via", link.via).put("v", Proto.VERSION)
        if (!ask && pc != null) m.put("mac", Proto.mac(pc.key, nonce))
        link.sendText(m.toString())
        val r = link.next(if (ask) 70000 else 8000) ?: return Result(false, if (ask) L.t("ไม่มีผู้อนุญาตการเชื่อมต่อบนคอมพิวเตอร์", "No one approved the connection on the computer.") else L.t("คอมพิวเตอร์ไม่ตอบสนอง", "The computer did not respond."))
        val ips = r.optString("ips", "").split(",").filter { it.isNotBlank() }
        return when (r.optString("t")) {
            "ok" -> Result(true, null, name = r.optString("name"), ips = ips)
            "welcome" -> Result(true, null, welcome = PcInfo(r.optString("pc"), r.optString("key"), r.optString("name", "คอมพิวเตอร์"), ips, r.optInt("port", Proto.TCP_PORT)), name = r.optString("name"), ips = ips)
            "no" -> when (r.optString("why")) {
                "badkey" -> Result(false, L.t("ข้อมูลคอมพิวเตอร์เปลี่ยนแปลง โปรดสแกนรหัส QR เพื่อเพิ่มคอมพิวเตอร์อีกครั้ง", "The computer settings changed. Scan the QR code to add it again."), fatal = true)
                "removed" -> Result(false, L.t("คอมพิวเตอร์นำโทรศัพท์เครื่องนี้ออกจากรายการแล้ว", "The computer removed this phone"), fatal = true)
                "denied" -> Result(false, L.t("คอมพิวเตอร์ไม่อนุญาตให้เชื่อมต่อ", "The computer denied access."), fatal = true)
                else -> Result(false, L.t("คอมพิวเตอร์ปฏิเสธการเชื่อมต่อ (${r.optString("why")})", "The computer refused (${r.optString("why")})"), fatal = true)
            }
            else -> Result(false, L.t("คอมพิวเตอร์ส่งข้อมูลไม่ถูกต้อง", "The computer sent an invalid response."))
        }
    }
}
