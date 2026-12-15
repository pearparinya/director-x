package com.pearparinya.automovie

import org.json.JSONObject
import java.util.Locale

/** High-confidence cross-beat evidence; never guesses unseen events or changes a score directly. */
internal object ShortGroundedReview {
    private fun text(input:JSONObject,key:String)=input.optString(key).trim().lowercase(Locale.ROOT)
    private val floor=Regex("""\b(?:floor|ground|dirt|mud)\b""")
    private val utensil=Regex("""\b(?:ladle|spoon|fork|knife|chopsticks|spatula|tongs|whisk)\b""")
    private val clean=Regex("""\b(?:washes|rinses|cleans|sanitizes|sterilizes)\b""")
    private val food=Regex("""\b(?:soup|food|rice|sauce|broth|meal|salad|noodles|stew)\b""")
    private val use=Regex("""\b(?:pours|scoops|serves|stirs|cuts|mixes|eats|feeds)\b""")
    private val taste=Regex("""\b(?:tastes|sips|bites|eats|samples|drinks|chews)\b|ชิม|จิบ|กิน""")
    private val uncertain=Regex("""\b(?:not|never|without|tries to|pretends to|might|if|fails to)\b""")
    fun propState(input:JSONObject?,boundary:Int):String {
        if(input==null || boundary !in 0..4) return ""
        val prop=input.optString("prop").trim()
        val place=input.optString("place"+boundary).trim()
        if(prop.isBlank() || place.isBlank()) return ""
        return "Principal prop: "+prop+"; recorded location or holder: "+place+"."
    }
    fun issues(input:JSONObject):List<JSONObject> {
        val result=mutableListOf<JSONObject>()
        fun add(code:String,field:String,i:Int,evidence:String,correction:String) {
            result.add(JSONObject().put("code",code).put("severity","CRITICAL").put("field",field)
                .put("beat",i).put("evidence",evidence).put("correction",correction))
        }
        val prop=text(input,"prop")
        val ref=Regex("(?<![a-z])"+Regex.escape(prop)+"(?![a-z])")
        var dirty=utensil.containsMatchIn(prop) && floor.containsMatchIn(text(input,"place0"))
        var tasted=false
        for(i in 1..4) {
            val action=text(input,"beat$i")
            val speech=text(input,"speech$i").substringAfter(":").trim().trimEnd('!','?','.')
            // Track explicit food-contact utensils across beats. Cleaning must precede use.
            if(prop.isNotBlank() && utensil.containsMatchIn(prop)) {
                if(floor.containsMatchIn(text(input,"place"+(i-1)))) dirty=true
                for(clause in action.split(Regex("""[.;,]|\b(?:and then|then|and)\b"""))) {
                    if(uncertain.containsMatchIn(clause)) continue
                    if(ref.containsMatchIn(clause) && clean.containsMatchIn(clause)) dirty=false
                    if(dirty && ref.containsMatchIn(clause) && food.containsMatchIn(clause) && use.containsMatchIn(clause)) {
                        add("UNCLEAN_FOOD_CONTACT","beat"+i,i,action,"Show cleaning the same utensil before food contact, or use a different safe action. Keep the causal chain and time budget.")
                        break
                    }
                }
                if(floor.containsMatchIn(text(input,"place"+i))) dirty=true
            }
            if(!uncertain.containsMatchIn(action) && taste.containsMatchIn(action)) tasted=true
            if(speech in setOf("อร่อย","อร่อยจัง","อร่อยมาก","อร่อยจริง") && !tasted &&
                food.containsMatchIn((1..4).joinToString(" ") { text(input,"beat"+it) })) {
                add("UNOBSERVED_TASTE","speech"+i,i,speech,"Use a line supported by the visible action, or establish tasting before reporting flavor.")
            }
        }
        val visuals=(1..4).joinToString(" ") { text(input,"beat$it")+" "+text(input,"start$it")+" "+text(input,"end$it") }
        val support=text(input,"support")
        val animal=Regex("""^(?:a |the )?(dog|cat|chicken|duck|goat|sheep|cow|buffalo)(?:[ ,:.].*)?$""").matchEntire(support)?.groupValues?.get(1)
        if(animal!=null && !Regex("\\b"+animal+"s?\\b").containsMatchIn(visuals)) {
            add("UNUSED_ANIMAL_CAST","support",1,support,"Remove the unsupported animal and its unrelated audio, or establish its visible role.")
        }
        val fantasy=Regex("""\b(?:magic|magical|anthropomorphic|humanoid|fantasy|robot|cartoon)\b""").containsMatchIn(visuals+" "+support)
        val birdCarry=Regex("""\b(?:chicken|duck|bird|hen|rooster)\s+(?:grabs?|holds?|carries|picks? up|runs?[^.;]{0,40} with)\b""")
        val method=Regex("""\b(?:beak|bill|claws?|talons?|mouth)\b""")
        val vocal=Regex("""^(?:โฮ่ง|เหมียว|เมี้ยว|กุ๊ก|กุ๊กไก่|เอ้กอีเอ้ก|แบะ|มอ)[!?.\sๆ]*$""")
        for(i in 1..4) {
            val action=text(input,"beat$i")
            val line=text(input,"speech$i")
            if(!fantasy && birdCarry.containsMatchIn(action) && !method.containsMatchIn(action)) {
                add("UNSPECIFIED_ANIMAL_TRANSFER","beat$i",i,action,"Show an anatomically plausible transfer using the animal's actual anatomy and an object of plausible size; otherwise revise the action.")
            }
            if(line.startsWith("support:") && vocal.matches(line.substringAfter(":").trim())) {
                add("ANIMAL_VOICE_AS_DIALOGUE","speech$i",i,line,"Animal calls are environmental or synchronized effects, not lip-synced human dialogue. Remove this line or use an actual supported human utterance.")
            }
        }
        return result
    }
}
