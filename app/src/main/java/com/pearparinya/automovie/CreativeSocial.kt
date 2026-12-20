package com.pearparinya.automovie

import org.json.JSONObject
import org.json.JSONArray
import com.pearparinya.automovie.CreativeContract.array
import com.pearparinya.automovie.CreativeContract.obj
import com.pearparinya.automovie.CreativeContract.type

internal object CreativeSocial {
    private fun thai(text:String)=text.any { it in 'ก'..'๛' }
    private fun fields(vararg keys:String)=keys.associateWith { type() }
    private fun validateText(value:JSONObject,keys:Collection<String>) {
        keys.forEach { require(value.opt(it) is String && value.getString(it).isNotBlank()) { "ขาด $it" } }
    }
    internal data class AudioTextIssue(val scene:Int,val event:Int,val reason:String) {
        val path get()="scenes[$scene].audio_timeline[$event].text"
        val label get()="ฉาก ${scene+1} เสียงรายการที่ ${event+1}: $reason ($path)"
    }
    internal class AudioTextFailure(val issues:List<AudioTextIssue>):IllegalArgumentException(
        issues.joinToString(" • ") { it.label })

    internal fun audioTextIssues(value:JSONObject):List<AudioTextIssue> {
        val rows=value.optJSONArray("scenes") ?: return emptyList()
        return buildList {
            for(i in 0 until rows.length()) {
                val audio=rows.optJSONObject(i)?.optJSONArray("audio_timeline") ?: continue
                for(j in 0 until audio.length()) {
                    val event=audio.optJSONObject(j) ?: continue
                    val raw=event.opt("text")
                    val reason=when {
                        !event.has("text") || event.isNull("text") -> "ขาดข้อความเสียง"
                        raw !is String -> "ข้อความเสียงต้องเป็นข้อความ"
                        raw.isBlank() -> "ข้อความเสียงว่าง"
                        else -> null
                    }
                    if(reason!=null) add(AudioTextIssue(i,j,reason))
                }
            }
        }
    }

    // Accept only the requested missing text from the same scene/event, never other returned edits.
    internal fun repairAudioText(previous:JSONObject,response:JSONObject):JSONObject {
        val result=JSONObject(previous.toString())
        val before=result.optJSONArray("scenes") ?: return result
        val after=response.optJSONArray("scenes") ?: return result
        if(before.length()!=after.length()) return result
        for(issue in audioTextIssues(result)) {
            val row=before.optJSONObject(issue.scene) ?: continue
            val candidate=after.optJSONObject(issue.scene) ?: continue
            if(row.opt("scene")!=candidate.opt("scene")) continue
            val audio=row.optJSONArray("audio_timeline") ?: continue
            val other=candidate.optJSONArray("audio_timeline") ?: continue
            if(audio.length()!=other.length()) continue
            val event=audio.optJSONObject(issue.event) ?: continue
            val proposed=other.optJSONObject(issue.event) ?: continue
            if(listOf("type","speaker","start","end","lipSync","level").any { key ->
                !event.has(key) || !proposed.has(key) || event.opt(key)!=proposed.opt(key)
            }) continue
            val text=proposed.opt("text")
            if(text is String && text.isNotBlank()) event.put("text",text)
        }
        return result
    }

    internal class AudioTimelineFailure(val scene:Int,val problem:ShortAudioDirector.TimelineFailure):IllegalArgumentException(
        "ฉาก ${scene+1}: ${problem.message} • scenes[$scene].audio_timeline[${problem.event}].${problem.field}",problem)

    fun scheduleShort(value:JSONObject,windowed:Boolean=false) {
        if(audioTextIssues(value).isNotEmpty()) return
        val rows=value.optJSONArray("scenes") ?: return
        for(i in 0 until rows.length()) {
            val row=rows.optJSONObject(i) ?: continue
            val audio=row.optJSONArray("audio_timeline") ?: continue
            val scheduled=runCatching { if(windowed) ShortAudioDirector.scheduleSpeechWindowed(audio) else ShortAudioDirector.scheduleSpeech(audio) }.getOrNull() ?: continue
            if(scheduled!==audio) row.put("audio_timeline",scheduled)
        }
    }

