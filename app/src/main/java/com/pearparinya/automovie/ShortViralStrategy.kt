package com.pearparinya.automovie

import org.json.JSONObject

/** Observed audience feedback and editorial advice, never a prediction of virality. */
internal object ShortViralStrategy {
    @Synchronized fun refresh(file:java.io.File,history:List<JSONObject>,edit:(JSONObject)->JSONObject={ it }):JSONObject {
        val saved=GeminiStoryFiles.read(file)
        val id=saved.getString("id")
        require(id==file.parentFile?.name && id.isNotBlank())
        val updated=edit(JSONObject(saved.toString()))
        require(updated.getString("id")==id)
        updated.put("viralStrategy",analyze(updated,history.filterNot { it.optString("id")==id }+updated))
        if(updated.toString()!=saved.toString()) GeminiStoryFiles.write(file,updated)
        return updated
    }

    fun analyze(post:JSONObject,history:List<JSONObject>):JSONObject {
        val topic=post.optString("topic")
        val measured=IntelligenceAdaptiveLearning.measuredPosts(history,topic)
        val comparable=measured.filter { it.optInt("seconds")==post.optInt("seconds") && it.optInt("seconds")>0 }
        val summary=SocialEngagementLearning.summary(comparable)
        val evidence=IntelligenceAdaptiveLearning.eligibleTheme(summary.count,summary.reach)
        val result=JSONObject().put("version",2).put("trendStatus","unverified_offline")
            .put("trendAdvice","ไม่พบข้อมูลกระแสภายนอกที่ตรวจสอบได้ ใช้แนวคิดต้นฉบับ ไม่อ้างว่าเป็นกระแสปัจจุบัน")
            .put("audienceSampleCount",summary.count).put("audienceReach",summary.reach)
            .put("audienceEvidence",evidence)
        if(evidence) {
            result.put("observedShareRate",summary.shareRate ?: JSONObject.NULL)
            result.put("observedLikeRate",summary.likeRate ?: JSONObject.NULL)
        }
        result.put("observedMetrics",ShortFeedback.aggregate(comparable))
        val reference=post.optJSONObject("trendReference")
        if(reference!=null) {
            val valid=runCatching { ShortFeedback.trendReference(reference.getString("url"),reference.getString("date"),reference.getString("note"),System.currentTimeMillis()) }.getOrNull()
            if(valid!=null && reference.optString("status")=="verified_article" && ShortTrend.verified(reference,post,System.currentTimeMillis())) {
                result.put("trendStatus","verified_article").put("trendAdvice",
                    "VERIFIED • ตรวจพบหัวข้อและวันที่ในบทความ ไม่ยืนยันความนิยม\n"+
                    reference.getString("headline")+"\n"+valid.getString("url")+" • "+valid.getString("date")+
                    " • ตรวจเมื่อ "+java.time.Instant.ofEpochMilli(reference.getLong("fetchedAt")))
            } else if(valid!=null) result.put("trendStatus","manual_reference_unverified").put("trendAdvice","UNVERIFIED • ไม่มีข้อมูลกระแสที่ตรวจสอบได้ • "+reference.optString("access","manual")+" • "+valid.getString("url")+" • "+valid.getString("date")+" • "+valid.getString("note"))
        }
        val criteria=post.optJSONObject("quality")?.optJSONObject("criteria")
        val advice=mutableListOf<String>()
        if(criteria!=null) {
            if(criteria.optInt("hook")<15) advice.add("ทำเหตุการณ์เปิดเรื่องให้เห็นคำถามหรือปัญหาชัดใน 2 วินาทีแรก")
            if(criteria.optInt("payoff")<15) advice.add("ตรวจว่าตอนจบตอบคำถามเปิดเรื่องหรือมีผลลัพธ์ที่เห็นได้จริง")
            if(criteria.optInt("dialogue")<10) advice.add("ตรวจบทพูดภาษาไทยและความเหมาะสมของผู้พูด")
            if(criteria.optInt("audio")<10) advice.add("ตรวจเวลาเสียงและระดับเสียงประกอบก่อนสร้างวิดีโอ")
            if(criteria.optInt("originality")<10) advice.add("เปลี่ยนแก่นเหตุการณ์ ไม่ใช่เพียงเปลี่ยนฉากหรือเสื้อผ้า")
        }
        if(post.optString("storyMechanism")=="seamless_loop") advice.add("ตรวจภาพสุดท้ายเทียบภาพแรกก่อนตัดต่อ ห้ามอ้างว่าลูปสมบูรณ์ก่อนเห็นวิดีโอจริง")
        if(advice.isEmpty()) advice.add("ตรวจคลิปจริงก่อนเผยแพร่ โดยเฉพาะเสียงพูด จังหวะจบ และความต่อเนื่อง")
        result.put("editorialAdvice",org.json.JSONArray(advice))
        return result
    }
    fun report(strategy:JSONObject):String {
        val count=strategy.optInt("audienceSampleCount")
        val audience=if(strategy.optBoolean("audienceEvidence")) {
            "ข้อมูลผลตอบรับที่บันทึกจริง "+count+" คลิป • แชร์ "+String.format(java.util.Locale.ROOT,"%.2f%%",strategy.optDouble("observedShareRate")*100)+" • ถูกใจ "+String.format(java.util.Locale.ROOT,"%.2f%%",strategy.optDouble("observedLikeRate")*100)
        } else "ข้อมูลผลตอบรับคลิปประเภทและความยาวเดียวกันยังไม่เพียงพอ ("+count+" คลิป)"
        val metrics=strategy.optJSONObject("observedMetrics")
        val metricText=if(metrics==null) "" else ShortFeedback.keys.filter { metrics.has(it) }.joinToString("\n") { key ->
            val label=ShortFeedback.labels[ShortFeedback.keys.indexOf(key)]
            val mean=if(key in listOf("averageViewDurationSeconds","completionRate")) "" else
                " • เฉลี่ย "+metrics.optString(key+"Mean","–")
            label+" "+metrics.optString(key)+mean+" ("+metrics.optInt(key+"SampleCount")+" คลิป)"
        }
        val advice=strategy.optJSONArray("editorialAdvice")
        return "กลยุทธ์คลิปสั้น V2\n"+strategy.optString("trendAdvice")+"\n"+audience+"\n"+metricText+"\n"+(if(advice==null) "" else (0 until advice.length()).joinToString("\n") { "• "+advice.getString(it) })+"\nไม่ใช่การพยากรณ์ยอดวิว"
    }
}
