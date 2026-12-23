package jo.saferoad.server

import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import jo.saferoad.core.Graph
import jo.saferoad.core.PlaceIndex
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class ApplicationTest {
    private companion object {
        val graph by lazy { File("../data/jordan.srg").inputStream().use(Graph::load) }
        val places by lazy { File("../data/places.srp").inputStream().use(PlaceIndex::load) }
    }

    private fun serverTest(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application { safeRoadModule(graph, places) }
        block()
    }

    private suspend fun ApplicationTestBuilder.route(body: String) = client.post("/v1/route") {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    @Test
    fun `health reports loaded data`() = serverTest {
        assertContains(client.get("/health").bodyAsText(), "\"status\":\"ok\"")
    }

    @Test
    fun `routes between two points in Amman`() = serverTest {
        val response = route("""{"from":{"lat":31.9516,"lon":35.934},"to":{"lat":32.014,"lon":35.873}}""")
        assertEquals(HttpStatusCode.OK, response.status)
        assertContains(response.bodyAsText(), "\"steps\"")
    }

    @Test
    fun `rejects bad input and far away points`() = serverTest {
        assertEquals(HttpStatusCode.BadRequest, route("{}").status)
        assertEquals(HttpStatusCode.BadRequest, route("""{"from":{"lat":99,"lon":0},"to":{"lat":0,"lon":0}}""").status)
        val far = route("""{"from":{"lat":0,"lon":0},"to":{"lat":32.0,"lon":35.9}}""")
        assertEquals(HttpStatusCode.UnprocessableEntity, far.status)
        assertEquals(HttpStatusCode.BadRequest, client.get("/v1/rest-stops").status)
    }

    @Test
    fun `searches places in Arabic`() = serverTest {
        assertContains(client.get("/v1/search?q=الزرقاء").bodyAsText(), "الزرقاء")
    }
}
