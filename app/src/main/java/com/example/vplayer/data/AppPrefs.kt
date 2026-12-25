package com.example.vplayer

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object AppKeys {
    const val PREFS_MAIN = "vp"
    const val PREFS_LISTS = "vp_lists"
    const val PREFS_POS = "vp_pos"
    const val PREFS_SCROLL = "vp_scroll"
}

object Lang {
    private val en = mapOf(
        "gallery" to "Gallery", "audio" to "Audio", "file" to "File", "playlist" to "Playlist",
        "settings" to "Settings", "close" to "Close", "rotation" to "Rotation",
        "rot_auto" to "Auto rotate", "rot_portrait" to "Portrait", "rot_landscape" to "Landscape",
        "view" to "Gallery view", "list" to "List", "grid" to "Grid", "on_end" to "When video ends",
        "end0" to "Play next automatically", "end1" to "Pause", "end2" to "Repeat same video",
        "language" to "Language", "startup" to "On app start", "start0" to "Open gallery",
        "start1" to "Resume last video", "video_gallery" to "Video Gallery", "audio_title" to "Audio",
        "video_unit" to "videos", "audio_unit" to "audio files", "all_videos" to "All Videos",
        "perm_needed" to "Permission is needed to show your files.", "open_settings" to "Open settings",
        "nothing" to "Nothing found", "brightness" to "Brightness", "volume" to "Volume",
        "bright_mode" to "Brightness mode", "bright_auto" to "Auto (system)",
        "bright_manual" to "Manual (swipe)", "back_action" to "When pressing Back in player",
        "back0" to "Stop playback", "back1" to "Popup window (PiP)",
        "back2" to "Keep playing in background", "reel_mode" to "Reel mode (TikTok style)", "reel_short" to "Reel mode", "selected" to "selected", "new_folder" to "New folder", "copy_to" to "Copy to",
        "move_to" to "Move to", "wait" to "Please wait…", "done_n" to "done", "failed_n" to "failed", "too_many" to "Share up to 100 files at a time",
        "on" to "On", "off" to "Off", "add_to_pl" to "Add to playlist",
        "fav_added" to "Added to favorites", "fav_removed" to "Removed from favorites",
        "share" to "Share", "pl_added" to "Added to", "pl_has" to "Already in",
        "no_prev" to "This is the first video", "sec_interface" to "Interface",
        "sec_playback" to "Playback", "sec_display" to "Display", "sec_reel" to "Reel mode",
        "grid_view" to "Grid view", "grid_desc" to "Show gallery as thumbnails grid (off = list)",
        "auto_bright" to "Auto brightness",
        "auto_bright_desc" to "Use the phone's own brightness. Turn off to set it by swiping in the player.",
        "reel_desc" to "Swipe up for next video, with side buttons", "info" to "Details",
        "i_name" to "Name", "i_size" to "Size", "i_dur" to "Duration", "i_res" to "Resolution",
        "i_folder" to "Folder", "interface" to "Interface",
        "interface_desc" to "Theme, button colour and style", "theme" to "App theme",
        "theme0" to "Dark", "theme1" to "Light", "theme2" to "Follow phone",
        "accent" to "Button colour", "btn_shape" to "Button shape", "shape0" to "Rounded",
        "shape1" to "Extra round", "shape2" to "Square", "grid_cols" to "Grid columns",
        "c0" to "Blue", "c1" to "Green", "c2" to "Orange", "c3" to "Red",
        "c4" to "Purple", "c5" to "Yellow", "playlists_title" to "Playlists",
        "new_pl" to "New playlist", "ok" to "OK", "cancel" to "Cancel", "play_all" to "Play all",
        "add" to "Add", "rename" to "Rename", "delete" to "Delete", "remove" to "Remove",
        "done" to "Done", "all" to "All", "no_pl" to "No playlists yet",
        "empty_pl" to "This playlist is empty", "exists" to "A playlist with this name already exists",
        "items_unit" to "items", "added" to "added", "sure" to "Are you sure you want to delete",
        "locked" to "Screen locked", "unlocked" to "Screen unlocked", "next_in" to "Next video in"
    )

