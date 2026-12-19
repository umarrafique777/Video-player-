package com.example.vplayer

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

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

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var exo: ExoPlayer? = null

    // ===== NAYA: "video khatam hone par" setting =====
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "end") applyEnd()
    }

    private fun applyEnd() {
        val p = exo ?: return
        val m = getSharedPreferences("vp", MODE_PRIVATE).getInt("end", 0)
        p.setPauseAtEndOfMediaItems(m == 1)
        p.setRepeatMode(if (m == 2) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF)
    }
    // ===== NAYA khatam =====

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

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, player).setSessionActivity(open).build()

        // NAYA
        applyEnd()
        getSharedPreferences("vp", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(prefListener)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        session?.player?.let { p ->
            savePlayback(this, p)
            p.pause()
        }
        stopSelf()
    }

    override fun onDestroy() {
        getSharedPreferences("vp", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(prefListener)
        session?.run {
            savePlayback(this@PlaybackService, player)
            player.release()
            release()
        }
        session = null
        exo = null
        super.onDestroy()
    }
}
