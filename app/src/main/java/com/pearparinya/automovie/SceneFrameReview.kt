package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** Human approval bound to exact scene/reference bytes, never an automated likeness score. */
internal object SceneFrameReview {
    private val fields=listOf("scene","ep","characters","offscreen_characters","mentioned_characters","action","flow_action","location","start_state","end_state","speaker","dialogue","narration","image_prompt","flow_prompt","framing","lighting","story_time","story_day","activity","wardrobe_event","props","continuity_group")
    private fun canonical(value: Any?): String = when(value) {
        is JSONObject -> value.keys().asSequence().toList().sorted().joinToString(prefix="{",postfix="}") { JSONObject.quote(it)+":"+canonical(value.opt(it)) }
        is JSONArray -> (0 until value.length()).joinToString(prefix="[",postfix="]") { canonical(value.opt(it)) }
        else -> JSONArray().put(value).toString()
    }
    /** Keep the historical Studio approval representation; the structured scene
     * fingerprint independently binds character metadata and exact raw speech.
     */
    fun studioFacts(scene: JSONObject, spec: FlowSceneSpec): String =
        spec.copy(cast=spec.cast.map { it.copy(englishName="") },
            speaker=scene.optString("speaker"),dialogue=scene.optString("dialogue"),
            narration=scene.optString("narration")).toString()

    fun fingerprint(scene: JSONObject, image: File, masters: List<File>, resolvedFacts: String=""): String? {
        if(!image.isFile || image.length()==0L || masters.isEmpty() || masters.any { !it.isFile || it.length()==0L }) return null
        return runCatching {
            val facts=JSONObject(); fields.forEach { facts.put(it,scene.opt(it) ?: JSONObject.NULL) }
            if(scene.optJSONArray("dialogue_turns")?.length()?.let { it>0 }==true) facts.put("dialogue_turns",scene.optJSONArray("dialogue_turns"))
            // Empty inventories are equivalent to legacy scenes with no inventory.
            // A nonempty inventory requires explicit approval, never a legacy fallback.
            if(scene.has("cinematic_props") && !scene.isNull("cinematic_props")) {
                val inventory=scene.getJSONArray("cinematic_props")
                if(inventory.length()>0) {
                    CinematicPropCodec.decode(inventory.toString())
                    facts.put("cinematic_props",inventory)
                }
            }
            val input=canonical(facts)+"|"+resolvedFacts+"|"+EpisodeMedia.digest(image)+"|"+masters.joinToString("|") { EpisodeMedia.digest(it) }
            MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }
    fun current(scene: JSONObject, image: File, masters: List<File>, resolvedFacts: String=""): Boolean {
        val actual=fingerprint(scene,image,masters,resolvedFacts) ?: return false
        return IntelligenceQualityBrain.currentApproval(scene.optString("approved_frame_sha256"),actual)
    }
    fun approve(scene: JSONObject,image: File,masters: List<File>, resolvedFacts: String="") {
        scene.put("approved_frame_sha256",requireNotNull(fingerprint(scene,image,masters,resolvedFacts)) { "ขาดภาพฉากหรือ MASTER" })
    }
}
