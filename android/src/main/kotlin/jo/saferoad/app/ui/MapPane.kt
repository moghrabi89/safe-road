package jo.saferoad.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.Gravity
import androidx.compose.foundation.layout.fillMaxSize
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
import jo.saferoad.app.Screen
import jo.saferoad.app.UiState
import jo.saferoad.core.Geo
import jo.saferoad.core.LatLng
import jo.saferoad.core.Place
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import jo.saferoad.core.Route
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.PropertyValue
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.android.geometry.LatLng as MapPoint

/** Our own soft 3D style over free vector tiles (tools/build_style.py). */
private const val STYLE_URL = "asset://soft_style.json"
private val AMMAN = MapPoint(31.9539, 35.9106)

@Composable
fun MapPane(state: UiState, onLongPress: (LatLng) -> Unit, places: suspend () -> List<Place>) {
    val context = LocalContext.current
    val longPress by rememberUpdatedState(onLongPress)
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }

    val view = remember {
        MapView(context).apply {
            onCreate(null)
            getMapAsync { ready ->
                ready.cameraPosition = CameraPosition.Builder().target(AMMAN).zoom(15.8).tilt(55.0).build()
                ready.uiSettings.attributionGravity = Gravity.BOTTOM or Gravity.LEFT
                ready.uiSettings.logoGravity = Gravity.BOTTOM or Gravity.LEFT
                ready.addOnMapLongClickListener { point ->
                    longPress(LatLng(point.latitude, point.longitude))
                    true
                }
                ready.setStyle(STYLE_URL) { loaded ->
                    addOverlayLayers(loaded, context.resources.displayMetrics.density)
                    style = loaded
                }
                map = ready
            }
        }
    }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            view.onDestroy()
        }
    }

    LaunchedEffect(style) {
        val loaded = style ?: return@LaunchedEffect
        val features = withContext(Dispatchers.Default) { placeFeatures(places()) }
        loaded.source("places")?.setGeoJson(features)
    }
    LaunchedEffect(style, state.route) {
        style?.let { drawRoute(it, state.route) }
    }
    LaunchedEffect(style, state.position, state.destination, state.customStart) {
        style?.source("me")?.setGeoJson(points(state.position ?: state.customStart))
        style?.source("goal")?.setGeoJson(points(state.destination?.location))
    }
    // Show the driver's own neighbourhood, close enough for the buildings to stand up.
    var centred by remember { mutableStateOf(false) }
    LaunchedEffect(map, state.position) {
        val ready = map ?: return@LaunchedEffect
        val position = state.position ?: return@LaunchedEffect
        if (centred || state.screen != Screen.EXPLORE) return@LaunchedEffect
        centred = true
        ready.animateCamera(CameraUpdateFactory.newLatLng(MapPoint(position.lat, position.lon)), 900)
    }
    // Frame the whole route while previewing.
    LaunchedEffect(map, state.screen, state.route) {
        val ready = map ?: return@LaunchedEffect
        val route = state.route ?: return@LaunchedEffect
        if (state.screen != Screen.PREVIEW || route.points.size < 2) return@LaunchedEffect
        val bounds = LatLngBounds.Builder().includes(route.points.map { MapPoint(it.lat, it.lon) }).build()
        ready.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 90, 120, 90, view.height / 2), 900)
    }
    // Follow the driver with a tilted, heading up camera.
    LaunchedEffect(map, state.screen, state.position) {
        val ready = map ?: return@LaunchedEffect
        val position = state.position ?: return@LaunchedEffect
        if (state.screen != Screen.NAVIGATING) return@LaunchedEffect
        val camera = CameraPosition.Builder()
            .target(MapPoint(position.lat, position.lon))
            .zoom(17.0)
            .tilt(55.0)
        state.route?.let { heading(it, position) }?.let { camera.bearing(it) }
        ready.animateCamera(CameraUpdateFactory.newCameraPosition(camera.build()), 900)
    }

    AndroidView({ view }, Modifier.fillMaxSize())
}

/** Direction of the route a little ahead of [position]. */
private fun heading(route: Route, position: LatLng): Double? {
    val nearest = route.points.indices.minByOrNull { Geo.distance(route.points[it], position) } ?: return null
    val ahead = (nearest + 1..route.points.lastIndex)
        .firstOrNull { Geo.distance(route.points[nearest], route.points[it]) > 25 } ?: return null
    return Geo.bearing(route.points[nearest], route.points[ahead])
}

/** Streets and localities already have their names on the map. */
private fun placeFeatures(places: List<Place>): FeatureCollection = FeatureCollection.fromFeatures(
    places.filter { it.kind != "street" && it.kind != "locality" && it.kind != "poi" }.map {
        Feature.fromGeometry(Point.fromLngLat(it.location.lon, it.location.lat)).apply {
            addStringProperty("name", it.name)
            addStringProperty("kind", it.kind)
        }
    },
)

