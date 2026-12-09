package com.pearparinya.automovie

import org.json.JSONObject

/** Shared validation for provider responses, persisted prompts, audit and resume. */
internal object ImagePromptValidation {
    private val banned = listOf("wardrobe", "outfit", "shoe", "master id", "reference image", "additional person")

    fun validEnhancement(value: String): Boolean =
        value.trim().length in 25..700 && banned.none { value.contains(it, ignoreCase = true) }

    fun enhancement(record: JSONObject): String = (record.opt("enhancement") as? String)?.trim().orEmpty()

    fun validRecord(record: JSONObject?, sourceHash: String, taskId: String): Boolean =
        record != null && record.opt("source_sha256") == sourceHash &&
            validEnhancement(enhancement(record)) &&
            (!record.has("task_id") || record.opt("task_id") == taskId)
}
