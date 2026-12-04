package com.pearparinya.automovie

import com.pearparinya.automovie.stand.*
import java.io.File
import java.io.InputStream
import org.json.JSONArray

internal object StandSceneMedia {
    data class CoverRequest(val prompt: String, val references: List<StandOriginalReference>, val costumeReferences: List<CostumeMasterStore.Reference> = emptyList())
    fun coverRequest(ownership: StandOwnership, beats: List<StandStoryBeat>,
                     owners: Set<String>, records: List<StandMasterRecord>,
                     masters: StandMasterStore, aspect: StandAspect,
                     initialWeaponState: Map<String, WeaponStateMachine.State> = emptyMap(),
                     costumes: CostumeMasterStore? = null): CoverRequest {
        require(!ownership.legacyReadOnly) { "โครงการเดิมเปิดอ่านได้เท่านั้น" }
        require(owners.isNotEmpty())
        val refs = StandCinematicEngine.coverReferences(ownership, beats.sortedBy { it.scene.number }.map { it.scene }, owners, records, masters)
        val costumeRefs = costumes?.requireReferences(owners).orEmpty()
        val prompt = buildString {
            appendLine("Photorealistic cinematic poster, aspect " + aspect.ratio)
            if (costumeRefs.isNotEmpty()) appendLine(costumeDirection(costumeRefs))
            appendLine(StandSignatureFashion.direction(ownership, owners))
            appendLine(StandContinuityEngine.VISUAL_LOCK)
            if (costumeRefs.isEmpty()) appendLine("For each owner, use their own attached STAND MASTER as the sole visual source for matching material accents, jewel motifs and armor-inspired tailoring. Keep the permanent garment silhouette and registered colors; never borrow another STAND palette. Human MASTER is facial identity only. Preserve original STAND colors exactly.")
            appendLine("Show only selected owners and their listed STAND companions. Keep each companion beside its own owner. Do not invent missing references.")
            refs.forEachIndexed { index, ref ->
                appendLine("STAND reference " + (index + 1) + ": " + ref.binding.standId + " | owner " + ref.binding.ownerId + " | SHA-256 " + ref.binding.masterSha256)
            }
            refs.forEach { ref -> appendLine(UnifiedPowerRegistry.standDirection(ref.binding.standId)) }
            owners.sorted().forEach { appendLine(UnifiedPowerRegistry.humanDirection(it)) }
            appendLine("Show registered implements only when supported by the story; preserve original armor.")
            var state = initialWeaponState
            val active = mutableSetOf<String>()
            for (beat in beats.sortedBy { it.scene.number }) {
                val frame = SceneWeaponLedger.standFrame(ownership, beat.scene, state, SceneWeaponLedger.actions(beat))
                state = frame.end
                active.addAll(frame.start.filterValues { it == WeaponStateMachine.State.ACTIVE }.keys)
                active.addAll(frame.end.filterValues { it == WeaponStateMachine.State.ACTIVE }.keys)
                active.addAll(frame.actions.filter { it.event == WeaponStateMachine.Event.ACTIVATE || it.event == WeaponStateMachine.Event.USE }.map { it.profileId })
            }
            val selected = owners + refs.map { it.binding.standId }
            appendLine("Poster weapon permission: " + selected.sorted().joinToString(" | ") { id -> id + if (id in active) ": active in story" else ": do not manifest weapon" })
            appendLine("Story context: " + beats.joinToString(" | ") { it.narrative })
        }
        return CoverRequest(prompt, refs, costumeRefs)
    }

    fun requests(ownership: StandOwnership, beats: List<StandStoryBeat>,
                 records: List<StandMasterRecord>, masters: StandMasterStore,
                 initialWeaponState: Map<String, WeaponStateMachine.State> = emptyMap(),
                 costumes: CostumeMasterStore? = null) = sequence {
        require(!ownership.legacyReadOnly) { "โครงการเดิมเปิดอ่านได้เท่านั้น" }
        var previous: StandContinuityFrame? = null
        var weaponState = initialWeaponState
        for (beat in beats.sortedBy { it.scene.number }) {
            val weaponFrame = SceneWeaponLedger.standFrame(ownership, beat.scene, weaponState, SceneWeaponLedger.actions(beat))
            weaponState = weaponFrame.end
            val costumeRefs = costumes?.requireReferences(beat.scene.presences.map { it.ownerId }.toSet()).orEmpty()
            val costumePrompt = if (costumeRefs.isEmpty()) "" else "\n" + costumeDirection(costumeRefs)
            val request = StandCinematicEngine.compose(ownership, beat.scene, records, masters,
                beat.scene.presences.first().ownerId, beat.narrative, emptyList(), previous = previous)
            val stateDirection = beat.scene.presences.joinToString(" | ") { presence ->
                presence.standId + " weapon START=" + (weaponFrame.start[presence.standId] ?: WeaponStateMachine.State.DORMANT) +
                    "; END=" + (weaponFrame.end[presence.standId] ?: WeaponStateMachine.State.DORMANT)
            }
            yield(beat to request.copy(costumeReferences = costumeRefs, imagePrompt = request.imagePrompt + costumePrompt + "\nWeapon first frame: " + beat.scene.presences.joinToString(" | ") { presence -> presence.standId + " START=" + (weaponFrame.start[presence.standId] ?: WeaponStateMachine.State.DORMANT) } + "\nDo not invent weapon activation.", videoPrompt = request.videoPrompt + costumePrompt + "\n" + stateDirection + "\nOrdered weapon events: " + weaponFrame.actions.joinToString(" | ") { it.profileId + ": " + it.event.name + " " + it.weapon }))
            previous = request.continuity
        }
    }

