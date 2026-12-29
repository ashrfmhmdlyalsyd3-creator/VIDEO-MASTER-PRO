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
fun Enhance(strength: Float) = Fx(0, strength)

/** One shader for clean-up (mode 0) and the style effects, numbered as in [EFFECTS]. */
class Fx(private val mode: Int, private val strength: Float) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Program(useHdr, mode, strength)

    private class Program(useHdr: Boolean, private val mode: Int, private val strength: Float) : BaseGlShaderProgram(useHdr, 1) {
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
                program.setFloatUniform("uMode", mode.toFloat())
                program.setFloatUniform("uTime", (presentationTimeUs % 10_000_000L) / 1_000_000f)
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
            uniform float uMode;
            uniform float uTime;
            varying vec2 vUv;
            vec3 px(vec2 p) { return texture2D(uTexSampler, p).rgb; }
            float noise(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }
            bool is(float m) { return abs(uMode - m) < 0.5; }
            void main() {
              vec2 uv = vUv;
              if (is(11.0) && uv.x > 0.5) uv.x = 1.0 - uv.x;
              if (is(12.0)) { vec2 cell = uTexel * 14.0; uv = (floor(uv / cell) + 0.5) * cell; }
              if (is(10.0)) {
                float band = floor(uv.y * 18.0);
                if (noise(vec2(band, floor(uTime * 8.0))) > 0.82) uv.x += (noise(vec2(floor(uTime * 8.0), band)) - 0.5) * 0.12;
              }
              vec3 c = px(uv);
              if (is(0.0)) {
                vec3 blur = (px(uv + vec2(0.0, uTexel.y)) + px(uv - vec2(0.0, uTexel.y)) +
                             px(uv + vec2(uTexel.x, 0.0)) + px(uv - vec2(uTexel.x, 0.0))) * 0.25;
                vec3 diff = c - blur;
                float edge = smoothstep(0.01, 0.08, length(diff));
                c = mix(mix(c, blur, 0.5 * uStrength), c, edge) + diff * edge * 1.8 * uStrength;
              } else if (is(14.0)) {
                vec3 sum = c;
                float total = 1.0;
                for (int x = -2; x <= 2; x++) {
                  for (int y = -2; y <= 2; y++) {
                    vec3 n = px(uv + vec2(float(x), float(y)) * uTexel);
                    float weight = exp(-dot(n - c, n - c) / (0.002 + 0.02 * uStrength));
                    sum += n * weight;
                    total += weight;
                  }
                }
                c = sum / total;
              } else if (is(7.0)) {
                c *= 1.0 - uStrength * smoothstep(0.3, 0.75, distance(vUv, vec2(0.5)));
              } else if (is(8.0)) {
                c += (noise(vUv + fract(uTime)) - 0.5) * 0.18;
              } else if (is(9.0)) {
                c = vec3(px(uv + vec2(0.006, 0.0)).r, c.g, px(uv - vec2(0.006, 0.0)).b);
                c *= 0.9 + 0.1 * sin(vUv.y * 700.0 + uTime * 12.0);
                c += (noise(vUv + fract(uTime)) - 0.5) * 0.08;
              } else if (is(10.0)) {
                c.r = px(uv + vec2(0.012, 0.0)).r;
              } else if (is(15.0)) {
                float glow = 1.0 - smoothstep(0.0, 0.8, distance(vUv, vec2(0.5 + 0.5 * sin(uTime * 0.9), 0.85)));
                c += vec3(1.0, 0.55, 0.2) * glow * 0.45;
              } else if (is(16.0)) {
                c += pow(max(0.0, sin(uTime * 6.2832)), 12.0) * 0.45;
              }
              gl_FragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
            }
        """
    }
}