    private val ur = mapOf(
        "gallery" to "گیلری", "audio" to "آڈیو", "file" to "فائل", "playlist" to "پلے لسٹ",
        "settings" to "سیٹنگز", "close" to "بند کریں", "rotation" to "اسکرین گھمانا",
        "rot_auto" to "خودکار", "rot_portrait" to "عمودی", "rot_landscape" to "افقی",
        "view" to "گیلری کا انداز", "list" to "فہرست", "grid" to "گرڈ",
        "on_end" to "ویڈیو ختم ہونے پر", "end0" to "اگلی خود چلے", "end1" to "رک جائے",
        "end2" to "وہی ویڈیو دوبارہ چلے", "language" to "زبان", "startup" to "ایپ کھولنے پر",
        "start0" to "گیلری کھلے", "start1" to "آخری ویڈیو دوبارہ چلے",
        "video_gallery" to "ویڈیو گیلری", "audio_title" to "آڈیو", "video_unit" to "ویڈیوز",
        "audio_unit" to "آڈیو فائلیں", "all_videos" to "تمام ویڈیوز",
        "perm_needed" to "آپ کی فائلیں دکھانے کے لیے اجازت درکار ہے۔",
        "open_settings" to "سیٹنگز کھولیں", "nothing" to "کچھ نہیں ملا", "brightness" to "روشنی",
        "volume" to "آواز", "bright_mode" to "روشنی کا انداز", "bright_auto" to "خودکار (سسٹم)",
        "bright_manual" to "دستی (سوائپ)", "back_action" to "پلیئر میں بیک دبانے پر",
        "back0" to "پلے بیک بند ہو جائے", "back1" to "پاپ اپ ونڈو میں چلے",
        "back2" to "بیک گراؤنڈ میں چلتی رہے", "reel_mode" to "ریل موڈ (ٹک ٹاک انداز)", "reel_short" to "ریل موڈ", "selected" to "منتخب", "new_folder" to "نیا فولڈر", "copy_to" to "یہاں کاپی کریں",
        "move_to" to "یہاں منتقل کریں", "wait" to "انتظار کریں…", "done_n" to "مکمل", "failed_n" to "ناکام", "too_many" to "ایک بار میں 100 تک فائلیں شیئر کریں",
        "on" to "آن", "off" to "آف", "add_to_pl" to "پلے لسٹ میں شامل کریں",
        "fav_added" to "پسندیدہ میں شامل ہو گئی", "fav_removed" to "پسندیدہ سے ہٹا دی",
        "share" to "شیئر کریں", "pl_added" to "شامل ہو گئی:", "pl_has" to "پہلے سے موجود ہے:",
        "no_prev" to "یہ پہلی ویڈیو ہے", "sec_interface" to "انٹرفیس",
        "sec_playback" to "پلے بیک", "sec_display" to "ڈسپلے", "sec_reel" to "ریل موڈ",
        "grid_view" to "گرڈ انداز", "grid_desc" to "گیلری تصویروں کے گرڈ میں دکھائیں (بند = فہرست)",
        "auto_bright" to "خودکار برائٹنیس",
        "auto_bright_desc" to "فون کی اپنی برائٹنیس چلے۔ بند کریں تو پلیئر میں سوائپ سے بدلی جا سکتی ہے۔",
        "reel_desc" to "اوپر سوائپ سے اگلی ویڈیو، ساتھ سائیڈ کے بٹن", "info" to "تفصیل",
        "i_name" to "نام", "i_size" to "سائز", "i_dur" to "دورانیہ", "i_res" to "ریزولوشن",
        "i_folder" to "فولڈر", "interface" to "انٹرفیس",
        "interface_desc" to "تھیم، بٹن کا رنگ اور انداز", "theme" to "ایپ کی تھیم",
        "theme0" to "ڈارک", "theme1" to "لائٹ", "theme2" to "فون کے مطابق",
        "accent" to "بٹن کا رنگ", "btn_shape" to "بٹن کی شکل", "shape0" to "گول کنارے",
        "shape1" to "بہت گول", "shape2" to "چوکور", "grid_cols" to "گرڈ کے کالم",
        "c0" to "نیلا", "c1" to "ہرا", "c2" to "نارنجی", "c3" to "سرخ",
        "c4" to "جامنی", "c5" to "پیلا", "playlists_title" to "پلے لسٹس",
        "new_pl" to "نئی پلے لسٹ", "ok" to "ٹھیک ہے", "cancel" to "منسوخ",
        "play_all" to "سب چلائیں", "add" to "شامل کریں", "rename" to "نام بدلیں",
        "delete" to "مٹائیں", "remove" to "ہٹائیں", "done" to "مکمل", "all" to "سب",
        "no_pl" to "ابھی کوئی پلے لسٹ نہیں", "empty_pl" to "یہ پلے لسٹ خالی ہے",
        "exists" to "اس نام کی پلے لسٹ پہلے سے موجود ہے", "items_unit" to "آئٹمز",
        "added" to "شامل ہو گئے", "sure" to "کیا آپ واقعی مٹانا چاہتے ہیں",
        "locked" to "اسکرین لاک ہو گئی", "unlocked" to "اسکرین ان لاک ہو گئی",
        "next_in" to "اگلی ویڈیو"
    )

