package com.pearparinya.automovie

import java.io.File

/** Local input and capability checks; not an image similarity or model capability benchmark. */
internal object IntelligenceMultimodal {
    const val MAX_IMAGES = 8
    const val MAX_IMAGE_BYTES = 5_000_000L
    const val MAX_TOTAL_BYTES = 15_000_000L
    fun validateInputs(images: List<Pair<String,File>>) {
        require(images.size in 1..MAX_IMAGES) { "ต้องมีภาพจริง 1–8 ภาพ" }
        require(images.all { it.first.isNotBlank() }) { "รหัสภาพอ้างอิงว่าง" }
        require(images.map { it.first.trim().lowercase(java.util.Locale.ROOT) }.distinct().size == images.size) { "รหัสภาพอ้างอิงซ้ำ" }
        var total = 0L
        for ((id,file) in images) {
            require(file.isFile && file.length() in 1..MAX_IMAGE_BYTES) { "ภาพหายหรือใหญ่กว่า 5 MB: $id" }
            total += file.length()
            require(total <= MAX_TOTAL_BYTES) { "ภาพรวมเกิน 15 MB" }
        }
    }
    fun freeVisionModel(model: String): Boolean =
        model == "openrouter/free" || (model.endsWith(":free") && model.length > 5)
}
