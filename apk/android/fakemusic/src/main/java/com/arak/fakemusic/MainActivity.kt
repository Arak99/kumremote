package com.arak.fakemusic

import android.app.Activity
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.util.Log
import android.widget.TextView

/** YouTube Music ปลอม: เล่นเสียงเงียบให้ระบบเห็นว่ามีเพลงเล่นอยู่ + MediaSession รับปุ่มหยุด/เล่น/ต่อไป/ก่อนหน้า */
class MainActivity : Activity() {
    companion object {
        var track: AudioTrack? = null; var session: MediaSession? = null
        fun log(s: String) = Log.i("FAKEMUSIC", s)
    }
    private lateinit var tv: TextView
    override fun onCreate(b: Bundle?) { super.onCreate(b); tv = TextView(this).apply { textSize = 22f }; setContentView(tv); handle(intent) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); handle(i) }
    private fun handle(i: Intent) {
        val what = i.data?.toString() ?: ("search:" + i.getStringExtra("query"))
        log("OPEN $what"); tv.text = "FAKE YT MUSIC\n$what"
        ensure(); play()
    }
    private fun ensure() {
        if (session == null) {
            session = MediaSession(this, "fake").apply {
                setCallback(object : MediaSession.Callback() {
                    override fun onPlay() { log("KEY play"); play() }
                    override fun onPause() { log("KEY pause"); pause() }
                    override fun onSkipToNext() { log("KEY next") }
                    override fun onSkipToPrevious() { log("KEY prev") }
                })
                isActive = true
            }
        }
        if (track == null) {
            val sr = 22050
            val min = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(sr).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(min * 4).build()
            Thread {   // ส่งเสียงเบามากๆ ไม่หยุด (หยุดชั่วคราว = write ค้างรอเอง)
                val buf = ShortArray(sr / 10) { ((it % 40) - 20).toShort() }
                while (true) { val t = track ?: break; if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.write(buf, 0, buf.size) else Thread.sleep(50) }
            }.start()
        }
    }
    private fun play() { track?.play(); log("STATE playing"); session?.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS).setState(PlaybackState.STATE_PLAYING, 0, 1f).build()) }
    private fun pause() { track?.pause(); log("STATE paused"); session?.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PLAY).setState(PlaybackState.STATE_PAUSED, 0, 1f).build()) }
}