    fun get(ctx: Context, key: String): String {
        val l = ctx.getSharedPreferences(AppKeys.PREFS_MAIN, Context.MODE_PRIVATE).getString("lang", "en")
        val m = if (l == "ur") ur else en
        return m[key] ?: en[key] ?: key
    }
}

fun tr(ctx: Context, key: String): String = Lang.get(ctx, key)

fun migrateDefaults(ctx: Context) {
    val sp = ctx.getSharedPreferences(AppKeys.PREFS_MAIN, Context.MODE_PRIVATE)
    if (sp.getBoolean("defaults_v4", false)) return
    sp.edit().putBoolean("grid", true).putBoolean("defaults_v4", true).apply()
}

class PEntry(val uri: String, val name: String, val aud: Boolean)

object Playlists {
    private const val KEY = "data"
    private const val BACKUP_KEY = "data_bak"

    private fun parseMap(raw: String?): LinkedHashMap<String, ArrayList<PEntry>> {
        val out = LinkedHashMap<String, ArrayList<PEntry>>()
        if (raw.isNullOrBlank()) return out
        val o = JSONObject(raw)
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
        return out
    }

    private fun readAll(ctx: Context): LinkedHashMap<String, ArrayList<PEntry>> {
        val sp = ctx.getSharedPreferences(AppKeys.PREFS_LISTS, Context.MODE_PRIVATE)
        val primary = sp.getString(KEY, null)
        return try {
            parseMap(primary)
        } catch (_: Exception) {
            try {
                val bak = sp.getString(BACKUP_KEY, null)
                val recovered = parseMap(bak)
                if (recovered.isNotEmpty()) sp.edit().putString(KEY, bak).apply()
                recovered
            } catch (_: Exception) {
                LinkedHashMap()
            }
        }
    }

    private fun writeAll(ctx: Context, m: Map<String, List<PEntry>>) {
        val o = JSONObject()
        for ((name, l) in m) {
            val arr = JSONArray()
            for (e in l) arr.put(JSONObject().put("u", e.uri).put("n", e.name).put("a", e.aud))
            o.put(name, arr)
        }
        val json = o.toString()
        val sp = ctx.getSharedPreferences(AppKeys.PREFS_LISTS, Context.MODE_PRIVATE)
        val prev = sp.getString(KEY, null)
        val ed = sp.edit()
        if (!prev.isNullOrBlank()) ed.putString(BACKUP_KEY, prev)
        ed.putString(KEY, json).apply()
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
        val m = readAll(ctx); m.remove(name); writeAll(ctx, m)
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

    fun add(ctx: Context, name: String, list: Collection<PEntry>): Int {
        val m = readAll(ctx); val l = m[name] ?: return 0; var n = 0
        for (e in list) if (l.none { it.uri == e.uri }) { l.add(e); n++ }
        writeAll(ctx, m); return n
    }

    fun removeAt(ctx: Context, name: String, idx: Int) {
        val m = readAll(ctx); val l = m[name] ?: return
        if (idx in 0 until l.size) { l.removeAt(idx); writeAll(ctx, m) }
    }
}
