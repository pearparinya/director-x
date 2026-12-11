package com.pearparinya.automovie

/** Compatible situation/action bundles, not independent random props and actions. */
internal object ShortStoryIdeas {
    val categories=listOf("ตลกขบขัน","ตลกหักมุม","เรื่องไม่คาดคิด","ชีวิตประจำวัน","เรื่องใกล้ตัวที่โดนใจ","สะท้อนสังคม","ซาบซึ้งกินใจ","ข้อคิดชีวิต","สยองขวัญ","ลึกลับชวนสงสัย","ความรู้ที่คาดไม่ถึง","เตือนภัยใกล้ตัว","วิถีชีวิตชุมชน","สุ่มเนื้อหาอัจฉริยะ")
    data class Idea(val title:String,val place:String,val start:String,val actions:List<String>,val caption:String)
    private val venues=listOf("a shaded Thai village porch","a quiet village courtyard","a covered community pavilion")
    private val clothes=listOf("navy polo shirt and dark trousers","cream casual shirt and dark trousers","gray T-shirt and dark trousers")
    private data class Motif(val thai:String,val english:String)
    private val props=listOf(Motif("เก้าอี้","wooden chair"),Motif("ตะกร้า","woven basket"),Motif("กล่อง","small cardboard box"))
    private val keepsakes=listOf(Motif("รูปถ่ายเก่า","old photograph"),Motif("สมุดเก่า","old notebook"),Motif("เสื้อเก่า","folded old shirt"))
    private val safeObjects=listOf(Motif("หนังสือ","book"),Motif("ขวดน้ำปิดฝา","closed water bottle"),Motif("สมุด","notebook"))
    fun resolve(topic:String,seed:Int):String = if(topic==categories.last()) categories[Math.floorMod(seed,13)] else topic.takeIf { it in categories } ?: categories.first()
    fun candidate(topic:String,seed:Int):Pair<SocialShortVideo.Sketch,List<String>> {
        val n=Math.floorMod(seed,81)
        val p=props[n%3]; val k=keepsakes[n%3]; val obj=safeObjects[n%3]
        val place=venues[(n/3)%3]
        val outfit=clothes[(n/9)%3]
        val i=when(resolve(topic,seed)) {
            categories[0] -> Idea("ของหายอยู่ตรงหน้า • "+p.thai,place,"looking around with the "+p.english+" directly beside him",listOf("looks left in confusion","looks right","spots the "+p.english+" beside him","smiles at his own mistake"),"บางทีสิ่งที่ตามหา ก็อยู่ใกล้กว่าที่คิด")
            categories[1] -> Idea("แขกที่มาก่อน • "+p.thai,place,"standing beside a "+p.english+" with a cat partly visible behind it",listOf("reaches toward the "+p.english,"pauses when the cat moves","notices the cat settling down","steps aside with an amused smile"),"ใครเป็นเจ้าของตัวจริงกันแน่")
            categories[2] -> Idea("ของข้างใน • "+k.thai,place,"holding a closed box containing a "+k.english,listOf("examines the box","opens its lid","notices the "+k.english,"smiles in recognition"),"เปิดกล่องครั้งนี้ ได้มากกว่าที่คิด")
            categories[3] -> Idea("ก่อนออกจากบ้าน • "+obj.thai,place,"standing beside a table with a "+obj.english,listOf("checks the table","picks up the "+obj.english,"puts it in his bag","walks toward the exit"),"เรื่องเล็ก ๆ ที่เป็นส่วนหนึ่งของทุกวัน")
            categories[4] -> Idea("ขอพักก่อน • "+p.thai,place,"standing tired beside a wooden chair and a "+p.english,listOf("lowers his shoulders","sits on the chair","rests his hands on his knees","breathes calmly and smiles"),"ใครเคยเหนื่อยแบบนี้บ้าง")
            categories[5] -> Idea("ของที่ไม่มีใครเก็บ • "+obj.thai,place,"looking at a "+obj.english+" left on a public bench",listOf("looks at the unattended object","picks it up","places it on a nearby lost property shelf","steps back with a quiet smile"),"ของส่วนรวม เริ่มดูแลได้จากตัวเรา")
            categories[6] -> Idea("ความทรงจำยังอยู่ • "+k.thai,place,"holding a "+k.english+" close to his chest",listOf("looks down at the keepsake","gently touches its surface","looks toward the empty chair","holds it close with a tender smile"),"ของบางชิ้นมีค่ามากกว่าราคา")
            categories[7] -> Idea("ค่อย ๆ ไป • "+obj.thai,place,"sitting at a table with a "+obj.english,listOf("looks tired","straightens his back","places the object neatly on the table","stands with a calm expression"),"ช้าบ้างก็ได้ ขอเพียงยังเดินต่อ")
            categories[8] -> Idea("เงาที่ขยับ • "+p.thai,"a dim covered village pavilion","standing near a "+p.english+" and a moving curtain",listOf("notices a shadow","turns toward the curtain","watches it sway in the breeze","steps backward as the shadow returns"),"บางอย่างดูเหมือนไม่ได้อยู่ลำพัง — เรื่องแต่ง")
            categories[9] -> Idea("เสียงจากมุมเงียบ • "+p.thai,place,"standing beside a "+p.english+" with a loose paper nearby",listOf("hears a rustle","looks around","notices the loose paper moving in the breeze","smiles at the explanation"),"คำตอบอาจอยู่ตรงหน้าตั้งแต่แรก")
            categories[10] -> Idea("มุมมองเปลี่ยน • "+obj.thai,"a shaded table beside a sunlit wall","holding a "+obj.english+" near a patch of sunlight",listOf("holds the object in the light","moves it closer to the wall","observes its shadow","moves it back and observes the change"),"ลองสังเกตเงาของสิ่งของใกล้ตัวด้วยตัวเอง")
            categories[11] -> Idea("หยุดก่อนกด • "+obj.thai,place,"holding a phone showing an unsolicited message with no readable personal data",listOf("notices the unsolicited message","stops his finger before touching the link","closes the message","puts the phone beside the "+obj.english),"ข้อความไม่รู้ที่มา อย่ารีบกดลิงก์")
            else -> Idea("แบ่งปันกัน • "+obj.thai,"a village community pavilion","standing beside a community shelf holding a "+obj.english,listOf("checks the object","walks to the shelf","places it neatly on the shelf","steps back with a friendly smile"),"ความสุขเล็ก ๆ เกิดขึ้นได้เมื่อเราแบ่งปัน")
        }
        val suffix=when((n/3)%3){1->" ยามเช้า";2->" ยามบ่าย";else->""}
        val sketch=SocialShortVideo.Sketch(i.title+suffix,i.place,outfit,i.actions,i.caption)
        return sketch to (listOf(i.start)+i.actions.take(3).map { "immediately after "+it })
    }
}
