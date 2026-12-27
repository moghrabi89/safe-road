package jo.saferoad.app.ui

import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.PI
import org.maplibre.geojson.Polygon
import org.maplibre.android.style.layers.FillLayer
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animate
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
private const val NIGHT_STYLE_URL = "asset://soft_style_night.json"
/** How far from a line a tap still counts, in pixels. */
private const val TAP = 24f
/** A jump longer than this is a new fix elsewhere, not movement. */
private const val GLIDE_LIMIT = 150.0
private val AMMAN = MapPoint(31.9539, 35.9106)

@Composable
fun MapPane(
    state: UiState,
    onLongPress: (LatLng) -> Unit,
    onSelect: (RouteKind) -> Unit,
    onMovedByHand: () -> Unit,
    onCentre: (LatLng) -> Unit,
    /** The style that reads the downloaded map, when it should be used. */
    offlineStyle: String? = null,
    /** Drawn in a small window over another app. */
    floating: Boolean = false,
) {
    val context = LocalContext.current
    val longPress by rememberUpdatedState(onLongPress)
    val select by rememberUpdatedState(onSelect)
    val movedByHand by rememberUpdatedState(onMovedByHand)
    val centre by rememberUpdatedState(onCentre)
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
                ready.addOnCameraMoveStartedListener { reason ->
                    if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) movedByHand()
                }
                ready.addOnCameraIdleListener {
                    ready.cameraPosition.target?.let { centre(LatLng(it.latitude, it.longitude)) }
                }
                map = ready
            }
        }
    }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            // Paused only once hidden: a paused screen may still be on show as a small window.
            when (event) {
                Lifecycle.Event.ON_START -> {
                    view.onStart()
                    view.onResume()
                }
                Lifecycle.Event.ON_STOP -> {
                    view.onPause()
                    view.onStop()
                }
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
    LaunchedEffect(map, offlineStyle, state.night) {
        val ready = map ?: return@LaunchedEffect
        style = null
        val url = if (state.night) NIGHT_STYLE_URL else STYLE_URL
        val builder = offlineStyle?.let { Style.Builder().fromJson(it) } ?: Style.Builder().fromUri(url)
        ready.setStyle(builder) { loaded ->
            addOverlayLayers(loaded, context.resources.displayMetrics.density, state.night)
            style = loaded
        }
    }
    LaunchedEffect(
        style, state.route, state.options, state.passed, state.screen, state.choosing, state.settings.alternatives,
    ) {
        style?.let { drawRoute(it, state.route, state.kind, otherWays(state)) }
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
    // While driving on the route the car is drawn on it; off it, exactly where it is.
    val driving = state.screen == Screen.NAVIGATING
    val car = (if (driving) state.progress?.onRoute else null) ?: state.position ?: state.customStart
    val facing = if (driving) state.heading ?: state.progress?.bearing else null
    // Glide between fixes instead of jumping once a second.
    var shown by remember { mutableStateOf<LatLng?>(null) }
    LaunchedEffect(style, car, facing) {
        val source = style?.source("me") ?: return@LaunchedEffect
        val from = shown
        val glide = from != null && car != null && Geo.distance(from, car) < GLIDE_LIMIT
        fun draw(point: LatLng?) {
            shown = point
            source.setGeoJson(car(point, facing))
        }
        if (!glide) return@LaunchedEffect draw(car)
        animate(0f, 1f, animationSpec = tween(900, easing = LinearEasing)) { t, _ ->
            draw(Geo.interpolate(from!!, car!!, t.toDouble()))
        }
    }
    // How sure the phone is of itself; while driving only a poor signal is worth showing.
    val ring = accuracyRing(state.position, state.accuracy, atLeast = if (driving) 30.0 else 12.0)
    LaunchedEffect(style, ring) {
        style?.source("accuracy")?.setGeoJson(
            FeatureCollection.fromFeatures(
                listOfNotNull(ring).map { points ->
                    Feature.fromGeometry(
                        Polygon.fromLngLats(listOf(points.map { Point.fromLngLat(it.lon, it.lat) })),
                    )
                },
            ),
        )
    }
    // The locate button: to the driver, clear of the card that covers the lower part.
    LaunchedEffect(map, state.locate) {
        val ready = map ?: return@LaunchedEffect
        val position = state.position ?: return@LaunchedEffect
        if (state.locate == 0 || driving) return@LaunchedEffect
        val camera = CameraPosition.Builder()
            .target(MapPoint(position.lat, position.lon))
            .zoom(16.5)
            // The pin for choosing a place marks the true middle, so no shift while choosing.
            .padding(0.0, 0.0, 0.0, if (state.picking) 0.0 else view.height * 0.3)
        ready.animateCamera(CameraUpdateFactory.newCameraPosition(camera.build()), 800)
    }
    LaunchedEffect(map, state.picking) {
        if (state.picking) map?.moveCamera(CameraUpdateFactory.paddingTo(0.0, 0.0, 0.0, 0.0))
    }
    LaunchedEffect(style, state.destination) {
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
    // Follow the car, facing the way it actually moves, until the driver moves the map.
    LaunchedEffect(map, state.screen, car, facing, state.following, floating, state.locate) {
        val ready = map ?: return@LaunchedEffect
        if (!driving) {
            ready.moveCamera(CameraUpdateFactory.paddingTo(0.0, 0.0, 0.0, 0.0))
            return@LaunchedEffect
        }
        val position = car ?: return@LaunchedEffect
        if (!state.following && !floating) return@LaunchedEffect
        val camera = CameraPosition.Builder()
            .target(MapPoint(position.lat, position.lon))
            .zoom(if (floating) 16.0 else 17.0)
            .tilt(55.0)
            // The car sits low on the screen, leaving the road ahead in view.
            .padding(0.0, view.height * 0.3, 0.0, 0.0)
        facing?.let { camera.bearing(it) }
        ready.easeCamera(CameraUpdateFactory.newCameraPosition(camera.build()), 1000, false)
    }

    AndroidView({ view }, Modifier.fillMaxSize())
}

private fun Style.source(id: String) = getSourceAs<GeoJsonSource>(id)

/** The route is drawn under the buildings so the town keeps its depth; markers stay on top. */
private fun addOverlayLayers(style: Style, density: Float, night: Boolean) {
    // A white rim would glare on the dark map.
    val rim = if (night) "#0E1621" else "#FFFFFF"
    // Line metrics let the chosen route fade from one shade to another along its length.
    style.addSource(GeoJsonSource("route", GeoJsonOptions().withLineMetrics(true)))
    for (id in listOf("others", "hazards", "focus", "accuracy", "me", "goal")) style.addSource(GeoJsonSource(id))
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
    line("others-edge", "others", 10f, color(rim))
    line("others-line", "others", 6f, own, PropertyFactory.lineOpacity(0.75f))
    line("route-glow", "route", 28f, PropertyFactory.lineBlur(12f), PropertyFactory.lineOpacity(0.45f))
    line("route-edge", "route", 16f, color(rim))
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
    line("hazard-edge", "hazards", 10f, color(rim))
    line("hazard-line", "hazards", 7f, color("#7A1F1F"), PropertyFactory.lineDasharray(arrayOf(0.8f, 1.2f)))

    style.addLayer(
        FillLayer("accuracy-fill", "accuracy").withProperties(
            PropertyFactory.fillColor(Color.parseColor("#2A7BE4")),
            PropertyFactory.fillOpacity(0.14f),
            PropertyFactory.fillOutlineColor(Color.parseColor("#2A7BE4")),
        ),
    )
    style.addImage("puck", puckImage(density))
    style.addImage("arrow", arrowImage(density))
    style.addImage("pin", pinImage(density))
    style.addLayer(
        SymbolLayer("me-puck", "me").withProperties(
            PropertyFactory.iconImage(Expression.get("icon")),
            PropertyFactory.iconRotate(Expression.get("bearing")),
            PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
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

/** The car while driving: the same disc with an arrow showing which way it faces. */
private fun arrowImage(density: Float): Bitmap {
    val bitmap = puckImage(density)
    val canvas = Canvas(bitmap)
    val mid = bitmap.width / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    val arrow = Path().apply {
        moveTo(mid, mid - 9 * density)
        lineTo(mid + 7 * density, mid + 7 * density)
        lineTo(mid, mid + 3 * density)
        lineTo(mid - 7 * density, mid + 7 * density)
        close()
    }
    canvas.drawPath(arrow, paint)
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

/** The circle the driver is somewhere inside, when it is wide enough to matter. */
internal fun accuracyRing(position: LatLng?, accuracy: Double?, atLeast: Double): List<LatLng>? {
    if (position == null || accuracy == null || accuracy < atLeast || accuracy > 1000) return null
    val north = accuracy / Geo.METERS_PER_DEGREE
    val east = north / cos(Math.toRadians(position.lat))
    return (0..48).map { step ->
        val angle = 2 * PI * (step % 48) / 48
        LatLng(position.lat + north * cos(angle), position.lon + east * sin(angle))
    }
}

/** The ways drawn beside the current one: never one whose turning has been driven past. */
internal fun otherWays(state: UiState): List<RouteOption> {
    val shown = state.screen == Screen.PREVIEW || state.choosing ||
        (state.screen == Screen.NAVIGATING && state.settings.alternatives)
    return if (shown) state.options.filter { it.kind != state.kind && it.kind !in state.passed } else emptyList()
}

private fun car(point: LatLng?, facing: Double?): FeatureCollection = FeatureCollection.fromFeatures(
    listOfNotNull(
        point?.let {
            Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)).apply {
                addStringProperty("icon", if (facing == null) "puck" else "arrow")
                addNumberProperty("bearing", facing ?: 0.0)
            }
        },
    ),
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
