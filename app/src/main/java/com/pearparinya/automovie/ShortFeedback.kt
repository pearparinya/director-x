package com.pearparinya.automovie

import org.json.JSONObject

/** Manually transcribed platform measurements; missing values remain absent. */
internal object ShortFeedback {
    val keys=listOf("reach","shares","likes","comments","views","followers","revenueBaht","watchTimeSeconds","averageViewDurationSeconds","completionRate","rewatches")
    fun record(post:JSONObject,values:Map<String,Double>,now:Long):JSONObject {
        require(values.keys.all { it in keys } && keys.take(3).all { it in values })
        require(now>0 && values.values.all { it.isFinite() && it>=0 })
        require(values["completionRate"]?.let { it<=1.0 }!=false)
        require(values.filterKeys { it in listOf("reach","shares","likes","comments","views","followers","rewatches") }.values.all { it<=9007199254740991.0 && it%1.0==0.0 })
        require(values.getValue("reach")>0 || (values.getValue("shares")==0.0 && values.getValue("likes")==0.0))
        val e=JSONObject().put("source","manual").put("recordedAt",now)
        values.forEach { (k,v) -> e.put(k,v) }
        return JSONObject(post.toString()).put("engagement",e)
    }
    fun aggregate(posts:List<JSONObject>):JSONObject {
        val rows=IntelligenceAdaptiveLearning.latestPosts(posts).filter(IntelligenceAdaptiveLearning::validMeasurement).mapNotNull { it.optJSONObject("engagement") }
        val result=JSONObject()
        for(key in keys) {
            val values=rows.map { it.optDouble(key,Double.NaN) }.filter { it.isFinite() && it>=0 && (key!="completionRate" || it<=1.0) }
            if(values.isNotEmpty()) {
                result.put(key,if(key in listOf("averageViewDurationSeconds","completionRate")) values.average() else values.sum())
                result.put(key+"SampleCount",values.size)
            }
        }
        return result
    }
    fun trendReference(url:String,date:String,note:String,now:Long):JSONObject {
        val uri=java.net.URI(url.trim())
        require(uri.scheme=="https" && !uri.host.isNullOrBlank() && uri.userInfo==null)
        val day=java.time.LocalDate.parse(date)
        val today=java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneOffset.UTC).toLocalDate()
        require(!day.isAfter(today) && !day.isBefore(today.minusDays(30)))
        require(note.isNotBlank() && note.length<=500)
        return JSONObject().put("url",uri.toString()).put("date",day.toString()).put("note",note.trim()).put("status","manual_reference_unverified")
    }
}
