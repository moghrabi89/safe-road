package jo.saferoad.app.offline

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPInputStream

data class OfflineState(
    val installed: Set<String> = emptySet(),
    /** The pack being downloaded, and how far along it is (0..1). */
    val active: String? = null,
    val progress: Float = 0f,
    val error: String? = null,
)

/** A response body as it came over the network. */
class Download(val status: Int, val body: ByteArray, val gzipped: Boolean)

private const val SERVER = "https://tiles.openfreemap.org"

/** Required by the server's terms: an identifier of this app. */
private const val USER_AGENT = "SafeRoad/1.8.1 (Android; jo.saferoad.app)"
private const val PARALLEL = 4
private val FONTS = listOf("Noto Sans Regular", "Noto Sans Bold")

/** Latin, Arabic (with its presentation forms) and punctuation. */
private val GLYPH_STARTS = listOf(0, 256, 512, 768, 1536, 1792, 8192, 8448, 64256, 64512, 64768, 65024, 65280)

/** Downloads map packs into [root] and remembers which are complete. */
class OfflineMaps(
    private val root: File,
    private val scope: CoroutineScope,
    private val fetch: (String) -> Download = ::httpGet,
) {
    private val mutableState = MutableStateFlow(OfflineState(installed = installed()))
    val state = mutableState.asStateFlow()
    private var job: Job? = null

    private fun marker(id: String) = File(root, "$id.done")

    private fun installed() = PACKS.map { it.id }.filter { marker(it).exists() }.toSet()

    private fun file(tile: Tile) = File(root, "tiles/${tile.z}/${tile.x}/${tile.y}.pbf")

    /** Starts one pack; only one at a time, and only when the driver asks. */
    fun download(pack: MapPack) {
        if (job?.isActive == true) return
        mutableState.update { it.copy(active = pack.id, progress = 0f, error = null) }
        job = scope.launch(Dispatchers.IO) {
            try {
                fetchPack(pack)
                marker(pack.id).writeText("")
                mutableState.update { it.copy(active = null, installed = installed()) }
            } catch (cancelled: CancellationException) {
                mutableState.update { it.copy(active = null) }
                throw cancelled
            } catch (error: Exception) {
                mutableState.update {
                    it.copy(active = null, error = "تعذّر التنزيل. تحقق من الإنترنت ثم أعد المحاولة، وسيكمل من حيث توقف.")
                }
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    /** Removes a pack, keeping the tiles that another installed pack also needs. */
    fun delete(pack: MapPack) {
        marker(pack.id).delete()
        val kept = PACKS.filter { marker(it.id).exists() }.flatMapTo(HashSet()) { it.tiles() }
        pack.tiles().filterNot { it in kept }.forEach { file(it).delete() }
        mutableState.update { it.copy(installed = installed()) }
    }

    private suspend fun fetchPack(pack: MapPack) {
        val tiles = pack.tiles()
        require(tiles.size <= MAX_TILES) { "pack ${pack.id} is larger than the server allows" }
        val wanted = shared() + tiles.map { tile -> file(tile) to { template: String ->
            template.replace("{z}", "${tile.z}").replace("{x}", "${tile.x}").replace("{y}", "${tile.y}")
        } }
        val missing = wanted.filterNot { it.first.exists() }
        if (missing.isEmpty()) return
        val template = tileTemplate()
        val bytes = AtomicLong()
        val done = AtomicInteger()
        val gate = Semaphore(PARALLEL)
        coroutineScope {
            missing.map { (target, url) ->
                async {
                    gate.withPermit {
                        ensureActive()
                        val total = bytes.addAndGet(save(url(template), target))
                        if (total > MAX_BYTES) throw IOException("pack ${pack.id} exceeds the size limit")
                        mutableState.update { it.copy(progress = done.incrementAndGet().toFloat() / missing.size) }
                    }
                }
            }.awaitAll()
        }
    }

    /** Fonts and icons, needed once whatever the pack. */
    private fun shared(): List<Pair<File, (String) -> String>> {
        val fonts = FONTS.flatMap { font ->
            GLYPH_STARTS.map { start ->
                val range = "$start-${start + 255}"
                val url = "$SERVER/fonts/${font.replace(" ", "%20")}/$range.pbf"
                File(root, "fonts/$font/$range.pbf") to { _: String -> url }
            }
        }
        val icons = listOf(".json", ".png", "@2x.json", "@2x.png").map { suffix ->
            File(root, "sprite/ofm$suffix") to { _: String -> "$SERVER/sprites/ofm_f384/ofm$suffix" }
        }
        return fonts + icons
    }

    /** The address of the current tiles, which changes with each weekly map release. */
    private fun tileTemplate(): String {
        val answer = fetch("$SERVER/planet")
        if (answer.status != 200) throw IOException("tile index: ${answer.status}")
        val json = Json.parseToJsonElement(unpack(answer).decodeToString()).jsonObject
        return json.getValue("tiles").jsonArray.first().jsonPrimitive.content
    }

    /** Writes one file and returns the bytes it took on the network. */
    private fun save(url: String, target: File): Long {
        val answer = fetch(url)
        // Empty sea and desert have no tile; an empty file records that there is nothing to draw.
        val content = when (answer.status) {
            200 -> unpack(answer)
            204, 404 -> ByteArray(0)
            else -> throw IOException("$url: ${answer.status}")
        }
        target.parentFile?.mkdirs()
        // Written aside first, so that an interrupted download leaves no half file behind.
        val part = File(target.path + ".part")
        part.writeBytes(content)
        if (!part.renameTo(target)) throw IOException("cannot write $target")
        return answer.body.size.toLong()
    }

    private fun unpack(answer: Download) =
        if (answer.gzipped) GZIPInputStream(ByteArrayInputStream(answer.body)).readBytes() else answer.body
}

private fun httpGet(url: String): Download {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("User-Agent", USER_AGENT)
        // Asked for explicitly, so that the size counted is what actually travelled.
        connection.setRequestProperty("Accept-Encoding", "gzip")
        val status = connection.responseCode
        val body = if (status == 200) connection.inputStream.use { it.readBytes() } else ByteArray(0)
        return Download(status, body, connection.contentEncoding.equals("gzip", ignoreCase = true))
    } finally {
        connection.disconnect()
    }
}
