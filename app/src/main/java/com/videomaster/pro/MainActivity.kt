@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.videomaster.pro

import android.app.AlertDialog
import android.content.Intent
import android.text.InputType
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private var project: Project? = null
    private var selected = 0
    private var player: ExoPlayer? = null
    private var playerView: PlayerView? = null
    private var template = 0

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
        applyTemplate(target)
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

    private val pickForAudio = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val clip = uri?.let { readClip(it) } ?: return@registerForActivityResult
        val temp = Project("audio", "audio").apply { clips.add(clip) }
        composition(this, temp, 360, 0, true)?.let { runExport(it, true) {} }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (project != null) showHome() else finish()
            }
        })
        template = savedInstanceState?.getInt("template") ?: 0
        val openId = savedInstanceState?.getString("project") ?: intent.getStringExtra("project")
        project = Project.all(this).firstOrNull { it.id == openId }
        if (project != null) showEditor() else showHome()
    }

    override fun onResume() {
        super.onResume()
        if (project == null) showHome()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("project", project?.id)
        outState.putInt("template", template)
    }

    override fun onStop() {
        super.onStop()
        player?.pause()
    }

    override fun onDestroy() {
        releasePlayer()
        super.onDestroy()
    }

    // ---------- Screens ----------

    private fun showHome() {
        releasePlayer()
        project = null
        val root = screen()
        val scroll = ScrollView(this)
        val page = column()
        scroll.addView(page)
        root.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
        page.addView(label("VIDEO MASTER PRO", 24f).apply { typeface = Typeface.DEFAULT_BOLD })

        val create = column().apply {
            gravity = Gravity.CENTER
            background = accent(20)
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_plus) }, LinearLayout.LayoutParams(dp(52), dp(52)))
            addView(label(getString(R.string.new_project), 18f).apply { gravity = Gravity.CENTER })
            setOnClickListener { newProject(0) }
        }
        page.addView(create, LinearLayout.LayoutParams(MATCH, dp(140)).apply { bottomMargin = dp(10) })

        fun row(vararg cards: View) {
            val line = LinearLayout(this)
            cards.forEach {
                it.background = shape(CARD)
                line.addView(it, LinearLayout.LayoutParams(0, dp(92), 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
            }
            page.addView(line)
        }
        row(iconTile(R.drawable.ic_hd, R.string.enhance_video, 34) { startActivity(Intent(this, EnhanceVideoActivity::class.java)) },
            iconTile(R.drawable.ic_photo, R.string.enhance_photo, 34) { startActivity(Intent(this, EnhancePhotoActivity::class.java)) },
            iconTile(R.drawable.ic_template, R.string.templates, 34) { templates() })
        row(iconTile(R.drawable.ic_audio, R.string.extract, 34) { pickForAudio.launch(arrayOf("video/*")) },
            iconTile(R.drawable.ic_compress, R.string.compress, 34) {
                startActivity(Intent(this, EnhanceVideoActivity::class.java).putExtra("compress", true))
            },
            iconTile(R.drawable.ic_merge, R.string.merge, 34) { newProject(0) })

        page.addView(label(getString(R.string.projects), 18f))
        val projects = Project.all(this)
        if (projects.isEmpty()) page.addView(label(getString(R.string.empty), 14f, Color.GRAY))
        projects.chunked(3).forEach { group ->
            val line = LinearLayout(this)
            for (i in 0 until 3) {
                val cell = FrameLayout(this)
                val item = group.getOrNull(i)
                if (item != null) {
                    val image = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; background = shape(CARD, 10) }
                    image.clipToOutline = true
                    cell.addView(image, FrameLayout.LayoutParams(MATCH, MATCH))
                    item.clips.firstOrNull()?.let { Thumbs.load(this, image, it.uri, it.startMs) }
                    val seconds = item.clips.sumOf { ((it.endMs - it.startMs) / it.speed).toLong() } / 1000
                    cell.addView(label("%d:%02d".format(seconds / 60, seconds % 60), 13f), FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.END))
                    cell.addView(label("✕", 16f).apply {
                        background = shape(0x99000000.toInt(), 20)
                        gravity = Gravity.CENTER
                        setPadding(0, 0, 0, 0)
                        setOnClickListener {
                            dialog(R.string.delete_q, View(context)) { Project.delete(context, item.id); showHome() }
                        }
                    }, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.TOP or Gravity.END))
                    cell.setOnClickListener { project = item; selected = 0; showEditor() }
                }
                line.addView(cell, LinearLayout.LayoutParams(0, dp(150), 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
            }
            page.addView(line)
        }
    }

    private fun newProject(chosenTemplate: Int) {
        template = chosenTemplate
        pickVideos.launch(arrayOf("video/*"))
    }

    private fun templates() {
        val list = column().apply { setPadding(dp(12), dp(12), dp(12), dp(12)) }
        val popup = AlertDialog.Builder(this).setTitle(R.string.templates)
            .setView(ScrollView(this).apply { addView(list) }).setNegativeButton(R.string.cancel, null).create()
        TEMPLATES.withIndex().chunked(2).forEach { pair ->
            val line = LinearLayout(this)
            pair.forEach { (index, item) ->
                val card = label(item.name.title(), 17f).apply {
                    gravity = Gravity.CENTER
                    background = accent(14)
                    setOnClickListener { popup.dismiss(); newProject(index + 1) }
                }
                line.addView(card, LinearLayout.LayoutParams(0, dp(72), 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
            }
            list.addView(line)
        }
        popup.show()
    }

    private fun applyTemplate(target: Project) {
        TEMPLATES.getOrNull(template - 1)?.let { t ->
            target.ratio = t.ratio
            target.clips.forEach {
                it.filter = t.filter
                it.effect = t.effect
                it.color = t.color
                it.style = t.style
                it.font = t.font
            }
        }
        template = 0
    }

    private fun textEditor(clip: Clip) {
        val box = column().apply { setPadding(dp(16), dp(8), dp(16), dp(8)) }
        val input = EditText(this).apply { setText(clip.text) }
        box.addView(input)
        fun spinner(title: Int, items: List<Named>, selection: Int): Spinner {
            box.addView(label(getString(title), 13f, Color.GRAY))
            val spinner = Spinner(this)
            spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items.map { it.title() })
            spinner.setSelection(selection.coerceIn(0, items.lastIndex))
            box.addView(spinner)
            return spinner
        }
        val font = spinner(R.string.font, FONTS.map { it.first }, clip.font)
        val color = spinner(R.string.color, TEXT_COLORS.map { it.first }, clip.color)
        val style = spinner(R.string.style, TEXT_STYLES, clip.style)
        val position = spinner(R.string.position, POSITIONS, clip.position)
        dialog(R.string.text, ScrollView(this).apply { addView(box) }) {
            edit {
                clip.text = input.text.toString()
                clip.font = font.selectedItemPosition
                clip.color = color.selectedItemPosition
                clip.style = style.selectedItemPosition
                clip.position = position.selectedItemPosition
            }
        }
    }

    /** Lists the clip's subtitles; a new one starts where the player is paused. */
    private fun subtitles(clip: Clip) {
        player?.pause()
        val at = clip.startMs + (player?.currentPosition ?: 0L)
        val names = listOf(getString(R.string.add_subtitle)) +
            clip.cues.map { "%.1f - %.1f  %s".format(it.startMs / 1000f, it.endMs / 1000f, it.text) }
        choose(R.string.subtitles, names) { if (it == 0) cueEditor(clip, null, at) else cueEditor(clip, clip.cues[it - 1], at) }
    }

    private fun cueEditor(clip: Clip, cue: Cue?, at: Long) {
        val box = column().apply { setPadding(dp(16), dp(8), dp(16), dp(8)) }
        fun field(title: Int, value: String, numeric: Boolean): EditText {
            box.addView(label(getString(title), 13f, Color.GRAY))
            val input = EditText(this).apply { setText(value) }
            if (numeric) input.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            box.addView(input)
            return input
        }
        val text = field(R.string.text, cue?.text ?: "", false)
        val start = field(R.string.start, ((cue?.startMs ?: at) / 1000f).toString(), true)
        val end = field(R.string.end, ((cue?.endMs ?: minOf(at + 3000, clip.endMs)) / 1000f).toString(), true)
        val builder = AlertDialog.Builder(this).setTitle(R.string.subtitles).setView(box)
            .setPositiveButton(R.string.ok) { _, _ ->
                val from = ((start.text.toString().toFloatOrNull() ?: 0f) * 1000).toLong()
                val to = ((end.text.toString().toFloatOrNull() ?: 0f) * 1000).toLong()
                if (text.text.isBlank() || to - from < 200) toast(R.string.too_short)
                else edit { clip.cues = (clip.cues.filter { it !== cue } + Cue(from, to, text.text.toString())).sortedBy { it.startMs } }
            }
            .setNegativeButton(R.string.cancel, null)
        if (cue != null) builder.setNeutralButton(R.string.delete) { _, _ -> edit { clip.cues = clip.cues.filter { it !== cue } } }
        builder.show()
    }

    private fun showEditor() {
        val current = project ?: return showHome()
        releasePlayer()
        selected = selected.coerceIn(0, current.clips.lastIndex)
        val root = screen()

        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(button("✕", false) { showHome() }, LinearLayout.LayoutParams(dp(48), dp(42)))
        top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        top.addView(button(getString(R.string.export)) { exportOptions() }, LinearLayout.LayoutParams(WRAP, dp(42)))
        root.addView(top)

        val view = PlayerView(this)
        val stage = FrameLayout(this)
        stage.addView(view, FrameLayout.LayoutParams(MATCH, MATCH))
        val caption = label("", 18f).apply { setShadowLayer(8f, 0f, 0f, Color.BLACK); gravity = Gravity.CENTER }
        stage.addView(caption, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM).apply { bottomMargin = dp(80) })
        root.addView(stage, LinearLayout.LayoutParams(MATCH, 0, 1f).apply { topMargin = dp(8) })
        caption.post(object : Runnable {
            override fun run() {
                if (!caption.isAttachedToWindow) return
                val clip = current.clips.getOrNull(selected) ?: return
                val at = clip.startMs + (player?.currentPosition ?: 0L)
                caption.text = clip.cues.lastOrNull { at >= it.startMs && at < it.endMs }?.text ?: ""
                caption.postDelayed(this, 200)
            }
        })
        playerView = view

        val timeline = LinearLayout(this).apply { layoutDirection = View.LAYOUT_DIRECTION_LTR }
        current.clips.forEachIndexed { index, clip ->
            val cell = FrameLayout(this)
            cell.background = if (index == selected) accent(10) else shape(CARD, 10)
            cell.setPadding(dp(3), dp(3), dp(3), dp(3))
            val image = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
            cell.addView(image, FrameLayout.LayoutParams(MATCH, MATCH))
            Thumbs.load(this, image, clip.uri, clip.startMs)
            val seconds = (clip.endMs - clip.startMs) / 1000f / clip.speed
            cell.addView(label("%.1fs".format(seconds), 11f), FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM))
            cell.setOnClickListener { selected = index; showEditor() }
            timeline.addView(cell, LinearLayout.LayoutParams(dp(72), dp(64)).apply { marginEnd = dp(4) })
        }
        timeline.addView(iconTile(R.drawable.ic_plus, R.string.add) { pickVideos.launch(arrayOf("video/*")) })
        root.addView(HorizontalScrollView(this).apply { addView(timeline); setPadding(0, dp(8), 0, dp(8)) })

        val tools = LinearLayout(this)
        fun tool(icon: Int, text: Int, action: () -> Unit) {
            tools.addView(iconTile(icon, text, 26, action), LinearLayout.LayoutParams(dp(70), WRAP))
        }
        val clip = current.clips[selected]
        tool(R.drawable.ic_trim, R.string.trim) { trim(clip) }
        tool(R.drawable.ic_split, R.string.split) { split(clip) }
        tool(R.drawable.ic_effect, R.string.effects) {
            choose(R.string.effects, EFFECTS.map { it.title() }) { edit { clip.effect = it } }
        }
        tool(R.drawable.ic_sharp, R.string.sharpen) {
            slider(R.string.sharpen, 0, 100, (clip.sharpen * 100).roundToInt(), { "$it%" }) { clip.sharpen = it / 100f }
        }
        tool(R.drawable.ic_filter, R.string.filter) {
            choose(R.string.filter, FILTERS.map { it.title() }) { edit { clip.filter = it } }
        }
        tool(R.drawable.ic_text, R.string.text) { textEditor(clip) }
        tool(R.drawable.ic_subtitle, R.string.subtitles) { subtitles(clip) }
        tool(R.drawable.ic_speed, R.string.speed) {
            slider(R.string.speed, 1, 100, (clip.speed * 10).roundToInt(), { "${it / 10f}x" }) { clip.speed = it / 10f }
        }
        tool(R.drawable.ic_ratio, R.string.ratio) {
            val names = listOf(getString(R.string.original), "9:16", "16:9", "1:1", "4:5")
            val values = floatArrayOf(0f, 9f / 16f, 16f / 9f, 1f, 4f / 5f)
            choose(R.string.ratio, names) { edit { current.ratio = values[it] } }
        }
        tool(R.drawable.ic_rotate, R.string.rotate) { edit { clip.rotation = (clip.rotation + 90) % 360 } }
        tool(R.drawable.ic_sun, R.string.bright) { percent(R.string.bright, clip.brightness) { clip.brightness = it } }
        tool(R.drawable.ic_contrast, R.string.contrast) { percent(R.string.contrast, clip.contrast) { clip.contrast = it } }
        tool(R.drawable.ic_drop, R.string.sat) { percent(R.string.sat, clip.saturation / 100f) { clip.saturation = it * 100f } }
        tool(R.drawable.ic_audio, R.string.music) { pickMusic.launch(arrayOf("audio/*")) }
        if (current.music != null) tool(R.drawable.ic_delete, R.string.no_music) { edit { current.music = null } }
        tool(if (clip.muted) R.drawable.ic_volume else R.drawable.ic_mute, if (clip.muted) R.string.unmute else R.string.mute) {
            edit { clip.muted = !clip.muted }
        }
        tool(R.drawable.ic_copy, R.string.dup) { edit { current.clips.add(selected + 1, clip.copy()) } }
        tool(R.drawable.ic_prev, R.string.left) { move(-1) }
        tool(R.drawable.ic_next, R.string.right) { move(1) }
        if (current.clips.size > 1) tool(R.drawable.ic_delete, R.string.delete) { edit { current.clips.removeAt(selected) } }
        root.addView(HorizontalScrollView(this).apply { addView(tools); background = shape(CARD) })
        preview(current, clip)
    }

    /** Previews the selected clip. Background music is heard in the exported file only. */
    private fun preview(current: Project, clip: Clip) {
        val newPlayer = ExoPlayer.Builder(this).build()
        try {
            val (width, height) = outputSize(current, 540)
            newPlayer.setVideoEffects(videoEffects(this, clip, width, height))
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
            composition(this, current, shortSide, fps, audioOnly)
        } catch (e: Exception) {
            return message(getString(R.string.failed), e.message ?: "")
        } ?: return toast(R.string.nothing)
        releasePlayer() // free the decoders for the export
        runExport(composition, audioOnly) { showEditor() }
    }

    private fun releasePlayer() {
        playerView?.player = null
        player?.release()
        player = null
    }
}
