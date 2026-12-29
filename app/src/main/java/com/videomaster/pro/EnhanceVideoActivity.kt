@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.videomaster.pro

import android.app.AlertDialog
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

/** One-tap video clean-up and compression. */
class EnhanceVideoActivity : ComponentActivity() {
    private var clip: Clip? = null
    private var player: ExoPlayer? = null
    private var playerView: PlayerView? = null
    private var strength = 0.6f
    private var showAfter = true
    private var compress = false
    @Volatile private var cancelled = false

    private val pick = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        clip = readClip(uri)
        if (clip == null) toast(R.string.bad_file)
        show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        compress = intent.getBooleanExtra("compress", false)
        if (compress) strength = 0f
        clip = (savedInstanceState?.getString("uri") ?: intent.getStringExtra("uri"))?.let { readClip(Uri.parse(it)) }
        show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("uri", clip?.uri)
    }

    override fun onStop() {
        super.onStop()
        player?.pause()
    }

    override fun onDestroy() {
        cancelled = true
        release()
        super.onDestroy()
    }

    private fun release() {
        playerView?.player = null
        player?.release()
        player = null
    }

    private fun show() {
        release()
        val root = screen()
        root.addView(label(getString(if (compress) R.string.compress else R.string.enhance_video), 22f))
        val current = clip
        val view = PlayerView(this)
        playerView = view
        root.addView(view, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(button(getString(R.string.choose_video), current == null) { pick.launch(arrayOf("video/*")) })
        if (current == null) return

        root.addView(label("${current.width}×${current.height}", 13f, Color.GRAY))
        if (!compress) {
            root.addView(button(getString(R.string.ai_video)) { aiOptions(current) })
            val title = label("", 14f)
            fun name() { title.text = "${getString(R.string.strength)}: ${(strength * 100).toInt()}%" }
            name()
            val seek = SeekBar(this)
            seek.max = 100
            seek.progress = (strength * 100).toInt()
            seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    strength = progress / 100f
                    name()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) = preview()
            })
            root.addView(title)
            root.addView(seek)
            root.addView(button("${getString(R.string.before)} / ${getString(R.string.after)}", false) {
                showAfter = !showAfter
                toast(if (showAfter) R.string.after else R.string.before)
                preview()
            })
            root.addView(label(getString(R.string.enhance_hint), 12f, Color.GRAY))
        }

        val source = minOf(current.width, current.height)
        val sizes = if (compress) listOf(360, 480, 720, 1080) else listOf(source - source % 2, 720, 1080, 1440, 2160).filterIndexed { i, s -> i == 0 || s > source }
        fun spinner(items: List<String>, selection: Int) = Spinner(this).also {
            it.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)
            it.setSelection(selection)
        }
        root.addView(label(getString(R.string.quality), 14f))
        val quality = spinner(sizes.mapIndexed { i, s -> if (i == 0 && !compress) "${getString(R.string.original)} (${s}p)" else "${s}p" },
            if (compress) 1 else 0)
        root.addView(quality)
        root.addView(label(getString(R.string.size_mode), 14f))
        val mode = spinner(listOf(R.string.same_size, R.string.smaller, R.string.higher).map { getString(it) }, if (compress) 1 else 0)
        root.addView(mode)
        root.addView(button(getString(R.string.start_enhance)) {
            val factor = floatArrayOf(1f, 0.5f, 2.5f)[mode.selectedItemPosition]
            val target = sizes[quality.selectedItemPosition]
            val project = Project("enhance", "enhance").apply { clips.add(current.copy(sharpen = strength)) }
            val composition = composition(this, project, target, 0, false) ?: return@button
            release()
            runExport(composition, false, (sourceBitrate(current) * factor).toInt(), true) { show() }
        })
        preview()
    }

    private fun aiOptions(current: Clip) {
        player?.pause()
        val box = column().apply { setPadding(dp(16), dp(8), dp(16), dp(8)) }
        box.addView(label(getString(R.string.ai_video_hint), 13f, Color.GRAY))
        val startTitle = label("", 14f)
        val start = SeekBar(this)
        start.max = (maxOf(0L, current.durationMs - 1000) / 100).toInt()
        fun name() { startTitle.text = "${getString(R.string.start)}: ${start.progress / 10f}s" }
        name()
        start.setOnSeekBarChangeListener(listener { name() })
        box.addView(startTitle)
        box.addView(start)
        fun spinner(title: Int, items: List<String>, selection: Int): Spinner {
            box.addView(label(getString(title), 14f))
            val spinner = Spinner(this)
            spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)
            spinner.setSelection(selection)
            box.addView(spinner)
            return spinner
        }
        val lengths = listOf(3, 5, 10)
        val length = spinner(R.string.length, lengths.map { "${it}s" }, 0)
        val sides = listOf(320, 480)
        val size = spinner(R.string.quality, listOf("HD (1280)", "Full HD (1920)"), 0)
        dialog(R.string.ai_video, box) {
            val from = start.progress * 100L
            val duration = minOf(lengths[length.selectedItemPosition] * 1000L, current.durationMs - from)
            runAi(current, from, duration, sides[size.selectedItemPosition])
        }
    }

    private fun runAi(current: Clip, startMs: Long, lengthMs: Long, maxSide: Int) {
        release()
        cancelled = false
        val text = label(getString(R.string.working), 14f)
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        val box = column().apply { setPadding(dp(16), dp(8), dp(16), dp(8)); addView(text); addView(bar) }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val waiting = AlertDialog.Builder(this).setTitle(R.string.ai_video).setView(box).setCancelable(false)
            .setNegativeButton(R.string.cancel) { _, _ -> cancelled = true; show() }
            .show()
        val began = SystemClock.elapsedRealtime()
        Thread {
            val outcome = runCatching {
                AiVideo.build(applicationContext, current.uri, startMs, lengthMs, maxSide, { cancelled }) { done, total ->
                    val minutes = (SystemClock.elapsedRealtime() - began) * (total - done) / done / 60_000 + 1
                    runOnUiThread {
                        bar.progress = done * 100 / total
                        text.text = getString(R.string.frames_left, done, total, minutes.toInt())
                    }
                }
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                waiting.dismiss()
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                if (cancelled) return@runOnUiThread
                val composition = outcome.getOrNull()
                if (composition == null) {
                    message(getString(R.string.failed), outcome.exceptionOrNull()?.message ?: "")
                    show()
                } else runExport(composition, false) {
                    AiVideo.folder(this).deleteRecursively()
                    show()
                }
            }
        }.start()
    }

    private fun sourceBitrate(current: Clip): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, Uri.parse(current.uri))
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
        } catch (e: Exception) {
            0
        } finally {
            retriever.release()
        }
    }

    private fun preview() {
        val current = clip ?: return
        release()
        val newPlayer = ExoPlayer.Builder(this).build()
        val item = current.copy(sharpen = if (showAfter) strength else 0f)
        val project = Project("preview", "preview").apply { clips.add(item) }
        val source = minOf(current.width, current.height)
        val (width, height) = outputSize(project, minOf(source - source % 2, 1080))
        newPlayer.setVideoEffects(videoEffects(this, item, width, height))
        newPlayer.setMediaItem(mediaItem(item))
        newPlayer.prepare()
        newPlayer.playWhenReady = true
        playerView?.player = newPlayer
        player = newPlayer
    }
}
