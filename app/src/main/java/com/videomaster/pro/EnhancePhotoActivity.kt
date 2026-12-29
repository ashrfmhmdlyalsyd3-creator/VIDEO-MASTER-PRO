package com.videomaster.pro

import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import kotlin.math.roundToInt

/** Drag across the picture: left of the line is the original, right is the result. */
class CompareView(context: Context, private val before: Bitmap, private val after: Bitmap?) : View(context) {
    private var split = 0.5f
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val line = Paint().apply { color = Color.WHITE; strokeWidth = 4f }

    override fun onDraw(canvas: Canvas) {
        val scale = minOf(width / before.width.toFloat(), height / before.height.toFloat())
        val w = before.width * scale
        val h = before.height * scale
        val box = RectF((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)
        canvas.drawBitmap(before, null, box, paint)
        if (after == null) return
        val x = box.left + box.width() * split
        canvas.save()
        canvas.clipRect(x, box.top, box.right, box.bottom)
        canvas.drawBitmap(after, null, box, paint)
        canvas.restore()
        canvas.drawLine(x, box.top, x, box.bottom, line)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent.requestDisallowInterceptTouchEvent(true)
        split = (event.x / width).coerceIn(0f, 1f)
        invalidate()
        return true
    }
}

class EnhancePhotoActivity : ComponentActivity() {
    private var source: Bitmap? = null
    private var result: Bitmap? = null
    private var uri: String? = null
    @Volatile private var cancelled = false

    private val pick = registerForActivityResult(ActivityResultContracts.OpenDocument()) { chosen ->
        if (chosen != null) load(chosen)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val saved = savedInstanceState?.getString("uri") ?: intent.getStringExtra("uri")
        if (saved != null) load(Uri.parse(saved)) else show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("uri", uri)
    }

    override fun onDestroy() {
        cancelled = true
        super.onDestroy()
    }

    private fun load(chosen: Uri) {
        keepAccess(chosen)
        try {
            val decoded = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, chosen)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val long = maxOf(info.size.width, info.size.height)
                if (long > 1024) decoder.setTargetSize(maxOf(1, info.size.width * 1024 / long), maxOf(1, info.size.height * 1024 / long))
            }
            source = decoded.copy(Bitmap.Config.ARGB_8888, false)
            result = null
            uri = chosen.toString()
        } catch (e: Exception) {
            toast(R.string.bad_file)
        }
        show()
    }

    private fun show() {
        val root = screen()
        root.addView(label(getString(R.string.enhance_photo), 22f))
        val input = source
        val area = FrameLayout(this)
        if (input != null) area.addView(CompareView(this, input, result))
        root.addView(area, LinearLayout.LayoutParams(MATCH, 0, 1f))
        result?.let { root.addView(label("${it.width}×${it.height}", 13f, Color.GRAY)) }
        root.addView(label(getString(R.string.photo_hint), 12f, Color.GRAY))
        root.addView(button(getString(R.string.choose_photo), input == null) { pick.launch(arrayOf("image/*")) })
        if (input == null) return
        if (result == null) {
            root.addView(button(getString(R.string.run_ai)) {
                choose(R.string.quality, listOf("2K", "4K")) { enhance(input, if (it == 0) 2560 else 3840) }
            })
        } else {
            root.addView(button(getString(R.string.save)) { save() })
        }
    }

    private fun enhance(input: Bitmap, target: Int) {
        cancelled = false
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val waiting = AlertDialog.Builder(this).setTitle(R.string.working).setView(bar).setCancelable(false)
            .setNegativeButton(R.string.cancel) { _, _ -> cancelled = true }
            .show()
        Thread {
            val outcome = runCatching {
                val big = Upscaler.run(applicationContext, input, { cancelled }) { p -> runOnUiThread { bar.progress = p } }
                big?.let {
                    val scale = minOf(1f, target / maxOf(it.width, it.height).toFloat())
                    if (scale == 1f) it else Bitmap.createScaledBitmap(it, (it.width * scale).roundToInt(), (it.height * scale).roundToInt(), true)
                }
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                waiting.dismiss()
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                outcome.onSuccess { result = it; show() }
                    .onFailure { message(getString(R.string.failed), it.message ?: it.javaClass.simpleName) }
            }
        }.start()
    }

    private fun save() {
        val output = result ?: return
        runCatching {
            saveToGallery(this, "VMP_${System.currentTimeMillis()}.jpg", "image/jpeg", "Pictures") {
                output.compress(Bitmap.CompressFormat.JPEG, 95, it)
            }
        }.onSuccess { toast(R.string.saved) }.onFailure { toast(R.string.failed) }
    }
}
