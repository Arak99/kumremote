// Sabaijai v2.49 — เพลงตามโทน: เปิดรายการเพลงที่ผู้ช่วยเลือก (ค้นยืนยันทุกเพลงว่ามีจริงก่อนใส่คิว)
// + เพลงถัดไปอยู่แนวเดิม (ให้ Gemini คัดเพลงที่เกี่ยวข้อง + เสนอเพลงจริงที่เข้าโทน) + จำเพลงที่กดข้ามเร็ว
package com.arak.sabaijai

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.arak.sabaijai.yt.Track
import com.arak.sabaijai.yt.Yt
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.Future

object Songs {
    private val h = Handler(Looper.getMainLooper())
    private val pool = Executors.newFixedThreadPool(4)
    private fun log(s: String) = android.util.Log.i("SBJ_SONGS", s)
    fun label(t: Track) = t.title + if (t.artist.isNotEmpty()) " - " + t.artist else ""

    /** ค้นเพลงเดียว → เพลงที่เจอ (ตรงชื่อที่สุดใน 5 อันดับแรก) หรือ null */
    fun find(title: String, artist: String): Track? {
        val list = try { Yt.search("$title $artist".trim()) } catch (e: Exception) { emptyList() }
        if (list.isEmpty()) return null
        val want = title.lowercase().replace(Regex("\\s+"), "")
        return list.take(5).firstOrNull { it.title.lowercase().replace(Regex("\\s+"), "").contains(want.take(12)) } ?: list[0]
    }

    /**
     * เปิดรายการเพลง: เพลงแรกที่ค้นเจอเล่นทันที ที่เหลือค้นพร้อมกันแล้วต่อท้ายคิวตามลำดับ
     * done(ผล) เรียกเมื่อเพลงแรกเริ่มเล่น / เล่นไม่ได้ (ไม่เกิน ~15 วิ)
     */
    fun play(ctx: Context, songs: List<Pair<String, String>>, mood: String, done: (JSONObject) -> Unit) {
        val st = Store(ctx)
        if (mood.isNotEmpty()) st.mood = mood
        Thread {
            Yt.init(ctx)
            var first: Track? = null; var idx = 0; val missing = JSONArray()
            while (first == null && idx < songs.size && idx < 4) { val (t, a) = songs[idx]; first = find(t, a); if (first == null) missing.put("$t - $a"); idx++ }
            val f = first
            if (f == null) { done(JSONObject().put("ok", false).put("error", "not_found").put("not_found", missing)); return@Thread }
            val rest: List<Future<Track?>> = songs.drop(idx).take(14).map { (t, a) -> pool.submit<Track?> { find(t, a) } }
            h.post {
                PlayerService.lastError = null
                Music.play(ctx, f, emptyList()) { ok ->
                    if (!ok) { done(JSONObject().put("ok", false).put("error", "player_not_ready")); return@play }
                    st.nowTitle = f.title; st.nowWhere = "phone"; st.nowApp = MainActivity.APP
                    Player.cancel(ctx)
                    // ต่อท้ายคิว (ตามลำดับที่ผู้ช่วยเลือก ไม่ซ้ำ)
                    Thread {
                        val seen = mutableSetOf(f.id); val add = mutableListOf<Track>()
                        for (fu in rest) { val t = try { fu.get() } catch (_: Exception) { null } ?: continue; if (seen.add(t.id)) add += t }
                        if (add.isNotEmpty()) h.post { Music.ctl?.addMediaItems(add.map { PlayerService.item(it) }) }
                        log("queued ${add.size} more")
                    }.start()
                    waitStart(ctx, f, System.currentTimeMillis(), done, songs.size - missing.length())
                }
            }
        }.start()
    }
    private fun waitStart(ctx: Context, f: Track, t0: Long, done: (JSONObject) -> Unit, n: Int) {
        when {
            // v2.58 เปิดระหว่างคุย → พักเพลงไว้ เล่นทันทีที่คุยจบ (ไม่ให้เพลงดังเข้าไมค์)
            Music.playing() -> { val parked = Quiet.holding; Quiet.parkNewSong(); done(JSONObject().put("ok", true).put("playing", label(f)).put("queued", n - 1).put("where", "phone").also { if (parked) it.put("note", "Starts right after this conversation ends.") }) }
            PlayerService.lastError != null || System.currentTimeMillis() - t0 > 15000 -> {
                // เล่นในสบายใจไม่ได้ (เช่น YouTube ขอยืนยันว่าไม่ใช่บอท) → เปิด YouTube Music แทน
                Music.ctl?.run { stop(); clearMediaItems() }
                val app = Player.play(ctx, f.id, label(f))
                Store(ctx).apply { nowTitle = f.title; nowApp = app ?: "" }
                done(JSONObject().put("ok", app != null).put("playing", label(f)).put("where", "phone")
                    .put("note", if (app != null) "Couldn't play inside Sabaijai, so it was opened in $app (only this one song, no queue)." else "Couldn't play it."))
            }
            else -> h.postDelayed({ waitStart(ctx, f, t0, done, n) }, 300)
        }
    }

    /** ใกล้หมดคิว → หาเพลงต่อที่อยู่โทนเดิม (เรียกจากเธรดเบื้องหลัง) — ว่าง = ใช้เพลงที่เกี่ยวข้องแบบเดิม */
    fun more(ctx: Context, played: List<Track>, related: List<Track>, have: Set<String>): List<Track> {
        val st = Store(ctx)
        val cand = related.filter { it.id !in have }.take(20)
        if (st.aiTopic().isEmpty()) return cand.take(6)
        val skips = st.skips
        val r = try { Net.songs(st.aiTopic(), st.mood, played.takeLast(4).map { label(it) }, cand.map { label(it) }, skips, 8, st.lang == "en") } catch (e: Exception) { log("songs: $e"); null }
            ?: return cand.filter { c -> skips.none { s -> s.equals(label(c), true) } }.take(6)
        val out = mutableListOf<Track>(); val seen = have.toMutableSet()
        val pick = r.optJSONArray("pick") ?: JSONArray()
        for (i in 0 until pick.length()) { val c = cand.getOrNull(pick.optInt(i, -1)) ?: continue; if (seen.add(c.id)) out += c }
        val sg = r.optJSONArray("songs") ?: JSONArray()
        val fs = (0 until minOf(sg.length(), 8)).map { i -> val o = sg.getJSONObject(i); pool.submit<Track?> { find(o.optString("t"), o.optString("a")) } }
        for (fu in fs) { val t = try { fu.get() } catch (_: Exception) { null } ?: continue; if (seen.add(t.id)) out += t }
        log("more: mood=${r.optString("mood")} picked=${pick.length()} new=${out.size}")
        if (r.optString("mood").isNotEmpty() && st.mood.isEmpty()) st.mood = r.optString("mood")
        return out.take(10)
    }

    /** ผู้ใช้กดข้ามเพลงนี้เร็ว (ฟังไม่ถึง 30 วิ) → จำไว้ ไม่เปิดแนวนี้ซ้ำ */
    fun skipped(ctx: Context, label: String) {
        if (label.isBlank()) return
        val st = Store(ctx); st.skips = (st.skips.filter { !it.equals(label, true) } + label)
        log("skip $label")
    }
}
