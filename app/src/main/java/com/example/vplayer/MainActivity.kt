package com.example.vplayer

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.SpannableString
import android.text.Spanned
import android.text.format.Formatter
import android.text.style.RelativeSizeSpan
import android.util.Rational
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedCallback
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerControlView
import androidx.media3.ui.PlayerView
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.abs

class MainActivity : Activity() {

    private lateinit var playerView: PlayerView
    private lateinit var hud: TextView
    private lateinit var aspectBtn: View
    private lateinit var audio: AudioManager
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var playerListener: Player.Listener? = null
    private var backCb: OnBackInvokedCallback? = null
    private var pendingUri: Uri? = null
    private var pendingHolder = false
    private var external = false
    private var resumeOnStart = false
    private var notifAsked = false
    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences(AppKeys.PREFS_MAIN, MODE_PRIVATE) }

    private lateinit var reelCol: LinearLayout
    private lateinit var favBtn: TextView
    private lateinit var topIcons: LinearLayout
    private lateinit var topFav: TextView
    private lateinit var lockBtn: TextView
    private lateinit var rotBtn: TextView
    private lateinit var unlockOverlayBtn: TextView
    private var swipeY = 0f
    private var reelBusy = false
    private lateinit var peek: ImageView
    private val frames = HashMap<String, Bitmap>()
    private val frameLoader = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val hidePeek = Runnable { peek.visibility = View.GONE }
    private var screenLocked = false
    private var zoomScale = 1f
    private val favName = "⭐ Favorites"

    private var mode = 0
    private var seekMs = 0L
    private var volAcc = 0f
    private var fast = false
    private var resizeIdx = 0
    private val hideHud = Runnable { hud.visibility = View.GONE }

    private fun t(k: String) = tr(this, k)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun lastKind(): String = prefs.getString("lastKind", "v") ?: "v"
    private fun backMode(): Int = prefs.getInt("backmode", 1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        migrateDefaults(this)
        audio = getSystemService(AUDIO_SERVICE) as AudioManager

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        playerView = PlayerView(this).apply {
            useController = true
            controllerShowTimeoutMs = 3000
        }
        root.addView(playerView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        styleControls()

        peek = ImageView(this).apply {
            setBackgroundColor(Color.BLACK); scaleType = ImageView.ScaleType.FIT_CENTER; visibility = View.GONE
        }
        root.addView(peek, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        hud = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 22f
            setBackgroundColor(0x99000000.toInt()); setPadding(40, 20, 40, 20)
            gravity = Gravity.CENTER; visibility = View.GONE
        }
        root.addView(hud, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        reelCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; visibility = View.GONE
        }
        favBtn = reelBtn("heart") { toggleFav() }
        reelCol.addView(reelBtn("add") { showAddToPlaylist() })
        reelCol.addView(favBtn)
        reelCol.addView(reelBtn("share") { shareCur() })
        root.addView(reelCol, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.BOTTOM).apply {
            setMargins(0, 0, dp(10), dp(170))
        })

        topIcons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; visibility = View.GONE }
        lockBtn = topIconBtn("unlock") { toggleScreenLock(true) }
        rotBtn = topIconBtn("rotate") { toggleManualRotation() }
        topFav = topIconBtn("heart") { toggleFav() }
        val reelSwitch = ReelSwitch(this, reel())
        reelToggle = reelSwitch
        topIcons.addView(TextView(this).apply { text = t("reel_short"); setTextColor(Color.WHITE); textSize = 13f; maxLines = 1; isAllCaps = true; setTypeface(typeface, android.graphics.Typeface.BOLD) })
        reelSwitch.contentDescription = t("reel_mode")
        reelSwitch.setOnClickListener {
            val on = !reel()
            prefs.edit().putBoolean("reel", on).apply()
            reelSwitch.set(on)
            resetReel()
            applyReel()
            preloadFrames()
            show(t("reel_mode") + if (on) " ✓" else " ✕")
        }
        topIcons.gravity = Gravity.CENTER_VERTICAL
        topIcons.addView(reelSwitch, LinearLayout.LayoutParams(dp(52), dp(40)).apply { leftMargin = dp(6); rightMargin = dp(4) })
        topIcons.addView(topFav)
        topIcons.addView(topIconBtn("info") { showInfo() })
        topIcons.addView(topIconBtn("more") { showFileMenu() })
        root.addView(topIcons, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.TOP).apply {
            setMargins(0, dp(6), dp(6), 0)
        })

        unlockOverlayBtn = TextView(this).apply {
            text = Ic.icon("lock")
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x99000000.toInt())
            }
            visibility = View.GONE
            setOnClickListener { toggleScreenLock(false) }
        }
        root.addView(unlockOverlayBtn, FrameLayout.LayoutParams(dp(52), dp(52), Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = dp(14)
        })

        // Older builds saved the rotate button as a permanent setting
        if (!prefs.getBoolean("rot_fixed", false)) {
            val e = prefs.edit().putBoolean("rot_fixed", true)
            if (prefs.getInt("rot", 0) == 2) e.putInt("rot", 1)
            e.apply()
        }
        // Portrait is the default; Auto rotate can still be chosen in Settings
        if (!prefs.getBoolean("rot_portrait", false)) {
            val e = prefs.edit().putBoolean("rot_portrait", true)
            if (prefs.getInt("rot", 0) == 0) e.putInt("rot", 1)
            e.apply()
        }
        resizeIdx = prefs.getInt("resize", 0).coerceIn(0, 5)
        val icon = topIconBtn("aspect") {}
        aspectBtn = icon
        icon.setOnClickListener { cycleAspect() }
        icon.setOnLongClickListener { showAspectMenu(); true }
        var inside = false
        try {
            val basic = findV("exo_basic_controls") as? ViewGroup
            if (basic != null) {
                listOf(lockBtn, rotBtn, icon).forEachIndexed { i, b ->
                    b.setPadding(0, 0, 0, 0)
                    basic.addView(b, i, LinearLayout.LayoutParams(dp(46), dp(46)).apply { gravity = Gravity.CENTER_VERTICAL })
                }
                (findV("exo_settings") as? android.widget.ImageView)?.setImageDrawable(Ic.drawable(resources, "settings"))
                inside = true
            }
        } catch (_: Exception) {
        }
        if (!inside) {
            topIcons.addView(lockBtn, 0)
            topIcons.addView(rotBtn, 1)
            root.addView(icon, FrameLayout.LayoutParams(dp(38), dp(38), Gravity.BOTTOM or Gravity.END).apply {
                setMargins(0, 0, dp(52), -dp(3))
            })
        }
        applyResize()
        if (!inside) aspectBtn.visibility = if (playerView.isControllerFullyVisible) View.VISIBLE else View.GONE
        playerView.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v ->
            if (screenLocked) {
                playerView.hideController()
                return@ControllerVisibilityListener
            }
            if (!inside) aspectBtn.visibility = if (v == View.VISIBLE) View.VISIBLE else View.GONE
            topIcons.visibility = if (v == View.VISIBLE && !isPipNow()) View.VISIBLE else View.GONE
        })

        setContentView(root)
        applyPlayerRotation()
        applyBrightness(this)
        setupGestures()
        backCb = installBack(this) { handleBack() }

        if (savedInstanceState == null) {
            val ext = uriFromIntent(intent)
            if (ext != null) {
                tryPersist(ext); pendingUri = ext; external = true
            } else if (intent.getBooleanExtra("fromNotif", false)) {
                // nothing
            } else if (intent.getBooleanExtra("fromHolder", false)) {
                pendingHolder = true
            } else if (prefs.getInt("startup", 0) == 1 || prefs.getBoolean("resumePl", false)) {
                resumeOnStart = true
            } else {
                openGallery(lastKind(), true)
            }
        }
    }

    private fun toggleScreenLock(lock: Boolean) {
        screenLocked = lock
        if (lock) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
            playerView.hideController()
            topIcons.visibility = View.GONE
            reelCol.visibility = View.GONE
            unlockOverlayBtn.visibility = View.VISIBLE
            show(t("locked"))
        } else {
            unlockOverlayBtn.visibility = View.GONE
            applyPlayerRotation()
            playerView.showController()
            topIcons.visibility = if (!isPipNow()) View.VISIBLE else View.GONE
            applyReel()
            show(t("unlocked"))
        }
    }

    private var manualRot = 0
    private var reelToggle: ReelSwitch? = null

    private fun resetManualRotation() {
        if (manualRot == 0) return
        manualRot = 0
        applyPlayerRotation()
    }

    private fun applyPlayerRotation() {
        when (manualRot) {
            1 -> requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            2 -> requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> applyRotation(this)
        }
    }

    private fun toggleManualRotation() {
        val landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        manualRot = if (landscape) 1 else 2
        applyPlayerRotation()
        show(t(if (manualRot == 2) "rot_landscape" else "rot_portrait"))
    }

    private fun applyZoom() {
        val frame = findV("exo_content_frame") ?: return
        frame.scaleX = zoomScale
        frame.scaleY = zoomScale
    }

    private fun resetZoom() {
        zoomScale = 1f
        applyZoom()
    }

    override fun onDestroy() {
        frameLoader.shutdownNow()
        main.removeCallbacksAndMessages(null)
        uninstallBack(this, backCb)
        backCb = null
        unregPipRecv()
        PipState.active = false
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        applyBrightness(this)
        if (screenLocked) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED else applyPlayerRotation()
        applyReel()
    }

    private fun reel(): Boolean = prefs.getBoolean("reel", false)

    private fun reelBtn(label: String, action: () -> Unit): TextView = TextView(this).apply {
        text = Ic.icon(label); textSize = 22f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x66000000) }
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { topMargin = dp(10) }
    }

    private fun applyReel() {
        val r = reel()
        reelToggle?.set(r)
        playerView.setShowNextButton(!r)
        playerView.setShowPreviousButton(!r)
        playerView.setShowRewindButton(!r)
        playerView.setShowFastForwardButton(!r)
        val pip = Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode
        reelCol.visibility = if (r && !pip && !screenLocked) View.VISIBLE else View.GONE
        topFav.visibility = if (r) View.GONE else View.VISIBLE
        refreshFav()
    }

    private fun isPipNow() = Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode

    private fun topIconBtn(label: String, action: () -> Unit): TextView = TextView(this).apply {
        text = Ic.icon(label); textSize = 22f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        setShadowLayer(6f, 0f, 0f, Color.BLACK); setPadding(dp(10), dp(8), dp(10), dp(8))
        setOnClickListener { action() }
    }

    private fun fmtTime(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) String.format("%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
        else String.format("%d:%02d", s / 60, s % 60)
    }

    private fun showInfo() {
        val c = controller ?: return
        val mi = c.currentMediaItem ?: return
        val uri = mi.localConfiguration?.uri ?: return
        var name = (mi.mediaMetadata.title ?: "").toString()
        var size = -1L
        var folder: String? = null
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { q ->
                if (q.moveToFirst()) {
                    q.getString(0)?.let { name = it }
                    size = q.getLong(1)
                }
            }
        } catch (_: Exception) {
        }
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.RELATIVE_PATH), null, null, null)?.use { q ->
                    if (q.moveToFirst()) folder = q.getString(0)
                }
            } catch (_: Exception) {
            }
        }
        val sb = StringBuilder()
        sb.append(t("i_name")).append(": ").append(name.ifEmpty { "-" }).append("\n\n")
        if (size >= 0) sb.append(t("i_size")).append(": ").append(Formatter.formatFileSize(this, size)).append("\n\n")
        if (c.duration > 0) sb.append(t("i_dur")).append(": ").append(fmtTime(c.duration)).append("\n\n")
        val vs = c.videoSize
        if (vs.width > 0 && vs.height > 0) sb.append(t("i_res")).append(": ").append("${vs.width} × ${vs.height}").append("\n\n")
        folder?.let { sb.append(t("i_folder")).append(": ").append(it).append("\n") }
        AlertDialog.Builder(this).setTitle(t("info")).setMessage(sb.toString().trim()).setPositiveButton(t("ok"), null).show()
    }

    private fun curEntry(): PEntry? {
        val mi = controller?.currentMediaItem ?: return null
        val u = mi.localConfiguration?.uri?.toString() ?: return null
        val title = (mi.mediaMetadata.title ?: "").toString().ifEmpty {
            Uri.parse(u).lastPathSegment?.substringAfterLast('/') ?: "file"
        }
        return PEntry(u, title, u.contains("/audio/") || u.contains("audio%3A"))
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()

    private fun refreshFav() {
        val e = curEntry()
        val isFav = e != null && Playlists.get(this, favName).any { it.uri == e.uri }
        val ic = Ic.icon("heart", if (isFav) 0xFFFF3B5C.toInt() else Color.WHITE, filled = isFav)
        favBtn.text = ic; topFav.text = ic
    }

    private fun toggleFav() {
        val e = curEntry() ?: return
        if (!Playlists.names(this).contains(favName)) Playlists.create(this, favName)
        val i = Playlists.get(this, favName).indexOfFirst { it.uri == e.uri }
        if (i >= 0) { Playlists.removeAt(this, favName, i); toast(t("fav_removed")) }
        else { Playlists.add(this, favName, listOf(e)); toast(t("fav_added")) }
        refreshFav()
    }

    private fun addToPlaylist(name: String, e: PEntry) {
        val n = Playlists.add(this, name, listOf(e))
        toast((if (n > 0) t("pl_added") else t("pl_has")) + " " + name)
    }

    private fun showAddToPlaylist() {
        val e = curEntry() ?: return
        val names = Playlists.names(this)
        val items = names.toTypedArray() + ("+ " + t("new_pl"))
        AlertDialog.Builder(this).setTitle(t("add_to_pl")).setItems(items) { _, w ->
            if (w < names.size) addToPlaylist(names[w], e) else askNewPlaylistAndAdd(e)
        }.show()
    }

    private fun askNewPlaylistAndAdd(e: PEntry) {
        val et = EditText(this).apply { setSingleLine(true) }
        val box = LinearLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(et, LinearLayout.LayoutParams(-1, -2)) }
        AlertDialog.Builder(this).setTitle(t("new_pl")).setView(box)
            .setPositiveButton(t("ok")) { _, _ ->
                val n = et.text.toString().trim()
                if (n.isEmpty()) return@setPositiveButton
                if (!Playlists.names(this).contains(n) && !Playlists.create(this, n)) {
                    toast(t("exists")); return@setPositiveButton
                }
                addToPlaylist(n, e)
            }.setNegativeButton(t("cancel"), null).show()
    }

    private fun shareCur() {
        val e = curEntry() ?: return
        try {
            val i = Intent(Intent.ACTION_SEND).apply {
                type = if (e.aud) "audio/*" else "video/*"
                putExtra(Intent.EXTRA_STREAM, Uri.parse(e.uri))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(i, t("share")))
        } catch (_: Exception) {
        }
    }

    private fun neighbourUri(next: Boolean): Uri? {
        val c = controller ?: return null
        if (c.mediaItemCount == 0) return null
        var i = if (next) c.nextMediaItemIndex else c.previousMediaItemIndex
        if (i < 0) { if (!next) return null; i = 0 }
        return c.getMediaItemAt(i).localConfiguration?.uri
    }

    private fun preloadFrames() {
        if (!reel() || frameLoader.isShutdown) return
        val wanted = listOfNotNull(neighbourUri(true), neighbourUri(false))
        frames.keys.retainAll(wanted.map { it.toString() }.toSet())
        for (u in wanted) {
            if (frames.containsKey(u.toString())) continue
            frameLoader.execute {
                val r = android.media.MediaMetadataRetriever()
                var bmp: Bitmap? = null
                try {
                    r.setDataSource(applicationContext, u)
                    bmp = r.getFrameAtTime(0L)?.let { f ->
                        val k = 1280f / maxOf(f.width, f.height)
                        if (k < 1f) Bitmap.createScaledBitmap(f, (f.width * k).toInt(), (f.height * k).toInt(), true) else f
                    }
                } catch (_: Exception) {
                } finally {
                    try { r.release() } catch (_: Exception) {}
                }
                bmp?.let { b -> main.post { frames[u.toString()] = b } }
            }
        }
    }

    private fun dragReel(y: Float) {
        playerView.translationY = y
        if (y == 0f) return
        val next = y < 0
        val uri = neighbourUri(next)
        if (uri == null) { peek.visibility = View.GONE; return }
        main.removeCallbacks(hidePeek)
        peek.setImageBitmap(frames[uri.toString()])
        peek.translationY = y + if (next) playerView.height.toFloat() else -playerView.height.toFloat()
        peek.visibility = View.VISIBLE
    }

    private fun resetReel() {
        main.removeCallbacks(hidePeek)
        playerView.animate().cancel(); peek.animate().cancel()
        playerView.translationY = 0f; peek.visibility = View.GONE; reelBusy = false
    }

    private fun finishReelSwipe(dy: Float, quick: Boolean) {
        val h = playerView.height.toFloat().coerceAtLeast(1f)
        val th = if (quick) dp(20).toFloat() else minOf(dp(56).toFloat(), h * 0.08f)
        val next = dy > th
        val prev = dy < -th
        val back = DecelerateInterpolator()
        if ((!next && !prev) || (prev && controller?.hasPreviousMediaItem() != true)) {
            if (prev) show(t("no_prev"))
            peek.animate().translationY(if (playerView.translationY < 0) h else -h).setDuration(150).setInterpolator(back).start()
            playerView.animate().translationY(0f).setDuration(150).setInterpolator(back)
                .withEndAction { peek.visibility = View.GONE }.start()
            return
        }
        reelBusy = true
        peek.animate().translationY(0f).setDuration(180).setInterpolator(back).start()
        playerView.animate().translationY(if (next) -h else h).setDuration(180).setInterpolator(back)
            .withEndAction {
                if (isFinishing || isDestroyed) { reelBusy = false; return@withEndAction }
                playerView.translationY = 0f
                reelStep(next)
                reelBusy = false
                main.postDelayed(hidePeek, 800L)
            }.start()
    }

    private fun reelStep(next: Boolean) {
        val c = controller ?: return
        if (next) {
            if (c.hasNextMediaItem()) c.seekToNextMediaItem() else c.seekTo(0, 0L)
            c.play()
        } else {
            if (c.hasPreviousMediaItem()) { c.seekToPreviousMediaItem(); c.play() }
            else show(t("no_prev"))
        }
    }

    private fun findV(name: String): View? {
        val id = resources.getIdentifier(name, "id", packageName)
        return if (id == 0) null else playerView.findViewById(id)
    }

    private fun setBottomMargin(v: View?, px: Int) {
        val lp = v?.layoutParams as? FrameLayout.LayoutParams ?: return
        if (lp.bottomMargin == px) return
        lp.bottomMargin = px; v.layoutParams = lp
    }

    private fun styleControls() {
        try {
            findV("exo_controls_background")?.setBackgroundColor(Color.TRANSPARENT)
            findV("exo_bottom_bar")?.background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x00000000, 0x88000000.toInt())
            )
            setBottomMargin(findV("exo_bottom_bar"), -dp(12))
            setBottomMargin(findV("exo_progress"), dp(20))
            val cc = findV("exo_center_controls")
            if (cc != null) {
                cc.scaleX = 0.8f; cc.scaleY = 0.8f
                (cc.layoutParams as? FrameLayout.LayoutParams)?.let {
                    it.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; cc.layoutParams = it
                }
                cc.addOnLayoutChangeListener { v, _, top, _, bottom, _, _, _, _ ->
                    if (v is ViewGroup) for (i in 0 until v.childCount) v.getChildAt(i).alpha = 0.6f
                    val parentH = (v.parent as? View)?.height ?: 0
                    val want = maxOf(parentH / 6, dp(80)) - (bottom - top) / 2
                    v.post { setBottomMargin(v, want) }
                }
            }
            liftSettingsPopup()
        } catch (_: Exception) {
        }
    }

    private fun liftSettingsPopup() {
        try {
            val id = resources.getIdentifier("exo_controller", "id", packageName)
            val ctrl = if (id == 0) null else playerView.findViewById<View>(id)
            if (ctrl is PlayerControlView) {
                val f = PlayerControlView::class.java.getDeclaredField("settingsWindowMargin")
                f.isAccessible = true
                f.setInt(ctrl, f.getInt(ctrl) + dp(56))
            }
        } catch (_: Throwable) {
        }
    }

    private fun isUr() = prefs.getString("lang", "en") == "ur"
    private fun aspectNames(): Array<String> =
        if (isUr()) arrayOf("بہترین فٹ", "اسکرین فٹ", "بھرنا", "16:9", "4:3", "درمیان (اصل سائز)")
        else arrayOf("Best fit", "Fit screen", "Fill", "16:9", "4:3", "Centre")

    private fun setFrameSize(frame: View, w: Int, h: Int) {
        val lp = frame.layoutParams as? FrameLayout.LayoutParams ?: return
        if (lp.width == w && lp.height == h) return
        lp.width = w; lp.height = h; lp.gravity = Gravity.CENTER; frame.layoutParams = lp
    }

    private fun applyForced() {
        val frame = findV("exo_content_frame") as? AspectRatioFrameLayout ?: return
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val vs = controller?.videoSize
        val hasSize = vs != null && vs.width > 0 && vs.height > 0
        when (resizeIdx) {
            3 -> { setFrameSize(frame, match, match); frame.setAspectRatio(16f / 9f) }
            4 -> { setFrameSize(frame, match, match); frame.setAspectRatio(4f / 3f) }
            5 -> if (vs != null && hasSize) {
                val w = (vs.width * vs.pixelWidthHeightRatio).toInt().coerceAtLeast(1)
                val h = vs.height
                setFrameSize(frame, w, h); frame.setAspectRatio(w.toFloat() / h)
            }
            else -> {
                setFrameSize(frame, match, match)
                if (vs != null && hasSize) frame.setAspectRatio(vs.width * vs.pixelWidthHeightRatio / vs.height)
            }
        }
        applyZoom()
    }

    private fun applyResize() {
        playerView.resizeMode = when (resizeIdx) {
            1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        applyForced()
    }

    private fun showAspectHud() {
        val name = aspectNames()[resizeIdx]
        val hint = if (isUr()) "مزید آپشنز کے لیے دیر تک دبائیں" else "Long tap for more options"
        val sp = SpannableString("$name\n$hint")
        sp.setSpan(RelativeSizeSpan(1.4f), 0, name.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sp.setSpan(RelativeSizeSpan(0.55f), name.length, sp.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        hud.text = sp; hud.visibility = View.VISIBLE
        main.removeCallbacks(hideHud); main.postDelayed(hideHud, 1000)
    }

    private fun cycleAspect() {
        resetZoom()
        resizeIdx = (resizeIdx + 1) % aspectNames().size
        prefs.edit().putInt("resize", resizeIdx).apply()
        applyResize(); showAspectHud()
    }

    private fun showAspectMenu() {
        AlertDialog.Builder(this).setTitle(if (isUr()) "اسکرین کا سائز" else "Aspect ratio")
            .setSingleChoiceItems(aspectNames(), resizeIdx) { d, which ->
                d.dismiss(); resetZoom(); resizeIdx = which; prefs.edit().putInt("resize", resizeIdx).apply()
                applyResize(); showAspectHud()
            }.show()
    }

    @Suppress("DEPRECATION")
    private fun uriFromIntent(i: Intent?): Uri? = when (i?.action) {
        Intent.ACTION_VIEW -> i.data
        Intent.ACTION_SEND -> i.getParcelableExtra(Intent.EXTRA_STREAM)
        else -> null
    }

    private fun tryPersist(u: Uri) {
        try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
    }

    private fun askNotif() {
        if (notifAsked) return
        notifAsked = true
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    // File actions for the video that is playing
    private var fileTarget: Uri? = null
    private var fileFolder = ""
    private var pendingRemove: Uri? = null

    private fun currentUri(): Uri? = controller?.currentMediaItem?.localConfiguration?.uri

    private fun showFileMenu() {
        val u = currentUri() ?: return
        val id = u.lastPathSegment?.toLongOrNull()
        val inLibrary = u.authority == MediaStore.AUTHORITY && id != null
        val labels = if (inLibrary) arrayOf(t("share"), t("copy_to"), t("move_to"), t("delete")) else arrayOf(t("share"))
        AlertDialog.Builder(this).setItems(labels) { _, w ->
            when (w) {
                0 -> shareFile(u)
                1 -> chooseTarget(u, false)
                2 -> chooseTarget(u, true)
                3 -> deleteFile(u)
            }
        }.show()
    }

    private fun shareFile(u: Uri) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = contentResolver.getType(u) ?: "video/*"
            putExtra(Intent.EXTRA_STREAM, u)
            clipData = android.content.ClipData.newRawUri("", u)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try { startActivity(Intent.createChooser(send, t("share"))) } catch (_: Exception) {}
    }

    private fun isAudioUri(u: Uri) = u.pathSegments.contains("audio")

    private fun canWrite(): Boolean {
        if (Build.VERSION.SDK_INT >= 30) return true
        val p = android.Manifest.permission.WRITE_EXTERNAL_STORAGE
        if (checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED) return true
        requestPermissions(arrayOf(p), 9)
        return false
    }

    private fun deleteFile(u: Uri) {
        if (!canWrite()) return
        fileTarget = u
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                val request = MediaStore.createDeleteRequest(contentResolver, listOf(u))
                startIntentSenderForResult(request.intentSender, 301, null, 0, 0, 0)
            } catch (_: Exception) { show(t("failed_n")) }
            return
        }
        AlertDialog.Builder(this).setMessage("${t("delete")}?")
            .setPositiveButton(t("delete")) { _, _ ->
                val id = u.lastPathSegment!!.toLong()
                if (FileOps.delete(applicationContext, isAudioUri(u), listOf(id)) == 1) removeFromPlayer(u)
                else show(t("failed_n"))
            }
            .setNegativeButton(t("cancel"), null).show()
    }

    private fun chooseTarget(u: Uri, move: Boolean) {
        if ((Build.VERSION.SDK_INT < 29 || move) && !canWrite()) return
        val audio = isAudioUri(u)
        val folders = FileOps.folders(this, audio)
        val labels = arrayOf("+ " + t("new_folder")) + folders.map { it.trimEnd('/').removePrefix("/storage/emulated/0/") }.toTypedArray()
        AlertDialog.Builder(this).setTitle(t(if (move) "move_to" else "copy_to")).setItems(labels) { _, w ->
            if (w > 0) startFileTransfer(u, folders[w - 1], move)
            else {
                val input = android.widget.EditText(this).apply { setSingleLine(true) }
                AlertDialog.Builder(this).setTitle(t("new_folder")).setView(input)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        val name = input.text.toString().trim()
                        if (name.isNotEmpty()) startFileTransfer(u, FileOps.newFolder(audio, name), move)
                    }
                    .setNegativeButton(t("cancel"), null).show()
            }
        }.show()
    }

    private fun startFileTransfer(u: Uri, folder: String, move: Boolean) {
        if (move && Build.VERSION.SDK_INT >= 30) {
            fileTarget = u; fileFolder = folder
            try {
                val request = MediaStore.createWriteRequest(contentResolver, listOf(u))
                startIntentSenderForResult(request.intentSender, 302, null, 0, 0, 0)
            } catch (_: Exception) { show(t("failed_n")) }
            return
        }
        transferFile(u, folder, move)
    }

    private fun transferFile(u: Uri?, folder: String, move: Boolean) {
        val id = u?.lastPathSegment?.toLongOrNull() ?: return
        val audio = isAudioUri(u)
        show(t("wait"))
        Thread {
            val ok = FileOps.transfer(applicationContext, audio, listOf(id), folder, move) == 1
            main.post { if (!isFinishing && !isDestroyed) show(t(if (ok) "done_n" else "failed_n")) }
        }.start()
    }

    private fun removeFromPlayer(u: Uri?) {
        pendingRemove = u
        applyPendingRemove()
    }

    private fun applyPendingRemove() {
        val u = pendingRemove ?: return
        val c = controller ?: return
        pendingRemove = null
        for (i in c.mediaItemCount - 1 downTo 0) {
            if (c.getMediaItemAt(i).localConfiguration?.uri == u) c.removeMediaItem(i)
        }
        if (c.mediaItemCount == 0) {
            c.stop()
            openGallery(lastKind(), true)
        }
    }

    // 2) back from the player lands on the video that was playing
    private fun openGallery(kind: String, exitOnRoot: Boolean) {
        startActivityForResult(
            Intent(this, GalleryActivity::class.java).putExtra("kind", kind).putExtra("exitOnRoot", exitOnRoot)
                .putExtra("focus", currentUri()?.toString()).putExtra("shrink", true), 101
        )
    }

    private fun keepOn(on: Boolean) {
        val f = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (on) window.addFlags(f) else window.clearFlags(f)
    }

    override fun onNewIntent(intent: Intent) {
        resetManualRotation()
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("fromHolder", false)) {
            external = false
            if (controller != null) playFromHolder() else pendingHolder = true
            return
        }
        val u = uriFromIntent(intent)
        if (u != null) {
            tryPersist(u); external = true
            if (controller != null) playExternal(u) else pendingUri = u
        }
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val f = MediaController.Builder(this, token).buildAsync()
        controllerFuture = f
        f.addListener({
            if (f.isCancelled || controllerFuture !== f) return@addListener
            val c = try { f.get() } catch (_: Exception) { return@addListener }
            controller = c
            playerView.player = c
            main.post { applyPendingRemove() }
            val l = object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    keepOn(isPlaying)
                    updatePipParams()
                }
                override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                    resetZoom()
                    refreshFav()
                    preloadFrames()
                    if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) resetManualRotation()
                }
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM &&
                        prefs.getInt("end", 1) == 0 && c.hasNextMediaItem()
                    ) show("${t("next_in")} 1.2s")
                }
                override fun onVideoSizeChanged(videoSize: VideoSize) { applyForced(); playerView.post { applyForced() } }
                override fun onRenderedFirstFrame() {
                    applyForced()
                    if (!reelBusy && mode != 4) { main.removeCallbacks(hidePeek); peek.visibility = View.GONE }
                }
            }
            playerListener = l
            c.addListener(l)
            keepOn(c.isPlaying)
            val p = pendingUri
            if (pendingHolder) { pendingHolder = false; playFromHolder() }
            else if (p != null) { playExternal(p); pendingUri = null }
            else if (resumeOnStart) {
                resumeOnStart = false
                if (c.mediaItemCount == 0 && !restorePlayback(this, c, autoPlay = true)) openGallery(lastKind(), true)
            } else if (c.mediaItemCount == 0) {
                restorePlayback(this, c, autoPlay = false)
            }
        }, { r -> main.post(r) })
    }

    override fun onStop() {
        controller?.let { savePlayback(this, it) }
        val inPip = Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode
        if (inPip) {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            if (pm.isInteractive && !minimized) { controller?.pause(); PipState.active = false }
        } else PipState.active = false
        if (fast) { controller?.setPlaybackSpeed(1f); fast = false; hud.visibility = View.GONE }
        resetReel(); mode = 0; seekMs = 0
        controller?.let { c -> playerListener?.let { c.removeListener(it) } }
        playerListener = null
        playerView.player = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null; controller = null
        super.onStop()
    }

    private fun hasVideoPicture(): Boolean {
        val vs = controller?.videoSize
        return vs != null && vs.width > 0 && vs.height > 0
    }

    private fun openGalleryStandalone() {
        resetManualRotation()
        val i = Intent(this, GalleryActivity::class.java)
            .putExtra("kind", lastKind()).putExtra("standalone", true).putExtra("focus", currentUri()?.toString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { startActivity(i, android.app.ActivityOptions.makeCustomAnimation(this, 0, 0).toBundle()) }
        catch (_: Exception) { startActivity(i) }
    }

    private val actMin = "com.example.vplayer.PIP_MINIMIZE"
    private var minimized = false
    private var pipRecv: BroadcastReceiver? = null
    private val prio = listOf("pp", "next", "min")
    private val shownOrder = listOf("pp", "next", "min")

    private fun pipIcon(kind: String): Icon {
        val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 8f
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        fun tri(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
            val pa = android.graphics.Path().apply { moveTo(x1, y1); lineTo(x2, y2); lineTo(x3, y3); close() }
            cv.drawPath(pa, fill)
        }
        when (kind) {
            "play" -> tri(34f, 24f, 34f, 72f, 74f, 48f)
            "pause" -> { cv.drawRect(30f, 26f, 43f, 70f, fill); cv.drawRect(53f, 26f, 66f, 70f, fill) }
            "prev" -> { cv.drawRect(24f, 26f, 32f, 70f, fill); tri(72f, 26f, 72f, 70f, 36f, 48f) }
            "next" -> { cv.drawRect(64f, 26f, 72f, 70f, fill); tri(24f, 26f, 24f, 70f, 60f, 48f) }
            "rew" -> { tri(48f, 28f, 48f, 68f, 22f, 48f); tri(74f, 28f, 74f, 68f, 48f, 48f) }
            "fwd" -> { tri(22f, 28f, 22f, 68f, 48f, 48f); tri(48f, 28f, 48f, 68f, 74f, 48f) }
            else -> { cv.drawLine(28f, 34f, 48f, 54f, line); cv.drawLine(48f, 54f, 68f, 34f, line); cv.drawLine(28f, 72f, 68f, 72f, line) }
        }
        return Icon.createWithBitmap(bmp)
    }

    private fun pipActions(): List<RemoteAction> {
        if (Build.VERSION.SDK_INT < 26) return emptyList()
        val max = try { maxNumPictureInPictureActions } catch (_: Exception) { 3 }.coerceAtLeast(1)
        val picked = prio.take(max)
        val playing = controller?.isPlaying == true
        val out = ArrayList<RemoteAction>()
        for ((n, k) in shownOrder.withIndex()) {
            if (k !in picked) continue
            val ur = isUr()
            val title = when (k) {
                "pp" -> if (playing) (if (ur) "روکیں" else "Pause") else (if (ur) "چلائیں" else "Play")
                "prev" -> if (ur) "پچھلی" else "Previous"
                "next" -> if (ur) "اگلی" else "Next"
                "rew" -> if (ur) "10 سیکنڈ پیچھے" else "Back 10s"
                "fwd" -> if (ur) "10 سیکنڈ آگے" else "Forward 10s"
                else -> if (ur) "بیک گراؤنڈ" else "Background"
            }
            val pi = PendingIntent.getBroadcast(
                this, 10 + n, Intent(actMin).setPackage(packageName).putExtra("act", k),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            out.add(RemoteAction(pipIcon(if (k == "pp") (if (playing) "pause" else "play") else k), title, title, pi))
        }
        return out
    }

    private fun buildPipParams(): PictureInPictureParams {
        val b = PictureInPictureParams.Builder()
        val vs = controller?.videoSize
        if (vs != null && vs.width > 0 && vs.height > 0) {
            val ratio = (vs.width * vs.pixelWidthHeightRatio / vs.height).coerceIn(0.42f, 2.38f)
            b.setAspectRatio(Rational((ratio * 1000).toInt(), 1000))
        }
        b.setActions(pipActions())
        return b.build()
    }

    private fun updatePipParams() {
        if (Build.VERSION.SDK_INT < 26 || !isInPictureInPictureMode) return
        try { setPictureInPictureParams(buildPipParams()) } catch (_: Exception) {}
    }

    private fun regPipRecv() {
        if (pipRecv != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, i: Intent?) {
                val c = controller
                when (i?.getStringExtra("act")) {
                    "pp" -> c?.let { if (it.isPlaying) it.pause() else it.play() }
                    "prev" -> c?.let { if (it.hasPreviousMediaItem()) it.seekToPreviousMediaItem() else it.seekTo(0L); it.play() }
                    "next" -> c?.let { if (it.hasNextMediaItem()) it.seekToNextMediaItem(); it.play() }
                    "rew" -> c?.let { it.seekTo((it.currentPosition - 10000L).coerceAtLeast(0L)) }
                    "fwd" -> c?.let { val dur = if (it.duration > 0) it.duration else Long.MAX_VALUE; it.seekTo((it.currentPosition + 10000L).coerceAtMost(dur)) }
                    else -> { minimized = true; PipState.active = false; PipState.keepUntil = System.currentTimeMillis() + 8000; finishAndRemoveTask() }
                }
            }
        }
        pipRecv = r
        val f = IntentFilter(actMin)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(r, f)
    }

    private fun unregPipRecv() {
        pipRecv?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
        pipRecv = null
    }

    private fun enterPip(): Boolean {
        if (Build.VERSION.SDK_INT < 26) return false
        val c = controller ?: return false
        if (!c.isPlaying || !hasVideoPicture()) return false
        return try {
            val ok = enterPictureInPictureMode(buildPipParams())
            if (ok) PipState.active = true
            ok
        } catch (_: Exception) { false }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!screenLocked && backMode() == 1) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        PipState.active = isInPictureInPictureMode
        if (isInPictureInPictureMode) regPipRecv() else unregPipRecv()
        playerView.useController = !isInPictureInPictureMode && !screenLocked
        reelCol.visibility = if (reel() && !isInPictureInPictureMode && !screenLocked) View.VISIBLE else View.GONE
        if (isInPictureInPictureMode) { topIcons.visibility = View.GONE; hud.visibility = View.GONE; unlockOverlayBtn.visibility = View.GONE }
    }

    private fun handleBack() {
        if (screenLocked) return
        val m = backMode()
        if (m == 1 && enterPip()) { openGalleryStandalone(); return }
        if (m == 0) controller?.pause()
        if (external) { finish(); return }
        openGallery(lastKind(), true)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { handleBack() }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == 101) resetManualRotation()
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 301) {
            if (resultCode == RESULT_OK) removeFromPlayer(fileTarget)
            return
        }
        if (requestCode == 302) {
            if (resultCode == RESULT_OK) transferFile(fileTarget, fileFolder, true)
            return
        }
        if (requestCode == 101 && resultCode == RESULT_OK) {
            external = false
            val resumeSaved = data?.getBooleanExtra("resumeSaved", false) == true
            val c = controller
            if (resumeSaved) {
                if (c != null) {
                    if (c.mediaItemCount == 0) restorePlayback(this, c, autoPlay = true) else c.play()
                } else {
                    resumeOnStart = true
                }
                return
            }
            if (c != null) playFromHolder() else pendingHolder = true
        }
    }

    private fun play(uri: Uri) {
        resetZoom(); askNotif()
        prefs.edit().putBoolean("resumePl", false).apply()
        val start = getVideoPos(this, uri.toString())
        controller?.run {
            setMediaItem(makeItem(uri.toString(), null), start); prepare(); play()
            savePlayback(this@MainActivity, this)
        }
    }

    private class Sib(val uris: List<String>, val names: List<String>, val index: Int)

    private fun playExternal(uri: Uri) {
        val sib = try { findSiblings(uri) } catch (_: Exception) { null }
        if (sib == null || sib.uris.size < 2) { play(uri); return }
        val c = controller ?: return
        resetZoom(); askNotif()
        prefs.edit().putBoolean("resumePl", false).apply()
        val items = sib.uris.mapIndexed { i, s -> makeItem(s, sib.names.getOrNull(i)) }
        c.setMediaItems(items, sib.index, getVideoPos(this, sib.uris[sib.index]))
        c.prepare(); c.play()
        savePlayback(this, c)
    }

    private fun findSiblings(u: Uri): Sib? {
        val s = u.toString()
        val order = if (s.contains("/audio/")) listOf(true, false) else listOf(false, true)
        for (isAud in order) {
            val base = if (isAud) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val id = idOf(u, base, isAud); if (id < 0) continue
            val sel = bucketSelection(base, id) ?: continue
            val sort = if (isAud) MediaStore.MediaColumns.DISPLAY_NAME + " ASC" else MediaStore.MediaColumns.DATE_ADDED + " DESC"
            val uris = ArrayList<String>(); val names = ArrayList<String>(); var idx = -1
            contentResolver.query(base, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME), sel.first, sel.second, sort)?.use { c ->
                while (c.moveToNext()) {
                    val rid = c.getLong(0); if (rid == id) idx = uris.size
                    uris.add(ContentUris.withAppendedId(base, rid).toString())
                    names.add((c.getString(1) ?: "").substringBeforeLast('.'))
                }
            }
            if (idx >= 0) return Sib(uris, names, idx)
        }
        return null
    }

    private fun idOf(u: Uri, base: Uri, isAud: Boolean): Long {
        if (u.authority == "media") u.lastPathSegment?.toLongOrNull()?.let { return it }
        if (u.authority == "com.android.providers.media.documents") {
            val doc = u.lastPathSegment ?: ""
            val want = if (isAud) "audio:" else "video:"
            if (doc.startsWith(want)) return doc.substringAfter(':').toLongOrNull() ?: -1L
        }
        var name: String? = null; var size = -1L
        try {
            contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) { name = c.getString(0); size = c.getLong(1) }
            }
        } catch (_: Exception) {}
        val n = name ?: return -1L
        contentResolver.query(base, arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.SIZE}=?", arrayOf(n, size.toString()), null)?.use { c ->
            if (c.moveToFirst()) return c.getLong(0)
        }
        return -1L
    }

    @Suppress("DEPRECATION")
    private fun bucketSelection(base: Uri, id: Long): Pair<String, Array<String>>? {
        if (Build.VERSION.SDK_INT >= 29) {
            contentResolver.query(base, arrayOf(MediaStore.MediaColumns.BUCKET_ID), "${MediaStore.MediaColumns._ID}=?", arrayOf(id.toString()), null)?.use { c ->
                if (c.moveToFirst()) return Pair("${MediaStore.MediaColumns.BUCKET_ID}=?", arrayOf(c.getString(0)))
            }
        } else {
            contentResolver.query(base, arrayOf(MediaStore.MediaColumns.DATA), "${MediaStore.MediaColumns._ID}=?", arrayOf(id.toString()), null)?.use { c ->
                if (c.moveToFirst()) {
                    val dir = (c.getString(0) ?: "").substringBeforeLast('/')
                    val d = MediaStore.MediaColumns.DATA
                    return Pair("$d LIKE ? AND $d NOT LIKE ?", arrayOf("$dir/%", "$dir/%/%"))
                }
            }
        }
        return null
    }

    private fun playFromHolder() {
        val c = controller ?: return
        val u = PlaylistHolder.uris
        if (u.isEmpty()) {
            if (c.mediaItemCount == 0) restorePlayback(this, c, autoPlay = true) else c.play()
            return
        }
        resetZoom(); askNotif()
        val items = u.mapIndexed { i, s -> makeItem(s, PlaylistHolder.names.getOrNull(i)) }
        val idx = PlaylistHolder.index.coerceIn(0, items.size - 1)
        c.setMediaItems(items, idx, getVideoPos(this, u[idx]))
        c.prepare(); c.play()
        savePlayback(this, c)
        PlaylistHolder.uris = emptyList(); PlaylistHolder.names = emptyList()
    }

    private fun show(msg: String) {
        hud.text = msg; hud.visibility = View.VISIBLE
        main.removeCallbacks(hideHud); main.postDelayed(hideHud, 800)
    }

    private fun setupGestures() {
        val scaleDet = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (screenLocked) return false
                zoomScale = (zoomScale * detector.scaleFactor).coerceIn(1f, 4f)
                applyZoom()
                show("${(zoomScale * 100).toInt()}%")
                return true
            }
        })
        val det = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                if (screenLocked || reelBusy) return false
                mode = 0; seekMs = 0; volAcc = 0f; swipeY = 0f; preloadFrames(); return true
            }
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (screenLocked) return true
                if (playerView.isControllerFullyVisible) playerView.hideController() else playerView.showController()
                return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (screenLocked) return true
                if (zoomScale > 1.05f) {
                    resetZoom()
                    show("100%")
                    return true
                }
                val c = controller ?: return true
                if (c.isPlaying) { c.pause(); playerView.showController() }
                else { if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition(); c.play() }
                return true
            }
            override fun onLongPress(e: MotionEvent) {
                if (screenLocked) return
                val c = controller ?: return
                if (!c.isPlaying || reelBusy) return
                fast = true; c.setPlaybackSpeed(2f)
                main.removeCallbacks(hideHud); hud.text = "2x"; hud.visibility = View.VISIBLE
            }
            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                if (screenLocked || e1 == null || fast || reelBusy) return false
                val w = playerView.width.toFloat().coerceAtLeast(1f)
                val h = playerView.height.toFloat().coerceAtLeast(1f)
                if (mode == 0) {
                    mode = if (abs(dx) > abs(dy)) 3 else if (reel()) 4 else if (e1.x < w / 2) 1 else 2
                }
                when (mode) {
                    1 -> {
                        val lp = window.attributes
                        val cur = if (lp.screenBrightness < 0) sysBrightness(this@MainActivity) else lp.screenBrightness
                        val nv = (cur + dy / h * 1.2f).coerceIn(0.01f, 1f)
                        lp.screenBrightness = nv; window.attributes = lp
                        if (prefs.getInt("bright", 0) == 1) prefs.edit().putFloat("bval", nv).apply()
                        show("${t("brightness")}: ${(nv * 100).toInt()}%")
                    }
                    2 -> {
                        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        volAcc += dy / h * max * 1.5f
                        val steps = volAcc.toInt()
                        if (steps != 0) {
                            val v = (audio.getStreamVolume(AudioManager.STREAM_MUSIC) + steps).coerceIn(0, max)
                            audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0); volAcc -= steps
                        }
                        show("${t("volume")}: ${audio.getStreamVolume(AudioManager.STREAM_MUSIC)}/$max")
                    }
                    4 -> { swipeY += dy; dragReel(-swipeY) }
                    3 -> {
                        seekMs += (-dx * 60).toLong()
                        val sign = if (seekMs >= 0) "+" else "-"
                        show("$sign${abs(seekMs) / 1000}s")
                    }
                }
                return true
            }
        })
        playerView.setOnTouchListener { _, e ->
            if (screenLocked) {
                if (e.action == MotionEvent.ACTION_UP) {
                    unlockOverlayBtn.visibility = if (unlockOverlayBtn.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                }
                return@setOnTouchListener true
            }
            if (reelBusy && e.action != MotionEvent.ACTION_UP && e.action != MotionEvent.ACTION_CANCEL) return@setOnTouchListener true
            scaleDet.onTouchEvent(e)
            if (!scaleDet.isInProgress) {
                // The view moves with the finger, so measure the swipe in screen position
                val ev = MotionEvent.obtain(e)
                ev.offsetLocation(0f, playerView.translationY)
                det.onTouchEvent(ev)
                ev.recycle()
            }
            if (e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL) {
                if (fast) { controller?.setPlaybackSpeed(1f); fast = false; hud.visibility = View.GONE }
                if (mode == 3 && seekMs != 0L) {
                    controller?.let { c ->
                        val dur = if (c.duration > 0) c.duration else Long.MAX_VALUE
                        c.seekTo((c.currentPosition + seekMs).coerceIn(0, dur))
                    }
                }
                if (mode == 4 && !reelBusy) finishReelSwipe(swipeY, e.eventTime - e.downTime < 300)
                mode = 0; seekMs = 0; swipeY = 0f
            }
            true
        }
    }
}
