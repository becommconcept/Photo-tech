package com.becommconcept.phototech

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import com.becommconcept.phototech.android.ActivityBridge
import com.becommconcept.phototech.android.AndroidVaultStore
import com.becommconcept.phototech.android.DeviceKeys
import com.becommconcept.phototech.android.MediaWriter
import com.becommconcept.phototech.android.VaultCrypto
import com.becommconcept.phototech.model.UnlockResult
import com.becommconcept.phototech.model.VaultStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import javax.crypto.Cipher

/** Remplace le Keystore, absent hors d'un vrai téléphone. */
class FakeDeviceKeys : DeviceKeys {
    private val key = VaultCrypto.newKey()
    override fun deviceKey() = key
    override fun recreateBiometricKey(): Cipher = error("indisponible")
    override fun biometricDecryptCipher(iv: ByteArray): Cipher? = null
    override fun deleteBiometricKey() = Unit
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VaultStoreTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val keys = FakeDeviceKeys()
    private fun store() = AndroidVaultStore(context, ActivityBridge(context), MediaWriter(context), keys)

    private fun photoFile() = File(context.cacheDir, "carte.jpg").apply {
        val b = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3366CC.toInt()) }
        outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    @Test
    fun `cycle complet du coffre`() = runBlocking {
        val file = photoFile()
        val photo = testPhoto(7, 2025, 3, 2).copy(uri = Uri.fromFile(file).toString(), name = "passeport.jpg")
        val vault = store()
        assertEquals(VaultStatus.NOT_CREATED, vault.status.value)
        assertNull("rien n'entre dans un coffre fermé", vault.add(photo, emptySet(), emptyList()))
        assertTrue(vault.create("246810"))
        val id = vault.add(photo, setOf("papiers"), listOf("Administratif"))
        assertNotNull(id)
        assertArrayEquals(file.readBytes(), vault.content(id!!))
        assertNotNull(vault.thumbnail(id))

        // Rien de lisible sur le disque, ni l'image ni son nom.
        File(context.filesDir, "vault").listFiles()!!.forEach { f ->
            val text = f.readBytes().toString(Charsets.ISO_8859_1)
            assertFalse(f.name, "JFIF" in text || "passeport" in text || "papiers" in text)
        }

        vault.lock()
        assertTrue(vault.items.value.isEmpty())
        assertNull(vault.content(id))

        // Après un redémarrage de l'appli.
        val again = store()
        assertEquals(VaultStatus.LOCKED, again.status.value)
        assertEquals(UnlockResult.WrongCode(4), again.unlock("000000"))
        assertEquals(UnlockResult.Ok, again.unlock("246810"))
        val item = again.items.value.single()
        assertEquals("passeport.jpg", item.name)
        assertEquals(setOf("papiers"), item.tags)
        assertEquals(listOf("Administratif"), item.albums)

        assertTrue(again.changeCode("13579135"))
        again.lock()
        assertEquals(UnlockResult.WrongCode(4), again.unlock("246810"))
        assertEquals(UnlockResult.Ok, again.unlock("13579135"))
        again.remove(listOf(id))
        assertEquals(0, File(context.filesDir, "vault").listFiles()!!.size)
    }

    @Test
    fun `cinq codes faux imposent une attente, meme avec le bon code ensuite`() = runBlocking {
        val vault = store()
        vault.create("246810")
        vault.lock()
        repeat(4) { vault.unlock("111111") }
        assertEquals(UnlockResult.Wait(30), vault.unlock("111111"))
        assertTrue(vault.unlock("246810") is UnlockResult.Wait)
        assertEquals(VaultStatus.LOCKED, vault.status.value)
    }

    @Test
    fun `un coffre copie sur un autre telephone ne s'ouvre pas`() = runBlocking {
        store().create("246810")
        val elsewhere = AndroidVaultStore(context, ActivityBridge(context), MediaWriter(context), FakeDeviceKeys())
        assertEquals(UnlockResult.Failed, elsewhere.unlock("246810"))
    }
}
