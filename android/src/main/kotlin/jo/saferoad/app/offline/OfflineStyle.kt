package jo.saferoad.app.offline

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject

/** Points the app's map style at the files downloaded under [root] (a file:// address). */
fun offlineStyle(style: String, root: String): String {
    val original = Json.parseToJsonElement(style).jsonObject
    val tiles = buildJsonObject {
        put("type", JsonPrimitive("vector"))
        put("tiles", buildJsonArray { add(JsonPrimitive("$root/tiles/{z}/{x}/{y}.pbf")) })
        put("minzoom", JsonPrimitive(0))
        put("maxzoom", JsonPrimitive(14))
    }
    val sources = JsonObject(original.getValue("sources").jsonObject + ("openmaptiles" to tiles))
    val changed = original + mapOf(
        "sources" to sources,
        "glyphs" to JsonPrimitive("$root/fonts/{fontstack}/{range}.pbf"),
        "sprite" to JsonPrimitive("$root/sprite/ofm"),
    )
    return JsonObject(changed).toString()
}
