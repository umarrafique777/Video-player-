package com.example.vplayer

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object Lang {
    private val en = mapOf(
        "gallery" to "Gallery",
        "audio" to "Audio",
        "file" to "File",
        "settings" to "Settings",
        "close" to "Close",
        "rotation" to "Rotation",
        "rot_auto" to "Auto rotate",
        "rot_portrait" to "Portrait",
        "rot_landscape" to "Landscape",
        "view" to "Gallery view",
        "list" to "List",
        "grid" to "Grid",
        "on_end" to "When video ends",
        "end0" to "Play next automatically",
        "end1" to "Pause",
        "end2" to "Repeat same video",
        "language" to "Language",
        "startup" to "On app start",
        "start0" to "Open gallery",
        "start1" to "Resume last video",
        "video_gallery" to "Video Gallery",
        "audio_title" to "Audio",
        "video_unit" to "videos",
        "audio_unit" to "audio files",
        "perm_needed" to "Permission is needed to show your files.",
        "open_settings" to "Open settings",
        "nothing" to "Nothing found",
        "brightness" to "Brightness",
        "volume" to "Volume",
        "bright_mode" to "Brightness mode",
        "bright_auto" to "Auto (system)",
        "bright_manual" to "Manual (swipe)",
        "playlist" to "Playlist",
        "new_pl" to "New playlist",
        "pl_name" to "Playlist name",
        "ok" to "OK",
        "cancel" to "Cancel",
        "add_to_pl" to "Add to playlist",
        "add_all" to "Add all to playlist",
        "added" to "Added",
        "rename" to "Rename",
        "delete" to "Delete",
        "remove" to "Remove from playlist",
        "play" to "Play",
        "empty_pl" to "This playlist is empty",
        "m0" to "Auto next",
        "m1" to "Pause",
        "m2" to "Repeat",
        "video" to "Video",
        "items" to "items"
    )

    private val ur = mapOf(
        "gallery" to "گیلری",
        "audio" to "آڈیو",
        "file" to "فائل",
        "settings" to "سیٹنگز",
        "close" to "بند کریں",
        "rotation" to "اسکرین گھمانا",
        "rot_auto" to "خودکار",
        "rot_portrait" to "عمودی",
        "rot_landscape" to "افقی",
        "view" to "گیلری کا انداز",
        "list" to "فہرست",
        "grid" to "گرڈ",
        "on_end" to "ویڈیو ختم ہونے پر",
        "end0" to "اگلی خود چلے",
        "end1" to "رک جائے",
        "end2" to "وہی ویڈیو دوبارہ چلے",
        "language" to "زبان",
        "startup" to "ایپ کھولنے پر",
        "start0" to "گیلری کھلے",
        "start1" to "آخری ویڈیو دوبارہ چلے",
        "video_gallery" to "ویڈیو گیلری",
        "audio_title" to "آڈیو",
        "video_unit" to "ویڈیوز",
        "audio_unit" to "آڈیو فائلیں",
        "perm_needed" to "آپ کی فائلیں دکھانے کے لیے اجازت درکار ہے۔",
        "open_settings" to "سیٹنگز کھولیں",
        "nothing" to "کچھ نہیں ملا",
        "brightness" to "روشنی",
        "volume" to "آواز",
        "bright_mode" to "روشنی کا انداز",
        "bright_auto" to "خودکار (سسٹم)",
        "bright_manual" to "دستی (سوائپ)",
        "playlist" to "پلے لسٹ",
        "new_pl" to "نئی پلے لسٹ",
        "pl_name" to "پلے لسٹ کا نام",
        "ok" to "ٹھیک ہے",
        "cancel" to "منسوخ",
        "add_to_pl" to "پلے لسٹ میں شامل کریں",
        "add_all" to "سب پلے لسٹ میں شامل کریں",
        "added" to "شامل ہو گیا",
        "rename" to "نام بدلیں",
        "delete" to "حذف کریں",
        "remove" to "پلے لسٹ سے ہٹائیں",
        "play" to "چلائیں",
        "empty_pl" to "یہ پلے لسٹ خالی ہے",
        "m0" to "خودکار اگلی",
        "m1" to "رک جائے",
        "m2" to "دوبارہ",
        "video" to "ویڈیو",
        "items" to "آئٹمز"
    )

    fun get(ctx: Context, key: String): String {
        val l = ctx.getSharedPreferences("vp", Context.MODE_PRIVATE).getString("lang", "en")
        val m = if (l == "ur") ur else en
        return m[key] ?: en[key] ?: key
    }
}

