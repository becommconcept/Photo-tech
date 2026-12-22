package com.becommconcept.phototech.domain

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

    /** Durée d'une vidéo : « 0:42 » ou « 1:02:05 ». */
    fun duration(ms: Long): String {
        val total = ms / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val sec = (total % 60).toString().padStart(2, '0')
        return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$sec" else "$m:$sec"
    }

    fun count(n: Int, singular: String, plural: String = singular + "s"): String =
        "$n " + if (n > 1) plural else singular
}
