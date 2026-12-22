package com.becommconcept.phototech.domain

import com.becommconcept.phototech.model.Photo
import kotlin.math.roundToLong

object Format {
    private val MONTHS = listOf(
        "janvier", "février", "mars", "avril", "mai", "juin",
        "juillet", "août", "septembre", "octobre", "novembre", "décembre",
    )

    fun monthName(month: Int): String = MONTHS[(month - 1).coerceIn(0, 11)]

    fun monthYear(month: Int, year: Int): String =
        monthName(month).replaceFirstChar { it.uppercase() } + " " + year

    fun date(day: Int, month: Int, year: Int): String = "$day ${monthName(month)} $year"

    /** 1 234 567 → « 1,2 Mo » (unités françaises, une décimale). */
    fun bytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes o"
        val units = listOf("Ko", "Mo", "Go", "To")
        var value = bytes.toDouble() / 1024
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return oneDecimal(value) + " " + units[unit]
    }

    fun oneDecimal(value: Double): String {
        val tenths = (value * 10).roundToLong()
        val whole = tenths / 10
        val dec = tenths % 10
        return if (dec == 0L) "$whole" else "$whole,$dec"
    }

    /** « 20261222 » à partir d'une date en millisecondes (calendrier grégorien, UTC). */
    fun fileStamp(millis: Long): String {
        var days = millis / 86_400_000L
        // Algorithme de Howard Hinnant (jours depuis 1970 → date civile).
        days += 719_468
        val era = (if (days >= 0) days else days - 146_096) / 146_097
        val doe = days - era * 146_097
        val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = doy - (153 * mp + 2) / 5 + 1
        val m = if (mp < 10) mp + 3 else mp - 9
        val y = yoe + era * 400 + (if (m <= 2) 1 else 0)
        return "$y" + m.toString().padStart(2, '0') + d.toString().padStart(2, '0')
    }

    /** Durée d'une vidéo : « 0:42 » ou « 1:02:05 ». */
    fun duration(ms: Long): String {
        val total = ms / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val sec = (total % 60).toString().padStart(2, '0')
        return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$sec" else "$m:$sec"
    }

    /** « 12 photos », « 3 vidéos » ou « 12 photos et 3 vidéos » ; [state] s'accorde, par exemple « gardée ». */
    fun media(items: Collection<Photo>, state: String? = null): String {
        val videos = items.count { it.isVideo }
        return media(items.size - videos, videos, state)
    }

    fun media(photos: Int, videos: Int, state: String? = null): String {
        val text = when {
            videos == 0 -> count(photos, "photo")
            photos == 0 -> count(videos, "vidéo")
            else -> count(photos, "photo") + " et " + count(videos, "vidéo")
        }
        return if (state == null) text else text + " " + if (photos + videos > 1) state + "s" else state
    }

    fun count(n: Int, singular: String, plural: String = singular + "s"): String =
        "$n " + if (n > 1) plural else singular
}
