@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.videomaster.pro

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import java.io.File
import kotlin.math.roundToInt

/** Enhances a short part of a video frame by frame with [Upscaler]. */
object AiVideo {
    private const val FPS = 15

    fun folder(context: Context) = File(context.cacheDir, "ai_frames")

    /** Returns what to export, or null if cancelled. [progress] gets (frames done, total). */
    fun build(
        context: Context, uri: String, startMs: Long, lengthMs: Long, maxSide: Int,
        cancelled: () -> Boolean, progress: (Int, Int) -> Unit,
    ): Composition? {
        val directory = folder(context)
        directory.deleteRecursively()
        directory.mkdirs()
        val retriever = MediaMetadataRetriever()
        val images = mutableListOf<EditedMediaItem>()
        val hasAudio: Boolean
        try {
            retriever.setDataSource(context, Uri.parse(uri))
            hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != null
            val total = maxOf(1, (lengthMs * FPS / 1000).toInt())
            for (i in 0 until total) {
                if (cancelled()) return null
                val frame = retriever.getFrameAtTime((startMs + i * 1000L / FPS) * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
                    ?: error("Cannot read frame")
                val scale = minOf(1f, maxSide / maxOf(frame.width, frame.height).toFloat())
                // Multiples of 2 keep the encoder happy after the 4x upscale.
                val small = Bitmap.createScaledBitmap(frame, (frame.width * scale / 2).roundToInt() * 2,
                    (frame.height * scale / 2).roundToInt() * 2, true).copy(Bitmap.Config.ARGB_8888, false)
                val big = Upscaler.run(context, small, cancelled) {} ?: return null
                val file = File(directory, "$i.jpg")
                file.outputStream().use { big.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                big.recycle()
                val item = MediaItem.Builder().setUri(Uri.fromFile(file)).setImageDurationMs(1000L / FPS).build()
                images.add(EditedMediaItem.Builder(item).setFrameRate(FPS).build())
                progress(i + 1, total)
            }
        } finally {
            retriever.release()
        }
        val sequences = mutableListOf(EditedMediaItemSequence.withVideoFrom(images))
        if (hasAudio) {
            val clipped = MediaItem.Builder().setUri(Uri.parse(uri))
                .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs).setEndPositionMs(startMs + lengthMs).build())
                .build()
            val audio = EditedMediaItem.Builder(clipped).setRemoveVideo(true).build()
            sequences.add(EditedMediaItemSequence.withAudioFrom(listOf(audio)))
        }
        return Composition.Builder(sequences).build()
    }
}
