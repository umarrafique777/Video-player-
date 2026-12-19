package com.example.vplayer

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.abs

class MainActivity : Activity() {

    private lateinit var playerView: PlayerView
    private lateinit var hud: TextView
    private lateinit var audio: AudioManager
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var pendingUri: Uri? = null
    private var pendingHolder = false
    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("vp", MODE_PRIVATE) }

    private var rotMode = 0
    private val rotNames = arrayOf("Auto rotate", "Portrait", "Landscape")

    // ===== NAYA: video khatam hone par options =====
    private val endNames = arrayOf(
        "Agli video khud chale",
        "Ruk jaye (pause)",
        "Wahi video dobara chale"
    )
    // ===== NAYA khatam =====

    private var mode = 0
    private var seekMs = 0L
    private var volAcc = 0f
    private val hideHud = Runnable { hud.visibility = View.GONE }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun mkBtn(label: String, action: () -> Unit): Button {
        val b = Button(this)
        b.text = label
        b.setAllCaps(false)
        b.textSize = 13f
        b.minWidth = 0
        b.minimumWidth = 0
        b.setPadding(dp(10), 0, dp(10), 0)
        b.setOnClickListener { action() }
        return b
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        audio = getSystemService(AUDIO_SERVICE) as AudioManager

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        playerView = PlayerView(this).apply {
            useController = true
            controllerShowTimeoutMs = 3000
        }
        root.addView(playerView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        hud = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 22f
            setBackgroundColor(0x99000000.toInt()); setPadding(40, 20, 40, 20)
            visibility = View.GONE
        }
        root.addView(hud, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.addView(mkBtn("Gallery") { openGallery(false) })
        bar.addView(mkBtn("Audio") { openGallery(true) })
        bar.addView(mkBtn("⚙") { openSettings() })
        bar.addView(mkBtn("File") { pickFile() })
        root.addView(bar, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))
        setContentView(root)

        rotMode = prefs.getInt("rot", 0)
        applyRotation()
        setupGestures()

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)

        uriFromIntent(intent)?.let { tryPersist(it); pendingUri = it }
    }

    @Suppress("DEPRECATION")
    private fun uriFromIntent(i: Intent?): Uri? {
        if (i == null) return null
        return when (i.action) {
            Intent.ACTION_VIEW -> i.data
            Intent.ACTION_SEND -> i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            else -> null
        }
    }

    private fun tryPersist(u: Uri) {
        try {
            contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {}
    }

    private fun openGallery(audioMode: Boolean) {
        startActivityForResult(
            Intent(this, GalleryActivity::class.java).putExtra("audio", audioMode), 101
        )
    }

    private fun openSettings() {
        val grid = prefs.getBoolean("grid", false)
        val end = prefs.getInt("end", 0)
        val items = arrayOf(
            "Rotation: " + rotNames[rotMode],
            "Gallery view: " + (if (grid) "Grid" else "List"),
            "Video khatam hone par: " + endNames[end]   // NAYA
        )
        AlertDialog.Builder(this)
            .setTitle("Settings")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> chooseRotation()
                    1 -> chooseView()
                    2 -> chooseEnd()   // NAYA
                }
            }
            .setNegativeButton("Band karein", null)
            .show()
    }

    // ===== NAYA: video khatam hone par ka dialog =====
    private fun chooseEnd() {
        AlertDialog.Builder(this)
            .setTitle("Video khatam hone par")
            .setSingleChoiceItems(endNames, prefs.getInt("end", 0)) { d, which ->
                prefs.edit().putInt("end", which).apply()
                d.dismiss()
            }
            .show()
    }
    // ===== NAYA khatam =====

    private fun chooseRotation() {
        AlertDialog.Builder(this)
            .setTitle("Rotation")
            .setSingleChoiceItems(rotNames, rotMode) { d, which ->
                rotMode = which
                prefs.edit().putInt("rot", rotMode).apply()
                applyRotation()
                d.dismiss()
            }
            .show()
    }

    private fun chooseView() {
        val cur = if (prefs.getBoolean("grid", false)) 1 else 0
        AlertDialog.Builder(this)
            .setTitle("Gallery view")
            .setSingleChoiceItems(arrayOf("List", "Grid"), cur) { d, which ->
                prefs.edit().putBoolean("grid", which == 1).apply()
                d.dismiss()
            }
            .show()
    }

    private fun applyRotation() {
        requestedOrientation = when (rotMode) {
            1 -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            2 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }
    }

    private fun keepOn(on: Boolean) {
        val f = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (on) window.addFlags(f) else window.clearFlags(f)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        uriFromIntent(intent)?.let {
            tryPersist(it)
            if (controller != null) play(it) else pendingUri = it
        }
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val f = MediaController.Builder(this, token).buildAsync()
        controllerFuture = f
        f.addListener({
            val c = f.get()
            controller = c
            playerView.player = c
            c.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) { keepOn(isPlaying) }
            })
            keepOn(c.isPlaying)
            val p = pendingUri
            if (pendingHolder) {
                pendingHolder = false
                playFromHolder()
            } else if (p != null) {
                play(p); pendingUri = null
            } else if (c.mediaItemCount == 0) {
                restorePlayback(this, c)
            }
        }, { r -> main.post(r) })
    }

    override fun onStop() {
        playerView.player = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onStop()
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

        if (requestCode == 101 && resultCode == RESULT_OK) {
            if (controller != null) playFromHolder() else pendingHolder = true
        }

        if (requestCode == 100 && resultCode == RESULT_OK && data?.data != null) {
            val u = data.data!!
            tryPersist(u)
            if (controller != null) play(u) else pendingUri = u
        }
    }

    private fun play(uri: Uri) {
        controller?.run {
            setMediaItem(makeItem(uri.toString(), null))
            prepare(); play()
        }
    }

    private fun playFromHolder() {
        val c = controller ?: return
        val u = PlaylistHolder.uris
        if (u.isEmpty()) return
        val items = u.mapIndexed { i, s -> makeItem(s, PlaylistHolder.names.getOrNull(i)) }
        c.setMediaItems(items, PlaylistHolder.index.coerceIn(0, items.size - 1), 0L)
        c.prepare()
        c.play()
        PlaylistHolder.uris = emptyList()
        PlaylistHolder.names = emptyList()
    }

    private fun show(msg: String) {
        hud.text = msg; hud.visibility = View.VISIBLE
        main.removeCallbacks(hideHud); main.postDelayed(hideHud, 800)
    }

    private fun setupGestures() {
        val det = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean { mode = 0; seekMs = 0; volAcc = 0f; return true }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (playerView.isControllerFullyVisible) playerView.hideController() else playerView.showController()
                return true
            }

            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                if (e1 == null) return false
                val w = playerView.width.toFloat(); val h = playerView.height.toFloat()
                if (mode == 0) {
                    mode = if (abs(dx) > abs(dy)) 3 else if (e1.x < w / 2) 1 else 2
                }
                when (mode) {
                    1 -> {
                        val lp = window.attributes
                        val cur = if (lp.screenBrightness < 0) 0.5f else lp.screenBrightness
                        lp.screenBrightness = (cur + dy / h * 1.2f).coerceIn(0.01f, 1f)
                        window.attributes = lp
                        show("Brightness: ${(lp.screenBrightness * 100).toInt()}%")
                    }
                    2 -> {
                        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        volAcc += dy / h * max * 1.5f
                        val steps = volAcc.toInt()
                        if (steps != 0) {
                            val v = (audio.getStreamVolume(AudioManager.STREAM_MUSIC) + steps).coerceIn(0, max)
                            audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
                            volAcc -= steps
                        }
                        show("Volume: ${audio.getStreamVolume(AudioManager.STREAM_MUSIC)}/$max")
                    }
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
            det.onTouchEvent(e)
            if (e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL) {
                if (mode == 3 && seekMs != 0L) {
                    controller?.let { c ->
                        val dur = if (c.duration > 0) c.duration else Long.MAX_VALUE
                        c.seekTo((c.currentPosition + seekMs).coerceIn(0, dur))
                    }
                }
                mode = 0; seekMs = 0
            }
            true
        }
    }
}
