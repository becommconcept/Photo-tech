package com.becommconcept.phototech

import com.becommconcept.phototech.android.AndroidVaultStore
import com.becommconcept.phototech.android.VaultCrypto
import com.becommconcept.phototech.android.ZipBackup
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Random
import java.util.zip.ZipInputStream

class VaultCryptoTest {
    private val key = VaultCrypto.newKey()

    private fun encrypt(data: ByteArray, name: String = "a") =
        ByteArrayOutputStream().also { VaultCrypto.encrypt(key, name, data.inputStream(), it) }.toByteArray()

    private fun decrypt(data: ByteArray, name: String = "a") =
        ByteArrayOutputStream().also { VaultCrypto.decrypt(key, name, data.inputStream(), it) }.toByteArray()

    @Test
    fun `aller-retour a toutes les tailles, bords de bloc compris`() {
        val mb = 1 shl 20
        listOf(0, 1, mb - 1, mb, mb + 1, 2 * mb, 2 * mb + 5).forEach { size ->
            val data = ByteArray(size).also { Random(size.toLong()).nextBytes(it) }
            assertArrayEquals("taille $size", data, decrypt(encrypt(data)))
        }
    }

    @Test
    fun `un fichier modifie, tronque ou echange est refuse`() {
        val data = ByteArray((1 shl 20) * 2 + 100) { it.toByte() }
        val sealed = encrypt(data)
        assertThrows(Exception::class.java) { decrypt(sealed.copyOf().also { it[5000] = (it[5000] + 1).toByte() }) }
        assertThrows(Exception::class.java) { decrypt(sealed, "b") }
        // Coupé exactement à la fin du premier bloc : sans marque de fin, ce serait indétectable.
        assertThrows(Exception::class.java) { decrypt(sealed.copyOf(12 + 4 + (1 shl 20) + 16)) }
    }

    @Test
    fun `seul le bon code ouvre la cle`() {
        val salt = VaultCrypto.randomBytes(16)
        val sealed = VaultCrypto.seal(VaultCrypto.keyFromCode("123456", salt), key.encoded)
        assertArrayEquals(key.encoded, VaultCrypto.open(VaultCrypto.keyFromCode("123456", salt), sealed))
        assertNull(VaultCrypto.open(VaultCrypto.keyFromCode("123457", salt), sealed))
        assertFalse(sealed.toList().windowed(32).any { it == key.encoded.toList() })
    }

    @Test
    fun `l'attente augmente apres cinq erreurs`() {
        assertEquals(listOf(0L, 0L, 30L, 60L, 120L), listOf(1, 4, 5, 6, 7).map(AndroidVaultStore::waitSeconds))
        assertEquals(3600, AndroidVaultStore.waitSeconds(500))
    }

    @Test
    fun `l'archive garde toutes les photos, meme de meme nom`() = runBlocking {
        val entries = listOf("DCIM/a.jpg", "DCIM/a.jpg", "Pictures/a.jpg", "DCIM/sans.extension/b")
            .mapIndexed { i, p -> ZipBackup.Entry(p, 1_700_000_000_000, byteArrayOf(i.toByte())) }
        val out = ByteArrayOutputStream()
        assertEquals(4, ZipBackup.write(out, entries, { it.inputStream() }, {}))
        assertEquals(4, ZipBackup.verify(out.toByteArray().inputStream()))
        val names = ZipInputStream(out.toByteArray().inputStream()).use { z -> generateSequence { z.nextEntry?.name }.toList() }
        assertEquals(listOf("DCIM/a.jpg", "DCIM/a (2).jpg", "Pictures/a.jpg", "DCIM/sans.extension/b"), names)
    }

    @Test
    fun `une photo illisible fait echouer toute la sauvegarde`() {
        val entries = listOf(ZipBackup.Entry("a.jpg", 0, 1), ZipBackup.Entry("b.jpg", 0, 2))
        assertThrows(IllegalStateException::class.java) {
            runBlocking { ZipBackup.write(ByteArrayOutputStream(), entries, { if (it == 1) ByteArray(3).inputStream() else null }, {}) }
        }
    }
}
