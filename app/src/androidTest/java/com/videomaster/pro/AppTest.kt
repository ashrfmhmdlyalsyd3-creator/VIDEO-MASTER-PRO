@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.videomaster.pro

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class AppTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun sample(): Clip {
        val file = File(context.filesDir, "sample.mp4")
        instrumentation.context.assets.open("sample.mp4").use { input -> file.outputStream().use { input.copyTo(it) } }
        return Clip(Uri.fromFile(file).toString(), 0, 3000, 3000, 320, 240)
    }

    @Test fun aiUpscalesByFour() {
        val input = Bitmap.createBitmap(150, 90, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(60, 120, 200)) }
        val output = Upscaler.run(context, input, { false }) {}!!
        assertEquals(600, output.width)
        assertEquals(360, output.height)
        val pixel = output.getPixel(300, 180)
        assertEquals(120f, Color.green(pixel).toFloat(), 20f)
    }

    @Test fun exportsWithEveryEffect() {
        val clip = sample()
        val project = Project("t", "t")
        for (effect in 0..6) project.clips.add(clip.copy(startMs = 0, endMs = 500, effect = effect, sharpen = 0.6f, text = "اختبار"))
        project.clips.add(clip.copy(endMs = 1000, speed = 2f, filter = 1, brightness = 0.1f, saturation = 20f))
        val output = File(context.cacheDir, "test.mp4")
        output.delete()
        val latch = CountDownLatch(1)
        var error: Exception? = null
        instrumentation.runOnMainSync {
            val transformer = buildTransformer(context, 800_000, true).addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) = latch.countDown()
                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    error = exportException
                    latch.countDown()
                }
            }).build()
            transformer.start(composition(project, 360, 0, false)!!, output.absolutePath)
        }
        assertTrue("export timed out", latch.await(240, TimeUnit.SECONDS))
        assertNull(error?.cause?.toString(), error)
        assertTrue(output.length() > 1000)
    }

    @Test fun screenshots() {
        val project = Project("demo", "demo")
        val clip = sample()
        project.clips.add(clip)
        project.clips.add(clip.copy(startMs = 1000))
        project.save(context)
        fun shot(name: String, intent: Intent) {
            val activity = instrumentation.startActivitySync(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            Thread.sleep(6000)
            val image = instrumentation.uiAutomation.takeScreenshot()
            File(context.getExternalFilesDir(null), "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            activity.finish()
            Thread.sleep(500)
        }
        shot("home", Intent(context, MainActivity::class.java))
        shot("editor", Intent(context, MainActivity::class.java).putExtra("project", "demo"))
        shot("enhance", Intent(context, EnhanceVideoActivity::class.java).putExtra("uri", clip.uri))
    }
}
