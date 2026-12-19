package com.example.vplayer

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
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
    private lateinit var bar: LinearLayout
    private lateinit var audio: AudioManager
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var pendingUri: Uri? = null
    private var pendingHolder = false
    private var external = false
    private var resumeOnStart = false
    private var notifAsked = false
    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("vp", MODE_PRIVATE) }

    private var mode = 0
    private var seekMs = 0L
    private var volAcc = 0f
    private val hideHud = Runnable { hud.visibility = View.GONE }
    private val hideBar = Runnable {
        if (controller?.isPlaying == true) bar.visibility = View.GONE
    }

    // Buttons neeche se kitni oopar hon (dp). Video ki seek-bar se na takraye is liye 100.
    private val barBottomDp = 100

    private fun t(k: String) = tr(this, k)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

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

        // Buttons ab NEECHE hain
        bar = buildBar(
            this,
            onVideo = { openGallery(false, false) },
            onAudio = { openGallery(true, false) },
            onSettings = { openSettings() },
            onFile = { pickFile() }
        )
        val blp = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        blp.setMargins(0, 0, 0, dp(barBottomDp))
        root.addView(bar, blp)
        setContentView(root)

        applyRotation(this)
        applyBrightness(this)
        setupGestures()
        installBack(this) { handleBack() }

        if (savedInstanceState == null) {
            val ext = uriFromIntent(intent)
            if (ext != null) {
                tryPersist(ext)
                pendingUri = ext
                external = true
            } else if (prefs.getInt("startup", 0) == 1) {
                resumeOnStart = true
            } else {
                openGallery(prefs.getString("lastKind", "v") == "a", true)
            }
        }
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

    // Notification ki ijazat pehli dafa video chalne par poochi jati hai,
    // taake gallery ki ijazat ke saath takrao na ho.
    private fun askNotif() {
        if (notifAsked) return
        notifAsked = true
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    private fun openGallery(audioMode: Boolean, exitOnRoot: Boolean) {
        startActivityForResult(
            Intent(this, GalleryActivity::class.java)
                .putExtra("audio", audioMode)
                .putExtra("exitOnRoot", exitOnRoot),
            101
        )
    }

    private fun openSettings() {
        showSettingsDialog(this) { k ->
            when (k) {
                "rot" -> applyRotation(this)
                "bright" -> applyBrightness(this)
                "lang" -> recreate()
            }
        }
    }

    private fun keepOn(on: Boolean) {
        val f = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (on) window.addFlags(f) else window.clearFlags(f)
    }

    private fun showUi() {
        playerView.showController()
        bar.visibility = View.VISIBLE
        main.removeCallbacks(hideBar)
        if (controller?.isPlaying == true) main.postDelayed(hideBar, 3000)
    }

    private fun hideUi() {
        playerView.hideController()
        bar.visibility = View.GONE
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        uriFromIntent(intent)?.let {
            tryPersist(it)
            external = true
            if (controller != null) play(it) else pendingUri = it
        }
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val f = MediaController.Builder(this, token).buildAsync()
        controllerFuture = f
        f.addListener({
            // Agar Activity itni jaldi band/peeche chali gayi ke controller ban hi nahi paya
            // (gallery foran khulne par aisa hota hai), to yahan crash hota tha. Ab ye check hai.
            if (f.isCancelled || controllerFuture !== f) return@addListener
            val c = try {
                f.get()
            } catch (_: Exception) {
                return@addListener
            }
            controller = c
            playerView.player = c
            c.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    keepOn(isPlaying)
                    main.removeCallbacks(hideBar)
                    if (isPlaying) main.postDelayed(hideBar, 3000)
                    else bar.visibility = View.VISIBLE
                }
            })
            keepOn(c.isPlaying)
            val p = pendingUri
            if (pendingHolder) {
                pendingHolder = false
                playFromHolder()
            } else if (p != null) {
                play(p); pendingUri = null
            } else if (resumeOnStart) {
                resumeOnStart = false
                if (c.mediaItemCount == 0 && !restorePlayback(this, c)) {
                    openGallery(prefs.getString("lastKind", "v") == "a", true)
                }
            }
        }, { r -> main.post(r) })
    }

    override fun onStop() {
        playerView.player = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        super.onStop()
    }

    // Player se back: video ruk jaye aur gallery khule
    private fun handleBack() {
        controller?.pause()
        if (external) {
            finish()
            return
        }
        openGallery(prefs.getString("lastKind", "v") == "a", true)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        handleBack()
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
            external = false
            if (controller != null) playFromHolder() else pendingHolder = true
        }

        if (requestCode == 100 && resultCode == RESULT_OK && data?.data != null) {
            val u = data.data!!
            tryPersist(u)
            external = false
            if (controller != null) play(u) else pendingUri = u
        }
    }

    private fun play(uri: Uri) {
        askNotif()
        val start = getVideoPos(this, uri.toString())   // pichli dafa jahan chhoda tha
        controller?.run {
            setMediaItem(makeItem(uri.toString(), null), start)
            prepare(); play()
        }
    }

    private fun playFromHolder() {
        val c = controller ?: return
        val u = PlaylistHolder.uris
        if (u.isEmpty()) return
        askNotif()
        val items = u.mapIndexed { i, s -> makeItem(s, PlaylistHolder.names.getOrNull(i)) }
        val idx = PlaylistHolder.index.coerceIn(0, items.size - 1)
        val start = getVideoPos(this, u[idx])           // pichli dafa jahan chhoda tha
        c.setMediaItems(items, idx, start)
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
                if (bar.visibility == View.VISIBLE && playerView.isControllerFullyVisible) hideUi() else showUi()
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
                        // Auto mode mein phone ki asli brightness se shuru karo, 50% se nahi
                        val cur = if (lp.screenBrightness < 0) sysBrightness(this@MainActivity) else lp.screenBrightness
                        val nv = (cur + dy / h * 1.2f).coerceIn(0.01f, 1f)
                        lp.screenBrightness = nv
                        window.attributes = lp
                        // Swipe karne par Manual mode ban jata hai. Wapis Auto Settings se hoga.
                        prefs.edit().putInt("bright", 1).putFloat("bval", nv).apply()
                        show(t("brightness") + ": ${(lp.screenBrightness * 100).toInt()}%")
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
                        show(t("volume") + ": ${audio.getStreamVolume(AudioManager.STREAM_MUSIC)}/$max")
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
