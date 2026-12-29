@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.videomaster.pro

import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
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
