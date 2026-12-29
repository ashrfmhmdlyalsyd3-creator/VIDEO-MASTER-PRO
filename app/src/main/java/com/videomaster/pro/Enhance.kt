@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.videomaster.pro

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/** GPU clean-up: smooths small noise, then boosts real edges. */
class Enhance(private val strength: Float) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Program(useHdr, strength)

    private class Program(useHdr: Boolean, private val strength: Float) : BaseGlShaderProgram(useHdr, 1) {
        private val program = try {
            GlProgram(VERTEX, FRAGMENT)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
        private var texelX = 0f
        private var texelY = 0f

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            texelX = 1f / inputWidth
            texelY = 1f / inputHeight
            return Size(inputWidth, inputHeight)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                program.use()
                program.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(),
                    GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
                program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
                program.setFloatsUniform("uTexel", floatArrayOf(texelX, texelY))
                program.setFloatUniform("uStrength", strength)
                program.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GlUtil.checkGlError()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e, presentationTimeUs)
            }
        }

        override fun release() {
            super.release()
            try {
                program.delete()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }
        }
    }

    private companion object {
        const val VERTEX = """
            attribute vec4 aFramePosition;
            varying vec2 vUv;
            void main() {
              gl_Position = aFramePosition;
              vUv = aFramePosition.xy * 0.5 + 0.5;
            }
        """
        const val FRAGMENT = """
            precision mediump float;
            uniform sampler2D uTexSampler;
            uniform vec2 uTexel;
            uniform float uStrength;
            varying vec2 vUv;
            void main() {
              vec3 c = texture2D(uTexSampler, vUv).rgb;
              vec3 n = texture2D(uTexSampler, vUv + vec2(0.0, uTexel.y)).rgb;
              vec3 s = texture2D(uTexSampler, vUv - vec2(0.0, uTexel.y)).rgb;
              vec3 e = texture2D(uTexSampler, vUv + vec2(uTexel.x, 0.0)).rgb;
              vec3 w = texture2D(uTexSampler, vUv - vec2(uTexel.x, 0.0)).rgb;
              vec3 blur = (n + s + e + w) * 0.25;
              vec3 diff = c - blur;
              float edge = smoothstep(0.01, 0.08, length(diff));
              vec3 clean = mix(mix(c, blur, 0.5 * uStrength), c, edge);
              vec3 sharp = clean + diff * edge * 1.8 * uStrength;
              gl_FragColor = vec4(clamp(sharp, 0.0, 1.0), 1.0);
            }
        """
    }
}
