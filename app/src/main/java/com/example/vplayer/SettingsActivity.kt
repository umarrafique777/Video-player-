package com.example.vplayer

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

// Poori screen wali Settings: group (heading) mein bati hui, rang-birangi check boxes ke saath.
// Rang badalna ho to neeche "accent" ki value badal dein.
class SettingsActivity : Activity() {

    private val accent = 0xFFFF7A1A.toInt()          // mukhya rang (narangi)
    private val subColor = 0xFF9A9AA3.toInt()        // halka (grey) likha
    private lateinit var box: LinearLayout
    private val prefs by lazy { getSharedPreferences("vp", Context.MODE_PRIVATE) }

    private fun t(k: String) = tr(this, k)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyRotation(this)
        applyBrightness(this)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(0xFF0D0D10.toInt())

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(8), dp(10), dp(16), dp(10))
        bar.addView(TextView(this).apply {
            text = "‹"
            textSize = 34f
            setTextColor(accent)
            setPadding(dp(12), 0, dp(14), dp(4))
            setOnClickListener { finish() }
        })
        bar.addView(TextView(this).apply {
            text = t("settings")
            textSize = 24f
            setTextColor(accent)
        })
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))

        val sv = ScrollView(this)
        box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(0, 0, 0, dp(30))
        sv.addView(box, LinearLayout.LayoutParams(-1, -2))
        root.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))

        setContentView(root)
        build()
    }

    private fun build() {
        box.removeAllViews()
        val lang = prefs.getString("lang", "en")

        // ---- Interface ----
        section("sec_interface")
        row(t("language"), if (lang == "ur") "اردو" else "English", accent, null) {
            choose("language", arrayOf("English", "اردو"), if (lang == "ur") 1 else 0) {
                prefs.edit().putString("lang", if (it == 1) "ur" else "en").apply()
                recreate()
            }
        }
        checkRow(t("grid_view"), t("grid_desc"), prefs.getBoolean("grid", true)) {
            prefs.edit().putBoolean("grid", it).apply()
        }
        val rot = prefs.getInt("rot", 0)
        val rotNames = Array(3) { t(arrayOf("rot_auto", "rot_portrait", "rot_landscape")[it]) }
        row(t("rotation"), rotNames[rot], accent, null) {
            choose("rotation", rotNames, rot) {
                prefs.edit().putInt("rot", it).apply()
                applyRotation(this)
            }
        }

        // ---- Playback ----
        section("sec_playback")
        val end = prefs.getInt("end", 0)
        row(t("on_end"), t("end$end"), accent, null) {
            choose("on_end", Array(3) { t("end$it") }, end) { prefs.edit().putInt("end", it).apply() }
        }
        val st = prefs.getInt("startup", 0)
        row(t("startup"), t("start$st"), accent, null) {
            choose("startup", Array(2) { t("start$it") }, st) { prefs.edit().putInt("startup", it).apply() }
        }
        val back = prefs.getInt("backmode", 2)
        row(t("back_action"), t("back$back"), accent, null) {
            choose("back_action", Array(3) { t("back$it") }, back) { prefs.edit().putInt("backmode", it).apply() }
        }

        // ---- Display ----
        section("sec_display")
        checkRow(t("auto_bright"), t("auto_bright_desc"), prefs.getInt("bright", 0) != 1) { auto ->
            val e = prefs.edit().putInt("bright", if (auto) 0 else 1)
            if (!auto) e.putFloat("bval", sysBrightness(this))
            e.apply()
            applyBrightness(this)
        }

        // ---- Reel mode ----
        section("sec_reel")
        checkRow(t("reel_mode"), t("reel_desc"), prefs.getBoolean("reel", false)) {
            prefs.edit().putBoolean("reel", it).apply()
        }
    }

    // Group ka naam (rangeen) aur oopar halki lakeer
    private fun section(key: String) {
        if (box.childCount > 0) {
            val line = View(this)
            line.setBackgroundColor(0x22FFFFFF)
            box.addView(line, LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(10) })
        }
        box.addView(TextView(this).apply {
            text = t(key)
            textSize = 14f
            setTextColor(accent)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(20), dp(18), dp(20), dp(4))
        })
    }

    // Aik qatar: title, neeche chhota likha, aur (agar ho) dayen taraf koi cheez (jaise check box)
    private fun row(title: String, sub: String?, subCol: Int, right: View?, click: () -> Unit) {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(20), dp(14), dp(20), dp(14))
        r.background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, ColorDrawable(Color.WHITE))
        r.isClickable = true
        r.setOnClickListener { click() }
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(TextView(this).apply {
            text = title
            textSize = 17f
            setTextColor(Color.WHITE)
        })
        if (sub != null) col.addView(TextView(this).apply {
            text = sub
            textSize = 13f
            setTextColor(subCol)
            setPadding(0, dp(2), 0, 0)
        })
        r.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        if (right != null) r.addView(right)
        box.addView(r, LinearLayout.LayoutParams(-1, -2))
    }

    private fun checkRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
        val cb = CheckBox(this)
        cb.isChecked = checked
        cb.isClickable = false
        cb.isFocusable = false
        cb.scaleX = 1.25f
        cb.scaleY = 1.25f
        cb.buttonTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(accent, 0xFF6E6E78.toInt())
        )
        row(title, sub, subColor, cb) {
            cb.isChecked = !cb.isChecked
            onChange(cb.isChecked)
        }
    }

    private fun choose(titleKey: String, names: Array<String>, cur: Int, onPick: (Int) -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(t(titleKey))
            .setSingleChoiceItems(names, cur) { d, which ->
                d.dismiss()
                onPick(which)
                build()
            }
            .show()
    }
}
