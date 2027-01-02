package com.arak.freeturn

import android.Manifest
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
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
import android.util.TypedValue
import android.view.*
import android.widget.*
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlin.math.abs
import kotlin.math.hypot

class MainActivity : Activity() {
    private val sp by lazy { getSharedPreferences("freeturn", MODE_PRIVATE) }
    private val work = Executors.newSingleThreadExecutor()
    /** ถอดภาพที่กำลังจะเห็น แยกจากงานบันทึก จะได้ไม่ต้องรอคิวกัน */
    private val eyes = Executors.newFixedThreadPool(2)
    private val ui = Handler(Looper.getMainLooper())
    val sets by lazy { Sets(applicationContext) }
    private val ver by lazy { packageManager.getPackageInfo(packageName, 0).versionName ?: "" }
    private val reg by lazy { Typeface.createFromAsset(assets, "fonts/plexthai_regular.ttf") }
    private val bold by lazy { Typeface.createFromAsset(assets, "fonts/plexthai_semibold.ttf") }

    lateinit var view: PhotoView
    /** bar = ปุ่มพื้นใสที่ยืดออกมา · barBtn = ไอคอนลอย */
    lateinit var bar: FrameLayout; lateinit var barBtn: Fab
    lateinit var openBtn: ImageView; lateinit var fitBtn: ImageView; lateinit var flipBtn: ImageView; lateinit var lockBtn: ImageView; lateinit var infoBtn: ImageView; lateinit var bgBtn: ImageView; lateinit var outBtn: ImageView; private lateinit var infoBox: FrameLayout
    lateinit var colorBox: LinearLayout; lateinit var swatches: List<Swatch>; lateinit var picker: Picker; private lateinit var swatchBox: LinearLayout; lateinit var lightPop: LightRow; lateinit var sunBtn: ImageView; lateinit var flash: ImageView
    lateinit var wheel: Wheel; lateinit var strip: ImageView; var scrub: Scrub? = null
    lateinit var undoBox: LinearLayout; private lateinit var undoText: TextView; lateinit var undoBtn: TextView
    lateinit var tabs: List<TextView>; private lateinit var tabBox: LinearLayout; lateinit var backBtn: ImageView
    lateinit var tip: TextView
    /** vbar = แถบเล่นวิดีโอ · vbox = ที่วางภาพวิดีโอ ซ้อนบนรูป */
    lateinit var vbar: LinearLayout; private lateinit var vbox: FrameLayout; lateinit var seekBar: SeekBar; lateinit var nowText: TextView; lateinit var durText: TextView; lateinit var rateBtn: TextView
    lateinit var volBtn: ImageView; lateinit var backStep: ImageView; lateinit var playBtn: ImageView; lateinit var fwdStep: ImageView; lateinit var loopBtn: ImageView
    lateinit var volBox: LinearLayout; lateinit var muteBtn: ImageView; lateinit var volBar: Rail; lateinit var volText: TextView; lateinit var rateBox: LinearLayout; lateinit var rates: List<TextView>
    var player: Player? = null; private var seekHeld = false; private var stepIcons = ""
    private lateinit var root: FrameLayout; private lateinit var empty: LinearLayout; lateinit var emptyTop: LinearLayout; lateinit var emptyTitle: TextView
    private lateinit var emptyHint: TextView; lateinit var bigBtn: TextView
    lateinit var emptyInfo: TextView
    private lateinit var floaters: LinearLayout; private lateinit var note: TextView; fun noteText() = "${note.text}"; val noteShown get() = note.isShown
    lateinit var counter: LinearLayout; lateinit var prevBtn: ImageView; lateinit var nextBtn: ImageView; lateinit var countText: TextView
    lateinit var sheet: FrameLayout; private lateinit var card: LinearLayout; lateinit var scroll: ScrollView; private lateinit var dot: View
    private lateinit var tTitle: TextView; private lateinit var tHow: LinearLayout; lateinit var tLog: TextView; lateinit var closeBtn: ImageView
    lateinit var langBtn: Row; lateinit var langSet: Pick2; lateinit var lookBtn: Row; private lateinit var awakeLine: Row; lateinit var lookRow: Switch; lateinit var awakeRow: Switch; lateinit var allRow: Switch; private lateinit var allLine: Row; lateinit var awakePop: Pick3; lateinit var bulbBtn: ImageView; lateinit var noteRow: Switch; private lateinit var noteLine: Row; lateinit var noteBox: LinearLayout; private lateinit var noteHint: TextView; lateinit var autoLine: Row; lateinit var autoRow: Switch
    lateinit var demo: Demo; private lateinit var tIcon: TextView; lateinit var vIcon: TextView;
    lateinit var iconBar: SeekBar; lateinit var resetBtn: ImageView
    lateinit var updBtn: Row; lateinit var updBar: ThinBar; lateinit var howRow: Row; lateinit var logRow: Row
    private val foldFrom = HashMap<Row, Int>(); private var foldMove: ValueAnimator? = null; private var allLog = false; private lateinit var logMore: TextView
    private val heads = ArrayList<TextView>(); private val groups = ArrayList<LinearLayout>(); private val rows = ArrayList<Row>()
    lateinit var offerBox: LinearLayout; lateinit var offerText: TextView; lateinit var offerGo: TextView; lateinit var offerLater: TextView; private lateinit var offerRow: LinearLayout; lateinit var offerBar: ThinBar
    lateinit var pickPage: LinearLayout; lateinit var gallery: Gallery; lateinit var otherBtn: TextView; lateinit var pickClose: TextView
    private lateinit var pickTitle: TextView; private lateinit var pickSub: TextView; private lateinit var pickHead: LinearLayout; lateinit var onlyPhoto: Only; lateinit var onlyVideo: Only; private lateinit var pickEmpty: TextView; private lateinit var partBtn: TextView

    @Volatile private var job = 0
    private var cur = ""; private var curKey = ""; private var curTime = 0L
    private var barOpen = false; /** เมนูบนค้างตามที่กดไว้ล่าสุด (ถูกซ่อนชั่วคราวตอนลากไอคอนหรือไม่มีไฟล์ ไม่นับ) */ private var barWant = false; private var panel = true; private var fabKey = ""
    private var cutL = 0; private var cutT = 0; private var cutR = 0

