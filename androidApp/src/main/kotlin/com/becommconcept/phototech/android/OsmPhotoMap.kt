package com.becommconcept.phototech.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.ui.MapPhoto
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import kotlin.math.floor
import kotlin.math.pow

/** Carte OpenStreetMap ; les photos proches sont regroupées en cercles numérotés selon le zoom. */
@Composable
fun OsmPhotoMap(photos: List<MapPhoto>, onOpen: (List<Photo>) -> Unit) {
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary.toArgb()
    val onAccent = MaterialTheme.colorScheme.onPrimary.toArgb()
    val mapView = remember {
        Configuration.getInstance().apply {
            userAgentValue = context.packageName
            osmdroidBasePath = context.filesDir.resolve("osmdroid")
            osmdroidTileCache = context.cacheDir.resolve("osmdroid-tiles")
        }
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 2.0
            maxZoomLevel = 19.0
        }
    }
    DisposableEffect(mapView) {
        mapView.onResume()
        onDispose { mapView.onPause(); mapView.onDetach() }
    }
    AndroidView(
        factory = {
            val points = photos.map { GeoPoint(it.point.lat, it.point.lon) }
            mapView.post {
                if (points.size == 1) {
                    mapView.controller.setZoom(12.0)
                    mapView.controller.setCenter(points[0])
                } else {
                    runCatching { mapView.zoomToBoundingBox(BoundingBox.fromGeoPoints(points).increaseByScale(1.3f), false) }
                }
                cluster(context, mapView, photos, accent, onAccent, onOpen)
            }
            mapView.addMapListener(object : MapListener {
                private var lastZoom = -1
                override fun onScroll(event: ScrollEvent?) = false
                override fun onZoom(event: ZoomEvent?): Boolean {
                    val z = mapView.zoomLevelDouble.toInt()
                    if (z != lastZoom) {
                        lastZoom = z
                        cluster(context, mapView, photos, accent, onAccent, onOpen)
                    }
                    return false
                }
            })
            mapView
        },
        modifier = Modifier.fillMaxSize(),
    )
}

private fun cluster(
    context: Context,
    map: MapView,
    photos: List<MapPhoto>,
    accent: Int,
    onAccent: Int,
    onOpen: (List<Photo>) -> Unit,
) {
    // Cellule d'environ 60 pixels à l'écran pour le zoom courant.
    val cellDegrees = 360.0 / 2.0.pow(map.zoomLevelDouble) * 60 / 256
    val groups = photos.groupBy { floor(it.point.lat / cellDegrees) to floor(it.point.lon / cellDegrees) }
    map.overlays.removeAll { it is Marker }
    groups.values.forEach { group ->
        val marker = Marker(map)
        marker.position = GeoPoint(group.map { it.point.lat }.average(), group.map { it.point.lon }.average())
        marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        marker.icon = BitmapDrawable(context.resources, bubble(context, group.size, accent, onAccent))
        marker.setOnMarkerClickListener { _, _ ->
            onOpen(group.map { it.photo }.sortedByDescending { it.dateTakenMillis })
            true
        }
        map.overlays.add(marker)
    }
    map.invalidate()
}

private fun bubble(context: Context, count: Int, color: Int, textColor: Int): Bitmap {
    val density = context.resources.displayMetrics.density
    val size = ((if (count >= 100) 44 else 36) * density).toInt()
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    c.drawCircle(size / 2f, size / 2f, size / 2f - density, paint)
    paint.color = android.graphics.Color.WHITE
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 2 * density
    c.drawCircle(size / 2f, size / 2f, size / 2f - 2 * density, paint)
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = textColor
        textSize = 13 * density
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    c.drawText(if (count > 999) "999+" else "$count", size / 2f, size / 2f - (text.descent() + text.ascent()) / 2, text)
    return bmp
}
