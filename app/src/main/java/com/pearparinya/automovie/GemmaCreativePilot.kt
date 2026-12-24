package com.pearparinya.automovie

import com.pearparinya.automovie.localai.GemmaRuntimeFactory
import com.pearparinya.automovie.localai.GemmaModelStore
import com.pearparinya.automovie.localai.GemmaStoryShadow
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CancellationException

/** Bounded local creative text. No transport, scene, cast or provider authority. */
internal class GemmaCreativePilot(private val strictOffline: Boolean = false,
                                  private val infer: (String) -> GemmaStoryShadow.NativeAnswer) {

    internal val isStrictOffline: Boolean get() = strictOffline

    private fun accepted(value: String?, field: String): String? {
        check(!strictOffline || value != null) { "Strict offline Gemma rejected $field; no fallback permitted" }
        return value
    }
    fun line(source: String, channel: String, cancelled: () -> Boolean): String? =
        accepted(creativeText(source, channel, cancelled, story = false), "tagline")

    /** Adds an emotional story beat to an existing plot, never a new plot or cast. */
    fun storyBeat(source: String, channel: String, cancelled: () -> Boolean): String? =
        accepted(creativeText(source, channel, cancelled, story = true), "story beat")

    /** A read-only local hint for the existing scene writer; Kotlin owns speaker, MASTER and timing. */
    fun dialogue(source: String, speaker: String, channel: String, cancelled: () -> Boolean): String? =
        accepted(dialogue(source, speaker, channel, cancelled, 0, 0), "dialogue")

    private fun dialogue(source: String, speaker: String, channel: String, cancelled: () -> Boolean,
                         episode: Int, scene: Int, repair: Boolean = false): String? {
        fun active() {
            if (cancelled() || Thread.currentThread().isInterrupted) throw CancellationException("หยุดงาน Local AI")
        }
        active()
        val context = source.trim().take(220)
        val canonical = speaker.trim()
        if (context.count { it in 'ก'..'ฮ' } < 4 || canonical.isEmpty() || canonical.length > 50 ||
            !canonical.matches(Regex("[ก-๙ ]+"))) return null
        val example = if (episode > 0) "ตัวอย่างบริบท: ฉันพบกุญแจเก่าในห้อง\nตัวอย่างคำตอบ: กุญแจเก่านี้เปิดอะไรได้บ้าง\n" else ""
        // Provide literal anchors to the model rather than relying on an abstract overlap instruction.
        val anchors = context.split(Regex("[^ก-๙]+")).filter { it.length >= 4 }
            .sortedByDescending { it.length }.take(3).map { it.take(8) }
        val anchorInstruction = if (episode > 0 && anchors.isNotEmpty())
            "เลือกใช้ข้อความเดิมอย่างน้อยหนึ่งรายการนี้ในคำพูดโดยไม่เปลี่ยนตัวอักษร: ${anchors.joinToString(" / ")}\n" else ""
        val repairInstruction = if (repair && anchors.isNotEmpty())
            "แก้คำตอบใหม่: เริ่มประโยคด้วยข้อความนี้ตรงตัว: ${anchors.first()} แล้วเติมคำพูดภาษาไทยให้เป็นธรรมชาติ ห้ามคัดลอกบริบททั้งหมด\n" else ""
        val prompt = repairInstruction + example + anchorInstruction + (if (episode > 0) "ตอน $episode ซีน $scene\n" else "") + "เสนอบทสนทนาภาษาไทยหนึ่งประโยคสำหรับตัวละครที่ระบุจากบริบทเดิมเท่านั้น " +
            "เป็นคำพูดที่ตัวละครพูดได้ภายในแปดวินาที ใช้ถ้อยคำธรรมชาติ " +
            "ห้ามใส่ชื่อผู้พูด คำบรรยาย เครื่องหมายคำพูด ชื่อคนหรือสถานที่ใหม่ " +
            "ห้ามเพิ่มเหตุการณ์ อาวุธ ความสามารถ หรือเปลี่ยนเนื้อเรื่อง " +
            "ใช้คำสำคัญจากบริบทเดิมอย่างน้อยสี่ตัวอักษร ตอบเฉพาะคำพูดหนึ่งบรรทัด " +
            "ยาวไม่เกินหกสิบตัวอักษร\nผู้พูด: " + canonical +
            "\nบริบทเดิม: " + context + "\nคำพูด:"
        val answer = try {
            AiStatusMonitor.observe("Gemma 4 E2B • Dialogue", AiStatusLedger.Work.STORY,
                AiStatusLedger.Stage.INFERENCE, AiStatusLedger.Outcome.RESPONSE) {
                active()
                infer(prompt).also { active() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw CancellationException("Local AI ถูกขัดจังหวะ")
        } catch (_: Exception) {
            active()
            return null
        } catch (_: LinkageError) {
            active()
            return null
        }
        return AiStatusMonitor.observeResult("Kotlin • บทสนทนา", AiStatusLedger.Work.STORY,
            AiStatusLedger.Stage.VALIDATING, { line: String? ->
                if (line == null) AiStatusLedger.Outcome.REJECTED else AiStatusLedger.Outcome.STRUCTURE_VALID
            }) {
            active()
            val line = answer.text.trim()
            val compact = line.replace(" ", "")
            val sourceCompact = context.replace(" ", "")
            val valid = line.takeIf {
                answer.finishReason == "stop" && line.length in 8..60 &&
                    line.matches(Regex("[ก-๙ ?!]+")) && line.count { it in 'ก'..'ฮ' } >= 5 &&
                    compact !in sourceCompact && sourceCompact !in compact &&
                    !compact.contains(canonical.replace(" ", "")) &&
                    (channel.isBlank() || !compact.contains(channel.replace(" ", ""))) &&
                    listOf("ผู้พูด", "คำพูด", "คำบรรยาย", "ตอบเฉพาะ", "คำสั่ง").none { compact.contains(it) } &&
                    !Regex("(.{3,})\\1").containsMatchIn(compact) &&
                    compact.windowed(4).any { sourceCompact.contains(it) }
            }
            if (valid == null && strictOffline) {
                // Metadata only: never log user dialogue or story content.
                runCatching { android.util.Log.w("DirectorXGemmaDialogue",
                    "Rejected EP=$episode scene=$scene stop=${answer.finishReason == "stop"} " +
                    "length=${line.length} thai=${line.matches(Regex("[ก-๙ ?!]+"))} " +
                    "grounded=${compact.windowed(4).any { sourceCompact.contains(it) }} " +
                    "copied=${compact in sourceCompact || sourceCompact in compact}") }
            }
            valid
        }
    }

    fun sceneDialogue(source: String, speaker: String, channel: String, episode: Int, scene: Int,
                      cancelled: () -> Boolean): String? {
        require(episode > 0 && scene > 0)
        val first = dialogue(source, speaker, channel, cancelled, episode, scene)
        // A bounded second native attempt, with the same validation and no provider fallback.
        val second = if (first == null && strictOffline)
            dialogue(source, speaker, channel, cancelled, episode, scene, repair = true) else first
        return accepted(second, "scene dialogue")
    }

    private fun creativeText(source: String, channel: String, cancelled: () -> Boolean, story: Boolean): String? {
        fun active() {
            if (cancelled() || Thread.currentThread().isInterrupted) throw CancellationException("หยุดงาน Local AI")
        }
        active()
        val topic = source.trim().take(200)
        if (topic.count { it in 'ก'..'ฮ' } < 4) return null
        val prompt = if (story) {
            "เขียนเนื้อเรื่องภาษาไทยหนึ่งประโยคบอกแรงจูงใจหรือความรู้สึกของตัวละครจากเหตุการณ์เดิม " +
                "ไม่ใช่คำโปรยหรือคำถาม ใช้คำสำคัญเดิมอย่างน้อยหนึ่งคำที่ยาวตั้งแต่สี่ตัวอักษร " +
                "ห้ามเพิ่มชื่อคน ตัวละคร สถานที่ สิ่งของ เหตุการณ์หรือเปลี่ยนบทจบ ใช้เฉพาะอักษรไทยและช่องว่าง " +
                "ความยาวประมาณ 25 ถึง 55 ตัวอักษร ตอบแล้วจบทันที\n" +
                "ตัวอย่างเหตุการณ์: พบกุญแจเก่าในห้องร้าง\n" +
                "ตัวอย่างคำตอบ: กุญแจเก่าทำให้ตัวละครลังเลแต่ยังอยากรู้ความจริง\n" +
                "เหตุการณ์จริง:\n" + topic + "\nคำตอบ:"
        } else "เขียนคำโปรยเปิดเรื่องภาษาไทยเพียงหนึ่งบรรทัด ความยาวประมาณ 25 ถึง 45 ตัวอักษร " +
            "ใช้คำสำคัญจากเหตุการณ์เดิมอย่างน้อยหนึ่งคำที่ยาวตั้งแต่สี่ตัวอักษร แต่ไม่คัดลอกทั้งประโยค " +
            "ไม่ตั้งชื่อคน ไม่เฉลยตอนจบ ไม่ใส่หัวข้อ เครื่องหมายคำพูด หรือคำอธิบาย " +
            "ใช้เฉพาะอักษรไทยและช่องว่าง ตอบแล้วจบทันที\n" +
            "ตัวอย่างเหตุการณ์: พบกุญแจเก่าในห้องร้าง\nตัวอย่างคำตอบ: กุญแจเก่าซ่อนความลับอะไรไว้\n" +
            "เหตุการณ์จริง:\n" + topic + "\nคำตอบ:"
        val answer = try {
            AiStatusMonitor.observe("Gemma 4 E2B • Pilot", AiStatusLedger.Work.STORY,
                AiStatusLedger.Stage.INFERENCE, AiStatusLedger.Outcome.RESPONSE) {
                active()
                infer(prompt).also { active() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw CancellationException("Local AI ถูกขัดจังหวะ")
        } catch (_: Exception) {
            active()
            return null
        } catch (_: LinkageError) {
            active()
            return null
        }
        return AiStatusMonitor.observeResult(if (story) "Kotlin • เนื้อเรื่อง" else "Kotlin • คำโปรย", AiStatusLedger.Work.STORY,
            AiStatusLedger.Stage.VALIDATING, { value: String? ->
                if (value == null) AiStatusLedger.Outcome.REJECTED else AiStatusLedger.Outcome.STRUCTURE_VALID
            }) {
            active()
            val line = answer.text.trim()
            val compact = line.replace(" ", "")
            val context = topic.replace(" ", "")
            line.takeIf {
                answer.finishReason == "stop" && line.length in 8..90 &&
                    line.matches(Regex("[ก-๙ ?!…]+")) && line.count { it in 'ก'..'ฮ' } >= 5 &&
                    compact !in context && context !in compact &&
                    (channel.isBlank() || channel.replace(" ", "") !in compact) &&
                    listOf("คำโปรย", "ตอบเฉพาะ", "คำสั่ง", "เมื่อต้องการ").none { it in compact } &&
                    !Regex("(.{3,})\\1").containsMatchIn(compact) &&
                    compact.windowed(4).any { it in context } &&
                    (!story || (line.length >= 15 && line.matches(Regex("[ก-๙ ]+")) &&
                        !StoryTitleGuard.branded(line, channel)))
            }
        }
    }

    companion object {
        /** Explicit offline jobs require a local runtime; never silently downgrade to a template or API. */
        fun requireOffline(root: File, spec: JSONObject): GemmaCreativePilot {
            require(spec.optString(CreativeMode.KEY) == CreativeMode.OFFLINE)
            require(GemmaRuntimeFactory.available) { "Local AI runtime unavailable" }
            val store = GemmaModelStore(root)
            require(store.model.isFile && store.model.length() == GemmaModelStore.MODEL_BYTES) {
                "Gemma model missing or incomplete"
            }
            val runtime = requireNotNull(GemmaRuntimeFactory.create(store.model)) {
                "Gemma model unavailable"
            }
            return GemmaCreativePilot(strictOffline = true, infer = runtime::creativeAnswer)
        }

        const val PREFS = "director_x_local_pilot"
        const val KEY = "creative_line_v1"
        fun open(root: File, spec: JSONObject, enabled: Boolean): GemmaCreativePilot? {
            if (!enabled || !GemmaRuntimeFactory.available || CreativeMode.api(spec)) return null
            if (!spec.optBoolean("kotlin_story") && !(spec.optString(CreativeMode.KEY) == CreativeMode.HYBRID &&
                    spec.optBoolean("intelligent_hybrid"))) return null
            val runtime = GemmaRuntimeFactory.create(GemmaModelStore(root).model) ?: return null
            return GemmaCreativePilot(infer = runtime::creativeAnswer)
        }
    }
}
