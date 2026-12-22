package com.becommconcept.phototech.domain

import com.becommconcept.phototech.model.GeoPoint
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.model.PhotoInsight
import com.becommconcept.phototech.model.SuggestionKind
import com.becommconcept.phototech.model.TagSuggestion
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** Calcule les suggestions de tags (lieux, voyages, événements, contenus) à partir de l'analyse. */
object Suggester {
    private const val DAY = 24L * 60 * 60 * 1000

    fun distanceKm(a: GeoPoint, b: GeoPoint): Double {
        val r = 6371.0
        val dLat = (b.lat - a.lat) * PI / 180
        val dLon = (b.lon - a.lon) * PI / 180
        val h = sin(dLat / 2) * sin(dLat / 2) +
            cos(a.lat * PI / 180) * cos(b.lat * PI / 180) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    /** Domicile supposé : la zone d'environ 10 km où le plus de photos ont été prises. */
    fun home(photos: List<Photo>, insights: Map<Long, PhotoInsight>): GeoPoint? {
        val points = photos.mapNotNull { insights[it.id]?.location }
        if (points.isEmpty()) return null
        val cell = points.groupBy { (floor(it.lat * 10) to floor(it.lon * 10)) }.maxBy { it.value.size }.value
        return GeoPoint(cell.map { it.lat }.average(), cell.map { it.lon }.average())
    }

    fun suggest(
        photos: List<Photo>,
        insights: Map<Long, PhotoInsight>,
        existingTags: Map<Long, Set<String>>,
        dismissed: Set<String>,
    ): List<TagSuggestion> {
        val sorted = photos.sortedBy { it.dateTakenMillis }
        val out = ArrayList<TagSuggestion>()
        out += places(sorted, insights)
        val trips = trips(sorted, insights)
        out += trips
        val inTrip = trips.flatMap { it.photoIds }.toSet()
        out += events(sorted.filter { it.id !in inTrip })
        out += contents(sorted, insights)
        // N'affiche que les photos qui n'ont pas déjà ce tag, et retire les suggestions refusées.
        return out.mapNotNull { s ->
            if (s.key in dismissed) return@mapNotNull null
            val missing = s.photoIds.filter { s.tag !in existingTags[it].orEmpty() }
            if (missing.size < 3) null else s.copy(photoIds = missing)
        }.sortedByDescending { it.photoIds.size }
    }

    private fun places(photos: List<Photo>, insights: Map<Long, PhotoInsight>): List<TagSuggestion> {
        val out = ArrayList<TagSuggestion>()
        photos.groupBy { insights[it.id]?.place?.city }.forEach { (city, list) ->
            if (city != null && list.size >= 3) {
                out += TagSuggestion(SuggestionKind.PLACE, city.lowercase(), list.map { it.id }, list.first().let { p ->
                    insights[p.id]?.place?.country ?: ""
                })
            }
        }
        photos.groupBy { insights[it.id]?.place?.country }.forEach { (country, list) ->
            if (country != null && list.size >= 3) {
                out += TagSuggestion(SuggestionKind.PLACE, country.lowercase(), list.map { it.id }, "Pays")
            }
        }
        return out
    }

    /**
     * Voyages : suites de jours où les photos sont prises à plus de 80 km du domicile,
     * avec au plus 2 jours sans photo lointaine entre deux.
     */
    internal fun trips(photos: List<Photo>, insights: Map<Long, PhotoInsight>): List<TagSuggestion> {
        val home = home(photos, insights) ?: return emptyList()
        val far = photos.filter { p -> insights[p.id]?.location?.let { distanceKm(it, home) > 80 } == true }
        if (far.isEmpty()) return emptyList()
        val runs = ArrayList<MutableList<Photo>>()
        for (p in far) {
            val last = runs.lastOrNull()?.last()
            if (last != null && p.dateTakenMillis - last.dateTakenMillis <= 3 * DAY) runs.last() += p
            else runs += mutableListOf(p)
        }
        return runs.filter { it.size >= 5 }.map { run ->
            val start = run.first().dateTakenMillis
            val end = run.last().dateTakenMillis
            // Les photos sans GPS prises pendant le voyage en font partie aussi.
            val all = photos.filter { it.dateTakenMillis in start..end }
            val mainPlace = run.mapNotNull { insights[it.id]?.place }
                .groupBy { it.city ?: it.country }.maxByOrNull { it.value.size }?.value?.first()
            val first = run.first()
            val name = listOfNotNull("voyage", (mainPlace?.city ?: mainPlace?.country)?.lowercase(),
                Format.monthName(first.month), first.year.toString()).joinToString(" ")
            val last = run.last()
            TagSuggestion(
                SuggestionKind.TRIP, name, all.map { it.id },
                "Du " + Format.date(first.day, first.month, first.year) + " au " + Format.date(last.day, last.month, last.year),
            )
        }
    }

    /** Événements : une journée avec beaucoup plus de photos que d'habitude (au moins 15). */
    internal fun events(photos: List<Photo>): List<TagSuggestion> {
        val byDay = photos.groupBy { Triple(it.year, it.month, it.day) }
        if (byDay.isEmpty()) return emptyList()
        val counts = byDay.values.map { it.size }.sorted()
        val median = counts[counts.size / 2]
        return byDay.filter { it.value.size >= 15 && it.value.size >= 4 * median }.map { (day, list) ->
            TagSuggestion(
                SuggestionKind.EVENT,
                "événement " + Format.date(day.third, day.second, day.first),
                list.map { it.id },
                "Journée très photographiée",
            )
        }
    }

    private fun contents(photos: List<Photo>, insights: Map<Long, PhotoInsight>): List<TagSuggestion> {
        val byLabel = HashMap<String, MutableList<Long>>()
        photos.forEach { p -> insights[p.id]?.labels?.forEach { byLabel.getOrPut(it) { ArrayList() } += p.id } }
        return byLabel.filter { it.value.size >= 3 }.map { (label, ids) ->
            TagSuggestion(SuggestionKind.CONTENT, label, ids, "Reconnu sur les photos")
        }
    }
}