fun tr(ctx: Context, key: String): String = Lang.get(ctx, key)

// ===================== Dono screens ke liye shared UI =====================

// Button ka andaaz yahan se badlein
fun mkBtn(ctx: Context, label: String, action: () -> Unit): Button {
    val d = ctx.resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()
    val b = Button(ctx)
    b.text = label
    b.setAllCaps(false)
    b.textSize = 13f                       // lafz ka size
    b.setTextColor(Color.WHITE)            // lafz ka rang
    b.minWidth = 0
    b.minimumWidth = 0
    b.minHeight = 0
    b.minimumHeight = 0
    b.setPadding(dp(12), dp(8), dp(12), dp(8))
    val bg = GradientDrawable()
    bg.cornerRadius = dp(20).toFloat()     // kone kitne gol hon
    bg.setColor(0xAA202020.toInt())        // button ka rang (AA = halka sa transparent)
    bg.setStroke(dp(1), 0x55FFFFFF)        // kinara
    b.background = bg
    val lp = LinearLayout.LayoutParams(-2, -2)
    lp.setMargins(dp(4), 0, dp(4), 0)
    b.layoutParams = lp
    b.setOnClickListener { action() }
    return b
}

// Neeche wali 4 buttons ki patti (Gallery, Audio, Settings, File)
fun buildBar(
    act: Activity,
    onVideo: () -> Unit,
    onAudio: () -> Unit,
    onSettings: () -> Unit,
    onFile: () -> Unit
): LinearLayout {
    val bar = LinearLayout(act)
    bar.orientation = LinearLayout.HORIZONTAL
    bar.gravity = Gravity.CENTER
    bar.addView(mkBtn(act, "🖼 " + tr(act, "gallery"), onVideo))
    bar.addView(mkBtn(act, "🎵 " + tr(act, "audio"), onAudio))
    bar.addView(mkBtn(act, "⚙", onSettings))
    bar.addView(mkBtn(act, "📂 " + tr(act, "file"), onFile))
    return bar
}

fun applyRotation(act: Activity) {
    val rot = act.getSharedPreferences("vp", Context.MODE_PRIVATE).getInt("rot", 0)
    act.requestedOrientation = when (rot) {
        1 -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        2 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
    }
}

// Phone ki maujooda (system) brightness, 0.0 se 1.0 ke darmiyan
fun sysBrightness(ctx: Context): Float = try {
    (Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f)
        .coerceIn(0.01f, 1f)
} catch (_: Exception) {
    0.5f
}

// Auto mode: phone ki apni (adaptive/auto) brightness chalti hai.
// Manual mode: swipe se set ki hui brightness lagti hai.
fun applyBrightness(act: Activity) {
    val sp = act.getSharedPreferences("vp", Context.MODE_PRIVATE)
    val lp = act.window.attributes
    lp.screenBrightness = if (sp.getInt("bright", 0) == 1)
        sp.getFloat("bval", 0.5f).coerceIn(0.01f, 1f)
    else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    act.window.attributes = lp
}

