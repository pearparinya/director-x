package com.pearparinya.automovie

import android.graphics.BitmapFactory
import org.json.JSONArray
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Validates an export in a disposable directory; never writes to the live catalog. */
internal object HistoricalHumanArchive {
    data class Row(val characterId: String, val physicalId: String, val shortId: String,
        val name: String, val originalFilename: String, val sha256: String, val source: File)

    fun read(input: InputStream, staging: File): List<Row> {
        require(staging.isDirectory && staging.list().orEmpty().isEmpty()) { "พื้นที่นำเข้าต้องว่าง" }
        try {
            val entries = linkedMapOf<String, File>()
            var total = 0L
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val path = entry.name
                    require(!entry.isDirectory && (path == "manifest.json" ||
                        path.matches(Regex("HISTORICAL/ROW_[0-9]+[.]master")))) { "เส้นทาง ZIP ไม่ถูกต้อง: $path" }
                    require(path !in entries && entries.size < 1001) { "รายการ ZIP ซ้ำหรือมากเกินไป" }
                    val target = File(staging, path)
                    target.parentFile!!.mkdirs()
                    var size = 0L
                    target.outputStream().use { out ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val n = zip.read(buffer)
                            if (n < 0) break
                            size += n
                            total += n
                            require(size <= 32L * 1024 * 1024 && total <= 256L * 1024 * 1024) { "ZIP มีขนาดเกินกำหนด" }
                            out.write(buffer, 0, n)
                        }
                    }
                    entries[path] = target
                    zip.closeEntry()
                }
            }
            val manifest = JSONArray(requireNotNull(entries.remove("manifest.json")) { "ไม่พบ manifest.json" }.readText())
            require(manifest.length() > 0 && manifest.length() == entries.size) { "จำนวนรายการไม่ตรง Manifest" }
            val rows = (0 until manifest.length()).map { i ->
                val row = manifest.getJSONObject(i)
                require(row.getString("kind") == "HISTORICAL" && row.getString("status") == "PRESENT") { "รายการ MASTER ไม่พร้อม: $i" }
                val id = row.getString("id")
                val path = row.getString("archivePath")
                require(path == "HISTORICAL/$id.master") { "archivePath ไม่ตรงรหัส: $id" }
                val source = requireNotNull(entries.remove(path)) { "ไม่พบภาพ: $id" }
                val character = row.getString("characterId")
                val physical = row.getString("physicalId")
                val short = row.getString("shortId")
                val filename = row.getString("originalFilename")
                val name = row.getString("name")
                require(character.matches(Regex("[A-Za-z0-9_-]+")) && physical.matches(Regex("[A-Za-z0-9_-]+")) &&
                    short.isNotBlank() && short.length <= 80 && name.isNotBlank() &&
                    filename.isNotBlank() && filename != "." && filename != ".." &&
                    filename == File(filename).name && !filename.contains(92.toChar())) { "ข้อมูลตัวละครไม่ถูกต้อง: $id" }
                val hash = row.getString("sha256")
                require(hash.matches(Regex("[a-f0-9]{64}")) && source.length() == row.getLong("originalSize") &&
                    source.inputStream().use { com.pearparinya.automovie.stand.StandMasterIntegrity.digest(it) } == hash) { "ขนาดหรือ SHA-256 ไม่ตรง: $character" }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(source.path, bounds)
                require(bounds.outWidth > 0 && bounds.outHeight > 0 && bounds.outWidth.toLong() * bounds.outHeight <= 40000000L) { "ขนาดภาพไม่ถูกต้อง: $character" }
                val bitmap = requireNotNull(BitmapFactory.decodeFile(source.path)) { "เปิดภาพไม่ได้: $character" }
                bitmap.recycle()
                Row(character, physical, short, name, filename, hash, source)
            }
            require(entries.isEmpty() && listOf(rows.map { it.characterId }, rows.map { it.physicalId },
                rows.map { it.shortId }, rows.map { it.sha256 }).all { it.distinct().size == rows.size }) { "พบรหัสหรือภาพซ้ำ" }
            return rows
        } catch (e: Exception) {
            staging.deleteRecursively()
            throw e
        }
    }
}
