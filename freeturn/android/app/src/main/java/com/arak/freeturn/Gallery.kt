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

/** ตารางรูป: แตะรูป = เปิดเลย · แตะวงกลมมุมขวาบน = ติ๊กเข้าชุด 1 2 3 · กดค้างแล้วลาก = ติ๊กหลายไฟล์ · 3 แท็บ: ทุกรูป · เปิดล่าสุด · อัลบั้ม */
class Gallery(private val a: Activity, private val sets: Sets, private val face: Typeface, private val thin: Typeface, private val onPick: (Uri) -> Unit, private val onRecent: (Sets.One) -> Unit) {
    class Photo(val id: Long, val album: Long, val date: Long = 0, val video: Boolean = false, val dur: Long = 0, val name: String = "")
    private var vids = setOf<Long>()
    /** กดค้างแล้วลาก = ติ๊กทุกไฟล์ตั้งแต่จุดเริ่มถึงนิ้ว · ที่ติ๊กไว้ก่อนแล้วยังอยู่เสมอ · ลากย้อนกลับ = เลิกติ๊กเฉพาะที่เพิ่งเพิ่ม · ชิดขอบบนล่างเลื่อนเอง */
    inner class Grid : GridView(a) {
        private var from = -1; private var to = -1; private var base = listOf<Long>(); private var fresh = false; private var told = false; private var fx = 0f; private var fy = 0f
        val sweeping get() = from >= 0
        fun begin(i: Int): Boolean { if (inRecent || i !in shown.indices) return false; from = i; to = -1; base = ArrayList(picked); fresh = true; told = false; parent?.requestDisallowInterceptTouchEvent(true); reach(i); return true }
        private fun reach(i: Int) { if (i == to || i !in shown.indices || from !in shown.indices) return; to = i
            val add = (if (i >= from) from..i else from downTo i).map { shown[it].id }.filter { it !in base }; val room = MAX - base.size
            picked.clear(); picked += base; picked += add.take(room); if (add.size > room && !told) { told = true; onFull() }; remark(); onChange() }
        private fun follow() { val y = fy.coerceIn(1f, maxOf(1f, height - 2f)); val i = pointToPosition(fx.coerceIn(1f, maxOf(1f, width - 2f)).toInt(), y.toInt()); if (i != AdapterView.INVALID_POSITION) reach(i) }
        private val roll = object : Runnable { override fun run() { if (!sweeping) return; val e = 56 * den; val v = if (fy < e) fy - e else if (fy > height - e) fy - height + e else 0f
            if (v != 0f) { scrollListBy((v.coerceIn(-e, e) * .22f).toInt()); follow() }; postOnAnimation(this) } }
        private fun finish() { from = -1; to = -1; removeCallbacks(roll) }
        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            if (!sweeping) return super.dispatchTouchEvent(e)
            if (fresh) { fresh = false; val c = MotionEvent.obtain(e); c.action = MotionEvent.ACTION_CANCEL; super.dispatchTouchEvent(c); c.recycle(); fx = e.x; fy = e.y; postOnAnimation(roll) }
            when (e.actionMasked) { MotionEvent.ACTION_MOVE -> { fx = e.x; fy = e.y; follow() }; MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> finish(); MotionEvent.ACTION_DOWN -> { finish(); return super.dispatchTouchEvent(e) } }
            return true
        }
        override fun onDetachedFromWindow() { finish(); super.onDetachedFromWindow() }
    }
    val grid = Grid()
    /** หน้ารวมอัลบั้ม: รูปปก ชื่อ จำนวน */
    val albumGrid = ListView(a)
    class Album(val id: Long, val name: String, var n: Int, val covers: ArrayList<Long>) { var v = 0; val coversP = ArrayList<Long>(); val coversV = ArrayList<Long>() }
    private val sp = a.getSharedPreferences("freeturn", Activity.MODE_PRIVATE)
    var ink = -1; var soft = -1
    var onChange: () -> Unit = {}
    var onFull: () -> Unit = {}
    var countName: (Int, Int) -> String = { p, _ -> "$p" }; var videoName = ""; var tickName: (Int, Int) -> String = { _, _ -> "" }; var photoName: (Int, Boolean) -> String = { _, _ -> "" }
    private var all = listOf<Photo>(); private var shown = listOf<Photo>(); private var recent = listOf<Sets.One>(); private var recSig = listOf<List<Any>>(); private var recAll = listOf<Sets.One>()
    /** ตัวกรอง: 0 ทุกชนิด · 1 เฉพาะรูป · 2 เฉพาะวิดีโอ */
    var kind = 0; private set
    fun only(k: Int) { if (k == kind) return; kind = k; refresh(true); onChange() }
    fun count(al: Album) = when (kind) { 1 -> if (al.n > 0) countName(al.n, 0) else ""; 2 -> if (al.v > 0) countName(0, al.v) else ""; else -> countName(al.n, al.v) }
    private var list = listOf<Album>(); private val seen get() = when (kind) { 1 -> list.filter { it.n > 0 }; 2 -> list.filter { it.v > 0 }; else -> list }; private var albums = listOf<Album>()
    /** 0 ทุกรูป · 1 เปิดล่าสุด · 2 อัลบั้ม (inside = เข้าไปในอัลบั้มไหน) */
    var tab = sp.getInt("tab", 0).coerceIn(0, 2); private set
    private var inside = sp.getLong("album", NONE)
    val album get() = if (tab == 2) list.firstOrNull { it.id == inside } else null
    val inAlbums get() = tab == 2 && album == null
    val picked = ArrayList<Long>()
    val inRecent get() = tab == 1
    val size get() = if (inRecent) recent.size else if (inAlbums) albums.size else shown.size
    private val cells get() = if (inRecent) recent.size else shown.size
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
            p.style = Paint.Style.FILL; p.color = if (n > 0) MAIN else 0x99000000.toInt(); c.drawCircle(x, y, r, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f * den; p.color = 0x59000000; c.drawCircle(x, y, r + 1.3f * den, p); p.strokeWidth = 1.8f * den; p.color = -1; c.drawCircle(x, y, r, p)
            if (n > 0) { p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.typeface = face; p.textSize = 14 * den; c.drawText("$n", x, y + 5 * den, p) }
        }
    }
    inner class Cell : FrameLayout(a) {
        val img = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        val tick = Tick().apply { isFocusable = false; setOnClickListener { toggle(this@Cell.tag as Long) }; setOnLongClickListener { grid.begin(grid.getPositionForView(this@Cell)) } }
        val badge = TextView(a).apply { setTextColor(-1); textSize = 14f; typeface = face; includeFontPadding = false; setBackgroundColor(0xA6000000.toInt()); val h = (7 * den).toInt(); val v = (5 * den).toInt(); setPadding(h, v, h, v) }
        /** ไม่มีรูปย่อ: ขึ้นไอคอนรูปแทนช่องว่าง */
        fun miss(on: Boolean, video: Boolean = false) { img.scaleType = if (on) ImageView.ScaleType.CENTER else ImageView.ScaleType.CENTER_CROP; if (on) img.setImageDrawable(a.getDrawable(if (video) R.drawable.ic_film else R.drawable.ic_open)!!.mutate().apply { setTint(0xFF868E96.toInt()) }) }
        private val edge = Paint().apply { style = Paint.Style.STROKE; color = MAIN; strokeWidth = 6 * den }
        init {
            addView(img, LayoutParams(-1, -1)); addView(badge, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START))
            addView(tick, LayoutParams((50 * den).toInt(), (50 * den).toInt(), Gravity.TOP or Gravity.END))
        }
        override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w), MeasureSpec.EXACTLY))
        override fun dispatchDraw(c: Canvas) { super.dispatchDraw(c); if (tick.visibility == VISIBLE && tick.n > 0) c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), edge) }
        override fun hasOverlappingRendering() = false
    }

    private val adapter: BaseAdapter = object : BaseAdapter() {
        override fun getCount() = cells
        override fun getItem(i: Int): Any = if (inRecent) recent[i] else shown[i]
        override fun getItemId(i: Int) = if (inRecent) recent[i].time else shown[i].id
        override fun hasStableIds() = true
        override fun getView(i: Int, old: View?, p: ViewGroup): View {
            val v = old as? Cell ?: Cell()
            val key: Any = if (inRecent) "r${recent[i].dir.name}/${recent[i].stamp}" else shown[i].id
            v.tag = key; v.setBackgroundColor(blank)
            if (inRecent) { v.tick.visibility = View.GONE; v.badge.visibility = View.VISIBLE; v.badge.text = countName(recent[i].n - recent[i].vids, recent[i].vids) }
            else { val p = shown[i]; v.tick.visibility = View.VISIBLE; v.badge.visibility = if (p.video) View.VISIBLE else View.GONE; if (p.video) v.badge.text = if (p.dur > 0) "▶ " + Videos.time(p.dur) else videoName; mark(v, i) }
            v.contentDescription = photoName(i + 1, !inRecent && shown[i].video) + if (inRecent) " " + countName(recent[i].n - recent[i].vids, recent[i].vids) else ""
            val hit = cache.get(key); v.miss(false); v.img.setImageBitmap(hit)
            if (hit == null) { val one = if (inRecent) recent[i] else null
                try { pool.execute {
                    if (v.tag != key) return@execute       // เลื่อนผ่านไปแล้ว ไม่ต้องโหลด
                    val b = if (one != null) old(one) else thumb(key as Long)
                    if (b != null) cache.put(key, b)
                    ui.post { if (v.tag == key) { if (b != null) v.img.setImageBitmap(b) else { v.miss(true, key is Long && key in vids); shown.getOrNull(i)?.let { if (!inRecent && it.id == key && it.video && it.name != "") v.badge.text = it.name } } } }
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
        grid.horizontalSpacing = gap; grid.verticalSpacing = gap; grid.selector = android.graphics.drawable.StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(0x55FFFFFF)); addState(intArrayOf(), ColorDrawable(0)) }; grid.isDrawSelectorOnTop = true
        grid.adapter = adapter
        grid.setOnItemLongClickListener { _, _, i, _ -> grid.begin(i) }
        grid.setOnItemClickListener { _, _, i, _ -> if (inRecent) recent.getOrNull(i)?.let(onRecent) else shown.getOrNull(i)?.let { onPick(uri(it.id)) } }
    }

    private fun uri(id: Long) = ContentUris.withAppendedId(if (id in vids) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
    private fun old(s: Sets.One): Bitmap? = try { Photos.decode(if (s.thumb.exists()) s.thumb else s.file(0), 360) } catch (e: Throwable) { null }

    @Suppress("DEPRECATION")
    private fun thumb(id: Long): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= 29) a.contentResolver.loadThumbnail(uri(id), Size(360, 360), null)
        else if (id in vids) MediaStore.Video.Thumbnails.getThumbnail(a.contentResolver, id, MediaStore.Video.Thumbnails.MINI_KIND, null)
        else MediaStore.Images.Thumbnails.getThumbnail(a.contentResolver, id, MediaStore.Images.Thumbnails.MINI_KIND, null)
    } catch (e: Throwable) { null } ?: if (id in vids) null else Photos.small(a, uri(id))   // บางชนิดเครื่องไม่ทำรูปย่อให้ ย่อเอง

    /** อ่านรายชื่อรูปใหม่ทุกครั้งที่เปิด มีรูปใหม่เข้ามาก็ยังอยู่ที่เดิม ไม่เด้งขึ้นบน */
    fun reload() { try { lister.execute {
        val l = ArrayList<Photo>(); val n = LinkedHashMap<Long, Album>(); var ok = true
        try {
            val name = HashMap<Long, String>()
            for (v in listOf(false, true)) a.contentResolver.query(if (v) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf("_id", "bucket_id", "bucket_display_name", "date_added") + if (v) arrayOf("duration", "_display_name") else emptyArray(), null, null, null)?.use { c ->
                while (c.moveToNext()) { val b = c.getLong(1); l += Photo(c.getLong(0), b, c.getLong(3), v, if (v) c.getLong(4) else 0, if (v) c.getString(5) ?: "" else ""); if (b !in name) name[b] = c.getString(2) ?: "-" }
            }
            l.sortWith(compareByDescending<Photo> { it.date }.thenByDescending { it.id })
            for (p in l) n.getOrPut(p.album) { Album(p.album, name[p.album] ?: "-", 0, ArrayList()) }.let { if (p.video) it.v++ else it.n++; if (it.covers.size < 8) it.covers += p.id; val q = if (p.video) it.coversV else it.coversP; if (q.size < 8) q += p.id }
        } catch (e: Exception) { ok = false }
        val rec = sets.all(); fun sig(o: Sets.One) = listOf(o.dir.name, o.stamp, o.ids, o.vids, o.at, o.locked, o.poses, o.times, o.lights); val now = rec.map(::sig)
        ui.post {
            val sameR = now == recSig; recSig = now; recAll = rec
            val same = !ok || loaded && l.size == all.size && l.indices.all { val x = l[it]; val y = all[it]; x.id == y.id && x.album == y.album && x.date == y.date && x.dur == y.dur }
            if (!same) { all = l; vids = l.filter { it.video }.mapTo(HashSet()) { it.id }; list = n.values.toList(); val ids = l.mapTo(HashSet()) { it.id }; picked.retainAll(ids) }
            val first = !loaded; loaded = true
            if (first) refresh(true) else if (if (inRecent) !sameR else !same) refresh(false)
            onChange()
        }
    } } catch (e: RejectedExecutionException) {} }

    /** top = เริ่มจากบนสุด ไม่งั้นรูปที่เห็นอยู่บนสุดของจอยังอยู่ตรงเดิม */
    private fun refresh(top: Boolean) {
        val pos = grid.firstVisiblePosition; val key = if (inRecent) null else shown.getOrNull(pos)?.id; val off = grid.getChildAt(0)?.top ?: 0
        val was = pos > 0 || off < 0
        val al = album; shown = if (al == null && kind == 0) all else all.filter { (al == null || it.album == al.id) && (kind == 0 || it.video == (kind == 2)) }
        recent = when (kind) { 1 -> recAll.filter { it.n > it.vids }; 2 -> recAll.filter { it.vids > 0 }; else -> recAll }; albums = seen
        grid.visibility = if (inAlbums) View.GONE else View.VISIBLE; albumGrid.visibility = if (inAlbums) View.VISIBLE else View.GONE
        adapter.notifyDataSetChanged(); albumAdapter.notifyDataSetChanged()
        if (top) { grid.setSelection(0); albumGrid.setSelection(0) }
        else if (was && key != null) { val i = shown.indexOfFirst { it.id == key }; if (i >= 0) grid.setSelectionFromTop(i, off) }
    }
    private fun GridView.setSelectionFromTop(i: Int, off: Int) { setSelection(i); post { val c = getChildAt(0); if (c != null) scrollListBy(c.top - off) } }

    fun go(t: Int, al: Long = NONE) {
        if (t == tab && al == inside && t != 2) return
        tab = t; inside = if (t == 2) al else NONE; sp.edit().putInt("tab", tab).putLong("album", inside).apply(); refresh(true); onChange()
    }
    /** ปุ่มย้อนกลับ: อยู่ในอัลบั้ม = กลับไปหน้ารวมอัลบั้ม */
    fun back(): Boolean { if (album == null) return false; go(2); return true }

    inner class AlbumCell : LinearLayout(a) {
        val img = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true }
        val name = TextView(a).apply { typeface = face; includeFontPadding = false; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; textSize = 16f }; val num = TextView(a).apply { typeface = thin; includeFontPadding = false; textSize = 14f }
        fun miss(on: Boolean) { img.scaleType = if (on) ImageView.ScaleType.CENTER else ImageView.ScaleType.CENTER_CROP; if (on) img.setImageDrawable(a.getDrawable(R.drawable.ic_open)!!.mutate().apply { setTint(0xFF868E96.toInt()) }) }
        init { orientation = VERTICAL; val g = (6 * den).toInt(); isFocusable = true; foreground = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33808080), null, android.graphics.drawable.GradientDrawable().apply { setColor(-1); cornerRadius = 12 * den })
            addView(object : FrameLayout(a) { override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec(coverH, MeasureSpec.EXACTLY)) }.apply { addView(img, FrameLayout.LayoutParams(-1, -1)) }, LayoutParams(-1, -2))
            addView(name, LayoutParams(-1, -2).apply { topMargin = g }); addView(num, LayoutParams(-1, -2).apply { topMargin = (2 * den).toInt() }) }
    }
    /** หนึ่งแถวของหน้าอัลบั้ม: รูปปกเริ่มที่ระดับเดียวกันเสมอ แถวสูงเท่าช่องที่ชื่อยาวสุด */
    inner class AlbumRow : LinearLayout(a) { init { isBaselineAligned = false; gravity = Gravity.TOP; descendantFocusability = FOCUS_AFTER_DESCENDANTS }
        override fun onMeasure(w: Int, h: Int) { coverH = ((MeasureSpec.getSize(w) / cols - (12 * den).toInt()) * .86f).toInt(); if (albumGrid.height > 0) coverH = minOf(coverH, maxOf((56 * den).toInt(), (albumGrid.height * .42f).toInt())); super.onMeasure(w, h) } }   // ทุกปกสูงเท่ากันพอดี จอเตี้ย (แนวนอน) ปกเตี้ยลงให้เห็นว่ามีแถวถัดไป
    private var cols = 3; private var coverH = 0
    private val albumAdapter: BaseAdapter = object : BaseAdapter() {
        override fun getCount() = (albums.size + cols - 1) / cols
        override fun getItem(i: Int) = i
        override fun getItemId(i: Int) = i.toLong()
        override fun areAllItemsEnabled() = false
        override fun isEnabled(i: Int) = false      // กดที่ช่อง ไม่ใช่ทั้งแถว
        override fun getView(i: Int, old: View?, p: ViewGroup): View {
            val row = (old as? AlbumRow)?.takeIf { it.childCount == cols } ?: AlbumRow().apply { val g = (6 * den).toInt()
                for (k in 0 until cols) addView(AlbumCell(), LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = g; rightMargin = g }) }
            for (k in 0 until cols) { val v = row.getChildAt(k) as AlbumCell; val al = albums.getOrNull(i * cols + k); v.visibility = if (al == null) View.INVISIBLE else View.VISIBLE; if (al != null) fill(v, al) else v.tag = null }
            return row
        }
    }
    private fun fill(v: AlbumCell, al: Album) {
        val covers = when (kind) { 1 -> al.coversP; 2 -> al.coversV; else -> al.covers }; val key: Any = covers[0]
        v.tag = key; v.img.background = android.graphics.drawable.GradientDrawable().apply { setColor(blank); cornerRadius = 12 * den }
        v.name.text = al.name; v.name.setTextColor(ink); v.num.text = count(al); v.num.setTextColor(soft); v.contentDescription = "${al.name} ${count(al)}"
        v.setOnClickListener { go(2, al.id) }
        val hit = cache.get(key) ?: cache.get("c$key"); v.miss(false); v.img.setImageBitmap(hit)
        if (hit == null) try { pool.execute { if (v.tag != key) return@execute
            var b: Bitmap? = null; var of: Any = key; for (id in covers) { b = thumb(id); of = id; if (b != null) break }     // รูปล่าสุดเปิดไม่ได้ ใช้รูปถัดไปเป็นปก
            if (b != null) cache.put(if (of == key) key else "c$key", b)   // ปกแทนเก็บคนละชื่อ ไม่งั้นไปโผล่เป็นรูปผิดใบในตาราง
            ui.post { if (v.tag == key) { if (b != null) v.img.setImageBitmap(b) else v.miss(true) } } } } catch (e: RejectedExecutionException) {}
    }
    init {
        val s = (12 * den).toInt()
        albumGrid.divider = ColorDrawable(0); albumGrid.dividerHeight = (16 * den).toInt(); albumGrid.selector = ColorDrawable(0)
        albumGrid.setPadding(s, 0, s, s); albumGrid.clipToPadding = false; albumGrid.adapter = albumAdapter; albumGrid.visibility = View.GONE
        albumGrid.addOnLayoutChangeListener { v, l, _, r, _, _, _, _, _ -> val c = maxOf(3, ((r - l) / (124 * den)).toInt()); if (c != cols) { val first = (v as ListView).firstVisiblePosition * cols; cols = c; v.post { albumAdapter.notifyDataSetChanged(); v.setSelection(first / c) } } }
    }
    /** สลับภาษาหรือสี: วาดช่องที่เห็นใหม่ ตำแหน่งเดิม */
    fun words() { adapter.notifyDataSetChanged(); albumAdapter.notifyDataSetChanged() }
    fun close() { lister.shutdown(); pool.shutdownNow() }
    companion object { const val NONE = Long.MIN_VALUE; const val MAX = 12; const val MAIN = 0xFF3B5BDB.toInt() }
}
