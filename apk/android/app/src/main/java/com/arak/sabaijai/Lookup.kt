// Sabaijai v3.0 — หาข้อมูลสดจากแหล่งฟรี ไม่ต้องมีกุญแจ: ข่าว/ราคา (Google News RSS) · ความรู้ (Wikipedia) — เรียกจากเธรดเบื้องหลัง
package com.arak.sabaijai

import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

object Lookup {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun un(s: String) = s.replace(Regex("<!\\[CDATA\\[(.*?)]]>", RegexOption.DOT_MATCHES_ALL), "$1").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&").trim()

    /** แยกหัวข้อข่าวจาก RSS → [(หัวข้อ, แหล่ง, เวลา)] */
    fun parseRss(xml: String, max: Int): List<Triple<String, String, String>> =
        Regex("<item>(.*?)</item>", RegexOption.DOT_MATCHES_ALL).findAll(xml).take(max).map { m ->
            val b = m.groupValues[1]
            fun tag(n: String) = Regex("<$n(?: [^>]*)?>(.*?)</$n>", RegexOption.DOT_MATCHES_ALL).find(b)?.groupValues?.get(1)?.let { un(it) } ?: ""
            Triple(tag("title"), tag("source"), tag("pubDate"))
        }.filter { it.first.isNotEmpty() }.toList()

    fun news(q: String, en: Boolean): JSONObject = try {
        val loc = if (en) "hl=en&gl=TH&ceid=TH:en" else "hl=th&gl=TH&ceid=TH:th"
        val url = if (q.isBlank()) "https://news.google.com/rss?$loc" else "https://news.google.com/rss/search?q=${enc("$q when:7d")}&$loc"
        val l = parseRss(Net.get(url, 12000), 8)
        if (l.isEmpty()) JSONObject().put("ok", false).put("error", "no recent news found for this — say so, do not guess")
        else JSONObject().put("ok", true).put("headlines", JSONArray().also { a -> l.forEach { a.put(JSONObject().put("title", it.first).put("source", it.second).put("time", it.third)) } })
            .put("note", "These are headlines only. Say which source and how recent. Prices in headlines are as of that time.")
    } catch (e: Exception) { JSONObject().put("ok", false).put("error", "news service unreachable") }

    fun wiki(q: String, en: Boolean): JSONObject {
        for (lang in if (en) listOf("en") else listOf("th", "en")) {
            try {
                val j = JSONObject(Net.get("https://$lang.wikipedia.org/w/api.php?action=query&format=json&generator=search&gsrlimit=3&gsrsearch=${enc(q)}&prop=extracts&exintro=1&explaintext=1&exlimit=3&exchars=900", 12000,
                    mapOf("User-Agent" to "Sabaijai/${Proto.VERSION} (https://arak99.github.io/kumremote/)")))
                val ps = j.optJSONObject("query")?.optJSONObject("pages") ?: continue
                val a = JSONArray()
                ps.keys().asSequence().map { ps.getJSONObject(it) }.sortedBy { it.optInt("index") }.forEach { val x = it.optString("extract"); if (x.isNotBlank()) a.put(JSONObject().put("title", it.optString("title")).put("text", x)) }
                if (a.length() > 0) return JSONObject().put("ok", true).put("source", "Wikipedia ($lang)").put("results", a)
            } catch (e: Exception) { Live.log("wiki $lang: $e") }
        }
        return JSONObject().put("ok", false).put("error", "nothing found — answer from your own knowledge and say it is not checked")
    }
}