// Settings ka dialog. Kuch badle to onChanged("rot"/"grid"/"end"/"startup"/"lang") chalta hai.
fun showSettingsDialog(act: Activity, onChanged: (String) -> Unit) {
    val prefs = act.getSharedPreferences("vp", Context.MODE_PRIVATE)
    fun t(k: String) = tr(act, k)
    fun rotName(i: Int) = t(arrayOf("rot_auto", "rot_portrait", "rot_landscape")[i])

    fun choose(titleKey: String, names: Array<String>, cur: Int, onPick: (Int) -> Unit) {
        AlertDialog.Builder(act)
            .setTitle(t(titleKey))
            .setSingleChoiceItems(names, cur) { d, which ->
                d.dismiss()
                onPick(which)
            }
            .show()
    }

    val rot = prefs.getInt("rot", 0)
    val grid = prefs.getBoolean("grid", false)
    val lang = prefs.getString("lang", "en")
    val bm = prefs.getInt("bright", 0)
    val items = arrayOf(
        t("rotation") + ": " + rotName(rot),
        t("view") + ": " + t(if (grid) "grid" else "list"),
        t("on_end") + ": " + t("end" + prefs.getInt("end", 0)),
        t("startup") + ": " + t("start" + prefs.getInt("startup", 0)),
        t("language") + ": " + (if (lang == "ur") "اردو" else "English"),
        t("bright_mode") + ": " + t(if (bm == 1) "bright_manual" else "bright_auto")
    )
    AlertDialog.Builder(act)
        .setTitle(t("settings"))
        .setItems(items) { _, which ->
            when (which) {
                0 -> choose("rotation", Array(3) { rotName(it) }, rot) {
                    prefs.edit().putInt("rot", it).apply()
                    onChanged("rot")
                }
                1 -> choose("view", arrayOf(t("list"), t("grid")), if (grid) 1 else 0) {
                    prefs.edit().putBoolean("grid", it == 1).apply()
                    onChanged("grid")
                }
                2 -> choose("on_end", Array(3) { t("end$it") }, prefs.getInt("end", 0)) {
                    prefs.edit().putInt("end", it).apply()
                    onChanged("end")
                }
                3 -> choose("startup", Array(2) { t("start$it") }, prefs.getInt("startup", 0)) {
                    prefs.edit().putInt("startup", it).apply()
                    onChanged("startup")
                }
                4 -> choose("language", arrayOf("English", "اردو"), if (lang == "ur") 1 else 0) {
                    prefs.edit().putString("lang", if (it == 1) "ur" else "en").apply()
                    onChanged("lang")
                }
                5 -> choose("bright_mode", arrayOf(t("bright_auto"), t("bright_manual")), bm) {
                    val e = prefs.edit().putInt("bright", it)
                    if (it == 1) e.putFloat("bval", sysBrightness(act))
                    e.apply()
                    onChanged("bright")
                }
            }
        }
        .setNegativeButton(t("close"), null)
        .show()
}

// Naye Android (13+) mein back dabane ka tareeqa alag hai. Ye usko sambhalta hai.
// Purane Android ke liye har Activity ka onBackPressed alag se handler chalata hai.
fun installBack(act: Activity, handler: () -> Unit) {
    if (Build.VERSION.SDK_INT >= 33) {
        act.onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            OnBackInvokedCallback { handler() }
        )
    }
}

// ===================== Naye icons (khud bane hue, koi image file nahi chahiye) =====================

class IconView(ctx: Context, t: Int) : View(ctx) {
    companion object {
        const val PLAY = 0
        const val PAUSE = 1
        const val NEXT = 2
        const val PREV = 3
        const val REW = 4
        const val FWD = 5
        const val VIDEO = 6
        const val MUSIC = 7
        const val LIST = 8
        const val FILE = 9
        const val GEAR = 10
    }

    var type: Int = t
        set(v) { field = v; invalidate() }
    var color: Int = Color.WHITE
        set(v) { field = v; invalidate() }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun fillP() {
        p.style = Paint.Style.FILL
        p.color = color
    }

