package com.arak.freeturn

import android.content.Context
import android.graphics.*
import android.media.*
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.*
import android.util.Log
import android.view.*
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.interfaces.IMedia
import java.io.File
import kotlin.math.*

/** วิดีโอหนึ่งไฟล์ในชุด: ไฟล์อยู่ที่ไหน ขนาดเท่าไร เล่นถึงไหนแล้ว */
class Clip(val src: Uri, var dur: Long, val w: Int, val h: Int, val frame: Float) { var at = 0L; var framed = true
    /** ตอนปัดออกไปกำลังเล่นอยู่ไหม กลับมาจะได้เป็นเหมือนที่ทิ้งไว้ */
    var on = false
    /** ค่าสีที่เทียบกับตัวเล่นแล้ว */
    @Volatile var mix: IntArray? = null
    /** มีจุดที่เล่นค้างไว้ แม้จะเหลือไม่ถึงหนึ่งเฟรม */
    val midway get() = at > 0 }

object Videos {
    @Volatile private var vlc: LibVLC? = null
    /** ตัวเล่นสำรอง เปิดชนิดที่มือถือเล่นเองไม่ได้ (AVI WMV FLV ฯลฯ) */
    @Synchronized fun lib(c: Context) = vlc ?: LibVLC(c.applicationContext, arrayListOf("--no-video-title-show", "--no-stats", "--no-spu")).also { vlc = it }

    private val EXT = setOf("mp4", "m4v", "mov", "mkv", "webm", "avi", "wmv", "asf", "flv", "f4v", "mpg", "mpeg", "m2v", "vob", "ts", "mts", "m2ts", "3gp", "3g2", "ogv", "rm", "rmvb", "divx")
    fun isVideo(c: Context, u: Uri): Boolean {
        val t = try { c.contentResolver.getType(u) } catch (e: Exception) { null }
        return t?.startsWith("video/") == true || t?.startsWith("image/") != true && (u.lastPathSegment ?: "").substringAfterLast('.', "").lowercase() in EXT
    }

    /** VLC เปิด content:// ผ่านไฟล์ที่เปิดไว้ · คืนตัวไฟล์ให้ปิดเองทีหลัง */
    fun media(c: Context, u: Uri): Pair<Media, ParcelFileDescriptor?> {
        if (u.scheme == "file") return Media(lib(c), u.path!!) to null
        val p = c.contentResolver.openFileDescriptor(u, "r") ?: throw java.io.FileNotFoundException()
        return try { Media(lib(c), p.fileDescriptor) to p } catch (e: Throwable) { p.close(); throw e }
    }

