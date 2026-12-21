package com.example.vplayer

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.SpannableString
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.View
import android.view.Gravity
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

object Lang {
    private val en = mapOf(
        "gallery" to "Gallery",
        "audio" to "Audio",
        "file" to "File",
        "playlist" to "Playlist",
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
        // ---- back button ----
        "back_action" to "When pressing Back in player",
        "back0" to "Stop playback",
        "back1" to "Popup window (PiP)",
        "back2" to "Keep playing in background",
        // ---- reel mode ----
        "reel_mode" to "Reel mode (TikTok style)",
        "on" to "On",
        "off" to "Off",
        "add_to_pl" to "Add to playlist",
        "fav_added" to "Added to favorites",
        "fav_removed" to "Removed from favorites",
        "share" to "Share",
        "pl_added" to "Added to",
        "pl_has" to "Already in",
        "no_prev" to "This is the first video",
        "sec_interface" to "Interface",
        "sec_playback" to "Playback",
        "sec_display" to "Display",
        "sec_reel" to "Reel mode",
        "grid_view" to "Grid view",
        "grid_desc" to "Show gallery as thumbnails grid (off = list)",
        "auto_bright" to "Auto brightness",
        "auto_bright_desc" to "Use the phone's own brightness. Turn off to set it by swiping in the player.",
        "reel_desc" to "Swipe up for next video, with side buttons",
        "info" to "Details",
        "i_name" to "Name",
        "i_size" to "Size",
        "i_dur" to "Duration",
        "i_res" to "Resolution",
        "i_folder" to "Folder",
        "interface" to "Interface",
        "interface_desc" to "Theme, button colour and style",
        "theme" to "App theme",
        "theme0" to "Dark",
        "theme1" to "Light",
        "theme2" to "Follow phone",
        "accent" to "Button colour",
        "btn_shape" to "Button shape",
        "shape0" to "Rounded",
        "shape1" to "Extra round",
        "shape2" to "Square",
        "grid_cols" to "Grid columns",
        "c0" to "🔵 Blue",
        "c1" to "🟢 Green",
        "c2" to "🟠 Orange",
        "c3" to "🔴 Red",
        "c4" to "🟣 Purple",
        "c5" to "🟡 Yellow",
        // ---- playlist ----
        "playlists_title" to "Playlists",
        "new_pl" to "New playlist",
        "ok" to "OK",
        "cancel" to "Cancel",
        "play_all" to "Play all",
        "add" to "Add",
        "rename" to "Rename",
        "delete" to "Delete",
        "remove" to "Remove",
        "done" to "Done",
        "all" to "All",
        "no_pl" to "No playlists yet",
        "empty_pl" to "This playlist is empty",
        "exists" to "A playlist with this name already exists",
        "items_unit" to "items",
        "added" to "added",
        "sure" to "Are you sure you want to delete"
    )

    private val ur = mapOf(
        "gallery" to "گیلری",
        "audio" to "آڈیو",
        "file" to "فائل",
        "playlist" to "پلے لسٹ",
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
        // ---- back button ----
        "back_action" to "پلیئر میں بیک دبانے پر",
        "back0" to "پلے بیک بند ہو جائے",
        "back1" to "پاپ اپ ونڈو میں چلے",
        "back2" to "بیک گراؤنڈ میں چلتی رہے",
        // ---- reel mode ----
        "reel_mode" to "ریل موڈ (ٹک ٹاک انداز)",
        "on" to "آن",
        "off" to "آف",
        "add_to_pl" to "پلے لسٹ میں شامل کریں",
        "fav_added" to "پسندیدہ میں شامل ہو گئی",
        "fav_removed" to "پسندیدہ سے ہٹا دی",
        "share" to "شیئر کریں",
        "pl_added" to "شامل ہو گئی:",
        "pl_has" to "پہلے سے موجود ہے:",
        "no_prev" to "یہ پہلی ویڈیو ہے",
        "sec_interface" to "انٹرفیس",
        "sec_playback" to "پلے بیک",
        "sec_display" to "ڈسپلے",
        "sec_reel" to "ریل موڈ",
        "grid_view" to "گرڈ انداز",
        "grid_desc" to "گیلری تصویروں کے گرڈ میں دکھائیں (بند = فہرست)",
        "auto_bright" to "خودکار برائٹنیس",
        "auto_bright_desc" to "فون کی اپنی برائٹنیس چلے۔ بند کریں تو پلیئر میں سوائپ سے بدلی جا سکتی ہے۔",
        "reel_desc" to "اوپر سوائپ سے اگلی ویڈیو، ساتھ سائیڈ کے بٹن",
        "info" to "تفصیل",
        "i_name" to "نام",
        "i_size" to "سائز",
        "i_dur" to "دورانیہ",
        "i_res" to "ریزولوشن",
        "i_folder" to "فولڈر",
        "interface" to "انٹرفیس",
        "interface_desc" to "تھیم، بٹن کا رنگ اور انداز",
        "theme" to "ایپ کی تھیم",
        "theme0" to "ڈارک",
        "theme1" to "لائٹ",
        "theme2" to "فون کے مطابق",
        "accent" to "بٹن کا رنگ",
        "btn_shape" to "بٹن کی شکل",
        "shape0" to "گول کنارے",
        "shape1" to "بہت گول",
        "shape2" to "چوکور",
        "grid_cols" to "گرڈ کے کالم",
        "c0" to "🔵 نیلا",
        "c1" to "🟢 ہرا",
        "c2" to "🟠 نارنجی",
        "c3" to "🔴 سرخ",
        "c4" to "🟣 جامنی",
        "c5" to "🟡 پیلا",
        // ---- playlist ----
        "playlists_title" to "پلے لسٹس",
        "new_pl" to "نئی پلے لسٹ",
        "ok" to "ٹھیک ہے",
        "cancel" to "منسوخ",
        "play_all" to "سب چلائیں",
        "add" to "شامل کریں",
        "rename" to "نام بدلیں",
        "delete" to "مٹائیں",
        "remove" to "ہٹائیں",
        "done" to "مکمل",
        "all" to "سب",
        "no_pl" to "ابھی کوئی پلے لسٹ نہیں",
        "empty_pl" to "یہ پلے لسٹ خالی ہے",
        "exists" to "اس نام کی پلے لسٹ پہلے سے موجود ہے",
        "items_unit" to "آئٹمز",
        "added" to "شامل ہو گئے",
        "sure" to "کیا آپ واقعی مٹانا چاہتے ہیں"
    )

