package com.pearparinya.automovie

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pearparinya.automovie.stand.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StoryWorkflowRecoveryInstrumentedTest {
    @Test fun kotlinProductionMatrixBothChannels() {
        KotlinProductionMatrix.verify()
    }

    @Test fun posterMenuUsesArchivedTravelLocationBothChannelsAndRatios() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("stand_projects", 0)
        for (channel in StandChannel.values()) {
            val project = StandProject(channel, "poster-menu-" + java.util.UUID.randomUUID())
            val suffix = channel.id + ":" + project.projectId
            val root = java.io.File(context.cacheDir, "poster-menu-" + java.util.UUID.randomUUID()).apply { mkdirs() }
            try {
                val ownership = StandOwnership.restore(project)
                val story = StandStoryProduction.generate(ownership, StandStoryType.ORIGIN)
                val archive = StandUniverseArchive(prefs)
                val home = requireNotNull(story.currentLocation)
                val first = StandPersistentEpisode(1, "Home", story.ownership.snapshot(), story.vitals,
                    beats = story.beats, currentLocation = home)
                assertTrue(archive.append(project, emptyList(), first))
                val destination = StandWorldBuilder.homeLocation("CHAR_135")
                val next = StandStoryProduction.generate(story.ownership, StandStoryType.RIVALRY,
                    priorVitals = story.vitals, previousLocation = destination)
                val second = StandPersistentEpisode(2, "Travel", next.ownership.snapshot(), next.vitals,
                    beats = next.beats, currentLocation = destination, travelReason = "Follow a story lead")
                assertTrue(archive.append(project, listOf(first), second))
                val saved = archive.history(project).last()
                val records = VerifiedStandMasters.records
                val masters = StandMasterStore(root, records)
                val costumes = CostumeMasterStore(root, emptyList())
                // Use an empty-presence scene to exercise the menu without substituting original MASTER files.
                // Persisted episode remains authoritative; missing real assets must fail closed.
                androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                    for (aspect in StandAspect.values()) {
                        scenario.onActivity { activity ->
                            activity.installStandPosterTest(masters to costumes) { error("Unverified assets must not produce a poster") }
                            val method = StudioActivity::class.java.getDeclaredMethod("standScenePromptMenu",
                                StandOwnership::class.java, List::class.java, Int::class.javaPrimitiveType)
                            method.isAccessible = true
                            method.invoke(activity, next.ownership, saved.beats, saved.number)
                        }
                        clickVisible("สร้างโปสเตอร์ " + aspect.ratio)
                        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
                        val deadline = android.os.SystemClock.uptimeMillis() + 15000
                        var rejected = false
                        do {
                            rejected = automation.rootInActiveWindow?.findAccessibilityNodeInfosByText("สร้างโปสเตอร์ไม่สำเร็จ").orEmpty().isNotEmpty()
                            if (!rejected) android.os.SystemClock.sleep(100)
                        } while (!rejected && android.os.SystemClock.uptimeMillis() < deadline)
                        assertTrue("Missing original MASTER must block " + aspect.ratio, rejected)
                        assertEquals(destination, archive.history(project).last().currentLocation)
                    }
                }
            } finally {
                root.deleteRecursively()
                prefs.edit().remove("universe.v1:" + suffix).remove("stand.ownership.v1:" + suffix).commit()
            }
        }
    }

    @Test fun visualAcceptanceCenterNeverConfusesByteAuditWithHumanReview() {
        androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.javaClass.getDeclaredMethod("libraryMenu").apply { isAccessible = true }.invoke(activity)
            }
            clickVisible("ตรวจสอบ MASTER ทั้งโครงการ")
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            val deadline = android.os.SystemClock.uptimeMillis() + 15000
            var verified = false
            while (android.os.SystemClock.uptimeMillis() < deadline) {
                val nodes = automation.rootInActiveWindow?.findAccessibilityNodeInfosByText("Visual Acceptance: ยังไม่ผ่านการตรวจรับภาพจริง").orEmpty()
                if (nodes.any { it.text?.toString()?.contains("Visual Acceptance: ยังไม่ผ่านการตรวจรับภาพจริง") == true }) {
                    verified = true
                    break
                }
                android.os.SystemClock.sleep(200)
            }
            assertTrue("Byte audit must not claim visual approval", verified)
        }
    }

    @Test fun posterMenuCreatesVerifiedPromptAfterArchivedTravelBothChannelsAndRatios() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("stand_projects", 0)
        for (channel in StandChannel.values()) {
            val project = StandProject(channel, "poster-success-" + java.util.UUID.randomUUID())
            val suffix = channel.id + ":" + project.projectId
            val root = java.io.File(context.cacheDir, "poster-success-" + java.util.UUID.randomUUID()).apply { mkdirs() }
            try {
                val story = StandStoryProduction.generate(StandOwnership.restore(project), StandStoryType.ORIGIN)
                val archive = StandUniverseArchive(prefs)
                val destination = StandWorldBuilder.homeLocation("CHAR_135")
                val first = StandPersistentEpisode(1, "Home", story.ownership.snapshot(), story.vitals,
                    beats = story.beats, currentLocation = requireNotNull(story.currentLocation))
                assertTrue(archive.append(project, emptyList(), first))
                val next = StandStoryProduction.generate(story.ownership, StandStoryType.RIVALRY,
                    priorVitals = story.vitals, previousLocation = destination)
                val second = StandPersistentEpisode(2, "Travel", next.ownership.snapshot(), next.vitals,
                    beats = next.beats, currentLocation = destination, travelReason = "Follow a story lead")
                assertTrue(archive.append(project, listOf(first), second))
                val saved = archive.history(project).last()
                val owners = saved.beats.flatMap { it.scene.presences }.map { it.ownerId }.toSet()
                assertTrue(owners.isNotEmpty())
                // Synthetic PNGs are verified against a test-only registry in cache, never production MASTERs.
                fun fixture(index: Int): ByteArray {
                    val bitmap = android.graphics.Bitmap.createBitmap(32, 32, android.graphics.Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(0xff000000.toInt() or (index + 1))
                    return try {
                        java.io.ByteArrayOutputStream().use { out ->
                            assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out))
                            out.toByteArray()
                        }
                    } finally { bitmap.recycle() }
                }
                val standBytes = StandCatalog.all.mapIndexed { index, stand -> stand.id to fixture(index) }.toMap()
                val records = standBytes.map { (id, bytes) -> StandMasterRecord(id, StandMasterIntegrity.digest(bytes.inputStream())) }
                val masters = StandMasterStore(root, records)
                standBytes.forEach { (id, bytes) -> assertTrue(masters.importOriginal(id, bytes.inputStream())) }
                assertTrue(masters.ready())
                val costumeBytes = owners.sorted().mapIndexed { index, owner -> owner to fixture(100 + index) }.toMap()
                val costumeRecords = costumeBytes.map { (owner, bytes) ->
                    CostumeMasterRecord(owner, requireNotNull(StandOwnershipRegistry.find(owner)).costumeId,
                        StandMasterIntegrity.digest(bytes.inputStream()))
                }
                val costumes = CostumeMasterStore(root, costumeRecords)
                costumeRecords.forEach { record ->
                    assertTrue(costumes.importOriginal(record.humanId, record.costumeId, costumeBytes.getValue(record.humanId).inputStream()))
                }
                val sceneRequests = StandSceneMedia.episodeRequests(archive, next.ownership, saved, records, masters, costumes).toList()
                assertEquals(saved.beats.size, sceneRequests.size)
                sceneRequests.forEach { (beat, request) ->
                    assertTrue(request.imagePrompt.contains("SCENE GEOGRAPHIC LOCK (authoritative)"))
                    assertTrue(request.imagePrompt.contains("country=Japan; city=Tokyo; environment=" + destination.environment))
                    assertTrue(request.imagePrompt.contains("structured location takes precedence"))
                    assertTrue(request.imagePrompt.contains(beat.narrative))
                    android.util.Log.i("SceneGeographicE2E", "PASS " + channel.id + "/scene " + beat.scene.number + " Tokyo")
                }
                androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                    for (beat in saved.beats) {
                        val scenes = java.util.concurrent.LinkedBlockingQueue<StandCinematicRequest>()
                        scenario.onActivity { activity ->
                            activity.installStandPosterTest(masters to costumes, records) { error("Unexpected poster") }
                            activity.installStandSceneTest { scenes.add(it) }
                            StudioActivity::class.java.getDeclaredMethod("standSavedEpisodes", StandProject::class.java)
                                .apply { isAccessible = true }.invoke(activity, project)
                        }
                        clickVisible("EP 2 • " + saved.beats.size + " ฉาก")
                        clickVisible("ฉาก " + beat.scene.number + " • " + beat.narrative, scrollScene = true)
                        clickVisible("ChatGPT • ภาพ START STATE")
                        val actual = requireNotNull(scenes.poll(15, java.util.concurrent.TimeUnit.SECONDS))
                        val expected = sceneRequests.single { it.first.scene.number == beat.scene.number }.second
                        assertEquals(expected.imagePrompt, actual.imagePrompt)
                        assertTrue(actual.imagePrompt.contains("country=Japan; city=Tokyo; environment=" + destination.environment))
                        assertTrue(actual.imagePrompt.contains("structured location takes precedence"))
                        assertEquals(beat.scene.presences.map { it.ownerId }.toSet(), actual.costumeReferences.map { it.humanId }.toSet())
                        android.util.Log.i("SceneGeographicMenuE2E", "PASS " + channel.id + "/scene " + beat.scene.number + " Tokyo")
                        val humans = beat.scene.presences.map { it.ownerId }.distinct().mapIndexed { index, id ->
                            id to java.io.File(root, "face-" + index + ".png").apply { writeBytes(fixture(200 + index)) }
                        }
                        val mediaRoot = java.io.File(context.filesDir, "stand_media/" + channel.id + "/" +
                            StandMasterIntegrity.digest(project.projectId.byteInputStream()))
                        val folder = java.io.File(mediaRoot, "EP2/SC" + beat.scene.number)
                        try {
                            folder.mkdirs()
                            val frame = android.graphics.Bitmap.createBitmap(18, 32, android.graphics.Bitmap.Config.ARGB_8888)
                            val frameBytes = java.io.ByteArrayOutputStream().use { out ->
                                try { assertTrue(frame.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)); out.toByteArray() }
                                finally { frame.recycle() }
                            }
                            StandSceneMedia.importMedia(folder, "image", null, frameBytes.inputStream())
                            val stamp = requireNotNull(StandSceneMedia.stamp(folder, actual, humans))
                            assertFalse(StandSceneMedia.approved(folder, stamp))
                            assertTrue(StandSceneMedia.approve(folder, actual, humans, stamp))
                            val flow = java.util.concurrent.LinkedBlockingQueue<String>()
                            scenario.onActivity { activity ->
                                activity.installStandFlowTest(humans) { flow.add(it) }
                                StudioActivity::class.java.getDeclaredMethod("standSavedEpisodes", StandProject::class.java)
                                    .apply { isAccessible = true }.invoke(activity, project)
                            }
                            clickVisible("EP 2 • " + saved.beats.size + " ฉาก")
                            clickVisible("ฉาก " + beat.scene.number + " • " + beat.narrative, scrollScene = true)
                            clickVisible("Google Flow • วิดีโอ 8 วินาที")
                            val prompt = requireNotNull(flow.poll(15, java.util.concurrent.TimeUnit.SECONDS))
                            assertEquals(expected.videoPrompt, prompt)
                            assertTrue(prompt.contains("FLOW GEOGRAPHIC LOCK (authoritative): country=Japan; city=Tokyo; environment=" + destination.environment))
                            assertTrue(prompt.contains("exact approved START STATE location"))
                            assertTrue(prompt.contains("8-second continuous shot"))
                            assertTrue(prompt.contains("No geographic transition"))
                            assertTrue(prompt.contains("structured location takes precedence"))
                            assertTrue(prompt.contains(beat.narrative))
                            assertTrue(StandSceneMedia.approved(folder, stamp))
                            android.util.Log.i("FlowGeographicMenuE2E", "PASS " + channel.id + "/scene " + beat.scene.number + " Tokyo")
                            // Final regression: each bound asset and both prompts participate in approval.
                            assertEquals(actual.references.map { it.binding }, expected.references.map { it.binding })
                            assertEquals(actual.costumeReferences.map { it.sha256 }, expected.costumeReferences.map { it.sha256 })
                            actual.references.forEach { ref ->
                                assertEquals(ref.binding.masterSha256, EpisodeMedia.digest(ref.file))
                            }
                            actual.costumeReferences.forEach { ref ->
                                assertEquals(ref.sha256, EpisodeMedia.digest(ref.file))
                            }
                            fun rejectMutation(file: java.io.File) {
                                val original = file.readBytes()
                                try {
                                    file.appendBytes(byteArrayOf(1))
                                    assertFalse(StandSceneMedia.approved(folder, StandSceneMedia.stamp(folder, actual, humans)))
                                } finally { file.writeBytes(original) }
                                assertTrue(StandSceneMedia.approved(folder, StandSceneMedia.stamp(folder, actual, humans)))
                            }
                            humans.forEach { rejectMutation(it.second) }
                            actual.references.forEach { rejectMutation(it.file) }
                            actual.costumeReferences.forEach { rejectMutation(it.file) }
                            rejectMutation(java.io.File(folder, "frame.png"))
                            assertFalse(StandSceneMedia.approved(folder, StandSceneMedia.stamp(folder, actual.copy(videoPrompt = prompt + " changed"), humans)))
                            assertFalse(StandSceneMedia.approved(folder, StandSceneMedia.stamp(folder, actual.copy(imagePrompt = actual.imagePrompt + " changed"), humans)))
                            assertEquals(destination, archive.history(project).last().currentLocation)
                            android.util.Log.i("FinalProductionRegressionE2E", "PASS " + channel.id + "/scene " + beat.scene.number + " integrity and approval")

                        } finally { mediaRoot.deleteRecursively() }

                    }
                    for (aspect in StandAspect.values()) {
                        val received = java.util.concurrent.LinkedBlockingQueue<StandSceneMedia.CoverRequest>()
                        scenario.onActivity { activity ->
                            activity.installStandPosterTest(masters to costumes, records) { received.add(it) }
                            val method = StudioActivity::class.java.getDeclaredMethod("standSavedEpisodes", StandProject::class.java)
                            method.isAccessible = true
                            method.invoke(activity, project)
                        }
                        clickVisible("EP 2 • " + saved.beats.size + " ฉาก")
                        clickVisible("สร้างโปสเตอร์ " + aspect.ratio)
                        val request = requireNotNull(received.poll(15, java.util.concurrent.TimeUnit.SECONDS)) {
                            "No poster prompt for " + channel.id + "/" + aspect.ratio
                        }
                        assertTrue(request.prompt.contains("aspect " + aspect.ratio))
                        assertTrue(request.prompt.contains("country=Japan; city=Tokyo; environment=" + destination.environment))
                        assertTrue(request.prompt.contains("structured location takes precedence"))
                        assertTrue(request.prompt.contains("not character home cities or MASTER backgrounds"))
                        assertEquals(owners, request.costumeReferences.map { it.humanId }.toSet())
                        assertEquals(destination, archive.history(project).last().currentLocation)
                        android.util.Log.i("PosterGeographicE2E", "PASS " + channel.id + "/" + aspect.ratio + " Tokyo")
                    }
                }
            } finally {
                root.deleteRecursively()
                prefs.edit().remove("universe.v1:" + suffix).remove("stand.ownership.v1:" + suffix).commit()
            }
        }
    }

    @Test fun posterGeographyAfterTravelBothChannelsAndRatios() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = java.io.File(context.cacheDir, "poster-geo-" + java.util.UUID.randomUUID()).apply { mkdirs() }
        try {
            for (channel in StandChannel.values()) {
                val project = StandProject(channel, "poster-travel")
                val destination = StandWorldBuilder.homeLocation("CHAR_135")
                val story = StandStoryProduction.generate(StandOwnership.restore(project), StandStoryType.ORIGIN,
                    previousLocation = destination)
                val owner = story.ownership.snapshot().values.first()
                val costumeId = requireNotNull(StandOwnershipRegistry.find(owner)).costumeId
                val bitmap = android.graphics.Bitmap.createBitmap(32, 32, android.graphics.Bitmap.Config.ARGB_8888)
                val bytes = java.io.ByteArrayOutputStream().use { out ->
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                    out.toByteArray()
                }
                bitmap.recycle()
                val costume = CostumeMasterRecord(owner, costumeId, StandMasterIntegrity.digest(bytes.inputStream()))
                val costumes = CostumeMasterStore(root, listOf(costume))
                assertTrue(costumes.importOriginal(owner, costumeId, bytes.inputStream()))
                val records = VerifiedStandMasters.records
                val masters = StandMasterStore(root, records)
                val beats = listOf(StandStoryBeat(StandStoryScene(1, emptyList()), "Earlier home city must not override destination"))
                for (aspect in StandAspect.values()) {
                    val request = StandSceneMedia.coverRequest(story.ownership, beats, setOf(owner),
                        records, masters, aspect, costumes = costumes, currentLocation = destination)
                    assertTrue(request.prompt.contains("aspect " + aspect.ratio))
                    assertTrue(request.prompt.contains("country=Japan; city=Tokyo; environment=" + destination.environment))
                    assertTrue(request.prompt.contains("structured location takes precedence"))
                    assertTrue(request.prompt.contains("not character home cities or MASTER backgrounds"))
                    val legacy = StandSceneMedia.coverRequest(story.ownership, beats, setOf(owner),
                        records, masters, aspect, costumes = costumes)
                    assertFalse(legacy.prompt.contains("EPISODE GEOGRAPHIC LOCK (authoritative)"))
                }
            }
        } finally { root.deleteRecursively() }
    }

    @Test fun aiMockProviderSavesThroughRealMenuBothChannels() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("stand_projects", 0)
        for (channel in StandChannel.values()) {
            val project = StandProject(channel, "geo-ai-" + java.util.UUID.randomUUID())
            val suffix = channel.id + ":" + project.projectId
            val calls = java.util.concurrent.atomic.AtomicInteger()
            try {
                val mode = StandWritingMode.values().first { it != StandWritingMode.KOTLIN }
                assertTrue(prefs.edit().putString("writing:" + suffix, mode.name).commit())
                androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                    scenario.onActivity { activity ->
                        activity.installStandTestResponse { expected, schema ->
                            calls.incrementAndGet()
                            check(schema.getJSONArray("required").toString().contains("current_location"))
                            val location = requireNotNull(expected.currentLocation)
                            val vitals = org.json.JSONObject()
                            expected.vitals.forEach { (id, v) -> vitals.put(id, org.json.JSONObject().put("health", v.health).put("energy", v.energy)) }
                            val scenes = org.json.JSONArray()
                            expected.beats.forEachIndexed { index, beat ->
                                scenes.put(org.json.JSONObject().put("number", index + 1).put("narrative", beat.narrative))
                            }
                            org.json.JSONObject().put("episode", expected.number).put("text", "Mock narrative in " + location.city)
                                .put("owners", org.json.JSONObject(expected.owners)).put("vitals", vitals)
                                .put("current_location", org.json.JSONObject().put("country", location.country).put("city", location.city).put("environment", location.environment))
                                .put("goals", org.json.JSONArray()).put("plots", org.json.JSONArray())
                                .put("scenes", scenes).put("weapon_events", org.json.JSONArray())
                        }
                        val method = StudioActivity::class.java.getDeclaredMethod("standOwnerMenu", StandProject::class.java)
                        method.isAccessible = true
                        method.invoke(activity, project)
                    }
                    clickVisible("✅ สร้างบท HYBRID")
                    clickVisible("✅ ดำเนินการ")
                    clickVisible("ORIGIN")
                    clickVisible("Austria • Vienna")
                    clickVisible("✅ บันทึก EP")
                    InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                    val saved = StandUniverseArchive(prefs).history(project).single()
                    assertEquals(1, calls.get())
                    assertEquals("Vienna", saved.currentLocation?.city)
                    assertEquals("Austria", saved.currentLocation?.country)
                    assertEquals("Mock narrative in Vienna", saved.narrative)
                    scenario.onActivity { it.installStandTestResponse(null) }
                }
            } finally {
                prefs.edit().remove("writing:" + suffix).remove("universe.v1:" + suffix)
                    .remove("stand.ownership.v1:" + suffix).remove("series.plan:" + suffix).commit()
            }
        }
    }

    @Test fun kotlinMenuSavesSelectedLocationWithIsolatedMasterFixtures() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("stand_projects", 0)
        val catalog = java.io.File(context.filesDir, "actor_catalog_v2.json")
        val original = if (catalog.exists()) catalog.readBytes() else null
        val folder = java.io.File(context.filesDir, "actor_master_v2").apply { mkdirs() }
        val fixtures = mutableListOf<java.io.File>()
        for (channel in StandChannel.values()) {
        val project = StandProject(channel, "geo-save-" + java.util.UUID.randomUUID())
        val suffix = project.channel.id + ":" + project.projectId
        try {
            val rows = if (original == null) org.json.JSONArray() else org.json.JSONObject(String(original, Charsets.UTF_8)).getJSONArray("records")
            val bundled = listOf("master_library/catalog.json", "fantasy_masters/catalog.json").flatMap { path ->
                val array = org.json.JSONObject(context.assets.open(path).bufferedReader().use { it.readText() }).getJSONArray("records")
                (0 until array.length()).map { array.getJSONObject(it).getString("id") }
            }.toSet()
            val existing = bundled + (0 until rows.length()).map { rows.getJSONObject(it).getString("id") }
            val owners = listOf("CHAR_103", "CHAR_138")
            for ((index, owner) in owners.withIndex()) {
                if (owner in existing) continue
                val file = java.io.File(folder, "geo-fixture-" + java.util.UUID.randomUUID() + ".png")
                fixtures.add(file)
                val bitmap = android.graphics.Bitmap.createBitmap(32, 32, android.graphics.Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(if (index == 0) android.graphics.Color.BLUE else android.graphics.Color.RED)
                file.outputStream().use { assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
                bitmap.recycle()
                rows.put(org.json.JSONObject().put("id", owner).put("file", file.name)
                    .put("display_name", owner).put("character_type", "human").put("sha256", MasterLibrary.digest(file.readBytes())))
            }
            catalog.writeText(org.json.JSONObject().put("records", rows).toString())
            val store = StandOwnershipStore(prefs)
            var ownership = store.load(project)
            for (owner in owners) ownership = ownership.assign(requireNotNull(StandOwnershipRegistry.find(owner)?.standId), owner)
            assertTrue(store.save(ownership))
            assertTrue(prefs.edit().putString("writing:" + suffix, StandWritingMode.KOTLIN.name).commit())
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                        activity.installStandTestResponse { expected, schema ->
                            check(schema.getJSONArray("required").toString().contains("current_location"))
                            val location = requireNotNull(expected.currentLocation)
                            val vitals = org.json.JSONObject()
                            expected.vitals.forEach { (id, v) -> vitals.put(id, org.json.JSONObject().put("health", v.health).put("energy", v.energy)) }
                            val scenes = org.json.JSONArray()
                            expected.beats.forEachIndexed { index, beat ->
                                scenes.put(org.json.JSONObject().put("number", index + 1).put("narrative", beat.narrative))
                            }
                            org.json.JSONObject().put("episode", expected.number).put("text", "Mock narrative in " + location.city)
                                .put("owners", org.json.JSONObject(expected.owners)).put("vitals", vitals)
                                .put("current_location", org.json.JSONObject().put("country", location.country).put("city", location.city).put("environment", location.environment))
                                .put("goals", org.json.JSONArray()).put("plots", org.json.JSONArray())
                                .put("scenes", scenes).put("weapon_events", org.json.JSONArray())
                        }
                    val method = StudioActivity::class.java.getDeclaredMethod("standOwnerMenu", StandProject::class.java)
                    method.isAccessible = true
                    method.invoke(activity, project)
                }
                clickVisible("✅ สร้างบท HYBRID")
                    clickVisible("✅ ดำเนินการ")
                clickVisible("ORIGIN")
                clickVisible("Austria • Vienna")
                clickVisible("✅ บันทึก EP")
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                val saved = StandUniverseArchive(prefs).history(project).single()
                assertEquals("Vienna", saved.currentLocation?.city)
                assertEquals("Austria", saved.currentLocation?.country)
                assertTrue(saved.beats.all { it.narrative.startsWith("สถานที่: Vienna, Austria") })
                assertEquals("Mock narrative in Vienna", saved.narrative)
            }
        } finally {
            if (original == null) catalog.delete() else catalog.writeBytes(original)
            fixtures.forEach { it.delete() }
            fixtures.clear()
            prefs.edit().remove("writing:" + suffix).remove("universe.v1:" + suffix)
                .remove("stand.ownership.v1:" + suffix).commit()
        }
    }
        }

    @Test fun kotlinCreationMenuOpensGeographyAndCancelPreservesArchive() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("stand_projects", 0)
        for (channel in StandChannel.values()) {
            val project = StandProject(channel, "geo-menu-" + java.util.UUID.randomUUID())
            val suffix = channel.id + ":" + project.projectId
            val archive = StandUniverseArchive(prefs)
            try {
                assertTrue(prefs.edit().putString("writing:" + suffix, StandWritingMode.KOTLIN.name).commit())
                androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                    scenario.onActivity { activity ->
                        activity.installStandTestResponse { expected, schema ->
                            check(schema.getJSONArray("required").toString().contains("current_location"))
                            val location = requireNotNull(expected.currentLocation)
                            val vitals = org.json.JSONObject()
                            expected.vitals.forEach { (id, v) -> vitals.put(id, org.json.JSONObject().put("health", v.health).put("energy", v.energy)) }
                            val scenes = org.json.JSONArray()
                            expected.beats.forEachIndexed { index, beat ->
                                scenes.put(org.json.JSONObject().put("number", index + 1).put("narrative", beat.narrative))
                            }
                            org.json.JSONObject().put("episode", expected.number).put("text", "Mock narrative in " + location.city)
                                .put("owners", org.json.JSONObject(expected.owners)).put("vitals", vitals)
                                .put("current_location", org.json.JSONObject().put("country", location.country).put("city", location.city).put("environment", location.environment))
                                .put("goals", org.json.JSONArray()).put("plots", org.json.JSONArray())
                                .put("scenes", scenes).put("weapon_events", org.json.JSONArray())
                        }
                        val method = StudioActivity::class.java.getDeclaredMethod("standOwnerMenu", StandProject::class.java)
                        method.isAccessible = true
                        method.invoke(activity, project)
                    }
                    clickVisible("✅ สร้างบท HYBRID")
                    clickVisible("✅ ดำเนินการ")
                    clickVisible("ORIGIN")
                    clickVisible("↩️ ยกเลิก")
                    InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                    assertTrue(archive.history(project).isEmpty())
                }
            } finally {
                prefs.edit().remove("writing:" + suffix).remove("universe.v1:" + suffix)
                    .remove("stand.ownership.v1:" + suffix).commit()
            }
        }
    }

    @Test fun aiGeographicResponseRejectsMissingOrChangedLocation() {
        for (channel in StandChannel.values()) {
            val project = StandProject(channel, "ai-geography-response")
            val destination = StandWorldBuilder.homeLocation("CHAR_135")
            val story = StandStoryProduction.generate(StandOwnership.restore(project), StandStoryType.ORIGIN,
                previousLocation = destination)
            val expected = StandPersistentEpisode(1, "planned", story.ownership.snapshot(), story.vitals,
                beats = story.beats, currentLocation = destination)
            val vitals = org.json.JSONObject()
            expected.vitals.forEach { (id, value) ->
                vitals.put(id, org.json.JSONObject().put("health", value.health).put("energy", value.energy))
            }
            val location = org.json.JSONObject().put("country", destination.country)
                .put("city", destination.city).put("environment", destination.environment)
            val response = org.json.JSONObject().put("episode", expected.number).put("text", "AI narrative")
                .put("owners", org.json.JSONObject(expected.owners)).put("vitals", vitals)
                .put("current_location", location)
            assertTrue(StandAiStoryValidation.validate(story.ownership, expected, response))
            for ((field, wrong) in listOf("country" to "Thailand", "city" to "Satun", "environment" to "office")) {
                val changed = org.json.JSONObject(response.toString())
                changed.getJSONObject("current_location").put(field, wrong)
                assertFalse(field, StandAiStoryValidation.validate(story.ownership, expected, changed))
                changed.getJSONObject("current_location").remove(field)
                assertFalse(field, StandAiStoryValidation.validate(story.ownership, expected, changed))
            }
            val missing = org.json.JSONObject(response.toString()).apply { remove("current_location") }
            assertFalse(StandAiStoryValidation.validate(story.ownership, expected, missing))
            assertTrue(StandAiStoryValidation.validate(story.ownership, expected.copy(currentLocation = null), missing))
        }
    }

    @Test fun sharedGeographyDialogRejectsBlankTravelAndReturnsSelectedDestination() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("stand_projects", 0)
        for (channel in StandChannel.values()) for (mode in StandWritingMode.values()) {
            val project = StandProject(channel, "geo-ui-" + java.util.UUID.randomUUID())
            val suffix = channel.id + ":" + project.projectId
            val store = StandOwnershipStore(prefs)
            val archive = StandUniverseArchive(prefs)
            val story = StandStoryProduction.generate(store.load(project), StandStoryType.ORIGIN)
            val home = requireNotNull(story.currentLocation)
            val destination = StandWorldBuilder.geography.values.first { it.country != home.country }
            val received = java.util.concurrent.atomic.AtomicReference<Pair<StandWorldBuilder.CurrentLocation?, String?>?>()
            try {
                assertTrue(prefs.edit().putString("writing:" + suffix, mode.name).commit())
                assertTrue(archive.append(project, emptyList(), StandPersistentEpisode(1, "initial",
                    story.ownership.snapshot(), story.vitals, beats = story.beats, currentLocation = home)))
                androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                    scenario.onActivity { activity ->
                        val method = StudioActivity::class.java.getDeclaredMethod("chooseStandEpisodeLocation",
                            StandProject::class.java, StandOwnershipStore::class.java, kotlin.jvm.functions.Function2::class.java)
                        method.isAccessible = true
                        val callback: (StandWorldBuilder.CurrentLocation?, String?) -> Unit = { location, reason ->
                            received.set(location to reason)
                        }
                        method.invoke(activity, project, store, callback)
                    }
                    clickVisible(destination.country + " • " + destination.city)
                    clickVisible("✅ ยืนยัน")
                    assertNull(received.get())
                    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
                    val root = requireNotNull(automation.rootInActiveWindow)
                    fun findEdit(node: android.view.accessibility.AccessibilityNodeInfo): android.view.accessibility.AccessibilityNodeInfo? {
                        if (node.className == "android.widget.EditText") return node
                        for (i in 0 until node.childCount) {
                            val child = node.getChild(i) ?: continue
                            findEdit(child)?.let { return it }
                        }
                        return null
                    }
                    val field = requireNotNull(findEdit(root))
                    val args = android.os.Bundle().apply {
                        putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "Follow a story lead")
                    }
                    assertTrue(field.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT, args))
                    clickVisible("✅ ยืนยัน")
                    InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                    assertEquals(destination.city, received.get()?.first?.city)
                    assertEquals(destination.country, received.get()?.first?.country)
                    assertEquals("Follow a story lead", received.get()?.second)
                    assertEquals(home, archive.history(project).single().currentLocation)
                    val selection = requireNotNull(received.get())
                    val prior = archive.history(project)
                    val generated = StandStoryProduction.generate(store.load(project), StandStoryType.RIVALRY,
                        priorVitals = prior.last().vitals, previousLocation = selection.first)
                    val episode = StandPersistentEpisode(2, generated.beats.joinToString("\n") { it.narrative },
                        generated.ownership.snapshot(), generated.vitals, beats = generated.beats,
                        currentLocation = generated.currentLocation, travelReason = selection.second)
                    assertTrue(archive.append(project, prior, episode))
                    assertEquals(prior + episode, StandUniverseArchive(prefs).history(project))
                    assertEquals(destination.city, archive.history(project).last().currentLocation?.city)
                    assertEquals("Follow a story lead", archive.history(project).last().travelReason)
                }
            } finally {
                prefs.edit().remove("writing:" + suffix).remove("universe.v1:" + suffix)
                    .remove("stand.ownership.v1:" + suffix).commit()
            }
        }
    }

    @Test fun geographyArchivePreservesLegacyAndRequiresTravelAcrossBothChannels() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("geography_archive_acceptance_" + java.util.UUID.randomUUID(), 0)
        try {
            for (channel in StandChannel.values()) {
                val project = StandProject(channel, "geography")
                val ownership = StandOwnership.restore(project)
                val key = "universe.v1:" + channel.id + ":" + project.projectId
                val legacy = org.json.JSONArray().put(org.json.JSONObject()
                    .put("number", 1).put("narrative", "legacy story")
                    .put("owners", org.json.JSONObject(ownership.snapshot()))
                    .put("vitals", org.json.JSONObject())).toString()
                assertTrue(prefs.edit().putString(key, legacy).commit())
                val archive = StandUniverseArchive(prefs)
                val old = archive.history(project)
                assertEquals("legacy story", old.single().narrative)
                assertNull(old.single().currentLocation)
                assertEquals(legacy, prefs.getString(key, null))
                val first = StandStoryProduction.generate(ownership, StandStoryType.ORIGIN)
                val home = requireNotNull(first.currentLocation)
                val second = StandPersistentEpisode(2, "new story", first.ownership.snapshot(), first.vitals,
                    beats = first.beats, currentLocation = home)
                assertTrue(archive.append(project, old, second))
                val reopened = StandUniverseArchive(prefs).history(project)
                assertEquals(old + second, reopened)
                val destination = StandWorldBuilder.homeLocation("CHAR_135")
                val next = StandStoryProduction.generate(first.ownership, StandStoryType.RIVALRY,
                    priorVitals = first.vitals, previousLocation = destination)
                val third = StandPersistentEpisode(3, "travel", next.ownership.snapshot(), next.vitals,
                    beats = next.beats, currentLocation = destination)
                val before = prefs.getString(key, null)
                assertTrue(runCatching { archive.append(project, reopened, third.copy(currentLocation = null)) }.exceptionOrNull() is IllegalArgumentException)
                if (home != destination) {
                    assertTrue(runCatching { archive.append(project, reopened, third) }.exceptionOrNull() is IllegalArgumentException)
                    assertTrue(runCatching { archive.append(project, reopened, third.copy(travelReason = " ")) }.exceptionOrNull() is IllegalArgumentException)
                }
                assertEquals(before, prefs.getString(key, null))
                val approved = third.copy(travelReason = "Investigate a lead in Tokyo")
                assertTrue(archive.append(project, reopened, approved))
                val saved = StandUniverseArchive(prefs).history(project)
                assertEquals(reopened + approved, saved)
                val fourth = StandStoryProduction.generate(next.ownership, StandStoryType.RESCUE,
                    priorVitals = next.vitals, previousLocation = saved.last().currentLocation)
                assertEquals(destination, fourth.currentLocation)
                assertTrue(fourth.beats.all { it.narrative.startsWith("สถานที่: Tokyo, Japan") })
                val continued = StandPersistentEpisode(4, "continue", fourth.ownership.snapshot(), fourth.vitals,
                    beats = fourth.beats, currentLocation = fourth.currentLocation)
                assertTrue(archive.append(project, saved, continued))
                assertEquals(saved + continued, StandUniverseArchive(prefs).history(project))
                assertEquals("Satun", StandWorldBuilder.homeLocation(StandCatalog.PIEROS).city)
            }
        } finally { prefs.edit().clear().commit() }
    }

    @Test fun legacyOwnershipSurvivesStudioRecreationWithoutRemapping() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("legacy_ownership_acceptance", 0)
        val project = com.pearparinya.automovie.stand.StandProject(com.pearparinya.automovie.stand.StandChannel.PIA, "legacy-ui")
        val key = "stand.ownership.v1:" + project.channel.id + ":" + project.projectId
        val raw = org.json.JSONObject().put("channel", project.channel.id).put("project", project.projectId)
            .put("assignments", org.json.JSONObject().put("ST-001", "legacy-rival").put("ST-013", "PIEROS")).toString()
        try {
            assertTrue(prefs.edit().putString(key, raw).commit())
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.recreate()
                scenario.onActivity { activity ->
                    val restored = com.pearparinya.automovie.stand.StandOwnershipStore(activity.getSharedPreferences("legacy_ownership_acceptance", 0))
                    val state = restored.load(project)
                    assertTrue(state.legacyReadOnly)
                    assertEquals("legacy-rival", state.ownerOf("ST-001"))
                    assertFalse(restored.save(state))
                    assertEquals(raw, prefs.getString(key, null))
                }
            }
        } finally { prefs.edit().clear().commit() }
    }

    private fun clickVisible(label: String, documentRow: Boolean = false, scrollScene: Boolean = false) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        if (scrollScene) automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        }
        val deadline = android.os.SystemClock.uptimeMillis() + 15_000
        do {
            val nodes = automation.rootInActiveWindow?.findAccessibilityNodeInfosByText(label).orEmpty()
            for (node in nodes.filter { it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label ||
                    (documentRow && it.contentDescription?.startsWith("$label,") == true)) }) {
                var target: android.view.accessibility.AccessibilityNodeInfo? = node
                while (target != null) {
                    if (target.isClickable && target.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)) {
                        if (!documentRow) return
                        val exitDeadline = android.os.SystemClock.uptimeMillis() + 5_000
                        do {
                            if (automation.rootInActiveWindow?.packageName?.toString() == InstrumentationRegistry.getInstrumentation().targetContext.packageName) return
                            android.os.SystemClock.sleep(100)
                        } while (android.os.SystemClock.uptimeMillis() < exitDeadline)
                        error("Document selection did not return to app; foreground=" + automation.rootInActiveWindow?.packageName)
                    }
                    target = target.parent
                }
                if (documentRow) continue // Never tap a thumbnail: it can launch an external preview instead of selecting the document.
                val bounds = android.graphics.Rect().also { node.getBoundsInScreen(it) }
                if (!bounds.isEmpty) {
                    automation.executeShellCommand("input tap " + bounds.centerX() + " " + bounds.centerY()).use {
                        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
                    }
                    if (!documentRow) return
                    android.os.SystemClock.sleep(600)
                    val window = automation.rootInActiveWindow
                    if (window?.packageName?.toString() == InstrumentationRegistry.getInstrumentation().targetContext.packageName) return
                    break
                }
            }
            if (scrollScene) {
                val list = automation.rootInActiveWindow?.findAccessibilityNodeInfosByViewId(
                    InstrumentationRegistry.getInstrumentation().targetContext.packageName + ":id/select_dialog_listview").orEmpty().firstOrNull()
                if (list != null) {
                    val bounds = android.graphics.Rect().also { list.getBoundsInScreen(it) }
                    // A restored dialog may open with its list already scrolled past the requested scene.
                    // Choose the direction from the visible scene numbers, not always forward.
                    val wantedScene = Regex("^ฉาก (\\d+) •").find(label)?.groupValues?.get(1)?.toIntOrNull()
                    val visibleScenes = (0 until list.childCount).mapNotNull { index ->
                        val row = list.getChild(index) ?: return@mapNotNull null
                        Regex("^ฉาก (\\d+) •").find(row.text?.toString().orEmpty())?.groupValues?.get(1)?.toIntOrNull()
                    }
                    val backward = wantedScene != null && visibleScenes.isNotEmpty() && wantedScene < visibleScenes.minOrNull()!!
                    val action = if (backward) android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                        else android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                    if (!list.performAction(action) && !bounds.isEmpty) {
                        val fromY = if (backward) bounds.top + 20 else bounds.bottom - 20
                        val toY = if (backward) bounds.bottom - 20 else bounds.top + 20
                        android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(
                            "input swipe ${bounds.centerX()} $fromY ${bounds.centerX()} $toY 350")).use { it.readBytes() }
                    }
                }
            }
            android.os.SystemClock.sleep(200)
        } while (android.os.SystemClock.uptimeMillis() < deadline)
        fun describe(node: android.view.accessibility.AccessibilityNodeInfo): String =
            listOfNotNull(node.text, node.contentDescription, node.viewIdResourceName).joinToString(" ") +
                (0 until node.childCount).joinToString(" ") { i -> node.getChild(i)?.let { describe(it) }.orEmpty() }
        error("Missing clickable control: $label. Window: " + automation.rootInActiveWindow?.let { describe(it) })
    }

    @Test fun completeCanonicalMasterArchivePreservesEveryFixtureByte() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = java.io.File(context.cacheDir, "master_exports/" + java.util.UUID.randomUUID()).apply { mkdirs() }
        try {
            val entries = com.pearparinya.automovie.stand.StandOwnershipRegistry.all
            val keys = entries.map { "HUMAN" to it.humanId } +
                entries.mapNotNull { it.standId?.let { id -> "STAND" to id } } +
                entries.map { "COSTUME" to it.costumeId }
            assertEquals(mapOf("HUMAN" to 25, "STAND" to 16, "COSTUME" to 25), keys.groupingBy { it.first }.eachCount())
            val sources = keys.mapIndexed { index, key ->
                key to java.io.File(root, "fixture-" + index).apply { writeBytes(("synthetic fixture " + index).toByteArray()) }
            }.toMap()
            val manifest = org.json.JSONArray()
            keys.forEach { key ->
                manifest.put(org.json.JSONObject().put("kind", key.first).put("id", key.second)
                    .put("sha256", EpisodeMedia.digest(sources.getValue(key))).put("status", "PRESENT")
                    .put("visualAcceptance", "PENDING_HUMAN_REVIEW"))
            }
            val archive = java.io.File(root, "complete.zip")
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { it.writeStandMasterArchive(archive, manifest.toString(), sources) }
            }
            java.util.zip.ZipFile(archive).use { zip ->
                assertEquals(67, zip.size())
                keys.forEach { key ->
                    val entry = requireNotNull(zip.getEntry(key.first + "/" + key.second + ".master"))
                    assertArrayEquals(sources.getValue(key).readBytes(), zip.getInputStream(entry).use { it.readBytes() })
                }
                val rows = org.json.JSONArray(zip.getInputStream(zip.getEntry("manifest.json")).bufferedReader().use { it.readText() })
                assertEquals(66, rows.length())
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    assertEquals("PENDING_HUMAN_REVIEW", row.getString("visualAcceptance"))
                    val key = row.getString("kind") to row.getString("id")
                    val original = sources.getValue(key)
                    assertEquals(original.name, row.getString("originalFilename"))
                    assertEquals(original.length(), row.getLong("originalSize"))
                    assertEquals(key.first + "/" + key.second + ".master", row.getString("archivePath"))
                    assertEquals(EpisodeMedia.digest(original), row.getString("sha256"))
                }
            }
            val evidence = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
            if (!evidence.isNullOrBlank()) {
                archive.copyTo(java.io.File(evidence, "synthetic-canonical-master.zip"), overwrite = true)
            }
            android.util.Log.i("VisualAcceptanceE2E", "PASS synthetic archive HUMAN25 STAND16 COSTUME25; review pending")
        } finally { root.deleteRecursively() }
    }

    @Test fun masterArchiveProviderSharesOriginalZipBytes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = java.io.File(context.cacheDir, "master_exports/" + java.util.UUID.randomUUID())
        check(folder.mkdirs())
        val archive = java.io.File(folder, "DIRECTOR-X-MASTER.zip")
        val bytes = byteArrayOf(1, 2, 3, 4)
        val source = java.io.File(folder, "source.master").apply { writeBytes(bytes) }
        val hash = EpisodeMedia.digest(source)
        val manifest = org.json.JSONArray().put(org.json.JSONObject().put("kind", "HUMAN").put("id", "H041").put("sha256", hash).put("status", "PRESENT"))
            .put(org.json.JSONObject().put("kind", "COSTUME").put("id", "CST-001").put("sha256", org.json.JSONObject.NULL).put("status", "MISSING_OR_INVALID")).toString()
        try {
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.writeStandMasterArchive(archive, manifest, mapOf(("HUMAN" to "H041") to source))
                    val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", archive)
                    assertArrayEquals(archive.readBytes(), requireNotNull(context.contentResolver.openInputStream(uri)).use { it.readBytes() })
                    java.util.zip.ZipInputStream(requireNotNull(context.contentResolver.openInputStream(uri))).use { zip ->
                        assertEquals("HUMAN/H041.master", zip.nextEntry.name)
                        assertArrayEquals(bytes, zip.readBytes())
                        assertEquals("manifest.json", zip.nextEntry.name)
                        val rows = org.json.JSONArray(String(zip.readBytes(), Charsets.UTF_8))
                        assertEquals(hash, rows.getJSONObject(0).getString("sha256"))
                        assertEquals("HUMAN/H041.master", rows.getJSONObject(0).getString("archivePath"))
                        assertTrue(rows.getJSONObject(1).isNull("sha256"))
                        assertFalse(rows.getJSONObject(1).has("archivePath"))
                        assertTrue(zip.nextEntry == null)
                    }
                    source.writeBytes(byteArrayOf(9))
                    assertTrue(runCatching { activity.writeStandMasterArchive(archive, manifest, mapOf(("HUMAN" to "H041") to source)) }.isFailure)
                    assertTrue(runCatching { activity.writeStandMasterArchive(archive, manifest, emptyMap()) }.isFailure)
                }
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test fun approvedCostumePickerResultPersistsOriginalBytes() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("stand_projects", 0)
        val id = "CST-001"
        val master = java.io.File(context.filesDir, "costume_masters_v3/$id.master")
        check(!master.exists() && !prefs.contains("approved_costume_records_v3"))
        val directory = java.io.File(context.cacheDir, "character_master_exports").apply { mkdirs() }
        val original = java.io.File.createTempFile("costume-ui-fixture", ".png", directory)
        val image = android.graphics.Bitmap.createBitmap(16, 24, android.graphics.Bitmap.Config.ARGB_8888)
        original.outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
        image.recycle()
        val fixtureName = "costume-ui-${java.util.UUID.randomUUID()}.png"
        val resolver = context.contentResolver
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, fixtureName)
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(android.provider.MediaStore.Downloads.RELATIVE_PATH, "Download/")
            put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = requireNotNull(resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
        try {
            requireNotNull(resolver.openOutputStream(uri)).use { out -> original.inputStream().use { it.copyTo(out) } }
            values.clear()
            values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
            check(resolver.update(uri, values, null, null) == 1)
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { a -> a.javaClass.getDeclaredMethod("libraryMenu").apply { isAccessible = true }.invoke(a) }
                clickVisible("โครงการและเจ้าของสแตนด์")
                clickVisible(com.pearparinya.automovie.stand.StandChannel.PIA.title)
                clickVisible("ลงทะเบียน COSTUME MASTER")
                clickVisible("PIAROS • CST-001 • รอภาพ")
                clickVisible("Show roots")
                clickVisible("Downloads")
                val pickerDeadline = android.os.SystemClock.uptimeMillis() + 10000
                while (instrumentation.uiAutomation.rootInActiveWindow?.findAccessibilityNodeInfosByText(fixtureName).orEmpty().isEmpty() && android.os.SystemClock.uptimeMillis() < pickerDeadline) {
                    val window = instrumentation.uiAutomation.rootInActiveWindow
                    if (window?.findAccessibilityNodeInfosByText("Downloads").orEmpty().any { it.isVisibleToUser && it.text?.toString() == "Downloads" }) clickVisible("Downloads")
                    android.os.SystemClock.sleep(300)
                }
                val picker = instrumentation.uiAutomation.rootInActiveWindow
                if (picker?.findAccessibilityNodeInfosByText("List view").orEmpty().any { it.isVisibleToUser }) clickVisible("List view")
                clickVisible(fixtureName, documentRow = true)
                val approvalDeadline = android.os.SystemClock.uptimeMillis() + 15_000
                var approved = false
                do {
                    val automation = instrumentation.uiAutomation
                    automation.serviceInfo = automation.serviceInfo.apply { flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS }
                    val window = automation.rootInActiveWindow
                    val title = window?.findAccessibilityNodeInfosByText("PIAROS • CST-001").orEmpty()
                    val buttons = window?.findAccessibilityNodeInfosByViewId("android:id/button1").orEmpty()
                    if (title.any { it.text?.toString() == "PIAROS • CST-001" }) {
                        approved = buttons.any { button ->
                            if (!button.isEnabled || !button.text.toString().contains("อนุมัติภาพชุด")) false
                            else if (button.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)) true
                            else {
                                val bounds = android.graphics.Rect().also { button.getBoundsInScreen(it) }
                                if (bounds.isEmpty) false else {
                                    automation.executeShellCommand("input tap ${bounds.centerX()} ${bounds.centerY()}").use {
                                        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
                                    }
                                    true
                                }
                            }
                        }
                    }
                    if (!approved) android.os.SystemClock.sleep(100)
                } while (!approved && android.os.SystemClock.uptimeMillis() < approvalDeadline)
                assertTrue("Costume approval dialog positive button must be actionable; foreground=" + instrumentation.uiAutomation.rootInActiveWindow?.packageName, approved)
                instrumentation.waitForIdleSync()
                assertArrayEquals(original.readBytes(), master.readBytes())
                val record = org.json.JSONArray(prefs.getString("approved_costume_records_v3", "[]")).getJSONObject(0)
                assertEquals("PIEROS", record.getString("humanId"))
                assertEquals(id, record.getString("costumeId"))
                assertEquals(EpisodeMedia.digest(original), record.getString("sha256"))
            }
        } finally {
            resolver.delete(uri, null, null)
            original.delete()
            master.delete()
            prefs.edit().remove("approved_costume_records_v3").remove("pending_costume_owner").commit()
        }
    }

    @Test fun historicalOwnerMenuShowsReadOnlyAndOriginalOwner() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val prefs = instrumentation.targetContext.getSharedPreferences("stand_projects", 0)
        val project = com.pearparinya.automovie.stand.StandProject(com.pearparinya.automovie.stand.StandChannel.PIA, java.util.UUID.randomUUID().toString())
        val key = "stand.ownership.v1:" + project.channel.id + ":" + project.projectId
        val raw = org.json.JSONObject().put("channel", project.channel.id).put("project", project.projectId)
            .put("assignments", org.json.JSONObject().put("ST-001", "legacy-rival").put("ST-013", "PIEROS")).toString()
        val studio = instrumentation.targetContext.getSharedPreferences("studio", 0)
        val previousProject = studio.getString("project", null)
        val modeKey = "writing:" + project.channel.id + ":" + project.projectId
        check(studio.edit().putString("project", project.projectId).commit())
        try {
            assertTrue(prefs.edit().putString(key, raw).commit())
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.javaClass.getDeclaredMethod("libraryMenu").apply { isAccessible = true }.invoke(activity)
                }
                clickVisible("โครงการและเจ้าของสแตนด์")
                clickVisible(project.channel.title)
                instrumentation.waitForIdleSync()
                fun labels(node: android.view.accessibility.AccessibilityNodeInfo): List<String> =
                    listOf(node.text?.toString().orEmpty()) + (0 until node.childCount).flatMap { index ->
                        node.getChild(index)?.let { labels(it) }.orEmpty()
                    }
                val deadline = android.os.SystemClock.uptimeMillis() + 10_000
                var visible: String
                do {
                    visible = instrumentation.uiAutomation.rootInActiveWindow
                        ?.let { labels(it).joinToString("\n") }.orEmpty()
                    if ("legacy-rival" in visible) break
                    android.os.SystemClock.sleep(100)
                } while (android.os.SystemClock.uptimeMillis() < deadline)
                assertTrue(visible, visible.contains("อ่านอย่างเดียว"))
                assertTrue(visible, visible.contains("legacy-rival"))
                assertTrue(visible, visible.contains("EP ที่บันทึกไว้"))
                assertFalse(visible, visible.contains("สร้างบท Kotlin"))
                assertEquals(raw, prefs.getString(key, null))
            }
        } finally {
            prefs.edit().remove(key).remove(modeKey).commit()
            studio.edit().putString("project", previousProject).commit()
        }
    }

    @Test fun persistedReadinessRejectsChangedInputsAndDuplicateSubmission() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("workflow_acceptance_test", 0)
        try {
            assertTrue(prefs.edit().putBoolean("confirmed", true).putString("facts", "verified").putString("actor", "MASTER").putString("role", "lead").putBoolean("equipment", true).commit())
            val restored = context.getSharedPreferences("workflow_acceptance_test", 0)
            val state = StoryWorkflowState()
            fun skip(facts: String, actor: String, role: String, equipment: Boolean) =
                state.canSkipRestored(restored.getBoolean("confirmed", false),
                    restored.getString("facts", "") == facts,
                    restored.getString("actor", "") == actor,
                    restored.getString("role", "") == role && role.isNotBlank(),
                    restored.getBoolean("equipment", false) && equipment)
            assertTrue(skip("verified", "MASTER", "lead", true))
            assertFalse(skip("changed", "MASTER", "lead", true))
            assertFalse(skip("verified", "missing", "lead", true))
            assertFalse(skip("verified", "MASTER", "", true))
            assertFalse(skip("verified", "MASTER", "lead", false))
            assertTrue(state.begin(true, true, false))
            assertFalse(skip("verified", "MASTER", "lead", true))
            assertFalse(state.begin(true, true, false))
        } finally {
            prefs.edit().clear().commit()
        }
    }
    @Test fun activityRecreationPreservesDraftStorage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("workflow_acceptance_test", 0)
        try {
            assertTrue(prefs.edit().putString("draft", "verified").commit())
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.recreate()
                scenario.onActivity { activity ->
                    assertEquals("verified", activity.getSharedPreferences("workflow_acceptance_test", 0).getString("draft", null))
                    assertTrue(activity.resources.configuration.screenWidthDp > 0)
                }
            }
        } finally {
            prefs.edit().clear().commit()
        }
    }
    private fun awaitDisplayConfiguration(scenario: androidx.test.core.app.ActivityScenario<StudioActivity>, width: Int, scale: Float) {
        val deadline = android.os.SystemClock.uptimeMillis() + 10000
        var observed = ""
        do {
            var ready = false
            scenario.onActivity { activity ->
                val config = activity.resources.configuration
                observed = "width=${config.screenWidthDp} font=${config.fontScale}"
                ready = config.screenWidthDp in width-2..width && kotlin.math.abs(config.fontScale - scale) <= 0.01f
            }
            if (ready) return
            android.os.SystemClock.sleep(100)
        } while (android.os.SystemClock.uptimeMillis() < deadline)
        fail("Display configuration did not settle: expected width=$width font=$scale; actual $observed")
    }
    private fun forEachDisplayConfiguration(checkScreen: (Int, Float) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        fun shell(command: String): String =
            instrumentation.uiAutomation.executeShellCommand(command).use { descriptor ->
                android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText().trim() }
            }
        val originalSize = shell("wm size")
        val originalDensity = shell("wm density")
        val originalFont = shell("settings get system font_scale")
        try {
            for (width in listOf(411, 320)) for (scale in listOf(1f, 1.3f)) {
                shell("wm size ${width * 2}x1400")
                shell("wm density 320")
                shell("settings put system font_scale $scale")
                instrumentation.waitForIdleSync()
                checkScreen(width, scale)
            }
        } finally {
            val size = Regex("Override size: (\\d+x\\d+)").find(originalSize)?.groupValues?.get(1)
            val density = Regex("Override density: (\\d+)").find(originalDensity)?.groupValues?.get(1)
            shell("wm size " + (size ?: "reset"))
            shell("wm density " + (density ?: "reset"))
            if (originalFont == "null") shell("settings delete system font_scale")
            else shell("settings put system font_scale " + originalFont)
        }
    }
    @Test fun compactStudioWindowUsesRealDisplayAndFontScale() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val prefs = instrumentation.targetContext.getSharedPreferences("studio", 0)
        val draftKey = "story_workflow_draft_true"
        val priorDraft = prefs.getString(draftKey, null)
        try {
            forEachDisplayConfiguration { width, scale ->
                for (id in listOf("pia_benefits", "cinema_stand")) {
                    prefs.edit().remove(draftKey).commit()
                    androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                    awaitDisplayConfiguration(scenario, width, scale)
                        lateinit var dialog: androidx.appcompat.app.AlertDialog
                        scenario.onActivity { activity ->
                            val config = activity.resources.configuration
                            assertTrue("width=$width actual=${config.screenWidthDp}", config.screenWidthDp in width-2..width)
                            assertEquals(scale, config.fontScale, 0.01f)
                            val open = activity.javaClass.getDeclaredMethod("flowPlanning", Boolean::class.javaPrimitiveType, Integer::class.java, kotlin.jvm.functions.Function1::class.java)
                            open.isAccessible = true
                            val capture: (androidx.appcompat.app.AlertDialog) -> Unit = { dialog = it }
                            val category = ChannelCatalog.allCategories.indexOfFirst { it.id == id }
                            assertTrue(category >= 0)
                            open.invoke(activity, true, category, capture)
                        }
                        instrumentation.waitForIdleSync()
                        scenario.onActivity { activity ->
                            val root = dialog.window!!.decorView
                            val label = "$id ${width}dp font=$scale"
                            fun measure(view: android.widget.TextView) {
                                val layout = requireNotNull(view.layout) { "$label missing text layout: ${view.text}" }
                                val available = view.width - view.compoundPaddingLeft - view.compoundPaddingRight
                                assertTrue("$label empty layout", layout.lineCount > 0 && available > 0)
                                assertTrue("$label clipped height: ${view.text}", layout.height <= view.height - view.compoundPaddingTop - view.compoundPaddingBottom)
                                for (line in 0 until layout.lineCount) {
                                    assertEquals("$label ellipsis: ${view.text}", 0, layout.getEllipsisCount(line))
                                    assertTrue("$label clipped width: ${view.text}", layout.getLineWidth(line) <= available + 1f)
                                }
                                android.util.Log.i("SW617", "$label text=${view.text} bounds=${view.width}x${view.height} lines=${layout.lineCount}")
                            }
                            val rows = (1..3).map { root.findViewWithTag<android.widget.LinearLayout>("story_workflow_step_$it") }
                            for (row in rows) for (index in 0 until row.childCount) measure(row.getChildAt(index) as android.widget.TextView)
                            val buttons = listOf(dialog.getButton(-1), dialog.getButton(-2))
                            val bounds = buttons.map { button ->
                                measure(button)
                                val rect = android.graphics.Rect()
                                assertTrue("$label button hidden", button.getGlobalVisibleRect(rect))
                                assertEquals("$label clipped button width", button.width, rect.width())
                                val ancestors = generateSequence<android.view.View>(button) { it.parent as? android.view.View }.joinToString { view ->
                                    val visible = android.graphics.Rect()
                                    view.getGlobalVisibleRect(visible)
                                    "${view.javaClass.simpleName} ${view.width}x${view.height} visible=$visible"
                                }
                                assertEquals("$label clipped button height: $ancestors", button.height, rect.height())
                                assertTrue("$label touch height", rect.height() >= 48 * activity.resources.displayMetrics.density)
                                rect
                            }
                            assertFalse("$label overlapping actions", android.graphics.Rect.intersects(bounds[0], bounds[1]))
                            assertTrue(rows[0].isEnabled)
                            assertEquals(id != "pia_benefits", rows[1].isEnabled)
                            assertFalse(rows[2].isEnabled)
                            assertEquals(rows[1].isEnabled, buttons.first().isEnabled)
                            dialog.dismiss()
                        }
                    }
                }
            }
        } finally {
            prefs.edit().putString(draftKey, priorDraft).commit()
        }
    }
    @Test fun channelVisualAcceptanceMenuAtSupportedDisplaySizes() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.uiAutomation
        forEachDisplayConfiguration { width, scale ->
            for ((channel, title) in listOf("PIA_STAND" to "นายเปีย บ้านคลองขุด", "UNIVERSE_STAND" to "ร้อยฉาก")) {
                androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                    awaitDisplayConfiguration(scenario, width, scale)
                    scenario.onActivity { activity ->
                        val config = activity.resources.configuration
                        assertTrue(config.screenWidthDp in width-2..width)
                        assertEquals(scale, config.fontScale, 0.01f)
                        activity.javaClass.getDeclaredField("plan").apply { isAccessible = true }
                            .set(activity, org.json.JSONObject().put("channel", title))
                        activity.javaClass.getDeclaredMethod("actorCatalogMenu").apply { isAccessible = true }.invoke(activity)
                    }
                    instrumentation.waitForIdleSync()
                    scenario.onActivity {
                        val observedTitles = android.view.inspector.WindowInspector.getGlobalWindowViews()
                            .mapNotNull { view -> view.findViewById<android.widget.TextView>(androidx.appcompat.R.id.alertTitle)?.text?.toString() }
                        assertTrue("Expected channel $title; open dialogs: $observedTitles", "คลังตัวละคร • $title" in observedTitles)
                    }
                    clickVisible("📚 ดู MASTER คลังเดิม")
                    clickVisible("ตรวจสอบ MASTER ทั้งโครงการ")
                    val timeout = android.os.SystemClock.uptimeMillis() + 15000
                    var auditVisible = false
                    while (!auditVisible && android.os.SystemClock.uptimeMillis() < timeout) {
                        auditVisible = automation.rootInActiveWindow?.findAccessibilityNodeInfosByText("MASTER Asset Verification").orEmpty().isNotEmpty()
                        if (!auditVisible) android.os.SystemClock.sleep(100)
                    }
                    assertTrue("Missing audit for $channel", auditVisible)
                    scenario.onActivity {
                        val panel = android.view.inspector.WindowInspector.getGlobalWindowViews()
                            .mapNotNull { it.findViewById<android.view.ViewGroup>(androidx.appcompat.R.id.custom) }
                            .single { it.findViewById<android.widget.TextView>(android.R.id.message)?.text?.contains("Visual Acceptance:") == true }
                        val message = panel.findViewById<android.widget.TextView>(android.R.id.message)
                        assertTrue(message.text.contains("ยังไม่ผ่านการตรวจรับภาพจริง"))
                        assertTrue(message.text.contains("ขาดหรืออ่านไม่ได้"))
                        assertTrue(message.text.contains("ไฟล์ซ้ำ"))
                        val actions = listOf(android.R.id.button1, android.R.id.button2, android.R.id.button3)
                            .map { id -> requireNotNull(panel.findViewById<android.widget.Button>(id)) }
                        for (view in actions + message) {
                            val layout = requireNotNull(view.layout)
                            assertTrue(layout.lineCount > 0)
                            for (line in 0 until layout.lineCount) {
                                assertEquals(0, layout.getEllipsisCount(line))
                                assertTrue(layout.getLineWidth(line) <= view.width - view.compoundPaddingLeft - view.compoundPaddingRight + 1f)
                            }
                            assertTrue(layout.height <= view.height - view.compoundPaddingTop - view.compoundPaddingBottom)
                        }
                        val bounds = actions.map { button ->
                            android.graphics.Rect().also { rect ->
                                assertTrue(button.getGlobalVisibleRect(rect))
                                assertEquals(button.width, rect.width())
                                assertEquals(button.height, rect.height())
                            }
                        }
                        bounds.forEachIndexed { index, rect ->
                            assertTrue(bounds.drop(index + 1).none { android.graphics.Rect.intersects(rect, it) })
                        }
                    }
                    clickVisible("◀ ย้อนกลับ")
                    clickVisible("ตรวจสอบ MASTER ทั้งโครงการ")
                    val exported = java.util.concurrent.LinkedBlockingQueue<android.content.Intent>()
                    scenario.onActivity { it.installStandExportTest { intent -> exported.add(intent) } }
                    // The audit is built asynchronously. Wait for the real export button
                    // before dispatching exactly one UI-thread click.
                    val exportDeadline = android.os.SystemClock.uptimeMillis() + 15000
                    var exportClicked = false
                    while (!exportClicked && android.os.SystemClock.uptimeMillis() < exportDeadline) {
                        scenario.onActivity {
                            val buttons = android.view.inspector.WindowInspector.getGlobalWindowViews()
                                .mapNotNull { it.findViewById<android.widget.Button>(android.R.id.button1) }
                                .filter { it.isShown && it.isEnabled && it.text.toString() == "✅ Export ZIP" }
                            assertTrue("Ambiguous export buttons", buttons.size <= 1)
                            if (buttons.size == 1) {
                                assertTrue("Export button did not handle click", buttons.single().performClick())
                                exportClicked = true
                            }
                        }
                        if (!exportClicked) android.os.SystemClock.sleep(100)
                    }
                    assertTrue("Export dialog did not become ready for $channel width=$width font=$scale", exportClicked)
                    // Android 14 and 15 use different resolver packages; inspect the actual resumed
                    // activity as well as accessibility, which can lag behind the chooser animation.
                    fun resumedActivity(): String = android.os.ParcelFileDescriptor.AutoCloseInputStream(
                        automation.executeShellCommand("dumpsys activity activities")
                    ).bufferedReader().use { reader ->
                        reader.readLines().filter { it.contains("mResumedActivity") || it.contains("topResumedActivity") }.joinToString("\n")
                    }
                    fun chooserVisible(): Boolean {
                        val root = automation.rootInActiveWindow
                        return root?.packageName?.toString() == "com.android.intentresolver" ||
                            root?.className?.toString()?.contains("ChooserActivity") == true ||
                            resumedActivity().contains("ChooserActivity")
                    }
                    val chooserIntent = requireNotNull(exported.poll(15, java.util.concurrent.TimeUnit.SECONDS))
                    assertEquals(android.content.Intent.ACTION_CHOOSER, chooserIntent.action)
                    if (android.os.Build.VERSION.SDK_INT >= 29) assertFalse(chooserIntent.getBooleanExtra(android.content.Intent.EXTRA_AUTO_LAUNCH_SINGLE_CHOICE, true))
                    @Suppress("DEPRECATION")
                    val send = requireNotNull(chooserIntent.getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT))
                    assertEquals(android.content.Intent.ACTION_SEND, send.action)
                    assertEquals("application/zip", send.type)
                    assertTrue(send.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
                    @Suppress("DEPRECATION")
                    val uri = requireNotNull(send.getParcelableExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM))
                    assertEquals(uri, send.clipData?.getItemAt(0)?.uri)
                    assertEquals(instrumentation.targetContext.packageName + ".fileprovider", uri.authority)
                    java.util.zip.ZipInputStream(requireNotNull(instrumentation.targetContext.contentResolver.openInputStream(uri))).use { zip ->
                        var manifestFound = false
                        while (true) {
                            val entry = zip.nextEntry ?: break
                            if (entry.name == "manifest.json") {
                                val rows = org.json.JSONArray(String(zip.readBytes(), Charsets.UTF_8))
                                assertEquals(66, rows.length())
                                manifestFound = true
                            }
                        }
                        assertTrue("Missing export manifest", manifestFound)
                    }
                    val deadline = android.os.SystemClock.uptimeMillis() + 30000
                    fun bluetoothFallback(): Boolean = resumedActivity().contains("com.android.settings/.bluetooth.DevicePickerActivity")
                    var opened = chooserVisible()
                    while (!opened && android.os.SystemClock.uptimeMillis() < deadline) {
                        android.os.SystemClock.sleep(250)
                        opened = chooserVisible()
                    }
                    assertTrue("Expected actual Android Sharesheet; resumed=" + resumedActivity() +
                        "; window=" + automation.rootInActiveWindow?.packageName +
                        "; class=" + automation.rootInActiveWindow?.className, opened)
                    assertFalse("Bluetooth picker is not a visible Sharesheet", bluetoothFallback())
                    val outcome = "CHOOSER_VISIBLE"
                    // Back may return from Bluetooth to the chooser, not to Studio.
                    // Drain only the known share surfaces and verify foreground before the next case.
                    val returnDeadline = android.os.SystemClock.uptimeMillis() + 20000
                    val appPackage = instrumentation.targetContext.packageName
                    fun studioForeground(): Boolean =
                        automation.rootInActiveWindow?.packageName?.toString() == appPackage &&
                            resumedActivity().contains(appPackage + "/")
                    var backCount = 0
                    while (!studioForeground() && android.os.SystemClock.uptimeMillis() < returnDeadline) {
                        if ((chooserVisible() || bluetoothFallback()) && backCount < 4) {
                            assertTrue("Could not dismiss share surface", automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
                            backCount++
                            android.os.SystemClock.sleep(1000)
                        } else android.os.SystemClock.sleep(200)
                    }
                    assertTrue("Share flow did not return to Studio; resumed=" + resumedActivity(), studioForeground())
                    instrumentation.waitForIdleSync()
                    android.util.Log.i("VisualAcceptanceE2E", "$channel width=$width font=$scale verified ZIP share intent; outcome=$outcome; returnedToStudio=true")
                }
            }
        }
    }

    @Test fun historicalHumanExportThroughRealMenuBothChannels() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        org.junit.Assume.assumeTrue(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0)
        val automation = instrumentation.uiAutomation
        fun resumed(): String = android.os.ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand("dumpsys activity activities")
        ).bufferedReader().use { it.readLines().filter { line -> line.contains("mResumedActivity") || line.contains("topResumedActivity") }.joinToString("\n") }
        fun studioForeground() = automation.rootInActiveWindow?.packageName?.toString() == context.packageName &&
            resumed().contains(context.packageName + "/")
        for ((channel, title) in listOf("PIA_STAND" to "นายเปีย บ้านคลองขุด", "UNIVERSE_STAND" to "ร้อยฉาก")) {
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                val exported = java.util.concurrent.LinkedBlockingQueue<android.content.Intent>()
                scenario.onActivity { activity ->
                    activity.installStandExportTest { exported.add(it) }
                    activity.javaClass.getDeclaredField("plan").apply { isAccessible = true }
                        .set(activity, org.json.JSONObject().put("channel", title))
                    activity.javaClass.getDeclaredMethod("unifiedMasterMenu").apply { isAccessible = true }.invoke(activity)
                }
                val menuDeadline = android.os.SystemClock.uptimeMillis() + 15000
                while (!studioForeground() && android.os.SystemClock.uptimeMillis() < menuDeadline) android.os.SystemClock.sleep(200)
                assertTrue("Studio must be foreground before selecting $channel", studioForeground())
                clickVisible("มนุษย์")
                val humanDeadline = android.os.SystemClock.uptimeMillis() + 15000
                while (automation.rootInActiveWindow?.findAccessibilityNodeInfosByText("คลัง MASTER • มนุษย์").orEmpty().isEmpty()
                    && android.os.SystemClock.uptimeMillis() < humanDeadline) android.os.SystemClock.sleep(200)
                assertTrue("Human library must be visible for $channel", automation.rootInActiveWindow?.findAccessibilityNodeInfosByText("คลัง MASTER • มนุษย์").orEmpty().isNotEmpty())
                clickVisible("Export Historical HUMAN ZIP")
                val chooser = requireNotNull(exported.poll(30, java.util.concurrent.TimeUnit.SECONDS))
                assertEquals(android.content.Intent.ACTION_CHOOSER, chooser.action)
                @Suppress("DEPRECATION")
                val send = requireNotNull(chooser.getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT))
                assertEquals("application/zip", send.type)
                assertTrue(send.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
                @Suppress("DEPRECATION")
                val uri = requireNotNull(send.getParcelableExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM))
                val hashes = linkedMapOf<String, String>()
                var manifest: org.json.JSONArray? = null
                java.util.zip.ZipInputStream(requireNotNull(context.contentResolver.openInputStream(uri))).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val bytes = zip.readBytes()
                        if (entry.name == "manifest.json") manifest = org.json.JSONArray(String(bytes, Charsets.UTF_8))
                        else assertNull(hashes.put(entry.name, MasterLibrary.digest(bytes)))
                    }
                }
                val rows = requireNotNull(manifest)
                assertTrue(rows.length() > 0)
                val aliases = mutableSetOf<String>()
                val physical = mutableSetOf<String>()
                var verified = 0
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    assertEquals(rows.length(), row.getInt("observedCount"))
                    assertEquals(44, row.getInt("baselineCount"))
                    assertTrue(physical.add(row.getString("physicalId")))
                    assertTrue(aliases.add(row.getString("shortId")))
                    if (!row.isNull("sha256")) {
                        assertEquals(row.getString("sha256"), hashes.remove(row.getString("archivePath")))
                        verified++
                    } else assertEquals("MISSING_OR_INVALID", row.getString("status"))
                }
                assertTrue(hashes.isEmpty())
                assertTrue(verified > 0)
                val deadline = android.os.SystemClock.uptimeMillis() + 30000
                var visible = false
                while (!visible && android.os.SystemClock.uptimeMillis() < deadline) {
                    val root = automation.rootInActiveWindow
                    visible = root?.packageName?.toString() == "com.android.intentresolver" || root?.className?.toString()?.contains("ChooserActivity") == true
                    if (!visible) android.os.SystemClock.sleep(250)
                }
                assertTrue("Historical ZIP Sharesheet not visible", visible)
                assertTrue(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
                val returnDeadline = android.os.SystemClock.uptimeMillis() + 20000
                while (!studioForeground() && android.os.SystemClock.uptimeMillis() < returnDeadline) android.os.SystemClock.sleep(200)
                assertTrue("Historical export did not return to Studio for $channel: " + resumed(), studioForeground())
                instrumentation.waitForIdleSync()
                android.util.Log.i("HistoricalExportE2E", "$channel actual menu rows=${rows.length()} verified=$verified CHOOSER_VISIBLE returnedToStudio=true; device baseline not claimed")
            }
        }
    }

    @Test fun signedReleaseMasterSharesheetWithoutDebugFixture() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        // This test is invoked explicitly by the signed candidate upgrade script.
        org.junit.Assume.assumeTrue(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0)
        val automation = instrumentation.uiAutomation
        assertTrue(context.packageManager.queryIntentActivities(android.content.Intent(android.content.Intent.ACTION_SEND).setType("application/zip"), 0)
            .none { it.activityInfo.name.endsWith("ZipShareFixtureActivity") })
        fun resumed(): String = android.os.ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand("dumpsys activity activities")
        ).bufferedReader().use { it.readLines().filter { line -> line.contains("mResumedActivity") || line.contains("topResumedActivity") }.joinToString("\n") }
        val historical = InstrumentationRegistry.getArguments().getString("historical_menu_phase") == "export"
        val fixture = HistoricalMenuFixture(context)
        fun captureEvidence(channel: String, width: Int, scale: Float, stage: String) {
            // Accessibility can report the destination before its window animation has rendered.
            instrumentation.waitForIdleSync()
            android.os.SystemClock.sleep(1500)
            automation.waitForIdle(500, 10000)
            val active = requireNotNull(automation.rootInActiveWindow)
            if (stage == "menu") {
                assertEquals(context.packageName, active.packageName?.toString())
                assertTrue("Historical menu must remain visible",
                    active.findAccessibilityNodeInfosByText("Export Historical HUMAN ZIP").isNotEmpty() &&
                    active.findAccessibilityNodeInfosByText("พบ 44 รายการ").isNotEmpty())
            } else {
                assertTrue("Chooser must remain visible after rendering", resumed().contains("ChooserActivity"))
                assertTrue("Resolver window must remain active",
                    active.packageName?.toString() == "com.android.intentresolver" ||
                    active.className?.toString()?.contains("ChooserActivity") == true)
            }
            val bitmap = requireNotNull(automation.takeScreenshot()) { "Cannot capture $stage screenshot" }
            try {
                assertTrue("Invalid screenshot dimensions", bitmap.width > 0 && bitmap.height > 0)
                val file = java.io.File(fixture.evidence, "$channel-${width}dp-$scale-$stage.png")
                file.outputStream().use { output ->
                    assertTrue("PNG compression failed", bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output))
                }
                assertTrue("Screenshot is empty", file.length() > 0)
            } finally { bitmap.recycle() }
        }
        fun exercise() = forEachDisplayConfiguration { width, scale ->
            for ((channel, title) in listOf("PIA_STAND" to "นายเปีย บ้านคลองขุด", "UNIVERSE_STAND" to "ร้อยฉาก")) {
                val exportRoot = java.io.File(context.cacheDir, "master_exports")
                val prior = if (historical) exportRoot.listFiles().orEmpty().toSet() else emptySet()
                val before = if (historical) fixture.snapshot().toString() else ""
                androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                    scenario.onActivity { activity ->
                        activity.javaClass.getDeclaredField("plan").apply { isAccessible = true }.set(activity, org.json.JSONObject().put("channel", title))
                        activity.javaClass.getDeclaredMethod(if (historical) "unifiedMasterMenu" else "actorCatalogMenu").apply { isAccessible = true }.invoke(activity)
                    }
                    if (historical) {
                        clickVisible("มนุษย์")
                        val countDeadline = android.os.SystemClock.uptimeMillis() + 15000
                        while (automation.rootInActiveWindow?.findAccessibilityNodeInfosByText("พบ 44 รายการ").orEmpty().isEmpty()
                            && android.os.SystemClock.uptimeMillis() < countDeadline) android.os.SystemClock.sleep(100)
                        assertTrue("44 fixture rows must be visible", automation.rootInActiveWindow?.findAccessibilityNodeInfosByText("พบ 44 รายการ").orEmpty().isNotEmpty())
                        captureEvidence(channel, width, scale, "menu")
                        clickVisible("Export Historical HUMAN ZIP")
                    } else {
                    clickVisible("📚 ดู MASTER คลังเดิม")
                    clickVisible("ตรวจสอบ MASTER ทั้งโครงการ")
                    val deadline = android.os.SystemClock.uptimeMillis() + 20000
                    var clicked = false
                    while (!clicked && android.os.SystemClock.uptimeMillis() < deadline) {
                        scenario.onActivity {
                            val buttons = android.view.inspector.WindowInspector.getGlobalWindowViews()
                                .mapNotNull { it.findViewById<android.widget.Button>(android.R.id.button1) }
                                .filter { it.isShown && it.isEnabled && it.text.toString() == "✅ Export ZIP" }
                            assertTrue(buttons.size <= 1)
                            if (buttons.size == 1) clicked = buttons.single().performClick()
                        }
                        if (!clicked) android.os.SystemClock.sleep(100)
                    }
                    assertTrue("Export not ready", clicked)
                    }
                    val shareDeadline = android.os.SystemClock.uptimeMillis() + 30000
                    while (!resumed().contains("ChooserActivity") && android.os.SystemClock.uptimeMillis() < shareDeadline) android.os.SystemClock.sleep(250)
                    assertTrue("Release chooser not visible: " + resumed(), resumed().contains("ChooserActivity"))
                    if (historical) {
                        // Resumed activity can precede the accessibility window transition.
                        val evidenceDeadline = android.os.SystemClock.uptimeMillis() + 15000
                        var window = automation.rootInActiveWindow
                        fun isChooserWindow(node: android.view.accessibility.AccessibilityNodeInfo?): Boolean =
                            node?.packageName?.toString() == "com.android.intentresolver" ||
                                node?.className?.toString()?.contains("ChooserActivity") == true
                        while (!isChooserWindow(window) && android.os.SystemClock.uptimeMillis() < evidenceDeadline) {
                            android.os.SystemClock.sleep(200)
                            window = automation.rootInActiveWindow
                        }
                        assertTrue("Sharesheet XML must capture resolver, not Studio: " + window?.packageName, isChooserWindow(window))
                        assertTrue("Chooser must remain resumed during evidence capture", resumed().contains("ChooserActivity"))
                        captureEvidence(channel, width, scale, "chooser")
                        val xml = android.util.Xml.newSerializer()
                        java.io.File(fixture.evidence, "$channel-${width}dp-$scale.xml").outputStream().use { output ->
                            xml.setOutput(output, "UTF-8")
                            xml.startDocument("UTF-8", true)
                            fun writeNode(node: android.view.accessibility.AccessibilityNodeInfo) {
                                xml.startTag(null, "node")
                                xml.attribute(null, "class", node.className?.toString().orEmpty())
                                xml.attribute(null, "package", node.packageName?.toString().orEmpty())
                                xml.attribute(null, "text", node.text?.toString().orEmpty())
                                for (i in 0 until node.childCount) node.getChild(i)?.let { writeNode(it) }
                                xml.endTag(null, "node")
                            }
                            writeNode(requireNotNull(window))
                            xml.endDocument()
                        }
                    }
                    // The launcher can be resumed before its chooser window accepts Back.
                    val backDeadline = android.os.SystemClock.uptimeMillis() + 30000
                    var backAttempts = 0
                    while (android.os.SystemClock.uptimeMillis() < backDeadline) {
                        val foreground = resumed()
                        if (foreground.contains(context.packageName + "/")) break
                        val active = automation.rootInActiveWindow
                        if (foreground.contains("ChooserActivity") &&
                            active?.packageName?.toString() == "com.android.intentresolver" &&
                            backAttempts < 3) {
                            backAttempts++
                            automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                            android.os.SystemClock.sleep(2000)
                        } else android.os.SystemClock.sleep(200)
                    }
                    assertTrue("Release did not return after $backAttempts Back attempts: " + resumed(),
                        resumed().contains(context.packageName + "/"))
                    if (historical) {
                        val archive = (exportRoot.listFiles().orEmpty().toSet() - prior)
                            .map { java.io.File(it, "DIRECTOR-X-HISTORICAL-HUMAN.zip") }.single { it.isFile }
                        fixture.verifyZip(archive)
                        assertEquals(before, fixture.snapshot().toString())
                        if (width == 320 && scale == 1.3f) archive.copyTo(java.io.File(fixture.evidence, "$channel.zip"), overwrite = true)
                    }
                    android.util.Log.i(if (historical) "HistoricalMenuE2E" else "ReleaseSharesheetE2E", "$channel width=$width font=$scale CHOOSER_VISIBLE returnedToStudio=true")
                }
            }
        }
        if (historical) fixture.withVisibleFixture { exercise() } else exercise()
    }

    @Test fun productionDraftSurvivesActivityRecreation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("studio", 0)
        val key = "story_workflow_draft_true"
        val previous = prefs.getString(key, null)
        val marker = "verified acceptance draft"
        try {
            prefs.edit().remove(key).commit()
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                fun open(activity: StudioActivity, check: (androidx.appcompat.app.AlertDialog) -> Unit) {
                    val method = activity.javaClass.getDeclaredMethod("flowPlanning", Boolean::class.javaPrimitiveType, Integer::class.java, kotlin.jvm.functions.Function1::class.java)
                    method.isAccessible = true
                    val category = ChannelCatalog.allCategories.indexOfFirst { it.id == "pia_benefits" }
                    assertTrue(category >= 0)
                    method.invoke(activity, true, category, check)
                }
                fun facts(dialog: androidx.appcompat.app.AlertDialog): android.widget.EditText {
                    fun find(v: android.view.View): android.widget.EditText? {
                        if (v is android.widget.EditText && v.hint?.toString() == "ข้อมูลจริงและแหล่งอ้างอิงที่ตรวจสอบแล้ว") return v
                        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
                        return null
                    }
                    return requireNotNull(find(dialog.window!!.decorView))
                }
                scenario.onActivity { activity ->
                    open(activity) { dialog ->
                        try {
                            facts(dialog).setText("")
                            assertFalse(dialog.getButton(-1).isEnabled && dialog.window!!.decorView.findViewWithTag<android.view.View>("story_workflow_step_2").alpha == 1f)
                            facts(dialog).setText(marker)
                            assertEquals(marker, org.json.JSONObject(prefs.getString(key, "{}")!!).getString("facts"))
                        } finally { dialog.dismiss() }
                    }
                }
                scenario.recreate()
                scenario.onActivity { activity ->
                    open(activity) { dialog ->
                        try { assertEquals(marker, facts(dialog).text.toString()) }
                        finally { dialog.dismiss() }
                    }
                }
            }
        } finally {
            val edit = prefs.edit()
            if (previous == null) edit.remove(key) else edit.putString(key, previous)
            edit.commit()
        }
    }

    // Deterministic provider responses exercise the real AI router and story validators.
    // No network credentials or generation bypass; the service override is debug-only.
    private fun withHybridProvider(context: android.content.Context, work: () -> Unit) {
        val modePrefs=context.getSharedPreferences("studio",0)
        val oldMode=modePrefs.getString(CreativeMode.KEY,null)
        val settings=ExtraApiSettings(context,ExtraApiProvider.OPENROUTER)
        val previousKey=settings.key()
        val previousModel=settings.model()
        val allowed=StoryProvider.allowedIds(context)
        val calls=java.util.concurrent.atomic.AtomicInteger()
        try {
            check(modePrefs.edit().putString(CreativeMode.KEY,CreativeMode.HYBRID).commit())
            settings.save("ci-fixture-not-a-real-key","openrouter/free")
            StoryProvider.setAllowed(context,setOf(StoryProvider.OPENROUTER.id))
            GeminiStoryService.debugStoryClient={ folder,provider ->
                check(provider==StoryProvider.OPENROUTER)
                object: StoryTextClient {
                    override fun cancel() {}
                    override fun generate(prompt: String,schema: org.json.JSONObject): org.json.JSONObject {
                        val props=schema.getJSONObject("properties")
                        if(props.has("ok")) return org.json.JSONObject().put("ok",true)
                        calls.incrementAndGet()
                        val spec=GeminiStoryFiles.read(java.io.File(folder,"spec.json"))
                        val plan=GeminiStoryFiles.read(java.io.File(folder,"kotlin_production_plan.json"))
                        val factual=ChannelCatalog.personalCategories.any { it.label==spec.optString("category") || it.name==spec.optString("category") }
                        val author=KotlinStoryAuthor(spec,plan.getInt("episode_count"),ClipPlan.count(spec),FlowCast.definitions(spec),factual,folder)
                        val outline=author.outline().put("social_caption","ติดตามเรื่องราวและข้อคิด")
                        val range=Regex("Write exactly scenes ([0-9]+) to ([0-9]+) for EP ([0-9]+)").find(prompt)
                        if(props.has("scenes")) {
                            val match=requireNotNull(range) { "Mock received an unknown scene range" }
                            val first=match.groupValues[1].toInt()
                            val last=match.groupValues[2].toInt()
                            val ep=match.groupValues[3].toInt()
                            val result=author.batch(ep,first,last-first+1)
                            if(props.has("outline")) result.put("outline",outline)
                            return result
                        }
                        if(props.has("episodes")) return outline
                        error("Unexpected mock story schema: "+props.keys().asSequence().joinToString())
                    }
                }
            }
            work()
            assertTrue("Hybrid must invoke the mocked provider",calls.get()>0)
        } finally {
            modePrefs.edit().putString(CreativeMode.KEY,oldMode).commit()
            GeminiStoryService.debugStoryClient=null
            if(previousKey.isBlank()) settings.clear() else settings.save(previousKey,previousModel)
            StoryProvider.setAllowed(context,allowed.ifEmpty { StoryProvider.activeProviders.map { it.id }.toSet() })
        }
    }

    @Test fun realCreateButtonOpensOnlyCompletedNewKotlinProject() = withHybridProvider(InstrumentationRegistry.getInstrumentation().targetContext) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val prefs = instrumentation.targetContext.getSharedPreferences("studio", 0)
        val key = "story_workflow_draft_true"
        val previous = prefs.getString(key, null)
        val oldProject = prefs.getString("project", null)
        val category = ChannelCatalog.allCategories.indexOfFirst { it.id == "pia_benefits" }
        assertTrue(category >= 0)
        var newProject: String? = null
        try {
            assertTrue(prefs.edit().remove(key).commit())
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                fun open(activity: StudioActivity, callback: (androidx.appcompat.app.AlertDialog) -> Unit) {
                    val method = activity.javaClass.getDeclaredMethod("flowPlanning", Boolean::class.javaPrimitiveType, Integer::class.java, kotlin.jvm.functions.Function1::class.java)
                    method.isAccessible = true
                    method.invoke(activity, true, category, callback)
                }
                var original: String? = null
                scenario.onActivity { activity ->
                    original = prefs.getString("project", null)
                    open(activity) { dialog ->
                        fun find(v: android.view.View): android.widget.EditText? {
                            if (v is android.widget.EditText && v.hint?.toString() == "ข้อมูลจริงและแหล่งอ้างอิงที่ตรวจสอบแล้ว") return v
                            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
                            return null
                        }
                        requireNotNull(find(dialog.window!!.decorView)).setText("CI verified local story fixture")
                        dialog.dismiss()
                    }
                    val catalog = activity.javaClass.getDeclaredMethod("piaCatalog", Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(activity, true) as org.json.JSONArray
                    val source = activity.javaClass.getDeclaredMethod("castingSource", org.json.JSONObject::class.java).apply { isAccessible = true }
                    val row = (0 until catalog.length()).map { catalog.getJSONObject(it) }.first { record ->
                        runCatching {
                            val file = source.invoke(activity, record) as java.io.File
                            file.isFile && MasterLibrary.digest(file.readBytes()) == record.getString("sha256")
                        }.getOrDefault(false)
                    }
                    assertEquals("PIA_PRESENTER.png", row.getString("file"))
                    val id = row.getString("id")
                    val draft = org.json.JSONObject(requireNotNull(prefs.getString(key, null)))
                        .put("actors", org.json.JSONArray().put(id))
                        .put("roles", org.json.JSONObject().put(id, "lead"))
                        .put("props", org.json.JSONObject())
                        .put("confirmed_cast", true).put("equipment_confirmed", true)
                    assertTrue(prefs.edit().putString(key, draft.toString()).commit())
                    open(activity) { dialog ->
                        assertTrue(dialog.window!!.decorView.findViewWithTag<android.view.View>("story_workflow_step_3").isEnabled)
                        val button = dialog.getButton(-1)
                        assertTrue(button.isEnabled)
                        button.performClick()
                        newProject = prefs.getString("pending_kotlin_project", null)
                        assertNotNull("Real create button must start a pending project", newProject)
                        assertNotEquals(original, newProject)
                        assertEquals(original, prefs.getString("project", null))
                        assertTrue(prefs.contains(key))
                        button.performClick()
                        assertEquals(newProject, prefs.getString("pending_kotlin_project", null))
                    }
                }
                val deadline = android.os.SystemClock.elapsedRealtime() + 90000L
                while (prefs.getString("project", null) != newProject && android.os.SystemClock.elapsedRealtime() < deadline) {
                    android.os.SystemClock.sleep(250)
                }
                assertEquals("Completed local story must become active", newProject, prefs.getString("project", null))
                assertFalse(prefs.contains("pending_kotlin_project"))
                assertFalse(prefs.contains(key))
                // Reuse the validated production spec and MASTER inputs, not the completed story.
                val context=instrumentation.targetContext
                val completed=java.io.File(context.filesDir,"studio/"+requireNotNull(newProject))
                val resumedId=java.util.UUID.randomUUID().toString()
                val resumed=java.io.File(context.filesDir,"studio/$resumedId")
                val job=java.io.File(resumed,"gemini_job").apply { mkdirs() }
                try {
                    java.io.File(completed,"master_candidates").copyRecursively(java.io.File(resumed,"master_candidates"),true)
                    val spec=org.json.JSONObject(java.io.File(completed,"gemini_job/spec.json").readText())
                    assertTrue(spec.optBoolean("intelligent_hybrid"))
                    assertTrue(spec.optBoolean("auto_pipeline"))
                    assertFalse(spec.optBoolean("kotlin_story"))
                    spec.put("creative_seed",java.util.UUID.randomUUID().toString())
                    java.io.File(job,"spec.json").writeText(spec.toString())
                    java.io.File(job,"status.json").writeText(org.json.JSONObject().put("state","paused").put("provider","kotlin").toString())
                    assertTrue(prefs.edit().putString("pending_kotlin_project",resumedId).putLong("pending_kotlin_started",System.currentTimeMillis()).commit())
                    scenario.recreate()
                    scenario.onActivity { activity ->
                        activity.javaClass.getDeclaredMethod("showPendingStoryProgress").apply { isAccessible=true }.invoke(activity)
                        val dialog=activity.javaClass.getDeclaredField("pendingStoryPanel").apply { isAccessible=true }.get(activity) as androidx.appcompat.app.AlertDialog
                        assertTrue(dialog.getButton(-1).isEnabled)
                        dialog.getButton(-1).performClick()
                    }
                    val resumeDeadline=android.os.SystemClock.elapsedRealtime()+90000L
                    while(prefs.getString("project",null)!=resumedId && android.os.SystemClock.elapsedRealtime()<resumeDeadline) android.os.SystemClock.sleep(250)
                    assertEquals("Resumed Kotlin project must complete",resumedId,prefs.getString("project",null))
                    assertTrue(org.json.JSONObject(java.io.File(resumed,"story.json").readText()).getJSONArray("episodes").length()>0)
                    assertFalse(prefs.contains("pending_kotlin_project"))
                    assertTrue(java.io.File(completed,"story.json").isFile)
                    // Reopen the completed Hybrid project and check real persisted artifacts.
                    // Activity recreation is not a process-kill test.
                    val storyFile=java.io.File(resumed,"story.json")
                    val storyBytes=storyFile.readBytes()
                    val firstEpisode=org.json.JSONObject(storyFile.readText()).getJSONArray("episodes").getJSONObject(0)
                    val ep=firstEpisode.getInt("ep")
                    val scenes=firstEpisode.getJSONArray("scenes")
                    assertTrue(scenes.length() >= 2)
                    val firstScene=scenes.getJSONObject(0).getInt("scene")
                    val secondScene=scenes.getJSONObject(1).getInt("scene")
                    val imageFile=java.io.File(resumed,"images/EP%02d_SC%03d.img".format(ep,firstScene))
                    val damagedImage=java.io.File(resumed,"images/EP%02d_SC%03d.img".format(ep,secondScene))
                    imageFile.parentFile!!.mkdirs()
                    val bitmap=android.graphics.Bitmap.createBitmap(32,32,android.graphics.Bitmap.Config.ARGB_8888)
                    try {
                        bitmap.eraseColor(0xff315a8c.toInt())
                        imageFile.outputStream().use { assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) }
                    } finally { bitmap.recycle() }
                    damagedImage.writeText("not a valid image")
                    val imageBytes=imageFile.readBytes()
                    scenario.recreate()
                    scenario.onActivity { activity ->
                        assertEquals(resumedId,prefs.getString("project",null))
                        val mode=activity.javaClass.getDeclaredMethod("intelligentHybridEnabled").apply { isAccessible=true }
                        assertEquals(true,mode.invoke(activity))
                        val verify=activity.javaClass.getDeclaredMethod("verifiedSceneImage",Int::class.javaPrimitiveType,Int::class.javaPrimitiveType).apply { isAccessible=true }
                        assertEquals(true,verify.invoke(activity,ep,firstScene))
                        assertEquals(false,verify.invoke(activity,ep,secondScene))
                        assertArrayEquals(storyBytes,storyFile.readBytes())
                        assertArrayEquals(imageBytes,imageFile.readBytes())
                    }
                } finally {
                    if(!GeminiStoryService.running) resumed.deleteRecursively()
                    prefs.edit().remove("pending_kotlin_project").remove("pending_kotlin_started").commit()
                }
            }
        } finally {
            val edit = prefs.edit()
            if (previous == null) edit.remove(key) else edit.putString(key, previous)
            if (oldProject == null) edit.remove("project") else edit.putString("project", oldProject)
            edit.commit()
        }
    }


    @Test fun standOneTapFromUnconfirmedDraftCreatesEightSceneProject() = withHybridProvider(InstrumentationRegistry.getInstrumentation().targetContext) {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val prefs=context.getSharedPreferences("studio",0)
        val key="story_workflow_draft_true"
        val previous=prefs.getString(key,null)
        val old=prefs.getString("project",null)
        val category=ChannelCatalog.allCategories.indexOfFirst { it.id=="pia_stand" }
        assertTrue(category>=0)
        val topic="การค้นพบพลังครั้งแรก"
        val masterKey="pia_channel_master_lock_v1"
        val previousMaster=prefs.getString(masterKey,null)
        val h003Bytes=context.assets.open("pia_outfits/13.webp").use { it.readBytes() }
        var pending: String?=null
        try {
            val standStore=com.pearparinya.automovie.stand.StandMasterStore(context.filesDir,com.pearparinya.automovie.stand.VerifiedStandMasters.records)
            for (record in com.pearparinya.automovie.stand.VerifiedStandMasters.records) {
                if (standStore.verifiedFile(record.standId)==null) {
                    val imported=runCatching { InstrumentationRegistry.getInstrumentation().context.assets.open("stand_masters/${record.standId}.master").use { standStore.importOriginal(record.standId,it) } }.getOrDefault(false)
                    assertTrue("Missing or invalid original MASTER: ${record.standId}",imported)
                }
            }
            assertTrue("All 16 original stand masters must pass SHA-256",standStore.ready())
            assertTrue(prefs.edit().putString(masterKey,"black").commit())
            val draft=org.json.JSONObject().put("channel","นายเปีย บ้านคลองขุด")
                .put("category",category).put("topic",topic).put("format","short").put("seconds",64)
                .put("confirmed_cast",false).put("equipment_confirmed",false)
            assertTrue(prefs.edit().putString(key,draft.toString()).commit())
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.javaClass.getDeclaredField("selectedStoryTopic").apply { isAccessible=true }.set(activity,topic)
                    val method=activity.javaClass.getDeclaredMethod("flowPlanning",Boolean::class.javaPrimitiveType,Integer::class.java,kotlin.jvm.functions.Function1::class.java).apply { isAccessible=true }
                    val click: (androidx.appcompat.app.AlertDialog)->Unit = { dialog ->
                        assertFalse(dialog.window!!.decorView.findViewWithTag<android.view.View>("story_workflow_step_3").isEnabled)
                        assertTrue(dialog.getButton(-1).isEnabled)
                        dialog.getButton(-1).performClick()
                        assertEquals(old,prefs.getString("project",null))
                    }
                    method.invoke(activity,true,category,click)
                }
                val startDeadline=android.os.SystemClock.elapsedRealtime()+30000L
                while(pending==null && android.os.SystemClock.elapsedRealtime()<startDeadline) {
                    pending=prefs.getString("pending_kotlin_project",null) ?: prefs.getString("project",null)?.takeIf { it!=old }
                    if(pending==null) android.os.SystemClock.sleep(100)
                }
                assertNotNull("Unconfirmed stand cast must start a real job",pending)
                assertNotEquals(old,pending)
                val deadline=android.os.SystemClock.elapsedRealtime()+90000L
                while(prefs.getString("project",null)!=pending && android.os.SystemClock.elapsedRealtime()<deadline) android.os.SystemClock.sleep(250)
                val folder=java.io.File(context.filesDir,"studio/"+requireNotNull(pending))
                val statusFile=java.io.File(folder,"gemini_job/status.json")
                val status=if(statusFile.isFile) org.json.JSONObject(statusFile.readText()) else org.json.JSONObject()
                assertEquals("Stand story must become active (state=${status.optString("state")}, phase=${status.optString("phase")}, message=${status.optString("message")})",pending,prefs.getString("project",null))
                val story=org.json.JSONObject(java.io.File(folder,"story.json").readText())
                val episodes=story.getJSONArray("episodes")
                assertEquals(1,episodes.length())
                assertEquals(8,episodes.getJSONObject(0).getJSONArray("scenes").length())
                assertFalse(prefs.contains("pending_kotlin_project"))
                assertEquals(MasterLibrary.digest(h003Bytes),MasterLibrary.digest(java.io.File(folder,"master_candidates/PIA_PRESENTER.png").readBytes()))
            }
        } finally {
            val edit=prefs.edit()
            if(previousMaster==null) edit.remove(masterKey) else edit.putString(masterKey,previousMaster)
            if(previous==null) edit.remove(key) else edit.putString(key,previous)
            if(old==null) edit.remove("project") else edit.putString("project",old)
            edit.commit()
        }
    }

    @Test fun upgradedPendingProjectSurvivesDelayedServiceAndActivityRecreation() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val prefs=context.getSharedPreferences("studio",0)
        val keys=listOf("project","pending_kotlin_project","pending_kotlin_draft","pending_kotlin_started")
        val saved=prefs.all.filterKeys { it in keys }
        val id=java.util.UUID.randomUUID().toString()
        val folder=java.io.File(context.filesDir,"studio/$id")
        val job=java.io.File(folder,"gemini_job").apply { mkdirs() }
        val old=prefs.getString("project",null) ?: "draft"
        try {
            java.io.File(job,"spec.json").writeText("{}")
            assertTrue(prefs.edit().putString("project",old).putString("pending_kotlin_project",id)
                .remove("pending_kotlin_draft").putLong("pending_kotlin_started",System.currentTimeMillis()-20000L).commit())
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                fun verifyPending() {
                    scenario.onActivity { activity ->
                        activity.javaClass.getDeclaredMethod("reconcilePendingKotlinProject").apply { isAccessible=true }.invoke(activity)
                        activity.javaClass.getDeclaredMethod("showPendingStoryProgress").apply { isAccessible=true }.invoke(activity)
                        val dialog=activity.javaClass.getDeclaredField("pendingStoryPanel").apply { isAccessible=true }.get(activity) as androidx.appcompat.app.AlertDialog
                        assertTrue(dialog.isShowing)
                        assertFalse("No visible acknowledgement button",dialog.getButton(-1)?.isShown == true)
                        assertFalse("No visible navigation button",dialog.getButton(-2)?.isShown == true)
                        assertEquals(id,prefs.getString("pending_kotlin_project",null))
                        assertEquals(old,prefs.getString("project",null))
                    }
                }
                verifyPending()
                scenario.recreate()
                verifyPending()
                java.io.File(job,"status.json").writeText(org.json.JSONObject().put("state","paused").put("provider","kotlin").toString())
                scenario.recreate()
                scenario.onActivity { activity ->
                    activity.javaClass.getDeclaredMethod("reconcilePendingKotlinProject").apply { isAccessible=true }.invoke(activity)
                    activity.javaClass.getDeclaredMethod("showPendingStoryProgress").apply { isAccessible=true }.invoke(activity)
                    val dialog=activity.javaClass.getDeclaredField("pendingStoryPanel").apply { isAccessible=true }.get(activity) as androidx.appcompat.app.AlertDialog
                    assertTrue(dialog.isShowing)
                    assertTrue("Paused project must expose resume",dialog.getButton(-1).isShown)
                    assertTrue(dialog.getButton(-1).isEnabled)
                    assertFalse(dialog.getButton(-2).isShown)
                    assertEquals(id,prefs.getString("pending_kotlin_project",null))
                    assertEquals(old,prefs.getString("project",null))
                    assertEquals("paused",org.json.JSONObject(java.io.File(job,"status.json").readText()).getString("state"))
                }
            }
        } finally {
            val edit=prefs.edit()
            keys.forEach { edit.remove(it) }
            saved.forEach { (key,value) -> when(value) {
                is String -> edit.putString(key,value)
                is Long -> edit.putLong(key,value)
            } }
            edit.commit()
            folder.deleteRecursively()
        }
    }

    @Test fun archivedCatalogRecordsExcludedFromCastingAndRestoredWithoutDeletingFiles() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val prefs=context.getSharedPreferences("studio",0)
        val key="pia_hidden_master_keys_v1"
        val previous=prefs.getStringSet(key,null)?.toSet()
        try {
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val method=activity.javaClass.getDeclaredMethod("castingCatalog",Boolean::class.javaPrimitiveType).apply { isAccessible=true }
                    fun rows(includeHidden: Boolean): List<org.json.JSONObject> {
                        val array=method.invoke(activity,includeHidden) as org.json.JSONArray
                        return (0 until array.length()).map { array.getJSONObject(it) }
                    }
                    val original=rows(true)
                    val ids=original.take(2).map { it.getString("id") }.toSet()
                    assertEquals(2,ids.size)
                    assertTrue(prefs.edit().putStringSet(key,ids).commit())
                    assertTrue(rows(false).none { it.getString("id") in ids })
                    assertEquals(original.map { it.toString() },rows(true).map { it.toString() })
                    assertTrue(prefs.edit().remove(key).commit())
                    assertTrue(rows(false).map { it.getString("id") }.containsAll(ids))
                }
            }
        } finally {
            val edit=prefs.edit()
            if(previous==null) edit.remove(key) else edit.putStringSet(key,previous)
            edit.commit()
        }
    }

    @Test fun presenterSourceAliasesPreserveH003AndH041WithoutRenumbering() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val file=java.io.File(context.cacheDir,"alias-regression-"+java.util.UUID.randomUUID()+".json")
        try {
            file.writeText(org.json.JSONObject().put("CHAR_1999999999","H003").put("CUSTOM_SUIT","H041").toString())
            val aliases=ShortCatalogIds(file).assign(listOf("PIA_BLACK_OUTFIT" to "มนุษย์","CUSTOM_SUIT" to "มนุษย์"))
            assertEquals("H003",aliases[presenterSourceIdentity("original","CHAR_1999999999")])
            assertEquals("H041",aliases[presenterSourceIdentity("CUSTOM_SUIT","CHAR_1999999999")])
            assertTrue(aliases["PIA_BLACK_OUTFIT"] !in setOf("H003","H041"))
        } finally { file.delete() }
    }

    @Test fun archiveStateSurvivesActivityRecreationAndPreservesProjectBytes() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val prefs=context.getSharedPreferences("studio",0)
        val key="pia_hidden_master_keys_v1"
        val previous=prefs.getStringSet(key,null)?.toSet()
        val folder=java.io.File(context.filesDir,"studio/archive-regression-"+java.util.UUID.randomUUID()).apply { mkdirs() }
        val reference=java.io.File(folder,"reference.master")
        val bytes=context.assets.open("pia_outfits/13.webp").use { it.readBytes() }
        reference.writeBytes(bytes)
        val digest=MasterLibrary.digest(bytes)
        try {
            var ids=emptySet<String>()
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                fun catalog(activity: StudioActivity, includeHidden: Boolean): Set<String> {
                    val method=activity.javaClass.getDeclaredMethod("castingCatalog",Boolean::class.javaPrimitiveType).apply { isAccessible=true }
                    val rows=method.invoke(activity,includeHidden) as org.json.JSONArray
                    return (0 until rows.length()).map { rows.getJSONObject(it).getString("id") }.toSet()
                }
                scenario.onActivity { activity ->
                    ids=catalog(activity,true).take(2).toSet()
                    assertEquals(2,ids.size)
                    assertTrue(prefs.edit().putStringSet(key,ids).commit())
                }
                scenario.recreate()
                scenario.onActivity { activity ->
                    assertEquals(ids,prefs.getStringSet(key,null))
                    assertTrue(catalog(activity,false).intersect(ids).isEmpty())
                    assertEquals(digest,MasterLibrary.digest(reference.readBytes()))
                    assertTrue(prefs.edit().remove(key).commit())
                }
                scenario.recreate()
                scenario.onActivity { activity ->
                    assertTrue(catalog(activity,false).containsAll(ids))
                    assertEquals(digest,MasterLibrary.digest(reference.readBytes()))
                }
            }
        } finally {
            val edit=prefs.edit()
            if(previous==null) edit.remove(key) else edit.putStringSet(key,previous)
            edit.commit()
            folder.deleteRecursively()
        }
    }

    @Test fun productionPromptReadRecoversInterruptedReplacement() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = java.io.File(context.cacheDir, "prompt-recovery-" + java.util.UUID.randomUUID()).apply { mkdirs() }
        val file = java.io.File(folder, "prompt.json")
        try {
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val write = activity.javaClass.getDeclaredMethod("writeProductionPrompt", java.io.File::class.java, org.json.JSONObject::class.java).apply { isAccessible = true }
                    val read = activity.javaClass.getDeclaredMethod("readProductionPrompt", java.io.File::class.java).apply { isAccessible = true }
                    val original = org.json.JSONObject().put("enhancement", "Original verified camera direction")
                    write.invoke(activity, file, original)
                    val atomic = android.util.AtomicFile(file)
                    val interrupted = atomic.startWrite()
                    interrupted.write("{".toByteArray(Charsets.UTF_8))
                    interrupted.close()
                    val restored = read.invoke(activity, file) as org.json.JSONObject
                    assertEquals(original.getString("enhancement"), restored.getString("enhancement"))
                    val replacement = org.json.JSONObject().put("enhancement", "Updated verified camera direction")
                    write.invoke(activity, file, replacement)
                    assertEquals(replacement.getString("enhancement"), (read.invoke(activity, file) as org.json.JSONObject).getString("enhancement"))
                }
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test fun unifiedFlowValidationRejectsStaleAndCrossSceneRecords() {
        androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val validate = activity.javaClass.getDeclaredMethod("validFlowPrompt", org.json.JSONObject::class.java, String::class.java, String::class.java).apply { isAccessible = true }
                fun valid(record: org.json.JSONObject?): Boolean =
                    validate.invoke(activity, record, "source-a", "EP01_SC001") as Boolean
                val good = org.json.JSONObject().put("source_sha256", "source-a")
                    .put("enhancement", "Preserve framing and use gentle camera motion.")
                    .put("api_provider", "fixture").put("updated_at_ms", 1L).put("scene_id", "EP01_SC001")
                fun copy() = org.json.JSONObject(good.toString())
                assertTrue(valid(good))
                assertFalse(valid(null))
                assertFalse(valid(copy().put("source_sha256", "source-b")))
                assertFalse(valid(copy().put("scene_id", "EP01_SC002")))
                assertFalse(valid(copy().put("api_provider", "")))
                assertFalse(valid(copy().put("updated_at_ms", 0L)))
                assertFalse(valid(copy().put("enhancement", " ".repeat(40))))
                val legacy = copy().apply { remove("scene_id") }
                assertTrue("Preserve compatible legacy prompt", valid(legacy))
            }
        }
    }

    @Test fun productionPromptConcurrentReadersAndWritersSeeCompleteRecords() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = java.io.File(context.cacheDir, "prompt-concurrency-" + java.util.UUID.randomUUID()).apply { mkdirs() }
        val file = java.io.File(folder, "prompt.json")
        val pool = java.util.concurrent.Executors.newFixedThreadPool(3)
        try {
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                lateinit var activity: StudioActivity
                scenario.onActivity { activity = it }
                val write = activity.javaClass.getDeclaredMethod("writeProductionPrompt", java.io.File::class.java, org.json.JSONObject::class.java).apply { isAccessible = true }
                val read = activity.javaClass.getDeclaredMethod("readProductionPrompt", java.io.File::class.java).apply { isAccessible = true }
                fun record(n: Int) = org.json.JSONObject().put("n", n).put("payload", n.toString().repeat(1000))
                write.invoke(activity, file, record(0))
                val start = java.util.concurrent.CountDownLatch(1)
                val tasks = (1..3).map { worker ->
                    pool.submit {
                        check(start.await(5, java.util.concurrent.TimeUnit.SECONDS))
                        repeat(15) { i ->
                            if (worker < 3) write.invoke(activity, file, record(worker * 100 + i))
                            else {
                                val saved = read.invoke(activity, file) as org.json.JSONObject
                                assertEquals(saved.getInt("n").toString().repeat(1000), saved.getString("payload"))
                            }
                        }
                    }
                }
                start.countDown()
                tasks.forEach { it.get(30, java.util.concurrent.TimeUnit.SECONDS) }
            }
        } finally {
            pool.shutdownNow()
            folder.deleteRecursively()
        }
    }

    @Test fun sharedPromptDashboardFitsCompactDisplayAndRejectsStaleActions() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val prefs=instrumentation.targetContext.getSharedPreferences("studio",0)
        val modeKey="ci_prompt_dashboard_"+java.util.UUID.randomUUID()
        try {
            forEachDisplayConfiguration { width, scale ->
                androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                    awaitDisplayConfiguration(scenario,width,scale)
                    for(title in listOf("สร้างภาพ","คำสั่ง Flow")) {
                        val calls=java.util.concurrent.atomic.AtomicInteger()
                        scenario.onActivity { activity ->
                            val story=org.json.JSONObject().put("title","เรื่องทดสอบการแสดงผลภาษาไทยบนหน้าจอขนาดเล็ก")
                            activity.javaClass.getDeclaredField("plan").apply { isAccessible=true }.set(activity,story)
                            val method=activity.javaClass.declaredMethods.single { it.name=="promptDashboard" }.apply { isAccessible=true }
                            val back: () -> Unit = {}
                            val counts: (Boolean) -> Triple<Int,Int,Boolean> = { Triple(0,0,false) }
                            val actions: (Boolean) -> List<Triple<String,Pair<Int,Int>,()->Unit>> = {
                                listOf(Triple("ส่งคำสั่งพร้อมตรวจสอบข้อมูลต้นฉบับ",0xff8054ff.toInt() to 0xff402396.toInt(),{ calls.incrementAndGet(); Unit }),
                                    Triple("ย้อนกลับ",0xff1c1438.toInt() to 0xff110e23.toInt(),{ calls.incrementAndGet(); Unit }))
                            }
                            val failures: (Boolean) -> Int = { 0 }
                            method.invoke(activity,story,title,modeKey,true,back,counts,actions,"ตรวจสอบข้อมูลก่อนเริ่มงาน",failures,true)
                        }
                        instrumentation.waitForIdleSync()
                        scenario.onActivity { activity ->
                            val panel=android.view.inspector.WindowInspector.getGlobalWindowViews()
                                .mapNotNull { it.findViewWithTag<android.widget.LinearLayout>("production_prompt_dashboard") }.single()
                            val status=panel.findViewWithTag<android.widget.TextView>("production_prompt_status")
                            assertTrue(status.text.contains("ไม่มีรายการให้ประมวลผล"))
                            val buttons=(0 until panel.childCount).map { panel.getChildAt(it) }.filterIsInstance<android.widget.Button>()
                            assertEquals(2,buttons.size)
                            for(view in buttons+status) {
                                val layout=requireNotNull(view.layout)
                                val available=view.width-view.compoundPaddingLeft-view.compoundPaddingRight
                                assertTrue(available>0)
                                assertTrue(layout.height<=view.height-view.compoundPaddingTop-view.compoundPaddingBottom)
                                for(line in 0 until layout.lineCount) {
                                    assertEquals(0,layout.getEllipsisCount(line))
                                    assertTrue(layout.getLineWidth(line)<=available+1f)
                                }
                            }
                            buttons.forEach { assertTrue(it.height>=48*activity.resources.displayMetrics.density) }
                            activity.javaClass.getDeclaredField("plan").apply { isAccessible=true }.set(activity,org.json.JSONObject())
                            buttons.first().performClick()
                            assertEquals("Stale dashboard must not execute",0,calls.get())
                        }
                    }
                }
            }
        } finally { prefs.edit().remove(modeKey).commit() }
    }

}
