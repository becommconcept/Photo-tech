package com.becommconcept.phototech.domain

import com.becommconcept.phototech.model.PhotoFilter
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Réglages d'un filtre. Les valeurs par défaut ne changent rien à l'image.
 * Publics car les vidéos sont filtrées par la puce graphique, avec les mêmes réglages (FilterEffect sur Android).
 */
data class Recipe(
    /** 0 = gris, 1 = couleurs d'origine, plus de 1 = couleurs renforcées. */
    val saturation: Float = 1f,
    /** Multiplicateur de chaque couleur (rouge, vert, bleu), appliqué après la saturation. */
    val gain: Triple<Float, Float, Float> = Triple(1f, 1f, 1f),
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    /** Moins de 1 : éclaircit les tons moyens. */
    val gamma: Float = 1f,
    /** Remonte les noirs (aspect mat) et baisse les blancs, sur 255. */
    val fade: Float = 0f,
    /** Couleur ajoutée aux ombres et aux hautes lumières, sur 255. */
    val shadows: Triple<Float, Float, Float> = Triple(0f, 0f, 0f),
    val highlights: Triple<Float, Float, Float> = Triple(0f, 0f, 0f),
    val vignette: Float = 0f,
    val grain: Float = 0f,
    /** Renforce les détails par rapport à la luminosité des alentours (effet HDR). */
    val local: Float = 0f,
)

/** Luminosité des alentours : une image de luminosité très réduite et floutée. */
class LumaMap(val width: Int, val height: Int, val values: FloatArray)

/**
 * Applique les filtres à des pixels ARGB. Écrit sans dépendance au système,
 * et utilisable bande par bande pour les très grandes photos : le résultat est le même
 * pour l'aperçu et pour la photo entière.
 */
object FilterEngine {
    /** Grand côté de l'image réduite à fournir à [lumaMap]. */
    const val MAP_SIZE = 64

    fun recipe(f: PhotoFilter): Recipe = when (f) {
        PhotoFilter.MONO -> Recipe(saturation = 0f)
        PhotoFilter.MONO_CONTRAST -> Recipe(saturation = 0f, contrast = 1.45f, brightness = -4f)
        PhotoFilter.MONO_BLUE -> Recipe(
            saturation = 0f, contrast = 1.1f, gain = Triple(0.86f, 0.97f, 1.12f), shadows = Triple(0f, 6f, 26f),
        )
        PhotoFilter.SEPIA -> Recipe(
            saturation = 0f, gain = Triple(1.08f, 0.94f, 0.74f), shadows = Triple(22f, 10f, 0f),
        )
        PhotoFilter.VINTAGE -> Recipe(
            saturation = 0.72f, gain = Triple(1.06f, 1f, 0.86f), fade = 22f, contrast = 0.95f,
            shadows = Triple(10f, 4f, 14f), vignette = 0.3f,
        )
        PhotoFilter.POLAROID -> Recipe(
            saturation = 0.88f, brightness = 10f, contrast = 1.08f, fade = 16f,
            gain = Triple(1.04f, 1.01f, 0.95f), shadows = Triple(0f, 6f, 16f), highlights = Triple(8f, 4f, -10f),
        )
        PhotoFilter.FILM -> Recipe(saturation = 0.9f, contrast = 1.12f, fade = 10f, grain = 17f,
            shadows = Triple(0f, 5f, 8f), highlights = Triple(6f, 3f, -4f))
        PhotoFilter.SEVENTIES -> Recipe(
            saturation = 0.8f, gain = Triple(1.14f, 1f, 0.72f), fade = 18f, gamma = 0.95f, grain = 7f,
            shadows = Triple(16f, 6f, 0f),
        )
        PhotoFilter.WARM -> Recipe(gain = Triple(1.1f, 1.01f, 0.86f), saturation = 1.06f)
        PhotoFilter.COOL -> Recipe(gain = Triple(0.88f, 1f, 1.13f), saturation = 1.02f)
        PhotoFilter.VIVID -> Recipe(saturation = 1.45f, contrast = 1.1f)
        PhotoFilter.PASTEL -> Recipe(saturation = 0.68f, brightness = 16f, contrast = 0.86f, gamma = 0.88f, fade = 14f)
        PhotoFilter.SUNSET -> Recipe(
            saturation = 1.15f, gain = Triple(1.14f, 0.96f, 0.84f), shadows = Triple(18f, 0f, 24f),
            highlights = Triple(12f, 4f, -20f),
        )
        PhotoFilter.NEON -> Recipe(
            saturation = 1.7f, contrast = 1.2f, shadows = Triple(24f, 0f, 44f), highlights = Triple(-10f, 12f, 16f),
        )
        PhotoFilter.DRAMATIC -> Recipe(saturation = 0.72f, contrast = 1.35f, brightness = -10f, vignette = 0.45f, local = 0.35f)
        PhotoFilter.CINEMA -> Recipe(
            saturation = 0.92f, contrast = 1.12f, shadows = Triple(-10f, 8f, 20f), highlights = Triple(14f, 4f, -16f),
            vignette = 0.2f,
        )
        PhotoFilter.MATTE -> Recipe(saturation = 0.85f, contrast = 0.94f, fade = 30f)
        PhotoFilter.BRIGHT -> Recipe(gamma = 0.78f, brightness = 6f, saturation = 1.06f)
        PhotoFilter.VIGNETTE -> Recipe(vignette = 0.75f)
        PhotoFilter.HDR -> Recipe(saturation = 1.2f, local = 0.75f, contrast = 1.02f)
    }

