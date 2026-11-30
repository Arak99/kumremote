// Sabaijai — ตัวคุมเครื่องเล่นของสบายใจจากหน้าจอ (ต่อกับ PlayerService ผ่าน MediaController)
package com.arak.sabaijai

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.arak.sabaijai.yt.Track

object Music {
    @Volatile var ctl: MediaController? = null
    private var connecting = false
    private val waiting = mutableListOf<(MediaController?) -> Unit>()

    /** ต่อกับเครื่องเล่น (เปิดบริการถ้ายังไม่เปิด) แล้วเรียก f บนเธรดหน้าจอ */
    fun with(ctx: Context, f: (MediaController?) -> Unit) {
        ctl?.let { if (it.isConnected) { f(it); return } }
        waiting += f
        if (connecting) return
        connecting = true
        val fut = MediaController.Builder(ctx.applicationContext, SessionToken(ctx.applicationContext, ComponentName(ctx, PlayerService::class.java))).buildAsync()
        fut.addListener({
            connecting = false
            val c = try { fut.get() } catch (e: Exception) { android.util.Log.w("SBJ_PLAYER", "connect: $e"); null }
            ctl = c
            val list = waiting.toList(); waiting.clear()
            list.forEach { it(c) }
        }, ContextCompat.getMainExecutor(ctx))
    }

    /** เล่นเพลงนี้ทันที แล้วต่อด้วยเพลงที่เหลือในรายการ (ถ้ามี) */
    fun play(ctx: Context, first: Track, more: List<Track>, done: (Boolean) -> Unit) = with(ctx) { c ->
        if (c == null) { done(false); return@with }
        c.setMediaItems((listOf(first) + more).map { PlayerService.item(it) })
        c.prepare(); c.play(); done(true)
    }
    fun active() = ctl?.let { it.isConnected && it.mediaItemCount > 0 } == true
    fun playing() = ctl?.isPlaying == true
    fun title(): String = ctl?.mediaMetadata?.title?.toString() ?: ""
    fun artist(): String = ctl?.mediaMetadata?.artist?.toString() ?: ""
    fun art(): String = ctl?.mediaMetadata?.artworkUri?.toString() ?: ""
    fun pos() = ctl?.currentPosition ?: 0L
    fun dur() = ctl?.duration?.takeIf { it > 0 } ?: 0L
    fun buffering() = ctl?.playbackState == Player.STATE_BUFFERING
}
