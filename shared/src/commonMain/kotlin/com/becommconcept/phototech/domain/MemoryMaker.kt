package com.becommconcept.phototech.domain

import com.becommconcept.phototech.model.Day
import com.becommconcept.phototech.model.DuplicateGroup
import com.becommconcept.phototech.model.Memory
import com.becommconcept.phototech.model.MemoryKind
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.model.PhotoInsight
import com.becommconcept.phototech.model.PhotoQuality
import com.becommconcept.phototech.model.TagSuggestion
import kotlin.math.abs

/** Crée les albums souvenirs : « Il y a un an », voyages et événements. */
object MemoryMaker {
    private const val AROUND_DAYS = 3
    private const val MIN_PHOTOS = 3
    private const val MAX_HIGHLIGHTS = 30

    fun make(
        photos: List<Photo>,
        insights: Map<Long, PhotoInsight>,
        quality: Map<Long, PhotoQuality>,
        similar: List<DuplicateGroup>,
        today: Day,
    ): List<Memory> {
        // Ni captures, ni images reçues, ni photos ratées, ni copies d'une même scène.
        val nearCopies = similar.flatMap { g -> g.others.map { it.id } }.toSet()
        val good = photos.filter { p ->
            !p.isScreenshot && p.messagingSource == null && !p.isVideo &&
                quality[p.id]?.let { QualityJudge.flaw(p, it) } == null
        }.sortedBy { it.dateTakenMillis }
        val byId = good.associateBy { it.id }

        fun memory(kind: MemoryKind, key: String, title: String, detail: String, list: List<Photo>): Memory? {
            if (list.size < MIN_PHOTOS) return null
            val candidates = list.filter { it.id !in nearCopies }.ifEmpty { list }
            return Memory(kind, key, title, detail, list, highlights(candidates, quality))
        }

        val anniversaries = good.groupBy { yearsBetween(it, today) }
            .filterKeys { it != null && it > 0 }
            .entries.sortedBy { it.key }
            .mapNotNull { (years, list) ->
                memory(
                    MemoryKind.ANNIVERSARY, "year:$years",
                    if (years == 1) "Il y a un an" else "Il y a $years ans",
                    range(list), list,
                )
            }

        fun fromTag(kind: MemoryKind, s: TagSuggestion): Memory? {
            val list = s.photoIds.mapNotNull { byId[it] }
            if (list.isEmpty()) return null
            val title = if (kind == MemoryKind.EVENT) "Journée du " + s.tag.removePrefix("événement ")
            else s.tag.replaceFirstChar { it.uppercase() }
            return memory(kind, kind.name + ":" + s.tag, title, range(list), list)
        }

        val sorted = photos.sortedBy { it.dateTakenMillis }
        val trips = Suggester.trips(sorted, insights)
        val inTrip = trips.flatMap { it.photoIds }.toSet()
        val events = Suggester.events(sorted.filter { it.id !in inTrip && !it.isScreenshot && it.messagingSource == null })
        val others = trips.mapNotNull { fromTag(MemoryKind.TRIP, it) } + events.mapNotNull { fromTag(MemoryKind.EVENT, it) }
        return (anniversaries + others.sortedByDescending { it.photos.last().dateTakenMillis }).distinctBy { it.key }
    }

    /** Nombre d'années entre la photo et aujourd'hui si elle a été prise autour de la même date, sinon null. */
    fun yearsBetween(photo: Photo, today: Day): Int? {
        val taken = dayNumber(photo.year, photo.month, photo.day)
        // L'année voisine est testée pour les dates proches du 1er janvier.
        for (year in photo.year - 1..photo.year + 1) {
            if (abs(dayNumber(year, today.month, today.day) - taken) <= AROUND_DAYS) return today.year - year
        }
        return null
    }

    /** Numéro du jour depuis une origine fixe (calendrier grégorien). */
    fun dayNumber(year: Int, month: Int, day: Int): Int {
        val y = if (month <= 2) year - 1 else year
        val m = (month + 9) % 12
        return 365 * y + y / 4 - y / 100 + y / 400 + (m * 306 + 5) / 10 + day - 1
    }

    /** Choisit au plus [max] photos réparties sur toute la durée, en gardant la plus nette de chaque moment. */
    fun highlights(photos: List<Photo>, quality: Map<Long, PhotoQuality>, max: Int = MAX_HIGHLIGHTS): List<Photo> {
        if (photos.size <= max) return photos
        return (0 until max).map { i ->
            photos.subList(i * photos.size / max, (i + 1) * photos.size / max)
                .maxBy { quality[it.id]?.sharpness ?: 0f }
        }
    }

    private fun range(photos: List<Photo>): String {
        val a = photos.first()
        val b = photos.last()
        val first = Format.date(a.day, a.month, a.year)
        val last = Format.date(b.day, b.month, b.year)
        return if (first == last) first else "$first – $last"
    }
}
