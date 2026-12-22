package com.becommconcept.phototech

import android.app.Application
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import com.becommconcept.phototech.android.ActivityBridge
import com.becommconcept.phototech.android.AndroidVaultStore
import com.becommconcept.phototech.android.MediaWriter
import com.becommconcept.phototech.android.Mp4Location
import com.becommconcept.phototech.android.VaultCrypto
import com.becommconcept.phototech.android.VaultDataSource
import com.becommconcept.phototech.android.VideoFrames
import com.becommconcept.phototech.domain.DuplicateFinder
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.domain.MemoryMaker
import com.becommconcept.phototech.domain.QualityJudge
import com.becommconcept.phototech.model.Day
import com.becommconcept.phototech.model.Flaw
import com.becommconcept.phototech.model.GeoPoint
import com.becommconcept.phototech.model.PhotoQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.Random

private fun testVideo(id: Long, durationMs: Long = 10_000, size: Long = 4_000_000) =
    testPhoto(id, 2025, 6, 1, mime = "video/mp4").copy(name = "VID_$id.mp4", durationMs = durationMs, sizeBytes = size)

/** Règles de tri propres aux vidéos. */
class VideoRulesTest {
    private val scene = listOf(0x0F0F_3C3C_55AA_1234L, 0x1234_5678_9ABC_DEF0L, 0x00FF_FF00_F0F0_0F0FL)

    @Test
    fun `une video recue par messagerie rejoint l'original, qui est conseille`() {
        val original = testVideo(1, 10_000, 40_000_000)
        val received = testVideo(2, 10_080, 3_000_000).copy(width = 848, height = 478, dateTakenMillis = 5, folder = "WhatsApp Video/")
        val group = DuplicateFinder.similarVideos(mapOf(original to scene, received to scene.map { it xor 3L }), 8).single()
        assertEquals(setOf(1L, 2L), group.photos.map { it.id }.toSet())
        assertEquals(1L, group.keep.id)
    }

    @Test
    fun `des videos de duree ou d'images differentes ne sont pas regroupees`() {
        val a = testVideo(1, 10_000)
        assertTrue(DuplicateFinder.similarVideos(mapOf(a to scene, testVideo(2, 11_000) to scene), 8).isEmpty())
        // Une seule des trois images suffit à les distinguer.
        val other = scene.take(2) + scene[2].inv()
        assertTrue(DuplicateFinder.similarVideos(mapOf(a to scene, testVideo(2) to other), 12).isEmpty())
        // Deux vidéos noires se ressemblent sans être les mêmes.
        val black = listOf(0L, 0L, 0L)
        assertTrue(DuplicateFinder.similarVideos(mapOf(a to black, testVideo(2) to black), 8).isEmpty())
    }

    @Test
    fun `seules les videos de meme duree sont comparees`() {
        val list = listOf(testVideo(1, 10_000), testVideo(2, 10_400), testVideo(3, 20_000), testVideo(4, 300), testVideo(5, 300), testPhoto(6, 2025, 1, 1))
        assertEquals(listOf(1L, 2L), DuplicateFinder.sameDurationCandidates(list).map { it.id })
        assertTrue(DuplicateFinder.sameDurationCandidates(list, exclude = setOf(2)).isEmpty())
    }

    @Test
    fun `videos ratees`() {
        val normal = PhotoQuality(sharpness = 10f, brightness = 120f, contrast = 40f, low = 20, high = 220)
        assertNull("une image floue ne suffit pas", QualityJudge.flaw(testVideo(1), normal))
        assertEquals(Flaw.ACCIDENTAL, QualityJudge.flaw(testVideo(1, durationMs = 900), normal))
        assertNull("durée inconnue", QualityJudge.flaw(testVideo(1, durationMs = 0), normal))
        assertEquals(Flaw.DARK, QualityJudge.flaw(testVideo(1), PhotoQuality(5f, 8f, 3f, 2, 15)))
        assertNull(QualityJudge.flaw(testVideo(1, 900).copy(folder = "Pictures/WhatsApp/"), normal))
    }

    @Test
    fun `les souvenirs comptent les videos`() {
        val items = listOf(testPhoto(1, 2025, 12, 21), testPhoto(2, 2025, 12, 21), testPhoto(3, 2025, 12, 21, mime = "video/mp4"))
        val memory = MemoryMaker.make(items, emptyMap(), emptyMap(), emptyList(), Day(2026, 12, 22)).single()
        assertEquals(3, memory.photos.size)
        assertEquals("2 photos et 1 vidéo", Format.media(memory.photos))
    }

