package com.becommconcept.phototech.domain

import com.becommconcept.phototech.model.Flaw
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.model.PhotoQuality
import kotlin.math.sqrt

/** Mesure la qualité d'une photo et repère celles qui semblent ratées. */
object QualityJudge {
    /** Taille (grand côté) à laquelle les photos doivent être réduites avant la mesure. */
    const val MEASURE_SIZE = 512

    private const val TILES = 6
    private const val BLUR_LIMIT = 60f
    private const val FLAT_CONTRAST = 14f
    private const val SHORT_VIDEO_MS = 1500L

    /** [luma] : luminosité de chaque pixel (0 à 255), ligne par ligne. */
    fun measure(luma: IntArray, width: Int, height: Int): PhotoQuality? {
        if (width < 3 * TILES || height < 3 * TILES || luma.size < width * height) return null
        val histogram = IntArray(256)
        var sum = 0L
        var squares = 0L
        for (i in 0 until width * height) {
            val v = luma[i]
            histogram[v]++
            sum += v
            squares += v.toLong() * v
        }
        val n = width * height
        val mean = sum.toDouble() / n
        val std = sqrt((squares.toDouble() / n - mean * mean).coerceAtLeast(0.0))

        // Netteté par zone : une photo avec un arrière-plan flou mais un sujet net n'est pas ratée.
        val tiles = ArrayList<Float>(TILES * TILES)
        for (ty in 0 until TILES) for (tx in 0 until TILES) {
            val x0 = (tx * width / TILES).coerceAtLeast(1)
            val x1 = ((tx + 1) * width / TILES).coerceAtMost(width - 1)
            val y0 = (ty * height / TILES).coerceAtLeast(1)
            val y1 = ((ty + 1) * height / TILES).coerceAtMost(height - 1)
            var s = 0L
            var s2 = 0L
            for (y in y0 until y1) for (x in x0 until x1) {
                val i = y * width + x
                val l = 4 * luma[i] - luma[i - 1] - luma[i + 1] - luma[i - width] - luma[i + width]
                s += l
                s2 += l.toLong() * l
            }
            val count = ((x1 - x0) * (y1 - y0)).coerceAtLeast(1)
            val m = s.toDouble() / count
            tiles += (s2.toDouble() / count - m * m).toFloat()
        }
        // 3e zone la plus nette : ignore un détail isolé (date incrustée, reflet).
        val sharpness = tiles.sortedDescending()[2]
        return PhotoQuality(
            sharpness, mean.toFloat(), std.toFloat(),
            percentile(histogram, n, 0.05), percentile(histogram, n, 0.95),
        )
    }

    private fun percentile(histogram: IntArray, total: Int, part: Double): Int {
        val target = (total * part).toInt()
        var seen = 0
        for (v in histogram.indices) {
            seen += histogram[v]
            if (seen > target) return v
        }
        return 255
    }

    /**
     * Défaut principal d'une vidéo : trop courte, noire ou unie du début à la fin.
     * [q] mesure la meilleure des images prélevées. Le flou n'est pas jugé : une image en mouvement est souvent floue.
     */
    private fun videoFlaw(video: Photo, q: PhotoQuality): Flaw? = when {
        video.durationMs in 1 until SHORT_VIDEO_MS -> Flaw.ACCIDENTAL
        q.brightness < 30 && q.high < 75 -> Flaw.DARK
        q.contrast < FLAT_CONTRAST && q.sharpness < 2 * BLUR_LIMIT -> Flaw.ACCIDENTAL
        else -> null
    }

    /** Défaut principal d'une photo ou d'une vidéo, ou null si elle semble réussie. */
    fun flaw(photo: Photo, q: PhotoQuality): Flaw? = when {
        // Captures et images de messageries ont leur propre catégorie de nettoyage.
        photo.isScreenshot || photo.messagingSource != null -> null
        photo.isVideo -> videoFlaw(photo, q)
        q.brightness < 30 && q.high < 75 -> Flaw.DARK
        q.brightness > 225 && q.low > 180 && q.sharpness < 4 * BLUR_LIMIT -> Flaw.BRIGHT
        q.contrast < FLAT_CONTRAST && q.sharpness < 2 * BLUR_LIMIT -> Flaw.ACCIDENTAL
        // Une petite image agrandie paraît floue sans être ratée.
        q.sharpness < BLUR_LIMIT && minOf(photo.width, photo.height) >= MEASURE_SIZE -> Flaw.BLURRY
        else -> null
    }
}
