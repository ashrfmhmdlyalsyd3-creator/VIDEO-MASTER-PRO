package com.videomaster.pro

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.util.concurrent.Executors
import kotlin.math.roundToInt

const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT
const val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
val BACKGROUND = Color.parseColor("#121216")
val CARD = Color.parseColor("#232329")

fun Activity.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

fun Activity.shape(color: Int, radius: Int = 14) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
}

fun Activity.accent(radius: Int = 16) = GradientDrawable(GradientDrawable.Orientation.TL_BR,
    intArrayOf(Color.parseColor("#22D3EE"), Color.parseColor("#7C3AED"), Color.parseColor("#DB2777"))).apply {
    cornerRadius = dp(radius).toFloat()
}

fun Activity.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

fun Activity.screen(): LinearLayout {
    val root = column()
    root.setBackgroundColor(BACKGROUND)
    ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        view.setPadding(bars.left + dp(12), bars.top + dp(8), bars.right + dp(12), bars.bottom + dp(8))
        insets
    }
    setContentView(root)
    return root
}

fun Activity.label(value: String, size: Float, color: Int = Color.WHITE) = TextView(this).apply {
    text = value
    textSize = size
    setTextColor(color)
    setPadding(dp(4), dp(8), dp(4), dp(8))
}

fun Activity.button(value: String, filled: Boolean = true, action: () -> Unit) = Button(this).apply {
    text = value
    isAllCaps = false
    textSize = 15f
    setTextColor(Color.WHITE)
    background = if (filled) accent() else shape(CARD)
    stateListAnimator = null
    setPadding(dp(16), 0, dp(16), 0)
    setOnClickListener { action() }
}

/** Icon above a caption, used for home cards and editor tools. */
fun Activity.iconTile(icon: Int, text: Int, iconSize: Int = 28, action: () -> Unit) = column().apply {
    gravity = Gravity.CENTER
    setPadding(dp(4), dp(10), dp(4), dp(10))
    addView(ImageView(context).apply { setImageResource(icon) }, LinearLayout.LayoutParams(dp(iconSize), dp(iconSize)))
    addView(label(getString(text), 12f, Color.LTGRAY).apply { gravity = Gravity.CENTER; maxLines = 1; setPadding(0, dp(6), 0, 0) })
    isClickable = true
    setOnClickListener { action() }
}

fun Activity.dialog(title: Int, view: View, done: () -> Unit) {
    AlertDialog.Builder(this).setTitle(title).setView(view)
        .setPositiveButton(R.string.ok) { _, _ -> done() }
        .setNegativeButton(R.string.cancel, null).show()
}

fun Activity.choose(title: Int, items: List<String>, done: (Int) -> Unit) {
    AlertDialog.Builder(this).setTitle(title).setItems(items.toTypedArray()) { _, i -> done(i) }.show()
}

fun Activity.message(title: String, body: String = "") {
    AlertDialog.Builder(this).setTitle(title).setMessage(body).setPositiveButton(R.string.ok, null).show()
}

fun Activity.toast(text: Int) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

fun listener(changed: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) = changed(progress)
    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
}

fun Activity.keepAccess(uri: Uri) {
    runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
}

fun Activity.readClip(uri: Uri): Clip? {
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

object Thumbs {
    private val cache = LruCache<String, Bitmap>(60)
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun load(activity: Activity, view: ImageView, uri: String, atMs: Long) {
        val key = "$uri@$atMs"
        view.tag = key
        cache.get(key)?.let { view.setImageBitmap(it); return }
        worker.execute {
            val retriever = MediaMetadataRetriever()
            val bitmap = runCatching {
                retriever.setDataSource(activity.applicationContext, Uri.parse(uri))
                retriever.getScaledFrameAtTime(atMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 320)
            }.getOrNull()
            retriever.release()
            if (bitmap != null) main.post {
                cache.put(key, bitmap)
                if (view.tag == key) view.setImageBitmap(bitmap)
            }
        }
    }
}
