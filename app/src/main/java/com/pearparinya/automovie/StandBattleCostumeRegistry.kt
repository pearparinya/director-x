package com.pearparinya.automovie

/** Proposed V3 text designs only; not approved visual MASTER assets. */
internal object StandBattleCostumeRegistry {
    val outfits = listOf(
        "PIAROS|layered pointed shoulder cosmic battle armor purple black gold #63338F|black armored trousers #202024|gold edged combat boots|central amethyst brooch, violet cape, gem belt",
        "VALTOR|angular violet crystal exoskeleton silver #7543A5|segmented charcoal leg armor|silver crystal greaves|violet signet",
        "LUCIEN|copper clockwork harness over black padded armor #B87333| articulated black leg plates|copper geared boots|waist chronometer",
        "CASSIAN|floating navy gravity plate cuirass #243651|weighted navy armored trousers|brown reinforced boots|gold gravity core",
        "ZEVRAN|asymmetric polar ice armor electric blue #2478FF|navy insulated leggings|blue spiked boots|silver polar wristband",
        "NYXARA|serpentine violet black scale armor #7543A5|black flexible scale leggings|black split toe boots|violet serpent pendant",
        "VAREK|heavy steel siege armor #B8BDC6|graphite hydraulic leg armor|steel gray heavy boots|metal cuff",
        "KAEL|faceted azure crystal mesh armor #267CC6|navy crystal reinforced trousers|silver gray crystal boots|mirror pin",
        "SERAPHINE|pearl blue winged scout armor #ECE9E2|navy flexible flight leggings|blue ankle combat boots|pearl earrings",
        "REIVAN|indigo cosmic energy bodysuit #444687|charcoal segmented leggings|indigo magnetic boots|violet dimension clasp",
        "DRAEVEN|black crimson shadow leather brigandine #202024|black cargo combat trousers|black combat boots|red clasp",
        "AZREK|orange crimson volcanic basalt armor #DA7029|charcoal heat resistant leg plates|red lava greaves|bronze cuff",
        "ALDRIC|ivory gold ancient sacred lamellar armor #F2EBD9|sand armored trousers|brown reinforced sandals|gold pendant",
        "MORVANE|obsidian gold spiked war carapace #28272D|black plate leggings|black armored boots|gold signet",
        "VEXOR|purple black asymmetric destiny mechanism armor #78489A|black articulated trousers|purple mechanical boots|geometric clasp",
        "ORVION|gold amber phoenix feather battle armor #C4A048|cream flexible leg armor|gold trimmed combat boots|sun brooch",
        "ELDROS|brown emerald bark scale armor #704A34|earth woven trousers|brown trail boots|leaf brooch",
        "BRAMOR|ochre stone slab defensive armor #B28A38|brown reinforced trousers|tan heavy boots|stone pendant",
        "ZARETH|silver navy tactical layered vest #B8BDC6|navy utility trousers|black tactical boots|silver pin",
        "TORVAN|gray copper engineer powered harness #767C83|gray utility trousers|brown work combat boots|copper wristwatch",
        "AURELIA|ivory gold healer protective mesh #F2EBD9|cream padded trousers|gold light combat boots|gold brooch",
        "ELARA|rose silver fiber woven battle suit #C77588|rose flexible leggings|silver boots|star pendant",
        "VELORA|scarlet gold chain restraint armor #C73E3D|black armored trousers|scarlet boots|gold clasp",
        "LYSANDRA|ruby silver aerodynamic wind armor #9B293D|gray flexible trousers|ruby sprint boots|silver cuff",
        "ISOLDE|ice blue silver crescent shield armor #B9E4F3|navy padded leggings|blue boots|moon brooch"
    ).associate { row ->
        val p = row.split('|')
        val legacy = requireNotNull(CharacterCostumeRegistry.outfit(p[0]))
        val sections = legacy.split("; ")
        fun shade(index: Int): String = requireNotNull(Regex("shade=[^#]+#[0-9A-Fa-f]{6}").find(sections[index])).value
        val sleeves = if (p[0] == "LUCIEN") "sleeveless" else "long-sleeve"
        p[0] to "Top: ${p[1]} ${shade(0)} sleeves=$sleeves; Bottom: ${p[2]} ${shade(1)}; Shoes: ${p[3]} ${shade(2)}; Accessories: ${p[4]}"
    }
    fun outfit(alias: String): String? = outfits[alias.uppercase(java.util.Locale.ROOT)]
}
