@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.videomaster.pro

import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.ui.PlayerView
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

private const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT
private const val MATCH = LinearLayout.LayoutParams.MATCH_PARENT

class MainActivity : ComponentActivity() {
    private var project: Project? = null
    private var selected = 0
    private var player: ExoPlayer? = null
    private var playerView: PlayerView? = null
    private var transformer: Transformer? = null
    private val handler = Handler(Looper.getMainLooper())

    private val pickVideos = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        val clips = uris.mapNotNull { readClip(it) }
        if (clips.size < uris.size) toast(R.string.bad_file)
        if (clips.isEmpty()) return@registerForActivityResult
        // If there is no open project, this pick creates one.
        val target = project ?: Project(
            System.currentTimeMillis().toString(),
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date()))
        target.clips.addAll(clips)
        target.save(this)
        project = target
        showEditor()
    }

    private val pickMusic = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            keepAccess(uri)
            project?.music = uri.toString()
            project?.save(this)
            showEditor()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (project != null) showHome() else finish()
            }
        })
        val openId = savedInstanceState?.getString("project")
        project = Project.all(this).firstOrNull { it.id == openId }
        if (project != null) showEditor() else showHome()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("project", project?.id)
    }

    override fun onStop() {
        super.onStop()
        player?.pause()
    }

    override fun onDestroy() {
        transformer?.cancel()
        handler.removeCallbacksAndMessages(null)
        releasePlayer()
        super.onDestroy()
    }

    // ---------- Screens ----------

    private fun showHome() {
        releasePlayer()
        project = null
        val root = screen()
        root.addView(label("VIDEO MASTER PRO", 26f))
        root.addView(button(getString(R.string.new_project)) { pickVideos.launch(arrayOf("video/*")) })
        root.addView(label(getString(R.string.projects), 18f))
        val list = column()
        val projects = Project.all(this)
        if (projects.isEmpty()) list.addView(label(getString(R.string.empty), 14f))
        projects.forEach { item ->
            val row = LinearLayout(this)
            row.addView(button("${item.name}  (${item.clips.size})") {
                project = item
                selected = 0
                showEditor()
            }, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(button("✕") {
                confirm(getString(R.string.delete_q)) {
                    Project.delete(this, item.id)
                    showHome()
                }
            })
            list.addView(row)
        }
        root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(MATCH, 0, 1f))
    }

    private fun showEditor() {
        val current = project ?: return showHome()
        releasePlayer()
        selected = selected.coerceIn(0, current.clips.lastIndex)
        val root = screen()

        val view = PlayerView(this)
        root.addView(view, LinearLayout.LayoutParams(MATCH, 0, 1f))
        playerView = view

        val timeline = LinearLayout(this).apply { layoutDirection = View.LAYOUT_DIRECTION_LTR }
        current.clips.forEachIndexed { index, clip ->
            val seconds = (clip.endMs - clip.startMs) / 1000f / clip.speed
            val chip = button("${index + 1} • %.1fs".format(seconds)) { selected = index; showEditor() }
            if (index != selected) chip.alpha = 0.5f
            timeline.addView(chip)
        }
        root.addView(HorizontalScrollView(this).apply { addView(timeline) })

        val tools = LinearLayout(this)
        fun tool(text: Int, action: () -> Unit) = tools.addView(button(getString(text), action))
        val clip = current.clips[selected]
        tool(R.string.add) { pickVideos.launch(arrayOf("video/*")) }
        tool(R.string.trim) { trim(clip) }
        tool(R.string.split) { split(clip) }
        tool(R.string.dup) { edit { current.clips.add(selected + 1, clip.copy()) } }
        tool(R.string.left) { move(-1) }
        tool(R.string.right) { move(1) }
        if (current.clips.size > 1) tool(R.string.delete) { edit { current.clips.removeAt(selected) } }
        tool(R.string.speed) {
            slider(R.string.speed, 1, 100, (clip.speed * 10).roundToInt(), { "${it / 10f}x" }) { clip.speed = it / 10f }
        }
        tool(R.string.rotate) { edit { clip.rotation = (clip.rotation + 90) % 360 } }
        tool(R.string.ratio) {
            val names = arrayOf(getString(R.string.original), "9:16", "16:9", "1:1", "4:5")
            val values = floatArrayOf(0f, 9f / 16f, 16f / 9f, 1f, 4f / 5f)
            choose(R.string.ratio, names) { edit { current.ratio = values[it] } }
        }
        tool(R.string.bright) { percent(R.string.bright, clip.brightness) { clip.brightness = it } }
        tool(R.string.contrast) { percent(R.string.contrast, clip.contrast) { clip.contrast = it } }
        tool(R.string.sat) { percent(R.string.sat, clip.saturation / 100f) { clip.saturation = it * 100f } }
        tool(R.string.filter) {
            val names = arrayOf(getString(R.string.none), getString(R.string.gray), getString(R.string.invert))
            choose(R.string.filter, names) { edit { clip.filter = it } }
        }
        tool(R.string.text) {
            val input = EditText(this).apply { setText(clip.text) }
            dialog(R.string.text, input) { edit { clip.text = input.text.toString() } }
        }
        tool(if (clip.muted) R.string.unmute else R.string.mute) { edit { clip.muted = !clip.muted } }
        tool(R.string.music) { pickMusic.launch(arrayOf("audio/*")) }
        if (current.music != null) tool(R.string.no_music) { edit { current.music = null } }
        root.addView(HorizontalScrollView(this).apply { addView(tools) })

        root.addView(button(getString(R.string.export)) { exportOptions() })
        preview(current, clip)
    }

    /** Previews the selected clip. Background music is heard in the exported file only. */
    private fun preview(current: Project, clip: Clip) {
        val newPlayer = ExoPlayer.Builder(this).build()
        try {
            val (width, height) = outputSize(current, 540)
            newPlayer.setVideoEffects(videoEffects(clip, width, height))
            newPlayer.setMediaItem(mediaItem(clip))
            newPlayer.playbackParameters = PlaybackParameters(clip.speed)
            newPlayer.volume = if (clip.muted) 0f else 1f
            newPlayer.prepare()
        } catch (e: Exception) {
            toast(R.string.bad_file)
        }
        playerView?.player = newPlayer
        player = newPlayer
    }

    // ---------- Editing ----------

    private fun edit(change: () -> Unit) {
        change()
        project?.save(this)
        showEditor()
    }

    private fun move(step: Int) {
        val clips = project?.clips ?: return
        val target = selected + step
        if (target !in clips.indices) return
        edit {
            clips.add(target, clips.removeAt(selected))
            selected = target
        }
    }

    private fun split(clip: Clip) {
        val at = clip.startMs + (player?.currentPosition ?: 0L)
        if (at - clip.startMs < 200 || clip.endMs - at < 200) return toast(R.string.too_short)
        edit {
            project?.clips?.add(selected + 1, clip.copy(startMs = at))
            clip.endMs = at
        }
    }

    private fun trim(clip: Clip) {
        val max = (clip.durationMs / 100).toInt()
        val box = column()
        fun bar(name: Int, value: Long): SeekBar {
            val title = label("", 14f)
            val seek = SeekBar(this)
            seek.max = max
            fun show(p: Int) { title.text = "${getString(name)}: ${p / 10f}s" }
            seek.setOnSeekBarChangeListener(listener { show(it) })
            seek.progress = (value / 100).toInt()
            show(seek.progress)
            box.addView(title)
            box.addView(seek)
            return seek
        }
        val start = bar(R.string.start, clip.startMs)
        val end = bar(R.string.end, clip.endMs)
        dialog(R.string.trim, box) {
            val from = start.progress * 100L
            val to = if (end.progress == max) clip.durationMs else end.progress * 100L
            if (to - from < 200) toast(R.string.too_short)
            else edit { clip.startMs = from; clip.endMs = to }
        }
    }

    private fun percent(title: Int, value: Float, set: (Float) -> Unit) =
        slider(title, 0, 200, (value * 100).roundToInt() + 100, { "${it - 100}" }) { set((it - 100) / 100f) }

    private fun slider(title: Int, min: Int, max: Int, value: Int, format: (Int) -> String, set: (Int) -> Unit) {
        val box = column()
        val text = label(format(value), 18f)
        val seek = SeekBar(this)
        seek.min = min
        seek.max = max
        seek.progress = value
        seek.setOnSeekBarChangeListener(listener { text.text = format(it) })
        box.addView(text)
        box.addView(seek)
        dialog(title, box) { edit { set(seek.progress) } }
    }

    // ---------- Export ----------

    private fun exportOptions() {
        player?.pause()
        val box = column()
        fun spinner(title: Int, items: List<String>, selection: Int): Spinner {
            box.addView(label(getString(title), 14f))
            val spinner = Spinner(this)
            spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)
            spinner.setSelection(selection)
            box.addView(spinner)
            return spinner
        }
        val sizes = listOf(360, 480, 720, 1080, 1440, 2160)
        val rates = listOf(0, 24, 30, 60)
        val quality = spinner(R.string.quality, sizes.map { "${it}p" }, 3)
        val fps = spinner(R.string.fps, rates.map { if (it == 0) getString(R.string.original) else "$it" }, 0)
        val audioOnly = CheckBox(this).apply { setText(R.string.audio_only) }
        box.addView(audioOnly)
        dialog(R.string.export, box) {
            export(sizes[quality.selectedItemPosition], rates[fps.selectedItemPosition], audioOnly.isChecked)
        }
    }

    private fun export(shortSide: Int, fps: Int, audioOnly: Boolean) {
        val current = project ?: return
        val composition = try {
            composition(current, shortSide, fps, audioOnly)
        } catch (e: Exception) {
            return message(getString(R.string.failed), e.message ?: "")
        } ?: return toast(R.string.nothing)
        releasePlayer() // free the decoders for the export
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val output = File(cacheDir, if (audioOnly) "export.m4a" else "export.mp4")
        output.delete()

        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        val waiting = AlertDialog.Builder(this)
            .setTitle(R.string.exporting)
            .setView(bar)
            .setCancelable(false)
            .setNegativeButton(R.string.cancel) { _, _ ->
                transformer?.cancel()
                finishExport(output)
            }
            .show()

        val job = Transformer.Builder(this)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    // Copy off the main thread: large videos would freeze the screen.
                    Thread {
                        val result = runCatching { saveToGallery(output, audioOnly) }
                        handler.post {
                            waiting.dismiss()
                            // The device encoder may lower the size, so report the real one.
                            val size = if (audioOnly) "" else "\n${exportResult.width}×${exportResult.height}"
                            result.fold(
                                { message(getString(R.string.saved), size) },
                                { message(getString(R.string.failed), it.message ?: "") })
                            finishExport(output)
                        }
                    }.start()
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    waiting.dismiss()
                    message(getString(R.string.failed), exportException.errorCodeName)
                    finishExport(output)
                }
            })
            .build()
        transformer = job
        try {
            job.start(composition, output.absolutePath)
        } catch (e: Exception) {
            waiting.dismiss()
            message(getString(R.string.failed), e.message ?: "")
            finishExport(output)
            return
        }

        val holder = ProgressHolder()
        handler.post(object : Runnable {
            override fun run() {
                if (transformer !== job || !waiting.isShowing) return
                job.getProgress(holder)
                bar.progress = holder.progress
                handler.postDelayed(this, 300)
            }
        })
    }

    private fun finishExport(output: File) {
        transformer = null
        output.delete()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        showEditor()
    }

    private fun saveToGallery(file: File, audioOnly: Boolean) {
        val collection = if (audioOnly) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "VMP_${System.currentTimeMillis()}.${file.extension}")
            put(MediaStore.MediaColumns.MIME_TYPE, if (audioOnly) "audio/mp4" else "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, if (audioOnly) "Music/VideoMasterPro" else "Movies/VideoMasterPro")
        }
        val uri = contentResolver.insert(collection, values) ?: error("MediaStore insert failed")
        contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
    }

    // ---------- Helpers ----------

    private fun keepAccess(uri: Uri) {
        runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    private fun readClip(uri: Uri): Clip? {
        keepAccess(uri)
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, uri)
            fun read(key: Int) = retriever.extractMetadata(key)?.toLongOrNull() ?: 0L
            val duration = read(MediaMetadataRetriever.METADATA_KEY_DURATION)
            var width = read(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt()
            var height = read(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
            val turn = read(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION).toInt()
            if (turn == 90 || turn == 270) width = height.also { height = width }
            if (duration <= 0 || width <= 0 || height <= 0) null
            else Clip(uri.toString(), 0, duration, duration, width, height)
        } catch (e: Exception) {
            null
        } finally {
            retriever.release()
        }
    }

    private fun releasePlayer() {
        playerView?.player = null
        player?.release()
        player = null
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private fun column() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(8), dp(8), dp(8), dp(8))
    }

    private fun screen(): LinearLayout {
        val root = column()
        root.background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.BLACK, Color.parseColor("#1A0B2E"), Color.BLACK))
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left + dp(8), bars.top + dp(8), bars.right + dp(8), bars.bottom + dp(8))
            insets
        }
        setContentView(root)
        return root
    }

    private fun label(value: String, size: Float) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(8), dp(8), dp(8), dp(8))
    }

    private fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value
        isAllCaps = false
        setTextColor(Color.WHITE)
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Color.parseColor("#7C3AED"), Color.parseColor("#DB2777"))).apply { cornerRadius = dp(14).toFloat() }
        setPadding(dp(14), 0, dp(14), 0)
        layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }
        setOnClickListener { action() }
    }

    private fun listener(changed: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) = changed(progress)
        override fun onStartTrackingTouch(seekBar: SeekBar?) {}
        override fun onStopTrackingTouch(seekBar: SeekBar?) {}
    }

    private fun dialog(title: Int, view: View, done: () -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setView(view)
            .setPositiveButton(R.string.ok) { _, _ -> done() }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun choose(title: Int, items: Array<String>, done: (Int) -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setItems(items) { _, i -> done(i) }.show()
    }

    private fun confirm(title: String, done: () -> Unit) {
        AlertDialog.Builder(this).setTitle(title)
            .setPositiveButton(R.string.ok) { _, _ -> done() }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun message(title: String, body: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(body).setPositiveButton(R.string.ok, null).show()
    }

    private fun toast(text: Int) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
