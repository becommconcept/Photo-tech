package com.becommconcept.phototech.android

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
import androidx.media3.effect.GlShaderProgram
import com.becommconcept.phototech.domain.FilterEngine
import com.becommconcept.phototech.domain.Recipe
import com.becommconcept.phototech.model.PhotoFilter

/** Un des 20 filtres appliqué à une vidéo par la puce graphique, avec les mêmes calculs que FilterEngine pour les photos. */
@OptIn(UnstableApi::class)
class FilterEffect(private val filter: PhotoFilter, private val intensity: Float) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        FilterShader(FilterEngine.recipe(filter), intensity.coerceIn(0f, 1f), useHdr)
}

@OptIn(UnstableApi::class)
private class FilterShader(recipe: Recipe, intensity: Float, useHdr: Boolean) : BaseGlShaderProgram(useHdr, 1) {
    private val program: GlProgram = try {
        GlProgram(VERTEX, FRAGMENT)
    } catch (e: GlUtil.GlException) {
        throw VideoFrameProcessingException(e)
    }

    init {
        program.setBufferAttribute(
            "aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
        )
        floatUniforms(recipe, intensity).forEach { (name, value) -> program.setFloatUniform(name, value) }
        vectorUniforms(recipe).forEach { (name, value) -> program.setFloatsUniform(name, value) }
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        program.setFloatsUniform("uSize", floatArrayOf(inputWidth.toFloat(), inputHeight.toFloat()))
        return Size(inputWidth, inputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            program.use()
            program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            // Le grain bouge d'une image à l'autre, comme sur une vraie pellicule.
            program.setFloatUniform("uSeed", (presentationTimeUs / 1000 % 1000) / 1000f)
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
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

private fun Triple<Float, Float, Float>.toArray() = floatArrayOf(first, second, third)

internal fun floatUniforms(r: Recipe, intensity: Float): Map<String, Float> = mapOf(
    "uSaturation" to r.saturation, "uBrightness" to r.brightness, "uContrast" to r.contrast, "uGamma" to r.gamma,
    "uFade" to r.fade, "uVignette" to r.vignette, "uGrain" to r.grain, "uLocal" to r.local, "uMix" to intensity,
)

internal fun vectorUniforms(r: Recipe): Map<String, FloatArray> =
    mapOf("uGain" to r.gain.toArray(), "uShadows" to r.shadows.toArray(), "uHighlights" to r.highlights.toArray())

internal const val VERTEX = """
attribute vec4 aFramePosition;
varying vec2 vCoord;
void main() {
  gl_Position = aFramePosition;
  vCoord = aFramePosition.xy * 0.5 + 0.5;
}
"""

/** Même suite d'opérations que FilterEngine.apply, sur des couleurs de 0 à 255. */
internal const val FRAGMENT = """
precision highp float;
varying vec2 vCoord;
uniform sampler2D uTexSampler;
uniform vec2 uSize;
uniform float uSeed;
uniform float uSaturation;
uniform float uBrightness;
uniform float uContrast;
uniform float uGamma;
uniform float uFade;
uniform float uVignette;
uniform float uGrain;
uniform float uLocal;
uniform float uMix;
uniform vec3 uGain;
uniform vec3 uShadows;
uniform vec3 uHighlights;

float luma(vec3 c) { return dot(c, vec3(0.299, 0.587, 0.114)); }

// Luminosite des alentours : moyenne ponderee sur environ un dixieme de l'image.
float around() {
  vec2 unit = vec2(max(uSize.x, uSize.y)) / uSize * 0.026;
  float sum = 0.0;
  float weights = 0.0;
  for (int y = -3; y <= 3; y++) {
    for (int x = -3; x <= 3; x++) {
      vec2 d = vec2(float(x), float(y));
      float w = exp(-dot(d, d) * 0.24);
      vec2 at = clamp(vCoord + d * unit, 0.0, 1.0);
      sum += w * luma(texture2D(uTexSampler, at).rgb) * 255.0;
      weights += w;
    }
  }
  return sum / weights;
}

float noise(vec2 cell) {
  return fract(sin(dot(cell, vec2(12.9898, 78.233)) + uSeed * 43.0) * 43758.5453) * 2.0 - 1.0;
}

void main() {
  vec4 source = texture2D(uTexSampler, vCoord);
  vec3 original = clamp(source.rgb, 0.0, 1.0) * 255.0;
  float l = luma(original);
  vec3 c = mix(vec3(l), original, uSaturation) * uGain;
  if (uLocal > 0.0) {
    float a = around();
    c += (l - a) * uLocal * 0.6 + (128.0 - a) * uLocal * 0.35;
  }
  c = pow(clamp(c / 255.0, 0.0, 1.0), vec3(uGamma));
  c = ((c - 0.5) * uContrast + 0.5) * 255.0 + uBrightness;
  if (uFade > 0.0) c = uFade + c * (255.0 - 1.6 * uFade) / 255.0;
  float t = l / 255.0;
  c += uShadows * (1.0 - t) * (1.0 - t) + uHighlights * t * t;
  if (uVignette > 0.0) {
    vec2 d = (vCoord - 0.5) * 2.0;
    float d2 = dot(d, d) / 2.0;
    c *= 1.0 - uVignette * d2 * pow(min(d2, 1.0), 0.4);
  }
  if (uGrain > 0.0) {
    float cell = max(max(uSize.x, uSize.y) / 1400.0, 1.0);
    c += noise(floor(vCoord * uSize / cell)) * uGrain;
  }
  gl_FragColor = vec4(mix(original, clamp(c, 0.0, 255.0), uMix) / 255.0, source.a);
}
"""