    /** อ่านขนาด ความยาว และภาพแรก · null = ไม่ใช่วิดีโอที่เปิดได้ */
    fun probe(c: Context, u: Uri): Pair<Clip, Bitmap?>? {
        var fps = 0f
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(c, u); fun n(k: Int) = r.extractMetadata(k)?.toIntOrNull() ?: 0
            var w = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH); var h = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT); val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val b = if (w > 0 && h > 0) r.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) else null
            if (b != null) {
                if (n(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0) { val t = w; w = h; h = t }
                if ((w > h) != (b.width > b.height) && b.width != b.height) { w = b.width; h = b.height }
                val x = MediaExtractor(); try { x.setDataSource(c, u, null); for (i in 0 until x.trackCount) { val f = x.getTrackFormat(i); if (f.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true && f.containsKey(MediaFormat.KEY_FRAME_RATE)) fps = f.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat() } } catch (e: Exception) {} finally { x.release() }
                return Clip(u, d, w, h, if (fps in 5f..240f) 1000f / fps else 33.3f) to b
            }
        } catch (e: Throwable) { Log.i("FT_VID", "os probe: $e") } finally { try { r.release() } catch (e: Exception) {} }
        try {
            val (m, p) = media(c, u)
            try {
                val ok = m.parse(1)   // 1 = ParseNetwork: ไฟล์จากคลังเปิดผ่าน fd ถ้าไม่บอก VLC จะข้ามไม่อ่าน (WMV FLV)
                if (ok) for (i in 0 until m.trackCount) { val t = m.getTrack(i) as? IMedia.VideoTrack ?: continue
                    var w = t.width; var h = t.height; if (w <= 0 || h <= 0) continue
                    if (t.sarNum > 0 && t.sarDen > 0) w = (w.toLong() * t.sarNum / t.sarDen).toInt()
                    if (t.orientation >= 4) { val q = w; w = h; h = q }
                    if (t.frameRateNum > 0 && t.frameRateDen > 0) fps = t.frameRateNum.toFloat() / t.frameRateDen
                    return Clip(u, max(0L, m.duration), w, h, if (fps in 5f..240f) 1000f / fps else 33.3f).apply { framed = false } to null }
            } finally { m.release(); p?.close() }
        } catch (e: Throwable) { Log.i("FT_VID", "vlc probe: $e") }
        return try { mpeg(c, u)?.let { it to null } } catch (e: Throwable) { null }
    }
    /** MPG VOB: ขนาดภาพอยู่ในหัวของสายภาพ ไม่ได้อยู่ต้นไฟล์ */
    private fun mpeg(c: Context, u: Uri): Clip? {
        val b = ByteArray(1 shl 20); val n = c.contentResolver.openInputStream(u)!!.use { i -> var g = 0; while (g < b.size) { val r = i.read(b, g, b.size - g); if (r < 0) break; g += r }; g }
        fun at(i: Int) = b[i].toInt() and 255
        if (n < 64 || at(0) != 0 || at(1) != 0 || at(2) != 1 || at(3) != 0xBA && at(3) != 0xB3) return null
        for (i in 0 until n - 160) if (at(i) == 0 && at(i + 1) == 0 && at(i + 2) == 1 && at(i + 3) == 0xB3) {
            var w = at(i + 4) shl 4 or (at(i + 5) shr 4); val h = at(i + 5) and 15 shl 8 or at(i + 6); val ar = at(i + 7) shr 4; val f = floatArrayOf(0f, 23.976f, 24f, 25f, 29.97f, 30f, 50f, 59.94f, 60f).getOrElse(at(i + 7) and 15) { 0f }
            if (w < 16 || h < 16) continue
            val two = (i + 8 until i + 150).any { at(it) == 0 && at(it + 1) == 0 && at(it + 2) == 1 && at(it + 3) == 0xB5 }
            if (two && ar == 2) w = h * 4 / 3 else if (two && ar == 3) w = h * 16 / 9
            return Clip(u, 0, w, h, if (f > 0) 1000f / f else 33.3f).apply { framed = false } }
        return null
    }
    /** ภาพของเวลาที่เล่นค้างไว้ ขนาด w x h · null = อ่านไม่ได้ */
    fun still(c: Context, k: Clip, w: Int, h: Int): Bitmap? { val r = MediaMetadataRetriever()
        return try { r.setDataSource(c, k.src); r.getFrameAtTime(k.at * 1000, MediaMetadataRetriever.OPTION_CLOSEST)?.let { Bitmap.createScaledBitmap(it, w, h, true) } } catch (e: Throwable) { null } finally { try { r.release() } catch (e: Exception) {} } }
    fun time(ms: Long): String { val s = max(0L, ms) / 1000; return if (s >= 3600) "%d:%02d:%02d".format(java.util.Locale.US, s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(java.util.Locale.US, s / 60, s % 60) }
}

