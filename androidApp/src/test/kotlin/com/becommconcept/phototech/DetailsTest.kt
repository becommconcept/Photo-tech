package com.becommconcept.phototech

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.becommconcept.phototech.android.DetailsReader
import com.becommconcept.phototech.domain.DetailsFormatter
import com.becommconcept.phototech.model.GeoPoint
import com.becommconcept.phototech.model.LocalMoment
import com.becommconcept.phototech.model.MediaDetails
import com.becommconcept.phototech.model.Photo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Panneau « Informations ». */
class DetailsFormatterTest {
    private fun all(photo: Photo, d: MediaDetails) =
        DetailsFormatter.sections(photo, d).flatMap { it.rows }.associate { it.label to it.value }

    @Test
    fun `une photo complete`() {
        val rows = all(
            testPhoto(1, 2025, 6, 1),
            MediaDetails(
                takenAt = LocalMoment(2025, 6, 1, 9, 5), location = GeoPoint(-33.8568, 151.2153),
                make = "samsung", model = "SM-S921B", aperture = 1.8, exposureSeconds = 1 / 250.0, iso = 50,
                focalMm = 5.4, focal35Mm = 24, flashFired = false,
            ),
        )
        assertEquals("1 juin 2025 à 9:05", rows["Date"])
        assertEquals("33,85680° S, 151,21530° E", rows["Position GPS"])
        assertEquals("Samsung SM-S921B", rows["Appareil"])
        assertEquals("f/1,8", rows["Ouverture"])
        assertEquals("1/250 s", rows["Vitesse"])
        assertEquals("5,4 mm (équiv. 24 mm)", rows["Focale"])
        assertEquals("Non déclenché", rows["Flash"])
        assertEquals("4000 × 3000 (12 Mpx)", rows["Dimensions"])
        assertFalse("Durée" in rows)
    }

    @Test
    fun `ce qui manque est explique`() {
        val photo = testPhoto(1, 2025, 6, 1)
        val notes = DetailsFormatter.sections(photo, MediaDetails()).mapNotNull { it.note }
        assertEquals(listOf("Aucune position dans ce fichier.", "Aucune information d'appareil dans cette photo."), notes)
        val hidden = DetailsFormatter.sections(photo, MediaDetails(locationAllowed = false)).first().note!!
        assertTrue(hidden.startsWith("Position non lisible"))
    }

    @Test
    fun `valeurs particulieres`() {
        assertEquals("2,5 s", DetailsFormatter.exposure(2.5))
        assertEquals("Google Pixel 9", DetailsFormatter.device("Google", "Google Pixel 9"))
        assertEquals("Apple", DetailsFormatter.device("Apple", null))
        assertNull(DetailsFormatter.device(null, null))
        assertEquals(LocalMoment(2025, 6, 1, 14, 32), DetailsReader.parseExifDate("2025-06-01T14:32:10+0200"))
        assertNull(DetailsReader.parseExifDate("0000:00:00 00:00:00"))
        assertNull(DetailsReader.parseExifDate("    :  :     :  :  "))
    }
}

/** Lecture dans de vrais fichiers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DetailsReaderTest {
    private val context get() = RuntimeEnvironment.getApplication()

    private fun read(photo: Photo, file: File) = DetailsReader(context).read(photo, Uri.fromFile(file))

    private fun jpeg(vararg tags: Pair<String, String>) = File(context.cacheDir, "photo.jpg").also { f ->
        f.outputStream().use { Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        ExifInterface(f).apply { tags.forEach { (k, v) -> setAttribute(k, v) } }.saveAttributes()
    }

    @Test
    fun `photo avec EXIF`() {
        shadowOf(context).grantPermissions(Manifest.permission.ACCESS_MEDIA_LOCATION)
        val file = jpeg(
            ExifInterface.TAG_DATETIME_ORIGINAL to "2025:06:01 14:32:10",
            ExifInterface.TAG_MAKE to "Canon", ExifInterface.TAG_MODEL to "Canon EOS R6",
            ExifInterface.TAG_F_NUMBER to "2.8", ExifInterface.TAG_EXPOSURE_TIME to "0.004",
            ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY to "400", ExifInterface.TAG_FLASH to "25",
        )
        val d = read(testPhoto(1, 2025, 6, 1), file)
        assertEquals(LocalMoment(2025, 6, 1, 14, 32), d.takenAt)
        assertEquals("Canon EOS R6", d.model)
        assertEquals(2.8, d.aperture!!, 0.001)
        assertEquals(0.004, d.exposureSeconds!!, 0.0001)
        assertEquals(400, d.iso)
        assertEquals(true, d.flashFired)
        assertNull(d.location)
        assertTrue(d.locationAllowed)
    }

    @Test
    fun `photo sans EXIF ou illisible`() {
        listOf(jpeg(), File(context.cacheDir, "vide.jpg").apply { writeBytes(ByteArray(0)) }, File("/absent.jpg")).forEach { f ->
            val d = read(testPhoto(1, 2025, 6, 1), f)
            assertNull(d.takenAt)
            assertNull(d.model)
            assertNull(d.flashFired)
            assertEquals(2025, d.galleryDate!!.year)
            assertFalse(d.locationAllowed)
        }
    }

    @Test
    fun `video`() {
        val file = File(context.cacheDir, "film.mp4")
        javaClass.getResourceAsStream("/details.mp4")!!.use { input -> file.outputStream().use(input::copyTo) }
        val d = read(testPhoto(2, 2025, 6, 1, mime = "video/mp4"), file)
        assertEquals("video/avc", d.videoCodec)
        assertEquals(25.0, d.framesPerSecond!!, 0.1)
        assertEquals("audio/mp4a-latm", d.audioCodec)
        assertEquals(1, d.audioChannels)
        assertEquals("Google", d.make)
        assertEquals("Pixel 9", d.model)
        assertEquals(2025, d.takenAt!!.year)
        assertFalse(d.hdr)
    }
}
