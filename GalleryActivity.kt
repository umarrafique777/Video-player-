package com.example.vplayer

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

private class Vid(val id: Long, val name: String, val bucket: String, val dur: Long)
private class Row(val title: String, val sub: String, val vid: Vid, val bucket: String?)

class GalleryActivity : Activity() {

    private val all = ArrayList<Vid>()
    private val rows = ArrayList<Row>()
    private var current: String? = null
    private lateinit var header: TextView
    private val pool = Executors.newFixedThreadPool(3)
    private val ui = Handler(Looper.getMainLooper())

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private val rowAdapter = object : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(p: Int): Any = rows[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun getView(p: Int, cv: View?, parent: ViewGroup): View {
            val row = (cv as? LinearLayout) ?: makeRow()
            val r = rows[p]
            val iv = row.getChildAt(0) as ImageView
            val col = row.getChildAt(1) as LinearLayout
            (col.getChildAt(0) as TextView).text = r.title
            (col.getChildAt(1) as TextView).text = r.sub
            loadThumb(iv, r.vid)
            return row
        }
    }

    private fun makeRow(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val iv = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        row.addView(iv, LinearLayout.LayoutParams(dp(120), dp(80)))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply { setTextColor(Color.WHITE); textSize = 16f; maxLines = 2 })
        col.addView(TextView(this).apply { setTextColor(Color.LTGRAY); textSize = 13f })
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        lp.leftMargin = dp(12)
        row.addView(col, lp)
        return row
    }

    private fun loadThumb(iv: ImageView, v: Vid) {
        iv.tag = v.id
        iv.setImageBitmap(null)
        iv.setBackgroundColor(0xFF222222.toInt())
        if (Build.VERSION.SDK_INT < 29) return
        pool.execute {
            try {
                val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v.id)
                val bmp = contentResolver.loadThumbnail(uri, Size(240, 160), null)
                ui.post { if (iv.tag == v.id) iv.setImageBitmap(bmp) }
            } catch (_: Exception) {}
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        header = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 20f; text = "Gallery"
            setPadding(dp(16), dp(16), dp(16), dp(12))
        }
        root.addView(header)
        val list = ListView(this).apply {
            adapter = rowAdapter
            setOnItemClickListener { _, _, pos, _ -> onRow(rows[pos]) }
        }
        root.addView(list, LinearLayout.LayoutParams(-1, -1))
        setContentView(root)

        val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO
        else Manifest.permission.READ_EXTERNAL_STORAGE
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
        val proj = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.DURATION
        )
        contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, proj, null, null,
            MediaStore.Video.Media.DATE_ADDED + " DESC"
        )?.use { c ->
            while (c.moveToNext()) {
                all.add(Vid(c.getLong(0), c.getString(1) ?: "video", c.getString(2) ?: "Other", c.getLong(3)))
            }
        }
        if (all.isEmpty()) Toast.makeText(this, "Koi video nahi mili", Toast.LENGTH_LONG).show()
        showFolders()
    }

    private fun showFolders() {
        current = null
        header.text = "Gallery"
        rows.clear()
        for ((b, l) in all.groupBy { it.bucket }) {
            rows.add(Row("📁 $b", "${l.size} video", l[0], b))
        }
        rowAdapter.notifyDataSetChanged()
    }

    private fun showVideos(bucket: String) {
        current = bucket
        header.text = bucket
        rows.clear()
        for (v in all.filter { it.bucket == bucket }) {
            val s = v.dur / 1000
            rows.add(Row(v.name, String.format("%d:%02d", s / 60, s % 60), v, null))
        }
        rowAdapter.notifyDataSetChanged()
    }

    private fun onRow(r: Row) {
        if (r.bucket != null) { showVideos(r.bucket); return }
        val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, r.vid.id)
        setResult(RESULT_OK, Intent().setData(uri))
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
