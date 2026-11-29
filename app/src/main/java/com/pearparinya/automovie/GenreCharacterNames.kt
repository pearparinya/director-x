package com.pearparinya.automovie

import org.json.JSONArray

/** Stable aliases for bundled human actors; never changes MASTER or canonical identity. */
internal object GenreCharacterNames {
    data class Entry(val alias: String, val reading: String, val stand: String)
    val presenter = Entry("Piaros", "เปียรอส", "CRIMSON DESTINY")
    val entries = mapOf(
        "CHAR_103" to Entry("VALTOR", "วัลทอร์", "VIOLET EMPEROR"),
        "CHAR_130" to Entry("DRAEVEN", "เดรเวน", "BLACK ECLIPSE"),
        "CHAR_131" to Entry("CASSIAN", "แคสเซียน", "GRAVITY CROWN"),
        "CHAR_132" to Entry("ALDRIC", "อัลดริก", "ANCIENT ORACLE"),
        "CHAR_133" to Entry("VAREK", "วาเร็ก", "IRON GENESIS"),
        "CHAR_134" to Entry("ZEVRAN", "เซฟราน", "THUNDER REQUIEM"),
        "CHAR_135" to Entry("REIVAN", "เรย์แวน", "PHANTOM ROAD"),
        "CHAR_136" to Entry("ELDROS", "เอลดรอส", "ETERNAL ROOT"),
        "CHAR_137" to Entry("KAEL", "คาเอล", "AZURE MIRROR"),
        "CHAR_138" to Entry("LUCIEN", "ลูเซียน", "CLOCKWORK SOUL"),
        "CHAR_139" to Entry("AZREK", "อาซเร็ก", "INFERNO PULSE"),
        "CHAR_140" to Entry("BRAMOR", "บรามอร์", "STONE HYMN"),
        "CHAR_141" to Entry("ZARETH", "ซาเร็ธ", "SILVER VERDICT"),
        "CHAR_142" to Entry("TORVAN", "ทอร์แวน", "MECHANICAL HEART"),
        "CHAR_143" to Entry("ORVION", "ออร์วิออน", "SOLAR ECHO"),
        "CHAR_144" to Entry("VEXOR", "เว็กซอร์", "FINAL PARADOX"),
        "CHAR_145" to Entry("MORVANE", "มอร์เวน", "OBSIDIAN THRONE"),
        "CHAR_146" to Entry("SERAPHINE", "เซราฟีน", "SILENT SERENADE"),
        "CHAR_147" to Entry("NYXARA", "นิกซารา", "MIDNIGHT MIRAGE"),
        "CHAR_148" to Entry("AURELIA", "ออเรเลีย", "GOLDEN HORIZON"),
        "CHAR_149" to Entry("ELARA", "เอลารา", "CELESTIAL BLOOM"),
        "CHAR_150" to Entry("VELORA", "เวโลรา", "SCARLET DOMINION"),
        "CHAR_151" to Entry("LYSANDRA", "ไลแซนดรา", "RUBY TEMPEST"),
        "CHAR_152" to Entry("ISOLDE", "ไอโซลด์", "LUNAR SANCTUARY")
    )
    fun enabled(category: String, categoryId: String): Boolean =
        listOf(category, categoryId).any { value ->
            value in setOf("film_fantasy", "cinema_fantasy", ChannelCatalog.piaStand.id, ChannelCatalog.universeStand.id,
                ChannelCatalog.piaStand.name, ChannelCatalog.piaStand.label, ChannelCatalog.universeStand.name, ChannelCatalog.universeStand.label,
                "แฟนตาซีและพลังพิเศษ", "แฟนตาซีและพลังเหนือธรรมชาติ")
        }
    fun apply(category: String, categoryId: String, cast: JSONArray, presenterId: String) {
        if (!enabled(category, categoryId)) return
        for (i in 0 until cast.length()) {
            val actor = cast.getJSONObject(i)
            val id = actor.optString("library_id")
            val entry = if (id.isNotBlank() && id == presenterId) presenter else entries[id] ?: continue
            actor.put("english_name", entry.alias)
                .put("genre_name", entry.alias.uppercase(java.util.Locale.ROOT))
                .put("genre_reading", entry.reading)
                .put("preferred_stand_name", entry.stand)
        }
    }
}
