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
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.abs

class MainActivity : Activity() {

    private lateinit var playerView: PlayerView
    private lateinit var hud: TextView
    private lateinit var aspectBtn: Button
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
    private var fast = false          // true = dabaye rakhne par 2x speed chal rahi hai
    private var resizeIdx = 0         // 0 = Fit, 1 = Zoom (crop), 2 = Stretch
    private val hideHud = Runnable { hud.visibility = View.GONE }

    private fun t(k: String) = tr(this, k)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // Gallery kis qism ki khule: "v" video, "a" audio, "p" playlist
    private fun lastKind(): String = prefs.getString("lastKind", "v") ?: "v"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        audio = getSystemService(AUDIO_SERVICE) as AudioManager

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        playerView = PlayerView(this).apply {
            useController = true
            controllerShowTimeoutMs = 3000
        }
        root.addView(playerView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        // Player ke buttons chhote karke neeche karna, seek-bar ko neeche karna
        styleControls()

        hud = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 22f
            setBackgroundColor(0x99000000.toInt()); setPadding(40, 20, 40, 20)
            visibility = View.GONE
        }
        root.addView(hud, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        // Screen fit ka button (Fit / Zoom / Stretch): oopar daayen kone mein,
        // sirf tab nazar aata hai jab player ke buttons nazar aa rahe hon
        resizeIdx = prefs.getInt("resize", 0).coerceIn(0, 2)
        aspectBtn = mkBtn(this, aspectShort()) { cycleAspect() }
        val alp = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END)
        alp.setMargins(0, dp(8), dp(10), 0)
        root.addView(aspectBtn, alp)
        applyResize()
        aspectBtn.visibility = if (playerView.isControllerFullyVisible) View.VISIBLE else View.GONE
        playerView.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v ->
            aspectBtn.visibility = if (v == View.VISIBLE) View.VISIBLE else View.GONE
        })

        // Note: Gallery/Audio/Playlist/File buttons yahan (video ke upar) nahi hain.
        // Wo sirf home screen (GalleryActivity) par hain. Player se back dabane par home screen khulti hai.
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
            } else if (prefs.getInt("startup", 0) == 1 || prefs.getBoolean("resumePl", false)) {
                // Setting "Resume last video" ho, ya pichli dafa playlist chal rahi thi
                // to wahin se dobara shuru karo
                resumeOnStart = true
            } else {
                openGallery(lastKind(), true)
            }
        }
    }

    // ===================== Player ke buttons ka size aur jagah =====================
    // Yahan ke number badal kar size / jagah apni marzi se set kar sakte hain.

    private fun findV(name: String): View? {
        val id = resources.getIdentifier(name, "id", packageName)
        return if (id == 0) null else playerView.findViewById<View>(id)
    }

    private fun setBottomMargin(v: View?, px: Int) {
        if (v == null) return
        val lp = v.layoutParams as? FrameLayout.LayoutParams ?: return
        if (lp.bottomMargin == px) return
        lp.bottomMargin = px
        v.layoutParams = lp
    }

    private fun styleControls() {
        try {
            // 1) Neeche ki patti (waqt + settings gear): bilkul neeche (jitna bada number, utna neeche)
            setBottomMargin(findV("exo_bottom_bar"), -dp(12))

            // 2) Seek-bar (lambi line): neeche ki taraf. Chhota number = aur neeche.
            setBottomMargin(findV("exo_progress"), dp(20))

            // 3) Beech wale bade buttons (peeche, -5, play/pause, +15, aage):
            //    chhote karo (0.55 = 55%) aur neeche wali patti ki line mein le aao
            val cc = findV("exo_center_controls")
            if (cc != null) {
                cc.scaleX = 0.55f
                cc.scaleY = 0.55f
                val lp = cc.layoutParams as? FrameLayout.LayoutParams
                if (lp != null) {
                    lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    cc.layoutParams = lp
                }
                // Buttons ka beech neeche wali patti ke beech (neeche se 16dp) par rakho
                cc.addOnLayoutChangeListener { v, _, top, _, bottom, _, _, _, _ ->
                    val want = dp(16) - (bottom - top) / 2
                    v.post { setBottomMargin(v, want) }
                }
            }
        } catch (_: Exception) {
            // Agar player ki andar ki shakal alag ho to bas default dikhega, crash nahi hoga
        }
    }

    // ===================== Screen fit (Fit / Zoom / Stretch) =====================

    private fun isUr() = prefs.getString("lang", "en") == "ur"

    private fun aspectShort(): String {
        val n = if (isUr()) arrayOf("فٹ", "زوم", "بھرنا") else arrayOf("Fit", "Zoom", "Stretch")
        return "📐 " + n[resizeIdx]
    }

    private fun aspectLong(): String {
        val n = if (isUr()) arrayOf("اسکرین کے مطابق", "زوم (کنارے کٹیں گے)", "کھینچ کر بھریں")
        else arrayOf("Fit to screen", "Zoom (crops edges)", "Stretch to fill")
        return n[resizeIdx]
    }

    private fun applyResize() {
        playerView.resizeMode = when (resizeIdx) {
            1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        aspectBtn.text = aspectShort()
    }

    private fun cycleAspect() {
        resizeIdx = (resizeIdx + 1) % 3
        prefs.edit().putInt("resize", resizeIdx).apply()
        applyResize()
        show(aspectLong())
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
        } catch (_: Exception) {
        }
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

    private fun openGallery(kind: String, exitOnRoot: Boolean) {
        startActivityForResult(
            Intent(this, GalleryActivity::class.java)
                .putExtra("kind", kind)
                .putExtra("exitOnRoot", exitOnRoot),
            101
        )
    }

    private fun keepOn(on: Boolean) {
        val f = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (on) window.addFlags(f) else window.clearFlags(f)
    }

    private fun showUi() {
        playerView.showController()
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
                    openGallery(lastKind(), true)
                }
            }
        }, { r -> main.post(r) })
    }

    override fun onStop() {
        // Agar 2x speed chal rahi thi to normal kar do
        if (fast) {
            controller?.setPlaybackSpeed(1f)
            fast = false
            hud.visibility = View.GONE
        }
        playerView.player = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        super.onStop()
    }

    // Player se back: video ruk jaye aur home screen (gallery / playlist) khule
    private fun handleBack() {
        controller?.pause()
        if (external) {
            finish()
            return
        }
        openGallery(lastKind(), true)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        handleBack()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == 101 && resultCode == RESULT_OK) {
            external = false
            if (controller != null) playFromHolder() else pendingHolder = true
        }
    }

    // Akeli file chalana (external ya File button se)
    private fun play(uri: Uri) {
        askNotif()
        prefs.edit().putBoolean("resumePl", false).apply()
        val start = getVideoPos(this, uri.toString())   // pichli dafa jahan chhoda tha
        controller?.run {
            setMediaItem(makeItem(uri.toString(), null), start)
            prepare(); play()
        }
    }

    // Gallery ya playlist se poori list chalana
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

            // Screen par kahin bhi ek dafa dabayein: chal rahi ho to pause, ruki ho to play
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                val c = controller ?: return true
                if (c.isPlaying) {
                    c.pause()
                    showUi()
                } else {
                    if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition()
                    c.play()
                }
                return true
            }

            // Screen par kahin bhi dabaye rakhein: jab tak dabaya hai, 2x speed
            override fun onLongPress(e: MotionEvent) {
                val c = controller ?: return
                if (!c.isPlaying) return
                fast = true
                c.setPlaybackSpeed(2f)
                main.removeCallbacks(hideHud)
                hud.text = "⏩ 2x"
                hud.visibility = View.VISIBLE
            }

            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                if (e1 == null) return false
                if (fast) return true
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
                // Ungli hatate hi normal speed
                if (fast) {
                    controller?.setPlaybackSpeed(1f)
                    fast = false
                    hud.visibility = View.GONE
                }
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
