package com.example.vplayer

import android.Manifest
import android.app.Activity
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
}

private class Item(val id: Long, val name: String, val bucket: String, val dur: Long)
private class Row(val title: String, val sub: String, val item: Item, val bucket: String?)

class GalleryActivity : Activity() {

    private val all = ArrayList<Item>()
    private val rows = ArrayList<Row>()
    private var current: String? = null
    private var isAudio = false
    private var grid = false
    private var exitOnRoot = false
    private var loaded = false
    private lateinit var header: TextView
    private lateinit var denyBox: LinearLayout
    private lateinit var listV: View
    private val pool = Executors.newFixedThreadPool(3)
    private val ui = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("vp", MODE_PRIVATE) }

    private fun t(k: String) = tr(this, k)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun baseUri(): Uri =
        if (isAudio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Video.Media.EXTERNAL_CONTENT_URI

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
    private fun loadThumb(iv: ImageView, v: Item) {
        iv.tag = v.id
        iv.scaleType = ImageView.ScaleType.CENTER
        iv.setBackgroundColor(0xFF222222.toInt())
        if (isAudio) iv.setImageResource(android.R.drawable.ic_media_play) else iv.setImageBitmap(null)
        try {
            pool.execute {
                try {
                    val bmp: Bitmap? = if (Build.VERSION.SDK_INT >= 29) {
                        val uri = ContentUris.withAppendedId(baseUri(), v.id)
                        contentResolver.loadThumbnail(uri, Size(240, 160), null)
                    } else if (!isAudio) {
                        MediaStore.Video.Thumbnails.getThumbnail(
                            contentResolver, v.id, MediaStore.Video.Thumbnails.MINI_KIND, null
                        )
                    } else null
                    if (bmp != null) {
                        ui.post {
                            if (iv.tag == v.id) {
                                iv.scaleType = ImageView.ScaleType.CENTER_CROP
                                iv.setImageBitmap(bmp)
                            }
                        }
                    }
                } catch (_: Exception) {}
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isAudio = intent.getBooleanExtra("audio", false)
        exitOnRoot = intent.getBooleanExtra("exitOnRoot", false)
        grid = prefs.getBoolean("grid", false)

        applyRotation(this)
        applyBrightness(this)
        installBack(this) { handleBack() }

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.BLACK)

        header = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 20f
            text = if (isAudio) t("audio_title") else t("video_gallery")
            setPadding(dp(16), dp(16), dp(16), dp(12))
        }
        root.addView(header)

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
            g.setOnItemClickListener { _, _, pos, _ -> onRow(rows[pos]) }
            listV = g
        } else {
            val l = ListView(this)
            l.adapter = rowAdapter
            l.setOnItemClickListener { _, _, pos, _ -> onRow(rows[pos]) }
            listV = l
        }
        root.addView(listV, LinearLayout.LayoutParams(-1, 0, 1f))

        // Neeche wali buttons ki patti
        val bar = buildBar(
            this,
            onVideo = { switchKind(false) },
            onAudio = { switchKind(true) },
            onSettings = {
                showSettingsDialog(this) { k ->
                    when (k) {
                        "rot" -> applyRotation(this)
                        "bright" -> applyBrightness(this)
                        "grid", "lang" -> recreate()
                    }
                }
            },
            onFile = { pickFile() }
        )
        bar.setPadding(dp(6), dp(8), dp(6), dp(12))
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))

        setContentView(root)

        if (hasPerm()) load() else requestPermissions(arrayOf(permName()), 7)
    }

    override fun onResume() {
        super.onResume()
        if (!loaded && hasPerm()) load()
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

    // Video aur Audio gallery ke darmiyan badalna
    private fun switchKind(audio: Boolean) {
        if (isAudio == audio) {
            if (loaded) showFolders()
            return
        }
        saveScroll()
        isAudio = audio
        loaded = false
        current = null
        all.clear()
        rows.clear()
        rowAdapter.notifyDataSetChanged()
        header.text = if (isAudio) t("audio_title") else t("video_gallery")
        if (hasPerm()) load() else requestPermissions(arrayOf(permName()), 7)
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
            } catch (_: Exception) {}
            PlaylistHolder.uris = listOf(u.toString())
            PlaylistHolder.names = emptyList()
            PlaylistHolder.index = 0
            setResult(RESULT_OK, Intent())
            finish()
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
            // Parmission ya database ka masla ho to crash ke bajaye khali list dikhao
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

    // ===== Scroll ki jagah yaad rakhna =====
    // Har folder ki (aur folder list ki) scroll jagah alag save hoti hai.
    private fun scrollKey(): String =
        (if (isAudio) "a|" else "v|") + (current ?: "\u0000root")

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

    private fun fmt(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) String.format("%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
        else String.format("%d:%02d", s / 60, s % 60)
    }

    private fun showFolders() {
        current = null
        header.text = if (isAudio) t("audio_title") else t("video_gallery")
        rows.clear()
        val groups = all.groupBy { it.bucket }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
        for ((b, l) in groups) {
            rows.add(Row("📁 $b", "${l.size} " + t(if (isAudio) "audio_unit" else "video_unit"), l[0], b))
        }
        rowAdapter.notifyDataSetChanged()
        restoreScroll()
    }

    private fun showItems(bucket: String) {
        current = bucket
        header.text = bucket
        rows.clear()
        for (v in all.filter { it.bucket == bucket }) {
            rows.add(Row(v.name, fmt(v.dur), v, null))
        }
        rowAdapter.notifyDataSetChanged()
        restoreScroll()
    }

    private fun onRow(r: Row) {
        saveScroll()
        if (r.bucket != null) { showItems(r.bucket); return }
        val cur = current
        val list = all.filter { it.bucket == cur }
        PlaylistHolder.uris = list.map { ContentUris.withAppendedId(baseUri(), it.id).toString() }
        PlaylistHolder.names = list.map { it.name.substringBeforeLast('.') }
        PlaylistHolder.index = list.indexOfFirst { it.id == r.item.id }.coerceAtLeast(0)
        prefs.edit()
            .putString("lastFolder", cur)
            .putString("lastKind", if (isAudio) "a" else "v")
            .apply()
        setResult(RESULT_OK, Intent())
        finish()
    }

    // Back: folder ke andar ho to folder list par. Folder list par ho to
    // app peeche chali jaye aur phone ki home screen khule (app band nahi hoti).
    private fun handleBack() {
        if (current != null) {
            saveScroll()
            showFolders()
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
