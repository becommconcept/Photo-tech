package com.becommconcept.phototech.domain

import com.becommconcept.phototech.model.GeoPoint
import com.becommconcept.phototech.model.LocalMoment
import com.becommconcept.phototech.model.MediaDetails
import com.becommconcept.phototech.model.Photo
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class DetailRow(val label: String, val value: String)

/** Une rubrique du panneau « Informations » ; [note] explique ce qui manque. */
data class DetailSection(val title: String, val rows: List<DetailRow>, val note: String? = null)

/** Met en phrases les métadonnées d'une photo ou d'une vidéo. */
object DetailsFormatter {

    fun sections(photo: Photo, d: MediaDetails): List<DetailSection> =
        listOfNotNull(shot(d), if (photo.isVideo) video(photo, d) else null, camera(photo, d), file(photo))

    private fun shot(d: MediaDetails): DetailSection {
        val rows = rows(
            if (d.takenAt != null) "Date" to moment(d.takenAt) else "Date dans la galerie" to d.galleryDate?.let(::moment),
            "Lieu" to d.place?.label?.ifEmpty { null },
            "Position GPS" to d.location?.let(::coordinates),
        )
        val note = when {
            d.location != null -> null
            d.locationAllowed -> "Aucune position dans ce fichier."
            else -> "Position non lisible : l'application n'a pas l'accès aux positions des photos."
        }
        return DetailSection("Prise de vue", rows, note)
    }

    private fun camera(photo: Photo, d: MediaDetails): DetailSection {
        val rows = rows(
            "Appareil" to device(d.make, d.model),
            "Objectif" to d.lens,
            "Ouverture" to d.aperture?.let { "f/" + Format.oneDecimal(it) },
            "Vitesse" to d.exposureSeconds?.let(::exposure),
            "Sensibilité" to d.iso?.let { "ISO $it" },
            "Focale" to d.focalMm?.let { f ->
                Format.oneDecimal(f) + " mm" + (d.focal35Mm?.let { " (équiv. $it mm)" } ?: "")
            },
            "Flash" to d.flashFired?.let { if (it) "Déclenché" else "Non déclenché" },
        )
        val kind = if (photo.isVideo) "cette vidéo" else "cette photo"
        return DetailSection("Appareil", rows, if (rows.isEmpty()) "Aucune information d'appareil dans $kind." else null)
    }

    private fun video(photo: Photo, d: MediaDetails) = DetailSection(
        "Vidéo",
        rows(
            "Durée" to photo.durationMs.takeIf { it > 0 }?.let(Format::duration),
            "Format d'image" to d.videoCodec?.let { codec(it) + if (d.hdr) ", HDR" else "" },
            "Images par seconde" to d.framesPerSecond?.let(Format::oneDecimal),
            // Débit moyen du fichier entier, son compris.
            "Débit" to photo.durationMs.takeIf { it > 0 && photo.sizeBytes > 0 }
                ?.let { Format.oneDecimal(photo.sizeBytes * 8 / 1000.0 / it) + " Mbit/s" },
            "Son" to d.audioCodec?.let { type ->
                codec(type) + when (d.audioChannels) {
                    null -> ""
                    1 -> ", mono"
                    2 -> ", stéréo"
                    else -> ", ${d.audioChannels} canaux"
                }
            },
        ),
    )

    private fun file(photo: Photo) = DetailSection(
        "Fichier",
        rows(
            "Nom" to photo.name,
            "Dimensions" to dimensions(photo),
            "Taille" to Format.bytes(photo.sizeBytes),
            "Type" to photo.mimeType.substringAfter('/').removePrefix("x-").uppercase().ifEmpty { null },
            "Dossier" to photo.folder.trimEnd('/').ifEmpty { null },
        ),
    )

    private fun rows(vararg pairs: Pair<String, String?>) =
        pairs.mapNotNull { (label, value) -> value?.let { DetailRow(label, it) } }

    private fun dimensions(p: Photo): String? {
        if (p.pixels <= 0) return null
        val mega = p.pixels / 1_000_000.0
        return "${p.width} × ${p.height}" + if (p.isVideo || mega < 0.1) "" else " (${Format.oneDecimal(mega)} Mpx)"
    }

    fun moment(m: LocalMoment): String =
        Format.date(m.day, m.month, m.year) + " à ${m.hour}:" + m.minute.toString().padStart(2, '0')

    /** « Samsung SM-S921B » ; la marque n'est pas répétée quand le modèle la contient déjà. */
    fun device(make: String?, model: String?): String? {
        val brand = make?.replaceFirstChar { it.uppercase() }
        if (model == null) return brand
        if (brand == null || model.startsWith(brand.substringBefore(' '), ignoreCase = true)) return model
        return "$brand $model"
    }

    /** « 1/250 s » ou, pour une pose longue, « 2,5 s ». */
    fun exposure(seconds: Double): String =
        if (seconds < 0.3) "1/${(1 / seconds).roundToInt()} s" else Format.oneDecimal(seconds) + " s"

    /** « 48,85840° N, 2,29450° E » */
    fun coordinates(p: GeoPoint): String =
        degrees(p.lat) + (if (p.lat < 0) " S" else " N") + ", " + degrees(p.lon) + if (p.lon < 0) " O" else " E"

    private fun degrees(value: Double): String {
        val scaled = (abs(value) * 100_000).roundToLong()
        return "${scaled / 100_000}," + (scaled % 100_000).toString().padStart(5, '0') + "°"
    }

    private fun codec(mime: String): String = when (mime) {
        "video/avc" -> "H.264"
        "video/hevc" -> "H.265 (HEVC)"
        "video/av01" -> "AV1"
        "video/x-vnd.on2.vp8" -> "VP8"
        "video/x-vnd.on2.vp9" -> "VP9"
        "video/dolby-vision" -> "Dolby Vision"
        "video/mp4v-es" -> "MPEG-4"
        "video/3gpp" -> "H.263"
        "audio/mp4a-latm" -> "AAC"
        "audio/3gpp" -> "AMR"
        "audio/amr-wb" -> "AMR-WB"
        "audio/raw" -> "PCM"
        "audio/mpeg" -> "MP3"
        else -> mime.substringAfter('/').uppercase()
    }
}
