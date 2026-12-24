package jo.saferoad.app.ui

import org.maplibre.android.style.layers.CircleLayer
import jo.saferoad.app.ahead
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.Gravity
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.expressions.Expression
import jo.saferoad.core.RouteOption
import jo.saferoad.core.RouteKind
import androidx.compose.ui.graphics.toArgb
import android.graphics.RectF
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
/** How far from a line a tap still counts, in pixels. */
private const val TAP = 24f
private val AMMAN = MapPoint(31.9539, 35.9106)

@Composable
fun MapPane(
    state: UiState,
    onLongPress: (LatLng) -> Unit,
    onSelect: (RouteKind) -> Unit,
    /** The style that reads the downloaded map, when it should be used. */
    offlineStyle: String? = null,
) {
    val context = LocalContext.current
    val longPress by rememberUpdatedState(onLongPress)
    val select by rememberUpdatedState(onSelect)
    val screen by rememberUpdatedState(state.screen)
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
                ready.addOnMapClickListener { point ->
                    // Tapping one of the faded ways takes it.
                    val at = ready.projection.toScreenLocation(point)
                    val around = RectF(at.x - TAP, at.y - TAP, at.x + TAP, at.y + TAP)
                    val kind = ready.queryRenderedFeatures(around, "others-line")
                        .firstOrNull()?.getStringProperty("kind")
                    if (kind != null && screen == Screen.PREVIEW) select(RouteKind.valueOf(kind))
                    kind != null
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

    // Switching between the online and the downloaded map reloads the style.
    LaunchedEffect(map, offlineStyle) {
        val ready = map ?: return@LaunchedEffect
        style = null
        val builder = offlineStyle?.let { Style.Builder().fromJson(it) } ?: Style.Builder().fromUri(STYLE_URL)
        ready.setStyle(builder) { loaded ->
            addOverlayLayers(loaded, context.resources.displayMetrics.density)
            style = loaded
        }
    }
    LaunchedEffect(style, state.route, state.options, state.screen, state.choosing) {
        val others = state.options.filter {
            it.kind != state.kind && (state.screen == Screen.PREVIEW || state.choosing)
        }
        style?.let { drawRoute(it, state.route, state.kind, others) }
    }
    // While looking ahead, the camera goes to the point being described.
    val looking = state.tour?.let { index -> state.route?.let { ahead(it).getOrNull(index)?.at } }
    LaunchedEffect(style, looking) {
        style?.source("focus")?.setGeoJson(
            FeatureCollection.fromFeatures(
                listOfNotNull(looking).map { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) },
            ),
        )
        if (looking != null) {
            map?.animateCamera(CameraUpdateFactory.newLatLngZoom(MapPoint(looking.lat, looking.lon), 16.5), 900)
        }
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
        ready.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 90, 120, 90, view.height * 3 / 5), 900)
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

private fun Style.source(id: String) = getSourceAs<GeoJsonSource>(id)

/** The route is drawn under the buildings so the town keeps its depth; markers stay on top. */
private fun addOverlayLayers(style: Style, density: Float) {
    // Line metrics let the chosen route fade from one shade to another along its length.
    style.addSource(GeoJsonSource("route", GeoJsonOptions().withLineMetrics(true)))
    for (id in listOf("others", "hazards", "focus", "me", "goal")) style.addSource(GeoJsonSource(id))
    fun line(id: String, source: String, width: Float, vararg extra: PropertyValue<*>) =
        style.addLayerBelow(
            LineLayer(id, source).withProperties(
                PropertyFactory.lineWidth(width),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                *extra,
            ),
            "building-shadow",
        )
    fun color(hex: String) = PropertyFactory.lineColor(Color.parseColor(hex))
    val own = PropertyFactory.lineColor(Expression.toColor(Expression.get("color")))
    line("others-edge", "others", 10f, color("#FFFFFF"))
    line("others-line", "others", 6f, own, PropertyFactory.lineOpacity(0.75f))
    line("route-glow", "route", 28f, PropertyFactory.lineBlur(12f), PropertyFactory.lineOpacity(0.45f))
    line("route-edge", "route", 16f, color("#FFFFFF"))
    line("route-shade", "route", 12f)
    line("route-line", "route", 8.5f)
    // Dashes, so that an unwanted stretch stands out on a route of any colour.
    style.addLayer(
        CircleLayer("focus-ring", "focus").withProperties(
            PropertyFactory.circleRadius(18f),
            PropertyFactory.circleColor(Color.parseColor("#33109E8C")),
            PropertyFactory.circleStrokeWidth(4f),
            PropertyFactory.circleStrokeColor(Color.parseColor("#109E8C")),
        ),
    )
    line("hazard-edge", "hazards", 10f, color("#FFFFFF"))
    line("hazard-line", "hazards", 7f, color("#7A1F1F"), PropertyFactory.lineDasharray(arrayOf(0.8f, 1.2f)))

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

private fun drawRoute(style: Style, route: Route?, kind: RouteKind, others: List<RouteOption>) {
    val all = route?.points.orEmpty()
    style.source("route")?.setGeoJson(
        FeatureCollection.fromFeatures(if (all.size > 1) listOf(line(all)) else emptyList()),
    )
    style.source("others")?.setGeoJson(
        FeatureCollection.fromFeatures(
            others.filter { it.route.points.size > 1 }.map {
                line(it.route.points).apply {
                    addStringProperty("kind", it.kind.name)
                    addStringProperty("color", "#%06X".format(it.kind.look.deep.toArgb() and 0xFFFFFF))
                }
            },
        ),
    )
    style.source("hazards")?.setGeoJson(
        FeatureCollection.fromFeatures(
            route?.exposures.orEmpty()
                .filter { it.endPoint > it.startPoint }
                .map { line(all.subList(it.startPoint, it.endPoint + 1)) },
        ),
    )
    val look = kind.look
    fun gradient(from: Int, to: Int) = PropertyFactory.lineGradient(
        Expression.interpolate(
            Expression.linear(), Expression.lineProgress(),
            Expression.stop(0f, Expression.color(from)), Expression.stop(1f, Expression.color(to)),
        ),
    )
    style.getLayer("route-glow")?.setProperties(PropertyFactory.lineColor(look.light.toArgb()))
    style.getLayer("route-shade")?.setProperties(PropertyFactory.lineColor(look.deep.toArgb()))
    style.getLayer("route-line")?.setProperties(gradient(look.light.toArgb(), look.deep.toArgb()))
}