/** ตัวเล่นวิดีโอหนึ่งไฟล์: ใช้ตัวเล่นของมือถือก่อน เล่นไม่ได้ค่อยสลับไป VLC เอง · เรียกจากเธรดหน้าจอเท่านั้น */
class Player(private val c: Context, val tv: TextureView, val clip: Clip, private var want: Boolean, private val changed: () -> Unit, private val shown: () -> Unit, private val failed: () -> Unit) : TextureView.SurfaceTextureListener {
    private var os: MediaPlayer? = null; private var vlc: org.videolan.libvlc.MediaPlayer? = null
    private var pfd: ParcelFileDescriptor? = null; private var media: Media? = null; private var boost: LoudnessEnhancer? = null
    private var st: SurfaceTexture? = null; private var surf: Surface? = null
    private val ui = Handler(Looper.getMainLooper()); private var dead = false
    var ready = false; private set           // ภาพขึ้นจอแล้ว
    private var prepared = false; private var ended = false; private var stopNext = false; private var frames = 0; private var early = false
    private var seeking = false; private var next = -1L; private var goal = -1L
    val usesVlc get() = vlc != null
    var playing = false; private set
    var loop = true; set(v) { field = v; try { os?.isLooping = v } catch (e: Exception) {} }
    var speed = 1f; set(v) { field = v; if (playing) rate(); }
    var volume = 100; set(v) { field = v; loud() }
    var mute = false; set(v) { field = v; loud(); if (!focus(playing)) pause() }   // มีสายอยู่: เปิดเสียงไม่ได้ก็หยุด ไม่ดังแทรก
    val dur get() = clip.dur
    /** จุดที่ต้องจำไว้เพื่อกลับมาเห็นเฟรมเดิมเป๊ะ: หยุดหลังเล่นอยู่ = เวลาของเฟรมที่เห็นบนจอ ไม่ใช่นาฬิกาของตัวเล่นซึ่งเดินล้ำเฟรมไปเล็กน้อย
        (ตัวเล่นของมือถือเลื่อนไปขึ้นเฟรมแรกที่เวลาถึงจุดนั้น จึงถอยครึ่งเฟรมกันปัดเศษ) */
    val spot: Long get() { if (ended) return 0L; if (fixed >= 0 && !playing) return fixed; val p = pos; if (playing || os == null || goal >= 0 || stopN == 0L) return p
        val late = (stopN - (try { st?.timestamp } catch (e: Exception) { null } ?: 0L)) / 1e6   // เฟรมนี้ขึ้นจอก่อนกดหยุดนานเท่าไร
        val seen = if (late in -250.0..1500.0) stopP - late * speed else stopP - clip.frame.toDouble()
        return (seen - clip.frame * .45f).roundToLong().coerceIn(0L, max(0L, dur - 1)) }
    /** เรียกหลังเก็บภาพจากจอทันที: จำเวลาของภาพนั้นไว้ เฟรมที่ค้างท่อมาทีหลังไม่ทำให้เวลาเลื่อน */
    fun freeze() { if (os != null && !playing && fixed < 0) fixed = spot }
    private var fixed = -1L; private var keptSeek = false
    /** กำลังเล่น หรือกำลังจะเล่นทันทีที่ภาพขึ้น */
    val going get() = playing || wait || want && !prepared
    private var stopP = 0L; private var stopN = 0L   // ตอนกดหยุด: เวลาในคลิป และนาฬิกาเครื่อง
    val pos: Long get() = if (ended) dur else if (goal >= 0) goal else try { if (!prepared) clip.at else os?.currentPosition?.toLong() ?: vlc?.time?.coerceAtLeast(0) ?: clip.at } catch (e: Exception) { clip.at }

    init { tv.surfaceTextureListener = this; tv.isOpaque = true; tv.alpha = 0f; if (tv.isAvailable) onSurfaceTextureAvailable(tv.surfaceTexture!!, tv.width, tv.height) }

