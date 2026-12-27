package jo.saferoad.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RouteOptionsTest {
    private val graph by lazy { File("../data/jordan.srg").inputStream().use(Graph::load) }
    private val downtown = LatLng(31.9516, 35.9340)
    private val university = LatLng(32.0140, 35.8730)

    @Test
    fun `offers several ways, calm first, and judges them all by the driver's choices`() {
        val router = Router(graph)
        val options = router.options(RouteRequest(downtown, university)).options
        println(options.joinToString { "${it.kind} ${(it.route.seconds / 60).toInt()} min exposed ${it.route.exposedMeters.toInt()}" })
        assertEquals(RouteKind.CALM, options.first().kind)
        assertTrue(options.size >= 2, "only one way offered")
        val calm = options.first().route
        options.drop(1).forEach { assertTrue(it.route.points != calm.points) }
        val direct = options.single { it.kind == RouteKind.DIRECT }.route
        // The quick way uses main roads, and says so.
        assertTrue(direct.seconds < calm.seconds)
        assertTrue(direct.exposedMeters > calm.exposedMeters)
        assertTrue(direct.exposures.none { it.hazard == Hazard.TUNNEL })
    }

    @Test
    fun `a single kind matches what the list offered`() {
        val router = Router(graph)
        val request = RouteRequest(downtown, university)
        for (option in router.options(request).options) {
            val again = router.route(request, option.kind) as RouteResult.Success
            assertEquals(option.route.points, again.route.points, option.kind.name)
        }
    }

    @Test
    fun `stops early when nobody waits for the other ways any more`() {
        val found = Router(graph).options(RouteRequest(downtown, university)) { false }
        assertEquals(listOf(RouteKind.CALM), found.options.map { it.kind })
    }

    @Test
    fun `says why there are no ways`() {
        val found = Router(graph).options(RouteRequest(LatLng(31.0, 38.5), university))
        assertTrue(found.options.isEmpty())
        assertEquals(RouteResult.OffNetwork(isOrigin = true), found.failure)
    }
}
