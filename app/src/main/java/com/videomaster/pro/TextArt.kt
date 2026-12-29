package com.videomaster.pro

import android.content.Context
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint

val FONTS = listOf(
    Named("عادي", "Default") to null, Named("لاله زار", "Lalezar") to "Lalezar-Regular",
    Named("أميري", "Amiri") to "Amiri-Bold", Named("رقعة", "Ruqaa") to "ArefRuqaa-Bold",
    Named("ركاز", "Rakkas") to "Rakkas-Regular", Named("كاتبة", "Katibeh") to "Katibeh-Regular",
    Named("جمهورية", "Jomhuria") to "Jomhuria-Regular",
)

/** One colour, or two or more for a gradient. */
val TEXT_COLORS = listOf(
    Named("أبيض", "White") to intArrayOf(Color.WHITE),
    Named("ذهبي", "Gold") to intArrayOf(0xFFFFF1A8.toInt(), 0xFFD4A017.toInt()),
    Named("سماوي", "Aqua") to intArrayOf(0xFF67E8F9.toInt(), 0xFF2563EB.toInt()),
    Named("وردي", "Pink") to intArrayOf(0xFFFBCFE8.toInt(), 0xFFDB2777.toInt()),
    Named("ناري", "Fire") to intArrayOf(0xFFFDE047.toInt(), 0xFFEF4444.toInt()),
    Named("قوس قزح", "Rainbow") to intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.MAGENTA),
    Named("أخضر", "Green") to intArrayOf(0xFFBBF7D0.toInt(), 0xFF16A34A.toInt()),
    Named("أسود", "Black") to intArrayOf(Color.BLACK),
)

val TEXT_STYLES = listOf(
    Named("خلفية", "Boxed"), Named("حدود", "Outline"), Named("ظل", "Shadow"), Named("توهج", "Glow"),
    Named("قوسان مزخرفان ﴿ ﴾", "Ornate brackets"), Named("نجوم ✦", "Stars"), Named("زهور ❀", "Flowers"),
    Named("إطار", "Frame"),
)

val POSITIONS = listOf(Named("أسفل", "Bottom"), Named("وسط", "Middle"), Named("أعلى", "Top"))

/** Draws the text on a transparent image the size of the video frame. */
fun textFrame(context: Context, value: String, clip: Clip, width: Int, height: Int): Bitmap {
    val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    val size = minOf(width, height) / 12f
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    paint.textSize = size
    paint.typeface = FONTS.getOrNull(clip.font)?.second
        ?.let { name -> runCatching { Typeface.createFromAsset(context.assets, "fonts/$name.ttf") }.getOrNull() }
        ?: Typeface.DEFAULT_BOLD
    val decorated = when (clip.style) {
        4 -> "﴿ $value ﴾"
        5 -> "✦ $value ✦"
        6 -> "❀ $value ❀"
        else -> value
    }
    val wrap = (width * 0.9f).toInt()
    fun layout() = StaticLayout.Builder.obtain(decorated, 0, decorated.length, paint, wrap)
        .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
    val text = layout()
    val top = when (clip.position) {
        1 -> (height - text.height) / 2f
        2 -> height * 0.07f
        else -> height * 0.93f - text.height
    }
    val left = (width - wrap) / 2f
    var textWidth = 0f
    for (i in 0 until text.lineCount) textWidth = maxOf(textWidth, text.getLineWidth(i))
    val box = RectF(width / 2f - textWidth / 2 - size / 2, top - size / 5,
        width / 2f + textWidth / 2 + size / 2, top + text.height + size / 5)
    val colors = TEXT_COLORS.getOrElse(clip.color) { TEXT_COLORS[0] }.second
    if (clip.style == 0 || clip.style == 7) {
        val back = Paint(Paint.ANTI_ALIAS_FLAG)
        back.color = if (clip.style == 0) 0x99000000.toInt() else colors[colors.size / 2]
        if (clip.style == 7) {
            back.style = Paint.Style.STROKE
            back.strokeWidth = size / 10
        }
        canvas.drawRoundRect(box, size / 3, size / 3, back)
    }
    canvas.save()
    canvas.translate(left, top)
    if (clip.style == 1 || clip.style >= 4) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size / 8
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = if (colors[0] == Color.BLACK) Color.WHITE else Color.BLACK
        layout().draw(canvas)
        paint.style = Paint.Style.FILL
    }
    if (colors.size > 1) paint.shader = LinearGradient(0f, 0f, 0f, text.height.toFloat(), colors, null, Shader.TileMode.CLAMP)
    if (clip.style == 5 || clip.color == 5) paint.shader = LinearGradient((wrap - textWidth) / 2, 0f, (wrap + textWidth) / 2, 0f,
        if (colors.size > 1) colors else intArrayOf(colors[0], colors[0]), null, Shader.TileMode.CLAMP)
    paint.color = colors[0]
    if (clip.style == 2) paint.setShadowLayer(size / 8, size / 12, size / 12, Color.BLACK)
    if (clip.style == 3) paint.setShadowLayer(size / 2.5f, 0f, 0f, colors[colors.size - 1].let { if (it == Color.WHITE) Color.CYAN else it })
    layout().draw(canvas)
    canvas.restore()
    return image
}
