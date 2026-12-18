package com.pearparinya.automovie

import android.content.Intent
import android.content.ClipData
import androidx.core.content.FileProvider
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.*
import android.view.Gravity
import android.view.View
import android.content.res.ColorStateList
import android.graphics.PorterDuff
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal fun presenterSourceIdentity(selection: String, presenterId: String): String = when(selection) {
    "original" -> presenterId
    "black" -> "PIA_BLACK_OUTFIT"
    else -> selection
}

internal fun buildChatShareIntent(text: String, uris: ArrayList<Uri>): Intent =
    Intent(if (uris.size <= 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
        type = if (uris.isEmpty()) "text/plain" else {
            val extensions = uris.map { it.lastPathSegment?.substringAfterLast('.')?.lowercase() }.distinct()
            when (extensions.singleOrNull()) { "jpg", "jpeg" -> "image/jpeg"; "png" -> "image/png"; "webp" -> "image/webp"; else -> "image/*" }
        }
        putExtra(Intent.EXTRA_TEXT,text)
        putExtra(Intent.EXTRA_SUBJECT,"คำสั่งจาก DIRECTOR X")
        putExtra(Intent.EXTRA_TITLE,"DIRECTOR X")
        clipData = ClipData.newPlainText("คำสั่ง DIRECTOR X",text).apply {
            uris.forEach { addItem(ClipData.Item(it)) }
        }
        if (uris.isNotEmpty()) {
            if (uris.size == 1) putExtra(Intent.EXTRA_STREAM,uris[0])
            else putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        // Keep ChatGPT in its own Android task. Without NEW_TASK, some Android
        // launchers place the ChatGPT screen inside DIRECTOR X's Recents card,
        // so selecting DIRECTOR X only reopens ChatGPT.
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

/** Mixed document and image transfer; the receiving AI still controls submission and execution. */
internal fun buildStoryPackageIntent(text: String, uris: ArrayList<Uri>): Intent {
    require(uris.size == 4) { "ต้องมีไฟล์คำสั่งและ MASTER 3 ภาพ" }
    return Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type="*/*"
        putExtra(Intent.EXTRA_TEXT,text)
        putExtra(Intent.EXTRA_SUBJECT,"DIRECTOR X • เขียนบทและส่งกลับ story.json")
        putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris)
        clipData=ClipData.newPlainText("คำสั่งวางบท",text).apply { uris.forEach { addItem(ClipData.Item(it)) } }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

/** Carry the instruction as an actual attachment when Gemini ignores EXTRA_TEXT. */
internal fun buildGeminiPackageIntent(text: String, command: Uri, images: ArrayList<Uri>, imagesFirst: Boolean = false): Intent {
    require(images.isNotEmpty() && images.size<=9) { "ต้องมี MASTER 1–9 ภาพพร้อมไฟล์คำสั่ง" }
    val files=if(imagesFirst) ArrayList(images).apply { add(command) } else arrayListOf(command).apply { addAll(images) }
    return Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type="*/*"
        putExtra(Intent.EXTRA_TEXT,text)
        putExtra(Intent.EXTRA_SUBJECT,"สร้างภาพตามไฟล์ READ_FIRST_IMAGE_COMMAND.txt พร้อม MASTER ที่แนบ")
        putParcelableArrayListExtra(Intent.EXTRA_STREAM,files)
        clipData=ClipData.newPlainText("คำสั่งและ MASTER",text).apply { files.forEach { addItem(ClipData.Item(it)) } }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

internal const val GEMINI_IMAGE_REQUEST = "สร้างและแสดงภาพจริง 1 ภาพตามรายละเอียดต่อไปนี้ ใช้ภาพตัวละครที่แนบตามลำดับ จับคู่ภาพแรกกับตัวละครแรก โดยไม่อิงชื่อไฟล์ รักษาข้อความบนปกตามคำสั่ง หากเป็นภาพฉากให้ทำตามข้อกำหนดของฉาก ไม่ต้องสรุปคำสั่ง ไม่ต้องเขียนโค้ด XML หากสร้างภาพไม่ได้ให้แจ้งสาเหตุ"

internal fun geminiImageMessage(command: String, twoCovers: Boolean = false): String = (if(twoCovers) GEMINI_IMAGE_REQUEST.replace("1 ภาพ","2 ภาพแยกไฟล์") else GEMINI_IMAGE_REQUEST)+"\n\n"+command

internal fun imageProviderOptions(preferred: String): List<String> = listOf("ChatGPT", "Gemini").let { options ->
    if (preferred in options) listOf(preferred) + options.filter { it != preferred } else options
}

internal fun buildGeminiImageShareIntent(text: String, images: ArrayList<Uri>, imagesFirst: Boolean = false): Intent {
    require(images.isNotEmpty() && images.size<=9) { "ต้องมีภาพอ้างอิง 1–9 ภาพ" }
    return Intent(if(images.size==1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
        type="image/*"
        putExtra(Intent.EXTRA_TEXT,text)
        if(images.size==1) putExtra(Intent.EXTRA_STREAM,images[0]) else putParcelableArrayListExtra(Intent.EXTRA_STREAM,images)
        clipData=if(imagesFirst) ClipData("ภาพอ้างอิงและคำสั่ง", arrayOf("image/*", "text/plain"), ClipData.Item(images[0])).apply { images.drop(1).forEach { addItem(ClipData.Item(it)) }; addItem(ClipData.Item(text)) } else ClipData("คำสั่งและภาพอ้างอิง", arrayOf("image/*", "text/plain"), ClipData.Item(text, null, null, images[0])).apply { images.drop(1).forEach { addItem(ClipData.Item(it)) } }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

internal fun neutralIdentityGuide(source: String, aspect: String): String =
    ImagePromptPolicy.identity(source) + "\n" + ImagePromptPolicy.style(aspect) + " ไม่มีข้อความหรือลายน้ำ หากสร้างไม่ได้ให้แจ้งตามจริง"

/** Whole-story workspace. Legacy preferences and character masters stay untouched. */
class StudioActivity : AppCompatActivity() {
    @Volatile private var standTestResponse: ((com.pearparinya.automovie.stand.StandPersistentEpisode, JSONObject) -> JSONObject)? = null
    internal fun installStandTestResponse(response: ((com.pearparinya.automovie.stand.StandPersistentEpisode, JSONObject) -> JSONObject)?) {
        check((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
        standTestResponse = response
    }

    private var wardrobePreviewResult: ((Uri) -> Unit)?=null
    private val wardrobePreviewPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val callback=wardrobePreviewResult
        wardrobePreviewResult=null
        if(uri!=null) callback?.invoke(uri)
    }

    private val storyUiHandler=android.os.Handler(android.os.Looper.getMainLooper())
    private var geminiStatusView: TextView?=null
    private var geminiProgressView: ProgressBar?=null
    private var miniStoryBar: RainbowStoryProgress?=null
    private var miniStoryPercent: TextView?=null
    private var miniStoryTime: TextView?=null
    private var geminiLiveDialog: TextView?=null
    private var pendingStoryBar:RainbowStoryProgress?=null
    private var pendingStoryPercent:TextView?=null
    private fun reconcilePendingKotlinProject() {
        val id=prefs.getString("pending_kotlin_project",null) ?: return
        val valid=Regex("[a-zA-Z0-9-]+").matches(id)
        val target=if(valid) File(base,id) else null
        val status=target?.let { runCatching { GeminiStoryFiles.read(File(it,"gemini_job/status.json")) }.getOrNull() }
        val state=status?.optString("state")
        if(state=="complete" && target!=null) {
            // The service writes complete before releasing its worker and project lock.
            // Keep the pending pointer until cleanup finishes; the existing poll will retry.
            if(GeminiStoryService.running) return
            val story=runCatching { GeminiStoryFiles.read(File(target,"story.json")) }.getOrNull()
            if(story?.optJSONArray("episodes")?.length()?.let { it>0 } == true) {
                val edit=prefs.edit().putString("project",id).remove("pending_kotlin_project").remove("pending_kotlin_draft").remove("pending_kotlin_started")
                prefs.getString("pending_kotlin_draft",null)?.let { edit.remove(it) }
                if(edit.commit()) {
                    closePendingStoryWindow(); render()
                    val spec=runCatching { GeminiStoryFiles.read(File(target,"gemini_job/spec.json")) }.getOrNull()
                    if(spec?.optBoolean("intelligent_hybrid")==true) {
                        root.post {
                            if(pendingStoryWindowActive && root.isAttachedToWindow && !isFinishing && !isDestroyed && project.name==id && !GeminiStoryService.running) {
                                plan?.let { continueFlowOneTap(it) }
                            }
                        }
                    }
                }
                return
            }
        }
        if(GeminiStoryService.running && GeminiStoryService.projectId==id) return
        val started=prefs.getLong("pending_kotlin_started",0L)
        val age=System.currentTimeMillis()-started
        val waiting=valid && target?.let { File(it,"gemini_job/spec.json").isFile }==true &&
            state !in setOf("failed","paused","complete") && started>0L && age in 0L..120000L
        if(waiting) return
        if(valid && target?.let { File(it,"gemini_job/spec.json").isFile }==true && state!="complete") return
        if(prefs.edit().remove("pending_kotlin_project").remove("pending_kotlin_draft").remove("pending_kotlin_started").commit())
            { closePendingStoryWindow(); showMenuNotice("งานสร้างบทใหม่ไม่สำเร็จ • "+(status?.optString("message")?.takeIf { it.isNotBlank() } ?: "ไม่พบผลการสร้างบทที่สมบูรณ์")+"\nเก็บเรื่องเดิมและข้อมูลร่างไว้แล้ว • กรุณาลองใหม่",null) }
    }
    private fun refreshPendingControls(dialog: AlertDialog, status: JSONObject?, alive: Boolean) {
        val age=System.currentTimeMillis()-prefs.getLong("pending_kotlin_started",0L)
        val state=status?.optString("state")
        val canResume=!GeminiStoryService.running && !alive && state!="complete" &&
            (state in setOf("paused","failed") || age>120000L)
        dialog.getButton(-1)?.apply { isEnabled=canResume; visibility=if(canResume) android.view.View.VISIBLE else android.view.View.GONE }
        dialog.getButton(-2)?.apply { isEnabled=alive; visibility=if(alive) android.view.View.VISIBLE else android.view.View.GONE }
    }
    private var pendingStoryPanel: AlertDialog? = null
    private var pendingStoryWindowActive=false
    private fun closePendingStoryWindow() {
        val dialog=pendingStoryPanel ?: return
        pendingStoryPanel=null
        geminiLiveDialog=null
        dialog.setOnDismissListener(null)
        if(::root.isInitialized) root.visibility=android.view.View.VISIBLE
        // WindowManager may already have removed the decor during configuration change.
        try { if(dialog.isShowing && dialog.window?.decorView?.isAttachedToWindow==true) dialog.dismiss() }
        catch(e: IllegalArgumentException) {
            if(e.message?.contains("not attached to window manager")!=true) throw e
        }
    }
    private fun showPendingStoryProgress() {
        if(!pendingStoryWindowActive || isFinishing || isDestroyed || !root.isAttachedToWindow) return
        if(pendingStoryPanel?.isShowing==true) return
        val panel=progressPanel()
        pendingStoryPercent=progressLine(panel,DirectorUiMetrics.CARD_TITLE)
        pendingStoryBar=RainbowStoryProgress(this).also { panel.addView(it,LinearLayout.LayoutParams(-1,dp(14))) }
        val live=progressLine(panel,14f).apply { text="HYBRID • กำลังเตรียมสร้างบทใหม่"; setTextIsSelectable(true) }
        geminiLiveDialog=live
        val dialog=AlertDialog.Builder(this).setTitle("กำลังสร้างบทใหม่")
            .setView(ScrollView(this).apply { addView(panel) }).setCancelable(false)
            .setPositiveButton("ทำต่อ",null).setNegativeButton("พักงาน",null).showDirector()
        dialog.getButton(-1).setOnClickListener {
            val id=prefs.getString("pending_kotlin_project",null) ?: return@setOnClickListener
            if(!Regex("[a-zA-Z0-9-]+").matches(id) || GeminiStoryService.running) return@setOnClickListener
            val folder=File(base,id)
            if(File(folder,"gemini_job/spec.json").isFile && startGeminiJob(folder)) prefs.edit().putLong("pending_kotlin_started",System.currentTimeMillis()).apply()
        }
        dialog.getButton(-2).setOnClickListener {
            val id=prefs.getString("pending_kotlin_project",null) ?: return@setOnClickListener
            if(GeminiStoryService.running && GeminiStoryService.projectId==id) startService(Intent(this,GeminiStoryService::class.java).setAction(GeminiStoryService.CANCEL).putExtra("project",id))
        }
        pendingStoryPanel=dialog
        val pendingId=prefs.getString("pending_kotlin_project",null)
        refreshPendingControls(dialog,pendingId?.let { readGeminiStatus(File(base,it)) },GeminiStoryService.running && GeminiStoryService.projectId==pendingId)
        val previousPage = root
        previousPage.visibility = android.view.View.INVISIBLE
        dialog.setOnDismissListener {
            previousPage.visibility = android.view.View.VISIBLE
            if(geminiLiveDialog===live) geminiLiveDialog=null
            if(pendingStoryPanel===dialog) { pendingStoryPanel=null; pendingStoryBar=null; pendingStoryPercent=null }
        }
    }
    private val storyPoll=object: Runnable { override fun run() {
        if(!isFinishing && !isDestroyed) {
            reconcilePendingKotlinProject()
            val pendingId=prefs.getString("pending_kotlin_project",null)
            if(pendingId!=null) showPendingStoryProgress()
            val progressId=pendingId ?: project.name
            val progressFolder=if(pendingId==null) project else File(base,pendingId)
            val status=readGeminiStatus(progressFolder)
            val alive=GeminiStoryService.running && GeminiStoryService.projectId==progressId
            geminiStatusView?.text="${MiniStoryProgress.provider(status)} • ${MiniStoryProgress.stage(status,alive)}"
            miniStoryBar?.show(MiniStoryProgress.percent(status),MiniStoryProgress.waiting(status) && alive)
            miniStoryPercent?.text="${MiniStoryProgress.percent(status)}%"
            miniStoryPercent?.setTextColor(if(status?.optString("state")=="complete") Color.rgb(105,225,165) else Color.rgb(255,194,76))
            miniStoryTime?.text=if(MiniStoryRecovery.needsAttention(status,alive))
                "⚠ ${MiniStoryRecovery.reason(status)} • แตะเพื่อแก้ไข" else
                "⏱ ${MiniStoryProgress.preciseElapsed(status)}\n${MiniStoryProgress.requests(status)}"
            geminiProgressView?.progress=status?.optInt("percent")?.coerceIn(0,100) ?: 0
            pendingStoryPanel?.let { refreshPendingControls(it,status,alive) }
            if(geminiLiveDialog!=null) {
                val percent=MiniStoryProgress.percent(status)
                pendingStoryPercent?.text="${MiniStoryProgress.stage(status,alive)} • $percent%"
                pendingStoryBar?.show(percent,MiniStoryProgress.waiting(status) && alive)
            }
            geminiLiveDialog?.text=geminiStatusText(status,true,progressFolder)+if(pendingId==null && status?.optString("state")=="running" && alive) "\n\nระบบจะทำต่อเองระหว่างรอ • กดหยุดเมื่อต้องการพักงาน" else ""
            if(plan==null && File(project,"story.json").isFile && !importing) render()
            storyUiHandler.postDelayed(this,1000)
        }
    } }
    private val characterMemory by lazy {
        CharacterMemoryStore(File(filesDir,"character_memory"), JSONObject(assets.open("character_profiles.json").bufferedReader().use { it.readText() }))
    }
    private val detailedImageProfiles get() = prefs.getBoolean("detailed_image_profiles",false)
    private fun promptProfile(id: String, source: File): String =
        if(detailedImageProfiles) characterMemory.brief(id,source) else ""
    private fun memoryId(person: JSONObject): String = FlowCast.id(person) ?: person.optString("master").ifBlank { person.optString("name") }
    private fun memoryBrief(person: JSONObject): String {
        val profile=characterMemory.read(memoryId(person),masterFor(person))
        return ((listOf("face","hair") + BodyReferencePolicy.fields.map { it.first }).map { profile.optString(it) } +
            if(person.has("accessories")) person.optString("accessories") else profile.optString("accessories"))
            .filter { it.isNotBlank() }.joinToString("; ")
    }
    private val base get() = File(filesDir, "studio").apply { mkdirs() }
    private val prefs get() = getSharedPreferences("studio", MODE_PRIVATE)
    private val project get() = File(base, prefs.getString("project", "draft")!!).apply { mkdirs() }
    private val pendingRecovery get() = File(filesDir, "pending_story_import")
    private var plan: JSONObject? = null
    private var importing = false
    private var activeProductionDialog: AlertDialog? = null
    @Volatile private var aiPromptDone=0
    @Volatile private var aiPromptTotal=0
    @Volatile private var aiPromptStart=0L
    @Volatile private var aiPromptKotlin="รอเริ่ม"
    @Volatile private var aiPromptApi="ยังไม่เรียก API"
    @Volatile private var imageBatchProject=""
    @Volatile private var imageFailures=0
    @Volatile private var aiPromptRunning=false
    @Volatile private var aiApiAttempts=0
    @Volatile private var aiApiSuccesses=0
    @Volatile private var aiApiTotal=0
    @Volatile private var aiApiProvider="ยังไม่เรียก API"
    @Volatile private var aiApiError=""
    private var pendingStoryShare: (() -> Unit)? = null
    private var pendingStorySummary = ""
    private var pendingReceipt: (() -> Unit)? = null
    private var exportEpisode: Int?
        get() = prefs.getInt("export_episode",0).takeIf { it>0 }
        set(value) { prefs.edit().putInt("export_episode",value ?: 0).apply() }
    private var backupMode: Boolean
        get() = prefs.getBoolean("backup_mode",false)
        set(value) { prefs.edit().putBoolean("backup_mode",value).apply() }
    private lateinit var updater: StudioUpdater
    private lateinit var root: LinearLayout
    private val navy = Color.rgb(9,9,15)
    private val gold = Color.rgb(245,212,154)
    private val electricBlue = Color.rgb(128,84,255)
    private val cyan = Color.rgb(0,229,255)
    private val ice = Color.rgb(247,248,252)
    private val muted = Color.rgb(165,174,192)
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun backdrop(top: Int, bottom: Int, border: Int? = null) = GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(top,bottom)).apply {
        cornerRadius = dp(16).toFloat()
        if (border != null) setStroke(dp(1),border)
    }
    private val menuColors = arrayOf(
        intArrayOf(Color.rgb(255,218,112),Color.rgb(255,177,58)),
        intArrayOf(Color.rgb(119,232,250),Color.rgb(63,184,235)),
        intArrayOf(Color.rgb(219,195,255),Color.rgb(176,143,244)),
        intArrayOf(Color.rgb(145,205,255),Color.rgb(93,156,244)),
        intArrayOf(Color.rgb(255,185,209),Color.rgb(245,139,175)))
    private fun menuIcon(index: Int) = listOf("🎭", "🎨", "📚", "🎬", "💡")[index % 5]
    private var pendingMenuBack: (() -> Unit)? = null
    private var pendingMenuScroll: Int = 0
    private var activeChoiceBack: (() -> Unit)? = null
    private fun takeMenuBack(): (() -> Unit)? {
        val back = pendingMenuBack
        pendingMenuBack = null
        return back
    }

    // All navigable dialogs use one cancellation route. Never restore a parent
    // from a detached window or override a caller's dismissal cleanup.
    private fun installDialogBackKey(dialog: AlertDialog, navigateBack: () -> Unit = { dialog.cancel() }) {
        dialog.setOnKeyListener { _, keyCode, event ->
            if (keyCode != android.view.KeyEvent.KEYCODE_BACK) false
            else {
                if (event.action == android.view.KeyEvent.ACTION_UP && !event.isCanceled && dialog.isShowing) navigateBack()
                true
            }
        }
        // ComponentDialog also receives dispatcher-based Back on modern Android.
        dialog.onBackPressedDispatcher.addCallback(object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (dialog.isShowing) navigateBack() }
        })
    }

    private fun bindDialogNavigation(dialog: AlertDialog, back: () -> Unit) {
        installDialogBackKey(dialog)
        var restored = false
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        dialog.setOnCancelListener {
            if (!restored) {
                restored = true
                handler.post {
                    if (!isFinishing && !isDestroyed) back()
                }
            }
        }
    }

    private fun AlertDialog.Builder.showNavigationDirector(back: (() -> Unit)? = takeMenuBack()): AlertDialog {
        val dialog = showDirector()
        if (back != null) {
            bindDialogNavigation(dialog, back)
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.apply {
                text = "◀ ย้อนกลับ"
                setOnClickListener { dialog.cancel() }
            }
        }
        return dialog
    }

    private fun AlertDialog.Builder.createNavigationDirector(): AlertDialog {
        val back = takeMenuBack()
        if (back != null) setNegativeButton("◀ ย้อนกลับ") { selected, _ -> selected.cancel() }
        val dialog = create()
        if (back != null) bindDialogNavigation(dialog, back)
        return dialog
    }
    private fun choiceMenu(title: String, choices: List<String>, cancel: String = "✖️ ยกเลิก",
        cancelable: Boolean = true, onCancel: (() -> Unit)? = null,
        imageDone: ((Int) -> Boolean)? = null, toggleImageDone: ((Int) -> Unit)? = null,
        doneLabel: String = "สร้างรูป",
        inlineImageProgress: (() -> Pair<Int,Int>)? = null,
        compactImageMenu: Boolean = false,
        recoveryDetails: String? = null,
        action: (Int) -> Unit) {
        val parentMenu = pendingMenuBack
        pendingMenuBack = null
        val restoredScroll = pendingMenuScroll
        pendingMenuScroll = 0
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16),dp(18),dp(16),dp(12))
            background = backdrop(Color.rgb(7,31,59),navy,Color.rgb(71,169,224))
        }
        if(compactImageMenu) {
            val lines=title.split("\n")
            lines.forEachIndexed { index, line ->
                panel.addView(TextView(this).apply {
                    text=line
                    textSize=if(index==0) DirectorUiMetrics.SECTION else if(line.startsWith("เรื่อง:") || line.startsWith("EP.")) DirectorUiMetrics.CARD_TITLE else DirectorUiMetrics.DESCRIPTION
                    setTextColor(if(index==0) gold else if(index==lines.lastIndex) Color.rgb(143,231,180) else ice)
                    setTypeface(null,if(index==0) Typeface.BOLD else Typeface.NORMAL)
                    
                    
                    setPadding(0,0,0,dp(if(index==lines.lastIndex) 7 else 2))
                })
            }
        } else {
        panel.addView(TextView(this).apply {
            val start=title.indexOf("สถานะ:")
            val decorated=android.text.SpannableString(title)
            if(start>=0) decorated.setSpan(
                android.text.style.ForegroundColorSpan(if(title.contains("สถานะ: ยืนยันชุดในบทแล้ว")) Color.rgb(129,225,167) else Color.rgb(255,196,104)),
                start,title.length,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text = decorated; textSize = DirectorUiMetrics.SECTION; setTextColor(gold); setTypeface(null,Typeface.BOLD)
            setPadding(0,0,0,dp(14))
        })
        if(choices.size>1) panel.addView(TextView(this).apply {
            text = if(title=="⚙️ ตั้งค่าและจัดการ AI") "จัดการผู้ให้บริการและตรวจสอบความพร้อมของระบบ" else "✦ เลือกเมนูเพื่อดำเนินการ • กดย้อนกลับได้ทุกเมื่อ"
            textSize = DirectorUiMetrics.STATUS; setTextColor(Color.rgb(187,200,221)); setPadding(0,0,0,dp(10))
        })
        }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            addView(list)
            isFillViewport = false
            isVerticalScrollBarEnabled = true
            isFocusableInTouchMode = true
            descendantFocusability = android.view.ViewGroup.FOCUS_BEFORE_DESCENDANTS
        }
        // Reserve space for the heading and back actions during the first measurement.
        panel.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        val dialog = AlertDialog.Builder(this).setView(panel).setCancelable(cancelable).create()
        if(recoveryDetails!=null || title=="ร่างรอตรวจ HYBRID") dialog.window?.setDimAmount(1f)
        if(recoveryDetails!=null) list.addView(TextView(this).apply {
            text=recoveryDetails
            textSize=DirectorUiMetrics.DESCRIPTION
            setTextColor(ice)
            setPadding(dp(8),dp(6),dp(8),dp(12))
        })
        val aiSettingsPicker = title == "เลือก AI" || title == "เลือกโมเดล"
        var explicitChoiceExit = false
        val liveImageMenuLabels=mutableListOf<TextView>()
        choices.forEachIndexed { index, value ->
            val flowTools=title=="เครื่องมือเพิ่มเติม • Flow"
            // A consistent cinematic palette across every shared submenu. Alternate
            // colors by position so category and scene menus are not all blue.
            val menuColors = arrayOf(
                intArrayOf(Color.rgb(8,112,164),Color.rgb(5,59,112),Color.rgb(66,206,246)),  // cyan
                intArrayOf(Color.rgb(156,89,22),Color.rgb(92,49,14),Color.rgb(255,198,77)), // gold
                intArrayOf(Color.rgb(104,55,164),Color.rgb(54,29,105),Color.rgb(201,151,255)), // violet
                intArrayOf(Color.rgb(159,48,101),Color.rgb(92,27,70),Color.rgb(255,136,193)), // rose
                intArrayOf(Color.rgb(11,118,105),Color.rgb(6,65,77),Color.rgb(75,224,199)), // teal
                intArrayOf(Color.rgb(163,69,46),Color.rgb(94,35,39),Color.rgb(255,154,106)) // coral
            )
            val palette=if(compactImageMenu && title.startsWith("🎥 คำสั่ง Flow")) when(index) {
                0 -> menuColors[0] // Kotlin: cyan
                1 -> menuColors[2] // Flow AI: violet
                2 -> menuColors[3] // Analyze: rose
                3 -> menuColors[4] // API: teal
                else -> menuColors[1] // Review: amber
            } else menuColors[MenuChoiceStyle.palette(title,value,index) % menuColors.size]
            val row=LinearLayout(this).apply {
                orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL
                minimumHeight=dp(if(compactImageMenu) 54 else if(flowTools) 76 else 72); setPadding(dp(12),dp(if(compactImageMenu) 6 else 10),dp(12),dp(if(compactImageMenu) 6 else 10))
                background=backdrop(palette[0],palette[1],palette[2]).apply { setStroke(dp(if(title=="โหมดสร้างเนื้อหา" && value.contains("✅ กำลังใช้งาน")) 3 else 2),if(title=="โหมดสร้างเนื้อหา" && value.contains("✅ กำลังใช้งาน")) gold else palette[2]) }
                layoutParams=LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(if(compactImageMenu) 7 else 10) }
                isClickable=true; isFocusable=true
                contentDescription="ตัวเลือก ${index+1}: $value"
                val attr=android.util.TypedValue()
                theme.resolveAttribute(android.R.attr.selectableItemBackground,attr,true)
                foreground=getDrawable(attr.resourceId)
                setOnClickListener {
                    if(index==0 && inlineImageProgress!=null && title.startsWith("สร้างภาพ •")) action(index)
                    else {
                        val position = scroll.scrollY
                        explicitChoiceExit = true
                        dialog.dismiss()
                        pendingMenuBack = {
                            pendingMenuBack = parentMenu
                            pendingMenuScroll = position
                            choiceMenu(title, choices, cancel, cancelable, onCancel, imageDone,
                                toggleImageDone, doneLabel, inlineImageProgress, compactImageMenu, recoveryDetails, action)
                        }
                        try { action(index) } finally { pendingMenuBack = null }
                    }
                }
            }
            row.addView(TextView(this).apply {
                text=(index+1).toString(); textSize=DirectorUiMetrics.PRIMARY; setTextColor(Color.WHITE)
                setTypeface(null,Typeface.BOLD); gravity=Gravity.CENTER
                background=backdrop(palette[2],palette[0])
                importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },LinearLayout.LayoutParams(dp(if(compactImageMenu) 32 else 38),dp(if(compactImageMenu) 32 else 38)).apply { marginEnd=dp(if(compactImageMenu) 8 else 12) })
            if((title=="AI เขียนบทและพัฒนาเรื่อง • ใช้อัตโนมัติ" && index<StoryProvider.activeProviders.size) || title=="หมวดช่อง • นายเปีย บ้านคลองขุด" || (title.contains("คำสั่ง") && title.contains("เลือกตอน") && value.contains("\n"))) {
                val parts=value.split("\n", limit=2)
                val labels=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
                labels.addView(TextView(this).apply { text=parts[0]; textSize=DirectorUiMetrics.CARD_TITLE; setTextColor(Color.WHITE); setTypeface(null,Typeface.BOLD); })
                labels.addView(TextView(this).apply {
                    text=parts.getOrElse(1) { "" }; setTextColor(Color.WHITE); textSize=DirectorUiMetrics.DESCRIPTION
                },LinearLayout.LayoutParams(-1,-2))
                row.addView(labels,LinearLayout.LayoutParams(0,-2,1f))
            } else {
                val choiceLabel=TextView(this).apply {
                    text=value; textSize=DirectorUiMetrics.MENU; setTextColor(Color.WHITE); setTypeface(null,Typeface.BOLD)
                    gravity=Gravity.CENTER_VERTICAL
                    importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                row.addView(choiceLabel,LinearLayout.LayoutParams(0,-2,1f))
                if(title.startsWith("สร้างภาพ •") && inlineImageProgress!=null && index>0)
                    liveImageMenuLabels.add(choiceLabel)
            }
            if (imageDone != null && toggleImageDone != null && index > 0) {
                val doneButton = TextView(this).apply {
                    textSize = DirectorUiMetrics.DESCRIPTION
                    setTextColor(Color.WHITE)
                    setTypeface(null, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    minHeight = dp(48)
                    setPadding(dp(10),dp(7),dp(10),dp(7))
                }
                fun refresh() {
                    val done = imageDone(index)
                    doneButton.text = if (done) "✅ ${doneLabel}เสร็จแล้ว • แตะเพื่อยกเลิก" else "💾 บันทึกว่าเสร็จแล้ว"
                    doneButton.background = if (done)
                        backdrop(Color.rgb(12,110,89),Color.rgb(7,70,67),Color.rgb(75,224,199))
                    else backdrop(Color.rgb(22,90,151),Color.rgb(11,52,102),Color.rgb(66,206,246))
                }
                refresh()
                doneButton.setOnClickListener {
                    val position = scroll.scrollY
                    dialog.dismiss()
                    pendingMenuBack = parentMenu
                    pendingMenuScroll = position
                    try { toggleImageDone(index) } finally {
                        pendingMenuBack = null
                        pendingMenuScroll = 0
                    }
                }
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(-1,-2)
                }
                (row.layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(2)
                card.addView(row)
                card.addView(doneButton, LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(12) })
                list.addView(card)
            } else list.addView(row)

            if(index==0 && inlineImageProgress!=null) {
                val label=TextView(this).apply { textSize=DirectorUiMetrics.DESCRIPTION; setTextColor(gold); setTypeface(null,Typeface.BOLD) }
                val bar=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; setPadding(0,dp(6),0,dp(12)) }
                val colors=intArrayOf(0xff00c77b.toInt(),0xff7fdb16.toInt(),0xffffd11a.toInt(),0xffff8a17.toInt(),0xffff3d62.toInt(),0xffed3ab6.toInt(),0xff9a5cf5.toInt(),0xff16b5ff.toInt())
                repeat(20) { n ->
                    bar.addView(android.view.View(this).apply {
                        background=GradientDrawable().apply { setColor(colors[n*colors.size/20]); cornerRadius=dp(3).toFloat() }
                    },LinearLayout.LayoutParams(0,dp(10),1f).apply { marginEnd=dp(2) })
                }
                list.addView(label)
                list.addView(bar)
                val aiStatus=TextView(this).apply { textSize=DirectorUiMetrics.STATUS; setTextColor(Color.rgb(187,200,221)); setPadding(0,0,0,dp(8)) }
                if(title.startsWith("สร้างภาพ •")) list.addView(aiStatus)
                fun refreshProgress() {
                    val (done,total)=inlineImageProgress()
                    val elapsed=if(aiPromptStart==0L) 0 else (((imageDisplay?.ended?.takeIf { it>=0 } ?: android.os.SystemClock.elapsedRealtime())-aiPromptStart)/1000).coerceAtLeast(0)
                    val pct=if(aiPromptTotal==0) 0 else aiPromptDone*100/aiPromptTotal
                    aiStatus.text="คำสั่ง AI $aiPromptDone/$aiPromptTotal • $pct% • "+("%02d:%02d".format(elapsed/60,elapsed%60))+
                        "\nKotlin: $aiPromptKotlin • API: $aiPromptApi"
                    if(title.startsWith("สร้างภาพ •")) {
                        val unlocked=total>0 && done==total
                        liveImageMenuLabels.forEach { menuLabel ->
                            val original=menuLabel.text.toString().removePrefix("🔒 ").removePrefix("🔓 ")
                            menuLabel.text=(if(unlocked) "🔓 " else "🔒 ")+original
                        }
                    }
                    val count=total.coerceAtLeast(0)
                    val complete=done.coerceIn(0,count)
                    val percent=if(count==0) 0 else complete*100/count
                    label.text=if(title.startsWith("สร้างภาพ •")) "🌈 AI Prompt $complete/$count • $percent%" else "🌈 ภาพเสร็จ $complete/$count • $percent%"+if(count>0 && complete==count) " ✅" else ""
                    repeat(bar.childCount) { n -> bar.getChildAt(n).alpha=if((n+1)*100<=percent*20) 1f else 0.2f }
                }
                refreshProgress()
                val handler=android.os.Handler(android.os.Looper.getMainLooper())
                val updater=object: Runnable {
                    override fun run() {
                        if(!dialog.isShowing) return
                        refreshProgress()
                        handler.postDelayed(this,800)
                    }
                }
                dialog.setOnShowListener { handler.post(updater) }
                dialog.setOnDismissListener { handler.removeCallbacks(updater) }
            }
        }
        if(title=="8. ภาพโพสต์และแคปชั่น") list.addView(TextView(this).apply {
            text=SocialIntelligence(this@StudioActivity).status().replace("HYBRID",creativeMode); textSize=DirectorUiMetrics.STATUS; gravity=Gravity.CENTER; setTextColor(Color.rgb(143,231,180)); setPadding(0,dp(8),0,dp(12))
        })
        if (choices.isEmpty()) list.addView(TextView(this).apply {
            text = "📭 ยังไม่มีรายการ"; textSize = DirectorUiMetrics.CARD_TITLE; setTextColor(ice); setPadding(0,dp(12),0,dp(12))
        })
        var backRestored = false
        fun restoreParentMenu() {
            if (backRestored) return
            backRestored = true
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (!isFinishing && !isDestroyed) {
                    // Restore the captured parent, including its own parent and scroll state.
                    // Cancellation does not modify the selected provider or model.
                    if (parentMenu != null) parentMenu.invoke() else onCancel?.invoke()
                }
            }
        }
        fun goBack() {
            if (!dialog.isShowing || explicitChoiceExit) return
            // Route explicit and system Back through the same cancellation path.
            dialog.cancel()
            restoreParentMenu()
        }
        panel.addView(TextView(this).apply {
            text = if (parentMenu != null && onCancel == null) "◀ ย้อนกลับ" else cancel
            textSize = DirectorUiMetrics.CARD_TITLE; setTextColor(ice); gravity = Gravity.CENTER
            minHeight = dp(48); background = backdrop(Color.rgb(23,75,114),Color.rgb(11,43,81),Color.rgb(75,170,222))
            isFocusable = true; setOnClickListener { goBack() }
        })
        if (parentMenu != null && onCancel == null && cancelable) {
            panel.addView(TextView(this).apply {
                text = "⌂ หน้าหลัก"; textSize = DirectorUiMetrics.CARD_TITLE; setTextColor(gold); gravity = Gravity.CENTER
                minHeight = dp(48); isFocusable = true
                background = backdrop(Color.rgb(18,38,65),navy,Color.rgb(181,131,53))
                layoutParams = LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(8) }
                setOnClickListener { explicitChoiceExit = true; dialog.dismiss(); render() }
            })
        }
        dialog.setOnCancelListener { restoreParentMenu() }
        if (cancelable) installDialogBackKey(dialog, ::goBack)
        // Activity-level fallback if platform Back is delivered during dialog focus transfer.
        if(aiSettingsPicker) activeChoiceBack = { if(dialog.isShowing && !explicitChoiceExit) goBack() else if(!explicitChoiceExit) restoreParentMenu() }
        if (aiSettingsPicker) {
            // Fallback for a platform-driven dismissal; restoration is idempotent.
            dialog.setOnDismissListener {
                activeChoiceBack = null
                if (!explicitChoiceExit) restoreParentMenu()
            }
        }
        // Avoid initial child focus moving the viewport after restoring its saved offset.
        if (restoredScroll > 0) {
            scroll.isFocusableInTouchMode = true
            scroll.descendantFocusability = android.view.ViewGroup.FOCUS_BEFORE_DESCENDANTS
        }
        dialog.show()
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        val visibleFrame = android.graphics.Rect()
        window.decorView.getWindowVisibleDisplayFrame(visibleFrame)
        val availableHeight = visibleFrame.height().takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        val maximum = (availableHeight * 0.85f).toInt()
        val width = resources.displayMetrics.widthPixels - dp(24)
        // Measure natural content once, then constrain the dialog; the weighted
        // scroll viewport receives only the remaining height, even on API 35.
        val widthSpec = android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY)
        val naturalSpec = android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED)
        scroll.layoutParams = LinearLayout.LayoutParams(-1,-2)
        panel.measure(widthSpec,naturalSpec)
        val desiredHeight = panel.measuredHeight.coerceAtMost(maximum)
        scroll.layoutParams = LinearLayout.LayoutParams(-1,0,1f)
        dialog.window?.setLayout(width,desiredHeight)
        scroll.requestFocus()
        // Fresh menus already start at zero. Never install a delayed reset that
        // could override a user's first swipe or accessibility reveal.
        if (restoredScroll == 0) return
        // Window resizing is asynchronous. A posted scroll alone can run before
        // the weighted viewport is laid out, clamping the restored offset to zero.
        val restoreOnLayout = object : android.view.View.OnLayoutChangeListener {
            override fun onLayoutChange(v: android.view.View, left: Int, top: Int, right: Int, bottom: Int,
                oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int) {
                if (!dialog.isShowing || bottom <= top || scroll.isLayoutRequested ||
                    list.isLayoutRequested || list.height <= 0) return
                scroll.removeOnLayoutChangeListener(this)
                scroll.scrollTo(0,restoredScroll)
            }
        }
        scroll.addOnLayoutChangeListener(restoreOnLayout)
        // Also cover the case where the final layout already completed.
        scroll.post {
            if (dialog.isShowing && !scroll.isLayoutRequested && !list.isLayoutRequested &&
                scroll.height > 0 && list.height > 0) {
                scroll.removeOnLayoutChangeListener(restoreOnLayout)
                scroll.scrollTo(0,restoredScroll)
            }
        }
    }
    private val legacyCategories = listOf(
        "The Broken Vows | บันทึกรอยร้าวชีวิตคู่",
        "Sweet Revenge | เกมรักซ่อนลวง บทเรียนรสแซ่บ",
        "Family Secrets | ความลับใต้ชายคา...ที่ไม่มีใครกล้าพูด",
        "Twisted Truth | พล็อตหักมุม...ความจริงใต้เตียง",
        "Healing Hearts | ซ่อมรักหลังบ้าน ซีรีส์ฮีลใจ")
    private val categories = ChannelCatalog.allCategories.map { it.label }
    private var masterSlot: String?
        get() = prefs.getString("master_slot", null)
        set(value) { prefs.edit().putString("master_slot", value).apply() }
    private val masterPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val slot = masterSlot
        if (uri != null && slot in listOf("gawin", "rinlada", "mind")) {
            try {
                val folder = File(filesDir, "character_masters").apply { mkdirs() }
                val temporary = File(folder, "$slot.tmp")
                contentResolver.openInputStream(uri)!!.use { input -> temporary.outputStream().use { input.copyTo(it) } }
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(temporary.path, bounds)
                require(bounds.outWidth > 0 && bounds.outHeight > 0) { "ไฟล์นี้ไม่ใช่ภาพที่อ่านได้" }
                val previous=File(folder,"$slot.master"); if(previous.exists()) previous.copyTo(File(folder,"$slot.previous"),overwrite=true)
                require(temporary.renameTo(previous)) { "บันทึกภาพไม่ได้" }
                notice("บันทึกภาพแล้ว เปิดเมนูตรวจภาพ MASTER เพื่อเทียบกับต้นฉบับก่อนใช้งาน")
            } catch (e: Exception) { notice("รับภาพไม่สำเร็จ: ${e.message}") }
        }
        masterSlot = null
    }
    // Body references are not actor identities. New actors are registered only after image review.
    private val bodyTemplateFiles=listOf("body_01.png")
    private val actorCatalogFile get() = File(filesDir,"actor_catalog_v2.json")
    private fun actorCatalog(): JSONArray = if(!actorCatalogFile.exists()) JSONArray() else JSONObject(actorCatalogFile.readText()).getJSONArray("records")
    private fun fantasyCatalog(): JSONArray = JSONObject(assets.open("fantasy_masters/catalog.json").bufferedReader().use { it.readText() }).getJSONArray("records")
    // Include the bundled legacy references and user-created actors without changing either catalog.
    private fun castingCatalog(): JSONArray = castingCatalog(false)
    private fun castingCatalog(includeHidden: Boolean): JSONArray {
        val legacy=JSONObject(assets.open("master_library/catalog.json").bufferedReader().use { it.readText() }).getJSONArray("records")
        val custom=actorCatalog()
        val result=JSONArray()
        val ids=mutableSetOf<String>()
        for (rows in listOf(legacy,custom,fantasyCatalog())) for (i in 0 until rows.length()) {
            val row=JSONObject(rows.getJSONObject(i).toString())
            require(ids.add(row.getString("id"))) { "รหัส MASTER ซ้ำในคลัง: ${row.getString("id")}" }
            if(includeHidden || row.getString("id") !in hiddenPiaMasters()) result.put(row)
        }
        return result
    }
    private val piaActorId = "CHAR_1999999999"
    // Only the นายเปีย channel uses this preference. Other channels retain normal casting.
    private val piaChannelMasterKey = "pia_channel_master_lock_v1"
    private var piaStoryMasterOverride: String? = null
        private val piaHiddenMasterKey = "pia_hidden_master_keys_v1"
    private fun hiddenPiaMasters(): Set<String> = prefs.getStringSet(piaHiddenMasterKey,emptySet()).orEmpty().toSet()
    private fun managePiaMasters(trash: Boolean = false) {
        val all=piaMasterChoices(true).filter { it.second.isFile }
        val hidden=hiddenPiaMasters()
        val active=prefs.getString(piaChannelMasterKey,"original")
        val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(12),dp(8),dp(12),dp(8)); setBackgroundColor(navy) }
        val selected=mutableSetOf<String>()
        val count=TextView(this).apply { setTextColor(Color.WHITE); text="เลือก 0 รายการ" }
        panel.addView(count)
        val visible = all.filter { (key, _) -> (key in hidden) == trash }
        if (visible.isEmpty()) panel.addView(TextView(this).apply { text = "ไม่มีรายการ"; setTextColor(Color.WHITE) })
        visible.forEach { (key,file) ->
            val row=LinearLayout(this).apply { orientation=0; gravity=Gravity.CENTER_VERTICAL }
            row.addView(ImageView(this).apply { setImageBitmap(castingThumbnail(file)); scaleType=ImageView.ScaleType.FIT_CENTER },LinearLayout.LayoutParams(dp(85),dp(110)))
            row.addView(CheckBox(this).apply {
                text=piaMasterLabel(key)+(if(key in hidden) " • ถังขยะ" else if(key==active) " • กำลังใช้งาน" else "")
                setTextColor(Color.WHITE)
                setOnCheckedChangeListener { _,checked -> if(checked) selected.add(key) else selected.remove(key); count.text="เลือก ${selected.size} รายการ" }
            },LinearLayout.LayoutParams(0,-2,1f))
            panel.addView(row)
        }
        val dialog=AlertDialog.Builder(this).setTitle(if (trash) "ถังขยะ MASTER นายเปีย" else "จัดการ MASTER นายเปีย").setView(ScrollView(this).apply { addView(panel) }).setNegativeButton("ย้อนกลับ",null).create()
        if (!trash) panel.addView(Button(this).apply {
            text="ลบรายการที่เลือก"; backgroundTintList=ColorStateList.valueOf(Color.rgb(170,45,55))
            setOnClickListener {
                val remove=selected-hidden
                val remaining=all.filter { it.first !in hidden && it.first !in remove }
                if(remove.isEmpty() || remaining.isEmpty() || active in remove && remaining.size!=1) {
                    notice("เลือกภาพที่จะลบ และเก็บ MASTER อย่างน้อยหนึ่งภาพ • หากลบภาพที่ใช้งาน ให้เลือกตัวแทนก่อน")
                } else AlertDialog.Builder(this@StudioActivity).setTitle("ยืนยันนำออกจากคลัง")
                    .setMessage(remove.joinToString("\n") { piaMasterLabel(it) })
                    .setPositiveButton("ยืนยันลบ") { _,_ ->
                        val edit=prefs.edit().putStringSet(piaHiddenMasterKey,hidden+remove)
                        if(active in remove || remaining.size==1) edit.putString(piaChannelMasterKey,remaining.first().first)
                        if(edit.commit()) { piaStoryMasterOverride=null; dialog.dismiss(); managePiaMasters() }
                    }.setNegativeButton("ยกเลิก",null).show()
            }
        })
        if (trash) panel.addView(Button(this).apply { text="กู้คืนรายการที่เลือก"; setOnClickListener {
            if(prefs.edit().putStringSet(piaHiddenMasterKey,hiddenPiaMasters()-selected).commit()) { dialog.dismiss(); managePiaMasters(true) }
        } })
        panel.addView(Button(this).apply {
            text = if (trash) "กลับรายการที่ใช้งาน" else "เปิดถังขยะ MASTER นายเปีย"
            setOnClickListener { dialog.dismiss(); managePiaMasters(!trash) }
        })
        dialog.show()
    }
    private fun piaMasterLabel(key: String): String = when(key) {
        "original" -> (shortCatalogLabel(piaActorId) ?: piaActorId)+" • นายเปีย บ้านคลองขุด"
        "black" -> (shortCatalogLabel("PIA_BLACK_OUTFIT") ?: "PIA_BLACK_OUTFIT")+" • นายเปีย • ชุดดำ 3 มุมมอง"
        else -> {
            val records=actorCatalog()
            val row=(0 until records.length()).map { records.getJSONObject(it) }.firstOrNull { it.optString("id")==key }
            (shortCatalogLabel(key) ?: key)+" • "+(row?.optString("display_name") ?: "นายเปีย")
        }
    }
private fun piaMasterChoices(includeHidden: Boolean = false): List<Pair<String,File>> {
        val original=if(piaIdentityFile.isFile) piaIdentityFile else File(filesDir,"pia_presenter_master.png").also { target ->
            if(!target.isFile) assets.open("pia_outfits/01.png").use { input -> target.outputStream().use { input.copyTo(it) } }
        }
        val black=presenterOutfitFile(piaActorId,13).also { target ->
            // H003 is the existing user-managed outfit image; never fabricate or overwrite it.
        }
        val result=mutableListOf("original" to original,"black" to black)
        val records=actorCatalog()
        for(i in 0 until records.length()) {
            val row=records.getJSONObject(i)
            if(row.optString("display_name")=="นายเปีย บ้านคลองขุด") {
                val source=File(filesDir,"actor_master_v2/"+row.optString("file"))
                if(source.isFile && MasterLibrary.digest(source.readBytes())==row.optString("sha256"))
                    result.add(row.getString("id") to source)
            }
        }
        return if(includeHidden) result else result.filter { it.first !in hiddenPiaMasters() }
    }
    private fun piaSelectedMaster(): File {
        val choices=piaMasterChoices()
        val wanted=piaStoryMasterOverride ?: prefs.getString(piaChannelMasterKey,"original").orEmpty()
        return choices.firstOrNull { it.first==wanted && it.second.isFile }?.second
            ?: error("MASTER ที่ล็อกไว้ไม่พร้อมใช้งาน กรุณาเปิดตั้งค่า MASTER ประจำช่องและเลือกใหม่")
    }
    private fun piaMasterSettings(onStoryOnly: (() -> Unit)? = null) {
        runCatching {
            installPiaDefaults()
            val choices=piaMasterChoices()
            val selectedKey=piaStoryMasterOverride?.takeIf { onStoryOnly!=null }
                ?: prefs.getString(piaChannelMasterKey,"original").orEmpty()
            val grid=LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL
                setPadding(dp(14),dp(12),dp(14),dp(12))
                setBackgroundColor(Color.rgb(8,24,45))
            }
            val dialog=AlertDialog.Builder(this).setTitle("🎭 ตั้งค่า MASTER ประจำช่อง • นายเปีย")
                .setView(ScrollView(this).apply { addView(grid) })
                .setNegativeButton("ยกเลิก",null).showNavigationDirector()
            if(onStoryOnly==null) grid.addView(Button(this).apply { text="จัดการ / ลบ MASTER"; setOnClickListener { dialog.dismiss(); managePiaMasters() } })
            var row: LinearLayout?=null
            choices.forEachIndexed { index, (key,file) ->
                if(index%2==0) {
                    row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
                    grid.addView(row)
                }
                val ready=file.isFile && runCatching {
                    val info=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
                    android.graphics.BitmapFactory.decodeFile(file.absolutePath,info)
                    info.outWidth>0 && info.outHeight>0
                }.getOrDefault(false)
                val active=key==selectedKey
                val label=piaMasterLabel(key)
                val accent=when { !ready -> Color.rgb(75,79,88); active -> Color.rgb(232,181,74); else -> Color.rgb(23,75,114) }
                val ink=if(active && ready) Color.rgb(10,33,61) else Color.WHITE
                val card=LinearLayout(this).apply {
                    orientation=LinearLayout.VERTICAL
                    setPadding(dp(5),dp(6),dp(5),dp(6))
                    background=android.graphics.drawable.GradientDrawable().apply {
                        setColor(Color.rgb(12,38,69)); cornerRadius=dp(10).toFloat()
                        setStroke(dp(if(active && ready) 3 else 1),accent)
                    }
                }
                row?.addView(card,LinearLayout.LayoutParams(0,-2,1f).apply {
                    setMargins(dp(4),dp(5),dp(4),dp(5))
                })
                if(ready) card.addView(ImageView(this).apply {
                    setImageBitmap(castingThumbnail(file))
                    scaleType=ImageView.ScaleType.FIT_CENTER
                    layoutParams=LinearLayout.LayoutParams(-1,dp(155))
                    contentDescription=label
                    setOnClickListener { fullImage(file,label) }
                }) else card.addView(TextView(this).apply {
                    text="ไม่พบไฟล์ MASTER"; setTextColor(Color.LTGRAY)
                    gravity=Gravity.CENTER; minHeight=dp(155)
                })
                card.addView(Button(this).apply {
                    text=when {
                        !ready -> "ไม่พร้อมใช้งาน • $label"
                        active -> "✓ กำลังใช้งาน • $label"
                        else -> "เลือกใช้งาน • $label"
                    }
                    textSize=DirectorUiMetrics.STATUS
                    isAllCaps=false
                    setTextColor(ink)
                    backgroundTintList=android.content.res.ColorStateList.valueOf(accent)
                    isEnabled=ready
                    setOnClickListener {
                        if(onStoryOnly==null) {
                            if(prefs.edit().putString(piaChannelMasterKey,key).commit()) {
                                piaStoryMasterOverride=null
                                dialog.dismiss()
                                piaMasterSettings()
                            } else notice("บันทึก MASTER ไม่สำเร็จ")
                        } else {
                            piaStoryMasterOverride=key
                            dialog.dismiss()
                            onStoryOnly()
                        }
                    }
                })
            }
        }.onFailure { notice("ตั้งค่า MASTER ไม่สำเร็จ: ${it.message}") }
    }
    private val piaIdentityFile get() = File(filesDir,"pia_identity_master.image")
    private val piaIdentityPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) runCatching {
            val bytes=contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("เปิดภาพไม่ได้")
            val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
            android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
            require(bounds.outWidth>0 && bounds.outHeight>0) { "ไฟล์ไม่ใช่ภาพที่อ่านได้" }
            val pending=File(filesDir,"pia_identity_master.pending")
            try { pending.writeBytes(bytes); check(pending.renameTo(piaIdentityFile)) { "บันทึก MASTER ไม่สำเร็จ" } } finally { pending.delete() }
            notice("บันทึก MASTER นายเปียแล้ว • เปิดหน้าสร้างเรื่องใหม่เพื่อตรวจภาพและเลือกกรอบใบหน้าอีกครั้ง")
        }.onFailure { notice("บันทึก MASTER ไม่สำเร็จ: ${it.message}") }
    }
    private fun piaCatalog(includeAllTypes: Boolean = false): JSONArray = piaCatalog(includeAllTypes,false)
    private fun piaCatalog(includeAllTypes: Boolean, includeHidden: Boolean): JSONArray {
        val migrationPrefs=getSharedPreferences("pia_master_updates", MODE_PRIVATE)
        if(!migrationPrefs.getBoolean("identity_431",false)) {
            val bytes=assets.open("pia_identity_431.png").use { it.readBytes() }
            PiaMasterUpdate.install(piaIdentityFile,bytes)
            check(migrationPrefs.edit().putBoolean("identity_431",true).commit()) { "บันทึกสถานะ MASTER ไม่สำเร็จ" }
        }
        val catalog=castingCatalog(includeHidden)
        require((0 until catalog.length()).none { catalog.getJSONObject(it).optString("id")==piaActorId }) { "รหัสตัวละครนายเปียซ้ำ" }
        val bytes=piaSelectedMaster().readBytes()
        val row=JSONObject().put("id",piaActorId).put("display_name","นายเปีย บ้านคลองขุด")
            .put("file","PIA_PRESENTER.png").put("sha256",MasterLibrary.digest(bytes))
            .put("character_age",35).put("age_basis","fictional_casting_placeholder_not_real_age")
            .put("character_gender","man").put("casting_description","Use the attached original MASTER for this presenter identity.")
        val choices = CastingSelection.withPresenter(row, catalog)
        if (includeAllTypes) return choices
        return JSONArray((0 until choices.length()).map { choices.getJSONObject(it) }
            .filter { it.optString("character_type") in setOf("", "human") })
    }
    private fun installPiaDefaults() {
        for(slot in 1..13) {
            val target=presenterOutfitFile(piaActorId,slot)
            if(!target.exists()) {
                target.parentFile!!.mkdirs()
                val tmp=File(target.parentFile,"$slot.default.pending")
                try {
                    assets.open(if(slot==13) "pia_outfits/13.webp" else "pia_outfits/%02d.png".format(slot)).use { input -> tmp.outputStream().use { output -> input.copyTo(output) } }
                    check(tmp.renameTo(target)) { "ติดตั้งภาพชุดนายเปียไม่สำเร็จ" }
                } finally { tmp.delete() }
            }
        }
    }
    private fun standCastingId(id: String): String = AutoCast.standCastingId(id)
    private fun standCastingCatalog(baseCatalog: JSONArray): JSONArray {
        val result=JSONArray(baseCatalog.toString())
        val store=com.pearparinya.automovie.stand.StandMasterStore(filesDir,com.pearparinya.automovie.stand.VerifiedStandMasters.records)
        com.pearparinya.automovie.stand.StandCatalog.all.forEach { stand ->
            val source=store.verifiedFile(stand.id)
            if(source!=null) {
                val profile=com.pearparinya.automovie.stand.StandCombatCatalog.profile(stand.id)
                val castingId=standCastingId(stand.id)
                if(castingId in hiddenPiaMasters()) return@forEach
                require((0 until result.length()).none { result.getJSONObject(it).optString("id")==castingId }) { "รหัส MASTER ซ้ำ: $castingId" }
                result.put(JSONObject().put("id",castingId).put("stand_id",stand.id).put("display_name",stand.name)
                    .put("file",stand.id+".master").put("sha256",MasterLibrary.digest(source.readBytes()))
                    .put("source_type","stand_master").put("character_type","creature")
                    .put("casting_description","Stand entity, not a human owner. Ability: "+profile.ability+"; weakness: "+profile.weakness))
            }
        }
        return result
    }
    private fun castingSource(row: JSONObject): File {
        if(row.optString("source_type")=="stand_master") {
            val store=com.pearparinya.automovie.stand.StandMasterStore(filesDir,com.pearparinya.automovie.stand.VerifiedStandMasters.records)
            val source=requireNotNull(store.verifiedFile(row.optString("stand_id").ifBlank { row.getString("id") })) { "MASTER สแตนด์ไม่ผ่าน SHA-256" }
            require(MasterLibrary.digest(source.readBytes())==row.getString("sha256"))
            return source
        }
        if(row.optString("source_type")=="fantasy_bundle") {
            val filename=row.getString("file")
            require(filename.matches(Regex("FANTASY_[0-9]{2}[.]png"))) { "ชื่อไฟล์ MASTER ไม่ถูกต้อง" }
            val bytes=assets.open("fantasy_masters/$filename").use { it.readBytes() }
            require(MasterLibrary.digest(bytes)==row.getString("sha256")) { "ภาพ MASTER ไม่ตรงกับทะเบียน" }
            val target=File(filesDir,"fantasy_masters/$filename")
            if(!target.isFile || MasterLibrary.digest(target.readBytes())!=row.getString("sha256")) {
                target.parentFile!!.mkdirs()
                val temp=File(target.parentFile,target.name+".pending")
                try { temp.writeBytes(bytes); check(temp.renameTo(target)) { "บันทึก MASTER ไม่สำเร็จ" } } finally { temp.delete() }
            }
            return target
        }
        if(row.getString("id")==piaActorId) {
            val selected=piaSelectedMaster()
            require(MasterLibrary.digest(selected.readBytes())==row.getString("sha256")) { "MASTER นายเปียเปลี่ยนระหว่างเลือก กรุณาเปิดหน้าสร้างเรื่องใหม่" }
            return selected
        }
        val entry=masterLibrary.entries().firstOrNull { it.id==row.getString("id") }
        return if(entry!=null) masterLibrary.source(entry) else File(filesDir,"actor_master_v2/"+row.getString("file"))
    }
    private fun bodyTemplateFile(index: Int): File {
        val target=File(cacheDir,"body_template_sources/${bodyTemplateFiles[index]}")
        target.parentFile!!.mkdirs()
        assets.open("body_templates/"+bodyTemplateFiles[index]).use { input -> target.outputStream().use { input.copyTo(it) } }
        return target
    }
    private val actorImagePicker=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val pending=prefs.getString("new_actor_pending",null)
        if(uri!=null && pending!=null) runCatching {
            val person=JSONObject(pending)
            val input=contentResolver.openInputStream(uri) ?: error("เปิดภาพไม่ได้")
            val bytes=input.use { it.readBytes() }
            val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
            android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
            require(bounds.outWidth>0 && bounds.outHeight>0) { "ไฟล์ไม่ใช่ภาพ" }
            val extension=when(bounds.outMimeType) { "image/jpeg" -> "jpg"; "image/webp" -> "webp"; "image/png" -> "png"; else -> error("รองรับภาพ PNG, JPG หรือ WebP") }
            val records=actorCatalog()
            require((0 until records.length()).none { records.getJSONObject(it).getString("id")==person.getString("id") }) { "รหัส MASTER ซ้ำ" }
            require(person.getString("display_name")=="นายเปีย บ้านคลองขุด" || (0 until records.length()).none { records.getJSONObject(it).getString("display_name")==person.getString("display_name") }) { "ชื่อนี้มีในคลังแล้ว" }
            val fileName=person.getString("id") + "." + extension
            val dir=File(filesDir,"actor_master_v2").apply { mkdirs() }
            val target=File(dir,fileName)
            require(!target.exists()) { "รหัสตัวละครซ้ำ กรุณาเริ่มใหม่" }
            val temp=File(dir,fileName+".pending")
            try {
                temp.writeBytes(bytes)
                person.put("file",fileName).put("original_filename",fileName).put("sha256",MasterLibrary.digest(bytes)).put("age_basis","user_assigned")
                records.put(person)
                check(temp.renameTo(target)) { "บันทึกภาพไม่ได้" }
                try {
                    val catalogTemp=File(filesDir,"actor_catalog_v2.pending")
                    catalogTemp.writeText(JSONObject().put("records",records).toString(2))
                    check(catalogTemp.renameTo(actorCatalogFile)) { "บันทึกทะเบียนไม่ได้" }
                } catch(e: Exception) { target.delete(); throw e }
            } finally { temp.delete() }
            prefs.edit().remove("new_actor_pending").apply()
        }.onSuccess { notice("บันทึก MASTER ตัวละครใหม่แล้ว • ตรวจภาพและข้อมูลในคลังได้") }.onFailure { notice(it.message ?: "บันทึกตัวละครไม่ได้") }
    }
    // One private outfit image per person and outfit slot. Existing stories keep their own snapshot.
    private fun presenterOutfitFile(actorId: String, slot: Int): File {
        require(actorId.matches(Regex("[A-Za-z0-9_]+")) && slot in 1..13)
        return File(filesDir,"presenter_outfits/$actorId/$slot.image")
    }
    private val presenterOutfitPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val actor=prefs.getString("presenter_outfit_actor", "").orEmpty()
        val slot=prefs.getInt("presenter_outfit_slot",0)
        if(uri!=null) runCatching {
            val input=contentResolver.openInputStream(uri) ?: error("เปิดภาพไม่ได้")
            val bytes=input.use { it.readBytes() }
            require(bytes.size in 1..20_000_000) { "ภาพต้องมีขนาดไม่เกิน 20 MB" }
            val info=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
            android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,info)
            require(info.outWidth>0 && info.outHeight>0 && info.outMimeType in listOf("image/jpeg","image/png","image/webp")) { "กรุณาเลือกภาพ PNG, JPG หรือ WebP" }
            val target=presenterOutfitFile(actor,slot); target.parentFile!!.mkdirs()
            val tmp=File(target.parentFile,"$slot.pending")
            try { tmp.writeBytes(bytes); check(tmp.renameTo(target)) { "บันทึกภาพชุดไม่ได้" } } finally { tmp.delete() }
        }.onSuccess { notice("บันทึกภาพชุดกับตัวละครแล้ว • เลือกชุดนี้ตอนสร้างเรื่อง") }.onFailure { notice(it.message ?: "บันทึกภาพไม่ได้") }
        prefs.edit().remove("presenter_outfit_actor").remove("presenter_outfit_slot").apply()
    }
    private fun bodyTemplateMenu() {
        choiceMenu("แม่แบบรูปร่าง",listOf("แม่แบบ 1 • ผู้ชาย")) { index ->
            val file=runCatching { bodyTemplateFile(index) }.getOrElse { notice("เปิดแม่แบบไม่ได้"); return@choiceMenu }
            val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(8),dp(16),dp(8)) }
            panel.addView(ImageView(this).apply { setImageBitmap(previewBitmap(Uri.fromFile(file))); adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(240)) })
            val name=EditText(this).apply { hint="ชื่อนักแสดงใหม่ (ชื่อถาวร)"; panel.addView(this) }
            val age=EditText(this).apply { hint="อายุสมมติ 0–1,000 ปี"; inputType=android.text.InputType.TYPE_CLASS_NUMBER; panel.addView(this) }
            val face=EditText(this).apply { hint="ลักษณะใบหน้าและทรงผมใหม่ (ไทยหรืออังกฤษ)"; panel.addView(this) }
            val styling=EditText(this).apply { hint="สีผิวและเสื้อผ้า (ไทยหรืออังกฤษ)"; panel.addView(this) }
            panel.addView(TextView(this).apply { text="1. ส่งคำสั่งพร้อมแม่แบบไปสร้างใน ChatGPT\n2. ตรวจภาพจริง แล้วกลับมาเลือก นำเข้าภาพเพื่อบันทึก" })
            val dialog=AlertDialog.Builder(this).setTitle("สร้างตัวละครจากแม่แบบ ${index+1}").setView(ScrollView(this).apply { addView(panel) })
                .setPositiveButton("ส่งคำสั่งสร้างภาพ",null).setNeutralButton("นำเข้าภาพที่ตรวจแล้ว",null).setNegativeButton("ปิด",null).showNavigationDirector()
            fun profile(): JSONObject? {
                val n=name.text.toString().trim(); val years=age.text.toString().toIntOrNull(); val appearance=face.text.toString().trim()
                if(n.isEmpty() || years==null || !CharacterAge.valid(years) || appearance.isEmpty()) { notice("กรอกชื่อ อายุ 0–1,000 ปี และลักษณะใบหน้า/ทรงผม"); return null }
                if(n!="นายเปีย บ้านคลองขุด" && (0 until actorCatalog().length()).any { actorCatalog().getJSONObject(it).optString("display_name")==n }) { notice("ชื่อนี้มีในคลังแล้ว"); return null }
                val usedIds=(0 until castingCatalog().length()).map { castingCatalog().getJSONObject(it).getString("id") }.toSet() + piaActorId
                val id=generateSequence(0) { it+1 }.map { offset -> "CHAR_"+((System.currentTimeMillis()+offset)%2000000000L).toString() }.first { it !in usedIds }
                return JSONObject().put("id",id).put("display_name",n).put("character_age",years).put("character_gender",if(index==0) "man" else "woman").put("casting_description",appearance).put("body_template",index+1)
            }
            dialog.getButton(-1).setOnClickListener {
                val p=profile() ?: return@setOnClickListener
                val gender=p.getString("character_gender")
                val appearance=p.getString("casting_description")
                val style=styling.text.toString().trim().ifBlank { "natural skin tone and elegant opaque clothing" }
                val command=ImagePromptPolicy.threeViewCharacter("a fictional $gender character with assigned age ${p.getInt("character_age")} years, age-appropriate nonsexual portrayal and outfit; for supernatural age preserve the reference appearance, new face and hairstyle: $appearance, $style, body silhouette and proportions based on the attached reference image")
                shareImageCommand(command,listOf("BODY_TEMPLATE_${index+1}" to file),bodyOnly=true)
            }
            dialog.getButton(-3).setOnClickListener {
                val p=profile() ?: return@setOnClickListener
                prefs.edit().putString("new_actor_pending",p.toString()).apply()
                actorImagePicker.launch(arrayOf("image/*"))
            }
        }
    }
    private fun importMasterForCategory(category: String) {
        val types=when(category) {
            "มนุษย์" -> { importCharacterMaster(human=true); return }
            "สัตว์" -> setOf("animal")
            "อสูรและสัตว์ประหลาด" -> setOf("creature","demon")
            "เทพและผู้พิทักษ์" -> setOf("deity","knight")
            "ผี วิญญาณ และภูต" -> setOf("ghost","spirit","fairy")
            "ยังไม่ระบุประเภท" -> setOf("other")
            "สแตนด์และพลังพิเศษ" -> { standMasterMenu(); return }
            "อาวุธและอุปกรณ์" -> { importCustomPropMaster(); return }
            else -> null
        }
        importCharacterMaster(allowedTypes=types)
    }
    private fun importCharacterMaster(human: Boolean = false, allowedTypes: Set<String>? = null) {
        val labels=listOf("มนุษย์", "เด็ก", "เทพ / ผู้ใช้พลัง", "อัศวิน", "สัตว์", "อสูร", "อื่น ๆ", "ปีศาจ", "ผี", "วิญญาณ", "ภูต")
        val types=listOf("human", "child", "deity", "knight", "animal", "creature", "other", "demon", "ghost", "spirit", "fairy")
        val openForm: (Int) -> Unit = { index ->
            val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(8),dp(16),dp(8)) }
            val name=EditText(this).apply { hint="ชื่อตัวละคร"; panel.addView(this) }
            val age=EditText(this).apply { hint="อายุสมมติ 0–1,000 ปี (0 = ต่ำกว่า 1 ปี)"; inputType=android.text.InputType.TYPE_CLASS_NUMBER; panel.addView(this) }
            val description=EditText(this).apply { hint="ลักษณะหรือรายละเอียดเพิ่มเติม (ไม่บังคับ)"; panel.addView(this) }
            val gender=android.widget.Spinner(this).apply {
                adapter=android.widget.ArrayAdapter(this@StudioActivity,android.R.layout.simple_spinner_dropdown_item,listOf("ไม่ระบุเพศ", "ชาย", "หญิง"))
                panel.addView(this)
            }
            panel.addView(TextView(this).apply { text="เลือกภาพ MASTER ต้นฉบับ 1 ภาพที่มี 3 มุม แอปบันทึกภาพโดยไม่สร้างใบหน้าใหม่" })
            val dialog=AlertDialog.Builder(this).setTitle("นำเข้า MASTER • ${labels[index]}")
                .setView(panel).setPositiveButton("เลือกภาพ",null).setNegativeButton("ยกเลิก",null).showNavigationDirector()
            dialog.getButton(-1).setOnClickListener {
                val n=name.text.toString().trim(); val years=age.text.toString().toIntOrNull()
                if(n.isEmpty() || years==null || !CharacterAge.valid(years)) { notice("กรอกชื่อและอายุ 0–1,000 ปี"); return@setOnClickListener }
                if(types[index] in listOf("human", "child", "deity", "knight") && gender.selectedItemPosition==0) { notice("กรุณาเลือกเพศตัวละคร เพื่อกำหนดผู้พูดให้ถูกต้อง"); return@setOnClickListener }
                if((0 until actorCatalog().length()).any { actorCatalog().getJSONObject(it).optString("display_name")==n }) { notice("ชื่อนี้มีในคลังแล้ว"); return@setOnClickListener }
                val id="CHAR_"+(System.currentTimeMillis()%2000000000L).toString()
                val p=JSONObject().put("id",id).put("display_name",n).put("character_age",years)
                    .put("character_type",types[index]).put("casting_description",description.text.toString().trim())
                if(gender.selectedItemPosition>0) p.put("character_gender",if(gender.selectedItemPosition==1) "man" else "woman")
                prefs.edit().putString("new_actor_pending",p.toString()).apply()
                dialog.dismiss()
                actorImagePicker.launch(arrayOf("image/*"))
            }
        }
        if (human) openForm(0) else {
            val allowed=types.indices.filter { allowedTypes==null || types[it] in allowedTypes }
            if(allowed.size==1) openForm(allowed.first()) else choiceMenu("เลือกประเภทตัวละคร",allowed.map { labels[it] }) { openForm(allowed[it]) }
        }
    }
    private fun actorCatalogMenu() {
        runCatching {
            val records=actorCatalog()
            val channel=ChannelCatalog.currentChannel(plan?.optString("channel").orEmpty())
            val fantasy=ChannelFeaturePolicy.hasFantasyTools(channel)
            val pia=channel=="นายเปีย บ้านคลองขุด"
            val visible=(0 until records.length()).filter { i -> !pia || records.getJSONObject(i).optString("character_type") !in setOf("knight","deity","creature","demon","ghost","spirit","fairy") }
            val base=if(fantasy) 4 else 3
            val menus=listOf("📥 นำเข้า MASTER ที่มีอยู่","➕ สร้างตัวละครจากแม่แบบ","📚 ดู MASTER คลังเดิม") + if(fantasy) listOf("✨ ดู MASTER แฟนตาซีและภูตผี") else emptyList()
            chooseNamedCharacterGrid("คลังตัวละคร • ${channel.ifBlank { "ช่องไม่ระบุ" }}",menus.map { it to null }+visible.map { i -> records.getJSONObject(i).let { ("${it.getString("display_name")} • อายุ ${it.getInt("character_age")} ปี") to File(filesDir,"actor_master_v2/"+it.getString("file")) } }) { index ->
                if(index==0) importCharacterMaster() else if(index==1) bodyTemplateMenu() else if(index==2) libraryMenu() else if(fantasy && index==3) {
                    val fantasy=fantasyCatalog()
                    chooseNamedCharacterGrid("MASTER แฟนตาซี",(0 until fantasy.length()).map { i -> val entry=fantasy.getJSONObject(i); entry.getString("display_name") to runCatching { castingSource(entry) }.getOrNull() }) { selected ->
                        val row=fantasy.getJSONObject(selected)
                        runCatching { fullImage(castingSource(row),row.getString("display_name")) }.onFailure { notice(it.message ?: "เปิดภาพไม่ได้") }
                    }
                } else {
                    val actualIndex=visible[index-base]
                    val row=records.getJSONObject(actualIndex)
                    val file=File(filesDir,"actor_master_v2/"+row.getString("file"))
                    choiceMenu(row.getString("display_name"),listOf("ดู MASTER","กำหนดประเภทและเพศ","นำออกจากคลังเรื่องใหม่")) { action ->
                        if(action==0) { if(file.isFile) fullImage(file,row.getString("display_name")) else notice("ไม่พบภาพ MASTER") }
                        else if(action==1) {
                            val types=listOf("human", "animal", "creature", "demon", "ghost", "spirit", "fairy")
                            choiceMenu("เลือกประเภทตัวละคร",listOf("มนุษย์", "สัตว์", "อสูร", "ปีศาจ", "ผี", "วิญญาณ", "ภูต")) { selected ->
                                fun save(gender: String) {
                                    row.put("character_type",types[selected]).put("character_gender",gender)
                                    val temp=File(filesDir,"actor_catalog_v2.pending")
                                    temp.writeText(JSONObject().put("records",records).toString(2))
                                    if(temp.renameTo(actorCatalogFile)) notice("บันทึกประเภทและเพศแล้ว • ใช้กับเรื่องใหม่") else notice("บันทึกคลังไม่ได้")
                                }
                                if(selected==0) choiceMenu("เลือกเพศตัวละคร",listOf("ชาย", "หญิง")) { g -> save(if(g==0) "man" else "woman") } else save("")
                            }
                        }
                        else {
                            val rest=JSONArray(); for(i in 0 until records.length()) if(i!=actualIndex) rest.put(records.getJSONObject(i))
                            val temp=File(filesDir,"actor_catalog_v2.pending")
                            temp.writeText(JSONObject().put("records",rest).toString(2))
                            if(temp.renameTo(actorCatalogFile)) notice("นำออกจากคลังแล้ว • เรื่องที่สร้างไว้ยังใช้ภาพเดิม") else notice("บันทึกคลังไม่ได้")
                        }
                    }
                }
            }
        }.onFailure { notice("อ่านคลังไม่ได้: ${it.message}") }
    }
    private val masterLibrary by lazy { MasterLibrary(File(filesDir,"master_library")) { assets.open(it).use { stream -> stream.readBytes() } } }
    private var pendingStandMasterId: String? = null
    private val standMasterImporter by lazy {
        com.pearparinya.automovie.stand.StandMasterAndroidImport.forContext(this)
    }
    private val standMasterPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val id = pendingStandMasterId
        pendingStandMasterId = null
        if (uri != null && id != null) {
            Thread {
                val result = runCatching { standMasterImporter.importSelected(id, uri) }
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        notice(if (result.getOrDefault(false)) "นำเข้า MASTER $id สำเร็จ • SHA-256 ตรงกัน"
                            else "นำเข้า MASTER $id ไม่สำเร็จ • ตรวจสอบไฟล์ต้นฉบับ")
                    }
                }
            }.start()
        }
    }
    private fun standProjectMenu(channel: com.pearparinya.automovie.stand.StandChannel? = null) {
        val projectId = project.name
        val channels = com.pearparinya.automovie.stand.StandChannel.values()
        fun openChannel(chosen: com.pearparinya.automovie.stand.StandChannel) {
                val project = com.pearparinya.automovie.stand.StandProject(chosen, projectId)
                val settings = getSharedPreferences("stand_projects", MODE_PRIVATE)
                val key = "writing:" + project.channel.id + ":" + project.projectId
                settings.edit().putString(key, com.pearparinya.automovie.stand.StandWritingMode.values().first { it != com.pearparinya.automovie.stand.StandWritingMode.KOTLIN }.name).apply()
                standOwnerMenu(project)
        }
        if (channel != null) openChannel(channel)
        else AlertDialog.Builder(this).setTitle("หมวดหมู่สแตนด์")
            .setItems(channels.map { it.title }.toTypedArray()) { _, index -> openChannel(channels[index]) }
            .setNegativeButton("กลับ", null).showNavigationDirector()
    }
    private fun chooseStandEpisodeLocation(project: com.pearparinya.automovie.stand.StandProject,
        store: com.pearparinya.automovie.stand.StandOwnershipStore,
        proceed: (com.pearparinya.automovie.stand.StandWorldBuilder.CurrentLocation?, String?) -> Unit) {
        val archive = com.pearparinya.automovie.stand.StandUniverseArchive(getSharedPreferences("stand_projects", MODE_PRIVATE))
        val history = runCatching { archive.migrateLegacy(project, store.load(project)) }.getOrElse {
            notice("อ่านสถานที่ EP เดิมไม่สำเร็จ"); return
        }
        val previous = history.lastOrNull { it.currentLocation != null }?.currentLocation
        val locations = com.pearparinya.automovie.stand.StandWorldBuilder.geography.values.sortedBy { it.country }
        val labels = listOf(previous?.let { "คงสถานที่เดิม • " + it.city + ", " + it.country } ?: "ใช้เมืองประจำตัวละครหลัก") +
            locations.map { it.country + " • " + it.city }
        AlertDialog.Builder(this).setTitle("ประเทศและเมืองของ EP").setItems(labels.toTypedArray()) { _, index ->
            if (index == 0) proceed(previous, null)
            else {
                val selected = locations[index - 1]
                val destination = com.pearparinya.automovie.stand.StandWorldBuilder.CurrentLocation(selected.country, selected.city, selected.environment)
                if (previous == null || previous == destination) proceed(destination, null)
                else {
                    val reason = android.widget.EditText(this).apply { hint = "เหตุผลการเดินทางตามเนื้อเรื่อง" }
                    val dialog = AlertDialog.Builder(this).setTitle("เดินทางไป " + destination.city)
                        .setView(reason).setPositiveButton("ยืนยัน", null).setNegativeButton("ยกเลิก", null).showNavigationDirector()
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val value = reason.text.toString().trim()
                        if (value.isBlank()) reason.error = "กรุณาระบุเหตุผล"
                        else { dialog.dismiss(); proceed(destination, value) }
                    }
                }
            }
        }.setNegativeButton("ยกเลิก", null).showNavigationDirector()
    }
    private fun standOwnerMenu(project: com.pearparinya.automovie.stand.StandProject) {
        val store = com.pearparinya.automovie.stand.StandOwnershipStore(
            getSharedPreferences("stand_projects", MODE_PRIVATE))
        val state = runCatching { store.load(project) }.getOrElse {
            notice("อ่านข้อมูลเจ้าของสแตนด์ไม่สำเร็จ"); return
        }
        if (state.legacyReadOnly) {
            AlertDialog.Builder(this).setTitle("โครงการเดิม • อ่านอย่างเดียว")
                .setMessage(state.snapshot().entries.joinToString("\n") { it.key + " • " + it.value })
                .setNeutralButton("EP ที่บันทึกไว้") { _, _ -> standSavedEpisodes(project) }
                .setNegativeButton("กลับ", null).showNavigationDirector()
            return
        }
        val entries = com.pearparinya.automovie.stand.StandCatalog.all
        val settings = getSharedPreferences("stand_projects", MODE_PRIVATE)
        AlertDialog.Builder(this).setTitle(project.channel.title)
            .setPositiveButton("สร้างบท HYBRID") { _, _ -> standAiEpisode(project, store) }
            .setNeutralButton("EP ที่บันทึกไว้") { _, _ -> standSavedEpisodes(project) }
            .setItems((listOf("ลงทะเบียน MASTER เครื่องแต่งกาย") + entries.map { it.id + " • " + it.name + " • " +
                (state.ownerOf(it.id) ?: "ยังไม่กำหนดเจ้าของ") }).toTypedArray()) { _, index ->
                if (index == 0) { standCostumeImportMenu(); return@setItems }
                val entry = entries[index - 1]
                if (project.channel == com.pearparinya.automovie.stand.StandChannel.PIA &&
                    entry.id == com.pearparinya.automovie.stand.StandCatalog.SUPREME_ID) {
                    notice("ST-013 ล็อกเจ้าของ PIEROS"); return@setItems
                }
                val input = EditText(this).apply { hint = "รหัสเจ้าของ"; setText(state.ownerOf(entry.id).orEmpty()) }
                AlertDialog.Builder(this).setTitle(entry.name).setView(input)
                    .setPositiveButton("บันทึก") { _, _ ->
                        val saved = runCatching {
                            val owner = input.text.toString().trim()
                            standHumanReferences(setOf(owner))
                            store.save(store.load(project).assign(entry.id, owner))
                        }
                        notice(if (saved.getOrDefault(false)) "บันทึกเจ้าของแล้ว" else "ไม่สามารถบันทึกเจ้าของ")
                        standOwnerMenu(project)
                    }.setNegativeButton("ยกเลิก") { _, _ -> standOwnerMenu(project) }.showNavigationDirector()
            }.setNegativeButton("กลับ", null).showNavigationDirector()
    }
    private val costumeMasterPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val settings = getSharedPreferences("stand_projects", MODE_PRIVATE)
        val owner = settings.getString("pending_costume_owner", null)
        settings.edit().remove("pending_costume_owner").commit()
        if (uri != null && owner != null) {
            val binding = com.pearparinya.automovie.stand.StandOwnershipRegistry.find(owner)
            if (binding != null) {
                val preview = ImageView(this).apply {
                    setImageBitmap(previewBitmap(uri)); adjustViewBounds = true
                }
                AlertDialog.Builder(this).setTitle(binding.alias + " • " + binding.costumeId)
                    .setMessage("ตรวจชุดเต็มตัวและรายละเอียดให้ถูกต้องก่อนอนุมัติ ภาพนี้จะเป็นชุดถาวร")
                    .setView(preview).setPositiveButton("อนุมัติภาพชุด") { _, _ ->
                        val result = runCatching {
                            val bytes = requireNotNull(contentResolver.openInputStream(uri)).use { it.readBytes() }
                            val hash = com.pearparinya.automovie.stand.StandMasterIntegrity.digest(bytes.inputStream())
                            val rows = org.json.JSONArray(settings.getString("approved_costume_records_v3", "[]"))
                            val records = (0 until rows.length()).map { rows.getJSONObject(it) }
                            val previous = records.singleOrNull { it.getString("costumeId") == binding.costumeId }
                            require(previous == null || (previous.getString("humanId") == owner && previous.getString("sha256") == hash)) {
                                "ต้องใช้ไฟล์ต้นฉบับของชุดที่อนุมัติแล้ว"
                            }
                            val record = com.pearparinya.automovie.stand.CostumeMasterRecord(owner, binding.costumeId, hash)
                            val existing = records.map { com.pearparinya.automovie.stand.CostumeMasterRecord(it.getString("humanId"), it.getString("costumeId"), it.getString("sha256")) }
                            val store = com.pearparinya.automovie.stand.CostumeMasterStore(filesDir, if (previous == null) existing + record else existing)
                            check(store.importOriginal(owner, binding.costumeId, bytes.inputStream()))
                            if (previous == null) rows.put(org.json.JSONObject().put("humanId", owner).put("costumeId", binding.costumeId).put("sha256", hash))
                            check(settings.edit().putString("approved_costume_records_v3", rows.toString()).commit())
                        }
                        notice(if (result.isSuccess) "ลงทะเบียนชุดสำเร็จ" else "ลงทะเบียนไม่สำเร็จ: " + result.exceptionOrNull()?.message)
                    }.setNegativeButton("ยกเลิก", null).showNavigationDirector()
            }
        }
    }
    private fun standCostumeImportMenu() {
        val entries = com.pearparinya.automovie.stand.StandOwnershipRegistry.all
        val missing = standCostumeStore().missing().toSet()
        AlertDialog.Builder(this).setTitle("MASTER เครื่องแต่งกาย")
            .setItems(entries.map { it.alias + " • " + it.costumeId + if (it.costumeId in missing) " • รอภาพ" else " • พร้อม" }.toTypedArray()) { _, index ->
                val entry = entries[index]
                if (entry.costumeId !in missing) notice("ชุดนี้ลงทะเบียนแล้ว")
                else {
                    getSharedPreferences("stand_projects", MODE_PRIVATE).edit().putString("pending_costume_owner", entry.humanId).commit()
                    costumeMasterPicker.launch(arrayOf("image/*"))
                }
            }.setNegativeButton("กลับ", null).showNavigationDirector()
    }
    private fun standCostumeStore(): com.pearparinya.automovie.stand.CostumeMasterStore {
        val records = org.json.JSONArray(getSharedPreferences("stand_projects", MODE_PRIVATE)
            .getString("approved_costume_records_v3", "[]"))
        return com.pearparinya.automovie.stand.CostumeMasterStore(filesDir, (0 until records.length()).map {
            val row = records.getJSONObject(it)
            com.pearparinya.automovie.stand.CostumeMasterRecord(row.getString("humanId"), row.getString("costumeId"), row.getString("sha256"))
        })
    }
    private fun standMediaFolder(project: com.pearparinya.automovie.stand.StandProject, episode: Int, scene: Int): File {
        val id = com.pearparinya.automovie.stand.StandMasterIntegrity.digest(project.projectId.byteInputStream())
        return File(filesDir, "stand_media/" + project.channel.id + "/" + id + "/EP" + episode + "/SC" + scene)
    }
    private val standMediaPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val path = prefs.getString("stand_pending_media",null)
        val kind = prefs.getString("stand_pending_kind",null)
        val stamp = prefs.getString("stand_pending_stamp",null)
        prefs.edit().remove("stand_pending_media").remove("stand_pending_kind").remove("stand_pending_stamp").apply()
        if (uri != null && path != null && kind in listOf("image","video")) {
            val folder = File(path)
            Thread {
                val result = runCatching {
                    requireNotNull(contentResolver.openInputStream(uri)).use { input ->
                        StandSceneMedia.importMedia(folder, requireNotNull(kind), stamp, input)
                    }
                }
                runOnUiThread { notice(if(result.isSuccess) "นำเข้าสำเร็จ • เปิดฉากเดิมเพื่อตรวจสอบ" else "นำเข้าไม่สำเร็จ: " + result.exceptionOrNull()?.message) }
            }.start()
        }
    }
    private fun standPickMedia(folder: File, kind: String, stamp: String? = null) {
        prefs.edit().putString("stand_pending_media",folder.path).putString("stand_pending_kind",kind)
            .putString("stand_pending_stamp",stamp).commit()
        standMediaPicker.launch(arrayOf(if(kind == "image") "image/*" else "video/mp4"))
    }
    private fun standReviewFrame(folder: File, request: com.pearparinya.automovie.stand.StandCinematicRequest, owners: Set<String>) {
        val humans = runCatching { standHumanReferences(owners) }.getOrElse { notice(it.message ?: "Human MASTER ไม่พร้อม"); return }
        val stamp = StandSceneMedia.stamp(folder,request,humans) ?: return notice("ยังไม่มีภาพหรือ MASTER ไม่ตรง")
        val panel = LinearLayout(this).apply { orientation = 1 }
        (listOf("START STATE" to File(folder,"frame.png")) + humans + request.references.map { it.binding.standId to it.file } + request.costumeReferences.map { it.costumeId to it.file }).forEach { (label,file) ->
            panel.addView(TextView(this).apply { text = label })
            panel.addView(ImageView(this).apply { setImageBitmap(previewBitmap(Uri.fromFile(file))); adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(220)) })
        }
        panel.addView(TextView(this).apply { text = "ตรวจใบหน้า ทรงผม หนวดเครา ชุดประจำตัว สีและลวดลาย STAND เกราะ และเจ้าของให้ตรงกับ MASTER ทุกภาพก่อนอนุมัติ" })
        AlertDialog.Builder(this).setTitle("ตรวจภาพและ MASTER ด้วยตนเอง").setView(ScrollView(this).apply { addView(panel) })
            .setPositiveButton("อนุมัติภาพ") { _, _ ->
                if (runCatching { StandSceneMedia.approve(folder,request,standHumanReferences(owners),stamp) }.getOrDefault(false)) notice("อนุมัติแล้ว")
                else notice("ภาพหรือ MASTER เปลี่ยน กรุณาตรวจใหม่")
            }.setNegativeButton("ไม่ผ่าน") { _, _ -> File(folder,"approved.txt").delete(); File(folder,"video_stamp.txt").delete() }.showNavigationDirector()
    }
    private fun standExportMovie(ownership: com.pearparinya.automovie.stand.StandOwnership,
        beats: List<com.pearparinya.automovie.stand.StandStoryBeat>, episode: Int) {
        val panel=progressPanel()
        val label=progressLine(panel,DirectorUiMetrics.DESCRIPTION).apply { text="ตรวจสอบและรวมคลิป MP4 • 0%" }
        val bar=RainbowStoryProgress(this).also { panel.addView(it,LinearLayout.LayoutParams(-1,dp(14))); it.show(0,true,cyan) }
        val progress=AlertDialog.Builder(this).setView(ScrollView(this).apply { addView(panel) }).setCancelable(false).showDirector()
        Thread {
            val result = runCatching {
                val records = com.pearparinya.automovie.stand.VerifiedStandMasters.records
                val masters = com.pearparinya.automovie.stand.StandMasterStore(filesDir,records)
                val clips = StandSceneMedia.requests(ownership, beats, records, masters, com.pearparinya.automovie.stand.StandUniverseArchive(getSharedPreferences("stand_projects", MODE_PRIVATE)).weaponStateBefore(ownership.project, episode), standCostumeStore(), com.pearparinya.automovie.stand.StandUniverseArchive(getSharedPreferences("stand_projects", MODE_PRIVATE)).history(ownership.project).firstOrNull { it.number == episode }?.currentLocation).map { (beat, request) ->
                    val folder = standMediaFolder(ownership.project,episode,beat.scene.number)
                    StandSceneMedia.verifiedClip(folder, request, standHumanReferences(beat.scene.presences.map { it.ownerId }.toSet()))
                }.toList()
                val job = File(filesDir,"stand_exports/"+UUID.randomUUID()).apply { mkdirs() }
                val output = File(job,"output.mp4")
                try {
                    EpisodeMedia.remux(clips,output,{ false }) { percent -> runOnUiThread { if(progress.isShowing) { val value=percent.coerceIn(0,99); label.text="รวมคลิป $value%"; bar.show(value,true,cyan) } } }
                    EpisodeMedia.inspect(output)
                    job
                } catch(e: Exception) { job.deleteRecursively(); throw e }
            }
            runOnUiThread {
                progress.dismiss()
                val job = result.getOrElse { notice("ส่งออกไม่สำเร็จ: " + it.message); return@runOnUiThread }
                prefs.edit().putString("movie_download_job",job.path).commit()
                movieDownloadPicker.launch("STAND_EP"+episode+".mp4")
            }
        }.start()
    }
    private fun standAvailableHumanOwners(): List<String> {
        val catalog = castingCatalog()
        return (0 until catalog.length()).map { catalog.getJSONObject(it) }
            .filter { it.optString("character_type") != "creature" && com.pearparinya.automovie.GenreCharacterNames.entries.containsKey(it.optString("id")) }
            .map { it.getString("id") }.distinct().sorted()
            .filter { runCatching { standHumanReferences(setOf(it)) }.isSuccess }
    }
    private fun standHumanReferences(owners: Set<String>): List<Pair<String,File>> {
        val catalog = castingCatalog()
        return owners.sorted().map { owner ->
            val file = if (owner == com.pearparinya.automovie.stand.StandCatalog.PIEROS) piaSelectedMaster()
            else {
                val row = (0 until catalog.length()).map { catalog.getJSONObject(it) }.firstOrNull {
                    it.optString("id") == owner ||
                        com.pearparinya.automovie.GenreCharacterNames.entries[it.optString("id")]?.alias == owner
                } ?: error("ไม่พบ Human MASTER ของ " + owner)
                castingSource(row)
            }
            require(file.isFile && file.length() > 0) { "Human MASTER ไม่พร้อม: " + owner }
            owner to file
        }
    }
    private fun standShareBoundImage(prompt: String, owners: Set<String>, stands: List<com.pearparinya.automovie.stand.StandOriginalReference>, costumes: List<com.pearparinya.automovie.stand.CostumeMasterStore.Reference>) {
        val humans = runCatching { standHumanReferences(owners) }.getOrElse { notice(it.message ?: "ตรวจ Human MASTER ไม่สำเร็จ"); return }
        val refs = humans + stands.map { it.binding.standId to it.file } + costumes.map { it.costumeId to it.file }
        val binding = humans.mapIndexed { i, pair -> "Human " + pair.first + " | attached image " + (i+1) + " | face, hair, beard and natural skin tone only; never copy MASTER clothing." } +
            stands.mapIndexed { i, ref -> "STAND " + ref.binding.standId + " | attached image " + (humans.size+i+1) + " | owner " + ref.binding.ownerId + " | preserve full original armor, anatomy and colors." }
        shareImageCommand(prompt + "\nREFERENCE BINDING:\n" + (binding + costumes.mapIndexed { i, ref -> "COSTUME " + ref.costumeId + " | owner " + ref.humanId + " | attached image " + (humans.size + stands.size + i + 1) + " | clothing only" }).joinToString("\n") + "\nNever mix identities. Keep each STAND beside its own owner.", refs,
            lockedMasterDigests = (runCatching { ReferenceSnapshot.capture(humans) }.getOrElse { notice(it.message ?: "ตรวจ Human MASTER ไม่สำเร็จ"); return }) + stands.associate { it.binding.standId to it.binding.masterSha256 } +
                costumes.associate { it.costumeId to it.sha256 })
    }
    @Volatile private var standPosterTestStores: Pair<com.pearparinya.automovie.stand.StandMasterStore, com.pearparinya.automovie.stand.CostumeMasterStore>? = null
    private var standPosterTestObserver: ((StandSceneMedia.CoverRequest) -> Unit)? = null
    @Volatile private var standPosterTestRecords: List<com.pearparinya.automovie.stand.StandMasterRecord>? = null
    internal fun installStandPosterTest(stores: Pair<com.pearparinya.automovie.stand.StandMasterStore, com.pearparinya.automovie.stand.CostumeMasterStore>, records: List<com.pearparinya.automovie.stand.StandMasterRecord> = com.pearparinya.automovie.stand.VerifiedStandMasters.records, observer: (StandSceneMedia.CoverRequest) -> Unit) {
        check((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
        standPosterTestRecords = records
        standPosterTestStores = stores
        standPosterTestObserver = observer
    }
    private var standSceneTestObserver: ((com.pearparinya.automovie.stand.StandCinematicRequest) -> Unit)? = null
    internal fun installStandSceneTest(observer: (com.pearparinya.automovie.stand.StandCinematicRequest) -> Unit) {
        check((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
        standSceneTestObserver = observer
    }
    private var standFlowTestObserver: ((String) -> Unit)? = null
    private var standFlowTestHumans: List<Pair<String, File>>? = null
    internal fun installStandFlowTest(humans: List<Pair<String, File>>, observer: (String) -> Unit) {
        check((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
        standFlowTestHumans = humans
        standFlowTestObserver = observer
    }
    private fun standScenePromptMenu(ownership: com.pearparinya.automovie.stand.StandOwnership,
        beats: List<com.pearparinya.automovie.stand.StandStoryBeat>, episode: Int) {
        AlertDialog.Builder(this).setTitle("ผลิตฉากสแตนด์ • EP " + episode)
            .setItems((listOf("สร้างโปสเตอร์ 9:16", "สร้างโปสเตอร์ 16:9") + beats.map { "ฉาก " + it.scene.number + " • " + it.narrative }).toTypedArray()) { _, index ->
                if (index < 2) {
                    Thread {
                        val result = runCatching {
                            val records = standPosterTestRecords ?: com.pearparinya.automovie.stand.VerifiedStandMasters.records
                            val masters = standPosterTestStores?.first ?: com.pearparinya.automovie.stand.StandMasterStore(filesDir, records)
                            val owners = beats.flatMap { it.scene.presences }.map { it.ownerId }.toSet()
                            val aspect = if (index == 0) com.pearparinya.automovie.stand.StandAspect.VERTICAL else com.pearparinya.automovie.stand.StandAspect.LANDSCAPE
                            val archive = com.pearparinya.automovie.stand.StandUniverseArchive(getSharedPreferences("stand_projects", MODE_PRIVATE))
                            val savedEpisode = archive.history(ownership.project).single { it.number == episode }
                            StandSceneMedia.episodeCover(archive, ownership, savedEpisode, owners, records, masters, aspect, standPosterTestStores?.second ?: standCostumeStore())
                        }
                        runOnUiThread {
                            val request = result.getOrElse { notice("สร้างโปสเตอร์ไม่สำเร็จ: " + it.message); return@runOnUiThread }
                            standPosterTestObserver?.let { it(request); return@runOnUiThread }
                            standShareBoundImage(request.prompt, beats.flatMap { it.scene.presences }.map { it.ownerId }.toSet(), request.references, request.costumeReferences)
                        }
                    }.start()
                    return@setItems
                }
                val beat = beats[index - 2]
                Thread {
                    val result = runCatching {
                        val records = standPosterTestRecords ?: com.pearparinya.automovie.stand.VerifiedStandMasters.records
                        val masters = standPosterTestStores?.first ?: com.pearparinya.automovie.stand.StandMasterStore(filesDir, records)
                        StandSceneMedia.requests(ownership, beats, records, masters, com.pearparinya.automovie.stand.StandUniverseArchive(getSharedPreferences("stand_projects", MODE_PRIVATE)).weaponStateBefore(ownership.project, episode), standPosterTestStores?.second ?: standCostumeStore(), com.pearparinya.automovie.stand.StandUniverseArchive(getSharedPreferences("stand_projects", MODE_PRIVATE)).history(ownership.project).firstOrNull { it.number == episode }?.currentLocation)
                            .first { (current, _) -> current.scene.number == beat.scene.number }.second
                    }
                    runOnUiThread {
                        val request = result.getOrElse { notice("สร้าง Prompt ไม่สำเร็จ: " + it.message); return@runOnUiThread }
                        AlertDialog.Builder(this).setTitle("EP " + episode + " • ฉาก " + beat.scene.number)
                            .setItems(arrayOf("ChatGPT • ภาพ START STATE", "นำเข้าภาพ", "ตรวจและอนุมัติภาพ", "Google Flow • วิดีโอ 8 วินาที", "นำเข้าวิดีโอ", "เล่นวิดีโอ")) { _, choice ->
                                val folder = standMediaFolder(ownership.project,episode,beat.scene.number)
                                val stamp = runCatching { StandSceneMedia.stamp(folder,request,standFlowTestHumans?.filter { it.first in beat.scene.presences.map { p -> p.ownerId } } ?: standHumanReferences(beat.scene.presences.map { it.ownerId }.toSet())) }.getOrNull()
                                val approved = StandSceneMedia.approved(folder,stamp)
                                when(choice) {
                                    0 -> { val observer = standSceneTestObserver; if (observer != null) observer(request) else standShareBoundImage(request.imagePrompt, beat.scene.presences.map { it.ownerId }.toSet(), request.references, request.costumeReferences) }
                                    1 -> standPickMedia(folder,"image")
                                    2 -> standReviewFrame(folder,request,beat.scene.presences.map { it.ownerId }.toSet())
                                    3 -> if(approved) { val observer = standFlowTestObserver; if (observer != null) observer(request.videoPrompt) else showFlowCode("GOOGLE FLOW",request.videoPrompt,"EP"+episode+"_SC"+beat.scene.number+"_FLOW.txt") } else notice("ต้องอนุมัติภาพก่อน")
                                    4 -> if(approved) standPickMedia(folder,"video",stamp) else notice("ต้องอนุมัติภาพก่อน")
                                    5 -> runCatching { StandSceneMedia.verifiedClip(folder, request, standHumanReferences(beat.scene.presences.map { it.ownerId }.toSet())) }
                                        .onSuccess { playMediaFile(it, "ฉาก " + beat.scene.number) }
                                        .onFailure { notice("คลิปยังไม่ผ่านการตรวจสอบของฉากนี้") }
                                }
                            }.setNegativeButton("กลับ") { _, _ -> standScenePromptMenu(ownership, beats, episode) }.showNavigationDirector()
                    }
                }.start()
            }
            .setNegativeButton("กลับ") { _, _ -> standOwnerMenu(ownership.project) }.showNavigationDirector()
    }
    private fun standSavedEpisodes(project: com.pearparinya.automovie.stand.StandProject) {
        val history = runCatching { com.pearparinya.automovie.stand.StandUniverseArchive(
            getSharedPreferences("stand_projects", MODE_PRIVATE)).history(project) }.getOrElse {
            notice("อ่าน EP ไม่สำเร็จ"); return
        }
        if (history.isEmpty()) { notice("ยังไม่มี EP"); return }
        AlertDialog.Builder(this).setTitle("EP ที่บันทึกไว้")
            .setItems(history.map { "EP " + it.number + " • " + it.beats.size + " ฉาก" }.toTypedArray()) { _, index ->
                val episode = history[index]
                val restored = com.pearparinya.automovie.stand.StandOwnership.restoreHistorical(project, episode.owners)
                val current = com.pearparinya.automovie.stand.StandOwnershipStore(getSharedPreferences("stand_projects", MODE_PRIVATE)).load(project)
                if (episode.beats.isEmpty() || restored.legacyReadOnly || current.legacyReadOnly) {
                    AlertDialog.Builder(this).setTitle("EP " + episode.number + " • อ่านอย่างเดียว")
                        .setMessage(episode.narrative).setPositiveButton("ตกลง", null).showNavigationDirector()
                } else standScenePromptMenu(restored, episode.beats, episode.number)
            }.setNegativeButton("กลับ") { _, _ -> standOwnerMenu(project) }.showNavigationDirector()
    }
    private fun standAiEpisode(project: com.pearparinya.automovie.stand.StandProject,
                               store: com.pearparinya.automovie.stand.StandOwnershipStore) {
        val providers = StoryProvider.eligible(this).filter { it.hasKey(this) }
        if (providers.isEmpty() && standTestResponse == null) { notice("กรุณาตั้งค่า API เขียนบทก่อน"); return }
        val archive = com.pearparinya.automovie.stand.StandUniverseArchive(getSharedPreferences("stand_projects", MODE_PRIVATE))
        val settings = getSharedPreferences("stand_projects", MODE_PRIVATE)
        val planKey = "series.plan:" + project.channel.id + ":" + project.projectId
        val existing = runCatching { archive.history(project) }.getOrElse { notice("อ่านประวัติ EP ไม่สำเร็จ"); return }
        val priorArc = existing.lastOrNull()?.arc
        val savedPlan = runCatching { JSONObject(settings.getString(planKey, "{}") ?: "{}") }.getOrElse {
            notice("อ่านแผนเรื่องไม่สำเร็จ"); return
        }
        val goal = EditText(this).apply { hint = "เป้าหมายหลัก"; setText(priorArc?.goal ?: savedPlan.optString("goal", "คลี่คลายความขัดแย้งหลักของจักรวาล")); isEnabled = priorArc == null }
        val count = EditText(this).apply { hint = "จำนวน EP"; inputType = android.text.InputType.TYPE_CLASS_NUMBER; setText((priorArc?.finalEpisode ?: savedPlan.optInt("count",maxOf(10,existing.size+5))).toString()); isEnabled = priorArc == null }
        val endings = com.pearparinya.automovie.stand.StandEnding.values()
        val ending = Spinner(this).apply {
            adapter = ArrayAdapter(this@StudioActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("จบด้วยความหวัง","โศกนาฏกรรม","สุขปนเศร้า","เปิดทางภาคต่อ"))
            setSelection(endings.indexOfFirst { it.name == savedPlan.optString("ending") }.coerceAtLeast(0))
            isEnabled = priorArc == null
        }
        val panel = LinearLayout(this).apply { orientation = 1; setPadding(dp(16),dp(8),dp(16),dp(8)); addView(goal); addView(count); addView(ending) }
        AlertDialog.Builder(this).setTitle("กำหนดแผนจักรวาลสแตนด์").setView(panel)
            .setPositiveButton("ดำเนินการ") { _, _ ->
                val n = count.text.toString().toIntOrNull()
                if (n == null || n < 5 || n <= existing.size || goal.text.isBlank()) {
                    notice("กรุณากำหนดเป้าหมายและจำนวน EP อย่างน้อย 5 และมากกว่าตอนที่บันทึกแล้ว")
                } else {
                    val series = com.pearparinya.automovie.stand.StandSeriesPlan(
                        com.pearparinya.automovie.stand.StandLongTermArc(goal.text.toString().trim(), n), endings[ending.selectedItemPosition])
                    if (settings.edit().putString(planKey, JSONObject().put("goal",series.arc.goal)
                            .put("count",n).put("ending",series.ending.name).toString()).commit())
                        standAiEpisodeWithPlan(project,store,series)
                    else notice("บันทึกแผนไม่สำเร็จ")
                }
            }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private fun standAiEpisodeWithPlan(project: com.pearparinya.automovie.stand.StandProject,
        store: com.pearparinya.automovie.stand.StandOwnershipStore,
        series: com.pearparinya.automovie.stand.StandSeriesPlan) {
        val providers = StoryProvider.eligible(this).filter { it.hasKey(this) }
        if (providers.isEmpty() && standTestResponse == null) { notice("กรุณาตั้งค่า API เขียนบทก่อน"); return }
        val archive = com.pearparinya.automovie.stand.StandUniverseArchive(getSharedPreferences("stand_projects", MODE_PRIVATE))
        val types = com.pearparinya.automovie.stand.StandStoryType.values()
        AlertDialog.Builder(this).setTitle("HYBRID • เลือกประเภทเรื่อง")
            .setItems(types.map { it.name }.toTypedArray()) { _, index ->
                chooseStandEpisodeLocation(project, store) { destination, travelReason ->
                val stopped = java.util.concurrent.atomic.AtomicBoolean(false)
                val active = java.util.concurrent.atomic.AtomicReference<StoryTextClient?>(null)
                val progress = AlertDialog.Builder(this).setMessage("กำลังเขียนบท HYBRID")
                    .setNegativeButton("หยุด", null).showNavigationDirector()
                progress.setOnDismissListener { stopped.set(true); active.get()?.cancel() }
                Thread {
                    val result = runCatching {
                        val initial = store.load(project)
                        val history = archive.migrateLegacy(project, initial)
                        val story = com.pearparinya.automovie.stand.StandStoryProduction.generate(initial, types[index], priorVitals = history.lastOrNull()?.vitals.orEmpty(), previousLocation = destination ?: history.lastOrNull { it.currentLocation != null }?.currentLocation)
                        val prior = history.lastOrNull()
                        val arc = prior?.arc ?: series.arc
                        check(arc == series.arc)
                        check(history.size < arc.finalEpisode)
                        val cast = story.episode.scenes.first().presences.map { it.ownerId }.distinct()
                        val relationships = com.pearparinya.automovie.stand.StandUniverseMemory.relationships(
                            story.ownership.snapshot(), prior?.relationships.orEmpty(), cast[0], cast[1], types[index])
                        val expected = com.pearparinya.automovie.stand.StandPersistentEpisode(history.size + 1,
                            "pending", story.ownership.snapshot(), story.vitals, relationships, arc, beats=story.beats, currentLocation=story.currentLocation, travelReason=travelReason)
                        val previousGoals = prior?.goals.orEmpty()
                        val previousPlots = prior?.plots.orEmpty()
                        val vitals = JSONObject()
                        expected.vitals.forEach { (id,v) -> vitals.put(id, JSONObject().put("health",v.health).put("energy",v.energy)) }
                        val prompt = com.pearparinya.automovie.stand.StandAiNarrative.prompt(story, history.map { it.narrative }) +
                            "\nReturn text plus exact episode, owners and vitals: " +
                            JSONObject().put("episode",expected.number).put("owners",JSONObject(expected.owners)).put("vitals",vitals)
                        val lockedLocation = requireNotNull(expected.currentLocation)
                        val locationJson = JSONObject().put("country", lockedLocation.country).put("city", lockedLocation.city).put("environment", lockedLocation.environment)
                        val continuityPrompt = prompt + "\nReturn exact current_location: " + locationJson + "\nTravel reason: " + (travelReason ?: "No relocation") + "\n" +
                            com.pearparinya.automovie.stand.StandUniverseMemory.context(history, arc, relationships) + "\n" +
                            com.pearparinya.automovie.stand.StandDynamicPlanning.context(series, history) +
                            "\nPreserve prior goals and plots. Return goals array (owner, objective, achieved) and plots array (id, description, opened, resolved nullable). Final episode must resolve all. Prior goals: " +
                            com.pearparinya.automovie.stand.StandPlotJson.encodeGoals(previousGoals) +
                            "\nPrior plots: " + com.pearparinya.automovie.stand.StandPlotJson.encodePlots(previousPlots)
                        val schema = com.pearparinya.automovie.stand.StandAiNarrative.schema()
                        schema.getJSONObject("properties").put("scenes", JSONObject().put("type","array").put("items",JSONObject().put("type","object").put("properties",JSONObject().put("number",JSONObject().put("type","integer")).put("narrative",JSONObject().put("type","string"))).put("required",JSONArray().put("number").put("narrative"))))
                        schema.getJSONObject("properties").put("episode",JSONObject().put("type","integer"))
                            .put("owners",JSONObject().put("type","object")).put("vitals",JSONObject().put("type","object"))
                        schema.getJSONObject("properties")
                            .put("goals",JSONObject().put("type","array").put("items",JSONObject().put("type","object")))
                            .put("plots",JSONObject().put("type","array").put("items",JSONObject().put("type","object")))
                        val weaponFields = JSONObject().put("scene", JSONObject().put("type","integer"))
                        listOf("profile_id","owner_id","weapon","event").forEach { weaponFields.put(it,JSONObject().put("type","string")) }
                        schema.getJSONObject("properties").put("weapon_events", JSONObject().put("type","array").put("items",
                            JSONObject().put("type","object").put("properties",weaponFields).put("required",JSONArray(listOf("scene","profile_id","owner_id","weapon","event")))))
                        schema.getJSONObject("properties").put("current_location", JSONObject().put("type","object").put("properties", JSONObject().put("country",JSONObject().put("type","string")).put("city",JSONObject().put("type","string")).put("environment",JSONObject().put("type","string"))).put("required",JSONArray(listOf("country","city","environment"))))
                        schema.put("required",JSONArray().put("text").put("episode").put("owners").put("vitals").put("goals").put("plots").put("scenes").put("weapon_events").put("current_location"))
                        val priorWeapons = archive.weaponStateBefore(project, expected.number)
                        val weaponGuide = "\nReturn ordered weapon_events (empty if unused), each with scene, profile_id, owner_id, weapon, event ACTIVATE/USE/DISMISS/KEEP. Only visible registered owners and summoned STANDs, exact registered weapon, activate before use. Prior state: " + priorWeapons +
                            "\nRegistered human weapons: " + UnifiedPowerRegistry.humans.joinToString("; ") { it.id + ": " + it.weapon } +
                            "\nRegistered STAND weapons: " + expected.owners.keys.joinToString("; ") { it + ": " + UnifiedPowerRegistry.standDirection(it) }
                        var answer: com.pearparinya.automovie.stand.StandPersistentEpisode? = null
                        for (provider in if (standTestResponse != null) listOf(null) else providers) {
                            if (stopped.get()) break
                            answer = runCatching {
                                val client = provider?.let { StoryClientFactory.create(it, it.key(this), it.model(this),
                                    { stopped.get() }, automaticRetry=false, context=this@StudioActivity) }
                                active.set(client)
                                if (stopped.get()) throw java.util.concurrent.CancellationException()
                                val response = standTestResponse?.invoke(expected, schema) ?: requireNotNull(client).generate(continuityPrompt + weaponGuide + "\nReturn scenes in exact planned order, one per Kotlin beat, with number (1-based) and detailed narrative including setting, visible cast, opening state, dialogue, action and ending state. Preserve the Kotlin-planned current country, city and scene setting without relocation. Preserve all planned stand presences, owners and combat outcomes. Scene count: " + story.beats.size, schema)
                                check(com.pearparinya.automovie.stand.StandAiStoryValidation.validate(story.ownership, expected, response))
                                val goals = com.pearparinya.automovie.stand.StandPlotJson.goals(response.getJSONArray("goals"))
                                val plots = com.pearparinya.automovie.stand.StandPlotJson.plots(response.getJSONArray("plots"))
                                check(com.pearparinya.automovie.stand.StandPlotContinuity.validate(expected.number,
                                    expected.owners, arc, previousGoals, goals, previousPlots, plots))
                                val scenes = response.getJSONArray("scenes")
                                check(scenes.length() == story.beats.size)
                                val detailedBeats = story.beats.mapIndexed { i, beat ->
                                    val scene = scenes.getJSONObject(i)
                                    check(scene.getInt("number") == i + 1)
                                    val narrative = scene.getString("narrative").trim()
                                    check(narrative.isNotBlank())
                                    beat.copy(narrative = beat.narrative + "\n" + narrative)
                                }
                                val detailed = expected.copy(narrative=response.getString("text").trim(), goals=goals, plots=plots, beats=detailedBeats)
                                val validator = com.pearparinya.automovie.stand.StandAiStoryValidation
                                var candidate = response
                                var bound = runCatching { validator.bindWeaponEvents(story.ownership, detailed, candidate, priorWeapons) }
                                repeat(2) {
                                    if (bound.isFailure && !stopped.get()) {
                                        val repair = requireNotNull(client).generate(weaponGuide + "\nRepair ONLY weapon_events. Preserve all other fields. Error: " + bound.exceptionOrNull()?.message + "\nOriginal response: " + candidate, schema)
                                        candidate = JSONObject(response.toString()).put("weapon_events", repair.getJSONArray("weapon_events"))
                                        bound = runCatching { validator.bindWeaponEvents(story.ownership, detailed, candidate, priorWeapons) }
                                    }
                                }
                                bound.getOrThrow()
                            }.getOrNull()
                            if (answer != null) break
                        }
                        Triple(initial, history, Pair(requireNotNull(answer) { "API ไม่ส่งบทกลับมา" }, story))
                    }
                    runOnUiThread {
                        if (stopped.get() || isFinishing || isDestroyed) return@runOnUiThread
                        active.set(null)
                        progress.dismiss()
                        val value = result.getOrNull()
                        if (value == null) notice("เขียนบท AI ไม่สำเร็จ • ไม่สลับโหมด")
                        else {
                            val (initial, history, production) = value
                            val (episode, story) = production
                            val draft = episode.narrative
                            AlertDialog.Builder(this).setTitle("EP " + (history.size + 1) + " • ตรวจบท AI")
                                .setMessage(draft)
                                .setPositiveButton("บันทึก EP") { _, _ ->
                                    val saved = runCatching {
                                        check(store.load(project).snapshot() == initial.snapshot())
                                        check(archive.history(project) == history)
                                        archive.append(project, history, episode)
                                    }.getOrDefault(false)
                                    if (saved) standScenePromptMenu(story.ownership, episode.beats, episode.number) else notice("บันทึกไม่สำเร็จ กรุณาตรวจข้อมูลเดิม")
                                }.setNegativeButton("ยกเลิก", null).showNavigationDirector()
                        }
                    }
                }.start()
            }
            }.setNegativeButton("กลับ", null).showNavigationDirector()
    }
    private fun standAssetVerificationCenter() {
        Thread {
            val result = runCatching {
                val entries = com.pearparinya.automovie.stand.StandOwnershipRegistry.all
                val stands = com.pearparinya.automovie.stand.StandMasterStore(filesDir, com.pearparinya.automovie.stand.VerifiedStandMasters.records)
                val costumes = standCostumeStore()
                val rows = mutableListOf<Triple<String, String, String>>()
                val sources = mutableMapOf<Pair<String, String>, File>()
                fun add(kind: String, id: String, file: File?) {
                    val hash = runCatching {
                        require(file != null && file.isFile && file.length() > 0)
                        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        android.graphics.BitmapFactory.decodeFile(file.path, bounds)
                        require(bounds.outWidth > 0 && bounds.outHeight > 0)
                        // Header dimensions alone do not establish that image pixels can be decoded.
                        var sample = 1
                        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
                        val decoded = requireNotNull(android.graphics.BitmapFactory.decodeFile(file.path,
                            android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }))
                        decoded.recycle()
                        file.inputStream().use { com.pearparinya.automovie.stand.StandMasterIntegrity.digest(it) }
                    }.getOrNull()
                    rows.add(Triple(kind, id, hash ?: "MISSING_OR_INVALID"))
                    if (hash != null && file != null) sources[kind to id] = file
                }
                entries.forEach { entry ->
                    add("HUMAN", entry.humanId, runCatching { standHumanReferences(setOf(entry.humanId)).single().second }.getOrNull())
                    entry.standId?.let { id -> add("STAND", id, runCatching { stands.verifiedFile(id) }.getOrNull()) }
                    add("COSTUME", entry.costumeId, runCatching { costumes.verifiedFile(entry.humanId, entry.costumeId) }.getOrNull())
                }
                val duplicates = rows.filter { it.third != "MISSING_OR_INVALID" }.groupBy { it.third }.filterValues { it.size > 1 }.keys
                val manifest = org.json.JSONArray()
                rows.forEach { (kind, id, hash) ->
                    manifest.put(org.json.JSONObject().put("kind", kind).put("id", id)
                        .put("sha256", if (hash == "MISSING_OR_INVALID") org.json.JSONObject.NULL else hash)
                        .put("status", when { hash == "MISSING_OR_INVALID" -> "MISSING_OR_INVALID"; hash in duplicates -> "DUPLICATE_BYTES"; else -> "PRESENT" })
                        .put("visualAcceptance", if (hash == "MISSING_OR_INVALID" || hash in duplicates) "BLOCKED" else "PENDING_HUMAN_REVIEW"))
                }
                val summary = listOf("HUMAN", "STAND", "COSTUME").joinToString("\n") { kind ->
                    val group = rows.filter { it.first == kind }
                    kind + " " + group.count { it.third != "MISSING_OR_INVALID" && it.third !in duplicates } + "/" + group.size
                }
                val blocked = rows.count { it.third == "MISSING_OR_INVALID" }
                val repeated = rows.count { it.third in duplicates }
                Triple(summary + "\nขาดหรืออ่านไม่ได้ $blocked • ไฟล์ซ้ำ $repeated\nVisual Acceptance: ยังไม่ผ่านการตรวจรับภาพจริง\nตรวจไฟล์และ SHA-256 เท่านั้น • ยังไม่ใช่การอนุมัติภาพจริง", manifest.toString(2), sources.toMap())
            }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    result.onSuccess { (summary, manifest, sources) ->
                        val panel = LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(dp(16), dp(8), dp(16), dp(8))
                        }
                        val message = TextView(this).apply {
                            id = android.R.id.message
                            text = summary
                        }
                        panel.addView(ScrollView(this).apply { addView(message) },
                            LinearLayout.LayoutParams(-1, -2, 1f))
                        val dialog = AlertDialog.Builder(this).setTitle("ตรวจไฟล์ MASTER")
                            .setView(panel).create()
                        fun action(viewId: Int, label: String, run: () -> Unit) {
                            panel.addView(Button(this).apply {
                                id = viewId
                                text = label
                                isAllCaps = false
                                minHeight = dp(48)
                                setOnClickListener { dialog.dismiss(); run() }
                            }, LinearLayout.LayoutParams(-1, -2))
                        }
                        action(android.R.id.button1, "✅ Export ZIP") { exportStandMasterArchive(manifest, sources) }
                        action(android.R.id.button3, "คัดลอก Manifest") { copyCommand(manifest) }
                        action(android.R.id.button2, "◀ ย้อนกลับ") { }
                        dialog.show()
                        dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.94f).toInt(),
                            android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
                    }.onFailure { notice("ตรวจ MASTER ไม่สำเร็จ: " + it.message) }
                }
            }
        }.start()
    }
    internal fun writeStandMasterArchive(archive: File, manifest: String, sources: Map<Pair<String, String>, File>) {
        val rows = org.json.JSONArray(manifest)
        ZipOutputStream(archive.outputStream()).use { zip ->
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                val kind = row.getString("kind")
                val id = row.getString("id")
                val source = sources[kind to id]
                if (source == null) {
                    require(row.isNull("sha256")) { "MASTER source missing: $id" }
                    continue
                }
                require(kind.matches(Regex("[A-Z]+")) && id.matches(Regex("[A-Z0-9_-]+")))
                val bytes = source.readBytes()
                require(com.pearparinya.automovie.stand.StandMasterIntegrity.digest(bytes.inputStream()) == row.getString("sha256")) { "MASTER เปลี่ยน: " + id }
                val name = "$kind/$id.master"
                zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
                row.put("archivePath", name)
                if (!row.has("originalFilename")) row.put("originalFilename", source.name)
                row.put("originalSize", bytes.size)
            }
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(rows.toString(2).toByteArray(Charsets.UTF_8)); zip.closeEntry()
        }
    }
    private var standExportTestObserver: ((Intent) -> Unit)? = null
    internal fun installStandExportTest(observer: (Intent) -> Unit) {
        check((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
        standExportTestObserver = observer
    }
    private fun exportStandMasterArchive(manifest: String, sources: Map<Pair<String, String>, File>, filename: String = "DIRECTOR-X-MASTER.zip") {
        Thread {
            val folder = File(cacheDir, "master_exports/" + UUID.randomUUID())
            val archive = File(folder, filename)
            val result = runCatching {
                check(folder.mkdirs())
                writeStandMasterArchive(archive, manifest, sources)
                archive
            }
            runOnUiThread {
                if (result.isFailure) { folder.deleteRecursively(); if (!isFinishing && !isDestroyed) notice("Export ไม่สำเร็จ: " + result.exceptionOrNull()?.message) }
                else if (!isFinishing && !isDestroyed) {
                    runCatching {
                        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", archive)
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/zip"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            clipData = ClipData.newUri(contentResolver, "MASTER archive", uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        val chooser = Intent.createChooser(intent, "ส่งออก MASTER ต้นฉบับ")
                    if (android.os.Build.VERSION.SDK_INT >= 29) chooser.putExtra(Intent.EXTRA_AUTO_LAUNCH_SINGLE_CHOICE, false)
                        standExportTestObserver?.invoke(chooser)
                        startActivity(chooser)
                    }.onFailure { notice("เปิดแชร์ไม่ได้: " + it.message) }
                }
            }
        }.start()
    }
    private fun standMasterMenu() {
        Thread {
            val result = runCatching { standMasterImporter.audit() }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    val available = result.getOrNull()
                    if (available == null) notice("ตรวจสอบคลังสแตนด์ไม่สำเร็จ")
                    else {
                        val entries = com.pearparinya.automovie.stand.StandCatalog.all
                        val statuses = available.associateBy { it.standId }
                        val labels = entries.map {
                            val status = when (statuses.getValue(it.id).status) {
                                com.pearparinya.automovie.stand.StandMasterStatus.VERIFIED -> "ผ่าน SHA-256"
                                com.pearparinya.automovie.stand.StandMasterStatus.MISSING -> "ยังไม่นำเข้า"
                                com.pearparinya.automovie.stand.StandMasterStatus.HASH_MISMATCH -> "ไฟล์ไม่ตรงต้นฉบับ"
                                com.pearparinya.automovie.stand.StandMasterStatus.UNREADABLE -> "อ่านไฟล์ไม่ได้"
                            }
                            it.id + " • " + it.name + " • " + status
                        }.toTypedArray()
                        val verified = available.count { it.status == com.pearparinya.automovie.stand.StandMasterStatus.VERIFIED }
                        AlertDialog.Builder(this)
                            .setTitle("MASTER สแตนด์ ${verified}/${entries.size}")
                            .setItems(labels) { _, index ->
                                pendingStandMasterId = entries[index].id
                                standMasterPicker.launch(arrayOf("image/*"))
                            }.setNegativeButton("กลับ", null).showNavigationDirector()
                    }
                }
            }
        }.start()
    }
    private fun libraryMenu() {
        runCatching {
            val entries=masterLibrary.entries()
            val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(8),dp(16),dp(8)) }
            panel.addView(TextView(this).apply { text=if(entries.isEmpty()) "คลังว่าง • เพิ่มภาพใหม่ผ่านเมนูตัวละคร" else "${entries.size} แผ่น • หนึ่งแผ่นต่อหนึ่งตัวละคร" })
            panel.addView(Button(this).apply { text="คลัง MASTER สแตนด์"; setOnClickListener { standMasterMenu() } })
            panel.addView(Button(this).apply { text="ตรวจสอบ MASTER ทั้งโครงการ"; setOnClickListener { standAssetVerificationCenter() } })
            panel.addView(Button(this).apply { text="โครงการและเจ้าของสแตนด์"; setOnClickListener { standProjectMenu() } })
            val search=EditText(this).apply { hint="ค้นหา CHAR_001 หรือชื่อไฟล์"; isSingleLine=true; panel.addView(this) }
            val list=LinearLayout(this).apply { orientation=1 }
            panel.addView(ScrollView(this).apply { addView(list) },LinearLayout.LayoutParams(-1,dp(420)))
            fun show(query: String) {
                list.removeAllViews()
                var row: LinearLayout?=null
                entries.filter { (it.id+" "+it.displayName+" "+it.original).contains(query,ignoreCase=true) }.forEachIndexed { index, entry ->
                    if(index%2==0) { row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }; list.addView(row) }
                    val file=runCatching { masterLibrary.source(entry) }.getOrNull()
                    val card=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(4),dp(6),dp(4),dp(6)); layoutParams=LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f) }
                    row?.addView(card)
                    val label="${entry.displayName}\n${entry.id}"+(if(file?.isFile==true) "" else "\nไม่พบ MASTER")
                    if(file?.isFile==true) card.addView(ImageView(this).apply { setImageBitmap(castingThumbnail(file)); adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(140)); contentDescription=label; setOnClickListener { libraryEntry(entry) } })
                    card.addView(Button(this).apply { text=label; setOnClickListener { libraryEntry(entry) } })
                }
            }
            search.addTextChangedListener(object: android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { show(s?.toString().orEmpty()) }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
            show("")
            AlertDialog.Builder(this).setTitle("🎭 คลัง MASTER").setView(panel).setNegativeButton("ปิด",null).showNavigationDirector()
        }.onFailure { notice("เปิดคลังไม่ได้: ${it.message}") }
    }
    private fun shortCatalogLabel(legacy: String): String? = runCatching {
        val file=File(filesDir,"short_catalog_ids.json")
        if(file.isFile) JSONObject(file.readText()).optString(legacy).takeIf { it.isNotBlank() } else null
    }.getOrNull()
    private fun libraryEntry(entry: MasterLibrary.Entry) {
        runCatching {
            val file=masterLibrary.source(entry)
            val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(12),dp(8),dp(12),dp(8)) }
            panel.addView(ImageView(this).apply { setImageBitmap(previewBitmap(Uri.fromFile(file))); adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(400)); setOnClickListener { fullImage(file,entry.id) } })
            panel.addView(TextView(this).apply { text="${shortCatalogLabel(entry.id) ?: entry.id} • ${entry.displayName} • อายุสมมติ ${entry.characterAge} ปี\nภาพต้นฉบับ 3 มุมมอง แตะภาพเพื่อขยาย" })
            AlertDialog.Builder(this).setTitle("${shortCatalogLabel(entry.id) ?: entry.id} • ${entry.displayName}").setView(ScrollView(this).apply { addView(panel) })
                .setPositiveButton("ใช้กับเรื่องใหม่") { _,_ ->
                    choiceMenu("กำหนดภาพ ${entry.id}",listOf("ตัวละครหลัก: กวิน","ตัวละครหลัก: รินรดา","ตัวละครหลัก: เมย์","เพิ่มตัวละครเสริมพร้อมตั้งชื่อ")) { slot ->
                        if(slot==3) addLibrarySupport(entry) else runCatching {
                            val id=listOf("gawin","rinlada","mind")[slot]
                            masterLibrary.assign(entry,File(filesDir,"character_masters/$id.master"))
                            notice("เลือก ${entry.id} สำหรับเรื่องใหม่แล้ว • เรื่องเดิมใช้ภาพเดิม")
                        }.onFailure { notice(it.message ?: "บันทึกไม่ได้") }
                    }
                }.setNegativeButton("ปิด",null).showNavigationDirector()
        }.onFailure { notice(it.message ?: "เปิดภาพไม่ได้") }
    }
    private fun addLibrarySupport(entry: MasterLibrary.Entry) {
        if(readSupportingCast().length()>=8) { notice("เลือกตัวละครเสริมได้ไม่เกิน 8 คนต่อเรื่อง • นำคนเดิมออกก่อน"); return }
        val input=EditText(this).apply { hint="ชื่อตัวละครในเรื่อง"; setText(entry.displayName) }
        AlertDialog.Builder(this).setTitle("เพิ่ม ${entry.id} สำหรับเรื่องใหม่").setView(input).setPositiveButton("เพิ่ม") { _,_ ->
            runCatching {
                val name=input.text.toString().trim()
                val roster=readSupportingCast()
                require(name.isNotBlank() && StoryIdentity.keyFor(name)==null && (0 until roster.length()).none { roster.getJSONObject(it).getString("name")==name }) { "ระบุชื่อไม่ซ้ำกับตัวละครที่มีอยู่" }
                require((0 until roster.length()).none { roster.getJSONObject(it).optString("library_id")==entry.id }) { "เลือก MASTER นี้ไว้แล้ว" }
                val id="support_"+UUID.randomUUID().toString().take(8)
                val person=JSONObject().put("name",name).put("master","${id.uppercase()}_MASTER.png")
                    .put("library_id",entry.id).put("character_gender",entry.gender).put("character_type",entry.characterType).put("visual_description",MasterLibrary.description(entry.id))
                roster.put(person)
                require(FlowCast.issues(JSONObject().put("supporting_characters",roster)).isEmpty()) { "ข้อมูลตัวละครไม่ถูกต้อง" }
                masterLibrary.assign(entry,File(filesDir,"supporting_masters/$id.master"))
                // Keep the existing array format consumed by legacy projects and UI.
                val target=File(filesDir,"supporting_cast.json")
                val pending=File(filesDir,"supporting_cast.json.pending")
                pending.writeText(roster.toString(2)); check(pending.renameTo(target))
                notice("เพิ่ม $name จาก ${entry.id} แล้ว • ใช้เมื่อสร้างเรื่องใหม่")
            }.onFailure { notice(it.message ?: "เพิ่มไม่ได้") }
        }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private fun selectedLeadReferences(): JSONObject {
        val entries=masterLibrary.entries()
        val selected=JSONObject()
        FlowProductionPack.names.keys.forEach { id ->
            val file=File(filesDir,"character_masters/$id.master")
            if(file.isFile) {
                val hash=MasterLibrary.digest(file.readBytes())
                entries.firstOrNull { it.sha256==hash }?.let { selected.put(id,JSONObject().put("library_id",it.id).put("visual_description",MasterLibrary.description(it.id))) }
            }
        }
        return selected
    }

    private fun characterMasters() { unifiedMasterMenu() }

    private fun presetMaster(id: String,name: String) {
        val file=File(filesDir,"character_masters/$id.master")
        choiceMenu(name,listOf("ดู MASTER","เปลี่ยนภาพ MASTER","ข้อมูลใบหน้า ผม และรูปร่าง","เตรียม MASTER มาตรฐาน","ตรวจภาพ MASTER")) { action -> when(action) {
            0 -> if(file.exists()) fullImage(file,name) else notice("ยังไม่มี MASTER")
            1 -> { masterSlot=id; masterPicker.launch(arrayOf("image/*")) }
            2 -> editCharacterMemory(id,name,file)
            3 -> sendProductionMaster(id,name,file)
            4 -> reviewMaster(id,name,file)
        } }
    }
    private data class UnifiedMasterItem(val name: String,val id: String,val category: String,val file: File?,val open: ()->Unit)
    private val historicalHumanPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            Thread {
                val staging = File(cacheDir, "historical_import/" + UUID.randomUUID())
                val result = runCatching {
                    check(staging.mkdirs())
                    requireNotNull(contentResolver.openInputStream(uri)) { "เปิด ZIP ไม่ได้" }.use {
                        HistoricalHumanArchive.read(it, staging)
                    }
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed || result.isFailure) {
                        staging.deleteRecursively()
                        if (!isFinishing && !isDestroyed) notice("ตรวจ ZIP ไม่สำเร็จ: " + result.exceptionOrNull()?.message)
                    } else {
                        val rows = result.getOrThrow()
                        val dialog = AlertDialog.Builder(this)
                            .setTitle("นำเข้า Historical HUMAN ZIP")
                            .setMessage("ตรวจ ZIP ผ่าน ${rows.size} รายการ • เพิ่มเฉพาะรายการที่ขาด ไม่เขียนทับภาพเดิม")
                            .setNegativeButton("ยกเลิก") { _, _ -> staging.deleteRecursively() }
                            .setPositiveButton("นำเข้า") { _, _ ->
                                val restored = runCatching { recoverHistoricalHumans(rows) }
                                staging.deleteRecursively()
                                restored.onSuccess { count -> notice("นำเข้า MASTER ใหม่ $count รายการ") }
                                    .onFailure { notice("นำเข้าไม่สำเร็จ: " + it.message) }
                            }.create()
                        dialog.setOnCancelListener { staging.deleteRecursively() }
                        dialog.show()
                    }
                }
            }.start()
        }
    }

    private fun recoverHistoricalHumans(rows: List<HistoricalHumanArchive.Row>): Int {
        val catalog = piaCatalog(includeAllTypes = true, includeHidden = true)
        val existing = (0 until catalog.length()).map { catalog.getJSONObject(it) }.associateBy { it.getString("id") }
        val aliasesFile = File(filesDir, "short_catalog_ids.json")
        val aliases = if (aliasesFile.isFile) JSONObject(aliasesFile.readText()) else JSONObject()
        val incoming = JSONObject()
        val custom = actorCatalog()
        val additions = mutableListOf<HistoricalHumanArchive.Row>()
        val conflicts = mutableListOf<String>()
        for (row in rows) {
            val old = existing[row.characterId]
            val physical = if (row.characterId == piaActorId)
                presenterSourceIdentity(piaStoryMasterOverride ?: prefs.getString(piaChannelMasterKey, "original").orEmpty(), piaActorId)
                else row.characterId
            if (row.physicalId != physical || !row.shortId.matches(Regex("H[0-9]{3,}")) ||
                (aliases.has(physical) && aliases.getString(physical) != row.shortId) ||
                aliases.keys().asSequence().any { it != physical && aliases.getString(it) == row.shortId }) {
                conflicts.add(row.characterId + " • รหัสอ้างอิงขัดแย้ง")
                continue
            }
            if (old != null) {
                val source = runCatching { castingSource(old) }.getOrNull()
                if (source?.isFile != true || MasterLibrary.digest(source.readBytes()) != row.sha256)
                    conflicts.add(row.characterId + " • ภาพเดิมไม่ตรง")
            } else {
                if (row.characterId == piaActorId || !row.characterId.matches(Regex("CHAR_[0-9]+")))
                    conflicts.add(row.characterId + " • รหัสไม่รองรับ")
                else additions.add(row)
            }
            incoming.put(physical, row.shortId)
        }
        require(conflicts.isEmpty()) { conflicts.joinToString("\n") }
        val dir = File(filesDir, "actor_master_v2").apply { mkdirs() }
        val created = mutableListOf<File>()
        val aliasBackup = if (aliasesFile.isFile) aliasesFile.readBytes() else null
        val catalogBackup = if (actorCatalogFile.isFile) actorCatalogFile.readBytes() else null
        val aliasSource = File(cacheDir, "historical_alias_" + UUID.randomUUID())
        val catalogPending = File(filesDir, "historical_catalog_" + UUID.randomUUID())
        try {
            for (row in additions) {
                val filename = row.characterId + ".image"
                val target = File(dir, filename)
                require(!target.exists()) { "ไฟล์เดิมขัดแย้ง: " + row.characterId }
                check(target.createNewFile()) { "สร้างไฟล์ไม่ได้" }
                created.add(target)
                row.source.copyTo(target, overwrite = true)
                check(MasterLibrary.digest(target.readBytes()) == row.sha256)
                custom.put(JSONObject().put("id", row.characterId).put("display_name", row.name)
                    .put("character_type", "human").put("file", filename)
                    .put("original_filename", row.originalFilename).put("sha256", row.sha256))
            }
            aliasSource.writeText(incoming.toString())
            catalogPending.writeText(JSONObject().put("records", custom).toString(2))
            ShortCatalogIds(aliasesFile).mergeBackup(aliasSource)
            if (additions.isNotEmpty()) check(catalogPending.renameTo(actorCatalogFile)) { "บันทึกทะเบียนไม่ได้" }
            return additions.size
        } catch (e: Exception) {
            if (aliasBackup == null) aliasesFile.delete() else aliasesFile.writeBytes(aliasBackup)
            if (catalogBackup == null) actorCatalogFile.delete() else actorCatalogFile.writeBytes(catalogBackup)
            created.forEach { it.delete() }
            throw e
        } finally {
            aliasSource.delete()
            catalogPending.delete()
        }
    }
    private fun unifiedMasterMenu() {
        runCatching {
            val all=mutableListOf<UnifiedMasterItem>()
            listOf("rinlada" to "รินรดา","mind" to "เมย์").forEach { (id,name) ->
                val file=File(filesDir,"character_masters/$id.master")
                all.add(UnifiedMasterItem(name,id.uppercase()+"_MASTER","มนุษย์",file,{ presetMaster(id,name) }))
            }
            val records=piaCatalog(includeAllTypes=true,includeHidden=true)
            val oldEntries=masterLibrary.entries().associateBy { it.id }
            for(i in 0 until records.length()) {
                val item=records.getJSONObject(i)
                val id=item.getString("id")
                val name=item.optString("display_name",id)
                val type=item.optString("character_type").lowercase()
                val category=when(type) {
                    "human","child" -> "มนุษย์"
                    "animal" -> "สัตว์"
                    "creature","demon" -> "อสูรและสัตว์ประหลาด"
                    "deity","knight" -> "เทพและผู้พิทักษ์"
                    "ghost","spirit","fairy" -> "ผี วิญญาณ และภูต"
                    else -> if(item.optString("character_gender").isNotBlank() && type.isBlank()) "มนุษย์" else "ยังไม่ระบุประเภท"
                }
                val file=runCatching { castingSource(item) }.getOrNull()
                val old=oldEntries[id]
                all.add(UnifiedMasterItem(name,id,category,file,{
                    if(old!=null) libraryEntry(old)
                    else if(file?.isFile==true) fullImage(file,name+" • "+id)
                    else notice("ไม่พบภาพ MASTER ของ $name • $id")
                }))
            }
            installPiaDefaults()
            val blackReference=presenterOutfitFile(piaActorId,13)
            if("black" !in hiddenPiaMasters()) all.add(UnifiedMasterItem("นายเปีย • ชุดดำ 3 มุมมอง", "PIA_BLACK_OUTFIT", "มนุษย์", blackReference, {
                if(blackReference.isFile) fullImage(blackReference,"นายเปีย • ชุดดำ 3 มุมมอง") else notice("ไม่พบภาพอ้างอิงชุดดำ")
            }))
            propCatalog.forEachIndexed { index,name ->
                val id=propId(index)
                val file=runCatching {
                    val target=File(cacheDir,"prop_masters/$id.png")
                    if(!target.isFile) { target.parentFile!!.mkdirs(); openPropMaster(id).use { input -> target.outputStream().use { input.copyTo(it) } } }
                    target
                }.getOrNull()
                all.add(UnifiedMasterItem(name,id,"อาวุธและอุปกรณ์",file,{
                    if(file?.isFile==true) fullImage(file,name+" • "+id) else notice("ไม่พบภาพ MASTER ของ $name • $id")
                }))
            }
            val standCategory = "สแตนด์และพลังพิเศษ"
            val standStore = com.pearparinya.automovie.stand.StandMasterStore(filesDir, com.pearparinya.automovie.stand.VerifiedStandMasters.records)
            com.pearparinya.automovie.stand.StandCatalog.all.forEach { stand ->
                val file = runCatching { standStore.verifiedFile(stand.id) }.getOrNull()
                all.add(UnifiedMasterItem(stand.name, standCastingId(stand.id), standCategory, file, {
                    if (file?.isFile == true) fullImage(file, stand.name + " • " + standCastingId(stand.id))
                    else notice("ไม่พบ MASTER ที่ผ่าน SHA-256 ของ " + stand.name + " • " + stand.id)
                }))
            }
            fun legacyKey(item: UnifiedMasterItem) = if(item.id==piaActorId) presenterSourceIdentity(piaStoryMasterOverride ?: prefs.getString(piaChannelMasterKey,"original").orEmpty(),piaActorId) else item.id
            val shortIds=ShortCatalogIds(File(filesDir,"short_catalog_ids.json")).assign(all.filter { it.category != standCategory }.map { legacyKey(it) to it.category }+listOf(piaActorId to "มนุษย์","PIA_BLACK_OUTFIT" to "มนุษย์"))
            val categories=listOf("ทั้งหมด","มนุษย์","สัตว์","อสูรและสัตว์ประหลาด","เทพและผู้พิทักษ์","ผี วิญญาณ และภูต","อาวุธและอุปกรณ์",standCategory,"ยังไม่ระบุประเภท")
            choiceMenu("คลัง MASTER • เลือกหมวด",categories+listOf("➕ เพิ่มตัวละคร","🎭 ตัวละครของเรื่องที่เปิด","จัดการ / ลบ MASTER","ถังขยะ MASTER","ตรวจสอบ MASTER Identity")) { selected ->
                if(selected==categories.size) { actorCatalogMenu(); return@choiceMenu }
                if(selected==categories.size+1) { if(plan!=null) castMenu() else notice("เปิดเรื่องที่มีบทก่อน"); return@choiceMenu }
                if(selected==categories.size+4) { showMasterIdentityAudit(all,records,shortIds); return@choiceMenu }
                if(selected>=categories.size+2) { manageLibraryMasters(all,selected==categories.size+3); return@choiceMenu }
                val category=categories[selected]
                val panel=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(12),dp(8),dp(12),dp(8)); setBackgroundColor(android.graphics.Color.rgb(12, 24, 45)) }
                val search=EditText(this).apply { hint="ค้นหาชื่อหรือรหัสสั้น"; isSingleLine=true; setTextColor(android.graphics.Color.WHITE); setHintTextColor(android.graphics.Color.rgb(180, 198, 224)) }
                val count=TextView(this).apply { setTextColor(android.graphics.Color.rgb(205, 220, 242)) }
                val grid=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
                panel.addView(search); panel.addView(count)
                panel.addView(ScrollView(this).apply { addView(grid); isFillViewport = true },LinearLayout.LayoutParams(-1, minOf(dp(420), (resources.displayMetrics.heightPixels * 0.40f).toInt())))
                val dialog=AlertDialog.Builder(this).setTitle("คลัง MASTER • $category").setView(panel).setNegativeButton("ปิด",null).createNavigationDirector()
                run {
                    val compact = resources.configuration.screenWidthDp <= 360 || resources.configuration.fontScale >= 1.3f
                    val actions = LinearLayout(this).apply { orientation = if (compact) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL }
                    fun actionParams() = if (compact) LinearLayout.LayoutParams(-1, -2) else LinearLayout.LayoutParams(0, -2, 1f)
                    actions.addView(Button(this).apply {
                        text = "เพิ่ม MASTER"; isSingleLine = false; maxLines = Int.MAX_VALUE
                        setOnClickListener { dialog.dismiss(); importMasterForCategory(category) }
                    }, actionParams())
                    actions.addView(Button(this).apply {
                        text = "ลบ MASTER"; isSingleLine = false; maxLines = Int.MAX_VALUE
                        setOnClickListener {
                            dialog.dismiss()
                            manageLibraryMasters(all.filter { category=="ทั้งหมด" || it.category == category }, false)
                        }
                    }, actionParams())
                    actions.addView(Button(this).apply {
                        text="ถังขยะ"
                        setOnClickListener { dialog.dismiss(); manageLibraryMasters(all.filter { category=="ทั้งหมด" || it.category==category },true) }
                    },actionParams())
                    panel.addView(actions, 0)
                }
                if (category == "มนุษย์") panel.addView(Button(this).apply {
                    text = "นำเข้า Historical HUMAN ZIP"
                    isAllCaps = false
                    setOnClickListener {
                        dialog.dismiss()
                        historicalHumanPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                    }
                }, 1)
                if (category == "มนุษย์") panel.addView(Button(this).apply {
                    text = "Export Historical HUMAN ZIP"
                    isAllCaps = false
                    setOnClickListener {
                        val visible = all.filter { it.category == "มนุษย์" && it.id !in hiddenPiaMasters() }
                        val snapshot = visible.map { item -> Triple(item, legacyKey(item), shortIds[legacyKey(item)]) }
                        val filenames = (0 until records.length()).map { records.getJSONObject(it) }
                            .associate { it.getString("id") to it.optString("original_filename") }
                        dialog.dismiss()
                        Thread {
                            val result = runCatching {
                                val manifest = JSONArray()
                                val sources = mutableMapOf<Pair<String, String>, File>()
                                snapshot.forEachIndexed { index, (item, physical, shortId) ->
                                    val id = "ROW_" + (index + 1).toString().padStart(3, '0')
                                    val source = item.file?.takeIf { it.isFile && it.length() > 0 }
                                    val hash = source?.inputStream()?.use { com.pearparinya.automovie.stand.StandMasterIntegrity.digest(it) }
                                    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                    if (source != null) android.graphics.BitmapFactory.decodeFile(source.path, bounds)
                                    val readable = bounds.outWidth > 0 && bounds.outHeight > 0
                                    manifest.put(JSONObject().put("kind", "HISTORICAL").put("id", id)
                                        .put("characterId", item.id).put("physicalId", physical)
                                        .put("originalFilename", filenames[item.id]?.takeIf { it.isNotBlank() } ?: source?.name ?: JSONObject.NULL)
                                        .put("shortId", shortId ?: JSONObject.NULL).put("name", item.name)
                                        .put("sha256", hash ?: JSONObject.NULL)
                                        .put("status", if (!readable || hash == null || shortId == null) "MISSING_OR_INVALID" else "PRESENT")
                                        .put("visualAcceptance", "PENDING_HUMAN_REVIEW")
                                        .put("observedCount", snapshot.size).put("baselineCount", 44))
                                    if (source != null) sources["HISTORICAL" to id] = source
                                }
                                val rows = (0 until manifest.length()).map { manifest.getJSONObject(it) }
                                val hashes = rows.filterNot { it.isNull("sha256") }.groupingBy { it.getString("sha256") }.eachCount()
                                val physicalIds = rows.groupingBy { it.getString("physicalId") }.eachCount()
                                val shortIdsSeen = rows.filterNot { it.isNull("shortId") }.groupingBy { it.getString("shortId") }.eachCount()
                                rows.forEach { row ->
                                    val status = when {
                                        row.getString("status") == "MISSING_OR_INVALID" -> "MISSING_OR_INVALID"
                                        physicalIds.getValue(row.getString("physicalId")) > 1 ||
                                            shortIdsSeen.getValue(row.getString("shortId")) > 1 -> "DUPLICATE_ID"
                                        hashes.getValue(row.getString("sha256")) > 1 -> "DUPLICATE_BYTES"
                                        else -> "PRESENT"
                                    }
                                    row.put("status", status)
                                    if (status != "PRESENT") row.put("visualAcceptance", "BLOCKED")
                                }
                                manifest.toString(2) to sources.toMap()
                            }
                            runOnUiThread {
                                if (!isFinishing && !isDestroyed) result.onSuccess { (manifest, sources) ->
                                    exportStandMasterArchive(manifest, sources, "DIRECTOR-X-HISTORICAL-HUMAN.zip")
                                }.onFailure { notice("Export ไม่สำเร็จ: " + it.message) }
                            }
                        }.start()
                    }
                }, 1)
                fun show(query: String) {
                    grid.removeAllViews()
                    val found=all.filter { it.id !in hiddenPiaMasters() && (category=="ทั้งหมด" || it.category==category) && (it.name+" "+it.id+" "+shortIds[legacyKey(it)].orEmpty()).contains(query,ignoreCase=true) }
                    count.text=if(found.isEmpty()) "ไม่พบรายการ • เพิ่มหรือเลือกหมวดอื่นได้" else "พบ ${found.size} รายการ • แตะเพื่อดู"
                    var row: LinearLayout?=null
                    found.forEachIndexed { index,entry ->
                        val columns = if (resources.configuration.screenWidthDp <= 360 || resources.configuration.fontScale >= 1.3f) 1 else 2
                        if(index%columns==0) { row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }; grid.addView(row) }
                        val cell=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(8),dp(8),dp(8),dp(8)); setBackgroundColor(Color.rgb(22, 40, 68)) }
                        row?.addView(cell,LinearLayout.LayoutParams(0,-2,1f))
                        val label=(if(entry.category==standCategory) entry.id else shortIds[legacyKey(entry)].orEmpty())+" • "+(if(entry.id==piaActorId) piaMasterLabel(piaStoryMasterOverride ?: prefs.getString(piaChannelMasterKey,"original").orEmpty()).substringAfter(" • ") else entry.name)+(if(entry.file?.isFile==true) "" else "\nไม่พบ MASTER")
                        if(entry.file?.isFile==true) cell.addView(ImageView(this).apply {
                            setImageBitmap(castingThumbnail(entry.file)); adjustViewBounds=true
                            contentDescription=label; setOnClickListener { dialog.dismiss(); entry.open() }
                        },LinearLayout.LayoutParams(-1,dp(140)))
                        cell.addView(Button(this).apply { text=label; isSingleLine=false; maxLines=Int.MAX_VALUE; setTextColor(Color.WHITE); backgroundTintList=ColorStateList.valueOf(Color.rgb(35, 62, 105)); setOnClickListener { dialog.dismiss(); entry.open() } })
                    }
                }
                search.addTextChangedListener(object: android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?,start: Int,count: Int,after: Int) {}
                    override fun onTextChanged(s: CharSequence?,start: Int,before: Int,count: Int) { show(s?.toString().orEmpty()) }
                    override fun afterTextChanged(s: android.text.Editable?) {}
                })
                show(""); dialog.show()
            }
        }.onFailure { notice("เปิดคลังไม่ได้: ${it.message}") }
    }
    private fun showMasterIdentityAudit(all: List<UnifiedMasterItem>, records: JSONArray, aliases: Map<String,String>) {
        val expected=(0 until records.length()).map { records.getJSONObject(it) }.associateBy { it.getString("id") }
        val selected=piaStoryMasterOverride ?: prefs.getString(piaChannelMasterKey,"original").orEmpty()
        val lines=all.map { item ->
            val sourceId=if(item.id==piaActorId) presenterSourceIdentity(selected,piaActorId) else item.id
            val hash=runCatching { item.file?.takeIf { it.isFile }?.let { MasterLibrary.digest(it.readBytes()) } }.getOrNull()
            val registered=expected[item.id]?.optString("sha256")?.takeIf { it.isNotBlank() }
            val state=when { hash==null -> "ไม่พบ"; registered==null -> "ไม่มี SHA-256 อ้างอิง"; hash==registered -> "ผ่าน"; else -> "ไม่ผ่าน" }
            "${aliases[sourceId] ?: sourceId} • ${item.name}\nCharacter ID: ${item.id}\nSource ID: $sourceId\nSHA-256: ${hash ?: "-"}\n$state"
        }
        val report="ตรวจ ${all.size} รายการ • มนุษย์ ${all.count { it.category=="มนุษย์" }} รายการ\n\n"+lines.joinToString("\n\n")
        val view=TextView(this).apply { text=report; setTextIsSelectable(true); setPadding(dp(12),dp(12),dp(12),dp(12)) }
        AlertDialog.Builder(this).setTitle("ตรวจเอกลักษณ์ตัวละครเทียบ MASTER").setView(ScrollView(this).apply { addView(view) })
            .setPositiveButton("คัดลอกผลตรวจ") { _,_ -> (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(ClipData.newPlainText("ตรวจเอกลักษณ์ตัวละครเทียบ MASTER",report)) }
            .setNegativeButton("ย้อนกลับ",null).showNavigationDirector()
    }
    private fun manageLibraryMasters(all: List<UnifiedMasterItem>, trash: Boolean) {
        val hidden=hiddenPiaMasters()
        // Presenter alternatives have their own manager; required presets, props and STAND integrity assets are protected.
        val eligible=(0 until castingCatalog(true).length()).let { range ->
            val records=castingCatalog(true)
            range.map { records.getJSONObject(it).getString("id") }.toSet()
        }
        val items=all.filter { (it.id in eligible || it.category in setOf("สแตนด์และพลังพิเศษ","อาวุธและอุปกรณ์")) && (it.id in hidden)==trash }
        val selected=mutableSetOf<String>()
        val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(12),dp(8),dp(12),dp(8)); setBackgroundColor(navy) }
        val count=TextView(this).apply { text="เลือก 0 รายการ"; setTextColor(Color.WHITE) }
        panel.addView(count)
        lateinit var dialog: AlertDialog
        panel.addView(Button(this).apply {
            text = if (trash) "ถังขยะ MASTER นายเปีย" else "จัดการ MASTER นายเปีย"
            setOnClickListener { dialog.dismiss(); managePiaMasters(trash) }
        })
        panel.addView(TextView(this).apply { text="ภาพประจำช่องจัดการแยก • การนำออกจากคลังไม่ลบไฟล์ต้นฉบับ"; setTextColor(Color.WHITE) })
        items.forEach { item ->
            val row=LinearLayout(this).apply { orientation=0; gravity=Gravity.CENTER_VERTICAL }
            item.file?.takeIf { it.isFile }?.let { file -> row.addView(ImageView(this).apply { setImageBitmap(castingThumbnail(file)); scaleType=ImageView.ScaleType.FIT_CENTER },LinearLayout.LayoutParams(dp(75),dp(95))) }
            row.addView(CheckBox(this).apply {
                text=(shortCatalogLabel(item.id) ?: item.id)+" • "+item.name+"\n"+item.category
                setTextColor(Color.WHITE)
                setOnCheckedChangeListener { _,checked -> if(checked) selected.add(item.id) else selected.remove(item.id); count.text="เลือก ${selected.size} รายการ" }
            },LinearLayout.LayoutParams(0,-2,1f))
            panel.addView(row)
        }
        dialog=AlertDialog.Builder(this).setTitle(if(trash) "ถังขยะ MASTER" else "จัดการคลัง MASTER").setView(ScrollView(this).apply { addView(panel) }).setNegativeButton("ย้อนกลับ",null).create()
        panel.addView(Button(this).apply {
            text=if(trash) "กู้คืนรายการที่เลือก" else "ลบรายการที่เลือก"
            if(!trash) backgroundTintList=ColorStateList.valueOf(Color.rgb(170,45,55))
            setOnClickListener {
                if(selected.isEmpty()) { notice("กรุณาเลือกรายการ"); return@setOnClickListener }
                if(!trash && prefs.getString(piaChannelMasterKey,"original") in selected) { notice("เปลี่ยน MASTER ประจำช่องก่อนลบ"); return@setOnClickListener }
                AlertDialog.Builder(this@StudioActivity).setTitle(if(trash) "ยืนยันกู้คืน" else "ยืนยันนำออกจากคลัง")
                    .setMessage(items.filter { it.id in selected }.joinToString("\n") { it.name })
                    .setPositiveButton("ยืนยัน") { _,_ ->
                        val current=hiddenPiaMasters()
                        if(prefs.edit().putStringSet(piaHiddenMasterKey,if(trash) current-selected else current+selected).commit()) { dialog.dismiss(); unifiedMasterMenu() }
                    }.setNegativeButton("ยกเลิก",null).show()
            }
        })
        dialog.show()
    }
    private fun sendProductionMaster(id: String, name: String, file: File) {
        if(!file.exists()) { notice("เพิ่ม MASTER ก่อน"); return }
        val source=masterExportName(file,false) ?: run { notice("อ่านภาพ MASTER ไม่ได้"); return }
        val command=ImagePromptPolicy.productionMaster(name,source,promptProfile(id,file))
        showFlowCode("คำสั่งเตรียม MASTER ใน Flow",command,"${id.uppercase()}_MASTER_COMMAND.txt")
    }
    private fun reviewMaster(id: String, name: String, file: File) {
        if(!file.exists()) { notice("ยังไม่มี MASTER"); return }
        val profile=characterMemory.read(id,file)
        val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(12),dp(12),dp(12),dp(12)) }
        panel.addView(ImageView(this).apply { setImageBitmap(previewBitmap(Uri.fromFile(file))); adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(320)) })
        panel.addView(TextView(this).apply { text="ตรวจเทียบต้นฉบับ: ใบหน้าและผมตรงรายคน • รูปร่างไม่เปลี่ยนโดยไม่ตั้งใจ • มือปกติ • ชุดพื้นฐานชัดเจน • แสงและภาพคมชัด\nการยืนยันนี้เป็นผลตรวจของผู้ใช้ ไม่ใช่ผลรับรองจากระบบสร้างภาพ" })
        AlertDialog.Builder(this).setTitle("ตรวจ MASTER • $name").setView(ScrollView(this).apply { addView(panel) })
            .setPositiveButton("ตรวจแล้ว ใช้ภาพนี้") { _,_ -> profile.put("reference_reviewed_at",System.currentTimeMillis()); characterMemory.save(id,file,profile); notice("บันทึกผลตรวจของภาพนี้แล้ว") }
            .setNeutralButton("เลือกภาพใหม่") { _,_ -> if(file.parentFile?.name=="character_masters") { masterSlot=id; masterPicker.launch(arrayOf("image/*")) } else { castTarget=name to file; castPicker.launch(arrayOf("image/*")) } }
            .setNegativeButton("ปิด",null).showNavigationDirector()
    }
    private fun editCharacterMemory(id: String, name: String, file: File) {
        if (!file.exists()) { notice("เพิ่มภาพ MASTER ก่อนบันทึกโปรไฟล์"); return }
        val profile=characterMemory.read(id,file)
        val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(12),dp(12),dp(12),dp(12)) }
        panel.addView(TextView(this).apply { text="ข้อมูลนี้ผูกกับภาพ MASTER นี้เท่านั้น • บันทึกเฉพาะสิ่งที่เห็น ชุดและฉากกำหนดในบท" })
        panel.addView(ImageView(this).apply { setImageBitmap(previewBitmap(Uri.fromFile(file))); adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(240)) })
        val fields=listOf("face" to "ใบหน้าและดวงตา", "hair" to "ผมและหนวดเครา") + BodyReferencePolicy.fields + ("accessories" to "เครื่องประดับอ้างอิง (เปลี่ยนตามบทได้)")
        val inputs=fields.map { (key,label) -> key to EditText(this).apply { hint=label; setText(profile.optString(key)); panel.addView(this) } }
        AlertDialog.Builder(this).setTitle("ความจำตัวละคร • $name").setView(ScrollView(this).apply { addView(panel) })
            .setPositiveButton("บันทึก") { _,_ -> inputs.forEach { (key,input) -> profile.put(key,input.text.toString().trim()) }; characterMemory.save(id,file,profile); notice("บันทึกข้อมูลอ้างอิงของ $name แล้ว") }
            .setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private val otherGenres = listOf("ดราม่าชีวิต", "ครอบครัว", "โรแมนติก", "ตลก", "สืบสวน", "ระทึกขวัญ", "สยองขวัญ", "แฟนตาซี", "แอ็กชัน", "อบอุ่นหัวใจ")
    private val smartDirector = "ระบบกำกับละครอัจฉริยะ"
    private val genreLabels = listOf(
        "🎭 ดราม่าชีวิต\nต่อสู้ชีวิตและการเริ่มต้นใหม่",
        "🏡 ครอบครัว\nความรักและความผูกพันในบ้าน",
        "💕 โรแมนติก\nเรื่องรักและความสัมพันธ์",
        "😂 ตลก\nเรื่องสนุก ชวนยิ้มและหัวเราะ",
        "🔎 สืบสวน\nตามเบาะแส เปิดเผยความจริง",
        "😱 ระทึกขวัญ\nลุ้นทุกฉาก ปริศนาและอันตราย",
        "👻 สยองขวัญ\nเรื่องลี้ลับและความน่ากลัว",
        "✨ แฟนตาซี\nโลกจินตนาการและพลังวิเศษ",
        "🔥 แอ็กชัน\nภารกิจ การไล่ล่าและการต่อสู้",
        "🌷 อบอุ่นหัวใจ\nความหวัง การช่วยเหลือและกำลังใจ")
    private val originalChannel = ChannelCatalog.channel
    private val planPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) background {
            val text = contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
            val candidate = JSONObject(text.removePrefix("\uFEFF"))
            validate(candidate)
            val id = UUID.randomUUID().toString()
            val folder = File(base, id).apply { mkdirs() }
            File(folder, "story.json").writeText(candidate.toString(2))
            prefs.edit().putString("project", id).commit()
        }
    }
    private val packagePicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) receivePackage(uris)
    }
    private fun receivePackage(selected: List<Uri>, confirmed: Boolean = false) {
        importing = true
        val dialog = AlertDialog.Builder(this).setMessage("กำลังตรวจบทและภาพ…").setCancelable(false).showDirector()
        Thread {
            try {
                File(cacheDir,"story_import").deleteRecursively()
                val staging = File(cacheDir, "story_import/${UUID.randomUUID()}").apply { mkdirs() }
                val files = mutableListOf<Uri>()
                val failedZipEntries = mutableListOf<String>()
                for (uri in selected) {
                    if (displayName(uri).endsWith(".zip", true) || contentResolver.getType(uri) in listOf("application/zip", "application/x-zip-compressed")) {
                        val archive = File(staging, "archive-${files.size}.zip")
                        contentResolver.openInputStream(uri)!!.use { input -> archive.outputStream().use { input.copyTo(it) } }
                        require(archive.length() > 4 && archive.inputStream().use { it.read() == 'P'.code && it.read() == 'K'.code }) { "ไฟล์ที่เลือกไม่ใช่ ZIP ที่สมบูรณ์" }
                        val unpacked = StoryFiles.unpackFile(archive, File(staging, "unpacked-${files.size}"))
                        files.addAll(unpacked.files.map { Uri.fromFile(it) })
                        failedZipEntries.addAll(unpacked.failedEntries)
                    } else files.add(uri)
                }
                // A broken large ZIP may end before story.json. Keep its valid images,
                // then automatically merge them when the separately downloaded story.json arrives.
                val selectedHasStory = files.any { displayName(it).equals("story.json", true) }
                if (selectedHasStory && pendingRecovery.isDirectory) {
                    files.addAll(pendingRecovery.listFiles()?.filter { it.isFile && it.name != "recovery.txt" }?.map { Uri.fromFile(it) }.orEmpty())
                }
                val scripts = files.filter { displayName(it).equals("story.json", true) }
                require(scripts.size <= 1) { "เลือก story.json ของเรื่องเดียวเท่านั้น" }
                val videos = files.filter { displayName(it).endsWith(".mp4",true) || contentResolver.getType(it)=="video/mp4" }
                val pictures = files.filter { displayName(it).substringAfterLast('.').lowercase() in listOf("png", "jpg", "jpeg", "webp") || contentResolver.getType(it)?.startsWith("image/") == true }
                val masters = pictures.filter { Regex("^CHARACTER_\\d+\\.", RegexOption.IGNORE_CASE).containsMatchIn(displayName(it)) }
                val covers = pictures.filter { StoryFiles.coverName(displayName(it)) != null }
                val scenes = pictures.filter { !StoryFiles.isMaster(displayName(it)) } - covers.toSet()
                require(scripts.isNotEmpty() || pictures.isNotEmpty() || videos.isNotEmpty()) { "ไม่พบ story.json หรือภาพในไฟล์ที่เลือก กรุณาเลือก ZIP ชุดงาน หรือ JSON/PNG/JPG" }
                val candidate = scripts.firstOrNull()?.let { contentResolver.openInputStream(it)!!.bufferedReader().use { reader -> JSONObject(reader.readText().removePrefix("\uFEFF")) } }
                if (candidate == null && plan == null && pictures.isNotEmpty()) {
                    pendingRecovery.deleteRecursively(); pendingRecovery.mkdirs()
                    pictures.forEachIndexed { index, uri ->
                        val safeName = displayName(uri).ifBlank { "recovered-$index.img" }
                        contentResolver.openInputStream(uri)!!.use { input -> File(pendingRecovery,safeName).outputStream().use { input.copyTo(it) } }
                    }
                    File(pendingRecovery,"recovery.txt").writeText("กู้ภาพ ${pictures.size} ไฟล์\n" + failedZipEntries.joinToString("\n"))
                    runOnUiThread {
                        importing=false; dialog.dismiss(); render()
                        notice("กู้ภาพที่สมบูรณ์ไว้แล้ว ${pictures.size} ไฟล์ • ZIP ขาด story.json\n\nนำเข้า story.json ผ่านเมนูนำเข้าบทอีกครั้ง แอปจะรวมภาพที่กู้ไว้ให้อัตโนมัติ ไม่ต้องเลือก ZIP ซ้ำ")
                    }
                    return@Thread
                }
                val destinationStory = candidate ?: plan ?: error("ยังไม่มีบท กรุณานำเข้า story.json ก่อน")
                val checkedVideos = videos.map { uri ->
                    val number=StoryFiles.sceneNumber(displayName(uri)) ?: error("วิดีโอต้องชื่อ EP01_SC001.mp4: ${displayName(uri)}")
                    val scene=rows(destinationStory).firstOrNull { it.getInt("ep")==number.first && it.getInt("scene")==number.second } ?: error("วิดีโอไม่ตรงกับบท: ${displayName(uri)}")
                    val temp=File(staging,"checked_videos/${key(scene)}.mp4").apply { parentFile!!.mkdirs() }
                    contentResolver.openInputStream(uri)!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
                    val reader=android.media.MediaMetadataRetriever()
                    try { reader.setDataSource(temp.path); require(reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { it>0 }==true) { "วิดีโออ่านไม่ได้" } } finally { reader.release() }
                    key(scene) to temp
                }
                require(checkedVideos.map { it.first }.distinct().size==videos.size) { "มีวิดีโอฉากซ้ำ" }
                val checkedCovers = covers.map { uri ->
                    val name = StoryFiles.coverName(displayName(uri))!!
                    require(name in coverNames(destinationStory)) { "ปก $name ไม่ตรงกับ EP ในเรื่อง" }
                    val temp = File(staging,"checked/$name.img").apply { parentFile!!.mkdirs() }
                    contentResolver.openInputStream(uri)!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
                    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeFile(temp.path,bounds)
                    val ratio = if (name.endsWith("16x9")) 16.0 / 9 else 9.0 / 16
                    require(bounds.outHeight > 0 && kotlin.math.abs(bounds.outWidth.toDouble()/bounds.outHeight - ratio) < 0.04) { "$name ต้องมีสัดส่วน ${if (name.endsWith("16x9")) "16:9" else "9:16"}" }
                    name to temp
                }
                require(checkedCovers.map { it.first }.distinct().size == covers.size) { "มีไฟล์ปกซ้ำ กรุณาเลือกหนึ่งภาพต่อสัดส่วนต่อ EP" }
                if (candidate != null) validate(candidate)
                if (!confirmed) {
                    runOnUiThread {
                        importing=false; dialog.dismiss()
                        showPackagePreview(destinationStory, files, failedZipEntries) { receivePackage(selected,true) }
                    }
                    return@Thread
                }
                if (candidate != null) {
                    validate(candidate)
                    // Reimporting the same story must retain images already received.
                    val sameStory = plan?.let { old -> old.optString("title") == candidate.optString("title") && old.optString("category") == candidate.optString("category") && rows(old).map { it.toString() } == rows(candidate).map { it.toString() } } == true
                    val folder = if (sameStory) project else File(base, UUID.randomUUID().toString()).apply { mkdirs() }
                    importOriginalReferences(pictures,folder,candidate)
                    importNewMasters(masters, folder, candidate)
                    if (candidate.optString("character_mode","original") == "original") {
                        listOf("gawin","rinlada","mind").forEach { id ->
                            val target=File(folder,"original_masters/$id.master")
                            val source=File(filesDir,"character_masters/$id.master")
                            if(!target.exists() && source.exists()) { target.parentFile!!.mkdirs(); source.copyTo(target) }
                        }
                    }
                    val storyFile = File(folder,"story.json")
                    storyFile.writeText(candidate.toString(2))
                    require(storyFile.isFile && storyFile.length() > 0) { "บันทึก story.json ไม่สำเร็จ" }
                    require(prefs.edit().putString("project",folder.name).commit()) { "ตั้งค่าโครงการปัจจุบันไม่สำเร็จ" }
                    val persisted = JSONObject(File(project,"story.json").readText())
                    validate(persisted)
                    plan = persisted
                    File(project,"package_imported").writeText(System.currentTimeMillis().toString())
                } else {
                    require(plan != null) { "ยังไม่มีบท กรุณานำเข้า story.json หรือ ZIP ที่มีบทก่อน" }
                    importOriginalReferences(pictures,project,plan!!)
                    importNewMasters(masters)
                }
                checkedVideos.forEach { (id,temp) ->
                    val target=File(project,"videos/$id.mp4").apply { parentFile!!.mkdirs() }
                    if(target.exists()) archiveVersion(target,project,id,"video")
                    temp.copyTo(target,overwrite=true)
                }
                checkedCovers.forEach { (name, temp) -> coverFile(name).apply { parentFile!!.mkdirs() }.let { if(it.exists()) archiveVersion(it,project,name,"cover"); temp.copyTo(it,overwrite=true) } }
                runOnUiThread {
                    importing = false; dialog.dismiss(); render()
                    if (candidate != null && plan == null) return@runOnUiThread notice("รับไฟล์แล้วแต่ยังเปิดโครงการไม่ได้ กรุณานำเข้า ZIP อีกครั้ง")
                    if (scenes.isNotEmpty()) importImages(scenes)
                    else if (videos.isNotEmpty()) showImportReceipt()
                    else if (covers.isNotEmpty()) { pendingRecovery.deleteRecursively(); showImportReceipt() }
                    else notice(if (failedZipEntries.isNotEmpty()) "รับส่วนที่สมบูรณ์แล้ว • ข้ามไฟล์ที่อ่านไม่ได้ ${failedZipEntries.size} ไฟล์ กดตรวจงานที่ขาดเพื่อเพิ่มเฉพาะไฟล์" else if (candidate != null) "รับ story.json แล้ว • นำเข้า ZIP ภาพและปกของแต่ละ EP ผ่านเมนู 2 ต่อได้ ไม่ต้องเลือกบทซ้ำ" else "รับภาพ MASTER แล้ว เพิ่มภาพฉากในขั้นตอน 2 ได้เลย")
                }
            } catch (e: Exception) { runOnUiThread { importing = false; dialog.dismiss(); render(); notice("นำเข้าบทและภาพไม่สำเร็จ: ${e.message}") } }
        }.start()
    }
    private val galleryImagesPicker = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) importImages(uris)
    }
    private val imagesPicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) importImages(uris)
    }
    private fun launchSmartImagePicker() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(16))
            background = backdrop(Color.rgb(24, 24, 32), navy, Color.rgb(95, 74, 47))
        }
        panel.addView(TextView(this).apply {
            text = "เลือกภาพหลายภาพพร้อมกัน"
            textSize = DirectorUiMetrics.SECTION
            setTextColor(gold)
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(8))
        })
        panel.addView(TextView(this).apply {
            text = "เลือกแหล่งที่มาของภาพ • รองรับการเลือกหลายภาพ"
            textSize = DirectorUiMetrics.DESCRIPTION
            setTextColor(Color.rgb(210, 220, 238))
            setPadding(0, 0, 0, dp(14))
        })
        val dialog = AlertDialog.Builder(this).setView(panel).create()
        fun addBrowseButton(label: String, top: Int, bottom: Int, onSelect: () -> Unit) {
            panel.addView(Button(this).apply {
                text = label
                textSize = DirectorUiMetrics.MENU
                isAllCaps = false
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                backgroundTintList = null
                background = backdrop(top, bottom)
                minimumHeight = dp(58)
                setOnClickListener { dialog.dismiss(); onSelect() }
            }, LinearLayout.LayoutParams(-1, dp(62)).apply { bottomMargin = dp(12) })
        }
        addBrowseButton("🖼 เลือกภาพจากแกลเลอรี", Color.rgb(27, 126, 218), Color.rgb(10, 71, 158)) {
            galleryImagesPicker.launch("image/*")
        }
        addBrowseButton("📁 เลือกไฟล์จากเครื่อง", Color.rgb(139, 71, 212), Color.rgb(81, 42, 155)) {
            imagesPicker.launch(arrayOf("image/*"))
        }
        panel.addView(Button(this).apply {
            text = "ยกเลิก"
            textSize = DirectorUiMetrics.CARD_TITLE
            isAllCaps = false
            setTextColor(Color.WHITE)
            backgroundTintList = null
            background = backdrop(Color.rgb(76, 79, 91), Color.rgb(48, 51, 62))
            setOnClickListener { dialog.dismiss() }
        }, LinearLayout.LayoutParams(-1, dp(54)))
        dialog.show()
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(resources.displayMetrics.widthPixels - dp(32), -2)
    }
    private val zipPicker = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) { val backup = backupMode; backupMode = false; background { if (backup) contentResolver.openOutputStream(uri)!!.use { StudioArchive.write(project,it,File(filesDir,"short_catalog_ids.json")) } else export(uri) } }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("stand.pendingMasterId", pendingStandMasterId)
        super.onSaveInstanceState(outState)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingStandMasterId = savedInstanceState?.getString("stand.pendingMasterId")
            ?.takeIf { com.pearparinya.automovie.stand.StandCatalog.find(it) != null }
        // Register the update permission launcher after Activity attachment, before STARTED.
        updater = StudioUpdater(this)
        listOf("body_02.png", "body_03.png").forEach { File(cacheDir, "body_template_sources/$it").delete() }
        adoptGeminiProject(intent)
        receiveProductLink(intent)
        val masterError = runCatching { installCharacterMasters() }.exceptionOrNull()
        render()
        if (masterError != null) notice("ติดตั้ง MASTER ตัวละครไม่สำเร็จ กรุณาเปิดแอปอีกครั้ง")
    }
    private fun adoptGeminiProject(incoming: Intent?) {
        val id=incoming?.getStringExtra("gemini_project") ?: return
        if(!Regex("[a-zA-Z0-9-]+").matches(id)) return
        // A notification for an older job must not replace a newer pending project.
        val pending=prefs.getString("pending_kotlin_project",null)
        if(pending!=null) {
            if(pending==id) reconcilePendingKotlinProject()
            return
        }
        if(File(base,"$id/gemini_job/spec.json").isFile && File(base,"$id/story.json").isFile)
            prefs.edit().putString("project",id).commit()
    }
    private fun receiveProductLink(incoming: Intent?) {
        if (incoming?.action != Intent.ACTION_SEND || incoming.type != "text/plain") return
        val shared = incoming.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val link = ProductLinkPolicy.firstUrl(shared)
        if (ProductLinkPolicy.allowed(link)) getSharedPreferences("product_assist", MODE_PRIVATE).edit().putString("shared_link", link).apply()
    }
    override fun onNewIntent(incoming: Intent) {
        super.onNewIntent(incoming); setIntent(incoming); adoptGeminiProject(incoming); receiveProductLink(incoming)
        val shared=if(incoming.action==Intent.ACTION_SEND) ProductLinkPolicy.firstUrl(incoming.getStringExtra(Intent.EXTRA_TEXT).orEmpty()) else ""
        if(shared.isNotBlank() && ProductLinkPolicy.allowed(shared) && ProductAssist.deliverSharedLink(shared)) return
        render()
        if(shared.isNotBlank() && ProductLinkPolicy.allowed(shared)) notice("ได้รับลิงก์แล้ว • เปิดหน้าข้อมูลสินค้าเพื่อเลือกช่อง Affiliate")
    }
    private fun installCharacterMasters() {
        // Install explicitly supplied defaults only when no user image exists.
        val characterDir=File(filesDir,"character_masters").apply { mkdirs() }
        listOf("rinlada","mind").forEach { id ->
            val target=File(characterDir,"$id.master")
            if(!target.exists()) {
                val temp=File(characterDir,"$id.default.pending")
                try {
                    assets.open("character_defaults/$id.jpg").use { input -> temp.outputStream().use { output -> input.copyTo(output) } }
                    val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
                    android.graphics.BitmapFactory.decodeFile(temp.path,bounds)
                    require(bounds.outWidth>0 && bounds.outHeight>0) { "ภาพ MASTER ของ $id อ่านไม่ได้" }
                    if(!target.exists()) check(temp.renameTo(target)) { "บันทึก MASTER ไม่สำเร็จ" }
                } finally { temp.delete() }
            }
        }
        // Preserve existing character libraries and project snapshots during upgrades.
        // Refresh an existing cached copy of Krit's reference after the bundled image changes.
        if(File(filesDir,"master_library/CHAR_141__1000030680.jpg").isFile) {
            masterLibrary.entries().firstOrNull { it.id=="CHAR_141" }?.let { masterLibrary.source(it) }
        }
    }
    override fun onResume() {
        super.onResume()
        pendingStoryWindowActive=true
        pendingStoryShare=null
        pendingReceipt=null
        val receiptPath=prefs.getString("gemini_receipt_pending",null)
        if(receiptPath!=null) {
            prefs.edit().remove("gemini_receipt_pending").apply()
            val receiver=prefs.getString("image_receipt_app","Gemini") ?: "Gemini"
            AlertDialog.Builder(this).setTitle("ผลการรับไฟล์ใน $receiver")
                .setMessage("ตรวจว่ารูปและคำสั่งใน $receiver ครบหรือไม่ การเปิดแอปสำเร็จยังไม่ยืนยันว่ารับครบหรือสร้างภาพแล้ว")
                .setPositiveButton("รับครบแล้ว") { _,_ -> recordGeminiReceipt(receiptPath,"user_confirmed_received") }
                .setNegativeButton("ส่งรูปอีกครั้ง") { _,_ -> recordGeminiReceipt(receiptPath,"user_reported_missing"); retryLastImage() }
                .setNeutralButton("กลับรายการรูป/ซีน") { _,_ ->
                    recordGeminiReceipt(receiptPath,"unverified")
                    if(!returnToImageList()) notice("ยังไม่มีรายการรูป/ซีนที่เปิดไว้ในเรื่องนี้")
                }.showDirector()
        }
        if(receiptPath==null && !importing) restoreSocialPostAfterHandoff()
        storyUiHandler.removeCallbacks(storyPoll)
        storyUiHandler.post(storyPoll)
        if(!importing && !GeminiStoryService.running) updater.checkAutomatically()
    }
    private fun recordGeminiReceipt(path: String, status: String) {
        val file=File(path)
        if(!file.canonicalPath.startsWith(base.canonicalPath+"/")) return
        runCatching { val value=JSONObject(file.readText()); value.put("receipt_status",status).put("receipt_at",System.currentTimeMillis()); file.writeText(value.toString(2)) }
    }
    override fun onPause() {
        storyUiHandler.removeCallbacks(storyPoll)
        // Release the Activity-owned progress window before its decor is detached.
        // The durable pending project and foreground service remain untouched.
        pendingStoryWindowActive=false
        closePendingStoryWindow()
        super.onPause()
    }
    private fun rows(p: JSONObject): List<JSONObject> {
        val result = mutableListOf<JSONObject>()
        val eps = p.getJSONArray("episodes")
        for (i in 0 until eps.length()) {
            val ep = eps.getJSONObject(i)
            val scenes = ep.getJSONArray("scenes")
            for (j in 0 until scenes.length()) result.add(scenes.getJSONObject(j).put("ep", ep.getInt("ep")))
        }
        return result
    }
    private fun key(s: JSONObject) = "EP%02d_SC%03d".format(s.getInt("ep"), s.getInt("scene"))
    private fun image(s: JSONObject) = File(project, "images/${key(s)}.img")
    private fun validate(p: JSONObject) {
        ChannelCatalog.updateLegacyChannel(p)
        require(p.getString("title").isNotBlank()) { "ไม่มีชื่อเรื่อง" }
        val mode = p.optString("character_mode", "original")
        if(mode=="original") require(FlowCast.issues(p).isEmpty()) { FlowCast.issues(p).joinToString("\n") }
        require(mode in listOf("original", "new")) { "รูปแบบตัวละครไม่ถูกต้อง" }
        require(p.getString("category") in (if (mode == "new") otherGenres else ChannelCatalog.acceptedCategories + legacyCategories)) { "หมวดหมู่ไม่ตรงกับรูปแบบช่อง" }
        if (mode == "new") require(p.optString("channel").isNotBlank()) { "กรุณาระบุชื่อช่องในบท" }
        val eps = p.getJSONArray("episodes")
        require(eps.length() > 0) { "ไม่มี EP" }
        if (p.optInt("schema_version", 1) >= 2) {
            require(p.optString("channel").isNotBlank()) { "บทขาดชื่อช่อง" }
            require(p.optString("tagline").isNotBlank()) { "บทขาดคำโปรยเรื่อง" }
            require(p.getInt("episode_count") == eps.length()) { "จำนวน EP ไม่ตรงกับบท" }
            require(p.getInt("scene_count") == (0 until eps.length()).sumOf { eps.getJSONObject(it).getJSONArray("scenes").length() }) { "จำนวนซีนรวมไม่ตรงกับบท" }
        }
        for (i in 0 until eps.length()) {
            val ep = eps.getJSONObject(i)
            require(ep.getInt("ep") == i + 1 || p.optString("export_scope") == "episode" && eps.length() == 1 && ep.getInt("ep") == p.optInt("source_episode")) { "EP ต้องเรียงจาก 1" }
            val scenes = ep.getJSONArray("scenes")
            require(scenes.length() > 0) { "EP ไม่มีฉาก" }
            if (p.optInt("schema_version", 1) >= 2) {
                require(ep.optString("title").isNotBlank()) { "EP ${i + 1} ขาดชื่อตอน" }
                require(ep.optString("tagline").isNotBlank()) { "EP ${i + 1} ขาดคำโปรย" }
                require(ep.getInt("scene_count") == scenes.length()) { "จำนวนซีน EP ${i + 1} ไม่ตรงกับบท" }
            }
            for (j in 0 until scenes.length()) {
                val s = scenes.getJSONObject(j)
                require(s.getInt("scene") == j + 1) { "ฉากต้องเรียงจาก 1 ภายในแต่ละ EP" }
                if (p.optInt("schema_version", 1) >= 3) {
                    require(s.optString("location").isNotBlank() && s.optString("continuity_group").isNotBlank()) { "ฉากขาดสถานที่หรือรหัสเหตุการณ์ต่อเนื่อง" }
                    val cast = s.getJSONArray("characters")
                    require(cast.length() > 0) { "ฉากขาดรายการตัวละคร" }
                    val names = mutableSetOf<String>()
                    for (c in 0 until cast.length()) {
                        val person = cast.getJSONObject(c)
                        require(person.optString("name").isNotBlank() && names.add(person.getString("name"))) { "ชื่อหรือรายการตัวละครไม่ถูกต้อง" }
                        require(person.optString("outfit").isNotBlank()) { "ฉากขาดชุดของ ${person.optString("name")}" }
                        val master = person.optString("master")
                        require(if (mode == "original") FlowCast.matches(p,person) else Regex("^CHARACTER_[0-9]+[.]png$").matches(master)) { "MASTER ไม่ตรงกับตัวละคร ${person.optString("name")}" }
                    }
                }
                for (field in listOf("action", "image_prompt", "flow_prompt")) require(s.getString(field).isNotBlank()) { "ฉากขาด $field" }
            }
        }
    }
    private fun render() {
        val storyFile = File(project, "story.json")
        val loadedStory = runCatching { storyFile.takeIf { it.isFile }?.let { ChannelCatalog.updateLegacyChannel(JSONObject(it.readText())) } }
        plan = loadedStory.getOrNull()
        if (plan?.optString("character_mode","original") == "original") {
            listOf("gawin","rinlada","mind").forEach { id ->
                val target=File(project,"original_masters/$id.master"); val source=File(filesDir,"character_masters/$id.master")
                if(!target.exists() && source.exists()) { target.parentFile!!.mkdirs(); source.copyTo(target) }
            }
        }
        window.statusBarColor = navy
        window.navigationBarColor = navy
        ViewCompat.getWindowInsetsController(window.decorView)?.apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        val isFantasyHome=plan?.let { ChannelFeaturePolicy.hasFantasyTools(it.optString("channel")) } == true
        val scroll = ScrollView(this).apply { background = backdrop(navy,if(isFantasyHome) Color.rgb(46,18,49) else Color.rgb(28,20,56)); isFillViewport = true; clipToPadding = false }
        root = LinearLayout(this).apply { orientation = 1; setPadding(dp(16),dp(12),dp(16),dp(12)) }
        scroll.addView(root)
        val host = LinearLayout(this).apply { orientation = 1; setBackgroundColor(navy) }
        host.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        host.addView(TextView(this).apply {
            text = "Veo 3.1 Lite • ${plan?.optInt("duration_seconds",8) ?: 8} วินาที • ${plan?.optString("aspect_ratio","9:16") ?: "9:16"}\nพัฒนาโดย : นายปริญญา จันทร์จักษุ"
            textSize = DirectorUiMetrics.STATUS; gravity = Gravity.CENTER; setTextColor(muted)
            setPadding(dp(10),dp(2),dp(10),dp(2))
            background = backdrop(navy,navy)
        })
        setContentView(host)
        ViewCompat.setOnApplyWindowInsetsListener(host) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left,bars.top,bars.right,bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(host)
        val hero = ImageView(this).apply {
            setImageResource(R.drawable.cinema_header)
            scaleType=ImageView.ScaleType.FIT_CENTER
            adjustViewBounds=true
            contentDescription="DIRECTOR X • ภาพผู้กำกับในโรงภาพยนตร์"
        }
        hero.maxHeight=dp(160)
        root.addView(hero,LinearLayout.LayoutParams(-1,-2))
        // The header scrolls out with content; avoid changing measured height during scrolling.
        scroll.setOnScrollChangeListener { _,_,y,_,_ ->
            hero.alpha=(1f-y.toFloat()/dp(160).coerceAtLeast(1)).coerceIn(0f,1f)
        }
        val versionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
        }
        val installed = packageManager.getPackageInfo(packageName, 0)
        versionRow.addView(TextView(this).apply {
            text = "DIRECTOR X ${installed.versionName} • Build ${installed.longVersionCode}"
            textSize = DirectorUiMetrics.STATUS
            gravity = Gravity.END
            setTextColor(gold)
        })
        val refreshIcon = TextView(this).apply {
            text = "↻"; textSize = DirectorUiMetrics.CARD_TITLE; setTextColor(Color.rgb(34, 211, 238)); gravity = Gravity.CENTER
        }
        val updateLabel = TextView(this).apply {
            text = "ตรวจสอบ"; textSize = DirectorUiMetrics.STATUS
            setTextColor(Color.rgb(34, 211, 238)); gravity = Gravity.CENTER_VERTICAL
        }
        val updateButton = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(5), 0, dp(5), 0)
            isClickable = true; isFocusable = true
            contentDescription = "ตรวจสอบอัปเดต DIRECTOR X"
            addView(refreshIcon, LinearLayout.LayoutParams(dp(20), dp(42)))
            addView(updateLabel)
            setOnClickListener { updater.check(automatic = false) }
        }
        versionRow.addView(updateButton, LinearLayout.LayoutParams(-2, dp(42)).apply { marginStart = dp(5) })
        var spinning: android.animation.ObjectAnimator? = null
        updater.onStatus = { state ->
            if (state == "checking") {
                refreshIcon.text = "↻"; updateLabel.text = "กำลังตรวจสอบ"
                val color = Color.rgb(34, 211, 238)
                refreshIcon.setTextColor(color); updateLabel.setTextColor(color)
                if (spinning == null) spinning = android.animation.ObjectAnimator.ofFloat(refreshIcon, "rotation", 0f, 360f).apply {
                    duration = 1000L; repeatCount = android.animation.ValueAnimator.INFINITE
                }
                spinning?.start()
            } else {
                spinning?.cancel(); refreshIcon.rotation = 0f
                val color = when (state) {
                    "latest" -> Color.rgb(52, 211, 153)
                    "available" -> Color.rgb(251, 191, 36)
                    else -> Color.rgb(253, 186, 116)
                }
                refreshIcon.setTextColor(color); updateLabel.setTextColor(color)
                when (state) {
                    "latest" -> { refreshIcon.text = "✓"; updateLabel.text = "ล่าสุดแล้ว" }
                    "available" -> { refreshIcon.text = "↓"; updateLabel.text = "อัปเดตใหม่" }
                    else -> { refreshIcon.text = "↻"; updateLabel.text = "ลองอีกครั้ง" }
                }
            }
        }
        root.addView(versionRow, LinearLayout.LayoutParams(-1, -2))
        
        flowHome()
    }
    private fun splitActions(left: String, right: String, leftAction: () -> Unit, rightAction: () -> Unit, colors: List<IntArray> = listOf(menuColors[1], menuColors[2])) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned=false
            layoutParams = LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(3); bottomMargin = dp(3) }
        }
        listOf(left to leftAction, right to rightAction).forEachIndexed { index, item ->
            row.addView(Button(this).apply {
                text = item.first; isAllCaps = false; textSize = DirectorUiMetrics.DESCRIPTION
                setTextColor(gold); setTypeface(null,Typeface.BOLD); gravity = Gravity.CENTER
                minWidth = 0; minimumWidth = 0; minHeight = dp(48); minimumHeight = dp(48)
                setPadding(dp(4),dp(5),dp(4),dp(5))
                backgroundTintList = null
                background = backdrop(Color.rgb(25,25,28),Color.rgb(19,19,22),Color.rgb(63,55,39))
                layoutParams = LinearLayout.LayoutParams(0,-1,1f).apply { if (index == 0) marginEnd = dp(3) else marginStart = dp(3) }
                setOnClickListener { if (!importing) item.second() }
            })
        }
        root.addView(row)
    }
    private fun testImageMenu() {
        choiceMenu("🖼️ ทดลองสร้างรูป 1 ภาพ", listOf("🎭 ตัวละครเดิม • เลือกคนที่ต้องการ", "✨ ตัวละครสมมุติ • ใช้รูปผมหรือสร้างคนใหม่")) { choice ->
            if (choice == 0) chooseNamedCharacterGrid("🎭 เลือกตัวละครในภาพ", listOf("👨 กวิน • คนเดียว" to File(filesDir,"character_masters/gawin.master"), "👩 รินรดา • คนเดียว" to File(filesDir,"character_masters/rinlada.master"), "👩 เมย์ • คนเดียว" to File(filesDir,"character_masters/mind.master"), "👥 ทั้ง 3 คนในภาพเดียว" to null)) { index ->
                val keys = listOf("gawin", "rinlada", "mind")
                val selected = if (index == 3) keys else listOf(keys[index])
                choiceMenu("🖼️ เลือกวิธีทดสอบ", listOf("🎯 คงตัวละครและชุดเดิม • สถานที่อัตโนมัติ", "👗 เปลี่ยนชุดและฉาก") + if (selected.size == 1) listOf("🧵 เปลี่ยนชุดอย่างเดียว • คงท่าและฉาก") else emptyList()) { mode ->
                    if(mode==0) sendTestImage(selected,preserveMaster=true) else choiceMenu("กิจกรรมสำหรับทดสอบ",listOf("ประชุม","อยู่บ้าน","เข้านอน","ท่องเที่ยว")) { activity ->
                        sendTestImage(selected,preserveMaster=false,wardrobeOnly=mode==2,testActivity=listOf("meeting","home","sleep","casual")[activity])
                    }
                }
            }
            else choiceMenu("✨ ตัวละครสมมุติ", listOf("👨 ใช้รูปผม • เปลี่ยนชุดและฉากอัตโนมัติ", "✨ สร้างคนใหม่")) { mode ->
                if (mode == 0) personalTestImageMenu()
                else sendFictionalCharacterTest()
            }
        }
    }
    private fun sendFictionalCharacterTest() {
        val references = listOf("gawin" to "GAWIN_MASTER", "rinlada" to "RINLADA_MASTER", "mind" to "MIND_MASTER")
        val available = references.filter { File(filesDir,"character_masters/${it.first}.master").exists() }
        if (available.size != references.size) return notice("ภาพ MASTER ทั้ง 3 คนยังไม่ครบ กรุณาเพิ่มต้นฉบับตัวละครก่อนทดสอบ")
        val last = prefs.getInt("fictional_reference_last",-1)
        val candidates = available.indices.filter { it != last }
        val index = candidates.random()
        prefs.edit().putInt("fictional_reference_last",index).apply()
        val (key,label) = available[index]
        val filename = masterExportName(File(filesDir,"character_masters/$key.master"),false) ?: return notice("อ่านภาพต้นแบบไม่ได้")
        val location = nextTestLocation()
        val command = ImagePromptPolicy.newCharacter("$filename ($label)",location)
        shareText(command,useNewMasters=false,selectedMasterKeys=listOf(key))
    }
    private val personalTestPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val temporary = File(filesDir, "personal_test_reference.tmp")
            try {
                contentResolver.openInputStream(uri)?.use { input ->
                    temporary.outputStream().use { input.copyTo(it) }
                } ?: error("เปิดภาพไม่ได้")
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(temporary.path, bounds)
                require(bounds.outWidth > 0 && bounds.outHeight > 0) { "ไฟล์นี้ไม่ใช่ภาพที่อ่านได้" }
                require(temporary.renameTo(File(filesDir, "personal_test_reference.master"))) { "บันทึกภาพไม่ได้" }
                sendPersonalTestImage()
            } catch (e: Exception) {
                temporary.delete()
                notice("รับรูปผมไม่สำเร็จ: ${e.message}")
            }
        }
    }
    private fun personalTestImageMenu() {
        val reference = File(filesDir, "personal_test_reference.master")
        if (!reference.exists()) {
            try {
                assets.open("test_references/PARINYA_REFERENCE.png").use { input ->
                    reference.outputStream().use { input.copyTo(it) }
                }
            } catch (e: Exception) {
                reference.delete()
                notice("เตรียมรูปเริ่มต้นไม่สำเร็จ: ${e.message}")
                return
            }
            sendPersonalTestImage()
            return
        }
        choiceMenu("👨 รูปผมสำหรับทดสอบ", listOf("🖼️ ใช้รูปที่บันทึกไว้ • สร้างภาพทดสอบ", "📷 เปลี่ยนรูปผม")) { choice ->
            if (choice == 0) sendPersonalTestImage()
            else personalTestPicker.launch(arrayOf("image/*"))
        }
    }
    private fun sendPersonalTestImage() {
        try {
            val reference = File(filesDir, "personal_test_reference.master")
            if (!reference.exists()) {
                personalTestPicker.launch(arrayOf("image/*"))
                return
            }
            val outfits = listOf("เสื้อโปโลสีกรมท่าพอดีตัวกับกางเกงขายาวสีเบจ", "เสื้อเชิ้ตสีเทาอ่อนพับแขนกับกางเกงขายาวสีดำ", "เสื้อยืดสีขาวกับเสื้อคลุมสีน้ำตาลและกางเกงขายาวสีครีม")
            val last = prefs.getInt("personal_test_outfit_last", -1)
            val index = outfits.indices.filter { it != last }.random()
            prefs.edit().putInt("personal_test_outfit_last", index).apply()
            val location = nextTestLocation()
            val command = ImagePromptPolicy.scene(
                "ปริญญา → PARINYA_REFERENCE | ชุด: ${outfits[index]}", location,
                "กำลังจัดผักสดลงชามบนโต๊ะเตรียมอาหาร สีหน้าเป็นมิตร",
                source="ภาพ PARINYA_REFERENCE ที่แนบ", framing="เห็นศีรษะถึงต้นขาและมือที่กำลังทำงาน")
            shareText(command, useNewMasters = false, includeMasters = false,
                referenceImages = listOf("PARINYA_REFERENCE" to reference))
        } catch (e: Exception) {
            notice("เตรียมภาพอ้างอิงไม่สำเร็จ: ${e.message}")
        }
    }
    private fun nextTestLocation(): String {
        val places = listOf(
            "ครัวบ้านสไตล์ญี่ปุ่น ตู้ไม้สีอ่อน หน้าต่างชมสวนหิน แสงเช้า",
            "ระเบียงบ้านริมสวน โต๊ะเตรียมอาหารไม้และเตาพกพา มีต้นไม้และแสงธรรมชาติ",
            "ครัวร้านกาแฟเล็ก ผนังอิฐ ชั้นวางถ้วยและเคาน์เตอร์เตรียมอาหาร",
            "ห้องเรียนทำอาหาร โต๊ะสเตนเลส อุปกรณ์เรียบร้อย หน้าต่างรับแสงกลางวัน",
            "ลานทำอาหารในสวนชนบท ซุ้มไม้ โต๊ะเตรียมอาหาร มีแปลงผักด้านหลัง",
            "ครัวบ้านพักริมทะเล ตู้สีขาว หน้าต่างมองเห็นทะเล แสงบ่ายนุ่ม",
            "ครัวกระท่อมบนภูเขา เคาน์เตอร์ไม้ หน้าต่างมองเห็นต้นสน แสงธรรมชาติ",
            "ครัวบนดาดฟ้าอาคาร โต๊ะเตรียมอาหาร เตาพกพา มีสวนกระถางและวิวเมือง"
        )
        val last = prefs.getInt("test_location_last", -1)
        val used = prefs.getStringSet("test_location_used", emptySet()).orEmpty()
            .mapNotNull { it.toIntOrNull() }.filter { it in places.indices }.toSet()
        val available = places.indices.filter { it !in used }
        val round = if (available.isEmpty()) emptySet<Int>() else used
        val choices = (if (available.isEmpty()) places.indices.toList() else available).filter { it != last }
        val index = choices.random()
        prefs.edit().putInt("test_location_last", index)
            .putStringSet("test_location_used", (round + index).map { it.toString() }.toSet()).apply()
        return places[index]
    }
    private fun sendTestImage(selectedKeys: List<String>, preserveMaster: Boolean, wardrobeOnly: Boolean = false, testActivity: String = "home") {
        val cast = listOf("gawin" to "กวิน", "rinlada" to "รินรดา", "mind" to "เมย์")
        val selected = cast.filter { it.first in selectedKeys }
        require(selected.isNotEmpty())
        if (selected.any { !File(filesDir,"character_masters/${it.first}.master").exists() }) {
            AlertDialog.Builder(this).setTitle("เพิ่มภาพ MASTER ก่อนทดสอบ")
                .setMessage("ต้องมีต้นฉบับของ ${selected.joinToString { it.second }} เพื่ออ้างอิงเอกลักษณ์และใบหน้า")
                .setPositiveButton("เพิ่มภาพตัวละคร") { _,_ -> characterMasters() }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
            return
        }
        val scene = JSONObject().put("activity",testActivity).put("story_day","TEST_DAY01").put("wardrobe_event","TEST_$testActivity")
        val characters = JSONArray()
        val actions = mutableListOf<String>()
        val details = mutableListOf<String>()
        val references = mutableListOf<Pair<String,File>>()
        for ((key, name) in selected) {
            if (StoryIdentity.keyFor(name) != key) { notice("จับคู่ตัวละครกับ MASTER ไม่ได้"); return }
            val source = File(filesDir,"character_masters/$key.master")
            val masterName = masterExportName(source, false)
            if (masterName == null || !StoryIdentity.matchesMaster(name, masterName)) {
                notice("อ่านภาพ MASTER ของ $name ไม่ได้ กรุณาเพิ่มภาพต้นฉบับใหม่"); return
            }
            val outfit = if (preserveMaster) "คงเครื่องแต่งกายจาก MASTER ของคนนี้" else WardrobeTimeline.resolve(WardrobeBeat(key,"TEST_DAY01","TEST_$testActivity",testActivity,"",""),emptyList())
            val action = if (preserveMaster) "$name คงท่าทาง สีหน้า สายตา และกิจกรรมตาม MASTER ของตนเอง" else when(testActivity) {
                "meeting" -> "$name ยืนถือแฟ้มเอกสารข้างโต๊ะประชุม สีหน้าตั้งใจ"
                "sleep" -> "$name นั่งบนขอบเตียงเตรียมเข้านอน สีหน้าผ่อนคลาย"
                "home" -> "$name นั่งพักบนโซฟา ถือแก้วน้ำ"
                else -> "$name นั่งพักที่โต๊ะร้านอาหารริมทะเล"
            }
            characters.put(JSONObject().put("name", name).put("master", masterName).put("outfit", outfit))
            actions.add(action)
            details.add("$name → $masterName | ${promptProfile(key,source)} | ชุด: $outfit")
            references.add(masterName.substringBeforeLast('.') to source)
        }
        scene.put("characters", characters)
        val location = if(preserveMaster) nextTestLocation() else when(testActivity) {
            "meeting" -> "ห้องประชุมสำนักงานทันสมัยตอนเช้า"
            "sleep" -> "ห้องนอนตอนกลางคืน แสงโคมไฟหัวเตียง"
            "home" -> "ห้องนั่งเล่นตอนบ่าย"
            else -> "ร้านอาหารริมทะเลตอนบ่าย"
        }
        val command = when {
            wardrobeOnly -> ImagePromptPolicy.edit("ภาพ MASTER", "เครื่องแต่งกายเป็นชุดต่อไปนี้ โดยให้ทรงชุดพอดีกับรูปร่างเดิม\n${details.joinToString("\n")}", cast=selected.joinToString { it.second })
            preserveMaster && selected.size == 1 -> ImagePromptPolicy.edit("ภาพ MASTER", "ฉากหลังเป็น $location", cast=details.joinToString("\n"))
            else -> ImagePromptPolicy.scene(details.joinToString("\n"), location,
                if (preserveMaster) "จัดแต่ละคนในภาพเดียว ให้ทำกิจกรรมตาม MASTER รายคน" else actions.joinToString("; "), lighting=if(testActivity=="sleep") "แสงนุ่มจากโคมไฟในเวลากลางคืน" else "แสงธรรมชาติตามเวลาในฉาก",changeWardrobe=!preserveMaster)
        }
        shareText(command,includeMasters=false,referenceImages=references)
    }
    private fun stepCard(number: Int, icon: String, title: String, detail: String, enabled: Boolean = true, completed: Boolean = false, currentStep: Int, statusText: String? = null, action: () -> Unit) {
        val active = enabled && !completed && number == currentStep
        val status = statusText ?: if (completed) "เสร็จแล้ว" else if (enabled) "พร้อมใช้งาน" else "รอข้อมูลขั้นตอนก่อนหน้า"
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1,-2)
        }
        row.addView(object : android.view.View(this) {
            private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(canvas: android.graphics.Canvas) {
                super.onDraw(canvas)
                val x = width / 2f; val y = height / 2f; val radius = dp(14).toFloat()
                paint.strokeWidth = dp(if (number <= currentStep) 4 else 2).toFloat()
                if (number > 1) { paint.color=if(number<=currentStep) electricBlue else Color.rgb(74,87,108); canvas.drawLine(x,0f,x,y-radius,paint) }
                if (number < 3) { paint.color=if(number<currentStep) electricBlue else Color.rgb(74,87,108); canvas.drawLine(x,y+radius,x,height.toFloat(),paint) }
                if (active) { paint.color=Color.argb(70,42,220,255); canvas.drawCircle(x,y,dp(18).toFloat(),paint) }
                paint.color = if (completed || active) electricBlue else Color.rgb(85,102,125)
                canvas.drawCircle(x,y,radius,paint)
                paint.color = if (active || completed) Color.WHITE else muted
                paint.textSize = dp(12).toFloat(); paint.textAlign = android.graphics.Paint.Align.CENTER
                paint.typeface = Typeface.create(Typeface.DEFAULT,Typeface.BOLD)
                canvas.drawText(number.toString(),x,y-(paint.ascent()+paint.descent())/2,paint)
            }
        }, LinearLayout.LayoutParams(dp(34),-1).apply { marginEnd = dp(10) })
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16),dp(15),dp(16),dp(15))
            background = backdrop(if (active) Color.rgb(18,51,88) else Color.rgb(24,31,47), if (active) Color.rgb(28,23,67) else Color.rgb(17,23,37), if (active) cyan else if (completed) Color.rgb(57,112,157) else Color.rgb(67,76,94))
            layoutParams = LinearLayout.LayoutParams(0,-2,1f).apply { topMargin = dp(6); bottomMargin = dp(6) }
            minimumHeight = dp(108)
            isEnabled = enabled; isClickable = enabled; isFocusable = enabled
            val attribute = android.util.TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackground,attribute,true)
            foreground = getDrawable(attribute.resourceId)
            contentDescription = "ขั้นตอน $number $title $status $detail"
            setOnClickListener { if (enabled && !importing) action() else if (importing) Toast.makeText(this@StudioActivity,"กำลังนำเข้าภาพ กรุณารอสักครู่",Toast.LENGTH_SHORT).show() }
        }
        card.addView(TextView(this).apply {
            text = "ขั้นตอน $number  •  $status"; textSize = DirectorUiMetrics.STATUS
            setTextColor(if(completed || active) cyan else muted)
            setTypeface(null,Typeface.BOLD)
        })
        card.addView(TextView(this).apply {
            text = "$title  ${if (completed) "✓" else if (enabled) "›" else "🔒"}"; textSize = DirectorUiMetrics.CARD_TITLE
            setTypeface(null,Typeface.BOLD); setTextColor(if(enabled || completed) ice else muted)
            setPadding(0,dp(7),0,0)
        })
        card.addView(TextView(this).apply {
            text = detail; textSize = DirectorUiMetrics.STATUS; setTextColor(if(enabled || completed) Color.rgb(185,198,218) else Color.rgb(112,120,137)); setPadding(0,dp(6),0,0)
        })
        row.addView(card)
        root.addView(row)
    }
    private fun toolsMenu() {
        choiceMenu("⚙️ ตัวเลือก", listOf("🎭 ภาพต้นฉบับตัวละคร", "🔎 ดูภาพและบทในเรื่องนี้", "📚 เลือกเรื่องที่บันทึก", "🎬 ส่งคำสั่งภาพทั้งเรื่อง", "💡 วิธีใช้งาน", "📝 คำสั่งภาพ: ${if(detailedImageProfiles) "พร้อมข้อมูลละเอียด" else "กระชับตามต้นแบบ"}")) { index ->
            when (index) {
                0 -> characterMasters()
                1 -> review()
                2 -> {
                    val folders = base.listFiles()?.filter { File(it,"story.json").exists() } ?: emptyList()
                    choiceMenu("📚 เรื่องของคุณ", folders.map { "📖 " + JSONObject(File(it,"story.json").readText()).getString("title") }) { i -> prefs.edit().putString("project",folders[i].name).apply(); render() }
                }
                5 -> { prefs.edit().putBoolean("detailed_image_profiles",!detailedImageProfiles).apply(); notice(if(detailedImageProfiles) "เพิ่มข้อมูลโปรไฟล์ในคำสั่งภาพแล้ว" else "ใช้คำสั่งภาพกระชับตามต้นแบบแล้ว") }
                3 -> wholeStoryCommands()
                4 -> notice("1. สร้างเรื่อง: ตรวจ MASTER เลือกช่องและแนว ส่งคำสั่งไป ChatGPT แล้วส่งข้อความใน ChatGPT เพื่อเริ่มสร้างบทและภาพ\n\n2. รับบทและภาพ: ดาวน์โหลดและนำเข้า story.json ก่อน จากนั้นนำเข้า ZIP ภาพและปกของแต่ละ EP ผ่านเมนู 2 เพิ่มต่อทีละ EP ได้ ไม่ต้องเลือกบทซ้ำ ตรวจงานที่ขาดก่อนทำวิดีโอ\n\n3. ทำวิดีโอ: ใช้ภาพฉากและคำสั่งใน Flow / Veo สร้างคลิปเอง ดาวน์โหลด MP4 แล้วนำไปตัดต่อในโปรแกรมภายนอก\n\nแอปเปิดบริการภายนอกและจัดไฟล์ ผู้ใช้ต้องส่งข้อความใน ChatGPT และอัปโหลดภาพใน Flow เอง")
            }
        }
    }

    private fun label(value: String, size: Int, bold: Boolean = false) {
        root.addView(TextView(this).apply {
            text = value; textSize = size.toFloat(); setTextColor(if (bold) gold else muted)
            setPadding(dp(4),dp(4),dp(4),dp(4)); if (bold) setTypeface(null, Typeface.BOLD)
        })
    }
    private fun button(value: String, primary: Boolean = true, action: () -> Unit) {
        val colors = when {
            !primary -> if (value.contains("Update")) menuColors[3] else if (value.contains("ปก")) menuColors[1] else menuColors[4]
            value.startsWith("①") -> intArrayOf(Color.rgb(255,204,86),Color.rgb(255,174,38))
            value.startsWith("②") -> intArrayOf(Color.rgb(42,153,246),Color.rgb(27,101,211))
            value.startsWith("③") -> intArrayOf(Color.rgb(164,96,246),Color.rgb(111,65,209))
            value.startsWith("④") -> intArrayOf(Color.rgb(40,220,164),Color.rgb(10,183,133))
            value.startsWith("⑤") -> intArrayOf(Color.rgb(35,205,216),Color.rgb(14,163,182))
            else -> intArrayOf(Color.rgb(255,203,81),Color.rgb(255,166,39))
        }
        val darkText = !value.startsWith("②") && !value.startsWith("③")
        root.addView(Button(this).apply {
            text = value; isAllCaps = false; textSize = if (primary) DirectorUiMetrics.PRIMARY else DirectorUiMetrics.DESCRIPTION
            setTypeface(null,if (primary) Typeface.BOLD else Typeface.NORMAL)
            setTextColor(if (primary) navy else gold)
            backgroundTintList = null
            background = if (primary) backdrop(gold,Color.rgb(208,151,54)) else backdrop(Color.rgb(25,25,28),Color.rgb(19,19,22),Color.rgb(63,55,39))
            elevation = dp(if (primary) 3 else 0).toFloat()
            minHeight = dp(48); minimumHeight = minHeight
            layoutParams = LinearLayout.LayoutParams(-1,-2).apply { setMargins(0,dp(4),0,dp(4)) }
            setPadding(dp(10),dp(6),dp(10),dp(6))
            setOnClickListener { if (!importing) action() else Toast.makeText(this@StudioActivity,"กำลังนำเข้าภาพ กรุณารอสักครู่",Toast.LENGTH_SHORT).show() }
        })
    }
    private fun showPackagePreview(story: JSONObject, files: List<Uri>, warnings: List<String>, confirm: () -> Unit) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16),dp(16),dp(16),dp(12))
            background = backdrop(navy,Color.rgb(35,18,55),gold)
        }
        fun text(parent: LinearLayout, value: String, color: Int = ice, size: Float = 13f): TextView = TextView(this).apply {
            this.text=value; textSize=size; setTextColor(color); setPadding(0,dp(5),0,dp(5)); parent.addView(this)
        }
        text(panel,"ตรวจชุดไฟล์ก่อนนำเข้า",gold,20f)
        text(panel,story.optString("title"),ice,16f)
        val names=files.map { displayName(it) }
        val sceneCount=names.count { StoryFiles.sceneNumber(it)!=null && !it.endsWith(".mp4",true) }
        val coverCount=names.count { StoryFiles.coverName(it)!=null }
        text(panel,"เลือกครั้งนี้ • บท ${names.count { it.equals("story.json",true) }} • ภาพ $sceneCount • ปก $coverCount",cyan)
        text(panel,"ตามบททั้งหมด • ${story.getJSONArray("episodes").length()} EP • ${rows(story).size} ฉาก • ${coverNames(story).size} ปก",muted)
        val list=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        val scroll=ScrollView(this).apply { isVerticalScrollBarEnabled=true; isScrollbarFadingEnabled=false; addView(list) }
        panel.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        val episodes=story.getJSONArray("episodes")
        for(i in 0 until episodes.length()) {
            val ep=episodes.getJSONObject(i); val number=ep.getInt("ep")
            val selected=names.filter { StoryFiles.sceneNumber(it)?.first==number || StoryFiles.coverName(it)?.startsWith("EP%02d_".format(number))==true }
            val card=LinearLayout(this).apply { orientation=1; setPadding(dp(12),dp(8),dp(12),dp(8)); background=backdrop(Color.rgb(21,42,65),Color.rgb(30,24,54),Color.rgb(65,94,126)); layoutParams=LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8) } }
            val heading=text(card,"EP %02d • %s  ▾".format(number,ep.optString("title")),gold,15f)
            text(card,"เลือก ${selected.size} ไฟล์ • บท ${ep.getJSONArray("scenes").length()} ฉาก")
            val detail=text(card,selected.joinToString("\n").ifBlank { "ยังไม่ได้เลือกไฟล์ของ EP นี้" })
            detail.visibility=android.view.View.GONE
            heading.isFocusable=true; heading.setOnClickListener { detail.visibility=if(detail.visibility==android.view.View.GONE) android.view.View.VISIBLE else android.view.View.GONE }
            list.addView(card)
        }
        val other=names.filter { StoryFiles.sceneNumber(it)==null && StoryFiles.coverName(it)==null }
        if(other.isNotEmpty()) text(list,other.joinToString("\n"),muted)
        if(warnings.isNotEmpty()) text(list,"ข้อควรตรวจ\n"+warnings.joinToString("\n"),gold)
        text(list,"ภาพฉากซ้ำจะถามก่อนแทน • ปกที่ซ้ำเก็บเวอร์ชันเดิม\nหลังบันทึกจะตรวจจำนวนที่ยังขาด",muted)
        val dialog=AlertDialog.Builder(this).setView(panel).create()
        val actions=LinearLayout(this).apply { orientation=0 }
        listOf("ยกเลิก","ยืนยันนำเข้า").forEachIndexed { index,label ->
            actions.addView(Button(this).apply {
                text=label; isAllCaps=false; setTextColor(if(index==1) navy else ice); backgroundTintList=null
                background=if(index==1) backdrop(gold,Color.rgb(214,154,54)) else backdrop(navy,navy,Color.rgb(95,110,137))
                layoutParams=LinearLayout.LayoutParams(0,-2,1f).apply { setMargins(dp(3),dp(8),dp(3),0) }
                setOnClickListener { isEnabled=false; dialog.dismiss(); if(index==1) confirm() }
            })
        }
        panel.addView(actions)
        dialog.show(); dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(resources.displayMetrics.widthPixels-dp(24),(resources.displayMetrics.heightPixels*0.82).toInt())
    }
    private fun showImportReceipt(batchSummary: String = "") {
        val story=plan ?: return
        val issues=FlowProductionPack.issues(story)
        val text=batchSummary+"\nเรื่อง: ${story.optString("title")}\n${story.getJSONArray("episodes").length()} EP • ${rows(story).size} ซีน\n"+
            if(issues.isEmpty()) "บทพร้อมส่งออกคำสั่ง Flow • ไม่ต้องมีภาพฉากก่อน" else "ตรวจข้อมูลก่อนส่งออก:\n"+issues.take(12).joinToString("\n")
        AlertDialog.Builder(this).setTitle("นำเข้าไฟล์แล้ว").setMessage(text)
            .setPositiveButton("กลับหน้าหลัก") { _,_ -> render() }.showDirector()
    }
    private fun notice(text: String) = showMenuNotice(text, takeMenuBack())

    private fun showMenuNotice(text: String, back: (() -> Unit)?) {
        val dialog = AlertDialog.Builder(this).setIcon(R.drawable.studio_movie).setMessage(DirectorThaiUi.explainNotice(text))
            .setPositiveButton("ตกลง") { _, _ -> back?.invoke() }.showDirector()
        dialog.setOnCancelListener { back?.invoke() }
    }
    private fun background(block: () -> Unit) {
        importing = true
        val dialog = AlertDialog.Builder(this).setIcon(R.drawable.studio_movie).setMessage("กำลังจัดไฟล์…").setCancelable(false).showDirector()
        Thread {
            try { block(); runOnUiThread { importing = false; dialog.dismiss(); render(); notice("เสร็จเรียบร้อย") } }
            catch (e: Exception) { File(filesDir,"last_error.txt").writeText("${java.util.Date()}\n${e.stackTraceToString()}"); runOnUiThread { importing = false; dialog.dismiss(); notice("ดำเนินการไม่สำเร็จ: ${e.message}") } }
        }.start()
    }
    private fun masterExportName(source: File, useNewMasters: Boolean): String? {
        if (!source.isFile) return null
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(source.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val extension = when (bounds.outMimeType) { "image/jpeg" -> "jpg"; "image/webp" -> "webp"; else -> "png" }
        val name = if (useNewMasters) source.nameWithoutExtension else source.nameWithoutExtension + "_MASTER"
        return "${name.uppercase()}.$extension"
    }
    private fun offerFlowTranslation(story: JSONObject,scene: JSONObject,spec: FlowSceneSpec,camera: String,silent: Boolean) {
        val providers=StoryProvider.eligible(this).filter { it.hasKey(this) }
        val fields=ShortFlowPrompt.untranslatedFields(spec,camera).joinToString(" / ").ifBlank { "คำกำกับฉาก" }
        val request = AlertDialog.Builder(this).setTitle("เตรียมคำสั่ง Flow")
            .setMessage("$fields ยังมีภาษาไทย ต้องแปลเป็นอังกฤษก่อนคัดลอก • บทพูด/บรรยายภาษาไทยคงเดิม\n\nใช้ AI แปลเฉพาะคำกำกับ แล้วตรวจผลก่อนคัดลอก (ใช้โควตา API) หรือเลือกแก้ด้วยตนเอง")
            .setPositiveButton("ให้ AI แปล", null)
            .setNeutralButton("แก้ซีนเอง") { _,_ -> editScene(scene) }
            .setNegativeButton("ยกเลิก", null).showNavigationDirector()
        request.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if(providers.isEmpty()) { notice("ยังไม่มี API ที่เลือกและตั้งคีย์ไว้ กรุณาตั้งค่า API หรือแก้ซีนด้วยตนเอง"); return@setOnClickListener }
                val projectId=project.name; val snapshot=scene.toString()
                val stopped=java.util.concurrent.atomic.AtomicBoolean(false)
                val active=java.util.concurrent.atomic.AtomicReference<StoryTextClient?>(null)
                val loading=AlertDialog.Builder(this).setMessage("กำลังแปลคำกำกับฉาก • บทพูดคงเดิม").setNegativeButton("หยุด",null).showDirector()
                loading.setOnDismissListener { stopped.set(true); active.get()?.cancel() }
                Thread {
                    var value: Pair<FlowSceneSpec,String>?=null
                    for(provider in providers) {
                        if(stopped.get()) break
                        val answer=runCatching { val client=StoryClientFactory.create(provider,provider.key(this),provider.model(this),{ stopped.get() },automaticRetry=false,context=this@StudioActivity); active.set(client); if(stopped.get()) throw java.util.concurrent.CancellationException(); client.generate(FlowEnglishDirections.prompt(spec),FlowEnglishDirections.schema()) }.getOrNull() ?: continue
                        val translated=runCatching { FlowEnglishDirections.apply(spec,answer) }.getOrNull() ?: continue
                        val command=runCatching { ShortFlowPrompt.build(translated,camera,silent) }.getOrNull() ?: continue
                        value=translated to command; break
                    }
                    val result=value
                    runOnUiThread {
                        if(stopped.get() || !loading.isShowing || !request.isShowing || isFinishing || isDestroyed) return@runOnUiThread
                        active.set(null); loading.dismiss()
                        if(project.name!=projectId || plan!==story || scene.toString()!=snapshot) { notice("ซีนเปลี่ยนระหว่างแปล กรุณาลองใหม่"); return@runOnUiThread }
                        if(result==null) { notice("ยังแปลคำกำกับไม่ได้ • ตรวจ API หรือกดแก้ซีนด้วยตนเอง • ไม่มีการเปลี่ยนบท"); return@runOnUiThread }
                        val text="ตรวจคำแปลเทียบกับบทก่อนคัดลอก • การแปลนี้ไม่แก้บทที่บันทึก\n\nการกระทำเดิม: ${spec.action}\n\nคำแปล: ${result.first.action}\n\nตำแหน่งและเสื้อผ้า (ตรวจให้ตรงกับภาพ): ${result.first.cast.mapIndexed { i,p -> "Character ${i+1}: ${p.position}, ${ShortFlowPrompt.clothing(p).ifBlank { "ไม่ระบุเสื้อ" }} (เดิม: ${ShortFlowPrompt.clothing(spec.cast[i]).ifBlank { "ไม่ระบุ" }})" }.joinToString("; ")}\n\nเสียงฉาก: ${result.first.sound.ifBlank { "ไม่มี" }}\n\nบทพูด/บรรยายภาษาไทยคงเดิม\n\n${result.second}"
                        AlertDialog.Builder(this).setTitle("ตรวจคำแปลก่อนคัดลอก").setView(ScrollView(this).apply { addView(TextView(context).apply { setPadding(dp(18),dp(12),dp(18),dp(12)); this.text=text; setTextIsSelectable(true) }) })
                            .setPositiveButton("คัดลอกคำสั่ง Flow") { _,_ -> request.dismiss(); copyCommand(result.second) }.setNegativeButton("ย้อนกลับ",null).showDirector()
                    }
                }.start()
        }
    }
    private fun wardrobeSourceKey(projectName: String, id: String, digest: String, person: JSONObject): String {
        val outfitDigest=MasterLibrary.digest(person.optString("outfit").trim().toByteArray(Charsets.UTF_8))
        return "wardrobe_source_v2_${projectName}_${referenceId(id)}_${digest}_${outfitDigest}"
    }
    private fun previewImageReferences(task: SimpleProductionCommands.Task, references: List<Pair<String,File>>, labels: Map<String,String>) {
        val masterDigests=runCatching { references.take(task.references.size).associate { (id,file) -> id to MasterLibrary.digest(file.readBytes()) } }
            .getOrElse { notice("อ่าน MASTER ไม่ได้ กรุณาตรวจไฟล์ก่อนส่ง"); return }
        val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(12),dp(12),dp(12),dp(12)) }
        fun stepLabel(number: String, title: String) = TextView(this).apply {
            text="❶❷❸"[number.toInt()-1].toString()+"  "+title
            textSize=DirectorUiMetrics.PRIMARY; setTextColor(Color.rgb(255,193,69)); setTypeface(null,Typeface.BOLD)
            setPadding(dp(12),dp(12),dp(12),dp(6))
        }
        val referenceMode=Spinner(this).apply {
            adapter=ArrayAdapter(this@StudioActivity,android.R.layout.simple_spinner_dropdown_item,listOf("ภาพครอปใบหน้า + ภาพสามมุมมอง", "ภาพครอปใบหน้าอย่างเดียว", "MASTER + ภาพฉากที่ตรวจผ่าน", "MASTER ต้นฉบับเท่านั้น • สำหรับซีนหลายคน", "MASTER ทุกคน + เลือก FACE DETAIL ตามจำนวนภาพ"))
            setSelection(if(task.references.size>=5) 4 else prefs.getInt("image_reference_mode_${project.name}",0).coerceIn(0,4))
        }
        val imageOrder=Spinner(this).apply {
            adapter=ArrayAdapter(this@StudioActivity,android.R.layout.simple_spinner_dropdown_item,listOf("ภาพสามมุม → ภาพครอป", "ภาพครอป → ภาพสามมุม"))
            setSelection(prefs.getInt("image_attachment_order",0).coerceIn(0,1))
        }
        val transferOrder=Spinner(this).apply {
            adapter=ArrayAdapter(this@StudioActivity,android.R.layout.simple_spinner_dropdown_item,listOf("คำสั่ง → ภาพ", "ภาพ → คำสั่ง"))
            setSelection(prefs.getInt("image_transfer_order",0).coerceIn(0,1))
        }
        panel.addView(stepLabel("1","เลือกภาพอ้างอิง")); panel.addView(referenceMode)
        panel.addView(stepLabel("2","เลือกลำดับภาพ")); panel.addView(imageOrder)
        panel.addView(stepLabel("3","เลือกลำดับส่ง")); panel.addView(transferOrder)
        val orderSummary=TextView(this).apply { setPadding(dp(12),dp(10),dp(12),dp(10)); setTextColor(Color.CYAN) }
        panel.addView(orderSummary)
        var refreshCards: () -> Unit = {}
        val faceSelections=linkedMapOf<String,android.widget.CheckBox>()
        fun selectedFaceIds(): Set<String> = faceSelections.filterValues { it.isChecked }.keys
        fun refreshOrder() {
            refreshCards()
            imageOrder.isEnabled=referenceMode.selectedItemPosition==0 || referenceMode.selectedItemPosition==4
            val refs=if(referenceMode.selectedItemPosition==1) "ครอปใบหน้า" else if(referenceMode.selectedItemPosition==2) "MASTER + ภาพฉาก" else if(referenceMode.selectedItemPosition==3) "MASTER ต้นฉบับเท่านั้น" else if(referenceMode.selectedItemPosition==4) "MASTER + FACE DETAIL ที่เลือก" else if(imageOrder.selectedItemPosition==1) "ครอป → สามมุม" else "สามมุม → ครอป"
            orderSummary.text=if(transferOrder.selectedItemPosition==1) "$refs → คำสั่ง" else "คำสั่ง → $refs"
        }
        val orderListener=object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) { refreshOrder() }
        }
        referenceMode.onItemSelectedListener=orderListener; imageOrder.onItemSelectedListener=orderListener; transferOrder.onItemSelectedListener=orderListener
        panel.addView(TextView(this).apply { text="ตรวจภาพและชื่อก่อนส่ง • แอปปลายทางอาจจัดลำดับต่างกัน" })
        val piaFaceLock=runCatching { GeminiStoryFiles.read(File(project,"gemini_job/spec.json")).optBoolean("pia_face_lock",false) }.getOrDefault(false) && plan?.optString("channel")=="นายเปีย บ้านคลองขุด"
        val faceOnly=android.widget.CheckBox(this).apply { text="ใช้ใบหน้า MASTER • ชุดตามฉาก"; isChecked=piaFaceLock; panel.addView(this) }
        val masterAppearance=linkedMapOf<String,android.widget.CheckBox>()
        val crops=linkedMapOf<String,Pair<String,File>>()
        val cropDigests=linkedMapOf<String,String>()
        val cropLabels=linkedMapOf<String,String>()
        panel.addView(TextView(this).apply { text="ตรวจชื่อกับภาพ MASTER รายคน • ภาพครอปที่บันทึกไว้จะแนบอัตโนมัติพร้อม MASTER เดิม หากยังไม่มี ให้เลือกกรอบหน้าตรง" })
        val cropStore=FaceReferenceStore(File(filesDir,"master_face_references"))
        task.references.forEachIndexed { index, person ->
            val (id,file)=references[index]
            val position=if(task.id.contains("_COVER_")) when(task.references.size) { 1 -> "center"; 2 -> if(index==0) "left" else "right"; 3 -> listOf("left","center","right")[index]; else -> "ลำดับ ${index+1}" } else person.optString("screen_position")
            val shortId=shortCatalogLabel(person.optString("library_id").ifBlank { referenceId(id) })
            panel.addView(TextView(this).apply { text="${shortId?.let { "$it • " }.orEmpty()}${person.optString("name")} • $position\nชุดที่ระบุในบท: ${person.optString("outfit")}"; setTypeface(null,Typeface.BOLD) })
            val sourceKey=wardrobeSourceKey(project.name,id,masterDigests[id].orEmpty(),person)
            masterAppearance[id]=android.widget.CheckBox(this).apply {
                val approved=castOutfit(person).attachment(project)!=null
                val registryLocked=person.optBoolean("registry_costume_locked")
                isChecked=!registryLocked && !approved && prefs.getBoolean(sourceKey,WardrobeEvidence.masterSelectedByDefault(person))
                isEnabled=!registryLocked && !approved
                fun refreshSourceLabel() { text=if(registryLocked) "แหล่งชุด: ชุดประจำตัวจาก Registry (ล็อกแล้ว)" else if(isChecked) "แหล่งชุด: MASTER ของตัวละครนี้ ✓\nแตะเพื่อเปลี่ยนเป็นชุดตามบท" else "แหล่งชุด: ตามบท ✓\nแตะเพื่อใช้ชุดจาก MASTER" }
                refreshSourceLabel()
                setOnCheckedChangeListener { _,_ -> refreshSourceLabel() }
                panel.addView(this)
            }
            val imageRow=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
            val cropColumn=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
            val masterColumn=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
            imageRow.addView(cropColumn,LinearLayout.LayoutParams(0,-2,1f)); imageRow.addView(masterColumn,LinearLayout.LayoutParams(0,-2,1f)); panel.addView(imageRow)
            val faceChoice=android.widget.CheckBox(this).apply {
                text="แนบ FACE DETAIL • ${person.optString("name")}"
                isChecked=false
                isEnabled=false
                setOnCheckedChangeListener { _, checked ->
                    // A checked FACE DETAIL must be part of the outgoing payload.
                    // Previously MASTER-only modes silently dropped checked crops.
                    if(checked && referenceMode.selectedItemPosition in 2..3) {
                        referenceMode.setSelection(4)
                    }
                    if(checked && selectedFaceIds().size>(9-task.references.size).coerceAtLeast(0)) {
                        isChecked=false
                        notice("เลือก FACE DETAIL ได้สูงสุด ${(9-task.references.size).coerceAtLeast(0)} คน")
                    }
                    refreshOrder()
                }
                cropColumn.addView(this)
            }
            faceSelections[id]=faceChoice
            val status=TextView(this).apply { text="ยังไม่มี FACE DETAIL • กดปุ่มเลือกใบหน้าด้านล่าง"; cropColumn.addView(this) }
            val cropPreview=ImageView(this).apply { adjustViewBounds=true; visibility=android.view.View.GONE; layoutParams=LinearLayout.LayoutParams(-1,dp(110)); cropColumn.addView(this) }
            val masterStatus=TextView(this).apply { text="MASTER • สามมุมมอง"; masterColumn.addView(this) }
            val previousRefresh=refreshCards
            refreshCards={
                previousRefresh()
                val mode=referenceMode.selectedItemPosition
                val offset=index + (0 until index).count { previous -> (mode==0 || mode==4 && references[previous].first in selectedFaceIds()) && crops.containsKey(references[previous].first) }
                val hasCrop=crops.containsKey(id)
                val cropFirst=imageOrder.selectedItemPosition==1
                status.text=if(!hasCrop) "ยังไม่มี FACE DETAIL • เลือกใบหน้าจาก MASTER" else if(mode==0 || mode==4 && id in selectedFaceIds()) "ครอปใบหน้า • ส่ง ${offset+if(cropFirst) 1 else 2}" else if(mode==1) "ครอปใบหน้า • ส่ง ${offset+1}" else "ครอปใบหน้า • ไม่ได้ส่ง"
                masterStatus.text=if(mode==1) "MASTER • ไม่ได้ส่ง" else "MASTER • ส่ง ${offset+if((mode==0 || mode==4 && id in selectedFaceIds()) && cropFirst && hasCrop) 2 else 1}"
            }
            masterColumn.addView(ImageView(this).apply { setImageBitmap(previewBitmap(Uri.fromFile(file))); adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(110)); setOnClickListener { fullImage(file,person.optString("name")) } })
            fun showCrop(target: File) {
                val cropId="${referenceId(id)}_FACE_CROP"
                crops[id]=cropId to target
                cropDigests[id]=MasterLibrary.digest(target.readBytes())
                cropLabels[cropId]="ภาพครอปใบหน้า ${person.optString("name")} จาก MASTER $id"
                refreshOrder()
                faceChoice.isEnabled=true
                cropPreview.setImageBitmap(previewBitmap(Uri.fromFile(target)))
                cropPreview.visibility=android.view.View.VISIBLE
                if(selectedFaceIds().size < (9-task.references.size).coerceAtLeast(0)) faceChoice.isChecked=true
                cropPreview.setOnClickListener { fullImage(target,"ตรวจภาพครอป • ${person.optString("name")}") }
            }
            runCatching {
                // Reuse the verified crop, or prepare one from a uniquely detected face.
                // Multi-face three-view sheets stay manual to avoid picking the wrong view.
                cropStore.prepare(file)?.let { showCrop(it) }
            }.onFailure { notice("เตรียมภาพใบหน้าอัตโนมัติไม่ได้: ${person.optString("name")}") }
            cropColumn.addView(Button(this).apply {
                text="✂ เลือกใบหน้าจาก MASTER"
                setOnClickListener {
                    runCatching {
                        val cropView=FaceReferenceCropView(this@StudioActivity,file)
                        val layout=LinearLayout(this@StudioActivity).apply { orientation=1; addView(TextView(context).apply { text="ลากกรอบรอบใบหน้ามุมตรงของ ${person.optString("name")} จากภาพนี้ แล้วตรวจชื่อก่อนบันทึก" }); addView(cropView,LinearLayout.LayoutParams(-1,dp(520))) }
                        val dialog=AlertDialog.Builder(this@StudioActivity).setTitle("เลือกใบหน้า • ${person.optString("name")}").setView(layout).setPositiveButton("บันทึกกรอบ",null).setNegativeButton("ยกเลิก",null).showNavigationDirector()
                        dialog.getButton(-1).setOnClickListener {
                            runCatching {
                                val target=cropStore.newFile(file)
                                val pending=File(target.parentFile,target.name+".pending")
                                try { cropView.save(pending); check(pending.renameTo(target)) { "บันทึกภาพครอปไม่ได้" } } finally { pending.delete() }
                                showCrop(target)
                                dialog.dismiss()
                            }.onFailure { notice(it.message ?: "บันทึกภาพครอปไม่ได้") }
                        }
                    }.onFailure { notice(it.message ?: "เปิดภาพ MASTER ไม่ได้") }
                }
            })
        }
        val extraChecks=linkedMapOf<String,android.widget.CheckBox>()
        references.drop(task.references.size).forEach { (id,file) ->
            extraChecks[id]=android.widget.CheckBox(this).apply { isEnabled=!id.startsWith("OUTFIT_CAST_"); text=labels[id] ?: "ภาพอ้างอิงที่ตรวจแล้ว • $id"; isChecked=!id.startsWith("OUTFIT_PIA_SELECTED_") || PiaReferencePolicy.outfitInitiallySelected(task.id); panel.addView(this) }
            panel.addView(ImageView(this).apply { setImageBitmap(previewBitmap(Uri.fromFile(file))); adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(180)); setOnClickListener { fullImage(file,labels[id] ?: "ภาพอ้างอิง") } })
        }
        val allowFantasyProps=ChannelFeaturePolicy.hasFantasyTools(plan?.optString("channel").orEmpty())
        val propNames=propCatalog
        val propPreference="prop_master_${project.name}_${task.id}"
        val scene=plan?.let { story -> rows(story).firstOrNull { key(it)==task.id } }
        val rawAssignments=runCatching { JSONObject(File(project,"prop_assignments.json").readText()).optJSONArray(task.id) }.getOrNull()
        val automatic=if(scene==null) null else ScenePropBinding.valid(scene,rawAssignments)
        if(rawAssignments!=null && (automatic?.length() ?: 0)<rawAssignments.length()) panel.addView(TextView(this).apply {
            text="⚠️ ข้อเสนออุปกรณ์บางรายการยังไม่ผูกกับบทปัจจุบันหรือบทถูกแก้ไข • วิเคราะห์และตรวจรายการใหม่ก่อนใช้"
            setTypeface(null,Typeface.BOLD)
        })
        val autoIds=(0 until (automatic?.length() ?: 0)).mapNotNull { automatic?.optJSONObject(it)?.optString("prop_id") }.toSet()
        // Only an explicit cover incident naming the exact catalog item is evidence for the cover.
        val coverEvidence=if(task.id.contains("_COVER_")) plan?.optJSONArray("episodes")?.let { episodes ->
            (0 until episodes.length()).mapNotNull { episodes.optJSONObject(it) }.filter { episode ->
                task.id.startsWith("STORY_") || task.id.startsWith("EP%02d_".format(episode.optInt("ep")))
            }.joinToString(" ") { it.optString("cover_incident") }
        }.orEmpty() else ""
        val coverIds=propCatalog.mapIndexedNotNull { index,name -> if(coverEvidence.contains(name,true)) propId(index) else null }.toSet()
        val saved=if(prefs.contains(propPreference)) prefs.getStringSet(propPreference, emptySet()).orEmpty() else autoIds+coverIds
        val checks=linkedMapOf<String,android.widget.CheckBox>()
        val explicitProps=scene?.optString("props")?.trim().orEmpty()
        val noProps=explicitProps.isBlank() || explicitProps.equals("none",true) || explicitProps=="ไม่มี"
        val visiblePropIds=autoIds+coverIds
        if(!noProps && visiblePropIds.isEmpty()) panel.addView(TextView(this).apply {
            text="⚠️ บทระบุสิ่งของ: $explicitProps • ยังไม่พบ MASTER ที่ผูกกับฉาก ตรวจสิ่งของตามบทก่อนส่ง"
            setTypeface(null,Typeface.BOLD)
        })
        if(visiblePropIds.isNotEmpty()) panel.addView(TextView(this).apply { text="MASTER อุปกรณ์ที่ผูกกับบทฉากนี้ • ตรวจว่าปรากฏในภาพเริ่มต้น"; setTypeface(null,Typeface.BOLD) })
        propNames.forEachIndexed { index,name ->
            val id="PROP_%02d_MASTER".format(index+1)
            if(id !in visiblePropIds) return@forEachIndexed
            val checkbox=android.widget.CheckBox(this).apply { text="$name • $id"; isChecked=id in saved || (!prefs.contains(propPreference) && id in visiblePropIds) }
            checks[id]=checkbox
            panel.addView(checkbox)
            val image=ImageView(this).apply { adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(180)); visibility=if(checkbox.isChecked) android.view.View.VISIBLE else android.view.View.GONE }
            fun propFile(): File {
                val file=File(cacheDir,"prop_masters/$id.png")
                if (!file.isFile) { file.parentFile!!.mkdirs(); openPropMaster(id).use { input -> file.outputStream().use { input.copyTo(it) } } }
                return file
            }
            fun showProp() { runCatching { val file=propFile(); image.setImageBitmap(previewBitmap(Uri.fromFile(file))); image.setOnClickListener { fullImage(file,name) } }.onFailure { notice("เปิดภาพอุปกรณ์ไม่ได้: $name") } }
            if(checkbox.isChecked) showProp()
            checkbox.setOnCheckedChangeListener { _,checked -> image.visibility=if(checked) android.view.View.VISIBLE else android.view.View.GONE; if(checked) showProp() }
            panel.addView(image)
        }
        // Preflight count follows the scene task's actual character references.
        // Never silently remove characters or change the user's chosen mode.
        val imageBudget=TextView(this).apply {
            textSize=DirectorUiMetrics.CARD_TITLE
            setTypeface(null,Typeface.BOLD)
            setPadding(dp(12),dp(10),dp(12),dp(10))
            setBackgroundColor(Color.rgb(34,43,59))
        }
        panel.addView(imageBudget,0)
        fun updateImageBudget() {
            val mode=referenceMode.selectedItemPosition
            val masterCount=task.references.size
            val cropCount=if(mode==0 || mode==1 || mode==4) task.references.indices.count { crops.containsKey(references[it].first) && (mode!=4 || references[it].first in selectedFaceIds()) } else 0
            val total=masterCount+cropCount // MASTER images are mandatory even in face-crop-only mode.
            val valid=total<=9 && (mode!=1 || cropCount==masterCount) && masterCount>0 && (mode!=4 || selectedFaceIds().all { crops.containsKey(it) })
            imageBudget.setTextColor(if(valid) Color.rgb(170,232,191) else Color.rgb(255,194,109))
            imageBudget.text="ภาพตัวละคร $total/9 • MASTER ${if(mode==1) 0 else masterCount} • FACE ${cropCount}"+
                (if(!valid) "\\n⚠ ภาพเกิน 9 หรือ FACE DETAIL ที่เลือกยังไม่มีไฟล์ • ยกเลิกตัวเลือกหรือครอปใบหน้า" else "")
        }
        val originalRefresh=refreshCards
        refreshCards={ originalRefresh(); updateImageBudget() }
        updateImageBudget()
        AlertDialog.Builder(this).setTitle("ตรวจ MASTER • ${task.id}").setView(ScrollView(this).apply { addView(panel) })
            .setPositiveButton("เลือกแอปและส่ง") { _,_ ->
                val stable=runCatching { references.take(task.references.size).all { (id,file) -> file.isFile && MasterLibrary.digest(file.readBytes())==masterDigests[id] } }.getOrDefault(false)
                if(!stable) { notice("ภาพ MASTER เปลี่ยนหรือหายระหว่างตรวจ กรุณาเปิดรายการและตรวจภาพอีกครั้ง"); return@setPositiveButton }
                val sceneMasterIds=references.take(task.references.size).map { referenceId(it.first).lowercase() }
                if(sceneMasterIds.size!=sceneMasterIds.distinct().size) {
                    notice("พบ MASTER ID ซ้ำในซีนนี้ • กรุณาตรวจการผูกตัวละครก่อนส่ง เพื่อป้องกันใบหน้าสลับ")
                    return@setPositiveButton
                }
                val mode=referenceMode.selectedItemPosition
                if(mode in 2..3 && selectedFaceIds().isNotEmpty()) {
                    notice("มี FACE DETAIL ที่เลือกไว้ แต่โหมดนี้ไม่แนบใบหน้า • เปลี่ยนเป็น MASTER + FACE DETAIL ก่อนส่ง")
                    return@setPositiveButton
                }
                if(mode==1 && task.references.indices.any { crops[references[it].first]==null }) { notice("โหมดครอปหน้าอย่างเดียวต้องมีภาพครอปของทุกตัวละคร"); return@setPositiveButton }
                
                if(mode==4 && selectedFaceIds().isEmpty() && task.references.size>=5) {
                    notice("ยังไม่ได้เลือก FACE DETAIL เลย • กรุณากดเลือกใบหน้าจาก MASTER อย่างน้อย 1 คน หรือเปลี่ยนเป็นโหมด MASTER ต้นฉบับเท่านั้น")
                    return@setPositiveButton
                }
                if(mode==4 && selectedFaceIds().any { crops[it]==null }) {
                    notice("ตัวละครที่เลือก FACE DETAIL ยังไม่มีภาพครอป กรุณาเลือกกรอบใบหน้าหรือยกเลิกเครื่องหมาย")
                    return@setPositiveButton
                }
                val selected=crops.toMap()
                val cropsToVerify=if(mode==1) crops else selected
                val cropsStable=runCatching { cropsToVerify.all { (id,crop) -> crop.second.isFile && MasterLibrary.digest(crop.second.readBytes())==cropDigests[id] } }.getOrDefault(false)
                if(!cropsStable) { notice("ภาพครอปใบหน้าเปลี่ยนหรือหาย กรุณาเลือกจาก MASTER อีกครั้ง"); return@setPositiveButton }
                val bindings=(if(mode==0 || mode==1) selected.entries else if(mode==4) selected.entries.filter { it.key in selectedFaceIds() } else emptyList()).joinToString("\n") { (id,crop) -> "CHARACTER ${labels[id].orEmpty()} — FACE CROP ${crop.first} is cropped from MASTER ${referenceId(id)}; both show the same character. Use the crop for facial identity and the original MASTER for verification. Never use this crop for another character." }
                val rawCommand=if(faceOnly.isChecked || mode==1) SimpleProductionCommands.faceOnly(task.command) else task.command
                val modeCommand=rawCommand // Keep three-view MASTER instructions; face crops are supplemental only.
                val baseCommand=modeCommand+(if(bindings.isBlank()) "" else "\n\n$bindings")
                val locked=task.references.mapIndexedNotNull { index,person ->
                    val id=references[index].first
                    if(masterAppearance[id]?.isChecked==true) person.optString("name") to referenceId(id) else null
                }
                val command=runCatching { SimpleProductionCommands.withWardrobeSources(baseCommand,task.references,locked.map { it.second }.toSet()) }.getOrElse {
                    notice(it.message ?: "ตรวจแหล่งชุดไม่สำเร็จ"); return@setPositiveButton
                }
                val sourcePrefs=prefs.edit()
                task.references.forEachIndexed { index,person ->
                    val id=references[index].first
                    sourcePrefs.putBoolean(wardrobeSourceKey(project.name,id,masterDigests[id].orEmpty(),person),masterAppearance[id]?.isChecked==true)
                }
                sourcePrefs.apply()
                val chosen=checks.filterValues { it.isChecked }.keys
                val propRefs=runCatching { chosen.map { id ->
                    val file=File(cacheDir,"prop_masters/$id.png")
                    if(!file.isFile) { file.parentFile!!.mkdirs(); openPropMaster(id).use { input -> file.outputStream().use { input.copyTo(it) } } }
                    check(file.isFile && file.length()>0) { "ไม่พบภาพ $id" }
                    id to file
                } }.getOrElse { notice(it.message ?: "เปิด MASTER อุปกรณ์ไม่ได้"); return@setPositiveButton }
                if (prefs.contains(propPreference) || chosen != saved) prefs.edit().putStringSet(propPreference,chosen.toSet()).apply()
                val propLabels=propRefs.associate { (id,_) -> id to propNames[id.substring(5,7).toInt()-1] }
                val coverOwners=if(task.id.contains("_COVER_")) task.references.mapNotNull { person -> characterProp(person.optString("master")).takeIf { it.isNotBlank() && it in chosen }?.let { "${person.optString("name")} is associated with $it; show it only if appropriate to this cover." } }.joinToString("\n") else ""
                val owners=(0 until (automatic?.length() ?: 0)).mapNotNull { automatic?.optJSONObject(it) }.filter { it.optString("prop_id") in chosen }.joinToString("\n") { "${it.optString("holder").ifBlank { "Holder unspecified" }} is associated with ${it.optString("prop_id")} in this scene. Start-frame prop state: ${it.optString("start_prop_state").ifBlank { "unspecified; follow the story, do not assume it is held" }}. Follow the start state and action." }
                val propInstruction=if(propRefs.isEmpty()) "" else "\n\nPROP MASTER REFERENCES: Each selected image shows multiple views of ONE object. Match each named object to its own attached MASTER. Preserve its distinctive silhouette, proportions, materials, colors, markings, gems, guard and handle across scenes. Do not invent a replacement or mix different objects. Depict only the selected props appropriate to this scene; follow the planned action and placement. Follow the provided image order and generate directly. Similarity is a target and cannot be guaranteed.\n"+propLabels.entries.joinToString("\n") { "${it.value} | MASTER ID: ${it.key}" }
                val extras=references.drop(task.references.size).filter { extraChecks[it.first]?.isChecked == true }
                val outfitExtras=extras.filter { extra -> extra.first.startsWith("OUTFIT_") && locked.none { (_,id) -> extra.first.endsWith(id,true) } }
                if(mode==2 && outfitExtras.none { (it.first.startsWith("OUTFIT_EP") || it.first.startsWith("OUTFIT_CAST_")) }) { notice("ยังไม่มีภาพฉากเดี่ยวที่ตรวจผ่านและชุดตรงกัน กรุณาเลือกวิธีอื่น"); return@setPositiveButton }
                val outfitGuide=if(outfitExtras.isEmpty()) "" else (if(mode==2) "\n\nREVIEWED SCENE REFERENCE: The checked prior single-character scene was reviewed by the user for this same character and outfit. Use it as a supplemental identity and wardrobe reference; the original MASTER remains the source of identity. " else "")+"\n\nREVIEWED OUTFIT REFERENCES: For the listed characters only, these checked images override generic instructions against copying clothing. Use each labeled frame as a clothing reference for its named character, while the original character MASTER remains the identity reference. Preserve visible garments; follow the written outfit for parts not visible. Do not copy background, pose or objects. "+outfitExtras.joinToString("; ") { "${it.first} = ${labels[it.first]}" }
                val primary=references.take(task.references.size) // Original MASTER is mandatory in every mode.
                val orderedPeople=if(mode==0 || mode==1 || mode==4) primary.flatMap { master ->
                    val crop=if(mode==1) crops[master.first] else if(mode==4 && master.first !in selectedFaceIds()) null else selected[master.first]
                    if(crop==null) listOf(master) else if(imageOrder.selectedItemPosition==1) listOf(crop,master) else listOf(master,crop)
                } else primary
                // Always keep every required character MASTER/face crop. Optional outfit,
                // scene and prop references must not push a share past the nine-image limit.
                // Preserve attachment order and never substitute another character's image.
                val optional=outfitExtras.sortedByDescending { it.first.startsWith("OUTFIT_CAST_") }+extras.filterNot { it.first.startsWith("OUTFIT_") }+propRefs
                if(orderedPeople.size>9) {
                    notice("แนบภาพ ${orderedPeople.size}/9 เกินกำหนด • เลือก FACE DETAIL ไม่เกิน ${9-primary.size} คน โดย MASTER ทุกคนยังแนบครบ")
                    return@setPositiveButton
                }
                if(primary.size>9) { notice("ซีนนี้มี MASTER ${primary.size} คน เกินขีดจำกัด 9 ภาพ ไม่สามารถส่งในครั้งเดียวได้ กรุณาแบ่งซีนตามบทโดยไม่ลบตัวละครจากข้อมูลต้นฉบับ"); return@setPositiveButton }
                val remaining=9-orderedPeople.size
                val includedOptional=optional.take(remaining)
                val omittedOptional=optional.drop(remaining)
                if(omittedOptional.any { it.first.startsWith("OUTFIT_CAST_") }) { notice("ภาพชุดที่ยืนยันและ MASTER เกิน 9 ภาพ กรุณาลดภาพครอปหรือแบ่งรายการ"); return@setPositiveButton }
                val payload=orderedPeople+includedOptional
                val required=primary+references.drop(task.references.size).filter { it.first.startsWith("OUTFIT_CAST_") }
                val gate=CharacterQualityGate.referenceIssues(required.map { it.first to it.second.canonicalPath },payload.map { it.first to it.second.canonicalPath })
                if(gate.isNotEmpty()) { notice(gate.joinToString("\n")); return@setPositiveButton }
                if(omittedOptional.isNotEmpty()) {
                    notice("ส่ง MASTER ตัวละครครบแล้ว • จำกัดภาพอ้างอิงไว้ที่ 9 ภาพ โดยงดภาพเสริม ${omittedOptional.size} ภาพ")
                }
                // Bind every attachment to its actual position after the user's order choice.
                // Do not rely on filenames or a presumed MASTER-first ordering.
                val exactBindings=payload.mapIndexed { index, (id, _) ->
                    val owner=task.references.indices.firstOrNull { i ->
                        val masterId=references[i].first
                        id==masterId || crops[masterId]?.first==id
                    }?.let { i -> task.references[i].optString("name") }
                    "Reference image ${index+1}: ${owner?.let { "$it | " }.orEmpty()}${labels[id] ?: cropLabels[id] ?: propLabels[id] ?: id} | ${if(task.references.indices.any { i -> crops[references[i].first]?.first==id }) "FACE CROP" else "SOURCE REFERENCE"}"
                }.joinToString("\n")
                prefs.edit().putInt("image_reference_mode_${project.name}",mode).putInt("image_attachment_order",imageOrder.selectedItemPosition).putInt("image_transfer_order",transferOrder.selectedItemPosition).apply()
                val includedIds=payload.map { it.first }.toSet()
                val includedOutfitExtras=outfitExtras.filter { it.first in includedIds }
                if(mode==2 && includedOutfitExtras.none { (it.first.startsWith("OUTFIT_EP") || it.first.startsWith("OUTFIT_CAST_")) }) {
                    notice("พื้นที่แนบภาพไม่พอสำหรับภาพชุดที่เลือก กรุณาลดภาพเสริมก่อนส่ง")
                    return@setPositiveButton
                }
                val safeOutfitGuide=if(includedOutfitExtras.isEmpty()) "" else (if(mode==2) "\n\nREVIEWED SCENE REFERENCE: This prior single-character scene was reviewed for the same character and outfit; original MASTER remains identity source. " else "")+"\n\nREVIEWED OUTFIT REFERENCES: Copy the visible clothing, accessory placement and footwear construction only from each named wearer’s attached outfit image. Preserve the exact fabric pattern, sleeve length, cuffs, buttons, closures, pocket count and pocket placement. Do not redesign or swap garments between actors. Preserve the written outfit where hidden. "+includedOutfitExtras.joinToString("; ") { "${it.first} = ${labels[it.first]}" }
                val includedPropRefs=propRefs.filter { it.first in includedIds }
                val safePropInstruction=if(includedPropRefs.isEmpty()) "" else "\n\nPROP MASTER REFERENCES: "+includedPropRefs.joinToString("; ") { "${it.first} = ${propLabels[it.first]}" }+". Use each object's own MASTER; do not swap identities."
                val safeOwners=if(includedPropRefs.isEmpty()) "" else owners
                val safeCoverOwners=if(includedPropRefs.isEmpty()) "" else coverOwners
                shareProductionImage(plan, task.references, command+appearanceGuide(task.references)+CharacterContinuity.guide(task.references)+safeOutfitGuide+safePropInstruction+(if(safeOwners.isBlank()) "" else "\n$safeOwners")+(if(safeCoverOwners.isBlank()) "" else "\n$safeCoverOwners")+"\n\nATTACHMENT ORDER (verify in receiving app):\n"+exactBindings,payload,labels+cropLabels.filterKeys { key -> selected.values.any { it.first==key } }+propLabels)
            }
            .setNegativeButton("กลับไปตรวจ",null).showNavigationDirector()
    }
    private fun shareProductionImage(story: JSONObject?, people: List<JSONObject>, command: String,
                                     references: List<Pair<String, File>>, labels: Map<String, String> = emptyMap()) {
        val standCategory = story != null && GenreCharacterNames.standEnabled(story.optString("category"), story.optString("category_id"))
        if (!standCategory && people.none { it.has("stand_owner_id") || it.has("costume_id") }) {
            shareImageCommand(command, references, labels)
            return
        }
        runCatching {
            require(people.isNotEmpty()) { "ไม่พบตัวละครสำหรับตรวจ MASTER" }
            val owners = people.map { actor ->
                val physical = actor.getString("library_id")
                val owner = if (physical == piaActorId) com.pearparinya.automovie.stand.StandCatalog.PIEROS else physical
                val binding = requireNotNull(com.pearparinya.automovie.stand.StandOwnershipRegistry.find(owner)) { "ไม่พบเจ้าของ MASTER: $physical" }
                require(actor.optString("stand_owner_id") == owner && actor.optString("costume_id") == binding.costumeId &&
                    actor.optString("stand_id") == binding.standId.orEmpty()) { "รหัสเจ้าของ สแตนด์ หรือชุดไม่ตรงกับทะเบียน" }
                owner
            }.toSet()
            val costumes = standCostumeStore().requireReferences(owners)
            val standStore = com.pearparinya.automovie.stand.StandMasterStore(filesDir, com.pearparinya.automovie.stand.VerifiedStandMasters.records)
            val activeStands = people.filter { it.optBoolean("stand_active") }.map { actor ->
                val id = actor.optString("stand_id")
                require(id.isNotBlank()) { "ตัวละครไม่มีสแตนด์ตามทะเบียน" }
                id to requireNotNull(standStore.verifiedFile(id)) { "ไม่พบ MASTER สแตนด์ที่ผ่าน SHA-256: $id" }
            }.distinctBy { it.first }
            require(references.size + costumes.size + activeStands.size <= 9) { "MASTER และภาพชุดเกิน 9 ภาพ กรุณาลดภาพเสริมหรือแบ่งฉาก" }
            val directions = costumes.mapIndexed { index, costume ->
                "Reference image " + (references.size + index + 1) + ": " + costume.costumeId + " | owner " +
                    costume.humanId + " | approved costume only; match the complete outfit and accessory placement."
            }
            val standDirections = activeStands.mapIndexed { index, (id, _) ->
                val owner = requireNotNull(com.pearparinya.automovie.stand.StandOwnershipRegistry.owner(id))
                "Reference image " + (references.size + costumes.size + index + 1) + ": " + id + " | Stand of " + owner.humanId + " | preserve original Stand appearance; never swap owners."
            }
            shareImageCommand(command + "\n" + (directions + standDirections).joinToString("\n"),
                references + costumes.map { it.costumeId to it.file } + activeStands, labels + costumes.associate { it.costumeId to it.humanId },
                lockedMasterDigests = costumes.associate { it.costumeId to it.sha256 } + activeStands.associate { (id, file) -> id to MasterLibrary.digest(file.readBytes()) })
        }.onFailure { notice(it.message ?: "ตรวจภาพ MASTER ไม่สำเร็จ") }
    }
    private fun shareImageCommand(command: String, references: List<Pair<String,File>>, referenceLabels: Map<String,String> = emptyMap(), twoCovers: Boolean = false, bodyOnly: Boolean = false, wardrobeBatch: Boolean = false, lockedMasterDigests: Map<String,String>? = null) {
        val gate=CharacterQualityGate.referenceIssues(emptyList(),references.map { it.first to it.second.absolutePath })
        if(gate.isNotEmpty()) { notice(gate.joinToString("\n")); return }
        val referenceDigests=runCatching { ReferenceSnapshot.capture(references) }.getOrElse { notice(it.message ?: "ตรวจภาพอ้างอิงไม่ได้"); return }
        if (lockedMasterDigests != null && (lockedMasterDigests.isEmpty() ||
                lockedMasterDigests.any { (id, hash) -> referenceDigests[id] != hash })) {
            notice("ไฟล์ MASTER เปลี่ยนแปลง กรุณาตรวจภาพต้นฉบับ")
            return
        }
        val orderedCommand=if(bodyOnly || lockedMasterDigests != null) command else SimpleProductionCommands.orderedReferenceCommand(command,references.map { it.first })
        prefs.edit().putString("image_provider","ChatGPT").apply()
        shareText(orderedCommand,includeMasters=false,referenceImages=references,destinationLabel="ChatGPT",imagePackage=true,referenceLabels=referenceLabels,twoCovers=twoCovers,bodyOnly=bodyOnly,wardrobeBatch=wardrobeBatch,referenceDigests=referenceDigests)
    }
    private fun shareText(inputText: String, lockCreation: Boolean = false, useNewMasters: Boolean = plan?.optString("character_mode") == "new", includeMasters: Boolean = true, selectedMasterKeys: List<String>? = null, referenceImages: List<Pair<String, File>> = emptyList(), destinationLabel: String = "ChatGPT", imagePackage: Boolean = false, referenceLabels: Map<String,String> = emptyMap(), twoCovers: Boolean = false, bodyOnly: Boolean = false, wardrobeBatch: Boolean = false, referenceDigests: Map<String,String> = emptyMap()) {
        if (imagePackage && destinationLabel != "ChatGPT") { notice("การสร้างภาพรองรับ ChatGPT เท่านั้น"); return }
        var text = if (lockCreation && !inputText.contains("ค่าตั้งต้นผู้ใช้ (ใช้แทนค่าตัวอย่าง)")) inputText + "\nค่าตั้งต้นผู้ใช้ (ใช้แทนค่าตัวอย่าง): EP=${prefs.getString("plan_episodes", "").orEmpty().ifBlank { "AI ประเมิน" }} ฉาก/EP=${prefs.getString("plan_scenes", "").orEmpty().ifBlank { "AI ประเมิน" }} เวลา=${prefs.getString("plan_duration", "8")} วินาที สัดส่วน=${"9:16"} กำหนด duration_seconds และ aspect_ratio ใน story.json และคำสั่งทุกฉากตามนี้" else inputText
        if (imagePackage && !bodyOnly && !wardrobeBatch && !text.contains(SimpleProductionCommands.faceOnlyMarker) && !text.contains(BodyReferencePolicy.imageIdentityLock)) text += "\n\n" + BodyReferencePolicy.imageIdentityLock
        if (imagePackage && !bodyOnly && !wardrobeBatch && !text.contains(ImagePromptPolicy.skinTone)) text += "\n\n" + ImagePromptPolicy.skinTone
        if (imagePackage) for ((name,_) in referenceImages) {
            val id=referenceId(name)
            text=text.replace(Regex("(?i)"+Regex.escape(id)+"[.](png|jpe?g|webp)\\b"),id)
        }
        val uris = arrayListOf<Uri>()
        val attachments = JSONArray()
        val transferId = UUID.randomUUID().toString()
        val sources = if (!includeMasters) emptyList<File>() else if (useNewMasters) File(project, "masters").listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") && !it.name.endsWith(".pending") } ?: emptyList()
            else (selectedMasterKeys ?: listOf("gawin", "rinlada", "mind")).map { File(project, "original_masters/$it.master").takeIf { f -> f.exists() } ?: File(filesDir, "character_masters/$it.master") }
        if (includeMasters && (sources.isEmpty() || sources.any { !it.exists() })) {
            notice("ภาพ MASTER ยังไม่ครบสำหรับคำสั่งนี้ กรุณาเพิ่มต้นฉบับตัวละครก่อนส่ง เพื่อไม่สร้างตัวละครผิดคน")
            return
        }
        for (source in sources) {
            if (source.exists()) {
                val name = masterExportName(source, useNewMasters)
                if (name == null) { notice("อ่านภาพ MASTER ไม่ได้ กรุณาเลือกภาพตัวละครใหม่"); return }
                val out = File(cacheDir,"character_master_exports/$transferId/$name")
                out.parentFile!!.mkdirs(); source.copyTo(out, overwrite = true)
                attachments.put(JSONObject().put("name",out.name).put("sha256",java.security.MessageDigest.getInstance("SHA-256").digest(out.readBytes()).joinToString("") { "%02x".format(it) }).put("bytes",out.length()))
                uris.add(FileProvider.getUriForFile(this,"$packageName.fileprovider",out))
            }
        }
        for ((name, source) in referenceImages) {
            if (!source.exists()) { notice("ไม่พบภาพอ้างอิง $name กรุณานำเข้าภาพฉากก่อน"); return }
            val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(source.path, options)
            if (options.outWidth <= 0) { notice("อ่านภาพอ้างอิง $name ไม่ได้"); return }
            val extension = when (options.outMimeType) { "image/jpeg" -> "jpg"; "image/webp" -> "webp"; else -> "png" }
            val out = File(cacheDir, "scene_reference_exports/$transferId/$name.$extension")
            out.parentFile!!.mkdirs()
            val expected=referenceDigests[name]
            if(expected!=null) {
                if(runCatching { ReferenceSnapshot.copyVerified(source,out,expected) }.isFailure) { notice("ภาพอ้างอิง $name เปลี่ยนหรือหายระหว่างเตรียมส่ง กรุณาตรวจใหม่"); return }
            } else source.copyTo(out, overwrite = true)
            attachments.put(JSONObject().put("name",out.name).put("sha256",java.security.MessageDigest.getInstance("SHA-256").digest(out.readBytes()).joinToString("") { "%02x".format(it) }).put("bytes",out.length()))
                uris.add(FileProvider.getUriForFile(this,"$packageName.fileprovider",out))
        }
        // ChatGPT Android builds do not all read the same share field. Keep
        // the command in both EXTRA_TEXT and the first ClipData item, then
        // append every granted image URI to that same ClipData payload.
        val geminiImages=destinationLabel=="Gemini" && imagePackage && uris.isNotEmpty()
        val filePackage=!geminiImages && (destinationLabel=="Gemini" || imagePackage) && uris.isNotEmpty()
        val intent = if(geminiImages) buildGeminiImageShareIntent((if(wardrobeBatch) text else if(bodyOnly) "สร้างภาพตัวละครใหม่ตามคำสั่ง ใช้ภาพแนบสำหรับรูปร่างเท่านั้น\n\n"+text else geminiImageMessage(text,twoCovers)),ArrayList(uris),prefs.getInt("image_transfer_order",0)==1) else if(filePackage) {
            val command=File(cacheDir,"scene_reference_exports/$transferId/READ_FIRST_IMAGE_COMMAND.txt")
            command.parentFile!!.mkdirs()
            command.writeText((if(wardrobeBatch) "สร้างภาพแยกรายคนรายชุดตามรายการ ใช้ MASTER ตามหมายเลขภาพ" else if(bodyOnly) "สร้างตัวละครใหม่ตามคำสั่ง ภาพแนบใช้อ้างอิงรูปร่างเท่านั้น" else if(twoCovers) "สร้างปก 2 ภาพแยกไฟล์ตามคำสั่งด้านล่าง ใช้ MASTER ที่แนบให้ตรงตัวละคร" else "สร้างภาพหนึ่งภาพตามคำสั่งด้านล่าง ใช้ MASTER ที่แนบให้ตรงตัวละคร")+" ไม่สรุปคำสั่ง ไม่สร้างวิดีโอ\n\n"+text,Charsets.UTF_8)
            val commandUri=FileProvider.getUriForFile(this,"$packageName.fileprovider",command)
            val shareText=if(destinationLabel=="Gemini" && imagePackage && !wardrobeBatch) geminiImageMessage(text,twoCovers) else text
            val imagesFirst=imagePackage && prefs.getInt("image_transfer_order",0)==1
            val result=buildGeminiPackageIntent(shareText,commandUri,ArrayList(uris),imagesFirst)
            if(imagesFirst) uris.add(commandUri) else uris.add(0,commandUri)
            attachments.put(JSONObject().put("name",command.name).put("bytes",command.length()).put("sha256",MasterLibrary.digest(command.readBytes())))
            result
        } else buildChatShareIntent(text,uris)
        if(!filePackage) (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("คำสั่ง DIRECTOR X", text))
        val destination = project
        val sceneId = prefs.getString("last_scene_${destination.name}", "")!!
        val commandFile = File(destination, if (lockCreation) "last_story_command.txt" else "last_command.txt")
        commandFile.writeText(text)
        File(destination,"last_payload.json").writeText(JSONObject().put("text",text).put("creation",lockCreation)
            .put("images",JSONArray(uris.map { it.toString() })).put("attachments",attachments).toString())
        if(imagePackage) {
            val images=uris.filter { contentResolver.getType(it)?.startsWith("image/")==true }
            File(destination,"last_image_payload.json").writeText(JSONObject().put("text",text).put("images",JSONArray(images.map { it.toString() })).toString())
        }
        val imageList = (0 until attachments.length()).joinToString("\n") { i -> attachments.getJSONObject(i).let { "${it.optString("name")} • ${it.optLong("bytes")} bytes • SHA ${it.optString("sha256").take(12)}" } }
        pendingStorySummary = "คำสั่ง ${text.length} ตัวอักษร • ภาพ ${uris.count { contentResolver.getType(it)?.startsWith("image/")==true }} ภาพ" + if(filePackage) " • ไฟล์คำสั่ง 1 ไฟล์" else ""
        fun launchShare() {
            if(geminiImages) {
                (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("คำสั่งสร้างภาพ Gemini",if(wardrobeBatch) text else geminiImageMessage(text,twoCovers)))
            }
            val request = JSONObject().put("id",transferId).put("scene",sceneId).put("created_at",System.currentTimeMillis())
                .put("text",text).put("attachments",attachments).put("status","opened_external_app")
            File(destination,"image_requests/$transferId.json").apply { parentFile!!.mkdirs(); writeText(request.toString(2)) }
            pendingReceipt = {
                if (lockCreation) File(destination,"command_sent").writeText("confirmed")
                else File(destination,"receipts/${UUID.randomUUID()}.txt").apply { parentFile!!.mkdirs() }
                    .writeText("$sceneId\n${System.currentTimeMillis()}\n$text")
            }
            var opened = false
            for (target in if(destinationLabel=="Gemini") listOf("com.google.android.apps.bard") else if(destinationLabel=="ChatGPT") listOf("com.openai.chatgpt", "com.openai.chatgpt.beta") else emptyList()) {
                try {
                    uris.forEach { grantUriPermission(target,it,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    startActivity(Intent(intent).setPackage(target))
                    opened = true; break
                } catch (_: android.content.ActivityNotFoundException) { }
                  catch (_: SecurityException) { }
            }
            if (!opened && imagePackage) {
                pendingReceipt = null
                notice("ไม่สามารถเปิด ChatGPT กรุณาตรวจการติดตั้งแอป แล้วส่งภาพใหม่")
                return
            }
            if (!opened) {
                try {
                    startActivity(Intent.createChooser(intent,if(filePackage) "เลือก $destinationLabel • แนบไฟล์คำสั่งพร้อมรูป" else "เลือก $destinationLabel • ตรวจรูปและวางคำสั่งก่อนส่ง").apply {
                        clipData = intent.clipData; addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    })
                    opened = true
                } catch (e: Exception) { pendingReceipt = null; notice("เปิดหน้ารับแชร์ไม่ได้: ${e.message}\n"+if(filePackage) "กลับมาส่งชุดคำสั่งและรูปใหม่ได้" else "คำสั่งคัดลอกไว้แล้ว") }
            }
            if (opened) {
                pendingStoryShare = { launchShare() }
                if(filePackage || geminiImages) prefs.edit().putString("image_receipt_app",destinationLabel).putString("gemini_receipt_pending",File(destination,"image_requests/$transferId.json").absolutePath).apply()
            }
        }
        val preview = LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(14),dp(14),dp(14),dp(16))
            setBackgroundColor(Color.rgb(13,18,27))
        }
        // Measure the painted labels using their actual scaled text size rather than
        // fixed heights. The software canvas avoids device-specific blank TextViews.
        fun paintedCaption(value:String,sizeSp:Float,color:Int,bold:Boolean=false):android.view.View =
            MasterPreviewLabel(this,value,sizeSp,color,bold)
        val titlePanel=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(12),dp(8),dp(12),dp(8))
            background=android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(8,40,74))
                cornerRadius=dp(10).toFloat()
                setStroke(dp(2),Color.rgb(244,181,66))
            }
        }
        preview.addView(titlePanel,LinearLayout.LayoutParams(-1,-2).apply {
            setMargins(0,0,0,dp(8))
        })
        titlePanel.addView(paintedCaption("🎬 ตรวจภาพก่อนส่ง",16f,Color.WHITE,true),
            LinearLayout.LayoutParams(-1,-2))
        titlePanel.addView(paintedCaption("แสดงภาพอ้างอิงตามประเภท MASTER",11f,Color.rgb(255,204,107),true),
            LinearLayout.LayoutParams(-1,-2))
        // Pair face crops (left) with the original MASTER (right) by MASTER ID.
        // Preview layout never changes attachment order, files, or the outgoing intent.
        val imageGrid=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        preview.addView(imageGrid)
        data class PreviewRef(val index: Int,val uri: Uri,val label: String,val masterId: String,val face: Boolean, val costume: com.pearparinya.automovie.stand.StandOwnershipRegistry.Entry?, val stand: com.pearparinya.automovie.stand.StandOwnershipRegistry.Entry?)
        val imageRefs=uris.filter { contentResolver.getType(it)?.startsWith("image/")==true }
            .mapIndexed { index,uri ->
                val filename=uri.lastPathSegment?.substringAfterLast('/').orEmpty()
                val label=referenceLabels[referenceId(filename)].orEmpty()
                val face=label.startsWith("ภาพครอปใบหน้า") || referenceId(filename).endsWith("_FACE_CROP",true)
                val masterId=if(face) {
                    label.substringAfter(" จาก MASTER ","").ifBlank { referenceId(filename).removeSuffix("_FACE_CROP") }
                } else referenceId(filename)
                val costume=com.pearparinya.automovie.stand.StandOwnershipRegistry.all.firstOrNull { it.costumeId.equals(masterId,true) }
                val stand=com.pearparinya.automovie.stand.StandOwnershipRegistry.all.firstOrNull { it.standId?.equals(masterId,true)==true }
                PreviewRef(index,uri,label.ifBlank { filename },masterId,face,costume,stand)
            }
        val used=mutableSetOf<Int>()
        val displayRows=mutableListOf<Pair<PreviewRef?,PreviewRef?>>()
        // Use the MASTER's stable ID rather than adjacency: order may be face-first or master-first.
        imageRefs.filter { !it.face }.forEach { master ->
            if(master.index in used) return@forEach
            val face=if(master.costume!=null || master.stand!=null) null else imageRefs.firstOrNull { it.face && it.index !in used && it.masterId.equals(master.masterId,true) }
            used.add(master.index)
            if(face!=null) used.add(face.index)
            displayRows.add(face to master)
        }
        imageRefs.filter { it.index !in used }.forEach { ref ->
            used.add(ref.index)
            displayRows.add(if(ref.face) ref to null else null to ref)
        }
        // Cinematic identity cards: a single shared title above each pair prevents
        // labels from being lost inside narrow image columns on smaller devices.
        val ink=Color.rgb(9,33,60)
        val panel=Color.rgb(12,49,85)
        val gold=Color.rgb(231,189,102)
        fun addPreviewCell(row:LinearLayout,ref:PreviewRef,heading:String,single:Boolean) {
            val card=LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL
                setPadding(dp(8),dp(8),dp(8),dp(8))
                background=android.graphics.drawable.GradientDrawable().apply {
                    setColor(ink); cornerRadius=dp(10).toFloat()
                    setStroke(dp(1),Color.rgb(56,154,210))
                }
            }
            row.addView(card,LinearLayout.LayoutParams(0,-2,1f).apply { setMargins(dp(3),0,dp(3),0) })
            card.addView(paintedCaption(heading,13f,gold,true),LinearLayout.LayoutParams(-1,-2))
            val bitmap=previewBitmap(ref.uri)
            if(bitmap==null) {
                card.addView(paintedCaption("อ่านภาพไม่ได้ • กรุณาตรวจ MASTER",13f,gold),LinearLayout.LayoutParams(-1,-2))
            } else {
                val image=ImageView(this).apply {
                    setImageBitmap(bitmap)
                    adjustViewBounds=true
                    scaleType=ImageView.ScaleType.FIT_CENTER
                    maxHeight=dp(if(single) 320 else 200)
                    contentDescription="${heading} • ${ref.label} • แตะเพื่อขยาย"
                    setBackgroundColor(Color.rgb(26,30,39))
                    setOnClickListener {
                        val zoom=ImageView(this@StudioActivity).apply {
                            setImageBitmap(bitmap)
                            scaleType=ImageView.ScaleType.FIT_CENTER
                            contentDescription=ref.label
                            setBackgroundColor(Color.rgb(13,18,27))
                        }
                        val enlarged=AlertDialog.Builder(this@StudioActivity).setView(zoom).create()
                        zoom.setOnClickListener { enlarged.dismiss() }
                        enlarged.show()
                        enlarged.window?.setLayout(-1,(resources.displayMetrics.heightPixels*0.85f).toInt())
                    }
                }
                card.addView(image,LinearLayout.LayoutParams(-1,-2))
                card.addView(paintedCaption("ภาพที่ ${ref.index+1} • แตะเพื่อขยาย",12f,Color.WHITE),LinearLayout.LayoutParams(-1,-2))
            }
        }
        val catalogNames=runCatching { castingCatalog(true) }.getOrDefault(JSONArray()).let { catalog ->
            (0 until catalog.length()).associate { index -> catalog.getJSONObject(index).let { it.optString("id") to it.optString("display_name") } }
        }
        fun ownerDisplayName(id: String): String = if(id=="PIEROS") "นายเปีย บ้านคลองขุด" else catalogNames[id]?.takeIf { it.isNotBlank() } ?: id
        displayRows.forEachIndexed { rowIndex,(face,master) ->
            val cropName=face?.label?.takeIf { it.startsWith("ภาพครอปใบหน้า ") }
                ?.removePrefix("ภาพครอปใบหน้า ")?.substringBefore(" จาก MASTER ")?.trim().orEmpty()
            val masterName=master?.label?.trim().orEmpty()
            val personName=master?.costume?.let { "${ownerDisplayName(it.humanId)} • ${it.alias} • ${it.costumeId}" } ?: master?.stand?.let { "${it.standId} • เจ้าของ ${ownerDisplayName(it.humanId)}" } ?: cropName.ifBlank {
                masterName.takeIf { it.isNotBlank() && !it.startsWith("MASTER") && !it.startsWith("SUPPORT_") }
                    ?: "ตัวละคร • ${master?.masterId ?: face?.masterId ?: "ไม่ทราบรหัส"}"
            }
            val block=LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL
                setPadding(dp(8),dp(8),dp(8),dp(10))
                background=android.graphics.drawable.GradientDrawable().apply {
                    setColor(panel); cornerRadius=dp(12).toFloat()
                    setStroke(dp(2),Color.rgb(61,160,217))
                }
            }
            imageGrid.addView(block,LinearLayout.LayoutParams(-1,-2).apply {
                setMargins(0,dp(5),0,dp(5))
            })
            val nameBanner=paintedCaption("${rowIndex+1}.  ${personName}",17f,Color.WHITE,true).apply {
                background=android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.rgb(17,90,137))
                    cornerRadius=dp(7).toFloat()
                }
            }
            block.addView(nameBanner,LinearLayout.LayoutParams(-1,-2).apply {
                setMargins(0,0,0,dp(7))
            })
            val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
            block.addView(row)
            when {
                master?.costume!=null -> addPreviewCell(row,master,"ภาพต้นแบบเครื่องแต่งกาย",true)
                master?.stand!=null -> addPreviewCell(row,master,"ภาพต้นแบบสแตนด์",true)
                bodyOnly -> (master ?: face)?.let { addPreviewCell(row,it,"ภาพอ้างอิงรูปร่าง",true) }
                else -> {
                    face?.let { addPreviewCell(row,it,"ใบหน้า",master==null) }
                    master?.let { addPreviewCell(row,it,"ภาพต้นแบบตัวละคร",face==null) }
                }
            }
            block.addView(paintedCaption("รหัส MASTER • ${master?.masterId ?: face?.masterId ?: "ไม่พบ"}",12f,Color.LTGRAY),LinearLayout.LayoutParams(-1,-2))
        }
        if(imageRefs.isEmpty()) {
            preview.addView(paintedCaption("ไม่มีภาพอ้างอิง",13f,gold,true),LinearLayout.LayoutParams(-1,-2))
        }
        val missingFaceCount=displayRows.count { (face,master) -> master!=null && face==null && master.costume==null && master.stand==null && !bodyOnly && !master.masterId.equals("PIA_MASTER",true) }
        if(missingFaceCount>0) {
            preview.addView(paintedCaption("ยังไม่มีภาพครอปใบหน้า $missingFaceCount ตัวละคร • ตรวจสอบก่อนส่ง",12f,gold),LinearLayout.LayoutParams(-1,-2))
        }
        val unmatchedCrops=imageRefs.filter { it.face && imageRefs.none { master ->
            !master.face && master.masterId.equals(it.masterId,true)
        } }
        if(unmatchedCrops.isNotEmpty()) preview.addView(paintedCaption("ภาพครอปใบหน้า ${unmatchedCrops.size} ภาพไม่มี MASTER รหัสตรงกัน • โปรดตรวจสอบก่อนส่ง",12f,gold),LinearLayout.LayoutParams(-1,-2))
        fun expandable(label:String,value:String) {
            val details=paintedCaption(label,13f,Color.CYAN,true)
            val body=paintedCaption(value,12f,Color.WHITE).apply { visibility=android.view.View.GONE }
            preview.addView(details,LinearLayout.LayoutParams(-1,-2))
            preview.addView(body,LinearLayout.LayoutParams(-1,-2))
            details.setOnClickListener { body.visibility=if(body.visibility==android.view.View.VISIBLE) android.view.View.GONE else android.view.View.VISIBLE }
        }
        expandable("รายละเอียดไฟล์ (แตะเพื่อดู)",imageList)
        expandable("คำสั่งสร้างภาพ (แตะเพื่อขยาย)",text)
        val shell=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(13,18,27))
        }
        shell.addView(ScrollView(this).apply {
            isFillViewport=false
            isVerticalScrollBarEnabled=true
            addView(preview)
        },LinearLayout.LayoutParams(-1,0,1f))
        val actions=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(12),dp(4),dp(12),dp(8))
        }
        // On short landscape screens the action group can scroll independently.
        val footer=ScrollView(this).apply { addView(actions); isFillViewport=false }
        val footerMax=(resources.displayMetrics.heightPixels*0.42f).toInt()
        shell.addView(footer,LinearLayout.LayoutParams(-1,minOf(dp(174),footerMax)))
        val back=takeMenuBack()
        val dialog=AlertDialog.Builder(this).setView(shell).create()
        if(back!=null) bindDialogNavigation(dialog,back) else installDialogBackKey(dialog)
        fun action(label:String,handler:()->Unit) {
            val button=MasterPreviewLabel(this,label,15f,Color.WHITE,true).apply {
                minimumHeight=dp(48)
                background=backdrop(Color.rgb(8,112,164),Color.rgb(5,59,112),Color.rgb(66,206,246))
                setOnClickListener { handler() }
                isFocusable=true
            }
            actions.addView(button,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(5) })
        }
        action("01 • ส่งและเปิด $destinationLabel") { dialog.dismiss(); launchShare() }
        action("02 • คัดลอกคำสั่ง") { dialog.dismiss(); copyCommand(text) }
        action("◀ ย้อนกลับ") { dialog.cancel() }
        dialog.show()
        dialog.window?.setLayout(-1,(resources.displayMetrics.heightPixels*0.85f).toInt())
    }

    private fun storyVisualGuide(mode: String): String {
        val aspect = plan?.optString("aspect_ratio","9:16") ?: "9:16"
        return neutralIdentityGuide(if (mode == "new") "CHARACTER MASTER ของเรื่องนี้" else "ภาพ MASTER ที่แนบ",aspect)
    }
    private fun sceneWardrobe(scene: JSONObject, person: JSONObject): String {
        val character=memoryId(person)
        val history=mutableListOf<WardrobeEntry>()
        val scenes=plan?.let { rows(it) }.orEmpty()
        for (item in scenes) {
            val people=item.optJSONArray("characters") ?: JSONArray()
            for(i in 0 until people.length()) {
                val actor=people.getJSONObject(i)
                if(memoryId(actor)!=character) continue
                val activity=WardrobeTimeline.activity(item.optString("activity").ifBlank { item.optString("action") })
                val beat=WardrobeBeat(character,item.optString("story_day"),actor.optString("wardrobe_event").ifBlank { item.optString("wardrobe_event") },
                    activity,item.optString("continuity_group"),actor.optString("outfit"),actor.optBoolean("wardrobe_change",item.optBoolean("wardrobe_change",false)))
                val outfit=WardrobeTimeline.resolve(beat,history)
                if(item === scene || (item.optInt("ep")==scene.optInt("ep") && item.optInt("scene")==scene.optInt("scene"))) return outfit
                history.add(WardrobeEntry(beat,outfit))
            }
        }
        return person.optString("outfit").ifBlank { WardrobeTimeline.resolve(WardrobeBeat(character,scene.optString("story_day"),scene.optString("wardrobe_event"),WardrobeTimeline.activity(scene.optString("activity").ifBlank { scene.optString("action") }),scene.optString("continuity_group"),""),history) }
    }
    private fun scenePropContinuity(scene: JSONObject, person: JSONObject): String {
        val character = memoryId(person)
        val scenes = plan?.let { rows(it) }.orEmpty()
        val currentIndex = scenes.indexOfFirst { it === scene || (it.optInt("ep") == scene.optInt("ep") && it.optInt("scene") == scene.optInt("scene")) }
        val storyDay = scene.optString("story_day").trim()
        val group = scene.optString("continuity_group").trim()
        val keys = listOf("backpack", "bag", "props", "accessories", "shoes", "footwear", "shoe_brand", "shoe_model", "shoe_color")
        val previous = if (currentIndex > 0) scenes.take(currentIndex).asReversed().firstNotNullOfOrNull { item ->
            val sameDay = storyDay.isNotBlank() && storyDay == item.optString("story_day").trim()
            val sameGroup = group.isNotBlank() && group == item.optString("continuity_group").trim()
            if (!sameDay && !sameGroup) null else {
                val cast = item.optJSONArray("characters") ?: JSONArray()
                (0 until cast.length()).mapNotNull { cast.optJSONObject(it) }.firstOrNull { memoryId(it) == character }
            }
        } else null
        val locked = keys.mapNotNull { field ->
            val current = person.optString(field).trim()
            val inherited = previous?.optString(field)?.trim().orEmpty()
            val value = if (current.isNotBlank()) current else inherited
            if (value.isBlank()) null else "$field=$value"
        }
        val change = person.optBoolean("prop_change", scene.optBoolean("prop_change", false))
        val details = if (locked.isEmpty()) "No structured prop details recorded; keep the same visible backpack, bag and footwear from the previous scene reference. Match each item’s exact color, silhouette, straps, pockets, shoe upper, sole, laces and any visible logo; do not invent a brand or change the color." else locked.joinToString("; ")
        return if (change) "PROP CHANGE EXPLICITLY ALLOWED: $details. Only change items actually specified by the story."
        else "PROP CONTINUITY LOCK [$character]: $details. Same story day or continuity group means identical carried equipment and accessories. Preserve the previously established backpack color and design, and keep the same shoes: brand/model only when verified in story or approved reference, shoe color, upper, sole, laces, logo placement, wear and wet/muddy condition. Never hallucinate or swap shoe brands. Do not replace, recolor or remove props unless the story explicitly records the action. If a previous scene reference exists, match it."
    }
    private fun characterAccuracyLock(scene: JSONObject, person: JSONObject, masterId: String): String {
        val outfit = sceneWardrobe(scene,person).trim()
        val character = person.optString("name").ifBlank { memoryId(person) }
        val group = scene.optString("continuity_group").trim()
        val continuity = if(group.isNotBlank()) "Group $group: preserve outfit between scenes unless wardrobe_change is true." else "Preserve outfit during the same story day unless explicitly changed."
        return listOf(
            "CHARACTER ACCURACY LOCK [$character]",
            "FACE LOCK: use only $masterId MASTER for this person's facial identity, skin tone, eyes, nose, lips, jaw and hairstyle. No face swapping or blending.",
            "BODY LOCK: preserve established natural body proportions from approved references. Never exaggerate or invent proportions.",
            "WARDROBE LOCK: follow exactly [$outfit], including specified colors, garments, collars, sleeves, fabrics, footwear and accessories. MASTER clothing must not override scene outfit.",
            "CONTINUITY LOCK: $continuity",
            scenePropContinuity(scene, person),
            "SELF-CHECK: compare visible identity to correct MASTER and each visible clothing detail to outfit. Correct only mismatched parts; preserve already-correct details."
        ).joinToString(" | ")
    }
    private fun sceneCastDescription(scene: JSONObject): String {
        val cast = scene.optJSONArray("characters") ?: return ""
        return (0 until cast.length()).joinToString("\n") { i ->
            val person = cast.getJSONObject(i)
            val master=masterFor(person)
            val exported=masterExportName(master,person.optString("master").startsWith("CHARACTER",true)) ?: person.optString("master")
            listOf("${person.optString("name")} → ${referenceId(exported)}",(if(detailedImageProfiles) memoryBrief(person) else ""),
                "ชุด: ${sceneWardrobe(scene,person)}",characterAccuracyLock(scene,person,referenceId(exported)),PerformanceDirection.text(person).takeIf { it.isNotBlank() }?.let { "การแสดง: $it" }.orEmpty())
                .filter { it.isNotBlank() }.joinToString(" | ") }
    }
    private fun cinematicBeatGuide(p: JSONObject, scene: JSONObject): String {
        val scenes = rows(p)
        val index = scenes.indexOfFirst { key(it) == key(scene) }
        val previous = scenes.getOrNull(index - 1)
        val next = scenes.getOrNull(index + 1)
        val cast = scene.optJSONArray("characters")
        val names = if(cast == null) emptyList() else (0 until cast.length()).mapNotNull { i ->
            cast.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }
        }
        val sceneTypes = listOf("DIALOGUE_EXCHANGE", "PHYSICAL_ACTION", "DISCOVERY", "REACTION", "CONFRONTATION", "INTERRUPTION", "SILENT_TENSION", "REVEAL")
        val explicitType = scene.optString("beat_type").trim()
        val actionText = listOf(scene.optString("action"),scene.optString("activity"),scene.optString("image_prompt")).joinToString(" ").lowercase()
        val type = explicitType.ifBlank {
            when {
                listOf("พบ", "เจอ", "ค้นพบ", "หลักฐาน", "discover", "find").any { it in actionText } -> "DISCOVERY"
                listOf("โกรธ", "ทะเลาะ", "เถียง", "กล่าวหา", "confront").any { it in actionText } -> "CONFRONTATION"
                listOf("ตกใจ", "ชะงัก", "สะดุ้ง", "reaction").any { it in actionText } -> "REACTION"
                listOf("วิ่ง", "เดิน", "หยิบ", "เปิดประตู", "action").any { it in actionText } -> "PHYSICAL_ACTION"
                listOf("เงียบ", "สบตา", "นิ่ง", "silent").any { it in actionText } -> "SILENT_TENSION"
                scene.optString("dialogue").isNotBlank() || scene.optString("dialog").isNotBlank() -> "DIALOGUE_EXCHANGE"
                else -> sceneTypes[(if(index < 0) 0 else index) % sceneTypes.size]
            }
        }
        val speech = scene.optString("dialogue").ifBlank { scene.optString("dialog") }
        val start = scene.optString("start_state").ifBlank { previous?.optString("end_state").orEmpty() }
        val end = scene.optString("end_state")
        val nextHook = next?.optString("start_state").orEmpty()
        val recentModes = scenes.take(if(index < 0) 0 else index).takeLast(3).map { it.optString("beat_type").trim() }.filter { it.isNotBlank() }
        val varietyWarning = if(recentModes.size >= 2 && recentModes.all { it == type })
            "Recent scenes repeatedly use $type. If story allows, vary camera framing, meaningful physical action, listening reaction or silence without altering established events."
        else "Avoid repeating the same static speaking pose or camera framing in adjacent scenes."
        val emotionalCause = scene.optString("emotion").ifBlank { scene.optString("mood") }
        val nextEmotion = next?.optString("emotion")?.ifBlank { next.optString("mood") }.orEmpty()
        val performance = "Emotion now: ${emotionalCause.ifBlank { "derive from current conflict" }}; next beat: ${nextEmotion.ifBlank { "respond to consequence" }}. Show changes through facial reaction, gesture and timing rather than exposition."
        val dialogueEstimate = speech.trim().length
        val dialogueQuality = when {
            dialogueEstimate == 0 -> "No scripted dialogue: preserve purposeful silence, sound and visual action; do not invent speech."
            dialogueEstimate > 85 -> "Dialogue length warning: $dialogueEstimate characters may exceed 8 seconds in Thai. Reduce to the essential exchange while retaining meaning and speaker identity; avoid clipped lines."
            else -> "Dialogue length: $dialogueEstimate characters. Allow natural Thai delivery and reaction pauses within 8 seconds; verify against rendered audio."
        }
        val previousGroup = previous?.optString("continuity_group").orEmpty()
        val currentGroup = scene.optString("continuity_group")
        val continuityAudit = if(currentGroup.isNotBlank() && previousGroup == currentGroup)
            "Same continuity group: preserve physical positions, prop ownership, wardrobe, lighting direction and unresolved actions across the cut."
        else "If time or location changes, establish the transition clearly; never assume an unexplained teleport or prop change."
        val scenePayoff = scene.optString("payoff").ifBlank { scene.optString("reveal") }
        val payoffRule = if(scenePayoff.isNotBlank()) "Required story payoff: $scenePayoff. Show it within the 8-second beat." else "Advance an existing conflict or question; do not invent an unrelated twist."
        val previousDialogue = previous?.optString("dialogue")?.ifBlank { previous.optString("dialog") }.orEmpty().trim()
        val repeatWarning = if(speech.isNotBlank() && previousDialogue.isNotBlank() && speech.trim() == previousDialogue)
            "Repeated dialogue matches the preceding scene exactly. Keep only if intentional; otherwise advance the exchange without inventing unrelated plot."
        else "Avoid repeated solo speeches and identical responses across consecutive scenes."
        val endStateQuality = if(end.isBlank())
            "No explicit end_state supplied: finish on a clear visible character position, prop state and emotional reaction that can become the next scene start."
        else "Required end_state: $end. Preserve it as the handoff into the next clip."
        val interaction = if(names.size > 1)
            "Cast: ${names.joinToString(", ")}. Avoid consecutive solo monologues; use natural question-answer, interruption, reaction, or meaningful silent interaction when supported by the story. Assign only one speaker per utterance."
        else "Single visible character: favor meaningful physical action, discovery, off-screen sound, or silent reaction over repetitive monologue; do not invent extra characters."
        return listOf(
            "DIRECTOR X CINEMATIC STORY ENGINE — EXACTLY 8 SECONDS",
            "Scene dramatic mode: $type (adapt to story logic; do not force a mode that contradicts the written scene).",
            "Timing: 0-2s visual hook or initiating action; 2-5s core exchange or event; 5-7s reaction or consequence; 7-8s meaningful end beat. Adjust timing naturally, never cram too many actions.",
            "Dialogue: $speech. Keep spoken Thai concise enough to fit actual 8-second delivery including pauses. Do not add unscripted speeches. If too long, preserve intent and shorten rather than cutting mid-sentence.",
            "Dialogue quality: $dialogueQuality",
            "Dialogue repetition: $repeatWarning",
            "End-state validation: $endStateQuality",
            "Interaction: $interaction",
            "Continuity audit: $continuityAudit",
            "Payoff: $payoffRule",
            "Continuity: previous scene end -> current start [${start.ifBlank { "follow preceding action naturally" }}]. Current end [${end.ifBlank { "finish with a clear state" }}]. Next scene setup [${nextHook.ifBlank { "carry forward the dramatic consequence" }}]. Maintain props, positions, emotions and knowledge.",
            "Variety: $varietyWarning Alternate speaking, listening, movement, discovery and silence; choose camera movement only when motivated by the action.",
            "Performance: $performance",
            "End beat: create a cause, decision, reveal or emotional question that advances the next scene, without inventing a new plot twist every clip.",
            "Image output remains the FIRST FRAME / START STATE of this scene; never depict the full eight-second sequence in one still."
        ).joinToString("\n")
    }
    private fun storySceneCommand(p: JSONObject, scene: JSONObject): String {
        val setting=listOf(scene.optString("location"),scene.optString("story_day"),SceneMoment.resolve(plan,scene.optInt("ep"),scene).time,scene.optString("activity"),scene.optString("props")).filter { it.isNotBlank() }.joinToString(" • ")
        val details=sceneCastDescription(scene)
        val people=scene.optJSONArray("characters") ?: JSONArray()
        val corrections=(0 until people.length()).mapNotNull { i ->
            val person=people.getJSONObject(i)
            val review=scene.optJSONObject("body_reviews")?.optJSONObject(memoryId(person))
            val status=bodyReviewStatus(scene,person)
            if(review!=null && status.startsWith("ต้องแก้") && review.optString("note").isNotBlank())
                "${person.optString("name")}: ${review.optString("note")} • แก้ให้กลับมาตรง MASTER โดยไม่เพิ่มสัดส่วนเอง" else null
        }.joinToString("; ")
        val action=scene.optString("action").ifBlank { scene.optString("image_prompt") }
        val continuity=listOf(cinematicBeatGuide(p,scene),scene.optString("start_state"),
            "ภาพก่อนหน้าใช้ดูสถานที่และสิ่งของ ชุดยึดฉากปัจจุบัน ตัวบุคคลยึด MASTER รายคน",corrections).filter { it.isNotBlank() }.joinToString(" • ")
        val sequence = rows(p)
        val position = sequence.indexOfFirst { key(it) == key(scene) }
        val lighting = CharacterContinuity.imageLighting(sequence.getOrNull(position-1),scene)
        return ImagePromptPolicy.scene(details,setting,action,p.optString("aspect_ratio","9:16"),
            if(p.optString("character_mode","original")=="new") "CHARACTER MASTER ที่แนบ" else "ภาพ MASTER ที่แนบ",
            scene.optString("framing"),lighting,continuity,"${key(scene)}.png")
    }

    private fun sendSceneImage(p: JSONObject, scene: JSONObject) {
        val cast = scene.optJSONArray("characters")
        val keys = if (cast != null) (0 until cast.length()).mapNotNull { FlowCast.id(cast.getJSONObject(it)) }
            else StoryIdentity.keysFromPrompt(scene.optString("image_prompt"))
        val original = p.optString("character_mode", "original") == "original"
        if (original && keys.isEmpty()) { notice("ฉากนี้ยังจับคู่ MASTER ไม่ได้ กรุณาอัปเดตบทให้มีชื่อตัวละครใน image_prompt หรือ characters"); return }
        val scenes = rows(p)
        val index = scenes.indexOfFirst { key(it) == key(scene) }
        val group = scene.optString("continuity_group")
        val previous = if (group.isBlank()) null else scenes.take(index).lastOrNull {
            it.optString("continuity_group") == group && it.optString("story_day")==scene.optString("story_day") && it.optString("location").trim().equals(scene.optString("location").trim(),true) && sceneFrameApproved(it)
        }
        val references = previous?.let { listOf(key(it) to image(it)) } ?: emptyList()
        val masterRefs = if(cast != null) (0 until cast.length()).map { cast.getJSONObject(it) }.map { person ->
            val source=masterFor(person)
            val exported=masterExportName(source,!original) ?: run { notice("ขาด MASTER ของ ${person.optString("name")}"); return }
            exported.substringBeforeLast('.') to source
        } else keys.map { id -> val source=File(project,"original_masters/$id.master").takeIf { it.exists() } ?: File(filesDir,"character_masters/$id.master"); "${id.uppercase()}_MASTER" to source }
        rememberScene(scene)
        val outfits=FlowReferencePrompt.people(scene).mapNotNull { person ->
            castOutfit(person).attachment(project)?.let { Triple(it.first,it.second,person.optString("name")) }
        }
        if(masterRefs.size+outfits.size>9) { notice("MASTER และชุดที่ยืนยันเกิน 9 ภาพ กรุณาแบ่งรายการ"); return }
        val safeReferences=references.take(9-masterRefs.size-outfits.size)
        val guide=outfits.mapIndexed { i,entry -> "Reference image ${masterRefs.size+i+1}: approved wardrobe only for ${entry.third}. Preserve pockets, cuffs, buttons, pattern and accessories. Original MASTER controls identity." }.joinToString("\n")
        shareProductionImage(p, FlowReferencePrompt.people(scene), storySceneCommand(p,scene)+appearanceGuide(FlowReferencePrompt.people(scene))+CharacterContinuity.guide(FlowReferencePrompt.people(scene))+"\n"+guide,masterRefs+outfits.map { it.first to it.second }+safeReferences)
    }
    private fun wholeStoryCommands() {
        val p = plan ?: return notice("นำเข้าแผนเรื่องก่อนครับ")
        val episodes = p.getJSONArray("episodes")
        val commands = (0 until episodes.length()).joinToString("\n\n") { i ->
            val ep = episodes.getJSONObject(i)
            rows(p).filter { it.getInt("ep") == ep.getInt("ep") }.joinToString("\n\n") { s -> storySceneCommand(p,s) } + "\n\n" + coverCommand(p,ep)
        }
        shareText("สร้างและแสดงภาพจริงตามรายการของเรื่อง ${p.getString("title")} เรียงครบทุก EP หนึ่งฉากหนึ่งภาพ เมื่อสร้างภาพฉากสุดท้ายของแต่ละ EP แล้วสร้างปกตามคำสั่งปกแยกต่างหาก หากติดข้อจำกัดให้แจ้งฉากล่าสุดเพื่อทำต่อ\n\n$commands")
    }
    private fun coverNames(p: JSONObject): List<String> {
        val eps = p.getJSONArray("episodes")
        return (0 until eps.length()).flatMap { i -> listOf("9x16","16x9").map { ratio -> "EP%02d_COVER_%s".format(eps.getJSONObject(i).getInt("ep"), ratio) } }
    }
    private fun coverFile(name: String, folder: File = project) = File(folder, "covers/$name.img")
    private fun coverCommand(p: JSONObject, ep: JSONObject): String {
        val number = ep.getInt("ep")
        val title = ep.optString("title")
        val scenes=ep.getJSONArray("scenes")
        val people=linkedMapOf<String,JSONObject>()
        for(i in 0 until scenes.length()) {
            val cast=scenes.getJSONObject(i).getJSONArray("characters")
            for(j in 0 until cast.length()) { val person=cast.getJSONObject(j); people.putIfAbsent(person.getString("name"),person) }
        }
        val refs=people.values.joinToString("\n") { person ->
            val master=masterFor(person)
            "${person.getString("name")} → ${masterExportName(master,false) ?: person.optString("master")} • ${person.optString("visual_description")} • Outfit: ${person.optString("outfit")}"
        }
        return listOf("9x16","16x9").joinToString("\n\n") { ratio ->
            FlowVisualDirection.cover(ratio,refs,p.optString("channel",originalChannel),p.getString("title"),number,title,
                ep.optString("tagline").ifBlank { p.optString("tagline") },ep.optString("cover_incident").ifBlank { scenes.getJSONObject(0).optString("action") })
        }
    }
    private fun sendCoverCommands() {
        val p = plan ?: return notice("นำเข้าบทและภาพฉากจาก ZIP ก่อนสร้างปก")
        val eps = p.getJSONArray("episodes")
        choiceMenu("🎨 สร้าง / ปรับปกจากภาพฉาก", listOf("สร้างปกทุก EP") + (0 until eps.length()).map { i ->
            val ep = eps.getJSONObject(i)
            "EP ${ep.getInt("ep")} • ${ep.optString("title")}" }) { index ->
            if (index == 0) {
                val references = (0 until eps.length()).map { i ->
                    rows(p).lastOrNull { it.getInt("ep") == eps.getJSONObject(i).getInt("ep") && image(it).exists() }
                }
                if (references.any { it == null }) notice("ยังมี EP ที่ไม่มีภาพฉาก กรุณานำเข้า ZIP หรือภาพฉากก่อน")
                else sendReferencedCovers(p, references.filterNotNull())
            } else {
                val ep = eps.getJSONObject(index - 1)
                val available = rows(p).filter { it.getInt("ep") == ep.getInt("ep") && image(it).exists() }
                if (available.isEmpty()) notice("EP นี้ยังไม่มีภาพฉาก กรุณานำเข้าภาพก่อน")
                else choiceMenu("เลือกภาพฉากต้นแบบของปก", available.map { "${key(it)} • ${it.optString("action")}" }) { selected ->
                    sendReferencedCovers(p, listOf(available[selected]))
                }
            }
        }
    }
    private fun sendReferencedCovers(p: JSONObject, references: List<JSONObject>) {
        val edits = EditText(this).apply { hint = "สิ่งที่อยากปรับ เช่น สี ตัวอักษร ตำแหน่งข้อความ (เว้นว่างได้)" }
        AlertDialog.Builder(this).setTitle("ปกจากภาพฉากที่นำเข้า")
            .setMessage("แนบภาพฉาก ${references.size} ภาพ ใช้ตัวละคร ชุด และสถานที่จากภาพเหล่านี้ สร้างปก 9:16")
            .setView(edits).setPositiveButton("ส่งไป ChatGPT") { _, _ ->
                val eps = p.getJSONArray("episodes")
                val commands = references.joinToString("\n\n") { scene ->
                    val ep = (0 until eps.length()).map { eps.getJSONObject(it) }.first { it.getInt("ep") == scene.getInt("ep") }
                    val number = ep.getInt("ep")
                    "สร้างปกแนวตั้ง 9:16 EP $number จากภาพ ${key(scene)} ที่แนบ หนึ่งภาพ ชื่อไฟล์ EP%02d_COVER_9x16.png\n".format(number)+
                        ImagePromptPolicy.coverReference("ภาพฉากที่แนบ")+"\nเหตุการณ์: ${scene.optString("action")}\n"+
                        CoverTypography.prompt(p.optString("channel",originalChannel),p.getString("title"),number,ep.optString("title"))
                }
                shareText("ใช้ภาพฉากที่แนบจากชุดงานที่นำเข้าเป็นต้นแบบปก แก้จากภาพเดิม โดยคงชุดและสถานที่ของภาพนั้น\nสิ่งที่ผู้ใช้ขอปรับ: ${edits.text.toString().ifBlank { "ออกแบบปกให้สวยงาม อ่านชัด" }}\n$commands\nแสดงปกจริงแยกไฟล์ และรวมเฉพาะปกที่สร้างใน ZIP สำหรับนำเข้ากลับ DIRECTOR X หากสร้างไม่ได้ให้แจ้งตามจริง", includeMasters = false, referenceImages = references.map { key(it) to image(it) })
            }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private var starterFlowPack = false
    private fun savedCoverSelection(story: JSONObject,folder: File): Map<String,Set<String>> {
        val eps=story.optJSONArray("episodes") ?: JSONArray()
        val scopes=listOf("STORY")+(0 until eps.length()).map { "EP%02d".format(eps.getJSONObject(it).getInt("ep")) }
        return scopes.distinct().mapNotNull { scope ->
            val key="cover_cast_${folder.name}_$scope"
            if(prefs.contains(key)) scope to prefs.getStringSet(key,emptySet()).orEmpty().toSet() else null
        }.toMap()
    }
    private val flowPackPicker = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if(uri!=null) {
            val current=if(starterFlowPack) null else plan?.let { JSONObject(it.toString()) }
            val sources=FlowCast.definitions(current).associate { person ->
                val id=FlowCast.id(person)!!
                id to
                if(current==null) File(filesDir,"character_masters/$id.master")
                else File(project,"original_masters/$id.master").takeIf { it.exists() } ?: File(filesDir,"character_masters/$id.master")
            }
            val destination=project
            val coverSelection=if(current!=null) savedCoverSelection(current,destination) else emptyMap()
            val wardrobeMasterIds=if(current!=null) {
                val eps=current.getJSONArray("episodes")
                (0 until eps.length()).flatMap { i ->
                    val number=eps.getJSONObject(i).getInt("ep")
                    SimpleProductionCommands.imageTasks(current,number,coverSelection)
                }.associate { task -> task.id to task.references.mapNotNull { person ->
                    val id=referenceId(person.optString("master"))
                    val file=runCatching { masterFor(person) }.getOrNull() ?: return@mapNotNull null
                    val digest=runCatching { MasterLibrary.digest(file.readBytes()) }.getOrNull() ?: return@mapNotNull null
                    if(prefs.getBoolean(wardrobeSourceKey(destination.name,id,digest,person),WardrobeEvidence.useMasterOutfit(person.optString("outfit")))) id else null
                }.toSet() }
            } else emptyMap()
            val storyRevision=if(current!=null) File(destination,"story.json").takeIf { it.isFile }?.let { EpisodeMedia.digest(it) } else null
            val memory=JSONObject()
            sources.forEach { (id,file) -> memory.put(id,characterMemory.read(id,file)) }
            background {
                contentResolver.openOutputStream(uri)!!.use { output ->
                    if(current!=null) SimpleProductionCommands.write(output,current,coverSelection,wardrobeMasterIds)
                    else FlowProductionPack.write(output,null,sources,memory,categories.first(),originalChannel)
                }
                if(storyRevision!=null) File(destination,"flow_pack_exported.sha256").writeText(storyRevision)
            }
        }
    }
    private val flowCodePicker = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if(uri!=null) runCatching {
            val text=prefs.getString("pending_flow_code","").orEmpty()
            require(text.isNotBlank()) { "ไม่มีคำสั่งให้บันทึก" }
            contentResolver.openOutputStream(uri)!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        }.onSuccess { notice("บันทึกไฟล์คำสั่งแล้ว") }.onFailure { notice("บันทึกไม่สำเร็จ: ${it.message}") }
    }
    private fun sendStoryPackage(code: String) {
        runCatching {
            val destination=File(cacheDir,"character_master_exports/${UUID.randomUUID()}").apply { mkdirs() }
            val uris=arrayListOf<Uri>()
            val command=File(destination,"FLOW_STORY_COMMAND.txt").apply { writeText(code,Charsets.UTF_8) }
            uris.add(FileProvider.getUriForFile(this,"$packageName.fileprovider",command))
            FlowProductionPack.names.keys.forEach { id ->
                val source=File(project,"original_masters/$id.master").takeIf { it.isFile } ?: File(filesDir,"character_masters/$id.master")
                val name=masterExportName(source,false) ?: error("อ่าน MASTER ของ ${FlowProductionPack.names[id]} ไม่ได้")
                val image=File(destination,name); source.copyTo(image)
                uris.add(FileProvider.getUriForFile(this,"$packageName.fileprovider",image))
            }
            val intro="อ่าน FLOW_STORY_COMMAND.txt และ MASTER ทั้ง 3 ภาพที่แนบ แล้วเริ่มเขียนบทตามคำสั่ง สร้าง story.json และ ZIP บทให้ดาวน์โหลดเพื่อนำกลับเข้า DIRECTOR X ไม่สร้างภาพหรือวิดีโอในขั้นตอนนี้\n\n$code"
            val intent=buildStoryPackageIntent(intro,uris)
            val chooser=Intent.createChooser(intent,"เลือกแอป AI สำหรับเขียนบท").apply {
                clipData=intent.clipData; addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(chooser)
        }.onFailure { notice("ส่งชุดวางบทไม่สำเร็จ: ${it.message}\nใช้ดูคำสั่งหรือบันทึกไฟล์เพื่อลองใหม่ได้") }
    }
    private val builtInPropCatalog = listOf("ดาบเงาจันทรา", "ดาบเวทมนตร์แสงฟ้า", "ดาบอัศวินสุริยัน", "ดาบมังกรเพลิง", "คทาดวงดาวและกาลเวลา", "คทาผู้พิทักษ์แสง", "คทาผลึกเหมันต์", "หอกผู้พิทักษ์นภา", "โล่อัศวินศักดิ์สิทธิ์", "ดาบพลังงานจักรกล", "ธนูผู้พิทักษ์พงไพร", "โล่พลังงานไซเบอร์", "คทาปราบวิญญาณ", "ดาบอาคมโบราณ", "มีดหมอพิธีกรรม", "ถุงมือควบคุมพลัง", "ตะเกียงส่องวิญญาณ", "หนังสือผนึกคำสาป", "กุญแจประตูมิติ", "ลูกประคำและเครื่องรางป้องกัน")
    private fun customPropRecords(): JSONArray = JSONArray(prefs.getString("custom_prop_registry_v1","[]") ?: "[]")
    private val propCatalog: List<String> get() = builtInPropCatalog + customPropRecords().let { rows -> (0 until rows.length()).map { rows.getJSONObject(it).getString("name") } }
    private fun openPropMaster(id: String): java.io.InputStream {
        val rows=customPropRecords()
        val row=(0 until rows.length()).map { rows.getJSONObject(it) }.firstOrNull { it.getString("id")==id }
        if(row==null) return assets.open("prop_masters/$id.png")
        val file=File(filesDir,"custom_prop_masters/$id.master")
        val bytes=file.readBytes()
        require(MasterLibrary.digest(bytes)==row.getString("sha256")) { "MASTER อุปกรณ์ไม่ผ่าน SHA-256: $id" }
        return bytes.inputStream()
    }
    private val customPropPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val name=prefs.getString("pending_custom_prop_name",null)
        prefs.edit().remove("pending_custom_prop_name").apply()
        if(uri!=null && name!=null) runCatching {
            val bytes=requireNotNull(contentResolver.openInputStream(uri)).use { it.readBytes() }
            saveCustomPropMaster(name,bytes)
        }.onSuccess { notice("เพิ่ม MASTER อุปกรณ์สำเร็จ") }.onFailure { notice(it.message ?: "เพิ่ม MASTER ไม่สำเร็จ") }
    }
    private fun saveCustomPropMaster(name: String, bytes: ByteArray): String {
            val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
            android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
            require(bounds.outWidth>0 && bounds.outHeight>0) { "ไฟล์ไม่ใช่ภาพ" }
            require(propCatalog.none { it.equals(name,true) }) { "ชื่ออุปกรณ์ซ้ำ" }
            val rows=customPropRecords()
            val id=propId(builtInPropCatalog.size+rows.length())
            val file=File(filesDir,"custom_prop_masters/$id.master")
            file.parentFile!!.mkdirs()
            require(!file.exists()) { "รหัสอุปกรณ์ซ้ำ" }
            file.writeBytes(bytes)
            try {
                rows.put(JSONObject().put("id",id).put("name",name).put("sha256",MasterLibrary.digest(bytes)))
                check(prefs.edit().putString("custom_prop_registry_v1",rows.toString()).commit()) { "บันทึกทะเบียนไม่ได้" }
            } catch(e: Exception) { file.delete(); throw e }
            return id
    }
    private fun importCustomPropMaster() {
        val name=EditText(this).apply { hint="ชื่ออาวุธหรืออุปกรณ์"; isSingleLine=true }
        val dialog=AlertDialog.Builder(this).setTitle("นำเข้า MASTER • อาวุธและอุปกรณ์").setView(name).setPositiveButton("เลือกภาพ",null).setNegativeButton("ยกเลิก",null).showNavigationDirector()
        dialog.getButton(-1).setOnClickListener {
            val value=name.text.toString().trim()
            if(value.isBlank() || propCatalog.any { it.equals(value,true) }) { notice("กรอกชื่ออุปกรณ์ที่ไม่ซ้ำ"); return@setOnClickListener }
            if(prefs.edit().putString("pending_custom_prop_name",value).commit()) { dialog.dismiss(); customPropPicker.launch(arrayOf("image/*")) }
        }
    }
    private fun propId(index: Int) = "PROP_%02d_MASTER".format(index+1)
    private fun characterPropKey(master: String) = "character_prop_${project.name}_${referenceId(master).lowercase()}"
    private fun characterProp(master: String) = prefs.getString(characterPropKey(master), "").orEmpty()
    private fun characterPropMenu(story: JSONObject) {
        val people=rows(story).flatMap { FlowReferencePrompt.people(it) }.distinctBy { referenceId(it.optString("master")).lowercase() }.filter { it.optString("master").isNotBlank() }
        if(people.isEmpty()) return notice("ไม่พบตัวละครที่มี MASTER ในเรื่อง")
        val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(12),dp(16),dp(12)) }
        panel.addView(TextView(this).apply { text="ผูกอุปกรณ์ประจำตัวละคร • บันทึกเฉพาะเรื่องนี้ • ไม่ได้หมายความว่าต้องปรากฏทุกซีน\nกำหนดแล้วให้ใช้เมนู AI วิเคราะห์บทเพื่อตรวจแต่ละซีน" })
        val spinners=people.map { person ->
            val master=referenceId(person.getString("master"))
            panel.addView(TextView(this).apply { text="${person.optString("name")} • $master"; setTypeface(null,Typeface.BOLD) })
            Spinner(this).apply {
                adapter=ArrayAdapter(this@StudioActivity,android.R.layout.simple_spinner_dropdown_item,listOf("ไม่กำหนด")+propCatalog.mapIndexed { index,name -> "$name • ${propId(index)}" })
                setSelection(propCatalog.indices.indexOfFirst { propId(it)==characterProp(master) }.let { if(it<0) 0 else it+1 })
                panel.addView(this)
            }
        }
        AlertDialog.Builder(this).setTitle("อุปกรณ์ประจำตัวละคร").setView(ScrollView(this).apply { addView(panel) }).setPositiveButton("บันทึก") { _,_ ->
            val editor=prefs.edit()
            people.forEachIndexed { index,person -> val selected=spinners[index].selectedItemPosition; editor.putString(characterPropKey(person.getString("master")),if(selected<=0) "" else propId(selected-1)) }
            editor.apply(); notice("บันทึกอุปกรณ์ประจำตัวละครแล้ว • ตรวจซีนด้วยเมนู AI ก่อนสร้างภาพ")
        }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private fun propReviewStamp(scene: JSONObject): String = ReviewFingerprints.props(scene)+":"+image(scene).let { if(it.isFile) runCatching { MasterLibrary.digest(it.readBytes()) }.getOrDefault("image-unreadable") else "no-image" }
    private fun propReviewStatus(scene: JSONObject): String {
        val pref="props_review_${project.name}_${key(scene)}"
        var saved=prefs.getString(pref,"").orEmpty()
        val current=propReviewStamp(scene)

        return when { saved.isBlank() -> "ยังไม่ได้ตรวจ"; saved==current -> "ผู้ใช้ตรวจบทแล้ว"; else -> "บทเปลี่ยน • ตรวจอีกครั้ง" }
    }
    private fun sameOpenStory(snapshot: String): Boolean {
        val current=plan ?: return false
        // rows adds episode numbers for display; normalize both snapshots before comparison.
        rows(current)
        return StorySnapshot.same(snapshot,current)
    }
    private fun suggestSceneObjects(story: JSONObject) {
        if(GeminiStoryService.running) return notice("กรุณารอหรือหยุดงานเขียนบทก่อนวิเคราะห์สิ่งของ")
        val providers=StoryProvider.eligible(this).filter { it.hasKey(this) }
        if(providers.isEmpty()) return notice("กรุณาตั้งค่า API เขียนบทก่อนใช้ AI")
        val scenes=rows(story)
        if(scenes.isEmpty()) return notice("ยังไม่มีฉากให้วิเคราะห์")
        val projectId=project.name
        val snapshot=story.toString()
        val fantasy=ChannelFeaturePolicy.hasFantasyTools(story.optString("channel"))
        val bindings=if(fantasy) scenes.flatMap { FlowReferencePrompt.people(it) }.distinctBy { it.optString("master") }.mapNotNull { person ->
            characterProp(person.optString("master")).takeIf { it.isNotBlank() }?.let { "${person.optString("name")}: $it" }
        }.joinToString("\n") else ""
        val context=JSONArray(scenes.map { scene -> JSONObject().put("scene_id",key(scene)).put("action",scene.optString("action")).put("start_state",scene.optString("start_state")).put("end_state",scene.optString("end_state")).put("props",scene.optString("props")).put("characters",JSONArray(FlowReferencePrompt.people(scene).map { it.optString("name") })) })
        if(context.toString().length>100000) return notice("บทมีขนาดใหญ่เกินไปสำหรับวิเคราะห์ครั้งเดียว • ตรวจทีละฉากได้")
        notice("กำลังวิเคราะห์สิ่งของจากบท • ไม่มีการเปลี่ยนบทจนกว่าจะเลือกและบันทึก")
        Thread {
            val properties=JSONObject()
            listOf("scene_id","item","holder","details","continuity_id","evidence").forEach { properties.put(it,JSONObject().put("type","string")) }
            val item=JSONObject().put("type","object").put("properties",properties).put("required",JSONArray(listOf("scene_id","item","holder","details","continuity_id","evidence")))
            val schema=JSONObject().put("type","object").put("properties",JSONObject().put("items",JSONObject().put("type","array").put("items",item))).put("required",JSONArray().put("items"))
            val prompt="""Extract objects explicitly present in the supplied scene descriptions. Return items with scene_id, item (Thai when possible), holder (exact visible character name or empty), details (only explicit properties), continuity_id (short stable ID only when the same object is supported by story; otherwise empty), evidence (exact verbatim substring of action, start_state, end_state or props). Distinguish initial objects from later actions; do not claim any image has been checked. If a generic tool is unspecified, call it เครื่องมือไม่ระบุชนิด and do not invent a type. Do not invent props, holders, colors, links or events. Fantasy character bindings are hints, not evidence of appearance. Return JSON only.
FANTASY CHARACTER BINDINGS:
$bindings
SCENES:
$context"""
            var answer: JSONObject?=null
            for(provider in providers) {
                answer=runCatching { StoryClientFactory.create(provider,provider.key(this),provider.model(this),{ false },automaticRetry=false,context=this@StudioActivity).generate(prompt,schema) }.getOrNull()?.takeIf { it.optJSONArray("items")!=null }
                if(answer!=null) break
            }
            val result=answer
            runOnUiThread {
                if(isFinishing || isDestroyed) return@runOnUiThread
                if(result==null) { notice("AI วิเคราะห์ไม่ได้ กรุณาตรวจ API แล้วลองใหม่ • บทเดิมไม่เปลี่ยน"); return@runOnUiThread }
                if(project.name!=projectId || !sameOpenStory(snapshot)) { notice("เรื่องเปลี่ยนระหว่างวิเคราะห์ กรุณาเริ่มใหม่"); return@runOnUiThread }
                val allowed=scenes.associateBy { key(it) }
                val proposals=PropSuggestionReview.valid(result,allowed)
                if(proposals.isEmpty()) { notice("ไม่พบข้อเสนอที่มีหลักฐานตรงกับบท • ตรวจหรือเพิ่มเองรายฉากได้"); return@runOnUiThread }
                // valid() has already checked that evidence is a verbatim substring of this scene.
                // Accept evidence from action/end_state/props as well as start_state.
                // Do not persist inferred color, brand, model or continuity without literal evidence.
                val confirmed=proposals.map { row ->
                    val evidence=row.optString("evidence")
                    val safe=JSONObject(row.toString())
                    if(!evidence.contains(row.optString("details"),ignoreCase=true) || row.optString("details").isBlank())
                        safe.put("details","")
                    // Continuity is a cross-scene claim; do not approve it from one scene's text.
                    safe.put("continuity_id","")
                    safe
                }
                val needsReview=proposals.filter { row ->
                    row.optString("continuity_id").isNotBlank() ||
                        (row.optString("details").isNotBlank() && !row.optString("evidence").contains(row.optString("details"),ignoreCase=true))
                }
                fun thaiItem(v: String): String = when(v.trim().lowercase()) {
                    "megaphone" -> "โทรโข่ง"
                    "topo map", "topographic map" -> "แผนที่ภูมิประเทศ"
                    "backpack" -> "กระเป๋าเป้"
                    "radio" -> "วิทยุสื่อสาร"
                    "communication devices" -> "อุปกรณ์สื่อสาร"
                    else -> v.ifBlank { "ยังไม่ระบุชื่อสิ่งของ" }
                }
                val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(12),dp(16),dp(12)) }
                panel.addView(TextView(this).apply {
                    text="AI วิเคราะห์จากบทแล้ว • กดยืนยันครั้งเดียวเพื่อบันทึกเฉพาะรายการที่มีหลักฐานตรงบท\n" +
                        "พร้อมบันทึก ${confirmed.size} รายการ • รายละเอียด/กลุ่มที่ยังไม่ยืนยัน ${needsReview.size} รายการ\n" +
                        "ยังไม่ได้ตรวจภาพจริง และไม่ถือว่าอนุมัติ MASTER หรือภาพ"
                    setPadding(0,0,0,dp(12))
                })
                proposals.forEach { row ->
                    val safe=true
                    val id=row.optString("scene_id")
                    val holder=row.optString("holder").ifBlank { "ยังไม่ระบุผู้ใช้" }
                    val item=thaiItem(row.optString("item"))
                    panel.addView(TextView(this).apply {
                        text="✓ พร้อมบันทึกชื่อสิ่งของจากบท"+
                            "\n$id • $item\nผู้ใช้: $holder\n" +
                            "รายละเอียด AI เสนอ (ยังไม่ยืนยัน): "+row.optString("details").ifBlank { "ยังไม่ระบุ" }+
                            "\nกลุ่มต่อเนื่อง AI เสนอ (ยังไม่ยืนยัน): "+row.optString("continuity_id").ifBlank { "ยังไม่ระบุ" }
                        setPadding(dp(12),dp(12),dp(12),dp(12))
                    })
                }
                val feedback=TextView(this).apply { setPadding(0,dp(8),0,dp(8)) }
                panel.addView(feedback)
                val dialog=AlertDialog.Builder(this).setTitle("✨ ตรวจสิ่งของที่ AI เสนอ • ${proposals.size} รายการ")
                    .setView(ScrollView(this).apply { addView(panel) }).setPositiveButton("ยืนยันและบันทึก ${confirmed.size} รายการ",null).setNegativeButton("ยกเลิก",null).showNavigationDirector()
                dialog.getButton(-1).setOnClickListener {
                    if(project.name!=projectId || !sameOpenStory(snapshot)) { notice("เรื่องเปลี่ยนระหว่างตรวจ กรุณาเริ่มใหม่"); return@setOnClickListener }
                    val selected=confirmed
                    if(selected.isEmpty()) { feedback.text="ไม่มีรายการที่มีหลักฐานตรงบทเพียงพอ กรุณาตรวจรายละเอียดก่อนบันทึก"; return@setOnClickListener }
                    runCatching {
                        val previous=plan ?: error("ไม่พบเรื่อง")
                        val candidate=JSONObject(previous.toString())
                        val targets=rows(candidate).associateBy { key(it) }
                        selected.groupBy { it.optString("scene_id") }.forEach { (id,items) -> PropSuggestionReview.apply(targets.getValue(id),items) }
                        plan=candidate
                        try { saveStory() } catch(e: Exception) { plan=previous; throw e }
                    }.onSuccess {
                        prefs.edit().putLong("flow_props_saved_at_${project.name}",System.currentTimeMillis()).apply()
                        dialog.dismiss()
                        render()
                        notice("บันทึกสิ่งของจากบท ${selected.size} รายการแล้ว • เปิดคำสั่ง Flow")
                        commandCardsMenu()
                    }.onFailure { notice(it.message ?: "บันทึกไม่ได้ • บทเดิมไม่เปลี่ยน") }
                }
            }
        }.start()
    }
    private fun reviewSceneProps(story: JSONObject) {
        val scenes=rows(story)
        if(scenes.isEmpty()) return notice("ยังไม่มีฉากให้ตรวจ")
        val options=scenes.map { scene ->
            val props=scene.optString("props").trim().ifBlank { "ยังไม่ระบุสิ่งของในบท" }
            "${key(scene)} • ${propReviewStatus(scene)}\nสิ่งของ: ${props.take(100)}"
        }
        choiceMenu("ขั้นตอน 2 • ตรวจสิ่งของในบท\nเลือกฉากหรือตัวช่วย AI",listOf("✨ ให้ AI เสนอสิ่งของและความต่อเนื่อง • ตรวจและเลือก")+options) { selected ->
            if(selected==0) { suggestSceneObjects(story); return@choiceMenu }
            val scene=scenes[selected-1]
            val cast=FlowReferencePrompt.people(scene).joinToString("、") { it.optString("name") }.ifBlank { "ยังไม่ระบุตัวละคร" }
            val start=scene.optString("start_state").ifBlank { "ยังไม่ระบุ" }
            val editor=EditText(this).apply {
                hint="ระบุสิ่งของและผู้ใช้ เช่น กวิน: จอบ; เพ็ญศรี: ถังน้ำ"
                setText(scene.optString("props")); minLines=3
            }
            val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(12),dp(16),dp(12)) }
            panel.addView(TextView(this).apply { text="ตัวละคร: $cast\nต้นฉากจากบท: $start\n\nระบุชื่อสิ่งของและผู้ใช้ตามบท หากไม่ชัดเจนให้ระบุว่ายังไม่ทราบ\n\n📷 ยังไม่ได้ตรวจภาพจริง • ตรวจว่าสิ่งของอยู่ในภาพเริ่มต้นด้วยตนเอง\nข้อมูลนี้ใช้ประกอบคำสั่งภาพ ไม่เปลี่ยนภาพที่สร้างไว้แล้ว • หากเปลี่ยนการกระทำ ให้แก้รายละเอียดฉากและคำสั่ง Flow ด้วย" })
            panel.addView(editor)
            val dialog=AlertDialog.Builder(this).setTitle("${key(scene)} • ตรวจสิ่งของในบท").setView(ScrollView(this).apply { addView(panel) })
                .setPositiveButton("บันทึกและยืนยันตรวจบท",null).setNeutralButton("แก้รายละเอียดฉาก",null).setNegativeButton("กลับ",null).showNavigationDirector()
            dialog.getButton(-3).setOnClickListener { dialog.dismiss(); editScene(scene) }
            dialog.getButton(-1).setOnClickListener {
                if(plan!==story) { notice("เรื่องเปลี่ยนแล้ว กรุณาเปิดตรวจใหม่"); return@setOnClickListener }
                val old=scene.optString("props")
                scene.put("props",editor.text.toString().trim())
                runCatching { saveStory() }.onSuccess {
                    val statusSaved=prefs.edit().putString("props_review_${project.name}_${key(scene)}",propReviewStamp(scene)).putLong("flow_props_saved_at_${project.name}",System.currentTimeMillis()).commit()
                    val imageNote=if(image(scene).isFile) "ฉาก ${key(scene)} มีภาพบันทึกไว้ • ตรวจภาพเดิมและคำสั่ง Flow อีกครั้ง" else "ฉาก ${key(scene)} ยังไม่พบภาพที่บันทึกในแอป"
                    dialog.dismiss(); render()
                    showPropsNext(if(statusSaved) "บันทึกและยืนยันตรวจบท ${key(scene)} แล้ว\n$imageNote" else "บันทึกบทแล้ว แต่บันทึกสถานะตรวจไม่สำเร็จ กรุณาตรวจอีกครั้ง")
                }.onFailure { scene.put("props",old); notice(it.message ?: "บันทึกไม่ได้") }
            }
        }
    }
    // Round 1: generate all episode Flow commands in one action; never claim video was rendered.
    private fun autoFlowEpisode(story: JSONObject, number: Int) {
        val tasks=runCatching { SimpleProductionCommands.videoTasks(story,number) }.getOrElse {
            notice("ยังสร้างคำสั่ง Flow ไม่ได้: ${it.message ?: "ตรวจบทอีกครั้ง"}")
            return
        }
        if(tasks.isEmpty()) { notice("EP.$number ยังไม่มีฉากสำหรับคำสั่ง Flow"); return }
        val issues=ProductionCommandCheck.issues(story)
        if(issues.isNotEmpty()) {
            AlertDialog.Builder(this).setTitle("ต้องตรวจบทก่อนสร้างคำสั่ง Flow")
                .setMessage("พบข้อควรแก้ ${issues.size} รายการ\n"+issues.take(8).joinToString("\n"))
                .setPositiveButton("เปิดรายการตรวจ") { _,_ -> productionCheckMenu(story) }
                .setNegativeButton("กลับ",null).showNavigationDirector()
            return
        }
        val content=tasks.mapIndexed { index,task ->
            "ฉาก ${index+1}/${tasks.size} • ${task.id}\n"+
                SimpleProductionCommands.block(task,index,false)
        }.joinToString("\n\n--------------------\n\n")
        val file=File(project,"EP%02d_FLOW_AUTO.txt".format(number))
        val saved=runCatching {
            val temp=File(project,file.name+".tmp")
            temp.writeText(content,Charsets.UTF_8)
            if(!temp.renameTo(file)) {
                temp.delete()
                error("ไม่สามารถบันทึกไฟล์คำสั่ง Flow ได้")
            }
            prefs.edit().putInt("auto_flow_count_${project.name}_$number",tasks.size)
                .putLong("auto_flow_saved_at_${project.name}_$number",System.currentTimeMillis()).commit()
        }.getOrElse { notice("บันทึกคำสั่ง Flow ไม่สำเร็จ: ${it.message}"); return }
        if(!saved) { notice("บันทึกสถานะคำสั่ง Flow ไม่สำเร็จ"); return }
        val stamp=java.text.SimpleDateFormat("dd/MM/yyyy HH:mm",java.util.Locale("th","TH")).format(java.util.Date())
        val dialog=showFlowScenes("คำสั่ง Flow EP.$number • ${tasks.size} ฉาก",
            content,
            file.name)
        dialog.getButton(-2)?.text="ปิด"
    }

    // Phase 1: one-tap batch generation; existing episode files are never overwritten.
    private fun autoFlowAllEpisodes(story: JSONObject, autoContinue: Boolean = false) {
        val issues=ProductionCommandCheck.issues(story)
        if(issues.isNotEmpty()) {
            AlertDialog.Builder(this).setTitle("ตรวจบทก่อนสร้าง Flow ทั้งเรื่อง")
                .setMessage("พบข้อควรแก้ ${issues.size} รายการ")
                .setPositiveButton("เปิดรายการตรวจ") { _,_ -> productionCheckMenu(story) }
                .setNegativeButton("ปิด",null).showNavigationDirector()
            return
        }
        val eps=story.optJSONArray("episodes") ?: return notice("ยังไม่มีตอน")
        var created=0
        var skipped=0
        val failures=mutableListOf<String>()
        for(i in 0 until eps.length()) {
            val ep=eps.optJSONObject(i)?.optInt("ep",0) ?: continue
            if(ep<=0) continue
            val file=File(project,"EP%02d_FLOW_AUTO.txt".format(ep))
            if(file.isFile) { skipped++; continue }
            runCatching {
                val tasks=SimpleProductionCommands.videoTasks(story,ep)
                require(tasks.isNotEmpty()) { "ไม่มีฉาก" }
                val content=tasks.mapIndexed { index,task ->
                    "ฉาก ${index+1}/${tasks.size} • ${task.id}\n"+
                        SimpleProductionCommands.block(task,index,false)
                }.joinToString("\n\n--------------------\n\n")
                val temp=File(project,file.name+".tmp")
                try {
                    temp.writeText(content,Charsets.UTF_8)
                    check(temp.renameTo(file)) { "บันทึกไฟล์ไม่สำเร็จ" }
                } finally { if(temp.exists()) temp.delete() }
                prefs.edit().putInt("auto_flow_count_${project.name}_$ep",tasks.size)
                    .putLong("auto_flow_saved_at_${project.name}_$ep",System.currentTimeMillis()).commit()
                created++
            }.onFailure { failures.add("EP.$ep • ${it.message ?: "สร้างไม่สำเร็จ"}") }
        }
        val summary="สร้างใหม่ $created ตอน • ข้ามไฟล์เดิม $skipped ตอน • ผิดพลาด ${failures.size} ตอน"+
            if(failures.isEmpty()) "" else "\n\n"+failures.take(8).joinToString("\n")
        if (autoContinue && failures.isEmpty()) {
            // Recheck persisted artifacts before choosing the next stage. Avoid recursion on invalid files.
            val verified=(0 until eps.length()).all { i -> verifiedFlowFile(eps.optJSONObject(i)?.optInt("ep",0) ?: 0) }
            if(verified) continueFlowOneTap(story) else notice("ตรวจไฟล์คำสั่ง Flow ไม่ผ่าน กรุณาตรวจข้อมูลเดิม")
        } else {
            AlertDialog.Builder(this).setTitle("Flow ทั้งเรื่อง • ผลการทำงาน")
                .setMessage(summary+"\n\nไฟล์คำสั่งพร้อมตรวจและคัดลอก ยังไม่ได้ส่งไปสร้างวิดีโอ")
                .setPositiveButton("ทำงานต่อ") { _,_ ->
                    if (failures.isEmpty()) imageBatchFivePlan(story) else commandCardsMenu()
                }
                .setNegativeButton("ปิด",null).showNavigationDirector()
        }
    }

    // Planning only: ChatGPT Plus does not provide an in-app image-generation API.
    private fun verifiedFlowFile(episode: Int): Boolean {
        val file = File(project, "EP%02d_FLOW_AUTO.txt".format(episode))
        return file.isFile && file.length() > 0L &&
            runCatching { file.inputStream().bufferedReader(Charsets.UTF_8).use { it.readLine() != null } }
                .getOrDefault(false)
    }

    private fun verifiedSceneImage(episode: Int, scene: Int): Boolean {
        val file = File(project, "images/EP%02d_SC%03d.img".format(episode, scene))
        if (!file.isFile || file.length() <= 0L) return false
        return runCatching {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(file.path, bounds)
            bounds.outWidth > 0 && bounds.outHeight > 0
        }.getOrDefault(false)
    }

    private fun verifiedSceneVideo(episode: Int, scene: Int): Boolean {
        val file = File(project, "videos/EP%02d_SC%03d.mp4".format(episode, scene))
        if (!file.isFile || file.length() <= 0L) return false
        return runCatching {
            val reader = android.media.MediaMetadataRetriever()
            try {
                reader.setDataSource(file.path)
                val duration = reader.extractMetadata(
                    android.media.MediaMetadataRetriever.METADATA_KEY_DURATION
                )?.toLongOrNull() ?: 0L
                duration > 0L
            } finally {
                reader.release()
            }
        }.getOrDefault(false)
    }

    private fun verifiedFinalOutput(episode: Int): Boolean {
        if (episode <= 0) return false
        return movieJobs(episode).any { job ->
            val output = File(job, "output.mp4")
            if (!output.isFile || output.length() <= 0L ||
                readMovieState(job).optString("state") != "complete") return@any false
            val result = runCatching { JSONObject(File(job, "result.json").readText()) }
                .getOrNull() ?: return@any false
            if (result.optInt("width") != EpisodeRules.WIDTH ||
                result.optInt("height") != EpisodeRules.HEIGHT) return@any false
            val originalFingerprint = result.optString("fingerprint")
            if (originalFingerprint.isBlank() ||
                !runCatching { movieFingerprint(episode) == originalFingerprint }
                    .getOrDefault(false)) return@any false
            runCatching {
                val reader = android.media.MediaMetadataRetriever()
                try {
                    reader.setDataSource(output.path)
                    (reader.extractMetadata(
                        android.media.MediaMetadataRetriever.METADATA_KEY_DURATION
                    )?.toLongOrNull() ?: 0L) > 0L
                } finally {
                    reader.release()
                }
            }.getOrDefault(false)
        }
    }

    private fun imageBatchFivePlan(story: JSONObject) {
        val eps=story.optJSONArray("episodes") ?: return notice("ยังไม่มีตอน")
        val lines=mutableListOf<String>()
        var totalScenes=0
        var totalPending=0
        var totalBatches=0
        for(i in 0 until eps.length()) {
            val episode=eps.optJSONObject(i) ?: continue
            val number=episode.optInt("ep",i+1)
            val scenes=episode.optJSONArray("scenes")
            val sceneIds=(0 until (scenes?.length() ?: 0)).mapNotNull { index ->
                scenes?.optJSONObject(index)?.optInt("scene",0)?.takeIf { it>0 }
            }
            if(sceneIds.size != (scenes?.length() ?: 0) || sceneIds.distinct().size != sceneIds.size) {
                lines.add("EP.$number • หมายเลขซีนไม่ถูกต้องหรือซ้ำ กรุณาตรวจบท")
                continue
            }
            val verified=sceneIds.filter { verifiedSceneImage(number, it) }.toSet()
            val snapshot=ProductionStateEngine.evaluate(
                sceneIds, ProductionCommandCheck.issues(story).isEmpty(), verified,
                verifiedFlowFile(number)
            )
            val pending=snapshot.missingSceneIds
            totalScenes+=sceneIds.size
            totalPending+=pending.size
            val batches=pending.chunked(5)
            totalBatches+=batches.size
            val ranges=batches.mapIndexed { index, group ->
                "ชุด ${index+1}: ${group.joinToString(", ")}"
            }.joinToString("\n")
            lines.add("EP.$number • ตรวจไฟล์ภาพจริงผ่าน ${snapshot.verifiedImages}/${sceneIds.size} • ค้าง ${pending.size} ซีน • ${batches.size} ชุด"+
                if(ranges.isBlank()) " (ไม่มีงานค้าง)" else "\n$ranges")
        }
        val completed = totalScenes - totalPending
        AlertDialog.Builder(this).setTitle("DIRECTOR X • คิวภาพ")
            .setMessage("เสร็จ $completed/$totalScenes ฉาก • เหลือ $totalPending • $totalBatches ชุด\n\n"+
                lines.joinToString("\n")+
                "\n\nระบบยังไม่สร้างภาพผ่าน AI API")
            .setPositiveButton("นำเข้าภาพฉาก") { _,_ ->
                if(plan == null) notice("กรุณาเปิดโครงการก่อนนำเข้าภาพ")
                else launchSmartImagePicker()
            }
            .setNeutralButton("เปิดคำสั่ง Flow") { _,_ -> commandCardsMenu() }
            .setNegativeButton("ปิด",null).showNavigationDirector()
    }

    private fun intelligentHybridEnabled(): Boolean = runCatching {
        GeminiStoryFiles.read(File(project,"gemini_job/spec.json")).optBoolean("intelligent_hybrid")
    }.getOrDefault(false)

    private fun phaseOneWorkflowStatus(story: JSONObject) {
        val hybrid = intelligentHybridEnabled()
        val allScenes = if (hybrid) runCatching { rows(story) }.getOrDefault(emptyList()) else emptyList()
        val eps=story.optJSONArray("episodes")
        val total=eps?.length() ?: 0
        val saved=(0 until total).count { index ->
            val ep=eps?.optJSONObject(index)?.optInt("ep",0) ?: 0
            val ids = eps?.optJSONObject(index)?.optJSONArray("scenes")
            val sceneIds = (0 until (ids?.length() ?: 0)).map { ids?.optJSONObject(it)?.optInt("scene",0) ?: 0 }
            verifiedProductionFlow(ep, sceneIds, hybrid, allScenes)
        }
        var imageTotal=0
        var imageCompleted=0
        var videoCompleted=0
        var invalidSceneLists=0
        for(index in 0 until total) {
            val ep=eps?.optJSONObject(index) ?: continue
            val number=ep.optInt("ep",index+1)
            val scenes=ep.optJSONArray("scenes")
            val ids=(0 until (scenes?.length() ?: 0)).mapNotNull { i ->
                scenes?.optJSONObject(i)?.optInt("scene",0)?.takeIf { it>0 }
            }
            if(ids.size != (scenes?.length() ?: 0) || ids.distinct().size != ids.size) {
                invalidSceneLists++
                continue
            }
            imageTotal+=ids.size
            imageCompleted+=ids.count { verifiedSceneImage(number,it) }
            videoCompleted+=ids.count { verifiedSceneVideo(number,it) }
        }
        val finalCompleted = (0 until total).count { index ->
            val ep = eps?.optJSONObject(index)?.optInt("ep", 0) ?: 0
            ep > 0 && verifiedFinalOutput(ep)
        }
        val completedTasks = saved + imageCompleted + videoCompleted + finalCompleted
        val totalTasks = total * 2 + imageTotal * 2
        val progress = if (totalTasks == 0) 0 else completedTasks * 100 / totalTasks
        val pendingTasks = (totalTasks - completedTasks).coerceAtLeast(0)
        val issues=ProductionCommandCheck.issues(story)
        val next=when {
            issues.isNotEmpty() || invalidSceneLists>0 -> "ตรวจและแก้บทก่อนดำเนินการ"
            total==0 -> "สร้างหรือนำเข้าบทที่มีตอน"
            saved<total -> "สร้างชุดคำสั่ง Flow ที่ยังขาด • ระบบข้ามไฟล์เดิม"
            imageCompleted<imageTotal -> "ตรวจคิวภาพ 5 ซีน และดำเนินการกับผู้ให้บริการภาพ"
            videoCompleted<imageTotal -> "ตรวจวิดีโอที่ยังขาดหรือเสียหาย"
            finalCompleted<total -> "ตรวจไฟล์ FINAL OUTPUT ก่อนปิดงาน"
            else -> "ตรวจสอบครบทุกตอนแล้ว • พร้อมใช้งานไฟล์ FINAL OUTPUT"
        }
        AlertDialog.Builder(this).setTitle("DIRECTOR X • สถานะงานรวม")
            .setMessage("โครงการ: ${project.name}\nบท: ${if(total>0) "มี $total ตอน" else "ยังไม่มีตอน"}\n"+
                "คำสั่ง Flow: $saved/$total ตอน\n"+
                "ภาพที่ตรวจสอบไฟล์จริง: $imageCompleted/$imageTotal ซีน\n"+
                "วิดีโอที่ตรวจสอบไฟล์จริง: $videoCompleted/$imageTotal ซีน\n"+
                "FINAL OUTPUT: $finalCompleted/$total ตอน\n"+
                "สำเร็จ $completedTasks • ค้าง $pendingTasks • ความคืบหน้า $progress%\n"+
                "ตอนที่หมายเลขซีนผิดพลาด: $invalidSceneLists\n"+
                "ข้อควรแก้ในบท: ${issues.size} รายการ\n\n"+
                "ขั้นตอนถัดไป: $next\n\n"+
                "หมายเหตุ: FINAL OUTPUT ตรวจสอบไฟล์และ Fingerprint จริง")
            .setPositiveButton("▶ ทำงานต่อทันที") { _,_ ->
                if(issues.isNotEmpty() || invalidSceneLists>0) productionCheckMenu(story)
                else continueFlowOneTap(story)
            }
            .setNegativeButton("ปิด",null).showNavigationDirector()
    }

    // Fast path: one tap chooses the next safe existing workflow without a status dialog.
    // Persist only the last requested project. Every resume re-checks source artifacts.
    private fun rememberProductionProject(episode: Int = 0, scene: Int = 0, stage: String = "story") {
        prefs.edit()
            .putString("production_resume_project", project.name)
            .putInt("production_resume_episode", episode)
            .putInt("production_resume_scene", scene)
            .putString("production_resume_stage", stage)
            .apply()
    }

    private fun writeProductionPrompt(file: File, record: JSONObject) = synchronized(ProductionPromptLock.monitor) {
        file.parentFile?.mkdirs()
        val atomic = android.util.AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            stream.write(record.toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
        } catch (error: Throwable) {
            atomic.failWrite(stream)
            throw error
        }
    }

    private fun readProductionPrompt(file: File): JSONObject = synchronized(ProductionPromptLock.monitor) {
        JSONObject(android.util.AtomicFile(file).readFully().toString(Charsets.UTF_8))
    }

    private fun validFlowPrompt(record: JSONObject?, sourceHash: String, sceneId: String): Boolean =
        record != null && record.optString("source_sha256") == sourceHash &&
            record.optString("enhancement").trim().length in 25..900 &&
            record.optString("api_provider").isNotBlank() && record.optLong("updated_at_ms") > 0L &&
            (!record.has("scene_id") || record.optString("scene_id") == sceneId)

    private fun verifiedHybridFlow(scene: JSONObject): Boolean = runCatching {
        val original=ShortFlowPrompt.build(flowSpec(scene),"Slow gentle pan.")
        val saved=readProductionPrompt(flowApiFile(scene))
        validFlowPrompt(saved, promptHash(original), key(scene))
    }.getOrDefault(false)

    private fun verifiedProductionFlow(episode: Int, ids: List<Int>, hybrid: Boolean, scenes: List<JSONObject>): Boolean {
        if (episode <= 0) return false
        if (!hybrid) return verifiedFlowFile(episode)
        val matching = scenes.filter { it.optInt("ep") == episode }
        return ProductionPipelinePlanner.hybridFlowVerified(ids, matching.map { it.optInt("scene",0) to verifiedHybridFlow(it) })
    }

    private fun continueFlowOneTap(story: JSONObject) {
        if (isFinishing || isDestroyed || plan !== story) return
        val episodes = story.optJSONArray("episodes") ?: return notice("ยังไม่มีตอนในบท")
        val hybrid=intelligentHybridEnabled()
        val allScenes=runCatching { rows(story) }.getOrElse { return productionCheckMenu(story) }
        val snapshot = (0 until episodes.length()).map { index ->
            val ep = episodes.optJSONObject(index)
            val number = ep?.optInt("ep",0) ?: 0
            val scenes = ep?.optJSONArray("scenes")
            val ids = (0 until (scenes?.length() ?: 0)).map { i ->
                scenes?.optJSONObject(i)?.optInt("scene",0) ?: 0
            }
            ProductionPipelinePlanner.Episode(number,ids,
                verifiedProductionFlow(number, ids, hybrid, allScenes),
                ids.filter { number>0 && it>0 && verifiedSceneImage(number,it) }.toSet(),
                ids.filter { number>0 && it>0 && verifiedSceneVideo(number,it) }.toSet(),
                number>0 && verifiedFinalOutput(number))
        }
        val next=ProductionPipelinePlanner.next(
            storyValid=ProductionCommandCheck.issues(story).isEmpty(),
            episodes=snapshot)
        rememberProductionProject(next.episode,next.scene,next.stage.name.lowercase())
        when(next.stage) {
            ProductionPipelinePlanner.Stage.STORY -> productionCheckMenu(story)
            ProductionPipelinePlanner.Stage.FLOW -> if(hybrid) {
                startFlowAiBatch(allScenes,onComplete={
                    if(plan===story && allScenes.all(::verifiedHybridFlow)) continueFlowOneTap(story)
                },direct=true)
            } else autoFlowAllEpisodes(story,autoContinue=true)
            ProductionPipelinePlanner.Stage.IMAGE -> {
                if (!hybrid) imageDashboard(story)
                else {
                    val projectId = project.name
                    val resume = {
                        if (!isFinishing && !isDestroyed && project.name == projectId && plan === story)
                            continueFlowOneTap(story)
                    }
                    if (!imageAiUnlocked(story)) refineImagePromptsAll(story, resume)
                    else {
                        prefs.edit().putBoolean("image_api_assist_${project.name}",true).apply()
                        productionTaskDeck(story, next.episode, true,
                        setOf("EP%02d_SC%03d".format(next.episode, next.scene)))
                    }
                }
            }
            ProductionPipelinePlanner.Stage.VIDEO -> {
                if (hybrid) {
                    val scene = allScenes.singleOrNull { it.optInt("ep") == next.episode && it.optInt("scene") == next.scene }
                        ?: return productionCheckMenu(story)
                    sceneMenu(scene)
                } else {
                    val target = (0 until episodes.length()).mapNotNull { episodes.optJSONObject(it) }
                        .firstOrNull { it.optInt("ep",0)==next.episode } ?: return productionCheckMenu(story)
                    movieEpisode(target)
                }
            }
            ProductionPipelinePlanner.Stage.FINAL_OUTPUT -> {
                val target=(0 until episodes.length()).mapNotNull { episodes.optJSONObject(it) }
                    .firstOrNull { it.optInt("ep",0)==next.episode }
                    ?: return productionCheckMenu(story)
                movieEpisode(target)
            }
            ProductionPipelinePlanner.Stage.DONE -> notice("ตรวจสอบภาพ วิดีโอ และ FINAL OUTPUT ผ่านครบทุกตอน")
        }
    }

    private fun commandCardsMenu() {
        val story=plan ?: return notice("สร้างหรือนำเข้าบทก่อนครับ")
        if(story.optString("aspect_ratio")!="9:16") { landscapeCopyMenu(); return }
        val eps=story.getJSONArray("episodes")
        val channel=ChannelCatalog.currentChannel(story.optString("channel"))
        val storyPassed = eps.length() > 0 && ProductionCommandCheck.issues(story).isEmpty()
        val savedFlowCount = (0 until eps.length()).count { index ->
            val number = eps.getJSONObject(index).optInt("ep", 0)
            number > 0 && verifiedFlowFile(number)
        }
        val flowPassed = storyPassed && savedFlowCount == eps.length()
        val imageSceneCount = (0 until eps.length()).sumOf { index ->
            eps.getJSONObject(index).optJSONArray("scenes")?.length() ?: 0
        }
        val verifiedImageCount = (0 until eps.length()).sumOf { index ->
            val ep = eps.getJSONObject(index)
            val number = ep.optInt("ep", 0)
            val scenes = ep.optJSONArray("scenes")
            (0 until (scenes?.length() ?: 0)).count { i ->
                val id = scenes?.optJSONObject(i)?.optInt("scene", 0) ?: 0
                number > 0 && id > 0 && verifiedSceneImage(number, id)
            }
        }
        // Present completed work as status, not as redundant menu actions.
        val imageStatus = "$verifiedImageCount/$imageSceneCount"
        val episodeNumbers = (0 until eps.length()).mapNotNull { i ->
            eps.optJSONObject(i)?.optInt("ep", 0)?.takeIf { it > 0 }
        }
        fun openEpisode(ep: Int) {
            val file = File(project, "EP%02d_FLOW_AUTO.txt".format(ep))
            if (!file.isFile) {
                if (storyPassed) autoFlowEpisode(story, ep) else productionCheckMenu(story)
                return
            }
            runCatching { file.readText(Charsets.UTF_8) }
                .onSuccess { content -> showFlowScenes("งานเดิม (ไม่ใช้ API) • EP.$ep", content, file.name) }
                .onFailure { notice("เปิดคำสั่งไม่ได้: ${it.message}") }
        }
        fun moreTools() {
            // Keep advanced image review and missing-episode generation in their existing workflows.
            // This Flow popup exposes only the two actions most useful after export.
            choiceMenu("เครื่องมือเพิ่มเติม • Flow", listOf(
                "ตรวจบทและความต่อเนื่อง",
                "สร้างคำสั่ง Flow ใหม่ (ยืนยันก่อนแทนที่)"
            )) { action ->
                when (action) {
                    0 -> phaseOneWorkflowStatus(story)
                    1 -> {
                        val existing = episodeNumbers.filter { verifiedFlowFile(it) }
                        if (existing.isEmpty()) {
                            notice("ยังไม่มีคำสั่งเดิมให้สร้างใหม่")
                        } else {
                            choiceMenu("เลือกตอนที่จะสร้างคำสั่งใหม่", existing.map { "EP.$it" }) { selected ->
                                val ep = existing[selected]
                                AlertDialog.Builder(this).setTitle("ยืนยันสร้างคำสั่ง Flow ใหม่?")
                                    .setMessage("คำสั่ง EP.$ep ที่บันทึกไว้จะถูกแทนที่ โปรดตรวจสอบก่อนดำเนินการ")
                                    .setPositiveButton("สร้างใหม่") { _, _ -> autoFlowEpisode(story, ep) }
                                    .setNegativeButton("ยกเลิก",null).showNavigationDirector()
                            }
                        }
                    }
                }
            }
        }
        val readyEpisodes = episodeNumbers.filter { verifiedFlowFile(it) }
        val allFlowScenes=(0 until eps.length()).flatMap { epIndex ->
            val scenes=eps.getJSONObject(epIndex).optJSONArray("scenes")
            (0 until (scenes?.length() ?: 0)).map { scenes!!.getJSONObject(it) }
        }
        fun verifiedFlowAi(scene: JSONObject): Boolean = verifiedHybridFlow(scene.apply {
            if(!has("ep")) rows(story)
        })
        val completedFlowScenes=allFlowScenes.filter { verifiedFlowAi(it) }
        val flowAiProgress=PromptMenuStatus.flow(completedFlowScenes.size, allFlowScenes.size, flowAiBatchRunning && flowBatchProject==project.name, if(flowBatchProject==project.name) flowFailures else 0)
        fun viewKotlin() {
            if (episodeNumbers.isEmpty()) notice("ยังไม่มีตอนสำหรับคำสั่งงานเดิม")
            else choiceMenu("📋 คำสั่งงานเดิม (ไม่ใช้ API) • เลือกตอน", episodeNumbers.map { ep ->
                val episode=(0 until eps.length()).map { eps.getJSONObject(it) }.first { it.optInt("ep")==ep }
                val episodeTitle=episode.optString("title").trim().ifBlank { "ยังไม่ระบุชื่อตอน" }
                "EP.$ep • $episodeTitle\n" + if (ep in readyEpisodes) "พร้อมใช้งาน" else "ยังไม่มีคำสั่ง"
            }) { selected -> openEpisode(episodeNumbers[selected]) }
        }
        fun viewAi() {
            if (episodeNumbers.isEmpty()) notice("ยังไม่มีตอนสำหรับคำสั่ง Flow AI")
            else choiceMenu("📄 คำสั่ง Flow AI • เลือกตอน", episodeNumbers.map { ep ->
                val episode=(0 until eps.length()).map { eps.getJSONObject(it) }.first { it.optInt("ep")==ep }
                val scenes=episode.optJSONArray("scenes")
                val total=scenes?.length() ?: 0
                val count=(0 until total).count { verifiedFlowAi(scenes!!.getJSONObject(it)) }
                "EP.$ep • ${episode.optString("title").trim().ifBlank { "ยังไม่ระบุชื่อตอน" }}\nวิเคราะห์แล้ว $count/$total ฉาก"
            }) { selected ->
                val ep=episodeNumbers[selected]
                val episode=(0 until eps.length()).map { eps.getJSONObject(it) }.first { it.optInt("ep")==ep }
                val scenes=episode.optJSONArray("scenes")
                val sceneList=(0 until (scenes?.length() ?: 0)).map { scenes!!.getJSONObject(it) }
                if(sceneList.isEmpty()) notice("EP.$ep ยังไม่มีฉาก")
                else showFlowAiPager(ep,sceneList,0)
            }
        }
        val modeKey="flow_dashboard_mode_${project.name}"
        var useAi=prefs.getBoolean(modeKey,prefs.getBoolean("flow_api_assist_enabled",false))
        promptDashboard(story,"🎬 คำสั่ง Flow",modeKey,false,{ commandCardsMenu() },{ ai ->
            Triple(if(ai) allFlowScenes.count { verifiedFlowAi(it) } else (0 until eps.length()).sumOf { i ->
                val ep=eps.getJSONObject(i)
                if(verifiedFlowFile(ep.optInt("ep"))) ep.optJSONArray("scenes")?.length() ?: 0 else 0
            },allFlowScenes.size,ai && flowAiBatchRunning && flowBatchProject==project.name)
        },{ ai -> listOf(
            Triple("ตรวจความพร้อมการผลิต",Color.rgb(181,102,0) to Color.rgb(104,47,0),{ characterQualityMenu(story) }),
            Triple("📄 ดูคำสั่ง Flow สร้างวิดีโอ",Color.rgb(0,133,220) to Color.rgb(5,55,120),{ if(ai) viewAi() else viewKotlin() }),
            Triple("🎬 เตรียมภาพและส่งไป Flow",Color.rgb(22,51,85) to Color.rgb(10,25,48),{ viewAi() }),
            Triple("✨ ประมวลผลคำสั่ง Flow",Color.rgb(171,52,185) to Color.rgb(77,28,130),{ pendingMenuBack=null; if(ai) startFlowAiBatch(allFlowScenes,direct=true) else autoFlowAllEpisodes(story) }),
            Triple("⚙ ตั้งค่า API",Color.rgb(0,133,132) to Color.rgb(4,66,80),{ flowApiSettings() }),
            Triple("🔵 ตรวจสอบบท / สร้างคำสั่งใหม่",Color.rgb(181,102,0) to Color.rgb(104,47,0),{ if(ai) productionCheckMenu(story) else moreTools() }),
            Triple("✖ ยกเลิก",Color.rgb(8,71,123) to Color.rgb(6,35,70),{ pendingMenuBack=null })
        ) }, failures = { ai -> if (ai && flowBatchProject == project.name) flowFailures else 0 }, hybridOnly=true)

    }

    private fun promptDashboard(story: JSONObject, title: String, modeKey: String, defaultAi: Boolean, back: () -> Unit, counts: (Boolean) -> Triple<Int,Int,Boolean>, actions: (Boolean) -> List<Triple<String,Pair<Int,Int>,()->Unit>>, details: String = "", failures: (Boolean) -> Int = { 0 }, hybridOnly: Boolean = false) {
        val openedProject = project.name
        fun current(): Boolean = !isFinishing && !isDestroyed && project.name == openedProject && plan === story
        if (!current()) return
        val compact = resources.configuration.screenWidthDp <= 360 || resources.configuration.fontScale >= 1.2f
        val useAi=true
        prefs.edit().putBoolean(modeKey,true).apply()
        val category=DisplayText.category(story.optString("category")).ifBlank { "ยังไม่ระบุหมวด" }
        val panel=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            tag = "production_prompt_dashboard"
            val inset = if (compact) 10 else 16
            setPadding(dp(inset),dp(16),dp(inset),dp(12))
            background=backdrop(Color.rgb(7,31,59),navy,Color.rgb(71,169,224))
        }
        fun line(value: String, size: Float, color: Int): TextView = TextView(this).apply {
            text=value; textSize=size; setTextColor(color); setPadding(dp(4),dp(4),dp(4),dp(6))
            panel.addView(this)
        }
        line(title,if(compact) 20f else 24f,gold).setTypeface(null,Typeface.BOLD)
        line("เรื่อง: "+story.optString("title").ifBlank { "ไม่ระบุชื่อ" }+"\nหมวด: "+category,15f,ice)
        line("HYBRID • แอปทำงานร่วมกับ AI",18f,gold).setTypeface(null,Typeface.BOLD)
        val status=line("",if(compact) 15f else 17f,Color.rgb(143,231,180)).apply { tag = "production_prompt_status" }
        val progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply {
            max=1
            progressTintList=ColorStateList.valueOf(Color.rgb(65,220,112))
        }
        panel.addView(progress,LinearLayout.LayoutParams(-1,dp(14)))

        if(details.isNotBlank()) line(details,13f,ice)
        fun refreshStatus() {
            val (count,total,running)=counts(useAi)
            val failed = failures(useAi)
            val label=when { total<=0 -> "ไม่มีรายการให้ประมวลผล"; running -> "กำลังประมวลผล"; failed > 0 && count < total -> "ประมวลผลไม่สำเร็จ ($failed รายการ)"; count==0 -> "ยังไม่ได้ประมวลผล"; count==total -> "พร้อมใช้งานทั้งหมด"; else -> "พร้อมใช้งานบางส่วน" }
            val color=when { total<=0 -> Color.LTGRAY; running -> cyan; failed > 0 && count < total -> Color.rgb(255,112,112); count==0 -> Color.LTGRAY; count==total -> Color.rgb(143,231,180); else -> Color.rgb(255,180,75) }
            status.setTextColor(color)
            status.text="สถานะคำสั่ง (HYBRID)\n"+label+" $count/$total รายการ"
            progress.max=total.coerceAtLeast(1); progress.progress=count.coerceIn(0,total.coerceAtLeast(0))
            progress.progressTintList=ColorStateList.valueOf(color)
        }
        val dialog=AlertDialog.Builder(this).setView(ScrollView(this).apply { tag = "production_prompt_scroll"; isFillViewport = true; addView(panel) }).create()
        fun action(label: String, top: Int, bottom: Int, work: () -> Unit) {
            panel.addView(Button(this).apply {
                text=label; isAllCaps=false; textSize=if(compact) 15f else 17f; setTextColor(ice)
                backgroundTintList=null; background=backdrop(top,bottom,Color.rgb(100,190,240))
                minHeight=dp(60); setSingleLine(false); maxLines=Int.MAX_VALUE; ellipsize=null
                setPadding(dp(12),dp(12),dp(12),dp(12))
                setOnClickListener {
                    if (!current()) { dialog.dismiss(); return@setOnClickListener }
                    dialog.dismiss()
                    pendingMenuBack = { if (current()) back() }
                    work()
                }
            },LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin=dp(10) })
        }

        actions(useAi).forEach { (label,colors,_) ->
            action(label,colors.first,colors.second) { actions(useAi).firstOrNull { it.first==label }?.third?.invoke() }
        }
        refreshStatus()
        dialog.show()
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout((resources.displayMetrics.widthPixels-dp(if(compact) 12 else 24)).coerceAtLeast(dp(240)),-2)

    }

    private fun imageDashboard(story: JSONObject) {
        val eps=story.optJSONArray("episodes") ?: return notice("ยังไม่มีตอนในบท")
        val entryResult=runCatching { allImagePromptEntries(story) }
        val entries=entryResult.getOrDefault(emptyList())
        val modeKey="image_api_assist_${project.name}"
        prefs.edit().putBoolean(modeKey,true).apply()
        val numbers=(0 until eps.length()).map { eps.getJSONObject(it).optInt("ep") }
        if(numbers.isEmpty()) return notice("ยังไม่มีตอนในบท")
        val ready=imageAiUnlocked(story)
        fun openReady() {
            if(numbers.size==1) openImageEpisodeSafely(story,numbers.first())
            else choiceMenu("เลือกตอน • ส่งภาพใน ChatGPT",numbers.map { ep ->
                val title=(0 until eps.length()).mapNotNull { eps.optJSONObject(it) }.firstOrNull { it.optInt("ep")==ep }?.optString("title").orEmpty()
                "EP.$ep • $title"
            },compactImageMenu=true) { i -> openImageEpisodeSafely(story,numbers[i]) }
        }
        promptDashboard(story,"🎬 สร้างภาพ",modeKey,true,{ imageDashboard(story) },{
            Triple(verifiedImagePromptCount(entries),entries.size,aiPromptRunning && imageBatchProject==project.name)
        },{
            listOf(
                Triple("🎬 ส่งไปสร้างภาพใน ChatGPT",Color.rgb(128,84,255) to Color.rgb(64,35,150),{
                    if(entries.isEmpty()) notice(entryResult.exceptionOrNull()?.message ?: "ยังไม่มีรายการภาพ กรุณาตรวจบท")
                    else if(imageAiUnlocked(story)) openReady() else { pendingMenuBack=null; refineImagePromptsAll(story) }
                }),
                Triple("ดูคำสั่งภาพ • ตรวจอย่างเดียว",Color.rgb(28,20,56) to Color.rgb(17,14,35),{ openReady() }),
                Triple("เครื่องมือเพิ่มเติม",Color.rgb(28,20,56) to Color.rgb(17,14,35),{
                    choiceMenu("เครื่องมือภาพ",listOf("ตรวจความพร้อมการผลิต","จัดการตัวละคร","จัดการอุปกรณ์ประกอบฉาก","ตั้งค่าและจัดการ AI","ตรวจสอบบท","ปรับคำสั่งที่ยังไม่ผ่าน")) { i ->
                        when(i) {
                            0 -> characterQualityMenu(story)
                            1 -> characterStudioMenu(story)
                            2 -> choiceMenu("จัดการอุปกรณ์",listOf("ผูกอุปกรณ์กับตัวละคร","ให้ AI เสนออุปกรณ์รายซีน")) { j -> if(j==0) characterPropMenu(story) else suggestStoryProps(story) }
                            3 -> apiSettingsCenter()
                            4 -> productionCheckMenu(story)
                            else -> refineImagePromptsAll(story)
                        }
                    }
                }),
                Triple("ย้อนกลับ",Color.rgb(28,20,56) to Color.rgb(17,14,35),{ pendingMenuBack=null })
            )
        },if(entries.isEmpty()) "ยังไม่พร้อมส่งภาพ • ตรวจบทและ MASTER ก่อน" else if(ready) "พร้อมเลือกภาพและส่ง MASTER ไป ChatGPT" else "ระบบจะเตรียมคำสั่งที่ยังไม่ผ่านโดยอัตโนมัติ",
            failures={ if(imageBatchProject==project.name) imageFailures else 0 },hybridOnly=true)
    }

    private fun suggestStoryWardrobe(story: JSONObject, mode: Int) {
        val useVision=mode!=2
        val useOpenAi=mode==1
        val visionName=if(useOpenAi) "OpenAI" else "Gemini"
        if(GeminiStoryService.running) return notice("กรุณารอหรือหยุดงานเขียนบทก่อนปรับชุด")
        val eligible=StoryProvider.eligible(this).filter { it.hasKey(this) }
        val providers=if(useVision) eligible.filter { it==StoryProvider.GEMINI } else eligible
        if(useOpenAi && StoryProvider.freeOnly(this)) return notice("โหมดฟรีเปิดอยู่ • ปิดโหมดฟรีก่อนใช้ OpenAI API ซึ่งอาจมีค่าบริการ")
        if(useOpenAi && !ExtraApiSettings(this,ExtraApiProvider.OPENAI).hasKey()) return notice("ตั้งค่า OpenAI API Key ในเมนู API เพิ่มเติมก่อน • ChatGPT Plus ไม่ใช่ API Key")
        if(!useOpenAi && providers.isEmpty()) return notice(if(useVision) "ต้องเปิดใช้ Gemini และตั้งค่า API Key ก่อนวิเคราะห์ภาพ MASTER • ไม่มีการส่งภาพ" else "ตั้งค่า API เขียนบทก่อนให้ AI เสนอชุด")
        val scenes=rows(story)
        val projectId=project.name
        val snapshot=story.toString()
        val groups=linkedMapOf<Pair<String,String>,JSONObject>()
        scenes.forEach { scene ->
            val day=scene.optString("story_day").trim()
            if(day.isNotBlank()) FlowReferencePrompt.people(scene).forEach { person ->
                val id=referenceId(person.optString("master")); if(id.isNotBlank()) groups.putIfAbsent(id.lowercase() to day.lowercase(),person)
            }
        }
        if(groups.isEmpty()) return notice("ไม่พบตัวละครหรือ story_day ที่ใช้วางชุด")
        val references=if(useVision) groups.values.distinctBy { referenceId(it.optString("master")).lowercase() }.map { person ->
            referenceId(person.optString("master")) to runCatching { masterFor(person) }.getOrNull()
        } else emptyList()
        if(useVision && (references.size>8 || references.any { it.second?.isFile!=true })) return notice("ต้องมี MASTER จริงครบทุกตัวและไม่เกิน 8 ภาพ • กรุณาตรวจคลังหรือเลือกวิเคราะห์จากข้อความ")
        val summary=JSONArray(scenes.map { scene -> JSONObject().put("id",key(scene)).put("story_day",scene.optString("story_day")).put("location",scene.optString("location")).put("action",scene.optString("action")).put("start_state",scene.optString("start_state")).put("characters",JSONArray(FlowReferencePrompt.people(scene).map { p -> JSONObject().put("name",p.optString("name")).put("master",referenceId(p.optString("master"))).put("role",p.optString("role")).put("character_type",p.optString("character_type")).put("outfit",p.optString("outfit")) })) })
        if(summary.toString().length>100000) return notice("บทมีขนาดใหญ่เกินไป กรุณาแก้ชุดรายซีนก่อน")
        notice(if(useVision) "กำลังส่งภาพ MASTER ไป $visionName เพื่อช่วยเสนอชุด • ตรวจผลก่อนบันทึก" else "กำลังให้ AI เสนอชุดจากข้อความบท • ไม่มีการส่งภาพ MASTER")
        Thread {
            val item=JSONObject().put("type","object").put("properties",JSONObject().put("master",JSONObject().put("type","string")).put("story_day",JSONObject().put("type","string")).put("outfit",JSONObject().put("type","string")).put("summary_th",JSONObject().put("type","string"))).put("required",JSONArray().put("master").put("story_day").put("outfit"))
            val schema=JSONObject().put("type","object").put("properties",JSONObject().put("assignments",JSONObject().put("type","array").put("items",item))).put("required",JSONArray().put("assignments"))
            val prompt="""Review the story and propose outfits for visible characters using their actual role, setting and activity. ${WardrobeContext.planning}
Return JSON assignments. Each item must contain exact master ID and exact story_day from the input and a complete outfit with Top: ...; Bottom: ...; Shoes: ...; Accessories: ... . Do not add characters, roles, events, or props. Keep one exact outfit for each character and story_day. For Top, Bottom and Shoes include shade=color #RRGGBB, and for Top include sleeves=long-sleeve, short-sleeve, three-quarter-sleeve, cap-sleeve, sleeveless, strapless or one-sleeve. ${if(useVision) "Each attached image is labeled by MASTER ID; use only the matching image to describe visible armor, clothing and anatomy. Image observations are suggestions requiring human review; the story can specify a different outfit." else "The input describes the story in text only; you cannot see the MASTER image."} Never infer whether clothing, armor or accessories are absent from character type, and never assume an unknown all-none outfit means a deliberate choice. Do not erase known armor. If the story does not supply enough detail to propose an outfit, omit that assignment for user review. Preserve nonhuman anatomy and explicitly described equipment. Existing presenter-selected outfit should remain unless the user decides otherwise. Also provide summary_th, a short faithful Thai description of the proposed outfit, with no invented details; say no clothing where appropriate. Return only items you can match confidently. Story: $summary"""
            var answer: JSONObject?=null
            var failure=""
            if(useOpenAi) {
                val config=ExtraApiSettings(this,ExtraApiProvider.OPENAI)
                answer=runCatching { OpenAiVisionClient(config.key(),config.model()).generate(prompt,schema,references.map { it.first to requireNotNull(it.second) }) }
                    .onFailure { failure=it.message.orEmpty() }.getOrNull()?.takeIf { it.optJSONArray("assignments")!=null }
            }
            for(provider in if(useOpenAi) emptyList() else providers) {
                answer=runCatching {
                    if(useVision) {
                        val slot=GeminiKeyPool.next(this)
                        runOnUiThread { Toast.makeText(this,"วิเคราะห์ภาพด้วย Gemini คีย์ช่อง ${slot.first}",Toast.LENGTH_SHORT).show() }
                        GeminiClient(slot.second,provider.model(this),{ false },automaticRetry=false)
                            .generateWithImages(prompt,schema,references.map { it.first to requireNotNull(it.second) })
                    }
                    else StoryClientFactory.create(provider,provider.key(this),provider.model(this),{ false },automaticRetry=false,context=this@StudioActivity).generate(prompt,schema)
                }.onFailure { failure=it.message.orEmpty() }.getOrNull()?.takeIf { it.optJSONArray("assignments")!=null }
                if(answer!=null) break
            }
            val result=answer
            runOnUiThread {
                if(isFinishing || isDestroyed) return@runOnUiThread
                if(result==null) { notice((if(useVision) "$visionName วิเคราะห์ภาพ MASTER ไม่สำเร็จ" else "AI ยังเสนอชุดไม่ได้")+" • "+failure.ifBlank { "ตรวจ API แล้วลองใหม่" }+" • ไม่มีการเปลี่ยนบท"); return@runOnUiThread }
                if(project.name!=projectId || !sameOpenStory(snapshot)) { notice("เรื่องเปลี่ยนระหว่างวิเคราะห์ กรุณาเริ่มใหม่"); return@runOnUiThread }
                val a=result.optJSONArray("assignments") ?: JSONArray()
                val proposals=(0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { row ->
                    val id=referenceId(row.optString("master")).lowercase() to row.optString("story_day").trim().lowercase()
                    id in groups && runCatching { AutoDirectorWardrobe.parts(row.optString("outfit")) }.isSuccess
                }.distinctBy { referenceId(it.optString("master")).lowercase() to it.optString("story_day").trim().lowercase() }
                if(proposals.isEmpty()) { notice("AI ไม่ได้เสนอชุดที่ตรวจรูปแบบได้ • ไม่มีการเปลี่ยนบท"); return@runOnUiThread }
                val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(12),dp(16),dp(12)) }
                val reviewScroll=ScrollView(this).apply { addView(panel) }
                val proposedKeys=proposals.map { referenceId(it.optString("master")).lowercase() to it.optString("story_day").trim().lowercase() }.toSet()
                val missing=groups.filterKeys { it !in proposedKeys }.values.map { it.optString("name").ifBlank { "ไม่ระบุชื่อ" } }.distinct()
                if(missing.isNotEmpty()) panel.addView(TextView(this).apply { text="⚠️ AI ยังไม่ได้เสนอชุดที่ตรวจได้สำหรับ: "+missing.joinToString(", ")+" • โปรดตรวจด้วยตนเอง" })
                panel.addView(TextView(this).apply { text=(if(useVision) "$visionName ได้รับภาพ MASTER เพื่อช่วยเสนอชุด • ตรวจผลจริงก่อนใช้" else "AI เสนอจากข้อความบทเท่านั้น • ไม่ได้ดูภาพ MASTER")+"\nภาพ MASTER ใช้ยืนยันตัวละคร ไม่ใช่ภาพชุดที่เสนอ\nเลือกใช้ชุดที่เสนอหรือคงชุดเดิมแต่ละรายการก่อนบันทึก • ภาพฉากเดิมที่ได้รับผลต้องตรวจใหม่" })
                val decisions=MutableList<Int?>(proposals.size) { null }
                val inputs=mutableListOf<EditText>()
                val confirmations=mutableListOf<android.widget.CheckBox>()
                val cards=mutableListOf<LinearLayout>()
                val host=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
                var currentCard=0
                val progress=TextView(this)
                panel.addView(progress)
                fun updateProgress() { progress.text="ตัวละคร ${currentCard+1} / ${decisions.size} • ตรวจแล้ว ${decisions.count { it!=null }} / ${decisions.size} • ยังไม่บันทึก" }
                panel.addView(host)
                proposals.forEachIndexed { index,row ->
                    val card=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(8),dp(8),dp(8),dp(8)); visibility=if(index==0) android.view.View.VISIBLE else android.view.View.GONE }
                    cards.add(card); host.addView(card)
                    val id=referenceId(row.optString("master")); val day=row.optString("story_day").trim()
                    val original=groups[id.lowercase() to day.lowercase()]!!
                    val name=original.optString("name").ifBlank { id }
                    val affected=scenes.filter { it.optString("story_day").trim().equals(day,true) && FlowReferencePrompt.people(it).any { p -> referenceId(p.optString("master")).equals(id,true) } }.map { key(it) }
                    val originalOutfit=original.optString("outfit").trim()
                    val noDetails=WardrobeEvidence.isUnknownOrAllNone(originalOutfit)
                    card.addView(TextView(this).apply { text="ตัวละคร: $name\nวันในเรื่อง: $day • MASTER: $id"; setTypeface(null,Typeface.BOLD); textSize=DirectorUiMetrics.PRIMARY })
                    val master=runCatching { masterFor(original) }.getOrNull()
                    if(master?.isFile==true) {
                        card.addView(TextView(this).apply { text="ภาพ MASTER ตัวละคร • แตะเพื่อขยาย" })
                        card.addView(ImageView(this).apply { setImageBitmap(castingThumbnail(master)); adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(180)); contentDescription="MASTER $name"; setOnClickListener { fullImage(master,"MASTER $name") } })
                    } else card.addView(TextView(this).apply { text="⚠️ ไม่พบไฟล์ MASTER ของ $name • ตรวจไฟล์ก่อนสร้างภาพ" })
                    card.addView(TextView(this).apply { text=if(noDetails) "ชุดปัจจุบัน: ข้อมูลยังไม่ชัดเจน • ค่า none อาจหมายถึงไม่ระบุหรือตั้งใจไม่มีชุดและเกราะ กรุณาตรวจ MASTER" else "ชุดปัจจุบันในบท: $originalOutfit" })
                    val summary=row.optString("summary_th").trim()
                    card.addView(TextView(this).apply { text=if(summary.isBlank()) "ชุดที่ AI เสนอ: ไม่มีคำสรุปภาษาไทย • ตรวจรายละเอียดด้านล่าง" else "ชุดที่ AI เสนอ (ตรวจความตรงกับรายละเอียด): $summary" })
                    card.addView(TextView(this).apply { text="ยังไม่มีภาพตัวอย่างชุดในแอป • ภาพ MASTER ด้านบนไม่ใช่ภาพชุดที่เสนอ" })
                    val input=EditText(this).apply { setText(row.optString("outfit")); minLines=3; textSize=DirectorUiMetrics.CARD_TITLE; hint="รายละเอียดชุดที่เสนอ"; card.addView(this) }
                    inputs.add(input)
                    val warning=TextView(this).apply { text="⚠️ ข้อเสนอระบุว่าไม่มีเสื้อผ้า/เกราะ/อุปกรณ์ทั้งหมด • ระบบไม่ได้อ่านภาพ MASTER อัตโนมัติ กรุณาตรวจด้วยตนเอง" }
                    val confirm=android.widget.CheckBox(this).apply { text="ฉันตรวจแล้วและยืนยันว่าตั้งใจไม่ใช้เสื้อผ้า เกราะ และเครื่องประดับสำหรับ $name ใน $day" }
                    card.addView(warning); card.addView(confirm); confirmations.add(confirm)
                    fun refreshWarning() {
                        val ambiguous=WardrobeEvidence.isAllNone(input.text.toString())
                        warning.visibility=if(ambiguous) android.view.View.VISIBLE else android.view.View.GONE
                        confirm.visibility=if(ambiguous) android.view.View.VISIBLE else android.view.View.GONE
                    }
                    input.addTextChangedListener(object: android.text.TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { confirm.isChecked=false; refreshWarning() }
                        override fun afterTextChanged(s: android.text.Editable?) {}
                    })
                    refreshWarning()
                    val showScenes=Button(this).apply { text="ดู ${affected.size} ฉากที่จะใช้ชุดนี้"; setOnClickListener { AlertDialog.Builder(this@StudioActivity).setTitle("ฉากของ $name • $day").setMessage(affected.joinToString("\n").ifBlank { "ไม่พบฉาก" }).setPositiveButton("ปิด",null).showDirector() } }
                    card.addView(showScenes)
                    val preview=Button(this).apply { text="สร้างภาพตัวอย่างชุดในแอปภาพ"; isEnabled=master?.isFile==true; setOnClickListener {
                        val description=input.text.toString().trim()
                        if(description.isBlank()) { notice("ยังไม่มีรายละเอียดชุด"); return@setOnClickListener }
                        if(master==null || !master.isFile) { notice("ไม่พบ MASTER ของ $name"); return@setOnClickListener }
                        val command="Create one wardrobe preview image of $name using the attached MASTER $id only for this character's identity. Outfit: $description. Preserve species and anatomy. Show the complete outfit clearly. This is a suggested visual preview, not a final scene. Compare the result with the MASTER and outfit; similarity is not guaranteed."
                        shareImageCommand(command,listOf(id to master),mapOf(id to name))
                    } }
                    card.addView(preview)
                    val previewLabel=TextView(this).apply { text="ยังไม่มีภาพตัวอย่างชุดที่เลือก" }
                    val previewImage=ImageView(this).apply { adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(240)); visibility=android.view.View.GONE }
                    card.addView(previewLabel); card.addView(previewImage)
                    card.addView(Button(this).apply { text="เลือกภาพตัวอย่างชุดที่สร้างแล้ว"; setOnClickListener {
                        wardrobePreviewResult={ uri ->
                            runCatching { previewBitmap(uri) }.onSuccess { bitmap ->
                                previewImage.setImageBitmap(bitmap); previewImage.visibility=android.view.View.VISIBLE
                                previewLabel.text="ภาพตัวอย่างที่คุณเลือก • ตรวจว่าเป็น $name และตรงกับชุดที่เสนอก่อนยืนยัน"
                                previewImage.setOnClickListener { AlertDialog.Builder(this@StudioActivity).setTitle("ภาพตัวอย่างชุด • $name").setView(ImageView(this@StudioActivity).apply { setImageBitmap(bitmap); adjustViewBounds=true }).setPositiveButton("ปิด",null).showDirector() }
                            }.onFailure { notice("เปิดภาพตัวอย่างไม่ได้ • กรุณาเลือกใหม่") }
                        }
                        wardrobePreviewPicker.launch(arrayOf("image/*"))
                    } })
                    card.addView(TextView(this).apply { text="สร้างภาพในแอปภาพภายนอกแล้วเลือกภาพกลับมาตรวจได้ • ภาพตัวอย่างไม่ถูกบันทึกในเรื่องอัตโนมัติ" })
                    val choice=RadioGroup(this).apply { orientation=RadioGroup.VERTICAL }
                    val use=RadioButton(this).apply { text="ใช้ชุดที่เสนอให้ $name • ${affected.size} ฉาก" }
                    val keep=RadioButton(this).apply { text="คงชุดเดิมของ $name • ไม่เปลี่ยนบท" }
                    use.id=android.view.View.generateViewId(); keep.id=android.view.View.generateViewId()
                    choice.addView(use); choice.addView(keep)
                    choice.setOnCheckedChangeListener { _,checked -> decisions[index]=if(checked==use.id) 1 else 0; updateProgress() }
                    card.addView(choice)
                    card.addView(Space(this).apply { layoutParams=LinearLayout.LayoutParams(1,dp(16)) })
                }
                val navigation=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
                val previous=Button(this).apply { text="◀ ตัวก่อนหน้า" }
                val next=Button(this).apply { text="ตัวถัดไป ▶" }
                navigation.addView(previous,LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f))
                navigation.addView(next,LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f))
                panel.addView(navigation)
                fun navigateTo(index: Int) {
                    if(index !in cards.indices) return
                    cards[currentCard].visibility=android.view.View.GONE
                    currentCard=index
                    cards[currentCard].visibility=android.view.View.VISIBLE
                    previous.isEnabled=currentCard>0
                    next.isEnabled=currentCard<cards.lastIndex
                    updateProgress()
                    reviewScroll.post { reviewScroll.scrollTo(0,0) }
                }
                previous.setOnClickListener { navigateTo(currentCard-1) }
                next.setOnClickListener { navigateTo(currentCard+1) }
                navigateTo(0)
                updateProgress()
                val dialog=AlertDialog.Builder(this).setTitle("ตรวจชุดที่ AI เสนอ").setView(reviewScroll).setPositiveButton("บันทึกชุดที่เลือก",null).setNegativeButton("ยกเลิก",null).showNavigationDirector()
                dialog.getButton(-1).setOnClickListener {
                    if(project.name!=projectId || !sameOpenStory(snapshot)) { notice("เรื่องเปลี่ยนระหว่างตรวจ กรุณาเริ่มใหม่"); return@setOnClickListener }
                    if(decisions.all { it==0 }) { dialog.dismiss(); notice("คงชุดเดิมทุกรายการ • ไม่ได้เปลี่ยนบท"); return@setOnClickListener }
                    runCatching {
                        val wasConfirmed=wardrobeReviewStatus(story)==HomeReviewState.WARDROBE_CONFIRMED
                        require(decisions.all { it!=null }) { "กรุณาเลือกใช้ชุดหรือคงชุดเดิมให้ครบทุกรายการ" }
                        proposals.forEachIndexed { i,row ->
                            if(decisions[i]==1 && WardrobeEvidence.isAllNone(inputs[i].text.toString()) && !confirmations[i].isChecked) {
                                navigateTo(i)
                                throw IllegalArgumentException("กรุณาตรวจ MASTER และยืนยันด้วยตนเอง หากตั้งใจไม่ใช้ชุด เกราะ และเครื่องประดับ")
                            }
                        }
                        val choices=proposals.mapIndexedNotNull { i,row -> if(decisions[i]!=1) null else WardrobeRevision.Choice(row.optString("master"),row.optString("story_day"),inputs[i].text.toString().trim()) }
                        require(choices.isNotEmpty()) { "เลือกคงชุดเดิมทุกรายการ • บทเดิมไม่เปลี่ยน กดยกเลิกเพื่อปิด" }
                        val chosen=choices.map { referenceId(it.master).lowercase() to it.day.trim().lowercase() }.toSet()
                        val affected=scenes.filter { scene ->
                            val day=scene.optString("story_day").trim().lowercase()
                            FlowReferencePrompt.people(scene).any { person -> (referenceId(person.optString("master")).lowercase() to day) in chosen }
                        }
                        val selectedNames=chosen.mapNotNull { groups[it]?.optString("name") }.distinct()
                        val unchanged=groups.filterKeys { it !in chosen }.values.map { it.optString("name") }.distinct()
                        val withImage=affected.filter { image(it).isFile }.map { key(it) }
                        val candidate=WardrobeRevision.apply(story,choices)
                        plan=candidate
                        try { saveStory() } catch(e: Exception) { plan=story; throw e }
                        val stamp=wardrobeReviewStamp(candidate)
                        val editor=prefs.edit().putString("wardrobe_selected_stamp_${project.name}",stamp).putBoolean("wardrobe_changed_${project.name}",!wasConfirmed)
                        if(wasConfirmed) editor.putString("wardrobe_review_${project.name}",stamp)
                        val statusSaved=editor.commit()
                        val details="บันทึกชุดที่เลือกแล้ว: ${selectedNames.joinToString(", ").ifBlank { "ตามรายการที่เลือก" }}\nฉากที่เกี่ยวข้อง: ${affected.map { key(it) }.joinToString(", ")}\nตัวละครหรือวันที่ไม่ได้เลือกยังใช้ชุดเดิม: ${unchanged.joinToString(", ").ifBlank { "ไม่มี" }}\nภาพที่มีอยู่และควรตรวจใหม่: ${withImage.joinToString(", ").ifBlank { "ไม่พบภาพที่บันทึกในแอป" }}"
                        val state=if(!statusSaved) "บันทึกบทสำเร็จ แต่บันทึกสถานะตรวจไม่สำเร็จ กรุณาตรวจชุดอีกครั้ง" else if(wasConfirmed) "ชุดอื่นคงเดิมตามที่ยืนยันไว้" else "บันทึกเฉพาะชุดที่เลือกแล้ว • ยังไม่ยืนยันชุดทั้งหมด"
                        details+"\n\n"+state
                    }.onSuccess { message -> dialog.dismiss(); render(); showWardrobeNext(message) }
                        .onFailure { notice(it.message ?: "บันทึกชุดไม่ได้") }
                }
            }
        }.start()
    }
    private fun suggestStoryProps(story: JSONObject) {
        val providers=StoryProvider.eligible(this).filter { it.hasKey(this) }
        if(providers.isEmpty()) return notice("ตั้งค่า API เขียนบทก่อนใช้ AI เสนออุปกรณ์")
        val projectId=project.name
        val scenes=rows(story)
        val storySnapshot=story.toString()
        val context=JSONArray(scenes.map { scene -> JSONObject().put("id",key(scene)).put("action",scene.optString("action")).put("start_state",scene.optString("start_state")).put("end_state",scene.optString("end_state")).put("dialogue",scene.optString("dialogue")).put("characters",JSONArray(FlowReferencePrompt.people(scene).map { it.optString("name") })) })
        val catalog=propCatalog
        val reviewed=runCatching { GeminiStoryFiles.read(File(project,"gemini_job/spec.json")).optJSONArray("selected_prop_masters") }.getOrNull()
        val reviewedIds=(0 until (reviewed?.length() ?: 0)).mapNotNull { reviewed?.optJSONObject(it)?.optString("prop_id")?.takeIf(String::isNotBlank) }.toSet()
        if(reviewed!=null && reviewedIds.isEmpty()) { notice("เรื่องนี้ไม่ได้เลือก MASTER อุปกรณ์ก่อนสร้างบท • เลือกอุปกรณ์ด้วยตนเองในซีนได้"); return }
        val manualBindings=scenes.flatMap { FlowReferencePrompt.people(it) }.distinctBy { it.optString("master") }.mapNotNull { person -> characterProp(person.optString("master")).takeIf { it.isNotBlank() }?.let { "${person.optString("name")} = $it" } }
        val registered=FlowCast.definitions(story)
        val reviewedBindings=(0 until (reviewed?.length() ?: 0)).mapNotNull { i ->
            val row=reviewed?.optJSONObject(i) ?: return@mapNotNull null
            val owner=row.optString("owner_library_id"); val id=row.optString("prop_id")
            val name=registered.singleOrNull { it.optString("library_id")==owner && owner.isNotBlank() }?.optString("name").orEmpty()
            if(name.isBlank() || id !in reviewedIds) null else "$name = $id"
        }
        val characterBindings=(manualBindings+reviewedBindings).distinct().joinToString("\n")
        val catalogText=catalog.mapIndexedNotNull { i,n -> val id=propId(i); if(reviewed!=null && id !in reviewedIds) null else "$id = $n" }.joinToString("\n")
        notice("กำลังให้ AI เสนออุปกรณ์ • ตรวจรายการก่อนบันทึก • บทเดิมไม่เปลี่ยน")
        Thread {
            val item=JSONObject().put("type","object").put("properties",JSONObject().put("scene_id",JSONObject().put("type","string")).put("prop_id",JSONObject().put("type","string")).put("holder",JSONObject().put("type","string"))).put("required",JSONArray().put("scene_id").put("prop_id").put("holder"))
            val schema=JSONObject().put("type","object").put("properties",JSONObject().put("assignments",JSONObject().put("type","array").put("items",item))).put("required",JSONArray().put("assignments"))
            val prompt="""Review the following movie scenes and choose matching prop references from this catalog. Return JSON assignments with scene_id, prop_id, holder. Only propose an object when it is visibly present in the START STATE of that scene, not merely mentioned in dialogue or future action. Do not add story events, objects or people. Assign the same prop ID across scenes for the same object. A holder must be an exact visible character name in that scene; if unclear use empty string. Respect any transfers explicitly in the story. If the object is unclear, omit it for human review. Do not assign covers.
CHARACTER PROP BINDINGS (only when visibly present in this scene; don't invent appearances or change ownership without story evidence):
$characterBindings
CATALOG:
$catalogText
SCENES:
$context"""
            var result: JSONObject?=null
            for(provider in providers) {
                result=runCatching { StoryClientFactory.create(provider,provider.key(this),provider.model(this),{ false },automaticRetry=false,context=this@StudioActivity).generate(prompt,schema) }.getOrNull()?.takeIf { it.optJSONArray("assignments")!=null }
                if(result!=null) break
            }
            val answer=result
            runOnUiThread {
                if(isFinishing || isDestroyed) return@runOnUiThread
                if(answer==null) { notice("AI ยังเสนอรายการไม่ได้ กรุณาตรวจ API แล้วลองใหม่ • ไม่มีการเปลี่ยนบท"); return@runOnUiThread }
                if(project.name!=projectId || !sameOpenStory(storySnapshot)) { notice("เรื่องเปลี่ยนระหว่างวิเคราะห์ กรุณาเริ่มใหม่"); return@runOnUiThread }
                val allowed=scenes.associateBy { key(it) }
                val a=answer.optJSONArray("assignments") ?: JSONArray()
                val proposals=(0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { row ->
                    val scene=allowed[row.optString("scene_id")]
                    val id=row.optString("prop_id")
                    val holder=row.optString("holder")
                    scene!=null && Regex("PROP_(0[1-9]|1[0-9]|20)_MASTER").matches(id) && (reviewed==null || id in reviewedIds) && (holder.isBlank() || FlowReferencePrompt.people(scene).any { it.optString("name")==holder })
                }.distinctBy { it.optString("scene_id")+"|"+it.optString("prop_id") }
                if(proposals.isEmpty()) { notice("AI ไม่พบรายการที่ยืนยันได้ • เลือกอุปกรณ์ด้วยตนเองในซีน หรือปรับบทแล้วลองใหม่"); return@runOnUiThread }
                val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(12),dp(16),dp(12)) }
                panel.addView(TextView(this).apply { text="ตรวจว่าของปรากฏในเฟรมเริ่มต้น เลือกผู้ถือหรือไม่ระบุ และยกเลิกรายการที่ไม่ต้องการ • การบันทึกแทนข้อเสนอ AI เดิมของทั้งเรื่อง ตัวเลือกที่เคยเลือกเองในซีนยังคงอยู่" })
                val boxes=mutableListOf<android.widget.CheckBox>()
                val holders=mutableListOf<android.widget.Spinner>()
                val propStates=mutableListOf<android.widget.Spinner>()
                val stateLabels=listOf("ยังไม่ระบุสถานะ • ตรวจบท", "ถืออยู่", "เก็บในฝัก / สะพาย", "วางอยู่ในฉาก")
                val stateValues=listOf("", "held", "sheathed_or_carried", "placed")
                proposals.forEach { row ->
                    val id=row.getString("prop_id")
                    val name=catalog[id.substring(5,7).toInt()-1]
                    val scene=allowed.getValue(row.getString("scene_id"))
                    val names=FlowReferencePrompt.people(scene).map { it.optString("name") }.filter { it.isNotBlank() }.distinct()
                    val options=listOf("ไม่ระบุผู้ถือ")+names
                    val box=android.widget.CheckBox(this).apply { text="${row.getString("scene_id")} • $name"; isChecked=true }
                    val spinner=android.widget.Spinner(this).apply {
                        adapter=android.widget.ArrayAdapter(this@StudioActivity,android.R.layout.simple_spinner_dropdown_item,options)
                        setSelection(names.indexOf(row.optString("holder")).let { if(it<0) 0 else it+1 })
                    }
                    val stateSpinner=Spinner(this).apply { adapter=ArrayAdapter(this@StudioActivity,android.R.layout.simple_spinner_dropdown_item,stateLabels) }
                    boxes.add(box); holders.add(spinner); propStates.add(stateSpinner); panel.addView(box); panel.addView(spinner); panel.addView(stateSpinner)
                }
                AlertDialog.Builder(this).setTitle("ตรวจข้อเสนอ AI • ${proposals.size} รายการ").setView(ScrollView(this).apply { addView(panel) }).setPositiveButton("บันทึกรายการที่เลือก") { _,_ ->
                    runCatching {
                        val file=File(project,"prop_assignments.json")
                        check(project.name==projectId && sameOpenStory(storySnapshot)) { "เรื่องเปลี่ยนระหว่างตรวจ กรุณาเริ่มใหม่" }
                        val data=JSONObject()
                        val approved=proposals.mapIndexedNotNull { index,row ->
                            if (!boxes[index].isChecked) null else JSONObject(row.toString()).put("holder", if(holders[index].selectedItemPosition==0) "" else holders[index].selectedItem.toString()).put("start_prop_state",stateValues[propStates[index].selectedItemPosition.coerceIn(0,stateValues.lastIndex)]).put("source_scene_digest",ScenePropBinding.signature(allowed.getValue(row.getString("scene_id"))))
                        }.groupBy { it.getString("scene_id") }
                        approved.forEach { (sceneId,items) -> data.put(sceneId,JSONArray(items)) }
                        val pending=File(project,"prop_assignments.json.pending"); pending.writeText(data.toString(2)); check(pending.renameTo(file)) { "บันทึกไม่สำเร็จ" }
                        notice("บันทึกข้อเสนอแล้ว ${approved.values.sumOf { it.size }} รายการ • เปิดซีนเพื่อตรวจ MASTER ก่อนส่ง • ตัวเลือกที่เคยบันทึกด้วยตนเองมีลำดับก่อน")
                    }.onFailure { notice("บันทึกไม่ได้: ${it.message}") }
                }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
            }
        }.start()
    }
    private fun productionCheckMenu(story: JSONObject) {
        val problems=ProductionCommandCheck.issues(story)
        val report=IntelligenceQualityBrain.assess(problems,WholeStoryQualityGate.warnings(story))
        val text=IntelligenceQualityBrain.menuSummary(report)
        AlertDialog.Builder(this).setTitle("ตรวจคำสั่ง • ${problems.size} จุด").setMessage(text)
            .setPositiveButton("แก้ซีนที่เลือก") { _,_ ->
                val scenes=rows(story)
                choiceMenu("แก้เฉพาะซีน • ไม่เขียนเรื่องใหม่",scenes.map { key(it)+" • "+it.optString("action").take(50) }) { editScene(scenes[it]) }
            }.setNeutralButton("ปรับปรุงบทด้วย HYBRID") { _,_ ->
                choiceMenu("ปรับปรุงบทละคร",listOf("วิเคราะห์บทเดิมด้วย API","แก้ข้อความปก","ตรวจบททั้งเรื่อง (HYBRID)","ตรวจบทเฉพาะ EP (HYBRID)"),onCancel={ productionCheckMenu(story) }) { index ->
                    when(index) {
                        0 -> reviewHistoricalStoryHybrid(story)
                        1 -> editProductionCover(story)
                        2 -> reviewStoryBatch(story,null)
                        3 -> { val episodes=rows(story).map { it.getInt("ep") }.distinct(); choiceMenu("เลือก EP",episodes.map { "EP.$it" }) { selected -> reviewStoryBatch(story,episodes[selected]) } }
                    }
                }
            }.setNegativeButton("ปิด",null).showNavigationDirector()
    }
    private val storyReviewBusy=java.util.concurrent.atomic.AtomicBoolean(false)
    private fun reviewStoryBatch(story: JSONObject, episode: Int?) {
        val all=rows(story)
        val selected=all.indices.filter { episode==null || all[it].optInt("ep")==episode }
        if(selected.isEmpty()) return notice("ไม่พบฉากสำหรับตรวจบท")
        val folder=project
        val snapshot=story.toString()
        val context=ProductionBatchContext(folder,story,snapshot)
        fun current()=context.isCurrent(project,plan,story.toString(),!isFinishing && !isDestroyed)
        val digest=promptHash(snapshot)
        val records=File(folder,"story_hybrid_reviews/"+digest)
        fun record(index:Int)=File(records,promptHash(key(all[index]))+".json")
        fun verified(index:Int):JSONObject? = runCatching {
            readProductionPrompt(record(index)).takeIf {
                it.optString("source_sha256")==digest && it.optString("scene_id")==key(all[index]) &&
                    it.optString("api_provider").isNotBlank() && it.optString("advice").trim().length in 20..12000 &&
                    it.optInt("repair_schema")==1 && listOf("image_prompt","flow_prompt").all { field -> it.has(field) && it.optString(field).length<=14000 }
            }
        }.getOrNull()
        fun results() {
            if(!current()) return
            val completed=selected.mapNotNull { index -> verified(index)?.let { index to it } }
            choiceMenu("ผลตรวจบท • "+completed.size+"/"+selected.size,
                completed.map { (index,_) -> key(all[index]) }+"ประมวลผลใหม่เฉพาะรายการที่ไม่ผ่าน",
                onCancel={ productionCheckMenu(story) }) { chosen ->
                if(chosen==completed.size) reviewStoryBatch(story,episode)
                else {
                    val (index,result)=completed[chosen]
                    AlertDialog.Builder(this).setTitle(key(all[index])+" • HYBRID")
                        .setMessage(result.optString("api_provider")+"\n\n"+result.optString("advice"))
                        .setPositiveButton("ตรวจข้อเสนอและแก้บท") { _,_ ->
                            if(current()) {
                                val scene=all[index]
                                val candidate=JSONObject(scene.toString())
                                val fields=listOf("image_prompt","flow_prompt")
                                fields.forEach { field -> result.optString(field).takeIf { it.isNotBlank() }?.let { candidate.put(field,it) } }
                                val draft=File(folder,"drafts/"+key(scene)+".json")
                                if(draft.exists() || candidate.toString()==scene.toString()) editScene(scene)
                                else AlertDialog.Builder(this).setTitle("ตรวจข้อเสนอ • "+key(scene))
                                    .setMessage(fields.joinToString("\n\n") { field -> field+"\nเดิม: "+scene.optString(field)+"\nเสนอ: "+candidate.optString(field) })
                                    .setPositiveButton("ใช้เป็นร่างแก้ไข") { _,_ ->
                                        if(current()) {
                                            val saved=runCatching {
                                                check(draft.parentFile!!.isDirectory || draft.parentFile!!.mkdirs())
                                                check(draft.createNewFile()) { "มีร่างเดิมอยู่แล้ว" }
                                                try { writeProductionPrompt(draft,candidate) } catch(error:Throwable) { draft.delete(); throw error }
                                            }.isSuccess
                                            if(saved) editScene(scene) else notice("บันทึกร่างไม่สำเร็จ • คงบทเดิม")
                                        }
                                    }.setNegativeButton("กลับ") { _,_ -> results() }.showDirector()
                            }
                        }
                        .setNegativeButton("กลับ") { _,_ -> results() }.showDirector()
                }
            }
        }
        val pending=selected.filter { verified(it)==null }
        if(pending.isEmpty()) { results(); return }
        val providers=StoryProvider.eligible(this).filter { it.hasKey(this) }
        if(providers.isEmpty()) return notice("กรุณาตั้งค่า API ก่อนตรวจบท")
        AlertDialog.Builder(this).setTitle("ตรวจบท HYBRID "+(episode?.let { "EP.$it" } ?: "ทั้งเรื่อง"))
            .setMessage("ตรวจใหม่ "+pending.size+" ฉาก • ใช้ผลเดิม "+(selected.size-pending.size)+" ฉาก • อาจใช้โควตา API • ไม่แก้บทต้นฉบับ")
            .setPositiveButton("เริ่มตรวจ") { _,_ ->
                if(!current() || !storyReviewBusy.compareAndSet(false,true)) return@setPositiveButton
                val stopped=java.util.concurrent.atomic.AtomicBoolean(false)
                val progress=AlertDialog.Builder(this).setMessage("HYBRID • 0/"+pending.size)
                    .setNegativeButton("ยกเลิก") { _,_ -> stopped.set(true) }.setCancelable(false).showDirector()
                Thread {
                    try {
                        val schema=JSONObject().put("type","object").put("properties",JSONObject().apply { listOf("advice","image_prompt","flow_prompt").forEach { put(it,JSONObject().put("type","string")) } }).put("required",JSONArray(listOf("advice","image_prompt","flow_prompt")))
                        for((position,index) in pending.withIndex()) {
                            if(stopped.get() || !current()) break
                            val id=key(all[index])
                            runOnUiThread { if(progress.isShowing) progress.setMessage("HYBRID • "+(position+1)+"/"+pending.size+" • "+id) }
                            val neighbors=all.subList((index-1).coerceAtLeast(0),(index+2).coerceAtMost(all.size))
                            val instruction="Review existing scene "+id+" in Thai. Return JSON advice, image_prompt and flow_prompt. Clarify only existing visual instructions; return empty strings for unchanged prompts. Check continuity, dialogue, duration and visual instructions. Suggest minimal corrections without changing cast, MASTER, clothing, plot or scene count. Context: "+JSONArray(neighbors).toString()
                            for(provider in providers) {
                                if(stopped.get() || !current()) break
                                val answer=runCatching {
                                    StoryClientFactory.create(provider,provider.key(this@StudioActivity),provider.model(this@StudioActivity),
                                        { stopped.get() || !current() },automaticRetry=false,context=this@StudioActivity).generate(instruction,schema)
                                }.getOrNull() ?: continue
                                val advice=answer.optString("advice").trim()
                                if(advice.length !in 20..12000) continue
                                val fields=listOf("image_prompt","flow_prompt")
                                if(fields.any { !answer.has(it) || answer.optString(it).length>14000 }) continue
                                val scene=all[index]
                                val candidate=JSONObject(scene.toString())
                                fields.forEach { field -> answer.optString(field).trim().takeIf { it.isNotBlank() }?.let { candidate.put(field,it) } }
                                val before=runCatching { FlowScenePrompt.issues(ProductionCommandCheck.spec(scene,story)) }.getOrNull() ?: continue
                                val after=runCatching { FlowScenePrompt.issues(ProductionCommandCheck.spec(candidate,story)) }.getOrNull() ?: continue
                                if(after.any { it !in before }) continue
                                if(stopped.get() || !current()) break
                                val saved=runCatching { writeProductionPrompt(record(index),JSONObject().put("source_sha256",digest).put("scene_id",id).put("api_provider",provider.label).put("advice",advice).put("repair_schema",1).put("image_prompt",answer.optString("image_prompt").trim()).put("flow_prompt",answer.optString("flow_prompt").trim())) }.isSuccess
                                if(saved && verified(index)!=null) break
                            }
                        }
                    } finally {
                        storyReviewBusy.set(false)
                        runOnUiThread {
                            if(!isFinishing && !isDestroyed) {
                                progress.dismiss()
                                if(current() && !stopped.get()) results()
                            }
                        }
                    }
                }.start()
            }.setNegativeButton("กลับ",null).showNavigationDirector()
    }
    private fun reviewHistoricalStoryHybrid(story: JSONObject) {
        val providers=StoryProvider.eligible(this).filter { it.hasKey(this) }
        if(providers.isEmpty()) return notice("กรุณาตั้งค่า API ก่อนปรับปรุงบทด้วย HYBRID")
        val folder=project
        val snapshot=story.toString()
        val context=ProductionBatchContext(folder,story,snapshot)
        fun current()=context.isCurrent(project,plan,story.toString(),!isFinishing && !isDestroyed)
        val scenes=rows(story)
        if(scenes.isEmpty()) return notice("ไม่พบฉากสำหรับตรวจบท")
        choiceMenu("เลือกฉากที่ต้องการวิเคราะห์",scenes.map { key(it)+" • "+it.optString("action").take(50) },onCancel={ productionCheckMenu(story) }) { selected ->
            val scene=scenes[selected]
            val sceneId=key(scene)
            val index=selected
            val neighbors=scenes.subList((index-1).coerceAtLeast(0),(index+2).coerceAtMost(scenes.size))
            val instruction="Review the existing scene in Thai. Return JSON advice and optional corrected image_prompt and flow_prompt. Only clarify existing visual instructions; never modify the scene action or dialogue. Return empty strings when no correction is required. Identify continuity, dialogue and timing issues and suggest minimal corrections. Preserve all characters, MASTER references, outfits, plot, locations, episode and scene counts and duration. Do not rewrite the story or invent facts. Target: "+sceneId+"; context: "+JSONArray(neighbors).toString()
            AlertDialog.Builder(this).setTitle("ตรวจบท "+sceneId+" ด้วย HYBRID")
                .setMessage("ส่งข้อมูลบทฉากและฉากข้างเคียงให้ API วิเคราะห์ • อาจใช้โควตา • ไม่เขียนทับบทหรือ MASTER")
                .setPositiveButton("เริ่มวิเคราะห์") { _,_ ->
                    if(!current()) return@setPositiveButton
                    val stopped=java.util.concurrent.atomic.AtomicBoolean(false)
                    val progress=AlertDialog.Builder(this).setMessage("HYBRID • กำลังตรวจบท "+sceneId)
                        .setNegativeButton("ยกเลิก") { _,_ -> stopped.set(true) }.setCancelable(false).showDirector()
                    Thread {
                        val schema=JSONObject().put("type","object").put("properties",JSONObject().apply { listOf("advice","image_prompt","flow_prompt").forEach { put(it,JSONObject().put("type","string")) } }).put("required",JSONArray(listOf("advice","image_prompt","flow_prompt")))
                        var advice=""
                        var source=""
                        var proposal: JSONObject?=null
                        for(provider in providers) {
                            if(stopped.get() || !current()) break
                            val result=runCatching {
                                StoryClientFactory.create(provider,provider.key(this@StudioActivity),provider.model(this@StudioActivity),
                                    { stopped.get() || !current() },automaticRetry=false,context=this@StudioActivity).generate(instruction,schema)
                            }.getOrNull() ?: continue
                            val notes=result.optString("advice").trim()
                            if(notes.length !in 20..12000) continue
                            val candidate=JSONObject(scene.toString())
                            val allowed=listOf("image_prompt","flow_prompt")
                            if(allowed.any { result.optString(it).length>14000 }) continue
                            allowed.forEach { field -> result.optString(field).trim().takeIf { it.isNotBlank() }?.let { candidate.put(field,it) } }
                            val before=runCatching { FlowScenePrompt.issues(ProductionCommandCheck.spec(scene,story)) }.getOrNull() ?: continue
                            val after=runCatching { FlowScenePrompt.issues(ProductionCommandCheck.spec(candidate,story)) }.getOrNull() ?: continue
                            if(after.any { it !in before }) continue
                            advice=notes; source=provider.label; proposal=candidate; break
                        }
                        runOnUiThread {
                            if(!isFinishing && !isDestroyed) progress.dismiss()
                            if(!stopped.get() && current()) {
                                if(advice.isBlank()) showMenuNotice("API ไม่ผ่าน • คงบทเดิม") { reviewHistoricalStoryHybrid(story) }
                                else AlertDialog.Builder(this).setTitle("ผลวิเคราะห์ "+sceneId+" • HYBRID")
                                    .setMessage(source+"\n\n"+advice)
                                    .setPositiveButton("ตรวจข้อเสนอและแก้บท") { _,_ ->
                                        if(current()) {
                                            val candidate=proposal
                                            val draft=File(folder,"drafts/$sceneId.json")
                                            if(candidate==null || draft.exists() || candidate.toString()==scene.toString()) editScene(scene)
                                            else AlertDialog.Builder(this).setTitle("ตรวจคำสั่งที่เสนอ • "+sceneId)
                                                .setMessage(listOf("image_prompt","flow_prompt").joinToString("\n\n") { field -> field+"\nเดิม: "+scene.optString(field)+"\nเสนอ: "+candidate.optString(field) })
                                                .setPositiveButton("ใช้เป็นร่างแก้ไข") { _,_ ->
                                                    if(current()) {
                                                        val saved=runCatching {
                                                            check(draft.parentFile!!.isDirectory || draft.parentFile!!.mkdirs())
                                                            check(draft.createNewFile()) { "มีร่างเดิมอยู่แล้ว" }
                                                            draft.writeText(candidate.toString(2))
                                                        }
                                                        if(saved.isSuccess) editScene(scene) else notice("ไม่สามารถบันทึกร่างใหม่ • บทเดิมยังอยู่")
                                                    }
                                                }.setNegativeButton("กลับ",null).showNavigationDirector()
                                        }
                                    }
                                    .setNeutralButton("คัดลอกผลวิเคราะห์") { _,_ -> copyCommand(advice,false) }
                                    .setNegativeButton("กลับ") { _,_ -> productionCheckMenu(story) }.showNavigationDirector()
                            }
                        }
                    }.start()
                }.setNegativeButton("กลับ",null).showNavigationDirector()
        }
    }
    private fun editProductionCover(story: JSONObject) {
        val eps=story.getJSONArray("episodes")
        choiceMenu("แก้ข้อความปก",listOf("ปกรวม • ชื่อช่อง / ชื่อเรื่อง / คำโปรย")+(0 until eps.length()).map { "EP.${eps.getJSONObject(it).getInt("ep")} • ชื่อตอน" }) { index ->
            val target=if(index==0) story else eps.getJSONObject(index-1)
            val fields=if(index==0) listOf("channel" to "ชื่อช่อง","title" to "ชื่อเรื่อง","tagline" to "คำโปรย") else listOf("title" to "ชื่อตอน")
            val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(8),dp(16),dp(8)) }
            val inputs=fields.map { (key,label) -> key to EditText(this).apply { hint=label; setText(target.optString(key)); panel.addView(this) } }
            val dialog=AlertDialog.Builder(this).setTitle("แก้ข้อความปก • ไม่เปลี่ยนซีน").setView(panel).setPositiveButton("บันทึก",null).setNegativeButton("ปิด",null).showNavigationDirector()
            dialog.getButton(-1).setOnClickListener {
                if(inputs.any { it.second.text.isBlank() }) notice("กรอกข้อความปกให้ครบ")
                else { inputs.forEach { (key,input) -> target.put(key,input.text.toString().trim()) }; saveStory(); dialog.dismiss(); render(); notice("บันทึกข้อความปกแล้ว • ส่งออกไฟล์ใหม่ได้ ไม่ต้องเขียนบทใหม่") }
            }
        }
    }
    private fun openImageEpisodeSafely(story: JSONObject, number: Int) {
        if(number<=0) { notice("หมายเลข EP ไม่ถูกต้อง"); return }
        try {
            productionTaskDeck(story,number,true)
        } catch(error: Exception) {
            android.util.Log.e("DirectorXImageMenu","Cannot open image EP.$number",error)
            val report=runCatching {
                val output=File(filesDir,"last_image_menu_error.txt")
                output.writeText("EP.$number\\n"+android.util.Log.getStackTraceString(error),Charsets.UTF_8)
                output.absolutePath
            }.getOrDefault("บันทึกรายละเอียดไม่ได้")
            if(!isFinishing && !isDestroyed) {
                AlertDialog.Builder(this)
                    .setTitle("เปิดรายการภาพ EP.$number ไม่สำเร็จ")
                    .setMessage("แอปยังทำงานอยู่ ข้อมูลบทและ MASTER ไม่ถูกเปลี่ยน\\n"+
                        "สาเหตุ: "+(error.message ?: error.javaClass.simpleName).take(220)+
                        "\\nบันทึกข้อผิดพลาด: "+report)
                    .setPositiveButton("รับทราบ",null).showDirector()
            }
        }
    }
    private fun productionTaskType(story: JSONObject,number: Int) {
        choiceMenu("EP.$number • เปิดหรือแก้เฉพาะรายการ",listOf("รูปและปก ChatGPT","วิดีโอ Flow")) { productionTaskDeck(story,number,it==0) }
    }
    private fun returnToImageList(): Boolean {
        val story=plan ?: return false
        val number=prefs.getInt("last_image_deck_${project.name}",0)
        val eps=story.optJSONArray("episodes") ?: return false
        if(number<=0 || (0 until eps.length()).none { eps.optJSONObject(it)?.optInt("ep")==number }) return false
        activeProductionDialog?.dismiss()
        activeProductionDialog=null
        val saved=prefs.getStringSet("last_image_group_${project.name}_$number",emptySet()).orEmpty().toSet()
        productionTaskDeck(story,number,true,saved.takeIf { it.isNotEmpty() })
        return true
    }

    private fun promptHash(value: String): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun refinedImageCommand(ep: Int, task: SimpleProductionCommands.Task): String {
        val file=File(project,"ai_prompt_EP%02d_%s.json".format(ep,task.id))
        val record=runCatching { readProductionPrompt(file) }.getOrNull()
        val addition=record?.takeIf { ImagePromptValidation.validRecord(it, promptHash(task.command), task.id) }
            ?.optString("enhancement").orEmpty()
        return SimpleProductionCommands.withCameraNote(task.command, addition)
    }


    private fun allImagePromptEntries(story: JSONObject): List<Pair<Int,SimpleProductionCommands.Task>> {
        val eps=story.optJSONArray("episodes") ?: return emptyList()
        val entries=mutableListOf<Pair<Int,SimpleProductionCommands.Task>>()
        for(i in 0 until eps.length()) {
            val ep=eps.optJSONObject(i)?.optInt("ep") ?: continue
            val coverSelection=listOf("STORY","EP%02d".format(ep)).mapNotNull { scope ->
                val key="cover_cast_${project.name}_$scope"
                if(prefs.contains(key)) scope to prefs.getStringSet(key,emptySet()).orEmpty().toSet() else null
            }.toMap()
            SimpleProductionCommands.imageTasks(story,ep,coverSelection).forEach { task ->
                if(entries.none { it.second.id==task.id }) entries.add(ep to task)
            }
        }
        return entries
    }

    private fun verifiedImagePromptCount(entries: List<Pair<Int,SimpleProductionCommands.Task>>, folder: File = project): Int =
        entries.count { (ep,task) ->
            val file=File(folder,"ai_prompt_EP%02d_%s.json".format(ep,task.id))
            val record=runCatching { readProductionPrompt(file) }.getOrNull()
            ImagePromptValidation.validRecord(record, promptHash(task.command), task.id)
        }

    private data class ApiPromptAudit(val verified: Int, val total: Int, val provider: String, val lastUpdated: Long, val legacyCount: Int) {
        val label: String get() = when {
            total==0 -> "⚪ ยังไม่มีรายการ Prompt ภาพ"
            verified==0 -> "⚪ ยังไม่ได้ปรับปรุง Prompt ด้วย API • 0/$total"
            verified<total -> "🟠 API ปรับปรุงแล้ว $verified/$total • เหลือ ${total-verified} รายการ"
            else -> "🟢 API ปรับปรุงแล้ว $verified/$total • 100%"
        }
        val detail: String get() = buildString {
            if(provider.isNotBlank()) append(" • API: ").append(provider)
            if(lastUpdated>0) append(" • ล่าสุด ").append(
                java.text.SimpleDateFormat("dd/MM/yyyy HH:mm",java.util.Locale("th","TH"))
                    .format(java.util.Date(lastUpdated)))
            if(legacyCount>0) append(" • ").append(legacyCount).append(" รายการเก่าไม่ระบุ API/เวลา")
        }
    }

    private fun imagePromptAudit(story: JSONObject): ApiPromptAudit {
        val entries=runCatching { allImagePromptEntries(story) }.getOrDefault(emptyList())
        var verified=0
        var lastUpdated=0L
        var lastProvider=""
        var legacy=0
        for((ep,task) in entries) {
            val file=File(project,"ai_prompt_EP%02d_%s.json".format(ep,task.id))
            val record=runCatching { readProductionPrompt(file) }.getOrNull() ?: continue
            if(!ImagePromptValidation.validRecord(record, promptHash(task.command), task.id)) continue
            verified++
            val timestamp=record.optLong("updated_at_ms",0L)
            val provider=record.optString("api_provider")
            if(timestamp<=0 || provider.isBlank()) legacy++
            if(timestamp>lastUpdated) { lastUpdated=timestamp; lastProvider=provider }
        }
        return ApiPromptAudit(verified,entries.size,lastProvider,lastUpdated,legacy)
    }

    // Persisted, hash-matched prompts are the source of truth for unlocking.
    // A stale in-memory running flag must not lock a fully verified project.
    private data class ImagePromptGate(val verified: Int, val total: Int, val error: String? = null) {
        val unlocked: Boolean get() = error==null && total>0 && verified==total
        val reason: String get() = when {
            error!=null -> "ตรวจ Prompt ไม่สำเร็จ: $error"
            total==0 -> "ไม่มีรายการ Prompt ภาพ"
            unlocked -> "Prompt ผ่านครบ $verified/$total"
            else -> "Prompt ผ่าน $verified/$total • ยังขาด ${total-verified} รายการ"
        }
    }

    private fun imagePromptGate(story: JSONObject): ImagePromptGate = runCatching {
        val entries=allImagePromptEntries(story)
        ImagePromptGate(verifiedImagePromptCount(entries),entries.size)
    }.getOrElse { ImagePromptGate(0,0,it.message ?: it.javaClass.simpleName) }

    private fun imageAiUnlocked(story: JSONObject): Boolean = imagePromptGate(story).unlocked

    private class BatchDisplay(val projectId: String, val title: String, val total: Int, val initial: Int) {
        val started = android.os.SystemClock.elapsedRealtime()
        @Volatile var ended = -1L
        @Volatile var done = initial
        @Volatile var detail = "กำลังเตรียมงาน"
        var action: () -> Unit = {}
        private val continuation = ProductionContinuationGate()
        var progressDialog: AlertDialog? = null
        fun continueOnce(action: () -> Unit) {
            continuation.runOnce {
                progressDialog?.let { dialog -> if (dialog.isShowing && dialog.window?.decorView?.isAttachedToWindow == true) dialog.dismiss() }
                action()
            }
        }
        var resultLabel = ""
        fun percent():Int = if(total<=0) 0 else (done*100/total).coerceIn(0,if(ended<0) 99 else 100)
        fun summary(): String {
            val now = if (ended >= 0) ended else android.os.SystemClock.elapsedRealtime()
            val elapsed = (now - started).coerceAtLeast(0)
            val estimate = BatchTiming.remaining(elapsed, initial, done, total, ended >= 0)
            return "$done/$total รายการ · ${percent()}%\nใช้เวลา ${StoryStatusText.duration(elapsed)}" +
                (estimate?.let { " · เหลือประมาณ ${StoryStatusText.duration(it)}" } ?: "")
        }
    }
    private var imageDisplay: BatchDisplay? = null
    private var flowDisplay: BatchDisplay? = null

    private fun progressPanel() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        background = backdrop(navy, Color.rgb(15,36,58), Color.rgb(46,99,142))
    }

    private fun progressLine(panel: LinearLayout, size: Float) = TextView(this).apply {
        textSize = size
        setTextColor(ice)
        panel.addView(this)
    }

    private fun showBatch(job: BatchDisplay) {
        if (isFinishing || isDestroyed || project.name != job.projectId) return
        if (job.progressDialog?.isShowing == true) return
        val panel = progressPanel()
        val heading = progressLine(panel, 18f)
        val bar=RainbowStoryProgress(this)
        panel.addView(bar,LinearLayout.LayoutParams(-1,dp(14)))
        val info = progressLine(panel, 15f)
        val dialog = AlertDialog.Builder(this).setTitle(job.title).setView(panel)
            .setPositiveButton("เปิดผลลัพธ์") { _,_ -> if(project.name==job.projectId) job.action() }
            .setNegativeButton("ย่อหน้าต่าง",null).showDirector()
        job.progressDialog = dialog
        val refresh = object : Runnable {
            override fun run() {
                // A posted refresh can outlive the Activity or its dialog window.
                // Do not dismiss a window already removed by Activity teardown.
                if (isDestroyed || isFinishing || !dialog.isShowing || !panel.isAttachedToWindow) {
                    panel.removeCallbacks(this)
                    return
                }
                if (job.projectId != project.name) {
                    panel.removeCallbacks(this)
                    dialog.dismiss()
                    return
                }
                val finished = job.ended >= 0
                heading.text = if (!finished) "กำลังทำงาน" else if (job.done == job.total) "พร้อมใช้งานทั้งหมด" else if (job.done == 0) "ประมวลผลไม่สำเร็จ" else "พร้อมใช้งานบางส่วน"
                bar.show(job.percent(),!finished,if(finished && job.done==job.total) Color.rgb(105,225,165) else if(finished) Color.rgb(220,80,80) else cyan)
                info.text = job.summary() + "\n" + job.detail
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply {
                    visibility = if (finished) android.view.View.VISIBLE else android.view.View.GONE
                    text = job.resultLabel
                }
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).text = if (finished) "ปิด" else "ย่อหน้าต่าง"
                if (!finished) panel.postDelayed(this, 500)
            }
        }
        dialog.setOnDismissListener {
            panel.removeCallbacks(refresh)
            if (job.progressDialog === dialog) job.progressDialog = null
        }
        refresh.run()
    }

    private fun showImageAnalysisProgress() { imageDisplay?.let { showBatch(it) } }

    private fun refineImagePromptsAll(story: JSONObject, onComplete: (() -> Unit)? = null) {
        refineImagePromptsScoped(story,onComplete,null,null)
    }

    private fun refineImagePromptsScoped(story: JSONObject, onComplete: (() -> Unit)?, episode: Int?, taskId: String?) {
        val entries=runCatching { allImagePromptEntries(story).filter { (ep,task) -> (episode==null || ep==episode) && (taskId==null || task.id==taskId) } }.getOrElse {
            aiPromptKotlin="ตรวจข้อมูลไม่สำเร็จ: "+(it.message ?: "unknown")
            notice(aiPromptKotlin); return
        }
        if(entries.isEmpty()) return notice("ไม่มี Prompt ภาพให้ปรับปรุง")
        if(aiPromptRunning) { showImageAnalysisProgress(); return }
        aiPromptTotal=entries.size
        aiPromptDone=verifiedImagePromptCount(entries)
        if(aiPromptDone==entries.size) {
            aiPromptRunning=false
            aiPromptKotlin="ปลดล็อกแล้ว • ตรวจข้อมูลที่บันทึกไว้ครบ"
            aiPromptApi="ผ่านจากข้อมูลเดิม • ไม่ต้องเรียก API"
            if(onComplete != null) onComplete() else notice("Prompt ผ่านครบ ${entries.size}/${entries.size} แล้ว • เปิดเมนูสร้างภาพใหม่เพื่อดูสถานะปลดล็อก")
            return
        }
        if(aiPromptRunning) { notice("AI กำลังทำงานอยู่แล้ว"); return }
        val providers=StoryProvider.eligible(this).filter { it.hasKey(this) }
        if(providers.isEmpty()) {
            aiPromptApi="ยังไม่ได้ตั้งค่า API"; aiPromptKotlin="คง Prompt เดิม"
            notice("กรุณาตั้งค่า API ก่อนใช้ AI ปรับปรุง Prompt")
            return
        }
        val batchFolder=project
        val projectId=batchFolder.name
        val snapshot=story.toString()
        val context = ProductionBatchContext(batchFolder, story, snapshot)
        fun current(): Boolean = context.isCurrent(project, plan, story.toString(), !isFinishing && !isDestroyed)
        imageBatchProject=projectId; imageFailures=0
        aiPromptRunning=true; aiPromptDone=verifiedImagePromptCount(entries); aiPromptTotal=entries.size
        aiPromptStart=android.os.SystemClock.elapsedRealtime()
        aiApiAttempts=0; aiApiSuccesses=0; aiApiTotal=(entries.size-aiPromptDone).coerceAtLeast(0)
        aiApiError=""; aiApiProvider="รอเลือกผู้ให้บริการ"
        aiPromptKotlin="ตรวจข้อมูล MASTER"; aiPromptApi="เตรียมเชื่อมต่อ"
        val job = BatchDisplay(projectId,"ปรับคำสั่งสร้างภาพ",entries.size,aiPromptDone)
        imageDisplay = job
        val failedItems = mutableListOf<String>()
        job.action = {
            if(!current()) Unit
            else if(job.done < job.total) refineImagePromptsScoped(story,onComplete,episode,taskId)
            else if(onComplete != null) job.continueOnce(onComplete)
            else {
                prefs.edit().putBoolean("image_api_assist_${project.name}",true).apply()
                val episodes = entries.map { it.first }.distinct()
                if(episodes.size == 1) openImageEpisodeSafely(story,episodes.first())
                else choiceMenu("ดูคำสั่งสร้างภาพ",episodes.map { "EP.$it" }) { openImageEpisodeSafely(story,episodes[it]) }
            }
        }
        Thread {
            val schema=JSONObject().put("type","object")
                .put("properties",JSONObject().put("enhancement",JSONObject().put("type","string")))
                .put("required",org.json.JSONArray().put("enhancement"))
            var failures=0
            for((ep,task) in entries) {
                if(!current()) break
                val previous=File(batchFolder,"ai_prompt_EP%02d_%s.json".format(ep,task.id))
                val existing=runCatching { readProductionPrompt(previous) }.getOrNull()
                if(ImagePromptValidation.validRecord(existing, promptHash(task.command), task.id)) continue
                if(!current()) {
                    aiPromptKotlin="หยุด: ข้อมูลเรื่องเปลี่ยน"; break
                }
                aiPromptKotlin="ล็อก MASTER/ชุด "+task.id
                val instruction="Review this existing film still prompt. Return JSON with only enhancement: "+
                    "1-3 short English sentences clarifying camera composition and neutral lighting. "+
                    "Do NOT change or add characters, clothing, props, action, location, story, references, or plot. "+
                    "Do not invent any missing information. Original prompt:\n"+task.command.take(14000)
                var addition=""
                var successfulProvider=""
                for(provider in providers) {
                    if(!current()) break
                    aiApiProvider=provider.label
                    aiPromptApi=provider.label+" • "+task.id
                    job.detail="กำลังรอ ${provider.label} · ${task.id}\n$aiPromptKotlin"
                    val result=runCatching {
                        StoryClientFactory.create(provider,provider.key(this@StudioActivity),
                            provider.model(this@StudioActivity),
                            { !current() },
                            automaticRetry=false,context=this@StudioActivity)
                            .generate(instruction,schema).let { ImagePromptValidation.enhancement(it) }
                    }.getOrDefault("")
                    if(ImagePromptValidation.validEnhancement(result)) {
                        addition=result; successfulProvider=provider.label; break
                    }
                }
                if(!current()) break
                if(addition.isBlank()) {
                    failures++; aiApiError="API ไม่ผ่าน • คง Prompt เดิม"; aiPromptKotlin="API ไม่ผ่าน • คง Prompt เดิม"
                } else {
                    aiPromptKotlin="ตรวจและบันทึก "+task.id
                    val file=File(batchFolder,"ai_prompt_EP%02d_%s.json".format(ep,task.id))
                    val record=JSONObject().put("source_sha256",promptHash(task.command)).put("task_id",task.id)
                        .put("enhancement",addition)
                        .put("api_provider",successfulProvider)
                        .put("updated_at_ms",System.currentTimeMillis())
                    val saved=runCatching {
                        writeProductionPrompt(file, record)
                    }.isSuccess
                    if(!saved) failures++ else aiApiSuccesses++
                }
                if(failures > imageFailures) failedItems.add(task.id)
                imageFailures=failures
                aiApiAttempts++
                aiPromptDone=verifiedImagePromptCount(entries, batchFolder)
                job.done=aiPromptDone
            }
            val verified=runCatching { verifiedImagePromptCount(entries, batchFolder) }.getOrDefault(0)
            val complete=failures==0 && verified==entries.size &&
                current()
            aiPromptApi=if(complete) "สำเร็จ • ตรวจผ่าน" else "ยังไม่ครบ • ผ่าน $verified/"+entries.size
            aiPromptKotlin=if(complete) "ปลดล็อกแล้ว" else "ยังล็อก • ลองใหม่ได้"
            job.done=verified
            job.detail=if(complete) "ตรวจสอบและบันทึกคำสั่งแล้ว" else "ยังไม่สำเร็จ · "+failedItems.joinToString().ifBlank { aiPromptKotlin }
            job.resultLabel=if(complete) "ดูคำสั่งสร้างภาพ" else "ลองใหม่เฉพาะที่ยังไม่สำเร็จ"
            job.ended=android.os.SystemClock.elapsedRealtime()
            aiPromptRunning=false
            if(complete && onComplete != null) runOnUiThread {
                if(current()) job.continueOnce(onComplete)
            }
        }.start()
        showImageAnalysisProgress()
    }
    private fun productionTaskDeck(story: JSONObject,number: Int,images: Boolean,queueIds: Set<String>?=null) {
        val coverSelection=listOf("STORY","EP%02d".format(number)).mapNotNull { scope ->
            val key="cover_cast_${project.name}_$scope"
            if(prefs.contains(key)) scope to prefs.getStringSet(key,emptySet()).orEmpty().toSet() else null
        }.toMap()
        val allTasks=runCatching { if(images) SimpleProductionCommands.imageTasks(story,number,coverSelection) else SimpleProductionCommands.videoTasks(story,number) }.getOrElse {
            if(images && coverSelection.isNotEmpty()) {
                AlertDialog.Builder(this).setTitle("ตรวจรายการปก").setMessage((it.message ?: "ข้อมูลคำสั่งไม่ครบ")+"\nหากตัวละครในบทเปลี่ยน สามารถล้างรายการปกที่เคยเลือก แล้วเลือกใหม่ได้")
                    .setPositiveButton("ล้างรายการปกและเลือกใหม่") { _,_ ->
                        val editor=prefs.edit(); coverSelection.keys.forEach { scope -> editor.remove("cover_cast_${project.name}_$scope") }; editor.apply()
                        productionTaskDeck(story,number,images,queueIds)
                    }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
            } else { notice(it.message ?: "ข้อมูลคำสั่งไม่ครบ"); productionCheckMenu(story) }
            return
        }
        if(queueIds==null) {
            val covers=if(images) allTasks.filter { it.id.contains("_COVER_") } else emptyList()
            val groups=listOf(allTasks.filter { !it.id.contains("_COVER_") }).filter { it.isNotEmpty() }
            val storyCovers=covers.filter { it.id.startsWith("STORY_COVER_") }
            val episodeCovers=covers.filter { !it.id.startsWith("STORY_COVER_") }
            val groupsWithCovers=listOf(storyCovers,episodeCovers).filter { it.isNotEmpty() }+groups
            val episodeTitleForGroup=story.optJSONArray("episodes")?.let { episodes -> (0 until episodes.length()).mapNotNull { episodes.optJSONObject(it) }.firstOrNull { it.optInt("ep")==number } }?.optString("title").orEmpty().ifBlank { "ยังไม่ได้ตั้งชื่อตอน" }
            val options=groupsWithCovers.map { group ->
                val label=if(group.first().id.startsWith("STORY_COVER_")) "🎬 ปกรวมเรื่อง\nแนวตั้ง • แนวนอน" else if(group.first().id.contains("_COVER_")) "🖼️ ปกประจำตอน\nแนวตั้ง • แนวนอน" else "🎞️ ภาพฉาก\nฉากที่ 1–${group.size}"
                // Image navigation is not a progress dashboard. Keep approval details inside each task.
                if(images) label else "$label • ${group.size} ซีน"
            }
            if(options.isEmpty()) { notice("ยังไม่มีรายการภาพใน EP นี้"); return }
            val episode=story.optJSONArray("episodes")?.let { eps -> (0 until eps.length()).mapNotNull { eps.optJSONObject(it) }.firstOrNull { it.optInt("ep")==number } }
            val episodeTitle=episode?.optString("title")?.takeIf { it.isNotBlank() } ?: "ยังไม่ได้ตั้งชื่อตอน"
            val storyTitle=story.optString("title").ifBlank { "ยังไม่ระบุชื่อเรื่อง" }
            val category=story.optString("category").trim().replace(Regex("""\s*[（(][^()（）]*[)）]\s*$"""),"").ifBlank { "ยังไม่ระบุหมวดหมู่" }
            val header=if(images) "🎬 เลือกชุดภาพ\nเรื่อง: $storyTitle\nหมวดหมู่: $category\nEP.$number • $episodeTitle" else "เรื่อง: $storyTitle\nEP.$number • $episodeTitle\nเลือกชุดคำสั่ง Flow"
            choiceMenu(header,options,compactImageMenu=images
            ) { selected ->
                productionTaskDeck(story,number,images,groupsWithCovers[selected].map { it.id }.toSet())
            }
            return
        }
        val tasks=if(queueIds==null) allTasks else allTasks.filter { it.id in queueIds }
        if(tasks.isEmpty()) { if(images) prefs.edit().remove("last_image_group_${project.name}_$number").apply(); notice("ไม่พบรายการภาพ กรุณาเลือกชุดใหม่"); return }
        if(images) prefs.edit().putInt("last_image_deck_${project.name}",number).putStringSet("last_image_group_${project.name}_$number",tasks.map { it.id }.toSet()).apply()
        val legacyPreference="production_cursor_${project.name}_${number}_$images"
        val groupDigest=java.security.MessageDigest.getInstance("SHA-256").digest(tasks.map { it.id }.sorted().joinToString("|").toByteArray(Charsets.UTF_8)).take(8).joinToString("") { "%02x".format(it) }
        val preference="${legacyPreference}_$groupDigest"
        // The next action follows saved completion, not the last opened scene.
        val doneKey = "${if(images) "image" else "flow"}_done_${project.name}_$number"
        fun doneIds(): Set<String> = prefs.getStringSet(doneKey,emptySet()).orEmpty().toSet()
        val start = tasks.indexOfFirst { it.id !in doneIds() }
        val options=listOf(
            if(start < 0) "✅ ทำครบทุกซีนแล้ว" else "▶ ทำต่อซีนที่ยังไม่เสร็จ • ${tasks[start].id}"
        )+tasks.map { task ->
            val scene=rows(story).firstOrNull { key(it)==task.id }
            if(images) {
                val cast = task.references.joinToString(", ") { it.optString("name") }
                val status = if(task.id in doneIds()) "สร้างภาพแล้ว ✓" else "ยังไม่สร้างภาพ"
                val warning = if(scene != null && scene.optString("action_th").isBlank() && !Regex("[ก-๙]").containsMatchIn(scene.optString("action"))) "ขาดคำอธิบายเหตุการณ์ภาษาไทย" else ""
                return@map listOf(task.title, cast, status, warning).filter { it.isNotBlank() }.joinToString(" • ")
            }
            "${task.id} • ${task.title}"+(scene?.let { "\n"+SceneOverview.short(it) } ?: "")
        }
        val completedCount = tasks.count { it.id in doneIds() }
        fun openItem(index: Int, backToDeck: (() -> Unit)?) {
            val task=tasks[index]
            prefs.edit().putString(preference,task.id).putString(legacyPreference,task.id).apply()
            val next=tasks.getOrNull(index+1)?.id ?: "จบชุดนี้ • เลือกชุดถัดไป"
            val sceneSummary=rows(story).firstOrNull { key(it)==task.id }?.let { SceneOverview.detail(it,task.id) }
            val sceneForFlow=if(images) null else rows(story).firstOrNull { key(it)==task.id }
            val flowSpec=sceneForFlow?.let { scene ->
                val original=ProductionCommandCheck.spec(scene)
                val prefKey="prop_master_${project.name}_${task.id}"
                val assigned=ScenePropBinding.valid(scene,runCatching { JSONObject(File(project,"prop_assignments.json").readText()).optJSONArray(task.id) }.getOrNull())
                val manual=if(prefs.contains(prefKey)) prefs.getStringSet(prefKey,emptySet()).orEmpty() else null
                val notes=(0 until (assigned?.length() ?: 0)).mapNotNull { assigned?.optJSONObject(it) }.filter { manual==null || it.optString("prop_id") in manual }.map { row ->
                    "${row.optString("prop_id")} with ${row.optString("holder").ifBlank { "holder unspecified" }}; initial state ${row.optString("start_prop_state").ifBlank { "unspecified; follow first frame" }}"
                }
                if(notes.isEmpty()) original else original.copy(action=original.action+". Prop continuity: "+notes.joinToString("; ")+". Preserve the actual first frame; do not create missing objects.")
            }
            val flowCamera=when(sceneForFlow?.optString("camera_movement")) { "track" -> "Gentle tracking movement."; "locked" -> "Locked camera."; "push_in" -> "Slow push-in."; else -> "Slow gentle pan." }
            val preview=if(images) task.copy(command=if(prefs.getBoolean("image_api_assist_${project.name}",false)) refinedImageCommand(number,task) else task.command)
                else if(flowSpec!=null && FlowScenePrompt.issues(flowSpec).isEmpty()) task.copy(command=runCatching { ShortFlowPrompt.build(flowSpec,flowCamera) }.getOrElse { "Flow prompt needs review: non-English scene direction." }) else task
            val wardrobeNotice=if(images) task.references.mapNotNull { person ->
                val outfit=person.optString("outfit")
                val pieces=runCatching { AutoDirectorWardrobe.parts(outfit) }.getOrNull() ?: return@mapNotNull null
                val name=person.optString("name").ifBlank { "ตัวละคร" }
                val checks=mutableListOf<String>()
                if(pieces["Shoes"].orEmpty().trim().equals("none",true)) checks.add("Shoes: none = เท้าเปล่า โปรดตรวจว่าตั้งใจหรือไม่")
                val top=pieces["Top"].orEmpty()
                if(top.length<35 && !top.equals("none",true)) checks.add("รายละเอียดชุดอาจไม่พอ กรุณาตรวจทรง แขน คอ สี และเนื้อผ้า")
                if(checks.isEmpty()) null else "$name: ${checks.joinToString(" • ")}"
            } else emptyList()
            val warning=if(wardrobeNotice.isEmpty()) "" else "ตรวจชุดก่อนสร้างภาพ (ยังไม่เปลี่ยนข้อมูลบท):\n"+wardrobeNotice.joinToString("\n")+"\n\n"
            val code=warning+(sceneSummary?.plus("\n\n") ?: "")+SimpleProductionCommands.block(preview,index,images)+"\n\nล่าสุดที่เปิด: ${task.id} | ถัดไป: $next\nสถานะนี้บันทึกการเปิดคำสั่ง ไม่ได้ยืนยันว่าภาพหรือคลิปสร้างสำเร็จแล้ว"
            val problems=ProductionCommandCheck.issues(story)
            val dialog=if(images) imageCommandViewer(story, number, preview, index, tasks.size, doneKey, tasks.map { it.id }) { step ->
                activeProductionDialog?.dismiss()
                openItem(index + step, backToDeck)
            } else showFlowCode("${task.id} • ถัดไป $next",code,"${task.id}_${if(images) "IMAGE" else "FLOW"}.txt")
            if(images) activeProductionDialog=dialog
            dialog.getButton(-2).text=if(images) "กลับหน้าเลือกชุดภาพ" else "กลับรายการซีน"
            fun returnToDeck() {
                if(images) activeProductionDialog=null
                if(backToDeck != null) backToDeck.invoke()
                else productionTaskDeck(story,number,images,queueIds)
            }
            dialog.getButton(-2).setOnClickListener {
                dialog.dismiss()
                returnToDeck()
            }
            dialog.setOnCancelListener { returnToDeck() }
            val primary = if(images) requireNotNull(dialog.window?.decorView?.findViewWithTag<Button>("send_image_command")) else dialog.getButton(-1)
            primary.text=if(images) "ส่งไปสร้างภาพ" else "คัดลอกคำสั่ง Flow"
            primary.setOnClickListener {
                if(!images) {
                    if(problems.isNotEmpty() || flowSpec==null) { productionCheckMenu(story); return@setOnClickListener }
                    val value=runCatching { ShortFlowPrompt.build(flowSpec,flowCamera) }.getOrElse { error ->
                        if(error.message?.contains("คำบรรยายการกระทำ ตำแหน่ง หรือเสียงยังมีภาษาไทย")==true && sceneForFlow!=null) offerFlowTranslation(story,sceneForFlow,flowSpec,flowCamera,false)
                        else notice(error.message ?: "ตรวจคำสั่ง Flow ก่อนคัดลอก")
                        return@setOnClickListener
                    }
                    copyCommand(value)
                    return@setOnClickListener
                }
                if(problems.isNotEmpty()) { productionCheckMenu(story); return@setOnClickListener }
                if(!imageAiUnlocked(story)) { notice("คำสั่ง Hybrid ยังไม่ผ่านครบ กรุณาประมวลผลก่อนส่งภาพ"); return@setOnClickListener }
                val refs=task.references.map { person -> referenceId(person.getString("master")) to masterFor(person) }
                if(refs.isEmpty()) { notice("ไม่มีตัวละครหรือ MASTER ที่ระบุในรายการนี้"); return@setOnClickListener }
                val missing=task.references.zip(refs).filter { !it.second.second.isFile }.map { (person,ref) -> "${person.optString("name")} • ${ref.first}" }
                if(missing.isNotEmpty()) { notice("ไม่พบ MASTER ของตัวละครต่อไปนี้ กรุณาตรวจหรือเพิ่มภาพก่อนสร้าง:\n"+missing.joinToString("\n")); return@setOnClickListener }
                if(refs.map { it.first.lowercase() }.distinct().size != refs.size) { notice("รหัส MASTER ซ้ำกัน กรุณาตรวจตัวละครก่อนสร้างภาพ"); return@setOnClickListener }
                val hashes=runCatching { refs.map { MasterLibrary.digest(it.second.readBytes()) } }.getOrElse { notice("อ่าน MASTER ไม่ได้ กรุณาตรวจไฟล์ภาพ"); return@setOnClickListener }
                if(hashes.distinct().size != hashes.size) { notice("MASTER ของตัวละครต่างคนเป็นไฟล์ภาพเดียวกัน กรุณาตรวจและเปลี่ยนภาพก่อนสร้าง"); return@setOnClickListener }
                val labels=task.references.associate { referenceId(it.getString("master")) to it.getString("name") }.toMutableMap()
                val scene=rows(story).firstOrNull { key(it)==task.id }
                val all=rows(story); val sceneIndex=if(scene==null) -1 else all.indexOfFirst { key(it)==task.id }
                val previous=if(scene==null || sceneIndex<0 || scene.optString("location").isBlank()) null else all.take(sceneIndex).firstOrNull {
                    it.optString("location").trim().equals(scene.optString("location").trim(),true) && sceneFrameApproved(it)
                }
                val context=previous?.let { prior ->
                    val id=key(prior); labels[id]="ภาพสถานที่ที่ผู้ใช้ตรวจแล้ว • ใช้ดูสถานที่และสิ่งของเท่านั้น"; listOf(id to image(prior))
                }.orEmpty()
                // A reviewed single-character frame may serve as a clothing reference only.
                // Never infer that an arbitrary group frame or unreviewed output matches an outfit.
                val wardrobeFrames=if (scene == null) all else all.take(sceneIndex)
                val candidates=wardrobeFrames.mapNotNull { prior ->
                    val people=FlowReferencePrompt.people(prior)
                    val person=people.singleOrNull() ?: return@mapNotNull null
                    OutfitReferencePolicy.Candidate(key(prior),referenceId(person.optString("master")),prior.optString("story_day"),person.optString("outfit"),sceneFrameApproved(prior),people.size)
                }
                val outfitRefs=task.references.mapNotNull { person ->
                    val anchor=scene ?: all.firstOrNull { row -> FlowReferencePrompt.people(row).any { it === person } }
                    val day=anchor?.optString("story_day").orEmpty()
                    val approved=castOutfit(person).attachment(project)
                    if(approved!=null) {
                        labels[approved.first]="ชุดที่ยืนยัน • "+person.optString("name")
                        return@mapNotNull Triple(approved.first,approved.second,person.optString("name"))
                    }
                    val candidate=OutfitReferencePolicy.choose(candidates,task.id,referenceId(person.optString("master")),day,person.optString("outfit")) ?: return@mapNotNull null
                    val prior=all.first { key(it)==candidate.sceneId }
                    val id="OUTFIT_${candidate.sceneId}_${referenceId(person.optString("master"))}"
                    labels[id]="ภาพชุดที่ตรวจแล้ว • ${person.optString("name")} • ${candidate.sceneId} • ตรวจว่ามองเห็นชุดครบ"
                    Triple(id,image(prior),person.optString("name"))
                }
                val selectedPiaOutfit=File(project,"presenter_outfit_reference.image")
                val piaPerson=task.references.firstOrNull { FlowCast.id(it)?.equals("support_%08x".format(1999999999),true)==true }
                val piaRef=if(piaPerson!=null && castOutfit(piaPerson).attachment(project)==null && selectedPiaOutfit.isFile && plan?.optString("channel")=="นายเปีย บ้านคลองขุด") {
                    val id="OUTFIT_PIA_SELECTED_${referenceId(piaPerson.getString("master"))}"
                    labels[id]="ชุดเริ่มต้นที่เลือก • ${piaPerson.optString("name")} • ติ๊กเฉพาะเมื่อชุดตรงกับฉากนี้"
                    listOf(id to selectedPiaOutfit)
                } else emptyList()
                previewImageReferences(preview,refs+context+outfitRefs.map { it.first to it.second }+piaRef,labels)
            }
            dialog.getButton(-3).text="แก้เฉพาะรายการนี้"
            dialog.getButton(-3).setOnClickListener {
                dialog.dismiss()
                val scene=rows(story).firstOrNull { key(it)==task.id }
                choiceMenu("แก้ ${task.id}",if(scene==null) listOf("เลือกตัวละครบนปก","แก้การจัดภาพปก","แก้ข้อความบนปก") else if(images) listOf("แก้ทิศทางภาพเฉพาะจุด","แก้บท / การกระทำ / ชุด / ตำแหน่ง / เสียง","เสนอขยายบทสั้น") else listOf("แก้ทิศทางวิดีโอเฉพาะจุด","แก้บท / การกระทำ / ชุด / ตำแหน่ง / เสียง","เลือกการเคลื่อนกล้อง","เสนอขยายบทสั้น")) { action ->
                    if(scene==null && action==0) {
                        val overall=task.id.startsWith("STORY_"); val scope=if(overall) "STORY" else "EP%02d".format(number)
                        val candidates=SimpleProductionCommands.coverCandidates(story,number,overall)
                        val chosen=task.references.map { referenceId(it.getString("master")) }.toMutableSet()
                        val list=LinearLayout(this).apply { orientation=1; setPadding(dp(12),dp(8),dp(12),dp(8)) }
                        list.addView(TextView(this).apply { text="เลือกตัวละครสำคัญจาก${if(overall) "ทั้งเรื่อง" else "ทุกฉากในตอน"} • แนะนำสูงสุด 4 ตัวละคร (MASTER + ภาพครอปใบหน้า รวมไม่เกิน 9 ภาพ) • แตะภาพเพื่อขยาย" })
                        var coverRow: LinearLayout?=null
                        candidates.forEachIndexed { index, person ->
                            if(index%2==0) { coverRow=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }; list.addView(coverRow) }
                            val id=referenceId(person.getString("master")); val file=masterFor(person)
                            val card=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(4),dp(6),dp(4),dp(6)); layoutParams=LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f) }
                            coverRow?.addView(card)
                            val box=android.widget.CheckBox(this).apply { text="${person.optString("name")}\n$id"+(if(file.isFile) "" else "\nไม่พบ MASTER"); isChecked=id in chosen; isEnabled=file.isFile }
                            if(file.isFile) card.addView(ImageView(this).apply { setImageBitmap(castingThumbnail(file)); adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(140)); contentDescription=box.text; setOnClickListener { fullImage(file,box.text.toString()) } })
                            card.addView(box)
                            box.setOnCheckedChangeListener { _,checked -> if(checked) chosen.add(id) else chosen.remove(id) }
                        }
                        val picker=AlertDialog.Builder(this).setTitle("เลือกตัวละครบนปก").setView(ScrollView(this).apply { addView(list) }).setPositiveButton("บันทึก",null).setNegativeButton("ยกเลิก",null).showNavigationDirector()
                        picker.getButton(-1).setOnClickListener {
                            if(story.has("visible_cast_count") && chosen.size<2) notice("กรุณาเลือกตัวละครสำคัญจากบทอย่างน้อย 2 คนสำหรับปกภาพยนตร์")
                            else if(chosen.isEmpty() || chosen.size>4) notice("กรุณาเลือกตัวละครบนปก 1–4 คน เพื่อเก็บ MASTER ต้นฉบับและภาพครอปใบหน้าของทุกคนไว้ครบ โดยไม่ต้องสร้างเรื่องใหม่")
                            else if(candidates.filter { referenceId(it.getString("master")) in chosen }.any { !masterFor(it).isFile }) notice("ภาพ MASTER บางตัวหาย กรุณาเลือกใหม่")
                            else { prefs.edit().putStringSet("cover_cast_${project.name}_$scope",chosen.toSet()).apply(); picker.dismiss(); notice("บันทึกรายการปกแล้ว • เปิดปกอีกครั้งเพื่อตรวจและส่ง") }
                        }
                    }
                    else if(scene==null && action==2) editProductionCover(story)
                    else if(scene!=null && (images && action==2 || !images && action==3)) polishSceneSpeech(scene)
                    else if(action==2 && scene!=null && !images) {
                        val modes=listOf("อัตโนมัติตามซีน","ซูมเข้าอย่างช้า ๆ","แพนกล้อง","เคลื่อนตามการกระทำ","กล้องนิ่ง")
                        val keys=listOf("","push_in","pan","track","locked")
                        choiceMenu("เลือกกล้อง • ${task.id}",modes) { selected ->
                            scene.put("camera_movement",keys[selected]); saveStory(); render()
                            notice("บันทึกการเคลื่อนกล้องแล้ว • เปิดซีนเดิมเพื่อคัดลอกคำสั่งใหม่")
                        }
                    } else if(action==1 && scene!=null) { editScene(scene) }
                    else {
                        val target=scene ?: if(task.id.startsWith("STORY_")) story else story.getJSONArray("episodes").let { eps -> (0 until eps.length()).map { eps.getJSONObject(it) }.first { it.getInt("ep")==number } }
                        val field=if(scene==null) "production_note_${task.id}" else if(images) "production_image_note" else "production_video_note"
                        val input=EditText(this).apply { hint="ระบุส่วนที่ต้องแก้ โดยคงตัวละคร ชุดและบทเดิม"; setText(target.optString(field)) }
                        AlertDialog.Builder(this).setTitle("แก้เฉพาะ ${task.id}").setView(input).setPositiveButton("บันทึก") { _,_ ->
                            target.put(field,input.text.toString().trim())
                            if(scene!=null) { scene.put("user_review","needs_revision"); scene.remove("flow_image_revision") }
                            saveStory(); render(); notice("บันทึกแล้ว • รายการอื่นและชุดประจำวันคงเดิม • เปิดรหัสเดิมหรือส่งออกใหม่ได้")
                        }.setNegativeButton("ปิด",null).showNavigationDirector()
                    }
                }
            }
        }
        if(images) {
            val backToGroups = takeMenuBack()
            openItem(if(start < 0) 0 else start) {
                if(backToGroups != null) backToGroups.invoke()
                else productionTaskDeck(story,number,true)
            }
            return
        }
        choiceMenu(
            "EP.$number • เลือก${if(images) "รูป" else "คำสั่ง Flow"} ในชุด" +
                " • ทำแล้ว $completedCount/${tasks.size}",
            options,
            imageDone = { index -> tasks[index-1].id in doneIds() },
            doneLabel = if(images) "สร้างรูป" else "คำสั่ง Flow",
            toggleImageDone = { index ->
                val id = tasks[index-1].id
                val updated = doneIds().toMutableSet()
                if(!updated.add(id)) updated.remove(id)
                val saved = prefs.edit().putStringSet(doneKey,updated).commit()
                if(!saved) notice("บันทึกสถานะไม่สำเร็จ กรุณาลองใหม่")
                productionTaskDeck(story,number,images,queueIds)
            }
        ) { selected ->
            if(selected==0 && start<0) { notice("ทำครบทุกซีนแล้ว"); return@choiceMenu }
            openItem(if(selected==0) start else selected-1, takeMenuBack())
        }
    }
    private fun showCommandCards(cards: List<SceneCommandCards.Card>, number: Int, kind: Int) {
        require(cards.isNotEmpty())
        var index=0
        val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(12),dp(8),dp(12),dp(8)) }
        val picker=Spinner(this).apply { adapter=ArrayAdapter(this@StudioActivity,android.R.layout.simple_spinner_dropdown_item,cards.map { it.title }); panel.addView(this) }
        panel.addView(TextView(this).apply { text=if(kind==0) "แนบ MASTER ตามรายชื่อ • สร้างทีละภาพใน Gemini" else "แม่แบบ Flow • แนบภาพซีนที่ตรวจแล้ว ตรวจผู้พูดและตำแหน่งก่อนใช้ • เสียงสร้างจากคำสั่งใน Flow"; textSize=DirectorUiMetrics.STATUS })
        val code=TextView(this).apply { textSize=DirectorUiMetrics.DESCRIPTION; setTextIsSelectable(true); setPadding(dp(8),dp(8),dp(8),dp(8)) }
        panel.addView(ScrollView(this).apply { addView(code) },LinearLayout.LayoutParams(-1,(resources.displayMetrics.heightPixels*0.38).toInt()))
        val nav=LinearLayout(this).apply { orientation=0; panel.addView(this) }
        fun show(n: Int) { index=n.coerceIn(cards.indices); code.text=cards[index].command; if(picker.selectedItemPosition!=index) picker.setSelection(index) }
        listOf("ก่อนหน้า" to -1,"ถัดไป" to 1).forEach { (label,step) -> nav.addView(android.widget.Button(this).apply { text=label; setOnClickListener { show(index+step) } },LinearLayout.LayoutParams(0,-2,1f)) }
        picker.onItemSelectedListener=object: android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?,view: android.view.View?,position: Int,id: Long) { show(position) }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }
        val dialog=AlertDialog.Builder(this).setTitle("EP.$number • ${if(kind==0) "คำสั่งภาพ" else "คำสั่งวิดีโอ"}").setView(panel)
            .setPositiveButton("คัดลอกชุดนี้",null).setNeutralButton("บันทึกทั้ง EP") { _,_ -> prefs.edit().putString("pending_flow_code",SceneCommandCards.join(cards)).apply(); flowCodePicker.launch("EP%02d_%s.txt".format(number,if(kind==0) "IMAGES" else "VIDEOS")) }
            .setNegativeButton("ปิด",null).showNavigationDirector()
        dialog.getButton(-1).setOnClickListener { copyCommand(cards[index].command) }
        show(0)
    }
    private fun showFlowScenes(title: String, code: String, filename: String): AlertDialog {
        // Only the generated episode format is split; other Flow documents remain unchanged.
        val separator = Regex("\\n\\s*-{20}\\s*\\n")
        val scenes = separator.split(code.trim()).filter { it.isNotBlank() }
        if (scenes.size < 2 || scenes.any { !it.trimStart().startsWith("ฉาก ") }) {
            return showFlowCode(title, code, filename)
        }
        val key = "flow_scene_index_${project.name}_$filename"
        var index = prefs.getInt(key, 0).coerceIn(0, scenes.lastIndex)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(14), dp(12), dp(10))
            background = backdrop(Color.rgb(29,35,77), Color.rgb(24,31,66), Color.rgb(95,74,147))
        }
        val heading = TextView(this).apply {
            text = "📋 คำสั่งงานเดิม (ไม่ใช้ API)"
            textSize = DirectorUiMetrics.MENU; setTypeface(null, Typeface.BOLD); setTextColor(gold)
            setPadding(dp(6), 0, dp(6), dp(5))
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        }
        panel.addView(heading)
        fun metadataRow(): TextView = TextView(this).apply {
            textSize = DirectorUiMetrics.DESCRIPTION; setTextColor(ice)
            setPadding(dp(6), dp(2), dp(6), dp(2))
            maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
        }.also { panel.addView(it) }
        val storyRow = metadataRow()
        val categoryRow = metadataRow()
        val episodeRow = metadataRow()
        val sceneRow = metadataRow()
        val prompt = TextView(this).apply {
            textSize = DirectorUiMetrics.DESCRIPTION; typeface = Typeface.MONOSPACE; setTextColor(ice)
            setTextIsSelectable(true); setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(navy)
        }
        val scroll = ScrollView(this).apply { addView(prompt) }
        panel.addView(scroll, LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels * 0.43f).toInt()))
        val navigation = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val previous = Button(this).apply { text = "◀ ก่อนหน้า"; isAllCaps = false; setTextColor(Color.WHITE); backgroundTintList = ColorStateList.valueOf(Color.rgb(110,83,181)) }
        val next = Button(this).apply { text = "ถัดไป ▶"; isAllCaps = false; setTextColor(Color.WHITE); backgroundTintList = ColorStateList.valueOf(Color.rgb(35,147,210)) }
        navigation.addView(previous, LinearLayout.LayoutParams(0, dp(54), 1f))
        navigation.addView(next, LinearLayout.LayoutParams(0, dp(54), 1f))
        panel.addView(navigation)
        val copy = Button(this).apply {
            text = "📋 คัดลอกคำสั่ง"; textSize = DirectorUiMetrics.MENU; isAllCaps = false
            setTypeface(null, Typeface.BOLD); setTextColor(Color.rgb(20, 30, 50))
            backgroundTintList = null
            background = backdrop(Color.rgb(255, 210, 93), Color.rgb(224, 157, 45))
        }
        panel.addView(copy, LinearLayout.LayoutParams(-1, dp(54)))
        // Resolve episode metadata from the currently opened story, never invent titles.
        val episodeNumber = Regex("EP[._-]?(\\d+)", RegexOption.IGNORE_CASE)
            .find(filename)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: Regex("EP\\.?(\\d+)", RegexOption.IGNORE_CASE)
                .find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val storyTitle = plan?.optString("title").orEmpty().trim()
        val episodeTitle = plan?.optJSONArray("episodes")?.let { episodes ->
            (0 until episodes.length()).mapNotNull { episodes.optJSONObject(it) }
                .firstOrNull { it.optInt("ep") == episodeNumber }
                ?.optString("title").orEmpty().trim()
        }.orEmpty()
        fun refresh() {
            val episodeLabel = episodeNumber?.let { "ตอนที่ $it" } ?: title
            storyRow.text = "เรื่อง: ${storyTitle.ifBlank { "ยังไม่ระบุชื่อเรื่อง" }}"
            categoryRow.text = "หมวดหมู่: ${DisplayText.category(plan?.optString("category").orEmpty()).ifBlank { "ยังไม่ระบุหมวดหมู่" }}"
            episodeRow.text = "$episodeLabel • ${episodeTitle.ifBlank { "ยังไม่ระบุชื่อตอน" }}"
            sceneRow.text = "ฉากที่ ${index + 1} / ${scenes.size}"
            copy.text = "📋 คัดลอกคำสั่ง"
            prompt.text = scenes[index].trim()
            previous.isEnabled = index > 0
            next.isEnabled = index < scenes.lastIndex
            scroll.scrollTo(0, 0)
            prefs.edit().putInt(key, index).apply()
        }
        previous.setOnClickListener { if (index > 0) { index--; refresh() } }
        next.setOnClickListener { if (index < scenes.lastIndex) { index++; refresh() } }
        copy.setOnClickListener { copyCommand(scenes[index].trim()) }
        val dialog = AlertDialog.Builder(this).setView(panel)
            .setNeutralButton("บันทึกทั้งตอน") { _, _ ->
                prefs.edit().putString("pending_flow_code", code).apply()
                flowCodePicker.launch(filename)
            }
            .setNegativeButton("ปิด",null).showNavigationDirector()
        refresh()
        dialog.window?.setLayout(resources.displayMetrics.widthPixels - dp(24), -2)
        return dialog
    }

    // One prompt at a time: copy without dismissing, then move to the next scene.
    // Never concatenate the eight AI prompts into a single copy payload.
    // Match the original Flow scene viewer: heading, previous/next and a large
    // per-scene copy button. Never copy or export multiple AI scenes together.
    private fun showFlowAiPager(ep: Int, scenes: List<JSONObject>, start: Int) {
        if(scenes.isEmpty()) { notice("ไม่มีฉากใน EP.$ep"); return }
        val openedProject=project.name
        val openedStory=plan
        val savedIndexKey="flow_ai_scene_index_${project.name}_EP$ep"
        val legacyKey="flow_ai_v2_scene_index_${project.name}_EP$ep"
        if (prefs.contains(legacyKey)) {
            val edit=prefs.edit()
            if (!prefs.contains(savedIndexKey)) edit.putInt(savedIndexKey,prefs.getInt(legacyKey,start))
            edit.remove(legacyKey).apply()
        }
        var index=prefs.getInt(savedIndexKey,start).coerceIn(0,scenes.lastIndex)
        val panel=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(12),dp(14),dp(12),dp(10))
            background=backdrop(Color.rgb(29,35,77),Color.rgb(24,31,66),Color.rgb(95,74,147))
        }
        val heading=TextView(this).apply {
            text="✨ Flow AI"
            textSize=DirectorUiMetrics.MENU
            setTypeface(null,Typeface.BOLD)
            setTextColor(gold)
            setPadding(dp(6),0,dp(6),dp(5))
            maxLines=1
            ellipsize=android.text.TextUtils.TruncateAt.END
        }
        panel.addView(heading)
        fun metadataRow(label: String): TextView {
            return TextView(this).apply {
                textSize=DirectorUiMetrics.DESCRIPTION
                setTextColor(ice)
                setPadding(dp(6),dp(2),dp(6),dp(2))
                maxLines=2
                ellipsize=android.text.TextUtils.TruncateAt.END
                contentDescription=label
            }.also { panel.addView(it) }
        }
        val storyRow=metadataRow("ชื่อเรื่อง")
        val categoryRow=metadataRow("หมวดหมู่")
        val episodeRow=metadataRow("ตอน")
        val sceneRow=metadataRow("ฉาก")
        val prompt=TextView(this).apply {
            textSize=DirectorUiMetrics.DESCRIPTION
            typeface=Typeface.MONOSPACE
            setTextColor(ice)
            setTextIsSelectable(true)
            setPadding(dp(12),dp(12),dp(12),dp(12))
            setBackgroundColor(navy)
        }
        val scroll=ScrollView(this).apply { addView(prompt) }
        panel.addView(scroll,LinearLayout.LayoutParams(-1,dp(220)))
        val navigation=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        val previous=Button(this).apply { text="◀ ก่อนหน้า"; isAllCaps=false; setTextColor(Color.WHITE); backgroundTintList=ColorStateList.valueOf(Color.rgb(110,83,181)) }
        val next=Button(this).apply { text="ถัดไป ▶"; isAllCaps=false; setTextColor(Color.WHITE); backgroundTintList=ColorStateList.valueOf(Color.rgb(35,147,210)) }
        navigation.addView(previous,LinearLayout.LayoutParams(0,dp(54),1f))
        navigation.addView(next,LinearLayout.LayoutParams(0,dp(54),1f))
        panel.addView(navigation)
        val copy=Button(this).apply {
            textSize=DirectorUiMetrics.MENU
            isAllCaps=false
            setTypeface(null,Typeface.BOLD)
            setTextColor(Color.rgb(20,30,50))
            backgroundTintList=null
            background=backdrop(Color.rgb(255,210,93),Color.rgb(224,157,45))
        }
        panel.addView(copy,LinearLayout.LayoutParams(-1,dp(54)))
        val bridgeStatus=TextView(this).apply { setTextColor(gold); textSize=DirectorUiMetrics.DESCRIPTION }
        panel.addView(bridgeStatus)
        fun bridgeButton(label:String,height:Int=48,work:()->Unit) {
            panel.addView(Button(this).apply {
                text=label; isAllCaps=false; setTextColor(gold)
                setSingleLine(false); maxLines=Int.MAX_VALUE; ellipsize=null
                textSize=DirectorUiMetrics.DESCRIPTION; minimumHeight=dp(height)
                setPadding(dp(8),dp(8),dp(8),dp(8))
                backgroundTintList=ColorStateList.valueOf(Color.rgb(12,29,54))
                setOnClickListener { work() }
            },LinearLayout.LayoutParams(-1,-2))
        }
        fun approvedFrame(scene:JSONObject):File {
            require(image(scene).isFile) { "นำเข้าภาพเริ่มต้นของฉากนี้ก่อน" }
            require(sceneFrameApproved(scene)) { "ตรวจสอบและยืนยัน MASTER ของภาพฉากนี้ก่อน" }
            require(FlowScenePrompt.issues(flowSpec(scene)).isEmpty()) { "ตรวจสอบคำสั่ง Flow ของฉากนี้ก่อน" }
            return image(scene)
        }
        val storyTitle=plan?.optString("title").orEmpty().trim().ifBlank { "ยังไม่ระบุชื่อเรื่อง" }
        val category=DisplayText.category(plan?.optString("category").orEmpty()).ifBlank { "ยังไม่ระบุหมวดหมู่" }
        val episodeTitle=plan?.optJSONArray("episodes")?.let { episodes ->
            (0 until episodes.length()).mapNotNull { episodes.optJSONObject(it) }
                .firstOrNull { it.optInt("ep")==ep }
                ?.optString("title").orEmpty().trim()
        }.orEmpty()
        var currentCommand: String?=null
        fun bridgeAction(send:Boolean) {
            runCatching {
                check(project.name==openedProject && plan===openedStory) { "โปรเจกต์เปลี่ยนแล้ว กรุณาเปิดฉากใหม่" }
                val scene=scenes[index]
                val command=checkNotNull(currentCommand) { "ยังไม่มีคำสั่ง Flow ที่ตรวจสอบแล้ว" }
                val original=ShortFlowPrompt.build(flowSpec(scene),"Slow gentle pan.")
                val record=runCatching { readProductionPrompt(flowApiFile(scene)) }.getOrNull()
                check(validFlowPrompt(record,promptHash(original),key(scene)) && flowEnhancedCommand(scene,original)==command) {
                    "คำสั่ง Flow เปลี่ยนแล้ว กรุณาเปิดฉากใหม่"
                }
                val bridge=SmartFlowBridge(this)
                val prepared=bridge.prepare(approvedFrame(scene),key(scene),command)
                if(send) {
                    check(copyCommand(command,false)) { "คัดลอกคำสั่งไม่สำเร็จ" }
                    bridge.send(prepared)
                } else { bridge.save(prepared); notice("บันทึกภาพฉากนี้แล้ว") }
            }.onFailure { notice(it.message ?: "เตรียมฉากไม่สำเร็จ") }
        }
        val bridgePreview=ImageView(this).apply {
            scaleType=ImageView.ScaleType.FIT_CENTER
            contentDescription="ภาพตัวอย่างฉาก"
            visibility=android.view.View.GONE
        }
        panel.addView(bridgePreview,LinearLayout.LayoutParams(-1,dp(160)))
        var pagerDialog:AlertDialog?=null
        var refreshFrame:()->Unit={}
        fun currentPager():Boolean =
            !isDestroyed && pagerDialog?.isShowing==true && project.name==openedProject && plan===openedStory
        fun currentScene(scene:JSONObject):Boolean = currentPager() && scenes[index]===scene
        bridgeButton("📥 นำเข้าภาพฉากนี้",56) {
            val scene=scenes[index]
            if(!currentScene(scene)) { notice("โปรเจกต์เปลี่ยนแล้ว กรุณาเปิดฉากใหม่"); return@bridgeButton }
            if(image(scene).exists()) { notice("ฉากนี้มีภาพแล้ว • ใช้เมนูภาพฉากหากต้องการเปลี่ยนภาพ"); return@bridgeButton }
            if(importing || pendingBridgeFrameImport!=null || pendingBridgeBatchImport!=null) { notice("กำลังนำเข้าภาพ กรุณารอ"); return@bridgeButton }
            pendingBridgeFrameImport=BridgeFrameImport(scene,image(scene),{ currentScene(scene) },{ refreshFrame() })
            runCatching { bridgeFramePicker.launch(arrayOf("image/*")) }.onFailure {
                pendingBridgeFrameImport=null
                notice("เปิดตัวเลือกภาพไม่ได้")
            }
        }
        bridgeButton("📥 นำเข้าภาพหลายฉาก",56) {
            if(!currentPager()) { notice("โปรเจกต์เปลี่ยนแล้ว กรุณาเปิดฉากใหม่"); return@bridgeButton }
            if(importing || pendingBridgeFrameImport!=null || pendingBridgeBatchImport!=null) { notice("กำลังนำเข้าภาพ กรุณารอ"); return@bridgeButton }
            val targets=scenes.filter { !image(it).exists() }.map { BridgeFrameTarget(it,image(it)) }
            if(targets.isEmpty()) { notice("ทุกฉากในตอนนี้มีภาพแล้ว"); return@bridgeButton }
            pendingBridgeBatchImport=BridgeBatchImport(targets,{ currentPager() },{ refreshFrame() })
            runCatching { bridgeBatchPicker.launch(arrayOf("image/*")) }.onFailure {
                pendingBridgeBatchImport=null
                notice("เปิดตัวเลือกภาพไม่ได้")
            }
        }
        bridgeButton("ตรวจภาพเทียบ MASTER",56) {
            val scene=scenes[index]
            if(!currentScene(scene)) { notice("โปรเจกต์เปลี่ยนแล้ว กรุณาเปิดฉากใหม่"); return@bridgeButton }
            if(!image(scene).isFile) { notice("นำเข้าภาพเริ่มต้นของฉากนี้ก่อน"); return@bridgeButton }
            compareScene(scene) { if(currentScene(scene)) refreshFrame() }
        }
        bridgeButton("🎬 ส่งภาพและคำสั่งไป Flow") { bridgeAction(true) }
        bridgeButton("🖼 บันทึกภาพลงเครื่อง") { bridgeAction(false) }
        bridgeButton("🔗 เปิด Google Flow") { runCatching { SmartFlowBridge(this).open() }.onFailure { notice(it.message ?: "เปิด Flow ไม่สำเร็จ") } }
        fun refresh() {
            val scene=scenes[index]
            val original=runCatching { ShortFlowPrompt.build(flowSpec(scene),"Slow gentle pan.") }.getOrNull()
            val record=runCatching { readProductionPrompt(flowApiFile(scene)) }.getOrNull()
            val valid=original!=null && validFlowPrompt(record, promptHash(original), key(scene))
            currentCommand=if(valid) flowEnhancedCommand(scene,original!!) else null
            storyRow.text="เรื่อง: $storyTitle"
            categoryRow.text="หมวดหมู่: $category"
            episodeRow.text="ตอนที่ $ep • ${episodeTitle.ifBlank { "ยังไม่ระบุชื่อตอน" }}"
            sceneRow.text="ฉากที่ ${index+1} / ${scenes.size}"
            prompt.text=currentCommand ?: "ฉากนี้ยังไม่มีผลการวิเคราะห์ AI ที่ตรวจสอบแล้ว\\nกรุณาเลือกวิเคราะห์คำสั่ง AI ก่อน"
            copy.text=if(currentCommand!=null) "📋 คัดลอกคำสั่ง Flow" else "✨ วิเคราะห์ฉากนี้"
            bridgeStatus.text=when { !image(scene).isFile -> "ภาพเริ่มต้นฉาก: ยังไม่มีภาพ"; !sceneFrameApproved(scene) -> "ภาพเริ่มต้นฉาก: รอตรวจ MASTER"; currentCommand==null -> "รอคำสั่ง Flow ที่ผ่านการตรวจสอบ"; else -> "มีภาพที่ยืนยันและคำสั่งแล้ว • ตรวจความพร้อมก่อนส่ง" }
            val framePreview=if(image(scene).isFile) previewBitmap(Uri.fromFile(image(scene))) else null
            // A null bitmap can still leave an empty BitmapDrawable; never reserve preview space without pixels.
            if(framePreview==null) bridgePreview.setImageDrawable(null) else bridgePreview.setImageBitmap(framePreview)
            bridgePreview.visibility=if(framePreview!=null) android.view.View.VISIBLE else android.view.View.GONE
            copy.isEnabled=true
            previous.isEnabled=index>0
            next.isEnabled=index<scenes.lastIndex
            scroll.scrollTo(0,0)
            prefs.edit().putInt(savedIndexKey,index).apply()
        }
        previous.setOnClickListener { if(index>0) { index--; refresh() } }
        next.setOnClickListener { if(index<scenes.lastIndex) { index++; refresh() } }
        copy.setOnClickListener {
            val command=currentCommand
            if(command!=null) copyCommand(command) else startFlowAiBatch(listOf(scenes[index]),onComplete={ refresh() })
        }
        val backToEpisodes = pendingMenuBack
        pendingMenuBack = null
        val dialog=AlertDialog.Builder(this).setView(ScrollView(this).apply { addView(panel) })
            .setNeutralButton("บันทึกคำสั่งฉาก",null)
            .setNegativeButton(if(backToEpisodes != null) "◀ ย้อนกลับ" else "ปิด") { _,_ -> backToEpisodes?.invoke() }
            .showDirector()
        pagerDialog=dialog
        refreshFrame={ refresh() }
        if(backToEpisodes != null) dialog.setOnCancelListener { backToEpisodes.invoke() }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            currentCommand?.let { command ->
                prefs.edit().putString("pending_flow_code",command).apply()
                flowCodePicker.launch("FLOW_AI_EP${ep}_SCENE${index+1}.txt")
            } ?: notice("ฉากนี้ยังไม่มีคำสั่ง AI")
        }
        refresh()
        dialog.window?.setLayout(resources.displayMetrics.widthPixels-dp(24),(resources.displayMetrics.heightPixels*0.85f).toInt())
    }

    private fun imageCommandViewer(story: JSONObject, ep: Int, task: SimpleProductionCommands.Task,
        index: Int, count: Int, doneKey: String, taskIds: List<String>, navigate: (Int) -> Unit): AlertDialog {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(6))
            background = backdrop(Color.rgb(29,35,77), Color.rgb(24,31,66), Color.rgb(95,74,147))
        }
        val mode = "HYBRID"
        val files = task.references.count { masterFor(it).isFile }
        val heading = TextView(this).apply {
            text = "คำสั่งสร้างภาพ • $mode"
            textSize = DirectorUiMetrics.PRIMARY
            setTextColor(gold)
            setTypeface(null, Typeface.BOLD)
        }
        panel.addView(heading)
        panel.addView(TextView(this).apply {
            text = "${story.optString("title")}\n${if(task.title.startsWith("EP.")) task.title else "EP.$ep • ${task.title}"}\nลำดับภาพ ${index+1}/$count • MASTER $files/${task.references.size}"
            setTextColor(ice)
        })
        val scroll = ScrollView(this).apply {
            addView(TextView(this@StudioActivity).apply {
                text = task.command
                typeface = Typeface.MONOSPACE
                setTextIsSelectable(true)
                setTextColor(ice)
                setPadding(dp(10),dp(8),dp(10),dp(8))
                setBackgroundColor(navy)
            })
        }
        panel.addView(scroll, LinearLayout.LayoutParams(-1,0,1f))
        val nav = LinearLayout(this)
        fun action(label: String, enabled: Boolean, work: () -> Unit) {
            nav.addView(Button(this).apply {
                text = label
                isEnabled = enabled
                setOnClickListener { work() }
            }, LinearLayout.LayoutParams(0,-2,1f))
        }
        action("◀ ก่อนหน้า",index>0) { navigate(-1) }
        action("ถัดไป ▶",index<count-1) { navigate(1) }
        panel.addView(nav)
        val send = Button(this).apply {
            tag = "send_image_command"
            text = "ส่งไปสร้างภาพ"
            setTextColor(navy)
            backgroundTintList = null
            background = backdrop(Color.rgb(255,210,93),Color.rgb(224,157,45))
        }
        panel.addView(send)
        val completion = TextView(this).apply { setTextColor(ice) }
        val progress = ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply { max=count }
        val mark = Button(this)
        fun refreshCompletion() {
            val done=prefs.getStringSet(doneKey,emptySet()).orEmpty()
            val completed=taskIds.count { it in done }
            completion.text="สร้างภาพเสร็จแล้ว $completed/$count (${100.0*completed/count}%)"
            progress.progress=completed
            mark.text=if(task.id in done) "สร้างภาพเสร็จแล้ว • แตะเพื่อยกเลิก" else "บันทึกว่าสร้างเสร็จแล้ว"
        }
        panel.addView(completion)
        panel.addView(progress)
        panel.addView(mark)
        mark.setOnClickListener {
            val done=prefs.getStringSet(doneKey,emptySet()).orEmpty().toMutableSet()
            if(!done.add(task.id)) done.remove(task.id)
            if(!prefs.edit().putStringSet(doneKey,done).commit()) notice("บันทึกสถานะไม่สำเร็จ กรุณาลองใหม่")
            refreshCompletion()
        }
        refreshCompletion()
        panel.addView(Button(this).apply {
            text = "คัดลอกคำสั่งภาพ"
            setOnClickListener { copyCommand(task.command) }
        })
        val dialog = AlertDialog.Builder(this).setView(panel)
            .setNeutralButton("แก้เฉพาะรายการนี้",null)
            .setNegativeButton("ย้อนกลับ",null).showDirector()
        dialog.window?.setLayout(resources.displayMetrics.widthPixels-dp(24),(resources.displayMetrics.heightPixels*0.88f).toInt())
        return dialog
    }

    private fun showFlowCode(title: String, code: String, filename: String): AlertDialog {
        val text=TextView(this).apply {
            this.text=code; textSize=DirectorUiMetrics.DESCRIPTION; typeface=Typeface.MONOSPACE; setTextIsSelectable(true)
            setPadding(dp(16),dp(12),dp(16),dp(12)); setTextColor(ice); setBackgroundColor(navy)
        }
        // Bound only the scroll area, leaving dialog title and action buttons visible.
        val scroll=ScrollView(this).apply { addView(text) }
        val frame=FrameLayout(this).apply {
            addView(scroll,FrameLayout.LayoutParams(-1,-1))
            layoutParams=android.view.ViewGroup.LayoutParams(-1,(resources.displayMetrics.heightPixels*0.48f).toInt())
        }
        val builder=AlertDialog.Builder(this).setTitle(title)
            .setMessage(if(filename.endsWith("_IMAGE.txt")) "คำสั่งภาพรายการเดียวสำหรับ Gemini • แนบ MASTER ที่ตรงกับตัวละคร • หัวข้อและชื่อไฟล์ไม่ใช่ข้อความให้วาดลงซีน" else if(filename.matches(Regex("EP[0-9]+_IMAGES[.]txt"))) "แนบไฟล์นี้พร้อม MASTER ใน Gemini • มีสารบัญและรหัสภาพ • next = ถัดไป / แก้ภาพ <รหัส> = แก้เฉพาะจุด • ตรวจข้อความปกในภาพจริง" else if(filename.matches(Regex("EP[0-9]+_FLOW[.]txt"))) "รวมทุกซีนของ EP นี้ • คัดลอกทีละบล็อกไป Flow พร้อมภาพ PNG รหัสเดียวกัน • บทพูดและเสียงอยู่ในบล็อกเดียวแล้ว" else if(filename.contains("GEMINI_NEXT")) "คัดลอกทั้งหมดครั้งเดียวไป Gemini พร้อม MASTER ที่ระบุ • สร้างทีละภาพแล้วพิมพ์ next • ถ้าข้อความยาวเกินช่องแชต ให้บันทึกไฟล์แนบพร้อม MASTER แล้วสั่งให้อ่านไฟล์และเริ่มคิว • ต้องตรวจผลจริง ภาพไม่ได้สร้างในแอป" else if(filename.startsWith("AD_")) "ภาพและปก: คัดลอกไป Gemini พร้อมภาพอ้างอิง • XML: คัดลอกคำสั่งทีละฉากไป Flow หลังตรวจภาพ • แอปไม่ได้สร้างสื่อในขั้นตอนนี้" else if(filename=="FLOW_STORY_COMMAND.txt") "ส่งคำสั่ง + MASTER 3 ภาพให้ AI เขียนบท → รับ story.json → นำเข้าขั้นตอน 2 • แอปปลายทางอาจให้กดส่งอีกครั้ง" else "ไฟล์คำสั่งสำหรับใช้งานใน Flow • ยังไม่ได้สร้างภาพหรือวิดีโอ")
            .setView(frame)
            .setPositiveButton(if(filename=="FLOW_STORY_COMMAND.txt") "ส่งให้ AI" else if(filename.contains("GEMINI_NEXT")) "คัดลอกทั้งหมด" else "คัดลอก") { _,_ ->
                if(filename=="FLOW_STORY_COMMAND.txt") sendStoryPackage(code) else copyCommand(code)
            }
            .setNeutralButton("บันทึกไฟล์") { _,_ -> prefs.edit().putString("pending_flow_code",code).apply(); flowCodePicker.launch(filename) }
            .setNegativeButton("ปิด",null)
        val dialog=builder.showDirector()
        frame.layoutParams=frame.layoutParams.apply { height=(resources.displayMetrics.heightPixels*0.48f).toInt() }
        frame.requestLayout()
        return dialog
    }
    private fun wardrobeReviewStamp(story: JSONObject): String = ReviewFingerprints.wardrobe(rows(story))
    private fun wardrobeReviewStatus(story: JSONObject): String {
        val all=rows(story)
        val current=ReviewFingerprints.wardrobe(all)
        var saved=prefs.getString("wardrobe_review_${project.name}","").orEmpty()
        if(saved.isNotBlank() && saved==ReviewFingerprints.legacyWardrobe(all)) {
            prefs.edit().putString("wardrobe_review_${project.name}",current).apply()
            saved=current
        }
        val partial=prefs.getString("wardrobe_selected_stamp_${project.name}","").orEmpty()
        return HomeReviewState.wardrobeProgress(saved,partial,current,prefs.getBoolean("wardrobe_changed_${project.name}",false))
    }
    private fun confirmAllWardrobe(story: JSONObject) {
        val groups=rows(story).flatMap { scene -> FlowReferencePrompt.people(scene).map { p -> Triple(p.optString("name"),scene.optString("story_day"),p.optString("outfit")) } }.distinct()
        if(groups.isEmpty()) return notice("ยังไม่มีตัวละครในบทให้ตรวจชุด")
        val summary=groups.joinToString("\n\n") { "${it.first} • ${it.second.ifBlank { "ไม่ระบุวัน" }}\nชุด: ${it.third.ifBlank { "ยังไม่ระบุ" }}" }
        val before=wardrobeReviewStamp(story)
        val warnings=WardrobeReviewAudit.warnings(rows(story))
        val review=if(warnings.isEmpty()) "" else "\n\nจุดที่ควรตรวจ:\n"+warnings.take(20).joinToString("\n")
        AlertDialog.Builder(this).setTitle("ตรวจและยืนยันชุดทั้งหมดในบท")
            .setMessage(summary+review+"\n\nการยืนยันหมายถึงคุณตรวจชุดในบท ไม่ได้ตรวจภาพจริง")
            .setPositiveButton("ยืนยันชุดทั้งหมด") { _,_ ->
                if(plan!==story || wardrobeReviewStamp(story)!=before) notice("บทเปลี่ยนแล้ว กรุณาตรวจใหม่")
                else {
                    val ok=prefs.edit().putString("wardrobe_review_${project.name}",before).putString("wardrobe_selected_stamp_${project.name}",before).putBoolean("wardrobe_changed_${project.name}",false).commit()
                    render()
                    if(ok) showWardrobeNext("ยืนยันชุดทั้งหมดในบทแล้ว • กลับมาแก้ได้") else notice("ยืนยันสถานะไม่สำเร็จ กรุณาลองใหม่")
                }
            }.setNegativeButton("กลับ",null).showNavigationDirector()
    }
    private fun showWardrobeNext(message: String) {
        AlertDialog.Builder(this).setTitle("👕 ขั้นตอน 1 • ชุดตัวละคร").setMessage(message)
            .setPositiveButton("ไปตรวจสิ่งของ →") { _,_ -> plan?.let { reviewSceneProps(it) } ?: notice("ไม่พบเรื่อง") }
            .setNeutralButton("ตรวจและยืนยันชุดทั้งหมด") { _,_ -> plan?.let { confirmAllWardrobe(it) } ?: notice("ไม่พบเรื่อง") }
            .setNegativeButton("กลับหน้าแรก",null).showNavigationDirector()
    }
    private fun showPropsNext(message: String) {
        val current=plan ?: return notice("ไม่พบเรื่อง")
        val scenes=rows(current)
        val reviewed=scenes.count { propReviewStatus(it)=="ผู้ใช้ตรวจบทแล้ว" }
        val savedAt=prefs.getLong("flow_props_saved_at_${project.name}",0L)
        val savedTime=if(savedAt>0L) java.text.SimpleDateFormat("dd/MM/yyyy HH:mm",java.util.Locale("th","TH")).format(java.util.Date(savedAt)) else "ยังไม่มีเวลาบันทึก"
        AlertDialog.Builder(this).setTitle("🧰 ขั้นตอน 2 • สิ่งของในบท")
            .setMessage(message+"\n\nสถานะ: ยืนยันสิ่งของในบท $reviewed/${scenes.size} ฉาก\nบันทึกล่าสุด: $savedTime\nขั้นตอนถัดไป: เปิดคำสั่ง Flow")
            .setPositiveButton("ไปคำสั่ง Flow →") { _,_ -> commandCardsMenu() }
            .setNeutralButton("ตรวจฉากอื่น") { _,_ -> plan?.let { reviewSceneProps(it) } ?: notice("ไม่พบเรื่อง") }
            .setNegativeButton("กลับหน้าแรก",null).showNavigationDirector()
    }
    private fun castOutfit(person: JSONObject) =
        CastOutfit(referenceId(person.optString("master")), person.optString("outfit").trim())

    private fun castingPeople(story: JSONObject) = rows(story).flatMap { FlowReferencePrompt.people(it) }
        .filter { it.optString("master").isNotBlank() && it.optString("outfit").isNotBlank() }
        .distinctBy { castOutfit(it) }

    private fun castingStatus(story: JSONObject): String {
        val people = castingPeople(story)
        val actors = rows(story).flatMap { FlowReferencePrompt.people(it) }
            .distinctBy { referenceId(it.optString("master")).ifBlank { it.optString("name") } }
        val ready = actors.count { it.optString("master").isNotBlank() && masterFor(it).isFile }
        val approved = people.count { castOutfit(it).attachment(project)!=null }
        return "นักแสดง ${actors.size} คน\nMASTER พร้อม $ready/${actors.size}\nชุด ${people.size} รายการ • ยืนยันแล้ว $approved/${people.size}"
    }

    private fun appearanceKey(person: JSONObject): String =
        "appearance_lock_" + project.name + "_" + referenceId(person.optString("master")).lowercase(java.util.Locale.ROOT)

    private fun appearanceLock(person: JSONObject): CharacterAppearanceLock {
        val key = appearanceKey(person)
        return CharacterAppearanceLock(prefs.getBoolean(key+"_body",true),prefs.getBoolean(key+"_hair",true),prefs.getBoolean(key+"_wardrobe",true))
    }

    private fun appearanceGuide(people: List<JSONObject>): String =
        "\n\nCHARACTER APPEARANCE LOCKS:\n" + people.distinctBy { appearanceKey(it) }.joinToString("\n") { appearanceLock(it).instruction(it.optString("name")) }

    private fun appearanceLockMenu(story: JSONObject) {
        val people = rows(story).flatMap { FlowReferencePrompt.people(it) }
            .filter { it.optString("master").isNotBlank() }.distinctBy { appearanceKey(it) }
        if(people.isEmpty()) return notice("ยังไม่มีตัวละครที่ผูก MASTER")
        choiceMenu("ตั้งค่าล็อกตัวละคร",people.map { it.optString("name") }) { index ->
            val person = people[index]
            val key = appearanceKey(person)
            val lock = appearanceLock(person)
            val values = booleanArrayOf(lock.body,lock.hair,lock.wardrobe)
            AlertDialog.Builder(this).setTitle(person.optString("name")+" • ใบหน้า MASTER ล็อกเสมอ")
                .setMultiChoiceItems(arrayOf("ล็อกรูปร่าง","ล็อกทรงผมและหนวดเครา","ล็อกความต่อเนื่องของชุด"),values) { _,i,checked -> values[i]=checked }
                .setNegativeButton("ยกเลิก",null)
                .setPositiveButton("บันทึก") { _,_ ->
                    prefs.edit().putBoolean(key+"_body",values[0]).putBoolean(key+"_hair",values[1]).putBoolean(key+"_wardrobe",values[2]).apply()
                    appearanceLockMenu(story)
                }.showNavigationDirector()
        }
    }

    private fun characterTimelineMenu(story: JSONObject) {
        val beats = CharacterContinuity.beats(story)
        val issues = CharacterContinuity.issues(beats)
        val actors = beats.groupBy { it.master.ifBlank { it.actor } }
        choiceMenu("ตรวจความต่อเนื่องตัวละคร • พบ ${issues.size} รายการ",listOf("ตรวจความต่อเนื่องทั้งหมด")+actors.values.map { it.first().actor+" • "+it.size+" ฉาก" }) { selected ->
            if(selected==0) notice(if(issues.isEmpty()) "ไม่พบข้อสังเกตจากข้อมูลที่มี" else issues.joinToString("\n"))
            else notice(actors.values.elementAt(selected-1).joinToString("\n\n") { b ->
                listOf(b.scene+" • "+b.day+" "+b.time,b.location,b.outfit,"ต้นฉาก: "+b.state.ifBlank { "ยังไม่ระบุ" },"ท้ายฉาก: "+b.endState.ifBlank { "ยังไม่ระบุ" }).joinToString("\n")
            })
        }
    }

    private fun characterQualityReport(story: JSONObject): CharacterQualityGate.Report {
        val people = rows(story).flatMap { FlowReferencePrompt.people(it) }
        val actors = people.distinctBy { referenceId(it.optString("master")).ifBlank { it.optString("name") } }
        val outfits = castingPeople(story)
        val missingMasters = actors.filter { it.optString("master").isBlank() || !masterFor(it).isFile }
        val missingOutfits = outfits.filter { castOutfit(it).attachment(project)==null }
        val missingDescriptions = people.filter { it.optString("outfit").isBlank() }
        val continuity = CharacterContinuity.issues(CharacterContinuity.beats(story))
        val commands = runCatching { allImagePromptEntries(story) }
        val tasks = commands.getOrDefault(emptyList())
        val blockers = missingMasters.map { "MASTER: "+it.optString("name") } +
            missingDescriptions.map { "ยังไม่ระบุชุด: "+it.optString("name") }.distinct() +
            listOfNotNull(commands.exceptionOrNull()?.let { "ตรวจคำสั่งภาพไม่ได้: "+(it.message ?: "ข้อมูลไม่ครบ") })
        val warnings = missingOutfits.map { "รอยืนยันชุด: "+it.optString("name")+" • "+it.optString("outfit") } + continuity + WholeStoryQualityGate.warnings(story)
        return CharacterQualityGate.Report(listOf(
            CharacterQualityGate.Check("MASTER",actors.size-missingMasters.size,actors.size),
            CharacterQualityGate.Check("ภาพชุดที่ยืนยัน",outfits.size-missingOutfits.size,outfits.size),
            CharacterQualityGate.Check("รายละเอียดชุดรายฉาก",people.size-missingDescriptions.size,people.size),
            CharacterQualityGate.Check("คำสั่งภาพปกและฉาก",tasks.count { it.second.command.isNotBlank() },tasks.size)
        ),blockers,warnings)
    }

    private fun characterQualityMenu(story: JSONObject) {
        val report = characterQualityReport(story)
        choiceMenu("ตรวจความพร้อมการผลิต",listOf("ดูผลตรวจทั้งหมด","จัดการนักแสดงและชุด","ตรวจความต่อเนื่อง","ตรวจบทและคำสั่ง Flow")) { selected ->
            when(selected) {
                0 -> notice(report.summary())
                1 -> castOutfitMenu(story)
                2 -> characterTimelineMenu(story)
                else -> productionCheckMenu(story)
            }
        }
    }

    private fun characterStudioMenu(story: JSONObject) {
        val missing = rows(story).flatMap { FlowReferencePrompt.people(it) }
            .filter { it.optString("master").isBlank() || !masterFor(it).isFile }
            .map { it.optString("name") }.distinct()
        val title = "จัดการตัวละคร\n${castingStatus(story)}"
        choiceMenu(title,listOf("🎭 นักแสดงและเครื่องแต่งกาย","ตรวจและแก้ไขชุดในบท","ตรวจรายการ MASTER ที่ขาด","ตั้งค่าล็อกตัวละคร","ตรวจความต่อเนื่องของตัวละคร","ตรวจความพร้อมการผลิต")) { selected ->
            when(selected) {
                0 -> castOutfitMenu(story)
                1 -> wardrobeMenu(story)
                3 -> appearanceLockMenu(story)
                4 -> characterTimelineMenu(story)
                5 -> characterQualityMenu(story)
                else -> notice(if(missing.isEmpty()) "ไม่พบ MASTER ที่ขาดจากรายการในบท" else missing.joinToString("\n"))
            }
        }
    }

    private fun castOutfitMenu(story: JSONObject): AlertDialog {
        val folder = project
        val people = castingPeople(story)
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12),dp(8),dp(12),dp(8)) }
        val back = takeMenuBack()
        val dialog = AlertDialog.Builder(this).setTitle("นักแสดงและชุด\n${castingStatus(story)}")
            .setView(ScrollView(this).apply { addView(panel) })
            .setNegativeButton(if(back != null) "◀ ย้อนกลับ" else "ปิด") { _,_ -> back?.invoke() }.create()
        if(back != null) dialog.setOnCancelListener { back.invoke() }
        fun generate(items: List<JSONObject>) {
            if (project != folder || plan !== story) { notice("โครงการเปลี่ยน กรุณาเปิดรายการใหม่"); return }
            val masters = items.distinctBy { referenceId(it.optString("master")) }
            val refs = masters.map { referenceId(it.optString("master")) to masterFor(it) }
            if (refs.any { !it.second.isFile }) { notice("กรุณาเพิ่ม MASTER ของนักแสดงที่ขาดก่อนสร้างชุด"); return }
            val command = buildString {
                appendLine("Create a separate full-length wardrobe fitting photograph for EACH item below. One named actor in one outfit per image. No collage, captions or poster. Return each image separately. Show pockets, closures, cuffs, pattern, shoes and accessories clearly. Use each specified reference solely for identity.")
                items.forEachIndexed { index, person ->
                    val slot = refs.indexOfFirst { it.first == referenceId(person.optString("master")) } + 1
                    appendLine("Image ${index+1}: ${person.optString("name")} | identity reference image $slot | wardrobe: ${person.optString("outfit")}")
                }
            }
            shareImageCommand(command, refs, masters.associate { referenceId(it.optString("master")) to it.optString("name") }, wardrobeBatch=true)
        }
        val registered = FlowCast.definitions(story)
        val sceneActors = rows(story).flatMap { scene ->
            val actors = scene.optJSONArray("characters") ?: JSONArray()
            (0 until actors.length()).mapNotNull { actors.optJSONObject(it) }
        }
        val unresolved = (registered + sceneActors).distinctBy {
            it.optString("name").trim() + "|" + it.optString("master").trim()
        }.filter { actor ->
            actor.optString("name").isNotBlank() && people.none {
                it.optString("name") == actor.optString("name") &&
                    it.optString("master") == actor.optString("master")
            }
        }
        unresolved.forEach { actor ->
            panel.addView(TextView(this).apply {
                text = actor.optString("name") + " • " +
                    if (actor.optString("master").isBlank()) "ขาด MASTER" else "ยังไม่มีชุดที่ระบุในฉาก"
            })
        }
        val missing = people.filter { castOutfit(it).attachment(folder) == null }
        missing.chunked(9).forEachIndexed { index, batch ->
            panel.addView(Button(this).apply {
                text = if (missing.size <= 9) "สร้างภาพนักแสดงพร้อมชุด • ${batch.size} รายการ" else "สร้างภาพชุดที่ขาด • กลุ่ม ${index+1} (${batch.size} รายการ)"
                setOnClickListener { generate(batch) }
            })
        }
        people.forEach { person ->
            val outfit = castOutfit(person)
            val file = outfit.file(folder)
            val name = person.optString("name")
            panel.addView(TextView(this).apply { text = "$name • ${if (file.isFile) "ยืนยันชุดแล้ว" else "รอภาพชุด"}\n${outfit.outfit}" })
            val refs = LinearLayout(this)
            panel.addView(refs)
            listOf(masterFor(person), file).filter { it.isFile }.forEach { item ->
                refs.addView(ImageView(this).apply {
                    setImageBitmap(castingThumbnail(item)); contentDescription = if(item == file) "ชุดที่ยืนยัน" else "MASTER"
                    setOnClickListener { fullImage(item,name) }
                }, LinearLayout.LayoutParams(dp(96),dp(128)))
            }
            panel.addView(Button(this).apply { text="สร้างใหม่เฉพาะชุดนี้"; setOnClickListener { generate(listOf(person)) } })
            panel.addView(Button(this).apply { text="เลือกภาพและยืนยันชุด"; setOnClickListener {
                wardrobePreviewResult = picked@{ uri ->
                    if (project != folder || plan !== story) { notice("โครงการเปลี่ยน กรุณาเลือกใหม่"); return@picked }
                    val bitmap = previewBitmap(uri) ?: run { notice("อ่านภาพไม่ได้"); return@picked }
                    AlertDialog.Builder(this@StudioActivity).setTitle("ยืนยันชุดของ $name")
                        .setView(ImageView(this@StudioActivity).apply { setImageBitmap(bitmap); adjustViewBounds=true })
                        .setNegativeButton("กลับ",null).setPositiveButton("ยืนยันชุด") { _,_ ->
                            if(project == folder && plan === story) runCatching {
                                file.parentFile!!.mkdirs()
                                val tmp = File.createTempFile("outfit-", ".tmp", file.parentFile)
                                try {
                                    tmp.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) }
                                    android.system.Os.rename(tmp.path,file.path)
                                } finally { tmp.delete() }
                                dialog.dismiss(); pendingMenuBack = back; castOutfitMenu(story)
                            }.onFailure { notice("บันทึกภาพชุดไม่ได้") }
                        }.showNavigationDirector()
                }
                wardrobePreviewPicker.launch(arrayOf("image/*"))
            } })
        }
        dialog.show()
        return dialog
    }

    private fun wardrobeMenu(story: JSONObject) {
        choiceMenu("ขั้นตอน 1 • ตรวจชุดตัวละคร\nสถานะ: ${wardrobeReviewStatus(story)}",listOf("ดูและยืนยันชุดในบท\nตรวจชุดเดิมและยืนยันเมื่อถูกต้อง","ให้ AI เสนอชุดใหม่\nเลือกเฉพาะชุดที่ต้องการก่อนบันทึก","แก้ชุดเฉพาะฉาก\nปรับรายละเอียดในฉากที่ต้องการ","นักแสดงและชุด • สร้างภาพและยืนยัน")) { selected ->
            when(selected) { 3 -> castOutfitMenu(story); 0 -> confirmAllWardrobe(story); 1 -> choiceMenu("เลือกวิธีวิเคราะห์ชุด",listOf("วิเคราะห์ภาพ MASTER ด้วย Gemini • ส่งภาพไป Google","วิเคราะห์ภาพ MASTER ด้วย OpenAI API • อาจมีค่าบริการ","วิเคราะห์จากข้อความบทเท่านั้น • ไม่ส่งภาพ")) { mode -> suggestStoryWardrobe(story,mode) }; else -> productionCheckMenu(story) }
        }
    }
    private fun smartPreflightReview(story: JSONObject,number: Int) {
        val scenes=rows(story).filter { it.optInt("ep")==number }
        val propFields=listOf("props","backpack","bag","shoes","footwear","accessories")
        val keywords=listOf("กระเป๋า","เป้","รองเท้า","วิทยุ","โทรศัพท์","เครื่องมือ","เชือก","ไฟฉาย","อาวุธ",
            "backpack","bag","shoe","radio","phone","rope","flashlight","tool")
        val missing=mutableListOf<String>()
        val documented=mutableListOf<String>()
        val noEvidence=mutableListOf<String>()
        scenes.forEach { scene ->
            val description=listOf("action","start_state","end_state").joinToString(" ") { scene.optString(it) }
            val hasEvidence=keywords.any { description.contains(it,ignoreCase=true) }
            val fields=propFields.mapNotNull { field -> scene.optString(field).trim().takeIf { it.isNotBlank() }?.let { "$field: $it" } }
            val id=key(scene)
            when {
                fields.isNotEmpty() -> documented.add("• $id: "+fields.joinToString("; ").take(130))
                hasEvidence -> missing.add("• $id: บทกล่าวถึงสิ่งของ แต่ยังไม่มีรายละเอียดในช่องสิ่งของ")
                else -> noEvidence.add("• $id: ไม่พบหลักฐานสิ่งของจากข้อความบท (ยังไม่ได้ตรวจภาพ)")
            }
        }
        val summary="ตรวจจากข้อความบท EP.$number เท่านั้น ไม่ใช่การตรวจภาพจริง\\n\\n" +
            "มีข้อมูลสิ่งของ ${documented.size} ฉาก\\n" +
            "ควรเติมข้อมูล ${missing.size} ฉาก\\n" +
            "ไม่พบหลักฐานสิ่งของ ${noEvidence.size} ฉาก\\n\\n" +
            (documented+missing+noEvidence).joinToString("\\n").take(6500) +
            "\\n\\nระบบไม่ยืนยันแทนผู้ใช้ และไม่สรุปว่าฉากที่ไม่พบสิ่งของไม่มีอุปกรณ์จริง"
        AlertDialog.Builder(this).setTitle("ตรวจสิ่งของอัตโนมัติจากบท")
            .setMessage(summary)
            .setPositiveButton("ให้ AI ช่วยเสนอสิ่งของ") { _,_ -> suggestSceneObjects(story) }
            .setNeutralButton("ตรวจและยืนยันด้วยตนเอง") { _,_ -> reviewSceneProps(story) }
            .setNegativeButton("กลับ",null).showNavigationDirector()
    }
    private fun confirmEpisode(story: JSONObject,number: Int) {
        val episodeScenes=rows(story).filter { it.optInt("ep")==number }
        fun open() { productionTaskDeck(story,number,false) }
        fun check() {
            val pending=episodeScenes.filter { propReviewStatus(it)!="ผู้ใช้ตรวจบทแล้ว" }
            val wardrobe=wardrobeReviewStatus(story)
            if(!HomeReviewState.shouldWarn(wardrobe,pending.size)) { open(); return }
            val detail=pending.take(12).joinToString("\n") { scene ->
                "• ${key(scene)}: ${propReviewStatus(scene)}" +
                    if(scene.optString("props").isBlank()) " (ยังไม่ระบุสิ่งของ)" else " (มีข้อมูลสิ่งของในบท)"
            }
            val overflow=if(pending.size>12) "\nและอีก ${pending.size-12} ฉาก" else ""
            val summary="ชุดตัวละคร: $wardrobe\nสิ่งของ EP.$number: รอตรวจ ${pending.size}/${episodeScenes.size} ฉาก" +
                if(pending.isEmpty()) "" else "\n\nฉากที่ต้องตรวจ:\n$detail$overflow"
            AlertDialog.Builder(this).setTitle("ตรวจความพร้อมก่อนสร้างภาพและ Flow")
                .setMessage(summary+"\n\nข้อมูลบทและภาพจริงเป็นการตรวจคนละขั้นตอน การข้ามไม่ถือว่าอนุมัติข้อมูลหรือยืนยันภาพ")
                .setPositiveButton("ตรวจรายการที่ยังค้าง") { _,_ ->
                    val options=mutableListOf<String>()
                    if(wardrobe!="ยืนยันแล้ว") options.add("ตรวจชุดตัวละคร • $wardrobe")
                    if(pending.isNotEmpty()) options.add("ตรวจสิ่งของ • ${pending.size} ฉาก")
                    options.add("ตรวจสิ่งของอัตโนมัติจากบท • ไม่ยืนยันภาพจริง")
                    options.add("ตรวจสถานะอีกครั้ง")
                    choiceMenu("เลือกส่วนที่ต้องการตรวจ",options) { selected ->
                        when {
                            options[selected].startsWith("ตรวจชุด") -> wardrobeMenu(story)
                            options[selected].startsWith("ตรวจสิ่งของอัตโนมัติ") -> smartPreflightReview(story,number)
                            options[selected].startsWith("ตรวจสิ่งของ") -> reviewSceneProps(story)
                            else -> check()
                        }
                    }
                }
                .setNeutralButton("ดำเนินการต่อโดยยังไม่ยืนยัน") { _,_ ->
                    prefs.edit().putString("preflight_skipped_${project.name}_ep$number",
                        "wardrobe=$wardrobe;pending=${pending.joinToString(",") { key(it) }}").apply()
                    open()
                }
                .setNegativeButton("ยกเลิก",null).showNavigationDirector()
        }
        check()
    }
    private fun extraToolsMenu(current: JSONObject?) {
        val options=mutableListOf("📥 นำเข้าบทที่มีอยู่","⚙️ DIRECTOR X • ภาพและวิดีโอ","🧪 ทดสอบสร้างวิดีโอ","🧪 ศูนย์ทดสอบ API","🎭 แม่แบบและคลังตัวละคร")
        if(current!=null) options.add("📋 ข้อมูลโพสต์ Facebook / TikTok")
        if(current!=null && current.optString("clip_format")=="short") options.add("💬 ชื่อเรื่อง เรื่องย่อ และแคปชั่น")
        if(current!=null && prefs.getInt("last_image_deck_${project.name}",0)>0) options.add("↩ กลับรายการรูป / ซีนล่าสุด")
        if(File(project,"last_image_payload.json").isFile) options.add("🔁 ส่งคำสั่งและรูปอีกครั้ง")
        if(current!=null && current.optString("aspect_ratio","16:9")!="9:16") options.add("↔ สร้างสำเนาแนวตั้ง 9:16")
        choiceMenu("🧰 เครื่องมือเพิ่มเติม",options) { index ->
            when(options[index]) {
                "📥 นำเข้าบทที่มีอยู่" -> packagePicker.launch(arrayOf("*/*"))
                "⚙️ DIRECTOR X • ภาพและวิดีโอ" -> autoDirectorMenu()
                "🧪 ทดสอบสร้างวิดีโอ" -> flowTestMenu()
                "🧪 ศูนย์ทดสอบ API" -> startActivity(Intent(this@StudioActivity, ApiTestCenterActivity::class.java))
                "🎭 แม่แบบและคลังตัวละคร" -> choiceMenu("ตัวละคร",listOf("สร้างตัวละครจากแม่แบบ","คลังตัวละครใหม่","ตัวละครของเรื่องที่เปิด")) { when(it) { 0 -> bodyTemplateMenu(); 1 -> actorCatalogMenu(); else -> castMenu() } }
                "📋 ข้อมูลโพสต์ Facebook / TikTok" -> if(current!=null) postDetails(current)
                "💬 ชื่อเรื่อง เรื่องย่อ และแคปชั่น" -> if(current!=null) AlertDialog.Builder(this).setTitle("ข้อมูลและแคปชั่นคลิปสั้น").setMessage(ShortStoryDetails.text(current)).setPositiveButton("คัดลอกทั้งหมด") { _,_ -> copyCommand(ShortStoryDetails.text(current)) }.setNegativeButton("ปิด",null).showNavigationDirector()
                "↩ กลับรายการรูป / ซีนล่าสุด" -> if(!returnToImageList()) notice("ไม่พบ EP ที่เคยเปิดในเรื่องนี้")
                "🔁 ส่งคำสั่งและรูปอีกครั้ง" -> retryLastImage()
                "↔ สร้างสำเนาแนวตั้ง 9:16" -> landscapeCopyMenu()
            }
        }
    }
    private fun flowHome() {
        val current=plan
        val rawTitle=current?.optString("title").orEmpty().trim()
        val spec=if(current!=null) runCatching { GeminiStoryFiles.read(File(project,"gemini_job/spec.json")) }.getOrNull() else null
        val category=HomeStoryLabels.category(current?.optString("category").orEmpty(), spec?.optString("story_situation").orEmpty(), rawTitle)
        val title=HomeStoryLabels.title(category, rawTitle)
        val channel=current?.optString("channel")?.takeIf { it.isNotBlank() } ?: "เริ่มสร้างภาพยนตร์เรื่องแรก"
        val episodes=current?.optJSONArray("episodes")?.length() ?: 0
        val scenes=current?.let { rows(it) }.orEmpty()
        val reviewed=scenes.count { propReviewStatus(it)=="ผู้ใช้ตรวจบทแล้ว" }
        val approvedImages=scenes.count { sceneFrameApproved(it) }
        val scriptComplete=current!=null && scenes.isNotEmpty() && episodes>0 && scenes.all { it.optInt("ep")>0 && it.optInt("scene")>0 }
        // A story being open is not proof that video commands have been generated or reviewed.
        val wardrobe=current?.let { wardrobeReviewStatus(it) } ?: "รอสร้างบท"
        val job=File(project,"gemini_job/spec.json").isFile
        val goldLight=Color.rgb(255,194,76)
        val cyan=Color.rgb(59,214,246)
        val card=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(15),dp(10),dp(15),dp(10))
            background=backdrop(Color.rgb(28,20,56),navy,cyan)
        }
        card.addView(TextView(this).apply {
            text="🎬  ${if(scriptComplete) "มีบทพร้อมใช้งาน" else if(GeminiStoryService.running && GeminiStoryService.projectId==project.name) "กำลังทำงาน" else "พร้อมสร้างเรื่อง"}\n${HomeStoryLabels.channel(channel)}"
            textSize=DirectorUiMetrics.STATUS; setTextColor(goldLight); setTypeface(null,Typeface.BOLD)
            if(scriptComplete) text=android.text.SpannableString(text).apply { setSpan(android.text.style.ForegroundColorSpan(Color.rgb(105,225,165)),0,indexOf('\n'),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
            
        })
        HomeStoryLabels.rows(this,category,title).forEach { card.addView(it) }
        card.addView(TextView(this).apply {
            text=if(current==null) "เริ่มสร้างเรื่องใหม่ หรือเปิดเรื่องที่บันทึก" else "$episodes ตอน  •  ${scenes.size} ฉาก  •  ${current.optString("aspect_ratio","9:16")}  •  ${if(scriptComplete) "มีข้อมูลบท" else "ตรวจข้อมูลบท"}"
            textSize=DirectorUiMetrics.STATUS; setTextColor(ice)
        })
        val progress=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL
            setPadding(0,dp(6),0,dp(2))
        }
        val flowEpisodes = current?.optJSONArray("episodes")
        val expectedFlow = (0 until (flowEpisodes?.length() ?: 0)).map { index ->
            val episode = flowEpisodes?.optJSONObject(index)
            val ids = episode?.optJSONArray("scenes")
            (episode?.optInt("ep",0) ?: 0) to (0 until (ids?.length() ?: 0)).map { i ->
                ids?.optJSONObject(i)?.optInt("scene",0) ?: 0
            }
        }
        // The production Flow dashboard is Hybrid-only in this version. Preserve
        // valid legacy Kotlin exports, but never count a partial AI episode as ready.
        val flowReady = ProductionPipelinePlanner.homeFlowReadyCount(expectedFlow) { number, ids ->
            verifiedProductionFlow(number, ids, true, scenes) ||
                (!intelligentHybridEnabled() && verifiedFlowFile(number))
        }
        listOf(
            "ชุดตัวละคร" to (current!=null && wardrobe=="ยืนยันชุดในบทแล้ว"),
            "ภาพฉาก $approvedImages/${scenes.size}" to (scenes.isNotEmpty() && approvedImages==scenes.size),
            "Flow $flowReady/${expectedFlow.size} ตอน" to (expectedFlow.isNotEmpty() && flowReady==expectedFlow.size)
        ).forEachIndexed { index,item ->
            progress.addView(TextView(this).apply {
                text=(if(item.second) "✓ " else "○ ")+item.first
                textSize=DirectorUiMetrics.STATUS; gravity=Gravity.CENTER
                
                androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this,9,11,1,android.util.TypedValue.COMPLEX_UNIT_SP)
                setTextColor(if(item.second) Color.rgb(105,225,165) else goldLight)
            },LinearLayout.LayoutParams(0,dp(28),if(index==2) 1.2f else if(index==1) 1.1f else 0.9f))
        }
        card.addView(progress)
        card.addView(TextView(this).apply {
            text="สถานะบทที่บันทึก • ไม่ใช่สถานะงาน AI ล่าสุดหรือวิดีโอสำเร็จ"
            textSize=DirectorUiMetrics.DESCRIPTION; setTextColor(ice)
        })
        root.addView(card,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(5); bottomMargin=dp(9) })
        root.addView(LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.CENTER_VERTICAL
            minimumHeight=dp(64)
            setPadding(dp(14),dp(8),dp(14),dp(8))
            background=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,intArrayOf(Color.rgb(0,67,165),Color.rgb(80,35,160))).apply {
                cornerRadius=dp(18).toFloat()
                setStroke(dp(1),Color.rgb(67,205,255))
            }
            isFocusable=true
            contentDescription="ข้อมูลพร้อมโพสต์ • สื่อเผยแพร่และการค้นหา"
            androidx.core.view.ViewCompat.setAccessibilityDelegate(this,object: androidx.core.view.AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: android.view.View, info: androidx.core.view.accessibility.AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host,info)
                    info.className=Button::class.java.name
                }
            })
            foreground=android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x33FFFFFF),null,GradientDrawable().apply { cornerRadius=dp(18).toFloat(); setColor(Color.WHITE) })
            addView(TextView(this@StudioActivity).apply { text="📱"; textSize=DirectorUiMetrics.ICON; gravity=Gravity.CENTER; importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO },LinearLayout.LayoutParams(dp(44),-2))
            addView(LinearLayout(this@StudioActivity).apply {
                orientation=LinearLayout.VERTICAL
                gravity=Gravity.CENTER_VERTICAL
                setPadding(dp(8),0,dp(8),0)
                importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                addView(TextView(this@StudioActivity).apply { text="ข้อมูลพร้อมโพสต์"; textSize=DirectorUiMetrics.SECTION; setTextColor(Color.WHITE); setTypeface(null,Typeface.BOLD) })
                addView(TextView(this@StudioActivity).apply {
                    text="สื่อเผยแพร่และการค้นหา"; textSize=DirectorUiMetrics.STATUS; setTextColor(Color.rgb(25,20,10)); setTypeface(null,Typeface.BOLD)
                    setPadding(dp(9),dp(3),dp(9),dp(3))
                    background=GradientDrawable().apply { cornerRadius=dp(12).toFloat(); setColor(Color.rgb(255,204,77)) }
                },LinearLayout.LayoutParams(-2,-2).apply { topMargin=dp(4) })
            },LinearLayout.LayoutParams(0,-2,1f))
            addView(TextView(this@StudioActivity).apply { text="›"; textSize=DirectorUiMetrics.CHEVRON; setTextColor(Color.WHITE); gravity=Gravity.CENTER; importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO },LinearLayout.LayoutParams(dp(24),-2))
            setOnClickListener { socialContentMenu(true) }
        },LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8) })
        val creativePanel=progressPanel()
        val creativeLine=progressLine(creativePanel,DirectorUiMetrics.DESCRIPTION)
        val creativeUpdate=object:Runnable {
            override fun run() {
                val latest=runCatching { GeminiStoryFiles.read(creativeStatusFile()) }.getOrNull()
                creativePanel.visibility=if(latest==null) View.GONE else View.VISIBLE
                if(latest!=null) {
                    val kind=latest.optString("kind")
                    val name=when(kind) { "short" -> "คลิปสั้น"; "post" -> "ภาพโพสต์"; "seo" -> "ข้อมูลเผยแพร่"; "cast" -> "ตัวละคร"; else -> "งานสร้างสรรค์" }
                    val state=when(latest.optString("state")) {
                        "running" -> if(creativeBusy.get()) "กำลังทำงาน" else "หยุดก่อนเสร็จ • เลือกงานเดิมเพื่อทำต่อ"
                        "paused" -> "พักงาน • มีจุดทำต่อ"
                        "exhausted" -> "ยังไม่ผ่าน • ครบงบซ่อมแล้ว"
                        "failed" -> "ยังไม่ผ่าน • เลือกงานเดิมเพื่อทำต่อ"
                        "complete" -> "งานเสร็จแล้ว"
                        else -> "ไม่ทราบสถานะ"
                    }
                    val canResume=kind in listOf("short","post") && latest.optString("identity").isNotBlank() && latest.optString("state")!="complete"
                    creativeLine.text="งาน AI ล่าสุด • $name\nAI API ONLY • $state"+
                        when { canResume -> "\nแตะเพื่อเปิดจุดทำต่อ"; kind in listOf("short","post") -> "\nแตะเพื่อเปิดคลังงาน"; else -> "" }
                    creativePanel.setOnClickListener(if(canResume) View.OnClickListener { creativeResumeLatest(latest) }
                        else if(kind=="short") View.OnClickListener { socialShortHistory(false) }
                        else if(kind=="post") View.OnClickListener { socialPostHistory() } else null)
                }
                creativePanel.postDelayed(this,1000L)
            }
        }
        creativePanel.addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v:View) { creativeUpdate.run() }
            override fun onViewDetachedFromWindow(v:View) { creativePanel.removeCallbacks(creativeUpdate) }
        })
        root.addView(creativePanel)
        // Compact, accessible production status: keep the original workflow visible
        // without restoring the oversized step cards removed by the dashboard redesign.
        val exportStamp=File(project,"flow_pack_exported.sha256").takeIf { it.isFile }?.let {
            runCatching { it.readText().trim() }.getOrNull()
        }
        val exportCurrent=current!=null && exportStamp!=null &&
            exportStamp==File(project,"story.json").takeIf { it.isFile }?.let {
                runCatching { EpisodeMedia.digest(it) }.getOrNull()
            }
        val wardrobeDetail=if(current==null) "รอสร้างบท" else wardrobe
        val exportDetail=if(exportCurrent) "เคยส่งออกบทนี้แล้ว" else "ยังไม่ส่งออกบทปัจจุบัน"
        val summary=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(12),dp(8),dp(12),dp(8))
            background=backdrop(Color.rgb(28,20,56),navy,electricBlue)
        }
        fun statusLine(label: String,detail: String,complete: Boolean=false,onTap: ()->Unit) {
            summary.addView(TextView(this).apply {
                val value="$label  ›\n$detail"
                text=android.text.SpannableString(value).apply {
                    setSpan(android.text.style.StyleSpan(Typeface.BOLD),0,label.length,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    var offset=label.length+4
                    detail.split('\n').forEach { line ->
                        val match=Regex("(\\d+)/(\\d+)").find(line)
                        val done=match?.let { it.groupValues[2].toIntOrNull()?.let { total -> total>0 && it.groupValues[1].toIntOrNull()==total } }==true
                        val color=when {
                            line.startsWith("นักแสดง") -> Color.WHITE
                            line.startsWith("MASTER") && done -> Color.rgb(105,225,165)
                            line.startsWith("ชุด ") -> cyan
                            complete -> Color.rgb(105,225,165)
                            else -> goldLight
                        }
                        if(line.isNotEmpty()) setSpan(android.text.style.ForegroundColorSpan(color),offset,offset+line.length,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        if(line.startsWith("ชุด ") && line.contains("ยืนยันแล้ว")) {
                            val start=offset+line.indexOf("ยืนยันแล้ว")
                            setSpan(android.text.style.ForegroundColorSpan(if(done) Color.rgb(105,225,165) else goldLight),start,offset+line.length,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                        offset+=line.length+1
                    }
                }
                textSize=DirectorUiMetrics.STATUS; setTextColor(ice)
                minHeight=dp(48)
                setPadding(dp(3),dp(7),dp(3),dp(7))
                isClickable=true; isFocusable=true
                setOnClickListener { onTap() }
            })
        }
        statusLine("🎭 จัดการตัวละคร",current?.let { castingStatus(it) } ?: "รอสร้างบท") {
            current?.let { characterStudioMenu(it) } ?: notice("รอสร้างบท")
        }
        statusLine("ตรวจชุดตัวละคร",wardrobeDetail,wardrobe=="ยืนยันชุดในบทแล้ว") {
            current?.let { wardrobeMenu(it) } ?: notice("รอสร้างบท")
        }
        statusLine("ตรวจอุปกรณ์ประกอบฉาก","ตรวจผ่าน $reviewed/${scenes.size} ฉาก  •  ${if(current!=null && reviewed==scenes.size && scenes.isNotEmpty()) "ตรวจครบแล้ว" else "รอตรวจ"}",scenes.isNotEmpty() && reviewed==scenes.size) {
            current?.let { reviewSceneProps(it) } ?: notice("รอสร้างบท")
        }
        if(current!=null) statusLine("ส่งออกบท",exportDetail,exportCurrent) { productionCheckMenu(current) }
        root.addView(summary,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8) })
        for (imageJob in listOf(true,false)) {
            val panel=progressPanel()
            val line=progressLine(panel,15f)
            val batchBar=RainbowStoryProgress(this).also { panel.addView(it,LinearLayout.LayoutParams(-1,dp(14))) }
            val update=object: Runnable {
                override fun run() {
                    val task=(if(imageJob) imageDisplay else flowDisplay)?.takeIf { it.projectId==project.name }
                    panel.visibility=if(task==null) android.view.View.GONE else android.view.View.VISIBLE
                    if(task!=null) {
                        line.text=task.title+" · "+(if(task.ended<0) "กำลังทำงาน" else if(task.done==task.total) "สำเร็จ" else "สำเร็จบางส่วน")+"\n"+task.summary()
                        batchBar.show(task.percent(),task.ended<0,if(task.ended<0) cyan else if(task.done==task.total) Color.rgb(105,225,165) else Color.rgb(220,80,80))
                        panel.setOnClickListener { showBatch(task) }
                    }
                    panel.postDelayed(this,1000)
                }
            }
            panel.addOnAttachStateChangeListener(object: android.view.View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: android.view.View) { update.run() }
                override fun onViewDetachedFromWindow(v: android.view.View) { panel.removeCallbacks(update) }
            })
            root.addView(panel)
        }
        if(job) {
            val status=readGeminiStatus()
            val alive=GeminiStoryService.running && GeminiStoryService.projectId==project.name
            val mini=LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL
                setPadding(dp(11),dp(8),dp(11),dp(8))
                background=backdrop(Color.rgb(30,33,48),Color.rgb(13,20,37),Color.rgb(87,104,146))
                isClickable=true; isFocusable=true
                contentDescription="สถานะเขียนบทภาพยนตร์ แตะเพื่อดูรายละเอียด"
                setOnClickListener { geminiJobMenu() }
            }
            val top=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
            geminiStatusView=TextView(this).apply {
                text="${MiniStoryProgress.provider(status)} • ${MiniStoryProgress.stage(status,alive)}"
                textSize=DirectorUiMetrics.STATUS; setTextColor(ice); setTypeface(null,Typeface.BOLD)
                
            }
            top.addView(geminiStatusView,LinearLayout.LayoutParams(0,-2,1f))
            miniStoryPercent=TextView(this).apply {
                text="${MiniStoryProgress.percent(status)}%"
                textSize=DirectorUiMetrics.DESCRIPTION; setTextColor(if(status?.optString("state")=="complete") Color.rgb(105,225,165) else goldLight); setTypeface(null,Typeface.BOLD)
                gravity=Gravity.END
            }
            top.addView(miniStoryPercent,LinearLayout.LayoutParams(-2,-2).apply { leftMargin=dp(8) })
            mini.addView(top)
            if(status?.optString("state")=="complete" && scriptComplete) mini.addView(TextView(this).apply { text="บันทึกบท ${scenes.size} ฉาก"; textSize=DirectorUiMetrics.STATUS; setTextColor(Color.rgb(105,225,165)) })
            miniStoryBar=RainbowStoryProgress(this).apply {
                show(MiniStoryProgress.percent(status),MiniStoryProgress.waiting(status) && alive)
            }
            mini.addView(miniStoryBar,LinearLayout.LayoutParams(-1,dp(12)).apply { topMargin=dp(5) })
            miniStoryTime=TextView(this).apply {
                text=if(MiniStoryRecovery.needsAttention(status,alive))
                    "⚠ ${MiniStoryRecovery.reason(status)} • แตะเพื่อแก้ไข" else
                    "⏱ ${MiniStoryProgress.preciseElapsed(status)}\n${MiniStoryProgress.requests(status)}"
                textSize=DirectorUiMetrics.STATUS; setTextColor(muted)
                
                setPadding(0,dp(3),0,0)
            }
            mini.addView(miniStoryTime)
            root.addView(mini,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(7) })
            geminiProgressView=null
        } else {
            geminiStatusView=null; geminiProgressView=null
            miniStoryBar=null; miniStoryPercent=null; miniStoryTime=null
        }
        if(current!=null && aiPromptRunning) {
            // Both bars are grounded in actual saved prompt records or completed API attempts.
            // The API bar deliberately never borrows Kotlin's verified percentage.
            fun addLiveDiagnosticBar(title: () -> String, progress: () -> Pair<Int,Int>, detail: () -> String) {
                val card=LinearLayout(this).apply {
                    orientation=LinearLayout.VERTICAL
                    setPadding(dp(11),dp(8),dp(11),dp(8))
                    background=backdrop(Color.rgb(30,33,48),Color.rgb(13,20,37),Color.rgb(87,104,146))
                }
                val heading=TextView(this).apply { textSize=DirectorUiMetrics.STATUS; setTextColor(ice); setTypeface(null,Typeface.BOLD) }
                val bar=RainbowStoryProgress(this)
                val caption=TextView(this).apply { textSize=DirectorUiMetrics.STATUS; setTextColor(muted) }
                card.addView(heading)
                card.addView(bar,LinearLayout.LayoutParams(-1,dp(12)).apply { topMargin=dp(5) })
                card.addView(caption)
                root.addView(card,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(7) })
                val handler=android.os.Handler(android.os.Looper.getMainLooper())
                val updater=object: Runnable {
                    override fun run() {
                        if(!card.isAttachedToWindow) return
                        val (done,total)=progress()
                        val pct=if(total>0) (done*100/total).coerceIn(0,100) else 0
                        heading.text=title()+" • "+(if(total>0) "$done/$total • $pct%" else "ยังไม่มีงาน")
                        bar.show(pct,aiPromptRunning)
                        caption.text=detail()
                        handler.postDelayed(this,800L)
                    }
                }
                card.addOnAttachStateChangeListener(object: android.view.View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: android.view.View) { handler.post(updater) }
                    override fun onViewDetachedFromWindow(v: android.view.View) { handler.removeCallbacks(updater) }
                })
            }
            addLiveDiagnosticBar(
                { "🌈 "+aiApiProvider+" • API ปรับปรุง Prompt" },
                { aiApiSuccesses to aiApiTotal },
                { if(aiPromptRunning) "เรียกแล้ว $aiApiAttempts/$aiApiTotal • "+aiPromptApi else if(aiApiError.isNotBlank()) aiApiError else "งาน API ล่าสุด • "+aiPromptApi }
            )
            addLiveDiagnosticBar(
                { "🌈 HYBRID • ตรวจสอบ Prompt" },
                { val gate=imagePromptGate(current); gate.verified to gate.total },
                { if(aiPromptRunning) aiPromptKotlin else imagePromptGate(current).reason }
            )
        }
        button("โหมดสร้างงาน • "+creativeMode,false) { chooseCreativeMode() }
        button("🎬 สร้างเรื่องอัจฉริยะ",true) { if(GeminiStoryService.running) notice("กำลังเขียนบท กรุณารอให้เสร็จหรือหยุดงานก่อน") else flowPlanning() }
        root.addView(TextView(this).apply {
            text="เครื่องมือผู้กำกับ"; textSize=DirectorUiMetrics.SECTION; setTextColor(goldLight)
            setTypeface(null,Typeface.BOLD); setPadding(dp(3),dp(8),0,dp(7))
        })
        fun projectMenu() {
            val options=if(current==null) listOf("เรื่องที่บันทึก") else listOf("ทำงานต่อ","ส่งภาพไป ChatGPT","นำเข้าภาพฉาก","คำสั่ง Flow","ตรวจบท","เรื่องที่บันทึก")
            choiceMenu("โปรเจกต์ของฉัน",options) { index ->
                if(current==null) storiesMenu() else when(index) {
                    0 -> continueFlowOneTap(current)
                    1 -> imageDashboard(current)
                    2 -> launchSmartImagePicker()
                    3 -> commandCardsMenu()
                    4 -> productionCheckMenu(current)
                    else -> storiesMenu()
                }
            }
        }
        fun importMenu() {
            val options=if(current==null) listOf("นำเข้าบท / ZIP ชุดงาน") else listOf("นำเข้าภาพฉาก","นำเข้าบท / ZIP / วิดีโอ MP4")
            choiceMenu("นำเข้าไฟล์",options) { i ->
                if(current!=null && i==0) launchSmartImagePicker()
                else packagePicker.launch(arrayOf("*/*"))
            }
        }
        val menuActions=listOf<()->Unit>(
            { projectMenu() },
            { unifiedMasterMenu() },
            { if(current==null) notice("สร้างหรือนำเข้าบทก่อนครับ") else imageDashboard(current) },
            { commandCardsMenu() },
            { importMenu() },
            {
                socialContentMenu()
            }
        )
        root.addView(DirectorHomeGrid.create(this,menuActions.map { action -> { if(!importing) action() } }),
            LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8) })
        splitActions("▶ ทำงานต่อ","⚙ ตั้งค่า",
            { if(GeminiStoryService.running && GeminiStoryService.projectId==project.name) geminiJobMenu() else if(current!=null) continueFlowOneTap(current) else if(job) geminiJobMenu() else flowPlanning() },
            { choiceMenu("ตั้งค่า",listOf("ตั้งค่า DIRECTOR X","เครื่องมือเพิ่มเติม")) { i -> if(i==0) flowSettings() else extraToolsMenu(current) } })

    }
    private val creativeMode get()=CreativeMode.selected(prefs.getString(CreativeMode.KEY,null))
    private val apiCreative get()=creativeMode==CreativeMode.API
    private fun chooseCreativeMode() {
        val choices=listOf(CreativeMode.API,CreativeMode.HYBRID)
        choiceMenu("ระบบสร้างงานใหม่ • งานที่บันทึกไว้คงโหมดเดิม",choices,onCancel={ flowHome() }) { n ->
            prefs.edit().putString(CreativeMode.KEY,choices[n]).apply()
            flowHome()
        }
    }
    private fun styleCreativeDialog(dialog:AlertDialog) {
        dialog.window?.setBackgroundDrawable(backdrop(Color.rgb(12,29,54),Color.rgb(7,17,35),gold))
        dialog.findViewById<TextView>(android.R.id.message)?.setTextColor(ice)
        val titleId=resources.getIdentifier("alertTitle","id",packageName)
        if(titleId!=0) dialog.findViewById<TextView>(titleId)?.setTextColor(gold)
        for(which in listOf(AlertDialog.BUTTON_POSITIVE,AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL)) {
            dialog.getButton(which)?.apply {
                background=backdrop(Color.rgb(250,218,155),Color.rgb(202,151,65))
                setTextColor(Color.rgb(12,24,41))
            }
        }
    }
    private val creativeBusy=java.util.concurrent.atomic.AtomicBoolean()
    private fun creativeStatusFile()=File(noBackupFilesDir,"creative/latest-status.json")
    private fun creativeTaskStatus(identity:String,state:String) {
        runCatching {
            val file=creativeStatusFile()
            file.parentFile?.mkdirs()
            GeminiStoryFiles.write(file,JSONObject().put("kind",identity.substringBefore("/")).put("identity",identity).put("state",state))
        }
    }
    private fun creativeLocalPreview(identity:String) {
        val parent=File(noBackupFilesDir,"creative/"+CreativeMode.digest(identity))
        val preview=runCatching {
            val id=UUID.fromString(GeminiStoryFiles.read(File(parent,"pending.json")).getString("id")).toString()
            val seconds=identity.substringBeforeLast("/").substringBeforeLast("/").substringAfterLast("/").toInt()
            CreativeShortRecovery.preview(File(parent,id),seconds)
        }.getOrNull()
        if(preview==null) notice("ไม่พบร่างที่ตรวจได้ • ไม่ได้ส่ง API เพิ่ม") else {
            val status=if(preview.issue==null) "โครงสร้างผ่านในเครื่อง • ยังไม่ผ่านการตรวจ AI อิสระ จึงยังไม่เผยแพร่"
                else "ยังไม่ผ่าน: "+preview.issue
            val body="$status\n${if(preview.changed) "มีการจัดเวลาใหม่" else "ไม่มีการเปลี่ยนแปลงที่ปลอดภัย"} • API เพิ่ม 0\n\n"+preview.draft.toString(2)
            AlertDialog.Builder(this).setTitle("ตรวจร่างเดิมในเครื่อง").setMessage(body)
                .setPositiveButton("คัดลอกร่าง") { _,_-> copyCommand(preview.draft.toString(2),false) }
                .setNegativeButton("ปิด",null).showDirector().also { styleCreativeDialog(it) }
        }
    }
    private fun creativeResumeLatest(latest:JSONObject) {
        if(creativeBusy.get()) return notice("กำลังสร้างงาน AI")
        val identity=latest.optString("identity")
        val kind=latest.optString("kind")
        if(kind=="short" && latest.optString("state")=="exhausted") return creativeLocalPreview(identity)
        val resolved=runCatching {
            val parent=File(noBackupFilesDir,"creative/"+CreativeMode.digest(identity))
            require(File(parent,"pending.json").isFile) { "ไม่พบจุดทำต่อ" }
            if(kind=="short") {
                val originalId=identity.substringAfterLast("/")
                val args=identity.removePrefix("short/").substringBeforeLast("/")
                val hash=args.substringAfterLast("/")
                val info=args.substringBeforeLast("/")
                val seconds=info.substringAfterLast("/").toInt()
                val topic=info.substringBeforeLast("/")
                val original=if(originalId.isBlank()) null else socialShortDrafts().firstOrNull { it.optString("id")==originalId }
                require(originalId.isBlank() || original!=null) { "ไม่พบร่างต้นฉบับ" }
                require(MasterLibrary.digest(shortMaster(original).readBytes())==hash) { "MASTER เปลี่ยน • เก็บจุดเดิมไว้" }
                val resume:()->Unit={ creativeShort(seconds,topic,original) }
                resume
            } else {
                require(kind=="post")
                val args=identity.removePrefix("post/")
                val hash=args.substringAfterLast("/")
                val info=args.substringBeforeLast("/")
                val size=info.substringAfterLast("/").toInt()
                val topic=info.substringBeforeLast("/")
                require(MasterLibrary.digest(piaSelectedMaster().readBytes())==hash) { "MASTER เปลี่ยน • เก็บจุดเดิมไว้" }
                val resume:()->Unit={ creativePost(topic,size) }
                resume
            }
        }.getOrElse { return notice(it.message ?: "ไม่พบจุดทำต่อ") }
        AlertDialog.Builder(this).setTitle("งาน AI เดิม").setMessage("ใช้โหมดและจุดทำต่อของงานเดิม • ไม่เพิ่มงบ API")
            .setPositiveButton("ทำต่อ") { _,_-> resolved() }
            .setNegativeButton("ปิด",null).showDirector().also { styleCreativeDialog(it) }
    }
    private fun creativeTask(identity:String,work:(CreativeDirector,String)->JSONObject,success:(JSONObject)->Unit) {
        if(!creativeBusy.compareAndSet(false,true)) return notice("กำลังสร้างงาน AI")
        creativeTaskStatus(identity,"running")
        val stopped=java.util.concurrent.atomic.AtomicBoolean()
        val active=java.util.concurrent.atomic.AtomicReference<StoryTextClient?>()
        fun pause() { stopped.set(true); active.get()?.cancel() }
        val metricsLoaded=java.util.concurrent.atomic.AtomicBoolean(false)
        val actualPosts=java.util.concurrent.atomic.AtomicLong(0)
        val historicalPostsUnknown=java.util.concurrent.atomic.AtomicBoolean(false)
        val reserved=mutableMapOf<String,Int>()
        val progress=CreativeProgress.Track(if(identity.startsWith("short/")) listOf("plan","short")
            else listOf(identity.substringBefore("/")))
        val panel=progressPanel()
        val percent=progressLine(panel,DirectorUiMetrics.CARD_TITLE)
        val bar=RainbowStoryProgress(this)
        panel.addView(bar,LinearLayout.LayoutParams(-1,dp(14)))
        val message=progressLine(panel,DirectorUiMetrics.DESCRIPTION)
        val dialog=AlertDialog.Builder(this).setTitle("กำลังสร้างงานด้วย AI ผ่าน API เท่านั้น")
            .setView(ScrollView(this).apply { addView(panel) })
            .setNegativeButton("พักงาน") { _,_-> pause() }.showDirector()
        styleCreativeDialog(dialog)
        dialog.setOnCancelListener { pause() }
        val started=android.os.SystemClock.elapsedRealtime()
        val startedWall=System.currentTimeMillis()
        var stageStarted=started
        var currentLabel="กำลังตรวจ API และงานที่บันทึกไว้"
        val timerHandler=android.os.Handler(android.os.Looper.getMainLooper())
        fun refreshClock() {
            val now=android.os.SystemClock.elapsedRealtime()
            val clock=java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.getDefault())
            percent.text="ความคืบหน้า ${progress.percent}% • ${progress.caption}"
            val waiting=currentLabel.split(" • ").size==4 || currentLabel.startsWith("พักตามโควตา")
            val color=when {
                progress.saved -> Color.rgb(105,225,165)
                currentLabel.contains("ซ่อม") || currentLabel.startsWith("พักตามโควตา") || currentLabel.contains(" • write1 • ") || currentLabel.contains(" • write2 • ") -> gold
                currentLabel.contains("ตรวจคุณภาพ") || currentLabel.contains(" • review") -> Color.rgb(158,115,231)
                else -> cyan
            }
            bar.show(progress.percent,waiting,color)
            message.text=CreativeProgress.liveLabel(currentLabel,(now-started)/1000,
                (now-stageStarted)/1000,clock.format(java.util.Date(startedWall)),clock.format(java.util.Date()))+
                "\nคำขอที่จองในขั้นตอนงาน: "+(if(reserved.isEmpty()) "—" else reserved.values.sum().toString())+" • HTTP POST "+(if(metricsLoaded.get()) actualPosts.get().toString() else "—")+
                if(historicalPostsUnknown.get()) " (ไม่รวมประวัติก่อนเริ่มนับ)" else ""
        }
        val ticker=object:Runnable {
            override fun run() {
                if(stopped.get() || !dialog.isShowing || isDestroyed || isFinishing) return
                refreshClock()
                timerHandler.postDelayed(this,1000L)
            }
        }
        dialog.setOnDismissListener { timerHandler.removeCallbacks(ticker) }
        timerHandler.post(ticker)
        val parent=File(noBackupFilesDir,"creative/"+CreativeMode.digest(identity))
        Thread {
            val result=runCatching {
                val pointer=File(parent,"pending.json")
                val id=if(pointer.isFile) UUID.fromString(GeminiStoryFiles.read(pointer).getString("id")).toString()
                    else UUID.randomUUID().toString().also {
                        parent.mkdirs()
                        GeminiStoryFiles.write(pointer,JSONObject().put("id",it))
                    }
                val transport=SocialIntelligence(this).creativeTransport({stopped.get()},{active.set(it)})
                val jobFolder=File(parent,id)
                val metrics=File(jobFolder,"http-metrics.json")
                val oldMetrics=if(metrics.isFile) GeminiStoryFiles.read(metrics) else null
                actualPosts.set(oldMetrics?.optLong("posts") ?: 0L)
                historicalPostsUnknown.set(oldMetrics?.optBoolean("incomplete") ?: (jobFolder.listFiles()?.any { it.name.endsWith(".json") }==true))
                metricsLoaded.set(true)
                val director=CreativeDirector(jobFolder,transport,{stopped.get()},{ label ->
                    runOnUiThread { if(dialog.isShowing && !stopped.get() && !isDestroyed && !isFinishing) {
                        val parts=label.split(" • ")
                        if(parts.getOrNull(1)=="checkpoint_requests") {
                            parts.getOrNull(2)?.toIntOrNull()?.let { reserved[parts[0]]=it }
                            refreshClock()
                            return@runOnUiThread
                        }
                        if(currentLabel!=label) stageStarted=android.os.SystemClock.elapsedRealtime()
                        currentLabel=if(progress.observe(label)) when(label.substringAfter(" • ")) {
                            "checkpoint_begin" -> "กำลังตรวจข้อมูลและจุดทำต่อ"
                            "checkpoint_validated" -> "ตรวจโครงสร้างผ่าน • รอตรวจคุณภาพ"
                            "checkpoint_accepted" -> "ผ่านการตรวจคุณภาพ • เตรียมขั้นตอนถัดไป"
                            else -> "ตรวจไม่ผ่าน • เตรียมซ่อมเฉพาะจุด"
                        } else label
                        refreshClock()
                    } }
                }).apply { strictStages=true }
                StoryHttpAttempts.bind(actualPosts) {
                    GeminiStoryFiles.write(metrics,JSONObject().put("posts",actualPosts.get()).put("incomplete",historicalPostsUnknown.get()))
                }
                val value=try { work(director,id) } finally { StoryHttpAttempts.unbind() }
                if(stopped.get()) throw java.util.concurrent.CancellationException()
                value to pointer
            }
            creativeTaskStatus(identity,when {
                stopped.get() -> "paused"
                result.isSuccess -> "complete"
                result.exceptionOrNull() is CreativeRejected -> "exhausted"
                else -> "failed"
            })
            runOnUiThread {
                creativeBusy.set(false)
                timerHandler.removeCallbacks(ticker)
                if(result.isSuccess && !stopped.get() && (identity.startsWith("short/") || identity.startsWith("post/"))) {
                    progress.saved()
                    currentLabel="บันทึกงานและตรวจคุณภาพแล้ว"
                    if(dialog.isShowing && !isDestroyed && !isFinishing) refreshClock()
                }
                if(dialog.isShowing) dialog.dismiss()
                if(isDestroyed || isFinishing) return@runOnUiThread
                if(stopped.get()) {
                    AlertDialog.Builder(this).setTitle("พักงานแล้ว")
                        .setMessage("กลับไปทำงานเดิมจากจุดที่บันทึกไว้ โดยไม่เพิ่มงบ API")
                        .setPositiveButton("ทำต่อ") { _,_-> creativeTask(identity,work,success) }
                        .setNegativeButton("ปิด",null).showDirector().also { styleCreativeDialog(it) }
                    return@runOnUiThread
                }
                result.onSuccess { (value,pointer) ->
                    success(value)
                    pointer.delete()
                }.onFailure { problem ->
                    val message=when(problem) {
                        is CreativeRejected -> problem.message.orEmpty()
                        is CreativePause -> "รอครบเวลาพักแล้วเลือกงานเดิมเพื่อทำต่อ"
                        is StoryHttpFailure -> "HTTP "+problem.status
                        is IllegalArgumentException, is IllegalStateException -> problem.message.orEmpty().take(180)
                        else -> "ตรวจการเชื่อมต่อและการตั้งค่า API"
                    }
                    val exhausted=problem is CreativeRejected
                    val builder=AlertDialog.Builder(this).setMessage("งานยังไม่ผ่าน • $message\n"+
                        if(exhausted) "ครบงบซ่อมแล้ว • เริ่มงานใหม่ได้โดยเก็บร่างเดิมไว้" else "เลือกงานเดิมเพื่อทำต่อ หรือเริ่มใหม่โดยเก็บร่างเดิมไว้")
                    if(!exhausted) builder.setPositiveButton("ทำต่อ") { _,_-> creativeTask(identity,work,success) }
                    else if(identity.startsWith("short/")) builder.setPositiveButton("ตรวจเวลาเสียงในเครื่อง") { _,_-> creativeLocalPreview(identity) }
                    builder.setNeutralButton("เริ่มใหม่") { _,_-> File(parent,"pending.json").delete(); creativeTask(identity,work,success) }
                        .setNegativeButton("ปิด",null).showDirector().also { styleCreativeDialog(it) }
                }
            }
        }.start()
    }
    private fun creativeShort(seconds:Int,topic:String,original:JSONObject?=null) {
        val source=runCatching { shortMaster(original) }.getOrElse { return notice("ตรวจ MASTER นายเปียก่อนสร้างคลิป") }
        val hash=MasterLibrary.digest(source.readBytes())
        creativeTask("short/$topic/$seconds/$hash/"+original?.optString("id").orEmpty(),{ director,id ->
            val saved=File(File(socialShortDir,id),"draft.json")
            if(saved.isFile) GeminiStoryFiles.read(saved) else {
                val history=director.stableInput("history") { socialShortDrafts().take(12).joinToString(" | ") { it.optString("title")+" "+it.optString("caption").take(120) } }
                val draft=CreativeSocial.short(director,topic,seconds,history,id)
                require(MasterLibrary.digest(source.readBytes())==hash)
                socialShortSave(draft,original,source,hash)
            }
        },{ socialShortShow(it) })
    }
    private fun creativePost(topic:String,size:Int) {
        val source=runCatching { piaSelectedMaster() }.getOrElse { return notice("ตรวจ MASTER ก่อนสร้างโพสต์") }
        val hash=MasterLibrary.digest(source.readBytes())
        creativeTask("post/$topic/$size/$hash",{ director,id ->
            val history=SocialPostContract.read(socialHistory)
            history.firstOrNull { it.optString("id")==id } ?: run {
                val context=director.stableInput("history") { history.take(20).joinToString(" | ") { it.optString("quote") } }
                val draft=CreativeSocial.post(director,topic,size,context,id)
                SocialPostContract.validate(draft,history)
                require(MasterLibrary.digest(piaSelectedMaster().readBytes())==hash)
                persistNewSocialPost(draft)
                draft
            }
        },{ showSocialPost(it) })
    }

    private fun socialContentMenu(fromSeo:Boolean=false) {
        choiceMenu(if(fromSeo) "สื่อเผยแพร่และการค้นหา" else "สื่อพร้อมโพสต์",listOf("ข้อมูลพร้อมโพสต์ของเรื่อง","ภาพโพสต์และแคปชั่น","คลิปสั้นและแคปชั่น","เปิดโพสต์ล่าสุด")) { i ->
            when(i) {
                0 -> { val story=plan; if(story==null) showMenuNotice("ยังไม่มีบท") { socialContentMenu() } else postDetails(story) }
                1 -> socialPostMenu()
                2 -> socialShortMenu()
                else -> choiceMenu("เปิดโพสต์ล่าสุด",listOf("ภาพโพสต์ล่าสุด","คลิปสั้นล่าสุด"),onCancel={ socialContentMenu() }) { n ->
                    if(n==0) openLatestSocialPost() else socialShortHistory(true)
                }
            }
        }
    }
    private val socialShortDir get()=File(filesDir,"social_short_v1").apply { mkdirs() }
    private fun socialShortMenu() {
        val topics=ShortStoryIdeas.categories
        choiceMenu("คลิปสั้นและแคปชั่น",topics+listOf("คลังคลิปสั้น","ร่างรอตรวจ HYBRID"),onCancel={ socialContentMenu() }) { n ->
            if(n>topics.size) shortRecoveryList() else if(n==topics.size) socialShortHistory(false) else {
                choiceMenu("เลือกความยาว",SocialShortVideo.durations.map { "$it วินาที • ${it/8} ซีน" },onCancel={ socialShortMenu() }) { t ->
                    socialShortCreate(SocialShortVideo.durations[t],topics[n])
                }
            }
        }
    }
    private fun socialShortDrafts():List<JSONObject> = socialShortDir.listFiles()?.mapNotNull { folder ->
        runCatching { GeminiStoryFiles.read(File(folder,"draft.json")) }.getOrNull()
    }?.sortedByDescending { it.optLong("createdAt") }.orEmpty()
    private val socialShortBusy=java.util.concurrent.atomic.AtomicBoolean(false)
    private fun socialShortCreate(seconds:Int,topic:String) {
        if(apiCreative) return creativeShort(seconds,topic)
        if(!socialShortBusy.compareAndSet(false,true)) return
        socialShortHybrid(seconds,topic)
    }
    private val shortStore get()=ShortDraftStore(File(filesDir,"short_recovery_v1"))

    private fun shortRecoveryList() {
        val rows=shortStore.pending()
        if(rows.isEmpty()) return showMenuNotice("ไม่มีร่างรอตรวจ") { socialShortMenu() }
        choiceMenu("ร่างรอตรวจ HYBRID",rows.map { it.getJSONObject("candidate").getString("title")+" • "+ShortReviewText.status(it.getString("status")) },
            onCancel={ socialShortMenu() }) { shortReview(rows[it]) }
    }

    private fun shortReview(job:JSONObject) {
        val post=job.getJSONObject("candidate")
        val q=post.getJSONObject("quality")
        val saved=job.optString("status")=="QUALITY_REPAIR_REQUIRED"
        fun open(body:String) {
            val content=TextView(this).apply {
                text=body; textSize=DirectorUiMetrics.DESCRIPTION; setTextColor(ice)
                setPadding(dp(18),dp(16),dp(18),dp(18)); setLineSpacing(dp(3).toFloat(),1f)
                background=backdrop(Color.rgb(7,31,59),navy,cyan)
            }
            AlertDialog.Builder(this).setView(ScrollView(this).apply { addView(content) })
                .setPositiveButton("คัดลอกทั้งหมด",null)
                .setNegativeButton("ย้อนกลับ") { _,_-> shortReview(job) }
                .showDirector().apply {
                    getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        if(copyCommand(body,false)) android.widget.Toast.makeText(this@StudioActivity,"คัดลอกข้อมูลเรียบร้อยแล้ว",android.widget.Toast.LENGTH_SHORT).show()
                    }
                    setOnCancelListener { shortReview(job) }; window?.setDimAmount(1f)
                }
        }
        choiceMenu("HYBRID • ร่างรอตรวจ",ShortReviewText.menu(saved),recoveryDetails=ShortReviewText.header(job),cancel="ย้อนกลับ",onCancel={ socialShortMenu() }) { n ->
            when(n) {
                0 -> open("ร่างที่เลือก รอบ "+post.optInt("attempts")+" • ให้ความสำคัญกับความต่อเนื่องและความซ้ำก่อนคะแนนรวม หากเท่ากันเก็บร่างแรก\n"+
                    ShortRecovery.report(q)+"\n\nเปรียบเทียบแต่ละรอบ\n"+job.optString("trace"))
                1 -> AlertDialog.Builder(this).setMessage("เริ่มงบใหม่ สูงสุด 3 รอบคุณภาพ • API 5 ครั้งรวมการกู้คืนไม่เกิน 2 ครั้ง")
                    .setPositiveButton("ปรับปรุง") { _,_ ->
                        val source=socialShortDrafts().find { it.optString("id")==job.optString("originalId") }
                        if(source==null && job.optString("originalId").isNotBlank()) open("ไม่พบต้นฉบับ")
                        else if(socialShortBusy.compareAndSet(false,true)) socialShortHybrid(post.getInt("seconds"),post.getString("topic"),source,job)
                        else open("มีงานกำลังประมวลผล")
                    }.setNegativeButton("ย้อนกลับ") { _,_-> shortReview(job) }.showDirector().apply { window?.setDimAmount(1f); setOnCancelListener { shortReview(job) } }
                2 -> open(ShortReviewText.draft(post))
                3 -> if(saved) open("บันทึกร่างแล้ว รอปรับปรุง") else {
                    val updated=JSONObject(job.toString()).put("status","QUALITY_REPAIR_REQUIRED")
                    runCatching { shortStore.save(updated) }.onSuccess { shortReview(updated) }
                        .onFailure { open("บันทึกไม่ได้") }
                }
                else -> socialShortMenu()
            }
        }
    }

    private fun shortMaster(original:JSONObject?):File {
        if(original==null) return piaSelectedMaster()
        val folder=socialShortFolder(original).canonicalFile
        val saved=File(folder,original.getString("referenceFile")).canonicalFile
        require(saved.parentFile==folder && saved.isFile && MasterLibrary.digest(saved.readBytes())==original.getString("referenceSha256")) { "ตรวจ MASTER ต้นฉบับไม่ผ่าน" }
        return saved
    }
    private fun socialShortSave(post:JSONObject,original:JSONObject?,master:File,hash:String):JSONObject {
            if(original!=null) post.put("recoveryOf",original.getString("id"))
            val id=post.getString("id")
            val folder=File(socialShortDir,id)
            check(folder.mkdirs() || (post.optString("engine")==CreativeMode.API && folder.isDirectory && !File(folder,"draft.json").exists()))
            val name=masterExportName(master,false) ?: error("อ่าน MASTER ไม่ได้")
            val snapshot=File(folder,"MASTER."+name.substringAfterLast('.'))
            ReferenceSnapshot.copyVerified(master,snapshot,hash)
            post.put("referenceFile",snapshot.name).put("referenceSha256",hash)
            GeminiStoryFiles.write(File(folder,"draft.json"),post)

        return post
    }
    private fun socialShortHybrid(seconds:Int,topic:String,original:JSONObject?=null,resume:JSONObject?=null) {
        val committing=java.util.concurrent.atomic.AtomicBoolean(false)
        val stopped=java.util.concurrent.atomic.AtomicBoolean(false)
        val active=java.util.concurrent.atomic.AtomicReference<StoryTextClient?>(null)
        val phase=java.util.concurrent.atomic.AtomicReference("ตรวจประวัติและ API")
        val done=java.util.concurrent.atomic.AtomicInteger(0)
        val engine=java.util.concurrent.atomic.AtomicReference("กำลังเลือก")
        val round=java.util.concurrent.atomic.AtomicInteger(0)
        val qualityStatus=java.util.concurrent.atomic.AtomicReference("ยังไม่ประเมิน")
        val panel=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(20),dp(20),dp(20),dp(16))
            background=backdrop(Color.rgb(7,31,59),navy,cyan)
        }
        fun line(value:String,size:Float,color:Int)=TextView(this).apply {
            text=value; textSize=size; setTextColor(color); setPadding(0,dp(6),0,dp(6))
            panel.addView(this)
        }
        line("HYBRID • คลิปสั้น",DirectorUiMetrics.SECTION,gold).setTypeface(null,Typeface.BOLD)
        line(topic+" • "+seconds+" วินาที • "+(seconds/8)+" ซีน",DirectorUiMetrics.CARD_TITLE,ice)
        val provider=line("กำลังเลือก API",DirectorUiMetrics.DESCRIPTION,cyan)
        val stage=line("กำลังเริ่มงาน",DirectorUiMetrics.DESCRIPTION,ice)
        val bar=RainbowStoryProgress(this)
        panel.addView(bar,LinearLayout.LayoutParams(-1,dp(14)))
        val assessment=line("คะแนน: ยังไม่ประเมิน",DirectorUiMetrics.STATUS,Color.rgb(143,231,180))
        val elapsed=line("0 วินาที",DirectorUiMetrics.STATUS,ice)
        val dialog=AlertDialog.Builder(this).setView(ScrollView(this).apply { addView(panel) }).setCancelable(false).showDirector()
        dialog.window?.setDimAmount(1f)
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        panel.addView(Button(this).apply {
            text="ยกเลิก"; isAllCaps=false; setTextColor(Color.WHITE)
            backgroundTintList=null; background=backdrop(Color.rgb(8,75,114),navy,cyan)
            setOnClickListener {
                if(!committing.compareAndSet(false,true)) return@setOnClickListener
                stopped.set(true); active.getAndSet(null)?.cancel()
                dialog.dismiss(); if(original==null) socialShortMenu() else socialShortShow(original)
            }
        },LinearLayout.LayoutParams(-1,-2))
        val started=android.os.SystemClock.elapsedRealtime()
        val timer=object:Runnable { override fun run() {
            if(!dialog.isShowing) return
            provider.text=engine.get()
            stage.text=phase.get()+" • "+done.get()+"/4 • "+(done.get()*25)+"% • รอบ "+round.get()+"/3"
            bar.show(done.get()*25,done.get()<4)
            assessment.text="คะแนน: "+qualityStatus.get()
            elapsed.text=((android.os.SystemClock.elapsedRealtime()-started)/1000).toString()+" วินาที"
            storyUiHandler.postDelayed(this,250)
        } }
        storyUiHandler.post(timer)
        val budget=SocialIntelligence.ShortApiBudget()
        val jobId=UUID.randomUUID().toString()
        val job=JSONObject().put("jobId",jobId).put("originalId",original?.getString("id").orEmpty())
            .put("seconds",seconds).put("sceneCount",seconds/8).put("status","QUALITY_PENDING")
        var assessed=0
        fun checkpoint(status:String,diagnostic:String) {
            job.put("assessed",assessed).put("recoveries",budget.retries)
            if(budget.failures.isNotEmpty()) {
                job.put("trace",job.optString("trace")+"\n"+budget.failures.joinToString("\n"))
                budget.failures.clear()
            }
            job.put("status",status).put("done",done.get()).put("diagnostic",diagnostic).put("calls",budget.calls).put("attempt",round.get())
                .put("timestamp",System.currentTimeMillis()).put("route",engine.get().substringBefore(" • API "))
                .put("elapsed",(android.os.SystemClock.elapsedRealtime()-started)/1000)
            shortStore.save(job)
        }
        Thread {
            val result=runCatching {
                val history=ShortRecovery.history(socialShortDrafts(),original)
                val category=if(original==null && resume==null) ShortStoryIdeas.resolveWithFeedback(topic,kotlin.random.Random.nextInt(),history,seconds) else topic
                job.put("topic",category)
                val source=if(resume==null) shortMaster(original) else File(shortStore.folder(resume.getString("jobId")),"master")
                val hash=resume?.getString("masterHash") ?: MasterLibrary.digest(source.readBytes())
                val master=File(shortStore.folder(jobId).apply { check(mkdirs()) },"master")
                ReferenceSnapshot.copyVerified(source,master,hash)
                job.put("masterHash",hash)
                val previous=history.map { it.optString("title") }
                val brain=SocialIntelligence(this)
                var best=resume?.getJSONObject("candidate")?.let { SocialShortVideo.assess(JSONObject(it.toString()),history) }
                var base=best ?: original?.let { SocialShortVideo.assess(JSONObject(it.toString()),history) }
                val origin=resume?.optJSONObject("origin") ?: base
                if(origin!=null && origin.has("quality")) job.put("origin",origin)
                val restored=resume?.optJSONObject("repairCandidate")
                if(restored!=null && best!=null) {
                    val saved=requireNotNull(best)
                    base=runCatching { ShortRevision.next(saved,SocialShortVideo.assess(JSONObject(restored.toString()),history)) }.getOrDefault(saved)
                    if(base!==best) job.put("repairCandidate",base)
                }
                budget.revisionContext=ShortRevision.context(origin,best,base,null)
                if(best!=null) job.put("candidate",best).put("revisionId",best.getString("id"))
                if(base!=null) job.put("trace","ก่อนปรับ "+ShortRecovery.summary(base.getJSONObject("quality")))
                done.set(1)
                var repair=""
                var advice=""
                // A saved AI draft may already qualify under the current bilingual rules.
                // Save a new revision; never mutate the old candidate or spend an API call.
                var accepted:JSONObject?=best?.takeIf { ShortRecovery.allowsLocalResume(it,previous) }?.let {
                    engine.set("ประเมินร่างเดิม • ไม่ใช้ API เพิ่ม")
                    JSONObject(it.toString()).put("id",UUID.randomUUID().toString()).put("jobId",jobId)
                        .put("createdAt",System.currentTimeMillis()).put("attempts",0)
                }
                if(accepted!=null) job.put("candidate",accepted).put("revisionId",accepted.getString("id"))
                for(attempt in 1..3) {
                    if(accepted!=null) break
                    if(stopped.get()) throw java.util.concurrent.CancellationException()
                    round.set(attempt)
                    phase.set(if(base==null) "สร้างบทและคำสั่ง" else "ปรับปรุงบทจากผลตรวจ")
                    val candidate=try {
                        val answer=brain.generateShortSketch(category,seconds,previous,{ stopped.get() },active,repair,budget,base,advice) { engine.set(it) }
                        SocialShortVideo.validate(answer)
                        SocialShortVideo.assess(answer,history)
                    } catch(e:Exception) {
                        if(stopped.get() || e is java.util.concurrent.CancellationException) throw java.util.concurrent.CancellationException()
                        if(e !is IllegalArgumentException && e !is org.json.JSONException) {
                            val reason=Regex("HTTP [0-9]{3}|Timeout|คำตอบ API ว่าง|ผู้ให้บริการปฏิเสธคำขอ|การเชื่อมต่อ API ไม่สำเร็จ|ยังไม่มี API ที่พร้อม").find(e.message.orEmpty())?.value ?: "ผู้ให้บริการไม่พร้อม"
                            checkpoint("QUALITY_FAILED","API ERROR • "+reason)
                            error(job.getString("diagnostic"))
                        }
                        brain.recordShortResult(budget,base,null)
                        repair=if(e is org.json.JSONException || e.message=="JSON ไม่ครบ") "JSON ไม่ครบ" else e.message.orEmpty().takeIf {
                            it.startsWith("แยกบทพูดออกจากภาพ") || it.startsWith("ข้อมูล AI ไม่ครบ") || it.startsWith("สถานะไม่ตรงกัน end") || it in listOf("ชื่อคลิปซ้ำกับประวัติ","พบข้อมูลลับ","ตัวละครไม่ตรงกับต้นฉบับ","สถานที่หรือชุดต่างจากต้นฉบับ","บทพูดยาวเกินเวลา กรุณาสร้างบทใหม่")
                        } ?: "ตรวจข้อมูลบังคับ จำนวนฉาก เวลา เสียง และความต่อเนื่อง"
                        qualityStatus.set("STRUCTURAL ERROR • "+repair)
                        job.put("trace",job.optString("trace")+"\nรอบ $attempt • API "+budget.calls+" • "+budget.trace()+" • โครงสร้างไม่ผ่าน "+repair)
                        checkpoint("QUALITY_FAILED",qualityStatus.get())
                        continue
                    }
                    if(stopped.get()) throw java.util.concurrent.CancellationException()
                    repair=""
                    assessed++
                    candidate.put("attempts",attempt).put("jobId",jobId).put("originalId",job.getString("originalId"))
                    val quality=candidate.getJSONObject("quality")
                    base?.getJSONObject("quality")?.let { quality.put("beforeScore",it.getInt("score")) }
                    brain.recordShortResult(budget,base,quality)
                    qualityStatus.set(ShortRecovery.summary(quality))
                    advice=ShortRecovery.nextAdvice(base,candidate)
                    job.put("trace",job.optString("trace")+"\n\nรอบ $attempt • API "+budget.calls+" • "+budget.trace()+" • "+qualityStatus.get()+
                        "\n"+candidate.optString("repairChanges")+"\n"+ShortRecovery.compare(base,candidate))
                    if(ShortRecovery.better(candidate,best)) {
                        best=candidate
                        job.put("candidate",candidate).put("revisionId",candidate.getString("id"))
                    } else shortStore.archive(jobId,candidate)
                    if(!job.has("origin")) job.put("origin",candidate)
                    val checkpointDraft=requireNotNull(best)
                    base=ShortRevision.next(checkpointDraft,candidate)
                    if(base!==checkpointDraft) job.put("repairCandidate",base) else job.remove("repairCandidate")
                    budget.revisionContext=ShortRevision.context(job.optJSONObject("origin"),checkpointDraft,base,candidate)
                    if(base!==checkpointDraft) job.put("trace",job.optString("trace")+"\nเก็บร่างหลักรอบ "+checkpointDraft.optInt("attempts")+" • ร่างสำหรับซ่อมรอบ "+candidate.optInt("attempts"))
                    else if(candidate!==checkpointDraft) job.put("trace",job.optString("trace")+"\nROLLBACK • ใช้ร่างหลักรอบ "+checkpointDraft.optInt("attempts")+" เป็นฐานซ่อม ไม่ใช้ร่างทดลองรอบ "+candidate.optInt("attempts"))
                    if(ShortRecovery.passes(quality)) {
                        job.put("candidate",candidate).put("revisionId",candidate.getString("id"))
                        checkpoint("QUALITY_PENDING","รอตรวจขั้นสุดท้าย")
                        accepted=candidate
                        break
                    }
                    checkpoint(if(attempt==3) "QUALITY_FAILED" else "QUALITY_PENDING","QUALITY ERROR • ไม่ผ่านเกณฑ์")
                }
                val post=accepted ?: error(job.optString("diagnostic"))
                done.set(2)
                phase.set("ตรวจโครงสร้างและความต่อเนื่อง")
                SocialShortVideo.validate(post)
                check(ShortRecovery.passes(SocialShortVideo.quality(post,history)))
                done.set(3)
                phase.set("บันทึกงานและ MASTER")
                post.put("viralStrategy",ShortViralStrategy.analyze(post,history)).put("qualityStatus","QUALITY_PASSED")
                    .put("qualityTrace",job.optString("trace")).put("apiCalls",budget.calls)
                if(!committing.compareAndSet(false,true) || stopped.get()) throw java.util.concurrent.CancellationException()
                socialShortSave(post,original,master,hash).also {
                    done.set(4)
                    checkpoint("QUALITY_PASSED","ผ่าน")
                }
            }
            socialShortBusy.set(false)
            runOnUiThread {
                if(stopped.get() || isFinishing || isDestroyed) return@runOnUiThread
                dialog.dismiss()
                result.onSuccess { socialShortShow(it) }.onFailure {
                    if(done.get()==4 && job.has("candidate")) socialShortShow(job.getJSONObject("candidate"))
                    else if(job.has("candidate")) {
                        if(job.optString("status")=="QUALITY_PENDING") job.put("diagnostic","ยังไม่บันทึกงานสำเร็จ ตรวจ MASTER หรือพื้นที่จัดเก็บ")
                        shortReview(job)
                    }
                    else AlertDialog.Builder(this).setMessage("FAILED • HYBRID • $topic\n"+job.optString("diagnostic","ตรวจสอบ MASTER หรือพื้นที่จัดเก็บ")+"\nรอบ "+round.get()+"/3 • "+engine.get()+" • API "+budget.calls+"/5 • "+done.get()+"/4 • "+done.get()*25+"% • "+((android.os.SystemClock.elapsedRealtime()-started)/1000)+" วินาที")
                        .setPositiveButton("ย้อนกลับ") { _,_-> if(original==null) socialShortMenu() else socialShortShow(original) }.showDirector().window?.setDimAmount(1f)
                }
            }
        }.start()
    }
    private fun socialShortHistory(latest:Boolean) {
        val posts=socialShortDrafts()
        if(posts.isEmpty()) return showMenuNotice("ยังไม่มีคลิปสั้น") { socialShortMenu() }
        if(latest) socialShortShow(posts.first()) else choiceMenu("คลังคลิปสั้น",posts.map { it.optString("title")+" • "+it.optInt("seconds")+" วินาที" },onCancel={ socialShortMenu() }) { socialShortShow(posts[it]) }
    }
    private fun socialShortShow(snapshot:JSONObject) {
        val post=if(snapshot.optString("engine")==CreativeMode.API) snapshot else runCatching {
            ShortViralStrategy.refresh(File(socialShortFolder(snapshot),"draft.json"),socialShortDrafts())
        }.getOrElse {
            android.widget.Toast.makeText(this,"ปรับข้อมูลล่าสุดไม่ได้ กำลังแสดงฉบับที่อ่านได้",android.widget.Toast.LENGTH_LONG).show()
            JSONObject(snapshot.toString()).apply { remove("viralStrategy") }
        }
        choiceMenu(post.optString("title")+" • "+post.optInt("seconds")+" วินาที • "+(if(post.optString("engine").equals("Kotlin",true)) "งานเดิม (ไม่ใช้ API)" else if(post.optString("engine").equals("Hybrid",true)) "HYBRID" else post.optString("engine","ไม่ระบุระบบ")),
            listOf("ตรวจสอบและปรับปรุงบทคลิป","คำสั่งสร้างภาพ","คำสั่งสร้างวิดีโอ Flow","แคปชั่นและแฮชแท็ก","คลังคลิปสั้น","สร้างคลิปใหม่","ผลงานส่งออก","วิเคราะห์ผลตอบรับ"),onCancel={ socialShortMenu() }) { n ->
            when(n) {
                0 -> {
                    val report=ShortReviewText.draft(post)
                    val quality=post.optJSONObject("quality")
                    val qualityText=if(post.has("independentReview")) post.getJSONObject("independentReview").let { "ผู้ตรวจ "+it.optString("reviewer")+" • "+it.optString("reason")+"\nหลักฐาน: "+it.optString("evidence")+"\nข้อเสนอแนะ: "+it.optString("suggestion") } else if(quality==null) "ยังไม่มีคะแนนสำหรับงานเดิม" else {
                        (if(quality.has("beforeScore")) "ก่อนปรับ "+quality.getInt("beforeScore")+"/100 • หลังปรับ " else "")+ShortRecovery.report(quality)
                    }
                    val strategyText=post.optJSONObject("viralStrategy")?.let(ShortViralStrategy::report).orEmpty()
                    val details=report+"\n\nตรวจโครงสร้าง: "+post.optString("structuralValidation","งานเดิม")+"\n"+post.optString("originality","")+"\n"+qualityText+"\n"+post.optString("qualityTrace")+"\n\n"+strategyText
                    AlertDialog.Builder(this).setMessage(details)
                        .setPositiveButton("คัดลอก") { _,_ -> copyCommand(details,false); socialShortShow(post) }
                        .setNeutralButton("ประมวลผลใหม่ • "+creativeMode) { _,_ ->
                            if(apiCreative) creativeShort(post.getInt("seconds"),post.getString("topic"),post)
                            else if(socialShortBusy.compareAndSet(false,true)) socialShortHybrid(post.getInt("seconds"),post.getString("topic"),post)
                            else showMenuNotice("มีงานกำลังประมวลผล") { socialShortShow(post) }
                        }
                        .setNegativeButton("ย้อนกลับ",null).showNavigationDirector { socialShortShow(post) }
                }
                1 -> socialShortScenes(post,"image")
                2 -> socialShortScenes(post,"flow")
                3 -> socialShortPrompt(post.optString("caption")) { socialShortShow(post) }
                4 -> socialShortHistory(false)
                5 -> socialShortMenu()
                6 -> socialShortExports(post)
                else -> choiceMenu("วิเคราะห์ผลตอบรับ",listOf("บันทึกผลตอบรับคลิปจริง","แนบแหล่งอ้างอิงกระแส"),onCancel={ socialShortShow(post) }) {
                    if(it==0) editShortFeedback(post) else editShortTrend(post)
                }
            }
        }
    }
    private fun editShortFeedback(post:JSONObject) {
        val panel=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(16),dp(8),dp(16),dp(8)) }
        val labels=ShortFeedback.labels
        val previous=post.optJSONObject("engagement")
        val fields=ShortFeedback.keys.mapIndexed { i,key ->
            panel.addView(TextView(this).apply { text=labels[i]+if(i<3) " (จำเป็น)" else " (ไม่บังคับ)" })
            EditText(this).apply {
                inputType=android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                contentDescription=labels[i]
                if(previous!=null && !previous.isNull(key)) {
                    val old=previous.optString(key)
                    setText(old.toBigDecimalOrNull()?.let { if(it.scale() in -310..340) it.toPlainString() else old } ?: old)
                }
                panel.addView(this)
            }
        }
        val dialog=AlertDialog.Builder(this).setTitle("บันทึกผลตอบรับคลิปจริง")
            .setView(ScrollView(this).apply { addView(panel) })
            .setPositiveButton("บันทึก",null).setNegativeButton("ย้อนกลับ") { _,_ -> socialShortShow(post) }
            .showNavigationDirector { socialShortShow(post) }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            runCatching {
                val values=ShortFeedback.keys.mapIndexedNotNull { i,key ->
                    val input=fields[i].text.toString().trim()
                    if(input.isEmpty() && i>=3) return@mapIndexedNotNull null
                    val value=runCatching { ShortFeedback.parse(key,input) }.getOrElse {
                        fields[i].requestFocus()
                        fields[i].error=it.message
                        return@setOnClickListener
                    }
                    key to value
                }.toMap()
                if(values["reach"]==0.0 && (values["shares"]!=0.0 || values["likes"]!=0.0)) {
                    fields.first().requestFocus()
                    fields.first().error="ยอดเข้าถึงต้องมากกว่า 0 เมื่อมีการแชร์หรือถูกใจ"
                    return@setOnClickListener
                }
                val id=UUID.fromString(post.getString("id")).toString()
                val file=File(File(socialShortDir,id),"draft.json")
                require(file.isFile)
                ShortViralStrategy.refresh(file,socialShortDrafts()) {
                    ShortFeedback.record(it,values,System.currentTimeMillis())
                }
            }.onSuccess { dialog.dismiss(); socialShortShow(it) }.onFailure { fields.first().error=it.message ?: "ข้อมูลไม่ถูกต้อง" }
        }
    }
    private fun editShortTrend(post:JSONObject) {
        val panel=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(16),dp(8),dp(16),dp(8)) }
        val previous=post.optJSONObject("trendReference")
        panel.addView(TextView(this).apply {
            text="ตรวจบทความย้อนหลัง 7 วันจาก www.thaipbs.or.th, www.bbc.com และ www.reuters.com ด้วย URL ตรง ไม่มีพารามิเตอร์ • ใช้คำจากพาดหัวที่ตรงกับคลิปอย่างน้อย 4 ตัวอักษร"
        })
        val inputs=listOf("URL HTTPS ของแหล่งข้อมูล","วันที่เผยแพร่ YYYY-MM-DD (ไทย)","คำสำคัญหรือสรุปสิ่งที่พบจริง").mapIndexed { i,label ->
            EditText(this).apply {
                hint=label
                setText(previous?.optString(listOf("url","date","note")[i]).orEmpty())
                panel.addView(this)
            }
        }
        val dialog=AlertDialog.Builder(this).setTitle("แนบแหล่งอ้างอิงกระแส")
            .setView(ScrollView(this).apply { addView(panel) })
            .setPositiveButton("บันทึก",null).setNeutralButton("ตรวจออนไลน์และบันทึก",null)
            .setNegativeButton("ย้อนกลับ") { _,_ -> socialShortShow(post) }
            .showNavigationDirector { socialShortShow(post) }
        fun save(online:Boolean) {
            val ref=runCatching {
                ShortFeedback.trendReference(inputs[0].text.toString(),inputs[1].text.toString().trim(),inputs[2].text.toString(),System.currentTimeMillis())
            }.getOrElse {
                inputs.first().error="ตรวจ URL วันที่ย้อนหลังไม่เกิน 30 วัน และข้อความ 1–500 ตัวอักษร"
                return
            }
            val buttons=listOf(dialog.getButton(AlertDialog.BUTTON_POSITIVE),dialog.getButton(AlertDialog.BUTTON_NEUTRAL))
            (buttons+inputs).forEach { it.isEnabled=false }
            dialog.setTitle(if(online) "กำลังตรวจแหล่งข้อมูล…" else "กำลังบันทึก…")
            Thread {
                val result=runCatching { if(online) ShortTrend.fetch(ref,post) else ref }
                runOnUiThread {
                    if(isFinishing || isDestroyed || !dialog.isShowing) return@runOnUiThread
                    result.mapCatching { reference ->
                        ShortViralStrategy.refresh(File(socialShortFolder(post),"draft.json"),socialShortDrafts()) {
                            it.put("trendReference",reference)
                        }
                    }.onSuccess {
                        dialog.dismiss()
                        android.widget.Toast.makeText(this,it.getJSONObject("viralStrategy").getString("trendAdvice"),android.widget.Toast.LENGTH_LONG).show()
                        socialShortShow(it)
                    }.onFailure {
                        dialog.setTitle("แนบแหล่งอ้างอิงกระแส")
                        (buttons+inputs).forEach { it.isEnabled=true }
                        inputs.first().error="บันทึกข้อมูลอ้างอิงไม่ได้"
                    }
                }
            }.start()
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { save(false) }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { save(true) }
    }
    private fun flowBridgeMenu(sceneId:String,frame:File,prompt:String,onBack:()->Unit={}) {
        choiceMenu("$sceneId • เตรียมภาพและส่งไป Flow",listOf("🎬 ส่งภาพและคำสั่งไป Flow","📋 คัดลอกคำสั่ง Flow","🖼 บันทึกภาพลงเครื่อง","🔗 เปิด Google Flow"),onCancel=onBack) { action ->
            runCatching {
                when(action) {
                    0 -> {
                        val bridge=SmartFlowBridge(this)
                        val prepared=bridge.prepare(frame,sceneId,prompt)
                        check(copyCommand(prompt,false)) { "คัดลอกคำสั่ง Flow ไม่สำเร็จ" }
                        bridge.send(prepared)
                    }
                    1 -> copyCommand(prompt)
                    2 -> {
                        val bridge=SmartFlowBridge(this)
                        val prepared=bridge.prepare(frame,sceneId,prompt)
                        bridge.save(prepared)
                        notice("บันทึกภาพ $sceneId ลงคลังแล้ว")
                    }
                    3 -> SmartFlowBridge(this).open()
                }
            }.onFailure { notice(it.message ?: "เปิดหน้าส่งภาพและคำสั่งไป Flow ไม่สำเร็จ") }
        }
    }
    private fun socialShortScenes(post:JSONObject,kind:String) {
        val scenes=post.getJSONArray("scenes")
        choiceMenu(if(kind=="image") "คำสั่งสร้างภาพ" else "คำสั่งสร้างวิดีโอ Flow",(0 until scenes.length()).map { "SC%02d • 8 วินาที".format(it+1) },onCancel={ socialShortShow(post) }) { n ->
            if(kind=="flow") choiceMenu("SC%02d • FLOW".format(n+1),listOf("คัดลอกคำสั่ง Flow","นำเข้า MP4","🎬 เตรียมภาพและส่งไป Flow"),onCancel={ socialShortScenes(post,kind) }) { action ->
                if(action==0) socialShortPrompt(scenes.getJSONObject(n).getString("flow_prompt")) { socialShortScenes(post,kind) }
                else if(action==1) socialShortImport(post,n,"video")
                else flowBridgeMenu("SC%02d".format(n+1),socialShortMedia(post,n,"image"),scenes.getJSONObject(n).getString("flow_prompt")) { socialShortScenes(post,kind) }
            }
            else socialShortScene(post,n)
        }
    }
    private fun socialShortScene(post:JSONObject,index:Int) {
        val scene=post.getJSONArray("scenes").getJSONObject(index)
        choiceMenu("SC%02d • IMAGE".format(index+1),listOf("คัดลอกคำสั่ง IMAGE","ส่งคำสั่งและ MASTER ไป ChatGPT","นำเข้าภาพฉาก"),onCancel={ socialShortScenes(post,"image") }) { n ->
            if(n==0) socialShortPrompt(scene.getString("image_prompt")) { socialShortScene(post,index) }
            else if(n==2) socialShortImport(post,index,"image")
            else runCatching {
                val id=UUID.fromString(post.getString("id")).toString()
                val name=post.getString("referenceFile")
                require(name in listOf("MASTER.jpg","MASTER.png","MASTER.webp"))
                val file=File(File(socialShortDir,id),name)
                val hash=post.getString("referenceSha256")
                require(file.isFile && MasterLibrary.digest(file.readBytes())==hash) { "MASTER ไม่ตรงต้นฉบับ" }
                shareImageCommand(scene.getString("image_prompt"),listOf("PIA_MASTER" to file),lockedMasterDigests=mapOf("PIA_MASTER" to hash))
            }.onFailure { showMenuNotice(it.message ?: "ส่งภาพไม่ได้") { socialShortScene(post,index) } }
        }
    }
    private fun socialShortFolder(post:JSONObject):File = File(socialShortDir,UUID.fromString(post.getString("id")).toString())
    private fun socialShortMedia(post:JSONObject,index:Int,kind:String):File {
        require(index in 0 until post.getJSONArray("scenes").length())
        require(kind=="image" || kind=="video")
        return File(socialShortFolder(post),"SC%02d.%s".format(index+1,if(kind=="image") "img" else "mp4"))
    }
    private val socialShortMediaPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val pending=prefs.getString("social_short_media_pending",null)
        prefs.edit().remove("social_short_media_pending").commit()
        if(uri!=null && pending!=null) {
            runCatching {
                val request=JSONObject(pending)
                val folder=File(socialShortDir,UUID.fromString(request.getString("id")).toString())
                val post=GeminiStoryFiles.read(File(folder,"draft.json"))
                val index=request.getInt("index")
                val kind=request.getString("kind")
                val target=socialShortMedia(post,index,kind)
                val back:()->Unit={ if(kind=="image") socialShortScene(post,index) else socialShortScenes(post,"flow") }
                AlertDialog.Builder(this).setTitle("ตรวจไฟล์ก่อนนำเข้า").setMessage(displayName(uri)+" → SC"+(index+1)+" • "+kind)
                    .setPositiveButton("นำเข้า") { _,_ ->
                        val progress=AlertDialog.Builder(this).setMessage("กำลังตรวจและบันทึกไฟล์…").setCancelable(false).showDirector()
                        Thread {
                            val result=runCatching {
                                val temp=File.createTempFile("media-",".pending",folder)
                                try {
                                    contentResolver.openInputStream(uri)!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
                                    require(temp.length()>0) { "ไฟล์ว่าง" }
                                    if(kind=="image") {
                                        val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
                                        android.graphics.BitmapFactory.decodeFile(temp.path,bounds)
                                        require(bounds.outWidth>0 && bounds.outHeight>0) { "อ่านภาพไม่ได้" }
                                    } else {
                                        val info=EpisodeMedia.inspect(temp)
                                        require(info.durationMs>=8000) { "คลิปต้องยาวอย่างน้อย 8 วินาที" }
                                    }
                                    if(target.exists()) archiveVersion(target,folder,"SC"+(index+1),kind)
                                    check(temp.renameTo(target)) { "บันทึกไฟล์ไม่ได้" }
                                } finally { temp.delete() }
                            }
                            runOnUiThread { if(!isFinishing && !isDestroyed) { progress.dismiss(); result.onSuccess { back() }.onFailure { showMenuNotice(it.message ?: "นำเข้าไม่สำเร็จ") { back() } } } }
                        }.start()
                    }.setNegativeButton("ย้อนกลับ") { _,_ -> back() }.showNavigationDirector { back() }
            }.onFailure { notice(it.message ?: "เปิดงานคลิปไม่ได้") }
        }
    }
    private fun socialShortImport(post:JSONObject,index:Int,kind:String) {
        prefs.edit().putString("social_short_media_pending",JSONObject().put("id",post.getString("id")).put("index",index).put("kind",kind).toString()).commit()
        socialShortMediaPicker.launch(arrayOf(if(kind=="image") "image/*" else "video/mp4"))
    }
    private fun socialShortExport(post:JSONObject) {
        if(EpisodeRenderService.running) return showMenuNotice("มีงานรวมวิดีโอกำลังทำอยู่") { socialShortShow(post) }
        runCatching {
            val count=post.getJSONArray("scenes").length()
            require(post.getInt("seconds")==count*8)
            val clips=JSONArray()
            val hashes=JSONArray()
            for(i in 0 until count) {
                val file=socialShortMedia(post,i,"video")
                require(file.isFile) { "ยังไม่มี MP4 ซีน "+(i+1) }
                clips.put(file.path)
                hashes.put(EpisodeMedia.digest(file))
            }
            val job=File(socialShortFolder(post),"exports/"+System.currentTimeMillis()+"_"+UUID.randomUUID())
            check(job.mkdirs())
            val spec=JSONObject().put("short_social",true).put("clips",clips).put("short_hashes",hashes)
                .put("duration_ms",post.getInt("seconds")*1000L).put("fps",30).put("bitrate",8000000)
                .put("fingerprint",job.name).put("filename","DIRECTOR_X_SHORT_"+post.getInt("seconds")+"s.mp4")
            File(job,"spec.json").writeText(spec.toString())
            androidx.core.content.ContextCompat.startForegroundService(this,Intent(this,EpisodeRenderService::class.java).putExtra("job",job.path))
            showMenuNotice("เริ่มรวมคลิปแล้ว • ดูความคืบหน้าในผลงานส่งออก") { socialShortShow(post) }
        }.onFailure { showMenuNotice(it.message ?: "รวมคลิปไม่ได้") { socialShortShow(post) } }
    }
    private fun socialShortExports(post:JSONObject) {
        val jobs=File(socialShortFolder(post),"exports").listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.name }.orEmpty()
        if(jobs.isEmpty()) return showMenuNotice("ยังไม่มีผลงานส่งออก") { socialShortShow(post) }
        choiceMenu("ผลงานส่งออก",jobs.map { readMovieState(it).optString("message","รอเริ่มงาน")+" • "+readMovieState(it).optInt("progress")+"%" },onCancel={ socialShortShow(post) }) { i ->
            val job=jobs[i]
            if(readMovieState(job).optString("state")!="complete") return@choiceMenu showRenderProgress(job,"รวมคลิปสั้น","กลับเมนูผลงานส่งออกเพื่อเปิดหรือบันทึก MP4")
            choiceMenu("คลิปที่รวมแล้ว",listOf("เปิดดู","บันทึก MP4"),onCancel={ socialShortExports(post) }) { n ->
                if(n==0) playMediaFile(File(job,"output.mp4"),post.optString("title"))
                else { prefs.edit().putString("movie_download_job",job.path).apply(); movieDownloadPicker.launch("DIRECTOR_X_SHORT_"+post.getInt("seconds")+"s.mp4") }
            }
        }
    }
    private fun socialShortPrompt(command:String,back:()->Unit) {
        AlertDialog.Builder(this).setMessage(command)
            .setPositiveButton("คัดลอก") { _,_ -> copyCommand(command,false); back() }
            .setNegativeButton("ย้อนกลับ") { _,_ -> back() }.showNavigationDirector { back() }
    }
    private fun socialPostMenu() {
        val categories = SocialPostContract.shareCategories
        choiceMenu("8. ภาพโพสต์และแคปชั่น",categories + listOf("กำหนดหัวข้อเอง","สุ่มหัวข้ออัจฉริยะ","ประวัติภาพโพสต์","สถิติและวิเคราะห์โพสต์","ตั้งค่าสมอง AI","เปิดโพสต์ล่าสุด")) { index ->
            when(index) {
                17 -> socialPostHistory()
                18 -> socialPostStats()
                19 -> socialBrainMenu()
                20 -> openLatestSocialPost()
                15 -> {
                    val input=EditText(this).apply { hint="ระบุหัวข้อ"; setSingleLine(false) }
                    AlertDialog.Builder(this).setTitle("กำหนดหัวข้อเอง").setView(input)
                        .setPositiveButton("ต่อไป") { _,_ ->
                            val topic=input.text.toString().trim()
                            if(topic.isBlank()) socialPostMenu() else socialPostSize(topic)
                        }.setNegativeButton("ย้อนกลับ") { _,_ -> socialPostMenu() }
                        .showNavigationDirector { socialPostMenu() }
                }
                16 -> {
                    socialPostSize(SocialPostContract.smartCategory(SocialPostContract.read(socialHistory)))
                }
                else -> socialPostSize(categories[index])
            }
        }
    }
    private fun socialBrainMenu() {
        val brain=SocialIntelligence(this)
        choiceMenu("20. ตั้งค่าสมอง AI",listOf("เลือกผู้คิดเนื้อหา","เลือกผู้ตรวจสอบ","สถานะโครงการและโมเดล","คืนค่าอัตโนมัติ","เลือกโมเดลผู้คิด","เลือกโมเดลผู้ตรวจ","วิเคราะห์ผลตอบรับ\nและรายได้","ทดสอบ API รายโครงการ","เปรียบเทียบประสิทธิภาพ AI ภาษาไทย","ดูผลเปรียบเทียบ AI","นำเข้าผลอ้างอิง ChatGPT"),onCancel={ socialPostMenu() }) { index ->
            when(index) {
                0,1 -> {
                    val role=if(index==0) "writer" else "reviewer"
                    val providers=StoryProvider.activeProviders
                    choiceMenu("เลือก AI",listOf("อัตโนมัติ")+providers.map { it.label },onCancel={ socialBrainMenu() }) { choice ->
                        brain.choose(role,if(choice==0) "auto" else providers[choice-1].id)
                        socialBrainMenu()
                    }
                }
                2 -> showMenuNotice(brain.status()+"\n"+brain.routes().joinToString("\n") { it.label()+" • "+brain.health(it) }) { socialBrainMenu() }
                3 -> { brain.choose("writer","auto"); brain.choose("reviewer","auto"); socialBrainMenu() }
                4,5 -> {
                    val role=if(index==4) "writer" else "reviewer"
                    val models=brain.routes().filter { brain.selection(role)=="auto" || it.provider.id==brain.selection(role) }.map { it.model }.distinct()
                    choiceMenu("เลือกโมเดล",listOf("อัตโนมัติ")+models,onCancel={ socialBrainMenu() }) { n -> brain.chooseModel(role,if(n==0) "" else models[n-1]); socialBrainMenu() }
                }
                6 -> showMenuNotice(SocialEngagementLearning.report(SocialPostContract.read(socialHistory))) { socialBrainMenu() }
                7,8 -> socialBrainTest(index==8)
                10 -> socialBenchmarkImport()
                else -> socialBenchmarkResults()
            }
        }
    }
    private val socialBenchmarkDir get()=File(filesDir,"social_benchmark_1336").apply { mkdirs() }
    private fun socialBrainTest(benchmark:Boolean) {
        val brain=SocialIntelligence(this)
        val routes=brain.routes()
        if(routes.isEmpty()) return showMenuNotice("ยังไม่มี API ที่ตั้งค่าและอนุญาต") { socialBrainMenu() }
        choiceMenu(if(benchmark) "เปรียบเทียบประสิทธิภาพ AI ภาษาไทย" else "ทดสอบ API รายโครงการ",routes.map { it.label()+" • "+brain.health(it) },onCancel={ socialBrainMenu() }) { index ->
            val route=routes[index]
            AlertDialog.Builder(this).setTitle(route.label())
                .setMessage("เรียก API จริงสูงสุด 1 คำขอ อาจมีค่าใช้จ่าย ไม่เผยแพร่โพสต์")
                .setPositiveButton("ทดสอบ") { _,_ -> runSocialBrainTest(brain,route,benchmark) }
                .setNegativeButton("ย้อนกลับ") { _,_ -> socialBrainMenu() }.showNavigationDirector { socialBrainMenu() }
        }
    }
    private fun runSocialBrainTest(brain:SocialIntelligence,route:SocialIntelligence.Route,benchmark:Boolean) {
        val stopped=java.util.concurrent.atomic.AtomicBoolean(false)
        val active=java.util.concurrent.atomic.AtomicReference<StoryTextClient?>(null)
        val message=TextView(this).apply { text=route.label(); textSize=DirectorUiMetrics.CARD_TITLE; setPadding(dp(16),dp(16),dp(16),dp(16)) }
        val dialog=AlertDialog.Builder(this).setTitle("กำลังทดสอบ API").setView(message)
            .setNegativeButton("ยกเลิก",null).showNavigationDirector { socialBrainMenu() }
        dialog.setOnDismissListener { stopped.set(true); active.getAndSet(null)?.cancel() }
        Thread {
            val result=runCatching {
                if(benchmark) {
                    val row=brain.benchmark(route,{ stopped.get() },active)
                    if(stopped.get()) throw java.util.concurrent.CancellationException()
                    GeminiStoryFiles.write(File(socialBenchmarkDir,UUID.randomUUID().toString()+".json"),row)
                    "บันทึกผลจริงแล้ว • รอประเมินโดยผู้ใช้"
                } else brain.probe(route,{ stopped.get() },active)
            }
            runOnUiThread {
                if(stopped.get() || !dialog.isShowing || isFinishing || isDestroyed) return@runOnUiThread
                dialog.dismiss()
                showMenuNotice(result.getOrElse { "ทดสอบไม่สำเร็จ • ตรวจการตั้งค่าและโควตา" }) { if(benchmark) socialBenchmarkResults() else socialBrainMenu() }
            }
        }.start()
    }
    private fun socialBenchmarkImport() {
        val input=EditText(this).apply { hint="วาง JSON samples จาก ChatGPT"; minLines=4 }
        val panel=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(16),dp(8),dp(16),dp(8))
            addView(TextView(this@StudioActivity).apply { text="ใช้คำสั่งเดียวกับชุดทดสอบ เปรียบเทียบประสิทธิภาพ AI ภาษาไทย แล้วนำผล JSON กลับมาวาง ระบบจะระบุว่าเป็นข้อมูลจากผู้ใช้ ไม่ใช่ผล API ที่ยืนยันแล้ว" })
            addView(Button(this@StudioActivity).apply {
                text="คัดลอกคำสั่งทดสอบ AI"
                setOnClickListener {
                    val clipboard=getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("เปรียบเทียบประสิทธิภาพ AI ภาษาไทย",SocialThaiBenchmark.prompt))
                }
            })
            addView(input)
        }
        val dialog=AlertDialog.Builder(this).setTitle("นำเข้าผลอ้างอิง ChatGPT")
            .setView(ScrollView(this).apply { addView(panel) })
            .setPositiveButton("บันทึก",null).setNegativeButton("ย้อนกลับ") { _,_ -> socialBrainMenu() }
            .showNavigationDirector { socialBrainMenu() }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            runCatching {
                val row=IntelligenceBenchmark.importReference(input.text.toString(),System.currentTimeMillis())
                GeminiStoryFiles.write(File(socialBenchmarkDir,UUID.randomUUID().toString()+".json"),row)
            }.onSuccess { dialog.dismiss(); socialBenchmarkResults() }
                .onFailure { input.error="ต้องเป็น JSON samples 3 ข้อตามชุดทดสอบเดิม หรือบันทึกไม่สำเร็จ" }
        }
    }
    private fun socialBenchmarkResults() {
        val rows=socialBenchmarkDir.listFiles()?.filter { it.extension=="json" }?.sortedByDescending { it.lastModified() }.orEmpty()
            .mapNotNull { file -> runCatching { file to GeminiStoryFiles.read(file) }.getOrNull() }
        if(rows.isEmpty()) return showMenuNotice("ยังไม่มีผลทดสอบจริง") { socialBrainMenu() }
        choiceMenu("ผล เปรียบเทียบประสิทธิภาพ AI ภาษาไทย",rows.map { (_,row) -> row.optString("provider")+" • "+row.optString("model")+" • Project "+row.optInt("slot")+" • "+(if(row.has("humanScore")) row.optInt("humanScore").toString()+"/100" else "รอประเมิน") },onCancel={ socialBrainMenu() }) { index ->
            val (file,row)=rows[index]
            val samples=row.getJSONArray("samples")
            val detail=SocialThaiBenchmark.topics.mapIndexed { i,topic -> topic+"\n"+samples.getString(i) }.joinToString("\n\n")
            val comparison=rows.map { it.second }.filter { it !== row && it.optString("provenance")=="user_supplied_reference" && IntelligenceBenchmark.comparable(row,it) }.firstOrNull()?.let { "\nเทียบผลอ้างอิงที่ผู้ใช้นำเข้า: "+IntelligenceBenchmark.comparison(row,it) }.orEmpty()
            val input=EditText(this).apply { hint="คะแนนภาษาไทยและความคิดสร้างสรรค์ 0–100"; inputType=android.text.InputType.TYPE_CLASS_NUMBER; if(row.has("humanScore")) setText(row.optInt("humanScore").toString()) }
            val panel=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(16),dp(8),dp(16),dp(8)); addView(TextView(this@StudioActivity).apply { text=detail+"\n\n"+(if(row.has("elapsedMs")) "เวลา "+row.optLong("elapsedMs")+" ms\n" else "ผลอ้างอิงจากผู้ใช้ • ไม่ยืนยันแหล่งที่มา\n")+IntelligenceBenchmark.summary(row)+comparison; textSize=DirectorUiMetrics.CARD_TITLE }); addView(input) }
            val dialog=AlertDialog.Builder(this).setTitle("ประเมินผลด้วยตนเอง").setView(ScrollView(this).apply { addView(panel) })
                .setPositiveButton("บันทึกคะแนน",null).setNegativeButton("ย้อนกลับ") { _,_ -> socialBenchmarkResults() }.showNavigationDirector { socialBenchmarkResults() }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val score=input.text.toString().toIntOrNull()
                if(score==null || score !in 0..100) { input.error="กรอกคะแนน 0–100"; return@setOnClickListener }
                runCatching { GeminiStoryFiles.write(file,row.put("humanScore",score).put("humanReview","manual")) }
                    .onSuccess { dialog.dismiss(); socialBenchmarkResults() }.onFailure { input.error="บันทึกไม่สำเร็จ" }
            }
        }
    }
    private val socialFields get() = SocialPostContract.fields
    private val socialHistory get() = File(filesDir,"social_posts").apply { mkdirs() }
    private fun socialPostSize(topic: String) {
        choiceMenu("เลือกขนาดภาพ • "+topic,listOf("4:5 • 1080 × 1350","1:1 • 1080 × 1080")) { size ->
            generateSocialPost(topic,size)
        }
    }
    private fun generateSocialPost(topic: String,size: Int) {
        if(apiCreative) return creativePost(topic,size)
        val checkpoint=SocialWriterCheckpoint(File(filesDir,"social_recovery_1338/writer.json"))
        val job=SocialPostJob(File(filesDir,"social_recovery_1339/job.json"))
        val pending=runCatching { job.read()!=null }.getOrDefault(true)
        if(checkpoint.read()!=null || pending) {
            AlertDialog.Builder(this).setTitle("พบผลผู้สร้างที่ยังตรวจไม่เสร็จ")
                .setMessage("ทำต่อจะใช้ผลเดิมเฉพาะเมื่อหัวข้อ ขนาด ประวัติ และ API ตรงกัน หากไม่ตรงจะสร้างใหม่")
                .setPositiveButton("ทำต่อ") { _,_ -> runSocialPostGeneration(topic,size,checkpoint) }
                .setNeutralButton("สร้างใหม่") { _,_ -> checkpoint.clear(); job.clear(); runSocialPostGeneration(topic,size,checkpoint) }
                .setNegativeButton("ย้อนกลับ") { _,_ -> socialPostSize(topic) }.showNavigationDirector { socialPostSize(topic) }
        } else runSocialPostGeneration(topic,size,checkpoint)
    }
    private fun runSocialPostGeneration(topic:String,size:Int,checkpoint:SocialWriterCheckpoint) {
        val brain=SocialIntelligence(this)
        val recoverableFinal=runCatching {
            val previous=SocialPostContract.read(socialHistory)
            SocialPostJob(File(filesDir,"social_recovery_1339/job.json"))
                .recoverFinal(topic,size,SocialPostJob.historyKey(previous),previous)!=null
        }.getOrDefault(false)
        if(!recoverableFinal && brain.routes().isEmpty()) {
            AlertDialog.Builder(this).setTitle("ยังไม่ได้ตั้งค่า API สำหรับสร้างเนื้อหา")
                .setPositiveButton("ตั้งค่า API") { _,_ -> socialBrainMenu() }
                .setNegativeButton("ย้อนกลับ") { _,_ -> socialPostSize(topic) }.showNavigationDirector { socialPostSize(topic) }
            return
        }
        val stopped=java.util.concurrent.atomic.AtomicBoolean(false)
        val active=java.util.concurrent.atomic.AtomicReference<StoryTextClient?>(null)
        val started=android.os.SystemClock.elapsedRealtime()
        val panel=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            gravity=Gravity.CENTER
            setPadding(dp(20),dp(20),dp(20),dp(16))
            background=backdrop(Color.rgb(7,31,59),navy,cyan)
        }
        fun statusLabel(value: String, sizeSp: Float, color: Int)=TextView(this).apply {
            text=value; textSize=sizeSp; setTextColor(color); gravity=Gravity.CENTER
            setPadding(0,dp(8),0,dp(8))
        }
        panel.addView(statusLabel("ภาพโพสต์และแคปชั่น • HYBRID",20f,gold))
        val postPercent=statusLabel("ความคืบหน้า 0%",16f,Color.WHITE)
        panel.addView(postPercent)
        val postBar=RainbowStoryProgress(this)
        panel.addView(postBar,LinearLayout.LayoutParams(-1,dp(14)))
        val stage=statusLabel("HYBRID กำลังวางแผน",16f,Color.WHITE)
        panel.addView(stage)
        fun socialProgress(state:JSONObject?,label:String) {
            val name=state?.optString("state").orEmpty()
            val percent=when(name) {
                "WRITER_COMPLETED","REPAIR_REQUIRED","REPAIR_COMPLETED" -> 20
                "KOTLIN_VALIDATED","REVIEWER_RUNNING" -> 40
                "REVIEWER_COMPLETED" -> 60
                "FINAL_RESULT_READY" -> 80
                "POST_SAVED","COMPLETED" -> 100
                else -> 0
            }
            val color=when(name) {
                "REPAIR_REQUIRED" -> gold
                "REVIEWER_RUNNING" -> Color.rgb(158,115,231)
                "POST_SAVED","COMPLETED" -> Color.rgb(105,225,165)
                "RECOVERY_REQUIRED","CANCELLED" -> Color.rgb(220,80,80)
                else -> cyan
            }
            postPercent.text="ความคืบหน้า $percent%"
            postBar.show(percent,percent<100 && name !in setOf("RECOVERY_REQUIRED","CANCELLED"),color)
            fun metric(key:String)=if(state?.has(key)==true) state.optLong(key).toString() else "—"
            stage.text="$label\nคำขอ ${metric("clientCallsLifetime")}/7 • HTTP POST ${metric("httpPostsLifetime")}"
        }
        val elapsed=statusLabel("0 วินาที",14f,Color.WHITE)
        panel.addView(elapsed)
        val progress=AlertDialog.Builder(this).setView(ScrollView(this).apply { addView(panel) }).showNavigationDirector { socialPostSize(topic) }
        panel.addView(Button(this).apply {
            text="ยกเลิกการสร้าง"; isAllCaps=false; setTextColor(Color.WHITE)
            backgroundTintList=null; background=backdrop(Color.rgb(8,75,114),navy,cyan)
            setOnClickListener { progress.cancel() }
        },LinearLayout.LayoutParams(-1,-2))
        progress.setOnDismissListener { stopped.set(true); active.getAndSet(null)?.cancel() }
        val timer=object: Runnable { override fun run() {
            if(!progress.isShowing) return
            elapsed.text=((android.os.SystemClock.elapsedRealtime()-started)/1000).toString()+" วินาที"
            storyUiHandler.postDelayed(this,1000)
        } }
        storyUiHandler.post(timer)
        Thread {
            val result=runCatching {
                val previous=SocialPostContract.read(socialHistory)
                val job=SocialPostJob(File(filesDir,"social_recovery_1339/job.json"))
                val history=SocialPostJob.historyKey(previous)
                val restored=job.recoverFinal(topic,size,history,previous)
                val post=restored ?: run {
                    job.begin(topic,size,history)
                    val answer=brain.generate(topic,size,previous,{ stopped.get() },active,checkpoint,job) { current ->
                        val state=job.read()
                        runOnUiThread { if(progress.isShowing) socialProgress(state,current) }
                    }
                    job.finalResult(answer)
                }
                if(!stopped.get()) {
                    persistNewSocialPost(post)
                    job.markSaved()
                    checkpoint.clear()
                    job.markCompleted()
                    val state=job.read()
                    runOnUiThread { if(progress.isShowing) socialProgress(state,"บันทึกงานสำเร็จ") }
                    job.clear()
                }
                post
            }
            runOnUiThread {
                if(stopped.get() || !progress.isShowing || isFinishing || isDestroyed) return@runOnUiThread
                active.set(null); progress.dismiss()
                result.onSuccess { showSocialPost(it) }.onFailure { error ->
                    val reason=if(error is StoryHttpFailure) "HTTP "+error.status+" • "+StoryApiProbe.error(error) else error.message?.take(180) ?: "กรุณาลองใหม่"
                    AlertDialog.Builder(this).setTitle("ภาพโพสต์และแคปชั่นไม่สำเร็จ").setMessage(reason+"\nหากมีผลผู้สร้างที่บันทึกไว้ สามารถทำต่อได้")
                        .setPositiveButton("ทำต่อ") { _,_ -> generateSocialPost(topic,size) }
                        .setNegativeButton("ย้อนกลับ") { _,_ -> socialPostSize(topic) }.showNavigationDirector { socialPostSize(topic) }
                }
            }
        }.start()
    }
    private fun showSocialPost(source: JSONObject) {
        val post=JSONObject(source.toString())
        val fingerprint=SocialPostContract.contentFingerprint(post)
        val topic=post.optString("topic")
        val size=post.optInt("size")
        val dimensions=SocialPostContract.dimensions(size)
        val caption=SocialPostContract.savedCaption(post)
        val labels=listOf("ข้อความบนภาพ","เสื้อผ้า","ท่าทางและสีหน้า","สถานที่","มุมกล้อง","แสง","ตัวอักษร")
        val prompt=if(post.optString("engine")==CreativeMode.API) "FACE-ONLY MASTER นายเปีย บ้านคลองขุด • $dimensions • รักษาใบหน้าและสีผิวเดิม\n"+post.getString("image_prompt") else "สร้างภาพถ่ายสมจริง 1 ภาพ $dimensions จัดองค์ประกอบใหม่ ไม่ยืดภาพ ใช้เฉพาะ MASTER ใบหน้าต้นฉบับนายเปีย บ้านคลองขุด รักษาใบหน้าและสีผิว ลายน้ำ นายเปีย บ้านคลองขุด เท่านั้น ห้ามเพิ่มโลโก้แพลตฟอร์ม ไม่สร้างวิดีโอ\n"+
            listOf("quote","outfit","pose","location","camera","lighting","typography").zip(labels).joinToString("\n") { (key,label) -> label+": "+post.optString(key) }
        val panel=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(16),dp(16),dp(16),dp(12))
            background=backdrop(Color.rgb(7,31,59),navy,cyan)
        }
        val dialog=AlertDialog.Builder(this).setView(ScrollView(this).apply { addView(panel) })
            .showNavigationDirector { socialPostMenu() }
        fun label(value: String, heading: Boolean=false) {
            panel.addView(TextView(this).apply {
                text=value; textSize=if(heading) DirectorUiMetrics.SECTION else DirectorUiMetrics.CARD_TITLE
                setTextColor(if(heading) gold else Color.WHITE)
                if(heading) setTypeface(null,Typeface.BOLD)
                setTextIsSelectable(!heading)
                setPadding(0,dp(6),0,dp(10))
            })
        }
        fun action(value: String, from: Int, to: Int, enabled: Boolean=true, run: ()->Unit) {
            panel.addView(Button(this).apply {
                text=value; isAllCaps=false; textSize=DirectorUiMetrics.MENU; setTextColor(Color.WHITE)
                minimumHeight=dp(52); backgroundTintList=null
                background=backdrop(from,to,cyan)
                isEnabled=enabled
                alpha=if(enabled) 1f else 0.55f
                setOnClickListener { run() }
            },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(8) })
        }
        label("ภาพโพสต์และแคปชั่น",true)
        label(dimensions+" • โพสต์ "+fingerprint.take(12)+"\n"+SocialPostContract.historyDate(post))
        if(post.optString("referenceSha256").isBlank()) label("โพสต์เก่า • ไม่มีหลักฐาน MASTER ต้นฉบับ ไม่สามารถส่งภาพเดิมได้")
        label("ข้อความบนภาพ",true)
        label(post.optString("quote"))
        action("🖼️ ส่งสร้างภาพ",Color.rgb(0,67,165),Color.rgb(80,35,160),enabled=post.optString("referenceSha256").isNotBlank()) {
            runCatching { SocialPostContract.save(socialHistory,post) }.onSuccess {
                dialog.dismiss()
                chooseSocialImageApp(post,prompt)
            }.onFailure { Toast.makeText(this,it.message ?: "บันทึกโพสต์ไม่สำเร็จ",Toast.LENGTH_LONG).show() }
        }
        action("📋 คัดลอกแคปชั่นพร้อมแฮชแท็ก",Color.rgb(8,112,164),Color.rgb(5,59,112)) {
            if(copyCommand(caption,false)) Toast.makeText(this,"คัดลอกแคปชั่นแล้ว",Toast.LENGTH_SHORT).show()
        }
        label("แคปชั่นพร้อมแฮชแท็ก",true)
        label(caption)
        action("🔄 สร้างใหม่",Color.rgb(104,55,164),Color.rgb(54,29,105)) { dialog.dismiss(); generateSocialPost(topic,size) }
        action("◀ ย้อนกลับ",Color.rgb(8,75,114),navy) { dialog.cancel() }
        panel.addView(TextView(this).apply {
            text=SocialPostContract.engineLabel(post)+if(post.optString("engine")=="Hybrid" && post.has("creativeCalls")) "\nจำนวนครั้งที่เรียก AI สร้างเนื้อหา: "+post.optInt("creativeCalls") else ""
            if(post.has("writerModel")) text=text.toString()+"\nผู้สร้าง: "+post.optString("writerProvider")+" / "+post.optString("writerModel")+" • Project "+post.optInt("writerSlot")+"\nผู้ตรวจ: "+post.optString("reviewerProvider")+" / "+post.optString("reviewerModel")+" • Project "+post.optInt("reviewerSlot")+"\nเวลา: "+post.optLong("processingMs")+" ms\nHTTP POST: "+post.optLong("httpAttempts")+"\nคะแนนประเมินข้อความโดย AI: "+post.optInt("reviewScore")+"/100 (ยังไม่ได้ตรวจภาพจริงหรือยอดแชร์)\n"+post.optString("reviewReason")
            if(post.has("editorialScore")) text=text.toString()+"\nคะแนนตรวจรูปแบบ "+post.optInt("editorialScore")+"/100 (ไม่ใช่ยอดแชร์คาดการณ์)"
            textSize=DirectorUiMetrics.STATUS; gravity=Gravity.CENTER; setTextColor(Color.rgb(143,231,180)); setPadding(0,dp(12),0,0)
        })
    }
    private fun socialPostStats() {
        val posts=SocialPostContract.read(socialHistory)
        val counts=SocialPostContract.shareCategories.map { category ->
            val rate=SocialPostContract.shareRate(posts,category)
            category+" : "+posts.count { it.optString("topic")==category }+" โพสต์ • "+(rate?.let { "%.2f%%".format(it*100) } ?: "ยังไม่มีข้อมูลแชร์")
        }
        val options=listOf("บันทึกยอดตอบรับจากโพสต์จริง","ดูสรุปอัตราแชร์","ทดสอบ Hybrid 100 โพสต์ (ใช้ API)","ดูและส่งออกผลตรวจการทำงานจริงของ AI")
        choiceMenu("สถิติและวิเคราะห์โพสต์",options,onCancel={ socialPostMenu() }) { index ->
            if(index==0) {
                if(posts.isEmpty()) showMenuNotice("ยังไม่มีประวัติภาพโพสต์") { socialPostStats() }
                else choiceMenu("เลือกโพสต์เพื่อบันทึกยอด",posts.map { it.optString("title") },onCancel={ socialPostStats() }) { editSocialEngagement(posts[it]) }
            } else if(index==2) confirmSocialAudit() else if(index==3) socialAuditResults() else showMenuNotice("ประวัติการสร้างทั้งหมด "+posts.size+" โพสต์\nอัตราแชร์ = ยอดแชร์ / ยอดเข้าถึง (ข้อมูลกรอกเอง)\n"+counts.joinToString("\n")) { socialPostStats() }
        }
    }
    private fun socialAuditResults() {
        val posts=SocialPostContract.read(File(filesDir,"social_audit_1339")).sortedBy { it.optInt("auditIndex",-1) }
        val report=SocialPostContract.auditReport(posts,1339)
        val count=report.getInt("acceptedCount")
        val options=listOf("สรุปผล "+count+"/100","ส่งออก JSON สำหรับตรวจคุณภาพ")+
            posts.map { "%03d. %s • %s".format(it.optInt("auditIndex")+1,it.optString("topic"),it.optString("quote")) }
        choiceMenu("ผลตรวจการทำงานจริงของ AI",options,onCancel={ socialPostStats() }) { index ->
            when(index) {
                0 -> showMenuNotice("ผ่านเกณฑ์อัตโนมัติ "+count+"/100\n"+report.getJSONObject("categoryCounts").toString(2)+"\nยังต้องตรวจภาษาไทยและความหมายโดยคน") { socialAuditResults() }
                1 -> runCatching {
                    val export=File(cacheDir,"scene_reference_exports/"+UUID.randomUUID()+"/DIRECTOR-X-Live-Audit-1339.json")
                    check(export.parentFile!!.mkdirs())
                    export.writeText(report.toString(2),Charsets.UTF_8)
                    val uri=FileProvider.getUriForFile(this,"$packageName.fileprovider",export)
                    val intent=Intent(Intent.ACTION_SEND).apply {
                        type="application/json"; putExtra(Intent.EXTRA_STREAM,uri)
                        clipData=ClipData.newUri(contentResolver,"Live AI Audit",uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(intent,"ส่งออกผลตรวจการทำงานจริงของ AI"))
                }.onFailure { showMenuNotice(it.message ?: "ส่งออกไม่สำเร็จ") { socialAuditResults() } }
                else -> {
                    val post=posts[index-2]
                    showMenuNotice(listOf("หมวด: "+post.optString("topic"),"คำคม: "+post.optString("quote"),"แคปชั่น: "+post.optString("caption"),"แนวคิด: "+post.optString("creativeTheme"),"สถานที่: "+post.optString("location"),"ท่าทาง: "+post.optString("pose"),"คะแนนรูปแบบ: "+post.optInt("editorialScore"),"จำนวนครั้งที่เรียก AI สร้างเนื้อหา: "+post.optInt("creativeCalls")).joinToString("\n\n")) { socialAuditResults() }
                }
            }
        }
    }
    private fun confirmSocialAudit() {
        AlertDialog.Builder(this).setTitle("ทดสอบ Hybrid 100 โพสต์")
            .setMessage("ใช้ผู้ให้บริการ AI ที่ตั้งค่าไว้จริง อาจเรียกสร้างเนื้อหาสูงสุด 500 ครั้งต่อการทดสอบหนึ่งรอบ (รวม Fallback)และมีค่าใช้จ่าย เก็บผลแยกจากประวัติโพสต์ ไม่เผยแพร่โพสต์ สามารถยกเลิกหรือทำต่อได้")
            .setPositiveButton("เริ่ม / ทำต่อ") { _,_ -> runSocialAudit() }
            .setNegativeButton("ย้อนกลับ") { _,_ -> socialPostStats() }.showNavigationDirector { socialPostStats() }
    }
    private fun runSocialAudit() {
        val brain=SocialIntelligence(this)
        if(brain.routes().isEmpty()) return showMenuNotice("ยังไม่ได้ตั้งค่า API สำหรับทดสอบ") { socialPostStats() }
        val directory=File(filesDir,"social_audit_1339").apply { mkdirs() }
        val stopped=java.util.concurrent.atomic.AtomicBoolean(false)
        val active=java.util.concurrent.atomic.AtomicReference<StoryTextClient?>(null)
        val message=TextView(this).apply { text="กำลังตรวจผลทดสอบเดิม"; textSize=DirectorUiMetrics.CARD_TITLE; setPadding(dp(16),dp(16),dp(16),dp(16)) }
        val dialog=AlertDialog.Builder(this).setTitle("HYBRID • ตรวจการทำงานจริงของ AI").setView(message)
            .setNegativeButton("หยุด",null).showNavigationDirector { socialPostStats() }
        dialog.setOnDismissListener { stopped.set(true); active.getAndSet(null)?.cancel() }
        Thread {
            val outcome=runCatching {
                val saved=SocialPostContract.read(directory)
                val history=SocialPostContract.acceptedAuditRows(saved,1339).sortedByDescending { it.optInt("auditIndex") }.toMutableList()
                val done=history.map { it.optInt("auditIndex",-1) }.toSet()
                // Retain invalid or duplicate originals for review; only accepted rows are resumed.
                val acceptedIds=history.map { it.getString("id") }.toSet()
                val rejected=saved.filter { it.getString("id") !in acceptedIds }
                if(rejected.isNotEmpty()) {
                    val archive=File(directory,"rejected").apply { check(isDirectory || mkdirs()) }
                    rejected.forEach { row ->
                        val source=File(directory,row.getString("id")+".json")
                        if(source.exists()) {
                            val target=File(archive,source.name)
                            check(!target.exists() && source.renameTo(target)) { "เก็บผลตรวจเดิมไม่สำเร็จ" }
                        }
                    }
                }
                for(index in 0 until 100) {
                    if(stopped.get()) throw java.util.concurrent.CancellationException()
                    if(index in done) continue
                    val topic=SocialPostContract.shareCategories[index%SocialPostContract.shareCategories.size]
                    runOnUiThread { if(dialog.isShowing) message.text="ผ่าน "+history.size+"/100 • "+topic }
                    val answer=brain.generate(topic,index%2,history,{ stopped.get() },active) { current -> runOnUiThread { if(dialog.isShowing) message.text=current } }
                    if(stopped.get()) throw java.util.concurrent.CancellationException()
                    answer.put("topic",topic).put("size",index%2).put("id",UUID.randomUUID().toString())
                        .put("auditIndex",index).put("auditProvider",answer.optString("writerProvider"))
                    check(SocialPostContract.acceptedAuditRows(listOf(answer),1339).size==1) { "หลักฐาน Live Audit ไม่ครบ" }
                    SocialPostContract.save(directory,answer)
                    history.add(0,answer)
                }
                val report=SocialPostContract.auditReport(SocialPostContract.read(directory),1339)
                check(report.getBoolean("complete")) { "ผลตรวจรับ Live Audit ยังไม่ครบ" }
                report.getInt("acceptedCount")
            }
            runOnUiThread {
                if(stopped.get() || !dialog.isShowing || isFinishing || isDestroyed) return@runOnUiThread
                active.set(null); dialog.dismiss()
                outcome.onSuccess { showMenuNotice("สร้างผ่านเกณฑ์อัตโนมัติ "+it+"/100 โพสต์ • ยังต้องตรวจคุณภาพภาษาและความหมายด้วยคน") { socialAuditResults() } }
                    .onFailure { showMenuNotice("หยุดการทดสอบ: "+(it.message?.take(180) ?: "ไม่สำเร็จ")+" • ผลที่บันทึกไว้ยังอยู่") { socialPostStats() } }
            }
        }.start()
    }
    private fun editSocialEngagement(post:JSONObject) {
        val panel=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(16),dp(8),dp(16),dp(8)) }
        val previous=post.optJSONObject("engagement")
        val keys=listOf("reach","likes","shares","comments","views","followers","revenueBaht","publishedAt")
        val fields=listOf("ยอดเข้าถึง","ยอดถูกใจ/ความรู้สึก","ยอดแชร์","ความคิดเห็น","ยอดวิว (ไม่บังคับ)","ผู้ติดตามใหม่ (ไม่บังคับ)","รายได้บาท (ไม่บังคับ)","วันเวลาเผยแพร่ (ไม่บังคับ)").mapIndexed { index, label ->
            panel.addView(TextView(this).apply { text=label; textSize=DirectorUiMetrics.DESCRIPTION })
            EditText(this).apply {
                inputType=when(index) { 6 -> android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL; 7 -> android.text.InputType.TYPE_CLASS_TEXT; else -> android.text.InputType.TYPE_CLASS_NUMBER }
                hint=label
                if(previous?.has(keys[index])==true) setText(previous.optString(keys[index]))
                panel.addView(this)
            }
        }
        val dialog=AlertDialog.Builder(this).setTitle("บันทึกผลตอบรับจริง (กรอกเอง)")
            .setView(ScrollView(this).apply { addView(panel) })
            .setPositiveButton("บันทึก",null).setNegativeButton("ย้อนกลับ") { _,_ -> socialPostStats() }
            .showNavigationDirector { socialPostStats() }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            runCatching {
                val values=fields.take(4).map { it.text.toString().toLongOrNull() ?: error("กรุณากรอก 4 ช่องแรกเป็นตัวเลข") }
                val updated=SocialPostContract.recordEngagement(JSONObject(post.toString()),values[0],values[1],values[2],values[3])
                fun optionalLong(i:Int):Long?=fields[i].text.toString().trim().takeIf { it.isNotEmpty() }?.let { it.toLongOrNull() ?: error("ตัวเลขไม่ถูกต้อง") }
                val revenue=fields[6].text.toString().trim().takeIf { it.isNotEmpty() }?.let { it.toDoubleOrNull() ?: error("รายได้ไม่ถูกต้อง") }
                SocialEngagementLearning.extend(updated,optionalLong(4),optionalLong(5),revenue,fields[7].text.toString())
                SocialPostContract.save(socialHistory,updated)
            }.onSuccess { dialog.dismiss(); socialPostStats() }.onFailure {
                fields.first().error=it.message ?: "บันทึกไม่สำเร็จ"
            }
        }
    }
    // Bind the selected MASTER before the generated post becomes visible or durable.
    private fun persistNewSocialPost(post: JSONObject) {
        prepareSocialMaster(post)
        SocialPostContract.save(socialHistory,post)
    }
    private fun prepareSocialMaster(post: JSONObject): Triple<File,String,String> {
        return run {
            UUID.fromString(post.getString("id"))
            val archive=File(filesDir,"social_reference_snapshots")
            val persisted=SocialPostContract.read(socialHistory).firstOrNull { it.optString("id")==post.optString("id") }
            val pinned=persisted?.optString("referenceSha256").orEmpty().ifBlank { post.optString("referenceSha256") }
            val ext=if(persisted?.optString("referenceSha256").orEmpty().isNotBlank()) persisted!!.optString("referenceExtension") else post.optString("referenceExtension")
            if(pinned.isNotBlank()) {
                require(pinned.matches(Regex("[0-9a-f]{64}")) && ext in listOf("jpg","png","webp")) { "ข้อมูล MASTER เดิมไม่ถูกต้อง" }
                val stored=File(archive,"$pinned.$ext")
                require(stored.isFile && MasterLibrary.digest(stored.readBytes())==pinned) { "MASTER ของโพสต์เดิมสูญหายหรือเปลี่ยนแปลง ไม่ส่งภาพแทน" }
                post.put("referenceSha256",pinned).put("referenceExtension",ext)
                Triple(stored,pinned,ext)
            } else {
                val key=prefs.getString(piaChannelMasterKey,"original").orEmpty()
                val master=piaMasterChoices().firstOrNull { it.first==key && it.second.isFile }?.second
                    ?: error("MASTER ประจำช่องไม่พร้อม กรุณาเลือกใหม่ในเมนู 9")
                val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
                android.graphics.BitmapFactory.decodeFile(master.absolutePath,bounds)
                require(bounds.outWidth>0 && bounds.outHeight>0) { "MASTER อ่านไม่ได้" }
                val extension=when(bounds.outMimeType) { "image/jpeg" -> "jpg"; "image/png" -> "png"; "image/webp" -> "webp"; else -> error("ชนิดภาพ MASTER ไม่รองรับ") }
                val digest=MasterLibrary.digest(master.readBytes())
                val stored=File(archive,"$digest.$extension")
                if(!stored.isFile) {
                    check(archive.isDirectory || archive.mkdirs())
                    val temp=File.createTempFile("master-",".tmp",archive)
                    try {
                        ReferenceSnapshot.copyVerified(master,temp,digest)
                        check(temp.renameTo(stored)) { "บันทึก MASTER เดิมไม่สำเร็จ" }
                    } finally { temp.delete() }
                }
                require(MasterLibrary.digest(stored.readBytes())==digest) { "MASTER ที่บันทึกไว้ไม่ตรงต้นฉบับ" }
                require(prefs.getString(piaChannelMasterKey,"original")==key) { "MASTER เปลี่ยน กรุณาส่งใหม่" }
                post.put("referenceSha256",digest).put("referenceExtension",extension)
                SocialPostContract.save(socialHistory,post)
                Triple(stored,digest,extension)
            }
        }
    }
    private fun chooseSocialImageApp(post: JSONObject, prompt: String) {
        val fingerprint=SocialPostContract.contentFingerprint(post)
        val selected=runCatching {
            require(post.optString("referenceSha256").isNotBlank()) { "โพสต์เก่านี้ไม่มีหลักฐาน MASTER ต้นฉบับ กรุณาสร้างโพสต์ใหม่ ไม่ส่งภาพแทน" }
            prepareSocialMaster(post)
        }.getOrElse { showMenuNotice(it.message ?: "ตรวจ MASTER ไม่สำเร็จ") { showSocialPost(post) }; return }
        run {
            runCatching {
                require(SocialPostContract.contentFingerprint(post)==fingerprint) { "ข้อมูลโพสต์เปลี่ยน กรุณาเปิดโพสต์ใหม่" }
                val out=File(cacheDir,"scene_reference_exports/"+UUID.randomUUID()+"/MASTER."+selected.third)
                ReferenceSnapshot.copyVerified(selected.first,out,selected.second)
                val uri=FileProvider.getUriForFile(this,"$packageName.fileprovider",out)
                val provider="ChatGPT"
                val intent=buildChatShareIntent(prompt,arrayListOf(uri))
                val targets=listOf("com.openai.chatgpt","com.openai.chatgpt.beta")
                val handoffId=post.getString("id")
                check(prefs.edit().putString("social_handoff_post",handoffId).commit()) { "บันทึกการกลับมาเปิดโพสต์ไม่สำเร็จ" }
                var opened=false
                for(target in targets) {
                    try {
                        grantUriPermission(target,uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        startActivity(Intent(intent).setPackage(target))
                        opened=true
                        break
                    } catch (_: android.content.ActivityNotFoundException) { } catch (_: SecurityException) { }
                }
                require(opened) { "ไม่สามารถเปิด "+provider+" กรุณาตรวจการติดตั้งแอป" }
                prefs.edit().putString("image_provider",provider).apply()
                // Share intent carries the image prompt; never overwrite the caption clipboard on handoff.
            }.onFailure {
                prefs.edit().remove("social_handoff_post").apply()
                showMenuNotice(it.message ?: "ส่งสร้างภาพไม่สำเร็จ") { showSocialPost(post) }
            }
        }
    }
    private fun restoreSocialPostAfterHandoff() {
        val id=prefs.getString("social_handoff_post",null) ?: return
        val post=SocialPostContract.read(socialHistory).firstOrNull { it.optString("id")==id }
        if(post!=null) showSocialPost(post)
        prefs.edit().remove("social_handoff_post").apply()
    }
    private fun openLatestSocialPost() {
        val post=SocialPostContract.read(socialHistory).firstOrNull()
        if(post==null) showMenuNotice("ยังไม่มีประวัติภาพโพสต์") { socialPostMenu() } else showSocialPost(post)
    }
    private fun socialPostHistory() {
        val posts=SocialPostContract.read(socialHistory)
        if(posts.isEmpty()) return showMenuNotice("ยังไม่มีประวัติภาพโพสต์") { socialPostMenu() }
        choiceMenu("ประวัติภาพโพสต์",posts.map { SocialPostContract.historyLabel(it) }) { showSocialPost(posts[it]) }
    }
    private fun flowSettings() {
        choiceMenu("ตั้งค่า DIRECTOR X",listOf("อัปเดตแอป","ดาวน์โหลดแม่บท + MASTER","สำรองเรื่องทั้งหมด","กู้คืนชุดสำรอง","เริ่มเรื่องใหม่","ตั้งค่าและจัดการ AI")) { i -> when(i) {
            0 -> updater.check()
            1 -> { starterFlowPack=true; flowPackPicker.launch("DIRECTOR_FLOW_STARTER.zip") }
            2 -> if(plan==null) notice("ยังไม่มีเรื่องให้สำรอง") else { backupMode=true; zipPicker.launch(StoryFiles.zipName(plan!!.optString("title")+"_สำรอง")) }
            3 -> restorePicker.launch(arrayOf("application/zip"))
            4 -> AlertDialog.Builder(this).setTitle("เริ่มเรื่องใหม่")
                .setMessage("เรื่องปัจจุบันยังอยู่ในรายการเรื่องที่บันทึก")
                .setPositiveButton("เริ่มใหม่") { _,_ -> prefs.edit().putString("project",UUID.randomUUID().toString()).apply(); render() }
                .setNegativeButton("ยกเลิก",null).showNavigationDirector()
            5 -> apiSettingsCenter()
        } }
    }
    private fun systemDiagnosticsCenter() {
        // Read-only checks: never make a paid network request or reveal stored API keys.
        val story=plan
        val gate=story?.let { imagePromptGate(it) }
        val eligible=StoryProvider.eligible(this)
        val configured=eligible.count { provider -> runCatching { provider.hasKey(this) }.getOrDefault(false) }
        val imageKeys=ImageApiKeySettings(this)
        val imageSlots=(1..9).count { slot -> runCatching { imageKeys.hasKey(slot) }.getOrDefault(false) }
        val checks=listOf(
            "1. Kotlin / Prompt • "+(gate?.reason ?: "ยังไม่มีเรื่องให้ตรวจ"),
            "2. API เขียนบท • ตั้งค่าคีย์ $configured/${eligible.size} ผู้ให้บริการ (ไม่ได้ทดสอบเครือข่าย)",
            "3. API สร้างภาพ • มีคีย์ $imageSlots/9 ช่อง (ยังไม่ยืนยันการเชื่อมต่อ)",
            "4. งาน AI • "+(if(aiPromptRunning) "กำลังทำงาน" else "ไม่มีงาน AI Prompt ค้างในหน้านี้"),
            "5. สถานะล่าสุด • Kotlin: $aiPromptKotlin | API: $aiPromptApi"
        )
        val message=checks.joinToString("\n\n")+
            "\n\nผลตรวจนี้อ่านจากข้อมูลในเครื่องเท่านั้น ไม่เรียก API ไม่เสียเครดิต และไม่รับรองว่าบริการภายนอกพร้อมใช้งาน"
        AlertDialog.Builder(this).setTitle("🩺 ศูนย์ตรวจสอบ AI และระบบ")
            .setMessage(message)
            .setPositiveButton("ปิด",null)
            .setNeutralButton("คัดลอกผล") { _,_ -> copyCommand(message) }
            .showDirector()
    }
    private fun flowProviders() = StoryProvider.eligible(this).filter { it.hasKey(this) }
    private fun orderedFlowProviders(): List<StoryProvider> {
        val preferred=prefs.getString("flow_api_primary","").orEmpty()
        val fallback=prefs.getString("flow_api_fallback","").orEmpty()
        return flowProviders().sortedWith(compareBy { when(it.label) { preferred -> 0; fallback -> 1; else -> 2 } })
    }

    private fun flowApiSettings() {
        val eligible=StoryProvider.eligible(this)
        val configured=flowProviders()
        val preferred=prefs.getString("flow_api_primary","").orEmpty().ifBlank { "อัตโนมัติ" }
        val fallback=prefs.getString("flow_api_fallback","").orEmpty().ifBlank { "อัตโนมัติ" }
        val records=File(project,"flow_ai_prompts").listFiles()?.filter { it.extension=="json" }.orEmpty()
        val verified=records.count { file ->
            runCatching {
                val r=JSONObject(file.readText(Charsets.UTF_8))
                r.optString("source_sha256").length==64 && r.optString("enhancement").length in 25..900
            }.getOrDefault(false)
        }
        choiceMenu("🎥 AI กำกับวิดีโอและ FLOW",
            listOf("⚙️ HYBRID • ล็อกถาวร",
                "🔑 API หลัก: $preferred",
                "🔁 API สำรอง: $fallback",
                "🩺 คีย์ ${configured.size}/${eligible.size} • ยังไม่ทดสอบ",
                "📋 ประวัติ Gen: $verified รายการ",
                "🔧 จัดการ API Key")) { index ->
            when(index) {
                0 -> {
                    prefs.edit().putBoolean("flow_api_assist_enabled",true).apply()
                    notice("HYBRID เป็นโหมดเดียว • ไม่ลบข้อมูล")
                }
                1,2 -> {
                    val choices=listOf("อัตโนมัติ")+configured.map { it.label }
                    val key=if(index==1) "flow_api_primary" else "flow_api_fallback"
                    AlertDialog.Builder(this).setTitle(if(index==1) "API หลักสำหรับ Flow" else "API สำรองสำหรับ Flow")
                        .setSingleChoiceItems(choices.toTypedArray(),choices.indexOf(prefs.getString(key,"").orEmpty().ifBlank { "อัตโนมัติ" }).coerceAtLeast(0)) { dialog,choice ->
                            prefs.edit().putString(key,if(choice==0) "" else choices[choice]).apply()
                            dialog.dismiss()
                            notice("บันทึกแล้ว • ${choices[choice]}")
                        }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
                }
                3 -> notice("ตั้งค่าคีย์แล้ว: "+configured.joinToString(" / ") { it.label }.ifBlank { "ยังไม่มี" }+
                    "\nยังไม่ได้ทดสอบเครือข่าย • การ Gen จะแสดงผลจริง")
                4 -> {
                    val detail=records.sortedByDescending { it.lastModified() }.take(12).mapNotNull { file ->
                        runCatching {
                            val r=JSONObject(file.readText(Charsets.UTF_8))
                            val time=r.optLong("updated_at_ms",0L)
                            val whenText=if(time>0) java.text.SimpleDateFormat("dd/MM HH:mm",java.util.Locale("th","TH")).format(java.util.Date(time)) else "ไม่ระบุเวลา"
                            "${r.optString("scene_id",file.nameWithoutExtension)} • ${r.optString("api_provider","ไม่ระบุ API")} • $whenText"
                        }.getOrNull()
                    }
                    notice("Flow AI • บันทึก $verified รายการ\n"+detail.joinToString("\n").ifBlank { "ยังไม่มีประวัติ" }+
                        "\nข้อมูลเดิมอาจไม่มีชื่อ API/เวลา")
                }
                5 -> geminiSettings()
            }
        }
    }

    private fun flowApiFile(scene: JSONObject): File =
        File(File(project,"flow_ai_prompts"),promptHash(key(scene)).take(24)+".json")

    private fun flowEnhancedCommand(scene: JSONObject, original: String): String {
        val record=runCatching { readProductionPrompt(flowApiFile(scene)) }.getOrNull()
        val addition=record?.takeIf { validFlowPrompt(it, promptHash(original), key(scene)) }
            ?.optString("enhancement").orEmpty()
        return if(addition.length !in 25..900) original else original+
            "\n\nFLOW CAMERA GUIDANCE (original cast, MASTER, clothing, location, dialogue, timing and actions override):\n"+addition
    }

    // The Flow AI menu must open the actual scene prompt selector, not the EP text viewer.
    // Prompt refinement is allowed before image import; video export approval remains separate.
    // Open the actual prompt immediately after EP/scene selection. Do not make users
    // navigate another menu before they can see and copy the generated command.
    private fun openFlowAiSceneDirect(scene: JSONObject) {
        val original=runCatching {
            ShortFlowPrompt.build(flowSpec(scene),"Slow gentle pan.")
        }.getOrElse { notice("เตรียมโครงสร้างคำสั่งไม่สำเร็จ: ${it.message}"); return }
        val record=runCatching { readProductionPrompt(flowApiFile(scene)) }.getOrNull()
        val valid=validFlowPrompt(record, promptHash(original), key(scene))
        val provider=if(valid) record?.optString("api_provider").orEmpty() else ""
        val current=if(valid) flowEnhancedCommand(scene,original) else "ยังไม่มีคำสั่ง HYBRID ที่ผ่าน API • กรุณา Gen ก่อน"
        val label=if(valid) "HYBRID • $provider" else "HYBRID • ยังไม่ผ่าน API"
        val preview=TextView(this).apply {
            text=current
            textSize=DirectorUiMetrics.DESCRIPTION
            typeface=Typeface.MONOSPACE
            setTextIsSelectable(true)
            setTextColor(ice)
            setBackgroundColor(navy)
            setPadding(dp(14),dp(12),dp(14),dp(12))
        }
        val scroll=ScrollView(this).apply {
            addView(preview)
            layoutParams=android.view.ViewGroup.LayoutParams(-1,(resources.displayMetrics.heightPixels*0.48f).toInt())
        }
        AlertDialog.Builder(this)
            .setTitle("🎥 ${key(scene)} • $label")
            .setMessage(if(valid) "คำสั่ง AI ที่บันทึกและตรวจสอบต้นฉบับแล้ว • คัดลอกไป Flow ได้" else
                "ต้อง Gen ผ่าน API ก่อนจึงจะคัดลอกคำสั่ง HYBRID ได้")
            .setView(scroll)
            .setPositiveButton(if(valid) "📋 คัดลอกโค้ด" else "ปิด") { _,_ -> if(valid) copyCommand(current) }
            .setNeutralButton(if(valid) "🔄 Gen AI ใหม่" else "✨ Gen AI") { _,_ ->
                AlertDialog.Builder(this).setTitle("ยืนยันการเรียก API Flow")
                    .setMessage("ปรับปรุงคำสั่งฉากนี้ด้วย API อาจใช้โควตาหรือมีค่าบริการ\\nไม่เปลี่ยน MASTER เสื้อผ้า บทพูด หรือการกระทำ")
                    .setPositiveButton("เริ่ม Gen") { _,_ -> flowApiEnhance(scene,original,false) }
                    .setNegativeButton("ยกเลิก",null).showNavigationDirector()
            }
            .setNegativeButton("ปิด",null)
            .showDirector()
    }

    // One tap starts processing the current story. Progress stays visible in this dialog;
    // do not redirect to the EP selector. Only verified API results count as completed.
    @Volatile private var flowBatchProject=""
    @Volatile private var flowFailures=0
    @Volatile private var flowAiBatchRunning = false

    private fun startFlowAiBatch(scenes: List<JSONObject>, onComplete: (() -> Unit)? = null, direct: Boolean = false) {
        if(flowAiBatchRunning) { notice("Flow AI กำลังปรับปรุงอยู่ • โปรดรอให้เสร็จ"); return }
        if(scenes.isEmpty()) { notice("ไม่พบฉากสำหรับปรับปรุง"); return }
        val batchFolder=project
        val projectId=batchFolder.name
        val batchStory=plan
        val snapshot=batchStory?.toString()
        val context = ProductionBatchContext(batchFolder, batchStory, snapshot)
        fun current(): Boolean = context.isCurrent(project, plan, batchStory?.toString(), !isFinishing && !isDestroyed)
        val originals=scenes.map { scene ->
            runCatching { ShortFlowPrompt.build(flowSpec(scene),"Slow gentle pan.") }.getOrNull()
        }
        val validIndices=scenes.indices.filter { originals[it]!=null }
        if(validIndices.isEmpty()) { notice("ไม่สามารถเตรียมโครงสร้างคำสั่งของฉากได้"); return }
        val pending=validIndices.filter { index ->
            val scene=scenes[index]
            val original=originals[index]!!
            runCatching {
                val saved=readProductionPrompt(flowApiFile(scene))
                validFlowPrompt(saved, promptHash(original), key(scene))
            }.getOrDefault(false).not()
        }
        fun results() {
            if(scenes.size==1) openFlowAiSceneDirect(scenes.first())
            else choiceMenu("เปิดคำสั่ง Flow",scenes.map { key(it) }) { openFlowAiSceneDirect(scenes[it]) }
        }
        val providers by lazy { orderedFlowProviders() }
        val recovery = ProductionPipelinePlanner.flowRecovery(scenes.size, validIndices.size, pending.size) { providers.isNotEmpty() }
        if (recovery == ProductionPipelinePlanner.FlowRecovery.INVALID) {
            notice("คำสั่ง Flow ยังไม่ครบ • ตรวจข้อมูลฉากที่ไม่ผ่านก่อนทำงานต่อ")
            return
        }
        if(recovery == ProductionPipelinePlanner.FlowRecovery.REUSE) {
            if(direct) {
                if(validIndices.size == scenes.size && current() && onComplete != null) onComplete()
                else notice("คำสั่ง Flow พร้อมแล้ว ${validIndices.size}/${scenes.size} ฉาก")
                return
            }
            AlertDialog.Builder(this).setTitle("คำสั่ง Flow")
                .setMessage("พร้อมแล้ว ${validIndices.size}/${scenes.size} ฉาก")
                .setPositiveButton("เปิดคำสั่ง Flow") { _,_ -> results() }
                .setNegativeButton("ปิด",null).showDirector()
            return
        }
        if(recovery == ProductionPipelinePlanner.FlowRecovery.NEED_PROVIDER) {
            if(direct) { notice("ยังไม่มี API สำหรับ Flow • กรุณาตั้งค่าที่เมนู API"); return }
            AlertDialog.Builder(this).setTitle("ยังไม่มี API สำหรับ Flow")
                .setMessage("เลือกผู้ให้บริการและตั้งค่าคีย์เพื่อวิเคราะห์ฉาก")
                .setPositiveButton("ตั้งค่า API") { _,_ -> flowApiSettings() }
                .setNegativeButton("กลับ",null).showNavigationDirector()
            return
        }
        fun launchBatch() {
                if(!current()) return
                if(flowAiBatchRunning) { notice("Flow AI กำลังทำงานอยู่"); return }
                flowBatchProject=projectId
                flowFailures=scenes.size-validIndices.size
                flowAiBatchRunning=true
                val job = BatchDisplay(projectId,"สร้างคำสั่ง Flow",scenes.size,validIndices.size-pending.size)
                flowDisplay=job
                job.action={ if(current()) {
                    if(job.done==job.total) {
                        if(onComplete != null) job.continueOnce(onComplete) else results()
                    } else startFlowAiBatch(scenes,onComplete,direct)
                } }
                val failedItems=scenes.indices.filter { originals[it]==null }.map { key(scenes[it]) }.toMutableList()
                showBatch(job)
                Thread {
                    var succeeded=validIndices.size-pending.size
                    var failed=scenes.size-validIndices.size
                    for(index in pending) {
                        val scene=scenes[index]
                        val original=originals[index]!!
                        if(!current()) break
                        val progressText=PromptMenuStatus.flow(succeeded,scenes.size,true,failed)
                        job.detail=progressText
                        val schema=JSONObject().put("type","object")
                            .put("properties",JSONObject().put("enhancement",JSONObject().put("type","string")))
                            .put("required",JSONArray().put("enhancement"))
                        var addition=""
                        var providerName=""
                        for(provider in providers) {
                            if(!current()) break
                            job.detail="กำลังรอ ${provider.label} · ${key(scene)}"
                            val instruction="Return JSON enhancement with 1-3 concise English sentences clarifying ONLY camera motion, framing and visual continuity for this 8-second Flow video. Do not modify or add any person, MASTER, appearance, clothing, dialogue, speaker, action, location, prop, timing, aspect ratio or plot. Do not invent details. Existing command:\n"+original.take(14000)
                            val result=runCatching {
                                StoryClientFactory.create(provider,provider.key(this@StudioActivity),
                                    provider.model(this@StudioActivity),{ !current() },
                                    automaticRetry=false,context=this@StudioActivity)
                                    .generate(instruction,schema).optString("enhancement").trim()
                            }.getOrDefault("")
                            if(result.length in 25..900 &&
                                listOf("wardrobe","outfit","master id","new character","additional person").none { result.contains(it,true) }) {
                                addition=result
                                providerName=provider.label
                                break
                            }
                        }
                        if(!current()) break
                        if(addition.isNotBlank()) {
                            val written=runCatching {
                                val file=File(File(batchFolder,"flow_ai_prompts"),promptHash(key(scene)).take(24)+".json")
                                writeProductionPrompt(file, JSONObject().put("source_sha256",promptHash(original))
                                    .put("enhancement",addition).put("api_provider",providerName)
                                    .put("scene_id",key(scene))
                                    .put("updated_at_ms",System.currentTimeMillis()))
                            }.isSuccess
                            if(written) succeeded++ else failed++
                        } else failed++
                        if(failed>flowFailures) failedItems.add(key(scene))
                        job.done=succeeded
                        flowFailures=failed
                    }
                    job.detail=if(succeeded==scenes.size) "ตรวจสอบและบันทึกคำสั่งแล้ว" else "ยังไม่สำเร็จ · "+failedItems.joinToString()
                    job.resultLabel=if(succeeded==scenes.size) "เปิดคำสั่ง Flow" else "ลองใหม่เฉพาะฉากที่ยังไม่สำเร็จ"
                    job.ended=android.os.SystemClock.elapsedRealtime()
                    flowAiBatchRunning=false
                    runOnUiThread {
                        if(!isFinishing && !isDestroyed) {
                            if(current() && scenes.all(::verifiedHybridFlow) && onComplete != null) job.continueOnce(onComplete)
                        }
                    }
                }.start()
        }
        if(direct) launchBatch()
        else AlertDialog.Builder(this).setTitle("เริ่มปรับปรุง Flow AI")
            .setMessage("จะปรับปรุง ${pending.size} ฉากที่ยังไม่สำเร็จ จากทั้งหมด ${scenes.size} ฉาก\nAPI อาจใช้โควตาหรือมีค่าบริการ • คง MASTER บทพูด เสื้อผ้าและเวลาเดิม")
            .setPositiveButton("เริ่มปรับปรุง") { _,_ -> launchBatch() }
            .setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }

    private fun flowApiEnhance(scene: JSONObject, original: String, copy: Boolean) {
        val providers=orderedFlowProviders()
        if(providers.isEmpty()) { notice("ยังไม่มี API ที่ตั้งค่าคีย์ไว้ • กรุณาตั้งค่า API ก่อนใช้ HYBRID"); return }
        val batchFolder=project
        val batchStory=plan
        val context=ProductionBatchContext(batchFolder,batchStory,batchStory?.toString())
        val snapshot=scene.toString()
        fun current(): Boolean = context.isCurrent(project,plan,batchStory?.toString(),!isFinishing && !isDestroyed) && scene.toString()==snapshot
        val loading=AlertDialog.Builder(this).setMessage("กำลังให้ API ปรับปรุง Flow • โปรดรอ")
            .setCancelable(false).showDirector()
        Thread {
            val schema=JSONObject().put("type","object")
                .put("properties",JSONObject().put("enhancement",JSONObject().put("type","string")))
                .put("required",JSONArray().put("enhancement"))
            var addition=""
            var providerName=""
            var lastError=""
            for(provider in providers) {
                if(!current()) break
                val instruction="Return JSON enhancement with 1-3 concise English sentences clarifying ONLY camera motion, framing and visual continuity for this 8-second Flow video. Do not modify or add any person, MASTER, appearance, clothing, dialogue, speaker, action, location, prop, timing, aspect ratio or plot. Do not invent details. Existing command:\n"+original.take(14000)
                val result=runCatching {
                    StoryClientFactory.create(provider,provider.key(this@StudioActivity),
                        provider.model(this@StudioActivity),{ !current() },
                        automaticRetry=false,context=this@StudioActivity)
                        .generate(instruction,schema).optString("enhancement").trim()
                }.onFailure { lastError="${provider.label}: ${it.javaClass.simpleName}" }.getOrDefault("")
                if(result.length in 25..900 && listOf("wardrobe","outfit","master id","new character","additional person").none { result.contains(it,true) }) {
                    addition=result; providerName=provider.label; break
                }
            }
            runOnUiThread {
                if(isFinishing || isDestroyed) return@runOnUiThread
                if(loading.isShowing && loading.window?.decorView?.isAttachedToWindow==true) loading.dismiss()
                if(!current()) {
                    notice("ข้อมูลฉากเปลี่ยน • ไม่บันทึกผล API")
                } else if(addition.isBlank()) {
                    notice("API ไม่สำเร็จ • ${lastError.ifBlank { "ผลลัพธ์ไม่ผ่านเงื่อนไข" }}\nกรุณาตรวจ API แล้วลองใหม่ • ไม่สร้างผลลัพธ์ทดแทน")
                } else {
                    val file=File(File(batchFolder,"flow_ai_prompts"),promptHash(key(scene)).take(24)+".json")
                    runCatching {
                        writeProductionPrompt(file, JSONObject().put("source_sha256",promptHash(original))
                            .put("enhancement",addition).put("api_provider",providerName)
                            .put("scene_id",key(scene))
                            .put("updated_at_ms",System.currentTimeMillis()))
                    }.onFailure { notice("บันทึกผล API ไม่สำเร็จ: ${it.message}"); return@runOnUiThread }
                    val result=flowEnhancedCommand(scene,original)
                    if(copy) copyCommand(result)
                    else showFlowCode("Flow AI • $providerName",result,"${key(scene)}_VIDEO_AI.txt")
                }
            }
        }.start()
    }

    private fun apiSettingsCenter() {
        choiceMenu("⚙️ ตั้งค่าและจัดการ AI", listOf("🎬 AI เขียนบทและพัฒนาเรื่อง", "🛒 AI รีวิวและแนะนำสินค้า", "🖼️ AI สร้างภาพและกำกับฉาก", "🎥 AI กำกับวิดีโอและ FLOW", "🩺 ศูนย์ตรวจสอบ AI และระบบ")) { index ->
            when (index) {
                0 -> geminiSettings()
                1 -> shoppingApiSettings()
                2 -> imageApiSettings()
                3 -> flowApiSettings()
                4 -> systemDiagnosticsCenter()
            }
        }
    }
    private fun imageApiSettings() {
        val store = ImageApiKeySettings(this)
        val options = (1..9).map { slot ->
            "API สร้างภาพเว็บที่ $slot • " + if (store.hasKey(slot)) "มีคีย์แล้ว • รอเชื่อมต่อ" else "ยังไม่มีคีย์ • รอตั้งค่า"
        }
        choiceMenu("🖼️ AI สร้างภาพและกำกับฉาก • ตั้งค่าคีย์", options) { selected ->
            val slot = selected + 1
            val input = EditText(this).apply {
                hint = if (store.hasKey(slot)) "มีคีย์แล้ว • กรอกเพื่อเปลี่ยนคีย์" else "วาง API Key"
                inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                setPadding(dp(18), dp(16), dp(18), dp(16))
            }
            val panel = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(8), dp(16), dp(8))
                addView(input)
                addView(CheckBox(this@StudioActivity).apply {
                    text = "แสดง API Key ที่กำลังกรอก"
                    setOnCheckedChangeListener { _, checked ->
                        input.inputType = android.text.InputType.TYPE_CLASS_TEXT or
                            (if (checked) android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                             else android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD)
                        input.setSelection(input.text.length)
                    }
                })
            }
            AlertDialog.Builder(this)
                .setTitle("API สร้างภาพเว็บที่ $slot")
                .setMessage("บันทึกคีย์เข้ารหัสบนเครื่อง • ยังไม่ผูกผู้ให้บริการหรือเรียก API • ไม่เสียเครดิตจากหน้านี้")
                .setView(panel)
                .setPositiveButton("บันทึก") { _, _ ->
                    val value = input.text.toString()
                    if (value.isEmpty()) {
                        notice("ยังไม่ได้กรอก API Key • ไม่มีการเปลี่ยนแปลง")
                    } else if (value.any { it.isWhitespace() }) {
                        notice("API Key ต้องไม่มีช่องว่างหรือขึ้นบรรทัดใหม่ • ไม่ได้บันทึก")
                    } else if (value.length !in 8..4096) {
                        notice("API Key ต้องมีความยาว 8–4096 ตัวอักษร • ไม่ได้บันทึก")
                    } else {
                        runCatching { store.save(slot, value) }
                            .onSuccess { notice("บันทึก API Key เว็บที่ $slot สำเร็จ • ยังไม่เชื่อมต่อ") }
                            .onFailure { notice("บันทึกคีย์ไม่สำเร็จ • กรุณาลองอีกครั้ง") }
                    }
                    imageApiSettings()
                }
                .setNeutralButton("ลบคีย์") { _, _ ->
                    AlertDialog.Builder(this)
                        .setTitle("ยืนยันลบ API Key เว็บที่ $slot")
                        .setMessage("ต้องการลบ API Key ที่บันทึกไว้ในเว็บที่ $slot หรือไม่? การลบไม่สามารถย้อนกลับได้")
                        .setPositiveButton("ยืนยันลบ") { _, _ ->
                            runCatching { store.clear(slot) }
                                .onSuccess { notice("ลบ API Key เว็บที่ $slot แล้ว") }
                                .onFailure { notice("ลบคีย์ไม่สำเร็จ") }
                            imageApiSettings()
                        }
                        .setNegativeButton("ยกเลิก") { _, _ -> imageApiSettings() }
                        .showDirector()
                }
                .setNegativeButton("ยกเลิก",null).showNavigationDirector()
        }
    }
    private fun shoppingApiSettings() {
        val services = listOf("tavily" to "Tavily", "exa" to "Exa", "serpapi" to "SerpApi", "firecrawl" to "Firecrawl", "longsearch" to "Long Search")
        val store = FreeSearchSettings(this)
        val entries = services.map { (id, name) ->
            val keyState = if (store.key(id).isBlank()) "ไม่พบ API" else if (id=="longsearch") "รอ Endpoint" else store.status(id)
            "$name • $keyState" + if (!store.enabled(id)) " • ปิดใช้งาน" else ""
        } + listOf("🧪 ตรวจ API ที่เลือก", "🔎 ตรวจ API ทั้งหมด", "🛡 API สำรอง: " + if(store.fallbackEnabled()) "เปิด" else "ปิด", "📊 สรุปการใช้งาน")
        choiceMenu("🛒 AI รีวิวและแนะนำสินค้า", entries) { selected ->
            when(selected) {
                services.size -> shoppingApiTest()
                services.size+1 -> shoppingApiTestAll()
                services.size+2 -> { store.setFallbackEnabled(!store.fallbackEnabled()); shoppingApiSettings() }
                services.size+3 -> {
                    val info=services.filter { it.first!="longsearch" }.joinToString("\n\n") { (id,name) ->
                        val time=store.tested(id).takeIf { it>0 }?.let { java.text.SimpleDateFormat("dd/MM/yyyy HH:mm",java.util.Locale.getDefault()).format(java.util.Date(it)) } ?: "ยังไม่ทดสอบ"
                        "$name: ${store.status(id)}\nตรวจล่าสุด: $time\nเรียกบนเครื่องเดือนนี้: ${store.used(id)} ครั้ง (ขีดจำกัดตั้งเอง ไม่ใช่เครดิตจริง)"
                    }
                    AlertDialog.Builder(this).setTitle("สถานะ API ค้นหาสินค้า").setMessage(info).setPositiveButton("ตกลง",null).showDirector()
                }
                else -> {
                    val (id,name)=services[selected]
                    val input=EditText(this).apply {
                        hint="วาง API Key ของ $name"
                        inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                        setPadding(dp(18),dp(16),dp(18),dp(16))
                    }
                    val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(16),dp(8),dp(16),dp(8)); addView(input) }
                    box.addView(CheckBox(this).apply {
                        text="แสดง API Key"
                        setOnCheckedChangeListener { _,checked ->
                            input.inputType=android.text.InputType.TYPE_CLASS_TEXT or (if(checked) android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD else android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD)
                            input.setSelection(input.text.length)
                        }
                    })
                    box.addView(CheckBox(this).apply {
                        text="อนุญาตให้ใช้ API นี้"; isChecked=store.enabled(id)
                        setOnCheckedChangeListener { _,checked -> store.setEnabled(id,checked) }
                    })
                    AlertDialog.Builder(this).setTitle("ตั้งค่า $name")
                        .setMessage(if(id=="longsearch") "ยังไม่มี Endpoint ที่ยืนยัน • บันทึกคีย์ได้แต่ยังค้นหาจริงไม่ได้" else "ไม่กรอกคีย์ใหม่ = เก็บคีย์เดิม • คีย์เข้ารหัสบนเครื่อง")
                        .setView(box).setPositiveButton("บันทึก") { _,_ ->
                            val value=input.text.toString().trim()
                            if(value.isNotEmpty()) runCatching { store.save(id,value) }.onFailure { notice("รูปแบบ API Key ไม่ถูกต้อง") }
                            shoppingApiSettings()
                        }.setNeutralButton("ลบคีย์") { _,_ -> store.clear(id); shoppingApiSettings() }
                        .setNegativeButton("ยกเลิก",null).showNavigationDirector()
                }
            }
        }
    }
    private fun shoppingApiTest() {
        val services=listOf("tavily" to "Tavily","exa" to "Exa","serpapi" to "SerpApi","firecrawl" to "Firecrawl")
        choiceMenu("🧪 ทดสอบ API ค้นหาสินค้า",services.map { it.second }) { selected ->
            val (id,name)=services[selected]
            shoppingApiRunTest(id,name) { shoppingApiSettings() }
        }
    }
    private fun shoppingApiRunTest(id: String,name: String,done: () -> Unit) {
        val store=FreeSearchSettings(this)
        if(store.key(id).isBlank()) { store.record(id,"ไม่พบ API"); notice("ยังไม่ได้บันทึก API Key ของ $name"); done(); return }
        if(!store.enabled(id)) { notice("$name ถูกปิดใช้งาน"); done(); return }
        val control=ProductSearchControl()
        val progress=AlertDialog.Builder(this).setTitle("ทดสอบ $name").setMessage("กำลังค้นหาสินค้าทดสอบ • อาจใช้โควตา API")
            .setNegativeButton("ยกเลิก") { _,_ -> control.cancel() }.showDirector()
        Thread {
            val result=runCatching { FreeProductSearch.search(applicationContext,id,"แก้วน้ำ",1,control) }
            val status=result.fold({ if(it.isEmpty()) "ผ่าน • ไม่พบสินค้า" else "ผ่าน • พบสินค้า ${it.size} รายการ" },{ error ->
                val msg=ProductSearchRotation.friendly(error)
                when {
                    msg.contains("โควตา") || msg.contains("429") -> "เครดิตหมดหรือถูกจำกัด"
                    msg.contains("API Key") -> "ไม่พบ API"
                    else -> "ไม่ผ่าน • $msg"
                }
            })
            if(!control.cancelled()) store.record(id,status)
            runOnUiThread {
                progress.dismiss()
                if(!isFinishing && !isDestroyed) AlertDialog.Builder(this).setTitle("ผลทดสอบ $name")
                    .setMessage(if(control.cancelled()) "ยกเลิกการทดสอบ" else status)
                    .setPositiveButton("ตกลง") { _,_ -> done() }.showDirector()
            }
        }.start()
    }
    private fun shoppingApiTestAll() {
        val services=listOf("tavily" to "Tavily","exa" to "Exa","serpapi" to "SerpApi","firecrawl" to "Firecrawl")
        val store=FreeSearchSettings(this)
        val eligible=services.filter { store.enabled(it.first) && store.key(it.first).isNotBlank() }
        if(eligible.isEmpty()) { notice("ไม่พบ API ที่เปิดใช้งานและมีคีย์"); return }
        AlertDialog.Builder(this).setTitle("ตรวจ API ทั้งหมด")
            .setMessage("จะทดสอบ ${eligible.size} บริการและอาจใช้โควตาจริง ต้องการดำเนินการหรือไม่?")
            .setPositiveButton("ทดสอบ") { _,_ ->
                val control=ProductSearchControl()
                val progress=AlertDialog.Builder(this).setTitle("ตรวจ API ทั้งหมด").setMessage("กำลังทดสอบตามลำดับ")
                    .setNegativeButton("ยกเลิก") { _,_ -> control.cancel() }.showDirector()
                Thread {
                    val lines=mutableListOf<String>()
                    eligible.forEachIndexed { index,(id,name) ->
                        if(control.cancelled()) return@forEachIndexed
                        runOnUiThread { progress.setMessage("กำลังทดสอบ ${index+1}/${eligible.size}: $name") }
                        val result=runCatching { FreeProductSearch.search(applicationContext,id,"แก้วน้ำ",1,control) }
                        val status=result.fold({ "ผ่าน • ${it.size} รายการ" },{ "ไม่ผ่าน • ${ProductSearchRotation.friendly(it)}" })
                        if(!control.cancelled()) { store.record(id,status); lines.add("$name: $status") }
                    }
                    runOnUiThread {
                        progress.dismiss()
                        if(!isFinishing && !isDestroyed) AlertDialog.Builder(this).setTitle("ผลตรวจ API")
                            .setMessage(lines.joinToString("\n") + if(control.cancelled()) "\nยกเลิกแล้ว" else "")
                            .setPositiveButton("ตกลง") { _,_ -> shoppingApiSettings() }.showDirector()
                    }
                }.start()
            }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private fun readGeminiStatus(folder: File=project): JSONObject? = runCatching { GeminiStoryFiles.read(File(folder,"gemini_job/status.json")) }.getOrNull()?.apply {
        val spec=runCatching { GeminiStoryFiles.read(File(folder,"gemini_job/spec.json")) }.getOrNull()
        if(spec?.optBoolean("kotlin_story")==true) { put("provider","kotlin"); put("hybrid",false) }
    }
    private fun geminiStatusText(status: JSONObject?,details: Boolean=false,folder: File=project): String {
        if(status==null) return if(folder.name==prefs.getString("pending_kotlin_project",null)) "HYBRID • กำลังเริ่มสร้างบทใหม่" else "${StoryProvider.label(this)} • ยังไม่เริ่มงาน"
        val spec=runCatching { GeminiStoryFiles.read(File(folder,"gemini_job/spec.json")) }.getOrNull()
        val outline=runCatching { GeminiStoryFiles.read(File(folder,"gemini_job/outline.json")) }.getOrNull()
        val saved=runCatching { GeminiStoryFiles.read(File(folder,"story.json")) }.getOrNull()
        val channel=spec?.optString("channel")?.takeIf { it.isNotBlank() } ?: saved?.optString("channel")?.takeIf { it.isNotBlank() } ?: "ยังไม่ระบุ"
        val title=outline?.optString("title")?.takeIf { it.isNotBlank() } ?: saved?.optString("title")?.takeIf { it.isNotBlank() } ?: "กำลังตั้งชื่อเรื่อง"
        val category=spec?.optString("category")?.takeIf { it.isNotBlank() } ?: saved?.optString("category")?.takeIf { it.isNotBlank() } ?: "ยังไม่ระบุ"
        val topic=spec?.optString("story_situation").orEmpty().trim()
        val storyTitle=HomeStoryLabels.title(HomeStoryLabels.category(category,topic,title),title)
        return "${HomeStoryLabels.channel(channel)}\nหมวดหลัก: ${DisplayText.category(category)}\nหมวดเรื่อง: ${topic.ifBlank { "ยังไม่ระบุ" }}\nชื่อเรื่อง: $storyTitle\n"+StoryStatusText.format(status,GeminiStoryService.running && GeminiStoryService.projectId==folder.name,details=details)
    }
    private fun geminiSettings(afterSave: (() -> Unit)?=null) {
        val providers=StoryProvider.activeProviders
        val choices=providers.map { it.label+"\n"+StoryProvider.lastTest(this,it) }+
            listOf("☑️ เลือก API ที่อนุญาต", "🔍 ตรวจ API ที่เลือก", "🛡️ อนุญาต API สำรอง (แยกจากคลิปสั้น HYBRID)")
        choiceMenu("AI เขียนบทและพัฒนาเรื่อง • ใช้อัตโนมัติ",choices) { index ->
            if(index==providers.size) selectStoryApiProviders(afterSave)
            else if(index==providers.size+1) { val selected=StoryProvider.eligible(this); if(selected.isEmpty()) notice("ยังไม่มี API ที่เลือกในโหมดปัจจุบัน") else testStoryApis(selected, takeMenuBack() ?: { geminiSettings(afterSave) }) }
            else if(index==providers.size+2) selectStoryFallbackConsent()
            else if(providers[index].extra()==null) storyProviderSettings(providers[index],afterSave)
            else extraApiKeyDialog(providers[index].extra()!!,afterSave)
        }
    }
    private fun selectStoryFallbackConsent() {
        val providers=StoryProvider.eligible(this)
        if(providers.isEmpty()) return notice("เลือก API ที่อนุญาตก่อนตั้งค่า API สำรอง")
        val saved=prefs.getStringSet("story_fallback_approved_ids", emptySet())?.toSet().orEmpty()
        val checks=BooleanArray(providers.size) { providers[it].id in saved }
        val labels=providers.map { provider ->
            "${provider.label} • ${if(provider.hasKey(this)) "มีคีย์" else "ยังไม่มีคีย์"}"
        }.toTypedArray()
        val dialog=AlertDialog.Builder(this)
            .setTitle("อนุญาต API สำรอง")
            .setMessage("เลือกเฉพาะ API ที่คุณยอมรับเงื่อนไขและค่าบริการแล้ว • รายการสำรองนี้แยกจากการเลือก AI อัตโนมัติของคลิปสั้น HYBRID • ไม่มีการทดสอบหรือเรียก API จากหน้านี้")
            .setMultiChoiceItems(labels,checks) { _,index,checked -> checks[index]=checked }
            .setPositiveButton("บันทึก",null)
            .setNeutralButton("ปิดการอนุญาตทั้งหมด",null)
            .setNegativeButton("ยกเลิก",null)
            .showDirector()
        dialog.getButton(-1).setOnClickListener {
            val selected=providers.filterIndexed { index,provider -> checks[index] && provider.hasKey(this) }
                .map { it.id }.toSet()
            prefs.edit().putStringSet("story_fallback_approved_ids",selected).apply()
            dialog.dismiss()
            notice("บันทึก API สำรอง ${selected.size} ราย • ยังไม่เปิดสลับอัตโนมัติ")
        }
        dialog.getButton(-3).setOnClickListener {
            prefs.edit().remove("story_fallback_approved_ids").apply()
            dialog.dismiss()
            notice("ปิดการอนุญาต API สำรองทั้งหมดแล้ว")
        }
    }
    private fun selectStoryApiProviders(afterSave: (() -> Unit)?=null) {
        val providers=StoryProvider.activeProviders
        val allowed=StoryProvider.allowedIds(this)
        val checks=BooleanArray(providers.size) { providers[it].id in allowed }
        val labels=providers.map { "${it.label} • ${StoryProvider.lastTest(this,it)}" }.toTypedArray()
        val dialog=AlertDialog.Builder(this)
            .setTitle("เลือก API ที่อนุญาต\nตรวจแพ็กเกจและค่าบริการก่อนเลือก • ผลทดสอบอาจเปลี่ยนได้\nโหมดฟรีใช้เฉพาะ OpenRouter • มีผลเมื่อเริ่ม/ทำต่อ")
            .setMultiChoiceItems(labels,checks) { _,which,checked -> checks[which]=checked }
            .setPositiveButton("บันทึก",null).setNegativeButton("ยกเลิก",null).showNavigationDirector()
        dialog.getButton(-1).setOnClickListener {
            val chosen=providers.filterIndexed { i,_ -> checks[i] }.map { it.id }.toSet()
            runCatching { StoryProvider.setAllowed(this,chosen) }
                .onSuccess { dialog.dismiss(); notice(if(StoryProvider.freeOnly(this) && StoryProvider.OPENROUTER.id !in chosen) "บันทึกแล้ว • โหมดฟรียังเปิดอยู่ แต่ไม่ได้เลือก OpenRouter จึงเริ่มงานไม่ได้" else "บันทึก API ที่อนุญาตแล้ว • มีผลกับงานเริ่มหรือทำต่อครั้งถัดไป") }
                .onFailure { notice(it.message ?: "เลือก API อย่างน้อยหนึ่งเจ้า") }
        }
    }
    private fun extraApiSettingsMenu() {
        val providers=ExtraApiProvider.activeProviders
        val choices=providers.map { provider ->
            provider.label + if(ExtraApiSettings(this,provider).hasKey()) " • มีคีย์แล้ว" else " • ยังไม่มีคีย์"
        }
        choiceMenu("จัดเก็บ API Key เพิ่มเติม",choices) { index -> extraApiKeyDialog(providers[index]) }
    }
    private fun extraApiKeyDialog(provider: ExtraApiProvider,afterSave: (() -> Unit)?=null) {
        if(provider !in ExtraApiProvider.activeProviders) { notice("API นี้ถูกยกเลิกถาวร"); return }
        val settings=ExtraApiSettings(this,provider)
        val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(8),dp(16),dp(8)) }
        panel.addView(TextView(this).apply { text="${provider.label} • คีย์เก็บแบบเข้ารหัสบนเครื่องและไม่รวมในไฟล์สำรอง • ระบบเลือกค่ายอัตโนมัติ • การเรียกใช้ขึ้นอยู่กับโควตาและค่าบริการของบัญชี" })
        val key=EditText(this).apply {
            hint=if(settings.hasKey()) "มีคีย์แล้ว • พิมพ์เฉพาะเมื่อเปลี่ยนคีย์" else "${provider.label} API Key"
            inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            panel.addView(this)
        }
        if(provider==ExtraApiProvider.OPENAI) panel.addView(TextView(this).apply { text="OpenAI API แยกจาก ChatGPT Plus • อาจมีค่าบริการ • ภาพ MASTER จะถูกส่งเมื่อคุณเลือกวิเคราะห์ด้วย OpenAI" })
        val model=EditText(this).apply { hint="ชื่อโมเดล"; setSingleLine(true); setText(settings.model()); panel.addView(this) }
        panel.addView(Button(this).apply { text="บันทึกและทดสอบ ${provider.label}"; setOnClickListener {
            runCatching { settings.save(key.text.toString().trim().ifBlank { settings.key() },model.text.toString().trim()) }
                .onSuccess { key.setText(""); key.hint="มีคีย์แล้ว • พิมพ์เฉพาะเมื่อเปลี่ยนคีย์"; testExtraApi(provider) }
                .onFailure { notice(it.message ?: "ตรวจคีย์และชื่อโมเดล") }
        } })
        val dialog=AlertDialog.Builder(this).setTitle("${provider.label} • จัดเก็บ API Key")
            .setView(ScrollView(this).apply { addView(panel) }).setPositiveButton("บันทึก",null)
            .setNeutralButton("ลบคีย์") { _,_ -> settings.clear(); notice("ลบคีย์ ${provider.label} จากเครื่องแล้ว") }
            .setNegativeButton("ปิด",null).showNavigationDirector()
        dialog.getButton(-1).setOnClickListener {
            runCatching {
                val value=key.text.toString().trim()
                settings.save(value.ifBlank { settings.key() }, model.text.toString().trim())
            }.onSuccess { key.setText(""); dialog.dismiss(); afterSave?.invoke() ?: notice("บันทึก ${provider.label} แล้ว • ระบบเลือกค่ายอัตโนมัติ") }
                .onFailure { Toast.makeText(this,it.message ?: "บันทึกไม่ได้",Toast.LENGTH_LONG).show() }
        }
    }
    private fun testExtraApi(provider: ExtraApiProvider) {
        if(provider !in ExtraApiProvider.activeProviders) { notice("API นี้ถูกยกเลิกถาวร"); return }
        if(StoryProvider.freeOnly(this) && provider!=ExtraApiProvider.OPENROUTER) { notice("โหมดฟรีเปิดอยู่ • ทดสอบได้เฉพาะ OpenRouter โมเดลฟรี") ; return }
        if(GeminiStoryService.running) { notice("กรุณารอหรือหยุดงานเขียนบทก่อนทดสอบ API"); return }
        val stopped=java.util.concurrent.atomic.AtomicBoolean(false)
        val active=java.util.concurrent.atomic.AtomicReference<StoryTextClient?>(null)
        val view=TextView(this).apply { setPadding(dp(20),dp(16),dp(20),dp(16)); text="กำลังทดสอบ ${provider.label} ด้วยข้อความสั้น • ใช้โควตาของบัญชี • ไม่ส่งบทหรือภาพ"; setTextIsSelectable(true) }
        val dialog=AlertDialog.Builder(this).setTitle("ทดสอบ ${provider.label}").setView(ScrollView(this).apply { addView(view) }).setNegativeButton("ปิด / หยุด",null).showNavigationDirector()
        dialog.setOnDismissListener { stopped.set(true); active.get()?.cancel() }
        Thread {
            var passed=false
                var failureReason=""
            val result=try {
                val settings=ExtraApiSettings(this,provider)
                val client=CompatibleStoryClient(provider.service,settings.key(),settings.model(),{ stopped.get() },automaticRetry=false)
                active.set(client)
                if(stopped.get()) throw java.util.concurrent.CancellationException()
                StoryApiProbe.check(client)
                passed=true
                "${provider.label}: ผ่าน • ${settings.model()} • รับคำตอบ JSON สำเร็จ\n\nผลนี้ไม่รับประกันโควตาระหว่างเขียนเรื่องยาว"
            } catch(e: Exception) { failureReason=StoryApiProbe.error(e); "${provider.label}: "+failureReason }
            finally { active.set(null) }
            if(!stopped.get()) runCatching { StoryProvider.recordTest(this,StoryProvider.from(provider.id),passed,failureReason) }
            runOnUiThread { if(!stopped.get() && !isFinishing && !isDestroyed) view.text=result }
        }.apply { name="director-extra-api-probe"; start() }
    }
    private fun testStoryApis(providers: List<StoryProvider>, returnToSettings: (() -> Unit)? = takeMenuBack()) {
        if(StoryProvider.freeOnly(this) && providers.any { it!=StoryProvider.OPENROUTER }) { notice("โหมดฟรีเปิดอยู่ • ทดสอบได้เฉพาะ OpenRouter โมเดลฟรี"); return }
        if(GeminiStoryService.running) { notice("กรุณารอหรือหยุดงานเขียนบทก่อนทดสอบ API"); return }
        val stopped=java.util.concurrent.atomic.AtomicBoolean(false)
        val active=java.util.concurrent.atomic.AtomicReference<StoryTextClient?>(null)
        val view=TextView(this).apply { setPadding(dp(20),dp(16),dp(20),dp(16)); text="กำลังตรวจคีย์และโมเดลที่บันทึกไว้…\nส่งคำขอทดสอบสั้นจริงไปแต่ละบริการ ใช้โควตาของบัญชีนั้น ไม่ส่งบทหรือรูป"; setTextIsSelectable(true) }
        val dialog=AlertDialog.Builder(this).setTitle("ทดสอบ API • ไม่สลับบริการแทนผลทดสอบ")
            .setView(ScrollView(this).apply { addView(view) }).setNegativeButton("ปิด / หยุด",null).showNavigationDirector(returnToSettings)
        dialog.setOnDismissListener { stopped.set(true); active.get()?.cancel() }
        Thread {
            val results=mutableListOf<String>()
            for(target in providers) {
                if(stopped.get()) break
                if(target==StoryProvider.GEMINI) {
                    var passed=0
                    var tested=0
                    var lastFailure=""
                    for(index in 0 until 5) {
                        if(stopped.get()) break
                        val settings=GeminiSettings(this,StoryProvider.GEMINI,index)
                        val model=settings.model()
                        var testedKey=""
                        var reason=""
                        val result=try {
                            if(!settings.hasSaved()) "Gemini คีย์ ${index+1}: ยังไม่ได้ตั้งค่า"
                            else {
                                val key=settings.key()
                                require(key.isNotBlank()) { "อ่านคีย์ไม่ได้" }
                                val client=GeminiClient(key,model,{ stopped.get() },automaticRetry=false)
                                active.set(client)
                                testedKey=key
                                tested++
                                StoryApiProbe.check(client)
                                passed++
                                "Gemini คีย์ ${index+1}: ผ่าน • $model"
                            }
                        } catch(e: Exception) {
                            reason=StoryApiProbe.error(e); lastFailure=reason
                            "Gemini คีย์ ${index+1}: $reason"
                        } finally { active.set(null) }
                        if(!stopped.get() && testedKey.isNotBlank()) runCatching {
                            SocialIntelligence(this).recordProbe(SocialIntelligence.Route(target,index+1,model),testedKey,reason.isEmpty())
                        }
                        results.add(result)
                        val text=results.joinToString("\n\n")+"\n\nทดสอบทีละคีย์ • พักเฉพาะช่องที่ได้รับ 429 (แต่ละช่องต้องอยู่คนละโปรเจกต์)"
                        runOnUiThread { if(!stopped.get() && !isFinishing && !isDestroyed) view.text=text }
                    }
                    if(!stopped.get() && tested>0) runCatching { StoryProvider.recordTest(this,target,passed==tested,lastFailure) }
                    continue
                }
                var passed=false
                var failureReason=""
                val result=try {
                    if(!target.hasKey(this)) "${target.label}: ยังไม่ได้ตั้งคีย์"
                    else {
                        val model=target.model(this)
                        val testedKey=target.key(this)
                        val client=StoryClientFactory.create(target,testedKey,model,{ stopped.get() },automaticRetry=false,context=this@StudioActivity)
                        active.set(client)
                        if(stopped.get()) throw java.util.concurrent.CancellationException()
                        try {
                            StoryApiProbe.check(client)
                            passed=true
                        } finally {
                            if(!stopped.get()) runCatching {
                                SocialIntelligence(this).recordProbe(SocialIntelligence.Route(target,0,model),testedKey,passed)
                            }
                        }
                        "${target.label}: ผ่าน • $model • รับคำตอบ JSON สำเร็จ"
                    }
                } catch(e: Exception) { failureReason=StoryApiProbe.error(e); "${target.label}: "+failureReason }
                finally { active.set(null) }
                if(!stopped.get() && target.hasKey(this)) runCatching { StoryProvider.recordTest(this,target,passed,failureReason) }
                val stamp=java.text.SimpleDateFormat("dd/MM HH:mm:ss",java.util.Locale.getDefault()).format(java.util.Date())
                results.add("$result\nทดสอบเมื่อ $stamp")
                val text=results.joinToString("\n\n")+"\n\nผลทดสอบ ณ เวลานี้ ไม่รับประกันโควตาระหว่างเขียนเรื่องยาว"+
                    if(results.size<providers.size) "\nกำลังทดสอบบริการถัดไป…" else ""
                runOnUiThread { if(!stopped.get() && !isFinishing && !isDestroyed) view.text=text }
            }
        }.apply { name="director-api-probe"; start() }
    }
    private fun geminiMultiKeyDialog(afterSave: (() -> Unit)?=null) {
        val panel=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(16),dp(8),dp(16),dp(8)) }
        panel.addView(TextView(this).apply {
            text="Gemini สูงสุด 5 คีย์ • ช่อง 1 คือคีย์เดิม\nคีย์เก็บเข้ารหัสบนเครื่อง • ไม่แสดงคีย์เดิม\nระบบเลือกคีย์ตามงานใหม่ ใช้ทีละคำขอ เว้นอย่างน้อย 3 วินาที แต่ละช่องต้องเป็นคนละโปรเจกต์ • หากได้รับ 429 จะพักเฉพาะคีย์นั้น และใช้บริการอื่นที่ตั้งค่าไว้หากพร้อม\nคีย์ในโปรเจกต์เดียวกันใช้โควตาร่วมกัน • ค่าใช้จ่ายขึ้นอยู่กับแต่ละโปรเจกต์"
        })
        val model=EditText(this).apply { hint="ชื่อโมเดล Gemini ที่ใช้ร่วมกัน"; setSingleLine(true); setText(runCatching { GeminiSettings.firstModel(this@StudioActivity) }.getOrDefault(GeminiSettings.DEFAULT_MODEL)); panel.addView(this) }
        panel.addView(Button(this).apply { text="บันทึกชื่อโมเดลร่วม"; setOnClickListener {
            val name=model.text.toString().trim()
            if(!Regex("gemini-[a-zA-Z0-9.-]+").matches(name)) { notice("ชื่อโมเดล Gemini ไม่ถูกต้อง"); return@setOnClickListener }
            getSharedPreferences("gemini_key_pool",android.content.Context.MODE_PRIVATE).edit().putString("model",name).apply()
            notice("บันทึกโมเดลร่วมแล้ว • มีผลกับงานถัดไป")
        } })
        panel.addView(Button(this).apply { text="ทดสอบ Gemini ทั้ง 5 คีย์ทีละช่อง"; setOnClickListener { testStoryApis(listOf(StoryProvider.GEMINI)) } })
        val statusViews=mutableListOf<TextView>()
        for(index in 0 until 5) {
            val settings=GeminiSettings(this,StoryProvider.GEMINI,index)
            val heading=TextView(this).apply { text="คีย์ช่องที่ ${index+1}"+if(index==0) " • คีย์เดิม" else ""; textSize=DirectorUiMetrics.PRIMARY; setTypeface(null,Typeface.BOLD); panel.addView(this) }
            val status=TextView(this).apply {
                text=if(!settings.hasSaved()) "ยังไม่มีคีย์" else if(settings.hasKey()) "มีคีย์เข้ารหัสแล้ว • ว่างเพื่อคงคีย์เดิม" else "อ่านคีย์ไม่ได้ • กรุณาตรวจ"
                panel.addView(this)
            }
            statusViews.add(status)
            val input=EditText(this).apply {
                hint=if(settings.hasSaved()) "มีคีย์แล้ว • กรอกเฉพาะเมื่อต้องการเปลี่ยน" else "วาง Gemini API Key ช่อง ${index+1}"
                inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                setSingleLine(true); panel.addView(this)
            }
            panel.addView(Button(this).apply { text="บันทึกคีย์ช่อง ${index+1}"; setOnClickListener {
                runCatching {
                    val value=input.text.toString().trim().ifBlank { settings.key() }
                    require(value.isNotBlank()) { "กรุณากรอกคีย์ช่อง ${index+1}" }
                    val other=(0 until 5).filter { it!=index }.map { GeminiSettings(this@StudioActivity,StoryProvider.GEMINI,it) }.filter { it.hasSaved() }.map { it.key() }
                    require(other.none { it==value }) { "คีย์นี้ซ้ำกับช่องอื่น • กรุณาตรวจ" }
                    val modelName=model.text.toString().trim()
                    settings.save(value,modelName)
                    getSharedPreferences("gemini_key_pool",android.content.Context.MODE_PRIVATE).edit().putString("model",modelName).apply()
                }.onSuccess {
                    input.setText(""); input.hint="มีคีย์แล้ว • กรอกเฉพาะเมื่อต้องการเปลี่ยน"
                    status.text="บันทึกคีย์ช่อง ${index+1} แล้ว • ยังไม่ได้ทดสอบ"
                }.onFailure { notice(it.message ?: "บันทึกคีย์ไม่ได้") }
            } })
            panel.addView(Button(this).apply { text="ทดสอบคีย์ช่อง ${index+1}"; setOnClickListener {
                if(input.text.toString().isNotBlank()) { notice("กรุณาบันทึกคีย์ช่อง ${index+1} ก่อนทดสอบ"); return@setOnClickListener }
                val key=runCatching { settings.key() }.getOrNull().orEmpty()
                val selectedModel=model.text.toString().trim()
                if(key.isBlank()) { notice("ยังไม่มีคีย์ในช่อง ${index+1}"); return@setOnClickListener }
                isEnabled=false; status.text="กำลังทดสอบคีย์ช่อง ${index+1} • รอผล"
                val button=this
                Thread {
                    val passed=runCatching { StoryApiProbe.check(GeminiClient(key,selectedModel,{ false },automaticRetry=false)) }.isSuccess
                    runOnUiThread {
                        if(isFinishing || isDestroyed) return@runOnUiThread
                        button.isEnabled=true
                        status.text=if(passed) "คีย์ช่อง ${index+1} • ทดสอบผ่าน" else "คีย์ช่อง ${index+1} • ทดสอบไม่ผ่าน ตรวจคีย์ โมเดล สิทธิ์ และโควตา"
                    }
                }.start()
            } })
            panel.addView(Button(this).apply { text="ลบคีย์ช่อง ${index+1}"; setOnClickListener {
                AlertDialog.Builder(this@StudioActivity).setTitle("ลบคีย์ Gemini ช่อง ${index+1}?")
                    .setMessage("ลบเฉพาะคีย์ช่องนี้จากเครื่อง • คีย์ช่องอื่นไม่เปลี่ยน")
                    .setPositiveButton("ลบ") { _,_ -> settings.clear(); input.setText(""); status.text="ลบคีย์ช่อง ${index+1} แล้ว"; input.hint="วาง Gemini API Key ช่อง ${index+1}" }
                    .setNegativeButton("ยกเลิก",null).showNavigationDirector()
            } })
        }
        panel.addView(Button(this).apply { text="เปิด Google AI Studio เพื่อสร้างคีย์"; setOnClickListener {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(StoryProvider.GEMINI.keyUrl))) }.onFailure { notice("เปิด Google AI Studio ไม่ได้") }
        } })
        AlertDialog.Builder(this).setTitle("Gemini • คีย์ 1–5")
            .setView(ScrollView(this).apply { addView(panel) })
            .setPositiveButton("เสร็จสิ้น") { _,_ -> afterSave?.invoke() }
            .setNegativeButton("ปิด",null).showNavigationDirector()
    }
    private fun storyProviderSettings(provider: StoryProvider,afterSave: (() -> Unit)?=null) {
        if(provider==StoryProvider.GEMINI) { geminiMultiKeyDialog(afterSave); return }
        val settings=GeminiSettings(this,provider)
        val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(8),dp(16),dp(8)) }
        panel.addView(TextView(this).apply { text="${provider.label} • คีย์เก็บแยกและเข้ารหัสบนเครื่อง ไม่ส่งออกในสำรองข้อมูล • ระบบเลือกและส่งต่อระหว่างค่ายอัตโนมัติ • ส่งเฉพาะข้อความบท/ลักษณะตัวละคร ไม่ส่งรูป MASTER • โควตาและค่าบริการขึ้นกับบัญชีแต่ละค่าย" })
        val key=EditText(this).apply { hint=if(settings.hasKey()) "มีคีย์แล้ว • ว่างเพื่อใช้คีย์เดิม" else "${provider.label} API Key"; inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; setSingleLine(true); panel.addView(this) }
        val model=EditText(this).apply { hint="ชื่อโมเดล"; setSingleLine(true); setText(settings.model()); panel.addView(this) }
        if(provider==StoryProvider.GROQ) panel.addView(TextView(this).apply { text="โมเดลที่รองรับ: "+GroqClient.MODELS.joinToString(" / ")+" • ครั้งละ 2 ซีน • เว้นคำขออย่างน้อย 65 วินาทีเพื่อลดการชนโควตาฟรี • หยุด / ทำต่อได้" })
        panel.addView(Button(this).apply { text="สร้างคีย์ ${provider.label}"; setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(provider.keyUrl))) } })
        panel.addView(Button(this).apply { text="บันทึกคีย์และทดสอบ ${provider.label}"; setOnClickListener {
            runCatching { settings.save(key.text.toString().trim().ifBlank { settings.key() },model.text.toString().trim()) }
                .onSuccess { key.setText(""); key.hint="มีคีย์แล้ว • ว่างเพื่อใช้คีย์เดิม"; testStoryApis(listOf(provider)) }
                .onFailure { notice("ตรวจคีย์และชื่อโมเดลก่อนทดสอบ") }
        } })
        val dialog=AlertDialog.Builder(this).setTitle("${provider.label} • ตั้งค่า API")
            .setView(ScrollView(this).apply { addView(panel) }).setPositiveButton("บันทึก",null)
            .setNeutralButton("ลบคีย์") { _,_ -> settings.clear(); notice("ลบคีย์ ${provider.label} จากเครื่องแล้ว") }.setNegativeButton("ปิด",null).showNavigationDirector()
        dialog.getButton(-1).setOnClickListener {
            runCatching { settings.save(key.text.toString().trim().ifBlank { settings.key() },model.text.toString().trim()) }
                .onSuccess { dialog.dismiss(); afterSave?.invoke() ?: notice("บันทึก ${provider.label} แล้ว • ระบบเลือกค่ายอัตโนมัติ") }
                .onFailure { Toast.makeText(this,it.message ?: "บันทึกไม่ได้",Toast.LENGTH_LONG).show() }
        }
    }
    private fun startGeminiJob(folder: File): Boolean {
        if(GeminiStoryService.running) { notice("มีงานเขียนบทกำลังทำงานอยู่ กรุณารอหรือหยุดงานเดิมก่อน"); return false }
        val intent=Intent(this,GeminiStoryService::class.java).setAction(GeminiStoryService.START_EXPLICIT).putExtra("project",folder.name)
        val foregroundFailure=runCatching {
            checkNotNull(androidx.core.content.ContextCompat.startForegroundService(this,intent))
        }.exceptionOrNull() ?: return true
        val fallback=runCatching {
            check(lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
            checkNotNull(startService(intent.putExtra(GeminiStoryService.VISIBLE_START,true)))
        }
        if(fallback.isSuccess) {
            Toast.makeText(this,"กำลังเขียนบท • เปิดแอปไว้ระหว่างทำงาน",Toast.LENGTH_LONG).show()
        } else {
            val reason=fallback.exceptionOrNull()?.javaClass?.simpleName
            AlertDialog.Builder(this).setTitle("ยังเริ่มงานเขียนบทไม่ได้")
                .setMessage("ระบบเริ่มบริการไม่ได้ (${foregroundFailure.javaClass.simpleName} / $reason) • บันทึกการตั้งค่าเรื่องไว้แล้ว")
                .setPositiveButton("ลองเริ่มเรื่องเดิม") { _,_ -> startGeminiJob(folder) }
                .setNegativeButton("ปิด",null).showNavigationDirector()
        }
        return fallback.isSuccess
    }
    private fun resolvePendingCharacterName() {
        if(GeminiStoryService.running) { notice("กรุณาหยุดงานก่อนแก้ชื่อ"); return }
        val job=File(project,"gemini_job")
        val status=readGeminiStatus() ?: return notice("ไม่พบสถานะงาน")
        val match=Regex("EP ([0-9]+) ซีน ([0-9]+): พบชื่อภาษาอังกฤษ '(${CharacterAliasRegistry.token})'").find(status.optString("message"))
            ?: return notice("ไม่พบชื่อที่ต้องจับคู่ในสถานะปัจจุบัน")
        val ep=match.groupValues[1].toInt()
        val sceneNumber=match.groupValues[2].toInt()
        val files=job.listFiles().orEmpty().filter { it.name.matches(Regex("EP%02d_[0-9]+[.]json[.]pending[.]json".format(ep))) }
        val candidates=files.filter { file -> runCatching {
            val rows=GeminiStoryFiles.read(file).getJSONArray("scenes")
            (0 until rows.length()).count { rows.getJSONObject(it).optInt("scene")==sceneNumber }==1
        }.getOrDefault(false) }
        if(candidates.size!=1) { notice("ไม่พบช่วงซีนที่ค้างเพียงรายการเดียว จึงยังไม่แก้ข้อมูล"); return }
        val file=candidates.single()
        val specFile=File(job,"spec.json")
        val state=runCatching {
            val batch=GeminiStoryFiles.read(file)
            val spec=GeminiStoryFiles.read(specFile)
            Triple(batch.toString(),spec,PendingNameReview.collectPending(job,spec,CharacterAliasRegistry.read(job)))
        }.getOrElse { notice("อ่านรายการที่ค้างไม่ได้ กรุณาตรวจงานเดิม"); return }
        val (snapshot,spec,issues)=state
        if(issues.isEmpty()) {
            if(!StoryProvider.ready(this)) { geminiSettings { geminiJobMenu() }; return }
            runCatching {
                GeminiStoryFiles.write(specFile,StoryProvider.configure(this,GeminiStoryFiles.read(specFile)))
                startGeminiJob(project)
            }.onFailure { notice("เริ่มงานต่อไม่ได้: "+(it.message ?: "กรุณาลองใหม่")) }
            return
        }
        val definitions=CharacterAliasRegistry.definitions(job,spec)
        val groups=PendingNameReview.groups(issues,definitions)
        choiceMenu("EP $ep • ชื่อที่ต้องตรวจ (${groups.size})",groups.map { "${it.alias} • ${it.locations.joinToString(", ")}" }) { index ->
            val group=groups[index]
            val issue=group.items.first()
            val people=group.people
            if(people.isEmpty() || people.map { it.optString("name") }.distinct().size!=people.size) {
                notice("รายชื่อตัวละครในซีนไม่ครบหรือซ้ำ กรุณาตรวจบทก่อน"); return@choiceMenu
            }
            val suggestions=CharacterIdentitySuggestions.suggested(issue.alias,people,definitions)
            val recommended=if(suggestions.size==1)
                "ชื่อที่อาจตรงกับ MASTER: ${suggestions.single().optString("name")} • ต้องยืนยันก่อน"
                else if(suggestions.size>1) "มีหลายชื่อที่อาจตรงกัน • กรุณาตรวจ MASTER" else "ยังไม่พบชื่อที่ตรงกัน • กรุณาเลือกจาก MASTER"
            val panel=LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL
                setPadding(dp(16),dp(8),dp(16),dp(8))
            }
            panel.addView(TextView(this).apply {
                text="ชื่อในบท: ${issue.alias}\nซีนที่ได้รับผลกระทบ: ${group.locations.joinToString(", ")}\n$recommended"
                textSize=DirectorUiMetrics.CARD_TITLE; setTextColor(gold); setPadding(0,0,0,dp(8))
            })
            panel.addView(TextView(this).apply {
                text="ข้อความในซีน: ${issue.action}\nแตะเพื่อขยาย"
                textSize=DirectorUiMetrics.DESCRIPTION; setTextColor(ice)
                setPadding(0,dp(6),0,dp(8))
                setOnClickListener {
                    AlertDialog.Builder(this@StudioActivity).setTitle("การกระทำในซีน ${issue.scene}")
                        .setMessage(issue.action).setPositiveButton("ปิด",null).showDirector()
                }
            })
            panel.addView(TextView(this).apply {
                text="ตรวจภาพ MASTER และชื่อให้แน่ใจก่อนยืนยัน • ระบบจะจดจำภายในเรื่องนี้"
                textSize=DirectorUiMetrics.STATUS; setTextColor(muted)
            })
            AlertDialog.Builder(this).setTitle("🎭 ตรวจตัวละคร • ซีน ${issue.scene}")
                .setView(panel)
                .setPositiveButton("เลือกจาก MASTER") { _,_ ->
                    val ordered=suggestions + people.filterNot { candidate ->
                        suggestions.any { it.optString("name")==candidate.optString("name") && it.optString("master")==candidate.optString("master") }
                    }
                    chooseStoryCharacterGrid("เลือกตัวละครที่ตรงกับ ${issue.alias}",ordered) { selected ->
                        val person=ordered[selected]
                        val chosen=person.getString("name")
                        val master=person.getString("master")
                        AlertDialog.Builder(this).setTitle("ยืนยันตัวละคร")
                            .setMessage("จับคู่ ${issue.alias} กับ $chosen สำหรับเรื่องนี้ แล้วตรวจชื่อที่เหลือต่อ?")
                            .setPositiveButton("ยืนยัน") { _,_ ->
                                if(GeminiStoryService.running) { notice("งานกำลังทำงานอยู่ กรุณาหยุดก่อน"); return@setPositiveButton }
                                runCatching {
                                    require(GeminiStoryFiles.read(file).toString()==snapshot) { "ซีนที่ค้างเปลี่ยนไป กรุณาเปิดรายการใหม่" }
                                    val freshSpec=GeminiStoryFiles.read(specFile)
                                    val fresh=CharacterAliasRegistry.definitions(job,freshSpec)
                                    require(fresh.count { it.optString("name")==chosen && it.optString("master").equals(master,true) }==1) { "ตัวละครหรือ MASTER ไม่ตรงทะเบียนเรื่อง" }
                                    require(PendingNameReview.groups(PendingNameReview.collectPending(job,freshSpec,CharacterAliasRegistry.read(job)),fresh).singleOrNull { it.alias.equals(issue.alias,true) }?.people?.any { it.optString("name")==chosen && it.optString("master").equals(master,true) }==true) { "ตัวละครไม่ตรงกับทุกซีนที่เกี่ยวข้อง" }
                                    require(fresh.none { it.optString("name")!=chosen && it.optString("english_name").equals(issue.alias,true) }) { "ชื่อนี้เป็นชื่อของตัวละครอื่นในทะเบียน" }
                                    val registry=CharacterAliasRegistry.read(job)
                                    val owner=fresh.single { it.optString("name")==chosen && it.optString("master").equals(master,true) }
                                    CharacterAliasRegistry.add(registry,issue.alias,chosen,master,owner.getString("character_id"))
                                    CharacterAliasRegistry.save(job,registry)
                                }.onSuccess { resolvePendingCharacterName() }
                                 .onFailure { notice("บันทึกการจับคู่ไม่ได้: "+(it.message ?: "กรุณาลองใหม่")) }
                            }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
                    }
                }.setNegativeButton("กลับ",null).showNavigationDirector()
        }
    }
    private fun regeneratePendingScene() {
        if(GeminiStoryService.running) return notice("กรุณาหยุดงานก่อน")
        val job=File(project,"gemini_job")
        val match=Regex("EP ([0-9]+) ซีน ([0-9]+): พบชื่อภาษาอังกฤษ").find(readGeminiStatus()?.optString("message").orEmpty())
            ?: return notice("ไม่พบซีนที่ต้องแก้ในสถานะปัจจุบัน")
        val ep=match.groupValues[1].toInt()
        val scene=match.groupValues[2].toInt()
        val candidates=job.listFiles().orEmpty().filter { it.name.matches(Regex("EP%02d_[0-9]+[.]json[.]pending[.]json".format(ep))) }.filter { file ->
            runCatching {
                val rows=GeminiStoryFiles.read(file).getJSONArray("scenes")
                (0 until rows.length()).count { rows.getJSONObject(it).optInt("scene")==scene }==1
            }.getOrDefault(false)
        }
        if(candidates.size!=1) return notice("ไม่พบช่วงซีนที่ค้างเพียงรายการเดียว จึงยังไม่แก้ข้อมูล")
        AlertDialog.Builder(this).setTitle("เขียนซีนที่ค้างใหม่")
            .setMessage("สำรองช่วงเดิม แล้วเขียนใหม่เฉพาะ EP $ep ซีน $scene โดยใช้โครงเรื่องเดิม เนื้อหาซีนอาจเปลี่ยน ซีนที่บันทึกแล้วจะยังคงอยู่")
            .setPositiveButton("เขียนซีนใหม่") { _,_ ->
                if(GeminiStoryService.running) notice("กรุณาหยุดงานก่อน")
                else runCatching {
                    GeminiStoryEngine.prepareSceneRegeneration(job,candidates.single(),ep,scene)
                    if(!StoryProvider.ready(this)) geminiSettings { geminiJobMenu() }
                    else {
                        val specFile=File(job,"spec.json")
                        GeminiStoryFiles.write(specFile,StoryProvider.configure(this,GeminiStoryFiles.read(specFile)))
                        startGeminiJob(project)
                    }
                }.onFailure { notice("เตรียมซีนใหม่ไม่ได้: "+(it.message ?: "กรุณาตรวจงานเดิม")) }
            }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    /** Shared recovery presentation for the home mini card and paused-job dialog. */
    private fun showCharacterRecovery(status: JSONObject?) {
        val outer=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(16),dp(14),dp(16),dp(16))
            background=backdrop(Color.rgb(8,36,67),Color.rgb(6,21,43),Color.rgb(66,175,226))
        }
        outer.addView(TextView(this).apply {
            text="${MiniStoryProgress.provider(status)} • บันทึกแล้ว ${MiniStoryProgress.percent(status)}%"
            textSize=DirectorUiMetrics.CARD_TITLE; setTypeface(null,Typeface.BOLD); setTextColor(gold)
            setPadding(0,0,0,dp(7))
        })
        outer.addView(RainbowStoryProgress(this).apply {
            show(MiniStoryProgress.percent(status),false)
        },LinearLayout.LayoutParams(-1,dp(12)).apply { bottomMargin=dp(12) })
        outer.addView(TextView(this).apply {
            text="⚠ ${MiniStoryRecovery.reason(status)}\n${MiniStoryRecovery.explanation(status)}"
            textSize=DirectorUiMetrics.DESCRIPTION; setTextColor(ice)
            setPadding(0,0,0,dp(12))
        })
        fun recoveryButton(title: String,primary: Boolean=false,action: ()->Unit) {
            outer.addView(TextView(this).apply {
                text=title
                textSize=DirectorUiMetrics.CARD_TITLE; setTypeface(null,Typeface.BOLD)
                gravity=Gravity.CENTER_VERTICAL
                setTextColor(if(primary) Color.rgb(28,25,23) else ice)
                background=if(primary) backdrop(Color.rgb(255,198,76),Color.rgb(231,150,21))
                    else backdrop(Color.rgb(17,79,123),Color.rgb(15,41,76),Color.rgb(58,172,221))
                setPadding(dp(15),dp(15),dp(12),dp(15))
                isClickable=true; isFocusable=true
                setOnClickListener { action() }
            },LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(9) })
        }
        val dialog=AlertDialog.Builder(this).setTitle("🎬 DIRECTOR X • จัดการงานค้าง")
            .setView(outer).setNegativeButton("กลับหน้าหลัก",null).showDirector()
        recoveryButton("① 🎭 ตรวจ MASTER และจับคู่ชื่อตัวละคร\nรักษาบทและซีนที่ผ่านแล้ว",true) {
            dialog.dismiss(); resolvePendingCharacterName()
        }
        recoveryButton("② ▶ เขียนเฉพาะซีนที่ค้างใหม่\nใช้เมื่อไม่สามารถแก้ชื่อได้ • บทซีนอาจเปลี่ยน") {
            dialog.dismiss(); regeneratePendingScene()
        }
        recoveryButton("③ ⚙ ตั้งค่า API") {
            dialog.dismiss(); geminiSettings()
        }
    }

    private fun geminiJobMenu() {
        val state=readGeminiStatus()?.optString("state")
        if(state=="complete" && plan!=null) { if(plan!!.optString("content_profile")==AutoDirectorContent.profile) autoDirectorMenu() else episodesMenu(); return }
        if(GeminiStoryService.running && GeminiStoryService.projectId!=project.name) {
            notice("AI กำลังประมวลผลอีกโครงการหนึ่ง กรุณารอหรือเปิดโครงการนั้นก่อน")
            return
        }
        if(GeminiStoryService.running) {
            val jobProject=project.name
            val panel=progressPanel()
            pendingStoryPercent=progressLine(panel,DirectorUiMetrics.CARD_TITLE)
            pendingStoryBar=RainbowStoryProgress(this).also { panel.addView(it,LinearLayout.LayoutParams(-1,dp(14))) }
            val live=progressLine(panel,15f).apply { text=geminiStatusText(readGeminiStatus(),true); setTextIsSelectable(true) }
            geminiLiveDialog=live
            val dialog=AlertDialog.Builder(this).setTitle("เขียนบท AI")
                .setView(ScrollView(this).apply { addView(panel) })
                .setPositiveButton("ย่อหน้าต่าง",null).setNeutralButton("หยุดงาน") { _,_ ->
                    if(project.name==jobProject && GeminiStoryService.running && GeminiStoryService.projectId==jobProject)
                        startService(Intent(this,GeminiStoryService::class.java).setAction(GeminiStoryService.CANCEL).putExtra("project",jobProject))
                    else notice("งานเปลี่ยนแล้ว กรุณาเปิดรายละเอียดใหม่")
                }
                .setNegativeButton("ปิด",null).showNavigationDirector()
            dialog.setOnDismissListener { if(geminiLiveDialog===live) { geminiLiveDialog=null; pendingStoryBar=null; pendingStoryPercent=null } }
        } else {
            val status=readGeminiStatus()
            if(MiniStoryRecovery.characterNameIssue(status)) {
                showCharacterRecovery(status)
                return
            }
            AlertDialog.Builder(this).setTitle("เขียนบทต่อจากที่บันทึก")
                .setMessage(geminiStatusText(readGeminiStatus(),true)+"\nจะใช้ ${StoryProvider.label(this@StudioActivity)} และโมเดลที่ตั้งค่าปัจจุบัน เขียนเฉพาะช่วงที่ยังไม่สำเร็จ")
                .setPositiveButton("ทำต่อ") { _,_ ->
                    if(!StoryProvider.ready(this)) geminiSettings { geminiJobMenu() }
                    else runCatching {
                        val specFile=File(project,"gemini_job/spec.json"); val spec=StoryProvider.configure(this,GeminiStoryFiles.read(specFile))
                        GeminiStoryFiles.write(specFile,spec); startGeminiJob(project)
                    }.onFailure { notice("อ่านงานเดิมไม่ได้ กรุณาเริ่มเรื่องใหม่") }
                }.setNeutralButton(if(readGeminiStatus()?.optString("message")?.contains("พบชื่อภาษาอังกฤษ")==true) "แก้ซีนที่ค้าง" else "ตั้งค่า API") { _,_ ->
                    if(readGeminiStatus()?.optString("message")?.contains("พบชื่อภาษาอังกฤษ")==true)
                        choiceMenu("แก้ซีนที่ค้าง",listOf("จับคู่ชื่อตัวละคร","เขียนซีนที่ค้างใหม่","ตั้งค่า API")) { when(it) { 0 -> resolvePendingCharacterName(); 1 -> regeneratePendingScene(); else -> geminiSettings() } }
                    else geminiSettings()
                }.setNegativeButton("ปิด",null).showNavigationDirector()
        }
    }
    private fun landscapeCopyMenu() {
        val source=plan ?: return notice("ยังไม่มีบทให้ทำสำเนา")
        AlertDialog.Builder(this).setTitle("สร้างสำเนาแนวตั้ง 9:16")
            .setMessage("เก็บเรื่องเดิมไว้ แล้วทำสำเนาบทกับ MASTER เพื่อสร้างปก ภาพ และวิดีโอใหม่เป็นแนวตั้ง 1080×1920 • ไม่ยืดหรือครอปภาพ/คลิปเก่าอัตโนมัติ ต้องตรวจภาพใหม่ก่อนใช้ Flow")
            .setPositiveButton("สร้างสำเนา") { _,_ ->
                val original=project
                val folder=File(base,UUID.randomUUID().toString())
                runCatching {
                    folder.mkdirs()
                    listOf("original_masters","masters").forEach { name -> val refs=File(original,name); if(refs.isDirectory) check(refs.copyRecursively(File(folder,name))) }
                    val copy=LandscapeProduction.copyPlan(source).put("portrait_copy_of",original.name)
                    GeminiStoryFiles.write(File(folder,"story.json"),copy)
                    prefs.edit().putString("project",folder.name).apply(); render()
                    notice("สร้างสำเนาแนวตั้งแล้ว • สร้างปกและภาพใหม่ จากนั้นนำเข้ามาตรวจและสร้างวิดีโอ 9:16")
                }.onFailure { folder.deleteRecursively(); notice(it.message ?: "สร้างสำเนาไม่ได้") }
            }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private fun autoDirectorMenu() {
        choiceMenu("DIRECTOR X",listOf("สร้างเรื่องใหม่ • เลือกหมวดหลัก / AI คิดพล็อต","ขั้นตอน 1 • ดูโครงเรื่องปัจจุบัน","ขั้นตอน 2–4 • ผลิตงานทีละตอน","ส่งออก ZIP • ตอนละ 2 ไฟล์","คำสั่งภาพ / Flow • เลือก EP","ตรวจจุดที่ควรทบทวน")) { action ->
            if(action==0) { flowPlanning(true); return@choiceMenu }
            val story=plan
            if(story==null) { if(File(project,"gemini_job/spec.json").isFile) geminiJobMenu() else notice("ยังไม่มีบท กรุณาสร้างเรื่องใหม่หรือนำเข้าบทก่อน"); return@choiceMenu }
            if(story.optString("content_profile")!=AutoDirectorContent.profile) {
                notice("เรื่องนี้ใช้รูปแบบเดิม เลือกสร้างเรื่องใหม่ใน DIRECTOR X เพื่อเลือกเวลาคลิป เสื้อผ้า 4 ส่วน และไฟล์ Gemini / Flow XML"); return@choiceMenu
            }
            if(story.optString("aspect_ratio","16:9")!="9:16") { landscapeCopyMenu(); return@choiceMenu }
            val wardrobeIssues=AutoDirectorWardrobe.issues(AutoDirectorWardrobe.shots(story))
            if(action in 2..4 && wardrobeIssues.isNotEmpty()) { notice(wardrobeIssues.take(12).joinToString("\n")); return@choiceMenu }
            val revision=EpisodeMedia.digest(File(project,"story.json"))
            val phaseKey="autodirector_${project.name}_$revision"
            when(action) {
                1 -> {
                    showFlowCode("ขั้นตอน 1 • โครงเรื่อง",AutoDirectorContent.outline(story),"AD_01_OUTLINE.txt")
                    prefs.edit().putBoolean(phaseKey+"_outline",true).apply()
                }
                2 -> {
                    val eps=story.getJSONArray("episodes")
                    choiceMenu("เลือก EP",(0 until eps.length()).map { i -> "EP.${i+1} ${eps.getJSONObject(i).optString("title")}" }) { index ->
                        val number=eps.getJSONObject(index).getInt("ep"); val key=phaseKey+"_ep$number"
                        choiceMenu("EP.$number • เลือกทำทีละขั้น",listOf("ภาพ EP.$number • ปกและซีน","บทพูด EP.$number","วิดีโอ EP.$number • ทีละซีนพร้อมเสียง","XML EP.$number • ขั้นสูง")) { stage ->
                            val reached=prefs.getInt(key,0)
                            val code=when(stage) {
                                0,2 -> ""
                                1 -> AutoDirectorContent.dialogue(story,number)
                                else -> AutoDirectorContent.flowXml(story,number)
                            }
                            val file=when(stage) { 0 -> "AD_EP%02d_IMAGES_GEMINI.txt"; 1 -> "AD_EP%02d_DIALOGUE.txt"; else -> "AD_EP%02d_FLOW.xml" }.format(number)
                            when(stage) {
                                0 -> productionTaskDeck(story,number,true)
                                2 -> productionTaskDeck(story,number,false)
                                else -> showFlowCode("Phase ${if(stage==3) 4 else 3} • EP.$number",code,file)
                            }
                            prefs.edit().putInt(key,maxOf(reached,minOf(stage+1,3))).apply()
                        }
                    }
                }
                4 -> commandCardsMenu()
                5 -> notice(ContinuityReview.review(story).joinToString("\n").ifBlank { "ไม่พบข้อสังเกตจากข้อมูลที่ตรวจได้ • ยังต้องตรวจเนื้อเรื่องและภาพจริงด้วยตนเอง" })
                3 -> {
                    val issues=FlowProductionPack.issues(story)
                    if(issues.isNotEmpty()) notice(issues.take(30).joinToString("\n")) else { starterFlowPack=false; flowPackPicker.launch(StoryFiles.zipName(story.optString("title"))) }
                }
            }
        }
    }
    private fun postDetails(story: JSONObject): AlertDialog {
        // The mode belongs to the project. A legacy project keeps its saved drafts and editor.
        val useCreativeSeo=CreativeMode.api(story)
        val episodes=story.optJSONArray("episodes")
        val count=episodes?.length() ?: 0
        val projectKey=project.absolutePath
        val store=getSharedPreferences("social_post_drafts", MODE_PRIVATE)
        var index=if(count>0) 0 else -1
        var field=SocialPostText.Field.FACEBOOK
        var loading=false
        var dirty=false
        val platformButtons=mutableMapOf<SocialPostText.Field,Button>()
        val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(12),dp(12),dp(12),dp(12)); setBackgroundColor(Color.rgb(12,24,41)) }
        fun label(value:String)=TextView(this).apply { text=value; setTextColor(Color.WHITE); textSize=DirectorUiMetrics.DESCRIPTION; panel.addView(this) }
        fun surface(colors:IntArray, selected:Boolean=false)=android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,colors).apply {
            cornerRadius=dp(12).toFloat()
            setStroke(dp(if(selected) 2 else 1),if(selected) Color.rgb(85,235,255) else Color.rgb(45,70,100))
        }
        val palettes=mutableMapOf<Button,IntArray>()
        fun paint(button:Button, selected:Boolean=false) {
            val colors=if(button.isEnabled) palettes[button] ?: intArrayOf(Color.rgb(25,45,70),Color.rgb(25,45,70)) else intArrayOf(Color.rgb(65,72,84),Color.rgb(65,72,84))
            button.background=surface(colors,selected)
        }
        fun action(parent:LinearLayout, title:String, color:Int, click:()->Unit)=Button(this).apply {
            text=title; setTextColor(Color.WHITE); backgroundTintList=null; isAllCaps=false; textSize=DirectorUiMetrics.DESCRIPTION; minHeight=dp(48); setPadding(dp(8),dp(10),dp(8),dp(10))
            palettes[this]=intArrayOf(color,color); paint(this)
            setOnClickListener { click() }; parent.addView(this,LinearLayout.LayoutParams(if(parent.orientation==0) 0 else -1,-2,if(parent.orientation==0) 1f else 0f).apply { setMargins(dp(3),dp(4),dp(3),dp(4)) })
        }
        fun row()=LinearLayout(this).apply { orientation=0; panel.addView(this) }
        label("สื่อเผยแพร่และการค้นหา").apply { textSize=DirectorUiMetrics.DISPLAY; setTextColor(Color.rgb(255,194,76)) }
        label("ชื่อเรื่อง : "+story.optString("title"))
        label("ชื่อช่อง : "+story.optString("channel"))
        val episodeLabel=label("")
        val episodeTitleLabel=label("")
        val platformRow=row()
        val platformRow2=row()
        val youtubeRow=row()
        val fieldLabel=label("")
        val edit=EditText(this).apply { setTextColor(Color.WHITE); textSize=DirectorUiMetrics.CARD_TITLE; background=surface(intArrayOf(Color.rgb(16,34,55),Color.rgb(16,34,55))); setPadding(dp(12),dp(12),dp(12),dp(12)); minLines=6; maxLines=10; gravity=Gravity.TOP; inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE; panel.addView(this,LinearLayout.LayoutParams(-1,-2)) }
        val counter=label("")
        val progress=android.widget.ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply { panel.addView(this,LinearLayout.LayoutParams(-1,dp(8))) }
        val nav=row()
        val gold=Color.rgb(150,105,25)
        val blue=Color.rgb(35,75,155)
        val cyan=Color.rgb(0,100,125)
        val red=Color.rgb(175,35,50)
        val purple=Color.rgb(115,55,150)
        fun key():String {
            val ep=if(index>=0) episodes?.optJSONObject(index) else null
            return JSONArray().put(projectKey).put(if(index<0) "whole" else ep?.optString("id")?.takeIf { it.isNotBlank() } ?: ("ep:"+ (ep?.optInt("ep",index+1) ?: index+1))).put(field.name).toString()
        }
        fun save() { if(!loading && dirty) { store.edit().putString(key(),edit.text.toString()).apply(); dirty=false } }
        fun updateCounter() { counter.text=edit.text.length.toString()+" / "+field.limit+" ตัวอักษร"; val target=when(field) { SocialPostText.Field.FACEBOOK,SocialPostText.Field.DESCRIPTION -> 280; SocialPostText.Field.TIKTOK -> 150; SocialPostText.Field.TITLE -> 60; SocialPostText.Field.INSTAGRAM -> 200; else -> 1 }; val color=if(edit.text.length>field.limit) Color.rgb(255,90,90) else if(edit.text.length>=target) Color.rgb(80,210,140) else Color.rgb(80,180,255); counter.setTextColor(color); progress.max=field.limit; progress.progress=edit.text.length.coerceAtMost(field.limit); progress.progressTintList=ColorStateList.valueOf(color) }
        lateinit var prev:Button
        lateinit var next:Button
        lateinit var copy:Button
        fun refresh() {
            loading=true
            dirty=false
            val ep=if(index>=0) episodes?.optJSONObject(index) else null
            episodeLabel.text=if(index<0) "ประชาสัมพันธ์รวมทั้งเรื่อง" else "EP."+(index+1)+"/"+count
            episodeTitleLabel.text=ep?.optString("title").orEmpty().let { if(it.isBlank()) "" else "ชื่อตอน : "+it }
            episodeTitleLabel.visibility=if(episodeTitleLabel.text.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
            fieldLabel.text=field.label
            val selected=if(field in listOf(SocialPostText.Field.DESCRIPTION,SocialPostText.Field.TAGS)) SocialPostText.Field.TITLE else field
            platformButtons.forEach { (f,button) -> button.alpha=1f; button.isSelected=f==selected; paint(button,f==selected) }
            youtubeRow.visibility=if(field in listOf(SocialPostText.Field.TITLE,SocialPostText.Field.DESCRIPTION,SocialPostText.Field.TAGS)) android.view.View.VISIBLE else android.view.View.GONE
            edit.hint=if(useCreativeSeo) "กดสร้างข้อความใหม่ด้วย AI" else ""
            edit.setText(store.getString(key(),null) ?: if(useCreativeSeo) "" else SocialPostText.platform(story,index,field))
            prev.isEnabled=index>0
            paint(prev)
            next.isEnabled=index>=0 && index<count-1
            paint(next)
            copy.text="COPY "+field.label
            updateCounter()
            loading=false
        }
        fun select(f:SocialPostText.Field) { save(); field=f; refresh() }
        platformButtons[SocialPostText.Field.FACEBOOK]=action(platformRow,"Facebook",blue) { select(SocialPostText.Field.FACEBOOK) }
        platformButtons[SocialPostText.Field.TIKTOK]=action(platformRow,"TikTok",Color.rgb(15,18,24)) { select(SocialPostText.Field.TIKTOK) }.apply { setTextColor(Color.rgb(70,235,245)) }
        platformButtons[SocialPostText.Field.TITLE]=action(platformRow2,"YouTube",red) { select(SocialPostText.Field.TITLE) }
        platformButtons[SocialPostText.Field.INSTAGRAM]=action(platformRow2,"Instagram",purple) { select(SocialPostText.Field.INSTAGRAM) }.apply {
            backgroundTintList=null
            palettes[this]=intArrayOf(Color.rgb(105,45,170),Color.rgb(185,45,110)); paint(this)
        }
        action(youtubeRow,"Title",red) { select(SocialPostText.Field.TITLE) }
        action(youtubeRow,"Description",red) { select(SocialPostText.Field.DESCRIPTION) }
        action(youtubeRow,"Tags",red) { select(SocialPostText.Field.TAGS) }
        prev=action(nav,"ก่อนหน้า",purple) { save(); index--; refresh() }
        next=action(nav,"ถัดไป",cyan) { save(); index++; refresh() }
        action(panel,"เลือก EP / รวมทั้งเรื่อง",blue) {
            val choices=listOf("ประชาสัมพันธ์รวมทั้งเรื่อง")+(0 until count).map { "EP."+(it+1)+" • "+episodes?.optJSONObject(it)?.optString("title").orEmpty() }
            AlertDialog.Builder(this).setItems(choices.toTypedArray()) { _, which -> save(); index=which-1; refresh() }.show()
        }
        val regenerateButton=action(panel,"🔄 สร้างข้อความใหม่",blue) {
            fun regenerate() {
                if(useCreativeSeo) {
                    val context=CreativeSocial.seoContext(story,index)
                    val selectedField=field
                    val selectedKey=key()
                    val old=edit.text.toString()
                    creativeTask("seo/"+selectedKey+CreativeMode.digest(context+old),{ director,_ ->
                        JSONObject().put("text",CreativeSocial.seo(director,context,selectedField,old))
                    },{ result ->
                        if(key()==selectedKey && edit.text.toString()==old) edit.setText(result.getString("text"))
                    })
                    return
                }
                val first=SocialPostText.platform(story,index,field,0)
                val second=SocialPostText.platform(story,index,field,1)
                val replacement=if(edit.text.toString()==first) second else first
                if(replacement==edit.text.toString()) notice("ไม่มีสำนวนอื่นที่เหมาะสมกับข้อมูลนี้") else edit.setText(replacement)
            }
            if(store.contains(key())) AlertDialog.Builder(this).setMessage("แทนที่ข้อความที่บันทึกไว้หรือไม่?").setNegativeButton("ยกเลิก",null).setPositiveButton("แทนที่") { _,_ -> regenerate() }.show() else regenerate()
        }
        palettes[regenerateButton]=intArrayOf(blue,cyan); paint(regenerateButton)
        copy=action(panel,"COPY",gold) {
            val result=edit.text.toString()
            if(result.isBlank()) notice("ยังไม่มีข้อมูลให้คัดลอก")
            else if(result.length>field.limit) notice("ข้อความเกิน "+field.limit+" ตัวอักษร")
            else { save(); copyCommand(result, showConfirmation = false); android.widget.Toast.makeText(this,"คัดลอกข้อความแล้ว",android.widget.Toast.LENGTH_SHORT).show() }
        }
        palettes[copy]=intArrayOf(Color.rgb(145,92,12),Color.rgb(180,125,28)); paint(copy)
        action(panel,"บันทึกข้อความ",blue) { save(); notice("บันทึกข้อความแล้ว") }
        label("ตรวจความถูกต้องและการเปิดเผยตอนจบก่อนโพสต์ • ตรวจข้อกำหนดการเปิดเผยเนื้อหาที่สร้างด้วย AI ของแต่ละแพลตฟอร์ม")
        edit.addTextChangedListener(object:android.text.TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { updateCounter(); if(!loading) { dirty=true; save() } }
            override fun afterTextChanged(s:android.text.Editable?) {}
        })
        refresh()
        val dialog=AlertDialog.Builder(this).setView(ScrollView(this).apply { isFillViewport=true; setBackgroundColor(Color.rgb(12,24,41)); addView(panel) }).setNegativeButton("ย้อนกลับ",null).showNavigationDirector()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.window?.setBackgroundDrawable(surface(intArrayOf(Color.rgb(12,24,41),Color.rgb(12,24,41))))
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.apply { setTextColor(Color.WHITE); background=surface(intArrayOf(Color.rgb(12,24,41),Color.rgb(20,40,65))); (parent as? android.view.View)?.setBackgroundColor(Color.rgb(12,24,41)) }
        dialog.setOnDismissListener { save() }
        return dialog
    }
    private fun savedChannelNames(): List<String> = runCatching {
        val a=JSONArray(prefs.getString("story_channels","[]")); (0 until a.length()).map { a.optString(it).trim() }.filter { it.isNotBlank() }
    }.getOrDefault(emptyList())
    private fun chooseStoryChannel(done: (String)->Unit) {
        // Only the requested two channels are offered for new work. Existing stories stay untouched.
        val names=listOf("นายเปีย บ้านคลองขุด",originalChannel)
        choiceMenu("ขั้นแรก • เลือกชื่อช่อง",names) { index ->
            prefs.edit().putString("selected_story_channel",names[index]).apply()
            done(names[index])
        }
    }
    private var selectedStoryTopic: String = ""
    private fun chooseStoryTopic(index: Int, done: (Int) -> Unit) {
        val topics=ChannelCatalog.shortTopics(ChannelCatalog.allCategories[index].id)
        if(topics.isEmpty()) { selectedStoryTopic=""; done(index); return }
        choiceMenu("ขั้นที่ 3 • เลือกสถานการณ์ • ${ChannelCatalog.allCategories[index].name}",listOf("🎲 สุ่มสถานการณ์")+topics) { choice ->
            selectedStoryTopic=if(choice==0) topics.random() else topics[choice-1]
            done(index)
        }
    }
    private fun chooseTopicWithRandom(channel: String,category: String,topics: List<String>,done: (String)->Unit) {
        if(topics.isEmpty()) { notice("ไม่มีหมวดย่อยให้เลือก"); return }
        val prefKey="last_topic_"+java.lang.Integer.toUnsignedString((channel+"|"+category).hashCode(),16)
        var previous=prefs.getString(prefKey,"").orEmpty()
        fun accept(value: String) { prefs.edit().putString(prefKey,value).apply(); done(value) }
        lateinit var pick: ()->Unit
        pick={
            val choices=ChannelFeaturePolicy.candidates(topics,previous)
            val result=choices.random()
            previous=result
            choiceMenu("🎲 สุ่มได้ • $result",listOf("✅ ใช้หมวดนี้","🎲 สุ่มอีกครั้ง","↩ เลือกเอง")) { answer ->
                when(answer) { 0 -> accept(result); 1 -> pick(); else -> chooseTopicWithRandom(channel,category,topics,done) }
            }
        }
        choiceMenu("เลือกหมวดย่อย • $category",listOf("🎲 สุ่มหมวดย่อย")+topics) { choice ->
            if(choice==0) pick() else accept(topics[choice-1])
        }
    }
    private val socialDramaGroups = listOf(
        "❤️ ครอบครัวและความสัมพันธ์" to listOf("ครอบครัวและความกตัญญู", "ความรักและการทรยศ", "ผู้สูงอายุและคนถูกทอดทิ้ง", "เด็กและปัญหาครอบครัว", "เพื่อนแท้และเพื่อนทรยศ"),
        "🎭 ดราม่าเข้มข้นและความขัดแย้ง" to listOf("ความลับและการเปิดโปง", "การแก้แค้นและการให้อภัย", "มรดก เงินทอง และหนี้สิน", "ความโลภและการหลอกลวง", "คนดีถูกเข้าใจผิด"),
        "⚖️ ชีวิตและปัญหาสังคม" to listOf("คนจนและความเหลื่อมล้ำ", "เจ้านาย ลูกน้อง และที่ทำงาน", "ชุมชนและเพื่อนบ้าน", "โลกออนไลน์และภัยสังคม", "ชีวิตพลิกผันและเริ่มต้นใหม่"),
        "✨ แรงบันดาลใจและหักมุม" to listOf("กรรมตามสนองและผลของการกระทำ", "คนแปลกหน้าเปลี่ยนชีวิต", "น้ำใจและวีรบุรุษธรรมดา", "สัตว์เลี้ยงและความผูกพัน", "ดราม่าหักมุมและความจริงตอนจบ")
    )

    private fun chooseSocialDramaTopic(channel: String, category: String, done: (String) -> Unit) {
        val groups = socialDramaGroups
        val allTopics = groups.flatMap { it.second }
        val prefKey = "last_topic_" + java.lang.Integer.toUnsignedString((channel + "|" + category).hashCode(), 16)
        fun accept(topic: String) {
            prefs.edit().putString(prefKey, topic).apply()
            done(topic)
        }
        fun chooseGroup() {
            choiceMenu("เลือกกลุ่ม • ละครสั้นสะท้อนสังคม",
                listOf("🎲 สุ่มจากทุกกลุ่ม • 20 หมวด") + groups.map { "${it.first} (${it.second.size})" }) { group ->
                if (group == 0) {
                    val last = prefs.getString(prefKey, "").orEmpty()
                    val candidates = ChannelFeaturePolicy.candidates(allTopics, last)
                    accept(candidates.random())
                } else {
                    val selected = groups[group - 1]
                    choiceMenu("เลือกหมวดย่อย • ${selected.first}", selected.second) { topic ->
                        accept(selected.second[topic])
                    }
                }
            }
        }
        chooseGroup()
    }

    // Music/MV uses the existing MASTER, ChatGPT image-prompt and Flow workflows.
    // Drafts live in a separate file; existing story.json and EPs are never overwritten.
    private fun musicDraftFile() = File(project, "music_mv_draft.json")
    private fun musicDraft(): JSONObject {
        val file=musicDraftFile()
        val previous=File(file.parentFile,"music_mv_draft.previous.json")
        val pending=File(file.parentFile,file.name+".pending")
        for(candidate in listOf(file,pending,previous)) {
            val recovered=runCatching { JSONObject(candidate.readText()) }.getOrNull()
            if(recovered!=null) return recovered
        }
        check(!listOf(file,pending,previous).any { it.exists() }) {
            "ไม่สามารถอ่านข้อมูล MV เดิมได้ กรุณาสำรองไฟล์ก่อนแก้ไข"
        }
        return JSONObject().put("title", "").put("lyrics", "").put("genres", JSONArray())
            .put("mood", "อบอุ่น").put("language", "ไทย").put("duration_seconds", 180)
            .put("mode", "MV ผสมละคร").put("singer", "นายเปีย บ้านคลองขุด")
            .put("source", "เพลงใหม่").put("status", "ร่าง")
    }
    private fun saveMusicDraft(draft: JSONObject) {
        val file=musicDraftFile(); file.parentFile?.mkdirs()
        val tmp=File(file.parentFile, file.name+".pending")
        draft.put("updated_at_ms",System.currentTimeMillis())
        tmp.writeText(draft.toString(2))
        if(file.exists() && runCatching { JSONObject(file.readText()) }.isSuccess) file.copyTo(File(file.parentFile,"music_mv_draft.previous.json"),overwrite=true)
        check(tmp.renameTo(file)) { "บันทึกเพลงไม่สำเร็จ" }
    }
    private fun editMusicField(title: String, field: String, multiline: Boolean=false) {
        val target=project
        val draft=musicDraft()
        val original=draft.optString(field)
        val input=EditText(this).apply {
            setText(draft.optString(field))
            hint=title
            if(multiline) { minLines=7; maxLines=18; gravity=Gravity.TOP }
        }
        AlertDialog.Builder(this).setTitle(title).setView(input)
            .setPositiveButton("บันทึก") { _,_ ->
                runCatching {
                    require(project==target) { "โปรเจกต์เปลี่ยนแล้ว กรุณาเปิดใหม่" }
                    val latest=musicDraft()
                    require(latest.optString(field)==original) { "ข้อมูลนี้เปลี่ยนแล้ว กรุณาเปิดแก้ไขใหม่" }
                    latest.put(field,input.text.toString().trim())
                    saveMusicDraft(latest)
                }.onFailure { notice("บันทึกไม่สำเร็จ: ${it.message}") }
            }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private fun musicGenres() {
        val target=project
        val names=listOf("ลูกทุ่ง","เพื่อชีวิต","ป๊อป","เพลงเศร้า","เพลงรัก","เพลงใต้และเพลงท้องถิ่น","เพลงสนุกสนาน","เพลงครอบครัว","เพลงให้กำลังใจ","เพลงเล่าเรื่อง","เพลงอะคูสติก","เพลงย้อนยุค")
        val draft=musicDraft()
        val current=draft.optJSONArray("genres") ?: JSONArray()
        val original=current.toString()
        val checked=BooleanArray(names.size) { i -> (0 until current.length()).any { current.optString(it)==names[i] } }
        AlertDialog.Builder(this).setTitle("🎶 แนวเพลง • เลือกได้หลายแนว")
            .setMultiChoiceItems(names.toTypedArray(),checked) { _,index,value -> checked[index]=value }
            .setPositiveButton("บันทึก") { _,_ ->
                runCatching {
                    require(project==target) { "โปรเจกต์เปลี่ยนแล้ว กรุณาเปิดใหม่" }
                    val latest=musicDraft()
                    require((latest.optJSONArray("genres") ?: JSONArray()).toString()==original) { "แนวเพลงเปลี่ยนแล้ว กรุณาเปิดแก้ไขใหม่" }
                    latest.put("genres",JSONArray().apply { names.forEachIndexed { i,name -> if(checked[i]) put(name) } })
                    saveMusicDraft(latest)
                }.onSuccess { musicSettings() }.onFailure { notice("บันทึกไม่สำเร็จ: ${it.message}") }
            }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private var musicAudioProject: File? = null
    private val musicAudioPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = musicAudioProject
        musicAudioProject = null
        if (uri != null && target != null) {
            if (target != project) {
                notice("โปรเจกต์เปลี่ยนแล้ว กรุณาเลือกไฟล์ใหม่")
            } else {
                val pending = File(target, "music_audio.pending")
                runCatching {
                    val metadata = android.media.MediaMetadataRetriever()
                    val millis = try {
                        metadata.setDataSource(this, uri)
                        metadata.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                            ?: error("อ่านระยะเวลาเพลงไม่ได้")
                    } finally { metadata.release() }
                    require(millis in 1L..86400000L) { "ระยะเวลาเพลงไม่ถูกต้อง" }
                    contentResolver.openInputStream(uri)?.use { input ->
                        pending.outputStream().use { output -> input.copyTo(output) }
                    } ?: error("เปิดไฟล์เสียงไม่ได้")
                    require(pending.length() > 0) { "ไฟล์เสียงว่าง" }
                    val audio = File(target, "music_audio_" + UUID.randomUUID().toString())
                    check(pending.renameTo(audio)) { "บันทึกไฟล์เสียงไม่ได้" }
                    val draft = musicDraft()
                    draft.put("audio_file", audio.name)
                    draft.put("audio_duration_ms", millis)
                    draft.put("duration_seconds", ((millis + 999L) / 1000L).toInt())
                    saveMusicTimeline(draft)
                    notice("บันทึกเพลงต้นฉบับแล้ว • " + millis + " ms")
                }.onFailure { notice("นำเข้าเพลงไม่สำเร็จ: " + it.message) }
                pending.delete()
            }
        }
    }
    private fun importMusicAudio() {
        musicAudioProject = project
        musicAudioPicker.launch(arrayOf("audio/*"))
    }
    private fun musicSettings() {
        val draft=musicDraft()
        choiceMenu("🎶 ตั้งค่าเพลงและ MV",listOf(
            "🎵 ชื่อเพลง • ${draft.optString("title").ifBlank { "ยังไม่ระบุ" }}",
            "🎶 แนวเพลง • เลือกหลายแนว",
            "💗 อารมณ์ • ${draft.optString("mood")}",
            "🌏 ภาษา • ${draft.optString("language")}",
            "⏱️ ความยาวเพลง • ${draft.optInt("duration_seconds")} วินาที",
            "🎤 นักร้อง/พระเอก • ${draft.optString("singer")}",
            "🎬 รูปแบบ MV • ${draft.optString("mode")}",
            "🎧 นำเข้าเพลงต้นฉบับ • ${if(draft.optString("audio_file").isBlank()) "ยังไม่มี" else "บันทึกแล้ว"}"
        )) { i -> when(i) {
            0 -> editMusicField("ชื่อเพลง","title")
            1 -> musicGenres()
            2 -> choiceMenu("อารมณ์เพลง",listOf("อบอุ่น","โรแมนติก","เศร้า","สนุกสนาน","ฮึกเหิม","คิดถึง","ลึกลับ")) { n -> draft.put("mood",listOf("อบอุ่น","โรแมนติก","เศร้า","สนุกสนาน","ฮึกเหิม","คิดถึง","ลึกลับ")[n]);saveMusicDraft(draft) }
            3 -> editMusicField("ภาษาเพลง","language")
            4 -> choiceMenu("ความยาวเพลง",listOf("30 วินาที","60 วินาที","120 วินาที","180 วินาที","240 วินาที","กำหนดเองภายหลัง")) { n ->
                if(draft.optLong("audio_duration_ms",0)>0) notice("ใช้ระยะเวลาจริงจากไฟล์เสียงต้นฉบับ")
                else if(n<5) { draft.put("duration_seconds",listOf(30,60,120,180,240)[n]);saveMusicTimeline(draft) }
                else notice("แก้ไขความยาวผ่านไฟล์เพลงได้ในเวอร์ชันถัดไป")
            }
            7 -> importMusicAudio()
            5 -> editMusicField("นักร้องและพระเอกหลัก","singer")
            6 -> choiceMenu("รูปแบบ MV",listOf("MV เล่าเรื่อง","MV ร้องเพลง","MV ผสมละคร","เพลงประกอบละคร")) { n -> draft.put("mode",listOf("MV เล่าเรื่อง","MV ร้องเพลง","MV ผสมละคร","เพลงประกอบละคร")[n]);saveMusicDraft(draft) }
        } }
    }
    private fun musicSource() {
        choiceMenu("🔗 ต้นทางเพลง • ไม่แก้ไขบทเดิม",listOf(
            "🎵 เพลงใหม่","📌 สวัสดิการและสิทธิประโยชน์","💡 ความรู้และเตือนภัย",
            "🎬 ละครสั้นสะท้อนสังคม","🛍️ รีวิวและแนะนำสินค้า","🎞️ บทละคร/EP ในโปรเจกต์ปัจจุบัน"
        )) { i ->
            val draft=musicDraft()
            val source=listOf("เพลงใหม่","สวัสดิการและสิทธิประโยชน์","ความรู้และเตือนภัย","ละครสั้นสะท้อนสังคม","รีวิวและแนะนำสินค้า","บทละคร/EP ปัจจุบัน")[i]
            draft.put("source",source)
            if(i==5) {
                val story=plan
                if(story==null) { notice("ยังไม่มีบทละครในโปรเจกต์นี้ • บันทึกต้นทางแล้ว แต่ยังไม่ได้เชื่อมบท");saveMusicDraft(draft);return@choiceMenu }
                draft.put("story_title",story.optString("title"))
                draft.put("story_context",story.optString("synopsis").ifBlank { story.optString("premise") })
            }
            saveMusicDraft(draft)
            notice("บันทึกต้นทาง: $source • ข้อมูลบทละครเดิมไม่ถูกแก้ไข")
        }
    }
    private fun musicLyricPrompt(): String {
        val d=musicDraft();val genres=d.optJSONArray("genres") ?: JSONArray()
        return """DIRECTOR X • แต่งเพลงต้นฉบับสำหรับช่องนายเปีย บ้านคลองขุด
ชื่อเพลง: ${d.optString("title").ifBlank { "ให้ AI เสนอชื่อเพลงใหม่" }}
แนวเพลง: ${(0 until genres.length()).joinToString(", ") { genres.optString(it) }.ifBlank { "ลูกทุ่ง / เพลงเล่าเรื่อง" }}
อารมณ์: ${d.optString("mood")} | ภาษา: ${d.optString("language")}
ความยาวเป้าหมาย: ${d.optInt("duration_seconds")} วินาที
ต้นทาง: ${d.optString("source")} | เรื่อง: ${d.optString("story_title")}
บริบทเรื่อง: ${d.optString("story_context")}
นักร้องหลัก: ${d.optString("singer")}
แต่งเนื้อเพลงใหม่ทั้งหมด หลีกเลี่ยงการคัดลอกเพลงที่มีลิขสิทธิ์
แบ่ง Verse / Chorus / Bridge / Outro และระบุอารมณ์การร้อง
ตอบเป็นเนื้อเพลงที่สามารถนำมาแก้ไขและบันทึกใน DIRECTOR X ได้
นี่เป็นการสร้างคำสั่ง ไม่ใช่การผลิตเสียงร้องหรือดนตรีจริง""".trimIndent()
    }
    private fun musicDurationMs(draft: JSONObject): Long =
        draft.optLong("audio_duration_ms", draft.optInt("duration_seconds",180).toLong()*1000L)
            .coerceIn(1L,86400000L)

    private fun musicTimeline(draft: JSONObject): JSONArray {
        val duration = musicDurationMs(draft)
        val count = ((duration+7999L)/8000L).toInt()
        return JSONArray().apply {
            repeat(count) { index ->
                val start = index*8000L
                val end = minOf(start+8000L,duration)
                put(JSONObject().put("scene",index+1).put("start_ms",start)
                    .put("end_ms",end).put("production_ms",8000)
                    .put("usable_ms",end-start))
            }
        }
    }
    private fun saveMusicTimeline(draft: JSONObject) {
        draft.put("timeline",musicTimeline(draft))
        saveMusicDraft(draft)
    }
    private fun restoreMusicDraft() {
        val target=project
        val previous=File(target,"music_mv_draft.previous.json")
        val snapshot=runCatching { JSONObject(previous.readText()) }.getOrNull()
        if(snapshot==null) { notice("ไม่พบสำเนาข้อมูล MV ที่อ่านได้"); return }
        AlertDialog.Builder(this).setTitle("กู้คืนข้อมูล MV")
            .setMessage("ย้อนกลับไปยังข้อมูลที่บันทึกก่อนหน้า โดยเก็บข้อมูลปัจจุบันไว้เป็นสำเนา")
            .setPositiveButton("กู้คืน") { _,_ ->
                if(project!=target) notice("โปรเจกต์เปลี่ยนแล้ว กรุณาเปิดใหม่")
                else runCatching { saveMusicDraft(snapshot) }
                    .onSuccess { notice("กู้คืนข้อมูล MV แล้ว") }
                    .onFailure { notice("กู้คืนไม่สำเร็จ: "+it.message) }
            }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private fun musicSceneIssues(draft: JSONObject, scene: JSONObject): List<String> {
        val entry=draft.optJSONObject("scene_notes")?.optJSONObject(scene.getInt("scene").toString())
            ?: return listOf("ยังไม่มีข้อมูลซีน")
        val issues=mutableListOf<String>()
        if(entry.optLong("start_ms",-1L)!=scene.getLong("start_ms") ||
            entry.optLong("end_ms",-1L)!=scene.getLong("end_ms")) issues.add("ไทม์โค้ดเปลี่ยน")
        listOf("start_state" to "START STATE","end_state" to "END STATE",
            "image_prompt" to "Image Prompt","flow_prompt" to "Flow Prompt").forEach { (key,label) ->
            if(entry.optString(key).isBlank()) issues.add("ขาด "+label)
        }
        return issues
    }
    private fun resumeMusicScene() {
        val draft=musicDraft()
        val timeline=musicTimeline(draft)
        val next=(0 until timeline.length()).firstOrNull { musicSceneIssues(draft,timeline.getJSONObject(it)).isNotEmpty() }
        if(next==null) notice("ข้อมูลซีนครบแล้ว • ยังต้องตรวจคุณภาพภาพและเสียง")
        else editMusicScene(timeline.getJSONObject(next))
    }
    private fun reviewMusicDraft() {
        val draft=musicDraft()
        val expected=musicTimeline(draft)
        val saved=draft.optJSONArray("timeline")
        val audioName=draft.optString("audio_file")
        val audioPresent=audioName.isNotBlank() && File(audioName).name==audioName &&
            File(project,audioName).let { it.isFile && it.length()>0 }
        val timelineValid=saved!=null && saved.length()==expected.length() &&
            (0 until expected.length()).all { i ->
                val actual=saved.optJSONObject(i)
                val wanted=expected.getJSONObject(i)
                actual!=null && listOf("scene","start_ms","end_ms","production_ms","usable_ms").all { key ->
                    actual.optLong(key,-1L)==wanted.getLong(key)
                }
            }
        val incomplete=(0 until expected.length()).filter { musicSceneIssues(draft,expected.getJSONObject(it)).isNotEmpty() }
        val report=listOf(
            "ข้อมูลซีนครบ "+(expected.length()-incomplete.size)+"/"+expected.length(),
            (if(incomplete.isEmpty()) "ผ่าน" else "ไม่ผ่าน")+" • ความครบถ้วนของข้อมูลซีน",
            (if(draft.optString("lyrics").isNotBlank()) "ผ่าน" else "ไม่ผ่าน")+" • เนื้อเพลง",
            (if(audioPresent) "ผ่าน" else if(audioName.isBlank()) "รอดำเนินการ" else "ไม่ผ่าน")+" • ไฟล์เสียงต้นฉบับ",
            (if(timelineValid) "ผ่าน" else "ไม่ผ่าน")+" • ไทม์ไลน์ที่บันทึก",
            "รอดำเนินการ • ตรวจ MASTER / ความต่อเนื่อง / คุณภาพภาพและเสียง"
        ).joinToString("\n")
        AlertDialog.Builder(this).setTitle("ตรวจสอบข้อมูล MV").setMessage(report)
            .setPositiveButton("ปิด",null)
            .setNeutralButton("ซ่อมไทม์ไลน์") { _,_ ->
                runCatching { saveMusicTimeline(draft) }
                    .onSuccess { reviewMusicDraft() }
                    .onFailure { notice("บันทึกไม่สำเร็จ: "+it.message) }
            }.showDirector()
    }
    private fun musicSceneRepairPrompt(draft: JSONObject, scene: JSONObject): String {
        val number=scene.getInt("scene")
        val notes=draft.optJSONObject("scene_notes")
        return """ตรวจสอบและเสนอแก้ไขเฉพาะ SC$number ของ MV
รูปแบบ: ${draft.optString("mode")}
นักร้องหลัก: ${draft.optString("singer")}
ช่วงเวลา: ${scene.getLong("start_ms")}–${scene.getLong("end_ms")} ms
ผลิตคลิป 8 วินาที แนวตั้ง 9:16 ใช้จริง ${scene.getLong("usable_ms")} ms
ปัญหาที่ตรวจพบจากข้อมูล: ${musicSceneIssues(draft,scene).joinToString("; ").ifBlank { "ข้อมูลครบ แต่ยังไม่ได้ตรวจคุณภาพ" }}
ซีนก่อนหน้า: ${notes?.optJSONObject((number-1).toString())?.toString().orEmpty()}
ซีนปัจจุบัน: ${notes?.optJSONObject(number.toString())?.toString().orEmpty()}
ซีนถัดไป: ${notes?.optJSONObject((number+1).toString())?.toString().orEmpty()}
เนื้อเพลงต้นฉบับ: ${draft.optString("lyrics")}
เสนอ START STATE, END STATE, Image Prompt และ Flow Prompt ที่แก้ไขแล้ว พร้อมเหตุผลก่อน/หลัง
รักษา MASTER แยกบุคคล ชุด อุปกรณ์ และความต่อเนื่อง ห้ามเปลี่ยนซีนอื่น
ใช้เสียงต้นฉบับต่อเนื่อง ไม่สร้างเสียงร้องใหม่ ไม่เดาเวลาท่อนร้องหากไม่มีไทม์โค้ด
ระบุสิ่งที่ยังตรวจไม่ได้จากข้อมูลข้อความ ห้ามอ้างว่าตรวจภาพหรือเสียงจริงแล้ว
ส่งข้อเสนอให้ผู้ใช้ตรวจและบันทึกเอง ไม่แก้ข้อมูลต้นฉบับโดยอัตโนมัติ""".trimIndent()
    }
    private fun musicReviewSnapshot(draft: JSONObject): String =
        JSONObject(draft.toString()).apply { remove("updated_at_ms") }.toString()
    private fun resumeMusicReview() {
        val draft=musicDraft()
        val checkpoint=runCatching { JSONObject(File(project,"mv_review_checkpoint.json").readText()) }.getOrNull()
        if(checkpoint==null || checkpoint.optString("snapshot")!=musicReviewSnapshot(draft)) {
            notice("ไม่พบงาน AI ที่ตรงกับข้อมูลปัจจุบัน"); return
        }
        val timeline=musicTimeline(draft)
        val index=checkpoint.optInt("scene",0)-1
        if(index !in 0 until timeline.length()) { notice("ไม่พบซีนเดิม"); return }
        runMusicSceneReview(timeline.getJSONObject(index))
    }
    private val mvImageInspector=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) Thread {
            val report=runCatching {
                val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
                contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it,null,bounds) }
                require(bounds.outWidth>0 && bounds.outHeight>0) { "อ่านภาพไม่ได้" }
                val vertical=bounds.outWidth.toLong()*16L==bounds.outHeight.toLong()*9L
                "ภาพจริง: "+bounds.outWidth+" × "+bounds.outHeight+"\nสัดส่วน 9:16: "+(if(vertical) "ผ่าน" else "ไม่ผ่าน")+"\nMASTER และความต่อเนื่อง: ยังไม่ได้ตรวจ"
            }.getOrElse { "ตรวจภาพไม่สำเร็จ: "+it.message }
            runOnUiThread { if(!isFinishing && !isDestroyed) notice(report) }
        }.start()
    }
    private fun inspectMusicMedia() {
        val target=project
        val draft=musicDraft()
        val name=draft.optString("audio_file")
        if(name.isBlank() || File(name).name!=name) { notice("ยังไม่มีไฟล์เสียงต้นฉบับ"); return }
        Thread {
            val report=runCatching {
                val audio=File(target,name)
                require(audio.isFile && audio.length()>0) { "ไม่พบไฟล์เสียง" }
                val reader=android.media.MediaMetadataRetriever()
                try {
                    reader.setDataSource(audio.absolutePath)
                    val duration=reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: error("อ่านเวลาไม่ได้")
                    val hasAudio=reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)=="yes"
                    "แทร็กเสียง: "+(if(hasAudio) "พบ" else "ไม่พบ")+"\nระยะเวลาจริง: "+duration+" ms\nตรงกับไทม์ไลน์: "+(if(duration==musicDurationMs(draft)) "ผ่าน" else "ไม่ผ่าน")+"\nคุณภาพเสียงและ lip sync: ยังไม่ได้ตรวจ"
                } finally { reader.release() }
            }.getOrElse { "ตรวจไฟล์เสียงไม่สำเร็จ: "+it.message }
            runOnUiThread { if(!isFinishing && !isDestroyed && project==target) notice(report+"\nตรวจภาพและคลิปรายซีนได้จากไทม์ไลน์ MV") }
        }.start()
    }
    private fun runMusicSceneReview(scene: JSONObject) {
        val target=project
        val draft=musicDraft()
        val snapshot=musicReviewSnapshot(draft)
        val key=scene.getInt("scene").toString()
        val fields=listOf("start_state","end_state","image_prompt","flow_prompt","reason")
        val properties=JSONObject()
        fields.forEach { properties.put(it,JSONObject().put("type","string")) }
        val schema=JSONObject().put("type","object").put("properties",properties).put("required",JSONArray(fields))
        val providers=StoryProvider.eligible(this).filter { it.hasKey(this) }
        if(providers.isEmpty()) { notice("ยังไม่มี API ที่พร้อมใช้งาน"); return }
        val prompt=musicSceneRepairPrompt(draft,scene)+"\nตอบ JSON ตาม schema เท่านั้น"
        val stopped=java.util.concurrent.atomic.AtomicBoolean(false)
        val active=java.util.concurrent.atomic.AtomicReference<StoryTextClient?>(null)
        val checkpoint=File(target,"mv_review_checkpoint.json")
        val pending=File(target,"mv_review_checkpoint.pending")
        val prior=runCatching { JSONObject(checkpoint.readText()) }.getOrNull()
        val cached=prior?.takeIf { it.optString("snapshot")==snapshot && it.optInt("scene")==scene.getInt("scene") }?.optJSONObject("result")
        fun persistReview(result: JSONObject?) {
            val data=JSONObject().put("snapshot",snapshot).put("scene",scene.getInt("scene"))
            if(result!=null) data.put("result",result)
            pending.writeText(data.toString()); check(pending.renameTo(checkpoint))
        }
        if(runCatching { persistReview(cached) }.isFailure) { notice("บันทึกจุดกู้คืนไม่ได้"); return }
        val loading=AlertDialog.Builder(this).setMessage("AI กำลังตรวจซีน SC"+key).setNegativeButton("หยุด",null).showDirector()
        loading.setOnDismissListener { stopped.set(true); active.get()?.cancel() }
        Thread {
            var answer: JSONObject?=cached?.takeIf { value -> fields.all { value.opt(it) is String && value.optString(it).isNotBlank() } }
            for(provider in providers) {
                if(answer!=null) break
                if(stopped.get()) break
                answer=runCatching {
                    val client=StoryClientFactory.create(provider,provider.key(this),provider.model(this),{ stopped.get() },automaticRetry=false,context=this@StudioActivity)
                    active.set(client)
                    if(stopped.get()) throw java.util.concurrent.CancellationException()
                    client.generate(prompt,schema)
                }.getOrNull()?.takeIf { value -> fields.all { value.opt(it) is String && value.optString(it).isNotBlank() } }
                if(answer!=null) break
            }
            val result=answer
            runOnUiThread {
                if(stopped.get() || isFinishing || isDestroyed) return@runOnUiThread
                active.set(null); loading.dismiss()
                if(project!=target || musicReviewSnapshot(musicDraft())!=snapshot) { notice("ข้อมูลเปลี่ยนแล้ว กรุณาตรวจใหม่"); return@runOnUiThread }
                if(result==null) { notice("AI ไม่ส่งผลที่ครบถ้วน • ไม่มีการแก้ข้อมูล"); return@runOnUiThread }
                if(runCatching { persistReview(result) }.isFailure) { notice("บันทึกข้อเสนอ AI ไม่สำเร็จ"); return@runOnUiThread }
                val before=draft.optJSONObject("scene_notes")?.optJSONObject(key)
                val comparison=fields.joinToString("\n\n") { field -> field+"\nเดิม: "+before?.optString(field).orEmpty()+"\nเสนอ: "+result.optString(field) }
                AlertDialog.Builder(this).setTitle("ตรวจข้อเสนอ AI • SC"+key)
                    .setView(ScrollView(this).apply { addView(TextView(context).apply { text=comparison; setPadding(dp(16),dp(12),dp(16),dp(12)); setTextIsSelectable(true) }) })
                    .setPositiveButton("ยืนยันแก้ซีน") { _,_ ->
                        runCatching {
                            require(project==target && musicReviewSnapshot(musicDraft())==snapshot) { "ข้อมูลเปลี่ยนแล้ว" }
                            val all=draft.optJSONObject("scene_notes") ?: JSONObject()
                            val entry=before ?: JSONObject()
                            fields.filter { it!="reason" }.forEach { entry.put(it,result.getString(it)) }
                            entry.put("review_reason",result.getString("reason")).put("start_ms",scene.getLong("start_ms")).put("end_ms",scene.getLong("end_ms"))
                            all.put(key,entry); draft.put("scene_notes",all)
                            saveMusicTimeline(draft)
                            checkpoint.delete()
                        }.onSuccess { showMusicTimeline() }.onFailure { notice("บันทึกไม่สำเร็จ: "+it.message) }
                    }.setNegativeButton("ไม่แก้ไข",null).showDirector()
            }
        }.start()
    }
    private fun editMusicScene(scene: JSONObject) {
        val target=project
        val draft=musicDraft()
        val key=scene.getInt("scene").toString()
        val notes=draft.optJSONObject("scene_notes") ?: JSONObject()
        val saved=notes.optJSONObject(key)
        val original=saved?.toString()
        val panel=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(16),dp(8),dp(16),dp(8)) }
        val fields=listOf("lyrics" to "ท่อนเพลง / ไทม์โค้ด", "start_state" to "START STATE", "end_state" to "END STATE", "image_prompt" to "Image Prompt", "flow_prompt" to "Flow Prompt")
        val inputs=fields.map { (id,label) ->
            EditText(this).apply { hint=label; setText(saved?.optString(id).orEmpty()); minLines=2; panel.addView(this) }
        }
        AlertDialog.Builder(this).setTitle("SC"+key+" • "+scene.getLong("start_ms")+"–"+scene.getLong("end_ms")+" ms")
            .setView(ScrollView(this).apply { addView(panel) })
            .setPositiveButton("บันทึกซีน") { _,_ ->
                if(project!=target) notice("โปรเจกต์เปลี่ยนแล้ว กรุณาเปิดใหม่")
                else runCatching {
                    val latest=musicDraft()
                    require(musicDurationMs(latest)==musicDurationMs(draft)) { "ระยะเวลาเพลงเปลี่ยนแล้ว กรุณาเปิดซีนใหม่" }
                    val all=latest.optJSONObject("scene_notes") ?: JSONObject()
                    require(all.optJSONObject(key)?.toString()==original) { "ข้อมูลซีนเปลี่ยนแล้ว กรุณาเปิดแก้ไขใหม่" }
                    val entry=all.optJSONObject(key) ?: JSONObject()
                    fields.forEachIndexed { i,field -> entry.put(field.first,inputs[i].text.toString().trim()) }
                    entry.put("start_ms",scene.getLong("start_ms")).put("end_ms",scene.getLong("end_ms"))
                    all.put(key,entry)
                    latest.put("scene_notes",all)
                    saveMusicTimeline(latest)
                }.onSuccess { showMusicTimeline() }.onFailure { notice("บันทึกซีนไม่สำเร็จ: "+it.message) }
            }.setNeutralButton("คำสั่ง AI ตรวจซีน") { _,_ ->
                if(project!=target) notice("โปรเจกต์เปลี่ยนแล้ว กรุณาเปิดใหม่")
                else runMusicSceneReview(scene)
            }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private fun musicSceneProduction(scene: JSONObject) {
        val draft=musicDraft()
        val number=scene.getInt("scene")
        val entry=draft.optJSONObject("scene_notes")?.optJSONObject(number.toString())
        val issues=musicSceneIssues(draft,scene)
        choiceMenu("🎬 MV • SC"+number,listOf("📝 แก้ไขข้อมูลซีน","🖼️ ส่งคำสั่งสร้างภาพพร้อม MASTER","🎥 เปิดคำสั่งวิดีโอ Flow 8 วินาที","📥 นำเข้าภาพซีน MV","📥 นำเข้าคลิปซีน MV","🖼️ ดูภาพซีน MV","▶️ ดูคลิปซีน MV","🔎 ตรวจข้อมูลไฟล์ซีน MV")) { action ->
            if(action==0) { editMusicScene(scene); return@choiceMenu }
            if(action in 5..7) {
                if(musicReviewSnapshot(musicDraft())!=musicReviewSnapshot(draft)) { notice("ข้อมูลซีนเปลี่ยนแล้ว กรุณาเปิดใหม่"); return@choiceMenu }
                val id="MV_SC%05d".format(number)
                val picture=File(project,"images/$id.img")
                val clip=File(project,"videos/$id.mp4")
                when(action) {
                    5 -> if(picture.isFile) fullImage(picture,"ภาพ MV • SC$number") else notice("ยังไม่มีภาพซีนนี้")
                    6 -> playMediaFile(clip,"คลิป MV • SC$number")
                    7 -> inspectMusicMedia(scene,picture,clip)
                }
                return@choiceMenu
            }
            if(action==3 || action==4) {
                if(musicReviewSnapshot(musicDraft())!=musicReviewSnapshot(draft)) { notice("ข้อมูลซีนเปลี่ยนแล้ว กรุณาเปิดใหม่"); return@choiceMenu }
                mediaSlot="MV_SC%05d".format(number)
                mediaKind=if(action==3) "image" else "video"
                mediaProject=project.name
                prefs.edit().putString("mv_media_snapshot",musicReviewSnapshot(draft)).apply()
                sceneMediaPicker.launch(if(action==3) arrayOf("image/*") else arrayOf("video/mp4"))
                return@choiceMenu
            }
            if(entry==null || issues.isNotEmpty() || musicReviewSnapshot(musicDraft())!=musicReviewSnapshot(draft)) {
                notice("ข้อมูลซีนยังไม่ครบหรือเปลี่ยนแล้ว กรุณาตรวจซีนก่อนผลิต"); return@choiceMenu
            }
            val code="SC"+number+" • 9:16 • ผลิต 8 วินาที • ใช้จริง "+scene.getLong("usable_ms")+" ms"
            if(action==1) shareMusicSceneImage(draft,entry,code,number)
            else showFlowCode("FLOW PROMPT • MV SC"+number,code+"\nSTART STATE: "+entry.getString("start_state")+"\n"+entry.getString("flow_prompt")+"\nEND STATE: "+entry.getString("end_state")+"\nใช้เสียงเพลงต้นฉบับต่อเนื่อง ไม่สร้างเสียงร้องใหม่","MV_SC"+number+"_FLOW.txt")
        }
    }
    private fun inspectMusicMedia(scene: JSONObject, picture: File, clip: File) {
        val imageInfo=if(!picture.isFile) "ยังไม่มีภาพ" else runCatching {
            val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
            android.graphics.BitmapFactory.decodeFile(picture.path,bounds)
            require(bounds.outWidth>0 && bounds.outHeight>0) { "อ่านภาพไม่ได้" }
            "${bounds.outWidth} × ${bounds.outHeight} px • "+
                if(bounds.outWidth.toLong()*16==bounds.outHeight.toLong()*9) "สัดส่วน 9:16" else "สัดส่วนไม่ใช่ 9:16"
        }.getOrElse { "ตรวจภาพไม่สำเร็จ: ${it.message}" }
        val videoInfo=if(!clip.isFile) "ยังไม่มีคลิป" else runCatching {
            val info=EpisodeMedia.inspect(clip)
            val ratio=if(info.displayWidth.toLong()*16==info.displayHeight.toLong()*9) "สัดส่วน 9:16" else "สัดส่วนไม่ใช่ 9:16"
            val length=if(info.durationMs>=scene.getLong("usable_ms")) "ยาวพอสำหรับช่วงซีน" else "สั้นกว่าช่วงซีนที่ต้องใช้"
            "${info.displayWidth} × ${info.displayHeight} px • $ratio\n${info.durationMs} ms • $length\nเสียงในคลิป: ${info.audioMime ?: "ไม่พบ"}"
        }.getOrElse { "ตรวจคลิปไม่สำเร็จ: ${it.message}" }
        AlertDialog.Builder(this).setTitle("ตรวจข้อมูลไฟล์ MV • SC${scene.getInt("scene")}")
            .setMessage("ภาพ: $imageInfo\n\nคลิป: $videoInfo\n\nตรวจเฉพาะข้อมูลไฟล์ ยังไม่ได้ตรวจใบหน้า เสียงเพลง ความตรงปาก หรือคุณภาพเนื้อหา")
            .setPositiveButton("ปิด",null).showDirector()
    }
    private fun shareMusicSceneImage(draft: JSONObject, entry: JSONObject, code: String, number: Int) {
        val target=project
        val roster=readSupportingCast()
        val snapshot=roster.toString()
        val stored=entry.optJSONArray("supporting_master_ids") ?: JSONArray()
        val selected=(0 until stored.length()).map { stored.optString(it) }.toSet()
        val ids=(0 until roster.length()).map { FlowCast.id(roster.getJSONObject(it)) }
        val missing=selected.filter { it.isBlank() || it !in ids }
        val checked=BooleanArray(roster.length()) { ids[it] in selected }
        fun send() {
            runCatching {
                require(project==target && musicReviewSnapshot(musicDraft())==musicReviewSnapshot(draft)) { "โปรเจกต์หรือข้อมูลซีนเปลี่ยนแล้ว กรุณาเปิดใหม่" }
                require(readSupportingCast().toString()==snapshot) { "รายการตัวละครเปลี่ยนแล้ว กรุณาเลือกใหม่" }
                installPiaDefaults()
                val master=piaSelectedMaster()
                val lead=masterExportName(master,false)?.substringBeforeLast('.') ?: error("อ่าน MASTER นายเปียไม่ได้")
                val references=mutableListOf(lead to master)
                val bindings=mutableListOf("$lead → นายเปีย บ้านคลองขุด")
                for(i in checked.indices) if(checked[i]) {
                    val person=roster.getJSONObject(i)
                    val id=FlowCast.id(person) ?: error("ข้อมูลตัวละครไม่ถูกต้อง")
                    val file=File(filesDir,"supporting_masters/$id.master")
                    val name=masterExportName(file,false)?.substringBeforeLast('.') ?: error("อ่าน MASTER ของ ${person.optString("name")} ไม่ได้")
                    require(references.none { it.first==name }) { "ชื่อไฟล์ MASTER ซ้ำ กรุณาตรวจตัวละคร" }
                    references.add(name to file)
                    bindings.add("$name → ${person.getString("name")}")
                }
                val command=code+"\nSTART STATE: "+entry.getString("start_state")+"\n"+entry.getString("image_prompt")+
                    "\nภาพอ้างอิงรายบุคคล:\n"+bindings.joinToString("\n")+
                    "\nใช้ใบหน้าและสีผิวจาก MASTER ของบุคคลที่ระบุเท่านั้น ห้ามสลับหรือผสมใบหน้า หากขาด MASTER ของตัวละครในฉากให้หยุดและขอภาพที่ตรงคน"
                val latest=musicDraft()
                val notes=latest.optJSONObject("scene_notes") ?: error("ไม่พบข้อมูลซีน")
                val current=notes.optJSONObject(number.toString()) ?: error("ไม่พบข้อมูลซีน")
                val chosen=JSONArray()
                for(i in checked.indices) if(checked[i]) chosen.put(ids[i] ?: error("ข้อมูลตัวละครไม่ถูกต้อง"))
                current.put("supporting_master_ids",chosen)
                saveMusicDraft(latest)
                shareText(command,includeMasters=false,referenceImages=references,destinationLabel="ChatGPT")
            }.onFailure { notice("ส่งคำสั่งภาพไม่สำเร็จ: "+it.message) }
        }
        fun choose() {
            if(roster.length()==0) send()
            else AlertDialog.Builder(this).setTitle("เลือกตัวละครสมทบที่อยู่ในซีน")
                .setMultiChoiceItems(Array(roster.length()) { roster.getJSONObject(it).optString("name") },checked) { _,index,value -> checked[index]=value }
                .setPositiveButton("ส่งพร้อม MASTER") { _,_ -> send() }
                .setNegativeButton("ยกเลิก",null).showNavigationDirector()
        }
        if(missing.isEmpty()) choose()
        else AlertDialog.Builder(this).setTitle("ไม่พบตัวละครที่เคยเลือก")
            .setMessage("ตัวละครที่บันทึกไว้ไม่อยู่ในรายการ: ${missing.joinToString(", ")}\nหากดำเนินการต่อ รายการที่หายจะถูกนำออกจากซีนเมื่อกดส่ง")
            .setPositiveButton("เลือกใหม่") { _,_ -> choose() }
            .setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private fun showMusicTimeline() {
        val draft=musicDraft()
        val timeline=musicTimeline(draft)
        val rows=(0 until timeline.length()).map { i ->
            val scene=timeline.getJSONObject(i)
            val issues=musicSceneIssues(draft,scene)
            val id="MV_SC%05d".format(scene.getInt("scene"))
            val imagePresent=File(project,"images/$id.img").isFile
            val videoPresent=File(project,"videos/$id.mp4").isFile
            "SC"+scene.getInt("scene")+" • "+scene.getLong("start_ms")+"–"+scene.getLong("end_ms")+" ms"+(if(issues.isEmpty()) " • ข้อมูลครบ" else " • "+issues.joinToString(", "))+
                "\nภาพ: "+(if(imagePresent) "นำเข้าแล้ว" else "ยังไม่มี")+" • คลิป: "+(if(videoPresent) "นำเข้าแล้ว" else "ยังไม่มี")
        }
        choiceMenu("🎬 ไทม์ไลน์ MV • "+timeline.length()+" ซีน",rows) { i ->
            val scene=timeline.getJSONObject(i)
            musicSceneProduction(scene)
        }
    }
    private fun musicMvPrompt(): String {
        val d=musicDraft()
        val lyrics=d.optString("lyrics")
        val durationMs=musicDurationMs(d)
        val timeline=musicTimeline(d)
        val clips=timeline.length()
        val duration=(durationMs+999L)/1000L
        return """DIRECTOR X • เขียนบทมิวสิกวิดีโอเพื่อสร้างภาพด้วย ChatGPT และวิดีโอด้วย Flow
ชื่อเพลง: ${d.optString("title")} | รูปแบบ: ${d.optString("mode")}
นักร้องและพระเอกหลัก: ${d.optString("singer","นายเปีย บ้านคลองขุด")}
ต้นทาง: ${d.optString("source")} | เรื่อง: ${d.optString("story_title")}
ความยาวเพลง: $duration วินาที (ระยะเวลาจริง ms: ${d.optLong("audio_duration_ms",duration.toLong()*1000L)}) | $clips ซีนผลิตจริง ซีนละ 8 วินาที
ไทม์ไลน์บังคับ (มิลลิวินาที):
${(0 until clips).joinToString("\n") { i -> val s=timeline.getJSONObject(i); "SC${i+1}: ${s.getLong("start_ms")}-${s.getLong("end_ms")} | ผลิต 8000 ms | ใช้จริง ${s.getLong("usable_ms")} ms" }}
เนื้อเพลง:
$lyrics

ใช้ไทม์ไลน์บังคับด้านบนโดยไม่เพิ่มหรือลดซีน แยกฉากร้องเพลง ฉากแสดง และฉากบรรยากาศตามรูปแบบ MV
ใช้เสียงเพลงต้นฉบับต่อเนื่อง ห้ามสร้างเสียงร้องใหม่แยกซีน ตัดส่วนเกินซีนสุดท้ายให้ตรงเวลาเพลง
ระบุ START STATE และ END STATE ทุกซีน ตรวจความต่อเนื่องของชุด อุปกรณ์ สถานที่ อารมณ์ และทิศทางกล้อง
ห้ามอ้างว่าทราบจังหวะหรือเวลาท่อนร้องจริงหากไม่มีข้อมูลเสียงหรือไทม์โค้ด
นายเปียเป็นนักร้องและพระเอกหลักโดยค่าเริ่มต้น ใช้ MASTER ของแต่ละคนแยกกัน ห้ามผสมใบหน้า
สำหรับทุกฉากให้ระบุ: ช่วงเวลา, ท่อนเพลง, ตัวละคร, ชุด, สถานที่, อารมณ์,
Image Prompt สำหรับ ChatGPT (ภาพเริ่มต้นแนวตั้ง 9:16 ไม่มีตัวหนังสือ)
และ Flow Prompt ภาษาอังกฤษสำหรับคลิป 8 วินาที (การแสดง กล้อง จุดเริ่มต้นและจุดจบ)
ภาพต้องเป็น START STATE ไม่ใช่เหตุการณ์ที่เสร็จแล้ว เลือกมุมกล้องตามเนื้อหา ไม่ซ้ำโดยไม่จำเป็น
คงตัวละครและเสื้อผ้าตามเรื่องราว; ฉากร้องเพลงให้เตรียมภาพเหมาะกับ lip sync
ห้ามอ้างว่าได้สร้างภาพ เสียงเพลง หรือวิดีโอจริงแล้ว
ตรวจสอบและปรับจำนวนฉากตามเสียงเพลงจริงก่อนผลิต""".trimIndent()
    }
    private fun shareMusicProduction() {
        runCatching {
            installPiaDefaults()
            val master=piaSelectedMaster()
            require(master.isFile && master.length()>0) { "ไม่พบ MASTER ประจำช่อง" }
            val exported=masterExportName(master,false) ?: error("อ่าน MASTER ไม่ได้")
            val command=musicMvPrompt()+"\n\nMASTER ที่แนบ: "+exported+" • นายเปีย บ้านคลองขุด • ใช้เฉพาะใบหน้าและสีผิวตามภาพอ้างอิง ไม่คัดลอกชุดจาก MASTER"
            shareText(command,includeMasters=false,referenceImages=listOf(exported to master),destinationLabel="ChatGPT")
        }.onFailure { notice("เตรียมงาน MV ไม่สำเร็จ: "+it.message) }
    }
    private fun exportMusicVideo() {
        if(EpisodeRenderService.running) return notice("มีงานรวมวิดีโอกำลังทำอยู่")
        val draft=musicDraft()
        val name=draft.optString("audio_file")
        val audio=File(project,name)
        if(name.isBlank() || File(name).name!=name || !audio.isFile) return notice("กรุณานำเข้าเพลงต้นฉบับ")
        val timeline=musicTimeline(draft)
        val clips=JSONArray()
        val trims=JSONArray()
        for(i in 0 until timeline.length()) {
            val file=File(project,"videos/MV_SC%05d.mp4".format(i+1))
            if(!file.isFile) return notice("ยังไม่มีคลิป SC"+(i+1))
            clips.put(file.path)
            trims.put(timeline.getJSONObject(i).getLong("usable_ms"))
        }
        runCatching {
            val job=File(project,"music_exports/"+System.currentTimeMillis()+"_"+UUID.randomUUID())
            check(job.mkdirs())
            val spec=JSONObject().put("music",audio.path).put("clips",clips).put("trims",trims)
                .put("duration_ms",musicDurationMs(draft)).put("has_audio",true)
                .put("fps",30).put("bitrate",8000000).put("fingerprint",job.name)
                .put("filename","DIRECTOR_X_MV.mp4")
            File(job,"spec.json").writeText(spec.toString())
            androidx.core.content.ContextCompat.startForegroundService(this,Intent(this,EpisodeRenderService::class.java).putExtra("job",job.path))
            notice("เริ่มรวม MV แล้ว ดูผลได้ที่ผลงานส่งออก MV")
        }.onFailure { notice("เริ่มรวมไม่ได้: "+it.message) }
    }

    private fun musicExports() {
        val jobs=File(project,"music_exports").listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.name }.orEmpty()
        if(jobs.isEmpty()) return notice("ยังไม่มีงานส่งออก MV")
        choiceMenu("ผลงานส่งออก MV",jobs.map { java.util.Date(it.lastModified()).toString()+" • "+readMovieState(it).optString("message","รอเริ่มงาน") }) { i ->
            val job=jobs[i]
            if(readMovieState(job).optString("state")!="complete") return@choiceMenu showRenderProgress(job,"รวมมิวสิกวิดีโอ","กลับเมนูผลงานส่งออก MV เพื่อเปิดหรือบันทึก MP4")
            choiceMenu("MV ที่รวมแล้ว",listOf("เปิดดู","บันทึก MP4")) { action ->
                if(action==0) playMediaFile(File(job,"output.mp4"),"MV")
                else {
                    prefs.edit().putString("movie_download_job",job.path).apply()
                    movieDownloadPicker.launch("DIRECTOR_X_MV.mp4")
                }
            }
        }
    }

    private fun musicMvMenu() {
        choiceMenu("🎵 เพลงและมิวสิกวิดีโอ",listOf(
            "🎤 MV เน้นการร้องเพลง",
            "🎬 MV เล่าเรื่องตามเพลง",
            "🎭 MV ร้องเพลงผสมละคร"
        )) { selected ->
            val draft=musicDraft()
            val mode=listOf("MV ร้องเพลง","MV เล่าเรื่อง","MV ผสมละคร")[selected]
            draft.put("mode",mode)
            draft.put("singer","นายเปีย บ้านคลองขุด")
            saveMusicDraft(draft)
            choiceMenu("🎵 $mode",listOf(
                "🎬 สร้างบทและคำสั่ง MV",
                "🎤 แต่งเพลงต้นฉบับด้วย AI",
                "📝 เขียนหรือแก้ไขเนื้อเพลง",
                "🎶 ตั้งค่าแนวเพลงและอารมณ์",
                "🔗 เลือกต้นทางเนื้อหาเดิม",
                "📚 ผลงานเพลงและ MV",
                "⏱️ ดูไทม์ไลน์ซีน MV",
                "🔍 ตรวจสอบข้อมูลและซ่อมไทม์ไลน์",
                "↩️ กู้คืนข้อมูล MV จากสำเนาก่อนหน้า",
                "▶️ ทำงานต่อจากซีนที่ข้อมูลยังไม่ครบ",
                "🔄 กู้คืนงานตรวจ AI ที่ค้าง",
                "🎧 ตรวจไฟล์เสียงจริง",
                "🖼️ เลือกตรวจไฟล์ภาพจริง",
                "🎭 ตั้งค่า MASTER ประจำช่อง","รวม MV พร้อมเพลงต้นฉบับ","ผลงานส่งออก MV"
            )) { action ->
                when(action) {
                    0 -> if(musicDraft().optString("lyrics").isBlank()) notice("กรุณาใส่เนื้อเพลงต้นฉบับก่อนสร้างบท MV")
                         else shareMusicProduction()
                    1 -> showFlowCode("🎤 คำสั่งแต่งเพลงต้นฉบับ",musicLyricPrompt(),"MUSIC_LYRICS_PROMPT.txt")
                    2 -> editMusicField("📝 เนื้อเพลงต้นฉบับ","lyrics",true)
                    3 -> musicSettings()
                    4 -> musicSource()
                    10 -> resumeMusicReview()
                    11 -> inspectMusicMedia()
                    12 -> mvImageInspector.launch(arrayOf("image/*"))
                    13 -> piaMasterSettings()
                    14 -> exportMusicVideo()
                    15 -> musicExports()
                    9 -> resumeMusicScene()
                    8 -> restoreMusicDraft()
                    7 -> reviewMusicDraft()
                    6 -> showMusicTimeline()
                    5 -> {
                        val saved=musicDraft()
                        choiceMenu("📚 เพลงและ MV • โปรเจกต์ปัจจุบัน",listOf(
                            "🎵 ${saved.optString("title").ifBlank { "เพลงยังไม่มีชื่อ" }}",
                            "📝 เนื้อเพลง • ${if(saved.optString("lyrics").isBlank()) "ยังไม่มี" else "บันทึกแล้ว"}",
                            "🎬 รูปแบบ • ${saved.optString("mode")}",
                            "🔗 ต้นทาง • ${saved.optString("source")}"
                        )) { i -> when(i) {
                            0 -> editMusicField("ชื่อเพลง","title")
                            1 -> editMusicField("เนื้อเพลง","lyrics",true)
                            2 -> if(musicDraft().optString("lyrics").isNotBlank()) showFlowCode("คำสั่งบท MV",musicMvPrompt(),"MUSIC_MV_PROMPT.txt") else notice("ยังไม่มีเนื้อเพลง")
                            else -> musicSource()
                        } }
                    }
                }
            }
        }
    }
    private fun chooseChannelTopic(channel: String, done: (Int) -> Unit) {
        if(channel=="นายเปีย บ้านคลองขุด") {
            // Pia-only three-level navigation: category -> topic -> existing production flow.
            // Preserve all original category IDs for saved projects and keep other channels untouched.
            val groups=listOf(
                Triple("🎬 เรื่องสั้นและชีวิตชาวบ้าน", "personal_social_drama", listOf(
                    "🎭 เรื่องสั้นสะท้อนสังคม", "🏡 ชีวิตและปัญหาชาวบ้าน",
                    "⚖️ ความยุติธรรมและความจริง", "🤝 น้ำใจและความประทับใจ",
                    "💪 เรื่องราวชีวิตและการต่อสู้")),
                Triple("👻 เรื่องเล่าและตำนาน", "pia_legends", listOf(
                    "👻 เรื่องผีและวิญญาณ", "🌑 เรื่องลี้ลับสยองขวัญ",
                    "🏡 ตำนานและความเชื่อพื้นบ้าน", "🙏 สิ่งศักดิ์สิทธิ์เหนือธรรมชาติ")),
                Triple("🌴 ชีวิตและชุมชน", "pia_lifestyle", listOf(
                    "🏡 เรื่องราวชีวิตประจำวัน", "🌴 วิถีชีวิตชุมชน",
                    "🎎 วัฒนธรรมและวิถีภาคใต้", "📖 ประสบการณ์จากชีวิตจริง")),
                Triple("🛍️ รีวิวและแนะนำสินค้า", "pia_products", listOf(
                    "🛒 แนะนำสินค้าน่าสนใจ", "📦 รีวิวและทดลองสินค้า",
                    "🎥 สาธิตการใช้งานสินค้า", "🛍️ สินค้าแนะนำปักตะกร้า")),
                Triple("💡 ความรู้และสาระ", "pia_safety", listOf(
                    "📢 สวัสดิการและสิทธิประโยชน์", "🛡️ ความรู้และการเตือนภัย",
                    "📚 เทคนิคและเคล็ดลับใกล้ตัว", "🎓 สาระความรู้ที่น่าสนใจ",
                    "❓ ถามตอบและไขข้อสงสัย"))
            )
            val entries=groups.take(1).map { it.first }+
                listOf("🎵 เพลงและมิวสิกวิดีโอ")+
                groups.drop(1).map { it.first }+
                listOf("⚔️ " + com.pearparinya.automovie.stand.StandChannel.PIA.title, "⚙️ ตั้งค่า MASTER ประจำช่อง")
            choiceMenu("หมวดช่อง • นายเปีย บ้านคลองขุด",entries) { selected ->
                if(selected==6) {
                    val index=ChannelCatalog.allCategories.indexOfFirst { it.id=="pia_stand" }
                    require(index>=0)
                    chooseTopicWithRandom(channel,"pia_stand",ChannelCatalog.shortTopics("pia_stand")) { topic ->
                        selectedStoryTopic=topic
                        done(index)
                    }
                    return@choiceMenu
                }
                if(selected==7) { piaMasterSettings(); return@choiceMenu }
                if(selected==1) { musicMvMenu(); return@choiceMenu }
                val group=groups[if(selected==0) 0 else selected-1]
                choiceMenu("ขั้นที่ 2 • เลือกแนวย่อย",group.third) { sub ->
                    val legacyId=when {
                        group.second=="pia_safety" && sub==0 -> "pia_benefits"
                        group.second=="pia_safety" -> "pia_safety"
                        else -> group.second
                    }
                    val index=ChannelCatalog.allCategories.indexOfFirst { it.id==legacyId }
                    require(index>=0) { "ไม่พบหมวดที่เลือก" }
                    val topic=group.third[sub].substringAfter(" ")
                    // Step 3 continues in the original story/clip production flow.
                    selectedStoryTopic=topic
                    done(index)
                }
            }
            return
        }
        val film=ChannelCatalog.filmCategories
        choiceMenu("ขั้นที่ 1 • เลือกหมวดหลัก • ร้อยฉาก",film.map { it.menuLabel } + ("⚔️ " + com.pearparinya.automovie.stand.StandChannel.UNIVERSE.title)) { selected ->
            if(selected==film.size) {
                    val index=ChannelCatalog.allCategories.indexOfFirst { it.id=="cinema_stand" }
                    require(index>=0)
                    chooseTopicWithRandom(channel,"cinema_stand",ChannelCatalog.shortTopics("cinema_stand")) { topic ->
                        selectedStoryTopic=topic
                        done(index)
                    }
                    return@choiceMenu
                }
            val index=ChannelCatalog.allCategories.indexOfFirst { it.id==film[selected].id }
            val topics=ChannelCatalog.shortTopics(film[selected].id)
            chooseTopicWithRandom(channel,film[selected].id,topics) { topic ->
                selectedStoryTopic=topic
                done(index)
            }
        }
    }
    private fun chooseDramaTopic(done: (Int) -> Unit) {
        val shelves=ChannelCatalog.storyShelves
        choiceMenu("ขั้นที่ 1 • เลือกหมวดหลัก",shelves.map { it.menuLabel }) { selected ->
            val shelf=shelves[selected]
            val choices=shelf.categoryIds.map { id -> ChannelCatalog.allCategories.indexOfFirst { it.id==id }.also { require(it>=0) } }
            choiceMenu("ขั้นที่ 2 • เลือกแนวย่อย",choices.map { ChannelCatalog.genreMenuLabel(ChannelCatalog.allCategories[it]) }) { picked ->
                chooseStoryTopic(choices[picked],done)
            }
        }
    }
    private fun chooseClip(done: (String,Int) -> Unit) {
        choiceMenu("เลือกรูปแบบ • ทุกแบบแนวตั้ง 9:16",listOf("คลิปยาว")) {
            val times=ClipPlan.longSeconds
            choiceMenu("เวลาเนื้อหาต่อ EP • ไม่รวมปกเปิด",times.map { ClipPlan.label(it)+(if(it==300) " • แนะนำเริ่มต้น" else "") }) { index -> done("long",times[index]) }
        }
    }
    private fun flowPlanning(autoDirector: Boolean = false, directCategory: Int? = null, onDialog: ((AlertDialog) -> Unit)? = null) {
        piaStoryMasterOverride=null
        reconcilePendingKotlinProject()
        if(prefs.contains("pending_kotlin_project")) { notice("มีงานสร้างบทใหม่ที่รอตรวจผล กรุณารอให้เสร็จ"); return }
        if(GeminiStoryService.running) { geminiJobMenu(); return }
        val directId = directCategory?.let { ChannelCatalog.allCategories[it].id }
        var chosenChannel = if (directId?.startsWith("pia_") == true || directId == ChannelCatalog.personalDrama.id)
            "นายเปีย บ้านคลองขุด" else originalChannel
        val configure: (Int) -> Unit = configure@ { index ->
            val openPlan: (String,Int) -> Unit = { format, seconds ->
            val draftKey="story_workflow_draft_"+autoDirector
            val saved=runCatching { JSONObject(prefs.getString(draftKey,"{}").orEmpty()) }.getOrDefault(JSONObject())
            val sameDraft=saved.optString("channel")==chosenChannel && saved.optInt("category",-1)==index && saved.optString("topic")==selectedStoryTopic && saved.optString("format")==format && saved.optInt("seconds")==seconds
            val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(8),dp(16),dp(8)) }
            panel.setBackgroundColor(Color.rgb(12,30,49))
            panel.addView(TextView(this).apply { text="หมวดหลัก: ${DisplayText.category(categories[index])}\nหมวดเรื่อง: $selectedStoryTopic\n${if(chosenChannel=="นายเปีย บ้านคลองขุด") "เลือกนายเปียเป็นผู้ดำเนินเรื่องและเลือกชุดเริ่มต้น" else "AI เลือกนักแสดงจากคลัง MASTER และตั้งชื่ออัตโนมัติตามบท"} ${if(format=="short") "สร้างเรื่องจบในคลิปเดียว" else "แล้วเขียนเรื่องต่อครบทุก EP"}"; textSize=DirectorUiMetrics.DESCRIPTION })
            val stepRows=linkedMapOf<String,android.view.View>()
            fun stepHeader(number: String, label: String, color: Int) {
                val row=LinearLayout(this).apply {
                    orientation=LinearLayout.HORIZONTAL
                    gravity=Gravity.CENTER_VERTICAL
                    setPadding(dp(12),dp(8),dp(12),dp(8))
                    background=GradientDrawable().apply { setColor(color); cornerRadius=dp(12).toFloat() }
                }
                row.addView(TextView(this).apply { text=number; textSize=DirectorUiMetrics.DISPLAY; setTypeface(null,Typeface.BOLD); setTextColor(Color.WHITE); setPadding(0,0,dp(12),0) })
                row.addView(TextView(this).apply { text=label; textSize=DirectorUiMetrics.CARD_TITLE; setTypeface(null,Typeface.BOLD); setTextColor(Color.WHITE) },LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f))
                row.tag="story_workflow_step_"+number
                stepRows[number]=row
                panel.addView(row,LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin=dp(10); bottomMargin=dp(6) })
            }
            fun colorAction(button: Button, color: Int, darkText: Boolean=false) {
                button.backgroundTintList=ColorStateList.valueOf(color)
                button.setTextColor(if(darkText) Color.rgb(25,31,36) else Color.WHITE)
                button.textSize=DirectorUiMetrics.CARD_TITLE
                button.setTypeface(null,Typeface.BOLD)
                button.minHeight=dp(52)
            }
            stepHeader("1","แนวเรื่อง • ตรวจข้อมูล",Color.rgb(34,105,160))
            panel.addView(TextView(this).apply { text="ล็อกแนวคิดเรื่องแล้ว • $creativeMode เขียนบทและตรวจสอบความต่อเนื่องกับ MASTER"; setTextColor(Color.WHITE); setPadding(dp(12),dp(8),dp(12),dp(8)) })
            val needsFacts=ChannelCatalog.allCategories[index].id in setOf("pia_benefits","pia_safety","pia_products")
            val secondaryGenre = SecondaryGenreControl(this, panel, needsFacts, categories[index], selectedStoryTopic, allowApi=false)
            val premise=EditText(this).apply {
                hint="ข้อมูลจริงและแหล่งอ้างอิงที่ตรวจสอบแล้ว"
                maxLines=4
                if(needsFacts) panel.addView(this)
            }
            if(needsFacts) panel.addView(TextView(this).apply { text="หมวดนี้ต้องระบุข้อมูลจริงที่ตรวจสอบแล้ว • AI จะใช้สร้างบท ไม่แต่งข้อมูลสินค้า ความปลอดภัย หรือสิทธิประโยชน์เอง"; setTextColor(Color.WHITE); setPadding(dp(8),dp(8),dp(8),dp(8)); setBackgroundColor(Color.rgb(149,54,40)) })
            var productButton: Button? = null
            if(ChannelCatalog.allCategories[index].id=="pia_products") {
                productButton=Button(this).apply { text="ค้นหาสินค้า • รับลิงก์ Affiliate"; colorAction(this,Color.rgb(34,105,160)); setOnClickListener { ProductAssist.show(this@StudioActivity,premise,selectedStoryTopic) } }
                panel.addView(productButton)
                panel.addView(Button(this).apply { text="ดูตัวอย่างโฆษณาสินค้า TikTok"; colorAction(this,Color.rgb(225,161,35),true); setOnClickListener {
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://ads.tiktok.com/business/creativecenter/inspiration/topads/pc/en?region=TH"))) }.onFailure { notice("เปิด TikTok Creative Center ไม่ได้") }
                } })
            }
            val advancedControls=mutableListOf<android.view.View>()
            panel.addView(Button(this).apply {
                text="⚙ ตัวเลือกเพิ่มเติม • แตะเพื่อเปิด"
                colorAction(this,Color.rgb(245,245,245),true)
                setOnClickListener {
                    val show=advancedControls.any { it.visibility!=android.view.View.VISIBLE }
                    advancedControls.forEach { it.visibility=if(show) android.view.View.VISIBLE else android.view.View.GONE }
                    text=if(show) "⚙ ซ่อนตัวเลือกเพิ่มเติม" else "⚙ ตัวเลือกเพิ่มเติม • แตะเพื่อเปิด"
                }
            })
            var presenters=runCatching { if(chosenChannel=="นายเปีย บ้านคลองขุด") { installPiaDefaults(); JSONArray().put(piaCatalog().getJSONObject(0)) } else castingCatalog() }.getOrDefault(JSONArray())
            if(chosenChannel=="นายเปีย บ้านคลองขุด") {
                val masterStatus=TextView(this).apply { setTextColor(Color.WHITE); setPadding(dp(12),dp(8),dp(12),dp(8)) }
                fun refreshMaster() {
                    presenters=JSONArray().put(piaCatalog().getJSONObject(0))
                    val key=piaStoryMasterOverride ?: prefs.getString(piaChannelMasterKey,"original").orEmpty()
                    masterStatus.text="🔒 MASTER ที่ใช้งาน: "+when(key) {
                        "original" -> "MASTER ประจำช่องเดิม"
                        "black" -> "H003 • นายเปียชุดดำ"
                        else -> (shortCatalogLabel(key) ?: "MASTER ใหม่")+" • นายเปียชุดสูท"
                    }
                }
                refreshMaster()
                panel.addView(masterStatus)
                panel.addView(Button(this).apply {
                    text="เปลี่ยน MASTER เฉพาะเรื่องนี้"
                    colorAction(this,Color.rgb(29,85,132))
                    setOnClickListener { piaMasterSettings { runCatching { refreshMaster() }.onFailure { notice(it.message ?: "MASTER ไม่พร้อมใช้งาน") } } }
                })
            }
            val presenter=Spinner(this).apply {
                val labels=listOf(if(chosenChannel=="นายเปีย บ้านคลองขุด") "เลือก MASTER ผู้ดำเนินเรื่อง" else "ให้ AI เลือกตัวละครหลัก")+(0 until presenters.length()).map { presenters.getJSONObject(it).optString("display_name").ifBlank { presenters.getJSONObject(it).optString("id") } }
                adapter=ArrayAdapter(this@StudioActivity,android.R.layout.simple_spinner_dropdown_item,labels)
                panel.addView(this)
                if(chosenChannel=="นายเปีย บ้านคลองขุด" && presenters.length()>0 && presenters.getJSONObject(0).optString("id")==piaActorId) setSelection(1)
            }
            presenter.visibility=android.view.View.GONE
            if (chosenChannel=="นายเปีย บ้านคลองขุด") panel.addView(TextView(this).apply {
                text=if (presenters.length()>0) "ตัวละครหลัก: นายเปีย บ้านคลองขุด ✓" else "ไม่พบ MASTER นายเปีย • กรุณาตรวจคลังตัวละคร"
                setTextColor(Color.WHITE); setPadding(dp(8),dp(8),dp(8),dp(8))
            })
            val presenterButton=Button(this).apply {
                fun updateLabel() { text=(if(chosenChannel=="นายเปีย บ้านคลองขุด") "ตัวละครหลัก (ต้องเลือก): " else "ตัวละครหลัก (ไม่บังคับ): ")+presenter.selectedItem.toString() }
                updateLabel()
                setOnClickListener {
                    val items=(0 until presenter.count).map { i ->
                        presenter.getItemAtPosition(i).toString() to if(i==0) null else runCatching { castingSource(presenters.getJSONObject(i-1)) }.getOrNull()
                    }
                    chooseNamedCharacterGrid("เลือกตัวละครหลัก",items) { i -> presenter.setSelection(i); updateLabel() }
                }
            }
            if (chosenChannel=="นายเปีย บ้านคลองขุด") {
                presenterButton.text="ตัวละครหลัก: นายเปีย บ้านคลองขุด ✓"
                presenterButton.setOnClickListener(null)
                presenterButton.isEnabled=false
            }
            presenterButton.visibility=android.view.View.GONE
            colorAction(presenterButton,Color.rgb(62,86,110))
            advancedControls.add(presenterButton); panel.addView(presenterButton)
            fun proposalProgress(label: String, stopped: java.util.concurrent.atomic.AtomicBoolean, active: java.util.concurrent.atomic.AtomicReference<StoryTextClient?>, providers: List<StoryProvider>): Pair<androidx.appcompat.app.AlertDialog, java.util.concurrent.atomic.AtomicInteger> {
                val current=java.util.concurrent.atomic.AtomicInteger(1)
                val start=android.os.SystemClock.elapsedRealtime()
                val handler=android.os.Handler(android.os.Looper.getMainLooper())
                val content=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(24),dp(16),dp(24),dp(8)) }
                val status=TextView(this).apply { textSize=DirectorUiMetrics.PRIMARY }
                content.addView(status)
                content.addView(ProgressBar(this).apply { isIndeterminate=true })
                val dialog=AlertDialog.Builder(this).setTitle(label).setView(content).setNegativeButton("ยกเลิก",null).showNavigationDirector()
                val tick=object: Runnable {
                    override fun run() {
                        if(!dialog.isShowing) return
                        val seconds=(android.os.SystemClock.elapsedRealtime()-start)/1000
                        val waiting=if(seconds>=60) "\nใช้เวลานานกว่าปกติ • รอต่อหรือกดยกเลิกได้" else ""
                        status.text="กำลังติดต่อ ${providers.getOrNull(current.get()-1)?.label ?: "API"} • ${current.get()}/${providers.size}\nเวลารวม %02d:%02d\nหากไม่ได้รับคำตอบ ระบบจะลอง API ถัดไป%s".format(seconds/60,seconds%60,waiting)
                        handler.postDelayed(this,1000)
                    }
                }
                dialog.setOnDismissListener { handler.removeCallbacks(tick); stopped.set(true); active.get()?.cancel() }
                handler.post(tick)
                return dialog to current
            }
            fun storyCastingCatalog(): JSONArray {
                val rows=if(chosenChannel=="นายเปีย บ้านคลองขุด") piaCatalog(includeAllTypes=true) else castingCatalog()
                return if(ChannelCatalog.allCategories[index].id in setOf("pia_stand","cinema_stand")) standCastingCatalog(rows) else rows
            }
            val selectedActors=linkedSetOf<String>().apply { if(chosenChannel=="นายเปีย บ้านคลองขุด" && presenters.length()>0) add(piaActorId) }
            val selectedProps=linkedMapOf<String,String>()
            val proposedProps=linkedMapOf<String,String>()
            var automaticEquipmentUnresolved=ChannelFeaturePolicy.hasFantasyTools(chosenChannel)
            val propSummary=TextView(this).apply { text="ไม่บังคับ • ข้ามได้หากเรื่องไม่ใช้อุปกรณ์"; setPadding(dp(8),dp(8),dp(8),dp(8)); setTextColor(Color.WHITE); setBackgroundColor(Color.rgb(28,62,95)) }
            var automaticPropsPending=false
            var automaticPropsStart: (() -> Unit)?=null
            var automaticCastPending=false
            var autoRunning=false
            var automaticCreate: (() -> Unit)?=null
            val castButton=Button(this).apply { text=if(chosenChannel=="นายเปีย บ้านคลองขุด") "②.2 ตรวจและเลือกตัวละคร • นายเปียเป็นตัวหลัก" else "②.2 ตรวจและเลือกตัวละครจาก MASTER" }
            val castSummary=TextView(this).apply { text="ยังไม่ได้ยืนยันตัวละคร"; setPadding(dp(8),dp(8),dp(8),dp(8)); setTextColor(Color.WHITE); setBackgroundColor(Color.rgb(146,57,38)) }
            stepHeader("2","ตัวละคร • ตรวจ MASTER",Color.rgb(19,116,80))
            val suggestedRoles=linkedMapOf<String,String>()
            var castProposalPending=false
            var persistWorkflowDraft: () -> Unit = {}
            var creativeConcept=""
            val castUseAi=false
            val analyzeCast=Button(this).apply {
                text="②.1 ✨ วิเคราะห์และเสนอตัวละคร"
                setOnClickListener {
                    val automatic=automaticCastPending
                    automaticCastPending=false
                    val catalog=runCatching {
                        val all=storyCastingCatalog()
                        JSONArray().apply {
                            for(i in 0 until all.length()) {
                                val row=all.getJSONObject(i)
                                val file=runCatching { castingSource(row) }.getOrNull()
                                if(file?.isFile==true && runCatching { MasterLibrary.digest(file.readBytes())==row.getString("sha256") }.getOrDefault(false)) put(row)
                            }
                        }
                    }.getOrElse { if(automatic) autoRunning=false; notice("ตรวจคลัง MASTER ไม่ได้: ${it.message}"); return@setOnClickListener }
                    if(catalog.length()==0 || (chosenChannel=="นายเปีย บ้านคลองขุด" && (0 until catalog.length()).none { catalog.getJSONObject(it).optString("id")==piaActorId })) {
                        if(automatic) autoRunning=false
                        notice("ไม่พบภาพ MASTER ที่ตรวจสอบได้ กรุณาเพิ่มหรือตรวจคลังตัวละคร"); return@setOnClickListener
                    }
                    val pinned=selectedActors.toSet()
                    val ensemble=ChannelCatalog.personalCategories.none { it.label==categories[index] || it.name==categories[index] }
                    if(ensemble && catalog.length()<StoryCastPolicy.minimum) { if(automatic) autoRunning=false; notice("คลัง MASTER ต้องมีตัวละครอย่างน้อย 2 ตัวสำหรับละคร"); return@setOnClickListener }
                    fun acceptCast(proposal:JSONObject) {
                        autoRunning=false
                            suggestedRoles.clear()
                            val cast=proposal.getJSONArray("cast")
                            for(i in 0 until cast.length()) cast.getJSONObject(i).let { suggestedRoles[it.getString("library_id")]=it.getString("role") }
                            if(automatic) {
                                selectedActors.clear(); selectedActors.addAll(suggestedRoles.keys)
                                selectedProps.clear(); proposedProps.clear()
                                castProposalPending=false
                                persistWorkflowDraft()
                                automaticEquipmentUnresolved=false
                                persistWorkflowDraft()
                                castSummary.text="✓ ระบบเลือกแล้ว "+selectedActors.size+" ตัว • เตรียมสร้างบท"
                                castSummary.setBackgroundColor(Color.rgb(19,112,72))
                                if(ChannelFeaturePolicy.hasFantasyTools(chosenChannel)) {
                                    automaticEquipmentUnresolved=true
                                    persistWorkflowDraft()
                                    autoRunning=true
                                    automaticPropsStart?.invoke()
                                } else automaticCreate?.invoke()
                            } else {
                                castProposalPending=true
                                persistWorkflowDraft()
                                castSummary.text="ระบบเสนอ "+suggestedRoles.size+" ตัว • ตรวจภาพและยืนยันก่อนสร้างบท"
                                castButton.performClick()
                            }

                    }
                    if(apiCreative) {
                        autoRunning=false
                        val presenterId=if(chosenChannel=="นายเปีย บ้านคลองขุด") piaActorId else ""
                        val category=categories[index]
                        val detail=premise.text.toString()
                        val required=pinned+listOf(presenterId).filter { it.isNotBlank() }
                        val candidates=AutoCast.promptCatalog(AutoCast.storyCatalog(catalog,selectedStoryTopic+" "+detail,required,category))
                        val prompt=CreativeContract.brief(category)+"\n"+selectedStoryTopic+"\n"+detail+
                            "\nเลือก MASTER ตามรหัสจริงจาก catalog เท่านั้น คงชื่อและตัวตน เขียน story_concept และบทบาทภาษาไทยใน role ระบุ library_id และ name ของทุกคน"+
                            AutoCast.castingBrief(category,presenterId,required)+(if(ensemble) StoryCastPolicy.direction else "")+
                            "\nจำเป็นต้องมี $required \n"+candidates
                        creativeTask("cast/"+CreativeMode.digest(prompt),{ director,_ ->
                            director.create("cast",prompt,AutoCast.schema()) { answer ->
                                AutoCast.validate(answer,catalog)
                                AutoCast.requirePresenter(answer,presenterId)
                                val cast=answer.getJSONArray("cast")
                                CastingSelection.requireIncluded(cast,required)
                                if(ensemble) StoryCastPolicy.requireCast((0 until cast.length()).map { cast.getJSONObject(it).getString("library_id") })
                            }
                        },{ answer ->
                            if(castSummary.isAttachedToWindow && detail==premise.text.toString() && pinned==selectedActors.toSet()) {
                                creativeConcept=answer.getString("story_concept")
                                acceptCast(answer)
                            }
                        })
                        return@setOnClickListener
                    }
                    val localResult=runCatching {
                        val required=pinned+listOf(piaActorId).filter { chosenChannel=="นายเปีย บ้านคลองขุด" && it.isNotBlank() }
                        AutoCast.kotlinProposal(catalog,selectedStoryTopic+" "+premise.text.toString(),required,categories[index],ensemble).also {
                            AutoCast.validate(it,catalog)
                            AutoCast.validateGenre(it,catalog,categories[index])
                            AutoCast.validateStoryRoles(it,catalog,required)
                            AutoCast.requireNarratedAppearances(it,catalog,premise.text.toString())
                            if(chosenChannel=="นายเปีย บ้านคลองขุด") AutoCast.requirePresenter(it,piaActorId)
                        }
                    }
                    if(localResult.isSuccess || !castUseAi || automatic) {
                        autoRunning=false
                        localResult.onSuccess { acceptCast(it) }.onFailure { android.util.Log.e("StoryWorkflow","Auto cast failed",it); showMenuNotice("คัดเลือก MASTER ไม่สำเร็จ: "+(it.message ?: "ไม่พบ MASTER ที่เหมาะสม")+" • เลือก MASTER เองหรือใช้ปุ่มวิเคราะห์ AI แยก",null); if(!automatic) castButton.performClick() }
                        return@setOnClickListener
                    }
                    val providers=StoryProvider.eligible(this@StudioActivity).filter { it.hasKey(this@StudioActivity) }
                    if(providers.isEmpty()) { if(automatic) autoRunning=false; notice("ยังไม่มี API สำหรับวิเคราะห์ กรุณาตั้งค่า API หรือเลือก MASTER เอง"); return@setOnClickListener }
                    val channel=chosenChannel; val situation=selectedStoryTopic; val detail=premise.text.toString(); val category=categories[index]
                    val stopped=java.util.concurrent.atomic.AtomicBoolean(false)
                    val active=java.util.concurrent.atomic.AtomicReference<StoryTextClient?>(null)
                    val (loading, providerNumber)=proposalProgress("กำลังวิเคราะห์ตัวละครจาก MASTER",stopped,active,providers)
                    if(automatic) {
                        loading.setOnCancelListener { autoRunning=false }
                        loading.getButton(-2).setOnClickListener { autoRunning=false; loading.dismiss() }
                    }
                    Thread {
                        var result: JSONObject?=null
                        val failures=mutableListOf<String>()
                        for((providerIndex,provider) in providers.withIndex()) {
                            providerNumber.set(providerIndex+1)
                            if(stopped.get()) break
                            val answer=runCatching {
                                val client=StoryClientFactory.create(provider,provider.key(this@StudioActivity),provider.model(this@StudioActivity),{ stopped.get() },automaticRetry=false,context=this@StudioActivity)
                                client.useProposalTimeouts()
                                active.set(client)
                                val prompt="Suggest a cast for this Thai story. Channel: $channel; category: $category; situation: $situation; details: $detail. Return a nonempty story_concept and cast. For each actor use library_id from the catalog id field, a unique name and a nonempty role. Omit english_name unless it is a unique single English name. Suggest only characters suitable for the story, with a short proposed role in Thai. Do not infer occupation or identity from a face; roles are fictional suggestions for user review. Use as many as needed, from 1 to 15. "+(if(ensemble) StoryCastPolicy.direction+" " else "")+(if(channel=="นายเปีย บ้านคลองขุด") "Include $piaActorId as central protagonist and suitable supporting roles. " else "")+AutoCast.storyCastingBrief()+"Catalog: "+AutoCast.promptCatalog(AutoCast.storyCatalog(catalog, situation+" "+detail, pinned,category)).toString()
                                val presenterId=if(channel=="นายเปีย บ้านคลองขุด") piaActorId else ""
                                AutoCast.propose(prompt,catalog,presenterId,{ stopped.get() },pinned,detail,ensemble) { request ->
                                    client.generate(request,AutoCast.schema())
                                }
                            }.onFailure {
                                val reason=if(it is AutoCast.ProposalError) it.message else "ไม่ได้รับคำตอบที่อ่านได้จาก API"
                                failures.add("${provider.label} • $reason")
                            }.getOrNull()
                            if(answer!=null) { result=answer; break }
                        }
                        val proposal=result
                        runOnUiThread {
                            if(stopped.get() || isFinishing || isDestroyed) return@runOnUiThread
                            active.set(null); loading.dismiss()
                            if(!castSummary.isAttachedToWindow || !castUseAi || channel!=chosenChannel || category!=categories[index] || pinned!=selectedActors.toSet() || situation!=selectedStoryTopic || detail!=premise.text.toString()) { if(automatic) autoRunning=false; notice("ข้อมูลเรื่องเปลี่ยนระหว่างวิเคราะห์ • กรุณาวิเคราะห์อีกครั้ง"); return@runOnUiThread }
                            if(proposal==null) {
                                autoRunning=false
                                val dialog=AlertDialog.Builder(this@StudioActivity)
                                    .setTitle("AI ยังเลือกตัวละครไม่ได้")
                                    .setMessage(failures.joinToString("\n"))
                                    .setNeutralButton("เลือกจากคลัง MASTER") { _,_ -> castButton.performClick() }
                                    .setNegativeButton("กลับ",null)
                                if(!ensemble && channel=="นายเปีย บ้านคลองขุด" && presenter.selectedItemPosition>0) {
                                    val key=piaStoryMasterOverride ?: prefs.getString(piaChannelMasterKey,"original").orEmpty()
                                    val label=when(key) {
                                        "original" -> "MASTER ประจำช่อง"
                                        "black" -> "H003"
                                        else -> shortCatalogLabel(key) ?: "MASTER ที่เลือก"
                                    }
                                    dialog.setPositiveButton("ใช้ $label และสร้างบทต่อ") { _,_ ->
                                        selectedActors.add(piaActorId)
                                        castProposalPending=false
                                        persistWorkflowDraft()
                                        castSummary.text="✓ ยืนยันตัวละครแล้ว ${selectedActors.size} ตัว • ตัวเอก $label"
                                        castSummary.setBackgroundColor(Color.rgb(19,112,72))
                                        automaticCreate?.invoke()
                                    }
                                }
                                dialog.showDirector()
                                return@runOnUiThread
                            }
                            suggestedRoles.clear()
                            val cast=proposal.getJSONArray("cast")
                            for(i in 0 until cast.length()) cast.getJSONObject(i).let { suggestedRoles[it.getString("library_id")]=it.getString("role") }
                            val reviewLocked = (0 until catalog.length()).map { catalog.getJSONObject(it) }.any { row ->
                                val id = row.getString("id")
                                id in pinned && AutoCast.roleConflict(row,suggestedRoles[id].orEmpty()) != null
                            }
                            if (reviewLocked) autoRunning=false
                            if(automatic && !reviewLocked) {
                                selectedActors.clear(); selectedActors.addAll(suggestedRoles.keys)
                                selectedProps.clear(); proposedProps.clear()
                                automaticEquipmentUnresolved=ChannelFeaturePolicy.hasFantasyTools(channel)
                                persistWorkflowDraft()
                                if(automaticEquipmentUnresolved) propSummary.text="กำลังวิเคราะห์อุปกรณ์ • รอผลก่อนสร้างบท"
                                castProposalPending=false
                                persistWorkflowDraft()
                                val names=(0 until catalog.length()).map { catalog.getJSONObject(it) }.filter { it.optString("id") in selectedActors }
                                    .map { "${it.optString("display_name").ifBlank { it.optString("id") }} • ${it.optString("id")} • ${suggestedRoles[it.optString("id")].orEmpty()}" }
                                castButton.text="②.2 AI เลือกแล้ว ${selectedActors.size} ตัว • แตะเพื่อแก้"
                                castSummary.text="✓ AI เลือกอัตโนมัติ ${names.size} ตัว:\n"+names.joinToString("\n")
                                castSummary.setBackgroundColor(Color.rgb(19,112,72))
                                if(ChannelFeaturePolicy.hasFantasyTools(channel)) automaticPropsStart?.invoke()
                                else { autoRunning=false; persistWorkflowDraft(); automaticCreate?.invoke() }
                            } else {
                                castProposalPending=true
                                persistWorkflowDraft()
                                castSummary.text="ระบบเสนอ ${suggestedRoles.size} ตัว • รอตรวจภาพและยืนยัน"
                                castSummary.setBackgroundColor(Color.rgb(146,57,38))
                                castButton.performClick()
                            }
                        }
                    }.start()
                }
            }
            val startAutomatic=Button(this).apply {
                text="✨ กดครั้งเดียว • $creativeMode เตรียมข้อมูลและสร้างบท"
                colorAction(this,Color.rgb(18,139,89))
                setOnClickListener {
                    if(autoRunning) { notice("กำลังทำงานอยู่ • กรุณารอ"); return@setOnClickListener }
                    if(needsFacts && premise.text.toString().trim().isEmpty()) { notice("หมวดนี้ต้องระบุข้อมูลจริงที่ตรวจสอบแล้วก่อน"); return@setOnClickListener }
                    autoRunning=true; automaticCastPending=true; analyzeCast.performClick()
                }
            }
            startAutomatic.visibility=android.view.View.GONE
            colorAction(analyzeCast,Color.rgb(224,143,30),true)
            colorAction(castButton,Color.rgb(244,192,57),true)
            analyzeCast.visibility=android.view.View.GONE; castButton.visibility=android.view.View.GONE
            advancedControls.add(analyzeCast); advancedControls.add(castButton)
            panel.addView(analyzeCast)
            panel.addView(castButton)
            panel.addView(castSummary)
            castButton.setOnClickListener {
                val choices=runCatching { storyCastingCatalog() }.getOrElse { notice("เปิดคลังตัวละครไม่ได้"); return@setOnClickListener }
                val draft=selectedActors.toMutableSet().apply { if(castProposalPending) addAll(suggestedRoles.keys) }
                if(chosenChannel=="นายเปีย บ้านคลองขุด") draft.add(piaActorId)
                val grid=LinearLayout(this).apply { orientation=1; setPadding(dp(12),dp(8),dp(12),dp(8)) }
                grid.addView(TextView(this).apply { text="ติ๊กตัวละครที่ต้องการใช้ในเรื่อง สูงสุด 15 ตัว • ตรวจภาพและบทบาทก่อนยืนยัน" })
                val order=(0 until choices.length()).sortedBy { if(choices.getJSONObject(it).optString("id") in draft) 0 else 1 }
                var row: LinearLayout?=null
                for((position,n) in order.withIndex()) {
                    if(position%2==0) { row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }; grid.addView(row) }
                    val actor=choices.getJSONObject(n); val id=actor.getString("id")
                    val source=runCatching { castingSource(actor) }.getOrNull()
                    val card=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(4),dp(6),dp(4),dp(6)); layoutParams=LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f) }
                    row?.addView(card)
                    val scoreText = suggestedRoles[id]?.let {
                        val criteria = AutoCast.matchingEvidence(actor, selectedStoryTopic+" "+premise.text.toString(), categories[index])
                        val conflict = AutoCast.roleConflict(actor,it)?.let { warning -> "\n⚠ $warning • กรุณาตรวจ MASTER ที่เลือก" }.orEmpty()
                        val details = criteria.joinToString("\n") { item ->
                            "${item.label} ${item.points}/${item.maximum} • ${item.evidence ?: "ยังไม่มีหลักฐานตรงกัน"}"
                        }
                        "\nคะแนนจากข้อมูลเรื่อง ${criteria.sumOf { it.points }}/100\n$details$conflict"
                    }.orEmpty()
                    val box=android.widget.CheckBox(this).apply {
                        text=(actor.optString("display_name").ifBlank { id })+"\n"+id+(suggestedRoles[id]?.let { "\nบทบาทที่เสนอ: $it" } ?: "")+scoreText+(if(source?.isFile==true) "" else "\nไม่พบภาพ MASTER")
                        isChecked=id in draft
                        isEnabled=source?.isFile==true && !(chosenChannel=="นายเปีย บ้านคลองขุด" && id==piaActorId)
                    }
                    if(source?.isFile==true) card.addView(ImageView(this).apply { setImageBitmap(castingThumbnail(source)); adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(150)); contentDescription=box.text; setOnClickListener { fullImage(source,box.text.toString()) } })
                    card.addView(box)
                    box.setOnCheckedChangeListener { _,checked -> if(checked) draft.add(id) else draft.remove(id) }
                }
                AlertDialog.Builder(this).setTitle("เลือกภาพ MASTER ตัวละคร").setView(ScrollView(this).apply { addView(grid) }).setPositiveButton("ใช้รายการที่เลือก") { _,_ ->
                    if(draft.size>15) { notice("เลือกตัวละครได้สูงสุด 15 คน กรุณาเลือกใหม่"); return@setPositiveButton }
                    val castChanged=selectedActors.toSet()!=draft.toSet()
                    selectedActors.clear(); selectedActors.addAll(draft)
                    suggestedRoles.keys.retainAll(selectedActors)
                    if(castChanged) {
                        selectedProps.clear()
                        proposedProps.clear()
                        automaticEquipmentUnresolved=ChannelFeaturePolicy.hasFantasyTools(chosenChannel)
                    }
                    castProposalPending=false
                    persistWorkflowDraft()
                    castButton.text=if(selectedActors.isEmpty()) "②.2 ตรวจและเลือกตัวละครจาก MASTER" else "②.2 เลือกแล้ว ${selectedActors.size} ตัว • แตะเพื่อแก้"
                    val names=(0 until choices.length()).map { choices.getJSONObject(it) }.filter { it.optString("id") in selectedActors }
                        .map { "${it.optString("display_name").ifBlank { it.optString("id") }} • ${it.optString("id")}" }
                    castSummary.text=if(names.isEmpty()) "ยังไม่ได้ยืนยันตัวละคร" else "✓ ยืนยันแล้ว ${names.size} ตัว:\n"+names.joinToString("\n")
                    castSummary.setBackgroundColor(if(names.isEmpty()) Color.rgb(146,57,38) else Color.rgb(19,112,72))
                }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
            }
            if(ChannelFeaturePolicy.hasFantasyTools(chosenChannel)) {

                val chooseProps=Button(this).apply { text="③.2 ตรวจและเลือกอุปกรณ์จาก MASTER" }
                val analyzeProps=Button(this).apply {
                    text="③.1 ✨ วิเคราะห์และเสนออุปกรณ์"
                    setOnClickListener {
                        val automatic=automaticPropsPending
                        automaticPropsPending=false

                        val all=runCatching { storyCastingCatalog() }.getOrElse { if(automatic) autoRunning=false; notice("เปิดคลังตัวละครไม่ได้"); return@setOnClickListener }
                        val actors=(0 until all.length()).map { all.getJSONObject(it) }.filter { it.optString("id") in selectedActors }
                        val available=propCatalog.mapIndexedNotNull { n,name -> val id=propId(n); if((id !in hiddenPiaMasters() && runCatching { openPropMaster(id).use { it.read()>=0 } }.getOrDefault(false))) id to name else null }
                        if(available.isEmpty()) { if(automatic) { autoRunning=false; propSummary.text="ไม่พบ MASTER อุปกรณ์ • กรุณาตรวจหรือเลือกเอง" }; notice("ไม่พบภาพ MASTER อุปกรณ์ • กรุณาตรวจคลัง"); return@setOnClickListener }
                        val topic=selectedStoryTopic; val details=premise.text.toString(); val category=categories[index]
                        val actorSnapshot=selectedActors.toSet()
                        if(!castUseAi) {
                            // Only explicit catalog names are selected locally. Unknown ownership stays blank.
                            val local=KotlinEquipmentSelection.propose(topic+" "+details,available)
                            proposedProps.clear()
                            proposedProps.putAll(local)
                            if(automatic) {
                                val merged=KotlinEquipmentSelection.automaticSelection(topic+" "+details,available,selectedProps,actorSnapshot)
                                if(merged==null) {
                                    autoRunning=false; automaticEquipmentUnresolved=true
                                    notice("กรุณาตรวจสอบเจ้าของและ MASTER อุปกรณ์ก่อนสร้างบท")
                                    return@setOnClickListener
                                }
                                selectedProps.clear(); selectedProps.putAll(merged); proposedProps.clear()
                                automaticEquipmentUnresolved=false
                                autoRunning=false
                                persistWorkflowDraft()
                                propSummary.text="ระบบเลือกอุปกรณ์ ${selectedProps.size} ชิ้น • ไม่ระบุเจ้าของโดยไม่มีหลักฐาน"
                                automaticCreate?.invoke()
                            } else {
                                propSummary.text="ระบบเสนอ ${proposedProps.size} ชิ้น • ตรวจภาพและยืนยันรายการ"
                                chooseProps.performClick()
                            }
                            return@setOnClickListener
                        }
                        val providers=StoryProvider.eligible(this@StudioActivity).filter { it.hasKey(this@StudioActivity) }
                        if(providers.isEmpty()) { if(automatic) { autoRunning=false; propSummary.text="วิเคราะห์อุปกรณ์ไม่ได้ • เลือกเองหรือกดวิเคราะห์ใหม่" }; notice("ยังไม่มี API สำหรับวิเคราะห์ • เลือกอุปกรณ์เองได้"); return@setOnClickListener }
                        val actorText=actors.joinToString("\n") { "${it.optString("id")} = ${it.optString("display_name")}" }
                        val catalogText=available.joinToString("\n") { "${it.first} = ${it.second}" }
                        val stopped=java.util.concurrent.atomic.AtomicBoolean(false)
                        val active=java.util.concurrent.atomic.AtomicReference<StoryTextClient?>(null)
                        val (loading, providerNumber)=proposalProgress("กำลังวิเคราะห์อุปกรณ์จาก MASTER",stopped,active,providers)
                        if(automatic) {
                            loading.setOnCancelListener { autoRunning=false; propSummary.text="ยกเลิกการวิเคราะห์อุปกรณ์ • เลือกเองหรือเริ่มใหม่" }
                            loading.getButton(-2).setOnClickListener { autoRunning=false; propSummary.text="ยกเลิกการวิเคราะห์อุปกรณ์ • เลือกเองหรือเริ่มใหม่"; loading.dismiss() }
                        }
                        Thread {
                            val item=JSONObject().put("type","object").put("properties",JSONObject().put("prop_id",JSONObject().put("type","string")).put("owner_library_id",JSONObject().put("type","string"))).put("required",JSONArray().put("prop_id").put("owner_library_id"))
                            val schema=JSONObject().put("type","object").put("properties",JSONObject().put("assignments",JSONObject().put("type","array").put("items",item))).put("required",JSONArray().put("assignments"))
                            val prompt="Suggest only story-relevant equipment from the real catalog below for human review. Return assignments with prop_id and owner_library_id. Use an exact listed character ID only when the story clearly supports an owner, otherwise use an empty string. Do not assign equipment to everyone. Return an empty array when no equipment is appropriate. Category: $category; situation: $topic; details: $details\nCHARACTERS:\n$actorText\nEQUIPMENT:\n$catalogText"
                            var answer: JSONObject?=null
                            for((providerIndex,provider) in providers.withIndex()) {
                                providerNumber.set(providerIndex+1)
                                if(stopped.get()) break
                                answer=runCatching { val client=StoryClientFactory.create(provider,provider.key(this@StudioActivity),provider.model(this@StudioActivity),{ stopped.get() },automaticRetry=false,context=this@StudioActivity); client.useProposalTimeouts(); active.set(client); client.generate(prompt,schema) }.getOrNull()?.takeIf { it.optJSONArray("assignments")!=null }
                                if(answer!=null) break
                            }
                            val result=answer
                            runOnUiThread {
                                if(stopped.get() || isFinishing || isDestroyed) return@runOnUiThread
                                active.set(null); loading.dismiss()
                                if(actorSnapshot!=selectedActors.toSet() || topic!=selectedStoryTopic || details!=premise.text.toString()) { if(automatic) autoRunning=false; notice("ข้อมูลเปลี่ยนระหว่างวิเคราะห์ • กรุณาวิเคราะห์อีกครั้ง"); return@runOnUiThread }
                                if(result==null) { if(automatic) { autoRunning=false; propSummary.text="วิเคราะห์อุปกรณ์ไม่สำเร็จ • เลือกเองหรือกดวิเคราะห์ใหม่" }; notice("ยังเสนออุปกรณ์ไม่ได้ • เลือกจากคลังเองได้"); return@runOnUiThread }
                                proposedProps.clear()
                                val assignments=result.optJSONArray("assignments") ?: JSONArray()
                                val allowed=available.map { it.first }.toSet()
                                for(i in 0 until assignments.length()) assignments.optJSONObject(i)?.let { row ->
                                    val id=row.optString("prop_id"); val owner=row.optString("owner_library_id")
                                    if(id in allowed && (owner.isBlank() || owner in actorSnapshot)) proposedProps[id]=owner
                                }
                                if(proposedProps.isEmpty()) {
                                    if(assignments.length()>0) { if(automatic) { autoRunning=false; propSummary.text="จับคู่อุปกรณ์ไม่ได้ • กรุณาตรวจเอง" }; notice("AI เสนออุปกรณ์ที่จับคู่ MASTER หรือผู้ใช้ไม่ได้ • กรุณาตรวจเอง"); return@runOnUiThread }
                                    if(automatic) { selectedProps.clear(); automaticEquipmentUnresolved=false; propSummary.text="AI ไม่เสนออุปกรณ์สำหรับเรื่องนี้ • กำลังสร้างบท"; propSummary.setBackgroundColor(Color.rgb(28,62,95)); autoRunning=false; automaticCreate?.invoke() }
                                    else notice("AI ไม่เสนออุปกรณ์ • เลือกเองหรือไม่ใช้อุปกรณ์ได้")
                                    return@runOnUiThread
                                }
                                if(automatic) {
                                    if(proposedProps.size!=assignments.length()) { autoRunning=false; notice("ข้อเสนออุปกรณ์บางรายการจับคู่ไม่ได้ • กรุณาตรวจเอง"); return@runOnUiThread }
                                    selectedProps.clear(); selectedProps.putAll(proposedProps)
                                    automaticEquipmentUnresolved=false
                                    persistWorkflowDraft()
                                    proposedProps.clear()
                                    val names=selectedProps.map { (id,owner) ->
                                        val n=propCatalog.indices.first { propId(it)==id }
                                        val actor=actors.firstOrNull { it.optString("id")==owner }?.optString("display_name").orEmpty()
                                        "${propCatalog[n]} • $id • "+actor.ifBlank { "ยังไม่ระบุผู้ใช้" }
                                    }
                                    propSummary.text="✓ AI เลือกอุปกรณ์ ${names.size} ชิ้น:\n"+names.joinToString("\n")
                                    propSummary.setBackgroundColor(Color.rgb(19,112,72))
                                    autoRunning=false; automaticCreate?.invoke()
                                } else {
                                    propSummary.text="ระบบเสนอ ${proposedProps.size} ชิ้น • ตรวจภาพและยืนยันรายการ"
                                    chooseProps.performClick()
                                }
                            }
                        }.start()
                    }
                }
                automaticPropsStart={ automaticPropsPending=true; analyzeProps.performClick() }
                colorAction(analyzeProps,Color.rgb(224,143,30),true)
                colorAction(chooseProps,Color.rgb(244,192,57),true)
                analyzeProps.visibility=android.view.View.GONE; chooseProps.visibility=android.view.View.GONE
                advancedControls.add(analyzeProps); advancedControls.add(chooseProps)
                panel.addView(analyzeProps)
                panel.addView(chooseProps)
                propSummary.visibility=android.view.View.GONE
                advancedControls.add(propSummary); panel.addView(propSummary)
                chooseProps.setOnClickListener {
                    val choices=runCatching { castingCatalog() }.getOrElse { notice("เปิดคลังตัวละครไม่ได้"); return@setOnClickListener }
                    val actors=(0 until choices.length()).map { choices.getJSONObject(it) }.filter { it.optString("id") in selectedActors }
                    val actorIds=listOf("")+actors.map { it.optString("id") }
                    val actorNames=listOf("ยังไม่ระบุผู้ใช้")+actors.map { it.optString("display_name").ifBlank { it.optString("id") }+" • "+it.optString("id") }
                    val draft=proposedProps.toMutableMap().apply { putAll(selectedProps) }
                    val grid=LinearLayout(this).apply { orientation=1; setPadding(dp(12),dp(8),dp(12),dp(8)) }
                    grid.addView(TextView(this).apply { text="ตรวจภาพและเลือกเฉพาะอุปกรณ์ที่เกี่ยวข้อง • ผู้ใช้กำหนดภายหลังได้ • แตะภาพเพื่อขยาย" })
                    propCatalog.forEachIndexed { index,name ->
                        val id=propId(index)
                        val available=(id !in hiddenPiaMasters() && runCatching { openPropMaster(id).use { it.read()>=0 } }.getOrDefault(false))
                        val box=android.widget.CheckBox(this).apply { text="$name • $id"+if(available) "" else " • ไม่พบภาพ MASTER"; isChecked=id in draft; isEnabled=available; grid.addView(this) }
                        val owner=Spinner(this).apply { adapter=ArrayAdapter(this@StudioActivity,android.R.layout.simple_spinner_dropdown_item,actorNames); setSelection(actorIds.indexOf(draft[id]).coerceAtLeast(0)); grid.addView(this) }
                        val image=ImageView(this).apply { adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(150)); visibility=if(box.isChecked) android.view.View.VISIBLE else android.view.View.GONE; grid.addView(this) }
                        fun showImage() { runCatching {
                            val file=File(cacheDir,"prop_masters/$id.png"); file.parentFile!!.mkdirs()
                            if(!file.isFile) openPropMaster(id).use { input -> file.outputStream().use { input.copyTo(it) } }
                            image.setImageBitmap(castingThumbnail(file)); image.setOnClickListener { fullImage(file,name) }
                        }.onFailure { notice("เปิดภาพ $name ไม่ได้") } }
                        if(box.isChecked) showImage()
                        owner.onItemSelectedListener=object: android.widget.AdapterView.OnItemSelectedListener {
                            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, rowId: Long) { if(box.isChecked) draft[id]=actorIds[position] }
                        }
                        box.setOnCheckedChangeListener { _,checked ->
                            image.visibility=if(checked) android.view.View.VISIBLE else android.view.View.GONE
                            if(checked) { draft[id]=actorIds[owner.selectedItemPosition.coerceAtLeast(0)]; showImage() } else draft.remove(id)
                        }
                    }
                    AlertDialog.Builder(this).setTitle("เลือก MASTER อุปกรณ์").setView(ScrollView(this).apply { addView(grid) })
                        .setPositiveButton("ยืนยันรายการ") { _,_ ->
                            val availableIds=propCatalog.indices.map { propId(it) }.filter { id ->
                                (id !in hiddenPiaMasters() && runCatching { openPropMaster(id).use { it.read()>=0 } }.getOrDefault(false))
                            }.toSet()
                            if(!KotlinEquipmentSelection.validate(draft,availableIds,selectedActors.toSet())) {
                                notice("รายการอุปกรณ์หรือเจ้าของไม่ถูกต้อง กรุณาตรวจสอบอีกครั้ง")
                                return@setPositiveButton
                            }
                            selectedProps.clear(); selectedProps.putAll(draft)
                            automaticEquipmentUnresolved=false
                            persistWorkflowDraft()
                            proposedProps.clear()
                            val names=selectedProps.map { (id,owner) -> val i=propCatalog.indices.first { propId(it)==id }; "${propCatalog[i]} • $id • "+(actors.firstOrNull { it.optString("id")==owner }?.optString("display_name") ?: "ยังไม่ระบุผู้ใช้") }
                            propSummary.text=if(names.isEmpty()) "ไม่ได้เลือกอุปกรณ์ • ข้ามได้" else "✓ อุปกรณ์ที่เลือก ${names.size} ชิ้น:\n"+names.joinToString("\n")
                            propSummary.setBackgroundColor(if(names.isEmpty()) Color.rgb(28,62,95) else Color.rgb(19,112,72))
                        }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
                }
            }
            val referenceControlsStart=panel.childCount
            val presenterOutfits=listOf("เลือกชุดตามเนื้อเรื่อง", "สูทกรมท่า เนกไทลายฟ้า", "ชุดช่างสีเขียวเข้ม", "ชุดช่างสีกรมท่าส้ม", "ชุดช่างสีเทาเข้ม", "ชุดช่างสีน้ำเงิน", "เสื้อเชิ้ตสีครีม กางเกงเขียว", "เสื้อเชิ้ตสีฟ้า กางเกงกรมท่า", "เสื้อเชิ้ตสีขาว กางเกงดำ", "เสื้อเชิ้ตสีดำ กางเกงเทา", "เสื้อช่างกรม กางเกงเทา ถุงมือ", "ชุดทำสวนสีครีม หมวกและรองเท้าบูท", "ชุดทำสวนกรมท่า หมวกคลุมต้นคอและรองเท้าบูท", "ชุดดำลำลอง • 3 มุมมอง")
            // Keep slot indices compatible with the existing picker and story snapshot.
            val presenterOutfit=Spinner(this).apply { adapter=ArrayAdapter(this@StudioActivity,android.R.layout.simple_spinner_dropdown_item,presenterOutfits) }
            val piaFaceLock=android.widget.CheckBox(this).apply { text="ล็อกใบหน้านายเปียจาก MASTER ต้นฉบับ"; isChecked=true }
            val piaFaceStatus=TextView(this).apply { text="ยังไม่ได้เลือกกรอบใบหน้า • ใช้ภาพ MASTER ต้นฉบับ" }
            val piaFacePreview=ImageView(this).apply { adjustViewBounds=true; visibility=android.view.View.GONE; layoutParams=LinearLayout.LayoutParams(-1,dp(150)) }
            fun showPiaFace(target: File) {
                piaFaceStatus.text="เลือกกรอบใบหน้าแล้ว • ตรวจภาพก่อนสร้าง"
                piaFacePreview.setImageBitmap(previewBitmap(Uri.fromFile(target)))
                piaFacePreview.visibility=android.view.View.VISIBLE
                piaFacePreview.setOnClickListener { fullImage(target,"ใบหน้านายเปียจาก MASTER") }
            }
            val choosePiaFace=Button(this).apply { text="✂️ วาดกรอบใบหน้า / ล็อกหน้า" }
            if(chosenChannel=="นายเปีย บ้านคลองขุด") {
                panel.addView(TextView(this).apply { text=if(piaIdentityFile.isFile) "ใช้ MASTER นายเปียที่เลือกเอง • แตะภาพเพื่อตรวจ" else "ใช้ภาพนายเปียที่มาพร้อมแอป • เลือก MASTER ต้นฉบับของคุณได้" })
                runCatching { castingSource(piaCatalog().getJSONObject(0)) }.getOrNull()?.takeIf { it.isFile }?.let { master ->
                    panel.addView(ImageView(this).apply { setImageBitmap(castingThumbnail(master)); adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(150)); setOnClickListener { fullImage(master,"MASTER นายเปียที่ใช้สร้างเรื่องใหม่") } })
                }
                panel.addView(Button(this).apply { text="เลือกภาพ MASTER ต้นฉบับนายเปีย"; setOnClickListener { piaIdentityPicker.launch(arrayOf("image/*")) } })
                panel.addView(piaFaceLock)
                panel.addView(TextView(this).apply { text="เลือกกรอบใบหน้ามุมตรงจาก MASTER ครั้งเดียว แล้วระบบใช้ซ้ำได้ • ตรวจภาพก่อนส่งสร้าง" })
                panel.addView(choosePiaFace)
                panel.addView(piaFaceStatus)
                panel.addView(piaFacePreview)
                val faceStore=FaceReferenceStore(File(filesDir,"master_face_references"))
                runCatching { faceStore.latest(castingSource(piaCatalog().getJSONObject(0))) }.getOrNull()?.let { showPiaFace(it) }
                choosePiaFace.setOnClickListener {
                    runCatching {
                        val master=castingSource(piaCatalog().getJSONObject(0))
                        val cropView=FaceReferenceCropView(this@StudioActivity,master)
                        val layout=LinearLayout(this@StudioActivity).apply { orientation=1; addView(TextView(context).apply { text="ลากกรอบรอบใบหน้ามุมตรงของนายเปีย แล้วกดบันทึก" }); addView(cropView,LinearLayout.LayoutParams(-1,dp(520))) }
                        val dialog=AlertDialog.Builder(this@StudioActivity).setTitle("วาดกรอบใบหน้านายเปีย").setView(layout).setPositiveButton("บันทึกกรอบ",null).setNegativeButton("ยกเลิก",null).showNavigationDirector()
                        dialog.getButton(-1).setOnClickListener {
                            runCatching {
                                val target=faceStore.newFile(master); val pending=File(target.parentFile,target.name+".pending")
                                try { cropView.save(pending); check(pending.renameTo(target)) { "บันทึกภาพครอปไม่ได้" } } finally { pending.delete() }
                                showPiaFace(target); piaFaceLock.isChecked=true; dialog.dismiss()
                            }.onFailure { notice(it.message ?: "บันทึกกรอบใบหน้าไม่ได้") }
                        }
                    }.onFailure { notice(it.message ?: "เปิด MASTER ไม่ได้") }
                }
            }
            if(chosenChannel=="นายเปีย บ้านคลองขุด") {
                panel.addView(TextView(this).apply { text="ชุดนายเปีย • ติ๊กเลือก 1 ชุด หรือให้ระบบเลือกตามเรื่อง" })
                val buttons=mutableListOf<android.widget.RadioButton>()
                val auto=android.widget.RadioButton(this).apply { text="เลือกชุดตามเนื้อเรื่อง"; isChecked=true; panel.addView(this) }
                buttons.add(auto)
                auto.setOnClickListener { presenterOutfit.setSelection(0); buttons.forEachIndexed { i,button -> button.isChecked=i==0 } }
                for(row in 0 until 7) {
                    val line=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; panel.addView(this) }
                    for(column in 0 until 2) {
                        val slot=row*2+column+1
                        if(slot>13) continue
                        val card=LinearLayout(this).apply { orientation=1; setPadding(dp(3),dp(4),dp(3),dp(4)); layoutParams=LinearLayout.LayoutParams(0,-2,1f); line.addView(this) }
                        val preview=ImageView(this).apply { val file=presenterOutfitFile(piaActorId,slot); setImageBitmap(castingThumbnail(file)); adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(135)); contentDescription=presenterOutfits[slot]; card.addView(this) }
                        val radio=android.widget.RadioButton(this).apply { text=presenterOutfits[slot]; textSize=DirectorUiMetrics.STATUS; card.addView(this) }
                        buttons.add(radio)
                        val choose={ presenterOutfit.setSelection(slot); buttons.forEachIndexed { i,button -> button.isChecked=i==slot } }
                        radio.setOnClickListener { choose() }; preview.setOnClickListener { choose() }; card.setOnClickListener { choose() }
                    }
                }
                panel.addView(TextView(this).apply { text="หากเปลี่ยนไฟล์ภาพชุด ให้เปิดหน้าสร้างเรื่องใหม่เพื่อดูภาพล่าสุด"; textSize=DirectorUiMetrics.STATUS })
            }
            if(chosenChannel=="นายเปีย บ้านคลองขุด") panel.addView(Button(this).apply {
                text="เพิ่มหรือเปลี่ยนรูปของชุดที่เลือก"
                setOnClickListener {
                    if(presenter.selectedItemPosition<=0 || presenterOutfit.selectedItemPosition<=0) {
                        notice("เลือก MASTER ผู้ดำเนินเรื่องและชุดก่อนเพิ่มรูป")
                    } else {
                        prefs.edit().putString("presenter_outfit_actor",presenters.getJSONObject(presenter.selectedItemPosition-1).getString("id"))
                            .putInt("presenter_outfit_slot",presenterOutfit.selectedItemPosition).apply()
                        presenterOutfitPicker.launch(arrayOf("image/*"))
                    }
                }
            })
            if(chosenChannel=="นายเปีย บ้านคลองขุด") panel.addView(Button(this).apply {
                text="✂️ วาดกรอบใบหน้า / ล็อกหน้า"
                setOnClickListener { choosePiaFace.performClick() }
            })
            for(i in referenceControlsStart until panel.childCount) {
                panel.getChildAt(i).let { it.visibility=android.view.View.GONE; advancedControls.add(it) }
            }
            val episodes=Spinner(this).apply { adapter=ArrayAdapter(this@StudioActivity,android.R.layout.simple_spinner_dropdown_item,listOf("1 EP • จบในตอน","วางเรื่อง 4 EP","3 EP","4 EP","5 EP","6 EP","7 EP")); if(format!="short") panel.addView(this) }
            if(format=="short") panel.addView(TextView(this).apply { text="คลิปสั้น • จบในคลิปเดียว" })
            panel.addView(TextView(this).apply { text="${if(format=="short") "คลิปสั้น" else "คลิปยาว"} • ${ClipPlan.label(seconds)}${if(format=="short") "" else " ต่อ EP"} • ไม่รวมปกเปิด 3 วินาที • สร้างเป็นเรื่องใหม่ เก็บเรื่องเดิมไว้\n\n$creativeMode เขียนบทและตรวจสอบความต่อเนื่อง • เขียนเฉพาะบทและคำสั่ง ส่งวิดีโอไปสร้างใน Flow ภายหลัง" })
            stepHeader("3","สร้างบท • "+creativeMode,Color.rgb(157,101,26))
            val content = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                isFocusableInTouchMode = true
                addView(ScrollView(context).apply { addView(panel) },
                    LinearLayout.LayoutParams(-1, 0, 1f))
            }
            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                // Multiline and single-line actions have different text baselines.
                // Align their view bounds rather than shifting a button below the measured row.
                isBaselineAligned = false
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(4), dp(8), dp(4))
                content.addView(this, LinearLayout.LayoutParams(-1, -2))
            }
            val createDialog=AlertDialog.Builder(this).setTitle(if(autoDirector) "DIRECTOR X • ${categories[index]}" else "สร้างบท $creativeMode")
                .setView(content).setPositiveButton("กดครั้งเดียว • สร้างบท",null)
                .setNegativeButton("ยกเลิก",null).showNavigationDirector()
            val nativeActions = createDialog.getButton(AlertDialog.BUTTON_POSITIVE).parent as android.view.ViewGroup
            for (which in listOf(AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_POSITIVE)) {
                val button = createDialog.getButton(which)
                nativeActions.removeView(button)
                button.setSingleLine(false)
                button.ellipsize = null
                button.minHeight = dp(48)
                actions.addView(button, LinearLayout.LayoutParams(0, -2,
                    if (which == AlertDialog.BUTTON_POSITIVE) 2f else 1f).apply {
                    setMargins(dp(2), 0, dp(2), 0)
                })
            }
            nativeActions.visibility = android.view.View.GONE
            createDialog.window?.apply {
                setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
                val visible = android.graphics.Rect()
                this@StudioActivity.window.decorView.getWindowVisibleDisplayFrame(visible)
                if (visible.height() > 0) setLayout(attributes.width, (visible.height() * 0.80f).toInt())
            }
            if(sameDraft) {
                premise.setText(saved.optString("facts"))
                episodes.setSelection(saved.optInt("episodes",0).coerceIn(0,episodes.count-1))
                presenterOutfit.setSelection(saved.optInt("outfit",0).coerceIn(0,presenterOutfit.count-1))
                val restored=saved.optJSONArray("actors") ?: JSONArray()
                val catalog=runCatching { storyCastingCatalog() }.getOrDefault(JSONArray())
                val valid=(0 until catalog.length()).map { catalog.getJSONObject(it) }.filter { row -> runCatching { val file=castingSource(row); file.isFile && MasterLibrary.digest(file.readBytes())==row.getString("sha256") }.getOrDefault(false) }.map { it.optString("id") }.toSet()
                val ids=(0 until restored.length()).map { restored.optString(it) }.filter { it in valid }
                selectedActors.clear(); selectedActors.addAll(ids)
                if(ids.isNotEmpty()) { castSummary.text="กู้คืนตัวละคร ${ids.size} ตัว • ตรวจสอบ MASTER แล้ว" }
                castProposalPending=ids.size!=restored.length() || !saved.optBoolean("confirmed_cast",false)
                val roles=saved.optJSONObject("roles") ?: JSONObject()
                roles.keys().forEach { id -> if(id in selectedActors) suggestedRoles[id]=roles.optString(id) }
                val props=saved.optJSONObject("props") ?: JSONObject()
                val restoredProps=linkedMapOf<String,String>()
                props.keys().forEach { id -> restoredProps[id]=props.optString(id) }
                val validProps=KotlinEquipmentSelection.validate(restoredProps,propCatalog.indices.map { propId(it) }.toSet(),selectedActors.toSet()) && restoredProps.keys.all { id -> (id !in hiddenPiaMasters() && runCatching { openPropMaster(id).use { it.read()>=0 } }.getOrDefault(false)) }
                if(validProps) selectedProps.putAll(restoredProps)
                automaticEquipmentUnresolved=ChannelFeaturePolicy.hasFantasyTools(chosenChannel) && (!validProps || !saved.optBoolean("equipment_confirmed",false))

            }
            fun saveDraft() {
                prefs.edit().putString(draftKey,JSONObject().put("channel",chosenChannel).put("category",index).put("topic",selectedStoryTopic).put("format",format).put("seconds",seconds).put("facts",premise.text.toString()).put("episodes",episodes.selectedItemPosition).put("actors",JSONArray(selectedActors.toList())).put("outfit",presenterOutfit.selectedItemPosition).put("genre",secondaryGenre.selectedId).put("roles",JSONObject(suggestedRoles.toMap())).put("props",JSONObject(selectedProps.toMap())).put("equipment_confirmed",!automaticEquipmentUnresolved && selectedActors.isNotEmpty() && suggestedRoles.keys.containsAll(selectedActors)).put("confirmed_cast",selectedActors.isNotEmpty() && !castProposalPending && suggestedRoles.keys.containsAll(selectedActors)).toString()).commit()
            }
            persistWorkflowDraft={ saveDraft() }
            saveDraft()
            createDialog.setOnDismissListener { if(prefs.contains(draftKey)) saveDraft() }
            premise.addTextChangedListener(object: android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    castProposalPending = true
                    saveDraft()
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
            episodes.onItemSelectedListener=object: android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) { saveDraft() }
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            }
            presenterOutfit.onItemSelectedListener=object: android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) { saveDraft() }
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            }
            var readyToCreate=false
            val workflow=StoryWorkflowState()
            val restoredFacts=premise.text.toString()
            val restoredGenre=secondaryGenre.selectedId
            val restoredCast=selectedActors.toSet()
            val restoredConfirmed=workflow.canSkipRestored(sameDraft && saved.optBoolean("confirmed_cast",false),saved.optString("genre")==restoredGenre,restoredCast.isNotEmpty() && saved.optJSONArray("actors")?.length()==restoredCast.size,restoredCast.all { !suggestedRoles[it].isNullOrBlank() },!automaticEquipmentUnresolved)
            val restoredEquipment=selectedProps.toMap()
            val restoredRoles=suggestedRoles.toMap()
            fun storyReady()=secondaryGenre.ready && (!needsFacts || premise.text.toString().isNotBlank())
            fun refreshStepLock() {
                val story=storyReady()
                val cast=story && selectedActors.isNotEmpty() && !castProposalPending && !automaticEquipmentUnresolved && selectedActors.all { !suggestedRoles[it].isNullOrBlank() }
                stepRows["2"]?.apply { alpha=if(story) 1f else 0.45f; isEnabled=story }
                stepRows["3"]?.apply { alpha=if(cast) 1f else 0.45f; isEnabled=cast }
                createDialog.getButton(-1).isEnabled=story && !autoRunning && !workflow.submitting && !GeminiStoryService.running
            }
            panel.viewTreeObserver.addOnGlobalLayoutListener { refreshStepLock() }
            persistWorkflowDraft={ saveDraft(); refreshStepLock() }
            premise.addTextChangedListener(object: android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { refreshStepLock() }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
            refreshStepLock()
            automaticCreate={ if(createDialog.isShowing && !isFinishing && !isDestroyed) { readyToCreate=true; refreshStepLock(); createDialog.getButton(-1).performClick() } }
            createDialog.getButton(-1).setOnClickListener {
                    if(workflow.submitting || autoRunning || GeminiStoryService.running) return@setOnClickListener
                    if(StoryProvider.eligible(this@StudioActivity).none { it.hasKey(this@StudioActivity) }) {
                        saveDraft()
                        showMenuNotice("$creativeMode ต้องมี API ที่อนุญาตและตั้งค่าแล้ว • เก็บข้อมูลร่างไว้ กรุณาตั้งค่า API ก่อนสร้างบท",null)
                        return@setOnClickListener
                    }
                    if(!readyToCreate) {
                        if(!storyReady()) { notice("กรุณาตรวจข้อมูลแนวเรื่องและข้อมูลจริงก่อน"); return@setOnClickListener }
                        if(restoredConfirmed && !castProposalPending && restoredFacts==premise.text.toString() && restoredGenre==secondaryGenre.selectedId && restoredCast==selectedActors.toSet() && restoredEquipment==selectedProps && restoredRoles==suggestedRoles && !automaticEquipmentUnresolved) { readyToCreate=true } else { startAutomatic.performClick(); return@setOnClickListener }
                    }
                    if(!workflow.canResume(storyReady(),readyToCreate && selectedActors.isNotEmpty() && !castProposalPending && selectedActors.all { !suggestedRoles[it].isNullOrBlank() },!automaticEquipmentUnresolved,autoRunning || GeminiStoryService.running)) { readyToCreate=false; showMenuNotice("ยังสร้างบทไม่ได้ • ตรวจการยืนยันตัวละคร บทบาท และอุปกรณ์อีกครั้ง",null); return@setOnClickListener }
                    if(!workflow.begin(storyReady(),readyToCreate && selectedActors.isNotEmpty() && !automaticEquipmentUnresolved,autoRunning)) return@setOnClickListener
                    runCatching {
                        if(ChannelCatalog.allCategories[index].id in setOf("pia_benefits","pia_safety","pia_products")) require(premise.text.toString().trim().isNotEmpty()) { "กรุณาระบุข้อมูลที่ตรวจสอบแล้วหรือรายละเอียดสินค้าก่อนสร้างบท" }
                        require(secondaryGenre.ready) { "กรุณารอ AI เลือกแนวรอง หรือเลือกแนวรองเอง" }
                        require(!autoRunning) { "AI กำลังเลือกตัวละครและอุปกรณ์ • กรุณารอหรือยกเลิก" }
                        require(selectedActors.isNotEmpty()) { "กรุณาเลือกตัวละครอัตโนมัติ หรือเลือกจาก MASTER ก่อนสร้างบท" }
                        require(!automaticEquipmentUnresolved) { "การเลือกอุปกรณ์อัตโนมัติยังไม่เสร็จหรือจับคู่ไม่ได้ • ลองใหม่หรือเลือกอุปกรณ์ด้วยตนเอง" }
                        val allCatalog=storyCastingCatalog()
                        val catalog=CastingSelection.filter(allCatalog,selectedActors)
                        val fictionalProduction=ChannelCatalog.personalCategories.none { it.label==categories[index] || it.name==categories[index] }
                        if(fictionalProduction) StoryCastPolicy.requireCast(selectedActors)
                        val presenterId=if(chosenChannel=="นายเปีย บ้านคลองขุด") {
                            require(presenter.selectedItemPosition>0) { "กรุณาเพิ่มรูป MASTER ผู้ดำเนินเรื่องในคลัง แล้วเลือกจากรายการ" }
                            presenters.getJSONObject(presenter.selectedItemPosition-1).getString("id")
                        } else if(presenter.selectedItemPosition>0) presenters.getJSONObject(presenter.selectedItemPosition-1).getString("id") else ""
                        require(presenterId.isBlank() || selectedActors.isEmpty() || presenterId in selectedActors) { "ตัวละครหลักที่เลือกไม่อยู่ในภาพที่ติ๊ก กรุณาติ๊กเพิ่มหรือเลือกตัวละครหลักใหม่" }
                        require(KotlinEquipmentSelection.validate(selectedProps, propCatalog.indices.map { propId(it) }.toSet(), selectedActors.toSet())) { "ผู้ใช้อุปกรณ์ไม่อยู่ในตัวละครที่เลือก กรุณาตรวจรายการอุปกรณ์อีกครั้ง" }
                        selectedProps.keys.forEach { id -> require((id !in hiddenPiaMasters() && runCatching { openPropMaster(id).use { it.read()>=0 } }.getOrDefault(false))) { "ไม่พบภาพ MASTER อุปกรณ์ $id" } }
                        val reviewedProps=selectedProps.map { (id,owner) ->
                            val n=propCatalog.indices.first { propId(it)==id }
                            val who=(0 until allCatalog.length()).map { allCatalog.getJSONObject(it) }.firstOrNull { it.optString("id")==owner }?.optString("display_name").orEmpty()
                            "${propCatalog[n]} ($id)"+(if(who.isBlank()) " • ไม่ระบุผู้ใช้" else " • ผู้ใช้ที่เลือก: $who ($owner)")
                        }
                        val reviewedRoles=selectedActors.mapNotNull { id -> suggestedRoles[id]?.let { "$id: $it" } }
                        val standCategoryId=ChannelCatalog.allCategories[index].id
                        val standBrief=if(standCategoryId in setOf("pia_stand","cinema_stand")) {
                            val store=com.pearparinya.automovie.stand.StandMasterStore(filesDir,com.pearparinya.automovie.stand.VerifiedStandMasters.records)
                            val invalidStandMasters=store.audit().filter { it.status!=com.pearparinya.automovie.stand.StandMasterStatus.VERIFIED }
                            require(invalidStandMasters.isEmpty()) { "MASTER สแตนด์ยังไม่ผ่าน SHA-256 จำนวน ${invalidStandMasters.size} ตัว\n"+invalidStandMasters.joinToString("\n") { "${it.standId}: ${it.status}" }+"\nกรุณานำเข้าไฟล์ต้นฉบับในคลัง MASTER สแตนด์ แล้วลองสร้างบทอีกครั้ง" }
                            val roster=com.pearparinya.automovie.stand.StandCatalog.all.joinToString("\n") { stand ->
                                val profile=com.pearparinya.automovie.stand.StandCombatCatalog.profile(stand.id)
                                val effect=com.pearparinya.automovie.stand.StandUniqueAbility.effect(stand.id)
                                "${standCastingId(stand.id)} ${stand.name}: power=${profile.power}, speed=${profile.speed}, defense=${profile.defense}, ability=${profile.ability}, weakness=${profile.weakness}, rank=${profile.rank}, special=$effect"
                            }
                            "STAND RULES: Use only the verified roster below. Assign each participating stand to a selected cast member and retain ownership across scenes and EPs. "+(if(standCategoryId=="pia_stand") "CHAR_182 belongs exclusively to PIEROS (cast library ID $piaActorId); no other stand belongs to PIEROS. " else "")+"Start health and energy at 100; attack costs 10 energy, guard 0, special 30. Respect weaknesses, summon/dismiss state, and carry combat consequences forward. Follow the existing requested scene count, never a fixed four-scene outline.\n"+roster
                        } else ""
                        val storyPremise=listOf(if(apiCreative && !needsFacts) creativeConcept else "",standBrief,"สถานการณ์ตั้งต้นที่เลือก: "+selectedStoryTopic,premise.text.toString(),if(reviewedRoles.isEmpty()) "" else "บทบาทที่เลือกจากข้อเสนอ (ตรวจความสอดคล้องกับเรื่อง): "+reviewedRoles.joinToString("; "),if(reviewedProps.isEmpty()) "" else "อุปกรณ์ MASTER ที่เลือก: "+reviewedProps.joinToString("; ")+". ใช้ตามเหตุการณ์ ระบุฉาก ผู้ถือ และความต่อเนื่อง ห้ามเดาผู้ใช้ที่ยังไม่ระบุ").filter { it.isNotBlank() }.joinToString("\n")
                        if(presenterId.isNotBlank() && presenterOutfit.selectedItemPosition>0) require(presenterOutfitFile(presenterId,presenterOutfit.selectedItemPosition).isFile) { "กรุณาเพิ่มรูปของชุดที่เลือก หรือเลือกชุดตามเนื้อเรื่อง" }
                        require(catalog.length()>0) { "คลัง MASTER ว่าง กรุณาเพิ่มตัวละครก่อน" }
                        if(ChannelCatalog.allCategories[index].id=="younger_man_older_woman") {
                            val candidates=(0 until catalog.length()).map { catalog.getJSONObject(it) }
                            val men=candidates.filter { AutoCast.adultRomanceEligible(it) && it.optString("character_gender")=="man" && it.optInt("character_age") in 25..30 }
                            val women=candidates.filter { AutoCast.adultRomanceEligible(it) && it.optString("character_gender")=="woman" && it.optInt("character_age") in 45..55 }
                            require(men.any { man -> women.any { woman -> woman.optInt("character_age")-man.optInt("character_age")>=15 } }) {
                                "หมวดนี้ต้องมีผู้ชายอายุ 25–30 และผู้หญิงอายุ 45–55 ห่างกันอย่างน้อย 15 ปี ในคลัง MASTER • พบชาย ${men.size} คน หญิง ${women.size} คน กรุณาตรวจข้อมูลในคลังหรือเลือกแนวทั่วไป"
                            }
                        }
                        if(ChannelCatalog.allCategories[index].id=="older_man_younger_woman") {
                            val candidates=(0 until catalog.length()).map { catalog.getJSONObject(it) }
                            val men=candidates.filter { AutoCast.adultRomanceEligible(it) && it.optString("character_gender")=="man" && it.optInt("character_age") in 45..60 }
                            val women=candidates.filter { AutoCast.adultRomanceEligible(it) && it.optString("character_gender")=="woman" && it.optInt("character_age") in 25..35 }
                            require(men.any { man -> women.any { woman -> man.optInt("character_age")-woman.optInt("character_age")>=15 } }) {
                                "แนวนี้ต้องมี MASTER ผู้ชายอายุ 45–60 ปี และผู้หญิงอายุ 25–35 ปี โดยผู้ชายอายุมากกว่าอย่างน้อย 15 ปี กรุณาตรวจคลังตัวละคร"
                            }
                        }
                        val confirmedCast = AutoCast.confirmedKotlinCast(
                            catalog, selectedActors.toSet(), JSONObject(suggestedRoles.toMap()), storyPremise, categories[index])
                        val storyProviders=StoryProvider.eligible(this@StudioActivity).filter { it.hasKey(this@StudioActivity) }
                        require(storyProviders.isNotEmpty()) { "$creativeMode ต้องมี API ที่อนุญาตและตั้งค่าแล้ว • เก็บข้อมูลร่างไว้ กรุณาตั้งค่า API ก่อนสร้างบท" }
                        val folder=File(base,UUID.randomUUID().toString()).apply { mkdirs() }
                        if (ChannelCatalog.allCategories[index].id == "pia_products") {
                            ProductAssist.confirmedProduct(this@StudioActivity, premise.text.toString())?.let { product ->
                                GeminiStoryFiles.write(File(folder, "product_info.json"), product)
                            }
                        }
                        for(n in 0 until catalog.length()) {
                            val row=catalog.getJSONObject(n); val target=File(folder,"master_candidates/"+row.getString("file")); target.parentFile!!.mkdirs()
                            val original=castingSource(row); require(original.isFile && MasterLibrary.digest(original.readBytes())==row.getString("sha256")) { "ภาพ MASTER ของ ${row.optString("display_name")} สูญหายหรือเปลี่ยนไป" }
                            val outfitImage=if(row.getString("id")==presenterId && presenterOutfit.selectedItemPosition>0) presenterOutfitFile(presenterId,presenterOutfit.selectedItemPosition) else null
                            PiaReferencePolicy.capture(original,outfitImage,target,File(folder,"presenter_outfit_reference.image"))
                        }
                        val count=if(format=="short") 1 else when(episodes.selectedItemPosition) { 0 -> 1; 1 -> 0; else -> episodes.selectedItemPosition+1 }
                        val reviewedPropRecords=JSONArray().apply { selectedProps.forEach { (id,owner) ->
                            val n=propCatalog.indices.first { propId(it)==id }
                            put(JSONObject().put("prop_id",id).put("name",propCatalog[n]).put("owner_library_id",owner))
                        } }
                        GeminiStoryFiles.write(File(folder,"gemini_job/spec.json"),ClipPlan.apply(JSONObject(),format,seconds).apply {
                            put("kotlin_story",false)
                            put("auto_pipeline",true)
                            put("intelligent_hybrid",true)
                            put(CreativeMode.KEY,creativeMode)
                            put("provider",storyProviders.first().id)
                            storyProviders.forEach { provider -> put("${provider.id}_model",provider.model(this@StudioActivity)) }
                        }.put("local_verified_facts",premise.text.toString()).put("category",categories[index]).put("channel",chosenChannel).put("presenter_library_id",presenterId)
                            .put("secondary_genre",secondaryGenre.selectedId).put("pia_face_lock",chosenChannel=="นายเปีย บ้านคลองขุด" && piaFaceLock.isChecked).put("casting_mode",if(castUseAi) "ai_kotlin" else "kotlin").put("confirmed_kotlin_cast",confirmedCast).put("required_cast_ids",JSONArray(selectedActors.toList())).put("selected_prop_masters",reviewedPropRecords).put("presenter_outfit",if(chosenChannel=="นายเปีย บ้านคลองขุด" && presenterOutfit.selectedItemPosition>0) presenterOutfits[presenterOutfit.selectedItemPosition] else "").put("content_profile",if(autoDirector) AutoDirectorContent.profile else "").put("autodirector_version",if(autoDirector) AutoDirectorContent.version else 0).put("story_clock_version",1).put("performance_version",1).put("audio_version",1).put("command_version",1).put("outline_review_required",false).put("combined_outline_version",1).put("creative_seed",UUID.randomUUID().toString()).put("auto_cast",true).put("casting_version",3).put("story_cast_policy",if(fictionalProduction) 1 else 0).put("recent_casts",AutoCast.recentCasts(base,folder)).put("master_catalog",catalog).put("supporting_characters",JSONArray()).put("lead_references",JSONObject()).put("story_situation",selectedStoryTopic).put("premise",storyPremise).put("episodes",count))
                        require(prefs.edit().putString("pending_kotlin_project",folder.name).putString("pending_kotlin_draft",draftKey).putLong("pending_kotlin_started",System.currentTimeMillis()).putBoolean("casting_api_assist_"+folder.name,castUseAi).commit()) { "บันทึกงานใหม่ไม่สำเร็จ" }
                        if(!startGeminiJob(folder)) {
                            prefs.edit().remove("pending_kotlin_project").remove("pending_kotlin_draft").remove("pending_kotlin_started").commit()
                            error("เริ่มบริการสร้างบทไม่ได้ • เก็บข้อมูลร่างไว้แล้ว")
                        }
                        createDialog.dismiss()
                        showPendingStoryProgress()
                    }.onFailure { workflow.retry(); readyToCreate=false; autoRunning=false; refreshStepLock(); showMenuNotice(it.message ?: "เริ่มงานไม่ได้",null); android.util.Log.e("StoryWorkflow","Create failed",it) }
                }
            onDialog?.invoke(createDialog)
        }
            if(directCategory!=null) {
                val directDraft=runCatching { JSONObject(prefs.getString("story_workflow_draft_"+autoDirector,"{}").orEmpty()) }.getOrDefault(JSONObject())
                val directSeconds=directDraft.optInt("seconds",30)
                openPlan("short",if(directDraft.optInt("category",-1)==index && directDraft.optString("topic")==selectedStoryTopic && directDraft.optString("format")=="short" && directSeconds>0) directSeconds else 30)
                return@configure
            }
            val resume=runCatching { JSONObject(prefs.getString("story_workflow_draft_"+autoDirector,"{}").orEmpty()) }.getOrDefault(JSONObject())
            if(resume.optString("channel")==chosenChannel && resume.optInt("category",-1)==index && resume.optString("topic")==selectedStoryTopic && resume.optInt("seconds")>0 && resume.optString("format")=="long") openPlan(resume.getString("format"),resume.getInt("seconds")) else chooseClip(openPlan)
        }
        if(directCategory!=null) configure(directCategory) else chooseStoryChannel { channel -> chosenChannel=channel; chooseChannelTopic(channel,configure) }
    }
    private fun flowPlanningShare() {
        chooseStoryChannel { channel ->
        if(channel=="นายเปีย บ้านคลองขุด") { notice("ช่องนี้ต้องเลือก MASTER ผู้ดำเนินเรื่องผ่านเมนูสร้างบทในแอป"); return@chooseStoryChannel }
        chooseChannelTopic(channel) { index ->
            chooseClip { format, seconds ->
            val premise=EditText(this).apply { hint="แนวคิดเรื่อง (เว้นว่างให้คิดใหม่)" }
            fun prepare(): String {
                val code=FlowProductionPack.masterCommand(categories[index],channel)+"\n"+ChannelCatalog.direction(categories[index])+"\n"+(if(format=="short") ChannelCatalog.shortDirection(categories[index],ClipPlan.scenes(seconds)) else ChannelCatalog.longDirection)+"\n"+ChannelCatalog.storyConsistency+"\nUSER DURATION OVERRIDE: ${if(format=="short") "One standalone episode only; beginning, middle and ending within this one clip. " else ""}${ClipPlan.scenes(seconds)} scenes per EP, 8 seconds each, ${ClipPlan.time(ClipPlan.scenes(seconds)*8)} content per EP. Supersedes default 24 scenes and 180-second minimum above. Set clip_plan_version=1, clip_format=$format, target_seconds=$seconds, scenes_per_episode=${ClipPlan.scenes(seconds)} in story.json.\nแนวย่อย: "+selectedStoryTopic+"\nแนวคิด: "+premise.text.toString().ifBlank { "คิดเรื่องใหม่อัตโนมัติ" }
                File(project,"flow_story_command.txt").writeText(code)
                render()
                return code
            }
            AlertDialog.Builder(this).setTitle("ส่งข้อมูลให้ AI วางบท")
                .setMessage("แอปแนบคำสั่งและ MASTER 3 ภาพให้เอง เลือกแอป AI ที่รับไฟล์ แล้วตรวจไฟล์แนบและกดส่งในแอปนั้น ผลลัพธ์ที่ต้องรับกลับ: story.json / ZIP บท เพื่อนำเข้าขั้นตอน 2 • ยังไม่ใช่การเรียก API อัตโนมัติ")
                .setView(premise).setPositiveButton("ส่งคำสั่ง + MASTER") { _,_ -> sendStoryPackage(prepare()) }
                .setNeutralButton("ดูคำสั่งก่อน") { _,_ -> showFlowCode("คำสั่งวางบท",prepare(),"FLOW_STORY_COMMAND.txt") }
                .setNegativeButton("ยกเลิก",null).showNavigationDirector()
        }
    }
    }
    }
    private fun flowTestMenu() {
        val ids=FlowProductionPack.names.keys.toList(); val checked=BooleanArray(ids.size)
        val grid=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(12),dp(8),dp(12),dp(8)) }
        var row: LinearLayout?=null
        ids.forEachIndexed { i,id ->
            if(i%2==0) { row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }; grid.addView(row) }
            val file=File(filesDir,"character_masters/$id.master")
            val card=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(4),dp(6),dp(4),dp(6)); layoutParams=LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f) }
            row?.addView(card)
            if(file.isFile) card.addView(ImageView(this).apply { setImageBitmap(castingThumbnail(file)); adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(140)); contentDescription=FlowProductionPack.names.getValue(id); setOnClickListener { fullImage(file,FlowProductionPack.names.getValue(id)) } })
            card.addView(android.widget.CheckBox(this).apply { text=FlowProductionPack.names.getValue(id)+(if(file.isFile) "" else "\nไม่พบ MASTER"); isEnabled=file.isFile; setOnCheckedChangeListener { _,value -> checked[i]=value } })
        }
        val dialog=AlertDialog.Builder(this).setTitle("เลือกตัวละครทดสอบวิดีโอ")
            .setView(ScrollView(this).apply { addView(grid) })
            .setPositiveButton("ตั้งค่าฉาก",null).setNegativeButton("ยกเลิก",null).createNavigationDirector()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val selected=ids.filterIndexed { i,_ -> checked[i] }
            if(selected.isEmpty()) Toast.makeText(this,"เลือกอย่างน้อย 1 คน",Toast.LENGTH_SHORT).show()
            else { dialog.dismiss(); flowTestSetup(selected) }
        } }; dialog.show()
    }
    private fun flowTestSetup(ids: List<String>) {
        val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(8),dp(16),dp(8)) }
        panel.addView(TextView(this).apply { text="แนบภาพตัวละครที่เลือกตามรหัสอ้างอิงด้านบนคำสั่ง ไม่ต้องเปลี่ยนชื่อไฟล์หรือกรอกนามสกุล" })
        val activity=Spinner(this).apply { adapter=ArrayAdapter(this@StudioActivity,android.R.layout.simple_spinner_dropdown_item,listOf("ลำลอง / อยู่บ้าน","ประชุม / ทำงาน","ชุดนอน")) }
        panel.addView(activity)
        val location=EditText(this).apply { hint="สถานที่และเวลา"; setText("ห้องนั่งเล่นตอนบ่าย แสงธรรมชาติ"); panel.addView(this) }
        val action=EditText(this).apply { hint="ท่าทาง / การกระทำ"; setText("ยืนข้างโต๊ะ ถือแก้วน้ำอย่างผ่อนคลาย"); panel.addView(this) }
        val outfit=EditText(this).apply { hint="ชุดที่ต้องการ (ว่าง = เลือกตามกิจกรรม)"; panel.addView(this) }
        AlertDialog.Builder(this).setTitle("ทดสอบสร้างวิดีโอ • ${ids.joinToString { FlowProductionPack.names.getValue(it) }}")
            .setView(ScrollView(this).apply { addView(panel) }).setPositiveButton("สร้างคำสั่ง") { _,_ ->
                val files=ids.associateWith { id -> File(filesDir,"character_masters/$id.master") }
                runCatching {
                    require(files.values.all { it.isFile && it.length()>0 }) { "ขาดภาพ MASTER ของตัวละครที่เลือก" }
                    FlowTestPrompt.build(ids,listOf("home","meeting","sleep")[activity.selectedItemPosition],location.text.toString(),action.text.toString(),outfit.text.toString()) }
                    .onSuccess { code ->
                        showFlowCode("คำสั่งทดสอบสร้างวิดีโอ • แนบ MASTER ที่เลือก",code,"FLOW_VIDEO_TEST_${ids.joinToString("_")}.txt")
                    }
                    .onFailure { notice(it.message ?: "ตรวจข้อมูลทดสอบ") }
            }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private fun flowSceneMenu(s: JSONObject) {
        if(plan?.optString("aspect_ratio","16:9")!="9:16") { landscapeCopyMenu(); return }
        choiceMenu("${key(s)} • ${if(sceneFrameApproved(s)) "ภาพผ่านแล้ว" else "รอตรวจภาพ"}",listOf("สร้างคำสั่งภาพจาก MASTER","เปิดคำสั่งวิดีโอจากภาพที่ผ่าน","แก้บท / ชุด / สถานที่","นำเข้าภาพฉากจากเครื่อง","นำเข้าคลิป MP4","ตรวจภาพเทียบ MASTER และยืนยัน","ดูคลิป","เวอร์ชันไฟล์","เกลาบทพูดฉากนี้ • ตรวจยืนยันก่อนบันทึก","🎬 เตรียมภาพและส่งไป Flow")) { i -> when(i) {
            0 -> if(plan?.optString("content_profile")==AutoDirectorContent.profile) {
                val issues=AutoDirectorWardrobe.issues(AutoDirectorWardrobe.shots(plan!!))
                if(issues.isNotEmpty()) notice(issues.take(12).joinToString("\n")) else showFlowCode("คำสั่งสร้างภาพ • Gemini",AutoDirectorContent.sceneImage(plan!!,s),"AD_${key(s)}_IMAGE_GEMINI.txt")
            }
                else showFlowCode("คำสั่งสร้างภาพ",FlowReferencePrompt.scene(s,s.optInt("ep",1),"image"),"${key(s)}_IMAGE.txt")
            1 -> reviewedVideoCommand(s)
            2 -> editScene(s)
            3 -> { mediaSlot=key(s); mediaKind="image"; mediaProject=project.name; sceneMediaPicker.launch(arrayOf("image/*")) }
            4 -> { mediaSlot=key(s); mediaKind="video"; mediaProject=project.name; sceneMediaPicker.launch(arrayOf("video/mp4")) }
            5 -> compareScene(s)
            6 -> playVideo(s)
            7 -> versionsMenu(s)
            8 -> polishSceneSpeech(s)
            9 -> {
                if(!sceneFrameApproved(s) || FlowScenePrompt.issues(flowSpec(s)).isNotEmpty()) { compareScene(s); return@choiceMenu }
                val code=flowCommand(s)
                flowBridgeMenu(key(s),image(s),flowEnhancedCommand(s,code)) { flowSceneMenu(s) }
            }
        } }
    }

    private fun polishSceneSpeech(scene: JSONObject) {
        val turns=ProductionCommandCheck.dialogueTurns(scene)
        val multi=turns.isNotEmpty()
        val field=if(scene.optString("dialogue").trim().let { it.isNotBlank() && it !in listOf("ไม่มี","none") }) "dialogue" else "narration"
        val original=if(multi) turns.joinToString("\n") { it.text } else scene.optString(field).trim()
        if(original.isBlank() || original in listOf("ไม่มี","none","ไม่มีเสียงบรรยาย")) return notice("ฉากนี้ไม่มีบทพูดหรือบรรยายให้เกลา")
        val provider=StoryProvider.eligible(this).firstOrNull { it.hasKey(this) }
            ?: return notice("ตั้งค่า API เขียนบทก่อนใช้ระบบเกลาบทพูด")
        val snapshot=scene.toString()
        val projectId=project.name
        val sceneContext=JSONObject().put("action",scene.optString("action").take(320)).put("speaker",scene.optString("speaker")).put("location",scene.optString("location").take(120)).put("speech",original).put("dialogue_turns",scene.optJSONArray("dialogue_turns") ?: JSONArray())
        val back = takeMenuBack()
        val progress = AlertDialog.Builder(this).setMessage("กำลังเกลาบทพูด • บทเดิมยังไม่เปลี่ยน")
            .setNegativeButton("ย้อนกลับ", null).showNavigationDirector(back)
        val stopped = java.util.concurrent.atomic.AtomicBoolean(false)
        val active = java.util.concurrent.atomic.AtomicReference<StoryTextClient?>(null)
        progress.setOnDismissListener { stopped.set(true); active.get()?.cancel() }
        Thread {
            val schema=JSONObject().put("type","object").put("properties",JSONObject().put("text",JSONObject().put("type","string"))).put("required",JSONArray().put("text"))
            val prompt="""Suggest a natural Thai ${if(field=="dialogue") "dialogue line" else "narration"} for an eight-second scene based only on the supplied scene. Polish the original wording while preserving its meaning and speaker; do not add facts, characters, plot events or stage directions. Keep it naturally speakable without rushing. Return JSON with a single text field. The user must review it before saving. ${if(multi) "Return text containing exactly one line per original turn, in the same order, without speaker labels. Never merge or split turns." else ""} Scene: $sceneContext"""
            val proposal=SceneSpeechPolish.request {
                val client=StoryClientFactory.create(provider,provider.key(this),provider.model(this),
                    { stopped.get() },automaticRetry=false,context=this@StudioActivity)
                active.set(client)
                if(stopped.get()) throw java.util.concurrent.CancellationException()
                client.generate(prompt,schema).optString("text").trim()
            }
            runOnUiThread {
                if (!progress.isShowing || stopped.get() || isFinishing || isDestroyed) return@runOnUiThread
                active.set(null)
                progress.dismiss()
                if(proposal==null) { showMenuNotice("ไม่สามารถขอข้อเสนอบทได้ กรุณาตรวจ API แล้วลองใหม่", back); return@runOnUiThread }
                if(project.name!=projectId || scene.toString()!=snapshot || plan?.let { current -> rows(current).none { it===scene } } != false) { notice("ซีนเปลี่ยนระหว่างขอข้อเสนอ กรุณาเปิดใหม่"); return@runOnUiThread }
                showSpeechProposal(scene, field, original, proposal, projectId, snapshot, back)
            }
        }.apply { name="director-dialogue-suggestion"; start() }
    }

    private fun showSpeechProposal(scene: JSONObject, field: String, original: String, proposal: String,
        projectId: String, snapshot: String, back: (() -> Unit)?) {
        val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(12),dp(16),dp(12)) }
        panel.addView(TextView(this).apply { text="บทเดิม:\n${if(ProductionCommandCheck.dialogueTurns(scene).isNotEmpty()) ProductionCommandCheck.dialogueTurns(scene).joinToString("\n") { "${it.speaker}: ${it.text}" } else original}\n\nตรวจความหมาย เหตุการณ์ และทดลองอ่านให้เหมาะกับ 8 วินาที ก่อนยืนยัน" })
        panel.isFocusableInTouchMode=true
        panel.descendantFocusability=android.view.ViewGroup.FOCUS_BEFORE_DESCENDANTS
        val edit=EditText(this).apply { setText(proposal); minLines=3; panel.addView(this) }
        edit.showSoftInputOnFocus=false
        panel.requestFocus()
        var confirmed=false
        var restored=false
        fun restoreParent() {
            if(!confirmed && !restored) { restored=true; back?.invoke() }
        }
        val dialog=AlertDialog.Builder(this)
            .setTitle("ตรวจข้อเสนอบท • ${key(scene)}")
            .setView(ScrollView(this).apply { addView(panel) })
            .setPositiveButton("ยืนยันและบันทึก",null)
            .setNegativeButton(if(back==null) "ใช้บทเดิม" else "◀ ย้อนกลับ",null)
            .create()
        dialog.setOnCancelListener {
            // Explicit cancel and system Back share the same idempotent restoration.
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (!isFinishing && !isDestroyed) restoreParent()
            }
        }
        dialog.setOnDismissListener {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (!isFinishing && !isDestroyed) restoreParent()
            }
        }
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        dialog.show()
        installDialogBackKey(dialog)
        dialog.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        edit.clearFocus()
        panel.requestFocus()
        edit.setOnTouchListener { _, _ ->
            dialog.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
            edit.showSoftInputOnFocus=true
            false
        }
        dialog.getButton(-2).setOnClickListener { dialog.cancel() }
        dialog.getButton(-1).setOnClickListener {
            val value=edit.text.toString().trim()
            if(value.isBlank()) { notice("กรุณาระบุบทหรือเลือกใช้บทเดิม"); return@setOnClickListener }
            if(project.name!=projectId || scene.toString()!=snapshot || plan?.let { current -> rows(current).none { it===scene } } != false) { dialog.dismiss(); notice("ซีนเปลี่ยนแล้ว กรุณาขอข้อเสนอใหม่"); return@setOnClickListener }
            val saved=runCatching { SceneSpeechPolish.confirm(scene,field,value) { saveStory() } }
            if(saved.isFailure) {
                notice(saved.exceptionOrNull()?.message ?: "บันทึกข้อเสนอไม่ได้ • ใช้บทเดิม")
                return@setOnClickListener
            }
            confirmed=true; dialog.dismiss(); render()
            notice("บันทึกบทที่ยืนยันแล้ว • โปรดตรวจภาพและคำสั่ง Flow อีกครั้ง")
        }
    }

    private fun planning() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(10))
            background = backdrop(navy, Color.rgb(27,24,57))
        }
        panel.addView(TextView(this).apply {
            text = "🎬 เลือกช่องสร้างหนัง"; textSize = DirectorUiMetrics.SECTION
            setTextColor(gold); setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(14))
        })
        val dialog = AlertDialog.Builder(this).setIcon(R.drawable.studio_movie).setView(panel).create()
        fun option(mainChannel: Boolean, title: String, colors: IntArray, action: () -> Unit) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = backdrop(colors[0], colors[1], Color.argb(150,255,255,255))
                clipToOutline = true; elevation = dp(5).toFloat()
                layoutParams = LinearLayout.LayoutParams(-1,-2).apply { bottomMargin = dp(14) }
                isClickable = true; isFocusable = true
                contentDescription = title.replace("\n", " ")
                setOnClickListener { dialog.dismiss(); action() }
            }
            card.addView(ImageView(this).apply {
                setImageResource(R.drawable.studio_movie)
                adjustViewBounds = true
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(-1, -2)
                contentDescription = "สตูดิโอ • เพิ่มตัวละครใหม่ของคุณ"
            })
            card.addView(TextView(this).apply {
                text = title; textSize = DirectorUiMetrics.PRIMARY; setTextColor(navy)
                setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER
                setPadding(dp(10), dp(12), dp(10), dp(14))
                layoutParams = LinearLayout.LayoutParams(-1,-2)
                setSingleLine(false); maxLines = 2
                setAutoSizeTextTypeUniformWithConfiguration(14, 18, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            })
            panel.addView(card)
        }
        panel.addView(Button(this).apply {
            text = "🎭 ตรวจ / เปลี่ยน MASTER ก่อนสร้างเรื่อง"; isAllCaps = false
            setOnClickListener { dialog.dismiss(); characterMasters() }
        })
        panel.addView(TextView(this).apply {
            text = "ตรวจภาพต้นฉบับก่อนส่ง • เลือกช่องด้านล่างเมื่อพร้อม"; textSize = DirectorUiMetrics.STATUS
            setTextColor(ice); setPadding(0,dp(6),0,dp(10))
        })
        option(true, "🎬 ร้อยฉาก\nซีรีส์สั้นหลากชีวิต", intArrayOf(Color.rgb(255,204,86), Color.rgb(255,174,38))) {
            chooseGenre(originalChannel, "original")
        }
        option(false, "🎬 ระบบกำกับละครอัจฉริยะ\nสร้างละครครบทุกแนว", intArrayOf(Color.rgb(73,218,242), Color.rgb(32,169,228))) {
            chooseGenre(prefs.getString("other_channel", "")?.takeIf { it.isNotBlank() } ?: smartDirector, "new")
        }
        panel.addView(TextView(this).apply {
            text = "ยกเลิก"; textSize = DirectorUiMetrics.DESCRIPTION; setTextColor(muted)
            gravity = Gravity.CENTER; minHeight = dp(48)
            setOnClickListener { dialog.dismiss() }
        })
        dialog.show()
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(resources.displayMetrics.widthPixels - dp(24), -2)
    }
    private fun chooseGenre(channel: String, mode: String) {
        if(mode=="original") { flowPlanning(); return }
        val choices = if (mode == "original") categories else otherGenres
        val labels = if (mode == "original") choices.mapIndexed { index, category -> "${menuIcon(index)} $category" } else genreLabels
        val title = if (mode == "original") "🎬 เลือกหมวดหมู่\n$channel" else "🎬 $smartDirector\nเลือกแนวละคร • 10 แนว"
        choiceMenu(title, labels) { index ->
            planningForCategory(choices[index],channel,mode)
        }
    }
    private fun planningForCategory(category: String, channel: String, mode: String) {
        val idea = EditText(this).apply { hint = "แนวคิดเรื่อง (เว้นว่างให้คิดอัตโนมัติ)" }
        AlertDialog.Builder(this).setIcon(R.drawable.studio_movie).setTitle(category).setMessage("สร้างเรื่องจนจบครบทุก EP\nเว้นแนวคิดว่างได้ ระบบจะคิดเรื่องในหมวดที่เลือก").setView(idea).setPositiveButton("ส่งคำสั่ง") { _, _ ->
            shareText("""วางบทหนัง/ละครให้ช่อง $channel จนจบครบทุก EP ตามแนวที่เลือก
แนวคิด: ${idea.text.toString().ifBlank { "คิดเรื่องใหม่อัตโนมัติ" }}
หมวดหมู่ที่ผู้ใช้เลือก: $category
ข้อมูลอ้างอิงตัวละครจาก MASTER ปัจจุบัน (ชุดให้กำหนดตามวันเวลาและกิจกรรม):
${if(mode=="original") listOf("gawin" to "กวิน","rinlada" to "รินรดา","mind" to "เมย์").joinToString("\n") { (id,name) -> val source=File(filesDir,"character_masters/$id.master"); "$name → ${masterExportName(source,false) ?: "ขาด MASTER"}${promptProfile(id,source).takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()}" } else "ออกแบบตัวละครใหม่แยกรายคน ไม่ใช้ใบหน้าของโปรไฟล์เดิม"}
ก่อนเริ่มสร้างภาพ ต้องแสดงข้อมูลโครงการในแชตให้ครบ ห้ามข้าม: ชื่อช่อง "$channel", ชื่อหมวด "$category", ชื่อเรื่องภาษาไทย, คำโปรยเรื่องสั้น 1–2 ประโยค, จำนวน EP ทั้งหมด, เหตุผลที่เลือกจำนวน EP หนึ่งประโยค และจำนวนซีนรวม
ตามด้วยตารางทุก EP: เลข EP | ชื่อตอนภาษาไทย | คำโปรยตอนสั้น | จำนวนซีน | เวลารวม (จำนวนซีน × 8 วินาที) ต้องระบุจำนวนจริง ไม่ใช้คำว่าแล้วแต่เนื้อหาแทนตัวเลข
ชื่อช่องและหมวดใช้ค่าจากแอปตรงตามนี้ ไม่เปลี่ยนชื่อช่องเอง ตั้งชื่อเรื่องและชื่อทุก EP ใหม่ให้เข้ากับเนื้อหา ${if (mode == "original") "รูปแบบร้อยฉาก ซีรีส์สั้นหลากชีวิต มีจุดเปิดเรื่อง ปมและจุดจบชัดเจนแต่ละ EP พร้อมเส้นเรื่องต่อเนื่อง" else "รูปแบบหนัง/ละครหลายแนว ให้โทนเรื่อง จังหวะ ความสัมพันธ์ และบทสรุปตรงกับแนวที่เลือก ถ้าเรื่องจบในตอนเดียวใช้ 1 EP ถ้าต้องต่อเนื่องแบ่งหลาย EP อย่างมีเหตุผล"}
วางบทครบทุก EP ก่อนสร้างภาพ เก็บข้อมูลสรุปเดียวกันใน story.json และตรวจตัวเลขให้ตรงกับจำนวนสมาชิก episodes และ scenes จริง ห้ามส่ง JSON ตัวอย่างที่มีแค่ฉากเดียวแทนบทเต็ม
ตั้งชื่อเรื่องเป็นภาษาไทยเท่านั้น ใส่ชื่อภาษาไทยในค่า title ของ story.json และตั้งชื่อไฟล์ ZIP เป็นชื่อเรื่องภาษาไทย.zip ห้ามใช้ชื่อหมวดภาษาอังกฤษเป็นชื่อเรื่องหรือชื่อ ZIP
สร้างชื่อเรื่องและพล็อตให้ตรงหมวดนี้ ใช้ค่า category ใน story.json เป็น "$category" ตรงทุกตัวอักษร
เกณฑ์ Auto EP: ห้ามใช้ 3 EP เป็นค่าเริ่มต้นซ้ำโดยไม่มีเหตุผล เรื่องสั้นปมเดียวใช้ 1–2 EP เรื่องระดับกลางมีจุดพลิกใช้ 3–4 EP เรื่องซับซ้อนหลายความสัมพันธ์หรือหลายปมใช้ 5–6 EP เลือกเท่าที่จำเป็นเพื่อเล่าจบ ไม่ยืดเรื่อง และอธิบายเหตุผลหนึ่งประโยคก่อนตาราง หากค่าตั้งต้นผู้ใช้กำหนดตัวเลข EP ให้ใช้ตัวเลขนั้นแทนเกณฑ์ Auto บันทึกเหตุผลเดียวกันใน story.json ด้วยฟิลด์ episode_reason
ประเมินจำนวน EP และฉากตามเนื้อหาเอง สำหรับ Flow / Veo 3.1 Lite ทุกฉาก 8 วินาที แนวตั้ง 9:16 Locked-off static camera ${if (mode == "original") "ตัวละครหลัก กวิน รินรดา เมย์ อ้างอิง MASTER ของแต่ละคนเพื่อรักษาเอกลักษณ์ ใบหน้า ทรงผม ช่วงวัย และบุคลิกตรงรายคน" else "สร้างชื่อ ใบหน้า และทรงผมใหม่สำหรับตัวละครของเรื่องนี้ ก่อนสร้างแต่ละ CHARACTER MASTER ให้เลือก GAWIN_MASTER, RINLADA_MASTER หรือ MIND_MASTER หนึ่งภาพเป็น design_reference ด้านสไตล์ภาพ ความสมจริง และการจัดเฟรม กระจายการเลือกให้เหมาะกับตัวละครใหม่ บันทึกชื่อ design_reference ไว้ใน bible แล้วสร้าง CHARACTER_01.png, CHARACTER_02.png ตามจำนวนที่ต้องใช้ ใช้ CHARACTER MASTER ใหม่เดิมอย่างต่อเนื่องทุกฉาก"}\n${storyVisualGuide(mode)}\nใช้วิธีเดียวกับการทดสอบสร้างภาพ: MASTER รายคนเป็นต้นฉบับของตัวละคร ชุด สถานที่และการกระทำเป็นข้อมูลใหม่ตามบท เขียน image_prompt พร้อมใช้ของแต่ละฉากอย่างกระชับ: ตัวละครและ MASTER รายคน → ชุดรายคน → สถานที่และสิ่งของ → การกระทำ → สีหน้าและสายตา ระบุชนิด สี และทรงชุดให้เหมาะกับบทบาท รวมทั้งสถานที่จริงในแต่ละฉากเพื่อสร้างซ้ำได้ ชุดเปลี่ยนตามวันหรือเหตุการณ์ และคงเดิมในเหตุการณ์ต่อเนื่อง ใช้คำสั่งสั้นแบบ ตัวละครอ้างอิง → ชุด → สถานที่ → การกระทำ → รูปแบบภาพ ระบุลักษณะใบหน้า ผมและเครื่องประดับเฉพาะที่เห็นจาก MASTER ไม่แต่งรายละเอียดที่ไม่ทราบ ไม่อ้างว่าล็อกความเหมือนเป็นเปอร์เซ็นต์ เลือกระยะภาพและแสงตามกิจกรรม ไม่กำหนดเอวขึ้นไปทุกฉาก ใช้คำอธิบายเชิงบวกสั้น ๆ เหตุการณ์ทุกฉากมาจากบทของเรื่องนี้ จบปมครบทุกเรื่อง ผู้พูดแต่ละฉากชัดเจน แยก speaker และ narration ผู้บรรยายชายเป็นเสียงนอกภาพ ตัวละครไม่ขยับปากตามเสียงบรรยาย
แผนความต่อเนื่องของตัวละคร: เก็บชื่อ → ไฟล์ MASTER ตายตัวใน bible: กวิน → GAWIN_MASTER, รินรดา → RINLADA_MASTER, เมย์ → MIND_MASTER ใช้นามสกุล .png/.jpg/.webp ตามไฟล์ภาพที่แนบ โดยชื่อฐานจับคู่ตรงคน สำหรับช่องตัวละครใหม่ใช้ชื่อใหม่ → CHARACTER_01.png ตามที่สร้าง แต่ละฉากมี characters เฉพาะคนที่ปรากฏ พร้อม name, master, outfit ระบุ location และ continuity_group เหตุการณ์เดียวกันใช้รหัสกลุ่มเดียวกัน ชุดและรายละเอียดสถานที่เหมือนเดิม เมื่อเปลี่ยนวันหรือเหตุการณ์จึงเปลี่ยนกลุ่ม
ระบบตัวละครกับชุด: MASTER ใช้ใบหน้า ผม สีผิวและรูปร่างรายคน เสื้อผ้าใน MASTER เป็นเพียงชุดในภาพอ้างอิง ทุกฉากต้องมี story_day, story_time (HH:mm แบบ 24 ชั่วโมง), activity และ wardrobe_event ระบุ flashback=true เฉพาะฉากย้อนอดีต และ character_state / character_end_state รายตัวละครตามบท เช่น เสื้อเปียก บาดแผล หรือสิ่งของที่ถืออยู่ คงสถานะจนกว่ามีเหตุการณ์เปลี่ยนแปลง ห้ามแต่งข้อมูลเพิ่ม เมื่อประชุมให้ใช้ชุดประชุม กลับบ้านเปลี่ยนชุดอยู่บ้าน เข้านอนเปลี่ยนชุดนอน เปลี่ยนวันให้เลือกชุดใหม่ตามบท (ยกเว้นชุดทำงานที่ต้องเหมือนเดิม) เหตุการณ์ต่อเนื่องในวันเดียวกันและกิจกรรมเดียวกันให้คงชุดเดิม เปลี่ยนวันหรือเปลี่ยนกิจกรรมให้ขึ้น wardrobe_event ใหม่ กำหนด outfit รายคนและ wardrobe_change=true เมื่อเปลี่ยนชุดจริง ชุดที่ผู้ใช้ระบุมีลำดับสูงสุด แยกเสียงผู้พูดออกจากรูปร่างและเสื้อผ้า
การต่อฉาก: ระบุ start_state และ end_state ทุกฉาก ให้สถานะต้นฉากต่อจากท้ายฉากก่อน รวมผู้ถือและตำแหน่งอุปกรณ์ การเข้าออกของตัวละคร วันเวลาและสถานที่ ห้ามย้ายซอง เอกสาร หรือคนโดยไม่มีจังหวะส่งต่อ ข้าม EP ต่อเหตุการณ์เดิมให้ใช้สถานะเดิม ปิดคำถามที่เปิดไว้ เช่น เหตุผลการโอนเงิน ก่อนจบเรื่อง
การกำหนดคนพูด: characters ทุกคนต้องมี visual_description (ทรงผมและลักษณะเด่น) และ screen_position ตามองค์ประกอบภาพที่วางแผน ชื่ออย่างเดียวไม่พอ หลังเห็นภาพจริงต้องตรวจตำแหน่งอีกครั้ง ไม่เดาซ้ายขวา เขียน flow_prompt เป็น CHARACTER MAP ชื่อ + ลักษณะ + ชุด + ตำแหน่ง แล้วระบุผู้พูดเพียงหนึ่งคนกับบทพูดหนึ่งครั้ง ผู้ฟังทุกคนปิดปากและแสดงปฏิกิริยาเงียบ แยกฉากบทพูดจากเสียงบรรยาย ผู้บรรยายเป็นเสียงนอกภาพและไม่มีใครขยับปากตาม ระยะเวลาต้องพอกับบท หากยาวให้ย่อหรือแยกฉาก ไม่ให้แย่งกันพูด
คำสั่งภาพแต่ละฉากใช้ต้นแบบสั้น: สร้างภาพฉากละครจากไฟล์อ้างอิงที่แนบ คงใบหน้า ทรงผม สีผิว และสัดส่วนรูปร่างโดยรวมตาม MASTER ไม่เพิ่มหรือลดเอง ${ImagePromptPolicy.referenceAppeal} ใช้ชุดที่ระบุในฉาก วันและเหตุการณ์ต่อเนื่องใช้ชุดเดิม เปลี่ยนเมื่อวันเวลา กิจกรรม หรือบทกำหนด แนวตั้งตาม aspect_ratio แล้วเติมชื่อและ MASTER ตรงรายคน ชุด สถานที่ การกระทำ และความต่อเนื่องของฉาก ไม่เพิ่มรายการกำกับสรีระยาวซ้ำทุกฉาก ไม่สร้างภาพทดสอบเพิ่มเป็นขั้นบังคับ ผู้ใช้เลือกทดสอบรายคนได้เมื่อจำเป็น\nก่อนใช้เครื่องมือสร้างภาพแต่ละฉาก อ้างอิง MASTER ต้นฉบับตรงรายคนอีกครั้ง ใช้ภาพฉากก่อนหน้าในกลุ่มเดียวกันเป็นตัวช่วยเรื่องสถานที่และสิ่งของ ชุดยึดข้อมูลฉากปัจจุบันเป็นหลักและใช้ภาพก่อนหน้ารักษารายละเอียดเมื่อเป็นชุดเดียวกัน โดยใบหน้าและรูปร่างยึด MASTER เป็นหลัก ตรวจชื่อและชุดของแต่ละคนก่อนส่งสร้าง ไม่ใช้ภาพที่คลาดเคลื่อนแทน MASTER หากขาดต้นฉบับให้แจ้งก่อนสร้าง
ส่งไฟล์ story.json เป็น JSON ไม่มี markdown โครงสร้าง:
{"schema_version":3,"channel":${JSONObject.quote(channel)},"character_mode":"$mode","title":"ชื่อเรื่อง","category":${JSONObject.quote(category)},"tagline":"คำโปรยเรื่อง","episode_count":1,"scene_count":1,"bible":"ความสัมพันธ์และพล็อต","episodes":[{"ep":1,"title":"ชื่อตอนภาษาไทย","tagline":"คำโปรยตอน","scene_count":1,"scenes":[{"scene":1,"characters":[{"name":"ชื่อตัวละครที่อยู่ในฉาก","master":"ชื่อไฟล์ MASTER ตรงรายคน","outfit":"ชุดตามวันเวลาและกิจกรรม ระบุชนิดและสี","wardrobe_change":false,"character_state":"","character_end_state":"","accessories":"เครื่องประดับตามบท หรือว่างเมื่อไม่ใส่","visual_description":"ทรงผมและลักษณะเด่นจาก MASTER รายคน","screen_position":"ตำแหน่งที่วางแผนในภาพ ต้องยืนยันกับภาพจริงก่อนใช้ Flow"}],"story_day":"DAY01","flashback":false,"activity":"meeting / work / home / sleep / exercise / casual / formal","wardrobe_event":"DAY01_MEETING","story_time":"เวลาในเรื่อง","location":"สถานที่และสิ่งของหลัก","framing":"ระยะภาพที่เห็นกิจกรรมครบ เช่น ศีรษะถึงเข่าหรือเต็มตัวตามบท","lighting":"แสงตามเวลาและสถานที่","continuity_group":"DAY01_LOCATION01_EVENT01","start_state":"สถานะต่อจากท้ายฉากก่อน รวมตำแหน่งคนและสิ่งของ","end_state":"สถานะที่ส่งต่อฉากถัดไป","flow_action":"One visible action in English","action":"เหตุการณ์","dialogue":"บทพูดภาษาไทย","speaker":"ชื่อผู้พูดหรือว่างเมื่อไม่มีบทพูด","narration":"เสียงบรรยายชายหรือว่าง","image_prompt":"ตัวละครและ MASTER ตรงรายคน คงใบหน้า ผม สีผิวและรูปร่างตามภาพอ้างอิง; ชุดตามฉากปัจจุบันระบุชนิดและสี; สถานที่และสิ่งของ; การกระทำ สีหน้าและสายตาตามบท; ภาพละครไทยสมจริง 9:16 เห็นการกระทำครบ ไม่มีข้อความ","flow_prompt":"Flow / Veo 3.1 Lite: English prompt + Thai speech, 8 seconds, 9:16, locked-off static camera"}]}]}
การส่งชุดงานสุดท้าย: ส่ง story.json เป็นไฟล์แยก และส่งภาพฉากกับปกเป็น ZIP แยกราย EP ใช้ MASTER เป็นภาพอ้างอิงระหว่างสร้าง แต่ไม่ใส่ไฟล์ภาพ MASTER หรือโฟลเดอร์ MASTER/characters ลงใน ZIP คำสั่ง Flow รวมหนึ่งไฟล์ต่อ EP: EP01_FLOW.txt, EP02_FLOW.txt ตามจำนวนตอนจริง แต่ละไฟล์มีชื่อตอนและทุกซีนเรียงเลข แต่ละซีนแสดงเลขฉาก เหตุการณ์ บทพูด และคำสั่ง Flow แยกเป็นบล็อกสำหรับคัดลอกทีละซีน ไม่แยกเป็นไฟล์ Flow รายซีน คำสั่ง flow_prompt ใน story.json ยังต้องครบทุกซีนตามเดิม
ตัวเลข 1 ในตัวอย่างเป็นเพียงรูปแบบ ต้องแทนด้วยจำนวนจริงของบทเต็ม เพิ่ม EP และฉากเท่าที่เรื่องต้องใช้ เรียงเลขจาก 1 ไม่กำหนดจำนวนตายตัว หลังวางบททั้งเรื่อง ต้องส่ง story.json เป็นไฟล์ดาวน์โหลดแยกทันที ก่อนเริ่มสร้างภาพ ห้ามรอใส่ story.json ไว้ท้าย ZIP เท่านั้น จากนั้นใช้เครื่องมือสร้างภาพและแสดงภาพจริงในแชตแยกหนึ่งฉากหนึ่งไฟล์ตามลำดับครบทุก EP จนจบ ตั้งชื่อ EP01_SC001.png ตามเลข EP และฉาก ไม่ทำภาพรวมหลายฉาก ${if (mode == "original") "ใช้ MASTER ที่แนบให้ตรงรายคน" else "ใช้ CHARACTER MASTER ใหม่ที่สร้างสำหรับเรื่องนี้ตรงรายคน"} พร้อมคำสั่งสำหรับ Flow / Veo 3.1 Lite ทุกฉาก ผู้ใช้ต้องการบทและภาพพร้อมนำไปทำวิดีโอ
เพื่อป้องกันไฟล์ขนาดใหญ่ถูกตัด ให้ส่ง ZIP แยกหนึ่งไฟล์ต่อ EP ชื่อ EP01_IMAGES.zip, EP02_IMAGES.zip ตามจริง แต่ละ ZIP ใส่เฉพาะภาพฉากและปกของ EP นั้น หลังสร้าง ZIP แต่ละ EP ให้เปิดตรวจว่าอ่านได้ ตรวจจำนวนภาพฉากและปก แล้วรายงานจำนวนที่ตรวจจริง ห้ามแจ้งว่าครบจากแผนโดยไม่ตรวจไฟล์ ห้ามรวมภาพทุก EP เป็น ZIP ก้อนใหญ่ไฟล์เดียว
หลังสร้างฉากสุดท้ายของแต่ละ EP ให้สร้างปกแนวตั้งหนึ่งไฟล์ทันที: EP01_COVER_9x16.png ขนาด 9:16 เปลี่ยนเลขตาม EP จัดองค์ประกอบแต่ละสัดส่วนใหม่ ใช้ตัวละครจาก MASTER รายคน สื่อเหตุการณ์เด่นของตอนนั้น ข้อความภาษาไทย 3 บรรทัดจัดกึ่งกลางในพื้นที่กลางภาพ เว้นขอบซ้ายขวาอย่างน้อย 10% และขอบบนล่าง 20%: บรรทัด 1 ชื่อช่อง (เล็กกว่า), บรรทัด 2 ชื่อเรื่อง (ใหญ่ที่สุด), บรรทัด 3 EP 01 • ชื่อตอน (ขนาดรอง) ปรับขนาดอักษรให้ครบทั้งบรรทัด อ่านชัดบนมือถือ ไม่ทับใบหน้า ชื่อเรื่องและชื่อตอนต้องตรง story.json รวมปกไว้ใน ZIP ราย EP ที่ตรงกับเลขตอนด้วย""", lockCreation = true, includeMasters=false, referenceImages=listOf("gawin","rinlada","mind").map { id -> val file=File(filesDir,"character_masters/$id.master"); "${id.uppercase()}_MASTER" to file })
        }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private fun sceneCommands() {
        val p = plan ?: return notice("นำเข้าแผนเรื่องก่อนครับ")
        val scenes = rows(p)
        choiceMenu("🎬 เลือกฉากเพื่อส่งคำสั่งภาพ", scenes.map { "🎞️ " + key(it) }) { index ->
            val s = scenes[index]
            sendSceneImage(p,s)
        }
    }
    @Deprecated("Android legacy back callback")
    override fun onBackPressed() {
        if(importing) return
        val back=activeChoiceBack
        if(back!=null) back() else super.onBackPressed()
    }
    private fun displayName(uri: Uri): String = if (uri.scheme == "file") File(uri.path!!).name else contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null,null,null)?.use { if (it.moveToFirst()) it.getString(0) else "" } ?: ""
    private fun importOriginalReferences(pictures: List<Uri>, folder: File, story: JSONObject) {
        if(story.optString("character_mode","original")!="original") return
        FlowCast.definitions(story).forEach { person ->
            val id=FlowCast.id(person) ?: return@forEach
            val source=pictures.firstOrNull { displayName(it).substringBeforeLast('.').equals("${id.uppercase()}_MASTER",true) } ?: return@forEach
            val target=File(folder,"original_masters/$id.master"); target.parentFile!!.mkdirs()
            val temp=File(target.parentFile,target.name+".pending")
            try {
                contentResolver.openInputStream(source)!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
                require(masterExportName(temp,false)!=null) { "อ่านภาพอ้างอิงของ ${person.getString("name")} ไม่ได้" }
                check(temp.renameTo(target)) { "บันทึกภาพอ้างอิงไม่ได้" }
            } finally { temp.delete() }
        }
    }
    private fun importNewMasters(uris: List<Uri>, folder: File = project, story: JSONObject? = plan) {
        if (uris.isEmpty()) return
        require(story?.optString("character_mode") == "new") { "ภาพ CHARACTER ใช้กับช่องอื่นเท่านั้น" }
        val dir = File(folder, "masters").apply { mkdirs() }
        for (uri in uris) {
            val index = Regex("^CHARACTER_(\\d+)\\.", RegexOption.IGNORE_CASE).find(displayName(uri))!!.groupValues[1]
            val temporary = File(dir, "CHARACTER_$index.tmp")
            contentResolver.openInputStream(uri)!!.use { input -> temporary.outputStream().use { input.copyTo(it) } }
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(temporary.path, bounds)
            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "ไฟล์ MASTER ไม่ใช่ภาพ" }
            val target=File(dir,"CHARACTER_$index.png")
            if(target.exists()) archiveVersion(target,folder,"CHARACTER_$index","master")
            require(temporary.renameTo(target)) { "บันทึก MASTER ไม่สำเร็จ" }
        }
    }
    private fun importImages(uris: List<Uri>, confirmedOrder: Boolean = false) {
        if (importing) return notice("กำลังนำเข้าภาพ กรุณารอให้เสร็จก่อน")
        val activeStory = plan ?: return notice("กรุณาเปิดโครงการก่อนนำเข้าภาพ")
        val scenes = rows(activeStory)
        val assignments = linkedMapOf<Uri,JSONObject>()
        val unknown = mutableListOf<Uri>()
        for (uri in uris) {
            val match = StoryFiles.sceneNumber(displayName(uri))
            val found = match?.let { m -> scenes.find { it.getInt("ep") == m.first && it.getInt("scene") == m.second } }
            if (match != null && found == null) return notice("${displayName(uri)} ไม่ตรงกับฉากในเรื่องนี้ กรุณาเลือกภาพของเรื่องปัจจุบัน")
            if (found == null) unknown.add(uri) else assignments[uri] = found
        }
        if (assignments.values.map { key(it) }.distinct().size != assignments.size) return notice("มีไฟล์ชื่อฉากซ้ำในชุดที่เลือก กรุณาเลือกหนึ่งภาพต่อฉากครับ")
        val occupied = assignments.values.map { key(it) }.toSet()
        val available = scenes.filter { key(it) !in occupied && !image(it).exists() }
        if (unknown.size > available.size) {
            val named = uris.filter { StoryFiles.sceneNumber(displayName(it)) != null }
            val skipped = unknown.joinToString("\n") { displayName(it) }
            if (named.isEmpty()) return notice("ยังจับคู่ภาพไม่ได้ กรุณาใช้ชื่อ EP01_SC001.png หรือโฟลเดอร์ EP01/SC001.png\nไฟล์ที่ต้องตรวจ:\n$skipped")
            AlertDialog.Builder(this).setTitle("พบภาพอื่นในชุดงาน")
                .setMessage("นำเข้าภาพที่ตรงเลขฉากได้ ${named.size} ไฟล์ ส่วน ${unknown.size} ไฟล์ต่อไปนี้ยังจับคู่ไม่ได้ จะเว้นไว้เพื่อไม่ใส่ผิดฉาก:\n$skipped")
                .setPositiveButton("นำเข้าภาพที่จับคู่ได้") { _, _ -> importImages(named) }
                .setNegativeButton("ยกเลิก",null).showNavigationDirector()
            return
        }
        unknown.forEachIndexed { i, uri -> assignments[uri] = available[i] }
        if (unknown.isNotEmpty() && !confirmedOrder) {
            val list = uris.joinToString("\n") { "${displayName(it)} → ${key(assignments.getValue(it))}" }
            val content = TextView(this).apply { text = "บางภาพไม่มีเลขฉาก แอปเสนอเรียงตามลำดับไฟล์ที่เลือก กรุณาตรวจให้ตรงก่อนนำเข้า\n\n$list"; setPadding(dp(16),dp(12),dp(16),dp(12)) }
            AlertDialog.Builder(this).setIcon(R.drawable.studio_movie).setTitle("ตรวจลำดับภาพครั้งเดียว").setView(ScrollView(this).apply { addView(content) }).setPositiveButton("ลำดับถูกต้อง") { _,_ -> importImages(uris,true) }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
            return
        }
        val importFolder = project
        val importStory = activeStory
        val importProjectId = importFolder.name
        importing = true
        val remaining = uris.toMutableList()
        var savedCount=0; var skippedCount=0
        val failures=mutableListOf<String>()
        val importPanel=progressPanel()
        val importText=progressLine(importPanel,DirectorUiMetrics.DESCRIPTION)
        val importBar=RainbowStoryProgress(this).also { importPanel.addView(it,LinearLayout.LayoutParams(-1,dp(14))) }
        val progressDialog=AlertDialog.Builder(this).setTitle("นำเข้าภาพ • ชุดละ 5 ภาพ").setView(ScrollView(this).apply { addView(importPanel) }).setCancelable(false).showDirector()
        fun next() {
            if (remaining.isEmpty()) {
                importing = false; pendingRecovery.deleteRecursively(); render()
                progressDialog.dismiss()
                if (failures.isEmpty() && savedCount > 0) {
                    notice("นำเข้าภาพสำเร็จ $savedCount ภาพ • ข้าม $skippedCount • เปิดคิวอีกครั้งเพื่อตรวจสถานะ")
                } else {
                    showImportReceipt("ครั้งนี้ • บันทึกภาพ $savedCount • ข้าม $skippedCount • ล้มเหลว ${failures.size}" + if(failures.isEmpty()) "" else "\n"+failures.joinToString("\n"))
                }
                return
            }
            val processed = uris.size - remaining.size
            val percent=(savedCount*100/uris.size).coerceIn(0,99)
            importBar.show(percent,true,if(failures.isEmpty()) cyan else gold)
            importText.text="บันทึกสำเร็จ $savedCount/${uris.size} ภาพ • $percent%\nชุด ${processed/5+1}/${(uris.size+4)/5} • ภาพ ${processed+1}/${uris.size}\nข้าม $skippedCount • ผิดพลาด ${failures.size}"
            val uri = remaining.removeAt(0)
            val name = displayName(uri)
            val match = StoryFiles.sceneNumber(name)
            val found = match?.let { m -> scenes.find { it.getInt("ep") == m.first && it.getInt("scene") == m.second } }
            fun save(s: JSONObject) {
                Thread {
                    try {
                        val target = File(importFolder,"images/${key(s)}.img"); target.parentFile!!.mkdirs()
                        val tmp = File(target.parentFile,"${target.name}.tmp")
                        contentResolver.openInputStream(uri)!!.use { src -> tmp.outputStream().use { src.copyTo(it) } }
                        require(tmp.length() > 0) { "ไฟล์ภาพว่าง" }
                        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        android.graphics.BitmapFactory.decodeFile(tmp.path,bounds)
                        require(bounds.outWidth > 0) { "อ่านภาพไม่ได้" }
                        check(!target.exists()) { "ฉากนี้มีภาพแล้ว • ไม่เขียนทับ" }
                        check(tmp.renameTo(target)) { "บันทึกภาพไม่ได้" }
                        // Record completion only after a durable image save.
                        val episodeNumber = s.getInt("ep")
                        val sceneId = s.getInt("scene")
                        val episodes = importStory.optJSONArray("episodes")
                        val episode = (0 until (episodes?.length() ?: 0)).mapNotNull { episodes?.optJSONObject(it) }
                            .firstOrNull { it.optInt("ep") == episodeNumber }
                        val episodeScenes = episode?.optJSONArray("scenes")
                        val sceneIds = (0 until (episodeScenes?.length() ?: 0)).mapNotNull { index ->
                            episodeScenes?.optJSONObject(index)?.optInt("scene", 0)?.takeIf { it > 0 }
                        }
                        val progressSaved = if (sceneIds.isNotEmpty() &&
                            sceneIds.size == episodeScenes?.length() &&
                            sceneIds.distinct().size == sceneIds.size && sceneId in sceneIds
                        ) {
                            val store = ImageSceneProgressStore(this@StudioActivity)
                            val projectId = "$importProjectId:EP$episodeNumber"
                            val current = store.load(projectId, sceneIds)
                            store.recordCompletedScene(projectId, current, sceneId) != null
                        } else false
                        runOnUiThread {
                            savedCount++
                            if (!progressSaved) failures.add("$name: บันทึกภาพแล้ว แต่บันทึกสถานะคิวไม่สำเร็จ")
                            next()
                        }
                    } catch (e: Exception) { runOnUiThread { failures.add("$name: ${e.message}"); next() } }
                }.start()
            }
            fun assign(s: JSONObject) {
                // Smart import never overwrites an existing image; replacement remains a separate manual action.
                if (image(s).exists()) { skippedCount++; next() }
                else save(s)
            }
            if (assignments[uri] != null) assign(assignments.getValue(uri))
            else choiceMenu("🧩 จับคู่ภาพ: $name", scenes.map { "🎞️ " + key(it) + if (image(it).exists()) " ✓" else " • ขาดภาพ" }, cancel = "⏭️ ข้าม", cancelable = false, onCancel = { next() }) { i -> assign(scenes[i]) }
        }
        next()
    }
    private fun castingThumbnail(source: File): android.graphics.Bitmap? = runCatching {
        val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
        android.graphics.BitmapFactory.decodeFile(source.path,bounds)
        val options=android.graphics.BitmapFactory.Options().apply { inSampleSize=1 }
        while(bounds.outWidth/options.inSampleSize>256 || bounds.outHeight/options.inSampleSize>384) options.inSampleSize *= 2
        android.graphics.BitmapFactory.decodeFile(source.path,options)
    }.getOrNull()
    private fun previewBitmap(uri: Uri): android.graphics.Bitmap? = previewBitmap(uri,1200,1600)
    private fun previewBitmap(uri: Uri,maxWidth:Int,maxHeight:Int): android.graphics.Bitmap? {
        return runCatching {
            val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
            contentResolver.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it,null,bounds) }
            val options=android.graphics.BitmapFactory.Options().apply { inSampleSize=1 }
            while(bounds.outWidth/options.inSampleSize>maxWidth || bounds.outHeight/options.inSampleSize>maxHeight) options.inSampleSize *= 2
            contentResolver.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it,null,options) }
        }.getOrNull()
    }
    private fun copyCommand(text: String, showConfirmation: Boolean = true):Boolean {
        return runCatching {
            (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("DIRECTOR X",text))
        }.onSuccess {
            if (showConfirmation) notice("คัดลอกคำสั่งแล้ว • นำไปวางในเครื่องมือที่ต้องการ")
        }
            .onFailure { notice("คัดลอกไม่ได้หรือข้อความยาวเกินคลิปบอร์ด • เลือกบันทึกไฟล์แล้วแนบใน Gemini หรือเลือกเฉพาะ EP") }.isSuccess
    }
    private fun saveStory() {
        val p = plan ?: return
        val target = File(project,"story.json")
        if (target.exists()) target.copyTo(File(project,"story.previous.json"),overwrite=true)
        val tmp = File(project,"story.pending")
        tmp.writeText(p.toString(2)); check(tmp.renameTo(target)) { "บันทึกบทไม่ได้" }
    }
    private fun rememberScene(s: JSONObject) {
        prefs.edit().putString("last_scene_${project.name}",key(s)).apply()
        File(project,"last_scene.txt").writeText(key(s))
    }
    private fun video(s: JSONObject) = File(project,"videos/${key(s)}.mp4")
    private fun archiveVersion(source: File, folder: File, id: String, kind: String) {
        val dst = File(folder,"versions/$id/$kind/${System.currentTimeMillis()}_${UUID.randomUUID()}.${source.extension}")
        dst.parentFile!!.mkdirs(); source.copyTo(dst)
    }
    private fun resumeScene() {
        val p = plan ?: return notice("สร้างหรือนำเข้าบทก่อนครับ")
        if (intelligentHybridEnabled()) { continueFlowOneTap(p); return }
        val scenes = rows(p)
        if (scenes.isEmpty()) return notice("ยังไม่มีฉากสำหรับทำงานต่อ")
        val last = prefs.getString("last_scene_${project.name}",null) ?: File(project,"last_scene.txt").takeIf { it.exists() }?.readText().orEmpty()
        sceneMenu(scenes.firstOrNull { key(it) == last } ?: scenes.firstOrNull { !image(it).exists() } ?: scenes.first())
    }
    private fun episodesMenu() {
        val p = plan ?: return notice("ยังไม่มีบท • เริ่มเรื่องใหม่หรือรับ story.json")
        val episodes = p.getJSONArray("episodes")
        choiceMenu("คลังละคร • ${p.optString("title")}",(0 until episodes.length()).map { i ->
            val ep = episodes.getJSONObject(i); val scenes = rows(p).filter { it.getInt("ep") == ep.getInt("ep") }
            "EP ${ep.getInt("ep")} • ${ep.optString("title")}\nภาพ ${scenes.count { image(it).exists() }}/${scenes.size} • วิดีโอ ${scenes.count { video(it).exists() }}/${scenes.size}"
        } + listOf("ตรวจและปรับคำสั่งวิดีโอทั้งเรื่อง (HYBRID)", "ตรวจและปรับคำสั่งภาพทั้งเรื่อง (HYBRID)", "ตรวจสอบและปรับปรุงบทละคร")) { index ->
            when(index) {
                episodes.length() -> { startFlowAiBatch(rows(p)); return@choiceMenu }
                episodes.length()+1 -> { refineImagePromptsAll(p); return@choiceMenu }
                episodes.length()+2 -> { productionCheckMenu(p); return@choiceMenu }
            }
            val ep = episodes.getJSONObject(index).getInt("ep")
            val scenes = rows(p).filter { it.getInt("ep") == ep }
            choiceMenu("EP $ep • เลือกฉาก",scenes.map { "${key(it)} • ${if (image(it).exists()) "มีภาพ" else "ขาดภาพ"} • ${if (video(it).exists()) "มีวิดีโอ" else "รอวิดีโอ"}" } + listOf("ตรวจและปรับคำสั่งวิดีโอเฉพาะตอน (HYBRID)", "ประมวลผลใหม่ • เลือกฉากวิดีโอ", "📦 ส่งออก ZIP คำสั่งทั้งเรื่อง", "ตรวจและปรับคำสั่งภาพเฉพาะตอน (HYBRID)", "ประมวลผลใหม่ • เลือกรายการภาพ")) { i ->
                when(i) {
                    scenes.size -> startFlowAiBatch(scenes)
                    scenes.size+1 -> if(scenes.isEmpty()) notice("ยังไม่มีฉาก") else choiceMenu("ประมวลผลคำสั่งวิดีโอใหม่",scenes.map { key(it) }) { selected -> startFlowAiBatch(listOf(scenes[selected])) }
                    scenes.size+2 -> { val issues=FlowProductionPack.issues(p); if(issues.isNotEmpty()) notice(issues.take(30).joinToString("\n")) else { starterFlowPack=false; flowPackPicker.launch(StoryFiles.zipName(plan?.optString("title").orEmpty())) } }
                    scenes.size+3 -> refineImagePromptsScoped(p,null,ep,null)
                    scenes.size+4 -> {
                        val tasks=runCatching { allImagePromptEntries(p).filter { it.first==ep } }.getOrElse { notice(it.message ?: "อ่านรายการภาพไม่สำเร็จ"); return@choiceMenu }
                        if(tasks.isEmpty()) notice("ยังไม่มีรายการภาพ") else choiceMenu("ประมวลผลคำสั่งภาพใหม่",tasks.map { it.second.id }) { selected -> refineImagePromptsScoped(p,null,ep,tasks[selected].second.id) }
                    }
                    else -> sceneMenu(scenes[i])
                }
            }
        }
    }
    private fun flowSpec(s: JSONObject): FlowSceneSpec =
        ProductionCommandCheck.spec(s,plan) { person -> sceneWardrobe(s,person) }
    private fun flowMappingCurrent(s: JSONObject): Boolean = image(s).exists() &&
        s.optLong("flow_image_revision",-1L) == image(s).lastModified()
    private fun flowCommand(s: JSONObject): String {
        if (!sceneFrameApproved(s) || FlowScenePrompt.issues(flowSpec(s)).isNotEmpty()) return "ยังไม่พร้อมส่ง Flow • เปิดภาพ ${key(s)} และยืนยันลักษณะ/ตำแหน่งผู้พูดในเมนูกำหนดตัวละครก่อน ไม่เดาตำแหน่งจากข้อความบท"
        return ShortFlowPrompt.build(flowSpec(s),"Slow gentle pan.")
    }
    private fun landscapeSceneImage(file: File): Boolean {
        val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
        android.graphics.BitmapFactory.decodeFile(file.path,bounds)
        return bounds.outHeight>0 && kotlin.math.abs(bounds.outWidth.toDouble()/bounds.outHeight-9.0/16)<0.04
    }
    private fun frameReviewFacts(scene: JSONObject): String {
        val base=flowSpec(scene).toString()
        val selected=FlowReferencePrompt.people(scene).mapNotNull { person ->
            val id=referenceId(person.optString("master"))
            val master=runCatching { masterFor(person) }.getOrNull() ?: return@mapNotNull null
            val digest=runCatching { MasterLibrary.digest(master.readBytes()) }.getOrNull() ?: return@mapNotNull null
            val key=wardrobeSourceKey(project.name,id,digest,person)
            if(prefs.getBoolean(key,WardrobeEvidence.useMasterOutfit(person.optString("outfit")))) id else null
        }.sorted()
        return if(selected.isEmpty()) base else base+"|wardrobe_master="+selected.joinToString(",")
    }
    private fun sceneFrameApproved(s: JSONObject): Boolean = landscapeSceneImage(image(s)) && SceneFrameReview.current(s,image(s),FlowReferencePrompt.people(s).map { masterFor(it) },frameReviewFacts(s))
    private fun reviewedVideoCommand(s: JSONObject, copy: Boolean=false) {
        if(plan?.optString("aspect_ratio","16:9")!="9:16") { landscapeCopyMenu(); return }
        if(plan?.optString("content_profile")==AutoDirectorContent.profile) {
            val issues=AutoDirectorWardrobe.issues(AutoDirectorWardrobe.shots(plan!!))
            if(issues.isNotEmpty()) { notice(issues.take(12).joinToString("\n")); return }
        }
        if(!image(s).isFile) { notice("สร้างภาพฉากใน Gemini / Flow แล้วนำเข้าภาพก่อน จากนั้นเทียบ MASTER และยืนยันภาพ"); return }
        if(!sceneFrameApproved(s) || FlowScenePrompt.issues(flowSpec(s)).isNotEmpty()) { compareScene(s); return }
        val code=runCatching { ShortFlowPrompt.build(flowSpec(s),"Slow gentle pan.") }.getOrElse { notice(it.message ?: "ตรวจคำสั่ง Flow"); return }
        
        val enhanced=flowEnhancedCommand(s,code)
        val saved=enhanced!=code
        val record=runCatching { readProductionPrompt(flowApiFile(s)) }.getOrNull()
        val stale=record!=null && !saved
        val provider=if(saved) record?.optString("api_provider").orEmpty().ifBlank { "ข้อมูลเดิม" } else ""
        val status=when {
            saved && provider=="ข้อมูลเดิม" -> "🟠 Flow AI: ข้อมูลเดิม • ไม่ระบุ API"
            saved -> "🟢 Flow AI: Gen แล้ว • $provider"
            stale -> "🟠 Flow AI: ต้นฉบับเปลี่ยน • ต้อง Gen ใหม่"
            else -> "⚪ Flow AI: ยังไม่ Gen"
        }
        val options=if(saved) arrayOf("✨ ใช้ Prompt ใหม่ (AI)", "🔄 Gen ใหม่ด้วย API")
            else arrayOf("✨ สร้าง Prompt ใหม่ด้วย AI")
        AlertDialog.Builder(this).setTitle("🎥 Flow • ${key(s)}")
            .setMessage("$status\nตรวจโครงสร้างแล้ว • ใช้ HYBRID")
            .setItems(options) { _,choice ->
                when {
                    saved && choice==0 -> {
                        if(copy) copyCommand(enhanced)
                        else showFlowCode("Flow AI • $provider",enhanced,"${key(s)}_VIDEO_AI.txt")
                    }
                    (saved && choice==1) || (!saved && choice==0) ->
                        AlertDialog.Builder(this).setTitle("ยืนยันการเรียก API")
                            .setMessage("ปรับปรุงเฉพาะฉากนี้ • อาจใช้โควตา API\nไม่แก้ไขบทหรือ MASTER")
                            .setPositiveButton("เริ่ม Gen") { _,_ -> flowApiEnhance(s,code,copy) }
                            .setNegativeButton("ยกเลิก",null).showNavigationDirector()
                    else -> Unit
                }
            }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private fun copyFlowCommand(s: JSONObject) { reviewedVideoCommand(s,true) }
    private fun mapFlowCharacters(s: JSONObject,onApproved:(()->Unit)?=null) {
        if (!image(s).exists()) { notice("นำเข้าภาพฉากนี้ก่อนกำหนดตัวละคร"); return }
        if(!landscapeSceneImage(image(s))) { notice("ภาพฉากต้องเป็นแนวตั้ง 9:16 ก่อนยืนยัน • สร้างภาพใหม่ใน Gemini แล้วนำเข้าอีกครั้ง"); return }
        val cast = s.optJSONArray("characters") ?: JSONArray()
        if (cast.length() == 0) { notice("บทฉากนี้ขาดรายการตัวละคร กรุณาแก้บทก่อนยืนยันภาพ"); return }
        val panel = LinearLayout(this).apply { orientation=1; setPadding(dp(12),dp(12),dp(12),dp(12)) }
        panel.addView(TextView(this).apply { text="เทียบภาพจริง: ระบุทรงผม/ลักษณะเด่น และตำแหน่งของแต่ละคน ไม่เดาจากชื่อ หากบทพูดกับเสียงบรรยายมีพร้อมกันให้แก้บทแยกก่อน" })
        panel.addView(ImageView(this).apply { setImageBitmap(previewBitmap(Uri.fromFile(image(s)))); adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(280)) })
        val descriptions=(0 until cast.length()).map { i ->
            val person=cast.getJSONObject(i)
            val master=runCatching { masterFor(person) }.getOrNull()
            val sourceId=referenceId(person.optString("master"))
            val digest=master?.takeIf { it.isFile }?.let { runCatching { MasterLibrary.digest(it.readBytes()) }.getOrNull() }
            val sourceKey=wardrobeSourceKey(project.name,sourceId,digest.orEmpty(),person)
            val fromMaster=digest!=null && prefs.getBoolean(sourceKey,WardrobeEvidence.masterSelectedByDefault(person))
            panel.addView(TextView(this).apply { text="${person.optString("name")} • แหล่งชุด: ${if(fromMaster) "MASTER" else "ตามบท"}\n${if(fromMaster) "เทียบชุดกับภาพ MASTER ด้านล่าง" else "ชุดในบท: ${person.optString("outfit")}"}"; setTypeface(null,Typeface.BOLD) })
            if(master?.isFile==true) panel.addView(ImageView(this).apply {
                setImageBitmap(previewBitmap(Uri.fromFile(master))); adjustViewBounds=true
                contentDescription="MASTER ของ ${person.optString("name")} • แตะเพื่อขยาย"
                setOnClickListener { fullImage(master,"MASTER • ${person.optString("name")}") }
            },LinearLayout.LayoutParams(-1,dp(150)))
            val appearance=EditText(this).apply { hint="ลักษณะจากภาพ เช่น ผู้หญิงผมสั้นประบ่า"; setText(person.optString("visual_description")); panel.addView(this) }
            val position=EditText(this).apply { hint="ตำแหน่งจากภาพ เช่น ซ้าย / กลาง / ขวา"; setText(person.optString("screen_position")); panel.addView(this) }
            appearance to position
        }
        // Explicit anatomical wrist selection is required: screen-left/right is never inferred.
        val watchSides=(0 until cast.length()).map { i ->
            val actor=cast.getJSONObject(i)
            val choices=arrayOf("ไม่ล็อกนาฬิกา", "ข้อมือซ้ายของตัวละคร", "ข้อมือขวาของตัวละคร")
            panel.addView(TextView(this).apply { text="ตำแหน่งนาฬิกา • ${actor.optString("name")} (ยืนยันจากภาพต้นฉบับ)" })
            android.widget.Spinner(this).apply {
                adapter=ArrayAdapter(this@StudioActivity,android.R.layout.simple_spinner_dropdown_item,choices)
                setSelection(when(actor.optString("watch_side")) { "left" -> 1; "right" -> 2; else -> 0 })
                panel.addView(this)
            }
        }
        val checks=listOf("ตรวจใบหน้า ผม และตัวตนตรง MASTER รายคนแล้ว","ตรวจรูปร่าง หน้าอก เอว สะโพก และแขนตามต้นฉบับแล้ว","ตรวจชุด สีภาพ มือ และอุปกรณ์แล้ว","ตรวจตำแหน่งและผู้พูดในภาพจริงแล้ว").map { label -> CheckBox(this).apply { text=label; panel.addView(this) } }
        val speaker=EditText(this).apply { hint="ผู้พูดหนึ่งคน (ชื่อในรายการ) หรือว่างเมื่อไม่มีบทพูด"; setText(s.optString("speaker")); panel.addView(this) }
        val dialog=AlertDialog.Builder(this).setTitle("ยืนยันภาพฉาก • ${key(s)}")
            .setView(ScrollView(this).apply { addView(panel) }).setPositiveButton("ยืนยันภาพและเปิดคำสั่ง",null).setNegativeButton("ยกเลิก",null).createNavigationDirector()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if(checks.any { !it.isChecked }) { notice("ตรวจภาพและทำเครื่องหมายให้ครบก่อนยืนยัน"); return@setOnClickListener }
            val candidate=JSONObject(s.toString())
            val people=candidate.getJSONArray("characters")
            descriptions.forEachIndexed { i, fields -> people.getJSONObject(i).put("visual_description",fields.first.text.toString().trim()).put("screen_position",fields.second.text.toString().trim()) }
            watchSides.forEachIndexed { i, spinner ->
                val actor=people.getJSONObject(i)
                when(spinner.selectedItemPosition) {
                    1 -> actor.put("watch_side","left")
                    2 -> actor.put("watch_side","right")
                    else -> actor.remove("watch_side")
                }
            }
            val contradictions=AccessoryContinuityContract.conflicts((0 until people.length()).map { people.getJSONObject(it) })
            if(contradictions.isNotEmpty()) { notice(contradictions.joinToString("\\n")); return@setOnClickListener }
            candidate.put("speaker",speaker.text.toString().trim())
            val issues=FlowScenePrompt.issues(flowSpec(candidate))
            if (issues.isNotEmpty()) notice(issues.joinToString("\n")) else {
                // Carry confirmed anatomical wrist across the story, but never silently
                // overwrite an existing contradictory lock on another scene.
                val locks=(0 until people.length()).map { people.getJSONObject(it) }
                    .filter { it.optString("watch_side") in setOf("left","right") }
                    .associate { it.optString("name") to it.optString("watch_side") }
                val episodes=plan?.optJSONArray("episodes")
                val targets=mutableListOf<JSONObject>()
                if(episodes!=null) for(e in 0 until episodes.length()) {
                    val scenes=episodes.optJSONObject(e)?.optJSONArray("scenes") ?: continue
                    for(j in 0 until scenes.length()) {
                        val actors=scenes.optJSONObject(j)?.optJSONArray("characters") ?: continue
                        for(k in 0 until actors.length()) {
                            val actor=actors.optJSONObject(k) ?: continue
                            val locked=locks[actor.optString("name")] ?: continue
                            val prior=actor.optString("watch_side")
                            if(prior.isNotBlank() && prior!=locked) {
                                notice("นาฬิกาของ ${actor.optString("name")} ถูกล็อกต่างข้างในฉากอื่น • กรุณาแก้ความขัดแย้งก่อน")
                                return@setOnClickListener
                            }
                            targets.add(actor)
                        }
                    }
                }
                s.put("characters",people).put("speaker",candidate.optString("speaker")).put("flow_image_revision",image(s).lastModified())
                targets.forEach { actor -> locks[actor.optString("name")]?.let { actor.put("watch_side",it) } }
                val approved=runCatching { SceneFrameReview.approve(s,image(s),FlowReferencePrompt.people(s).map { masterFor(it) },frameReviewFacts(s)) }
                if(approved.isFailure) { notice(approved.exceptionOrNull()?.message ?: "ยืนยันภาพไม่ได้"); return@setOnClickListener }
                saveStory(); dialog.dismiss(); if(onApproved!=null) onApproved() else reviewedVideoCommand(s)
            }
        } }
        dialog.show()
    }
    private fun sceneMenu(s: JSONObject) {
        rememberScene(s)
        flowSceneMenu(s)
    }
    private fun imageRequestResult(scene: JSONObject) {
        val requests=File(project,"image_requests").listFiles()?.filter { it.extension=="json" }?.mapNotNull { file ->
            runCatching { file to JSONObject(file.readText()) }.getOrNull()
        }?.filter { it.second.optString("scene")==key(scene) } ?: emptyList()
        val latest=requests.maxByOrNull { it.second.optLong("created_at") } ?: return notice("ยังไม่มีคำสั่งที่ส่งจากรุ่นนี้สำหรับฉากนี้")
        val (file,request)=latest
        val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(12),dp(16),dp(12)) }
        panel.addView(TextView(this).apply { text="คำสั่งที่เปิดส่งล่าสุด\n${request.optJSONArray("attachments")}\n${request.optString("text")}\nผลที่ผู้ใช้บันทึก: ${request.optString("result","ยังไม่ได้บันทึก")}\n${request.optString("provider_message")}"; setTextIsSelectable(true) })
        val message=EditText(this).apply { hint="วางข้อความตอบกลับหรือข้อผิดพลาดจริงจาก ChatGPT"; setText(request.optString("provider_message")); minLines=3 }
        panel.addView(message)
        fun record(result: String) {
            request.put("result",result).put("provider_message",message.text.toString()).put("reported_by","user").put("reported_at",System.currentTimeMillis())
            file.writeText(request.toString(2)); notice("บันทึกผลแล้ว • บท ชุด และ MASTER ยังคงเดิม")
        }
        AlertDialog.Builder(this).setTitle("ผลจาก ChatGPT • ${key(scene)}")
            .setMessage("แอปไม่สามารถอ่านผลจากหน้าแชร์อัตโนมัติ กรุณาบันทึกตามที่เห็น ไม่ระบุสาเหตุแทนระบบ")
            .setView(ScrollView(this).apply { addView(panel) })
            .setPositiveButton("สร้างได้") { _,_ -> record("created_reported") }
            .setNeutralButton("สร้างไม่ได้") { _,_ -> record("failed_reported") }
            .setNegativeButton("ปิด",null).showNavigationDirector()
    }
    private fun bodyReviewStatus(s: JSONObject, person: JSONObject): String {
        val file=image(s); val master=masterFor(person)
        if(!file.exists() || !master.exists()) return "ยังไม่มีภาพครบสำหรับตรวจ"
        val record=s.optJSONObject("body_reviews")?.optJSONObject(memoryId(person)) ?: return "ยังไม่ตรวจรูปร่าง"
        val stamp=BodyReviewStamp(record.optString("scene_hash"),record.optString("master_hash"),record.optString("outfit"))
        return if(stamp.matches(EpisodeMedia.digest(file),EpisodeMedia.digest(master),sceneWardrobe(s,person)))
            "${record.optString("result")} • ${record.optString("note")}" else "ผลตรวจเก่า • ภาพ MASTER หรือชุดเปลี่ยน ต้องตรวจใหม่"
    }
    private fun sceneBodyCheck(s: JSONObject, review: Boolean) {
        val cast=s.optJSONArray("characters") ?: return notice("ฉากนี้ยังไม่มีข้อมูลตัวละคร")
        if(cast.length()==0) return notice("ฉากนี้ยังไม่มีข้อมูลตัวละคร")
        choiceMenu(if(review) "ตรวจรูปร่างเทียบ MASTER" else "ทดสอบรายคนก่อนสร้างฉาก",(0 until cast.length()).map { cast.getJSONObject(it).optString("name") }) { i ->
            val person=cast.getJSONObject(i); val master=masterFor(person); val name=person.optString("name")
            if(!master.exists()) { notice("ขาด MASTER ของ $name"); return@choiceMenu }
            if(!review) {
                val exported=masterExportName(master,person.optString("master").startsWith("CHARACTER",true)) ?: return@choiceMenu
                val command=BodyReferencePolicy.singleCheck(name,exported,if(detailedImageProfiles) memoryBrief(person) else "",sceneWardrobe(s,person),plan?.optString("aspect_ratio","9:16") ?: "9:16")
                shareText(command,includeMasters=false,referenceImages=listOf(exported.substringBeforeLast('.') to master))
            } else {
                if(!image(s).exists()) { notice("นำเข้าภาพฉากก่อนตรวจ"); return@choiceMenu }
                val sceneHash=EpisodeMedia.digest(image(s)); val masterHash=EpisodeMedia.digest(master); val outfit=sceneWardrobe(s,person)
                val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(12),dp(12),dp(12),dp(12)) }
                listOf("MASTER • $name" to master, "ภาพฉาก • ${key(s)}" to image(s)).forEach { (label,file) ->
                    panel.addView(TextView(this).apply { text=label })
                    panel.addView(ImageView(this).apply { setImageBitmap(previewBitmap(Uri.fromFile(file))); adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(320)); setOnClickListener { fullImage(file,label) } })
                }
                panel.addView(TextView(this).apply { text="เทียบไหล่ ทรวงอก–เอว สะโพก ความยาวลำตัวและแขนขาที่เห็น โดยคำนึงถึงชุด ท่าทางและมุมกล้อง ไม่ประเมินจากขนาดในเฟรมอย่างเดียว\n${bodyReviewStatus(s,person)}" })
                val note=EditText(this).apply { hint="จุดที่คลาดเคลื่อนหรือมองไม่เห็น เช่น เอวเปลี่ยน / แขนบังลำตัว"; panel.addView(this) }
                fun save(result: String) {
                    if(EpisodeMedia.digest(image(s))!=sceneHash || EpisodeMedia.digest(master)!=masterHash || sceneWardrobe(s,person)!=outfit) { notice("ข้อมูลเปลี่ยน กรุณาเปิดตรวจใหม่"); return }
                    val records=s.optJSONObject("body_reviews") ?: JSONObject()
                    records.put(memoryId(person),JSONObject().put("scene_hash",sceneHash).put("master_hash",masterHash).put("outfit",outfit).put("result",result).put("note",note.text.toString().trim()).put("reviewed_at",System.currentTimeMillis()))
                    s.put("body_reviews",records)
                    if(result!="ผู้ใช้ตรวจว่าตรง") { s.put("user_review","needs_revision"); s.remove("flow_image_revision") }
                    saveStory(); notice("บันทึกผลตรวจของ $name แล้ว")
                }
                AlertDialog.Builder(this).setTitle("รูปร่าง • $name").setView(ScrollView(this).apply { addView(panel) })
                    .setPositiveButton("ตรงตามอ้างอิง") { _,_ -> save("ผู้ใช้ตรวจว่าตรง") }
                    .setNegativeButton("ต้องแก้") { _,_ -> save("ต้องแก้") }
                    .setNeutralButton("มองไม่ชัด") { _,_ -> save("ยังประเมินไม่ได้") }.showDirector()
            }
        }
    }
    private fun compareScene(s: JSONObject, onApproved:(()->Unit)?=null) {
        val panel = LinearLayout(this).apply { orientation = 1; setPadding(dp(12),dp(12),dp(12),dp(12)) }
        fun picture(title: String, file: File) {
            panel.addView(TextView(this).apply { text = title; textSize = DirectorUiMetrics.CARD_TITLE; setTypeface(null,Typeface.BOLD) })
            if (file.exists()) panel.addView(ImageView(this).apply {
                setImageBitmap(previewBitmap(Uri.fromFile(file))); adjustViewBounds = true
                layoutParams = LinearLayout.LayoutParams(-1,dp(280))
                setOnClickListener { fullImage(file,title) }
            }) else panel.addView(TextView(this).apply { text = "ยังไม่มีไฟล์" })
        }
        val cast = s.optJSONArray("characters") ?: JSONArray()
        for (i in 0 until cast.length()) {
            val person = cast.getJSONObject(i); picture("MASTER • ${person.optString("name")} • ${bodyReviewStatus(s,person)}",masterFor(person))
        }
        picture("ผลลัพธ์ • ${key(s)} • ${s.optString("user_review","รอตรวจ")}",image(s))
        panel.addView(TextView(this).apply { text = "ตรวจใบหน้า ผม รูปร่าง ชุด และมือเทียบ MASTER • ให้ผู้ใช้ประเมินจากภาพจริง\n${sceneCastDescription(s)}\n${s.optString("action")}\n${s.optString("dialogue")}" })
        AlertDialog.Builder(this).setTitle("เปรียบเทียบต้นฉบับ").setView(ScrollView(this).apply { addView(panel) }).setPositiveButton("ตรวจแล้ว / ยืนยันภาพ") { _,_ -> mapFlowCharacters(s,onApproved) }.setNeutralButton("แก้ตัวละครรายคน") { _,_ -> repairSceneCharacter(s) }.setNegativeButton("ปิด",null).showNavigationDirector()
    }
    private fun fullImage(file: File, title: String) {
        val imageView = ImageView(this).apply { setImageBitmap(previewBitmap(Uri.fromFile(file))); adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER }
        val dialog = AlertDialog.Builder(this).setTitle(title).setView(imageView).setPositiveButton("ปิด",null).create()
        dialog.show(); dialog.window?.setLayout(-1,-1)
    }
    private fun editScene(s: JSONObject) {
        val draftFile=File(project,"drafts/${key(s)}.json")
        val draft=runCatching { if(draftFile.exists()) JSONObject(draftFile.readText()) else s }.getOrDefault(s)
        val previousGroup=s.optString("continuity_group")
        val fields = listOf("action" to "เหตุการณ์", "dialogue" to "บทพูด", "speaker" to "ผู้พูด", "narration" to "เสียงบรรยาย", "location" to "สถานที่", "continuity_group" to "กลุ่มความต่อเนื่อง", "props" to "อุปกรณ์", "story_time" to "เวลาในเรื่อง", "story_day" to "วันในเรื่อง เช่น DAY01", "activity" to "กิจกรรม เช่น meeting / home / sleep", "wardrobe_event" to "ช่วงชุด เช่น DAY01_MEETING", "image_prompt" to "คำสั่งภาพ", "framing" to "ระยะภาพ (ว่าง = ตามการกระทำ)", "lighting" to "แสงตามฉาก", "flow_prompt" to "VIDEO PROMPT (แก้ให้ตรงกับบทและชุดปัจจุบัน)", "flow_action" to "การกระทำสำหรับวิดีโอ (English)", "start_state" to "สถานะต้นฉาก", "end_state" to "สถานะท้ายฉาก")
        val panel = LinearLayout(this).apply { orientation = 1; setPadding(dp(12),dp(12),dp(12),dp(12)) }
        val inputs = fields.map { (key,label) -> key to EditText(this).apply { hint = label; setText(draft.optString(key,s.optString(key))); panel.addView(this) } }
        Button(this).apply {
            text = "จัดการวัตถุในฉาก (Cinematic Props)"
            setOnClickListener {
                CinematicPropDialog.show(this@StudioActivity, "${project.name}:${key(s)}") {
                    val inventory = CinematicPropStore(this@StudioActivity).load("${project.name}:${key(s)}")
                    s.put("cinematic_props", JSONArray(CinematicPropCodec.encode(inventory)))
                    saveStory()
                    notice("บันทึกรายการวัตถุของฉากแล้ว")
                }
            }
            panel.addView(this)
        }
        val turnInput=EditText(this).apply {
            hint="บทสนทนาหลายคน: ชื่อผู้พูด: ข้อความ (หนึ่งบรรทัดต่อหนึ่งช่วง) • เว้นบทเดี่ยวและบรรยายให้ว่าง"
            setText(draft.optString("dialogue_turns_draft").ifBlank { ProductionCommandCheck.dialogueTurns(draft).joinToString("\n") { "${it.speaker}: ${it.text}" } })
            minLines=2; panel.addView(this)
        }
        val cast = s.optJSONArray("characters") ?: JSONArray()
        val outfits = (0 until cast.length()).map { i -> i to EditText(this).apply {
            hint = "ชุด ${cast.getJSONObject(i).optString("name")}"; setText(draft.optJSONArray("characters")?.optJSONObject(i)?.optString("outfit") ?: cast.getJSONObject(i).optString("outfit")); panel.addView(this)
        } }
        val positions=(0 until cast.length()).map { i -> i to EditText(this).apply {
            hint="ตำแหน่ง ${cast.getJSONObject(i).optString("name")} เช่น left / center / right"
            setText(draft.optJSONArray("characters")?.optJSONObject(i)?.optString("screen_position") ?: cast.getJSONObject(i).optString("screen_position")); panel.addView(this)
        } }
        val soundInputs=listOf("ambience","sfx","music").map { field -> field to EditText(this).apply {
            hint="เสียง $field (ระบุ none เมื่อไม่มี)"; setText(draft.optJSONObject("sound_design")?.optString(field).orEmpty()); panel.addView(this)
        } }
        fun persistDraft() {
            val copy=JSONObject(s.toString())
            inputs.forEach { (key,input) -> copy.put(key,input.text.toString()) }
            copy.put("dialogue_turns_draft",turnInput.text.toString())
            val people=copy.optJSONArray("characters")
            outfits.forEach { (i,input) -> people?.optJSONObject(i)?.put("outfit",input.text.toString()) }
            positions.forEach { (i,input) -> people?.optJSONObject(i)?.put("screen_position",input.text.toString()) }
            if(soundInputs.any { it.second.text.isNotBlank() }) copy.put("sound_design",JSONObject().apply { soundInputs.forEach { (field,input) -> put(field,input.text.toString().ifBlank { "none" }) } })
            draftFile.parentFile!!.mkdirs(); draftFile.writeText(copy.toString(2))
        }
        val watcher=object : android.text.TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) { persistDraft() }
            override fun afterTextChanged(text: android.text.Editable?) {}
        }
        (inputs.map { it.second }+outfits.map { it.second }+positions.map { it.second }+soundInputs.map { it.second }+turnInput).forEach { it.addTextChangedListener(watcher) }
        AlertDialog.Builder(this).setTitle("แก้บท ${key(s)} • เก็บร่างอัตโนมัติ")
            .setView(ScrollView(this).apply { addView(panel) })
            .setPositiveButton("บันทึก") { _,_ ->
                if(inputs.any { it.first in listOf("action","image_prompt","flow_prompt") && it.second.text.isBlank() }) { notice("เหตุการณ์ คำสั่งภาพ และคำสั่ง Flow ต้องไม่ว่าง"); return@setPositiveButton }
                val turnLines=turnInput.text.toString().lines().map { it.trim() }.filter { it.isNotBlank() }
                if(turnLines.any { ':' !in it || it.substringBefore(':').isBlank() || it.substringAfter(':').isBlank() }) { notice("แต่ละบรรทัดต้องเป็น ชื่อผู้พูด: ข้อความ"); return@setPositiveButton }
                val turns=JSONArray().apply { turnLines.forEach { line -> put(JSONObject().put("speaker",line.substringBefore(':').trim()).put("text",line.substringAfter(':').trim())) } }
                val candidate=JSONObject(s.toString())
                inputs.forEach { (key,input) -> candidate.put(key,input.text.toString().trim()) }
                candidate.put("dialogue_turns",turns)
                if(turnLines.isNotEmpty()) {
                    val turnIssues=FlowScenePrompt.issues(ProductionCommandCheck.spec(candidate)).filter { it.contains("บทสนทนา") || it.contains("ผู้พูดลำดับ") }
                    if(turnIssues.isNotEmpty()) { notice(turnIssues.joinToString("\n")); return@setPositiveButton }
                }
                // Preserve the complete pre-edit story before changing any live scene fields.
                // A failed snapshot blocks the edit; existing media and MASTER are untouched.
                val originalStory=plan ?: return@setPositiveButton notice("ไม่พบข้อมูลบทต้นฉบับ")
                val backup=runCatching {
                    val folder=File(project,"story_recovery_history")
                    check(folder.isDirectory || folder.mkdirs()) { "สร้างคลังบทเดิมไม่ได้" }
                    val file=File(folder,UUID.randomUUID().toString()+".json")
                    val originalBytes=originalStory.toString(2).toByteArray(Charsets.UTF_8)
                    file.outputStream().use { stream -> stream.write(originalBytes); stream.fd.sync() }
                    check(file.readBytes().contentEquals(originalBytes)) { "ตรวจสอบสำเนาบทเดิมไม่ผ่าน" }
                }
                if(backup.isFailure) { notice("ไม่แก้บท เพราะเก็บสำเนาต้นฉบับไม่สำเร็จ: "+backup.exceptionOrNull()?.message); return@setPositiveButton }
                inputs.forEach { (key,input) -> s.put(key,input.text.toString().trim()) }
                if(turns.length()>0) {
                    s.put("dialogue_turns",turns)
                    val speakers=ProductionCommandCheck.dialogueTurns(s).map { it.speaker }.toSet()
                    FlowReferencePrompt.people(s).filter { it.optString("name") in speakers }.forEach { person ->
                        person.optJSONObject("performance")?.let { performance -> if(performance.optString("voice")=="silent") performance.put("voice","natural Thai dialogue") }
                    }
                } else s.remove("dialogue_turns")
                outfits.forEach { (i,input) -> cast.getJSONObject(i).put("outfit",input.text.toString().trim()) }
                PerformanceDirection.normalizeSilentVoices(s)
                positions.forEach { (i,input) -> cast.getJSONObject(i).put("screen_position",input.text.toString().trim()) }
                if(soundInputs.any { it.second.text.isNotBlank() }) s.put("sound_design",JSONObject().apply { soundInputs.forEach { (field,input) -> put(field,input.text.toString().trim().ifBlank { "none" }) } })
                val group = s.optString("continuity_group")
                val affected = rows(plan!!).filter { key(it) == key(s) || (group.isNotBlank() && it.optString("continuity_group") == group || previousGroup.isNotBlank() && it.optString("continuity_group") == previousGroup) }
                affected.forEach { it.put("user_review","needs_revision"); it.remove("flow_image_revision") }; saveStory(); draftFile.delete(); render()
                notice("บันทึกแล้ว • ตรวจความต่อเนื่อง ${affected.joinToString { key(it) }}\nเก็บภาพและวิดีโอเดิมไว้แล้ว ต้องตรวจคำสั่ง Flow ให้ตรงบทที่แก้")
            }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private fun masterFor(person: JSONObject): File {
        if (person.optString("master").startsWith("CHARACTER",true)) {
            val requested=person.optString("master"); val exact=File(project,"masters/$requested")
            return if(exact.exists()) exact else File(project,"masters").listFiles()?.firstOrNull { it.nameWithoutExtension.equals(requested.substringBeforeLast('.'),true) } ?: exact
        }
        val id = FlowCast.id(person) ?: return File(project,"missing.master")
        val snapshot=File(project,"original_masters/$id.master")
        val frozen=FlowCast.supporting(plan).any { it.optBoolean("auto_cast") && FlowCast.id(it)==id }
        return if(frozen || snapshot.isFile) snapshot else File(filesDir,"character_masters/$id.master")
    }
    private fun chooseNamedCharacterGrid(title: String, items: List<Pair<String,File?>>, onSelect: (Int) -> Unit) {
        val grid=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(12),dp(8),dp(12),dp(8)) }
        val dialog=AlertDialog.Builder(this).setTitle(title).setView(ScrollView(this).apply { addView(grid) }).setNegativeButton("ยกเลิก",null).createNavigationDirector()
        var row: LinearLayout?=null
        items.forEachIndexed { index, (name,file) ->
            if(index%2==0) { row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }; grid.addView(row) }
            val card=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(4),dp(6),dp(4),dp(6)); layoutParams=LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f) }
            row?.addView(card)
            if(file?.isFile==true) card.addView(ImageView(this).apply { setImageBitmap(castingThumbnail(file)); adjustViewBounds=true; layoutParams=LinearLayout.LayoutParams(-1,dp(140)); contentDescription=name; setOnClickListener { fullImage(file,name) } })
            card.addView(Button(this).apply { text=name+(if(file!=null && !file.isFile) "\nไม่พบ MASTER" else ""); setOnClickListener { dialog.dismiss(); onSelect(index) } })
        }
        dialog.show()
    }
    private fun chooseStoryCharacterGrid(title: String, people: List<JSONObject>, onSelect: (Int) -> Unit) {
        val grid=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(14),dp(12),dp(14),dp(12))
            setBackgroundColor(Color.rgb(8,24,45))
        }
        grid.addView(TextView(this).apply {
            text="🎭 $title"
            textSize=DirectorUiMetrics.SECTION; setTypeface(null,Typeface.BOLD); setTextColor(gold)
            setPadding(dp(4),dp(5),dp(4),dp(10))
        })
        grid.addView(TextView(this).apply {
            text="ตรวจสอบภาพ MASTER และชื่อให้ตรงกับบทก่อนเลือก • ระบบจะไม่เดาตัวละครแทนคุณ"
            textSize=DirectorUiMetrics.DESCRIPTION; setTextColor(ice); setPadding(dp(4),0,dp(4),dp(14))
        })
        val dialog=AlertDialog.Builder(this).setView(ScrollView(this).apply { addView(grid) })
            .setNegativeButton("กลับ",null).createNavigationDirector()
        var row: LinearLayout?=null
        people.forEachIndexed { index, person ->
            if(index%2==0) {
                row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
                grid.addView(row)
            }
            val file=runCatching { masterFor(person) }.getOrNull()
            val valid=file?.isFile==true
            val name=person.optString("name")
            val label="$name\\n"+person.optString("master")
            val card=LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL
                setPadding(dp(8),dp(9),dp(8),dp(9))
                background=backdrop(Color.rgb(14,63,103),Color.rgb(8,37,73),Color.rgb(58,172,221))
                layoutParams=LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f).apply {
                    setMargins(dp(3),dp(4),dp(3),dp(7))
                }
            }
            row?.addView(card)
            if(valid) card.addView(ImageView(this).apply {
                setImageBitmap(castingThumbnail(file!!))
                adjustViewBounds=true
                scaleType=ImageView.ScaleType.FIT_CENTER
                layoutParams=LinearLayout.LayoutParams(-1,dp(165))
                contentDescription="MASTER ของ $name"
            })
            card.addView(TextView(this).apply {
                text=name
                textSize=DirectorUiMetrics.CARD_TITLE; setTypeface(null,Typeface.BOLD); setTextColor(gold)
                gravity=Gravity.CENTER
                setPadding(dp(3),dp(8),dp(3),dp(3))
            })
            card.addView(TextView(this).apply {
                text=if(valid) person.optString("master") else "⚠ ไม่พบ MASTER • เลือกไม่ได้"
                textSize=DirectorUiMetrics.STATUS; setTextColor(ice); gravity=Gravity.CENTER
                setPadding(dp(2),0,dp(2),dp(9))
            })
            card.addView(TextView(this).apply {
                text=if(valid) "✓ เลือกตัวละครนี้" else "ต้องเพิ่ม MASTER ก่อน"
                textSize=DirectorUiMetrics.DESCRIPTION; setTypeface(null,Typeface.BOLD); gravity=Gravity.CENTER
                setTextColor(if(valid) Color.rgb(23,29,42) else muted)
                background=if(valid) backdrop(Color.rgb(255,204,83),Color.rgb(235,147,25))
                    else backdrop(Color.rgb(56,67,82),Color.rgb(44,53,68))
                setPadding(dp(5),dp(11),dp(5),dp(11))
                isEnabled=valid
                isClickable=valid
                if(valid) setOnClickListener { dialog.dismiss(); onSelect(index) }
            })
        }
        dialog.show()
    }
    private fun repairSceneCharacter(s: JSONObject) {
        if (!image(s).isFile) return notice("นำเข้าภาพฉากก่อนแก้ตัวละคร")
        val people=FlowReferencePrompt.people(s)
        if(people.isEmpty()) return notice("ฉากนี้ไม่มีตัวละคร")
        chooseStoryCharacterGrid("เลือกตัวละครที่ต้องการแก้",people) { index ->
            val person=people[index]; val master=masterFor(person); val name=person.optString("name")
            if(!master.isFile) { notice("ขาด MASTER ของ $name"); return@chooseStoryCharacterGrid }
            val input=EditText(this).apply { hint="เช่น ปรับทรงผมให้ตรง MASTER" }
            AlertDialog.Builder(this).setTitle("แก้เฉพาะ $name • ${key(s)}").setView(input)
                .setPositiveButton("เลือกแอปและส่ง") { _,_ ->
                    val change=input.text.toString().trim()
                    if(change.isBlank()) { notice("ระบุสิ่งที่ต้องการแก้ก่อน"); return@setPositiveButton }
                    val id=referenceId(person.getString("master"))
                    val sceneId=key(s)
                    val command="""Edit the attached scene image $sceneId. The attached reference $id is the MASTER of $name, positioned ${person.optString("screen_position")}.
Change only $name: $change. Match that person's face, hairstyle, skin tone and body proportions to their MASTER. Preserve all other people, their appearance and positions, clothing, background, lighting, text and composition. Keep the existing scene and props. Return one edited image. Review the actual result; identity matching is not guaranteed.""".trimIndent()
                    shareImageCommand(command,listOf(id to master, sceneId to image(s)),mapOf(id to name,sceneId to "ภาพฉากเดิม"))
                }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
        }
    }
    private fun repairScene(s: JSONObject) {
        if (!image(s).exists()) return notice("ต้องนำเข้าภาพฉากก่อนแก้ภาพ")
        val input = EditText(this).apply { hint = "ส่วนที่ต้องแก้ เช่น ชุดใหม่ / ฉากหลัง / แสงและสี" }
        AlertDialog.Builder(this).setTitle("แก้เฉพาะส่วน ${key(s)}").setView(input).setPositiveButton("ตรวจและส่ง") { _,_ ->
            val change = input.text.toString().trim()
            if (change.isBlank()) { notice("ระบุส่วนที่ต้องแก้ก่อน"); return@setPositiveButton }
            val cast = s.optJSONArray("characters") ?: JSONArray()
            val refs = (0 until cast.length()).map { cast.getJSONObject(it) }.map { (masterExportName(masterFor(it),it.optString("master").startsWith("CHARACTER",true)) ?: it.optString("master")).substringBeforeLast('.') to masterFor(it) } + (key(s) to image(s))
            shareText(ImagePromptPolicy.edit("ภาพฉาก ${key(s)}",change,plan?.optString("aspect_ratio","9:16") ?: "9:16",
                sceneCastDescription(s),"${key(s)}.png"),includeMasters=false,referenceImages=refs)
        }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private var mediaSlot: String?
        get() = prefs.getString("media_slot",null)
        set(value) { prefs.edit().putString("media_slot",value).apply() }
    private var mediaKind: String
        get() = prefs.getString("media_kind","image")!!
        set(value) { prefs.edit().putString("media_kind",value).apply() }
    private var mediaProject: String
        get() = prefs.getString("media_project",project.name)!!
        set(value) { prefs.edit().putString("media_project",value).apply() }
    private data class BridgeFrameTarget(val scene:JSONObject,val file:File)
    private data class BridgeFrameImport(
        val scene:JSONObject, val target:File, val isCurrent:()->Boolean, val onImported:()->Unit
    )
    private data class BridgeBatchImport(
        val targets:List<BridgeFrameTarget>,val isCurrent:()->Boolean,val onImported:()->Unit
    )
    private data class BridgeFrameAssignment(val uri:Uri,val target:BridgeFrameTarget)
    private data class BridgeBatchPreview(val uri:Uri,val name:String,val bitmap:android.graphics.Bitmap?)
    private var pendingBridgeFrameImport:BridgeFrameImport?=null
    private var pendingBridgeBatchImport:BridgeBatchImport?=null
    private val bridgeFramePicker=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val request=pendingBridgeFrameImport
        pendingBridgeFrameImport=null
        if(uri==null || request==null) return@registerForActivityResult
        importBridgeFrames(listOf(BridgeFrameAssignment(uri,BridgeFrameTarget(request.scene,request.target))),request.isCurrent,request.onImported)
    }
    private val bridgeBatchPicker=registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val request=pendingBridgeBatchImport
        pendingBridgeBatchImport=null
        if(uris.isEmpty() || request==null) return@registerForActivityResult
        if(!request.isCurrent() || importing) { notice("ฉากเปลี่ยนแล้ว กรุณาเปิดฉากใหม่"); return@registerForActivityResult }
        val unique=uris.distinct()
        if(unique.size>request.targets.size) {
            notice("เลือกได้ไม่เกิน ${request.targets.size} ภาพตามจำนวนฉากที่ยังไม่มีภาพ")
            return@registerForActivityResult
        }
        importing=true
        Thread {
            val previews=unique.map { uri ->
                BridgeBatchPreview(uri,runCatching { displayName(uri) }.getOrDefault("ภาพ"),previewBitmap(uri,240,320))
            }
            runOnUiThread {
                importing=false
                if(request.isCurrent()) showBridgeBatchMapping(request,previews)
            }
        }.start()
    }
    private fun showBridgeBatchMapping(request:BridgeBatchImport,previews:List<BridgeBatchPreview>) {
        if(!request.isCurrent()) return
        val targets=request.targets.filter { !it.file.exists() }
        if(targets.size<previews.size) { notice("จำนวนฉากว่างเปลี่ยนแล้ว กรุณาเลือกภาพใหม่"); return }
        val selected=IntArray(previews.size)
        val occupied=mutableSetOf<Int>()
        // Exact filenames claim their own scene first, independent of picker order.
        previews.forEachIndexed { i,item ->
            val match=StoryFiles.sceneNumber(item.name)
            val index=targets.indexOfFirst { match!=null && it.scene.optInt("ep")==match.first && it.scene.optInt("scene")==match.second }
            if(index>=0 && occupied.add(index)) selected[i]=index+1
        }
        previews.forEachIndexed { i,item ->
            if(selected[i]==0 && StoryFiles.sceneNumber(item.name)==null) {
                val index=targets.indices.firstOrNull { it !in occupied }
                if(index!=null) { occupied.add(index); selected[i]=index+1 }
            }
        }
        val panel=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(14),dp(12),dp(14),dp(12)) }
        panel.addView(TextView(this).apply { text="ตรวจภาพและเลขฉากก่อนนำเข้า • เปลี่ยนการจับคู่ได้ • ไม่เขียนทับภาพเดิม"; setTextColor(ice) })
        val labels=listOf("เลือกฉาก") + targets.map { key(it.scene) }
        val selectors=previews.mapIndexed { i,item ->
            panel.addView(TextView(this).apply { text=item.name; setTextColor(ice) })
            if(item.bitmap!=null) panel.addView(ImageView(this).apply {
                scaleType=ImageView.ScaleType.FIT_CENTER
                contentDescription="ภาพตัวอย่างนำเข้าหลายฉาก ${i+1}"
                setImageBitmap(item.bitmap)
            },LinearLayout.LayoutParams(-1,dp(100)))
            else panel.addView(TextView(this).apply { text="อ่านภาพไม่ได้ • กรุณาเลือกใหม่"; setTextColor(gold) })
            Spinner(this).apply {
                contentDescription="เลือกฉากสำหรับภาพ ${i+1}"
                adapter=ArrayAdapter(this@StudioActivity,android.R.layout.simple_spinner_dropdown_item,labels)
                setSelection(selected[i])
                panel.addView(this,LinearLayout.LayoutParams(-1,dp(48)))
            }
        }
        val dialog=AlertDialog.Builder(this).setTitle("จับคู่ภาพเริ่มต้นกับฉาก")
            .setView(ScrollView(this).apply { addView(panel) })
            .setPositiveButton("นำเข้าภาพ",null).setNegativeButton("ยกเลิก",null).showDirector()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if(!request.isCurrent()) { dialog.dismiss(); notice("ฉากเปลี่ยนแล้ว กรุณาเปิดฉากใหม่"); return@setOnClickListener }
            val positions=selectors.map { it.selectedItemPosition }
            if(previews.any { it.bitmap==null }) { notice("มีภาพที่อ่านไม่ได้ กรุณาเลือกภาพใหม่"); return@setOnClickListener }
            if(positions.any { it<=0 } || positions.distinct().size!=positions.size) {
                notice("กรุณาจับคู่ทุกภาพกับฉากที่ไม่ซ้ำกัน"); return@setOnClickListener
            }
            val assignments=previews.mapIndexed { i,item -> BridgeFrameAssignment(item.uri,targets[positions[i]-1]) }
            dialog.dismiss()
            importBridgeFrames(assignments,request.isCurrent) {
                request.onImported()
                notice("นำเข้าภาพเริ่มต้นสำเร็จ ${assignments.size} ภาพ • รอตรวจ MASTER แยกแต่ละฉาก")
            }
        }
    }
    private fun importBridgeFrames(assignments:List<BridgeFrameAssignment>,isCurrent:()->Boolean,onImported:()->Unit) {
        if(!isCurrent() || importing || assignments.isEmpty() ||
            assignments.map { it.target.file }.distinct().size!=assignments.size ||
            assignments.any { it.target.file.exists() }) {
            notice("ฉากเปลี่ยนแล้วหรือมีภาพอยู่แล้ว กรุณาเปิดฉากใหม่"); return
        }
        importing=true
        Thread {
            val temporary=mutableListOf<File>()
            val result=runCatching {
                assignments.map { item ->
                    val file=item.target.file
                    check(file.parentFile!!.isDirectory || file.parentFile!!.mkdirs()) { "สร้างโฟลเดอร์ภาพไม่ได้" }
                    val staged=File.createTempFile("start-frame-",".pending",file.parentFile)
                    temporary.add(staged)
                    requireNotNull(contentResolver.openInputStream(item.uri)) { "เปิดไฟล์ภาพไม่ได้" }.use { input ->
                        staged.outputStream().use { output -> input.copyTo(output) }
                    }
                    require(landscapeSceneImage(staged)) { "ภาพเริ่มต้นต้องเป็นแนวตั้ง 9:16 และเปิดอ่านได้ • ${key(item.target.scene)}" }
                    require(previewBitmap(Uri.fromFile(staged))?.let { it.recycle(); true }==true) { "อ่านไฟล์ภาพไม่ได้" }
                    item to staged
                }
            }
            runOnUiThread {
                importing=false
                try {
                    val staged=result.getOrThrow()
                    check(isCurrent()) { "ฉากเปลี่ยนแล้ว กรุณาเปิดฉากใหม่" }
                    check(assignments.none { it.target.file.exists() }) { "ฉากนี้มีภาพแล้ว • ไม่เขียนทับไฟล์เดิม" }
                    val fields=listOf("user_review","approved_frame_sha256","flow_image_revision")
                    val prior=assignments.map { item -> fields.associateWith { item.target.scene.opt(it) } }
                    val written=mutableListOf<File>()
                    try {
                        staged.forEach { (item,file) ->
                            java.nio.file.Files.move(file.toPath(),item.target.file.toPath())
                            written.add(item.target.file)
                            item.target.scene.put("user_review","pending")
                            item.target.scene.remove("approved_frame_sha256")
                            item.target.scene.remove("flow_image_revision")
                        }
                        saveStory()
                    } catch(e:Exception) {
                        written.forEach { it.delete() }
                        assignments.forEachIndexed { i,item -> fields.forEach { field ->
                            prior[i][field]?.let { item.target.scene.put(field,it) } ?: item.target.scene.remove(field)
                        } }
                        throw e
                    }
                    onImported()
                } catch(e:Exception) {
                    if(!isDestroyed) notice(e.message ?: "นำเข้าภาพไม่สำเร็จ")
                } finally { temporary.forEach { it.delete() } }
            }
        }.start()
    }
    private val sceneMediaPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val id = mediaSlot
        val mvSnapshot=prefs.getString("mv_media_snapshot",null)
        prefs.edit().remove("mv_media_snapshot").apply()
        if (uri != null && id != null) {
            val folder = File(base,mediaProject); val kind = mediaKind
            val isMusic=id.matches(Regex("MV_SC[0-9]{5}"))
            val target = File(folder,if(kind == "video") "videos/$id.mp4" else "images/$id.img")
            fun accept() { background {
                target.parentFile!!.mkdirs(); val temp = File(target.parentFile,target.name+".pending")
                try {
                    contentResolver.openInputStream(uri)!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
                    require(temp.length() > 0) { "ไฟล์ว่าง" }
                    if (kind == "image") {
                        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
                        android.graphics.BitmapFactory.decodeFile(temp.path,bounds); require(bounds.outWidth > 0) { "อ่านภาพไม่ได้" }
                    } else {
                        val retriever = android.media.MediaMetadataRetriever()
                        try { retriever.setDataSource(temp.path); require(retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { it > 0 } == true) { "อ่านวิดีโอไม่ได้" } } finally { retriever.release() }
                    }
                    if(isMusic) {
                        require(project==folder && mvSnapshot!=null && musicReviewSnapshot(musicDraft())==mvSnapshot) { "โปรเจกต์หรือข้อมูล MV เปลี่ยนแล้ว กรุณานำเข้าใหม่" }
                    }
                    if (target.exists()) archiveVersion(target,folder,id,kind)
                    check(temp.renameTo(target)) { "บันทึกไม่ได้" }
                    if(!isMusic) {
                        val storyFile = File(folder,"story.json")
                        val story = JSONObject(storyFile.readText()); rows(story).firstOrNull { key(it) == id }?.put("user_review","pending")
                        storyFile.writeText(story.toString(2))
                    }
                } finally { temp.delete() }
            } }
            AlertDialog.Builder(this).setTitle("ตรวจไฟล์ก่อนนำเข้า").setMessage("${displayName(uri)} → $id\nชนิด: $kind\n${if(target.exists()) "ไฟล์เดิมจะเก็บเป็นเวอร์ชันก่อนแทน" else "เพิ่มไฟล์ใหม่"}")
                .setPositiveButton("นำเข้า") { _,_ -> accept() }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
        }
        mediaSlot = null
    }
    private fun playVideo(s: JSONObject) {
        playMediaFile(video(s),key(s))
    }
    private fun playMediaFile(file: File, title: String) {
        if (!file.isFile) return notice("ยังไม่มีวิดีโอฉากนี้ • สร้างใน Flow แล้วนำเข้ากลับ")
        val view = VideoView(this).apply {
            setVideoPath(file.path); val controls = MediaController(this@StudioActivity); controls.setAnchorView(this); setMediaController(controls)
            setOnPreparedListener { start() }; setOnErrorListener { _,_,_ -> notice("เล่นไฟล์นี้ไม่ได้ กรุณานำเข้าวิดีโอ MP4 ที่รองรับ"); true }
        }
        val dialog = AlertDialog.Builder(this).setTitle(title).setView(view).setPositiveButton("ปิด",null).create()
        dialog.setOnDismissListener { view.stopPlayback() }; dialog.show(); dialog.window?.setLayout(-1,dp(560))
    }
    private fun versionsMenu(s: JSONObject) {
        choiceMenu("เวอร์ชัน ${key(s)}",listOf("ภาพ", "วิดีโอ")) { choice ->
            val kind = if(choice == 0) "image" else "video"
            val files = File(project,"versions/${key(s)}/$kind").listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
            choiceMenu("เลือกเวอร์ชัน $kind",files.map { java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it.lastModified())) }) { i ->
                val source = files[i]; val target = if(kind == "image") image(s) else video(s)
                AlertDialog.Builder(this).setMessage("ใช้เวอร์ชันนี้? เวอร์ชันปัจจุบันจะเก็บไว้")
                    .setPositiveButton("ใช้เวอร์ชันนี้") { _,_ ->
                        if(target.exists()) archiveVersion(target,project,key(s),kind)
                        target.parentFile!!.mkdirs(); source.copyTo(target,overwrite=true); s.put("user_review","pending"); saveStory(); render()
                    }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
            }
        }
    }
    private fun auditStory() {
        val p = plan ?: return notice("ยังไม่มีบท")
        val report = rows(p).map { s ->
            val cast = s.optJSONArray("characters") ?: JSONArray()
            val absent = (0 until cast.length()).map { cast.getJSONObject(it) }.filter { !masterFor(it).exists() }.map { it.optString("name") }
            "${key(s)} • ภาพ ${if(image(s).exists()) "✓" else "ขาด"} • วิดีโอ ${if(video(s).exists()) "✓" else "ขาด"} • ตรวจรับ ${s.optString("user_review","รอตรวจ")}\n" +
                (if(absent.isEmpty()) "" else "ขาด MASTER: ${absent.joinToString()}\n") +
                (if(s.optString("dialogue").length > 55) "ตรวจบทพูด: อาจยาวเกิน 8 วินาที\n" else "")
        }.joinToString("\n")
        val text = TextView(this).apply { this.text = report; setTextIsSelectable(true); setPadding(dp(16),dp(12),dp(16),dp(12)) }
        AlertDialog.Builder(this).setTitle("ตรวจงาน • ${p.optString("title")}").setView(ScrollView(this).apply { addView(text) }).setPositiveButton("ปิด",null).setNeutralButton("คัดลอก") { _,_ -> copyCommand(report) }.showDirector()
    }
    private fun storiesMenu() {
        val folders = base.listFiles()?.filter { File(it,"story.json").exists() || File(it,"gemini_job/spec.json").exists() }?.sortedByDescending { maxOf(File(it,"story.json").lastModified(),File(it,"gemini_job/status.json").lastModified()) }.orEmpty()
        fun channelOf(folder: File): String = runCatching { JSONObject(File(folder,"story.json").readText()).optString("channel").trim() }.getOrDefault("").ifBlank {
            runCatching { GeminiStoryFiles.read(File(folder,"gemini_job/spec.json")).optString("channel").trim() }.getOrDefault("")
        }.let { name ->
            when {
                name.isBlank() -> "ไม่ระบุชื่อช่อง"
                name.replace(" ","")=="นายเปียบ้านคลองขุด" -> "นายเปีย บ้านคลองขุด"
                else -> ChannelCatalog.currentChannel(name)
            }
        }
        if(folders.isEmpty()) { notice("ยังไม่มีเรื่องที่บันทึก"); return }
        val channels=folders.map { channelOf(it) }.distinct().sorted()
        choiceMenu("📚 เลือกชื่อช่อง",channels.map { channel -> "$channel • ${folders.count { channelOf(it)==channel }} เรื่อง" }) { selected ->
        val chosen=channels[selected]; val grouped=folders.filter { channelOf(it)==chosen }
        choiceMenu("📚 $chosen",grouped.map { f ->
            runCatching { ChannelCatalog.updateLegacyChannel(JSONObject(File(f,"story.json").readText())).optString("title") }.getOrElse { runCatching { GeminiStoryFiles.read(File(f,"gemini_job/outline.json")).getString("title")+" • ยังเขียนไม่จบ" }.getOrDefault("งานเขียนบทที่ยังไม่จบ") } + if(File(f,"archived").exists()) " • เก็บแล้ว" else ""
        }) { i ->
            prefs.edit().putString("project",grouped[i].name).apply(); render()
            if(plan==null) { geminiJobMenu(); return@choiceMenu }
            choiceMenu("จัดการเรื่อง",listOf("▶ ทำต่อ", "✏️ เปลี่ยนชื่อ", "📑 ทำสำเนา", "📁 เก็บ / เปิดใช้งาน", "🗑️ ลบเรื่อง")) { action -> when(action) {
                0 -> resumeScene()
                1 -> { val input = EditText(this).apply { setText(plan?.optString("title")) }
                    AlertDialog.Builder(this).setTitle("ชื่อเรื่อง").setView(input).setPositiveButton("บันทึก") { _,_ ->
                        if(input.text.isNotBlank()) { plan?.put("title",input.text.toString().trim()); saveStory(); render() }
                    }.setNegativeButton("ยกเลิก",null).showNavigationDirector() }
                2 -> background { val source = project; val target = File(base,UUID.randomUUID().toString()); check(source.copyRecursively(target))
                    val p = JSONObject(File(target,"story.json").readText()); p.put("title",p.optString("title")+" (สำเนา)"); File(target,"story.json").writeText(p.toString(2)); prefs.edit().putString("project",target.name).commit() }
                3 -> { val file = File(project,"archived"); if(file.exists()) file.delete() else file.writeText("archived"); render() }
                4 -> { val folder = project; AlertDialog.Builder(this).setMessage("ลบเรื่องและไฟล์ทั้งหมด? สำรอง ZIP ก่อนลบ")
                    .setPositiveButton("ลบเรื่อง") { _,_ -> folder.deleteRecursively(); prefs.edit().putString("project",UUID.randomUUID().toString()).apply(); render() }
                    .setNegativeButton("ยกเลิก",null).showNavigationDirector() }
            } }
        }
        }
    }
    private fun settingsMenu() {
        choiceMenu("⚙️ ตั้งค่าและดูแลงาน",listOf("🔄 อัปเดตแอป", "📦 ส่งออกงานทั้งหมด / สำรอง", "📥 กู้คืนชุดสำรอง", "🎭 ตัวเลือกเดิม / MASTER", "💾 พื้นที่และข้อผิดพลาด", "↶ กู้คืนบทก่อนแก้ล่าสุด", "🎛️ ตั้งค่าการสร้างเรื่อง", "🛟 สำรองทั้งเรื่อง รวม MASTER และเวอร์ชัน", "↗ ส่งคำสั่งล่าสุดซ้ำ")) { i -> when(i) {
            0 -> updater.check()
            1 -> { if(plan == null) notice("ยังไม่มีบท") else { exportEpisode=null; backupMode=false; zipPicker.launch(StoryFiles.zipName(plan!!.optString("title"))) } }
            2 -> restorePicker.launch(arrayOf("application/zip"))
            3 -> toolsMenu()
            4 -> { val used = base.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                val message = "DIRECTOR X ${packageManager.getPackageInfo(packageName,0).versionName}\nงานทั้งหมด ${used/1024/1024} MB\nพื้นที่ว่าง ${filesDir.usableSpace/1024/1024} MB\nเรื่อง ${plan?.optString("title").orEmpty()}\n${File(filesDir,"last_error.txt").takeIf { it.exists() }?.readText().orEmpty()}"
                AlertDialog.Builder(this).setMessage(message).setPositiveButton("ปิด",null).setNeutralButton("คัดลอก") { _,_ -> copyCommand(message) }.showDirector() }
            5 -> { val previous=File(project,"story.previous.json"); if(!previous.exists()) notice("ยังไม่มีบทก่อนแก้") else AlertDialog.Builder(this).setMessage("กู้คืนบทก่อนแก้ล่าสุด? ไฟล์ภาพยังอยู่")
                .setPositiveButton("กู้คืน") { _,_ -> val old=previous.readText(); saveStory(); File(project,"story.json").writeText(old); render() }.setNegativeButton("ยกเลิก",null).showNavigationDirector() }
            6 -> planningSettings()
            8 -> retryLastCommand()
            7 -> { if(plan == null) notice("ยังไม่มีบท") else { backupMode=true; zipPicker.launch(StoryFiles.zipName(plan!!.optString("title")+"_สำรอง")) } }
        } }
    }
    private val restorePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri != null) AlertDialog.Builder(this).setTitle("กู้คืนชุดสำรอง")
            .setMessage("${displayName(uri)}\nจะกู้คืนเป็นเรื่องใหม่ ไม่เขียนทับเรื่องเดิม รวม MASTER ภาพ วิดีโอ และเวอร์ชันที่มีในชุดสำรอง")
            .setPositiveButton("กู้คืน") { _,_ -> background {
                val staging=File(cacheDir,"restore_${UUID.randomUUID()}")
                try {
                    contentResolver.openInputStream(uri)!!.use { StudioArchive.read(it,staging) }
                    val p=JSONObject(File(staging,"story.json").readText()); validate(p)
                    ShortCatalogIds(File(filesDir,"short_catalog_ids.json")).mergeBackup(File(staging,"__director_meta/short_catalog_ids.json"))
                    val folder=File(base,UUID.randomUUID().toString()); check(staging.copyRecursively(folder))
                    prefs.edit().putString("project",folder.name).commit()
                } finally { staging.deleteRecursively() }
            } }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private fun retryLastImage() {
        val file=File(project,"last_image_payload.json")
        if(!file.isFile) return notice("ยังไม่มีชุดสร้างภาพล่าสุด กรุณาเลือกรูปปกหรือซีนเพื่อส่งก่อน")
        runCatching {
            val payload=JSONObject(file.readText()); val images=payload.getJSONArray("images")
            require(images.length()>0) { "ไม่พบภาพอ้างอิงในชุดล่าสุด กรุณาเลือกปกหรือซีนอีกครั้ง" }
            val references=(0 until images.length()).map { i ->
                val uri=Uri.parse(images.getString(i))
                require(uri.authority=="$packageName.fileprovider") { "แหล่งภาพส่งซ้ำไม่ถูกต้อง" }
                val relative=uri.path?.trimStart('/') ?: error("ไม่มีเส้นทางภาพ")
                require(relative.startsWith("character_master_exports/") || relative.startsWith("scene_reference_exports/")) { "ภาพไม่ได้อยู่ในพื้นที่ส่งออก" }
                val source=File(cacheDir,relative)
                require(source.canonicalPath.startsWith(cacheDir.canonicalPath+File.separator) && source.isFile) { "ไฟล์ชั่วคราวหมดอายุ กรุณาเลือกปกหรือซีนเดิมเพื่อส่งใหม่" }
                source.nameWithoutExtension to source
            }
            shareImageCommand(payload.getString("text"),references)
        }.onFailure { notice(it.message ?: "ส่งรูปซ้ำไม่ได้") }
    }
    private fun retryLastCommand() {
        val file=File(project,"last_payload.json")
        if(!file.exists()) return notice("ยังไม่มีคำสั่งที่เตรียมส่ง")
        runCatching {
            val payload=JSONObject(file.readText()); val images=payload.getJSONArray("images")
            val references=(0 until images.length()).map { i ->
                val uri=Uri.parse(images.getString(i))
                // Resolve only the app's own export roots, never an external path.
                require(uri.authority=="$packageName.fileprovider") { "แหล่งภาพส่งซ้ำไม่ถูกต้อง" }
                val relative=uri.path?.trimStart('/') ?: error("ไม่มีเส้นทางภาพ")
                require(relative.startsWith("character_master_exports/") || relative.startsWith("scene_reference_exports/")) { "ภาพไม่ได้อยู่ในพื้นที่ส่งออก" }
                val source=File(cacheDir,relative)
                require(source.canonicalPath.startsWith(cacheDir.canonicalPath+File.separator) && source.isFile) { "ภาพส่งซ้ำหมดอายุ กรุณาส่งจากเมนูฉากอีกครั้ง" }
                source.nameWithoutExtension to source
            }
            shareText(payload.getString("text"),lockCreation=payload.optBoolean("creation"),includeMasters=false,referenceImages=references)
        }.onFailure { notice(it.message ?: "ส่งซ้ำไม่ได้") }
    }
    private fun planningSettings() {
        val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(12),dp(16),dp(12)) }
        val fields=listOf("episodes" to "จำนวน EP (ว่าง = AI ประเมิน)", "scenes" to "ฉากต่อ EP (ว่าง = AI ประเมิน)", "duration" to "วินาทีต่อฉาก", "ratio" to "สัดส่วนภาพ 9:16 เท่านั้น")
        val inputs=fields.map { (id,label) -> id to EditText(this).apply { hint=label; setText(if(id=="ratio") "9:16" else prefs.getString("plan_$id",if(id=="duration") "8" else "")); if(id=="ratio") isEnabled=false; panel.addView(this) } }
        AlertDialog.Builder(this).setTitle("ค่าตั้งต้นสำหรับเรื่องใหม่").setView(panel).setPositiveButton("บันทึก") { _,_ ->
            val values=inputs.associate { it.first to it.second.text.toString().trim() }
            if(values["ratio"] !in listOf("9:16") || values["duration"]?.toIntOrNull()?.let { it in 1..60 } != true || listOf("episodes","scenes").any { values[it]!!.isNotBlank() && values[it]?.toIntOrNull()?.let { n -> n in 1..100 } != true }) notice("ตรวจจำนวน 1–100 ระยะเวลา 1–60 และสัดส่วน 9:16")
            else { val edit=prefs.edit(); values.forEach { (k,v) -> edit.putString("plan_$k",v) }; edit.apply(); notice("บันทึกค่าตั้งต้นแล้ว ใช้กับคำสั่งสร้างเรื่องใหม่") }
        }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
    }
    private var castTarget: Pair<String,File>?
        get() { val name=prefs.getString("cast_target_name",null) ?: return null; val path=prefs.getString("cast_target_path",null) ?: return null; return name to File(path) }
        set(value) { prefs.edit().putString("cast_target_name",value?.first).putString("cast_target_path",value?.second?.path).apply() }
    private val castPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target=castTarget; castTarget=null
        if(uri!=null && target!=null) background {
            val file=target.second; file.parentFile!!.mkdirs(); val temp=File(file.parentFile,file.name+".pending")
            try {
                contentResolver.openInputStream(uri)!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
                val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }; android.graphics.BitmapFactory.decodeFile(temp.path,bounds)
                require(bounds.outWidth>0) { "อ่าน MASTER ไม่ได้" }
                if(file.exists()) archiveVersion(file,project,target.first,"master")
                check(temp.renameTo(file))
                val affected=rows(plan!!).filter { scene -> scene.optJSONArray("characters")?.let { a -> (0 until a.length()).any { a.getJSONObject(it).optString("name")==target.first } } == true }
                affected.forEach { it.put("user_review","needs_revision"); it.remove("flow_image_revision") }; saveStory()
            } finally { temp.delete() }
        }
    }
    private fun readSupportingCast(): JSONArray = runCatching { JSONArray(File(filesDir,"supporting_cast.json").readText()) }.getOrDefault(JSONArray())
    private val supportImagePicker=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val pending=prefs.getString("pending_support",null); prefs.edit().remove("pending_support").apply()
        if(uri!=null && pending!=null) runCatching {
            val person=JSONObject(pending); val id=FlowCast.id(person)!!
            val file=File(filesDir,"supporting_masters/$id.master"); file.parentFile!!.mkdirs()
            val temp=File(file.parentFile,file.name+".pending")
            try {
                contentResolver.openInputStream(uri)!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
                require(masterExportName(temp,false)!=null) { "อ่านภาพตัวละครเสริมไม่ได้" }
                check(temp.renameTo(file))
                val list=readSupportingCast(); list.put(person)
                require(FlowCast.issues(JSONObject().put("supporting_characters",list)).isEmpty()) { "ชื่อซ้ำหรือข้อมูลตัวละครเสริมไม่ถูกต้อง" }
                File(filesDir,"supporting_cast.json").writeText(list.toString(2))
            } finally { temp.delete() }
        }.onSuccess { notice("บันทึกตัวละครเสริมแล้ว • ใช้กับเรื่องใหม่ที่สร้างต่อจากนี้") }.onFailure { notice(it.message ?: "บันทึกไม่ได้") }
    }
    private fun supportingCastMenu() {
        val roster=readSupportingCast()
        choiceMenu("ตัวละครเสริม • ใช้กับเรื่องใหม่",(0 until roster.length()).map { roster.getJSONObject(it).getString("name") }+"เพิ่มตัวละครเสริม") { index ->
            if(index==roster.length()) {
                if(roster.length()>=8) { notice("รองรับตัวละครเสริมไม่เกิน 8 คน"); return@choiceMenu }
                val panel=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(8),dp(16),dp(8)) }
                val name=EditText(this).apply { hint="ชื่อตัวละครเสริม"; panel.addView(this) }
                val description=EditText(this).apply { hint="ผู้ใหญ่ • บทบาท / ใบหน้า / ผม / รูปร่างที่เห็นจากภาพ"; panel.addView(this) }
                AlertDialog.Builder(this).setTitle("เพิ่มตัวละครเสริมพร้อมภาพต้นฉบับ").setView(panel).setPositiveButton("เลือกภาพ") { _,_ ->
                    val value=name.text.toString().trim()
                    if(value.isBlank() || description.text.isBlank() || StoryIdentity.keyFor(value)!=null || (0 until roster.length()).any { roster.getJSONObject(it).getString("name")==value }) notice("ระบุชื่อไม่ซ้ำและคำบรรยายจากภาพ")
                    else {
                        val id=UUID.randomUUID().toString().take(8).uppercase()
                        val person=JSONObject().put("name",value).put("master","SUPPORT_${id}_MASTER.png").put("visual_description","adult fictional character; "+description.text.toString())
                        prefs.edit().putString("pending_support",person.toString()).apply(); supportImagePicker.launch(arrayOf("image/*"))
                    }
                }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
            } else {
                val person=roster.getJSONObject(index); val file=File(filesDir,"supporting_masters/${FlowCast.id(person)}.master")
                choiceMenu(person.getString("name"),listOf("ดูภาพต้นฉบับ","นำออกจากเรื่องใหม่")) { action ->
                    if(action==0) fullImage(file,person.getString("name")) else {
                        val remaining=JSONArray(); for(i in 0 until roster.length()) if(i!=index) remaining.put(roster.getJSONObject(i))
                        File(filesDir,"supporting_cast.json").writeText(remaining.toString(2)); notice("นำออกจากรายการเรื่องใหม่แล้ว เรื่องเดิมยังเก็บภาพของตัวเอง")
                    }
                }
            }
        }
    }
    private fun castMenu() {
        val p=plan ?: return characterMasters()
        val people=rows(p).flatMap { scene -> scene.optJSONArray("characters")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty() }.distinctBy { it.optString("name") }
        chooseStoryCharacterGrid("🎭 ตัวละครเรื่องนี้",people) { i ->
            val person=people[i]; val name=person.optString("name")
            choiceMenu(name,listOf("🖼️ ดู MASTER", "📷 เปลี่ยน MASTER รายเรื่อง", "✏️ บทบาทตัวละคร", "🧠 ข้อมูลใบหน้า ผม และรูปร่าง", "เตรียม MASTER มาตรฐาน", "ตรวจภาพ MASTER")) { action -> when(action) {
                0 -> { val file=masterFor(person); if(file.exists()) fullImage(file,name) else notice("ยังไม่มี MASTER") }
                1 -> { val id=FlowCast.id(person)
                    val file=if(p.optString("character_mode","original")=="new") masterFor(person) else if(id!=null) File(project,"original_masters/$id.master") else return@choiceMenu
                    AlertDialog.Builder(this).setMessage("เปลี่ยน MASTER ของ $name เฉพาะเรื่องนี้ • ฉากที่ใช้คนนี้จะถูกระบุว่าต้องตรวจใหม่")
                        .setPositiveButton("เลือกรูป") { _,_ -> castTarget=name to file; castPicker.launch(arrayOf("image/*")) }.setNegativeButton("ยกเลิก",null).showNavigationDirector() }
                2 -> { val input=EditText(this).apply { hint="บทบาทและลักษณะตัวละคร"; setText(p.optJSONObject("cast_roles")?.optString(name)) }
                    AlertDialog.Builder(this).setTitle(name).setView(input).setPositiveButton("บันทึก") { _,_ -> val roles=p.optJSONObject("cast_roles") ?: JSONObject(); roles.put(name,input.text.toString()); p.put("cast_roles",roles); saveStory() }.setNegativeButton("ยกเลิก",null).showNavigationDirector() }
                3 -> editCharacterMemory(memoryId(person),name,masterFor(person))
                4 -> sendProductionMaster(memoryId(person),name,masterFor(person))
                5 -> reviewMaster(memoryId(person),name,masterFor(person))
            } }
        }
    }

    private fun moviesMenu() {
        val p=plan ?: return notice("นำเข้าบทและคลิปก่อนครับ")
        val eps=p.getJSONArray("episodes")
        choiceMenu("🎬 เลือก EP เพื่อทำวิดีโอ",(0 until eps.length()).map { i ->
            val ep=eps.getJSONObject(i)
            val scenes=rows(p).filter { it.getInt("ep")==ep.getInt("ep") }
            val count=scenes.count { video(it).isFile && video(it).length()>0 }
            "EP ${ep.getInt("ep")} • ${ep.optString("title")}\nคลิป $count/${scenes.size} • " + if(count==scenes.size && scenes.isNotEmpty()) "มีคลิปครบแล้ว • ตัดต่อภายนอก" else "คลิปที่นำเข้าไว้"
        }) { i -> movieEpisode(eps.getJSONObject(i)) }
    }
    private fun movieEpisode(ep: JSONObject) {
        choiceMenu("EP ${ep.getInt("ep")} • ${ep.optString("title")}",listOf("▶ ดูหนังที่รวมแล้ว", "⬇ ดาวน์โหลด MP4", "↗ แชร์ MP4", "🗂️ หนังเวอร์ชันก่อนหน้า", "🎞️ จัดการคลิปฉาก")) { selection -> when(selection+2) {
            2 -> latestMovie(ep.getInt("ep"))?.let { playMovie(it) } ?: notice("ยังไม่มีหนังที่รวมสำเร็จ")
            3 -> latestMovie(ep.getInt("ep"))?.let { downloadMovie(it) } ?: notice("ยังไม่มีหนังที่รวมสำเร็จ")
            4 -> latestMovie(ep.getInt("ep"))?.let { shareMovie(it) } ?: notice("ยังไม่มีหนังที่รวมสำเร็จ")
            5 -> { val jobs=movieJobs(ep.getInt("ep")).filter { File(it,"output.mp4").exists() && readMovieState(it).optString("state")=="complete" }
                choiceMenu("เลือกเวอร์ชัน",jobs.map { java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it.lastModified())) }) { n ->
                    choiceMenu("หนังเวอร์ชันนี้",listOf("ดูหนัง", "ดาวน์โหลด MP4", "แชร์")) { action -> when(action) { 0 -> playMovie(jobs[n]); 1 -> downloadMovie(jobs[n]); 2 -> shareMovie(jobs[n]) } }
                }
            }
            6 -> episodesMenu()
        } }
    }
    private fun orderedMovieScenes(ep: JSONObject): List<JSONObject> {
        val scenes=rows(plan!!).filter { it.getInt("ep")==ep.getInt("ep") }.sortedBy { it.getInt("scene") }
        val order=ep.optJSONArray("render_order") ?: return scenes
        val keys=(0 until order.length()).map { order.getString(it) }
        require(keys.size==scenes.size && keys.toSet()==scenes.map { key(it) }.toSet()) { "ลำดับคลิปไม่ตรงบท กรุณาจัดลำดับใหม่หรือคืนลำดับเลขฉาก" }
        return keys.map { id -> scenes.first { key(it)==id } }
    }
    private fun reorderMovie(ep: JSONObject) {
        val scenes=rows(plan!!).filter { it.getInt("ep")==ep.getInt("ep") }.sortedBy { it.getInt("scene") }
        val ordered=runCatching { orderedMovieScenes(ep) }.getOrDefault(scenes)
        val ids=ordered.map { key(it) }.toMutableList()
        choiceMenu("จัดลำดับ • เลือกคลิปเพื่อเลื่อน",ids.mapIndexed { i,id -> "${i+1}. $id" }+"คืนลำดับเลขฉาก") { index ->
            if(index==ids.size) { ep.remove("render_order"); saveStory(); reorderMovie(ep) }
            else choiceMenu(ids[index],listOf("เลื่อนขึ้น", "เลื่อนลง")) { action ->
                val destination=if(action==0) index-1 else index+1
                if(destination !in ids.indices) notice("อยู่ปลายลำดับแล้ว") else {
                    val item=ids.removeAt(index); ids.add(destination,item); ep.put("render_order",JSONArray(ids)); saveStory(); reorderMovie(ep)
                }
            }
        }
    }
    private fun movieJobs(ep: Int) = File(project,"movies/EP%02d".format(ep)).listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.name }.orEmpty()
    private fun readMovieState(job: File): JSONObject = runCatching { JSONObject(File(job,"status.json").readText()) }.getOrDefault(JSONObject())
    private fun latestMovie(ep: Int) = movieJobs(ep).firstOrNull { readMovieState(it).optString("state")=="complete" && File(it,"output.mp4").isFile && runCatching { JSONObject(File(it,"result.json").readText()).let { result -> result.optInt("width")==EpisodeRules.WIDTH && result.optInt("height")==EpisodeRules.HEIGHT } }.getOrDefault(false) }
    private fun movieFingerprint(ep: Int): String {
        val episodes=plan!!.getJSONArray("episodes")
        val episode=(0 until episodes.length()).map { episodes.getJSONObject(it) }.first { it.getInt("ep")==ep }
        val scenes=orderedMovieScenes(episode)
        val cover=coverFile("EP%02d_COVER_9x16".format(ep))
        return "9:16|1080x1920|"+scenes.joinToString(",") { key(it) }+"|"+(listOf(cover)+scenes.map { video(it) }).joinToString("|") { if(it.exists()) EpisodeMedia.digest(it) else "missing" }
    }
    private fun prepareMovie(ep: JSONObject) {
        if(plan?.optString("aspect_ratio","16:9")!="9:16") { landscapeCopyMenu(); return }
        if(EpisodeRenderService.running) return movieProgress(ep.getInt("ep"))
        val number=ep.getInt("ep"); val scenes=runCatching { orderedMovieScenes(ep) }.getOrElse { notice(it.message ?: "ตรวจลำดับคลิป"); return }
        val missing=scenes.filter { !video(it).exists() }
        if(missing.isNotEmpty()) return notice("ยังขาดคลิป ${missing.joinToString { key(it) }}\nนำเข้าให้ครบก่อนรวม")
        val cover=coverFile("EP%02d_COVER_9x16".format(number))
        if(!cover.exists()) return notice("ยังขาดปกแนวตั้ง EP $number • นำเข้าปกก่อนรวม")
        val dialog=AlertDialog.Builder(this).setMessage("กำลังตรวจขนาด เสียง และไฟล์คลิป…").setCancelable(false).showDirector()
        val folder=project; val p=plan!!
        Thread {
            try {
                val infos=scenes.map { EpisodeMedia.inspect(video(it)) }
                val duration=3000L+infos.sumOf { it.durationMs }
                val rate=kotlin.math.round(infos.first().fps).toInt().coerceIn(1,120)
                val bitrate=maxOf(24_000_000,infos.maxOf { it.bitrate }).coerceAtMost(80_000_000)
                val needed=EpisodeRules.estimateBytes(duration,bitrate,infos.sumOf { it.file.length() })
                require(folder.usableSpace>needed) { "พื้นที่ไม่พอ ต้องมีว่างประมาณ ${needed/1024/1024} MB" }
                val fingerprint=movieFingerprint(number)
                val report="ปกเปิด 3 วินาที → ${scenes.size} ฉาก\nผลลัพธ์ 1080 × 1920 • $rate fps • ${duration/1000} วินาที\nพื้นที่ประมาณ ${needed/1024/1024} MB\n\n"+infos.mapIndexed { i,v -> "${key(scenes[i])}: ${v.displayWidth} × ${v.displayHeight}, ${v.fps} fps, ${v.durationMs/1000.0} วินาที, ${v.videoMime}, เสียง ${v.audioMime ?: "ไม่มี"}" }.joinToString("\n")
                runOnUiThread {
                    dialog.dismiss()
                    val view=TextView(this).apply { text=report; setPadding(dp(16),dp(12),dp(16),dp(12)) }
                    AlertDialog.Builder(this).setTitle("ตรวจลำดับและคุณภาพก่อนรวม").setView(ScrollView(this).apply { addView(view) })
                        .setPositiveButton("เลือกรูปแบบรวม") { _,_ ->
                            choiceMenu("วิธีรวม • เก็บต้นฉบับทุกคลิป",listOf("คุณภาพสูง • ปรับไฟล์ให้เข้ากัน", "ไม่เข้ารหัสคลิปใหม่ • ต้องตรงทุกค่า")) { mode ->
                                fun start(crop: Boolean) {
                                    if(EpisodeRenderService.running) { notice("มีงานรวมกำลังทำอยู่"); return }
                                    val job=File(folder,"movies/EP%02d/%d_%s".format(number,System.currentTimeMillis(),UUID.randomUUID())).apply { mkdirs() }
                                    val spec=JSONObject().put("aspect_ratio","9:16").put("width",EpisodeRules.WIDTH).put("height",EpisodeRules.HEIGHT).put("ep",number).put("title",p.optString("title")).put("filename",EpisodeRules.filename(p.optString("title"),number,ep.optString("title")))
                                        .put("cover",cover.path).put("clips",JSONArray(infos.map { it.file.path })).put("fps",rate).put("bitrate",bitrate).put("duration_ms",duration).put("fingerprint",fingerprint).put("input_hashes",JSONArray((listOf(cover)+infos.map { it.file }).map { EpisodeMedia.digest(it) })).put("lossless",mode==1).put("crop",crop).put("has_audio",infos.any { it.audioMime!=null })
                                    File(job,"spec.json").writeText(spec.toString(2))
                                    File(job,"status.json").writeText(JSONObject().put("state","queued").put("message","กำลังเริ่มรวม").toString())
                                    try { androidx.core.content.ContextCompat.startForegroundService(this,Intent(this,EpisodeRenderService::class.java).putExtra("job",job.path)); movieProgress(number) }
                                    catch(e: Exception) { File(job,"status.json").writeText(JSONObject().put("state","failed").put("message",e.message).toString()); notice("เริ่มรวมไม่ได้: ${e.message}") }
                                }
                                if(mode==1 && infos.any { it.width!=EpisodeRules.WIDTH || it.height!=EpisodeRules.HEIGHT || it.rotation!=0 || kotlin.math.abs(it.fps-infos.first().fps)>0.1f }) { notice("ขนาด/เฟรมเรตต่างกัน ต้องเลือกปรับไฟล์คุณภาพสูง"); return@choiceMenu }
                                val message=if(mode==0) "ปกและคลิปจะเข้ารหัสใหม่เป็น H.264 คุณภาพสูง ${bitrate/1_000_000} Mbps เสียง AAC รักษาเสียงเดิม ไม่มีดนตรีเพิ่ม คุณภาพอาจเปลี่ยนเล็กน้อย\nไฟล์ขนาดเล็กกว่าจะถูกขยาย แต่ไม่เพิ่มรายละเอียดจริง" else "สร้างปกเปิดก่อน แล้วตรวจ codec/config และเสียง ถ้าไม่ตรงจะหยุดและแจ้ง ไม่แปลงคลิปเอง"
                                AlertDialog.Builder(this).setTitle("ยืนยันวิธีรวม").setMessage(message).setPositiveButton("ดำเนินการ") { _,_ ->
                                    if(mode==0 && infos.any { it.width.toDouble()/it.height !in 1.76..1.79 || it.rotation!=0 }) choiceMenu("จัดภาพต่างสัดส่วน",listOf("เว้นขอบ • เห็นภาพครบ", "ครอปกึ่งกลาง • เต็มจอ อาจตัดขอบ")) { layout -> movieLayoutPreview(infos.first { it.width.toDouble()/it.height !in 1.76..1.79 || it.rotation!=0 }.file,layout==1) { start(layout==1) } }
                                    else start(false)
                                }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
                            }
                        }.setNegativeButton("ยกเลิก",null).showNavigationDirector()
                }
            } catch(e: Exception) { runOnUiThread { dialog.dismiss(); notice("ตรวจคลิปไม่ผ่าน: ${e.message}") } }
        }.start()
    }
    private fun movieLayoutPreview(file: File, crop: Boolean, proceed: () -> Unit) {
        val reader=android.media.MediaMetadataRetriever()
        val bitmap=runCatching {
            reader.setDataSource(file.path)
            if(android.os.Build.VERSION.SDK_INT>=27) reader.getScaledFrameAtTime(0,android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,960,540) else reader.getFrameAtTime(0)
        }.getOrNull()
        reader.release()
        val view=ImageView(this).apply {
            setImageBitmap(bitmap); setBackgroundColor(Color.BLACK)
            scaleType=if(crop) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
            layoutParams=LinearLayout.LayoutParams(dp(288),dp(162))
        }
        val panel=LinearLayout(this).apply { orientation=1; gravity=Gravity.CENTER; addView(view) }
        val dialog=AlertDialog.Builder(this).setTitle(if(crop) "ตัวอย่างครอปกึ่งกลาง 9:16" else "ตัวอย่างเว้นขอบ 9:16").setView(panel)
            .setPositiveButton("ใช้รูปแบบนี้") { _,_ -> proceed() }.setNegativeButton("ยกเลิก",null).createNavigationDirector()
        dialog.setOnDismissListener { view.setImageDrawable(null); bitmap?.recycle() }; dialog.show()
    }
    private fun movieProgress(ep: Int) {
        val job=movieJobs(ep).firstOrNull() ?: return notice("ยังไม่มีงานรวม EP นี้")
        showRenderProgress(job,"รวมหนัง EP $ep","กลับเมนู EP เพื่อดูหนังหรือดาวน์โหลด MP4")
    }
    private fun showRenderProgress(job:File,title:String,completeLabel:String) {
        val panel=progressPanel()
        val text=progressLine(panel,DirectorUiMetrics.CARD_TITLE)
        val movieBar=RainbowStoryProgress(this).also { panel.addView(it,LinearLayout.LayoutParams(-1,dp(14))) }
        val dialog=AlertDialog.Builder(this).setTitle(title).setView(ScrollView(this).apply { addView(panel) }).setPositiveButton("ปิดหน้าต่าง",null).setNeutralButton("ยกเลิกงาน") { _,_ ->
            if(EpisodeRenderService.running) startService(Intent(this,EpisodeRenderService::class.java).setAction(EpisodeRenderService.CANCEL).putExtra("job",job.path))
        }.create()
        val handler=android.os.Handler(android.os.Looper.getMainLooper())
        var ticks=0
        val update=object : Runnable { override fun run() {
            if(!dialog.isShowing) return
            val status=readMovieState(job); val state=status.optString("state")
            val interrupted=state in listOf("preparing","rendering","queued") && !EpisodeRenderService.running && ++ticks>5
            val percent=status.optInt("progress").coerceIn(0,if(state=="complete") 100 else 99)
            movieBar.show(percent,!interrupted && state in listOf("preparing","rendering","queued"),if(state=="complete") Color.rgb(105,225,165) else if(interrupted || state=="failed") Color.rgb(220,80,80) else cyan)
            text.text=if(interrupted) "งานถูกหยุดก่อนเสร็จ กรุณารวมใหม่ • ต้นฉบับยังอยู่" else "${status.optString("message")}\n${percent}%\n${if(state=="complete") completeLabel else if(state=="failed" || state=="cancelled") "งานยังไม่สำเร็จ • ต้นฉบับยังอยู่" else "สลับแอปได้ งานยังทำต่อผ่านบริการเบื้องหน้า"}"
            handler.postDelayed(this,1000)
        } }
        dialog.setOnDismissListener { handler.removeCallbacksAndMessages(null) }; dialog.show(); handler.post(update)
    }
    private fun checkMovieChanges(job: File, proceed: () -> Unit) {
        val ep=JSONObject(File(job,"spec.json").readText()).getInt("ep")
        val old=JSONObject(File(job,"result.json").readText()).optString("fingerprint")
        val dialog=AlertDialog.Builder(this).setMessage("ตรวจว่าคลิปและปกเปลี่ยนหรือไม่…").setCancelable(false).showDirector()
        Thread { val changed=runCatching { movieFingerprint(ep)!=old }.getOrDefault(true); runOnUiThread {
            dialog.dismiss()
            if(changed) AlertDialog.Builder(this).setMessage("คลิปหรือปกเปลี่ยนหลังรวม หนังนี้เป็นเวอร์ชันเดิม ต้องรวมใหม่เพื่อใช้การแก้ล่าสุด")
                .setPositiveButton("ใช้เวอร์ชันเดิม") { _,_ -> proceed() }.setNegativeButton("ยกเลิก",null).showNavigationDirector() else proceed()
        } }.start()
    }
    private fun playMovie(job: File) {
        val file=File(job,"output.mp4"); val view=VideoView(this).apply { setVideoPath(file.path); val controls=MediaController(this@StudioActivity); controls.setAnchorView(this); setMediaController(controls); setOnPreparedListener { start() }; setOnErrorListener { _,_,_ -> notice("เล่นหนังไฟล์นี้ไม่ได้"); true } }
        val dialog=AlertDialog.Builder(this).setTitle("หนัง EP").setView(view).setPositiveButton("ปิด",null).create(); dialog.setOnDismissListener { view.stopPlayback() }; dialog.show(); dialog.window?.setLayout(-1,dp(560))
    }
    private val movieDownloadPicker=registerForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri ->
        val path=prefs.getString("movie_download_job",null)
        if(uri!=null && path!=null) {
            val panel=progressPanel()
            val message=progressLine(panel,DirectorUiMetrics.DESCRIPTION).apply { text="กำลังบันทึก MP4 • 0%" }
            val bar=RainbowStoryProgress(this).also { panel.addView(it,LinearLayout.LayoutParams(-1,dp(14))); it.show(0,true,cyan) }
            val dialog=AlertDialog.Builder(this).setView(ScrollView(this).apply { addView(panel) }).setCancelable(false).showDirector()
            Thread {
                try {
                    val job=File(path); val file=File(job,"output.mp4"); require(file.isFile) { "ไม่พบ MP4" }
                    val total=file.length().coerceAtLeast(1L)
                    var written=0L
                    var displayed=-1
                    contentResolver.openOutputStream(uri,"wt")!!.use { output -> file.inputStream().use { input ->
                        val buffer=ByteArray(65536)
                        while(true) {
                            val count=input.read(buffer)
                            if(count<0) break
                            output.write(buffer,0,count)
                            written+=count
                            val percent=(written*100L/total).toInt().coerceIn(0,99)
                            if(percent!=displayed) {
                                displayed=percent
                                runOnUiThread { if(dialog.isShowing) { message.text="กำลังบันทึก MP4 • $percent%"; bar.show(percent,true,cyan) } }
                            }
                        }
                    } }
                    val size=contentResolver.openFileDescriptor(uri,"r")?.use { it.statSize }
                    require(size==null || size<0 || size==file.length()) { "บันทึกไฟล์ไม่ครบ" }
                    File(job,"downloaded.json").writeText(JSONObject().put("uri",uri.toString()).put("time",System.currentTimeMillis()).toString())
                    runOnUiThread { dialog.dismiss(); notice("ดาวน์โหลด MP4 สำเร็จ • ${displayName(uri)}") }
                } catch(e: Exception) { runOnUiThread { dialog.dismiss(); notice("ดาวน์โหลดไม่สำเร็จ: ${e.message} • ไฟล์ที่ตำแหน่งปลายทางอาจยังไม่ครบ กรุณาบันทึกใหม่") } }
            }.start()
        }
        prefs.edit().remove("movie_download_job").apply()
    }
    private fun downloadMovie(job: File) = checkMovieChanges(job) {
        val filename=JSONObject(File(job,"result.json").readText()).getString("filename")
        prefs.edit().putString("movie_download_job",job.path).apply(); movieDownloadPicker.launch(filename)
    }
    private fun shareMovie(job: File) = checkMovieChanges(job) {
        val file=File(job,"output.mp4")
        val name=JSONObject(File(job,"result.json").readText()).getString("filename")
        val export=File(cacheDir,"movie_exports/${UUID.randomUUID()}/$name").apply { parentFile!!.mkdirs() }
        background { file.copyTo(export); runOnUiThread {
            val uri=FileProvider.getUriForFile(this,"$packageName.fileprovider",export)
            val intent=Intent(Intent.ACTION_SEND).apply { type="video/mp4"; putExtra(Intent.EXTRA_STREAM,uri); clipData=ClipData.newUri(contentResolver,"หนัง EP",uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            runCatching { startActivity(Intent.createChooser(intent,"แชร์หนัง EP")) }.onFailure { notice("เปิดแชร์ไม่ได้: ${it.message}") }
        } }
    }

    private fun review() { episodesMenu() }
    private fun export(uri: Uri) {
        val p = plan!!
        contentResolver.openOutputStream(uri)!!.use { output -> ZipOutputStream(output).use { zip ->
            fun put(name: String, data: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(data); zip.closeEntry() }
            val delivered = JSONObject(p.toString())
            if(exportEpisode != null) {
                val selected = JSONArray(); val all = p.getJSONArray("episodes")
                for(i in 0 until all.length()) if(all.getJSONObject(i).getInt("ep")==exportEpisode) selected.put(all.getJSONObject(i))
                delivered.put("export_scope","episode").put("source_episode",exportEpisode).put("episodes",selected).put("episode_count",selected.length()).put("scene_count",rows(delivered).size)
            }
            put("story.json",delivered.toString(2).toByteArray())
            put("MISSING.txt", rows(p).filter { exportEpisode == null || it.getInt("ep") == exportEpisode }.joinToString("\n") { "${key(it)}: ภาพ=${image(it).exists()} วิดีโอ=${video(it).exists()}" }.toByteArray())
            put("README.txt","${p.getString("title")}\n${p.getString("category")}\nนำภาพฉากและคำสั่งใน Flow/EPxx_FLOW.txt ไปใช้ใน Flow • 8 วินาที • 9:16".toByteArray())
            for (name in coverNames(p)) {
                val file = coverFile(name)
                if (!file.exists()) continue
                if (exportEpisode != null && StoryFiles.sceneNumber(name + "_SC001")?.first != exportEpisode && !name.startsWith("EP%02d_".format(exportEpisode))) continue
                val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(file.path,opts)
                val ext = when(opts.outMimeType) { "image/jpeg" -> "jpg"; "image/webp" -> "webp"; else -> "png" }
                put("covers/$name.$ext",file.readBytes())
            }
            val episodes = p.getJSONArray("episodes")
            for (i in 0 until episodes.length()) {
                val ep = episodes.getJSONObject(i)
                val number = ep.getInt("ep")
                if (exportEpisode != null && number != exportEpisode) continue
                val scenes = rows(p).filter { it.getInt("ep") == number }
                val commands = StoryFiles.episodeFlow(number, ep.optString("title"), scenes.map {
                    Triple(key(it), "${it.getString("action")}\n${it.optString("dialogue")}", flowCommand(it))
                })
                put("Flow/EP%02d_FLOW.txt".format(number), commands.replace("8 วินาทีต่อซีน • 9:16", "${p.optInt("duration_seconds",8)} วินาทีต่อซีน • ${p.optString("aspect_ratio","9:16")}").toByteArray())
            }
            for (s in rows(p)) {
                if (exportEpisode != null && s.getInt("ep") != exportEpisode) continue
                val path = "EP%02d/%s".format(s.getInt("ep"),key(s))
                val file = image(s)
                val video = video(s)
                if (video.exists()) { zip.putNextEntry(ZipEntry("videos/${key(s)}.mp4")); video.inputStream().use { it.copyTo(zip) }; zip.closeEntry() }
                if (!file.exists()) continue
                val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(file.path,opts)
                val extension = when(opts.outMimeType) { "image/jpeg" -> "jpg"; "image/webp" -> "webp"; else -> "png" }
                zip.putNextEntry(ZipEntry("$path.$extension")); file.inputStream().use { it.copyTo(zip) }; zip.closeEntry()

            }
        } }
    }
}



/** AtomicFile does not serialize callers; shared across Activity instances in this process. */
private object ProductionPromptLock { val monitor = Any() }
