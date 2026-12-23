package jo.saferoad.app.ui

import android.graphics.Color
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
import jo.saferoad.core.Route
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.android.geometry.LatLng as MapPoint

/** Free vector tiles without an API key, including 3D buildings. */
private const val STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
private val AMMAN = MapPoint(31.9539, 35.9106)

@Composable
fun MapPane(state: UiState, onLongPress: (LatLng) -> Unit) {
    val context = LocalContext.current
    val longPress by rememberUpdatedState(onLongPress)
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }

    val view = remember {
        MapView(context).apply {
            onCreate(null)
            getMapAsync { ready ->
                ready.cameraPosition = CameraPosition.Builder().target(AMMAN).zoom(12.0).tilt(45.0).build()
                ready.uiSettings.attributionGravity = Gravity.BOTTOM or Gravity.LEFT
                ready.uiSettings.logoGravity = Gravity.BOTTOM or Gravity.LEFT
                ready.addOnMapLongClickListener { point ->
                    longPress(LatLng(point.latitude, point.longitude))
                    true
                }
                ready.setStyle(STYLE_URL) { loaded ->
                    preferArabicLabels(loaded)
                    addOverlayLayers(loaded)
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

    LaunchedEffect(style, state.route) {
        style?.let { drawRoute(it, state.route) }
    }
    LaunchedEffect(style, state.position, state.destination, state.customStart) {
        style?.source("me")?.setGeoJson(points(state.position ?: state.customStart))
        style?.source("goal")?.setGeoJson(points(state.destination?.location))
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

private fun preferArabicLabels(style: Style) {
    val arabic = Expression.coalesce(Expression.get("name:ar"), Expression.get("name"))
    style.layers.filterIsInstance<SymbolLayer>()
        .filter { it.textField.expression?.toString()?.contains("name") == true }
        .forEach { it.setProperties(PropertyFactory.textField(arabic)) }
}

private fun Style.source(id: String) = getSourceAs<GeoJsonSource>(id)

private fun addOverlayLayers(style: Style) {
    for (id in listOf("route", "hazards", "me", "goal")) style.addSource(GeoJsonSource(id))
    fun line(id: String, source: String, color: String, width: Float) = style.addLayer(
        LineLayer(id, source).withProperties(
            PropertyFactory.lineColor(Color.parseColor(color)),
            PropertyFactory.lineWidth(width),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )
    line("route-shadow", "route", "#0B5F56", 11f)
    line("route-line", "route", "#22C3AE", 7f)
    line("hazard-line", "hazards", "#F08A24", 8f)
    for ((id, color) in listOf("me" to "#1D6FE0", "goal" to "#0E8C7F")) {
        style.addLayer(
            CircleLayer("$id-dot", id).withProperties(
                PropertyFactory.circleRadius(9f),
                PropertyFactory.circleColor(Color.parseColor(color)),
                PropertyFactory.circleStrokeWidth(4f),
                PropertyFactory.circleStrokeColor(Color.WHITE),
            ),
        )
    }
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
