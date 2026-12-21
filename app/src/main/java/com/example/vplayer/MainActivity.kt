package com.example.vplayer

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.ContentUris
import android.content.Intent
import android.content.IntentFilter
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
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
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
    private var pendingUri: Uri? = null
    private var pendingHolder = false
    private var external = false
    private var resumeOnStart = false
    private var notifAsked = false
    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("vp", MODE_PRIVATE) }

    // ---- Reel (TikTok) mode ----
    private lateinit var reelCol: LinearLayout
    private lateinit var favBtn: TextView
    private lateinit var topIcons: LinearLayout     // oopar daayen: dil aur info
    private lateinit var topFav: TextView
    private var swipeY = 0f
    private var reelBusy = false      // slide animation chal rahi hai
    private val favName = "⭐ Favorites"

    private var mode = 0
    private var seekMs = 0L
    private var volAcc = 0f
    private var fast = false          // true = dabaye rakhne par 2x speed chal rahi hai
    private var resizeIdx = 0         // 0 Best fit, 1 Fit screen, 2 Fill, 3 16:9, 4 4:3, 5 Centre
    private val hideHud = Runnable { hud.visibility = View.GONE }

    private fun t(k: String) = tr(this, k)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // Gallery kis qism ki khule: "v" video, "a" audio, "p" playlist
    private fun lastKind(): String = prefs.getString("lastKind", "v") ?: "v"

    // Back dabane par kya ho: 0 band, 1 popup (PiP), 2 background mein chalti rahe
    private fun backMode(): Int = prefs.getInt("backmode", 2)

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

        // Player ke buttons chhote karke neeche karna, seek-bar ko neeche karna
        styleControls()

        hud = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 22f
            setBackgroundColor(0x99000000.toInt()); setPadding(40, 20, 40, 20)
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        root.addView(hud, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        // Reel mode ke buttons (right side): playlist mein add, favorite, share
        reelCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.GONE
        }
        favBtn = reelBtn("🤍") { toggleFav() }
        reelCol.addView(reelBtn("➕") { showAddToPlaylist() })
        reelCol.addView(favBtn)
        reelCol.addView(reelBtn("📤") { shareCur() })
        val rlp = FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.BOTTOM)
        rlp.setMargins(0, 0, dp(10), dp(170))   // neeche se oonchai yahan se badlein
        root.addView(reelCol, rlp)

        // Oopar daayen kone mein: dil (favorite) aur info. Player ke buttons ke saath aate/jate hain.
        topIcons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
        }
        topFav = topIconBtn("🤍") { toggleFav() }
        topIcons.addView(topFav)
        topIcons.addView(topIconBtn("ℹ️") { showInfo() })
        val tlp = FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.TOP)
        tlp.setMargins(0, dp(6), dp(6), 0)
        root.addView(topIcons, tlp)

        // Screen fit ka icon (VLC jaisa). Ek dafa dabayein = agla tareeqa.
        // Der tak dabayein = poori list.
        // Ye icon player ke apne neeche wale buttons (settings gear ke baayen) ke andar lagta hai,
        // is liye wo bilkul unhi ke saath aata aur jata hai.
        resizeIdx = prefs.getInt("resize", 0).coerceIn(0, 5)
        val icon = AspectIcon(this)
        aspectBtn = icon
        icon.setOnClickListener { cycleAspect() }
        icon.setOnLongClickListener { showAspectMenu(); true }
        var inside = false
        try {
            val basic = findV("exo_basic_controls") as? ViewGroup
            if (basic != null) {
                val ilp = LinearLayout.LayoutParams(dp(44), dp(44))
                ilp.gravity = Gravity.CENTER_VERTICAL
                basic.addView(icon, 0, ilp)
                inside = true
            }
        } catch (_: Exception) {
        }
        if (!inside) {
            // Agar player ki shakal alag ho to purane tareeqe se oopar chipka do
            val alp = FrameLayout.LayoutParams(dp(38), dp(38), Gravity.BOTTOM or Gravity.END)
            alp.setMargins(0, 0, dp(52), -dp(3))
            root.addView(icon, alp)
        }
        applyResize()
        if (!inside) aspectBtn.visibility = if (playerView.isControllerFullyVisible) View.VISIBLE else View.GONE
        playerView.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v ->
            if (!inside) aspectBtn.visibility = if (v == View.VISIBLE) View.VISIBLE else View.GONE
            topIcons.visibility = if (v == View.VISIBLE && !isPipNow()) View.VISIBLE else View.GONE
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
            } else if (intent.getBooleanExtra("fromNotif", false)) {
                // Notification se aaye: sirf chalta hua player dikhao, gallery na kholo
            } else if (intent.getBooleanExtra("fromHolder", false)) {
                // Alag gallery (popup ke dauran) se chuni hui file chalao
                pendingHolder = true
            } else if (prefs.getInt("startup", 0) == 1 || prefs.getBoolean("resumePl", false)) {
                // Setting "Resume last video" ho, ya pichli dafa playlist chal rahi thi
                // to wahin se dobara shuru karo
                resumeOnStart = true
            } else {
                openGallery(lastKind(), true)
            }
        }
    }

    override fun onDestroy() {
        unregPipRecv()
        PipState.active = false
        super.onDestroy()
    }

    // Gallery se wapis aane par brightness / rotation settings dobara lagao.
    // Auto mode mein ye phone ki apni brightness wapis la deta hai.
    override fun onResume() {
        super.onResume()
        applyBrightness(this)
        applyRotation(this)
        applyReel()
    }

    // ===================== Reel (TikTok) mode =====================

    private fun reel(): Boolean = prefs.getBoolean("reel", false)

    private fun reelBtn(label: String, action: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 22f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x66000000)
        }
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { topMargin = dp(10) }
    }

    // Reel mode ho to: next/previous/-5/+15 buttons chhupao aur right side ke buttons dikhao
    private fun applyReel() {
        val r = reel()
        playerView.setShowNextButton(!r)
        playerView.setShowPreviousButton(!r)
        playerView.setShowRewindButton(!r)
        playerView.setShowFastForwardButton(!r)
        val pip = Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode
        reelCol.visibility = if (r && !pip) View.VISIBLE else View.GONE
        topFav.visibility = if (r) View.GONE else View.VISIBLE   // reel mode mein dil side ke buttons mein hai
        refreshFav()
    }

    private fun isPipNow() = Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode

    private fun topIconBtn(label: String, action: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 22f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setShadowLayer(6f, 0f, 0f, Color.BLACK)
        setPadding(dp(10), dp(8), dp(10), dp(8))
        setOnClickListener { action() }
    }

    private fun fmtTime(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) String.format("%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
        else String.format("%d:%02d", s / 60, s % 60)
    }

    // Info: file ka naam, size, dauraniya, resolution, folder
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
        AlertDialog.Builder(this)
            .setTitle(t("info"))
            .setMessage(sb.toString().trim())
            .setPositiveButton(t("ok"), null)
            .show()
    }

    // Maujooda chalti file (playlist/favorite mein daalne ke liye)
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
        val ic = if (isFav) "❤️" else "🤍"
        favBtn.text = ic
        topFav.text = ic
    }

    private fun toggleFav() {
        val e = curEntry() ?: return
        if (!Playlists.names(this).contains(favName)) Playlists.create(this, favName)
        val i = Playlists.get(this, favName).indexOfFirst { it.uri == e.uri }
        if (i >= 0) {
            Playlists.removeAt(this, favName, i)
            toast(t("fav_removed"))
        } else {
            Playlists.add(this, favName, listOf(e))
            toast(t("fav_added"))
        }
        refreshFav()
    }

    private fun addToPlaylist(name: String, e: PEntry) {
        val n = Playlists.add(this, name, listOf(e))
        toast((if (n > 0) t("pl_added") else t("pl_has")) + " " + name)
    }

    private fun showAddToPlaylist() {
        val e = curEntry() ?: return
        val names = Playlists.names(this)
        val items = names.toTypedArray() + ("➕ " + t("new_pl"))
        AlertDialog.Builder(this)
            .setTitle(t("add_to_pl"))
            .setItems(items) { _, w ->
                if (w < names.size) addToPlaylist(names[w], e) else askNewPlaylistAndAdd(e)
            }
            .show()
    }

    private fun askNewPlaylistAndAdd(e: PEntry) {
        val et = EditText(this)
        et.setSingleLine(true)
        val box = LinearLayout(this)
        box.setPadding(dp(20), dp(8), dp(20), 0)
        box.addView(et, LinearLayout.LayoutParams(-1, -2))
        AlertDialog.Builder(this)
            .setTitle(t("new_pl"))
            .setView(box)
            .setPositiveButton(t("ok")) { _, _ ->
                val n = et.text.toString().trim()
                if (n.isEmpty()) return@setPositiveButton
                if (!Playlists.names(this).contains(n) && !Playlists.create(this, n)) {
                    toast(t("exists"))
                    return@setPositiveButton
                }
                addToPlaylist(n, e)
            }
            .setNegativeButton(t("cancel"), null)
            .show()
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

    // Swipe chhodne par: kaafi kheenchi ho to purani video bahar jati hai aur nayi doosri taraf se aati hai,
    // warna video wapis apni jagah par aa jati hai. (Oopar swipe = agli, neeche swipe = pichli)
    private fun finishReelSwipe(dy: Float) {
        val th = playerView.height * 0.12f
        val h = playerView.height.toFloat()
        val next = dy > th
        val prev = dy < -th
        val back = DecelerateInterpolator()
        if (!next && !prev) {
            playerView.animate().translationY(0f).setDuration(150).setInterpolator(back).start()
            return
        }
        if (prev && controller?.hasPreviousMediaItem() != true) {
            playerView.animate().translationY(0f).setDuration(180).setInterpolator(back).start()
            show(t("no_prev"))
            return
        }
        val outY = if (next) -h else h
        reelBusy = true
        playerView.animate().translationY(outY).setDuration(170).setInterpolator(AccelerateInterpolator())
            .withEndAction {
                reelStep(next)
                playerView.translationY = -outY
                playerView.animate().translationY(0f).setDuration(260).setInterpolator(back)
                    .withEndAction { reelBusy = false }.start()
            }.start()
    }

    // Oopar swipe = agli file (aakhir mein ho to shuru se), neeche swipe = pichli file
    private fun reelStep(next: Boolean) {
        val c = controller ?: return
        if (next) {
            if (c.hasNextMediaItem()) c.seekToNextMediaItem() else c.seekTo(0, 0L)
            c.play()
        } else {
            if (c.hasPreviousMediaItem()) {
                c.seekToPreviousMediaItem()
                c.play()
            } else show(t("no_prev"))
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
            // 0) Kali parat hatao: buttons aate hi poori screen par jo aadhi kali parat aati thi
            //    (ye brightness kam hone jaisa lagta tha). Ab sirf neeche ki patti par halka saya hai.
            findV("exo_controls_background")?.setBackgroundColor(Color.TRANSPARENT)
            findV("exo_bottom_bar")?.background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x00000000, 0x88000000.toInt())
            )

            // 1) Neeche ki patti (waqt + settings gear): bilkul neeche (jitna bada number, utna neeche)
            setBottomMargin(findV("exo_bottom_bar"), -dp(12))

            // 2) Seek-bar (lambi line): neeche ki taraf. Chhota number = aur neeche.
            setBottomMargin(findV("exo_progress"), dp(20))

            // 3) Beech wale buttons (peeche, -5, play/pause, +15, aage):
            //    thode bade (0.8 = 80%), halke (opacity 0.6), aur screen ke neeche wale
            //    teesre hisse mein (seek-bar ke oopar)
            val cc = findV("exo_center_controls")
            if (cc != null) {
                cc.scaleX = 0.8f
                cc.scaleY = 0.8f
                val lp = cc.layoutParams as? FrameLayout.LayoutParams
                if (lp != null) {
                    lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    cc.layoutParams = lp
                }
                cc.addOnLayoutChangeListener { v, _, top, _, bottom, _, _, _, _ ->
                    // Har button ki opacity kam (poore group ki nahi, kyunki player usay khud badalta hai)
                    if (v is ViewGroup) {
                        for (i in 0 until v.childCount) v.getChildAt(i).alpha = 0.6f
                    }
                    // Neeche ke teesre hisse ka beech = screen ki oonchai ka 1/6 (kam az kam 80dp,
                    // taake landscape mein seek-bar se na takraye)
                    val parentH = (v.parent as? View)?.height ?: 0
                    val centerFromBottom = maxOf(parentH / 6, dp(80))
                    val want = centerFromBottom - (bottom - top) / 2
                    v.post { setBottomMargin(v, want) }
                }
            }

            // 4) Settings (gear) ka popup (Speed / Audio) neeche wali patti se oopar khule,
            //    us par charhe nahi
            liftSettingsPopup()
        } catch (_: Exception) {
            // Agar player ki andar ki shakal alag ho to bas default dikhega, crash nahi hoga
        }
    }

    // Player ka andar ka "settingsWindowMargin" thoda barha kar popup oopar uthate hain.
    // Agar player ki library mein ye naam na mile to kuch nahi hota (popup pehle jaisa khulta hai).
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

    // ===================== Screen fit (Fit / Zoom / Stretch) =====================

    private fun isUr() = prefs.getString("lang", "en") == "ur"

    private fun aspectNames(): Array<String> =
        if (isUr()) arrayOf("بہترین فٹ", "اسکرین فٹ", "بھرنا", "16:9", "4:3", "درمیان (اصل سائز)")
        else arrayOf("Best fit", "Fit screen", "Fill", "16:9", "4:3", "Centre")

    private fun aspectLong(): String = aspectNames()[resizeIdx]

    private fun setFrameSize(frame: View, w: Int, h: Int) {
        val lp = frame.layoutParams as? FrameLayout.LayoutParams ?: return
        if (lp.width == w && lp.height == h) return
        lp.width = w
        lp.height = h
        lp.gravity = Gravity.CENTER
        frame.layoutParams = lp
    }

    // 16:9, 4:3 aur Centre ke liye video ke dikhne ki shakal yahan zabardasti set hoti hai.
    // Ye har naye video / video size badalne par dobara chalta hai.
    private fun applyForced() {
        val frame = findV("exo_content_frame") as? AspectRatioFrameLayout ?: return
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val vs = controller?.videoSize
        val hasSize = vs != null && vs.width > 0 && vs.height > 0
        when (resizeIdx) {
            3 -> {
                setFrameSize(frame, match, match)
                frame.setAspectRatio(16f / 9f)
            }
            4 -> {
                setFrameSize(frame, match, match)
                frame.setAspectRatio(4f / 3f)
            }
            5 -> if (vs != null && hasSize) {
                // Asli size (bina bada chhota kiye) screen ke beech mein
                val w = (vs.width * vs.pixelWidthHeightRatio).toInt().coerceAtLeast(1)
                val h = vs.height
                setFrameSize(frame, w, h)
                frame.setAspectRatio(w.toFloat() / h)
            }
            else -> {
                setFrameSize(frame, match, match)
                // Video ka apna ratio wapis
                if (vs != null && hasSize) {
                    frame.setAspectRatio(vs.width * vs.pixelWidthHeightRatio / vs.height)
                }
            }
        }
    }

    private fun applyResize() {
        playerView.resizeMode = when (resizeIdx) {
            1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM    // Fit screen (screen bhar jaye, kinare kat sakte hain)
            2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL    // Fill (kheench kar bhar de)
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT  // Best fit, aur 16:9 / 4:3 / Centre ka base
        }
        applyForced()
    }

    // Beech mein bada naam + neeche chhota "Long tap for more options"
    private fun showAspectHud() {
        val name = aspectLong()
        val hint = if (isUr()) "مزید آپشنز کے لیے دیر تک دبائیں" else "Long tap for more options"
        val sp = SpannableString(name + "\n" + hint)
        sp.setSpan(RelativeSizeSpan(1.4f), 0, name.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sp.setSpan(RelativeSizeSpan(0.55f), name.length, sp.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        hud.text = sp
        hud.visibility = View.VISIBLE
        main.removeCallbacks(hideHud)
        main.postDelayed(hideHud, 1000)
    }

    private fun cycleAspect() {
        resizeIdx = (resizeIdx + 1) % aspectNames().size
        prefs.edit().putInt("resize", resizeIdx).apply()
        applyResize()
        showAspectHud()
    }

    // Der tak dabane par poori list
    private fun showAspectMenu() {
        AlertDialog.Builder(this)
            .setTitle(if (isUr()) "اسکرین کا سائز" else "Aspect ratio")
            .setSingleChoiceItems(aspectNames(), resizeIdx) { d, which ->
                d.dismiss()
                resizeIdx = which
                prefs.edit().putInt("resize", resizeIdx).apply()
                applyResize()
                showAspectHud()
            }
            .show()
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

    private fun hideUi() {
        playerView.hideController()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Popup ke dauran alag gallery se nayi file chuni gayi
        if (intent.getBooleanExtra("fromHolder", false)) {
            external = false
            if (controller != null) playFromHolder() else pendingHolder = true
            return
        }
        val u = uriFromIntent(intent)
        if (u != null) {
            tryPersist(u)
            external = true
            if (controller != null) playExternal(u) else pendingUri = u
            return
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
                    updatePipParams()
                }

                override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                    refreshFav()
                }

                // Naya video / video ka size badle to 16:9, 4:3, Centre dobara lagao
                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    applyForced()
                    playerView.post { applyForced() }
                }

                override fun onRenderedFirstFrame() {
                    applyForced()
                }
            })
            keepOn(c.isPlaying)
            val p = pendingUri
            if (pendingHolder) {
                pendingHolder = false
                playFromHolder()
            } else if (p != null) {
                playExternal(p); pendingUri = null
            } else if (resumeOnStart) {
                resumeOnStart = false
                if (c.mediaItemCount == 0 && !restorePlayback(this, c)) {
                    openGallery(lastKind(), true)
                }
            }
        }, { r -> main.post(r) })
    }

    override fun onStop() {
        // Agar popup (PiP) ko user ne X dabakar band kiya to video bhi ruk jaye
        val inPip = Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode
        if (inPip) {
            // Screen on hai aur popup ka X dabaya gaya = video band.
            // Screen (power button se) band hui ho to popup wali video chalti rehni chahiye.
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            if (pm.isInteractive && !minimized) {
                controller?.pause()
                PipState.active = false
            }
        } else {
            PipState.active = false
        }
        // Agar 2x speed chal rahi thi to normal kar do
        if (fast) {
            controller?.setPlaybackSpeed(1f)
            fast = false
            hud.visibility = View.GONE
        }
        playerView.animate().cancel()
        playerView.translationY = 0f
        reelBusy = false
        playerView.player = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        super.onStop()
    }

    // ===================== Back dabana: band / popup / background =====================

    private fun hasVideoPicture(): Boolean {
        val vs = controller?.videoSize
        return vs != null && vs.width > 0 && vs.height > 0
    }

    // Gallery alag task mein kholo (jis folder se video chalayi thi), popup uske oopar chalta rahe
    private fun openGalleryStandalone() {
        val i = Intent(this, GalleryActivity::class.java)
            .putExtra("kind", lastKind())
            .putExtra("standalone", true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Bina animation, taake ghumne wala jhatka / home screen ki jhalak kam se kam ho
        try {
            startActivity(i, android.app.ActivityOptions.makeCustomAnimation(this, 0, 0).toBundle())
        } catch (_: Exception) {
            startActivity(i)
        }
    }

    private val actMin = "com.example.vplayer.PIP_MINIMIZE"
    private var minimized = false
    private var pipRecv: BroadcastReceiver? = null

    // ===== Popup ke buttons =====
    // Android phone par aam taur par sirf 3 buttons ki ijazat deta hai (kuch phones par ziyada).
    // Neeche ki list mein buttons TARJEEH (priority) ki tarteeb mein hain: jitni ijazat ho utne
    // shuru ke buttons lagte hain. Tarteeb badalni ho to "prio" list ke naam aage peeche karein.
    // Naam: pp = play/pause, prev = pichli, next = agli, min = minimize (background),
    private val prio = listOf("pp", "next", "min")
    private val shownOrder = listOf("pp", "next", "min")

    private fun pipIcon(kind: String): Icon {
        val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 8f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        fun tri(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
            val pa = android.graphics.Path()
            pa.moveTo(x1, y1); pa.lineTo(x2, y2); pa.lineTo(x3, y3); pa.close()
            cv.drawPath(pa, fill)
        }
        when (kind) {
            "play" -> tri(34f, 24f, 34f, 72f, 74f, 48f)
            "pause" -> {
                cv.drawRect(30f, 26f, 43f, 70f, fill)
                cv.drawRect(53f, 26f, 66f, 70f, fill)
            }
            "prev" -> {
                cv.drawRect(24f, 26f, 32f, 70f, fill)
                tri(72f, 26f, 72f, 70f, 36f, 48f)
            }
            "next" -> {
                cv.drawRect(64f, 26f, 72f, 70f, fill)
                tri(24f, 26f, 24f, 70f, 60f, 48f)
            }
            "rew" -> {
                tri(48f, 28f, 48f, 68f, 22f, 48f)
                tri(74f, 28f, 74f, 68f, 48f, 48f)
            }
            "fwd" -> {
                tri(22f, 28f, 22f, 68f, 48f, 48f)
                tri(48f, 28f, 48f, 68f, 74f, 48f)
            }
            else -> {   // min: neeche ka nishan aur patti
                cv.drawLine(28f, 34f, 48f, 54f, line)
                cv.drawLine(48f, 54f, 68f, 34f, line)
                cv.drawLine(28f, 72f, 68f, 72f, line)
            }
        }
        return Icon.createWithBitmap(bmp)
    }

    private fun pipActions(): List<RemoteAction> {
        if (Build.VERSION.SDK_INT < 26) return emptyList()
        val max = try {
            maxNumPictureInPictureActions
        } catch (_: Exception) {
            3
        }.coerceAtLeast(1)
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
            val icon = pipIcon(if (k == "pp") (if (playing) "pause" else "play") else k)
            val pi = PendingIntent.getBroadcast(
                this, 10 + n, Intent(actMin).setPackage(packageName).putExtra("act", k),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            out.add(RemoteAction(icon, title, title, pi))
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

    // Play/pause badalne par popup ke button ka nishan bhi badle
    private fun updatePipParams() {
        if (Build.VERSION.SDK_INT < 26 || !isInPictureInPictureMode) return
        try {
            setPictureInPictureParams(buildPipParams())
        } catch (_: Exception) {
        }
    }

    private fun regPipRecv() {
        if (pipRecv != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, i: Intent?) {
                val c = controller
                when (i?.getStringExtra("act")) {
                    "pp" -> c?.let { if (it.isPlaying) it.pause() else it.play() }
                    "prev" -> c?.let {
                        if (it.hasPreviousMediaItem()) it.seekToPreviousMediaItem() else it.seekTo(0L)
                        it.play()
                    }
                    "next" -> c?.let {
                        if (it.hasNextMediaItem()) it.seekToNextMediaItem()
                        it.play()
                    }
                    "rew" -> c?.let { it.seekTo((it.currentPosition - 10000L).coerceAtLeast(0L)) }
                    "fwd" -> c?.let {
                        val dur = if (it.duration > 0) it.duration else Long.MAX_VALUE
                        it.seekTo((it.currentPosition + 10000L).coerceAtMost(dur))
                    }
                    else -> {
                        // minimize: popup band, video background mein chalti rahe
                        minimized = true
                        PipState.active = false
                        PipState.keepUntil = System.currentTimeMillis() + 8000
                        finishAndRemoveTask()
                    }
                }
            }
        }
        pipRecv = r
        val f = IntentFilter(actMin)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(r, f)
    }

    private fun unregPipRecv() {
        pipRecv?.let {
            try {
                unregisterReceiver(it)
            } catch (_: Exception) {
            }
        }
        pipRecv = null
    }

    // Popup (Picture-in-Picture) mein jao. Kamyab ho to true.
    // Sirf tab jab video chal rahi ho aur uski tasveer ho (audio ke liye popup bekar hai).
    private fun enterPip(): Boolean {
        if (Build.VERSION.SDK_INT < 26) return false
        val c = controller ?: return false
        if (!c.isPlaying || !hasVideoPicture()) return false
        return try {
            val params = buildPipParams()
            val ok = enterPictureInPictureMode(params)
            if (ok) PipState.active = true
            ok
        } catch (_: Exception) {
            false   // Manifest mein supportsPictureInPicture na ho to yahan aayega
        }
    }

    // Home dabane par bhi (agar setting "popup" hai) video popup mein chali jaye
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (backMode() == 1) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        PipState.active = isInPictureInPictureMode
        if (isInPictureInPictureMode) regPipRecv() else unregPipRecv()
        // Popup mein player ke buttons nahi dikhane
        playerView.useController = !isInPictureInPictureMode
        reelCol.visibility = if (reel() && !isInPictureInPictureMode) View.VISIBLE else View.GONE
        if (isInPictureInPictureMode) topIcons.visibility = View.GONE
        if (isInPictureInPictureMode) hud.visibility = View.GONE
    }

    // Player se back:
    //  0 = video ruk jaye aur gallery khule
    //  1 = popup mein chale (na ho sake to background jaisa)
    //  2 = background mein chalti rahe aur gallery khule (doosri file chun sakte hain)
    private fun handleBack() {
        val m = backMode()
        if (m == 1 && enterPip()) {
            // Popup banate hi gallery foran samne lao (callback ka intezar nahi)
            openGalleryStandalone()
            return
        }
        if (m == 0) controller?.pause()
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

    // ===== Share / "Open with" se aayi video: uska poora folder queue mein daalo =====

    private class Sib(val uris: List<String>, val names: List<String>, val index: Int)

    private fun playExternal(uri: Uri) {
        val sib = try {
            findSiblings(uri)
        } catch (_: Exception) {
            null
        }
        if (sib == null || sib.uris.size < 2) {
            play(uri)   // folder na mile ya sirf ek file ho to pehle jaisa
            return
        }
        val c = controller ?: return
        askNotif()
        prefs.edit().putBoolean("resumePl", false).apply()
        val items = sib.uris.mapIndexed { i, s -> makeItem(s, sib.names.getOrNull(i)) }
        val start = getVideoPos(this, sib.uris[sib.index])
        c.setMediaItems(items, sib.index, start)
        c.prepare()
        c.play()
    }

    // Jo file share hui, uska MediaStore mein id dhoondo, phir usi folder ki saari files do
    private fun findSiblings(u: Uri): Sib? {
        val s = u.toString()
        val order = if (s.contains("/audio/")) listOf(true, false) else listOf(false, true)
        for (isAud in order) {
            val base = if (isAud) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val id = idOf(u, base, isAud)
            if (id < 0) continue
            val sel = bucketSelection(base, id) ?: continue
            val sort = if (isAud) MediaStore.MediaColumns.DISPLAY_NAME + " ASC"
            else MediaStore.MediaColumns.DATE_ADDED + " DESC"   // gallery jaisi tarteeb
            val uris = ArrayList<String>()
            val names = ArrayList<String>()
            var idx = -1
            contentResolver.query(
                base,
                arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
                sel.first, sel.second, sort
            )?.use { c ->
                while (c.moveToNext()) {
                    val rid = c.getLong(0)
                    if (rid == id) idx = uris.size
                    uris.add(ContentUris.withAppendedId(base, rid).toString())
                    names.add((c.getString(1) ?: "").substringBeforeLast('.'))
                }
            }
            if (idx >= 0) return Sib(uris, names, idx)
        }
        return null
    }

    // Share hui file ka MediaStore id: seedha URI se, ya (doosri apps ke URI ho to) naam + size se
    private fun idOf(u: Uri, base: Uri, isAud: Boolean): Long {
        if (u.authority == "media") {
            val last = u.lastPathSegment?.toLongOrNull()
            if (last != null) return last
        }
        if (u.authority == "com.android.providers.media.documents") {
            val doc = u.lastPathSegment ?: ""
            val want = if (isAud) "audio:" else "video:"
            if (doc.startsWith(want)) return doc.substringAfter(':').toLongOrNull() ?: -1L
        }
        var name: String? = null
        var size = -1L
        try {
            contentResolver.query(
                u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)
                    size = c.getLong(1)
                }
            }
        } catch (_: Exception) {
        }
        val n = name ?: return -1L
        contentResolver.query(
            base, arrayOf(MediaStore.MediaColumns._ID),
            MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " + MediaStore.MediaColumns.SIZE + "=?",
            arrayOf(n, size.toString()), null
        )?.use { c ->
            if (c.moveToFirst()) return c.getLong(0)
        }
        return -1L
    }

    // Is file ka folder kaun sa hai (query ke liye shart)
    @Suppress("DEPRECATION")
    private fun bucketSelection(base: Uri, id: Long): Pair<String, Array<String>>? {
        if (Build.VERSION.SDK_INT >= 29) {
            contentResolver.query(
                base, arrayOf(MediaStore.MediaColumns.BUCKET_ID),
                MediaStore.MediaColumns._ID + "=?", arrayOf(id.toString()), null
            )?.use { c ->
                if (c.moveToFirst()) {
                    return Pair(MediaStore.MediaColumns.BUCKET_ID + "=?", arrayOf(c.getString(0)))
                }
            }
        } else {
            contentResolver.query(
                base, arrayOf(MediaStore.MediaColumns.DATA),
                MediaStore.MediaColumns._ID + "=?", arrayOf(id.toString()), null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val dir = (c.getString(0) ?: "").substringBeforeLast('/')
                    val d = MediaStore.MediaColumns.DATA
                    return Pair("$d LIKE ? AND $d NOT LIKE ?", arrayOf("$dir/%", "$dir/%/%"))
                }
            }
        }
        return null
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
            override fun onDown(e: MotionEvent): Boolean { mode = 0; seekMs = 0; volAcc = 0f; swipeY = 0f; return true }

            // Ek dafa dabana: player ke buttons nazar aayen / chhup jayen
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (playerView.isControllerFullyVisible) hideUi() else showUi()
                return true
            }

            // Do dafa jaldi se dabana (double tap): chal rahi ho to pause, ruki ho to play
            override fun onDoubleTap(e: MotionEvent): Boolean {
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
                if (fast || reelBusy) return true
                val w = playerView.width.toFloat(); val h = playerView.height.toFloat()
                if (mode == 0) {
                    mode = if (abs(dx) > abs(dy)) 3
                    else if (reel()) 4              // Reel mode: oopar/neeche swipe = agli/pichli video
                    else if (e1.x < w / 2) 1 else 2
                }
                when (mode) {
                    1 -> {
                        val lp = window.attributes
                        // Auto mode mein phone ki asli brightness se shuru karo, 50% se nahi
                        val cur = if (lp.screenBrightness < 0) sysBrightness(this@MainActivity) else lp.screenBrightness
                        val nv = (cur + dy / h * 1.2f).coerceIn(0.01f, 1f)
                        lp.screenBrightness = nv
                        window.attributes = lp
                        // Auto mode mein swipe sirf abhi ke liye hai (setting Auto hi rehti hai,
                        // dobara khulne par phone ki brightness wapis aa jati hai).
                        // Manual mode mein ye jagah yaad rakhi jati hai.
                        if (prefs.getInt("bright", 0) == 1) prefs.edit().putFloat("bval", nv).apply()
                        show(t("brightness") + ": ${(nv * 100).toInt()}%")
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
                    4 -> {
                        swipeY += dy
                        // Video anguli ke saath saath oopar/neeche khisakti hai
                        playerView.translationY = -swipeY * 0.9f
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
                if (mode == 4) finishReelSwipe(swipeY)
                mode = 0; seekMs = 0
            }
            true
        }
    }
}


