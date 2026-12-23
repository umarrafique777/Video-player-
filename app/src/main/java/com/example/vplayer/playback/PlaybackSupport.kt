package com.example.vplayer

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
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
    ctx.getSharedPreferences(AppKeys.PREFS_MAIN, Context.MODE_PRIVATE).edit()
        .putString("uris", uris.toString())
        .putString("names", names.toString())
        .putInt("idx", p.currentMediaItemIndex)
        .putLong("pos", p.currentPosition)
        .apply()
}

fun restorePlayback(ctx: Context, p: Player, autoPlay: Boolean = true): Boolean {
    val sp = ctx.getSharedPreferences(AppKeys.PREFS_MAIN, Context.MODE_PRIVATE)
    val saved = sp.getString("uris", null)
    if (saved.isNullOrEmpty()) return false
    val u = saved.split("\n")
    val n = (sp.getString("names", "") ?: "").split("\n")
    val savedIdx = sp.getInt("idx", 0)
    val savedPos = sp.getLong("pos", 0L)
    val items = ArrayList<MediaItem>()
    var newIdx = 0
    for (i in u.indices) {
        if (u[i].isBlank()) continue
        if (i == savedIdx) newIdx = items.size
        items.add(makeItem(u[i], n.getOrNull(i)))
    }
    if (items.isEmpty()) return false
    val pos = savedPos
    return try {
        p.setMediaItems(items, newIdx, pos)
        p.prepare()
        if (autoPlay) p.play()
        true
    } catch (_: Exception) {
        false
    }
}

fun getVideoPos(ctx: Context, uri: String): Long =
    ctx.getSharedPreferences(AppKeys.PREFS_POS, Context.MODE_PRIVATE).getLong(uri, 0L)

fun putVideoPos(ctx: Context, uri: String, pos: Long) {
    val sp = ctx.getSharedPreferences(AppKeys.PREFS_POS, Context.MODE_PRIVATE)
    val ed = sp.edit()
    if (sp.all.size > 500) {
        val keys = sp.all.keys.take(sp.all.size - 400)
        for (k in keys) ed.remove(k)
    }
    ed.putLong(uri, pos).apply()
}

fun clearVideoPos(ctx: Context, uri: String) {
    ctx.getSharedPreferences(AppKeys.PREFS_POS, Context.MODE_PRIVATE).edit().remove(uri).apply()
}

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
    private var listener: Player.Listener? = null

    private val saver = object : Runnable {
        override fun run() {
            exo?.let {
                savePlayback(this@PlaybackService, it)
                saveVideoPos(this@PlaybackService, it)
            }
            h.postDelayed(this, 5000)
        }
    }

    private val nextRun = Runnable {
        val p = exo ?: return@Runnable
        if (!p.hasNextMediaItem()) return@Runnable
        val done = p.currentMediaItem?.localConfiguration?.uri?.toString()
        p.seekToNextMediaItem()
        p.play()
        done?.let { clearVideoPos(this, it) }
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "end") applyEnd()
    }

    private fun applyEnd() {
        val p = exo ?: return
        val m = getSharedPreferences(AppKeys.PREFS_MAIN, MODE_PRIVATE).getInt("end", 0)
        p.setPauseAtEndOfMediaItems(m == 0 || m == 1)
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

        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                h.removeCallbacks(saver)
                if (isPlaying) h.removeCallbacks(nextRun)
                if (isPlaying) h.postDelayed(saver, 5000)
                else {
                    savePlayback(this@PlaybackService, player)
                    saveVideoPos(this@PlaybackService, player)
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM &&
                    getSharedPreferences(AppKeys.PREFS_MAIN, MODE_PRIVATE).getInt("end", 0) == 0 &&
                    player.hasNextMediaItem()
                ) {
                    h.removeCallbacks(nextRun)
                    h.postDelayed(nextRun, 1200L)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                h.removeCallbacks(nextRun)
                savePlayback(this@PlaybackService, player)
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) h.removeCallbacks(nextRun)
                val o = oldPosition.mediaItem?.localConfiguration?.uri?.toString() ?: return
                val n = newPosition.mediaItem?.localConfiguration?.uri?.toString()
                if (o == n) return
                if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                    clearVideoPos(this@PlaybackService, o)
                } else if (oldPosition.positionMs >= 5000) {
                    putVideoPos(this@PlaybackService, o, oldPosition.positionMs)
                }
            }
        }
        listener = l
        player.addListener(l)

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).putExtra("fromNotif", true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, player).setSessionActivity(open).build()

        applyEnd()
        getSharedPreferences(AppKeys.PREFS_MAIN, MODE_PRIVATE).registerOnSharedPreferenceChangeListener(prefListener)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (System.currentTimeMillis() < PipState.keepUntil) return
        session?.player?.let { p ->
            savePlayback(this, p)
            saveVideoPos(this, p)
            p.pause()
        }
        stopSelf()
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        getSharedPreferences(AppKeys.PREFS_MAIN, MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(prefListener)
        exo?.let { p -> listener?.let { p.removeListener(it) } }
        listener = null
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
