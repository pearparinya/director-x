package com.pearparinya.automovie

import org.json.JSONArray

/** Stable aliases for bundled human actors; never changes MASTER or canonical identity. */
internal object GenreCharacterNames {
    data class Entry(val alias: String, val reading: String, val stand: String, val personality: String, val ability: String)
    val presenter = Entry("Piaros", "เปียรอส", "CRIMSON DESTINY", "สุขุม กล้าหาญ มีไหวพริบ", "ดูดซับและสะท้อนแรงกระแทก")
    val entries = mapOf(
        "CHAR_103" to Entry("VALTOR", "วัลทอร์", "VIOLET EMPEROR", "เยือกเย็น ทรงอำนาจ", "ควบคุมแรงกดดัน"),
        "CHAR_130" to Entry("DRAEVEN", "เดรเวน", "BLACK ECLIPSE", "ดุดัน เด็ดขาด", "เคลื่อนผ่านเงา"),
        "CHAR_131" to Entry("CASSIAN", "แคสเซียน", "GRAVITY CROWN", "สุขุม เป็นผู้นำ", "ควบคุมแรงโน้มถ่วง"),
        "CHAR_132" to Entry("ALDRIC", "อัลดริก", "ANCIENT ORACLE", "ทรงภูมิ ลึกลับ", "มองความเป็นไปได้ในอนาคต"),
        "CHAR_133" to Entry("VAREK", "วาเร็ก", "IRON GENESIS", "แข็งแกร่ง ซื่อตรง", "สร้างเกราะโลหะ"),
        "CHAR_134" to Entry("ZEVRAN", "เซฟราน", "THUNDER REQUIEM", "กล้าหาญ รวดเร็ว", "ควบคุมสายฟ้า"),
        "CHAR_135" to Entry("REIVAN", "เรย์แวน", "PHANTOM ROAD", "รักอิสระ ผจญภัย", "เปิดเส้นทางมิติ"),
        "CHAR_136" to Entry("ELDROS", "เอลดรอส", "ETERNAL ROOT", "เมตตา รอบรู้", "ควบคุมพืช"),
        "CHAR_137" to Entry("KAEL", "คาเอล", "AZURE MIRROR", "ฉลาด ปรับตัวเก่ง", "สร้างภาพสะท้อนลวงตา"),
        "CHAR_138" to Entry("LUCIEN", "ลูเซียน", "CLOCKWORK SOUL", "สุภาพ นักวางแผน", "ชะลอการเคลื่อนไหว"),
        "CHAR_139" to Entry("AZREK", "อาซเร็ก", "INFERNO PULSE", "ใจร้อน มุ่งมั่น", "ควบคุมความร้อน"),
        "CHAR_140" to Entry("BRAMOR", "บรามอร์", "STONE HYMN", "อดทน หนักแน่น", "ควบคุมหินและดิน"),
        "CHAR_141" to Entry("ZARETH", "ซาเร็ธ", "SILVER VERDICT", "มีเหตุผล ช่างสังเกต", "ตรวจจับความผิดปกติ"),
        "CHAR_142" to Entry("TORVAN", "ทอร์แวน", "MECHANICAL HEART", "นักประดิษฐ์ รอบรู้", "ควบคุมเครื่องจักร"),
        "CHAR_143" to Entry("ORVION", "ออร์วิออน", "SOLAR ECHO", "ร่าเริง ช่างคิด", "ควบคุมแสง"),
        "CHAR_144" to Entry("VEXOR", "เว็กซอร์", "FINAL PARADOX", "เจ้าเล่ห์ คาดเดายาก", "สลับตำแหน่งวัตถุ"),
        "CHAR_145" to Entry("MORVANE", "มอร์เวน", "OBSIDIAN THRONE", "เคร่งขรึม มีอำนาจ", "ลดทอนพลัง"),
        "CHAR_146" to Entry("SERAPHINE", "เซราฟีน", "SILENT SERENADE", "สง่างาม ฉลาด", "ควบคุมคลื่นเสียง"),
        "CHAR_147" to Entry("NYXARA", "นิกซารา", "MIDNIGHT MIRAGE", "ลึกลับ มีเสน่ห์", "สร้างภาพลวงตาจากเงา"),
        "CHAR_148" to Entry("AURELIA", "ออเรเลีย", "GOLDEN HORIZON", "เมตตา มีปัญญา", "ฟื้นฟูบาดแผล"),
        "CHAR_149" to Entry("ELARA", "เอลารา", "CELESTIAL BLOOM", "อ่อนโยน เข้มแข็ง", "สร้างเส้นใยพลังงาน"),
        "CHAR_150" to Entry("VELORA", "เวโลรา", "SCARLET DOMINION", "เด็ดขาด เป็นผู้นำ", "พันธนาการพลังงาน"),
        "CHAR_151" to Entry("LYSANDRA", "ไลแซนดรา", "RUBY TEMPEST", "คล่องแคล่ว มั่นใจ", "ควบคุมลม"),
        "CHAR_152" to Entry("ISOLDE", "ไอโซลด์", "LUNAR SANCTUARY", "สุขุม รอบคอบ", "สร้างม่านป้องกัน")
    )
    private val legacyRoman = mapOf(
        "CHAR_103" to listOf("Gawin","Kawin"), "CHAR_130" to listOf("Komsan","Khomsan"),
        "CHAR_131" to listOf("Phuwadon","Puwadon"), "CHAR_132" to listOf("Thamrong","Tamrong"),
        "CHAR_133" to listOf("Pakorn","Pakon"), "CHAR_134" to listOf("Wayu","Vayu"),
        "CHAR_135" to listOf("Phakin","Pakin"), "CHAR_136" to listOf("Sombat"),
        "CHAR_137" to listOf("Natee","Nati"), "CHAR_138" to listOf("Theerapat","Thiraphat"),
        "CHAR_139" to listOf("Akkanee","Akkhani"), "CHAR_140" to listOf("Boonmee","Bunmi"),
        "CHAR_141" to listOf("Krit"), "CHAR_142" to listOf("Chan","Charn"),
        "CHAR_143" to listOf("Phanu","Panu"), "CHAR_144" to listOf("Supachai","Suphachai"),
        "CHAR_145" to listOf("Phithak","Pitak"), "CHAR_146" to listOf("Pinmanee","Pinmani"),
        "CHAR_147" to listOf("Lalita"), "CHAR_148" to listOf("Pensri","Phensri"),
        "CHAR_149" to listOf("Pimchanok","Phimchanok"), "CHAR_150" to listOf("Pattarawadee","Phattharawadi"),
        "CHAR_151" to listOf("Natcha","Nattha"), "CHAR_152" to listOf("Suparat","Supharat")
    )
    fun legacyAliases(id: String, activeAlias: String): List<String> =
        if (entries[id]?.alias.equals(activeAlias, true) && activeAlias.isNotBlank()) legacyRoman[id].orEmpty() else emptyList()
    fun enabled(category: String, categoryId: String): Boolean =
        listOf(category, categoryId).any { value ->
            value in setOf("film_fantasy", "cinema_fantasy", ChannelCatalog.piaStand.id, ChannelCatalog.universeStand.id,
                ChannelCatalog.piaStand.name, ChannelCatalog.piaStand.label, ChannelCatalog.universeStand.name, ChannelCatalog.universeStand.label,
                "แฟนตาซีและพลังพิเศษ", "แฟนตาซีและพลังเหนือธรรมชาติ")
        }
    fun standEnabled(category: String, categoryId: String): Boolean =
        listOf(category, categoryId).any { it in setOf(
            ChannelCatalog.piaStand.id, ChannelCatalog.piaStand.name, ChannelCatalog.piaStand.label,
            ChannelCatalog.universeStand.id, ChannelCatalog.universeStand.name, ChannelCatalog.universeStand.label,
            "PIA_STAND", "UNIVERSE_STAND") }

