package com.pearparinya.automovie.stand

/** Plot-specific locations; continuous action remains in one physical location. */
object StandWorldBuilder {
    data class Geography(val country: String, val city: String, val environment: String)
    // Owner-approved CHARACTER GEOGRAPHY REGISTRY V1.0; fictional home locations.
    val geography: Map<String, Geography> = listOf(
        "PIEROS|Thailand|Satun|Andaman coast, limestone mountains, ancient caves",
        "CHAR_103|Austria|Vienna|imperial architecture, stone courtyards",
        "CHAR_138|Switzerland|Geneva|clock towers, clockwork, Alpine landscapes",
        "CHAR_131|United Kingdom|London|towers, historic bridges, riverside city",
        "CHAR_134|Iceland|Reykjavik|glaciers, snowy mountains, aurora",
        "CHAR_147|Egypt|Cairo|Egyptian temples, desert, ancient tombs",
        "CHAR_133|Germany|Berlin|industrial districts, steelworks, fortifications",
        "CHAR_137|Czechia|Prague|Gothic castles, crystal halls, stone bridges",
        "CHAR_146|France|Paris|palaces, sculpture gardens, towers",
        "CHAR_135|Japan|Tokyo|futuristic metropolis, technology districts",
        "CHAR_130|Romania|Brasov|Transylvanian castles, misty forests, valleys",
        "CHAR_139|Italy|Catania|Mount Etna, volcanic rock, lava landscapes",
        "CHAR_132|Greece|Athens|ancient temples, marble columns, oracle sanctuaries",
        "CHAR_145|Hungary|Budapest|dark stone fortifications, underground passages",
        "CHAR_144|Russia|Saint Petersburg|winter palaces, fate mechanisms",
        "CHAR_143|United Arab Emirates|Dubai|desert metropolis, golden sun temples",
        "CHAR_136|Canada|Vancouver|old-growth forests, mountains, lakes",
        "CHAR_140|Peru|Cusco|Andes, ancient stone cities",
        "CHAR_141|United States|New York|skyscrapers, tactical operations centers",
        "CHAR_142|South Korea|Seoul|robotics research, futuristic technology districts",
        "CHAR_148|Vatican City|Vatican City|sacred architecture, marble halls, healing sanctuaries",
        "CHAR_149|Spain|Barcelona|artistic architecture, coastal city, star courtyards",
        "CHAR_150|Turkey|Istanbul|fortifications, historic markets, Bosphorus",
        "CHAR_151|Australia|Sydney|coastal cliffs, high bridges, windswept arenas",
        "CHAR_152|Norway|Tromso|Arctic city, snowy mountains, fjords, aurora"
    ).associate { row ->
        val fields = row.split('|')
        fields[0] to Geography(fields[1], fields[2], fields[3])
    }

    data class CurrentLocation(val country: String, val city: String, val environment: String) {
        init { require(country.isNotBlank() && city.isNotBlank() && environment.isNotBlank()) }
    }
    fun homeLocation(ownerId: String): CurrentLocation {
        val home = requireNotNull(geography[ownerId]) { "Missing geography for $ownerId" }
        return CurrentLocation(home.country, home.city, home.environment)
    }
    fun location(type: StandStoryType, projectId: String, ownerId: String): String =
        location(type, projectId, homeLocation(ownerId))

    fun location(type: StandStoryType, projectId: String, current: CurrentLocation): String =
        "${current.city}, ${current.country} — " + location(type, projectId) +
            "; regional visual context: " + current.environment


    private val alternatives = listOf(
        "ท่าเรือเก่าริมทะเล", "ลานสะพานเหล็กเหนือแม่น้ำ", "หอจดหมายเหตุใต้เมือง",
        "ลานโรงงานร้าง", "สนามประลองกลางหุบเขา", "หอดูดาวบนเนินเขา",
        "โรงละครเก่ากลางเมือง", "ลานฝึกริมหน้าผา", "ถ้ำผลึกใต้ภูเขา", "ป้อมหินกลางทะเล"
    )
    fun location(type: StandStoryType, projectId: String): String =
        if (Math.floorMod(projectId.hashCode(), 2) == 0) location(type) else alternatives[type.ordinal]

    fun location(type: StandStoryType): String = when(type) {
        StandStoryType.ORIGIN -> "สถานีรถไฟร้างริมเมือง"
        StandStoryType.RIVALRY -> "ลานประลองบนดาดฟ้าเมือง"
        StandStoryType.INVESTIGATION -> "ตรอกตลาดเก่าและโกดังหลักฐาน"
        StandStoryType.RESCUE -> "ลานสถานีขนส่งที่ต้องอพยพ"
        StandStoryType.TOURNAMENT -> "สนามประลองหินกลางแจ้ง"
        StandStoryType.ALLIANCE -> "หอประชุมเก่าริมแม่น้ำ"
        StandStoryType.BETRAYAL -> "ลานคฤหาสน์ร้าง"
        StandStoryType.TRAINING -> "ลานฝึกบนภูเขา"
        StandStoryType.SUPERNATURAL_MYSTERY -> "ซากวิหารโบราณกลางป่า"
        StandStoryType.FINAL_CONFLICT -> "ป้อมปราการเหนือหน้าผา"
    }
}
