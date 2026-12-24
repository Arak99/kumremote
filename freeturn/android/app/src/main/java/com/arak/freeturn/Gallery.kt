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

/** ตารางรูปในเครื่อง: แตะรูปหนึ่งทีแล้วเปิดเลย ไม่ต้องติ๊ก ไม่ต้องกดเสร็จสิ้น */
class Gallery(private val a: Activity, private val onPick: (Uri) -> Unit) {
    class Photo(val id: Long, val album: Long)
    val grid = GridView(a)
    val albums = LinearLayout(a)
    var onLoaded: (Int) -> Unit = {}
    var makeChip: (String, () -> Unit) -> TextView = { _, _ -> TextView(a) }
    var paintChip: (TextView, Boolean) -> Unit = { _, _ -> }
    var allName = ""
    private var all = listOf<Photo>(); private var shown = listOf<Photo>()
    private var names = listOf<Pair<Long, String>>()
    private var album = 0L                      // 0 = ทุกรูป
    private val ui = Handler(Looper.getMainLooper())
    private val lister = Executors.newSingleThreadExecutor()
    private val pool = Executors.newFixedThreadPool(4)
    private val cache = object : LruCache<Long, Bitmap>(48 shl 20) { override fun sizeOf(k: Long, v: Bitmap) = v.byteCount }
    private val gap = (3 * a.resources.displayMetrics.density).toInt()
    private val cell = (112 * a.resources.displayMetrics.density).toInt()
    var blank = 0x22808080

    private val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(i: Int) = shown[i]
        override fun getItemId(i: Int) = shown[i].id
        override fun hasStableIds() = true
        override fun getView(i: Int, old: View?, p: ViewGroup): View {
            val v = old as? ImageView ?: object : ImageView(a) { override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, w) }.apply { scaleType = ImageView.ScaleType.CENTER_CROP }
            val id = shown[i].id; v.tag = id; v.setBackgroundColor(blank)
            v.contentDescription = "${i + 1}"
            val hit = cache.get(id); v.setImageBitmap(hit)
            if (hit == null) pool.execute {
                if (v.tag != id) return@execute       // เลื่อนผ่านไปแล้ว ไม่ต้องโหลด
                val b = thumb(id) ?: return@execute
                cache.put(id, b); ui.post { if (v.tag == id) v.setImageBitmap(b) }
            }
            return v
        }
    }

    init {
        grid.numColumns = GridView.AUTO_FIT; grid.columnWidth = cell; grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.horizontalSpacing = gap; grid.verticalSpacing = gap; grid.selector = ColorDrawable(0x55FFFFFF); grid.isDrawSelectorOnTop = true
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, i, _ -> onPick(uri(shown[i].id)) }
    }

    private fun uri(id: Long) = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)

    @Suppress("DEPRECATION")
    private fun thumb(id: Long): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= 29) a.contentResolver.loadThumbnail(uri(id), Size(360, 360), null)
        else MediaStore.Images.Thumbnails.getThumbnail(a.contentResolver, id, MediaStore.Images.Thumbnails.MINI_KIND, null)
    } catch (e: Exception) { null }

    /** อ่านรายชื่อรูปใหม่ทุกครั้งที่เปิด (รูปที่เพิ่งถ่ายต้องเห็น) ถ้าไม่มีอะไรเปลี่ยนจะอยู่ที่เดิม */
    fun reload() = lister.execute {
        val l = ArrayList<Photo>(); val n = LinkedHashMap<Long, String>()
        try {
            a.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf("_id", "bucket_id", "bucket_display_name"), null, null, "date_added DESC, _id DESC")?.use { c ->
                while (c.moveToNext()) { val b = c.getLong(1); l += Photo(c.getLong(0), b); if (b !in n) n[b] = c.getString(2) ?: "-" }
            }
        } catch (e: Exception) {}
        ui.post {
            val same = l.size == all.size && l.indices.all { l[it].id == all[it].id }
            if (!same) { all = l; names = n.toList(); if (n[album] == null) album = 0L; filter(true) }
            chips(); onLoaded(l.size)
        }
    }

    private fun filter(top: Boolean) { shown = if (album == 0L) all else all.filter { it.album == album }; adapter.notifyDataSetChanged(); if (top) grid.setSelection(0) }

    fun chips() {
        val want = listOf(0L to allName) + names
        if (albums.childCount != want.size || want.indices.any { albums.getChildAt(it).tag != want[it] }) {
            albums.removeAllViews()
            want.forEach { w -> albums.addView(makeChip(w.second) { if (album != w.first) { album = w.first; filter(true); repaint() } }.apply { tag = w }) }
        }
        repaint()
    }
    fun repaint() { for (i in 0 until albums.childCount) { val t = albums.getChildAt(i) as TextView; paintChip(t, (t.tag as Pair<*, *>).first == album) } }
    fun close() { lister.shutdown(); pool.shutdown() }
}
