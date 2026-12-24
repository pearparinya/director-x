package com.pearparinya.automovie.localai

import java.io.File
import java.io.InputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.CancellationException

/** App-private, no-backup storage. Only the pinned model can be installed or enabled.
 * Import never enables inference; a failed/cancelled import leaves existing bytes
 * and consent untouched. No networking or external storage permissions.
 */
internal class GemmaModelStore(storageRoot: File) {
    private val directory = File(storageRoot, "litert-probe")
    val model = File(directory, "model.litertlm")
    private val marker = File(directory, "enable-story-shadow")

    enum class ImportError { SIZE, HASH, SPACE, READ, WRITE, NETWORK, HTTP, SOURCE }
    class ImportFailure(val kind: ImportError, message: String) : IllegalArgumentException(message)
    enum class Phase { CHECKING, COPYING, VERIFYING }
    data class Progress(val phase: Phase, val bytes: Long)

    fun hasModel(): Boolean = model.isFile && model.length() > 0
    fun enabled(): Boolean = hasModel() && marker.isFile

    fun disable() = synchronized(lock) {
        check(!marker.exists() || marker.delete()) { "ปิด Local AI ไม่สำเร็จ" }
    }

    fun enable(cancelled: () -> Boolean = { false }) = synchronized(lock) {
        require(hasModel()) { "ยังไม่มีโมเดล Gemma ที่นำเข้า" }
        require(digest(model, cancelled) == GemmaStoryShadow.MODEL_SHA256) { "SHA-256 ของโมเดลไม่ตรง" }
        checkActive(cancelled)
        check(marker.isFile || marker.createNewFile()) { "บันทึกการเปิดใช้งานไม่สำเร็จ" }
    }

    fun preflight(reportedBytes: Long? = null): Unit = synchronized(lock) {
        validateReportedSize(reportedBytes)
        if (!directory.isDirectory && !directory.mkdirs())
            throw ImportFailure(ImportError.WRITE, "สร้างพื้นที่เก็บโมเดลไม่สำเร็จ")
        // Only our own abandoned staging files, serialized against active writes.
        directory.listFiles()?.filter { it.isFile && it.name.startsWith("gemma-") && it.name.endsWith(".part") }
            ?.forEach { it.delete() }
        val free = directory.usableSpace
        if (free < MODEL_BYTES + reserveBytes)
            throw ImportFailure(ImportError.SPACE, "พื้นที่ไม่พอ • ต้องมีอย่างน้อย ${MODEL_BYTES + reserveBytes} ไบต์ • ว่าง $free ไบต์")
    }

    fun importModel(
        input: InputStream,
        reportedBytes: Long? = null,
        progress: (Progress) -> Unit = {},
        cancelled: () -> Boolean = { false }
    ): Long = synchronized(lock) {
        checkActive(cancelled)
        progress(Progress(Phase.CHECKING, 0))
        preflight(reportedBytes)
        val staging = try { File.createTempFile("gemma-", ".part", directory) }
        catch (_: IOException) { throw ImportFailure(ImportError.WRITE, "สร้างไฟล์ชั่วคราวไม่สำเร็จ") }
        try {
            val sha = MessageDigest.getInstance("SHA-256")
            var bytes = 0L
            try {
                FileOutputStream(staging).use { out ->
                    val buffer = ByteArray(1024 * 1024)
                    progress(Progress(Phase.COPYING, 0))
                    while (true) {
                        checkActive(cancelled)
                        val n = try { input.read(buffer) }
                        catch (_: IOException) {
                            checkActive(cancelled)
                            throw ImportFailure(ImportError.READ, "อ่านไฟล์โมเดลไม่สำเร็จ • อ่านแล้ว $bytes ไบต์")
                        }
                        if (n < 0) break
                        if (n == 0) continue
                        if (bytes + n > MODEL_BYTES)
                            throw ImportFailure(ImportError.SIZE, "ไฟล์ใหญ่กว่ารุ่นที่รองรับ • ต้องการ $MODEL_BYTES ไบต์")
                        if (directory.usableSpace < reserveBytes + n)
                            throw ImportFailure(ImportError.SPACE, "พื้นที่จัดเก็บไม่พอระหว่างนำเข้า • อ่านแล้ว $bytes ไบต์")
                        sha.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                        bytes += n
                        progress(Progress(Phase.COPYING, bytes))
                    }
                    out.fd.sync()
                }
            } catch (_: IOException) {
                checkActive(cancelled)
                throw ImportFailure(ImportError.WRITE, "เขียนไฟล์โมเดลไม่สำเร็จ • บันทึกแล้ว $bytes ไบต์")
            }
            progress(Progress(Phase.VERIFYING, bytes))
            validateModel(bytes, hex(sha.digest()))
            checkActive(cancelled)
            // Same private directory, atomic replacement only. Never delete the prior model
            // before the complete staged file has passed its pinned digest.
            try { Files.move(staging.toPath(), model.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING) }
            catch (_: IOException) { throw ImportFailure(ImportError.WRITE, "บันทึกโมเดลที่ตรวจแล้วไม่สำเร็จ • เก็บโมเดลเดิมไว้") }
            bytes
        } finally {
            staging.delete()
        }
    }

    companion object {
        private val lock = Any()
        private const val reserveBytes = 256L * 1024 * 1024
        const val MODEL_BYTES = 2481831936L
        const val MODEL_NAME = "gemma-4-E2B-it.litertlm"
        const val MODEL_URL = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/ee5aff3ceb300961612fa38b314dd4ff8dfabea0/gemma-4-E2B-it.litertlm"
        fun validateReportedSize(bytes: Long?) {
            if (bytes != null && bytes != MODEL_BYTES)
                throw ImportFailure(ImportError.SIZE, "ขนาดไฟล์ไม่ตรง • พบ $bytes ไบต์ • ต้องการ $MODEL_BYTES ไบต์")
        }
        fun validateModel(bytes: Long, sha: String) {
            validateReportedSize(bytes)
            if (sha != GemmaStoryShadow.MODEL_SHA256)
                throw ImportFailure(ImportError.HASH, "ขนาดตรง แต่ SHA-256 ไม่ตรง • ไฟล์อาจเสียหายหรือเป็นคนละรุ่น")
        }
        private fun checkActive(cancelled: () -> Boolean) {
            if (cancelled() || Thread.currentThread().isInterrupted) throw CancellationException()
        }
        private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        fun digest(file: File, cancelled: () -> Boolean = { false }): String {
            val sha = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { input ->
                val buffer = ByteArray(1024 * 1024)
                while (true) {
                    checkActive(cancelled)
                    val n = input.read(buffer)
                    if (n < 0) break
                    sha.update(buffer, 0, n)
                }
            }
            return hex(sha.digest())
        }
    }
}
