package com.pearparinya.automovie

import java.util.concurrent.CancellationException

/** Process-local observation only: no network, disk, prompts, keys or routing decisions. */
internal class AiStatusLedger(private val clock: () -> Long = { System.nanoTime() / 1_000_000L }) {
    enum class Work(val label: String) {
        GENERAL("งาน AI"), STORY("เขียนบท"), POST("โพสต์"), SHORT("คลิปสั้น"),
        RESEARCH("ค้นคว้า"), VISION("ตรวจภาพ"), FLOW("เตรียม Flow"), MEDIA("ผลิตสื่อ"), TEST("ทดสอบ")
    }
    enum class Stage(val label: String) {
        PREPARING("เตรียมข้อมูล"), PROCESSING("ประมวลผล"), REQUEST("รอคำตอบ API"),
        INFERENCE("วิเคราะห์ในเครื่อง"), VALIDATING("ตรวจคุณภาพ"), WAITING("พักก่อนส่งใหม่")
    }
    enum class Outcome(val label: String) {
        COMPLETED("เสร็จ"), RESPONSE("ได้รับคำตอบ • ยังไม่รับรองคุณภาพ"),
        STRUCTURE_VALID("ผ่านโครงสร้าง"), MATCH("ตรงกับข้อมูลอ้างอิง"),
        REJECTED("ไม่ผ่าน"), UNAVAILABLE("ไม่พร้อม"), NEEDS_REVIEW("ต้องตรวจเพิ่ม"),
        HUMAN_APPROVED("ผู้ใช้อนุมัติ"), FAILED("เกิดข้อผิดพลาด"), CANCELLED("ยกเลิก"), INTERRUPTED("ถูกขัดจังหวะ")
    }
    enum class Method { POST, GET }
    data class Entry(val id: Long, val brain: String, val work: Work, val stage: Stage,
                     val started: Long, val elapsedMs: Long = 0, val outcome: Outcome? = null)
    data class Api(val provider: String, val method: Method)
    data class Switch(val from: String, val to: String, val work: Work)
    data class Snapshot(val active: List<Entry>, val last: Entry?, val quality: Entry?,
                        val attempts: Map<Api,Long>, val switched: Switch?) {
        val total: Long get() = attempts.values.sum()
    }
    private val active = linkedMapOf<Long,Entry>()
    private val attempts = linkedMapOf<Api,Long>()
    private var sequence = 0L
    private var last: Entry? = null
    private var quality: Entry? = null
    private var switched: Switch? = null
    private val context = ThreadLocal<Entry>()
    @Synchronized private fun begin(brain: String, work: Work, stage: Stage): Entry {
        val entry = Entry(++sequence, brain, work, stage, clock())
        active[entry.id] = entry
        return entry
    }
    @Synchronized private fun finish(entry: Entry, outcome: Outcome) {
        val current = active.remove(entry.id) ?: return
        val result = current.copy(elapsedMs = (clock() - current.started).coerceAtLeast(0), outcome = outcome)
        last = result
        if (current.stage == Stage.VALIDATING || current.stage == Stage.INFERENCE) quality = result
    }
    /** For asynchronous Android service work, closed only by its real terminal callback. */
    fun beginDetached(brain: String, work: Work, stage: Stage): (Outcome) -> Unit {
        val entry = begin(brain,work,stage)
        return { outcome -> finish(entry,outcome) }
    }
    @Synchronized fun apiAttempt(provider: String, method: Method) {
        val key = Api(provider, method)
        attempts[key] = (attempts[key] ?: 0L) + 1L
        context.get()?.let { entry ->
            active[entry.id]?.let { current ->
                active[entry.id] = current.copy(stage = Stage.REQUEST)
            }
        }
    }
    @Synchronized fun switched(from: String, to: String) {
        if (from != to) switched = Switch(from, to, context.get()?.work ?: Work.GENERAL)
    }
    @Synchronized fun snapshot(): Snapshot {
        val now = clock()
        return Snapshot(active.values.map { it.copy(elapsedMs=(now-it.started).coerceAtLeast(0)) },
            last, quality, attempts.toMap(), switched)
    }
    fun <T> observe(brain: String, work: Work = Work.GENERAL, stage: Stage = Stage.PROCESSING,
                    success: Outcome = Outcome.COMPLETED, block: () -> T): T =
        observeResult(brain,work,stage,{ success },block)
    fun <T> observeResult(brain: String, work: Work, stage: Stage, outcome: (T) -> Outcome, block: () -> T): T {
        val parent = context.get()
        val entry = begin(brain, if (work == Work.GENERAL) parent?.work ?: work else work, stage)
        context.set(entry)
        try {
            val result = block()
            finish(entry, outcome(result))
            return result
        } catch (e: Throwable) {
            finish(entry, if(e is CancellationException || e is InterruptedException) Outcome.CANCELLED else Outcome.FAILED)
            throw e
        } finally {
            if (parent == null) context.remove() else context.set(parent)
        }
    }
}

internal object AiStatusMonitor {
    private val ledger = AiStatusLedger()
    fun snapshot() = ledger.snapshot()
    fun beginDetached(brain: String, work: AiStatusLedger.Work, stage: AiStatusLedger.Stage) = ledger.beginDetached(brain,work,stage)
    fun apiAttempt(provider: String, method: AiStatusLedger.Method = AiStatusLedger.Method.POST) = ledger.apiAttempt(provider,method)
    fun switched(from: String, to: String) = ledger.switched(from,to)
    fun <T> observe(brain: String, work: AiStatusLedger.Work = AiStatusLedger.Work.GENERAL,
                    stage: AiStatusLedger.Stage = AiStatusLedger.Stage.PROCESSING,
                    success: AiStatusLedger.Outcome = AiStatusLedger.Outcome.COMPLETED, block: () -> T): T =
        ledger.observe(brain,work,stage,success,block)
    fun <T> observeResult(brain: String, work: AiStatusLedger.Work, stage: AiStatusLedger.Stage,
                          outcome: (T) -> AiStatusLedger.Outcome, block: () -> T): T =
        ledger.observeResult(brain,work,stage,outcome,block)
}
