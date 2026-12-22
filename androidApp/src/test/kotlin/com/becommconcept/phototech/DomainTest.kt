package com.becommconcept.phototech

import com.becommconcept.phototech.domain.FilterEngine
import com.becommconcept.phototech.domain.MemoryMaker
import com.becommconcept.phototech.domain.QualityJudge
import com.becommconcept.phototech.model.Day
import com.becommconcept.phototech.model.Flaw
import com.becommconcept.phototech.model.MemoryKind
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.model.PhotoFilter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Random

fun testPhoto(id: Long, year: Int, month: Int, day: Int, folder: String = "DCIM/Camera/", mime: String = "image/jpeg") = Photo(
    id = id, uri = "content://media/external/images/media/$id", name = "IMG_$id.jpg", sizeBytes = 4_000_000,
    dateTakenMillis = Calendar.getInstance().apply { clear(); set(year, month - 1, day, 12, 0) }.timeInMillis + id * 1000,
    dateModifiedSeconds = 1, year = year, month = month, day = day, width = 4000, height = 3000, folder = folder, mimeType = mime,
)

class DomainTest {
    private val w = 512
    private val h = 384
    private val photo = testPhoto(1, 2025, 6, 1)

    private fun flaw(p: Photo = photo, pixel: (Int, Int) -> Int): Flaw? {
        val luma = IntArray(w * h) { pixel(it % w, it / w).coerceIn(0, 255) }
        return QualityJudge.flaw(p, QualityJudge.measure(luma, w, h)!!)
    }

    private fun checker(x: Int, y: Int) = if ((x / 16 + y / 16) % 2 == 0) 60 else 190
    private fun smooth(x: Int, y: Int) = (128 + 90 * Math.sin(x / 60.0) * Math.cos(y / 60.0)).toInt()

    @Test
    fun `une photo nette est gardee et une photo floue est signalee`() {
        assertNull(flaw(pixel = ::checker))
        assertEquals(Flaw.BLURRY, flaw(pixel = ::smooth))
    }

    @Test
    fun `un sujet net devant un fond flou n'est pas rate`() {
        assertNull(flaw { x, y -> if (x in 180..330 && y in 100..280) checker(x, y) else smooth(x, y) })
    }

    @Test
    fun `photos sombres surexposees et accidentelles`() {
        assertEquals(Flaw.DARK, flaw { x, _ -> 5 + x % 7 })
        assertEquals(Flaw.BRIGHT, flaw { x, _ -> 245 + x / 100 })
        assertEquals(Flaw.ACCIDENTAL, flaw { x, _ -> 110 + x / 60 })
        // Scène de nuit avec des lumières : volontaire.
        assertNull(flaw { x, y -> if ((x / 8) % 5 == 0 && (y / 8) % 3 == 0) 230 else 12 })
    }

    @Test
    fun `captures videos et messageries ne sont jamais ratees`() {
        assertNull(flaw(testPhoto(1, 2025, 1, 1, folder = "Pictures/Screenshots/"), ::smooth))
        assertNull(flaw(testPhoto(1, 2025, 1, 1, folder = "Pictures/WhatsApp/"), ::smooth))
        assertNull(flaw(testPhoto(1, 2025, 1, 1, mime = "video/mp4"), ::smooth))
    }

    // ---- Filtres ----

    private val noise = Random(1).let { r -> IntArray(120 * 90) { (0xFF shl 24) or r.nextInt(0x1000000) } }
    private val map = FilterEngine.lumaMap(IntArray(16 * 12) { noise[it * 7] }, 16, 12)

    @Test
    fun `il y a vingt filtres et chacun change l'image`() {
        assertEquals(20, PhotoFilter.entries.size)
        PhotoFilter.entries.forEach { f ->
            val out = noise.copyOf().also { FilterEngine.apply(f, 1f, it, 120, 90, map) }
            assertFalse(f.name, out.contentEquals(noise))
            assertTrue(f.name, out.all { it ushr 24 == 0xFF })
            val none = noise.copyOf().also { FilterEngine.apply(f, 0f, it, 120, 90, map) }
            assertArrayEquals(f.name, noise, none)
        }
    }

    @Test
    fun `traiter par bandes donne la meme image`() {
        PhotoFilter.entries.forEach { f ->
            val whole = noise.copyOf().also { FilterEngine.apply(f, 0.7f, it, 120, 90, map) }
            val strips = (0 until 90 step 32).flatMap { y ->
                val rows = minOf(32, 90 - y)
                noise.copyOfRange(y * 120, (y + rows) * 120)
                    .also { FilterEngine.apply(f, 0.7f, it, 120, 90, map, firstRow = y, rows = rows) }.toList()
            }
            assertArrayEquals(f.name, whole, strips.toIntArray())
        }
    }

    @Test
    fun `le noir et blanc est neutre`() {
        val out = noise.copyOf().also { FilterEngine.apply(PhotoFilter.MONO, 1f, it, 120, 90, map) }
        assertTrue(out.all { (it shr 16 and 0xFF) == (it and 0xFF) && (it shr 8 and 0xFF) == (it and 0xFF) })
    }

    // ---- Souvenirs ----

    @Test
    fun `les annees sont comptees meme autour du premier janvier`() {
        val newYear = Day(2027, 1, 1)
        assertEquals(1, MemoryMaker.yearsBetween(testPhoto(1, 2025, 12, 31), newYear))
        assertEquals(1, MemoryMaker.yearsBetween(testPhoto(1, 2026, 1, 3), newYear))
        assertEquals(0, MemoryMaker.yearsBetween(testPhoto(1, 2026, 12, 30), newYear))
        assertNull(MemoryMaker.yearsBetween(testPhoto(1, 2025, 12, 20), newYear))
        assertEquals(2, MemoryMaker.yearsBetween(testPhoto(1, 2024, 2, 29), Day(2026, 3, 1)))
    }

    @Test
    fun `souvenir il y a un an sans capture d'ecran`() {
        val photos = (1L..4L).map { testPhoto(it, 2025, 12, 21) } +
            testPhoto(9, 2025, 12, 21, folder = "Pictures/Screenshots/") + testPhoto(10, 2025, 7, 1)
        val memories = MemoryMaker.make(photos, emptyMap(), emptyMap(), emptyList(), Day(2026, 12, 22))
        assertEquals(listOf("Il y a un an"), memories.map { it.title })
        assertEquals(MemoryKind.ANNIVERSARY, memories[0].kind)
        assertEquals(listOf(1L, 2L, 3L, 4L), memories[0].photos.map { it.id })
    }

    @Test
    fun `le diaporama est limite et reste dans l'ordre`() {
        val photos = (1L..200L).map { testPhoto(it, 2025, 6, 1) }
        val h = MemoryMaker.highlights(photos, emptyMap())
        assertEquals(30, h.size)
        assertEquals(h.sortedBy { it.dateTakenMillis }, h)
    }
}