    @Test
    fun `les libelles s'accordent`() {
        assertEquals("1 vidéo gardée", Format.media(0, 1, "gardée"))
        assertEquals("1 photo et 1 vidéo gardées", Format.media(1, 1, "gardée"))
        assertEquals("0 photo", Format.media(emptyList()))
    }

    @Test
    fun `lecture de la position`() {
        assertEquals(GeoPoint(48.8584, 2.2945), VideoFrames.parseLocation("+48.8584+002.2945/"))
        assertEquals(GeoPoint(-33.8568, 151.2153), VideoFrames.parseLocation("-33.8568+151.2153+012.0/"))
        assertNull(VideoFrames.parseLocation("+00.0000+000.0000/"))
        assertNull(VideoFrames.parseLocation("inconnue"))
    }
}

/** Lecture à accès direct d'un fichier chiffré. */
class RandomReaderTest {
    @get:Rule
    val tmp = TemporaryFolder()
    private val key = VaultCrypto.newKey()
    private val mega = 1 shl 20

    private fun sealed(content: ByteArray): File =
        tmp.newFile().apply { outputStream().use { VaultCrypto.encrypt(key, "v", content.inputStream(), it) } }

    @Test
    fun `chaque position redonne le contenu d'origine`() {
        val random = Random(4)
        listOf(0, 1, mega - 1, mega, mega + 1, 2 * mega, 3 * mega + 17).forEach { size ->
            val content = ByteArray(size).also(random::nextBytes)
            VaultCrypto.RandomReader(key, "v", sealed(content)).use { r ->
                assertEquals(size.toLong(), r.length)
                assertEquals(-1, r.read(size.toLong(), ByteArray(4), 0, 4))
                val starts = listOf(0, size / 2, size - 1, mega - 2, mega, 0).filter { it in 0 until size }
                starts.forEach { start ->
                    val out = ByteArray(minOf(5000, size - start))
                    var n = 0
                    while (n < out.size) n += r.read((start + n).toLong(), out, n, out.size - n)
                    assertArrayEquals("$size à $start", content.copyOfRange(start, start + out.size), out)
                }
            }
        }
    }

    @Test
    fun `un fichier tronque ou modifie est refuse`() {
        val file = sealed(ByteArray(2 * mega + 50) { it.toByte() })
        RandomAccessFile(file, "rw").use { it.setLength(12L + 2 * (mega + 20)) }
        VaultCrypto.RandomReader(key, "v", file).use { r ->
            assertEquals(10, r.read(0, ByteArray(10), 0, 10))
            assertThrows(Exception::class.java) { r.read(mega.toLong(), ByteArray(10), 0, 10) }
        }
        RandomAccessFile(file, "rw").use { it.seek(100); it.write(1) }
        VaultCrypto.RandomReader(key, "v", file).use { r ->
            assertThrows(Exception::class.java) { r.read(0, ByteArray(10), 0, 10) }
        }
    }
}