    fun apply(category: String, categoryId: String, cast: JSONArray, presenterId: String, channel: String) {
        if (!enabled(category, categoryId) && !standEnabled(category, categoryId)) return
        for (i in 0 until cast.length()) {
            val actor = cast.getJSONObject(i)
            val id = actor.optString("library_id")
            val piaPresenter = channel == "นายเปีย บ้านคลองขุด" && id.isNotBlank() && id == presenterId
            val entry = if (piaPresenter) presenter else entries[id] ?: continue
            actor.put("english_name", entry.alias)
                .put("genre_name", entry.alias.uppercase(java.util.Locale.ROOT))
                .put("genre_reading", entry.reading)
                .put("preferred_stand_name", entry.stand)
                .put("genre_personality", entry.personality)
                .put("genre_ability", entry.ability)
                .put("power_contract", UnifiedPowerRegistry.humanDirection(
                    if (piaPresenter) com.pearparinya.automovie.stand.StandCatalog.PIEROS else id))
                .put("signature_outfit", requireNotNull(CharacterCostumeRegistry.outfit(entry.alias)))
            if (standEnabled(category, categoryId)) {
                val ownerId = if (piaPresenter) com.pearparinya.automovie.stand.StandCatalog.PIEROS else id
                val binding = requireNotNull(com.pearparinya.automovie.stand.StandOwnershipRegistry.find(ownerId))
                actor.put("signature_outfit", requireNotNull(StandBattleCostumeRegistry.outfit(entry.alias)))
                    .put("stand_owner_id", binding.humanId)
                    .put("costume_id", binding.costumeId)
                    .put("stand_id", binding.standId.orEmpty())
                    .put("stand_power_contract", binding.standId?.let { UnifiedPowerRegistry.standDirection(it) }.orEmpty())
                    .put("preferred_stand_name", binding.standId?.let {
                        com.pearparinya.automovie.stand.StandCatalog.find(it)?.name
                    }.orEmpty())
            }
        }
    }
}