    private fun strokeP(w: Float) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = w
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.color = color
    }

    // Kone halke gol wala tikon
    private fun tri(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
        val path = Path()
        path.moveTo(x1, y1); path.lineTo(x2, y2); path.lineTo(x3, y3); path.close()
        fillP(); c.drawPath(path, p)
        strokeP(1.6f); c.drawPath(path, p)
    }

    override fun onDraw(c: Canvas) {
        val w = width - paddingLeft - paddingRight
        val h = height - paddingTop - paddingBottom
        if (w <= 0 || h <= 0) return
        c.save()
        c.translate(paddingLeft.toFloat(), paddingTop.toFloat())
        c.scale(w / 24f, h / 24f)
        when (type) {
            PLAY -> tri(c, 8f, 5f, 19f, 12f, 8f, 19f)
            PAUSE -> {
                fillP()
                c.drawRoundRect(RectF(6.5f, 5f, 10.5f, 19f), 1.5f, 1.5f, p)
                c.drawRoundRect(RectF(13.5f, 5f, 17.5f, 19f), 1.5f, 1.5f, p)
            }
            NEXT -> {
                tri(c, 6f, 6f, 15f, 12f, 6f, 18f)
                fillP(); c.drawRoundRect(RectF(16.5f, 6f, 18.5f, 18f), 1f, 1f, p)
            }
            PREV -> {
                tri(c, 18f, 6f, 9f, 12f, 18f, 18f)
                fillP(); c.drawRoundRect(RectF(5.5f, 6f, 7.5f, 18f), 1f, 1f, p)
            }
            REW -> {
                tri(c, 12f, 6f, 4f, 12f, 12f, 18f)
                tri(c, 20f, 6f, 12f, 12f, 20f, 18f)
            }
            FWD -> {
                tri(c, 12f, 6f, 20f, 12f, 12f, 18f)
                tri(c, 4f, 6f, 12f, 12f, 4f, 18f)
            }
            VIDEO -> {
                strokeP(1.8f)
                c.drawRoundRect(RectF(3f, 6f, 21f, 18f), 3f, 3f, p)
                tri(c, 10f, 9.5f, 15f, 12f, 10f, 14.5f)
            }
            MUSIC -> {
                fillP(); c.drawCircle(8f, 17f, 3.2f, p)
                strokeP(2f); c.drawLine(11.2f, 17f, 11.2f, 5.5f, p)
                fillP()
                val f = Path()
                f.moveTo(11.2f, 5.5f); f.lineTo(18f, 8f); f.lineTo(18f, 11.5f); f.lineTo(11.2f, 9f); f.close()
                c.drawPath(f, p)
            }
            LIST -> {
                strokeP(2f)
                c.drawLine(4f, 7f, 13f, 7f, p)
                c.drawLine(4f, 12f, 13f, 12f, p)
                c.drawLine(4f, 17f, 10f, 17f, p)
                tri(c, 15.5f, 11f, 21f, 15f, 15.5f, 19f)
            }
            FILE -> {
                strokeP(1.8f)
                val f = Path()
                f.moveTo(3f, 7f); f.lineTo(9.5f, 7f); f.lineTo(11.5f, 9.5f)
                f.lineTo(21f, 9.5f); f.lineTo(21f, 18.5f); f.lineTo(3f, 18.5f); f.close()
                c.drawPath(f, p)
            }
            GEAR -> {
                strokeP(2f)
                for (i in 0 until 8) {
                    c.save()
                    c.rotate(45f * i, 12f, 12f)
                    c.drawLine(12f, 2.8f, 12f, 5.8f, p)
                    c.restore()
                }
                c.drawCircle(12f, 12f, 6f, p)
                c.drawCircle(12f, 12f, 2.4f, p)
            }
        }
        c.restore()
    }
}

// ===================== Playlists =====================

class PItem(val uri: String, val name: String, val audio: Boolean)
class PList(val id: String, var name: String, val items: MutableList<PItem>)

fun parseMediaId(uri: String): Long = try {
    if (uri.startsWith("content://media/")) ContentUris.parseId(Uri.parse(uri)) else 0L
} catch (_: Exception) {
    0L
}

object Playlists {
    private const val F = "vp_pl"
    private const val POS = "vp_plpos"