/** Retrait de la position GPS des fichiers MP4. */
class Mp4LocationTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun box(type: String, vararg content: ByteArray): ByteArray {
        val size = content.sumOf { it.size } + 8
        return ByteBuffer.allocate(size).putInt(size).put(type.toByteArray(Charsets.ISO_8859_1)).apply { content.forEach(::put) }.array()
    }

    private fun int(v: Int) = ByteBuffer.allocate(4).putInt(v).array()
    private fun text(s: String) = s.toByteArray(Charsets.ISO_8859_1)
    private val position = "+48.8584+002.2945/"
    private val media = box("mdat", ByteArray(5000) { 7 })

    private fun file(vararg moov: ByteArray): File =
        tmp.newFile().apply { writeBytes(box("ftyp", text("isom")) + media + box("moov", box("mvhd", ByteArray(100)), *moov)) }

    private fun find(f: File) = RandomAccessFile(f, "r").use { Mp4Location.find(it.channel) }

    private fun assertStripped(f: File, vararg gone: String) {
        assertEquals(Mp4Location.Found.TAGS, find(f))
        val before = f.readBytes()
        assertTrue(Mp4Location.strip(f))
        val after = f.readBytes()
        assertEquals("la taille ne change pas", before.size, after.size)
        assertArrayEquals("l'image et le son non plus", before.copyOf(12 + media.size), after.copyOf(12 + media.size))
        gone.forEach { assertFalse(it, it in String(after, Charsets.ISO_8859_1)) }
        assertEquals(Mp4Location.Found.NONE, find(f))
    }

    @Test
    fun `etiquette Android`() = assertStripped(
        file(box("udta", box("\u00A9xyz", byteArrayOf(0, 18, 0x15, 0xC7.toByte()), text(position)), box("\u00A9nam", text("Vacances")))),
        position,
    )

    @Test
    fun `etiquette 3GP`() = assertStripped(file(box("udta", box("loci", int(0), text("lieu"), int(123)))), "lieu")

    @Test
    fun `etiquettes d'un iPhone, les autres sont gardees`() {
        fun key(name: String) = int(name.length + 8) + text("mdta") + text(name)
        fun item(index: Int, value: String) = int(24 + value.length) + int(index) + box("data", int(1), int(0), text(value))
        val meta = box(
            "meta", box("hdlr", ByteArray(24)),
            box("keys", int(0), int(2), key("com.apple.quicktime.make"), key("com.apple.quicktime.location.ISO6709")),
            box("ilst", item(1, "Apple"), item(2, position)),
        )
        val f = file(meta)
        assertStripped(f, position)
        assertTrue("Apple" in String(f.readBytes(), Charsets.ISO_8859_1))
    }

    @Test
    fun `fichiers sans position, d'un autre format, ou avec un trajet`() {
        assertEquals(Mp4Location.Found.NONE, find(file(box("udta", box("\u00A9nam", text("Vacances"))))))
        assertEquals(Mp4Location.Found.UNKNOWN_FORMAT, find(tmp.newFile().apply { writeBytes(ByteArray(300) { 0x1A }) }))
        val stsd = box("stsd", int(0), int(1), box("gpmd", ByteArray(8)))
        assertEquals(Mp4Location.Found.TRACK, find(file(box("trak", box("mdia", box("minf", box("stbl", stsd)))))))
    }
}

/** Une vidéo dans le coffre. */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VaultVideoTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val vault by lazy { AndroidVaultStore(context, ActivityBridge(context), MediaWriter(context), FakeDeviceKeys()) }
    private val content = ByteArray(3 * 1024 * 1024 + 321).also(Random(9)::nextBytes)
    private val video by lazy {
        val f = File(context.cacheDir, "film.mp4").apply { writeBytes(content) }
        testVideo(3, 65_000, content.size.toLong()).copy(uri = Uri.fromFile(f).toString(), name = "film.mp4")
    }

    @Test
    fun `une video est chiffree, suivie, puis lue par morceaux`() = runBlocking {
        vault.create("246810")
        val progress = ArrayList<Float>()
        val id = vault.add(video, setOf("noël"), emptyList()) { progress += it }
        assertNotNull(id)
        assertEquals(1f, progress.last())
        assertEquals(progress.sorted(), progress)
        val item = vault.items.value.single()
        assertTrue(item.isVideo)
        assertEquals(65_000L, item.durationMs)

        val source = VaultDataSource(vault, id!!)
        val from = 1_500_000L
        assertEquals(content.size - from, source.open(DataSpec(Uri.parse("vault:x"), from, C.LENGTH_UNSET.toLong())))
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(70_000)
        while (true) {
            val n = source.read(buffer, 0, buffer.size)
            if (n == C.RESULT_END_OF_INPUT) break
            out.write(buffer, 0, n)
        }
        source.close()
        assertArrayEquals(content.copyOfRange(from.toInt(), content.size), out.toByteArray())

        vault.lock()
        assertThrows(java.io.IOException::class.java) { source.open(DataSpec(Uri.parse("vault:x"))) }
        assertEquals(com.becommconcept.phototech.model.UnlockResult.Ok, vault.unlock("246810"))
        assertEquals("la durée est gardée", 65_000L, vault.items.value.single().durationMs)
    }

    @Test
    fun `une annulation ne laisse rien dans le coffre`() = runBlocking {
        vault.create("246810")
        lateinit var job: kotlinx.coroutines.Deferred<String?>
        job = async(Dispatchers.Default, start = kotlinx.coroutines.CoroutineStart.LAZY) {
            vault.add(video, emptySet(), emptyList()) { if (it > 0.7f) job.cancel() }
        }
        assertThrows(CancellationException::class.java) { runBlocking { job.await() } }
        job.join()
        assertTrue(vault.items.value.isEmpty())
        assertEquals(0, File(context.filesDir, "vault").listFiles()!!.size)
    }
}