    private val th get() = when (sp.getString("lang", "")) { "th" -> true; "en" -> false; else -> resources.configuration.locales[0].language == "th" }
    private val phoneDark get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val dark get() = when (sp.getString("look", "")) { "light" -> false; "dark" -> true; else -> phoneDark }
    private val iconA get() = sp.getInt("iconA", D_ICON)
    private val bg get() = sp.getInt("bg", MID)
    private val awake get() = Awake.mode(this) > 0
    private fun s(t: String, e: String) = if (th) t else e
    /** กันคำว่า แจ้งเตือน ขาดกลางคำเวลาต้องขึ้นบรรทัดใหม่ */
    private fun whole(t: String) = t.replace("แจ้งเตือน", "แจ้ง\u2060เตือน")
    /** ขอบขวาของแถวที่มีสวิตช์ จอแคบมากใช้ขอบบางลงเพื่อให้ชื่ออยู่บรรทัดเดียว */
    private val edge get() = if (resources.configuration.screenWidthDp < 340) 8 else 12
    private fun dp(v: Number) = (v.toFloat() * resources.displayMetrics.density + .5f).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); resources.configuration.let { fontWas = it.fontScale; denWas = it.densityDpi }
        if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        build(); paint(); texts()
        Updater.owner = this; Updater.onChange = { if (Updater.owner === this && !isDestroyed) updTexts() }; Updater.confirm = { q -> startActivity(q) }
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        val sent = if (b == null && !fromHistory) sentPhotos(intent) else emptyList()
        sets.adopt(File(filesDir, "photo"), sp.getString("pose", "") ?: "")?.let { sp.edit().putString("cur", it).remove("pose").apply() }
        sp.getStringSet("gone", null)?.let { g -> val l = HashSet(g); sets.hidden = l; work.execute { sets.purge(l) }; sp.edit().remove("gone").apply() }
        if (sent.isNotEmpty()) openAll(sent) else { val o = sets.get(sp.getString("cur", "") ?: ""); if (o != null) enter(o, false) else sync() }
        val was = sp.getString("ran", null); if (was != ver) { sp.edit().putString("ran", ver).apply(); File(cacheDir, "upd").deleteRecursively()
            if (was != null) { say(s("อัปเดตเป็น v$ver แล้ว", "Updated to v$ver")) }
            File(cacheDir, "updauto").deleteRecursively(); (getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager).deleteNotificationChannel("update") }
        AutoUpdate.plan(this)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); val l = sentPhotos(i); if (l.isNotEmpty()) { closeSheet(); hero.off(); closeGallery(); openAll(l) } }

    @Suppress("DEPRECATION")
    private fun sentPhotos(i: Intent): List<Uri> = try { when (i.action) {
        Intent.ACTION_SEND -> listOfNotNull(i.getParcelableExtra(Intent.EXTRA_STREAM))
        Intent.ACTION_SEND_MULTIPLE -> i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.filterNotNull() ?: emptyList()
        Intent.ACTION_VIEW -> listOfNotNull(i.data); else -> emptyList() } } catch (e: RuntimeException) { emptyList() }

    /** จำท่าของทุกรูปในชุด */
    private val kept = java.util.concurrent.ConcurrentHashMap<String, Int>()
    /** later = เขียนข้างหลัง (ตอนปัดเปลี่ยนไฟล์ จอจะได้ไม่สะดุด) ถ้ามีการจดใหม่กว่าแล้ว อันเก่าไม่เขียนทับ */
    private fun keep(later: Boolean = false) { if (cur == "" || view.pages.isEmpty()) return; player?.let { it.clip.at = it.spot }
        val id = cur; val no = (kept[id] ?: 0) + 1; kept[id] = no; val ps = view.pages; val at = view.at; val lock = view.locked; val key = curKey; val t = curTime
        val a = ps.map { it.state() }; val b = ps.map { it.clip?.at ?: 0L }; val c = ps.map { it.light }; val d = ps.map { it.file.name.toInt() }
        if (!later) sets.save(id, a, at, lock, key, t, b, c, d) else try { work.execute { if (kept[id] == no) sets.save(id, a, at, lock, key, t, b, c, d) } } catch (e: RejectedExecutionException) {} }
    /** ไปหน้าเลือกไฟล์ของมือถือ = ยังใช้แอปอยู่ ห้ามอัปเดตแทรก */
    private var outside = false
    /** อยู่หน้าจอจริง: พับแอปไปแล้ววิดีโอที่เพิ่งเปิดเสร็จต้องไม่เล่นเสียงออกมา และไม่เตรียมเฟรมทิ้งไว้ข้างหลัง */
    private var active = false
    override fun onStart() { super.onStart(); outside = false; Updater.live += this; val f = android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION").apply { addAction(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY) }; if (Build.VERSION.SDK_INT >= 33) registerReceiver(volRx, f, RECEIVER_NOT_EXPORTED) else registerReceiver(volRx, f) }
    override fun onStop() { super.onStop(); try { unregisterReceiver(volRx) } catch (e: Exception) {}; if (!outside) Updater.leave(this) }
    override fun onPause() { active = false; Updater.pause(this); super.onPause(); view.cancelHold(); dropScrub(); player?.pause(); still(false); keep() }
    override fun onDestroy() { super.onDestroy(); Updater.leave(this); dropScrub(); player?.release(); player = null; ui.removeCallbacks(clock); if (Updater.owner === this) { Updater.onChange = {}; Updater.confirm = null; Updater.owner = null; Awake.onChange = null }; job++; work.shutdown(); eyes.shutdownNow(); gallery.close(); view.close() }
    override fun onResume() { super.onResume(); active = true; syncVol(); player?.let { if (panel && it.ready && !it.playing && scrubAt < 0) ready()?.aim(it.pos) }; near(); backAwake(); Updater.back(this); continueUpdate(); checkUpdate(); if (pickPage.visibility == View.VISIBLE) { if (allPhotos || somePhotos) showGallery() else closeGallery() } }
    override fun onKeyDown(k: Int, e: KeyEvent): Boolean { if (k == KeyEvent.KEYCODE_VOLUME_UP && sp.getBoolean("mute", false)) setMute(false); return super.onKeyDown(k, e) }
    override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (f) { fullScreen(); Updater.focus(this) } else view.cancelHold() }
    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c)
        // เปลี่ยนขนาดตัวหนังสือหรือขนาดหน้าจอในมือถือ: วัดทั้งหน้าใหม่ ไฟล์ที่เปิดอยู่และท่าเดิมยังอยู่
        if (c.fontScale != fontWas || c.densityDpi != denWas) { fontWas = c.fontScale; denWas = c.densityDpi; keep(); outside = true; recreate(); return }
        paint(); texts() }
    private var fontWas = 1f; private var denWas = 0
    override fun onTrimMemory(l: Int) { super.onTrimMemory(l); if (scrubAt < 0) dropScrub(); view.pages.forEachIndexed { i, p -> if (i != view.at) p.drop() } }
    @Deprecated("") override fun onBackPressed() { if (hero.visibility == View.VISIBLE) { ++job; hero.off(); hush() } else if (sheet.visibility == View.VISIBLE) closeSheet() else if (pickPage.visibility == View.VISIBLE) { if (!gallery.back()) closeGallery() }
        else if (popOpen) hideTip() else if (barOpen) flipBar() else @Suppress("DEPRECATION") super.onBackPressed() }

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

    /** รุ่นก่อนขอดูแค่รูป: ขอวิดีโอเพิ่มครั้งเดียว ปกติ Android ให้เลยโดยไม่ถาม */
    private var askedVideo = false
    private val noVideo get() = Build.VERSION.SDK_INT >= 33 && allPhotos && !has(VIDEO)
    private fun pick() { hush(); if (noVideo && !askedVideo) { askedVideo = true; askPhotos() } else if (allPhotos || somePhotos) showGallery() else askPhotos() }

    private fun askPhotos() = requestPermissions(when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(IMAGES, VIDEO, SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(IMAGES, VIDEO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE) }, 2)

    /** ไม่อนุญาต = ยังเปิดรูปได้ ผ่านหน้าเลือกไฟล์ของมือถือ */
    override fun onRequestPermissionsResult(q: Int, p: Array<out String>, g: IntArray) {
        if (q == 3) { Awake.notice(this); awakeLook(); return }
        if (q != 2 || p.isEmpty()) return
        if (allPhotos || somePhotos) showGallery() else pickElsewhere()
    }

    private fun showGallery() {
        partBtn.visibility = if (allPhotos) View.GONE else View.VISIBLE
        player?.pause(); keep(); hideTip(); dropScrub(); counter.visibility = View.GONE
        pickPage.visibility = View.VISIBLE; place(); pickBar(); gallery.reload(); updTexts()
        if (!sp.getBoolean("hintPick", false)) { hinted = SystemClock.uptimeMillis(); sp.edit().putBoolean("hintPick", true).apply(); say(s("แตะรูปหรือวิดีโอเพื่อเปิด\nกดค้างแล้วลากเพื่อเลือกหลายไฟล์", "Tap a photo or video to open it.\nHold and drag to choose several files")) }
        else if (!gallery.inAlbums && !gallery.inRecent && SystemClock.uptimeMillis() - hinted > 15000 && !sp.getBoolean("hintZoom", false)) { sp.edit().putBoolean("hintZoom", true).apply(); say(s("กางหรือหุบสองนิ้วเพื่อเปลี่ยนขนาดรูป\nลากแถบด้านขวาเพื่อเลื่อนเร็ว", "Pinch to make the photos bigger or smaller.\nDrag the bar on the right to scroll fast")) }
    }
    fun closeGallery() { if (pickPage.visibility != View.GONE) { hush(); pickPage.visibility = View.GONE; place(); updTexts() } }

    /** ปุ่มล่างของหน้าเลือกรูป เปลี่ยนตามว่ากำลังทำอะไร ขนาดและที่เดิมเสมอ */
    private fun pickBar() {
        val n = gallery.picked.size; val rec = gallery.inRecent
        val al = gallery.album; backBtn.visibility = if (al != null) View.VISIBLE else View.GONE; (pickHead.layoutParams as LinearLayout.LayoutParams).let { val m = if (al != null) dp(4) else dp(16); if (it.leftMargin != m) { it.leftMargin = m; pickHead.layoutParams = it } }
        val kind = gallery.kind
        pickTitle.text = if (al != null) al.name else if (kind == 1) s("เฉพาะรูป", "Photos only") else if (kind == 2) s("เฉพาะวิดีโอ", "Videos only") else if (gallery.inAlbums) s("เลือกอัลบั้ม", "Choose an album") else if (rec) s("แตะเพื่อดูต่อ", "Tap to continue") else s("เลือกไฟล์", "Choose files")
        val soft = if (dark) 0xFFADB5BD.toInt() else 0xFF495057.toInt()
        if (al != null) { val (p, v) = gallery.countNums(al); pickSub.text = gallery.counts(p, v, soft, pickSub.textSize); pickSub.contentDescription = gallery.count(al); pickSub.visibility = View.VISIBLE } else pickSub.visibility = View.GONE
        onlyPhoto.look(kind == 1, if (kind == 1) s("กำลังดูเฉพาะรูป แตะเพื่อดูทั้งหมด", "Photos only. Tap to show all") else s("ดูเฉพาะรูป", "Show photos only")); onlyVideo.look(kind == 2, if (kind == 2) s("กำลังดูเฉพาะวิดีโอ แตะเพื่อดูทั้งหมด", "Videos only. Tap to show all") else s("ดูเฉพาะวิดีโอ", "Show videos only"))
        otherBtn.text = if (rec && kind != 0) s("ดูทั้งหมด", "Show all") else if (rec) s("ล้างประวัติ", "Clear history") else if (n > 0) s("ล้างที่เลือก", "Untick all") else s("เลือกจากที่อื่น", "Other places")
        val go = !rec && n > 0
        pickClose.text = if (go) s("เปิดที่เลือก $n ไฟล์", if (n == 1) "Open 1 file" else "Open set of $n") else s("ปิดหน้านี้", "Close this page")
        listOf(s("แกลเลอรี", "Gallery"), s("ดูล่าสุด", "Recent"), s("อัลบั้ม", "Albums")).forEachIndexed { i, t -> tabs[i].text = t }
        val what = if (kind == 1) s("รูป", "photos") else s("วิดีโอ", "videos")
        pickEmpty.text = if (kind != 0) (if (rec) s("ยังไม่มี${what}ที่เคยเปิด", "No $what opened yet") else if (al != null) s("ไม่มี${what}ในอัลบั้มนี้", "No $what in this album") else s("ไม่มี${what}ในมือถือเครื่องนี้", "No $what on this phone")) else if (rec) s("ยังไม่มีชุดที่เคยเปิด", "No sets opened yet") else s("ยังไม่เจอรูปหรือวิดีโอในมือถือเครื่องนี้", "No photos or videos found on this phone")
        val d = dark; val ink = if (d) 0xFFF1F3F5.toInt() else 0xFF212529.toInt(); val chip = if (d) 0xFF3A3D45.toInt() else 0xFFE9ECEF.toInt()
        pickClose.setTextColor(if (go) -1 else ink); pickClose.background = round(if (go) Gallery.MAIN else chip, 14, 0x33808080)
        tabBox.background = round(chip, 16); tabs.forEachIndexed { i, t -> val on = gallery.tab == i; t.isSelected = on; t.setTextColor(if (on) -1 else ink); t.background = round(if (on) Gallery.MAIN else 0, 12, 0x33808080) }
        dim(otherBtn, !rec || kind != 0 || gallery.size > 0)
        otherBtn.setTextColor(ink); otherBtn.background = round(chip, 14, 0x33808080)
        pickEmpty.visibility = if (gallery.loaded && gallery.size == 0) View.VISIBLE else View.GONE
    }
    private fun pickLeft() {
        if (!gallery.inRecent) { if (gallery.picked.isNotEmpty()) gallery.unpick() else if (hasPhotos()) places() else pickElsewhere(); return }
        if (gallery.kind != 0) { gallery.only(0); return }   // กรองอยู่: ไม่ให้เผลอลบชุดที่มองไม่เห็น
        if (gallery.size == 0) return
        // กดครั้งเดียวล้างเลย ยังไม่ลบจริงจนกว่าจะหมดเวลาเลิกทำ · ชุดที่เปิดค้างอยู่ไม่ล้าง
        forget(); val k = cur; val l = sets.all().map { it.dir.name }.filter { it != k }.toSet()
        if (l.isEmpty()) { say(s("เหลือแค่ไฟล์ที่เปิดอยู่", "Only the open file is left")); return }
        hush(); sets.hidden = l; sp.edit().putStringSet("gone", l).apply(); gallery.reload()
        back = { sets.hidden = emptySet(); sp.edit().remove("gone").apply(); gallery.reload() }
        undoText.text = s("ล้างประวัติแล้ว", "History cleared"); undoBox.visibility = View.VISIBLE; ui.postDelayed(undoOver, 8000)
    }
    private fun pickRight() {
        if (gallery.inRecent || gallery.picked.isEmpty()) { closeGallery(); return }
        val l = gallery.uris(); gallery.unpick(); openAll(l)
    }

    private val photosApp = "com.google.android.apps.photos"
    private fun hasPhotos() = try { packageManager.getApplicationInfo(photosApp, 0).enabled } catch (e: PackageManager.NameNotFoundException) { false }
    /** กล่องเล็กเหนือปุ่ม "เลือกจากที่อื่น": รูปบนคลาวด์ของ Google Photos ไม่มีในหน้าเลือกไฟล์ของ Android ต้องเปิดแอปนั้นให้เลือก */
    internal fun places(): PopupWindow {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(4), dp(4), dp(4), dp(4)) }
        val pop = PopupWindow(box, minOf(dp(300), pickPage.width), -2, true).apply { setBackgroundDrawable(round(if (dark) 0xFF30343B.toInt() else Color.WHITE, 18)); elevation = dp(8).toFloat(); isOutsideTouchable = true }
        fun row(icon: Int, label: String, press: () -> Unit) { box.addView(button(16f) { pop.dismiss(); press() }.apply { fixed(16f, 2); text = label; gravity = Gravity.CENTER_VERTICAL or Gravity.START; minHeight = dp(52); setPadding(dp(16), dp(4), dp(16), dp(4))
            background = round(0, 14, 0x33808080); setTextColor(otherBtn.currentTextColor); compoundDrawablePadding = dp(14); setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0); compoundDrawableTintList = textColors }, LinearLayout.LayoutParams(-1, -2)) }
        row(R.drawable.ic_cloud, "Google Photos") { pickPhotos() }; row(R.drawable.ic_folder, s("ไฟล์ในเครื่องและแอปอื่น", "Files and other apps")) { pickElsewhere() }
        box.measure(View.MeasureSpec.makeMeasureSpec(pop.width, View.MeasureSpec.EXACTLY), 0); pop.showAsDropDown(otherBtn, 0, -otherBtn.height - box.measuredHeight - dp(8)); return pop
    }
    /** ให้เลือกในแอป Google Photos · แอปไม่รับ ใช้หน้าเลือกรูปของ Android (13 ขึ้นไป เห็นรูปบนคลาวด์ได้) · ไม่ได้อีก ใช้หน้าเลือกไฟล์ */
    @Suppress("DEPRECATION")
    private fun pickPhotos() {
        fun launch(i: Intent) = try { outside = true; startActivityForResult(i, 1); true } catch (e: ActivityNotFoundException) { false } catch (e: SecurityException) { false }
        for (t in listOf("*/*", "image/*")) if (launch(Intent(Intent.ACTION_PICK).setPackage(photosApp).setType(t).putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*")).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true))) return
        if (Build.VERSION.SDK_INT >= 33 && launch(Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).putExtra(android.provider.MediaStore.EXTRA_PICK_IMAGES_MAX, minOf(Gallery.MAX, android.provider.MediaStore.getPickImagesMaxLimit())))) return
        pickElsewhere()
    }

    @Suppress("DEPRECATION")
    private fun pickElsewhere() {
        for (i in listOf(Intent.ACTION_OPEN_DOCUMENT, Intent.ACTION_GET_CONTENT)) try {
            outside = true; startActivityForResult(Intent(i).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*")).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION).addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), 1); return } catch (e: ActivityNotFoundException) {}
        say(s("มือถือเครื่องนี้ไม่มีแอปสำหรับเลือกไฟล์", "This phone has no app for choosing files"))
    }

    @Deprecated("") public override fun onActivityResult(q: Int, r: Int, d: Intent?) {
        if (q != 1 || r != RESULT_OK || d == null) return
        val c = d.clipData; val l = if (c != null && c.itemCount > 0) (0 until c.itemCount).mapNotNull { c.getItemAt(it).uri } else listOfNotNull(d.data)
        if (l.isNotEmpty()) openAll(l, true)
    }

    fun open(u: Uri) = openAll(listOf(u))
    fun openAll(list: List<Uri>, picked: Boolean = false) {
        val l = list.distinct().take(Gallery.MAX); val me = ++job; val many = l.size > 1
        keep()
        var done = 0; var slow = false
        /** พร้อมแล้ว: ปิดหน้าเลือกไฟล์พร้อมกับรูปขึ้น ไม่มีหน้าแรกโผล่คั่น */
        fun tell() { if (slow && me == job && !isDestroyed) say(if (many) s("กำลังเปิดไฟล์ที่ $done จาก ${l.size}", "Opening file $done of ${l.size}") else s("กำลังเปิดไฟล์", "Opening the file"), true) }
        ui.postDelayed({ slow = done >= 0; tell() }, 300)
        work.execute {
            val (o, bad) = sets.make(l, { me == job }, picked) { n -> ui.post { if (done >= 0) { done = n; tell() } } }
            val ready = sets.first; sets.first = null; val first = if (o == null || me != job) null else if (ready != null && o.at == 0 && sets.clip(o, 0)?.midway != true) ready else firstOf(o)   // ถอดรูปเสร็จก่อนค่อยสลับ จอไม่แวบว่าง
            ui.post {
                done = -1; slow = false
                if (me != job || isDestroyed) return@post
                if (o != null) closeGallery() else hero.off()
                if (sets.full && o != null) { enter(o, true, first); say(s("พื้นที่ในมือถือไม่พอ เปิดได้แค่ ${o.n} ไฟล์\nลบไฟล์ที่ไม่ใช้ออกก่อน แล้วลองใหม่", "The phone is out of space. Only ${o.n} of ${l.size} opened.\nDelete some files, then try again.")); return@post }
                if (sets.full) { say(s("พื้นที่ในมือถือไม่พอ จึงเปิดไฟล์ไม่ได้\nลบไฟล์ที่ไม่ใช้ออกก่อน แล้วลองใหม่", "The phone is out of space, so the file could not be opened.\nDelete some files, then try again.")); sync(); return@post }
                if (picked && (o == null || bad > 0)) {   // เลือกจากแอปอื่น: ไฟล์บนคลาวด์ต้องโหลดก่อน ไม่มีเน็ตก็เปิดไม่ได้
                    if (o != null) { hush(); enter(o, true, first) } else sync()
                    say(if (o == null) s("เปิดไฟล์ไม่ได้ ไฟล์อาจเสียหรือยังโหลดไม่เสร็จ\nเช็กอินเทอร์เน็ต แล้วเลือกอีกครั้ง", "Could not open the file. It may be damaged or not downloaded yet.\nCheck your internet, then choose it again.")
                        else s("เปิดได้ ${o.n} ไฟล์ อีก $bad ไฟล์เปิดไม่ได้\nเช็กอินเทอร์เน็ต แล้วเลือกอีกครั้ง", "${o.n} opened, $bad could not be opened.\nCheck your internet, then choose again.")); return@post }
                if (o == null) { say(if (many) s("เปิดไฟล์ชุดนี้ไม่ได้เลย ไฟล์อาจเสียหรือยังโหลดมาไม่ครบ\nลองเลือกไฟล์อื่น", "None of these files could be opened. They may be damaged or not fully downloaded.\nTry other files.")
                    else s("เปิดไฟล์นี้ไม่ได้ ไฟล์อาจเสียหรือยังโหลดมาไม่ครบ\nลองเลือกไฟล์อื่น", "This file could not be opened. It may be damaged or not fully downloaded.\nTry another file.")); sync(); return@post }
                hush(); enter(o, true, first)
                if (bad > 0) say(s("เปิดได้ ${o.n} ไฟล์ อีก $bad ไฟล์เปิดไม่ได้ ไฟล์อาจเสียหรือเป็นชนิดที่มือถือไม่รองรับ", "${o.n} opened. $bad could not be opened. The file may be damaged or of a type this phone does not support."))
                else if (list.distinct().size > l.size) say(s("ชุดหนึ่งใส่ได้ ${Gallery.MAX} ไฟล์ เปิดให้ ${Gallery.MAX} ไฟล์แรกแล้ว", "A set holds ${Gallery.MAX} files. The first ${Gallery.MAX} are open."))
            }
        }
    }

    /** เข้าดูชุดรูป ทุกรูปอยู่ท่าเดิมที่จำไว้ */
    private fun firstOf(o: Sets.One) = try { val i = o.at.coerceIn(0, o.n - 1); picOf(o.file(i), sets.clip(o, i)) } catch (e: Throwable) { null }
    /** ภาพนิ่งของหน้า: วิดีโอที่เล่นค้างไว้ใช้ภาพของเวลานั้น ไม่ใช่ต้นคลิป */
    private fun picOf(f: File, k: Clip?): Bitmap? {
        if (k != null && k.midway) { val l = File(f.path + ".last"); if (l.exists()) try { Photos.decode(l)?.let { return it } } catch (e: Throwable) {} }
        val b = Photos.decode(f); return if (k != null && k.midway && b != null) Videos.still(this, k, b.width, b.height) ?: b else b }
    private fun enter(o: Sets.One, fresh: Boolean, first: Bitmap? = null) {
        if (cur != o.dir.name) keep(); forget(); val id = o.dir.name; if (fresh) try { work.execute { sets.tidy(id) } } catch (e: RejectedExecutionException) {}
        cur = o.dir.name; curKey = o.key; curTime = o.time; sp.edit().putString("cur", cur).apply()
        view.locked = o.locked
        val ps = (0 until o.n).map { Page(o.file(it), o.poses.getOrElse(it) { "" }, sets.clip(o, it), o.lights.getOrElse(it) { 0 }) }; if (first != null) ps.getOrNull(o.at)?.give(first)
        val v = ps.getOrNull(o.at.coerceIn(0, maxOf(0, ps.size - 1)))?.clip != null
        view.setPages(ps, o.at); film(fresh); lockLook(); if (fresh && (first != null || v)) firstHint()
        setBar(barWant); near(fresh && first == null && !v); sync(); showCount(); hero.done()
    }
    private fun resume(o: Sets.One) {
        val me = ++job; if (o.dir.name == cur) { hero.off(); closeGallery(); return }
        keep(); val now = System.currentTimeMillis()
        work.execute {
            val q = sets.get(o.dir.name) ?: o   // อ่านท่าล่าสุดจากเครื่อง รายการบนจออาจเก่ากว่า
            sets.save(o.dir.name, q.poses, q.at, q.locked, q.key, now, q.times, q.lights, q.ids); val n = sets.get(o.dir.name); val first = n?.let { firstOf(it) }
            ui.post { if (me != job || isDestroyed) return@post; closeGallery()
                if (n == null) hero.off(); if (n == null) say(s("เปิดชุดนี้ไม่ได้ ไฟล์ถูกลบไปแล้ว", "This set could not be opened. Its files are gone.")) else enter(n, false, first) }
        }
    }

    /** โหลดรูปที่ดูอยู่ก่อน แล้วเตรียมรูปข้างๆ ไว้ให้ปัดได้ทันที รูปไกลปล่อยออกจากความจำ */
    private var lastAt = 0; private var hinted = -99999L   // คำแนะนำทีละเรื่อง อันใหม่ไม่ทับอันที่เพิ่งขึ้น
    private fun near(hint: Boolean = false) {
        val ps = view.pages; val i = view.at
        ps.forEachIndexed { k, p -> if (abs(k - i) > 1) p.drop() }
        val roomy = !(getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice
        val on = if (i >= lastAt) 1 else -1; lastAt = i   // ทางที่กำลังปัดไปมาก่อน
        for (k in listOf(i, i + on, i - on)) { val p = ps.getOrNull(k) ?: continue; if (p.bmp != null || p.bad || p.loading || k != i && !roomy) continue
            p.loading = true
            try { eyes.execute { try {
                if (view.pages !== ps || abs(view.at - k) > 1 || p.bmp != null) return@execute
                // ปัดเร็วจนรูปยังไม่ทัน: ขึ้นภาพหยาบให้เห็นก่อน แล้วค่อยคมเต็ม
                if (view.at == k && p.clip == null && p.plain) { val q = try { Photos.decode(p.file, 800) } catch (e: Throwable) { null }; if (q != null) ui.post { if (!isDestroyed && view.pages === ps && p.bmp == null) { p.give(q); p.rough = true; view.loaded(p); sync() } } }
                val b = try { picOf(p.file, p.clip) } catch (e: Throwable) { null }
                ui.post {
                    if (isDestroyed || view.pages !== ps || abs(view.at - k) > 1) return@post
                    if (b == null) { p.bad = true; if (k == view.at) say(s("เปิดรูปนี้ไม่ได้ ลองเลือกรูปใหม่", "This photo could not be opened. Try choosing it again.")) }
                    else { p.give(b); p.rough = false; view.loaded(p); if (k == view.at) { sync(); if (hint) firstHint() } }
                }
            } finally { p.loading = false; ui.post { if (!isDestroyed && view.pages === ps && view.at == k && p.bmp == null && !p.bad && !p.loading) near() } } } } catch (e: RejectedExecutionException) { p.loading = false } }
    }

    // ---------- แตะรูปแล้วรูปนั้นขยายขึ้นมาเต็มจอทันที ระหว่างรอไฟล์จริง ----------
    lateinit var hero: Hero
    inner class Hero : View(this) {
        private var b: Bitmap? = null; private val from = RectF(); private var t = 0f; private val pen = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG); private var run: ValueAnimator? = null; private val at = RectF(); private val m = Matrix()
        init { visibility = GONE; isClickable = true; elevation = dp(7).toFloat(); outlineProvider = null }
        fun on(c: View?) { val img = when (c) { is Gallery.Cell -> c.img; is ImageView -> c; else -> null }; val q = gallery.face(img); if (img == null || q == null) return; val l = IntArray(2); img.getLocationInWindow(l); val z = IntArray(2); root.getLocationInWindow(z)
            b = q; from.set(l[0] - z[0].toFloat(), l[1] - z[1].toFloat(), l[0] - z[0] + img.width.toFloat(), l[1] - z[1] + img.height.toFloat()); t = 0f; animate().cancel(); alpha = 1f; visibility = VISIBLE
            run?.cancel(); run = ValueAnimator.ofFloat(0f, 1f).apply { duration = 220; interpolator = android.view.animation.DecelerateInterpolator(1.6f); addUpdateListener { t = it.animatedValue as Float; invalidate() }; start() } }
        fun off() { run?.cancel(); animate().cancel(); visibility = GONE; b = null }
        /** รูปจริงขึ้นแล้ว: รอให้ขยายสุดก่อน แล้วจางออก */
        fun done() { if (visibility != VISIBLE) return; val left = ((1f - t) * 220).toLong(); animate().alpha(0f).setStartDelay(left + 30).setDuration(120).withEndAction { off() }.start() }
        override fun onDraw(c: Canvas) { val q = b ?: return; c.drawColor((bg and 0xFFFFFF) or ((255 * t).toInt() shl 24)); val w = width.toFloat(); val h = height.toFloat(); val k = minOf(w / q.width, h / q.height); val fw = q.width * k; val fh = q.height * k
            fun mix(x: Float, y: Float) = x + (y - x) * t
            at.set(mix(from.left, (w - fw) / 2), mix(from.top, (h - fh) / 2), mix(from.right, (w + fw) / 2), mix(from.bottom, (h + fh) / 2))
            val z = mix(maxOf(from.width() / q.width, from.height() / q.height), k); m.setScale(z, z); m.postTranslate(at.centerX() - q.width * z / 2, at.centerY() - q.height * z / 2); c.save(); c.clipRect(at); c.drawBitmap(q, m, pen); c.restore() }
    }

    // ---------- ปิดไฟล์ ----------
    private var back: (() -> Unit)? = null; private var sweep: String? = null
    private val undoOver = Runnable { forget() }
    /** หมดเวลาเอากลับ (หรือเปิดอย่างอื่นแล้ว): ลบสำเนาที่ไม่ใช้ */
    private fun forget() { ui.removeCallbacks(undoOver); if (::undoBox.isInitialized) undoBox.visibility = View.GONE; back = null; val g = sets.hidden; if (g.isNotEmpty()) { try { work.execute { sets.purge(g); if (sets.hidden === g) { sets.hidden = emptySet(); sp.edit().remove("gone").apply() } } } catch (e: RejectedExecutionException) {} }; val k = sweep ?: return; sweep = null; try { work.execute { sets.sweep(k) } } catch (e: RejectedExecutionException) {} }
    /** เอาไฟล์ที่ดูอยู่ออกจากจอ · เป็นชุดก็เอาออกเฉพาะไฟล์นี้ · ไฟล์จริงในมือถือไม่ถูกลบ */
    private fun takeOut(all: Boolean = false) {
        val ps = view.pages; if (ps.isEmpty()) return; val i = view.at; val p = ps[i]; val id = cur; val key = curKey; hush(); hideTip(); dropScrub(); keep(); forget(); ++job
        val video = p.clip != null; undoText.text = if (all && ps.size > 1) s("ปิดทั้งหมดแล้ว", "All closed") else if (video) s("ปิดวิดีโอแล้ว", "Video closed") else s("ปิดรูปแล้ว", "Photo closed")
        if (all || ps.size == 1) { cur = ""; curKey = ""; sp.edit().remove("cur").apply(); setBar(false); view.locked = false; view.setPages(emptyList(), 0); film(false); lockLook(); sync(); showCount()
            back = { sets.get(id)?.let { resume(it) } ?: say(s("เลิกทำไม่ได้แล้ว เปิดไฟล์นั้นใหม่อีกครั้ง", "It can no longer be brought back. Open the file again.")) } }
        else { swap(ps.filter { it !== p }, minOf(i, ps.size - 2), key.split("|").let { k -> if (k.size == ps.size) k.filterIndexed { n, _ -> n != i }.joinToString("|") else key }); sweep = id
            back = { if (cur == id) { sweep = null; swap(view.pages.toMutableList().apply { add(minOf(i, size), p) }, i, key) } } }
        undoBox.visibility = View.VISIBLE; ui.postDelayed(undoOver, 8000)
    }
    /** เปิดหลายไฟล์อยู่: ให้เลือกว่าเอาออกแค่ไฟล์นี้หรือทั้งชุด */
    lateinit var outBox: LinearLayout; lateinit var outOne: TextView; lateinit var outAll: TextView
    private fun askOut() {
        val was = outBox.visibility == View.VISIBLE; hideTip(); if (was) return
        val n = view.pages.size; outOne.text = s("ปิดไฟล์นี้", "Close this file"); outAll.text = s("ปิดทั้งหมด $n ไฟล์", "Close all $n files"); outBox.layoutParams.width = -2
        outBox.measure(View.MeasureSpec.makeMeasureSpec(if (tall) sideRoom() else bar.layoutParams.width, View.MeasureSpec.AT_MOST), 0)
        outBox.layoutParams = outBox.layoutParams.apply { width = outBox.measuredWidth }; by(outBtn, outBox, outBox.measuredWidth, outBox.measuredHeight); outBox.visibility = View.VISIBLE; hideCount.run()
    }
    private fun bringBack() { val f = back; back = null; f?.invoke(); forget() }
    private fun swap(l: List<Page>, at: Int, key: String) { curKey = key; view.setPages(l, at); film(false); lockLook(); near(); sync(); keep(); showCount(); val k = cur; try { work.execute { sets.cover(k) } } catch (e: RejectedExecutionException) {} }

    // ---------- ปุ่มและไอคอนลอย ----------
    private fun sync() {
        val has = view.pages.isNotEmpty()
        val e = if (has) View.GONE else View.VISIBLE
        if (empty.visibility != e || barBtn.visibility == e) {
            empty.visibility = e; emptyTop.visibility = e; barBtn.visibility = if (has) View.VISIBLE else View.GONE; hat.visibility = barBtn.visibility
            root.setBackgroundColor(if (has) bg else canvas())
            if (has) barBtn.post { place() }
        }
        view.keepScreenOn = awake || has && player?.playing == true   // หน้าแรกและหน้าเลือกไฟล์ก็นับว่าใช้แอปอยู่
        // ล็อกรูป = ล็อกทิศจอด้วย วางมือถือเอียงแล้วจอไม่พลิก
        val o = if (has && view.locked) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LOCKED else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED; if (requestedOrientation != o) requestedOrientation = o
        val fit = has && view.bitmap != null && !view.pose.isFit
        fitBtn.isEnabled = fit; dim(fitBtn, fit && !view.locked); dim(flipBtn, has && !view.locked); dim(outBtn, has && !view.locked)
        fab()
    }
    private fun dim(v: View, on: Boolean) { val a = if (on) 1f else .4f; if (v.alpha != a) v.alpha = a }
    private fun canvas() = if (dark) 0xFF1E1F23.toInt() else 0xFFD6D8DD.toInt()

    /** ไอคอนลอยและไอคอนในเมนู: สีขาวมีเส้นดำรอบ จางตามแถบ "ไอคอน" เท่ากันทั้งตอนหุบและกาง · แผงเล่นวิดีโอไม่เกี่ยว */
    private fun fab() {
        val film = view.page?.clip != null; val k = "$barOpen${view.locked}$iconA$film$th"
        if (k == fabKey) return
        fabKey = k; barBtn.look(film, view.locked && !barOpen, iconA * 255 / 100)
        barBtn.contentDescription = (if (film) s("ไฟล์นี้เป็นวิดีโอ ", "This is a video. ") else s("ไฟล์นี้เป็นรูป ", "This is a photo. ")) + (if (view.locked) s("ล็อกอยู่ ", "Locked. ") else "") + if (barOpen) s("ซ่อนปุ่ม", "Hide buttons") else s("แสดงปุ่ม", "Show buttons")
    }
    private fun tinted(ic: Int, c: Int) = getDrawable(ic)!!.mutate().apply { setTint(c) }
    /** ไอคอนขาวมีขอบเงาบาง อ่านออกแม้เลื่อนพื้นหลังออกหมด */
    private fun edged(ic: Int, c: Int, big: Float = BIG): Drawable {
        val o = dp(1); val l = arrayOf(-o to 0, o to 0, 0 to -o, 0 to o)
        return LayerDrawable((l.map { tinted(ic, EDGE) } + tinted(ic, c)).toTypedArray()).apply {
            l.forEachIndexed { i, (x, y) -> setLayerInset(i, o + x, o + y, o - x, o - y) }; setLayerInset(l.size, o, o, o, o)
            if (big > 0) for (i in 0..l.size) setLayerSize(i, (getDrawable(i).intrinsicWidth * big).toInt(), (getDrawable(i).intrinsicHeight * big).toInt()) }
    }

    private fun flipBar() { barWant = !barOpen; setBar(barWant) }
    fun setBar(open: Boolean) {
        if (open == barOpen) return
        barOpen = open; bar.animate().cancel()
        if (open) { place(); bar.visibility = View.VISIBLE; bar.alpha = 0f; bar.scaleX = if (tall) 1f else .9f; bar.scaleY = if (tall) .9f else 1f; vlook(); bar.animate().alpha(iconA / 100f).scaleX(1f).scaleY(1f).setDuration(130).withEndAction(null).start() }
        else { hideTip(); vlook(); bar.animate().alpha(0f).scaleX(if (tall) 1f else .9f).scaleY(if (tall) .9f else 1f).setDuration(110).withEndAction { bar.visibility = View.INVISIBLE }.start() }
        aside(); sync()
    }

    private val fabLeft get() = sp.getBoolean("fabL", false)
    private val fabY get() = if (sp.getFloat("fabY", 0f) >= .5f) 1f else 0f
    /** ขอบบนของไอคอนลอย เว้นให้วงกลมบนหัวไม่ชนรูกล้องหน้า */
    private fun topY() = maxOf(dp(HAT + 4), cutT + dp(HAT)).toFloat()
    /** มุมล่าง: อยู่เหนือแผงเล่นวิดีโอเสมอ ทั้งตอนดูรูปและวิดีโอ */
    private fun botY() = maxOf(topY(), root.height - dp(20 + V_H + 8 + 52).toFloat())
    private fun place() {
        val w = root.width; if (w == 0) return; holdEmpty(w)
        val y = if (fabY >= .5f) botY() else topY(); val b = dp(52)
        (sheet.tag as View).let { v -> val q = v.layoutParams; val mw = if (w > dp(520)) dp(480) else -1; if (q.width != mw) { q.width = mw; v.layoutParams = q } }
        barBtn.animate().cancel(); barBtn.scaleX = 1f; barBtn.scaleY = 1f; barBtn.x = if (fabLeft) (cutL + dp(4)).toFloat() else (w - cutR - dp(4) - b).toFloat(); barBtn.y = y
        val l = listOf(openBtn, outBtn, fitBtn, flipBtn, sunBtn, lockBtn, bgBtn, bulbBtn, infoBox); val was = tall; val on = stack(l, y)
        if (!on) {
            val bw = if (w < dp(600)) w - cutL - cutR - dp(8) else (l.size + 1) * b
            bar.layoutParams.let { q -> if (q.width != bw || q.height != b) { q.width = bw; q.height = b; bar.layoutParams = q } }
            bar.x = if (fabLeft) (cutL + dp(4)).toFloat() else (w - cutR - dp(4) - bw).toFloat(); bar.y = y
            spread(l, bw); barBtn.way = if (fabLeft) R.drawable.ic_bar_right else R.drawable.ic_bar; bar.pivotX = if (fabLeft) 0f else bw.toFloat(); bar.pivotY = dp(26).toFloat()
        }
        if (was != on || laidW != w || laidH != root.height) { laidW = w; laidH = root.height; hideTip() }   // หมุนจอหรือปรับขนาดหน้าต่าง: กล่องที่เปิดค้างวางคนละที่ ปิดไปเลย
        // แถบเล่นวิดีโออยู่ด้านล่างเสมอ ข้อความกับตัวนับอยู่ด้านล่างเหนือแผงเล่น
        val f = floaters.layoutParams as FrameLayout.LayoutParams; val g = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        val vq = vbar.layoutParams; val vw = minOf(w - cutL - cutR - dp(8), dp(480)); if (vq.width != vw) { vq.width = vw; vbar.layoutParams = vq }
        vbar.x = cutL + (w - cutL - cutR - vw) / 2f; vbar.y = (root.height - dp(20) - dp(V_H)).toFloat()
        // ชุดที่มีวิดีโอปนอยู่: ตัวนับอยู่เหนือแผงเล่นตลอดทั้งชุด ปัดเจอรูปหรือซ่อนแผงก็ไม่เลื่อนขึ้นลง
        val lift = if ((vbar.visibility == View.VISIBLE || view.pages.size > 1 && view.pages.any { it.clip != null }) && pickPage.visibility != View.VISIBLE && sheet.visibility != View.VISIBLE) dp(V_H) + dp(4) else 0
        val m = if (pickPage.visibility == View.VISIBLE) dp(96) else if (lift > 0) dp(20) + lift else dp(36)
        if (f.gravity != g || f.topMargin != 0 || f.bottomMargin != m) { f.gravity = g; f.topMargin = 0; f.bottomMargin = m; floaters.layoutParams = f }
        for (v in listOf<View>(volBox, rateBox, lightPop)) if (v.visibility == View.VISIBLE) seat(v)   // กล่องที่เปิดอยู่ตามแผงเล่นไป
        slots(); aside(); fab(); hatHere()
    }
    /** พื้นที่แตะของวงกลมบนหัว: แตะหรือลากได้เหมือนไอคอนลอย */
    lateinit var hat: View
    private lateinit var corners: Corners
    /** กรอบประ 4 มุมตอนลากไอคอนลอย มุมที่ใกล้สุดเป็นสีเหลือง */
    inner class Corners : View(this) {
        var hit = -1; set(v) { if (field != v) { field = v; invalidate() } }
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(2).toFloat(); pathEffect = DashPathEffect(floatArrayOf(dp(6).toFloat(), dp(4).toFloat()), 0f) }
        override fun onDraw(c: Canvas) {
            val b = dp(52).toFloat(); val m = dp(1).toFloat(); val r = dp(14).toFloat()
            val xs = floatArrayOf((cutL + dp(4)).toFloat(), (width - cutR - dp(4)).toFloat() - b); val ys = floatArrayOf(topY(), botY())
            for (i in 0..3) { val x = xs[i and 1]; val y = ys[i shr 1]; p.color = if (i == hit) AMBER else 0xAAFFFFFF.toInt(); c.drawRoundRect(x + m, y + m, x + b - m, y + b - m, r, r, p) }
        }
    }
    private fun hatHere() { hat.x = barBtn.x; hat.y = barBtn.y - dp(HAT) }
    /** เมนูกางเป็นแถวตั้งอยู่ (ถือแนวตั้ง) · เท็จ = แถวนอน (ถือแนวนอน หรือหน้าต่างเตี้ยจนแถวตั้งไม่พอ) · แถบปรับและกล่องเล็กทุกอันหันตามนี้ */
    var tall = false; private set
    private var cell = 0; private var laidW = 0; private var laidH = 0
    /** ช่วงบนล่างของเมนูแถวตั้งและกล่องข้างเมนู เว้นที่แผงเล่นวิดีโอไว้เสมอ ปัดสลับรูปกับวิดีโอแล้วปุ่มไม่ขยับ */
    private fun zone() = topY() to (root.height - dp(20 + V_H + 8)).toFloat()
    /** แถวตั้งแถวเดียวไม่แยกฝั่ง: กางลงจากมุมบน กางขึ้นจากมุมล่าง ลำดับปุ่มบนลงล่างเหมือนเดิม */
    private fun stack(l: List<View>, y: Float): Boolean {
        val b = dp(52); val n = l.size; val (z0, z1) = zone(); val up = fabY >= .5f; val gap = dp(HAT)
        val avail = if (up) y - gap - z0 else z1 - (y + b)
        val step = minOf(dp(48).toFloat(), avail / n)
        tall = root.height > root.width && step >= dp(38) && sideRoom() >= dp(56 + 14 + 48); if (!tall) return false
        cell = b; val top = if (up) y - gap - step * n else y; val end = if (up) y + b else y + b + step * n
        bar.layoutParams.let { q -> val h = Math.round(end - top); if (q.width != b || q.height != h) { q.width = b; q.height = h; bar.layoutParams = q } }
        bar.x = barBtn.x; bar.y = top; bar.pivotX = b / 2f; bar.pivotY = y + b / 2f - top; barBtn.way = if (up) R.drawable.ic_bar_up else R.drawable.ic_bar_down; val h = step.toInt()
        l.forEachIndexed { i, v -> val q = v.layoutParams; if (q.width != b || q.height != h) { q.width = b; q.height = h; v.layoutParams = q }; v.x = 0f; v.y = (if (up) step * i else b + step * i) }
        return true
    }
    /** แถวนอน: ปุ่มทุกตัวรวมไอคอนลอยห่างเท่ากัน ขอบซ้ายขวาเท่ากัน แถบจึงอยู่กลางจอพอดีโดยไอคอนลอยไม่ต้องขยับ */
    private fun spread(l: List<View>, bw: Int) {
        val b = dp(52); val gap = (bw - b) / l.size.toFloat(); val cw = minOf(b.toFloat(), gap).toInt(); cell = cw; val from = if (fabLeft) 1 else 0
        l.forEachIndexed { i, v -> val q = v.layoutParams; if (q.width != cw || q.height != b) { q.width = cw; q.height = b; v.layoutParams = q }; v.x = b / 2f + gap * (i + from) - cw / 2f; v.y = 0f }
    }
    /** ข้อความลอยหลบไปอีกฝั่ง เฉพาะตอนเมนูแถวตั้งยาวลงมาถึง (จอเตี้ย) */
    private fun aside() {
        val f = floaters.layoutParams as FrameLayout.LayoutParams; val h = dp(if (offerBox.visibility == View.VISIBLE) 190 else 76)
        val hit = tall && barOpen && bar.y + bar.layoutParams.height > root.height - f.bottomMargin - h
        val l = if (!hit) dp(20) else if (fabLeft) dp(62) else dp(8); val r = if (!hit) dp(20) else if (fabLeft) dp(8) else dp(62)
        val m = (l + r) / 2; floaters.translationX = (l - r) / 2f; if (f.leftMargin != m || f.rightMargin != m) { f.leftMargin = m; f.rightMargin = m; floaters.layoutParams = f }   // จัดกลางในที่ว่างข้างเมนู
        val w = minOf(dp(300), root.width - l - r); offerBox.layoutParams.let { q -> if (q.width != w) { q.width = w; offerBox.layoutParams = q } }
    }
    /** ลากไอคอนไปวางได้ 4 มุม ปล่อยแล้วเลื่อนเข้ามุมที่ใกล้สุด · กดค้างเฉยๆ ขึ้นชื่อปุ่ม */
    private val drag = object : View.OnTouchListener {
        var ox = 0f; var oy = 0f; var sx = 0f; var sy = 0f; var on = false; var held = false
        val slop by lazy { ViewConfiguration.get(this@MainActivity).scaledTouchSlop * 1.3f }
        val show = Runnable { if (!on) { held = true; label(barBtn, if (barOpen) s("ซ่อนปุ่ม", "Hide buttons") else s("แสดงปุ่ม", "Show buttons"), true) } }
        private fun near(v: View) = (if (v.x + v.width / 2f < root.width / 2f) 0 else 1) + (if (v.y >= (topY() + botY()) / 2f) 2 else 0)
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { v.animate().cancel(); ox = e.rawX; oy = e.rawY; sx = v.x; sy = v.y; on = false; held = false; v.isPressed = true; ui.removeCallbacks(show); ui.postDelayed(show, ViewConfiguration.getLongPressTimeout().toLong()) }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - ox; val dy = e.rawY - oy
                    if (!on && hypot(dx, dy) > slop) { ui.removeCallbacks(show); if (held) { held = false; hideTip() }; on = true; v.isPressed = false; setBar(false); corners.hit = near(v); corners.visibility = View.VISIBLE; v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); v.animate().scaleX(1.25f).scaleY(1.25f).setDuration(100).start() }
                    if (on) { v.x = (sx + dx).coerceIn(0f, (root.width - v.width).toFloat()); v.y = (sy + dy).coerceIn(topY(), botY()); corners.hit = near(v); fab(); hatHere() }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    ui.removeCallbacks(show); v.isPressed = false; corners.visibility = View.GONE
                    if (!on) { if (held) { held = false; ui.removeCallbacks(tipOff); ui.postDelayed(tipOff, 1200L) } else if (e.actionMasked == MotionEvent.ACTION_UP) v.performClick() }
                    else {
                        val k = near(v); val left = (k and 1) == 0; val bot = (k and 2) != 0
                        sp.edit().putBoolean("fabL", left).putFloat("fabY", if (bot) 1f else 0f).apply()
                        val toX = if (left) (cutL + dp(4)).toFloat() else (root.width - cutR - dp(4) - v.width).toFloat(); val toY = if (bot) botY() else topY()
                        v.animate().scaleX(1f).scaleY(1f).x(toX).y(toY).setDuration(180).withEndAction { place(); if (view.pages.isNotEmpty()) setBar(barWant) }.start()
                    }
                    on = false
                }
            }
            return true
        }
    }

    private val COUNT_MS = 2000L
    private val hideCount = Runnable { counter.visibility = View.GONE }
    /** ตัวนับ ‹ 1 / 3 › โผล่ตอนเปิดชุดหรือเปลี่ยนไฟล์แล้วหายไปเอง ไม่เกี่ยวกับว่าเมนูกางหรือหุบ */
    private fun showCount() {
        if (!::undoBox.isInitialized) return
        ui.removeCallbacks(hideCount); val n = view.pages.size
        // เปิดไฟล์เดียวไม่มีตัวนับ · มีกล่องเล็กเปิดอยู่ก็หลบให้ก่อน
        if (n < 2 || pickPage.visibility == View.VISIBLE || sheet.visibility == View.VISIBLE || popOpen) { counter.visibility = View.GONE; return }
        countText.text = "${view.at + 1} / $n"; countText.contentDescription = s("ไฟล์ที่ ${view.at + 1} จาก $n", "File ${view.at + 1} of $n")
        prevBtn.isEnabled = view.at > 0; nextBtn.isEnabled = view.at < n - 1; dim(prevBtn, view.at > 0); dim(nextBtn, view.at < n - 1)
        counter.visibility = View.VISIBLE; ui.postDelayed(hideCount, COUNT_MS)
    }

    private fun toggleLock() { view.locked = !view.locked; lockLook(); sync(); keep()
        tell(lockBtn, if (view.locked) s("ล็อกแล้ว ภาพไม่ขยับ", "Locked. The picture stays still") else s("ปลดล็อกแล้ว", "Unlocked")) }
    private fun lockLook() {
        val on = view.locked; lockBtn.setImageDrawable(edged(if (on) R.drawable.ic_lock else R.drawable.ic_unlock, if (on) AMBER else -1)); name(lockBtn, if (on) s("ปลดล็อก", "Unlock") else s("ล็อก", "Lock"))
        flipBtn.setImageDrawable(edged(R.drawable.ic_flip, if (view.pose.flip) AMBER else -1))
    }
    private val labels = HashMap<View, String>()
    private val labeled = HashSet<View>()
    /** กดค้างที่ปุ่มไหน ชื่อปุ่มนั้นขึ้นข้างปุ่ม (ไม่ใช้ tooltip ของระบบที่บังปุ่มอื่น) */
    private fun name(b: View, n: String) {
        b.contentDescription = n; b.tooltipText = null; labels[b] = n
        if (b === sunBtn || b === volBtn || b === backStep || b === fwdStep || b === barBtn || ::resetBtn.isInitialized && b === resetBtn || !labeled.add(b)) return
        var held = false
        b.setOnLongClickListener { held = true; labels[b]?.let { label(b, it, true) }; true }
        b.setOnTouchListener { _, e -> if (held && (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL)) { held = false; ui.removeCallbacks(tipOff); ui.postDelayed(tipOff, 1200L) }; false }
    }
    private fun label(b: View, t: String, stay: Boolean) {
        ui.removeCallbacks(tipOff); tip.text = t; tip.layoutParams.width = -2
        val inBar = b === barBtn || b.parent === bar || b === infoBtn
        val maxW = if (inBar && tall) sideRoom() else root.width - dp(16)
        tip.measure(View.MeasureSpec.makeMeasureSpec(maxW, View.MeasureSpec.AT_MOST), 0)
        val w = tip.measuredWidth; val h = tip.measuredHeight; tip.layoutParams = tip.layoutParams.apply { width = w }
        val l = IntArray(2); b.getLocationInWindow(l); val z = IntArray(2); root.getLocationInWindow(z)
        val cx = l[0] - z[0] + b.width / 2f; val cy = l[1] - z[1] + b.height / 2f
        val lim = (vbar.y - dp(8)).coerceAtMost((root.height - dp(8)).toFloat())
        if (inBar && tall) { tip.x = sideX(w); tip.y = (cy - h / 2f).coerceIn(dp(4).toFloat(), maxOf(dp(4).toFloat(), lim - h)) }
        else if (inBar) { tip.x = (cx - w / 2f).coerceIn(dp(8).toFloat(), maxOf(dp(8), root.width - w - dp(8)).toFloat()); beside(tip, h) }
        else { tip.x = (cx - w / 2f).coerceIn(dp(8).toFloat(), maxOf(dp(8), root.width - w - dp(8)).toFloat()); tip.y = (if (b === muteBtn || b === lightPop.reset) (l[1] - z[1] - h - dp(8)).toFloat() else vbar.y - h - dp(8)).coerceIn(dp(4).toFloat(), maxOf(dp(4).toFloat(), lim - h)) }
        tip.visibility = View.VISIBLE; if (!stay) ui.postDelayed(tipOff, 1200L)
    }
    private fun free(b: View, f: () -> Unit) { if (view.locked) tell(b, s("ล็อกอยู่ แตะแม่กุญแจเพื่อปลดล็อก", "Locked. Press the lock first")) else f() }

    private val tipOff = Runnable { tip.visibility = View.GONE }
    private fun hideTip() { ui.removeCallbacks(tipOff); tip.visibility = View.GONE; outBox.visibility = View.GONE; colorBox.visibility = View.GONE; volBox.visibility = View.GONE; rateBox.visibility = View.GONE; lightPop.visibility = View.GONE; awakePop.visibility = View.GONE }
    private val popOpen get() = listOf(outBox, colorBox, volBox, rateBox, lightPop, awakePop).any { it.visibility == View.VISIBLE }
    /** ทุกกล่องที่โผล่จากเมนูอยู่กลางเมนู (จอแนวตั้ง = กลางจอ) */
    private fun mid(w: Int) = bar.x + (bar.layoutParams.width - w) / 2f
    private fun beside(v: View, h: Int) { val lim = if (vbar.visibility == View.VISIBLE) vbar.y - dp(8) else (root.height - dp(8)).toFloat(); val over = bar.y - h - dp(HAT + 3); val under = bar.y + bar.layoutParams.height + dp(8); val fits = under + h <= lim
        v.y = (if (if (fabY >= .5f) over >= dp(8) || !fits else !fits && over >= dp(8)) over else under).coerceIn(dp(4).toFloat(), maxOf(dp(4).toFloat(), lim - h)) }
    /** ที่ว่างด้านข้างเมนูแถวตั้ง */
    private fun sideRoom() = root.width - cutL - cutR - dp(4 + 52 + 6 + 8)
    private fun sideX(w: Int) = if (fabLeft) barBtn.x + dp(52 + 6) else barBtn.x - dp(6) - w
    private fun level(b: View, h: Int): Float { val v = if (b === infoBtn) infoBox else b; val (z0, z1) = zone(); return (bar.y + v.y + v.layoutParams.height / 2f - h / 2f).coerceIn(z0, maxOf(z0, z1 - h)) }
    /** กล่องและคำอธิบายที่มาจากปุ่มในเมนู: แถวตั้ง = อยู่ข้างปุ่มที่กด · แถวนอน = กลางเมนู ใต้หรือเหนือแถว */
    private fun by(b: View, v: View, w: Int, h: Int) {
        if (tall) { v.x = sideX(w); v.y = level(b, h) } else { v.x = mid(w).coerceIn(dp(8).toFloat(), maxOf(dp(8), root.width - w - dp(8)).toFloat()); beside(v, h) } }
    /** ข้อความสั้นข้างปุ่มที่กด แล้วหายไปเอง */
    private fun tell(b: View, t: String) {
        hideTip(); tip.text = t; tip.layoutParams.width = -2; tip.measure(View.MeasureSpec.makeMeasureSpec(if (tall) sideRoom() else root.width - dp(16), View.MeasureSpec.AT_MOST), 0)
        tip.layoutParams = tip.layoutParams.apply { width = tip.measuredWidth }; by(b, tip, tip.measuredWidth, tip.measuredHeight); tip.visibility = View.VISIBLE
        ui.postDelayed(tipOff, 1300L + t.length * 45)
    }
    // ---------- หน้าจอไม่ดับ ----------
    /** ช่องเรียงกันที่ขนาดตัวหนังสือคงที่: ความกว้างคิดจากคำที่ยาวกว่าของสองภาษา สลับภาษาแล้วช่องไม่ขยับ · ไม่พอจริงๆ วางเป็นแถวลงมา ไม่ย่อตัวหนังสือ */
    open inner class Fair(val pairs: List<Pair<String, String>>) : LinearLayout(this) {
        var stacked = false; private set
        /** เรียงลงมาเสมอ (กล่องข้างเมนูแถวตั้ง) */
        var stand = false; set(v) { if (field != v) { field = v; requestLayout() } }
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private fun need(): List<Int> { p.typeface = bold; p.textSize = full(16f).toFloat(); return pairs.map { kotlin.math.ceil(maxOf(p.measureText(it.first), p.measureText(it.second))).toInt() + dp(16) } }
        fun wide() = need().max() + dp(8 + 16)
        init { isBaselineAligned = false; setPadding(dp(4), dp(4), dp(4), dp(4)) }
        override fun onMeasure(w: Int, h: Int) {
            val n = childCount; val room = MeasureSpec.getSize(w) - paddingLeft - paddingRight; val need = need()
            stacked = stand || need.sum() > room; orientation = if (stacked) VERTICAL else HORIZONTAL; val even = need.max() * n <= room; val more = maxOf(0, room - need.sum()) / n
            for (k in 0 until n) { val c = getChildAt(k); val q = c.layoutParams as LayoutParams; q.weight = 0f; q.height = dp(48); q.width = if (stacked) -1 else if (even) room * (k + 1) / n - room * k / n else if (k == n - 1) room - (0 until n - 1).sumOf { (getChildAt(it).layoutParams as LayoutParams).width } else need[k] + more; c.forceLayout() }
            super.onMeasure(w, h)
        }
    }
    private fun choices(vararg p: Pair<String, String>) = p.toList()
    private val awakeWords = choices("ปิด" to "Off", "แอปนี้" to "This app", "ทุกแอป" to "All apps")
    /** ช่องที่ใช้อยู่เป็นสีน้ำเงิน ใช้ทั้งในหน้าตั้งค่าและกล่องใต้หลอดไฟ */
    inner class Pick3(words: List<Pair<String, String>>, press: (Int) -> Unit) : Fair(words) {
        var ink = -1; private var on = -1
        init { for (k in words.indices) addView(text(16f).fixed(16f).mid().apply { gravity = Gravity.CENTER; isClickable = true; isFocusable = true; setOnClickListener { press(k) } }, LayoutParams(0, dp(48))) }
        private val thin = Paint()
        /** เส้นคั่นเฉพาะระหว่างสองช่องที่ยังไม่ได้เลือก */
        override fun dispatchDraw(c: Canvas) { super.dispatchDraw(c); val h = dp(19) / 2f; val t = dp(1) / 2f; thin.color = 0x59000000 or (ink and 0xFFFFFF)
            if (stacked) { for (k in 1..2) if (on != k && on != k - 1) { val y = getChildAt(k).top; c.drawRect(width / 2f - 2 * h, y - t, width / 2f + 2 * h, y + t, thin) }; return }
            for (k in 1..2) if (on != k && on != k - 1) { val x = getChildAt(k).left; c.drawRect(x - t, height / 2f - h, x + t, height / 2f + h, thin) } }
        fun words() { pairs.forEachIndexed { k, t -> (getChildAt(k) as TextView).text = if (th) t.first else t.second } }
        fun look(m: Int) { on = m; invalidate(); for (k in 0..2) (getChildAt(k) as TextView).apply { isSelected = k == m; setTextColor(if (k == m) -1 else ink); typeface = if (k == m) bold else reg; background = round(if (k == m) Gallery.MAIN else 0, if (this@Pick3 === awakePop) 22 else 10, 0x33808080) } }
    }
    /** ภาษาแบบ iPhone: สองช่องกว้างเท่ากัน แผ่นน้ำเงินอยู่ใต้ภาษาที่ใช้ แตะแล้วแผ่นเลื่อนไป ที่แตะสูง 48dp */
    inner class Pick2 : LinearLayout(this) {
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG); private var at = -1f; private var go: android.animation.ValueAnimator? = null
        init {
            isBaselineAligned = false; setWillNotDraw(false)
            for ((k, t) in listOf("ไทย", "English").withIndex()) addView(text(16f).fixed(16f).mid().apply { text = t; gravity = Gravity.CENTER; isClickable = true; isFocusable = true; setOnClickListener { if (th != (k == 0)) swapLang() } }, LayoutParams(dp(80), dp(48)))
            getChildAt(0).contentDescription = "ไทย"; getChildAt(1).contentDescription = "English"
        }
        /** วัดด้วยตัวหนังสือจริงของเครื่อง รวมถึงมือถือที่เปิดตัวหนาทั้งระบบ */
        private val ruler = text(16f, bold).fixed(16f)
        private fun wide(s: String) = kotlin.math.ceil(ruler.paint.measureText(s)).toInt()
        /** สองช่องเท่ากันเสมอ ข้างคำเหลือข้างละ 14dp (จอแคบสุด 11dp) · ที่ไม่พอใช้คำสั้นลงแทนการบีบช่อง คืนค่าว่าพอไหม */
        fun fit(room: Int): Boolean {
            val ways = listOf(Triple("ไทย", "English", 28), Triple("ไทย", "EN", 28), Triple("TH", "EN", 28), Triple("TH", "EN", 22)); fun one(k: Triple<String, String, Int>) = maxOf(wide(k.first), wide(k.second)) + dp(k.third)
            val k = ways.firstOrNull { one(it) * 2 <= room } ?: ways.last(); val w = one(k)
            for ((i, s) in listOf(k.first, k.second).withIndex()) (getChildAt(i) as TextView).apply { layoutParams.width = w; if (text.toString() != s) text = s; forceLayout() }
            forceLayout(); return w * 2 <= room
        }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val top = dp(6).toFloat(); val h = height - 2 * top; val m = dp(2).toFloat(); val first = getChildAt(0).width.toFloat(); val k = maxOf(0f, at)
            pen.clearShadowLayer(); pen.color = if (dark) 0xFF2F3A63.toInt() else 0xFFDCE4FC.toInt(); c.drawRoundRect(0f, top, w, top + h, h / 2, h / 2, pen)
            val x = first * k; val half = first + (w - first - first) * k; pen.setShadowLayer(dp(3).toFloat(), 0f, dp(1).toFloat(), 0x33000000); pen.color = Gallery.MAIN
            c.drawRoundRect(x + m, top + m, x + half - m, top + h - m, h / 2 - m, h / 2 - m, pen)
        }
        fun look() {
            val to = if (th) 0f else 1f; go?.cancel()
            if (at < 0 || !isShown) { at = to; invalidate() } else if (at != to) go = android.animation.ValueAnimator.ofFloat(at, to).apply { duration = 200; addUpdateListener { at = it.animatedValue as Float; this@Pick2.invalidate() }; start() }
            for (k in 0..1) (getChildAt(k) as TextView).apply { val on = th == (k == 0); isSelected = on; setTextColor(if (on || dark) -1 else 0xFF212529.toInt()); typeface = if (on) bold else reg }
        }
    }
    /** ชื่อกับสองช่องอยู่แถวเดียวกันเสมอ ทุกขนาดจอและตัวหนังสือ วัดจากชื่อที่ยาวกว่าของสองภาษา สลับแล้วไม่ขยับ */
    inner class LangBox : LinearLayout(this) {
        init { isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL; langBtn.setPadding(langBtn.paddingLeft, langBtn.paddingTop, 0, langBtn.paddingBottom); addView(langBtn, LayoutParams(0, -2, 1f)); addView(langSet, LayoutParams(-2, -2).apply { rightMargin = dp(edge + 4) }) }
        override fun onMeasure(w: Int, h: Int) {
            val name = listOf("ภาษา", "Language").maxOf { langBtn.label.paint.run { kotlin.math.ceil(measureText(it)).toInt() } }; val room = MeasureSpec.getSize(w) - name - dp(16 + 8 + edge + 4)
            val icon = langSet.fit(room - dp(24 + 12)); if (!icon) langSet.fit(room - dp(12))
            val v = if (icon) View.VISIBLE else View.GONE; if (langBtn.icon.visibility != v) langBtn.icon.visibility = v
            super.onMeasure(w, h)
        }
    }
    private fun bulb() = if (awake) R.drawable.ic_bulb_on else R.drawable.ic_bulb
    private var noteQuiet = false; private var wantAwake = -1
    private fun awakeLook() {
        val m = Awake.mode(this); awakePop.look(m)
        bulbBtn.setImageDrawable(edged(bulb(), if (m == 2) AMBER else -1)); name(bulbBtn, s("ไม่ให้หน้าจอดับ: ", "Keep screen on: ") + (awakePop.getChildAt(m) as TextView).text)
        awakeLine.icon.setImageResource(bulb()); awakeLine.icon.imageTintList = ColorStateList.valueOf(if (m == 2) (if (dark) AMBER else 0xFFE8A200.toInt()) else awakeLine.soft)
        noteQuiet = true; awakeRow.isChecked = m > 0; allRow.isChecked = m == 2; noteRow.isChecked = Awake.noteOn(this); noteQuiet = false; allLine.alpha = if (m > 0) 1f else .4f; allLine.isEnabled = m > 0; allRow.isEnabled = m > 0; noteLine.alpha = if (m == 2) 1f else .4f; noteHint.alpha = if (m == 2) 1f else .55f; noteLine.isEnabled = m == 2; noteRow.isEnabled = m == 2; demo.invalidate(); sync()
    }
    private fun toggleAwake() {
        val was = awakePop.visibility == View.VISIBLE; hideTip(); if (was) return
        awakePop.stand = tall
        val w = if (tall) minOf(awakePop.wide(), sideRoom()) else minOf(dp(304), bar.layoutParams.width).let { q -> awakePop.measure(View.MeasureSpec.makeMeasureSpec(q, View.MeasureSpec.EXACTLY), 0); if (awakePop.stacked) minOf(dp(360), bar.layoutParams.width) else q }; awakePop.layoutParams = awakePop.layoutParams.apply { width = w }; awakePop.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), 0); by(bulbBtn, awakePop, w, awakePop.measuredHeight); awakePop.visibility = View.VISIBLE; hideCount.run()
    }
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
    /** เลือกทั้งโทรศัพท์ครั้งแรก Android ให้เปิดสวิตช์อนุญาตก่อน กลับมาแล้วทำต่อเอง (backAwake) */
    private fun askAwake(m: Int, menu: Boolean) {
        if (Awake.needs(this, m)) {
            try { startActivity(Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))); wantAwake = m; outside = true; toast(s("เปิดสวิตช์ให้ FreeTurn แล้วกดย้อนกลับ", "Turn the switch on for FreeTurn, then go back")) }
            catch (e: Exception) { toast(s("มือถือเครื่องนี้ไม่มีหน้าอนุญาต ใช้ในแอปนี้ได้", "This phone has no page to allow this. You can still use it in this app")) }
            awakeLook(); return
        }
        if (m == 2 && Awake.mode(this) != 2 && Awake.low(this)) { toast(s("แบตเหลือน้อย เสียบชาร์จก่อนถึงจะใช้กับทุกแอปได้", "The battery is low. Plug in the charger to use this in all apps")); awakeLook(); return }
        if (!Awake.set(this, m)) { toast(s("มือถือเครื่องนี้ไม่ยอมให้เปลี่ยนเวลาดับจอ", "This phone did not allow the change")); awakeLook(); return }
        awakeLook()
        if (menu) tell(bulbBtn, listOf(s("หน้าจอจะดับตามปกติ", "Screen turns off as usual"), s("หน้าจอจะไม่ดับตอนใช้แอปนี้", "Screen stays on in this app"), s("หน้าจอจะไม่ดับ ไม่ว่าใช้แอปไหน", "Screen stays on in every app"))[m])
        if (m == 2 && Build.VERSION.SDK_INT >= 33 && sp.getBoolean("awNote", true) && !has(Manifest.permission.POST_NOTIFICATIONS) && !sp.getBoolean("askNote", false)) { sp.edit().putBoolean("askNote", true).apply(); requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 3) }
    }
    private fun backAwake() {
        Awake.onChange = { ui.post { if (!isDestroyed) awakeLook() } }; Awake.sync(this)
        val m = wantAwake; wantAwake = -1
        if (m >= 0) { if (Awake.can(this)) askAwake(m, sheet.visibility != View.VISIBLE) else toast(s("ยังไม่ได้อนุญาต หน้าจอยังเหมือนเดิม", "Not allowed yet. Nothing was changed")) }
        awakeLook()
    }
    private fun setNote(on: Boolean) {
        Awake.setNote(this, on)
        if (on && !Awake.noteOn(this)) { if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS) && shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 3)
            else try { startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)); outside = true } catch (e: Exception) {} }
        awakeLook()
    }

    // ---------- สีพื้นหลัง ----------
    private fun setBg(c: Int) { sp.edit().putInt("bg", c).apply(); if (view.pages.isNotEmpty()) { root.setBackgroundColor(c); window.setBackgroundDrawable(ColorDrawable(c)) }; swatches.forEach { it.invalidate() }; demo.invalidate() }
    private val mine get() = sp.getInt("bgMine", 0xFFE9DCC3.toInt())
    private fun toggleColors() {
        if (colorBox.visibility == View.VISIBLE) { hideTip(); return }
        hideTip(); picker.visibility = View.GONE; showColors()
    }
    private fun showColors() {
        if (tall) {   // วงสีเรียงลงมาข้างปุ่ม ช่องเลือกสีเองกางไปทางกลางจอ วงสีอยู่ที่เดิม
            turnColors(true); val pw = minOf(dp(230), sideRoom() - dp(56 + 14)); picker.layoutParams = (picker.layoutParams as LinearLayout.LayoutParams).apply { width = pw; height = dp(200) }
            colorBox.layoutParams = colorBox.layoutParams.apply { width = -2 }; val any = View.MeasureSpec.makeMeasureSpec(sideRoom(), View.MeasureSpec.AT_MOST); colorBox.measure(any, 0); by(bgBtn, colorBox, colorBox.measuredWidth, colorBox.measuredHeight)
            colorBox.visibility = View.VISIBLE; swatches.forEach { it.invalidate() }; hideCount.run(); return
        }
        turnColors(false)
        val lim = if (vbar.visibility == View.VISIBLE) vbar.y - dp(8) else (root.height - dp(8)).toFloat()
        val room = (if (fabY >= .5f) bar.y - dp(HAT + 3) - dp(8) else lim - bar.y - dp(52 + 8)) - dp(52 + 14)   // จอเตี้ยก็ไม่ล้น ไม่ทับแผงเล่น
        picker.layoutParams = (picker.layoutParams as LinearLayout.LayoutParams).apply { width = -1; height = minOf(dp(200), maxOf(dp(64), room.toInt())) }
        val w = minOf(bar.layoutParams.width, dp(320)); colorBox.layoutParams = colorBox.layoutParams.apply { width = w }
        colorBox.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), 0)
        by(bgBtn, colorBox, w, colorBox.measuredHeight); colorBox.visibility = View.VISIBLE
        swatches.forEach { it.invalidate() }; hideCount.run()
    }
    private fun turnColors(t: Boolean) {
        val want = if (t) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL; val first: View = if (t && !fabLeft) picker else swatchBox
        if (colorBox.orientation == want && colorBox.getChildAt(0) === first) return
        colorBox.orientation = want; swatchBox.orientation = if (t) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL; colorBox.removeAllViews()
        swatches.forEach { it.layoutParams = if (t) LinearLayout.LayoutParams(dp(56), dp(52)) else LinearLayout.LayoutParams(0, dp(52), 1f) }; val m = dp(6)
        swatchBox.setPadding(0, if (t) dp(4) else 0, 0, if (t) dp(4) else 0); swatchBox.layoutParams = LinearLayout.LayoutParams(if (t) -2 else -1, -2)
        picker.layoutParams = LinearLayout.LayoutParams(-1, dp(200)).apply { leftMargin = m; rightMargin = if (t) 0 else m; topMargin = if (t) m else 0; bottomMargin = if (t) m else dp(8) }
        for (v in if (first === picker) listOf<View>(picker, swatchBox) else listOf<View>(swatchBox, picker)) colorBox.addView(v)
    }
    /** ความสว่างของไฟล์ที่ดูอยู่ แต่ละไฟล์จำของตัวเอง · มีปุ่มกลับเท่าเดิมที่ปลายแถบ */
    private fun lightLook() { val v = view.page?.light ?: 0; lightPop.look(v); sunBtn.setImageDrawable(edged(R.drawable.ic_sun, if (v == 0) -1 else AMBER)) }
    /** แถบปรับความสว่างของไฟล์ที่ดูอยู่ หันตามเมนู: แถวตั้ง = ตัวเลข แถบ ปุ่มเท่าเดิม เรียงลงมา */
    inner class LightRow : LinearLayout(this) {
        val icon = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER }; val text = num(); val reset = tool { setLight(0); keep() }
        val bar = slide(200, { v, u -> if (u) setLight(if (v in 95..105) 0 else v - 100) }, { h -> if (!h) keep() })
        init { bar.value = { text.text.toString() }; reset.setImageDrawable(edged(R.drawable.ic_reset, -1)); turn(false) }
        fun turn(t: Boolean) { if (childCount > 0 && bar.stand == t) return; removeAllViews(); bar.stand = t; gravity = if (t) Gravity.CENTER_HORIZONTAL else Gravity.CENTER_VERTICAL; orientation = if (t) VERTICAL else HORIZONTAL
            if (t) { setPadding(0, dp(6), 0, dp(4)); addView(text, LayoutParams(-1, dp(36))); addView(bar, LayoutParams(dp(52), 0, 1f)); addView(reset, LayoutParams(dp(52), dp(48))) }
            else { setPadding(dp(8), 0, dp(4), 0); addView(icon, LayoutParams(dp(36), dp(52))); addView(bar, LayoutParams(0, dp(52), 1f)); addView(text, LayoutParams(dp(52), dp(52))); addView(reset, LayoutParams(dp(48), dp(52))) } }
        fun look(v: Int) { if (bar.progress != v + 100) bar.progress = v + 100; val c = if (v == 0) -1 else AMBER; icon.setImageDrawable(edged(R.drawable.ic_sun, c)); dim(reset, v != 0); reset.isEnabled = v != 0
            text.text = if (v > 0) "+$v" else "$v"; text.setTextColor(c); bar.progressTintList = ColorStateList.valueOf(c); bar.thumbTintList = ColorStateList.valueOf(c) }
        fun words() { name(reset, s("ความสว่างเท่าเดิม", "Original brightness")); bar.contentDescription = s("ความสว่าง", "Brightness") }
    }
    private fun setLight(v: Int) { if (view.page == null || view.page?.light == v) return; view.setLight(v); lightLook() }
    /** วงสีหนึ่งวง: 0 เทา 1 ขาว 2 ดำ 3 สีที่เลือกเอง */
    inner class Swatch(private val k: Int) : View(this) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val color get() = when (k) { 0 -> MID; 1 -> -1; 2 -> 0xFF000000.toInt(); else -> mine }
        val on get() = if (k == 3) bg == mine && bg != MID && bg != -1 && bg != 0xFF000000.toInt() else bg == color
        init { isClickable = true; isFocusable = true; setOnClickListener { setBg(color); picker.visibility = if (k == 3 && picker.visibility != VISIBLE) VISIBLE else GONE; if (k == 3) picker.from(mine); showColors() } }
        override fun onDraw(c: Canvas) {
            val x = width / 2f; val y = height / 2f; val r = dp(15).toFloat(); p.color = -1
            if (k == 3) { p.style = Paint.Style.STROKE; p.strokeWidth = dp(4).toFloat(); p.shader = SweepGradient(x, y, intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED), null); c.drawCircle(x, y, r, p); p.shader = null }
            p.style = Paint.Style.FILL; p.color = color; c.drawCircle(x, y, if (k == 3) dp(11).toFloat() else r, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = dp(1).toFloat(); p.color = 0x99FFFFFF.toInt(); if (k != 3) c.drawCircle(x, y, r, p)
            if (on) { p.strokeWidth = dp(2.5f).toFloat(); p.color = AMBER; c.drawCircle(x, y, dp(20).toFloat(), p) }
        }
    }
    /** ช่องเลือกสีเอง: ช่องใหญ่ = เข้มอ่อน แถบล่าง = สี ลากแล้วพื้นหลังเปลี่ยนทันที */
    inner class Picker : View(this) {
        private val hsv = floatArrayOf(40f, .16f, .91f); private val p = Paint(Paint.ANTI_ALIAS_FLAG); private var onHue = false
        private val barH = dp(30).toFloat(); private val gap = dp(12).toFloat(); private val pad = dp(8).toFloat()
        fun from(c: Int) { val h = hsv[0]; Color.colorToHSV(c, hsv); if (hsv[1] == 0f) hsv[0] = h; invalidate() }
        fun pick(h: Float, s: Float, v: Float) { hsv[0] = h; hsv[1] = s; hsv[2] = v; val c = Color.HSVToColor(hsv); sp.edit().putInt("bgMine", c).apply(); setBg(c); invalidate() }
        override fun onDraw(c: Canvas) {
            val w = width - pad; val b = height - barH - gap - pad; val r = dp(10).toFloat(); p.style = Paint.Style.FILL; p.color = -1   // สีเต็ม ไม่ค้างความจางจากรอบก่อน
            p.shader = LinearGradient(pad, 0f, w, 0f, -1, Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f)), Shader.TileMode.CLAMP); c.drawRoundRect(pad, pad, w, b, r, r, p)
            p.shader = LinearGradient(0f, pad, 0f, b, 0, 0xFF000000.toInt(), Shader.TileMode.CLAMP); c.drawRoundRect(pad, pad, w, b, r, r, p)
            p.shader = LinearGradient(pad, 0f, w, 0f, IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f)) }, null, Shader.TileMode.CLAMP); val t = height - barH - pad / 2; c.drawRoundRect(pad, t, w, t + barH, barH / 2, barH / 2, p); p.shader = null
            fun dot(x: Float, y: Float, col: Int) { p.style = Paint.Style.FILL; p.color = col; c.drawCircle(x, y, dp(10).toFloat(), p); p.style = Paint.Style.STROKE; p.strokeWidth = dp(3).toFloat(); p.color = -1; c.drawCircle(x, y, dp(10).toFloat(), p); p.strokeWidth = dp(1).toFloat(); p.color = 0x80000000.toInt(); c.drawCircle(x, y, dp(11.5f).toFloat(), p) }
            dot(pad + (w - pad) * hsv[1], pad + (b - pad) * (1 - hsv[2]), Color.HSVToColor(hsv)); dot((pad + (w - pad) * hsv[0] / 360f).coerceIn(pad + barH / 2, w - barH / 2), t + barH / 2, Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f)))
        }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val w = width - pad; val b = height - barH - gap - pad
            if (e.actionMasked == MotionEvent.ACTION_DOWN) onHue = e.y > b + gap / 2
            if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_MOVE) { val x = ((e.x - pad) / (w - pad)).coerceIn(0f, 1f)
                if (onHue) pick(x * 359.9f, hsv[1].coerceAtLeast(.25f), hsv[2].coerceAtLeast(.35f)) else pick(hsv[0], x, 1 - ((e.y - pad) / (b - pad)).coerceIn(0f, 1f)) }
            return true
        }
    }

    // ---------- วิดีโอ ----------
    /** ผูกตัวเล่นกับหน้าที่ดูอยู่ (หน้าไหนเป็นรูปก็ปิดตัวเล่น) */
    private fun film(start: Boolean) {
        val p = view.page; val old = player
        if (old != null && old.clip === p?.clip) return
        view.cancelHold(); old?.let { it.clip.on = it.going || scrubAt >= 0 && resumeAfter; it.pause(true) }   // หยุดก่อนเก็บภาพ ภาพที่เก็บกับเวลาที่จดจึงเป็นเฟรมเดียวกัน
        if (scrubAt >= 0 && seenAt >= 0) scrubAt = seenAt   // ปัดออกกลางการลากเวลา: จำเวลาของภาพที่เห็นจริง ไม่ใช่จุดที่นิ้วขอไป
        still(true); filmed = p; waiting = false; ui.removeCallbacks(oneTap); dropScrub(); old?.release(); player = null; vbox.removeAllViews(); ui.removeCallbacks(clock); stepIcons = ""
        val k = p?.clip; if (k == null) { vlook(); return }
        val i = p.file.name.toInt(); val dir = p.file.parentFile!!; val t = TextureView(this).apply { isClickable = false; pivotX = 0f; pivotY = 0f; alpha = 0f }
        vbox.addView(t, FrameLayout.LayoutParams(2, 2)); strip = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_XY; visibility = View.GONE; pivotX = 0f; pivotY = 0f }; vbox.addView(strip, FrameLayout.LayoutParams(2, 2)); vboxLight = Int.MIN_VALUE
        player = Player(this, t, k, start && active, { if (player?.clip === k) { vlook(); view.keepScreenOn = awake || player?.playing == true } }, { follow(); if (!k.framed) savePoster(t, k, dir, i) }, {
            say(if (gone(k.src)) s("เปิดวิดีโอนี้ไม่ได้ ไฟล์ถูกลบหรือย้ายไปแล้ว", "This video could not be opened. The file was deleted or moved.") else s("เล่นวิดีโอนี้ไม่ได้ ไฟล์อาจเสียหรือยังโหลดมาไม่ครบ", "This video could not be played. The file may be damaged or not fully downloaded.")); vlook() }).apply { loop = sp.getBoolean("loop", true); mute = sp.getBoolean("mute", false); volume = playerVol(); speed = sp.getFloat("rate", 1f) }
        syncVol(); follow(); vlook(); ui.post(clock)   // แผงเล่นค้างตามที่ซ่อนหรือโชว์ไว้ล่าสุด
    }
    private var vboxLight = 0
    private var filmed: Page? = null
    /** จำภาพที่เห็นอยู่ไว้ใต้ตัวเล่น: ปัดกลับมาหรือกลับเข้าแอป เห็นภาพเดิมทันที ไม่แวบต้นคลิป */
    private fun still(leave: Boolean) { val q = player ?: return; val p = filmed ?: return; val was = p.bmp ?: return; if (p.clip !== q.clip || !q.ready) return
        val at = if (scrubAt >= 0) scrubAt else q.spot; if (at <= 0) { if (leave) { p.last.delete(); p.drop() }; return }   // จบแล้วหรืออยู่ต้นคลิป: ครั้งหน้าเริ่มจากต้น
        val b = try { val s = (strip.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
            if (strip.visibility == View.VISIBLE && s != null) Bitmap.createScaledBitmap(s, was.width, was.height, true).let { if (it === s) it.copy(Bitmap.Config.ARGB_8888, false) else it } else q.tv.getBitmap(was.width, was.height) } catch (e: Throwable) { null } ?: return
        q.freeze(); p.give(b); view.invalidate()
        try { work.execute { try { if (p.file.exists()) { val t = File(p.file.path + ".tmp"); t.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }; t.renameTo(p.last) } } catch (e: Exception) {} } } catch (e: RejectedExecutionException) {} }
    // ---- ลากแล้วภาพเดินตามนิ้ว: โชว์เฟรมที่เตรียมไว้ทับตัวเล่น พอนิ้วนิ่งตัวเล่นตามมาถึงแล้วค่อยเอาออก
    var scrubAt = -1L; private set
    /** เวลาของเฟรมที่เห็นอยู่ตอนลาก */
    var seenAt = -1L; private set
    private fun ready(): Scrub? { val p = player ?: return null; scrub?.let { return it }; if (!p.ready || !active) return null
        val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager; val all = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem shr 20; val room = if (am.isLowRamDevice) 48L else (all / 24).coerceIn(64L, 192L)
        var me: Scrub? = null   // เฟรมของวิดีโอก่อนหน้าที่มาช้า ห้ามโชว์ทับวิดีโอใหม่
        return Scrub(applicationContext, p.clip, room shl 20, { ui.post { if (scrub === me && scrubAt >= 0) showFrame() } }, { us, b -> ui.post { if (scrub === me) painted(us, b) } }).also { me = it; scrub = it } }
    private fun dropScrub() { held = false; seekHeld = false; ui.removeCallbacks(rest); ui.removeCallbacks(settle); if (scrubAt >= 0) player?.seek(scrubAt); scrubAt = -1; seenAt = -1; wanted = -1; if (::strip.isInitialized) { strip.visibility = View.GONE; strip.setImageDrawable(null) }; scrub?.close(); scrub = null }
    private fun grab() { val p = player ?: return; hidePops(); if (scrubAt < 0) { resumeAfter = p.going; seenAt = p.pos; scrubAt = p.pos }; if (p.going) p.pause(true); ready()?.aim(scrubAt) }
    private fun scrubTo(ms: Long) { val p = player ?: return; val t = ms.coerceIn(0, maxOf(0L, p.dur - 1)); if (scrubAt < 0) grab(); ui.removeCallbacks(settle); ui.removeCallbacks(rest); scrubAt = t
        val q = ready(); if (q != null && q.ok) { q.aim(t); showFrame(); ui.postDelayed(rest, 220) } else p.seek(t); times() }
    private fun showFrame() { val f = scrub?.best(scrubAt) ?: return; val ms = f.us / 1000; if (kotlin.math.abs(ms - scrubAt) >= kotlin.math.abs(seenAt - scrubAt) && strip.visibility == View.VISIBLE) return
        if (strip.visibility != View.VISIBLE && kotlin.math.abs(ms - scrubAt) > kotlin.math.abs(seenAt - scrubAt)) return
        if (f.us == wanted) return; wanted = f.us; scrub?.show(f.us) }
    private var wanted = -1L
    /** ครั้งแรกที่หยุดนิ่ง: เทียบสีภาพที่เตรียมไว้กับตัวเล่น */
    private fun tune() { val p = player ?: return; val q = scrub ?: return; if (q.tuned || !q.ok || !p.settled || q.best(p.pos)?.let { kotlin.math.abs(it.us / 1000 - p.pos) <= p.clip.frame * .6f } != true) return; try { p.tv.getBitmap(40, 40)?.let { q.tune(p.pos, it) } } catch (e: Exception) {} }
    /** ภาพสีเสร็จแล้ว: โชว์ถ้ายังลากอยู่และไม่ได้ห่างกว่าภาพที่เห็นอยู่ */
    private fun painted(us: Long, b: Bitmap?) { if (us == wanted || us < 0) wanted = -1; if (scrubAt < 0 || b == null) return; val ms = us / 1000
        if (kotlin.math.abs(ms - scrubAt) > kotlin.math.abs(seenAt - scrubAt)) return
        seenAt = ms; strip.setImageBitmap(b); if (strip.visibility != View.VISIBLE) strip.visibility = View.VISIBLE; showFrame() }
    private var landBy = 0L
    /** นิ้วนิ่งหรือปล่อยแล้ว: ให้ตัวเล่นไปที่เฟรมเดียวกัน ภาพคมเต็ม */
    private val rest = Runnable { val p = player; if (p != null && scrubAt >= 0) { val near = scrub?.takeIf { it.ok }?.best(scrubAt)?.let { it.us / 1000 } ?: seenAt; p.seek(if (kotlin.math.abs(near - scrubAt) <= p.clip.frame) near else scrubAt); landBy = SystemClock.uptimeMillis() + 4000; ui.removeCallbacks(settle); ui.postDelayed(settle, 80) } }
    private var held = false
    private val settle: Runnable = object : Runnable { override fun run() { val p = player ?: return; if (scrubAt < 0) return
        if (!p.settled && SystemClock.uptimeMillis() < landBy) { ui.postDelayed(this, 40); return }
        tune(); strip.visibility = View.GONE; seenAt = scrubAt; if (!seekHeld && !held) { scrubAt = -1; val go = resumeAfter; resumeAfter = false; if (go) p.play(); keep(); vlook() } } }
    private fun drop() { val p = player ?: return; if (scrubAt < 0) return; ui.removeCallbacks(rest); rest.run() }
    /** ข้ามการรอ: กดปุ่มอื่นทันทีหลังปล่อยนิ้ว */
    private fun land(t: Long) { val p = player ?: return; ui.removeCallbacks(rest); ui.removeCallbacks(settle); p.seek(t); scrubAt = -1; strip.visibility = View.GONE; val go = resumeAfter; resumeAfter = false; if (go) p.play() }

    /** วงล้อเลื่อนละเอียด: หนึ่งขีด = หนึ่งเฟรม ลากขวาไปข้างหน้า ลากซ้ายถอยหลัง */
    inner class Wheel : View(this) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }; private val step = dp(7).toFloat(); private var x0 = 0f; private var t0 = 0L; var still = false; private set
        init { isClickable = true; isFocusable = true }
        override fun onDraw(c: Canvas) {
            val k = player ?: return; still = k.playing && scrubAt < 0; val f = if (still) .4f else 1f   // กำลังเล่น: อยู่นิ่งและจาง ไม่กวนตา
            val at = if (still) 0f else (if (scrubAt >= 0) scrubAt else k.pos) / k.clip.frame; val mid = width / 2f; val h = height / 2f; val n = (mid / step).toInt() + 1
            for (i in -n..n) { val tick = Math.floor(at.toDouble()).toInt() - i; val x = mid + (at - tick) * step; if (x < 0 || x > width) continue
                val far = kotlin.math.abs(x - mid) / mid; val big = tick % 5 == 0; val r = dp(if (big) 9 else 6) * (1 - far * far * .35f); val z = (1 - far * far * .85f) * f; p.strokeWidth = dp(3.2f).toFloat(); p.color = (150 * z).toInt() shl 24; c.drawLine(x, h - r, x, h + r, p); p.strokeWidth = dp(1.6f).toFloat(); p.color = ((if (big) 255 else 205) * z).toInt() shl 24 or 0xFFFFFF; c.drawLine(x, h - r, x, h + r, p) }
            p.strokeWidth = dp(5).toFloat(); p.color = (150 * f).toInt() shl 24; c.drawLine(mid, h - dp(13), mid, h + dp(13), p); p.strokeWidth = dp(3).toFloat(); p.color = if (held) AMBER else (255 * f).toInt() shl 24 or 0xFFFFFF; c.drawLine(mid, h - dp(13), mid, h + dp(13), p)
        }
        override fun onTouchEvent(e: MotionEvent): Boolean { val k = player ?: return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { held = true; grab(); resumeAfter = false; x0 = e.x; t0 = scrubAt.coerceAtLeast(0); parent.requestDisallowInterceptTouchEvent(true) }
                MotionEvent.ACTION_MOVE -> if (held) { val t = t0 + ((e.x - x0) / step * k.clip.frame).toLong(); if (t != scrubAt) scrubTo(t); if (t < 0 || t > k.dur) { x0 = e.x; t0 = scrubAt } }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { held = false; drop() }
            }
            invalidate(); return true }
    }
    private fun gone(u: Uri) = try { contentResolver.openFileDescriptor(u, "r")?.close(); false } catch (e: Exception) { true }
    /** รอให้ภาพจริงขึ้นก่อนค่อยเก็บเป็นรูปปก (เฟรมแรกๆ มักดำ) */
    private fun savePoster(t: TextureView, k: Clip, dir: File, i: Int) { ui.postDelayed({
        if (isDestroyed || player?.clip !== k || k.framed) return@postDelayed
        val q = minOf(1f, 1920f / maxOf(k.w, k.h)); val b = t.getBitmap(maxOf(2, (k.w * q).toInt()), maxOf(2, (k.h * q).toInt())) ?: return@postDelayed; k.framed = true
        val first = view.pages.firstOrNull()?.clip === k; view.pages.firstOrNull { it.clip === k }?.let { p -> if (p.bmp != null) { p.give(b); view.invalidate() } }
        try { work.execute { sets.poster(dir, i, b, first) } } catch (e: RejectedExecutionException) {} }, 600) }
    /** ภาพวิดีโออยู่ท่าเดียวกับรูปนิ่งข้างใต้เป๊ะ */
    private fun follow() {
        val p = view.page ?: return; val t = player?.tv ?: return; val b = p.bmp ?: return; val o = p.pose; if (!o.ready || p.clip !== player?.clip) return
        for (v in listOf(t, strip)) { val q = v.layoutParams; if (q.width != b.width || q.height != b.height) { q.width = b.width; q.height = b.height; v.layoutParams = q; v.pivotX = b.width / 2f; v.pivotY = b.height / 2f }
            v.translationX = o.cx - b.width / 2f + view.slide; v.translationY = o.cy - b.height / 2f; v.scaleX = if (o.flip) -o.scale else o.scale; v.scaleY = o.scale; v.rotation = o.rot }
        if (vboxLight != p.light) { vboxLight = p.light
            if (Build.VERSION.SDK_INT >= 31) vbox.setRenderEffect(Light.effect(p.light)) else { val g = 1f + p.light * (if (p.light < 0) .008f else .015f); val f = if (p.light == 0) null else ColorMatrixColorFilter(ColorMatrix().apply { setScale(g, g, g, 1f) }); t.setLayerPaint(Paint().apply { colorFilter = f }); strip.colorFilter = f } }
    }
    private val clock = object : Runnable { override fun run() { val p = player ?: return
        if (vbar.visibility == View.VISIBLE) times(); if (!p.playing && scrubAt < 0) tune(); ui.postDelayed(this, 100) } }
    private fun times() { val p = player ?: return; val d = p.dur; val m = maxOf(1L, d).toInt(); if (seekBar.max != m) seekBar.max = m
        if (!wheel.still || !p.playing || scrubAt >= 0) wheel.invalidate(); if (scrubAt >= 0) { val x = Videos.time(scrubAt); if (nowText.text.toString() != x) nowText.text = x; if (!seekHeld) seekBar.progress = scrubAt.toInt() }
        else if (!seekHeld) { val t = p.pos.coerceIn(0, maxOf(1L, d)); seekBar.progress = t.toInt(); val x = Videos.time(t); if (nowText.text.toString() != x) nowText.text = x }
        val y = Videos.time(d); if (durText.text.toString() != y) { durText.text = y; slots() } }
    /** แถวเวลาแบ่งช่องเดียวกับแถวปุ่ม: เวลาอยู่เหนือ 1x เล่นวนอยู่เหนือเสียง เส้นเวลาได้ที่เหลือทั้งหมด */
    fun slots() { val vw = vbar.layoutParams.width; if (vw <= 0) return; val slot = vw / 5; val z = maxOf(dp(46), kotlin.math.ceil(durText.paint.measureText(durText.text.toString().replace(Regex("\\d"), "8"))).toInt() + dp(6)); val w = maxOf(z, slot)
        if (nowText.minWidth != w) nowText.minWidth = w; if (durText.minWidth != z) durText.minWidth = z
        fun put(v: View, width: Int, l: Int, r: Int) { val q = v.layoutParams as LinearLayout.LayoutParams; if (q.width != width || q.leftMargin != l || q.rightMargin != r) { q.width = width; q.leftMargin = l; q.rightMargin = r; v.layoutParams = q } }
        put(seekBar, 0, -(w - z) / 2, 0); put(durText, -2, 0, -maxOf(0, slot / 2 - dp(19))); put(loopBtn, slot, 0, 0) }

    private val soon = Runnable { val p = player; if (p != null && panel && !p.playing && p.ready && scrubAt < 0) ready()?.let { it.aim(p.pos); tune() } }
    /** หน้าตาแถบเล่นให้ตรงกับที่เป็นอยู่จริง */
    private fun vlook() {
        val p = player; val on = p != null && panel; val v = if (on) View.VISIBLE else View.GONE
        if (vbar.visibility != v) { vbar.visibility = v; if (!on) { volBox.visibility = View.GONE; rateBox.visibility = View.GONE }; place() }
        lightLook(); if (p == null) return
        val k = "${p.playing}$th"
        if (k != stepIcons) { stepIcons = k; playBtn.setImageDrawable(edged(if (p.playing) R.drawable.ic_pause else R.drawable.ic_play, -1)); name(playBtn, if (p.playing) s("หยุด", "Pause") else s("เล่น", "Play"))
            backStep.setImageDrawable(edged(if (p.playing) R.drawable.ic_back5 else R.drawable.ic_frame_back, -1)); name(backStep, if (p.playing) s("ถอย 5 วินาที", "Back 5 seconds") else s("ถอยหนึ่งเฟรม", "Back one frame"))
            fwdStep.setImageDrawable(edged(if (p.playing) R.drawable.ic_fwd5 else R.drawable.ic_frame_fwd, -1)); name(fwdStep, if (p.playing) s("ไป 5 วินาที", "Forward 5 seconds") else s("ไปหนึ่งเฟรม", "Forward one frame")) }
        ui.removeCallbacks(soon); if (on && !p.playing && p.ready && scrubAt < 0) { if (scrub != null) soon.run() else ui.postDelayed(soon, 450) }      // หยุดอยู่: เตรียมเฟรมรอบๆ ไว้ก่อน แตะลากแล้วลื่นทันที · รอครู่หนึ่ง เผื่อแค่ปัดผ่าน
        loopBtn.setImageDrawable(edged(R.drawable.ic_loop, if (p.loop) AMBER else -1)); sound(); times()
    }
    /** เสียงมีเดียของมือถือ (0..100) + เร่งเสียงในแอป (101..200 เมื่อมือถือสุดแล้ว) */
    private val am by lazy { getSystemService(AUDIO_SERVICE) as android.media.AudioManager }
    private val fixedVol get() = am.isVolumeFixed
    private fun volMin() = if (Build.VERSION.SDK_INT >= 28) am.getStreamMinVolume(android.media.AudioManager.STREAM_MUSIC) else 0
    private fun volMax() = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
    private fun volStep() = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
    private fun volPct(step: Int): Int { val lo = volMin(); val hi = volMax(); return if (hi <= lo) 100 else kotlin.math.round((step - lo) * 100f / (hi - lo)).toInt().coerceIn(0, 100) }
    private fun playerVol(): Int { if (fixedVol) return sp.getInt("vol", 100); val saved = sp.getInt("vol", 100); return if (volStep() >= volMax() && saved > 100) saved else 100 }
    private var volShow = 100; private var volHeld = false; private var volSyncing = false; private var lastStep = -1; private var lastLoud = 0
    private fun setStream(step: Int) { val s = step.coerceIn(volMin(), volMax()); if (s > volMin()) lastLoud = s; lastStep = s; try { am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, s, 0) } catch (e: SecurityException) {} }
    private fun applyVol(v0: Int, dir: Int = 0) {
        val v = v0.coerceIn(0, 200)
        if (fixedVol) { volShow = v; if (v != sp.getInt("vol", 100)) { sp.edit().putInt("vol", v).apply(); player?.volume = v }; if (v > 0 && sp.getBoolean("mute", false)) setMute(false); sound(); return }
        val lo = volMin(); val hi = volMax(); val cur = volStep()
        if (v <= 100) {
            val want = if (hi <= lo) hi else lo + kotlin.math.round(v * (hi - lo) / 100f).toInt()
            val step = if (dir != 0 && want == cur) (cur + dir).coerceIn(lo, hi) else want
            setStream(step); volShow = if (dir != 0 && step != want) volPct(step) else v
            if (volBar.progress != volShow) { volSyncing = true; volBar.progress = volShow; volSyncing = false }
            if (sp.getInt("vol", 100) > 100) sp.edit().putInt("vol", 100).apply()
            player?.volume = 100
        } else { setStream(hi); volShow = v; if (sp.getInt("vol", 100) != v) sp.edit().putInt("vol", v).apply(); player?.volume = v }
        if (v > 0 && sp.getBoolean("mute", false)) setMute(false); sound()
    }
    private fun syncVol(outside: Boolean = false) {
        if (fixedVol) { volShow = sp.getInt("vol", 100); if (::volBar.isInitialized && volBar.progress != volShow) { volSyncing = true; volBar.progress = volShow; volSyncing = false }; if (::volBtn.isInitialized) sound(); return }
        val lo = volMin(); val hi = volMax(); val step = volStep(); if (step > lo) lastLoud = step
        val prev = lastStep; lastStep = step
        if (outside && prev >= 0 && step > prev && sp.getBoolean("mute", false)) setMute(false)
        if (volHeld) { if (step < hi && volShow > 100) { volShow = volPct(step); sp.edit().putInt("vol", 100).apply(); player?.volume = 100; sound() }; return }
        if (outside && prev == step) { if (::volBtn.isInitialized) sound(); return }
        val saved = sp.getInt("vol", 100)
        if (step >= hi && saved > 100) { volShow = saved; player?.volume = saved }
        else { if (saved > 100) sp.edit().putInt("vol", 100).apply(); volShow = volPct(step); player?.volume = 100 }
        if (::volBar.isInitialized && volBar.progress != volShow) { volSyncing = true; volBar.progress = volShow; volSyncing = false }
        if (::volBtn.isInitialized) sound()
    }
    private val volRx = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: Intent) { if (i.action == android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY) { resumeAfter = false; player?.pause(); return }   // หูฟังหลุด: หยุด ไม่ให้เสียงดังออกลำโพง
            val st = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1); if (st == -1 || st == android.media.AudioManager.STREAM_MUSIC) syncVol(true) }
    }
    private fun pressMute() {
        if (!fixedVol && volStep() <= volMin()) {
            val lo = volMin(); val hi = volMax(); val to = if (lastLoud > lo) lastLoud else (lo + maxOf(1, kotlin.math.round((hi - lo) * .3f).toInt())).coerceAtMost(hi)
            setStream(to); volShow = volPct(to); if (volBar.progress != volShow) { volSyncing = true; volBar.progress = volShow; volSyncing = false }
            if (sp.getBoolean("mute", false)) setMute(false) else sound(); return
        }
        setMute(!sp.getBoolean("mute", false))
    }
    private fun sound() {
        val m = sp.getBoolean("mute", false); val v = volShow; val hot = v > 100; val zero = if (fixedVol) v == 0 else volStep() <= volMin(); val off = m || zero
        volBtn.setImageDrawable(edged(if (off) R.drawable.ic_mute else R.drawable.ic_vol, if (off || hot) AMBER else -1)); muteBtn.setImageDrawable(edged(if (off) R.drawable.ic_mute else R.drawable.ic_vol, if (off) AMBER else -1))
        name(muteBtn, if (off) s("เปิดเสียง", "Sound on") else s("ปิดเสียง", "Mute")); volText.text = "$v%"; val c = if (hot) AMBER else -1; volText.setTextColor(c); volBar.progressTintList = ColorStateList.valueOf(c); volBar.thumbTintList = ColorStateList.valueOf(c); volBar.alpha = if (m) .5f else 1f
        val rate = if (fastOn != null) 2f else sp.getFloat("rate", 1f); rateBtn.text = rateName(rate); rateBtn.setTextColor(if (rate == 1f) -1 else AMBER)   // กดค้างอยู่ = บอกความเร็วจริงตอนนั้น
    }
    private fun rateName(r: Float) = (if (r == r.toInt().toFloat()) "${r.toInt()}" else "$r") + "x"
    private fun setRate(r: Float) { sp.edit().putFloat("rate", r).apply(); player?.speed = r; sound(); for (i in RATES.indices) rates[i].setTextColor(if (RATES[i] == r) AMBER else -1) }
    private fun setMute(m: Boolean) { sp.edit().putBoolean("mute", m).apply(); player?.mute = m; sound() }
    private fun jump(d: Int) { val p = player ?: return; hidePops(); if (scrubAt >= 0) land(scrubAt); if (p.playing) p.seek(p.pos + d * 5000L) else p.step(d); times() }
    private fun hidePops() { volBox.visibility = View.GONE; rateBox.visibility = View.GONE; lightPop.visibility = View.GONE }
    /** กล่องเล็กข้างแถบเล่น กว้างเท่ากันและอยู่กลางเหมือนกันทุกกล่อง */
    private fun pop(b: View) {
        val was = b.visibility == View.VISIBLE; hideTip(); if (was) return; hush(); seat(b); b.visibility = View.VISIBLE; hideCount.run()
    }
    private fun seat(b: View) {
        fun size(w: Int, h: Int) = b.layoutParams.let { q -> if (q.width != w || q.height != h) { q.width = w; q.height = h; b.layoutParams = q } }
        if (b === lightPop) { lightPop.turn(tall); val (z0, z1) = zone(); val w = if (tall) maxOf(dp(56), kotlin.math.ceil(lightPop.text.paint.measureText("+100")).toInt() + dp(18)) else minOf(dp(304), bar.layoutParams.width); val h = if (tall) minOf(dp(264), (z1 - z0).toInt()) else dp(56); size(w, h); by(sunBtn, b, w, h); return }
        val vw = vbar.layoutParams.width; turnVol(tall); turnRates(tall)
        if (tall) {   // เหนือปุ่มที่กดในแผงเล่น · ถ้าเมนูอยู่ฝั่งเดียวกัน ขยับเข้ามาข้างเมนู
            val room = (vbar.y - dp(8) - topY()).toInt(); val w = if (b === volBox) maxOf(dp(60), kotlin.math.ceil(volText.paint.measureText("200%")).toInt() + dp(18)) else dp(76); val h = minOf(if (b === volBox) dp(264) else dp(48 * RATES.size + 8), room); size(w, h)
            var x = vbar.x + vw * (if (b === volBox) .9f else .1f) - w / 2f; if (fabLeft) { if (b !== volBox) x = maxOf(x, sideX(w)) } else if (b === volBox) x = minOf(x, sideX(w))
            b.x = x.coerceIn((cutL + dp(4)).toFloat(), (root.width - cutR - dp(4) - w).toFloat()); b.y = vbar.y - dp(8) - h; return
        }
        val bw = minOf(dp(304), vw); size(bw, dp(56)); b.x = vbar.x + (vw - bw) / 2f; b.y = (vbar.y - dp(56 + 8)).coerceIn(0f, maxOf(0f, (root.height - dp(56)).toFloat()))
    }
    private fun turnVol(t: Boolean) { if (volBox.childCount > 0 && volBar.stand == t) return; volBox.removeAllViews(); volBar.stand = t; volBox.orientation = if (t) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL; volBox.gravity = if (t) Gravity.CENTER_HORIZONTAL else Gravity.CENTER_VERTICAL
        if (t) { volBox.setPadding(0, dp(6), 0, dp(4)); volBox.addView(volText, LinearLayout.LayoutParams(-1, dp(36))); volBox.addView(volBar, LinearLayout.LayoutParams(dp(52), 0, 1f)); volBox.addView(muteBtn, LinearLayout.LayoutParams(dp(52), dp(48))) }
        else { volBox.setPadding(dp(4), 0, dp(8), 0); volBox.addView(muteBtn, LinearLayout.LayoutParams(dp(50), dp(52))); volBox.addView(volBar, LinearLayout.LayoutParams(0, dp(52), 1f)); volBox.addView(volText, LinearLayout.LayoutParams(dp(58), dp(52))) } }
    /** ความเร็วแถวตั้ง: เร็วอยู่บน ช้าอยู่ล่าง ทางเดียวกับแถบเสียงและความสว่าง */
    private fun turnRates(t: Boolean) { val want = if (t) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL; if (rateBox.childCount > 0 && rateBox.orientation == want) return; rateBox.removeAllViews(); rateBox.orientation = want; rateBox.setPadding(dp(4), if (t) dp(4) else 0, dp(4), if (t) dp(4) else 0)
        for (v in if (t) rates.reversed() else rates) rateBox.addView(v, if (t) LinearLayout.LayoutParams(-1, 0, 1f) else LinearLayout.LayoutParams(0, dp(50), 1f)) }
    /** แช่ที่ปุ่มแล้วลากตามแนวแถบ = ปรับค่าได้เลยโดยไม่ยกนิ้ว (แถบตั้งลากขึ้นเพิ่ม ลงลด · แถบนอนลากขวาเพิ่ม ซ้ายลด) ลากผิดแนวไม่มีผล
        1dp = 2 หน่วย · ระยะถึงขอบจอไม่พอให้ค่าไปสุด ฝั่งนั้นเดินเร็วขึ้นพอดีถึงสุด · ปล่อยแล้วกล่องหายเอง · แตะเฉยๆ = เปิดกล่องค้างไว้ · ค่านับ 0-200 ค่าปกติ 100 มีจุดหยุดให้ */
    private fun pull(b: View, box: ViewGroup, bar: SeekBar, put: (Int) -> Unit, end: () -> Unit) {
        val slop = android.view.ViewConfiguration.get(this).scaledTouchSlop; val den = resources.displayMetrics.density; val loc = IntArray(2); val scr = IntArray(2)
        var x0 = 0f; var y0 = 0f; var p0 = 0f; var from = 0f; var inc = 2f; var dec = 2f; var on = false; var held = false; var mine = false; var dead = false
        fun pressed(v: View): Boolean = v.isPressed || v is ViewGroup && (0 until v.childCount).any { pressed(v.getChildAt(it)) }   // กำลังกดปุ่มในกล่องอยู่ อย่าเพิ่งหาย
        val away = object : Runnable { override fun run() { if (pressed(box)) ui.postDelayed(this, 900) else { mine = false; box.visibility = View.GONE } } }
        fun open() { if (box.visibility != View.VISIBLE) { mine = true; pop(box) } }
        fun along(x: Float, y: Float) = if (tall) -y else x
        fun anchor(x: Float, y: Float) { p0 = along(x, y); from = bar.progress.toFloat(); b.getLocationOnScreen(loc); root.getLocationOnScreen(scr); val sx = loc[0] - scr[0] + x; val sy = loc[1] - scr[1] + y
            val more = (if (tall) sy else root.width - sx) / den - 12; val less = (if (tall) root.height - sy else sx) / den - 12; inc = maxOf(2f, (200 - from) / maxOf(8f, more)); dec = maxOf(2f, from / maxOf(8f, less)) }
        b.setOnLongClickListener { held = true; open(); true }
        b.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { ui.removeCallbacks(away); if (box.visibility != View.VISIBLE) mine = false; on = false; held = false; dead = false; x0 = e.x; y0 = e.y; false }
                MotionEvent.ACTION_MOVE -> {
                    val go = abs(if (tall) e.y - y0 else e.x - x0); val off = abs(if (tall) e.x - x0 else e.y - y0)
                    if (!on && !dead) { if (if (held) go > slop / 2f else go > slop && go >= off) { on = true; v.cancelLongPress(); v.isPressed = false; v.parent.requestDisallowInterceptTouchEvent(true); open(); anchor(e.x, e.y) } else if (!held && off > slop) { dead = true; v.cancelLongPress(); v.isPressed = false } }
                    if (on) { val m = (along(e.x, e.y) - p0) / den; val raw = from + m * (if (m > 0) inc else dec); val z = raw.coerceIn(0f, 200f); put(if (z > 95f && z < 105f) 100 else kotlin.math.round(z).toInt()); if (z != raw) { anchor(e.x, e.y); from = z } }
                    on || dead }
                MotionEvent.ACTION_POINTER_UP -> { if (on && e.actionIndex == 0) anchor(e.getX(1), e.getY(1)); on || dead }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { val was = on || held; val eat = was || dead; on = false; held = false; dead = false; if (eat) v.isPressed = false; if (was) { end(); if (mine) ui.postDelayed(away, 900) }; eat }
                else -> on || dead
            }
        }
    }
    private fun vtexts() { stepIcons = ""; name(loopBtn, s("เล่นวน", "Repeat")); name(volBtn, s("เสียง", "Volume")); name(rateBtn, s("ความเร็ว", "Speed")); seekBar.contentDescription = s("ตำแหน่งในวิดีโอ", "Position in the video"); wheel.contentDescription = s("เลื่อนทีละเฟรม ลากซ้ายหรือขวา", "Move frame by frame. Drag left or right"); volBar.contentDescription = s("ความดังเสียง", "Volume")
        RATES.forEachIndexed { i, r -> rates[i].contentDescription = s("ความเร็ว ${rateName(r)}", "Speed ${rateName(r)}") }; vlook() }

    /** แถบเลื่อนมีเส้นดำรอบได้ ใช้ในแผงเล่นที่ไม่มีพื้นหลัง */
    inner class Rail(private val move: (Int, Boolean) -> Unit, private val hold: (Boolean) -> Unit) : SeekBar(this) {
        /** ตั้งขึ้น: บน = มาก */
        var stand = false; set(v) { field = v; requestLayout(); invalidate() }
        private val end get() = dp(12).toFloat()
        /** ค่าที่โหมดอ่านหน้าจอพูด = ตัวเลขข้างแถบ */
        var value: () -> String = { "$progress" }
        /** แถบตั้งใช้ปุ่มลูกศรและโหมดอ่านหน้าจอ: ขึ้น = เพิ่ม ลง = ลด ทีละ 10 (น้อยกว่านี้ติดจุดหยุดที่ค่าปกติ) แล้วจำค่าเหมือนปล่อยนิ้ว */
        var nudgeDir = 0; private set
        private fun nudge(to: Int, dir: Int = 0): Boolean { val n = to.coerceIn(0, max); if (n == progress) return false; nudgeDir = dir; progress = n; move(n, true); nudgeDir = 0; hold(false); return true }
        override fun onKeyDown(k: Int, e: KeyEvent): Boolean { if (!stand || !isEnabled) return super.onKeyDown(k, e)
            val d = when (k) { KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_NUMPAD_ADD -> 10; KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> -10; else -> return super.onKeyDown(k, e) }; nudge(progress + d, if (d > 0) 1 else -1); return true }
        override fun onInitializeAccessibilityNodeInfo(i: android.view.accessibility.AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(i); if (stand && Build.VERSION.SDK_INT >= 30) i.stateDescription = value() }
        override fun performAccessibilityAction(k: Int, b: Bundle?): Boolean { if (!stand || !isEnabled) return super.performAccessibilityAction(k, b)
            return when (k) { android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> nudge(progress + 10, 1); android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> nudge(progress - 10, -1)
                android.R.id.accessibilityActionSetProgress -> { val v = b?.getFloat(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, -1f) ?: -1f; v >= 0 && nudge((v + .5f).toInt()) }; else -> super.performAccessibilityAction(k, b) } }
        /** วางบนวิดีโอโดยไม่มีพื้นหลัง: วาดรางเอง เส้นดำบาง 1dp เท่ากันทุกด้านรวมรอบหัวเลื่อน */
        var edge = false; private val q = Paint(Paint.ANTI_ALIAS_FLAG); private val line = Path()
        override fun onDraw(c: Canvas) {
            val d = resources.displayMetrics.density
            if (stand) { val x = width / 2f; val b = height - end; val y = b - (b - end) * progress / max.coerceAtLeast(1); val h = 1.25f * d; q.color = 0x55FFFFFF; c.drawRoundRect(x - h, end, x + h, b, h, h, q); q.color = progressTintList?.defaultColor ?: -1; c.drawRoundRect(x - h, y, x + h, b, h, h, q); c.drawCircle(x, y, 7.5f * d, q); return }
            if (!edge) { super.onDraw(c); return }
            val l = paddingLeft.toFloat(); val e = (width - paddingRight).toFloat(); val y = height / 2f
            val x = l + (e - l) * (if (max > 0) progress.toFloat() / max else 0f); val h = 1.25f * d; val r = 6.5f * d; val o = d
            line.rewind(); line.addRoundRect(l - o, y - h - o, e + o, y + h + o, h + o, h + o, Path.Direction.CW); line.addCircle(x, y, r + o, Path.Direction.CW)
            q.color = 0x73000000; c.drawPath(line, q)
            q.color = 0x38FFFFFF; c.drawRoundRect(l, y - h, e, y + h, h, h, q)   // ส่วนที่ยังเล่นไม่ถึง: ขาวโปร่ง 22% จางเท่าที่ Facebook และเว็บวิดีโออื่นใช้
            q.color = -1; c.drawRoundRect(l, y - h, x, y + h, h, h, q); c.drawCircle(x, y, r, q)
        }
        @android.annotation.SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean { if (!stand) return super.onTouchEvent(e)
            fun at() { val b = height - end; val v = ((b - e.y) / maxOf(1f, b - end) * max + .5f).toInt().coerceIn(0, max); progress = v; move(v, true) }
            when (e.actionMasked) { MotionEvent.ACTION_DOWN -> { parent.requestDisallowInterceptTouchEvent(true); isPressed = true; hold(true); at() }; MotionEvent.ACTION_MOVE -> at(); MotionEvent.ACTION_UP -> { at(); isPressed = false; hold(false) }; MotionEvent.ACTION_CANCEL -> { isPressed = false; hold(false) } }
            return true }
    }
    private fun slide(max0: Int, move: (Int, Boolean) -> Unit, hold: (Boolean) -> Unit) = Rail(move, hold).apply { max = max0; setPadding(dp(12), 0, dp(12), 0); splitTrack = false
            progressTintList = ColorStateList.valueOf(-1); thumbTintList = ColorStateList.valueOf(-1); progressBackgroundTintList = ColorStateList.valueOf(0xB3FFFFFF.toInt())
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(b: SeekBar, v: Int, u: Boolean) = move(v, u); override fun onStartTrackingTouch(b: SeekBar) = hold(true); override fun onStopTrackingTouch(b: SeekBar) = hold(false) }) }
    /** ตัวเลขบนแผงเล่น: ขอบดำบางรอบตัวหนังสือเหมือนไอคอน อ่านออกแม้พื้นสีอ่อน */
    inner class Num : TextView(this) {
        private val seen = Rect()
        override fun onDraw(c: Canvas) { val l = layout; paint.getTextBounds("0", 0, 1, seen); val m = paint.fontMetricsInt; c.save(); c.translate(0f, (m.ascent + m.descent) / 2f - seen.exactCenterY())   // กลางตัวเลขตรงกลางช่องพอดี อยู่ระดับเดียวกับเส้นและไอคอนข้างๆ
            if (l != null) { val p = paint; c.save(); c.translate(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat()); p.style = Paint.Style.STROKE; p.strokeJoin = Paint.Join.ROUND; p.strokeWidth = dp(2.5f).toFloat(); p.color = EDGE; l.draw(c); p.style = Paint.Style.FILL; c.restore() }
            super.onDraw(c); c.restore() } }
    private fun num(): TextView = Num().apply { typeface = bold; includeFontPadding = false; gravity = Gravity.CENTER; setTextColor(-1) }.fixed(16f)

    private fun playPause() { val p = player ?: return; if (scrubAt >= 0) { resumeAfter = !resumeAfter; land(scrubAt) } else p.toggle() }
    // ---- แตะที่ตัววิดีโอ: 1 ที = เปิดหรือซ่อนแผงเล่น · 2 ที = เล่นหรือหยุด
    private var second = false; private var waiting = false
    private val oneTap = Runnable { waiting = false; if (popOpen) hideTip() else if (player != null && pickPage.visibility != View.VISIBLE) { panel = !panel; tip.visibility = View.GONE; vlook() } }
    private fun tapDown() { second = waiting; if (waiting) { waiting = false; ui.removeCallbacks(oneTap) } }
    private fun tapped() {
        if (view.page?.clip == null || pickPage.visibility == View.VISIBLE) { if (barOpen) hideTip(); return }
        if (second) { second = false; val p = player ?: return; val was = p.playing; playPause(); if (p.playing != was) blink(!was) }
        else { waiting = true; ui.removeCallbacks(oneTap); ui.postDelayed(oneTap, 260) }
    }
    /** รูปเล่น/หยุดแวบกลางจอ บอกว่าแตะติดแล้ว ไม่ใช่ปุ่ม */
    private fun blink(play: Boolean) { flash.animate().cancel(); flash.setImageDrawable(tinted(if (play) R.drawable.ic_play else R.drawable.ic_pause, -1)); flash.visibility = View.VISIBLE; flash.alpha = 1f
        flash.animate().alpha(0f).setStartDelay(350).setDuration(200).withEndAction { flash.visibility = View.GONE }.start() }

    // ---- กดค้างที่วิดีโอ = เล่น 2 เท่าจนกว่าจะปล่อย ไม่แตะค่าความเร็วที่ตั้งไว้
    lateinit var fast: TextView; private var fastOn: Player? = null
    private fun holdFast(): Boolean { val p = player ?: return false; if (!p.playing || scrubAt >= 0 || p.speed >= 2f || pickPage.visibility == View.VISIBLE) return false
        fastOn = p; p.speed = 2f; sound(); fast.visibility = View.VISIBLE; fast.bringToFront(); val h = root.height; val t = dp(34)
        fast.translationY = listOf(.2f, .3f, .4f).map { h * it }.first { y -> listOf<View>(if (tall) barBtn else bar, barBtn).none { it.isShown && y < it.y + it.height + dp(6) && y + t > it.y - dp(30) } || y > h * .39f }; return true }
    private fun holdDone() { val was = fastOn != null; fastOn?.speed = sp.getFloat("rate", 1f); fastOn = null; if (was) sound(); fast.visibility = View.GONE }

    private fun buildVideo() {
        fast = text(16f, bold).mid().apply { text = "2x"; gravity = Gravity.CENTER; setTextColor(-1); background = round(SMOKE, 17); setPadding(dp(14), 0, dp(12), 0); compoundDrawablePadding = dp(5); setCompoundDrawablesRelative(null, null, Still(tinted(R.drawable.ic_fast, -1), this).apply { setBounds(0, 0, dp(18), dp(18)) }, null); visibility = View.GONE; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }; root.addView(fast, lp(-2, dp(34), Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        flash = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; val m = dp(20); setPadding(m, m, m, m); background = round(SMOKE, 38); visibility = View.GONE; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }; root.addView(flash, lp(dp(76), dp(76), Gravity.CENTER))
        nowText = num(); durText = num(); rateBtn = num().apply { fixed(14f); isClickable = true; isFocusable = true; background = round(0, 22, 0x55FFFFFF); setOnClickListener { setRate(sp.getFloat("rate", 1f)); pop(rateBox) } }
        seekBar = slide(1, { v, u -> if (u) scrubTo(v.toLong()) }, { h -> seekHeld = h; if (h) grab() else drop() }).apply { edge = true }
        wheel = Wheel()
        volBtn = tool { syncVol(); sound(); pop(volBox) }; playBtn = tool { hidePops(); playPause() }; loopBtn = tool { hidePops(); val p = player; if (p != null) { p.loop = !p.loop; sp.edit().putBoolean("loop", p.loop).apply(); vlook(); if (p.loop) say(s("เล่นวน: เปิด", "Repeat: On")) else say(s("เล่นวน: ปิด\nเล่นจบแล้วหยุด", "Repeat: Off\nIt stops at the end")) } }
        fun held(d: Int) = tool { jump(d) }.apply { var shown = false
            val again = object : Runnable { override fun run() { if (isPressed && player?.playing == false) { val q = scrub; if (q != null && q.ok) { if (scrubAt < 0) grab(); scrubTo(q.beside(scrubAt.coerceAtLeast(0), d) ?: (scrubAt + (d * (player?.clip?.frame ?: 33f)).toLong())); ui.postDelayed(this, 45) } else { jump(d); ui.postDelayed(this, 110) } } else if (scrubAt >= 0) drop() } }
            setOnLongClickListener { if (player?.playing == false) { ui.post(again); true } else { shown = true; labels[this]?.let { label(this, it, true) }; true } }
            setOnTouchListener { _, e -> if (shown && (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL)) { shown = false; ui.removeCallbacks(tipOff); ui.postDelayed(tipOff, 1200L) }; false } }
        backStep = held(-1); fwdStep = held(1)
        vbar = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; isClickable = true; visibility = View.GONE
            addView(LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; addView(nowText, LinearLayout.LayoutParams(-2, dp(46))); addView(seekBar, LinearLayout.LayoutParams(0, dp(46), 1f)); addView(durText, LinearLayout.LayoutParams(-2, dp(46))); addView(loopBtn, LinearLayout.LayoutParams(dp(70), dp(46))) }, LinearLayout.LayoutParams(-1, dp(46)))
            addView(wheel, LinearLayout.LayoutParams(-1, dp(40)).apply { leftMargin = dp(16); rightMargin = dp(16) })
            addView(LinearLayout(context).apply { for (b in listOf(rateBtn, backStep, playBtn, fwdStep, volBtn)) addView(b, LinearLayout.LayoutParams(0, dp(52), 1f)) }, LinearLayout.LayoutParams(-1, dp(54))) }
        root.addView(vbar, lp(dp(300), dp(V_H)))
        volText = num(); muteBtn = tool { pressMute() }
        volBar = slide(200, { v0, u -> if (!u && (volSyncing || volBar.nudgeDir != 0)) return@slide; applyVol(if (u && volBar.nudgeDir == 0 && v0 in 96..104) 100 else v0, volBar.nudgeDir) }, { h -> volHeld = h }).apply { value = { volText.text.toString() } }
        volBox = LinearLayout(this).apply { background = round(SMOKE, 28); isClickable = true; visibility = View.GONE }; turnVol(false); root.addView(volBox, lp(dp(300), dp(56)))
        lightPop = LightRow().apply { background = round(SMOKE, 28); isClickable = true; visibility = View.GONE }; root.addView(lightPop, lp(dp(300), dp(56)))
        rates = RATES.map { r -> num().apply { text = rateName(r); isClickable = true; isFocusable = true; background = round(0, 24, 0x55FFFFFF); setOnClickListener { setRate(r); hidePops() } } }
        rateBox = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; background = round(SMOKE, 28); isClickable = true; visibility = View.GONE }; turnRates(false); root.addView(rateBox, lp(dp(290), dp(56))); syncVol()
        pull(volBtn, volBox, volBar, { v -> volHeld = true; volSyncing = true; volBar.progress = v; volSyncing = false; applyVol(v) }, { volHeld = false }); pull(sunBtn, lightPop, lightPop.bar, { v -> setLight(v - 100) }, { keep() })
    }
    private var resumeAfter = false

    private fun firstHint() {
        if (view.page?.clip != null && !sp.getBoolean("hintVid", false)) { sp.edit().putBoolean("hintVid", true).apply(); say(s("แตะวิดีโอสองครั้งเพื่อเล่นหรือหยุด\nแตะหนึ่งครั้งเพื่อซ่อนหรือแสดงปุ่ม", "Double tap the video to play or pause.\nTap once to hide or show the controls")); return }
        val k = if (view.pages.size > 1) "hintSet2" else "hint13"
        if (sp.getBoolean(k, false)) return
        sp.edit().putBoolean(k, true).apply()
        say(if (view.pages.size > 1) s("ลากนิ้วเดียวเพื่อเลื่อนรูป ปัดเร็วซ้ายขวาเพื่อเปลี่ยนไฟล์\nใช้สองนิ้วหมุนและซูม", "Drag with one finger to move. Flick left or right to change file.\nTurn and zoom with two fingers")
            else s("ใช้สองนิ้วหมุน ซูม และเลื่อนรูป\nกดไอคอนที่ขอบจอเพื่อเปิดปุ่ม หรือลากไปอีกฝั่งได้", "Turn, zoom and move with two fingers.\nPress the icon at the edge for buttons, or drag it to the other side"))
    }

    private val hushLater = Runnable { hush() }
    private fun hush() { ui.removeCallbacks(hushLater); note.visibility = View.GONE }
    private fun say(t: String, stay: Boolean = false) {
        ui.removeCallbacks(hushLater); note.text = t; note.visibility = View.VISIBLE
        if (!stay) ui.postDelayed(hushLater, 3000L + t.length * 45)
    }

    // ---------- หน้าจอ ----------
    /** ข้อความที่จัดกลางปุ่มด้วยตัวอักษรที่เห็นจริง · ฟอนต์ไทยเผื่อที่ใต้บรรทัดไว้มาก ถ้าจัดตามบรรทัดคำจะลอยสูงกว่ากลาง */
    inner class Mid : TextView(this) {
        var on = false; private val seen = Rect()
        /** คำไทยที่เรียงแถวเดียวกันเลื่อนเท่ากัน ไม่งั้นตัวอักษรสูงต่ำไม่เท่ากัน */
        fun down(): Float { (parent as? Pick2)?.let { g -> val o = (0 until g.childCount).mapNotNull { (g.getChildAt(it) as? Mid)?.own() }; if (o.size == 2) return o[0] * .3f + o[1] * .7f }   // ไทย กับ English อยู่บรรทัดเดียวกัน และทั้งสองคำยังอยู่กลางปุ่ม
            val me = own(); val p = parent as? LinearLayout ?: return me; if (!thai() || lineCount > 1 || p.orientation != LinearLayout.HORIZONTAL) return me
            var sum = 0f; var n = 0; for (i in 0 until p.childCount) { val v = p.getChildAt(i) as? Mid ?: continue; if (v.visibility == View.VISIBLE && v.thai() && v.lineCount == 1 && v.textSize == textSize) { sum += v.own(); n++ } }
            return if (n == 0) me else sum / n }
        fun thai() = on && text.any { it in '\u0E00'..'\u0E7F' }
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { super.onTextChanged(s, a, b, c); if (on) (parent as? LinearLayout)?.let { p -> for (i in 0 until p.childCount) p.getChildAt(i).invalidate() } }
        private fun own(): Float { val s = text.toString(); if (!on || s.isEmpty()) return 0f
            if (lineCount > 1) { val l = layout ?: return 0f; val z = l.lineCount - 1; fun ink(i: Int) = seen.also { paint.getTextBounds(s, l.getLineStart(i), l.getLineEnd(i), it) }
                return ((l.getLineTop(0) + l.getLineBottom(z)) / 2f - (l.getLineBaseline(0) + ink(0).top + l.getLineBaseline(z) + ink(z).bottom) / 2f).coerceIn(0f, textSize * .4f) }
            if (s.none { it in '\u0E00'..'\u0E7F' }) return textSize * .058f
            paint.getTextBounds(s, 0, s.length, seen); val m = paint.fontMetricsInt; return ((m.ascent + m.descent) / 2f - seen.exactCenterY()).coerceIn(0f, textSize * .15f) }
        override fun onDraw(c: Canvas) { val y = down(); if (y == 0f) super.onDraw(c) else { c.save(); c.translate(0f, y); super.onDraw(c); c.restore() } }
    }
    class Face(val f: Typeface) : android.text.style.MetricAffectingSpan() { override fun updateMeasureState(p: android.text.TextPaint) { p.typeface = f }; override fun updateDrawState(p: android.text.TextPaint) { p.typeface = f } }
    private fun TextView.mid() = apply { (this as Mid).on = true }
    /** ไอคอนข้างคำ: อยู่กลางปุ่มเหมือนเดิม ไม่เลื่อนตามคำ */
    inner class Still(d: Drawable, val of: TextView) : android.graphics.drawable.DrawableWrapper(d) { override fun draw(c: Canvas) { c.save(); c.translate(0f, -(of as Mid).down()); super.draw(c); c.restore() } }
    private fun text(size: Float, f: Typeface = reg): TextView = Mid().apply { textSize = size; typeface = f; includeFontPadding = false; setLineSpacing(dp(4).toFloat(), 1f) }
    private fun button(size: Float, press: () -> Unit) = text(size, bold).mid().apply { gravity = Gravity.CENTER; isClickable = true; isFocusable = true; setOnClickListener { press() } }
    private fun round(c: Int, r: Int, ripple: Int = 0): Drawable {
        val g = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }
        if (ripple == 0) return g
        val mask = GradientDrawable().apply { setColor(-1); cornerRadius = dp(r).toFloat() }
        return RippleDrawable(ColorStateList.valueOf(ripple), g, mask)
    }
    private fun lp(w: Int, h: Int, g: Int = Gravity.NO_GRAVITY) = FrameLayout.LayoutParams(w, h, g)
    private fun row(top: Int, w: Int = -1, h: Int = -2) = LinearLayout.LayoutParams(w, h).apply { topMargin = dp(top) }
    /** ขนาดเต็มของตัวหนังสือ (จุดจอ) ตามที่ตั้งไว้ในมือถือ ใหญ่สุด 1.25 เท่า */
    fun full(max: Float) = minOf(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, max, resources.displayMetrics), dp(max * 1.25f).toFloat()).let { kotlin.math.round(it).toInt() }
    /** ขนาดคงที่เท่ากันทุกภาษา ไม่ย่อเอง · ที่ไม่พอให้ตกบรรทัดหรือช่องสูงขึ้นแทน */
    private fun TextView.fixed(max: Float, lines: Int = 1): TextView { maxLines = lines; setTextSize(TypedValue.COMPLEX_UNIT_PX, full(max).toFloat()); return this }
    private fun tool(press: () -> Unit) = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER; isClickable = true; isFocusable = true; setOnClickListener { press() }
        background = InsetDrawable(StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_pressed), round(0x40FFFFFF, 22)); addState(intArrayOf(android.R.attr.state_focused), round(0x33FFFFFF, 22)) }, dp(4)) }

    private var shake: ValueAnimator? = null
    /** รูปล็อกอยู่แล้วพยายามขยับ: สั่นเฉพาะแม่กุญแจตัวที่เห็นอยู่ (ในเมนู หรือมุมไอคอนลอยตอนหุบ) อย่างอื่นอยู่นิ่ง
        เลื่อนแค่ภาพในปุ่ม ห้ามใช้ translationX เพราะตำแหน่งปุ่มในเมนูวางด้วยค่านั้น */
    private fun shakeLock() {
        shake?.cancel(); lockBtn.scrollX = 0; barBtn.nod = 0f; val menu = barOpen; val d = resources.displayMetrics.density
        shake = ValueAnimator.ofFloat(0f, 1f).apply { duration = 420; interpolator = null
            addUpdateListener { val t = it.animatedValue as Float; val x = if (t >= 1f) 0f else kotlin.math.sin(t * 6 * Math.PI).toFloat() * 4 * d * (1 - t / 2); if (menu) lockBtn.scrollX = -Math.round(x) else barBtn.nod = x }; start() }
    }
    private val headPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    /** วงกลมเล็กเหนือไอคอนลอย เว้นช่องว่างจากไอคอน (วาดเลยขอบบนของปุ่มขึ้นไป) · สีขาวขอบดำ เห็นได้บนทุกพื้น */
    private fun head(c: Canvas, x: Float, y0: Float, film: Boolean) { val d = resources.displayMetrics.density; val y = y0 - HEAD * d
        headPaint.color = EDGE; c.drawCircle(x, y, MARK * d + d, headPaint); headPaint.color = -1; c.drawCircle(x, y, MARK * d, headPaint)
        val h = MARK * d; tinted(if (film) R.drawable.ic_t_video else R.drawable.ic_t_photo, INK).apply { setBounds((x - h).toInt(), (y - h).toInt(), (x + h).toInt(), (y + h).toInt()); draw(c) } }

    /** ไอคอนลอย มีแม่กุญแจเล็กที่มุมเมื่อรูปล็อกอยู่ */
    inner class Fab : ImageView(this) {
        private var on = false; private var lock: Drawable? = null
        /** จอแคบ: ขอบด้านในของไอคอนลอยเป็นที่กดของปุ่มข้างๆ ไม่แย่งกัน */
        override fun dispatchTouchEvent(e: MotionEvent): Boolean { val over = width / 2f - cell / 2f
            if (barOpen && over > 0 && e.actionMasked == MotionEvent.ACTION_DOWN && (if (fabLeft) e.x > width - over else e.x < over)) return false
            return super.dispatchTouchEvent(e) }
        /** สัญลักษณ์บนหัวไอคอน: ไฟล์นี้เป็นรูปหรือวิดีโอ อยู่ตลอด ไม่เปลี่ยนตามเมนูหรือแผงเล่น */
        var film = false; private set
        /** ความเข้มที่ใช้จริง 0-255 */
        var see = 255; private set
        /** แม่กุญแจที่มุมเลื่อนซ้ายขวาเท่านี้ (ตอนสั่น) */
        var nod = 0f; set(v) { field = v; invalidate() }
        private val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        fun look(f: Boolean, locked: Boolean, a: Int) { film = f; on = locked; see = a; if (lock == null) { lock = edged(R.drawable.ic_lock_s, AMBER, .91f); setImageDrawable(edged(way, -1, .91f)) }; invalidate() }
        /** ขีดในกรอบอยู่ด้านที่เมนูกางไป: ลง ขึ้น ซ้าย หรือขวา */
        var way = R.drawable.ic_bar; set(v) { if (field != v) { field = v; if (lock != null) setImageDrawable(edged(v, -1, .91f)) } }
        /** วาดทั้งชุดเต็มสีเป็นแผ่นเดียวก่อนแล้วค่อยจาง เส้นข้างใต้จึงไม่ทะลุขึ้นมา */
        override fun onDraw(c: Canvas) {
            val n = c.saveLayerAlpha(-dp(4).toFloat(), -dp(HAT + 4).toFloat(), width + dp(4).toFloat(), height + dp(4).toFloat(), see)
            super.onDraw(c); head(c, width / 2f, height / 2f, film)
            if (on) { val d = resources.displayMetrics.density; val x = width / 2f + 13 * d + nod; val y = height / 2f + 10 * d
                // ตัดกรอบไอคอนใต้แม่กุญแจออก เว้นช่องรอบตัวกุญแจ (ตัวเรือนและห่วง)
                c.drawRoundRect(x - 9 * d, y - 4.4f * d, x + 9 * d, y + 10.3f * d, 4 * d, 4 * d, hole); c.drawRoundRect(x - 6.5f * d, y - 10.3f * d, x + 6.5f * d, y, 6 * d, 6 * d, hole)
                val h = 11 * d; lock?.apply { setBounds((x - h).toInt(), (y - h).toInt(), (x + h).toInt(), (y + h).toInt()); draw(c) } }
            c.restoreToCount(n)
        }
    }

    /** ปุ่มกรองกลมในหน้าเลือกไฟล์: กดอยู่ = พื้นน้ำเงิน กดซ้ำ = เลิกกรอง */
    inner class Only(private val ic: Int, press: () -> Unit) : View(this) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG); var on = false; private set
        init { isClickable = true; isFocusable = true; setOnClickListener { press() } }
        fun look(o: Boolean, n: String) { on = o; isSelected = o; contentDescription = n; tooltipText = n; invalidate() }
        override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
        override fun onDraw(c: Canvas) { val x = width / 2f; val y = height / 2f; val ink = if (dark) 0xFFF1F3F5.toInt() else 0xFF212529.toInt()
            p.color = if (on) Gallery.MAIN else if (dark) 0xFF3A3D45.toInt() else 0xFFE9ECEF.toInt(); c.drawCircle(x, y, dp(20).toFloat(), p); if (isPressed || isFocused) { p.color = 0x33808080; c.drawCircle(x, y, dp(20).toFloat(), p) }
            val h = dp(11); tinted(ic, if (on) -1 else ink).apply { setBounds((x - h).toInt(), (y - h).toInt(), (x + h).toInt(), (y + h).toInt()); draw(c) }
        }
    }

    /** แถวในหน้าตั้งค่า หน้าตาเดียวกันทุกแถว: ไอคอน · ชื่อ · ค่าตอนนี้ */
    inner class Row(ic: Int, end: Int, press: () -> Unit) : LinearLayout(this) {
        val icon = ImageView(context).apply { setImageResource(ic) }; val label = text(16f).fixed(16f, 2).mid(); val value = text(16f).fixed(16f).mid(); val tail = ImageView(context)
        var hot = false; var soft = 0; private set
        private val both = LinearLayout(context)
        /** ข้อความทุกแบบที่แถวนี้อาจขึ้น: ชื่อกับข้อความได้ขนาดเต็มเสมอ ไม่พอหนึ่งบรรทัดก็วางสองบรรทัด และคงแบบนั้นทุกสถานะ แถวจึงไม่ขยับ */
        var all: List<String> = emptyList(); set(v) { if (field != v) { field = v; requestLayout() } }
        var tall = false; private set
        override fun onMeasure(w: Int, h: Int) {
            if (all.isNotEmpty()) {
                fun wide(s: String, f: Typeface, z: Float) = Paint(Paint.ANTI_ALIAS_FLAG).run { typeface = f; textSize = full(z).toFloat(); kotlin.math.ceil(measureText(s)).toInt() + dp(4) }
                val one = wide(label.text.toString(), reg, 16f); val room = MeasureSpec.getSize(w) - paddingLeft - paddingRight - dp(24 + 12 + 8)
                tall = one + all.maxOf { maxOf(wide(it, bold, 16f), wide(it, reg, 16f)) } > room
                val a = label.layoutParams as LayoutParams; val b = value.layoutParams as LayoutParams
                both.orientation = if (tall) VERTICAL else HORIZONTAL; both.setPadding(0, if (tall) dp(4) else 0, 0, if (tall) dp(10) else 0)
                a.width = if (tall) -1 else one; a.weight = 0f; a.height = dp(if (tall) 36 else 52)
                b.width = if (tall) -1 else 0; b.weight = if (tall) 0f else 1f; b.height = if (tall) -2 else dp(52); value.minHeight = if (tall) dp(36) else 0; value.maxLines = if (tall) 2 else 1; b.leftMargin = if (tall) 0 else dp(8)
                value.gravity = Gravity.CENTER_VERTICAL or if (tall) Gravity.START else Gravity.END
                label.forceLayout(); value.forceLayout(); both.forceLayout()
            }
            super.onMeasure(w, h)
        }
        init {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), 0, dp(edge + 4), 0); minimumHeight = dp(52); isClickable = true; isFocusable = true; setOnClickListener { press() }
            addView(icon, LayoutParams(dp(24), dp(24))); label.gravity = Gravity.CENTER_VERTICAL; value.gravity = Gravity.CENTER_VERTICAL or Gravity.END
            both.gravity = Gravity.CENTER_VERTICAL; both.addView(label, LayoutParams(0, -2, 1f)); both.addView(value, LayoutParams(-2, -2).apply { leftMargin = dp(8) }); addView(both, LayoutParams(0, -2, 1f).apply { leftMargin = dp(12) })
            if (end != 0) { tail.setImageResource(end); addView(tail.apply { translationX = dp(5).toFloat() }, LayoutParams(dp(18), dp(18)).apply { leftMargin = dp(8) }) }
            rows += this
        }
        fun paint(ink: Int, soft: Int, link: Int) { label.setTextColor(ink); value.setTextColor(if (hot) link else soft); value.typeface = if (hot) bold else reg; for (v in listOf(icon, tail)) v.imageTintList = ColorStateList.valueOf(soft); this.soft = soft; background = round(0, 0, 0x33808080) }
        fun say(n: String, v: String = "") { label.text = n; if (value.text.toString() != v) value.text = v; value.visibility = if (v == "") View.GONE else View.VISIBLE; contentDescription = if (v == "") n else "$n $v" }
    }
    /** เส้นโหลดบางปลายมน วาดเองเพราะเส้นของ Android มีระยะเผื่อและหนาไม่เท่ากันแต่ละรุ่น */
    inner class ThinBar : ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal) {
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG); private val clip = Path()
        /** จริง = กำลังติดตั้ง แถบวิ่งวน · เท็จ = เดินตามเปอร์เซ็นต์ที่โหลด */
        var sweep = false; set(v) { if (field != v) { field = v; invalidate() } }
        init { max = 100; isIndeterminate = false; progressDrawable = null; indeterminateDrawable = null; setPadding(0, 0, 0, 0); minimumHeight = 0; visibility = View.INVISIBLE }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); fun line(a: Float, b: Float, k: Int) { pen.color = k; c.drawRoundRect(a, 0f, b, h, h / 2, h / 2, pen) }
            line(0f, w, 0x40808890)
            if (!sweep) { if (progress > 0) line(0f, maxOf(h, w * progress / 100f), 0xFF91A7FF.toInt()); return }
            // ติดตั้ง: มือถือไม่บอกว่าถึงไหน ให้แถบสั้นวิ่งไปทางขวาวนเรื่อยๆ จะได้รู้ว่ายังทำงานอยู่
            val at = (android.os.SystemClock.uptimeMillis() % 1500L) / 1500f; val part = w * .35f; val x = -part + (w + part) * at
            c.save(); clip.reset(); clip.addRoundRect(0f, 0f, w, h, h / 2, h / 2, Path.Direction.CW); c.clipPath(clip); line(x, x + part, 0xFF91A7FF.toInt()); c.restore(); postInvalidateOnAnimation()
        }
    }
    /** สวิตช์ที่หัวอยู่ในราง ขอบซ้ายขวาเท่าเดิมทั้งตอนเปิดและปิด จึงตรงแนวกับแถวอื่นเสมอ (ของ Android หัวยื่นเลยราง) */
    private class Knob(val z: Int, val r: Float) : Drawable() {
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1 }
        override fun draw(c: Canvas) = c.drawCircle(bounds.exactCenterX(), bounds.exactCenterY(), r, pen)
        override fun getIntrinsicWidth() = z; override fun getIntrinsicHeight() = z
        override fun setAlpha(a: Int) { pen.alpha = a }; override fun setColorFilter(f: android.graphics.ColorFilter?) { pen.colorFilter = f }
        @Deprecated("") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }
    private fun pill() = Switch(this).apply { showText = false; thumbTextPadding = 0; switchPadding = 0; switchMinWidth = dp(46); gravity = Gravity.CENTER_VERTICAL; minWidth = 0; setPadding(0, 0, 0, 0)
        trackDrawable = GradientDrawable().apply { setColor(-1); cornerRadius = dp(13).toFloat(); setSize(dp(46), dp(26)) }; thumbDrawable = Knob(dp(26), dp(10.5f).toFloat()); thumbTintList = null }
    private fun group(vararg v: View) = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE; clipToOutline = true; v.forEach { addView(it, LinearLayout.LayoutParams(-1, -2)) }; groups += this }
    private fun head() = text(16f, bold).fixed(16f).apply { heads += this; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(4)) }

    /** ตัวอย่างความเข้ม: ใช้รูปที่เปิดอยู่จริงเป็นพื้น ไอคอนครบทุกตัวเรียงเหมือนเมนูจริง ลากซ้ายขวาเพื่อดูส่วนมืดส่วนสว่าง */
    inner class Demo : View(this) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private val clip = Path(); private val m = Matrix(); private var off = 0f; private var lastX = 0f; private var x0 = 0f; private var y0 = 0f; private var drag = false
        /** ยังไม่ได้เปิดรูป: ตารางหมากฮอสแบบโปรแกรมแต่งรูป ซ้ายสว่างขวามืดครึ่งต่อครึ่ง */
        private fun squares(c: Canvas, w: Float, h: Float) { val z = dp(22).toFloat(); val q = Paint(); val mid = w / 2; var i = -kotlin.math.ceil(mid / z).toInt()
            while (mid + i * z < w) { var k = 0; while (k * z < h) { val a = Math.floorMod(i + k, 2) == 0; q.color = if (i < 0) (if (a) 0xFFD0D0D0.toInt() else -1) else if (a) 0xFF444444.toInt() else 0xFF2B2B2B.toInt(); c.drawRect(mid + i * z, k * z, mid + (i + 1) * z, (k + 1) * z, q); k++ }; i++ } }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { lastX = e.x; x0 = e.x; y0 = e.y; drag = false }
                MotionEvent.ACTION_MOVE -> { if (!drag && abs(e.x - x0) > dp(8) && abs(e.x - x0) > abs(e.y - y0)) { drag = true; lastX = e.x; parent.requestDisallowInterceptTouchEvent(true) }
                    if (drag) { off += e.x - lastX; lastX = e.x; invalidate() } }
            }
            return true
        }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val b = view.bitmap; val k = if (b == null) 1f else maxOf(w * 1.7f / b.width, h / b.height); val room = if (b == null) 0f else (b.width * k - w) / 2; off = off.coerceIn(-room, room)
            clip.reset(); clip.addRoundRect(0f, 0f, w, h, dp(12).toFloat(), dp(12).toFloat(), Path.Direction.CW); c.save(); c.clipPath(clip); c.drawColor(bg)
            if (b == null) squares(c, w, h) else { m.setScale(k, k); m.postTranslate((w - b.width * k) / 2 + off, (h - b.height * k) / 2); c.drawBitmap(b, m, p) }
            val l = dp(4).toFloat(); val s = (w - l * 2) / 10; val q = Paint(Paint.ANTI_ALIAS_FLAG); val n = c.saveLayerAlpha(0f, 0f, w, h, iconA * 255 / 100)
            fun put(ic: Int, x: Float, z: Int) = edged(ic, if (ic == R.drawable.ic_bulb_on && Awake.mode(this@MainActivity) == 2) AMBER else -1, 0f).apply { setBounds((x - z / 2).toInt(), ((h - z) / 2).toInt(), (x + z / 2).toInt(), ((h + z) / 2).toInt()); draw(c) }
            val all = listOf(R.drawable.ic_folder, R.drawable.ic_out, R.drawable.ic_fit, R.drawable.ic_flip, R.drawable.ic_sun, R.drawable.ic_unlock, R.drawable.ic_bucket, bulb(), R.drawable.ic_set)   // จอแคบย่อตามช่อง ไม่ชนกัน
            for ((i, ic) in all.withIndex()) put(ic, l + s * (i + (if (fabLeft) 1.5f else .5f)), minOf(dp(28), (s - dp(4)).toInt()))
            val ix = l + s * (if (fabLeft) .5f else 9.5f); put(if (fabLeft) R.drawable.ic_bar_right else R.drawable.ic_bar, ix, minOf(dp(30), (s - dp(2)).toInt())); head(c, ix, h / 2, view.page?.clip != null)
            c.restoreToCount(n)
            c.restore(); q.style = Paint.Style.STROKE; q.strokeWidth = dp(1).toFloat(); q.color = 0x33808080; c.drawPath(clip, q)   // ขอบบาง รูปขาวไม่กลืนกับการ์ดขาว
        }
    }

    private fun build() {
        root = FrameLayout(this).apply { clipChildren = false }   // สัญลักษณ์บนหัวไอคอนลอยอยู่เหนือกรอบปุ่ม
        view = PhotoView(this)
        view.onPose = { sync() }
        view.onPage = { hideTip(); film(view.page?.clip?.on ?: false); fab(); if (view.page?.clip != null && !sp.getBoolean("hintVid", false)) firstHint(); showCount(); lockLook(); near(); keep(true) }
        view.onMove = { follow() }; view.onTap = { tapped() }; view.onDown = { tapDown() }; view.onHoldStart = { holdFast() }; view.onHoldEnd = { holdDone() }
        view.onLockedTouch = { shakeLock() }
        root.addView(view, lp(-1, -1)); vbox = FrameLayout(this).apply { clipChildren = true; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }; root.addView(vbox, lp(-1, -1)); volumeControlStream = android.media.AudioManager.STREAM_MUSIC

        empty = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; visibility = View.GONE }
        emptyTitle = text(24f, bold).apply { gravity = Gravity.CENTER }
        emptyHint = text(16f).apply { gravity = Gravity.CENTER }
        bigBtn = button(18f) { pick() }.apply { setPadding(dp(28), 0, dp(28), 0) }
        empty.addView(emptyTitle, row(0)); empty.addView(emptyHint, row(10)); empty.addView(bigBtn, row(24, -2, dp(56)))
        root.addView(empty, lp(-1, -2, Gravity.CENTER).apply { leftMargin = dp(28); rightMargin = dp(28); bottomMargin = dp(40) })
        emptyInfo = button(16f) { openSheet() }
        emptyTop = LinearLayout(this).apply { gravity = Gravity.END; visibility = View.GONE }
        // ปุ่มเดียว ไอคอนกับคำอยู่บรรทัดเดียวกันเสมอ ภาษากับโหมดมืดอยู่ในหน้าตั้งค่า
        emptyInfo.fixed(16f); emptyInfo.compoundDrawablePadding = dp(8); emptyInfo.gravity = Gravity.CENTER; emptyTop.addView(emptyInfo, LinearLayout.LayoutParams(-2, dp(48)))
        root.addView(emptyTop, lp(-1, -2, Gravity.TOP))

        bar = FrameLayout(this).apply { isClickable = true; visibility = View.INVISIBLE }
        openBtn = tool { pick() }; outBtn = tool { free(outBtn) { if (view.pages.size > 1) askOut() else takeOut() } }; fitBtn = tool { free(fitBtn) { view.fitAnimated(); tell(fitBtn, s("ตั้งตรงแล้ว", "Straightened")) } }; flipBtn = tool { free(flipBtn) { view.flip(); lockLook(); keep(); tell(flipBtn, if (view.pose.flip) s("กลับซ้ายขวาแล้ว", "Mirrored") else s("กลับเป็นปกติแล้ว", "Back to normal")) } }; lockBtn = tool { toggleLock() }; infoBtn = tool { openSheet() }
        sunBtn = tool { lightLook(); pop(lightPop) }; bgBtn = tool { toggleColors() }; bulbBtn = tool { toggleAwake() }
        for (b in listOf(openBtn, outBtn, fitBtn, flipBtn, sunBtn, lockBtn, bgBtn, bulbBtn)) bar.addView(b, lp(dp(52), dp(52)))
        dot = View(this).apply { background = round(0xFFFA5252.toInt(), 5); visibility = View.GONE }
        infoBox = FrameLayout(this).apply { addView(infoBtn, lp(-1, -1)); addView(dot, lp(dp(10), dp(10), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(9); leftMargin = dp(13) }) }; bar.addView(infoBox, lp(dp(52), dp(52)))
        root.addView(bar, lp(dp(200), dp(52)))
        corners = Corners().apply { visibility = View.GONE; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }; root.addView(corners, lp(-1, -1))
        barBtn = Fab().apply { scaleType = ImageView.ScaleType.CENTER; visibility = View.GONE; isClickable = true; isFocusable = true; setOnClickListener { flipBar() }; setOnTouchListener(drag) }
        root.addView(barBtn, lp(dp(52), dp(52)))
        hat = View(this).apply { visibility = View.GONE; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO; setOnTouchListener { _, e -> drag.onTouch(barBtn, e) } }; root.addView(hat, lp(dp(52), dp(HAT)))

        tip = text(16f).apply { gravity = Gravity.CENTER; setTextColor(-1); setPadding(dp(16), dp(8), dp(16), dp(8)); background = round(SMOKE, 18); visibility = View.GONE; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        root.addView(tip, lp(-2, -2))

        fun choice(ic: Int, press: () -> Unit) = text(16f, bold).mid().apply { gravity = Gravity.CENTER_VERTICAL; setTextColor(-1); setPadding(dp(18), dp(6), dp(20), dp(6)); minHeight = dp(50); compoundDrawablePadding = dp(14); isClickable = true; isFocusable = true; background = round(0, 22, 0x40FFFFFF)
            setCompoundDrawables(Still(tinted(ic, -1), this).apply { setBounds(0, 0, dp(24), dp(24)) }, null, null, null); setOnClickListener { press() } }
        outOne = choice(R.drawable.ic_one) { takeOut() }; outAll = choice(R.drawable.ic_all) { takeOut(true) }
        outBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = round(SMOKE, 26); visibility = View.GONE; isClickable = true; setPadding(dp(4), dp(4), dp(4), dp(4)); for (b in listOf(outOne, outAll)) addView(b, LinearLayout.LayoutParams(-1, -2)) }
        root.addView(outBox, lp(-2, -2))
        awakePop = Pick3(awakeWords) { k -> hideTip(); askAwake(k, true) }.apply { background = round(SMOKE, 26); visibility = View.GONE; isClickable = true }; root.addView(awakePop, lp(dp(304), -2))

        picker = Picker(); swatches = (0..3).map { Swatch(it) }
        swatchBox = LinearLayout(this); swatches.forEach { swatchBox.addView(it) }; picker.visibility = View.GONE
        colorBox = LinearLayout(this).apply { background = round(SMOKE, 26); visibility = View.GONE; isClickable = true; gravity = Gravity.CENTER_VERTICAL }; turnColors(false)
        root.addView(colorBox, lp(dp(300), -2))

        buildVideo()

        // หน้าเลือกรูป
        gallery = Gallery(this, sets, bold, reg, { u, c -> hero.on(c); open(u) }, { o, c -> if (o.dir.name != cur && o.at == 0) hero.on(c); resume(o) })
        gallery.onChange = { pickBar() }
        gallery.onFull = { say(s("ชุดหนึ่งใส่ได้ไม่เกิน ${Gallery.MAX} ไฟล์", "A set holds up to ${Gallery.MAX} files")) }
        pickTitle = text(18f, bold).fixed(18f, 1).mid().apply { ellipsize = android.text.TextUtils.TruncateAt.END }
        pickSub = text(14f, reg).fixed(14f, 1).apply { visibility = View.GONE }
        fun high(t: TextView): Int { t.text = "ที่ปู่ Ag 0"; t.measure(0, 0); return t.measuredHeight }   // วัดจากตัวหนังสือจริง เผื่อสระบนล่าง
        val headH = maxOf(dp(48), high(pickTitle) + high(pickSub) + dp(4))
        pickHead = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL; addView(pickTitle, LinearLayout.LayoutParams(-1, -2)); addView(pickSub, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) }) }
        pickEmpty = text(16f).apply { gravity = Gravity.CENTER; visibility = View.GONE; setPadding(dp(28), 0, dp(28), 0) }
        partBtn = button(16f) { askPhotos() }.apply { setPadding(dp(16), dp(12), dp(16), dp(12)) }
        otherBtn = button(16f) { pickLeft() }.apply { fixed(16f, 2); setPadding(dp(8), dp(4), dp(8), dp(4)); minHeight = dp(52) }; pickClose = button(16f) { pickRight() }.apply { fixed(16f, 2); setPadding(dp(8), dp(4), dp(8), dp(4)); minHeight = dp(52) }
        pickPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; isClickable = true; visibility = View.GONE; elevation = dp(6).toFloat() }
        onlyPhoto = Only(R.drawable.ic_open) { gallery.only(if (gallery.kind == 1) 0 else 1) }; onlyVideo = Only(R.drawable.ic_film) { gallery.only(if (gallery.kind == 2) 0 else 2) }
        backBtn = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER; setImageResource(R.drawable.ic_left); isFocusable = true; setOnClickListener { gallery.back() } }
        pickPage.addView(LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; addView(backBtn, LinearLayout.LayoutParams(dp(48), dp(48)).apply { leftMargin = dp(4) }); addView(pickHead, LinearLayout.LayoutParams(0, headH, 1f).apply { leftMargin = dp(16); rightMargin = dp(8) }); addView(onlyPhoto, LinearLayout.LayoutParams(dp(48), dp(48))); addView(onlyVideo, LinearLayout.LayoutParams(dp(48), dp(48)).apply { leftMargin = dp(4); rightMargin = dp(14) }) }, row(0))
        tabBox = Fair(choices("แกลเลอรี" to "Gallery", "อัลบั้ม" to "Albums", "ดูล่าสุด" to "Recent")); tabs = (0..2).map { t -> button(16f) { if (t == 0 && gallery.tab == 0) gallery.only(0); gallery.go(t) }.apply { fixed(16f) }}
        // เรียงบนจอ: แกลเลอรี อัลบั้ม ดูล่าสุด · เลขแท็บคงเดิม เพราะจำไว้ในเครื่องแล้ว
        for (i in listOf(0, 2, 1)) tabBox.addView(tabs[i], LinearLayout.LayoutParams(0, dp(48)))
        pickPage.addView(tabBox, row(6).apply { leftMargin = dp(16); rightMargin = dp(16) })
        pickPage.addView(partBtn, row(10).apply { leftMargin = dp(16); rightMargin = dp(16) })
        pickPage.addView(FrameLayout(this).apply { addView(gallery.grid, lp(-1, -1)); addView(gallery.albumGrid, lp(-1, -1)); addView(pickEmpty, lp(-1, -2, Gravity.CENTER)) }, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(12) })
        pickPage.addView(LinearLayout(this).apply {
            isBaselineAligned = false; addView(otherBtn, LinearLayout.LayoutParams(0, -1, 1f)); addView(pickClose, LinearLayout.LayoutParams(0, -1, 1f).apply { leftMargin = dp(8) }) },
            row(10).apply { leftMargin = dp(16); rightMargin = dp(16); bottomMargin = dp(24) })
        root.addView(pickPage, lp(-1, -1)); hero = Hero(); root.addView(hero, lp(-1, -1))

        // หน้าตั้งค่า
        sheet = FrameLayout(this).apply { setBackgroundColor(0x99000000.toInt()); visibility = View.GONE; elevation = dp(8).toFloat(); setOnClickListener { closeSheet() } }
        card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(12), dp(16)); isClickable = true }
        tTitle = text(24f, bold).mid(); tLog = text(16f); tHow = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        closeBtn = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER; setImageResource(R.drawable.ic_x); isFocusable = true; setOnClickListener { closeSheet() } }
        langBtn = Row(R.drawable.ic_globe, 0) { swapLang() }; langSet = Pick2(); val langBox = LangBox()
        /** แถวที่มีสวิตช์ท้ายแถว แตะตรงไหนของแถวก็ได้ · นอกจากแถวแรกของเรื่องนั้น ไม่มีไอคอน */
        fun flip(ic: Int, w: Switch, sub: Boolean = false) = Row(ic, 0) { w.toggle() }.apply { if (sub) icon.visibility = View.INVISIBLE; addView(w, LinearLayout.LayoutParams(-2, dp(48))) }
        lookRow = pill().apply { setOnCheckedChangeListener { _, on -> if (!noteQuiet) setLook(if (on) "dark" else "light") } }; lookBtn = flip(R.drawable.ic_moon, lookRow)
        awakeRow = pill().apply { setOnCheckedChangeListener { _, on -> if (!noteQuiet) askAwake(if (on) 1 else 0, false) } }; awakeLine = flip(R.drawable.ic_bulb_on, awakeRow)
        allRow = pill().apply { setOnCheckedChangeListener { _, on -> if (!noteQuiet) askAwake(if (on) 2 else 1, false) } }; allLine = flip(R.drawable.ic_bulb, allRow, true)
        noteRow = pill().apply { setOnCheckedChangeListener { _, on -> if (!noteQuiet) setNote(on) } }
        noteLine = flip(R.drawable.ic_bulb, noteRow, true); noteHint = text(16f).fixed(16f, 4)
        // อยู่กับที่เสมอ เปิดปิดอะไรแถวข้างล่างก็ไม่ขยับ
        noteBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(noteLine, LinearLayout.LayoutParams(-1, -2)); addView(noteHint, LinearLayout.LayoutParams(-1, -2).apply { leftMargin = dp(52); rightMargin = dp(edge); topMargin = -dp(4); bottomMargin = dp(16) }) }
        autoRow = pill().apply { isChecked = sp.getBoolean("auto", true); setOnCheckedChangeListener { _, on -> sp.edit().putBoolean("auto", on).apply(); AutoUpdate.plan(this@MainActivity); updTexts() } }
        autoLine = Row(R.drawable.ic_loop, 0) { autoRow.toggle() }.apply { addView(autoRow, LinearLayout.LayoutParams(-2, dp(48))); if (Build.VERSION.SDK_INT < 31) visibility = View.GONE }   // Android 11 ลงไปติดตั้งเงียบไม่ได้
        demo = Demo()
        fun small() = text(16f).fixed(16f).apply { gravity = Gravity.CENTER_VERTICAL }
        tIcon = small().apply { maxLines = 2; minHeight = dp(36) }; vIcon = small().mid().apply { gravity = Gravity.CENTER_VERTICAL or Gravity.END }
        fun slider(lo: Int, key: String, now: Int, after: () -> Unit) = SeekBar(this).apply { max = 100 - lo; progress = now - lo; setPadding(dp(10), 0, dp(10), 0)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: SeekBar, v: Int, u: Boolean) { sp.edit().putInt(key, v + lo).apply(); after() }
                override fun onStartTrackingTouch(b: SeekBar) {}; override fun onStopTrackingTouch(b: SeekBar) {} }) }
        iconBar = slider(MIN_ICON, "iconA", iconA) { levels() }
        // ปุ่มกลับเป็นค่าเดิมอยู่ท้ายเส้นปรับ แบบเดียวกับแถบความสว่าง
        resetBtn = tool { iconBar.progress = D_ICON - MIN_ICON }
        val levelsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(12), dp(12), dp(8)); clipToPadding = false
            addView(demo, LinearLayout.LayoutParams(-1, dp(132))); addView(tIcon.apply { setPadding(dp(4), 0, dp(4), 0) }, row(8))
            addView(LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; addView(iconBar, LinearLayout.LayoutParams(0, dp(48), 1f)); addView(vIcon.apply { minWidth = dp(52) }, LinearLayout.LayoutParams(-2, dp(48))); addView(resetBtn.apply { translationX = dp(12 - edge).toFloat() }, LinearLayout.LayoutParams(dp(48), dp(48))) }, LinearLayout.LayoutParams(-1, -2).apply { rightMargin = -dp(12) }) }   // ขอบขวาของไอคอนตรงกับสวิตช์ด้านบน
        // เปิด = หัวข้อเลื่อนขึ้นไปอยู่บนและเห็นเนื้อหา (ถ้าเห็นครบแล้วไม่ขยับ) · ปิด = เลื่อนกลับที่เดิมก่อน แล้วค่อยเก็บเนื้อหา หน้าจึงไม่กระโดด
        fun fold(r: Row, v: View) { val on = !foldFrom.containsKey(r); val body = v.parent as View; r.tail.animate().rotation(if (on) 90f else 0f).setDuration(120).start(); foldMove?.end()
            if (!on) { val to = foldFrom.remove(r)!!; val hide = { if (!foldFrom.containsKey(r)) { v.visibility = View.GONE; body.visibility = View.GONE } }
                if (scroll.scrollY == to || !ValueAnimator.areAnimatorsEnabled()) { scroll.scrollTo(0, to); hide(); return }
                foldMove = ValueAnimator.ofInt(scroll.scrollY, to).apply { duration = 250; addUpdateListener { scroll.scrollTo(0, it.animatedValue as Int) }; addListener(object : AnimatorListenerAdapter() { override fun onAnimationEnd(x: Animator) { foldMove = null; hide() } }); start() }; return }
            foldFrom[r] = scroll.scrollY; v.visibility = View.VISIBLE; body.visibility = View.VISIBLE
            scroll.post { val a = Rect(); r.getDrawingRect(a); scroll.offsetDescendantRectToMyCoords(r, a); val z = Rect(); body.getDrawingRect(z); scroll.offsetDescendantRectToMyCoords(body, z)
                if (foldFrom.containsKey(r) && z.bottom > scroll.scrollY + scroll.height) scroll.smoothScrollTo(0, a.top - dp(8)) } }
        logMore = button(16f) { allLog = !allLog; logText() }.apply { gravity = Gravity.CENTER; setPadding(dp(8), 0, dp(8), 0) }
        val logBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(tLog, row(0)); addView(logMore, row(10, -1, dp(48))) }
        howRow = Row(R.drawable.ic_help, R.drawable.ic_right) { fold(howRow, tHow) }; logRow = Row(R.drawable.ic_clock, R.drawable.ic_right) { fold(logRow, logBox) }
        fun inside(v: View) = FrameLayout(this).apply { v.visibility = View.GONE; visibility = View.GONE; setPadding(dp(16), dp(12), dp(16), dp(16)); addView(v, lp(-1, -2)) }
        updBtn = Row(R.drawable.ic_down, 0) { update() }; updBar = ThinBar()
        val updLine = FrameLayout(this).apply { addView(updBtn, lp(-1, -2)); addView(updBar, lp(-1, dp(3), Gravity.BOTTOM).apply { leftMargin = dp(52); rightMargin = dp(edge + 4); bottomMargin = dp(5) }) }   // เริ่มตรงตัวหนังสือ จบตรงตัวเลข
        card.addView(head(), row(0)); card.addView(group(langBox, lookBtn, awakeLine, allLine, noteBox), row(4))
        card.addView(head(), row(16)); card.addView(group(levelsBox), row(4))
        card.addView(head(), row(16)); card.addView(group(updLine, autoLine, howRow, inside(tHow), logRow, inside(logBox)), row(4))
        scroll = ScrollView(this).apply { addView(card); isVerticalScrollBarEnabled = false }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; isClickable = true; clipToOutline = true }
        box.addView(LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(28), dp(6), dp(8), dp(2)); addView(tTitle, LinearLayout.LayoutParams(0, -2, 1f)); addView(closeBtn, LinearLayout.LayoutParams(dp(52), dp(52))) }, LinearLayout.LayoutParams(-1, -2))
        box.addView(scroll, LinearLayout.LayoutParams(-1, -2)); sheet.addView(box, lp(-1, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL)); sheet.tag = box
        root.addView(sheet, lp(-1, -1))

        // ข้อความและตัวนับ อยู่บนสุดเสมอ
        note = text(16f).apply { gravity = Gravity.CENTER; setTextColor(-1); setPadding(dp(18), dp(12), dp(18), dp(12)); visibility = View.GONE; background = round(SMOKE, 16); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        fun arrow(ic: Int, d: Int) = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER; setImageDrawable(tinted(ic, -1)); background = round(0, 24, 0x55FFFFFF); setOnClickListener { view.go(d) } }
        prevBtn = arrow(R.drawable.ic_left, -1); nextBtn = arrow(R.drawable.ic_right, 1); countText = text(16f, bold).mid().apply { gravity = Gravity.CENTER; setTextColor(-1); minWidth = dp(48) }
        counter = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; background = round(SMOKE, 24); visibility = View.GONE; addView(prevBtn, LinearLayout.LayoutParams(dp(48), dp(48))); addView(countText, LinearLayout.LayoutParams(-2, -2)); addView(nextBtn, LinearLayout.LayoutParams(dp(48), dp(48))) }
        undoText = text(16f).apply { setTextColor(-1); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }; undoBtn = button(16f) { bringBack() }.apply { fixed(16f); gravity = Gravity.CENTER; setTextColor(AMBER); setPadding(dp(14), 0, dp(14), 0); background = round(0, 22, 0x55FFFFFF); maxLines = 1; compoundDrawablePadding = dp(8) }
        undoBox = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; background = round(SMOKE, 24); isClickable = true; visibility = View.GONE; setPadding(dp(18), dp(2), dp(4), dp(2)); addView(undoText, LinearLayout.LayoutParams(-2, -2, 1f)); addView(undoBtn, LinearLayout.LayoutParams(-2, dp(48)).apply { leftMargin = dp(6) }) }
        floaters = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; elevation = dp(10).toFloat(); outlineProvider = null }
        offerText = text(16f).apply { setTextColor(-1); gravity = Gravity.CENTER; minLines = 2; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }; offerBar = ThinBar()
        offerLater = button(16f) { sp.edit().putString("laterV", Updater.newer).putLong("laterT", System.currentTimeMillis()).apply(); offerBox.visibility = View.GONE }; offerGo = button(16f) { startUpdate() }
        offerLater.setTextColor(-1); offerLater.background = round(0x33FFFFFF, 14, 0x55FFFFFF); offerGo.setTextColor(-1); offerGo.background = round(Gallery.MAIN, 14, 0x55FFFFFF)
        offerRow = LinearLayout(this).apply { addView(offerLater, LinearLayout.LayoutParams(0, dp(48), 1f)); addView(offerGo, LinearLayout.LayoutParams(0, dp(48), 1f).apply { leftMargin = dp(8) }) }
        offerBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = round(SMOKE, 20); isClickable = true; visibility = View.GONE; setPadding(dp(16), dp(16), dp(16), dp(14)) }
        offerBox.addView(offerText, row(0)); offerBox.addView(offerRow, row(12)); offerBox.addView(offerBar.apply { visibility = View.GONE }, row(18, -1, dp(6)).apply { bottomMargin = dp(24) })
        floaters.addView(offerBox, LinearLayout.LayoutParams(dp(300), -2))
        floaters.addView(note, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8) }); floaters.addView(undoBox, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8) }); floaters.addView(counter, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8); bottomMargin = dp(8) })
        root.addView(floaters, lp(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { leftMargin = dp(20); rightMargin = dp(20) })


        root.setOnApplyWindowInsetsListener { _, i ->   // ไม่ให้อะไรไปอยู่ใต้รูกล้องหน้า
            val c = if (Build.VERSION.SDK_INT >= 28) i.displayCutout else null
            cutL = c?.safeInsetLeft ?: 0; cutT = c?.safeInsetTop ?: 0; cutR = c?.safeInsetRight ?: 0
            val t = maxOf(dp(16), cutT)
            pickPage.setPadding(cutL, t, cutR, 0); sheet.setPadding(cutL + dp(14), t + dp(6), cutR + dp(14), dp(26)); maxOf(cutL, cutR).let { emptyTop.setPadding(it + dp(16), t + dp(6), it + dp(16), 0) }
            root.post { place() }; i
        }
        root.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob -> if (r - l != or - ol || b - t != ob - ot) root.post { place() } }
        setContentView(root)
    }

    /** มีสองภาษา แตะแล้วสลับเลย */
    private fun swapLang() { sp.edit().putString("lang", if (th) "en" else "th").apply(); texts(); Awake.notice(this) }
    /** ยังไม่เคยแตะ = ตามโหมดของมือถือ · แตะแล้ว = เปิดหรือปิดตามที่เลือก */
    private fun setLook(k: String) { sp.edit().putString("look", k).apply(); paint(); lookText() }
    private fun lookText() {
        lookBtn.say(s("โหมดมืด", "Dark mode")); noteQuiet = true; lookRow.isChecked = dark; noteQuiet = false; lookBtn.icon.setImageResource(if (dark) R.drawable.ic_moon else R.drawable.ic_sun)
        emptyIcons()
    }
    private fun emptyIcons() { emptyInfo.setCompoundDrawables(Still(tinted(R.drawable.ic_set, if (dark) 0xFFF1F3F5.toInt() else 0xFF212529.toInt()), emptyInfo).apply { setBounds(0, 0, dp(22), dp(22)) }, null, null, null); fitTop() }
    private fun levels() {
        tIcon.text = s("ความเข้มของไอคอน", "Icon strength"); vIcon.text = "$iconA%"; dim(resetBtn, iconA != D_ICON); resetBtn.isEnabled = iconA != D_ICON
        iconBar.contentDescription = s("ความเข้มของไอคอน", "Icon strength")
        if (barOpen) { bar.animate().cancel(); bar.scaleX = 1f; bar.alpha = iconA / 100f }; demo.invalidate(); fab()
    }

    /** สี — แก้ในที่ ไม่สร้างหน้าใหม่ จอไม่กระพริบ */
    private fun paint() {
        val d = dark
        val face = if (d) 0xFF2C2E34.toInt() else 0xFFFFFFFF.toInt()
        val ink = if (d) 0xFFF1F3F5.toInt() else 0xFF212529.toInt()
        val soft = if (d) 0xFFADB5BD.toInt() else 0xFF495057.toInt()
        val chip = if (d) 0xFF3A3D45.toInt() else 0xFFE9ECEF.toInt()
        val main = Gallery.MAIN; val rip = 0x33808080; val has = view.pages.isNotEmpty()
        window.setBackgroundDrawable(ColorDrawable(if (has) bg else canvas())); root.setBackgroundColor(if (has) bg else canvas())
        emptyTitle.setTextColor(ink); emptyHint.setTextColor(soft)
        bigBtn.setTextColor(-1); bigBtn.background = round(main, 28, 0x55FFFFFF)
        emptyInfo.setTextColor(ink); emptyInfo.background = round(if (d) chip else 0xFFEDEFF2.toInt(), 24, rip)
        for ((b, ic) in listOf(openBtn to R.drawable.ic_folder, outBtn to R.drawable.ic_out, fitBtn to R.drawable.ic_fit, infoBtn to R.drawable.ic_set, bgBtn to R.drawable.ic_bucket)) b.setImageDrawable(edged(ic, -1))
        lockLook()
        pickPage.setBackgroundColor(if (d) canvas() else 0xFFF8F9FA.toInt()); pickTitle.setTextColor(ink); pickSub.setTextColor(soft); pickEmpty.setTextColor(soft)
        partBtn.setTextColor(ink); partBtn.background = round(chip, 14, rip)
        gallery.blank = chip; gallery.page = if (d) canvas() else 0xFFF8F9FA.toInt()
        gallery.ink = ink; gallery.soft = soft; backBtn.imageTintList = ColorStateList.valueOf(ink); backBtn.background = round(0, 24, rip); gallery.words(); pickBar()
        val link = if (d) 0xFF91A7FF.toInt() else main
        (sheet.tag as View).background = round(if (d) 0xFF1E1F23.toInt() else 0xFFEEF0F3.toInt(), 24)
        for (g in groups) { g.background = round(face, 16); g.dividerDrawable = InsetDrawable(GradientDrawable().apply { setColor(if (d) 0xFF3F424A.toInt() else 0xFFE3E6EA.toInt()); setSize(1, maxOf(1, dp(1) / 2)) }, dp(52), 0, 0, 0) }
        for (q in rows) q.paint(ink, soft, link); langSet.look(); langSet.invalidate(); noteHint.setTextColor(soft); awakeLook()
        for (t in listOf(tTitle, tIcon)) t.setTextColor(ink); for (t in heads + listOf(vIcon, tLog)) t.setTextColor(soft)
        closeBtn.imageTintList = ColorStateList.valueOf(ink); closeBtn.background = round(0, 26, rip); logMore.setTextColor(link); logMore.background = round(0, 12, rip); howText()
        val tone = if (d) 0xFF91A7FF.toInt() else main
        resetBtn.setImageDrawable(tinted(R.drawable.ic_reset, ink)); for (b in listOf(iconBar)) { b.progressTintList = ColorStateList.valueOf(tone); b.thumbTintList = ColorStateList.valueOf(tone); b.progressBackgroundTintList = ColorStateList.valueOf(soft) }
        val st = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        for (w in listOf(lookRow, awakeRow, allRow, noteRow, autoRow)) w.trackTintList = ColorStateList(st, intArrayOf(Gallery.MAIN, if (d) 0xFF6C747C.toInt() else 0xFF8E959D.toInt()))
        levels(); updTexts()
    }

    private val wTitle = "เปิดรูปหรือวิดีโอ\nแล้วหมุนได้อิสระ" to "Open a photo or video,\nturn it freely"
    private val wHint = "ใช้สองนิ้วหมุน ซูม และเลื่อนภาพ" to "Turn, zoom and move it with two fingers"
    private val wBig = "เปิดไฟล์" to "Open"
    private var heldFor = 0
    private var topW = 0
    /** ปุ่มตั้งค่ากว้างเท่ากันทั้งสองภาษา ไอคอนกับคำอยู่กลางปุ่ม */
    private fun fitTop() { if (topW == 0) return; val side = maxOf(0, topW - dp(22 + 8) - kotlin.math.ceil(emptyInfo.paint.measureText(emptyInfo.text.toString())).toInt())
        emptyInfo.setPadding(side / 2, 0, side - side / 2, 0); val q = emptyInfo.layoutParams as LinearLayout.LayoutParams; if (q.width != topW) { q.width = topW; emptyInfo.layoutParams = q } }
    /** หน้าแรก: เผื่อที่ให้คำที่ยาวที่สุดของทุกภาษาไว้ก่อน กดสลับภาษาหรือสว่าง/มืดแล้วไม่มีอะไรขยับ */
    private fun holdEmpty(w: Int) {
        if (w == heldFor) return; heldFor = w
        fun wide(t: TextView, vararg all: String) { t.minWidth = all.maxOf { kotlin.math.ceil(t.paint.measureText(it).toDouble()).toInt() } + 1 + t.compoundPaddingLeft + t.compoundPaddingRight }
        topW = listOf("ตั้งค่า", "Settings").maxOf { kotlin.math.ceil(emptyInfo.paint.measureText(it)).toInt() } + dp(22 + 8 + 36); emptyIcons()
        wide(bigBtn, wBig.first, wBig.second)
        for ((t, p) in listOf(emptyTitle to wTitle, emptyHint to wHint)) { val now = t.text; t.minHeight = 0
            val h = listOf(p.first, p.second).maxOf { t.text = it; t.measure(View.MeasureSpec.makeMeasureSpec(w - dp(56), View.MeasureSpec.EXACTLY), 0); t.measuredHeight }; t.text = now; t.minHeight = h }
    }
    private fun texts() {
        emptyTitle.text = s(wTitle.first, wTitle.second)
        emptyHint.text = s(wHint.first, wHint.second)
        bigBtn.text = s(wBig.first, wBig.second)
        name(openBtn, s("เปิดไฟล์", "Open")); name(outBtn, s("ปิดไฟล์", "Close")); name(fitBtn, s("ตั้งตรง", "Straight")); name(flipBtn, s("กลับด้าน", "Mirror")); name(infoBtn, s("ตั้งค่า", "Settings")); name(bgBtn, s("สีพื้นหลัง", "Background color")); listOf(s("สีเทา", "Grey"), s("สีขาว", "White"), s("สีดำ", "Black"), s("เลือกสีเอง", "Pick a color")).forEachIndexed { i, t -> swatches[i].contentDescription = t }; lockLook()
        prevBtn.contentDescription = s("ไฟล์ก่อนหน้า", "Previous file"); nextBtn.contentDescription = s("ไฟล์ถัดไป", "Next file")
        partBtn.text = s("ตอนนี้เห็นแค่บางไฟล์ที่อนุญาตไว้\nแตะที่นี่เพื่ออนุญาตทั้งหมด", "Only the files you allowed are shown.\nTap here to allow all")
        gallery.countName = { p, v -> listOfNotNull(if (p > 0 || v == 0) s("$p รูป", if (p == 1) "1 photo" else "$p photos") else null, if (v > 0) s("$v วิดีโอ", if (v == 1) "1 video" else "$v videos") else null).joinToString(" ") }; gallery.videoName = s("วิดีโอ", "Video")
        gallery.fileName = { n -> s("$n ไฟล์", if (n == 1) "1 file" else "$n files") }; gallery.headSize = full(16f).toFloat()
        gallery.dayName = { d, month -> val now = java.time.LocalDate.now(); val m = (if (th) TH_MON else EN_MON)[d.monthValue - 1]
            if (month) "$m ${d.year}" else if (d == now) s("วันนี้", "Today") else if (d == now.minusDays(1)) s("เมื่อวาน", "Yesterday") else if (d.year == now.year || d.isAfter(now.minusMonths(6))) "${(if (th) TH_DAY else EN_DAY)[d.dayOfWeek.value - 1]} ${d.dayOfMonth} $m" else "${d.dayOfMonth} $m ${d.year}" }
        vtexts(); undoBtn.text = s("เลิกทำ", "Undo"); name(sunBtn, s("ความสว่าง", "Brightness")); lightPop.words()
        gallery.photoName = { i, v -> if (v) s("วิดีโอ ลำดับที่ $i", "Video $i") else s("รูปที่ $i", "Photo $i") }
        gallery.tickName = { i, n -> if (n > 0) s("ไฟล์ที่ $i อยู่ในชุดลำดับ $n แตะเพื่อเอาออก", "File $i is number $n in the set. Tap to remove") else s("เอาไฟล์ที่ $i เข้าชุด", "Add file $i to the set") }
        gallery.words(); pickBar()
        langBtn.say(s("ภาษา", "Language")); langSet.look(); emptyInfo.text = s("ตั้งค่า", "Settings"); lookText()
        tTitle.text = s("ตั้งค่า", "Settings"); closeBtn.contentDescription = s("ปิดหน้านี้", "Close this page")
        listOf(s("ทั่วไป", "General"), s("ไอคอนและปุ่ม", "Icons and buttons"), s("แอป", "App")).forEachIndexed { i, t -> heads[i].text = t }
        awakeLine.say(s("ไม่ให้หน้าจอดับ", "Keep screen on")); allLine.say(s("ใช้กับทุกแอป", "In all apps")); noteLine.say(whole(s("แสดงการแจ้งเตือน", "Show notification"))); noteHint.text = whole(s("หยุดได้จากแถบแจ้งเตือน", "Stop it in notifications")); awakePop.words(); awakeLook(); autoLine.say(s("อัปเดตอัตโนมัติ", "Auto update")); name(resetBtn, s("กลับเป็น $D_ICON%", "Back to $D_ICON%")); howRow.say(s("วิธีใช้", "How to use")); logRow.say(s("ประวัติเวอร์ชัน", "Version history"))
        howText(); logText()
        fabKey = ""; levels(); updTexts()
    }

    /** ประวัติเวอร์ชัน: เฉพาะภาษาที่เลือก 3 รุ่นล่าสุดก่อน */
    private fun logText() {
        val all = assets.open("CHANGELOG.md").bufferedReader().use { it.readText() }.trim().split(Regex("\n\n+"))
        fun mine(l: String) = !l.startsWith("-") || l.any { it in '\u0E00'..'\u0E7F' } == th
        tLog.text = (if (allLog) all else all.take(3)).joinToString("\n\n") { b -> b.lines().filter { mine(it) }.joinToString("\n") { it.replace(Regex("^- "), "• ") } }
        logMore.text = if (allLog) s("แสดงแค่ 3 เวอร์ชันล่าสุด", "Show only the latest 3") else s("ดูเวอร์ชันเก่าทั้งหมด", "Show all older versions"); logMore.visibility = if (all.size > 3) View.VISIBLE else View.GONE
    }

    /** วิธีใช้: ไอคอนจริงคู่กับคำอธิบาย จะได้รู้ว่าปุ่มไหนคืออะไร */
    private fun howText() {
        val ink = if (dark) 0xFFF1F3F5.toInt() else 0xFF212529.toInt(); val soft = if (dark) 0xFFADB5BD.toInt() else 0xFF495057.toInt()
        val l = listOfNotNull(R.drawable.ic_bar_down to s("ไอคอนลอย กดเพื่อเปิดหรือซ่อนปุ่ม ลากไปวางขอบซ้ายหรือขวาก็ได้ สัญลักษณ์บนหัวบอกว่าไฟล์นี้เป็นรูปหรือวิดีโอ", "Floating icon. Press to show or hide the buttons, drag it to the left or right edge. The mark above it tells you if this file is a photo or a video"),
            R.drawable.ic_folder to s("เปิดไฟล์ แตะรูปหรือวิดีโอเปิดเลย หรือกดค้างแล้วลากเพื่อเลือกหลายไฟล์ หรือแตะวงกลมทีละไฟล์ ปุ่มมุมขวาบนใช้ดูเฉพาะรูปหรือเฉพาะวิดีโอ กางหรือหุบสองนิ้วเพื่อเปลี่ยนขนาดรูป รูปที่อยู่บน Google Photos กด เลือกจากที่อื่น", "Open. Tap a photo or video to open it, or hold and drag to choose several. You can also tick circles one by one. The buttons at the top right show only photos or only videos. Pinch to change the size of the photos. For photos in Google Photos, press Other places"),
            R.drawable.ic_out to s("ปิดไฟล์ เอาไฟล์นี้ออกจากจอหรือจากชุด ไฟล์จริงในมือถือไม่ถูกลบ ปิดผิดไฟล์ให้แตะเลิกทำ", "Close. Removes this file from the screen or the set. The real file on your phone is not deleted, and you can undo it"),
            R.drawable.ic_fit to s("ตั้งตรง ภาพกลับมาตรงและพอดีจอ", "Straight. The picture goes back upright and fits the screen"),
            R.drawable.ic_flip to s("กลับด้าน กลับซ้ายขวาแบบกระจก", "Mirror. Flips left and right"),
            R.drawable.ic_sun to s("ความสว่าง แตะเพื่อเปิดแถบปรับ หรือแตะค้างแล้วลากขึ้นลงเพื่อปรับทันที ถือแนวนอนให้ลากซ้ายขวา แต่ละไฟล์จำความสว่างของตัวเอง ปุ่มท้ายแถบคือกลับเท่าเดิม", "Brightness. Tap to open the slider, or hold the button and drag up or down to change it at once. In landscape, drag left or right. Each file keeps its own brightness. The button at the end of the bar goes back to the original"),
            R.drawable.ic_lock to s("ล็อก ภาพไม่ขยับและจอไม่พลิก แต่ยังปัดเปลี่ยนไฟล์ได้", "Lock. The picture stays still and the screen does not rotate. You can still flick to change file"),
            R.drawable.ic_bucket to s("สีพื้นหลัง เลือกเทา ขาว ดำ หรือสีที่ชอบ เห็นกับรูปทันที", "Background color. Choose grey, white, black or your own color and see it behind the picture at once"),
            R.drawable.ic_film to s("วิดีโอ แตะสองครั้งเพื่อเล่นหรือหยุด แตะหนึ่งครั้งเพื่อซ่อนหรือแสดงปุ่ม กดค้างขณะเล่นเพื่อดูเร็ว 2 เท่า ขณะหยุด ลากแถบขีดหรือกดปุ่มข้างปุ่มเล่นเพื่อเลื่อนทีละเฟรม", "Video. Double tap the picture to play or pause, hold it while playing to watch at 2x, tap once to hide or show the controls. While paused, drag the ruler or press the buttons beside Play to move one frame at a time"),
            R.drawable.ic_vol to s("เสียง แตะเพื่อเปิดแถบปรับ หรือแตะค้างแล้วลากขึ้นลงเพื่อปรับทันที ถือแนวนอนให้ลากซ้ายขวา เร่งได้ถึง 200% ช่วงสีเหลืองเสียงอาจแตก", "Volume. Tap to open the slider, or hold the button and drag up or down to change it at once. In landscape, drag left or right. Goes up to 200%. In the yellow part the sound may distort"),
            R.drawable.ic_bulb_on to s("ไม่ให้หน้าจอดับ เลือกได้ว่าเฉพาะแอปนี้หรือทุกแอป สีเหลืองคือใช้กับทุกแอปอยู่ แบตเหลือ 15% จะเลิกใช้กับทุกแอปเอง", "Keep screen on, in this app only or in all apps. Yellow means all apps. All apps turns off by itself when the battery is at 15%"),
            R.drawable.ic_set to s("ตั้งค่า ภาษา โหมดมืด ความเข้มของไอคอน และอัปเดตแอป", "Settings. Language, dark mode, icon strength and app updates"),
            0 to s("สองนิ้ว: หมุน ซูม และเลื่อนรูปพร้อมกัน", "Two fingers: turn, zoom and move the photo together"),
            0 to s("นิ้วเดียว: ลากเพื่อเลื่อนรูป ปัดเร็วซ้ายหรือขวาเพื่อเปลี่ยนไฟล์ในชุด", "One finger: drag to move the photo. Flick left or right to change file in a set"),
            0 to s("ดูล่าสุด: กลับมาดูชุดเดิม ทุกรูปอยู่ท่าเดิม เก็บไว้ ${Sets.KEEP} ชุด", "Recent: go back to a set with every photo as you left it. ${Sets.KEEP} sets are kept"),
            0 to s("จากแอปรูปภาพของมือถือ: เลือกรูปเดียวหรือหลายรูป กดแชร์ แล้วเลือก FreeTurn", "From your phone's photo app: share one or more photos and choose FreeTurn"),
            0 to s("ไม่ให้หน้าจอดับจะใช้แบตมากขึ้น ก่อนลบแอปนี้ให้ปิดสวิตช์นี้ เพื่อให้เวลาดับจอของมือถือกลับเป็นค่าเดิม", "Keeping the screen on uses more battery. Before you uninstall this app, turn this off so your phone gets its own screen timeout back"),
            if (Build.VERSION.SDK_INT < 31) null else 0 to s("อัปเดตอัตโนมัติ: โหลดตอนต่อ Wi-Fi และติดตั้งตอนไม่ได้ใช้แอป ปิดได้ในกลุ่มแอป", "Auto update: downloads on Wi-Fi and installs while you are not using the app. Turn it off under App"),
            0 to s("รูปต้นฉบับในมือถือไม่ถูกแก้ไข", "The original photos on your phone are never changed"))
        if (tHow.childCount == 0) l.forEach { tHow.addView(LinearLayout(this).apply { addView(ImageView(context), LinearLayout.LayoutParams(dp(22), dp(22))); addView(text(16f), LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(14) }) }, row(if (tHow.childCount == 0) 0 else 12)) }
        l.forEachIndexed { i, (ic, t) -> val r = tHow.getChildAt(i) as LinearLayout; (r.getChildAt(0) as ImageView).setImageDrawable(if (ic == 0) InsetDrawable(round(soft, 3), dp(8)) else tinted(ic, ink)); (r.getChildAt(1) as TextView).apply { setTextColor(soft)
            val cut = if (ic == 0) t.indexOf(':') else if (th) t.indexOf(' ') else t.indexOfFirst { it == '.' || it == ',' }   // ชื่อเครื่องมือเป็นตัวหนา หาเจอเร็ว
            text = if (cut <= 0) t else android.text.SpannableString(t).apply { setSpan(Face(bold), 0, cut, 0); setSpan(android.text.style.ForegroundColorSpan(ink), 0, cut, 0) }
            val m = paint.fontMetricsInt; (r.getChildAt(0).layoutParams as LinearLayout.LayoutParams).topMargin = maxOf(0, kotlin.math.round((m.descent - m.ascent - dp(22)) / 2f - textSize * .03f).toInt()) } }
    }

    fun openSheet() { hush(); hideTip(); demo.invalidate(); scroll.scrollTo(0, 0); sheet.visibility = View.VISIBLE; counter.visibility = View.GONE; updTexts() }
    fun closeSheet() { if (sheet.visibility != View.GONE) { sheet.visibility = View.GONE; updTexts() } }

    // ---------- รุ่นใหม่ ----------
    private fun checkUpdate() { if (Updater.pending(this) || Updater.busy) return; if (System.currentTimeMillis() - sp.getLong("asked", 0) > 30 * 60_000L || Updater.state == Updater.S.IDLE && sp.getString("base", null) != null) Updater.ask(this, true) }

    /** ปุ่มเดียวจบ: ยังไม่รู้ = ถามรุ่น · มีรุ่นใหม่ = โหลดและติดตั้งให้ */
    private fun update() {
        when (Updater.state) {
            Updater.S.NEWER, Updater.S.PERM, Updater.S.FAILED -> startUpdate()
            Updater.S.ASKING, Updater.S.LOADING, Updater.S.INSTALLING -> {}
            else -> Updater.ask(this, false)
        }
    }
    private fun startUpdate() {
        if (Updater.busy) return
        if (Updater.newer == "") { Updater.ask(this, false); return }
        if (Updater.allowed(this)) { sp.edit().remove("updWait").apply(); keep(); Updater.install(this); return }
        // Android ให้เจ้าของเครื่องเปิดสวิตช์นี้เองครั้งแรกครั้งเดียว เปิดแล้วกลับมาแอปทำต่อเอง
        Updater.needPermission(); sp.edit().putLong("updWait", System.currentTimeMillis()).apply()
        try { startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))) } catch (e: ActivityNotFoundException) {}
    }
    /** กลับจากหน้าอนุญาตแล้วทำต่อเอง (Android บางรุ่นปิดแอปตอนเปิดสวิตช์ จึงจำไว้ด้วย) */
    private fun continueUpdate() {
        val t = sp.getLong("updWait", 0); if (t == 0L || Updater.pending(this) || Updater.busy || !Updater.allowed(this)) return
        sp.edit().remove("updWait").apply()
        if (System.currentTimeMillis() - t > 10 * 60_000L) return
        if (Updater.newer != "") startUpdate() else { goOn = true; goOnT = SystemClock.elapsedRealtime(); Updater.ask(this, true) }
    }
    private var goOn = false; private var goOnT = 0L; private var lastUpd = ""; private var lastBar = -1

    /** ข้อความสั้นในแถวอัปเดต ให้ตัวหนังสือได้ขนาดเต็ม · รายละเอียดอยู่ในข้อความลอย */
    private fun updSays(st: Updater.S, v: String, now: String, pct: Int) = when (st) {
        Updater.S.ASKING -> s("กำลังเช็ก", "Checking")
        Updater.S.LATEST -> s("v$now ล่าสุดแล้ว", "v$now is the latest")
        Updater.S.OFFLINE -> s("เช็กไม่ได้ ลองใหม่", "Can't check. Try again")
        Updater.S.NEWER -> s("อัปเดตเป็น v$v", "Update to v$v")
        Updater.S.PERM -> s("กดอนุญาตก่อน", "Allow it first")
        Updater.S.LOADING -> s("กำลังโหลด $pct%", "Downloading $pct%")
        Updater.S.INSTALLING -> s("กำลังติดตั้ง", "Installing")
        Updater.S.FAILED -> s("ไม่สำเร็จ ลองใหม่", "Failed. Try again")
        else -> s("v$now แตะเพื่อเช็ก", "v$now. Tap to check") }

    private fun updTexts() {
        if (goOn && Updater.state == Updater.S.NEWER) { goOn = false; if (SystemClock.elapsedRealtime() - goOnT < 60_000) { startUpdate(); return } }   // เน็ตหายไปนานแล้วเพิ่งเจอรุ่นใหม่: ให้กดเอง ไม่เริ่มเอง
        val v = Updater.newer; val st = Updater.state
        val hot = v != "" && st != Updater.S.LATEST && st != Updater.S.OFFLINE
        updBtn.hot = hot; updBtn.say(s("อัปเดตแอป", "App update"), updSays(st, v, ver, Updater.pct)); updBtn.all = Updater.S.values().map { updSays(it, "88.88", "88.88", 100) }
        val soft = if (dark) 0xFFADB5BD.toInt() else 0xFF495057.toInt(); updBtn.paint(if (dark) 0xFFF1F3F5.toInt() else 0xFF212529.toInt(), soft, if (dark) 0xFF91A7FF.toInt() else Gallery.MAIN)
        val m = when (st) {
            Updater.S.OFFLINE -> s("เช็กเวอร์ชันใหม่ไม่ได้\nตรวจสอบอินเทอร์เน็ตแล้วลองใหม่", "Could not check for updates.\nSee if the phone is online.")
            Updater.S.NEWER -> s("มีเวอร์ชันใหม่ v$v", "New version v$v")
            Updater.S.PERM -> s("เปิดสวิตช์อนุญาตครั้งแรกครั้งเดียว\nแล้วกลับมา แอปจะทำต่อเอง", "Turn on the switch, just this once.\nThen come back and it carries on.")
            Updater.S.LOADING -> s("เสร็จแล้วติดตั้งให้เอง ไม่ต้องกดอะไรเพิ่ม", "It installs by itself when done")
            Updater.S.INSTALLING -> s("กำลังอัปเดต รอสักครู่\nเสร็จแล้วเปิดใหม่อีกครั้ง", "Updating, please wait.\nOpen the app again when it is done.")
            Updater.S.FAILED -> when (Updater.why) { "net" -> s("โหลดไม่สำเร็จ ใช้เวอร์ชันเดิมต่อได้\nตรวจสอบอินเทอร์เน็ตแล้วลองใหม่", "The download failed. This version still works.\nSee if the phone is online.")
                "file" -> s("ไฟล์ที่โหลดมาไม่สมบูรณ์ จึงไม่ได้ติดตั้ง\nยังใช้เวอร์ชันเดิมต่อได้", "The downloaded file was not right.\nNothing was installed.")
                "space" -> s("พื้นที่ในมือถือไม่พอ จึงอัปเดตไม่ได้\nลบไฟล์ที่ไม่ใช้ออกก่อน แล้วลองใหม่", "The phone is out of space.\nDelete some files, then try again.")
                "cancel" -> s("ยกเลิกการติดตั้งแล้ว\nยังใช้เวอร์ชันเดิมต่อได้", "The install was cancelled. You can keep using this version.")
                else -> s("ติดตั้งไม่สำเร็จ\nยังใช้เวอร์ชันเดิมต่อได้", "The install did not work. This version still works, and you can try again.") }
            else -> "" }
        val note1 = "$st${Updater.why}"   // รายละเอียดเต็มขึ้นเป็นข้อความลอย แถวในหน้าตั้งค่าไม่ยืดไม่ขยับ
        if (note1 != lastUpd) { if (lastUpd != "" && sheet.visibility == View.VISIBLE && m != "" && st != Updater.S.LOADING) say(m) else if (Updater.busy) hush(); lastUpd = note1 }
        updBar.visibility = if (st == Updater.S.LOADING || st == Updater.S.INSTALLING) View.VISIBLE else View.INVISIBLE
        val done = if (st == Updater.S.INSTALLING) 100 else Updater.pct; updBar.sweep = st == Updater.S.INSTALLING   // เดินไปทางขวาอย่างเดียว ไม่วิ่งกลับไปมา
        updBar.progress = done; updBar.invalidate(); if (updBar.visibility == View.VISIBLE && done != lastBar) { lastBar = done; android.util.Log.i("FT_BAR", "$done") }
        val wait = st == Updater.S.NEWER && Updater.hold(this)   // จะอัปเดตให้เองอยู่แล้ว ไม่ต้องกวน
        dot.visibility = if (hot && !wait) View.VISIBLE else View.GONE
        offer(hot && !wait, st, m)
    }
    /** การ์ดบอกรุ่นใหม่บนหน้ารูป กด "ไว้ก่อน" แล้วรุ่นนั้นไม่เด้งอีก 1 วัน (จุดแดงที่ปุ่มตั้งค่ายังอยู่) */
    private fun offer(hot: Boolean, st: Updater.S, m: String) {
        val later = sp.getString("laterV", "") == Updater.newer && System.currentTimeMillis() - sp.getLong("laterT", 0) < 86_400_000L
        val show = hot && (!later || st != Updater.S.NEWER) && sheet.visibility != View.VISIBLE && pickPage.visibility != View.VISIBLE
        val w = if (show) View.VISIBLE else View.GONE; if (offerBox.visibility != w) offerBox.visibility = w
        if (!show) return
        offerText.text = when (st) { Updater.S.LOADING -> "${updBtn.value.text}\n$m"; else -> m }
        offerGo.text = if (st == Updater.S.FAILED) s("ลองใหม่", "Try again") else s("อัปเดตเลย", "Update now"); offerLater.text = s("ไว้ก่อน", "Later")
        offerRow.visibility = if (Updater.busy) View.GONE else View.VISIBLE
        offerBar.visibility = if (Updater.busy) View.VISIBLE else View.GONE; offerBar.sweep = st == Updater.S.INSTALLING || st == Updater.S.ASKING; offerBar.progress = Updater.pct; offerBar.invalidate()
    }

    companion object {
        private val TH_MON = listOf("ม.ค.", "ก.พ.", "มี.ค.", "เม.ย.", "พ.ค.", "มิ.ย.", "ก.ค.", "ส.ค.", "ก.ย.", "ต.ค.", "พ.ย.", "ธ.ค."); private val EN_MON = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        private val TH_DAY = listOf("จันทร์", "อังคาร", "พุธ", "พฤหัสบดี", "ศุกร์", "เสาร์", "อาทิตย์"); private val EN_DAY = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        const val AMBER = 0xFFFFD43B.toInt(); const val INK = 0xFF15171A.toInt(); const val EDGE = 0xB8000000.toInt(); const val SMOKE = 0xD9141517.toInt(); const val MIN_ICON = 15; const val D_ICON = 75
        private const val MID = 0xFF808080.toInt()   // เทากลาง ดูรูปขาวดำง่าย
        private const val IMAGES = "android.permission.READ_MEDIA_IMAGES"; private const val VIDEO = "android.permission.READ_MEDIA_VIDEO"
        const val BIG = 1.18f   // ไอคอนในเมนู 26dp Arak เลือก (ไฟล์ต้นฉบับ 22) แผงเล่นตามสัดส่วนเดียวกัน
        const val HAT = 12   // วงกลมบนหัวสูงพ้นขอบปุ่มเท่านี้ dp
        const val MARK = 10.1f   // รัศมีวงขาวของสัญลักษณ์ dp
        const val HEAD = 26.2f   // สัญลักษณ์รูป/วิดีโออยู่เหนือกลางไอคอนลอยเท่านี้ dp
        const val V_H = 140   // ความสูงแถบเล่นวิดีโอ
        val RATES = listOf(.25f, .5f, 1f, 1.5f, 2f)
        private const val SELECTED = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
        fun isNewer(a: String, b: String): Boolean {
            val x = a.split(".").map { it.toIntOrNull() ?: 0 }; val y = b.split(".").map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
            return false
        }
    }
}