    fun get(ctx: Context, key: String): String {
        val l = ctx.getSharedPreferences("vp", Context.MODE_PRIVATE).getString("lang", "en")
        val m = if (l == "ur") ur else en
        return m[key] ?: en[key] ?: key
    }
}

fun tr(ctx: Context, key: String): String = Lang.get(ctx, key)

// Naye default (ek hi dafa lagte hain): gallery = Grid.
// Brightness pehle se Auto set ho chuki hai, wo yahan dobara nahi chhedi jati.
fun migrateDefaults(ctx: Context) {
    val sp = ctx.getSharedPreferences("vp", Context.MODE_PRIVATE)
    if (sp.getBoolean("defaults_v4", false)) return
    sp.edit()
        .putBoolean("grid", true)
        .putBoolean("defaults_v4", true)
        .apply()
}

// ===================== Playlists ka data =====================

class PEntry(val uri: String, val name: String, val aud: Boolean)

// Saari playlists ek hi jagah (SharedPreferences, JSON ki shakal mein) save hoti hain.
object Playlists {
    private const val FILE = "vp_lists"
    private const val KEY = "data"

    private fun readAll(ctx: Context): LinkedHashMap<String, ArrayList<PEntry>> {
        val out = LinkedHashMap<String, ArrayList<PEntry>>()
        val s = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null) ?: return out
        try {
            val o = JSONObject(s)
            val keys = o.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                val arr = o.getJSONArray(name)
                val l = ArrayList<PEntry>()
                for (i in 0 until arr.length()) {
                    val e = arr.getJSONObject(i)
                    l.add(PEntry(e.getString("u"), e.optString("n", ""), e.optBoolean("a", false)))
                }
                out[name] = l
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun writeAll(ctx: Context, m: Map<String, List<PEntry>>) {
        val o = JSONObject()
        for ((name, l) in m) {
            val arr = JSONArray()
            for (e in l) {
                arr.put(JSONObject().put("u", e.uri).put("n", e.name).put("a", e.aud))
            }
            o.put(name, arr)
        }
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, o.toString()).apply()
    }

    fun names(ctx: Context): List<String> = readAll(ctx).keys.toList()

    fun get(ctx: Context, name: String): List<PEntry> = readAll(ctx)[name] ?: emptyList()

    fun create(ctx: Context, name: String): Boolean {
        val n = name.trim()
        if (n.isEmpty()) return false
        val m = readAll(ctx)
        if (m.containsKey(n)) return false
        m[n] = ArrayList()
        writeAll(ctx, m)
        return true
    }

    fun delete(ctx: Context, name: String) {
        val m = readAll(ctx)
        m.remove(name)
        writeAll(ctx, m)
    }

    fun rename(ctx: Context, old: String, newName: String): Boolean {
        val nn = newName.trim()
        if (nn.isEmpty()) return false
        val m = readAll(ctx)
        if (!m.containsKey(old)) return false
        if (nn != old && m.containsKey(nn)) return false
        val m2 = LinkedHashMap<String, ArrayList<PEntry>>()
        for ((k, v) in m) m2[if (k == old) nn else k] = v
        writeAll(ctx, m2)
        return true
    }