    // ---- ผืนภาพ: แอปถูกพับไว้แล้วกลับมา ใช้ผืนเดิมต่อ ภาพไม่หาย
    override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) {
        if (dead) return
        val had = st; if (had != null) { if (had !== t) try { tv.setSurfaceTexture(had) } catch (e: Exception) { Log.w("FT_VID", e) }; return }
        st = t; surf = Surface(t); open()
    }
    override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) {}
    override fun onSurfaceTextureDestroyed(t: SurfaceTexture) = false
    override fun onSurfaceTextureUpdated(t: SurfaceTexture) {
        frames++; if (dead || !prepared) return
        if (hold == 1 && vlc != null) { early = true; return }   // ตัวสำรองยังโชว์ต้นคลิปอยู่
        if (stopNext) { stopNext = false; vlc?.pause(); loud(); if (hold == 2) hold = 0 }
        if (hold == 2 && vlc != null) { early = true; return }
        if (os != null && seeking && !ready) { early = true; return }   // ยังเลื่อนไปไม่ถึงจุดที่ค้างไว้: อย่าเพิ่งโชว์ จะเห็นต้นคลิป
        reveal()
    }
    /** ตัวสำรองเปิดคลิปที่ค้างไว้กลางทาง: 1 รอเฟรมต้นคลิปไหลผ่าน · 2 หยุดแล้วเลื่อนไปจุดเดิม รอเฟรมของจุดนั้น · 0 โชว์ได้ */
    private var hold = 0
    private val arrive = Runnable { if (!dead && hold == 1) { val v = vlc; if (playing || v == null) unhold() else { stopNext = false; v.pause(); halted = SystemClock.uptimeMillis(); hold = 2; seek(clip.at); ui.postDelayed({ if (!dead && hold == 2) unhold() }, 1800) } } }
    private fun unhold() { hold = 0; if (stopNext) { stopNext = false; vlc?.pause() }; loud(); if (early && !playing) reveal() }
    private fun reveal() { if (!dead && prepared && !ready) { ready = true; tv.alpha = 1f; shown(); if (wait) ui.post(begun) } }
    /** เปิดมาเพื่อเล่นต่อ: ขึ้นเฟรมที่ค้างไว้ให้เห็นก่อน แล้วค่อยเดิน ภาพจึงต่อกันสนิท */
    private var wait = false; private var tries = 0
    private val begun: Runnable = object : Runnable { override fun run() { if (dead || !wait) return; if (!ready && seeking && tries++ < 20) ui.postDelayed(this, 300) else { wait = false; play() } } }   // ไฟล์ใหญ่เลื่อนช้า: รอให้ถึงก่อน เสียงไม่นำภาพ

    private fun open() {
        val p = MediaPlayer(); os = p   // อ่านหัวไฟล์นอกเธรดหน้าจอ ไฟล์ที่อยู่บนคลาวด์อาจช้า
        Thread { val no = unplayable(); ui.post { if (!dead && os === p) open(p, no) } }.start()
    }
    private fun open(p: MediaPlayer, no: Boolean) {
        try {
            if (no) throw java.io.IOException("no decoder")
            p.setDataSource(c, clip.src); p.setSurface(surf); p.isLooping = loop
            p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
            p.setOnPreparedListener { if (dead || os !== p) return@setOnPreparedListener
                if (p.videoWidth <= 0) { other("no picture"); return@setOnPreparedListener }
                prepared = true; if (p.duration > 0) clip.dur = p.duration.toLong()
                try { boost = LoudnessEnhancer(p.audioSessionId) } catch (e: Throwable) {}
                loud(); seek(clip.at, !want); if (want) { if (clip.at > 0) { wait = true; tries = 0; ui.postDelayed(begun, 1500) } else play() }; changed(); ui.postDelayed({ if (os === p && early) reveal() }, 2500) }
            p.setOnSeekCompleteListener { if (os === p) { seeking = false; if (next >= 0) { val n = next; next = -1; seek(n) } else { val g = goal; goal = -1; if (!playing && !keptSeek) { val c = try { p.currentPosition.toLong() } catch (e: Exception) { g }; fixed = if (g <= 0L || c <= 0L) 0L else (c - clip.frame * .45f).roundToLong().coerceIn(0L, max(0L, dur - 1)) }; keptSeek = false; if (early && !ready) ui.postDelayed({ if (os === p) reveal() }, 50) }; changed() } }
            p.setOnCompletionListener { if (os === p && !loop) { playing = false; ended = true; focus(false); changed() } }
            p.setOnInfoListener { _, w, _ -> if (os === p && (w == 804 || w == 805)) other("info $w"); false }
            p.setOnErrorListener { _, w, x -> if (os === p) other("error $w $x"); true }
            p.prepareAsync()
        } catch (e: Exception) { other("$e") }
    }
    /** มือถือไม่มีตัวถอดภาพหรือเสียงของไฟล์นี้: ไม่ต้องลองให้เสียเวลา */
    private fun unplayable(): Boolean { val x = MediaExtractor()
        return try { if (stream()) return true; x.setDataSource(c, clip.src, null); val l = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            x.trackCount == 0 || (0 until x.trackCount).any { val f = x.getTrackFormat(it); val m = f.getString(MediaFormat.KEY_MIME) ?: ""; (m.startsWith("video/") || m.startsWith("audio/") && m != "audio/raw") && l.findDecoderForFormat(MediaFormat().apply { setString(MediaFormat.KEY_MIME, m) }) == null }
        } catch (e: Exception) { false } finally { x.release() } }

    /** ไฟล์แบบสตรีม (TS M2TS MPG VOB): ตัวเล่นของมือถือเลื่อนเวลาตอนหยุดแล้วภาพไม่ตาม ใช้ตัวสำรองเลย */
    private fun stream(): Boolean { val b = ByteArray(389); val n = c.contentResolver.openInputStream(clip.src)!!.use { i -> var g = 0; while (g < b.size) { val r = i.read(b, g, b.size - g); if (r < 0) break; g += r }; g }
        if (n < b.size) return false; val s = 0x47.toByte()
        return b[0] == s && b[188] == s && b[376] == s || b[4] == s && b[196] == s && b[388] == s || b[0].toInt() == 0 && b[1].toInt() == 0 && b[2].toInt() == 1 && b[3] == 0xBA.toByte() }

    private fun other(why: String) {
        Log.i("FT_VID", "vlc: $why"); val keep = if (prepared) pos else clip.at; val on = playing || want
        os = os.let { it?.setOnErrorListener(null); try { it?.release() } catch (e: Exception) {}; null }; boost?.release(); boost = null
        prepared = false; playing = false; ready = false; early = false; seeking = false; wait = false; stopN = 0L; fixed = -1L; goal = -1; next = -1; clip.at = keep; want = on
        try {
            val p = org.videolan.libvlc.MediaPlayer(Videos.lib(c)); vlc = p
            surf?.release(); surf = null; st!!.setDefaultBufferSize(clip.w, clip.h)
            p.vlcVout.setVideoSurface(st!!); p.vlcVout.setWindowSize(clip.w, clip.h); p.vlcVout.attachViews()
            p.setEventListener { e -> val k = e.type; ui.post { if (!dead && vlc === p) event(k) } }
            begin()
        } catch (e: Throwable) { Log.w("FT_VID", e); lost() }
    }
    private fun begin() { val p = vlc!!
        media?.release(); pfd?.close(); val (m, f) = Videos.media(c, clip.src); media = m; pfd = f; m.setHWDecoderEnabled(true, false)
        hold = if (clip.midway && !ready) 1 else 0; ended = false; p.setMedia(m); stopNext = !want; p.setVolume(0); p.play()   // รอให้ได้สิทธิ์ใช้เสียงก่อน
        ui.removeCallbacks(stuck); if (!ready) ui.postDelayed(stuck, 15_000) }
    private val stuck = Runnable { if (!dead && !ready && !broken) lost() }   // เปิดนานแล้วภาพไม่ขึ้นสักที บอกตรงๆ ไม่ปล่อยค้าง
    private fun event(k: Int) { val p = vlc ?: return; if (broken) return
        if (k != org.videolan.libvlc.MediaPlayer.Event.TimeChanged && k != org.videolan.libvlc.MediaPlayer.Event.PositionChanged && k != org.videolan.libvlc.MediaPlayer.Event.Buffering) Log.d("FT_VID", "ev ${Integer.toHexString(k)} prepared=$prepared playing=$playing want=$want ended=$ended")
        when (k) {
            org.videolan.libvlc.MediaPlayer.Event.Playing -> if (!prepared) { prepared = true; if (want && !focus(true)) { want = false; stopNext = true; p.setVolume(0) }   // มีสายอยู่ ไม่เล่นแทรก
                     if (p.length > 0) clip.dur = p.length
                    playing = want; if (clip.midway) { goal = clip.at; ui.removeCallbacks(clearGoal); ui.postDelayed(clearGoal, 700); p.setTime(clip.at); if (hold > 0) { ui.removeCallbacks(arrive); ui.postDelayed(arrive, if (want) 400 else 250) } } else hold = 0; loud(); p.setRate(speed); focus(playing); changed() } else changed()
            org.videolan.libvlc.MediaPlayer.Event.TimeChanged -> { goal = -1; if (clip.dur <= 0 && p.length > 0) clip.dur = p.length }
            org.videolan.libvlc.MediaPlayer.Event.EndReached -> if (loop && playing) { clip.at = 0; want = true; prepared = false; try { begin() } catch (e: Throwable) { lost() } } else { ended = true; playing = false; focus(false); changed() }
            org.videolan.libvlc.MediaPlayer.Event.EncounteredError -> lost()
        } }
    private var broken = false
    private fun lost() { if (!dead) { playing = false; prepared = false; broken = true; focus(false); ui.removeCallbacks(stuck); ui.removeCallbacks(arrive); try { vlc?.setVolume(0); vlc?.pause() } catch (e: Throwable) {}; failed() } }

    fun play() { if (dead) return; wait = false; stopN = 0L; fixed = -1L
        if (broken) { failed(); return }
        if (!prepared && !ended) { want = true; stopNext = false; if (ready && !playing) { playing = true; focus(true); changed() }; return }   // กำลังวนกลับต้น: ถือว่าเล่นอยู่
        if (!focus(true)) return
        os?.let { if (ended) { ended = false; seek(0) }; try { it.start() } catch (e: IllegalStateException) { want = true; other("$e"); return }; playing = true; rate(); changed(); return }
        vlc?.let { if (ended) { clip.at = 0; want = true; prepared = false; ended = false; try { begin() } catch (e: Throwable) { lost() } } else { stopNext = false; it.play(); loud() }; playing = true; changed() } }
    fun pause(keepFocus: Boolean = false) { want = false; wait = false; if (!prepared) { stopNext = vlc != null; if (playing) { playing = false; if (!keepFocus) focus(false); changed() }; return }; if (!playing) return
        if (os != null) { stopP = pos; stopN = System.nanoTime(); fixed = -1L }; playing = false; halted = SystemClock.uptimeMillis(); try { os?.pause(); if (os == null) vlc?.pause() } catch (e: Exception) {}; if (!keepFocus) focus(false); changed() }
    fun toggle() = if (playing) pause() else play()

    /** ลากเร็วๆ: ไปทีละจุด จำเฉพาะจุดล่าสุดที่อยากไป */
    fun seek(t0: Long, keep: Boolean = false) { val t = t0.coerceIn(0, max(0L, dur - 1)); if (!prepared) { clip.at = t; return }
        if (ended && vlc != null) { clip.at = t; want = false; prepared = false; ended = false; goal = -1; try { begin() } catch (e: Throwable) { lost() }; return }
        ended = false; goal = t; stopN = 0L; keptSeek = keep && os != null; fixed = if (keptSeek) t else -1L; moved = SystemClock.uptimeMillis(); mark = frames
        os?.let { if (seeking) next = t else { seeking = true; try { it.seekTo(t, MediaPlayer.SEEK_CLOSEST) } catch (e: Exception) { seeking = false; goal = -1; next = -1 } } }
        vlc?.let { val wait = 90 - (moved - sent); if (wait > 0) { next = t; ui.removeCallbacks(late); ui.postDelayed(late, wait); return@let }; sent = moved; next = -1; it.setTime(t); ui.removeCallbacks(clearGoal); ui.postDelayed(clearGoal, 700)
            // หยุดอยู่แล้วภาพยังไม่เปลี่ยนตาม: เดินไปหนึ่งเฟรมแบบไม่มีเสียงแล้วหยุด
            if (!playing) { val f = frames; val mine = moved; val justNow = moved - halted < 400   // เพิ่งกดหยุด: เฟรมที่ค้างท่อยังไหลออกมา นับเป็นภาพของจุดใหม่ไม่ได้
                ui.postDelayed({ if (!dead && vlc === it && !playing && prepared && !ended && moved == mine && (justNow || frames == f)) { stopNext = true; it.setVolume(0); it.play() } }, 350) } }
        changed() }
    private var sent = 0L; private var moved = 0L; private var halted = 0L; private var mark = 0
    private val late = Runnable { if (!dead && next >= 0) { val n = next; next = -1; seek(n) } }   // ลากเร็ว: ตัวสำรองรับได้ทีละจุด
    /** ภาพของจุดที่เลื่อนไปขึ้นจอแล้ว */
    val settled get() = prepared && !seeking && next < 0 && SystemClock.uptimeMillis() - moved > (if (os != null) 60 else 260) && (os != null || frames != mark || SystemClock.uptimeMillis() - moved > 1500)
    private val clearGoal = Runnable { goal = -1; changed() }
    /** ทีละเฟรม (หยุดอยู่) */
    fun step(d: Int) { if (broken) { failed(); return }; pause(); val base = if (next >= 0) next else pos; seek((base + d * clip.frame).roundToLong()) }

    private fun rate() { try { os?.let { it.playbackParams = it.playbackParams.setSpeed(speed) }; vlc?.setRate(speed) } catch (e: Exception) { Log.i("FT_VID", "speed $e") } }
    private fun loud() { val v = if (mute) 0 else volume
        try { os?.let { val x = min(100, v) / 100f; it.setVolume(x, x); boost?.setTargetGain(max(0, v - 100) * 12); boost?.enabled = v > 100 } } catch (e: Exception) {}
        if (prepared && !stopNext) vlc?.setVolume(v) }

    // ---- เสียงกับแอปอื่น: มีสายเข้าแล้วหยุดเอง · ปิดเสียงอยู่ไม่แย่งเสียงเพลงของแอปอื่น
    private val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager; private var held = false
    private val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()).setWillPauseWhenDucked(false)
        .setOnAudioFocusChangeListener({ k -> if (!dead && !mute && (k == AudioManager.AUDIOFOCUS_LOSS || k == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)) { held = false; pause() } }, ui).build()
    private fun focus(on: Boolean): Boolean {
        if (on && !mute) { if (!held) held = am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED; return held }
        if (held) { am.abandonAudioFocusRequest(req); held = false }; return true }

    fun release() { if (dead) return
        clip.at = spot; dead = true; playing = false; focus(false); ui.removeCallbacksAndMessages(null)
        try { boost?.release() } catch (e: Exception) {}
        val o = os; val v = vlc; val m = media; val f = pfd; val s = surf; val t = st; os = null; vlc = null
        v?.setEventListener(null)
        Thread { try { o?.release() } catch (e: Throwable) {}   // ปิดตัวเล่นอาจช้า ไม่ให้จอค้าง
            for (x in listOf<() -> Unit>({ v?.stop() }, { v?.vlcVout?.detachViews() }, { v?.release() }, { m?.release() }, { f?.close() })) try { x() } catch (e: Throwable) { Log.w("FT_VID", e) }; s?.release(); ui.post { t?.release() } }.start()
    }
}
