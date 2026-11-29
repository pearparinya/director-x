package com.pearparinya.automovie

import com.pearparinya.automovie.stand.StandCatalog
import com.pearparinya.automovie.stand.StandCombatCatalog
import com.pearparinya.automovie.stand.StandChannel

/** Local authority over powers. Ownership remains project-scoped, never inferred from a name. */
internal object UnifiedPowerRegistry {
    data class Human(val id: String, val alias: String, val power: String,
        val control: String, val weapon: String?, val condition: String)
    data class Stand(val id: String, val name: String, val power: String, val weakness: String,
        val weapon: String?, val condition: String)
    private val controls = listOf(
        "impact", "pressure", "shadow", "gravity", "future possibilities", "metal",
        "lightning", "dimensions", "plants", "reflections", "motion", "heat", "earth",
        "anomaly detection", "machines", "light", "object positions", "power attenuation",
        "sound", "shadow illusions", "healing", "energy threads", "energy restraints", "wind", "barriers")
    // Fictional summoned implements; never alter the original MASTER or armor.
    private val humanWeapons = mapOf(
        "PIEROS" to "Crimson impact bracers",
        "CHAR_103" to "Violet pressure scepter",
        "CHAR_130" to "Shadow blade",
        "CHAR_131" to "Gravity orb",
        "CHAR_132" to "Oracle staff",
        "CHAR_133" to "Iron gauntlets",
        "CHAR_134" to "Lightning spear",
        "CHAR_135" to "Dimensional compass",
        "CHAR_136" to "Root staff",
        "CHAR_137" to "Mirror shield",
        "CHAR_138" to "Clockwork baton",
        "CHAR_139" to "Inferno blade",
        "CHAR_140" to "Stone hammer",
        "CHAR_141" to "Silver detector lens",
        "CHAR_142" to "Mechanical control gauntlet",
        "CHAR_143" to "Solar prism",
        "CHAR_144" to "Spatial rings",
        "CHAR_145" to "Obsidian scepter",
        "CHAR_146" to "Resonance harp",
        "CHAR_147" to "Shadow veil fan",
        "CHAR_148" to "Healing staff",
        "CHAR_149" to "Energy thread spindle",
        "CHAR_150" to "Scarlet binding chains",
        "CHAR_151" to "Wind fan",
        "CHAR_152" to "Lunar shield"
    )
    private val standWeapons = mapOf(
        "ST-001" to "Violet pressure rod",
        "ST-002" to "Chronos dial",
        "ST-003" to "Gravity sphere",
        "ST-004" to "Polar twin rings",
        "ST-005" to "Mind focus crystal",
        "ST-006" to "Iron impact fists",
        "ST-007" to "Crystal mirror",
        "ST-008" to "Silent wing blades",
        "ST-009" to "Cosmic orb",
        "ST-010" to "Crimson scythe",
        "ST-011" to "Inferno gauntlets",
        "ST-012" to "Judgment seal tablet",
        "ST-013" to "Void oracle sigil",
        "ST-014" to "Crimson warlord blade",
        "ST-015" to "Destiny clock dial",
        "ST-016" to "Solar phoenix crest"
    )
    fun permitsWeapon(profileId: String, weapon: String): Boolean =
        (humanWeapons[profileId] ?: standWeapons[profileId]) == weapon
    val humans: List<Human> by lazy {
        val entries = listOf(StandCatalog.PIEROS to GenreCharacterNames.presenter) +
            GenreCharacterNames.entries.toList()
        entries.mapIndexed { index, (id, entry) ->
            Human(id, entry.alias, entry.ability, controls[index], requireNotNull(humanWeapons[id]),
                "Use only registered power when plot requires it; Registered implement is optional; no unregistered weapon or additional ability.")
        }
    }
    val stands: List<Stand> by lazy {
        StandCatalog.all.map { definition ->
            val combat = StandCombatCatalog.profile(definition.id)
            Stand(definition.id, definition.name, combat.ability, combat.weakness, requireNotNull(standWeapons[definition.id]),
                "Requires authorized project owner, summoned presence and sufficient combat energy. Implement appears only when activated; preserve MASTER armor.")
        }
    }
    data class Visual(val shape: String, val color: String, val material: String, val effect: String, val activation: String)
    private val colors = listOf("crimson","violet","obsidian","indigo","amber","steel silver","electric blue","cyan","emerald","azure","bronze","orange","ochre","silver","gunmetal","gold","teal","black","rose","midnight purple","ivory gold","pearl","scarlet","sky blue","lunar silver")
    private val standColors = listOf("violet","bronze","indigo","cyan","emerald","steel silver","crystal blue","white","cosmic purple","crimson","orange","gold","black violet","scarlet","amber","solar gold")
    private val humanDesigns = listOf("forged ruby alloy|cross forearms","amethyst alloy|raise scepter vertically","obsidian glass|draw blade from shadow","dense indigo crystal|cup palms around orb","amber wood|touch staff to ground","brushed iron|clench both fists","conductive blue crystal|raise spear skyward","cyan brass|rotate compass dial","living hardwood|plant staff upright","polished mirror silver|angle shield forward","bronze clockwork|turn baton clockwise","ember ceramic|sweep blade outward","granite|lift hammer with both hands","silver optical glass|raise lens to eye","gunmetal gears|open mechanical palm","gold optical crystal|tilt prism toward light","teal alloy|rotate rings apart","black volcanic glass|lower scepter","rose crystal strings|pluck harp strings","dark silk|unfold fan","ivory ceramic|hold staff over injured area","pearl fiber|draw thread between fingers","scarlet alloy|extend chain links","blue silk|open fan upward","lunar silver|raise shield before chest")
    private val standDesigns = listOf("violet crystal|extend rod forward","bronze gears|rotate dial","indigo dense crystal|hold sphere between palms","polar alloy|separate twin rings","emerald crystal|focus crystal at brow","forged iron|clench fists","faceted glass|tilt mirror","white spectral alloy|spread wing blades","cosmic crystal|raise orb overhead","crimson alloy|raise scythe","heatproof ceramic|bring gauntlets together","gold stone|present seal tablet","void energy|trace sigil in air","scarlet steel|raise blade upright","amber gears|turn clock dial","solar crystal|spread crest rays")
    fun visual(id: String): Visual? {
        val human = humans.firstOrNull { it.id == id }
        val stand = stands.firstOrNull { it.id == id }
        val weapon = human?.weapon ?: stand?.weapon ?: return null
        val color = if (human != null) colors[humans.indexOf(human)] else standColors[stands.indexOf(stand)]
        val design = (if (human != null) humanDesigns[humans.indexOf(human)] else standDesigns[stands.indexOf(stand)]).split("|", limit = 2)
        return Visual(weapon, color, design[0],
            "localized $color energy expressing " + (human?.control ?: stand?.power),
            design[1] + "; manifest only at scripted activation")
    }
    fun visualDirection(id: String): String = visual(id)?.let {
        "${it.shape}; color ${it.color}; material ${it.material}; effect ${it.effect}; activation ${it.activation}. Keep identical design across scenes; never alter MASTER."
    }.orEmpty()
    fun human(id: String): Human? = humans.firstOrNull { it.id == id }
    fun permitsStand(channel: StandChannel, ownerId: String, standId: String,
                     assignments: Map<String, String>): Boolean =
        human(ownerId) != null && assignments[standId] == ownerId &&
            StandCatalog.permitsOwner(channel, standId, ownerId)
    fun humanDirection(id: String): String = human(id)?.let {
        "Registered personal power: ${it.power}; controls: ${it.control}; weapon: ${it.weapon ?: "not registered"}; ${visualDirection(id)}; ${it.condition}"
    }.orEmpty()
    fun standDirection(id: String): String = stands.firstOrNull { it.id == id }?.let {
        "Registered STAND power: ${it.power}; weakness: ${it.weakness}; weapon: ${it.weapon ?: "not registered"}; ${visualDirection(id)}; ${it.condition}"
    }.orEmpty()
}
