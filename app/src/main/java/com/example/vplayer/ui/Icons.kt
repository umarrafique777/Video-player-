package com.example.vplayer

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.SpannableString
import android.text.style.ReplacementSpan
import androidx.core.graphics.PathParser

/** Simple one-line icons drawn on a 24 x 24 grid. */
object Ic {
    private val paths = mapOf(
        "gallery" to "M5 4H19Q21 4 21 6V18Q21 20 19 20H5Q3 20 3 18V6Q3 4 5 4Z M3 16L8 11L13 16L16 13L21 18 M14.5 8.5h2",
        "music" to "M9 17V5L19 3V15 M9 17a3 3 0 1 1-6 0a3 3 0 1 1 6 0 M19 15a3 3 0 1 1-6 0a3 3 0 1 1 6 0",
        "list" to "M4 6H20 M4 12H14 M4 18H11 M17 14V20 M14 17H20",
        "folder" to "M3 6Q3 5 4 5H9L11 7H20Q21 7 21 8V18Q21 19 20 19H4Q3 19 3 18Z",
        "back" to "M15 5L8 12L15 19",
        "next" to "M9 5L16 12L9 19",
        "video" to "M4 5H20Q21 5 21 6V18Q21 19 20 19H4Q3 19 3 18V6Q3 5 4 5Z M10 9L15 12L10 15Z",
        "settings" to "M4 7H10 M14 7H20 M10 7a2 2 0 1 0 4 0a2 2 0 1 0-4 0 M4 17H8 M12 17H20 M8 17a2 2 0 1 0 4 0a2 2 0 1 0-4 0",
        "copy" to "M9 9H20V20H9Z M15 9V4H4V15H9",
        "move" to "M3 6Q3 5 4 5H9L11 7H20Q21 7 21 8V18Q21 19 20 19H4Q3 19 3 18Z M8 13H16 M13 10L16 13L13 16",
        "more" to "M12 5h.1 M12 12h.1 M12 19h.1",
        "aspect" to "M4 6H20Q21 6 21 7V17Q21 18 20 18H4Q3 18 3 17V7Q3 6 4 6Z M7 12V9H10 M17 12V15H14",
        "info" to "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0 M12 11V17 M12 7.5h.1",
        "add" to "M12 5V19 M5 12H19",
        "heart" to "M12 20C7 16 3 13 3 8.5C3 6 5 4 7.5 4C9.5 4 11 5 12 7C13 5 14.5 4 16.5 4C19 4 21 6 21 8.5C21 13 17 16 12 20Z",
        "share" to "M12 15V4 M8 8L12 4L16 8 M5 12V19H19V12",
        "lock" to "M6 11H18V20H6Z M8 11V8a4 4 0 0 1 8 0V11",
        "unlock" to "M6 11H18V20H6Z M8 11V8a4 4 0 0 1 8 0",
        "rotate" to "M19 12a7 7 0 1 1-2.5-5.4 M17 3V7H13",
        "play" to "M8 5L19 12L8 19Z",
        "edit" to "M4 20V16L15 5L19 9L8 20Z M13 7L17 11",
        "delete" to "M4 7H20 M9 7V4H15V7 M6 7L7 20H17L18 7",
        "check" to "M5 12L10 17L19 7",
        "close" to "M6 6L18 18 M18 6L6 18",
        "all" to "M4 4H20V20H4Z M8 12L11 15L16 9",
        "palette" to "M12 3a9 9 0 1 0 0 18c2 0 2-2 1-3c-1-2 1-3 3-3h3c4 0 1-12-7-12Z M8 10h.1 M12 7h.1 M16 10h.1",
        "globe" to "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0 M3 12H21 M12 3C8 7 8 17 12 21C16 17 16 7 12 3",
        "repeat" to "M4 11V9Q4 7 6 7H19 M16 4L19 7L16 10 M20 13V15Q20 17 18 17H5 M8 14L5 17L8 20",
        "start" to "M12 3V11 M7 6a8 8 0 1 0 10 0",
        "return" to "M9 6L4 11L9 16 M4 11H15a5 5 0 0 1 0 10H12",
        "sun" to "M8 12a4 4 0 1 0 8 0a4 4 0 1 0-8 0 M12 2V4 M12 20V22 M2 12H4 M20 12H22 M5 5L6.5 6.5 M17.5 17.5L19 19 M5 19L6.5 17.5 M17.5 6.5L19 5",
        "moon" to "M20 14A8 8 0 1 1 10 4a7 7 0 0 0 10 10Z",
        "reel" to "M8 6H16Q17 6 17 7V17Q17 18 16 18H8Q7 18 7 17V7Q7 6 8 6Z M10.5 9.5L14 12L10.5 14.5Z M9 3L12 1L15 3 M9 21L12 23L15 21",
        "shape" to "M7 4H17Q20 4 20 7V17Q20 20 17 20H7Q4 20 4 17V7Q4 4 7 4Z",
        "grid" to "M4 4H10V10H4Z M14 4H20V10H14Z M4 14H10V20H4Z M14 14H20V20H14Z",
        "columns" to "M4 4H20V20H4Z M9.3 4V20 M14.7 4V20"
    )

