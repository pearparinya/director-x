package com.pearparinya.automovie.stand

/** Canonical ownership and stable costume IDs. PIEROS is the existing logical presenter key, not a replacement MASTER file ID. */
object StandOwnershipRegistry {
    data class Entry(val humanId: String, val alias: String, val standId: String?, val costumeId: String)
    val all = listOf(
        Entry("PIEROS", "PIAROS", "ST-013", "CST-001"),
        Entry("CHAR_103", "VALTOR", "ST-001", "CST-002"),
        Entry("CHAR_138", "LUCIEN", "ST-002", "CST-003"),
        Entry("CHAR_131", "CASSIAN", "ST-003", "CST-004"),
        Entry("CHAR_134", "ZEVRAN", "ST-004", "CST-005"),
        Entry("CHAR_147", "NYXARA", "ST-005", "CST-006"),
        Entry("CHAR_133", "VAREK", "ST-006", "CST-007"),
        Entry("CHAR_137", "KAEL", "ST-007", "CST-008"),
        Entry("CHAR_146", "SERAPHINE", "ST-008", "CST-009"),
        Entry("CHAR_135", "REIVAN", "ST-009", "CST-010"),
        Entry("CHAR_130", "DRAEVEN", "ST-010", "CST-011"),
        Entry("CHAR_139", "AZREK", "ST-011", "CST-012"),
        Entry("CHAR_132", "ALDRIC", "ST-012", "CST-013"),
        Entry("CHAR_145", "MORVANE", "ST-014", "CST-014"),
        Entry("CHAR_144", "VEXOR", "ST-015", "CST-015"),
        Entry("CHAR_143", "ORVION", "ST-016", "CST-016"),
        Entry("CHAR_136", "ELDROS", null, "CST-017"),
        Entry("CHAR_140", "BRAMOR", null, "CST-018"),
        Entry("CHAR_141", "ZARETH", null, "CST-019"),
        Entry("CHAR_142", "TORVAN", null, "CST-020"),
        Entry("CHAR_148", "AURELIA", null, "CST-021"),
        Entry("CHAR_149", "ELARA", null, "CST-022"),
        Entry("CHAR_150", "VELORA", null, "CST-023"),
        Entry("CHAR_151", "LYSANDRA", null, "CST-024"),
        Entry("CHAR_152", "ISOLDE", null, "CST-025")
    )
    fun find(humanId: String): Entry? = all.firstOrNull { it.humanId == humanId }
    fun owner(standId: String): Entry? = all.firstOrNull { it.standId == standId }
}
