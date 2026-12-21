package com.pearparinya.automovie

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import com.pearparinya.automovie.localai.GemmaModelStore
import com.pearparinya.automovie.localai.GemmaRuntimeFactory
import com.pearparinya.automovie.localai.GemmaStoryShadow
import com.pearparinya.automovie.localai.GemmaTransferManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CancellationException
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.ProgressBar
import android.widget.TextView
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.widget.Switch
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Offline-only fallback consent and diagnostics.
 * Consent here controls simulations only until runtime integration is separately reviewed.
 * No HTTP calls, quota usage, or credential disclosure.
 */
class ApiTestCenterActivity : Activity() {
    private val navy = Color.rgb(12, 15, 38)
    private val panel = Color.rgb(25, 31, 61)
    private val gold = Color.rgb(246, 191, 88)
    private val pale = Color.rgb(223, 232, 250)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private val probeExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val probing = AtomicBoolean(false)
    private val preferences by lazy { getSharedPreferences("api_fallback_simulation", MODE_PRIVATE) }
    private val gemmaWorker = Executors.newSingleThreadExecutor()
    private val gemmaBusy = AtomicBoolean(false)
    @Volatile private var gemmaClosed = false
    private val gemmaStore by lazy { GemmaModelStore(noBackupFilesDir) }
    private var gemmaResult: TextView? = null
    private var refreshGemma: (() -> Unit)? = null
    private val gemmaRefresh = object : Runnable {
        override fun run() {
            if (gemmaClosed || isFinishing || isDestroyed) return
            refreshGemma?.invoke()
            if (refreshGemma != null) mainHandler.postDelayed(this, 500)
        }
    }

