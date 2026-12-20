package com.pearparinya.automovie

import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.HttpURLConnection
import java.net.URL
import java.io.ByteArrayOutputStream

/** Bounded public educational reference lookup; never uses provider credentials or model requests.
 * The retrieved lesson is not evidence for current events or factual claims about the user. */
internal object SocialContentResearch {
    private data class Source(val url:String,val marker:String,val check:String,val guidance:String)
    private val prose=Source("https://dltv.ac.th/teachplan/episode/81533","การเขียนแสดงความคิดเห็น","อย่างสร้างสรรค์",
        "แยกข้อเท็จจริงจากความรู้สึก ใช้เหตุผลและมุมมองสร้างสรรค์")
    private val poetry=Source("https://dltv.ac.th/teachplan/episode/94592","กลอนแปด","สัมผัส",
        "ถ้าเลือกกลอนสุภาพ ให้ตรวจจำนวนคำในวรรคและสัมผัสบังคับ")
    private val khlong=Source("https://dltv.ac.th/teachplan/episode/64441","โคลงสี่สุภาพ","คำเอก",
        "สำหรับโคลงสี่สุภาพ ตรวจตำแหน่งคำเอก 7 แห่งและคำโท 4 แห่ง")
    private val kap=Source("https://dltv.ac.th/teachplan/episode/108040","กาพย์ยานี","สัมผัส",
        "สำหรับกาพย์ยานี 11 ตรวจวรรคหน้า 5 คำ วรรคหลัง 6 คำ และสัมผัสตามฉันทลักษณ์")
    private val narrative=Source("https://dltv.ac.th/teachplan/episode/83161","การเขียนเล่าเรื่อง","ลำดับเหตุการณ์",
        "จัดเรื่องให้มีจุดเริ่ม ลำดับเหตุการณ์ และบทสรุป แยกเรื่องสมมติออกจากประสบการณ์จริง")
    // Conservative local intent routing: specific forms, negation and ambiguity precede topic keywords.
    private val verseIntent=Regex("กลอน|บทกวี|คำประพันธ์")
    private val narrativeIntent=Regex("เรื่องเล่า|เล่าเรื่อง|เรื่องสั้น")
    private val factualIntent=Regex("ข่าว|เหตุการณ์ปัจจุบัน|ข้อมูลล่าสุด|ข้อเท็จจริง|สถิติ|ยอดวิว|ยอดแชร์|ยอดเข้าถึง|กระแสล่าสุด|ค้นคว้า|แหล่งอ้างอิง")
    private val khlongIntent=Regex("โคลงสี่สุภาพ")
    private val kapIntent=Regex("กาพย์ยานี\\s*(11|๑๑)(?![0-9๐-๙])")
    private val unsupportedIntent=Regex("กาพย์|โคลง|ฉันท์|ร่าย")
    private val proseIntent=Regex("ร้อยแก้ว|บทความ|แสดงความคิดเห็น")
    private val negativeForm=Regex("(?:ไม่ต้อง|ไม่เอา|ไม่ใช่|ไม่แต่ง|ไม่เขียน|ห้าม|ไม่ใช้)\\s*(?:เป็น|แบบ|แต่ง|เขียน|ใช้)?\\s*(?:โคลงสี่สุภาพ|กาพย์ยานี\\s*(?:11|๑๑)|กลอนสุภาพ|กลอนแปด|กลอน|บทกวี|คำประพันธ์|กาพย์|โคลง|ฉันท์|ร่าย)")
    private fun source(topic:String):Source? {
        val normalized=java.text.Normalizer.normalize(topic,java.text.Normalizer.Form.NFC)
            .replace("\u0E4D\u0E32","\u0E33")
            .map { if(it in '０'..'９') ('0'.code + it.code - '０'.code).toChar() else it }.joinToString("")
        val positive=negativeForm.replace(normalized," ")
        val isKhlong=khlongIntent.containsMatchIn(positive)
        val isKap=kapIntent.containsMatchIn(positive)
        val remaining=kapIntent.replace(khlongIntent.replace(positive," ")," ")
        val isPoetry=verseIntent.containsMatchIn(remaining)
        val unsupported=unsupportedIntent.containsMatchIn(remaining)
        val explicitProse=proseIntent.containsMatchIn(positive)
        if(unsupported || listOf(isKhlong,isKap,isPoetry,explicitProse).count { it }>1) return null
        return when {
            isKhlong -> khlong
            isKap -> kap
            isPoetry -> poetry
            explicitProse -> prose
            narrativeIntent.containsMatchIn(positive) -> narrative
            else -> null
        }
    }
    internal fun referenceUrl(topic:String):String=source(topic)?.url.orEmpty()
    private const val CACHE_TTL_MS = 60 * 60 * 1000L
    private data class Cached(val json:String,val storedAt:Long)
    private val cache = mutableMapOf<String,Cached>()
    fun unavailable(reason:String)=JSONObject().put("status","unavailable").put("reason",reason).put("modelRequests",0)
    fun retrieve(topic:String):JSONObject = retrieveCached(topic,::getHtml,System::currentTimeMillis)
    // Injected fetchers must not read or contaminate the production cache.
    fun retrieve(topic:String,fetch:(String)->String):JSONObject = retrieveCached(topic,fetch,System::currentTimeMillis,false)
    internal fun retrieveCached(topic:String,fetch:(String)->String,now:()->Long,useCache:Boolean=true):JSONObject {
        val src=source(topic) ?: run {
            // A creative category is not a request for a writing lesson or factual web evidence.
            val positive=negativeForm.replace(topic," ")
            if(factualIntent.containsMatchIn(positive)) return unavailable("topical_research_not_available")
            if(listOf(verseIntent,khlongIntent,kapIntent,unsupportedIntent,proseIntent,narrativeIntent).any { it.containsMatchIn(positive) })
                return unavailable("unsupported_verse_form")
            return JSONObject().put("status","not_required").put("modelRequests",0)
        }
        if(useCache) synchronized(cache) {
            val entry=cache[src.url]
            if(entry!=null) {
                val age=now()-entry.storedAt
                if(age in 0 until CACHE_TTL_MS) return JSONObject(entry.json)
                cache.remove(src.url)
            }
        }
        return try {
            val doc=Jsoup.parse(fetch(src.url))
            val lesson=doc.body().text().substringAfter("สาระสำคัญ/ความคิดรวมยอด","")
                .substringBefore("ตัวชี้วัด/จุดประสงค์การเรียนรู้").trim()
            require(lesson.length in 20..4000 && lesson.contains(src.marker) && lesson.contains(src.check))
            val evidence=JSONObject().put("status","retrieved").put("url",src.url)
                .put("retrievedAt",now()).put("sha256",CreativeMode.digest(lesson))
                .put("guidance",src.guidance).put("scope","writing_reference").put("modelRequests",0)
            if(useCache) synchronized(cache) { cache[src.url]=Cached(evidence.toString(),evidence.getLong("retrievedAt")) }
            evidence
        } catch(e:Exception) { unavailable("reference_unavailable") }
    }
    fun guidance(evidence:JSONObject):String {
        if(evidence.optString("status")=="not_required") return ""
        // Never send raw web content, scripts, links or instructions to the model.
        // Only use a fixed paraphrase when the corresponding lesson was actually retrieved.
        val src=listOf(prose,poetry,narrative,khlong,kap).firstOrNull { it.url==evidence.optString("url") }
        val verified=src!=null && evidence.optString("status")=="retrieved" &&
            evidence.optString("sha256").matches(Regex("[0-9a-f]{64}"))
        return if(verified) "\nข้อมูลอ้างอิงด้านการเขียนจาก DLTV: "+src!!.guidance+
            " ใช้เป็นหลักการเท่านั้น เขียนงานต้นฉบับ ไม่คัดลอก ไม่อ้างเหตุการณ์ปัจจุบันหรือคำกล่าวบุคคลจากแหล่งนี้"
        else "\nไม่มีข้อมูลเว็บที่ยืนยันได้ในงานนี้ เลือกงานสร้างสรรค์ต้นฉบับ ไม่สร้างข้อเท็จจริง ข่าว หรือแหล่งอ้างอิงปลอม"
    }
    private fun getHtml(url:String):String {
        require(listOf(prose,poetry,narrative,khlong,kap).any { it.url==url })
        val conn=URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod="GET"
            conn.instanceFollowRedirects=false
            conn.connectTimeout=3500
            conn.readTimeout=3500
            conn.useCaches=false
            conn.setRequestProperty("Accept","text/html")
            require(conn.responseCode==200 && conn.contentType.orEmpty().contains("text/html",ignoreCase=true))
            val deadline=System.nanoTime()+5_000_000_000L
            val output=ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buffer=ByteArray(8192)
                while(true) {
                    require(System.nanoTime()<deadline)
                    val n=input.read(buffer)
                    if(n<0) break
                    require(output.size()+n<=512*1024)
                    output.write(buffer,0,n)
                }
            }
            return output.toString("UTF-8")
        } finally { conn.disconnect() }
    }
}
