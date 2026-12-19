package com.example.vplayer

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
import java.util.concurrent.Executors

object PlaylistHolder {
    var uris: List<String> = emptyList()
    var names: List<String> = emptyList()
    var index: Int = 0
    var playlistId: String = ""
}

private class Item(
    val id: Long,
    val name: String,
    val bucket: String,
    val dur: Long,
    val uri: String,
    val audio: Boolean
)

// type: 0 = folder, 1 = video/audio, 2 = playlist, 3 = "nayi playlist" ki row
private class Row(
    val title: String,
    val sub: String,
    val item: Item?,
    val key: String?,
    val type: Int,
    val index: Int = 0
)

class GalleryActivity : Activity() {

    private val all = ArrayList<Item>()
    private val rows = ArrayList<Row>()
    private var current: String? = null      // folder ka naam, ya playlist ki id
    private var mode = 0                      // 0 = video, 1 = audio, 2 = playlist
    private val isAudio: Boolean get() = mode == 1
    private var grid = false
    private var exitOnRoot = false
    private var loaded = false
    private lateinit var header: TextView
    private lateinit var toolbar: LinearLayout
    private lateinit var tbPlay: TextView
    private lateinit var tbMode: TextView
    private lateinit var denyBox: LinearLayout
    private lateinit var listV: View
    private val tabIcons = ArrayList<IconView>()
    private val tabLabels = ArrayList<TextView>()
    private val pool = Executors.newFixedThreadPool(3)
    private val ui = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("vp", MODE_PRIVATE) }

    private val accent = 0xFF4FC3F7.toInt()
    private val grey = 0xFFAAAAAA.toInt()

    private fun t(k: String) = tr(this, k)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun baseUri(): Uri =
        if (isAudio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Video.Media.EXTERNAL_CONTENT_URI

    private fun rootTitle(): String = when (mode) {
        1 -> t("audio_title")
        2 -> t("playlist")
        else -> t("video_gallery")
    }

    // ===================== List ka dhancha =====================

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
            loadThumb(iv, r.item)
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
    private fun loadThumb(iv: ImageView, v: Item?) {
        iv.tag = v?.uri
        iv.scaleType = ImageView.ScaleType.CENTER
        iv.setBackgroundColor(0xFF222222.toInt())
        iv.setImageBitmap(null)
        if (v == null) return
        if (v.audio) iv.setImageResource(android.R.drawable.ic_media_play)
        if (v.id <= 0) return
        try {
            pool.execute {
                try {
                    val bmp: Bitmap? = if (Build.VERSION.SDK_INT >= 29) {
                        contentResolver.loadThumbnail(Uri.parse(v.uri), Size(240, 160), null)
                    } else if (!v.audio) {
                        MediaStore.Video.Thumbnails.getThumbnail(
                            contentResolver, v.id, MediaStore.Video.Thumbnails.MINI_KIND, null
                        )
                    } else null
                    if (bmp != null) {
                        ui.post {
                            if (iv.tag == v.uri) {
                                iv.scaleType = ImageView.ScaleType.CENTER_CROP
                                iv.setImageBitmap(bmp)
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
            // Activity band ho chuki ho to koi masla nahi
        }
    }

    // ===================== Chhote khoobsurat button =====================

    private fun pill(text: String, bgColor: Int, onClick: () -> Unit): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.setTextColor(Color.WHITE)
        tv.textSize = 13f
        tv.setPadding(dp(14), dp(7), dp(14), dp(7))
        val bg = GradientDrawable()
        bg.cornerRadius = dp(16).toFloat()
        bg.setColor(bgColor)
        tv.background = bg
        tv.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(-2, -2)
        lp.rightMargin = dp(8)
        tv.layoutParams = lp
        return tv
    }

    // Neeche ki patti ka ek tab: upar chhota icon, neeche chhota lafz
    private fun addTab(bar: LinearLayout, icon: Int, label: String, onClick: () -> Unit) {
        val tab = LinearLayout(this)
        tab.orientation = LinearLayout.VERTICAL
        tab.gravity = Gravity.CENTER
        tab.setPadding(0, dp(7), 0, dp(7))
        val ic = IconView(this, icon)
        tab.addView(ic, LinearLayout.LayoutParams(dp(22), dp(22)))
        val tv = TextView(this)
        tv.text = label
        tv.textSize = 10f
        tv.gravity = Gravity.CENTER
        tv.maxLines = 1
        val lp = LinearLayout.LayoutParams(-2, -2)
        lp.topMargin = dp(2)
        tab.addView(tv, lp)
        tab.setOnClickListener { onClick() }
        bar.addView(tab, LinearLayout.LayoutParams(0, -2, 1f))
        tabIcons.add(ic)
        tabLabels.add(tv)
    }

    private fun updateTabs() {
        for (i in tabIcons.indices) {
            val active = i == mode
            val c = if (active) accent else grey
            tabIcons[i].color = c
            tabLabels[i].setTextColor(c)
        }
    }

    // ===================== Screen banana =====================

    private fun permName(): String =
        if (Build.VERSION.SDK_INT >= 33) {
            if (isAudio) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_MEDIA_VIDEO
        } else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun hasPerm() = checkSelfPermission(permName()) == PackageManager.PERMISSION_GRANTED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = (savedInstanceState?.getInt("mode") ?: intent.getIntExtra("mode", 0)).coerceIn(0, 2)
        exitOnRoot = intent.getBooleanExtra("exitOnRoot", false)
        grid = prefs.getBoolean("grid", false)

        applyRotation(this)
        applyBrightness(this)
        installBack(this) { handleBack() }

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.BLACK)

        // ---- Oopar: title aur chhota Settings (⚙) ----
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.setPadding(dp(16), dp(10), dp(12), dp(6))

        header = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            text = rootTitle()
        }
        top.addView(header, LinearLayout.LayoutParams(0, -2, 1f))

        val gear = IconView(this, IconView.GEAR)
        gear.setPadding(dp(8), dp(8), dp(8), dp(8))
        val gbg = GradientDrawable()
        gbg.shape = GradientDrawable.OVAL
        gbg.setColor(0x22FFFFFF)
        gear.background = gbg
        gear.setOnClickListener {
            showSettingsDialog(this) { k ->
                when (k) {
                    "rot" -> applyRotation(this)
                    "bright" -> applyBrightness(this)
                    "end" -> updateToolbar()
                    "grid", "lang" -> recreate()
                }
            }
        }
        top.addView(gear, LinearLayout.LayoutParams(dp(36), dp(36)))
        root.addView(top, LinearLayout.LayoutParams(-1, -2))

        // ---- Playlist ke andar wali patti: Play aur "video khatam hone par" ----
        toolbar = LinearLayout(this)
        toolbar.orientation = LinearLayout.HORIZONTAL
        toolbar.gravity = Gravity.CENTER_VERTICAL
        toolbar.setPadding(dp(16), 0, dp(8), dp(8))
        toolbar.visibility = View.GONE
        tbPlay = pill("▶ " + t("play"), 0xFF2979FF.toInt()) { playPlaylist(null) }
        tbMode = pill("", 0xFF2A2A2A.toInt()) { chooseEndMode() }
        toolbar.addView(tbPlay)
        toolbar.addView(tbMode)
        root.addView(toolbar, LinearLayout.LayoutParams(-1, -2))

        // ---- Ijazat na milne par ----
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

        // ---- List ya Grid ----
        if (grid) {
            val g = GridView(this)
            g.numColumns = 3
            g.horizontalSpacing = dp(4)
            g.verticalSpacing = dp(4)
            g.adapter = rowAdapter
            g.setOnItemClickListener { _, _, pos, _ -> onRow(rows[pos]) }
            g.setOnItemLongClickListener { _, _, pos, _ -> onRowLong(rows[pos]); true }
            listV = g
        } else {
            val l = ListView(this)
            l.adapter = rowAdapter
            l.setOnItemClickListener { _, _, pos, _ -> onRow(rows[pos]) }
            l.setOnItemLongClickListener { _, _, pos, _ -> onRowLong(rows[pos]); true }
            listV = l
        }
        root.addView(listV, LinearLayout.LayoutParams(-1, 0, 1f))

        // ---- Neeche: Video | Audio | Playlist | File (poori chaurai mein barabar) ----
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setPadding(dp(8), dp(2), dp(8), dp(6))
        val bbg = GradientDrawable()
        val r = dp(18).toFloat()
        bbg.cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        bbg.setColor(0xFF161616.toInt())
        bar.background = bbg
        addTab(bar, IconView.VIDEO, t("gallery")) { switchMode(0) }
        addTab(bar, IconView.MUSIC, t("audio")) { switchMode(1) }
        addTab(bar, IconView.LIST, t("playlist")) { switchMode(2) }
        addTab(bar, IconView.FILE, t("file")) { pickFile() }
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))

        setContentView(root)
        updateTabs()

        if (mode == 2) openPlaylistMode()
        else if (hasPerm()) load()
        else requestPermissions(arrayOf(permName()), 7)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("mode", mode)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        if (!loaded && mode != 2 && hasPerm()) load()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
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

    // ===================== Video / Audio / Playlist badalna =====================

    private fun showRoot() {
        if (mode == 2) showPlaylists() else showFolders()
    }

    private fun switchMode(m: Int) {
        if (mode == m) {
            if (loaded) showRoot()
            return
        }
        saveScroll()
        mode = m
        loaded = false
        current = null
        all.clear()
        rows.clear()
        rowAdapter.notifyDataSetChanged()
        toolbar.visibility = View.GONE
        header.text = rootTitle()
        updateTabs()
        if (m == 2) openPlaylistMode()
        else if (hasPerm()) load()
        else requestPermissions(arrayOf(permName()), 7)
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
            PlaylistHolder.playlistId = ""
            setResult(RESULT_OK, Intent())
            finish()
        }
    }

    // ===================== Video / Audio load karna =====================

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
                    val id = c.getLong(0)
                    all.add(
                        Item(
                            id, c.getString(1) ?: "file", b, c.getLong(3),
                            ContentUris.withAppendedId(baseUri(), id).toString(), isAudio
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // Ijazat ya database ka masla ho to crash ke bajaye khali list
        }
        if (all.isEmpty()) Toast.makeText(this, t("nothing"), Toast.LENGTH_LONG).show()
        showFolders()

        // Pichla folder yaad rakhna
        val lf = prefs.getString("lastFolder", null)
        val lk = prefs.getString("lastKind", "v")
        if (lf != null && lk == (if (isAudio) "a" else "v") && all.any { it.bucket == lf }) {
            showItems(lf)
        }
    }

    private fun fmt(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) String.format("%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
        else String.format("%d:%02d", s / 60, s % 60)
    }

    private fun showFolders() {
        current = null
        toolbar.visibility = View.GONE
        header.text = rootTitle()
        rows.clear()
        val groups = all.groupBy { it.bucket }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
        for ((b, l) in groups) {
            rows.add(Row("📁 $b", "${l.size} " + t(if (isAudio) "audio_unit" else "video_unit"), l[0], b, 0))
        }
        rowAdapter.notifyDataSetChanged()
        restoreScroll()
    }

    private fun showItems(bucket: String) {
        current = bucket
        toolbar.visibility = View.GONE
        header.text = bucket
        rows.clear()
        for (v in all.filter { it.bucket == bucket }) {
            rows.add(Row(v.name, fmt(v.dur), v, null, 1))
        }
        rowAdapter.notifyDataSetChanged()
        restoreScroll()
    }

    // ===================== Playlists =====================

    private fun openPlaylistMode() {
        loaded = true
        denyBox.visibility = View.GONE
        listV.visibility = View.VISIBLE
        all.clear()
        showPlaylists()
        val lf = prefs.getString("lastFolder", null)
        if (prefs.getString("lastKind", "v") == "p" && lf != null &&
            Playlists.load(this).any { it.id == lf }
        ) showPlaylist(lf)
    }

    private fun showPlaylists() {
        current = null
        toolbar.visibility = View.GONE
        header.text = t("playlist")
        rows.clear()
        rows.add(Row("+ " + t("new_pl"), "", null, null, 3))
        for (p in Playlists.load(this)) {
            val first = p.items.firstOrNull()
            val fi = first?.let { Item(parseMediaId(it.uri), it.name, "", 0L, it.uri, it.audio) }
            rows.add(Row("📋 " + p.name, "${p.items.size} " + t("items"), fi, p.id, 2))
        }
        rowAdapter.notifyDataSetChanged()
        restoreScroll()
    }

    private fun showPlaylist(id: String) {
        val pl = Playlists.load(this).firstOrNull { it.id == id }
        if (pl == null) {
            showPlaylists()
            return
        }
        current = id
        header.text = pl.name
        toolbar.visibility = View.VISIBLE
        updateToolbar()
        val last = Playlists.lastIdx(this, id)
        rows.clear()
        for ((i, p) in pl.items.withIndex()) {
            val ti = Item(parseMediaId(p.uri), p.name, "", 0L, p.uri, p.audio)
            rows.add(
                Row(
                    (if (i == last) "▶ " else "") + p.name,
                    t(if (p.audio) "audio_title" else "video"),
                    ti, null, 1, i
                )
            )
        }
        if (pl.items.isEmpty()) Toast.makeText(this, t("empty_pl"), Toast.LENGTH_SHORT).show()
        rowAdapter.notifyDataSetChanged()
        restoreScroll()
    }

    private fun updateToolbar() {
        tbMode.text = t("on_end") + ": " + t("m" + prefs.getInt("end", 0))
    }

    private fun chooseEndMode() {
        AlertDialog.Builder(this)
            .setTitle(t("on_end"))
            .setSingleChoiceItems(Array(3) { t("end$it") }, prefs.getInt("end", 0)) { d, which ->
                d.dismiss()
                prefs.edit().putInt("end", which).apply()
                updateToolbar()
            }
            .show()
    }

    // start == null: pichli dafa jahan chhoda tha wahin se. Warna chuna hua item.
    private fun playPlaylist(start: Int?) {
        val id = current ?: return
        val pl = Playlists.load(this).firstOrNull { it.id == id } ?: return
        if (pl.items.isEmpty()) {
            Toast.makeText(this, t("empty_pl"), Toast.LENGTH_SHORT).show()
            return
        }
        val idx = (start ?: Playlists.lastIdx(this, id)).coerceIn(0, pl.items.size - 1)
        PlaylistHolder.uris = pl.items.map { it.uri }
        PlaylistHolder.names = pl.items.map { it.name }
        PlaylistHolder.index = idx
        PlaylistHolder.playlistId = id
        prefs.edit().putString("lastFolder", id).putString("lastKind", "p").apply()
        setResult(RESULT_OK, Intent())
        finish()
    }

    private fun askName(initial: String, onOk: (String) -> Unit) {
        val et = EditText(this)
        et.setText(initial)
        et.setSingleLine(true)
        et.hint = t("pl_name")
        et.setPadding(dp(20), dp(14), dp(20), dp(14))
        AlertDialog.Builder(this)
            .setTitle(t("pl_name"))
            .setView(et)
            .setPositiveButton(t("ok")) { _, _ ->
                val n = et.text.toString().trim()
                if (n.isNotEmpty()) onOk(n)
            }
            .setNegativeButton(t("cancel"), null)
            .show()
    }

    private fun choosePlaylistFor(items: List<Item>) {
        val pitems = items.map { PItem(it.uri, it.name.substringBeforeLast('.'), it.audio) }
        val pls = Playlists.load(this)
        val names = ArrayList<String>()
        names.add("+ " + t("new_pl"))
        for (p in pls) names.add(p.name)
        AlertDialog.Builder(this)
            .setTitle(t("add_to_pl"))
            .setItems(names.toTypedArray()) { _, w ->
                if (w == 0) {
                    askName("") { n ->
                        val pl = Playlists.create(this, n)
                        val c = Playlists.addItems(this, pl.id, pitems)
                        Toast.makeText(this, t("added") + " ($c)", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    val c = Playlists.addItems(this, pls[w - 1].id, pitems)
                    Toast.makeText(this, t("added") + " ($c)", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(t("cancel"), null)
            .show()
    }

    private fun playlistOptions(id: String) {
        val pl = Playlists.load(this).firstOrNull { it.id == id } ?: return
        AlertDialog.Builder(this)
            .setTitle(pl.name)
            .setItems(arrayOf(t("rename"), t("delete"))) { _, w ->
                if (w == 0) {
                    askName(pl.name) { n ->
                        Playlists.rename(this, id, n)
                        showPlaylists()
                    }
                } else {
                    Playlists.delete(this, id)
                    showPlaylists()
                }
            }
            .setNegativeButton(t("cancel"), null)
            .show()
    }

    private fun itemOptions(idx: Int) {
        val id = current ?: return
        AlertDialog.Builder(this)
            .setItems(arrayOf(t("remove"))) { _, _ ->
                Playlists.removeAt(this, id, idx)
                showPlaylist(id)
            }
            .setNegativeButton(t("cancel"), null)
            .show()
    }

    // ===================== Click / lamba click =====================

    private fun onRow(r: Row) {
        saveScroll()
        when (r.type) {
            0 -> showItems(r.key ?: return)
            2 -> showPlaylist(r.key ?: return)
            3 -> askName("") { n ->
                Playlists.create(this, n)
                showPlaylists()
            }
            1 -> if (mode == 2) playPlaylist(r.index) else playFolderItem(r)
        }
    }

    private fun playFolderItem(r: Row) {
        val cur = current
        val list = all.filter { it.bucket == cur }
        PlaylistHolder.uris = list.map { it.uri }
        PlaylistHolder.names = list.map { it.name.substringBeforeLast('.') }
        PlaylistHolder.index = list.indexOfFirst { it.id == r.item?.id }.coerceAtLeast(0)
        PlaylistHolder.playlistId = ""
        prefs.edit()
            .putString("lastFolder", cur)
            .putString("lastKind", if (isAudio) "a" else "v")
            .apply()
        setResult(RESULT_OK, Intent())
        finish()
    }

    // Dabaye rakhne par: playlist mein shamil karo / naam badlo / hatao
    private fun onRowLong(r: Row) {
        when {
            r.type == 0 && mode != 2 -> choosePlaylistFor(all.filter { it.bucket == r.key })
            r.type == 1 && mode != 2 -> r.item?.let { choosePlaylistFor(listOf(it)) }
            r.type == 2 -> playlistOptions(r.key ?: return)
            r.type == 1 && mode == 2 -> itemOptions(r.index)
        }
    }

    // ===================== Scroll ki jagah yaad rakhna =====================

    private fun scrollKey(): String = "$mode|" + (current ?: "\u0000root")

    private fun saveScroll() {
        if (!loaded || rows.isEmpty()) return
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

    // ===================== Back =====================
    // Folder/playlist ke andar ho to list par. List par ho to app peeche chali jaye
    // aur phone ki home screen khule (app band nahi hoti).
    private fun handleBack() {
        if (current != null) {
            saveScroll()
            showRoot()
        } else if (exitOnRoot) {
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
        pool.shutdownNow()
        super.onDestroy()
    }
}
