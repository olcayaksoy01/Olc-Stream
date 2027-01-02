package com.olcayaksoy01.olcstream.player

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import com.olcayaksoy01.olcstream.data.Enhance

/** Olc Enhance'in rengi ve keskinliği. Ayar her karede okunur, değişince yayın yeniden açılmaz. */
@OptIn(UnstableApi::class)
class PictureEffect(private val enhance: () -> Enhance) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean) = Shader(enhance, useHdr)

    class Shader(private val enhance: () -> Enhance, isHdr: Boolean) : BaseGlShaderProgram(isHdr, 1) {
        private val program = try { GlProgram(VERTEX, FRAGMENT).apply { setBufferAttribute("place", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE) } } catch (error: GlUtil.GlException) { throw VideoFrameProcessingException(error) }

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            program.setFloatsUniform("pixel", floatArrayOf(1f / inputWidth, 1f / inputHeight))
            return Size(inputWidth, inputHeight)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            val plan = enhance()
            val color = if (plan.isOn) plan.colorStrength.factor else 0f
            try {
                program.use()
                program.setSamplerTexIdUniform("picture", inputTexId, 0)
                program.setFloatUniform("contrast", 1 + plan.color.contrast * color)
                program.setFloatUniform("saturation", 1 + plan.color.saturation * color)
                program.setFloatUniform("sharpness", if (plan.isOn && plan.sharpens) 0.25f * plan.sharpness.factor else 0f)
                program.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GlUtil.checkGlError()
            } catch (error: GlUtil.GlException) { throw VideoFrameProcessingException(error, presentationTimeUs) }
        }

        override fun release() {
            super.release()
            try { program.delete() } catch (error: GlUtil.GlException) { throw VideoFrameProcessingException(error) }
        }
    }

    private companion object {
        const val VERTEX = "attribute vec4 place; varying vec2 at; void main() { gl_Position = place; at = place.xy * 0.5 + 0.5; }"
        // Keskinlik yalnızca çevresinden farklı noktalarda artar, sonuç komşuların aralığından taşmaz: kenarlarda beyaz çizgi çıkmaz.
        const val FRAGMENT = """
precision mediump float;
varying highp vec2 at;
uniform sampler2D picture;
uniform highp vec2 pixel;
uniform float contrast;
uniform float saturation;
uniform float sharpness;
void main() {
    vec4 source = texture2D(picture, at);
    vec3 color = source.rgb;
    if (sharpness > 0.0) {
        vec3 a = texture2D(picture, at + vec2(pixel.x, 0.0)).rgb;
        vec3 b = texture2D(picture, at - vec2(pixel.x, 0.0)).rgb;
        vec3 c = texture2D(picture, at + vec2(0.0, pixel.y)).rgb;
        vec3 d = texture2D(picture, at - vec2(0.0, pixel.y)).rgb;
        vec3 low = min(color, min(min(a, b), min(c, d)));
        vec3 high = max(color, max(max(a, b), max(c, d)));
        color = clamp(color + sharpness * (4.0 * color - a - b - c - d), low - 0.02, high + 0.02);
    }
    float light = dot(color, vec3(0.2126, 0.7152, 0.0722));
    color = mix(vec3(light), color, saturation);
    // Siyahlar ezilmesin diye kontrast orta tonda artar, uçlarda söner.
    color += (color - 0.5) * (contrast - 1.0) * 4.0 * color * (1.0 - color) * 2.0;
    gl_FragColor = vec4(clamp(color, 0.0, 1.0), source.a);
}
"""
    }
}
