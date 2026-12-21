package com.becommconcept.phototech.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.becommconcept.phototech.model.GeoPoint
import com.becommconcept.phototech.model.Photo

/** Photo placée sur la carte. */
data class MapPhoto(val photo: Photo, val point: GeoPoint)

/**
 * Carte des photos, fournie par chaque plateforme (OpenStreetMap sur Android).
 * [onOpen] reçoit les photos d'un regroupement touché.
 */
typealias PhotoMapContent = @Composable (photos: List<MapPhoto>, onOpen: (List<Photo>) -> Unit) -> Unit

val LocalPhotoMap = staticCompositionLocalOf<PhotoMapContent?> { null }
