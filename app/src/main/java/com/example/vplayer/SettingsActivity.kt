package com.example.vplayer

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

// Phone jaisi Settings: gol kinaron wale cards, rangeen icon, aur ON/OFF switch (neele).
// "Interface" ka alag safha hai (page = "interface"): theme, button ka rang, button ki shakal, grid.
class SettingsActivity : Activity() {

    private lateinit var box: LinearLayout
    private var page: String? = null
    private var sigAtStart = ""
    private val prefs by lazy { getSharedPreferences("vp", Context.MODE_PRIVATE) }

    private fun t(k: String) = tr(this, k)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private val accent get() = Th.accent(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = intent.getStringExtra("page")
        sigAtStart = Th.sig(this)
        Th.applyBars(this)
        applyRotation(this)
        applyBrightness(this)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Th.bg(this))

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(6), dp(8), dp(16), dp(8))
        bar.addView(TextView(this).apply {
            text = "‹"
            textSize = 34f
            setTextColor(accent)
            setPadding(dp(14), 0, dp(14), dp(4))
            setOnClickListener { finish() }
        })
        bar.addView(TextView(this).apply {
            text = t(if (page == "interface") "interface" else "settings")
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Th.fg(context))
        })
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))

        val sv = ScrollView(this)
        box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(14), 0, dp(14), dp(30))
        sv.addView(box, LinearLayout.LayoutParams(-1, -2))
        root.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))

        setContentView(root)
        build()
    }

    override fun onResume() {
        super.onResume()
        // Interface page par theme/rang badla ho to peeche wali Settings bhi naye rang mein aaye
        if (Th.sig(this) != sigAtStart) recreate()
    }

    private fun build() {
        box.removeAllViews()
        if (page == "interface") buildInterface() else buildMain()
    }

    // ---------------- Main Settings ----------------
    private fun buildMain() {
        val lang = prefs.getString("lang", "en")
        var c = card()
        item(c, "🎨", t("interface"), t("interface_desc"), null, chevron()) {
            startActivity(Intent(this, SettingsActivity::class.java).putExtra("page", "interface"))
        }
        item(c, "🌐", t("language"), if (lang == "ur") "اردو" else "English", accent, null) {
            choose("language", arrayOf("English", "اردو"), if (lang == "ur") 1 else 0) {
                prefs.edit().putString("lang", if (it == 1) "ur" else "en").apply()
                recreate()
            }
        }
        val rot = prefs.getInt("rot", 0)
        val rotNames = Array(3) { t(arrayOf("rot_auto", "rot_portrait", "rot_landscape")[it]) }
        item(c, "🔄", t("rotation"), rotNames[rot], accent, null) {
            choose("rotation", rotNames, rot) {
                prefs.edit().putInt("rot", it).apply()
                applyRotation(this)
            }
        }

        heading("sec_playback")
        c = card()
        val end = prefs.getInt("end", 0)
        item(c, "🔁", t("on_end"), t("end$end"), accent, null) {
            choose("on_end", Array(3) { t("end$it") }, end) { prefs.edit().putInt("end", it).apply() }
        }
        val st = prefs.getInt("startup", 0)
        item(c, "🚀", t("startup"), t("start$st"), accent, null) {
            choose("startup", Array(2) { t("start$it") }, st) { prefs.edit().putInt("startup", it).apply() }
        }
        val back = prefs.getInt("backmode", 2)
        item(c, "↩️", t("back_action"), t("back$back"), accent, null) {
            choose("back_action", Array(3) { t("back$it") }, back) { prefs.edit().putInt("backmode", it).apply() }
        }

        heading("sec_display")
        c = card()
        switchItem(c, "☀️", t("auto_bright"), t("auto_bright_desc"), prefs.getInt("bright", 0) != 1) { auto ->
            val e = prefs.edit().putInt("bright", if (auto) 0 else 1)
            if (!auto) e.putFloat("bval", sysBrightness(this))
            e.apply()
            applyBrightness(this)
        }

        heading("sec_reel")
        c = card()
        switchItem(c, "🎞", t("reel_mode"), t("reel_desc"), prefs.getBoolean("reel", false)) {
            prefs.edit().putBoolean("reel", it).apply()
        }
    }

    // ---------------- Interface page ----------------
    private fun buildInterface() {
        var c = card()
        val theme = prefs.getInt("theme", 0)
        item(c, "🌓", t("theme"), t("theme$theme"), accent, null) {
            choose("theme", Array(3) { t("theme$it") }, theme) {
                prefs.edit().putInt("theme", it).apply()
                recreate()
            }
        }
        val ac = prefs.getInt("accent", Th.accents[0])
        val acIdx = Th.accents.indexOf(ac).let { if (it < 0) 0 else it }
        item(c, "🎨", t("accent"), t("c$acIdx"), accent, null) {
            choose("accent", Array(Th.accents.size) { t("c$it") }, acIdx) {
                prefs.edit().putInt("accent", Th.accents[it]).apply()
                recreate()
            }
        }
        val shape = prefs.getInt("shape", 0)
        item(c, "🔘", t("btn_shape"), t("shape$shape"), accent, null) {
            choose("btn_shape", Array(3) { t("shape$it") }, shape) {
                prefs.edit().putInt("shape", it).apply()
                recreate()
            }
        }

        c = card()
        switchItem(c, "▦", t("grid_view"), t("grid_desc"), prefs.getBoolean("grid", true)) {
            prefs.edit().putBoolean("grid", it).apply()
        }
        val cols = Th.cols(this)
        item(c, "🔢", t("grid_cols"), "$cols", accent, null) {
            choose("grid_cols", arrayOf("2", "3", "4"), cols - 2) {
                prefs.edit().putInt("cols", it + 2).apply()
                recreate()
            }
        }
    }

    // ---------------- Chhote banane wale hisse ----------------

    private fun heading(key: String) {
        box.addView(TextView(this).apply {
            text = t(key)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(accent)
            setPadding(dp(10), dp(20), dp(10), 0)
        })
    }

    // Gol kinaron wala dabba jis mein qatarain rakhi jati hain
    private fun card(): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        val bg = GradientDrawable()
        bg.setColor(Th.card(this))
        bg.cornerRadius = dp(18).toFloat()
        c.background = bg
        box.addView(c, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        return c
    }

    private fun chevron(): View = TextView(this).apply {
        text = "›"
        textSize = 26f
        setTextColor(Th.sub(context))
    }

    // Aik qatar: rangeen gol icon, title, neeche chhota likha, aur dayen taraf switch / nishan
    private fun item(card: LinearLayout, emoji: String, title: String, sub: String?, subCol: Int?, right: View?, click: () -> Unit) {
        if (card.childCount > 0) {
            val line = View(this)
            line.setBackgroundColor(if (Th.isDark(this)) 0x22FFFFFF else 0x14000000)
            card.addView(line, LinearLayout.LayoutParams(-1, dp(1)).apply { leftMargin = dp(68) })
        }
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(14), dp(12), dp(16), dp(12))
        r.background = RippleDrawable(ColorStateList.valueOf(0x33808080), null, ColorDrawable(Color.WHITE))
        r.isClickable = true
        r.setOnClickListener { click() }

        val ic = TextView(this)
        ic.text = emoji
        ic.textSize = 18f
        ic.gravity = Gravity.CENTER
        val circ = GradientDrawable()
        circ.shape = GradientDrawable.OVAL
        circ.setColor(Color.argb(46, Color.red(accent), Color.green(accent), Color.blue(accent)))
        ic.background = circ
        r.addView(ic, LinearLayout.LayoutParams(dp(40), dp(40)).apply { rightMargin = dp(14) })

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(TextView(this).apply {
            text = title
            textSize = 16f
            setTextColor(Th.fg(context))
        })
        if (sub != null) col.addView(TextView(this).apply {
            text = sub
            textSize = 13f
            setTextColor(subCol ?: Th.sub(context))
            setPadding(0, dp(2), 0, 0)
        })
        r.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        if (right != null) r.addView(right)
        card.addView(r, LinearLayout.LayoutParams(-1, -2))
    }

    // ON/OFF switch (neela)
    private fun switchItem(card: LinearLayout, emoji: String, title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
        val sw = Switch(this)
        sw.isChecked = checked
        sw.isClickable = false
        sw.isFocusable = false
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val a = accent
        sw.thumbTintList = ColorStateList(states, intArrayOf(a, 0xFFBDBDBD.toInt()))
        sw.trackTintList = ColorStateList(
            states,
            intArrayOf(Color.argb(0x88, Color.red(a), Color.green(a), Color.blue(a)), 0x55888888)
        )
        item(card, emoji, title, sub, null, sw) {
            sw.isChecked = !sw.isChecked
            onChange(sw.isChecked)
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
