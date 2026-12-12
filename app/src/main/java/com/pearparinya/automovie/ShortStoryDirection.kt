package com.pearparinya.automovie

/** Genre-compatible directing techniques; never changes the authored physical event sequence. */
internal object ShortStoryDirection {
    data class Technique(val id:String,val camera:String,val hook:String,val reaction:String,val finish:String)
    val techniques=listOf(
        Technique("deadpan","static medium two-shot or single","open on a serious expression in an absurd situation","hold a neutral expression after the joke","hold the deadpan reaction"),
        Technique("misunderstanding","eye-level medium shot","show the ambiguous object or situation first","show recognition only after the reveal","hold the corrected understanding"),
        Technique("expectation_reality","stable medium-wide shot","establish the expected outcome visually","contrast the actual outcome with the expectation","hold the unexpected result"),
        Technique("role_reversal","medium-wide composition","establish who appears in control","show the reversal in the existing action","hold the changed balance"),
        Technique("comedy_fail","medium shot with visible hands","show the attempted simple task","hold a brief embarrassed reaction","show the harmless outcome"),
        Technique("surprise_reveal","gentle motivated pan","frame the initial clue without hiding required objects","let the visible reveal motivate the reaction","hold on the revealed object"),
        Technique("verbal","medium two-shot when two speakers are present","start with the first speaker's question","hold the listener's reaction after the punchline","leave a beat after the final line"),
        Technique("visual","medium-wide shot","make the relevant object readable in the first frame","show the visual contrast clearly","hold the completed visual gag"),
        Technique("running_gag","locked composition","establish the repeated motif","emphasize repetition already present in the action","hold the final variation"),
        Technique("parody","stable symmetrical medium shot","frame the ordinary task with mock seriousness","contrast serious delivery with mundane action","hold the comic contrast"),
        Technique("emotional_twist","gentle eye-level push","show the meaningful object or relationship","allow a natural change in expression","hold the emotional resolution"),
        Technique("mystery_reveal","slow motivated pan","show a visible clue in the opening","react only when the clue is resolved","hold the actual explanation or unresolved fictional clue"),
        Technique("problem_solution","medium shot with hands visible","show the concrete problem immediately","show the result of the solution","hold the resolved state"),
        Technique("before_after","locked medium-wide shot","make the initial state clear","show the changed state without a jump cut","hold the changed result"),
        Technique("myth_busting","stable observational shot","show the actual question or observation","compare only what the scene demonstrates","avoid unsupported generalizations"),
        Technique("pov","over-shoulder or eye-level medium shot","show what PIA is attending to","return attention to his natural reaction","hold the observed result"),
        Technique("mini_drama","eye-level medium composition","show the relationship or conflict","allow the response to follow the event","hold the resolution without adding an event"),
        Technique("seamless_loop","locked camera","establish the opening pose and framing","follow the authored return to the opening pose","match the opening framing if the action truly returns")
    )
    private val mapping=mapOf(
        "ตลกขบขัน" to listOf(0,4,7,9), "ตลกหักมุม" to listOf(1,2,5),
        "ตลกกวน ๆ บทสนทนา" to listOf(6,0,1), "สัตว์เลี้ยงแสนฮา" to listOf(3,7,2),
        "เรื่องไม่คาดคิด" to listOf(5,2), "ชีวิตประจำวัน" to listOf(15,13),
        "เรื่องใกล้ตัวที่โดนใจ" to listOf(15,10), "ครอบครัวและความสัมพันธ์" to listOf(16,10),
        "วิถีชีวิตชุมชน" to listOf(12,13), "อาหารและของกิน" to listOf(15,13),
        "สะท้อนสังคม" to listOf(12,16), "ซาบซึ้งกินใจ" to listOf(10,16),
        "ข้อคิดชีวิต" to listOf(12,10), "ละครสั้นเข้มข้น" to listOf(16,10),
        "เรื่องเล่าย้อนความทรงจำ" to listOf(10,15), "สยองขวัญ" to listOf(11,8),
        "ลึกลับชวนสงสัย" to listOf(11,5), "ความรู้ที่คาดไม่ถึง" to listOf(14,15),
        "เตือนภัยใกล้ตัว" to listOf(12,14), "เทคนิคและเคล็ดลับ" to listOf(12,13),
        "เทคโนโลยีและไอที" to listOf(12,14), "การทดลองและความท้าทาย" to listOf(14,13),
        "กระแสและเทรนด์" to listOf(13,15)
    )
    fun choose(topic:String,title:String,beats:List<String>):Technique {
        val last=beats.lastOrNull().orEmpty()
        if(last.contains("returns to the opening pose",ignoreCase=true)) return techniques[17]
        val choices=mapping[topic] ?: listOf(15)
        return techniques[choices[Math.floorMod(title.hashCode(),choices.size)]]
    }
    fun scene(t:Technique,first:Boolean,last:Boolean):String =
        "Camera: "+t.camera+". "+(if(first) "Opening: "+t.hook+". " else "Continue from previous end state. ")+
            (if(last) "Reaction: "+t.reaction+". Finish: "+t.finish+". " else "")+
            "Do not add new physical actions, characters or dialogue; retain the authored beats and audio timeline."
}
