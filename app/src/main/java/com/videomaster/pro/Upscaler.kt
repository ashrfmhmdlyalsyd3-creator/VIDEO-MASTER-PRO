package com.videomaster.pro

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Real-ESRGAN (realesr-general-x4v3, BSD-3-Clause) on the device, tile by tile. */
object Upscaler {
    private const val TILE = 128
    private const val PAD = 10
    const val SCALE = 4

    /** Returns null if [cancelled] becomes true. */
    fun run(context: Context, source: Bitmap, cancelled: () -> Boolean, progress: (Int) -> Unit): Bitmap? {
        val env = OrtEnvironment.getEnvironment()
        val model = context.assets.open("esrgan.onnx").use { it.readBytes() }
        val width = source.width
        val height = source.height
        val result = Bitmap.createBitmap(width * SCALE, height * SCALE, Bitmap.Config.ARGB_8888)
        val options = OrtSession.SessionOptions()
        options.setIntraOpNumThreads(maxOf(1, Runtime.getRuntime().availableProcessors() / 2))
        env.createSession(model, options).use { session ->
            val total = ((width + TILE - 1) / TILE) * ((height + TILE - 1) / TILE)
            var finished = 0
            for (top in 0 until height step TILE) {
                for (left in 0 until width step TILE) {
                    if (cancelled()) return null
                    val x0 = maxOf(0, left - PAD)
                    val y0 = maxOf(0, top - PAD)
                    val w = minOf(width, left + TILE + PAD) - x0
                    val h = minOf(height, top + TILE + PAD) - y0
                    val pixels = IntArray(w * h)
                    source.getPixels(pixels, 0, w, x0, y0, w, h)
                    val input = ByteBuffer.allocateDirect(3 * w * h * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
                    for (shift in intArrayOf(16, 8, 0)) {
                        for (p in pixels) input.put(((p shr shift) and 255) / 255f)
                    }
                    input.rewind()
                    OnnxTensor.createTensor(env, input, longArrayOf(1, 3, h.toLong(), w.toLong())).use { tensor ->
                        session.run(mapOf("input" to tensor)).use { outputs ->
                            val out = (outputs[0] as OnnxTensor).floatBuffer
                            val outW = w * SCALE
                            val plane = outW * h * SCALE
                            val cropW = minOf(TILE, width - left) * SCALE
                            val cropH = minOf(TILE, height - top) * SCALE
                            val offX = (left - x0) * SCALE
                            val offY = (top - y0) * SCALE
                            val tile = IntArray(cropW * cropH)
                            fun channel(c: Int, index: Int) = (out.get(c * plane + index).coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                            for (y in 0 until cropH) {
                                for (x in 0 until cropW) {
                                    val index = (y + offY) * outW + x + offX
                                    tile[y * cropW + x] = -0x1000000 or (channel(0, index) shl 16) or
                                        (channel(1, index) shl 8) or channel(2, index)
                                }
                            }
                            result.setPixels(tile, 0, cropW, left * SCALE, top * SCALE, cropW, cropH)
                        }
                    }
                    progress(++finished * 100 / total)
                }
            }
        }
        return result
    }
}