    fun episodeRequests(archive: StandUniverseArchive, ownership: StandOwnership,
                        episode: StandPersistentEpisode, records: List<StandMasterRecord>,
                        masters: StandMasterStore, costumes: CostumeMasterStore) =
        requests(ownership, episode.beats, records, masters,
            archive.weaponStateBefore(ownership.project, episode.number), costumes)

    fun episodeCover(archive: StandUniverseArchive, ownership: StandOwnership,
                     episode: StandPersistentEpisode, owners: Set<String>,
                     records: List<StandMasterRecord>, masters: StandMasterStore, aspect: StandAspect, costumes: CostumeMasterStore) =
        coverRequest(ownership, episode.beats, owners, records, masters, aspect,
            archive.weaponStateBefore(ownership.project, episode.number), costumes)

    private fun costumeDirection(refs: List<CostumeMasterStore.Reference>) =
        "COSTUME MASTER: match garment silhouette, material, colors and accessory placement exactly; separate from FACE and STAND references. " +
            refs.joinToString(" | ") { it.humanId + " " + it.costumeId + " SHA-256 " + it.sha256 }

    fun stamp(folder: File, request: com.pearparinya.automovie.stand.StandCinematicRequest): String? = runCatching {
        val refs = request.references.map {
            val digest = EpisodeMedia.digest(it.file)
            require(digest == it.binding.masterSha256)
            digest
        }
        com.pearparinya.automovie.stand.StandMasterIntegrity.digest(
            JSONArray(listOf(request.imagePrompt,request.videoPrompt,EpisodeMedia.digest(File(folder,"frame.png"))) + refs + request.costumeReferences.map { ref ->
                EpisodeMedia.digest(ref.file).also { require(it == ref.sha256) }
            }).toString().byteInputStream())
    }.getOrNull()

    @Synchronized
    fun importMedia(folder: File, kind: String, stamp: String?, input: InputStream) {
        require(kind == "image" || kind == "video")
        folder.mkdirs()
        val temp = File.createTempFile("import-", ".tmp", folder)
        try {
            temp.outputStream().use { input.copyTo(it) }
            if (kind == "image") {
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(temp.path,bounds)
                require(bounds.outWidth > 0 && bounds.outHeight > 0 && kotlin.math.abs(bounds.outWidth.toDouble()/bounds.outHeight - 9.0/16) < 0.02) { "ภาพต้องเป็น 9:16" }
            } else {
                val info = EpisodeMedia.inspect(temp)
                require(info.displayWidth < info.displayHeight)
                require(stamp != null && File(folder,"approved.txt").takeIf { it.isFile }?.readText() == stamp)
            }
            val target = File(folder,if(kind == "image") "frame.png" else "clip.mp4")
            java.nio.file.Files.move(temp.toPath(),target.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE)
            if (kind == "image") {
                File(folder,"approved.txt").delete()
                File(folder,"video_stamp.txt").delete()
            } else File(folder,"video_stamp.txt").writeText(requireNotNull(stamp) + ":" + EpisodeMedia.digest(target))
        } finally { temp.delete() }
    }

    @Synchronized
    fun approve(folder: File, request: StandCinematicRequest, reviewed: String): Boolean {
        if (stamp(folder, request) != reviewed) return false
        File(folder, "approved.txt").writeText(reviewed)
        return true
    }

    fun approved(folder: File, stamp: String?): Boolean =
        stamp != null && File(folder, "approved.txt").takeIf { it.isFile }?.readText() == stamp

    fun verifiedClip(folder: File, request: StandCinematicRequest): File {
        val stamp = stamp(folder, request)
        require(approved(folder, stamp)) { "ภาพยังไม่ผ่าน ${folder.name}" }
        val clip = File(folder, "clip.mp4")
        require(File(folder, "video_stamp.txt").readText() == stamp + ":" + EpisodeMedia.digest(clip)) {
            "วิดีโอไม่ตรงฉาก ${folder.name}"
        }
        return clip
    }
}
