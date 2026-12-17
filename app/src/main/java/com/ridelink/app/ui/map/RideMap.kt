package com.ridelink.app.ui.map

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.Gravity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ridelink.app.core.Fix
import com.ridelink.app.core.GeoPoint
import com.ridelink.app.core.NavState
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import android.graphics.Color as AColor

/** Free OpenFreeMap vector style (OSM data, no API key). */
private const val STYLE_URL = "https://tiles.openfreemap.org/styles/dark"

private const val SRC_ROUTE = "rl-route"
private const val SRC_DONE = "rl-route-done"
private const val SRC_DEST = "rl-dest"
private const val SRC_PUCK = "rl-puck"
private const val SRC_HEADING = "rl-heading"
private const val IMG_ARROW = "rl-arrow"

private val AMBER = AColor.parseColor("#FFB300")
private val CASING = AColor.parseColor("#3A2600")
private val DONE = AColor.parseColor("#6B6B6B")
private const val CAMERA_MS = 800

/**
 * Live OSM map (MapLibre) with the route, rider puck and destination.
 *
 * [follow] = camera tracks the rider (heading-up + tilted while navigating, north-up when idle).
 * Any user gesture calls [onUserPan]; the caller then shows a "Re-centre" button that sets
 * [follow] back to true. Animations never fight the user: they only run while following.
 */
@Composable
fun RideMap(
    fix: Fix?,
    nav: NavState,
    follow: Boolean,
    onUserPan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context)
    }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var cameraPlaced by remember { mutableStateOf(false) }
    val currentOnUserPan by rememberUpdatedState(onUserPan)

    MapViewLifecycle(mapView)

    DisposableEffect(mapView) {
        mapView.getMapAsync { m ->
            val density = context.resources.displayMetrics.density
            m.uiSettings.apply {
                isLogoEnabled = false // MapLibre logo is optional; OSM attribution below is kept.
                isAttributionEnabled = true
                attributionGravity = Gravity.BOTTOM or Gravity.START // top-right is under the search bar
                setAttributionMargins((6 * density).toInt(), 0, 0, (6 * density).toInt())
                isCompassEnabled = false
            }
            m.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) currentOnUserPan()
            }
            m.setStyle(Style.Builder().fromUri(STYLE_URL)) { s ->
                addRideLayers(context, s)
                style = s
            }
            map = m
        }
        onDispose { }
    }

    AndroidView(factory = { mapView }, modifier = modifier)

    // Route, travelled part and destination.
    LaunchedEffect(style, nav) {
        val s = style ?: return@LaunchedEffect
        var remaining: List<GeoPoint> = emptyList()
        var done: List<GeoPoint> = emptyList()
        val dest: GeoPoint? = when (nav) {
            is NavState.Active -> {
                val pts = nav.route.points
                val i = nav.progress.segmentIndex.coerceIn(0, (pts.size - 1).coerceAtLeast(0))
                remaining = listOf(nav.progress.snapped) + pts.drop(i + 1)
                done = pts.take(i + 1) + nav.progress.snapped
                nav.route.destination.point
            }
            is NavState.Routing -> nav.destination?.point
            is NavState.Arrived -> nav.destination.point
            else -> null
        }
        s.setGeoJson(SRC_ROUTE, collection(lineFeature(remaining)))
        s.setGeoJson(SRC_DONE, collection(lineFeature(done)))
        s.setGeoJson(SRC_DEST, collection(dest?.let { pointFeature(it) }))
    }

    // Rider puck: snapped onto the route while navigating, else the raw fix.
    val puck: GeoPoint? = (nav as? NavState.Active)?.progress?.snapped ?: fix?.point
    val bearing: Float? = fix?.bearing
    LaunchedEffect(style, puck, bearing) {
        val s = style ?: return@LaunchedEffect
        s.setGeoJson(SRC_PUCK, collection(puck?.let { pointFeature(it) }))
        s.setGeoJson(
            SRC_HEADING,
            collection(if (puck != null && bearing != null) pointFeature(puck, bearing.toDouble()) else null),
        )
    }

    // Camera follow.
    val navigating = nav is NavState.Active
    LaunchedEffect(map, puck, bearing, follow, navigating) {
        val m = map ?: return@LaunchedEffect
        val target = puck ?: return@LaunchedEffect
        if (!follow) return@LaunchedEffect
        val speed = fix?.speedKmh ?: 0f
        val position = if (navigating) {
            CameraPosition.Builder()
                .target(LatLng(target.lat, target.lng))
                .zoom(
                    when {
                        speed < 20f -> 17.0
                        speed > 60f -> 15.5
                        else -> 16.5
                    },
                )
                .tilt(45.0)
                .bearing(bearing?.toDouble() ?: m.cameraPosition.bearing)
                // Push the rider into the lower part of the map, leaving road ahead visible.
                .padding(0.0, mapView.height * 0.35, 0.0, 0.0)
                .build()
        } else {
            CameraPosition.Builder()
                .target(LatLng(target.lat, target.lng))
                .zoom(15.0)
                .tilt(0.0)
                .bearing(0.0)
                .padding(0.0, 0.0, 0.0, 0.0)
                .build()
        }
        val update = CameraUpdateFactory.newCameraPosition(position)
        if (!cameraPlaced) {
            m.moveCamera(update)
            cameraPlaced = true
        } else {
            m.animateCamera(update, CAMERA_MS)
        }
    }
}