    fun load(ctx: Context): MutableList<PList> {
        val s = ctx.getSharedPreferences(F, Context.MODE_PRIVATE).getString("data", null)
            ?: return ArrayList()
        val out = ArrayList<PList>()
        try {
            val arr = JSONArray(s)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val items = ArrayList<PItem>()
                val ia = o.getJSONArray("items")
                for (j in 0 until ia.length()) {
                    val x = ia.getJSONObject(j)
                    items.add(PItem(x.getString("u"), x.optString("n", ""), x.optBoolean("a", false)))
                }
                out.add(PList(o.getString("id"), o.optString("name", ""), items))
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun save(ctx: Context, lists: List<PList>) {
        val arr = JSONArray()
        for (l in lists) {
            val o = JSONObject()
            o.put("id", l.id)
            o.put("name", l.name)
            val ia = JSONArray()
            for (i in l.items) {
                val x = JSONObject()
                x.put("u", i.uri)
                x.put("n", i.name)
                x.put("a", i.audio)
                ia.put(x)
            }
            o.put("items", ia)
            arr.put(o)
        }
        ctx.getSharedPreferences(F, Context.MODE_PRIVATE).edit().putString("data", arr.toString()).apply()
    }

    fun create(ctx: Context, name: String): PList {
        val lists = load(ctx)
        val pl = PList(UUID.randomUUID().toString().take(8), name, ArrayList())
        lists.add(pl)
        save(ctx, lists)
        return pl
    }

    fun addItems(ctx: Context, id: String, items: List<PItem>): Int {
        val lists = load(ctx)
        val pl = lists.firstOrNull { it.id == id } ?: return 0
        var n = 0
        for (i in items) {
            if (pl.items.none { it.uri == i.uri }) {
                pl.items.add(i)
                n++
            }
        }
        save(ctx, lists)
        return n
    }

    fun rename(ctx: Context, id: String, name: String) {
        val lists = load(ctx)
        lists.firstOrNull { it.id == id }?.name = name
        save(ctx, lists)
    }

    fun delete(ctx: Context, id: String) {
        val lists = load(ctx)
        lists.removeAll { it.id == id }
        save(ctx, lists)
        val vp = ctx.getSharedPreferences("vp", Context.MODE_PRIVATE)
        if (vp.getString("activePl", "") == id) vp.edit().putString("activePl", "").apply()
        ctx.getSharedPreferences(POS, Context.MODE_PRIVATE).edit().remove("$id.idx").apply()
    }

    fun removeAt(ctx: Context, id: String, idx: Int) {
        val lists = load(ctx)
        val pl = lists.firstOrNull { it.id == id } ?: return
        if (idx !in pl.items.indices) return
        pl.items.removeAt(idx)
        save(ctx, lists)
        // Chalti hui queue ka index ab sahi nahi raha, is liye usay band kar do
        val vp = ctx.getSharedPreferences("vp", Context.MODE_PRIVATE)
        if (vp.getString("activePl", "") == id) vp.edit().putString("activePl", "").apply()
        val last = lastIdx(ctx, id)
        if (idx < last) ctx.getSharedPreferences(POS, Context.MODE_PRIVATE).edit().putInt("$id.idx", last - 1).apply()
    }

    fun lastIdx(ctx: Context, id: String): Int =
        ctx.getSharedPreferences(POS, Context.MODE_PRIVATE).getInt("$id.idx", 0)
}

// Jo playlist chal rahi hai, uska aakhri chala hua item yaad rakho
fun savePlaylistIdx(ctx: Context, p: Player) {
    val id = ctx.getSharedPreferences("vp", Context.MODE_PRIVATE).getString("activePl", "") ?: ""
    if (id.isEmpty() || p.mediaItemCount == 0) return
    ctx.getSharedPreferences("vp_plpos", Context.MODE_PRIVATE).edit()
        .putInt("$id.idx", p.currentMediaItemIndex).apply()
}

// ===================== Playback =====================

fun makeItem(uri: String, title: String?): MediaItem {
    val md = MediaMetadata.Builder()
    if (!title.isNullOrEmpty()) md.setTitle(title)
    return MediaItem.Builder().setUri(Uri.parse(uri)).setMediaMetadata(md.build()).build()
}

fun savePlayback(ctx: Context, p: Player) {
    val n = p.mediaItemCount
    if (n == 0) return
    val uris = StringBuilder()
    val names = StringBuilder()
    for (i in 0 until n) {
        val mi = p.getMediaItemAt(i)
        if (i > 0) { uris.append('\n'); names.append('\n') }
        uris.append(mi.localConfiguration?.uri?.toString() ?: "")
        names.append((mi.mediaMetadata.title ?: "").toString().replace('\n', ' '))
    }
    ctx.getSharedPreferences("vp", Context.MODE_PRIVATE).edit()
        .putString("uris", uris.toString())
        .putString("names", names.toString())
        .putInt("idx", p.currentMediaItemIndex)
        .putLong("pos", p.currentPosition)
        .apply()
    savePlaylistIdx(ctx, p)
}

fun restorePlayback(ctx: Context, p: Player): Boolean {
    val sp = ctx.getSharedPreferences("vp", Context.MODE_PRIVATE)
    val saved = sp.getString("uris", null)
    if (saved.isNullOrEmpty()) return false
    val u = saved.split("\n")
    val n = (sp.getString("names", "") ?: "").split("\n")
    val savedIdx = sp.getInt("idx", 0)
    val pos = sp.getLong("pos", 0L)
    val items = ArrayList<MediaItem>()
    var newIdx = 0
    for (i in u.indices) {
        if (u[i].isBlank()) continue
        if (i == savedIdx) newIdx = items.size
        items.add(makeItem(u[i], n.getOrNull(i)))
    }
    if (items.isEmpty()) return false
    return try {
        p.setMediaItems(items, newIdx, pos)
        p.prepare()
        p.play()
        true
    } catch (_: Exception) {
        false
    }
}

// ===== Har video ki alag jagah yaad rakhna (resume) =====

private const val POS_FILE = "vp_pos"

fun getVideoPos(ctx: Context, uri: String): Long =
    ctx.getSharedPreferences(POS_FILE, Context.MODE_PRIVATE).getLong(uri, 0L)

fun putVideoPos(ctx: Context, uri: String, pos: Long) {
    val sp = ctx.getSharedPreferences(POS_FILE, Context.MODE_PRIVATE)
    val e = sp.edit()
    if (sp.all.size > 500) e.clear()   // list had na barhe
    e.putLong(uri, pos).apply()
}

fun clearVideoPos(ctx: Context, uri: String) {
    ctx.getSharedPreferences(POS_FILE, Context.MODE_PRIVATE).edit().remove(uri).apply()
}

// Maujooda video ki jagah save karo. Khatam hone ke qareeb ho to mita do (agli dafa shuru se chale).
fun saveVideoPos(ctx: Context, p: Player) {
    val uri = p.currentMediaItem?.localConfiguration?.uri?.toString() ?: return
    val pos = p.currentPosition
    val dur = p.duration
    if (p.playbackState == Player.STATE_ENDED || (dur > 0 && pos > dur - 10000)) {
        clearVideoPos(ctx, uri)
        return
    }
    if (pos < 5000) return
    putVideoPos(ctx, uri, pos)
}

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var exo: ExoPlayer? = null
    private val h = Handler(Looper.getMainLooper())

    // Video chalte waqt har 5 second baad jagah save hoti hai
    private val saver = object : Runnable {
        override fun run() {
            exo?.let {
                savePlayback(this@PlaybackService, it)
                saveVideoPos(this@PlaybackService, it)
            }
            h.postDelayed(this, 5000)
        }
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "end") applyEnd()
    }

