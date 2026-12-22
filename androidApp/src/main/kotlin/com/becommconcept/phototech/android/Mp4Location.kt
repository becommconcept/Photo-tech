package com.becommconcept.phototech.android

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Retire la position GPS d'une vidéo MP4, MOV ou 3GP sans la réencoder : seules les étiquettes
 * qui contiennent la position sont effacées, l'image et le son ne changent pas.
 */
object Mp4Location {
    enum class Found {
        NONE,
        /** Position dans les étiquettes du fichier : [strip] sait l'effacer. */
        TAGS,
        /** Position enregistrée tout au long de la vidéo (caméras d'action, drones) : il faut réencoder. */
        TRACK,
        /** Ce n'est pas un fichier MP4. */
        UNKNOWN_FORMAT,
    }

    private class Box(val start: Long, val header: Int, val end: Long, val type: Int) {
        val body get() = start + header
    }

    private class Scan {
        /** Boîtes à neutraliser en entier. */
        val boxes = ArrayList<Box>()
        /** Valeurs à remplir de zéros, en gardant la boîte. */
        val values = ArrayList<LongRange>()
        var track = false
    }

    fun find(channel: FileChannel): Found {
        val scan = scan(channel) ?: return Found.UNKNOWN_FORMAT
        return when {
            scan.track -> Found.TRACK
            scan.boxes.isNotEmpty() || scan.values.isNotEmpty() -> Found.TAGS
            else -> Found.NONE
        }
    }

    /** Efface les étiquettes de position dans [file], qui doit être une copie. Renvoie false s'il en reste. */
    fun strip(file: File): Boolean = RandomAccessFile(file, "rw").use { f ->
        val channel = f.channel
        val scan = scan(channel) ?: return false
        scan.boxes.forEach { b ->
            // « free » : espace inutilisé, ignoré par tous les lecteurs. Les tailles ne changent pas.
            write(channel, b.start + 4, ByteBuffer.allocate(4).putInt(FREE).flip() as ByteBuffer)
            zero(channel, b.body, b.end)
        }
        scan.values.forEach { zero(channel, it.first, it.last + 1) }
        channel.force(true)
        find(channel) == Found.NONE
    }

    private fun scan(ch: FileChannel): Scan? {
        val top = children(ch, 0, ch.size())
        if (top.none { it.type == FTYP || it.type == MOOV }) return null
        val out = Scan()
        top.forEach { if (it.type == MOOV) container(ch, it, out) else if (it.type == UUID) xmp(ch, it, out) }
        return out
    }

    private fun container(ch: FileChannel, parent: Box, out: Scan) {
        children(ch, parent.body, parent.end).forEach { b ->
            when (b.type) {
                XYZ, LOCI -> if (!isBlank(ch, b.body, b.end)) out.boxes += b
                META -> meta(ch, b, out)
                XMP, UUID -> xmp(ch, b, out)
                STSD -> children(ch, b.body + 8, b.end).forEach { if (it.type == CAMM || it.type == GPMD) out.track = true }
                TRAK, MDIA, MINF, STBL, UDTA -> container(ch, b, out)
            }
        }
    }

    /** Étiquettes nommées (iPhone et certains Android) : la liste des noms, puis les valeurs numérotées dans le même ordre. */
    private fun meta(ch: FileChannel, meta: Box, out: Scan) {
        // Selon la norme suivie, 4 octets de version précèdent ou non le contenu.
        val plain = children(ch, meta.body, meta.end)
        val inside = if (plain.any { it.type == HDLR }) plain else children(ch, meta.body + 4, meta.end)
        inside.filter { it.type == XMP || it.type == UUID }.forEach { xmp(ch, it, out) }
        val keys = inside.firstOrNull { it.type == KEYS } ?: return
        val located = HashSet<Int>()
        var at = keys.body + 8
        var index = 1
        while (at + 8 <= keys.end) {
            val size = int(ch, at)
            if (size < 8 || at + size > keys.end || size > MAX_TEXT) break
            if ("location" in String(bytes(ch, at + 8, size - 8)).lowercase()) located += index
            at += size
            index++
        }
        inside.filter { it.type == ILST }.forEach { list ->
            children(ch, list.body, list.end).filter { it.type in located }.forEach { item ->
                children(ch, item.body, item.end).forEach { data ->
                    // Type et langue de la valeur (8 octets), puis la valeur.
                    val from = data.body + 8
                    if (from < data.end && !isBlank(ch, from, data.end)) out.values += from until data.end
                }
            }
        }
    }

    /** Fiche XMP (Adobe, drones) : effacée en entier si elle mentionne une position. */
    private fun xmp(ch: FileChannel, b: Box, out: Scan) {
        val size = b.end - b.body
        if (size !in 1..MAX_XMP) return
        val text = String(bytes(ch, b.body, size.toInt()), Charsets.ISO_8859_1).lowercase()
        if ("gps" in text || "latitude" in text) out.boxes += b
    }

    private fun children(ch: FileChannel, from: Long, to: Long): List<Box> {
        val out = ArrayList<Box>()
        var at = from
        while (at + 8 <= to) {
            var size = int(ch, at).toLong() and 0xFFFFFFFFL
            val type = int(ch, at + 4)
            var header = 8
            if (size == 1L) {
                if (at + 16 > to) break
                size = (int(ch, at + 8).toLong() shl 32) or (int(ch, at + 12).toLong() and 0xFFFFFFFFL)
                header = 16
            } else if (size == 0L) {
                // Dernière boîte du fichier, ou fin de liste dans « udta ».
                if (type == 0) break
                size = to - at
            }
            if (size < header || size > to - at) break
            out += Box(at, header, at + size, type)
            at += size
        }
        return out
    }

    private fun bytes(ch: FileChannel, at: Long, count: Int): ByteArray {
        val buffer = ByteBuffer.allocate(count)
        while (buffer.hasRemaining()) if (ch.read(buffer, at + buffer.position()) < 0) break
        return buffer.array()
    }

    private fun int(ch: FileChannel, at: Long): Int = ByteBuffer.wrap(bytes(ch, at, 4)).int

    private fun isBlank(ch: FileChannel, from: Long, to: Long): Boolean =
        to - from <= MAX_XMP && bytes(ch, from, (to - from).toInt()).all { it.toInt() == 0 }

    private fun zero(ch: FileChannel, from: Long, to: Long) {
        var at = from
        while (at < to) {
            val n = minOf(to - at, 64 * 1024L).toInt()
            write(ch, at, ByteBuffer.allocate(n))
            at += n
        }
    }

    private fun write(ch: FileChannel, at: Long, data: ByteBuffer) {
        var position = at
        while (data.hasRemaining()) position += ch.write(data, position)
    }

    private fun type(name: String): Int = ByteBuffer.wrap(name.toByteArray(Charsets.ISO_8859_1)).int

    private val FTYP = type("ftyp")
    private val MOOV = type("moov")
    private val TRAK = type("trak")
    private val MDIA = type("mdia")
    private val MINF = type("minf")
    private val STBL = type("stbl")
    private val STSD = type("stsd")
    private val UDTA = type("udta")
    private val META = type("meta")
    private val HDLR = type("hdlr")
    private val KEYS = type("keys")
    private val ILST = type("ilst")
    private val UUID = type("uuid")
    private val XMP = type("XMP_")
    private val XYZ = type("\u00A9xyz")
    private val LOCI = type("loci")
    private val CAMM = type("camm")
    private val GPMD = type("gpmd")
    private val FREE = type("free")
    private const val MAX_TEXT = 4096
    private const val MAX_XMP = 8L * 1024 * 1024
}