    // Kitne naye add hue (pehle se maujood dobara add nahi hote)
    fun add(ctx: Context, name: String, list: Collection<PEntry>): Int {
        val m = readAll(ctx)
        val l = m[name] ?: return 0
        var n = 0
        for (e in list) {
            if (l.none { it.uri == e.uri }) {
                l.add(e)
                n++
            }
        }
        writeAll(ctx, m)
        return n
    }

    fun removeAt(ctx: Context, name: String, idx: Int) {
        val m = readAll(ctx)
        val l = m[name] ?: return
        if (idx in 0 until l.size) {
            l.removeAt(idx)
            writeAll(ctx, m)
        }
    }
}

// ===================== Theme (dark/light, rang, button ki shakal) =====================

object Th {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("vp", Context.MODE_PRIVATE)

    // 0 = dark, 1 = light, 2 = phone ke mutabiq
    fun isDark(ctx: Context): Boolean = when (sp(ctx).getInt("theme", 0)) {
        0 -> true
        1 -> false
        else -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    fun bg(ctx: Context): Int = if (isDark(ctx)) 0xFF000000.toInt() else 0xFFF2F3F7.toInt()
    fun card(ctx: Context): Int = if (isDark(ctx)) 0xFF1C1C21.toInt() else Color.WHITE
    fun fg(ctx: Context): Int = if (isDark(ctx)) Color.WHITE else 0xFF16171B.toInt()
    fun sub(ctx: Context): Int = if (isDark(ctx)) 0xFFA0A0AA.toInt() else 0xFF6A6F7A.toInt()
    fun thumbBg(ctx: Context): Int = if (isDark(ctx)) 0xFF222222.toInt() else 0xFFD9DCE2.toInt()

    // Button ka rang (default neela)
    val accents = intArrayOf(
        0xFF2979FF.toInt(),   // neela
        0xFF1FA85A.toInt(),   // hara
        0xFFFF7A1A.toInt(),   // narangi
        0xFFE53935.toInt(),   // surkh
        0xFF8E44AD.toInt(),   // jamni
        0xFFE0A100.toInt()    // peela
    )

    fun accent(ctx: Context): Int = sp(ctx).getInt("accent", accents[0])

    // Button ke kone: 0 gol, 1 bohat gol, 2 chokor
    fun radiusDp(ctx: Context): Int = when (sp(ctx).getInt("shape", 0)) {
        0 -> 16
        1 -> 30
        else -> 4
    }

    fun cols(ctx: Context): Int = sp(ctx).getInt("cols", 3).coerceIn(2, 4)

    fun darken(c: Int, f: Float): Int =
        Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

    // In mein se kuch bhi badle to screen dobara banani hai
    fun sig(ctx: Context): String {
        val p = sp(ctx)
        return listOf(
            p.getInt("theme", 0), p.getInt("accent", accents[0]), p.getInt("shape", 0),
            p.getInt("cols", 3), p.getBoolean("grid", true), p.getString("lang", "en")
        ).joinToString("|")
    }

    // Status bar / navigation bar ka rang theme ke mutabiq
    @Suppress("DEPRECATION")
    fun applyBars(act: Activity) {
        val b = bg(act)
        act.window.statusBarColor = b
        act.window.navigationBarColor = b
        if (Build.VERSION.SDK_INT >= 23) {
            var f = act.window.decorView.systemUiVisibility
            f = if (isDark(act)) f and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            else f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            if (Build.VERSION.SDK_INT >= 26) {
                f = if (isDark(act)) f and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
                else f or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            }
            act.window.decorView.systemUiVisibility = f
        }
    }
}

// ===================== Shared UI =====================

// Button ka andaaz yahan se badlein (ab chhota aur khoobsurat)
fun mkBtn(ctx: Context, label: String, weighted: Boolean = false, action: () -> Unit): Button {
    val d = ctx.resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()
    val b = Button(ctx)
    b.text = label
    b.setAllCaps(false)
    b.textSize = 11.5f                     // lafz ka size
    b.setTextColor(Color.WHITE)            // lafz ka rang
    b.maxLines = 1
    b.minWidth = 0
    b.minimumWidth = 0
    b.minHeight = 0
    b.minimumHeight = 0
    b.setPadding(dp(10), dp(6), dp(10), dp(6))
    b.stateListAnimator = null
    val ac = Th.accent(ctx)                // button ka rang (Settings > Interface se badalta hai)
    val bg = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(ac, Th.darken(ac, 0.78f))
    )
    bg.cornerRadius = dp(Th.radiusDp(ctx)).toFloat()     // kone kitne gol hon
    b.background = bg
    val lp = if (weighted) LinearLayout.LayoutParams(0, -2, 1f) else LinearLayout.LayoutParams(-2, -2)
    lp.setMargins(dp(3), 0, dp(3), 0)
    b.layoutParams = lp
    b.setOnClickListener { action() }
    return b
}

