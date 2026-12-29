@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.videomaster.pro

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.WindowManager
import android.widget.ProgressBar
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File

/** [bitrate] 0 lets the encoder choose. H.265 falls back to H.264 on devices without it. */
fun buildTransformer(context: Context, bitrate: Int, hevc: Boolean): Transformer.Builder {
    val builder = Transformer.Builder(context)
    if (hevc) builder.setVideoMimeType(MimeTypes.VIDEO_H265)
    if (bitrate > 0) {
        builder.setEncoderFactory(DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build())
            .build())
    }
    return builder
}

fun saveToGallery(context: Context, name: String, mime: String, folder: String, write: (java.io.OutputStream) -> Unit) {
    val collection = when {
        mime.startsWith("audio") -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        mime.startsWith("image") -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        else -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    }
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/VideoMasterPro")
    }
    val uri = context.contentResolver.insert(collection, values) ?: error("MediaStore insert failed")
    context.contentResolver.openOutputStream(uri)!!.use(write)
}

/** Runs an export with a progress dialog and saves the result to the gallery. */
fun Activity.runExport(composition: Composition, audioOnly: Boolean, bitrate: Int = 0, hevc: Boolean = false, finished: () -> Unit) {
    val handler = Handler(Looper.getMainLooper())
    val output = File(cacheDir, "export_${System.currentTimeMillis()}.${if (audioOnly) "m4a" else "mp4"}")
    val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
    var done = false
    var job: Transformer? = null
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

    fun close() {
        done = true
        output.delete()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (!isDestroyed) finished()
    }

    val waiting = AlertDialog.Builder(this).setTitle(R.string.exporting).setView(bar).setCancelable(false)
        .setNegativeButton(R.string.cancel) { _, _ -> job?.cancel(); close() }
        .show()

    fun fail(reason: String) {
        waiting.dismiss()
        message(getString(R.string.failed), reason)
        close()
    }

    val transformer = buildTransformer(this, bitrate, hevc && !audioOnly)
        .addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                Thread {
                    val result = runCatching {
                        saveToGallery(applicationContext, "VMP_${System.currentTimeMillis()}.${output.extension}",
                            if (audioOnly) "audio/mp4" else "video/mp4", if (audioOnly) "Music" else "Movies"
                        ) { out -> output.inputStream().use { it.copyTo(out) } }
                    }
                    val megabytes = "%.1f MB".format(output.length() / 1_048_576f)
                    handler.post {
                        if (result.isFailure) return@post fail(result.exceptionOrNull()?.message ?: "")
                        waiting.dismiss()
                        val size = if (audioOnly) megabytes else "${exportResult.width}×${exportResult.height} • $megabytes"
                        message(getString(R.string.saved), size)
                        close()
                    }
                }.start()
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                fail(exportException.errorCodeName)
            }
        })
        .build()
    job = transformer
    try {
        transformer.start(composition, output.absolutePath)
    } catch (e: Exception) {
        return fail(e.message ?: "")
    }

    val progress = ProgressHolder()
    handler.post(object : Runnable {
        override fun run() {
            if (done || !waiting.isShowing || isDestroyed) return
            transformer.getProgress(progress)
            bar.progress = progress.progress
            handler.postDelayed(this, 300)
        }
    })
}
