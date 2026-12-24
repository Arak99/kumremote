package com.arak.freeturn

import android.app.Activity
import android.content.ContentUris
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.view.*
import android.widget.*
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/** ตารางรูป: แตะรูป = เปิดเลย · แตะวงกลมมุมขวาบน = ติ๊กเข้าชุด 1 2 3 · แท็บ "เปิดล่าสุด" = ชุดที่เคยเปิด */
class Gallery(private val a: Activity, private val sets: Sets, private val face: Typeface, private val onPick: (Uri) -> Unit, private val onRecent: (Sets.One) -> Unit) {
    class Photo(val id: Long, val album: Long)
    val grid = GridView(a)
    val albums = LinearLayout(a)
    var onChange: () -> Unit = {}
    var onFull: () -> Unit = {}
    var makeChip: (String, () -> Unit) -> TextView = { _, _ -> TextView(a) }
    var paintChip: (TextView, Boolean) -> Unit = { _, _ -> }
    var allName = ""; var recentName = ""; var countName: (Int) -> String = { "$it" }; var tickName: (Int, Int) -> String = { _, _ -> "" }; var photoName: (Int) -> String = { "" }
    private var all = listOf<Photo>(); private var shown = listOf<Photo>(); private var recent = listOf<Sets.One>()
    private var names = listOf<Pair<Long, String>>()
    private var album = 0L                      // 0 = ทุกรูป, RECENT = เปิดล่าสุด
    val picked = ArrayList<Long>()
    val inRecent get() = album == RECENT
    val size get() = if (inRecent) recent.size else shown.size
    var loaded = false; private set
    private val ui = Handler(Looper.getMainLooper())
    private val lister = Executors.newSingleThreadExecutor()
    private val pool = Executors.newFixedThreadPool(4)
    private val cache = object : LruCache<Any, Bitmap>(48 shl 20) { override fun sizeOf(k: Any, v: Bitmap) = v.byteCount }
    private val den = a.resources.displayMetrics.density
    var blank = 0x22808080

