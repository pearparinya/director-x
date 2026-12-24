package com.pearparinya.automovie.localai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.os.SystemClock
import java.io.IOException
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** One process-wide transfer, independent of the Activity. Never starts a download on launch. */
internal object GemmaTransferManager {
    data class State(
        val busy: Boolean = false, val cancelRequested: Boolean = false,
        val download: Boolean = false, val source: String = "",
        val message: String = "ยังไม่ได้ดาวน์โหลดหรือนำเข้าโมเดล",
        val bytes: Long = 0, val elapsedMs: Long = 0,
        val expectedBytes: Long = GemmaModelStore.MODEL_BYTES,
        val phase: GemmaModelStore.Phase? = null,
        val success: Boolean = false,
        val error: GemmaModelStore.ImportError? = null
    )
    private val lock = Any()
    private val worker = Executors.newSingleThreadExecutor()
    private var state: State? = null
    private var cancellation: AtomicBoolean? = null
    private var startedElapsed = 0L
    private fun prefs(context: Context) = context.getSharedPreferences("gemma_model_transfer", Context.MODE_PRIVATE)

    fun snapshot(context: Context): State = synchronized(lock) {
        val current = state ?: prefs(context).let { saved ->
            State(
                source = saved.getString("source", "").orEmpty(),
                message = if (saved.getBoolean("busy", false))
                    "งานก่อนหน้าถูกขัดจังหวะ • ตรวจสถานะโมเดลและเริ่มใหม่ได้"
                else saved.getString("message", "ยังไม่ได้ดาวน์โหลดหรือนำเข้าโมเดล").orEmpty(),
                bytes = saved.getLong("bytes", 0L).coerceIn(0, GemmaModelStore.MODEL_BYTES),
                elapsedMs = saved.getLong("elapsed", 0L),
                success = saved.getBoolean("success", false) && !saved.getBoolean("busy", false),
                error = saved.getString("error", null)?.let { runCatching { GemmaModelStore.ImportError.valueOf(it) }.getOrNull() }
            ).also { state = it }
        }
        if (current.busy) current.copy(elapsedMs = SystemClock.elapsedRealtime() - startedElapsed) else current
    }

    fun cancel() = synchronized(lock) {
        cancellation?.set(true)
        state?.takeIf { it.busy }?.let { state = it.copy(cancelRequested = true) }
    }

    private fun update(change: (State) -> State) = synchronized(lock) {
        state = change(requireNotNull(state))
    }

    fun startDownload(context: Context): Boolean = start(context, true, GemmaModelStore.MODEL_NAME) { store, progress, stopped ->
        store.preflight()
        GemmaModelDownload.download(store, progress, stopped)
    }

    fun startImport(context: Context, uri: Uri): Boolean {
        val app = context.applicationContext
        return start(app, false, "ไฟล์ที่เลือก") { store, progress, stopped ->
            // The provider may not know the name or length. The stream's byte count and
            // pinned digest remain authoritative, even if document metadata is missing.
            var size: Long? = null
            var name = "ไฟล์ที่เลือก"
            try {
                app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIndex >= 0 && !cursor.isNull(nameIndex))
                            name = cursor.getString(nameIndex).filterNot { it.isISOControl() }.take(160).ifBlank { name }
                        if (sizeIndex >= 0 && !cursor.isNull(sizeIndex))
                            size = cursor.getLong(sizeIndex).takeIf { it >= 0 }
                    }
                }
            } catch (_: Exception) { /* Best-effort metadata only; open the granted document below. */ }
            update { it.copy(source = name) }
            if (stopped()) throw CancellationException()
            store.preflight(size)
            val stream = try { app.contentResolver.openInputStream(uri) }
            catch (_: Exception) { null }
                ?: throw GemmaModelStore.ImportFailure(GemmaModelStore.ImportError.SOURCE, "เปิดไฟล์ที่เลือกไม่ได้ • ตรวจสิทธิ์หรือเลือกไฟล์ใหม่")
            stream.use { store.importModel(it, size, progress, stopped) }
        }
    }

    private fun start(
        context: Context, download: Boolean, source: String,
        action: (GemmaModelStore, (GemmaModelStore.Progress) -> Unit, () -> Boolean) -> Long
    ): Boolean = synchronized(lock) {
        val app = context.applicationContext
        if (!GemmaRuntimeFactory.available || snapshot(app).busy) return@synchronized false
        val stopped = AtomicBoolean(false)
        cancellation = stopped
        val startMs = SystemClock.elapsedRealtime()
        startedElapsed = startMs
        state = State(busy = true, download = download, source = source,
            message = if (download) "กำลังเตรียมดาวน์โหลด" else "กำลังตรวจไฟล์ที่เลือก",
            phase = GemmaModelStore.Phase.CHECKING)
        worker.execute {
            // Save interrupted state before any I/O; do not persist the content URI or CDN token.
            prefs(app).edit().putBoolean("busy", true).putString("source", source)
                .putLong("bytes", 0).putLong("elapsed", 0).putBoolean("success", false).remove("error").commit()
            var success = false
            var error: GemmaModelStore.ImportError? = null
            val message = try {
                val bytes = action(GemmaModelStore(app.noBackupFilesDir), { event ->
                    update { old -> old.copy(phase = event.phase, bytes = event.bytes,
                        elapsedMs = SystemClock.elapsedRealtime() - startMs,
                        message = when (event.phase) {
                            GemmaModelStore.Phase.CHECKING -> "กำลังตรวจขนาดและพื้นที่ว่าง"
                            GemmaModelStore.Phase.COPYING -> if (download) "กำลังดาวน์โหลดและตรวจ SHA-256" else "กำลังนำเข้าและตรวจ SHA-256"
                            GemmaModelStore.Phase.VERIFYING -> "กำลังยืนยันความสมบูรณ์ของโมเดล"
                        }) }
                }, { stopped.get() })
                success = true
                update { it.copy(bytes = bytes) }
                "ตรวจ SHA-256 ผ่าน • โมเดลพร้อมทดสอบ • ไม่เปิด Shadow อัตโนมัติ"
            } catch (_: CancellationException) {
                "ยกเลิกแล้ว • รักษาโมเดลเดิมไว้"
            } catch (e: GemmaModelStore.ImportFailure) {
                error = e.kind
                e.message ?: "ตรวจไฟล์โมเดลไม่ผ่าน"
            } catch (_: IOException) {
                error = GemmaModelStore.ImportError.READ
                "อ่านข้อมูลไม่สำเร็จ • รักษาโมเดลเดิมไว้"
            } catch (_: Exception) {
                error = GemmaModelStore.ImportError.SOURCE
                "ไม่สำเร็จ • ตรวจไฟล์และพื้นที่ว่าง • เริ่มใหม่ได้"
            }
            synchronized(lock) {
                val final = requireNotNull(state).copy(busy = false, phase = null, cancelRequested = false,
                    message = message, elapsedMs = SystemClock.elapsedRealtime() - startMs,
                    success = success, error = error)
                // Persist terminal state before exposing an idle action to the UI.
                prefs(app).edit().putBoolean("busy", false).putString("source", final.source)
                    .putString("message", final.message).putLong("bytes", final.bytes)
                    .putLong("elapsed", final.elapsedMs).putBoolean("success", success)
                    .putString("error", error?.name).commit()
                state = final
                cancellation = null
            }
        }
        true
    }
}
