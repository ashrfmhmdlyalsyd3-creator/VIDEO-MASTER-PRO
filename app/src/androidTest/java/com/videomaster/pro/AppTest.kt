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
        for (i in FILTERS.indices) project.clips.add(clip.copy(endMs = 300, filter = i, effect = i % EFFECTS.size,
            sharpen = 0.3f, text = "اختبار", style = i % TEXT_STYLES.size, color = i % TEXT_COLORS.size, font = i % FONTS.size))
        project.clips.add(clip.copy(endMs = 1500, cues = listOf(Cue(200, 700, "مرحبا"), Cue(900, 1400, "Hello"))))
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
            transformer.start(composition(context, project, 360, 0, false)!!, output.absolutePath)
        }
        assertTrue("export timed out", latch.await(400, TimeUnit.SECONDS))
        assertNull(error?.cause?.toString(), error)
        assertTrue(output.length() > 1000)
    }

    @Test fun aiEnhancesVideo() {
        val clip = sample()
        val composition = AiVideo.build(context, clip.uri, 0, 400, 160, { false }) { _, _ -> }!!
        val output = File(context.cacheDir, "ai.mp4")
        output.delete()
        val latch = CountDownLatch(1)
        var error: Exception? = null
        instrumentation.runOnMainSync {
            buildTransformer(context, 0, false).addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) = latch.countDown()
                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    error = exportException
                    latch.countDown()
                }
            }).build().start(composition, output.absolutePath)
        }
        assertTrue("export timed out", latch.await(200, TimeUnit.SECONDS))
        assertNull(error?.cause?.toString(), error)
        assertTrue(output.length() > 1000)
    }

    @Test fun screenshots() {
        val project = Project("demo", "demo")
        val clip = sample()
        project.clips.add(clip.copy(text = "مرحبًا بكم", style = 5, color = 1, font = 3))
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