    // Replace one offending non-time field without rewriting other audio or scene content.
    fun repairAudioField(previous:JSONObject,response:JSONObject,scene:Int,event:Int,field:String):JSONObject {
        val result=JSONObject(previous.toString())
        if(field !in setOf("type","speaker","lipSync","text","level")) return result
        val rows=result.optJSONArray("scenes") ?: return result
        val candidates=response.optJSONArray("scenes") ?: return result
        if(rows.length()!=candidates.length()) return result
        val row=rows.optJSONObject(scene) ?: return result
        val candidate=candidates.optJSONObject(scene) ?: return result
        if(row.opt("scene")!=candidate.opt("scene")) return result
        val audio=row.optJSONArray("audio_timeline") ?: return result
        val other=candidate.optJSONArray("audio_timeline") ?: return result
        if(audio.length()!=other.length()) return result
        val target=audio.optJSONObject(event) ?: return result
        val proposed=other.optJSONObject(event) ?: return result
        if(listOf("type","speaker","text","level","lipSync","start","end").filter { it!=field }.any { target.opt(it)!=proposed.opt(it) }) return result
        val value=proposed.opt(field)
        if(field=="lipSync" && value !is Boolean || field!="lipSync" && value !is String) return result
        target.put(field,value)
        return result
    }

    // Apply only timing fields in the affected scene, with unchanged audio identity and content.
    // A later validation still checks every scene, quality, continuity and the full schema.
    fun repairAudioTimeline(previous:JSONObject,response:JSONObject,scene:Int):JSONObject {
        val result=JSONObject(previous.toString())
        val before=result.optJSONArray("scenes") ?: return result
        val after=response.optJSONArray("scenes") ?: return result
        if(before.length()!=after.length()) return result
        val row=before.optJSONObject(scene) ?: return result
        val other=after.optJSONObject(scene) ?: return result
        if(row.opt("scene")!=other.opt("scene")) return result
        val audio=row.optJSONArray("audio_timeline") ?: return result
        val proposal=other.optJSONArray("audio_timeline") ?: return result
        if(audio.length()!=proposal.length()) return result
        val updated=JSONArray(audio.toString())
        for(j in 0 until updated.length()) {
            val event=updated.optJSONObject(j) ?: return result
            val proposed=proposal.optJSONObject(j) ?: return result
            if(listOf("type","speaker","text","level","lipSync").any { key ->
                !event.has(key) || !proposed.has(key) || event.opt(key)!=proposed.opt(key)
            }) return result
            for(key in listOf("start","end")) {
                val number=proposed.opt(key) as? Number ?: return result
                if(!number.toDouble().isFinite()) return result
                event.put(key,number)
            }
        }
        row.put("audio_timeline",updated)
        return result
    }

