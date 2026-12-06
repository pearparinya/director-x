package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject

/** Writes the local outline and scene checkpoints consumed by the existing story engine. */
internal class KotlinStoryAuthor(
    private val spec: JSONObject,
    private val episodes: Int,
    private val scenesPerEpisode: Int,
    private val cast: List<JSONObject>,
    private val factual: Boolean,
    private val jobFolder: java.io.File? = null
) {
    private data class Beat(val action: String, val result: String, val dialogue: String)

    private val situation = spec.optString("story_situation").trim().ifBlank {
        spec.optString("premise").lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(100)
    }.ifBlank { "เรื่องที่ยังค้างใจ" }
    private val facts = spec.optString("local_verified_facts").split(Regex("[\\n.!?]+"))
        .map(String::trim).filter(String::isNotEmpty)
    private val total = episodes * scenesPerEpisode
    private data class Thread(val objectName: String, val detail: String)
    private val topic = spec.optString("story_situation").trim().ifBlank {
        facts.firstOrNull() ?: situation
    }.take(60)
    private val contextKey = listOf(spec.optString("creative_seed"), spec.optString("channel"),
        spec.optString("category"), topic).joinToString("|")
    private val random = kotlin.random.Random(contextKey.hashCode())
    private val careStory = listOf("รัก", "ครอบครัว", "ชีวิต", "น้ำใจ", "ชุมชน").any { it in topic || it in spec.optString("category") }
    private val threads = when {
        "สแตนด์" in spec.optString("category") || "พลัง" in topic -> listOf(
            Thread("รอยเงา", "ทิศที่เงาหัน"), Thread("กระจก", "ภาพสะท้อนที่มาช้า"),
            Thread("นาฬิกา", "เข็มที่หยุดเดิน"), Thread("แผ่นโลหะ", "เสียงสั่น"),
            Thread("หลอดไฟ", "จังหวะกะพริบ"), Thread("ประตู", "รอยบนบานพับ"))
        careStory -> listOf(
            Thread("ข้าวกล่อง", "ชื่อบนฝา"), Thread("เสื้อกันฝน", "กระเป๋าข้างที่ขาด"),
            Thread("กระติกน้ำ", "รอยบุบ"), Thread("ถุงผ้า", "หูหิ้วที่หลุด"),
            Thread("เสื้อคลุม", "กระดุมที่หาย"), Thread("รองเท้าคู่เก่า", "พื้นรองเท้าที่เปิด"))
        else -> listOf(
            Thread("จดหมาย", "ลายมือ"), Thread("รูปถ่าย", "เงาในภาพ"),
            Thread("ใบเสร็จ", "เวลาในใบเสร็จ"), Thread("กุญแจ", "หมายเลขที่ด้าม"),
            Thread("สมุดนัด", "วันที่ถูกแก้"), Thread("กล่องฝากของ", "รอยบนฝา"))
    }.shuffled(random)
    private val lead = cast.firstOrNull()?.optString("name").orEmpty()
    private val firstClue = threads.first()
    private val standStory = !factual && GenreCharacterNames.standEnabled(spec.optString("category"), spec.optString("category_id"))
    private val leadStand = cast.firstOrNull()?.let { actor ->
        val owner = actor.optString("stand_owner_id").ifBlank {
            actor.optString("library_id")
        }
        com.pearparinya.automovie.stand.StandOwnershipRegistry.find(owner)?.standId
    }
    private fun standPhase(index: Int): Int = when(total) {
        1 -> 3
        2 -> if(index == 0) 3 else 6
        3 -> listOf(2,3,6)[index]
        else -> index * 7 / (total - 1)
    }
    private data class StandPlot(val title: String, val location: String, val goal: String, val clue: String, val obstacle: String, val resolution: String)
    private val standPlots = when {
        listOf("ช่วย", "กู้ภัย", "ติดอยู่").any { it in topic } -> listOf(StandPlot("ทางรอดของผู้สูญหาย", "damaged building entrance", "ค้นหาผู้ที่ต้องการความช่วยเหลือ", "เสียงเรียกจากอีกด้าน", "ทางเดินไม่มั่นคง", "พาผู้ประสบภัยออกจากพื้นที่"), StandPlot("เสียงจากสะพาน", "riverside bridge", "ช่วยคนที่ติดอยู่ริมแม่น้ำ", "สัญญาณจากริมตลิ่ง", "กระแสน้ำขวางเส้นทาง", "ประสานการช่วยเหลือจนทุกคนขึ้นฝั่ง"), StandPlot("สัญญาณจากสถานี", "railway station concourse", "ประสานการช่วยเหลือผู้พลัดหลง", "ประกาศที่ฟังไม่ชัด", "ข้อมูลจุดนัดพบคลาดเคลื่อน", "พาผู้พลัดหลงกลับไปพบผู้ดูแล"), StandPlot("คืนแสงให้ชุมชน", "community shelter", "ช่วยผู้ที่รอการอพยพ", "ไฟส่องทางดับ", "เส้นทางสำรองไม่พร้อม", "จัดทางออกที่ปลอดภัยให้ชุมชน"))
        listOf("ศึก", "ต่อสู้", "คู่แข่ง", "ประลอง").any { it in topic } -> listOf(StandPlot("บททดสอบแห่งพลัง", "abandoned training arena", "รับมือคู่แข่งในการประลอง", "ร่องรอยการเคลื่อนไหวของคู่แข่ง", "คู่แข่งเปลี่ยนจังหวะการต่อสู้", "ยุติการประลองโดยไม่ทำร้ายผู้บริสุทธิ์"), StandPlot("คำท้ากลางลาน", "open stone courtyard", "ปกป้องเขตประลองจากคู่แข่ง", "รอยเท้ารอบลาน", "คู่แข่งพยายามเบี่ยงความสนใจ", "รักษาเขตประลองและยุติข้อขัดแย้ง"), StandPlot("ข้อตกลงก่อนประลอง", "training hall", "รักษากติกาการประลอง", "เครื่องหมายเขตที่ถูกย้าย", "คู่แข่งโต้แย้งผลการประลอง", "ตรวจสอบกติกาและยุติข้อพิพาท"), StandPlot("แนวป้องกันสุดท้าย", "fortress courtyard", "ป้องกันพื้นที่ฝึกจากการบุกรุก", "สัญญาณเตือนผิดจังหวะ", "แนวป้องกันถูกเบี่ยงเบน", "ประสานการป้องกันและรักษาพื้นที่"))
        listOf("ค้นพบ", "ตื่น", "ครั้งแรก").any { it in topic } -> listOf(StandPlot("สัญญาณแห่งพลังที่ซ่อนอยู่", "quiet workshop", "ค้นหาที่มาของพลังที่เพิ่งปรากฏ", "วัตถุที่ตอบสนองผิดปกติ", "พลังตอบสนองไม่สม่ำเสมอ", "เรียนรู้วิธีเรียกและหยุดพลังอย่างปลอดภัย"), StandPlot("เงาสะท้อนที่ตื่นขึ้น", "mirror gallery", "ทดสอบการตอบสนองของพลังใหม่", "ภาพสะท้อนเปลี่ยนไป", "ไม่สามารถรักษาสมาธิได้ต่อเนื่อง", "ค้นพบเงื่อนไขควบคุมพลัง"), StandPlot("เสียงที่ไม่มีต้นทาง", "acoustic rehearsal room", "ค้นหาสาเหตุการปรากฏของสแตนด์", "เสียงสะท้อนที่ผิดจังหวะ", "สัญญาณรบกวนการสังเกต", "แยกสัญญาณจริงและเข้าใจเงื่อนไขการเรียกสแตนด์"), StandPlot("บทเรียนในห้องทดลอง", "research laboratory", "เรียนรู้ขอบเขตพลังที่เพิ่งค้นพบ", "ผลบันทึกการทดลองไม่ตรงกัน", "การทดสอบครั้งแรกไม่สามารถทำซ้ำได้", "กำหนดวิธีทดสอบที่ปลอดภัยและยืนยันขอบเขตพลัง"), StandPlot("จังหวะแห่งการตื่นรู้", "empty theater stage", "ค้นหาเงื่อนไขที่ทำให้สแตนด์ปรากฏ", "บันทึกจังหวะการฝึกที่ขาดหาย", "ความกดดันทำให้เสียสมาธิ", "ปรับวิธีฝึกจนควบคุมการเรียกและเก็บสแตนด์ได้"), StandPlot("ร่องรอยบนหอคอย", "observatory terrace", "ตรวจสอบเหตุการณ์ที่นำไปสู่การค้นพบพลัง", "บันทึกการสังเกตที่ไม่สมบูรณ์", "สภาพแวดล้อมทำให้ผลสังเกตคลาดเคลื่อน", "ยืนยันเงื่อนไขการปรากฏของพลังจากการสังเกตซ้ำ"))
        listOf("ลึกลับ", "ความลับ", "สืบ", "หาย").any { it in topic } -> listOf(StandPlot("ปริศนาที่ไร้คำตอบ", "archive room", "สืบหาความจริงจากหลักฐาน", "บันทึกที่ขัดกับเหตุการณ์", "หลักฐานสองชิ้นขัดแย้งกัน", "ตรวจสอบหลักฐานจนเปิดเผยความจริง"), StandPlot("รหัสในหอจดหมายเหตุ", "old library", "ตามหาที่มาของข้อความปริศนา", "หน้ากระดาษที่ถูกสลับ", "ลำดับบันทึกไม่ตรงกัน", "เรียงหลักฐานจนพบที่มาของข้อความ"), StandPlot("จดหมายที่มาผิดวัน", "postal sorting room", "ตรวจสอบที่มาของจดหมายปริศนา", "ตราประทับวันที่ไม่ตรงกัน", "เอกสารส่งต่อสูญหาย", "ติดตามเส้นทางจดหมายจนพบคำอธิบาย"), StandPlot("ภาพที่ถูกลบ", "photography studio", "สืบหาที่มาของภาพปริศนา", "ลำดับภาพขาดหาย", "คำให้การไม่ตรงกับภาพ", "เปรียบเทียบหลักฐานจนยืนยันเหตุการณ์"))
        else -> listOf(StandPlot("เงื่อนงำแห่ง${firstClue.objectName}", "old town courtyard", "คลี่คลายเหตุการณ์ $topic", firstClue.detail, "ข้อมูลที่พบไม่ตรงกับสิ่งที่คาดไว้", "ใช้หลักฐานที่ตรวจสอบแล้วตัดสินใจแก้ปัญหา"), StandPlot("ร่องรอยก่อนรุ่งสาง", "covered market", "ตรวจสอบเหตุการณ์ $topic", "ร่องรอยที่จุดนัดพบ", "คำบอกเล่าขัดแย้งกัน", "ยืนยันเหตุการณ์จากหลักฐาน"))
    }
    private data class Approach(val title: String, val setback: String, val turn: String, val result: String)
    private val approaches = listOf(
        Approach("พยานสองฝั่ง", "พยานสองคนชี้คนละทาง", "ให้พยานแยกกันบันทึกสิ่งที่เห็น แล้วเทียบจุดที่ตรงกัน", "คำให้การที่ตรงกันเปิดทางให้"),
        Approach("แผนสำรอง", "ทางเข้าเดิมถูกปิดก่อนลงมือ", "ส่งสัญญาณให้คู่หูตรวจทางสำรองจากอีกด้าน", "ทั้งคู่เปิดเส้นทางสำรองจน"),
        Approach("เสียงเตือนผิดจังหวะ", "เสียงเตือนดังขึ้นก่อนเหตุการณ์ที่คาดไว้", "หยุดแผนเดิมแล้วจับเวลาระหว่างเสียงเตือนกับเหตุการณ์จริง", "จังหวะที่ตรวจซ้ำได้ช่วยให้"),
        Approach("เงื่อนไขที่หายไป", "วิธีที่เคยได้ผลกลับใช้ไม่ได้เมื่อเปลี่ยนจุดยืน", "ย้อนกลับไปยังจุดเริ่มแล้วเปลี่ยนเงื่อนไขทีละอย่าง", "การค้นพบเงื่อนไขที่ขาดไปทำให้")
    )
    private val selection = if (jobFolder != null && standStory && leadStand != null)
        StandPlotHistory.select(jobFolder, spec.optString("channel"), standPlots.map { it.title }, approaches.map { it.title }, random)
        else null
    private val standPlot = selection?.let { chosen -> standPlots.first { it.title == chosen.first } } ?: standPlots.random(random)
    private val approach = selection?.let { chosen -> approaches.first { it.title == chosen.second } }
    // Keep short and long episode metadata tied to the selected narrative.
    private val standTagline get() = "${standPlot.goal} • ${standPlot.obstacle}"
    private val title = if (factual) topic else if (standStory && leadStand != null) "${standPlot.title}${approach?.let { " • " + it.title }.orEmpty()} • สแตนด์: $topic" else when(firstClue.objectName) {
        "รอยเงา" -> "เงาที่ไม่เชื่อฟัง"
        "กระจก" -> "ภาพสะท้อนผิดเวลา"
        "นาฬิกา" -> "ก่อนเข็มสุดท้ายหยุดเดิน"
        else -> "${firstClue.objectName}กับความลับที่ยังไม่คลี่คลาย"
    }
    private val findings = listOf("ผิดจากคำบอกเล่า", "ตรงกับที่จำได้", "มีส่วนที่ถูกมองข้าม",
        "ช่วยยืนยันลำดับเหตุการณ์", "โยงกับเหตุที่เกิดก่อนหน้า").shuffled(random)

    init {
        require(cast.isNotEmpty()) { "กรุณาเลือกตัวละครจากคลัง MASTER" }
        require(!factual || facts.isNotEmpty()) { "กรุณาระบุข้อมูลจริงที่ตรวจสอบแล้ว" }
    }

    private fun standBeat(index: Int): Beat {
        val id = requireNotNull(leadStand)
        val profile = com.pearparinya.automovie.stand.StandCombatCatalog.profile(id)
        val p = standPlot
        val phase = standPhase(index)
        val method = approach
        if (method != null) {
            when (phase) {
                1 -> return Beat("ตรวจสอบ${p.clue}ก่อนลงมือ", "${p.obstacle} และ${method.setback}", "แผนเดิมใช้ไม่ได้แล้ว")
                4 -> return Beat(method.turn, "ได้วิธีรับมือเมื่อ${method.setback}", "ตรงนี้เอง ลองตรวจอีกครั้ง")
                5 -> return Beat("ใช้ผลที่ได้จากการ${method.turn}เพื่อ${p.goal}", method.result + p.resolution, "ทำตามที่ตรวจสอบไว้")
                7 -> return Beat("ทบทวนผลของ${p.goal}หลังผ่านเหตุการณ์ $topic", method.result + p.resolution, "คราวนี้เราเข้าใจแล้ว")
            }
        }
        return when(phase) {
            0 -> Beat("เริ่ม${p.goal}ในเหตุการณ์ $topic", "พบ${p.clue}", "ต้องตรวจให้ชัด")
            1 -> Beat("ตรวจสอบ${p.clue}", "พบว่า${p.obstacle}", "มีบางอย่างผิดปกติ")
            2 -> Beat("เรียกสแตนด์ $id เพื่อรับมือกับ${p.obstacle}", "สแตนด์ปรากฏพร้อมพลัง ${profile.ability}", "ต้องระวัง")
            3 -> Beat("ใช้สแตนด์ $id ตามพลัง ${profile.ability} เพื่อ${p.goal}", "ต้องปรับแผนตามข้อจำกัด ${profile.weakness}", "ยังฝืนพลังไม่ได้")
            4 -> Beat("หยุดใช้พลังชั่วคราวและตรวจสอบ${p.clue}อีกครั้ง", "เลือกวิธีที่ไม่ฝืนข้อจำกัดของสแตนด์", "ลองอีกวิธี")
            5 -> Beat("ลงมือแก้ปัญหาเพื่อ${p.resolution}โดยมีสแตนด์ $id สนับสนุนตามพลังที่กำหนด", p.resolution, "ได้ผลแล้ว")
            6 -> Beat("ตรวจสอบผลของการ${p.goal}ก่อนเก็บสแตนด์ $id", "${p.resolution}และสแตนด์หายไป", "เรียบร้อยแล้ว")
            else -> Beat("ทบทวนเหตุการณ์ $topic และผลจาก${p.clue}", p.resolution, "จำบทเรียนนี้ไว้")
        }
    }

    private fun beat(index: Int): Beat {
        if (factual) {
            val fact = facts[minOf(index * facts.size / total, facts.lastIndex)]
            return Beat("ทบทวนข้อมูลที่ผู้ใช้ยืนยัน: $fact", "แยกข้อมูลยืนยันออกจากข้อสงสัย",
                if (index == 0) "เรามาดูข้อมูลที่ยืนยันแล้ว" else "")
        }
        if (standStory && leadStand != null) return standBeat(index)
        if (careStory) {
            val item = threads[(index / 4) % threads.size]
            if (index == 0) return Beat("วาง${item.objectName}ไว้ให้หลังเหตุการณ์ $topic",
                "ยังไม่มีใครกล้ารับของ", "ฝากไว้ก่อนนะ เผื่อจำเป็น")
            if (index == total - 1) return Beat("ยื่น${firstClue.objectName}ให้กันอีกครั้ง",
                "ทั้งสองฝ่ายยอมเปิดใจเรื่อง $topic", "คราวนี้ฉันรับไว้ ขอบคุณนะ")
            return when (index % 4) {
                0 -> Beat("มองเห็น${item.objectName}ที่อีกฝ่ายเก็บไว้", "จำ${item.detail}ได้", "ยังเก็บไว้อีกเหรอ")
                1 -> Beat("ใช้นิ้วแตะ${item.detail}เบา ๆ", "ตัดสินใจพูดเรื่องที่ติดอยู่ในใจ", "ตอนนั้นฉันไม่กล้าถาม")
                2 -> Beat("วาง${item.objectName}ไว้ตรงกลางแล้วรอฟัง", "อีกฝ่ายมีเวลาพูดจนจบ", "ทีนี้ฉันฟังอยู่")
                else -> Beat("หยิบ${item.objectName}ขึ้นมาด้วยกัน", "ยอมรับความช่วยเหลือทีละน้อย", "ช่วยจับตรงนี้ให้ที")
            }
        }
        if (index == 0) return Beat("พบ${firstClue.objectName}ระหว่างเหตุการณ์ $topic",
            "สังเกตเห็น${firstClue.detail}", "ดูตรงนี้สิ เห็นเหมือนกันไหม")
        if (index == total - 1) return Beat("ใช้${firstClue.detail}อธิบายสิ่งที่เกิดขึ้นในเรื่อง $topic",
            "$lead ไขข้อสงสัยเรื่อง${firstClue.objectName}ได้", "ตอนนี้รู้แล้ว ว่าต้องทำอย่างไร")
        val turn = (index - 1) / 4
        val clue = threads[turn % threads.size]
        val next = threads[(turn + 1) % threads.size]
        val finding = findings[turn % findings.size]
        return when ((index - 1) % 4) {
            0 -> Beat("หยิบ${clue.objectName}ขึ้นมาตรวจ${clue.detail}", "พบว่า${clue.detail}$finding", "ลองดู${clue.detail}ให้ชัด")
            1 -> Beat("ชี้จุดที่${clue.detail}$finding", "เริ่มสงสัยว่า${next.objectName}เกี่ยวข้อง", "แล้ว${next.objectName}มาอยู่ตรงนี้ได้ยังไง")
            2 -> Beat("นำ${next.objectName}มาเทียบกับ${clue.objectName}", "เห็น${next.detail}ชัดขึ้น", "ตรงนี้ไง ที่เรายังขาด")
            else -> Beat("บอกสิ่งที่อนุมานได้จาก${next.detail}", "ตกลงกันว่าจะตรวจ${next.objectName}ต่อ", "ขอเช็ก${next.objectName}อีกครั้ง")
        }
    }

    fun outline(): JSONObject = JSONObject().put("title", title)
        .put("tagline", if (factual) "ทบทวนข้อมูลที่ตรวจสอบแล้ว" else if (standStory && leadStand != null) standTagline else "คำตอบอยู่ที่${firstClue.detail}")
        .put("episodes", JSONArray().apply {
            repeat(episodes) { index ->
                val first = beat(index * scenesPerEpisode)
                val last = beat((index + 1) * scenesPerEpisode - 1)
                put(JSONObject().put("ep", index + 1).put("title", "ตอนที่ ${index + 1} • ${first.action.take(60)}")
                    .put("tagline", last.result).put("synopsis", (index * scenesPerEpisode until (index + 1) * scenesPerEpisode).joinToString(" ") { n -> val event=beat(n); "${event.action} จน${event.result}" })
                    .put("cover_incident", first.action.take(120)).put("ending", last.result))
            }
        })

    fun batch(episode: Int, start: Int, size: Int): JSONObject = JSONObject()
        .put("scenes", JSONArray().apply {
            repeat(size) { offset -> put(scene(episode, start + offset)) }
        })

    private fun scene(episode: Int, number: Int): JSONObject {
        val index = (episode - 1) * scenesPerEpisode + number - 1
        val beat = beat(index)
        val registeredGenre = GenreCharacterNames.enabled(spec.optString("category"), spec.optString("category_id"))
        val actors = if (standStory && leadStand != null && cast.size <= 2) cast else if (registeredGenre && !factual && cast.size > 2) {
            val leadActor = cast.first()
            val supporting = cast.drop(1)
            val incident = beat.action + " " + beat.result + " " + beat.dialogue
            val named = supporting.filter { actor ->
                listOf("name", "genre_name", "genre_reading").any { key ->
                    actor.optString(key).let { it.isNotBlank() && incident.contains(it, ignoreCase = true) }
                }
            }
            val opponent = supporting.firstOrNull { actor ->
                listOf("ศัตรู", "ขัดแย้ง", "คู่แข่ง", "antagonist", "rival").any {
                    actor.optString("role").contains(it, ignoreCase = true)
                }
            } ?: supporting.first()
            val ally = supporting.firstOrNull { actor ->
                actor != opponent && listOf("พันธมิตร", "ช่วย", "เพื่อน", "ally", "support").any {
                    actor.optString("role").contains(it, ignoreCase = true)
                }
            } ?: supporting.firstOrNull { it != opponent }
            val phase = index.toDouble() / (total - 1).coerceAtLeast(1)
            val participants = when {
                index == 0 -> emptyList()
                phase < 0.35 -> listOfNotNull(ally)
                phase < 0.65 -> listOf(opponent)
                else -> listOfNotNull(opponent, ally)
            }
            (listOf(leadActor) + named + participants).distinct()
        } else listOf(cast[index % cast.size], cast[(index + 1) % cast.size]).distinct()
        val speaker = actors.first().optString("name")
        val speech = beat.dialogue.takeIf { index == 0 || it != beat(index - 1).dialogue }.orEmpty()
        val people = JSONArray()
        val descriptions = actors.mapIndexed { i, actor ->
            val position = when (i) { 0 -> "left foreground"; 1 -> "right midground"; 2 -> "center background"; else -> "distinct ensemble position ${i + 1}" }
            val outfit = actor.optString("signature_outfit").takeIf {
                runCatching { AutoDirectorWardrobe.parts(it) }.isSuccess
            } ?: "Top: cotton shirt shade=cream #E9DFC8 sleeves=long-sleeve; Bottom: straight trousers shade=navy #253149; Shoes: flat sneakers shade=black #252525; Accessories: none"
            val appearance = actor.optString("visual_description").ifBlank { "exact appearance from the registered MASTER" }
            val performance = JSONObject()
            PerformanceDirection.fields.forEach { field ->
                performance.put(field, when (field) {
                    "voice" -> if (i == 0 && speech.isNotEmpty()) "natural measured Thai" else "silent"
                    "thai_direction" -> "ตั้งใจฟัง มองคู่สนทนาและตอบตามจังหวะ"
                    else -> "attentive, natural and restrained"
                })
            }
            val person = JSONObject().put("name", actor.getString("name")).put("master", actor.getString("master"))
                .put("outfit", outfit).put("visual_description", appearance)
                .put("screen_position", position).put("performance", performance)
            // Preserve registry bindings through local scene checkpoints and downstream exports.
            listOf("library_id", "genre_name", "genre_reading", "english_name", "signature_outfit", "wardrobe_source", "preferred_stand_name", "power_contract", "stand_owner_id", "stand_id", "costume_id", "stand_power_contract").forEach { key ->
                if (actor.has(key)) person.put(key, actor.get(key))
            }
            if (standStory && actor == cast.first() && leadStand != null) {
                val phase = standPhase(index)
                person.put("stand_active", phase in 2..6)
            }
            if (actor.has("character_age")) person.put("character_age", actor.get("character_age"))
            people.put(person)
            "${actor.getString("name")} (${actor.getString("master")}): $appearance; $position; $outfit"
        }
        val location = if (factual) "quiet indoor presentation area" else if (standStory && leadStand != null) standPlot.location else "quiet indoor meeting area"
        val before = if (index == 0) "เรื่องยังไม่เริ่มคลี่คลาย" else beat(index - 1).result
        val action = "$speaker ${beat.action}"
        val description = descriptions.joinToString(" | ")
        val image = "Vertical 9:16, 1080 x 1920, neutral white light. $location. $description. $action"
        return JSONObject().put("scene", number).put("duration_seconds", 8)
            .put("characters", people).put("mentioned_characters", JSONArray()).put("offscreen_characters", JSONArray())
            .put("story_day", "DAY01").put("story_time", "14.00 afternoon").put("time_transition", "normal")
            .put("activity", "meeting").put("wardrobe_event", "DAY01_MEETING").put("continuity_group", "DAY01_MEETING")
            .put("location", location).put("start_state", before).put("end_state", beat.result)
            .put("action", action).put("flow_action", "Hold on the speaker and show the listener's reaction.")
            .put("speaker", speaker.takeIf { speech.isNotEmpty() }.orEmpty())
            .put("dialogue", speech).put("narration", "").put("dialogue_turns", JSONArray())
            .put("sound_design", JSONObject().put("ambience", "quiet room tone").put("sfx", "soft clothing movement").put("music", "none"))
            .put("image_prompt", image).put("flow_prompt", "8 seconds. Locked camera. $image. " +
                if (speech.isEmpty()) "No speech. Mouths closed." else "$speaker speaks exactly: $speech")
    }
}
