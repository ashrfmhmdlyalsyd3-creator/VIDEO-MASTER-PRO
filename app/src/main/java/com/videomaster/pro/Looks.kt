@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.videomaster.pro

import android.graphics.Matrix
import androidx.media3.common.Effect
import androidx.media3.effect.*

/** A named choice with its Arabic and English titles. */
class Named(private val ar: String, private val en: String) {
    fun title(): String = if (java.util.Locale.getDefault().language == "ar") ar else en
}

private fun rgb(r: Float, g: Float, b: Float): Effect =
    RgbAdjustment.Builder().setRedScale(r).setGreenScale(g).setBlueScale(b).build()

private fun saturation(value: Float): Effect = HslAdjustment.Builder().adjustSaturation(value).build()
private fun hue(degrees: Float): Effect = HslAdjustment.Builder().adjustHue(degrees).build()
private val gray: Effect get() = RgbFilter.createGrayscaleFilter()

/** Index is stored in the project, so only add at the end. */
val FILTERS = listOf(
    Named("بدون", "None"), Named("أبيض وأسود", "Grayscale"), Named("سالب", "Negative"),
    Named("دافئ", "Warm"), Named("بارد", "Cool"), Named("زاهي", "Vivid"), Named("باهت", "Faded"),
    Named("سيبيا", "Sepia"), Named("عتيق", "Vintage"), Named("ذهبي", "Golden"), Named("غروب", "Sunset"),
    Named("محيطي", "Ocean"), Named("غابة", "Forest"), Named("وردي", "Rose"), Named("بنفسجي", "Violet"),
    Named("نوار", "Noir"), Named("سطوع ناعم", "Soft light"), Named("درامي", "Drama"), Named("ليلي", "Night"),
    Named("صحراء", "Desert"), Named("سماوي", "Sky"), Named("ألوان معكوسة", "Hue shift"), Named("طعام شهي", "Food"),
    Named("بشرة ناعمة", "Skin"), Named("HDR", "HDR"),
    Named("جودة: توضيح خفيف", "Quality: light sharpen"), Named("جودة: توضيح قوي", "Quality: strong sharpen"),
    Named("جودة: تنقية التشويش", "Quality: denoise"), Named("جودة: ألوان وتفاصيل", "Quality: colour and detail"),
)

fun filterEffects(id: Int): List<Effect> = when (id) {
    1 -> listOf(gray)
    2 -> listOf(RgbFilter.createInvertedFilter())
    3 -> listOf(rgb(1.15f, 1.02f, 0.85f))
    4 -> listOf(rgb(0.88f, 1f, 1.15f))
    5 -> listOf(saturation(35f), Contrast(0.1f))
    6 -> listOf(saturation(-35f), Contrast(-0.15f), Brightness(0.05f))
    7 -> listOf(gray, rgb(1.2f, 1f, 0.75f))
    8 -> listOf(saturation(-25f), rgb(1.1f, 1f, 0.82f), Contrast(-0.08f))
    9 -> listOf(rgb(1.2f, 1.08f, 0.8f), saturation(10f))
    10 -> listOf(rgb(1.25f, 0.95f, 0.8f), Contrast(0.1f))
    11 -> listOf(rgb(0.8f, 1.02f, 1.2f), saturation(10f))
    12 -> listOf(rgb(0.9f, 1.15f, 0.88f))
    13 -> listOf(rgb(1.18f, 0.95f, 1.05f))
    14 -> listOf(rgb(1.05f, 0.88f, 1.2f))
    15 -> listOf(gray, Contrast(0.35f), Brightness(-0.05f))
    16 -> listOf(Brightness(0.08f), Contrast(-0.08f), saturation(8f))
    17 -> listOf(Contrast(0.3f), saturation(-10f))
    18 -> listOf(Brightness(-0.12f), rgb(0.8f, 0.9f, 1.2f))
    19 -> listOf(rgb(1.18f, 1.02f, 0.78f), Contrast(0.12f))
    20 -> listOf(rgb(0.9f, 1.05f, 1.18f), Brightness(0.04f))
    21 -> listOf(hue(60f))
    22 -> listOf(saturation(28f), rgb(1.08f, 1.02f, 0.95f), Enhance(0.3f))
    23 -> listOf(Fx(14, 0.6f), Brightness(0.04f), rgb(1.04f, 1f, 0.97f))
    24 -> listOf(Contrast(0.18f), saturation(22f), Enhance(0.7f))
    25 -> listOf(Enhance(0.35f))
    26 -> listOf(Enhance(1f))
    27 -> listOf(Fx(14, 1f))
    28 -> listOf(Fx(14, 0.5f), Enhance(0.6f), saturation(12f), Contrast(0.08f))
    else -> emptyList()
}

