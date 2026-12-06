package com.pearparinya.automovie

import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

internal object KotlinProductionMatrix {
    fun verify() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
            ?.let { File(it, "kotlin-story-matrix") } ?: File(context.cacheDir, "kotlin-story-matrix")
        output.mkdirs()
        val assets = context.assets
        val bundled = assets.open("master_library/catalog.json").bufferedReader().use {
            JSONObject(it.readText()).getJSONArray("records")
        }
        val actors = (0 until bundled.length()).map { bundled.getJSONObject(it) }.associateBy { it.getString("id") }
        val presenter = JSONObject().put("id", "CHAR_1999999999").put("display_name", "นายเปีย บ้านคลองขุด")
            .put("file", "PIA_PRESENTER.png").put("sha256", assets.open("pia_identity_431.png").use { MasterLibrary.digest(it.readBytes()) })
        val briefs = listOf("การค้นพบพลังครั้งแรก", "ช่วยผู้สูญหาย", "ประลองคู่แข่ง", "สืบความลับ")
        val projects = File(context.cacheDir, "matrix-" + UUID.randomUUID())
        val failures = mutableListOf<String>()
        for (category in listOf(ChannelCatalog.piaStand, ChannelCatalog.universeStand)) {
            val pia = category == ChannelCatalog.piaStand
            val channel = if (pia) "นายเปีย บ้านคลองขุด" else ChannelCatalog.channel
            val catalog = JSONArray().put(if (pia) presenter else actors.getValue("CHAR_103")).put(actors.getValue("CHAR_142"))
            val ids = (0 until catalog.length()).map { catalog.getJSONObject(it).getString("id") }
            val seen = mutableMapOf<String, String>()
            for (index in 0 until 20) {
                val id = UUID.randomUUID().toString()
                val root = File(projects, id)
                val folder = File(root, "gemini_job").apply { check(mkdirs()) }
                val topic = if (index < 10) briefs.first() else briefs[index % briefs.size] + " ที่จุดนัดพบ " + index
                val row = JSONObject().put("project_id", id).put("channel", channel).put("mode", "Kotlin").put("topic", topic)
                var requests = 0
                try {
                    for (i in ids.indices) {
                        val actor = catalog.getJSONObject(i)
                        val filename = actor.getString("file")
                        val source = if (actor === presenter) "pia_identity_431.png" else "master_library/$filename"
                        val target = File(root, "master_candidates/$filename")
                        target.parentFile!!.mkdirs()
                        assets.open(source).use { input -> target.outputStream().use { input.copyTo(it) } }
                        check(MasterLibrary.digest(target.readBytes()) == actor.getString("sha256"))
                    }
                    val spec = ClipPlan.apply(JSONObject(), "short", 60)
                        .put("channel", channel).put("category", category.label).put("category_id", category.id)
                        .put("creative_seed", "matrix-$index").put("premise", topic).put("story_situation", topic)
                        .put("episodes", 1).put("kotlin_story", true).put("auto_cast", true).put("casting_mode", "kotlin")
                        .put("required_cast_ids", JSONArray(ids)).put("master_catalog", catalog).put("presenter_library_id", ids.first())
                        .put("story_cast_policy", 1).put("casting_version", 3).put("audio_version", 1)
                        .put("command_version", 1).put("performance_version", 1).put("story_clock_version", 1)
                        .put("confirmed_kotlin_cast", AutoCast.confirmedKotlinCast(catalog, ids.toSet(), JSONObject(), topic, category.label))
                    fun run() = GeminiStoryEngine(folder, { _, _ -> requests++; error("Kotlin requested a provider") }).run(spec)
                    val story = run()
                    row.put("story", story)
                    val ep = story.getJSONArray("episodes").getJSONObject(0)
                    val scenes = ep.getJSONArray("scenes")
                    val events = (0 until scenes.length()).joinToString("|") { scenes.getJSONObject(it).getString("end_state") }
                    row.put("duplicate_events_with", seen.putIfAbsent(events, id) ?: "")
                    row.put("social", JSONObject().apply {
                        for (field in SocialPostText.Field.values()) put(field.name, SocialPostText.platform(story, 0, field))
                    })
                    check(row.getString("duplicate_events_with").isEmpty()) { "Repeated event sequence" }
                    val lead = scenes.getJSONObject(0).getJSONArray("characters").getJSONObject(0)
                    check(lead.getString("library_id") == ids.first())
                    check(lead.getString("stand_id") == if (pia) "ST-013" else "ST-001")
                    check(lead.getString("costume_id") == if (pia) "CST-001" else "CST-002")
                    check(run().toString() == story.toString()) { "Resume changed story" }
                    row.put("resume_consistent", true)
                } catch (e: Exception) {
                    val message = e.toString()
                    row.put("error", message)
                    failures.add("${category.id} $index $message")
                } finally {
                    row.put("provider_requests", requests)
                    File(output, "${category.id}-$index.json").writeText(row.toString())

                }
            }
        }
        projects.deleteRecursively()
        check(failures.isEmpty()) { failures.joinToString("\n") }
    }
}
