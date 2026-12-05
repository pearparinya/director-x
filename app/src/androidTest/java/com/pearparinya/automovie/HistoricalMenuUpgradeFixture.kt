package com.pearparinya.automovie

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

/** Only installed in the instrumentation APK. Seed runs on a fresh CI emulator. */
internal class HistoricalMenuFixture(val context: Context) {
    val evidence = File(requireNotNull(context.getExternalFilesDir(null)), "historical-menu-evidence")
    private val catalog = File(context.filesDir, "actor_catalog_v2.json")
    private val aliases = File(context.filesDir, "short_catalog_ids.json")
    private val library = MasterLibrary(File(context.filesDir, "master_library")) { context.assets.open(it).use { s -> s.readBytes() } }
    private fun imports() = JSONObject(catalog.readText()).getJSONArray("records")
    private fun imported(name: String) = File(context.filesDir, "actor_master_v2/$name")

    fun seed() {
        check(!catalog.exists() && !evidence.exists()) { "Historical menu fixture requires an unused emulator catalog" }
        check(evidence.mkdirs())
        val rows = JSONArray()
        repeat(20) { index ->
            val id = "HIST_TEST_$index"
            val file = imported("$id.png")
            file.parentFile!!.mkdirs()
            check(file.createNewFile())
            val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(0xff550000.toInt() + index)
                file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally { bitmap.recycle() }
            rows.put(JSONObject().put("id", id).put("file", file.name).put("character_type", "human")
                .put("display_name", "Historical test $index").put("character_gender", "man").put("character_age", 35))
        }
        catalog.writeText(JSONObject().put("records", rows).toString())
        ShortCatalogIds(aliases).assign((library.entries().map { it.id } + (0 until rows.length()).map { rows.getJSONObject(it).getString("id") }).map { it to "มนุษย์" })
    }

    fun snapshot(): JSONArray {
        val ids = JSONObject(aliases.readText())
        val result = JSONArray()
        fun record(id: String, name: String, filename: String, file: File) {
            val bytes = file.readBytes()
            result.put(JSONObject().put("physicalId", id).put("characterId", id).put("shortId", ids.getString(id))
                .put("name", name).put("originalFilename", filename).put("originalSize", bytes.size)
                .put("sha256", MasterLibrary.digest(bytes)))
        }
        library.entries().forEach { e -> record(e.id, e.displayName, e.original, File(context.filesDir, "master_library/" + e.filename)) }
        val rows = imports()
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val filename = row.getString("file")
            record(row.getString("id"), row.getString("display_name"), filename, imported(filename))
        }
        assertEquals(44, result.length())
        return result
    }

    fun materializeBundled() { library.entries().forEach { library.source(it) } }

    fun withVisibleFixture(action: () -> Unit) {
        val prefs = context.getSharedPreferences("studio", 0)
        val key = "pia_hidden_master_keys_v1"
        val prior = prefs.getStringSet(key, null)?.toSet()
        val extra = mutableSetOf("RINLADA_MASTER", "MIND_MASTER", "CHAR_1999999999", "black", "PIA_BLACK_OUTFIT")
        val fantasy = context.assets.open("fantasy_masters/catalog.json").bufferedReader().use { JSONObject(it.readText()).getJSONArray("records") }
        for (i in 0 until fantasy.length()) extra.add(fantasy.getJSONObject(i).getString("id"))
        try { check(prefs.edit().putStringSet(key, extra).commit()); action() }
        finally {
            val edit = prefs.edit()
            if (prior == null) edit.remove(key) else edit.putStringSet(key, prior)
            check(edit.commit())
        }
    }

    fun verifyZip(file: File) {
        val expected = snapshot()
        val byId = (0 until expected.length()).map { expected.getJSONObject(it) }.associateBy { it.getString("physicalId") }
        val seen = mutableSetOf<String>()
        val hashes = mutableSetOf<String>()
        ZipFile(file).use { zip ->
            assertEquals(45, zip.size())
            val rows = zip.getInputStream(zip.getEntry("manifest.json")).bufferedReader().use { JSONArray(it.readText()) }
            assertEquals(44, rows.length())
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                val id = row.getString("physicalId")
                assertTrue(seen.add(id))
                val original = byId.getValue(id)
                original.keys().forEach { key -> assertEquals("$id/$key", original.get(key).toString(), row.get(key).toString()) }
                assertEquals("PRESENT", row.getString("status"))
                val bytes = zip.getInputStream(zip.getEntry(row.getString("archivePath"))).use { it.readBytes() }
                assertEquals(original.getString("sha256"), MasterLibrary.digest(bytes))
                assertTrue(hashes.add(original.getString("sha256")))
                requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size)).recycle()
            }
        }
        assertEquals(byId.keys, seen)
    }
}

class HistoricalMenuUpgradeFixture {
    @Test fun preserveProductionRows() {
        val phase = InstrumentationRegistry.getArguments().getString("historical_menu_phase")
        org.junit.Assume.assumeTrue(phase == "before" || phase == "after")
        val f = HistoricalMenuFixture(InstrumentationRegistry.getInstrumentation().targetContext)
        if (phase == "before") { f.seed(); f.materializeBundled() }
        val manifest = f.snapshot().toString(2)
        File(f.evidence, "$phase.json").writeText(manifest)
        val aliases = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "short_catalog_ids.json")
        aliases.copyTo(File(f.evidence, "$phase-registry.json"))
        if (phase == "after") {
            assertEquals(File(f.evidence, "before.json").readText(), manifest)
            assertArrayEquals(File(f.evidence, "before-registry.json").readBytes(), aliases.readBytes())
        }
    }
}
