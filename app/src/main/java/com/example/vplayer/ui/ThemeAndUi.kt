package com.example.vplayer

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.text.SpannableString
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

object Th {
    private fun sp(ctx: Context) = ctx.getSharedPreferences(AppKeys.PREFS_MAIN, Context.MODE_PRIVATE)

    fun isDark(ctx: Context): Boolean = when (sp(ctx).getInt("theme", 0)) {
        0 -> true
        1 -> false
        else -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    fun bg(ctx: Context): Int = if (isDark(ctx)) 0xFF000000.toInt() else 0xFFF2F3F7.toInt()
    fun card(ctx: Context): Int = if (isDark(ctx)) 0xFF1C1C21.toInt() else Color.WHITE
    fun fg(ctx: Context): Int = if (isDark(ctx)) Color.WHITE else 0xFF16171B.toInt()
    fun sub(ctx: Context): Int = if (isDark(ctx)) 0xFFA0A0AA.toInt() else 0xFF6A6F7A.toInt()
    fun thumbBg(ctx: Context): Int = if (isDark(ctx)) 0xFF222222.toInt() else 0xFFD9DCE2.toInt()

    val accents = intArrayOf(
        0xFF2979FF.toInt(), 0xFF1FA85A.toInt(), 0xFFFF7A1A.toInt(),
        0xFFE53935.toInt(), 0xFF8E44AD.toInt(), 0xFFE0A100.toInt()
    )

    fun accent(ctx: Context): Int = sp(ctx).getInt("accent", accents[0])

    fun radiusDp(ctx: Context): Int = when (sp(ctx).getInt("shape", 0)) {
        0 -> 16
        1 -> 30
        else -> 4
    }

    fun cols(ctx: Context): Int = sp(ctx).getInt("cols", 3).coerceIn(2, 4)

    fun darken(c: Int, f: Float): Int =
        Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

    fun sig(ctx: Context): String {
        val p = sp(ctx)
        return listOf(
            p.getInt("theme", 0), p.getInt("accent", accents[0]), p.getInt("shape", 0),
            p.getInt("cols", 3), p.getBoolean("grid", true), p.getString("lang", "en")
        ).joinToString("|")
    }

    @Suppress("DEPRECATION")
    fun applyBars(act: Activity) {
        val b = bg(act)
        act.window.statusBarColor = b
        act.window.navigationBarColor = b
        if (Build.VERSION.SDK_INT >= 23) {
            var f = act.window.decorView.systemUiVisibility
            f = if (isDark(act)) f and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            else f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            if (Build.VERSION.SDK_INT >= 26) {
                f = if (isDark(act)) f and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
                else f or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            }
            act.window.decorView.systemUiVisibility = f
        }
    }
}

fun mkBtn(ctx: Context, label: String, weighted: Boolean = false, action: () -> Unit): Button {
    val d = ctx.resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()
    val b = Button(ctx)
    b.text = label
    b.setAllCaps(false)
    b.textSize = 11.5f
    b.setTextColor(Color.WHITE)
    b.maxLines = 1
    b.minWidth = 0; b.minimumWidth = 0; b.minHeight = 0; b.minimumHeight = 0
    b.setPadding(dp(10), dp(6), dp(10), dp(6))
    b.stateListAnimator = null
    val ac = Th.accent(ctx)
    val bg = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(ac, Th.darken(ac, 0.78f)))
    bg.cornerRadius = dp(Th.radiusDp(ctx)).toFloat()
    b.background = bg
    val lp = if (weighted) LinearLayout.LayoutParams(0, -2, 1f) else LinearLayout.LayoutParams(-2, -2)
    lp.setMargins(dp(3), 0, dp(3), 0)
    b.layoutParams = lp
    b.setOnClickListener { action() }
    return b
}

fun barBtn(ctx: Context, icon: String, label: String, action: () -> Unit): Button {
    val d = ctx.resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()
    val b = Button(ctx)
    val sp = SpannableString("$icon $label")
    sp.setSpan(RelativeSizeSpan(0.8f), 0, icon.length, 0)
    b.text = sp
    b.setAllCaps(false)
    b.typeface = Typeface.DEFAULT_BOLD
    b.setTextColor(Color.WHITE)
    b.maxLines = 1
    b.minWidth = 0; b.minimumWidth = 0; b.minHeight = 0; b.minimumHeight = 0
    b.setPadding(dp(4), dp(13), dp(4), dp(13))
    b.stateListAnimator = null
    if (Build.VERSION.SDK_INT >= 26) {
        b.setAutoSizeTextTypeUniformWithConfiguration(10, 16, 1, TypedValue.COMPLEX_UNIT_SP)
    } else {
        b.textSize = 13f
    }
    val ac = Th.accent(ctx)
    val bg = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(ac, Th.darken(ac, 0.78f)))
    bg.cornerRadius = dp(Th.radiusDp(ctx)).toFloat()
    b.background = bg
    val lp = LinearLayout.LayoutParams(0, -2, 1f)
    lp.setMargins(dp(3), 0, dp(3), 0)
    b.layoutParams = lp
    b.setOnClickListener { action() }
    return b
}

fun buildBar(
    act: Activity,
    onVideo: () -> Unit,
    onAudio: () -> Unit,
    onPlaylist: () -> Unit,
    onFile: () -> Unit
): LinearLayout {
    val bar = LinearLayout(act)
    bar.orientation = LinearLayout.HORIZONTAL
    bar.gravity = Gravity.CENTER
    bar.addView(barBtn(act, "🖼", tr(act, "gallery"), onVideo))
    bar.addView(barBtn(act, "🎵", tr(act, "audio"), onAudio))
    bar.addView(barBtn(act, "📋", tr(act, "playlist"), onPlaylist))
    bar.addView(barBtn(act, "📂", tr(act, "file"), onFile))
    return bar
}

fun applyRotation(act: Activity) {
    val rot = act.getSharedPreferences(AppKeys.PREFS_MAIN, Context.MODE_PRIVATE).getInt("rot", 0)
    act.requestedOrientation = when (rot) {
        1 -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        2 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
    }
}

fun sysBrightness(ctx: Context): Float = try {
    (Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f)
        .coerceIn(0.01f, 1f)
} catch (_: Exception) {
    0.5f
}

fun applyBrightness(act: Activity) {
    val sp = act.getSharedPreferences(AppKeys.PREFS_MAIN, Context.MODE_PRIVATE)
    val lp = act.window.attributes
    lp.screenBrightness = if (sp.getInt("bright", 0) == 1)
        sp.getFloat("bval", 0.5f).coerceIn(0.01f, 1f)
    else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    act.window.attributes = lp
}

// سیٹنگز کا واحد راستہ: ڈائیلاگ ختم، سیدھا SettingsActivity
fun showSettingsDialog(act: Activity, onChanged: (String) -> Unit = {}) {
    act.startActivity(Intent(act, SettingsActivity::class.java))
    onChanged("settings")
}

fun installBack(act: Activity, handler: () -> Unit): OnBackInvokedCallback? {
    if (Build.VERSION.SDK_INT >= 33) {
        val cb = OnBackInvokedCallback { handler() }
        act.onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
        return cb
    }
    return null
}

fun uninstallBack(act: Activity, cb: OnBackInvokedCallback?) {
    if (Build.VERSION.SDK_INT >= 33 && cb != null) {
        try {
            act.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(cb)
        } catch (_: Exception) {
        }
    }
}