// Neeche wali patti ka button: bada, bold likha, saath chhota icon. Lafz poora aata hai
// (jagah kam ho to likha khud chhota ho jata hai).
fun barBtn(ctx: Context, icon: String, label: String, action: () -> Unit): Button {
    val d = ctx.resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()
    val b = Button(ctx)
    val sp = SpannableString("$icon $label")
    sp.setSpan(RelativeSizeSpan(0.8f), 0, icon.length, 0)     // icon chhota
    b.text = sp
    b.setAllCaps(false)
    b.typeface = Typeface.DEFAULT_BOLD
    b.setTextColor(Color.WHITE)
    b.maxLines = 1
    b.minWidth = 0
    b.minimumWidth = 0
    b.minHeight = 0
    b.minimumHeight = 0
    b.setPadding(dp(4), dp(13), dp(4), dp(13))
    b.stateListAnimator = null
    if (Build.VERSION.SDK_INT >= 26) {
        b.setAutoSizeTextTypeUniformWithConfiguration(10, 16, 1, TypedValue.COMPLEX_UNIT_SP)
    } else {
        b.textSize = 13f
    }
    val ac = Th.accent(ctx)
    val bg = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(ac, Th.darken(ac, 0.78f)))
    bg.cornerRadius = dp(Th.radiusDp(ctx)).toFloat()
    b.background = bg
    val lp = LinearLayout.LayoutParams(0, -2, 1f)
    lp.setMargins(dp(3), 0, dp(3), 0)
    b.layoutParams = lp
    b.setOnClickListener { action() }
    return b
}

// Neeche wali 4 buttons ki patti (Gallery, Audio, Playlist, File) - sirf home screen par
fun buildBar(
    act: Activity,
    onVideo: () -> Unit,
    onAudio: () -> Unit,
    onPlaylist: () -> Unit,
    onFile: () -> Unit
): LinearLayout {
    val bar = LinearLayout(act)
    bar.orientation = LinearLayout.HORIZONTAL
    bar.gravity = Gravity.CENTER
    bar.addView(barBtn(act, "🖼", tr(act, "gallery"), onVideo))
    bar.addView(barBtn(act, "🎵", tr(act, "audio"), onAudio))
    bar.addView(barBtn(act, "📋", tr(act, "playlist"), onPlaylist))
    bar.addView(barBtn(act, "📂", tr(act, "file"), onFile))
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

// Auto mode (default): phone ki apni (adaptive/auto) brightness chalti hai.
// Manual mode: Settings mein chuni hui / swipe se set ki hui brightness lagti hai.
fun applyBrightness(act: Activity) {
    val sp = act.getSharedPreferences("vp", Context.MODE_PRIVATE)
    val lp = act.window.attributes
    lp.screenBrightness = if (sp.getInt("bright", 0) == 1)
        sp.getFloat("bval", 0.5f).coerceIn(0.01f, 1f)
    else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    act.window.attributes = lp
}

// Settings ka dialog. Kuch badle to onChanged("rot"/"grid"/"end"/"startup"/"lang"/"bright"/"back") chalta hai.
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
    val grid = prefs.getBoolean("grid", true)
    val lang = prefs.getString("lang", "en")
    val bm = prefs.getInt("bright", 0)
    val backMode = prefs.getInt("backmode", 2)
    val reel = prefs.getBoolean("reel", false)
    val items = arrayOf(
        t("rotation") + ": " + rotName(rot),
        t("view") + ": " + t(if (grid) "grid" else "list"),
        t("on_end") + ": " + t("end" + prefs.getInt("end", 0)),
        t("startup") + ": " + t("start" + prefs.getInt("startup", 0)),
        t("language") + ": " + (if (lang == "ur") "اردو" else "English"),
        t("bright_mode") + ": " + t(if (bm == 1) "bright_manual" else "bright_auto"),
        t("back_action") + ": " + t("back$backMode"),
        t("reel_mode") + ": " + t(if (reel) "on" else "off")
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
                6 -> choose("back_action", Array(3) { t("back$it") }, backMode) {
                    prefs.edit().putInt("backmode", it).apply()
                    onChanged("back")
                }
                7 -> choose("reel_mode", arrayOf(t("off"), t("on")), if (reel) 1 else 0) {
                    prefs.edit().putBoolean("reel", it == 1).apply()
                    onChanged("reel")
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

        // "fromNotif": notification dabane par seedha player khule, gallery dobara na khule
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).putExtra("fromNotif", true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, player).setSessionActivity(open).build()

        applyEnd()
        getSharedPreferences("vp", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(prefListener)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Popup ke minimize button se task hata hai: video background mein chalti rahe
        if (System.currentTimeMillis() < PipState.keepUntil) return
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
