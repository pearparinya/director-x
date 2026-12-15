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
    private val speciesAliases=listOf("cat" to "แมว","dog" to "สุนัข|หมา","chicken" to "ไก่","duck" to "เป็ด","goat" to "แพะ","sheep" to "แกะ","cow" to "วัว","buffalo" to "ควาย")
    fun absentAnimal(support:String,visual:String):Boolean {
        val entry=speciesAliases.firstOrNull { (en,th) ->
            Regex("^(?:a |the )?"+en+"(?:[ ,:.].*)?$",RegexOption.IGNORE_CASE).matches(support.trim()) ||
                Regex("^(?:"+th+")(?:สี[ก-๙]+|ตัว[ก-๙]+)?$").matches(support.trim())
        } ?: return false
        return !Regex("\\b"+entry.first+"s?\\b|"+entry.second,RegexOption.IGNORE_CASE).containsMatchIn(visual)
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
        if(absentAnimal(support,visuals)) {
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
        if(prop.isNotBlank()) {
            val initial=text(input,"start1")
            val holder=Regex("""(?:\bpia (?:stands |is )?(?:holding|holds) (?:the |a |an )?(?:empty )?|นายเปีย(?:ยืน)?ถือ(?:[ ]*)?)"""+Regex.escape(prop))
            val held=holder.containsMatchIn(initial)
            val owner=Regex("""^(?:pia|นายเปีย|(?:his )?hands?|ในมือ|มือ)$""")
            if(held && text(input,"place0").isNotBlank() && !owner.matches(text(input,"place0"))) {
                add("INITIAL_HOLDER_CONFLICT","start1",1,initial,"Align initial holder with the explicit opening frame, or show the actual pickup before holding the prop.")
            }
            val empty=Regex("""(?:empty (?:the )?"""+Regex.escape(prop)+"""|"""+Regex.escape(prop)+"""(?: is)? empty|"""+Regex.escape(prop)+"""เปล่า)""")
            val full=Regex("""(?:water fills (?:the )?"""+Regex.escape(prop)+"""|"""+Regex.escape(prop)+"""(?: is)? full of water|น้ำไหลเต็ม"""+Regex.escape(prop)+""")""")
            for(i in 1..4) {
                val action=text(input,"beat$i")
                if(full.containsMatchIn(action) && empty.containsMatchIn(text(input,"end$i")) &&
                    !Regex("""\b(?:drains|empties|leaks|spills)\b|ไหลออก|รั่ว|เทออก|หก""").containsMatchIn(action))
                    add("CONTENT_STATE_CONFLICT","beat$i",i,action,"Show the actual change from full to empty or make the end frame match the visible action.")
            }
        }
        return result
    }
}
