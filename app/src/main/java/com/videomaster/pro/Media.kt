@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.videomaster.pro

import android.content.Context
import android.net.Uri
import androidx.media3.effect.BitmapOverlay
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
import androidx.media3.effect.ScaleAndRotateTransformation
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

/** [context] is only needed to load fonts for the text overlay. */
fun videoEffects(context: Context, clip: Clip, width: Int, height: Int): List<Effect> {
    val effects = mutableListOf<Effect>()
    if (clip.rotation != 0) {
        effects.add(ScaleAndRotateTransformation.Builder().setRotationDegrees(clip.rotation.toFloat()).build())
    }
    effects.add(Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_SCALE_TO_FIT))
    if (clip.sharpen > 0f) effects.add(Enhance(clip.sharpen))
    if (clip.brightness != 0f) effects.add(Brightness(clip.brightness))
    if (clip.contrast != 0f) effects.add(Contrast(clip.contrast))
    if (clip.saturation != 0f) effects.add(HslAdjustment.Builder().adjustSaturation(clip.saturation).build())
    effects.addAll(filterEffects(clip.filter))
    effects.addAll(visualEffects(clip.effect))
    if (clip.text.isNotBlank()) {
        val overlay: TextureOverlay = BitmapOverlay.createStaticBitmapOverlay(textFrame(context, clip.text, clip, width, height))
        effects.add(OverlayEffect(ImmutableList.of(overlay)))
    }
    return effects
}

/** Cuts a clip where subtitles start and end, so every piece carries fixed text. */
fun withSubtitles(clip: Clip): List<Clip> {
    if (clip.cues.isEmpty()) return listOf(clip)
    val marks = (clip.cues.flatMap { listOf(it.startMs, it.endMs) }.filter { it > clip.startMs && it < clip.endMs } +
        clip.startMs + clip.endMs).distinct().sorted()
    return marks.zipWithNext().filter { (from, to) -> to - from >= 100 }.map { (from, to) ->
        val cue = clip.cues.lastOrNull { from >= it.startMs && from < it.endMs }
        val piece = clip.copy(startMs = from, endMs = to, cues = emptyList())
        if (cue != null) {
            piece.text = cue.text
            piece.position = 0
        }
        piece
    }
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

fun composition(context: Context, project: Project, shortSide: Int, fps: Int, audioOnly: Boolean): Composition? {
    val source = if (audioOnly) project.clips.filter { !it.muted } else project.clips.toList()
    if (source.isEmpty()) return null
    val (width, height) = outputSize(project, shortSide)
    val items = source.flatMap { withSubtitles(it) }.map { clip ->
        val builder = EditedMediaItem.Builder(mediaItem(clip))
            .setRemoveAudio(clip.muted)
            .setRemoveVideo(audioOnly)
            .setEffects(Effects(resampler(), if (audioOnly) emptyList() else videoEffects(context, clip, width, height)))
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