// VLC jaisa screen-fit icon: gol kinare wala dabba aur andar do kone ke nishan.
// Dabane par narangi gol ghera aata hai.
private class AspectIcon(ctx: Context) : View(ctx) {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFE67E22.toInt()
    }

    init {
        isClickable = true
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val s = minOf(width, height).toFloat()
        val x0 = (width - s) / 2f
        val y0 = (height - s) / 2f
        if (isPressed) c.drawCircle(x0 + s / 2f, y0 + s / 2f, s / 2f, glow)
        line.strokeWidth = s * 0.07f
        val l = x0 + s * 0.20f
        val t = y0 + s * 0.28f
        val r = x0 + s * 0.80f
        val b = y0 + s * 0.72f
        c.drawRoundRect(l, t, r, b, s * 0.07f, s * 0.07f, line)
        val gap = s * 0.09f
        val len = s * 0.13f
        // oopar baayen kone ka nishan
        c.drawLine(l + gap, t + gap + len, l + gap, t + gap, line)
        c.drawLine(l + gap, t + gap, l + gap + len, t + gap, line)
        // neeche daayen kone ka nishan
        c.drawLine(r - gap, b - gap - len, r - gap, b - gap, line)
        c.drawLine(r - gap, b - gap, r - gap - len, b - gap, line)
    }
}
