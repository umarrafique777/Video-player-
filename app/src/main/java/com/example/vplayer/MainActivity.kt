package com.example.vplayer

import android.Manifest
import android.app.Activity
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
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.abs

class MainActivity : Activity() {

    private lateinit var playerView: PlayerView
    private lateinit var hud: TextView
    private lateinit var rotateBtn: Button
    private lateinit var audio: AudioManager
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var pendingUri: Uri? = null
    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("vp", MODE_PRIVATE) }

    private var rotMode = 0
    private val rotNames = arrayOf("Auto", "Portrait", "Landscape")

    private var mode = 0
    private var seekMs = 0L
    private var volAcc = 0f
    private val hideHud = Runnable { hud.visibility = View.GONE }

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

        val pick = Button(this).apply {
            text = "Video chunen"
            setOnClickListener { pickFile() }
        }
        rotateBtn = Button(this).apply {
            setOnClickListener {
                rotMode = (rotMode + 1) % 3
                prefs.edit().putInt("rot", rotMode).apply()
                applyRotation()
            }
        }

        // ===== NAYA (1): Gallery button =====
        val galleryBtn = Button(this).apply {
            text = "Gallery"
            setOnClickListener {
                startActivityForResult(Intent(this@MainActivity, GalleryActivity::class.java), 101)
            }
        }
        // ===== NAYA (1) khatam =====

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(galleryBtn)   // <-- NAYA: ye line add hui hai
            addView(rotateBtn)
            addView(pick)
        }
        root.addView(bar, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))
        setContentView(root)

        rotMode = prefs.getInt("rot", 0)
        applyRotation()
        setupGestures()

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)

        if (intent?.action == Intent.ACTION_VIEW) pendingUri = intent.data
    }

    private fun applyRotation() {
        requestedOrientation = when (rotMode) {
            1 -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            2 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }
        rotateBtn.text = "Rotate: " + rotNames[rotMode]
    }

    private fun keepOn(on: Boolean) {
        val f = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (on) window.addFlags(f) else window.clearFlags(f)
    }

    private fun saveState() {
        controller?.let { c ->
            val u = c.currentMediaItem?.localConfiguration?.uri
            if (u != null) {
                prefs.edit().putString("uri", u.toString())
                    .putLong("pos", c.currentPosition).apply()
            }
        }
    }

    private fun restoreLast(c: MediaController) {
        val s = prefs.getString("uri", null) ?: return
        val pos = prefs.getLong("pos", 0L)
        try {
            c.setMediaItem(MediaItem.fromUri(Uri.parse(s)), pos)
            c.prepare()
            c.play()
        } catch (_: Exception) {}
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_VIEW && intent.data != null) play(intent.data!!)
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
            if (p != null) {
                play(p); pendingUri = null
            } else if (c.mediaItemCount == 0) {
                restoreLast(c)
            }
        }, { r -> main.post(r) })
    }

    override fun onStop() {
        saveState()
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

        // ===== NAYA (2): Gallery se chuni hui video =====
        if (requestCode == 101 && resultCode == RESULT_OK && data?.data != null) {
            val g = data.data!!
            if (controller != null) play(g) else pendingUri = g
        }
        // ===== NAYA (2) khatam =====

        if (requestCode == 100 && resultCode == RESULT_OK && data?.data != null) {
            val u = data.data!!
            try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            if (controller != null) play(u) else pendingUri = u
        }
    }

    private fun play(uri: Uri) {
        controller?.run {
            setMediaItem(MediaItem.fromUri(uri))
            prepare(); play()
        }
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
