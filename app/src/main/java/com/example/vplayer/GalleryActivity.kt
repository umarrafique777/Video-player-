package com.example.vplayer

import android.Manifest
import android.animation.LayoutTransition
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
import android.view.animation.DecelerateInterpolator
import android.widget.AbsListView
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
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

// Ek qatar (row): folder, video/audio, playlist, ya playlist ke andar ki file
private class Row(
    val title: String,
    val sub: String,
    val thumb: Uri?,
    val aud: Boolean,
    val item: Item? = null,       // gallery ki file
    val bucket: String? = null,   // folder
    val pl: String? = null,       // playlist ka naam (playlist ya uski file)
    val idx: Int = -1             // playlist ke andar file ka number (-1 = khud playlist)
)

class GalleryActivity : Activity() {

    private val all = ArrayList<Item>()
    private val rows = ArrayList<Row>()
    private var current: String? = null
    private var isAudio = false
    private var plMode = false              // true = playlists wali screen
    private var plOpen: String? = null      // kaun si playlist khuli hai
    private var pickFor: String? = null     // not null = is playlist mein files add ki ja rahi hain
    private val picked = LinkedHashMap<String, PEntry>()
    private var grid = false
    private var exitOnRoot = false
    private var svcFuture: ListenableFuture<MediaController>? = null
    private var standalone = false           // true = popup ke dauran alag task mein khuli gallery
    private var loaded = false
    private lateinit var header: TextView
    private lateinit var largeTitle: TextView
    private lateinit var backBtn: TextView
    private var scrolled = false
    private var busy = false                // khulne ki animation chal rahi hai
    private var langAtStart = "en"
    private lateinit var actions: LinearLayout
    private lateinit var denyBox: LinearLayout
    private lateinit var listV: View
    private lateinit var bar: LinearLayout
    private lateinit var pickBar: LinearLayout
    private val pool = Executors.newFixedThreadPool(3)
    private val ui = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("vp", MODE_PRIVATE) }

    private fun t(k: String) = tr(this, k)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()

    private fun baseUri(): Uri =
        if (isAudio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Video.Media.EXTERNAL_CONTENT_URI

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
            return v
        }
    }

    private fun makeCell(): LinearLayout {
        val cell = LinearLayout(this)
        if (grid) {
            cell.orientation = LinearLayout.VERTICAL
            cell.setPadding(dp(6), dp(6), dp(6), dp(6))
        } else {
            cell.orientation = LinearLayout.HORIZONTAL
            cell.gravity = Gravity.CENTER_VERTICAL
            cell.setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val iv = ImageView(this)
        if (grid) cell.addView(iv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(100)))
        else cell.addView(iv, LinearLayout.LayoutParams(dp(120), dp(80)))

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = if (grid) 12f else 16f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        })
        col.addView(TextView(this).apply {
            setTextColor(Color.LTGRAY)
            textSize = if (grid) 11f else 13f
        })
        if (grid) {
            cell.addView(col, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        } else {
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            lp.leftMargin = dp(12)
            cell.addView(col, lp)
        }
        return cell
    }

    @Suppress("DEPRECATION")
    private fun loadThumb(iv: ImageView, r: Row) {
        val uri = r.thumb
        val key = uri?.toString() ?: ""
        val aud = r.aud
        iv.tag = key
        iv.scaleType = ImageView.ScaleType.CENTER
        iv.setBackgroundColor(0xFF222222.toInt())
        if (aud) iv.setImageResource(android.R.drawable.ic_media_play) else iv.setImageBitmap(null)
        if (uri == null) return
        try {
            pool.execute {
                try {
                    val bmp: Bitmap? = if (Build.VERSION.SDK_INT >= 29) {
                        contentResolver.loadThumbnail(uri, Size(240, 160), null)
                    } else if (!aud) {
                        MediaStore.Video.Thumbnails.getThumbnail(
                            contentResolver, ContentUris.parseId(uri), MediaStore.Video.Thumbnails.MINI_KIND, null
                        )
                    } else null
                    if (bmp != null) {
                        ui.post {
                            if (iv.tag == key) {
                                iv.scaleType = ImageView.ScaleType.CENTER_CROP
                                iv.setImageBitmap(bmp)
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
            // Activity band ho chuki ho to pool kaam nahi karta, koi masla nahi
        }
    }

    private fun permName(): String =
        if (Build.VERSION.SDK_INT >= 33) {
            if (isAudio) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_MEDIA_VIDEO
        } else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun hasPerm() = checkSelfPermission(permName()) == PackageManager.PERMISSION_GRANTED

    // Screen ka upar wala title
    private fun titleNow(): String {
        val po = plOpen
        val c = current
        val base = when {
            plMode && po != null -> po
            plMode -> t("playlists_title")
            c != null -> c
            isAudio -> t("audio_title")
            else -> t("video_gallery")
        }
        return if (pickFor != null) "➕ $base" else base
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Naye default (brightness Auto, gallery List) ek dafa lagao
        migrateDefaults(this)
        langAtStart = prefs.getString("lang", "en") ?: "en"
        if (!intent.getBooleanExtra("standalone", false)) overridePendingTransition(0, 0)
        // Screen ghumane (rotate) par wahi screen wapis aaye, is liye "gkind" yaad rakhte hain
        val kind = if (savedInstanceState != null) (prefs.getString("gkind", "v") ?: "v")
        else (intent.getStringExtra("kind") ?: "v")
        isAudio = kind == "a"
        plMode = kind == "p"
        prefs.edit().putString("gkind", kind).apply()
        exitOnRoot = intent.getBooleanExtra("exitOnRoot", false)
        standalone = intent.getBooleanExtra("standalone", false)
        grid = prefs.getBoolean("grid", true)   // default: Grid

        applyRotation(this)
        applyBrightness(this)
        installBack(this) { handleBack() }

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.BLACK)

        // Sab se oopar: chhoti patti (peeche ‹, naam, chhote icons) aur uske neeche bada naam
        // (bada naam sirf folder/playlist ki fehrist par, aur oopar scroll karne par chhota ho jata hai)
        val topBox = LinearLayout(this)
        topBox.orientation = LinearLayout.VERTICAL
        topBox.layoutTransition = LayoutTransition()
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.setPadding(dp(6), dp(6), dp(6), 0)
        backBtn = iconBtn("‹", 32f) { handleBack() }
        backBtn.visibility = View.GONE
        top.addView(backBtn)
        header = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 20f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(8), 0, dp(8), 0)
        }
        top.addView(header, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        // Player par wapis jao (jo chal raha hai wo background mein chalta rehta hai)
        if (exitOnRoot || standalone) {
            top.addView(iconBtn("🎬", 22f) {
                if (standalone) {
                    startActivity(
                        Intent(this, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    )
                } else {
                    setResult(RESULT_CANCELED)
                }
                finish()
            })
        }
        top.addView(iconBtn("⚙", 24f) {
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        topBox.addView(top, LinearLayout.LayoutParams(-1, -2))
        largeTitle = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 32f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(20), dp(2), dp(20), dp(10))
        }
        topBox.addView(largeTitle, LinearLayout.LayoutParams(-1, -2))
        root.addView(topBox, LinearLayout.LayoutParams(-1, -2))
        refreshHeader()

        // Playlist ke andar ki buttons (New / Play all / Add / Rename / Delete)
        actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        actions.setPadding(dp(10), 0, dp(10), dp(8))
        actions.visibility = View.GONE
        root.addView(actions, LinearLayout.LayoutParams(-1, -2))

        denyBox = LinearLayout(this)
        denyBox.orientation = LinearLayout.VERTICAL
        denyBox.gravity = Gravity.CENTER
        denyBox.setPadding(dp(24), dp(24), dp(24), dp(24))
        denyBox.visibility = View.GONE
        denyBox.addView(TextView(this).apply {
            text = t("perm_needed")
            setTextColor(Color.WHITE)
            textSize = 16f
            gravity = Gravity.CENTER
        })
        denyBox.addView(Button(this).apply {
            text = t("open_settings")
            setOnClickListener { openAppSettings() }
        })
        root.addView(denyBox, LinearLayout.LayoutParams(-1, -2))

        if (grid) {
            val g = GridView(this)
            g.numColumns = 3
            g.horizontalSpacing = dp(4)
            g.verticalSpacing = dp(4)
            g.adapter = rowAdapter
            g.setOnItemClickListener { _, v, pos, _ -> rows.getOrNull(pos)?.let { onRow(it, v) } }
            g.setOnItemLongClickListener { _, _, pos, _ ->
                rows.getOrNull(pos)?.let { onRowLong(it) }
                true
            }
            listV = g
        } else {
            val l = ListView(this)
            l.adapter = rowAdapter
            l.setOnItemClickListener { _, v, pos, _ -> rows.getOrNull(pos)?.let { onRow(it, v) } }
            l.setOnItemLongClickListener { _, _, pos, _ ->
                rows.getOrNull(pos)?.let { onRowLong(it) }
                true
            }
            listV = l
        }
        root.addView(listV, LinearLayout.LayoutParams(-1, 0, 1f))
        (listV as? AbsListView)?.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) {}
            override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) {
                val sc = first > 0 || (view.getChildAt(0)?.top ?: 0) < -dp(8)
                if (sc != scrolled) {
                    scrolled = sc
                    applyCollapse()
                }
            }
        })

        // Neeche wali 4 buttons ki patti (sirf yahin, home screen par)
        bar = buildBar(
            this,
            onVideo = { switchKind(false) },
            onAudio = { switchKind(true) },
            onPlaylist = { showPlaylists() },
            onFile = { pickFile() }
        )
        bar.setPadding(dp(8), dp(8), dp(8), dp(14))
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))

        // Playlist mein files add karte waqt is patti se kaam hota hai
        pickBar = LinearLayout(this)
        pickBar.orientation = LinearLayout.HORIZONTAL
        pickBar.gravity = Gravity.CENTER
        pickBar.setPadding(dp(8), dp(8), dp(8), dp(14))
        pickBar.visibility = View.GONE
        root.addView(pickBar, LinearLayout.LayoutParams(-1, -2))

        setContentView(root)

        if (plMode) openPlaylistsStart()
        else if (hasPerm()) load() else requestPermissions(arrayOf(permName()), 7)
    }

    override fun onResume() {
        super.onResume()
        applyRotation(this)
        applyBrightness(this)
        // Settings mein gallery ka andaz ya zubaan badli ho to screen naye sire se banao
        if (prefs.getBoolean("grid", true) != grid || (prefs.getString("lang", "en") ?: "en") != langAtStart) {
            recreate()
            return
        }
        if (!loaded && !plMode && hasPerm()) load()
    }

    // ===================== Header (bada naam / chhoti patti) aur icons =====================

    private fun iconBtn(label: String, size: Float, action: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = size
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(8), dp(12), dp(8))
        setOnClickListener { action() }
    }

    // Folder/playlist ki fehrist (root) par: bada naam. Kisi folder ke andar: chhota naam aur peeche ka nishan.
    private fun isRootLevel(): Boolean = if (plMode) plOpen == null else current == null

    private fun refreshHeader() {
        val title = titleNow()
        header.text = title
        largeTitle.text = title
        backBtn.visibility = if (isRootLevel()) View.GONE else View.VISIBLE
        if (isRootLevel() && !scrolled) {
            // fehrist ke shuru mein
        } else if (!isRootLevel()) {
            scrolled = false
        }
        applyCollapse()
    }

    private fun applyCollapse() {
        val large = isRootLevel() && !scrolled
        largeTitle.visibility = if (large) View.VISIBLE else View.GONE
        header.animate().alpha(if (large) 0f else 1f).setDuration(160).start()
    }

    // ===================== Video kholne / wapis aane ki animation =====================

    private fun makeOverlay(img: ImageView): ImageView {
        val ov = ImageView(this)
        ov.scaleType = ImageView.ScaleType.CENTER_CROP
        ov.setBackgroundColor(0xFF222222.toInt())
        ov.setImageDrawable(img.drawable)
        return ov
    }

    // Thumbnail apni jagah se phail kar poori screen bhar leta hai, phir player khulta hai
    private fun expandFrom(cell: View, then: () -> Unit) {
        val img = (cell as? LinearLayout)?.getChildAt(0) as? ImageView
        val decor = window.decorView as? ViewGroup
        if (img == null || decor == null || img.width == 0 || img.height == 0) {
            then()
            return
        }
        val loc = IntArray(2)
        img.getLocationInWindow(loc)
        val w = img.width
        val h = img.height
        val ov = makeOverlay(img)
        decor.addView(ov, FrameLayout.LayoutParams(w, h))
        ov.translationX = loc[0].toFloat()
        ov.translationY = loc[1].toFloat()
        val sw = decor.width.toFloat()
        val sh = decor.height.toFloat()
        val sc = maxOf(sw / w, sh / h)
        busy = true
        ov.animate()
            .scaleX(sc).scaleY(sc)
            .translationX(sw / 2f - w / 2f).translationY(sh / 2f - h / 2f)
            .setDuration(260)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction { then() }
            .start()
    }

    // Player se wapis aane par: poori screen wali tasveer sikud kar usi thumbnail mein samaa jati hai
    private fun playReturnAnim() {
        val decor = window.decorView as? ViewGroup ?: return
        val id = prefs.getLong("lastItemId", -1L)
        val lv = listV as? AbsListView
        val pos = rows.indexOfFirst { it.item?.id == id }
        val cell = if (lv != null && pos >= lv.firstVisiblePosition && pos <= lv.lastVisiblePosition)
            lv.getChildAt(pos - lv.firstVisiblePosition) else null
        val img = (cell as? LinearLayout)?.getChildAt(0) as? ImageView
        if (img == null || img.width == 0 || img.height == 0) {
            // Thumbnail nazar nahi aa raha: halka sa zoom + fade
            decor.alpha = 0f
            decor.scaleX = 1.06f
            decor.scaleY = 1.06f
            decor.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).start()
            return
        }
        val loc = IntArray(2)
        img.getLocationInWindow(loc)
        val w = img.width
        val h = img.height
        val ov = makeOverlay(img)
        decor.addView(ov, FrameLayout.LayoutParams(w, h))
        val sw = decor.width.toFloat()
        val sh = decor.height.toFloat()
        val sc = maxOf(sw / w, sh / h)
        ov.scaleX = sc
        ov.scaleY = sc
        ov.translationX = sw / 2f - w / 2f
        ov.translationY = sh / 2f - h / 2f
        ov.animate()
            .scaleX(1f).scaleY(1f)
            .translationX(loc[0].toFloat()).translationY(loc[1].toFloat())
            .alpha(0f)
            .setDuration(280)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction { decor.removeView(ov) }
            .start()
    }

    // Animation ke saath (agar mumkin ho) kaam karo
    private fun launchWith(cell: View?, action: () -> Unit) {
        if (busy) return
        if (standalone || cell == null) action() else expandFrom(cell, action)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (plMode) return
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) load()
        else showDenied()
    }

    private fun showDenied() {
        denyBox.visibility = View.VISIBLE
        listV.visibility = View.GONE
    }

    private fun openAppSettings() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        )
    }

    // Video aur Audio gallery ke darmiyan badalna (playlist se wapis bhi yahi aata hai)
    private fun switchKind(audio: Boolean) {
        saveScroll()
        plMode = false
        plOpen = null
        prefs.edit().putString("gkind", if (audio) "a" else "v").apply()
        if (isAudio == audio && loaded) {
            showFolders()
            return
        }
        isAudio = audio
        loaded = false
        current = null
        all.clear()
        rows.clear()
        rowAdapter.notifyDataSetChanged()
        refreshHeader()
        buildActions()
        if (hasPerm()) load() else requestPermissions(arrayOf(permName()), 7)
    }

    // Chuni hui file player ko do. Normal gallery result wapis karti hai.
    // Alag (popup wali) gallery: popup chal raha ho to gallery band nahi hoti, nayi video popup mein chalti hai.
    // Popup na ho to player screen normal tareeqe se khulti hai.
    private fun deliver() {
        if (standalone) {
            if (PipState.active) {
                // Popup chal raha hai: nayi video popup mein chale, gallery khuli rahe
                playViaService()
            } else {
                // Popup nahi hai (minimize ho chuka): aam tareeqe se player screen khule
                startActivity(
                    Intent(this, MainActivity::class.java)
                        .putExtra("fromHolder", true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
                finish()
            }
            return
        }
        setResult(RESULT_OK, Intent())
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun playViaService() {
        val u = PlaylistHolder.uris
        if (u.isEmpty()) return
        val items = u.mapIndexed { i, s -> makeItem(s, PlaylistHolder.names.getOrNull(i)) }
        val idx = PlaylistHolder.index.coerceIn(0, items.size - 1)
        val start = getVideoPos(this, u[idx])
        val title = PlaylistHolder.names.getOrNull(idx) ?: ""
        PlaylistHolder.uris = emptyList()
        PlaylistHolder.names = emptyList()
        val f = svcFuture ?: MediaController.Builder(
            this, SessionToken(this, ComponentName(this, PlaybackService::class.java))
        ).buildAsync().also { svcFuture = it }
        f.addListener({
            try {
                val c = f.get()
                c.setMediaItems(items, idx, start)
                c.prepare()
                c.play()
                toast("▶ $title")
            } catch (_: Exception) {
            }
        }, { r -> ui.post(r) })
    }

    private fun pickFile() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("video/*", "audio/*"))
        }
        startActivityForResult(i, 100)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 100 && resultCode == RESULT_OK && data?.data != null) {
            val u = data.data!!
            try {
                contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
            PlaylistHolder.uris = listOf(u.toString())
            PlaylistHolder.names = emptyList()
            PlaylistHolder.index = 0
            prefs.edit().putBoolean("resumePl", false).apply()
            deliver()
        }
    }

    private fun load() {
        loaded = true
        denyBox.visibility = View.GONE
        listV.visibility = View.VISIBLE
        all.clear()
        val bucketCol = if (Build.VERSION.SDK_INT >= 29) MediaStore.MediaColumns.BUCKET_DISPLAY_NAME
        else MediaStore.MediaColumns.DATA
        val durCol = if (isAudio) MediaStore.Audio.Media.DURATION else MediaStore.Video.Media.DURATION
        val proj = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            bucketCol,
            durCol
        )
        val sort = if (isAudio) MediaStore.MediaColumns.DISPLAY_NAME + " ASC"
        else MediaStore.MediaColumns.DATE_ADDED + " DESC"
        try {
            contentResolver.query(baseUri(), proj, null, null, sort)?.use { c ->
                while (c.moveToNext()) {
                    var b = c.getString(2) ?: "Other"
                    if (Build.VERSION.SDK_INT < 29) b = b.substringBeforeLast('/').substringAfterLast('/')
                    all.add(Item(c.getLong(0), c.getString(1) ?: "file", b, c.getLong(3)))
                }
            }
        } catch (_: Exception) {
            // Permission ya database ka masla ho to crash ke bajaye khali list dikhao
        }
        if (all.isEmpty()) Toast.makeText(this, t("nothing"), Toast.LENGTH_LONG).show()
        showFolders()

        // Pichla folder yaad rakhna (files add karte waqt nahi)
        if (pickFor == null) {
            val lf = prefs.getString("lastFolder", null)
            val lk = prefs.getString("lastKind", "v")
            if (lf != null && lk == (if (isAudio) "a" else "v") && all.any { it.bucket == lf }) {
                showItems(lf)
                if (exitOnRoot && !standalone) listV.postDelayed({ playReturnAnim() }, 140)
            }
        }
    }

    // ===== Scroll ki jagah yaad rakhna =====
    // Har folder ki (aur folder list ki) scroll jagah alag save hoti hai.
    private fun scrollKey(): String {
        if (plMode) return "p|" + (plOpen ?: "\u0000root")
        return (if (isAudio) "a|" else "v|") + (current ?: "\u0000root")
    }

    private fun saveScroll() {
        if (rows.isEmpty()) return
        if (!plMode && !loaded) return
        val lv = listV as? AbsListView ?: return
        val first = lv.firstVisiblePosition
        val top = lv.getChildAt(0)?.top ?: 0
        getSharedPreferences("vp_scroll", MODE_PRIVATE).edit()
            .putString(scrollKey(), "$first,$top").apply()
    }

    private fun restoreScroll() {
        val s = getSharedPreferences("vp_scroll", MODE_PRIVATE).getString(scrollKey(), null) ?: return
        val p = s.split(",")
        val idx = (p[0].toIntOrNull() ?: return).coerceIn(0, (rows.size - 1).coerceAtLeast(0))
        val top = p.getOrNull(1)?.toIntOrNull() ?: 0
        listV.post {
            when (val v = listV) {
                is ListView -> v.setSelectionFromTop(idx, top)
                is GridView -> v.setSelection(idx)
            }
        }
    }

    override fun onPause() {
        saveScroll()
        super.onPause()
    }

    private fun fmt(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) String.format("%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
        else String.format("%d:%02d", s / 60, s % 60)
    }

    // ===================== Gallery (video / audio) =====================

    private fun showFolders() {
        current = null
        rows.clear()
        val groups = all.groupBy { it.bucket }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
        for ((b, l) in groups) {
            var sub = "${l.size} " + t(if (isAudio) "audio_unit" else "video_unit")
            if (pickFor != null) {
                val pc = l.count { picked.containsKey(uriOf(it)) }
                if (pc > 0) sub += "   ✅ $pc"
            }
            rows.add(Row("📁 $b", sub, ContentUris.withAppendedId(baseUri(), l[0].id), isAudio, bucket = b))
        }
        refreshHeader()
        buildActions()
        if (pickFor != null) updatePickBar()
        rowAdapter.notifyDataSetChanged()
        restoreScroll()
    }

    private fun showItems(bucket: String) {
        current = bucket
        rows.clear()
        for (v in all.filter { it.bucket == bucket }) {
            val u = ContentUris.withAppendedId(baseUri(), v.id)
            val mark = if (pickFor == null) "" else if (picked.containsKey(u.toString())) "✅  " else "⬜  "
            rows.add(Row(mark + v.name, fmt(v.dur), u, isAudio, item = v))
        }
        refreshHeader()
        buildActions()
        if (pickFor != null) updatePickBar()
        rowAdapter.notifyDataSetChanged()
        restoreScroll()
    }

    // ===================== Playlists =====================

    // Neeche wali Playlist button dabane par
    private fun showPlaylists() {
        saveScroll()
        plMode = true
        prefs.edit().putString("gkind", "p").apply()
        showPlaylistList()
    }

    // App shuru hone par ya player se wapis aane par: jo playlist khuli thi wahi khule
    private fun openPlaylistsStart() {
        val po = prefs.getString("plOpen", null)
        if (po != null && Playlists.names(this).contains(po)) showPlaylistItems(po) else showPlaylistList()
    }

    private fun showPlaylistList() {
        plOpen = null
        prefs.edit().remove("plOpen").apply()
        denyBox.visibility = View.GONE
        listV.visibility = View.VISIBLE
        rows.clear()
        for (n in Playlists.names(this)) {
            val l = Playlists.get(this, n)
            val first = l.firstOrNull()
            rows.add(
                Row(
                    "📋 $n", "${l.size} " + t("items_unit"),
                    first?.let { Uri.parse(it.uri) }, first?.aud ?: false, pl = n
                )
            )
        }
        refreshHeader()
        buildActions()
        rowAdapter.notifyDataSetChanged()
        restoreScroll()
        if (rows.isEmpty()) toast(t("no_pl"))
    }

    private fun showPlaylistItems(name: String) {
        plOpen = name
        prefs.edit().putString("plOpen", name).apply()
        denyBox.visibility = View.GONE
        listV.visibility = View.VISIBLE
        rows.clear()
        val l = Playlists.get(this, name)
        for ((i, e) in l.withIndex()) {
            rows.add(
                Row(
                    e.name.ifEmpty { "file" }, (if (e.aud) "🎵  " else "🎬  ") + "${i + 1}",
                    Uri.parse(e.uri), e.aud, pl = name, idx = i
                )
            )
        }
        refreshHeader()
        buildActions()
        rowAdapter.notifyDataSetChanged()
        restoreScroll()
        if (rows.isEmpty()) toast(t("empty_pl"))
    }

    // Header ke neeche wali buttons (sirf playlist screen par)
    private fun buildActions() {
        actions.removeAllViews()
        if (!plMode || pickFor != null) {
            actions.visibility = View.GONE
            return
        }
        actions.visibility = View.VISIBLE
        val po = plOpen
        if (po == null) {
            actions.addView(mkBtn(this, "➕ " + t("new_pl")) { askNewPlaylist() })
        } else {
            actions.addView(mkBtn(this, "▶ " + t("play_all"), true) { playPlaylist(po, 0) })
            actions.addView(mkBtn(this, "➕ " + t("add"), true) { startPick(po) })
            actions.addView(mkBtn(this, "✏ " + t("rename"), true) { askRename(po) })
            actions.addView(mkBtn(this, "🗑 " + t("delete"), true) { askDelete(po) })
        }
    }

    private fun askName(titleKey: String, initial: String, onOk: (String) -> Unit) {
        val et = EditText(this)
        et.setSingleLine(true)
        et.setText(initial)
        et.setSelection(et.text.length)
        val box = LinearLayout(this)
        box.setPadding(dp(20), dp(8), dp(20), 0)
        box.addView(et, LinearLayout.LayoutParams(-1, -2))
        AlertDialog.Builder(this)
            .setTitle(t(titleKey))
            .setView(box)
            .setPositiveButton(t("ok")) { _, _ -> onOk(et.text.toString().trim()) }
            .setNegativeButton(t("cancel"), null)
            .show()
    }

    private fun askNewPlaylist() {
        askName("new_pl", "") { n ->
            if (n.isEmpty()) return@askName
            if (!Playlists.create(this, n)) {
                toast(t("exists"))
                return@askName
            }
            showPlaylistItems(n)   // nayi playlist foran khul jaye, phir "Add" dabayein
        }
    }

    private fun askRename(old: String) {
        askName("rename", old) { n ->
            if (n.isEmpty() || n == old) return@askName
            if (!Playlists.rename(this, old, n)) {
                toast(t("exists"))
                return@askName
            }
            if (prefs.getString("lastPl", null) == old) prefs.edit().putString("lastPl", n).apply()
            if (plOpen != null) showPlaylistItems(n) else showPlaylistList()
        }
    }

    private fun askDelete(name: String) {
        AlertDialog.Builder(this)
            .setMessage(t("sure") + " \"$name\"?")
            .setPositiveButton(t("delete")) { _, _ ->
                Playlists.delete(this, name)
                showPlaylistList()
            }
            .setNegativeButton(t("cancel"), null)
            .show()
    }

    private fun playPlaylist(name: String, start: Int) {
        val l = Playlists.get(this, name)
        if (l.isEmpty()) {
            toast(t("empty_pl"))
            return
        }
        PlaylistHolder.uris = l.map { it.uri }
        PlaylistHolder.names = l.map { it.name }
        PlaylistHolder.index = start.coerceIn(0, l.size - 1)
        // "resumePl": agli dafa app khulne par ye playlist wahin se khud chalegi
        prefs.edit()
            .putString("lastKind", "p")
            .putString("lastPl", name)
            .putBoolean("resumePl", true)
            .putLong("lastItemId", -1L)
            .apply()
        deliver()
    }

    // ===================== Playlist mein files add karna =====================

    private fun startPick(name: String) {
        pickFor = name
        picked.clear()
        bar.visibility = View.GONE
        pickBar.visibility = View.VISIBLE
        switchKind(false)      // poori gallery (pehle video) dikhao
        updatePickBar()
    }

    private fun updatePickBar() {
        pickBar.removeAllViews()
        pickBar.addView(mkBtn(this, "🖼 " + t("gallery"), true) { switchKind(false) })
        pickBar.addView(mkBtn(this, "🎵 " + t("audio"), true) { switchKind(true) })
        if (current != null) pickBar.addView(mkBtn(this, "☑ " + t("all"), true) { pickAll() })
        pickBar.addView(mkBtn(this, "✔ " + t("done") + " (${picked.size})", true) { finishPick(true) })
        pickBar.addView(mkBtn(this, "✖", true) { finishPick(false) })
    }

    private fun togglePick(item: Item) {
        val u = uriOf(item)
        if (picked.containsKey(u)) picked.remove(u)
        else picked[u] = PEntry(u, item.name.substringBeforeLast('.'), isAudio)
        saveScroll()
        val c = current
        if (c != null) showItems(c)
    }

    // Is folder ki saari files select / unselect
    private fun pickAll() {
        val c = current ?: return
        val list = all.filter { it.bucket == c }
        val allPicked = list.all { picked.containsKey(uriOf(it)) }
        for (it in list) {
            val u = uriOf(it)
            if (allPicked) picked.remove(u)
            else if (!picked.containsKey(u)) picked[u] = PEntry(u, it.name.substringBeforeLast('.'), isAudio)
        }
        saveScroll()
        showItems(c)
    }

    private fun finishPick(save: Boolean) {
        val name = pickFor ?: return
        saveScroll()
        if (save && picked.isNotEmpty()) {
            val n = Playlists.add(this, name, picked.values)
            toast("$n " + t("added"))
        }
        pickFor = null
        picked.clear()
        pickBar.visibility = View.GONE
        bar.visibility = View.VISIBLE
        plMode = true
        prefs.edit().putString("gkind", "p").apply()
        showPlaylistItems(name)
    }

    // ===================== Row dabana =====================

    private fun onRow(r: Row, cell: View? = null) {
        saveScroll()
        val b = r.bucket
        if (b != null) {
            showItems(b)
            return
        }
        val p = r.pl
        if (p != null) {
            if (r.idx < 0) showPlaylistItems(p) else launchWith(cell) { playPlaylist(p, r.idx) }
            return
        }
        val item = r.item ?: return
        if (pickFor != null) {
            togglePick(item)
            return
        }
        val cur = current
        val list = all.filter { it.bucket == cur }
        PlaylistHolder.uris = list.map { ContentUris.withAppendedId(baseUri(), it.id).toString() }
        PlaylistHolder.names = list.map { it.name.substringBeforeLast('.') }
        PlaylistHolder.index = list.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
        prefs.edit()
            .putString("lastFolder", cur)
            .putString("lastKind", if (isAudio) "a" else "v")
            .putBoolean("resumePl", false)
            .putLong("lastItemId", item.id)
            .apply()
        launchWith(cell) { deliver() }
    }

    // Der tak dabane par: playlist ya uski file par options
    private fun onRowLong(r: Row) {
        if (!plMode || pickFor != null) return
        val p = r.pl ?: return
        if (r.idx < 0) {
            AlertDialog.Builder(this)
                .setTitle(p)
                .setItems(arrayOf(t("play_all"), t("rename"), t("delete"))) { _, w ->
                    when (w) {
                        0 -> playPlaylist(p, 0)
                        1 -> askRename(p)
                        2 -> askDelete(p)
                    }
                }
                .show()
        } else {
            AlertDialog.Builder(this)
                .setTitle(r.title)
                .setItems(arrayOf(t("remove"))) { _, _ ->
                    Playlists.removeAt(this, p, r.idx)
                    saveScroll()
                    showPlaylistItems(p)
                }
                .show()
        }
    }

    // Back: files add ho rahi hon to pehle folder se bahar, phir playlist par wapis.
    // Playlist ke andar ho to playlists ki list par. Folder ke andar ho to folder list par.
    // Sab se upar ho to app peeche chali jaye (band nahi hoti).
    private fun handleBack() {
        if (pickFor != null) {
            if (current != null) {
                saveScroll()
                showFolders()
            } else {
                finishPick(false)
            }
            return
        }
        if (plMode) {
            if (plOpen != null) {
                saveScroll()
                showPlaylistList()
                return
            }
        } else if (current != null) {
            saveScroll()
            showFolders()
            return
        }
        if (exitOnRoot) {
            moveTaskToBack(true)
        } else {
            setResult(RESULT_CANCELED)
            finish()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        handleBack()
    }

    override fun onDestroy() {
        svcFuture?.let { MediaController.releaseFuture(it) }
        svcFuture = null
        pool.shutdownNow()
        super.onDestroy()
    }
}
