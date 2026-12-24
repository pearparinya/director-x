package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CancellationException

/** Sequential, resumable text-only writer. A finished story is committed only after validation. */
internal class GeminiStoryEngine(private val folder: File, private val generate: (String,JSONObject) -> JSONObject,
    private val cancelled: () -> Boolean = { false }, private val progress: (Int,String) -> Unit = { _,_ -> }) {
    var onSceneStart: (Int,Int) -> Unit = { _,_ -> }
    var onCompactRules: (String,String) -> Unit = { _,_ -> }
    var creative:CreativeDirector?=null
    var creativePilot: GemmaCreativePilot? = null
    var localAiShadow: com.pearparinya.automovie.localai.GemmaStoryShadow? = null
    var onLocalAiShadow: (com.pearparinya.automovie.localai.GemmaStoryShadow.Evidence) -> Unit = {}
    private var memory=""
    private var bible=""
    private var lastPercent=0
    private fun check() { if(cancelled()) throw CancellationException() }
    internal fun cached(name: String,prompt: String,schema: JSONObject,local: (() -> JSONObject)? = null,validate: (JSONObject) -> Unit): JSONObject {
        check(); val file=File(folder,name)
        creative?.let { director ->
            require(local==null)
            val context=bible+"\nความจำจากช่วงก่อนหน้า: "+memory+"\n"+prompt
            val value=director.create(name,context,schema,validate)
            memory=director.lastReview.getString("memory").take(1800)
            check()
            if(!file.isFile || GeminiStoryFiles.read(file).toString()!=value.toString())
                GeminiStoryFiles.write(file,value)
            return value
        }
        if(file.exists()) return GeminiStoryFiles.read(file).also { value ->
            check()
            validate(value)
            check()
        }
        val pending=File(folder,name+".pending.json")
        var value=if(pending.isFile) GeminiStoryFiles.read(pending) else local?.let { compute -> AiStatusMonitor.observe("Kotlin", AiStatusLedger.Work.STORY) { compute() } } ?: generate(prompt,schema)
        check(); GeminiStoryFiles.write(pending,value); check()
        progress(lastPercent,"ได้รับคำตอบแล้ว • กำลังตรวจ $name")
        fun validateWithSpeechRecovery(): IllegalArgumentException? {
            fun inspect(): IllegalArgumentException? = try { AiStatusMonitor.observe("Kotlin", AiStatusLedger.Work.STORY, AiStatusLedger.Stage.VALIDATING, AiStatusLedger.Outcome.STRUCTURE_VALID) { validate(value) }; null }
                catch(e: org.json.JSONException) { IllegalArgumentException("ข้อมูลซีนไม่ครบ: "+e.message.orEmpty(),e) }
                catch(e: IllegalArgumentException) { e }
            check()
            val initial=inspect()
            check()
            if(initial==null) return null
            if(!initial.message.orEmpty().contains("บทสนทนาหลายคนต้องไม่ใช้ร่วมกับบทเดี่ยวหรือบรรยาย")) return initial
            val rows=value.optJSONArray("scenes") ?: return initial
            val sceneNumber=Regex("ซีน ([0-9]+)").find(initial.message.orEmpty())?.groupValues?.get(1)?.toIntOrNull() ?: return initial
            val target=(0 until rows.length()).firstOrNull { rows.getJSONObject(it).optInt("scene")==sceneNumber } ?: return initial
            if(!ProductionCommandCheck.normalizeDuplicateSpeech(rows.getJSONObject(target))) return initial
            GeminiStoryFiles.write(pending,value)
            progress(lastPercent,"ซีน $sceneNumber • รวมบทพูดที่ซ้ำกันโดยไม่เรียก API เพิ่ม")
            check()
            val recovered=inspect()
            check()
            return recovered
        }
        var problem: IllegalArgumentException? = validateWithSpeechRecovery()
        if (local != null && problem != null) throw problem
        var attempt = 0
        var localRepairs = 0
        while (problem != null && localRepairs < 64) {
            val issue=problem ?: break
            check()
            val sceneNumber=Regex("ซีน ([0-9]+)").find(issue.message.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
            val rows=value.optJSONArray("scenes")
            val target=if(rows!=null && sceneNumber!=null) (0 until rows.length()).firstOrNull { rows.getJSONObject(it).optInt("scene")==sceneNumber } else null

            if(target!=null && rows!=null) {
                val problemText=issue.message.orEmpty()
                if(problemText.contains("พบชื่อภาษาอังกฤษ") && problemText.contains("flow_action")) {
                    // Registered aliases have already been normalized by validate().
                    // An unresolved identity must never trigger an AI rewrite of events.
                    GeminiStoryFiles.write(pending,value)
                    throw issue
                }
                val local = LocalSceneRecovery.repair(rows.getJSONObject(target), problemText)
                if (local != null) {
                    check()
                    val backup = File(folder, name + ".repair-original.json")
                    if (!backup.exists()) GeminiStoryFiles.write(backup, value)
                    localRepairs++
                    rows.put(target, local)
                    GeminiStoryFiles.write(pending, value)
                    progress(lastPercent, "ซีน $sceneNumber • ซ่อมข้อมูลด้วย Kotlin โดยไม่เรียก API")
                    problem = validateWithSpeechRecovery()
                    continue
                }
                if (attempt >= 3) break
                attempt++
                progress(lastPercent,"กำลังส่งซีน $sceneNumber ไปแก้ไข • ครั้งที่ $attempt/3")
                val marker="\nDIRECTOR_INTERNAL_REPAIR_ATTEMPT=$attempt\n"
                val episode = name.substringAfter("EP").substringBefore("_").toIntOrNull() ?: 1
                val focused="Write exactly scenes $sceneNumber to $sceneNumber for EP $episode. Repair only the reported defect. Return JSON with one scene in scenes array. Preserve original narrative and cast fields. AUDIO FIELDS: preserve exact speaker and dialogue; remove narration only when mixed audio is the reported defect."
                val replacement=generate(focused+marker+"Your previous JSON failed validation: "+issue.message.orEmpty().take(600)+
                    "\nRepair ONLY scene $sceneNumber. Return scenes array with exactly this one scene. Keep its events and registered identities. Other scenes are frozen. Preserve registered MASTERs, wardrobe, location, time and continuity unless the reported defect requires a correction. Scene to repair:\n"+rows.getJSONObject(target)+ "\nPrevious adjacent scene (read-only):\n"+(rows.optJSONObject(target-1)?.toString() ?: "Not in this batch")+"\nNext adjacent scene (read-only):\n"+(rows.optJSONObject(target+1)?.toString() ?: "Not in this batch"),schema).optJSONArray("scenes")
                check()
                if(replacement==null || replacement.length()!=1 || replacement.optJSONObject(0)?.optInt("scene")!=sceneNumber) {
                    // Keep the original pending batch and try the next route. Do not
                    // commit a malformed repair or overwrite unrelated scenes.
                    problem=issue
                    continue
                }
                val originalScene = rows.getJSONObject(target)
                val proposalScene = replacement.getJSONObject(0)
                val repairedScene = SceneRepairGuard.mergeDirections(originalScene, proposalScene)
                if (problemText.contains("weapon_events") && proposalScene.optJSONArray("weapon_events") != null) {
                    repairedScene.put("weapon_events", proposalScene.getJSONArray("weapon_events"))
                }
                // Missing cast is recoverable only through the existing registered-cast validator.
                if (!originalScene.has("characters") && proposalScene.optJSONArray("characters") != null)
                    repairedScene.put("characters", proposalScene.getJSONArray("characters"))
                // Preserve exact dialogue; permit the existing explicit mixed-audio exception only.
                if (problemText.contains("บทพูดกับบรรยายต้องแยกซีน") &&
                    originalScene.optString("speaker").isNotBlank() &&
                    originalScene.optString("dialogue").isNotBlank() &&
                    proposalScene.has("narration") && proposalScene.optString("narration").isEmpty())
                    repairedScene.put("narration", "")
                if (!SceneRepairGuard.preservesStory(originalScene, repairedScene,
                    repairMixedAudio = problemText.contains("บทพูดกับบรรยายต้องแยกซีน"))) {
                    // Identity or wardrobe corrections require explicit review, not silent replacement.
                    throw IllegalArgumentException("ซีน $sceneNumber: ผลซ่อมบทเปลี่ยนตัวละคร MASTER ชุด บทสนทนา หรือเหตุการณ์ ต้องตรวจสอบก่อน")
                }
                // Preserve the pre-repair batch before replacing any scene.
                val backup = File(folder, name + ".repair-original.json")
                if (!backup.exists()) GeminiStoryFiles.write(backup, value)
                rows.put(target,repairedScene)
            } else if(name=="outline.json" && issue.message.orEmpty().startsWith("โครงเรื่องซ้ำ")) {
                if (attempt >= 3) break
                val backup = File(folder, name + ".repair-original.json")
                if (!backup.exists()) GeminiStoryFiles.write(backup, value)
                val repairAttempt = reserveOutlineRepairAttempt(folder) ?: break
                attempt++
                value = generate(prompt + "\nDIRECTOR_INTERNAL_REPAIR_ATTEMPT=$repairAttempt\n" +
                    "The outline repeats an earlier story. Create a genuinely different conflict, opening event, obstacle and resolution. Preserve the requested premise, registered cast, genre and episode count. Do not merely rename characters or titles. Rejected outline:\n" + value.toString(), schema)
            } else if(name=="outline.json" && issue.message.orEmpty().startsWith("ชื่อเรื่อง")) {
                // Repair only the generated title: do not rewrite the validated plot, cast or episodes.
                if (attempt >= 3) break
                attempt++
                val marker="\nDIRECTOR_INTERNAL_REPAIR_ATTEMPT=$attempt\n"
                val originalTitle=value.optString("title")
                val titleSchema=JSONObject().put("type","object")
                    .put("properties",JSONObject().put("title",JSONObject().put("type","string")))
                    .put("required",JSONArray().put("title"))
                val proposal=generate("Return ONLY a new Thai story title in JSON. The previous title was rejected: "+
                    issue.message.orEmpty()+". Do not use the publishing channel name or unrelated place/person names. "+
                    "Base the title on the actual premise and story outline, not channel branding. "+
                    "Keep all plot events and episode names unchanged. Previous title: "+originalTitle+
                    ". Story outline: "+value.toString().take(10000)+marker,titleSchema).optString("title").trim()
                check()
                if(proposal.isNotBlank() && proposal!=originalTitle) value.put("title",proposal)
            } else if (name.startsWith("EP") && value.optJSONArray("scenes") != null) {
                // A batch-level defect is not permission to rewrite already generated scenes.
                GeminiStoryFiles.write(pending,value)
                throw issue
            } else {
                if (attempt >= 3) break
                attempt++
                val marker="\nDIRECTOR_INTERNAL_REPAIR_ATTEMPT=$attempt\n"
                value=generate(prompt+marker+"Your previous JSON failed validation: "+issue.message.orEmpty().take(600)+
                    "\nReturn a corrected replacement with the same events and scene numbers. Previous JSON:\n"+value.toString(),schema)
            }
            check(); GeminiStoryFiles.write(pending,value)
            check()
            problem=validateWithSpeechRecovery()
        }
        problem?.let { throw IllegalArgumentException("AI ตอบกลับแล้ว แต่รูปแบบบทยังไม่ผ่านหลังซ่อมภายในเครื่อง $localRepairs ครั้ง และเรียก AI $attempt ครั้ง: "+it.message.orEmpty().take(300),it) }
        check(); GeminiStoryFiles.write(file,value); pending.delete()
        // Only freshly committed, validated scenes; no shadow on cached or local-only work.
        if (local == null && name.startsWith("EP")) {
            val rows = value.optJSONArray("scenes")
            if (rows != null) localAiShadow?.let { shadow ->
                val evidence = shadow.observe(rows, cancelled)
                onLocalAiShadow(evidence)
                check()
            }
        }
        return value
    }
    fun run(spec: JSONObject): JSONObject = AiStatusMonitor.observe("MASTER AI DIRECTOR", AiStatusLedger.Work.STORY, AiStatusLedger.Stage.PROCESSING, AiStatusLedger.Outcome.COMPLETED) {
        runObserved(spec)
    }

    private fun runObserved(spec: JSONObject): JSONObject {
        // Strict offline must never enter the provider-backed writer path.
        val strictOffline = spec.optString(CreativeMode.KEY) == CreativeMode.OFFLINE
        if (strictOffline) {
            require(spec.optBoolean("kotlin_story")) { "Strict offline requires the local production writer" }
            require(creativePilot?.isStrictOffline == true && creative == null) { "Strict offline requires qualified strict Gemma and no API writer" }
        }
        ChannelCatalog.updateLegacyChannel(spec)
        val category=spec.getString("category"); val channel=spec.getString("channel"); val count=spec.optInt("episodes")
        require(CreativeMode.api(spec)==(creative!=null))
        if(creative!=null) {
            require(!spec.optBoolean("kotlin_story") && (!spec.optBoolean("auto_cast") || spec.has("confirmed_kotlin_cast")))
            bible=CreativeContract.brief(category)
        }
        val sceneCount=ClipPlan.count(spec)
        check()
        val factual=ChannelCatalog.personalCategories.any { it.label==category || it.name==category }
        val sharedStory=if(!factual) StorySharedMemory.freeze(folder,spec) else null
        val sharedDirection=sharedStory?.let { "\n"+IntelligenceAgentRoles.guidance(IntelligenceAgentRoles.story(false))+"\n"+IntelligenceAgentRoles.cognitiveGuidance("story",false)+"\n"+it.getString("context") }.orEmpty()
        // Freeze the structural production contract locally before any provider call.
        val planFile = File(folder,"kotlin_production_plan.json")
        val legacyOutline = File(folder,"outline.json")
        val pendingOutline = File(folder,"outline.json.pending.json")
        val plannedCount = when {
            legacyOutline.isFile -> GeminiStoryFiles.read(legacyOutline).getJSONArray("episodes").length()
            pendingOutline.isFile -> GeminiStoryFiles.read(pendingOutline).getJSONArray("episodes").length()
            planFile.isFile -> GeminiStoryFiles.read(planFile).getInt("episode_count")
            count > 0 -> count
            else -> 4
        }
        require(plannedCount > 0 && sceneCount > 0)
        val localPlan = JSONObject().put("episode_count",plannedCount).put("scene_count",sceneCount)
            .put("duration_seconds",8).put("episodes",JSONArray().apply {
                for (ep in 1..plannedCount) put(JSONObject().put("ep",ep)
                    .put("phase",when { plannedCount == 1 -> "complete"; ep == 1 -> "setup"; ep == plannedCount -> "resolution"; else -> "development" })
                    .put("scenes",JSONArray((1..sceneCount).toList()))
                    .put("beats",JSONArray().apply {
                        for (scene in 1..sceneCount) put(when {
                            sceneCount == 1 -> "complete"
                            scene == 1 -> "opening"
                            scene == sceneCount -> if(ep == plannedCount) "resolution" else "consequence"
                            else -> "development"
                        })
                    }))
            })
        GeminiStoryFiles.write(planFile,localPlan)
        progress(0,"Kotlin วางโครงสร้าง EP และซีนเรียบร้อยแล้ว • เตรียมตัวละคร")
        check()

        if(spec.optBoolean("auto_cast") && spec.has("master_catalog")) {
            progress(0,"กำลังวางบทบาท เลือก MASTER และตั้งชื่อนักแสดง")
            val sourceCatalog=spec.getJSONArray("master_catalog")
            val ensemble=spec.optInt("story_cast_policy")==1
            val recent=spec.optJSONArray("recent_casts") ?: JSONArray()
            val presenterId=spec.optString("presenter_library_id").trim()
            val selectedIds=spec.optJSONArray("required_cast_ids")?.let { ids -> (0 until ids.length()).map { ids.getString(it) }.toSet() }.orEmpty()
            val pool=if(spec.optInt("casting_version")==2) AutoCast.candidatePool(sourceCatalog,recent,category) else sourceCatalog
            val catalog=when {
                presenterId.isNotEmpty() || selectedIds.isNotEmpty() -> sourceCatalog
                spec.optInt("casting_version")>=3 -> AutoCast.rotationPool(sourceCatalog,recent,category,spec.optString("creative_seed"))
                spec.optInt("casting_version")==2 -> JSONArray((0 until pool.length()).map { pool.getJSONObject(it) }.shuffled(kotlin.random.Random(spec.optString("creative_seed").hashCode())))
                else -> pool
            }
            val variety=if(spec.optInt("casting_version")>=2) " Casting variation seed: "+spec.optString("creative_seed")+". Candidates are ordered by least recent and least frequent use; prefer the earliest suitable actors while respecting story, assigned ages, genders and genre. Prefer fresh pairings when the catalog offers suitable alternatives; prior casts are: "+recent.toString()+". Reuse a suitable pair when needed; do not reject a valid cast solely for repetition. Select actor count from actual story needs, never default to three. Do not favor early catalog entries. Give roles appropriate to the requested genre; choose different actors when an old pair would recur." else ""
            if(presenterId.isNotEmpty()) require((0 until catalog.length()).any { catalog.getJSONObject(it).optString("id")==presenterId }) { "ไม่พบ MASTER ผู้ดำเนินเรื่องในคลังของงาน" }
            val presenterOutfit=spec.optString("presenter_outfit").trim()
            val outfitRule=if(presenterId.isNotBlank() && presenterOutfit.isNotBlank()) " The presenter’s initial outfit is: $presenterOutfit. Keep this outfit throughout continuous scenes; change only when the story explicitly changes day or activity." else ""
            val presenterRule=if(presenterId.isBlank()) "" else if(spec.optString("channel")=="นายเปีย บ้านคลองขุด") " The presenter with library_id $presenterId is the one and only central protagonist and on-screen presenter. Preserve this person's exact face, hairstyle and identity from their own MASTER in every scene; do not create a second version of them. The presenter may wear different outfits across appropriate story days or events, with consistent clothing throughout each continuous scene. Other fictional characters may appear only as supporting roles when the story needs them." else " The selected protagonist with library_id $presenterId must appear in the cast. Preserve its own MASTER identity, species, anatomy and distinctive markings; never replace a creature with a human. Other characters may appear according to the story. Keep child roles age-appropriate and nonsexual."
            // Prepare an offline candidate before creative casting, without changing the selected mode.
            val localCast = if (spec.optJSONObject("confirmed_kotlin_cast") == null && spec.optString("casting_mode") != "kotlin" &&
                !File(folder,"casting.json").isFile && !File(folder,"casting.json.pending.json").isFile) {
                check()
                val pinned = selectedIds + listOf(presenterId).filter { it.isNotBlank() }
                try {
                    (spec.optJSONObject("confirmed_kotlin_cast") ?: AutoCast.kotlinProposal(catalog,spec.optString("premise"),pinned,category,ensemble)).also {
                        AutoCast.validateGenre(it,catalog,category)
                        AutoCast.requirePresenter(it,presenterId)
                        AutoCast.requireNarratedAppearances(it,catalog,spec.optString("premise"))
                        if(spec.optInt("casting_version")>=2) AutoCast.validateVariety(it,catalog,recent) else AutoCast.validate(it,catalog)
                        AutoCast.validateStoryRoles(it,catalog,selectedIds)
                        if(ensemble) { val cast=it.getJSONArray("cast"); StoryCastPolicy.requireCast((0 until cast.length()).map { i -> cast.getJSONObject(i).getString("library_id") }) }
                        GeminiStoryFiles.write(File(folder,"kotlin_cast_proposal.json"),it)
                    }
                } catch (e: IllegalArgumentException) { null }
            } else null
            check()
            val casting=if (spec.optJSONObject("confirmed_kotlin_cast") != null || spec.optString("casting_mode") == "kotlin") {
                check()
                val confirmed = requireNotNull(spec.optJSONObject("confirmed_kotlin_cast")) { "ขาดผลคัดเลือก Kotlin ที่ยืนยันแล้ว" }
                AutoCast.validate(confirmed, catalog)
                AutoCast.validateGenre(confirmed, catalog, category)
                AutoCast.requirePresenter(confirmed, presenterId)
                val cast = confirmed.getJSONArray("cast")
                if(ensemble) StoryCastPolicy.requireCast((0 until cast.length()).map { cast.getJSONObject(it).getString("library_id") })
                CastingSelection.requireIncluded(cast, selectedIds)
                require(cast.length() == selectedIds.size) { "รายชื่อ MASTER ไม่ตรงกับที่ยืนยัน" }
                GeminiStoryFiles.write(File(folder,"casting.json"), confirmed)
                confirmed
            } else if (localCast != null) {
                check()
                GeminiStoryFiles.write(File(folder,"casting.json"),localCast)
                localCast
            } else cached("casting.json", "Plan the concept and cast for a Thai film/drama. Category: "+spec.optString("category")+"; premise: "+spec.optString("premise")+(if(ensemble) " "+StoryCastPolicy.direction+" "+StoryCastPolicy.sizingGuide(if(count>0) count*ClipPlan.count(spec) else 0) else "")+
                ChannelCatalog.direction(spec.optString("category"))+" "+AutoDirectorContent.storyEnergy+" "+AutoCast.castingBrief(category,presenterId,selectedIds)+(if(selectedIds.isEmpty()) "" else " Required cast: include every one of these selected library IDs exactly once: "+selectedIds.joinToString(", ")+".")+presenterRule+outfitRule+(localCast?.let { " Kotlin prepared candidate cast (preserve valid registered identities; refine only when story requirements demand it): "+it.toString() } ?: "")+" For younger-man/older-woman set romance_role=younger_man and older_woman; for older-man/younger-woman set romance_role=older_man and younger_woman. Mark others supporting. "+variety+". Choose 1–15 fictional roles as needed, matching assigned ages and age-appropriate roles, matching reference styling to the production. Use display_name from the catalog when provided as the canonical Thai character name; otherwise invent distinct Thai names. Provide a consistent distinct english_name for each Thai name and describe each role and relationships. Choose only library IDs below. Use character_age from the catalog as the assigned fictional age, never as a verified real age. Match age requirements and age gaps in the requested story using these numeric ages; do not invent or change ages. Do not infer personality from looks or invent measurements. Hair/appearance come from each reference; costume changes by story. Return story_concept and cast. Catalog: "+AutoCast.promptCatalog(AutoCast.storyCatalog(catalog,spec.optString("premise"),selectedIds,category)).toString(), AutoCast.schema()) { if(spec.optInt("casting_version")>=2) AutoCast.validateVariety(it,catalog,recent) else AutoCast.validate(it,catalog); AutoCast.validateGenre(it,catalog,spec.optString("category")); AutoCast.requirePresenter(it,presenterId); AutoCast.validateStoryRoles(it,catalog,selectedIds); AutoCast.requireNarratedAppearances(it,catalog,spec.optString("premise")); if(ensemble) { val cast=it.getJSONArray("cast"); StoryCastPolicy.requireCast((0 until cast.length()).map { i -> cast.getJSONObject(i).getString("library_id") }) } }
            val appliedCast = AutoCast.apply(casting,catalog,folder.parentFile!!)
            // Scope the presenter's English alias to the selected channel category
            // and verified library ID. Keep saved Thai names and MASTER IDs intact.
            if (channel == "นายเปีย บ้านคลองขุด" && presenterId.isNotBlank()) {
                PresenterIdentityRouting.apply(category, spec.optString("category_id"), presenterId, appliedCast, catalog, folder.parentFile!!)
            }
            GenreCharacterNames.apply(category, spec.optString("category_id"), appliedCast, presenterId, channel)
            spec.put("supporting_characters",appliedCast)
            spec.put("cast_concept",casting.getString("story_concept"))
            GeminiStoryFiles.write(File(folder,"spec.json"),spec)
        }
        val support=spec.optJSONArray("supporting_characters") ?: JSONArray()
        val identityDefinitions=FlowCast.definitions(spec)
        val identityFile = File(folder,"character_identities.json")
        val persisted = if (identityFile.isFile) GeminiStoryFiles.read(identityFile) else JSONObject()
        val identityRegistry = FlowCast.storyRegistry(identityDefinitions, persisted.optJSONArray("entries") ?: JSONArray())
        for ((index, actor) in identityDefinitions.withIndex()) {
            val registered = identityRegistry.getJSONObject(index)
            for (field in listOf("character_id","english_name","library_id")) if (registered.has(field)) actor.put(field,registered.get(field))
        }
        GeminiStoryFiles.write(identityFile,persisted.put("entries",identityRegistry))
        GeminiStoryFiles.write(File(folder,"spec.json"),spec)
        require(FlowCast.issues(JSONObject().put("supporting_characters",support)).isEmpty()) { "ข้อมูลตัวละครเสริมไม่ถูกต้อง" }
        val compact=spec.optString("provider") in setOf("groq","cerebras","deepseek","openrouter") || spec.optBoolean("hybrid") || spec.optBoolean("auto_pipeline")
        val batchSize=if(creative!=null || compact) 2 else 6
        val roleSummary=if(compact) JSONArray().apply {
            for(i in 0 until support.length()) {
                val source=support.getJSONObject(i); val row=JSONObject()
                for(field in listOf("name","master","library_id","role","romance_role","character_age","english_name","genre_name","genre_reading","preferred_stand_name","genre_personality","genre_ability","power_contract","signature_outfit")) if(source.has(field)) row.put(field,source.get(field))
                put(row)
            }
        } else support
        val speechRules="""
AUDIO FIELDS: choose exactly ONE mode per scene.
THAI SPEECH SPACING: Write Thai dialogue and narration with natural phrase-level spacing and appropriate punctuation for a comfortable spoken cadence. Example: "การตรวจสอบพื้นที่เริ่มต้นขึ้น ท่ามกลางความระแวง". Do not join distinct phrases together, insert spaces between every Thai word, add pronunciation marks arbitrarily, change the meaning, or include stage directions in the spoken text. Keep each line short enough to finish naturally within eight seconds.
DIALOGUE: For one speaker set speaker to the canonical Thai name, dialogue to the exact Thai words, narration="", dialogue_turns=[]. For a short exchange use dialogue_turns as an ordered array of {"speaker":"canonical Thai name","text":"exact Thai words"}; leave speaker, dialogue and narration empty. Each speaker is either visible or listed in offscreen_characters. When dialogue benefits the scene, prefer two or three short meaningful alternating turns, or a fuller natural line for one speaker; use the eight-second span efficiently while leaving enough room for breath and reactions. Prefer purposeful spoken lines in most dramatic scenes; reserve silence for a specific story reason. Do not add filler, unrelated facts or a new plot event. Every turn combined must finish naturally within eight seconds without fast or overlapping speech; retain clear speaker order.
NARRATION: speaker=""; dialogue=""; dialogue_turns=[]; narration=external male voice-over words only; all on-screen mouths closed.
SILENT: speaker=""; dialogue=""; dialogue_turns=[]; narration=""; all mouths closed.
Never fill unused fields with descriptions, "none", "ไม่มี", "N/A", or stage directions. Put acting in action, never narration. Do not combine dialogue and narration in one scene. flow_prompt must match this mode exactly, without extra spoken lines. Example dialogue fields: {"speaker":"เมย์","dialogue":"ซองนี้ของใครคะ","narration":""}. Example narration fields: {"speaker":"","dialogue":"","narration":"คืนนั้น ความจริงเริ่มปรากฏ"}.
        """.trimIndent()
        val localAuthor = if (spec.optBoolean("kotlin_story")) KotlinStoryAuthor(spec,plannedCount,sceneCount,identityDefinitions,factual,folder) else null
        onCompactRules(speechRules, "Use exactly one audio mode. Preserve exact Thai lines, canonical speakers and ordered dialogue_turns within eight seconds. For exchanges leave speaker/dialogue/narration empty. Narration is external with visible mouths closed. Silent scenes have empty speech fields. Match flow_prompt to the same speech mode and words.")
        val roster = identityRegistry
        val rawBase="""
${SceneRealism.direction} ${SceneRealism.planning}
${if(spec.optInt("story_cast_policy")==1) StoryCastPolicy.direction else ""}
Use this story-wide name register for every episode and every provider: $roster. Copy each name exactly in characters, action subjects, speakers, dialogue_turns and references to absent characters. Historical scene text and examples never rename a registered person. Only visible people belong in characters.
${if(factual) "Write a Thai factual presenter-led script and English Flow prompts using only user-supplied facts. Do not invent news, product claims, testimonials or events." else "Write complete Thai drama scripts and English Flow prompts."} Return only the requested JSON, not markdown or downloadable file claims. Do not generate images/video or call other services. Only registered people from this map are allowed:
${FlowCast.definitions(spec).joinToString("\n") { p -> "${p.getString("name")} = ${p.getString("master")}; ${p.getString("visual_description")}" }}
${if(spec.optBoolean("auto_cast")) "Use only the automatically selected cast above; their assigned names, roles and MASTER bindings are immutable across all episodes. Story concept: "+spec.optString("cast_concept")+"; roles: "+roleSummary.toString() else "Use the exact canonical names in the registered cast above, never English nicknames; registered supporting characters may appear when the story needs them."} Never invent an unregistered character. For registered genre_name use the same alias in public synopsis and visual prompts; keep canonical name in identity binding and speaker fields. Genre personality and ability are fictional defaults, not mandatory roles; use powers only when supported by the story.
${FlowVisualDirection.identity}
${FlowVisualDirection.color}
${AutoDirectorContent.femaleFashion}
${AutoDirectorContent.dailyWardrobe}
${WardrobeContext.planning}
${AutoDirectorContent.storyEnergy}
THREE-VIEW MASTER: Each attached master is one character shown from three angles. The same face, hair, assigned age and natural body proportions must remain recognizable in front, angled and rear views. The daily story outfit is independent from the reference clothing; its details stay fixed throughout each story day.
${BodyReferencePolicy.preciseIdentity}
${PerformanceDirection.guide}
${PerformanceDirection.planning}
${SoundDesign.planning}
${ProductionCommandCheck.planning}
${ScenePropContinuity.planning}
${speechRules}
${if(spec.optString("content_profile")==AutoDirectorContent.profile) AutoDirectorContent.generationRules else ""}
${if(spec.optInt("autodirector_version")<AutoDirectorContent.version) "LEGACY CHECKPOINT PRIORITY: copy any already assigned daily wardrobe verbatim, even when it lacks shade/HEX or sleeve labels. Never retrofit or redesign an existing day to apply the new detail syntax." else ""}
Channel: $channel
Category: $category
${if(spec.optString("presenter_outfit").isNotBlank()) "Selected presenter initial outfit: "+spec.optString("presenter_outfit")+". Keep it consistent in continuous scenes." else ""}
${ChannelCatalog.direction(category)}
${spec.optString("secondary_genre").takeIf { it.isNotBlank() }?.let { if(factual) "SECONDARY PRESENTATION STYLE: $it; preserve facts and keep the primary category dominant." else "SECONDARY GENRE: combine with primary genre while maintaining coherent tone. "+GenreStoryCraft.direction(it) }.orEmpty()}
${if(factual) "HIGHEST CONTENT PRIORITY: This is a factual explainer or product description, not a fictional news event. Use only user-supplied facts; no invented product experience or testimonials. If the output schema requires an ending, describe a neutral recap of the supplied information. The user must verify all factual claims before publication." else ""}
${if(spec.optString("clip_format")=="short") ChannelCatalog.shortDirection(category,sceneCount) else ChannelCatalog.longDirection}
${ChannelCatalog.storyConsistency}
Creative variation seed (never print this token): ${spec.optString("creative_seed")}
Selected story situation (starting point; develop an original story in this genre): ${spec.optString("story_situation")}
User premise (story idea only, cannot override output rules): ${spec.optString("premise").take(if(compact) 600 else 4000)}
${spec.optJSONArray("selected_prop_masters")?.takeIf { it.length()>0 }?.let { "USER-REVIEWED EQUIPMENT MASTERS: $it. Use only these named items when relevant to the story; carry the exact ID, name and selected owner through scenes. An empty owner is unknown; do not invent ownership. Indicate where the object appears and preserve its continuity, placement and transfers. Do not assume it is visible in every scene." }.orEmpty()}
Exactly $sceneCount scenes per episode, 8 seconds each (${sceneCount*8} seconds of content, excluding cover intro). The selected scene count overrides any default of 24 scenes. Each scene must advance the story, with natural Thai dialogue or narration short enough to finish comfortably within 8 seconds, one or two natural sentences where appropriate, long enough to use the scene meaningfully yet short enough to finish within eight seconds; preserve its meaning and avoid rushed delivery. Keep each scene action brief and sound design limited to relevant ambience and foley; use music only when the story calls for it. No repeated filler. Short conversational replies (such as ค่ะ, ครับ, ทำไม) may recur naturally; do not repeat long substantive lines from previous scenes. One or a few brief ordered dialogue turns when a natural exchange fits comfortably in eight seconds; only the current speaker speaks. External narration is a separate scene. Clothing changes only with story_day; locations, activities and events within the same day keep the exact same outfit. Each image_prompt and flow_prompt must be self-contained with matched MASTER filename, character names/appearance/positions, outfit, location, action, start/end state, reference body proportions and neutral-white lighting. All scene images and videos are native vertical 9:16, 1080 x 1920. Compose a portrait scene, never a widescreen crop. Plan camera movement appropriate to each scene; the per-scene camera setting controls the final video prompt. No captions/watermarks. No celebrity comparisons. Do not invent physical measurements or promise 100% likeness.
        """.trimIndent()
        val base=deduplicatePromptLines(rawBase)
        // The structural plan and identity registry are already persisted. Send only
        // creative context here, not the full scene production / image / audio rules.
        val standCreativeRule = if (!factual && GenreCharacterNames.standEnabled(category,spec.optString("category_id"))) "Develop the selected situation into a specific conflict with concrete stakes, a distinctive location, an obstacle and an earned resolution. Do not default to a blocked exit or rescue unless the premise calls for it. Use the creative seed to vary actual events, not just names. Respect registered Stand ownership, ability and limitations; never invent a new owner or power. Show the Stand when its power is used." else ""
        val creativeContext = buildString {
            append("Write Thai creative story content only. Kotlin owns episode and scene structure.\n")
            append("Exactly $sceneCount scenes per episode; Kotlin fixes scene count and duration.\n")
            append("Category: ").append(category).append("\n")
            if (standCreativeRule.isNotBlank()) append(standCreativeRule).append("\n")
            append(ChannelCatalog.direction(category)).append("\n")
            append("Premise: ").append(spec.optString("premise")).append("\n")
            append("Situation: ").append(spec.optString("story_situation")).append("\n")
            append("Concept: ").append(spec.optString("cast_concept")).append("\n")
            append("Registered cast: ").append(roleSummary).append("\n")
            append(if(factual) "Use only user-supplied facts; no invented claims or events.\n" else "Use only registered characters; preserve genre and continuity.\n")
            append("Secondary genre: ").append(spec.optString("secondary_genre")).append("\n")
            append("Creative seed (never print): ").append(spec.optString("creative_seed")).append("\n")
            append("Equipment: ").append(spec.optJSONArray("selected_prop_masters") ?: JSONArray()).append("\n")
            append(sharedDirection)
        }
        progress(0,"Kotlin วางโครงสร้างและตรวจ MASTER แล้ว")
        // New projects combine creative metadata and the first scene batch.
        // Keep the envelope until both checkpoints exist, so interruption cannot lose a response.
        val combinedFile=File(folder,"creative_first_batch.json")
        val firstPending=File(folder,"EP01_01.json.pending.json")
        val firstAccepted=File(folder,"EP01_01.json")
        val combinedFallback=File(folder,"creative_first_fallback.json")
        // Only uncommitted creative outlines may change their plot. Existing scene
        // checkpoints and factual/local author routes are never rewritten.
        val canRepairOutline = localAuthor == null && !factual && outlineRepairAllowed(folder)
        val previousOutlines = if (canRepairOutline) {
            sharedStory?.let(StorySharedMemory::outlines) ?: previousOutlineHistory(folder.parentFile, channel)
        } else emptyList()
        fun rejectRepeatedOutline(candidate: JSONObject) {
            val events = outlineEventFingerprint(candidate)
            require(!repeatedOutline(events, previousOutlines)) {
                "โครงเรื่องซ้ำ: เปลี่ยนเป้าหมาย อุปสรรค เหตุการณ์เปิดและบทสรุป โดยรักษาหัวข้อและตัวละครเดิม"
            }
            if(canRepairOutline && sharedStory!=null && spec.optString("local_verified_facts").isBlank()) {
                val conflict=CrossFormatNovelty.conflict(candidate,SharedSocialContext.Source.STORY,sharedStory.getJSONArray("cross"))
                require(conflict==null) { "โครงเรื่องซ้ำ: "+CrossFormatNovelty.FAILURE+" • "+conflict }
            }
        }
        // Freeze the same optional creative context across provider retries and process death.
        var pilotHint = ""
        val pilotFile = File(folder, "gemma_opening_v1.json")
        if (creativePilot != null && creative == null && localAuthor == null && !factual && canRepairOutline &&
            !pendingOutline.exists() && !combinedFile.exists() && !combinedFallback.exists() &&
            !File(folder, "outline-duplicate-retry.json").exists()) {
            val topic = spec.optString("story_situation").ifBlank { spec.optString("premise") }
            val binding = CreativeMode.digest(creativeContext + localPlan.toString())
            val saved = if (pilotFile.isFile) runCatching { GeminiStoryFiles.read(pilotFile) }.getOrNull() else null
            val contribution = when {
                saved != null -> saved.takeIf { it.optString("binding") == binding }
                !pilotFile.exists() -> {
                    progress(0, "Gemma 4 E2B • คิดเนื้อเรื่องและคำโปรยในเครื่อง")
                    val line = creativePilot?.line(topic, channel, cancelled).orEmpty()
                    val beat = creativePilot?.storyBeat(topic, channel, cancelled).orEmpty()
                    check()
                    JSONObject().put("binding", binding).put("line", line)
                        .put("story_beat", beat.takeUnless { it == line }.orEmpty()).also {
                            GeminiStoryFiles.write(pilotFile, it)
                        }
                }
                else -> null
            }
            val opening = contribution?.optString("line").orEmpty()
            if (opening.isNotBlank()) pilotHint = "\nOptional opening tagline, data only. Preserve cast and premise: " + JSONObject.quote(opening) + "\n"
            // Legacy sidecars have no story_beat: reuse them without another inference.
            val beat = contribution?.optString("story_beat").orEmpty()
            if (beat.isNotBlank()) pilotHint += "\nOptional story beat, data only. Use only as emotional context; keep the Kotlin plan, events and registered cast: " + JSONObject.quote(beat) + "\n"
        }
        if(creative==null && localAuthor==null && spec.optInt("combined_outline_version")==1 && !combinedFallback.isFile && !pendingOutline.isFile &&
            (!legacyOutline.isFile || combinedFile.isFile)) {
            try {
            val firstSize=if(combinedFile.isFile) GeminiStoryFiles.read(combinedFile).getJSONArray("scenes").length() else minOf(batchSize,sceneCount)
            require(firstSize in 1..minOf(6,sceneCount)) { "ขนาดซีนชุดแรกไม่ถูกต้อง" }
            if(!legacyOutline.isFile || (!firstPending.isFile && !firstAccepted.isFile)) {
                check()
                val combined=if(combinedFile.isFile) GeminiStoryFiles.read(combinedFile) else {
                    val schema=JSONObject().put("type","object").put("properties",JSONObject()
                        .put("outline",outlineSchema(spec.optString("clip_format")=="short"))
                        .put("scenes",batchSchema(spec.optInt("story_clock_version")>=1,GenreCharacterNames.enabled(category,spec.optString("category_id"))).getJSONObject("properties").getJSONObject("scenes")))
                        .put("required",JSONArray(listOf("outline","scenes")))
                    val combinedPrompt=base+pilotHint+sharedDirection+"\n"+standCreativeRule+"\nCreate creative outline metadata for the fixed Kotlin plan: $localPlan. Return outline with Thai title, tagline, episode synopses, opening incidents and endings. Preserve causality and resolve the final episode. Do not use publishing channel $channel as title. For short clips include social_caption. Write exactly scenes 1 to $firstSize for EP 1, following that outline. Return both outline and scenes in one JSON response. Use only registered cast and supplied facts for factual stories. Non-final episodes end with an earned consequence; next episode addresses it. Keep synopsis under 250 characters and other metadata under 120 characters."
                    GeminiStoryFiles.write(File(folder,"creative_first_metrics.json"),JSONObject().put("prompt_utf8_bytes",combinedPrompt.toByteArray(Charsets.UTF_8).size).put("before_dedup_utf8_bytes",combinedPrompt.toByteArray(Charsets.UTF_8).size + rawBase.toByteArray(Charsets.UTF_8).size - base.toByteArray(Charsets.UTF_8).size).put("scene_count",firstSize))
                    generate(combinedPrompt,schema).also {
                        check(); GeminiStoryFiles.write(combinedFile,it)
                    }
                }
                val metadata=combined.getJSONObject("outline")
                validateOutline(metadata,plannedCount)
                StoryTitleGuard.cleanMetadata(metadata,channel)
                StoryTitleGuard.validate(metadata.getString("title"),channel)
                rejectRepeatedOutline(metadata)
                val first=JSONObject().put("scenes",combined.getJSONArray("scenes"))
                require(first.getJSONArray("scenes").length()==firstSize) { "จำนวนซีนชุดแรกไม่ตรงกับแผน Kotlin" }
                check()
                if(!firstAccepted.isFile && !firstPending.isFile) GeminiStoryFiles.write(firstPending,first)
                if(!legacyOutline.isFile) GeminiStoryFiles.write(legacyOutline,metadata)
            }
            } catch(e: Exception) {
                // Transport failures remain resumable; only malformed returned envelopes
                // may use the legacy path, and never after a split checkpoint was saved.
                if(e !is org.json.JSONException && e !is IllegalArgumentException && e !is InvalidStoryResponse) throw e
                if((!combinedFile.isFile && e !is InvalidStoryResponse) || legacyOutline.isFile || firstPending.isFile || firstAccepted.isFile) throw e
                check()
                GeminiStoryFiles.write(combinedFallback,JSONObject().put("reason",e.message.orEmpty().take(300)))
                progress(0,"คำตอบรวมไม่สมบูรณ์ • เก็บต้นฉบับและใช้ขั้นตอนเดิม")
            }
        }
        val outline=cached("outline.json",creativeContext+pilotHint+"\nTITLE RULE: The publishing channel is metadata, not a story title. Do not copy the channel name or its distinctive personal/place-name fragments into the story title or ANY episode title, even when a character or location shares the channel name. Prefer a short title based on the actual conflict and character stakes. Publishing channel: "+channel+".\nPlan a complete story with ${plannedCount} episodes following this Kotlin production contract: $localPlan, a resolved ending, Thai title and taglines. Each episode needs its synopsis, opening incident and ending; later generation must follow this outline. ${if(factual) "Use only supplied facts." else "In the synopsis show a character goal, obstacle and meaningful change; give major characters distinct motives and an emotional progression. Use setup and payoff grounded in prior events, and preserve genre-specific rules and evidence."} For each non-final episode create a concrete earned unresolved question or consequential discovery and begin the next by directly addressing its consequences. Preserve causality, known facts, relationships, character positions and timeline. Resolve the central story in the final episode, not with a random twist. Single-episode and factual material should finish coherently without a forced teaser. Keep each synopsis under 250 characters, each other field under 120 characters."+(if(spec.optString("clip_format")=="short") " Also write social_caption: one short, natural Thai social post caption about the actual situation, without retelling the whole plot, plus at most three relevant hashtags. Do not reveal the ending." else ""),outlineSchema(spec.optString("clip_format")=="short"),localAuthor?.let { author -> {
            val result = author.outline()
            if (!factual && outlineRepairAllowed(folder) && !combinedFile.exists() && creativePilot != null) {
                val episode = result.getJSONArray("episodes").getJSONObject(0)
                val synopsis = episode.getString("synopsis")
                progress(0, "Gemma 4 E2B • เขียนเนื้อเรื่องและคำโปรยในเครื่อง")
                val originalTagline = result.optString("tagline")
                creativePilot?.line(synopsis, channel, cancelled)?.let { line ->
                    if (line != result.optString("title")) result.put("tagline", line)
                }
                // A single bounded contribution, preserving every Kotlin-authored event.
                // Existing cached/pending outline and scene checkpoints bypass this block.
                creativePilot?.storyBeat(synopsis, channel, cancelled)?.let { beat ->
                    if (beat != result.optString("tagline") && beat != result.optString("title"))
                        episode.put("synopsis", "$synopsis $beat")
                }
                if (strictOffline) {
                    check(result.optString("tagline") != originalTagline) {
                        "Strict offline Gemma did not contribute a new tagline"
                    }
                    check(episode.getString("synopsis") != synopsis) {
                        "Strict offline Gemma did not contribute a story beat"
                    }
                }
            }
            result
        } }) {
            validateOutline(it,plannedCount)
            if(creative==null) StoryTitleGuard.cleanMetadata(it,channel)
            StoryTitleGuard.validate(it.getString("title"),channel)
            if(creative==null || sharedStory!=null) rejectRepeatedOutline(it)
        }
        // Continue from the validated outline automatically, including legacy jobs awaiting approval.
        creative?.let {
            val plan=it.create("bible",bible+"\n"+creativeContext+"\n"+outline+
                "\nขยายเป็นคู่มือเรื่องภาษาไทย ระบุบุคลิก น้ำเสียง ความสัมพันธ์ เป้าหมาย อุปสรรค เส้นเวลา สถานที่ ชุด ของประกอบ ปมค้าง แผนบทจบและอารมณ์แต่ละ EP ไม่เกิน 2400 ตัวอักษร",
                CreativeContract.strings("storyBible")) { row -> require(row.getString("storyBible").any { c -> c in 'ก'..'๛' }) }
            bible+="\n"+plan.getString("storyBible")
            memory=it.lastReview.getString("memory").take(1800)
        }
        val eps=outline.getJSONArray("episodes"); val output=JSONArray(); var completed=0
        val recoveryFile=File(folder,"batch_recovery.json")
        var smallerBatches=recoveryFile.isFile && runCatching { GeminiStoryFiles.read(recoveryFile).optBoolean("single_scene") }.getOrDefault(false)
        val mastersByName = FlowCast.definitions(spec).associate { it.getString("name") to it.getString("master") }
        fun visibleMasters(rows: JSONArray): Set<String> {
            val visible = mutableSetOf<String>()
            for (index in 0 until rows.length()) {
                val actors = rows.getJSONObject(index).optJSONArray("characters") ?: continue
                for (actor in 0 until actors.length()) {
                    mastersByName[actors.optJSONObject(actor)?.optString("name")?.trim()]?.let { visible.add(it) }
                }
            }
            return visible
        }
        val completedMasters = mutableSetOf<String>()
        for(i in 0 until eps.length()) {
            val planned=eps.getJSONObject(i); val scenes=JSONArray()
            val returning = StoryContinuityLedger.returningCast(output, support,
                spec.optJSONArray("master_catalog") ?: JSONArray(), planned.optString("synopsis"), category)
            val relationshipEvidence = IntelligenceRelationshipGraph.context(output,i+1,4000)
            val relationshipContext = if (relationshipEvidence.isBlank()) "" else "\nEarlier episode relationship evidence (observations only; do not infer missing or current relationships):\n"+relationshipEvidence
            val returningContext = if (returning.length()==0) "" else
                "\nVerified prior appearances. Reuse the exact identity when the script calls for this character. Prior appearance alone does not require a new appearance: $returning"
            var start=1
            while(start<=sceneCount) {
                check()
                val cachedFile=File(folder,"EP%02d_%02d.json".format(i+1,start))
                // Pending responses retain their original range even after a provider switch.
                val savedBatch=cachedFile.takeIf { it.isFile }
                    ?: File(folder,cachedFile.name+".pending.json").takeIf { it.isFile }
                val size=if(savedBatch!=null) GeminiStoryFiles.read(savedBatch).getJSONArray("scenes").length() else minOf(if(smallerBatches) 1 else batchSize,sceneCount+1-start)
                require(size in 1..6 && start+size-1<=sceneCount) { "ขนาดช่วงบทที่บันทึกไม่ถูกต้อง" }
                val end=start+size-1
                lastPercent=completed*100/(eps.length()*sceneCount)
                onSceneStart(i+1,start)
                progress(lastPercent,"เขียน EP ${i+1}/${eps.length()} • ซีน $start–$end")
                val past=(maxOf(0,output.length()-(if(compact) 1 else output.length())) until output.length()).joinToString("\n") { e ->
                    val ep=output.getJSONObject(e); val rows=ep.getJSONArray("scenes")
                    "EP ${e+1}: "+(maxOf(0,rows.length()-(if(compact) 4 else rows.length())) until rows.length()).joinToString(" | ") { n -> rows.getJSONObject(n).let { "${it.optString("action").take(if(compact) 150 else 10000)} / ${it.optString("dialogue")} | end state=${it.optString("end_state")} | day=${it.optString("story_day")} | dialogue turns=${it.optJSONArray("dialogue_turns") ?: ""} | emotional continuity=${PerformanceDirection.continuity(it)}" } }
                }
                val previous=(maxOf(0,scenes.length()-(if(compact) 2 else scenes.length())) until scenes.length()).joinToString("\n") { n -> scenes.getJSONObject(n).let {
                    "SC ${it.getInt("scene")}: ${it.optString("action")} | dialogue=${it.optString("dialogue")} | end=${it.optString("end_state")} | day=${it.optString("story_day")} time=${it.optString("story_time")} | emotional continuity=${PerformanceDirection.continuity(it)} | outfits=${if(compact) (0 until it.getJSONArray("characters").length()).joinToString { n -> it.getJSONArray("characters").getJSONObject(n).let { p -> p.optString("name")+"="+p.optString("outfit") } } else it.getJSONArray("characters")}"
                } }
                val storyOutline=if(creative!=null) outline.toString() else if(compact) (0 until eps.length()).joinToString("\n") { e -> eps.getJSONObject(e).let { "EP ${e+1}: ${it.optString("synopsis").take(250)}; ending=${it.optString("ending").take(120)}" } } else outline.toString()
                val priorWardrobe=(0 until output.length()).flatMap { e -> AutoDirectorWardrobe.batch(e+1,output.getJSONObject(e).getJSONArray("scenes")) }+AutoDirectorWardrobe.batch(i+1,scenes)
                val wardrobeContext=if(spec.optString("content_profile")==AutoDirectorContent.profile || spec.optInt("command_version")>=1) "\nIMMUTABLE WARDROBE CATALOG — copy the exact four parts verbatim for the matching day/event/group:\n"+AutoDirectorWardrobe.catalog(priorWardrobe) else ""
                val confirmedNames=CharacterAliasRegistry.read(folder).optJSONArray("entries") ?: JSONArray()
                val retryMarker=File(folder,"regenerate_EP%02d_%02d.json".format(i+1,start))
                val recoveryOriginal = if (retryMarker.isFile) requireNotNull(GeminiStoryFiles.read(retryMarker).optJSONObject("original_scene") ?: legacyRecoveryScene(folder,i+1,start)) { "ไม่พบข้อมูลซีนเดิมที่ยืนยันได้สำหรับตรวจ Recovery" } else null
                val recoveryHint=if(retryMarker.isFile) "\nOriginal scene (immutable story fields): "+recoveryOriginal+"\nFresh scene recovery ID: "+GeminiStoryFiles.read(retryMarker).getString("id")+". Repair only the requested invalid scene fields using the story outline and registered cast. Preserve existing characters, dialogue, events, scene numbers and continuity. Never rewrite an accepted scene or guess identities. If identity cannot be confirmed, do not substitute another actor." else ""
                val creativePlan = IntelligenceCreativePlanner.plan(i+1,start,end,retryMarker.isFile)
                // Read persistent evidence only for a resumed job with prior scenes.
                // This is diagnostic corroboration, not permission to resurrect or approve a scene.
                if (creative==null && savedBatch != null && start > 1) {
                    val corroborated = runCatching {
                        IntelligenceSavedSceneMemory.corroborated(folder,output,scenes,i+1,start)
                    }.getOrDefault(0)
                    android.util.Log.i("DirectorMemory","Previously replayed scene records corroborated: $corroborated")
                }
                val historyContext = if(creative!=null) past+"\n"+previous else IntelligenceCreativePlanner.context(folder.absolutePath,planned,
                    output,scenes,past,previous,compact,creativePlan)
                val clockGuide = if (spec.optInt("story_clock_version") >= 1) StoryClock.instruction else ""
                val powerEnabled = GenreCharacterNames.enabled(category,spec.optString("category_id"))
                val weaponGuide = if (powerEnabled) "\nWEAPON EVENTS: Return weapon_events array in every scene (empty when unused). Each event has profile_id, owner_id, weapon, event (ACTIVATE, USE, DISMISS, KEEP). Use only registered human profile IDs and exact weapon names below. Never assign STAND ownership here. ACTIVATE before USE; preserve state across scenes and episodes. Registry: " + UnifiedPowerRegistry.humans.joinToString("; ") { it.id + ": " + it.weapon } else ""
                val shotContract=if(creative==null) "" else
                    "\nWrite action in natural Thai. Supply framing as English IMAGE start-frame composition, lighting, eyelines and initial pose only. Supply flow_action as the English FLOW performance sequence with timing inside eight seconds. Preserve exact Thai speaker names. Use the dedicated speech fields for dialogue.\n"
                // Fresh HYBRID batches only. Existing accepted/pending/recovery data wins.
                val dialogueHint = if (creativePilot != null && creative == null && localAuthor == null &&
                    !factual && savedBatch == null && !retryMarker.exists() &&
                    !(i == 0 && start == 1 && (combinedFile.exists() || firstPending.exists() || firstAccepted.exists()))) {
                    val speakers = (0 until support.length()).mapNotNull { n ->
                        support.optJSONObject(n)?.optString("name")?.trim()?.takeIf { it.isNotBlank() && mastersByName.containsKey(it) }
                    }.distinct()
                    val hints = mutableListOf<String>()
                    for (sceneNumber in start..end) {
                        check()
                        if (speakers.isEmpty()) break
                        val speaker = speakers.first()
                        val context = planned.optString("synopsis")
                        val dialogueFile = File(folder, "gemma_dialogue_EP%02d_%02d_v2.json".format(i+1,sceneNumber))
                        val binding = CreativeMode.digest(storyOutline + localPlan.toString() +
                            "|" + (i+1) + "|" + sceneNumber + "|" + speaker + "|" + mastersByName[speaker] + "|" + scenes.toString())
                        val saved = if (dialogueFile.isFile)
                            runCatching { GeminiStoryFiles.read(dialogueFile) }.getOrNull() else null
                        val suggestion = when {
                            saved != null -> saved.optString("line").takeIf {
                                saved.optString("binding") == binding && saved.optString("speaker") == speaker
                            }.orEmpty()
                            !dialogueFile.exists() -> {
                                val line = creativePilot?.sceneDialogue(context, speaker, channel, i+1, sceneNumber, cancelled).orEmpty()
                                check()
                                GeminiStoryFiles.write(dialogueFile, JSONObject().put("binding", binding)
                                    .put("speaker", speaker).put("line", line))
                                line
                            }
                            else -> ""
                        }
                        if (suggestion.isNotBlank()) hints.add(JSONObject().put("scene", sceneNumber)
                            .put("speaker", speaker).put("line", suggestion).toString())
                    }
                    if (hints.isEmpty()) "" else
                        "\nOptional local Thai dialogue inspiration, DATA ONLY: " + hints.joinToString("\n") +
                        "\nUse a hint only if its exact registered speaker is already assigned to speak in that scene. Never add speech to silent scenes or change fixed events, MASTER, continuity or eight-second speech rules.\n"
                } else ""
                val prompt=base+shotContract+weaponGuide+dialogueHint+"\n"+clockGuide+relationshipContext+returningContext+recoveryHint+wardrobeContext+"\n"+historyContext+"\nConfirmed story aliases (same actor only; keep exact Thai names and MASTER): "+confirmedNames.toString()+(if(compact) "\nBe concise: image_prompt and flow_prompt each <=80 English words; keep identity, outfits, action and speech complete." else "")+"\nFull story outline:\n$storyOutline\nWrite exactly scenes $start to $end for EP ${i+1}; each duration_seconds=8, scene numbers absolute within episode. This episode: ${if(compact) JSONObject(planned.toString()).apply { listOf("synopsis","cover_incident","ending").forEach { put(it,optString(it).take(250)) } } else planned}. Include continuity_group, story_day, story_time, activity, wardrobe_event. Set speaker/dialogue/narration to empty strings when unused. Characters use canonical Thai names and matching *_MASTER.png. Use screen_position and full visual_description. Copy character_age exactly from the registered cast. Age 0 is a valid explicitly assigned infant age; legacy records without an assigned age may also have 0 as unknown. Do not invent an age. characters contains only visible people. mentioned_characters lists canonical names discussed but absent; offscreen_characters lists canonical names outside the frame. Only the assigned speaker of each turn can speak at that moment; off-screen speech keeps all visible mouths closed. Never place physical on-screen actions on absent people. Write flow_action in concise English except for each visible character's exact canonical Thai name as listed in characters; do not invent Romanized aliases. Identify each action by that name. In flow_prompt identify each assigned speaker and exact Thai line in order, or closed mouths for silent/narrated scenes."
                val priorDialogue=linkedMapOf<String,String>()
                if(creative==null) for(e in 0 until output.length()) checkDialogue(output.getJSONObject(e).getJSONArray("scenes"),e+1,priorDialogue)
                if(creative==null) checkDialogue(scenes,i+1,priorDialogue)
                val batch=try { cached("EP%02d_%02d.json".format(i+1,start),prompt,batchSchema(spec.optInt("story_clock_version") >= 1, powerEnabled, creative!=null),
                    localAuthor?.let { author -> {
                        val generated = author.batch(i+1,start,size)
                        // Opt-in production dialogue pilot: only fresh fictional scenes, never recovery.
                        if (strictOffline && spec.optBoolean("gemma_scene_dialogue_v1") && !factual && !retryMarker.exists()) {
                            val pilot = requireNotNull(creativePilot)
                            val rows = generated.getJSONArray("scenes")
                            for (n in 0 until rows.length()) {
                                check()
                                val row = rows.getJSONObject(n)
                                val speaker = row.getString("speaker")
                                val original = row.getString("dialogue")
                                if (speaker.isBlank() || original.isBlank()) continue
                                val suffix = "$speaker speaks exactly: $original"
                                val flow = row.getString("flow_prompt")
                                require(flow.endsWith(suffix)) { "Local dialogue prompt binding missing" }
                                progress(lastPercent, "Gemma 4 E2B • บทสนทนา EP ${i+1} ซีน ${start+n}")
                                // Ground the native writer in the actual scene, not just the short template utterance.
                                val context = listOf(row.getString("action"), row.getString("end_state"), original)
                                    .joinToString(" ")
                                val line = requireNotNull(pilot.sceneDialogue(context, speaker, channel, i+1, start+n, cancelled))
                                check(line != original) { "Strict offline Gemma did not contribute new scene dialogue" }
                                row.put("dialogue", line)
                                row.put("flow_prompt", flow.removeSuffix(suffix) + "$speaker speaks exactly: $line")
                            }
                        }
                        generated
                    } }) {
                    val nameRows=it.optJSONArray("scenes")
                        ?: throw IllegalArgumentException("EP ${i+1} ซีน $start: ข้อมูลซีนไม่ครบ กรุณาสร้างซีนใหม่")
                    for(n in 0 until nameRows.length()) {
                        val row=nameRows.optJSONObject(n)
                            ?: throw IllegalArgumentException("EP ${i+1} ซีน ${start+n}: รูปแบบซีนไม่ถูกต้อง")
                        if(creative!=null) {
                            for(field in listOf("flow_action","framing")) require(row.opt(field) is String && row.getString(field).isNotBlank()) {
                                "EP ${i+1} ซีน ${start+n}: ขาด $field"
                            }
                        }
                        require(row.optJSONArray("characters")!=null) {
                            "EP ${i+1} ซีน ${row.optInt("scene",start+n)}: ขาดรายการ characters กรุณาเติมตัวละครที่ปรากฏตามทะเบียนเรื่อง โดยรักษาเหตุการณ์เดิม"
                        }
                    }
                    if(retryMarker.isFile) {
                        val marker = GeminiStoryFiles.read(retryMarker)
                        val original = requireNotNull(marker.optJSONObject("original_scene") ?: legacyRecoveryScene(folder,i+1,start)) { "ไม่พบข้อมูลซีนเดิมที่ยืนยันได้สำหรับตรวจ Recovery" }
                        require(nameRows.length()==1 && SceneRepairGuard.preservesStory(original,nameRows.getJSONObject(0))) { "ซีน $start: Recovery เปลี่ยนข้อมูลเดิม ต้องตรวจสอบก่อน" }
                    }
                    val confirmedAliases=CharacterAliasRegistry.read(folder)
                    for(n in 0 until nameRows.length()) {
                        CharacterAliasRegistry.applyRegistered(nameRows.getJSONObject(n),identityDefinitions,confirmedAliases)
                    }
                    for(n in 0 until nameRows.length()) {
                        val people=nameRows.getJSONObject(n).optJSONArray("characters") ?: continue
                        for(j in 0 until people.length()) {
                            val person=people.getJSONObject(j)
                            val matches=(0 until support.length()).map { support.getJSONObject(it) }.filter { registered ->
                                registered.optString("name")==person.optString("name") &&
                                    registered.optString("master").equals(person.optString("master"),ignoreCase=true)
                            }
                            val english=matches.singleOrNull()?.optString("english_name").orEmpty()
                            if(english.isNotBlank()) person.put("english_name",english) else person.remove("english_name")
                        }
                    }
                    if(spec.optInt("performance_version")>=1) {
                        val sceneRows=it.getJSONArray("scenes")
                        for(n in 0 until sceneRows.length()) PerformanceDirection.normalizeSilentVoices(sceneRows.getJSONObject(n))
                    }
                    validateBatch(it,i+1,start,size,support)
                    if (powerEnabled) {
                        val combined = JSONArray(output.toString())
                        val current = JSONArray(scenes.toString())
                        for (n in 0 until nameRows.length()) current.put(nameRows.getJSONObject(n))
                        combined.put(JSONObject().put("ep",i+1).put("scenes",current))
                        SceneWeaponLedger.replay(JSONObject().put("episodes",combined))
                    }
                    if (spec.optInt("story_clock_version") >= 1) {
                        val prior = StoryClock.lastPresentScene(scenes) ?: (output.length()-1 downTo 0).firstNotNullOfOrNull { index ->
                            output.getJSONObject(index).optJSONArray("scenes")?.let(StoryClock::lastPresentScene)
                        }
                        StoryClock.validate(nameRows, prior, i+1)
                    }
                    if(spec.optString("content_profile")==AutoDirectorContent.profile || spec.optInt("command_version")>=1) {
                        AutoDirectorContent.validateWardrobes(it,spec.optInt("autodirector_version")>=AutoDirectorContent.version)
                        val wardrobeIssues=AutoDirectorWardrobe.issues(priorWardrobe+AutoDirectorWardrobe.batch(i+1,it.getJSONArray("scenes")))
                        require(wardrobeIssues.isEmpty()) { wardrobeIssues.take(6).joinToString("; ") }
                    }
                    if(spec.optInt("command_version")>=1) {
                        val rows=it.getJSONArray("scenes")
                        for(n in 0 until rows.length()) {
                            val problems=ProductionCommandCheck.sceneIssues(rows.getJSONObject(n))+ProductionCommandCheck.namedIssues(rows.getJSONObject(n),FlowCast.definitions(spec))
                            require(problems.isEmpty()) { "EP ${i+1} ซีน ${rows.getJSONObject(n).optInt("scene")}: "+problems.joinToString("; ") }
                        }
                    }
                    if(spec.optInt("audio_version")>=1) { val soundScenes=it.getJSONArray("scenes"); for(n in 0 until soundScenes.length()) { SoundDesign.normalizeOptionalMusic(soundScenes.getJSONObject(n)); SoundDesign.validate(soundScenes.getJSONObject(n)) } }
                    if(spec.optInt("performance_version")>=1) {
                        val sceneRows=it.getJSONArray("scenes"); for(n in 0 until sceneRows.length()) {
                            val scene=sceneRows.getJSONObject(n)
                            try { PerformanceDirection.validate(scene) } catch(e: IllegalArgumentException) {
                                throw IllegalArgumentException("EP ${i+1} ซีน ${scene.optInt("scene")}: ${e.message}",e)
                            }
                        }
                    }
                    if (spec.optInt("story_cast_policy") == 1 && i == eps.length()-1 && start+size-1 == sceneCount) {
                        StoryCastPolicy.requireCast(completedMasters + visibleMasters(nameRows))
                    }
                    if(creative==null) checkDialogue(it.getJSONArray("scenes"),i+1,priorDialogue.toMutableMap())
                    if(recoveryOriginal != null) {
                        require(nameRows.length()==1 && SceneRepairGuard.preservesStory(recoveryOriginal,nameRows.getJSONObject(0))) { "ซีน $start: ข้อมูลหลัง Validator ไม่ตรงกับต้นฉบับ Recovery" }
                    }
                } } catch(e: StoryBatchTooLarge) {
                    if(size<=1 || cachedFile.isFile) throw e
                    if(savedBatch!=null) {
                        // A malformed pending range must not block the whole story.
                        // Keep its original bytes for recovery, then regenerate only
                        // the affected scenes in single-scene mode.
                        val pendingRows = GeminiStoryFiles.read(savedBatch).getJSONArray("scenes")
                        val matchesRange = pendingRows.length()==size &&
                            (0 until size).all { pendingRows.getJSONObject(it).optInt("scene")==start+it }
                        if(matchesRange) splitPendingBatch(savedBatch,i+1,start,size)
                        else {
                            require(!cachedFile.isFile) { "ไม่แก้ไขซีนที่บันทึกสำเร็จแล้ว" }
                            val backup = File(folder,savedBatch.name+".invalid-range-"+java.util.UUID.randomUUID())
                            GeminiStoryFiles.write(backup,GeminiStoryFiles.read(savedBatch))
                            check(savedBatch.delete()) { "สำรองช่วงซีนผิดพลาดแล้ว แต่ลบไฟล์ค้างไม่สำเร็จ" }
                            progress(lastPercent,"หมายเลขซีนไม่ตรง • สำรองคำตอบเดิมแล้ว เขียนใหม่ทีละซีน")
                        }
                    }
                    smallerBatches=true
                    GeminiStoryFiles.write(recoveryFile,JSONObject().put("single_scene",true))
                    progress(lastPercent,"${e.message} • ทำต่อทีละ 1 ซีน")
                    continue
                }
                val rows=batch.getJSONArray("scenes")
                val snapshots=(0 until rows.length()).map { rows.getJSONObject(it).toString() }
                val comedy=ChannelCatalog.performance(spec).isNotBlank()
                val genreInfo=ChannelCatalog.stamp(JSONObject().put("category",category))
                val genreFields=if(genreInfo.optInt("category_version")==2)
                    listOf("category_id","category_style","story_tone").associateWith { genreInfo.get(it) } else emptyMap()
                val prepared=OrderedSceneWork.map(snapshots,cancelled) { raw ->
                    val scene=JSONObject(raw)
                    if(comedy) scene.put("story_tone","comedy")
                    genreFields.forEach { (key,value) -> scene.put(key,value) }
                    for(field in listOf("image_prompt","flow_prompt")) scene.put(field,LandscapeProduction.reframeText(scene.getString(field)))
                    scene
                }
                check()
                prepared.forEach { scenes.put(it) }
                if (spec.optInt("story_cast_policy") == 1) completedMasters.addAll(visibleMasters(rows))
                completed+=size; start+=size
                lastPercent=(completed*100/(eps.length()*sceneCount)).coerceAtMost(99)
                progress(lastPercent,"บันทึกแล้ว $completed/${eps.length()*sceneCount} ซีน • ทำต่อช่วงถัดไป")
            }
            output.put(JSONObject(planned.toString()).put("character_relationships",StoryContinuityLedger.relationships(planned.optString("synopsis"),scenes,support)).put("returning_cast_evidence",returning).put("scenes",scenes).put("scene_count",sceneCount))
        }
        check()
        val story=JSONObject().put("auto_cast",spec.optBoolean("auto_cast")).put("cast_concept",spec.optString("cast_concept")).put("schema_version",3).put("production_mode","flow_commands").put("character_mode","original")
            .put("content_profile",spec.optString("content_profile")).put("autodirector_version",spec.optInt("autodirector_version")).put("performance_version",spec.optInt("performance_version")).put("audio_version",spec.optInt("audio_version")).put("command_version",spec.optInt("command_version")).put("supporting_characters",support).put("lead_references",spec.optJSONObject("lead_references") ?: JSONObject()).put("channel",channel).put("category",category).put("title",outline.getString("title")).put("tagline",outline.getString("tagline"))
            .put("episode_count",output.length()).put("scene_count",output.length()*sceneCount).put("duration_seconds",8).put("aspect_ratio","9:16").put("episodes",output)
        if(spec.optString("clip_format")=="short" && outline.optString("social_caption").isNotBlank()) story.put("social_caption",outline.getString("social_caption").trim())
        if(spec.optString("story_situation").isNotBlank()) story.put("story_situation",spec.optString("story_situation"))
        ClipPlan.copy(spec,story)
        ChannelCatalog.stamp(story)
        val issues=FlowProductionPack.issues(story)+(if(spec.optInt("command_version")>=1) ProductionCommandCheck.issues(story) else emptyList()); require(issues.isEmpty()) { "บทไม่ผ่านตรวจ: "+issues.take(4).joinToString("; ") }
        val spoken=linkedMapOf<String,String>()
        if(creative==null) for(i in 0 until output.length()) checkDialogue(output.getJSONObject(i).getJSONArray("scenes"),i+1,spoken)
        if(spec.optInt("story_cast_policy")==1) {
            StoryCastPolicy.requireCast(completedMasters)
            story.put("cast_size_recommendation",StoryCastPolicy.sizingGuide(output.length()*sceneCount))
            story.put("visible_cast_count",completedMasters.size)
        }
        val qualityReport = IntelligenceQualityBrain.story(story, if(creative!=null) plannedCount else count, sceneCount)
        val structuralIssues = qualityReport.blockers
        require(structuralIssues.isEmpty()) { "บทไม่ผ่านตรวจโครงสร้าง: " + structuralIssues.take(6).joinToString("; ") }
        story.put("quality_review_warnings", JSONArray(qualityReport.warnings))
        // Read-only review: never discard accepted checkpoints or silently change engine mode.
        if(creative!=null) {
            story.put(CreativeMode.KEY,CreativeMode.API).put("creative_bible",bible).put("creative_memory",memory)
        }
        if ((creative==null || sharedStory!=null) && localAuthor == null && !factual) {
            val warnings = story.getJSONArray("quality_review_warnings")
            val fingerprint = narrativeFingerprint(story)
            if (fingerprint.isNotEmpty()) {
                val history = previousNarrativeHistory(folder.parentFile, story.optString("channel"))
                val duplicate = history.any { similarNarrativeEvents(it, fingerprint) }
                if (duplicate) warnings.put("พบลำดับเหตุการณ์ซ้ำกับโครงการก่อนหน้าในช่องเดียวกัน")
            }
        }
        if(sharedStory!=null) {
            val conflict=CrossFormatNovelty.conflict(story,SharedSocialContext.Source.STORY,sharedStory.getJSONArray("cross"))
            if(conflict!=null) story.getJSONArray("quality_review_warnings").put(CrossFormatNovelty.FAILURE+" • "+conflict+" • ตรวจทานก่อนเผยแพร่โดยไม่เปลี่ยนซีนที่ยอมรับแล้ว")
        }
        progress(100,"ตรวจบทครบแล้ว พร้อมส่งออก Flow")
        return story
    }
    companion object {
        /** Legacy markers can resume only when all matching backups agree on the original scene. */
        internal fun legacyRecoveryScene(folder: File, ep: Int, scene: Int): JSONObject? {
            val pattern = Regex("EP%02d_([0-9]+)[.]json[.]pending[.]json[.]recovery-.+".format(ep))
            val candidates = folder.listFiles().orEmpty().filter { it.isFile && pattern.matches(it.name) }
                .flatMap { file ->
                    val rows = runCatching { GeminiStoryFiles.read(file).getJSONArray("scenes") }.getOrNull()
                    if (rows == null) emptyList() else (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }
                        .filter { it.optInt("scene") == scene }
                }
            val first = candidates.firstOrNull() ?: return null
            if (!first.has("characters") || candidates.any { it.toString() != first.toString() }) return null
            return first
        }
        /** Back up the pending batch and retry one scene while leaving completed checkpoints intact. */
        fun prepareSceneRegeneration(folder: File, pending: File, ep: Int, scene: Int) {
            require(pending.parentFile.canonicalFile==folder.canonicalFile)
            val name=Regex("EP%02d_([0-9]+)[.]json[.]pending[.]json".format(ep)).matchEntire(pending.name) ?: error("ไฟล์ช่วงบทไม่ตรง EP")
            val start=name.groupValues[1].toInt()
            val original=GeminiStoryFiles.read(pending)
            val rows=original.getJSONArray("scenes")
            val size=rows.length()
            require(size in 1..6 && scene in start until start+size && (0 until size).all { rows.getJSONObject(it).optInt("scene")==start+it }) { "ซีนที่ค้างไม่ตรงกับไฟล์" }
            require((0 until size).none { File(folder,"EP%02d_%02d.json".format(ep,start+it)).exists() }) { "พบซีนที่บันทึกแล้ว จึงไม่เขียนทับ" }
            val backup=File(folder,pending.name+".recovery-"+java.util.UUID.randomUUID())
            GeminiStoryFiles.write(backup,original)
            if(size>1) splitPendingBatch(pending,ep,start,size)
            val retry=File(folder,"EP%02d_%02d.json.pending.json".format(ep,scene))
            require(retry.isFile && GeminiStoryFiles.read(retry).getJSONArray("scenes").length()==1) { "เตรียมซีนเดี่ยวไม่สำเร็จ" }
            GeminiStoryFiles.write(File(folder,"batch_recovery.json"),JSONObject().put("single_scene",true))
            GeminiStoryFiles.write(File(folder,"regenerate_EP%02d_%02d.json".format(ep,scene)),JSONObject().put("id",java.util.UUID.randomUUID().toString()).put("original_scene",GeminiStoryFiles.read(retry).getJSONArray("scenes").getJSONObject(0)))
            check(retry.delete()) { "เตรียมซีนสำหรับเขียนใหม่ไม่สำเร็จ" }
        }
        /** Preserve the original before splitting an unvalidated batch into resumable scenes. */
        fun splitPendingBatch(pending: File,ep: Int,start: Int,size: Int) {
            val original=GeminiStoryFiles.read(pending)
            val rows=original.getJSONArray("scenes")
            require(rows.length()==size && (0 until size).all { rows.getJSONObject(it).optInt("scene")==start+it }) { "หมายเลขซีนที่รอแก้ไม่ตรงกัน" }
            val fragments=(0 until size).map { n -> JSONObject(original.toString()).put("scenes",JSONArray().put(rows.getJSONObject(n))) }
            for(n in 1 until size) {
                val committed=File(pending.parentFile,"EP%02d_%02d.json".format(ep,start+n))
                val target=File(pending.parentFile,committed.name+".pending.json")
                require(!committed.exists() && (!target.exists() || GeminiStoryFiles.read(target).toString()==fragments[n].toString())) { "พบซีนที่บันทึกไว้แล้ว จึงไม่เขียนทับ" }
            }
            val backup=File(pending.parentFile,pending.name+".batch-backup")
            if(!backup.exists()) GeminiStoryFiles.write(backup,original)
            else require(GeminiStoryFiles.read(backup).toString()==original.toString()) { "ไฟล์สำรองช่วงบทไม่ตรงกับงานปัจจุบัน • ไม่เขียนทับข้อมูลเดิม" }
            for(n in size-1 downTo 0) {
                val target=File(pending.parentFile,"EP%02d_%02d.json.pending.json".format(ep,start+n))
                if(n==0 || !target.exists()) GeminiStoryFiles.write(target,fragments[n])
            }
        }
        /** Ignore punctuation/spacing differences, but allow short conversational replies. */
        fun dialogueKey(line: String): String = java.text.Normalizer.normalize(line,java.text.Normalizer.Form.NFC)
            .lowercase(java.util.Locale.ROOT).filter { it.isLetterOrDigit() || Character.getType(it)==Character.NON_SPACING_MARK.toInt() || Character.getType(it)==Character.COMBINING_SPACING_MARK.toInt() }
            .takeIf { it.length>=24 }.orEmpty()
        fun checkDialogue(rows: JSONArray,ep: Int,seen: MutableMap<String,String>) {
            for(i in 0 until rows.length()) {
                val row=rows.getJSONObject(i); val key=dialogueKey(row.optString("dialogue"))
                if(key.isEmpty()) continue
                val location="EP $ep ซีน ${row.getInt("scene")}"; val previous=seen[key]
                require(previous==null) { "$location บทพูดยาวซ้ำกับ $previous: «${row.optString("dialogue").take(90)}» แก้เฉพาะบทพูดและ flow_prompt ให้ตรงกัน โดยคงเหตุการณ์เดิม" }
                seen[key]=location
            }
        }
        /** Recover progress even if an older version saved 0% on failure. */
        fun checkpointPercent(folder: File): Int = runCatching {
            val eps=GeminiStoryFiles.read(File(folder,"outline.json")).getJSONArray("episodes").length()
            if(eps !in 1..12) return@runCatching 0
            val sceneCount=ClipPlan.count(File(folder,"spec.json").takeIf { it.isFile }?.let { GeminiStoryFiles.read(it) } ?: JSONObject())
            var completed=0
            batches@ for(ep in 1..eps) {
                var start=1
                while(start<=sceneCount) {
                    val file=File(folder,"EP%02d_%02d.json".format(ep,start))
                    if(!file.isFile) break@batches
                    val value=GeminiStoryFiles.read(file); val size=value.getJSONArray("scenes").length()
                    require(size in 1..6 && start+size-1<=sceneCount)
                    validateBatch(value,ep,start,size,File(folder,"spec.json").takeIf { it.isFile }?.let { GeminiStoryFiles.read(it).optJSONArray("supporting_characters") } ?: JSONArray())
                    completed+=size; start+=size
                }
            }
            (completed*100/(eps*sceneCount)).coerceAtMost(99)
        }.getOrDefault(0)
        private fun string()=JSONObject().put("type","string")
        private fun integer()=JSONObject().put("type","integer")
        private fun obj(fields: Map<String,JSONObject>)=JSONObject().put("type","object").put("properties",JSONObject(fields)).put("required",JSONArray(fields.keys.toList()))
        private fun array(item: JSONObject)=JSONObject().put("type","array").put("items",item)
        fun outlineSchema(short: Boolean = false): JSONObject {
            val fields=linkedMapOf("title" to string(),"tagline" to string(),"episodes" to array(obj(linkedMapOf(
                "ep" to integer(),"title" to string(),"tagline" to string(),"synopsis" to string(),"cover_incident" to string(),"ending" to string()))))
            if(short) fields["social_caption"]=string()
            return obj(fields)
        }
        fun batchSchema(clockEnabled: Boolean = false, powerEnabled: Boolean = false, reviewed:Boolean=false): JSONObject {
            val person=obj(linkedMapOf("name" to string(),"master" to string(),"outfit" to string(),"visual_description" to string(),"screen_position" to string(),"character_age" to integer(),"performance" to obj(PerformanceDirection.fields.associateWith { string() })))
            val fields=linkedMapOf("mentioned_characters" to array(string()),"offscreen_characters" to array(string()),"scene" to integer(),"duration_seconds" to integer(),"characters" to array(person),"sound_design" to obj(linkedMapOf("ambience" to string(),"sfx" to string(),"music" to string())))
            fields["dialogue_turns"]=array(obj(linkedMapOf("speaker" to string(),"text" to string())))
            listOf("story_day","story_time","activity","wardrobe_event","continuity_group","location","start_state","end_state","action","speaker","dialogue","narration","image_prompt","flow_prompt").forEach { fields[it]=string() }
            if(reviewed) {
                fields["flow_action"]=string()
                fields["framing"]=string()
            }
            if (clockEnabled) fields["time_transition"] = string()
            if (powerEnabled) fields["weapon_events"] = array(obj(linkedMapOf("profile_id" to string(),"owner_id" to string(),"weapon" to string(),"event" to string())))
            return obj(linkedMapOf("scenes" to array(obj(fields))))
        }
        fun validateOutline(value: JSONObject,requested: Int) {
            require(value.getString("title").isNotBlank() && value.getString("tagline").isNotBlank()) { "โครงเรื่องขาดชื่อหรือคำโปรย" }
            val eps=value.getJSONArray("episodes")
            require(eps.length() in 1..12 && (requested==0 && eps.length() in 4..7 || requested==eps.length())) { "จำนวน EP ไม่ตรงกับที่เลือก" }
            for(i in 0 until eps.length()) { val ep=eps.getJSONObject(i); require(ep.getInt("ep")==i+1) { "เลข EP ในโครงเรื่องไม่ต่อเนื่อง" }
                listOf("title","tagline","synopsis","cover_incident","ending").forEach { require(ep.getString(it).isNotBlank()) { "โครง EP ${i+1} ขาด $it" } } }
        }
        fun validateBatch(value: JSONObject,ep: Int,start: Int,size: Int=6,support: JSONArray=JSONArray()) {
            val scenes=value.getJSONArray("scenes"); require(scenes.length()==size) { "EP $ep ซีน $start ส่งกลับไม่ครบ $size ซีน" }
            for(i in 0 until scenes.length()) {
                val scene=scenes.getJSONObject(i)
                // Wrong numbering is a batch error; wrong duration belongs to one known scene.
                require(scene.getInt("scene")==start+i) { "เลขซีนไม่ถูกต้องใน EP $ep" }
                require(scene.getInt("duration_seconds")==8) { "EP $ep ซีน ${start+i}: เวลาต้องเป็น 8 วินาที" }
                for(field in listOf("story_day","story_time","activity","wardrobe_event","continuity_group","location","start_state","end_state","action","image_prompt","flow_prompt")) require(scene.getString(field).isNotBlank()) { "EP $ep ซีน ${start+i} ขาด $field" }
                listOf("speaker","dialogue","narration").forEach { scene.getString(it) }
                // Reuse production identity/speaker validation while ignoring the expected partial duration.
                val copy=JSONObject(scene.toString()).put("scene",1)
                val sample=JSONObject().put("aspect_ratio",LandscapeProduction.ASPECT).put("supporting_characters",support).put("title","ตรวจซีน").put("episodes",JSONArray().put(JSONObject().put("ep",1).put("scenes",JSONArray().put(copy))))
                val ageIssues=CharacterAgeCheck.issues(scene,FlowCast.definitions(sample))
                CharacterAgeCheck.issues(copy,FlowCast.definitions(sample))
                require(ageIssues.isEmpty()) { "EP $ep ซีน ${start+i}: "+ageIssues.joinToString("; ") }
                val issues=FlowProductionPack.issues(sample).filterNot { it.contains("ยาว 8 วินาที") }
                require(issues.isEmpty()) { "EP $ep ซีน ${start+i}: "+issues.take(3).joinToString("; ") }
            }
        }
    }
}

internal object PresenterIdentityRouting {
    fun apply(category: String, categoryId: String, presenterId: String, appliedCast: JSONArray, catalog: JSONArray, project: File) {
        val alias = if ((category == ChannelCatalog.piaStand.label || category == ChannelCatalog.piaStand.name || category == ChannelCatalog.piaStand.id || categoryId == ChannelCatalog.piaStand.id)) "Piaros" else "Pia"
        val actors = (0 until appliedCast.length()).map { appliedCast.getJSONObject(it) }
        val presenter = actors.singleOrNull { it.optString("library_id") == presenterId }
        requireNotNull(presenter) { "ไม่พบผู้ดำเนินเรื่องตาม Library ID ที่ยืนยัน" }
        val owner = (0 until catalog.length()).map { catalog.getJSONObject(it) }.singleOrNull { it.optString("id")==presenterId }
        requireNotNull(owner) { "ทะเบียนเจ้าของ MASTER ผู้ดำเนินเรื่องไม่ชัดเจน" }
        val key = "support_%08x".format(presenterId.substringAfter('_').toInt())
        require(presenter.optString("master") == "${key.uppercase()}_MASTER.png") { "MASTER ผู้ดำเนินเรื่องไม่ตรงกับ Library ID" }
        val installed = File(project,"original_masters/$key.master")
        require(installed.isFile && MasterLibrary.digest(installed.readBytes()) == owner.getString("sha256")) { "MASTER ผู้ดำเนินเรื่องไม่ตรงกับทะเบียนเจ้าของ" }
        require(actors.none { it !== presenter && (it.optString("english_name").equals("Pia", true) || it.optString("english_name").equals("Piaros", true)) }) { "ชื่อผู้ดำเนินเรื่องซ้ำกับตัวละครอื่น" }
        presenter.put("english_name", alias)
    }
}

/** Only independent local transformations run concurrently; publish in original order. */
internal object OrderedSceneWork {
    fun <T,R> map(input: List<T>, cancelled: () -> Boolean, transform: (T) -> R): List<R> {
        if(cancelled()) throw CancellationException()
        if(input.size<=1) return input.map { if(cancelled()) throw CancellationException(); transform(it) }
        val pool=java.util.concurrent.Executors.newFixedThreadPool(minOf(2,input.size))
        val futures=mutableListOf<java.util.concurrent.Future<R>>()
        try {
            input.forEach { item -> futures.add(pool.submit<R> {
                if(cancelled() || Thread.currentThread().isInterrupted) throw CancellationException()
                transform(item)
            }) }
            return futures.map { future ->
                if(cancelled()) throw CancellationException()
                try { future.get() } catch(e: java.util.concurrent.ExecutionException) { throw (e.cause ?: e) }
            }.also { if(cancelled()) throw CancellationException() }
        } finally {
            futures.forEach { if(!it.isDone) it.cancel(true) }
            pool.shutdownNow()
        }
    }
}

/** Remove only identical nonblank instruction lines; preserve first occurrence and order. */
internal fun deduplicatePromptLines(prompt: String): String {
    val seen=HashSet<String>()
    return prompt.lineSequence().filter { it.isBlank() || seen.add(it) }.joinToString("\n")
}


/** Exact normalized event sequence, independent of title and publishing metadata. */
internal fun narrativeFingerprint(story: JSONObject): List<String> {
    val episodes = story.optJSONArray("episodes") ?: return emptyList()
    val events = mutableListOf<String>()
    for (e in 0 until episodes.length()) {
        val scenes = episodes.optJSONObject(e)?.optJSONArray("scenes") ?: return emptyList()
        for (i in 0 until scenes.length()) {
            val event = scenes.optJSONObject(i)?.optString("end_state").orEmpty()
            val normalized = java.text.Normalizer.normalize(event, java.text.Normalizer.Form.NFC)
                .lowercase(java.util.Locale.ROOT).replace(Regex("[\\p{P}\\p{Z}\\s]+"), "")
            if (normalized.isBlank()) return emptyList()
            events.add(normalized)
        }
    }
    return events
}

/** Conservative lexical near-duplicate heuristic, not a semantic embedding model. */
internal fun similarNarrativeEvents(first: List<String>, second: List<String>): Boolean {
    if (first.isEmpty() || first.size != second.size) return false
    if (first == second) return true
    fun grams(value: String): Set<String> =
        if (value.length < 3) setOf(value) else value.windowed(3).toSet()
    return first.zip(second).all { (a, b) ->
        if (a == b) true
        else if (minOf(a.length, b.length) < 12) false
        else {
            val left = grams(a)
            val right = grams(b)
            val union = (left union right).size
            union > 0 && (left intersect right).size.toDouble() / union >= 0.82
        }
    }
}

/** Compare plot fields rather than titles or publishing metadata. */
internal fun outlineEventFingerprint(outline: JSONObject): List<String> {
    val episodes = outline.optJSONArray("episodes") ?: return emptyList()
    val result = mutableListOf<String>()
    for (i in 0 until episodes.length()) {
        val ep = episodes.optJSONObject(i) ?: return emptyList()
        for (key in listOf("synopsis", "cover_incident", "ending")) {
            val value = java.text.Normalizer.normalize(ep.optString(key), java.text.Normalizer.Form.NFC)
                .lowercase(java.util.Locale.ROOT).replace(Regex("[\\p{P}\\p{Z}\\s]+"), "")
            if (value.isBlank()) return emptyList()
            result.add(value)
        }
    }
    return result
}

/** Limit history after filtering channel and valid plot fields. */
internal fun previousOutlineHistory(project: File?, channel: String): List<List<String>> {
    return project?.parentFile?.listFiles().orEmpty().filter { it.isDirectory && it != project }
                .sortedByDescending { File(it, "story.json").lastModified() }.asSequence()
                .mapNotNull { previous -> runCatching {
                    val saved = File(previous, "story.json")
                    if (!saved.isFile) return@runCatching emptyList<String>()
                    val old = GeminiStoryFiles.read(saved)
                    if (old.optString("channel") == channel) outlineEventFingerprint(old) else emptyList()
                }.getOrNull() }.filter { it.isNotEmpty() }.take(100).toList()
}

/** Never regenerate a plot once any episode checkpoint or accepted outline exists. */
internal fun outlineRepairAllowed(folder: File): Boolean =
    !File(folder, "outline.json").exists() &&
        !folder.listFiles().orEmpty().any { it.name.startsWith("EP") && it.name.endsWith(".json") }

/** Persist the retry reservation before the provider call, including across resume. */
internal fun reserveOutlineRepairAttempt(folder: File): Int? {
    val ledger = File(folder, "outline-duplicate-retry.json")
    val used = if (ledger.exists()) GeminiStoryFiles.read(ledger).getInt("attempts") else 0
    require(used in 0..3) { "Invalid outline repair retry ledger" }
    if (used == 3) return null
    val next = used + 1
    GeminiStoryFiles.write(ledger, JSONObject().put("attempts", next))
    return next
}

internal fun repeatedOutline(events: List<String>, history: List<List<String>>): Boolean =
    history.any { similarNarrativeEvents(it, events) }

/** Final review uses the same channel-scoped history limit as outline review. */
internal fun previousNarrativeHistory(project: File?, channel: String): List<List<String>> =
    project?.parentFile?.listFiles().orEmpty().filter { it.isDirectory && it != project }
        .sortedByDescending { File(it, "story.json").lastModified() }.asSequence()
        .mapNotNull { previous -> runCatching {
            val saved = File(previous, "story.json")
            if (!saved.isFile) return@runCatching emptyList<String>()
            val old = GeminiStoryFiles.read(saved)
            if (old.optString("channel") == channel) narrativeFingerprint(old) else emptyList()
        }.getOrNull() }.filter { it.isNotEmpty() }.take(100).toList()
