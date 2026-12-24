package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Independent short-form social drafts; never modifies a drama project. */
internal object SocialShortVideo {
    val durations=listOf(8,16,24,32)
    data class Sketch(val title:String,val location:String,val outfit:String,val beats:List<String>,val caption:String)
    private val sketches=listOf(
        Sketch("หลบฝนผิดที่","a village shop with a leaking wooden awning during rain","light blue polo shirt, dark trousers",listOf("runs from the rain toward the shop entrance","stops under the awning and relaxes","notices a drip landing on his hair","looks up at the leak and smiles wryly"),"หลบฝนทั้งที ดันได้อาบน้ำฟรี"),
        Sketch("เก้าอี้เจ้าปัญหา","a wooden porch in a Thai village","plain gray T-shirt and dark shorts",listOf("walks toward a wooden chair","carefully dusts the seat","notices a cat occupying the chair","steps aside and lets the cat keep the seat"),"บ้านก็ของเรา แต่เก้าอี้เป็นของแมว"),
        Sketch("กาแฟผิดแก้ว","a small village coffee stall","cream shirt and dark trousers",listOf("approaches two cups on a counter","reaches for the nearest cup","takes a small sip and looks surprised","reads the cup label and laughs at his mistake"),"ตั้งใจจะกินกาแฟ ดันหยิบผิดแก้ว")
    )
    private val extraSketches=listOf(
        Sketch("ร่มกลับด้าน","a village path during light rain","navy polo shirt and dark trousers",listOf("opens an umbrella","walks along the path","a gust turns the umbrella inside out","holds it upside down and smiles"),"ซื้อร่มกันฝน ได้กระบะรองน้ำแทน"),
        Sketch("รองเท้าคนละคู่","a wooden house entrance","white shirt and casual trousers",listOf("stands at the doorway","puts on sandals without looking","notices the mismatched colors","laughs and changes one sandal"),"รีบออกจากบ้านจนรองเท้ายังตกลงกันไม่ได้"),
        Sketch("ถุงกับข้าวลืมจ่าย","a small village grocery shop","blue checked shirt and trousers",listOf("picks up a bag of vegetables","walks toward the door","notices the money still in his hand","turns back to the counter with an embarrassed smile"),"ซื้อของเสร็จเกือบลืมขั้นตอนสำคัญ"),
        Sketch("โทรศัพท์อยู่ในมือ","a shaded wooden porch","gray polo shirt and shorts",listOf("holds his phone while checking his pockets","looks around the porch","notices the phone already in his hand","smiles and raises the phone"),"หาโทรศัพท์จนเหนื่อย ที่แท้อยู่ในมือ"),
        Sketch("พัดลมเป่าผิดทาง","a village living room","beige T-shirt and shorts",listOf("sits beside a fan","switches it on","notices the fan blowing toward the wall","turns it toward himself and smiles"),"เปิดพัดลมให้กำแพงเย็นก่อน"),
        Sketch("เก็บผ้าหนีฝน","a covered village laundry area","green polo shirt and trousers",listOf("notices clouds above the laundry","gathers the dry clothes","a single drop lands on his nose","steps under the roof and grins"),"เก็บผ้าทัน แต่ตัวเองเกือบไม่ทัน")
    )
    private val allSketches get()=sketches+extraSketches
    fun createFresh(seconds:Int,topic:String,seed:Int,previous:List<String>):JSONObject {
        val pool=allSketches.indices.filter { allSketches[it].title !in previous }
        val selected=if(pool.isNotEmpty()) pool[Math.floorMod(seed,pool.size)] else {
            val last=previous.firstOrNull()
            val available=allSketches.indices.filter { allSketches[it].title!=last }
            available[Math.floorMod(seed,available.size)]
        }
        return create(seconds,topic,selected)
    }
    fun fingerprint(post:JSONObject):String {
        val scenes=post.getJSONArray("scenes")
        return (0 until scenes.length()).joinToString(" ") { scenes.getJSONObject(it).optString("action") }
            .lowercase(java.util.Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+")," ").trim()
    }
    private fun tokens(text:String):Set<String> = text.lowercase(java.util.Locale.ROOT)
        .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length>2 && it !in setOf("the","and","then","his","her","with","him","its","toward") }.toSet()
    private val concepts=mapOf(
        "search" to listOf("searches","searching","looks for","looking for","checks his pocket"),
        "discover" to listOf("notices","spots","discovers","finds","recognizes"),
        "observe" to listOf("looks at","examines","observes","watches","inspects"),
        "amused" to listOf("laughs","grins","smiles","chuckles"),
        "move" to listOf("moves","shifts","slides","relocates"),
        "stop" to listOf("stops","pauses","halts"),
        "retrieve" to listOf("picks up","lifts","takes hold of"),
        "place" to listOf("places","sets down","puts down","lays"),
        "open" to listOf("opens","unfolds","unwraps"),
        "close" to listOf("closes","folds","shuts"),
        "sound" to listOf("hears","listens","a noise","a sound"),
        "wind" to listOf("breeze","wind","gust"),
        "water" to listOf("water","wet patch","puddle"),
        "phone" to listOf("phone","smartphone","mobile handset"),
        "chair" to listOf("chair","seat","stool")
    )
    private fun conceptTokens(post:JSONObject):Set<String> {
        var normalized=fingerprint(post)
        concepts.forEach { (concept,phrases) ->
            phrases.sortedByDescending { it.length }.forEach { phrase ->
                normalized=normalized.replace(Regex("\\b"+Regex.escape(phrase)+"\\b"),concept)
            }
        }
        return tokens(normalized)
    }
    fun conceptSimilarity(a:JSONObject,b:JSONObject):Double {
        val x=conceptTokens(a); val y=conceptTokens(b)
        if(x.isEmpty() || y.isEmpty()) return 0.0
        return x.intersect(y).size.toDouble()/x.union(y).size
    }
    fun similarity(a:JSONObject,b:JSONObject):Double {
        val x=tokens(fingerprint(a)); val y=tokens(fingerprint(b))
        if(x.isEmpty() || y.isEmpty()) return 0.0
        return maxOf(x.intersect(y).size.toDouble()/x.union(y).size,conceptSimilarity(a,b))
    }
    fun quality(post:JSONObject,history:List<JSONObject>):JSONObject {
        val scenes=post.getJSONArray("scenes")
        val actions=(0 until scenes.length()).map { scenes.getJSONObject(it).getString("action") }
        val first=actions.first().substringBefore(";")
        val last=actions.last().substringAfterLast(";").trim().removePrefix("then ")
        val similarity=history.maxOfOrNull { runCatching { similarity(post,it) }.getOrDefault(0.0) } ?: 0.0
        val score=JSONObject()
        val timeline=(0 until scenes.length()).mapNotNull { scenes.getJSONObject(it).optJSONArray("audio_timeline") }
        val events=timeline.flatMap { arr -> (0 until arr.length()).map { arr.getJSONObject(it) } }
        val speech=events.filter { it.optString("type") in listOf("dialogue","narration") }
        val validAudio=timeline.size==scenes.length() && timeline.all { runCatching { ShortAudioDirector.validate(it) }.isSuccess }
        val beats=actions.flatMap { it.split(";") }.map { it.trim().removePrefix("then ") }
        val evidence=ShortCausal.inspect(post.optJSONObject("writerInput"))
        val lines=speech.map { it.optString("text") }
        val finalReaction=ShortBeatRules.emotion(last) || ShortBeatRules.emotion(scenes.getJSONObject(scenes.length()-1).optString("end_state"))
        val visualResolution=evidence.result && validAudio && finalReaction
        val variety=tokens(fingerprint(post)).filterNot { word->word.any { it in 'ก'..'๙' } }.toSet()+
            ShortCausal.thaiWords(actions.joinToString(" "))
        val semanticIssues=JSONArray()
        val input=post.optJSONObject("writerInput")
        // Only flag unambiguous isolated animal addresses. Multi-species and ordinary Thai verbs are not errors.
        if(input!=null) {
            val visual=(1..4).joinToString(" ") { i -> input.optString("beat$i")+" "+input.optString("start$i")+" "+input.optString("end$i") }
            val species=listOf("goat" to "แพะ","sheep" to "แกะ","dog" to "สุนัข","cat" to "แมว",
                "chicken" to "ไก่","duck" to "เป็ด","buffalo" to "ควาย","cow" to "วัว")
            val present=species.filter { (en,_) ->
                Regex("\\b"+en+(if(en=="sheep" || en=="buffalo") "" else "s?")+"\\b",RegexOption.IGNORE_CASE).containsMatchIn(visual) || (en!="sheep" && visual.contains(species.first { it.first==en }.second))
            }
            if(present.size==1) {
                val expected=present.single()
                for(i in 1..4) {
                    val line=input.optString("speech$i").substringAfter(":").trim().trimEnd('!','?','…','.').trim()
                    val addressed=species.firstOrNull { (_,th) ->
                        Regex("^(?:(?:โอ้|เฮ้ย|อ้าว|อุ๊ย|นี่)[! ,]*|เจ้า)?"+th+"$").matches(line)
                    }
                    if(addressed!=null && addressed!=expected)
                        semanticIssues.put(JSONObject().put("code","SPECIES_MISMATCH").put("severity","CRITICAL")
                            .put("field","speech$i").put("beat",i).put("evidence",line)
                            .put("correction","Use the correct animal name: "+expected.second))
                }
            }
        }
        // Surface deterministic causal defects as repairable semantic evidence, not just a score deduction.
        for((beat,reason) in evidence.conflicts) {
            semanticIssues.put(JSONObject().put("code","CAUSAL_STATE_CONFLICT").put("severity","CRITICAL")
                .put("field","beat$beat").put("beat",beat).put("evidence",input?.optString("beat$beat").orEmpty())
                .put("correction",reason))
        }
        // Explicit hand anatomy is a narrow high-confidence check; avoid guessing about implied motion.
        if(input!=null) {
            val context=(listOf(post.optString("topic"),input.optString("title"),input.optString("support"))+
                (1..4).map { input.optString("beat$it")+" "+input.optString("start$it")+" "+input.optString("end$it") }).joinToString(" ")
            val fantasy=Regex("(?i)\\b(?:anthropomorphic|humanoid|magical|magic|enchanted|cartoon|costume|robot|prosthetic|fantasy)\\b|แฟนตาซี|เวทมนตร์|การ์ตูน").containsMatchIn(context)
            val impossible=Regex("(?i)\\b(?:goat|sheep|cow|buffalo|chicken|duck|dog|cat)\\s+(?:grabs?|picks? up|holds?|lifts?|carries?)\\b[^.!?;]{0,100}\\b(?:with|in|using)\\s+(?:its|his|her)\\s+(?:human\\s+)?hands?\\b")
            if(!fantasy) for(i in 1..4) {
                val action=input.optString("beat$i")
                if(impossible.containsMatchIn(action)) semanticIssues.put(JSONObject().put("code","ANIMAL_HAND_ACTION")
                    .put("severity","CRITICAL").put("field","beat$i").put("beat",i).put("evidence",action)
                    .put("correction","Use a species-appropriate action such as nudging or carrying with its mouth, and align the resulting prop state."))
            }
        }
        if(input!=null) {
            ShortGroundedReview.issues(input).forEach { semanticIssues.put(it) }
            ShortStoryEvidence.issues(input).forEach { semanticIssues.put(it) }
        }
        val reasons=JSONObject()
        fun rule(key:String,points:Int,ok:Boolean,fix:String,partial:Int=0) {
            score.put(key,score.optInt(key)+(if(ok) points else partial))
            if(!ok) reasons.put(key,listOf(reasons.optString(key),fix).filter { it.isNotEmpty() }.joinToString(" • "))
        }
        rule("hook",5,first.length in 8..110,"ความยาวช่วงเปิดอยู่นอกช่วง 8–110 ตัวอักษร ปรับความยาวจังหวะแรก")
        rule("hook",10,ShortBeatRules.hook(first) || evidence.accident,"ไม่พบเหตุเปิดที่ชัด ระบุตัวละครและสิ่งที่สังเกตหรือกำลังพยายามทำ")
        rule("creativity",5,variety.size>=12,"คำสำคัญต่างกันไม่ถึง 12 คำ เพิ่มรายละเอียดการกระทำ",2)
        rule("creativity",5,beats.distinct().size>=4,"จังหวะต่างกันไม่ครบ 4 ช่วง แก้เฉพาะช่วงซ้ำ")
        rule("retention",8,actions.all { it.length<=240 },"มีฉากยาวเกิน 240 ตัวอักษร ย่อการกระทำ")
        val changed=first.trim()!=last.trim()
        rule("retention",7,changed && !evidence.repeated,"ต้นและท้ายซ้ำกันหรือทำสิ่งของตกซ้ำ ให้เหตุการณ์คืบหน้า")
        rule("payoff",7,last.isNotBlank() && changed,"ขาดตอนจบที่ต่างจากตอนเปิด ระบุผลของเหตุการณ์")
        val chain=input?.let { ShortStructuredEvidence.parse(it) }
        val frameErrors=input?.let { ShortOutcome.conflicts(it) }.orEmpty()
        for((i,reason) in frameErrors) semanticIssues.put(JSONObject().put("code","UNSHOWN_STATE_CHANGE")
            .put("severity","CRITICAL").put("field","beat$i").put("beat",i)
            .put("evidence",input?.optString("end$i")).put("correction",reason))
        val grounded=input!=null && beats==(1..4).map { input.optString("beat$it").trim() } &&
            scenes.getJSONObject(scenes.length()-1).optString("end_state")==input.optString("end4")
        val observed=grounded && input!=null && ((chain!=null && ShortOutcome.changed(input,chain)) ||
            ShortReclaimedProp.resolved(input) || ShortContentChange.resolved(input))
        val direct=ShortBeatRules.ending(first,last,scenes.getJSONObject(scenes.length()-1).optString("end_state"),post.optJSONObject("writerInput")?.optString("prop").orEmpty())
        val resolvedEnding=frameErrors.isEmpty() && (observed || (direct && chain==null) || evidence.result || (input!=null && (ShortStoryEvidence.negativePayoff(input) || ShortStructuredEvidence.repairPayoff(input) || ShortStructuredEvidence.causalPayoff(input))))
        rule("payoff",8,resolvedEnding,"ไม่พบผลลัพธ์ชัดเจน แสดงการแก้ปัญหาหรือผลพลิกผัน")
        if(input!=null && post.optString("engine")=="Hybrid" && (1..4).all { input.optString("beat$it").isNotBlank() } && !resolvedEnding) semanticIssues.put(JSONObject().put("code","UNRESOLVED_PAYOFF").put("severity","CRITICAL").put("field","beat4").put("beat",4).put("evidence",last).put("diagnosis",if(ShortReclaimedProp.needsSetup(input)) "UNLINKED_RECOVERY_GOAL" else if(chain==null) "MISSING_OR_STALE_EVIDENCE" else "UNPROVEN_CONSEQUENCE").put("correction","Show an observable consequence answering the original setup; do not substitute an unrelated action or a reaction alone."))
        rule("dialogue",5,(0 until semanticIssues.length()).none { semanticIssues.getJSONObject(it).optString("code")=="SPECIES_MISMATCH" } && ((speech.isNotEmpty() && !ShortCausal.weakSpeech(lines)) || visualResolution),"ใช้บทพูดที่สื่อเหตุหรือผล หรือแสดงมุกด้วยภาพและปฏิกิริยาที่ชัด")
        rule("dialogue",5,(speech.isNotEmpty() || visualResolution) && speech.all { it.optString("text").any { c -> c in '\u0E00'..'\u0E7F' } },"บทพูดภาษาไทยไม่ครบ ใช้ภาษาไทยทุกประโยค")
        rule("audio",5,validAudio,"ไทม์ไลน์เสียงไม่ครบหรือผิดเวลา ตรวจทุกฉาก")
        rule("audio",5,events.any { it.optString("type")=="effect" } && events.any { it.optString("type")=="music" },"เสียงประกอบหรือดนตรีไม่ครบ ตรวจทั้งสองประเภท")
        rule("originality",10,similarity<0.6,"ความคล้ายถึงเกณฑ์ซ้ำ เปลี่ยนการกระทำให้ต่ำกว่า 60%",if(similarity>=0.85) 0 else 5)
        rule("emotionalImpact",5,finalReaction,"ไม่พบปฏิกิริยาท้ายเรื่อง แสดงอารมณ์ผ่านสีหน้าหรือท่าทาง",2)
        rule("timing",5,validAudio && actions.all { it.split(";").size<=4 },"เสียงผิดเวลาหรือเกิน 4 จังหวะต่อฉาก ลดจำนวนจังหวะและตรวจเสียง")
        val conflicts=ShortBeatRules.conflicts(scenes)
        val jumps=ShortTransitions.jumps(post)
        rule("continuity",5,frameErrors.isEmpty() && evidence.conflicts.isEmpty() && (0 until semanticIssues.length()).none { semanticIssues.getJSONObject(it).optString("code")=="ANIMAL_HAND_ACTION" } && jumps.isEmpty() && conflicts.isEmpty() && runCatching { validate(post) }.isSuccess,if(frameErrors.isNotEmpty()) frameErrors.values.joinToString() else if(evidence.conflicts.isNotEmpty()) evidence.conflicts.entries.joinToString(" • ") { "จังหวะ "+it.key+" "+it.value } else if(jumps.isNotEmpty()) "กฎยังยืนยันการเคลื่อนย้ายไม่ได้ในจังหวะ "+jumps.joinToString()+" ระบุผู้กระทำ วิธีเคลื่อนย้าย และสิ่งของ"+ShortPropMotion.detail(post,jumps) else if(conflicts.isEmpty()) "โครงสร้างไม่ผ่าน ตรวจสถานะจบและเริ่มฉากถัดไป" else "การใช้มือขัดกับสถานะต้นฉาก "+conflicts.joinToString { (it+1).toString() })
        val total=score.keys().asSequence().sumOf { score.getInt(it) }
        return JSONObject().put("semanticIssues",semanticIssues).put("criticalSemanticErrors",semanticIssues.length()).put("score",total).put("criteria",score).put("reasons",reasons).put("maxActionTokenSimilarity",similarity)
            .put("opening",first).put("ending",last).put("language",ShortBeatRules.language(actions.joinToString(" ")))
            .put("beatRules","transitions-4").put("method","heuristic structural, lexical and synonym-concept assessment; not predicted views or semantic AI rating")
            .put("rubricVersion",2).put("target",90).put("targetMet",total>=90 && similarity<0.6 && score.getInt("continuity")==5 && semanticIssues.length()==0)
    }
    fun assess(post:JSONObject,history:List<JSONObject>):JSONObject =
        post.put("quality",quality(post,history))
    fun procedural(seconds:Int,topic:String,seed:Int,history:List<JSONObject>):JSONObject {
        val category=ShortStoryIdeas.resolve(topic,seed)
        var best:JSONObject?=null
        var bestRank=Double.NEGATIVE_INFINITY
        repeat(81) { offset ->
            val (sketch,starts)=ShortStoryIdeas.candidate(category,Math.floorMod(seed,81)+offset)
            val draft=assess(build(seconds,category,sketch,starts,"Kotlin"),history)
            val q=draft.getJSONObject("quality")
            val similarity=q.getDouble("maxActionTokenSimilarity")
            val rank=q.getInt("score")-similarity*100
            if(rank>bestRank) { best=draft; bestRank=rank }
            if(similarity<0.6 && q.getBoolean("targetMet")) return draft.put("originality","low lexical/concept overlap with history").put("attempts",offset+1)
        }
        val selected=requireNotNull(best)
        val similarity=selected.getJSONObject("quality").getDouble("maxActionTokenSimilarity")
        return selected.put("originality",if(similarity>=0.6) "possible plot repeat; catalogue limited" else "low lexical overlap with history").put("attempts",81)
    }
    fun validate(post:JSONObject):JSONObject {
        val scenes=post.getJSONArray("scenes")
        val seconds=post.getInt("seconds")
        require(seconds in durations && scenes.length()==seconds/8)
        require(post.optString("title").isNotBlank() && post.optString("caption").isNotBlank())
        for(i in 0 until scenes.length()) {
            val scene=scenes.getJSONObject(i)
            if(post.optString("engine")=="Hybrid") require(listOf("action","start_state","end_state").all {
                ShortCausal.visualOnly(scene.optString(it))
            }) { "แยกบทพูดออกจากภาพ" }
            require(scene.getInt("scene")==i+1 && scene.getInt("duration_seconds")==8)
            require(scene.optString("action").isNotBlank() && scene.optString("start_state").isNotBlank() && scene.optString("end_state").isNotBlank())
            require(scene.getString("image_prompt").contains("FACE-ONLY MASTER") && scene.getString("flow_prompt").contains("exactly 8 seconds"))
            scene.optJSONArray("audio_timeline")?.let(ShortAudioDirector::validate)
            if(i>0) require(scenes.getJSONObject(i-1).getString("end_state")==scene.getString("start_state"))
        }
        return post.put("structuralValidation","PASS").put("storyFingerprint",fingerprint(post))
    }
    fun hybridSchema(explicitEnds:Boolean=true):JSONObject {
        val string=JSONObject().put("type","string")
        val fields=listOf("title","location","outfit","caption","start1","start2","start3","start4","beat1","beat2","beat3","beat4")
        val properties=JSONObject()
        fields.forEach { properties.put(it,string) }
        val audioFields=listOf("support","speech1","speech2","speech3","speech4")+(if(explicitEnds) ShortTransitions.ends+ShortTransitions.ledger else emptyList())
        audioFields.forEach { properties.put(it,string) }
        return JSONObject().put("type","object").put("properties",properties).put("required",JSONArray(fields+audioFields))
    }
    fun hybridPrompt(topic:String,seconds:Int,previous:List<String>,revision:Boolean=false):String =
        (if(revision) "Repair the supplied" else "Create an original")+" safe Thai village short story suited to the selected genre starring นายเปีย บ้านคลองขุด. Topic: "+topic+
        ". Total "+seconds+" seconds, four concise chronological beats grouped into "+(seconds/8)+
        " shots of eight seconds. Plan and self-check the entire causal chain silently before replying. Track each prop's location and holder throughout. If a prop changes hands or location, show the physical transfer in that beat, naming the prop. Never teleport a prop into the next frame. Use one simple active clause per transfer: actor + physical verb + the exact prop + destination. For example, PIA picks up the jar from the table. Avoid pronouns in transfers. Make the end state show the resulting holder or location. Set prop to the exact short noun of the principal moving object. place0 is its initial holder or location, place1..4 its holder or location after each beat. Reuse exactly the same label when unchanged. When it changes, the beat must name that exact prop and describe the transfer. If no moving object, use empty strings for all six fields. Register each supporting person or animal once only in support. Separate the setup, the trigger, what the actor does about it and the outcome. A smile alone is not a resolution. Beat 1: show the actor noticing an unexpected problem or pursuing a concrete goal. Beat 2: show its cause. Beat 3: escalate or reverse it through a plausible action. Beat 4: show a visible consequence resolving the setup and a separate natural facial or physical response by the actor. Give each action an explicit subject. Keep props, free hands, travel time and wardrobe plausible, never begin a frame with its action already completed. Use English for visual directions and Thai only for title, caption and spoken words. No keyword lists. Hook within the first two seconds, clear payoff, no misleading claims, use observable events for knowledge and caution categories, avoid spoilers in caption. Return JSON only. Thai title and Thai caption with hashtags, English location, outfit, start1 (physical state before beat 1), beat1..4 (short physical action). Same wardrobe and location throughout. Return support (English stable appearance, clothes and distinct voice or empty), speech1..4 (one short Thai utterance per beat, format PIA: text, SUPPORT: text, NARRATOR: text, or empty). Keep each utterance under 12 Thai letters for an 8-second total; never invent unsupported facts. For each beat i write end1..4, the short visible state actually produced by that action. Each end is the exact opening frame for the next beat. Supply each boundary once only. Never repeat an end as a separate starting field. No semicolons inside a beat. End4 must name the final visible result. Avoid previous titles: "+previous.take(20).joinToString(" | ")
    fun fromHybrid(seconds:Int,topic:String,answer:JSONObject):JSONObject {
        val fields=listOf("title","location","outfit","caption","start1","start2","start3","start4","beat1","beat2","beat3","beat4")
        fields.forEach { require(answer.optString(it).isNotBlank() && answer.optString(it).length<=1500) { "ข้อมูล AI ไม่ครบ: "+it } }
        if(ShortTransitions.ends.any { answer.has(it) }) ShortTransitions.validate(answer)
        val sketch=Sketch(answer.getString("title"),answer.getString("location"),answer.getString("outfit"),(1..4).map { answer.getString("beat"+it) },answer.getString("caption"))
        return build(seconds,topic,sketch,(1..4).map { answer.getString("start"+it) },"Hybrid",answer)
    }
    fun create(seconds:Int,topic:String,seed:Int):JSONObject {
        require(seconds in durations)
        val sketch=allSketches[Math.floorMod(seed,allSketches.size)]
        val starts=when(sketch.title) {
            "หลบฝนผิดที่" -> listOf("outside the shop in the rain, before running","at the shop entrance, before stopping","under the awning, before the first drip","hair just wet, before looking up")
            "เก้าอี้เจ้าปัญหา" -> listOf("beside the porch, before walking to the chair","beside the chair, before dusting it","beside the chair with a cat hidden on the seat, before noticing it","looking at the cat, before stepping aside")
            "กาแฟผิดแก้ว" -> listOf("at the coffee stall entrance, before approaching","beside the counter, before reaching","holding the cup, before sipping","holding the cup with a surprised expression, before reading its label")
            else -> listOf("at the location before the first action", "immediately after "+sketch.beats[0], "immediately after "+sketch.beats[1], "immediately after "+sketch.beats[2])
        }
        return build(seconds,topic,sketch,starts,"Kotlin")
    }
    private fun build(seconds:Int,topic:String,sketch:Sketch,starts:List<String>,engine:String,answer:JSONObject?=null):JSONObject {
        require(seconds in durations)
        val groups=when(seconds) { 8 -> listOf(0..3); 16 -> listOf(0..1,2..3); 24 -> listOf(0..0,1..2,3..3); else -> (0..3).map { it..it } }
        val scenes=JSONArray()
        val direction=ShortStoryDirection.choose(topic,sketch.title,sketch.beats)
        val baseAudio=ShortAudioDirector.plan(sketch.title,topic,sketch.caption,sketch.beats)
        val audioPlan=if(answer!=null) ShortAudioDirector.fromHybrid(baseAudio,answer) else baseAudio
        groups.forEachIndexed { index, range ->
            val first=range.first
            val action=range.joinToString("; then ") { sketch.beats[it] }
            val end=answer?.optString("end"+(range.last+1))?.takeIf { it.isNotBlank() } ?: if(range.last<3) starts[range.last+1] else "immediately after "+sketch.beats.last()
            val context="นายเปีย บ้านคลองขุด, ${sketch.location}, ${sketch.outfit}"
            val initialProp=ShortGroundedReview.propState(answer,first)
            val finalProp=ShortGroundedReview.propState(answer,range.last+1)
            val audio=ShortAudioDirector.timeline(audioPlan,range)
            val image="Generate ONE photorealistic vertical 9:16 image, 1080 x 1920. START STATE only. FACE-ONLY MASTER: preserve the attached original face, hairstyle and natural skin tone. $context. CAST: ${audioPlan.cast}. Never transfer PIA MASTER to supporting characters. ${starts[first]}. $initialProp Eye-level cinematic framing, consistent natural lighting, clothing and location. No text or watermark. Do not depict the completed action."
            val flow="Use the attached first frame. Vertical 9:16, exactly 8 seconds, one continuous shot. $context. START STATE: ${starts[first]}. $initialProp Action: $action. END STATE: $end. $finalProp Maintain identity, clothing, location and continuity. CAST: ${audioPlan.cast}. AUDIO TIMELINE: ${ShortAudioDirector.prompt(audio)}. Only the current speaking character moves lips; narration has no lip-sync. Preserve voice identities. No subtitles. ${ShortStoryDirection.scene(direction,index==0,index==groups.lastIndex)} End on the specified state."
            scenes.put(JSONObject().put("scene",index+1).put("duration_seconds",8).put("action",action).put("start_state",starts[first]).put("end_state",end).put("image_prompt",image).put("flow_prompt",flow).put("audio_timeline",audio))
        }
        return JSONObject().put("id",UUID.randomUUID().toString()).put("createdAt",System.currentTimeMillis()).put("topic",topic).put("categoryId",ShortStoryIdeas.categoryId(topic)).put("cast",audioPlan.cast).put("storyMechanism",direction.id).put("title",sketch.title).put("seconds",seconds).put("engine",engine).put("aspect_ratio","9:16").put("caption",ShortBeatRules.caption(PublicContentPolicy.withoutOwnerTags(sketch.caption)+"\n\n#"+topic.replace(Regex("\\s+"),"")+" #คลิปสั้น")).put("scenes",scenes)
    }
}
