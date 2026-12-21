package com.pearparinya.automovie.localai

import java.io.File
import java.io.InputStream
import java.io.FileOutputStream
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

    fun importModel(input: InputStream, cancelled: () -> Boolean = { false }): Long = synchronized(lock) {
        check(directory.isDirectory || directory.mkdirs()) { "สร้างพื้นที่โมเดลไม่สำเร็จ" }
        checkActive(cancelled)
        require(directory.usableSpace >= reserveBytes) { "พื้นที่จัดเก็บไม่เพียงพอ" }
        val staging = File.createTempFile("gemma-", ".part", directory)
        try {
            val sha = MessageDigest.getInstance("SHA-256")
            var bytes = 0L
            FileOutputStream(staging).use { out ->
                val buffer = ByteArray(1024 * 1024)
                while (true) {
                    checkActive(cancelled)
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (n == 0) continue
                    bytes += n
                    require(bytes <= maxBytes) { "ไฟล์โมเดลมีขนาดเกินขอบเขตที่รองรับ" }
                    // Keep a reserve for existing user projects and Android.
                    require(directory.usableSpace >= reserveBytes + n) { "พื้นที่จัดเก็บไม่เพียงพอ" }
                    sha.update(buffer, 0, n)
                    out.write(buffer, 0, n)
                }
                out.fd.sync()
            }
            require(bytes > 0 && hex(sha.digest()) == GemmaStoryShadow.MODEL_SHA256) { "SHA-256 ของโมเดลไม่ตรงกับ Gemma 4 E2B ที่รองรับ" }
            checkActive(cancelled)
            // Same private directory, atomic replacement only. Never delete the prior model
            // before the complete staged file has passed its pinned digest.
            Files.move(staging.toPath(), model.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            bytes
        } finally {
            staging.delete()
        }
    }

    companion object {
        private val lock = Any()
        private const val reserveBytes = 256L * 1024 * 1024
        private const val maxBytes = 6L * 1024 * 1024 * 1024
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
