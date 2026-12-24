package jo.saferoad.app

import jo.saferoad.app.offline.Download
import jo.saferoad.app.offline.MAX_TILES
import jo.saferoad.app.offline.MapPack
import jo.saferoad.app.offline.OfflineMaps
import jo.saferoad.app.offline.PACKS
import jo.saferoad.app.offline.Tile
import jo.saferoad.app.offline.offlineStyle
import jo.saferoad.app.offline.tileAt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class OfflineMapsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val tiny = MapPack("aqaba", "العقبة", 35.00, 29.52, 35.01, 29.53)
    private val calls = AtomicInteger()
    private var failing = false

    private fun server(url: String): Download {
        calls.incrementAndGet()
        if (failing) return Download(500, ByteArray(0), false)
        return if (url.endsWith("/planet")) {
            Download(200, """{"tiles":["https://example/{z}/{x}/{y}.pbf"]}""".toByteArray(), false)
        } else {
            Download(200, byteArrayOf(1, 2, 3), false)
        }
    }

    private fun maps(root: File) = OfflineMaps(root, CoroutineScope(Dispatchers.Default), ::server)

    private fun OfflineMaps.finish(pack: MapPack) = runBlocking {
        download(pack)
        withTimeout(10_000) { state.first { it.active == null } }
    }

    @Test
    fun `every pack stays within what the tile server allows`() {
        for (pack in PACKS) {
            assertTrue(pack.tiles().size in 1..MAX_TILES, "${pack.id}: ${pack.tiles().size} tiles")
        }
        assertEquals(PACKS.size, PACKS.map { it.id }.toSet().size)
    }

    @Test
    fun `finds the tile of a known place`() {
        assertEquals(9826 to 6655, tileAt(31.9539, 35.9106, 14))
    }

    @Test
    fun `downloads a pack once, remembers it and can delete it`() {
        val root = folder.newFolder()
        val maps = maps(root)
        assertContains(maps.finish(tiny).installed, "aqaba")
        val tile: Tile = tiny.tiles().first()
        assertTrue(File(root, "tiles/${tile.z}/${tile.x}/${tile.y}.pbf").exists())
        assertTrue(File(root, "fonts/Noto Sans Bold/1536-1791.pbf").exists())
        assertTrue(File(root, "sprite/ofm@2x.png").exists())
        val used = calls.get()
        maps.finish(tiny)
        assertEquals(used, calls.get(), "nothing is fetched twice")
        assertContains(maps(root).state.value.installed, "aqaba")
        maps.delete(PACKS.first { it.id == "aqaba" })
        assertFalse("aqaba" in maps.state.value.installed)
    }

    @Test
    fun `reports a failed download and does not count it as installed`() {
        failing = true
        val state = maps(folder.newFolder()).finish(tiny)
        assertNotNull(state.error)
        assertTrue(state.installed.isEmpty())
    }

    @Test
    fun `the offline style reads only local files`() {
        val style = File("src/main/assets/soft_style.json").readText()
        val offline = offlineStyle(style, "file:///data/offline")
        assertFalse("https://tiles.openfreemap.org" in offline)
        assertContains(offline, "file:///data/offline/tiles/{z}/{x}/{y}.pbf")
        assertContains(offline, "file:///data/offline/sprite/ofm")
    }
}
