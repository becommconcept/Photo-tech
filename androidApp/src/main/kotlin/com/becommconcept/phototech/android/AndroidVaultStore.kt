package com.becommconcept.phototech.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import android.util.Size
import com.becommconcept.phototech.domain.VaultStore
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.model.UnlockResult
import com.becommconcept.phototech.model.VaultItem
import com.becommconcept.phototech.model.VaultStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.coroutineContext

/**
 * Coffre privé, dans les fichiers internes de l'appli.
 *
 * Une clé aléatoire chiffre les photos et vidéos, leurs miniatures et leurs informations. Cette clé est elle-même
 * chiffrée par le code de l'utilisateur puis par une clé propre au téléphone ; une seconde copie,
 * facultative, n'est lisible qu'après une empreinte. Sans le code ni l'empreinte, rien n'est récupérable.
 */
class AndroidVaultStore(
    private val context: Context,
    private val bridge: ActivityBridge,
    private val writer: MediaWriter,
    private val deviceKeys: DeviceKeys = KeystoreDeviceKeys(),
) : VaultStore {
    private val dir = File(context.filesDir, "vault").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("vault", Context.MODE_PRIVATE)

    @Volatile
    private var key: SecretKey? = null

    private val _status = MutableStateFlow(if (prefs.contains(WRAPPED)) VaultStatus.LOCKED else VaultStatus.NOT_CREATED)
    override val status: StateFlow<VaultStatus> = _status
    private val _items = MutableStateFlow<List<VaultItem>>(emptyList())
    override val items: StateFlow<List<VaultItem>> = _items
    private val _biometric = MutableStateFlow(prefs.contains(BIO_WRAPPED))
    override val biometricEnabled: StateFlow<Boolean> = _biometric

    override fun biometricAvailable(): Boolean = bridge.biometricAvailable()

    // ---- Ouverture ----

    override suspend fun create(code: String): Boolean = withContext(Dispatchers.Default) {
        if (prefs.contains(WRAPPED)) return@withContext false
        val fresh = VaultCrypto.newKey()
        if (!storeKey(fresh, code)) return@withContext false
        opened(fresh)
        true
    }

    override suspend fun changeCode(code: String): Boolean = withContext(Dispatchers.Default) {
        key?.let { storeKey(it, code) } ?: false
    }

    private fun storeKey(data: SecretKey, code: String): Boolean = runCatching {
        val salt = VaultCrypto.randomBytes(16)
        val byCode = VaultCrypto.seal(VaultCrypto.keyFromCode(code, salt), data.encoded)
        val wrapped = VaultCrypto.seal(deviceKeys.deviceKey(), byCode)
        prefs.edit().putString(SALT, encode(salt)).putString(WRAPPED, encode(wrapped)).remove(FAILURES).remove(WAIT_UNTIL).commit()
    }.getOrDefault(false)

    override suspend fun unlock(code: String): UnlockResult = withContext(Dispatchers.Default) {
        val wait = prefs.getLong(WAIT_UNTIL, 0) - System.currentTimeMillis()
        if (wait > 0) return@withContext UnlockResult.Wait((wait + 999) / 1000)
        val data = runCatching {
            val salt = decode(prefs.getString(SALT, null)!!)
            val byCode = VaultCrypto.open(deviceKeys.deviceKey(), decode(prefs.getString(WRAPPED, null)!!))!!
            VaultCrypto.open(VaultCrypto.keyFromCode(code, salt), byCode)
        }.getOrElse { return@withContext UnlockResult.Failed }
        if (data != null) {
            prefs.edit().remove(FAILURES).remove(WAIT_UNTIL).apply()
            opened(SecretKeySpec(data, "AES"))
            return@withContext UnlockResult.Ok
        }
        val failures = prefs.getInt(FAILURES, 0) + 1
        val edit = prefs.edit().putInt(FAILURES, failures)
        val delay = waitSeconds(failures)
        if (delay > 0) edit.putLong(WAIT_UNTIL, System.currentTimeMillis() + delay * 1000)
        edit.commit()
        if (delay > 0) UnlockResult.Wait(delay) else UnlockResult.WrongCode(FREE_TRIES - failures)
    }

    override suspend fun unlockWithBiometric(): Boolean {
        val saved = prefs.getString(BIO_WRAPPED, null)?.let(::decode) ?: return false
        val cipher = withContext(Dispatchers.Default) { deviceKeys.biometricDecryptCipher(saved.copyOf(12)) }
        if (cipher == null) {
            // Une empreinte a été ajoutée ou retirée sur le téléphone : il faut repasser par le code.
            forgetBiometric()
            return false
        }
        val ready = bridge.authenticate(cipher, "Ouvrir le coffre") ?: return false
        return withContext(Dispatchers.Default) {
            val data = runCatching { ready.doFinal(saved, 12, saved.size - 12) }.getOrNull() ?: return@withContext false
            prefs.edit().remove(FAILURES).remove(WAIT_UNTIL).apply()
            opened(SecretKeySpec(data, "AES"))
            true
        }
    }

    override suspend fun setBiometric(enabled: Boolean): Boolean {
        if (!enabled) {
            forgetBiometric()
            return true
        }
        val data = key ?: return false
        val cipher: Cipher = withContext(Dispatchers.Default) { runCatching { deviceKeys.recreateBiometricKey() }.getOrNull() }
            ?: return false
        val ready = bridge.authenticate(cipher, "Activer l'ouverture par empreinte") ?: return false
        val wrapped = runCatching { ready.iv + ready.doFinal(data.encoded) }.getOrNull() ?: return false
        prefs.edit().putString(BIO_WRAPPED, encode(wrapped)).apply()
        _biometric.value = true
        return true
    }

    private fun forgetBiometric() {
        prefs.edit().remove(BIO_WRAPPED).apply()
        deviceKeys.deleteBiometricKey()
        _biometric.value = false
    }

    private fun opened(data: SecretKey) {
        key = data
        _items.value = dir.listFiles { f -> f.name.endsWith(META) }.orEmpty()
            .mapNotNull { f -> runCatching { readItem(data, f.name.removeSuffix(META)) }.getOrNull() }
            .sortedByDescending { it.dateTakenMillis }
        _status.value = VaultStatus.UNLOCKED
    }

    override fun lock() {
        if (_status.value != VaultStatus.UNLOCKED) return
        key = null
        _items.value = emptyList()
        _status.value = VaultStatus.LOCKED
    }

    // ---- Contenu ----

    override fun freeBytes(): Long = dir.usableSpace

    override suspend fun add(
        photo: Photo,
        tags: Set<String>,
        albums: List<String>,
        onProgress: (Float) -> Unit,
    ): String? {
        val id = UUID.randomUUID().toString()
        try {
            return withContext(Dispatchers.IO) { encryptCopy(id, photo, tags, albums, onProgress) }
        } catch (e: CancellationException) {
            // Annulé, peut-être juste après la fin : sans cela, une copie resterait dans le coffre à l'insu de l'utilisateur.
            withContext(NonCancellable) { remove(listOf(id)) }
            throw e
        }
    }

    private suspend fun encryptCopy(
        id: String, photo: Photo, tags: Set<String>, albums: List<String>, onProgress: (Float) -> Unit,
    ): String? {
        val k = key ?: return null
        val uri = Uri.parse(photo.uri)
        // Deux passages sur le fichier : le chiffrement, puis la relecture.
        val watch = CopyWatch(coroutineContext.job, photo.sizeBytes * 2, onProgress)
        return try {
            val source = MessageDigest.getInstance("SHA-256")
            (writer.openOriginal(uri) ?: error("illisible")).use { input ->
                writeSealed(k, id + PHOTO) { out -> VaultCrypto.encrypt(k, id + PHOTO, DigestInputStream(watch.reading(input), source), out) }
            }
            // Relecture complète : l'original ne sera effacé que si la copie chiffrée est parfaite.
            val copy = MessageDigest.getInstance("SHA-256")
            DigestOutputStream(watch.writing(NullOutput), copy).use { decryptTo(k, id + PHOTO, it) }
            check(source.digest().contentEquals(copy.digest())) { "copie différente" }

            val thumb = ByteArrayOutputStream()
            thumbnailOf(uri, photo.isVideo).apply {
                compress(Bitmap.CompressFormat.JPEG, 85, thumb)
                recycle()
            }
            writeBytes(k, id + THUMB, thumb.toByteArray())
            val item = VaultItem(
                id, photo.name, photo.mimeType, photo.folder, photo.dateTakenMillis, photo.sizeBytes, tags, albums,
                photo.durationMs,
            )
            // Écrit en dernier : une photo sans ce fichier n'existe pas pour le coffre.
            writeBytes(k, id + META, toJson(item).toByteArray())
            _items.update { list -> (list + item).sortedByDescending { it.dateTakenMillis } }
            id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            deleteFiles(id)
            null
        }
    }

    private fun thumbnailOf(uri: Uri, video: Boolean): Bitmap =
        runCatching { context.contentResolver.loadThumbnail(uri, Size(THUMB_SIZE, THUMB_SIZE), null) }.getOrElse {
            if (video) return@getOrElse VideoFrames(context).first(uri, THUMB_SIZE) ?: placeholder()
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
                val scale = THUMB_SIZE.toFloat() / minOf(info.size.width, info.size.height)
                if (scale < 1f) d.setTargetSize(
                    (info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1),
                )
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }

    /** Une vidéo sans image lisible entre quand même dans le coffre, avec une vignette noire. */
    private fun placeholder(): Bitmap = Bitmap.createBitmap(THUMB_SIZE, THUMB_SIZE, Bitmap.Config.ARGB_8888)

    override suspend fun remove(ids: Collection<String>) = withContext(Dispatchers.IO) {
        ids.forEach(::deleteFiles)
        val gone = ids.toSet()
        _items.update { list -> list.filter { it.id !in gone } }
    }

    override suspend fun thumbnail(id: String): ByteArray? = read(id + THUMB)

    override suspend fun content(id: String): ByteArray? = read(id + PHOTO)

    /** Lecture d'une vidéo au fil de l'eau, ou null si le coffre est fermé. À fermer après usage. */
    fun reader(id: String): VaultCrypto.RandomReader? = key?.let { VaultCrypto.RandomReader(it, id + PHOTO, File(dir, id + PHOTO)) }

    override suspend fun export(id: String, onProgress: (Float) -> Unit): Long? = withContext(Dispatchers.IO) {
        val k = key ?: return@withContext null
        val item = _items.value.firstOrNull { it.id == id } ?: return@withContext null
        val watch = CopyWatch(coroutineContext.job, item.sizeBytes, onProgress)
        writer.insert(item.name, item.mimeType, item.folder, item.dateTakenMillis) { out ->
            decryptTo(k, id + PHOTO, watch.writing(out))
        }
    }

    private suspend fun read(name: String): ByteArray? = withContext(Dispatchers.IO) {
        val k = key ?: return@withContext null
        try {
            ByteArrayOutputStream().also { decryptTo(k, name, it) }.toByteArray()
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    private fun readItem(k: SecretKey, id: String): VaultItem {
        val out = ByteArrayOutputStream()
        decryptTo(k, id + META, out)
        return fromJson(id, out.toString("UTF-8"))
    }

    private fun decryptTo(k: SecretKey, name: String, out: OutputStream) =
        File(dir, name).inputStream().buffered().use { VaultCrypto.decrypt(k, name, it, out) }

    private fun writeBytes(k: SecretKey, name: String, bytes: ByteArray) =
        writeSealed(k, name) { out -> VaultCrypto.encrypt(k, name, ByteArrayInputStream(bytes), out) }

    /** Écrit sur le disque et attend que ce soit vraiment enregistré. */
    private fun writeSealed(k: SecretKey, name: String, write: (OutputStream) -> Unit) {
        File(dir, name).outputStream().use { file ->
            val out = file.buffered()
            write(out)
            out.flush()
            file.fd.sync()
        }
    }

    private fun deleteFiles(id: String) = listOf(META, THUMB, PHOTO).forEach { File(dir, id + it).delete() }

    private fun toJson(i: VaultItem) = JSONObject()
        .put("name", i.name).put("mime", i.mimeType).put("folder", i.folder)
        .put("date", i.dateTakenMillis).put("size", i.sizeBytes)
        .put("tags", JSONArray(i.tags.toList())).put("albums", JSONArray(i.albums))
        .put("duration", i.durationMs)
        .toString()

    private fun fromJson(id: String, text: String): VaultItem {
        val o = JSONObject(text)
        fun strings(name: String) = o.getJSONArray(name).let { a -> List(a.length()) { a.getString(it) } }
        return VaultItem(
            id, o.getString("name"), o.getString("mime"), o.getString("folder"),
            o.getLong("date"), o.getLong("size"), strings("tags").toSet(), strings("albums"),
            // Absent des photos rangées par les premières versions.
            o.optLong("duration", 0),
        )
    }

    private object NullOutput : OutputStream() {
        override fun write(b: Int) = Unit
        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    }

    companion object {
        private const val PHOTO = ".photo"
        private const val THUMB = ".thumb"
        private const val META = ".meta"
        private const val THUMB_SIZE = 384
        private const val SALT = "salt"
        private const val WRAPPED = "wrapped"
        private const val BIO_WRAPPED = "bioWrapped"
        private const val FAILURES = "failures"
        private const val WAIT_UNTIL = "waitUntil"
        const val FREE_TRIES = 5

        /** Attente après des codes faux : rien avant 5 essais, puis 30 s, doublées à chaque erreur, 1 h au plus. */
        fun waitSeconds(failures: Int): Long =
            if (failures < FREE_TRIES) 0 else (30L shl (failures - FREE_TRIES).coerceAtMost(10)).coerceAtMost(3600)

        private fun encode(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
        private fun decode(s: String) = Base64.decode(s, Base64.NO_WRAP)
    }
}