// ---------------------------------------------------------------- style setup

private fun addRideLayers(context: Context, s: Style) {
    val empty = collection()
    listOf(SRC_ROUTE, SRC_DONE, SRC_DEST, SRC_PUCK, SRC_HEADING).forEach { id ->
        s.addSource(GeoJsonSource(id).apply { setGeoJson(empty) })
    }
    s.addImage(IMG_ARROW, arrowBitmap(context))

    // Route goes above every road but under the labels drawn after them, so street names stay
    // readable. (The OpenFreeMap style has early symbol layers below the roads; inserting under the
    // first symbol put the route beneath the road fill, leaving only its edges visible.)
    val layers = s.layers
    val lastLine = layers.indexOfLast { it is LineLayer }
    val firstLabel = layers.drop(lastLine + 1).firstOrNull { it is SymbolLayer }?.id
    fun addRouteLayer(layer: Layer) = if (firstLabel != null) s.addLayerBelow(layer, firstLabel) else s.addLayer(layer)

    addRouteLayer(
        LineLayer("rl-done-line", SRC_DONE).withProperties(
            PropertyFactory.lineColor(DONE),
            PropertyFactory.lineOpacity(0.6f),
            PropertyFactory.lineWidth(6f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )
    addRouteLayer(
        LineLayer("rl-route-casing", SRC_ROUTE).withProperties(
            PropertyFactory.lineColor(CASING),
            PropertyFactory.lineWidth(13f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )
    addRouteLayer(
        LineLayer("rl-route-line", SRC_ROUTE).withProperties(
            PropertyFactory.lineColor(AMBER),
            PropertyFactory.lineWidth(8f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )

    s.addLayer(
        CircleLayer("rl-dest-circle", SRC_DEST).withProperties(
            PropertyFactory.circleRadius(11f),
            PropertyFactory.circleColor(AColor.parseColor("#E53935")),
            PropertyFactory.circleStrokeColor(AColor.WHITE),
            PropertyFactory.circleStrokeWidth(3f),
            PropertyFactory.circlePitchAlignment(Property.CIRCLE_PITCH_ALIGNMENT_MAP),
        ),
    )
    s.addLayer(
        CircleLayer("rl-puck-halo", SRC_PUCK).withProperties(
            PropertyFactory.circleRadius(22f),
            PropertyFactory.circleColor(AMBER),
            PropertyFactory.circleOpacity(0.22f),
            PropertyFactory.circlePitchAlignment(Property.CIRCLE_PITCH_ALIGNMENT_MAP),
        ),
    )
    s.addLayer(
        CircleLayer("rl-puck", SRC_PUCK).withProperties(
            PropertyFactory.circleRadius(10f),
            PropertyFactory.circleColor(AMBER),
            PropertyFactory.circleStrokeColor(AColor.WHITE),
            PropertyFactory.circleStrokeWidth(3f),
            PropertyFactory.circlePitchAlignment(Property.CIRCLE_PITCH_ALIGNMENT_MAP),
        ),
    )
    s.addLayer(
        SymbolLayer("rl-heading", SRC_HEADING).withProperties(
            PropertyFactory.iconImage(IMG_ARROW),
            PropertyFactory.iconRotate(Expression.get("bearing")),
            PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
            PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_MAP),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
        ),
    )
}

/** Amber navigation chevron with a white outline, pointing north (rotated by the layer). */
private fun arrowBitmap(context: Context): Bitmap {
    val px = (34 * context.resources.displayMetrics.density).toInt()
    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val w = px.toFloat()
    val pad = w * 0.1f
    val path = Path().apply {
        moveTo(w / 2, pad)
        lineTo(w - pad, w - pad)
        lineTo(w / 2, w * 0.7f)
        lineTo(pad, w - pad)
        close()
    }
    c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AMBER; style = Paint.Style.FILL })
    c.drawPath(
        path,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AColor.WHITE; style = Paint.Style.STROKE; strokeWidth = w * 0.07f
            strokeJoin = Paint.Join.ROUND
        },
    )
    return bmp
}

private fun Style.setGeoJson(sourceId: String, json: String) {
    getSourceAs<GeoJsonSource>(sourceId)?.setGeoJson(json)
}

// ---------------------------------------------------------------- GeoJSON (org.json, no extra deps)

private fun collection(vararg features: JSONObject?): String =
    JSONObject()
        .put("type", "FeatureCollection")
        .put("features", JSONArray().apply { features.forEach { f -> if (f != null) put(f) } })
        .toString()

private fun coord(p: GeoPoint) = JSONArray().put(p.lng).put(p.lat)

private fun pointFeature(p: GeoPoint, bearing: Double? = null): JSONObject =
    JSONObject()
        .put("type", "Feature")
        .put("properties", JSONObject().apply { if (bearing != null) put("bearing", bearing) })
        .put("geometry", JSONObject().put("type", "Point").put("coordinates", coord(p)))

private fun lineFeature(points: List<GeoPoint>): JSONObject? {
    if (points.size < 2) return null
    val coords = JSONArray().apply { points.forEach { put(coord(it)) } }
    return JSONObject()
        .put("type", "Feature")
        .put("properties", JSONObject())
        .put("geometry", JSONObject().put("type", "LineString").put("coordinates", coords))
}

// ---------------------------------------------------------------- lifecycle

/** Forwards the host lifecycle (and low-memory callbacks) to the MapView; tears it down on dispose. */
@Composable
private fun MapViewLifecycle(mapView: MapView) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    DisposableEffect(lifecycle, mapView) {
        var created = false
        var started = false
        var resumed = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_CREATE -> if (!created) { mapView.onCreate(null); created = true }
                Lifecycle.Event.ON_START -> if (!started) { mapView.onStart(); started = true }
                Lifecycle.Event.ON_RESUME -> if (!resumed) { mapView.onResume(); resumed = true }
                Lifecycle.Event.ON_PAUSE -> if (resumed) { mapView.onPause(); resumed = false }
                Lifecycle.Event.ON_STOP -> if (started) { mapView.onStop(); started = false }
                else -> Unit // ON_DESTROY handled in onDispose (composition is disposed with the activity)
            }
        }
        val memory = object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = mapView.onLowMemory()
            override fun onTrimMemory(level: Int) = Unit
        }
        context.registerComponentCallbacks(memory)
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            context.unregisterComponentCallbacks(memory)
            if (resumed) mapView.onPause()
            if (started) mapView.onStop()
            if (created) mapView.onDestroy()
        }
    }
}
