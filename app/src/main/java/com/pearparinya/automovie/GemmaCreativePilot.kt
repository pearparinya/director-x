package com.pearparinya.automovie

import com.pearparinya.automovie.localai.GemmaRuntimeFactory
import com.pearparinya.automovie.localai.GemmaModelStore
import com.pearparinya.automovie.localai.GemmaStoryShadow
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CancellationException

/** Bounded local creative text. No transport, scene, cast or provider authority. */
internal class GemmaCreativePilot(private val infer: (String) -> GemmaStoryShadow.NativeAnswer) {
    fun line(source: String, channel: String, cancelled: () -> Boolean): String? =
        creativeText(source, channel, cancelled, story = false)

    /** Adds an emotional story beat to an existing plot, never a new plot or cast. */
    fun storyBeat(source: String, channel: String, cancelled: () -> Boolean): String? =
        creativeText(source, channel, cancelled, story = true)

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
        const val PREFS = "director_x_local_pilot"
        const val KEY = "creative_line_v1"
        fun open(root: File, spec: JSONObject, enabled: Boolean): GemmaCreativePilot? {
            if (!enabled || !GemmaRuntimeFactory.available || CreativeMode.api(spec)) return null
            if (!spec.optBoolean("kotlin_story") && !(spec.optString(CreativeMode.KEY) == CreativeMode.HYBRID &&
                    spec.optBoolean("intelligent_hybrid"))) return null
            val runtime = GemmaRuntimeFactory.create(GemmaModelStore(root).model) ?: return null
            return GemmaCreativePilot(runtime::creativeAnswer)
        }
    }
}
