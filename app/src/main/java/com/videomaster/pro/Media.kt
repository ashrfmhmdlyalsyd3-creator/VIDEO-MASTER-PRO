@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.videomaster.pro

import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.TextOverlay
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.google.common.collect.ImmutableList
import kotlin.math.roundToInt

/** Output size where [shortSide] is the "1080" in 1080p. Both sides are even, as encoders require. */
fun outputSize(project: Project, shortSide: Int): Pair<Int, Int> {
    val first = project.clips.first()
    var aspect = project.ratio
    if (aspect == 0f) {
        val turned = first.rotation % 180 != 0
        val w = if (turned) first.height else first.width
        val h = if (turned) first.width else first.height
        aspect = w.toFloat() / h
    }
    val longSide = (shortSide * maxOf(aspect, 1f / aspect) / 2).roundToInt() * 2
    return if (aspect >= 1f) longSide to shortSide else shortSide to longSide
}

fun videoEffects(clip: Clip, width: Int, height: Int): List<Effect> {
    val effects = mutableListOf<Effect>()
    if (clip.rotation != 0) {
        effects.add(ScaleAndRotateTransformation.Builder().setRotationDegrees(clip.rotation.toFloat()).build())
    }
    effects.add(Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_SCALE_TO_FIT))
    if (clip.brightness != 0f) effects.add(Brightness(clip.brightness))
    if (clip.contrast != 0f) effects.add(Contrast(clip.contrast))
    if (clip.saturation != 0f) effects.add(HslAdjustment.Builder().adjustSaturation(clip.saturation).build())
    if (clip.filter == 1) effects.add(RgbFilter.createGrayscaleFilter())
    if (clip.filter == 2) effects.add(RgbFilter.createInvertedFilter())
    if (clip.text.isNotBlank()) {
        val text = SpannableString(clip.text)
        val flags = Spanned.SPAN_INCLUSIVE_EXCLUSIVE
        text.setSpan(AbsoluteSizeSpan(minOf(width, height) / 14), 0, text.length, flags)
        text.setSpan(ForegroundColorSpan(Color.WHITE), 0, text.length, flags)
        text.setSpan(BackgroundColorSpan(0x99000000.toInt()), 0, text.length, flags)
        val overlay: TextureOverlay = TextOverlay.createStaticTextOverlay(text)
        effects.add(OverlayEffect(ImmutableList.of(overlay)))
    }
    return effects
}

fun mediaItem(clip: Clip): MediaItem = MediaItem.Builder()
    .setUri(Uri.parse(clip.uri))
    .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder()
        .setStartPositionMs(clip.startMs)
        .setEndPositionMs(clip.endMs)
        .build())
    .build()

private class ConstantSpeed(private val value: Float) : SpeedProvider {
    override fun getSpeed(timeUs: Long) = value
    override fun getNextSpeedChangeTimeUs(timeUs: Long) = C.TIME_UNSET
}

/** One sample rate for every input, so clips and music can be mixed. */
private fun resampler(): List<AudioProcessor> =
    listOf(SonicAudioProcessor().apply { setOutputSampleRateHz(44100) })

fun composition(project: Project, shortSide: Int, fps: Int, audioOnly: Boolean): Composition? {
    val source = if (audioOnly) project.clips.filter { !it.muted } else project.clips.toList()
    if (source.isEmpty()) return null
    val (width, height) = outputSize(project, shortSide)
    val items = source.map { clip ->
        val builder = EditedMediaItem.Builder(mediaItem(clip))
            .setRemoveAudio(clip.muted)
            .setRemoveVideo(audioOnly)
            .setEffects(Effects(resampler(), if (audioOnly) emptyList() else videoEffects(clip, width, height)))
        if (clip.speed != 1f) builder.setSpeed(ConstantSpeed(clip.speed))
        if (fps > 0 && !audioOnly) builder.setFrameRate(fps)
        builder.build()
    }
    val main = if (audioOnly) EditedMediaItemSequence.withAudioFrom(items)
    else EditedMediaItemSequence.withAudioAndVideoFrom(items)
    val sequences = mutableListOf(main)
    project.music?.let {
        val music = EditedMediaItem.Builder(MediaItem.fromUri(Uri.parse(it)))
            .setRemoveVideo(true)
            .setEffects(Effects(resampler(), emptyList()))
            .build()
        sequences.add(EditedMediaItemSequence.withAudioFrom(listOf(music)).buildUpon().setIsLooping(true).build())
    }
    return Composition.Builder(sequences).build()
}