    /** วงกลมติ๊ก: ที่แตะ 48dp ใหญ่กว่าวงที่เห็น จะได้ไม่ต้องเล็ง */
    inner class Tick : View(a) {
        var n = 0; set(v) { field = v; invalidate() }
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: Canvas) {
            val x = width - 19 * den; val y = 19 * den; val r = 12.5f * den
            p.style = Paint.Style.FILL; p.color = if (n > 0) MAIN else 0x66000000; c.drawCircle(x, y, r, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.8f * den; p.color = -1; c.drawCircle(x, y, r, p)
            if (n > 0) { p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.typeface = face; p.textSize = 14 * den; c.drawText("$n", x, y + 5 * den, p) }
        }
    }
    inner class Cell : FrameLayout(a) {
        val img = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        val tick = Tick().apply { isFocusable = false; setOnClickListener { toggle(this@Cell.tag as Long) } }
        val badge = TextView(a).apply { setTextColor(-1); textSize = 12f; typeface = face; includeFontPadding = false; setBackgroundColor(0xA6000000.toInt()); val h = (7 * den).toInt(); val v = (5 * den).toInt(); setPadding(h, v, h, v) }
        /** ไม่มีรูปย่อ: ขึ้นไอคอนรูปแทนช่องว่าง */
        fun miss(on: Boolean) { img.scaleType = if (on) ImageView.ScaleType.CENTER else ImageView.ScaleType.CENTER_CROP; if (on) img.setImageDrawable(a.getDrawable(R.drawable.ic_open)!!.mutate().apply { setTint(0xFF868E96.toInt()) }) }
        private val edge = Paint().apply { style = Paint.Style.STROKE; color = MAIN; strokeWidth = 6 * den }
        init {
            addView(img, LayoutParams(-1, -1)); addView(badge, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START))
            addView(tick, LayoutParams((50 * den).toInt(), (50 * den).toInt(), Gravity.TOP or Gravity.END))
        }
        override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w), MeasureSpec.EXACTLY))
        override fun dispatchDraw(c: Canvas) { super.dispatchDraw(c); if (tick.visibility == VISIBLE && tick.n > 0) c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), edge) }
        override fun hasOverlappingRendering() = false
    }

    private val adapter = object : BaseAdapter() {
        override fun getCount() = size
        override fun getItem(i: Int): Any = if (inRecent) recent[i] else shown[i]
        override fun getItemId(i: Int) = if (inRecent) recent[i].time else shown[i].id
        override fun hasStableIds() = true
        override fun getView(i: Int, old: View?, p: ViewGroup): View {
            val v = old as? Cell ?: Cell()
            val key: Any = if (inRecent) "r" + recent[i].dir.name else shown[i].id
            v.tag = key; v.setBackgroundColor(blank)
            if (inRecent) { v.tick.visibility = View.GONE; v.badge.visibility = View.VISIBLE; v.badge.text = countName(recent[i].n) }
            else { v.tick.visibility = View.VISIBLE; v.badge.visibility = View.GONE; mark(v, i) }
            v.contentDescription = photoName(i + 1) + if (inRecent) " " + countName(recent[i].n) else ""
            val hit = cache.get(key); v.miss(false); v.img.setImageBitmap(hit)
            if (hit == null) { val one = if (inRecent) recent[i] else null
                try { pool.execute {
                    if (v.tag != key) return@execute       // เลื่อนผ่านไปแล้ว ไม่ต้องโหลด
                    val b = if (one != null) old(one) else thumb(key as Long)
                    if (b != null) cache.put(key, b)
                    ui.post { if (v.tag == key) { if (b != null) v.img.setImageBitmap(b) else v.miss(true) } }
                } } catch (e: RejectedExecutionException) {} }
            return v
        }
    }
    private fun mark(v: Cell, i: Int) { v.tick.n = picked.indexOf(shown[i].id) + 1; v.tick.contentDescription = tickName(i + 1, v.tick.n); v.invalidate() }
    /** เปลี่ยนเฉพาะเลขบนช่องที่เห็น ตารางไม่กระพริบ */
    private fun remark() { if (!inRecent) for (k in 0 until grid.childCount) { val i = grid.firstVisiblePosition + k; if (i < shown.size) mark(grid.getChildAt(k) as Cell, i) } }

    private fun toggle(id: Long) {
        if (!picked.remove(id)) { if (picked.size >= MAX) { onFull(); return }; picked += id }
        remark(); onChange()
    }
    fun unpick() { picked.clear(); remark(); onChange() }
    fun uris() = picked.map { uri(it) }

    init {
        val gap = (3 * den).toInt()
        grid.numColumns = GridView.AUTO_FIT; grid.columnWidth = (112 * den).toInt(); grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.horizontalSpacing = gap; grid.verticalSpacing = gap; grid.selector = ColorDrawable(0x55FFFFFF); grid.isDrawSelectorOnTop = true
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, i, _ -> if (inRecent) recent.getOrNull(i)?.let(onRecent) else shown.getOrNull(i)?.let { onPick(uri(it.id)) } }
    }

    private fun uri(id: Long) = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
    private fun old(s: Sets.One): Bitmap? = try { Photos.decode(if (s.thumb.exists()) s.thumb else s.file(0), 360) } catch (e: Throwable) { null }

    @Suppress("DEPRECATION")
    private fun thumb(id: Long): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= 29) a.contentResolver.loadThumbnail(uri(id), Size(360, 360), null)
        else MediaStore.Images.Thumbnails.getThumbnail(a.contentResolver, id, MediaStore.Images.Thumbnails.MINI_KIND, null)
    } catch (e: Throwable) { null } ?: Photos.small(a, uri(id))   // บางชนิดเครื่องไม่ทำรูปย่อให้ ย่อเอง

    /** อ่านรายชื่อรูปใหม่ทุกครั้งที่เปิด (รูปที่เพิ่งถ่ายต้องเห็น) ถ้าไม่มีอะไรเปลี่ยนจะอยู่ที่เดิม */
    fun reload() { try { lister.execute {
        val l = ArrayList<Photo>(); val n = LinkedHashMap<Long, String>(); var ok = true
        try {
            a.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf("_id", "bucket_id", "bucket_display_name"), null, null, "date_added DESC, _id DESC")?.use { c ->
                while (c.moveToNext()) { val b = c.getLong(1); l += Photo(c.getLong(0), b); if (b !in n) n[b] = c.getString(2) ?: "-" }
            }
        } catch (e: Exception) { ok = false }
        val rec = sets.all()
        ui.post {
            val sameR = rec.map { it.dir.name } == recent.map { it.dir.name }; recent = rec
            val same = !ok || l.size == all.size && l.indices.all { l[it].id == all[it].id }
            if (!same) { all = l; names = n.toList(); val ids = l.mapTo(HashSet()) { it.id }; picked.retainAll(ids) }
            val lost = if (inRecent) rec.isEmpty() else album != 0L && names.none { it.first == album }
            if (lost) album = 0L
            if (lost || !loaded || (if (inRecent) !sameR else !same)) filter(true)
            loaded = true; chips(); onChange()
        }
    } } catch (e: RejectedExecutionException) {} }

    private fun filter(top: Boolean) { shown = if (album == 0L) all else all.filter { it.album == album }; adapter.notifyDataSetChanged(); if (top) grid.setSelection(0) }

    fun chips() {
        val want = listOf(0L to allName) + (if (recent.isEmpty()) emptyList() else listOf(RECENT to recentName)) + names
        if (albums.childCount != want.size || want.indices.any { albums.getChildAt(it).tag != want[it] }) {
            albums.removeAllViews()
            want.forEach { w -> albums.addView(makeChip(w.second) { if (album != w.first) { album = w.first; filter(true); repaint(); onChange() } }.apply { tag = w }) }
        }
        repaint()
    }
    fun repaint() { for (i in 0 until albums.childCount) { val t = albums.getChildAt(i) as TextView; val on = (t.tag as Pair<*, *>).first == album; t.isSelected = on; paintChip(t, on) } }
    /** สลับภาษา: เปลี่ยนคำบนช่องที่เห็นอยู่ */
    fun words() { chips(); adapter.notifyDataSetChanged() }
    fun close() { lister.shutdown(); pool.shutdown() }
    companion object { const val RECENT = -9L; const val MAX = 12; const val MAIN = 0xFF3B5BDB.toInt() }
}
