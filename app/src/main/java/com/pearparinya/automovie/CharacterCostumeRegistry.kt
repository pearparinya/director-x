package com.pearparinya.automovie

/** Versioned signature outfits: no random selection or dependence on story title. */
internal object CharacterCostumeRegistry {
    val outfits = listOf(
        "PIAROS|royal purple black gold filigree coat|black fitted trousers|black gold-trim boots|amethyst brooch",
        "VALTOR|violet silver imperial jacket|charcoal trousers|silver buckle boots|violet signet",
        "DRAEVEN|black crimson leather coat|black cargo trousers|black combat boots|red clasp",
        "CASSIAN|navy gold double-breasted coat|navy trousers|brown boots|gold pin",
        "ALDRIC|ivory gold embroidered mantle|sand trousers|brown boots|gold pendant",
        "VAREK|silver black paneled jacket|graphite trousers|steel-gray boots|metal cuff",
        "ZEVRAN|electric blue fitted jacket|navy joggers|blue boots|silver wristband",
        "REIVAN|indigo violet travel coat|charcoal trousers|indigo boots|violet clasp",
        "ELDROS|brown emerald woven coat|earth trousers|brown boots|leaf brooch",
        "KAEL|azure silver tailored jacket|navy trousers|silver-gray boots|mirror pin",
        "LUCIEN|copper black waistcoat|black trousers|copper buckle boots|pocket watch",
        "AZREK|orange crimson fighter jacket|charcoal trousers|red boots|bronze cuff",
        "BRAMOR|ochre brown structured tunic|brown trousers|tan boots|stone pendant",
        "ZARETH|silver navy detective coat|navy trousers|black shoes|silver pin",
        "TORVAN|gray copper utility jacket|gray trousers|brown boots|copper wristwatch",
        "ORVION|gold amber embroidered jacket|cream trousers|gold-trim boots|sun brooch",
        "VEXOR|purple black asymmetric coat|black trousers|purple boots|geometric clasp",
        "MORVANE|obsidian gold high collar coat|black trousers|black boots|gold signet",
        "SERAPHINE|pearl blue tailored blouse|navy skirt|blue ankle boots|pearl earrings",
        "NYXARA|violet black gothic jacket|black skirt|black boots|violet pendant",
        "AURELIA|ivory gold embroidered tunic|cream trousers|gold flats|gold brooch",
        "ELARA|rose silver fitted jacket|rose skirt|silver boots|star pendant",
        "VELORA|scarlet gold structured coat|black trousers|scarlet boots|gold clasp",
        "LYSANDRA|ruby silver athletic jacket|gray trousers|ruby boots|silver cuff",
        "ISOLDE|ice blue silver cape jacket|navy trousers|blue boots|moon brooch"
    ).associate { row ->
        val parts = row.split('|')
        parts[0] to "Top: ${parts[1]}; Bottom: ${parts[2]}; Shoes: ${parts[3]}; Accessories: ${parts[4]}"
    }
    fun outfit(alias: String): String? = outfits[alias.uppercase(java.util.Locale.ROOT)]
}
