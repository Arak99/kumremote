package com.arak.fakemusic

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.util.Log

/** ตัวฟังเสียงปลอม (เครื่องจำลองเท่านั้น): ทำตามบท fake_script ทีละรอบ เช่น "T,T,T,R:เบาลง"
 *  T = เงียบ 2 วิแล้วปิดเอง (เหมือนตัวฟังของ Google ที่ตัดไมค์เมื่อไม่ได้ยินเสียง) · R:<คำ> = ได้ยินคำนั้น */
class FakeRecognizer : RecognitionService() {
    private val h = Handler(Looper.getMainLooper())
    private var job: Runnable? = null
    private fun log(s: String) = Log.i("FAKEREC", s)
    override fun onStartListening(i: Intent, cb: Callback) {
        cancelJob()
        val script = i.getStringExtra("fake_script").orEmpty().ifEmpty { "T,T,T,R:เบาลง" }
        val round = i.getIntExtra("fake_round", 0)
        val step = script.split(',').getOrElse(round) { "T" }
        log("start round=$round step=$step")
        cb.readyForSpeech(Bundle())
        val r = Runnable {
            job = null
            if (step.startsWith("R:")) {
                val w = step.substring(2)
                cb.beginningOfSpeech()
                cb.partialResults(Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(w)) })
                cb.endOfSpeech()
                cb.results(Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(w)) })
                log("result $w")
            } else { cb.error(SpeechRecognizer.ERROR_SPEECH_TIMEOUT); log("timeout") }
        }
        job = r; h.postDelayed(r, if (step.startsWith("R:")) 1200L else 2000L)
    }
    private fun cancelJob() { job?.let { h.removeCallbacks(it) }; job = null }
    override fun onCancel(cb: Callback) { cancelJob(); log("cancel") }
    override fun onStopListening(cb: Callback) { log("stop") }
}
