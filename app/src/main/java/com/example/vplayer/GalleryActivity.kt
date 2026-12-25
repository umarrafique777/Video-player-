package com.example.vplayer

import android.view.ScaleGestureDetector
import android.view.MotionEvent
import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.text.TextUtils
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedCallback
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.Executors

object PlaylistHolder {
    var uris: List<String> = emptyList()
    var names: List<String> = emptyList()
    var index: Int = 0
}

private class Item(val id: Long, val name: String, val bucket: String, val dur: Long)

private class Row(
    val title: String, val sub: String, val thumb: Uri?, val aud: Boolean,
    val item: Item? = null, val bucket: String? = null, val isAllVideos: Boolean = false,
    val pl: String? = null, val idx: Int = -1
)

class GalleryActivity : Activity() {

    private val all = ArrayList<Item>()
    private val rows = ArrayList<Row>()
    private var current: String? = null
    private var showingAllVideos = false
    private var isAudio = false
    private var plMode = false
    private var plOpen: String? = null
    private var pickFor: String? = null
    private val picked = LinkedHashMap<String, PEntry>()
    private var grid = false
    private var exitOnRoot = false
    private var standalone = false
    private var loaded = false
    private var scrolled = false
    private var sigAtStart = ""
    private var backCb: OnBackInvokedCallback? = null
    private var svcFuture: ListenableFuture<MediaController>? = null

    private lateinit var header: TextView
    private lateinit var largeTitle: TextView
    private lateinit var backBtn: TextView
    private lateinit var actions: LinearLayout
    private lateinit var denyBox: LinearLayout
    private lateinit var listV: View
    private lateinit var bar: LinearLayout
    private lateinit var pickBar: LinearLayout

