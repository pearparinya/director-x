package com.pearparinya.automovie

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShortCatalogIdsTest {
    @Test fun signedHistorical44PersistentFixture() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val phase = InstrumentationRegistry.getArguments().getString("historical_phase")
        org.junit.Assume.assumeTrue(phase == "seed" || phase == "verify")
        val root = File(context.filesDir, "historical44_upgrade_fixture")
        val registry = File(root, "ids.json")
        val expected = File(root, "expected.json")
        if (phase == "seed") {
            assertFalse(root.exists())
            assertTrue(root.mkdirs())
            val library = MasterLibrary(File(root, "bundled")) { context.assets.open(it).use { stream -> stream.readBytes() } }
            val entries = library.entries()
            assertEquals(24, entries.size)
            val ids = entries.map { it.id } + (0 until 20).map { "fixture-user-$it" }
            val aliases = ShortCatalogIds(registry).assign(ids.map { it to "มนุษย์" })
            val rows = org.json.JSONArray()
            ids.forEachIndexed { index, id ->
                val bytes = library.source(entries[index % entries.size]).readBytes()
                File(root, "$id.master").writeBytes(bytes)
                rows.put(org.json.JSONObject().put("physicalId", id).put("shortId", aliases.getValue(id)).put("sha256", MasterLibrary.digest(bytes)))
            }
            expected.writeText(rows.toString())
        }
        val rows = org.json.JSONArray(expected.readText())
        assertEquals(44, rows.length())
        val aliases = org.json.JSONObject(registry.readText())
        assertEquals(44, aliases.length())
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val id = row.getString("physicalId")
            assertEquals(row.getString("shortId"), aliases.getString(id))
            assertEquals(row.getString("sha256"), MasterLibrary.digest(File(root, "$id.master").readBytes()))
        }
        android.util.Log.i("Historical44Upgrade", "PASS phase=$phase count=44 manifest=" + MasterLibrary.digest(expected.readBytes()) + " isolated fixture")
    }
    @Test fun historical44AliasesAndImageBytesSurviveCanonicalCatalogReopen() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "historical44-" + System.nanoTime())
        try {
            val library = MasterLibrary(File(root, "bundled")) { path -> context.assets.open(path).use { it.readBytes() } }
            val bundled = library.entries()
            assertEquals(24, bundled.size)
            val physical = linkedMapOf<String, File>()
            bundled.forEach { entry -> physical[entry.id] = library.source(entry) }
            // Synthetic user-import slots use real image bytes, not claimed device originals.
            repeat(20) { index ->
                val id = "fixture-user-$index"
                physical[id] = File(root, "user/$id.master").apply {
                    parentFile!!.mkdirs()
                    writeBytes(library.source(bundled[index]).readBytes())
                }
            }
            val file = File(root, "ids.json")
            val items = physical.keys.map { it to "มนุษย์" }
            val before = ShortCatalogIds(file).assign(items)
            assertEquals(44, before.size)
            val registryBytes = file.readBytes()
            val hashes = physical.mapValues { MasterLibrary.digest(it.value.readBytes()) }
            val canonical = com.pearparinya.automovie.stand.StandOwnershipRegistry.all.filterNot { it.humanId == "PIEROS" }.map { it.humanId to "มนุษย์" }
            for (channel in listOf("PIA_STAND", "UNIVERSE_STAND")) {
                assertEquals(before, ShortCatalogIds(file).assign(canonical.reversed()))
                assertEquals(before, ShortCatalogIds(file).assign(items.reversed()))
                assertArrayEquals(registryBytes, file.readBytes())
                assertEquals(hashes, physical.mapValues { MasterLibrary.digest(it.value.readBytes()) })
                android.util.Log.i("HistoricalMasterIntegrity", "PASS $channel isolated alias preservation 44 slots (24 bundled, 20 simulated imports); not device baseline")
            }
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                val archive = File(root, "historical.zip")
                val manifest = org.json.JSONArray()
                val sources = mutableMapOf<Pair<String,String>,File>()
                physical.entries.forEachIndexed { index, (id, source) ->
                    val rowId = "ROW_" + (index + 1).toString().padStart(3, '0')
                    manifest.put(org.json.JSONObject().put("kind", "HISTORICAL").put("id", rowId)
                        .put("physicalId", id).put("shortId", before.getValue(id)).put("sha256", hashes.getValue(id)))
                    sources["HISTORICAL" to rowId] = source
                }
                scenario.onActivity { it.writeStandMasterArchive(archive, manifest.toString(), sources) }
                java.util.zip.ZipFile(archive).use { zip ->
                    assertEquals(45, zip.size())
                    val rows = org.json.JSONArray(zip.getInputStream(zip.getEntry("manifest.json")).bufferedReader().use { it.readText() })
                    assertEquals(44, rows.length())
                    for (i in 0 until rows.length()) {
                        val row = rows.getJSONObject(i)
                        val id = row.getString("physicalId")
                        assertEquals(before.getValue(id), row.getString("shortId"))
                        assertEquals(hashes.getValue(id), MasterLibrary.digest(zip.getInputStream(zip.getEntry(row.getString("archivePath"))).use { it.readBytes() }))
                    }
                }
                assertEquals(hashes, physical.mapValues { MasterLibrary.digest(it.value.readBytes()) })
                assertArrayEquals(registryBytes, file.readBytes())
            }
            val backup = File(root, "backup.json").apply { writeBytes(registryBytes) }
            ShortCatalogIds(file).mergeBackup(backup)
            assertEquals(before, ShortCatalogIds(file).assign(items))
            assertEquals(hashes, physical.mapValues { MasterLibrary.digest(it.value.readBytes()) })
        } finally { root.deleteRecursively() }
    }
    @Test fun stableAcrossReorderRemovalAndNewEntries() {
        val dir=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"shortid-test-${System.nanoTime()}")
        try {
            val file=File(dir,"ids.json"); val store=ShortCatalogIds(file)
            val first=store.assign(listOf("legacy-human" to "มนุษย์","legacy-ghost" to "ผี วิญญาณ และภูต","legacy-prop" to "อาวุธและอุปกรณ์"))
            assertEquals("H001",first["legacy-human"]); assertEquals("G001",first["legacy-ghost"]); assertEquals("P001",first["legacy-prop"])
            val next=ShortCatalogIds(file).assign(listOf("legacy-ghost" to "มนุษย์","new-human" to "มนุษย์"))
            assertEquals("G001",next["legacy-ghost"]); assertEquals("H001",next["legacy-human"]); assertEquals("H002",next["new-human"])
            assertEquals(4,next.values.toSet().size)
        } finally { dir.deleteRecursively() }
    }
    @Test fun corruptRegistryDoesNotSilentlyReplaceExistingIds() {
        val dir=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"shortid-corrupt-${System.nanoTime()}")
        try { dir.mkdirs(); val file=File(dir,"ids.json"); file.writeText("{broken")
            assertTrue(runCatching { ShortCatalogIds(file).assign(listOf("a" to "มนุษย์")) }.isFailure)
            assertEquals("{broken",file.readText())
        } finally { dir.deleteRecursively() }
    }
    @Test fun restoreRegistryRejectsCollisionsWithoutReplacingExisting() {
        val dir=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"shortid-restore-${System.nanoTime()}")
        try {
            dir.mkdirs(); val target=File(dir,"current.json"); val backup=File(dir,"backup.json")
            target.writeText("{\"legacy-a\":\"H001\"}")
            backup.writeText("{\"legacy-b\":\"G001\"}")
            ShortCatalogIds(target).mergeBackup(backup)
            val before=target.readText(); assertTrue(before.contains("G001"))
            backup.writeText("{\"legacy-c\":\"H001\"}")
            assertTrue(runCatching { ShortCatalogIds(target).mergeBackup(backup) }.isFailure)
            assertEquals(before,target.readText())
        } finally { dir.deleteRecursively() }
    }
}