private fun Style.source(id: String) = getSourceAs<GeoJsonSource>(id)

/** The route is drawn under the buildings so the town keeps its depth; markers stay on top. */
private fun addOverlayLayers(style: Style, density: Float) {
    for (id in listOf("route", "hazards", "me", "goal")) style.addSource(GeoJsonSource(id))
    fun line(id: String, source: String, color: String, width: Float, vararg extra: PropertyValue<*>) =
        style.addLayerBelow(
            LineLayer(id, source).withProperties(
                PropertyFactory.lineColor(Color.parseColor(color)),
                PropertyFactory.lineWidth(width),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                *extra,
            ),
            "building-shadow",
        )
    line("route-glow", "route", "#14B8A6", 28f, PropertyFactory.lineBlur(12f), PropertyFactory.lineOpacity(0.45f))
    line("route-edge", "route", "#FFFFFF", 16f)
    line("route-shade", "route", "#0C7C70", 12f)
    line("route-line", "route", "#19B5A2", 9f)
    line("route-shine", "route", "#8CEBDD", 2.5f)
    line("hazard-shade", "hazards", "#C9620C", 12f)
    line("hazard-line", "hazards", "#FF9F2E", 9f)

    style.addImage("puck", puckImage(density))
    style.addImage("pin", pinImage(density))
    style.addLayer(
        SymbolLayer("me-puck", "me").withProperties(
            PropertyFactory.iconImage("puck"),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
        ),
    )
    style.addLayer(
        SymbolLayer("goal-pin", "goal").withProperties(
            PropertyFactory.iconImage("pin"),
            PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
        ),
    )
}

/** A glossy position marker: halo, raised white disc and a blue dome. */
private fun puckImage(density: Float): Bitmap {
    val size = (64 * density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val mid = size / 2f
    paint.color = 0x332A7BE4
    canvas.drawCircle(mid, mid, mid, paint)
    paint.color = Color.WHITE
    paint.setShadowLayer(5 * density, 0f, 3 * density, 0x66102A43)
    canvas.drawCircle(mid, mid, 15 * density, paint)
    paint.clearShadowLayer()
    paint.shader = RadialGradient(
        mid - 4 * density, mid - 5 * density, 18 * density,
        Color.parseColor("#7DC0FF"), Color.parseColor("#1668D8"), Shader.TileMode.CLAMP,
    )
    canvas.drawCircle(mid, mid, 10.5f * density, paint)
    return bitmap
}

/** A rounded destination pin standing on its own shadow. */
private fun pinImage(density: Float): Bitmap {
    val width = (48 * density).toInt()
    val height = (62 * density).toInt()
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val mid = width / 2f
    paint.color = 0x40102A43
    canvas.drawOval(mid - 11 * density, height - 7 * density, mid + 11 * density, height - density, paint)
    paint.shader = RadialGradient(
        mid - 6 * density, 14 * density, 34 * density,
        Color.parseColor("#4FE0C8"), Color.parseColor("#087A6B"), Shader.TileMode.CLAMP,
    )
    val body = Path().apply {
        moveTo(mid, height - 4 * density)
        cubicTo(mid - 6 * density, 46 * density, 4 * density, 36 * density, 4 * density, 22 * density)
        arcTo(4 * density, 2 * density, width - 4 * density, 42 * density, 180f, 180f, false)
        cubicTo(width - 4 * density, 36 * density, mid + 6 * density, 46 * density, mid, height - 4 * density)
        close()
    }
    canvas.drawPath(body, paint)
    paint.shader = null
    paint.color = Color.WHITE
    canvas.drawCircle(mid, 22 * density, 8 * density, paint)
    return bitmap
}

private fun points(point: LatLng?): FeatureCollection = FeatureCollection.fromFeatures(
    listOfNotNull(point?.let { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) }),
)

private fun line(points: List<LatLng>) =
    Feature.fromGeometry(LineString.fromLngLats(points.map { Point.fromLngLat(it.lon, it.lat) }))

private fun drawRoute(style: Style, route: Route?) {
    val all = route?.points.orEmpty()
    style.source("route")?.setGeoJson(
        FeatureCollection.fromFeatures(if (all.size > 1) listOf(line(all)) else emptyList()),
    )
    style.source("hazards")?.setGeoJson(
        FeatureCollection.fromFeatures(
            route?.exposures.orEmpty()
                .filter { it.endPoint > it.startPoint }
                .map { line(all.subList(it.startPoint, it.endPoint + 1)) },
        ),
    )
}