    /** Prépare la luminosité des alentours à partir d'une version très réduite de la photo. */
    fun lumaMap(pixels: IntArray, width: Int, height: Int): LumaMap {
        var v = FloatArray(width * height) { luma(pixels[it]) }
        repeat(3) {
            val out = FloatArray(v.size)
            for (y in 0 until height) for (x in 0 until width) {
                var s = 0f
                var n = 0
                for (dy in -2..2) for (dx in -2..2) {
                    val xx = x + dx
                    val yy = y + dy
                    if (xx in 0 until width && yy in 0 until height) {
                        s += v[yy * width + xx]
                        n++
                    }
                }
                out[y * width + x] = s / n
            }
            v = out
        }
        return LumaMap(width, height, v)
    }

    private fun luma(p: Int): Float =
        ((p shr 16) and 0xFF) * 0.299f + ((p shr 8) and 0xFF) * 0.587f + (p and 0xFF) * 0.114f

    /**
     * Applique [filter] sur place aux lignes [firstRow] et suivantes d'une image de [width] × [height] pixels.
     * [pixels] ne contient que la bande à traiter ([rows] lignes). [intensity] va de 0 (original) à 1.
     */
    fun apply(
        filter: PhotoFilter,
        intensity: Float,
        pixels: IntArray,
        width: Int,
        height: Int,
        map: LumaMap,
        firstRow: Int = 0,
        rows: Int = height,
    ) {
        val r = recipe(filter)
        val mix = intensity.coerceIn(0f, 1f)
        if (mix == 0f) return
        val curve = FloatArray(256) { i ->
            var v = i / 255f
            v = v.pow(r.gamma)
            v = (v - 0.5f) * r.contrast + 0.5f
            v = v * 255f + r.brightness
            if (r.fade > 0f) v = r.fade + v * (255f - 1.6f * r.fade) / 255f
            v
        }
        val (gr, gg, gb) = r.gain
        val (sr, sg, sb) = r.shadows
        val (hr, hg, hb) = r.highlights
        // Le grain garde la même taille à l'écran quelle que soit la définition.
        val grainCell = (maxOf(width, height) / 1400f).coerceAtLeast(1f)
        for (row in 0 until rows) {
            val y = firstRow + row
            val ny = (y + 0.5f) / height
            for (x in 0 until width) {
                val i = row * width + x
                val p = pixels[i]
                val r0 = ((p shr 16) and 0xFF).toFloat()
                val g0 = ((p shr 8) and 0xFF).toFloat()
                val b0 = (p and 0xFF).toFloat()
                val l0 = r0 * 0.299f + g0 * 0.587f + b0 * 0.114f
                val nx = (x + 0.5f) / width

                var red = (l0 + (r0 - l0) * r.saturation) * gr
                var green = (l0 + (g0 - l0) * r.saturation) * gg
                var blue = (l0 + (b0 - l0) * r.saturation) * gb
                if (r.local > 0f) {
                    val around = sample(map, nx, ny)
                    // Renforce l'écart avec les alentours, éclaircit les ombres et retient les hautes lumières.
                    val d = (l0 - around) * r.local * 0.6f + (128f - around) * r.local * 0.35f
                    red += d
                    green += d
                    blue += d
                }
                red = curve[red.toInt().coerceIn(0, 255)]
                green = curve[green.toInt().coerceIn(0, 255)]
                blue = curve[blue.toInt().coerceIn(0, 255)]

                val t = l0 / 255f
                val dark = (1f - t) * (1f - t)
                val light = t * t
                red += sr * dark + hr * light
                green += sg * dark + hg * light
                blue += sb * dark + hb * light

                if (r.vignette > 0f) {
                    val dx = (nx - 0.5f) * 2f
                    val dy = (ny - 0.5f) * 2f
                    val d2 = (dx * dx + dy * dy) / 2f
                    val k = 1f - r.vignette * d2 * d2.coerceAtMost(1f).pow(0.4f)
                    red *= k
                    green *= k
                    blue *= k
                }
                if (r.grain > 0f) {
                    val g = noise((x / grainCell).toInt(), (y / grainCell).toInt()) * r.grain
                    red += g
                    green += g
                    blue += g
                }
                val ri = (r0 + (red.coerceIn(0f, 255f) - r0) * mix).roundToInt()
                val gi = (g0 + (green.coerceIn(0f, 255f) - g0) * mix).roundToInt()
                val bi = (b0 + (blue.coerceIn(0f, 255f) - b0) * mix).roundToInt()
                pixels[i] = (p and (0xFF shl 24)) or (ri shl 16) or (gi shl 8) or bi
            }
        }
    }

    private fun sample(m: LumaMap, nx: Float, ny: Float): Float {
        val fx = (nx * m.width - 0.5f).coerceIn(0f, m.width - 1f)
        val fy = (ny * m.height - 0.5f).coerceIn(0f, m.height - 1f)
        val x0 = fx.toInt()
        val y0 = fy.toInt()
        val x1 = (x0 + 1).coerceAtMost(m.width - 1)
        val y1 = (y0 + 1).coerceAtMost(m.height - 1)
        val ax = fx - x0
        val ay = fy - y0
        val top = m.values[y0 * m.width + x0] * (1 - ax) + m.values[y0 * m.width + x1] * ax
        val bottom = m.values[y1 * m.width + x0] * (1 - ax) + m.values[y1 * m.width + x1] * ax
        return top * (1 - ay) + bottom * ay
    }

    /** Bruit pseudo-aléatoire stable, entre -1 et 1. */
    private fun noise(x: Int, y: Int): Float {
        var h = x * 374761393 + y * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) and 0xFFFF) / 32767.5f - 1f
    }
}
