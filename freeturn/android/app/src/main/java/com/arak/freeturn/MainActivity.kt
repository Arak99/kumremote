package com.arak.freeturn

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.*
import android.net.Uri
import android.os.*
import android.view.*
import android.widget.*
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val sp by lazy { getSharedPreferences("freeturn", MODE_PRIVATE) }
    private val work = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private val photo get() = File(filesDir, "photo")
    private val ver by lazy { packageManager.getPackageInfo(packageName, 0).versionName ?: "" }
    private val reg by lazy { Typeface.createFromAsset(assets, "fonts/plexthai_regular.ttf") }
    private val bold by lazy { Typeface.createFromAsset(assets, "fonts/plexthai_semibold.ttf") }

    lateinit var view: PhotoView
    lateinit var openBtn: TextView; lateinit var fitBtn: TextView; lateinit var infoBtn: ImageView
    lateinit var barBtn: ImageView; private lateinit var strip: FrameLayout; private var barOpen = false; private var emptyCanvas = 0
    lateinit var bigBtn: TextView; lateinit var sheet: FrameLayout
    private lateinit var root: FrameLayout; lateinit var bar: LinearLayout; private lateinit var empty: LinearLayout
    private lateinit var emptyTitle: TextView; private lateinit var emptyHint: TextView; private lateinit var note: TextView
    private lateinit var card: LinearLayout; private lateinit var scroll: ScrollView; private lateinit var dot: View
    private lateinit var tTitle: TextView; private lateinit var tHowHead: TextView; private lateinit var tHow: TextView
    private lateinit var tLang: TextView; private lateinit var tLook: TextView; private lateinit var tLogHead: TextView; private lateinit var tLog: TextView
    private lateinit var updBtn: TextView; private lateinit var updMsg: TextView; private lateinit var closeBtn: TextView
    lateinit var langBtns: List<TextView>; lateinit var lookBtns: List<TextView>
    lateinit var pickPage: LinearLayout; lateinit var gallery: Gallery; lateinit var otherBtn: TextView; private lateinit var pickClose: TextView
    private lateinit var pickTitle: TextView; private lateinit var pickEmpty: TextView; private lateinit var partBtn: TextView
    private var job = 0
    private var newer = ""
    private var updState = 0   // 0 ยังไม่ถาม 1 กำลังถาม 2 ล่าสุดแล้ว 3 มีรุ่นใหม่ 4 ถามไม่ได้

    private val th get() = when (sp.getString("lang", "")) { "th" -> true; "en" -> false; else -> resources.configuration.locales[0].language == "th" }
    private val dark get() = when (sp.getString("look", "")) { "light" -> false; "dark" -> true
        else -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES }
    private fun s(t: String, e: String) = if (th) t else e
    private fun dp(v: Number) = (v.toFloat() * resources.displayMetrics.density + .5f).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        build(); paint(); texts()
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        val sent = if (b == null && !fromHistory) sentPhoto(intent) else null
        if (sent != null) open(sent) else if (photo.exists()) reopen() else sync()
        if (System.currentTimeMillis() - sp.getLong("asked", 0) > 86_400_000L) askUpdate(false)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); sentPhoto(i)?.let { closeSheet(); closeGallery(); open(it) } }

    @Suppress("DEPRECATION")
    private fun sentPhoto(i: Intent): Uri? = when (i.action) {
        Intent.ACTION_SEND -> i.getParcelableExtra(Intent.EXTRA_STREAM); Intent.ACTION_VIEW -> i.data; else -> null }

    override fun onPause() { super.onPause(); if (view.bitmap != null) sp.edit().putString("pose", view.pose.save()).apply() }
    override fun onDestroy() { super.onDestroy(); work.shutdown(); gallery.close() }
    override fun onResume() { super.onResume(); if (pickPage.visibility == View.VISIBLE) { if (allPhotos || somePhotos) showGallery() else closeGallery() } }
    override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (f) fullScreen() }
    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); paint(); texts() }
    @Deprecated("") override fun onBackPressed() { if (sheet.visibility == View.VISIBLE) closeSheet() else if (pickPage.visibility == View.VISIBLE) closeGallery() else if (barOpen && view.bitmap != null) setBar(false) else @Suppress("DEPRECATION") super.onBackPressed() }

    @Suppress("DEPRECATION")
    private fun fullScreen() {
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    // ---------- เปิดภาพ ----------
    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private val allPhotos get() = if (Build.VERSION.SDK_INT >= 33) has(IMAGES) else has(Manifest.permission.READ_EXTERNAL_STORAGE)
    private val somePhotos get() = Build.VERSION.SDK_INT >= 34 && has(SELECTED)

    private fun pick() { hush(); if (allPhotos || somePhotos) showGallery() else askPhotos() }

    private fun askPhotos() = requestPermissions(when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(IMAGES, SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(IMAGES)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE) }, 2)

    /** ไม่อนุญาต = ยังเปิดรูปได้ ผ่านหน้าเลือกไฟล์ของมือถือ */
    override fun onRequestPermissionsResult(q: Int, p: Array<out String>, g: IntArray) {
        if (q != 2 || p.isEmpty()) return
        if (allPhotos || somePhotos) showGallery() else pickElsewhere()
    }

    private fun showGallery() {
        partBtn.visibility = if (allPhotos) View.GONE else View.VISIBLE
        pickPage.visibility = View.VISIBLE; gallery.reload()
    }
    fun closeGallery() { pickPage.visibility = View.GONE }

    @Suppress("DEPRECATION")
    private fun pickElsewhere() {
        for (i in listOf(Intent.ACTION_OPEN_DOCUMENT, Intent.ACTION_GET_CONTENT)) try {
            startActivityForResult(Intent(i).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), 1); return } catch (e: ActivityNotFoundException) {}
        say(s("มือถือเครื่องนี้ไม่มีแอปสำหรับเลือกรูป", "This phone has no app for choosing photos"))
    }

    @Deprecated("") override fun onActivityResult(q: Int, r: Int, d: Intent?) { if (q == 1 && r == RESULT_OK) d?.data?.let { closeGallery(); open(it) } }

    fun open(u: Uri) {
        val me = ++job
        val slow = Runnable { if (me == job) say(s("กำลังเปิดภาพ", "Opening the photo"), true) }
        ui.postDelayed(slow, 300)
        work.execute {
            val tmp = File(filesDir, "photo.new")
            val bmp = try {
                contentResolver.openInputStream(u)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                Photos.decode(tmp)
            } catch (e: Throwable) { null }
            if (bmp != null) tmp.renameTo(photo) else tmp.delete()
            ui.post {
                ui.removeCallbacks(slow)
                if (me != job || isDestroyed) return@post
                if (bmp == null) { say(s("เปิดรูปนี้ไม่ได้ ไฟล์อาจเสียหรือยังโหลดมาไม่ครบ\nลองเลือกรูปอื่น", "This photo could not be opened. The file may be damaged or not fully downloaded.\nTry another photo.")); sync(); return@post }
                hush(); sp.edit().putString("pose", "").apply(); view.show(bmp, ""); setBar(false); sync(); firstHint()
            }
        }
    }

    /** เปิดแอปใหม่: ภาพล่าสุดกลับมาท่าเดิม */
    private fun reopen() {
        val me = ++job
        val pose = sp.getString("pose", "") ?: ""
        work.execute {
            val bmp = try { Photos.decode(photo) } catch (e: Throwable) { null }
            ui.post { if (me == job && !isDestroyed) { if (bmp != null) view.show(bmp, pose); sync() } }
        }
    }

    private fun sync() {
        val has = view.bitmap != null
        empty.visibility = if (has) View.GONE else View.VISIBLE
        val v = if (has) View.VISIBLE else View.GONE   // ยังไม่มีรูป: เหลือปุ่มใหญ่กับ ⓘ
        if (openBtn.visibility != v || barBtn.visibility != v) {
            openBtn.visibility = v; fitBtn.visibility = v; barBtn.visibility = v
            root.setBackgroundColor(if (has) MID else emptyCanvas)
            showBar()
        }
        val on = has && !view.pose.isFit
        if (fitBtn.isEnabled != on) { fitBtn.isEnabled = on; fitBtn.alpha = if (on) 1f else .38f }
    }

    /** แถบบน: ไอคอนมุมขวาบนที่เดิมเป็นตัวเปิดและปิด อย่างอื่นไม่ไปยุ่ง */
    private fun setBar(open: Boolean) { barOpen = open; showBar() }
    private fun showBar() {
        val has = barBtn.visibility == View.VISIBLE; val on = barOpen || !has
        bar.visibility = if (on) View.VISIBLE else View.INVISIBLE
        bar.background = if (has) ColorDrawable(if (dark) 0xFF2C2E34.toInt() else 0xFFF1F3F5.toInt()) else null
        bar.elevation = if (has) dp(3).toFloat() else 0f
        (infoBtn.parent as View).layoutParams = ((infoBtn.parent as View).layoutParams as LinearLayout.LayoutParams).apply { rightMargin = if (has) dp(60) else dp(4) }
        paintBarBtn()
        barBtn.contentDescription = if (barOpen) s("ซ่อนแถบปุ่ม", "Hide buttons") else s("แสดงแถบปุ่ม", "Show buttons")
    }
    /** จอแคบหรือตั้งตัวหนังสือใหญ่: ย่อตัวหนังสือในแถบให้พอดี ปุ่มไม่ทับกัน ไม่ตัดคำ */
    private fun squeeze() {
        val room = strip.width - bar.paddingLeft - bar.paddingRight - dp(48 + 60 + 8)
        if (room <= 0) return
        val two = listOf(openBtn, fitBtn); var size = 15f * resources.displayMetrics.scaledDensity; val least = dp(10).toFloat()
        while (true) {
            val pad = if (size >= dp(14)) dp(12) else dp(6)
            for (b in two) { b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size); b.setPadding(pad, 0, pad, 0); b.compoundDrawablePadding = if (pad == dp(12)) dp(8) else dp(5) }
            if (size <= least || two.sumOf { b -> b.measure(0, View.MeasureSpec.makeMeasureSpec(dp(52), View.MeasureSpec.EXACTLY)); b.measuredWidth } <= room) break
            size -= dp(1) / 2f
        }
    }
    /** ตอนซ่อน: แผ่นขาวใสกับไอคอนเข้ม มองเห็นได้ทั้งบนรูปขาวและรูปดำ */
    private fun paintBarBtn() {
        val plate = GradientDrawable().apply { cornerRadius = dp(9).toFloat(); if (!barOpen) { setColor(0x8CFFFFFF.toInt()); setStroke(dp(1), 0x40000000) } }
        barBtn.background = InsetDrawable(plate, dp(6), dp(8), dp(6), dp(8))
        barBtn.imageTintList = ColorStateList.valueOf(if (barOpen && dark) 0xFFF1F3F5.toInt() else 0xE6212529.toInt())
    }
    private fun firstHint() {
        if (sp.getBoolean("hinted", false)) return
        sp.edit().putBoolean("hinted", true).apply()
        say(s("ใช้สองนิ้วหมุน ซูม และเลื่อนรูป\nปุ่มต่างๆ อยู่ที่ไอคอนมุมขวาบน", "Turn, zoom and move with two fingers.\nButtons are under the icon at the top right"))
    }

    private val hushLater = Runnable { hush() }
    private fun hush() { ui.removeCallbacks(hushLater); note.visibility = View.GONE }
    private fun say(t: String, stay: Boolean = false) {
        ui.removeCallbacks(hushLater); note.text = t; note.visibility = View.VISIBLE
        if (!stay) ui.postDelayed(hushLater, 6000)
    }

    // ---------- หน้าจอ ----------
    private fun text(size: Float, f: Typeface = reg) = TextView(this).apply { textSize = size; typeface = f; includeFontPadding = false; setLineSpacing(dp(4).toFloat(), 1f) }
    private fun button(size: Float, press: () -> Unit) = text(size, bold).apply { gravity = Gravity.CENTER; isClickable = true; isFocusable = true; setOnClickListener { press() } }
    private fun round(c: Int, r: Int, ripple: Int = 0): Drawable {
        val g = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }
        if (ripple == 0) return g
        val mask = GradientDrawable().apply { setColor(-1); cornerRadius = dp(r).toFloat() }
        return RippleDrawable(ColorStateList.valueOf(ripple), g, mask)
    }
    private fun lp(w: Int, h: Int, g: Int = Gravity.NO_GRAVITY) = FrameLayout.LayoutParams(w, h, g)
    private fun row(top: Int, w: Int = -1, h: Int = -2) = LinearLayout.LayoutParams(w, h).apply { topMargin = dp(top) }

    private fun build() {
        root = FrameLayout(this)
        view = PhotoView(this)
        view.onPose = { sync() }
        root.addView(view, lp(-1, -1))

        empty = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; visibility = View.GONE }
        emptyTitle = text(22f, bold).apply { gravity = Gravity.CENTER }
        emptyHint = text(15f).apply { gravity = Gravity.CENTER }
        bigBtn = button(18f) { pick() }.apply { setPadding(dp(28), 0, dp(28), 0) }
        empty.addView(emptyTitle, row(0)); empty.addView(emptyHint, row(10)); empty.addView(bigBtn, row(24, -2, dp(56)))
        root.addView(empty, lp(-1, -2, Gravity.CENTER).apply { leftMargin = dp(28); rightMargin = dp(28); bottomMargin = dp(40) })

        bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), 0, 0, 0); isClickable = true }
        openBtn = button(15f) { pick() }; fitBtn = button(15f) { view.fitAnimated() }
        for (b in listOf(openBtn, fitBtn)) { b.setPadding(dp(12), 0, dp(12), 0); b.compoundDrawablePadding = dp(8); b.maxLines = 1; bar.addView(b, LinearLayout.LayoutParams(-2, dp(52)).apply { rightMargin = dp(4) }) }
        bar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        fitBtn.isEnabled = false; fitBtn.alpha = .38f
        val holder = FrameLayout(this)
        infoBtn = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER; setImageResource(R.drawable.ic_info); setOnClickListener { openSheet() } }
        dot = View(this).apply { background = round(0xFFFA5252.toInt(), 5); visibility = View.GONE }
        holder.addView(infoBtn, lp(-1, -1)); holder.addView(dot, lp(dp(10), dp(10), Gravity.TOP or Gravity.END).apply { topMargin = dp(8); rightMargin = dp(8) })
        bar.addView(holder, LinearLayout.LayoutParams(dp(48), dp(48)))
        barBtn = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER; setImageResource(R.drawable.ic_bar); visibility = View.GONE; elevation = dp(5).toFloat(); outlineProvider = null; setOnClickListener { setBar(!barOpen) } }
        strip = FrameLayout(this)
        strip.addView(bar, lp(-1, dp(52))); strip.addView(barBtn, lp(dp(52), dp(52), Gravity.END).apply { rightMargin = dp(4) })
        root.addView(strip, lp(-1, dp(56), Gravity.TOP).apply { topMargin = dp(10) })
        strip.addOnLayoutChangeListener { _, l, _, r, _, ol, _, or, _ -> if (r - l != or - ol) strip.post { squeeze() } }
        root.setOnApplyWindowInsetsListener { _, i ->   // ไม่ให้แถบไปอยู่ใต้รูกล้องหน้า
            val c = if (Build.VERSION.SDK_INT >= 28) i.displayCutout else null
            val t = maxOf(dp(10), c?.safeInsetTop ?: 0); val l = c?.safeInsetLeft ?: 0; val e = c?.safeInsetRight ?: 0
            val q = strip.layoutParams as FrameLayout.LayoutParams; val z = barBtn.layoutParams as FrameLayout.LayoutParams
            if (q.topMargin != t) { q.topMargin = t; strip.layoutParams = q }
            if (z.rightMargin != dp(4) + e || bar.paddingLeft != dp(4) + l) { z.rightMargin = dp(4) + e; barBtn.layoutParams = z; bar.setPadding(dp(4) + l, 0, e, 0) }
            i
        }

        note = text(15f).apply { gravity = Gravity.CENTER; setPadding(dp(18), dp(12), dp(18), dp(12)); visibility = View.GONE; elevation = dp(4).toFloat() }
        root.addView(note, lp(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(48); leftMargin = dp(20); rightMargin = dp(20) })

        gallery = Gallery(this) { closeGallery(); open(it) }
        gallery.makeChip = { n, f -> button(14f, f).apply { text = n; maxLines = 1; setPadding(dp(16), 0, dp(16), 0)
            layoutParams = LinearLayout.LayoutParams(-2, dp(42)).apply { rightMargin = dp(8) } } }
        gallery.onLoaded = { pickEmpty.visibility = if (it == 0) View.VISIBLE else View.GONE }
        pickTitle = text(20f, bold); pickEmpty = text(16f).apply { gravity = Gravity.CENTER; visibility = View.GONE; setPadding(dp(28), 0, dp(28), 0) }
        partBtn = button(14f) { askPhotos() }.apply { setPadding(dp(16), dp(12), dp(16), dp(12)) }
        otherBtn = button(15f) { pickElsewhere() }; pickClose = button(15f) { closeGallery() }
        pickPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; isClickable = true; visibility = View.GONE; elevation = dp(6).toFloat() }
        pickPage.addView(pickTitle, row(44).apply { leftMargin = dp(18); rightMargin = dp(18) })
        pickPage.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; clipToPadding = false; setPadding(dp(18), 0, dp(10), 0); addView(gallery.albums) }, row(12, -1, dp(42)))
        pickPage.addView(partBtn, row(10).apply { leftMargin = dp(18); rightMargin = dp(18) })
        pickPage.addView(FrameLayout(this).apply { addView(gallery.grid, lp(-1, -1)); addView(pickEmpty, lp(-1, -2, Gravity.CENTER)) }, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(12) })
        pickPage.addView(LinearLayout(this).apply {
            addView(otherBtn, LinearLayout.LayoutParams(0, dp(50), 1f)); addView(pickClose, LinearLayout.LayoutParams(0, dp(50), 1f).apply { leftMargin = dp(8) }) },
            row(10).apply { leftMargin = dp(18); rightMargin = dp(18); bottomMargin = dp(22) })
        root.addView(pickPage, lp(-1, -1))

        sheet = FrameLayout(this).apply { setBackgroundColor(0x99000000.toInt()); visibility = View.GONE; elevation = dp(8).toFloat(); setOnClickListener { closeSheet() } }
        card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(22), dp(22), dp(22)); isClickable = true }
        tTitle = text(22f, bold)
        tHowHead = text(16f, bold); tHow = text(15f); tLang = text(16f, bold); tLook = text(16f, bold); tLogHead = text(16f, bold); tLog = text(14f)
        updBtn = button(15f) { if (updState == 3) web("${BASE}FreeTurn_v$newer.apk") else askUpdate(true) }
        updMsg = text(14f).apply { minLines = 2 }
        langBtns = listOf("th" to "ไทย", "en" to "English").map { (k, n) -> button(15f) { sp.edit().putString("lang", k).apply(); texts(); paint() }.apply { text = n } }
        lookBtns = listOf("", "light", "dark").map { k -> button(15f) { sp.edit().putString("look", k).apply(); paint() } }
        closeBtn = button(16f) { closeSheet() }
        fun line(l: List<View>) = LinearLayout(this).apply { l.forEachIndexed { i, v -> addView(v, LinearLayout.LayoutParams(0, dp(48), 1f).apply { if (i > 0) leftMargin = dp(8) }) } }
        card.addView(tTitle, row(0))   // ปุ่มอยู่บนสุด: สลับภาษาแล้วปุ่มไม่ขยับ
        card.addView(tLang, row(20)); card.addView(line(langBtns), row(8))
        card.addView(tLook, row(18)); card.addView(line(lookBtns), row(8))
        card.addView(updBtn, row(22, -1, dp(48))); card.addView(updMsg, row(8))
        card.addView(tHowHead, row(12)); card.addView(tHow, row(6))
        card.addView(tLogHead, row(20)); card.addView(tLog, row(6))
        scroll = ScrollView(this).apply { addView(card); isVerticalScrollBarEnabled = false }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; isClickable = true }
        box.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f)); box.addView(closeBtn, row(8, -1, dp(52)).apply { leftMargin = dp(22); rightMargin = dp(22); bottomMargin = dp(18) })
        sheet.addView(box, lp(-1, -1, Gravity.CENTER).apply { setMargins(dp(18), dp(44), dp(18), dp(30)) })
        sheet.tag = box
        root.addView(sheet, lp(-1, -1))
        setContentView(root)
    }

    /** สี — แก้ในที่ ไม่สร้างหน้าใหม่ จอไม่กระพริบ */
    private fun paint() {
        val d = dark
        val canvas = if (d) 0xFF1E1F23.toInt() else 0xFFD6D8DD.toInt()
        val face = if (d) 0xFF2C2E34.toInt() else 0xFFFFFFFF.toInt()
        val ink = if (d) 0xFFF1F3F5.toInt() else 0xFF212529.toInt()
        val soft = if (d) 0xFFADB5BD.toInt() else 0xFF495057.toInt()
        val chip = if (d) 0xFF3A3D45.toInt() else 0xFFE9ECEF.toInt()
        val main = 0xFF3B5BDB.toInt(); val rip = 0x33808080
        window.setBackgroundDrawable(ColorDrawable(canvas)); emptyCanvas = canvas; root.setBackgroundColor(if (view.bitmap != null) MID else canvas)
        emptyTitle.setTextColor(ink); emptyHint.setTextColor(soft)
        bigBtn.setTextColor(-1); bigBtn.background = round(main, 28, 0x55FFFFFF)
        for ((b, ic) in listOf(openBtn to R.drawable.ic_open, fitBtn to R.drawable.ic_fit)) {
            b.setTextColor(ink); b.background = round(0, 12, rip)
            b.setCompoundDrawablesWithIntrinsicBounds(getDrawable(ic)!!.mutate().apply { setTint(ink) }, null, null, null)
        }
        infoBtn.imageTintList = ColorStateList.valueOf(ink); infoBtn.background = round(0, 12, rip); showBar()
        pickPage.setBackgroundColor(if (d) canvas else 0xFFF8F9FA.toInt()); pickTitle.setTextColor(ink); pickEmpty.setTextColor(soft)
        partBtn.setTextColor(ink); partBtn.background = round(chip, 14, rip)
        for (t in listOf(otherBtn, pickClose)) { t.setTextColor(ink); t.background = round(chip, 14, rip) }
        gallery.blank = chip
        gallery.paintChip = { t, on -> t.setTextColor(if (on) -1 else ink); t.background = round(if (on) main else chip, 21, rip) }
        gallery.repaint()
        note.setTextColor(ink); note.background = round(face, 16)
        (sheet.tag as View).background = round(face, 24)
        for (t in listOf(tTitle, tHowHead, tLang, tLook, tLogHead)) t.setTextColor(ink)
        for (t in listOf(tHow, tLog, updMsg)) t.setTextColor(soft)
        fun sel(b: TextView, on: Boolean) { b.isSelected = on; b.setTextColor(if (on) -1 else ink); b.background = round(if (on) main else chip, 14, rip) }
        sel(langBtns[0], th); sel(langBtns[1], !th)
        val look = sp.getString("look", ""); listOf("", "light", "dark").forEachIndexed { i, k -> sel(lookBtns[i], look == k) }
        updBtn.setTextColor(ink); updBtn.background = round(chip, 14, rip)
        closeBtn.setTextColor(-1); closeBtn.background = round(main, 14, 0x55FFFFFF)
    }

    private fun texts() {
        emptyTitle.text = s("เปิดรูป แล้วหมุนได้อิสระ", "Open a photo, turn it freely")
        emptyHint.text = s("ใช้สองนิ้วหมุน ซูม และเลื่อนรูปไปพร้อมกัน", "Turn, zoom and move it with two fingers")
        bigBtn.text = s("เลือกรูปจากมือถือ", "Choose a photo")
        openBtn.text = s("เปิดรูป", "Open"); fitBtn.text = s("ตั้งตรง", "Straighten"); squeeze(); showBar()
        pickTitle.text = s("แตะรูปที่จะเปิด", "Tap a photo to open it")
        pickEmpty.text = s("ยังไม่เจอรูปในมือถือเครื่องนี้", "No photos found on this phone")
        partBtn.text = s("ตอนนี้เห็นแค่บางรูปที่อนุญาตไว้\nแตะที่นี่เพื่ออนุญาตทุกรูป", "Only the photos you allowed are shown.\nTap here to allow all photos")
        otherBtn.text = s("เลือกจากที่อื่น", "Other places"); pickClose.text = s("ปิดหน้านี้", "Close this page")
        gallery.allName = s("ทุกรูป", "All photos"); gallery.chips()
        infoBtn.contentDescription = s("วิธีใช้และตั้งค่า", "Help and settings")
        tTitle.text = "FreeTurn v$ver"
        tHowHead.text = s("วิธีใช้", "How to use")
        tHow.text = s("• เปิดรูป: แตะรูปที่ต้องการ รูปเปิดเลย\n• สองนิ้ว: หมุน ซูม เลื่อนรูปพร้อมกัน\n• นิ้วเดียว: เลื่อนรูป\n• ไอคอนมุมขวาบน: แสดงหรือซ่อนแถบปุ่ม\n• ตั้งตรง: รูปกลับมาตรงและพอดีจอ\n• เปิดจากแกลเลอรีได้: กดแชร์รูป แล้วเลือก FreeTurn\n• รูปต้นฉบับในมือถือไม่ถูกแก้ไข",
            "• Open: tap the one you want and it opens\n• Two fingers: turn, zoom and move the photo together\n• One finger: move the photo\n• Icon at the top right: show or hide the buttons\n• Straighten: the photo goes back upright and fits the screen\n• From your gallery: share a photo and choose FreeTurn\n• The original photo on your phone is never changed")
        tLang.text = s("ภาษา", "Language"); tLook.text = s("สีหน้าจอ", "Appearance")
        lookBtns[0].text = s("ตามเครื่อง", "Phone"); lookBtns[1].text = s("สว่าง", "Light"); lookBtns[2].text = s("มืด", "Dark")
        tLogHead.text = s("ประวัติเวอร์ชัน", "Version history")
        tLog.text = assets.open("CHANGELOG.md").bufferedReader().readText().trim()
        closeBtn.text = s("ปิดหน้านี้", "Close this page")
        updTexts()
    }

    fun openSheet() { hush(); scroll.scrollTo(0, 0); sheet.visibility = View.VISIBLE }
    fun closeSheet() { sheet.visibility = View.GONE }

    // ---------- รุ่นใหม่ ----------
    private fun updTexts() {
        updBtn.text = if (updState == 3) s("โหลด FreeTurn v$newer", "Download FreeTurn v$newer") else s("เช็กอัปเดต", "Check for updates")
        updMsg.text = when (updState) {
            1 -> s("กำลังถามว่ามีรุ่นใหม่ไหม", "Asking if there is a newer version")
            2 -> s("v$ver เป็นรุ่นล่าสุดแล้ว", "v$ver is the latest version")
            3 -> s("มีรุ่นใหม่ กดโหลดแล้วเปิดไฟล์เพื่อติดตั้งทับ รูปที่เปิดไว้ยังอยู่", "A newer version is ready. Download it, then open the file to install over this one.")
            4 -> s("เช็กไม่ได้ ลองดูว่ามือถือต่อเน็ตอยู่ไหม แล้วกดใหม่", "Could not check. See if the phone is online, then try again.")
            else -> "" }
        dot.visibility = if (updState == 3) View.VISIBLE else View.GONE
    }

    private fun askUpdate(show: Boolean) {
        if (updState == 1) return
        if (show) { updState = 1; updTexts() }
        Thread {
            val v = try {
                val c = URL("${BASE}version.json?t=${System.currentTimeMillis()}").openConnection() as HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 8000
                try { JSONObject(c.inputStream.bufferedReader().readText()).getString("android") } finally { c.disconnect() }
            } catch (e: Exception) { null }
            ui.post {
                if (isDestroyed) return@post
                if (v != null) sp.edit().putLong("asked", System.currentTimeMillis()).apply()
                if (v != null && isNewer(v, ver)) { newer = v; updState = 3 } else if (show) updState = if (v == null) 4 else 2
                updTexts()
            }
        }.start()
    }

    private fun web(u: String) { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) } catch (e: ActivityNotFoundException) {
        updMsg.text = s("เปิดเบราว์เซอร์ไม่ได้ ไปโหลดเองที่ $BASE", "Could not open a browser. Download it at $BASE") } }

    companion object {
        const val BASE = "https://arak99.github.io/kumremote/freeturn/"
        private const val MID = 0xFF808080.toInt()   // เทากลาง ดูรูปขาวดำง่าย
        private const val IMAGES = "android.permission.READ_MEDIA_IMAGES"
        private const val SELECTED = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
        fun isNewer(a: String, b: String): Boolean {
            val x = a.split(".").map { it.toIntOrNull() ?: 0 }; val y = b.split(".").map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
            return false
        }
    }
}