    private fun applyEnd() {
        val p = exo ?: return
        val m = getSharedPreferences("vp", MODE_PRIVATE).getInt("end", 0)
        p.setPauseAtEndOfMediaItems(m == 1)
        p.setRepeatMode(if (m == 2) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF)
    }

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .setUsage(C.USAGE_MEDIA).build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        exo = player

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                h.removeCallbacks(saver)
                if (isPlaying) h.postDelayed(saver, 5000)
                else {
                    savePlayback(this@PlaybackService, player)
                    saveVideoPos(this@PlaybackService, player)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                savePlayback(this@PlaybackService, player)
            }

            // Video badalne par purani video ki jagah save hoti hai.
            // Khud khatam ho kar agli chali ho to purani ki jagah mit jati hai.
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                val o = oldPosition.mediaItem?.localConfiguration?.uri?.toString() ?: return
                val n = newPosition.mediaItem?.localConfiguration?.uri?.toString()
                if (o == n) return
                if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                    clearVideoPos(this@PlaybackService, o)
                } else if (oldPosition.positionMs >= 5000) {
                    putVideoPos(this@PlaybackService, o, oldPosition.positionMs)
                }
            }
        })

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, player).setSessionActivity(open).build()

        applyEnd()
        getSharedPreferences("vp", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(prefListener)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        session?.player?.let { p ->
            savePlayback(this, p)
            saveVideoPos(this, p)
            p.pause()
        }
        stopSelf()
    }

    override fun onDestroy() {
        h.removeCallbacks(saver)
        getSharedPreferences("vp", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(prefListener)
        session?.run {
            savePlayback(this@PlaybackService, player)
            saveVideoPos(this@PlaybackService, player)
            player.release()
            release()
        }
        session = null
        exo = null
        super.onDestroy()
    }
}
