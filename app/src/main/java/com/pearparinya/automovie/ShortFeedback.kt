package com.pearparinya.automovie

import org.json.JSONObject

/** Manually transcribed platform measurements; missing values remain absent. */
internal object ShortFeedback {
    val keys=listOf("reach","shares","likes","comments","views","followers","revenueBaht","watchTimeSeconds","averageViewDurationSeconds","completionRate","rewatches")
    val labels=listOf("ยอดเข้าถึง","ยอดแชร์","ยอดถูกใจ","ความคิดเห็น","ยอดวิว","ผู้ติดตามใหม่","รายได้ (บาท)","เวลารับชมรวม (วินาที)","เวลารับชมเฉลี่ย (วินาที)","อัตราดูจบ (0–1)","จำนวนดูซ้ำ")
    private val counts = setOf("reach","shares","likes","comments","views","followers","rewatches")
    fun valid(key:String, value:Double):Boolean =
        key in keys && value.isFinite() && value>=0 &&
        (key!="completionRate" || value<=1) &&
        (key !in counts || (value<=9007199254740991.0 && value%1.0==0.0))

    fun parse(key:String,text:String):Double {
        val number=text.trim().toBigDecimalOrNull() ?: error("กรุณากรอกตัวเลข")
        val value=number.toDouble()
        require(valid(key,value) && number.compareTo(java.math.BigDecimal.valueOf(value))==0) {
            when(key) {
                "completionRate" -> "กรอกอัตราส่วนตั้งแต่ 0 ถึง 1"
                in counts -> "กรอกจำนวนเต็มตั้งแต่ 0 ถึง 9007199254740991"
                else -> "กรอกค่าตั้งแต่ 0 โดยตรวจหน่วยและความละเอียดของตัวเลข"
            }
        }
        return value
    }

    fun measurement(e:JSONObject,key:String):Double? =
        (e.opt(key) as? Number)?.toDouble()?.takeIf { valid(key,it) }

    fun record(post:JSONObject,values:Map<String,Double>,now:Long):JSONObject {
        require(values.keys.all { it in keys } && keys.take(3).all { it in values })
        require(now>0 && values.all { (k,v) -> valid(k,v) })
        require(values.getValue("reach")>0 || (values.getValue("shares")==0.0 && values.getValue("likes")==0.0))
        val e=post.optJSONObject("engagement")?.let { JSONObject(it.toString()) } ?: JSONObject()
        keys.forEach { e.remove(it) }
        e.put("source","manual").put("recordedAt",now)
        values.forEach { (k,v) -> e.put(k,v) }
        return JSONObject(post.toString()).put("engagement",e)
    }
    fun aggregate(posts:List<JSONObject>):JSONObject {
        val rows=IntelligenceAdaptiveLearning.latestPosts(posts).filter(IntelligenceAdaptiveLearning::validMeasurement).mapNotNull { it.optJSONObject("engagement") }
        val result=JSONObject()
        for(key in keys) {
            val values=rows.mapNotNull { measurement(it,key) }
            if(values.isNotEmpty()) {
                val mean=values.foldIndexed(0.0) { i,avg,v -> avg+(v-avg)/(i+1) }
                val value=if(key in listOf("averageViewDurationSeconds","completionRate")) mean else values.sum()
                if(value.isFinite()) result.put(key,value)
                result.put(key+"Mean",mean)
                result.put(key+"SampleCount",values.size)
            }
        }
        return result
    }
    fun trendReference(url:String,date:String,note:String,now:Long):JSONObject {
        val uri=java.net.URI(url.trim())
        require(uri.scheme=="https" && !uri.host.isNullOrBlank() && uri.userInfo==null && uri.port in listOf(-1,443))
        require(now>0)
        val day=java.time.LocalDate.parse(date)
        val today=java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.of("Asia/Bangkok")).toLocalDate()
        require(!day.isAfter(today) && !day.isBefore(today.minusDays(30)))
        require(note.isNotBlank() && note.length<=500)
        return JSONObject().put("source",uri.host.lowercase()).put("url",uri.normalize().toString().substringBefore("#")).put("date",day.toString()).put("note",note.trim()).put("status","manual_reference_unverified")
    }
}
