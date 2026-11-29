package com.pearparinya.automovie

import org.json.JSONObject

/** Context guides planning; warnings do not silently rewrite an approved wardrobe. */
internal object WardrobeContext {
    const val detailLock = "WARDROBE DETAIL LOCK: Bind every item to its named wearer and chosen wardrobe source. Match the same shirt or dress neckline, collar, sleeves, cuffs, buttons, seams, waist and hem; trousers or skirt cut, length, pockets and fabric; belt width, color and buckle; footwear toe, heel, sole, strap count, crossing and fastening. Preserve each specified brooch, jewelry item, watch and scarf, including count, shape, color, pattern and anatomical side. Do not add decorative jewelry, a belt or a brooch for poster styling. When a reviewed outfit image is attached, copy visible construction from that person's image; for hidden details use their written outfit. Do not transfer an item between people or infer that an obscured item has been removed."
    const val planning = """CONTEXTUAL WARDROBE: Plan complete Top, Bottom, Shoes and Accessories for EVERY visible character based on that character's role, activity, setting, weather and story period, not the clothes in their identity MASTER. Distinguish active helpers from bystanders and patients from staff; do not assign an occupation or imply everyone is participating. For flood rescue, dress each active helper in practical work clothes and footwear suitable for the depicted water and activity; boots or protective gear only when appropriate and available. For hospital scenes use role-appropriate medical clothing for staff and suitable patient clothing for admitted patients, while visitors wear ordinary clothes. Respect cultural and story context. Specify garment construction, belt and buckle or no belt, shoe shape and strap arrangement, and an accessory inventory with placement (or none) in the existing Top / Bottom / Shoes / Accessories fields. Choose detailed consistent outfits before the first continuous scene, copy the exact outfit across the existing same-day continuity contract, and never silently replace a user's selected outfit. If a planned outfit conflicts with the situation, flag it for user review rather than inventing a change. When signature_outfit is supplied, copy its Top, Bottom, Shoes and Accessories verbatim across stories and episodes; never redesign it unless explicitly requested by the user. For STAND stories without a registered outfit, design each human's original signature outfit around the actually assigned STAND reference palette, armor motifs, personality and power; never copy human MASTER clothing. Keep STAND armor unchanged. Choose distinct silhouettes, fabrics, footwear and accessories for each wearer. Establish a coherent story world and varied plot-motivated locations, preserving geography and same-day outfits. Nonhuman characters retain their own natural anatomy and markings."""
    const val image = "CONTEXTUAL WARDROBE: Use each character’s written outfit and role, respecting the activity; flag unclear or unsuitable clothes or footwear for review. Do not silently change clothing. Preserve the outfit across continuous scenes. " + detailLock
    private val flood=Regex("(?i)flood|floodwater|น้ำท่วม|อุทกภัย")
    private val helping=Regex("(?i)rescu|relief|deliver|carrying|help(?:ing)?|ช่วย|กู้ภัย|แจก|ลำเลียง|ขนของ")
    private val questionable=Regex("(?i)leather jacket|formal (?:gown|dress)|high heels?|ชุดราตรี|เดรส|เสื้อหนัง|แจ็คเก็ตหนัง|แจ็กเก็ตหนัง|รองเท้าส้นสูง")
    fun warnings(scene: JSONObject): List<String> {
        val text=listOf("location","action","flow_action","start_state").joinToString(" ") { scene.optString(it) }
        if(!flood.containsMatchIn(text) || !helping.containsMatchIn(text)) return emptyList()
        val people=scene.optJSONArray("characters") ?: return emptyList()
        return (0 until people.length()).mapNotNull { i ->
            val p=people.optJSONObject(i) ?: return@mapNotNull null
            if(questionable.containsMatchIn(p.optString("outfit"))) "${p.optString("name").ifBlank { "ตัวละคร" }}: ตรวจว่าชุดและรองเท้าเหมาะกับบทบาทในฉากน้ำท่วม หากลงช่วยให้แก้ชุดตามบทก่อนสร้างภาพ" else null
        }
    }
}
