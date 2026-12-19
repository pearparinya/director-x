package com.pearparinya.automovie

/** Authored coherent plots for the new genres. Each variant changes the event and payoff. */
internal object ViralStoryLibrary {
    private data class Plot(val title:String,val place:String,val start:String,val beats:List<String>,val caption:String)
    private fun plot(title:String,place:String,start:String,a:String,b:String,c:String,d:String,caption:String)=Plot(title,place,start,listOf(a,b,c,d),caption)
    private val porch="a shaded Thai village porch"
    private val shop="a Thai village market stall"
    private val library=mapOf(
        "ตลกกวน ๆ บทสนทนา" to listOf(
            plot("ลดราคา",shop,"PIA faces a fruit vendor holding three oranges","PIA points to the oranges and asks for a discount","the vendor considers the request","the vendor removes one orange without changing the price","PIA stares at the two oranges in disbelief","ต่อรองแบบนี้ ใครได้กำไร"),
            plot("เงินเดือนสามวินาที",porch,"PIA and his neighbor sit beside a table; PIA holds a closed wallet","the neighbor asks about payday","PIA proudly lifts his wallet","PIA opens the empty wallet","the neighbor laughs as PIA maintains a deadpan face","มนุษย์เงินเดือนเข้าใจดี"),
            plot("ขยันพัก",porch,"PIA stands beside a broom while his neighbor watches","the neighbor asks if the work is finished","PIA leans the broom against the wall","PIA sits and declares his break has begun","the neighbor points at the untouched leaves","งานยังไม่เริ่ม แต่พักแล้ว")),
        "สัตว์เลี้ยงแสนฮา" to listOf(
            plot("เจ้าของเก้าอี้",porch,"PIA stands beside an empty-looking chair with a cat hiding behind its backrest","PIA prepares to sit","the cat jumps onto the seat","PIA stops and gestures toward the chair","the cat settles while PIA sits on a low stool","บ้านเรา เก้าอี้ใคร"),
            plot("ผู้ช่วยพับผ้า",porch,"PIA holds a clean towel beside a calm cat on a table","PIA spreads the towel","the cat steps onto the towel","PIA gently withdraws his hands","the cat lies down while PIA laughs","ผู้ช่วยที่ไม่ค่อยช่วย"),
            plot("หมาเลือกของเล่น",porch,"PIA kneels beside a dog with a toy and a plain cardboard tube","PIA offers the toy","the dog sniffs it","the dog picks up the cardboard tube","PIA looks at the rejected toy with an amused grin","ของแพงไม่ได้ชนะเสมอ")),
        "ครอบครัวและความสัมพันธ์" to listOf(
            plot("แก้วที่เผื่อไว้",porch,"PIA and his adult sibling stand beside two empty cups","PIA pours water into one cup","his sibling reaches for the other cup","PIA fills it and offers it","both smile and sit together","ความใส่ใจเริ่มจากเรื่องเล็ก"),
            plot("โทรกลับบ้าน",porch,"PIA holds a phone with a fictional contact screen","PIA notices a missed call","PIA taps the call button","PIA listens with a softened expression","PIA smiles and nods","อย่าลืมคนที่รอเสียงเรา"),
            plot("แบ่งขนม",porch,"PIA and his adult sibling sit beside a plate with one large pastry","PIA reaches for the pastry","his sibling looks at the plate","PIA divides the pastry into two pieces","both accept their portions with a smile","แบ่งกันแล้วอร่อยกว่า")),
        "อาหารและของกิน" to listOf(
            plot("คำแรกของวัน",shop,"PIA sits beside a plate of warm rice and a spoon","PIA lifts the spoon","PIA waits for the food to cool","PIA takes a small bite","PIA smiles with satisfaction","ความสุขจากมื้อธรรมดา"),
            plot("กลิ่นหอมหน้าร้าน",shop,"PIA stands beside a vendor and a covered tray","the vendor lifts the lid","PIA notices the fresh food","PIA points to a portion","the vendor hands over a wrapped serving","ของกินบ้านเรา"),
            plot("จัดจานใหม่",porch,"PIA stands at a table with sliced fruit and an empty plate","PIA places fruit on the plate","PIA rearranges the pieces","PIA adds the final slice","PIA admires the colorful arrangement","จัดง่าย ๆ ก็น่ากิน")),
        "ละครสั้นเข้มข้น" to listOf(
            plot("คำขอโทษ",porch,"PIA and a neighbor stand beside a damaged flowerpot","the neighbor notices the damage","PIA hesitates and accepts responsibility","PIA offers to replace the pot","the neighbor accepts the apology","กล้ายอมรับผิด ดีกว่าหนีปัญหา"),
            plot("คืนของสำคัญ",shop,"PIA holds a closed wallet near a worried vendor","the vendor searches the counter","PIA shows the wallet without exposing private details","the vendor recognizes it","PIA returns it and the vendor looks relieved","ของที่คืนได้คือความสบายใจ"),
            plot("โอกาสอีกครั้ง",porch,"PIA and a neighbor face a crooked handmade basket","the neighbor inspects the basket","PIA notices the uneven weave","PIA carefully fixes the loose strip","the neighbor accepts the repaired basket","ผิดพลาดแล้วแก้ไขได้")),
        "เรื่องเล่าย้อนความทรงจำ" to listOf(
            plot("สมุดวันแรก",porch,"PIA holds a faded notebook","PIA opens the cover","PIA pauses over an old page","PIA closes the notebook gently","PIA holds it near his chest","บางวันยังชัดเจนในใจ"),
            plot("เสียงวิทยุเก่า",porch,"PIA sits beside an old radio","PIA turns the tuning knob","PIA listens to soft static","PIA adjusts the knob until a clear tone emerges","PIA smiles in recognition","เสียงบางเสียงพาเราย้อนเวลา"),
            plot("รองเท้าคู่เดิม",porch,"PIA holds a worn pair of sandals","PIA brushes away dust","PIA examines the worn sole","PIA places the sandals beside the door","PIA looks at them fondly","ของเก่าที่มีเรื่องเล่า")),
        "เทคนิคและเคล็ดลับ" to listOf(
            plot("เก็บสายให้เรียบร้อย",porch,"PIA stands beside a disconnected tangled cable","PIA separates the loose loops","PIA coils the cable without bending it sharply","PIA secures it with a reusable tie","PIA places the coil neatly on a shelf","จัดสายที่ถอดปลั๊กแล้วให้เป็นระเบียบ"),
            plot("หาของง่ายขึ้น",porch,"PIA faces a table with scattered keys and small objects","PIA sorts the objects","PIA places keys in a shallow tray","PIA clears the remaining table","PIA retrieves the keys easily","กำหนดที่วางของให้จำง่าย"),
            plot("พับถุงผ้า",porch,"PIA holds an empty cloth bag","PIA flattens the bag","PIA folds both sides inward","PIA folds it into a compact rectangle","PIA places it in a drawer","ถุงผ้าก็เก็บให้เป็นระเบียบได้")),
        "เทคโนโลยีและไอที" to listOf(
            plot("หยุดก่อนส่ง",porch,"PIA holds a phone showing a fictional draft without private information","PIA notices an unintended recipient","PIA stops before tapping send","PIA corrects the recipient","PIA reviews the draft again","ตรวจผู้รับก่อนส่งข้อความ"),
            plot("แจ้งเตือนเยอะ",porch,"PIA sits beside a phone emitting notification sounds","PIA notices repeated alerts","PIA opens fictional notification settings","PIA silences a nonessential app","PIA returns to his task calmly","เลือกเปิดแจ้งเตือนเท่าที่จำเป็น"),
            plot("ข้อมูลก่อนแชร์",porch,"PIA holds a phone showing an unreadable fictional post","PIA pauses before sharing","PIA checks the source field","PIA closes the unverified post","PIA puts the phone down","ตรวจแหล่งที่มาก่อนแชร์")),
        "การทดลองและความท้าทาย" to listOf(
            plot("กระดาษกับลม",porch,"PIA holds a paper strip beside a small fan","PIA switches on the fan","PIA holds the strip in the airflow","PIA moves it out of the airflow","PIA observes the difference","ทดลองสังเกตแรงลมแบบง่าย"),
            plot("เงาสองมุม",porch,"PIA holds a cardboard shape near a lamp","PIA moves the shape sideways","PIA observes the moving shadow","PIA rotates the shape","PIA compares the changed silhouette","ลองเปลี่ยนมุมแล้วสังเกตเงา"),
            plot("ตั้งของให้สมดุล",porch,"PIA stands beside a table with three wooden blocks","PIA stacks two blocks","PIA adjusts the top block","PIA adds a third block carefully","PIA withdraws his hands from the stable stack","ความท้าทายเล็ก ๆ ที่ไม่เสี่ยง")),
        "กระแสและเทรนด์" to listOf(
            plot("เปลี่ยนมุมมอง",porch,"PIA stands beside a plain table with a folded cloth","PIA shows the untidy table","PIA unfolds the cloth","PIA arranges the table neatly","PIA presents the result","ไอเดียก่อนและหลังแบบต้นฉบับ"),
            plot("มุมกล้องหลอกตา",porch,"PIA holds a small cup close to the camera","PIA extends the cup toward the lens","PIA draws it back beside his face","PIA compares its apparent size","PIA smiles at the perspective trick","ลองเล่นกับมุมกล้อง"),
            plot("ท่าประจำตัว",porch,"PIA stands beside a broom at the start of his routine","PIA raises the broom","PIA performs a brief playful pose","PIA resumes sweeping","PIA returns to the opening pose","มุกท่าประจำตัวแบบไม่อ้างกระแสจริง"))
    )
    fun candidate(topic:String,n:Int):Pair<SocialShortVideo.Sketch,List<String>>? {
        val variants=library[topic] ?: return null
        val p=variants[Math.floorMod(n/27,variants.size)]
        val outfit=listOf("navy polo shirt and dark trousers","cream shirt and dark trousers","gray T-shirt and dark trousers")[Math.floorMod(n/9,3)]
        return SocialShortVideo.Sketch(p.title,p.place,outfit,p.beats,p.caption) to (listOf(p.start)+p.beats.take(3).map { "immediately after "+it })
    }
}