    fun icon(name: String, color: Int = Color.WHITE, sizeDp: Int = 24, filled: Boolean = false): CharSequence {
        val s = SpannableString(" ")
        s.setSpan(IconSpan(paths[name] ?: paths.getValue("close"), color, sizeDp, filled), 0, 1, 0)
        return s
    }

    fun drawable(res: android.content.res.Resources, name: String, sizeDp: Int = 24, color: Int = Color.WHITE): android.graphics.drawable.Drawable {
        val px = (sizeDp * res.displayMetrics.density).toInt()
        val bmp = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
        val span = IconSpan(paths[name] ?: paths.getValue("close"), color, sizeDp, false)
        span.draw(Canvas(bmp), null, 0, 0, 0f, 0, 0, px, Paint())
        return android.graphics.drawable.BitmapDrawable(res, bmp)
    }

    private class IconSpan(data: String, val color: Int, val sizeDp: Int, val filled: Boolean) : ReplacementSpan() {
        private val path = PathParser.createPathFromPathData(data)
        private val density = android.content.res.Resources.getSystem().displayMetrics.density
        private val size = (sizeDp * density).toInt()

        override fun getSize(p: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
            if (fm != null) {
                val mid = (p.fontMetricsInt.ascent + p.fontMetricsInt.descent) / 2
                fm.ascent = mid - size / 2; fm.top = fm.ascent
                fm.descent = fm.ascent + size; fm.bottom = fm.descent
            }
            return size
        }

        override fun draw(c: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, p: Paint) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.color = color
            paint.style = if (filled) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
            paint.strokeWidth = 1.8f
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            c.save()
            c.translate(x, (top + bottom - size) / 2f)
            c.scale(size / 24f, size / 24f)
            c.drawPath(path, paint)
            c.restore()
        }
    }
}

/** Plain on/off switch for reel mode. */
class ReelSwitch(ctx: android.content.Context, private var on: Boolean) : android.view.View(ctx) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var pos = if (on) 1f else 0f

    init { isClickable = true }

    fun set(value: Boolean) {
        if (value == on) return
        on = value
        android.animation.ValueAnimator.ofFloat(pos, if (value) 1f else 0f).apply {
            duration = 160
            addUpdateListener { pos = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(c: Canvas) {
        val h = 24 * d
        val top = (height - h) / 2f
        val left = 2 * d
        val right = width - 2 * d
        paint.color = if (on) 0xFF2979FF.toInt() else 0xFF777777.toInt()
        c.drawRoundRect(left, top, right, top + h, h / 2, h / 2, paint)
        paint.color = Color.WHITE
        c.drawCircle(left + h / 2 + (right - left - h) * pos, height / 2f, h / 2 - 2 * d, paint)
    }
}