val EFFECTS = listOf(
    Named("بدون", "None"), Named("زوم متحرك", "Zoom"), Named("اهتزاز الكاميرا", "Shake"), Named("سينمائي", "Cinematic"),
    Named("دافئ", "Warm"), Named("بارد", "Cool"), Named("زاهي", "Vivid"), Named("إطار معتم", "Vignette"),
    Named("حبيبات فيلم", "Film grain"), Named("شريط VHS", "VHS"), Named("تشويش رقمي", "Glitch"),
    Named("مرآة", "Mirror"), Named("بكسلة", "Pixelate"), Named("ضباب", "Blur"), Named("تنقية التشويش", "Denoise"),
    Named("تسرب ضوء", "Light leak"), Named("نبض ضوئي", "Flash pulse"), Named("دوران متمايل", "Swing"),
    Named("نبض الزوم", "Zoom pulse"), Named("تلفاز قديم", "Old TV"),
)

fun visualEffects(id: Int): List<Effect> = when (id) {
    1 -> listOf(motion { t, m -> val s = 1.1f - 0.1f * kotlin.math.cos(t * Math.PI / 2).toFloat(); m.setScale(s, s) })
    2 -> listOf(motion { t, m ->
        m.setScale(1.06f, 1.06f)
        m.postTranslate(0.02f * kotlin.math.sin(t * 37).toFloat(), 0.02f * kotlin.math.cos(t * 29).toFloat())
    })
    3 -> listOf(Contrast(0.2f), saturation(-15f), rgb(1.08f, 1f, 0.92f), Fx(7, 0.6f))
    4 -> listOf(rgb(1.15f, 1f, 0.85f))
    5 -> listOf(rgb(0.88f, 1f, 1.15f))
    6 -> listOf(saturation(30f), Contrast(0.1f))
    7, 8, 9, 10, 11, 12, 14, 15, 16 -> listOf(Fx(id, 1f))
    13 -> listOf(GaussianBlur(5f))
    17 -> listOf(motion { t, m -> m.setScale(1.15f, 1.15f); m.postRotate(3f * kotlin.math.sin(t * 2).toFloat()) })
    18 -> listOf(motion { t, m -> val s = 1f + 0.08f * kotlin.math.abs(kotlin.math.sin(t * Math.PI * 2)).toFloat(); m.setScale(s, s) })
    19 -> listOf(gray, Fx(8, 1f), Fx(7, 1f))
    else -> emptyList()
}

private fun motion(change: (Double, Matrix) -> Unit) =
    MatrixTransformation { timeUs -> Matrix().also { change(timeUs / 1_000_000.0, it) } }

class Template(val name: Named, val ratio: Float, val filter: Int, val effect: Int, val color: Int, val style: Int, val font: Int)

val TEMPLATES = listOf(
    Template(Named("ريلز", "Reel"), 9f / 16f, 5, 1, 0, 1, 1),
    Template(Named("سينما", "Cinema"), 16f / 9f, 17, 3, 1, 2, 2),
    Template(Named("كلاسيكي", "Classic"), 4f / 5f, 15, 8, 0, 0, 2),
    Template(Named("مربع زاهي", "Vivid square"), 1f, 5, 0, 2, 3, 4),
    Template(Named("أعراس", "Wedding"), 9f / 16f, 16, 15, 1, 4, 3),
    Template(Named("رمضان", "Ramadan"), 9f / 16f, 9, 7, 1, 5, 3),
    Template(Named("العيد", "Eid"), 1f, 13, 16, 3, 5, 4),
    Template(Named("سفر", "Travel"), 16f / 9f, 11, 1, 0, 2, 1),
    Template(Named("مطعم", "Food"), 4f / 5f, 22, 18, 2, 1, 1),
    Template(Named("رياضة", "Sport"), 9f / 16f, 24, 2, 4, 3, 5),
    Template(Named("ذكريات", "Memories"), 4f / 5f, 8, 19, 0, 4, 3),
    Template(Named("حفلة", "Party"), 9f / 16f, 14, 10, 5, 3, 4),
    Template(Named("طبيعة", "Nature"), 16f / 9f, 12, 1, 0, 2, 2),
    Template(Named("غروب", "Sunset"), 9f / 16f, 10, 15, 1, 2, 3),
    Template(Named("تسعينات", "Retro"), 4f / 5f, 8, 9, 6, 3, 6),
    Template(Named("توضيح الجودة", "Clean up"), 0f, 28, 0, 0, 0, 0),
)