    private val pool = Executors.newFixedThreadPool(3)
    private val loader = Executors.newSingleThreadExecutor()
    private var loadGen = 0
    private var selecting = false
    private val selected = LinkedHashSet<Long>()
    private var dragAnchor = -1
    private var dragLast = -1
    private var dragOn = true
    private var dragBase: Set<Long> = emptySet()
    private var dragX = 0f
    private var dragY = 0f
    private var dragSpeed = 0
    private var dragStarted = false
    private var waitingIds: List<Long> = emptyList()
    private var waitingFolder = ""
    private lateinit var topNormal: LinearLayout
    private lateinit var topSelect: LinearLayout
    private lateinit var selectCount: TextView
    private lateinit var selectBar: LinearLayout
    private lateinit var reelSwitch: ReelSwitch
    private val thumbs = object : android.util.LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8192).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }
    private val ui = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences(AppKeys.PREFS_MAIN, MODE_PRIVATE) }

    private fun t(k: String) = tr(this, k)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun cellH() = when (Th.cols(this)) { 2 -> 150; 4 -> 80; 5 -> 64; 6 -> 52; else -> 100 }
    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()
    private fun baseUri(): Uri = if (isAudio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    private fun uriOf(it: Item): String = ContentUris.withAppendedId(baseUri(), it.id).toString()

    private val rowAdapter = object : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(p: Int): Any = rows[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun getView(p: Int, cv: View?, parent: ViewGroup): View {
            val v = (cv as? LinearLayout) ?: makeCell()
            val r = rows[p]
            val iv = v.getChildAt(0) as ImageView
            val col = v.getChildAt(1) as LinearLayout
            (col.getChildAt(0) as TextView).text = r.title
            (col.getChildAt(1) as TextView).text = r.sub
            loadThumb(iv, r)
            val on = selecting && isChosen(r)
            v.setBackgroundColor(if (on) 0x662979FF else 0)
            iv.alpha = if (on) 0.55f else 1f
            if (on) (col.getChildAt(0) as TextView).text = "✓ " + r.title
            return v
        }
    }

    private fun makeCell(): LinearLayout = LinearLayout(this).apply {
        if (grid) { orientation = LinearLayout.VERTICAL; setPadding(dp(6), dp(6), dp(6), dp(6)) }
        else { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(8), dp(12), dp(8)) }
        val iv = ImageView(this@GalleryActivity)
        if (grid) addView(iv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(cellH())))
        else addView(iv, LinearLayout.LayoutParams(dp(120), dp(80)))
        val col = LinearLayout(this@GalleryActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply { setTextColor(Th.fg(context)); textSize = if (grid) 12f else 16f; maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
            addView(TextView(context).apply { setTextColor(Th.sub(context)); textSize = if (grid) 11f else 13f })
        }
        if (grid) addView(col, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        else addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(12) })
    }

    @Suppress("DEPRECATION")
    private fun loadThumb(iv: ImageView, r: Row) {
        val uri = r.thumb; val key = uri?.toString() ?: ""; val aud = r.aud
        iv.tag = key; iv.scaleType = ImageView.ScaleType.CENTER; iv.setBackgroundColor(Th.thumbBg(this))
        if (aud) iv.setImageResource(android.R.drawable.ic_media_play) else iv.setImageBitmap(null)
        if (uri == null || pool.isShutdown) return
        thumbs.get(key)?.let { iv.scaleType = ImageView.ScaleType.CENTER_CROP; iv.setImageBitmap(it); return }
        try {
            pool.execute {
                if (isFinishing || isDestroyed || pool.isShutdown || iv.tag != key) return@execute
                try {
                    val bmp: Bitmap? = if (Build.VERSION.SDK_INT >= 29) contentResolver.loadThumbnail(uri, Size(240, 160), null)
                    else if (!aud) MediaStore.Video.Thumbnails.getThumbnail(contentResolver, ContentUris.parseId(uri), MediaStore.Video.Thumbnails.MINI_KIND, null)
                    else null
                    if (bmp != null) thumbs.put(key, bmp)
                    if (bmp != null) ui.post {
                        if (!isFinishing && !isDestroyed && iv.tag == key) {
                            iv.scaleType = ImageView.ScaleType.CENTER_CROP; iv.setImageBitmap(bmp)
                        }
                    }
                } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
    }

    private fun permName(): String =
        if (Build.VERSION.SDK_INT >= 33) (if (isAudio) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_MEDIA_VIDEO)
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun hasPerm() = checkSelfPermission(permName()) == PackageManager.PERMISSION_GRANTED

    private fun titleNow(): String {
        val base = when {
            plMode && plOpen != null -> plOpen!!
            plMode -> t("playlists_title")
            showingAllVideos -> t("all_videos")
            current != null -> current!!
            isAudio -> t("audio_title")
            else -> t("video_gallery")
        }
        return if (pickFor != null) "+ $base" else base
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        migrateDefaults(this)
        sigAtStart = Th.sig(this)
        Th.applyBars(this)
        val kind = if (savedInstanceState != null) (prefs.getString("gkind", "v") ?: "v") else (intent.getStringExtra("kind") ?: "v")
        isAudio = kind == "a"; plMode = kind == "p"
        prefs.edit().putString("gkind", kind).apply()
        exitOnRoot = intent.getBooleanExtra("exitOnRoot", false)
        standalone = intent.getBooleanExtra("standalone", false)
        grid = prefs.getBoolean("grid", true)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT; applyBrightness(this)
        backCb = installBack(this) { handleBack() }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Th.bg(this@GalleryActivity)) }
        val topBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), dp(6), dp(6), 0) }
        backBtn = iconBtn("back", 32f) { handleBack() }.apply { visibility = View.GONE }
        top.addView(backBtn)
        header = TextView(this).apply { setTextColor(Th.fg(context)); textSize = 20f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(8), 0, dp(8), 0) }
        top.addView(header, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(TextView(this).apply { text = t("reel_short"); setTextColor(Th.fg(context)); textSize = 13f; maxLines = 1; isAllCaps = true; setTypeface(typeface, android.graphics.Typeface.BOLD) })
        reelSwitch = ReelSwitch(this, prefs.getBoolean("reel", false)).apply {
            contentDescription = t("reel_short")
            setOnClickListener {
                val on = !prefs.getBoolean("reel", false)
                prefs.edit().putBoolean("reel", on).apply()
                set(on)
            }
        }
        top.addView(reelSwitch, LinearLayout.LayoutParams(dp(52), dp(40)).apply { leftMargin = dp(6); rightMargin = dp(4) })
        top.addView(iconBtn("settings", 24f) { startActivity(Intent(this, SettingsActivity::class.java)) })
        topBox.addView(top, LinearLayout.LayoutParams(-1, -2))
        largeTitle = TextView(this).apply { setTextColor(Th.fg(context)); textSize = 32f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(20), dp(2), dp(20), dp(10)) }
        topBox.addView(largeTitle, LinearLayout.LayoutParams(-1, -2))
        topNormal = topBox
        root.addView(topBox, LinearLayout.LayoutParams(-1, -2))
        topSelect = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), dp(10), dp(6), dp(10)); visibility = View.GONE
        }
        topSelect.addView(iconBtn("close", 24f) { endSelect() })
        selectCount = TextView(this).apply { setTextColor(Th.fg(context)); textSize = 20f; setPadding(dp(8), 0, dp(8), 0) }
        topSelect.addView(selectCount, LinearLayout.LayoutParams(0, -2, 1f))
        topSelect.addView(iconBtn("all", 24f) { selectAll() })
        root.addView(topSelect, LinearLayout.LayoutParams(-1, -2))
        refreshHeader()

        actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(10), 0, dp(10), dp(8)); visibility = View.GONE }
        root.addView(actions, LinearLayout.LayoutParams(-1, -2))

        denyBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(24), dp(24), dp(24), dp(24)); visibility = View.GONE
            addView(TextView(context).apply { text = t("perm_needed"); setTextColor(Th.fg(context)); textSize = 16f; gravity = Gravity.CENTER })
            addView(Button(context).apply { text = t("open_settings"); setOnClickListener { openAppSettings() } })
        }
        root.addView(denyBox, LinearLayout.LayoutParams(-1, -2))

        listV = if (grid) GridView(this).apply {
            numColumns = Th.cols(this@GalleryActivity); horizontalSpacing = dp(4); verticalSpacing = dp(4); adapter = rowAdapter
            setOnItemClickListener { _, v, pos, _ -> rows.getOrNull(pos)?.let { onRow(it, v) } }
            setOnItemLongClickListener { _, _, pos, _ -> rows.getOrNull(pos)?.let { onRowLong(it) }; true }
        } else ListView(this).apply {
            adapter = rowAdapter
            setOnItemClickListener { _, v, pos, _ -> rows.getOrNull(pos)?.let { onRow(it, v) } }
            setOnItemLongClickListener { _, _, pos, _ -> rows.getOrNull(pos)?.let { onRowLong(it) }; true }
        }
        root.addView(listV, LinearLayout.LayoutParams(-1, 0, 1f))
        setupPinch()

        bar = buildBar(this, { switchKind(false) }, { switchKind(true) }, { showPlaylists() }, { pickFile() }).apply {
            setPadding(dp(8), dp(8), dp(8), dp(14))
        }
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
        if (exitOnRoot || standalone) {
            bar.addView(barBtn(this, "video", t("video_gallery")) {
                if (standalone) {
                    startActivity(Intent(this, MainActivity::class.java).putExtra("fromHolder", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                } else {
                    PlaylistHolder.uris = emptyList()
                    PlaylistHolder.names = emptyList()
                    setResult(RESULT_OK, Intent().putExtra("resumeSaved", true))
                }
                finish()
            })
        }

        pickBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(dp(8), dp(8), dp(8), dp(14)); visibility = View.GONE
        }
        root.addView(pickBar, LinearLayout.LayoutParams(-1, -2))
        selectBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), dp(8), dp(8), dp(14)); visibility = View.GONE
        }
        selectBar.addView(iconAction("share", t("share")) { shareSelected() })
        selectBar.addView(iconAction("copy", t("copy_to")) { chooseFolder(false) })
        selectBar.addView(iconAction("move", t("move_to")) { chooseFolder(true) })
        selectBar.addView(iconAction("delete", t("delete")) { deleteSelected() })
        root.addView(selectBar, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)

        if (plMode) openPlaylistsStart() else if (hasPerm()) load() else requestPermissions(arrayOf(permName()), 7)
    }

    override fun onResume() {
        super.onResume()
        reelSwitch.set(prefs.getBoolean("reel", false))
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT; applyBrightness(this)
        if (Th.sig(this) != sigAtStart) { recreate(); return }
        if (!loaded && !plMode && hasPerm()) load()
    }

    private fun iconAction(icon: String, label: String, extra: String = "", action: () -> Unit): TextView = TextView(this).apply {
        text = android.text.TextUtils.concat(Ic.icon(icon, Color.WHITE, 22), extra)
        contentDescription = label; textSize = 14f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        setPadding(dp(4), dp(12), dp(4), dp(12)); setBackgroundColor(0xFF1C1C1E.toInt())
        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        setOnClickListener { action() }
    }

    private fun iconBtn(label: String, size: Float, action: () -> Unit): TextView = TextView(this).apply {
        text = Ic.icon(label, Th.fg(context), size.toInt().coerceAtMost(28)); textSize = size; gravity = Gravity.CENTER
        setPadding(dp(12), dp(8), dp(12), dp(8)); setOnClickListener { action() }
    }

    private fun isRootLevel(): Boolean = if (plMode) plOpen == null else (current == null && !showingAllVideos)

    private fun refreshHeader() {
        val title = titleNow()
        header.text = title; largeTitle.text = title
        backBtn.visibility = if (isRootLevel()) View.GONE else View.VISIBLE
        applyCollapse()
    }

    private fun applyCollapse() {
        val large = isRootLevel()
        largeTitle.visibility = if (large) View.VISIBLE else View.GONE
        header.alpha = if (large) 0f else 1f
    }

    // 3 two-finger zoom changes the number of grid columns
    private fun setupPinch() {
        val gv = listV as? GridView ?: return
        var factor = 1f
        var pinching = false
        val det = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                factor *= d.scaleFactor
                val cols = Th.cols(this@GalleryActivity)
                val next = if (factor > 1.25f) cols - 1 else if (factor < 0.8f) cols + 1 else return true
                factor = 1f
                if (next !in 2..6) return true
                prefs.edit().putInt("cols", next).apply()
                sigAtStart = Th.sig(this@GalleryActivity)
                val first = gv.firstVisiblePosition
                gv.numColumns = next
                gv.adapter = rowAdapter
                gv.setSelection(first)
                return true
            }
        })
        gv.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) { pinching = false; factor = 1f }
            if (dragAnchor >= 0) return@setOnTouchListener dragTouch(gv, e)
            det.onTouchEvent(e)
            if (e.pointerCount > 1 && !pinching) {
                pinching = true
                val cancel = MotionEvent.obtain(e)
                cancel.action = MotionEvent.ACTION_CANCEL
                gv.onTouchEvent(cancel)
                cancel.recycle()
            }
            pinching
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 8) return
        if (plMode) return
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) load() else showDenied()
    }

    private fun showDenied() { denyBox.visibility = View.VISIBLE; listV.visibility = View.GONE }
    private fun openAppSettings() = startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

    private fun switchKind(audio: Boolean) {
        saveScroll(); plMode = false; plOpen = null; showingAllVideos = false
        prefs.edit().putString("gkind", if (audio) "a" else "v").apply()
        if (isAudio == audio && loaded) { showFolders(); return }
        isAudio = audio; loaded = false; current = null; all.clear(); rows.clear()
        rowAdapter.notifyDataSetChanged(); refreshHeader(); buildActions()
        if (hasPerm()) load() else requestPermissions(arrayOf(permName()), 7)
    }

    private fun deliver() {
        prefs.edit().putBoolean("fromAll", showingAllVideos).apply()
        if (standalone) {
            if (PipState.active) playViaService()
            else {
                startActivity(Intent(this, MainActivity::class.java).putExtra("fromHolder", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                finish()
            }
            return
        }
        setResult(RESULT_OK, Intent()); finish()
    }

    private fun playViaService() {
        val u = PlaylistHolder.uris; if (u.isEmpty()) return
        val items = u.mapIndexed { i, s -> makeItem(s, PlaylistHolder.names.getOrNull(i)) }
        val idx = PlaylistHolder.index.coerceIn(0, items.size - 1)
        val start = getVideoPos(this, u[idx]); val title = PlaylistHolder.names.getOrNull(idx) ?: ""
        PlaylistHolder.uris = emptyList(); PlaylistHolder.names = emptyList()
        val f = svcFuture ?: MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync().also { svcFuture = it }
        f.addListener({
            try { val c = f.get(); c.setMediaItems(items, idx, start); c.prepare(); c.play(); toast(title) } catch (_: Exception) {}
        }, { r -> ui.post(r) })
    }

    private fun pickFile() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"; putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("video/*", "audio/*"))
        }, 100)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 201) {
            if (resultCode == RESULT_OK) { endSelect(); reload() }
            return
        }
        if (requestCode == 202) {
            if (resultCode == RESULT_OK) runTransfer(waitingIds, waitingFolder, true)
            return
        }
        if (requestCode == 100 && resultCode == RESULT_OK && data?.data != null) {
            val u = data.data!!
            try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            PlaylistHolder.uris = listOf(u.toString()); PlaylistHolder.names = emptyList(); PlaylistHolder.index = 0
            prefs.edit().putBoolean("resumePl", false).apply(); deliver()
        }
    }

    private fun load() {
        loaded = true; denyBox.visibility = View.GONE; listV.visibility = View.VISIBLE; all.clear()
        val gen = ++loadGen
        val audio = isAudio
        val base = baseUri()
        val bucketCol = if (Build.VERSION.SDK_INT >= 29) MediaStore.MediaColumns.BUCKET_DISPLAY_NAME else MediaStore.MediaColumns.DATA
        val durCol = if (audio) MediaStore.Audio.Media.DURATION else MediaStore.Video.Media.DURATION
        val sort = if (audio) MediaStore.MediaColumns.DISPLAY_NAME + " ASC" else MediaStore.MediaColumns.DATE_ADDED + " DESC"
        loader.execute {
            val found = ArrayList<Item>()
            try {
                contentResolver.query(base, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, bucketCol, durCol), null, null, sort)?.use { c ->
                    while (c.moveToNext()) {
                        var bk = c.getString(2) ?: "Other"
                        if (Build.VERSION.SDK_INT < 29) bk = bk.substringBeforeLast('/').substringAfterLast('/')
                        found.add(Item(c.getLong(0), c.getString(1) ?: "file", bk, c.getLong(3)))
                    }
                }
            } catch (_: Exception) {}
            ui.post {
                if (gen != loadGen || isFinishing || isDestroyed) return@post
                all.clear(); all.addAll(found)
                if (plMode) return@post
                if (all.isEmpty()) Toast.makeText(this, t("nothing"), Toast.LENGTH_LONG).show()
                if (current != null && all.none { it.bucket == current }) current = null
                val cur = current
                if (showingAllVideos) showAllVideos() else if (cur != null) showItems(cur) else showFolders()
                focusPlayed()
            }
        }
    }

    private fun scrollKey(): String = when {
        plMode -> "p|" + (plOpen ?: "\u0000root")
        showingAllVideos -> (if (isAudio) "a|" else "v|") + "\u0000all"
        else -> (if (isAudio) "a|" else "v|") + (current ?: "\u0000root")
    }

    private fun saveScroll() {
        if (rows.isEmpty() || (!plMode && !loaded)) return
        val lv = listV as? AbsListView ?: return
        getSharedPreferences(AppKeys.PREFS_SCROLL, MODE_PRIVATE).edit()
            .putString(scrollKey(), "${lv.firstVisiblePosition},${lv.getChildAt(0)?.top ?: 0}").apply()
    }

    private fun restoreScroll() {
        val s = getSharedPreferences(AppKeys.PREFS_SCROLL, MODE_PRIVATE).getString(scrollKey(), null) ?: return
        val p = s.split(","); val idx = (p[0].toIntOrNull() ?: return).coerceIn(0, (rows.size - 1).coerceAtLeast(0))
        val top = p.getOrNull(1)?.toIntOrNull() ?: 0
        listV.post { when (val v = listV) { is ListView -> v.setSelectionFromTop(idx, top); is GridView -> v.setSelection(idx) } }
    }

    override fun onPause() { saveScroll(); super.onPause() }

    private fun fmt(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) String.format("%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60) else String.format("%d:%02d", s / 60, s % 60)
    }

    private fun showFolders() {
        current = null; showingAllVideos = false; rows.clear()
        if (!isAudio && all.isNotEmpty()) {
            var sub = "${all.size} " + t("video_unit")
            if (pickFor != null) {
                val pc = all.count { picked.containsKey(uriOf(it)) }
                if (pc > 0) sub += "   ✓ $pc"
            }
            rows.add(Row(t("all_videos"), sub, ContentUris.withAppendedId(baseUri(), all[0].id), false, isAllVideos = true))
        }
        for ((b, l) in all.groupBy { it.bucket }.toSortedMap(String.CASE_INSENSITIVE_ORDER)) {
            var sub = "${l.size} " + t(if (isAudio) "audio_unit" else "video_unit")
            if (pickFor != null) { val pc = l.count { picked.containsKey(uriOf(it)) }; if (pc > 0) sub += "   ✓ $pc" }
            rows.add(Row(b, sub, ContentUris.withAppendedId(baseUri(), l[0].id), isAudio, bucket = b))
        }
        refreshHeader(); buildActions(); if (pickFor != null) updatePickBar()
        rowAdapter.notifyDataSetChanged(); restoreScroll()
    }

    private fun showAllVideos() {
        current = null; showingAllVideos = true; rows.clear()
        for (v in all) {
            val u = ContentUris.withAppendedId(baseUri(), v.id)
            val mark = if (pickFor == null) "" else if (picked.containsKey(u.toString())) "✓  " else "○  "
            rows.add(Row(mark + v.name, fmt(v.dur), u, isAudio, item = v))
        }
        refreshHeader(); buildActions(); if (pickFor != null) updatePickBar()
        rowAdapter.notifyDataSetChanged(); restoreScroll()
    }

    private fun showItems(bucket: String) {
        current = bucket; showingAllVideos = false; rows.clear()
        for (v in all.filter { it.bucket == bucket }) {
            val u = ContentUris.withAppendedId(baseUri(), v.id)
            val mark = if (pickFor == null) "" else if (picked.containsKey(u.toString())) "✓  " else "○  "
            rows.add(Row(mark + v.name, fmt(v.dur), u, isAudio, item = v))
        }
        refreshHeader(); buildActions(); if (pickFor != null) updatePickBar()
        rowAdapter.notifyDataSetChanged(); restoreScroll()
    }

    private fun showPlaylists() { saveScroll(); plMode = true; prefs.edit().putString("gkind", "p").apply(); showPlaylistList() }

    private fun openPlaylistsStart() {
        val po = prefs.getString("plOpen", null)
        if (po != null && Playlists.names(this).contains(po)) showPlaylistItems(po) else showPlaylistList()
    }

    private fun showPlaylistList() {
        plOpen = null; prefs.edit().remove("plOpen").apply(); denyBox.visibility = View.GONE; listV.visibility = View.VISIBLE; rows.clear()
        for (n in Playlists.names(this)) {
            val l = Playlists.get(this, n); val first = l.firstOrNull()
            rows.add(Row(n, "${l.size} " + t("items_unit"), first?.let { Uri.parse(it.uri) }, first?.aud ?: false, pl = n))
        }
        refreshHeader(); buildActions(); rowAdapter.notifyDataSetChanged(); restoreScroll()
        if (rows.isEmpty()) toast(t("no_pl"))
    }

    private fun showPlaylistItems(name: String) {
        plOpen = name; prefs.edit().putString("plOpen", name).apply(); denyBox.visibility = View.GONE; listV.visibility = View.VISIBLE; rows.clear()
        val l = Playlists.get(this, name)
        for ((i, e) in l.withIndex()) {
            rows.add(Row(e.name.ifEmpty { "file" }, "${i + 1}", Uri.parse(e.uri), e.aud, pl = name, idx = i))
        }
        refreshHeader(); buildActions(); rowAdapter.notifyDataSetChanged(); restoreScroll()
        if (rows.isEmpty()) toast(t("empty_pl"))
    }

    private fun buildActions() {
        actions.removeAllViews()
        if (!plMode || pickFor != null) { actions.visibility = View.GONE; return }
        actions.visibility = View.VISIBLE
        val po = plOpen
        if (po == null) actions.addView(iconAction("add", t("new_pl")) { askNewPlaylist() })
        else {
            actions.addView(iconAction("play", t("play_all")) { playPlaylist(po, 0) })
            actions.addView(iconAction("add", t("add")) { startPick(po) })
            actions.addView(iconAction("edit", t("rename")) { askRename(po) })
            actions.addView(iconAction("delete", t("delete")) { askDelete(po) })
        }
    }

    private fun askName(titleKey: String, initial: String, onOk: (String) -> Unit) {
        val et = EditText(this).apply { setSingleLine(true); setText(initial); setSelection(text.length) }
        val box = LinearLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(et, LinearLayout.LayoutParams(-1, -2)) }
        AlertDialog.Builder(this).setTitle(t(titleKey)).setView(box)
            .setPositiveButton(t("ok")) { _, _ -> onOk(et.text.toString().trim()) }.setNegativeButton(t("cancel"), null).show()
    }

    private fun askNewPlaylist() = askName("new_pl", "") { n ->
        if (n.isEmpty()) return@askName
        if (!Playlists.create(this, n)) { toast(t("exists")); return@askName }
        showPlaylistItems(n)
    }

    private fun askRename(old: String) = askName("rename", old) { n ->
        if (n.isEmpty() || n == old) return@askName
        if (!Playlists.rename(this, old, n)) { toast(t("exists")); return@askName }
        if (prefs.getString("lastPl", null) == old) prefs.edit().putString("lastPl", n).apply()
        if (plOpen != null) showPlaylistItems(n) else showPlaylistList()
    }

    private fun askDelete(name: String) {
        AlertDialog.Builder(this).setMessage("${t("sure")} \"$name\"?")
            .setPositiveButton(t("delete")) { _, _ -> Playlists.delete(this, name); showPlaylistList() }
            .setNegativeButton(t("cancel"), null).show()
    }

    private fun playPlaylist(name: String, start: Int) {
        val l = Playlists.get(this, name)
        if (l.isEmpty()) { toast(t("empty_pl")); return }
        PlaylistHolder.uris = l.map { it.uri }; PlaylistHolder.names = l.map { it.name }; PlaylistHolder.index = start.coerceIn(0, l.size - 1)
        prefs.edit().putString("lastKind", "p").putString("lastPl", name).putBoolean("resumePl", true).putLong("lastItemId", -1L).apply()
        deliver()
    }

    private fun startPick(name: String) {
        pickFor = name; picked.clear(); bar.visibility = View.GONE; pickBar.visibility = View.VISIBLE
        switchKind(false); updatePickBar()
    }

    private fun updatePickBar() {
        pickBar.removeAllViews()
        pickBar.addView(iconAction("gallery", t("gallery")) { switchKind(false) })
        pickBar.addView(iconAction("music", t("audio")) { switchKind(true) })
        if (current != null || showingAllVideos) pickBar.addView(iconAction("all", t("all")) { pickAll() })
        pickBar.addView(iconAction("check", t("done"), " ${picked.size}") { finishPick(true) })
        pickBar.addView(iconAction("close", t("close")) { finishPick(false) })
    }

    private fun togglePick(item: Item) {
        val u = uriOf(item)
        if (picked.containsKey(u)) picked.remove(u) else picked[u] = PEntry(u, item.name.substringBeforeLast('.'), isAudio)
        saveScroll()
        if (showingAllVideos) showAllVideos() else current?.let { showItems(it) }
    }

    private fun pickAll() {
        val list = if (showingAllVideos) all else all.filter { it.bucket == (current ?: return) }
        val allPicked = list.all { picked.containsKey(uriOf(it)) }
        for (it in list) { val u = uriOf(it); if (allPicked) picked.remove(u) else if (!picked.containsKey(u)) picked[u] = PEntry(u, it.name.substringBeforeLast('.'), isAudio) }
        saveScroll()
        if (showingAllVideos) showAllVideos() else current?.let { showItems(it) }
    }

    private fun finishPick(save: Boolean) {
        val name = pickFor ?: return; saveScroll()
        if (save && picked.isNotEmpty()) { val n = Playlists.add(this, name, picked.values); toast("$n " + t("added")) }
        pickFor = null; picked.clear(); pickBar.visibility = View.GONE; bar.visibility = View.VISIBLE
        plMode = true; prefs.edit().putString("gkind", "p").apply(); showPlaylistItems(name)
    }

    private fun onRow(r: Row, cell: View? = null) {
        if (selecting) { toggleSelect(r); return }
        saveScroll()
        if (r.isAllVideos) { showAllVideos(); return }
        r.bucket?.let { showItems(it); return }
        r.pl?.let { p -> if (r.idx < 0) showPlaylistItems(p) else playPlaylist(p, r.idx); return }
        val item = r.item ?: return
        if (pickFor != null) { togglePick(item); return }
        val list = if (showingAllVideos) all else all.filter { it.bucket == current }
        PlaylistHolder.uris = list.map { ContentUris.withAppendedId(baseUri(), it.id).toString() }
        PlaylistHolder.names = list.map { it.name.substringBeforeLast('.') }
        PlaylistHolder.index = list.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
        prefs.edit().putString("lastFolder", current).putString("lastKind", if (isAudio) "a" else "v").putBoolean("resumePl", false).putLong("lastItemId", item.id).apply()
        deliver()
    }

    private fun onRowLong(r: Row) {
        if (pickFor != null) return
        if (!plMode) { if (!r.isAllVideos) { startSelect(r); beginDrag(r) }; return }
        val p = r.pl ?: return
        if (r.idx < 0) AlertDialog.Builder(this).setTitle(p).setItems(arrayOf(t("play_all"), t("rename"), t("delete"))) { _, w ->
            when (w) { 0 -> playPlaylist(p, 0); 1 -> askRename(p); 2 -> askDelete(p) }
        }.show()
        else AlertDialog.Builder(this).setTitle(r.title).setItems(arrayOf(t("remove"))) { _, _ ->
            Playlists.removeAt(this, p, r.idx); saveScroll(); showPlaylistItems(p)
        }.show()
    }

    private var focusDone = false

    private fun focusPlayed() {
        if (focusDone || pickFor != null) return
        focusDone = true
        val id = intent.getStringExtra("focus")?.let { Uri.parse(it).lastPathSegment?.toLongOrNull() } ?: return
        val item = all.firstOrNull { it.id == id } ?: return
        if (prefs.getBoolean("fromAll", false)) showAllVideos() else showItems(item.bucket)
        val index = rows.indexOfFirst { it.item?.id == id }
        val gv = listV as? GridView ?: return
        if (index < 0) return
        gv.post {
            gv.setSelection(index)
            if (intent.getBooleanExtra("shrink", false)) gv.post { shrinkInto(gv, index) }
        }
    }

    /** The full screen picture shrinks into the video's tile. */
    private fun shrinkInto(gv: GridView, index: Int) {
        val cell = gv.getChildAt(index - gv.firstVisiblePosition) as? ViewGroup ?: return
        val picture = cell.getChildAt(0) as? ImageView ?: return
        val screen = window.decorView as ViewGroup
        screen.postDelayed({
            val drawable = picture.drawable ?: return@postDelayed
            if (isFinishing || isDestroyed || screen.width == 0) return@postDelayed
            val overlay = ImageView(this).apply {
                setImageDrawable(drawable.constantState?.newDrawable() ?: drawable)
                scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Color.BLACK)
            }
            screen.addView(overlay, ViewGroup.LayoutParams(-1, -1))
            val at = IntArray(2); picture.getLocationInWindow(at)
            overlay.pivotX = 0f; overlay.pivotY = 0f
            overlay.animate()
                .x(at[0].toFloat()).y(at[1].toFloat())
                .scaleX(picture.width.toFloat() / screen.width).scaleY(picture.height.toFloat() / screen.height)
                .setDuration(280).setInterpolator(android.view.animation.DecelerateInterpolator())
                .withEndAction { screen.removeView(overlay) }.start()
        }, 90L)
    }

    private fun beginDrag(r: Row) {
        if (listV !is GridView) return
        dragAnchor = rows.indexOf(r); dragLast = dragAnchor; dragStarted = false
        dragOn = isChosen(r); dragBase = HashSet(selected)
    }

    private val autoScroll = object : Runnable {
        override fun run() {
            val gv = listV as? GridView ?: return
            if (dragAnchor < 0 || dragSpeed == 0) return
            gv.scrollListBy(dragSpeed)
            applyDrag(gv)
            gv.postDelayed(this, 16L)
        }
    }

    private fun dragTouch(gv: GridView, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { endDrag(gv); return false }
            MotionEvent.ACTION_MOVE -> {
                if (!dragStarted) {
                    dragStarted = true
                    val cancel = MotionEvent.obtain(e)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    gv.onTouchEvent(cancel)
                    cancel.recycle()
                }
                dragX = e.x; dragY = e.y
                val edge = dp(80)
                val wasStill = dragSpeed == 0
                dragSpeed = if (dragY > gv.height - edge) dp(12) else if (dragY < edge) -dp(12) else 0
                if (wasStill && dragSpeed != 0) gv.post(autoScroll)
                applyDrag(gv)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> endDrag(gv)
        }
        return true
    }

    private fun endDrag(gv: GridView) {
        dragAnchor = -1; dragSpeed = 0
        gv.removeCallbacks(autoScroll)
    }

    private fun applyDrag(gv: GridView) {
        val pos = gv.pointToPosition(dragX.toInt(), dragY.toInt())
        if (pos < 0 || pos == dragLast || !selecting) return
        dragLast = pos
        selected.clear(); selected.addAll(dragBase)
        for (i in minOf(dragAnchor, pos)..maxOf(dragAnchor, pos)) {
            val row = rows.getOrNull(i) ?: continue
            if (row.isAllVideos) continue
            if (dragOn) selected.addAll(idsOf(row)) else selected.removeAll(idsOf(row).toSet())
        }
        refreshSelection()
    }

    // Multi-select: long press a video or folder
    private fun idsOf(r: Row): List<Long> {
        val item = r.item
        if (item != null) return listOf(item.id)
        val b = r.bucket ?: return emptyList()
        return all.filter { it.bucket == b }.map { it.id }
    }

    private fun isChosen(r: Row): Boolean {
        val ids = idsOf(r)
        return ids.isNotEmpty() && selected.containsAll(ids)
    }

    private fun startSelect(r: Row) {
        if (selecting) { toggleSelect(r); return }
        selecting = true; selected.clear()
        topSelect.minimumHeight = topNormal.height   // keep the grid still under the finger
        topNormal.visibility = View.GONE; topSelect.visibility = View.VISIBLE
        bar.visibility = View.GONE; selectBar.visibility = View.VISIBLE
        toggleSelect(r)
    }

    private fun toggleSelect(r: Row) {
        val ids = idsOf(r)
        if (ids.isEmpty()) return
        if (selected.containsAll(ids)) selected.removeAll(ids.toSet()) else selected.addAll(ids)
        refreshSelection()
    }

    private fun selectAll() {
        val ids = rows.filter { !it.isAllVideos }.flatMap { idsOf(it) }
        if (selected.containsAll(ids)) selected.clear() else selected.addAll(ids)
        refreshSelection()
    }

    private fun refreshSelection() {
        selectCount.text = "${selected.size} ${t("selected")}"
        rowAdapter.notifyDataSetChanged()
    }

    private fun endSelect() {
        if (!selecting) return
        selecting = false; selected.clear()
        topSelect.visibility = View.GONE; topNormal.visibility = View.VISIBLE
        selectBar.visibility = View.GONE; bar.visibility = View.VISIBLE
        rowAdapter.notifyDataSetChanged()
    }

    private fun reload() { saveScroll(); loaded = false; load() }

    private fun shareSelected() {
        if (selected.isEmpty()) return
        if (selected.size > 100) { toast(t("too_many")); return }
        val uris = ArrayList(selected.map { FileOps.uri(isAudio, it) })
        val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = if (isAudio) "audio/*" else "video/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            val clip = android.content.ClipData.newRawUri("", uris[0])
            for (u in uris.drop(1)) clip.addItem(android.content.ClipData.Item(u))
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, t("share")))
    }

    // Android 10 and older need the storage write permission
    private fun canWrite(): Boolean {
        if (Build.VERSION.SDK_INT >= 30) return true
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) return true
        requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 8)
        return false
    }

    private fun deleteSelected() {
        if (selected.isEmpty() || !canWrite()) return
        val ids = selected.toList()
        val audio = isAudio
        if (Build.VERSION.SDK_INT >= 30) {
            // Android shows its own confirmation
            try {
                val request = MediaStore.createDeleteRequest(contentResolver, ids.map { FileOps.uri(audio, it) })
                startIntentSenderForResult(request.intentSender, 201, null, 0, 0, 0)
            } catch (_: Exception) { toast(t("failed_n")) }
            return
        }
        AlertDialog.Builder(this).setMessage("${t("delete")} ${ids.size}?")
            .setPositiveButton(t("delete")) { _, _ -> runJob(ids.size) { FileOps.delete(applicationContext, audio, ids) } }
            .setNegativeButton(t("cancel"), null).show()
    }

    private fun chooseFolder(move: Boolean) {
        if (selected.isEmpty()) return
        if (Build.VERSION.SDK_INT < 29 || move) { if (!canWrite()) return }
        val ids = selected.toList()
        val folders = FileOps.folders(this, isAudio)
        val labels = arrayOf("+ " + t("new_folder")) + folders.map { it.trimEnd('/').removePrefix("/storage/emulated/0/") }.toTypedArray()
        AlertDialog.Builder(this).setTitle(t(if (move) "move_to" else "copy_to")).setItems(labels) { _, w ->
            if (w == 0) askName("new_folder", "") { n ->
                if (n.isNotEmpty()) startTransfer(ids, FileOps.newFolder(isAudio, n), move)
            } else startTransfer(ids, folders[w - 1], move)
        }.show()
    }

    private fun startTransfer(ids: List<Long>, folder: String, move: Boolean) {
        if (move && Build.VERSION.SDK_INT >= 30) {
            waitingIds = ids; waitingFolder = folder
            try {
                val request = MediaStore.createWriteRequest(contentResolver, ids.map { FileOps.uri(isAudio, it) })
                startIntentSenderForResult(request.intentSender, 202, null, 0, 0, 0)
            } catch (_: Exception) { toast(t("failed_n")) }
            return
        }
        runTransfer(ids, folder, move)
    }

    private fun runTransfer(ids: List<Long>, folder: String, move: Boolean) {
        val audio = isAudio
        runJob(ids.size) { FileOps.transfer(applicationContext, audio, ids, folder, move) }
    }

    private fun runJob(total: Int, job: () -> Int) {
        val wait = AlertDialog.Builder(this).setMessage(t("wait")).setCancelable(false).show()
        Thread {
            val ok = job()
            ui.post {
                if (isFinishing || isDestroyed) return@post
                wait.dismiss()
                toast("$ok ${t("done_n")}" + if (ok < total) ", ${total - ok} ${t("failed_n")}" else "")
                endSelect(); reload()
            }
        }.start()
    }

    private fun handleBack() {
        if (selecting) { endSelect(); return }
        if (pickFor != null) {
            if (current != null || showingAllVideos) { saveScroll(); showFolders() } else finishPick(false)
            return
        }
        if (plMode) { if (plOpen != null) { saveScroll(); showPlaylistList(); return } }
        else if (current != null || showingAllVideos) { saveScroll(); showFolders(); return }
        if (exitOnRoot) moveTaskToBack(true) else { setResult(RESULT_CANCELED); finish() }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { handleBack() }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        uninstallBack(this, backCb); backCb = null
        svcFuture?.let { MediaController.releaseFuture(it) }; svcFuture = null
        pool.shutdownNow()
        loader.shutdownNow()
        super.onDestroy()
    }
}
