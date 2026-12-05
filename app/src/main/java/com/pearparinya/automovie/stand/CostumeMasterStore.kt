package com.pearparinya.automovie.stand

import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import android.graphics.BitmapFactory

/** Records must come from reviewed costume images, not generated placeholder hashes. */
data class CostumeMasterRecord(val humanId: String, val costumeId: String, val sha256: String) {
    init {
        require(StandOwnershipRegistry.find(humanId)?.costumeId == costumeId)
        require(sha256.matches(Regex("[0-9a-f]{64}")))
    }
}

class CostumeMasterStore(filesDir: File, records: List<CostumeMasterRecord>) {
    private val root = File(filesDir, "costume_masters_v3")
    private val registry = records.associateBy { it.costumeId }
    init {
        require(registry.size == records.size)
        require(records.map { it.sha256 }.distinct().size == records.size)
    }

    fun verifiedFile(humanId: String, costumeId: String): File? {
        val record = registry[costumeId] ?: return null
        if (record.humanId != humanId) return null
        val file = File(root, costumeId + ".master")
        return file.takeIf { it.isFile && runCatching {
            it.inputStream().use { stream -> StandMasterIntegrity.digest(stream) } == record.sha256
        }.getOrDefault(false) }
    }

    @Synchronized fun importOriginal(humanId: String, costumeId: String, source: InputStream): Boolean {
        val record = registry[costumeId] ?: return false
        if (record.humanId != humanId) return false
        check(root.isDirectory || root.mkdirs())
        val temp = File.createTempFile("costume-", ".tmp", root)
        try {
            temp.outputStream().use { source.copyTo(it) }
            if (temp.inputStream().use { StandMasterIntegrity.digest(it) } != record.sha256) return false
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temp.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
            Files.move(temp.toPath(), File(root, costumeId + ".master").toPath(),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            return verifiedFile(humanId, costumeId) != null
        } finally { temp.delete() }
    }

    data class Reference(val humanId: String, val costumeId: String, val sha256: String, val file: File)

    /** Resolve exact reviewed image bytes, never substitute a face or Stand image. */
    fun requireReferences(owners: Set<String>): List<Reference> = owners.sorted().map { owner ->
        val binding = requireNotNull(StandOwnershipRegistry.find(owner)) { "Unknown costume owner: $owner" }
        val file = requireNotNull(verifiedFile(owner, binding.costumeId)) { "Missing verified COSTUME MASTER: ${binding.costumeId}" }
        Reference(owner, binding.costumeId, registry.getValue(binding.costumeId).sha256, file)
    }

    fun missing(): List<String> = StandOwnershipRegistry.all.filter {
        verifiedFile(it.humanId, it.costumeId) == null
    }.map { it.costumeId }
}
