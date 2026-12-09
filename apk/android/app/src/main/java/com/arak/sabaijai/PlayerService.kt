// Sabaijai — เครื่องเล่นเพลงของสบายใจเอง (v2.47): เล่นเบื้องหลัง/ปิดจอได้, ปุ่มบนหน้าล็อก/แจ้งเตือน/หูฟัง,
// หยุดเองเมื่อมีสายเข้า/ถอดหูฟัง, เพลงจบแล้วเล่นเพลงแนวเดียวกันต่อเอง
package com.arak.sabaijai

import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.arak.sabaijai.yt.Track
import com.arak.sabaijai.yt.Yt
import com.arak.sabaijai.yt.YoutubeHttpDataSource

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerService : MediaSessionService() {
    companion object {
        /** เครื่องเล่นตัวเดียวของแอป (แอปกับบริการอยู่ในโปรเซสเดียวกัน) */
        @Volatile var player: ExoPlayer? = null
        /** ข้อผิดพลาดล่าสุด (ภาษาคน) — หน้าจอเอาไปโชว์ */
        @Volatile var lastError: String? = null
        @Volatile var lastErrorAt = 0L
        /** รายละเอียดข้อผิดพลาดล่าสุด (ไว้ส่งบันทึกให้ Claude) */
        @Volatile var lastDetail = ""
        fun item(t: Track): MediaItem = MediaItem.Builder()
            .setMediaId(t.id).setUri("yt:" + t.id)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(t.title).setArtist(t.artist)
                .setArtworkUri(if (t.thumb.isNotEmpty()) Uri.parse(t.thumb) else null).build())
            .build()
    }
    private var session: MediaSession? = null
    private val h = Handler(Looper.getMainLooper())
    @Volatile private var extending = false
    private var retried = ""

    override fun onCreate() {
        super.onCreate()
        Yt.init(this)
        // yt:<id> → ถามลิงก์เสียงจริงตอนจะโหลด (ลิงก์หมดอายุได้ เลยไม่เก็บไว้ในคิว)
        val http = YoutubeHttpDataSource.Factory().setRangeParameterEnabled(false).setRnParameterEnabled(true)
        val resolving = ResolvingDataSource.Factory(http) { spec: DataSpec ->
            if (spec.uri.scheme == "yt") {
                val id = spec.uri.schemeSpecificPart
                val u = try { Yt.resolve(id).url } catch (e: Exception) { android.util.Log.w("SBJ_PLAYER", "resolve $id: " + android.util.Log.getStackTraceString(e).take(1200)); throw java.io.IOException(e) }
                spec.withUri(Uri.parse(u))
            } else spec
        }
        val p = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolving))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true) // true = หยุดเมื่อแอปอื่น/สายเข้าใช้เสียง
            .setHandleAudioBecomingNoisy(true)   // ถอดหูฟัง = หยุด (กันเสียงดังลั่น)
            .setWakeMode(C.WAKE_MODE_NETWORK)    // ปิดจอแล้วยังโหลด/เล่นต่อ
            .build()
        p.addListener(object : Player.Listener {
            override fun onMediaItemTransition(m: MediaItem?, reason: Int) { extendSoon() }
            override fun onPlayerError(e: PlaybackException) {
                // ลิงก์หมดอายุ/ใช้ไม่ได้ → ขอลิงก์ใหม่แล้วลองอีกครั้ง (ครั้งเดียวต่อเพลง) ไม่ได้ก็ข้ามไปเพลงถัดไป
                val id = p.currentMediaItem?.mediaId ?: ""
                android.util.Log.w("SBJ_PLAYER", "error on $id: ${e.errorCodeName} ${e.cause}")
                lastDetail = "${e.errorCodeName} ${e.cause?.toString()?.take(200)}"
                if (id.isNotEmpty() && retried != id) {
                    retried = id
                    Thread { try { Yt.resolve(id, fresh = true) } catch (_: Exception) {}; h.post { p.prepare(); p.play() } }.start()
                } else {
                    lastError = L.t("เล่นเพลงนี้ไม่ได้", "Can't play this song"); lastErrorAt = System.currentTimeMillis()
                    if (p.hasNextMediaItem()) { p.seekToNextMediaItem(); p.prepare(); p.play() }
                }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { if (isPlaying) { retried = ""; lastError = null } }
        })
        player = p
        val open = android.app.PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, p).setSessionActivity(open).build()
    }

    /** ใกล้หมดคิว → เติมเพลงแนวเดียวกันต่อท้าย (คล้ายวิทยุของ YouTube Music) */
    private fun extendSoon() {
        val p = player ?: return
        if (extending || p.mediaItemCount - p.currentMediaItemIndex > 2) return
        val id = p.currentMediaItem?.mediaId ?: return
        extending = true
        val have = (0 until p.mediaItemCount).map { p.getMediaItemAt(it).mediaId }.toSet()
        Thread {
            val rel = Yt.related(id).filter { it.id !in have }.take(6)
            h.post { extending = false; if (rel.isNotEmpty()) player?.addMediaItems(rel.map { item(it) }) }
        }.start()
    }

    override fun onGetSession(info: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // ปัดแอปทิ้งตอนไม่ได้เล่น = ปิดบริการ (เล่นอยู่ = เล่นต่อ)
        val p = player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.run { player.release(); release() }
        session = null; player = null
        super.onDestroy()
    }
}
