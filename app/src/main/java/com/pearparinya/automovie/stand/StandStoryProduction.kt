package com.pearparinya.automovie.stand

import com.pearparinya.automovie.AiStatusMonitor
import com.pearparinya.automovie.AiStatusLedger

data class StandWeaponEvent(val profileId: String, val ownerId: String, val weapon: String, val event: String)
data class StandStoryBeat(val scene: StandStoryScene, val narrative: String,
    val weaponEvents: List<StandWeaponEvent> = emptyList())
data class StandProducedStory(val ownership: StandOwnership, val episode: StandEpisode,
    val beats: List<StandStoryBeat>, val vitals: Map<String, StandVitals>,
    val currentLocation: StandWorldBuilder.CurrentLocation? = null)

object StandStoryProduction {
    fun generate(initial: StandOwnership, type: StandStoryType,
                 mode: StandWritingMode = StandWritingMode.KOTLIN,
                 priorVitals: Map<String, StandVitals> = emptyMap(),
                 availableOwners: List<String> = emptyList(),
                 previousLocation: StandWorldBuilder.CurrentLocation? = null): StandProducedStory = AiStatusMonitor.observe("Kotlin • Stand", AiStatusLedger.Work.STORY, AiStatusLedger.Stage.PROCESSING, AiStatusLedger.Outcome.COMPLETED) {
        generateObserved(initial,type,mode,priorVitals,availableOwners,previousLocation)
    }

    private fun generateObserved(initial: StandOwnership, type: StandStoryType,
                 mode: StandWritingMode = StandWritingMode.KOTLIN,
                 priorVitals: Map<String, StandVitals> = emptyMap(),
                 availableOwners: List<String> = emptyList(),
                 previousLocation: StandWorldBuilder.CurrentLocation? = null): StandProducedStory {
        require(mode == StandWritingMode.KOTLIN) { "AI mode requires an AI provider" }
        var state = initial
        fun select(owner: String): String {
            val id = requireNotNull(StandOwnershipRegistry.find(owner)?.standId) {
                "No registered Stand for $owner"
            }
            if (!state.isOwner(id, owner)) state = state.assign(id, owner)
            return id
        }
        val eligible = (state.snapshot().values + availableOwners)
            .distinct().filter { StandOwnershipRegistry.find(it)?.standId != null }
        val candidates = if (availableOwners.isEmpty()) {
            (eligible + StandOwnershipRegistry.all.filter { it.standId != null }.map { it.humanId }).distinct()
        } else eligible
        val protagonist = if (state.project.channel == StandChannel.PIA) StandCatalog.PIEROS
            else requireNotNull(candidates.firstOrNull()) { "No registered Stand user in cast" }
        val rival = requireNotNull(candidates.firstOrNull { it != protagonist }) {
            "A second registered Stand user is required for this story"
        }
        val first = select(protagonist)
        val second = select(rival)
        val a = StandPresence(first, protagonist, true)
        val b = StandPresence(second, rival, true)
        val pa = StandCombatCatalog.profile(first)
        val pb = StandCombatCatalog.profile(second)
        fun fighter(p: StandPresence): StandFighter {
            val old = priorVitals[p.standId] ?: StandVitals(100,100)
            // Between episodes, rest restores a limited amount; no silent full reset.
            return StandFighter(p, (old.health + 25).coerceAtMost(100),
                (old.energy + 30).coerceAtMost(100))
        }
        val opening = when(type) {
            StandStoryType.INVESTIGATION, StandStoryType.SUPERNATURAL_MYSTERY ->
                "ตรวจสอบร่องรอยผิดปกติและค้นหาต้นเหตุ"
            StandStoryType.RESCUE -> "พบผู้ที่ต้องการความช่วยเหลือและวางแผนเปิดทางปลอดภัย"
            StandStoryType.ALLIANCE -> "พบคู่เจรจาเพื่อทดสอบความไว้วางใจ"
            else -> "เผชิญคู่แข่งและประเมินภัยคุกคาม"
        }
        val firstAction = when(type) {
            StandStoryType.INVESTIGATION, StandStoryType.SUPERNATURAL_MYSTERY -> StandCombatAction.GUARD
            StandStoryType.RESCUE, StandStoryType.ALLIANCE -> StandCombatAction.ATTACK
            else -> StandCombatAction.SPECIAL
        }
        val secondAction = when(type) {
            StandStoryType.ALLIANCE, StandStoryType.RESCUE -> StandCombatAction.GUARD
            StandStoryType.INVESTIGATION, StandStoryType.SUPERNATURAL_MYSTERY -> StandCombatAction.ATTACK
            else -> StandCombatAction.SPECIAL
        }
        val turn = StandCombatEngine.resolve(state, fighter(a), fighter(b), firstAction, secondAction)
        val currentLocation = previousLocation ?: StandWorldBuilder.homeLocation(protagonist)
        val location = StandWorldBuilder.location(type, state.project.projectId, currentLocation)
        val beats = listOf(
            StandStoryBeat(StandStoryScene(1, listOf(a.dismiss(), b.dismiss())),
                "สถานที่และเป้าหมาย: " + opening + ". " + protagonist + " พบ " + rival +
                    " โดยยังไม่เรียกสแตนด์; เริ่มด้วยทั้งสองยืนห่างกันและจบด้วยการตัดสินใจเผชิญหน้า"),
            StandStoryBeat(StandStoryScene(2, listOf(a,b)),
                "เริ่มฉาก: สแตนด์ทั้งสองปรากฏข้างเจ้าของตาม MASTER; " +
                    first + " เลือก " + firstAction.name + " (" + pa.ability + ") และ " +
                    second + " เลือก " + secondAction.name + " (" + pb.ability +
                    "); แสดงพลังเฉพาะเมื่อเลือก SPECIAL; จบเมื่อเริ่มการปะทะ"),
            StandStoryBeat(StandStoryScene(3, listOf(a,b)),
                "เริ่มจากตำแหน่งท้ายฉากก่อน; " + (if(turn.firstActsFirst) first else second) +
                    " เคลื่อนไหวก่อนตามความเร็วและพลัง; ผลการปะทะ: " + first +
                    " พลังชีวิต " + turn.first.health + " พลังงาน " + turn.first.energy +
                    "; " + second + " พลังชีวิต " + turn.second.health + " พลังงาน " +
                    turn.second.energy + ". จุดอ่อน: " + pa.weakness + "; " + pb.weakness +
                    ". จบด้วยการหยุดปะทะโดยไม่ฟื้นพลังทันที"),
            StandStoryBeat(StandStoryScene(4, listOf(a.dismiss(),b.dismiss())),
                "หลังการปะทะ เจ้าของทั้งสองยืนในพื้นที่เดิมโดยสแตนด์ถูกเก็บแล้ว; " +
                    protagonist + " ประเมินผลและเลือกเป้าหมายต่อไป; คงบาดแผลและผลการปะทะไว้สำหรับ EP ถัดไป")
        ).map { it.copy(narrative = "สถานที่: " + location + ". " + it.narrative) }
        val episode = StandEpisode(state.project, 1, type, mode, beats.map { it.scene })
        check(StandStoryEngine.validate(state, episode))
        check(initial.snapshot().all { (id, owner) -> state.isOwner(id, owner) })
        return StandProducedStory(state, episode, beats, priorVitals + mapOf(
            first to StandVitals(turn.first.health, turn.first.energy),
            second to StandVitals(turn.second.health, turn.second.energy)), currentLocation)
    }
}
