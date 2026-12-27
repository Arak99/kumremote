// Sabaijai — ค้นเพลง / หาลิงก์เสียง / เพลงที่เกี่ยวข้อง จาก YouTube ด้วย NewPipeExtractor (เรียกจากเธรดเบื้องหลังเท่านั้น)
package com.arak.sabaijai.yt

import android.content.Context
import com.arak.sabaijai.potoken.PoTokenProviderImpl
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamExtractor
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

/** เพลงหนึ่งเพลง */
data class Track(val id: String, val title: String, val artist: String, val durSec: Long, val thumb: String)

object Yt {
    lateinit var ctx: Context
    /** YouTube ขอให้ยืนยันว่าไม่ใช่บอท (เน็ต/ไอพีนี้ถูกจำกัดชั่วคราว) — ครั้งล่าสุดที่ขอลิงก์เสียง */
    @Volatile var botBlocked = false
    @Volatile private var ready = false
    fun init(c: Context) {
        if (ready) return
        synchronized(this) {
            if (ready) return
            ctx = c.applicationContext
            NewPipe.init(Dl, Localization("th", "TH"), ContentCountry("TH"))
            YoutubeStreamExtractor.setPoTokenProvider(PoTokenProviderImpl)
            ready = true
        }
    }
    fun idOf(url: String) = Regex("[?&]v=([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1) ?: url.substringAfterLast('/').take(11)
    private fun toTrack(i: StreamInfoItem) = Track(idOf(i.url), i.name ?: "", i.uploaderName ?: "", i.duration,
        i.thumbnails.maxByOrNull { it.width }?.url ?: "https://i.ytimg.com/vi/${idOf(i.url)}/hqdefault.jpg")

    /** ค้นเพลง: YouTube Music (เฉพาะเพลง) ก่อน ไม่เจอค่อยค้น YouTube ทั่วไป */
    fun search(q: String): List<Track> {
        for (filter in listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS, YoutubeSearchQueryHandlerFactory.VIDEOS)) {
            try {
                val ex = ServiceList.YouTube.getSearchExtractor(q, listOf(filter), "")
                ex.fetchPage()
                val items = ex.initialPage.items.filterIsInstance<StreamInfoItem>().map { toTrack(it) }.filter { it.id.length == 11 }
                if (items.isNotEmpty()) return items
            } catch (e: Exception) { android.util.Log.w("SBJ_YT", "search $filter: $e") }
        }
        return emptyList()
    }

    class Resolved(val url: String, val at: Long, val related: List<Track>, val title: String, val artist: String)
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Resolved>()

    /** ลิงก์เสียงของเพลง (เก็บไว้ 4 ชม. — ลิงก์ของ YouTube หมดอายุราว 6 ชม.) */
    fun resolve(id: String, fresh: Boolean = false): Resolved {
        if (!fresh) cache[id]?.let { if (System.currentTimeMillis() - it.at < 4 * 3600_000L) return it }
        val info = try { StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$id").also { botBlocked = false } }
            catch (e: org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException) { botBlocked = true; throw e }
            catch (e: org.schabi.newpipe.extractor.exceptions.ParsingException) { if ((e.message ?: "").contains("HTML document")) botBlocked = true; throw e }   // YouTube ตอบเป็นหน้าเว็บกันบอทแทนข้อมูล
        val a = info.audioStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .maxByOrNull { if (it.averageBitrate > 0) it.averageBitrate else it.bitrate }
            ?: throw Exception("no audio stream")
        val rel = info.relatedItems.filterIsInstance<StreamInfoItem>().map { toTrack(it) }.filter { it.id.length == 11 && it.durSec in 60..900 }
        return Resolved(a.content, System.currentTimeMillis(), rel, info.name ?: "", info.uploaderName ?: "").also { cache[id] = it }
    }
    fun related(id: String): List<Track> = try { resolve(id).related } catch (e: Exception) { emptyList() }
}