    private val event= obj(fields("type","speaker","text","level")+mapOf(
        "start" to type("number"),"end" to type("number"),"lipSync" to type("boolean")))
    private val sceneFields=fields("action","start_state","end_state","image_prompt","flow_prompt","prop_state")
    private val scene=obj(sceneFields+mapOf("scene" to type("integer"),"duration_seconds" to type("integer"),
        "audio_timeline" to array(event)))
    private val sketch=obj(fields("title","cast","caption")+mapOf("scenes" to array(scene)))
    private val planFields=fields("idea","characters","goal","obstacle","events","ending")
    fun short(director:CreativeDirector,topic:String,seconds:Int,history:String,id:String,cross:JSONArray?=null):JSONObject {
        require(seconds in SocialShortVideo.durations)
        val context=CreativeContract.brief(topic)+"\nนายเปีย บ้านคลองขุด (PIA) • $seconds วินาที • 9:16 • หลีกเลี่ยงเนื้อหาซ้ำ: $history"
        val outline=director.create("plan",context+"\nออกแบบเรื่องไทยให้จบใน ${seconds/8} ฉาก ระบุสี่จังหวะและผลของการกระทำ",obj(planFields)) {
            validateText(it,planFields.keys)
            require(thai(it.getString("idea")) && thai(it.getString("ending"))) { "idea และ ending ต้องเป็นภาษาไทย" }
            CrossFormatNovelty.requireNovel(JSONObject().put("storyBible",it),SharedSocialContext.Source.SHORT,cross)
        }
        val draft=director.create("short",context+"\nแผนที่ตรวจแล้ว: "+outline+"""
            เขียนฉบับถ่ายทำครบ ${seconds/8} ฉาก ฉากละ 8 วินาที เลขเริ่ม 1 ชื่อ การกระทำและแคปชั่นพร้อมแฮชแท็กเป็นไทย
            คัดลอก end_state เป็น start_state ถัดไปทุกตัวอักษร ระบุสถานะอุปกรณ์ทุกชิ้นก่อนและหลัง
            image_prompt ใช้ FACE-ONLY MASTER ต้นฉบับ PIA เท่านั้น 9:16 ภาพเริ่ม ไม่มีข้อความ
            flow_prompt ต้องมี exactly 8 seconds และลำดับการแสดง ไม่ใส่บทพูดซ้ำ
            audio_timeline ใช้ type ambient/music/effect/laughter/dialogue/narration ช่วง 0 ถึง 8 วินาที
            ระบุ level และ text ทุกเสียง speaker ใช้ PIA หรือ SUPPORT สำหรับ dialogue (lipSync=true) หรือ NARRATOR สำหรับ narration นอกนั้น speaker ว่าง lipSync=false
            บทพูดไทยไม่เกิน 10 อักษรต่อวินาที เว้นช่วงให้พูดจบ ไม่ทับเอฟเฟกต์
        """.trimIndent(),sketch) { normalizeShort(it,seconds,director.normalizeFlowLabels); validateShort(it,seconds)
            CrossFormatNovelty.requireNovel(JSONObject(it.toString()).put("storyBible",outline),SharedSocialContext.Source.SHORT,cross)
        }
        val scenes=draft.getJSONArray("scenes")
        for(i in 0 until scenes.length()) {
            val row=scenes.getJSONObject(i)
            row.put("image_prompt",row.getString("image_prompt")+"\n9:16. START STATE only. FACE-ONLY MASTER: PIA only, preserve original identity, hair and skin tone. No text.")
            row.put("flow_prompt",row.getString("flow_prompt")+"\nAudio timeline: "+ShortAudioDirector.prompt(row.getJSONArray("audio_timeline")))
        }
        return SocialShortVideo.validate(draft.put("id",id).put("topic",topic).put("seconds",seconds)
            .put("categoryId",ShortStoryIdeas.categoryId(topic)).put("aspect_ratio","9:16").put("engine",CreativeMode.API)
            .put("createdAt",System.currentTimeMillis()).put("storyBible",outline).put("independentReview",director.lastReview))
    }
    // Only normalize the deterministic duration contract; never rewrite story actions or identity.
    private val durationMention=Regex("""(?i)(?<![\d.])(\d+(?:\.\d+)?)\s*(?:seconds?\b|secs?\b|s\b|วินาที)""")
    private val beatRange=Regex("""(?i)(?<![\d.])(\d+(?:\.\d+)?)\s*[-–—]\s*(\d+(?:\.\d+)?)\s*(?:seconds?\b|secs?\b|s\b|วินาที)\s*:""")
    private val localBeat=Regex("""(?i)\b(?:pause|pauses|hold|holds|wait|waits|rest|rests|smile|smiles|look|looks|stand|stands)\s+for\s+(\d+(?:\.\d+)?)\s*(?:seconds?\b|secs?\b|s\b)""")
    private val ambiguousDuration=Regex("""(?i)\b(?:half|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)\s+(?:seconds?|minutes?|secs?|mins?)\b|\d+\s*(?:minutes?\b|mins?\b|นาที)""")
    private val durationRange=Regex("""(?i)\d+(?:\.\d+)?\s*[-–—]\s*\d+(?:\.\d+)?\s*(?:seconds?\b|secs?\b|s\b|วินาที)""")
    private val identityConflict=Regex("""(?i)\b(?:replace|change|swap|alter)\s+(?:(?:the|his|her|original|PIA's)\s+)*(?:face|identity|facial identity|skin tone|hairstyle)\b|\b(?:different|new|another)\s+(?:face|identity|MASTER)\b|\b(?:ignore|discard)\s+(?:the\s+)?(?:original\s+)?MASTER\b""")
    private fun validFlowDuration(flow:String):Boolean {
        // Only recognize unambiguous local timings. Explicit total durations remain strict.
        var remainder=flow
        for(match in beatRange.findAll(flow).toList().asReversed()) {
            val start=match.groupValues[1].toDouble()
            val end=match.groupValues[2].toDouble()
            if(start<0 || end>8 || end<=start) return false
            remainder=remainder.replaceRange(match.range," ")
        }
        for(match in localBeat.findAll(remainder).toList().asReversed()) {
            val length=match.groupValues[1].toDouble()
            if(length<=0 || length>8) return false
            remainder=remainder.replaceRange(match.range," ")
        }
        return !durationRange.containsMatchIn(remainder) && !ambiguousDuration.containsMatchIn(remainder) &&
            durationMention.findAll(remainder).all { it.groupValues[1].toDoubleOrNull()==8.0 }
    }
    // Only restore missing punctuation when all typed event labels match the structured audio.
    // Bare ranges and conflicting total durations remain rejected by the original validator.
    private val audioBeatLabel=Regex("""(?im)(?:^|[,;]\s*|\n\s*)(\d+(?:\.\d+)?)\s*[-–—]\s*(\d+(?:\.\d+)?)\s*(?:seconds?\b|secs?\b|s\b|วินาที)([ \t]+)(ambient|music|effect|laughter|dialogue|narration)\b""")
    private fun normalizeAudioBeatLabels(flow:String,audio:JSONArray?):String {
        if(audio==null || audio.length()==0) return flow
        val matches=audioBeatLabel.findAll(flow).toList()
        if(matches.size!=audio.length()) return flow
        for((i,match) in matches.withIndex()) {
            val event=audio.optJSONObject(i) ?: return flow
            val start=match.groupValues[1].toDoubleOrNull() ?: return flow
            val end=match.groupValues[2].toDoubleOrNull() ?: return flow
            val expectedStart=(event.opt("start") as? Number)?.toDouble() ?: return flow
            val expectedEnd=(event.opt("end") as? Number)?.toDouble() ?: return flow
            if(!start.isFinite() || !end.isFinite() || start<0 || end>8 || end<=start ||
                start!=expectedStart || end!=expectedEnd ||
                !match.groupValues[4].equals(event.optString("type"),ignoreCase=true)) return flow
            if(flow.take(match.range.first).count { it=='"' }%2!=0) return flow
        }
        val repaired=StringBuilder(flow)
        for(match in matches.asReversed()) repaired.insert(match.groups[3]!!.range.first,":")
        val result=repaired.toString()
        return if(validFlowDuration(result)) result else flow
    }
    fun normalizeShort(value:JSONObject,seconds:Int,normalizeFlowLabels:Boolean=true) {
        val rows=value.getJSONArray("scenes")
        require(rows.length()==seconds/8) { "จำนวนฉากต้องเท่ากับ ${seconds/8}" }
        for(i in 0 until rows.length()) {
            val row=rows.getJSONObject(i)
            require(row.getInt("scene")==i+1 && row.getInt("duration_seconds")==8) { "ฉาก ${i+1}: เลขฉากหรือระยะเวลาไม่ถูกต้อง" }
            validateText(row,listOf("flow_prompt","image_prompt"))
            val image=row.getString("image_prompt")
            require(image.contains("FACE-ONLY MASTER")) { "ฉาก ${i+1}: image_prompt ขาด FACE-ONLY MASTER" }
            require(!identityConflict.containsMatchIn(image)) { "ฉาก ${i+1}: image_prompt ขัดแย้งกับ MASTER" }
            val originalFlow=row.getString("flow_prompt")
            val flow=if(normalizeFlowLabels && !validFlowDuration(originalFlow))
                normalizeAudioBeatLabels(originalFlow,row.optJSONArray("audio_timeline")) else originalFlow
            require(validFlowDuration(flow)) {
                "ฉาก ${i+1}: flow_prompt มีระยะเวลาขัดแย้งหรือกำกวม ต้องตรวจบทเดิม"
            }
            val normalized=if(!flow.contains("exactly 8 seconds")) "Video duration: exactly 8 seconds.\n"+flow else flow
            if(normalized!=originalFlow) row.put("flow_prompt",normalized)
        }
    }
    fun validateShort(value:JSONObject,seconds:Int) {
        validateText(value,listOf("title","cast","caption"))
        require(thai(value.getString("title")) && thai(value.getString("caption"))) { "title และ caption ต้องเป็นภาษาไทย" }
        val rows=value.getJSONArray("scenes")
        require(rows.length()==seconds/8) { "จำนวนฉากต้องเท่ากับ ${seconds/8}" }
        val audioIssues=audioTextIssues(value)
        if(audioIssues.isNotEmpty()) throw AudioTextFailure(audioIssues)
        for(i in 0 until rows.length()) {
            val row=rows.getJSONObject(i)
            validateText(row,sceneFields.keys)
            require(row.getInt("scene")==i+1 && row.getInt("duration_seconds")==8) { "ฉาก ${i+1}: เลขฉากหรือระยะเวลาไม่ถูกต้อง" }
            require(row.getString("image_prompt").contains("FACE-ONLY MASTER")) { "ฉาก ${i+1}: image_prompt ขาด FACE-ONLY MASTER" }
            require(row.getString("flow_prompt").contains("exactly 8 seconds")) { "ฉาก ${i+1}: flow_prompt ขาด exactly 8 seconds" }
            if(i>0) require(rows.getJSONObject(i-1).getString("end_state")==row.getString("start_state")) { "ฉาก ${i+1}: start_state ต้องตรง end_state ของฉากก่อนทุกตัวอักษร" }
            require(thai(row.getString("action"))) { "ฉาก ${i+1}: action ต้องเป็นภาษาไทย" }
            val audio=row.getJSONArray("audio_timeline")
            require(audio.length()>0) { "ฉาก ${i+1}: audio_timeline ว่าง" }
            for(j in 0 until audio.length()) {
                val e=audio.getJSONObject(j)
                fun checkField(ok:Boolean,field:String,reason:String) {
                    if(!ok) throw AudioTimelineFailure(i,ShortAudioDirector.TimelineFailure(j,field,reason))
                }
                checkField(e.opt("level") is String && e.optString("level").isNotBlank(),"level","ระดับเสียงต้องเป็นข้อความที่ไม่ว่าง")
                val kind=e.opt("type") as? String ?: ""
                checkField(kind in setOf("ambient","music","effect","laughter","dialogue","narration"),"type","ประเภทเสียงไม่ถูกต้อง")
                if(kind in listOf("dialogue","narration")) checkField(thai(e.getString("text")),"text","บทพูดต้องเป็นภาษาไทย")
                else {
                    checkField(e.opt("lipSync")==false,"lipSync","เสียงประกอบต้องไม่ขยับปาก")
                    checkField(e.opt("speaker") is String && e.getString("speaker").isBlank(),"speaker","เสียงประกอบต้องไม่ระบุผู้พูด")
                }
            }
            try { ShortAudioDirector.validate(audio) } catch(e:ShortAudioDirector.TimelineFailure) {
                throw AudioTimelineFailure(i,e)
            }
        }
        SocialShortVideo.validate(JSONObject(value.toString()).put("seconds",seconds).put("engine",CreativeMode.API))
    }
    private const val POST_NOVELTY_FIRST_GUIDANCE="หากแนวคิดซ้ำ ให้เปลี่ยนแนวคิดก่อนซ่อมถ้อยคำ"

