package com.pearparinya.automovie

/** Versioned signature outfits: no random selection or dependence on story title. */
internal object CharacterCostumeRegistry {
    val outfits = listOf(
        "PIAROS|royal purple black gold filigree coat shade=royal purple #63338F sleeves=long-sleeve|black fitted trousers shade=black #202024|black gold-trim boots shade=black #202024|amethyst brooch",
        "VALTOR|violet silver imperial jacket shade=violet #7543A5 sleeves=long-sleeve|charcoal trousers shade=charcoal #404145|silver buckle boots shade=silver #B8BDC6|violet signet",
        "DRAEVEN|black crimson leather coat shade=black #202024 sleeves=long-sleeve|black cargo trousers shade=black #202024|black combat boots shade=black #202024|red clasp",
        "CASSIAN|navy gold double-breasted coat shade=navy #243651 sleeves=long-sleeve|navy trousers shade=navy #243651|brown boots shade=brown #704A34|gold pin",
        "ALDRIC|ivory gold embroidered mantle shade=ivory #F2EBD9 sleeves=long-sleeve|sand trousers shade=sand #C4AD8B|brown boots shade=brown #704A34|gold pendant",
        "VAREK|silver black paneled jacket shade=silver #B8BDC6 sleeves=long-sleeve|graphite trousers shade=graphite #43464D|steel-gray boots shade=steel-gray #627383|metal cuff",
        "ZEVRAN|electric blue fitted jacket shade=electric blue #2478FF sleeves=long-sleeve|navy joggers shade=navy #243651|blue boots shade=blue #315DAD|silver wristband",
        "REIVAN|indigo violet travel coat shade=indigo #444687 sleeves=long-sleeve|charcoal trousers shade=charcoal #404145|indigo boots shade=indigo #444687|violet clasp",
        "ELDROS|brown emerald woven coat shade=brown #704A34 sleeves=long-sleeve|earth trousers shade=earth #715642|brown boots shade=brown #704A34|leaf brooch",
        "KAEL|azure silver tailored jacket shade=azure #267CC6 sleeves=long-sleeve|navy trousers shade=navy #243651|silver-gray boots shade=silver-gray #A3AAB1|mirror pin",
        "LUCIEN|copper black waistcoat shade=copper #B87333 sleeves=sleeveless|black trousers shade=black #202024|copper buckle boots shade=copper #B87333|pocket watch",
        "AZREK|orange crimson fighter jacket shade=orange #DA7029 sleeves=long-sleeve|charcoal trousers shade=charcoal #404145|red boots shade=red #A83537|bronze cuff",
        "BRAMOR|ochre brown structured tunic shade=ochre #B28A38 sleeves=long-sleeve|brown trousers shade=brown #704A34|tan boots shade=tan #B49168|stone pendant",
        "ZARETH|silver navy detective coat shade=silver #B8BDC6 sleeves=long-sleeve|navy trousers shade=navy #243651|black shoes shade=black #202024|silver pin",
        "TORVAN|gray copper utility jacket shade=gray #767C83 sleeves=long-sleeve|gray trousers shade=gray #767C83|brown boots shade=brown #704A34|copper wristwatch",
        "ORVION|gold amber embroidered jacket shade=gold #C4A048 sleeves=long-sleeve|cream trousers shade=cream #EFE3C7|gold-trim boots shade=gold-trim #C4A048|sun brooch",
        "VEXOR|purple black asymmetric coat shade=purple #78489A sleeves=long-sleeve|black trousers shade=black #202024|purple boots shade=purple #78489A|geometric clasp",
        "MORVANE|obsidian gold high collar coat shade=obsidian #28272D sleeves=long-sleeve|black trousers shade=black #202024|black boots shade=black #202024|gold signet",
        "SERAPHINE|pearl blue tailored blouse shade=pearl #ECE9E2 sleeves=long-sleeve|navy skirt shade=navy #243651|blue ankle boots shade=blue #315DAD|pearl earrings",
        "NYXARA|violet black gothic jacket shade=violet #7543A5 sleeves=long-sleeve|black skirt shade=black #202024|black boots shade=black #202024|violet pendant",
        "AURELIA|ivory gold embroidered tunic shade=ivory #F2EBD9 sleeves=long-sleeve|cream trousers shade=cream #EFE3C7|gold flats shade=gold #C4A048|gold brooch",
        "ELARA|rose silver fitted jacket shade=rose #C77588 sleeves=long-sleeve|rose skirt shade=rose #C77588|silver boots shade=silver #B8BDC6|star pendant",
        "VELORA|scarlet gold structured coat shade=scarlet #C73E3D sleeves=long-sleeve|black trousers shade=black #202024|scarlet boots shade=scarlet #C73E3D|gold clasp",
        "LYSANDRA|ruby silver athletic jacket shade=ruby #9B293D sleeves=long-sleeve|gray trousers shade=gray #767C83|ruby boots shade=ruby #9B293D|silver cuff",
        "ISOLDE|ice blue silver cape jacket shade=ice blue #B9E4F3 sleeves=long-sleeve|navy trousers shade=navy #243651|blue boots shade=blue #315DAD|moon brooch"
    ).associate { row ->
        val parts = row.split('|')
        parts[0] to "Top: ${parts[1]}; Bottom: ${parts[2]}; Shoes: ${parts[3]}; Accessories: ${parts[4]}"
    }
    fun outfit(alias: String): String? = outfits[alias.uppercase(java.util.Locale.ROOT)]
}
