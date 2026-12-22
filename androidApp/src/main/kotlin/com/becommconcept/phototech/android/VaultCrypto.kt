package com.becommconcept.phototech.android

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Chiffrement du coffre : AES-256-GCM, par blocs de 1 Mo pour ne jamais charger un gros fichier en mémoire.
 *
 * Fichier : « PTV1 », 8 octets aléatoires, puis pour chaque bloc sa longueur et son contenu chiffré.
 * Chaque bloc est lié au nom du fichier, à sa position et au fait d'être le dernier :
 * un fichier tronqué, réordonné ou échangé avec un autre est refusé.
 */
object VaultCrypto {
    private val MAGIC = "PTV1".toByteArray()
    private const val CHUNK = 1 shl 20
    private const val TAG_BYTES = 16
    private const val PREFIX_BYTES = 8
    const val CODE_ITERATIONS = 210_000
    private val random = SecureRandom()

    fun newKey(): SecretKey = SecretKeySpec(randomBytes(32), "AES")

    fun randomBytes(n: Int) = ByteArray(n).also { random.nextBytes(it) }

    /** Clé dérivée du code de l'utilisateur. Volontairement lente, pour freiner les essais en série. */
    fun keyFromCode(code: String, salt: ByteArray, iterations: Int = CODE_ITERATIONS): SecretKey {
        val spec = PBEKeySpec(code.toCharArray(), salt, iterations, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(bytes, "AES")
    }

    /** Petit bloc de données : vecteur d'initialisation puis contenu chiffré. */
    fun seal(key: SecretKey, plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        // Le vecteur est tiré par le fournisseur : c'est obligatoire avec les clés du Keystore d'Android.
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return cipher.iv + cipher.doFinal(plain)
    }

    /** Renvoie null si la clé n'est pas la bonne ou si les données ont été modifiées. */
    fun open(key: SecretKey, sealed: ByteArray): ByteArray? = try {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed, 0, 12))
        cipher.doFinal(sealed, 12, sealed.size - 12)
    } catch (e: AEADBadTagException) {
        null
    }

    fun encrypt(key: SecretKey, name: String, input: InputStream, output: OutputStream) {
        val prefix = randomBytes(PREFIX_BYTES)
        val out = DataOutputStream(output)
        out.write(MAGIC)
        out.write(prefix)
        var current = ByteArray(CHUNK)
        var next = ByteArray(CHUNK)
        var length = readFully(input, current)
        var index = 0
        while (true) {
            // Un bloc incomplet est forcément le dernier ; sinon on regarde s'il en reste un.
            val nextLength = if (length < CHUNK) 0 else readFully(input, next)
            val last = nextLength == 0
            val cipher = cipher(Cipher.ENCRYPT_MODE, key, prefix, index, name, last)
            val sealed = cipher.doFinal(current, 0, length)
            out.writeInt(sealed.size)
            out.write(sealed)
            if (last) break
            val swap = current
            current = next
            next = swap
            length = nextLength
            index++
        }
        out.flush()
    }

    /** Déchiffre et vérifie tout le fichier ; lève une exception s'il est abîmé. */
    fun decrypt(key: SecretKey, name: String, input: InputStream, output: OutputStream) {
        val inp = DataInputStream(input)
        val magic = ByteArray(MAGIC.size).also { inp.readFully(it) }
        require(magic.contentEquals(MAGIC)) { "format inconnu" }
        val prefix = ByteArray(PREFIX_BYTES).also { inp.readFully(it) }
        var length = inp.readInt()
        var index = 0
        while (true) {
            require(length in TAG_BYTES..CHUNK + TAG_BYTES) { "bloc invalide" }
            val sealed = ByteArray(length).also { inp.readFully(it) }
            val nextLength = try {
                inp.readInt()
            } catch (e: EOFException) {
                -1
            }
            output.write(cipher(Cipher.DECRYPT_MODE, key, prefix, index, name, nextLength < 0).doFinal(sealed))
            if (nextLength < 0) break
            length = nextLength
            index++
        }
        output.flush()
    }

    private fun cipher(mode: Int, key: SecretKey, prefix: ByteArray, index: Int, name: String, last: Boolean): Cipher {
        val iv = ByteBuffer.allocate(12).put(prefix).putInt(index).array()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(128, iv))
            updateAAD(name.toByteArray())
            updateAAD(byteArrayOf(if (last) 1 else 0))
        }
    }

    private fun readFully(input: InputStream, buffer: ByteArray): Int {
        var n = 0
        while (n < buffer.size) {
            val r = input.read(buffer, n, buffer.size - n)
            if (r < 0) break
            n += r
        }
        return n
    }
}