    // This card does not exist in a normal release. Import is a user-chosen
    // document stream, and "enable" is a separate explicit consent.
    private fun addGemmaCard(root: LinearLayout) {
        if (!GemmaRuntimeFactory.available) return
        val local = card()
        local.addView(text("Gemma Local AI — Internal Shadow", 18f, true))
        local.addView(text("จัดการโมเดล Gemma 4 E2B • 2.48 GB", 15f, true))
        local.addView(text("ตรวจซีนภาษาไทยในโหมด HYBRID เท่านั้น ไม่แทนผู้เขียน ไม่เพิ่มคำขอ API", 13f))
        val state = text("", 14f, true)
        local.addView(state)
        val transferStatus = text("", 14f, true)
        local.addView(transferStatus)
        val transferDetails = text("", 13f)
        local.addView(transferDetails)
        val transferProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progressTintList = android.content.res.ColorStateList.valueOf(gold)
            layoutParams = LinearLayout.LayoutParams(-1, dp(12))
            contentDescription = "ความคืบหน้าการนำเข้าโมเดล"
            visibility = View.GONE
        }
        local.addView(transferProgress)
        val transferMeter = text("", 13f)
        local.addView(transferMeter)
        val result = text("ยังไม่ได้ทดสอบ Local AI", 14f)
        gemmaResult = result
        local.addView(result)
        val downloadButton = Button(this).apply {
            text = "ดาวน์โหลด Gemma 4 E2B"
            setOnClickListener {
                android.app.AlertDialog.Builder(this@ApiTestCenterActivity)
                    .setTitle("ดาวน์โหลดโมเดล 2.48 GB")
                    .setMessage("ดาวน์โหลดไฟล์รุ่นที่รองรับจาก Hugging Face ไปยังพื้นที่ส่วนตัวของแอปโดยตรง • แนะนำ Wi-Fi • อาจใช้ข้อมูลมือถือ • ไม่ใช้โควตา API • ตรวจขนาดและ SHA-256 ก่อนแทนที่โมเดลเดิม")
                    .setNegativeButton("ยกเลิก", null)
                    .setPositiveButton("ดาวน์โหลด") { _, _ ->
                        if (!gemmaBusy.get() && GemmaTransferManager.startDownload(this@ApiTestCenterActivity)) {
                            result.text = "ยังไม่ได้ทดสอบโมเดลที่กำลังนำเข้า"
                        }
                        refreshGemma?.invoke()
                    }.show()
            }
        }
        val cancelButton = Button(this).apply {
            text = "ยกเลิกการนำเข้า / ดาวน์โหลด"
            visibility = View.GONE
            setOnClickListener { GemmaTransferManager.cancel(); refreshGemma?.invoke() }
        }
        val importButton = Button(this).apply {
            text = "นำเข้าโมเดล .litertlm"
            setOnClickListener {
                if (!gemmaBusy.get() && !GemmaTransferManager.snapshot(this@ApiTestCenterActivity).busy) {
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        type = "*/*"
                        addCategory(Intent.CATEGORY_OPENABLE)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }, GEMMA_MODEL_REQUEST)
                }
            }
        }
        val enableButton = Button(this)
        val testButton = Button(this).apply {
            text = "ทดสอบภาษาไทยในเครื่อง"
            setOnClickListener {
                runGemma("กำลังทดสอบ Gemma ออฟไลน์…") {
                    val runtime = requireNotNull(GemmaRuntimeFactory.create(gemmaStore.model)) { "ยังไม่มีโมเดล" }
                    val rows = JSONArray()
                        .put(JSONObject().put("scene", 1).put("location", "สวน").put("action", "เดินเล่น"))
                        .put(JSONObject().put("scene", 2).put("location", "ตลาด").put("action", "เลือกผัก"))
                    val evidence = runtime.observe(rows) { gemmaClosed }
                    when (evidence.verdict) {
                        GemmaStoryShadow.Verdict.MATCH -> "ผ่าน • ตลาด / เลือกผัก • ${evidence.elapsedMs} ms"
                        GemmaStoryShadow.Verdict.REJECTED -> "ไม่ผ่าน • ผลภาษาไทยไม่ตรงสัญญาข้อมูล"
                        else -> "ไม่ผ่าน • รุ่นเครื่องหรือโมเดลยังไม่พร้อม"
                    }
                }
            }
        }
        enableButton.setOnClickListener {
            if (gemmaStore.enabled()) {
                runGemma("กำลังปิด Local AI…") { gemmaStore.disable(); "ปิดการตรวจ Shadow แล้ว • เก็บโมเดลเดิมไว้" }
            } else {
                android.app.AlertDialog.Builder(this)
                    .setTitle("เปิด Gemma Shadow แบบทดลอง")
                    .setMessage("ให้ Gemma ตรวจซีนภาษาไทยที่ผ่าน Validator ในโหมด HYBRID เท่านั้น ไม่เปลี่ยนผลงานหรือผู้ให้บริการ และไม่เรียก API เพิ่ม ผลทดลองยังไม่ใช่การรับรอง AI เต็มรูปแบบ")
                    .setNegativeButton("ยกเลิก", null)
                    .setPositiveButton("เปิดการทดลอง") { _, _ ->
                        runGemma("กำลังตรวจ SHA-256 ก่อนเปิด…") {
                            gemmaStore.enable { gemmaClosed }
                            "เปิดการตรวจ Shadow แล้ว"
                        }
                    }.show()
            }
        }
        local.addView(downloadButton)
        local.addView(importButton)
        local.addView(cancelButton)
        local.addView(enableButton)
        local.addView(testButton)
        val prefs = getSharedPreferences(GemmaCreativePilot.PREFS, MODE_PRIVATE)
        local.addView(android.widget.CheckBox(this).apply {
            text = "ทดลอง Gemma เขียนคำโปรย • ออฟไลน์ใช้ในบท ส่วน HYBRID ส่งแนวคิดพร้อมคำขอเดิม"
            setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean(GemmaCreativePilot.KEY, false)
            setOnCheckedChangeListener { _, selected ->
                prefs.edit().putBoolean(GemmaCreativePilot.KEY, selected).apply()
            }
        })
        refreshGemma = {
            val ready = gemmaStore.hasModel()
            val enabled = gemmaStore.enabled()
            val transfer = GemmaTransferManager.snapshot(this)
            state.text = when {
                !ready -> "ยังไม่พบโมเดล • ปิดอยู่"
                enabled -> "มีโมเดล • เปิด Shadow"
                else -> "มีโมเดล • ปิด Shadow"
            }
            transferStatus.text = if (transfer.cancelRequested) "กำลังยกเลิก • รอปิดไฟล์อย่างปลอดภัย" else transfer.message
            transferStatus.setTextColor(when {
                transfer.success -> Color.rgb(69, 210, 164)
                transfer.error != null -> Color.rgb(255, 137, 137)
                else -> gold
            })
            transferDetails.text = buildString {
                if (transfer.source.isNotBlank()) append("ไฟล์: ${transfer.source}\n")
                append("ขนาดที่ต้องการ: ${GemmaModelStore.MODEL_BYTES} ไบต์")
                if (transfer.busy) append("\nห้ามถอนการติดตั้ง • ออกจากหน้านี้กลับมาตรวจได้ขณะที่แอปยังทำงาน")
            }
            val measured = transfer.bytes.coerceIn(0L, transfer.expectedBytes)
            transferDetails.visibility = if (transfer.busy || transfer.error != null) View.VISIBLE else View.GONE
            val hasEvidence = transfer.busy
            transferProgress.visibility = if (hasEvidence) View.VISIBLE else View.GONE
            transferProgress.progress = ((measured * 1000) / transfer.expectedBytes).toInt()
            transferMeter.visibility = if (hasEvidence) View.VISIBLE else View.GONE
            val seconds = transfer.elapsedMs / 1000
            transferMeter.text = "รับข้อมูลแล้ว $measured / ${transfer.expectedBytes} ไบต์ • ${measured * 100 / transfer.expectedBytes}%\nเวลา ${seconds / 60} นาที ${seconds % 60} วินาที" +
                (if (transfer.busy && transfer.phase == GemmaModelStore.Phase.COPYING && seconds >= 5 && measured > 0) {
                    val remaining = ((transfer.expectedBytes - measured) * seconds) / measured
                    "\nเวลาที่เหลือโดยประมาณ ${remaining / 60} นาที ${remaining % 60} วินาที"
                } else "")
            val idle = !gemmaBusy.get() && !transfer.busy
            downloadButton.isEnabled = idle
            cancelButton.visibility = if (transfer.busy) View.VISIBLE else View.GONE
            cancelButton.isEnabled = transfer.busy && !transfer.cancelRequested
            importButton.isEnabled = idle
            enableButton.isEnabled = idle && ready
            enableButton.text = if (enabled) "ปิด Shadow" else "เปิด Shadow"
            testButton.isEnabled = idle && ready
        }
        refreshGemma?.invoke()
        root.addView(local)
    }

    private fun runGemma(progress: String, action: () -> String) {
        if (!GemmaRuntimeFactory.available || gemmaClosed || GemmaTransferManager.snapshot(this).busy || !gemmaBusy.compareAndSet(false, true)) return
        gemmaResult?.text = progress
        refreshGemma?.invoke()
        gemmaWorker.execute {
            val message = try {
                action()
            } catch (_: CancellationException) {
                "ยกเลิกแล้ว"
            } catch (e: IllegalArgumentException) {
                e.message ?: "ไฟล์โมเดลไม่ผ่านการตรวจ"
            } catch (_: Exception) {
                "ไม่สำเร็จ • ตรวจไฟล์โมเดล พื้นที่ว่าง และความเข้ากันได้ของเครื่อง"
            } catch (_: LinkageError) {
                "ไม่สำเร็จ • เครื่องไม่รองรับ Native Runtime"
            }
            mainHandler.post {
                gemmaBusy.set(false)
                if (!gemmaClosed && !isFinishing && !isDestroyed) {
                    gemmaResult?.text = message
                    refreshGemma?.invoke()
                }
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != GEMMA_MODEL_REQUEST || resultCode != RESULT_OK || !GemmaRuntimeFactory.available) return
        val uri: Uri = data?.data ?: return
        if (!gemmaBusy.get() && GemmaTransferManager.startImport(this, uri)) {
            gemmaResult?.text = "ยังไม่ได้ทดสอบโมเดลที่กำลังนำเข้า"
            refreshGemma?.invoke()
        }
    }

    override fun onResume() {
        super.onResume()
        mainHandler.removeCallbacks(gemmaRefresh)
        if (refreshGemma != null) gemmaRefresh.run()
    }

    override fun onPause() {
        mainHandler.removeCallbacks(gemmaRefresh)
        super.onPause()
    }

    override fun onDestroy() {
        gemmaClosed = true
        mainHandler.removeCallbacks(gemmaRefresh)
        gemmaWorker.shutdownNow()
        refreshGemma = null
        gemmaResult = null
        super.onDestroy()
    }

    companion object {
        private const val GEMMA_MODEL_REQUEST = 7816
    }

    private fun approved(): Set<StoryProvider> {
        val ids = preferences.getStringSet("approved_ids", emptySet())?.toSet().orEmpty()
        return StoryProvider.activeProviders.filter { it.id in ids }.toSet()
    }

    private fun order(): List<StoryProvider> {
        val ids = preferences.getString("order", "")?.split(",").orEmpty()
        return (ids.mapNotNull { id -> StoryProvider.activeProviders.firstOrNull { it.id == id } } +
            StoryProvider.activeProviders).distinct()
    }

    private fun text(value: String, size: Float = 15f, highlight: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(if (highlight) gold else pale)
            if (highlight) setTypeface(null, Typeface.BOLD)
            setPadding(dp(6), dp(9), dp(6), dp(9))
        }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = GradientDrawable().apply {
            setColor(panel)
            cornerRadius = dp(15).toFloat()
            setStroke(dp(1), Color.rgb(65, 75, 110))
        }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setBackgroundColor(navy)
        }
        root.addView(text("API TEST CENTER", 25f, true))
        root.addView(AiStatusPanel(this,compact=true))
        addGemmaCard(root)
        root.addView(text("ตรวจสอบและจำลองการสลับ API แบบออฟไลน์", 16f))
        root.addView(text("การจำลองไม่ใช้เครดิต • ทดสอบออนไลน์ส่งคำขอจริงเมื่อกดยืนยัน • ไม่แสดงคีย์", 13f))
        root.addView(text("การอนุญาตในหน้านี้ใช้กับการจำลองเท่านั้น ยังไม่เปิดการสลับ API ในงานเขียนบทจริง", 13f, true))
        root.addView(text("ทดสอบออนไลน์ต้องเปิดผู้ให้บริการและตั้งค่า API Key ก่อน • อาจใช้โควตา • ไม่มีการทดสอบอัตโนมัติ", 13f, true))

        val providers = card()
        providers.addView(text("สิทธิ์ API สำรองและลำดับการทดลอง", 18f, true))
        root.addView(providers)
        val report = card()
        report.addView(text("สถานะผู้ให้บริการ", 18f, true))
        root.addView(report)
        val result = card()
        result.addView(text("ผลการจำลอง", 18f, true))
        val simulation = text("ยังไม่ได้ทดสอบ", 15f)
        result.addView(simulation)
        root.addView(result)
        // Keep safe, credit-free simulations beside their result, before live API actions.
        val simulationActions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        result.addView(simulationActions)
        val liveReport = card()
        liveReport.addView(text("ทดสอบการเชื่อมต่อจริง (กดเองเท่านั้น)", 18f, true))
        val liveStatus = text("ยังไม่ได้ทดสอบออนไลน์ • ตรวจสอบ API Key และการเปิดใช้งานในหน้าตั้งค่า API", 14f)
        liveReport.addView(liveStatus)
        root.addView(liveReport)

        fun refresh() {
            providers.removeAllViews()
            providers.addView(text("สิทธิ์ API สำรองและลำดับการทดลอง", 18f, true))
            val sequence = order()
            val consent = approved()
            sequence.forEachIndexed { index, provider ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(5), 0, dp(9))
                }
                row.addView(text("${index + 1}. ${provider.label}", 16f, true))
                row.addView(Switch(this).apply {
                    text = if (provider in consent) "อนุญาตจำลองเป็น API สำรอง" else "ยังไม่อนุญาต"
                    setTextColor(pale)
                    isChecked = provider in consent
                    setOnCheckedChangeListener { _, checked ->
                        val ids = approved().map { it.id }.toMutableSet()
                        if (checked) ids.add(provider.id) else ids.remove(provider.id)
                        preferences.edit().putStringSet("approved_ids", ids).apply()
                        refresh()
                    }
                })
                val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                actions.addView(Button(this).apply {
                    text = "ขึ้น"
                    isEnabled = index > 0
                    setOnClickListener {
                        val reordered = order().toMutableList()
                        java.util.Collections.swap(reordered, index, index - 1)
                        preferences.edit().putString("order", reordered.joinToString(",") { it.id }).apply()
                        refresh()
                    }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                actions.addView(Button(this).apply {
                    text = "ลง"
                    isEnabled = index < sequence.lastIndex
                    setOnClickListener {
                        val reordered = order().toMutableList()
                        java.util.Collections.swap(reordered, index, index + 1)
                        preferences.edit().putString("order", reordered.joinToString(",") { it.id }).apply()
                        refresh()
                    }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(actions)
                providers.addView(row)
            }

            report.removeAllViews()
            report.addView(text("สถานะผู้ให้บริการ", 18f, true))
            val enabled = StoryProvider.activeProviders.filter { it.id in StoryProvider.allowedIds(this) }.toSet()
            val configured = StoryProvider.activeProviders.filter { it.hasKey(this) }.toSet()
            StoryApiDiagnostics.inspect(order(), enabled, configured, approved()).forEach { item ->
                val description = when (item.state) {
                    StoryApiDiagnostics.State.READY -> "พร้อมสำหรับการจำลองสำรอง"
                    StoryApiDiagnostics.State.MISSING_KEY -> "ยังไม่มี API Key"
                    StoryApiDiagnostics.State.DISABLED -> "ปิดใช้งานในตั้งค่า API"
                    StoryApiDiagnostics.State.NOT_APPROVED_FOR_FALLBACK -> "ยังไม่ได้อนุญาตจำลองสำรอง"
                }
                report.addView(text("${item.provider.label} — $description • ผลล่าสุด: ${StoryProvider.lastTest(this, item.provider)}", 14f))
            }
        }

        fun runProbe(targets: List<StoryProvider>) {
            if (!probing.compareAndSet(false, true)) return
            liveStatus.text = "กำลังตรวจสอบ ${targets.size} ผู้ให้บริการ • อาจใช้โควตา"
            probeExecutor.execute {
                val messages = mutableListOf<String>()
                try {
                    targets.forEach { provider ->
                        if (!provider.hasKey(this)) {
                            messages.add("${provider.label}: ยังไม่มีคีย์ • ไม่ส่งคำขอ")
                        } else if (provider.id !in StoryProvider.allowedIds(this)) {
                            messages.add("${provider.label}: ปิดใช้งาน • ไม่ส่งคำขอ")
                        } else {
                            val started = System.nanoTime()
                            val outcome = try {
                                val client = StoryClientFactory.create(
                                    provider, provider.key(this), provider.model(this),
                                    cancelled = { false }, automaticRetry = false,
                                    context = if (provider == StoryProvider.GEMINI) this else null
                                )
                                StoryApiProbe.check(client)
                                StoryProvider.recordTest(this, provider, true)
                                val millis = (System.nanoTime() - started) / 1_000_000
                                "ผ่าน • ${millis} ms"
                            } catch (e: Exception) {
                                val safeReason = StoryApiProbe.error(e)
                                StoryProvider.recordTest(this, provider, false, safeReason)
                                "ไม่ผ่าน • $safeReason"
                            }
                            messages.add("${provider.label}: $outcome")
                        }
                        mainHandler.post { if (!isFinishing && !isDestroyed) liveStatus.text = messages.joinToString("\n") }
                    }
                } finally {
                    probing.set(false)
                    mainHandler.post { if (!isFinishing && !isDestroyed) refresh() }
                }
            }
        }
        fun simulate(status: Int) {
            val enabled = StoryProvider.activeProviders.filter { it.id in StoryProvider.allowedIds(this) }.toSet()
            val configured = StoryProvider.activeProviders.filter { it.hasKey(this) }.toSet()
            val next = StoryApiDiagnostics.simulateFallback(
                StoryProvider.selected(this), enabled, configured, approved(),
                status, order = order()
            )
            simulation.text = if (next == null)
                "HTTP $status: ไม่สลับ API (ไม่มีตัวสำรองที่ผ่านเงื่อนไข หรือรหัสข้อผิดพลาดไม่อนุญาต)"
            else "HTTP $status: จำลองเลือก ${next.label} เป็นตัวสำรอง • ไม่ได้เรียก API จริง"
        }
        simulationActions.addView(Button(this).apply {
            text = "จำลอง HTTP 429 (จำกัดคำขอ)"
            setOnClickListener { simulate(429) }
        })
        simulationActions.addView(Button(this).apply {
            text = "จำลอง HTTP 401 (ต้องไม่สลับ)"
            setOnClickListener { simulate(401) }
        })
        simulationActions.addView(Button(this).apply {
            text = "จำลอง HTTP 503 (บริการไม่พร้อม)"
            setOnClickListener { simulate(503) }
        })

        StoryProvider.activeProviders.forEach { provider ->
            root.addView(Button(this).apply {
                text = "ทดสอบออนไลน์: ${provider.label}"
                val ready = provider.hasKey(this@ApiTestCenterActivity) &&
                    provider.id in StoryProvider.allowedIds(this@ApiTestCenterActivity)
                isEnabled = ready
                if (ready) {
                    backgroundTintList = android.content.res.ColorStateList.valueOf(gold)
                    setTextColor(navy)
                } else {
                    text = "ตั้งค่า API ก่อนทดสอบ: ${provider.label}"
                }
                setOnClickListener {
                    android.app.AlertDialog.Builder(this@ApiTestCenterActivity)
                        .setTitle("ยืนยันการทดสอบ ${provider.label}")
                        .setMessage("จะส่งคำขอออนไลน์จริง 1 ครั้งไปยัง ${provider.label} ซึ่งอาจใช้โควตา API โดยไม่ลองซ้ำอัตโนมัติ")
                        .setNegativeButton("ยกเลิก", null)
                        .setPositiveButton("ทดสอบ") { _, _ -> runProbe(listOf(provider)) }
                        .show()
                }
            })
        }
        root.addView(Button(this).apply {
            text = "ทดสอบออนไลน์ทั้งหมด (อาจใช้โควตา 4 รายการ)"
            setOnClickListener {
                android.app.AlertDialog.Builder(this@ApiTestCenterActivity)
                    .setTitle("ยืนยันการใช้โควตา API")
                    .setMessage("จะส่งคำขอทดสอบจริงไปยัง API ที่เปิดใช้งานและมีคีย์ สูงสุด 4 ผู้ให้บริการ โดยไม่ลองซ้ำอัตโนมัติ")
                    .setNegativeButton("ยกเลิก", null)
                    .setPositiveButton("เริ่มทดสอบ") { _, _ -> runProbe(StoryProvider.activeProviders) }
                    .show()
            }
        })
        root.addView(Button(this).apply {
            text = "ตรวจสอบสถานะใหม่ (ออฟไลน์)"
            setOnClickListener { refresh() }
        })
        refresh()
        setContentView(ScrollView(this).apply {
            addView(root)
            setBackgroundColor(navy)
            clipToPadding = true
            ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        })
    }
}
