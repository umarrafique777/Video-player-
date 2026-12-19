package com.example.vplayer

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.TextUtils
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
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
    private lateinit var header: TextView
    private val pool = Executors.newFixedThreadPool(3)
    private val ui = Handler(Looper.getMainLooper())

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

    private fun loadThumb(iv: ImageView, v: Item) {
        iv.tag = v.id
        iv.scaleType = ImageView.ScaleType.CENTER
        iv.setBackgroundColor(0xFF222222.toInt())
        if (isAudio) iv.setImageResource(android.R.drawable.ic_media_play) else iv.setImageBitmap(null)
        if (Build.VERSION.SDK_INT < 29) return
        pool.execute {
            try {
                val uri = ContentUris.withAppendedId(baseUri(), v.id)
                val bmp = contentResolver.loadThumbnail(uri, Size(240, 160), null)
                ui.post {
                    if (iv.tag == v.id) {
                        iv.scaleType = ImageView.ScaleType.CENTER_CROP
                        iv.setImageBitmap(bmp)
                    }
                }
            } catch (_: Exception) {}
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isAudio = intent.getBooleanExtra("audio", false)
        grid = getSharedPreferences("vp", MODE_PRIVATE).getBoolean("grid", false)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.BLACK)

        header = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 20f
            text = if (isAudio) "Audio" else "Video Gallery"
            setPadding(dp(16), dp(16), dp(16), dp(12))
        }
        root.addView(header)

        if (grid) {
            val g = GridView(this)
            g.numColumns = 3
            g.horizontalSpacing = dp(4)
            g.verticalSpacing = dp(4)
            g.adapter = rowAdapter
            g.setOnItemClickListener { _, _, pos, _ -> onRow(rows[pos]) }
            root.addView(g, LinearLayout.LayoutParams(-1, -1))
        } else {
            val l = ListView(this)
            l.adapter = rowAdapter
            l.setOnItemClickListener { _, _, pos, _ -> onRow(rows[pos]) }
            root.addView(l, LinearLayout.LayoutParams(-1, -1))
        }
        setContentView(root)

        val perm = if (Build.VERSION.SDK_INT >= 33) {
            if (isAudio) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_MEDIA_VIDEO
        } else Manifest.permission.READ_EXTERNAL_STORAGE
        if (checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED) load()
        else requestPermissions(arrayOf(perm), 7)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) load()
        else {
            Toast.makeText(this, "Permission chahiye", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private fun load() {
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
        contentResolver.query(baseUri(), proj, null, null, sort)?.use { c ->
            while (c.moveToNext()) {
                var b = c.getString(2) ?: "Other"
                if (Build.VERSION.SDK_INT < 29) b = b.substringBeforeLast('/').substringAfterLast('/')
                all.add(Item(c.getLong(0), c.getString(1) ?: "file", b, c.getLong(3)))
            }
        }
        if (all.isEmpty()) Toast.makeText(this, "Kuch nahi mila", Toast.LENGTH_LONG).show()
        showFolders()
    }

    private fun fmt(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) String.format("%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
        else String.format("%d:%02d", s / 60, s % 60)
    }

    private fun showFolders() {
        current = null
        header.text = if (isAudio) "Audio" else "Video Gallery"
        rows.clear()
        val groups = all.groupBy { it.bucket }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
        for ((b, l) in groups) {
            rows.add(Row("📁 $b", "${l.size} " + (if (isAudio) "audio" else "video"), l[0], b))
        }
        rowAdapter.notifyDataSetChanged()
    }

    private fun showItems(bucket: String) {
        current = bucket
        header.text = bucket
        rows.clear()
        for (v in all.filter { it.bucket == bucket }) {
            rows.add(Row(v.name, fmt(v.dur), v, null))
        }
        rowAdapter.notifyDataSetChanged()
    }

    private fun onRow(r: Row) {
        if (r.bucket != null) { showItems(r.bucket); return }
        val cur = current
        val list = all.filter { it.bucket == cur }
        PlaylistHolder.uris = list.map { ContentUris.withAppendedId(baseUri(), it.id).toString() }
        PlaylistHolder.names = list.map { it.name.substringBeforeLast('.') }
        PlaylistHolder.index = list.indexOfFirst { it.id == r.item.id }.coerceAtLeast(0)
        setResult(RESULT_OK, Intent())
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (current != null) showFolders() else super.onBackPressed()
    }

    override fun onDestroy() {
        pool.shutdownNow()
        super.onDestroy()
    }
}
