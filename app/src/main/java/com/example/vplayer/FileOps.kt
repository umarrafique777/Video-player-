package com.example.vplayer

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** Copy, move and delete for files chosen in the gallery. Call from a background thread. */
object FileOps {

    fun base(audio: Boolean): Uri =
        if (audio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI

    fun uri(audio: Boolean, id: Long): Uri = ContentUris.withAppendedId(base(audio), id)

    private fun roots(audio: Boolean) =
        if (audio) listOf("Music/", "Podcasts/", "Ringtones/", "Alarms/", "Notifications/", "Audiobooks/")
        else listOf("DCIM/", "Movies/", "Pictures/")

    /** Folders that files may be copied or moved into. */
    @Suppress("DEPRECATION")
    fun folders(ctx: Context, audio: Boolean): List<String> {
        val found = sortedSetOf(String.CASE_INSENSITIVE_ORDER)
        val col = if (Build.VERSION.SDK_INT >= 29) MediaStore.MediaColumns.RELATIVE_PATH else MediaStore.MediaColumns.DATA
        try {
            ctx.contentResolver.query(base(audio), arrayOf(col), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val p = c.getString(0) ?: continue
                    if (Build.VERSION.SDK_INT >= 29) {
                        if (roots(audio).any { p.startsWith(it, true) }) found.add(p)
                    } else File(p).parent?.let { found.add(it) }
                }
            }
        } catch (_: Exception) {}
        return found.toList()
    }

    @Suppress("DEPRECATION")
    fun newFolder(audio: Boolean, name: String): String {
        val clean = name.replace(Regex("[\\\\/:*?\"<>|]"), "").trim().trim('.')
        val root = if (audio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
        return if (Build.VERSION.SDK_INT >= 29) "$root/$clean/"
        else File(Environment.getExternalStoragePublicDirectory(root), clean).absolutePath
    }

    /** Returns how many files were copied or moved. */
    fun transfer(ctx: Context, audio: Boolean, ids: List<Long>, folder: String, move: Boolean): Int {
        var ok = 0
        for (id in ids) {
            try {
                val done = if (Build.VERSION.SDK_INT >= 29) {
                    if (move) moveNew(ctx, uri(audio, id), folder) else copyNew(ctx, audio, uri(audio, id), folder)
                } else oldTransfer(ctx, uri(audio, id), folder, move)
                if (done) ok++
            } catch (_: Exception) {}
        }
        return ok
    }

    private fun moveNew(ctx: Context, src: Uri, folder: String): Boolean {
        val v = ContentValues()
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
        return ctx.contentResolver.update(src, v, null, null) > 0
    }

    private fun copyNew(ctx: Context, audio: Boolean, src: Uri, folder: String): Boolean {
        val cr = ctx.contentResolver
        var name = "file"
        var mime = if (audio) "audio/mpeg" else "video/mp4"
        cr.query(src, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                name = c.getString(0) ?: name
                mime = c.getString(1) ?: mime
            }
        }
        val v = ContentValues()
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        v.put(MediaStore.MediaColumns.MIME_TYPE, mime)
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
        v.put(MediaStore.MediaColumns.IS_PENDING, 1)
        val target = cr.insert(base(audio), v) ?: return false
        try {
            val input = cr.openInputStream(src) ?: throw IllegalStateException()
            input.use { i ->
                val output = cr.openOutputStream(target) ?: throw IllegalStateException()
                output.use { o -> i.copyTo(o) }
            }
            val done = ContentValues()
            done.put(MediaStore.MediaColumns.IS_PENDING, 0)
            cr.update(target, done, null, null)
            return true
        } catch (e: Exception) {
            cr.delete(target, null, null)
            return false
        }
    }

    /** Android 9 and older work with real file paths. */
    @Suppress("DEPRECATION")
    private fun oldTransfer(ctx: Context, src: Uri, folder: String, move: Boolean): Boolean {
        var path: String? = null
        ctx.contentResolver.query(src, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { c ->
            if (c.moveToFirst()) path = c.getString(0)
        }
        val from = File(path ?: return false)
        val dir = File(folder)
        if (!dir.exists() && !dir.mkdirs()) return false
        if (move && from.parentFile == dir) return true
        var to = File(dir, from.name)
        var n = 1
        while (to.exists()) {
            to = File(dir, "${from.nameWithoutExtension} ($n).${from.extension}")
            n++
        }
        if (!(move && from.renameTo(to))) {
            from.copyTo(to)
            if (move) from.delete()
        }
        if (move) ctx.contentResolver.delete(src, null, null)
        MediaScannerConnection.scanFile(ctx, arrayOf(to.absolutePath), null, null)
        return true
    }

    fun delete(ctx: Context, audio: Boolean, ids: List<Long>): Int {
        var ok = 0
        for (id in ids) {
            try {
                if (ctx.contentResolver.delete(uri(audio, id), null, null) > 0) ok++
            } catch (_: Exception) {}
        }
        return ok
    }
}
