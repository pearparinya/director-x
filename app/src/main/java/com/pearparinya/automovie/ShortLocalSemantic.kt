package com.pearparinya.automovie

import org.json.JSONObject

/** Narrow evidence-preserving normalization. Never invent actions or alter ledger fields. */
internal object ShortLocalSemantic {
    private val flags=RegexOption.IGNORE_CASE
    private val uncertain=Regex("""\b(?:not|never|tries|pretends|might|if|imagines|without)\b""",flags)
    private fun noun(prop:String)=Regex.escape(prop.trim())
    fun normalize(input:JSONObject,allowed:Set<String>?=null) {
        // Remove only an explicitly registered but visually absent animal and its isolated call.
        val support=input.optString("support").trim()
        val animal=Regex("^(?:a |the )?(dog|cat|chicken|duck|goat|sheep|cow|buffalo)(?:[ ,:.].*)?$",flags).matchEntire(support)?.groupValues?.get(1)
        val visual=(1..4).joinToString(" ") { input.optString("beat$it")+" "+input.optString("start$it")+" "+input.optString("end$it") }
        if(animal!=null && !Regex("\\b"+animal+"s?\\b",flags).containsMatchIn(visual) && (allowed==null || "support" in allowed)) {
            val spoken=(1..4).filter { input.optString("speech$it").startsWith("SUPPORT:",true) }
            val call=Regex("""^(?:โฮ่ง|เหมียว|เมี้ยว|กุ๊ก|กุ๊กไก่|เอ้กอีเอ้ก|แบะ|มอ)[!?.\sๆ]*$""")
            if(spoken.all { (allowed==null || "speech$it" in allowed) && call.matches(input.optString("speech$it").substringAfter(":").trim()) }) {
                input.put("support","")
                spoken.forEach { input.put("speech$it","") }
            }
        }
        val prop=input.optString("prop").trim()
        if(prop.length !in 2..60) return
        for(i in 1..4) {
            val key="beat$i"
            if(allowed!=null && key !in allowed) continue
            if(!input.has(key)) continue
            val action=input.optString(key)
            if(uncertain.containsMatchIn(action)) continue
            // Expand a coordinated participle into an explicit subject, preserving the object,
            // condition, destination and every other action exactly.
            val pattern=Regex("""\b(PIA) (sits|kneels) on the (ground|floor), placing (the (?:bent |wet |dirty |damaged )?PROP_TOKEN beside him)\b""".replace("PROP_TOKEN",noun(prop)),flags)
            val normalized=pattern.replace(action) { m ->
                m.groupValues[1]+" "+m.groupValues[2]+" on the "+m.groupValues[3]+" and "+m.groupValues[1]+" places "+m.groupValues[4]
            }
            if(normalized!=action) input.put(key,normalized)
        }
    }
    fun resolvedPlacement(first:String,last:String,end:String,prop:String):Boolean {
        if(prop.trim().length !in 2..60 || listOf(last,end).any { uncertain.containsMatchIn(it) }) return false
        val p=noun(prop)
        // Only a setup that explicitly intends to put the object down is resolved by placement.
        val setup=Regex("""\bPIA (?:tries to|prepares to|reaches to) (?:put|place|set) the PROP_TOKEN (?:on the ground|on the floor)\b""".replace("PROP_TOKEN",p),flags)
        val actual=Regex("""\bPIA (?:puts|places|sets) the PROP_TOKEN on the (ground|floor)\b""".replace("PROP_TOKEN",p),flags).find(last) ?: return false
        val frame=Regex("""\b(?:the )?PROP_TOKEN (?:is |rests )?on the DEST_TOKEN\b""".replace("PROP_TOKEN",p).replace("DEST_TOKEN",actual.groupValues[1]),flags)
        return setup.containsMatchIn(first) && frame.containsMatchIn(end)
    }
}
