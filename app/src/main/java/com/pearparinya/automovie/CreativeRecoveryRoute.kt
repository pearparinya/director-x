package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject

/** Resolve existing job identities only against their original, still-current inputs. */
internal object CreativeRecoveryRoute {
    data class SeoTarget(val index:Int,val field:SocialPostText.Field,val key:String,val identity:String)
    fun seoKey(project:String,story:JSONObject,index:Int,field:SocialPostText.Field):String {
        val ep=if(index>=0) story.optJSONArray("episodes")?.optJSONObject(index) else null
        return JSONArray().put(project).put(if(index<0) "whole" else ep?.optString("id")?.takeIf { it.isNotBlank() } ?: ("ep:"+(ep?.optInt("ep",index+1) ?: index+1))).put(field.name).toString()
    }
    fun seoIdentity(key:String,context:String,old:String)="seo/"+key+CreativeMode.digest(context+old)
    fun seo(identity:String,project:String,story:JSONObject,saved:(String)->String):SeoTarget?=runCatching {
        require(CreativeMode.api(story) && identity.startsWith("seo/"))
        val raw=identity.removePrefix("seo/")
        require(raw.length>64)
        val key=raw.dropLast(64)
        val parts=JSONArray(key)
        require(parts.length()==3 && parts.getString(0)==project)
        val field=SocialPostText.Field.valueOf(parts.getString(2))
        val episodes=story.getJSONArray("episodes")
        val index=(-1 until episodes.length()).single { seoKey(project,story,it,field)==key }
        require(seoIdentity(key,CreativeSocial.seoContext(story,index),saved(key))==identity)
        SeoTarget(index,field,key,identity)
    }.getOrNull()

    fun catalogDigest(catalog:JSONArray):String=CreativeMode.digest((0 until catalog.length()).map { i ->
        val row=catalog.getJSONObject(i)
        JSONArray().put(row.getString("id")).put(row.getString("sha256")).toString()
    }.sorted().joinToString("\n"))
    fun castOrigin(autoDirector:Boolean,draft:String,catalog:JSONArray):JSONObject=JSONObject()
        .put("autoDirector",autoDirector).put("draftHash",CreativeMode.digest(draft)).put("catalogHash",catalogDigest(catalog))
    fun sameCatalog(origin:JSONObject,catalog:JSONArray):Boolean=runCatching {
        origin.getString("catalogHash")==catalogDigest(catalog)
    }.getOrDefault(false)
    fun castDraft(origin:JSONObject,read:(Boolean)->String?):JSONObject?=runCatching {
        require(origin.opt("autoDirector") is Boolean)
        val raw=read(origin.getBoolean("autoDirector")) ?: error("ไม่พบร่างเดิม")
        require(CreativeMode.digest(raw)==origin.getString("draftHash"))
        val draft=JSONObject(raw)
        require(draft.optString("channel").isNotBlank() && draft.optInt("category",-1)>=0 &&
            draft.optString("format") in setOf("short","long") && draft.optInt("seconds")>0)
        draft
    }.getOrNull()
}
