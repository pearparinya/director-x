package com.pearparinya.automovie

/** Compatible situation/action bundles, not independent random props and actions. */
internal object ShortStoryIdeas {
    private val legacyCategories=listOf("ตลกขบขัน","ตลกหักมุม","เรื่องไม่คาดคิด","ชีวิตประจำวัน","เรื่องใกล้ตัวที่โดนใจ","สะท้อนสังคม","ซาบซึ้งกินใจ","ข้อคิดชีวิต","สยองขวัญ","ลึกลับชวนสงสัย","ความรู้ที่คาดไม่ถึง","เตือนภัยใกล้ตัว","วิถีชีวิตชุมชน","สุ่มเนื้อหาอัจฉริยะ")
    val categories=listOf("ตลกขบขัน","ตลกหักมุม","ตลกกวน ๆ บทสนทนา","สัตว์เลี้ยงแสนฮา","เรื่องไม่คาดคิด","ชีวิตประจำวัน","เรื่องใกล้ตัวที่โดนใจ","ครอบครัวและความสัมพันธ์","วิถีชีวิตชุมชน","อาหารและของกิน","สะท้อนสังคม","ซาบซึ้งกินใจ","ข้อคิดชีวิต","ละครสั้นเข้มข้น","เรื่องเล่าย้อนความทรงจำ","สยองขวัญ","ลึกลับชวนสงสัย","ความรู้ที่คาดไม่ถึง","เตือนภัยใกล้ตัว","เทคนิคและเคล็ดลับ","เทคโนโลยีและไอที","การทดลองและความท้าทาย","กระแสและเทรนด์","สุ่มเนื้อหาอัจฉริยะ")
    fun categoryId(topic:String):String = "CAT%02d".format(java.util.Locale.ROOT,categories.indexOf(topic).coerceAtLeast(0)+1)
    private val groups=listOf(
        40 to listOf(0,1,2,4),20 to listOf(5,6,7,8),15 to listOf(10,11,12,13,14),
        10 to listOf(17,18,19,20),5 to listOf(15,16),10 to listOf(3,9,21,22)
    )
    data class Idea(val title:String,val place:String,val start:String,val actions:List<String>,val caption:String)
    private val venues=listOf("a shaded Thai village porch","a quiet village courtyard","a covered community pavilion")
    private val clothes=listOf("navy polo shirt and dark trousers","cream casual shirt and dark trousers","gray T-shirt and dark trousers")
    private data class Motif(val thai:String,val english:String)
    private val props=listOf(Motif("เก้าอี้","wooden chair"),Motif("ตะกร้า","woven basket"),Motif("กล่อง","small cardboard box"))
    private val keepsakes=listOf(Motif("รูปถ่ายเก่า","old photograph"),Motif("สมุดเก่า","old notebook"),Motif("เสื้อเก่า","folded old shirt"))
    private val safeObjects=listOf(Motif("หนังสือ","book"),Motif("ขวดน้ำปิดฝา","closed water bottle"),Motif("สมุด","notebook"))
    fun resolve(topic:String,seed:Int):String {
        if(topic!=categories.last()) return topic.takeIf { it in categories } ?: categories.first()
        var ticket=Math.floorMod(seed,100)
        for((weight,indices) in groups) {
            if(ticket<weight) return categories[indices[Math.floorMod(seed/100,indices.size)]]
            ticket-=weight
        }
        return categories.first()
    }
    /** Opt-in recorded engagement only; sparse categories stay in the normal rotation. */
    fun resolveWithFeedback(topic:String,seed:Int,posts:List<org.json.JSONObject>,seconds:Int?=null):String {
        if(topic!=categories.last()) return resolve(topic,seed)
        val measured=IntelligenceAdaptiveLearning.latestPosts(posts).filter {
            IntelligenceAdaptiveLearning.validMeasurement(it) && it.getJSONObject("engagement").optDouble("reach")>0 &&
                (seconds==null || (it.optInt("seconds")==seconds && it.optString("id").isNotBlank()))
        }
        val eligible=measured.groupBy { it.optString("topic") }.filterKeys { it in categories.dropLast(1) }
            .filterValues { rows -> SocialEngagementLearning.summary(rows).let { IntelligenceAdaptiveLearning.eligibleTheme(it.count,it.reach) } }
        // Keep exploration even when a measured category has a higher observed share rate.
        if(eligible.isEmpty() || Math.floorMod(seed,3)==0) return resolve(topic,seed)
        val recent=posts.filter { it.optLong("createdAt")>0 }.sortedByDescending { it.optLong("createdAt") }.distinctBy { it.optString("id") }.take(2)
        val repeated=recent.firstOrNull()?.optString("topic")?.takeIf { t -> recent.size==2 && recent.last().optString("topic")==t }
        val ranked=eligible.entries.sortedWith(compareByDescending<Map.Entry<String,List<org.json.JSONObject>>> { observedScore(it.value) }.thenBy { it.key })
        return ranked.firstOrNull { it.key!=repeated }?.key
            ?: categories.dropLast(1).filter { it!=repeated }.let { it[Math.floorMod(seed,it.size)] }
    }
    /** Ranking of measured results, not a prediction. Missing optional measures do not become zero observations. */
    fun observedScore(rows:List<org.json.JSONObject>):Double {
        val valid=IntelligenceAdaptiveLearning.latestPosts(rows).filter(IntelligenceAdaptiveLearning::validMeasurement)
        val summary=SocialEngagementLearning.summary(valid)
        val reach=summary.reach
        if(reach<=0) return 0.0
        // Preserve the legacy score when only reach, shares and likes are recorded.
        // Optional signals contribute only when a measured denominator is available.
        var weighted=0.8*(summary.shareRate ?: 0.0).coerceIn(0.0,1.0)+0.2*(summary.likeRate ?: 0.0).coerceIn(0.0,1.0)
        var weight=1.0
        fun addSignal(w:Double, metric:(org.json.JSONObject,org.json.JSONObject)->Double?) {
            val samples=valid.mapNotNull { post ->
                val e=post.optJSONObject("engagement") ?: return@mapNotNull null
                metric(post,e)?.takeIf { it.isFinite() && it>=0 }?.coerceIn(0.0,1.0)
            }
            if(samples.size>=2) { weighted+=w*samples.average(); weight+=w }
        }
        fun ratio(e:org.json.JSONObject,n:String,d:String):Double? {
            val numerator=ShortFeedback.measurement(e,n) ?: return null
            val denominator=ShortFeedback.measurement(e,d) ?: return null
            return if(numerator.isFinite() && numerator>=0 && denominator.isFinite() && denominator>0) numerator/denominator else null
        }
        addSignal(0.15) { _,e -> ratio(e,"comments","reach") }
        addSignal(0.10) { _,e -> ratio(e,"views","reach") }
        addSignal(0.15) { _,e -> ratio(e,"followers","reach") }
        addSignal(0.10) { _,e -> ratio(e,"revenueBaht","reach")?.let { it/(1.0+it) } }
        addSignal(0.20) { p,e -> ratio(e,"watchTimeSeconds","views")?.let { if(p.optInt("seconds")>0) it/p.optInt("seconds") else null } }
        addSignal(0.25) { p,e -> if(p.optInt("seconds")>0) ShortFeedback.measurement(e,"averageViewDurationSeconds")?.div(p.optInt("seconds")) else null }
        addSignal(0.30) { _,e -> ShortFeedback.measurement(e,"completionRate") }
        addSignal(0.15) { _,e -> ratio(e,"rewatches","views") }
        return weighted/weight
    }
    fun candidate(topic:String,seed:Int):Pair<SocialShortVideo.Sketch,List<String>> {
        val n=Math.floorMod(seed,81)
        val p=props[n%3]; val k=keepsakes[n%3]; val obj=safeObjects[n%3]
        val place=venues[(n/3)%3]
        val outfit=clothes[(n/9)%3]
        val category=resolve(topic,seed)
        ViralStoryLibrary.candidate(category,n)?.let { return it }
        val base=when(category) {
            legacyCategories[0] -> Idea("ของหายอยู่ตรงหน้า • "+p.thai,place,"looking around with the "+p.english+" directly beside him",listOf("looks left in confusion","looks right","spots the "+p.english+" beside him","smiles at his own mistake"),"บางทีสิ่งที่ตามหา ก็อยู่ใกล้กว่าที่คิด")
            legacyCategories[1] -> Idea("แขกที่มาก่อน • "+p.thai,place,"standing beside a "+p.english+" with a cat partly visible behind it",listOf("reaches toward the "+p.english,"pauses when the cat moves","notices the cat settling down","steps aside with an amused smile"),"ใครเป็นเจ้าของตัวจริงกันแน่")
            legacyCategories[2] -> Idea("ของข้างใน • "+k.thai,place,"holding a closed box containing a "+k.english,listOf("examines the box","opens its lid","notices the "+k.english,"smiles in recognition"),"เปิดกล่องครั้งนี้ ได้มากกว่าที่คิด")
            legacyCategories[3] -> Idea("ก่อนออกจากบ้าน • "+obj.thai,place,"standing beside a table with a "+obj.english,listOf("checks the table","picks up the "+obj.english,"puts it in his bag","walks toward the exit"),"เรื่องเล็ก ๆ ที่เป็นส่วนหนึ่งของทุกวัน")
            legacyCategories[4] -> Idea("ขอพักก่อน • "+p.thai,place,"standing tired beside a wooden chair near a wall",listOf("lowers his shoulders","sits on the chair","rests his hands on his knees","breathes calmly and smiles"),"ใครเคยเหนื่อยแบบนี้บ้าง")
            legacyCategories[5] -> Idea("ของที่ไม่มีใครเก็บ • "+obj.thai,place,"looking at a "+obj.english+" left on a public bench",listOf("looks at the unattended object","picks it up","places it on a nearby lost property shelf","steps back with a quiet smile"),"ของส่วนรวม เริ่มดูแลได้จากตัวเรา")
            legacyCategories[6] -> Idea("ความทรงจำยังอยู่ • "+k.thai,place,"holding a "+k.english+" close to his chest",listOf("looks down at the keepsake","gently touches its surface","looks toward the empty chair","holds it close with a tender smile"),"ของบางชิ้นมีค่ามากกว่าราคา")
            legacyCategories[7] -> Idea("ค่อย ๆ ไป • "+obj.thai,place,"sitting at a table with a "+obj.english,listOf("looks tired","straightens his back","places the object neatly on the table","stands with a calm expression"),"ช้าบ้างก็ได้ ขอเพียงยังเดินต่อ")
            legacyCategories[8] -> Idea("เงาที่ขยับ • "+p.thai,"a dim covered village pavilion","standing near a "+p.english+" and a moving curtain",listOf("notices a shadow","turns toward the curtain","watches it sway in the breeze","steps backward as the shadow returns"),"บางอย่างดูเหมือนไม่ได้อยู่ลำพัง — เรื่องแต่ง")
            legacyCategories[9] -> Idea("เสียงจากมุมเงียบ • "+p.thai,place,"standing beside a "+p.english+" with a loose paper nearby",listOf("hears a rustle","looks around","notices the loose paper moving in the breeze","smiles at the explanation"),"คำตอบอาจอยู่ตรงหน้าตั้งแต่แรก")
            legacyCategories[10] -> Idea("มุมมองเปลี่ยน • "+obj.thai,"a shaded table beside a sunlit wall","holding a "+obj.english+" near a patch of sunlight",listOf("holds the object in the light","moves it closer to the wall","observes its shadow","moves it back and observes the change"),"ลองสังเกตเงาของสิ่งของใกล้ตัวด้วยตัวเอง")
            legacyCategories[11] -> Idea("หยุดก่อนกด • "+obj.thai,place,"holding a phone showing an unsolicited message with no readable personal data",listOf("notices the unsolicited message","stops his finger before touching the link","closes the message","puts the phone beside the "+obj.english),"ข้อความไม่รู้ที่มา อย่ารีบกดลิงก์")
            else -> Idea("แบ่งปันกัน • "+obj.thai,"a village community pavilion","standing beside a community shelf holding a "+obj.english,listOf("checks the object","walks to the shelf","places it neatly on the shelf","steps back with a friendly smile"),"ความสุขเล็ก ๆ เกิดขึ้นได้เมื่อเราแบ่งปัน")
        }
        // A second compatible story mechanism per genre, not merely a new title or outfit.
        val alternate=when(category) {
            legacyCategories[0] -> Idea("ถุงที่ไม่ยอมเปิด",place,"holding a paper bag with its folded opening facing him",listOf("tries to open the folded bag","turns it around","finds the open edge","laughs and opens it easily"),"เคยแพ้ของง่าย ๆ แบบนี้ไหม")
            legacyCategories[1] -> Idea("เจ้าของเสียงเคาะ",place,"sitting beside a window with a loose bamboo blind",listOf("hears a sudden knock","looks toward the door","notices the blind tapping the frame","grins and secures the blind"),"เดาไว้ตั้งหลายอย่าง")
            legacyCategories[2] -> Idea("ลมพาเรื่องมา",place,"holding an empty basket beside a fallen dry leaf",listOf("notices a leaf tumbling toward him","holds the basket still","watches the leaf land inside","raises the basket with a surprised smile"),"บางวันเรื่องเล็ก ๆ ก็ทำให้ยิ้มได้")
            legacyCategories[3] -> Idea("เตรียมตัวรับวันใหม่",place,"standing by a table with a folded cloth",listOf("unfolds the cloth","wipes the table","folds the cloth neatly","looks at the clean table with satisfaction"),"เริ่มต้นจากสิ่งเล็ก ๆ")
            legacyCategories[4] -> Idea("เวลาของตัวเอง",place,"holding a phone beside a cup of water",listOf("looks at the phone","places it face down","takes a sip of water","relaxes and looks into the distance"),"บางครั้งเราก็อยากมีเวลาเงียบ ๆ")
            legacyCategories[5] -> Idea("เก้าอี้ตัวสุดท้าย",place,"standing near a chair blocking the public walkway",listOf("notices the obstruction","lifts the chair","places it safely beside the wall","walks through the cleared path"),"พื้นที่ร่วมกัน ดูแลด้วยกัน")
            legacyCategories[6] -> Idea("จดหมายที่ยังเก็บไว้",place,"holding a folded handwritten letter without readable text",listOf("unfolds the letter","looks at it silently","folds it carefully","places it close to his heart"),"บางความทรงจำยังอยู่กับเรา")
            legacyCategories[7] -> Idea("เริ่มใหม่อีกครั้ง",place,"sitting beside a sheet of crumpled paper and a pencil",listOf("looks at the crumpled paper","smooths a clean sheet","writes a short unreadable mark","smiles with renewed determination"),"ผิดพลาดได้ เริ่มใหม่ได้")
            legacyCategories[8] -> Idea("ประตูที่ค่อย ๆ เปิด","a dim covered village pavilion","standing beside a slightly ajar wooden door",listOf("notices the door moving","takes a cautious step back","watches it stop","flinches when it moves again"),"เรื่องแต่งสั้น ๆ สำหรับคนชอบความลึกลับ")
            legacyCategories[9] -> Idea("รอยที่หายไป",place,"looking at a wet ring left by a glass on a table",listOf("notices the wet ring","moves the glass aside","touches the damp surface","wipes the ring away"),"มองให้ดี คำตอบอาจง่ายกว่าที่คิด")
            legacyCategories[10] -> Idea("ภาพในกระจก",place,"holding a small mirror facing a plain wall",listOf("tilts the mirror toward his face","observes his reflection","turns the mirror away","observes the reflection change"),"ลองสังเกตภาพสะท้อนเมื่อเปลี่ยนมุมกระจก")
            legacyCategories[11] -> Idea("ทางเดินเปียก",place,"standing beside a visibly wet patch on the floor",listOf("notices the wet patch","stops before stepping onto it","walks around it on a dry path","points toward the slippery area"),"เห็นพื้นเปียก ระวังลื่น")
            else -> Idea("มุมชุมชนที่น่าอยู่","a village community pavilion","standing near a bench with a fallen dry leaf",listOf("notices the leaf","picks it up","places it in a waste basket","looks at the tidy bench"),"ชุมชนน่าอยู่ เริ่มจากมือเรา")
        }
        val third=when(category) {
            legacyCategories[0] -> Idea("แว่นอยู่บนหัว",place,"wearing glasses on his forehead while looking down at a table",listOf("searches the table with a puzzled expression","checks his shirt pocket","touches the glasses on his forehead","lowers them onto his nose and laughs"),"ใครเคยหาอะไรจนลืมว่าตัวเองถืออยู่")
            legacyCategories[1] -> Idea("รางวัลของคนขยัน",place,"holding a broom next to a small pile of dry leaves",listOf("sweeps the leaves into a pile","pauses to admire the work","watches a breeze scatter the leaves","raises the broom with a resigned grin"),"งานเสร็จแล้วจริงหรือ")
            legacyCategories[2] -> Idea("เมล็ดที่งอก",place,"holding a small pot with a visible seedling",listOf("examines the small seedling","turns the pot gently","notices a second tiny leaf","sets it in the light with a surprised smile"),"ความประหลาดใจอยู่ใกล้กว่าที่คิด")
            legacyCategories[3] -> Idea("น้ำแก้วแรก",place,"standing beside a jug and an empty glass on a table",listOf("picks up the jug","pours water into the glass","sets down the jug","takes a sip and relaxes"),"ช่วงเวลาธรรมดาที่มีความหมาย")
            legacyCategories[4] -> Idea("กลับถึงบ้านเสียที",place,"standing at a doorway holding a cloth bag",listOf("sets the bag down","slips off his sandals","sits on a nearby bench","closes his eyes briefly with relief"),"ความสุขของการได้กลับบ้าน")
            legacyCategories[5] -> Idea("ก๊อกที่ไม่มีใครปิด","a public courtyard with an outdoor tap","standing beside a running outdoor tap",listOf("notices the running tap","reaches for its handle","turns it off","looks at the stopped water with satisfaction"),"ใส่ใจสิ่งเล็ก ๆ ที่เราใช้ร่วมกัน")
            legacyCategories[6] -> Idea("ที่นั่งเดิมของพ่อ",place,"standing beside an empty wooden chair holding a folded cloth",listOf("looks at the empty chair","unfolds the cloth","lays it over the chair back","rests a hand on the chair with a tender expression"),"บางที่นั่งยังมีความหมายเสมอ")
            legacyCategories[7] -> Idea("ปมที่ค่อย ๆ คลาย",place,"holding a loosely tangled length of rope",listOf("examines the knot","loosens one loop","pulls the free end gently","holds the untangled rope with a calm smile"),"บางปัญหาต้องใช้ความใจเย็น")
            legacyCategories[8] -> Idea("เก้าอี้โยกกลางคืน","a dim sheltered wooden porch","standing beside a gently rocking empty chair",listOf("notices the rocking chair","waits for it to stop","takes a cautious step closer","flinches when it rocks again"),"เรื่องแต่งสั้น ๆ ที่ชวนขนลุก")
            legacyCategories[9] -> Idea("กระดาษที่ขยับเอง",place,"looking at a sheet of paper beside an operating fan",listOf("notices the paper lifting","holds it down briefly","turns the fan off","observes the paper settle"),"บางปริศนามีคำตอบที่เรามองข้าม")
            legacyCategories[10] -> Idea("เสียงจากแก้วเปล่า",place,"standing at a table with an empty glass and a glass partly filled with water",listOf("gently taps the empty glass with a spoon","taps the partly filled glass","listens to the difference","sets the spoon down and smiles"),"ลองฟังความแตกต่างของเสียงอย่างระมัดระวัง")
            legacyCategories[11] -> Idea("สายไฟขวางทาง",place,"standing beside an unplugged extension cable lying across a walkway",listOf("notices the cable across the path","stops before stepping over it","moves the unplugged cable to the side","walks along the clear path"),"เก็บสายไฟให้พ้นทางเดิน ลดโอกาสสะดุด")
            else -> Idea("ม้านั่งสำหรับทุกคน","a village community pavilion","standing beside a dusty public bench holding a cloth",listOf("notices dust on the bench","wipes its seat","folds the cloth","steps aside with a satisfied smile"),"ความน่าอยู่เริ่มจากการช่วยกัน")
        }
        val i=when(n/27) { 0->base; 1->alternate; else->third }
        val suffix=when((n/3)%3){1->" ยามเช้า";2->" ยามบ่าย";else->""}
        val sketch=SocialShortVideo.Sketch(i.title+suffix,i.place,outfit,i.actions,i.caption)
        return sketch to (listOf(i.start)+i.actions.take(3).map { "immediately after "+it })
    }
}
