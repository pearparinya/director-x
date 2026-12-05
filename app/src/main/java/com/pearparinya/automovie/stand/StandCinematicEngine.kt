package com.pearparinya.automovie.stand

import com.pearparinya.automovie.UnifiedPowerRegistry

enum class StandAspect(val ratio: String) { VERTICAL("9:16"), LANDSCAPE("16:9") }
data class StandCinematicRequest(val imagePrompt: String, val videoPrompt: String,
    val references: List<StandOriginalReference>, val continuity: StandContinuityFrame,
    val costumeReferences: List<CostumeMasterStore.Reference> = emptyList())

object StandCinematicEngine {
    /** Select only actual summoned STANDs belonging to the chosen cover owners. */
    fun coverReferences(ownership: StandOwnership, scenes: List<StandStoryScene>,
                        owners: Set<String>, masters: List<StandMasterRecord>,
                        store: StandMasterStore): List<StandOriginalReference> {
        require(StandStoryRules.validate(ownership, scenes))
        val presences = scenes.flatMap { it.presences }
            .filter { it.ownerId in owners && it.visibleTo(true) }
            .distinctBy { it.standId }
        val cover = StandStoryScene(1, presences)
        return StandContinuityEngine.originalReferences(ownership, cover, masters, store, true)
            .also { StandVisualConsistencyValidator.validate(ownership, cover, masters, true, it) }
    }

    fun compose(ownership: StandOwnership, scene: StandStoryScene,
                masters: List<StandMasterRecord>, store: StandMasterStore,
                observerId: String, setting: String, movement: List<StandMovementState>,
                dialogue: List<StandDialogue> = emptyList(),
                aspect: StandAspect = StandAspect.VERTICAL,
                previous: StandContinuityFrame? = null): StandCinematicRequest {
        require(setting.isNotBlank())
        val frame = StandContinuityEngine.capture(ownership, scene, masters, previous)
        val visible = ownership.standsOf(observerId).isNotEmpty()
        val refs = StandContinuityEngine.originalReferences(ownership, scene, masters, store, visible)
        StandVisualConsistencyValidator.validate(ownership, scene, masters, visible, refs)
        val byId = scene.presences.associateBy { it.standId }
        require(movement.map { it.presence.standId }.distinct().size == movement.size)
        require(movement.all { byId[it.presence.standId] == it.presence })
        val ids = refs.map { it.binding.standId }.toSet()
        val visibleMovement = movement.filter { it.presence.standId in ids }
        val audible = dialogue.filter { line ->
            val speaker = byId[line.speakerId]
            val recipient = byId[line.recipientId]
            when {
                speaker != null -> line.speakerId in ids && line.recipientId == observerId &&
                    speaker.audibleTo(visible, observerId, line.speech)
                recipient != null -> recipient.standId in ids && recipient.ownerId == line.speakerId &&
                    (observerId == line.speakerId || line.speech == StandSpeech.SPOKEN)
                else -> false
            }
        }
        val common = buildString {
            appendLine(StandSignatureFashion.direction(ownership, scene.presences.map { it.ownerId }.toSet()))
            appendLine("Photorealistic cinematic supernatural adventure. Aspect ratio " + aspect.ratio)
            appendLine("LOCATION PRIORITY: Render the actual country, city, architecture and environment specified by the story setting below. FACE MASTER supplies identity only; COSTUME MASTER supplies clothing only; STAND MASTER supplies companion appearance only. Never copy reference backgrounds or default to an office, meeting room or studio unless the story explicitly requires it. Preserve the established location until a scripted transition.")
            appendLine("Setting: " + setting)
            appendLine(StandContinuityEngine.VISUAL_LOCK)
            appendLine("Only render the explicitly bound stands. No text, captions or watermark.")
            appendLine("For each visible bound owner, preserve the registered signature garment design. Coordinate only unspecified material accents with that owner's actual attached STAND MASTER palette and motifs; never copy human MASTER clothing or override registered colors. If no signature outfit exists, design original cinematic clothing from the actual bound MASTER. Preserve the STAND armor and silhouette exactly. Keep approved human outfits across continuous scenes; use plot-motivated locations.")
            refs.forEach {
                appendLine("MASTER " + it.binding.standId + " (" + StandCatalog.find(it.binding.standId)?.name + ") owner " + it.binding.ownerId +
                    " SHA-256 " + it.binding.masterSha256)
            }
            refs.forEach { ref ->
                appendLine(ref.binding.standId + ": " + UnifiedPowerRegistry.standDirection(ref.binding.standId))
                appendLine(ref.binding.ownerId + ": " + UnifiedPowerRegistry.humanDirection(ref.binding.ownerId))
            }
            appendLine("Only manifest registered implements at the scripted activation; keep start and end weapon states consistent. Never exchange implements or modify MASTER armor.")
            visibleMovement.forEach {
                appendLine(it.presence.standId + " position " + it.position + " movement " + it.movement)
            }
        }
        val image = common + "Attach the original MASTER files in the listed order; match each stand to its own reference. Generate ONE image. START STATE: first frame only; no completed action or collage."
        val video = buildString {
            append(common)
            appendLine("Use the reviewed scene image as the exact start frame in Google Flow. 8-second continuous shot. Locked camera; no zoom or pan. Preserve identities, armor, clothing and scene continuity. No added text or logos.")
            audible.forEach {
                appendLine("Dialogue " + it.speakerId + " voice " + (if (it.speakerId in ids) StandPersonas.get(it.speakerId).voiceId else "owner-voice-" + it.speakerId) +
                    " mode " + it.speech + ": " + it.text)
                appendLine(if (it.speech == StandSpeech.TELEPATHIC || !it.lipMovement)
                    "No lip movement." else "Natural lip movement only if present in original MASTER.")
            }
        }
        return StandCinematicRequest(image, video, refs, frame)
    }
}
