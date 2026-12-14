package com.pearparinya.automovie

import java.util.Locale
import com.pearparinya.automovie.SocialIntelligence.Route

/** Caller supplies only enabled, configured routes. Never treat another key as another model. */
internal object ShortModelRouting {
    data class Signal(val failedProbe:Boolean=false,val merit:Int=0,val millis:Long=0)
    fun fingerprint(route:Route,secret:String):String {
        val hash=java.security.MessageDigest.getInstance("SHA-256")
            .digest((secret+"\n"+route.model).toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        return "health_"+route.provider.id+"_"+route.slot+"_"+hash
    }
    fun failedProbe(result:String,lastProduction:Long,lastTest:Long)=
        result.startsWith("ทดสอบไม่ผ่าน") && lastTest>=lastProduction

    fun modelId(model:String)=model.lowercase(Locale.ROOT).trim().removeSuffix(":free").substringAfterLast('/')
    fun choose(routes:List<Route>, review:Boolean, pinned:String, model:String, used:List<Route>,
               blocked:Set<StoryProvider>, cursor:Int, signals:Map<Route,Signal> = emptyMap(),
               exclude:Route?=null):Route? {
        val available=routes.filter { it.provider in StoryProvider.activeProviders && it.provider !in blocked &&
            it!=exclude && (pinned=="auto" || pinned==it.provider.id) && (model.isBlank() || model==it.model) }
        if(available.isEmpty()) return null
        val order=if(review) listOf(StoryProvider.GROQ,StoryProvider.OPENROUTER,StoryProvider.COHERE,StoryProvider.GEMINI)
            else listOf(StoryProvider.GEMINI,StoryProvider.GROQ,StoryProvider.OPENROUTER,StoryProvider.COHERE)
        val seenModels=used.map { modelId(it.model) }.toSet()
        val seenProviders=used.map { it.provider }.toSet()
        val last=used.lastOrNull()
        val ranked=compareBy<Route> { signals[it]?.failedProbe==true }
            .thenBy { (signals[it]?.millis ?: 0L)>timeoutCap(it.provider) }
            .thenBy { modelId(it.model) in seenModels }
            .thenBy { last!=null && modelId(it.model)==modelId(last.model) }
            .thenBy { it.provider in seenProviders }
            .thenBy { last?.provider==it.provider }
            .thenByDescending { signals[it]?.merit ?: 0 }
            .thenBy { (signals[it]?.millis ?: 0L).takeIf { ms -> ms>0 } ?: Long.MAX_VALUE }
            .thenBy { order.indexOf(it.provider) }
        val best=available.minWithOrNull(ranked) ?: return null
        val tied=available.filter { ranked.compare(best,it)==0 }
        return tied[Math.floorMod(cursor,tied.size)]
    }

    fun timeoutCap(provider:StoryProvider):Long=when(provider) {
        StoryProvider.OPENROUTER -> 8_000L
        StoryProvider.GROQ -> 8_000L
        else -> 12_000L
    }
    fun retryable(status:Int?)=status==null || status in setOf(429,500,502,503,504)
    fun evidence(previous:Int?,score:Int,passed:Boolean)=when {
        passed -> 100
        previous==null -> score.coerceIn(0,100)-90
        else -> (score-previous).coerceIn(-100,100)
    }
}