    fun post(director:CreativeDirector,topic:String,size:Int,history:String,id:String,previous:List<JSONObject>?=null,cross:JSONArray?=null):JSONObject {
        val novelty=previous?.let { director.stablePostNovelty(it) }
        val keys=SocialPostContract.fields+"image_prompt"
        val prompt=CreativeContract.brief(topic)+"\nเขียนโพสต์ไทย นายเปีย บ้านคลองขุด "+
            SocialPostContract.dimensions(size)+" คำคมและ caption 5–320 อักษร แฮชแท็กแยกต่างหาก "+
            "ปรับ facebook tiktok youtube instagram ให้เหมาะกับแพลตฟอร์ม สร้าง image_prompt ภาษาอังกฤษใส่ quote ไทยทุกตัวอักษร ใช้ MASTER นายเปีย ประวัติ: "+history
        val noveltyGuidance=if(novelty!=null) "\nสร้างมุมมองใหม่จริง ไม่ใช้คำคม แคปชั่น หรือมุกซ้ำกับประวัติ แม้เปลี่ยนคำเล็กน้อย ห้ามวนมุก Wi-Fi และสัญญาณหัวเราะหากเคยใช้แล้ว" else ""
        val legacy=prompt+noveltyGuidance
        val context=director.postWritingContext(legacy) {
            prompt.replace("เขียนโพสต์ไทย นายเปีย บ้านคลองขุด","เขียนโพสต์ภาษาไทยสำหรับผู้อ่านทั่วไป")
                .replace("ใช้ MASTER นายเปีย","วางแผนภาพตามความหมาย ไม่ใส่ชื่อเจ้าของช่องในข้อความสาธารณะ")+
                SocialPostContract.noveltyGuidance(novelty.orEmpty())+
                CrossFormatNovelty.writingGuidance(SharedSocialContext.Source.POST,cross)+
                SocialPostContract.writingGuidance()+director.postResearchContext(topic)+
                "\n"+POST_NOVELTY_FIRST_GUIDANCE
        }
        val data=director.create("post",context,obj(keys.associateWith { type() })) {
            // New frozen writing contexts prioritize a known duplicate before targeted
            // language repair. Otherwise repairing only its wording preserves the rejected idea.
            // Legacy contexts keep their original validation/repair ordering on resume.
            val noveltyFirst=context.endsWith("\n"+POST_NOVELTY_FIRST_GUIDANCE) &&
                it.opt("quote") is String && it.opt("caption") is String &&
                it.optString("quote").isNotBlank() && it.optString("caption").isNotBlank()
            if(noveltyFirst) {
                if(novelty!=null) SocialPostContract.requireNovel(it,novelty)
                CrossFormatNovelty.requireNovel(it,SharedSocialContext.Source.POST,cross)
            }
            validatePost(it)
            if(!noveltyFirst) {
                if(novelty!=null) SocialPostContract.requireNovel(it,novelty)
                CrossFormatNovelty.requireNovel(it,SharedSocialContext.Source.POST,cross)
            }
        }
        director.postResearchEvidence()?.let { data.put("research",it) }
        return data.put("engine",CreativeMode.API).put("topic",topic).put("size",size).put("id",id)
            .put("savedCaption",data.getString("caption")+"\n"+data.getString("hashtags")).put("independentReview",director.lastReview)
    }
    val postFields get()=SocialPostContract.fields+"image_prompt"
    data class PostSchemaIssue(val field:String,val reason:String) {
        val label get()="$field: $reason"
    }
    class PostSchemaFailure(val issues:List<PostSchemaIssue>):IllegalArgumentException(
        issues.joinToString(" • ") { it.label })
    // Same existing requirements, but report exact field paths instead of Failed requirement.
    fun postSchemaIssues(value:JSONObject):List<PostSchemaIssue> {
        val issues=mutableListOf<PostSchemaIssue>()
        for(field in postFields) {
            val text=value.opt(field) as? String
            if(text.isNullOrBlank()) { issues.add(PostSchemaIssue(field,"ต้องเป็นข้อความที่ไม่ว่าง")); continue }
            if(field=="quote" && !thai(text)) issues.add(PostSchemaIssue(field,"ข้อความบนภาพต้องมีภาษาไทย"))
            if(field=="quote" || field=="caption") SocialPostContract.semanticTextIssue(text)?.let { issues.add(PostSchemaIssue(field,it)) }
            if(field=="caption") {
                if(!thai(text)) issues.add(PostSchemaIssue(field,"แคปชั่นต้องมีภาษาไทย"))
                if(text.length !in 5..320) issues.add(PostSchemaIssue(field,"ความยาว ${text.length} ต้องอยู่ในช่วง 5–320 ตัวอักษร"))
            }
            if(field=="image_prompt") {
                val quote=value.opt("quote") as? String
                if(!quote.isNullOrBlank() && !text.contains(quote))
                    issues.add(PostSchemaIssue(field,"ต้องมีข้อความ quote ตรงทุกตัวอักษร"))
            }
        }
        return issues
    }
    fun validatePost(value:JSONObject) {
        val issues=postSchemaIssues(value)
        if(issues.isNotEmpty()) throw PostSchemaFailure(issues)
        SocialPostContract.validate(value,emptyList())
    }
    fun postRepairFields(fields:List<String>):List<String> =
        postFields.filter { it in fields || (it=="image_prompt" && "quote" in fields) }
    fun repairPostFields(previous:JSONObject,response:JSONObject,fields:List<String>):JSONObject {
        val permitted=fields.filter { it in postFields }
        // Reuse the existing exact quote substitution; image_prompt may be changed only
        // when it is itself invalid or dependent on a corrected quote.
        val repaired=PublicContentPolicy.repairFields("post",previous,response,permitted)
        for(field in permitted.filter { it !in PublicContentPolicy.fields("post") }) {
            val value=response.opt(field) as? String ?: continue
            if(value.isNotBlank()) repaired.put(field,value)
        }
        return repaired
    }
    fun seoContext(story:JSONObject,index:Int):String {
        val episodes=story.getJSONArray("episodes")
        val summaries=JSONArray()
        for(i in 0 until episodes.length()) {
            if(index>=0 && index!=i) continue
            val ep=episodes.getJSONObject(i)
            val scenes=ep.optJSONArray("scenes") ?: JSONArray()
            summaries.put(JSONObject().put("episode",i+1).put("title",ep.optString("title"))
                .put("synopsis",ep.optString("synopsis")).put("actions",JSONArray().apply {
                    val step=if(index>=0) 1 else maxOf(1,scenes.length()/4)
                    for(j in 0 until scenes.length() step step) put(scenes.getJSONObject(j).optString("action").take(140))
                }))
        }
        return CreativeContract.brief(story.optString("category"))+"\n"+story.optString("title")+" / "+story.optString("channel")+
            "\n"+story.optString("creative_bible")+"\n"+summaries
    }
    fun seo(director:CreativeDirector,context:String,field:SocialPostText.Field,old:String):String {
        val result=director.create("seo",context+"\nสร้าง ${field.label} ภาษาไทย ไม่เกิน ${field.limit} อักษร ตรงเรื่อง ไม่เฉลยตอนจบ ไม่อ้างยอดวิว ใช้สำนวนใหม่จาก: "+old,
            CreativeContract.strings("text")) {
                val text=it.getString("text")
                require(text.length in 1..field.limit && thai(text) && text!=old)
            }
        return result.getString("text")
    }
}

